package com.example.importer

import java.net.URI

/**
 * Parses and normalizes pasted or shared playlist URLs for Spotify and YouTube / YouTube Music.
 */
sealed class ParsedPlaylistUrl {
    data class Spotify(val playlistId: String, val canonicalUrl: String) : ParsedPlaylistUrl()
    data class YouTube(val listId: String, val canonicalUrl: String) : ParsedPlaylistUrl()
    data class Unsupported(val reason: String) : ParsedPlaylistUrl()
    data class Invalid(val reason: String) : ParsedPlaylistUrl()
}

object PlaylistUrlParser {

    private val SPOTIFY_URI_PLAYLIST = Regex("""^spotify:playlist:([A-Za-z0-9]{10,40})$""", RegexOption.IGNORE_CASE)
    private val SPOTIFY_URI_OTHER = Regex("""^spotify:(album|track|artist|user|collection):""", RegexOption.IGNORE_CASE)
    private val SPOTIFY_PLAYLIST_PATH = Regex("""^(?:/intl-[a-z]{2}(?:-[a-z]{2})?)?/playlist/([A-Za-z0-9]{10,40})(?:/.*)?$""", RegexOption.IGNORE_CASE)
    private val YOUTUBE_ID_PATTERN = Regex("""^[A-Za-z0-9_-]{8,120}$""")
    private val URL_IN_TEXT = Regex("""(https?://\S+|spotify:[A-Za-z0-9:]+)""", RegexOption.IGNORE_CASE)

    /**
     * Extracts the first URL/URI from shared text (e.g., Android ACTION_SEND share payloads like
     * `"Check out this playlist https://open.spotify.com/playlist/..."`) and classifies it.
     */
    fun parse(rawInput: String): ParsedPlaylistUrl {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank()) {
            return ParsedPlaylistUrl.Invalid("Paste a public Spotify or YouTube playlist link.")
        }
        val candidate = URL_IN_TEXT.find(trimmed)?.value?.trimEnd('.', ',', ')', ']', '"', '\'') ?: trimmed

        // 1. spotify:playlist:<id>
        SPOTIFY_URI_PLAYLIST.matchEntire(candidate)?.let { match ->
            val id = match.groupValues[1]
            return ParsedPlaylistUrl.Spotify(
                playlistId = id,
                canonicalUrl = "https://open.spotify.com/playlist/$id"
            )
        }
        if (SPOTIFY_URI_OTHER.containsMatchIn(candidate)) {
            return ParsedPlaylistUrl.Unsupported(
                "Only public Spotify playlists are supported (not albums, tracks, or Liked Songs)."
            )
        }

        val uri = runCatching { URI(candidate) }.getOrNull()
            ?: return ParsedPlaylistUrl.Invalid("That doesn't look like a valid playlist link.")
        val host = uri.host?.lowercase()?.removePrefix("www.")?.removePrefix("m.") ?: ""
        val path = uri.path.orEmpty()

        // 2. Spotify web URLs
        if (host == "open.spotify.com" || host == "play.spotify.com") {
            SPOTIFY_PLAYLIST_PATH.matchEntire(path)?.let { match ->
                val id = match.groupValues[1]
                return ParsedPlaylistUrl.Spotify(
                    playlistId = id,
                    canonicalUrl = "https://open.spotify.com/playlist/$id"
                )
            }
            if (path.contains("/album/", ignoreCase = true) ||
                path.contains("/collection/", ignoreCase = true) ||
                path.contains("/track/", ignoreCase = true) ||
                path.contains("/artist/", ignoreCase = true)
            ) {
                return ParsedPlaylistUrl.Unsupported(
                    "Spotify albums, tracks, and Liked Songs are not supported in this version. Paste a public playlist link."
                )
            }
            return ParsedPlaylistUrl.Invalid("Could not find a Spotify playlist ID in that link.")
        }

        // 3. YouTube / YouTube Music / youtu.be URLs
        if (host == "youtube.com" || host == "music.youtube.com" || host == "youtu.be") {
            val listId = extractQueryParam(uri.rawQuery, "list")
            if (listId.isNullOrBlank()) {
                return ParsedPlaylistUrl.Invalid(
                    "No playlist ID (?list=...) found in that YouTube link."
                )
            }
            if (listId.startsWith("RD", ignoreCase = true)) {
                return ParsedPlaylistUrl.Unsupported(
                    "YouTube Mixes (RD...) are dynamic and cannot be imported. Paste a regular public playlist."
                )
            }
            if (listId.equals("WL", ignoreCase = true) || listId.equals("LL", ignoreCase = true)) {
                return ParsedPlaylistUrl.Unsupported(
                    "Private Watch Later / Liked Videos playlists cannot be imported without login."
                )
            }
            if (!YOUTUBE_ID_PATTERN.matches(listId)) {
                return ParsedPlaylistUrl.Invalid("Invalid YouTube playlist ID.")
            }
            return ParsedPlaylistUrl.YouTube(
                listId = listId,
                canonicalUrl = "https://www.youtube.com/playlist?list=$listId"
            )
        }

        return ParsedPlaylistUrl.Invalid(
            "Unsupported link. Paste a public Spotify or YouTube / YouTube Music playlist URL."
        )
    }

    /**
     * Extracts a single YouTube videoId from a pasted manual-override link (watch?v=, youtu.be/, music.youtube.com).
     */
    fun extractYouTubeVideoId(rawInput: String): String? {
        val trimmed = rawInput.trim()
        if (trimmed.matches(Regex("""^[A-Za-z0-9_-]{11}$"""))) return trimmed
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val host = uri.host?.lowercase()?.removePrefix("www.")?.removePrefix("m.") ?: return null
        if (host == "youtu.be") {
            return uri.path.orEmpty().trim('/').substringBefore('/').takeIf { it.length == 11 }
        }
        if (host == "youtube.com" || host == "music.youtube.com") {
            val v = extractQueryParam(uri.rawQuery, "v")
            if (!v.isNullOrBlank() && v.length == 11) return v
            val path = uri.path.orEmpty()
            if (path.startsWith("/shorts/")) {
                return path.removePrefix("/shorts/").substringBefore('/').takeIf { it.length == 11 }
            }
        }
        return null
    }

    private fun extractQueryParam(rawQuery: String?, key: String): String? {
        if (rawQuery.isNullOrBlank()) return null
        return rawQuery.split('&')
            .mapNotNull { part ->
                val idx = part.indexOf('=')
                if (idx <= 0) null
                else part.substring(0, idx) to part.substring(idx + 1)
            }
            .firstOrNull { (k, _) -> k.equals(key, ignoreCase = true) }
            ?.second
            ?.takeIf { it.isNotBlank() }
    }
}
