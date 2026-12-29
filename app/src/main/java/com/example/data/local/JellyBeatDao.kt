package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ShadeDao {
    // Liked Tracks
    @Query("SELECT * FROM liked_tracks ORDER BY likedAt DESC")
    fun observeLikedTracks(): Flow<List<LikedTrackEntity>>

    @Query("SELECT * FROM liked_tracks ORDER BY likedAt DESC LIMIT 100")
    suspend fun getLikedTracksSnapshot(): List<LikedTrackEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLikedTrack(track: LikedTrackEntity)

    @Query("DELETE FROM liked_tracks WHERE id = :id")
    suspend fun deleteLikedTrack(id: String)

    // Playlists
    @Query("SELECT * FROM playlists ORDER BY createdAt DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists ORDER BY createdAt DESC")
    suspend fun getPlaylistsSnapshot(): List<PlaylistEntity>

    @Query("SELECT * FROM playlist_tracks WHERE playlistId = :playlistId ORDER BY position ASC, addedAt DESC")
    suspend fun getPlaylistTracksSnapshot(playlistId: Long): List<PlaylistTrackEntity>

    @Query("SELECT * FROM playlists WHERE syncId = :syncId LIMIT 1")
    suspend fun getPlaylistBySyncId(syncId: String): PlaylistEntity?

    @Query("SELECT * FROM playlists WHERE id = :playlistId LIMIT 1")
    suspend fun getPlaylistById(playlistId: Long): PlaylistEntity?

    @Query("UPDATE playlists SET name = :name, description = :description, updatedAt = :updatedAt WHERE id = :playlistId")
    suspend fun updatePlaylistMeta(playlistId: Long, name: String, description: String, updatedAt: Long)

    @Query("UPDATE playlists SET updatedAt = :updatedAt WHERE id = :playlistId")
    suspend fun touchPlaylistUpdatedAt(playlistId: Long, updatedAt: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: Long)

    @Query("SELECT * FROM playlist_tracks ORDER BY position ASC, addedAt DESC")
    fun observeAllPlaylistTracks(): Flow<List<PlaylistTrackEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistTrack(track: PlaylistTrackEntity)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun removePlaylistTrack(playlistId: Long, trackId: String)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun clearPlaylistTracks(playlistId: Long)

    // Local Audio Files
    @Query("SELECT * FROM local_files ORDER BY addedAt DESC")
    fun observeLocalFiles(): Flow<List<LocalFileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLocalFile(file: LocalFileEntity)

    @Query("DELETE FROM local_files WHERE uriString = :uriString")
    suspend fun deleteLocalFile(uriString: String)

    // Play History & Stats
    @Query("SELECT * FROM play_history ORDER BY playedAt DESC LIMIT 200")
    fun observePlayHistory(): Flow<List<PlayHistoryEntity>>

    @Query("SELECT * FROM play_history ORDER BY playedAt DESC LIMIT 200")
    suspend fun getPlayHistorySnapshot(): List<PlayHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlayHistory(entry: PlayHistoryEntity)

    @Query("DELETE FROM play_history")
    suspend fun clearPlayHistory()

    // Blocklist
    @Query("SELECT * FROM blocked_artists ORDER BY blockedAt DESC")
    fun observeBlockedArtists(): Flow<List<BlockedArtistEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBlockedArtist(artist: BlockedArtistEntity)

    @Query("DELETE FROM blocked_artists WHERE artistNameLower = :artistLower")
    suspend fun removeBlockedArtist(artistLower: String)

    // Offline Downloaded Tracks
    @Query("SELECT * FROM downloaded_tracks ORDER BY downloadedAt DESC")
    fun observeDownloadedTracks(): Flow<List<DownloadedTrackEntity>>

    @Query("SELECT * FROM downloaded_tracks ORDER BY downloadedAt DESC")
    suspend fun getDownloadedTracksSnapshot(): List<DownloadedTrackEntity>

    @Query("SELECT * FROM downloaded_tracks WHERE id = :id LIMIT 1")
    suspend fun getDownloadedTrack(id: String): DownloadedTrackEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDownloadedTrack(track: DownloadedTrackEntity)

    @Query("DELETE FROM downloaded_tracks WHERE id = :id")
    suspend fun deleteDownloadedTrack(id: String)

    @Query("SELECT * FROM local_files ORDER BY addedAt DESC")
    suspend fun getLocalFilesSnapshot(): List<LocalFileEntity>

    // Background cleanup for previously cached short local files (duration known > 0 and < minDurationMs)
    @Query("DELETE FROM local_files WHERE durationMs > 0 AND durationMs < :minDurationMs")
    suspend fun deleteShortLocalFiles(minDurationMs: Long): Int

    @Query("DELETE FROM liked_tracks WHERE durationMs > 0 AND durationMs < :minDurationMs")
    suspend fun deleteShortLikedTracks(minDurationMs: Long): Int

    @Query("DELETE FROM playlist_tracks WHERE durationMs > 0 AND durationMs < :minDurationMs")
    suspend fun deleteShortPlaylistTracks(minDurationMs: Long): Int

    // Uncapped snapshots for library-wide migrations & classification
    @Query("SELECT * FROM liked_tracks ORDER BY likedAt DESC")
    suspend fun getAllLikedTracksSnapshot(): List<LikedTrackEntity>

    @Query("SELECT * FROM playlist_tracks ORDER BY addedAt DESC")
    suspend fun getAllPlaylistTracksSnapshot(): List<PlaylistTrackEntity>

    @Query("SELECT * FROM play_history ORDER BY playedAt DESC")
    suspend fun getAllPlayHistorySnapshot(): List<PlayHistoryEntity>

    // Track Metadata (Language, Confidence, Source, Enrichment)
    @Query("SELECT * FROM track_metadata")
    fun observeAllTrackMetadata(): Flow<List<TrackMetadataEntity>>

    @Query("SELECT * FROM track_metadata")
    suspend fun getAllTrackMetadataSnapshot(): List<TrackMetadataEntity>

    @Query("SELECT * FROM track_metadata WHERE trackId = :trackId LIMIT 1")
    suspend fun getTrackMetadata(trackId: String): TrackMetadataEntity?

    @Query("SELECT * FROM track_metadata WHERE trackId IN (:trackIds)")
    suspend fun getTrackMetadataByIds(trackIds: List<String>): List<TrackMetadataEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTrackMetadata(metadata: TrackMetadataEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTrackMetadataBatch(items: List<TrackMetadataEntity>)

    // Sync Tombstones (keep deleted playlists/likes/etc. deleted across devices)
    @Query("SELECT * FROM sync_tombstones")
    suspend fun getAllTombstones(): List<SyncTombstoneEntity>

    @Query("SELECT * FROM sync_tombstones WHERE entityType = :entityType")
    suspend fun getTombstonesByType(entityType: String): List<SyncTombstoneEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTombstone(tombstone: SyncTombstoneEntity)

    @Query("DELETE FROM sync_tombstones WHERE entityType = :entityType AND entityId = :entityId")
    suspend fun deleteTombstone(entityType: String, entityId: String)

    @Query("DELETE FROM sync_tombstones")
    suspend fun clearAllTombstones()

    // Account-scoped wipe helpers (sign-out / delete account — local_files & downloaded_tracks are NEVER cleared)
    @Query("DELETE FROM liked_tracks")
    suspend fun clearAllLikedTracks()

    @Query("DELETE FROM playlist_tracks")
    suspend fun clearAllPlaylistTracks()

    @Query("DELETE FROM playlists")
    suspend fun clearAllPlaylists()

    @Query("DELETE FROM blocked_artists")
    suspend fun clearAllBlockedArtists()
}
