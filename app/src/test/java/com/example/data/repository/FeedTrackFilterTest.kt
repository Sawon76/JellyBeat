package com.example.data.repository

import com.example.model.Track
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedTrackFilterTest {

    private fun track(
        title: String = "Normal Song",
        artist: String = "Normal Artist",
        album: String = "",
        durationMs: Long = 210_000L
    ) = Track(
        id = "yt_test_${title.hashCode()}",
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs
    )

    @Test
    fun `duration rules allow up to 15_00 and hide over 15_00 or zero`() {
        // 14:59 and 15:00 shown
        assertTrue(FeedTrackFilter.isAllowedInFeed(track(durationMs = 14L * 60_000L + 59_000L)))
        assertTrue(FeedTrackFilter.isAllowedInFeed(track(durationMs = 15L * 60_000L)))

        // 15:01 and 1:00:00 hidden
        assertFalse(FeedTrackFilter.isAllowedInFeed(track(durationMs = 15L * 60_000L + 1_000L)))
        assertFalse(FeedTrackFilter.isAllowedInFeed(track(durationMs = 60L * 60_000L)))

        // Missing / zero / negative hidden
        assertFalse(FeedTrackFilter.isAllowedInFeed(track(durationMs = 0L)))
        assertFalse(FeedTrackFilter.isAllowedInFeed(track(durationMs = -1000L)))
    }

    @Test
    fun `lofi variants in title artist or album are hidden`() {
        val hiddenTitles = listOf(
            "Lofi Mix",
            "LO-FI Beats",
            "lo fi study",
            "song_lofi",
            "lofibeats",
            "\uD835\uDC0B\uD835\uDC28\uD835\uDC05\uD835\uDC22 Chill" // 𝐋𝐨𝐅𝐢 Chill (mathematical bold Unicode)
        )
        for (t in hiddenTitles) {
            assertFalse("Expected hidden title: $t", FeedTrackFilter.isAllowedInFeed(track(title = t)))
        }

        // Artist "Lofi Girl" hidden
        assertFalse(FeedTrackFilter.isAllowedInFeed(track(title = "Rainy Night", artist = "Lofi Girl")))

        // Album containing Lo-Fi hidden
        assertFalse(FeedTrackFilter.isAllowedInFeed(track(title = "Midnight", artist = "Chillhop", album = "Lo-Fi Sessions")))
    }

    @Test
    fun `non-lofi words containing lo and fi substrings are shown`() {
        val shownTitles = listOf(
            "Hello Fiona",
            "Halo Fire",
            "Solo Fight"
        )
        for (t in shownTitles) {
            assertTrue("Expected shown title: $t", FeedTrackFilter.isAllowedInFeed(track(title = t)))
        }
    }
}
