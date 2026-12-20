package com.example.data.local

import android.net.Uri
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.model.Track
import com.example.model.TrackSource
import java.io.File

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
    val likedAt: Long = System.currentTimeMillis()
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
    val createdAt: Long = System.currentTimeMillis()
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
    val addedAt: Long = System.currentTimeMillis()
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
