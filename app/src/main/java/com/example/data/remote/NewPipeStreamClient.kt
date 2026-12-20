package com.example.data.remote

import com.example.model.Track
import com.example.model.TrackSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import kotlin.math.abs

data class ExtractedAudioStream(
    val videoId: String,
    val streamUrl: String,
    val headers: Map<String, String>,
    val codecBadge: String,
    val bitrateKbps: Int,
    val durationMs: Long
)

/** OkHttp-backed [Downloader] for NewPipeExtractor v0.27.1 (with RESTRICTED_TLS per NewPipe spec). */
private class NewPipeOkHttpDownloader(baseClient: OkHttpClient) : Downloader() {
    private val httpClient: OkHttpClient = baseClient.newBuilder()
        .connectionSpecs(listOf(ConnectionSpec.RESTRICTED_TLS, ConnectionSpec.MODERN_TLS))
        .build()

    override fun execute(request: Request): Response {
        val method = request.httpMethod()
        val data = request.dataToSend()
        val body = when {
            data != null -> data.toRequestBody()
            method.equals("POST", ignoreCase = true) -> ByteArray(0).toRequestBody()
            else -> null
        }

        val builder = okhttp3.Request.Builder()
            .url(request.url())
            .method(method, body)
            .header("User-Agent", FIREFOX_USER_AGENT)

        request.headers().forEach { (name, values) ->
            builder.removeHeader(name)
            values.forEach { value -> builder.addHeader(name, value) }
        }

        httpClient.newCall(builder.build()).execute().use { resp ->
            if (resp.code == 429) {
                throw ReCaptchaException("reCaptcha Challenge requested", request.url())
            }
            return Response(
                resp.code,
                resp.message,
                resp.headers.toMultimap(),
                resp.body?.string().orEmpty(),
                resp.request.url.toString()
            )
        }
    }

    companion object {
        const val FIREFOX_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"
    }
}

/**
 * YouTube Music / YouTube search and audio stream extraction powered by NewPipeExtractor v0.27.1.
 */
class NewPipeStreamClient(
    private val client: OkHttpClient = SharedHttpClient.persistent,
    private val probeClient: OkHttpClient = SharedHttpClient.probe
) {
    private fun ensureInit() {
        if (initialized) return
        synchronized(NewPipeStreamClient::class.java) {
            if (!initialized) {
                NewPipe.init(
                    NewPipeOkHttpDownloader(client),
                    Localization("en", "US"),
                    ContentCountry("US")
                )
                initialized = true
            }
        }
    }

    /** Fallback catalog search via NewPipeExtractor (`music_songs` -> `videos`). */
    suspend fun searchSongs(query: String, limit: Int = 25): List<Track> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext emptyList()
        ensureInit()

        val out = mutableListOf<Track>()
        val seenIds = HashSet<String>()

        for (filter in listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS, YoutubeSearchQueryHandlerFactory.VIDEOS)) {
            val items = runCatching {
                val extractor = ServiceList.YouTube.getSearchExtractor(trimmed, listOf(filter), "")
                SearchInfo.getInfo(extractor).relatedItems
            }.getOrNull().orEmpty()

            for (item in items) {
                val streamItem = item as? StreamInfoItem ?: continue
                val videoId = extractVideoId(streamItem.url.orEmpty()) ?: continue
                if (!seenIds.add(videoId)) continue
                val title = streamItem.name?.trim().orEmpty()
                if (title.isBlank()) continue
                val artist = streamItem.uploaderName?.trim()
                    ?.removeSuffix(" - Topic")
                    ?.trim()
                    .orEmpty()
                    .ifBlank { "Unknown Artist" }
                val art = streamItem.thumbnails
                    .maxByOrNull { it.height.coerceAtLeast(0) * it.width.coerceAtLeast(0) }
                    ?.url
                    .orEmpty()
                val durSec = streamItem.duration.coerceAtLeast(0L)

                out.add(
                    Track(
                        id = "yt_$videoId",
                        title = title,
                        artist = artist,
                        artworkUrl = art,
                        pipedVideoId = videoId,
                        durationMs = durSec * 1000L,
                        source = TrackSource.MUSIC_CATALOG,
                        genre = "Music",
                        codecBadge = "M4A",
                        bitrateKbps = 0
                    )
                )
                if (out.size >= limit) return@withContext out
            }
            if (out.size >= 3) break
        }
        out
    }

    suspend fun resolveStream(
        track: Track,
        videoIds: List<String>
    ): ExtractedAudioStream? = withContext(Dispatchers.IO) {
        ensureInit()
        val streamHeaders = mapOf("User-Agent" to YouTubeInnerTubeClient.VISIONOS_USER_AGENT)

        for (videoId in videoIds) {
            val info = runCatching {
                StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId")
            }.getOrNull() ?: continue

            val durationMs = info.duration.coerceAtLeast(0L) * 1000L
            if (track.durationMs > 0 && durationMs > 0 && abs(durationMs - track.durationMs) > 60_000L) {
                continue
            }
            val resolvedDurationMs = if (durationMs > 0) durationMs else track.durationMs

            val candidates = info.audioStreams.orEmpty()
                .filter {
                    val codecLower = it.codec.orEmpty().lowercase()
                    val formatLower = it.format?.name?.lowercase().orEmpty()
                    val itagId = it.itag
                    it.isUrl &&
                        it.content.startsWith("http") &&
                        it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP &&
                        itagId !in SURROUND_ITAGS &&
                        "ec-3" !in codecLower &&
                        "ac-3" !in codecLower &&
                        "iamf" !in codecLower &&
                        "ec-3" !in formatLower &&
                        "ac-3" !in formatLower
                }
                .sortedWith(
                    compareByDescending<AudioStream> { originalAudioRank(it) }
                        .thenByDescending { formatRank(it) }
                        .thenByDescending { it.averageBitrate }
                )

            for (candidate in candidates.take(3)) {
                if (verifyProgressivePlayable(candidate.content, YouTubeInnerTubeClient.VISIONOS_USER_AGENT)) {
                    return@withContext ExtractedAudioStream(
                        videoId = videoId,
                        streamUrl = candidate.content,
                        headers = streamHeaders,
                        codecBadge = badge(candidate),
                        bitrateKbps = candidate.averageBitrate.takeIf { it > 0 }?.coerceIn(64, 320) ?: 128,
                        durationMs = resolvedDurationMs
                    )
                }
            }

            val hlsUrl = info.hlsUrl?.trim().orEmpty()
            if (hlsUrl.startsWith("http")) {
                return@withContext ExtractedAudioStream(
                    videoId = videoId,
                    streamUrl = hlsUrl,
                    headers = streamHeaders,
                    codecBadge = "HLS",
                    bitrateKbps = 160,
                    durationMs = resolvedDurationMs
                )
            }
        }
        null
    }

    private fun verifyProgressivePlayable(url: String, userAgent: String): Boolean {
        val req = okhttp3.Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Range", "bytes=0-")
            .build()
        return runCatching {
            probeClient.newCall(req).execute().use { resp ->
                if (resp.code != 206 && resp.code != 200) return@use false
                if (resp.header("Content-Type").orEmpty().lowercase().startsWith("text/")) return@use false
                (resp.body?.byteStream()?.read() ?: -1) != -1
            }
        }.getOrDefault(false)
    }

    private fun originalAudioRank(s: AudioStream): Int = when (s.audioTrackType) {
        null, AudioTrackType.ORIGINAL -> 2
        AudioTrackType.SECONDARY -> 1
        AudioTrackType.DUBBED, AudioTrackType.DESCRIPTIVE -> 0
    }

    private fun formatRank(s: AudioStream): Int {
        val name = s.format?.name?.lowercase().orEmpty()
        return when {
            "m4a" in name || "mp4" in name -> 2
            "webm" in name || "opus" in name -> 1
            else -> 0
        }
    }

    private fun badge(s: AudioStream): String {
        val name = s.format?.name?.lowercase().orEmpty()
        return when {
            "m4a" in name || "mp4" in name -> "M4A"
            "webm" in name || "opus" in name -> "OPUS"
            else -> "AUDIO"
        }
    }

    private fun extractVideoId(url: String): String? {
        return VIDEO_URL_ID_REGEX.find(url)?.groupValues?.getOrNull(1)
    }

    companion object {
        @Volatile
        private var initialized = false

        private val VIDEO_URL_ID_REGEX = Regex("""(?:v=|youtu\.be/|shorts/)([A-Za-z0-9_-]{11})""")
        private val SURROUND_ITAGS = setOf(256, 258, 327, 328, 338, 380, 773)
    }
}
