package com.example.data.remote

import com.example.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/**
 * Online catalog backed by YouTube Music InnerTube (with NewPipeExtractor search fallback).
 */
class MusicCatalogClient(
    private val innerTube: YouTubeInnerTubeClient = YouTubeInnerTubeClient(),
    private val newPipe: NewPipeStreamClient = NewPipeStreamClient()
) {
    suspend fun searchMusic(query: String, limit: Int = 25, country: String? = null): List<Track> =
        withContext(Dispatchers.IO) {
            val primary = runCatching { innerTube.searchSongs(query, limit, country) }.getOrDefault(emptyList())
            if (primary.isNotEmpty()) return@withContext primary
            runCatching { newPipe.searchSongs(query, limit) }.getOrDefault(emptyList())
        }

    suspend fun searchArtists(query: String, limit: Int = 8, country: String? = "IN"): List<Pair<String, String>> =
        withContext(Dispatchers.IO) {
            runCatching { innerTube.searchArtists(query, limit, country) }.getOrDefault(emptyList())
        }

    suspend fun resolveArtistAvatar(artistName: String, country: String? = "IN"): String =
        withContext(Dispatchers.IO) {
            runCatching { innerTube.resolveArtistAvatar(artistName, country) }.getOrDefault("")
        }

    /**
     * Runs several searches in parallel and round-robin interleaves their unique tracks so
     * each Home shelf and Daylist has artist variety.
     */
    suspend fun fetchInterleavedQueries(
        queries: List<Pair<String, String?>>,
        perQueryLimit: Int = 8,
        totalLimit: Int = 14
    ): List<Track> = withContext(Dispatchers.IO) {
        if (queries.isEmpty()) return@withContext emptyList()
        val buckets = coroutineScope {
            queries.map { (q, country) ->
                async { runCatching { searchMusic(q, perQueryLimit, country) }.getOrDefault(emptyList()) }
            }.map { it.await() }
        }

        val seenIds = mutableSetOf<String>()
        val seenTitles = mutableSetOf<String>()
        val out = mutableListOf<Track>()
        var round = 0
        var added = true
        while (out.size < totalLimit && added) {
            added = false
            for (bucket in buckets) {
                if (round < bucket.size) {
                    val candidate = bucket[round]
                    val titleKey = normalizeKey(candidate.title)
                    if (candidate.id !in seenIds && titleKey.isNotBlank() && titleKey !in seenTitles) {
                        seenIds.add(candidate.id)
                        seenTitles.add(titleKey)
                        out.add(candidate)
                        if (out.size >= totalLimit) break
                    }
                    added = true
                }
            }
            round++
        }
        out
    }

    /**
     * Fetches YouTube Music's native Song Radio (`RDAMVM<videoId>`) for [seedTrack] with one
     * automatic retry on failure/empty response. Never falls back to searching by the song title.
     */
    suspend fun fetchRadioRelatedWithRetry(seedTrack: Track, limit: Int = 35): List<Track> =
        withContext(Dispatchers.IO) {
            val seedVideoId = seedTrack.youtubeVideoId().ifBlank {
                runCatching { innerTube.findVideoIds(seedTrack).firstOrNull().orEmpty() }.getOrDefault("")
            }
            if (seedVideoId.isBlank()) return@withContext emptyList()

            repeat(2) {
                val related = runCatching { innerTube.fetchRelated(seedVideoId, limit) }.getOrDefault(emptyList())
                if (related.isNotEmpty()) return@withContext related
            }
            emptyList()
        }

    /**
     * Similar songs: YouTube Music radio for the seed video, topped up with artist searches.
     */
    suspend fun fetchSimilarTracks(seedTrack: Track, limit: Int = 20): List<Track> = withContext(Dispatchers.IO) {
        val primaryArtist = seedTrack.artist
            .split(Regex("""\s*(?:,|&|feat\.?|ft\.?|featuring|with)\s*""", RegexOption.IGNORE_CASE))
            .map { it.trim() }
            .firstOrNull { it.isNotBlank() }
            ?: seedTrack.artist.trim()

        val seedVideoId = seedTrack.youtubeVideoId().ifBlank {
            runCatching { innerTube.findVideoIds(seedTrack).firstOrNull().orEmpty() }.getOrDefault("")
        }
        val (radio, byArtist) = coroutineScope {
            val radioDeferred = async {
                if (seedVideoId.isBlank()) emptyList()
                else runCatching { innerTube.fetchRelated(seedVideoId, limit + 5) }.getOrDefault(emptyList())
            }
            val artistDeferred = async {
                if (primaryArtist.isBlank() || primaryArtist.equals("Unknown Artist", ignoreCase = true)) emptyList()
                else runCatching { searchMusic(primaryArtist, 12) }.getOrDefault(emptyList())
            }
            radioDeferred.await() to artistDeferred.await()
        }

        val seenIds = mutableSetOf(seedTrack.id)
        if (seedVideoId.isNotBlank()) seenIds.add("yt_$seedVideoId")
        val seenTitles = mutableSetOf(normalizeKey(seedTrack.title))
        fun accept(t: Track): Boolean {
            val key = normalizeKey(t.title)
            if (t.id in seenIds || key.isBlank() || key in seenTitles) return false
            seenIds.add(t.id)
            seenTitles.add(key)
            return true
        }

        val others = radio.filter(::accept)
        val sameArtist = byArtist.filter(::accept)
            .filter { it.artist.contains(primaryArtist, ignoreCase = true) }
            .take(4)

        val result = mutableListOf<Track>()
        var o = 0
        var s = 0
        while (result.size < limit && (o < others.size || s < sameArtist.size)) {
            repeat(2) { if (result.size < limit && o < others.size) result.add(others[o++]) }
            if (result.size < limit && s < sameArtist.size) result.add(sameArtist[s++])
        }
        result
    }

    private fun normalizeKey(raw: String): String = raw.lowercase()
        .replace(Regex("""\([^)]*\)|\[[^\]]*]"""), " ")
        .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()
}
