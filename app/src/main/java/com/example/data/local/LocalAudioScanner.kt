package com.example.data.local

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.example.audio.ShortSongFilter
import com.example.security.InputSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

class LocalAudioScanner(private val context: Context) {

    // In-memory cache of resolved durations keyed by "idOrUri|dateModified" to keep rescans fast.
    private val resolvedDurationCache = ConcurrentHashMap<String, Long>()

    suspend fun extractMetadata(uri: Uri): LocalFileEntity = withContext(Dispatchers.IO) {
        var displayName = "Audio File"
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) displayName = cursor.getString(idx) ?: displayName
            }
        }

        val baseName = displayName.substringBeforeLast('.').trim()
        val ext = displayName.substringAfterLast('.', "AUDIO").uppercase().take(5)

        var parsedArtist = ""
        var fallbackTitle = baseName
        if (" - " in baseName) {
            val parts = baseName.split(" - ", limit = 2)
            if (parts[0].isNotBlank() && parts[1].isNotBlank()) {
                parsedArtist = parts[0].trim()
                fallbackTitle = parts[1].trim()
            }
        }

        var title = fallbackTitle.ifBlank { "Audio File" }
        var artist = parsedArtist.ifBlank { "Local Artist" }
        var album = "Device Storage"
        var durationMs = 0L

        val retriever = MediaMetadataRetriever()
        runCatching {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.trim()?.takeIf { it.isNotBlank() }?.let { title = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.trim()?.takeIf { it.isNotBlank() }?.let { artist = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                ?.trim()?.takeIf { it.isNotBlank() }?.let { album = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.let { durationMs = it }
        }
        runCatching { retriever.release() }

        LocalFileEntity(
            uriString = uri.toString(),
            title = InputSanitizer.sanitizeText(title, maxLength = 140, fallback = "Audio File"),
            artist = InputSanitizer.sanitizeText(artist, maxLength = 120, fallback = "Local Artist"),
            album = InputSanitizer.sanitizeText(album, maxLength = 120, fallback = "Device Storage"),
            durationMs = durationMs.coerceAtLeast(0L),
            codecBadge = InputSanitizer.sanitizeText(ext, maxLength = 8, fallback = "AUDIO")
        )
    }

    /**
     * Resolves the real duration of [uri] using [MediaMetadataRetriever] on a background thread,
     * caching the result by `(idOrUri, dateModifiedSec)` so repeated scans are O(1).
     * Returns `0L` if the duration cannot be determined.
     */
    suspend fun resolveDurationCached(
        uri: Uri,
        cacheKeyId: String = uri.toString(),
        dateModifiedSec: Long = 0L
    ): Long = withContext(Dispatchers.IO) {
        val key = "$cacheKeyId|$dateModifiedSec"
        resolvedDurationCache[key]?.let { return@withContext it }

        var resolved = 0L
        val retriever = MediaMetadataRetriever()
        runCatching {
            retriever.setDataSource(context, uri)
            resolved = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.coerceAtLeast(0L)
                ?: 0L
        }
        runCatching { retriever.release() }

        if (resolved > 0L) {
            resolvedDurationCache[key] = resolved
        }
        resolved
    }

    /**
     * Queries `MediaStore.Audio.Media` for music tracks, excluding ringtones, notifications,
     * alarms, podcasts (API 29+), and voice recordings (API 31+) where supported.
     *
     * Tracks whose MediaStore duration is `0`, negative, or `null` are NOT silently dropped in
     * SQL — their real duration is resolved with [resolveDurationCached] before applying
     * [ShortSongFilter]. If duration still cannot be determined, the track is kept visible
     * and enforced at playback time (Layer 3).
     */
    suspend fun queryMediaStoreMusic(
        filterShortSongs: Boolean = true,
        minDurationMs: Long = ShortSongFilter.MIN_SONG_DURATION_MS
    ): List<LocalFileEntity> = withContext(Dispatchers.IO) {
        val projection = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.MIME_TYPE
        )

        val selectionParts = mutableListOf(
            "${MediaStore.Audio.Media.IS_MUSIC} != 0",
            "${MediaStore.Audio.Media.IS_RINGTONE} = 0",
            "${MediaStore.Audio.Media.IS_NOTIFICATION} = 0",
            "${MediaStore.Audio.Media.IS_ALARM} = 0"
        )
        val selectionArgs = mutableListOf<String>()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            selectionParts.add("${MediaStore.Audio.Media.IS_PODCAST} = 0")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            selectionParts.add("${MediaStore.Audio.Media.IS_RECORDING} = 0")
        }

        if (filterShortSongs) {
            // Keep null / 0 / negative durations in SQL so we can inspect them with MediaMetadataRetriever.
            selectionParts.add(
                "(${MediaStore.Audio.Media.DURATION} >= ? OR ${MediaStore.Audio.Media.DURATION} IS NULL OR ${MediaStore.Audio.Media.DURATION} <= 0)"
            )
            selectionArgs.add(minDurationMs.coerceAtLeast(1_000L).toString())
        }

        val results = mutableListOf<LocalFileEntity>()
        val selection = selectionParts.joinToString(" AND ")
        val argsArray = if (selectionArgs.isEmpty()) null else selectionArgs.toTypedArray()

        runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection.toTypedArray(),
                selection,
                argsArray,
                "${MediaStore.Audio.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val modCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val contentUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                    val dateMod = if (!cursor.isNull(modCol)) cursor.getLong(modCol) else 0L
                    var durationMs = if (!cursor.isNull(durCol)) cursor.getLong(durCol).coerceAtLeast(0L) else 0L

                    if (durationMs <= 0L) {
                        durationMs = resolveDurationCached(contentUri, id.toString(), dateMod)
                    }

                    if (!ShortSongFilter.isDurationAllowed(durationMs, filterShortSongs, minDurationMs)) {
                        continue
                    }

                    val title = cursor.getString(titleCol).orEmpty().ifBlank { "Audio File" }
                    val artist = cursor.getString(artistCol).orEmpty()
                        .takeUnless { it == "<unknown>" }
                        .orEmpty()
                        .ifBlank { "Local Artist" }
                    val album = cursor.getString(albumCol).orEmpty()
                        .takeUnless { it == "<unknown>" }
                        .orEmpty()
                        .ifBlank { "Device Storage" }
                    val mime = cursor.getString(mimeCol).orEmpty()
                    val badge = mime.substringAfter('/', "AUDIO").uppercase().take(5)

                    results.add(
                        LocalFileEntity(
                            uriString = contentUri.toString(),
                            title = InputSanitizer.sanitizeText(title, maxLength = 140, fallback = "Audio File"),
                            artist = InputSanitizer.sanitizeText(artist, maxLength = 120, fallback = "Local Artist"),
                            album = InputSanitizer.sanitizeText(album, maxLength = 120, fallback = "Device Storage"),
                            durationMs = durationMs,
                            codecBadge = InputSanitizer.sanitizeText(badge, maxLength = 8, fallback = "AUDIO")
                        )
                    )
                }
            }
        }
        results
    }
}
