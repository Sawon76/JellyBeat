package com.example.cloud

import androidx.compose.runtime.Immutable
import com.example.data.local.LikedTrackEntity
import com.example.data.local.PlayEngagementEvent
import com.example.data.local.PlayHistoryEntity
import com.example.data.local.PlayOrigin
import com.example.data.local.PlaylistTrackEntity
import com.example.model.Track
import com.example.model.TrackSource

@Immutable
data class CloudSyncUiState(
    val account: CloudAccountInfo? = null,
    val isAuthBusy: Boolean = false,
    val isSyncing: Boolean = false,
    val lastSyncedAtMs: Long = 0L,
    val hasPendingChanges: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

/**
 * Device-independent track payload stored in Firestore.
 * Intentionally omits `audioUrl` / file paths so local storage paths are never uploaded.
 */
data class SyncedTrackPayload(
    val canonicalId: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val artworkUrl: String = "",
    val durationMs: Long = 0L,
    val source: String = TrackSource.MUSIC_CATALOG.name,
    val genre: String = "",
    val codecBadge: String = "M4A",
    val bitrateKbps: Int = 256,
    val addedAt: Long = 0L
) {
    fun toMap(): Map<String, Any> = mapOf(
        "canonicalId" to canonicalId,
        "title" to title,
        "artist" to artist,
        "album" to album,
        "artworkUrl" to artworkUrl,
        "durationMs" to durationMs,
        "source" to source,
        "genre" to genre,
        "codecBadge" to codecBadge,
        "bitrateKbps" to bitrateKbps,
        "addedAt" to addedAt
    )

    fun toTrack(): Track = Track(
        id = canonicalId,
        title = title,
        artist = artist,
        album = album,
        artworkUrl = artworkUrl,
        audioUrl = "",
        durationMs = durationMs,
        source = runCatching { TrackSource.valueOf(source) }.getOrDefault(TrackSource.MUSIC_CATALOG),
        genre = genre,
        codecBadge = codecBadge,
        bitrateKbps = bitrateKbps
    )

    companion object {
        fun fromTrack(track: Track, addedAt: Long = 0L): SyncedTrackPayload = SyncedTrackPayload(
            canonicalId = TrackIdentity.canonicalId(track),
            title = track.title,
            artist = track.artist,
            album = track.album,
            artworkUrl = if (TrackIdentity.isLocalTrack(track.source, track.id)) "" else track.artworkUrl,
            durationMs = track.durationMs,
            source = track.source.name,
            genre = track.genre,
            codecBadge = track.codecBadge,
            bitrateKbps = track.bitrateKbps,
            addedAt = addedAt
        )

        fun fromLikedEntity(entity: LikedTrackEntity): SyncedTrackPayload {
            val src = runCatching { TrackSource.valueOf(entity.source) }.getOrDefault(TrackSource.MUSIC_CATALOG)
            return SyncedTrackPayload(
                canonicalId = TrackIdentity.canonicalId(
                    entity.id, src, entity.title, entity.artist, entity.album, entity.durationMs
                ),
                title = entity.title,
                artist = entity.artist,
                album = entity.album,
                artworkUrl = if (TrackIdentity.isLocalTrack(src, entity.id)) "" else entity.artworkUrl,
                durationMs = entity.durationMs,
                source = src.name,
                genre = entity.genre,
                codecBadge = entity.codecBadge,
                bitrateKbps = entity.bitrateKbps,
                addedAt = entity.likedAt
            )
        }

        fun fromPlaylistTrackEntity(entity: PlaylistTrackEntity): SyncedTrackPayload {
            val src = runCatching { TrackSource.valueOf(entity.source) }.getOrDefault(TrackSource.MUSIC_CATALOG)
            return SyncedTrackPayload(
                canonicalId = TrackIdentity.canonicalId(
                    entity.trackId, src, entity.title, entity.artist, entity.album, entity.durationMs
                ),
                title = entity.title,
                artist = entity.artist,
                album = entity.album,
                artworkUrl = if (TrackIdentity.isLocalTrack(src, entity.trackId)) "" else entity.artworkUrl,
                durationMs = entity.durationMs,
                source = src.name,
                genre = entity.genre,
                codecBadge = entity.codecBadge,
                bitrateKbps = entity.bitrateKbps,
                addedAt = entity.addedAt
            )
        }

        @Suppress("UNCHECKED_CAST")
        fun fromMap(map: Map<String, Any?>): SyncedTrackPayload? {
            val id = (map["canonicalId"] as? String)?.trim().orEmpty()
            val title = (map["title"] as? String)?.trim().orEmpty()
            if (id.isBlank() || title.isBlank()) return null
            return SyncedTrackPayload(
                canonicalId = id,
                title = title,
                artist = (map["artist"] as? String).orEmpty(),
                album = (map["album"] as? String).orEmpty(),
                artworkUrl = (map["artworkUrl"] as? String).orEmpty(),
                durationMs = (map["durationMs"] as? Number)?.toLong() ?: 0L,
                source = (map["source"] as? String)?.ifBlank { TrackSource.MUSIC_CATALOG.name }
                    ?: TrackSource.MUSIC_CATALOG.name,
                genre = (map["genre"] as? String).orEmpty(),
                codecBadge = (map["codecBadge"] as? String)?.ifBlank { "M4A" } ?: "M4A",
                bitrateKbps = (map["bitrateKbps"] as? Number)?.toInt() ?: 256,
                addedAt = (map["addedAt"] as? Number)?.toLong() ?: 0L
            )
        }
    }
}

data class SyncedPlaylistDoc(
    val syncId: String,
    val name: String,
    val description: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val deleted: Boolean = false,
    val deletedAt: Long = 0L,
    val tracks: List<SyncedTrackPayload> = emptyList()
) {
    val effectiveTimestamp: Long get() = maxOf(updatedAt, deletedAt)
}

data class SyncedLikeEntry(
    val canonicalId: String,
    val likedAt: Long = 0L,
    val updatedAt: Long = 0L,
    val deleted: Boolean = false,
    val deletedAt: Long = 0L,
    val track: SyncedTrackPayload? = null
) {
    val effectiveTimestamp: Long get() = maxOf(updatedAt, deletedAt)
}

data class SyncedTombstoneEntry(
    val key: String,
    val displayName: String = "",
    val extraArtist: String = "",
    val extraArtwork: String = "",
    val updatedAt: Long = 0L,
    val deleted: Boolean = false,
    val deletedAt: Long = 0L
) {
    val effectiveTimestamp: Long get() = maxOf(updatedAt, deletedAt)
}

data class SyncedHistoryEvent(
    val trackId: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val artworkUrl: String = "",
    val durationMs: Long = 0L,
    val source: String = TrackSource.MUSIC_CATALOG.name,
    val genre: String = "",
    val playedMs: Long = 0L,
    val playedAt: Long = 0L,
    val hourOfDay: Int = 12,
    val origin: String = PlayOrigin.QUEUE.name,
    val playedFull: Boolean = false,
    val earlySkip: Boolean = false,
    val weight: Double = 0.5
) {
    fun dedupeKey(): String = "${trackId}_${playedAt / 2_000L}"

    fun toPlayHistoryEntity(): PlayHistoryEntity = PlayHistoryEntity(
        trackId = trackId,
        title = title,
        artist = artist,
        album = album,
        artworkUrl = artworkUrl,
        audioUrl = "",
        durationMs = durationMs,
        source = source,
        genre = genre,
        codecBadge = "M4A",
        bitrateKbps = 256,
        playedMs = playedMs,
        playedAt = playedAt,
        hourOfDay = hourOfDay
    )

    fun toEngagementEvent(dayKey: String, isFavorite: Boolean): PlayEngagementEvent = PlayEngagementEvent(
        trackId = trackId,
        dayKey = dayKey,
        timestampMs = playedAt,
        origin = runCatching { PlayOrigin.valueOf(origin) }.getOrDefault(PlayOrigin.QUEUE),
        playedFull = playedFull,
        isFavorite = isFavorite,
        weight = weight,
        earlySkip = earlySkip,
        hourOfDay = hourOfDay,
        artist = artist,
        secondsPlayed = (playedMs / 1000L).toInt().coerceAtLeast(1)
    )
}

/**
 * Per-install monthly listening stats document (`users/{uid}/stats/{yyyy-MM}__{installId}`).
 * Each install writes ONLY its own document with cumulative totals for that month, so retrying a
 * sync is completely idempotent and never double-counts.
 */
data class InstallMonthlyStatsDoc(
    val installId: String,
    val monthKey: String,
    val updatedAt: Long = 0L,
    val totalPlays: Int = 0,
    val totalPlayedMs: Long = 0L,
    val hourlyPlays: List<Int> = List(24) { 0 },
    val hourlyMs: List<Long> = List(24) { 0L },
    val trackCounts: Map<String, Int> = emptyMap(),
    val trackMeta: Map<String, SyncedTrackPayload> = emptyMap(),
    val artistCounts: Map<String, Int> = emptyMap(),
    val artistMs: Map<String, Long> = emptyMap()
) {
    val docId: String get() = "${monthKey}__${installId}"
}

data class AggregatedInstallStats(
    val totalPlays: Int = 0,
    val totalPlayedMs: Long = 0L,
    val hourlyPlays: List<Int> = List(24) { 0 },
    val hourlyMs: List<Long> = List(24) { 0L },
    val trackCounts: Map<String, Int> = emptyMap(),
    val trackMeta: Map<String, SyncedTrackPayload> = emptyMap(),
    val artistCounts: Map<String, Int> = emptyMap(),
    val artistMs: Map<String, Long> = emptyMap()
)
