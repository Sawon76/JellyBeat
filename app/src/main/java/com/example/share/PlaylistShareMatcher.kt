package com.example.share

import com.example.audio.ShortSongFilter
import com.example.lyrics.LyricsRomanizer
import com.example.model.Track
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Fast, indexed matcher for importing shared JellyBeat playlists against the user's local library.
 *
 * Match order:
 *  1. Exact `sourceId` (e.g. YouTube videoId)
 *  2. Exact normalized `title + artist` (NFKC, case-fold, strip junk brackets & `feat./ft.`)
 *  3. Fuzzy Jaro-Winkler similarity >= [FUZZY_THRESHOLD] AND duration within ±[DURATION_TOLERANCE_MS]
 *     (also compares romanized forms via [LyricsRomanizer] for Bangla/Hindi/non-Latin scripts).
 */
object PlaylistShareMatcher {

    const val FUZZY_THRESHOLD = 0.86
    const val DURATION_TOLERANCE_MS = 3_000L

    enum class MatchKind {
        FOUND,
        POSSIBLE_MATCH,
        NOT_FOUND
    }

    data class TrackMatchResult(
        val sharedTrack: JellyBeatPlaylistShare.SharedTrack,
        val kind: MatchKind,
        val matchedTrack: Track? = null,
        val score: Double = 0.0
    )

    data class ImportMatchSummary(
        val results: List<TrackMatchResult>,
        val skippedShortCount: Int
    ) {
        val foundCount: Int get() = results.count { it.kind == MatchKind.FOUND }
        val possibleCount: Int get() = results.count { it.kind == MatchKind.POSSIBLE_MATCH }
        val missingCount: Int get() = results.count { it.kind == MatchKind.NOT_FOUND }
    }

    private data class IndexedTrack(
        val track: Track,
        val normTitle: String,
        val normArtist: String,
        val romTitle: String,
        val romArtist: String,
        val sourceId: String
    )

    fun matchPlaylist(
        payload: JellyBeatPlaylistShare.SharedPlaylistPayload,
        libraryTracks: List<Track>,
        hideShortSongsEnabled: Boolean = true,
        minSongDurationMs: Long = ShortSongFilter.MIN_SONG_DURATION_MS
    ): ImportMatchSummary {
        // Index local library once so 5,000+ tracks match quickly
        val indexed = libraryTracks.map { t ->
            val nt = normalizeTitle(t.title)
            val na = normalizeArtist(t.artist)
            IndexedTrack(
                track = t,
                normTitle = nt,
                normArtist = na,
                romTitle = romanizeKey(nt),
                romArtist = romanizeKey(na),
                sourceId = t.youtubeVideoId().trim()
            )
        }

        val bySourceId = HashMap<String, Track>(indexed.size)
        val byNormKey = HashMap<String, Track>(indexed.size)
        val byRomKey = HashMap<String, Track>(indexed.size)

        for (it in indexed) {
            if (it.sourceId.isNotBlank() && !bySourceId.containsKey(it.sourceId)) {
                bySourceId[it.sourceId] = it.track
            }
            val nk = "${it.normTitle}|${it.normArtist}"
            if (it.normTitle.isNotBlank() && !byNormKey.containsKey(nk)) {
                byNormKey[nk] = it.track
            }
            val rk = "${it.romTitle}|${it.romArtist}"
            if (it.romTitle.isNotBlank() && !byRomKey.containsKey(rk)) {
                byRomKey[rk] = it.track
            }
        }

        var skippedShort = 0
        val results = ArrayList<TrackMatchResult>(payload.tracks.size)

        for (st in payload.tracks) {
            if (!ShortSongFilter.isDurationAllowed(st.durationMs, hideShortSongsEnabled, minSongDurationMs)) {
                skippedShort++
                continue
            }

            // 1. Exact sourceId
            val sId = st.sourceId?.trim().orEmpty()
            if (sId.isNotBlank()) {
                bySourceId[sId]?.let { matched ->
                    results.add(TrackMatchResult(st, MatchKind.FOUND, matched, 1.0))
                    continue
                }
            }

            val stTitle = normalizeTitle(st.title)
            val stArtist = normalizeArtist(st.artist)
            val stRomTitle = romanizeKey(stTitle)
            val stRomArtist = romanizeKey(stArtist)

            // 2. Exact normalized title + artist
            val normKey = "$stTitle|$stArtist"
            byNormKey[normKey]?.let { matched ->
                results.add(TrackMatchResult(st, MatchKind.FOUND, matched, 1.0))
                continue
            }

            // 2b. Exact romanized title + artist (Bangla/Hindi/etc. spelled in Latin vs native script)
            if (stRomTitle.isNotBlank()) {
                val romKey = "$stRomTitle|$stRomArtist"
                byRomKey[romKey]?.let { matched ->
                    results.add(TrackMatchResult(st, MatchKind.POSSIBLE_MATCH, matched, 0.96))
                    continue
                }
            }

            // 3. Fuzzy Jaro-Winkler + duration tolerance (±3s)
            var bestMatch: Track? = null
            var bestScore = 0.0

            for (cand in indexed) {
                val durOk = st.durationMs <= 0L || cand.track.durationMs <= 0L ||
                    abs(st.durationMs - cand.track.durationMs) <= DURATION_TOLERANCE_MS
                if (!durOk) continue

                val directTitleSim = jaroWinkler(stTitle, cand.normTitle)
                val romTitleSim = if (stRomTitle.isNotBlank() && cand.romTitle.isNotBlank()) {
                    jaroWinkler(stRomTitle, cand.romTitle)
                } else {
                    0.0
                }
                val titleSim = max(directTitleSim, romTitleSim)
                if (titleSim < FUZZY_THRESHOLD - 0.06) continue

                val directArtistSim = if (stArtist.isBlank() || cand.normArtist.isBlank()) {
                    0.9
                } else {
                    jaroWinkler(stArtist, cand.normArtist)
                }
                val romArtistSim = if (stRomArtist.isNotBlank() && cand.romArtist.isNotBlank()) {
                    jaroWinkler(stRomArtist, cand.romArtist)
                } else {
                    0.0
                }
                val artistSim = max(directArtistSim, romArtistSim)
                val combined = titleSim * 0.72 + artistSim * 0.28

                if (combined >= FUZZY_THRESHOLD && combined > bestScore) {
                    bestScore = combined
                    bestMatch = cand.track
                }
            }

            if (bestMatch != null) {
                results.add(TrackMatchResult(st, MatchKind.POSSIBLE_MATCH, bestMatch, bestScore))
            } else {
                results.add(TrackMatchResult(st, MatchKind.NOT_FOUND, null, 0.0))
            }
        }

        return ImportMatchSummary(results = results, skippedShortCount = skippedShort)
    }

    fun normalizeTitle(raw: String): String {
        val nfkc = Normalizer.normalize(raw, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
        return nfkc
            .replace(
                Regex("""\s*[(\[](?:feat\.?|ft\.?|official|music\s+video|lyric\s*video|lyrics?|audio|full\s+(?:song|video|audio)|hd|4k|hq|mv|remaster(?:ed)?)[^)\]]*[)\]]"""),
                " "
            )
            .replace(Regex("""\s+(?:feat\.?|ft\.?)\s+.*$"""), " ")
            .replace(Regex("""[^\p{L}\p{M}\p{N}\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    fun normalizeArtist(raw: String): String {
        val nfkc = Normalizer.normalize(raw, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
        return nfkc
            .removeSuffix(" - topic")
            .split(Regex("""\s*(?:,|&|feat\.?|ft\.?|featuring|with)\s*"""))
            .firstOrNull()
            .orEmpty()
            .replace(Regex("""[^\p{L}\p{M}\p{N}\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun romanizeKey(normalized: String): String {
        if (normalized.isBlank()) return ""
        if (!LyricsRomanizer.hasNonLatinScript(normalized)) return normalized
        return LyricsRomanizer.romanizeLine(normalized)
            .joinToString(" ") { it.romanized ?: it.text }
            .lowercase(Locale.ROOT)
            .replace(Regex("""[^\p{L}\p{M}\p{N}\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    /** Standard Jaro-Winkler string similarity in `[0.0, 1.0]`. */
    internal fun jaroWinkler(s1: String, s2: String): Double {
        if (s1 == s2) return 1.0
        if (s1.isEmpty() || s2.isEmpty()) return 0.0

        val matchDist = (max(s1.length, s2.length) / 2 - 1).coerceAtLeast(0)
        val s1Matches = BooleanArray(s1.length)
        val s2Matches = BooleanArray(s2.length)

        var matches = 0
        for (i in s1.indices) {
            val start = max(0, i - matchDist)
            val end = min(i + matchDist + 1, s2.length)
            for (j in start until end) {
                if (s2Matches[j] || s1[i] != s2[j]) continue
                s1Matches[i] = true
                s2Matches[j] = true
                matches++
                break
            }
        }
        if (matches == 0) return 0.0

        var transpositions = 0
        var k = 0
        for (i in s1.indices) {
            if (!s1Matches[i]) continue
            while (!s2Matches[k]) k++
            if (s1[i] != s2[k]) transpositions++
            k++
        }

        val m = matches.toDouble()
        val jaro = (m / s1.length + m / s2.length + (m - transpositions / 2.0) / m) / 3.0

        var prefix = 0
        for (i in 0 until min(4, min(s1.length, s2.length))) {
            if (s1[i] == s2[i]) prefix++ else break
        }
        return jaro + prefix * 0.1 * (1.0 - jaro)
    }
}
