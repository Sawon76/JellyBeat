package com.example.data.local

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        LikedTrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class,
        LocalFileEntity::class,
        PlayHistoryEntity::class,
        BlockedArtistEntity::class,
        DownloadedTrackEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class ShadeDatabase : RoomDatabase() {
    abstract fun shadeDao(): ShadeDao

    companion object {
        @VisibleForTesting
        internal val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `liked_tracks` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `artist` TEXT NOT NULL,
                        `album` TEXT NOT NULL DEFAULT '',
                        `artworkUrl` TEXT NOT NULL DEFAULT '',
                        `audioUrl` TEXT NOT NULL DEFAULT '',
                        `durationMs` INTEGER NOT NULL DEFAULT 0,
                        `source` TEXT NOT NULL DEFAULT 'MUSIC_CATALOG',
                        `genre` TEXT NOT NULL DEFAULT '',
                        `codecBadge` TEXT NOT NULL DEFAULT 'M4A',
                        `bitrateKbps` INTEGER NOT NULL DEFAULT 0,
                        `likedAt` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                ensureColumns(
                    db,
                    "liked_tracks",
                    listOf(
                        "album" to "TEXT NOT NULL DEFAULT ''",
                        "artworkUrl" to "TEXT NOT NULL DEFAULT ''",
                        "audioUrl" to "TEXT NOT NULL DEFAULT ''",
                        "durationMs" to "INTEGER NOT NULL DEFAULT 0",
                        "source" to "TEXT NOT NULL DEFAULT 'MUSIC_CATALOG'",
                        "genre" to "TEXT NOT NULL DEFAULT ''",
                        "codecBadge" to "TEXT NOT NULL DEFAULT 'M4A'",
                        "bitrateKbps" to "INTEGER NOT NULL DEFAULT 0",
                        "likedAt" to "INTEGER NOT NULL DEFAULT 0"
                    )
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `playlists` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `description` TEXT NOT NULL DEFAULT '',
                        `createdAt` INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                ensureColumns(
                    db,
                    "playlists",
                    listOf(
                        "description" to "TEXT NOT NULL DEFAULT ''",
                        "createdAt" to "INTEGER NOT NULL DEFAULT 0"
                    )
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `playlist_tracks` (
                        `playlistId` INTEGER NOT NULL,
                        `trackId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `artist` TEXT NOT NULL,
                        `album` TEXT NOT NULL DEFAULT '',
                        `artworkUrl` TEXT NOT NULL DEFAULT '',
                        `audioUrl` TEXT NOT NULL DEFAULT '',
                        `durationMs` INTEGER NOT NULL DEFAULT 0,
                        `source` TEXT NOT NULL DEFAULT 'MUSIC_CATALOG',
                        `genre` TEXT NOT NULL DEFAULT '',
                        `codecBadge` TEXT NOT NULL DEFAULT 'M4A',
                        `bitrateKbps` INTEGER NOT NULL DEFAULT 0,
                        `addedAt` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`playlistId`, `trackId`)
                    )
                    """.trimIndent()
                )
                ensureColumns(
                    db,
                    "playlist_tracks",
                    listOf(
                        "album" to "TEXT NOT NULL DEFAULT ''",
                        "artworkUrl" to "TEXT NOT NULL DEFAULT ''",
                        "audioUrl" to "TEXT NOT NULL DEFAULT ''",
                        "durationMs" to "INTEGER NOT NULL DEFAULT 0",
                        "source" to "TEXT NOT NULL DEFAULT 'MUSIC_CATALOG'",
                        "genre" to "TEXT NOT NULL DEFAULT ''",
                        "codecBadge" to "TEXT NOT NULL DEFAULT 'M4A'",
                        "bitrateKbps" to "INTEGER NOT NULL DEFAULT 0",
                        "addedAt" to "INTEGER NOT NULL DEFAULT 0"
                    )
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `local_files` (
                        `uriString` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `artist` TEXT NOT NULL DEFAULT 'Local Artist',
                        `album` TEXT NOT NULL DEFAULT 'Device Storage',
                        `durationMs` INTEGER NOT NULL DEFAULT 0,
                        `codecBadge` TEXT NOT NULL DEFAULT 'AUDIO',
                        `addedAt` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`uriString`)
                    )
                    """.trimIndent()
                )
                ensureColumns(
                    db,
                    "local_files",
                    listOf(
                        "artist" to "TEXT NOT NULL DEFAULT 'Local Artist'",
                        "album" to "TEXT NOT NULL DEFAULT 'Device Storage'",
                        "durationMs" to "INTEGER NOT NULL DEFAULT 0",
                        "codecBadge" to "TEXT NOT NULL DEFAULT 'AUDIO'",
                        "addedAt" to "INTEGER NOT NULL DEFAULT 0"
                    )
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `play_history` (
                        `entryId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `trackId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `artist` TEXT NOT NULL,
                        `album` TEXT NOT NULL DEFAULT '',
                        `artworkUrl` TEXT NOT NULL DEFAULT '',
                        `audioUrl` TEXT NOT NULL DEFAULT '',
                        `durationMs` INTEGER NOT NULL DEFAULT 0,
                        `source` TEXT NOT NULL DEFAULT 'MUSIC_CATALOG',
                        `genre` TEXT NOT NULL DEFAULT '',
                        `codecBadge` TEXT NOT NULL DEFAULT 'M4A',
                        `bitrateKbps` INTEGER NOT NULL DEFAULT 0,
                        `playedMs` INTEGER NOT NULL DEFAULT 0,
                        `playedAt` INTEGER NOT NULL DEFAULT 0,
                        `hourOfDay` INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                ensureColumns(
                    db,
                    "play_history",
                    listOf(
                        "album" to "TEXT NOT NULL DEFAULT ''",
                        "artworkUrl" to "TEXT NOT NULL DEFAULT ''",
                        "audioUrl" to "TEXT NOT NULL DEFAULT ''",
                        "durationMs" to "INTEGER NOT NULL DEFAULT 0",
                        "source" to "TEXT NOT NULL DEFAULT 'MUSIC_CATALOG'",
                        "genre" to "TEXT NOT NULL DEFAULT ''",
                        "codecBadge" to "TEXT NOT NULL DEFAULT 'M4A'",
                        "bitrateKbps" to "INTEGER NOT NULL DEFAULT 0",
                        "playedMs" to "INTEGER NOT NULL DEFAULT 0",
                        "playedAt" to "INTEGER NOT NULL DEFAULT 0",
                        "hourOfDay" to "INTEGER NOT NULL DEFAULT 0"
                    )
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `blocked_artists` (
                        `artistNameLower` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `blockedAt` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`artistNameLower`)
                    )
                    """.trimIndent()
                )
                ensureColumns(
                    db,
                    "blocked_artists",
                    listOf(
                        "displayName" to "TEXT NOT NULL DEFAULT ''",
                        "blockedAt" to "INTEGER NOT NULL DEFAULT 0"
                    )
                )
            }
        }

        @VisibleForTesting
        internal val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `downloaded_tracks` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `artist` TEXT NOT NULL,
                        `album` TEXT NOT NULL,
                        `artworkUrl` TEXT NOT NULL,
                        `localArtworkPath` TEXT NOT NULL,
                        `localAudioPath` TEXT NOT NULL,
                        `localLrcContent` TEXT NOT NULL,
                        `lyricsSynced` INTEGER NOT NULL,
                        `lyricsInstrumental` INTEGER NOT NULL,
                        `durationMs` INTEGER NOT NULL,
                        `genre` TEXT NOT NULL,
                        `codecBadge` TEXT NOT NULL,
                        `bitrateKbps` INTEGER NOT NULL,
                        `fileSizeBytes` INTEGER NOT NULL,
                        `isExplicit` INTEGER NOT NULL,
                        `releaseYear` TEXT NOT NULL,
                        `videoId` TEXT NOT NULL,
                        `downloadedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        private fun ensureColumns(
            db: SupportSQLiteDatabase,
            tableName: String,
            requiredColumns: List<Pair<String, String>>
        ) {
            val existing = HashSet<String>()
            db.query("PRAGMA table_info(`$tableName`)").use { cursor ->
                val nameIdx = cursor.getColumnIndex("name")
                while (cursor.moveToNext()) {
                    if (nameIdx >= 0) {
                        existing.add(cursor.getString(nameIdx))
                    }
                }
            }
            for ((colName, colDef) in requiredColumns) {
                if (colName !in existing) {
                    db.execSQL("ALTER TABLE `$tableName` ADD COLUMN `$colName` $colDef")
                }
            }
        }

        @Volatile
        private var instance: ShadeDatabase? = null

        fun getInstance(context: Context): ShadeDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    ShadeDatabase::class.java,
                    "shadetube_local.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    // Never wipe user playlists, favourites, or downloads on an app upgrade.
                    .fallbackToDestructiveMigrationOnDowngrade(true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
