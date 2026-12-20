package com.example.data.repository

import androidx.compose.runtime.Immutable
import com.example.data.local.PlaylistEntity
import com.example.data.local.SearchHistoryEntry
import com.example.model.Track

enum class SearchFilterChip(val label: String) {
    ALL("All"),
    SONGS("Songs"),
    ARTISTS("Artists"),
    ALBUMS("Albums"),
    PLAYLISTS("Playlists"),
    DOWNLOADS("Downloads"),
    LOCAL("Local"),
    LIKED("Favorites")
}

@Immutable
data class SearchArtistResult(
    val name: String,
    val artworkUrl: String,
    val subtitle: String = "Artist"
)

@Immutable
data class SearchAlbumResult(
    val title: String,
    val artist: String,
    val artworkUrl: String,
    val releaseYear: String,
    val tracks: List<Track>
)

@Immutable
data class SearchPlaylistResult(
    val id: Long,
    val name: String,
    val owner: String,
    val artworkUrl: String,
    val tracks: List<Track>
)

enum class SuggestionSource {
    HISTORY,
    OFFLINE_TRACK,
    OFFLINE_ARTIST,
    PLAYLIST
}

@Immutable
data class SearchSuggestion(
    val text: String,
    val subtitle: String = "",
    val source: SuggestionSource
)

/**
 * Pure, unit-testable offline search, ranking, entity grouping, and autocomplete suggestion engine.
 * Works instantaneously with zero network calls and strictly excludes disliked tracks from suggestions.
 */
object OfflineSearchEngine {

    /**
     * Forgiving multi-token relevance search across a track list (downloads, local files, favorites).
     * Ranks: exact title > prefix title > substring title/artist/album > multi-token fuzzy match.
     */
    fun searchTracksOffline(
        query: String,
        tracks: List<Track>,
        limit: Int = 40
    ): List<Track> {
        val normQuery = normalize(query)
        if (normQuery.isBlank()) return emptyList()
        val tokens = normQuery.split(' ').filter { it.isNotBlank() }

        return tracks.mapNotNull { track ->
            val score = scoreTrack(normQuery, tokens, track)
            if (score > 0) track to score else null
        }
            .sortedByDescending { it.second }
            .map { it.first }
            .distinctBy { it.id }
            .take(limit)
    }

    /**
     * Searches user playlists by playlist name, description, or contained track titles/artists.
     */
    fun searchPlaylistsOffline(
        query: String,
        playlists: List<PlaylistEntity>,
        playlistTracks: Map<Long, List<Track>>
    ): List<SearchPlaylistResult> {
        val normQuery = normalize(query)
        if (normQuery.isBlank()) return emptyList()
        val tokens = normQuery.split(' ').filter { it.isNotBlank() }

        return playlists.mapNotNull { pl ->
            val tracks = playlistTracks[pl.id].orEmpty()
            val normName = normalize(pl.name)
            val normDesc = normalize(pl.description)
            var score = 0
            when {
                normName == normQuery -> score += 120
                normName.startsWith(normQuery) -> score += 90
                normName.contains(normQuery) -> score += 65
                normDesc.contains(normQuery) -> score += 35
                tokens.all { t -> normName.contains(t) || normDesc.contains(t) } -> score += 45
            }
            if (score == 0 && tracks.any { t -> normalize(t.title).contains(normQuery) || normalize(t.artist).contains(normQuery) }) {
                score += 20
            }
            if (score > 0) {
                SearchPlaylistResult(
                    id = pl.id,
                    name = pl.name,
                    owner = "Your Library",
                    artworkUrl = tracks.firstOrNull { it.artworkUrl.isNotBlank() }?.artworkUrl.orEmpty(),
                    tracks = tracks
                ) to score
            } else {
                null
            }
        }
            .sortedByDescending { it.second }
            .map { it.first }
    }

    /**
     * Groups matching tracks into Album cards (square art, title, artist, year).
     */
    fun deriveAlbumsFromTracks(tracks: List<Track>, query: String, limit: Int = 12): List<SearchAlbumResult> {
        val normQuery = normalize(query)
        return tracks
            .filter { it.album.isNotBlank() && !it.album.equals("Device Storage", ignoreCase = true) && !it.album.equals("Unknown Album", ignoreCase = true) }
            .groupBy { normalize(it.album) }
            .values
            .map { group ->
                val lead = group.first()
                SearchAlbumResult(
                    title = lead.album,
                    artist = lead.artist,
                    artworkUrl = group.firstOrNull { it.artworkUrl.isNotBlank() }?.artworkUrl.orEmpty(),
                    releaseYear = lead.releaseYear,
                    tracks = group
                )
            }
            .sortedByDescending { album ->
                val n = normalize(album.title)
                when {
                    n == normQuery -> 100
                    n.startsWith(normQuery) -> 70
                    n.contains(normQuery) -> 40
                    else -> album.tracks.size
                }
            }
            .take(limit)
    }

    /**
     * Builds live autocomplete suggestions while the user is typing.
     * - Respects [useHistory]: never suggests from history when history is paused/off or private mode is ON.
     * - Strictly excludes [dislikedTrackIds] so disliked songs are never suggested.
     */
    fun buildSuggestions(
        query: String,
        history: List<SearchHistoryEntry>,
        offlineTracks: List<Track>,
        playlists: List<PlaylistEntity>,
        dislikedTrackIds: Set<String>,
        useHistory: Boolean,
        limit: Int = 10
    ): List<SearchSuggestion> {
        val norm = normalize(query)
        if (norm.isBlank()) return emptyList()

        val seen = HashSet<String>()
        val out = mutableListOf<SearchSuggestion>()

        fun addIfNew(text: String, subtitle: String, source: SuggestionSource) {
            val key = text.trim().lowercase()
            if (key.isNotBlank() && seen.add(key) && out.size < limit) {
                out.add(SearchSuggestion(text = text.trim(), subtitle = subtitle, source = source))
            }
        }

        // 1. Matching search history (only when history is enabled & not in private mode)
        if (useHistory) {
            history
                .filter { normalize(it.query).contains(norm) }
                .take(4)
                .forEach { addIfNew(it.query, "Recent search", SuggestionSource.HISTORY) }
        }

        // 2. Matching offline/library artists & tracks (excluding disliked tracks)
        val allowedTracks = offlineTracks.filterNot { it.id in dislikedTrackIds }
        allowedTracks
            .map { it.artist.trim() }
            .filter { it.isNotBlank() && normalize(it).contains(norm) }
            .distinctBy { it.lowercase() }
            .take(3)
            .forEach { addIfNew(it, "Artist", SuggestionSource.OFFLINE_ARTIST) }

        searchTracksOffline(query, allowedTracks, limit = 5)
            .forEach { addIfNew(it.title, it.artist, SuggestionSource.OFFLINE_TRACK) }

        // 3. Matching user playlists
        playlists
            .filter { normalize(it.name).contains(norm) }
            .take(2)
            .forEach { addIfNew(it.name, "Playlist", SuggestionSource.PLAYLIST) }

        return out.take(limit)
    }

    private fun scoreTrack(normQuery: String, tokens: List<String>, track: Track): Int {
        val title = normalize(track.title)
        val artist = normalize(track.artist)
        val album = normalize(track.album)
        val combined = "$title $artist $album"

        var score = 0
        when {
            title == normQuery -> score += 140
            title.startsWith(normQuery) -> score += 110
            title.contains(normQuery) -> score += 80
        }
        when {
            artist == normQuery -> score += 100
            artist.startsWith(normQuery) -> score += 75
            artist.contains(normQuery) -> score += 55
        }
        if (album.isNotBlank() && album.contains(normQuery)) {
            score += 35
        }
        if (score == 0 && tokens.isNotEmpty()) {
            val matchedTokens = tokens.count { tok -> combined.contains(tok) }
            if (matchedTokens == tokens.size) {
                score += 45
            } else if (matchedTokens > 0 && tokens.size >= 2) {
                score += matchedTokens * 15
            }
        }
        return score
    }

    internal fun normalize(raw: String): String = raw.lowercase()
        .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()
}
