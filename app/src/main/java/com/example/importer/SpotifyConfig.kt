package com.example.importer

import java.net.URLEncoder

/**
 * Single configuration file for unofficial Spotify playlist extraction (ported from SpotifyScraper).
 *
 * When Spotify rotates its persisted-query SHA-256 hash, pathfinder URL, embed URL, or required
 * headers, edit ONLY this file — no other importer or UI class needs to change.
 *
 * Anonymous access tokens are never persisted; they live in memory only during an import run.
 */
data class SpotifyConfig(
    val embedPlaylistBaseUrl: String = DEFAULT_EMBED_PLAYLIST_BASE_URL,
    val pathfinderUrl: String = DEFAULT_PATHFINDER_URL,
    val playlistOperationName: String = DEFAULT_PLAYLIST_OPERATION_NAME,
    val playlistPersistedQueryHash: String = DEFAULT_PLAYLIST_PERSISTED_QUERY_HASH,
    val pageLimit: Int = DEFAULT_PAGE_LIMIT,
    val userAgent: String = DEFAULT_USER_AGENT,
    val embedHeaders: Map<String, String> = DEFAULT_EMBED_HEADERS,
    val pathfinderExtraHeaders: Map<String, String> = DEFAULT_PATHFINDER_HEADERS,
    val timeoutMs: Long = 15_000L
) {
    fun buildEmbedUrl(playlistId: String): String =
        "${embedPlaylistBaseUrl.trimEnd('/')}/$playlistId"

    fun buildPathfinderPlaylistUrl(playlistId: String, offset: Int = 0, limit: Int = pageLimit): String {
        val variables = """{"uri":"spotify:playlist:$playlistId","offset":$offset,"limit":$limit,"enableWatchFeedEntrypoint":false}"""
        val extensions = """{"persistedQuery":{"version":1,"sha256Hash":"$playlistPersistedQueryHash"}}"""
        val q = listOf(
            "operationName" to playlistOperationName,
            "variables" to variables,
            "extensions" to extensions
        ).joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
        return "$pathfinderUrl?$q"
    }

    fun buildPathfinderHeaders(anonymousAccessToken: String): Map<String, String> =
        buildMap {
            putAll(pathfinderExtraHeaders)
            put("Authorization", "Bearer $anonymousAccessToken")
            put("User-Agent", userAgent)
        }

    companion object {
        const val DEFAULT_EMBED_PLAYLIST_BASE_URL = "https://open.spotify.com/embed/playlist"
        const val DEFAULT_PATHFINDER_URL = "https://api-partner.spotify.com/pathfinder/v1/query"
        const val DEFAULT_PLAYLIST_OPERATION_NAME = "fetchPlaylist"
        // Exact hash from SpotifyScraper (src/spotify_scraper/api/pathfinder.py)
        const val DEFAULT_PLAYLIST_PERSISTED_QUERY_HASH =
            "a65e12194ed5fc443a1cdebed5fabe33ca5b07b987185d63c72483867ad13cb4"
        const val DEFAULT_PAGE_LIMIT = 100

        const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        val DEFAULT_EMBED_HEADERS: Map<String, String> = linkedMapOf(
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Accept-Language" to "en-US,en;q=0.9",
            "Referer" to "https://open.spotify.com/"
        )

        val DEFAULT_PATHFINDER_HEADERS: Map<String, String> = linkedMapOf(
            "Accept" to "application/json",
            "app-platform" to "WebPlayer",
            "Origin" to "https://open.spotify.com",
            "Referer" to "https://open.spotify.com/"
        )
    }
}
