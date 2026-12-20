package com.example.share

import com.example.model.Track
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistShareMatcherTest {

    @Test
    fun matchesExactNormalizedFuzzyRomanized_andSkipsShortSongs() {
        val library = listOf(
            Track(id = "yt_exact", title = "Blinding Lights", artist = "The Weeknd", durationMs = 200_000L),
            Track(id = "local_norm", title = "Shape of You (Official Video)", artist = "Ed Sheeran feat. Someone", durationMs = 233_000L),
            Track(id = "local_fuzzy", title = "Starboy", artist = "The Weeknd", durationMs = 230_000L),
            Track(id = "local_bn", title = "ভালোবাসি", artist = "Arijit", durationMs = 210_000L)
        )

        val payload = JellyBeatPlaylistShare.SharedPlaylistPayload(
            name = "Friends Mix",
            tracks = listOf(
                JellyBeatPlaylistShare.SharedTrack(title = "Blinding Lights", artist = "The Weeknd", durationMs = 200_000L, sourceId = "exact"),
                JellyBeatPlaylistShare.SharedTrack(title = "Shape of You", artist = "Ed Sheeran", durationMs = 233_000L),
                JellyBeatPlaylistShare.SharedTrack(title = "Starby", artist = "The Weeknd", durationMs = 231_500L),
                JellyBeatPlaylistShare.SharedTrack(title = "bhalobashi", artist = "Arijit", durationMs = 210_000L),
                JellyBeatPlaylistShare.SharedTrack(title = "Short Clip", artist = "Bot", durationMs = 20_000L),
                JellyBeatPlaylistShare.SharedTrack(title = "Completely Missing Track", artist = "Unknown", durationMs = 190_000L)
            )
        )

        val summary = PlaylistShareMatcher.matchPlaylist(
            payload = payload,
            libraryTracks = library,
            hideShortSongsEnabled = true,
            minSongDurationMs = 60_000L
        )

        assertEquals(1, summary.skippedShortCount)
        assertEquals(2, summary.foundCount)       // exact sourceId + exact normalized
        assertEquals(2, summary.possibleCount)    // fuzzy + romanized Bangla
        assertEquals(1, summary.missingCount)     // not on device
    }
}
