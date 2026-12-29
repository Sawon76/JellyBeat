package com.example.data.remote

import com.example.model.Track
import com.example.model.TrackSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

data class InnerTubeStreamResult(
    val videoId: String,
    val streamUrl: String,
    val headers: Map<String, String>,
    val codecBadge: String,
    val bitrateKbps: Int,
    val durationMs: Long,
    val clientId: String,
    val loudnessDb: Float? = null
)

data class InnerTubeGenreCategory(
    val title: String,
    val browseId: String,
    val params: String = ""
)

data class InnerTubeBrowseShelf(
    val title: String,
    val tracks: List<Track>
)

/**
 * YouTube Music InnerTube / InnerTubeX (`youtubei/v1`) API wrapper.
 *
 * - Catalog: `search` (`WEB_REMIX`, songs + music-videos fallback) and `next` (radio / automix).
 * - Session: captures & refreshes `visitorData` + per-playback `cpn` nonces required by YouTube.
 * - Streams: races PO-token-free `VISIONOS` and `IOS_PRODUCER` player profiles with open-ended
 *   `Range: bytes=0-` verification, plus HLS manifest fallback.
 */
class YouTubeInnerTubeClient(
    private val client: OkHttpClient = SharedHttpClient.fast,
    private val probeClient: OkHttpClient = SharedHttpClient.probe
) {

    private data class PlayerClientProfile(
        val id: String,
        val clientName: String,
        val clientVersion: String,
        val headerClientNameId: String,
        val userAgent: String,
        val platform: String? = null,
        val clientScreen: String? = null,
        val deviceMake: String? = null,
        val deviceModel: String? = null,
        val osName: String? = null,
        val osVersion: String? = null,
        val androidSdkVersion: Int? = null,
        val useGoogleApisPlayer: Boolean = false,
        val preferHlsOnly: Boolean = false
    )

    private data class ParsedAudioFormat(
        val url: String,
        val mimeType: String,
        val bitrateBps: Int,
        val itag: Int,
        val isOriginalAudio: Boolean
    )

    private val playerProfiles = listOf(
        PlayerClientProfile(
            id = CLIENT_VISIONOS,
            clientName = "VISIONOS",
            clientVersion = "1.04",
            headerClientNameId = "101",
            userAgent = VISIONOS_USER_AGENT,
            platform = "MOBILE",
            clientScreen = "WATCH",
            deviceMake = "Apple",
            deviceModel = "RealityDevice17,1",
            osName = "visionOS",
            osVersion = "26.6.0.23O770",
            useGoogleApisPlayer = true
        ),
        PlayerClientProfile(
            id = CLIENT_IOS_PRODUCER,
            clientName = "IOS_PRODUCER",
            clientVersion = "0.147.945",
            headerClientNameId = "92",
            userAgent = "com.google.ios.youtubeproducer/0.147.945 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
            deviceMake = "Apple",
            deviceModel = "iPhone16,2",
            osName = "iPhone",
            osVersion = "18.3.2.22D82"
        ),
        PlayerClientProfile(
            id = CLIENT_HLS,
            clientName = "VISIONOS",
            clientVersion = "1.04",
            headerClientNameId = "101",
            userAgent = VISIONOS_USER_AGENT,
            platform = "MOBILE",
            clientScreen = "WATCH",
            deviceMake = "Apple",
            deviceModel = "RealityDevice17,1",
            osName = "visionOS",
            osVersion = "26.6.0.23O770",
            useGoogleApisPlayer = true,
            preferHlsOnly = true
        )
    )

    private data class MusicWebSession(
        val cookieHeader: String,
        val visitorData: String,
        val clientVersion: String,
        val apiKey: String,
        val fetchedAtMs: Long
    ) {
        val isUsable: Boolean get() = cookieHeader.isNotBlank()
    }

    // Only verified videoIds are cached (never expiring stream URLs).
    private val videoIdCache = ConcurrentHashMap<String, String>()
    private val artistAvatarCache = ConcurrentHashMap<String, String>()
    private val durationMsCache = ConcurrentHashMap<String, Long>()

    @Volatile
    private var cachedVisitorData: String = ""

    @Volatile
    private var visitorDataFetchedAtMs: Long = 0L

    @Volatile
    private var cachedWebSession: MusicWebSession? = null

    private val visitorMutex = Mutex()
    private val webSessionMutex = Mutex()
    private val rng = SecureRandom()

    private fun cacheKey(track: Track): String = "${track.id}|${track.title}|${track.artist}"

    fun clearCacheForTrack(track: Track) {
        videoIdCache.remove(cacheKey(track))
    }

    // ------------------------------------------------------------------ VisitorData & Nonces

    private fun captureVisitorData(root: JSONObject?) {
        val vd = root?.optJSONObject("responseContext")?.optString("visitorData", "")?.trim().orEmpty()
        if (vd.isNotBlank()) {
            cachedVisitorData = vd
            visitorDataFetchedAtMs = System.currentTimeMillis()
        }
    }

    private suspend fun getVisitorData(http: OkHttpClient, forceRefresh: Boolean = false): String {
        val now = System.currentTimeMillis()
        val existing = cachedVisitorData
        if (!forceRefresh && existing.isNotBlank() && (now - visitorDataFetchedAtMs) < VISITOR_DATA_TTL_MS) {
            return existing
        }
        return visitorMutex.withLock {
            val recheck = cachedVisitorData
            if (!forceRefresh && recheck.isNotBlank() &&
                (System.currentTimeMillis() - visitorDataFetchedAtMs) < VISITOR_DATA_TTL_MS
            ) {
                return@withLock recheck
            }
            val fetched = fetchFreshVisitorData(http)
            if (fetched.isNotBlank()) {
                cachedVisitorData = fetched
                visitorDataFetchedAtMs = System.currentTimeMillis()
                fetched
            } else {
                recheck
            }
        }
    }

    private suspend fun ensureMusicWebSession(
        http: OkHttpClient,
        forceRefresh: Boolean = false
    ): MusicWebSession? {
        val now = System.currentTimeMillis()
        val existing = cachedWebSession
        if (!forceRefresh && existing != null && existing.isUsable &&
            (now - existing.fetchedAtMs) < VISITOR_DATA_TTL_MS
        ) {
            return existing
        }
        return webSessionMutex.withLock {
            val recheck = cachedWebSession
            if (!forceRefresh && recheck != null && recheck.isUsable &&
                (System.currentTimeMillis() - recheck.fetchedAtMs) < VISITOR_DATA_TTL_MS
            ) {
                return@withLock recheck
            }
            val fetched = fetchMusicWebSession(http)
            if (fetched != null && fetched.isUsable) {
                cachedWebSession = fetched
                if (fetched.visitorData.isNotBlank()) {
                    cachedVisitorData = fetched.visitorData
                    visitorDataFetchedAtMs = fetched.fetchedAtMs
                }
                fetched
            } else {
                recheck
            }
        }
    }

    /**
     * Bootstraps an anonymous YouTube Music web session from `https://music.youtube.com/`,
     * capturing session cookies (`__Secure-YNID`, `YSC`, `VISITOR_INFO1_LIVE`, etc.),
     * live `INNERTUBE_CLIENT_VERSION`, `INNERTUBE_API_KEY`, and `VISITOR_DATA`.
     * Without these cookies, `music.youtube.com/youtubei/v1/search` returns HTTP 403.
     */
    private fun fetchMusicWebSession(http: OkHttpClient): MusicWebSession? = runCatching {
        val req = Request.Builder()
            .url(YT_MUSIC_HOME_URL)
            .header("User-Agent", WEB_USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val cookieMap = LinkedHashMap<String, String>()
            var curResp: okhttp3.Response? = resp
            while (curResp != null) {
                for (rawCookie in curResp.headers("Set-Cookie")) {
                    val pair = rawCookie.substringBefore(';').trim()
                    val eq = pair.indexOf('=')
                    if (eq > 0) {
                        val name = pair.substring(0, eq).trim()
                        val value = pair.substring(eq + 1).trim()
                        if (name.isNotBlank() && value.isNotBlank()) {
                            cookieMap.putIfAbsent(name, value)
                        }
                    }
                }
                curResp = curResp.priorResponse
            }
            val body = resp.body?.string().orEmpty()
            val ver = LIVE_CLIENT_VERSION_REGEX.find(body)?.groupValues?.getOrNull(1)
                ?.takeIf { it.isNotBlank() } ?: WEB_REMIX_VERSION
            val apiKey = LIVE_API_KEY_REGEX.find(body)?.groupValues?.getOrNull(1).orEmpty()
            val rawVd = LIVE_VISITOR_DATA_REGEX.find(body)?.groupValues?.getOrNull(1).orEmpty()
            val decodedVd = runCatching { URLDecoder.decode(rawVd, "UTF-8") }.getOrDefault(rawVd)
            val cookieHeader = cookieMap.entries.joinToString("; ") { (k, v) -> "$k=$v" }
            if (cookieHeader.isBlank()) return@use null
            MusicWebSession(
                cookieHeader = cookieHeader,
                visitorData = decodedVd,
                clientVersion = ver,
                apiKey = apiKey,
                fetchedAtMs = System.currentTimeMillis()
            )
        }
    }.getOrNull()

    private fun fetchFreshVisitorData(http: OkHttpClient): String {
        fetchMusicWebSession(http)?.let { sess ->
            cachedWebSession = sess
            if (sess.visitorData.isNotBlank()) return sess.visitorData
        }
        val payload = JSONObject().apply {
            put("context", webRemixContext("US"))
        }
        postJson(YT_VISITOR_ID_URL, payload, musicHeaders(), http)?.let { root ->
            val vd = root.optJSONObject("responseContext")?.optString("visitorData", "")?.trim().orEmpty()
            if (vd.isNotBlank()) return vd
        }
        return runCatching {
            val req = Request.Builder()
                .url("https://www.youtube.com/sw.js_data")
                .header("User-Agent", WEB_USER_AGENT)
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use ""
                val body = resp.body?.string().orEmpty()
                VISITOR_SW_REGEX.find(body)?.value.orEmpty()
            }
        }.getOrDefault("")
    }

    private fun generateRandomToken(length: Int): String {
        val sb = StringBuilder(length)
        repeat(length) {
            sb.append(NONCE_ALPHABET[rng.nextInt(NONCE_ALPHABET.length)])
        }
        return sb.toString()
    }

    // ------------------------------------------------------------------ Catalog

    /** Searches YouTube Music songs (with music-videos supplement) and returns catalog tracks (`yt_<videoId>`). */
    suspend fun searchSongs(
        query: String,
        limit: Int = 25,
        country: String? = null,
        http: OkHttpClient = client
    ): List<Track> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext emptyList()
        val gl = country?.takeIf { it.isNotBlank() } ?: "US"

        val out = mutableListOf<Track>()
        val seenIds = HashSet<String>()

        postMusicSearch(trimmed, gl, YT_MUSIC_SONGS_FILTER_PARAM, http)?.let { root ->
            captureVisitorData(root)
            collectMusicItems(root, out, seenIds)
        }

        if (out.size < 3) {
            postMusicSearch(trimmed, gl, YT_MUSIC_VIDEOS_FILTER_PARAM, http)?.let { root ->
                captureVisitorData(root)
                collectMusicItems(root, out, seenIds)
            }
        }

        out.take(limit)
    }

    /**
     * Searches YouTube Music's Artists tab (`EgWKAQIgAWoKEAkQBRAKEAMQBA==`) and returns
     * `(artistName, highResProfilePhotoUrl)` pairs.
     */
    suspend fun searchArtists(
        query: String,
        limit: Int = 8,
        country: String? = null,
        http: OkHttpClient = client
    ): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext emptyList()
        val gl = country?.takeIf { it.isNotBlank() } ?: "IN"

        val out = mutableListOf<Pair<String, String>>()
        val seenKeys = HashSet<String>()
        postMusicSearch(trimmed, gl, YT_MUSIC_ARTISTS_FILTER_PARAM, http)?.let { root ->
            captureVisitorData(root)
            collectArtistItems(root, out, seenKeys)
        }
        out.forEach { (name, art) ->
            if (art.isNotBlank()) {
                artistAvatarCache.putIfAbsent(name.lowercase(), art)
            }
        }
        out.take(limit)
    }

    /**
     * Resolves a high-res official artist profile photo URL for [artistName] via YouTube Music's
     * Artists search (cached in memory), falling back to a matching song's cover art if needed.
     */
    suspend fun resolveArtistAvatar(
        artistName: String,
        country: String? = "IN",
        http: OkHttpClient = client
    ): String = withContext(Dispatchers.IO) {
        val clean = artistName.trim()
        if (clean.isEmpty()) return@withContext ""
        val key = clean.lowercase()
        artistAvatarCache[key]?.takeIf { it.isNotBlank() }?.let { return@withContext it }

        val candidates = runCatching { searchArtists(clean, limit = 6, country = country, http = http) }
            .getOrDefault(emptyList())
            .filter { it.second.isNotBlank() }

        val bestArtistPhoto = candidates.firstOrNull { it.first.equals(clean, ignoreCase = true) }?.second
            ?: candidates.firstOrNull {
                it.first.contains(clean, ignoreCase = true) || clean.contains(it.first, ignoreCase = true)
            }?.second
            ?: candidates.firstOrNull()?.second
            ?: ""

        if (bestArtistPhoto.isNotBlank()) {
            artistAvatarCache[key] = bestArtistPhoto
            return@withContext bestArtistPhoto
        }

        // Fallback: use artwork from a song actually by this artist
        val songs = runCatching { searchSongs(clean, limit = 5, country = country, http = http) }
            .getOrDefault(emptyList())
        val fallbackArt = songs.firstOrNull {
            it.artworkUrl.isNotBlank() && it.artist.contains(clean, ignoreCase = true)
        }?.artworkUrl
            ?: songs.firstOrNull { it.artworkUrl.isNotBlank() }?.artworkUrl
            ?: ""

        if (fallbackArt.isNotBlank()) {
            artistAvatarCache[key] = fallbackArt
        }
        fallbackArt
    }

    /** Fetches the YouTube Music radio / automix (`RDAMVM<videoId>`) for a seed videoId. */
    suspend fun fetchRelated(videoId: String, limit: Int = 20): List<Track> = withContext(Dispatchers.IO) {
        if (!VIDEO_ID_REGEX.matches(videoId)) return@withContext emptyList()
        val root = postMusicInnerTube(
            baseUrl = YT_MUSIC_NEXT_URL,
            gl = "US",
            http = client
        ) {
            put("videoId", videoId)
            put("playlistId", "RDAMVM$videoId")
            put("isAudioOnly", true)
        } ?: return@withContext emptyList()
        captureVisitorData(root)
        val out = mutableListOf<Track>()
        collectPanelItems(root, out, hashSetOf(videoId))
        out.take(limit)
    }

    /**
     * Fetches tracks from a YouTube Music `browse` endpoint (e.g. `FEmusic_charts`,
     * `FEmusic_explore`, `FEmusic_new_releases`, or a genre/playlist browseId).
     */
    suspend fun fetchBrowseTracks(
        browseId: String,
        params: String? = null,
        gl: String = "US",
        limit: Int = 35
    ): List<Track> = withContext(Dispatchers.IO) {
        val root = postMusicInnerTube(
            baseUrl = YT_MUSIC_BROWSE_URL,
            gl = gl,
            http = client
        ) {
            put("browseId", browseId)
            if (!params.isNullOrBlank()) put("params", params)
        } ?: return@withContext emptyList()
        captureVisitorData(root)
        val out = mutableListOf<Track>()
        val seen = hashSetOf<String>()
        collectMusicItems(root, out, seen)
        collectTwoRowMusicItems(root, out, seen)
        resolveMissingDurations(out.take(limit))
    }

    /**
     * Fetches titled shelves from a YouTube Music `browse` page (such as `FEmusic_charts`
     * or `FEmusic_explore`) so callers can distinguish Trending vs Top Songs vs New Releases.
     */
    suspend fun fetchBrowseShelves(
        browseId: String,
        params: String? = null,
        gl: String = "US",
        maxTracksPerShelf: Int = 30
    ): List<InnerTubeBrowseShelf> = withContext(Dispatchers.IO) {
        val root = postMusicInnerTube(
            baseUrl = YT_MUSIC_BROWSE_URL,
            gl = gl,
            http = client
        ) {
            put("browseId", browseId)
            if (!params.isNullOrBlank()) put("params", params)
        } ?: return@withContext emptyList()
        captureVisitorData(root)
        val shelves = mutableListOf<InnerTubeBrowseShelf>()
        collectBrowseShelves(root, shelves, maxTracksPerShelf)
        shelves.map { shelf ->
            shelf.copy(tracks = resolveMissingDurations(shelf.tracks))
        }
    }

    /**
     * Resolves missing (`<= 0`) durations in parallel batches for tracks returned by YouTube Music
     * `browse` two-row cards (`FEmusic_charts`, `FEmusic_new_releases`), caching resolved durations
     * by videoId so each track is fetched at most once.
     */
    suspend fun resolveMissingDurations(tracks: List<Track>): List<Track> = withContext(Dispatchers.IO) {
        if (tracks.isEmpty()) return@withContext tracks
        tracks.forEach { t ->
            val vid = t.youtubeVideoId()
            if (vid.isNotBlank() && t.durationMs > 0L) {
                durationMsCache[vid] = t.durationMs
            }
        }
        val missingVids = tracks
            .filter { it.durationMs <= 0L }
            .map { it.youtubeVideoId() }
            .filter { it.isNotBlank() && !durationMsCache.containsKey(it) }
            .distinct()
            .take(18)

        if (missingVids.isNotEmpty()) {
            coroutineScope {
                missingVids.chunked(6).forEach { batch ->
                    batch.map { vid ->
                        launch {
                            val durMs = fetchVideoDurationMs(vid)
                            if (durMs > 0L) durationMsCache[vid] = durMs
                        }
                    }
                }
            }
        }

        tracks.map { t ->
            if (t.durationMs > 0L) {
                t
            } else {
                val cached = durationMsCache[t.youtubeVideoId()] ?: 0L
                if (cached > 0L) t.copy(durationMs = cached) else t
            }
        }
    }

    private suspend fun fetchVideoDurationMs(videoId: String): Long {
        if (!VIDEO_ID_REGEX.matches(videoId)) return 0L
        val root = postMusicInnerTube(
            baseUrl = YT_MUSIC_NEXT_URL,
            gl = "US",
            http = client
        ) {
            put("videoId", videoId)
            put("isAudioOnly", true)
        } ?: return 0L
        captureVisitorData(root)
        val panel = mutableListOf<Track>()
        collectPanelItems(root, panel, hashSetOf())
        return panel.firstOrNull { it.pipedVideoId == videoId && it.durationMs > 0L }?.durationMs ?: 0L
    }

    /**
     * Fetches live Moods & Genres navigation buttons from `FEmusic_moods_and_genres`.
     */
    suspend fun fetchMoodsAndGenres(gl: String = "US"): List<InnerTubeGenreCategory> =
        withContext(Dispatchers.IO) {
            val root = postMusicInnerTube(
                baseUrl = YT_MUSIC_BROWSE_URL,
                gl = gl,
                http = client
            ) {
                put("browseId", "FEmusic_moods_and_genres")
            } ?: return@withContext emptyList()
            captureVisitorData(root)
            val out = mutableListOf<InnerTubeGenreCategory>()
            val seen = hashSetOf<String>()
            collectGenreButtons(root, out, seen)
            out
        }

    private fun collectBrowseShelves(
        node: Any?,
        out: MutableList<InnerTubeBrowseShelf>,
        maxTracksPerShelf: Int
    ) {
        when (node) {
            is JSONObject -> {
                val shelf = node.optJSONObject("musicCarouselShelfRenderer")
                    ?: node.optJSONObject("musicShelfRenderer")
                if (shelf != null) {
                    val headerTitle = joinRunsText(
                        shelf.optJSONObject("header")
                            ?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")
                            ?.optJSONObject("title")
                            ?.optJSONArray("runs")
                            ?: shelf.optJSONObject("title")?.optJSONArray("runs")
                    ).trim()
                    val tracks = mutableListOf<Track>()
                    val seen = hashSetOf<String>()
                    collectMusicItems(shelf.opt("contents"), tracks, seen)
                    collectTwoRowMusicItems(shelf.opt("contents"), tracks, seen)
                    if (tracks.isNotEmpty()) {
                        out.add(
                            InnerTubeBrowseShelf(
                                title = headerTitle,
                                tracks = tracks.take(maxTracksPerShelf)
                            )
                        )
                    }
                    return
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    collectBrowseShelves(node.opt(keys.next()), out, maxTracksPerShelf)
                }
            }
            is JSONArray -> for (i in 0 until node.length()) {
                collectBrowseShelves(node.opt(i), out, maxTracksPerShelf)
            }
        }
    }

    private fun collectTwoRowMusicItems(
        node: Any?,
        out: MutableList<Track>,
        seenIds: MutableSet<String>
    ) {
        when (node) {
            is JSONObject -> {
                node.optJSONObject("musicTwoRowItemRenderer")?.let { renderer ->
                    parseTwoRowMusicItemRenderer(renderer)?.let { t ->
                        if (seenIds.add(t.pipedVideoId)) out.add(t)
                    }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (key == "musicTwoRowItemRenderer") continue
                    collectTwoRowMusicItems(node.opt(key), out, seenIds)
                }
            }
            is JSONArray -> for (i in 0 until node.length()) {
                collectTwoRowMusicItems(node.opt(i), out, seenIds)
            }
        }
    }

    private fun parseTwoRowMusicItemRenderer(renderer: JSONObject): Track? {
        val videoId = renderer.optJSONObject("navigationEndpoint")
            ?.optJSONObject("watchEndpoint")
            ?.optString("videoId", "")
            ?.trim()
            ?.takeIf { VIDEO_ID_REGEX.matches(it) }
            ?: renderer.optJSONObject("thumbnailOverlay")
                ?.optJSONObject("musicItemThumbnailOverlayRenderer")
                ?.optJSONObject("content")
                ?.optJSONObject("musicPlayButtonRenderer")
                ?.optJSONObject("playNavigationEndpoint")
                ?.optJSONObject("watchEndpoint")
                ?.optString("videoId", "")
                ?.trim()
                ?.takeIf { VIDEO_ID_REGEX.matches(it) }
            ?: return null

        val title = joinRunsText(renderer.optJSONObject("title")?.optJSONArray("runs")).trim()
        if (title.isBlank()) return null

        val subtitleSegs = splitSegments(renderer.optJSONObject("subtitle")?.optJSONArray("runs"))
            .filterNot { seg ->
                val lower = seg.lowercase()
                lower in MUSIC_TYPE_LABELS || lower.endsWith("plays") || lower.endsWith("views")
            }
        val year = subtitleSegs.firstOrNull { it.length == 4 && it.all(Char::isDigit) }.orEmpty()
        val nonYear = subtitleSegs.filterNot { it == year }
        val thumbs = renderer.optJSONObject("thumbnailRenderer")
            ?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")

        return buildTrack(
            videoId = videoId,
            title = title,
            artist = nonYear.getOrNull(0).orEmpty(),
            album = nonYear.getOrNull(1).orEmpty(),
            durationSec = 0L,
            thumbnails = thumbs,
            explicit = false,
            releaseYear = year
        )
    }

    private fun collectGenreButtons(
        node: Any?,
        out: MutableList<InnerTubeGenreCategory>,
        seen: MutableSet<String>
    ) {
        when (node) {
            is JSONObject -> {
                node.optJSONObject("musicNavigationButtonRenderer")?.let { btn ->
                    val title = joinRunsText(btn.optJSONObject("buttonText")?.optJSONArray("runs")).trim()
                    val browse = btn.optJSONObject("clickCommand")?.optJSONObject("browseEndpoint")
                    val browseId = browse?.optString("browseId", "").orEmpty().trim()
                    val params = browse?.optString("params", "").orEmpty().trim()
                    if (title.isNotBlank() && browseId.isNotBlank() && seen.add("${title.lowercase()}|$params")) {
                        out.add(InnerTubeGenreCategory(title = title, browseId = browseId, params = params))
                    }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (key == "musicNavigationButtonRenderer") continue
                    collectGenreButtons(node.opt(key), out, seen)
                }
            }
            is JSONArray -> for (i in 0 until node.length()) {
                collectGenreButtons(node.opt(i), out, seen)
            }
        }
    }

    private suspend fun postMusicSearch(query: String, gl: String, filterParams: String, http: OkHttpClient): JSONObject? {
        return postMusicInnerTube(
            baseUrl = YT_MUSIC_SEARCH_URL,
            gl = gl,
            http = http
        ) {
            put("query", query)
            put("params", filterParams)
        }
    }

    private suspend fun postMusicInnerTube(
        baseUrl: String,
        gl: String,
        http: OkHttpClient,
        populatePayload: JSONObject.() -> Unit
    ): JSONObject? {
        var session = ensureMusicWebSession(http, forceRefresh = false)
        repeat(2) { attempt ->
            val apiKey = session?.apiKey
            val url = if (!apiKey.isNullOrBlank()) {
                "$baseUrl&key=$apiKey"
            } else {
                baseUrl
            }
            val payload = JSONObject().apply {
                put("context", webRemixContext(gl, session))
                populatePayload()
            }
            val (code, json) = postJsonWithCode(url, payload, musicHeaders(session), http)
            if (json != null) return json
            if (attempt == 0 && (code == 403 || code == 401 || session == null)) {
                session = ensureMusicWebSession(http, forceRefresh = true)
            } else {
                return null
            }
        }
        return null
    }

    private fun webRemixContext(
        gl: String,
        session: MusicWebSession? = cachedWebSession,
        visitorData: String? = session?.visitorData?.takeIf { it.isNotBlank() }
            ?: cachedVisitorData.takeIf { it.isNotBlank() }
    ) = JSONObject().apply {
        put("client", JSONObject().apply {
            put("clientName", "WEB_REMIX")
            put("clientVersion", session?.clientVersion?.takeIf { it.isNotBlank() } ?: WEB_REMIX_VERSION)
            put("hl", "en")
            put("gl", gl)
            if (!visitorData.isNullOrBlank()) {
                put("visitorData", visitorData)
            }
        })
    }

    private fun musicHeaders(session: MusicWebSession? = cachedWebSession): Map<String, String> = buildMap {
        put("Accept", "application/json")
        put("Accept-Language", "en-US,en;q=0.9")
        put("User-Agent", WEB_USER_AGENT)
        put("Origin", "https://music.youtube.com")
        put("Referer", "https://music.youtube.com/")
        put("X-YouTube-Client-Name", "67")
        put("X-YouTube-Client-Version", session?.clientVersion?.takeIf { it.isNotBlank() } ?: WEB_REMIX_VERSION)
        session?.visitorData?.takeIf { it.isNotBlank() }?.let { put("X-Goog-Visitor-Id", it) }
        session?.cookieHeader?.takeIf { it.isNotBlank() }?.let { put("Cookie", it) }
    }

    private fun postJsonWithCode(
        url: String,
        payload: JSONObject,
        headers: Map<String, String>,
        http: OkHttpClient = client
    ): Pair<Int, JSONObject?> {
        val builder = Request.Builder().url(url).header("Content-Type", "application/json")
        headers.forEach { (k, v) -> builder.header(k, v) }
        val request = builder.post(payload.toString().toRequestBody(JSON_MEDIA_TYPE)).build()
        return runCatching {
            http.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@use resp.code to null
                val body = resp.body?.string() ?: return@use resp.code to null
                resp.code to JSONObject(body)
            }
        }.getOrElse { -1 to null }
    }

    private fun postJson(
        url: String,
        payload: JSONObject,
        headers: Map<String, String>,
        http: OkHttpClient = client
    ): JSONObject? = postJsonWithCode(url, payload, headers, http).second

    // ------------------------------------------------------------------ Stream resolution

    /** Finds candidate YouTube videoIds for a track, preferring any videoId already on the track. */
    suspend fun findVideoIds(
        track: Track,
        excludeVideoIds: Set<String> = emptySet(),
        tryHard: Boolean = false
    ): List<String> = withContext(Dispatchers.IO) {
        val collected = LinkedHashSet<String>()
        track.youtubeVideoId().takeIf { it.isNotBlank() && it !in excludeVideoIds }?.let { collected.add(it) }
        videoIdCache[cacheKey(track)]?.takeIf { it !in excludeVideoIds }?.let { collected.add(it) }
        if (collected.isNotEmpty() && !tryHard && excludeVideoIds.isEmpty()) {
            return@withContext collected.toList()
        }

        val primaryArtist = track.artist
            .split(Regex("""\s*(?:,|&|feat\.?|ft\.?|featuring|with)\s*""", RegexOption.IGNORE_CASE))
            .firstOrNull()?.trim()
            ?.takeUnless { it.equals("Unknown Artist", ignoreCase = true) || it.equals("Local Artist", ignoreCase = true) }
            .orEmpty()
        val query = "$primaryArtist ${track.title}".trim()
        if (query.isNotBlank()) {
            val results = searchSongs(query, 10)
                .filter { it.youtubeVideoId().isNotBlank() && it.youtubeVideoId() !in excludeVideoIds }
                .sortedBy { cand ->
                    if (track.durationMs > 0 && cand.durationMs > 0) abs(cand.durationMs - track.durationMs) else 0L
                }
            for (cand in results) {
                if (track.durationMs > 0 && cand.durationMs > 0 &&
                    abs(cand.durationMs - track.durationMs) > DURATION_TOLERANCE_MS
                ) continue
                collected.add(cand.youtubeVideoId())
                if (collected.size >= 3) break
            }
            // Fallback if track duration differed (e.g. album cut vs video version on legacy saved tracks)
            if (collected.isEmpty()) {
                results.take(2).forEach { collected.add(it.youtubeVideoId()) }
            }
        }
        collected.toList()
    }

    suspend fun resolveStream(
        track: Track,
        skipClientIds: Set<String> = emptySet(),
        excludeVideoIds: Set<String> = emptySet(),
        tryHard: Boolean = false,
        targetMaxBitrateKbps: Int = 320
    ): InnerTubeStreamResult? = withContext(Dispatchers.IO) {
        val allowedProfiles = playerProfiles.filter { it.id !in skipClientIds }
        if (allowedProfiles.isEmpty()) return@withContext null

        val http = if (tryHard) SharedHttpClient.persistent else client
        val probe = if (tryHard) SharedHttpClient.fast else probeClient

        val videoIds = findVideoIds(track, excludeVideoIds, tryHard)
        if (videoIds.isEmpty()) return@withContext null

        // Use already-cached visitorData immediately (0 ms) instead of blocking cold start on an extra round-trip.
        // Successful player/search responses populate cachedVisitorData via captureVisitorData(root);
        // only block on a forced visitorData refresh if the initial player race fails on tryHard.
        var visitorData = cachedVisitorData.takeIf {
            it.isNotBlank() && (System.currentTimeMillis() - visitorDataFetchedAtMs) < VISITOR_DATA_TTL_MS
        }.orEmpty()
        val directProfiles = allowedProfiles.filterNot { it.preferHlsOnly }
        val hlsProfile = allowedProfiles.firstOrNull { it.preferHlsOnly }

        val maxVideosToTry = if (tryHard) 3 else 2
        for (videoId in videoIds.take(maxVideosToTry)) {
            if (directProfiles.isNotEmpty()) {
                val stream = racePlayerProfiles(videoId, directProfiles, visitorData, track.durationMs, http, probe, targetMaxBitrateKbps)
                if (stream != null) {
                    if (excludeVideoIds.isEmpty()) videoIdCache[cacheKey(track)] = videoId
                    return@withContext stream
                }
                // Refresh visitorData once on tryHard if YouTube rotated or expired the session token
                if (tryHard) {
                    visitorData = getVisitorData(http, forceRefresh = true)
                    val retried = racePlayerProfiles(videoId, directProfiles, visitorData, track.durationMs, http, probe, targetMaxBitrateKbps)
                    if (retried != null) {
                        if (excludeVideoIds.isEmpty()) videoIdCache[cacheKey(track)] = videoId
                        return@withContext retried
                    }
                }
            }

            if (hlsProfile != null) {
                val hlsStream = fetchAudioStreamForVideoId(videoId, hlsProfile, visitorData, track.durationMs, http, probe, targetMaxBitrateKbps)
                if (hlsStream != null) {
                    if (excludeVideoIds.isEmpty()) videoIdCache[cacheKey(track)] = videoId
                    return@withContext hlsStream
                }
            }
        }
        null
    }

    private suspend fun racePlayerProfiles(
        videoId: String,
        profiles: List<PlayerClientProfile>,
        visitorData: String,
        expectedDurationMs: Long,
        http: OkHttpClient,
        probe: OkHttpClient,
        targetMaxBitrateKbps: Int
    ): InnerTubeStreamResult? = coroutineScope {
        if (profiles.isEmpty()) return@coroutineScope null
        val winner = CompletableDeferred<InnerTubeStreamResult?>()
        val remaining = AtomicInteger(profiles.size)

        val jobs = profiles.map { profile ->
            launch(Dispatchers.IO) {
                val res = fetchAudioStreamForVideoId(videoId, profile, visitorData, expectedDurationMs, http, probe, targetMaxBitrateKbps)
                if (res != null) {
                    winner.complete(res)
                } else if (remaining.decrementAndGet() == 0) {
                    winner.complete(null)
                }
            }
        }

        try {
            winner.await()
        } finally {
            jobs.forEach { it.cancel() }
        }
    }

    private fun fetchAudioStreamForVideoId(
        videoId: String,
        profile: PlayerClientProfile,
        visitorData: String,
        expectedDurationMs: Long,
        http: OkHttpClient,
        probe: OkHttpClient,
        targetMaxBitrateKbps: Int = 320
    ): InnerTubeStreamResult? {
        val cpn = generateRandomToken(16)
        val clientObj = JSONObject().apply {
            put("clientName", profile.clientName)
            put("clientVersion", profile.clientVersion)
            put("userAgent", profile.userAgent)
            put("hl", "en")
            put("gl", "US")
            put("utcOffsetMinutes", 0)
            profile.platform?.let { put("platform", it) }
            profile.clientScreen?.let { put("clientScreen", it) }
            profile.deviceMake?.let { put("deviceMake", it) }
            profile.deviceModel?.let { put("deviceModel", it) }
            profile.osName?.let { put("osName", it) }
            profile.osVersion?.let { put("osVersion", it) }
            profile.androidSdkVersion?.let { put("androidSdkVersion", it) }
            if (visitorData.isNotBlank()) {
                put("visitorData", visitorData)
            }
        }
        val payload = JSONObject().apply {
            put("context", JSONObject().apply { put("client", clientObj) })
            put("videoId", videoId)
            put("cpn", cpn)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }

        val playerUrl = if (profile.useGoogleApisPlayer) {
            "$YT_GAPIS_PLAYER_URL&t=${generateRandomToken(12)}&id=$videoId"
        } else {
            YT_PLAYER_URL
        }
        val reqHeaders = buildMap {
            put("Accept", "application/json")
            put("User-Agent", profile.userAgent)
            put("X-YouTube-Client-Name", profile.headerClientNameId)
            put("X-YouTube-Client-Version", profile.clientVersion)
            put("X-Goog-Api-Format-Version", "2")
            if (visitorData.isNotBlank()) {
                put("X-Goog-Visitor-Id", visitorData)
            }
        }

        val root = postJson(playerUrl, payload, reqHeaders, http) ?: return null
        captureVisitorData(root)

        val status = root.optJSONObject("playabilityStatus")?.optString("status", "") ?: ""
        if (!status.equals("OK", ignoreCase = true)) return null

        val durationSec = root.optJSONObject("videoDetails")
            ?.optString("lengthSeconds", "")?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
        if (durationSec > 0L && expectedDurationMs > 0L) {
            if (abs(durationSec - expectedDurationMs / 1000L) > 60L) return null
        }
        val resolvedDurationMs = if (durationSec > 0L) durationSec * 1000L else expectedDurationMs

        val streamingData = root.optJSONObject("streamingData") ?: return null
        val audioConfig = root.optJSONObject("playerConfig")?.optJSONObject("audioConfig")
        val loudnessDb = when {
            audioConfig != null && audioConfig.has("loudnessDb") ->
                audioConfig.optDouble("loudnessDb", Double.NaN).takeIf { it.isFinite() }?.toFloat()
            audioConfig != null && audioConfig.has("perceptualLoudnessDb") ->
                audioConfig.optDouble("perceptualLoudnessDb", Double.NaN).takeIf { it.isFinite() }?.toFloat()
            else -> null
        }
        val streamHeaders = mapOf("User-Agent" to profile.userAgent)

        if (!profile.preferHlsOnly) {
            val audioFormats = parseDirectAudioFormats(streamingData)
            val targetBps = targetMaxBitrateKbps * 1000
            val rankedFormats = if (targetMaxBitrateKbps <= 96) {
                // Data Saver / Low quality: prefer lowest reliable bitrate <= ~96 kbps first
                audioFormats.sortedWith(
                    compareByDescending<ParsedAudioFormat> { if (it.isOriginalAudio) 1 else 0 }
                        .thenByDescending { if (it.bitrateBps <= targetBps + 24_000) 1 else 0 }
                        .thenBy { it.bitrateBps }
                )
            } else if (targetMaxBitrateKbps <= 140) {
                // Medium quality (~128 kbps): prefer formats closest to 128 kbps without exceeding it much
                audioFormats.sortedWith(
                    compareByDescending<ParsedAudioFormat> { if (it.isOriginalAudio) 1 else 0 }
                        .thenByDescending { if (it.bitrateBps <= targetBps + 20_000) 1 else 0 }
                        .thenBy { abs(it.bitrateBps - 128_000) }
                )
            } else {
                // High quality: prefer M4A/Opus original audio at highest available bitrate
                audioFormats.sortedWith(
                    compareByDescending<ParsedAudioFormat> { if (it.isOriginalAudio) 1 else 0 }
                        .thenByDescending {
                            val lower = it.mimeType.lowercase()
                            when {
                                "audio/mp4" in lower || "mp4a" in lower -> 2
                                "audio/webm" in lower || "opus" in lower -> 1
                                else -> 0
                            }
                        }
                        .thenByDescending { it.bitrateBps }
                )
            }

            for (fmt in rankedFormats.take(2)) {
                if (verifyProgressiveStreamPlayable(fmt.url, profile.userAgent, probe)) {
                    return InnerTubeStreamResult(
                        videoId = videoId,
                        streamUrl = fmt.url,
                        headers = streamHeaders,
                        codecBadge = formatCodecBadge(fmt.mimeType),
                        bitrateKbps = (fmt.bitrateBps / 1000).coerceIn(64, 320),
                        durationMs = resolvedDurationMs,
                        clientId = profile.id,
                        loudnessDb = loudnessDb
                    )
                }
            }
        }

        val hlsUrl = streamingData.optString("hlsManifestUrl", "").trim()
        if (hlsUrl.startsWith("http") && verifyHlsManifestPlayable(hlsUrl, profile.userAgent, probe)) {
            return InnerTubeStreamResult(
                videoId = videoId,
                streamUrl = hlsUrl,
                headers = streamHeaders,
                codecBadge = "HLS",
                bitrateKbps = 160,
                durationMs = resolvedDurationMs,
                clientId = CLIENT_HLS,
                loudnessDb = loudnessDb
            )
        }

        return null
    }

    /**
     * Probes with an open-ended `Range: bytes=0-` request (matching ExoPlayer's actual playback
     * request) and reads 1 byte so GVS PO-token 403 blocks are detected immediately and rejected.
     */
    private fun verifyProgressiveStreamPlayable(url: String, userAgent: String, probe: OkHttpClient): Boolean {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Range", "bytes=0-")
            .build()
        return runCatching {
            probe.newCall(req).execute().use { resp ->
                if (resp.code != 206 && resp.code != 200) return@use false
                val contentType = resp.header("Content-Type").orEmpty().lowercase()
                if (contentType.startsWith("text/")) return@use false
                val firstByte = resp.body?.byteStream()?.read() ?: -1
                firstByte != -1
            }
        }.getOrDefault(false)
    }

    private fun verifyHlsManifestPlayable(url: String, userAgent: String, probe: OkHttpClient): Boolean {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .build()
        return runCatching {
            probe.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use false
                val head = resp.body?.string().orEmpty()
                head.contains("#EXTM3U")
            }
        }.getOrDefault(false)
    }

    private fun parseDirectAudioFormats(streamingData: JSONObject): List<ParsedAudioFormat> {
        val adaptive = streamingData.optJSONArray("adaptiveFormats") ?: return emptyList()
        val out = mutableListOf<ParsedAudioFormat>()
        for (i in 0 until adaptive.length()) {
            val obj = adaptive.optJSONObject(i) ?: continue
            val mimeType = obj.optString("mimeType", "").trim()
            if (!mimeType.startsWith("audio/", ignoreCase = true)) continue
            val url = obj.optString("url", "").trim()
            if (url.isBlank() || !url.startsWith("http")) continue
            val itag = obj.optInt("itag", 0)
            val audioChannels = obj.optInt("audioChannels", 2)
            val lowerMime = mimeType.lowercase()
            // Reject 5.1/spatial/Dolby surround formats (e.g. VISIONOS itag 258/327/328/380)
            // because 6ch -> 2ch downmixing on phone speakers causes severe peak clipping/crackling.
            if (audioChannels > 2 ||
                itag in SURROUND_ITAGS ||
                "ec-3" in lowerMime ||
                "ac-3" in lowerMime ||
                "iamf" in lowerMime ||
                "dtse" in lowerMime
            ) continue
            val bitrate = obj.optInt("averageBitrate", 0).takeIf { it > 0 } ?: obj.optInt("bitrate", 128_000)
            val audioTrack = obj.optJSONObject("audioTrack")
            val isOriginal = audioTrack == null ||
                audioTrack.optBoolean("audioIsDefault", false) ||
                audioTrack.optString("id", "").contains("original", ignoreCase = true)
            out.add(
                ParsedAudioFormat(
                    url = url,
                    mimeType = mimeType,
                    bitrateBps = bitrate.coerceAtLeast(64_000),
                    itag = itag,
                    isOriginalAudio = isOriginal
                )
            )
        }
        return out
    }

    // ------------------------------------------------------------------ Parsing

    private fun collectArtistItems(
        node: Any?,
        out: MutableList<Pair<String, String>>,
        seenKeys: MutableSet<String>
    ) {
        when (node) {
            is JSONObject -> {
                node.optJSONObject("musicCardShelfRenderer")?.let { card ->
                    val name = joinRunsText(card.optJSONObject("title")?.optJSONArray("runs")).trim()
                    val thumbs = card.optJSONObject("thumbnail")
                        ?.optJSONObject("musicThumbnailRenderer")
                        ?.optJSONObject("thumbnail")
                        ?.optJSONArray("thumbnails")
                    val art = upgradeArtistAvatarUrl(pickBestThumbnailUrl(thumbs))
                    if (name.isNotBlank() && art.isNotBlank() && seenKeys.add(name.lowercase())) {
                        out.add(name to art)
                    }
                }
                node.optJSONObject("musicResponsiveListItemRenderer")?.let { renderer ->
                    val flexColumns = renderer.optJSONArray("flexColumns")
                    val name = joinRunsText(
                        flexColumns?.optJSONObject(0)
                            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                            ?.optJSONObject("text")
                            ?.optJSONArray("runs")
                    ).trim()
                    val thumbs = renderer.optJSONObject("thumbnail")
                        ?.optJSONObject("musicThumbnailRenderer")
                        ?.optJSONObject("thumbnail")
                        ?.optJSONArray("thumbnails")
                    val art = upgradeArtistAvatarUrl(pickBestThumbnailUrl(thumbs))
                    if (name.isNotBlank() && art.isNotBlank() && seenKeys.add(name.lowercase())) {
                        out.add(name to art)
                    }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (key == "musicResponsiveListItemRenderer" || key == "musicCardShelfRenderer") continue
                    collectArtistItems(node.opt(key), out, seenKeys)
                }
            }
            is JSONArray -> for (i in 0 until node.length()) collectArtistItems(node.opt(i), out, seenKeys)
        }
    }

    private fun pickBestThumbnailUrl(thumbnails: JSONArray?): String {
        if (thumbnails == null || thumbnails.length() == 0) return ""
        var bestUrl = ""
        var bestWidth = -1
        for (i in 0 until thumbnails.length()) {
            val obj = thumbnails.optJSONObject(i) ?: continue
            val url = obj.optString("url", "").trim()
            if (url.isBlank()) continue
            val w = obj.optInt("width", 0)
            if (w >= bestWidth) {
                bestWidth = w
                bestUrl = url
            }
        }
        return if (bestUrl.startsWith("//")) "https:$bestUrl" else bestUrl
    }

    private fun upgradeArtistAvatarUrl(rawUrl: String): String {
        if (rawUrl.isBlank()) return ""
        return when {
            Regex("""=w\d+-h\d+.*$""").containsMatchIn(rawUrl) ->
                rawUrl.replace(Regex("""=w\d+-h\d+.*$"""), "=w544-h544-p-l90-rj")
            Regex("""=s\d+.*$""").containsMatchIn(rawUrl) ->
                rawUrl.replace(Regex("""=s\d+.*$"""), "=s544-c-k-c0x00ffffff-no-rj")
            else -> rawUrl
        }
    }

    private fun collectMusicItems(node: Any?, out: MutableList<Track>, seenIds: MutableSet<String>) {
        when (node) {
            is JSONObject -> {
                node.optJSONObject("musicResponsiveListItemRenderer")?.let { renderer ->
                    parseMusicItemRenderer(renderer)?.let { t -> if (seenIds.add(t.pipedVideoId)) out.add(t) }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (key == "musicResponsiveListItemRenderer") continue
                    collectMusicItems(node.opt(key), out, seenIds)
                }
            }
            is JSONArray -> for (i in 0 until node.length()) collectMusicItems(node.opt(i), out, seenIds)
        }
    }

    private fun collectPanelItems(node: Any?, out: MutableList<Track>, seenIds: MutableSet<String>) {
        when (node) {
            is JSONObject -> {
                node.optJSONObject("playlistPanelVideoRenderer")?.let { renderer ->
                    parsePanelRenderer(renderer)?.let { t -> if (seenIds.add(t.pipedVideoId)) out.add(t) }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (key == "playlistPanelVideoRenderer") continue
                    collectPanelItems(node.opt(key), out, seenIds)
                }
            }
            is JSONArray -> for (i in 0 until node.length()) collectPanelItems(node.opt(i), out, seenIds)
        }
    }

    private fun parseMusicItemRenderer(renderer: JSONObject): Track? {
        val videoId = renderer.optJSONObject("playlistItemData")?.optString("videoId", "")?.trim()
            ?.takeIf { VIDEO_ID_REGEX.matches(it) }
            ?: renderer.optJSONObject("overlay")
                ?.optJSONObject("musicItemThumbnailOverlayRenderer")
                ?.optJSONObject("content")
                ?.optJSONObject("musicPlayButtonRenderer")
                ?.optJSONObject("playNavigationEndpoint")
                ?.optJSONObject("watchEndpoint")
                ?.optString("videoId", "")?.trim()
                ?.takeIf { VIDEO_ID_REGEX.matches(it) }
            ?: findFirstVideoIdInFlexColumns(renderer)
            ?: return null

        val flexColumns = renderer.optJSONArray("flexColumns") ?: return null
        fun columnRuns(index: Int): JSONArray? = flexColumns.optJSONObject(index)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")?.optJSONArray("runs")

        val title = joinRunsText(columnRuns(0)).trim()
        if (title.isBlank()) return null

        var durationSec = 0L
        val textSegments = mutableListOf<String>()
        for (seg in splitSegments(columnRuns(1))) {
            val parsedDur = parseDurationSeconds(seg)
            if (parsedDur > 0L) {
                durationSec = parsedDur
                continue
            }
            val lower = seg.lowercase()
            if (lower in MUSIC_TYPE_LABELS || lower.endsWith("plays") || lower.endsWith("views")) continue
            textSegments.add(seg)
        }
        if (durationSec == 0L) {
            val fixed = renderer.optJSONArray("fixedColumns")
            if (fixed != null) {
                for (i in 0 until fixed.length()) {
                    val text = joinRunsText(
                        fixed.optJSONObject(i)
                            ?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")
                            ?.optJSONObject("text")?.optJSONArray("runs")
                    )
                    val parsed = parseDurationSeconds(text)
                    if (parsed > 0L) {
                        durationSec = parsed
                        break
                    }
                }
            }
        }

        val thumbs = renderer.optJSONObject("thumbnail")
            ?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")

        val explicit = renderer.optJSONArray("badges")?.let { badges ->
            (0 until badges.length()).any {
                badges.optJSONObject(it)?.optJSONObject("musicInlineBadgeRenderer")
                    ?.optJSONObject("icon")?.optString("iconType") == "MUSIC_EXPLICIT_BADGE"
            }
        } ?: false

        return buildTrack(
            videoId = videoId,
            title = title,
            artist = textSegments.getOrNull(0).orEmpty(),
            album = textSegments.getOrNull(1).orEmpty(),
            durationSec = durationSec,
            thumbnails = thumbs,
            explicit = explicit
        )
    }

    private fun findFirstVideoIdInFlexColumns(renderer: JSONObject): String? {
        val flex = renderer.optJSONArray("flexColumns") ?: return null
        val runs = flex.optJSONObject(0)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")
            ?.optJSONArray("runs") ?: return null
        for (i in 0 until runs.length()) {
            val vid = runs.optJSONObject(i)
                ?.optJSONObject("navigationEndpoint")
                ?.optJSONObject("watchEndpoint")
                ?.optString("videoId", "")
                ?.trim()
            if (!vid.isNullOrBlank() && VIDEO_ID_REGEX.matches(vid)) return vid
        }
        return null
    }

    private fun parsePanelRenderer(renderer: JSONObject): Track? {
        val videoId = renderer.optString("videoId", "").trim().takeIf { VIDEO_ID_REGEX.matches(it) } ?: return null
        val title = joinRunsText(renderer.optJSONObject("title")?.optJSONArray("runs")).trim()
        if (title.isBlank()) return null
        val segments = splitSegments(renderer.optJSONObject("longBylineText")?.optJSONArray("runs"))
        val year = segments.firstOrNull { it.length == 4 && it.all(Char::isDigit) }.orEmpty()
        val nonYearSegments = segments.filterNot { it == year }
        val durationSec = parseDurationSeconds(
            joinRunsText(renderer.optJSONObject("lengthText")?.optJSONArray("runs"))
        )
        return buildTrack(
            videoId = videoId,
            title = title,
            artist = nonYearSegments.getOrNull(0).orEmpty(),
            album = nonYearSegments.getOrNull(1).orEmpty(),
            durationSec = durationSec,
            thumbnails = renderer.optJSONObject("thumbnail")?.optJSONArray("thumbnails"),
            explicit = false,
            releaseYear = year
        )
    }

    private fun buildTrack(
        videoId: String,
        title: String,
        artist: String,
        album: String,
        durationSec: Long,
        thumbnails: JSONArray?,
        explicit: Boolean,
        releaseYear: String = ""
    ): Track {
        val rawArt = thumbnails?.optJSONObject(thumbnails.length() - 1)?.optString("url", "").orEmpty()
        val art = rawArt.replace(Regex("""=w\d+-h\d+.*$"""), "=w600-h600-l90-rj")
        return Track(
            id = "yt_$videoId",
            title = title,
            artist = artist.ifBlank { "Unknown Artist" },
            album = album,
            artworkUrl = art,
            audioUrl = "",
            pipedVideoId = videoId,
            durationMs = durationSec * 1000L,
            source = TrackSource.MUSIC_CATALOG,
            genre = "Music",
            codecBadge = "M4A",
            bitrateKbps = 0,
            isExplicit = explicit,
            releaseYear = releaseYear
        )
    }

    private fun splitSegments(runs: JSONArray?): List<String> {
        if (runs == null) return emptyList()
        val segments = mutableListOf<String>()
        val current = StringBuilder()
        for (i in 0 until runs.length()) {
            val text = runs.optJSONObject(i)?.optString("text", "").orEmpty()
            if (text.trim() == "•") {
                current.toString().trim().takeIf { it.isNotBlank() }?.let { segments.add(it) }
                current.clear()
            } else {
                current.append(text)
            }
        }
        current.toString().trim().takeIf { it.isNotBlank() }?.let { segments.add(it) }
        return segments
    }

    private fun joinRunsText(runs: JSONArray?): String {
        if (runs == null) return ""
        val sb = StringBuilder()
        for (i in 0 until runs.length()) sb.append(runs.optJSONObject(i)?.optString("text", "").orEmpty())
        return sb.toString()
    }

    internal fun parseDurationSeconds(raw: String): Long {
        val trimmed = raw.trim()
        if (!DURATION_REGEX.matches(trimmed)) return 0L
        val parts = trimmed.split(":").mapNotNull { it.toLongOrNull() }
        return when (parts.size) {
            2 -> parts[0] * 60L + parts[1]
            3 -> parts[0] * 3600L + parts[1] * 60L + parts[2]
            else -> 0L
        }
    }

    private fun formatCodecBadge(mimeType: String): String {
        val lower = mimeType.lowercase()
        return when {
            "opus" in lower -> "OPUS"
            "mp4a" in lower || "audio/mp4" in lower -> "M4A"
            "webm" in lower -> "WEBM"
            else -> "AUDIO"
        }
    }

    companion object {
        const val CLIENT_VISIONOS = "visionos"
        const val CLIENT_IOS_PRODUCER = "ios_producer"
        const val CLIENT_HLS = "hls"

        const val VISIONOS_USER_AGENT =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15"

        private const val YT_MUSIC_HOME_URL = "https://music.youtube.com/"
        private const val YT_MUSIC_SEARCH_URL = "https://music.youtube.com/youtubei/v1/search?prettyPrint=false"
        private const val YT_MUSIC_BROWSE_URL = "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false"
        private const val YT_MUSIC_NEXT_URL = "https://music.youtube.com/youtubei/v1/next?prettyPrint=false"
        private const val YT_VISITOR_ID_URL = "https://music.youtube.com/youtubei/v1/visitor_id?prettyPrint=false"
        private const val YT_PLAYER_URL = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false"
        private const val YT_GAPIS_PLAYER_URL = "https://youtubei.googleapis.com/youtubei/v1/player?prettyPrint=false"

        private const val YT_MUSIC_SONGS_FILTER_PARAM = "EgWKAQIIAWoKEAkQBRAKEAMQBA=="
        private const val YT_MUSIC_VIDEOS_FILTER_PARAM = "EgWKAQIIAUICCAFqChAEEAUQAxAKEAk="
        private const val YT_MUSIC_ARTISTS_FILTER_PARAM = "EgWKAQIgAWoKEAkQBRAKEAMQBA=="
        private const val WEB_REMIX_VERSION = "1.20261213.16.00"
        private const val WEB_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"

        private const val VISITOR_DATA_TTL_MS = 25L * 60 * 1000L
        private const val DURATION_TOLERANCE_MS = 35_000L
        private const val NONCE_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val VIDEO_ID_REGEX = Regex("""^[A-Za-z0-9_-]{11}$""")
        private val DURATION_REGEX = Regex("""^\d{1,2}:\d{2}(?::\d{2})?$""")
        private val VISITOR_SW_REGEX = Regex("""Cg[A-Za-z0-9%_-]{20,}""")
        private val LIVE_CLIENT_VERSION_REGEX = Regex(""""INNERTUBE_CLIENT_VERSION"\s*:\s*"([^"]+)"""")
        private val LIVE_API_KEY_REGEX = Regex(""""INNERTUBE_API_KEY"\s*:\s*"([^"]+)"""")
        private val LIVE_VISITOR_DATA_REGEX = Regex(""""VISITOR_DATA"\s*:\s*"([^"]+)"""")
        private val MUSIC_TYPE_LABELS = setOf("song", "video", "single", "album", "ep", "podcast", "episode")
        private val SURROUND_ITAGS = setOf(256, 258, 327, 328, 338, 380, 773)
    }
}
