package com.example.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CachedAutoPlaylist
import com.example.data.local.GeneratedPlaylistCacheStore
import com.example.data.local.LikedTrackEntity
import com.example.data.local.PlayEngagementEvent
import com.example.data.local.PlayHistoryEntity
import com.example.data.local.PlayOrigin
import com.example.data.local.PlaylistRefreshCadence
import com.example.data.local.TrackMetadataEntity
import com.example.model.LanguageSource
import com.example.model.Track
import com.example.model.TrackLanguage
import com.example.model.TrackSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AutoPlaylistCatalogGeneratorTest {

    private val generator = AutoPlaylistCatalogGenerator(RecommendationConfig.DEFAULT)
    private val nowMs = 1_798_260_000_000L // 2026-12-26
    private val oneDayMs = 24L * 60L * 60L * 1000L

    @Test
    fun `generates full multilingual catalog with strict language separation, stability, and prints sample`() {
        val (ctx, pool) = buildRealisticMultilingualLibrary()
        val generated = generator.generateAll(ctx, pool)
        val byId = generated.associateBy { it.playlist.id }

        // 1. Core kept & improved playlists exist and meet min size >= 10
        assertNotNull("Your Artist Mix should be generated", byId["artists_radio"])
        assertNotNull("Daily Loved & Similar should be generated", byId["daily_loved_mix"])
        assertNotNull("Trending & Popular should be generated", byId["trending_popular_mix"])
        assertNotNull("English Favorites should be generated", byId["lang_en"])
        assertNotNull("Hindi Favorites should be generated", byId["lang_hi"])
        assertNotNull("Bangla Favorites should be generated", byId["lang_bn"])

        // 2. Added playlists exist
        assertNotNull("Daily Mix 1 should be generated", byId["daily_mix_1"])
        assertNotNull("Discover Weekly should be generated", byId["discover_weekly"])
        assertNotNull("On Repeat should be generated", byId["on_repeat"])
        assertNotNull("Rediscover should be generated", byId["rediscover"])
        assertNotNull("Recently Added should be generated", byId["recently_added"])
        assertNotNull("New Releases should be generated", byId["new_releases"])
        assertNotNull("Calm Mix should be generated", byId["mood_calm"])
        assertNotNull("Dance Mix should be generated", byId["mood_dance"])
        assertNotNull("Romantic Mix should be generated", byId["mood_romantic"])
        assertNotNull("Morning Mix should be generated", byId["time_morning"])
        assertNotNull("Late Night Mix should be generated", byId["time_late_night"])
        assertNotNull("2020s Mix should be generated", byId["decade_2020s"])

        // 3. Acceptance: ZERO cross-language contamination in every language playlist
        val enTracks = byId["lang_en"]!!.playlist.tracks
        assertTrue("English Favorites must have >= 10 tracks", enTracks.size >= 10)
        assertTrue("English Favorites must contain ZERO Hindi/Bangla/Unknown tracks",
            enTracks.all { it.language == TrackLanguage.ENGLISH && it.languageConfidence >= 0.70f })

        val hiTracks = byId["lang_hi"]!!.playlist.tracks
        assertTrue("Hindi Favorites must have >= 10 tracks", hiTracks.size >= 10)
        assertTrue("Hindi Favorites must contain ZERO English/Bangla/Unknown tracks",
            hiTracks.all { it.language == TrackLanguage.HINDI && it.languageConfidence >= 0.70f })

        val bnTracks = byId["lang_bn"]!!.playlist.tracks
        assertTrue("Bangla Favorites must have >= 10 tracks", bnTracks.size >= 10)
        assertTrue("Bangla Favorites must contain ZERO English/Hindi/Unknown tracks",
            bnTracks.all { it.language == TrackLanguage.BANGLA && it.languageConfidence >= 0.70f })

        // 4. Your Artist Mix contains ONLY selected artists (Tahsan, Arijit Singh, The Weeknd)
        val artistMix = byId["artists_radio"]!!.playlist.tracks
        val selected = setOf("Tahsan", "Arijit Singh", "The Weeknd")
        assertTrue(
            "Your Artist Mix must only contain selected artists",
            artistMix.all { RecommendationEngine.matchesAnyArtistVariant(it, selected) }
        )

        // 5. Discover Weekly contains ONLY unplayed tracks
        val playedIds = (ctx.history.map { it.trackId } + ctx.liked.map { it.id }).toSet()
        val discoverTracks = byId["discover_weekly"]!!.playlist.tracks
        assertTrue("Discover Weekly must contain only unplayed tracks", discoverTracks.none { it.id in playedIds })
        assertEquals(PlaylistRefreshCadence.WEEKLY, byId["discover_weekly"]!!.cadence)

        // 6. All playlists satisfy size 10..50 and have a non-blank reason
        generated.forEach { g ->
            assertTrue("${g.playlist.id} size ${g.playlist.tracks.size} must be in 10..50",
                g.playlist.tracks.size in 10..50)
            assertTrue("${g.playlist.id} must have a short reason", g.playlist.subtitle.isNotBlank())
        }

        // 7. Stability between refreshes via GeneratedPlaylistCacheStore
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cacheStore = GeneratedPlaylistCacheStore(context)
        cacheStore.clear()
        cacheStore.saveAll(generated.map {
            CachedAutoPlaylist(it.playlist, it.cadence, it.periodKey, it.generatedAtMs)
        })
        val loadedCache = cacheStore.loadAll()
        val regeneratedSameDay = generator.generateAll(ctx, pool, existingCache = loadedCache, forceRefresh = false)
        assertEquals(
            byId["lang_en"]!!.playlist.tracks.map { it.id },
            regeneratedSameDay.first { it.playlist.id == "lang_en" }.playlist.tracks.map { it.id }
        )
        assertEquals(
            byId["discover_weekly"]!!.playlist.tracks.map { it.id },
            regeneratedSameDay.first { it.playlist.id == "discover_weekly" }.playlist.tracks.map { it.id }
        )
        cacheStore.clear()

        // 8. Song Radio from any track
        val seed = enTracks.first()
        val radio = generator.generateSongRadio(seed, pool, ctx)
        assertTrue("Song Radio should return similar tracks", radio.tracks.isNotEmpty())
        assertFalse("Song Radio should not repeat the seed track", radio.tracks.any { it.track.id == seed.id })
        assertTrue(radio.playlistReason.contains(seed.title))

        // Print structured sample for manual inspection
        val sampleBuilder = StringBuilder()
        sampleBuilder.appendLine("=== GENERATED PLAYLIST SAMPLES (${generated.size} playlists) ===")
        generated.forEach { g ->
            sampleBuilder.appendLine(
                "\n[${g.playlist.title}] (id=${g.playlist.id}, count=${g.playlist.tracks.size}, cadence=${g.cadence}) — ${g.playlist.subtitle}"
            )
            g.playlist.tracks.take(4).forEachIndexed { idx, t ->
                sampleBuilder.appendLine(
                    "  ${idx + 1}. ${t.title} — ${t.artist} | lang=${t.language.displayName} (conf=${"%.2f".format(t.languageConfidence)}, src=${t.languageSource.label})"
                )
            }
        }
        println(sampleBuilder.toString())
    }

    @Test
    fun `brand new user and very small library behave cleanly without cross-language leakage`() {
        // Brand new user: 0 history, 0 likes, selected artists + preferred languages + popular pool
        val (_, pool) = buildRealisticMultilingualLibrary()
        val newUserCtx = RecommendationContext(
            favoriteArtists = listOf("Tahsan", "The Weeknd"),
            preferredLanguages = listOf(TrackLanguage.BANGLA, TrackLanguage.ENGLISH),
            trackMetadata = buildRealisticMultilingualLibrary().first.trackMetadata,
            nowMs = nowMs
        )
        assertTrue(newUserCtx.isColdStart)
        val newUserPlaylists = generator.generateAll(newUserCtx, pool)
        assertTrue("New user should get playlists", newUserPlaylists.isNotEmpty())
        newUserPlaylists.firstOrNull { it.playlist.id == "lang_en" }?.let { en ->
            assertTrue(en.playlist.tracks.all { it.language == TrackLanguage.ENGLISH })
        }

        // Very small library: only 6 total tracks -> all playlists requiring >= 10 tracks are hidden
        val tinyPool = pool.take(6)
        val tinyCtx = RecommendationContext(trackMetadata = newUserCtx.trackMetadata, nowMs = nowMs)
        val tinyResult = generator.generateAll(tinyCtx, tinyPool)
        assertTrue("All playlists with < 10 valid songs must be hidden", tinyResult.isEmpty())
    }

    private fun buildRealisticMultilingualLibrary(): Pair<RecommendationContext, List<RecommendationCandidate>> {
        val candidates = mutableListOf<RecommendationCandidate>()
        val meta = mutableMapOf<String, TrackMetadataEntity>()
        val liked = mutableListOf<LikedTrackEntity>()
        val history = mutableListOf<PlayHistoryEntity>()
        val events = mutableListOf<PlayEngagementEvent>()

        fun addSong(
            id: String,
            title: String,
            artist: String,
            lang: TrackLanguage,
            conf: Float,
            src: LanguageSource,
            genre: String,
            year: String,
            moods: List<TrackMood>,
            energy: Float,
            bpm: Float,
            isLiked: Boolean = false,
            recentPlays: Int = 0,
            oldPlays: Int = 0,
            hour: Int = 14,
            pop: Double = 0.6
        ) {
            val t = Track(
                id = id,
                title = title,
                artist = artist,
                album = "Album $id",
                durationMs = 210_000L,
                source = TrackSource.MUSIC_CATALOG,
                genre = genre,
                releaseYear = year,
                language = lang,
                languageConfidence = conf,
                languageSource = src
            )
            candidates += RecommendationCandidate(track = t, popularityScore = pop, similarityScore = 0.7)
            meta[id] = TrackMetadataEntity(
                trackId = id,
                language = lang.code,
                languageConfidence = conf,
                languageSource = src.name,
                resolvedGenre = genre,
                releaseYear = year,
                moodsCsv = TrackMood.toCsv(moods),
                energy = energy,
                tempoBpm = bpm,
                enrichedAt = nowMs
            )
            if (isLiked) {
                liked += LikedTrackEntity(
                    id = id, title = title, artist = artist, album = t.album,
                    artworkUrl = "", audioUrl = "", durationMs = t.durationMs,
                    source = t.source.name, genre = genre, codecBadge = "M4A", bitrateKbps = 256,
                    likedAt = nowMs - (if (oldPlays > 0) 60L * oneDayMs else 2L * oneDayMs)
                )
            }
            repeat(recentPlays) { idx ->
                val ts = nowMs - (idx + 1).toLong() * oneDayMs
                history += PlayHistoryEntity(
                    trackId = id, title = title, artist = artist, album = t.album,
                    artworkUrl = "", audioUrl = "", durationMs = t.durationMs,
                    source = t.source.name, genre = genre, codecBadge = "M4A", bitrateKbps = 256,
                    playedMs = 210_000L, playedAt = ts, hourOfDay = hour
                )
                events += PlayEngagementEvent(id, "2026-12-25", ts, PlayOrigin.HOME, playedFull = true, isFavorite = isLiked, weight = 0.9, secondsPlayed = 205)
            }
            repeat(oldPlays) { idx ->
                val ts = nowMs - (45L + idx) * oneDayMs
                history += PlayHistoryEntity(
                    trackId = id, title = title, artist = artist, album = t.album,
                    artworkUrl = "", audioUrl = "", durationMs = t.durationMs,
                    source = t.source.name, genre = genre, codecBadge = "M4A", bitrateKbps = 256,
                    playedMs = 210_000L, playedAt = ts, hourOfDay = hour
                )
                events += PlayEngagementEvent(id, "2026-11-01", ts, PlayOrigin.HOME, playedFull = true, isFavorite = isLiked, weight = 0.9, secondsPlayed = 205)
            }
        }

        val enArtists = listOf("The Weeknd", "Coldplay", "Dua Lipa", "Billie Eilish", "James Arthur", "Ed Sheeran")
        val hiArtists = listOf("Arijit Singh", "Shreya Ghoshal", "Pritam", "A.R. Rahman", "Anuv Jain", "Vishal Mishra")
        val bnArtists = listOf("Tahsan", "Arnob", "Arijit Singh", "Minar Rahman", "Pritom Hasan", "Anupam Roy")

        // 24 English tracks (mix of familiar, unplayed, recent, old, moods)
        for (i in 1..24) {
            val artist = enArtists[(i - 1) % enArtists.size]
            val moods = when {
                i % 3 == 0 -> listOf(TrackMood.DANCE, TrackMood.PARTY, TrackMood.WORKOUT, TrackMood.CHEER_UP)
                i % 3 == 1 -> listOf(TrackMood.CALM, TrackMood.FOCUS, TrackMood.ROMANTIC)
                else -> listOf(TrackMood.CALM, TrackMood.SAD, TrackMood.SLEEP)
            }
            addSong(
                id = "en_$i",
                title = "English Track $i",
                artist = artist,
                lang = TrackLanguage.ENGLISH,
                conf = 0.94f,
                src = LanguageSource.LYRICS,
                genre = if (i % 3 == 0) "Dance Pop" else "Indie Pop",
                year = if (i <= 12) "2025" else "2016",
                moods = moods,
                energy = if (i % 3 == 0) 0.82f else 0.35f,
                bpm = if (i % 3 == 0) 126f else 84f,
                isLiked = i <= 10,
                recentPlays = if (i <= 6) 3 else 0,
                oldPlays = if (i in 7..12) 2 else 0,
                hour = if (i % 2 == 0) 8 else 23
            )
        }

        // 24 Hindi tracks (including multilingual Arijit Singh + A.R. Rahman spelling variants)
        for (i in 1..24) {
            val artist = hiArtists[(i - 1) % hiArtists.size]
            val moods = when {
                i % 3 == 0 -> listOf(TrackMood.DANCE, TrackMood.PARTY)
                i % 3 == 1 -> listOf(TrackMood.ROMANTIC, TrackMood.CALM)
                else -> listOf(TrackMood.SAD, TrackMood.CALM)
            }
            addSong(
                id = "hi_$i",
                title = "Hindi Melody $i",
                artist = artist,
                lang = TrackLanguage.HINDI,
                conf = 0.92f,
                src = LanguageSource.LYRICS,
                genre = "Bollywood",
                year = if (i <= 14) "2025" else "2014",
                moods = moods,
                energy = if (i % 3 == 0) 0.78f else 0.42f,
                bpm = if (i % 3 == 0) 122f else 88f,
                isLiked = i <= 10,
                recentPlays = if (i <= 6) 3 else 0,
                oldPlays = if (i in 7..12) 2 else 0,
                hour = if (i % 2 == 0) 9 else 23
            )
        }

        // 24 Bangla tracks (including Arijit Singh singing Bangla + Tahsan)
        for (i in 1..24) {
            val artist = bnArtists[(i - 1) % bnArtists.size]
            val moods = when {
                i % 3 == 0 -> listOf(TrackMood.CHEER_UP, TrackMood.DANCE)
                i % 3 == 1 -> listOf(TrackMood.ROMANTIC, TrackMood.CALM)
                else -> listOf(TrackMood.SAD, TrackMood.CALM, TrackMood.SLEEP)
            }
            addSong(
                id = "bn_$i",
                title = "Bangla Gaan $i",
                artist = artist,
                lang = TrackLanguage.BANGLA,
                conf = 0.91f,
                src = if (i % 4 == 0) LanguageSource.SCRIPT else LanguageSource.LYRICS,
                genre = "Bangla Indie",
                year = if (i <= 14) "2026" else "2015",
                moods = moods,
                energy = if (i % 3 == 0) 0.72f else 0.34f,
                bpm = if (i % 3 == 0) 118f else 80f,
                isLiked = i <= 10,
                recentPlays = if (i <= 6) 3 else 0,
                oldPlays = if (i in 7..12) 2 else 0,
                hour = if (i % 2 == 0) 7 else 23
            )
        }

        // 4 Unknown romanized tracks (must NEVER appear in English, Hindi, or Bangla playlists!)
        for (i in 1..4) {
            addSong(
                id = "unk_$i",
                title = "Romanized Mystery $i",
                artist = "Tanveer Evan",
                lang = TrackLanguage.UNKNOWN,
                conf = 0f,
                src = LanguageSource.NONE,
                genre = "Music",
                year = "2025",
                moods = emptyList(),
                energy = -1f,
                bpm = -1f
            )
        }

        val ctx = RecommendationContext(
            history = history,
            liked = liked,
            events = events,
            favoriteArtists = listOf("Tahsan", "Arijit Singh", "The Weeknd"),
            preferredLanguages = listOf(TrackLanguage.BANGLA, TrackLanguage.HINDI, TrackLanguage.ENGLISH),
            trackMetadata = meta,
            nowMs = nowMs
        )
        return ctx to candidates
    }
}
