package com.example.data.repository

import com.example.model.LanguageClassification
import com.example.model.LanguageSource
import com.example.model.SyncedLyrics
import com.example.model.Track
import com.example.model.TrackLanguage
import java.util.Locale

/**
 * Pluggable Priority-5 hook for audio-based language detection (e.g., on-device Whisper/ONNX or
 * cloud LID). Defaults to [NoOpAudioLanguageDetector] so Priorities 1-4 run at zero cost.
 */
fun interface AudioLanguageDetector {
    suspend fun detect(track: Track): LanguageClassification?
}

object NoOpAudioLanguageDetector : AudioLanguageDetector {
    override suspend fun detect(track: Track): LanguageClassification? = null
}

/**
 * Accurate, deterministic per-track language classifier.
 *
 * Strict priority order:
 * 1. Manual correction by admin or user ([LanguageSource.MANUAL])
 * 2. Trusted metadata from source/API/ID3 ([LanguageSource.SOURCE_METADATA])
 * 3. Lyrics language — native script, instrumental flag, or Latin-script stopword/lexicon model
 *    handling romanized Hindi/Bangla and mixed-language songs by main sung language ([LanguageSource.LYRICS])
 * 4. Script of title/album (Bengali or Devanagari). Latin script NEVER implies English ([LanguageSource.SCRIPT])
 * 5. Optional audio-based LID hook ([LanguageSource.AUDIO])
 *
 * Hard rules:
 * - NEVER assigns language from artist name alone (multilingual artists like Arijit Singh or
 *   Shreya Ghoshal sing in several languages).
 * - Low-confidence or conflicting tracks return [TrackLanguage.UNKNOWN] and are excluded from all
 *   language playlists.
 */
object TrackLanguageClassifier {

    const val MIN_CONFIDENT_THRESHOLD: Float = LanguageClassification.DEFAULT_MIN_CONFIDENCE

    private val lrcTimestampRegex = Regex("""\[\d{1,2}:\d{2}(?:[.:]\d{1,3})?\]""")
    private val sectionHeaderRegex = Regex("""\[[^\]]*\]|\((?:x\d+|repeat|chorus|verse|bridge|intro|outro|hook|pre-chorus)[^)]*\)""", RegexOption.IGNORE_CASE)
    private val instrumentalTitleRegex = Regex("""(?:^|[\s(\[-])(?:instrumental|karaoke|minus\s*one|backing\s*track)(?:$|[\s)\]-])""", RegexOption.IGNORE_CASE)
    private val latinWordRegex = Regex("""[a-z]+(?:'[a-z]+)?""")

    // Vocal fillers ignored during Latin-script lyrics scoring
    private val vocalFillers = setOf(
        "oh", "ooh", "oooh", "ah", "aah", "aaah", "eh", "uh", "uhh", "mm", "mmm", "hmm", "hmmm",
        "la", "laa", "na", "naa", "da", "daa", "ha", "haa", "hey", "yeah", "yea", "yo", "woah",
        "whoa", "ayy", "aye", "ey", "oo", "uu", "shh", "ra", "pa", "ba", "ma", "ya"
    )

    // High-precision, non-overlapping English stopwords & core lyric vocabulary
    private val englishWords = setOf(
        "the", "and", "you", "that", "was", "for", "are", "with", "his", "they", "this", "have",
        "from", "not", "but", "what", "your", "when", "can", "there", "their", "will", "would",
        "about", "which", "could", "into", "just", "like", "over", "also", "back", "after", "know",
        "only", "think", "because", "never", "always", "heart", "love", "night", "baby", "tonight",
        "don't", "can't", "won't", "i'm", "you're", "we're", "they're", "it's", "that's", "ain't",
        "didn't", "doesn't", "couldn't", "wouldn't", "shouldn't", "haven't", "isn't", "aren't",
        "wasn't", "weren't", "i've", "you've", "we've", "i'll", "you'll", "we'll", "she's", "he's",
        "let's", "there's", "what's", "who's", "gonna", "wanna", "gotta", "kinda", "outta",
        "through", "before", "where", "every", "still", "feel", "feeling", "away", "down", "around",
        "right", "left", "nothing", "something", "everything", "someone", "anyone", "everyone",
        "without", "under", "again", "eyes", "hands", "time", "life", "world", "dream", "dreams",
        "light", "dark", "fire", "rain", "hold", "stay", "leave", "wait", "come", "take", "give",
        "make", "want", "need", "miss", "falling", "broken", "breath", "forever", "together",
        "myself", "yourself", "himself", "herself", "ourselves", "been", "were", "being", "should",
        "might", "must", "shall", "here", "then", "than", "them", "these", "those", "very", "much",
        "more", "most", "some", "such", "even", "ever", "never", "while", "until", "since", "though",
        "although", "between", "against", "during", "behind", "beyond", "above", "below", "inside",
        "outside", "along", "across", "toward", "towards", "upon", "onto", "within", "else", "both",
        "each", "either", "neither", "another", "other", "others", "own", "same", "different",
        "little", "long", "great", "good", "better", "best", "cold", "warm", "wild", "free", "true",
        "real", "deep", "high", "low", "fast", "slow", "hard", "soft", "sweet", "alone", "alive",
        "dead", "gone", "lost", "found", "blind", "quiet", "loud", "bright", "lonely", "sorry",
        "happy", "crazy", "ready", "tired", "afraid", "scared", "strong", "weak", "young", "old",
        "beautiful", "wonderful", "remember", "forget", "forgive", "believe", "promise", "whisper",
        "scream", "dance", "dancing", "sing", "singing", "cry", "crying", "smile", "laugh", "sleep",
        "wake", "waking", "run", "running", "walk", "walking", "fly", "flying", "fall", "burn",
        "burning", "shine", "shining", "bleed", "breathe", "touch", "kiss", "hurt", "heal", "save",
        "lose", "keep", "tell", "told", "said", "says", "hear", "heard", "listen", "look", "looking",
        "watch", "watching", "see", "seen", "saw", "show", "turn", "turning", "stop", "start",
        "play", "playing", "fight", "fighting", "hide", "hiding", "try", "trying", "tried", "know",
        "knew", "known", "thought", "felt", "kept", "held", "stood", "gave", "took", "made", "came",
        "went", "gone", "done", "mind", "soul", "body", "skin", "blood", "bones", "tears", "voice",
        "words", "truth", "lies", "pain", "fear", "hope", "faith", "grace", "peace", "home", "road",
        "street", "city", "sky", "stars", "moon", "sun", "ocean", "waves", "wind", "shadow", "shadows",
        "ghost", "angel", "heaven", "hell", "kiss", "lips", "arms", "head", "face", "name", "place",
        "space", "moment", "memory", "memories", "story", "song", "music", "summer", "winter",
        "morning", "midnight", "yesterday", "tomorrow", "today", "always", "maybe", "please", "thank"
    )

    // High-precision Romanized Hindi stopwords & core lyric vocabulary (excludes English collisions)
    private val romanizedHindiWords = setOf(
        "hai", "hain", "nahi", "nahin", "mein", "tum", "tumhe", "tumhein", "tumhara", "tumhari",
        "tumhare", "tumse", "tumko", "tera", "teri", "tere", "mera", "meri", "mere", "hum", "humein",
        "hume", "hamara", "hamari", "hamare", "humse", "aap", "aapka", "aapki", "kya", "kyun", "kyon",
        "kyunki", "kaise", "kaisa", "kaisi", "kahan", "kahaan", "kab", "jab", "tab", "agar", "magar",
        "lekin", "phir", "fir", "abhi", "yeh", "woh", "unka", "unki", "unke", "uska", "uski", "uske",
        "iska", "iski", "iske", "dil", "pyaar", "pyar", "ishq", "mohabbat", "muhabbat", "zindagi",
        "jindagi", "duniya", "duniyaa", "khuda", "rab", "rabba", "jaan", "jaana", "jaane", "saath",
        "sath", "baat", "baatein", "raat", "raatein", "aankhein", "aankhon", "aankh", "sapne", "sapna",
        "khwab", "khwaab", "yaad", "yaadein", "yaadon", "dard", "gham", "khushi", "khushiyan",
        "humsafar", "sanam", "diwana", "deewana", "deewani", "chahat", "chaahat", "bewafa", "intezar",
        "intezaar", "dhadkan", "dhadkanein", "saansein", "saans", "lamhe", "lamha", "pal", "waqt",
        "raaste", "raasta", "manzil", "chalte", "chalna", "rehna", "rehta", "rehti", "jeena", "jeete",
        "marna", "milna", "miley", "mile", "bichhadna", "bolna", "sunna", "dekhna", "chahta", "chahti",
        "chahte", "hoon", "tha", "thi", "hota", "hoti", "hote", "karo", "karta", "karti", "karte",
        "kiya", "kiye", "liye", "bina", "sirf", "bas", "sab", "sabse", "kuch", "kuchh", "koi", "har",
        "bahut", "bohot", "zyada", "thoda", "thodi", "dheere", "paas", "aaja", "aajao", "chala",
        "chali", "gaya", "gayi", "gaye", "aaya", "aayi", "aaye", "lagta", "lagti", "lagte", "mujhe",
        "mujhko", "tujhe", "tujhko", "tujhse", "mujhse", "tujhme", "mujhme", "apna", "apni", "apne",
        "khud", "yahan", "yahaan", "wahan", "wahaan", "jahan", "jahaan", "saari", "saara", "saare",
        "bhool", "bhula", "toot", "toota", "toote", "rooth", "chhod", "chhoda", "thaam", "haath",
        "haathon", "baahon", "nazar", "nazrein", "nazron", "chehra", "muskaan", "aansu", "aansoo",
        "baarish", "barish", "mausam", "hawa", "hawayein", "chaand", "chandni", "taare", "suraj",
        "subah", "shaam", "khamoshi", "khamosh", "tanhai", "tanha", "akele", "akela", "aur", "bhi",
        "toh", "mat", "aaj", "yaar", "yaara", "yaari", "dost", "dosti", "zara", "jara", "sajna",
        "sajni", "piya", "jiya", "mahiya", "mahia", "soniye", "heeriye", "ranjha", "kesariya",
        "channa", "mereya", "kudiye", "tere", "mere", "tu", "tujh", "mujh", "humne", "tumne",
        "maine", "usne", "isne", "unhone", "kisi", "kisiko", "sabko", "sabhi", "kahani", "suno",
        "zubani", "adhoori", "adhoora", "poora", "poori", "sukoon", "junoon", "fitoor", "noor",
        "rooh", "bandeya", "maula", "khoya", "khoyi", "khoye", "paya", "payi", "chahun", "chahoon",
        "maangu", "maangoon", "duaa", "dua", "ibadat", "inayat", "qismat", "kismat", "taqdeer",
        "lakeerein", "darmiyaan", "darmiyan", "faasle", "faasla", "qareeb", "kareeb", "bharosa",
        "vaada", "waada", "kasam", "shikwa", "gila", "mohobbat", "aashiqui", "aashiq", "mehboob",
        "mehbooba", "dilbar", "jaaniya", "hania", "dholna", "bairiya", "saawariya", "banjara"
    )

    // High-precision Romanized Bangla stopwords & core lyric vocabulary (excludes English & Hindi collisions)
    private val romanizedBanglaWords = setOf(
        "ami", "tumi", "tui", "apni", "amra", "tomra", "amar", "tomar", "tor", "tader", "amader",
        "tomader", "amake", "tomake", "toke", "amaye", "tomaye", "tomae", "amae", "shey", "shei",
        "eta", "ota", "kono", "kichu", "shob", "shobai", "sobai", "keu", "keno", "kemon", "kothay",
        "kothai", "kokhon", "jokhon", "tokhon", "jodi", "tobe", "kintu", "ebong", "othoba", "noi",
        "noy", "hoye", "hoy", "hobe", "holo", "chilo", "chhilo", "ache", "achhe", "nei", "nai",
        "thake", "thakbe", "thako", "thaki", "kore", "kori", "koro", "korbo", "korchi", "korchhi",
        "bolbo", "bolo", "bole", "bolchi", "bolchhi", "dekhe", "dekhi", "dekho", "dekhbo", "dekhchi",
        "jani", "jano", "jane", "janina", "bujhi", "bujho", "bojhena", "bujhena", "bojho", "bujhina",
        "chai", "chao", "chay", "pari", "paro", "pare", "parina", "bhalobasha", "valobasha",
        "bhalobashi", "valobashi", "bhalobasa", "valobasa", "bhalo", "valo", "mone", "moner", "hridoy",
        "hridoye", "prithibi", "prithibir", "akash", "akashe", "akasher", "megh", "meghe", "brishti",
        "bristi", "batash", "batashe", "poth", "pothe", "pother", "ghor", "ghore", "chokh", "chokhe",
        "chokher", "haate", "shopno", "sopno", "swapno", "smriti", "sriti", "kotha", "kothao", "gaan",
        "gaane", "gulo", "guli", "shudhu", "sudhu", "ekhon", "ekhono", "ekta", "ekti", "ekla", "eka",
        "shesh", "sesh", "shuru", "suru", "shokal", "sokal", "bikel", "shondha", "sondha", "ondhokar",
        "alo", "alor", "chaya", "oviman", "obhiman", "abhimane", "bedona", "koshto", "kosto", "shukh",
        "sukh", "dukkho", "dukho", "hashi", "kanna", "chole", "cholo", "geche", "gechhe", "elo",
        "ashe", "ashbe", "ashena", "eso", "esho", "dako", "dake", "phire", "rekhe", "rakho", "rakhi",
        "boshe", "dariye", "haariye", "hariye", "khuji", "khuje", "pabo", "peye", "pawa", "debo",
        "diye", "diyo", "niye", "niyo", "tule", "fele", "phele", "bhule", "vule", "bhabo", "vabo",
        "bhabi", "vabi", "bhabna", "vabna", "bondhu", "priyo", "tomay", "amay", "shathe", "sathe",
        "pashe", "pase", "kache", "kachhe", "dure", "doore", "majhe", "bhitore", "vitore", "baire",
        "opore", "niche", "charidike", "tomari", "amari", "ekbar", "abar", "aabar", "barbar",
        "protidin", "chirodin", "jibon", "jibone", "jiboner", "moron", "milon", "biroho", "boruna",
        "pagol", "boka", "shona", "pakhi", "nodi", "nodir", "phul", "pata", "gach", "tarar", "surjo",
        "shomoy", "somoy", "muhurto", "odhora", "ojanay", "ojana", "chena", "ochena", "shobdo",
        "nishobdo", "nirobota", "nirob", "chupchap", "chup", "chokh", "oshru", "byatha", "betha",
        "bhalolaga", "valolaga", "bhalolage", "valolage", "lagche", "lagchhe", "hochhe", "hoche",
        "jacche", "jache", "aschi", "ashchi", "jabo", "jabi", "jabe", "jao", "jay", "jaay", "eshe",
        "ese", "giye", "hote", "korte", "bolte", "dekhte", "thakte", "bhulte", "chinte", "jante",
        "parbo", "parbe", "parbi", "hoyto", "hoito", "bohudur", "kachei", "ekhanei", "okhane",
        "shekhane", "jekhane", "tokhoni", "ekhoni", "aajo", "ajo", "kal", "porer", "ager", "notun",
        "purono", "sundor", "shundor", "mishti", "misti", "snigdho", "shanto", "santo", "udash",
        "udashi", "elomele", "elomelo", "chhinno", "bhinno", "purno", "shunno", "sunno", "dhushor",
        "rongin", "rong", "neel", "lal", "shada", "kalo", "shobuj", "holud", "golapi"
    )

    // Common non-English Latin-script languages (Spanish, French, Portuguese, German, Italian, Indonesian)
    private val otherLatinWords = setOf(
        // Spanish / Portuguese
        "que", "los", "las", "por", "para", "una", "unos", "unas", "con", "pero", "como", "todo",
        "toda", "todos", "nada", "siempre", "nunca", "corazon", "corazón", "amor", "estoy", "estas",
        "estás", "eres", "quiero", "quieres", "puedo", "tengo", "tienes", "cuando", "donde", "dónde",
        "porque", "quien", "quién", "noche", "vida", "mundo", "tiempo", "ojos", "manos", "contigo",
        "conmigo", "sin", "mas", "más", "tambien", "también", "aqui", "aquí", "ahora", "despues",
        "você", "voce", "não", "nao", "comigo", "contigo", "saudade", "coração", "coracao", "meu",
        "minha", "seus", "suas", "tudo", "muito", "agora", "então", "entao",
        // French
        "je", "nous", "vous", "avec", "dans", "pour", "mais", "c'est", "j'ai", "qu'on", "qu'il",
        "mon", "ton", "son", "mes", "tes", "ses", "une", "des", "les", "est", "sont", "suis", "pas",
        "plus", "toujours", "jamais", "coeur", "cœur", "nuit", "jour", "rien", "tout", "tous",
        // German
        "ich", "und", "nicht", "das", "ist", "ein", "eine", "einen", "wir", "ihr", "sie", "aber",
        "oder", "wenn", "weil", "dass", "mich", "dich", "sich", "mein", "dein", "sein", "liebe",
        "nacht", "herz", "zeit", "welt", "immer", "wieder", "schon", "noch", "nur", "doch",
        // Italian
        "che", "non", "per", "con", "una", "sono", "sei", "siamo", "mio", "mia", "tuo", "tua",
        "cuore", "notte", "sempre", "mai", "tutto", "niente", "amore", "quando", "dove", "perché",
        // Indonesian / Malay
        "yang", "dan", "tidak", "aku", "kamu", "kita", "mereka", "untuk", "dengan", "dari", "pada",
        "dalam", "akan", "sudah", "belum", "bisa", "hanya", "cinta", "hati", "rindu", "malam"
    )

    /**
     * Synchronous classification covering Priorities 1-4.
     * Use [classifySuspend] when Priority 5 (audio LID hook) is also desired.
     */
    fun classify(
        track: Track,
        manualOverride: TrackLanguage? = null,
        sourceMetadataLanguage: String? = null,
        lyrics: SyncedLyrics? = null,
        rawLyricsText: String? = null
    ): LanguageClassification {
        // Priority 1: Manual correction by user or admin
        if (manualOverride != null) {
            return LanguageClassification(
                language = manualOverride,
                confidence = 1.0f,
                source = LanguageSource.MANUAL,
                reason = "Manual override (${manualOverride.displayName})"
            )
        }

        // Priority 2: Trusted metadata from source/API/ID3
        parseTrustedSourceMetadata(sourceMetadataLanguage)?.let { return it }

        // Priority 3: Lyrics language (instrumental flag, native script, or Latin-script lexicon)
        if (lyrics?.instrumental == true) {
            return LanguageClassification(
                language = TrackLanguage.INSTRUMENTAL,
                confidence = 0.95f,
                source = LanguageSource.LYRICS,
                reason = "Lyrics provider marked track as instrumental"
            )
        }

        val combinedLyrics = buildLyricsText(lyrics, rawLyricsText)
        if (combinedLyrics.isNotBlank()) {
            val lyricsResult = classifyLyricsText(combinedLyrics)
            if (lyricsResult.language != TrackLanguage.UNKNOWN) {
                return lyricsResult
            }
            // Lyrics existed but were ambiguous/conflicting -> do NOT override with weaker heuristics
            // unless title/album has an unambiguous native script.
            classifyTitleAlbumScript(track)?.let { return it }
            return lyricsResult
        }

        // Priority 4: Script of title / album (NEVER artist name, NEVER Latin -> English)
        classifyTitleAlbumScript(track)?.let { return it }

        // Explicit instrumental marker in title/album when no sung lyrics exist
        if (instrumentalTitleRegex.containsMatchIn("${track.title} ${track.album}")) {
            return LanguageClassification(
                language = TrackLanguage.INSTRUMENTAL,
                confidence = 0.85f,
                source = LanguageSource.SOURCE_METADATA,
                reason = "Instrumental marker in title/album"
            )
        }

        return LanguageClassification(
            language = TrackLanguage.UNKNOWN,
            confidence = 0f,
            source = LanguageSource.NONE,
            reason = "No lyrics or non-Latin script; Latin script does not imply English"
        )
    }

    /**
     * Full classification covering Priorities 1-5 (including optional [audioDetector] hook).
     */
    suspend fun classifySuspend(
        track: Track,
        manualOverride: TrackLanguage? = null,
        sourceMetadataLanguage: String? = null,
        lyrics: SyncedLyrics? = null,
        rawLyricsText: String? = null,
        audioDetector: AudioLanguageDetector = NoOpAudioLanguageDetector
    ): LanguageClassification {
        val base = classify(
            track = track,
            manualOverride = manualOverride,
            sourceMetadataLanguage = sourceMetadataLanguage,
            lyrics = lyrics,
            rawLyricsText = rawLyricsText
        )
        if (base.language != TrackLanguage.UNKNOWN && base.confidence >= MIN_CONFIDENT_THRESHOLD) {
            return base
        }
        val audioResult = runCatching { audioDetector.detect(track) }.getOrNull()
        if (audioResult != null &&
            audioResult.language != TrackLanguage.UNKNOWN &&
            audioResult.confidence >= MIN_CONFIDENT_THRESHOLD
        ) {
            return audioResult.copy(source = LanguageSource.AUDIO)
        }
        return base
    }

    /**
     * Hard filter check for language playlists.
     * Never accepts [TrackLanguage.UNKNOWN], low-confidence tracks, or other languages.
     */
    fun matchesLanguageHardFilter(
        classification: LanguageClassification,
        targetLanguage: TrackLanguage,
        minConfidence: Float = MIN_CONFIDENT_THRESHOLD
    ): Boolean {
        return classification.isConfidentFor(targetLanguage, minConfidence)
    }

    private fun parseTrustedSourceMetadata(raw: String?): LanguageClassification? {
        val clean = raw?.trim().orEmpty()
        if (clean.isEmpty()) return null
        val lower = clean.lowercase(Locale.ROOT)
        // Ignore generic/non-language tags
        if (lower in setOf("music", "unknown", "local", "und", "none", "null", "n/a", "various")) {
            return null
        }
        val parsed = TrackLanguage.fromCode(lower)
        if (parsed == TrackLanguage.UNKNOWN) return null
        return LanguageClassification(
            language = parsed,
            confidence = 0.95f,
            source = LanguageSource.SOURCE_METADATA,
            reason = "Trusted source metadata ($clean)"
        )
    }

    private fun buildLyricsText(lyrics: SyncedLyrics?, rawLyricsText: String?): String {
        val raw = when {
            lyrics != null && lyrics.lines.isNotEmpty() -> lyrics.lines.joinToString("\n") { it.text }
            lyrics != null && lyrics.plainText.isNotBlank() -> lyrics.plainText
            !rawLyricsText.isNullOrBlank() -> rawLyricsText
            else -> ""
        }
        if (raw.isBlank()) return ""
        return raw
            .replace(lrcTimestampRegex, " ")
            .replace(sectionHeaderRegex, " ")
            .trim()
    }

    /**
     * Priority 3: Classifies lyrics text by native script dominance first, then by
     * Latin-script stopword/vocabulary distribution (supporting romanized Hindi & Bangla and
     * mixed-language songs decided by the main sung language).
     */
    internal fun classifyLyricsText(cleanedLyrics: String): LanguageClassification {
        val scriptCounts = countScripts(cleanedLyrics)
        val totalAlpha = scriptCounts.totalAlphabetic
        if (totalAlpha < 12) {
            return LanguageClassification(
                language = TrackLanguage.UNKNOWN,
                confidence = 0f,
                source = LanguageSource.NONE,
                reason = "Lyrics too short ($totalAlpha alphabetic chars)"
            )
        }

        // Check non-Latin script dominance (handles native Bangla/Hindi/Other + mixed with English)
        val nonLatinTotal = scriptCounts.bengali + scriptCounts.devanagari + scriptCounts.otherNonLatin
        if (nonLatinTotal >= 15) {
            val bengaliShare = scriptCounts.bengali.toFloat() / totalAlpha.toFloat()
            val devanagariShare = scriptCounts.devanagari.toFloat() / totalAlpha.toFloat()
            val otherShare = scriptCounts.otherNonLatin.toFloat() / totalAlpha.toFloat()
            val latinShare = scriptCounts.latin.toFloat() / totalAlpha.toFloat()

            // Main sung language check: require >= 55% of all alphabetic characters
            if (bengaliShare >= 0.55f && scriptCounts.bengali >= scriptCounts.devanagari * 2) {
                val conf = (0.76f + 0.22f * ((bengaliShare - 0.55f) / 0.45f)).coerceIn(0.76f, 0.98f)
                return LanguageClassification(
                    language = TrackLanguage.BANGLA,
                    confidence = conf,
                    source = LanguageSource.LYRICS,
                    reason = "Bengali script in lyrics (${(bengaliShare * 100).toInt()}%)"
                )
            }
            if (devanagariShare >= 0.55f && scriptCounts.devanagari >= scriptCounts.bengali * 2) {
                val conf = (0.76f + 0.22f * ((devanagariShare - 0.55f) / 0.45f)).coerceIn(0.76f, 0.98f)
                return LanguageClassification(
                    language = TrackLanguage.HINDI,
                    confidence = conf,
                    source = LanguageSource.LYRICS,
                    reason = "Devanagari script in lyrics (${(devanagariShare * 100).toInt()}%)"
                )
            }
            if (otherShare >= 0.55f) {
                val conf = (0.76f + 0.20f * ((otherShare - 0.55f) / 0.45f)).coerceIn(0.76f, 0.96f)
                return LanguageClassification(
                    language = TrackLanguage.OTHER,
                    confidence = conf,
                    source = LanguageSource.LYRICS,
                    reason = "Non-Latin script in lyrics (${(otherShare * 100).toInt()}%)"
                )
            }
            // Mixed native + Latin where Latin is clearly dominant (>= 65%) -> fall through to Latin scorer
            if (latinShare < 0.65f) {
                return LanguageClassification(
                    language = TrackLanguage.UNKNOWN,
                    confidence = maxOf(bengaliShare, devanagariShare, otherShare, latinShare),
                    source = LanguageSource.LYRICS,
                    reason = "Conflicting mixed scripts in lyrics"
                )
            }
        }

        // Latin-script lyrics classification (English vs Romanized Hindi vs Romanized Bangla vs Other)
        val tokens = latinWordRegex.findAll(cleanedLyrics.lowercase(Locale.ROOT))
            .map { it.value }
            .filter { it.length >= 2 && it !in vocalFillers }
            .toList()

        if (tokens.size < 8) {
            return LanguageClassification(
                language = TrackLanguage.UNKNOWN,
                confidence = 0f,
                source = LanguageSource.NONE,
                reason = "Too few lyric tokens (${tokens.size})"
            )
        }

        var enHits = 0
        var hiHits = 0
        var bnHits = 0
        var otherHits = 0

        for (tok in tokens) {
            if (tok in englishWords) enHits++
            if (tok in romanizedHindiWords) hiHits++
            if (tok in romanizedBanglaWords) bnHits++
            if (tok in otherLatinWords) otherHits++
        }

        val scores = listOf(
            TrackLanguage.ENGLISH to enHits,
            TrackLanguage.HINDI to hiHits,
            TrackLanguage.BANGLA to bnHits,
            TrackLanguage.OTHER to otherHits
        ).sortedByDescending { it.second }

        val (topLang, topHits) = scores[0]
        val (runnerLang, runnerHits) = scores[1]
        val totalHits = enHits + hiHits + bnHits + otherHits

        val minHitsRequired = if (tokens.size < 16) 3 else 4
        if (topHits < minHitsRequired || totalHits == 0) {
            return LanguageClassification(
                language = TrackLanguage.UNKNOWN,
                confidence = 0.25f,
                source = LanguageSource.LYRICS,
                reason = "Low lexicon coverage in Latin lyrics (top=$topHits/${tokens.size})"
            )
        }

        val dominance = topHits.toFloat() / totalHits.toFloat()
        val coverage = topHits.toFloat() / tokens.size.toFloat()
        val marginRatio = if (runnerHits == 0) Float.MAX_VALUE else topHits.toFloat() / runnerHits.toFloat()

        // Require clear main sung language (>= 60% of matched language tokens AND >= 1.5x runner-up)
        if (dominance < 0.60f || marginRatio < 1.5f) {
            return LanguageClassification(
                language = TrackLanguage.UNKNOWN,
                confidence = (dominance * 0.65f).coerceIn(0.2f, 0.64f),
                source = LanguageSource.LYRICS,
                reason = "Conflicting Latin lyrics ($topLang=$topHits vs $runnerLang=$runnerHits)"
            )
        }

        // Guard against unrecognized Latin languages with only a handful of stray matches
        val minCoverage = if (topLang == TrackLanguage.ENGLISH) 0.22f else 0.14f
        if (coverage < minCoverage) {
            return LanguageClassification(
                language = TrackLanguage.UNKNOWN,
                confidence = (coverage * 2f).coerceIn(0.1f, 0.55f),
                source = LanguageSource.LYRICS,
                reason = "Low token coverage for ${topLang.displayName} (${(coverage * 100).toInt()}%)"
            )
        }

        val sampleBoost = (topHits.coerceAtMost(20) / 20f) * 0.12f
        val dominanceBoost = ((dominance - 0.60f) / 0.40f).coerceIn(0f, 1f) * 0.18f
        val confidence = (0.70f + sampleBoost + dominanceBoost).coerceIn(0.70f, 0.97f)

        return LanguageClassification(
            language = topLang,
            confidence = confidence,
            source = LanguageSource.LYRICS,
            reason = "Lyrics language (${topLang.displayName}: $topHits hits, ${(dominance * 100).toInt()}% share)"
        )
    }

    /**
     * Priority 4: Script of title and album ONLY.
     * Explicitly ignores [Track.artist] and NEVER classifies Latin script as English.
     */
    private fun classifyTitleAlbumScript(track: Track): LanguageClassification? {
        val text = "${track.title} ${track.album}".trim()
        if (text.isEmpty()) return null
        val counts = countScripts(text)
        val nonLatin = counts.bengali + counts.devanagari + counts.otherNonLatin
        if (nonLatin < 2) return null

        // Check for conflicting non-Latin scripts in title/album
        val nonZeroScripts = listOf(counts.bengali, counts.devanagari, counts.otherNonLatin).count { it >= 2 }
        if (nonZeroScripts > 1) {
            val sorted = listOf(
                TrackLanguage.BANGLA to counts.bengali,
                TrackLanguage.HINDI to counts.devanagari,
                TrackLanguage.OTHER to counts.otherNonLatin
            ).sortedByDescending { it.second }
            if (sorted[0].second < sorted[1].second * 2) {
                return LanguageClassification(
                    language = TrackLanguage.UNKNOWN,
                    confidence = 0.4f,
                    source = LanguageSource.SCRIPT,
                    reason = "Conflicting scripts in title/album"
                )
            }
        }

        return when {
            counts.bengali >= 2 && counts.bengali >= counts.devanagari && counts.bengali >= counts.otherNonLatin ->
                LanguageClassification(
                    language = TrackLanguage.BANGLA,
                    confidence = 0.90f,
                    source = LanguageSource.SCRIPT,
                    reason = "Bengali script in title/album"
                )
            counts.devanagari >= 2 && counts.devanagari >= counts.bengali && counts.devanagari >= counts.otherNonLatin ->
                LanguageClassification(
                    language = TrackLanguage.HINDI,
                    confidence = 0.90f,
                    source = LanguageSource.SCRIPT,
                    reason = "Devanagari script in title/album"
                )
            counts.otherNonLatin >= 2 ->
                LanguageClassification(
                    language = TrackLanguage.OTHER,
                    confidence = 0.85f,
                    source = LanguageSource.SCRIPT,
                    reason = "Non-Latin script in title/album"
                )
            else -> null
        }
    }

    private data class ScriptCounts(
        val latin: Int,
        val bengali: Int,
        val devanagari: Int,
        val otherNonLatin: Int
    ) {
        val totalAlphabetic: Int get() = latin + bengali + devanagari + otherNonLatin
    }

    private fun countScripts(text: String): ScriptCounts {
        var latin = 0
        var bengali = 0
        var devanagari = 0
        var other = 0
        for (ch in text) {
            when {
                ch in 'A'..'Z' || ch in 'a'..'z' || ch in '\u00C0'..'\u024F' -> latin++
                ch in '\u0980'..'\u09FF' -> bengali++
                ch in '\u0900'..'\u097F' -> devanagari++
                ch in '\u0A00'..'\u0D7F' || // Gurmukhi, Gujarati, Oriya, Tamil, Telugu, Kannada, Malayalam
                    ch in '\u0600'..'\u06FF' || // Arabic / Urdu / Persian
                    ch in '\u0400'..'\u04FF' || // Cyrillic
                    ch in '\uAC00'..'\uD7AF' || // Hangul
                    ch in '\u3040'..'\u30FF' || // Hiragana / Katakana
                    ch in '\u4E00'..'\u9FFF' -> other++ // CJK
            }
        }
        return ScriptCounts(latin, bengali, devanagari, other)
    }
}
