package com.example.data.local

import android.content.Context
import com.example.data.repository.SuggestedPlaylist
import com.example.model.LanguageSource
import com.example.model.Track
import com.example.model.TrackLanguage
import com.example.model.TrackSource
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Calendar
import java.util.Locale

enum class PlaylistRefreshCadence {
    DAILY,
    WEEKLY
}

data class CachedAutoPlaylist(
    val playlist: SuggestedPlaylist,
    val cadence: PlaylistRefreshCadence,
    val periodKey: String,
    val generatedAtMs: Long
)

/**
 * Upgrade-safe atomic JSON cache for auto-generated playlists.
 *
 * Keeps playlists stable between refreshes (daily for daily/mood/time/language mixes,
 * weekly for Discover Weekly) and provides instant offline startup without requiring network calls.
 */
class GeneratedPlaylistCacheStore(context: Context) {

    private val file = File(context.applicationContext.filesDir, "generated_playlists_cache.json")
    private val lock = Any()

    fun loadAll(): Map<String, CachedAutoPlaylist> = synchronized(lock) {
        readLocked()
    }

    fun saveAll(entries: List<CachedAutoPlaylist>) = synchronized(lock) {
        val map = LinkedHashMap<String, CachedAutoPlaylist>()
        entries.forEach { map[it.playlist.id] = it }
        writeLocked(map)
    }

    fun upsert(entry: CachedAutoPlaylist) = synchronized(lock) {
        val current = readLocked().toMutableMap()
        current[entry.playlist.id] = entry
        writeLocked(current)
    }

    fun clear() = synchronized(lock) {
        runCatching { if (file.exists()) file.delete() }
    }

    private fun readLocked(): Map<String, CachedAutoPlaylist> {
        if (!file.exists()) return emptyMap()
        return runCatching {
            val text = file.readText()
            if (text.isBlank()) return emptyMap()
            val arr = JSONArray(text)
            val out = LinkedHashMap<String, CachedAutoPlaylist>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").trim()
                val title = obj.optString("title", "").trim()
                if (id.isEmpty() || title.isEmpty()) continue

                val cadence = runCatching {
                    PlaylistRefreshCadence.valueOf(obj.optString("cadence", PlaylistRefreshCadence.DAILY.name))
                }.getOrDefault(PlaylistRefreshCadence.DAILY)
                val periodKey = obj.optString("periodKey", "")
                val generatedAt = obj.optLong("generatedAt", 0L)
                val reqLangRaw = obj.optString("requiredLanguage", "").trim()
                val reqLang = reqLangRaw.takeIf { it.isNotEmpty() }?.let { TrackLanguage.fromCode(it) }

                val tracksArr = obj.optJSONArray("tracks") ?: JSONArray()
                val tracks = buildList(tracksArr.length()) {
                    for (j in 0 until tracksArr.length()) {
                        val tObj = tracksArr.optJSONObject(j) ?: continue
                        val tId = tObj.optString("id", "").trim()
                        val tTitle = tObj.optString("title", "").trim()
                        if (tId.isEmpty() || tTitle.isEmpty()) continue
                        add(
                            Track(
                                id = tId,
                                title = tTitle,
                                artist = tObj.optString("artist", "Unknown Artist"),
                                album = tObj.optString("album", ""),
                                artworkUrl = tObj.optString("artworkUrl", ""),
                                audioUrl = tObj.optString("audioUrl", ""),
                                pipedVideoId = tObj.optString("pipedVideoId", ""),
                                durationMs = tObj.optLong("durationMs", 0L),
                                source = runCatching {
                                    TrackSource.valueOf(tObj.optString("source", TrackSource.MUSIC_CATALOG.name))
                                }.getOrDefault(TrackSource.MUSIC_CATALOG),
                                genre = tObj.optString("genre", ""),
                                codecBadge = tObj.optString("codecBadge", "M4A"),
                                bitrateKbps = tObj.optInt("bitrateKbps", 256),
                                isExplicit = tObj.optBoolean("isExplicit", false),
                                releaseYear = tObj.optString("releaseYear", ""),
                                language = TrackLanguage.fromCode(tObj.optString("language", "unknown")),
                                languageConfidence = tObj.optDouble("languageConfidence", 0.0).toFloat(),
                                languageSource = LanguageSource.fromName(tObj.optString("languageSource", "NONE"))
                            )
                        )
                    }
                }
                if (tracks.isEmpty()) continue

                val playlist = SuggestedPlaylist(
                    id = id,
                    title = title,
                    subtitle = obj.optString("subtitle", ""),
                    categoryTag = obj.optString("categoryTag", "FOR YOU"),
                    tracks = tracks,
                    requiredLanguage = reqLang
                )
                out[id] = CachedAutoPlaylist(
                    playlist = playlist,
                    cadence = cadence,
                    periodKey = periodKey,
                    generatedAtMs = generatedAt
                )
            }
            out
        }.getOrDefault(emptyMap())
    }

    private fun writeLocked(map: Map<String, CachedAutoPlaylist>) {
        runCatching {
            val arr = JSONArray()
            map.values.forEach { entry ->
                val pl = entry.playlist
                val tracksArr = JSONArray()
                pl.tracks.forEach { t ->
                    tracksArr.put(
                        JSONObject().apply {
                            put("id", t.id)
                            put("title", t.title)
                            put("artist", t.artist)
                            put("album", t.album)
                            put("artworkUrl", t.artworkUrl)
                            put("audioUrl", t.audioUrl)
                            put("pipedVideoId", t.pipedVideoId)
                            put("durationMs", t.durationMs)
                            put("source", t.source.name)
                            put("genre", t.genre)
                            put("codecBadge", t.codecBadge)
                            put("bitrateKbps", t.bitrateKbps)
                            put("isExplicit", t.isExplicit)
                            put("releaseYear", t.releaseYear)
                            put("language", t.language.code)
                            put("languageConfidence", t.languageConfidence.toDouble())
                            put("languageSource", t.languageSource.name)
                        }
                    )
                }
                arr.put(
                    JSONObject().apply {
                        put("id", pl.id)
                        put("title", pl.title)
                        put("subtitle", pl.subtitle)
                        put("categoryTag", pl.categoryTag)
                        if (pl.requiredLanguage != null) put("requiredLanguage", pl.requiredLanguage.code)
                        put("cadence", entry.cadence.name)
                        put("periodKey", entry.periodKey)
                        put("generatedAt", entry.generatedAtMs)
                        put("tracks", tracksArr)
                    }
                )
            }
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(file)) {
                file.writeText(arr.toString())
                tmp.delete()
            }
        }
    }

    companion object {
        fun dailyPeriodKey(nowMs: Long = System.currentTimeMillis()): String {
            val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
            return String.format(
                Locale.US,
                "%04d-%02d-%02d",
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH) + 1,
                cal.get(Calendar.DAY_OF_MONTH)
            )
        }

        fun weeklyPeriodKey(nowMs: Long = System.currentTimeMillis()): String {
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMs
                firstDayOfWeek = Calendar.MONDAY
                minimalDaysInFirstWeek = 4
            }
            return String.format(
                Locale.US,
                "%04d-W%02d",
                cal.get(Calendar.YEAR),
                cal.get(Calendar.WEEK_OF_YEAR)
            )
        }

        fun currentPeriodKey(cadence: PlaylistRefreshCadence, nowMs: Long = System.currentTimeMillis()): String =
            when (cadence) {
                PlaylistRefreshCadence.DAILY -> dailyPeriodKey(nowMs)
                PlaylistRefreshCadence.WEEKLY -> weeklyPeriodKey(nowMs)
            }
    }
}
