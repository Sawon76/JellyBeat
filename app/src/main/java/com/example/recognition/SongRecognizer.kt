package com.example.recognition

/**
 * Recognized track metadata returned by [SongRecognizer].
 * Nothing is persisted to disk or a local database.
 */
data class RecognitionResult(
    val title: String,
    val artist: String,
    val album: String? = null,
    val coverArtUrl: String? = null,
    val links: List<String>? = null,
    val recognizedAt: Long = System.currentTimeMillis()
)

/**
 * Typed recognition outcomes used by the Listen & Identify UI to present clear error states.
 */
sealed class RecognitionOutcome {
    data class Match(val result: RecognitionResult) : RecognitionOutcome()
    data object NoMatch : RecognitionOutcome()
    data object NoInternet : RecognitionOutcome()
    data object Timeout : RecognitionOutcome()
    data class RateLimited(val cooldownSec: Int) : RecognitionOutcome()
    data class HttpError(val code: Int, val message: String) : RecognitionOutcome()
    data object ServiceUnavailable : RecognitionOutcome()
}

/**
 * Contract for identifying a short 16 kHz mono 16-bit PCM audio clip.
 */
interface SongRecognizer {
    /**
     * Identifies [pcm16kMono] (signed 16-bit little-endian PCM at 16,000 Hz, mono) and returns
     * [RecognitionResult] on match or `null` if no match / error.
     */
    suspend fun identify(pcm16kMono: ByteArray): RecognitionResult?

    /**
     * Detailed variant returning typed errors (no internet, timeout, HTTP 429, 4xx/5xx, etc.).
     */
    suspend fun identifyDetailed(pcm16kMono: ByteArray): RecognitionOutcome
}
