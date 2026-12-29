package com.example.cloud

import com.example.data.local.LocalFileEntity
import com.example.model.Track
import com.example.model.TrackSource
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

/**
 * Device-independent track identity and local-file matcher for cloud sync.
 *
 * - Online catalog tracks already use stable IDs (`yt_<videoId>`).
 * - Local audio files must NEVER rely on file paths or `uriString.hashCode()`; instead they are
 *   identified by a normalized fingerprint of `title + artist + album + duration`.
 * - On another device, synced local tracks are matched against scanned `local_files`. Any track
 *   that cannot be found on the current device is preserved and flagged `unavailableOnDevice = true`
 *   ("Not on this device") rather than deleted.
 */
object TrackIdentity {

    const val LOCAL_FP_PREFIX = "localfp_"
    private const val DURATION_MATCH_TOLERANCE_MS = 2_500L
    private const val DEFAULT_LOCAL_ALBUM = "device storage"
    private const val DEFAULT_LOCAL_ARTIST = "local artist"

    fun isLocalTrack(source: TrackSource, trackId: String): Boolean {
        return source == TrackSource.LOCAL_FILE ||
            trackId.startsWith("local_") ||
            trackId.startsWith(LOCAL_FP_PREFIX)
    }

    fun canonicalId(track: Track): String {
        if (!isLocalTrack(track.source, track.id)) return track.id
        if (track.id.startsWith(LOCAL_FP_PREFIX)) return track.id
        return localFingerprint(
            title = track.title,
            artist = track.artist,
            album = track.album,
            durationMs = track.durationMs
        )
    }

    fun canonicalId(
        trackId: String,
        source: TrackSource,
        title: String,
        artist: String,
        album: String,
        durationMs: Long
    ): String {
        if (!isLocalTrack(source, trackId)) return trackId
        if (trackId.startsWith(LOCAL_FP_PREFIX)) return trackId
        return localFingerprint(title, artist, album, durationMs)
    }

    fun localFingerprint(
        title: String,
        artist: String,
        album: String,
        durationMs: Long
    ): String {
        val normTitle = normalizeField(title)
        val normArtist = normalizeField(artist)
        val normAlbum = normalizeAlbum(album)
        // 2-second bucket absorbs minor MediaMetadataRetriever rounding differences across devices
        val durationBucketSec = if (durationMs > 0L) ((durationMs + 1_000L) / 2_000L) * 2L else 0L
        val payload = "$normTitle|$normArtist|$normAlbum|$durationBucketSec"
        val hash = sha256Hex(payload).take(24)
        return "$LOCAL_FP_PREFIX$hash"
    }

    fun matchLocalFile(
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        localFiles: List<LocalFileEntity>
    ): LocalFileEntity? {
        if (localFiles.isEmpty()) return null
        val targetTitle = normalizeField(title)
        if (targetTitle.isBlank()) return null
        val targetArtist = normalizeField(artist)
        val targetAlbum = normalizeAlbum(album)

        // Pass 1: exact normalized title + artist + album + duration within tolerance
        val exactMatch = localFiles.firstOrNull { file ->
            normalizeField(file.title) == targetTitle &&
                normalizeField(file.artist) == targetArtist &&
                normalizeAlbum(file.album) == targetAlbum &&
                durationsCompatible(durationMs, file.durationMs)
        }
        if (exactMatch != null) return exactMatch

        // Pass 2: exact normalized title + artist + duration (when album tag is generic/missing on one device)
        val titleArtistMatch = localFiles.firstOrNull { file ->
            normalizeField(file.title) == targetTitle &&
                normalizeField(file.artist) == targetArtist &&
                durationsCompatible(durationMs, file.durationMs) &&
                (targetAlbum.isBlank() || normalizeAlbum(file.album).isBlank())
        }
        if (titleArtistMatch != null) return titleArtistMatch

        // Pass 3: exact normalized title + strict duration match if artist was untagged ("Local Artist")
        if (targetArtist.isBlank() || targetArtist == DEFAULT_LOCAL_ARTIST) {
            return localFiles.firstOrNull { file ->
                normalizeField(file.title) == targetTitle &&
                    durationMs > 0L &&
                    file.durationMs > 0L &&
                    abs(durationMs - file.durationMs) <= 1_500L
            }
        }
        return null
    }

    fun resolveTrackForDevice(
        track: Track,
        localFiles: List<LocalFileEntity>
    ): Track {
        if (!isLocalTrack(track.source, track.id)) {
            return if (track.unavailableOnDevice) track.copy(unavailableOnDevice = false) else track
        }
        // If the track already has an audioUrl that still exists in localFiles, it's available
        if (track.audioUrl.isNotBlank() && localFiles.any { it.uriString == track.audioUrl }) {
            return track.copy(unavailableOnDevice = false)
        }
        val match = matchLocalFile(
            title = track.title,
            artist = track.artist,
            album = track.album,
            durationMs = track.durationMs,
            localFiles = localFiles
        )
        return if (match != null) {
            track.copy(
                audioUrl = match.uriString,
                durationMs = if (track.durationMs > 0L) track.durationMs else match.durationMs,
                codecBadge = track.codecBadge.ifBlank { match.codecBadge },
                unavailableOnDevice = false
            )
        } else {
            track.copy(
                audioUrl = "",
                unavailableOnDevice = true
            )
        }
    }

    private fun durationsCompatible(a: Long, b: Long): Boolean {
        if (a <= 0L || b <= 0L) return true
        return abs(a - b) <= DURATION_MATCH_TOLERANCE_MS
    }

    internal fun normalizeField(raw: String): String {
        val nfkc = Normalizer.normalize(raw, Normalizer.Form.NFKC)
        return nfkc.lowercase(Locale.ROOT)
            .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun normalizeAlbum(raw: String): String {
        val norm = normalizeField(raw)
        return if (norm == DEFAULT_LOCAL_ALBUM || norm == "unknown" || norm == "unknown album") "" else norm
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
