package com.example.data.repository

import com.example.data.local.CachedAutoPlaylist
import com.example.data.local.GeneratedPlaylistCacheStore
import com.example.data.local.PlaylistRefreshCadence
import com.example.data.local.toTrack
import com.example.model.Track
import com.example.model.TrackLanguage
import java.util.Calendar
import java.util.Locale
import kotlin.math.max
import kotlin.math.pow

data class GeneratedAutoPlaylist(
    val playlist: SuggestedPlaylist,
    val cadence: PlaylistRefreshCadence,
    val periodKey: String,
    val generatedAtMs: Long,
    val tracksWithReasons: List<RecommendedTrack> = emptyList()
)

/**
 * Generates the complete catalog of auto-playlists through the single shared [RecommendationEngine].
 *
 * - Keeps & improves: Your Artist Mix (selected artists only), Individual Artist playlists,
 *   Trending & Popular, Daily Loved & Similar, English/Hindi/Bangla Favorites, Calm/Dance/Cheer Up.
 * - Adds: Daily Mixes (taste clusters), Discover Weekly, New Releases, On Repeat, Rediscover,
 *   Recently Added, Romantic/Sad/Focus/Workout/Party/Sleep, Morning & Late Night, Decade & Genre mixes,
 *   and Song Radio.
 * - Enforces size 25-50, hides playlists with < 10 valid songs, keeps playlists stable between
 *   daily/weekly refreshes using [existingCache], and limits cross-playlist overlap.
 */
class AutoPlaylistCatalogGenerator(
    private val config: RecommendationConfig = RecommendationConfig.DEFAULT
) {
    private val engine = RecommendationEngine(config)

    fun generateAll(
        context: RecommendationContext,
        candidatePool: List<RecommendationCandidate>,
        existingCache: Map<String, CachedAutoPlaylist> = emptyMap(),
        forceRefresh: Boolean = false
    ): List<GeneratedAutoPlaylist> {
        val nowMs = context.nowMs
        val currentYear = Calendar.getInstance().apply { timeInMillis = nowMs }.get(Calendar.YEAR)
        val overlapTracker = PlaylistOverlapTracker()
        val results = mutableListOf<GeneratedAutoPlaylist>()

        // Merge user's own library tracks into the candidate pool so offline/library tracks are always considered
        val mergedPool = mergeWithLibraryCandidates(candidatePool, context)

        fun tryUseCacheOrGenerate(
            id: String,
            title: String,
            categoryTag: String,
            cadence: PlaylistRefreshCadence,
            request: RecommendationRequest,
            pool: List<RecommendationCandidate>,
            customReason: String? = null
        ) {
            val periodKey = GeneratedPlaylistCacheStore.currentPeriodKey(cadence, nowMs)
            val cached = existingCache[id]
            if (!forceRefresh &&
                cached != null &&
                cached.periodKey == periodKey &&
                cached.playlist.tracks.size >= config.minValidPlaylistSize
            ) {
                overlapTracker.recordSelected(cached.playlist.tracks)
                results += GeneratedAutoPlaylist(
                    playlist = cached.playlist,
                    cadence = cadence,
                    periodKey = periodKey,
                    generatedAtMs = cached.generatedAtMs
                )
                return
            }

            val rec = engine.generate(
                request = request,
                candidates = pool,
                context = context,
                overlapTracker = overlapTracker
            )
            if (!rec.meetsMinSize) return

            val reason = customReason?.takeIf { it.isNotBlank() } ?: rec.playlistReason
            val playlist = SuggestedPlaylist(
                id = id,
                title = title,
                subtitle = reason,
                categoryTag = categoryTag,
                tracks = rec.tracks.map { it.track },
                requiredLanguage = request.requiredLanguage
            )
            results += GeneratedAutoPlaylist(
                playlist = playlist,
                cadence = cadence,
                periodKey = periodKey,
                generatedAtMs = nowMs,
                tracksWithReasons = rec.tracks
            )
        }

        // ---- 1. Your Artist Mix (STRICTLY selected artists only) ----
        if (context.favoriteArtists.isNotEmpty()) {
            val selectedSet = context.favoriteArtists.toSet()
            tryUseCacheOrGenerate(
                id = "artists_radio",
                title = "Your Artist Mix",
                categoryTag = "ARTISTS",
                cadence = PlaylistRefreshCadence.DAILY,
                request = RecommendationRequest(
                    playlistId = "artists_radio",
                    targetSize = config.defaultTargetSize,
                    minSize = config.minValidPlaylistSize,
                    restrictToArtists = selectedSet,
                    allowArtistStreaks = false,
                    familiarRatio = config.defaultFamiliarRatio
                ),
                pool = mergedPool,
                customReason = "Because you selected ${context.favoriteArtists.take(3).joinToString(", ")}"
            )
        }

        // ---- 2. Individual Artist Playlists (featured artists + spelling variants) ----
        val topIndividualArtists = buildTopArtistsList(context).take(2)
        topIndividualArtists.forEach { artist ->
            val slug = artist.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_").trim('_')
            if (slug.isNotEmpty()) {
                tryUseCacheOrGenerate(
                    id = "artist_$slug",
                    title = "Best of $artist",
                    categoryTag = "ARTIST",
                    cadence = PlaylistRefreshCadence.DAILY,
                    request = RecommendationRequest(
                        playlistId = "artist_$slug",
                        targetSize = config.defaultTargetSize,
                        minSize = config.minValidPlaylistSize,
                        restrictToArtists = setOf(artist),
                        allowArtistStreaks = true,
                        familiarRatio = config.defaultFamiliarRatio
                    ),
                    pool = mergedPool,
                    customReason = "Because you listen to $artist"
                )
            }
        }

        // ---- 3. Daily Loved & Similar ----
        tryUseCacheOrGenerate(
            id = "daily_loved_mix",
            title = "Daily Loved & Similar",
            categoryTag = "FOR YOU",
            cadence = PlaylistRefreshCadence.DAILY,
            request = RecommendationRequest(
                playlistId = "daily_loved_mix",
                targetSize = config.defaultTargetSize,
                minSize = config.minValidPlaylistSize,
                familiarRatio = config.defaultFamiliarRatio
            ),
            pool = mergedPool,
            customReason = topIndividualArtists.firstOrNull()?.let { "Because you listen to $it & favorites" }
                ?: "Your favorites blended with fresh similar picks"
        )

        // ---- 4. Daily Mixes (grouped by user's taste clusters: language + top artists) ----
        val clusters = buildTasteClusters(context, mergedPool)
        clusters.take(3).forEachIndexed { idx, cluster ->
            val mixNum = idx + 1
            tryUseCacheOrGenerate(
                id = "daily_mix_$mixNum",
                title = "Daily Mix $mixNum",
                categoryTag = "DAILY MIX",
                cadence = PlaylistRefreshCadence.DAILY,
                request = RecommendationRequest(
                    playlistId = "daily_mix_$mixNum",
                    targetSize = config.defaultTargetSize,
                    minSize = config.minValidPlaylistSize,
                    requiredLanguage = cluster.language,
                    familiarRatio = config.defaultFamiliarRatio
                ),
                pool = cluster.candidates,
                customReason = cluster.reason
            )
        }

        // ---- 5. Discover Weekly (unplayed songs matching taste, weekly refresh) ----
        tryUseCacheOrGenerate(
            id = "discover_weekly",
            title = "Discover Weekly",
            categoryTag = "DISCOVERY",
            cadence = PlaylistRefreshCadence.WEEKLY,
            request = RecommendationRequest(
                playlistId = "discover_weekly",
                targetSize = config.defaultTargetSize,
                minSize = config.minValidPlaylistSize,
                unplayedOnly = true,
                familiarRatio = 0.0
            ),
            pool = mergedPool,
            customReason = topIndividualArtists.firstOrNull()?.let { "Unplayed picks inspired by $it" }
                ?: "Fresh unplayed songs matched to your taste"
        )

        // ---- 6. Trending & Popular (recency-decayed activity + popularity) ----
        val trendingPool = applyRecencyTrendingPopularity(mergedPool, context)
        tryUseCacheOrGenerate(
            id = "trending_popular_mix",
            title = "Trending & Popular",
            categoryTag = "TRENDING",
            cadence = PlaylistRefreshCadence.DAILY,
            request = RecommendationRequest(
                playlistId = "trending_popular_mix",
                targetSize = config.defaultTargetSize,
                minSize = config.minValidPlaylistSize,
                familiarRatio = 0.40
            ),
            pool = trendingPool,
            customReason = "Trending right now with recent listening activity"
        )

        // ---- 7. Language Favorites (HARD filter: English, Hindi, Bangla) ----
        TrackLanguage.playlistLanguages.forEach { lang ->
            tryUseCacheOrGenerate(
                id = "lang_${lang.code}",
                title = "${lang.displayName} Favorites",
                categoryTag = lang.displayName.uppercase(Locale.ROOT),
                cadence = PlaylistRefreshCadence.DAILY,
                request = RecommendationRequest(
                    playlistId = "lang_${lang.code}",
                    targetSize = config.defaultTargetSize,
                    minSize = config.minValidPlaylistSize,
                    requiredLanguage = lang,
                    familiarRatio = config.defaultFamiliarRatio
                ),
                pool = mergedPool,
                customReason = "Verified ${lang.displayName} songs for your taste"
            )
        }

        // ---- 8. On Repeat (most played in last 30 days) ----
        tryUseCacheOrGenerate(
            id = "on_repeat",
            title = "On Repeat",
            categoryTag = "REPEAT",
            cadence = PlaylistRefreshCadence.DAILY,
            request = RecommendationRequest(
                playlistId = "on_repeat",
                targetSize = config.defaultTargetSize,
                minSize = config.minValidPlaylistSize,
                familiarOnly = true,
                requireRecentDays = 30,
                familiarRatio = 1.0
            ),
            pool = mergedPool,
            customReason = "Songs you've played the most recently"
        )

        // ---- 9. Rediscover (loved/played before, not played in 30+ days) ----
        tryUseCacheOrGenerate(
            id = "rediscover",
            title = "Rediscover",
            categoryTag = "REDISCOVER",
            cadence = PlaylistRefreshCadence.WEEKLY,
            request = RecommendationRequest(
                playlistId = "rediscover",
                targetSize = config.defaultTargetSize,
                minSize = config.minValidPlaylistSize,
                familiarOnly = true,
                excludeRecentDays = 30,
                familiarRatio = 1.0
            ),
            pool = mergedPool,
            customReason = "Loved songs you haven't played in a while"
        )

        // ---- 10. Recently Added ----
        val recentlyAddedCandidates = buildRecentlyAddedCandidates(context)
        tryUseCacheOrGenerate(
            id = "recently_added",
            title = "Recently Added",
            categoryTag = "RECENT",
            cadence = PlaylistRefreshCadence.DAILY,
            request = RecommendationRequest(
                playlistId = "recently_added",
                targetSize = config.defaultTargetSize,
                minSize = config.minValidPlaylistSize,
                familiarOnly = true,
                familiarRatio = 1.0
            ),
            pool = recentlyAddedCandidates,
            customReason = "Songs you recently saved to Favorites or playlists"
        )

        // ---- 11. New Releases from followed artists ----
        if (context.favoriteArtists.isNotEmpty()) {
            val recentReleasesPool = mergedPool.filter { cand ->
                val yr = (context.trackMetadata[cand.track.id]?.releaseYear?.ifBlank { cand.track.releaseYear }
                    ?: cand.track.releaseYear).take(4).toIntOrNull()
                yr != null && yr >= currentYear - 1
            }
            tryUseCacheOrGenerate(
                id = "new_releases",
                title = "New Releases",
                categoryTag = "NEW",
                cadence = PlaylistRefreshCadence.WEEKLY,
                request = RecommendationRequest(
                    playlistId = "new_releases",
                    targetSize = config.defaultTargetSize,
                    minSize = config.minValidPlaylistSize,
                    restrictToArtists = context.favoriteArtists.toSet(),
                    familiarRatio = 0.25
                ),
                pool = recentReleasesPool,
                customReason = "Recent releases from your followed artists"
            )
        }

        // ---- 12. Mood Mixes (Calm, Dance, Cheer Up, Romantic, Sad, Focus, Workout, Party, Sleep) ----
        TrackMood.entries.forEach { mood ->
            tryUseCacheOrGenerate(
                id = "mood_${mood.id}",
                title = "${mood.displayName} Mix",
                categoryTag = mood.displayName.uppercase(Locale.ROOT),
                cadence = PlaylistRefreshCadence.DAILY,
                request = RecommendationRequest(
                    playlistId = "mood_${mood.id}",
                    targetSize = config.defaultTargetSize,
                    minSize = config.minValidPlaylistSize,
                    requiredMood = mood,
                    familiarRatio = config.defaultFamiliarRatio
                ),
                pool = mergedPool,
                customReason = "${mood.displayName} tracks matched by tempo, energy & vibe"
            )
        }

        // ---- 13. Time-of-day Mixes (Morning & Late Night) ----
        val morningPool = filterForTimeSlot(mergedPool, context, isMorning = true)
        tryUseCacheOrGenerate(
            id = "time_morning",
            title = "Morning Mix",
            categoryTag = "MORNING",
            cadence = PlaylistRefreshCadence.DAILY,
            request = RecommendationRequest(
                playlistId = "time_morning",
                targetSize = config.defaultTargetSize,
                minSize = config.minValidPlaylistSize,
                familiarRatio = config.defaultFamiliarRatio
            ),
            pool = morningPool,
            customReason = "Bright & acoustic songs to start your morning"
        )

        val lateNightPool = filterForTimeSlot(mergedPool, context, isMorning = false)
        tryUseCacheOrGenerate(
            id = "time_late_night",
            title = "Late Night Mix",
            categoryTag = "NIGHT",
            cadence = PlaylistRefreshCadence.DAILY,
            request = RecommendationRequest(
                playlistId = "time_late_night",
                targetSize = config.defaultTargetSize,
                minSize = config.minValidPlaylistSize,
                familiarRatio = config.defaultFamiliarRatio
            ),
            pool = lateNightPool,
            customReason = "Mellow tracks for late-night listening"
        )

        // ---- 14. Decade Mixes ----
        val decades = listOf(2020, 2010, 2000, 1990)
        decades.forEach { startYear ->
            tryUseCacheOrGenerate(
                id = "decade_${startYear}s",
                title = "${startYear}s Mix",
                categoryTag = "${startYear}S",
                cadence = PlaylistRefreshCadence.WEEKLY,
                request = RecommendationRequest(
                    playlistId = "decade_${startYear}s",
                    targetSize = config.defaultTargetSize,
                    minSize = config.minValidPlaylistSize,
                    requiredDecadeStartYear = startYear,
                    familiarRatio = config.defaultFamiliarRatio
                ),
                pool = mergedPool,
                customReason = "Top tracks from the ${startYear}s"
            )
        }

        // ---- 15. Genre Mixes (top 3 resolved genres with >= minValidPlaylistSize) ----
        val genericGenres = setOf("", "music", "local", "unknown", "audio")
        val topGenres = mergedPool
            .mapNotNull { cand ->
                val g = (context.trackMetadata[cand.track.id]?.resolvedGenre?.ifBlank { cand.track.genre }
                    ?: cand.track.genre).trim()
                g.takeIf { it.lowercase(Locale.ROOT) !in genericGenres }
            }
            .groupingBy { it }
            .eachCount()
            .entries
            .filter { it.value >= config.minValidPlaylistSize }
            .sortedByDescending { it.value }
            .take(3)
            .map { it.key }

        topGenres.forEach { genre ->
            val slug = genre.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_").trim('_')
            if (slug.isNotEmpty()) {
                tryUseCacheOrGenerate(
                    id = "genre_$slug",
                    title = "$genre Mix",
                    categoryTag = genre.uppercase(Locale.ROOT),
                    cadence = PlaylistRefreshCadence.WEEKLY,
                    request = RecommendationRequest(
                        playlistId = "genre_$slug",
                        targetSize = config.defaultTargetSize,
                        minSize = config.minValidPlaylistSize,
                        requiredGenre = genre,
                        familiarRatio = config.defaultFamiliarRatio
                    ),
                    pool = mergedPool,
                    customReason = "Curated $genre songs matching your taste"
                )
            }
        }

        return results
    }

    /**
     * Generates a Song Radio playlist seeded from any [seedTrack] through the shared engine.
     */
    fun generateSongRadio(
        seedTrack: Track,
        similarCandidates: List<RecommendationCandidate>,
        context: RecommendationContext
    ): RecommendationResult {
        val filtered = similarCandidates.filterNot { it.track.id == seedTrack.id }
        return engine.generate(
            request = RecommendationRequest(
                playlistId = "radio_${seedTrack.id}",
                targetSize = config.defaultTargetSize,
                minSize = 1, // Radio can still play even if fewer than 10 similar tracks exist
                familiarRatio = 0.35,
                seedTrackTitle = seedTrack.title
            ),
            candidates = filtered,
            context = context
        )
    }

    private fun mergeWithLibraryCandidates(
        external: List<RecommendationCandidate>,
        context: RecommendationContext
    ): List<RecommendationCandidate> {
        val byId = LinkedHashMap<String, RecommendationCandidate>()
        external.forEach { byId[it.track.id] = it }
        context.liked.forEach { l ->
            byId.putIfAbsent(l.id, RecommendationCandidate(track = l.toTrack()))
        }
        context.playlistTracks.forEach { p ->
            byId.putIfAbsent(p.trackId, RecommendationCandidate(track = p.toTrack()))
        }
        context.history.forEach { h ->
            byId.putIfAbsent(h.trackId, RecommendationCandidate(track = h.toTrack()))
        }
        return byId.values.toList()
    }

    private fun buildTopArtistsList(context: RecommendationContext): List<String> {
        val counts = LinkedHashMap<String, Double>()
        val display = LinkedHashMap<String, String>()
        context.favoriteArtists.forEachIndexed { idx, a ->
            val k = RecommendationEngine.normalizeArtistName(a)
            if (k.isNotEmpty()) {
                display.putIfAbsent(k, a.trim())
                counts[k] = (counts[k] ?: 0.0) + (6.0 - idx * 0.2).coerceAtLeast(2.0)
            }
        }
        context.liked.forEach { l ->
            TasteRecommendationEngine.extractArtists(l.artist).firstOrNull()?.let { a ->
                val k = RecommendationEngine.normalizeArtistName(a)
                if (k.isNotEmpty()) {
                    display.putIfAbsent(k, a)
                    counts[k] = (counts[k] ?: 0.0) + 3.0
                }
            }
        }
        context.history.forEach { h ->
            TasteRecommendationEngine.extractArtists(h.artist).firstOrNull()?.let { a ->
                val k = RecommendationEngine.normalizeArtistName(a)
                if (k.isNotEmpty()) {
                    display.putIfAbsent(k, a)
                    counts[k] = (counts[k] ?: 0.0) + 1.0
                }
            }
        }
        return counts.entries.sortedByDescending { it.value }.mapNotNull { display[it.key] }
    }

    private data class TasteCluster(
        val language: TrackLanguage?,
        val candidates: List<RecommendationCandidate>,
        val reason: String
    )

    private fun buildTasteClusters(
        context: RecommendationContext,
        pool: List<RecommendationCandidate>
    ): List<TasteCluster> {
        val clusters = mutableListOf<TasteCluster>()
        // Group user taste by confident playlist language so Daily Mix 1/2/3 stay cohesive
        for (lang in TrackLanguage.playlistLanguages) {
            val langPool = pool.filter { cand ->
                val meta = context.trackMetadata[cand.track.id]
                val effectiveLang = meta?.let { TrackLanguage.fromCode(it.language) }
                    ?.takeIf { it != TrackLanguage.UNKNOWN }
                    ?: cand.track.language
                effectiveLang == lang
            }
            if (langPool.size >= config.minValidPlaylistSize) {
                val topArtist = langPool
                    .map { TasteRecommendationEngine.extractArtists(it.track.artist).firstOrNull().orEmpty() }
                    .filter { it.isNotBlank() }
                    .groupingBy { it }
                    .eachCount()
                    .maxByOrNull { it.value }
                    ?.key
                val reason = if (topArtist != null) {
                    "Because you listen to $topArtist & ${lang.displayName} picks"
                } else {
                    "Your ${lang.displayName} taste cluster"
                }
                clusters += TasteCluster(language = lang, candidates = langPool, reason = reason)
            }
        }
        return clusters
    }

    private fun applyRecencyTrendingPopularity(
        pool: List<RecommendationCandidate>,
        context: RecommendationContext
    ): List<RecommendationCandidate> {
        val oneDayMs = 24.0 * 60.0 * 60.0 * 1000.0
        val activityByTrack = mutableMapOf<String, Double>()
        context.history.forEach { h ->
            val ageDays = max(0.0, (context.nowMs - h.playedAt).toDouble() / oneDayMs)
            // 7-day half-life so older plays weigh much less for Trending & Popular
            val w = 0.5.pow(ageDays / 7.0)
            activityByTrack[h.trackId] = (activityByTrack[h.trackId] ?: 0.0) + w
        }
        val maxAct = activityByTrack.values.maxOrNull()?.takeIf { it > 0.0 } ?: 1.0
        return pool.map { cand ->
            val localTrend = ((activityByTrack[cand.track.id] ?: 0.0) / maxAct).coerceIn(0.0, 1.0)
            cand.copy(popularityScore = max(cand.popularityScore, localTrend))
        }
    }

    private fun buildRecentlyAddedCandidates(context: RecommendationContext): List<RecommendationCandidate> {
        val items = LinkedHashMap<String, Pair<Track, Long>>()
        context.liked.forEach { l ->
            val prev = items[l.id]?.second ?: 0L
            if (l.likedAt > prev) items[l.id] = l.toTrack() to l.likedAt
        }
        context.playlistTracks.forEach { p ->
            val prev = items[p.trackId]?.second ?: 0L
            if (p.addedAt > prev) items[p.trackId] = p.toTrack() to p.addedAt
        }
        val sorted = items.values.sortedByDescending { it.second }
        val total = sorted.size.coerceAtLeast(1)
        return sorted.mapIndexed { idx, (track, _) ->
            RecommendationCandidate(
                track = track,
                popularityScore = (1.0 - idx.toDouble() / total).coerceIn(0.05, 1.0),
                seedReason = "Recently added to your library"
            )
        }
    }

    private fun filterForTimeSlot(
        pool: List<RecommendationCandidate>,
        context: RecommendationContext,
        isMorning: Boolean
    ): List<RecommendationCandidate> {
        val targetHours = if (isMorning) 5..11 else setOf(22, 23, 0, 1, 2, 3)
        val slotTrackIds = context.history
            .filter { it.hourOfDay in targetHours }
            .mapTo(HashSet()) { it.trackId }

        val targetMoods = if (isMorning) {
            setOf(TrackMood.CALM, TrackMood.CHEER_UP, TrackMood.FOCUS)
        } else {
            setOf(TrackMood.CALM, TrackMood.SLEEP, TrackMood.ROMANTIC, TrackMood.SAD)
        }

        return pool.filter { cand ->
            if (cand.track.id in slotTrackIds) return@filter true
            val meta = context.trackMetadata[cand.track.id] ?: return@filter false
            val moods = TrackMood.parseCsv(meta.moodsCsv)
            if (moods.any { it in targetMoods }) return@filter true
            if (isMorning) {
                meta.energy in 0.35f..0.75f
            } else {
                meta.energy in 0.05f..0.48f
            }
        }
    }
}
