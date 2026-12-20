package com.example.audio

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.charset.StandardCharsets

data class LoudnessCacheEntry(
    val measuredLufs: Float,
    val peakLinear: Float,
    val albumLufs: Float = Float.NaN,
    val fingerprint: Long = 0L,
    val version: Byte = CACHE_ENTRY_VERSION
) {
    companion object {
        const val CACHE_ENTRY_VERSION: Byte = 1
    }
}

/**
 * Tiny, compact binary LRU key-value cache for measured loudness & peak values.
 *
 * Storage footprint:
 * - Each entry is stored as: `[8-byte FNV-1a songId hash][4-byte lufs][4-byte peak][4-byte albumLufs][8-byte fingerprint][1-byte version]` = **29 bytes/entry**.
 * - 10,000 songs = **~290 KB** total on disk (under the 300 KB budget), zero audio/waveform data ever stored.
 * - Capped at [maxEntries] (default 20,000) with true least-recently-used (LRU) eviction.
 */
class LoudnessGainCache(
    private val cacheFile: File,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES
) {
    private val lock = Any()
    private val map = object : LinkedHashMap<Long, LoudnessCacheEntry>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, LoudnessCacheEntry>?): Boolean {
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
                    val lufs = input.readFloat()
                    val peak = input.readFloat()
                    val albumLufs = input.readFloat()
                    val fingerprint = input.readLong()
                    val version = input.readByte()
                    if (version == LoudnessCacheEntry.CACHE_ENTRY_VERSION && lufs.isFinite() && peak.isFinite()) {
                        map[keyHash] = LoudnessCacheEntry(
                            measuredLufs = lufs,
                            peakLinear = peak,
                            albumLufs = albumLufs,
                            fingerprint = fingerprint,
                            version = version
                        )
                    }
                }
            }
        }
    }

    fun get(songId: String, expectedFingerprint: Long = 0L): LoudnessCacheEntry? {
        if (songId.isBlank()) return null
        val key = hashSongId(songId)
        synchronized(lock) {
            ensureLoadedLocked()
            val entry = map[key] ?: return null
            if (expectedFingerprint != 0L && entry.fingerprint != 0L && entry.fingerprint != expectedFingerprint) {
                map.remove(key)
                return null
            }
            return entry
        }
    }

    fun put(songId: String, entry: LoudnessCacheEntry, persist: Boolean = true) {
        if (songId.isBlank()) return
        val key = hashSongId(songId)
        synchronized(lock) {
            ensureLoadedLocked()
            map[key] = entry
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
                    out.writeFloat(v.measuredLufs)
                    out.writeFloat(v.peakLinear)
                    out.writeFloat(v.albumLufs)
                    out.writeLong(v.fingerprint)
                    out.writeByte(v.version.toInt())
                }
            }
            if (!tmp.renameTo(cacheFile)) {
                tmp.copyTo(cacheFile, overwrite = true)
                tmp.delete()
            }
        }
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 20_000
        private const val FILE_MAGIC = 0x4A424C43 // "JBLC"

        /** 64-bit FNV-1a hash of songId for compact fixed-width cache keys. */
        fun hashSongId(songId: String): Long {
            var hash = -3750763034362895579L // 0xcbf29ce484222325
            val bytes = songId.toByteArray(StandardCharsets.UTF_8)
            for (b in bytes) {
                hash = hash xor (b.toLong() and 0xffL)
                hash *= 1099511628211L
            }
            return hash
        }

        fun computeFileFingerprint(fileSizeBytes: Long, lastModifiedMs: Long): Long {
            if (fileSizeBytes <= 0L && lastModifiedMs <= 0L) return 0L
            return (fileSizeBytes * 31L) xor (lastModifiedMs shl 1)
        }
    }
}
