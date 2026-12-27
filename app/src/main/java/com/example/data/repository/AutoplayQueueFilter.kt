package com.example.data.repository

import com.example.data.local.TrackMetadataEntity
import com.example.data.local.toLanguageClassification
import com.example.model.LanguageSource
import com.example.model.Track
import com.example.model.TrackLanguage
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Pure, deterministic filtering and fallback ranking engine for Search / Autoplay Song Radio.
 *
 * Guarantees:
 * - Never re-adds the seed song or any track ID already in the queue or recently played this session.
 * - Aggressively normalizes titles (brackets, remix/cover/lofi/slowed/reverb/live/karaoke/official
 *   video/lyrics/feat./From "<movie>") and rejects exact or near-duplicate titles.
 * - Enforces at most 2 consecutive songs by the same primary artist.
 * - Preserves the seed track's language unless the candidate batch is clearly mixed.
 * - Provides a non-title-search fallback ranker (same artist, related artists, language, genre, mood, era).
 */
object AutoplayQueueFilter {

    private val diacriticsRegex = Regex("""\p{Mn}+""")
    private val bracketedTextRegex = Regex("""\([^)]*\)|\[[^\]]*\]|\{[^}]*\}""")
    private val fromMovieQuotedRegex = Regex("""(?i)(?:[-–—|:]\s*)?\bfrom\s+["'“”‘’][^"'“”‘’]+["'“”‘’]""")
    private val fromMovieTrailingRegex = Regex("""(?i)(?:\s*[-–—|:]\s*|\s+)from\s+(?:the\s+)?(?:movie\s+|film\s+)?[\p{L}\p{N}\s]{2,40}$""")
    private val featTrailingRegex = Regex("""(?i)\s+(?:feat\.?|ft\.?|featuring)\s+.*$""")
    private val separatorTrailingNoiseRegex = Regex(
        """(?i)\s*[-–—|]\s*(?:official(?:\s+music|\s+lyric)?\s*(?:video|audio)|music\s+video|lyric(?:s)?\s*(?:video)?|full\s+(?:song|video|audio)|slowed(?:\s*(?:&|and|\+)\s*reverb)?|reverb|lo[\s-]?fi(?:\s+\w+)?|remix(?:\s+by\s+.*)?|cover(?:\s+by\s+.*)?|karaoke|live(?:\s+.*)?|acoustic(?:\s+.*)?|unplugged(?:\s+.*)?|sped\s+up|nightcore|8d(?:\s+audio)?|bass\s+boosted|instrumental|reprise|extended|radio\s+edit|remaster(?:ed)?|hd|4k|status|whatsapp\s+status).*$"""
    )
    private val inlineNoiseWordsRegex = Regex(
        """(?i)\b(?:official\s+music\s+video|official\s+lyric\s+video|official\s+video|official\s+audio|music\s+video|lyric\s+video|full\s+song|full\s+video|full\s+audio|slowed\s*(?:&|and|\+)\s*reverb|slowed\s+down|slowed|reverb|lo[\s-]?fi|remix|remixed|cover|karaoke|unplugged|acoustic|nightcore|sped\s+up|bass\s+boosted|8d\s+audio|8d|mashup|reprise|remastered|remaster|lyrics|lyric|live\s+version|live\s+performance|live|version|edit|flip|instrumental|hq|hd|4k)\b"""
    )
    private val nonWordRegex = Regex("""[^\p{L}\p{N}\s]""")
    private val multiSpaceRegex = Regex("""\s+""")

    /**
     * Normalizes a track title for duplicate/version detection.
     */
    fun normalizeTitle(raw: String): String {
        if (raw.isBlank()) return ""
        val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD)
            .replace(diacriticsRegex, "")
        var s = decomposed.lowercase(Locale.ROOT)
        // 1. Strip bracketed/parenthesized segments first
        s = s.replace(bracketedTextRegex, " ")
        // 2. Strip trailing "- Official Video", "| Slowed & Reverb", "| Full Song", "- Lofi", etc.
        s = s.replace(separatorTrailingNoiseRegex, " ").trim()
        // 3. Strip "From <movie>" tags (quoted or trailing)
        s = s.replace(fromMovieQuotedRegex, " ")
        s = s.replace(fromMovieTrailingRegex, " ").trim()
        // 4. Strip "feat. / ft. / featuring ..."
        s = s.replace(featTrailingRegex, " ").trim()
        // 5. Strip remaining inline version/noise keywords
        s = s.replace(inlineNoiseWordsRegex, " ")
        // 6. Collapse punctuation and whitespace
        s = s.replace(nonWordRegex, " ")
            .replace(multiSpaceRegex, " ")
            .trim()
        return s
    }

    /**
     * Returns true if [candidateTitle] matches or nearly matches any normalized title in
     * [existingNormalizedTitles] (exact, whole-phrase prefix/containment, or Levenshtein/token >= 0.85).
     */
    fun isTitleDuplicateOrNearMatch(
        candidateTitle: String,
        existingNormalizedTitles: Set<String>
    ): Boolean {
        val norm = normalizeTitle(candidateTitle)
        if (norm.isBlank()) return false
        if (norm in existingNormalizedTitles) return true

        val candTokens = norm.split(' ').filter { it.isNotBlank() }
        for (existing in existingNormalizedTitles) {
            if (existing.isBlank()) continue
            // Whole-phrase prefix or containment (e.g. "kesariya" vs "kesariya tera ishq hai piya")
            if (norm.length >= 4 && existing.length >= 4) {
                if (norm.startsWith("$existing ") ||
                    existing.startsWith("$norm ") ||
                    norm.endsWith(" $existing") ||
                    existing.endsWith(" $norm") ||
                    norm.contains(" $existing ") ||
                    existing.contains(" $norm ")
                ) {
                    return true
                }
            }
            // High Levenshtein character similarity (>= 0.85) for spelling/typo variants
            if (norm.length >= 5 && existing.length >= 5) {
                val sim = normalizedLevenshteinSimilarity(norm, existing)
                if (sim >= 0.85) return true
            }
            // High token Jaccard overlap (>= 0.80) for reordered multi-word titles
            if (candTokens.size >= 2) {
                val exTokens = existing.split(' ').filter { it.isNotBlank() }
                if (exTokens.size >= 2) {
                    val inter = candTokens.toSet().intersect(exTokens.toSet()).size
                    val union = candTokens.toSet().union(exTokens.toSet()).size
                    if (union > 0 && inter.toDouble() / union.toDouble() >= 0.80) {
                        return true
                    }
                }
            }
        }
        return false
    }

    /**
     * Filters and orders radio/autoplay candidates for [seedTrack]:
     * - Excludes seed ID, existing queue IDs, session-played IDs, disliked tracks, blocked artists
     * - Rejects exact or near-duplicate normalized titles against seed, queue, and already-selected tracks
     * - Keeps the seed's language unless the candidate batch is clearly mixed
     * - Enforces max [maxConsecutiveArtist] (default 2) consecutive songs by one artist
     */
    fun filterAndOrderCandidates(
        seedTrack: Track,
        candidates: List<Track>,
        existingQueueTracks: List<Track> = emptyList(),
        sessionPlayedIds: Set<String> = emptySet(),
        dislikedTrackIds: Set<String> = emptySet(),
        blockedArtists: Set<String> = emptySet(),
        seedLanguage: TrackLanguage = seedTrack.language,
        trackMetadata: Map<String, TrackMetadataEntity> = emptyMap(),
        targetCount: Int = 20,
        maxConsecutiveArtist: Int = 2
    ): List<Track> {
        if (candidates.isEmpty() || targetCount <= 0) return emptyList()

        val blockedLower = blockedArtists.mapTo(HashSet()) { it.lowercase(Locale.ROOT) }
        val excludedIds = HashSet<String>().apply {
            add(seedTrack.id)
            existingQueueTracks.forEach { add(it.id) }
            addAll(sessionPlayedIds)
            addAll(dislikedTrackIds)
        }

        val seenNormalizedTitles = HashSet<String>().apply {
            normalizeTitle(seedTrack.title).takeIf { it.isNotBlank() }?.let(::add)
            existingQueueTracks.forEach { t ->
                normalizeTitle(t.title).takeIf { it.isNotBlank() }?.let(::add)
            }
        }

        fun resolveLang(t: Track): TrackLanguage {
            val meta = trackMetadata[t.id]
            if (meta != null) {
                val cls = meta.toLanguageClassification()
                if (cls.source == LanguageSource.MANUAL ||
                    (cls.language != TrackLanguage.UNKNOWN && cls.confidence >= TrackLanguageClassifier.MIN_CONFIDENT_THRESHOLD)
                ) {
                    return cls.language
                }
            }
            if (t.language != TrackLanguage.UNKNOWN && t.languageConfidence >= TrackLanguageClassifier.MIN_CONFIDENT_THRESHOLD) {
                return t.language
            }
            val cls = TrackLanguageClassifier.classify(t)
            return if (cls.confidence >= TrackLanguageClassifier.MIN_CONFIDENT_THRESHOLD) cls.language else TrackLanguage.UNKNOWN
        }

        val resolvedSeedLang = if (seedLanguage != TrackLanguage.UNKNOWN) seedLanguage else resolveLang(seedTrack)

        // Check whether the candidate batch is clearly mixed-language
        val classifiedCandidateLangs = candidates.mapNotNull { cand ->
            resolveLang(cand).takeIf { it != TrackLanguage.UNKNOWN }
        }
        val isBatchClearlyMixed = if (classifiedCandidateLangs.size >= 4) {
            val counts = classifiedCandidateLangs.groupingBy { it }.eachCount()
            val topShare = (counts.values.maxOrNull() ?: 0).toFloat() / classifiedCandidateLangs.size.toFloat()
            topShare < 0.65f
        } else {
            false
        }

        val enforceSeedLanguage = resolvedSeedLang.isPlaylistLanguage && !isBatchClearlyMixed

        // Pass 1: Filter out duplicates, near-matches, blocked, session-played, and conflicting languages
        val eligible = mutableListOf<Track>()
        for (cand in candidates) {
            if (cand.id.isBlank() || cand.title.isBlank()) continue
            if (cand.id in excludedIds) continue
            val artistLower = cand.artist.lowercase(Locale.ROOT)
            if (blockedLower.any { b -> b.isNotBlank() && artistLower.contains(b) }) continue
            if (isTitleDuplicateOrNearMatch(cand.title, seenNormalizedTitles)) continue

            val candLang = resolveLang(cand)
            if (enforceSeedLanguage && candLang != TrackLanguage.UNKNOWN && candLang != resolvedSeedLang) {
                continue
            }

            excludedIds.add(cand.id)
            normalizeTitle(cand.title).takeIf { it.isNotBlank() }?.let { seenNormalizedTitles.add(it) }
            eligible.add(cand)
        }

        if (eligible.isEmpty()) return emptyList()

        // Pass 2: Enforce max 2 consecutive songs by one primary artist (respecting tail of existing queue)
        val tailArtists = existingQueueTracks.takeLast(maxConsecutiveArtist)
            .map { RecommendationEngine.normalizedPrimaryArtist(it.artist) }
        val remaining = eligible.toMutableList()
        val ordered = mutableListOf<Track>()
        val streakLimit = maxConsecutiveArtist.coerceAtLeast(1)

        while (remaining.isNotEmpty() && ordered.size < targetCount) {
            val recent = (tailArtists + ordered.map { RecommendationEngine.normalizedPrimaryArtist(it.artist) })
                .takeLast(streakLimit)
            val blockedArtist = if (recent.size == streakLimit && recent.distinct().size == 1 && recent.first().isNotEmpty()) {
                recent.first()
            } else {
                null
            }

            val nextIdx = remaining.indexOfFirst { cand ->
                blockedArtist == null || RecommendationEngine.normalizedPrimaryArtist(cand.artist) != blockedArtist
            }
            if (nextIdx >= 0) {
                ordered.add(remaining.removeAt(nextIdx))
            } else {
                // Only blocked-artist tracks remain; stop to avoid violating maxConsecutiveArtist
                break
            }
        }

        return ordered
    }

    /**
     * Fallback ranker used when the API's radio endpoint fails after retry.
     * Ranks candidate pool (from artist catalog + user library — NEVER title search!) by:
     * same artist, related artists, same language, same genre, overlapping mood, and era.
     */
    fun rankFallbackCandidates(
        seedTrack: Track,
        fallbackPool: List<Track>,
        relatedArtists: Set<String> = emptySet(),
        trackMetadata: Map<String, TrackMetadataEntity> = emptyMap()
    ): List<Track> {
        val seedPrimaryArtist = RecommendationEngine.normalizedPrimaryArtist(seedTrack.artist)
        val normRelated = relatedArtists.map { RecommendationEngine.normalizeArtistName(it) }.toSet()
        val seedMeta = trackMetadata[seedTrack.id]
        val seedLang = seedMeta?.let { TrackLanguage.fromCode(it.language) }
            ?.takeIf { it != TrackLanguage.UNKNOWN }
            ?: seedTrack.language
        val seedGenre = (seedMeta?.resolvedGenre?.ifBlank { seedTrack.genre } ?: seedTrack.genre)
            .trim().lowercase(Locale.ROOT)
        val seedMoods = seedMeta?.let { TrackMood.parseCsv(it.moodsCsv) }.orEmpty()
        val seedYear = (seedMeta?.releaseYear?.ifBlank { seedTrack.releaseYear } ?: seedTrack.releaseYear)
            .take(4).toIntOrNull()

        return fallbackPool
            .filterNot { it.id == seedTrack.id }
            .distinctBy { it.id }
            .sortedByDescending { cand ->
                var score = 0.0
                val candArtist = RecommendationEngine.normalizedPrimaryArtist(cand.artist)
                if (seedPrimaryArtist.isNotEmpty() && candArtist == seedPrimaryArtist) score += 30.0
                else if (candArtist.isNotEmpty() && candArtist in normRelated) score += 24.0

                val cMeta = trackMetadata[cand.id]
                val candLang = cMeta?.let { TrackLanguage.fromCode(it.language) }
                    ?.takeIf { it != TrackLanguage.UNKNOWN }
                    ?: cand.language
                if (seedLang != TrackLanguage.UNKNOWN && candLang == seedLang) score += 25.0

                val candGenre = (cMeta?.resolvedGenre?.ifBlank { cand.genre } ?: cand.genre)
                    .trim().lowercase(Locale.ROOT)
                if (seedGenre.isNotBlank() && seedGenre != "music" && candGenre == seedGenre) score += 20.0

                val candMoods = cMeta?.let { TrackMood.parseCsv(it.moodsCsv) }.orEmpty()
                val sharedMoods = seedMoods.intersect(candMoods).size
                score += (sharedMoods * 8.0).coerceAtMost(16.0)

                val candYear = (cMeta?.releaseYear?.ifBlank { cand.releaseYear } ?: cand.releaseYear)
                    .take(4).toIntOrNull()
                if (seedYear != null && candYear != null) {
                    val diff = abs(seedYear - candYear)
                    if (diff <= 5) score += 12.0 else if (diff <= 10) score += 6.0
                }
                score
            }
    }

    private fun normalizedLevenshteinSimilarity(a: String, b: String): Double {
        val maxLen = max(a.length, b.length)
        if (maxLen == 0) return 1.0
        if (abs(a.length - b.length) > (maxLen * 0.25).toInt() + 1) return 0.0
        val dist = levenshteinDistance(a, b)
        return 1.0 - (dist.toDouble() / maxLen.toDouble())
    }

    private fun levenshteinDistance(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            val ca = a[i - 1]
            for (j in 1..b.length) {
                val cost = if (ca == b[j - 1]) 0 else 1
                curr[j] = min(
                    min(curr[j - 1] + 1, prev[j] + 1),
                    prev[j - 1] + cost
                )
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[b.length]
    }
}
