package com.example.cloud

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Persistent local queue & sync cursor store (`filesDir/cloud_sync_state.json`).
 *
 * Tracks:
 * - Current synced UID and `lastSyncedAtMs` (for incremental downloads)
 * - `initialRestoreCompleted` (controls first-sign-in full merge vs incremental sync)
 * - Dirty scopes (`playlists`, `likes`, `settings`, `history`, `stats`) and specific dirty playlist/month keys
 * - Per-install monthly stats accumulators (local install + cached remote installs)
 */
class CloudSyncStateStore(context: Context) {

    private val stateFile = File(context.applicationContext.filesDir, "cloud_sync_state_v1.json")
    private val statsFile = File(context.applicationContext.filesDir, "cloud_sync_install_stats_v1.json")
    private val lock = Any()

    data class SyncCursorState(
        val syncedUid: String = "",
        val lastSyncedAtMs: Long = 0L,
        val initialRestoreCompleted: Boolean = false,
        val dirtyLikes: Boolean = false,
        val dirtySettings: Boolean = false,
        val dirtyPlaylistSyncIds: Set<String> = emptySet(),
        val dirtyHistoryMonths: Set<String> = emptySet(),
        val dirtyStatsMonths: Set<String> = emptySet(),
        val settingsUpdatedAtMs: Long = 0L
    ) {
        val hasPendingChanges: Boolean
            get() = dirtyLikes ||
                dirtySettings ||
                dirtyPlaylistSyncIds.isNotEmpty() ||
                dirtyHistoryMonths.isNotEmpty() ||
                dirtyStatsMonths.isNotEmpty()
    }

    fun readCursor(): SyncCursorState = synchronized(lock) {
        if (!stateFile.exists()) return@synchronized SyncCursorState()
        runCatching {
            val root = JSONObject(stateFile.readText())
            SyncCursorState(
                syncedUid = root.optString("uid", ""),
                lastSyncedAtMs = root.optLong("lastSyncedAtMs", 0L),
                initialRestoreCompleted = root.optBoolean("initialRestoreCompleted", false),
                dirtyLikes = root.optBoolean("dirtyLikes", false),
                dirtySettings = root.optBoolean("dirtySettings", false),
                dirtyPlaylistSyncIds = root.optJSONArray("dirtyPlaylists").toStringSet(),
                dirtyHistoryMonths = root.optJSONArray("dirtyHistoryMonths").toStringSet(),
                dirtyStatsMonths = root.optJSONArray("dirtyStatsMonths").toStringSet(),
                settingsUpdatedAtMs = root.optLong("settingsUpdatedAtMs", 0L)
            )
        }.getOrDefault(SyncCursorState())
    }

    fun updateCursor(transform: (SyncCursorState) -> SyncCursorState): SyncCursorState = synchronized(lock) {
        val updated = transform(readCursor())
        writeCursorLocked(updated)
        updated
    }

    fun readAllInstallStats(): Map<String, InstallMonthlyStatsDoc> = synchronized(lock) {
        if (!statsFile.exists()) return@synchronized emptyMap()
        runCatching {
            val root = JSONArray(statsFile.readText())
            val out = LinkedHashMap<String, InstallMonthlyStatsDoc>(root.length())
            for (i in 0 until root.length()) {
                val obj = root.optJSONObject(i) ?: continue
                val doc = decodeStatsDoc(obj) ?: continue
                out[doc.docId] = doc
            }
            out
        }.getOrDefault(emptyMap())
    }

    fun upsertInstallStats(docs: List<InstallMonthlyStatsDoc>): Map<String, InstallMonthlyStatsDoc> = synchronized(lock) {
        val all = readAllInstallStats().toMutableMap()
        docs.forEach { doc ->
            all[doc.docId] = doc
        }
        writeStatsLocked(all)
        all
    }

    fun incrementLocalInstallStats(
        installId: String,
        monthKey: String,
        track: SyncedTrackPayload,
        playedMs: Long,
        hourOfDay: Int,
        nowMs: Long
    ): InstallMonthlyStatsDoc = synchronized(lock) {
        val all = readAllInstallStats().toMutableMap()
        val key = "${monthKey}__${installId}"
        val existing = all[key] ?: InstallMonthlyStatsDoc(installId = installId, monthKey = monthKey)
        val safeMs = playedMs.coerceAtLeast(30_000L)
        val hours = existing.hourlyPlays.toMutableList().apply {
            while (size < 24) add(0)
            if (hourOfDay in 0..23) this[hourOfDay] = this[hourOfDay] + 1
        }
        val hourMs = existing.hourlyMs.toMutableList().apply {
            while (size < 24) add(0L)
            if (hourOfDay in 0..23) this[hourOfDay] = this[hourOfDay] + safeMs
        }
        val tracks = existing.trackCounts.toMutableMap()
        tracks[track.canonicalId] = (tracks[track.canonicalId] ?: 0) + 1
        val meta = existing.trackMeta.toMutableMap()
        meta[track.canonicalId] = track
        val artists = existing.artistCounts.toMutableMap()
        val artistKey = track.artist.trim().ifBlank { "Unknown Artist" }
        artists[artistKey] = (artists[artistKey] ?: 0) + 1
        val artistMs = existing.artistMs.toMutableMap()
        artistMs[artistKey] = (artistMs[artistKey] ?: 0L) + safeMs

        val updated = CloudSyncMerger.trimStatsDocForFirestore(
            existing.copy(
                updatedAt = nowMs,
                totalPlays = existing.totalPlays + 1,
                totalPlayedMs = existing.totalPlayedMs + safeMs,
                hourlyPlays = hours,
                hourlyMs = hourMs,
                trackCounts = tracks,
                trackMeta = meta,
                artistCounts = artists,
                artistMs = artistMs
            )
        )
        all[key] = updated
        writeStatsLocked(all)
        updated
    }

    fun clearAll() = synchronized(lock) {
        runCatching { if (stateFile.exists()) stateFile.delete() }
        runCatching { if (statsFile.exists()) statsFile.delete() }
    }

    private fun writeCursorLocked(state: SyncCursorState) {
        runCatching {
            val root = JSONObject().apply {
                put("uid", state.syncedUid)
                put("lastSyncedAtMs", state.lastSyncedAtMs)
                put("initialRestoreCompleted", state.initialRestoreCompleted)
                put("dirtyLikes", state.dirtyLikes)
                put("dirtySettings", state.dirtySettings)
                put("dirtyPlaylists", JSONArray(state.dirtyPlaylistSyncIds.toList()))
                put("dirtyHistoryMonths", JSONArray(state.dirtyHistoryMonths.toList()))
                put("dirtyStatsMonths", JSONArray(state.dirtyStatsMonths.toList()))
                put("settingsUpdatedAtMs", state.settingsUpdatedAtMs)
            }
            writeAtomic(stateFile, root.toString())
        }
    }

    private fun writeStatsLocked(map: Map<String, InstallMonthlyStatsDoc>) {
        runCatching {
            val arr = JSONArray()
            map.values.forEach { doc -> arr.put(encodeStatsDoc(doc)) }
            writeAtomic(statsFile, arr.toString())
        }
    }

    private fun encodeStatsDoc(doc: InstallMonthlyStatsDoc): JSONObject = JSONObject().apply {
        put("installId", doc.installId)
        put("monthKey", doc.monthKey)
        put("updatedAt", doc.updatedAt)
        put("totalPlays", doc.totalPlays)
        put("totalPlayedMs", doc.totalPlayedMs)
        put("hourlyPlays", JSONArray(doc.hourlyPlays))
        put("hourlyMs", JSONArray(doc.hourlyMs))
        put("trackCounts", JSONObject().apply { doc.trackCounts.forEach { (k, v) -> put(k, v) } })
        put("trackMeta", JSONObject().apply {
            doc.trackMeta.forEach { (k, v) ->
                put(k, JSONObject(v.toMap()))
            }
        })
        put("artistCounts", JSONObject().apply { doc.artistCounts.forEach { (k, v) -> put(k, v) } })
        put("artistMs", JSONObject().apply { doc.artistMs.forEach { (k, v) -> put(k, v) } })
    }

    private fun decodeStatsDoc(obj: JSONObject): InstallMonthlyStatsDoc? {
        val installId = obj.optString("installId", "")
        val monthKey = obj.optString("monthKey", "")
        if (installId.isBlank() || monthKey.isBlank()) return null

        val hpArr = obj.optJSONArray("hourlyPlays")
        val hourlyPlays = List(24) { i -> hpArr?.optInt(i, 0) ?: 0 }
        val hmArr = obj.optJSONArray("hourlyMs")
        val hourlyMs = List(24) { i -> hmArr?.optLong(i, 0L) ?: 0L }

        val trackCounts = LinkedHashMap<String, Int>()
        obj.optJSONObject("trackCounts")?.let { tc ->
            tc.keys().forEach { k -> trackCounts[k] = tc.optInt(k, 0) }
        }
        val trackMeta = LinkedHashMap<String, SyncedTrackPayload>()
        obj.optJSONObject("trackMeta")?.let { tm ->
            tm.keys().forEach { k ->
                val mo = tm.optJSONObject(k) ?: return@forEach
                val map = buildMap<String, Any?> {
                    mo.keys().forEach { mk -> put(mk, mo.opt(mk)) }
                }
                SyncedTrackPayload.fromMap(map)?.let { trackMeta[k] = it }
            }
        }
        val artistCounts = LinkedHashMap<String, Int>()
        obj.optJSONObject("artistCounts")?.let { ac ->
            ac.keys().forEach { k -> artistCounts[k] = ac.optInt(k, 0) }
        }
        val artistMs = LinkedHashMap<String, Long>()
        obj.optJSONObject("artistMs")?.let { am ->
            am.keys().forEach { k -> artistMs[k] = am.optLong(k, 0L) }
        }

        return InstallMonthlyStatsDoc(
            installId = installId,
            monthKey = monthKey,
            updatedAt = obj.optLong("updatedAt", 0L),
            totalPlays = obj.optInt("totalPlays", 0),
            totalPlayedMs = obj.optLong("totalPlayedMs", 0L),
            hourlyPlays = hourlyPlays,
            hourlyMs = hourlyMs,
            trackCounts = trackCounts,
            trackMeta = trackMeta,
            artistCounts = artistCounts,
            artistMs = artistMs
        )
    }

    private fun JSONArray?.toStringSet(): Set<String> {
        if (this == null) return emptySet()
        val out = LinkedHashSet<String>(length())
        for (i in 0 until length()) {
            val s = optString(i, "").trim()
            if (s.isNotEmpty()) out.add(s)
        }
        return out
    }

    private fun writeAtomic(target: File, content: String) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(content)
        if (!tmp.renameTo(target)) {
            target.writeText(content)
            tmp.delete()
        }
    }
}
