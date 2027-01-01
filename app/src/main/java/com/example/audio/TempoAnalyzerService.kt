package com.example.audio

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.PowerManager
import android.os.Process
import com.example.data.local.OfflineStoragePaths
import com.example.data.local.ShadeDatabase
import com.example.model.Track
import com.example.model.TrackSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.coroutines.coroutineContext

/**
 * On-device background BPM analyzer for Step Sync:
 * - Estimates BPM from ~30 seconds of decoded audio via [BpmEstimator] (onset autocorrelation).
 * - Analyzes ONLY the current track (preferring live PCM from playback) and up to [MAX_CANDIDATES]
 *   upcoming candidate songs — never downloads the whole library.
 * - Persists only `(trackIdHash, bpm)` in [BpmCache] capped at 2,000 entries (~24 KB max).
 * - Respects battery saver, low battery, and poor/offline network conditions.
 */
class TempoAnalyzerService(
    context: Context
) {
    private val appContext: Context = context.applicationContext
    private val cache = BpmCache(
        cacheFile = File(appContext.filesDir, "bpm_cache.bin"),
        maxEntries = BpmCache.DEFAULT_MAX_ENTRIES
    )
    private val shadeDao by lazy { ShadeDatabase.getInstance(appContext).shadeDao() }

    private val analysisExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread({
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
            runnable.run()
        }, "JellyBeat-Tempo")
    }
    private val analysisDispatcher = analysisExecutor.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + analysisDispatcher)

    private val activeJobs = ConcurrentHashMap<String, Job>()

    fun getCachedBpm(trackId: String): Float? = cache.get(trackId)

    fun recordBpm(trackId: String, bpm: Float) {
        cache.put(trackId, bpm, persist = true)
    }

    fun getCacheStats(): Pair<Int, Long> = cache.size() to cache.fileSizeBytes()

    fun clearCache() {
        cancelAllJobs()
        cache.clear()
    }

    /**
     * Schedules background ~30s BPM analysis for up to [MAX_CANDIDATES] candidate tracks.
     * Cancels jobs for tracks no longer in the candidate window.
     */
    fun analyzeCandidates(
        candidates: List<Track>,
        resolveRemoteStreamUrl: suspend (Track) -> Pair<String, Map<String, String>>?,
        onBpmReady: (trackId: String, bpm: Float) -> Unit
    ) {
        val limited = candidates.distinctBy { it.id }.take(MAX_CANDIDATES)
        val wantedIds = limited.mapTo(HashSet()) { it.id }

        // Cancel stale jobs outside candidate window
        for (staleId in activeJobs.keys.filter { it !in wantedIds }) {
            activeJobs.remove(staleId)?.cancel()
        }

        val batteryRestricted = isLowBatteryOrPowerSaver()

        for (track in limited) {
            val cached = cache.get(track.id)
            if (cached != null) {
                onBpmReady(track.id, cached)
                continue
            }
            if (batteryRestricted) continue
            if (activeJobs[track.id]?.isActive == true) continue

            val job = scope.launch {
                try {
                    val bpm = analyzeSingleTrack(track, resolveRemoteStreamUrl)
                    if (bpm != null) {
                        cache.put(track.id, bpm, persist = true)
                        onBpmReady(track.id, bpm)
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    // Unsupported codec, poor network, or corrupt stream — skip safely
                } finally {
                    activeJobs.remove(track.id)
                }
            }
            activeJobs[track.id] = job
        }
    }

    private suspend fun analyzeSingleTrack(
        track: Track,
        resolveRemoteStreamUrl: suspend (Track) -> Pair<String, Map<String, String>>?
    ): Float? {
        // 1. Prefer local or offline-downloaded file (zero network cost)
        val localUri = resolveLocalUri(track)
        if (localUri != null) {
            return decodeAndEstimateBpm(
                uriString = localUri,
                headers = null,
                durationMs = track.durationMs
            )
        }

        // 2. For remote streams, only probe if network is healthy
        if (!hasHealthyNetwork()) return null
        val resolved = resolveRemoteStreamUrl(track) ?: return null
        val (streamUrl, headers) = resolved
        if (streamUrl.isBlank()) return null

        return decodeAndEstimateBpm(
            uriString = streamUrl,
            headers = headers,
            durationMs = track.durationMs
        )
    }

    private suspend fun resolveLocalUri(track: Track): String? = withContext(Dispatchers.IO) {
        if (track.source == TrackSource.LOCAL_FILE && track.audioUrl.isNotBlank()) {
            return@withContext track.audioUrl
        }
        val entity = runCatching { shadeDao.getDownloadedTrack(track.id) }.getOrNull() ?: return@withContext null
        val file = OfflineStoragePaths.resolveAudioFile(appContext, entity.localAudioPath) ?: return@withContext null
        Uri.fromFile(file).toString()
    }

    /**
     * Streams ~30 seconds of audio through Android's MediaExtractor + MediaCodec directly into
     * [BpmEstimator]. Never writes temporary files and caps wall-clock time to protect battery.
     */
    private suspend fun decodeAndEstimateBpm(
        uriString: String,
        headers: Map<String, String>?,
        durationMs: Long
    ): Float? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            when {
                uriString.startsWith("file://", ignoreCase = true) -> {
                    val path = Uri.parse(uriString).path ?: return null
                    extractor.setDataSource(path)
                }
                uriString.startsWith("http://", ignoreCase = true) ||
                    uriString.startsWith("https://", ignoreCase = true) -> {
                    extractor.setDataSource(uriString, headers ?: emptyMap())
                }
                else -> {
                    extractor.setDataSource(appContext, Uri.parse(uriString), headers)
                }
            }

            var audioTrackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    format = fmt
                    break
                }
            }
            if (audioTrackIndex < 0 || format == null) return null

            extractor.selectTrack(audioTrackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            if (sampleRate !in 8_000..192_000 || channels !in 1..8) return null

            // Skip quiet intro on normal-length tracks so we capture the main groove
            val trackDurUs = runCatching { format.getLong(MediaFormat.KEY_DURATION) }
                .getOrDefault(durationMs * 1_000L)
            if (trackDurUs > 50_000_000L) {
                runCatching { extractor.seekTo(15_000_000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC) }
            }

            val estimator = BpmEstimator(
                sampleRate = sampleRate,
                channels = channels,
                maxSeconds = TARGET_DECODE_SECONDS
            )

            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(format, null, null, 0)
                start()
            }

            val bufferInfo = MediaCodec.BufferInfo()
            var shortScratch = ShortArray(4096)
            var inputDone = false
            var outputDone = false
            val startWallMs = System.currentTimeMillis()

            while (!outputDone && !estimator.isFull) {
                coroutineContext.ensureActive()
                if (System.currentTimeMillis() - startWallMs > MAX_WALL_TIME_MS) {
                    break
                }

                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                when {
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val sampleCount = bufferInfo.size / 2
                            if (shortScratch.size < sampleCount) {
                                shortScratch = ShortArray(sampleCount)
                            }
                            outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shortScratch, 0, sampleCount)
                            estimator.processPcm16(shortScratch, sampleCount)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        // Ignore format updates; sampleRate/channels already validated
                    }
                }
            }

            estimator.estimateBpm()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun isLowBatteryOrPowerSaver(): Boolean {
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (pm?.isPowerSaveMode == true) return true
        val intent = runCatching {
            appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull() ?: return false
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        if (isCharging || level < 0) return false
        return (level * 100 / scale) < LOW_BATTERY_THRESHOLD_PERCENT
    }

    private fun hasHealthyNetwork(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) return false
        // Skip remote pre-decoding if downstream bandwidth is very poor (< 400 kbps)
        val downKbps = caps.linkDownstreamBandwidthKbps
        if (downKbps in 1..399) return false
        return true
    }

    fun cancelAllJobs() {
        val jobs = activeJobs.values.toList()
        activeJobs.clear()
        jobs.forEach { it.cancel() }
    }

    fun release() {
        cancelAllJobs()
        cache.flush()
        scope.cancel()
        analysisExecutor.shutdownNow()
    }

    companion object {
        const val MAX_CANDIDATES = 5
        private const val TARGET_DECODE_SECONDS = 30.0
        private const val MAX_WALL_TIME_MS = 12_000L
        private const val LOW_BATTERY_THRESHOLD_PERCENT = 20
    }
}
