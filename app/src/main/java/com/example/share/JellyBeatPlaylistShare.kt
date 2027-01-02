package com.example.share

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.model.Track
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.CRC32
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Single source of truth for offline JellyBeat playlist sharing (v1).
 *
 * Supports three fully offline, zero-server sharing methods:
 *  A) `.jellybeat` gzip-compressed JSON file (`application/x-jellybeat-playlist`)
 *  B) `JB1:` Base64URL + CRC32 copy-paste share code (auto-splits into `JB1:part i/N:...` when large)
 *  C) Offline QR code generated via ZXing (when track count <= [MAX_QR_TRACKS] and payload fits)
 *
 * Security: strict size, decompression-bomb, track-count, string-length, and control-character limits.
 * Never includes file paths, URIs, device info, or account identifiers.
 */
object JellyBeatPlaylistShare {
    const val FORMAT_ID = "jellybeat-playlist"
    const val SCHEMA_VERSION = 1
    const val FILE_EXTENSION = "jellybeat"
    const val MIME_TYPE = "application/x-jellybeat-playlist"
    const val CODE_PREFIX = "JB1:"
    const val LINK_DOMAIN = "jellybeat-38cf5.web.app"
    const val LINK_PATH = "/p"
    const val MAX_LINK_CHARS = 4_000

    // ---- Tunable Constants ----
    const val MAX_TRACKS = 5_000
    const val MAX_COMPRESSED_BYTES = 2 * 1024 * 1024       // 2 MB
    const val MAX_DECOMPRESSED_BYTES = 8 * 1024 * 1024     // 8 MB (decompression bomb guard)
    const val MAX_CODE_CHARS = 20_000                      // single chat-safe share code limit
    const val MAX_PART_PAYLOAD_CHARS = 18_000              // chunk size when splitting into parts
    const val MAX_QR_TRACKS = 50                           // reliable phone-to-phone QR scan limit
    const val MAX_QR_CHARS = 2_600                         // conservative QR v35-40 ECC-L capacity
    const val MAX_NAME_LEN = 120
    const val MAX_DESC_LEN = 400
    const val MAX_FIELD_LEN = 180

    private const val SHARED_CACHE_DIR = "shared_playlists"

    data class SharedTrack(
        val title: String,
        val artist: String,
        val album: String = "",
        val albumArtist: String = "",
        val durationMs: Long = 0L,
        val isrc: String? = null,
        val sourceId: String? = null
    )

    data class SharedPlaylistPayload(
        val format: String = FORMAT_ID,
        val version: Int = SCHEMA_VERSION,
        val name: String,
        val description: String = "",
        val createdAt: String = nowIso8601(),
        val sharedBy: String? = null,
        val tracks: List<SharedTrack>
    )

    sealed class DecodeResult {
        data class Success(val payload: SharedPlaylistPayload) : DecodeResult()
        data class PartReceived(
            val partIndex: Int,
            val totalParts: Int,
            val partId: String,
            val chunk: String
        ) : DecodeResult()
        data class Error(val message: String) : DecodeResult()
    }

    /** Builds a clean metadata-only payload from domain [Track] items. Never leaks paths/URIs. */
    fun buildPayload(
        name: String,
        description: String,
        tracks: List<Track>,
        includeSharerName: Boolean = false,
        sharerName: String? = null
    ): SharedPlaylistPayload {
        val cleanName = sanitizeText(name, MAX_NAME_LEN).ifBlank { "JellyBeat Playlist" }
        val cleanDesc = sanitizeText(description, MAX_DESC_LEN)
        val cleanSharer = if (includeSharerName && !sharerName.isNullOrBlank()) {
            sanitizeText(sharerName, 60).takeIf { it.isNotBlank() }
        } else {
            null
        }
        val cleanTracks = tracks
            .asSequence()
            .take(MAX_TRACKS)
            .mapNotNull { t ->
                val title = sanitizeText(t.title, MAX_FIELD_LEN)
                if (title.isBlank()) return@mapNotNull null
                val artist = sanitizeText(t.artist, MAX_FIELD_LEN)
                val album = sanitizeText(t.album, MAX_FIELD_LEN)
                val safeSourceId = t.youtubeVideoId()
                    .takeIf { it.isNotBlank() && !it.startsWith("http") && !it.contains('/') }
                    ?.let { sanitizeText(it, 64) }
                SharedTrack(
                    title = title,
                    artist = artist,
                    album = album,
                    albumArtist = "",
                    durationMs = t.durationMs.coerceAtLeast(0L),
                    isrc = null,
                    sourceId = safeSourceId
                )
            }
            .distinctBy {
                "${it.title.lowercase(Locale.ROOT)}|${it.artist.lowercase(Locale.ROOT)}|${it.durationMs / 1000L}"
            }
            .toList()

        return SharedPlaylistPayload(
            format = FORMAT_ID,
            version = SCHEMA_VERSION,
            name = cleanName,
            description = cleanDesc,
            createdAt = nowIso8601(),
            sharedBy = cleanSharer,
            tracks = cleanTracks
        )
    }

    // ------------------------------------------------------------------ A) File (.jellybeat)

    fun encodeToGzipBytes(payload: SharedPlaylistPayload): ByteArray {
        val json = toJsonObject(payload, compact = false).toString()
        return gzipCompress(json.toByteArray(StandardCharsets.UTF_8))
    }

    fun decodeFromInputStream(input: InputStream): DecodeResult {
        val compressed = readBytesLimited(input, MAX_COMPRESSED_BYTES)
            ?: return DecodeResult.Error("This .jellybeat file is too large (max ${MAX_COMPRESSED_BYTES / (1024 * 1024)} MB).")
        return decodeFromGzipBytes(compressed)
    }

    fun decodeFromGzipBytes(compressed: ByteArray): DecodeResult {
        if (compressed.isEmpty()) {
            return DecodeResult.Error("The playlist file is empty.")
        }
        if (compressed.size > MAX_COMPRESSED_BYTES) {
            return DecodeResult.Error("This .jellybeat file is too large.")
        }
        val raw = gunzipLimited(compressed, MAX_DECOMPRESSED_BYTES)
            ?: return DecodeResult.Error("Invalid or corrupted .jellybeat file.")
        val jsonStr = runCatching { String(raw, StandardCharsets.UTF_8) }.getOrNull()
            ?: return DecodeResult.Error("Could not read playlist text.")
        return parseJsonPayload(jsonStr, compact = false)
    }

    /** Writes a `.jellybeat` file to app cache and returns a `FileProvider` `ACTION_SEND` intent. */
    fun createShareFileIntent(context: Context, payload: SharedPlaylistPayload): Intent {
        val dir = File(context.cacheDir, SHARED_CACHE_DIR).apply { mkdirs() }
        val safeBase = payload.name
            .replace(Regex("""[^\p{L}\p{N}\-_ ]"""), "")
            .trim()
            .replace(Regex("""\s+"""), "_")
            .take(40)
            .ifBlank { "playlist" }
        val outFile = File(dir, "$safeBase.$FILE_EXTENSION")
        outFile.writeBytes(encodeToGzipBytes(payload))

        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outFile
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = MIME_TYPE
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, payload.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    // ------------------------------------------------------------------ B) Share Code (JB1:...)

    /** Encodes [payload] into a single `JB1:<crc8hex>:<base64url>` share code. */
    fun encodeToShareCode(payload: SharedPlaylistPayload): String {
        val compactJson = toJsonObject(payload, compact = true).toString()
        val gz = gzipCompress(compactJson.toByteArray(StandardCharsets.UTF_8))
        val b64 = Base64.getUrlEncoder().withoutPadding().encodeToString(gz)
        val crc = crc32Hex(b64)
        return "$CODE_PREFIX$crc:$b64"
    }

    /**
     * Encodes [payload] into one code if it fits within [MAX_CODE_CHARS], or splits into
     * `JB1:part i/N:<id>:<chunk>` strings for multi-part chat sharing without silent truncation.
     */
    fun encodeToShareCodeParts(payload: SharedPlaylistPayload): List<String> {
        val single = encodeToShareCode(payload)
        if (single.length <= MAX_CODE_CHARS) return listOf(single)

        val body = single.removePrefix(CODE_PREFIX) // "<crc>:<b64>"
        val partId = crc32Hex(body).take(4)
        val chunks = body.chunked(MAX_PART_PAYLOAD_CHARS)
        val total = chunks.size
        return chunks.mapIndexed { idx, chunk ->
            "${CODE_PREFIX}part ${idx + 1}/$total:$partId:$chunk"
        }
    }

    fun formatShareTextMessage(payload: SharedPlaylistPayload, code: String): String {
        val count = payload.tracks.size
        val header = "JellyBeat playlist: ${payload.name} ($count song${if (count == 1) "" else "s"}). " +
            "Copy the code below and paste it in JellyBeat > Import playlist."
        return "$header\n$code"
    }

    // ------------------------------------------------------------------ D) Tap-to-open Share Link (https://<LINK_DOMAIN>/p#<payload>)

    /**
     * Builds a tap-to-open `https://<LINK_DOMAIN>/p#<crc8>:<base64url>` link reusing the exact
     * same compact JSON + gzip + Base64URL + CRC32 format as `JB1:` share codes.
     * The payload stays in the URL fragment (`#`) so it is never sent to any server.
     * Returns `null` if the resulting URL exceeds [MAX_LINK_CHARS].
     */
    fun encodeToShareLink(
        payload: SharedPlaylistPayload,
        domain: String = LINK_DOMAIN
    ): String? {
        val codeBody = encodeToShareCode(payload).removePrefix(CODE_PREFIX)
        val url = "https://$domain$LINK_PATH#$codeBody"
        return if (url.length <= MAX_LINK_CHARS) url else null
    }

    fun canEncodeAsLink(payload: SharedPlaylistPayload): Boolean =
        encodeToShareLink(payload) != null

    fun formatShareLinkMessage(payload: SharedPlaylistPayload, link: String): String {
        val count = payload.tracks.size
        return "Open this JellyBeat playlist (${payload.name}, $count song${if (count == 1) "" else "s"}):\n$link"
    }

    /**
     * Decodes a full share link (`https://.../p#<payload>`) or URI string using the exact same
     * checksum, size, decompression-bomb, and schema-version guards as share codes.
     */
    fun decodeShareLink(linkOrText: String): DecodeResult {
        val normalized = linkOrText.replace(Regex("""[\r\n\t]+"""), " ").trim()
        val match = Regex("""/p#([A-Fa-f0-9]{8}:[A-Za-z0-9\-_]+)""").find(normalized)
            ?: return DecodeResult.Error("Invalid or incomplete JellyBeat playlist link.")
        val body = match.groupValues[1]
        if (body.length > MAX_CODE_CHARS) {
            return DecodeResult.Error("Playlist link payload is too large.")
        }
        return decodeShareCode("$CODE_PREFIX$body")
    }

    /**
     * Extracts and decodes a `JB1:` code OR a full `/p#<payload>` link from arbitrary pasted text
     * (tolerating headers, extra whitespace, or line breaks). Verifies CRC32 checksum before decompressing.
     */
    fun decodeShareCode(pastedText: String): DecodeResult {
        val normalized = pastedText.replace(Regex("""[\r\n\t]+"""), " ").trim()

        // Also accept a full pasted share link (e.g. https://<LINK_DOMAIN>/p#<crc8>:<b64>)
        if (normalized.indexOf(CODE_PREFIX) < 0) {
            val linkMatch = Regex("""/p#([A-Za-f0-9]{8}:[A-Za-z0-9\-_]+)""").find(normalized)
            if (linkMatch != null) {
                val body = linkMatch.groupValues[1]
                return decodeShareCode("$CODE_PREFIX$body")
            }
            return DecodeResult.Error("No JellyBeat share code (JB1:) or playlist link found in the text.")
        }
        val startIdx = normalized.indexOf(CODE_PREFIX)
        val tail = normalized.substring(startIdx)

        // Multi-part code: JB1:part i/N:<id>:<chunk>
        val partMatch = Regex("""^JB1:part\s+(\d+)/(\d+):([A-Fa-f0-9]{4}):([A-Za-z0-9\-_=:]+)""").find(tail)
        if (partMatch != null) {
            val idx = partMatch.groupValues[1].toIntOrNull() ?: return DecodeResult.Error("Invalid part number.")
            val total = partMatch.groupValues[2].toIntOrNull() ?: return DecodeResult.Error("Invalid part count.")
            val partId = partMatch.groupValues[3]
            val chunk = partMatch.groupValues[4]
            if (idx !in 1..total || total > 100) {
                return DecodeResult.Error("Invalid multi-part share code header.")
            }
            return DecodeResult.PartReceived(idx, total, partId, chunk)
        }

        // Single code: JB1:<crc8>:<base64url>
        val singleMatch = Regex("""^JB1:([A-Fa-f0-9]{8}):([A-Za-z0-9\-_]+)""").find(tail)
            ?: return DecodeResult.Error("Share code looks incomplete or corrupted.")
        val expectedCrc = singleMatch.groupValues[1].lowercase(Locale.ROOT)
        val b64 = singleMatch.groupValues[2]
        val actualCrc = crc32Hex(b64)
        if (expectedCrc != actualCrc) {
            return DecodeResult.Error("Checksum mismatch — the share code is incomplete or was modified.")
        }

        val compressed = runCatching { Base64.getUrlDecoder().decode(b64) }.getOrNull()
            ?: return DecodeResult.Error("Invalid Base64 data in share code.")
        val raw = gunzipLimited(compressed, MAX_DECOMPRESSED_BYTES)
            ?: return DecodeResult.Error("Could not decompress share code (corrupted or too large).")
        val jsonStr = runCatching { String(raw, StandardCharsets.UTF_8) }.getOrNull()
            ?: return DecodeResult.Error("Could not read share code text.")
        return parseJsonPayload(jsonStr, compact = true)
    }

    /** Combines collected multi-part chunks (`1..totalParts`) and decodes the full playlist. */
    fun combineAndDecodeParts(parts: Map<Int, String>, totalParts: Int): DecodeResult {
        if (parts.size < totalParts) {
            return DecodeResult.Error("Waiting for remaining parts (${parts.size}/$totalParts).")
        }
        val combinedBody = buildString {
            for (i in 1..totalParts) {
                append(parts[i] ?: return DecodeResult.Error("Missing part $i of $totalParts."))
            }
        }
        return decodeShareCode("$CODE_PREFIX$combinedBody")
    }

    // ------------------------------------------------------------------ C) QR Code (ZXing offline)

    fun canEncodeAsQr(payload: SharedPlaylistPayload): Boolean {
        if (payload.tracks.size > MAX_QR_TRACKS) return false
        return encodeToShareCode(payload).length <= MAX_QR_CHARS
    }

    fun encodeToCompactGzipBytes(payload: SharedPlaylistPayload): ByteArray {
        val json = toJsonObject(payload, compact = true).toString()
        return gzipCompress(json.toByteArray(StandardCharsets.UTF_8))
    }

    fun decodeCompactGzipBytes(compressed: ByteArray): DecodeResult {
        val raw = gunzipLimited(compressed, MAX_DECOMPRESSED_BYTES)
            ?: return DecodeResult.Error("Could not decompress playlist payload (corrupted or too large).")
        val jsonStr = runCatching { String(raw, StandardCharsets.UTF_8) }.getOrNull()
            ?: return DecodeResult.Error("Could not read playlist text.")
        return parseJsonPayload(jsonStr, compact = true)
    }

    fun generateQrBitmap(content: String, sizePx: Int = 720): Bitmap? {
        if (content.isBlank() || content.length > MAX_QR_CHARS + 64) return null
        return runCatching {
            val ecc = if (content.length <= 160) ErrorCorrectionLevel.M else ErrorCorrectionLevel.L
            val hints = mapOf(
                EncodeHintType.ERROR_CORRECTION to ecc,
                EncodeHintType.MARGIN to 2,
                EncodeHintType.CHARACTER_SET to "UTF-8"
            )
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val pixels = IntArray(sizePx * sizePx)
            for (y in 0 until sizePx) {
                val rowOffset = y * sizePx
                for (x in 0 until sizePx) {
                    pixels[rowOffset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
                }
            }
            Bitmap.createBitmap(pixels, sizePx, sizePx, Bitmap.Config.ARGB_8888)
        }.getOrNull()
    }

    // ------------------------------------------------------------------ JSON & Safety Helpers

    private fun toJsonObject(payload: SharedPlaylistPayload, compact: Boolean): JSONObject {
        val obj = JSONObject()
        if (compact) {
            obj.put("f", payload.format)
            obj.put("v", payload.version)
            obj.put("n", payload.name)
            if (payload.description.isNotBlank()) obj.put("d", payload.description)
            obj.put("c", payload.createdAt)
            if (!payload.sharedBy.isNullOrBlank()) obj.put("b", payload.sharedBy)
            val arr = JSONArray()
            payload.tracks.forEach { t ->
                val to = JSONObject()
                to.put("t", t.title)
                if (t.artist.isNotBlank()) to.put("a", t.artist)
                if (t.album.isNotBlank()) to.put("al", t.album)
                if (t.albumArtist.isNotBlank()) to.put("aa", t.albumArtist)
                if (t.durationMs > 0L) to.put("du", t.durationMs)
                if (!t.isrc.isNullOrBlank()) to.put("is", t.isrc)
                if (!t.sourceId.isNullOrBlank()) to.put("s", t.sourceId)
                arr.put(to)
            }
            obj.put("tr", arr)
        } else {
            obj.put("format", payload.format)
            obj.put("version", payload.version)
            obj.put("name", payload.name)
            obj.put("description", payload.description)
            obj.put("createdAt", payload.createdAt)
            if (!payload.sharedBy.isNullOrBlank()) obj.put("sharedBy", payload.sharedBy)
            val arr = JSONArray()
            payload.tracks.forEach { t ->
                val to = JSONObject()
                to.put("title", t.title)
                to.put("artist", t.artist)
                to.put("album", t.album)
                to.put("albumArtist", t.albumArtist)
                to.put("durationMs", t.durationMs)
                if (!t.isrc.isNullOrBlank()) to.put("isrc", t.isrc)
                if (!t.sourceId.isNullOrBlank()) to.put("sourceId", t.sourceId)
                arr.put(to)
            }
            obj.put("tracks", arr)
        }
        return obj
    }

    private fun parseJsonPayload(jsonStr: String, compact: Boolean): DecodeResult {
        val obj = runCatching { JSONObject(jsonStr) }.getOrNull()
            ?: return DecodeResult.Error("Invalid playlist JSON format.")

        val format = if (compact) obj.optString("f", "") else obj.optString("format", "")
        if (format != FORMAT_ID) {
            return DecodeResult.Error("This is not a valid JellyBeat playlist.")
        }

        val version = if (compact) obj.optInt("v", -1) else obj.optInt("version", -1)
        if (version > SCHEMA_VERSION) {
            return DecodeResult.Error("Please update JellyBeat to open this playlist.")
        }
        if (version < 1) {
            return DecodeResult.Error("Unsupported playlist version.")
        }

        val name = sanitizeText(
            if (compact) obj.optString("n", "") else obj.optString("name", ""),
            MAX_NAME_LEN
        ).ifBlank { "Imported Playlist" }
        val description = sanitizeText(
            if (compact) obj.optString("d", "") else obj.optString("description", ""),
            MAX_DESC_LEN
        )
        val createdAt = sanitizeText(
            if (compact) obj.optString("c", "") else obj.optString("createdAt", ""),
            40
        ).ifBlank { nowIso8601() }
        val sharedBy = sanitizeText(
            if (compact) obj.optString("b", "") else obj.optString("sharedBy", ""),
            60
        ).takeIf { it.isNotBlank() }

        val arr = (if (compact) obj.optJSONArray("tr") else obj.optJSONArray("tracks"))
            ?: return DecodeResult.Error("Playlist contains no tracks list.")
        if (arr.length() > MAX_TRACKS) {
            return DecodeResult.Error("Playlist exceeds maximum allowed size ($MAX_TRACKS tracks).")
        }

        val tracks = ArrayList<SharedTrack>(arr.length())
        for (i in 0 until arr.length()) {
            val tObj = arr.optJSONObject(i) ?: continue
            val title = sanitizeText(
                if (compact) tObj.optString("t", "") else tObj.optString("title", ""),
                MAX_FIELD_LEN
            )
            if (title.isBlank()) continue
            val artist = sanitizeText(
                if (compact) tObj.optString("a", "") else tObj.optString("artist", ""),
                MAX_FIELD_LEN
            )
            val album = sanitizeText(
                if (compact) tObj.optString("al", "") else tObj.optString("album", ""),
                MAX_FIELD_LEN
            )
            val albumArtist = sanitizeText(
                if (compact) tObj.optString("aa", "") else tObj.optString("albumArtist", ""),
                MAX_FIELD_LEN
            )
            val durationMs = (if (compact) tObj.optLong("du", 0L) else tObj.optLong("durationMs", 0L))
                .coerceAtLeast(0L)
            val isrc = sanitizeText(
                if (compact) tObj.optString("is", "") else tObj.optString("isrc", ""),
                32
            ).takeIf { it.isNotBlank() }
            val sourceId = sanitizeText(
                if (compact) tObj.optString("s", "") else tObj.optString("sourceId", ""),
                64
            ).takeIf { it.isNotBlank() && !it.startsWith("http") && !it.contains('/') }

            tracks.add(
                SharedTrack(
                    title = title,
                    artist = artist,
                    album = album,
                    albumArtist = albumArtist,
                    durationMs = durationMs,
                    isrc = isrc,
                    sourceId = sourceId
                )
            )
        }

        return DecodeResult.Success(
            SharedPlaylistPayload(
                format = FORMAT_ID,
                version = version,
                name = name,
                description = description,
                createdAt = createdAt,
                sharedBy = sharedBy,
                tracks = tracks
            )
        )
    }

    /** Strips ASCII/Unicode control characters while preserving all non-Latin scripts & emoji. */
    fun sanitizeText(raw: String, maxLen: Int): String {
        val sb = StringBuilder(raw.length.coerceAtMost(maxLen))
        var i = 0
        while (i < raw.length && sb.length < maxLen) {
            val cp = raw.codePointAt(i)
            val charCount = Character.charCount(cp)
            val isControl = Character.isISOControl(cp) && cp != ' '.code
            if (!isControl) {
                sb.appendCodePoint(cp)
            }
            i += charCount
        }
        return sb.toString().replace(Regex("""\s+"""), " ").trim()
    }

    private fun gzipCompress(raw: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { it.write(raw) }
        return bos.toByteArray()
    }

    private fun gunzipLimited(compressed: ByteArray, maxBytes: Int): ByteArray? {
        return runCatching {
            GZIPInputStream(ByteArrayInputStream(compressed)).use { gis ->
                readBytesLimited(gis, maxBytes)
            }
        }.getOrNull()
    }

    private fun readBytesLimited(input: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun crc32Hex(text: String): String {
        val crc = CRC32()
        crc.update(text.toByteArray(StandardCharsets.UTF_8))
        return String.format(Locale.US, "%08x", crc.value)
    }

    private fun nowIso8601(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date())
    }
}
