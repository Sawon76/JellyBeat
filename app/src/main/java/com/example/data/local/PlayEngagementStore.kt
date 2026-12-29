package com.example.data.local

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class PlayOrigin {
    SEARCH,
    HOME,
    QUEUE,
    DISCOVER
}

data class PlayEngagementEvent(
    val trackId: String,
    val dayKey: String,
    val timestampMs: Long,
    val origin: PlayOrigin,
    val playedFull: Boolean,
    val isFavorite: Boolean,
    val weight: Double,
    val earlySkip: Boolean = false,
    val hourOfDay: Int = 12,
    val sessionId: Long = 0L,
    val offlinePlay: Boolean = false,
    val artist: String = "",
    val secondsPlayed: Int = 0
)

data class SmartDownloadLearningState(
    val cooldownRemovedAtMs: Map<String, Long> = emptyMap(),
    val consecutiveSkips: Map<String, Int> = emptyMap(),
    val reasons: Map<String, String> = emptyMap(),
    val offlineSmartPlays: Int = 0,
    val offlineSmartCompletions: Int = 0
)

/**
 * Private internal store for play engagement signals and Smart Downloads learning state.
 */
class PlayEngagementStore(context: Context) {
    private val eventsFile = File(context.applicationContext.filesDir, "internal_play_weights.json")
    private val stateFile = File(context.applicationContext.filesDir, "smart_download_learning.json")
    private val lock = Any()

    fun recordEvent(event: PlayEngagementEvent, retentionDays: Int = 730) {
        synchronized(lock) {
            val cutoffMs = event.timestampMs - retentionDays.toLong() * 24L * 60L * 60L * 1000L
            val events = readEventsLocked()
                .filter { it.timestampMs >= cutoffMs }
                .toMutableList()
            events.add(event)
            val trimmed = if (events.size > 10_000) events.takeLast(10_000) else events
            writeEventsLocked(trimmed)

            // Update consecutive skip streak + offline hit tracking
            val state = readStateLocked()
            val updatedSkips = state.consecutiveSkips.toMutableMap()
            if (event.earlySkip) {
                updatedSkips[event.trackId] = (updatedSkips[event.trackId] ?: 0) + 1
            } else if (event.playedFull) {
                updatedSkips.remove(event.trackId)
            }
            val updatedOfflinePlays = state.offlineSmartPlays + if (event.offlinePlay) 1 else 0
            val updatedOfflineCompletions = state.offlineSmartCompletions + if (event.offlinePlay && event.playedFull) 1 else 0
            writeStateLocked(
                state.copy(
                    consecutiveSkips = updatedSkips,
                    offlineSmartPlays = updatedOfflinePlays,
                    offlineSmartCompletions = updatedOfflineCompletions
                )
            )
        }
    }

    fun getAllEventsSnapshot(): List<PlayEngagementEvent> {
        synchronized(lock) {
            return readEventsLocked()
        }
    }

    fun getEventsSnapshot(nowMs: Long = System.currentTimeMillis(), retentionDays: Int = 95): List<PlayEngagementEvent> {
        synchronized(lock) {
            val cutoffMs = nowMs - retentionDays.toLong() * 24L * 60L * 60L * 1000L
            return readEventsLocked().filter { it.timestampMs >= cutoffMs }
        }
    }

    fun getLearningState(): SmartDownloadLearningState {
        synchronized(lock) {
            return readStateLocked()
        }
    }

    fun updateLearningAfterSync(
        removedIds: Set<String>,
        reasons: Map<String, String>,
        nowMs: Long = System.currentTimeMillis()
    ) {
        synchronized(lock) {
            val state = readStateLocked()
            val cooldownCutoff = nowMs - 14L * 24L * 60L * 60L * 1000L
            val updatedCooldowns = state.cooldownRemovedAtMs
                .filterValues { it >= cooldownCutoff }
                .toMutableMap()
            removedIds.forEach { id -> updatedCooldowns[id] = nowMs }
            writeStateLocked(
                state.copy(
                    cooldownRemovedAtMs = updatedCooldowns,
                    reasons = reasons
                )
            )
        }
    }

    fun clearCooldownForTrack(trackId: String) {
        synchronized(lock) {
            val state = readStateLocked()
            if (trackId in state.cooldownRemovedAtMs) {
                val updated = state.cooldownRemovedAtMs.toMutableMap().apply { remove(trackId) }
                writeStateLocked(state.copy(cooldownRemovedAtMs = updated))
            }
        }
    }

    fun clear() {
        synchronized(lock) {
            runCatching { if (eventsFile.exists()) eventsFile.delete() }
            runCatching { if (stateFile.exists()) stateFile.delete() }
        }
    }

    private fun readEventsLocked(): List<PlayEngagementEvent> {
        if (!eventsFile.exists()) return emptyList()
        return runCatching {
            val text = eventsFile.readText()
            if (text.isBlank()) return emptyList()
            val arr = JSONArray(text)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val trackId = obj.optString("trackId")
                    val dayKey = obj.optString("dayKey")
                    if (trackId.isBlank() || dayKey.isBlank()) continue
                    val origin = runCatching {
                        PlayOrigin.valueOf(obj.optString("origin", PlayOrigin.QUEUE.name))
                    }.getOrDefault(PlayOrigin.QUEUE)
                    add(
                        PlayEngagementEvent(
                            trackId = trackId,
                            dayKey = dayKey,
                            timestampMs = obj.optLong("ts", 0L),
                            origin = origin,
                            playedFull = obj.optBoolean("full", false),
                            isFavorite = obj.optBoolean("fav", false),
                            weight = obj.optDouble("w", 0.3),
                            earlySkip = obj.optBoolean("earlySkip", false),
                            hourOfDay = obj.optInt("hour", 12),
                            sessionId = obj.optLong("session", 0L),
                            offlinePlay = obj.optBoolean("offline", false),
                            artist = obj.optString("artist", ""),
                            secondsPlayed = obj.optInt("sec", if (obj.optBoolean("full", false)) 180 else if (obj.optBoolean("earlySkip", false)) 10 else 45)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeEventsLocked(events: List<PlayEngagementEvent>) {
        runCatching {
            val arr = JSONArray()
            events.forEach { e ->
                arr.put(
                    JSONObject().apply {
                        put("trackId", e.trackId)
                        put("dayKey", e.dayKey)
                        put("ts", e.timestampMs)
                        put("origin", e.origin.name)
                        put("full", e.playedFull)
                        put("fav", e.isFavorite)
                        put("w", e.weight)
                        put("earlySkip", e.earlySkip)
                        put("hour", e.hourOfDay)
                        put("session", e.sessionId)
                        put("offline", e.offlinePlay)
                        if (e.artist.isNotBlank()) put("artist", e.artist)
                        put("sec", e.secondsPlayed)
                    }
                )
            }
            writeAtomically(eventsFile, arr.toString())
        }
    }

    private fun readStateLocked(): SmartDownloadLearningState {
        if (!stateFile.exists()) return SmartDownloadLearningState()
        return runCatching {
            val text = stateFile.readText()
            if (text.isBlank()) return SmartDownloadLearningState()
            val root = JSONObject(text)
            val cooldowns = mutableMapOf<String, Long>()
            root.optJSONObject("cooldowns")?.let { obj ->
                obj.keys().forEach { k -> cooldowns[k] = obj.optLong(k, 0L) }
            }
            val skips = mutableMapOf<String, Int>()
            root.optJSONObject("skips")?.let { obj ->
                obj.keys().forEach { k -> skips[k] = obj.optInt(k, 0) }
            }
            val reasons = mutableMapOf<String, String>()
            root.optJSONObject("reasons")?.let { obj ->
                obj.keys().forEach { k -> reasons[k] = obj.optString(k, "") }
            }
            SmartDownloadLearningState(
                cooldownRemovedAtMs = cooldowns,
                consecutiveSkips = skips,
                reasons = reasons,
                offlineSmartPlays = root.optInt("offlinePlays", 0),
                offlineSmartCompletions = root.optInt("offlineCompletions", 0)
            )
        }.getOrDefault(SmartDownloadLearningState())
    }

    private fun writeStateLocked(state: SmartDownloadLearningState) {
        runCatching {
            val root = JSONObject().apply {
                put("cooldowns", JSONObject().apply {
                    state.cooldownRemovedAtMs.forEach { (k, v) -> put(k, v) }
                })
                put("skips", JSONObject().apply {
                    state.consecutiveSkips.forEach { (k, v) -> put(k, v) }
                })
                put("reasons", JSONObject().apply {
                    state.reasons.forEach { (k, v) -> put(k, v) }
                })
                put("offlinePlays", state.offlineSmartPlays)
                put("offlineCompletions", state.offlineSmartCompletions)
            }
            writeAtomically(stateFile, root.toString())
        }
    }

    private fun writeAtomically(target: File, content: String) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(content)
        if (!tmp.renameTo(target)) {
            target.writeText(content)
            tmp.delete()
        }
    }
}
