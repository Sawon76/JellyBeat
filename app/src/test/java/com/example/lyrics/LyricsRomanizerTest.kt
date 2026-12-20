package com.example.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsRomanizerTest {

    @Test
    fun latinWords_returnNull() {
        assertNull(LyricsRomanizer.romanize("Hello"))
        assertNull(LyricsRomanizer.romanize("baby,"))
        assertNull(LyricsRomanizer.romanize("corazón"))
        assertNull(LyricsRomanizer.romanize("café"))
        assertNull(LyricsRomanizer.romanize("İstanbul"))
        assertNull(LyricsRomanizer.romanize("123"))
        assertNull(LyricsRomanizer.romanize("♪"))
    }

    @Test
    fun hindi_naturalHinglishExamples() {
        assertEquals("karna", LyricsRomanizer.romanize("करना"))
        assertEquals("kaam", LyricsRomanizer.romanize("काम"))
        assertEquals("pyaar", LyricsRomanizer.romanize("प्यार"))
        assertEquals("dil", LyricsRomanizer.romanize("दिल"))
        assertEquals("zindagi", LyricsRomanizer.romanize("ज़िंदगी"))
        assertEquals("nazar", LyricsRomanizer.romanize("नज़र"))
        assertEquals("safar", LyricsRomanizer.romanize("सफ़र"))
        assertEquals("kshamaa", LyricsRomanizer.romanize("क्षमा"))
        assertEquals("gyaan", LyricsRomanizer.romanize("ज्ञान"))
    }

    @Test
    fun bangla_naturalBanglishExamples() {
        assertEquals("ami", LyricsRomanizer.romanize("আমি"))
        assertEquals("tomar", LyricsRomanizer.romanize("তোমার"))
        assertEquals("bhalobashi", LyricsRomanizer.romanize("ভালোবাসি"))
        assertEquals("mon", LyricsRomanizer.romanize("মন"))
        assertEquals("bondhu", LyricsRomanizer.romanize("বন্ধু"))
        assertEquals("kotha", LyricsRomanizer.romanize("কথা"))
        assertEquals("hridoy", LyricsRomanizer.romanize("হৃদয়"))
        // Inherent vowel medial 'o', deleted at end
        val rawWord = LyricsRomanizer.romanize("কলম")
        assertEquals("kolom", rawWord)
        assertEquals("ggan", LyricsRomanizer.romanize("জ্ঞান"))
    }

    @Test
    fun mixedLine_onlyRomanizesNonLatinWords() {
        val tokens = LyricsRomanizer.romanizeLine("আমি tonight ভালোবাসি you")
        assertEquals(4, tokens.size)
        assertEquals("ami", tokens[0].romanized)
        assertNull(tokens[1].romanized)
        assertEquals("bhalobashi", tokens[2].romanized)
        assertNull(tokens[3].romanized)
    }

    @Test
    fun punjabi_tamil_telugu_returnAscii() {
        val punjabi = LyricsRomanizer.romanize("ਦਿਲ")
        assertNotNull(punjabi)
        assertEquals("dil", punjabi)

        val tamil = LyricsRomanizer.romanize("காதல்")
        assertNotNull(tamil)
        assertTrue(tamil!!.all { it.code < 128 })

        val telugu = LyricsRomanizer.romanize("ప్రేమ")
        assertNotNull(telugu)
        assertTrue(telugu!!.all { it.code < 128 })
    }

    @Test
    fun arabic_urdu_cyrillic_greek_thai_korean_japanese() {
        val arabic = LyricsRomanizer.romanize("حب")
        assertNotNull(arabic)
        assertTrue(arabic!!.isNotEmpty())

        val urdu = LyricsRomanizer.romanize("دل")
        assertEquals("dl", urdu)

        assertEquals("privet", LyricsRomanizer.romanize("привет"))
        assertEquals("agapi", LyricsRomanizer.romanize("αγάπη"))

        val thai = LyricsRomanizer.romanize("รัก")
        assertNotNull(thai)
        assertTrue(thai!!.all { it.code < 128 })

        assertEquals("saranghae", LyricsRomanizer.romanize("사랑해"))
        assertEquals("arigatou", LyricsRomanizer.romanize("ありがとう"))
        assertEquals("tōkyō".replace("ō", "oo"), LyricsRomanizer.romanize("とうきょう")?.replace("ou", "oo"))
        assertEquals("sakura", LyricsRomanizer.romanize("サクラ"))
        // Gemination with sokuon っ
        assertEquals("zutto", LyricsRomanizer.romanize("ずっと"))
    }
}
