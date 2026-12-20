package com.example.data.repository

import com.example.data.local.PlaylistEntity
import com.example.data.local.SearchHistoryEntry
import com.example.data.local.SearchHistoryStore
import com.example.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineSearchEngineTest {

    private fun track(id: String, title: String, artist: String, album: String = "") = Track(
        id = id,
        title = title,
        artist = artist,
        album = album
    )

    @Test
    fun `offline search ranks exact title above prefix and substring matches`() {
        val pool = listOf(
            track("1", "My Karone Story", "Other Artist"),
            track("2", "Karone Okarone", "Minar Rahman"),
            track("3", "Karone", "Minar Rahman")
        )
        val res = OfflineSearchEngine.searchTracksOffline("Karone", pool)
        assertEquals(listOf("3", "2", "1"), res.map { it.id })
    }

    @Test
    fun `search history deduplicates case-insensitively and caps at 50 entries`() {
        var list = emptyList<SearchHistoryEntry>()
        for (i in 1..60) {
            list = SearchHistoryStore.mergeHistory(list, "Query $i", "ALL", nowMs = i.toLong())
        }
        assertEquals(50, list.size)
        assertEquals("Query 60", list.first().query)

        // Re-searching an older query with different casing moves it to the top without duplicating
        list = SearchHistoryStore.mergeHistory(list, "query 55", "SONGS", nowMs = 999L)
        assertEquals(50, list.size)
        assertEquals("query 55", list.first().query)
        assertEquals(1, list.count { it.query.equals("Query 55", ignoreCase = true) })
    }

    @Test
    fun `suggestions exclude disliked tracks and hide history when disabled`() {
        val history = listOf(SearchHistoryEntry("Arijit Singh", "ALL", 100L))
        val tracks = listOf(
            track("good", "Tum Hi Ho", "Arijit Singh"),
            track("bad", "Tum Hi Ho Remix", "Arijit Singh")
        )
        val playlists = listOf(PlaylistEntity(id = 1L, name = "Arijit Chill"))

        val withHistory = OfflineSearchEngine.buildSuggestions(
            query = "Arijit",
            history = history,
            offlineTracks = tracks,
            playlists = playlists,
            dislikedTrackIds = setOf("bad"),
            useHistory = true
        )
        assertTrue(withHistory.any { it.source == SuggestionSource.HISTORY })
        assertFalse(withHistory.any { it.text.contains("Remix") })

        val withoutHistory = OfflineSearchEngine.buildSuggestions(
            query = "Arijit",
            history = history,
            offlineTracks = tracks,
            playlists = playlists,
            dislikedTrackIds = setOf("bad"),
            useHistory = false
        )
        assertFalse(withoutHistory.any { it.source == SuggestionSource.HISTORY })
    }

    @Test
    fun `playlist offline search matches by playlist name or contained track`() {
        val pl1 = PlaylistEntity(id = 1L, name = "Late Night Vibes")
        val pl2 = PlaylistEntity(id = 2L, name = "Workout")
        val map = mapOf(
            1L to listOf(track("t1", "Calm Song", "Artist A")),
            2L to listOf(track("t2", "Karone Okarone", "Minar Rahman"))
        )
        val res = OfflineSearchEngine.searchPlaylistsOffline("Minar", listOf(pl1, pl2), map)
        assertEquals(1, res.size)
        assertEquals("Workout", res.first().name)
    }
}
