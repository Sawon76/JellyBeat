package com.example.importer

import com.example.model.Track

enum class ImportedSource(val label: String) {
    SPOTIFY("Spotify"),
    YOUTUBE("YouTube")
}

enum class TrackMatchStatus {
    MATCHED,
    LOW_CONFIDENCE,
    NOT_MATCHED,
    MANUAL,
    SKIPPED
}

data class SourcePlaylistTrack(
    val sourceId: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    val isrc: String? = null,
    val coverUrl: String = "",
    val directVideoId: String? = null
)

data class ImportedTrackItem(
    val source: SourcePlaylistTrack,
    val matchedTrack: Track? = null,
    val matchScore: Double = 0.0,
    val status: TrackMatchStatus = TrackMatchStatus.NOT_MATCHED
)

data class ImportedPlaylistDraft(
    val name: String,
    val owner: String = "",
    val coverUrl: String = "",
    val source: ImportedSource,
    val truncatedAt100: Boolean = false,
    val items: List<ImportedTrackItem> = emptyList(),
    val warningMessage: String? = null
) {
    val matchedCount: Int
        get() = items.count { it.status == TrackMatchStatus.MATCHED || it.status == TrackMatchStatus.MANUAL }
    val lowConfidenceCount: Int
        get() = items.count { it.status == TrackMatchStatus.LOW_CONFIDENCE }
    val unmatchedCount: Int
        get() = items.count { it.status == TrackMatchStatus.NOT_MATCHED }

    fun readyTracksToSave(): List<Track> = items.mapNotNull { item ->
        if (item.status == TrackMatchStatus.SKIPPED) return@mapNotNull null
        item.matchedTrack
    }
}

sealed class ImportProgressState {
    data object Idle : ImportProgressState()
    data class ReadingPlaylist(val source: ImportedSource) : ImportProgressState()
    data class Matching(
        val completed: Int,
        val total: Int,
        val currentTrackTitle: String,
        val matchedSoFar: Int
    ) : ImportProgressState()
    data class Ready(val draft: ImportedPlaylistDraft) : ImportProgressState()
    data class Error(val message: String, val partialDraft: ImportedPlaylistDraft? = null) : ImportProgressState()
}
