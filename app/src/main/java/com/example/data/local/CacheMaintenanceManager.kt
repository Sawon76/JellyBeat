package com.example.data.local

import android.content.Context
import coil.imageLoader
import com.example.audio.ShadeAudioEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Automatic over-time cache housekeeping & manual cache clearing.
 *
 * Strictly operates only on `context.cacheDir` (streamed audio cache, artwork cache,
 * update APKs, and orphaned download temp files). Never touches `filesDir` (offline
 * downloads, Smart Downloads, Room playlists/favorites/history, or runtime binaries).
 */
object CacheMaintenanceManager {

    private const val MARKER_FILE_NAME = ".jellybeat_cache_maint_ts"
    private const val MAINTENANCE_INTERVAL_MS = 24L * 60L * 60L * 1000L // 24 hours
    private const val STALE_AUDIO_MAX_AGE_DAYS = 7
    private const val STALE_UPDATE_APK_AGE_MS = 24L * 60L * 60L * 1000L // 24 hours
    private const val STALE_TEMP_FILE_AGE_MS = 6L * 60L * 60L * 1000L // 6 hours

    suspend fun runDailyMaintenanceIfDue(
        context: Context,
        audioEngine: ShadeAudioEngine,
        nowMs: Long = System.currentTimeMillis()
    ) = withContext(Dispatchers.IO) {
        val cacheDir = context.applicationContext.cacheDir
        val marker = File(cacheDir, MARKER_FILE_NAME)
        val lastRun = runCatching { marker.takeIf { it.exists() }?.readText()?.trim()?.toLongOrNull() ?: 0L }
            .getOrDefault(0L)
        if ((nowMs - lastRun) < MAINTENANCE_INTERVAL_MS) return@withContext

        // 1. Expire old unused audio stream cache entries (> 7 days)
        audioEngine.pruneStaleAudioCacheEntries(maxAgeDays = STALE_AUDIO_MAX_AGE_DAYS, nowMs = nowMs)

        // 2. Clean up old downloaded update APKs (> 24 hours)
        cleanFilesOlderThan(File(cacheDir, "updates"), cutoffMs = nowMs - STALE_UPDATE_APK_AGE_MS)

        // 3. Clean up orphaned download staging & interrupted runtime archive temp files (> 6 hours)
        cleanFilesOlderThan(File(cacheDir, "offline_staging"), cutoffMs = nowMs - STALE_TEMP_FILE_AGE_MS)
        cleanOrphanedRootTempFiles(cacheDir, cutoffMs = nowMs - STALE_TEMP_FILE_AGE_MS)

        runCatching { marker.writeText(nowMs.toString()) }
    }

    suspend fun computeTotalCacheBytes(context: Context): Long = withContext(Dispatchers.IO) {
        directorySizeBytes(context.applicationContext.cacheDir)
    }

    suspend fun clearAllAppCache(
        context: Context,
        audioEngine: ShadeAudioEngine
    ): Long = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val cacheDir = appContext.cacheDir

        // 1. Clear ExoPlayer audio stream cache (preserves currently active track span)
        audioEngine.clearAudioStreamCache()

        // 2. Clear Coil artwork disk cache
        runCatching { appContext.imageLoader.diskCache?.clear() }

        // 3. Clear update APKs, download staging, and root temp files
        cleanFilesOlderThan(File(cacheDir, "updates"), cutoffMs = Long.MAX_VALUE)
        cleanFilesOlderThan(File(cacheDir, "offline_staging"), cutoffMs = Long.MAX_VALUE)
        cleanOrphanedRootTempFiles(cacheDir, cutoffMs = Long.MAX_VALUE)

        directorySizeBytes(cacheDir)
    }

    internal fun cleanFilesOlderThan(dir: File, cutoffMs: Long) {
        if (!dir.exists() || !dir.isDirectory) return
        dir.listFiles()?.forEach { child ->
            runCatching {
                if (child.isDirectory) {
                    cleanFilesOlderThan(child, cutoffMs)
                    if (child.listFiles().isNullOrEmpty() && child.lastModified() < cutoffMs) {
                        child.delete()
                    }
                } else if (child.lastModified() < cutoffMs) {
                    child.delete()
                }
            }
        }
    }

    internal fun cleanOrphanedRootTempFiles(cacheDir: File, cutoffMs: Long) {
        if (!cacheDir.exists() || !cacheDir.isDirectory) return
        cacheDir.listFiles()?.forEach { child ->
            if (!child.isFile) return@forEach
            val name = child.name.lowercase()
            val isTempArtifact = name.startsWith("ytdlp_dl_") ||
                name.endsWith(".tmp") ||
                name.endsWith(".zip") ||
                name.endsWith(".apk")
            if (isTempArtifact && child.lastModified() < cutoffMs) {
                runCatching { child.delete() }
            }
        }
    }

    internal fun directorySizeBytes(root: File?): Long {
        if (root == null || !root.exists()) return 0L
        if (root.isFile) return root.length().coerceAtLeast(0L)
        var total = 0L
        root.listFiles()?.forEach { child ->
            total += directorySizeBytes(child)
        }
        return total
    }
}
