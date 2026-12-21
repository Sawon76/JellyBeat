package com.example.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.MainActivity
import com.example.R
import com.example.data.remote.SharedHttpClient
import com.example.security.InputSanitizer
import com.example.ui.theme.AppIconManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class AppUpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val releaseNotes: String
)

data class AppUpdateUiState(
    val availableUpdate: AppUpdateInfo? = null,
    val isDownloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val downloadedApkPath: String? = null,
    val needsInstallPermission: Boolean = false,
    val errorMessage: String? = null
)

enum class InstallLaunchResult {
    LAUNCHED,
    NEEDS_PERMISSION,
    FAILED
}

/**
 * Checks Supabase (`app_updates` table) for newer JellyBeat builds, posts a one-time notification
 * when a new versionCode > BuildConfig.VERSION_CODE appears, and downloads + installs the APK
 * directly inside the app via FileProvider without opening a browser.
 */
class AppUpdateManager(private val context: Context) {

    private val appContext = context.applicationContext

    private val downloadClient: OkHttpClient = SharedHttpClient.fast.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private fun updatesDir(): File {
        return File(appContext.cacheDir, "updates").apply { mkdirs() }
    }

    private fun apkFileFor(versionCode: Int): File {
        return File(updatesDir(), "jellybeat_v${versionCode}.apk")
    }

    fun getExistingDownloadedApk(versionCode: Int): File? {
        val file = apkFileFor(versionCode)
        return if (file.exists() && file.length() > 100_000L) file else null
    }

    suspend fun checkForUpdate(
        currentVersionCode: Int = BuildConfig.VERSION_CODE
    ): AppUpdateInfo? = withContext(Dispatchers.IO) {
        val baseUrl = BuildConfig.SUPABASE_URL.trim().trimEnd('/')
        val apiKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY.trim()

        if (baseUrl.isBlank() ||
            apiKey.isBlank() ||
            !InputSanitizer.isSafeHttpsUrl(baseUrl) ||
            baseUrl.contains("your-project.supabase.co", ignoreCase = true) ||
            apiKey.contains("YOUR_SUPABASE_PUBLISHABLE_KEY", ignoreCase = true)
        ) {
            return@withContext null
        }

        val url = "$baseUrl/rest/v1/app_updates" +
            "?select=version_code,version_name,apk_url,release_notes" +
            "&order=version_code.desc&limit=1"

        val request = Request.Builder()
            .url(url)
            .header("apikey", apiKey)
            .header("Authorization", "Bearer $apiKey")
            .header("Accept", "application/json")
            .build()

        val raw = runCatching {
            SharedHttpClient.fast.newCall(request).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        }.getOrNull() ?: return@withContext null

        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return@withContext null
        if (arr.length() == 0) return@withContext null
        val obj = arr.optJSONObject(0) ?: return@withContext null

        val remoteCode = obj.optInt("version_code", -1)
        val remoteName = obj.optString("version_name", "").trim()
        val apkUrl = obj.optString("apk_url", "").trim()
        val notes = obj.optString("release_notes", "").trim()

        if (remoteCode <= currentVersionCode) {
            // Current build is already up-to-date: clean old cached APKs and hide update option
            cleanOldApkFiles(currentVersionCode)
            return@withContext null
        }

        if (!InputSanitizer.isSafeHttpsUrl(apkUrl)) {
            return@withContext null
        }

        AppUpdateInfo(
            versionCode = remoteCode,
            versionName = remoteName.ifBlank { remoteCode.toString() },
            apkUrl = apkUrl,
            releaseNotes = notes
        )
    }

    private fun cleanOldApkFiles(currentVersionCode: Int) {
        runCatching {
            updatesDir().listFiles()?.forEach { file ->
                if (!file.name.contains("v${currentVersionCode + 1}")) {
                    file.delete()
                }
            }
        }
    }

    suspend fun downloadApk(
        update: AppUpdateInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long, progress: Float) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            if (!InputSanitizer.isSafeHttpsUrl(update.apkUrl)) {
                error("Update URL must use HTTPS")
            }
            val dest = apkFileFor(update.versionCode)
            val temp = File(updatesDir(), "jellybeat_v${update.versionCode}.apk.tmp")
            if (temp.exists()) temp.delete()

            val request = Request.Builder()
                .url(update.apkUrl)
                .header("User-Agent", "JellyBeat-Android/${BuildConfig.VERSION_NAME}")
                .build()

            downloadClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Download failed (HTTP ${response.code})")
                }
                val body = response.body ?: error("Empty download response")
                val totalBytes = body.contentLength()
                if (totalBytes > MAX_APK_BYTES) {
                    error("Update package exceeds maximum allowed size")
                }
                var downloaded = 0L
                val buffer = ByteArray(32 * 1024)
                var lastEmitTime = 0L

                body.byteStream().use { input ->
                    FileOutputStream(temp).use { output ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            downloaded += read
                            if (downloaded > MAX_APK_BYTES) {
                                error("Update package exceeds maximum allowed size")
                            }
                            output.write(buffer, 0, read)
                            val now = System.currentTimeMillis()
                            if (now - lastEmitTime >= 80L || read == 0) {
                                lastEmitTime = now
                                val progress = if (totalBytes > 0L) {
                                    (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                } else {
                                    0f
                                }
                                onProgress(downloaded, totalBytes, progress)
                            }
                        }
                        output.flush()
                    }
                }
                onProgress(downloaded, totalBytes, 1f)
            }

            if (!verifyDownloadedApkMatchesApp(temp)) {
                temp.delete()
                error("Update package signature verification failed")
            }

            if (dest.exists()) dest.delete()
            if (!temp.renameTo(dest)) {
                temp.copyTo(dest, overwrite = true)
                temp.delete()
            }
            dest
        }
    }

    @Suppress("DEPRECATION")
    private fun verifyDownloadedApkMatchesApp(apkFile: File): Boolean {
        return runCatching {
            val pm = appContext.packageManager
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                PackageManager.GET_SIGNATURES
            }
            val archiveInfo = pm.getPackageArchiveInfo(apkFile.absolutePath, flags) ?: return@runCatching false
            if (archiveInfo.packageName != appContext.packageName) return@runCatching false

            val installedInfo = pm.getPackageInfo(appContext.packageName, flags)
            val archiveDigests = extractSigningDigests(archiveInfo)
            val installedDigests = extractSigningDigests(installedInfo)
            archiveDigests.isNotEmpty() && archiveDigests.any { it in installedDigests }
        }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    private fun extractSigningDigests(info: android.content.pm.PackageInfo): Set<String> {
        val sigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo ?: return emptySet()
            if (signingInfo.hasMultipleSigners()) signingInfo.apkContentsSigners else signingInfo.signingCertificateHistory
        } else {
            info.signatures
        } ?: return emptySet()
        val md = MessageDigest.getInstance("SHA-256")
        return sigs.mapTo(HashSet()) { sig ->
            md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
        }
    }

    fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            appContext.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun launchInstall(apkFile: File): InstallLaunchResult {
        if (!apkFile.exists()) return InstallLaunchResult.FAILED

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${appContext.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { appContext.startActivity(permIntent) }
            return InstallLaunchResult.NEEDS_PERMISSION
        }

        return runCatching {
            val apkUri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(installIntent)
            InstallLaunchResult.LAUNCHED
        }.getOrElse { InstallLaunchResult.FAILED }
    }

    fun postFirstTimeUpdateNotification(update: AppUpdateInfo) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        ensureNotificationChannel()

        val openSettingsIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_SETTINGS, true)
        }
        val pendingIntent = PendingIntent.getActivity(
            appContext,
            UPDATE_NOTIFICATION_ID,
            openSettingsIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val bodyText = update.releaseNotes.ifBlank {
            "A new version of JellyBeat is ready. Tap to update inside Settings."
        }

        val notification = NotificationCompat.Builder(appContext, UPDATE_CHANNEL_ID)
            .setSmallIcon(AppIconManager.getActiveIcon(appContext).notificationSmallIconRes)
            .setContentTitle("JellyBeat v${update.versionName} Available")
            .setContentText(bodyText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(appContext).notify(UPDATE_NOTIFICATION_ID, notification)
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                UPDATE_CHANNEL_ID,
                "App Updates",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notifies once when a newer version of JellyBeat is available"
            }
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        const val EXTRA_OPEN_SETTINGS = "extra_open_settings"
        private const val UPDATE_CHANNEL_ID = "jellybeat_app_updates"
        private const val UPDATE_NOTIFICATION_ID = 7021
        private const val MAX_APK_BYTES = 120L * 1024L * 1024L // 120 MB safety cap
    }
}
