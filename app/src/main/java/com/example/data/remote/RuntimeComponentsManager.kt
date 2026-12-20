package com.example.data.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import com.example.security.InputSanitizer
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_common.utils.ZipUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.CRC32
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

/**
 * Keeps the installed APK small (~22 MB) by downloading required runtime packages (`python`,
 * `yt-dlp`, and `ffmpeg` for the current device ABI only) silently in the background on first
 * launch, and automatically updating them whenever newer versions are released without asking
 * the user.
 */
class RuntimeComponentsManager private constructor(context: Context) {

    private val appContext: Context = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncMutex = Mutex()
    private val ytdlInitMutex = Mutex()

    private val downloadClient: OkHttpClient = SharedHttpClient.fast.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    private val baseDir: File
        get() = File(appContext.noBackupFilesDir, "youtubedl-android")

    private val packagesDir: File
        get() = File(baseDir, "packages")

    private val pythonDir: File
        get() = File(packagesDir, "python")

    private val ffmpegDir: File
        get() = File(packagesDir, "ffmpeg")

    private val ytdlpDir: File
        get() = File(baseDir, "yt-dlp")

    private val ytdlpBinary: File
        get() = File(ytdlpDir, "yt-dlp")

    @Volatile
    private var ytdlInitialized: Boolean = false

    @Volatile
    private var ffmpegInitialized: Boolean = false

    private val networkCallbackRegistered = AtomicBoolean(false)
    private val periodicLoopStarted = AtomicBoolean(false)

    private val runtimePrefs by lazy {
        appContext.getSharedPreferences(PREFS_RUNTIME, Context.MODE_PRIVATE)
    }

    private val ytdlLibraryPrefs by lazy {
        appContext.getSharedPreferences(PREFS_YTDL_LIBRARY, Context.MODE_PRIVATE)
    }

    /**
     * Starts silent background installation of any missing runtime files on first open and
     * checks for silent component updates without prompting the user.
     */
    fun startBackgroundSync() {
        registerNetworkCallbackOnce()
        startPeriodicAutoUpdateLoopOnce()
        scope.launch {
            runCatching { syncAllComponents(checkRemoteUpdates = true) }
        }
    }

    fun isYtDlpReady(): Boolean {
        return ytdlInitialized || (isPythonInstalled() && isYtDlpInstalled())
    }

    /**
     * Ensures `python` + `yt-dlp` are downloaded and `YoutubeDL` is initialized.
     * `ffmpeg` continues installing/initializing asynchronously in the background if not yet ready.
     */
    suspend fun ensureYtDlpReady(): Boolean = withContext(Dispatchers.IO) {
        if (!isPythonInstalled() || !isYtDlpInstalled()) {
            syncMutex.withLock {
                val abi = detectNativeAbi()
                if (!isPythonInstalled()) {
                    installPackageFromRemoteAar(
                        artifactId = "library",
                        version = BASE_RUNTIME_VERSION,
                        abi = abi,
                        zipEntryFileName = "libpython.zip.so",
                        targetDir = pythonDir,
                        requiredRelativeFile = REQUIRED_PYTHON_SO,
                        ytdlSizePrefKey = "pythonLibVersion",
                        nativeZipFileName = "libpython.zip.so",
                        versionPrefKey = KEY_PYTHON_VERSION
                    )
                }
                if (!isYtDlpInstalled()) {
                    downloadOrUpdateYtDlp(forceDownload = true)
                }
            }
        }

        val ok = initializeYtDlpIfInstalled()
        if (!isFfmpegInstalled() || !ffmpegInitialized) {
            scope.launch { runCatching { syncAllComponents(checkRemoteUpdates = false) } }
        }
        ok
    }

    private suspend fun syncAllComponents(checkRemoteUpdates: Boolean) {
        syncMutex.withLock {
            val abi = detectNativeAbi()

            // 1. First-time / missing component downloads (prioritize Python + yt-dlp first)
            if (!isPythonInstalled()) {
                installPackageFromRemoteAar(
                    artifactId = "library",
                    version = BASE_RUNTIME_VERSION,
                    abi = abi,
                    zipEntryFileName = "libpython.zip.so",
                    targetDir = pythonDir,
                    requiredRelativeFile = REQUIRED_PYTHON_SO,
                    ytdlSizePrefKey = "pythonLibVersion",
                    nativeZipFileName = "libpython.zip.so",
                    versionPrefKey = KEY_PYTHON_VERSION
                )
            }

            if (!isYtDlpInstalled()) {
                downloadOrUpdateYtDlp(forceDownload = true)
            }

            // Initialize YoutubeDL immediately once Python + yt-dlp are ready
            initializeYtDlpIfInstalled()

            if (!isFfmpegInstalled()) {
                installPackageFromRemoteAar(
                    artifactId = "ffmpeg",
                    version = BASE_RUNTIME_VERSION,
                    abi = abi,
                    zipEntryFileName = "libffmpeg.zip.so",
                    targetDir = ffmpegDir,
                    requiredRelativeFile = REQUIRED_FFMPEG_SO,
                    ytdlSizePrefKey = "ffmpegLibVersion",
                    nativeZipFileName = "libffmpeg.zip.so",
                    versionPrefKey = KEY_FFMPEG_VERSION
                )
            }

            initializeFfmpegIfInstalled()

            // 2. Silent auto-updates whenever an update is available (zero user prompts)
            if (checkRemoteUpdates) {
                runCatching { downloadOrUpdateYtDlp(forceDownload = false) }
                runCatching { checkAndAutoUpdateRuntimePackage("library", abi) }
                runCatching { checkAndAutoUpdateRuntimePackage("ffmpeg", abi) }
                initializeYtDlpIfInstalled()
                initializeFfmpegIfInstalled()
                runtimePrefs.edit().putLong(KEY_LAST_UPDATE_CHECK_MS, System.currentTimeMillis()).apply()
            }
        }
    }

    private suspend fun initializeYtDlpIfInstalled(): Boolean {
        if (!isPythonInstalled() || !isYtDlpInstalled()) return false
        return ytdlInitMutex.withLock {
            if (ytdlInitialized) return@withLock true
            syncLibrarySizeMarker("pythonLibVersion", "libpython.zip.so")
            val ok = runCatching { YoutubeDL.getInstance().init(appContext) }.isSuccess
            if (ok) {
                ytdlInitialized = true
            }
            ok
        }
    }

    private suspend fun initializeFfmpegIfInstalled(): Boolean {
        if (!isFfmpegInstalled()) return false
        return ytdlInitMutex.withLock {
            if (ffmpegInitialized) return@withLock true
            syncLibrarySizeMarker("ffmpegLibVersion", "libffmpeg.zip.so")
            val ok = runCatching { FFmpeg.getInstance().init(appContext) }.isSuccess
            if (ok) {
                ffmpegInitialized = true
            }
            ok
        }
    }

    private fun isPythonInstalled(): Boolean {
        return File(pythonDir, REQUIRED_PYTHON_SO).exists() &&
            File(pythonDir, "usr/etc/tls/cert.pem").exists()
    }

    private fun isFfmpegInstalled(): Boolean {
        return File(ffmpegDir, REQUIRED_FFMPEG_SO).exists()
    }

    private fun isYtDlpInstalled(): Boolean {
        return ytdlpBinary.exists() && ytdlpBinary.length() > MIN_VALID_YTDLP_BYTES
    }

    /**
     * Writes the exact size string (`"0"` when `.zip.so` is excluded from APK) that
     * `YoutubeDL.initPython` and `FFmpeg.initFFmpeg` compare against so they recognize our
     * downloaded runtime directory without trying to unzip a non-existent APK file.
     */
    private fun syncLibrarySizeMarker(prefKey: String, nativeZipFileName: String) {
        val nativeDir = File(appContext.applicationInfo.nativeLibraryDir)
        val expectedMarker = File(nativeDir, nativeZipFileName).length().toString()
        ytdlLibraryPrefs.edit().putString(prefKey, expectedMarker).commit()
    }

    // ------------------------------------------------------------------ Silent Auto-Updates

    private fun downloadOrUpdateYtDlp(forceDownload: Boolean): Boolean {
        val releaseMeta = fetchLatestYtDlpReleaseMeta()
        val installedTag = runtimePrefs.getString(KEY_YTDLP_TAG, null)
            ?: ytdlLibraryPrefs.getString("dlpVersion", null)

        if (!forceDownload && isYtDlpInstalled()) {
            if (releaseMeta == null) return true
            if (releaseMeta.tag.isNotBlank() && releaseMeta.tag == installedTag) {
                return true
            }
        }

        val downloadUrl = releaseMeta?.downloadUrl?.takeIf {
            InputSanitizer.isSafeHttpsUrl(it, ALLOWED_RUNTIME_HOSTS)
        } ?: DIRECT_LATEST_YTDLP_URL
        if (!InputSanitizer.isSafeHttpsUrl(downloadUrl, ALLOWED_RUNTIME_HOSTS)) return false
        val tempFile = File.createTempFile("ytdlp_dl_", ".tmp", appContext.cacheDir)
        return try {
            val req = Request.Builder()
                .url(downloadUrl)
                .header("User-Agent", USER_AGENT)
                .build()
            val downloaded = downloadClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use false
                val body = resp.body ?: return@use false
                if (body.contentLength() > MAX_YTDLP_BYTES) return@use false
                var total = 0L
                val buf = ByteArray(64 * 1024)
                FileOutputStream(tempFile).use { out ->
                    val input = body.byteStream()
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > MAX_YTDLP_BYTES) return@use false
                        out.write(buf, 0, n)
                    }
                }
                true
            }
            if (!downloaded || tempFile.length() <= MIN_VALID_YTDLP_BYTES) {
                return false
            }

            if (!ytdlpDir.exists()) ytdlpDir.mkdirs()
            val stagingBinary = File(ytdlpDir, "yt-dlp.new")
            if (stagingBinary.exists()) stagingBinary.delete()
            tempFile.copyTo(stagingBinary, overwrite = true)
            // Owner-only permissions (prevents world-readable/executable exposure)
            stagingBinary.setReadable(true, true)
            stagingBinary.setExecutable(true, true)

            if (ytdlpBinary.exists()) ytdlpBinary.delete()
            if (!stagingBinary.renameTo(ytdlpBinary)) {
                stagingBinary.copyTo(ytdlpBinary, overwrite = true)
                stagingBinary.delete()
            }

            val newTag = releaseMeta?.tag?.takeIf { it.isNotBlank() } ?: installedTag ?: "latest"
            val newName = releaseMeta?.name?.takeIf { it.isNotBlank() } ?: newTag
            ytdlLibraryPrefs.edit()
                .putString("dlpVersion", newTag)
                .putString("dlpVersionName", newName)
                .commit()
            runtimePrefs.edit().putString(KEY_YTDLP_TAG, newTag).apply()
            true
        } catch (_: Throwable) {
            false
        } finally {
            tempFile.delete()
        }
    }

    private data class YtDlpReleaseMeta(
        val tag: String,
        val name: String,
        val downloadUrl: String
    )

    private fun fetchLatestYtDlpReleaseMeta(): YtDlpReleaseMeta? {
        val req = Request.Builder()
            .url(YTDLP_LATEST_API_URL)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/vnd.github+json")
            .build()
        return runCatching {
            downloadClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val root = JSONObject(resp.body?.string() ?: return@use null)
                val tag = root.optString("tag_name", "").trim()
                val name = root.optString("name", tag).trim()
                var assetUrl = ""
                val assets = root.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val item = assets.optJSONObject(i) ?: continue
                        if (item.optString("name") == "yt-dlp") {
                            assetUrl = item.optString("browser_download_url", "").trim()
                            break
                        }
                    }
                }
                YtDlpReleaseMeta(
                    tag = tag,
                    name = name,
                    downloadUrl = assetUrl.ifBlank { DIRECT_LATEST_YTDLP_URL }
                )
            }
        }.getOrNull()
    }

    private fun checkAndAutoUpdateRuntimePackage(artifactId: String, abi: String) {
        val isPython = artifactId == "library"
        val installedKey = if (isPython) KEY_PYTHON_VERSION else KEY_FFMPEG_VERSION
        val incompatibleKey = if (isPython) KEY_PYTHON_SKIPPED_VERSION else KEY_FFMPEG_SKIPPED_VERSION

        val installedVersion = runtimePrefs.getString(installedKey, BASE_RUNTIME_VERSION) ?: BASE_RUNTIME_VERSION
        val skippedVersion = runtimePrefs.getString(incompatibleKey, null)
        val remoteVersion = fetchLatestMavenReleaseVersion(artifactId) ?: return

        if (remoteVersion == installedVersion || remoteVersion == skippedVersion) return
        if (compareSemanticVersions(remoteVersion, installedVersion) <= 0) return

        val updated = installPackageFromRemoteAar(
            artifactId = artifactId,
            version = remoteVersion,
            abi = abi,
            zipEntryFileName = if (isPython) "libpython.zip.so" else "libffmpeg.zip.so",
            targetDir = if (isPython) pythonDir else ffmpegDir,
            requiredRelativeFile = if (isPython) REQUIRED_PYTHON_SO else REQUIRED_FFMPEG_SO,
            ytdlSizePrefKey = if (isPython) "pythonLibVersion" else "ffmpegLibVersion",
            nativeZipFileName = if (isPython) "libpython.zip.so" else "libffmpeg.zip.so",
            versionPrefKey = installedKey
        )
        if (!updated) {
            // Remember if a major version changed ABI sonames so we keep the working runtime
            runtimePrefs.edit().putString(incompatibleKey, remoteVersion).apply()
        }
    }

    private fun fetchLatestMavenReleaseVersion(artifactId: String): String? {
        val url = "$MAVEN_GROUP_BASE/$artifactId/maven-metadata.xml"
        val req = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        return runCatching {
            downloadClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val xml = resp.body?.string().orEmpty()
                RELEASE_TAG_REGEX.find(xml)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    private fun compareSemanticVersions(a: String, b: String): Int {
        val partsA = a.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val partsB = b.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(partsA.size, partsB.size)
        for (i in 0 until maxLen) {
            val va = partsA.getOrElse(i) { 0 }
            val vb = partsB.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    // ------------------------------------------------------------------ Remote AAR Single-ABI Extractor

    private fun installPackageFromRemoteAar(
        artifactId: String,
        version: String,
        abi: String,
        zipEntryFileName: String,
        targetDir: File,
        requiredRelativeFile: String,
        ytdlSizePrefKey: String,
        nativeZipFileName: String,
        versionPrefKey: String
    ): Boolean {
        val aarUrl = "$MAVEN_GROUP_BASE/$artifactId/$version/$artifactId-$version.aar"
        if (!InputSanitizer.isSafeHttpsUrl(aarUrl, ALLOWED_RUNTIME_HOSTS)) return false
        val entryPath = "jni/$abi/$zipEntryFileName"
        val tempZip = File.createTempFile("${artifactId}_${abi}_", ".zip", appContext.cacheDir)
        val stagingDir = File(packagesDir, "${targetDir.name}_staging")

        return try {
            val extractedOk = downloadSingleEntryFromRemoteZip(aarUrl, entryPath, tempZip)
            if (!extractedOk || tempZip.length() <= 0L) return false

            if (stagingDir.exists()) stagingDir.deleteRecursively()
            stagingDir.mkdirs()

            // ZipUtils.unzip(File, File) restores Unix symlinks via Os.symlink
            ZipUtils.unzip(tempZip, stagingDir)

            // Verify ABI soname compatibility with the launcher stub in nativeLibraryDir
            if (!File(stagingDir, requiredRelativeFile).exists()) {
                stagingDir.deleteRecursively()
                return false
            }

            if (!packagesDir.exists()) packagesDir.mkdirs()
            if (targetDir.exists()) targetDir.deleteRecursively()
            if (!stagingDir.renameTo(targetDir)) {
                stagingDir.copyRecursively(targetDir, overwrite = true)
                stagingDir.deleteRecursively()
            }

            syncLibrarySizeMarker(ytdlSizePrefKey, nativeZipFileName)
            runtimePrefs.edit().putString(versionPrefKey, version).commit()
            true
        } catch (_: Throwable) {
            stagingDir.deleteRecursively()
            false
        } finally {
            tempZip.delete()
        }
    }

    private data class ZipEntryMeta(
        val method: Int,
        val crc32: Long,
        val compressedSize: Long,
        val uncompressedSize: Long,
        val localHeaderOffset: Long
    )

    private fun downloadSingleEntryFromRemoteZip(
        zipUrl: String,
        targetEntryPath: String,
        destFile: File
    ): Boolean {
        val headReq = Request.Builder()
            .url(zipUrl)
            .head()
            .header("User-Agent", USER_AGENT)
            .build()
        val totalLen = downloadClient.newCall(headReq).execute().use { resp ->
            if (!resp.isSuccessful) return false
            resp.header("Content-Length")?.toLongOrNull() ?: -1L
        }
        if (totalLen <= 22L) return false

        val tailSize = minOf(65_557L, totalLen).toInt()
        val tailStart = totalLen - tailSize
        val tailBytes = fetchByteRange(zipUrl, tailStart, totalLen - 1L) ?: return false

        var eocdPos = -1
        for (i in (tailBytes.size - 22) downTo 0) {
            if (readU32Le(tailBytes, i) == EOCD_SIG) {
                eocdPos = i
                break
            }
        }
        if (eocdPos < 0) return false

        val cdSize = readU32Le(tailBytes, eocdPos + 12).toInt()
        val cdOffset = readU32Le(tailBytes, eocdPos + 16)
        if (cdSize <= 0 || cdOffset < 0L || cdOffset + cdSize > totalLen) return false

        val cdBytes = if (cdOffset >= tailStart) {
            val startInTail = (cdOffset - tailStart).toInt()
            tailBytes.copyOfRange(startInTail, startInTail + cdSize)
        } else {
            fetchByteRange(zipUrl, cdOffset, cdOffset + cdSize - 1L) ?: return false
        }

        val entryMeta = findCentralDirectoryEntry(cdBytes, targetEntryPath) ?: return false
        if (entryMeta.compressedSize <= 0L ||
            entryMeta.uncompressedSize <= 0L ||
            entryMeta.compressedSize > MAX_AAR_ENTRY_BYTES ||
            entryMeta.uncompressedSize > MAX_AAR_ENTRY_BYTES
        ) {
            return false
        }
        val rangeEnd = minOf(
            totalLen - 1L,
            entryMeta.localHeaderOffset + 30L + 512L + entryMeta.compressedSize
        )

        val rangeReq = Request.Builder()
            .url(zipUrl)
            .header("User-Agent", USER_AGENT)
            .header("Range", "bytes=${entryMeta.localHeaderOffset}-$rangeEnd")
            .build()

        downloadClient.newCall(rangeReq).execute().use { resp ->
            if (resp.code != 206 && resp.code != 200) return false
            val stream = resp.body?.byteStream() ?: return false

            val localHeader = ByteArray(30)
            readExact(stream, localHeader, 30)
            if (readU32Le(localHeader, 0) != LFH_SIG) return false
            val fileNameLen = readU16Le(localHeader, 26)
            val extraLen = readU16Le(localHeader, 28)
            skipExact(stream, (fileNameLen + extraLen).toLong())

            val bounded = BoundedInputStream(stream, entryMeta.compressedSize)
            val inflater = if (entryMeta.method == 8) Inflater(true) else null
            try {
                val payloadStream: InputStream = if (inflater != null) {
                    InflaterInputStream(bounded, inflater, 32 * 1024)
                } else {
                    if (entryMeta.method != 0) return false
                    bounded
                }

                val crc = CRC32()
                var written = 0L
                val buf = ByteArray(64 * 1024)
                FileOutputStream(destFile).use { out ->
                    while (true) {
                        val n = payloadStream.read(buf)
                        if (n <= 0) break
                        written += n
                        if (written > MAX_AAR_ENTRY_BYTES) return false
                        out.write(buf, 0, n)
                        crc.update(buf, 0, n)
                    }
                }
                return written == entryMeta.uncompressedSize &&
                    (crc.value and 0xFFFFFFFFL) == entryMeta.crc32
            } finally {
                inflater?.end()
            }
        }
    }

    private fun findCentralDirectoryEntry(cdBytes: ByteArray, targetName: String): ZipEntryMeta? {
        var pos = 0
        while (pos + 46 <= cdBytes.size) {
            if (readU32Le(cdBytes, pos) != CD_SIG) break
            val method = readU16Le(cdBytes, pos + 10)
            val crc32 = readU32Le(cdBytes, pos + 16)
            val compSize = readU32Le(cdBytes, pos + 20)
            val uncompSize = readU32Le(cdBytes, pos + 24)
            val nameLen = readU16Le(cdBytes, pos + 28)
            val extraLen = readU16Le(cdBytes, pos + 30)
            val commentLen = readU16Le(cdBytes, pos + 32)
            val localHeaderOffset = readU32Le(cdBytes, pos + 42)
            if (pos + 46 + nameLen > cdBytes.size) break

            val entryName = String(cdBytes, pos + 46, nameLen, Charsets.UTF_8)
            if (entryName == targetName) {
                return ZipEntryMeta(
                    method = method,
                    crc32 = crc32,
                    compressedSize = compSize,
                    uncompressedSize = uncompSize,
                    localHeaderOffset = localHeaderOffset
                )
            }
            pos += 46 + nameLen + extraLen + commentLen
        }
        return null
    }

    private fun fetchByteRange(url: String, startInclusive: Long, endInclusive: Long): ByteArray? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Range", "bytes=$startInclusive-$endInclusive")
            .build()
        return runCatching {
            downloadClient.newCall(req).execute().use { resp ->
                if (resp.code != 206 && resp.code != 200) return@use null
                resp.body?.bytes()
            }
        }.getOrNull()
    }

    private fun readExact(input: InputStream, dst: ByteArray, count: Int) {
        var offset = 0
        while (offset < count) {
            val read = input.read(dst, offset, count - offset)
            if (read < 0) throw EOFException("Unexpected EOF while reading ZIP header")
            offset += read
        }
    }

    private fun skipExact(input: InputStream, bytesToSkip: Long) {
        var remaining = bytesToSkip
        val scratch = ByteArray(1024)
        while (remaining > 0L) {
            val toRead = minOf(remaining, scratch.size.toLong()).toInt()
            val n = input.read(scratch, 0, toRead)
            if (n < 0) throw EOFException("Unexpected EOF while skipping ZIP header")
            remaining -= n
        }
    }

    private fun readU16Le(buf: ByteArray, offset: Int): Int {
        return (buf[offset].toInt() and 0xFF) or
            ((buf[offset + 1].toInt() and 0xFF) shl 8)
    }

    private fun readU32Le(buf: ByteArray, offset: Int): Long {
        return (buf[offset].toLong() and 0xFFL) or
            ((buf[offset + 1].toLong() and 0xFFL) shl 8) or
            ((buf[offset + 2].toLong() and 0xFFL) shl 16) or
            ((buf[offset + 3].toLong() and 0xFFL) shl 24)
    }

    private class BoundedInputStream(
        private val delegate: InputStream,
        private var remaining: Long
    ) : InputStream() {
        override fun read(): Int {
            if (remaining <= 0L) return -1
            val b = delegate.read()
            if (b >= 0) remaining--
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (remaining <= 0L) return -1
            val maxRead = minOf(len.toLong(), remaining).toInt()
            val n = delegate.read(b, off, maxRead)
            if (n > 0) remaining -= n
            return n
        }
    }

    // ------------------------------------------------------------------ ABI & Network Triggers

    /**
     * Reads the ELF `e_machine` field directly from `nativeLibraryDir/libpython.so` so the
     * downloaded runtime archive always matches the exact ABI installed by Android PackageManager.
     */
    private fun detectNativeAbi(): String {
        val stub = File(appContext.applicationInfo.nativeLibraryDir, "libpython.so")
        if (stub.exists() && stub.length() >= 20L) {
            runCatching {
                RandomAccessFile(stub, "r").use { raf ->
                    val hdr = ByteArray(20)
                    raf.readFully(hdr)
                    if (hdr[0] == 0x7F.toByte() &&
                        hdr[1] == 'E'.code.toByte() &&
                        hdr[2] == 'L'.code.toByte() &&
                        hdr[3] == 'F'.code.toByte()
                    ) {
                        return when (readU16Le(hdr, 18)) {
                            183 -> "arm64-v8a"
                            40 -> "armeabi-v7a"
                            62 -> "x86_64"
                            3 -> "x86"
                            else -> fallbackAbi()
                        }
                    }
                }
            }
        }
        return fallbackAbi()
    }

    private fun fallbackAbi(): String {
        val supported = setOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
        return Build.SUPPORTED_ABIS.firstOrNull { it in supported } ?: "arm64-v8a"
    }

    private fun registerNetworkCallbackOnce() {
        if (!networkCallbackRegistered.compareAndSet(false, true)) return
        runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    val missingAny = !isPythonInstalled() || !isYtDlpInstalled() || !isFfmpegInstalled()
                    val lastCheck = runtimePrefs.getLong(KEY_LAST_UPDATE_CHECK_MS, 0L)
                    val updateDue = (System.currentTimeMillis() - lastCheck) >= AUTO_UPDATE_INTERVAL_MS
                    if (missingAny || updateDue) {
                        scope.launch {
                            runCatching { syncAllComponents(checkRemoteUpdates = updateDue) }
                        }
                    }
                }
            })
        }
    }

    private fun startPeriodicAutoUpdateLoopOnce() {
        if (!periodicLoopStarted.compareAndSet(false, true)) return
        scope.launch {
            while (isActive) {
                delay(AUTO_UPDATE_INTERVAL_MS)
                runCatching { syncAllComponents(checkRemoteUpdates = true) }
            }
        }
    }

    companion object {
        private const val BASE_RUNTIME_VERSION = "0.18.1"
        private const val MAVEN_GROUP_BASE =
            "https://repo1.maven.org/maven2/io/github/junkfood02/youtubedl-android"
        private const val YTDLP_LATEST_API_URL =
            "https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest"
        private const val DIRECT_LATEST_YTDLP_URL =
            "https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp"

        private const val REQUIRED_PYTHON_SO = "usr/lib/libpython3.12.so.1.0"
        private const val REQUIRED_FFMPEG_SO = "usr/lib/libavcodec.so.61"
        private const val MIN_VALID_YTDLP_BYTES = 100_000L
        private const val MAX_YTDLP_BYTES = 40L * 1024L * 1024L
        private const val MAX_AAR_ENTRY_BYTES = 120L * 1024L * 1024L
        private val ALLOWED_RUNTIME_HOSTS = setOf(
            "repo1.maven.org",
            "api.github.com",
            "github.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com"
        )

        private const val PREFS_RUNTIME = "jellybeat_runtime_components"
        private const val PREFS_YTDL_LIBRARY = "youtubedl-android"
        private const val KEY_PYTHON_VERSION = "python_pkg_version"
        private const val KEY_FFMPEG_VERSION = "ffmpeg_pkg_version"
        private const val KEY_PYTHON_SKIPPED_VERSION = "python_skipped_version"
        private const val KEY_FFMPEG_SKIPPED_VERSION = "ffmpeg_skipped_version"
        private const val KEY_YTDLP_TAG = "ytdlp_tag"
        private const val KEY_LAST_UPDATE_CHECK_MS = "last_update_check_ms"

        private const val AUTO_UPDATE_INTERVAL_MS = 6L * 60 * 60 * 1000L
        private const val USER_AGENT = "JellyBeat-Android/2.0"

        private const val EOCD_SIG = 0x06054B50L
        private const val CD_SIG = 0x02014B50L
        private const val LFH_SIG = 0x04034B50L
        private val RELEASE_TAG_REGEX = Regex("""<release>([^<]+)</release>""")

        @Volatile
        private var instance: RuntimeComponentsManager? = null

        fun getInstance(context: Context): RuntimeComponentsManager {
            return instance ?: synchronized(this) {
                instance ?: RuntimeComponentsManager(context.applicationContext).also { instance = it }
            }
        }
    }
}
