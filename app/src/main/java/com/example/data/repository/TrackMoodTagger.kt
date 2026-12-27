package com.example.data.repository

import com.example.model.SyncedLyrics
import java.util.Locale

data class TrackAudioFeatureTags(
    val genre: String,
    val tempoBpm: Float, // -1f if unknown
    val energy: Float,   // 0f..1f, -1f if unknown
    val moods: Set<TrackMood>
)

/**
 * Multi-signal mood/energy/tempo tagger.
 *
 * Intentionally does NOT accept the track title, so mood is never guessed from title keywords alone.
 * Uses only real signals: resolved genre, tempo (BPM), energy (0..1), instrumental flag, and lyrics themes.
 */
object TrackMoodTagger {

    private val genericGenres = setOf("", "music", "local", "unknown", "other", "audio")

    private val calmGenres = setOf(
        "ambient", "chill", "chillout", "acoustic", "folk", "lo-fi", "lofi",
        "classical", "jazz", "new age", "singer/songwriter", "bossa nova", "soft rock", "easy listening"
    )
    private val sleepGenres = setOf(
        "ambient", "classical", "new age", "lullaby", "meditation", "sleep", "lo-fi", "lofi"
    )
    private val focusGenres = setOf(
        "classical", "ambient", "lo-fi", "lofi", "instrumental", "soundtrack",
        "jazz", "electronic", "downtempo", "post-rock", "minimal", "new age"
    )
    private val danceGenres = setOf(
        "dance", "edm", "electronic", "house", "disco", "electro", "club",
        "synthpop", "techno", "trance", "afrobeats", "reggaeton", "latin", "eurodance"
    )
    private val workoutGenres = setOf(
        "hip-hop/rap", "hip hop", "rap", "trap", "metal", "hard rock", "punk",
        "edm", "drum & bass", "dubstep", "rock", "alternative rock", "grime", "dance"
    )
    private val partyGenres = setOf(
        "dance", "edm", "pop", "hip-hop/rap", "hip hop", "rap", "reggaeton",
        "afrobeats", "disco", "bollywood", "punjabi", "bhangra", "latin", "club"
    )
    private val cheerUpGenres = setOf(
        "pop", "indie pop", "funk", "disco", "reggae", "afrobeats", "k-pop",
        "soul", "motown", "tropical house", "surf", "ska"
    )

    // Lyrics sentiment lexicons (English + Romanized Hindi + Romanized Bangla + native script)
    private val romanticLyricsWords = setOf(
        // English
        "love", "kiss", "lips", "darling", "sweetheart", "forever", "hold", "arms", "embrace",
        "romance", "romantic", "soulmate", "adore", "cherish", "belong", "together", "heartbeat",
        "tender", "touch", "marry", "valentine", "lover",
        // Romanized Hindi
        "pyaar", "pyar", "ishq", "mohabbat", "muhabbat", "sanam", "humsafar", "chahat", "dilbar",
        "mehboob", "mehbooba", "aashiqui", "dhadkan", "baahon", "sajna", "sajni", "piya", "jaaniya",
        "deewana", "deewani", "saawariya", "heeriye", "ranjha",
        // Romanized Bangla
        "bhalobasha", "valobasha", "bhalobashi", "valobashi", "bhalobasa", "valobasa", "priyo",
        "priya", "hridoy", "hridoye", "tomay", "tomake", "shopno", "sopno", "chumbon", "prem",
        "premer", "bhalolaga", "valolaga", "moner",
        // Native Hindi & Bangla
        "प्यार", "इश्क़", "इश्क", "मोहब्बत", "सनम", "हमसफ़र", "दिलबर",
        "ভালোবাসা", "ভালোবাসি", "প্রেম", "হৃদয়", "স্বপ্ন", "প্রিয়"
    )

    private val sadLyricsWords = setOf(
        // English
        "cry", "crying", "tears", "broken", "heartbreak", "lonely", "alone", "goodbye", "miss",
        "missing", "hurt", "hurts", "pain", "bleed", "empty", "hollow", "grief", "sorrow",
        "regret", "lost", "drowning", "shattered", "fade", "fading", "ache", "aching", "weep",
        // Romanized Hindi
        "dard", "gham", "aansu", "aansoo", "tanhai", "tanha", "akele", "akela", "bewafa", "toot",
        "toota", "bichhadna", "juda", "judai", "alvida", "khoya", "rooth", "adhoori", "adhoora",
        "zakhm", "zakhmi", "rona", "roya", "khamoshi",
        // Romanized Bangla
        "kosto", "koshto", "bedona", "dukkho", "dukho", "kanna", "oshru", "byatha", "betha",
        "biroho", "oviman", "obhiman", "ekla", "eka", "shunno", "sunno", "hariye", "haariye",
        "chhinno", "udash", "nirobota", "dhushor",
        // Native Hindi & Bangla
        "दर्द", "ग़म", "आंसू", "तन्हाई", "जुदाई", "बेवफा", "अकेले",
        "কষ্ট", "বেদনা", "দুঃখ", "কান্না", "অশ্রু", "বিরহ", "অভিমান", "একা"
    )

    private val upbeatLyricsWords = setOf(
        "happy", "smile", "sunshine", "bright", "laugh", "joy", "celebrate", "party", "dance",
        "dancing", "groove", "vibe", "tonight", "hands", "jump", "shine", "freedom", "alright",
        "khushi", "khushiyan", "jashn", "nach", "naach", "hashi", "anondo", "utshob"
    )

    private val tokenRegex = Regex("""[\p{L}']+""")

    fun tag(
        genre: String,
        tempoBpm: Float = -1f,
        energy: Float = -1f,
        lyrics: SyncedLyrics? = null,
        rawLyricsText: String? = null,
        isInstrumental: Boolean = false
    ): TrackAudioFeatureTags {
        val cleanGenre = genre.trim()
        val genreLower = cleanGenre.lowercase(Locale.ROOT)
        val hasRealGenre = genreLower !in genericGenres
        val hasBpm = tempoBpm in 40f..220f
        val effectiveEnergy = when {
            energy in 0f..1f -> energy
            hasRealGenre -> estimateBaselineEnergyFromGenre(genreLower, tempoBpm)
            else -> -1f
        }
        val hasEnergy = effectiveEnergy in 0f..1f
        val instrumental = isInstrumental || lyrics?.instrumental == true

        val lyricsText = when {
            lyrics != null && lyrics.lines.isNotEmpty() -> lyrics.lines.joinToString(" ") { it.text }
            lyrics != null && lyrics.plainText.isNotBlank() -> lyrics.plainText
            !rawLyricsText.isNullOrBlank() -> rawLyricsText
            else -> ""
        }
        val lyricSentiment = analyzeLyricsThemes(lyricsText)

        // If we have ZERO real signals (no genre, no BPM, no energy, no lyrics, not instrumental),
        // return no moods rather than guessing.
        if (!hasRealGenre && !hasBpm && !hasEnergy && !instrumental && lyricSentiment.totalTokens < 8) {
            return TrackAudioFeatureTags(
                genre = if (hasRealGenre) cleanGenre else "",
                tempoBpm = if (hasBpm) tempoBpm else -1f,
                energy = -1f,
                moods = emptySet()
            )
        }

        val moods = linkedSetOf<TrackMood>()

        // 1. Sleep
        if ((instrumental || genreMatches(genreLower, sleepGenres)) &&
            (!hasBpm || tempoBpm <= 85f) &&
            (!hasEnergy || effectiveEnergy <= 0.38f)
        ) {
            moods += TrackMood.SLEEP
        }

        // 2. Calm
        val isCalmTempo = hasBpm && tempoBpm <= 96f
        val isCalmEnergy = hasEnergy && effectiveEnergy <= 0.48f
        if ((isCalmTempo && isCalmEnergy) ||
            (genreMatches(genreLower, calmGenres) && (!hasEnergy || effectiveEnergy <= 0.55f) && (!hasBpm || tempoBpm <= 108f)) ||
            (instrumental && (!hasEnergy || effectiveEnergy <= 0.50f))
        ) {
            moods += TrackMood.CALM
        }

        // 3. Focus
        if ((instrumental && (!hasEnergy || effectiveEnergy <= 0.68f)) ||
            (genreMatches(genreLower, focusGenres) && (!hasEnergy || effectiveEnergy in 0.15f..0.68f) && (!hasBpm || tempoBpm in 60f..128f))
        ) {
            moods += TrackMood.FOCUS
        }

        // 4. Dance
        if ((hasBpm && tempoBpm in 105f..140f && hasEnergy && effectiveEnergy >= 0.62f) ||
            (genreMatches(genreLower, danceGenres) && (!hasEnergy || effectiveEnergy >= 0.52f))
        ) {
            moods += TrackMood.DANCE
        }

        // 5. Workout
        if ((hasBpm && tempoBpm >= 120f && hasEnergy && effectiveEnergy >= 0.72f) ||
            (genreMatches(genreLower, workoutGenres) && hasEnergy && effectiveEnergy >= 0.68f)
        ) {
            moods += TrackMood.WORKOUT
        }

        // 6. Party
        if (((hasBpm && tempoBpm >= 108f) || genreMatches(genreLower, partyGenres)) &&
            hasEnergy && effectiveEnergy >= 0.66f &&
            (genreMatches(genreLower, partyGenres) || lyricSentiment.upbeatHits >= 2)
        ) {
            moods += TrackMood.PARTY
        }

        // 7. Cheer Up
        val notPredominantlySad = lyricSentiment.sadHits < 3 || lyricSentiment.upbeatHits > lyricSentiment.sadHits
        if (notPredominantlySad &&
            ((genreMatches(genreLower, cheerUpGenres) && (!hasEnergy || effectiveEnergy >= 0.52f)) ||
                (hasEnergy && effectiveEnergy in 0.58f..0.90f && hasBpm && tempoBpm in 98f..138f && lyricSentiment.upbeatHits >= 2))
        ) {
            moods += TrackMood.CHEER_UP
        }

        // 8. Romantic (driven by lyrics themes, not title!)
        if (lyricSentiment.romanticHits >= 3 &&
            lyricSentiment.romanticHits >= lyricSentiment.sadHits &&
            (!hasEnergy || effectiveEnergy <= 0.75f)
        ) {
            moods += TrackMood.ROMANTIC
        }

        // 9. Sad (driven by lyrics themes + non-party energy/tempo)
        if (lyricSentiment.sadHits >= 3 &&
            lyricSentiment.sadHits > lyricSentiment.upbeatHits &&
            (!hasEnergy || effectiveEnergy <= 0.65f) &&
            (!hasBpm || tempoBpm <= 118f)
        ) {
            moods += TrackMood.SAD
        }

        return TrackAudioFeatureTags(
            genre = if (hasRealGenre) cleanGenre else "",
            tempoBpm = if (hasBpm) tempoBpm else -1f,
            energy = if (hasEnergy) effectiveEnergy else -1f,
            moods = moods
        )
    }

    /**
     * Converts Deezer's loudness replay gain (dB, typically -14dB for loud high-energy tracks to
     * -3dB for quiet acoustic/classical tracks) combined with BPM into a normalized 0..1 energy score.
     */
    fun estimateEnergyFromGainAndBpm(gainDb: Float?, tempoBpm: Float?): Float {
        val gainComponent = if (gainDb != null && gainDb in -20f..5f) {
            // -13 dB -> ~0.88 energy, -8 dB -> ~0.55 energy, -3 dB -> ~0.22 energy
            ((-gainDb - 1.0f) / 14.0f).coerceIn(0.08f, 0.96f)
        } else {
            -1f
        }
        val bpmComponent = if (tempoBpm != null && tempoBpm in 50f..190f) {
            ((tempoBpm - 55f) / 110f).coerceIn(0.10f, 0.95f)
        } else {
            -1f
        }
        return when {
            gainComponent >= 0f && bpmComponent >= 0f -> (gainComponent * 0.60f + bpmComponent * 0.40f).coerceIn(0.05f, 0.98f)
            gainComponent >= 0f -> gainComponent
            bpmComponent >= 0f -> bpmComponent
            else -> -1f
        }
    }

    private fun estimateBaselineEnergyFromGenre(genreLower: String, tempoBpm: Float): Float {
        val base = when {
            genreMatches(genreLower, sleepGenres) -> 0.24f
            genreMatches(genreLower, calmGenres) -> 0.36f
            genreMatches(genreLower, workoutGenres) -> 0.78f
            genreMatches(genreLower, danceGenres) -> 0.76f
            genreMatches(genreLower, cheerUpGenres) -> 0.64f
            "r&b" in genreLower || "soul" in genreLower -> 0.48f
            "indie" in genreLower -> 0.52f
            "rock" in genreLower -> 0.72f
            else -> -1f
        }
        if (base < 0f) return -1f
        if (tempoBpm in 40f..220f) {
            val bpmFactor = ((tempoBpm - 55f) / 110f).coerceIn(0.10f, 0.95f)
            return (base * 0.65f + bpmFactor * 0.35f).coerceIn(0.05f, 0.98f)
        }
        return base
    }

    private fun genreMatches(genreLower: String, set: Set<String>): Boolean {
        if (genreLower.isBlank()) return false
        return set.any { g -> genreLower == g || genreLower.contains(g) }
    }

    private data class LyricsThemes(
        val totalTokens: Int,
        val romanticHits: Int,
        val sadHits: Int,
        val upbeatHits: Int
    )

    private fun analyzeLyricsThemes(text: String): LyricsThemes {
        if (text.isBlank()) return LyricsThemes(0, 0, 0, 0)
        var total = 0
        var romantic = 0
        var sad = 0
        var upbeat = 0
        tokenRegex.findAll(text.lowercase(Locale.ROOT)).forEach { m ->
            val tok = m.value
            if (tok.length < 2) return@forEach
            total++
            if (tok in romanticLyricsWords) romantic++
            if (tok in sadLyricsWords) sad++
            if (tok in upbeatLyricsWords) upbeat++
        }
        return LyricsThemes(total, romantic, sad, upbeat)
    }
}
