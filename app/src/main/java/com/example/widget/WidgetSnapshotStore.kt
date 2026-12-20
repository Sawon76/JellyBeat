package com.example.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.FileOutputStream

/**
 * Lightweight persisted snapshot of the last rendered widget state (SharedPreferences +
 * one small cached JPEG file `widget_last_art.jpg` <= 384px, ~25 KB).
 *
 * Allows AppWidgetProvider.onUpdate / BOOT_COMPLETED / MY_PACKAGE_REPLACED to render the exact
 * last song, artwork, and working PendingIntents synchronously (< 10 ms) even when the app
 * process is dead or after a device reboot — eliminating the black/blank widget bug.
 */
data class PersistedWidgetSnapshot(
    val title: String = "Nothing playing",
    val artist: String = "Tap to open JellyBeat",
    val artworkUrl: String = "",
    val isPlaying: Boolean = false,
    val isLiked: Boolean = false,
    val shuffleEnabled: Boolean = false,
    val repeatModeName: String = "OFF",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val outputLabel: String = "This phone",
    val outputIsBluetooth: Boolean = false,
    val totalUpcomingCount: Int = 0,
    val upNextTitles: List<String> = emptyList(),
    val upNextArtists: List<String> = emptyList(),
    val upNextArtUrls: List<String> = emptyList(),
    val upNextIndices: List<Int> = emptyList(),
    val quickPickTitles: List<String> = emptyList(),
    val quickPickIds: List<String> = emptyList(),
    val quickPickArtUrls: List<String> = emptyList(),
    val lyricPrev: String = "",
    val lyricCurrent: String = "",
    val lyricNext: String = ""
) {
    val upNextLabels: List<String>
        get() = upNextTitles.mapIndexed { idx, t ->
            val a = upNextArtists.getOrNull(idx).orEmpty()
            if (a.isNotBlank()) "$t · $a" else t
        }
}

object WidgetSnapshotStore {
    private const val PREFS = "jellybeat_widget_snapshot"
    private const val ART_FILE_NAME = "widget_last_art.jpg"
    private const val KEY_TITLE = "title"
    private const val KEY_ARTIST = "artist"
    private const val KEY_ART_URL = "artwork_url"
    private const val KEY_IS_PLAYING = "is_playing"
    private const val KEY_IS_LIKED = "is_liked"
    private const val KEY_SHUFFLE = "shuffle"
    private const val KEY_REPEAT = "repeat"
    private const val KEY_POS_MS = "pos_ms"
    private const val KEY_DUR_MS = "dur_ms"
    private const val KEY_OUT_LABEL = "out_label"
    private const val KEY_OUT_BT = "out_bt"
    private const val KEY_UP_NEXT_TOTAL = "up_next_total"
    private const val KEY_UP_NEXT_TITLES = "up_next_titles"
    private const val KEY_UP_NEXT_ARTISTS = "up_next_artists"
    private const val KEY_UP_NEXT_ARTS = "up_next_arts"
    private const val KEY_UP_NEXT_INDICES = "up_next_indices"
    private const val KEY_QP_TITLES = "qp_titles"
    private const val KEY_QP_IDS = "qp_ids"
    private const val KEY_QP_ARTS = "qp_arts"
    private const val KEY_LYRIC_PREV = "lyric_prev"
    private const val KEY_LYRIC_CUR = "lyric_cur"
    private const val KEY_LYRIC_NEXT = "lyric_next"
    private const val KEY_ART_CACHED_URL = "art_cached_url"
    private const val SEP = "\u001F"

    fun save(context: Context, snapshot: PersistedWidgetSnapshot) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_TITLE, snapshot.title)
            .putString(KEY_ARTIST, snapshot.artist)
            .putString(KEY_ART_URL, snapshot.artworkUrl)
            .putBoolean(KEY_IS_PLAYING, snapshot.isPlaying)
            .putBoolean(KEY_IS_LIKED, snapshot.isLiked)
            .putBoolean(KEY_SHUFFLE, snapshot.shuffleEnabled)
            .putString(KEY_REPEAT, snapshot.repeatModeName)
            .putLong(KEY_POS_MS, snapshot.positionMs.coerceAtLeast(0L))
            .putLong(KEY_DUR_MS, snapshot.durationMs.coerceAtLeast(0L))
            .putString(KEY_OUT_LABEL, snapshot.outputLabel)
            .putBoolean(KEY_OUT_BT, snapshot.outputIsBluetooth)
            .putInt(KEY_UP_NEXT_TOTAL, snapshot.totalUpcomingCount.coerceAtLeast(0))
            .putString(KEY_UP_NEXT_TITLES, snapshot.upNextTitles.joinToString(SEP))
            .putString(KEY_UP_NEXT_ARTISTS, snapshot.upNextArtists.joinToString(SEP))
            .putString(KEY_UP_NEXT_ARTS, snapshot.upNextArtUrls.joinToString(SEP))
            .putString(KEY_UP_NEXT_INDICES, snapshot.upNextIndices.joinToString(","))
            .putString(KEY_QP_TITLES, snapshot.quickPickTitles.joinToString(SEP))
            .putString(KEY_QP_IDS, snapshot.quickPickIds.joinToString(SEP))
            .putString(KEY_QP_ARTS, snapshot.quickPickArtUrls.joinToString(SEP))
            .putString(KEY_LYRIC_PREV, snapshot.lyricPrev)
            .putString(KEY_LYRIC_CUR, snapshot.lyricCurrent)
            .putString(KEY_LYRIC_NEXT, snapshot.lyricNext)
            .apply()
    }

    fun load(context: Context): PersistedWidgetSnapshot {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        fun splitList(key: String): List<String> {
            val raw = prefs.getString(key, "").orEmpty()
            return if (raw.isBlank()) emptyList() else raw.split(SEP)
        }
        val indicesRaw = prefs.getString(KEY_UP_NEXT_INDICES, "").orEmpty()
        val indices = if (indicesRaw.isBlank()) emptyList() else indicesRaw.split(",").mapNotNull { it.toIntOrNull() }
        return PersistedWidgetSnapshot(
            title = prefs.getString(KEY_TITLE, "Nothing playing").orEmpty().ifBlank { "Nothing playing" },
            artist = prefs.getString(KEY_ARTIST, "Tap to open JellyBeat").orEmpty().ifBlank { "Tap to open JellyBeat" },
            artworkUrl = prefs.getString(KEY_ART_URL, "").orEmpty(),
            isPlaying = prefs.getBoolean(KEY_IS_PLAYING, false),
            isLiked = prefs.getBoolean(KEY_IS_LIKED, false),
            shuffleEnabled = prefs.getBoolean(KEY_SHUFFLE, false),
            repeatModeName = prefs.getString(KEY_REPEAT, "OFF").orEmpty().ifBlank { "OFF" },
            positionMs = prefs.getLong(KEY_POS_MS, 0L).coerceAtLeast(0L),
            durationMs = prefs.getLong(KEY_DUR_MS, 0L).coerceAtLeast(0L),
            outputLabel = prefs.getString(KEY_OUT_LABEL, "This phone").orEmpty().ifBlank { "This phone" },
            outputIsBluetooth = prefs.getBoolean(KEY_OUT_BT, false),
            totalUpcomingCount = prefs.getInt(KEY_UP_NEXT_TOTAL, 0),
            upNextTitles = splitList(KEY_UP_NEXT_TITLES),
            upNextArtists = splitList(KEY_UP_NEXT_ARTISTS),
            upNextArtUrls = splitList(KEY_UP_NEXT_ARTS),
            upNextIndices = indices,
            quickPickTitles = splitList(KEY_QP_TITLES),
            quickPickIds = splitList(KEY_QP_IDS),
            quickPickArtUrls = splitList(KEY_QP_ARTS),
            lyricPrev = prefs.getString(KEY_LYRIC_PREV, "").orEmpty(),
            lyricCurrent = prefs.getString(KEY_LYRIC_CUR, "").orEmpty(),
            lyricNext = prefs.getString(KEY_LYRIC_NEXT, "").orEmpty()
        )
    }

    /**
     * Caches a compact JPEG thumbnail (<= 384px, ~20-35 KB) on disk whenever the track's artwork changes
     * so cold-start / reboot widget redraws never need network access.
     */
    fun saveCachedArtBitmap(context: Context, artworkUrl: String, bitmap: Bitmap?) {
        if (artworkUrl.isBlank() || bitmap == null || bitmap.isRecycled) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val artFile = File(context.applicationContext.filesDir, ART_FILE_NAME)
        if (prefs.getString(KEY_ART_CACHED_URL, "") == artworkUrl && artFile.exists() && artFile.length() > 0L) {
            return
        }
        runCatching {
            val tmp = File(context.applicationContext.filesDir, "$ART_FILE_NAME.tmp")
            FileOutputStream(tmp).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
            }
            if (!tmp.renameTo(artFile)) {
                tmp.copyTo(artFile, overwrite = true)
                tmp.delete()
            }
            prefs.edit().putString(KEY_ART_CACHED_URL, artworkUrl).apply()
        }
    }

    fun loadCachedArtBitmap(context: Context): Bitmap? {
        val artFile = File(context.applicationContext.filesDir, ART_FILE_NAME)
        if (!artFile.exists() || artFile.length() <= 0L) return null
        return runCatching {
            val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
            BitmapFactory.decodeFile(artFile.absolutePath, opts)
        }.getOrNull()
    }
}
