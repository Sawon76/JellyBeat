package com.example.media

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaConstants
import com.example.audio.ShortSongFilter
import com.example.data.local.OfflineStoragePaths
import com.example.data.local.PreferencesRepository
import com.example.data.local.ShadeDao
import com.example.data.local.toTrack
import com.example.data.remote.MusicCatalogClient
import com.example.model.Track
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Android Auto & Bluetooth AVRCP Browse Tree (Media3 MediaLibraryService).
 *
 * Strictly follows Android Auto driver-distraction guidelines:
 * - 4 top-level tabs (max depth 3):
 *     1. Home / Recently Played
 *     2. Library (Playlists, Favorites, Downloads, Local Files)
 *     3. Smart Playlist
 *     4. Downloads (quick offline tab)
 * - Proper `isBrowsable` / `isPlayable` flags + grid/list content-style hints.
 * - Offline-friendly: prefers downloaded & local items when offline.
 * - Voice search: supports "play [query] on JellyBeat" and empty-query "play something".
 */
@OptIn(UnstableApi::class)
class AndroidAutoBrowseTree(
    private val context: Context,
    private val dao: ShadeDao,
    private val prefs: PreferencesRepository,
    private val catalogClient: MusicCatalogClient = MusicCatalogClient()
) {

    fun rootItem(): MediaItem = buildFolder(
        id = ROOT_ID,
        title = "JellyBeat",
        mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
        browsableStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM,
        playableStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
    )

    suspend fun getChildren(parentId: String): ImmutableList<MediaItem> = withContext(Dispatchers.IO) {
        val items = when {
            parentId == ROOT_ID -> listOf(
                buildFolder(TAB_HOME, "Recently Played", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                buildFolder(
                    TAB_LIBRARY,
                    "Library",
                    MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS,
                    browsableStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM
                ),
                buildFolder(TAB_SMART, "Smart Playlist", MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                buildFolder(TAB_DOWNLOADS, "Downloads", MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS)
            )

            parentId == TAB_HOME -> {
                val userSettings = prefs.settings.first()
                val disliked = userSettings.blockedSmartTrackIds
                val recent = ShortSongFilter.filterTracks(
                    dao.getPlayHistorySnapshot().take(25).map { it.toTrack() },
                    userSettings.hideShortSongsEnabled,
                    userSettings.minSongDurationMs
                ).filterNot { it.id in disliked }
                val list = if (isOnline()) {
                    recent.ifEmpty {
                        ShortSongFilter.filterTracks(
                            dao.observeDownloadedTracks().first().map { OfflineStoragePaths.toResolvedTrack(context, it) },
                            userSettings.hideShortSongsEnabled,
                            userSettings.minSongDurationMs
                        )
                    }
                } else {
                    val dl = dao.observeDownloadedTracks().first().map { OfflineStoragePaths.toResolvedTrack(context, it) }
                    val local = dao.observeLocalFiles().first().map { it.toTrack() }
                    ShortSongFilter.filterTracks(
                        (dl + local).distinctBy { it.id },
                        userSettings.hideShortSongsEnabled,
                        userSettings.minSongDurationMs
                    )
                }
                list.take(25).map { toPlayableMediaItem(it, prefix = "home:") }
            }

            parentId == TAB_LIBRARY -> listOf(
                buildFolder(LIB_FAVORITES, "Favorites", MediaMetadata.MEDIA_TYPE_PLAYLIST),
                buildFolder(LIB_PLAYLISTS, "Playlists", MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                buildFolder(LIB_DOWNLOADS, "Downloads", MediaMetadata.MEDIA_TYPE_PLAYLIST),
                buildFolder(LIB_LOCAL, "Local Files", MediaMetadata.MEDIA_TYPE_PLAYLIST)
            )

            parentId == TAB_SMART -> {
                val userSettings = prefs.settings.first()
                val playlists = dao.observePlaylists().first()
                val smart = playlists.firstOrNull {
                    it.name.contains("Smart", ignoreCase = true) || it.name.contains("Top", ignoreCase = true)
                }
                val tracks = if (smart != null) {
                    dao.getPlaylistTracksSnapshot(smart.id).map { it.toTrack() }
                } else {
                    dao.observeLikedTracks().first().map { it.toTrack() }
                }
                ShortSongFilter.filterTracks(
                    tracks,
                    userSettings.hideShortSongsEnabled,
                    userSettings.minSongDurationMs
                ).take(30).map { toPlayableMediaItem(it, prefix = "smart:") }
            }

            parentId == TAB_DOWNLOADS || parentId == LIB_DOWNLOADS -> {
                val userSettings = prefs.settings.first()
                ShortSongFilter.filterTracks(
                    dao.observeDownloadedTracks().first().map { OfflineStoragePaths.toResolvedTrack(context, it) },
                    userSettings.hideShortSongsEnabled,
                    userSettings.minSongDurationMs
                ).take(50).map { toPlayableMediaItem(it, prefix = "dl:") }
            }

            parentId == LIB_FAVORITES -> {
                val userSettings = prefs.settings.first()
                ShortSongFilter.filterTracks(
                    dao.observeLikedTracks().first().map { it.toTrack() },
                    userSettings.hideShortSongsEnabled,
                    userSettings.minSongDurationMs
                ).take(50).map { toPlayableMediaItem(it, prefix = "fav:") }
            }

            parentId == LIB_LOCAL -> {
                val userSettings = prefs.settings.first()
                ShortSongFilter.filterTracks(
                    dao.observeLocalFiles().first().map { it.toTrack() },
                    userSettings.hideShortSongsEnabled,
                    userSettings.minSongDurationMs
                ).take(50).map { toPlayableMediaItem(it, prefix = "local:") }
            }

            parentId == LIB_PLAYLISTS -> {
                dao.observePlaylists().first().map { pl ->
                    buildFolder(
                        id = "$PLAYLIST_PREFIX${pl.id}",
                        title = pl.name,
                        mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST
                    )
                }
            }

            parentId.startsWith(PLAYLIST_PREFIX) -> {
                val plId = parentId.removePrefix(PLAYLIST_PREFIX).toLongOrNull() ?: return@withContext ImmutableList.of()
                dao.getPlaylistTracksSnapshot(plId)
                    .map { it.toTrack() }
                    .take(60)
                    .map { toPlayableMediaItem(it, prefix = "pl:$plId:") }
            }

            else -> emptyList()
        }
        ImmutableList.copyOf(items)
    }

    /**
     * Resolves a Media3 voice / Android Auto search query.
     * Empty query ("play something") returns Smart Playlist / Favorites / Downloads.
     */
    suspend fun searchTracks(query: String): List<Track> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        val disliked = prefs.settings.first().blockedSmartTrackIds
        val downloaded = dao.observeDownloadedTracks().first().map { OfflineStoragePaths.toResolvedTrack(context, it) }
        val local = dao.observeLocalFiles().first().map { it.toTrack() }
        val favorites = dao.observeLikedTracks().first().map { it.toTrack() }

        if (clean.isBlank()) {
            val pool = (favorites + downloaded + local)
                .filterNot { it.id in disliked }
                .distinctBy { it.id }
            return@withContext pool.take(25)
        }

        // First match local/downloaded/favorites so offline & instant hits work immediately
        val offlineHits = (downloaded + local + favorites)
            .distinctBy { it.id }
            .filterNot { it.id in disliked }
            .filter {
                it.title.contains(clean, ignoreCase = true) ||
                    it.artist.contains(clean, ignoreCase = true) ||
                    it.album.contains(clean, ignoreCase = true)
            }

        if (!isOnline() || offlineHits.size >= 8) {
            return@withContext offlineHits.take(20)
        }

        val remote = runCatching { catalogClient.searchMusic(clean, limit = 15) }
            .getOrDefault(emptyList())
            .filterNot { it.id in disliked }
        (offlineHits + remote).distinctBy { it.id }.take(20)
    }

    /**
     * Resolves a selected Android Auto mediaId back into `(selectedTrack, fullContextQueue)`.
     */
    suspend fun resolvePlayableSelection(mediaId: String): Pair<Track, List<Track>>? = withContext(Dispatchers.IO) {
        val rawTrackId = mediaId.substringAfterLast(':')
        val allPool: List<Track> = when {
            mediaId.startsWith("dl:") -> dao.observeDownloadedTracks().first().map { OfflineStoragePaths.toResolvedTrack(context, it) }
            mediaId.startsWith("fav:") -> dao.observeLikedTracks().first().map { it.toTrack() }
            mediaId.startsWith("local:") -> dao.observeLocalFiles().first().map { it.toTrack() }
            mediaId.startsWith("pl:") -> {
                val parts = mediaId.split(':')
                val plId = parts.getOrNull(1)?.toLongOrNull()
                if (plId != null) dao.getPlaylistTracksSnapshot(plId).map { it.toTrack() } else emptyList()
            }
            mediaId.startsWith("home:") -> dao.getPlayHistorySnapshot().take(25).map { it.toTrack() }
            mediaId.startsWith("smart:") -> {
                val playlists = dao.observePlaylists().first()
                val smart = playlists.firstOrNull { it.name.contains("Smart", ignoreCase = true) || it.name.contains("Top", ignoreCase = true) }
                if (smart != null) dao.getPlaylistTracksSnapshot(smart.id).map { it.toTrack() }
                else dao.observeLikedTracks().first().map { it.toTrack() }
            }
            else -> {
                val dl = dao.observeDownloadedTracks().first().map { OfflineStoragePaths.toResolvedTrack(context, it) }
                val fav = dao.observeLikedTracks().first().map { it.toTrack() }
                val hist = dao.getPlayHistorySnapshot().take(25).map { it.toTrack() }
                val loc = dao.observeLocalFiles().first().map { it.toTrack() }
                (dl + fav + hist + loc).distinctBy { it.id }
            }
        }
        val selected = allPool.firstOrNull { it.id == rawTrackId || it.id == mediaId } ?: return@withContext null
        selected to allPool
    }

    fun toPlayableMediaItem(track: Track, prefix: String = ""): MediaItem {
        val artUri = track.artworkUrl.takeIf { it.isNotBlank() }?.let { runCatching { Uri.parse(it) }.getOrNull() }
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setArtworkUri(artUri)
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .build()
        return MediaItem.Builder()
            .setMediaId("$prefix${track.id}")
            .setMediaMetadata(metadata)
            .build()
    }

    private fun buildFolder(
        id: String,
        title: String,
        mediaType: Int,
        browsableStyle: Int = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
        playableStyle: Int = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
    ): MediaItem {
        val extras = Bundle().apply {
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, browsableStyle)
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, playableStyle)
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setIsBrowsable(true)
            .setIsPlayable(false)
            .setMediaType(mediaType)
            .setExtras(extras)
            .build()
        return MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(metadata)
            .build()
    }

    fun isOnline(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    companion object {
        const val ROOT_ID = "jellybeat_root"
        const val TAB_HOME = "tab_home"
        const val TAB_LIBRARY = "tab_library"
        const val TAB_SMART = "tab_smart"
        const val TAB_DOWNLOADS = "tab_downloads"
        const val LIB_FAVORITES = "lib_favorites"
        const val LIB_PLAYLISTS = "lib_playlists"
        const val LIB_DOWNLOADS = "lib_downloads"
        const val LIB_LOCAL = "lib_local"
        const val PLAYLIST_PREFIX = "playlist_"
    }
}
