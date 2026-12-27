package com.example.model

/**
 * Canonical track language taxonomy.
 *
 * Adding a new supported language only requires adding an enum entry here (with its ISO/stable
 * [code] and [displayName]) and, if it should get its own language playlist, setting
 * [isPlaylistLanguage] = true.
 */
enum class TrackLanguage(
    val code: String,
    val displayName: String,
    val isPlaylistLanguage: Boolean = false
) {
    ENGLISH("en", "English", isPlaylistLanguage = true),
    HINDI("hi", "Hindi", isPlaylistLanguage = true),
    BANGLA("bn", "Bangla", isPlaylistLanguage = true),
    INSTRUMENTAL("instrumental", "Instrumental", isPlaylistLanguage = false),
    OTHER("other", "Other", isPlaylistLanguage = false),
    UNKNOWN("unknown", "Unknown", isPlaylistLanguage = false);

    companion object {
        val selectableLanguages: List<TrackLanguage> = listOf(
            ENGLISH,
            HINDI,
            BANGLA,
            INSTRUMENTAL,
            OTHER,
            UNKNOWN
        )

        val playlistLanguages: List<TrackLanguage> = entries.filter { it.isPlaylistLanguage }

        fun fromCode(raw: String?): TrackLanguage {
            val clean = raw?.trim()?.lowercase().orEmpty()
            if (clean.isEmpty()) return UNKNOWN
            return when (clean) {
                "en", "eng", "english" -> ENGLISH
                "hi", "hin", "hindi", "hi-in" -> HINDI
                "bn", "ben", "bangla", "bengali", "bn-bd", "bn-in" -> BANGLA
                "instrumental", "inst", "zxx" -> INSTRUMENTAL
                "other", "und" -> OTHER
                "unknown", "" -> UNKNOWN
                else -> entries.firstOrNull {
                    it.code.equals(clean, ignoreCase = true) ||
                        it.name.equals(clean, ignoreCase = true) ||
                        it.displayName.equals(clean, ignoreCase = true)
                } ?: OTHER
            }
        }
    }
}

/**
 * Provenance of a track's [TrackLanguage] classification, ordered by strict priority.
 */
enum class LanguageSource(val priority: Int, val label: String) {
    MANUAL(1, "Manual"),
    SOURCE_METADATA(2, "Metadata"),
    LYRICS(3, "Lyrics"),
    SCRIPT(4, "Script"),
    AUDIO(5, "Audio"),
    NONE(99, "Unclassified");

    companion object {
        fun fromName(raw: String?): LanguageSource {
            if (raw.isNullOrBlank()) return NONE
            return runCatching { valueOf(raw.trim().uppercase()) }.getOrDefault(NONE)
        }
    }
}

data class LanguageClassification(
    val language: TrackLanguage,
    val confidence: Float,
    val source: LanguageSource,
    val reason: String = ""
) {
    fun isConfidentFor(target: TrackLanguage, minConfidence: Float = DEFAULT_MIN_CONFIDENCE): Boolean {
        if (target == TrackLanguage.UNKNOWN) return false
        if (language != target) return false
        if (source == LanguageSource.MANUAL) return true
        return confidence >= minConfidence
    }

    companion object {
        const val DEFAULT_MIN_CONFIDENCE = 0.70f

        val UNKNOWN = LanguageClassification(
            language = TrackLanguage.UNKNOWN,
            confidence = 0f,
            source = LanguageSource.NONE,
            reason = "Insufficient signal"
        )
    }
}
