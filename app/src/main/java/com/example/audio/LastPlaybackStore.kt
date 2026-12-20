package com.example.audio

import android.content.Context
import com.example.model.RepeatMode
import com.example.model.Track
import com.example.model.TrackSource
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class LastPlaybackSnapshot(
    val queue: List<Track>,
    val currentIndex: Int,
    val positionMs: Long,
    val durationMs: Long,
    val shuffleEnabled: Boolean,
    val repeatMode: RepeatMode,
    val queueItems: List<QueueItem> = emptyList(),
    val sourceLabel: String = ""
)

/**
 * Lightweight atomic JSON store for the user's playback queue (items, sections, unique IDs,
 * original order, current index, playback position, shuffle & repeat state) so reopening
 * JellyBeat after process death or device restart restores the full queue paused and ready.
 */
class LastPlaybackStore(context: Context) {
    private val file = File(context.applicationContext.filesDir, "last_playback_state.json")
    private val lock = Any()

    fun save(snapshot: LastPlaybackSnapshot) {
        val sourceItems = if (snapshot.queueItems.isNotEmpty()) {
            snapshot.queueItems
        } else {
            snapshot.queue.mapIndexed { idx, track ->
                QueueItem(
                    queueItemId = "legacy_${idx}_${track.id}",
                    track = track,
                    section = QueueSection.CONTEXT,
                    originalOrder = idx
                )
            }
        }
        if (sourceItems.isEmpty() || snapshot.currentIndex !in sourceItems.indices) return
        synchronized(lock) {
            runCatching {
                // Keep a generous window of up to 250 items centered around currentIndex
                // so large queues stay fast & compact on disk (< ~60 KB).
                val maxWindow = 250
                val start = (snapshot.currentIndex - 40).coerceAtLeast(0)
                val end = (start + maxWindow).coerceAtMost(sourceItems.size)
                val windowItems = sourceItems.subList(start, end)
                val adjustedIndex = (snapshot.currentIndex - start).coerceIn(0, windowItems.lastIndex)

                val tracksArr = JSONArray()
                windowItems.forEach { item ->
                    val t = item.track
                    tracksArr.put(
                        JSONObject().apply {
                            put("queueItemId", item.queueItemId)
                            put("section", item.section.name)
                            put("originalOrder", item.originalOrder)
                            put("isUnavailable", item.isUnavailable)
                            put("id", t.id)
                            put("title", t.title)
                            put("artist", t.artist)
                            put("album", t.album)
                            put("artworkUrl", t.artworkUrl)
                            // Never persist expiring stream URLs for catalog tracks; keep URIs for local files
                            put("audioUrl", if (t.source == TrackSource.LOCAL_FILE) t.audioUrl else "")
                            put("pipedVideoId", t.pipedVideoId)
                            put("durationMs", t.durationMs)
                            put("source", t.source.name)
                            put("genre", t.genre)
                            put("codecBadge", t.codecBadge)
                            put("bitrateKbps", t.bitrateKbps)
                            put("isExplicit", t.isExplicit)
                            put("releaseYear", t.releaseYear)
                        }
                    )
                }

                val root = JSONObject().apply {
                    put("version", 2)
                    put("currentIndex", adjustedIndex)
                    put("positionMs", snapshot.positionMs.coerceAtLeast(0L))
                    put("durationMs", snapshot.durationMs.coerceAtLeast(0L))
                    put("shuffle", snapshot.shuffleEnabled)
                    put("repeat", snapshot.repeatMode.name)
                    put("sourceLabel", snapshot.sourceLabel)
                    put("queue", tracksArr)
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

    fun load(): LastPlaybackSnapshot? = synchronized(lock) {
        if (!file.exists()) return@synchronized null
        runCatching {
            val text = file.readText()
            if (text.isBlank()) return@runCatching null
            val root = JSONObject(text)
            val tracksArr = root.optJSONArray("queue") ?: return@runCatching null
            val items = buildList(tracksArr.length()) {
                for (i in 0 until tracksArr.length()) {
                    val obj = tracksArr.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "").trim()
                    val title = obj.optString("title", "").trim()
                    if (id.isBlank() || title.isBlank()) continue
                    val source = runCatching {
                        TrackSource.valueOf(obj.optString("source", TrackSource.MUSIC_CATALOG.name))
                    }.getOrDefault(TrackSource.MUSIC_CATALOG)
                    val section = runCatching {
                        QueueSection.valueOf(obj.optString("section", QueueSection.CONTEXT.name))
                    }.getOrDefault(QueueSection.CONTEXT)
                    val track = Track(
                        id = id,
                        title = title,
                        artist = obj.optString("artist", "Unknown Artist"),
                        album = obj.optString("album", ""),
                        artworkUrl = obj.optString("artworkUrl", ""),
                        audioUrl = obj.optString("audioUrl", ""),
                        pipedVideoId = obj.optString("pipedVideoId", ""),
                        durationMs = obj.optLong("durationMs", 0L),
                        source = source,
                        genre = obj.optString("genre", "Music"),
                        codecBadge = obj.optString("codecBadge", "M4A"),
                        bitrateKbps = obj.optInt("bitrateKbps", 0),
                        isExplicit = obj.optBoolean("isExplicit", false),
                        releaseYear = obj.optString("releaseYear", "")
                    )
                    add(
                        QueueItem(
                            queueItemId = obj.optString("queueItemId", "").ifBlank { "restored_${i}_$id" },
                            track = track,
                            section = section,
                            originalOrder = obj.optInt("originalOrder", i),
                            isUnavailable = obj.optBoolean("isUnavailable", false)
                        )
                    )
                }
            }
            if (items.isEmpty()) return@runCatching null
            val idx = root.optInt("currentIndex", 0).coerceIn(0, items.lastIndex)
            val repeat = runCatching {
                RepeatMode.valueOf(root.optString("repeat", RepeatMode.OFF.name))
            }.getOrDefault(RepeatMode.OFF)
            LastPlaybackSnapshot(
                queue = items.map { it.track },
                currentIndex = idx,
                positionMs = root.optLong("positionMs", 0L).coerceAtLeast(0L),
                durationMs = root.optLong("durationMs", items[idx].track.durationMs).coerceAtLeast(0L),
                shuffleEnabled = root.optBoolean("shuffle", false),
                repeatMode = repeat,
                queueItems = items,
                sourceLabel = root.optString("sourceLabel", "")
            )
        }.getOrNull()
    }
}
