package com.example.data.remote

import android.content.Context
import com.example.model.Track
import com.example.security.InputSanitizer
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Fallback audio stream extractor powered by yt-dlp + FFmpeg (`youtubedl-android`).
 * Runtime archives (`python`, `yt-dlp`, `ffmpeg`) are downloaded on first launch and
 * silently auto-updated in the background by [RuntimeComponentsManager].
 */
class YtDlpStreamClient(context: Context) {

    private val runtimeManager = RuntimeComponentsManager.getInstance(context)

    suspend fun resolveStream(track: Track, videoIds: List<String>): ExtractedAudioStream? =
        withContext(Dispatchers.IO) {
            if (!runtimeManager.ensureYtDlpReady()) return@withContext null
            for (rawVideoId in videoIds) {
                val videoId = rawVideoId.trim()
                if (!InputSanitizer.isValidYouTubeVideoId(videoId)) continue
                val info = runCatching {
                    val req = YoutubeDLRequest("https://www.youtube.com/watch?v=$videoId").apply {
                        addOption("-f", "bestaudio[ext=m4a]/bestaudio/best")
                        addOption("--no-playlist")
                    }
                    YoutubeDL.getInstance().getInfo(req)
                }.getOrNull() ?: continue

                val selectedFormat = info.requestedFormats?.firstOrNull { !it.url.isNullOrBlank() }
                    ?: info.formats?.firstOrNull { it.formatId == info.formatId && !it.url.isNullOrBlank() }
                    ?: info.formats?.lastOrNull {
                        !it.url.isNullOrBlank() && !it.acodec.equals("none", ignoreCase = true)
                    }

                val streamUrl = info.url?.takeIf { it.startsWith("http") }
                    ?: selectedFormat?.url?.takeIf { it.startsWith("http") }
                    ?: info.manifestUrl?.takeIf { it.startsWith("http") }
                    ?: continue

                val ext = (info.ext ?: selectedFormat?.ext).orEmpty().lowercase()
                val badge = when {
                    streamUrl.contains(".m3u8", ignoreCase = true) -> "HLS"
                    ext == "m4a" || ext == "mp4" -> "M4A"
                    ext == "webm" || ext == "opus" -> "OPUS"
                    else -> "AUDIO"
                }
                val bitrate = (selectedFormat?.abr?.takeIf { it > 0 }
                    ?: selectedFormat?.tbr?.takeIf { it > 0 }
                    ?: 128).coerceIn(64, 320)
                val headers = info.httpHeaders
                    ?.takeIf { it.isNotEmpty() }
                    ?: selectedFormat?.httpHeaders.orEmpty()
                val durationMs = if (info.duration > 0) info.duration.toLong() * 1000L else track.durationMs

                return@withContext ExtractedAudioStream(
                    videoId = videoId,
                    streamUrl = streamUrl,
                    headers = headers,
                    codecBadge = badge,
                    bitrateKbps = bitrate,
                    durationMs = durationMs
                )
            }
            null
        }
}
