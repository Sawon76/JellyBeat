package com.example.lyrics

import android.icu.text.Transliterator
import android.os.Build
import java.lang.Character.UnicodeScript
import java.text.Normalizer
import java.util.Collections
import java.util.LinkedHashMap
import java.util.Locale

/**
 * A single display token inside a lyric line.
 * [romanized] is non-null ONLY when [text] contains non-Latin script characters.
 */
data class RomanizedToken(
    val text: String,
    val romanized: String?
)

/**
 * 100% free, fully offline romanization engine for lyrics across non-Latin scripts:
 * Bangla (incl. Assamese), Hindi/Devanagari (Marathi/Nepali), Gujarati, Gurmukhi (Punjabi),
 * Tamil, Telugu, Arabic/Urdu/Persian, Cyrillic (Russian/Ukrainian/etc.), Greek, Thai,
 * Korean (Hangul), Japanese (Hiragana/Katakana), and Chinese/other scripts (via ICU on API 29+).
 *
 * Original text is never altered or replaced. Latin-script words (English, Spanish, French,
 * Turkish, etc.) always return `null`.
 */
object LyricsRomanizer {

    private const val MAX_LINE_CACHE = 256

    private val lineCache: MutableMap<String, List<RomanizedToken>> = Collections.synchronizedMap(
        object : LinkedHashMap<String, List<RomanizedToken>>(MAX_LINE_CACHE + 1, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<RomanizedToken>>?): Boolean =
                size > MAX_LINE_CACHE
        }
    )

    private val tokenSplitRegex = Regex("""\s+""")

    /** Quick check: true if [text] contains at least one non-Latin letter. */
    fun hasNonLatinScript(text: String): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            if (isNonLatinLetter(cp)) return true
        }
        return false
    }

    /**
     * Tokenizes [line] by whitespace and attaches per-word romanization underneath only
     * non-Latin words. Cached by `(line, scriptOrLangHint)`.
     */
    fun romanizeLine(line: String, scriptOrLangHint: String? = null): List<RomanizedToken> {
        if (line.isBlank()) return emptyList()
        val key = "${scriptOrLangHint.orEmpty()}\u0000$line"
        lineCache[key]?.let { return it }

        val parts = line.trim().split(tokenSplitRegex).filter { it.isNotEmpty() }
        val result = parts.map { word ->
            RomanizedToken(
                text = word,
                romanized = romanize(word, scriptOrLangHint)
            )
        }
        lineCache[key] = result
        return result
    }

    /**
     * Romanizes a single lyric [token] into plain ASCII Latin spelling reflecting pronunciation.
     * Returns `null` if [token] contains only Latin-script characters, digits, or punctuation.
     */
    fun romanize(token: String, scriptOrLangHint: String? = null): String? {
        if (token.isBlank()) return null

        // Strip leading/trailing punctuation when detecting script & romanizing
        val stripped = token.trim { !Character.isLetterOrDigit(it) && !isIndicMark(it) }
        if (stripped.isEmpty()) return null

        val script = detectPrimaryScript(stripped) ?: return null

        val raw = when (script) {
            UnicodeScript.BENGALI -> romanizeBengali(stripped)
            UnicodeScript.DEVANAGARI -> romanizeDevanagari(stripped, scriptOrLangHint)
            UnicodeScript.GUJARATI -> romanizeGujarati(stripped)
            UnicodeScript.GURMUKHI -> romanizeGurmukhi(stripped)
            UnicodeScript.TAMIL -> romanizeTamil(stripped)
            UnicodeScript.TELUGU -> romanizeTelugu(stripped)
            UnicodeScript.ARABIC -> romanizeArabicUrdu(stripped)
            UnicodeScript.CYRILLIC -> romanizeCyrillic(stripped)
            UnicodeScript.GREEK -> romanizeGreek(stripped)
            UnicodeScript.THAI -> romanizeThai(stripped)
            UnicodeScript.HANGUL -> romanizeHangul(stripped)
            UnicodeScript.HIRAGANA,
            UnicodeScript.KATAKANA -> romanizeJapaneseKana(stripped)
            UnicodeScript.HAN -> romanizeViaIcu(stripped, "Han-Latin; Latin-ASCII")
            else -> romanizeViaIcu(stripped, "Any-Latin; Latin-ASCII")
        } ?: return null

        val cleaned = toPlainAscii(raw)
            .replace(Regex("""\s+"""), " ")
            .trim()
        return cleaned.takeIf { it.isNotEmpty() }
    }

    private fun isIndicMark(ch: Char): Boolean {
        val type = Character.getType(ch)
        return type == Character.NON_SPACING_MARK.toInt() ||
            type == Character.COMBINING_SPACING_MARK.toInt()
    }

    private fun isNonLatinLetter(cp: Int): Boolean {
        if (!Character.isLetter(cp)) return false
        val script = UnicodeScript.of(cp)
        return script != UnicodeScript.LATIN &&
            script != UnicodeScript.COMMON &&
            script != UnicodeScript.INHERITED &&
            script != UnicodeScript.UNKNOWN
    }

    private fun detectPrimaryScript(text: String): UnicodeScript? {
        val counts = HashMap<UnicodeScript, Int>(4)
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            if (isNonLatinLetter(cp)) {
                val s = UnicodeScript.of(cp)
                counts[s] = (counts[s] ?: 0) + 1
            }
        }
        return counts.maxByOrNull { it.value }?.key
    }

    private fun toPlainAscii(input: String): String {
        val nfd = Normalizer.normalize(input, Normalizer.Form.NFD)
        val sb = StringBuilder(nfd.length)
        for (ch in nfd) {
            if (ch.code in 0x20..0x7E) {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun romanizeViaIcu(text: String, transformId: String): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return runCatching {
            val translit = Transliterator.getInstance(transformId)
            val out = translit.transliterate(text)
            if (out.isNullOrBlank() || hasNonLatinScript(out)) null else out
        }.getOrNull()
    }

    // ------------------------------------------------------------------ A1. Hindi / Devanagari

    private val DEVANAGARI_EXCEPTIONS = mapOf(
        "करना" to "karna",
        "करने" to "karne",
        "करनी" to "karni",
        "करता" to "karta",
        "करते" to "karte",
        "करती" to "karti",
        "प्यार" to "pyaar",
        "दिल" to "dil",
        "दुनिया" to "duniya",
        "जिन्दगी" to "zindagi",
        "ज़िन्दगी" to "zindagi",
        "जिंदगी" to "zindagi",
        "ज़िंदगी" to "zindagi",
        "खुशी" to "khushi",
        "ख़ुशी" to "khushi",
        "मेरा" to "mera",
        "मेरी" to "meri",
        "मेरे" to "mere",
        "तेरा" to "tera",
        "तेरी" to "teri",
        "तेरे" to "tere",
        "हमारा" to "hamaara",
        "तुम्हारा" to "tumhaara",
        "नहीं" to "nahin",
        "नही" to "nahi",
        "कहानी" to "kahaani",
        "जहाँ" to "jahaan",
        "यहाँ" to "yahaan",
        "वहाँ" to "wahaan",
        "कहाँ" to "kahaan",
        "समय" to "samay",
        "सपना" to "sapna",
        "सपने" to "sapne",
        "अपना" to "apna",
        "अपने" to "apne",
        "अपनी" to "apni",
        "कमरा" to "kamra",
        "कमरे" to "kamre",
        "नज़र" to "nazar",
        "नजर" to "nazar",
        "सफर" to "safar",
        "सफ़र" to "safar",
        "अक्सर" to "aksar"
    )

    private val DEV_INDEP_VOWELS = mapOf(
        'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ee",
        'उ' to "u", 'ऊ' to "oo", 'ऋ' to "ri", 'ए' to "e",
        'ऐ' to "ai", 'ओ' to "o", 'औ' to "au", 'ऑ' to "o", 'ॲ' to "ae"
    )

    private val DEV_MATRAS = mapOf(
        'ा' to "aa", 'ि' to "i", 'ी' to "ee", 'ु' to "u",
        'ू' to "oo", 'ृ' to "ri", 'े' to "e", 'ै' to "ai",
        'ो' to "o", 'ौ' to "au", 'ॉ' to "o", 'ॅ' to "ae"
    )

    private val DEV_CONSONANTS = mapOf(
        'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "ng",
        'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "n",
        'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
        'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
        'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m",
        'य' to "y", 'र' to "r", 'ल' to "l", 'ळ' to "l", 'व' to "v",
        'श' to "sh", 'ष' to "sh", 'स' to "s", 'ह' to "h",
        // Precomposed Unicode nukta code points (single BMP chars)
        '\u0958' to "q", '\u0959' to "kh", '\u095A' to "gh", '\u095B' to "z",
        '\u095C' to "r", '\u095D' to "rh", '\u095E' to "f", '\u095F' to "y"
    )

    private const val DEV_VIRAMA = '\u094D'
    private const val DEV_NUKTA = '\u093C'
    private const val DEV_ANUSVARA = '\u0902'
    private const val DEV_CHANDRABINDU = '\u0901'
    private const val DEV_VISARGA = '\u0903'

    private fun romanizeDevanagari(word: String, langHint: String?): String {
        DEVANAGARI_EXCEPTIONS[word]?.let { return it }

        val nfc = Normalizer.normalize(word, Normalizer.Form.NFC)
        val syllables = ArrayList<IndicUnit>(nfc.length)

        var i = 0
        while (i < nfc.length) {
            val ch = nfc[i]
            val next = nfc.getOrNull(i + 1)

            // Special conjuncts: क्ष (ksh), ज्ञ (gy) — 3 chars each
            if (ch == 'क' && next == DEV_VIRAMA && nfc.getOrNull(i + 2) == 'ष') {
                val after = nfc.getOrNull(i + 3)
                when {
                    after == DEV_VIRAMA -> {
                        syllables.add(IndicUnit("ksh", hasExplicitVowel = false, isConsonant = true, inherentVowel = null))
                        i += 4
                    }
                    after != null && after in DEV_MATRAS -> {
                        syllables.add(IndicUnit("ksh" + DEV_MATRAS[after]!!, hasExplicitVowel = true, isConsonant = true, inherentVowel = null))
                        i += 4
                    }
                    else -> {
                        syllables.add(IndicUnit("ksh", hasExplicitVowel = false, isConsonant = true, inherentVowel = "a"))
                        i += 3
                    }
                }
                continue
            }
            if (ch == 'ज' && next == DEV_VIRAMA && nfc.getOrNull(i + 2) == 'ञ') {
                val after = nfc.getOrNull(i + 3)
                when {
                    after == DEV_VIRAMA -> {
                        syllables.add(IndicUnit("gy", hasExplicitVowel = false, isConsonant = true, inherentVowel = null))
                        i += 4
                    }
                    after != null && after in DEV_MATRAS -> {
                        syllables.add(IndicUnit("gy" + DEV_MATRAS[after]!!, hasExplicitVowel = true, isConsonant = true, inherentVowel = null))
                        i += 4
                    }
                    else -> {
                        syllables.add(IndicUnit("gy", hasExplicitVowel = false, isConsonant = true, inherentVowel = "a"))
                        i += 3
                    }
                }
                continue
            }

            // Consonant + nukta handling
            if (ch in DEV_CONSONANTS) {
                var rom = DEV_CONSONANTS[ch]!!
                var advance = 1
                if (nfc.getOrNull(i + 1) == DEV_NUKTA) {
                    rom = applyDevNukta(ch, rom)
                    advance = 2
                }
                val after = nfc.getOrNull(i + advance)
                when {
                    after == DEV_VIRAMA -> {
                        syllables.add(IndicUnit(rom, hasExplicitVowel = false, isConsonant = true, inherentVowel = null))
                        i += advance + 1
                    }
                    after != null && after in DEV_MATRAS -> {
                        syllables.add(IndicUnit(rom + DEV_MATRAS[after]!!, hasExplicitVowel = true, isConsonant = true, inherentVowel = null))
                        i += advance + 1
                    }
                    else -> {
                        syllables.add(IndicUnit(rom, hasExplicitVowel = false, isConsonant = true, inherentVowel = "a"))
                        i += advance
                    }
                }
                continue
            }

            when {
                ch in DEV_INDEP_VOWELS -> syllables.add(IndicUnit(DEV_INDEP_VOWELS[ch]!!, hasExplicitVowel = true, isConsonant = false, inherentVowel = null))
                ch == DEV_ANUSVARA || ch == DEV_CHANDRABINDU -> syllables.add(IndicUnit("n", hasExplicitVowel = false, isConsonant = false, inherentVowel = null))
                ch == DEV_VISARGA -> syllables.add(IndicUnit("h", hasExplicitVowel = false, isConsonant = false, inherentVowel = null))
                ch in DEV_MATRAS -> syllables.add(IndicUnit(DEV_MATRAS[ch]!!, hasExplicitVowel = true, isConsonant = false, inherentVowel = null))
                ch == 'ॐ' -> syllables.add(IndicUnit("om", hasExplicitVowel = true, isConsonant = false, inherentVowel = null))
                else -> if (ch.code < 0x80) syllables.add(IndicUnit(ch.toString(), hasExplicitVowel = false, isConsonant = false, inherentVowel = null))
            }
            i++
        }

        // Standard right-to-left schwa-syncope heuristic for Hindi/Devanagari
        // (keep inherent vowels in Sanskrit/Marathi only if explicitly hinted)
        val isHindiStyle = langHint == null || !langHint.contains("sa", ignoreCase = true)
        if (isHindiStyle && syllables.isNotEmpty()) {
            // 1. Delete inherent 'a' at word end (if more than 1 unit)
            val lastIdx = syllables.lastIndex
            if (syllables.size > 1 && syllables[lastIdx].inherentVowel != null) {
                syllables[lastIdx] = syllables[lastIdx].copy(inherentVowel = null)
            }
            // 2. Delete medial schwa right-to-left when surrounded by vowel-bearing syllables
            for (idx in syllables.lastIndex - 1 downTo 1) {
                val cur = syllables[idx]
                if (cur.inherentVowel != null) {
                    val prevHasVowel = syllables[idx - 1].let { it.hasExplicitVowel || it.inherentVowel != null }
                    val nextHasVowel = syllables[idx + 1].let { it.hasExplicitVowel || it.inherentVowel != null }
                    val prevIsCluster = !syllables[idx - 1].hasExplicitVowel && syllables[idx - 1].inherentVowel == null && syllables[idx - 1].isConsonant
                    if (prevHasVowel && nextHasVowel && !prevIsCluster) {
                        syllables[idx] = cur.copy(inherentVowel = null)
                    }
                }
            }
        }

        return buildString {
            syllables.forEach { u ->
                append(u.text)
                if (u.inherentVowel != null) append(u.inherentVowel)
            }
        }.replace(Regex("""aa$"""), "aa")
    }

    private fun applyDevNukta(base: Char, defaultRom: String): String = when (base) {
        'क' -> "q"
        'ख' -> "kh"
        'ग' -> "gh"
        'ज' -> "z"
        'ड' -> "r"
        'ढ' -> "rh"
        'फ' -> "f"
        else -> defaultRom
    }

    // ------------------------------------------------------------------ A2. Bangla (Bengali + Assamese)

    private val BANGLA_EXCEPTIONS = mapOf(
        "তুমি" to "tumi",
        "আমি" to "ami",
        "আমার" to "amar",
        "তোমার" to "tomar",
        "ভালোবাসি" to "bhalobashi",
        "ভালোবাসা" to "bhalobasha",
        "ভালবাসি" to "bhalobashi",
        "মন" to "mon",
        "গান" to "gaan",
        "জীবন" to "jibon",
        "বাংলা" to "bangla",
        "বন্ধু" to "bondhu",
        "একটু" to "ektu",
        "কথা" to "kotha",
        "জানি" to "jani",
        "থাকি" to "thaki",
        "হৃদয়" to "hridoy",
        "হৃদয়" to "hridoy",
        "স্বপ্ন" to "shopno",
        "চোখ" to "chokh",
        "আকাশ" to "akash",
        "বৃষ্টি" to "brishti",
        "রাত" to "raat",
        "দিন" to "din",
        "সাথে" to "sathe",
        "কাছে" to "kache",
        "দূরে" to "dure",
        "যদি" to "jodi",
        "কেন" to "keno",
        "যেন" to "jeno"
    )

    private val BN_INDEP_VOWELS = mapOf(
        'অ' to "o", 'আ' to "a", 'ই' to "i", 'ঈ' to "i",
        'উ' to "u", 'ঊ' to "u", 'ঋ' to "ri", 'এ' to "e",
        'ঐ' to "oi", 'ও' to "o", 'ঔ' to "ou"
    )

    private val BN_MATRAS = mapOf(
        'া' to "a", 'ি' to "i", 'ী' to "i", 'ু' to "u",
        'ূ' to "u", 'ৃ' to "ri", 'ে' to "e", 'ৈ' to "oi",
        'ো' to "o", 'ৌ' to "ou"
    )

    private val BN_CONSONANTS = mapOf(
        'ক' to "k", 'খ' to "kh", 'গ' to "g", 'ঘ' to "gh", 'ঙ' to "ng",
        'চ' to "ch", 'ছ' to "chh", 'জ' to "j", 'ঝ' to "jh", 'ঞ' to "n",
        'ট' to "t", 'ঠ' to "th", 'ড' to "d", 'ঢ' to "dh", 'ণ' to "n",
        'ত' to "t", 'থ' to "th", 'দ' to "d", 'ধ' to "dh", 'ন' to "n",
        'প' to "p", 'ফ' to "ph", 'ব' to "b", 'ভ' to "bh", 'ম' to "m",
        'য' to "j", 'র' to "r", 'ল' to "l",
        'শ' to "sh", 'ষ' to "sh", 'স' to "s", 'হ' to "h",
        // Assamese letters
        'ৰ' to "r", 'ৱ' to "w",
        // Precomposed Unicode nukta code points (single BMP chars)
        '\u09DC' to "r", '\u09DD' to "rh", '\u09DF' to "y",
        'ৎ' to "t"
    )

    private const val BN_VIRAMA = '\u09CD'
    private const val BN_NUKTA = '\u09BC'
    private const val BN_ANUSVARA = '\u0982'
    private const val BN_VISARGA = '\u0983'
    private const val BN_CHANDRABINDU = '\u0981'

    private fun romanizeBengali(word: String): String {
        BANGLA_EXCEPTIONS[word]?.let { return it }

        val nfc = Normalizer.normalize(word, Normalizer.Form.NFC)
        val units = ArrayList<IndicUnit>(nfc.length)

        var i = 0
        while (i < nfc.length) {
            val ch = nfc[i]
            val next = nfc.getOrNull(i + 1)

            // Special conjuncts: ক্ষ -> ksh, জ্ঞ -> gg — 3 chars each
            if (ch == 'ক' && next == BN_VIRAMA && nfc.getOrNull(i + 2) == 'ষ') {
                val after = nfc.getOrNull(i + 3)
                when {
                    after == BN_VIRAMA -> {
                        units.add(IndicUnit("ksh", hasExplicitVowel = false, isConsonant = true, inherentVowel = null))
                        i += 4
                    }
                    after != null && after in BN_MATRAS -> {
                        units.add(IndicUnit("ksh" + BN_MATRAS[after]!!, hasExplicitVowel = true, isConsonant = true, inherentVowel = null))
                        i += 4
                    }
                    else -> {
                        units.add(IndicUnit("ksh", hasExplicitVowel = false, isConsonant = true, inherentVowel = "o"))
                        i += 3
                    }
                }
                continue
            }
            if (ch == 'জ' && next == BN_VIRAMA && nfc.getOrNull(i + 2) == 'ঞ') {
                val after = nfc.getOrNull(i + 3)
                when {
                    after == BN_VIRAMA -> {
                        units.add(IndicUnit("gg", hasExplicitVowel = false, isConsonant = true, inherentVowel = null))
                        i += 4
                    }
                    after != null && after in BN_MATRAS -> {
                        units.add(IndicUnit("gg" + BN_MATRAS[after]!!, hasExplicitVowel = true, isConsonant = true, inherentVowel = null))
                        i += 4
                    }
                    else -> {
                        units.add(IndicUnit("gg", hasExplicitVowel = false, isConsonant = true, inherentVowel = "o"))
                        i += 3
                    }
                }
                continue
            }

            if (ch in BN_CONSONANTS) {
                var rom = BN_CONSONANTS[ch]!!
                var advance = 1
                if (nfc.getOrNull(i + 1) == BN_NUKTA) {
                    rom = when (ch) {
                        'ড' -> "r"
                        'ঢ' -> "rh"
                        'য' -> "y"
                        else -> rom
                    }
                    advance = 2
                }

                // খণ্ড-ত (ৎ) has no inherent vowel
                if (ch == 'ৎ') {
                    units.add(IndicUnit("t", hasExplicitVowel = false, isConsonant = true, inherentVowel = null))
                    i += advance
                    continue
                }

                val after = nfc.getOrNull(i + advance)
                when {
                    after == BN_VIRAMA -> {
                        units.add(IndicUnit(rom, hasExplicitVowel = false, isConsonant = true, inherentVowel = null))
                        i += advance + 1
                    }
                    after != null && after in BN_MATRAS -> {
                        units.add(IndicUnit(rom + BN_MATRAS[after]!!, hasExplicitVowel = true, isConsonant = true, inherentVowel = null))
                        i += advance + 1
                    }
                    else -> {
                        units.add(IndicUnit(rom, hasExplicitVowel = false, isConsonant = true, inherentVowel = "o"))
                        i += advance
                    }
                }
                continue
            }

            when {
                ch in BN_INDEP_VOWELS -> units.add(IndicUnit(BN_INDEP_VOWELS[ch]!!, hasExplicitVowel = true, isConsonant = false, inherentVowel = null))
                ch == BN_ANUSVARA -> units.add(IndicUnit("ng", hasExplicitVowel = false, isConsonant = false, inherentVowel = null))
                ch == BN_VISARGA -> units.add(IndicUnit("h", hasExplicitVowel = false, isConsonant = false, inherentVowel = null))
                ch == BN_CHANDRABINDU -> { /* nasalization omitted for clean Banglish */ }
                ch in BN_MATRAS -> units.add(IndicUnit(BN_MATRAS[ch]!!, hasExplicitVowel = true, isConsonant = false, inherentVowel = null))
                else -> if (ch.code < 0x80) units.add(IndicUnit(ch.toString(), hasExplicitVowel = false, isConsonant = false, inherentVowel = null))
            }
            i++
        }

        // Bangla inherent vowel rule: pronounce as 'o' medially, delete at word end
        if (units.size > 1 && units.last().inherentVowel != null) {
            units[units.lastIndex] = units.last().copy(inherentVowel = null)
        }

        return buildString {
            units.forEach { u ->
                append(u.text)
                if (u.inherentVowel != null) append(u.inherentVowel)
            }
        }
    }

    // ------------------------------------------------------------------ A3. Gurmukhi (Punjabi)

    private val GU_INDEP_VOWELS = mapOf(
        'ਅ' to "a", 'ਆ' to "aa", 'ਇ' to "i", 'ਈ' to "ee",
        'ਉ' to "u", 'ਊ' to "oo", 'ਏ' to "e", 'ਐ' to "ai",
        'ਓ' to "o", 'ਔ' to "au"
    )
    private val GU_MATRAS = mapOf(
        'ਾ' to "aa", 'ਿ' to "i", 'ੀ' to "ee", 'ੁ' to "u",
        'ੂ' to "oo", 'ੇ' to "e", 'ੈ' to "ai", 'ੋ' to "o", 'ੌ' to "au"
    )
    private val GU_CONSONANTS = mapOf(
        'ਕ' to "k", 'ਖ' to "kh", 'ਗ' to "g", 'ਘ' to "gh", 'ਙ' to "ng",
        'ਚ' to "ch", 'ਛ' to "chh", 'ਜ' to "j", 'ਝ' to "jh", 'ਞ' to "n",
        'ਟ' to "t", 'ਠ' to "th", 'ਡ' to "d", 'ਢ' to "dh", 'ਣ' to "n",
        'ਤ' to "t", 'ਥ' to "th", 'ਦ' to "d", 'ਧ' to "dh", 'ਨ' to "n",
        'ਪ' to "p", 'ਫ' to "ph", 'ਬ' to "b", 'ਭ' to "bh", 'ਮ' to "m",
        'ਯ' to "y", 'ਰ' to "r", 'ਲ' to "l", 'ਲ਼' to "l", 'ਵ' to "v",
        'ਸ਼' to "sh", 'ਸ' to "s", 'ਹ' to "h",
        'ਖ਼' to "kh", 'ਗ਼' to "gh", 'ਜ਼' to "z", 'ੜ' to "r", 'ਫ਼' to "f"
    )

    private fun romanizeGurmukhi(word: String): String =
        romanizeGenericIndic(
            word = word,
            indepVowels = GU_INDEP_VOWELS,
            matras = GU_MATRAS,
            consonants = GU_CONSONANTS,
            virama = '\u0A4D',
            anusvara = '\u0A70',
            chandrabindu = '\u0A02',
            visarga = '\u0A03',
            inherentVowel = "a",
            dropFinalInherent = true
        )

    // ------------------------------------------------------------------ A4. Gujarati

    private val GJ_INDEP_VOWELS = mapOf(
        'અ' to "a", 'આ' to "aa", 'ઇ' to "i", 'ઈ' to "ee",
        'ઉ' to "u", 'ઊ' to "oo", 'ઋ' to "ri", 'એ' to "e",
        'ઐ' to "ai", 'ઓ' to "o", 'ઔ' to "au"
    )
    private val GJ_MATRAS = mapOf(
        'ા' to "aa", 'િ' to "i", 'ી' to "ee", 'ુ' to "u",
        'ૂ' to "oo", 'ૃ' to "ri", 'ે' to "e", 'ૈ' to "ai",
        'ો' to "o", 'ૌ' to "au"
    )
    private val GJ_CONSONANTS = mapOf(
        'ક' to "k", 'ખ' to "kh", 'ગ' to "g", 'ઘ' to "gh", 'ઙ' to "ng",
        'ચ' to "ch", 'છ' to "chh", 'જ' to "j", 'ઝ' to "jh", 'ઞ' to "n",
        'ટ' to "t", 'ઠ' to "th", 'ડ' to "d", 'ઢ' to "dh", 'ણ' to "n",
        'ત' to "t", 'થ' to "th", 'દ' to "d", 'ધ' to "dh", 'ન' to "n",
        'પ' to "p", 'ફ' to "ph", 'બ' to "b", 'ભ' to "bh", 'મ' to "m",
        'ય' to "y", 'ર' to "r", 'લ' to "l", 'ળ' to "l", 'વ' to "v",
        'શ' to "sh", 'ષ' to "sh", 'સ' to "s", 'હ' to "h"
    )

    private fun romanizeGujarati(word: String): String =
        romanizeGenericIndic(
            word = word,
            indepVowels = GJ_INDEP_VOWELS,
            matras = GJ_MATRAS,
            consonants = GJ_CONSONANTS,
            virama = '\u0ACD',
            anusvara = '\u0A82',
            chandrabindu = '\u0A81',
            visarga = '\u0A83',
            inherentVowel = "a",
            dropFinalInherent = true
        )

    // ------------------------------------------------------------------ A5. Tamil

    private val TA_INDEP_VOWELS = mapOf(
        'அ' to "a", 'ஆ' to "aa", 'இ' to "i", 'ஈ' to "ee",
        'உ' to "u", 'ஊ' to "oo", 'எ' to "e", 'ஏ' to "ee",
        'ஐ' to "ai", 'ஒ' to "o", 'ஓ' to "oo", 'ஔ' to "au"
    )
    private val TA_MATRAS = mapOf(
        'ா' to "aa", 'ி' to "i", 'ீ' to "ee", 'ு' to "u",
        'ூ' to "oo", 'ெ' to "e", 'ே' to "ee", 'ை' to "ai",
        'ொ' to "o", 'ோ' to "oo", 'ௌ' to "au"
    )
    private val TA_CONSONANTS = mapOf(
        'க' to "k", 'ங' to "ng", 'ச' to "ch", 'ஞ' to "ny",
        'ட' to "t", 'ண' to "n", 'த' to "th", 'ந' to "n",
        'ப' to "p", 'ம' to "m", 'ய' to "y", 'ர' to "r",
        'ல' to "l", 'வ' to "v", 'ழ' to "zh", 'ள' to "l",
        'ற' to "r", 'ன' to "n", 'ஜ' to "j", 'ஷ' to "sh",
        'ஸ' to "s", 'ஹ' to "h"
    )

    private fun romanizeTamil(word: String): String =
        romanizeGenericIndic(
            word = word,
            indepVowels = TA_INDEP_VOWELS,
            matras = TA_MATRAS,
            consonants = TA_CONSONANTS,
            virama = '\u0BCD',
            anusvara = '\u0B82',
            chandrabindu = null,
            visarga = '\u0B83',
            inherentVowel = "a",
            dropFinalInherent = false
        )

    // ------------------------------------------------------------------ A6. Telugu

    private val TE_INDEP_VOWELS = mapOf(
        'అ' to "a", 'ఆ' to "aa", 'ఇ' to "i", 'ఈ' to "ee",
        'ఉ' to "u", 'ఊ' to "oo", 'ఋ' to "ri", 'ఎ' to "e",
        'ఏ' to "ee", 'ఐ' to "ai", 'ఒ' to "o", 'ఓ' to "oo", 'ఔ' to "au"
    )
    private val TE_MATRAS = mapOf(
        'ా' to "aa", 'ి' to "i", 'ీ' to "ee", 'ు' to "u",
        'ూ' to "oo", 'ృ' to "ri", 'ె' to "e", 'ే' to "ee",
        'ై' to "ai", 'ొ' to "o", 'ో' to "oo", 'ౌ' to "au"
    )
    private val TE_CONSONANTS = mapOf(
        'క' to "k", 'ఖ' to "kh", 'గ' to "g", 'ఘ' to "gh", 'ఙ' to "ng",
        'చ' to "ch", 'ఛ' to "chh", 'జ' to "j", 'ఝ' to "jh", 'ఞ' to "n",
        'ట' to "t", 'ఠ' to "th", 'డ' to "d", 'ఢ' to "dh", 'ణ' to "n",
        'త' to "t", 'థ' to "th", 'ద' to "d", 'ధ' to "dh", 'న' to "n",
        'ప' to "p", 'ఫ' to "ph", 'బ' to "b", 'భ' to "bh", 'మ' to "m",
        'య' to "y", 'ర' to "r", 'ఱ' to "r", 'ల' to "l", 'ళ' to "l",
        'వ' to "v", 'శ' to "sh", 'ష' to "sh", 'స' to "s", 'హ' to "h"
    )

    private fun romanizeTelugu(word: String): String =
        romanizeGenericIndic(
            word = word,
            indepVowels = TE_INDEP_VOWELS,
            matras = TE_MATRAS,
            consonants = TE_CONSONANTS,
            virama = '\u0C4D',
            anusvara = '\u0C02',
            chandrabindu = '\u0C01',
            visarga = '\u0C03',
            inherentVowel = "a",
            dropFinalInherent = false
        )

    private data class IndicUnit(
        val text: String,
        val hasExplicitVowel: Boolean,
        val isConsonant: Boolean,
        val inherentVowel: String?
    )

    private fun romanizeGenericIndic(
        word: String,
        indepVowels: Map<Char, String>,
        matras: Map<Char, String>,
        consonants: Map<Char, String>,
        virama: Char,
        anusvara: Char?,
        chandrabindu: Char?,
        visarga: Char?,
        inherentVowel: String,
        dropFinalInherent: Boolean
    ): String {
        val nfc = Normalizer.normalize(word, Normalizer.Form.NFC)
        val units = ArrayList<IndicUnit>(nfc.length)
        var i = 0
        while (i < nfc.length) {
            val ch = nfc[i]
            val next = nfc.getOrNull(i + 1)
            when {
                ch in consonants -> {
                    val rom = consonants[ch]!!
                    when {
                        next == virama -> {
                            units.add(IndicUnit(rom, false, true, null))
                            i += 2
                        }
                        next != null && next in matras -> {
                            units.add(IndicUnit(rom + matras[next]!!, true, true, null))
                            i += 2
                        }
                        else -> {
                            units.add(IndicUnit(rom, false, true, inherentVowel))
                            i++
                        }
                    }
                }
                ch in indepVowels -> {
                    units.add(IndicUnit(indepVowels[ch]!!, true, false, null))
                    i++
                }
                ch == anusvara || ch == chandrabindu -> {
                    units.add(IndicUnit("n", false, false, null))
                    i++
                }
                ch == visarga -> {
                    units.add(IndicUnit("h", false, false, null))
                    i++
                }
                ch in matras -> {
                    units.add(IndicUnit(matras[ch]!!, true, false, null))
                    i++
                }
                else -> {
                    if (ch.code < 0x80) units.add(IndicUnit(ch.toString(), false, false, null))
                    i++
                }
            }
        }
        if (dropFinalInherent && units.size > 1 && units.last().inherentVowel != null) {
            units[units.lastIndex] = units.last().copy(inherentVowel = null)
        }
        return buildString {
            units.forEach { u ->
                append(u.text)
                if (u.inherentVowel != null) append(u.inherentVowel)
            }
        }
    }

    // ------------------------------------------------------------------ B. Arabic / Urdu / Persian

    private val ARABIC_MAP = mapOf(
        'ا' to "a", 'أ' to "a", 'إ' to "i", 'آ' to "aa", 'ٱ' to "a",
        'ب' to "b", 'پ' to "p", 'ت' to "t", 'ٹ' to "t", 'ث' to "s",
        'ج' to "j", 'چ' to "ch", 'ح' to "h", 'خ' to "kh",
        'د' to "d", 'ڈ' to "d", 'ذ' to "z", 'ر' to "r", 'ڑ' to "r",
        'ز' to "z", 'ژ' to "zh", 'س' to "s", 'ش' to "sh",
        'ص' to "s", 'ض' to "z", 'ط' to "t", 'ظ' to "z",
        'ع' to "a", 'غ' to "gh", 'ف' to "f", 'ق' to "q",
        'ك' to "k", 'ک' to "k", 'گ' to "g", 'ل' to "l",
        'م' to "m", 'ن' to "n", 'ں' to "n", 'ه' to "h", 'ھ' to "h", 'ہ' to "h",
        'ة' to "a", 'و' to "o", 'ؤ' to "o", 'ي' to "i", 'ی' to "i",
        'ے' to "e", 'ئ' to "y", 'ء' to "",
        // Arabic short vowel diacritics
        '\u064E' to "a", '\u0650' to "i", '\u064F' to "u",
        '\u064B' to "an", '\u064D' to "in", '\u064C' to "un",
        '\u0652' to "", '\u0670' to "a"
    )

    private fun romanizeArabicUrdu(word: String): String {
        val sb = StringBuilder(word.length * 2)
        for (i in word.indices) {
            val ch = word[i]
            if (ch == '\u0651' && sb.isNotEmpty()) { // shadda (gemination)
                sb.append(sb.last())
            } else {
                sb.append(ARABIC_MAP[ch] ?: if (ch.code < 0x80) ch else "")
            }
        }
        return sb.toString()
    }

    // ------------------------------------------------------------------ C. Cyrillic (Russian, etc.)

    private val CYRILLIC_MAP = mapOf(
        'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d",
        'е' to "e", 'ё' to "yo", 'ж' to "zh", 'з' to "z", 'и' to "i",
        'й' to "y", 'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n",
        'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t",
        'у' to "u", 'ф' to "f", 'х' to "kh", 'ц' to "ts", 'ч' to "ch",
        'ш' to "sh", 'щ' to "shch", 'ъ' to "", 'ы' to "y", 'ь' to "",
        'э' to "e", 'ю' to "yu", 'я' to "ya",
        // Ukrainian / Belarusian extensions
        'і' to "i", 'ї' to "yi", 'є' to "ye", 'ґ' to "g", 'ў' to "w"
    )

    private fun romanizeCyrillic(word: String): String = buildString {
        for (ch in word.lowercase(Locale.ROOT)) {
            append(CYRILLIC_MAP[ch] ?: if (ch.code < 0x80) ch else "")
        }
    }

    // ------------------------------------------------------------------ D. Greek

    private val GREEK_MAP = mapOf(
        'α' to "a", 'β' to "v", 'γ' to "g", 'δ' to "d", 'ε' to "e",
        'ζ' to "z", 'η' to "i", 'θ' to "th", 'ι' to "i", 'κ' to "k",
        'λ' to "l", 'μ' to "m", 'ν' to "n", 'ξ' to "x", 'ο' to "o",
        'π' to "p", 'ρ' to "r", 'σ' to "s", 'ς' to "s", 'τ' to "t",
        'υ' to "y", 'φ' to "f", 'χ' to "ch", 'ψ' to "ps", 'ω' to "o"
    )

    private fun romanizeGreek(word: String): String {
        val nfd = Normalizer.normalize(word.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        return buildString {
            for (ch in nfd) {
                if (ch in GREEK_MAP) append(GREEK_MAP[ch])
                else if (ch.code in 0x20..0x7E) append(ch)
            }
        }
    }

    // ------------------------------------------------------------------ E. Thai

    private val THAI_MAP = mapOf(
        'ก' to "k", 'ข' to "kh", 'ฃ' to "kh", 'ค' to "kh", 'ฅ' to "kh", 'ฆ' to "kh",
        'ง' to "ng", 'จ' to "ch", 'ฉ' to "ch", 'ช' to "ch", 'ซ' to "s", 'ฌ' to "ch",
        'ญ' to "y", 'ฎ' to "d", 'ฏ' to "t", 'ฐ' to "th", 'ฑ' to "th", 'ฒ' to "th",
        'ณ' to "n", 'ด' to "d", 'ต' to "t", 'ถ' to "th", 'ท' to "th", 'ธ' to "th",
        'น' to "n", 'บ' to "b", 'ป' to "p", 'ผ' to "ph", 'ฝ' to "f", 'พ' to "ph",
        'ฟ' to "f", 'ภ' to "ph", 'ม' to "m", 'ย' to "y", 'ร' to "r", 'ล' to "l",
        'ว' to "w", 'ศ' to "s", 'ษ' to "s", 'ส' to "s", 'ห' to "h", 'ฬ' to "l",
        'อ' to "o", 'ฮ' to "h",
        // Vowels
        'ะ' to "a", 'ั' to "a", 'า' to "aa", 'ำ' to "am",
        'ิ' to "i", 'ี' to "ee", 'ึ' to "ue", 'ื' to "ue",
        'ุ' to "u", 'ู' to "oo", 'เ' to "e", 'แ' to "ae",
        'โ' to "o", 'ใ' to "ai", 'ไ' to "ai"
    )

    private fun romanizeThai(word: String): String = buildString {
        for (ch in word) {
            append(THAI_MAP[ch] ?: if (ch.code in 0x20..0x7E) ch else "")
        }
    }

    // ------------------------------------------------------------------ F. Korean (Hangul algorithmic decomposition)

    private val HANGUL_INITIALS = arrayOf(
        "g", "kk", "n", "d", "tt", "r", "m", "b", "pp",
        "s", "ss", "", "j", "jj", "ch", "k", "t", "p", "h"
    )
    private val HANGUL_MEDIALS = arrayOf(
        "a", "ae", "ya", "yae", "eo", "e", "yeo", "ye", "o", "wa",
        "wae", "oe", "yo", "u", "wo", "we", "wi", "yu", "eu", "ui", "i"
    )
    private val HANGUL_FINALS = arrayOf(
        "", "k", "k", "k", "n", "n", "n", "t", "l", "l", "m", "l",
        "l", "l", "p", "l", "m", "p", "p", "t", "t", "ng", "t", "t",
        "k", "t", "p", "t"
    )

    private fun romanizeHangul(word: String): String = buildString {
        for (ch in word) {
            val code = ch.code
            if (code in 0xAC00..0xD7A3) {
                val sIndex = code - 0xAC00
                val l = sIndex / 588
                val v = (sIndex % 588) / 28
                val t = sIndex % 28
                append(HANGUL_INITIALS[l])
                append(HANGUL_MEDIALS[v])
                append(HANGUL_FINALS[t])
            } else if (code in 0x20..0x7E) {
                append(ch)
            }
        }
    }

    // ------------------------------------------------------------------ G. Japanese (Hiragana & Katakana Hepburn)

    private val KANA_DIGRAPHS = mapOf(
        "きゃ" to "kya", "きゅ" to "kyu", "きょ" to "kyo",
        "しゃ" to "sha", "しゅ" to "shu", "しょ" to "sho",
        "ちゃ" to "cha", "ちゅ" to "chu", "ちょ" to "cho",
        "にゃ" to "nya", "にゅ" to "nyu", "にょ" to "nyo",
        "ひゃ" to "hya", "ひゅ" to "hyu", "ひょ" to "hyo",
        "みゃ" to "mya", "みゅ" to "myu", "みょ" to "myo",
        "りゃ" to "rya", "りゅ" to "ryu", "りょ" to "ryo",
        "ぎゃ" to "gya", "ぎゅ" to "gyu", "ぎょ" to "gyo",
        "じゃ" to "ja",  "じゅ" to "ju",  "じょ" to "jo",
        "びゃ" to "bya", "びゅ" to "byu", "びょ" to "byo",
        "ぴゃ" to "pya", "ぴゅ" to "pyu", "ぴょ" to "pyo"
    )

    private val KANA_SINGLES = mapOf(
        'あ' to "a",  'い' to "i",   'う' to "u",   'え' to "e",  'お' to "o",
        'か' to "ka", 'き' to "ki",  'く' to "ku",  'け' to "ke", 'こ' to "ko",
        'さ' to "sa", 'し' to "shi", 'す' to "su",  'せ' to "se", 'そ' to "so",
        'た' to "ta", 'ち' to "chi", 'つ' to "tsu", 'て' to "te", 'と' to "to",
        'な' to "na", 'に' to "ni",  'ぬ' to "nu",  'ね' to "ne", 'の' to "no",
        'は' to "ha", 'ひ' to "hi",  'ふ' to "fu",  'へ' to "he", 'ほ' to "ho",
        'ま' to "ma", 'み' to "mi",  'む' to "mu",  'め' to "me", 'も' to "mo",
        'や' to "ya",                'ゆ' to "yu",                'よ' to "yo",
        'ら' to "ra", 'り' to "ri",  'る' to "ru",  'れ' to "re", 'ろ' to "ro",
        'わ' to "wa",                                             'を' to "wo",
        'ん' to "n",
        'が' to "ga", 'ぎ' to "gi",  'ぐ' to "gu",  'げ' to "ge", 'ご' to "go",
        'ざ' to "za", 'じ' to "ji",  'ず' to "zu",  'ぜ' to "ze", 'ぞ' to "zo",
        'だ' to "da", 'ぢ' to "ji",  'づ' to "zu",  'で' to "de", 'ど' to "do",
        'ば' to "ba", 'び' to "bi",  'ぶ' to "bu",  'べ' to "be", 'ぼ' to "bo",
        'ぱ' to "pa", 'ぴ' to "pi",  'ぷ' to "pu",  'ぺ' to "pe", 'ぽ' to "po",
        'ぁ' to "a",  'ぃ' to "i",   'ぅ' to "u",   'ぇ' to "e",  'ぉ' to "o",
        'ゃ' to "ya", 'ゅ' to "yu",  'ょ' to "yo"
    )

    private fun romanizeJapaneseKana(word: String): String {
        // Normalize Katakana (0x30A1..0x30F6) to Hiragana (0x3041..0x3096) for a single lookup table
        val hira = buildString(word.length) {
            for (ch in word) {
                if (ch.code in 0x30A1..0x30F6) append((ch.code - 0x60).toChar())
                else append(ch)
            }
        }
        val sb = StringBuilder(hira.length * 2)
        var i = 0
        var geminateNext = false
        while (i < hira.length) {
            val ch = hira[i]
            if (ch == 'っ') {
                geminateNext = true
                i++
                continue
            }
            if (ch == 'ー' && sb.isNotEmpty()) {
                val last = sb.last()
                if (last in "aeiou") sb.append(last)
                i++
                continue
            }
            val pair = if (i + 1 < hira.length) hira.substring(i, i + 2) else null
            val mapped = if (pair != null && pair in KANA_DIGRAPHS) {
                i += 2
                KANA_DIGRAPHS[pair]!!
            } else {
                i++
                KANA_SINGLES[ch] ?: if (ch.code in 0x20..0x7E) ch.toString() else ""
            }
            if (geminateNext && mapped.isNotEmpty()) {
                sb.append(mapped.first())
                geminateNext = false
            }
            sb.append(mapped)
        }
        return sb.toString()
    }
}
