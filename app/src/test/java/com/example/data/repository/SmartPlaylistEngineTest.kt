package com.example.data.repository

import com.example.data.local.PlayEngagementEvent
import com.example.data.local.PlayHistoryEntity
import com.example.data.local.PlayOrigin
import com.example.data.local.SmartPlaylistSize
import com.example.data.local.SmartTimeWindow
import com.example.model.Track
import com.example.model.TrackSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SmartPlaylistEngineTest {

    private val now = 1_800_000_000_000L
    private val dayMs = 24L * 60L * 60L * 1000L

    private fun historyRow(id: String, title: String, artist: String, playedAt: Long = now - dayMs) =
        PlayHistoryEntity(
            trackId = id,
            title = title,
            artist = artist,
            album = "",
            artworkUrl = "",
            audioUrl = "",
            durationMs = 200_000L,
            source = TrackSource.MUSIC_CATALOG.name,
            genre = "Pop",
            codecBadge = "M4A",
            bitrateKbps = 128,
            playedMs = 180_000L,
            playedAt = playedAt,
            hourOfDay = 14
        )

    private fun event(id: String, artist: String, daysAgo: Long, secondsPlayed: Int = 120, earlySkip: Boolean = false) =
        PlayEngagementEvent(
            trackId = id,
            dayKey = "2026-12-01",
            timestampMs = now - daysAgo * dayMs,
            origin = PlayOrigin.HOME,
            playedFull = secondsPlayed >= 150,
            isFavorite = false,
            weight = 0.9,
            earlySkip = earlySkip,
            artist = artist,
            secondsPlayed = secondsPlayed
        )

    @Test
    fun recencyWeighting_recent90PlaysBeats200PlaysTwoYearsAgo() {
        val oldEvents = List(200) { event("old", "Arijit Singh", daysAgo = 730, secondsPlayed = 180) }
        val recentEvents = List(90) { event("recent", "Arijit Singh", daysAgo = 10, secondsPlayed = 180) }
        val history = listOf(
            historyRow("old", "Old Hit", "Arijit Singh", now - 730 * dayMs),
            historyRow("recent", "New Favorite", "Arijit Singh", now - 10 * dayMs)
        )

        val preview = SmartPlaylistEngine.buildRankedPreview(
            selectedArtists = listOf("Arijit Singh"),
            timeWindow = SmartTimeWindow.ALL_TIME,
            sizeOption = SmartPlaylistSize.TOP_10,
            includeFeatured = true,
            events = oldEvents + recentEvents,
            history = history,
            suggestedCatalogTracks = emptyList(),
            nowMs = now
        )

        assertEquals(2, preview.tracks.size)
        assertEquals("recent", preview.tracks[0].track.id)
        assertEquals("old", preview.tracks[1].track.id)
    }

    @Test
    fun skipsUnder30SecondsAreIgnored() {
        val events = listOf(
            event("skipped", "Tahsan", daysAgo = 1, secondsPlayed = 12, earlySkip = true),
            event("skipped", "Tahsan", daysAgo = 1, secondsPlayed = 25, earlySkip = false),
            event("real", "Tahsan", daysAgo = 2, secondsPlayed = 45, earlySkip = false)
        )
        val history = listOf(
            historyRow("skipped", "Skipped Song", "Tahsan"),
            historyRow("real", "Real Listen", "Tahsan")
        )

        val preview = SmartPlaylistEngine.buildRankedPreview(
            selectedArtists = listOf("Tahsan"),
            timeWindow = SmartTimeWindow.LAST_30_DAYS,
            sizeOption = SmartPlaylistSize.TOP_10,
            includeFeatured = true,
            events = events,
            history = history,
            suggestedCatalogTracks = emptyList(),
            nowMs = now
        )

        assertEquals(1, preview.tracks.size)
        assertEquals("real", preview.tracks[0].track.id)
    }

    @Test
    fun duplicatesRemasterAndSingleCollapseIntoOneSong() {
        val events = listOf(
            event("v1", "Coldplay", daysAgo = 3, secondsPlayed = 180),
            event("v2", "Coldplay", daysAgo = 1, secondsPlayed = 180)
        )
        val history = listOf(
            historyRow("v1", "Yellow (Single Version)", "Coldplay"),
            historyRow("v2", "Yellow (2024 Remastered)", "Coldplay")
        )

        val preview = SmartPlaylistEngine.buildRankedPreview(
            selectedArtists = listOf("Coldplay"),
            timeWindow = SmartTimeWindow.ALL_TIME,
            sizeOption = SmartPlaylistSize.TOP_10,
            includeFeatured = true,
            events = events,
            history = history,
            suggestedCatalogTracks = emptyList(),
            nowMs = now
        )

        assertEquals(1, preview.tracks.size)
        assertEquals(2, preview.tracks[0].validPlayCount)
    }

    @Test
    fun featuredArtistToggleControlsMatching() {
        val featTrack = Track(id = "f1", title = "Collab", artist = "Pritam feat. Arijit Singh")
        assertTrue(SmartPlaylistEngine.matchesSelectedArtists(featTrack, listOf("Arijit Singh"), includeFeatured = true))
        assertFalse(SmartPlaylistEngine.matchesSelectedArtists(featTrack, listOf("Arijit Singh"), includeFeatured = false))
    }

    @Test
    fun thinHistoryFillsWithSuggestedAndSkipsUnavailable() {
        val suggested = listOf(
            Track(id = "bad", title = "Broken", artist = "Anupam Roy"),
            Track(id = "s1", title = "Amake Amar Moto", artist = "Anupam Roy"),
            Track(id = "s2", title = "Bawra Mann", artist = "Anupam Roy")
        )
        val preview = SmartPlaylistEngine.buildRankedPreview(
            selectedArtists = listOf("Anupam Roy"),
            timeWindow = SmartTimeWindow.ALL_TIME,
            sizeOption = SmartPlaylistSize.TOP_10,
            includeFeatured = true,
            events = emptyList(),
            history = emptyList(),
            suggestedCatalogTracks = suggested,
            unplayableTrackIds = setOf("bad"),
            nowMs = now
        )

        assertEquals(1, preview.skippedUnavailableCount)
        assertEquals(2, preview.tracks.size)
        assertTrue(preview.tracks.all { it.isSuggested })
    }

    @Test
    fun pinnedTrackStaysLockedAtPositionAcrossRefresh() {
        val tracks = listOf(
            SmartPlaylistPreviewTrack(Track(id = "t1", title = "One", artist = "A"), 20, 20.0, now),
            SmartPlaylistPreviewTrack(Track(id = "t2", title = "Two", artist = "A"), 15, 15.0, now),
            SmartPlaylistPreviewTrack(Track(id = "t3", title = "Three", artist = "A"), 5, 5.0, now)
        )
        val merged = SmartPlaylistEngine.mergeWithPinnedPositions(tracks, pinnedPositions = mapOf("t3" to 0))
        assertEquals("t3", merged[0].track.id)
        assertTrue(merged[0].isPinned)
        assertEquals("t1", merged[1].track.id)
        assertEquals("t2", merged[2].track.id)
    }

    @Test
    fun weightedShuffleFavorsHighPlayCountTracks() {
        val top = Track(id = "top", title = "Top", artist = "A")
        val low1 = Track(id = "l1", title = "Low1", artist = "A")
        val low2 = Track(id = "l2", title = "Low2", artist = "A")
        val tracks = listOf(low1, low2, top)
        val counts = mapOf("top" to 100, "l1" to 1, "l2" to 1)

        val rng = Random(42)
        var topFirstCount = 0
        repeat(100) {
            if (SmartPlaylistEngine.weightedShuffle(tracks, counts, rng).first().id == "top") {
                topFirstCount++
            }
        }
        assertTrue("Expected top track to lead weighted shuffle most of the time, got $topFirstCount", topFirstCount > 70)
    }
}
