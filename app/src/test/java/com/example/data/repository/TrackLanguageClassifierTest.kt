package com.example.data.repository

import com.example.model.LanguageClassification
import com.example.model.LanguageSource
import com.example.model.SyncedLyrics
import com.example.model.Track
import com.example.model.TrackLanguage
import com.example.model.TrackSource
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackLanguageClassifierTest {

    @Test
    fun `never classifies from artist alone and never defaults Latin script to English`() {
        // Multilingual artists with romanized titles and no lyrics must be UNKNOWN
        val arijitBanglaTitle = Track("t1", "Bojhena Shey Bojhena", "Arijit Singh", source = TrackSource.MUSIC_CATALOG)
        val arijitHindiTitle = Track("t2", "Kesariya", "Arijit Singh", source = TrackSource.MUSIC_CATALOG)
        val shreyaTrack = Track("t3", "Ami Je Tomar", "Shreya Ghoshal", source = TrackSource.MUSIC_CATALOG)
        val tanveerBangla = Track("t4", "Oviman", "Tanveer Evan", source = TrackSource.MUSIC_CATALOG)
        val jamesArthur = Track("t5", "Say You Won't Let Go", "James Arthur", source = TrackSource.MUSIC_CATALOG)
        val nikkiTrack = Track("t6", "Midnight Lights", "Nikki Lane", source = TrackSource.MUSIC_CATALOG)

        listOf(arijitBanglaTitle, arijitHindiTitle, shreyaTrack, tanveerBangla, jamesArthur, nikkiTrack).forEach { track ->
            val res = TrackLanguageClassifier.classify(track)
            assertEquals("Expected UNKNOWN for ${track.title} by ${track.artist}", TrackLanguage.UNKNOWN, res.language)
            assertFalse(TrackLanguageClassifier.matchesLanguageHardFilter(res, TrackLanguage.ENGLISH))
            assertFalse(TrackLanguageClassifier.matchesLanguageHardFilter(res, TrackLanguage.HINDI))
            assertFalse(TrackLanguageClassifier.matchesLanguageHardFilter(res, TrackLanguage.BANGLA))
        }
    }

    @Test
    fun `multilingual artist tracks classify accurately by lyrics regardless of artist name`() {
        val arijitBangla = Track("a1", "Bojhena Shey Bojhena", "Arijit Singh")
        val banglaLyrics = SyncedLyrics(
            synced = false,
            plainText = """
                Bojhena shey bojhena, keno moner kotha bojhena
                Ami tomay bhalobashi, tumi amar shopno
                Chokher jole brishti name, tobu tumi kache nei
                Amar hridoy shudhu tomari naam dake protidin
            """.trimIndent()
        )
        val resBn = TrackLanguageClassifier.classify(arijitBangla, lyrics = banglaLyrics)
        assertEquals(TrackLanguage.BANGLA, resBn.language)
        assertEquals(LanguageSource.LYRICS, resBn.source)
        assertTrue(resBn.confidence >= TrackLanguageClassifier.MIN_CONFIDENT_THRESHOLD)

        val arijitHindi = Track("a2", "Tum Hi Ho", "Arijit Singh")
        val hindiLyrics = SyncedLyrics(
            synced = false,
            plainText = """
                Hum tere bin ab reh nahi sakte, tere bina kya wajood mera
                Tujhse juda gar ho jayenge, toh khud se hi ho jayenge juda
                Kyunki tum hi ho, ab tum hi ho, zindagi ab tum hi ho
                Mera dil aur meri dhadkan sab sirf tumhare liye hai
            """.trimIndent()
        )
        val resHi = TrackLanguageClassifier.classify(arijitHindi, lyrics = hindiLyrics)
        assertEquals(TrackLanguage.HINDI, resHi.language)
        assertEquals(LanguageSource.LYRICS, resHi.source)
        assertTrue(resHi.confidence >= TrackLanguageClassifier.MIN_CONFIDENT_THRESHOLD)
    }

    @Test
    fun `English artist previously colliding with Bangla substring classifies as English from lyrics`() {
        val jamesArthur = Track("e1", "Say You Won't Let Go", "James Arthur")
        val englishLyrics = SyncedLyrics(
            synced = false,
            plainText = """
                I met you in the dark, you lit me up
                You made me feel as though I was enough
                We danced the night away, we drank too much
                I held your hair back when you were throwing up
                Just say you won't let go, I wanna live with you forever
            """.trimIndent()
        )
        val res = TrackLanguageClassifier.classify(jamesArthur, lyrics = englishLyrics)
        assertEquals(TrackLanguage.ENGLISH, res.language)
        assertEquals(LanguageSource.LYRICS, res.source)
        assertTrue(TrackLanguageClassifier.matchesLanguageHardFilter(res, TrackLanguage.ENGLISH))
        assertFalse(TrackLanguageClassifier.matchesLanguageHardFilter(res, TrackLanguage.BANGLA))
    }

    @Test
    fun `native script in title or album classifies Bangla and Hindi without lyrics`() {
        val banglaNative = Track("bn_script", "তুমি রবে নীরবে", "Tagore")
        val resBn = TrackLanguageClassifier.classify(banglaNative)
        assertEquals(TrackLanguage.BANGLA, resBn.language)
        assertEquals(LanguageSource.SCRIPT, resBn.source)
        assertTrue(resBn.confidence >= 0.85f)

        val hindiNative = Track("hi_script", "तुम ही हो", "Unknown Artist")
        val resHi = TrackLanguageClassifier.classify(hindiNative)
        assertEquals(TrackLanguage.HINDI, resHi.language)
        assertEquals(LanguageSource.SCRIPT, resHi.source)
        assertTrue(resHi.confidence >= 0.85f)
    }

    @Test
    fun `mixed-language song decides by main sung language and conflicting 50-50 becomes Unknown`() {
        val mixedHindiMain = Track("m1", "Desi Groove", "Various")
        val mostlyHindiLyrics = SyncedLyrics(
            synced = false,
            plainText = """
                Baby tonight let's dance
                Dil mein pyaar hai, mera sapna tum ho, tere bina nahi rehna
                Zindagi ki raat mein chaand taare sab tumhare saath hain
                Mujhe tumse mohabbat hai, abhi aaja mere paas sanam
                Khamoshi mein teri yaad aati hai har pal aur har din
            """.trimIndent()
        )
        val resMain = TrackLanguageClassifier.classify(mixedHindiMain, lyrics = mostlyHindiLyrics)
        assertEquals(TrackLanguage.HINDI, resMain.language)
        assertTrue(TrackLanguageClassifier.matchesLanguageHardFilter(resMain, TrackLanguage.HINDI))

        val fiftyFiftyLyrics = SyncedLyrics(
            synced = false,
            plainText = """
                You know my heart will never leave tonight in the dark rain
                Mera dil tumhare saath hai zindagi mein pyaar nahi bhoolna
            """.trimIndent()
        )
        val resConflict = TrackLanguageClassifier.classify(mixedHindiMain, lyrics = fiftyFiftyLyrics)
        assertEquals(TrackLanguage.UNKNOWN, resConflict.language)
        assertFalse(TrackLanguageClassifier.matchesLanguageHardFilter(resConflict, TrackLanguage.ENGLISH))
        assertFalse(TrackLanguageClassifier.matchesLanguageHardFilter(resConflict, TrackLanguage.HINDI))
    }

    @Test
    fun `priority order enforces Manual over Source Metadata over Lyrics over Script over Audio`() = runTest {
        val track = Track("p1", "তুমি রবে নীরবে", "Artist")
        val englishLyrics = SyncedLyrics(
            synced = false,
            plainText = "I will always love you through the night and every dream we hold together forever"
        )
        val audioHook = AudioLanguageDetector {
            LanguageClassification(TrackLanguage.OTHER, 0.9f, LanguageSource.AUDIO)
        }

        // Priority 1: Manual wins over everything
        val manual = TrackLanguageClassifier.classifySuspend(
            track = track,
            manualOverride = TrackLanguage.HINDI,
            sourceMetadataLanguage = "en",
            lyrics = englishLyrics,
            audioDetector = audioHook
        )
        assertEquals(TrackLanguage.HINDI, manual.language)
        assertEquals(LanguageSource.MANUAL, manual.source)
        assertEquals(1.0f, manual.confidence, 0.001f)

        // Priority 2: Source metadata wins over lyrics and script
        val meta = TrackLanguageClassifier.classifySuspend(
            track = track,
            sourceMetadataLanguage = "hi",
            lyrics = englishLyrics,
            audioDetector = audioHook
        )
        assertEquals(TrackLanguage.HINDI, meta.language)
        assertEquals(LanguageSource.SOURCE_METADATA, meta.source)

        // Priority 3: Lyrics wins over title script
        val lyricsRes = TrackLanguageClassifier.classifySuspend(
            track = track,
            lyrics = englishLyrics,
            audioDetector = audioHook
        )
        assertEquals(TrackLanguage.ENGLISH, lyricsRes.language)
        assertEquals(LanguageSource.LYRICS, lyricsRes.source)

        // Priority 5: Audio hook runs only when Priorities 1-4 return UNKNOWN
        val latinUnknown = Track("p2", "Oviman", "Tanveer Evan")
        val audioRes = TrackLanguageClassifier.classifySuspend(
            track = latinUnknown,
            audioDetector = audioHook
        )
        assertEquals(TrackLanguage.OTHER, audioRes.language)
        assertEquals(LanguageSource.AUDIO, audioRes.source)
    }

    @Test
    fun `instrumental tracks classify as Instrumental and are excluded from language playlists`() {
        val instLyricsTrack = Track("i1", "River Flows In You", "Yiruma")
        val res1 = TrackLanguageClassifier.classify(
            instLyricsTrack,
            lyrics = SyncedLyrics(synced = false, instrumental = true)
        )
        assertEquals(TrackLanguage.INSTRUMENTAL, res1.language)
        assertFalse(TrackLanguageClassifier.matchesLanguageHardFilter(res1, TrackLanguage.ENGLISH))

        val instTitleTrack = Track("i2", "Midnight Piano (Instrumental)", "Composer")
        val res2 = TrackLanguageClassifier.classify(instTitleTrack)
        assertEquals(TrackLanguage.INSTRUMENTAL, res2.language)
    }

    @Test
    fun `language hard filter guarantees zero cross-language contamination`() {
        val pool = listOf(
            Track("en1", "Blinding Lights", "The Weeknd") to LanguageClassification(TrackLanguage.ENGLISH, 0.94f, LanguageSource.LYRICS),
            Track("hi1", "Tum Hi Ho", "Arijit Singh") to LanguageClassification(TrackLanguage.HINDI, 0.92f, LanguageSource.LYRICS),
            Track("bn1", "Bojhena Shey Bojhena", "Arijit Singh") to LanguageClassification(TrackLanguage.BANGLA, 0.91f, LanguageSource.LYRICS),
            Track("unk1", "Oviman", "Tanveer Evan") to LanguageClassification(TrackLanguage.UNKNOWN, 0f, LanguageSource.NONE),
            Track("low1", "Ambiguous", "Artist") to LanguageClassification(TrackLanguage.ENGLISH, 0.45f, LanguageSource.LYRICS)
        )

        val englishPlaylist = pool.filter { TrackLanguageClassifier.matchesLanguageHardFilter(it.second, TrackLanguage.ENGLISH) }
        val hindiPlaylist = pool.filter { TrackLanguageClassifier.matchesLanguageHardFilter(it.second, TrackLanguage.HINDI) }
        val banglaPlaylist = pool.filter { TrackLanguageClassifier.matchesLanguageHardFilter(it.second, TrackLanguage.BANGLA) }

        assertEquals(listOf("en1"), englishPlaylist.map { it.first.id })
        assertEquals(listOf("hi1"), hindiPlaylist.map { it.first.id })
        assertEquals(listOf("bn1"), banglaPlaylist.map { it.first.id })
    }
}
