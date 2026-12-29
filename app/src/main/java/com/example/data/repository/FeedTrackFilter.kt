package com.example.data.repository

import com.example.model.Track
import java.text.Normalizer
import java.util.Locale

/**
 * Single source of truth for filtering long songs (> 15:00), missing/zero/unreadable durations,
 * and Lo-Fi tracks out of the Home and Discover feeds (and Home/Discover autoplay queues).
 *
 * Does NOT apply to Search, Library, Liked Songs, or user playlists, and never deletes stored data.
 */
object FeedTrackFilter {
    /** Maximum allowed song duration in Home & Discover feeds: exactly 15 minutes (900,000 ms). */
    const val MAX_FEED_DURATION_MS: Long = 15L * 60L * 1000L

    /**
     * Matches "lofi" in any form (e.g. "Lofi Mix", "LO-FI Beats", "lo fi", "song_lofi", "lofibeats",
     * Unicode math/fancy fonts after NFKC normalization) without matching words like "Hello Fiona",
     * "Halo Fire", or "Solo Fight".
     */
    val LOFI_KEYWORD_REGEX: Regex = Regex(
        """(?<![a-z0-9])lo[\s\-_.–—]*fi(?:mix|beats?)?(?![a-z0-9])"""
    )

    fun normalizeText(raw: String): String {
        if (raw.isBlank()) return ""
        return Normalizer.normalize(raw, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
    }

    fun containsLofiKeyword(raw: String): Boolean {
        if (raw.isBlank()) return false
        val normalized = normalizeText(raw)
        if (LOFI_KEYWORD_REGEX.containsMatchIn(normalized)) return true
        // Also handle underscore-attached tokens like "song_lofi" where '_' is a word separator
        val spaced = normalized.replace('_', ' ')
        return LOFI_KEYWORD_REGEX.containsMatchIn(spaced)
    }

    fun isLofiTrack(track: Track): Boolean =
        containsLofiKeyword(track.title) ||
            containsLofiKeyword(track.artist) ||
            containsLofiKeyword(track.album)

    /**
     * Allows durations in [1 ms .. 15:00 (900,000 ms)] inclusive.
     * Rejects missing/zero/negative durations and anything strictly greater than 15:00.
     */
    fun isDurationAllowedInFeed(durationMs: Long): Boolean =
        durationMs in 1L..MAX_FEED_DURATION_MS

    /**
     * Single shared gate for Home and Discover feeds.
     */
    fun isAllowedInFeed(track: Track): Boolean =
        isDurationAllowedInFeed(track.durationMs) && !isLofiTrack(track)

    fun filterTracks(tracks: List<Track>): List<Track> = tracks.filter(::isAllowedInFeed)
}
