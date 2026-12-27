package com.example.data.repository

import com.example.model.TrackLanguage

/**
 * Single source of truth for all recommendation scoring weights, diversity rules,
 * familiar/new ratios, and playlist sizing constraints.
 */
data class RecommendationConfig(
    // --- Positive signal weights ---
    val likeWeight: Double = 35.0,
    val playlistAddWeight: Double = 15.0,
    val playCountWeight: Double = 6.0,
    val maxPlayCountContribution: Double = 42.0,
    val completionRateWeight: Double = 24.0,
    val recencyMaxBonus: Double = 22.0,
    val recencyHalfLifeDays: Double = 21.0,
    val artistAffinityWeight: Double = 18.0,
    val genreAffinityWeight: Double = 10.0,
    val similarityMaxBonus: Double = 16.0,
    val searchSignalBonus: Double = 8.0,
    val popularityMaxBonus: Double = 12.0,

    // --- Negative signal weights (early skip = strong negative signal) ---
    val earlySkipPenalty: Double = 18.0,
    val consecutiveSkipPenalty: Double = 32.0,
    val consecutiveSkipThreshold: Int = 3,
    val highSkipRateThreshold: Double = 0.60,
    val minPlaysForSkipExclusion: Int = 4,

    // --- Cold-start (new user) weights ---
    val coldStartSelectedArtistBonus: Double = 36.0,
    val coldStartPreferredLanguageBonus: Double = 16.0,
    val coldStartPopularityWeight: Double = 20.0,

    // --- Familiar / New mix (default 70% familiar / 30% new) ---
    val defaultFamiliarRatio: Double = 0.70,

    // --- Diversity & overlap rules ---
    val maxConsecutiveSameArtist: Int = 2,
    val maxArtistFractionNonArtistPlaylist: Double = 0.25,
    val maxCrossPlaylistOverlapRatio: Double = 0.25,
    val overlapPenaltyPerPriorUse: Double = 14.0,

    // --- Playlist sizing ---
    val minValidPlaylistSize: Int = 10,
    val defaultTargetSize: Int = 30,
    val minTargetSize: Int = 25,
    val maxTargetSize: Int = 50,

    // --- Language confidence threshold ---
    val minLanguageConfidence: Float = TrackLanguageClassifier.MIN_CONFIDENT_THRESHOLD
) {
    companion object {
        val DEFAULT = RecommendationConfig()
    }
}

/**
 * Supported mood/vibe tags for mood mixes (derived from BPM, energy, genre, and lyrics —
 * never guessed from title alone).
 */
enum class TrackMood(val id: String, val displayName: String) {
    CALM("calm", "Calm"),
    DANCE("dance", "Dance"),
    CHEER_UP("cheer_up", "Cheer Up"),
    ROMANTIC("romantic", "Romantic"),
    SAD("sad", "Sad"),
    FOCUS("focus", "Focus"),
    WORKOUT("workout", "Workout"),
    PARTY("party", "Party"),
    SLEEP("sleep", "Sleep");

    companion object {
        fun fromId(raw: String): TrackMood? =
            entries.firstOrNull { it.id.equals(raw.trim(), ignoreCase = true) || it.name.equals(raw.trim(), ignoreCase = true) }

        fun parseCsv(csv: String): Set<TrackMood> {
            if (csv.isBlank()) return emptySet()
            return csv.split(",").mapNotNull(::fromId).toSet()
        }

        fun toCsv(moods: Collection<TrackMood>): String =
            moods.distinct().joinToString(",") { it.id }
    }
}

/**
 * Request describing how to build a single playlist through the shared recommendation pipeline.
 */
data class RecommendationRequest(
    val playlistId: String,
    val targetSize: Int = RecommendationConfig.DEFAULT.defaultTargetSize,
    val minSize: Int = RecommendationConfig.DEFAULT.minValidPlaylistSize,
    val requiredLanguage: TrackLanguage? = null,
    val requiredMood: TrackMood? = null,
    val requiredGenre: String? = null,
    val requiredDecadeStartYear: Int? = null,
    val restrictToArtists: Set<String> = emptySet(),
    val allowArtistStreaks: Boolean = false,
    val familiarRatio: Double = RecommendationConfig.DEFAULT.defaultFamiliarRatio,
    val unplayedOnly: Boolean = false,
    val familiarOnly: Boolean = false,
    val excludeRecentDays: Int? = null,
    val requireRecentDays: Int? = null,
    val maxOverlapRatio: Double = RecommendationConfig.DEFAULT.maxCrossPlaylistOverlapRatio,
    val seedTrackTitle: String? = null
)

/**
 * Candidate track entering the pipeline, with optional pre-computed signals.
 */
data class RecommendationCandidate(
    val track: com.example.model.Track,
    val similarityScore: Double = 0.0, // 0.0 .. 1.0 (e.g., from radio / related tracks)
    val popularityScore: Double = 0.0, // 0.0 .. 1.0 (e.g., chart rank / trending activity)
    val isAvailable: Boolean = true,
    val seedReason: String? = null
)

data class RecommendedTrack(
    val track: com.example.model.Track,
    val score: Double,
    val isFamiliar: Boolean,
    val reason: String
)

data class RecommendationResult(
    val playlistId: String,
    val tracks: List<RecommendedTrack>,
    val playlistReason: String,
    val meetsMinSize: Boolean,
    val filteredOutCount: Int
)
