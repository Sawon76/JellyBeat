package com.example.cloud

import com.example.data.local.LocalFileEntity
import com.example.model.Track
import com.example.model.TrackSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudSyncUnitTest {

    @Test
    fun canonicalId_keepsOnlineId_andFingerprintsLocalTrackWithoutFilePath() {
        val online = Track(
            id = "yt_abc123",
            title = "Blinding Lights",
            artist = "The Weeknd",
            source = TrackSource.MUSIC_CATALOG
        )
        assertEquals("yt_abc123", TrackIdentity.canonicalId(online))

        val localPhoneA = Track(
            id = "local_11111",
            title = "Bohemian Rhapsody",
            artist = "Queen",
            album = "A Night at the Opera",
            audioUrl = "content://media/external/audio/media/42",
            durationMs = 354_200L,
            source = TrackSource.LOCAL_FILE
        )
        val localPhoneB = localPhoneA.copy(
            id = "local_99999",
            audioUrl = "content://com.android.externalstorage.documents/document/primary:Music/queen.flac",
            durationMs = 354_800L // slight 600ms decoder difference
        )
        val fpA = TrackIdentity.canonicalId(localPhoneA)
        val fpB = TrackIdentity.canonicalId(localPhoneB)
        assertTrue(fpA.startsWith(TrackIdentity.LOCAL_FP_PREFIX))
        assertEquals(fpA, fpB)
    }

    @Test
    fun localTrackMatcher_matchesOnNewDevice_andFlagsUnmatchedAsUnavailable() {
        val syncedLocal = Track(
            id = TrackIdentity.localFingerprint("Numb", "Linkin Park", "Meteora", 187_000L),
            title = "Numb",
            artist = "Linkin Park",
            album = "Meteora",
            audioUrl = "",
            durationMs = 187_000L,
            source = TrackSource.LOCAL_FILE
        )
        val deviceFiles = listOf(
            LocalFileEntity(
                uriString = "content://media/external/audio/media/777",
                title = "Numb",
                artist = "Linkin Park",
                album = "Meteora",
                durationMs = 188_100L,
                codecBadge = "FLAC"
            )
        )

        val matched = TrackIdentity.resolveTrackForDevice(syncedLocal, deviceFiles)
        assertFalse(matched.unavailableOnDevice)
        assertEquals("content://media/external/audio/media/777", matched.audioUrl)

        val missing = TrackIdentity.resolveTrackForDevice(syncedLocal, emptyList())
        assertTrue(missing.unavailableOnDevice)
        assertEquals("", missing.audioUrl)
        assertEquals("Numb", missing.title) // Preserved, not deleted
    }

    @Test
    fun mergePlaylists_firstSignInMergesGuestAndCloud_andRespectsDeletions() {
        val guestOnly = SyncedPlaylistDoc(
            syncId = "pl_guest",
            name = "Gym Mix",
            updatedAt = 1_000L,
            tracks = listOf(SyncedTrackPayload("yt_1", "Song 1", "Artist A"))
        )
        val cloudOnly = SyncedPlaylistDoc(
            syncId = "pl_cloud",
            name = "Road Trip",
            updatedAt = 2_000L,
            tracks = listOf(SyncedTrackPayload("yt_2", "Song 2", "Artist B"))
        )
        val conflictLocalOld = SyncedPlaylistDoc(
            syncId = "pl_shared",
            name = "Old Name",
            updatedAt = 1_500L
        )
        val conflictRemoteNew = SyncedPlaylistDoc(
            syncId = "pl_shared",
            name = "Renamed on Tablet",
            updatedAt = 3_000L
        )
        val deletedLocally = SyncedPlaylistDoc(
            syncId = "pl_deleted",
            name = "",
            updatedAt = 4_000L,
            deleted = true,
            deletedAt = 4_000L
        )
        val stillAliveInCloud = SyncedPlaylistDoc(
            syncId = "pl_deleted",
            name = "Should Stay Deleted",
            updatedAt = 2_500L,
            deleted = false
        )

        val merged = CloudSyncMerger.mergePlaylists(
            local = mapOf(
                guestOnly.syncId to guestOnly,
                conflictLocalOld.syncId to conflictLocalOld,
                deletedLocally.syncId to deletedLocally
            ),
            remote = mapOf(
                cloudOnly.syncId to cloudOnly,
                conflictRemoteNew.syncId to conflictRemoteNew,
                stillAliveInCloud.syncId to stillAliveInCloud
            )
        )

        assertEquals(4, merged.size)
        assertEquals("Gym Mix", merged["pl_guest"]?.name)
        assertEquals("Road Trip", merged["pl_cloud"]?.name)
        assertEquals("Renamed on Tablet", merged["pl_shared"]?.name)
        assertTrue(merged["pl_deleted"]?.deleted == true)
    }

    @Test
    fun mergeLikes_newestEditWins_andTombstonesPreventResurrection() {
        val local = mapOf(
            "yt_1" to SyncedLikeEntry("yt_1", likedAt = 100L, updatedAt = 100L, deleted = false),
            "yt_2" to SyncedLikeEntry("yt_2", updatedAt = 500L, deleted = true, deletedAt = 500L)
        )
        val remote = mapOf(
            "yt_2" to SyncedLikeEntry("yt_2", likedAt = 200L, updatedAt = 200L, deleted = false),
            "yt_3" to SyncedLikeEntry("yt_3", likedAt = 300L, updatedAt = 300L, deleted = false)
        )

        val merged = CloudSyncMerger.mergeLikes(local, remote)
        assertFalse(merged["yt_1"]!!.deleted)
        assertTrue(merged["yt_2"]!!.deleted) // Unliked more recently -> stays deleted
        assertFalse(merged["yt_3"]!!.deleted)
    }

    @Test
    fun aggregateInstallStats_sumsAcrossInstalls_andRetryNeverDoubleCounts() {
        val phoneA = InstallMonthlyStatsDoc(
            installId = "install-A",
            monthKey = "2026-12",
            updatedAt = 1_000L,
            totalPlays = 10,
            totalPlayedMs = 1_800_000L,
            trackCounts = mapOf("yt_1" to 4, "yt_2" to 6),
            artistCounts = mapOf("Arijit Singh" to 10),
            artistMs = mapOf("Arijit Singh" to 1_800_000L)
        )
        // Retried upload of phoneA with same docId ("2026-12__install-A")
        val phoneARetry = phoneA.copy(updatedAt = 2_000L)
        val tabletB = InstallMonthlyStatsDoc(
            installId = "install-B",
            monthKey = "2026-12",
            updatedAt = 1_500L,
            totalPlays = 5,
            totalPlayedMs = 900_000L,
            trackCounts = mapOf("yt_1" to 3, "yt_3" to 2),
            artistCounts = mapOf("Arijit Singh" to 5),
            artistMs = mapOf("Arijit Singh" to 900_000L)
        )

        val agg = CloudSyncMerger.aggregateInstallStats(listOf(phoneA, phoneARetry, tabletB))
        assertEquals(15, agg.totalPlays)
        assertEquals(2_700_000L, agg.totalPlayedMs)
        assertEquals(7, agg.trackCounts["yt_1"])
        assertEquals(6, agg.trackCounts["yt_2"])
        assertEquals(2, agg.trackCounts["yt_3"])
        assertEquals(15, agg.artistCounts["Arijit Singh"])
        assertNotEquals(25, agg.totalPlays) // Confirmed: retry did NOT double-count phoneA
    }

    @Test
    fun mergeHistoryMonth_deduplicatesAndCapsAtLimit() {
        val local = (1..200).map { i ->
            SyncedHistoryEvent(trackId = "yt_$i", title = "T$i", artist = "A", playedAt = i * 10_000L)
        }
        val remote = (150..320).map { i ->
            SyncedHistoryEvent(trackId = "yt_$i", title = "T$i", artist = "A", playedAt = i * 10_000L)
        }

        val merged = CloudSyncMerger.mergeHistoryMonth(local, remote, maxEvents = 250)
        assertEquals(250, merged.size)
        // Newest events are kept
        assertEquals("yt_320", merged.first().trackId)
    }

    @Test
    fun shouldThrottleSync_enforces10MinuteIntervalExceptWhenForced() {
        val t0 = 1_000_000L
        assertTrue(CloudSyncMerger.shouldThrottleSync(t0, t0 + 5 * 60_000L, force = false))
        assertFalse(CloudSyncMerger.shouldThrottleSync(t0, t0 + 5 * 60_000L, force = true))
        assertFalse(CloudSyncMerger.shouldThrottleSync(t0, t0 + 10 * 60_000L, force = false))
        assertFalse(CloudSyncMerger.shouldThrottleSync(0L, t0, force = false))
    }
}
