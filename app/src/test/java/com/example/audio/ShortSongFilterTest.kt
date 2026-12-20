package com.example.audio

import com.example.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortSongFilterTest {

    private fun track(id: String, durationMs: Long, album: String = "Album A"): Track =
        Track(
            id = id,
            title = "Track $id",
            artist = "Artist",
            album = album,
            durationMs = durationMs
        )

    @Test
    fun boundaryDurations_atDefaultThreshold() {
        assertEquals(60_000L, ShortSongFilter.MIN_SONG_DURATION_MS)
        // Unknown / missing / zero durations stay allowed at list level for Layer 1/3 resolution
        assertTrue(ShortSongFilter.isDurationAllowed(null))
        assertTrue(ShortSongFilter.isDurationAllowed(0L))
        assertTrue(ShortSongFilter.isDurationAllowed(-100L))
        // Strictly shorter than 60,000 ms -> hidden
        assertFalse(ShortSongFilter.isDurationAllowed(1_000L))
        assertFalse(ShortSongFilter.isDurationAllowed(59_999L))
        // Exactly 60,000 ms or longer -> allowed
        assertTrue(ShortSongFilter.isDurationAllowed(60_000L))
        assertTrue(ShortSongFilter.isDurationAllowed(61_000L))
    }

    @Test
    fun thresholdChangesAndToggleOff() {
        assertFalse(ShortSongFilter.isDurationAllowed(29_999L, enabled = true, thresholdMs = 30_000L))
        assertTrue(ShortSongFilter.isDurationAllowed(30_000L, enabled = true, thresholdMs = 30_000L))

        assertFalse(ShortSongFilter.isDurationAllowed(89_999L, enabled = true, thresholdMs = 90_000L))
        assertTrue(ShortSongFilter.isDurationAllowed(90_000L, enabled = true, thresholdMs = 90_000L))

        assertFalse(ShortSongFilter.isDurationAllowed(119_999L, enabled = true, thresholdMs = 120_000L))
        assertTrue(ShortSongFilter.isDurationAllowed(120_000L, enabled = true, thresholdMs = 120_000L))

        // Disabled -> everything allowed
        assertTrue(ShortSongFilter.isDurationAllowed(5_000L, enabled = false, thresholdMs = 120_000L))
    }

    @Test
    fun queueWithShortSongs_filtersThemOut() {
        val rawQueue = listOf(
            track("short1", 12_000L),
            track("valid1", 180_000L),
            track("border", 59_999L),
            track("exact", 60_000L),
            track("unknown", 0L)
        )
        val filtered = ShortSongFilter.filterTracks(rawQueue, enabled = true, thresholdMs = ShortSongFilter.MIN_SONG_DURATION_MS)
        assertEquals(listOf("valid1", "exact", "unknown"), filtered.map { it.id })
    }

    @Test
    fun queueOfOnlyShortSongs_isEmptyAndShowsCleanMessage() {
        val onlyShort = listOf(
            track("ringtone", 8_000L),
            track("clip", 45_000L),
            track("intro", 59_999L)
        )
        val filtered = ShortSongFilter.filterTracks(onlyShort, enabled = true, thresholdMs = ShortSongFilter.MIN_SONG_DURATION_MS)
        assertTrue(filtered.isEmpty())
        assertEquals(
            "No songs longer than 1 minute found",
            ShortSongFilter.noValidTracksMessage(ShortSongFilter.MIN_SONG_DURATION_MS)
        )
    }

    @Test
    fun restoredQueueAndPlaylistCounts_matchVisibleSongs() {
        val savedPlaylist = listOf(
            track("a", 15_000L, album = "Mix"),
            track("b", 210_000L, album = "Mix"),
            track("c", 30_000L, album = "Mix"),
            track("d", 195_000L, album = "Mix")
        )
        val visible = ShortSongFilter.filterTracks(savedPlaylist, enabled = true, thresholdMs = ShortSongFilter.MIN_SONG_DURATION_MS)
        assertEquals(2, visible.size)
        assertEquals(405_000L, visible.sumOf { it.durationMs })
    }
}
