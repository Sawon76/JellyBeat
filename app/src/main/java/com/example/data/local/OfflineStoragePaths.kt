package com.example.data.local

import android.content.Context
import android.net.Uri
import com.example.model.Track
import java.io.File

/**
 * Resolves offline audio and artwork files across app updates or device transfers
 * where [Context.getFilesDir] absolute path prefixes may shift.
 */
object OfflineStoragePaths {
    private const val OFFLINE_ROOT_DIR = "offline_downloads"
    private const val AUDIO_SUBDIR = "audio"
    private const val ARTWORK_SUBDIR = "artwork"

    fun resolveAudioFile(context: Context, storedPath: String): File? =
        resolveOfflineFile(context, storedPath, AUDIO_SUBDIR)

    fun resolveArtworkFile(context: Context, storedPath: String): File? =
        resolveOfflineFile(context, storedPath, ARTWORK_SUBDIR)

    fun toResolvedTrack(context: Context, entity: DownloadedTrackEntity): Track {
        val baseTrack = entity.toTrack()
        val artFile = resolveArtworkFile(context, entity.localArtworkPath)
        return if (artFile != null) {
            baseTrack.copy(artworkUrl = Uri.fromFile(artFile).toString())
        } else {
            baseTrack
        }
    }

    internal fun resolveOfflineFile(context: Context, storedPath: String, subdir: String): File? {
        if (storedPath.isBlank()) return null
        val allowedRoot = File(File(context.filesDir, OFFLINE_ROOT_DIR), subdir).canonicalFile
        val directCandidate = runCatching { File(storedPath).canonicalFile }.getOrNull()
        if (directCandidate != null &&
            isInsideDirectory(directCandidate, allowedRoot) &&
            directCandidate.exists() &&
            directCandidate.length() > 0L
        ) {
            return directCandidate
        }
        val rawName = File(storedPath).name
        if (rawName.isBlank() || rawName.contains("..") || rawName.contains('/') || rawName.contains('\\')) {
            return null
        }
        val fallbackFile = runCatching { File(allowedRoot, rawName).canonicalFile }.getOrNull() ?: return null
        return if (isInsideDirectory(fallbackFile, allowedRoot) &&
            fallbackFile.exists() &&
            fallbackFile.length() > 0L
        ) {
            fallbackFile
        } else {
            null
        }
    }

    internal fun isInsideDirectory(candidate: File, directory: File): Boolean {
        val candPath = candidate.path
        val dirPath = directory.path
        return candPath == dirPath || candPath.startsWith(dirPath + File.separator)
    }
}
