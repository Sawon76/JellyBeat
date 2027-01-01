package com.example.audio

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.charset.StandardCharsets

/**
 * Tiny, compact binary LRU key-value cache storing only `(trackIdHash, bpm)`.
 *
 * Storage footprint:
 * - Header: 8 bytes (`magic` + `count`).
 * - Each entry: `[8-byte FNV-1a trackId hash][4-byte bpm float]` = **12 bytes/entry**.
 * - Capped at [maxEntries] (default **2,000**) = **~24 KB max** on disk.
 */
class BpmCache(
    private val cacheFile: File,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES
) {
    private val lock = Any()
    private val map = object : LinkedHashMap<Long, Float>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, Float>?): Boolean {
            return size > maxEntries
        }
    }
    private var loaded = false

    private fun ensureLoadedLocked() {
        if (loaded) return
        loaded = true
        if (!cacheFile.exists()) return
        runCatching {
            DataInputStream(BufferedInputStream(cacheFile.inputStream())).use { input ->
                val magic = input.readInt()
                if (magic != FILE_MAGIC) return@use
                val count = input.readInt().coerceIn(0, maxEntries)
                for (i in 0 until count) {
                    val keyHash = input.readLong()
                    val bpm = input.readFloat()
                    if (bpm.isFinite() && bpm in BpmEstimator.MIN_BPM..BpmEstimator.MAX_BPM) {
                        map[keyHash] = bpm
                    }
                }
            }
        }
    }

    fun get(trackId: String): Float? {
        if (trackId.isBlank()) return null
        val key = hashTrackId(trackId)
        synchronized(lock) {
            ensureLoadedLocked()
            return map[key]
        }
    }

    fun put(trackId: String, bpm: Float, persist: Boolean = true) {
        if (trackId.isBlank() || !bpm.isFinite() || bpm !in BpmEstimator.MIN_BPM..BpmEstimator.MAX_BPM) return
        val key = hashTrackId(trackId)
        synchronized(lock) {
            ensureLoadedLocked()
            map[key] = bpm
            if (persist) {
                flushLocked()
            }
        }
    }

    fun size(): Int = synchronized(lock) {
        ensureLoadedLocked()
        map.size
    }

    fun fileSizeBytes(): Long = synchronized(lock) {
        if (cacheFile.exists()) cacheFile.length() else 0L
    }

    fun clear() {
        synchronized(lock) {
            map.clear()
            loaded = true
            runCatching { if (cacheFile.exists()) cacheFile.delete() }
        }
    }

    fun flush() {
        synchronized(lock) {
            if (!loaded) return
            flushLocked()
        }
    }

    private fun flushLocked() {
        runCatching {
            cacheFile.parentFile?.mkdirs()
            val tmp = File(cacheFile.parentFile, "${cacheFile.name}.tmp")
            DataOutputStream(BufferedOutputStream(tmp.outputStream())).use { out ->
                out.writeInt(FILE_MAGIC)
                out.writeInt(map.size)
                for ((k, v) in map) {
                    out.writeLong(k)
                    out.writeFloat(v)
                }
            }
            if (!tmp.renameTo(cacheFile)) {
                tmp.copyTo(cacheFile, overwrite = true)
                tmp.delete()
            }
        }
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 2_000
        private const val FILE_MAGIC = 0x4A42504D // "JBPM"

        fun hashTrackId(trackId: String): Long {
            var hash = -3750763034362895579L // FNV-1a 64-bit offset basis
            val bytes = trackId.toByteArray(StandardCharsets.UTF_8)
            for (b in bytes) {
                hash = hash xor (b.toLong() and 0xffL)
                hash *= 1099511628211L
            }
            return hash
        }
    }
}
