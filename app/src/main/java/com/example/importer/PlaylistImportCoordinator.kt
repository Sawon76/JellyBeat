package com.example.importer

import android.content.Context
import com.example.model.Track
import com.example.model.TrackSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Application-scoped coordinator for playlist imports so leaving the Import screen never
 * loses in-flight reading/matching progress.
 */
object PlaylistImportCoordinator {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    private val _state = MutableStateFlow<ImportProgressState>(ImportProgressState.Idle)
    val state: StateFlow<ImportProgressState> = _state.asStateFlow()

    private val spotifyImporter = SpotifyPlaylistImporter()
    private val matcher = SpotifyToYouTubeMatcher()

    fun startImport(context: Context, rawUrl: String) {
        val parsed = PlaylistUrlParser.parse(rawUrl)
        when (parsed) {
            is ParsedPlaylistUrl.Invalid -> {
                _state.value = ImportProgressState.Error(parsed.reason)
                return
            }
            is ParsedPlaylistUrl.Unsupported -> {
                _state.value = ImportProgressState.Error(parsed.reason)
                return
            }
            is ParsedPlaylistUrl.YouTube -> {
                activeJob?.cancel()
                activeJob = scope.launch {
                    _state.value = ImportProgressState.ReadingPlaylist(ImportedSource.YOUTUBE)
                    try {
                        val draft = YouTubePlaylistImporter(context.applicationContext)
                            .importPlaylist(parsed.canonicalUrl)
                        _state.value = ImportProgressState.Ready(draft)
                    } catch (_: CancellationException) {
                        _state.value = ImportProgressState.Idle
                    } catch (e: Exception) {
                        _state.value = ImportProgressState.Error(
                            e.message ?: "Couldn't read this YouTube playlist."
                        )
                    }
                }
            }
            is ParsedPlaylistUrl.Spotify -> {
                activeJob?.cancel()
                activeJob = scope.launch {
                    _state.value = ImportProgressState.ReadingPlaylist(ImportedSource.SPOTIFY)
                    try {
                        val raw = spotifyImporter.fetchPublicPlaylist(parsed.playlistId)
                        _state.value = ImportProgressState.Matching(
                            completed = 0,
                            total = raw.tracks.size,
                            currentTrackTitle = raw.tracks.firstOrNull()?.title.orEmpty(),
                            matchedSoFar = 0
                        )
                        val outcome = matcher.matchAll(raw.tracks) { done, total, title, matched ->
                            _state.value = ImportProgressState.Matching(
                                completed = done,
                                total = total,
                                currentTrackTitle = title,
                                matchedSoFar = matched
                            )
                        }
                        val warning = when {
                            outcome.networkInterrupted ->
                                "Connection lost mid-import. Already-matched tracks were kept."
                            raw.truncatedAt100 ->
                                "Imported first 100 tracks only (Spotify fallback limit)."
                            else -> null
                        }
                        val draft = ImportedPlaylistDraft(
                            name = raw.name,
                            owner = raw.owner,
                            coverUrl = raw.coverUrl,
                            source = ImportedSource.SPOTIFY,
                            truncatedAt100 = raw.truncatedAt100,
                            items = outcome.items,
                            warningMessage = warning
                        )
                        _state.value = ImportProgressState.Ready(draft)
                    } catch (_: CancellationException) {
                        _state.value = ImportProgressState.Idle
                    } catch (e: Exception) {
                        _state.value = ImportProgressState.Error(
                            e.message ?: SpotifyPlaylistImporter.GENERIC_FAILURE_MESSAGE
                        )
                    }
                }
            }
        }
    }

    fun cancelImport() {
        activeJob?.cancel()
        activeJob = null
        _state.value = ImportProgressState.Idle
    }

    fun reset() {
        if (activeJob?.isActive != true) {
            _state.value = ImportProgressState.Idle
        }
    }

    fun retryTrack(index: Int) {
        val current = (_state.value as? ImportProgressState.Ready)?.draft ?: return
        val item = current.items.getOrNull(index) ?: return
        scope.launch {
            val retried = runCatching { matcher.matchSingleTrack(item.source) }.getOrNull() ?: return@launch
            updateDraftItem(index, retried)
        }
    }

    fun overrideTrackWithYouTubeUrl(index: Int, rawYouTubeLink: String): Boolean {
        val videoId = PlaylistUrlParser.extractYouTubeVideoId(rawYouTubeLink) ?: return false
        val current = (_state.value as? ImportProgressState.Ready)?.draft ?: return false
        val item = current.items.getOrNull(index) ?: return false
        val manualTrack = Track(
            id = "yt_$videoId",
            title = item.source.title,
            artist = item.source.artist,
            album = item.source.album,
            artworkUrl = item.source.coverUrl.ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" },
            pipedVideoId = videoId,
            durationMs = item.source.durationMs,
            source = TrackSource.MUSIC_CATALOG
        )
        updateDraftItem(
            index,
            item.copy(
                matchedTrack = manualTrack,
                matchScore = 1.0,
                status = TrackMatchStatus.MANUAL
            )
        )
        return true
    }

    fun skipTrack(index: Int) {
        val current = (_state.value as? ImportProgressState.Ready)?.draft ?: return
        val item = current.items.getOrNull(index) ?: return
        updateDraftItem(index, item.copy(status = TrackMatchStatus.SKIPPED))
    }

    private fun updateDraftItem(index: Int, updated: ImportedTrackItem) {
        val ready = _state.value as? ImportProgressState.Ready ?: return
        val list = ready.draft.items.toMutableList()
        if (index !in list.indices) return
        list[index] = updated
        _state.value = ImportProgressState.Ready(ready.draft.copy(items = list))
    }
}
