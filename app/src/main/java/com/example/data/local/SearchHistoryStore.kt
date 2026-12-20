package com.example.data.local

import android.content.Context
import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

@Immutable
data class SearchHistoryEntry(
    val query: String,
    val filterType: String = "ALL",
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * Lightweight atomic JSON store for the user's last 50 search queries (case-insensitively
 * deduplicated, newest first). Stored in `filesDir` so Room DB v3 remains untouched.
 */
class SearchHistoryStore(context: Context) {

    private val file = File(context.applicationContext.filesDir, "search_history.json")
    private val lock = Any()

    fun loadAll(): List<SearchHistoryEntry> = synchronized(lock) {
        if (!file.exists()) return@synchronized emptyList()
        runCatching {
            val arr = JSONArray(file.readText())
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val q = obj.optString("q", "").trim()
                    if (q.isNotBlank()) {
                        add(
                            SearchHistoryEntry(
                                query = q,
                                filterType = obj.optString("t", "ALL"),
                                timestampMs = obj.optLong("ts", 0L)
                            )
                        )
                    }
                }
            }.sortedByDescending { it.timestampMs }.take(MAX_ENTRIES)
        }.getOrDefault(emptyList())
    }

    fun record(query: String, filterType: String = "ALL", nowMs: Long = System.currentTimeMillis()): List<SearchHistoryEntry> =
        synchronized(lock) {
            val clean = query.trim()
            if (clean.isBlank()) return@synchronized loadAll()
            val updated = mergeHistory(loadAll(), clean, filterType, nowMs)
            writeAtomic(updated)
            updated
        }

    fun remove(query: String): List<SearchHistoryEntry> = synchronized(lock) {
        val updated = loadAll().filterNot { it.query.equals(query.trim(), ignoreCase = true) }
        writeAtomic(updated)
        updated
    }

    fun clear(): List<SearchHistoryEntry> = synchronized(lock) {
        runCatching { if (file.exists()) file.delete() }
        emptyList()
    }

    private fun writeAtomic(entries: List<SearchHistoryEntry>) {
        runCatching {
            val arr = JSONArray()
            entries.take(MAX_ENTRIES).forEach { e ->
                arr.put(
                    JSONObject().apply {
                        put("q", e.query)
                        put("t", e.filterType)
                        put("ts", e.timestampMs)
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
        const val MAX_ENTRIES = 50

        /**
         * Pure helper for unit tests: deduplicates case-insensitively, moves to top, caps at [MAX_ENTRIES].
         */
        fun mergeHistory(
            existing: List<SearchHistoryEntry>,
            query: String,
            filterType: String = "ALL",
            nowMs: Long = System.currentTimeMillis()
        ): List<SearchHistoryEntry> {
            val clean = query.trim()
            if (clean.isBlank()) return existing
            val withoutDup = existing.filterNot { it.query.equals(clean, ignoreCase = true) }
            return (listOf(SearchHistoryEntry(clean, filterType, nowMs)) + withoutDup).take(MAX_ENTRIES)
        }
    }
}
