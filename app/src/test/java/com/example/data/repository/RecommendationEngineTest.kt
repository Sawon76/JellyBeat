package com.example.data.repository

import com.example.data.local.LikedTrackEntity
import com.example.data.local.PlayEngagementEvent
import com.example.data.local.PlayHistoryEntity
import com.example.data.local.PlayOrigin
import com.example.data.local.TrackMetadataEntity
import com.example.model.LanguageSource
import com.example.model.Track
import com.example.model.TrackLanguage
import com.example.model.TrackSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommendationEngineTest {

    private val engine = RecommendationEngine(RecommendationConfig.DEFAULT)
    private val nowMs = 1_700_500_000_000L

    @Test
    fun `hard filters exclude blocked artists, blocked tracks, unavailable, and wrong or unknown languages`() {
        val candidates = listOf(
            cand(track("en_ok", "Blinding Lights", "The Weeknd", TrackLanguage.ENGLISH, 0.95f)),
            cand(track("hi_wrong", "Tum Hi Ho", "Arijit Singh", TrackLanguage.HINDI, 0.95f)),
            cand(track("bn_wrong", "Bojhena", "Arijit Singh", TrackLanguage.BANGLA, 0.95f)),
            cand(track("unk_wrong", "Oviman", "Tanveer Evan", TrackLanguage.UNKNOWN, 0f)),
            cand(track("blocked_art", "Blocked Song", "Bad Artist", TrackLanguage.ENGLISH, 0.95f)),
            cand(track("blocked_trk", "Disliked Song", "Good Artist", TrackLanguage.ENGLISH, 0.95f)),
            RecommendationCandidate(
                track = track("unavail", "Dead Link", "Good Artist", TrackLanguage.ENGLISH, 0.95f),
                isAvailable = false
            )
        )

        val ctx = RecommendationContext(
            blockedArtists = setOf("bad artist"),
            blockedTrackIds = setOf("blocked_trk"),
            nowMs = nowMs
        )
        val result = engine.generate(
            request = RecommendationRequest(
                playlistId = "lang_en",
                targetSize = 25,
                minSize = 1,
                requiredLanguage = TrackLanguage.ENGLISH
            ),
            candidates = candidates,
            context = ctx
        )

        assertEquals(listOf("en_ok"), result.tracks.map { it.track.id })
    }

    @Test
    fun `early skips demote and exclude high-skip tracks while likes and completion boost score`() {
        val loved = track("loved", "Loved Track", "Artist A", TrackLanguage.ENGLISH, 0.95f)
        val completed = track("comp", "Completed Track", "Artist B", TrackLanguage.ENGLISH, 0.95f)
        val skippedOnce = track("skip1", "Skipped Once", "Artist C", TrackLanguage.ENGLISH, 0.95f)
        val skipHeavy = track("skip_heavy", "Always Skipped", "Artist D", TrackLanguage.ENGLISH, 0.95f)

        val events = listOf(
            // completed: 3 full plays
            PlayEngagementEvent("comp", "2026-12-25", nowMs - 10_000L, PlayOrigin.HOME, playedFull = true, isFavorite = false, weight = 0.9, secondsPlayed = 200),
            PlayEngagementEvent("comp", "2026-12-25", nowMs - 20_000L, PlayOrigin.HOME, playedFull = true, isFavorite = false, weight = 0.9, secondsPlayed = 200),
            PlayEngagementEvent("comp", "2026-12-25", nowMs - 30_000L, PlayOrigin.HOME, playedFull = true, isFavorite = false, weight = 0.9, secondsPlayed = 200),
            // skippedOnce: 2 early skips, 1 full
            PlayEngagementEvent("skip1", "2026-12-25", nowMs - 10_000L, PlayOrigin.QUEUE, playedFull = false, isFavorite = false, weight = 0.3, earlySkip = true, secondsPlayed = 8),
            PlayEngagementEvent("skip1", "2026-12-25", nowMs - 20_000L, PlayOrigin.QUEUE, playedFull = false, isFavorite = false, weight = 0.3, earlySkip = true, secondsPlayed = 5),
            PlayEngagementEvent("skip1", "2026-12-25", nowMs - 30_000L, PlayOrigin.QUEUE, playedFull = true, isFavorite = false, weight = 0.7, earlySkip = false, secondsPlayed = 180),
            // skipHeavy: 4/5 early skips (80% > 60%) -> hard excluded
            PlayEngagementEvent("skip_heavy", "2026-12-25", nowMs - 10_000L, PlayOrigin.QUEUE, playedFull = false, isFavorite = false, weight = 0.3, earlySkip = true, secondsPlayed = 5),
            PlayEngagementEvent("skip_heavy", "2026-12-25", nowMs - 20_000L, PlayOrigin.QUEUE, playedFull = false, isFavorite = false, weight = 0.3, earlySkip = true, secondsPlayed = 5),
            PlayEngagementEvent("skip_heavy", "2026-12-25", nowMs - 30_000L, PlayOrigin.QUEUE, playedFull = false, isFavorite = false, weight = 0.3, earlySkip = true, secondsPlayed = 5),
            PlayEngagementEvent("skip_heavy", "2026-12-25", nowMs - 40_000L, PlayOrigin.QUEUE, playedFull = false, isFavorite = false, weight = 0.3, earlySkip = true, secondsPlayed = 5),
            PlayEngagementEvent("skip_heavy", "2026-12-25", nowMs - 50_000L, PlayOrigin.QUEUE, playedFull = true, isFavorite = false, weight = 0.7, earlySkip = false, secondsPlayed = 180)
        )

        val ctx = RecommendationContext(
            liked = listOf(likedEntity(loved)),
            events = events,
            nowMs = nowMs
        )

        val result = engine.generate(
            request = RecommendationRequest("test_scoring", targetSize = 10, minSize = 1, familiarRatio = 1.0),
            candidates = listOf(cand(skipHeavy), cand(skippedOnce), cand(completed), cand(loved)),
            context = ctx
        )

        val ids = result.tracks.map { it.track.id }
        assertFalse("High skip-rate track should be excluded", "skip_heavy" in ids)
        assertTrue("Completed track should outrank early-skipped track", ids.indexOf("comp") < ids.indexOf("skip1"))
        assertTrue("Loved track should outrank early-skipped track", ids.indexOf("loved") < ids.indexOf("skip1"))
    }

    @Test
    fun `deduplicates same song from different albums and remasters`() {
        val candidates = listOf(
            cand(track("v1", "Starboy", "The Weeknd", TrackLanguage.ENGLISH, 0.95f, album = "Starboy")),
            cand(track("v2", "Starboy (Remastered)", "The Weeknd", TrackLanguage.ENGLISH, 0.95f, album = "The Highlights")),
            cand(track("v3", "Starboy - Radio Edit", "The Weeknd", TrackLanguage.ENGLISH, 0.95f, album = "Single")),
            cand(track("other", "Save Your Tears", "The Weeknd", TrackLanguage.ENGLISH, 0.95f, album = "After Hours"))
        )

        val result = engine.generate(
            request = RecommendationRequest("dedupe", targetSize = 10, minSize = 1, allowArtistStreaks = true),
            candidates = candidates,
            context = RecommendationContext(nowMs = nowMs)
        )

        assertEquals(2, result.tracks.size)
        assertEquals(1, result.tracks.count { it.track.title.startsWith("Starboy") })
    }

    @Test
    fun `enforces max 2 consecutive songs per artist except on artist playlists`() {
        val candidates = (1..6).map { i ->
            cand(track("a_$i", "Song A $i", "Artist A", TrackLanguage.ENGLISH, 0.95f), popularity = 1.0)
        } + (1..6).map { i ->
            cand(track("b_$i", "Song B $i", "Artist B", TrackLanguage.ENGLISH, 0.95f), popularity = 0.5)
        } + (1..6).map { i ->
            cand(track("c_$i", "Song C $i", "Artist C", TrackLanguage.ENGLISH, 0.95f), popularity = 0.4)
        }

        val regular = engine.generate(
            request = RecommendationRequest("regular_mix", targetSize = 15, minSize = 10, allowArtistStreaks = false),
            candidates = candidates,
            context = RecommendationContext(nowMs = nowMs)
        )

        var streak = 1
        for (i in 1 until regular.tracks.size) {
            if (regular.tracks[i].track.artist == regular.tracks[i - 1].track.artist) {
                streak++
                assertTrue("Artist streak exceeded 2 at index $i", streak <= 2)
            } else {
                streak = 1
            }
        }

        // Artist playlist allows streaks > 2
        val artistOnly = engine.generate(
            request = RecommendationRequest(
                playlistId = "artist_a",
                targetSize = 6,
                minSize = 1,
                restrictToArtists = setOf("Artist A"),
                allowArtistStreaks = true
            ),
            candidates = candidates,
            context = RecommendationContext(nowMs = nowMs)
        )
        assertEquals(6, artistOnly.tracks.size)
        assertTrue(artistOnly.tracks.all { it.track.artist == "Artist A" })
    }

    @Test
    fun `mixes familiar and new tracks near 70-30 ratio and limits cross-playlist overlap`() {
        val familiarTracks = (1..20).map { i ->
            track("fam_$i", "Familiar $i", "Artist ${i % 8}", TrackLanguage.ENGLISH, 0.95f)
        }
        val newTracks = (1..20).map { i ->
            track("new_$i", "New Song $i", "NewArtist ${i % 8}", TrackLanguage.ENGLISH, 0.95f)
        }

        val ctx = RecommendationContext(
            liked = familiarTracks.map { likedEntity(it) },
            nowMs = nowMs
        )
        val allCandidates = (familiarTracks + newTracks).map { cand(it, popularity = 0.6) }
        val tracker = PlaylistOverlapTracker()

        val pl1 = engine.generate(
            request = RecommendationRequest("mix_1", targetSize = 20, minSize = 10, familiarRatio = 0.70),
            candidates = allCandidates,
            context = ctx,
            overlapTracker = tracker
        )
        val famCount = pl1.tracks.count { it.isFamiliar }
        val newCount = pl1.tracks.count { !it.isFamiliar }
        assertEquals(14, famCount)
        assertEquals(6, newCount)

        val pl2 = engine.generate(
            request = RecommendationRequest("mix_2", targetSize = 20, minSize = 10, maxOverlapRatio = 0.25),
            candidates = allCandidates,
            context = ctx,
            overlapTracker = tracker
        )
        val pl1Ids = pl1.tracks.map { it.track.id }.toSet()
        val overlap = pl2.tracks.count { it.track.id in pl1Ids }
        assertTrue("Overlap $overlap should be <= 5 (25% of 20)", overlap <= 5)
    }

    @Test
    fun `cold start new user prioritizes selected artists, preferred languages, and popular songs`() {
        val candidates = listOf(
            cand(track("sel_bn", "Tahsan Hit", "Tahsan", TrackLanguage.BANGLA, 0.95f), popularity = 0.8),
            cand(track("pref_en", "Pop Hit", "Dua Lipa", TrackLanguage.ENGLISH, 0.95f), popularity = 0.9),
            cand(track("other_hi", "Unselected", "Random Artist", TrackLanguage.HINDI, 0.95f), popularity = 0.2)
        )

        val newUserCtx = RecommendationContext(
            favoriteArtists = listOf("Tahsan"),
            preferredLanguages = listOf(TrackLanguage.BANGLA, TrackLanguage.ENGLISH),
            nowMs = nowMs
        )
        assertTrue(newUserCtx.isColdStart)

        val result = engine.generate(
            request = RecommendationRequest("cold_start", targetSize = 10, minSize = 1),
            candidates = candidates,
            context = newUserCtx
        )
        assertEquals("sel_bn", result.tracks.first().track.id)
        assertEquals("pref_en", result.tracks[1].track.id)
    }

    @Test
    fun `very small library below minSize sets meetsMinSize false so playlist is hidden`() {
        val tinyPool = (1..5).map { i ->
            cand(track("t_$i", "Song $i", "Artist $i", TrackLanguage.BANGLA, 0.95f))
        }
        val result = engine.generate(
            request = RecommendationRequest("tiny", targetSize = 25, minSize = 10, requiredLanguage = TrackLanguage.BANGLA),
            candidates = tinyPool,
            context = RecommendationContext(nowMs = nowMs)
        )
        assertEquals(5, result.tracks.size)
        assertFalse("Playlists with < 10 valid songs must set meetsMinSize = false", result.meetsMinSize)
    }

    @Test
    fun `artist variant matching handles punctuation, diacritics, and featured artists`() {
        val rahman1 = track("r1", "Kun Faya Kun", "A.R. Rahman, Javed Ali", TrackLanguage.HINDI, 0.95f)
        val rahman2 = track("r2", "Tere Bina", "AR Rahman", TrackLanguage.HINDI, 0.95f)
        val featInTitle = track("r3", "Collab Song (feat. A R Rahman)", "Some Singer", TrackLanguage.HINDI, 0.95f)
        val unrelated = track("r4", "Other Song", "Pritam", TrackLanguage.HINDI, 0.95f)

        val target = setOf("A.R. Rahman")
        assertTrue(RecommendationEngine.matchesAnyArtistVariant(rahman1, target))
        assertTrue(RecommendationEngine.matchesAnyArtistVariant(rahman2, target))
        assertTrue(RecommendationEngine.matchesAnyArtistVariant(featInTitle, target))
        assertFalse(RecommendationEngine.matchesAnyArtistVariant(unrelated, target))
    }

    private fun track(
        id: String,
        title: String,
        artist: String,
        lang: TrackLanguage,
        conf: Float,
        album: String = "Album"
    ) = Track(
        id = id,
        title = title,
        artist = artist,
        album = album,
        durationMs = 200_000L,
        source = TrackSource.MUSIC_CATALOG,
        language = lang,
        languageConfidence = conf,
        languageSource = if (lang == TrackLanguage.UNKNOWN) LanguageSource.NONE else LanguageSource.LYRICS
    )

    private fun cand(t: Track, popularity: Double = 0.0, similarity: Double = 0.0) =
        RecommendationCandidate(track = t, similarityScore = similarity, popularityScore = popularity)

    private fun likedEntity(t: Track) = LikedTrackEntity(
        id = t.id,
        title = t.title,
        artist = t.artist,
        album = t.album,
        artworkUrl = "",
        audioUrl = "",
        durationMs = t.durationMs,
        source = t.source.name,
        genre = t.genre,
        codecBadge = "M4A",
        bitrateKbps = 256,
        likedAt = nowMs - 10_000L
    )
}
