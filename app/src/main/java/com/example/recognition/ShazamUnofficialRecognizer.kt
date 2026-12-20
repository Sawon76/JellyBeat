package com.example.recognition

import android.util.Log
import com.example.BuildConfig
import com.example.data.remote.SharedHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

/**
 * Unofficial Shazam recognizer using [ShazamSignatureGenerator] (in-memory 16 kHz PCM -> `.sig`)
 * and JellyBeat's shared OkHttp client. All URLs, headers, and User-Agents live solely in
 * [ShazamEndpointConfig].
 */
class ShazamUnofficialRecognizer(
    private val config: ShazamEndpointConfig = ShazamEndpointConfig(),
    baseHttpClient: OkHttpClient = SharedHttpClient.fast
) : SongRecognizer {

    private val httpClient: OkHttpClient = baseHttpClient.newBuilder()
        .connectTimeout(config.timeoutMs, TimeUnit.MILLISECONDS)
        .readTimeout(config.timeoutMs, TimeUnit.MILLISECONDS)
        .writeTimeout(config.timeoutMs, TimeUnit.MILLISECONDS)
        .callTimeout(config.timeoutMs, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(false)
        .build()

    private val consecutiveServiceFailures = AtomicInteger(0)

    override suspend fun identify(pcm16kMono: ByteArray): RecognitionResult? {
        return when (val outcome = identifyDetailed(pcm16kMono)) {
            is RecognitionOutcome.Match -> outcome.result
            else -> null
        }
    }

    override suspend fun identifyDetailed(pcm16kMono: ByteArray): RecognitionOutcome {
        if (pcm16kMono.size < 256) return RecognitionOutcome.NoMatch

        // 1. Generate acoustic signature off the UI thread
        val signature = withContext(Dispatchers.Default) {
            ShazamSignatureGenerator.generateFromPcm16kMono(pcm16kMono)
        }
        if (signature.peakCount == 0) {
            return RecognitionOutcome.NoMatch
        }

        // 2. POST only the compact signature (~few KB), never raw audio
        return withContext(Dispatchers.IO) {
            val url = config.buildTagUrl()
            val payloadJson = buildRequestPayload(
                signatureUri = signature.uri,
                sampleMs = signature.sampleMs,
                timezone = config.localTimezone()
            )
            val reqBuilder = Request.Builder()
                .url(url)
                .header("User-Agent", config.pickUserAgent())
                .post(payloadJson.toRequestBody(JSON_MEDIA_TYPE))
            config.headers.forEach { (k, v) -> reqBuilder.header(k, v) }

            try {
                httpClient.newCall(reqBuilder.build()).execute().use { response ->
                    val code = response.code
                    val body = response.body?.string().orEmpty()

                    if (code == 429) {
                        logDebugFailure(code, body)
                        return@withContext RecognitionOutcome.RateLimited(config.rateLimitCooldownSec)
                    }

                    if (code !in 200..299) {
                        logDebugFailure(code, body)
                        val fails = consecutiveServiceFailures.incrementAndGet()
                        return@withContext if (fails >= SERVICE_UNAVAILABLE_THRESHOLD) {
                            RecognitionOutcome.ServiceUnavailable
                        } else {
                            RecognitionOutcome.HttpError(code, response.message.ifBlank { "HTTP $code" })
                        }
                    }

                    val parsed = parseResponse(body)
                    when (parsed) {
                        is RecognitionOutcome.Match,
                        is RecognitionOutcome.NoMatch -> {
                            consecutiveServiceFailures.set(0)
                            parsed
                        }
                        else -> {
                            logDebugFailure(code, body)
                            val fails = consecutiveServiceFailures.incrementAndGet()
                            if (fails >= SERVICE_UNAVAILABLE_THRESHOLD) {
                                RecognitionOutcome.ServiceUnavailable
                            } else {
                                parsed
                            }
                        }
                    }
                }
            } catch (_: UnknownHostException) {
                RecognitionOutcome.NoInternet
            } catch (_: ConnectException) {
                RecognitionOutcome.NoInternet
            } catch (_: NoRouteToHostException) {
                RecognitionOutcome.NoInternet
            } catch (_: SocketTimeoutException) {
                RecognitionOutcome.Timeout
            } catch (_: InterruptedIOException) {
                RecognitionOutcome.Timeout
            } catch (err: Exception) {
                logDebugFailure(-1, err.message.orEmpty())
                val fails = consecutiveServiceFailures.incrementAndGet()
                if (fails >= SERVICE_UNAVAILABLE_THRESHOLD) {
                    RecognitionOutcome.ServiceUnavailable
                } else {
                    RecognitionOutcome.HttpError(-1, err.message ?: "Recognition request failed")
                }
            }
        }
    }

    private fun logDebugFailure(statusCode: Int, responseBody: String) {
        if (BuildConfig.DEBUG) {
            val snippet = responseBody.replace('\n', ' ').take(240)
            Log.d(TAG, "Shazam recognition failure (status=$statusCode): $snippet")
        }
    }

    companion object {
        private const val TAG = "ShazamRecognizer"
        private const val SERVICE_UNAVAILABLE_THRESHOLD = 3
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        /**
         * Builds the Shazam v5 discovery JSON body containing only the generated signature.
         */
        fun buildRequestPayload(
            signatureUri: String,
            sampleMs: Int,
            timezone: String,
            timestampMs: Long = System.currentTimeMillis()
        ): String {
            val fuzz = Random.nextDouble() * 15.3 - 7.65
            val geo = JSONObject().apply {
                put("altitude", Random.nextDouble() * 400.0 + 100.0 + fuzz)
                put("latitude", Random.nextDouble() * 180.0 - 90.0 + fuzz)
                put("longitude", Random.nextDouble() * 360.0 - 180.0 + fuzz)
            }
            val sig = JSONObject().apply {
                put("samplems", sampleMs)
                put("timestamp", timestampMs)
                put("uri", signatureUri)
            }
            return JSONObject().apply {
                put("geolocation", geo)
                put("signature", sig)
                put("timestamp", timestampMs)
                put("timezone", timezone)
            }.toString()
        }

        /**
         * Parses a Shazam discovery JSON response into [RecognitionOutcome].
         * Pure function for deterministic unit testing.
         */
        fun parseResponse(jsonBody: String, nowMs: Long = System.currentTimeMillis()): RecognitionOutcome {
            if (jsonBody.isBlank()) {
                return RecognitionOutcome.HttpError(500, "Empty response")
            }
            val root = runCatching { JSONObject(jsonBody) }.getOrNull()
                ?: return RecognitionOutcome.HttpError(500, "Invalid JSON response")

            val track = root.optJSONObject("track")
            if (track == null) {
                val matches = root.optJSONArray("matches")
                return if (matches != null && matches.length() == 0) {
                    RecognitionOutcome.NoMatch
                } else if (root.has("tagid") || root.has("matches") || root.has("retryms")) {
                    RecognitionOutcome.NoMatch
                } else {
                    RecognitionOutcome.HttpError(500, "Unexpected response format")
                }
            }

            val title = track.optString("title", "").trim()
            val artist = track.optString("subtitle", "").trim()
            if (title.isBlank()) return RecognitionOutcome.NoMatch

            // Extract album from `sections[type == "SONG"].metadata[title == "Album"].text`
            var album: String? = null
            val sections = track.optJSONArray("sections")
            if (sections != null) {
                for (i in 0 until sections.length()) {
                    val sec = sections.optJSONObject(i) ?: continue
                    val meta = sec.optJSONArray("metadata") ?: continue
                    for (j in 0 until meta.length()) {
                        val item = meta.optJSONObject(j) ?: continue
                        if (item.optString("title").equals("Album", ignoreCase = true)) {
                            album = item.optString("text").trim().takeIf { it.isNotBlank() }
                            break
                        }
                    }
                    if (album != null) break
                }
            }

            // Cover art (prefer high-res `coverarthq`, fallback to `coverart` or `background`)
            val images = track.optJSONObject("images")
            val coverArtUrl = images?.optString("coverarthq")?.trim()?.takeIf { it.startsWith("https://") }
                ?: images?.optString("coverart")?.trim()?.takeIf { it.startsWith("https://") }
                ?: images?.optString("background")?.trim()?.takeIf { it.startsWith("https://") }

            // Collect share / streaming links if present
            val links = mutableListOf<String>()
            track.optString("url").trim().takeIf { it.startsWith("https://") }?.let { links.add(it) }
            track.optJSONObject("share")?.optString("href")?.trim()
                ?.takeIf { it.startsWith("https://") && it !in links }
                ?.let { links.add(it) }

            return RecognitionOutcome.Match(
                RecognitionResult(
                    title = title,
                    artist = artist.ifBlank { "Unknown Artist" },
                    album = album,
                    coverArtUrl = coverArtUrl,
                    links = links.takeIf { it.isNotEmpty() },
                    recognizedAt = nowMs
                )
            )
        }
    }
}
