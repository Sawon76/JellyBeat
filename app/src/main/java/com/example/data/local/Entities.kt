package com.example.data.local

import android.net.Uri
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.model.LanguageClassification
import com.example.model.LanguageSource
import com.example.model.Track
import com.example.model.TrackLanguage
import com.example.model.TrackSource
import java.io.File
import java.util.UUID

@Entity(tableName = "liked_tracks")
data class LikedTrackEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val artworkUrl: String,
    val audioUrl: String,
    val durationMs: Long,
    val source: String,
    val genre: String,
    val codecBadge: String,
    val bitrateKbps: Int,
    val likedAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = likedAt
)

fun LikedTrackEntity.toTrack(): Track = Track(
    id = id,
    title = title,
    artist = artist,
    album = album,
    artworkUrl = artworkUrl,
    audioUrl = audioUrl,
    durationMs = durationMs,
    source = runCatching { TrackSource.valueOf(source) }.getOrDefault(TrackSource.MUSIC_CATALOG),
    genre = genre,
    codecBadge = codecBadge,
    bitrateKbps = bitrateKbps
)

fun Track.toLikedEntity(): LikedTrackEntity = LikedTrackEntity(
    id = id,
    title = title,
    artist = artist,
    album = album,
    artworkUrl = artworkUrl,
    audioUrl = audioUrl,
    durationMs = durationMs,
    source = source.name,
    genre = genre,
    codecBadge = codecBadge,
    bitrateKbps = bitrateKbps
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val syncId: String = UUID.randomUUID().toString(),
    val updatedAt: Long = createdAt
)

@Entity(tableName = "playlist_tracks", primaryKeys = ["playlistId", "trackId"])
data class PlaylistTrackEntity(
    val playlistId: Long,
    val trackId: String,
    val title: String,
    val artist: String,
    val album: String,
    val artworkUrl: String,
    val audioUrl: String,
    val durationMs: Long,
    val source: String,
    val genre: String,
    val codecBadge: String,
    val bitrateKbps: Int,
    val addedAt: Long = System.currentTimeMillis(),
    val position: Int = 0
)

fun PlaylistTrackEntity.toTrack(): Track = Track(
    id = trackId,
    title = title,
    artist = artist,
    album = album,
    artworkUrl = artworkUrl,
    audioUrl = audioUrl,
    durationMs = durationMs,
    source = runCatching { TrackSource.valueOf(source) }.getOrDefault(TrackSource.MUSIC_CATALOG),
    genre = genre,
    codecBadge = codecBadge,
    bitrateKbps = bitrateKbps
)

@Entity(tableName = "local_files")
data class LocalFileEntity(
    @PrimaryKey val uriString: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val codecBadge: String,
    val addedAt: Long = System.currentTimeMillis()
)

fun LocalFileEntity.toTrack(): Track = Track(
    id = "local_${uriString.hashCode()}",
    title = title,
    artist = artist,
    album = album,
    artworkUrl = "",
    audioUrl = uriString,
    durationMs = durationMs,
    source = TrackSource.LOCAL_FILE,
    genre = "Local",
    codecBadge = codecBadge,
    bitrateKbps = 320
)

@Entity(tableName = "play_history")
data class PlayHistoryEntity(
    @PrimaryKey(autoGenerate = true) val entryId: Long = 0,
    val trackId: String,
    val title: String,
    val artist: String,
    val album: String,
    val artworkUrl: String,
    val audioUrl: String,
    val durationMs: Long,
    val source: String,
    val genre: String,
    val codecBadge: String,
    val bitrateKbps: Int,
    val playedMs: Long,
    val playedAt: Long = System.currentTimeMillis(),
    val hourOfDay: Int
)

fun PlayHistoryEntity.toTrack(): Track = Track(
    id = trackId,
    title = title,
    artist = artist,
    album = album,
    artworkUrl = artworkUrl,
    audioUrl = audioUrl,
    durationMs = durationMs,
    source = runCatching { TrackSource.valueOf(source) }.getOrDefault(TrackSource.MUSIC_CATALOG),
    genre = genre,
    codecBadge = codecBadge,
    bitrateKbps = bitrateKbps
)

@Entity(tableName = "blocked_artists")
data class BlockedArtistEntity(
    @PrimaryKey val artistNameLower: String,
    val displayName: String,
    val blockedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "downloaded_tracks")
data class DownloadedTrackEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val artworkUrl: String,
    val localArtworkPath: String,
    val localAudioPath: String,
    val localLrcContent: String,
    val lyricsSynced: Boolean,
    val lyricsInstrumental: Boolean,
    val durationMs: Long,
    val genre: String,
    val codecBadge: String,
    val bitrateKbps: Int,
    val fileSizeBytes: Long,
    val isExplicit: Boolean,
    val releaseYear: String,
    val videoId: String,
    val downloadedAt: Long = System.currentTimeMillis()
)

fun DownloadedTrackEntity.toTrack(): Track {
    val resolvedArt = if (localArtworkPath.isNotBlank() && File(localArtworkPath).exists()) {
        Uri.fromFile(File(localArtworkPath)).toString()
    } else {
        artworkUrl
    }
    return Track(
        id = id,
        title = title,
        artist = artist,
        album = album,
        artworkUrl = resolvedArt,
        audioUrl = "",
        pipedVideoId = videoId,
        durationMs = durationMs,
        source = TrackSource.MUSIC_CATALOG,
        genre = genre,
        codecBadge = codecBadge,
        bitrateKbps = bitrateKbps,
        isExplicit = isExplicit,
        releaseYear = releaseYear
    )
}

@Entity(tableName = "sync_tombstones", primaryKeys = ["entityType", "entityId"])
data class SyncTombstoneEntity(
    val entityType: String,
    val entityId: String,
    val deletedAt: Long = System.currentTimeMillis()
)

object SyncTombstoneTypes {
    const val PLAYLIST = "playlist"
    const val LIKE = "like"
    const val BLOCKED_ARTIST = "blocked_artist"
    const val DISLIKED_TRACK = "disliked_track"
}

@Entity(tableName = "track_metadata")
data class TrackMetadataEntity(
    @PrimaryKey val trackId: String,
    val language: String = TrackLanguage.UNKNOWN.code,
    val languageConfidence: Float = 0f,
    val languageSource: String = LanguageSource.NONE.name,
    val manualOverrideAt: Long = 0L,
    val resolvedGenre: String = "",
    val releaseYear: String = "",
    val moodsCsv: String = "",
    val energy: Float = -1f,
    val tempoBpm: Float = -1f,
    val enrichedAt: Long = 0L,
    val updatedAt: Long = System.currentTimeMillis()
)

fun TrackMetadataEntity.toLanguageClassification(): LanguageClassification = LanguageClassification(
    language = TrackLanguage.fromCode(language),
    confidence = languageConfidence.coerceIn(0f, 1f),
    source = LanguageSource.fromName(languageSource)
)

fun Track.withMetadata(metadata: TrackMetadataEntity?): Track {
    if (metadata == null) return this
    return copy(
        language = TrackLanguage.fromCode(metadata.language),
        languageConfidence = metadata.languageConfidence.coerceIn(0f, 1f),
        languageSource = LanguageSource.fromName(metadata.languageSource),
        genre = metadata.resolvedGenre.ifBlank { genre },
        releaseYear = metadata.releaseYear.ifBlank { releaseYear }
    )
}
