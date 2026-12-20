package com.example.security

import java.net.URI

/**
 * Centralized defensive input validation & sanitization utilities.
 */
object InputSanitizer {

    private val CONTROL_CHARS_REGEX = Regex("""[\p{Cc}\p{Cf}&&[^\t\n]]""")
    private val YOUTUBE_VIDEO_ID_REGEX = Regex("""^[A-Za-z0-9_-]{11}$""")

    /**
     * Strips control/invisible formatting characters, collapses excess whitespace,
     * and enforces a hard [maxLength] cap so untrusted metadata or user input cannot
     * break layouts or bloat local storage.
     */
    fun sanitizeText(raw: String?, maxLength: Int, fallback: String = ""): String {
        if (raw.isNullOrBlank()) return fallback
        val cleaned = raw
            .replace(CONTROL_CHARS_REGEX, "")
            .replace('\n', ' ')
            .replace('\r', ' ')
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(maxLength.coerceAtLeast(1))
        return cleaned.ifBlank { fallback }
    }

    /**
     * Strips control/invisible characters and newlines while preserving spaces so live
     * text-field typing (e.g. search bar) never strips trailing or internal spaces.
     */
    fun sanitizeEditableText(raw: String?, maxLength: Int): String {
        if (raw.isNullOrEmpty()) return ""
        return raw
            .replace(CONTROL_CHARS_REGEX, "")
            .replace('\n', ' ')
            .replace('\r', ' ')
            .take(maxLength.coerceAtLeast(1))
    }

    /**
     * Validates a strict 11-character YouTube video ID (prevents CLI flag/argument injection
     * such as IDs beginning with `-` or containing URL metacharacters).
     */
    fun isValidYouTubeVideoId(videoId: String?): Boolean {
        if (videoId.isNullOrBlank()) return false
        return YOUTUBE_VIDEO_ID_REGEX.matches(videoId.trim())
    }

    /**
     * Validates that [url] is a well-formed `https://` URL, optionally restricting the host
     * to [allowedHosts] (exact match or subdomain match).
     */
    fun isSafeHttpsUrl(url: String?, allowedHosts: Set<String>? = null): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        val host = uri.host?.lowercase()?.trim().orEmpty()
        if (host.isBlank()) return false
        if (allowedHosts == null) return true
        return allowedHosts.any { allowed ->
            val clean = allowed.lowercase()
            host == clean || host.endsWith(".$clean")
        }
    }
}
