package com.example.importer

import android.content.Context
import com.example.data.remote.NewPipeStreamClient
import com.example.data.remote.RuntimeComponentsManager
import com.example.model.Track
import com.example.model.TrackSource
import com.example.security.InputSanitizer
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem

/**
 * Imports public YouTube / YouTube Music playlists:
 * 1. Primary: NewPipeExtractor `PlaylistInfo.getInfo(url)` + `PlaylistInfo.getMoreItems(...)` paging.
 * 2. Fallback: `youtubedl-android` (`yt-dlp --flat-playlist -J`) if NewPipe fails.
 *
 * Tracks already carry a YouTube `videoId`, so no search matching step is required.
 */
class YouTubePlaylistImporter(
    private val context: Context,
    private val newPipeClient: NewPipeStreamClient = NewPipeStreamClient()
) {

    suspend fun importPlaylist(canonicalUrl: String): ImportedPlaylistDraft = withContext(Dispatchers.IO) {
        // Trigger NewPipe initialization via existing client
        runCatching { newPipeClient.searchSongs("a", limit = 1) }

        val viaNewPipe = runCatching { fetchWithNewPipe(canonicalUrl) }.getOrNull()
        if (viaNewPipe != null && viaNewPipe.items.isNotEmpty()) {
            return@withContext viaNewPipe
        }

        val viaYtDlp = runCatching { fetchWithYtDlp(canonicalUrl) }.getOrNull()
        if (viaYtDlp != null && viaYtDlp.items.isNotEmpty()) {
            return@withContext viaYtDlp
        }

        throw IllegalStateException(
            "Couldn't read this YouTube playlist. Make sure it is public (not private) and try again."
        )
    }

    private suspend fun fetchWithNewPipe(canonicalUrl: String): ImportedPlaylistDraft {
        val info = PlaylistInfo.getInfo(ServiceList.YouTube, canonicalUrl)
        val playlistName = info.name?.trim()?.takeIf { it.isNotBlank() } ?: "YouTube Playlist"
        val owner = info.uploaderName?.trim().orEmpty()
        val coverUrl = info.thumbnails.maxByOrNull { it.width }?.url.orEmpty()

        val collected = mutableListOf<ImportedTrackItem>()
        val seenIds = HashSet<String>()

        fun appendItems(items: List<StreamInfoItem>) {
            for (item in items) {
                val videoId = extractVideoIdFromUrl(item.url) ?: continue
                if (!seenIds.add(videoId)) continue
                val title = item.name?.trim().orEmpty()
                if (title.isBlank() || title.equals("[Private video]", ignoreCase = true) ||
                    title.equals("[Deleted video]", ignoreCase = true)
                ) continue
                val artist = item.uploaderName?.trim()
                    ?.removeSuffix(" - Topic")
                    ?.takeIf { it.isNotBlank() } ?: "Unknown Artist"
                val thumb = item.thumbnails.maxByOrNull { it.width }?.url
                    ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
                val durationMs = if (item.duration > 0L) item.duration * 1000L else 0L

                val track = Track(
                    id = "yt_$videoId",
                    title = title,
                    artist = artist,
                    album = playlistName,
                    artworkUrl = thumb,
                    pipedVideoId = videoId,
                    durationMs = durationMs,
                    source = TrackSource.MUSIC_CATALOG
                )
                collected.add(
                    ImportedTrackItem(
                        source = SourcePlaylistTrack(
                            sourceId = videoId,
                            title = title,
                            artist = artist,
                            album = playlistName,
                            durationMs = durationMs,
                            coverUrl = thumb,
                            directVideoId = videoId
                        ),
                        matchedTrack = track,
                        matchScore = 1.0,
                        status = TrackMatchStatus.MATCHED
                    )
                )
            }
        }

        appendItems(info.relatedItems.filterIsInstance<StreamInfoItem>())

        var nextPage = info.nextPage
        var pageGuard = 0
        while (nextPage != null && pageGuard < MAX_PAGES) {
            currentCoroutineContext().ensureActive()
            pageGuard++
            val more = runCatching {
                PlaylistInfo.getMoreItems(ServiceList.YouTube, canonicalUrl, nextPage)
            }.getOrNull() ?: break
            appendItems(more.items.filterIsInstance<StreamInfoItem>())
            nextPage = if (more.hasNextPage()) more.nextPage else null
        }

        return ImportedPlaylistDraft(
            name = playlistName,
            owner = owner,
            coverUrl = coverUrl.ifBlank { collected.firstOrNull()?.matchedTrack?.artworkUrl.orEmpty() },
            source = ImportedSource.YOUTUBE,
            items = collected
        )
    }

    private suspend fun fetchWithYtDlp(canonicalUrl: String): ImportedPlaylistDraft? {
        val runtime = RuntimeComponentsManager.getInstance(context)
        if (!runtime.ensureYtDlpReady()) return null
        currentCoroutineContext().ensureActive()

        val req = YoutubeDLRequest(canonicalUrl).apply {
            addOption("--flat-playlist")
            addOption("-J")
            addOption("--no-warnings")
        }
        val response = YoutubeDL.getInstance().execute(req)
        val out = response.out?.trim().orEmpty()
        if (out.isBlank()) return null

        val root = runCatching { JSONObject(out) }.getOrNull() ?: return null
        val playlistName = root.optString("title", "").trim().ifBlank { "YouTube Playlist" }
        val owner = root.optString("uploader", "").trim()
        val entries = root.optJSONArray("entries") ?: return null

        val items = mutableListOf<ImportedTrackItem>()
        val seenIds = HashSet<String>()
        for (i in 0 until entries.length()) {
            val e = entries.optJSONObject(i) ?: continue
            val videoId = e.optString("id", "").trim()
            if (!InputSanitizer.isValidYouTubeVideoId(videoId) || !seenIds.add(videoId)) continue
            val title = e.optString("title", "").trim()
            if (title.isBlank() || title.equals("[Private video]", ignoreCase = true) ||
                title.equals("[Deleted video]", ignoreCase = true)
            ) continue
            val artist = e.optString("uploader", "")
                .ifBlank { e.optString("channel", "") }
                .trim()
                .removeSuffix(" - Topic")
                .ifBlank { "Unknown Artist" }
            val durationMs = (e.optDouble("duration", 0.0) * 1000.0).toLong().coerceAtLeast(0L)
            val thumb = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
            val track = Track(
                id = "yt_$videoId",
                title = title,
                artist = artist,
                album = playlistName,
                artworkUrl = thumb,
                pipedVideoId = videoId,
                durationMs = durationMs,
                source = TrackSource.MUSIC_CATALOG
            )
            items.add(
                ImportedTrackItem(
                    source = SourcePlaylistTrack(
                        sourceId = videoId,
                        title = title,
                        artist = artist,
                        album = playlistName,
                        durationMs = durationMs,
                        coverUrl = thumb,
                        directVideoId = videoId
                    ),
                    matchedTrack = track,
                    matchScore = 1.0,
                    status = TrackMatchStatus.MATCHED
                )
            )
        }

        return ImportedPlaylistDraft(
            name = playlistName,
            owner = owner,
            coverUrl = items.firstOrNull()?.matchedTrack?.artworkUrl.orEmpty(),
            source = ImportedSource.YOUTUBE,
            items = items
        )
    }

    private fun extractVideoIdFromUrl(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return PlaylistUrlParser.extractYouTubeVideoId(url)
            ?.takeIf { InputSanitizer.isValidYouTubeVideoId(it) }
    }

    companion object {
        private const val MAX_PAGES = 30 // up to ~3,000 tracks
    }
}
