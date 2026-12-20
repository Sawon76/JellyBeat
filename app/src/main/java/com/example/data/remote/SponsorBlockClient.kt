package com.example.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

data class SkipSegment(
    val startMs: Long,
    val endMs: Long,
    val category: String
)

/**
 * Free, zero-API-key SponsorBlock client that fetches crowdsourced non-music, sponsor,
 * self-promotion, intro, and outro timestamps for YouTube-sourced tracks so JellyBeat
 * skips straight to the music automatically.
 */
class SponsorBlockClient(
    private val client: OkHttpClient = SharedHttpClient.probe
) {
    private data class CacheEntry(
        val segments: List<SkipSegment>,
        val fetchedAtMs: Long
    )

    private val cache = ConcurrentHashMap<String, CacheEntry>()

    suspend fun fetchSkipSegments(videoId: String): List<SkipSegment> = withContext(Dispatchers.IO) {
        val cleanId = videoId.trim()
        if (!VIDEO_ID_REGEX.matches(cleanId)) return@withContext emptyList()

        val now = System.currentTimeMillis()
        cache[cleanId]?.let { entry ->
            if (now - entry.fetchedAtMs < CACHE_TTL_MS) {
                return@withContext entry.segments
            }
        }

        val url = "$API_BASE?videoID=$cleanId&categories=$ENCODED_CATEGORIES"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "JellyBeat-Android/1.0")
            .header("Accept", "application/json")
            .build()

        val parsed = runCatching {
            client.newCall(req).execute().use { resp ->
                if (resp.code == 404) return@use emptyList()
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string() ?: return@use emptyList()
                parseSegmentsJson(body)
            }
        }.getOrNull()

        if (parsed != null) {
            cache[cleanId] = CacheEntry(parsed, now)
            return@withContext parsed
        }
        emptyList()
    }

    internal fun parseSegmentsJson(jsonText: String): List<SkipSegment> {
        val arr = runCatching { JSONArray(jsonText) }.getOrNull() ?: return emptyList()
        val out = mutableListOf<SkipSegment>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val seg = obj.optJSONArray("segment") ?: continue
            if (seg.length() < 2) continue
            val startMs = (seg.optDouble(0, -1.0) * 1000.0).toLong()
            val endMs = (seg.optDouble(1, -1.0) * 1000.0).toLong()
            if (startMs < 0L || endMs - startMs < MIN_SEGMENT_MS) continue
            val category = obj.optString("category", "sponsor")
            out.add(SkipSegment(startMs = startMs, endMs = endMs, category = category))
        }
        return out.sortedBy { it.startMs }
    }

    companion object {
        private const val API_BASE = "https://sponsor.ajay.app/api/skipSegments"
        private const val CACHE_TTL_MS = 60L * 60L * 1000L
        private const val MIN_SEGMENT_MS = 1_500L
        private val VIDEO_ID_REGEX = Regex("""^[A-Za-z0-9_-]{11}$""")
        private val ENCODED_CATEGORIES: String = URLEncoder.encode(
            """["music_offtopic","sponsor","selfpromo","interaction","intro","outro"]""",
            "UTF-8"
        )
    }
}
