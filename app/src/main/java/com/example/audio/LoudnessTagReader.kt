package com.example.audio

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.InputStream
import java.nio.charset.StandardCharsets
import kotlin.math.pow

data class ParsedLoudnessTags(
    val trackLufs: Float? = null,
    val trackPeakLinear: Float? = null,
    val albumLufs: Float? = null,
    val albumPeakLinear: Float? = null
)

/**
 * Lightweight, streaming header reader for ReplayGain (`REPLAYGAIN_TRACK_GAIN`,
 * `REPLAYGAIN_ALBUM_GAIN`, `REPLAYGAIN_TRACK_PEAK`, `REPLAYGAIN_ALBUM_PEAK`) and
 * EBU R128 (`R128_TRACK_GAIN`, `R128_ALBUM_GAIN`) tags inside MP3/ID3v2, FLAC/OGG/Opus,
 * and M4A/MP4 local files.
 *
 * Reads only the first ~192 KB of metadata headers — never loads whole audio files into RAM
 * and never writes temporary files to disk.
 */
object LoudnessTagReader {

    private const val MAX_HEADER_SCAN_BYTES = 192 * 1024
    private const val REPLAYGAIN_REF_LUFS = -18.0f
    private const val R128_REF_LUFS = -23.0f

    fun readTags(context: Context, uriString: String): ParsedLoudnessTags? {
        if (uriString.isBlank()) return null
        val bytes = readHeaderBytes(context, uriString) ?: return null
        if (bytes.isEmpty()) return null
        return parseTagsFromBytes(bytes)
    }

    internal fun parseTagsFromBytes(bytes: ByteArray): ParsedLoudnessTags? {
        // Scan ASCII/UTF-8 text runs in metadata headers (covers ID3v2 TXXX, Vorbis/Opus comments, MP4 freeform atoms)
        val text = String(bytes, StandardCharsets.ISO_8859_1)

        var trackGainDb: Float? = null
        var albumGainDb: Float? = null
        var trackPeak: Float? = null
        var albumPeak: Float? = null
        var r128TrackQ78: Int? = null
        var r128AlbumQ78: Int? = null

        RG_TRACK_GAIN_REGEX.find(text)?.groupValues?.getOrNull(1)?.toFloatOrNull()?.let { trackGainDb = it }
        RG_ALBUM_GAIN_REGEX.find(text)?.groupValues?.getOrNull(1)?.toFloatOrNull()?.let { albumGainDb = it }
        RG_TRACK_PEAK_REGEX.find(text)?.groupValues?.getOrNull(1)?.toFloatOrNull()?.takeIf { it in 0.001f..4.0f }?.let { trackPeak = it }
        RG_ALBUM_PEAK_REGEX.find(text)?.groupValues?.getOrNull(1)?.toFloatOrNull()?.takeIf { it in 0.001f..4.0f }?.let { albumPeak = it }
        R128_TRACK_GAIN_REGEX.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { r128TrackQ78 = it }
        R128_ALBUM_GAIN_REGEX.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { r128AlbumQ78 = it }

        val trackLufs = when {
            r128TrackQ78 != null -> R128_REF_LUFS - (r128TrackQ78!! / 256.0f)
            trackGainDb != null -> REPLAYGAIN_REF_LUFS - trackGainDb!!
            else -> null
        }
        val albumLufs = when {
            r128AlbumQ78 != null -> R128_REF_LUFS - (r128AlbumQ78!! / 256.0f)
            albumGainDb != null -> REPLAYGAIN_REF_LUFS - albumGainDb!!
            else -> null
        }

        if (trackLufs == null && albumLufs == null) return null
        return ParsedLoudnessTags(
            trackLufs = trackLufs?.coerceIn(-60f, 0f),
            trackPeakLinear = trackPeak,
            albumLufs = albumLufs?.coerceIn(-60f, 0f),
            albumPeakLinear = albumPeak
        )
    }

    /**
     * Converts YouTube's `playerConfig.audioConfig.loudnessDb` (relative to -14 LUFS)
     * into an estimated integrated LUFS value.
     */
    fun fromYouTubeLoudnessDb(loudnessDb: Float?): Float? {
        if (loudnessDb == null || !loudnessDb.isFinite()) return null
        return (-14.0f + loudnessDb).coerceIn(-45.0f, 0.0f)
    }

    private fun readHeaderBytes(context: Context, uriString: String): ByteArray? {
        return runCatching {
            val stream: InputStream = when {
                uriString.startsWith("file://", ignoreCase = true) -> {
                    val path = Uri.parse(uriString).path ?: return null
                    File(path).inputStream()
                }
                uriString.startsWith("/") -> File(uriString).inputStream()
                else -> context.contentResolver.openInputStream(Uri.parse(uriString)) ?: return null
            }
            stream.use { input ->
                val buf = ByteArray(MAX_HEADER_SCAN_BYTES)
                var total = 0
                while (total < buf.size) {
                    val read = input.read(buf, total, buf.size - total)
                    if (read <= 0) break
                    total += read
                }
                if (total == buf.size) buf else buf.copyOf(total)
            }
        }.getOrNull()
    }

    // Matches "REPLAYGAIN_TRACK_GAIN\0-6.42 dB" or "REPLAYGAIN_TRACK_GAIN=-6.42 dB" (ID3v2, Vorbis, MP4)
    private val RG_TRACK_GAIN_REGEX = Regex(
        """REPLAYGAIN_TRACK_GAIN[\u0000=:\sdata]{1,12}([+-]?\d+(?:\.\d+)?)\s*(?:dB)?""",
        RegexOption.IGNORE_CASE
    )
    private val RG_ALBUM_GAIN_REGEX = Regex(
        """REPLAYGAIN_ALBUM_GAIN[\u0000=:\sdata]{1,12}([+-]?\d+(?:\.\d+)?)\s*(?:dB)?""",
        RegexOption.IGNORE_CASE
    )
    private val RG_TRACK_PEAK_REGEX = Regex(
        """REPLAYGAIN_TRACK_PEAK[\u0000=:\sdata]{1,12}(\d+(?:\.\d+)?)""",
        RegexOption.IGNORE_CASE
    )
    private val RG_ALBUM_PEAK_REGEX = Regex(
        """REPLAYGAIN_ALBUM_PEAK[\u0000=:\sdata]{1,12}(\d+(?:\.\d+)?)""",
        RegexOption.IGNORE_CASE
    )
    private val R128_TRACK_GAIN_REGEX = Regex(
        """R128_TRACK_GAIN[\u0000=:\s]{1,8}([+-]?\d+)""",
        RegexOption.IGNORE_CASE
    )
    private val R128_ALBUM_GAIN_REGEX = Regex(
        """R128_ALBUM_GAIN[\u0000=:\s]{1,8}([+-]?\d+)""",
        RegexOption.IGNORE_CASE
    )
}
