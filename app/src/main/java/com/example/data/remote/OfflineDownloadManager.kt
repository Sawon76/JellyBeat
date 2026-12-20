package com.example.data.remote

import android.content.Context
import android.media.MediaMetadataRetriever
import androidx.compose.runtime.Immutable
import com.example.data.local.DownloadedTrackEntity
import com.example.data.local.OfflineStoragePaths
import com.example.data.local.ShadeDao
import com.example.model.SyncedLyrics
import com.example.model.Track
import com.example.model.TrackSource
import com.example.security.InputSanitizer
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class DownloadStatus {
    QUEUED,
    DOWNLOADING
}

@Immutable
data class DownloadTaskState(
    val trackId: String,
    val title: String,
    val artist: String,
    val artworkUrl: String,
    val status: DownloadStatus,
    val progress: Float = 0f
)

/**
 * Downloads online tracks for 100% offline playback (audio + cover artwork + synced `.lrc` lyrics)
 * using the existing [StreamSourceRouter] (InnerTube / InnerTubeX + NewPipeExtractor) with
 * `yt-dlp` / `FFmpeg` fallback for HLS remuxing.
 */
class OfflineDownloadManager private constructor(
    context: Context,
    private val dao: ShadeDao
) {
    private val appContext: Context = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val downloadSemaphore = Semaphore(2)

    private val streamRouter = StreamSourceRouter(appContext)
    private val innerTubeClient = YouTubeInnerTubeClient()
    private val lrcLibClient = LrcLibClient()
    private val runtimeManager = RuntimeComponentsManager.getInstance(appContext)

    private val downloadHttpClient: OkHttpClient = SharedHttpClient.fast.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    private val rootDir: File
        get() = File(appContext.filesDir, "offline_downloads")

    private val audioDir: File
        get() = File(rootDir, "audio")

    private val artworkDir: File
        get() = File(rootDir, "artwork")

    private val stagingDir: File
        get() = File(appContext.cacheDir, "offline_staging")

    private val _activeDownloads = MutableStateFlow<Map<String, DownloadTaskState>>(emptyMap())
    val activeDownloads: StateFlow<Map<String, DownloadTaskState>> = _activeDownloads.asStateFlow()

    private val activeJobs = ConcurrentHashMap<String, Job>()

    fun enqueueDownload(
        track: Track,
        preferLowBitrate: Boolean = false,
        onComplete: ((Boolean, Track) -> Unit)? = null
    ) {
        if (track.source == TrackSource.LOCAL_FILE) return
        if (activeJobs.containsKey(track.id)) return

        _activeDownloads.update { current ->
            current + (
                track.id to DownloadTaskState(
                    trackId = track.id,
                    title = track.title,
                    artist = track.artist,
                    artworkUrl = track.artworkUrl,
                    status = DownloadStatus.QUEUED,
                    progress = 0f
                )
            )
        }

        val job = scope.launch {
            var success = false
            try {
                val existing = dao.getDownloadedTrack(track.id)
                if (existing != null && OfflineStoragePaths.resolveAudioFile(appContext, existing.localAudioPath) != null) {
                    success = true
                    return@launch
                }

                downloadSemaphore.withPermit {
                    var attempt = 0
                    while (attempt < 3 && !success) {
                        if (attempt > 0) {
                            delay(1500L * attempt)
                        }
                        updateProgress(track.id, DownloadStatus.DOWNLOADING, 0.02f)
                        success = performDownload(track, preferLowBitrate)
                        attempt++
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                success = false
            } finally {
                activeJobs.remove(track.id)
                _activeDownloads.update { it - track.id }
            }
            onComplete?.invoke(success, track)
        }
        activeJobs[track.id] = job
    }

    fun enqueueBatchDownload(
        tracks: List<Track>,
        preferLowBitrate: Boolean = false
    ) {
        tracks.forEach { track ->
            if (track.source == TrackSource.MUSIC_CATALOG) {
                enqueueDownload(track, preferLowBitrate = preferLowBitrate)
            }
        }
    }

    fun cancelDownload(trackId: String) {
        runCatching { YoutubeDL.getInstance().destroyProcessById("dl_$trackId") }
        activeJobs.remove(trackId)?.cancel()
        _activeDownloads.update { it - trackId }
        val stem = safeFileStem(trackId)
        stagingDir.listFiles()?.forEach { f ->
            if (f.name.startsWith(stem)) runCatching { f.delete() }
        }
    }

    suspend fun removeDownload(trackId: String) = withContext(Dispatchers.IO) {
        cancelDownload(trackId)
        val existing = dao.getDownloadedTrack(trackId)
        if (existing != null) {
            if (existing.localAudioPath.isNotBlank()) {
                runCatching { File(existing.localAudioPath).delete() }
                runCatching { OfflineStoragePaths.resolveAudioFile(appContext, existing.localAudioPath)?.delete() }
            }
            if (existing.localArtworkPath.isNotBlank()) {
                runCatching { File(existing.localArtworkPath).delete() }
                runCatching { OfflineStoragePaths.resolveArtworkFile(appContext, existing.localArtworkPath)?.delete() }
            }
            dao.deleteDownloadedTrack(trackId)
        } else {
            val stem = safeFileStem(trackId)
            audioDir.listFiles()?.forEach { f ->
                if (f.nameWithoutExtension == stem) runCatching { f.delete() }
            }
            artworkDir.listFiles()?.forEach { f ->
                if (f.nameWithoutExtension == stem) runCatching { f.delete() }
            }
        }
    }

    private suspend fun performDownload(
        track: Track,
        preferLowBitrate: Boolean = false
    ): Boolean = coroutineScope {
        audioDir.mkdirs()
        artworkDir.mkdirs()
        stagingDir.mkdirs()

        val stem = safeFileStem(track.id)

        // Fetch cover art + synced LRCLib lyrics concurrently with the audio stream
        val artworkDeferred = async {
            downloadArtworkToDisk(track.artworkUrl, stem)
        }
        val lyricsDeferred = async {
            runCatching { lrcLibClient.fetchLyrics(track) }.getOrNull()
        }

        val downloadedAudio = downloadAudioStreamToDisk(track, stem, preferLowBitrate)
        if (downloadedAudio == null) {
            artworkDeferred.cancel()
            lyricsDeferred.cancel()
            return@coroutineScope false
        }

        updateProgress(track.id, DownloadStatus.DOWNLOADING, 0.98f)
        val localArtworkFile = runCatching { artworkDeferred.await() }.getOrNull()
        val syncedLyrics = runCatching { lyricsDeferred.await() }.getOrNull()
        val serializedLyrics = serializeLyrics(syncedLyrics)

        val entity = DownloadedTrackEntity(
            id = track.id,
            title = track.title,
            artist = track.artist,
            album = track.album,
            artworkUrl = track.artworkUrl,
            localArtworkPath = localArtworkFile?.absolutePath.orEmpty(),
            localAudioPath = downloadedAudio.file.absolutePath,
            localLrcContent = serializedLyrics,
            lyricsSynced = syncedLyrics?.synced == true && syncedLyrics.lines.isNotEmpty(),
            lyricsInstrumental = syncedLyrics?.instrumental == true,
            durationMs = downloadedAudio.durationMs,
            genre = track.genre,
            codecBadge = downloadedAudio.codecBadge,
            bitrateKbps = downloadedAudio.bitrateKbps,
            fileSizeBytes = downloadedAudio.file.length(),
            isExplicit = track.isExplicit,
            releaseYear = track.releaseYear,
            videoId = downloadedAudio.videoId
        )

        dao.insertDownloadedTrack(entity)
        updateProgress(track.id, DownloadStatus.DOWNLOADING, 1f)
        true
    }

    private data class DownloadedAudioResult(
        val file: File,
        val codecBadge: String,
        val bitrateKbps: Int,
        val durationMs: Long,
        val videoId: String
    )

    private suspend fun downloadAudioStreamToDisk(
        track: Track,
        stem: String,
        preferLowBitrate: Boolean = false
    ): DownloadedAudioResult? {
        val triedProviders = mutableSetOf<String>()
        var knownVideoId = track.youtubeVideoId()

        // 1. Primary path: resolve via StreamSourceRouter (InnerTube / InnerTubeX + NewPipeExtractor)
        repeat(3) {
            if (!streamRouter.hasRemainingProviders(triedProviders)) return@repeat
            val resolved = runCatching {
                streamRouter.resolveNextStream(
                    track = track,
                    skipProviders = triedProviders.toSet(),
                    tryHard = true,
                    onTryingAnotherSource = {}
                )
            }.getOrNull() ?: return@repeat

            if (resolved.pipedVideoId.isNotBlank()) {
                knownVideoId = resolved.pipedVideoId
            }

            if (!isHlsUrl(resolved.streamUrl)) {
                val ext = when (resolved.codecBadge.uppercase(Locale.US)) {
                    "OPUS", "WEBM" -> "webm"
                    else -> "m4a"
                }
                val stagingFile = File(stagingDir, "${stem}_http.$ext")
                val ok = downloadProgressiveHttpStream(
                    trackId = track.id,
                    url = resolved.streamUrl,
                    headers = resolved.headers,
                    destFile = stagingFile
                )
                if (ok && stagingFile.length() >= MIN_AUDIO_BYTES) {
                    // Clean any older extension files for the same track stem
                    audioDir.listFiles()?.forEach { old ->
                        if (old.nameWithoutExtension == stem) runCatching { old.delete() }
                    }
                    val finalFile = File(audioDir, "$stem.$ext")
                    if (!stagingFile.renameTo(finalFile)) {
                        stagingFile.copyTo(finalFile, overwrite = true)
                        stagingFile.delete()
                    }
                    val finalDuration = if (resolved.durationMs > 0L) {
                        resolved.durationMs
                    } else {
                        probeAudioDurationMs(finalFile).takeIf { it > 0L } ?: track.durationMs
                    }
                    return DownloadedAudioResult(
                        file = finalFile,
                        codecBadge = resolved.codecBadge,
                        bitrateKbps = resolved.bitrateKbps.takeIf { it > 0 } ?: 128,
                        durationMs = finalDuration,
                        videoId = knownVideoId
                    )
                }
                runCatching { stagingFile.delete() }
            }

            triedProviders.add(resolved.providerId)
        }

        // 2. Fallback / HLS remux path via yt-dlp + FFmpeg
        if (!runtimeManager.ensureYtDlpReady()) return null
        val videoId = knownVideoId.ifBlank {
            runCatching { innerTubeClient.findVideoIds(track, tryHard = true).firstOrNull().orEmpty() }
                .getOrDefault("")
        }
        if (!InputSanitizer.isValidYouTubeVideoId(videoId)) return null

        stagingDir.listFiles()?.forEach { f ->
            if (f.name.startsWith("${stem}_ytdl")) runCatching { f.delete() }
        }
        val outTemplate = File(stagingDir, "${stem}_ytdl.%(ext)s").absolutePath
        val processId = "dl_${track.id}"

        val ytdlOk = runCatching {
            val formatSelector = if (preferLowBitrate) {
                "bestaudio[abr<=128]/bestaudio[ext=m4a][protocol^=http]/bestaudio[ext=m4a]/bestaudio/best"
            } else {
                "bestaudio[ext=m4a][protocol^=http]/bestaudio[protocol^=http]/bestaudio[ext=m4a]/bestaudio/best"
            }
            val req = YoutubeDLRequest("https://www.youtube.com/watch?v=$videoId").apply {
                addOption("-f", formatSelector)
                addOption("--no-playlist")
                addOption("--no-part")
                addOption("-o", outTemplate)
            }
            YoutubeDL.getInstance().execute(req, processId) { progress, _, _ ->
                if (progress >= 0f) {
                    val mapped = (0.05f + (progress / 100f) * 0.90f).coerceIn(0.05f, 0.95f)
                    updateProgress(track.id, DownloadStatus.DOWNLOADING, mapped)
                }
            }
            true
        }.getOrDefault(false)

        if (!ytdlOk) return null

        val produced = stagingDir.listFiles()
            ?.firstOrNull { it.name.startsWith("${stem}_ytdl.") && it.length() >= MIN_AUDIO_BYTES }
            ?: return null

        val ext = produced.extension.lowercase(Locale.US).ifBlank { "m4a" }
        audioDir.listFiles()?.forEach { old ->
            if (old.nameWithoutExtension == stem) runCatching { old.delete() }
        }
        val finalFile = File(audioDir, "$stem.$ext")
        if (!produced.renameTo(finalFile)) {
            produced.copyTo(finalFile, overwrite = true)
            produced.delete()
        }

        val badge = if (ext == "webm" || ext == "opus") "OPUS" else "M4A"
        val probedDuration = probeAudioDurationMs(finalFile).takeIf { it > 0L } ?: track.durationMs
        val estBitrate = if (probedDuration > 0L) {
            ((finalFile.length() * 8L) / probedDuration).toInt().coerceIn(64, 320)
        } else {
            128
        }

        return DownloadedAudioResult(
            file = finalFile,
            codecBadge = badge,
            bitrateKbps = estBitrate,
            durationMs = probedDuration,
            videoId = videoId
        )
    }

    private fun downloadProgressiveHttpStream(
        trackId: String,
        url: String,
        headers: Map<String, String>,
        destFile: File
    ): Boolean {
        if (!InputSanitizer.isSafeHttpsUrl(url)) return false
        val ua = headers.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
            ?.value?.takeIf { it.isNotBlank() }
            ?: StreamSourceRouter.USER_AGENT

        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", ua)
            .header("Range", "bytes=0-")

        headers.forEach { (k, v) ->
            if (!k.equals("User-Agent", ignoreCase = true) && !k.equals("Range", ignoreCase = true)) {
                reqBuilder.header(k, v)
            }
        }

        return runCatching {
            downloadHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.code != 200 && resp.code != 206) return@use false
                val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.US)
                if (contentType.startsWith("text/")) return@use false
                val body = resp.body ?: return@use false
                val totalBytes = body.contentLength()
                if (totalBytes > MAX_AUDIO_DOWNLOAD_BYTES) return@use false

                var downloadedBytes = 0L
                var lastUiUpdateMs = 0L
                val buf = ByteArray(64 * 1024)

                FileOutputStream(destFile).use { out ->
                    val input = body.byteStream()
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        downloadedBytes += n
                        if (downloadedBytes > MAX_AUDIO_DOWNLOAD_BYTES) return@use false
                        out.write(buf, 0, n)

                        val now = System.currentTimeMillis()
                        if (totalBytes > 0L && now - lastUiUpdateMs >= 80L) {
                            lastUiUpdateMs = now
                            val frac = (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                            updateProgress(trackId, DownloadStatus.DOWNLOADING, 0.04f + frac * 0.91f)
                        }
                    }
                }

                if (totalBytes > 0L && downloadedBytes < totalBytes) {
                    false
                } else {
                    downloadedBytes >= MIN_AUDIO_BYTES
                }
            }
        }.getOrDefault(false)
    }

    private fun downloadArtworkToDisk(artworkUrl: String, stem: String): File? {
        if (!InputSanitizer.isSafeHttpsUrl(artworkUrl)) return null
        val dest = File(artworkDir, "$stem.jpg")
        val req = Request.Builder()
            .url(artworkUrl)
            .header("User-Agent", StreamSourceRouter.USER_AGENT)
            .build()
        val ok = runCatching {
            SharedHttpClient.fast.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use false
                val body = resp.body ?: return@use false
                if (body.contentLength() > MAX_ARTWORK_BYTES) return@use false
                var total = 0L
                val buf = ByteArray(16 * 1024)
                FileOutputStream(dest).use { out ->
                    val input = body.byteStream()
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > MAX_ARTWORK_BYTES) return@use false
                        out.write(buf, 0, n)
                    }
                }
                total >= 512L
            }
        }.getOrDefault(false)
        if (!ok) {
            runCatching { dest.delete() }
            return null
        }
        return if (dest.exists()) dest else null
    }

    private fun probeAudioDurationMs(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Throwable) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun updateProgress(trackId: String, status: DownloadStatus, progress: Float) {
        _activeDownloads.update { current ->
            val existing = current[trackId] ?: return@update current
            current + (trackId to existing.copy(status = status, progress = progress.coerceIn(0f, 1f)))
        }
    }

    private fun isHlsUrl(url: String): Boolean {
        return url.contains(".m3u8", ignoreCase = true) || url.contains("/manifest/hls", ignoreCase = true)
    }

    private fun safeFileStem(trackId: String): String {
        return trackId.replace(Regex("""[^A-Za-z0-9._-]"""), "_").take(80).ifBlank { "track" }
    }

    companion object {
        private const val MIN_AUDIO_BYTES = 32_768L
        private const val MAX_AUDIO_DOWNLOAD_BYTES = 100L * 1024L * 1024L
        private const val MAX_ARTWORK_BYTES = 5L * 1024L * 1024L

        fun serializeLyrics(lyrics: SyncedLyrics?): String {
            if (lyrics == null || lyrics.instrumental) return ""
            if (lyrics.synced && lyrics.lines.isNotEmpty()) {
                return buildString {
                    lyrics.lines.forEach { line ->
                        val t = line.timeMs.coerceAtLeast(0L)
                        val min = t / 60_000L
                        val sec = (t / 1_000L) % 60L
                        val cs = (t % 1_000L) / 10L
                        append(String.format(Locale.US, "[%02d:%02d.%02d] %s\n", min, sec, cs, line.text))
                    }
                }.trim()
            }
            return lyrics.plainText.ifBlank {
                lyrics.lines.joinToString("\n") { it.text }
            }.trim()
        }

        @Volatile
        private var instance: OfflineDownloadManager? = null

        fun getInstance(context: Context, dao: ShadeDao): OfflineDownloadManager {
            return instance ?: synchronized(this) {
                instance ?: OfflineDownloadManager(context.applicationContext, dao).also { instance = it }
            }
        }
    }
}
