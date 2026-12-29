package com.example.data.local

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.File
import java.io.RandomAccessFile

@Database(
    entities = [
        LikedTrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class,
        LocalFileEntity::class,
        PlayHistoryEntity::class,
        BlockedArtistEntity::class,
        DownloadedTrackEntity::class,
        TrackMetadataEntity::class,
        SyncTombstoneEntity::class
    ],
    version = 5,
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

        @VisibleForTesting
        internal val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `track_metadata` (
                        `trackId` TEXT NOT NULL,
                        `language` TEXT NOT NULL DEFAULT 'unknown',
                        `languageConfidence` REAL NOT NULL DEFAULT 0.0,
                        `languageSource` TEXT NOT NULL DEFAULT 'NONE',
                        `manualOverrideAt` INTEGER NOT NULL DEFAULT 0,
                        `resolvedGenre` TEXT NOT NULL DEFAULT '',
                        `releaseYear` TEXT NOT NULL DEFAULT '',
                        `moodsCsv` TEXT NOT NULL DEFAULT '',
                        `energy` REAL NOT NULL DEFAULT -1.0,
                        `tempoBpm` REAL NOT NULL DEFAULT -1.0,
                        `enrichedAt` INTEGER NOT NULL DEFAULT 0,
                        `updatedAt` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`trackId`)
                    )
                    """.trimIndent()
                )
            }
        }

        @VisibleForTesting
        internal val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                ensureColumns(
                    db,
                    "liked_tracks",
                    listOf("updatedAt" to "INTEGER NOT NULL DEFAULT 0")
                )
                db.execSQL("UPDATE `liked_tracks` SET `updatedAt` = `likedAt` WHERE `updatedAt` = 0")

                ensureColumns(
                    db,
                    "playlists",
                    listOf(
                        "syncId" to "TEXT NOT NULL DEFAULT ''",
                        "updatedAt" to "INTEGER NOT NULL DEFAULT 0"
                    )
                )
                db.execSQL(
                    """
                    UPDATE `playlists`
                    SET `syncId` = 'pl_' || `id` || '_' || lower(hex(randomblob(8)))
                    WHERE `syncId` = ''
                    """.trimIndent()
                )
                db.execSQL("UPDATE `playlists` SET `updatedAt` = `createdAt` WHERE `updatedAt` = 0")

                ensureColumns(
                    db,
                    "playlist_tracks",
                    listOf("position" to "INTEGER NOT NULL DEFAULT 0")
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sync_tombstones` (
                        `entityType` TEXT NOT NULL,
                        `entityId` TEXT NOT NULL,
                        `deletedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`entityType`, `entityId`)
                    )
                    """.trimIndent()
                )
            }
        }

        private const val DB_NAME = "shadetube_local.db"
        private const val CURRENT_DB_VERSION = 5

        /**
         * Creates a point-in-time backup of the SQLite database before running a schema migration
         * (if the on-disk DB has a lower SQLite `user_version` than [CURRENT_DB_VERSION]).
         * Retains the 3 most recent backups under `filesDir/db_backups/`.
         */
        @VisibleForTesting
        internal fun backupDatabaseBeforeMigrationIfNeeded(
            context: Context,
            dbName: String = DB_NAME,
            targetVersion: Int = CURRENT_DB_VERSION
        ): File? {
            return runCatching {
                val dbFile = context.getDatabasePath(dbName)
                if (!dbFile.exists() || dbFile.length() < 100L) return null
                val onDiskVersion = readSqliteUserVersion(dbFile) ?: return null
                if (onDiskVersion >= targetVersion) return null

                val backupDir = File(context.filesDir, "db_backups").apply { mkdirs() }
                val stamp = System.currentTimeMillis()
                val backupFile = File(backupDir, "${dbName}.v${onDiskVersion}.${stamp}.bak")
                dbFile.copyTo(backupFile, overwrite = true)

                // Copy companion WAL/SHM files if present so backup is consistent
                listOf("-wal", "-shm").forEach { suffix ->
                    val companion = File("${dbFile.absolutePath}$suffix")
                    if (companion.exists()) {
                        companion.copyTo(File("${backupFile.absolutePath}$suffix"), overwrite = true)
                    }
                }

                // Prune older backups, keeping the 3 most recent base `.bak` files
                val backups = backupDir.listFiles { f -> f.name.endsWith(".bak") }
                    ?.sortedByDescending { it.lastModified() }
                    .orEmpty()
                backups.drop(3).forEach { old ->
                    old.delete()
                    File("${old.absolutePath}-wal").delete()
                    File("${old.absolutePath}-shm").delete()
                }
                backupFile
            }.getOrNull()
        }

        private fun readSqliteUserVersion(dbFile: File): Int? = runCatching {
            RandomAccessFile(dbFile, "r").use { raf ->
                if (raf.length() < 64L) return null
                // SQLite header bytes 60..63 store big-endian 32-bit user_version
                raf.seek(60L)
                raf.readInt()
            }
        }.getOrNull()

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
                instance ?: run {
                    backupDatabaseBeforeMigrationIfNeeded(context.applicationContext, DB_NAME, CURRENT_DB_VERSION)
                    Room.databaseBuilder(
                        context.applicationContext,
                        ShadeDatabase::class.java,
                        DB_NAME
                    )
                        .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                        // Never wipe user playlists, favourites, or downloads on an app upgrade.
                        .fallbackToDestructiveMigrationOnDowngrade(true)
                        .build()
                }.also { instance = it }
            }
        }
    }
}
