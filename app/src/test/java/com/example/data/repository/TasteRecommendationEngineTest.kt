package com.example.data.repository

import com.example.data.local.LikedTrackEntity
import com.example.data.local.PlayEngagementEvent
import com.example.data.local.PlayHistoryEntity
import com.example.data.local.PlayOrigin
import com.example.data.local.PlaylistTrackEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.SmartDownloadLearningState
import com.example.model.Track
import com.example.model.TrackSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TasteRecommendationEngineTest {

    @Test
    fun `daily playlist suggestions activate after one day`() {
        val now = 1_700_100_000_000L
        val twelveHoursAgo = now - 12L * 60L * 60L * 1000L
        val twentyFiveHoursAgo = now - 25L * 60L * 60L * 1000L

        val recentHistory = listOf(
            historyItem("t1", "Song One", "Tahsan", "Pop", playedAt = twelveHoursAgo)
        )

        assertFalse(
            TasteRecommendationEngine.hasOneDayElapsedSinceFirstPlay(
                firstPlayMs = twelveHoursAgo,
                history = recentHistory,
                liked = emptyList(),
                nowMs = now
            )
        )

        assertTrue(
            TasteRecommendationEngine.hasOneDayElapsedSinceFirstPlay(
                firstPlayMs = twentyFiveHoursAgo,
                history = recentHistory,
                liked = emptyList(),
                nowMs = now
            )
        )
    }

    @Test
    fun `language and mood classification builds separate daily playlists`() {
        val history = listOf(
            historyItem("b1", "Brishti", "Tahsan Bangla", "Acoustic", playedAt = 1000L),
            historyItem("h1", "Tum Hi Ho", "Arijit Singh", "Romantic", playedAt = 2000L),
            historyItem("e1", "Calm Acoustic Night", "Indie Artist", "Calm Lofi", playedAt = 3000L),
            historyItem("d1", "Midnight Dance Party", "DJ Nova", "Dance EDM", playedAt = 4000L)
        )
        val liked = listOf(
            likedItem("c1", "Happy Sunshine", "Pop Singer", "Cheer Up Pop")
        )
        val taste = TasteRecommendationEngine.buildTasteProfile(history, liked, DayTimeSlot.EVENING)
        val specs = TasteRecommendationEngine.buildDailyPlaylistSpecs(history, liked, taste, daySeed = 42)
        val titles = specs.map { it.title }

        assertTrue(titles.contains("Daily Loved & Similar"))
        assertTrue(titles.contains("English Favorites"))
        assertTrue(titles.contains("Hindi Favorites"))
        assertTrue(titles.contains("Bangla Favorites"))
        assertTrue(titles.contains("Calm Mix"))
        assertTrue(titles.contains("Dance Mix"))
        assertTrue(titles.contains("Cheer Up Mix"))

        // Romanized title without lyrics/metadata must NOT be guessed from artist alone
        assertEquals(
            "Unknown",
            TasteRecommendationEngine.detectLanguage(
                Track("x", "Bhalobasha", "Tahsan", source = TrackSource.MUSIC_CATALOG)
            )
        )
        // Native Bengali script in title classifies as Bangla
        assertEquals(
            "Bangla",
            TasteRecommendationEngine.detectLanguage(
                Track("x2", "ভালোবাসা", "Tahsan", source = TrackSource.MUSIC_CATALOG)
            )
        )
        assertEquals(
            "Dance",
            TasteRecommendationEngine.classifyMood(
                Track("y", "Club Dance Remix", "DJ", genre = "EDM", source = TrackSource.MUSIC_CATALOG)
            )
        )
    }

    @Test
    fun `rankLovedTracks prioritizes liked and frequently played catalog tracks`() {
        val now = 1_700_100_000_000L
        val history = listOf(
            historyItem("most_played", "Top Hit", "Artist A", "Pop", playedAt = now - 1000L),
            historyItem("most_played", "Top Hit", "Artist A", "Pop", playedAt = now - 2000L),
            historyItem("blocked_id", "Blocked Song", "Blocked Artist", "Pop", playedAt = now - 500L),
            historyItem("local_1", "Local File", "Device", "AUDIO", playedAt = now - 500L, source = TrackSource.LOCAL_FILE.name)
        )
        val liked = listOf(
            likedItem("liked_one", "Loved Song", "Artist B", "Acoustic")
        )

        val ranked = TasteRecommendationEngine.rankLovedTracks(
            history = history,
            liked = liked,
            blockedArtists = setOf("blocked artist"),
            limit = 2,
            nowMs = now
        )

        assertEquals(listOf("most_played", "liked_one"), ranked.map { it.id })
    }

    @Test
    fun `artist onboarding only shows on fresh install and never on app update`() {
        val installTime = 1_700_000_000_000L

        assertTrue(
            TasteRecommendationEngine.shouldShowArtistOnboarding(
                onboardingCompleted = false,
                hasSavedPrefs = false,
                hasExistingUserData = false,
                firstInstallTimeMs = installTime,
                lastUpdateTimeMs = installTime
            )
        )
        // App update (lastUpdateTime > firstInstallTime)
        assertFalse(
            TasteRecommendationEngine.shouldShowArtistOnboarding(
                onboardingCompleted = false,
                hasSavedPrefs = false,
                hasExistingUserData = false,
                firstInstallTimeMs = installTime,
                lastUpdateTimeMs = installTime + 60_000L
            )
        )
        // Existing user with saved preferences
        assertFalse(
            TasteRecommendationEngine.shouldShowArtistOnboarding(
                onboardingCompleted = false,
                hasSavedPrefs = true,
                hasExistingUserData = false,
                firstInstallTimeMs = installTime,
                lastUpdateTimeMs = installTime
            )
        )
        // Existing user with Room data (playlists / likes / history)
        assertFalse(
            TasteRecommendationEngine.shouldShowArtistOnboarding(
                onboardingCompleted = false,
                hasSavedPrefs = false,
                hasExistingUserData = true,
                firstInstallTimeMs = installTime,
                lastUpdateTimeMs = installTime
            )
        )
        // Already completed onboarding
        assertFalse(
            TasteRecommendationEngine.shouldShowArtistOnboarding(
                onboardingCompleted = true,
                hasSavedPrefs = false,
                hasExistingUserData = false,
                firstInstallTimeMs = installTime,
                lastUpdateTimeMs = installTime
            )
        )
    }

    @Test
    fun `favorite artists seed initial taste profile before any playback`() {
        val taste = TasteRecommendationEngine.buildTasteProfile(
            history = emptyList(),
            liked = emptyList(),
            timeSlot = DayTimeSlot.EVENING,
            favoriteArtists = listOf("Tahsan", "Arijit Singh")
        )
        assertTrue(taste.hasTasteData)
        assertEquals(listOf("Tahsan", "Arijit Singh"), taste.topArtists)
    }

    @Test
    fun `artist playlist specs include selected artists mix and trending playlist`() {
        val specs = TasteRecommendationEngine.buildArtistPlaylistSpecs(
            favoriteArtists = listOf("Tahsan", "The Weeknd"),
            topArtists = listOf("Arijit Singh"),
            daySeed = 10
        )
        val titles = specs.map { it.title }
        assertTrue(titles.contains("Your Artists Mix"))
        assertTrue(titles.contains("Best of Tahsan"))
        assertTrue(titles.contains("Best of The Weeknd"))
        assertTrue(titles.contains("Trending & Popular"))
    }

    @Test
    fun `engagement weights match all five specified rules`() {
        assertEquals(1.0, TasteRecommendationEngine.computePlayWeight(PlayOrigin.SEARCH, playedFull = true, isFavorite = false), 0.0001)
        assertEquals(0.9, TasteRecommendationEngine.computePlayWeight(PlayOrigin.HOME, playedFull = true, isFavorite = false), 0.0001)
        assertEquals(0.9, TasteRecommendationEngine.computePlayWeight(PlayOrigin.QUEUE, playedFull = true, isFavorite = true), 0.0001)
        assertEquals(0.4, TasteRecommendationEngine.computePlayWeight(PlayOrigin.HOME, playedFull = false, isFavorite = false), 0.0001)
        assertEquals(0.3, TasteRecommendationEngine.computePlayWeight(PlayOrigin.QUEUE, playedFull = false, isFavorite = false), 0.0001)
    }

    @Test
    fun `smart downloads v2 applies scoring, hard exclusions, cooldown, artist cap, and reasons`() {
        val now = 1_700_200_000_000L
        val oneDayMs = 24L * 60L * 60L * 1000L
        val todayKey = TasteRecommendationEngine.todayDayKey(now)

        val history = buildList {
            // 25 plays so we are out of cold start
            repeat(6) { add(historyItem("liked_song", "Favorite Song", "Artist A", "Pop", playedAt = now - it * 1000L)) }
            repeat(5) { add(historyItem("skip_heavy", "Always Skipped", "Artist B", "Pop", playedAt = now - it * 1000L)) }
            repeat(5) { add(historyItem("manual_dl", "Already Manual", "Artist C", "Pop", playedAt = now - it * 1000L)) }
            repeat(5) { add(historyItem("cooldown_song", "Recently Removed", "Artist D", "Pop", playedAt = now - 2 * oneDayMs)) }
            repeat(5) { add(historyItem("podcast_long", "Long Podcast", "Host", "Podcast", playedAt = now - 1000L, durationMs = 20 * 60_000L)) }
        }
        val liked = listOf(
            likedItem("liked_song", "Favorite Song", "Artist A", "Pop")
        )
        val playlistTracks = listOf(
            PlaylistTrackEntity(1L, "pl_song", "Playlist Gem", "Artist E", "Album", "", "", 190_000L, TrackSource.MUSIC_CATALOG.name, "Pop", "M4A", 256)
        )
        val events = buildList {
            repeat(6) { add(PlayEngagementEvent("liked_song", todayKey, now, PlayOrigin.SEARCH, playedFull = true, isFavorite = true, weight = 1.0)) }
            // skip_heavy: 4/5 early skips = 80% skip rate -> hard excluded
            repeat(4) { add(PlayEngagementEvent("skip_heavy", todayKey, now, PlayOrigin.QUEUE, playedFull = false, isFavorite = false, weight = 0.3, earlySkip = true)) }
            add(PlayEngagementEvent("skip_heavy", todayKey, now, PlayOrigin.QUEUE, playedFull = true, isFavorite = false, weight = 0.7))
        }
        val learning = SmartDownloadLearningState(
            cooldownRemovedAtMs = mapOf("cooldown_song" to (now - oneDayMs))
        )

        val plan = TasteRecommendationEngine.selectSmartDownloadTracks(
            history = history,
            liked = liked,
            userPlaylistTracks = playlistTracks,
            events = events,
            learningState = learning,
            existingSmartIds = emptySet(),
            manualDownloadIds = setOf("manual_dl"),
            alreadyDownloadedIds = setOf("manual_dl"),
            pinnedIds = setOf("pinned_song"),
            blockedTrackIds = setOf("blocked_song"),
            discoveryCandidates = listOf(
                Track("pinned_song", "Pinned Anthem", "Artist F", source = TrackSource.MUSIC_CATALOG),
                Track("blocked_song", "Blocked Song", "Artist G", source = TrackSource.MUSIC_CATALOG)
            ),
            limit = 3,
            nowMs = now
        )

        val ids = plan.targetTracks.map { it.id }
        assertTrue("Pinned song should be kept", "pinned_song" in ids)
        assertTrue("Liked song should be kept", "liked_song" in ids)
        assertTrue("Playlist song should be kept", "pl_song" in ids)
        assertFalse("High skip-rate song must be excluded", "skip_heavy" in ids)
        assertFalse("Manual download must not duplicate", "manual_dl" in ids)
        assertFalse("14-day cooldown song must be excluded", "cooldown_song" in ids)
        assertFalse("Long >15m track must be excluded", "podcast_long" in ids)
        assertFalse("Blocked song must be excluded", "blocked_song" in ids)
        assertEquals("Pinned by you", plan.reasons["pinned_song"])
        assertEquals("Because you liked it", plan.reasons["liked_song"])
        assertEquals("In your playlist", plan.reasons["pl_song"])
    }

    @Test
    fun `smart downloads limits artist repetition and skips near-duplicate remixes`() {
        val artistTracks = (1..6).map { i ->
            Track("a_$i", "Unique Track $i", "Same Artist", source = TrackSource.MUSIC_CATALOG)
        }
        val nearDup = Track("dup_remix", "Unique Track 1 (Remix)", "Same Artist", source = TrackSource.MUSIC_CATALOG)

        val plan = TasteRecommendationEngine.selectSmartDownloadTracks(
            history = emptyList(),
            liked = artistTracks.map {
                LikedTrackEntity(it.id, it.title, it.artist, "", "", "", 180_000L, TrackSource.MUSIC_CATALOG.name, "Pop", "M4A", 256)
            },
            discoveryCandidates = listOf(nearDup),
            limit = 6
        )

        assertTrue("Max 4 songs per artist enforced", plan.targetTracks.size <= 4)
        assertFalse("Near-duplicate remix skipped", plan.targetTracks.any { it.id == "dup_remix" })
    }

    @Test
    fun `user name validation requires more than 3 and less than 16 characters`() {
        assertFalse(PreferencesRepository.isValidUserName(""))
        assertFalse(PreferencesRepository.isValidUserName("abc"))
        assertFalse(PreferencesRepository.isValidUserName("   ab   "))
        assertTrue(PreferencesRepository.isValidUserName("Sawon"))
        assertTrue(PreferencesRepository.isValidUserName("Alex"))
        assertTrue(PreferencesRepository.isValidUserName("123456789012345"))
        assertFalse(PreferencesRepository.isValidUserName("1234567890123456"))
    }

    private fun historyItem(
        id: String,
        title: String,
        artist: String,
        genre: String,
        playedAt: Long,
        source: String = TrackSource.MUSIC_CATALOG.name,
        durationMs: Long = 180_000L
    ) = PlayHistoryEntity(
        trackId = id,
        title = title,
        artist = artist,
        album = "Album",
        artworkUrl = "",
        audioUrl = "",
        durationMs = durationMs,
        source = source,
        genre = genre,
        codecBadge = "M4A",
        bitrateKbps = 256,
        playedMs = durationMs,
        playedAt = playedAt,
        hourOfDay = 12
    )

    private fun likedItem(
        id: String,
        title: String,
        artist: String,
        genre: String
    ) = LikedTrackEntity(
        id = id,
        title = title,
        artist = artist,
        album = "Album",
        artworkUrl = "",
        audioUrl = "",
        durationMs = 180_000L,
        source = TrackSource.MUSIC_CATALOG.name,
        genre = genre,
        codecBadge = "M4A",
        bitrateKbps = 256
    )
}
