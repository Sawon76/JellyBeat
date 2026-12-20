package com.example.audio

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.BatteryManager
import android.os.PowerManager
import android.os.Process
import com.example.data.local.OfflineStoragePaths
import com.example.data.local.ShadeDatabase
import com.example.model.RepeatMode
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.coroutines.coroutineContext
import kotlin.math.log10
import kotlin.math.min

enum class LoudnessNormalizationMode(val id: String, val label: String) {
    OFF("off", "Off"),
    TRACK("track", "Track"),
    ALBUM("album", "Album");

    companion object {
        fun fromId(id: String): LoudnessNormalizationMode =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: TRACK
    }
}

enum class LoudnessTargetLevel(val id: String, val label: String, val targetLufs: Float) {
    QUIET("quiet", "Quiet (-18 LUFS)", -18.0f),
    NORMAL("normal", "Normal (-14 LUFS)", -14.0f),
    LOUD("loud", "Loud (-11 LUFS)", -11.0f);

    companion object {
        fun fromId(id: String): LoudnessTargetLevel =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: NORMAL
    }
}

/**
 * Tiny in-RAM measurement holder per prepared track (zero audio/waveform data retained).
 */
data class TrackLoudnessData(
    val songId: String,
    val measuredLufs: Float,
    val peakLinear: Float,
    val albumLufs: Float? = null,
    val isFinal: Boolean = true
)

/**
 * Constant Volume (Loudness Normalization) service:
 * - Keeps the active track + next 2-3 queue tracks prepared (following shuffle & repeat).
 * - Checks ReplayGain / R128 / YouTube tags before decoding anything.
 * - Streams local/offline files in small PCM chunks via MediaExtractor + MediaCodec on a
 *   single low-priority background thread (< 20 MB peak RAM, zero temp files on disk).
 * - Cancels analysis of tracks leaving the look-ahead window and frees temporary RAM immediately.
 * - Skips background look-ahead analysis on low battery (< 20% unplugged) or battery-saver mode.
 */
class LoudnessNormalizerService(
    context: Context
) {
    private val appContext: Context = context.applicationContext
    private val cache = LoudnessGainCache(File(appContext.filesDir, "loudness_cache.bin"))
    private val shadeDao by lazy { ShadeDatabase.getInstance(appContext).shadeDao() }

    // Single low-priority background thread so audio decoding never stutters UI or playback
    private val analysisExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread({
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
            runnable.run()
        }, "JellyBeat-Loudness")
    }
    private val analysisDispatcher = analysisExecutor.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + analysisDispatcher)

    // In-RAM prepared data ONLY for tracks currently inside the look-ahead window
    private val windowData = ConcurrentHashMap<String, TrackLoudnessData>()
    private val activeJobs = ConcurrentHashMap<String, Job>()

    @Volatile
    var mode: LoudnessNormalizationMode = LoudnessNormalizationMode.TRACK
        private set

    @Volatile
    var targetLevel: LoudnessTargetLevel = LoudnessTargetLevel.NORMAL
        private set

    @Volatile
    var preAnalyzeNext: Boolean = true
        private set

    fun updateSettings(
        mode: LoudnessNormalizationMode,
        targetLevel: LoudnessTargetLevel,
        preAnalyzeNext: Boolean
    ) {
        this.mode = mode
        this.targetLevel = targetLevel
        this.preAnalyzeNext = preAnalyzeNext
        if (mode == LoudnessNormalizationMode.OFF) {
            cancelAllJobs()
        }
    }

    fun getCacheStats(): Pair<Int, Long> = cache.size() to cache.fileSizeBytes()

    fun clearCache() {
        cache.clear()
        windowData.clear()
    }

    fun getPreparedData(songId: String): TrackLoudnessData? = windowData[songId]

    /**
     * Records a loudness measurement from a remote stream (YouTube `loudnessDb` tag or
     * live 25-second buffered PCM estimate). Caches only if [songId] is stable.
     */
    fun recordStreamMeasurement(
        songId: String,
        measuredLufs: Float,
        peakLinear: Float,
        isStableSongId: Boolean,
        isFinal: Boolean
    ): TrackLoudnessData {
        val data = TrackLoudnessData(
            songId = songId,
            measuredLufs = measuredLufs.coerceIn(-55f, 0f),
            peakLinear = peakLinear.coerceIn(0.01f, 2.0f),
            albumLufs = null,
            isFinal = isFinal
        )
        windowData[songId] = data
        if (isStableSongId && isFinal) {
            cache.put(
                songId = songId,
                entry = LoudnessCacheEntry(
                    measuredLufs = data.measuredLufs,
                    peakLinear = data.peakLinear,
                    albumLufs = Float.NaN,
                    fingerprint = 0L
                )
            )
        }
        return data
    }

    /**
     * Computes the effective gain in dB to apply for [track] in the current [queue] context,
     * honoring Normalization Mode (Off / Track / Album), Target LUFS, and -1.0 dBFS peak safety.
     */
    fun computeGainDbForTrack(
        track: Track,
        queue: List<Track>,
        currentIndex: Int
    ): Float? {
        if (mode == LoudnessNormalizationMode.OFF) return 0f
        val data = windowData[track.id] ?: cache.get(track.id)?.let {
            TrackLoudnessData(
                songId = track.id,
                measuredLufs = it.measuredLufs,
                peakLinear = it.peakLinear,
                albumLufs = it.albumLufs.takeIf { v -> v.isFinite() },
                isFinal = true
            ).also { loaded -> windowData[track.id] = loaded }
        } ?: return null

        val targetLufs = targetLevel.targetLufs
        return when (mode) {
            LoudnessNormalizationMode.OFF -> 0f
            LoudnessNormalizationMode.TRACK -> computeSafeGainDb(
                measuredLufs = data.measuredLufs,
                peakLinear = data.peakLinear,
                targetLufs = targetLufs
            )
            LoudnessNormalizationMode.ALBUM -> computeAlbumGainDb(
                track = track,
                queue = queue,
                currentIndex = currentIndex,
                targetLufs = targetLufs,
                analysisById = windowData
            ) ?: computeSafeGainDb(
                measuredLufs = data.measuredLufs,
                peakLinear = data.peakLinear,
                targetLufs = targetLufs
            )
        }
    }

    /**
     * Synchronizes the look-ahead window (`[current, next1, next2, next3]`) with the real play order.
     * - Cancels analysis of tracks that left the window and immediately frees their RAM entries.
     * - Analyzes the active track immediately (even on low battery) with a fast ~25s estimate callback
     *   followed by full-song refinement.
     * - Pre-analyzes upcoming local/offline tracks in the background (skipped on low battery / power-saver).
     */
    fun updateLookAheadWindow(
        queue: List<Track>,
        currentIndex: Int,
        repeatMode: RepeatMode,
        shuffleEnabled: Boolean,
        plannedShuffleNextIndex: Int?,
        onActiveTrackGainReady: (trackId: String, gainDb: Float, isQuickEstimate: Boolean) -> Unit
    ) {
        if (mode == LoudnessNormalizationMode.OFF) {
            cancelAllJobs()
            return
        }

        val lookAheadCount = if (preAnalyzeNext) DEFAULT_LOOK_AHEAD_COUNT else 0
        val windowTracks = computeLookAheadTracks(
            queue = queue,
            currentIndex = currentIndex,
            repeatMode = repeatMode,
            shuffleEnabled = shuffleEnabled,
            plannedShuffleNextIndex = plannedShuffleNextIndex,
            lookAheadCount = lookAheadCount
        )
        val windowIds = windowTracks.mapTo(HashSet()) { it.id }

        // 1. Cancel jobs & free temporary RAM for tracks that left the look-ahead window
        val staleJobIds = activeJobs.keys.filter { it !in windowIds }
        for (staleId in staleJobIds) {
            activeJobs.remove(staleId)?.cancel()
        }
        val staleDataIds = windowData.keys.filter { it !in windowIds }
        for (staleId in staleDataIds) {
            windowData.remove(staleId)
        }

        val batteryRestricted = isLowBatteryOrPowerSaver()

        // 2. Schedule analysis for each track in the window (active track first)
        windowTracks.forEachIndexed { offset, track ->
            val isActiveTrack = offset == 0
            if (!isActiveTrack && batteryRestricted) return@forEachIndexed

            val existing = windowData[track.id]
            if (existing != null && existing.isFinal) {
                if (isActiveTrack) {
                    computeGainDbForTrack(track, queue, currentIndex)?.let { gain ->
                        onActiveTrackGainReady(track.id, gain, false)
                    }
                }
                return@forEachIndexed
            }

            if (activeJobs[track.id]?.isActive == true) return@forEachIndexed

            val job = scope.launch {
                try {
                    prepareTrackLoudness(
                        track = track,
                        isActiveTrack = isActiveTrack,
                        onEstimate = { est ->
                            windowData[track.id] = est
                            if (isActiveTrack) {
                                computeGainDbForTrack(track, queue, currentIndex)?.let { gain ->
                                    onActiveTrackGainReady(track.id, gain, true)
                                }
                            }
                        }
                    )?.let { finalData ->
                        windowData[track.id] = finalData
                        if (isActiveTrack) {
                            computeGainDbForTrack(track, queue, currentIndex)?.let { gain ->
                                onActiveTrackGainReady(track.id, gain, false)
                            }
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    // Corrupt/unsupported file: skip normalization safely (neutral gain)
                } finally {
                    activeJobs.remove(track.id)
                }
            }
            activeJobs[track.id] = job
        }
    }

    private suspend fun prepareTrackLoudness(
        track: Track,
        isActiveTrack: Boolean,
        onEstimate: (TrackLoudnessData) -> Unit
    ): TrackLoudnessData? {
        // Resolve local/offline URI + file fingerprint (never download remote streams just to analyze)
        val localSource = resolveLocalAnalyzableUri(track) ?: run {
            // Remote stream: check stable cache hit only; live PCM / YouTube loudnessDb handles uncached streams
            val cached = cache.get(track.id)
            return cached?.let {
                TrackLoudnessData(
                    songId = track.id,
                    measuredLufs = it.measuredLufs,
                    peakLinear = it.peakLinear,
                    albumLufs = it.albumLufs.takeIf { v -> v.isFinite() },
                    isFinal = true
                )
            }
        }

        val (uriString, fingerprint) = localSource

        // 1. Check tiny LRU cache with file fingerprint (detects modified files automatically)
        cache.get(track.id, expectedFingerprint = fingerprint)?.let { cached ->
            return TrackLoudnessData(
                songId = track.id,
                measuredLufs = cached.measuredLufs,
                peakLinear = cached.peakLinear,
                albumLufs = cached.albumLufs.takeIf { v -> v.isFinite() },
                isFinal = true
            )
        }

        // 2. Check existing ReplayGain / R128 tags in file headers before decoding any audio
        LoudnessTagReader.readTags(appContext, uriString)?.let { tags ->
            val lufs = tags.trackLufs ?: tags.albumLufs
            if (lufs != null) {
                val peak = tags.trackPeakLinear ?: tags.albumPeakLinear ?: 0.95f
                val result = TrackLoudnessData(
                    songId = track.id,
                    measuredLufs = lufs,
                    peakLinear = peak,
                    albumLufs = tags.albumLufs,
                    isFinal = true
                )
                cache.put(
                    songId = track.id,
                    entry = LoudnessCacheEntry(
                        measuredLufs = result.measuredLufs,
                        peakLinear = result.peakLinear,
                        albumLufs = result.albumLufs ?: Float.NaN,
                        fingerprint = fingerprint
                    )
                )
                return result
            }
        }

        // 3. Stream-decode in small PCM chunks via MediaExtractor + MediaCodec into EbuR128Meter
        val measured = decodeAndMeasureStreaming(
            uriString = uriString,
            emitQuickEstimate = isActiveTrack,
            onQuickEstimate = { quickLufs, quickPeak ->
                onEstimate(
                    TrackLoudnessData(
                        songId = track.id,
                        measuredLufs = quickLufs,
                        peakLinear = quickPeak,
                        albumLufs = null,
                        isFinal = false
                    )
                )
            }
        ) ?: return null

        val finalData = TrackLoudnessData(
            songId = track.id,
            measuredLufs = measured.first,
            peakLinear = measured.second,
            albumLufs = null,
            isFinal = true
        )
        cache.put(
            songId = track.id,
            entry = LoudnessCacheEntry(
                measuredLufs = finalData.measuredLufs,
                peakLinear = finalData.peakLinear,
                albumLufs = Float.NaN,
                fingerprint = fingerprint
            )
        )
        return finalData
    }

    private suspend fun resolveLocalAnalyzableUri(track: Track): Pair<String, Long>? = withContext(Dispatchers.IO) {
        if (track.source == TrackSource.LOCAL_FILE && track.audioUrl.isNotBlank()) {
            val fp = computeUriFingerprint(track.audioUrl)
            return@withContext track.audioUrl to fp
        }
        // Check if this catalog track is downloaded offline on disk
        val entity = runCatching { shadeDao.getDownloadedTrack(track.id) }.getOrNull() ?: return@withContext null
        val file = OfflineStoragePaths.resolveAudioFile(appContext, entity.localAudioPath) ?: return@withContext null
        val fp = LoudnessGainCache.computeFileFingerprint(file.length(), file.lastModified())
        Uri.fromFile(file).toString() to fp
    }

    private fun computeUriFingerprint(uriString: String): Long {
        return runCatching {
            if (uriString.startsWith("file://", ignoreCase = true)) {
                val f = File(Uri.parse(uriString).path ?: return@runCatching 0L)
                LoudnessGainCache.computeFileFingerprint(f.length(), f.lastModified())
            } else {
                appContext.contentResolver.openAssetFileDescriptor(Uri.parse(uriString), "r")?.use { afd ->
                    LoudnessGainCache.computeFileFingerprint(afd.length.coerceAtLeast(0L), 0L)
                } ?: 0L
            }
        }.getOrDefault(0L)
    }

    /**
     * Decodes a local/offline audio file in streaming PCM chunks using Android's MediaExtractor + MediaCodec.
     * Never loads the full file into RAM and writes zero temporary files.
     */
    private suspend fun decodeAndMeasureStreaming(
        uriString: String,
        emitQuickEstimate: Boolean,
        onQuickEstimate: (lufs: Float, peak: Float) -> Unit
    ): Pair<Float, Float>? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            if (uriString.startsWith("file://", ignoreCase = true)) {
                val path = Uri.parse(uriString).path ?: return null
                extractor.setDataSource(path)
            } else {
                extractor.setDataSource(appContext, Uri.parse(uriString), null)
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
            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            if (sampleRate !in 8_000..384_000 || channels !in 1..8) return null
            var meter = EbuR128Meter(sampleRate, channels)

            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(format, null, null, 0)
                start()
            }

            val bufferInfo = MediaCodec.BufferInfo()
            var shortScratch = ShortArray(4096)
            var inputDone = false
            var outputDone = false
            var quickEmitted = false
            val decodeStartMs = System.currentTimeMillis()

            while (!outputDone) {
                coroutineContext.ensureActive()
                if (System.currentTimeMillis() - decodeStartMs > MAX_DECODE_WALL_TIME_MS ||
                    meter.processedSeconds >= MAX_ANALYZE_AUDIO_SECONDS
                ) {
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
                            meter.processPcm16(shortScratch, sampleCount)

                            if (emitQuickEstimate && !quickEmitted && meter.processedSeconds >= QUICK_ESTIMATE_SECONDS) {
                                quickEmitted = true
                                meter.computeIntegratedLufs()?.let { estLufs ->
                                    onQuickEstimate(estLufs, meter.maxPeakLinear.coerceAtLeast(0.01f))
                                }
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val newFmt = codec.outputFormat
                        val newRate = newFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        val newCh = newFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        if (newRate != sampleRate || newCh != channels) {
                            sampleRate = newRate
                            channels = newCh
                            meter = EbuR128Meter(sampleRate, channels)
                        }
                    }
                }
            }

            val finalLufs = meter.computeIntegratedLufs() ?: return null
            finalLufs to meter.maxPeakLinear.coerceAtLeast(0.01f)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun isLowBatteryOrPowerSaver(): Boolean {
        return runCatching {
            val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (pm?.isPowerSaveMode == true) return@runCatching true
            val batteryIntent = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                ?: return@runCatching false
            val status = batteryIntent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            if (isCharging) return@runCatching false
            val level = batteryIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = batteryIntent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            val pct = (level * 100) / scale
            pct in 0..19
        }.getOrDefault(false)
    }

    private fun cancelAllJobs() {
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
    }

    fun release() {
        cancelAllJobs()
        windowData.clear()
        cache.flush()
        scope.cancel()
        analysisExecutor.shutdownNow()
    }

    companion object {
        const val DEFAULT_LOOK_AHEAD_COUNT = 3
        const val PEAK_CEILING_DBFS = -1.0f
        const val MAX_POSITIVE_GAIN_DB = 12.0f
        const val MAX_NEGATIVE_GAIN_DB = -18.0f
        private const val QUICK_ESTIMATE_SECONDS = 25.0
        private const val MAX_DECODE_WALL_TIME_MS = 20_000L
        private const val MAX_ANALYZE_AUDIO_SECONDS = 20.0 * 60.0

        /**
         * Core gain calculation with strict clipping protection:
         * `gain_dB = targetLUFS - measuredLUFS`, clamped so `peak_dBFS + gain_dB <= -1.0 dBFS`.
         */
        fun computeSafeGainDb(
            measuredLufs: Float,
            peakLinear: Float,
            targetLufs: Float = LoudnessTargetLevel.NORMAL.targetLufs
        ): Float {
            if (!measuredLufs.isFinite() || measuredLufs <= -68.0f) return 0f
            val rawGainDb = targetLufs - measuredLufs
            val safePeak = peakLinear.takeIf { it.isFinite() && it > 0f } ?: 1.0f
            val peakDbfs = (20.0 * log10(safePeak.toDouble())).toFloat()
            val maxSafeGainDb = PEAK_CEILING_DBFS - peakDbfs
            return min(rawGainDb, maxSafeGainDb).coerceIn(MAX_NEGATIVE_GAIN_DB, MAX_POSITIVE_GAIN_DB)
        }

        /**
         * Album mode gain:
         * 1. Uses embedded album loudness tag (`albumLufs`) if present.
         * 2. Otherwise, if the queue is playing a contiguous album (≥ 2 adjacent tracks with the
         *    same non-blank album name), averages their analyzed LUFS so quiet intros & dynamics
         *    inside the album are preserved.
         * 3. Always applies peak clipping protection for the active track (`peak + gain <= -1 dBFS`).
         */
        fun computeAlbumGainDb(
            track: Track,
            queue: List<Track>,
            currentIndex: Int,
            targetLufs: Float,
            analysisById: Map<String, TrackLoudnessData>
        ): Float? {
            val activeData = analysisById[track.id] ?: return null
            activeData.albumLufs?.takeIf { it.isFinite() }?.let { taggedAlbumLufs ->
                return computeSafeGainDb(taggedAlbumLufs, activeData.peakLinear, targetLufs)
            }

            val albumName = track.album.trim()
            if (albumName.isBlank() || currentIndex !in queue.indices) {
                return computeSafeGainDb(activeData.measuredLufs, activeData.peakLinear, targetLufs)
            }

            // Collect contiguous tracks around currentIndex belonging to the same album
            var start = currentIndex
            while (start > 0 && queue[start - 1].album.trim().equals(albumName, ignoreCase = true)) {
                start--
            }
            var end = currentIndex
            while (end < queue.lastIndex && queue[end + 1].album.trim().equals(albumName, ignoreCase = true)) {
                end++
            }

            if (end - start + 1 < 2) {
                return computeSafeGainDb(activeData.measuredLufs, activeData.peakLinear, targetLufs)
            }

            val albumLufsValues = (start..end).mapNotNull { idx ->
                analysisById[queue[idx].id]?.measuredLufs?.takeIf { it.isFinite() && it > -68.0f }
            }
            if (albumLufsValues.isEmpty()) {
                return computeSafeGainDb(activeData.measuredLufs, activeData.peakLinear, targetLufs)
            }

            val avgAlbumLufs = albumLufsValues.average().toFloat()
            return computeSafeGainDb(avgAlbumLufs, activeData.peakLinear, targetLufs)
        }

        /**
         * Returns `[current, next1, ..., nextN]` following the real play order
         * (including repeat-one, repeat-all, and shuffle with planned next index).
         */
        fun computeLookAheadTracks(
            queue: List<Track>,
            currentIndex: Int,
            repeatMode: RepeatMode,
            shuffleEnabled: Boolean,
            plannedShuffleNextIndex: Int? = null,
            lookAheadCount: Int = DEFAULT_LOOK_AHEAD_COUNT
        ): List<Track> {
            if (queue.isEmpty() || currentIndex !in queue.indices) return emptyList()
            val result = mutableListOf<Track>()
            val seenIds = HashSet<String>()

            fun addIndex(idx: Int) {
                val t = queue.getOrNull(idx) ?: return
                if (seenIds.add(t.id)) result.add(t)
            }

            addIndex(currentIndex)
            if (lookAheadCount <= 0 || repeatMode == RepeatMode.ONE || queue.size <= 1) {
                return result
            }

            if (shuffleEnabled) {
                if (plannedShuffleNextIndex != null &&
                    plannedShuffleNextIndex in queue.indices &&
                    plannedShuffleNextIndex != currentIndex
                ) {
                    addIndex(plannedShuffleNextIndex)
                }
                // Include up to lookAheadCount upcoming candidates from the queue for shuffle readiness
                var offset = 1
                while (result.size < lookAheadCount + 1 && offset < queue.size) {
                    val idx = (currentIndex + offset) % queue.size
                    addIndex(idx)
                    offset++
                }
                return result
            }

            for (step in 1..lookAheadCount) {
                val nextIdx = currentIndex + step
                when {
                    nextIdx < queue.size -> addIndex(nextIdx)
                    repeatMode == RepeatMode.ALL -> addIndex(nextIdx % queue.size)
                }
            }
            return result
        }
    }
}
