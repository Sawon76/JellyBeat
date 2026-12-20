package com.example.importer

import android.util.Log
import com.example.BuildConfig
import com.example.data.remote.SharedHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class SpotifyImportException(message: String) : Exception(message)

/**
 * Unofficial Spotify public playlist reader (ported from SpotifyScraper).
 *
 * - Requests the public embed page `https://open.spotify.com/embed/playlist/<id>` and parses
 *   `<script id="__NEXT_DATA__">`.
 * - Tier 1 (full list): uses the short-lived anonymous bearer token (held in RAM only) to page
 *   through Spotify's GraphQL `pathfinder` `fetchPlaylist` endpoint until all tracks are read.
 * - Tier 2 (fallback): parses `props.pageProps.state.data.entity.trackList` from the embed page
 *   (limited to first 100 tracks; sets `truncatedAt100 = true` when hit).
 * - All URLs, hashes, headers, and User-Agent live solely in [SpotifyConfig].
 */
class SpotifyPlaylistImporter(
    private val config: SpotifyConfig = SpotifyConfig(),
    baseHttpClient: OkHttpClient = SharedHttpClient.persistent
) {

    private val httpClient: OkHttpClient = baseHttpClient.newBuilder()
        .connectTimeout(config.timeoutMs, TimeUnit.MILLISECONDS)
        .readTimeout(config.timeoutMs, TimeUnit.MILLISECONDS)
        .callTimeout(config.timeoutMs, TimeUnit.MILLISECONDS)
        .build()

    data class RawSpotifyPlaylist(
        val name: String,
        val owner: String,
        val coverUrl: String,
        val tracks: List<SourcePlaylistTrack>,
        val truncatedAt100: Boolean
    )

    internal data class EmbedParseResult(
        val accessToken: String?,
        val playlistName: String,
        val owner: String,
        val coverUrl: String,
        val embedTracks: List<SourcePlaylistTrack>
    )

    internal data class PathfinderPageResult(
        val playlistName: String,
        val owner: String,
        val coverUrl: String,
        val totalCount: Int,
        val tracks: List<SourcePlaylistTrack>
    )

    suspend fun fetchPublicPlaylist(playlistId: String): RawSpotifyPlaylist = withContext(Dispatchers.IO) {
        val embedUrl = config.buildEmbedUrl(playlistId)
        val embedReq = Request.Builder()
            .url(embedUrl)
            .header("User-Agent", config.userAgent)
            .apply { config.embedHeaders.forEach { (k, v) -> header(k, v) } }
            .build()

        val html = try {
            httpClient.newCall(embedReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    logDebug("Embed HTTP ${resp.code}", body)
                    throw SpotifyImportException(GENERIC_FAILURE_MESSAGE)
                }
                body
            }
        } catch (e: SpotifyImportException) {
            throw e
        } catch (e: Exception) {
            logDebug("Embed network error", e.message.orEmpty())
            throw SpotifyImportException("No internet connection or Spotify could not be reached.")
        }

        val embed = parseEmbedHtml(html)
            ?: run {
                logDebug("Embed parse failure", html)
                throw SpotifyImportException(GENERIC_FAILURE_MESSAGE)
            }

        // Tier 1: Full paginated playlist via Pathfinder GraphQL using in-memory anonymous token
        if (!embed.accessToken.isNullOrBlank()) {
            val tier1 = runCatching { fetchAllPagesViaPathfinder(playlistId, embed.accessToken) }.getOrNull()
            if (tier1 != null && tier1.tracks.isNotEmpty()) {
                return@withContext tier1
            }
        }

        // Tier 2: Fallback to embed page JSON (capped at first 100 tracks)
        if (embed.embedTracks.isNotEmpty()) {
            return@withContext RawSpotifyPlaylist(
                name = embed.playlistName.ifBlank { "Spotify Playlist" },
                owner = embed.owner,
                coverUrl = embed.coverUrl,
                tracks = embed.embedTracks,
                truncatedAt100 = embed.embedTracks.size >= 100
            )
        }

        logDebug("Both Spotify tiers empty", "playlistId=$playlistId")
        throw SpotifyImportException(GENERIC_FAILURE_MESSAGE)
    }

    private suspend fun fetchAllPagesViaPathfinder(
        playlistId: String,
        anonymousToken: String
    ): RawSpotifyPlaylist? {
        val allTracks = mutableListOf<SourcePlaylistTrack>()
        var offset = 0
        var totalCount = Int.MAX_VALUE
        var name = ""
        var owner = ""
        var cover = ""
        var pageGuard = 0

        while (offset < totalCount && pageGuard < MAX_PAGES) {
            currentCoroutineContext().ensureActive()
            pageGuard++
            val url = config.buildPathfinderPlaylistUrl(playlistId, offset = offset, limit = config.pageLimit)
            val req = Request.Builder()
                .url(url)
                .apply {
                    config.buildPathfinderHeaders(anonymousToken).forEach { (k, v) -> header(k, v) }
                }
                .build()

            val body = httpClient.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    logDebug("Pathfinder HTTP ${resp.code}", text)
                    return null
                }
                text
            }

            val page = parsePathfinderPage(body) ?: run {
                logDebug("Pathfinder parse failure", body)
                return null
            }

            if (name.isBlank()) name = page.playlistName
            if (owner.isBlank()) owner = page.owner
            if (cover.isBlank()) cover = page.coverUrl
            totalCount = page.totalCount

            if (page.tracks.isEmpty()) break
            allTracks.addAll(page.tracks)
            offset += config.pageLimit
        }

        if (allTracks.isEmpty()) return null
        return RawSpotifyPlaylist(
            name = name.ifBlank { "Spotify Playlist" },
            owner = owner,
            coverUrl = cover,
            tracks = allTracks,
            truncatedAt100 = false
        )
    }

    private fun logDebug(stage: String, snippet: String) {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "$stage: ${snippet.replace('\n', ' ').take(240)}")
        }
    }

    companion object {
        private const val TAG = "SpotifyImporter"
        private const val MAX_PAGES = 25 // up to 2,500 tracks
        const val GENERIC_FAILURE_MESSAGE =
            "Couldn't read this playlist. It may be private, or Spotify changed something."

        private val NEXT_DATA_REGEX = Regex(
            """<script\s+id="__NEXT_DATA__"\s+type="application/json">(.*?)</script>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )

        /**
         * Pure parser for Spotify embed HTML (`__NEXT_DATA__`).
         */
        internal fun parseEmbedHtml(html: String): EmbedParseResult? {
            val jsonStr = NEXT_DATA_REGEX.find(html)?.groupValues?.getOrNull(1) ?: return null
            return parseEmbedNextDataJson(jsonStr)
        }

        /**
         * Pure parser for the decoded `__NEXT_DATA__` JSON payload (unit-testable without network).
         */
        internal fun parseEmbedNextDataJson(nextDataJson: String): EmbedParseResult? {
            val root = runCatching { JSONObject(nextDataJson) }.getOrNull() ?: return null
            val pageProps = root.optJSONObject("props")?.optJSONObject("pageProps") ?: return null
            if (pageProps.has("status") || pageProps.has("forbiddenReason")) {
                return null // Private or unavailable playlist
            }
            val state = pageProps.optJSONObject("state") ?: return null
            val session = state.optJSONObject("settings")?.optJSONObject("session")
            val accessToken = session?.optString("accessToken", "")?.takeIf { it.isNotBlank() }

            val entity = state.optJSONObject("data")?.optJSONObject("entity") ?: return null
            val name = entity.optString("name", "").ifBlank { entity.optString("title", "") }.trim()
            val owner = entity.optString("subtitle", "").trim()
            val coverSources = entity.optJSONObject("coverArt")?.optJSONArray("sources")
                ?: entity.optJSONObject("visualIdentity")?.optJSONArray("image")
            val coverUrl = pickLargestImageUrl(coverSources)

            val trackList = entity.optJSONArray("trackList")
            val tracks = mutableListOf<SourcePlaylistTrack>()
            if (trackList != null) {
                for (i in 0 until trackList.length()) {
                    val item = trackList.optJSONObject(i) ?: continue
                    val title = item.optString("title", "").trim()
                    if (title.isBlank()) continue
                    val rawArtist = item.optString("subtitle", "")
                        .replace('\u00A0', ' ')
                        .trim()
                    val durationMs = item.optLong("duration", 0L).coerceAtLeast(0L)
                    val uri = item.optString("uri", "")
                    val trackId = uri.substringAfterLast(':').ifBlank { "sp_embed_$i" }
                    tracks.add(
                        SourcePlaylistTrack(
                            sourceId = trackId,
                            title = title,
                            artist = rawArtist.ifBlank { "Unknown Artist" },
                            album = "",
                            durationMs = durationMs,
                            isrc = null,
                            coverUrl = coverUrl
                        )
                    )
                }
            }

            return EmbedParseResult(
                accessToken = accessToken,
                playlistName = name,
                owner = owner,
                coverUrl = coverUrl,
                embedTracks = tracks
            )
        }

        /**
         * Pure parser for a Spotify Pathfinder `fetchPlaylist` GraphQL JSON page.
         */
        internal fun parsePathfinderPage(jsonBody: String): PathfinderPageResult? {
            val root = runCatching { JSONObject(jsonBody) }.getOrNull() ?: return null
            val errors = root.optJSONArray("errors")
            if (errors != null && errors.length() > 0) return null

            val playlistV2 = root.optJSONObject("data")?.optJSONObject("playlistV2") ?: return null
            val name = playlistV2.optString("name", "").trim()
            val owner = playlistV2.optJSONObject("ownerV2")
                ?.optJSONObject("data")
                ?.optString("name", "")
                ?.trim()
                .orEmpty()

            val imagesItems = playlistV2.optJSONObject("images")?.optJSONArray("items")
            val coverUrl = if (imagesItems != null && imagesItems.length() > 0) {
                pickLargestImageUrl(imagesItems.optJSONObject(0)?.optJSONArray("sources"))
            } else ""

            val content = playlistV2.optJSONObject("content") ?: return null
            val totalCount = content.optInt("totalCount", 0)
            val items = content.optJSONArray("items") ?: return null

            val tracks = mutableListOf<SourcePlaylistTrack>()
            for (i in 0 until items.length()) {
                val entry = items.optJSONObject(i) ?: continue
                val data = entry.optJSONObject("itemV2")?.optJSONObject("data") ?: continue
                val typeName = data.optString("__typename", "")
                if (typeName.isNotBlank() && typeName != "Track") continue

                val title = data.optString("name", "").trim()
                if (title.isBlank()) continue

                val uri = data.optString("uri", "")
                val trackId = uri.substringAfterLast(':').ifBlank { "sp_pf_$i" }

                val artistsArr = data.optJSONObject("artists")?.optJSONArray("items")
                val artistNames = mutableListOf<String>()
                if (artistsArr != null) {
                    for (j in 0 until artistsArr.length()) {
                        val aName = artistsArr.optJSONObject(j)
                            ?.optJSONObject("profile")
                            ?.optString("name", "")
                            ?.trim()
                        if (!aName.isNullOrBlank()) artistNames.add(aName)
                    }
                }
                val artistStr = artistNames.joinToString(", ").ifBlank { "Unknown Artist" }

                val albumObj = data.optJSONObject("albumOfTrack")
                val albumName = albumObj?.optString("name", "")?.trim().orEmpty()
                val trackCover = pickLargestImageUrl(albumObj?.optJSONObject("coverArt")?.optJSONArray("sources"))
                    .ifBlank { coverUrl }

                val durationMs = data.optJSONObject("trackDuration")?.optLong("totalMilliseconds", 0L)
                    ?.takeIf { it > 0L }
                    ?: data.optJSONObject("duration")?.optLong("totalMilliseconds", 0L)
                    ?: 0L

                val isrc = data.optJSONObject("externalIds")?.optString("isrc", "")
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }

                tracks.add(
                    SourcePlaylistTrack(
                        sourceId = trackId,
                        title = title,
                        artist = artistStr,
                        album = albumName,
                        durationMs = durationMs.coerceAtLeast(0L),
                        isrc = isrc,
                        coverUrl = trackCover
                    )
                )
            }

            return PathfinderPageResult(
                playlistName = name,
                owner = owner,
                coverUrl = coverUrl,
                totalCount = totalCount.coerceAtLeast(tracks.size),
                tracks = tracks
            )
        }

        private fun pickLargestImageUrl(sources: org.json.JSONArray?): String {
            if (sources == null || sources.length() == 0) return ""
            var bestUrl = ""
            var bestSize = -1
            for (i in 0 until sources.length()) {
                val obj = sources.optJSONObject(i) ?: continue
                val url = obj.optString("url", "").trim()
                if (!url.startsWith("https://")) continue
                val w = obj.optInt("width", obj.optInt("maxWidth", 0))
                if (w >= bestSize) {
                    bestSize = w
                    bestUrl = url
                }
            }
            return bestUrl
        }
    }
}
