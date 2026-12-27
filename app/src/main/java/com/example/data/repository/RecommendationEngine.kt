package com.example.data.repository

import com.example.audio.ShortSongFilter
import com.example.data.local.LikedTrackEntity
import com.example.data.local.PlayEngagementEvent
import com.example.data.local.PlayHistoryEntity
import com.example.data.local.PlaylistTrackEntity
import com.example.data.local.SearchHistoryEntry
import com.example.data.local.SmartDownloadLearningState
import com.example.data.local.TrackMetadataEntity
import com.example.data.local.toLanguageClassification
import com.example.model.LanguageClassification
import com.example.model.LanguageSource
import com.example.model.Track
import com.example.model.TrackLanguage
import com.example.model.TrackSource
import java.text.Normalizer
import java.util.Locale
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Tracks how many times each song (by ID and by canonical title+artist key) has already been
 * placed in earlier auto-generated playlists within the same refresh batch so we can enforce
 * cross-playlist overlap limits.
 */
class PlaylistOverlapTracker {
    private val idCounts = mutableMapOf<String, Int>()
    private val canonicalCounts = mutableMapOf<String, Int>()

    fun priorUses(track: Track): Int {
        val idCount = idCounts[track.id] ?: 0
        val canonCount = canonicalCounts[SmartPlaylistEngine.canonicalTrackKey(track.title, track.artist)] ?: 0
        return max(idCount, canonCount)
    }

    fun recordSelected(tracks: List<Track>) {
        tracks.forEach { t ->
            idCounts[t.id] = (idCounts[t.id] ?: 0) + 1
            val key = SmartPlaylistEngine.canonicalTrackKey(t.title, t.artist)
            if (key.isNotBlank()) {
                canonicalCounts[key] = (canonicalCounts[key] ?: 0) + 1
            }
        }
    }
}

/**
 * Snapshot of all user listening signals, preferences, and track metadata needed by
 * [RecommendationEngine].
 */
data class RecommendationContext(
    val history: List<PlayHistoryEntity> = emptyList(),
    val liked: List<LikedTrackEntity> = emptyList(),
    val playlistTracks: List<PlaylistTrackEntity> = emptyList(),
    val events: List<PlayEngagementEvent> = emptyList(),
    val learningState: SmartDownloadLearningState = SmartDownloadLearningState(),
    val searchHistory: List<SearchHistoryEntry> = emptyList(),
    val favoriteArtists: List<String> = emptyList(),
    val preferredLanguages: List<TrackLanguage> = emptyList(),
    val blockedArtists: Set<String> = emptySet(),
    val blockedTrackIds: Set<String> = emptySet(),
    val skipExplicit: Boolean = false,
    val hideShortSongs: Boolean = true,
    val minSongDurationMs: Long = ShortSongFilter.MIN_SONG_DURATION_MS,
    val trackMetadata: Map<String, TrackMetadataEntity> = emptyMap(),
    val nowMs: Long = System.currentTimeMillis()
) {
    val isColdStart: Boolean
        get() = history.size < 5 && events.size < 5 && liked.size < 3
}

/**
 * One shared recommendation engine for all auto-generated playlists.
 *
 * Pipeline:
 *   candidates -> canonical dedupe -> hard filters -> scoring -> familiar/new mix & overlap cap -> diversity ordering
 */
class RecommendationEngine(
    private val config: RecommendationConfig = RecommendationConfig.DEFAULT
) {

    fun generate(
        request: RecommendationRequest,
        candidates: List<RecommendationCandidate>,
        context: RecommendationContext,
        overlapTracker: PlaylistOverlapTracker? = null
    ): RecommendationResult {
        val targetSize = request.targetSize.coerceIn(1, config.maxTargetSize)
        val signals = UserSignalIndex.build(context, config)

        // 1. Resolve metadata/language + apply HARD filters
        var filteredOut = 0
        val eligible = mutableListOf<Pair<RecommendationCandidate, Track>>()

        for (cand in candidates) {
            val enrichedTrack = resolveTrackWithMetadata(cand.track, context.trackMetadata[cand.track.id])
            if (!passesHardFilters(cand, enrichedTrack, request, context, signals)) {
                filteredOut++
                continue
            }
            eligible += cand to enrichedTrack
        }

        // 2. Canonical deduplication (no duplicates, including same song from different albums/remasters)
        val deduped = deduplicateCanonical(eligible, signals)

        // 3. Score every eligible, deduplicated candidate
        val scored = deduped.map { (cand, track) ->
            scoreCandidate(cand, track, request, context, signals, overlapTracker)
        }.sortedByDescending { it.score }

        if (scored.isEmpty()) {
            return RecommendationResult(
                playlistId = request.playlistId,
                tracks = emptyList(),
                playlistReason = buildPlaylistReason(request, emptyList(), context),
                meetsMinSize = false,
                filteredOutCount = filteredOut
            )
        }

        // 4. Mix familiar and new songs (default 70/30, configurable) + enforce cross-playlist overlap budget
        val maxOverlapAllowed = (targetSize * request.maxOverlapRatio).toInt().coerceAtLeast(0)
        val maxPerArtist = if (request.allowArtistStreaks) {
            targetSize
        } else {
            max(3, (targetSize * config.maxArtistFractionNonArtistPlaylist).roundToInt())
        }

        val familiarPool = scored.filter { it.isFamiliar }
        val newPool = scored.filter { !it.isFamiliar }

        val familiarQuota = when {
            request.unplayedOnly -> 0
            request.familiarOnly -> targetSize
            else -> (targetSize * request.familiarRatio.coerceIn(0.0, 1.0)).roundToInt()
        }
        val newQuota = (targetSize - familiarQuota).coerceAtLeast(0)

        val picked = mutableListOf<ScoredItem>()
        val pickedIds = HashSet<String>()
        val artistCounts = mutableMapOf<String, Int>()
        var overlapUsed = 0

        fun tryPick(item: ScoredItem, enforceOverlapCap: Boolean, enforceArtistCap: Boolean): Boolean {
            if (picked.size >= targetSize) return false
            if (item.track.id in pickedIds) return false
            val isOverlap = (overlapTracker?.priorUses(item.track) ?: 0) > 0
            if (enforceOverlapCap && isOverlap && overlapUsed >= maxOverlapAllowed) return false
            val primaryArtist = normalizedPrimaryArtist(item.track.artist)
            if (enforceArtistCap && primaryArtist.isNotEmpty() && (artistCounts[primaryArtist] ?: 0) >= maxPerArtist) {
                return false
            }
            picked += item
            pickedIds += item.track.id
            if (isOverlap) overlapUsed++
            if (primaryArtist.isNotEmpty()) artistCounts[primaryArtist] = (artistCounts[primaryArtist] ?: 0) + 1
            return true
        }

        // Pass A: Fill familiar quota (respecting overlap & artist caps)
        var famCount = 0
        for (item in familiarPool) {
            if (famCount >= familiarQuota || picked.size >= targetSize) break
            if (tryPick(item, enforceOverlapCap = true, enforceArtistCap = true)) famCount++
        }

        // Pass B: Fill new quota (respecting overlap & artist caps)
        var newCount = 0
        for (item in newPool) {
            if (newCount >= newQuota || picked.size >= targetSize) break
            if (tryPick(item, enforceOverlapCap = true, enforceArtistCap = true)) newCount++
        }

        // Pass C: Backfill remaining slots from the other bucket (if allowed) while still respecting caps
        val backfillPool = when {
            request.unplayedOnly -> newPool
            request.familiarOnly -> familiarPool
            else -> scored
        }
        for (item in backfillPool) {
            if (picked.size >= targetSize) break
            tryPick(item, enforceOverlapCap = true, enforceArtistCap = true)
        }

        // Pass D: If still short (e.g., very small library), relax artist cap first, then overlap cap
        // (NEVER relaxing hard filters like language, blocked, or unplayedOnly!)
        if (picked.size < targetSize) {
            for (item in backfillPool) {
                if (picked.size >= targetSize) break
                tryPick(item, enforceOverlapCap = true, enforceArtistCap = false)
            }
        }
        if (picked.size < targetSize) {
            for (item in backfillPool) {
                if (picked.size >= targetSize) break
                tryPick(item, enforceOverlapCap = false, enforceArtistCap = false)
            }
        }

        // 5. Diversity ordering: max 2 songs in a row by one artist (except artist playlists)
        //    and weave familiar & new tracks smoothly
        val ordered = orderWithDiversity(
            items = picked,
            allowArtistStreaks = request.allowArtistStreaks,
            maxConsecutiveArtist = config.maxConsecutiveSameArtist
        )

        val recommended = ordered.map {
            RecommendedTrack(
                track = it.track,
                score = it.score,
                isFamiliar = it.isFamiliar,
                reason = it.reason
            )
        }

        val meetsMin = recommended.size >= request.minSize
        if (meetsMin) {
            overlapTracker?.recordSelected(recommended.map { it.track })
        }

        return RecommendationResult(
            playlistId = request.playlistId,
            tracks = recommended,
            playlistReason = buildPlaylistReason(request, recommended, context),
            meetsMinSize = meetsMin,
            filteredOutCount = filteredOut
        )
    }

    private fun resolveTrackWithMetadata(track: Track, meta: TrackMetadataEntity?): Track {
        if (meta != null) {
            val stored = meta.toLanguageClassification()
            val resolvedLang = if (stored.language != TrackLanguage.UNKNOWN || stored.source == LanguageSource.MANUAL) {
                stored
            } else if (track.language != TrackLanguage.UNKNOWN || track.languageSource == LanguageSource.MANUAL) {
                LanguageClassification(track.language, track.languageConfidence, track.languageSource)
            } else {
                TrackLanguageClassifier.classify(track)
            }
            return track.copy(
                language = resolvedLang.language,
                languageConfidence = resolvedLang.confidence,
                languageSource = resolvedLang.source,
                genre = meta.resolvedGenre.ifBlank { track.genre },
                releaseYear = meta.releaseYear.ifBlank { track.releaseYear }
            )
        }
        if (track.language != TrackLanguage.UNKNOWN || track.languageSource == LanguageSource.MANUAL) {
            return track
        }
        val cls = TrackLanguageClassifier.classify(track)
        return track.copy(
            language = cls.language,
            languageConfidence = cls.confidence,
            languageSource = cls.source
        )
    }

    private fun passesHardFilters(
        cand: RecommendationCandidate,
        track: Track,
        request: RecommendationRequest,
        context: RecommendationContext,
        signals: UserSignalIndex
    ): Boolean {
        // Availability
        if (!cand.isAvailable) return false
        if (track.id.isBlank() || track.title.isBlank()) return false
        if (track.source == TrackSource.LOCAL_FILE && track.audioUrl.isBlank()) return false

        // Blocked / disliked
        if (track.id in context.blockedTrackIds) return false
        val extractedArtists = TasteRecommendationEngine.extractArtists(track.artist)
        if (extractedArtists.any { it.lowercase(Locale.ROOT) in context.blockedArtists } ||
            track.artist.lowercase(Locale.ROOT) in context.blockedArtists
        ) {
            return false
        }

        // Explicit & short song rules
        if (context.skipExplicit && track.isExplicit) return false
        if (!ShortSongFilter.isDurationAllowed(track.durationMs, context.hideShortSongs, context.minSongDurationMs)) {
            return false
        }

        // High early-skip rate exclusion (for non-liked tracks)
        val isLiked = track.id in signals.likedIds
        val stats = signals.trackStats[track.id]
        if (!isLiked && stats != null && stats.totalEvents >= config.minPlaysForSkipExclusion) {
            val skipRate = stats.earlySkips.toDouble() / stats.totalEvents.toDouble()
            if (skipRate > config.highSkipRateThreshold) return false
        }

        // HARD language filter (never relaxed or backfilled)
        val reqLang = request.requiredLanguage
        if (reqLang != null) {
            val cls = LanguageClassification(
                language = track.language,
                confidence = track.languageConfidence,
                source = track.languageSource
            )
            if (!TrackLanguageClassifier.matchesLanguageHardFilter(cls, reqLang, config.minLanguageConfidence)) {
                return false
            }
        }

        // HARD artist restriction (Your Artist Mix / Individual Artist Playlists)
        if (request.restrictToArtists.isNotEmpty()) {
            if (!matchesAnyArtistVariant(track, request.restrictToArtists)) {
                return false
            }
        }

        // HARD mood filter (uses tagged moods from TrackMetadataEntity, never title guessing)
        val reqMood = request.requiredMood
        if (reqMood != null) {
            val meta = context.trackMetadata[track.id]
            val moods = meta?.let { TrackMood.parseCsv(it.moodsCsv) }.orEmpty()
            if (reqMood !in moods) return false
        }

        // HARD genre filter
        val reqGenre = request.requiredGenre?.trim().orEmpty()
        if (reqGenre.isNotEmpty()) {
            val g = track.genre.trim()
            if (g.isBlank() || (!g.equals(reqGenre, ignoreCase = true) && !g.contains(reqGenre, ignoreCase = true))) {
                return false
            }
        }

        // HARD decade filter
        val decadeStart = request.requiredDecadeStartYear
        if (decadeStart != null) {
            val year = track.releaseYear.trim().take(4).toIntOrNull() ?: return false
            if (year !in decadeStart..(decadeStart + 9)) return false
        }

        // Familiarity & recency window filters
        val isFamiliar = isLiked || track.id in signals.playlistTrackIds || (stats?.validPlays ?: 0) > 0
        if (request.unplayedOnly && (isFamiliar || (stats?.totalEvents ?: 0) > 0)) return false
        if (request.familiarOnly && !isFamiliar) return false

        val lastPlayedMs = stats?.lastPlayedAtMs ?: 0L
        val oneDayMs = 24L * 60L * 60L * 1000L
        if (request.excludeRecentDays != null && lastPlayedMs > 0L) {
            val cutoff = context.nowMs - request.excludeRecentDays.toLong() * oneDayMs
            if (lastPlayedMs >= cutoff) return false
        }
        if (request.requireRecentDays != null) {
            val cutoff = context.nowMs - request.requireRecentDays.toLong() * oneDayMs
            if (lastPlayedMs < cutoff) return false
        }

        return true
    }

    /**
     * Collapses duplicate songs across different albums, singles, remasters, and editions using
     * [SmartPlaylistEngine.canonicalTrackKey], keeping the highest-signal version.
     */
    private fun deduplicateCanonical(
        items: List<Pair<RecommendationCandidate, Track>>,
        signals: UserSignalIndex
    ): List<Pair<RecommendationCandidate, Track>> {
        val bestByCanonical = LinkedHashMap<String, Pair<RecommendationCandidate, Track>>()

        fun qualityRank(pair: Pair<RecommendationCandidate, Track>): Int {
            val (cand, t) = pair
            var rank = 0
            if (t.id in signals.likedIds) rank += 100
            rank += (signals.trackStats[t.id]?.validPlays ?: 0) * 10
            if (t.languageSource == LanguageSource.MANUAL) rank += 50
            if (t.language != TrackLanguage.UNKNOWN) rank += 20
            if (t.artworkUrl.isNotBlank()) rank += 5
            if (cand.similarityScore > 0.0) rank += (cand.similarityScore * 10).toInt()
            return rank
        }

        for (pair in items) {
            val (_, track) = pair
            val key = SmartPlaylistEngine.canonicalTrackKey(track.title, track.artist)
                .ifBlank { track.id }
            val existing = bestByCanonical[key]
            if (existing == null || qualityRank(pair) > qualityRank(existing)) {
                bestByCanonical[key] = pair
            }
        }
        return bestByCanonical.values.toList()
    }

    private data class ScoredItem(
        val track: Track,
        val score: Double,
        val isFamiliar: Boolean,
        val reason: String
    )

    private fun scoreCandidate(
        cand: RecommendationCandidate,
        track: Track,
        request: RecommendationRequest,
        context: RecommendationContext,
        signals: UserSignalIndex,
        overlapTracker: PlaylistOverlapTracker?
    ): ScoredItem {
        val stats = signals.trackStats[track.id]
        val isLiked = track.id in signals.likedIds
        val inPlaylist = track.id in signals.playlistTrackIds
        val validPlays = stats?.validPlays ?: 0
        val isFamiliar = isLiked || inPlaylist || validPlays > 0

        var score = 0.0

        // Likes & playlist adds
        if (isLiked) score += config.likeWeight
        if (inPlaylist) score += config.playlistAddWeight

        // Play count
        score += (validPlays * config.playCountWeight).coerceAtMost(config.maxPlayCountContribution)

        // Completion rate (0..1)
        val completionRate = when {
            stats == null -> 0.0
            stats.totalEvents > 0 -> stats.fullPlays.toDouble() / stats.totalEvents.toDouble()
            stats.validPlays > 0 -> 0.55
            else -> 0.0
        }
        score += completionRate * config.completionRateWeight

        // Recency (exponential decay with configurable half-life)
        val lastPlayedMs = stats?.lastPlayedAtMs ?: 0L
        if (lastPlayedMs > 0L) {
            val ageDays = max(0.0, (context.nowMs - lastPlayedMs).toDouble() / MS_PER_DAY)
            val decay = 0.5.pow(ageDays / config.recencyHalfLifeDays)
            score += decay * config.recencyMaxBonus
        }

        // Artist affinity (0..1)
        val trackArtists = TasteRecommendationEngine.extractArtists(track.artist)
        val matchedTopArtist = trackArtists
            .map { it to (signals.artistAffinity[normalizeArtistName(it)] ?: 0.0) }
            .maxByOrNull { it.second }
        val artistAffinityScore = matchedTopArtist?.second ?: 0.0
        score += artistAffinityScore * config.artistAffinityWeight

        // Genre affinity (0..1)
        val genreKey = track.genre.trim().lowercase(Locale.ROOT)
        val genreAffinityScore = if (genreKey.isNotBlank()) signals.genreAffinity[genreKey] ?: 0.0 else 0.0
        score += genreAffinityScore * config.genreAffinityWeight

        // Similarity & popularity
        score += cand.similarityScore.coerceIn(0.0, 1.0) * config.similarityMaxBonus
        score += cand.popularityScore.coerceIn(0.0, 1.0) * config.popularityMaxBonus

        // Search history signal
        val normTitle = normalizeArtistName(track.title)
        val searchHit = signals.recentSearchTerms.any { q ->
            q.length >= 3 && (trackArtists.any { normalizeArtistName(it).contains(q) } || normTitle.contains(q))
        }
        if (searchHit) score += config.searchSignalBonus

        // Negative signals: early skips + consecutive skips
        val earlySkips = stats?.earlySkips ?: 0
        score -= earlySkips * config.earlySkipPenalty
        val consecutiveSkips = context.learningState.consecutiveSkips[track.id] ?: 0
        if (consecutiveSkips >= config.consecutiveSkipThreshold) {
            score -= config.consecutiveSkipPenalty
        }

        // Cross-playlist overlap soft penalty
        val priorUses = overlapTracker?.priorUses(track) ?: 0
        if (priorUses > 0) {
            score -= priorUses * config.overlapPenaltyPerPriorUse
        }

        // Cold-start boosts for new users (selected artists + preferred languages + popular songs)
        if (context.isColdStart) {
            if (context.favoriteArtists.isNotEmpty() && matchesAnyArtistVariant(track, context.favoriteArtists.toSet())) {
                score += config.coldStartSelectedArtistBonus
            }
            if (track.language in context.preferredLanguages) {
                score += config.coldStartPreferredLanguageBonus
            }
            score += cand.popularityScore.coerceIn(0.0, 1.0) * config.coldStartPopularityWeight
        }

        val reason = buildTrackReason(
            track = track,
            cand = cand,
            request = request,
            isLiked = isLiked,
            validPlays = validPlays,
            matchedArtist = matchedTopArtist?.takeIf { it.second >= 0.3 }?.first,
            genreAffinity = genreAffinityScore,
            context = context
        )

        return ScoredItem(
            track = track,
            score = score,
            isFamiliar = isFamiliar,
            reason = reason
        )
    }

    /**
     * Reorders selected tracks so no primary artist appears more than [maxConsecutiveArtist]
     * times in a row (unless [allowArtistStreaks] is true), while gently interleaving familiar
     * and discovery tracks.
     */
    private fun orderWithDiversity(
        items: List<ScoredItem>,
        allowArtistStreaks: Boolean,
        maxConsecutiveArtist: Int
    ): List<ScoredItem> {
        if (items.size <= 2) return items
        if (allowArtistStreaks) return items.sortedByDescending { it.score }

        val remaining = items.sortedByDescending { it.score }.toMutableList()
        val ordered = mutableListOf<ScoredItem>()
        val streakLimit = maxConsecutiveArtist.coerceAtLeast(1)

        while (remaining.isNotEmpty()) {
            val recentArtists = ordered.takeLast(streakLimit).map { normalizedPrimaryArtist(it.track.artist) }
            val blockedArtist = if (recentArtists.size == streakLimit && recentArtists.distinct().size == 1) {
                recentArtists.first()
            } else {
                null
            }

            // If one remaining artist would otherwise be forced into a tail streak, prioritize placing it now
            val remainingArtistCounts = remaining.groupingBy { normalizedPrimaryArtist(it.track.artist) }.eachCount()
            val urgentArtist = remainingArtistCounts.entries
                .filter { it.key.isNotEmpty() && it.key != blockedArtist }
                .maxByOrNull { it.value }
                ?.takeIf { (_, count) ->
                    val others = remaining.size - count
                    count > (others + 1) * streakLimit - 1
                }
                ?.key

            // Gently alternate after 2 familiar tracks if a new track is available
            val preferNew = urgentArtist == null &&
                ordered.size >= 2 &&
                ordered.takeLast(2).all { it.isFamiliar } &&
                remaining.any { !it.isFamiliar && (blockedArtist == null || normalizedPrimaryArtist(it.track.artist) != blockedArtist) }

            val nextIdx = (if (urgentArtist != null) {
                remaining.indexOfFirst { normalizedPrimaryArtist(it.track.artist) == urgentArtist }
            } else -1).takeIf { it >= 0 }
                ?: remaining.indexOfFirst { cand ->
                    val artistOk = blockedArtist == null || normalizedPrimaryArtist(cand.track.artist) != blockedArtist
                    val mixOk = !preferNew || !cand.isFamiliar
                    artistOk && mixOk
                }.takeIf { it >= 0 }
                ?: remaining.indexOfFirst { cand ->
                    blockedArtist == null || normalizedPrimaryArtist(cand.track.artist) != blockedArtist
                }.takeIf { it >= 0 }
                ?: 0

            ordered += remaining.removeAt(nextIdx)
        }

        // Repair pass: if any streak > streakLimit remains at the tail, relocate it into a valid earlier slot
        fun violatesAt(list: List<ScoredItem>, idx: Int): Boolean {
            val art = normalizedPrimaryArtist(list[idx].track.artist)
            if (art.isEmpty()) return false
            var run = 1
            var l = idx - 1
            while (l >= 0 && normalizedPrimaryArtist(list[l].track.artist) == art) { run++; l-- }
            var r = idx + 1
            while (r < list.size && normalizedPrimaryArtist(list[r].track.artist) == art) { run++; r++ }
            return run > streakLimit
        }

        var i = streakLimit
        while (i < ordered.size) {
            if (violatesAt(ordered, i)) {
                val item = ordered.removeAt(i)
                val insertPos = (0..ordered.size).firstOrNull { pos ->
                    ordered.add(pos, item)
                    val ok = !violatesAt(ordered, pos)
                    ordered.removeAt(pos)
                    ok
                }
                if (insertPos != null) {
                    ordered.add(insertPos, item)
                } else {
                    ordered.add(i, item)
                }
            }
            i++
        }

        return ordered
    }

    private fun buildTrackReason(
        track: Track,
        cand: RecommendationCandidate,
        request: RecommendationRequest,
        isLiked: Boolean,
        validPlays: Int,
        matchedArtist: String?,
        genreAffinity: Double,
        context: RecommendationContext
    ): String {
        cand.seedReason?.takeIf { it.isNotBlank() }?.let { return it }
        if (request.seedTrackTitle != null && cand.similarityScore >= 0.4) {
            return "Similar to ${request.seedTrackTitle}"
        }
        if (isLiked) return "One of your favorites"
        if (validPlays >= 3) return "On repeat lately"
        if (matchedArtist != null) return "Because you listen to $matchedArtist"
        if (context.isColdStart && context.favoriteArtists.isNotEmpty() &&
            matchesAnyArtistVariant(track, context.favoriteArtists.toSet())
        ) {
            return "From your selected artists"
        }
        if (genreAffinity >= 0.4 && track.genre.isNotBlank()) {
            return "Matches your ${track.genre} taste"
        }
        if (cand.popularityScore >= 0.6) return "Popular right now"
        return "Recommended for you"
    }

    private fun buildPlaylistReason(
        request: RecommendationRequest,
        tracks: List<RecommendedTrack>,
        context: RecommendationContext
    ): String {
        request.seedTrackTitle?.let { return "Similar songs to $it" }
        request.requiredLanguage?.let { lang ->
            val topArtist = tracks.firstOrNull()?.track?.artist?.let {
                TasteRecommendationEngine.extractArtists(it).firstOrNull()
            }
            return if (topArtist != null) {
                "Verified ${lang.displayName} picks featuring $topArtist"
            } else {
                "Verified ${lang.displayName} songs for your taste"
            }
        }
        request.requiredMood?.let { mood ->
            return "${mood.displayName} tracks matched by tempo, energy & vibe"
        }
        if (request.restrictToArtists.isNotEmpty()) {
            val preview = request.restrictToArtists.take(3).joinToString(", ")
            return "Because you picked $preview"
        }
        if (context.isColdStart && context.favoriteArtists.isNotEmpty()) {
            return "Built from ${context.favoriteArtists.take(2).joinToString(" & ")}"
        }
        val topReason = tracks.firstOrNull()?.reason
        return topReason ?: "Personalized for your listening"
    }

    companion object {
        private const val MS_PER_DAY = 24.0 * 60.0 * 60.0 * 1000.0
        private val diacriticsRegex = Regex("""\p{Mn}+""")
        private val punctuationRegex = Regex("""[^\p{L}\p{N}\s]""")
        private val multiSpaceRegex = Regex("""\s+""")

        /**
         * Normalizes artist names so spelling variants match reliably:
         * e.g. "A.R. Rahman" == "A R Rahman" == "AR Rahman", "Beyoncé" == "Beyonce".
         */
        fun normalizeArtistName(raw: String): String {
            val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD)
                .replace(diacriticsRegex, "")
            return decomposed
                .lowercase(Locale.ROOT)
                .replace(Regex("""\b([a-z])\.\s*([a-z])\.\s*"""), "$1$2 ")
                .replace(punctuationRegex, " ")
                .replace(multiSpaceRegex, " ")
                .trim()
        }

        fun normalizedPrimaryArtist(rawArtist: String): String {
            val primary = TasteRecommendationEngine.extractArtists(rawArtist).firstOrNull() ?: rawArtist
            return normalizeArtistName(primary)
        }

        /**
         * Matches a track against a target artist set, supporting:
         * - Primary artists
         * - Featured artists (in `artist` or `(feat. X)` in `title`)
         * - Spelling variants (dots/punctuation/diacritics/spacing, e.g., `A.R. Rahman` vs `AR Rahman`)
         */
        fun matchesAnyArtistVariant(track: Track, targetArtists: Set<String>): Boolean {
            if (targetArtists.isEmpty()) return false
            val normTargets = targetArtists.map(::normalizeArtistName).filter { it.isNotEmpty() }
            if (normTargets.isEmpty()) return false

            val compactTargets = normTargets.map { it.replace(" ", "") }
            val trackArtists = TasteRecommendationEngine.extractArtists(track.artist)
                .map(::normalizeArtistName)
                .filter { it.isNotEmpty() }

            // Also extract featured artists from title like "Song (feat. Artist Name)"
            val featRegex = Regex("""(?:feat\.?|ft\.?|featuring)\s+([^)\]\-–—]+)""", RegexOption.IGNORE_CASE)
            val titleFeatured = featRegex.findAll(track.title)
                .flatMap { m -> TasteRecommendationEngine.extractArtists(m.groupValues[1]).asSequence() }
                .map(::normalizeArtistName)
                .filter { it.isNotEmpty() }
                .toList()

            val allTrackArtists = trackArtists + titleFeatured

            return allTrackArtists.any { cand ->
                val compactCand = cand.replace(" ", "")
                normTargets.any { t -> cand == t } ||
                    compactTargets.any { ct -> compactCand == ct }
            }
        }
    }
}

private data class TrackSignalStats(
    val validPlays: Int,
    val totalEvents: Int,
    val fullPlays: Int,
    val earlySkips: Int,
    val lastPlayedAtMs: Long
)

private class UserSignalIndex(
    val likedIds: Set<String>,
    val playlistTrackIds: Set<String>,
    val trackStats: Map<String, TrackSignalStats>,
    val artistAffinity: Map<String, Double>,
    val genreAffinity: Map<String, Double>,
    val recentSearchTerms: List<String>
) {
    companion object {
        fun build(ctx: RecommendationContext, config: RecommendationConfig): UserSignalIndex {
            val likedIds = ctx.liked.mapTo(HashSet()) { it.id }
            val playlistIds = ctx.playlistTracks.mapTo(HashSet()) { it.trackId }

            val eventsByTrack = ctx.events.groupBy { it.trackId }
            val historyByTrack = ctx.history.groupBy { it.trackId }
            val allTrackIds = (eventsByTrack.keys + historyByTrack.keys).toSet()

            val statsMap = HashMap<String, TrackSignalStats>(allTrackIds.size)
            for (id in allTrackIds) {
                val ev = eventsByTrack[id].orEmpty()
                val hist = historyByTrack[id].orEmpty()
                val validFromEvents = ev.count { SmartPlaylistEngine.isValidListen(it) }
                val validPlays = max(validFromEvents, if (ev.isEmpty()) hist.size else validFromEvents)
                val fullPlays = ev.count { it.playedFull }
                val earlySkips = ev.count { it.earlySkip }
                val lastMs = max(
                    ev.maxOfOrNull { it.timestampMs } ?: 0L,
                    hist.maxOfOrNull { it.playedAt } ?: 0L
                )
                statsMap[id] = TrackSignalStats(
                    validPlays = validPlays,
                    totalEvents = ev.size,
                    fullPlays = fullPlays,
                    earlySkips = earlySkips,
                    lastPlayedAtMs = lastMs
                )
            }

            // Build normalized artist affinity (0..1)
            val rawArtist = mutableMapOf<String, Double>()
            ctx.favoriteArtists.forEachIndexed { idx, a ->
                val key = RecommendationEngine.normalizeArtistName(a)
                if (key.isNotEmpty()) rawArtist[key] = (rawArtist[key] ?: 0.0) + (5.0 - idx * 0.2).coerceAtLeast(2.5)
            }
            ctx.liked.forEach { l ->
                TasteRecommendationEngine.extractArtists(l.artist).forEachIndexed { idx, a ->
                    val key = RecommendationEngine.normalizeArtistName(a)
                    if (key.isNotEmpty()) rawArtist[key] = (rawArtist[key] ?: 0.0) + if (idx == 0) 3.0 else 1.5
                }
            }
            ctx.history.forEach { h ->
                val ageDays = max(0.0, (ctx.nowMs - h.playedAt).toDouble() / (24.0 * 60.0 * 60.0 * 1000.0))
                val w = 0.5.pow(ageDays / config.recencyHalfLifeDays)
                TasteRecommendationEngine.extractArtists(h.artist).forEachIndexed { idx, a ->
                    val key = RecommendationEngine.normalizeArtistName(a)
                    if (key.isNotEmpty()) rawArtist[key] = (rawArtist[key] ?: 0.0) + w * if (idx == 0) 1.0 else 0.5
                }
            }
            val maxArtist = rawArtist.values.maxOrNull()?.takeIf { it > 0.0 } ?: 1.0
            val normArtist = rawArtist.mapValues { (_, v) -> (v / maxArtist).coerceIn(0.0, 1.0) }

            // Build normalized genre affinity (0..1)
            val genericGenres = setOf("", "music", "local", "unknown", "audio")
            val rawGenre = mutableMapOf<String, Double>()
            fun addGenre(trackId: String, fallbackGenre: String, weight: Double) {
                val resolved = ctx.trackMetadata[trackId]?.resolvedGenre?.ifBlank { fallbackGenre } ?: fallbackGenre
                val key = resolved.trim().lowercase(Locale.ROOT)
                if (key !in genericGenres) {
                    rawGenre[key] = (rawGenre[key] ?: 0.0) + weight
                }
            }
            ctx.liked.forEach { addGenre(it.id, it.genre, 2.5) }
            ctx.history.forEach { addGenre(it.trackId, it.genre, 1.0) }
            val maxGenre = rawGenre.values.maxOrNull()?.takeIf { it > 0.0 } ?: 1.0
            val normGenre = rawGenre.mapValues { (_, v) -> (v / maxGenre).coerceIn(0.0, 1.0) }

            val recentSearches = ctx.searchHistory.take(15)
                .map { RecommendationEngine.normalizeArtistName(it.query) }
                .filter { it.length >= 3 }

            return UserSignalIndex(
                likedIds = likedIds,
                playlistTrackIds = playlistIds,
                trackStats = statsMap,
                artistAffinity = normArtist,
                genreAffinity = normGenre,
                recentSearchTerms = recentSearches
            )
        }
    }
}
