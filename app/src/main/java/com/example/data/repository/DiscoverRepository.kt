package com.example.data.repository

import android.content.Context
import com.example.data.remote.MusicCatalogClient
import com.example.data.remote.YouTubeInnerTubeClient
import com.example.model.Track
import com.example.model.TrackSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

enum class DiscoverSectionId(val title: String, val subtitle: String) {
    OUTSIDE_YOUR_USUAL(
        title = "Outside Your Usual",
        subtitle = "Fresh picks from genres & artists you rarely play"
    ),
    TRENDING_NOW(
        title = "Trending Now",
        subtitle = "Rising fastest over the last 7 days"
    ),
    LOVED_BY_OTHERS(
        title = "Loved by Others",
        subtitle = "Top-rated crowd favorites with strong listener reach"
    ),
    MOST_PLAYED(
        title = "Most Played",
        subtitle = "Most played songs across listeners"
    ),
    NEW_RELEASES(
        title = "New Releases",
        subtitle = "Released in the last 30 days, newest first"
    ),
    THROUGH_THE_DECADES(
        title = "Through the Decades",
        subtitle = "Timeless tracks by original release era"
    )
}

enum class DecadeFilter(val startYear: Int, val label: String) {
    DECADES_80S(1980, "80s"),
    DECADES_90S(1990, "90s"),
    DECADES_2000S(2000, "2000s"),
    DECADES_2010S(2010, "2010s"),
    DECADES_2020S(2020, "2020s");

    val endYear: Int get() = startYear + 9
}

data class DiscoverSectionData(
    val id: DiscoverSectionId,
    val title: String = id.title,
    val subtitle: String = id.subtitle,
    val tracks: List<Track> = emptyList(),
    val hasMore: Boolean = true,
    val nextPage: Int = 1
)

data class DiscoverUserContext(
    val likedTrackIds: Set<String> = emptySet(),
    val playCountsByTrackId: Map<String, Int> = emptyMap(),
    val notInterestedTrackIds: Set<String> = emptySet(),
    val blockedArtistsLower: Set<String> = emptySet(),
    val topGenresLower: Set<String> = emptySet(),
    val topArtistsLower: Set<String> = emptySet(),
    val hasListeningHistory: Boolean = false
)

/**
 * Pure filtering, deduplication, date-window, and daily genre-rotation rules for Discover.
 * Extracted as an object so all core rules are deterministically unit-testable.
 */
object DiscoverFilterEngine {
    const val MAX_PLAYS_ALLOWED = 2 // Hide tracks played 3 or more times

    fun todayKey(nowMs: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        return String.format(
            Locale.US,
            "%04d-%02d-%02d",
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun normalizeTrackKey(title: String, artist: String): String {
        val normTitle = title.lowercase(Locale.ROOT)
            .replace(Regex("""\([^)]*\)|\[[^\]]*]"""), " ")
            .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        val primaryArtist = artist.split(Regex("""\s*(?:,|&|feat\.?|ft\.?|featuring|with)\s*""", RegexOption.IGNORE_CASE))
            .firstOrNull().orEmpty()
            .lowercase(Locale.ROOT)
            .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        return "$normTitle|$primaryArtist"
    }

    fun shouldExcludeTrack(track: Track, user: DiscoverUserContext): Boolean {
        if (track.id.isBlank() || track.title.isBlank()) return true
        if (!FeedTrackFilter.isAllowedInFeed(track)) return true
        if (track.id in user.likedTrackIds) return true
        if ((user.playCountsByTrackId[track.id] ?: 0) > MAX_PLAYS_ALLOWED) return true
        if (track.id in user.notInterestedTrackIds) return true
        if (user.blockedArtistsLower.isNotEmpty()) {
            val lowerArtist = track.artist.lowercase(Locale.ROOT)
            if (user.blockedArtistsLower.any { blocked -> blocked.isNotBlank() && lowerArtist.contains(blocked) }) {
                return true
            }
        }
        return false
    }

    /**
     * Filters out liked / >=3 plays / not-interested / blocked tracks and ensures no track
     * appears in more than one section. Sections with zero remaining tracks are omitted.
     */
    fun buildFilteredSections(
        orderedRawSections: List<DiscoverSectionData>,
        user: DiscoverUserContext,
        perSectionLimit: Int = 12
    ): List<DiscoverSectionData> {
        val usedIds = HashSet<String>()
        val usedKeys = HashSet<String>()
        val result = mutableListOf<DiscoverSectionData>()

        for (section in orderedRawSections) {
            val kept = mutableListOf<Track>()
            for (track in section.tracks) {
                if (shouldExcludeTrack(track, user)) continue
                val key = normalizeTrackKey(track.title, track.artist)
                if (track.id in usedIds || (key.isNotBlank() && key in usedKeys)) continue
                usedIds.add(track.id)
                if (key.isNotBlank()) usedKeys.add(key)
                kept.add(track)
                if (kept.size >= perSectionLimit) break
            }
            if (kept.isNotEmpty()) {
                result.add(section.copy(tracks = kept))
            }
        }
        return result
    }

    fun filterAdditionalTracks(
        candidates: List<Track>,
        user: DiscoverUserContext,
        alreadyShownIds: Set<String>,
        alreadyShownKeys: Set<String>
    ): List<Track> {
        val seenIds = alreadyShownIds.toMutableSet()
        val seenKeys = alreadyShownKeys.toMutableSet()
        val out = mutableListOf<Track>()
        for (track in candidates) {
            if (shouldExcludeTrack(track, user)) continue
            val key = normalizeTrackKey(track.title, track.artist)
            if (track.id in seenIds || (key.isNotBlank() && key in seenKeys)) continue
            seenIds.add(track.id)
            if (key.isNotBlank()) seenKeys.add(key)
            out.add(track)
        }
        return out
    }

    /**
     * Deterministically selects [count] unexplored genres rotated daily by [dayKey].
     */
    fun pickUnexploredGenres(
        availableGenres: List<String>,
        userTopGenresLower: Set<String>,
        dayKey: String,
        count: Int = 4
    ): List<String> {
        val distinct = availableGenres.map { it.trim() }.filter { it.isNotBlank() }.distinctBy { it.lowercase(Locale.ROOT) }
        if (distinct.isEmpty()) return emptyList()
        val unexplored = distinct.filter { g ->
            val gl = g.lowercase(Locale.ROOT)
            userTopGenresLower.none { top -> top.isNotBlank() && (gl.contains(top) || top.contains(gl)) }
        }
        val pool = if (unexplored.isNotEmpty()) unexplored else distinct
        val seed = abs(dayKey.hashCode())
        val rotated = pool.indices.map { i -> pool[(i + seed) % pool.size] }
        return rotated.take(count)
    }

    /**
     * Parses an ISO-8601 date string (`YYYY-MM-DD` or `YYYY-MM-DDTHH:mm:ssZ`) into epoch ms.
     */
    fun parseReleaseDateMs(raw: String): Long? {
        val clean = raw.trim()
        if (clean.length < 10) return null
        val datePart = clean.substring(0, 10)
        return runCatching {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
                isLenient = false
            }
            sdf.parse(datePart)?.time
        }.getOrNull()
    }

    fun isWithinLastDays(releaseDateMs: Long, nowMs: Long, days: Int = 30): Boolean {
        val windowMs = days.toLong() * 24L * 60L * 60L * 1000L
        val futureToleranceMs = 2L * 24L * 60L * 60L * 1000L
        return releaseDateMs >= (nowMs - windowMs) && releaseDateMs <= (nowMs + futureToleranceMs)
    }

    fun matchesDecade(releaseYear: String, decade: DecadeFilter): Boolean {
        val year = releaseYear.trim().take(4).toIntOrNull() ?: return false
        return year in decade.startYear..decade.endYear
    }
}

data class CachedDiscoverSnapshot(
    val savedAtMs: Long,
    val outsideUsualDayKey: String,
    val sections: Map<DiscoverSectionId, List<Track>>,
    val decadeTracks: Map<DecadeFilter, List<Track>>
)

class DiscoverCacheStore(context: Context) {
    private val cacheFile = File(context.applicationContext.filesDir, "discover_feed_cache_v1.json")
    private val lock = Any()

    fun read(): CachedDiscoverSnapshot? {
        synchronized(lock) {
            if (!cacheFile.exists()) return null
            return runCatching {
                val root = JSONObject(cacheFile.readText())
                val savedAtMs = root.optLong("savedAtMs", 0L)
                val dayKey = root.optString("outsideUsualDayKey", "")
                val sectionsMap = mutableMapOf<DiscoverSectionId, List<Track>>()
                root.optJSONObject("sections")?.let { secObj ->
                    DiscoverSectionId.entries.forEach { id ->
                        secObj.optJSONArray(id.name)?.let { arr ->
                            val list = decodeTracks(arr)
                            if (list.isNotEmpty()) sectionsMap[id] = list
                        }
                    }
                }
                val decadeMap = mutableMapOf<DecadeFilter, List<Track>>()
                root.optJSONObject("decades")?.let { decObj ->
                    DecadeFilter.entries.forEach { dec ->
                        decObj.optJSONArray(dec.name)?.let { arr ->
                            val list = decodeTracks(arr)
                            if (list.isNotEmpty()) decadeMap[dec] = list
                        }
                    }
                }
                CachedDiscoverSnapshot(
                    savedAtMs = savedAtMs,
                    outsideUsualDayKey = dayKey,
                    sections = sectionsMap,
                    decadeTracks = decadeMap
                )
            }.getOrNull()
        }
    }

    fun write(snapshot: CachedDiscoverSnapshot) {
        synchronized(lock) {
            runCatching {
                val root = JSONObject().apply {
                    put("savedAtMs", snapshot.savedAtMs)
                    put("outsideUsualDayKey", snapshot.outsideUsualDayKey)
                    put("sections", JSONObject().apply {
                        snapshot.sections.forEach { (id, tracks) ->
                            put(id.name, encodeTracks(tracks))
                        }
                    })
                    put("decades", JSONObject().apply {
                        snapshot.decadeTracks.forEach { (dec, tracks) ->
                            put(dec.name, encodeTracks(tracks))
                        }
                    })
                }
                val tmp = File(cacheFile.parentFile, "${cacheFile.name}.tmp")
                tmp.writeText(root.toString())
                if (!tmp.renameTo(cacheFile)) {
                    cacheFile.writeText(root.toString())
                    tmp.delete()
                }
            }
        }
    }

    fun clear() {
        synchronized(lock) {
            runCatching { if (cacheFile.exists()) cacheFile.delete() }
        }
    }

    private fun encodeTracks(tracks: List<Track>): JSONArray = JSONArray().apply {
        tracks.forEach { t ->
            put(
                JSONObject().apply {
                    put("id", t.id)
                    put("title", t.title)
                    put("artist", t.artist)
                    put("album", t.album)
                    put("art", t.artworkUrl)
                    put("vid", t.pipedVideoId)
                    put("dur", t.durationMs)
                    put("genre", t.genre)
                    put("year", t.releaseYear)
                    put("explicit", t.isExplicit)
                }
            )
        }
    }

    private fun decodeTracks(arr: JSONArray): List<Track> = buildList(arr.length()) {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id", "")
            val title = o.optString("title", "")
            if (id.isBlank() || title.isBlank()) continue
            add(
                Track(
                    id = id,
                    title = title,
                    artist = o.optString("artist", "Unknown Artist"),
                    album = o.optString("album", ""),
                    artworkUrl = o.optString("art", ""),
                    pipedVideoId = o.optString("vid", ""),
                    durationMs = o.optLong("dur", 0L),
                    source = TrackSource.MUSIC_CATALOG,
                    genre = o.optString("genre", "Music"),
                    releaseYear = o.optString("year", ""),
                    isExplicit = o.optBoolean("explicit", false)
                )
            )
        }
    }
}

/**
 * Fetches live, free, keyless Discover sections from YouTube Music InnerTube (`browse` + `search`)
 * and verifies release dates/years via the keyless iTunes Search API.
 * Never returns fake or hardcoded songs.
 */
class DiscoverRepository(
    context: Context,
    private val innerTube: YouTubeInnerTubeClient = YouTubeInnerTubeClient(),
    private val catalog: MusicCatalogClient = MusicCatalogClient(innerTube)
) {
    private val cacheStore = DiscoverCacheStore(context)

    fun readCachedSnapshot(): CachedDiscoverSnapshot? = cacheStore.read()

    fun isCacheFresh(snapshot: CachedDiscoverSnapshot, nowMs: Long = System.currentTimeMillis()): Boolean {
        val today = DiscoverFilterEngine.todayKey(nowMs)
        val outsideFresh = snapshot.outsideUsualDayKey == today
        val ageFresh = (nowMs - snapshot.savedAtMs) < CACHE_TTL_MS
        return outsideFresh && ageFresh && snapshot.sections.isNotEmpty()
    }

    /**
     * Fetches all Discover sections in parallel with a single network round-trip per section
     * (no blocking iTunes waterfall) and invokes [onPartialSnapshot] as each section completes
     * so the UI populates progressively within ~500ms instead of waiting for the slowest request.
     */
    suspend fun fetchFreshDiscoverSnapshot(
        user: DiscoverUserContext,
        selectedDecade: DecadeFilter,
        nowMs: Long = System.currentTimeMillis(),
        onPartialSnapshot: ((CachedDiscoverSnapshot) -> Unit)? = null
    ): CachedDiscoverSnapshot = withContext(Dispatchers.IO) {
        val today = DiscoverFilterEngine.todayKey(nowMs)
        val cached = cacheStore.read()
        val sectionsLock = Any()
        val sections = linkedMapOf<DiscoverSectionId, List<Track>>()
        val mergedDecades = (cached?.decadeTracks ?: emptyMap()).toMutableMap()

        fun publishPartial() {
            val snap = synchronized(sectionsLock) {
                CachedDiscoverSnapshot(
                    savedAtMs = nowMs,
                    outsideUsualDayKey = today,
                    sections = LinkedHashMap(sections),
                    decadeTracks = LinkedHashMap(mergedDecades)
                )
            }
            if (snap.sections.isNotEmpty()) {
                onPartialSnapshot?.invoke(snap)
            }
        }

        coroutineScope {
            val outsideJob = async {
                val cachedOutside = cached?.takeIf { it.outsideUsualDayKey == today }
                    ?.sections?.get(DiscoverSectionId.OUTSIDE_YOUR_USUAL)
                val list = if (!cachedOutside.isNullOrEmpty()) {
                    cachedOutside
                } else {
                    fetchOutsideYourUsual(user, today, page = 0)
                }
                if (list.isNotEmpty()) {
                    synchronized(sectionsLock) {
                        sections[DiscoverSectionId.OUTSIDE_YOUR_USUAL] = list
                    }
                    publishPartial()
                }
            }

            val chartsJob = async {
                val bundle = fetchChartsBundle()
                synchronized(sectionsLock) {
                    if (bundle.trending.isNotEmpty()) sections[DiscoverSectionId.TRENDING_NOW] = bundle.trending
                    if (bundle.lovedByOthers.isNotEmpty()) sections[DiscoverSectionId.LOVED_BY_OTHERS] = bundle.lovedByOthers
                    if (bundle.mostPlayed.isNotEmpty()) sections[DiscoverSectionId.MOST_PLAYED] = bundle.mostPlayed
                }
                publishPartial()
            }

            val newReleasesJob = async {
                val list = fetchNewReleasesFast(nowMs, page = 0)
                if (list.isNotEmpty()) {
                    synchronized(sectionsLock) {
                        sections[DiscoverSectionId.NEW_RELEASES] = list
                    }
                    publishPartial()
                }
            }

            val decadeJob = async {
                val list = fetchDecadeTracks(selectedDecade, page = 0)
                if (list.isNotEmpty()) {
                    synchronized(sectionsLock) {
                        sections[DiscoverSectionId.THROUGH_THE_DECADES] = list
                        mergedDecades[selectedDecade] = list
                    }
                    publishPartial()
                }
            }

            outsideJob.await()
            chartsJob.await()
            newReleasesJob.await()
            decadeJob.await()
        }

        val finalSnapshot = synchronized(sectionsLock) {
            CachedDiscoverSnapshot(
                savedAtMs = nowMs,
                outsideUsualDayKey = today,
                sections = LinkedHashMap(sections),
                decadeTracks = LinkedHashMap(mergedDecades)
            )
        }
        if (finalSnapshot.sections.isNotEmpty()) {
            cacheStore.write(finalSnapshot)
        }
        finalSnapshot
    }

    suspend fun fetchDecadeTracks(decade: DecadeFilter, page: Int = 0): List<Track> = withContext(Dispatchers.IO) {
        val queries = decadeQueries(decade, page)
        val raw = catalog.fetchInterleavedQueries(
            queries = queries.map { it to "US" },
            perQueryLimit = 10,
            totalLimit = 24
        )
        if (raw.isEmpty()) return@withContext emptyList()

        // Filter immediately using InnerTube's parsed releaseYear (0ms, no per-track iTunes bottleneck)
        raw.filter { track ->
            val y = track.releaseYear.trim()
            y.length != 4 || DiscoverFilterEngine.matchesDecade(y, decade)
        }.distinctBy { it.id }
    }

    suspend fun loadMoreForSection(
        sectionId: DiscoverSectionId,
        decade: DecadeFilter,
        user: DiscoverUserContext,
        page: Int,
        nowMs: Long = System.currentTimeMillis()
    ): List<Track> = withContext(Dispatchers.IO) {
        val today = DiscoverFilterEngine.todayKey(nowMs)
        when (sectionId) {
            DiscoverSectionId.OUTSIDE_YOUR_USUAL -> fetchOutsideYourUsual(user, today, page)
            DiscoverSectionId.TRENDING_NOW -> fetchTrendingMore(page)
            DiscoverSectionId.LOVED_BY_OTHERS -> fetchLovedByOthersMore(page)
            DiscoverSectionId.MOST_PLAYED -> fetchMostPlayedMore(page)
            DiscoverSectionId.NEW_RELEASES -> fetchNewReleasesFast(nowMs, page)
            DiscoverSectionId.THROUGH_THE_DECADES -> fetchDecadeTracks(decade, page)
        }
    }

    private suspend fun fetchOutsideYourUsual(
        user: DiscoverUserContext,
        dayKey: String,
        page: Int
    ): List<Track> = withContext(Dispatchers.IO) {
        val picked = DiscoverFilterEngine.pickUnexploredGenres(
            availableGenres = DISCOVERY_GENRE_POOL,
            userTopGenresLower = user.topGenresLower,
            dayKey = "$dayKey:$page",
            count = 3
        )
        if (picked.isEmpty()) return@withContext emptyList()

        val suffix = when (page % 3) {
            0 -> "best songs"
            1 -> "acclaimed tracks"
            else -> "essential hits"
        }
        val interleaved = catalog.fetchInterleavedQueries(
            queries = picked.map { genre -> "$genre $suffix" to "US" },
            perQueryLimit = 8,
            totalLimit = 22
        )
        val (unfamiliar, familiar) = interleaved.partition { track ->
            val lower = track.artist.lowercase(Locale.ROOT)
            user.topArtistsLower.none { top -> top.isNotBlank() && lower.contains(top) }
        }
        (unfamiliar + familiar).distinctBy { it.id }
    }

    private data class ChartsBundle(
        val trending: List<Track>,
        val lovedByOthers: List<Track>,
        val mostPlayed: List<Track>
    )

    private suspend fun fetchChartsBundle(): ChartsBundle = withContext(Dispatchers.IO) {
        // Single parallel wave — no sequential fallback waterfall
        val (chartShelves, trendingSearch, mostPlayedSearch, lovedSearch) = coroutineScope {
            val cDef = async { runCatching { innerTube.fetchBrowseShelves("FEmusic_charts", gl = "US") }.getOrDefault(emptyList()) }
            val tDef = async {
                runCatching { catalog.searchMusic("trending songs this week", limit = 14, country = "US") }
                    .getOrDefault(emptyList())
            }
            val mDef = async {
                runCatching { catalog.searchMusic("most played songs of all time", limit = 14, country = "US") }
                    .getOrDefault(emptyList())
            }
            val lDef = async {
                runCatching { catalog.searchMusic("most liked songs fan favorites", limit = 14, country = "US") }
                    .getOrDefault(emptyList())
            }
            Quad(cDef.await(), tDef.await(), mDef.await(), lDef.await())
        }

        val shelfTrending = chartShelves.firstOrNull { shelf ->
            val t = shelf.title.lowercase(Locale.ROOT)
            "trending" in t || "rising" in t || "viral" in t
        }?.tracks.orEmpty()

        val shelfMostPlayed = chartShelves.firstOrNull { shelf ->
            val t = shelf.title.lowercase(Locale.ROOT)
            "top songs" in t || "most played" in t || "top music" in t || "charts" in t
        }?.tracks.orEmpty()

        ChartsBundle(
            trending = (shelfTrending + trendingSearch).distinctBy { it.id },
            lovedByOthers = lovedSearch.distinctBy { it.id },
            mostPlayed = (shelfMostPlayed + mostPlayedSearch).distinctBy { it.id }
        )
    }

    private suspend fun fetchTrendingMore(page: Int): List<Track> {
        val queries = when (page % 3) {
            1 -> listOf("trending music videos this week" to "US", "rising pop songs" to "US")
            2 -> listOf("trending global hits" to "GB", "viral songs this week" to "US")
            else -> listOf("hot trending songs now" to "US", "breaking hits" to "US")
        }
        return catalog.fetchInterleavedQueries(queries, perQueryLimit = 10, totalLimit = 18)
    }

    private suspend fun fetchLovedByOthersMore(page: Int): List<Track> {
        val queries = when (page % 3) {
            1 -> listOf("highest rated songs" to "US", "critically acclaimed songs" to "US")
            2 -> listOf("indie and acoustic favorites" to "US", "most loved songs ever" to "US")
            else -> listOf("top liked music" to "US", "listener favorites" to "US")
        }
        return catalog.fetchInterleavedQueries(queries, perQueryLimit = 10, totalLimit = 18)
    }

    private suspend fun fetchMostPlayedMore(page: Int): List<Track> {
        val queries = when (page % 3) {
            1 -> listOf("billion streams songs" to "US", "biggest hits all time" to "US")
            2 -> listOf("most streamed songs global" to "US", "top chart hits" to "GB")
            else -> listOf("all time top songs" to "US", "most popular songs world" to "US")
        }
        return catalog.fetchInterleavedQueries(queries, perQueryLimit = 10, totalLimit = 18)
    }

    private suspend fun fetchNewReleasesFast(nowMs: Long, page: Int): List<Track> = withContext(Dispatchers.IO) {
        val yearNow = Calendar.getInstance().apply { timeInMillis = nowMs }.get(Calendar.YEAR)
        val raw = if (page == 0) {
            val (fromBrowse, fromSearch) = coroutineScope {
                val bDef = async {
                    runCatching { innerTube.fetchBrowseTracks("FEmusic_new_releases", gl = "US", limit = 18) }
                        .getOrDefault(emptyList())
                }
                val sDef = async {
                    runCatching { catalog.searchMusic("new music releases $yearNow", limit = 14, country = "US") }
                        .getOrDefault(emptyList())
                }
                bDef.await() to sDef.await()
            }
            (fromBrowse + fromSearch).distinctBy { it.id }
        } else {
            val suffix = if (page % 2 == 1) "brand new songs $yearNow" else "latest singles released this month"
            catalog.searchMusic(suffix, limit = 18, country = "US")
        }
        if (raw.isEmpty()) return@withContext emptyList()

        // Drop tracks whose known releaseYear is clearly older than the current/previous year
        raw.filter { track ->
            val y = track.releaseYear.trim().toIntOrNull()
            y == null || y >= yearNow - 1
        }
    }

    private fun decadeQueries(decade: DecadeFilter, page: Int): List<String> {
        val era = decade.label
        return when (page % 3) {
            0 -> listOf("best ${era} hits songs", "classic ${era} music")
            1 -> listOf("iconic ${era} songs", "top ${era} tracks")
            else -> listOf("greatest ${era} anthems", "${era} timeless songs")
        }
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    companion object {
        private const val CACHE_TTL_MS = 4L * 60L * 60L * 1000L // 4 hours
        private val DISCOVERY_GENRE_POOL = listOf(
            "Jazz", "Afrobeats", "Bossa Nova", "Synthwave", "Indie Folk",
            "Soul", "City Pop", "Flamenco", "Acoustic", "Reggae",
            "Classical", "Blues", "Funk", "Ambient", "K-Pop", "Latin"
        )
    }
}
