package com.example.audio

import android.content.Context
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

/**
 * Compact single-file local store for Skip Memory (`skip_memory.bin` in `filesDir`).
 *
 * - Stores only `(trackId, title, artist, per-slot plays/skips, lastUpdatedMs)`.
 * - Capped at [maxEntries] (default **2,000 songs**), automatically dropping the oldest updated entries.
 * - Zero cloud sync, zero external dependencies, pure JVM/Android compatible.
 */
class SkipMemoryStore(
    private val file: File,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES
) {
    constructor(context: Context, maxEntries: Int = DEFAULT_MAX_ENTRIES) : this(
        file = File(context.applicationContext.filesDir, "skip_memory.bin"),
        maxEntries = maxEntries
    )

    private val lock = Any()
    private val entries = HashMap<String, SkipMemoryEntry>()
    private var loaded = false

    private fun ensureLoadedLocked() {
        if (loaded) return
        loaded = true
        if (!file.exists()) return
        runCatching {
            DataInputStream(BufferedInputStream(file.inputStream())).use { input ->
                val magic = input.readInt()
                if (magic != FILE_MAGIC) return@use
                val count = input.readInt().coerceIn(0, maxEntries)
                for (i in 0 until count) {
                    val id = input.readUTF().trim()
                    val title = input.readUTF()
                    val artist = input.readUTF()
                    val updated = input.readLong()
                    val slots = HashMap<SkipMemoryTimeSlot, SlotCounts>(4)
                    for (slot in SkipMemoryTimeSlot.entries) {
                        val p = input.readDouble().coerceAtLeast(0.0)
                        val sk = input.readDouble().coerceAtLeast(0.0)
                        if (p > 0.0 || sk > 0.0) {
                            slots[slot] = SlotCounts(plays = p, skips = sk)
                        }
                    }
                    if (id.isNotEmpty()) {
                        entries[id] = SkipMemoryEntry(
                            trackId = id,
                            title = title,
                            artist = artist,
                            slots = slots,
                            lastUpdatedMs = updated
                        )
                    }
                }
            }
        }
    }

    fun get(trackId: String): SkipMemoryEntry? {
        if (trackId.isBlank()) return null
        synchronized(lock) {
            ensureLoadedLocked()
            return entries[trackId]
        }
    }

    fun getAllSnapshot(): List<SkipMemoryEntry> = synchronized(lock) {
        ensureLoadedLocked()
        entries.values.sortedByDescending { it.lastUpdatedMs }
    }

    fun size(): Int = synchronized(lock) {
        ensureLoadedLocked()
        entries.size
    }

    fun record(
        trackId: String,
        title: String,
        artist: String,
        slot: SkipMemoryTimeSlot,
        isFullPlay: Boolean,
        weight: Double = 1.0,
        nowMs: Long = System.currentTimeMillis(),
        persist: Boolean = true
    ): SkipMemoryEntry {
        synchronized(lock) {
            ensureLoadedLocked()
            val updated = SkipMemoryEngine.recordEvent(
                existing = entries[trackId],
                trackId = trackId,
                title = title,
                artist = artist,
                slot = slot,
                isFullPlay = isFullPlay,
                weight = weight,
                nowMs = nowMs
            )
            entries[trackId] = updated
            enforceCapLocked()
            if (persist) {
                flushLocked()
            }
            return updated
        }
    }

    fun resetAll() {
        synchronized(lock) {
            entries.clear()
            loaded = true
            runCatching { if (file.exists()) file.delete() }
        }
    }

    fun flush() {
        synchronized(lock) {
            if (!loaded) return
            flushLocked()
        }
    }

    private fun enforceCapLocked() {
        if (entries.size <= maxEntries) return
        val toRemove = entries.size - maxEntries
        val oldestIds = entries.values
            .sortedBy { it.lastUpdatedMs }
            .take(toRemove)
            .map { it.trackId }
        oldestIds.forEach { entries.remove(it) }
    }

    private fun flushLocked() {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            DataOutputStream(BufferedOutputStream(tmp.outputStream())).use { out ->
                out.writeInt(FILE_MAGIC)
                out.writeInt(entries.size)
                for (entry in entries.values) {
                    out.writeUTF(entry.trackId)
                    out.writeUTF(entry.title)
                    out.writeUTF(entry.artist)
                    out.writeLong(entry.lastUpdatedMs)
                    for (slot in SkipMemoryTimeSlot.entries) {
                        val c = entry.slots[slot] ?: SlotCounts()
                        out.writeDouble(c.plays)
                        out.writeDouble(c.skips)
                    }
                }
            }
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        }
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 2_000
        private const val FILE_MAGIC = 0x4A42534D // "JBSM"
    }
}
