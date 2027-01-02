package com.example.data.remote

import com.example.model.LyricLine
import com.example.model.SyncedLyrics
import com.example.model.Track
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.Collections
import java.util.LinkedHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

/**
 * Multi-provider synchronized (`.lrc` / TTML) and plain lyrics client.
 *
 * Aggregates 5 free, keyless lyrics providers with strict duration-aware matching so songs
 * get accurate, in-sync timestamps:
 *  - **Phase 1 (parallel):**
 *    1. SimpMusic Lyrics API (`api-lyrics.simpmusic.org`) — indexed directly by YouTube `videoId`
 *    2. LRCLIB (`lrclib.net`) — exact + duration-ranked `.lrc` search
 *    3. BetterLyrics (`lyrics-api.boidu.dev`) — Apple Music TTML / structured line-synced lyrics
 *  - **Phase 2 (parallel fallback if Phase 1 has no synced match):**
 *    4. KuGou Music (`lyrics.kugou.com`) — millisecond duration-matched Base64 `.lrc`
 *    5. NetEase Cloud Music (`music.163.com`) — duration-matched `.lrc`
 */
class LrcLibClient(
    private val client: OkHttpClient = SharedHttpClient.fast
) {
    private val userAgent = "JellyBeat v5.0 (https://github.com/jellybeat)"

    // Lightweight in-memory LRU cache (~80 tracks) for instant 0ms replay & next-track prefetch hits
    private val lyricsCache: MutableMap<String, SyncedLyrics> = Collections.synchronizedMap(
        object : LinkedHashMap<String, SyncedLyrics>(MAX_CACHE_ENTRIES + 1, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SyncedLyrics>?): Boolean {
                return size > MAX_CACHE_ENTRIES
            }
        }
    )

    private data class ProviderCandidate(
        val lyrics: SyncedLyrics,
        val durationDeltaSec: Long? = null,
        val videoIdMatched: Boolean = false
    )

    private fun cacheKey(track: Track, cleanTitle: String, cleanArtist: String): String {
        val vid = track.youtubeVideoId().trim()
        return if (vid.isNotBlank()) "vid:$vid" else "meta:${normalize(cleanTitle)}|${normalize(cleanArtist)}"
    }

    fun getCachedLyrics(track: Track): SyncedLyrics? {
        val cleanTitle = cleanTrackTitle(track.title)
        if (cleanTitle.isBlank()) return null
        val key = cacheKey(track, cleanTitle, cleanArtistName(track.artist))
        return lyricsCache[key]
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun getString(url: String, extraHeaders: Map<String, String> = emptyMap()): String? {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Lrclib-Client", userAgent)
            .header("Accept", "application/json, text/plain, */*")
        extraHeaders.forEach { (k, v) -> builder.header(k, v) }
        return runCatching {
            client.newCall(builder.build()).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        }.getOrNull()
    }

    suspend fun fetchLyrics(track: Track): SyncedLyrics? = withContext(Dispatchers.IO) {
        val cleanTitle = cleanTrackTitle(track.title)
        if (cleanTitle.isBlank()) return@withContext null

        val cleanArtist = cleanArtistName(track.artist)
        val key = cacheKey(track, cleanTitle, cleanArtist)
        lyricsCache[key]?.let { return@withContext it }

        val cleanAlbum = track.album.trim().takeUnless {
            it.isBlank() || it.equals("Device Storage", ignoreCase = true) || it.equals("Unknown Album", ignoreCase = true)
        }.orEmpty()
        val durationSec = (track.durationMs / 1000L).takeIf { it in 1L..3600L }
        val durationMs = track.durationMs.takeIf { it in 1_000L..3_600_000L }
        val videoId = track.youtubeVideoId().trim()

        // ---- Phase 1: First-good-match race across SimpMusic, LRCLIB, and BetterLyrics ----
        val phase1All = CopyOnWriteArrayList<ProviderCandidate>()
        val phase1FastWinner: SyncedLyrics? = coroutineScope {
            val fastWinner = CompletableDeferred<ProviderCandidate?>()
            val remaining = AtomicInteger(3)

            val simpDeferred = async {
                withTimeoutOrNull(PHASE1_TIMEOUT_MS) {
                    fetchFromSimpMusic(videoId, cleanTitle, cleanArtist, durationSec)
                }?.also { cand ->
                    phase1All.add(cand)
                    if (cand.lyrics.synced && cand.lyrics.lines.size >= 3 &&
                        (cand.videoIdMatched || cand.durationDeltaSec == null || cand.durationDeltaSec <= 5L)
                    ) {
                        fastWinner.complete(cand)
                    }
                }
            }
            val lrclibDeferred = async {
                withTimeoutOrNull(PHASE1_TIMEOUT_MS) {
                    fetchFromLrcLib(cleanTitle, cleanArtist, cleanAlbum, durationSec)
                }?.also { cand ->
                    phase1All.add(cand)
                    if (cand.lyrics.synced && cand.lyrics.lines.size >= 3 &&
                        (cand.durationDeltaSec == null || cand.durationDeltaSec <= 5L)
                    ) {
                        fastWinner.complete(cand)
                    }
                }
            }
            val betterDeferred = async {
                withTimeoutOrNull(PHASE1_TIMEOUT_MS) {
                    fetchFromBetterLyrics(cleanTitle, cleanArtist, durationSec)
                }?.also { cand ->
                    phase1All.add(cand)
                    if (cand.lyrics.synced && cand.lyrics.lines.size >= 3 &&
                        (cand.durationDeltaSec == null || cand.durationDeltaSec <= 5L)
                    ) {
                        fastWinner.complete(cand)
                    }
                }
            }

            val jobs = listOf(simpDeferred, lrclibDeferred, betterDeferred)
            jobs.forEach { d ->
                launch {
                    runCatching { d.await() }
                    if (remaining.decrementAndGet() == 0) fastWinner.complete(null)
                }
            }

            val first = fastWinner.await()
            if (first != null) {
                // If SimpMusic is still finishing a videoId lookup, allow a tiny 280ms grace window for exact sync
                val best = if (!first.videoIdMatched && videoId.isNotBlank() && !simpDeferred.isCompleted) {
                    val simp = withTimeoutOrNull(SIMPMUSIC_GRACE_MS) { simpDeferred.await() }
                    if (simp != null && simp.videoIdMatched && simp.lyrics.synced && simp.lyrics.lines.size >= 3) {
                        simp.lyrics
                    } else {
                        first.lyrics
                    }
                } else {
                    first.lyrics
                }
                jobs.forEach { it.cancel() }
                best
            } else {
                pickBestSyncedCandidate(phase1All)
            }
        }

        if (phase1FastWinner != null) {
            lyricsCache[key] = phase1FastWinner
            return@withContext phase1FastWinner
        }

        // ---- Phase 2: First-synced-winner race across KuGou + NetEase ----
        val phase2All = CopyOnWriteArrayList<ProviderCandidate>()
        val phase2FastWinner: SyncedLyrics? = coroutineScope {
            val fastWinner = CompletableDeferred<ProviderCandidate?>()
            val remaining = AtomicInteger(2)

            val kugouDeferred = async {
                withTimeoutOrNull(PHASE2_TIMEOUT_MS) {
                    fetchFromKuGou(cleanTitle, cleanArtist, durationMs)
                }?.also { cand ->
                    phase2All.add(cand)
                    if (cand.lyrics.synced && cand.lyrics.lines.size >= 3) {
                        fastWinner.complete(cand)
                    }
                }
            }
            val neteaseDeferred = async {
                withTimeoutOrNull(PHASE2_TIMEOUT_MS) {
                    fetchFromNetEase(cleanTitle, cleanArtist, durationMs)
                }?.also { cand ->
                    phase2All.add(cand)
                    if (cand.lyrics.synced && cand.lyrics.lines.size >= 3) {
                        fastWinner.complete(cand)
                    }
                }
            }

            val jobs = listOf(kugouDeferred, neteaseDeferred)
            jobs.forEach { d ->
                launch {
                    runCatching { d.await() }
                    if (remaining.decrementAndGet() == 0) fastWinner.complete(null)
                }
            }

            val first = fastWinner.await()
            if (first != null) {
                jobs.forEach { it.cancel() }
                first.lyrics
            } else {
                pickBestSyncedCandidate(phase2All)
            }
        }

        if (phase2FastWinner != null) {
            lyricsCache[key] = phase2FastWinner
            return@withContext phase2FastWinner
        }

        // ---- Phase 3: Best plain-text or instrumental fallback across all providers ----
        val all = phase1All + phase2All
        val fallback = all.firstOrNull { it.lyrics.lines.isNotEmpty() }?.lyrics
            ?: all.firstOrNull { it.lyrics.instrumental }?.lyrics
        if (fallback != null) {
            lyricsCache[key] = fallback
        }
        fallback
    }

    private fun pickBestSyncedCandidate(candidates: List<ProviderCandidate>): SyncedLyrics? {
        val synced = candidates.filter { it.lyrics.synced && it.lyrics.lines.size >= 3 }
        if (synced.isEmpty()) return null
        return synced.maxByOrNull { cand ->
            var score = 0
            // Exact YouTube videoId match has the highest timing accuracy for YouTube audio
            if (cand.videoIdMatched) score += 120
            val delta = cand.durationDeltaSec
            if (delta != null) {
                score += when {
                    delta <= 2L -> 80
                    delta <= 5L -> 55
                    delta <= 10L -> 25
                    delta <= 16L -> 5
                    else -> -40
                }
            } else {
                score += 20
            }
            when (cand.lyrics.source) {
                "SimpMusic" -> score += 20
                "BetterLyrics" -> score += 18
                "LRCLIB" -> score += 15
                "KuGou" -> score += 10
                "NetEase" -> score += 8
            }
            score
        }?.lyrics
    }

    // ------------------------------------------------------------------ Provider 1: SimpMusic

    private fun fetchFromSimpMusic(
        videoId: String,
        cleanTitle: String,
        cleanArtist: String,
        durationSec: Long?
    ): ProviderCandidate? {
        if (videoId.isNotBlank()) {
            val raw = getString("https://api-lyrics.simpmusic.org/v1/$videoId")
            parseSimpMusicResponse(raw, videoIdMatched = true, expectedDurationSec = durationSec)?.let {
                if (it.lyrics.synced) return it
            }
        }
        val query = listOf(cleanTitle, cleanArtist).filter { it.isNotBlank() }.joinToString(" ")
        if (query.isBlank()) return null
        val searchRaw = getString("https://api-lyrics.simpmusic.org/v1/search?q=${encode(query)}")
        return parseSimpMusicResponse(searchRaw, videoIdMatched = false, expectedDurationSec = durationSec)
    }

    private fun parseSimpMusicResponse(
        raw: String?,
        videoIdMatched: Boolean,
        expectedDurationSec: Long?
    ): ProviderCandidate? {
        if (raw.isNullOrBlank()) return null
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val dataArr = root.optJSONArray("data") ?: return null
        val syncedCandidates = mutableListOf<Pair<Int, ProviderCandidate>>()
        var plainFallback: ProviderCandidate? = null

        for (i in 0 until dataArr.length()) {
            val obj = dataArr.optJSONObject(i) ?: continue
            val candDur = obj.optDouble("durationSeconds", obj.optDouble("duration", 0.0)).toLong()
            val delta = if (expectedDurationSec != null && candDur > 0L) abs(candDur - expectedDurationSec) else null
            if (!videoIdMatched && delta != null && delta > MAX_SYNC_DURATION_DELTA_SEC) continue

            // Skip explicitly translated tracks when original lyrics exist
            val langCode = optCleanString(obj, "language").lowercase(java.util.Locale.ROOT)
            val isExplicitTranslation = obj.optBoolean("isTranslated", false) ||
                obj.optBoolean("translated", false) ||
                optCleanString(obj, "type").contains("translat", ignoreCase = true)

            val syncedRaw = optCleanString(obj, "syncedLyrics")
            val plainRaw = optCleanString(obj, "plainLyric").ifBlank { optCleanString(obj, "plainLyrics") }
            if (syncedRaw.isNotBlank()) {
                val lines = parseLrcLines(syncedRaw)
                if (lines.isNotEmpty()) {
                    val hasNativeScript = lines.any { line ->
                        line.text.any { ch -> ch.code > 0x024F }
                    }
                    var quality = 0
                    if (hasNativeScript) quality += 60
                    if (isExplicitTranslation) quality -= 120
                    if (langCode.startsWith("en") && !hasNativeScript) quality -= 20
                    if (delta != null && delta <= 3L) quality += 25
                    syncedCandidates.add(
                        quality to ProviderCandidate(
                            lyrics = SyncedLyrics(synced = true, source = "SimpMusic", lines = lines, plainText = plainRaw),
                            durationDeltaSec = delta,
                            videoIdMatched = videoIdMatched
                        )
                    )
                }
            }
            if (plainFallback == null && !isExplicitTranslation && plainRaw.isNotBlank()) {
                val plainLines = toPlainLines(plainRaw)
                if (plainLines.isNotEmpty()) {
                    plainFallback = ProviderCandidate(
                        lyrics = SyncedLyrics(synced = false, source = "SimpMusic", lines = plainLines, plainText = plainRaw),
                        durationDeltaSec = delta,
                        videoIdMatched = videoIdMatched
                    )
                }
            }
        }
        return syncedCandidates.maxByOrNull { it.first }?.second ?: plainFallback
    }

    // ------------------------------------------------------------------ Provider 2: LRCLIB

    private suspend fun fetchFromLrcLib(
        cleanTitle: String,
        cleanArtist: String,
        cleanAlbum: String,
        durationSec: Long?
    ): ProviderCandidate? = coroutineScope {
        var plainFallback: ProviderCandidate? = null
        var looseSyncedFallback: ProviderCandidate? = null

        // Run exact (/api/get) and structured search (/api/search) in parallel instead of sequentially
        val exactDeferred = if (cleanArtist.isNotBlank()) {
            async(Dispatchers.IO) {
                val exactUrl = buildString {
                    append("https://lrclib.net/api/get?track_name=").append(encode(cleanTitle))
                    append("&artist_name=").append(encode(cleanArtist))
                    if (cleanAlbum.isNotBlank()) append("&album_name=").append(encode(cleanAlbum))
                    if (durationSec != null) append("&duration=").append(durationSec)
                }
                getString(exactUrl)?.let { raw ->
                    val obj = runCatching { JSONObject(raw) }.getOrNull()
                    val delta = computeDurationDelta(obj, durationSec)
                    parseLrclibObject(obj)?.let { parsed ->
                        ProviderCandidate(parsed, durationDeltaSec = delta)
                    }
                }
            }
        } else null

        val primarySearchUrl = if (cleanArtist.isNotBlank()) {
            "https://lrclib.net/api/search?track_name=${encode(cleanTitle)}&artist_name=${encode(cleanArtist)}"
        } else {
            "https://lrclib.net/api/search?q=${encode(cleanTitle)}"
        }
        val primarySearchDeferred = async(Dispatchers.IO) {
            val raw = getString(primarySearchUrl) ?: return@async null
            val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return@async null
            pickBestLrclibSearchMatch(arr, cleanTitle, cleanArtist, durationSec)
        }

        val initialCandidates = listOfNotNull(exactDeferred?.await(), primarySearchDeferred.await())
        for (cand in initialCandidates) {
            if (cand.lyrics.synced && (cand.durationDeltaSec == null || cand.durationDeltaSec <= 5L)) {
                return@coroutineScope cand
            }
            if (cand.lyrics.synced && (cand.durationDeltaSec == null || cand.durationDeltaSec <= MAX_SYNC_DURATION_DELTA_SEC)) {
                val prevDelta = looseSyncedFallback?.durationDeltaSec ?: Long.MAX_VALUE
                val newDelta = cand.durationDeltaSec ?: 10L
                if (looseSyncedFallback == null || newDelta < prevDelta) {
                    looseSyncedFallback = cand
                }
            } else if (plainFallback == null) {
                plainFallback = cand
            }
        }

        // Only do a single broader fallback query if both exact & structured search missed a tight synced match
        if (cleanArtist.isNotBlank() && looseSyncedFallback == null) {
            val fallbackUrl = "https://lrclib.net/api/search?q=${encode("$cleanTitle $cleanArtist")}"
            val raw = getString(fallbackUrl)
            val arr = raw?.let { runCatching { JSONArray(it) }.getOrNull() }
            if (arr != null) {
                pickBestLrclibSearchMatch(arr, cleanTitle, cleanArtist, durationSec)?.let { cand ->
                    if (cand.lyrics.synced) return@coroutineScope cand
                    if (plainFallback == null) plainFallback = cand
                }
            }
        }

        looseSyncedFallback ?: plainFallback
    }

    private fun pickBestLrclibSearchMatch(
        arr: JSONArray,
        cleanTitle: String,
        cleanArtist: String,
        expectedDurationSec: Long?
    ): ProviderCandidate? {
        var bestScore = Int.MIN_VALUE
        var bestCandidate: ProviderCandidate? = null

        val normTitle = normalize(cleanTitle)
        val normArtist = normalize(cleanArtist)

        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val parsed = parseLrclibObject(obj) ?: continue
            val delta = computeDurationDelta(obj, expectedDurationSec)

            if (parsed.synced && delta != null && delta > MAX_SYNC_DURATION_DELTA_SEC) continue

            var score = 0
            if (parsed.synced && parsed.lines.isNotEmpty()) score += 100
            else if (parsed.lines.isNotEmpty()) score += 30
            else if (parsed.instrumental) score += 10

            val candTitle = normalize(obj.optString("trackName", ""))
            val candArtist = normalize(obj.optString("artistName", ""))
            if (normTitle.isNotBlank() && (candTitle == normTitle || candTitle.contains(normTitle))) {
                score += 40
            }
            if (normArtist.isNotBlank() && (candArtist.contains(normArtist) || normArtist.contains(candArtist))) {
                score += 40
            }
            if (delta != null) {
                score += when {
                    delta <= 2L -> 60
                    delta <= 5L -> 40
                    delta <= 10L -> 15
                    else -> -25
                }
            }

            if (score > bestScore) {
                bestScore = score
                bestCandidate = ProviderCandidate(parsed, durationDeltaSec = delta)
            }
        }
        return bestCandidate
    }

    // ------------------------------------------------------------------ Provider 3: BetterLyrics

    private fun fetchFromBetterLyrics(
        cleanTitle: String,
        cleanArtist: String,
        durationSec: Long?
    ): ProviderCandidate? {
        val url = buildString {
            append("https://lyrics-api.boidu.dev/getLyrics?s=").append(encode(cleanTitle))
            if (cleanArtist.isNotBlank()) append("&a=").append(encode(cleanArtist))
            if (durationSec != null) append("&d=").append(durationSec)
        }
        val raw = getString(url) ?: return null
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        if (obj.optBoolean("error", false)) return null

        val candDur = obj.optDouble("duration", 0.0).toLong()
        val delta = if (durationSec != null && candDur > 0L) abs(candDur - durationSec) else null
        if (delta != null && delta > MAX_SYNC_DURATION_DELTA_SEC) return null

        // 1. TTML XML payload (Apple Music word/line-synced timing)
        val ttml = optCleanString(obj, "ttml").ifBlank { optCleanString(obj, "rawTtml") }
        if (ttml.isNotBlank()) {
            val lines = parseTtmlLines(ttml)
            if (lines.isNotEmpty()) {
                return ProviderCandidate(
                    lyrics = SyncedLyrics(synced = true, source = "BetterLyrics", lines = lines),
                    durationDeltaSec = delta
                )
            }
        }

        // 2. Structured JSON lines array (`startTimeMs` + `text` / `words`)
        val linesArr = obj.optJSONArray("lines")
        if (linesArr != null && linesArr.length() > 0) {
            val parsedLines = mutableListOf<LyricLine>()
            var hasTiming = false
            for (i in 0 until linesArr.length()) {
                val item = linesArr.optJSONObject(i) ?: continue
                val startMs = item.optString("startTimeMs", "").toLongOrNull()
                    ?: item.optLong("startTimeMs", -1L)
                var text = optCleanString(item, "text").ifBlank { optCleanString(item, "words") }
                if (text.isBlank()) {
                    val wordsArr = item.optJSONArray("words")
                    if (wordsArr != null) {
                        text = (0 until wordsArr.length())
                            .mapNotNull { w -> wordsArr.optJSONObject(w)?.optString("text", "")?.trim() }
                            .filter { it.isNotEmpty() }
                            .joinToString(" ")
                    }
                }
                if (text.isBlank()) continue
                if (startMs >= 0L) hasTiming = true
                parsedLines.add(LyricLine(timeMs = if (startMs >= 0L) startMs else -1L, text = text))
            }
            if (parsedLines.isNotEmpty()) {
                return ProviderCandidate(
                    lyrics = SyncedLyrics(
                        synced = hasTiming,
                        source = "BetterLyrics",
                        lines = if (hasTiming) parsedLines.sortedBy { it.timeMs } else parsedLines
                    ),
                    durationDeltaSec = delta
                )
            }
        }

        // 3. Standard `.lrc` string
        val lrcRaw = optCleanString(obj, "syncedLyrics").ifBlank { optCleanString(obj, "lrc") }
        if (lrcRaw.isNotBlank()) {
            val lines = parseLrcLines(lrcRaw)
            if (lines.isNotEmpty()) {
                return ProviderCandidate(
                    lyrics = SyncedLyrics(synced = true, source = "BetterLyrics", lines = lines),
                    durationDeltaSec = delta
                )
            }
        }
        return null
    }

    // ------------------------------------------------------------------ Provider 4: KuGou Music

    private fun fetchFromKuGou(
        cleanTitle: String,
        cleanArtist: String,
        durationMs: Long?
    ): ProviderCandidate? {
        val keyword = listOf(cleanArtist, cleanTitle).filter { it.isNotBlank() }.joinToString(" - ")
        if (keyword.isBlank()) return null

        val searchUrl = buildString {
            append("https://lyrics.kugou.com/search?ver=1&man=yes&client=pc&keyword=").append(encode(keyword))
            if (durationMs != null) append("&duration=").append(durationMs)
        }
        val searchRaw = getString(searchUrl) ?: return null
        val root = runCatching { JSONObject(searchRaw) }.getOrNull() ?: return null
        val candidates = root.optJSONArray("candidates") ?: return null
        if (candidates.length() == 0) return null

        val normTitle = normalize(cleanTitle)
        val normArtist = normalize(cleanArtist)

        var bestId = ""
        var bestKey = ""
        var bestScore = Int.MIN_VALUE
        var bestDeltaSec: Long? = null

        for (i in 0 until minOf(candidates.length(), 8)) {
            val c = candidates.optJSONObject(i) ?: continue
            val id = optCleanString(c, "id")
            val accesskey = optCleanString(c, "accesskey")
            if (id.isBlank() || accesskey.isBlank()) continue

            val candDurMs = c.optLong("duration", 0L)
            val deltaSec = if (durationMs != null && candDurMs > 0L) abs(candDurMs - durationMs) / 1000L else null
            if (deltaSec != null && deltaSec > MAX_SYNC_DURATION_DELTA_SEC) continue

            val song = normalize(c.optString("song", ""))
            val singer = normalize(c.optString("singer", ""))
            var score = c.optInt("score", 0)
            if (normTitle.isNotBlank() && (song == normTitle || song.contains(normTitle))) score += 50
            if (normArtist.isNotBlank() && (singer.contains(normArtist) || normArtist.contains(singer))) score += 40
            if (deltaSec != null) {
                score += when {
                    deltaSec <= 2L -> 60
                    deltaSec <= 5L -> 35
                    deltaSec <= 10L -> 15
                    else -> -20
                }
            }

            if (score > bestScore) {
                bestScore = score
                bestId = id
                bestKey = accesskey
                bestDeltaSec = deltaSec
            }
        }

        if (bestId.isBlank() || bestKey.isBlank()) return null

        val downloadUrl = "https://lyrics.kugou.com/download?ver=1&client=pc&id=${encode(bestId)}&accesskey=${encode(bestKey)}&fmt=lrc&charset=utf8"
        val dlRaw = getString(downloadUrl) ?: return null
        val dlObj = runCatching { JSONObject(dlRaw) }.getOrNull() ?: return null
        val encodedContent = optCleanString(dlObj, "content")
        if (encodedContent.isBlank()) return null

        val decodedLrc = runCatching {
            String(Base64.getMimeDecoder().decode(encodedContent), StandardCharsets.UTF_8)
        }.getOrNull().orEmpty()
        if (decodedLrc.isBlank()) return null

        val lines = parseLrcLines(decodedLrc)
        if (lines.isEmpty()) return null
        return ProviderCandidate(
            lyrics = SyncedLyrics(synced = true, source = "KuGou", lines = lines),
            durationDeltaSec = bestDeltaSec
        )
    }

    // ------------------------------------------------------------------ Provider 5: NetEase

    private fun fetchFromNetEase(
        cleanTitle: String,
        cleanArtist: String,
        durationMs: Long?
    ): ProviderCandidate? {
        val query = listOf(cleanTitle, cleanArtist).filter { it.isNotBlank() }.joinToString(" ")
        if (query.isBlank()) return null

        val headers = mapOf(
            "Referer" to "https://music.163.com/",
            "Origin" to "https://music.163.com"
        )
        val searchUrl = "https://music.163.com/api/search/get?s=${encode(query)}&type=1&limit=8"
        val searchRaw = getString(searchUrl, headers) ?: return null
        val songs = runCatching {
            JSONObject(searchRaw).optJSONObject("result")?.optJSONArray("songs")
        }.getOrNull() ?: return null
        if (songs.length() == 0) return null

        val normTitle = normalize(cleanTitle)
        val normArtist = normalize(cleanArtist)

        var bestSongId = -1L
        var bestScore = Int.MIN_VALUE
        var bestDeltaSec: Long? = null

        for (i in 0 until songs.length()) {
            val s = songs.optJSONObject(i) ?: continue
            val id = s.optLong("id", -1L)
            if (id <= 0L) continue
            val candDurMs = s.optLong("duration", 0L)
            val deltaSec = if (durationMs != null && candDurMs > 0L) abs(candDurMs - durationMs) / 1000L else null
            if (deltaSec != null && deltaSec > MAX_SYNC_DURATION_DELTA_SEC) continue

            val songName = normalize(s.optString("name", ""))
            val artistsArr = s.optJSONArray("artists")
            val artistNames = buildString {
                if (artistsArr != null) {
                    for (a in 0 until artistsArr.length()) {
                        append(artistsArr.optJSONObject(a)?.optString("name", "").orEmpty()).append(' ')
                    }
                }
            }.let(::normalize)

            var score = 0
            if (normTitle.isNotBlank() && (songName == normTitle || songName.contains(normTitle))) score += 50
            if (normArtist.isNotBlank() && (artistNames.contains(normArtist) || normArtist.contains(artistNames))) score += 45
            if (deltaSec != null) {
                score += when {
                    deltaSec <= 2L -> 60
                    deltaSec <= 5L -> 35
                    deltaSec <= 10L -> 15
                    else -> -20
                }
            }

            if (score > bestScore) {
                bestScore = score
                bestSongId = id
                bestDeltaSec = deltaSec
            }
        }

        if (bestSongId <= 0L) return null

        val lyricRaw = getString("https://music.163.com/api/song/lyric?id=$bestSongId&lv=1&tv=-1", headers) ?: return null
        val lrcText = runCatching {
            JSONObject(lyricRaw).optJSONObject("lrc")?.optString("lyric", "").orEmpty()
        }.getOrDefault("")
        if (lrcText.isBlank()) return null

        val lines = parseLrcLines(lrcText)
        if (lines.isNotEmpty()) {
            return ProviderCandidate(
                lyrics = SyncedLyrics(synced = true, source = "NetEase", lines = lines),
                durationDeltaSec = bestDeltaSec
            )
        }
        val plain = toPlainLines(lrcText)
        return if (plain.isNotEmpty()) {
            ProviderCandidate(
                lyrics = SyncedLyrics(synced = false, source = "NetEase", lines = plain, plainText = lrcText),
                durationDeltaSec = bestDeltaSec
            )
        } else {
            null
        }
    }

    // ------------------------------------------------------------------ Parsers & Helpers

    private fun computeDurationDelta(obj: JSONObject?, expectedDurationSec: Long?): Long? {
        if (obj == null || expectedDurationSec == null) return null
        val candDur = obj.optDouble("duration", 0.0).toLong()
        return if (candDur > 0L) abs(candDur - expectedDurationSec) else null
    }

    private fun optCleanString(obj: JSONObject, key: String): String {
        if (obj.isNull(key)) return ""
        val value = obj.optString(key, "").trim()
        return if (value.equals("null", ignoreCase = true)) "" else value
    }

    private fun toPlainLines(plainRaw: String): List<LyricLine> =
        plainRaw.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { LyricLine(-1L, it) }

    private fun cleanTrackTitle(raw: String): String {
        return raw
            .replace(
                Regex(
                    """\s*[(\[](?:feat\.?|ft\.?|with|prod\.?|official|music\s+video|lyric\s*video|lyrics?|audio|full\s+(?:song|video|audio)|visuali[sz]er|remaster(?:ed)?|radio\s+edit|deluxe|bonus|hd|4k|hq|mv|m/v)[^)\]]*[)\]]""",
                    RegexOption.IGNORE_CASE
                ),
                ""
            )
            .replace(
                Regex("""\s*[-–—|]\s*(?:official\s+(?:music\s+)?(?:video|audio|lyric\s*video)|lyrics?|full\s+(?:song|audio|video)|coke\s+studio.*)$""", RegexOption.IGNORE_CASE),
                ""
            )
            .replace(Regex("""\s+(?:feat\.?|ft\.?)\s+.*$""", RegexOption.IGNORE_CASE), "")
            .trim()
            .ifBlank { raw.trim() }
    }

    private fun cleanArtistName(raw: String): String {
        val primary = raw
            .removeSuffix(" - Topic")
            .replace(Regex("""VEVO$""", RegexOption.IGNORE_CASE), "")
            .split(Regex("""\s*(?:,|&|feat\.?|ft\.?|featuring|with)\s*""", RegexOption.IGNORE_CASE))
            .firstOrNull()
            ?.trim()
            .orEmpty()
        return if (primary.equals("Unknown Artist", ignoreCase = true) ||
            primary.equals("Local Artist", ignoreCase = true) ||
            primary.equals("Various Artists", ignoreCase = true)
        ) {
            ""
        } else {
            primary
        }
    }

    private fun normalize(s: String): String =
        s.lowercase().replace(Regex("""[^\p{L}\p{N}\s]"""), " ").replace(Regex("""\s+"""), " ").trim()

    private fun parseLrclibObject(obj: JSONObject?): SyncedLyrics? {
        if (obj == null) return null
        if (obj.optBoolean("instrumental", false)) {
            return SyncedLyrics(synced = false, instrumental = true, source = "LRCLIB")
        }
        val syncedRaw = optCleanString(obj, "syncedLyrics")
        val plainRaw = optCleanString(obj, "plainLyrics")

        if (syncedRaw.isNotBlank()) {
            val lines = parseLrcLines(syncedRaw)
            if (lines.isNotEmpty()) {
                return SyncedLyrics(synced = true, source = "LRCLIB", lines = lines, plainText = plainRaw)
            }
        }
        if (plainRaw.isNotBlank()) {
            val plainLines = toPlainLines(plainRaw)
            if (plainLines.isNotEmpty()) {
                return SyncedLyrics(synced = false, source = "LRCLIB", lines = plainLines, plainText = plainRaw)
            }
        }
        return null
    }

    /**
     * Parses Apple Music / BetterLyrics TTML XML (`<p begin="00:12.345" ...>...</p>`) into
     * synchronized [LyricLine] entries.
     */
    internal fun parseTtmlLines(ttml: String): List<LyricLine> {
        val pRegex = Regex("""<p\b[^>]*\bbegin\s*=\s*["']([^"']+)["'][^>]*>(.*?)</p>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        // Strip embedded Apple Music / BetterLyrics translation & romanization spans so only original lyrics show
        val translationSpanRegex = Regex(
            """<span\b[^>]*\b(?:ttm:)?role\s*=\s*["']x-(?:translation|roman)[^"']*["'][^>]*>.*?</span>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val tagStripRegex = Regex("""<[^>]+>""")
        val out = mutableListOf<LyricLine>()

        pRegex.findAll(ttml).forEach { match ->
            val beginMs = parseTtmlTimestampMs(match.groupValues[1]) ?: return@forEach
            val innerText = match.groupValues[2]
                .replace(translationSpanRegex, "")
                .replace(tagStripRegex, " ")
                .replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&apos;", "'")
                .replace("&#39;", "'")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (innerText.isNotEmpty()) {
                out.add(LyricLine(timeMs = beginMs, text = innerText))
            }
        }
        return out.sortedBy { it.timeMs }
    }

    private fun parseTtmlTimestampMs(raw: String): Long? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        if (s.endsWith("s", ignoreCase = true) && !s.contains(":")) {
            val sec = s.dropLast(1).toDoubleOrNull() ?: return null
            return (sec * 1000.0).toLong().coerceAtLeast(0L)
        }
        val parts = s.split(":")
        return when (parts.size) {
            1 -> parts[0].toDoubleOrNull()?.let { (it * 1000.0).toLong().coerceAtLeast(0L) }
            2 -> {
                val min = parts[0].toLongOrNull() ?: return null
                val sec = parts[1].toDoubleOrNull() ?: return null
                ((min * 60.0 + sec) * 1000.0).toLong().coerceAtLeast(0L)
            }
            3 -> {
                val hr = parts[0].toLongOrNull() ?: return null
                val min = parts[1].toLongOrNull() ?: return null
                val sec = parts[2].toDoubleOrNull() ?: return null
                ((hr * 3600.0 + min * 60.0 + sec) * 1000.0).toLong().coerceAtLeast(0L)
            }
            else -> null
        }
    }

    internal fun parseLrcLines(lrc: String): List<LyricLine> {
        val offsetMatch = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE).find(lrc)
        // Per LRC spec, positive [offset:+N] shifts lyrics earlier (subtract N ms)
        val offsetMs = offsetMatch?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L

        val regex = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
        val inlineWordTagRegex = Regex("""<\d{1,3}:\d{2}(?:[.:]\d{1,3})?>\s*""")
        val out = mutableListOf<LyricLine>()
        lrc.lines().forEach { rawLine ->
            val matches = regex.findAll(rawLine).toList()
            if (matches.isEmpty()) return@forEach
            val text = rawLine
                .substring(matches.last().range.last + 1)
                .replace(inlineWordTagRegex, "")
                .trim()
            matches.forEach { match ->
                val min = match.groupValues[1].toLongOrNull() ?: 0L
                val sec = match.groupValues[2].toLongOrNull() ?: 0L
                val fracStr = match.groupValues[3]
                val fracMs = when (fracStr.length) {
                    1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
                    3 -> fracStr.toLongOrNull() ?: 0L
                    else -> 0L
                }
                val rawTimeMs = (min * 60L + sec) * 1000L + fracMs
                val adjustedMs = (rawTimeMs - offsetMs).coerceAtLeast(0L)
                out.add(LyricLine(timeMs = adjustedMs, text = text.ifBlank { "♪" }))
            }
        }
        return out.sortedBy { it.timeMs }
    }

    companion object {
        private const val PHASE1_TIMEOUT_MS = 3_000L
        private const val PHASE2_TIMEOUT_MS = 2_500L
        private const val SIMPMUSIC_GRACE_MS = 280L
        private const val MAX_SYNC_DURATION_DELTA_SEC = 18L
        private const val MAX_CACHE_ENTRIES = 80
    }
}
