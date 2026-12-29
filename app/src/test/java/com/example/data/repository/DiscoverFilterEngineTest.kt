package com.example.data.repository

import com.example.data.local.PlayOrigin
import com.example.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoverFilterEngineTest {

    private fun track(
        id: String,
        title: String = "Song $id",
        artist: String = "Artist $id",
        releaseYear: String = "2024",
        durationMs: Long = 210_000L
    ) = Track(
        id = id,
        title = title,
        artist = artist,
        releaseYear = releaseYear,
        durationMs = durationMs
    )

    @Test
    fun `excludes liked tracks, tracks played 3 or more times, not interested, and blocked artists`() {
        val user = DiscoverUserContext(
            likedTrackIds = setOf("t_liked"),
            playCountsByTrackId = mapOf("t_2plays" to 2, "t_3plays" to 3, "t_5plays" to 5),
            notInterestedTrackIds = setOf("t_not_int"),
            blockedArtistsLower = setOf("blocked band")
        )

        assertTrue(DiscoverFilterEngine.shouldExcludeTrack(track("t_liked"), user))
        assertFalse(DiscoverFilterEngine.shouldExcludeTrack(track("t_2plays"), user))
        assertTrue(DiscoverFilterEngine.shouldExcludeTrack(track("t_3plays"), user))
        assertTrue(DiscoverFilterEngine.shouldExcludeTrack(track("t_5plays"), user))
        assertTrue(DiscoverFilterEngine.shouldExcludeTrack(track("t_not_int"), user))
        assertTrue(DiscoverFilterEngine.shouldExcludeTrack(track("t_blk", artist = "The Blocked Band"), user))
        assertFalse(DiscoverFilterEngine.shouldExcludeTrack(track("t_fresh"), user))
    }

    @Test
    fun `deduplicates across sections and hides empty sections`() {
        val sharedById = track("t_shared", title = "Shared Song", artist = "Common Artist")
        val sameTitleDifferentId = track("t_dup_id", title = "Shared Song (Radio Edit)", artist = "Common Artist feat. X")
        val uniqueB = track("t_b")

        val raw = listOf(
            DiscoverSectionData(DiscoverSectionId.TRENDING_NOW, tracks = listOf(sharedById)),
            DiscoverSectionData(DiscoverSectionId.LOVED_BY_OTHERS, tracks = listOf(sharedById, sameTitleDifferentId)),
            DiscoverSectionData(DiscoverSectionId.MOST_PLAYED, tracks = listOf(sameTitleDifferentId, uniqueB))
        )

        val filtered = DiscoverFilterEngine.buildFilteredSections(raw, DiscoverUserContext())

        assertEquals(listOf(DiscoverSectionId.TRENDING_NOW, DiscoverSectionId.MOST_PLAYED), filtered.map { it.id })
        assertEquals(listOf("t_shared"), filtered[0].tracks.map { it.id })
        assertEquals(listOf("t_b"), filtered[1].tracks.map { it.id })
    }

    @Test
    fun `new user with no history sees all populated global sections`() {
        val raw = listOf(
            DiscoverSectionData(DiscoverSectionId.TRENDING_NOW, tracks = listOf(track("t1"))),
            DiscoverSectionData(DiscoverSectionId.MOST_PLAYED, tracks = listOf(track("t2"))),
            DiscoverSectionData(DiscoverSectionId.NEW_RELEASES, tracks = listOf(track("t3"))),
            DiscoverSectionData(DiscoverSectionId.THROUGH_THE_DECADES, tracks = listOf(track("t4")))
        )

        val filtered = DiscoverFilterEngine.buildFilteredSections(raw, DiscoverUserContext(hasListeningHistory = false))
        assertEquals(4, filtered.size)
    }

    @Test
    fun `outside your usual picks unexplored genres and rotates daily`() {
        val pool = listOf("Pop", "Rock", "Jazz", "Afrobeats", "Bossa Nova", "Synthwave", "Blues", "Classical")
        val day1 = DiscoverFilterEngine.pickUnexploredGenres(pool, setOf("pop", "rock"), "2026-12-28", count = 3)
        val day2 = DiscoverFilterEngine.pickUnexploredGenres(pool, setOf("pop", "rock"), "2026-12-29", count = 3)

        assertTrue(day1.none { it.equals("Pop", true) || it.equals("Rock", true) })
        assertTrue(day2.none { it.equals("Pop", true) || it.equals("Rock", true) })
        assertEquals(3, day1.size)
        assertNotEquals(day1, day2)
    }

    @Test
    fun `new releases 30 day window and decade matching work accurately`() {
        val nowMs = DiscoverFilterEngine.parseReleaseDateMs("2026-12-28")!!
        val tenDaysAgo = DiscoverFilterEngine.parseReleaseDateMs("2026-12-18T00:00:00Z")!!
        val fortyDaysAgo = DiscoverFilterEngine.parseReleaseDateMs("2026-11-10")!!

        assertTrue(DiscoverFilterEngine.isWithinLastDays(tenDaysAgo, nowMs, days = 30))
        assertFalse(DiscoverFilterEngine.isWithinLastDays(fortyDaysAgo, nowMs, days = 30))

        assertTrue(DiscoverFilterEngine.matchesDecade("1985", DecadeFilter.DECADES_80S))
        assertFalse(DiscoverFilterEngine.matchesDecade("1990", DecadeFilter.DECADES_80S))
        assertTrue(DiscoverFilterEngine.matchesDecade("1999", DecadeFilter.DECADES_90S))
        assertTrue(DiscoverFilterEngine.matchesDecade("2004", DecadeFilter.DECADES_2000S))
        assertTrue(DiscoverFilterEngine.matchesDecade("2015", DecadeFilter.DECADES_2010S))
        assertTrue(DiscoverFilterEngine.matchesDecade("2025", DecadeFilter.DECADES_2020S))
    }

    @Test
    fun `casual discover play has low weight while full listen and like count strongly`() {
        val casualDiscover = TasteRecommendationEngine.computePlayWeight(PlayOrigin.DISCOVER, playedFull = false, isFavorite = false)
        val fullDiscover = TasteRecommendationEngine.computePlayWeight(PlayOrigin.DISCOVER, playedFull = true, isFavorite = false)
        val likedFullDiscover = TasteRecommendationEngine.computePlayWeight(PlayOrigin.DISCOVER, playedFull = true, isFavorite = true)
        val casualHome = TasteRecommendationEngine.computePlayWeight(PlayOrigin.HOME, playedFull = false, isFavorite = false)

        assertTrue(casualDiscover < casualHome)
        assertTrue(fullDiscover > casualDiscover * 3.0)
        assertTrue(likedFullDiscover > fullDiscover)
    }
}
