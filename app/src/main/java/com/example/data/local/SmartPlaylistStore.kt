package com.example.data.local

import android.content.Context
import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class SmartTimeWindow(val label: String, val days: Int?) {
    ALL_TIME("All time", null),
    LAST_6_MONTHS("Last 6 months", 180),
    LAST_30_DAYS("Last 30 days", 30)
}

enum class SmartPlaylistSize(val label: String, val limit: Int?) {
    TOP_10("Top 10", 10),
    TOP_25("Top 25", 25),
    TOP_50("Top 50", 50),
    ALL("All", null)
}

@Immutable
data class SmartPlaylistConfig(
    val playlistId: Long,
    val selectedArtists: List<String>,
    val timeWindow: SmartTimeWindow = SmartTimeWindow.ALL_TIME,
    val sizeOption: SmartPlaylistSize = SmartPlaylistSize.TOP_25,
    val includeSimilarArtists: Boolean = false,
    val includeFeatured: Boolean = true,
    val keepUpdated: Boolean = true,
    val pinnedPositions: Map<String, Int> = emptyMap(),
    val trackPlayCounts: Map<String, Int> = emptyMap(),
    val suggestedTrackIds: Set<String> = emptySet(),
    val lastRefreshedAtMs: Long = System.currentTimeMillis()
)

/**
 * Upgrade-safe JSON store for Smart Playlist metadata (linked by Room `playlistId`)
 * so Room database schemas remain untouched across app updates.
 */
class SmartPlaylistStore(context: Context) {
    private val file = File(context.applicationContext.filesDir, "smart_playlists_meta.json")
    private val lock = Any()

    fun getAll(): Map<Long, SmartPlaylistConfig> = synchronized(lock) {
        readAllLocked()
    }

    fun get(playlistId: Long): SmartPlaylistConfig? = synchronized(lock) {
        readAllLocked()[playlistId]
    }

    fun save(config: SmartPlaylistConfig) {
        synchronized(lock) {
            val all = readAllLocked().toMutableMap()
            all[config.playlistId] = config
            writeAllLocked(all)
        }
    }

    fun delete(playlistId: Long) {
        synchronized(lock) {
            val all = readAllLocked().toMutableMap()
            if (all.remove(playlistId) != null) {
                writeAllLocked(all)
            }
        }
    }

    private fun readAllLocked(): Map<Long, SmartPlaylistConfig> {
        if (!file.exists()) return emptyMap()
        return runCatching {
            val text = file.readText()
            if (text.isBlank()) return emptyMap()
            val arr = JSONArray(text)
            val result = LinkedHashMap<Long, SmartPlaylistConfig>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optLong("playlistId", -1L)
                if (id <= 0L) continue

                val artistsArr = obj.optJSONArray("artists")
                val artists = buildList {
                    if (artistsArr != null) {
                        for (j in 0 until artistsArr.length()) {
                            val a = artistsArr.optString(j, "").trim()
                            if (a.isNotEmpty()) add(a)
                        }
                    }
                }
                if (artists.isEmpty()) continue

                val window = runCatching {
                    SmartTimeWindow.valueOf(obj.optString("window", SmartTimeWindow.ALL_TIME.name))
                }.getOrDefault(SmartTimeWindow.ALL_TIME)

                val size = runCatching {
                    SmartPlaylistSize.valueOf(obj.optString("size", SmartPlaylistSize.TOP_25.name))
                }.getOrDefault(SmartPlaylistSize.TOP_25)

                val pinned = mutableMapOf<String, Int>()
                obj.optJSONObject("pinned")?.let { pObj ->
                    pObj.keys().forEach { k -> pinned[k] = pObj.optInt(k, 0) }
                }

                val counts = mutableMapOf<String, Int>()
                obj.optJSONObject("counts")?.let { cObj ->
                    cObj.keys().forEach { k -> counts[k] = cObj.optInt(k, 0) }
                }

                val suggested = mutableSetOf<String>()
                obj.optJSONArray("suggested")?.let { sArr ->
                    for (j in 0 until sArr.length()) {
                        val s = sArr.optString(j, "").trim()
                        if (s.isNotEmpty()) suggested.add(s)
                    }
                }

                result[id] = SmartPlaylistConfig(
                    playlistId = id,
                    selectedArtists = artists,
                    timeWindow = window,
                    sizeOption = size,
                    includeSimilarArtists = obj.optBoolean("similar", false),
                    includeFeatured = obj.optBoolean("featured", true),
                    keepUpdated = obj.optBoolean("keepUpdated", true),
                    pinnedPositions = pinned,
                    trackPlayCounts = counts,
                    suggestedTrackIds = suggested,
                    lastRefreshedAtMs = obj.optLong("refreshedAt", 0L)
                )
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun writeAllLocked(map: Map<Long, SmartPlaylistConfig>) {
        runCatching {
            val arr = JSONArray()
            map.values.forEach { cfg ->
                arr.put(
                    JSONObject().apply {
                        put("playlistId", cfg.playlistId)
                        put("artists", JSONArray(cfg.selectedArtists))
                        put("window", cfg.timeWindow.name)
                        put("size", cfg.sizeOption.name)
                        put("similar", cfg.includeSimilarArtists)
                        put("featured", cfg.includeFeatured)
                        put("keepUpdated", cfg.keepUpdated)
                        put("pinned", JSONObject().apply {
                            cfg.pinnedPositions.forEach { (k, v) -> put(k, v) }
                        })
                        put("counts", JSONObject().apply {
                            cfg.trackPlayCounts.forEach { (k, v) -> put(k, v) }
                        })
                        put("suggested", JSONArray(cfg.suggestedTrackIds.toList()))
                        put("refreshedAt", cfg.lastRefreshedAtMs)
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
}
