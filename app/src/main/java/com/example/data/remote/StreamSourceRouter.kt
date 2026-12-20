package com.example.data.remote

import android.content.Context
import com.example.model.Track
import com.example.security.InputSanitizer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicInteger

data class ResolvedAudioStream(
    val providerId: String,
    val providerLabel: String,
    val streamUrl: String,
    val headers: Map<String, String> = emptyMap(),
    val codecBadge: String,
    val bitrateKbps: Int,
    val durationMs: Long,
    val pipedVideoId: String = "",
    val providerTrackId: String = "",
    val skipSegments: List<SkipSegment> = emptyList(),
    val resolvedAtMs: Long = System.currentTimeMillis(),
    val loudnessDb: Float? = null
)

/**
 * Online audio stream router:
 * 1. YouTube Music InnerTube / InnerTubeX (`VISIONOS`, `IOS_PRODUCER`, `HLS` fallback)
 * 2. NewPipeExtractor v0.27.1 (raced alongside InnerTube)
 * 3. yt-dlp (+FFmpeg) as resilient fallback extractor
 */
class StreamSourceRouter(
    context: Context,
    private val sponsorBlockClient: SponsorBlockClient = SponsorBlockClient(),
    private val innerTubeClient: YouTubeInnerTubeClient = YouTubeInnerTubeClient(),
    private val newPipeClient: NewPipeStreamClient = NewPipeStreamClient(),
    private val ytDlpClient: YtDlpStreamClient = YtDlpStreamClient(context)
) {
    suspend fun fetchSkipSegments(videoId: String): List<SkipSegment> {
        return sponsorBlockClient.fetchSkipSegments(videoId)
    }

    private fun allProviderIds(): List<String> = listOf(
        PROVIDER_INNERTUBE_VISIONOS,
        PROVIDER_INNERTUBE_IOS_PRODUCER,
        PROVIDER_INNERTUBE_HLS,
        PROVIDER_NEWPIPE,
        PROVIDER_YTDLP
    )

    fun clearCacheForTrack(track: Track) {
        innerTubeClient.clearCacheForTrack(track)
    }

    fun hasRemainingProviders(skipProviders: Set<String>): Boolean {
        return allProviderIds().any { it !in skipProviders }
    }

    suspend fun resolveNextStream(
        track: Track,
        skipProviders: Set<String>,
        tryHard: Boolean = false,
        excludeVideoIds: Set<String> = emptySet(),
        targetMaxBitrateKbps: Int = 320,
        onTryingAnotherSource: () -> Unit
    ): ResolvedAudioStream? = withContext(Dispatchers.IO) {
        val fast = raceFastProviders(
            track = track,
            skipProviders = skipProviders,
            tryHard = tryHard,
            excludeVideoIds = excludeVideoIds,
            targetMaxBitrateKbps = targetMaxBitrateKbps,
            timeoutMs = if (tryHard) TRY_HARD_FAST_TIMEOUT_MS else FAST_TIMEOUT_MS
        )
        if (fast != null) return@withContext fast

        if (tryHard && skipProviders.isEmpty() && excludeVideoIds.isEmpty()) {
            clearCacheForTrack(track)
            val deepFast = raceFastProviders(
                track = track,
                skipProviders = skipProviders,
                tryHard = true,
                excludeVideoIds = excludeVideoIds,
                targetMaxBitrateKbps = targetMaxBitrateKbps,
                timeoutMs = TRY_HARD_FAST_TIMEOUT_MS
            )
            if (deepFast != null) return@withContext deepFast
        }

        if (PROVIDER_YTDLP !in skipProviders) {
            val ytdlp = withTimeoutOrNull(YTDLP_TIMEOUT_MS) { resolveYtDlp(track, excludeVideoIds, tryHard) }
            if (ytdlp != null) return@withContext ytdlp
        }

        if (skipProviders.isNotEmpty()) onTryingAnotherSource()
        null
    }

    private suspend fun resolveCandidateVideoIds(
        track: Track,
        excludeVideoIds: Set<String>,
        tryHard: Boolean
    ): List<String> {
        val fromInnerTube = innerTubeClient.findVideoIds(track, excludeVideoIds, tryHard)
        if (fromInnerTube.isNotEmpty()) return fromInnerTube
        val query = "${track.artist} ${track.title}".trim()
        if (query.isBlank()) return emptyList()
        return runCatching {
            newPipeClient.searchSongs(query, 5)
                .map { it.youtubeVideoId() }
                .filter { it.isNotBlank() && it !in excludeVideoIds }
        }.getOrDefault(emptyList())
    }

    private suspend fun resolveYtDlp(
        track: Track,
        excludeVideoIds: Set<String>,
        tryHard: Boolean
    ): ResolvedAudioStream? {
        val ids = resolveCandidateVideoIds(track, excludeVideoIds, tryHard).take(2)
        if (ids.isEmpty()) return null
        val s = runCatching { ytDlpClient.resolveStream(track, ids) }.getOrNull() ?: return null
        return ResolvedAudioStream(
            providerId = PROVIDER_YTDLP,
            providerLabel = "yt-dlp",
            streamUrl = s.streamUrl,
            headers = s.headers,
            codecBadge = s.codecBadge,
            bitrateKbps = s.bitrateKbps,
            durationMs = s.durationMs,
            pipedVideoId = s.videoId,
            providerTrackId = s.videoId
        )
    }

    private suspend fun raceFastProviders(
        track: Track,
        skipProviders: Set<String>,
        tryHard: Boolean,
        excludeVideoIds: Set<String>,
        targetMaxBitrateKbps: Int,
        timeoutMs: Long
    ): ResolvedAudioStream? = coroutineScope {
        val skippedInnerTubeClients = buildSet {
            if (PROVIDER_INNERTUBE_VISIONOS in skipProviders) add(YouTubeInnerTubeClient.CLIENT_VISIONOS)
            if (PROVIDER_INNERTUBE_IOS_PRODUCER in skipProviders) add(YouTubeInnerTubeClient.CLIENT_IOS_PRODUCER)
            if (PROVIDER_INNERTUBE_HLS in skipProviders) add(YouTubeInnerTubeClient.CLIENT_HLS)
        }
        val tryInnerTube = skippedInnerTubeClients.size < 3
        val tryNewPipe = PROVIDER_NEWPIPE !in skipProviders
        if (!tryInnerTube && !tryNewPipe) return@coroutineScope null

        val sharedIdsDeferred = if (tryNewPipe) {
            async { resolveCandidateVideoIds(track, excludeVideoIds, tryHard).take(2) }
        } else null

        val innerTubeDeferred = if (tryInnerTube) {
            async {
                runCatching {
                    innerTubeClient.resolveStream(
                        track = track,
                        skipClientIds = skippedInnerTubeClients,
                        excludeVideoIds = excludeVideoIds,
                        tryHard = tryHard,
                        targetMaxBitrateKbps = targetMaxBitrateKbps
                    )
                }.getOrNull()?.let { yt ->
                    ResolvedAudioStream(
                        providerId = when (yt.clientId) {
                            YouTubeInnerTubeClient.CLIENT_VISIONOS -> PROVIDER_INNERTUBE_VISIONOS
                            YouTubeInnerTubeClient.CLIENT_IOS_PRODUCER -> PROVIDER_INNERTUBE_IOS_PRODUCER
                            else -> PROVIDER_INNERTUBE_HLS
                        },
                        providerLabel = "YouTube Music",
                        streamUrl = yt.streamUrl,
                        headers = yt.headers,
                        codecBadge = yt.codecBadge,
                        bitrateKbps = yt.bitrateKbps,
                        durationMs = yt.durationMs,
                        pipedVideoId = yt.videoId,
                        providerTrackId = yt.videoId,
                        loudnessDb = yt.loudnessDb
                    )
                }
            }
        } else null

        val newPipeDeferred = if (tryNewPipe) {
            async {
                runCatching {
                    val ids = sharedIdsDeferred?.await().orEmpty()
                    if (ids.isEmpty()) null else newPipeClient.resolveStream(track, ids)
                }.getOrNull()?.let { np ->
                    ResolvedAudioStream(
                        providerId = PROVIDER_NEWPIPE,
                        providerLabel = "NewPipe",
                        streamUrl = np.streamUrl,
                        headers = np.headers,
                        codecBadge = np.codecBadge,
                        bitrateKbps = np.bitrateKbps,
                        durationMs = np.durationMs,
                        pipedVideoId = np.videoId,
                        providerTrackId = np.videoId
                    )
                }
            }
        } else null

        try {
            val candidates = listOfNotNull(innerTubeDeferred, newPipeDeferred)
            if (candidates.isEmpty()) return@coroutineScope null

            val firstWinner = CompletableDeferred<ResolvedAudioStream?>()
            val remaining = AtomicInteger(candidates.size)
            val watchers = candidates.map { deferred ->
                launch {
                    val res = withTimeoutOrNull(timeoutMs) { deferred.await() }
                    if (res != null) firstWinner.complete(res)
                    else if (remaining.decrementAndGet() == 0) firstWinner.complete(null)
                }
            }
            val first = try {
                firstWinner.await()
            } finally {
                watchers.forEach { it.cancel() }
            } ?: return@coroutineScope null

            if (first.providerId == PROVIDER_NEWPIPE && innerTubeDeferred != null && !innerTubeDeferred.isCompleted) {
                withTimeoutOrNull(250L) { innerTubeDeferred.await() }?.let { return@coroutineScope it }
            }
            first
        } finally {
            sharedIdsDeferred?.cancel()
            innerTubeDeferred?.cancel()
            newPipeDeferred?.cancel()
        }
    }

    suspend fun fetchArtworkBytes(artworkUrl: String): ByteArray? = withContext(Dispatchers.IO) {
        if (!InputSanitizer.isSafeHttpsUrl(artworkUrl)) return@withContext null
        runCatching {
            val req = Request.Builder().url(artworkUrl).build()
            SharedHttpClient.fast.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body ?: return@use null
                if (body.contentLength() > MAX_ARTWORK_BYTES) return@use null
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                val input = body.byteStream()
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > MAX_ARTWORK_BYTES) return@use null
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
        }.getOrNull()
    }

    companion object {
        const val PROVIDER_INNERTUBE_PREFIX = "innertube_"
        const val PROVIDER_INNERTUBE_VISIONOS = "innertube_visionos"
        const val PROVIDER_INNERTUBE_IOS_PRODUCER = "innertube_ios_producer"
        const val PROVIDER_INNERTUBE_HLS = "innertube_hls"
        const val PROVIDER_NEWPIPE = "newpipe"
        const val PROVIDER_YTDLP = "ytdlp"

        fun isYoutubeProvider(providerId: String): Boolean =
            providerId.startsWith(PROVIDER_INNERTUBE_PREFIX) ||
                providerId == PROVIDER_NEWPIPE ||
                providerId == PROVIDER_YTDLP

        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"

        private const val FAST_TIMEOUT_MS = 12_000L
        private const val TRY_HARD_FAST_TIMEOUT_MS = 16_000L
        private const val YTDLP_TIMEOUT_MS = 35_000L
        private const val MAX_ARTWORK_BYTES = 5 * 1024 * 1024
    }
}
