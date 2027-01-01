package com.example.audio

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class PersistedArriveSession(
    val targetArrivalEpochMs: Long,
    val chosenTrackIds: List<String>,
    val finaleTrackId: String?,
    val sourceKind: ArriveSourceKind = ArriveSourceKind.CURRENT_QUEUE,
    val sourcePlaylistId: Long? = null
)

/**
 * Tiny atomic JSON store that persists ONLY the active "Arrive on the Last Note" session
 * (target arrival time, chosen track IDs, finale ID) so it survives backgrounding and process
 * restart. Deleted immediately when the session ends or is cancelled.
 */
class ArriveSessionStore(context: Context) {
    private val file = File(context.applicationContext.filesDir, "arrive_session.json")
    private val lock = Any()

    fun save(session: PersistedArriveSession) {
        synchronized(lock) {
            runCatching {
                val ids = JSONArray()
                session.chosenTrackIds.forEach { ids.put(it) }
                val root = JSONObject().apply {
                    put("targetArrivalEpochMs", session.targetArrivalEpochMs)
                    put("chosenTrackIds", ids)
                    put("finaleTrackId", session.finaleTrackId ?: JSONObject.NULL)
                    put("sourceKind", session.sourceKind.id)
                    if (session.sourcePlaylistId != null) {
                        put("sourcePlaylistId", session.sourcePlaylistId)
                    }
                }
                val tmp = File(file.parentFile, "${file.name}.tmp")
                tmp.writeText(root.toString())
                if (!tmp.renameTo(file)) {
                    file.writeText(root.toString())
                    tmp.delete()
                }
            }
        }
    }

    fun load(): PersistedArriveSession? = synchronized(lock) {
        if (!file.exists()) return@synchronized null
        runCatching {
            val text = file.readText()
            if (text.isBlank()) return@runCatching null
            val root = JSONObject(text)
            val targetMs = root.optLong("targetArrivalEpochMs", 0L)
            if (targetMs <= 0L) return@runCatching null
            val idsArr = root.optJSONArray("chosenTrackIds") ?: JSONArray()
            val ids = buildList(idsArr.length()) {
                for (i in 0 until idsArr.length()) {
                    val id = idsArr.optString(i, "").trim()
                    if (id.isNotEmpty()) add(id)
                }
            }
            val finaleId = root.optString("finaleTrackId", "").takeIf { it.isNotBlank() && it != "null" }
            val sourceKind = ArriveSourceKind.fromId(root.optString("sourceKind", ArriveSourceKind.CURRENT_QUEUE.id))
            val playlistId = if (root.has("sourcePlaylistId")) root.optLong("sourcePlaylistId") else null
            PersistedArriveSession(
                targetArrivalEpochMs = targetMs,
                chosenTrackIds = ids,
                finaleTrackId = finaleId,
                sourceKind = sourceKind,
                sourcePlaylistId = playlistId
            )
        }.getOrNull()
    }

    fun clear() {
        synchronized(lock) {
            runCatching { if (file.exists()) file.delete() }
        }
    }
}
