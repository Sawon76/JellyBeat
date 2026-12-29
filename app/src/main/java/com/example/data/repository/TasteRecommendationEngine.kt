package com.example.data.repository

import androidx.compose.runtime.Immutable
import com.example.data.local.LikedTrackEntity
import com.example.data.local.PlayEngagementEvent
import com.example.data.local.PlayHistoryEntity
import com.example.data.local.PlayOrigin
import com.example.data.local.PlaylistTrackEntity
import com.example.data.local.SmartDownloadLearningState
import com.example.data.local.TrackMetadataEntity
import com.example.data.local.toLanguageClassification
import com.example.data.local.toTrack
import com.example.model.LanguageClassification
import com.example.model.Track
import com.example.model.TrackLanguage
import com.example.model.TrackSource
import java.util.Calendar
import java.util.Locale

enum class DayTimeSlot {
    MORNING,
    AFTERNOON,
    EVENING,
    NIGHT;

    companion object {
        fun fromHour(hour: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)): DayTimeSlot {
            return when (hour) {
                in 5..11 -> MORNING
                in 12..16 -> AFTERNOON
                in 17..20 -> EVENING
                else -> NIGHT
            }
        }
    }
}

data class DaylistMetadata(
    val timeSlot: DayTimeSlot,
    val greeting: String,
    val title: String,
    val subtitle: String,
    val badgeText: String
)

data class UserTasteProfile(
    val totalPlays: Int,
    val totalLikes: Int,
    val topArtists: List<String>,
    val timeSlotTopArtists: List<String>,
    val topGenres: List<String>,
    val topSeedTracks: List<Track>,
    val recentTrackIds: Set<String>
) {
    val hasTasteData: Boolean get() = totalPlays > 0 || totalLikes > 0 || topArtists.isNotEmpty()
    val isEstablished: Boolean get() = (totalPlays + totalLikes * 2 + topArtists.size) >= 4
    val fingerprint: String
        get() = "${topArtists.take(3).joinToString("|")}:$totalPlays:$totalLikes"
}

/**
 * Analyzes local play history + liked songs and produces time-of-day Daylist metadata
 * and Bangladesh/India-first or taste-personalized query plans for the Home feed.
 */
object TasteRecommendationEngine {

    private val artistSplitRegex = Regex(
        """\s*(?:,|&|feat\.?|ft\.?|featuring|with|x)\s*""",
        RegexOption.IGNORE_CASE
    )

    private val genericGenres = setOf(
        "music", "unknown", "local", "pop", "worldwide", "singer/songwriter", "soundtrack"
    )

    fun buildTasteProfile(
        history: List<PlayHistoryEntity>,
        liked: List<LikedTrackEntity>,
        timeSlot: DayTimeSlot,
        favoriteArtists: List<String> = emptyList(),
        engagementEvents: List<PlayEngagementEvent> = emptyList(),
        nowMs: Long = System.currentTimeMillis()
    ): UserTasteProfile {
        val cleanFavorites = favoriteArtists.map { it.trim() }.filter { it.isNotEmpty() }
        if (history.isEmpty() && liked.isEmpty() && cleanFavorites.isEmpty()) {
            return UserTasteProfile(
                totalPlays = 0,
                totalLikes = 0,
                topArtists = emptyList(),
                timeSlotTopArtists = emptyList(),
                topGenres = emptyList(),
                topSeedTracks = emptyList(),
                recentTrackIds = emptySet()
            )
        }

        val likedIds = liked.map { it.id }.toSet()
        val avgEngagementByTrack = engagementEvents
            .groupBy { it.trackId }
            .mapValues { (trackId, list) ->
                val isFav = trackId in likedIds
                list.map { effectiveEventWeight(it, isFav) }.average()
            }

        val artistScores = mutableMapOf<String, Double>()
        val artistCanonical = mutableMapOf<String, String>()
        val slotArtistScores = mutableMapOf<String, Double>()
        val genreScores = mutableMapOf<String, Double>()
        val genreCanonical = mutableMapOf<String, String>()
        val trackScores = mutableMapOf<String, Double>()
        val trackById = mutableMapOf<String, Track>()

        val oneDayMs = 24L * 60L * 60L * 1000L
        val sevenDaysMs = 7L * oneDayMs

        history.forEach { entry ->
            val ageMs = (nowMs - entry.playedAt).coerceAtLeast(0L)
            val recencyWeight = when {
                ageMs <= oneDayMs -> 2.0
                ageMs <= sevenDaysMs -> 1.4
                else -> 1.0
            }
            val engagementFactor = avgEngagementByTrack[entry.trackId] ?: 0.7
            val weightedPlay = recencyWeight * engagementFactor
            val track = entry.toTrack()
            trackById.putIfAbsent(track.id, track)
            trackScores[track.id] = (trackScores[track.id] ?: 0.0) + weightedPlay

            val entrySlot = DayTimeSlot.fromHour(entry.hourOfDay)
            val artists = extractArtists(entry.artist)
            artists.forEachIndexed { idx, artist ->
                val key = artist.lowercase()
                val primaryBoost = if (idx == 0) 1.0 else 0.55
                val score = weightedPlay * primaryBoost
                artistCanonical.putIfAbsent(key, artist)
                artistScores[key] = (artistScores[key] ?: 0.0) + score
                if (entrySlot == timeSlot) {
                    slotArtistScores[key] = (slotArtistScores[key] ?: 0.0) + score * 1.35
                }
            }

            val cleanGenre = entry.genre.trim()
            if (cleanGenre.isNotBlank() && cleanGenre.lowercase() !in genericGenres) {
                val gKey = cleanGenre.lowercase()
                genreCanonical.putIfAbsent(gKey, cleanGenre)
                genreScores[gKey] = (genreScores[gKey] ?: 0.0) + weightedPlay
            }
        }

        liked.forEach { entity ->
            val likeWeight = 2.5
            val track = entity.toTrack()
            trackById.putIfAbsent(track.id, track)
            trackScores[track.id] = (trackScores[track.id] ?: 0.0) + likeWeight

            extractArtists(entity.artist).forEachIndexed { idx, artist ->
                val key = artist.lowercase()
                val primaryBoost = if (idx == 0) 1.0 else 0.55
                artistCanonical.putIfAbsent(key, artist)
                artistScores[key] = (artistScores[key] ?: 0.0) + likeWeight * primaryBoost
            }

            val cleanGenre = entity.genre.trim()
            if (cleanGenre.isNotBlank() && cleanGenre.lowercase() !in genericGenres) {
                val gKey = cleanGenre.lowercase()
                genreCanonical.putIfAbsent(gKey, cleanGenre)
                genreScores[gKey] = (genreScores[gKey] ?: 0.0) + likeWeight
            }
        }

        cleanFavorites.forEachIndexed { idx, artist ->
            val key = artist.lowercase()
            val favoriteWeight = (4.0 - idx * 0.15).coerceAtLeast(2.2)
            artistCanonical.putIfAbsent(key, artist)
            artistScores[key] = (artistScores[key] ?: 0.0) + favoriteWeight
        }

        val sortedArtists = artistScores.entries
            .sortedByDescending { it.value }
            .mapNotNull { artistCanonical[it.key] }
            .take(8)

        val sortedSlotArtists = slotArtistScores.entries
            .sortedByDescending { it.value }
            .mapNotNull { artistCanonical[it.key] }
            .take(4)

        val sortedGenres = genreScores.entries
            .sortedByDescending { it.value }
            .mapNotNull { genreCanonical[it.key] }
            .take(5)

        val sortedSeedTracks = trackScores.entries
            .sortedByDescending { it.value }
            .mapNotNull { trackById[it.key] }
            .take(6)

        val recentIds = history.take(15).map { it.trackId }.toSet()

        return UserTasteProfile(
            totalPlays = history.size,
            totalLikes = liked.size,
            topArtists = sortedArtists,
            timeSlotTopArtists = sortedSlotArtists,
            topGenres = sortedGenres,
            topSeedTracks = sortedSeedTracks,
            recentTrackIds = recentIds
        )
    }

    fun buildDaylistMetadata(
        timeSlot: DayTimeSlot,
        taste: UserTasteProfile
    ): DaylistMetadata {
        val greeting = when (timeSlot) {
            DayTimeSlot.MORNING -> "Good morning"
            DayTimeSlot.AFTERNOON -> "Good afternoon"
            DayTimeSlot.EVENING -> "Good evening"
            DayTimeSlot.NIGHT -> "Good night"
        }

        val title = when (timeSlot) {
            DayTimeSlot.MORNING -> "Morning Acoustic Pulse"
            DayTimeSlot.AFTERNOON -> "Afternoon Groove Pulse"
            DayTimeSlot.EVENING -> "Evening Acoustic Pulse"
            DayTimeSlot.NIGHT -> "Night Acoustic Pulse"
        }

        val badgeText = when (timeSlot) {
            DayTimeSlot.MORNING -> "MORNING DAYLIST · FOR YOU"
            DayTimeSlot.AFTERNOON -> "AFTERNOON DAYLIST · FOR YOU"
            DayTimeSlot.EVENING -> "EVENING DAYLIST · FOR YOU"
            DayTimeSlot.NIGHT -> "NIGHT DAYLIST · FOR YOU"
        }

        val highlightArtists = (taste.timeSlotTopArtists + taste.topArtists)
            .distinctBy { it.lowercase() }
            .take(2)

        val subtitle = if (highlightArtists.isNotEmpty()) {
            val vibeWord = when (timeSlot) {
                DayTimeSlot.MORNING -> "morning"
                DayTimeSlot.AFTERNOON -> "afternoon"
                DayTimeSlot.EVENING -> "evening"
                DayTimeSlot.NIGHT -> "late-night"
            }
            "Made for your $vibeWord · Inspired by ${highlightArtists.joinToString(" & ")}"
        } else {
            when (timeSlot) {
                DayTimeSlot.MORNING -> "Fresh Bangla & Indian acoustics to start your morning"
                DayTimeSlot.AFTERNOON -> "Upbeat Bangla & Bollywood grooves for your afternoon"
                DayTimeSlot.EVENING -> "Soulful Bangla & Hindi melodies for your evening"
                DayTimeSlot.NIGHT -> "Mellow Bangla & Indian slow tracks for the night"
            }
        }

        return DaylistMetadata(
            timeSlot = timeSlot,
            greeting = greeting,
            title = title,
            subtitle = subtitle,
            badgeText = badgeText
        )
    }

    /**
     * Queries used for the top Daylist Hero Card.
     * - For first-time users: authentic Bangla & Indian mood songs tailored to Morning/Afternoon/Evening/Night.
     * - For returning users: blends their favorite artists (prioritizing time-of-day listening) with time-of-day moods.
     */
    fun daylistQueries(
        timeSlot: DayTimeSlot,
        taste: UserTasteProfile,
        refreshSeed: Int = 0
    ): List<Pair<String, String?>> {
        val moodSuffix = when (timeSlot) {
            DayTimeSlot.MORNING -> listOf("acoustic", "unplugged", "morning melody")
            DayTimeSlot.AFTERNOON -> listOf("hits", "pop", "chill")
            DayTimeSlot.EVENING -> listOf("romantic", "soulful", "acoustic")
            DayTimeSlot.NIGHT -> listOf("slow", "acoustic", "unplugged")
        }
        val chosenMood = moodSuffix[refreshSeed % moodSuffix.size]

        val defaultRegional: List<Pair<String, String?>> = when (timeSlot) {
            DayTimeSlot.MORNING -> listOf(
                "Arnob Bangla" to "IN",
                "Arijit Singh acoustic" to "IN",
                "Tahsan Bangla" to "IN",
                "Anuv Jain" to "IN"
            )
            DayTimeSlot.AFTERNOON -> listOf(
                "Pritom Hasan Bangla" to "IN",
                "Pritam Bollywood hits" to "IN",
                "Habib Wahid Bangla" to "IN",
                "Diljit Dosanjh" to "IN"
            )
            DayTimeSlot.EVENING -> listOf(
                "Anupam Roy Bangla" to "IN",
                "Shreya Ghoshal romantic" to "IN",
                "Minar Rahman Bangla" to "IN",
                "Atif Aslam" to "IN"
            )
            DayTimeSlot.NIGHT -> listOf(
                "Tahsan romantic Bangla" to "IN",
                "Arijit Singh sad romantic" to "IN",
                "James Nagar Baul" to "IN",
                "Darshan Raval" to "IN"
            )
        }

        if (!taste.hasTasteData) {
            return rotateList(defaultRegional, refreshSeed).take(3)
        }

        val personalizedArtists = (taste.timeSlotTopArtists + taste.topArtists)
            .distinctBy { it.lowercase() }
            .take(3)

        val queries = mutableListOf<Pair<String, String?>>()
        personalizedArtists.forEachIndexed { idx, artist ->
            val q = if (idx == 0) "$artist $chosenMood" else artist
            queries.add(q to "IN")
        }
        taste.topGenres.firstOrNull()?.let { genre ->
            queries.add("$genre $chosenMood" to "IN")
        }
        if (queries.size < 3) {
            queries.addAll(rotateList(defaultRegional, refreshSeed).take(3 - queries.size))
        }
        return queries.distinctBy { it.first.lowercase() }.take(3)
    }

    /**
     * Trending & most popular songs shelf shown to all users alongside personalized shelves.
     */
    fun trendingPopularShelfSpec(refreshSeed: Int = 0): HomeShelfSpec {
        return HomeShelfSpec(
            title = "Trending & Most Popular",
            subtitle = "Viral charts, top global & regional hits right now",
            queries = rotateList(
                listOf(
                    "trending songs top hits" to "IN",
                    "most popular songs global top 50" to "US",
                    "top viral Bangla Hindi songs" to "IN",
                    "most played pop hits" to "US",
                    "top trending Bollywood songs" to "IN"
                ),
                refreshSeed
            ).take(3)
        )
    }

    /**
     * Initial Bangladesh + India curated shelves for first-time users (or fallback shelves).
     */
    fun regionalFirstTimeShelfSpecs(refreshSeed: Int = 0): List<HomeShelfSpec> {
        return listOf(
            HomeShelfSpec(
                title = "Bangla Hits & Classics",
                subtitle = "Dhaka & Kolkata favorites, melody & pop",
                queries = rotateList(
                    listOf(
                        "Tahsan Bangla" to "IN",
                        "Minar Rahman" to "IN",
                        "Habib Wahid" to "IN",
                        "Pritom Hasan" to "IN",
                        "Coke Studio Bangla" to "IN",
                        "Imran Mahmudul" to "IN"
                    ),
                    refreshSeed
                ).take(3)
            ),
            HomeShelfSpec(
                title = "Trending in India",
                subtitle = "Top Bollywood, Hindi & Punjabi favorites",
                queries = rotateList(
                    listOf(
                        "Arijit Singh" to "IN",
                        "Pritam Bollywood" to "IN",
                        "Shreya Ghoshal" to "IN",
                        "Vishal Mishra" to "IN",
                        "Diljit Dosanjh" to "IN",
                        "Karan Aujla" to "IN"
                    ),
                    refreshSeed
                ).take(3)
            ),
            HomeShelfSpec(
                title = "Bangla Band & Indie",
                subtitle = "Artcell, Warfaze, Fossils, Arnob & acoustic gems",
                queries = rotateList(
                    listOf(
                        "Artcell" to "IN",
                        "Warfaze" to "IN",
                        "Shironamhin" to "IN",
                        "Anupam Roy" to "IN",
                        "Fossils Rupam Islam" to "IN",
                        "Arnob" to "IN"
                    ),
                    refreshSeed
                ).take(3)
            ),
            HomeShelfSpec(
                title = "Soulful Hindi & Deshi Chill",
                subtitle = "Romantic unplugged, indie & timeless vocals",
                queries = rotateList(
                    listOf(
                        "Atif Aslam" to "IN",
                        "Anuv Jain" to "IN",
                        "Jubin Nautiyal" to "IN",
                        "A R Rahman Hindi" to "IN",
                        "Aditya Rikhari" to "IN",
                        "Mohit Chauhan" to "IN"
                    ),
                    refreshSeed
                ).take(3)
            )
        )
    }

    fun extractArtists(rawArtist: String): List<String> {
        return rawArtist
            .split(artistSplitRegex)
            .map { it.trim() }
            .filter {
                it.isNotBlank() &&
                    !it.equals("Unknown Artist", ignoreCase = true) &&
                    !it.equals("Various Artists", ignoreCase = true)
            }
    }

    fun todayDayKey(nowMs: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        return String.format(
            Locale.US,
            "%04d-%02d-%02d",
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun dailySeed(nowMs: Long = System.currentTimeMillis()): Int {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        return cal.get(Calendar.YEAR) * 366 + cal.get(Calendar.DAY_OF_YEAR)
    }

    fun hasOneDayElapsedSinceFirstPlay(
        firstPlayMs: Long,
        history: List<PlayHistoryEntity>,
        liked: List<LikedTrackEntity>,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (history.isEmpty() && liked.isEmpty()) return false
        val oneDayMs = 24L * 60L * 60L * 1000L
        if (firstPlayMs > 0L && (nowMs - firstPlayMs) >= oneDayMs) return true
        return history.any { (nowMs - it.playedAt) >= oneDayMs }
    }

    /**
     * Classifies a track's language using [TrackLanguageClassifier] (never guessing from artist
     * name alone and never defaulting Latin script to English).
     */
    fun detectLanguage(
        track: Track,
        metadata: TrackMetadataEntity? = null
    ): String {
        val classification = resolveLanguageClassification(track, metadata)
        return classification.language.displayName
    }

    fun resolveLanguageClassification(
        track: Track,
        metadata: TrackMetadataEntity? = null
    ): LanguageClassification {
        if (metadata != null) {
            val stored = metadata.toLanguageClassification()
            if (stored.language != TrackLanguage.UNKNOWN || stored.source == com.example.model.LanguageSource.MANUAL) {
                return stored
            }
        }
        if (track.language != TrackLanguage.UNKNOWN || track.languageSource == com.example.model.LanguageSource.MANUAL) {
            return LanguageClassification(
                language = track.language,
                confidence = track.languageConfidence,
                source = track.languageSource
            )
        }
        return TrackLanguageClassifier.classify(track)
    }

    fun classifyMood(track: Track): String? {
        val text = "${track.genre} ${track.title} ${track.album}".lowercase(Locale.ROOT)
        return when {
            listOf("calm", "chill", "lofi", "lo-fi", "acoustic", "unplugged", "ambient", "sleep", "slow", "soft", "ballad")
                .any { it in text } -> "Calm"
            listOf("dance", "edm", "club", "party", "dj", "remix", "disco", "electronic", "house", "hip hop", "rap", "trap")
                .any { it in text } -> "Dance"
            listOf("happy", "cheer", "feel good", "sunshine", "upbeat", "joy", "smile", "bright", "pop", "summer")
                .any { it in text } -> "Cheer Up"
            else -> null
        }
    }

    fun buildArtistPlaylistSpecs(
        favoriteArtists: List<String>,
        topArtists: List<String>,
        daySeed: Int
    ): List<SuggestedPlaylistSpec> {
        val chosenArtists = (favoriteArtists + topArtists)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase(Locale.ROOT) }

        val specs = mutableListOf<SuggestedPlaylistSpec>()

        if (chosenArtists.size >= 2) {
            val radioArtists = rotateList(chosenArtists, daySeed).take(4)
            specs += SuggestedPlaylistSpec(
                id = "artists_radio",
                title = "Your Artists Mix",
                subtitle = "Songs by ${radioArtists.take(3).joinToString(", ")} & similar",
                categoryTag = "ARTISTS",
                seedTracks = emptyList(),
                queries = radioArtists.take(3).map { "$it top songs" to "IN" },
                useSimilarFromTopSeed = false
            )
        }

        chosenArtists.take(2).forEach { artist ->
            val slug = artist.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_").trim('_')
            specs += SuggestedPlaylistSpec(
                id = "artist_$slug",
                title = "Best of $artist",
                subtitle = "Top tracks & similar songs inspired by $artist",
                categoryTag = "ARTIST",
                seedTracks = emptyList(),
                queries = rotateList(
                    listOf(
                        "$artist top songs" to "IN",
                        "$artist hits" to "IN",
                        "$artist best songs" to "IN"
                    ),
                    daySeed
                ).take(2),
                useSimilarFromTopSeed = false
            )
        }

        val trending = trendingPopularShelfSpec(daySeed)
        specs += SuggestedPlaylistSpec(
            id = "trending_popular_mix",
            title = "Trending & Popular",
            subtitle = "Most popular & viral songs right now",
            categoryTag = "TRENDING",
            seedTracks = emptyList(),
            queries = trending.queries,
            useSimilarFromTopSeed = false
        )

        return specs
    }

    fun buildDailyPlaylistSpecs(
        history: List<PlayHistoryEntity>,
        liked: List<LikedTrackEntity>,
        taste: UserTasteProfile,
        daySeed: Int,
        trackMetadata: Map<String, TrackMetadataEntity> = emptyMap()
    ): List<SuggestedPlaylistSpec> {
        val userTracks = (liked.map { it.toTrack() } + history.map { it.toTrack() })
            .filter { it.source == TrackSource.MUSIC_CATALOG }
            .distinctBy { it.id }

        val classifiedUserTracks = userTracks.map { track ->
            val cls = resolveLanguageClassification(track, trackMetadata[track.id])
            track.copy(
                language = cls.language,
                languageConfidence = cls.confidence,
                languageSource = cls.source
            ) to cls
        }

        // Only count confident, supported playlist languages (UNKNOWN / low-confidence are excluded)
        val langCounts = classifiedUserTracks
            .filter { (_, cls) ->
                cls.language.isPlaylistLanguage &&
                    TrackLanguageClassifier.matchesLanguageHardFilter(cls, cls.language)
            }
            .groupingBy { (_, cls) -> cls.language }
            .eachCount()

        val orderedLanguages = langCounts.entries
            .sortedByDescending { it.value }
            .map { it.key }
            .ifEmpty { TrackLanguage.playlistLanguages }

        val specs = mutableListOf<SuggestedPlaylistSpec>()

        // 1. Loved & Similar Daily Mix
        val artistQueries = taste.topArtists.take(3).map { it to "IN" }
            .ifEmpty { listOf("Arijit Singh" to "IN", "Tahsan Bangla" to "IN") }
        specs += SuggestedPlaylistSpec(
            id = "daily_loved_mix",
            title = "Daily Loved & Similar",
            subtitle = if (taste.topArtists.isNotEmpty()) {
                "Your favorites + similar picks to ${taste.topArtists.take(2).joinToString(" & ")}"
            } else {
                "Refreshed daily from songs you love"
            },
            categoryTag = "FOR YOU",
            seedTracks = taste.topSeedTracks.take(4),
            queries = rotateList(artistQueries, daySeed).take(3),
            useSimilarFromTopSeed = true
        )

        // 2. Language-based playlists (HARD filter: English, Hindi, Bangla; never cross-filled)
        val targetLanguages = (orderedLanguages + TrackLanguage.playlistLanguages).distinct()
        targetLanguages.forEach { lang ->
            val langUserTracks = classifiedUserTracks
                .filter { (_, cls) -> TrackLanguageClassifier.matchesLanguageHardFilter(cls, lang) }
                .map { it.first }
                .take(8)
            val langQueries = when (lang) {
                TrackLanguage.BANGLA -> rotateList(
                    listOf(
                        "Bangla hit songs" to "IN",
                        "Coke Studio Bangla" to "IN",
                        "Tahsan Arnob Bangla" to "IN",
                        "Pritom Hasan Minar Bangla" to "IN"
                    ),
                    daySeed
                ).take(3)
                TrackLanguage.HINDI -> rotateList(
                    listOf(
                        "Bollywood romantic hits" to "IN",
                        "Arijit Singh Pritam Hindi" to "IN",
                        "Trending Hindi songs" to "IN",
                        "Anuv Jain Vishal Mishra" to "IN"
                    ),
                    daySeed
                ).take(3)
                TrackLanguage.ENGLISH -> rotateList(
                    listOf(
                        "Top English pop hits" to "US",
                        "English acoustic indie hits" to "US",
                        "Billboard hot 100 songs" to "US"
                    ),
                    daySeed
                ).take(3)
                else -> emptyList()
            }
            if (langQueries.isNotEmpty()) {
                specs += SuggestedPlaylistSpec(
                    id = "lang_${lang.code}",
                    title = "${lang.displayName} Favorites",
                    subtitle = "Verified ${lang.displayName} songs tailored to your taste",
                    categoryTag = lang.displayName.uppercase(Locale.ROOT),
                    seedTracks = langUserTracks,
                    queries = langQueries,
                    useSimilarFromTopSeed = langUserTracks.isNotEmpty(),
                    requiredLanguage = lang
                )
            }
        }

        // 3. Mood & Genre playlists (Calm, Dance, Cheer Up)
        val primaryLang = orderedLanguages.firstOrNull()?.displayName ?: TrackLanguage.BANGLA.displayName
        val moodDefinitions = listOf(
            Triple(
                "Calm",
                "Acoustic, mellow & chill tracks to unwind",
                listOf(
                    "calm acoustic $primaryLang" to "IN",
                    "chill unplugged songs" to "IN",
                    "soft relaxing melodies" to "IN"
                )
            ),
            Triple(
                "Dance",
                "Upbeat grooves, party & high-energy beats",
                listOf(
                    "dance party hits $primaryLang" to "IN",
                    "upbeat Bollywood dance" to "IN",
                    "electronic pop dance hits" to "US"
                )
            ),
            Triple(
                "Cheer Up",
                "Feel-good & uplifting songs to lift your mood",
                listOf(
                    "feel good happy songs $primaryLang" to "IN",
                    "upbeat cheerful indie pop" to "IN",
                    "happy morning vibes music" to "US"
                )
            )
        )

        moodDefinitions.forEach { (mood, desc, baseQueries) ->
            val moodUserTracks = userTracks.filter { classifyMood(it) == mood }.take(4)
            specs += SuggestedPlaylistSpec(
                id = "mood_${mood.lowercase(Locale.ROOT).replace(" ", "_")}",
                title = "$mood Mix",
                subtitle = desc,
                categoryTag = mood.uppercase(Locale.ROOT),
                seedTracks = moodUserTracks,
                queries = rotateList(baseQueries, daySeed).take(3),
                useSimilarFromTopSeed = false
            )
        }

        return specs
    }

    fun computePlayWeight(
        origin: PlayOrigin,
        playedFull: Boolean,
        isFavorite: Boolean
    ): Double = when (origin) {
        PlayOrigin.SEARCH -> if (playedFull) 1.0 else 0.45
        PlayOrigin.HOME -> if (playedFull) 0.9 else 0.4
        PlayOrigin.QUEUE -> when {
            playedFull && isFavorite -> 0.9
            playedFull -> 0.7
            else -> 0.3
        }
        PlayOrigin.DISCOVER -> when {
            isFavorite && playedFull -> 0.85
            isFavorite -> 0.55
            playedFull -> 0.45
            else -> 0.08
        }
    }

    private fun effectiveEventWeight(event: PlayEngagementEvent, isCurrentlyFavorite: Boolean): Double {
        return computePlayWeight(
            origin = event.origin,
            playedFull = event.playedFull,
            isFavorite = event.isFavorite || isCurrentlyFavorite
        )
    }

    private val nearDuplicateRegex = Regex(
        """\s*[\(\[]\s*(?:remix|live|acoustic|unplugged|slowed|reverb|sped up|official.*|audio|lyrics?|video|version|edit)\s*[\)\]]""",
        RegexOption.IGNORE_CASE
    )

    internal fun normalizedTitleKey(title: String): String {
        return title.replace(nearDuplicateRegex, "")
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9\\u0980-\\u09ff\\u0900-\\u097f]"), "")
            .trim()
    }

    /**
     * Full Smart Downloads v2 selection engine implementing:
     * 1. Positive & negative scoring signals
     * 2. Hard exclusions (manual duplicates, blocked, >15m long, skip-rate >60%, explicit filter, 14d cooldown)
     * 3. Smart fill (70% favorites / 20% recent / 10% discovery, max 4/artist, near-duplicate guard, album affinity)
     * 4. Stable 10-20% rotation, decay cleanup (>30d unplayed), liked protection
     * 5. Cold start (<20 plays)
     * 6. Per-track human-readable explanation reasons & offline hit-rate tuning
     */
    fun selectSmartDownloadTracks(
        history: List<PlayHistoryEntity>,
        liked: List<LikedTrackEntity>,
        userPlaylistTracks: List<PlaylistTrackEntity> = emptyList(),
        events: List<PlayEngagementEvent> = emptyList(),
        learningState: SmartDownloadLearningState = SmartDownloadLearningState(),
        existingSmartIds: Set<String> = emptySet(),
        manualDownloadIds: Set<String> = emptySet(),
        alreadyDownloadedIds: Set<String> = emptySet(),
        pinnedIds: Set<String> = emptySet(),
        blockedTrackIds: Set<String> = emptySet(),
        blockedArtists: Set<String> = emptySet(),
        skipExplicit: Boolean = false,
        favoriteArtists: List<String> = emptyList(),
        discoveryCandidates: List<Track> = emptyList(),
        coldStartCandidates: List<Track> = emptyList(),
        currentTimeSlot: DayTimeSlot = DayTimeSlot.fromHour(),
        limit: Int,
        nowMs: Long = System.currentTimeMillis()
    ): SmartDownloadPlan {
        if (limit <= 0) {
            return SmartDownloadPlan(emptyList(), emptyList(), existingSmartIds, emptyMap())
        }

        val oneDayMs = 24L * 60L * 60L * 1000L
        val sevenDaysMs = 7L * oneDayMs
        val thirtyDaysMs = 30L * oneDayMs
        val ninetyDaysMs = 90L * oneDayMs
        val cooldownWindowMs = 14L * oneDayMs
        val maxPodcastDurationMs = 15L * 60L * 1000L

        val likedMap = liked.associateBy { it.id }
        val likedIds = likedMap.keys
        val userPlaylistTrackIds = userPlaylistTracks.map { it.trackId }.toSet()

        // Collect all candidate tracks (catalog only)
        val candidates = linkedMapOf<String, Track>()
        liked.forEach { e ->
            val t = e.toTrack()
            if (t.source == TrackSource.MUSIC_CATALOG) candidates.putIfAbsent(t.id, t)
        }
        userPlaylistTracks.forEach { e ->
            val t = e.toTrack()
            if (t.source == TrackSource.MUSIC_CATALOG) candidates.putIfAbsent(t.id, t)
        }
        history.forEach { e ->
            val t = e.toTrack()
            if (t.source == TrackSource.MUSIC_CATALOG) candidates.putIfAbsent(t.id, t)
        }
        discoveryCandidates.forEach { t ->
            if (t.source == TrackSource.MUSIC_CATALOG) candidates.putIfAbsent(t.id, t)
        }
        coldStartCandidates.forEach { t ->
            if (t.source == TrackSource.MUSIC_CATALOG) candidates.putIfAbsent(t.id, t)
        }

        // Artist & Album affinity from liked/history
        val lovedArtistCounts = mutableMapOf<String, Int>()
        val lovedAlbumCounts = mutableMapOf<String, Int>()
        favoriteArtists.forEach { a ->
            val k = a.trim().lowercase(Locale.ROOT)
            if (k.isNotEmpty()) lovedArtistCounts[k] = (lovedArtistCounts[k] ?: 0) + 3
        }
        liked.forEach { l ->
            extractArtists(l.artist).forEach { a ->
                val k = a.lowercase(Locale.ROOT)
                lovedArtistCounts[k] = (lovedArtistCounts[k] ?: 0) + 2
            }
            val alb = l.album.trim().lowercase(Locale.ROOT)
            if (alb.isNotEmpty() && alb != "unknown album") {
                lovedAlbumCounts[alb] = (lovedAlbumCounts[alb] ?: 0) + 1
            }
        }

        val eventsByTrack = events.groupBy { it.trackId }
        val historyByTrack = history.groupBy { it.trackId }

        // Offline hit-rate tuning multiplier (adjusts discovery/recency bonus smoothly)
        val offlineHitRate = if (learningState.offlineSmartPlays >= 5) {
            (learningState.offlineSmartCompletions.toDouble() / learningState.offlineSmartPlays.toDouble())
                .coerceIn(0.0, 1.0)
        } else {
            0.7
        }
        val discoveryTuning = 0.7 + offlineHitRate * 0.6

        val isColdStart = history.size < 20 && events.size < 20

        data class ScoredCandidate(
            val track: Track,
            val score: Double,
            val bucket: String, // "fav", "recent", "discovery"
            val reason: String,
            val isPinned: Boolean,
            val isLiked: Boolean,
            val isDecayed: Boolean
        )

        val scoredList = mutableListOf<ScoredCandidate>()

        candidates.values.forEach { track ->
            val isPinned = track.id in pinnedIds
            val isLiked = track.id in likedIds
            val inUserPlaylist = track.id in userPlaylistTrackIds

            // Section 2: Hard exclusions
            if (track.id.isBlank() || track.title.isBlank()) return@forEach
            if (track.id in manualDownloadIds) return@forEach
            if (track.id in blockedTrackIds) return@forEach
            if (track.artist.lowercase(Locale.ROOT) in blockedArtists) return@forEach
            if (skipExplicit && track.isExplicit) return@forEach
            if (!isPinned && !isLiked && track.durationMs > maxPodcastDurationMs) return@forEach

            val trackEvents = eventsByTrack[track.id].orEmpty()
            val trackHistory = historyByTrack[track.id].orEmpty()

            val lastPlayedMs = maxOf(
                trackEvents.maxOfOrNull { it.timestampMs } ?: 0L,
                trackHistory.maxOfOrNull { it.playedAt } ?: 0L
            )
            val likedAtMs = likedMap[track.id]?.likedAt ?: 0L

            // 14-day removal cooldown (unless user played or liked again after removal)
            val removedAt = learningState.cooldownRemovedAtMs[track.id]
            if (!isPinned && removedAt != null && (nowMs - removedAt) < cooldownWindowMs) {
                val reEngaged = lastPlayedMs > removedAt || likedAtMs > removedAt
                if (!reEngaged) return@forEach
            }

            val totalPlays = maxOf(trackEvents.size, trackHistory.size)
            val earlySkips = trackEvents.count { it.earlySkip }
            if (!isPinned && totalPlays >= 5 && (earlySkips.toDouble() / totalPlays.toDouble()) > 0.60) {
                return@forEach
            }

            val fullPlays = trackEvents.count { it.playedFull }
            val fullPlayRate = if (trackEvents.isNotEmpty()) fullPlays.toDouble() / trackEvents.size.toDouble() else 0.0
            val plays7d = maxOf(
                trackEvents.count { (nowMs - it.timestampMs) <= sevenDaysMs },
                trackHistory.count { (nowMs - it.playedAt) <= sevenDaysMs }
            )
            val plays30d = maxOf(
                trackEvents.count { (nowMs - it.timestampMs) <= thirtyDaysMs },
                trackHistory.count { (nowMs - it.playedAt) <= thirtyDaysMs }
            )

            // Same-session replays
            val sameSessionReplays = trackEvents
                .filter { it.sessionId > 0L }
                .groupingBy { it.sessionId }
                .eachCount()
                .values
                .sumOf { (it - 1).coerceAtLeast(0) }

            // Time-of-day context match
            val slotPlays = trackEvents.count { DayTimeSlot.fromHour(it.hourOfDay) == currentTimeSlot } +
                trackHistory.count { DayTimeSlot.fromHour(it.hourOfDay) == currentTimeSlot }
            val contextBonus = when {
                slotPlays >= 3 -> 10.0
                slotPlays >= 1 -> 5.0
                else -> 0.0
            }

            // Recency bonus (0-20, decaying over 30 days)
            val daysSinceLastPlay = if (lastPlayedMs > 0L) {
                ((nowMs - lastPlayedMs).coerceAtLeast(0L).toDouble() / oneDayMs.toDouble())
            } else {
                999.0
            }
            val recencyBonus = if (lastPlayedMs > 0L && daysSinceLastPlay <= 30.0) {
                (20.0 * (1.0 - daysSinceLastPlay / 30.0)) * discoveryTuning
            } else {
                0.0
            }

            // Artist & album affinity
            val artistAffinity = extractArtists(track.artist).maxOfOrNull { a ->
                val count = lovedArtistCounts[a.lowercase(Locale.ROOT)] ?: 0
                (count * 3.0).coerceAtMost(12.0)
            } ?: 0.0
            val albumKey = track.album.trim().lowercase(Locale.ROOT)
            val albumBonus = if ((lovedAlbumCounts[albumKey] ?: 0) >= 2 && !isLiked) 8.0 else 0.0

            val consecutiveSkips = learningState.consecutiveSkips[track.id] ?: 0
            val consecutivePenalty = if (consecutiveSkips >= 3) 40.0 else 0.0
            val stale90Penalty = if (!isLiked && lastPlayedMs > 0L && (nowMs - lastPlayedMs) > ninetyDaysMs) 30.0 else 0.0

            var score = 0.0
            if (isPinned) score += 1000.0
            if (isLiked) score += 50.0
            if (inUserPlaylist) score += 30.0
            score += (fullPlays * 10.0).coerceAtMost(50.0)
            score += (plays30d * 5.0).coerceAtMost(50.0)
            score += fullPlayRate * 20.0
            if (plays7d >= 3) score += 15.0
            score += (sameSessionReplays * 10.0).coerceAtMost(20.0)
            score += recencyBonus
            score += contextBonus
            score += artistAffinity * discoveryTuning
            score += albumBonus
            score -= (earlySkips * 20.0)
            score -= consecutivePenalty
            score -= stale90Penalty

            // Cold start bonus for onboarding artists / popular candidates
            if (isColdStart && totalPlays == 0) {
                if (artistAffinity > 0.0) score += 25.0 else if (track in coldStartCandidates) score += 15.0
            }

            val isDecayed = !isPinned && !isLiked && (
                (lastPlayedMs > 0L && (nowMs - lastPlayedMs) > thirtyDaysMs) ||
                    consecutiveSkips >= 3
                )

            // Skip completely negative / zero-signal tracks unless cold-start or liked/pinned
            if (!isPinned && !isLiked && !isColdStart && score <= 0.0 && totalPlays == 0 && artistAffinity <= 0.0) {
                return@forEach
            }

            val bucket = when {
                isPinned || isLiked || inUserPlaylist || plays7d >= 3 || fullPlays >= 2 -> "fav"
                totalPlays > 0 -> "recent"
                else -> "discovery"
            }

            val reason = when {
                isPinned -> "Pinned by you"
                isLiked -> "Because you liked it"
                inUserPlaylist -> "In your playlist"
                plays7d >= 3 || plays30d >= 3 -> "You play this often"
                contextBonus >= 5.0 -> "Matches your time of day"
                artistAffinity > 0.0 -> "From an artist you love"
                else -> "Popular in your region"
            }

            scoredList += ScoredCandidate(
                track = track,
                score = score,
                bucket = bucket,
                reason = reason,
                isPinned = isPinned,
                isLiked = isLiked,
                isDecayed = isDecayed
            )
        }

        val scoreById = scoredList.associateBy { it.track.id }

        // Section 4: Stable rotation (keep valid existing Smart Downloads except decayed & bottom 20% churn)
        val validExisting = existingSmartIds
            .mapNotNull { scoreById[it] }
            .filter { !it.isDecayed || it.isPinned || it.isLiked }
            .sortedByDescending { it.score }

        val maxChurn = maxOf(1, (limit * 0.20).toInt())
        val protectedExistingCount = (validExisting.size - maxChurn).coerceAtLeast(0)
        val protectedExistingIds = validExisting
            .take(protectedExistingCount)
            .map { it.track.id }
            .toSet()

        // Section 3: Smart Fill (Pinned -> 70% favorites, 20% recent, 10% discovery; artist cap 4; near-duplicate filter)
        val selected = mutableListOf<ScoredCandidate>()
        val selectedIds = mutableSetOf<String>()
        val artistCounts = mutableMapOf<String, Int>()
        val seenNormTitles = mutableSetOf<String>()

        fun canSelect(cand: ScoredCandidate): Boolean {
            if (cand.track.id in selectedIds) return false
            if (selected.size >= limit) return false
            if (!cand.isPinned) {
                val primaryArtist = extractArtists(cand.track.artist).firstOrNull()?.lowercase(Locale.ROOT)
                    ?: cand.track.artist.lowercase(Locale.ROOT)
                if ((artistCounts[primaryArtist] ?: 0) >= 4) return false

                val norm = normalizedTitleKey(cand.track.title)
                val specificallyPlayed = cand.track.id in historyByTrack || cand.isLiked
                if (norm.isNotEmpty() && norm in seenNormTitles && !specificallyPlayed) return false
            }
            return true
        }

        fun addCandidate(cand: ScoredCandidate) {
            selected += cand
            selectedIds += cand.track.id
            val primaryArtist = extractArtists(cand.track.artist).firstOrNull()?.lowercase(Locale.ROOT)
                ?: cand.track.artist.lowercase(Locale.ROOT)
            artistCounts[primaryArtist] = (artistCounts[primaryArtist] ?: 0) + 1
            val norm = normalizedTitleKey(cand.track.title)
            if (norm.isNotEmpty()) seenNormTitles += norm
        }

        // 1) Always keep pinned tracks first
        scoredList.filter { it.isPinned }.sortedByDescending { it.score }.forEach {
            if (canSelect(it)) addCandidate(it)
        }

        // 2) Keep protected existing tracks (protecting liked & top-scored stability)
        validExisting.filter { it.track.id in protectedExistingIds }.forEach {
            if (canSelect(it)) addCandidate(it)
        }

        // 3) Smart fill remaining slots with 70% fav / 20% recent / 10% discovery target quotas
        val favQuota = (limit * 0.70).toInt().coerceAtLeast(1)
        val recentQuota = (limit * 0.20).toInt()
        val discoveryQuota = (limit - favQuota - recentQuota).coerceAtLeast(0)

        val sortedFav = scoredList.filter { it.bucket == "fav" && !it.isDecayed }.sortedByDescending { it.score }
        val sortedRecent = scoredList.filter { it.bucket == "recent" && !it.isDecayed }.sortedByDescending { it.score }
        val sortedDiscovery = scoredList.filter { it.bucket == "discovery" }.sortedByDescending { it.score }

        var favAdded = selected.count { it.bucket == "fav" }
        for (c in sortedFav) {
            if (selected.size >= limit || favAdded >= favQuota) break
            if (canSelect(c)) {
                addCandidate(c)
                favAdded++
            }
        }
        var recentAdded = selected.count { it.bucket == "recent" }
        for (c in sortedRecent) {
            if (selected.size >= limit || recentAdded >= recentQuota) break
            if (canSelect(c)) {
                addCandidate(c)
                recentAdded++
            }
        }
        var discAdded = selected.count { it.bucket == "discovery" }
        for (c in sortedDiscovery) {
            if (selected.size >= limit || discAdded >= discoveryQuota) break
            if (canSelect(c)) {
                addCandidate(c)
                discAdded++
            }
        }

        // 4) Backfill any remaining slots up to limit by highest overall score
        scoredList.filter { !it.isDecayed }.sortedByDescending { it.score }.forEach { c ->
            if (selected.size >= limit) return@forEach
            if (canSelect(c)) addCandidate(c)
        }

        val targetTracks = selected.take(limit).map { it.track }
        val targetIds = targetTracks.map { it.id }.toSet()
        val toDownload = targetTracks.filter { it.id !in alreadyDownloadedIds }
        val toRemoveIds = existingSmartIds - targetIds
        val reasons = selected.take(limit).associate { it.track.id to it.reason }

        return SmartDownloadPlan(
            targetTracks = targetTracks,
            toDownload = toDownload,
            toRemoveIds = toRemoveIds,
            reasons = reasons
        )
    }

    /**
     * Legacy rank helper kept for compatibility.
     */
    fun rankLovedTracks(
        history: List<PlayHistoryEntity>,
        liked: List<LikedTrackEntity>,
        blockedArtists: Set<String>,
        limit: Int,
        nowMs: Long = System.currentTimeMillis()
    ): List<Track> {
        if (limit <= 0) return emptyList()
        val oneDayMs = 24L * 60L * 60L * 1000L
        val sevenDaysMs = 7L * oneDayMs

        val scores = mutableMapOf<String, Double>()
        val trackById = mutableMapOf<String, Track>()

        history.forEach { entry ->
            val track = entry.toTrack()
            if (track.source != TrackSource.MUSIC_CATALOG) return@forEach
            if (track.artist.lowercase(Locale.ROOT) in blockedArtists) return@forEach
            val ageMs = (nowMs - entry.playedAt).coerceAtLeast(0L)
            val recency = when {
                ageMs <= oneDayMs -> 2.2
                ageMs <= sevenDaysMs -> 1.5
                else -> 1.0
            }
            trackById.putIfAbsent(track.id, track)
            scores[track.id] = (scores[track.id] ?: 0.0) + recency
        }

        liked.forEach { entry ->
            val track = entry.toTrack()
            if (track.source != TrackSource.MUSIC_CATALOG) return@forEach
            if (track.artist.lowercase(Locale.ROOT) in blockedArtists) return@forEach
            trackById.putIfAbsent(track.id, track)
            scores[track.id] = (scores[track.id] ?: 0.0) + 3.5
        }

        return scores.entries
            .sortedByDescending { it.value }
            .mapNotNull { trackById[it.key] }
            .take(limit)
    }

    val curatedOnboardingArtists: List<ArtistSuggestion> = listOf(
        // Bangla
        ArtistSuggestion("Tahsan", "Bangla"),
        ArtistSuggestion("Arnob", "Bangla"),
        ArtistSuggestion("Pritom Hasan", "Bangla"),
        ArtistSuggestion("Minar Rahman", "Bangla"),
        ArtistSuggestion("Habib Wahid", "Bangla"),
        ArtistSuggestion("Artcell", "Bangla"),
        ArtistSuggestion("Warfaze", "Bangla"),
        ArtistSuggestion("Shironamhin", "Bangla"),
        ArtistSuggestion("Anupam Roy", "Bangla"),
        ArtistSuggestion("James", "Bangla"),
        ArtistSuggestion("Coke Studio Bangla", "Bangla"),
        ArtistSuggestion("Imran Mahmudul", "Bangla"),
        // Hindi
        ArtistSuggestion("Arijit Singh", "Hindi"),
        ArtistSuggestion("Shreya Ghoshal", "Hindi"),
        ArtistSuggestion("Pritam", "Hindi"),
        ArtistSuggestion("Atif Aslam", "Hindi"),
        ArtistSuggestion("A.R. Rahman", "Hindi"),
        ArtistSuggestion("Jubin Nautiyal", "Hindi"),
        ArtistSuggestion("Vishal Mishra", "Hindi"),
        ArtistSuggestion("Anuv Jain", "Hindi"),
        ArtistSuggestion("Mohit Chauhan", "Hindi"),
        ArtistSuggestion("Darshan Raval", "Hindi"),
        // English
        ArtistSuggestion("The Weeknd", "English"),
        ArtistSuggestion("Taylor Swift", "English"),
        ArtistSuggestion("Billie Eilish", "English"),
        ArtistSuggestion("Coldplay", "English"),
        ArtistSuggestion("Ed Sheeran", "English"),
        ArtistSuggestion("Bruno Mars", "English"),
        ArtistSuggestion("Dua Lipa", "English"),
        ArtistSuggestion("Imagine Dragons", "English"),
        ArtistSuggestion("Arctic Monkeys", "English"),
        ArtistSuggestion("Lana Del Rey", "English"),
        // Punjabi
        ArtistSuggestion("Diljit Dosanjh", "Punjabi"),
        ArtistSuggestion("Karan Aujla", "Punjabi"),
        ArtistSuggestion("AP Dhillon", "Punjabi"),
        ArtistSuggestion("Shubh", "Punjabi")
    )

    fun shouldShowArtistOnboarding(
        onboardingCompleted: Boolean,
        hasSavedPrefs: Boolean,
        hasExistingUserData: Boolean,
        firstInstallTimeMs: Long,
        lastUpdateTimeMs: Long
    ): Boolean {
        if (onboardingCompleted) return false
        if (hasSavedPrefs) return false
        if (hasExistingUserData) return false
        if (firstInstallTimeMs > 0L && lastUpdateTimeMs > firstInstallTimeMs + 10_000L) {
            return false
        }
        return true
    }

    private fun <T> rotateList(items: List<T>, offset: Int): List<T> {
        if (items.isEmpty()) return items
        val shift = ((offset % items.size) + items.size) % items.size
        return if (shift == 0) items else items.drop(shift) + items.take(shift)
    }
}

data class HomeShelfSpec(
    val title: String,
    val subtitle: String,
    val queries: List<Pair<String, String?>>
)

data class SuggestedPlaylistSpec(
    val id: String,
    val title: String,
    val subtitle: String,
    val categoryTag: String,
    val seedTracks: List<Track>,
    val queries: List<Pair<String, String?>>,
    val useSimilarFromTopSeed: Boolean = false,
    val requiredLanguage: TrackLanguage? = null
)

@Immutable
data class SuggestedPlaylist(
    val id: String,
    val title: String,
    val subtitle: String,
    val categoryTag: String,
    val tracks: List<Track>,
    val requiredLanguage: TrackLanguage? = null
)

@Immutable
data class ArtistSuggestion(
    val name: String,
    val category: String = "Artist",
    val artworkUrl: String = ""
)

data class SmartDownloadPlan(
    val targetTracks: List<Track>,
    val toDownload: List<Track>,
    val toRemoveIds: Set<String>,
    val reasons: Map<String, String> = emptyMap()
)
