package com.example.data.repository

import com.example.audio.QueueManager
import com.example.audio.QueueSection
import com.example.data.local.TrackMetadataEntity
import com.example.model.LanguageSource
import com.example.model.Track
import com.example.model.TrackLanguage
import com.example.model.TrackSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoplayQueueFilterTest {

    @Test
    fun `normalizes titles by stripping brackets, remix, cover, lofi, slowed, reverb, live, karaoke, official video, lyrics, feat, and From movie`() {
        assertEquals("blinding lights", AutoplayQueueFilter.normalizeTitle("Blinding Lights (Official Video)"))
        assertEquals("blinding lights", AutoplayQueueFilter.normalizeTitle("Blinding Lights - Slowed & Reverb"))
        assertEquals("blinding lights", AutoplayQueueFilter.normalizeTitle("Blinding Lights [Lo-Fi Remix]"))
        assertEquals("blinding lights", AutoplayQueueFilter.normalizeTitle("Blinding Lights | Acoustic Cover Lyrics 4K"))
        assertEquals("blinding lights", AutoplayQueueFilter.normalizeTitle("Blinding Lights (Live at Wembley)"))
        assertEquals("blinding lights", AutoplayQueueFilter.normalizeTitle("Blinding Lights Karaoke Version"))
        assertEquals("kesariya", AutoplayQueueFilter.normalizeTitle("""Kesariya (From "Brahmastra")"""))
        assertEquals("kesariya", AutoplayQueueFilter.normalizeTitle("Kesariya - From Brahmastra | Full Song"))
        assertEquals("starboy", AutoplayQueueFilter.normalizeTitle("Starboy feat. Daft Punk"))
        assertEquals("starboy", AutoplayQueueFilter.normalizeTitle("Starboy ft. Daft Punk (Official Audio)"))
    }

    @Test
    fun `rejects exact and near-duplicate titles against seed and existing queue`() {
        val existing = setOf(
            AutoplayQueueFilter.normalizeTitle("Kesariya (From \"Brahmastra\")"),
            AutoplayQueueFilter.normalizeTitle("Blinding Lights")
        )
        assertTrue(AutoplayQueueFilter.isTitleDuplicateOrNearMatch("Kesariya - Slowed & Reverb", existing))
        assertTrue(AutoplayQueueFilter.isTitleDuplicateOrNearMatch("Kesariya Tera Ishq Hai Piya", existing))
        assertTrue(AutoplayQueueFilter.isTitleDuplicateOrNearMatch("Blinding Lights (Lofi Flip)", existing))
        assertTrue(AutoplayQueueFilter.isTitleDuplicateOrNearMatch("Blinding Lightss", existing))
        assertFalse(AutoplayQueueFilter.isTitleDuplicateOrNearMatch("Save Your Tears", existing))
        assertFalse(AutoplayQueueFilter.isTitleDuplicateOrNearMatch("Apna Bana Le", existing))
    }

    @Test
    fun `queue reset on new search song clears old auto-added tracks and preserves manual user queue first`() {
        val qm = QueueManager()
        val oldSeed = track("old_1", "Old Song", "Artist Old", TrackLanguage.ENGLISH)
        val manualPlayNext = track("man_next", "User Play Next", "Artist M1", TrackLanguage.ENGLISH)
        val manualUserQueue = track("man_q", "User Added Queue", "Artist M2", TrackLanguage.ENGLISH)
        val oldAuto = track("auto_old", "Old Auto Track", "Artist Auto", TrackLanguage.ENGLISH)

        qm.setContextQueue(listOf(oldSeed), startIndex = 0)
        qm.appendAutoSuggested(listOf(oldAuto))
        qm.playNext(manualPlayNext)
        qm.addToQueue(manualUserQueue)

        // User now taps a different song from Search
        val newSeed = track("new_seed", "New Search Song", "The Weeknd", TrackLanguage.ENGLISH)
        val afterReset = qm.setSearchSeedPreservingManualQueue(newSeed)

        assertEquals(listOf("new_seed", "man_next", "man_q"), afterReset.tracks.map { it.id })
        assertEquals(0, afterReset.currentIndex)
        assertEquals(QueueSection.CONTEXT, afterReset.items[0].section)
        assertEquals(QueueSection.PLAY_NEXT, afterReset.items[1].section)
        assertEquals(QueueSection.USER_QUEUE, afterReset.items[2].section)

        // New auto-added recommendations append AFTER manual user-queued tracks
        val newAuto = track("auto_new", "Save Your Tears", "The Weeknd", TrackLanguage.ENGLISH)
        val afterAuto = qm.appendAutoSuggested(listOf(newAuto))
        assertEquals(listOf("new_seed", "man_next", "man_q", "auto_new"), afterAuto.tracks.map { it.id })
        assertEquals(QueueSection.AUTO_SUGGESTED, afterAuto.items.last().section)
    }

    @Test
    fun `scenario 1 popular song with many versions, scenario 2 regional song, scenario 3 lesser-known fallback`() {
        val sb = StringBuilder()

        // ---- SCENARIO 1: Popular song with many versions ("Blinding Lights") ----
        val seedPopular = track("yt_bl", "Blinding Lights", "The Weeknd", TrackLanguage.ENGLISH)
        val radioPopular = listOf(
            track("yt_bl", "Blinding Lights", "The Weeknd", TrackLanguage.ENGLISH), // exact seed ID
            track("yt_bl2", "Blinding Lights (Slowed & Reverb)", "Chill Beats", TrackLanguage.ENGLISH),
            track("yt_bl3", "Blinding Lights - Lofi Flip", "Lofi Girl", TrackLanguage.ENGLISH),
            track("yt_bl4", "Blinding Lights (Official Video)", "The Weeknd", TrackLanguage.ENGLISH),
            track("yt_bl5", "Blinding Lights Acoustic Cover", "Cover Artist", TrackLanguage.ENGLISH),
            track("yt_bl6", "Blinding Lights Karaoke", "Sing King", TrackLanguage.ENGLISH),
            track("yt_bl7", "Blinding Lights [Remix] feat. Rosalía", "The Weeknd", TrackLanguage.ENGLISH),
            track("yt_bl8", "Blinding Lights - Live at Super Bowl", "The Weeknd", TrackLanguage.ENGLISH),
            track("yt_en1", "Save Your Tears", "The Weeknd", TrackLanguage.ENGLISH),
            track("yt_en2", "In Your Eyes", "The Weeknd", TrackLanguage.ENGLISH),
            track("yt_en3", "After Hours", "The Weeknd", TrackLanguage.ENGLISH), // 3rd consecutive Weeknd -> must be separated!
            track("yt_en4", "Levitating", "Dua Lipa", TrackLanguage.ENGLISH),
            track("yt_en5", "Physical", "Dua Lipa", TrackLanguage.ENGLISH),
            track("yt_en6", "Midnight City", "M83", TrackLanguage.ENGLISH),
            track("yt_en7", "Take On Me", "a-ha", TrackLanguage.ENGLISH),
            track("yt_en8", "Style", "Taylor Swift", TrackLanguage.ENGLISH),
            track("yt_en9", "As It Was", "Harry Styles", TrackLanguage.ENGLISH),
            track("yt_en10", "Starboy feat. Daft Punk", "The Weeknd", TrackLanguage.ENGLISH),
            track("yt_en11", "Starboy (Slowed)", "Slowed Club", TrackLanguage.ENGLISH) // duplicate of Starboy!
        )
        val queuePopular = AutoplayQueueFilter.filterAndOrderCandidates(
            seedTrack = seedPopular,
            candidates = radioPopular,
            existingQueueTracks = listOf(seedPopular),
            sessionPlayedIds = setOf("yt_en7"), // recently played in this session -> excluded!
            seedLanguage = TrackLanguage.ENGLISH,
            targetCount = 20
        )

        assertTrue("No Blinding Lights variants allowed", queuePopular.none { "blinding" in it.title.lowercase() })
        assertFalse("Recently played session track must be excluded", queuePopular.any { it.id == "yt_en7" })
        assertEquals("Only one Starboy version allowed", 1, queuePopular.count { "starboy" in it.title.lowercase() })
        assertMaxConsecutiveArtist(listOf(seedPopular) + queuePopular, 2)

        sb.appendLine("=== SCENARIO 1: Popular Multi-Version Song (Seed: ${seedPopular.title} — ${seedPopular.artist}) ===")
        (listOf(seedPopular) + queuePopular).forEachIndexed { idx, t ->
            sb.appendLine("  ${idx + 1}. ${t.title} — ${t.artist} [${t.language.displayName}]")
        }

        // ---- SCENARIO 2: Regional-language song ("Kesariya (From 'Brahmastra')") ----
        val seedRegional = track("yt_kes", """Kesariya (From "Brahmastra")""", "Arijit Singh, Pritam", TrackLanguage.HINDI)
        val radioRegional = listOf(
            track("yt_kes2", "Kesariya - Slowed & Reverb", "Lofi India", TrackLanguage.HINDI),
            track("yt_kes3", "Kesariya Tera Ishq Hai Piya (Lyrics)", "T-Series", TrackLanguage.HINDI),
            track("yt_kes4", "Kesariya Karaoke Version", "Karaoke Hub", TrackLanguage.HINDI),
            track("yt_hi1", "Apna Bana Le (From \"Bhediya\")", "Arijit Singh, Sachin-Jigar", TrackLanguage.HINDI),
            track("yt_hi2", "Channa Mereya", "Arijit Singh", TrackLanguage.HINDI),
            track("yt_hi3", "Raataan Lambiyan", "Jubin Nautiyal, Asees Kaur", TrackLanguage.HINDI),
            track("yt_hi4", "Tum Se Hi", "Mohit Chauhan", TrackLanguage.HINDI),
            track("yt_hi5", "Shayad", "Pritam, Arijit Singh", TrackLanguage.HINDI),
            track("yt_hi6", "Tera Ban Jaunga", "Akhil Sachdeva, Tulsi Kumar", TrackLanguage.HINDI),
            track("yt_en_stray", "Shape of You", "Ed Sheeran", TrackLanguage.ENGLISH), // stray English track -> filtered!
            track("yt_hi7", "Agar Tum Saath Ho", "Alka Yagnik, Arijit Singh", TrackLanguage.HINDI)
        )
        val queueRegional = AutoplayQueueFilter.filterAndOrderCandidates(
            seedTrack = seedRegional,
            candidates = radioRegional,
            existingQueueTracks = listOf(seedRegional),
            seedLanguage = TrackLanguage.HINDI,
            targetCount = 20
        )

        assertTrue("No Kesariya variants allowed", queueRegional.none { "kesariya" in it.title.lowercase() })
        assertFalse("Stray English track filtered out of Hindi radio", queueRegional.any { it.id == "yt_en_stray" })
        assertTrue(queueRegional.all { it.language == TrackLanguage.HINDI })
        assertMaxConsecutiveArtist(listOf(seedRegional) + queueRegional, 2)

        sb.appendLine("\n=== SCENARIO 2: Regional-Language Song (Seed: ${seedRegional.title} — ${seedRegional.artist}) ===")
        (listOf(seedRegional) + queueRegional).forEachIndexed { idx, t ->
            sb.appendLine("  ${idx + 1}. ${t.title} — ${t.artist} [${t.language.displayName}]")
        }

        // ---- SCENARIO 3: Lesser-known song where radio fails -> Fallback Ranker ----
        val seedIndi = track("yt_oviman", "Oviman", "Tanveer Evan", TrackLanguage.BANGLA, genre = "Bangla Indie", year = "2021")
        val fallbackMeta = mapOf(
            "yt_oviman" to TrackMetadataEntity("yt_oviman", "bn", 0.95f, "MANUAL", resolvedGenre = "Bangla Indie", releaseYear = "2021", moodsCsv = "sad,calm"),
            "yt_bn1" to TrackMetadataEntity("yt_bn1", "bn", 0.92f, "LYRICS", resolvedGenre = "Bangla Indie", releaseYear = "2022", moodsCsv = "sad,calm"),
            "yt_bn2" to TrackMetadataEntity("yt_bn2", "bn", 0.91f, "LYRICS", resolvedGenre = "Bangla Indie", releaseYear = "2020", moodsCsv = "romantic,calm"),
            "yt_bn3" to TrackMetadataEntity("yt_bn3", "bn", 0.93f, "LYRICS", resolvedGenre = "Bangla Indie", releaseYear = "2019", moodsCsv = "sad,calm"),
            "yt_bn4" to TrackMetadataEntity("yt_bn4", "bn", 0.90f, "SCRIPT", resolvedGenre = "Bangla Pop", releaseYear = "2023", moodsCsv = "romantic"),
            "yt_en_far" to TrackMetadataEntity("yt_en_far", "en", 0.95f, "LYRICS", resolvedGenre = "EDM", releaseYear = "2010", moodsCsv = "dance")
        )
        val fallbackPool = listOf(
            track("yt_oviman_lofi", "Oviman (Lofi Slowed)", "Tanveer Evan", TrackLanguage.BANGLA, genre = "Bangla Indie", year = "2022"),
            track("yt_bn1", "Avijog", "Tanveer Evan", TrackLanguage.BANGLA, genre = "Bangla Indie", year = "2022"),
            track("yt_bn2", "Alo", "Tahsan", TrackLanguage.BANGLA, genre = "Bangla Indie", year = "2020"),
            track("yt_bn3", "Jhoom", "Minar Rahman", TrackLanguage.BANGLA, genre = "Bangla Indie", year = "2019"),
            track("yt_bn4", "Karone Okarone", "Minar Rahman", TrackLanguage.BANGLA, genre = "Bangla Pop", year = "2023"),
            track("yt_en_far", "Levels", "Avicii", TrackLanguage.ENGLISH, genre = "EDM", year = "2010")
        )
        val rankedFallback = AutoplayQueueFilter.rankFallbackCandidates(
            seedTrack = seedIndi,
            fallbackPool = fallbackPool,
            relatedArtists = setOf("Tahsan", "Minar Rahman"),
            trackMetadata = fallbackMeta
        )
        val queueFallback = AutoplayQueueFilter.filterAndOrderCandidates(
            seedTrack = seedIndi,
            candidates = rankedFallback,
            existingQueueTracks = listOf(seedIndi),
            seedLanguage = TrackLanguage.BANGLA,
            trackMetadata = fallbackMeta,
            targetCount = 20
        )

        assertTrue("No Oviman lofi duplicate allowed", queueFallback.none { "oviman" in it.title.lowercase() })
        assertEquals("yt_bn1", queueFallback.first().id) // same artist + language + genre + mood + era ranks #1
        assertFalse("Unrelated English EDM track excluded", queueFallback.any { it.id == "yt_en_far" })

        sb.appendLine("\n=== SCENARIO 3: Lesser-Known Song Fallback (Seed: ${seedIndi.title} — ${seedIndi.artist}) ===")
        (listOf(seedIndi) + queueFallback).forEachIndexed { idx, t ->
            sb.appendLine("  ${idx + 1}. ${t.title} — ${t.artist} [${t.language.displayName}]")
        }

        println(sb.toString())
    }

    private fun assertMaxConsecutiveArtist(tracks: List<Track>, limit: Int) {
        var streak = 1
        for (i in 1 until tracks.size) {
            val prev = RecommendationEngine.normalizedPrimaryArtist(tracks[i - 1].artist)
            val curr = RecommendationEngine.normalizedPrimaryArtist(tracks[i].artist)
            if (prev.isNotEmpty() && prev == curr) {
                streak++
                assertTrue("Exceeded max $limit consecutive songs for $curr at index $i", streak <= limit)
            } else {
                streak = 1
            }
        }
    }

    private fun track(
        id: String,
        title: String,
        artist: String,
        lang: TrackLanguage,
        genre: String = "Pop",
        year: String = "2022"
    ) = Track(
        id = id,
        title = title,
        artist = artist,
        durationMs = 200_000L,
        source = TrackSource.MUSIC_CATALOG,
        genre = genre,
        releaseYear = year,
        language = lang,
        languageConfidence = 0.94f,
        languageSource = LanguageSource.LYRICS
    )
}
