package com.example.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DatabaseMigrationTest {

    @Test
    fun `migration from v1 to v3 preserves likes and playlists`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_v1_to_v3_test.db"
        context.deleteDatabase(dbName)

        createVersionedDb(context, dbName, version = 1) { db ->
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `liked_tracks` (
                    `id` TEXT NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL,
                    `album` TEXT NOT NULL, `artworkUrl` TEXT NOT NULL, `audioUrl` TEXT NOT NULL,
                    `durationMs` INTEGER NOT NULL, `source` TEXT NOT NULL, `genre` TEXT NOT NULL,
                    `codecBadge` TEXT NOT NULL, `bitrateKbps` INTEGER NOT NULL, `likedAt` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `playlists` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL,
                    `description` TEXT NOT NULL, `createdAt` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `playlist_tracks` (
                    `playlistId` INTEGER NOT NULL, `trackId` TEXT NOT NULL, `title` TEXT NOT NULL,
                    `artist` TEXT NOT NULL, `album` TEXT NOT NULL, `artworkUrl` TEXT NOT NULL,
                    `audioUrl` TEXT NOT NULL, `durationMs` INTEGER NOT NULL, `source` TEXT NOT NULL,
                    `genre` TEXT NOT NULL, `codecBadge` TEXT NOT NULL, `bitrateKbps` INTEGER NOT NULL,
                    `addedAt` INTEGER NOT NULL, PRIMARY KEY(`playlistId`, `trackId`)
                )
                """.trimIndent()
            )

            db.execSQL(
                """
                INSERT INTO `liked_tracks` VALUES (
                    'ytm_abc123', 'Midnight Echo', 'Luna Ray', 'Neon Skies',
                    'https://img.example/1.jpg', '', 215000, 'YOUTUBE_MUSIC',
                    'Synthpop', 'Opus', 160, 1700000000000
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO `playlists` (`id`, `name`, `description`, `createdAt`)
                VALUES (7, 'Night Drive', 'Late night favorites', 1700000000000)
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO `playlist_tracks` VALUES (
                    7, 'ytm_abc123', 'Midnight Echo', 'Luna Ray', 'Neon Skies',
                    'https://img.example/1.jpg', '', 215000, 'YOUTUBE_MUSIC',
                    'Synthpop', 'Opus', 160, 1700000000001
                )
                """.trimIndent()
            )
        }

        val roomDb = openMigratedDb(context, dbName)
        try {
            val dao = roomDb.shadeDao()
            val liked = dao.observeLikedTracks().first()
            val playlists = dao.observePlaylists().first()
            val playlistTracks = dao.observeAllPlaylistTracks().first()

            assertEquals(1, liked.size)
            assertEquals("ytm_abc123", liked.first().id)
            assertEquals("Midnight Echo", liked.first().title)

            assertEquals(1, playlists.size)
            assertEquals(7L, playlists.first().id)
            assertEquals("Night Drive", playlists.first().name)

            assertEquals(1, playlistTracks.size)
            assertEquals(7L, playlistTracks.first().playlistId)
            assertEquals("ytm_abc123", playlistTracks.first().trackId)

            dao.insertDownloadedTrack(
                DownloadedTrackEntity(
                    id = "ytm_abc123",
                    title = "Midnight Echo",
                    artist = "Luna Ray",
                    album = "Neon Skies",
                    artworkUrl = "https://img.example/1.jpg",
                    localArtworkPath = "/old/path/art.jpg",
                    localAudioPath = "/old/path/song.m4a",
                    localLrcContent = "",
                    lyricsSynced = false,
                    lyricsInstrumental = false,
                    durationMs = 215_000L,
                    genre = "Synthpop",
                    codecBadge = "AAC",
                    bitrateKbps = 256,
                    fileSizeBytes = 4_200_000L,
                    isExplicit = false,
                    releaseYear = "2024",
                    videoId = "abc123"
                )
            )
            val savedDownload = dao.getDownloadedTrack("ytm_abc123")
            assertNotNull(savedDownload)
            assertEquals("Midnight Echo", savedDownload?.title)
        } finally {
            roomDb.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun `migration from v2 to v3 preserves existing tables`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_v2_to_v3_test.db"
        context.deleteDatabase(dbName)

        createVersionedDb(context, dbName, version = 2) { db ->
            db.execSQL("CREATE TABLE IF NOT EXISTS `liked_tracks` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT NOT NULL, `artworkUrl` TEXT NOT NULL, `audioUrl` TEXT NOT NULL, `durationMs` INTEGER NOT NULL, `source` TEXT NOT NULL, `genre` TEXT NOT NULL, `codecBadge` TEXT NOT NULL, `bitrateKbps` INTEGER NOT NULL, `likedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
            db.execSQL("CREATE TABLE IF NOT EXISTS `playlists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `description` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `playlist_tracks` (`playlistId` INTEGER NOT NULL, `trackId` TEXT NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT NOT NULL, `artworkUrl` TEXT NOT NULL, `audioUrl` TEXT NOT NULL, `durationMs` INTEGER NOT NULL, `source` TEXT NOT NULL, `genre` TEXT NOT NULL, `codecBadge` TEXT NOT NULL, `bitrateKbps` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`playlistId`, `trackId`))")
            db.execSQL("CREATE TABLE IF NOT EXISTS `local_files` (`uriString` TEXT NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT NOT NULL, `durationMs` INTEGER NOT NULL, `codecBadge` TEXT NOT NULL, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`uriString`))")
            db.execSQL("CREATE TABLE IF NOT EXISTS `play_history` (`entryId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `trackId` TEXT NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT NOT NULL, `artworkUrl` TEXT NOT NULL, `audioUrl` TEXT NOT NULL, `durationMs` INTEGER NOT NULL, `source` TEXT NOT NULL, `genre` TEXT NOT NULL, `codecBadge` TEXT NOT NULL, `bitrateKbps` INTEGER NOT NULL, `playedMs` INTEGER NOT NULL, `playedAt` INTEGER NOT NULL, `hourOfDay` INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `blocked_artists` (`artistNameLower` TEXT NOT NULL, `displayName` TEXT NOT NULL, `blockedAt` INTEGER NOT NULL, PRIMARY KEY(`artistNameLower`))")

            db.execSQL("INSERT INTO `liked_tracks` VALUES ('trk_1', 'Starlight', 'Muse', 'Black Holes', '', '', 240000, 'YOUTUBE_MUSIC', 'Rock', 'Opus', 160, 1700000000000)")
            db.execSQL("INSERT INTO `playlists` (`id`, `name`, `description`, `createdAt`) VALUES (3, 'Gym', '', 1700000000000)")
            db.execSQL("INSERT INTO `playlist_tracks` VALUES (3, 'trk_1', 'Starlight', 'Muse', 'Black Holes', '', '', 240000, 'YOUTUBE_MUSIC', 'Rock', 'Opus', 160, 1700000000000)")
        }

        val roomDb = openMigratedDb(context, dbName)
        try {
            val dao = roomDb.shadeDao()
            assertEquals(1, dao.observeLikedTracks().first().size)
            assertEquals("Gym", dao.observePlaylists().first().single().name)
            assertEquals(1, dao.observeAllPlaylistTracks().first().size)
            assertEquals(0, dao.getDownloadedTracksSnapshot().size)
        } finally {
            roomDb.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun `migration from v3 to v4 backs up db, preserves tables, and creates track_metadata`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_v3_to_v4_test.db"
        context.deleteDatabase(dbName)

        createVersionedDb(context, dbName, version = 3) { db ->
            db.execSQL("CREATE TABLE IF NOT EXISTS `liked_tracks` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT NOT NULL, `artworkUrl` TEXT NOT NULL, `audioUrl` TEXT NOT NULL, `durationMs` INTEGER NOT NULL, `source` TEXT NOT NULL, `genre` TEXT NOT NULL, `codecBadge` TEXT NOT NULL, `bitrateKbps` INTEGER NOT NULL, `likedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
            db.execSQL("CREATE TABLE IF NOT EXISTS `playlists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `description` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `playlist_tracks` (`playlistId` INTEGER NOT NULL, `trackId` TEXT NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT NOT NULL, `artworkUrl` TEXT NOT NULL, `audioUrl` TEXT NOT NULL, `durationMs` INTEGER NOT NULL, `source` TEXT NOT NULL, `genre` TEXT NOT NULL, `codecBadge` TEXT NOT NULL, `bitrateKbps` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`playlistId`, `trackId`))")
            db.execSQL("CREATE TABLE IF NOT EXISTS `local_files` (`uriString` TEXT NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT NOT NULL, `durationMs` INTEGER NOT NULL, `codecBadge` TEXT NOT NULL, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`uriString`))")
            db.execSQL("CREATE TABLE IF NOT EXISTS `play_history` (`entryId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `trackId` TEXT NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT NOT NULL, `artworkUrl` TEXT NOT NULL, `audioUrl` TEXT NOT NULL, `durationMs` INTEGER NOT NULL, `source` TEXT NOT NULL, `genre` TEXT NOT NULL, `codecBadge` TEXT NOT NULL, `bitrateKbps` INTEGER NOT NULL, `playedMs` INTEGER NOT NULL, `playedAt` INTEGER NOT NULL, `hourOfDay` INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `blocked_artists` (`artistNameLower` TEXT NOT NULL, `displayName` TEXT NOT NULL, `blockedAt` INTEGER NOT NULL, PRIMARY KEY(`artistNameLower`))")
            db.execSQL("CREATE TABLE IF NOT EXISTS `downloaded_tracks` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT NOT NULL, `artworkUrl` TEXT NOT NULL, `localArtworkPath` TEXT NOT NULL, `localAudioPath` TEXT NOT NULL, `localLrcContent` TEXT NOT NULL, `lyricsSynced` INTEGER NOT NULL, `lyricsInstrumental` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, `genre` TEXT NOT NULL, `codecBadge` TEXT NOT NULL, `bitrateKbps` INTEGER NOT NULL, `fileSizeBytes` INTEGER NOT NULL, `isExplicit` INTEGER NOT NULL, `releaseYear` TEXT NOT NULL, `videoId` TEXT NOT NULL, `downloadedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
            db.execSQL("INSERT INTO `liked_tracks` VALUES ('trk_v3', 'Oviman', 'Tanveer Evan', 'Single', '', '', 220000, 'MUSIC_CATALOG', 'Music', 'M4A', 256, 1700000000000)")
        }

        val backup = ShadeDatabase.backupDatabaseBeforeMigrationIfNeeded(context, dbName, targetVersion = 4)
        assertNotNull("Expected pre-migration backup file to be created", backup)

        val roomDb = openMigratedDb(context, dbName)
        try {
            val dao = roomDb.shadeDao()
            assertEquals(1, dao.observeLikedTracks().first().size)
            dao.upsertTrackMetadata(
                TrackMetadataEntity(
                    trackId = "trk_v3",
                    language = "bn",
                    languageConfidence = 1.0f,
                    languageSource = "MANUAL"
                )
            )
            val meta = dao.getTrackMetadata("trk_v3")
            assertNotNull(meta)
            assertEquals("bn", meta?.language)
            assertEquals("MANUAL", meta?.languageSource)
        } finally {
            roomDb.close()
            context.deleteDatabase(dbName)
            backup?.delete()
        }
    }

    @Test
    fun `offline storage paths resolve files after filesDir prefix change`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val audioDir = File(context.filesDir, "offline_downloads/audio").apply { mkdirs() }
        val artDir = File(context.filesDir, "offline_downloads/artwork").apply { mkdirs() }
        val audioFile = File(audioDir, "ytm_999.m4a").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val artFile = File(artDir, "ytm_999.jpg").apply { writeBytes(byteArrayOf(5, 6, 7)) }

        try {
            val staleAudioPath = "/data/user/10/com.jelly.beat/files/offline_downloads/audio/ytm_999.m4a"
            val staleArtPath = "/data/user/10/com.jelly.beat/files/offline_downloads/artwork/ytm_999.jpg"

            val resolvedAudio = OfflineStoragePaths.resolveAudioFile(context, staleAudioPath)
            val resolvedArt = OfflineStoragePaths.resolveArtworkFile(context, staleArtPath)
            val missingAudio = OfflineStoragePaths.resolveAudioFile(context, "/data/user/10/com.jelly.beat/files/offline_downloads/audio/missing.m4a")

            assertEquals(audioFile.absolutePath, resolvedAudio?.absolutePath)
            assertEquals(artFile.absolutePath, resolvedArt?.absolutePath)
            assertNull(missingAudio)

            val entity = DownloadedTrackEntity(
                id = "ytm_999",
                title = "Resilient Song",
                artist = "Artist",
                album = "Album",
                artworkUrl = "https://example.com/art.jpg",
                localArtworkPath = staleArtPath,
                localAudioPath = staleAudioPath,
                localLrcContent = "",
                lyricsSynced = false,
                lyricsInstrumental = false,
                durationMs = 180_000L,
                genre = "Pop",
                codecBadge = "AAC",
                bitrateKbps = 256,
                fileSizeBytes = 4L,
                isExplicit = false,
                releaseYear = "2025",
                videoId = "999"
            )
            val resolvedTrack = OfflineStoragePaths.toResolvedTrack(context, entity)
            assertEquals(Uri.fromFile(artFile).toString(), resolvedTrack.artworkUrl)
        } finally {
            audioFile.delete()
            artFile.delete()
        }
    }

    private fun createVersionedDb(
        context: Context,
        dbName: String,
        version: Int,
        onCreateBlock: (SQLiteDatabase) -> Unit
    ) {
        val helper = object : SQLiteOpenHelper(context, dbName, null, version) {
            override fun onCreate(db: SQLiteDatabase) {
                onCreateBlock(db)
            }

            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        helper.writableDatabase.close()
        helper.close()
    }

    private fun openMigratedDb(context: Context, dbName: String): ShadeDatabase {
        return Room.databaseBuilder(context, ShadeDatabase::class.java, dbName)
            .addMigrations(ShadeDatabase.MIGRATION_1_2, ShadeDatabase.MIGRATION_2_3, ShadeDatabase.MIGRATION_3_4)
            .fallbackToDestructiveMigrationOnDowngrade(true)
            .allowMainThreadQueries()
            .build()
    }
}
