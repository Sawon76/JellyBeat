package com.example.importer

import com.example.data.remote.NewPipeStreamClient
import com.example.data.remote.YouTubeInnerTubeClient
import com.example.model.Track
import com.example.model.TrackSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * Matches Spotify playlist tracks to playable YouTube Music tracks using JellyBeat's existing
 * [YouTubeInnerTubeClient] (Songs filter) and [NewPipeStreamClient] fallback.
 *
 * Implements the 3-pass strategy:
 * 1. Normalized query `"<artist> <title>"` (stripping feat./brackets/edit suffixes for the query).
 * 2. Weighted candidate scoring (title Levenshtein + token overlap, artist overlap, +/- 5 s duration,
 *    Topic/Songs boost, and penalties for live/cover/karaoke/remix/slowed/sped up/8d/nightcore/instrumental).
 * 3. Relaxed retry query if best score < [MATCH_THRESHOLD] (0.70).
 */
class SpotifyToYouTubeMatcher(
    private val innerTubeClient: YouTubeInnerTubeClient = YouTubeInnerTubeClient(),
    private val newPipeClient: NewPipeStreamClient = NewPipeStreamClient()
) {

    data class BatchMatchOutcome(
        val items: List<ImportedTrackItem>,
        val networkInterrupted: Boolean
    )

    suspend fun matchAll(
        sourceTracks: List<SourcePlaylistTrack>,
        onProgress: (completed: Int, total: Int, currentTitle: String, matchedSoFar: Int) -> Unit
    ): BatchMatchOutcome = withContext(Dispatchers.IO) {
        val total = sourceTracks.size
        val semaphore = Semaphore(MAX_CONCURRENCY)
        val completed = AtomicInteger(0)
        val matchedCount = AtomicInteger(0)
        val networkFailed = AtomicBoolean(false)
        // Per-playlist cache only (never persisted globally)
        val playlistCache = ConcurrentHashMap<String, ImportedTrackItem>()

        val results = coroutineScope {
            sourceTracks.mapIndexed { idx, src ->
                async {
                    ensureActive()
                    if (networkFailed.get()) {
                        return@async ImportedTrackItem(
                            source = src,
                            matchedTrack = null,
                            matchScore = 0.0,
                            status = TrackMatchStatus.NOT_MATCHED
                        )
                    }

                    val cacheKey = "${src.sourceId}|${normalizeForQuery(src.title)}|${normalizeForQuery(src.artist)}"
                    val item = playlistCache[cacheKey] ?: semaphore.withPermit {
                        ensureActive()
                        if (networkFailed.get()) {
                            return@withPermit ImportedTrackItem(src, null, 0.0, TrackMatchStatus.NOT_MATCHED)
                        }
                        if (idx > 0) {
                            delay(Random.nextLong(MIN_JITTER_MS, MAX_JITTER_MS))
                        }
                        try {
                            matchSingleTrack(src).also { playlistCache[cacheKey] = it }
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: IOException) {
                            networkFailed.set(true)
                            ImportedTrackItem(src, null, 0.0, TrackMatchStatus.NOT_MATCHED)
                        } catch (_: Exception) {
                            ImportedTrackItem(src, null, 0.0, TrackMatchStatus.NOT_MATCHED)
                        }
                    }

                    if (item.status == TrackMatchStatus.MATCHED || item.status == TrackMatchStatus.LOW_CONFIDENCE) {
                        matchedCount.incrementAndGet()
                    }
                    val done = completed.incrementAndGet()
                    onProgress(done, total, src.title, matchedCount.get())
                    item
                }
            }.awaitAll()
        }

        BatchMatchOutcome(items = results, networkInterrupted = networkFailed.get())
    }

    /**
     * Runs the 3-pass match for a single Spotify track (also reused by "Search again" in the UI).
     */
    suspend fun matchSingleTrack(src: SourcePlaylistTrack): ImportedTrackItem {
        val cleanTitle = normalizeForQuery(src.title)
        val primaryArtist = extractPrimaryArtist(src.artist)
        val cleanArtist = normalizeForQuery(primaryArtist)

        // Pass 1: "<artist> <title>" via YouTube Music Songs filter
        val primaryQuery = listOf(cleanArtist, cleanTitle).filter { it.isNotBlank() }.joinToString(" ")
        val pass1Candidates = searchWithBackoff(primaryQuery)
        var best = pickBestCandidate(src, pass1Candidates)

        // Pass 3: Relaxed query if best score is below MATCH_THRESHOLD (0.70)
        if (best == null || best.second < MATCH_THRESHOLD) {
            val relaxedQuery = if (cleanTitle.isNotBlank()) {
                val firstWordArtist = cleanArtist.substringBefore(' ').trim()
                if (firstWordArtist.length >= 3) "$cleanTitle $firstWordArtist" else cleanTitle
            } else {
                src.title
            }
            if (!relaxedQuery.equals(primaryQuery, ignoreCase = true)) {
                delay(Random.nextLong(100L, 220L))
                val pass2Candidates = searchWithBackoff(relaxedQuery)
                val secondBest = pickBestCandidate(src, pass2Candidates)
                if (secondBest != null && (best == null || secondBest.second > best.second)) {
                    best = secondBest
                }
            }
        }

        if (best == null || best.second < LOW_CONFIDENCE_THRESHOLD) {
            return ImportedTrackItem(
                source = src,
                matchedTrack = null,
                matchScore = best?.second ?: 0.0,
                status = TrackMatchStatus.NOT_MATCHED
            )
        }

        val (ytTrack, score) = best
        // Keep the matched YouTube videoId + playback fields, enrich cover/album from Spotify when helpful
        val enrichedTrack = ytTrack.copy(
            album = ytTrack.album.ifBlank { src.album },
            artworkUrl = ytTrack.artworkUrl.ifBlank { src.coverUrl },
            durationMs = ytTrack.durationMs.takeIf { it > 0L } ?: src.durationMs,
            source = TrackSource.MUSIC_CATALOG
        )
        val status = if (score >= MATCH_THRESHOLD) {
            TrackMatchStatus.MATCHED
        } else {
            TrackMatchStatus.LOW_CONFIDENCE
        }
        return ImportedTrackItem(
            source = src,
            matchedTrack = enrichedTrack,
            matchScore = score,
            status = status
        )
    }

    private suspend fun searchWithBackoff(query: String): List<Track> {
        if (query.isBlank()) return emptyList()
        var lastError: Exception? = null
        for (attempt in 0 until 3) {
            try {
                val ytMusic = innerTubeClient.searchSongs(query, limit = 8)
                if (ytMusic.isNotEmpty()) return ytMusic
                val fallback = newPipeClient.searchSongs(query, limit = 6)
                if (fallback.isNotEmpty()) return fallback
                return emptyList()
            } catch (ce: CancellationException) {
                throw ce
            } catch (io: IOException) {
                lastError = io
                if (attempt == 2) throw io
                delay(350L * (1 shl attempt))
            } catch (e: Exception) {
                lastError = e
                val msg = e.message.orEmpty()
                if (msg.contains("429") || msg.contains("rate", ignoreCase = true)) {
                    delay(800L * (1 shl attempt))
                } else {
                    delay(250L * (attempt + 1))
                }
            }
        }
        if (lastError is IOException) throw lastError
        return emptyList()
    }

    private fun pickBestCandidate(
        src: SourcePlaylistTrack,
        candidates: List<Track>
    ): Pair<Track, Double>? {
        var bestTrack: Track? = null
        var bestScore = -1.0
        for (cand in candidates) {
            val s = scoreCandidate(src, cand)
            if (s > bestScore) {
                bestScore = s
                bestTrack = cand
            }
        }
        return bestTrack?.let { it to bestScore }
    }

    companion object {
        const val MATCH_THRESHOLD = 0.70
        const val LOW_CONFIDENCE_THRESHOLD = 0.50
        private const val MAX_CONCURRENCY = 3
        private const val MIN_JITTER_MS = 120L
        private const val MAX_JITTER_MS = 300L

        private val BRACKETED_REMARKS = Regex("""[\(\[\{].*?[\)\]\}]""")
        private val DASH_REMARKS = Regex(
            """\s*-\s*(remaster(ed)?(\s+\d{4})?|radio edit|single version|album version|explicit|clean|bonus track|deluxe|mono|stereo).*$""",
            RegexOption.IGNORE_CASE
        )
        private val FEAT_CLAUSE = Regex("""\b(feat\.?|ft\.?|featuring)\b.*$""", RegexOption.IGNORE_CASE)
        private val NON_ALNUM = Regex("""[^a-z0-9\s]""")
        private val MULTI_SPACE = Regex("""\s+""")

        private val VERSION_PENALTY_TERMS = listOf(
            "live", "cover", "karaoke", "remix", "slowed", "sped up", "8d", "nightcore", "instrumental"
        )

        /**
         * Normalizes a title or artist string for search & fuzzy scoring:
         * strips feat./ft., bracketed remarks like `(Remastered)`, `- Radio Edit`, punctuation, and lowercases.
         */
        fun normalizeForQuery(raw: String): String {
            var s = raw.lowercase(Locale.ROOT)
            s = BRACKETED_REMARKS.replace(s, " ")
            s = DASH_REMARKS.replace(s, " ")
            s = FEAT_CLAUSE.replace(s, " ")
            s = NON_ALNUM.replace(s, " ")
            return MULTI_SPACE.replace(s, " ").trim()
        }

        fun extractPrimaryArtist(artist: String): String {
            return artist.split(",", "&", ";", " x ", " X ")
                .firstOrNull { it.isNotBlank() }
                ?.trim()
                ?: artist.trim()
        }

        /**
         * Pure scoring function (`0.0..1.0`) combining title similarity, artist overlap,
         * duration tolerance (`+/- 5 s`), official Topic/Songs boost, and version-mismatch penalties.
         */
        fun scoreCandidate(source: SourcePlaylistTrack, candidate: Track): Double {
            val srcTitle = normalizeForQuery(source.title)
            val candTitle = normalizeForQuery(candidate.title)
            if (srcTitle.isBlank() || candTitle.isBlank()) return 0.0

            val titleLev = normalizedLevenshtein(srcTitle, candTitle)
            val titleJaccard = tokenJaccard(srcTitle, candTitle)
            val titleScore = (titleLev * 0.55) + (titleJaccard * 0.45)

            val srcArtistNorm = normalizeForQuery(source.artist)
            val candArtistClean = candidate.artist.removeSuffix(" - Topic").trim()
            val candArtistNorm = normalizeForQuery(candArtistClean)
            val artistScore = computeArtistSimilarity(srcArtistNorm, candArtistNorm, candTitle)

            // Duration tolerance: strong signal within +/- 5 seconds
            val durationScore = if (source.durationMs > 0L && candidate.durationMs > 0L) {
                val diffSec = abs(source.durationMs - candidate.durationMs) / 1000.0
                when {
                    diffSec <= 5.0 -> 1.0
                    diffSec <= 10.0 -> 0.70
                    diffSec <= 20.0 -> 0.35
                    diffSec <= 35.0 -> 0.10
                    else -> -0.35
                }
            } else {
                0.55 // neutral when one side lacks duration metadata
            }

            var score = (titleScore * 0.44) + (artistScore * 0.28) + (durationScore * 0.24)

            // Prefer official Topic / YouTube Music Songs results
            if (candidate.artist.endsWith(" - Topic", ignoreCase = true) ||
                candidate.artworkUrl.contains("lh3.googleusercontent.com", ignoreCase = true)
            ) {
                score += 0.06
            }

            // Penalize live / cover / karaoke / remix / slowed / sped up / 8d / nightcore / instrumental
            // unless the original Spotify title contains that same word
            val srcRawLower = source.title.lowercase(Locale.ROOT)
            val candRawLower = candidate.title.lowercase(Locale.ROOT)
            for (term in VERSION_PENALTY_TERMS) {
                val pattern = Regex("""\b${Regex.escape(term)}\b""")
                if (pattern.containsMatchIn(candRawLower) && !pattern.containsMatchIn(srcRawLower)) {
                    score -= 0.30
                }
            }

            return score.coerceIn(0.0, 1.0)
        }

        private fun computeArtistSimilarity(
            srcArtistNorm: String,
            candArtistNorm: String,
            candTitleNorm: String
        ): Double {
            if (srcArtistNorm.isBlank()) return 0.5
            if (candArtistNorm == srcArtistNorm) return 1.0
            if (candArtistNorm.contains(srcArtistNorm) || srcArtistNorm.contains(candArtistNorm)) return 0.92
            val overlap = tokenJaccard(srcArtistNorm, candArtistNorm)
            if (overlap > 0.0) return max(overlap, 0.55 * overlap + 0.35)
            // Sometimes YouTube puts the artist in the video title ("Artist - Song")
            if (candTitleNorm.contains(srcArtistNorm.substringBefore(' ')) &&
                srcArtistNorm.substringBefore(' ').length >= 3
            ) {
                return 0.65
            }
            return 0.0
        }

        fun tokenJaccard(a: String, b: String): Double {
            val ta = a.split(' ').filter { it.isNotBlank() }.toSet()
            val tb = b.split(' ').filter { it.isNotBlank() }.toSet()
            if (ta.isEmpty() || tb.isEmpty()) return 0.0
            val inter = ta.intersect(tb).size
            val union = ta.union(tb).size
            return if (union == 0) 0.0 else inter.toDouble() / union.toDouble()
        }

        fun normalizedLevenshtein(a: String, b: String): Double {
            if (a == b) return 1.0
            val maxLen = max(a.length, b.length)
            if (maxLen == 0) return 1.0
            var prev = IntArray(b.length + 1) { it }
            var curr = IntArray(b.length + 1)
            for (i in 1..a.length) {
                curr[0] = i
                for (j in 1..b.length) {
                    val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                    curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
                }
                val tmp = prev; prev = curr; curr = tmp
            }
            return (1.0 - (prev[b.length].toDouble() / maxLen.toDouble())).coerceIn(0.0, 1.0)
        }
    }
}
