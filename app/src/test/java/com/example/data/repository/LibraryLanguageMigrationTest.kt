package com.example.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.DownloadedTrackEntity
import com.example.data.local.LikedTrackEntity
import com.example.data.local.PlayHistoryEntity
import com.example.data.local.ShadeDatabase
import com.example.data.local.TrackMetadataEntity
import com.example.model.LanguageSource
import com.example.model.TrackLanguage
import com.example.model.TrackSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LibraryLanguageMigrationTest {

    @Test
    fun `dry run reports changed and uncertain tracks without writing, real run applies and preserves manual overrides`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, ShadeDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val dao = db.shadeDao()

            // 1. Native Bangla script title (should classify as BANGLA via SCRIPT)
            dao.insertLikedTrack(
                LikedTrackEntity(
                    id = "bn_1",
                    title = "তুমি রবে নীরবে",
                    artist = "Tagore",
                    album = "Rabindra Sangeet",
                    artworkUrl = "",
                    audioUrl = "",
                    durationMs = 210_000L,
                    source = TrackSource.MUSIC_CATALOG.name,
                    genre = "Music",
                    codecBadge = "M4A",
                    bitrateKbps = 256
                )
            )
            // 2. Romanized Bangla title without lyrics (must be UNKNOWN / uncertain)
            dao.insertPlayHistory(
                PlayHistoryEntity(
                    trackId = "unk_1",
                    title = "Oviman",
                    artist = "Tanveer Evan",
                    album = "Oviman",
                    artworkUrl = "",
                    audioUrl = "",
                    durationMs = 220_000L,
                    source = TrackSource.MUSIC_CATALOG.name,
                    genre = "Music",
                    codecBadge = "M4A",
                    bitrateKbps = 256,
                    playedMs = 220_000L,
                    hourOfDay = 20
                )
            )
            // 3. Downloaded Hindi track with offline lyrics (should classify as HINDI via LYRICS)
            dao.insertDownloadedTrack(
                DownloadedTrackEntity(
                    id = "hi_dl_1",
                    title = "Tum Hi Ho",
                    artist = "Arijit Singh",
                    album = "Aashiqui 2",
                    artworkUrl = "",
                    localArtworkPath = "",
                    localAudioPath = "",
                    localLrcContent = "[00:05.00] Hum tere bin ab reh nahi sakte\n[00:10.00] Tere bina kya wajood mera\n[00:15.00] Kyunki tum hi ho zindagi ab tum hi ho\n[00:20.00] Mera dil aur meri dhadkan sirf tumhare liye hai",
                    lyricsSynced = true,
                    lyricsInstrumental = false,
                    durationMs = 260_000L,
                    genre = "Music",
                    codecBadge = "M4A",
                    bitrateKbps = 256,
                    fileSizeBytes = 1000L,
                    isExplicit = false,
                    releaseYear = "2013",
                    videoId = "hi_dl_1"
                )
            )
            // 4. Track with an existing MANUAL override (must be preserved across migration runs)
            dao.insertLikedTrack(
                LikedTrackEntity(
                    id = "manual_1",
                    title = "Oviman Live",
                    artist = "Tanveer Evan",
                    album = "Live",
                    artworkUrl = "",
                    audioUrl = "",
                    durationMs = 200_000L,
                    source = TrackSource.MUSIC_CATALOG.name,
                    genre = "Music",
                    codecBadge = "M4A",
                    bitrateKbps = 256
                )
            )
            dao.upsertTrackMetadata(
                TrackMetadataEntity(
                    trackId = "manual_1",
                    language = TrackLanguage.BANGLA.code,
                    languageConfidence = 1.0f,
                    languageSource = LanguageSource.MANUAL.name,
                    manualOverrideAt = 1_700_000_000_000L
                )
            )

            val migration = LibraryLanguageMigration(dao)

            // Dry run: reports 3 changes + 1 manual preserved + 1 uncertain, writes nothing
            val dryReport = migration.run(dryRun = true)
            assertTrue(dryReport.dryRun)
            assertEquals(4, dryReport.totalTracksScanned)
            assertEquals(3, dryReport.changedTracks.size)
            assertEquals(1, dryReport.manualPreservedCount)
            assertEquals(1, dryReport.uncertainTracks.size)
            assertEquals("unk_1", dryReport.uncertainTracks.single().trackId)
            // Verify DB was NOT modified by dry run
            assertEquals(1, dao.getAllTrackMetadataSnapshot().size)

            // Real run: applies changes
            val applyReport = migration.run(dryRun = false)
            assertEquals(3, applyReport.changedTracks.size)
            assertEquals(4, dao.getAllTrackMetadataSnapshot().size)
            assertEquals(TrackLanguage.BANGLA.code, dao.getTrackMetadata("bn_1")?.language)
            assertEquals(TrackLanguage.HINDI.code, dao.getTrackMetadata("hi_dl_1")?.language)
            assertEquals(TrackLanguage.UNKNOWN.code, dao.getTrackMetadata("unk_1")?.language)
            assertEquals(LanguageSource.MANUAL.name, dao.getTrackMetadata("manual_1")?.languageSource)

            // Re-run (idempotency): 0 changed, 3 unchanged, 1 manual preserved
            val rerunReport = migration.run(dryRun = false)
            assertEquals(0, rerunReport.changedTracks.size)
            assertEquals(3, rerunReport.unchangedCount)
            assertEquals(1, rerunReport.manualPreservedCount)
        } finally {
            db.close()
        }
    }
}
