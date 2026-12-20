package com.example.data.remote

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.StatFs

enum class SmartDownloadBlockReason {
    OK,
    WIFI_REQUIRED,
    LOW_BATTERY,
    LOW_STORAGE,
    STORAGE_CAP_REACHED
}

object SmartDownloadDeviceGuard {
    private const val MIN_FREE_BYTES = 1L * 1024L * 1024L * 1024L // 1 GB
    private const val MIN_FREE_PERCENT = 0.10
    private const val MIN_BATTERY_PERCENT = 20

    fun checkEligibility(
        context: Context,
        wifiOnly: Boolean,
        maxStorageGb: Float,
        currentSmartBytes: Long,
        requireChargingForSchedule: Boolean = false
    ): SmartDownloadBlockReason {
        if (!isNetworkAllowed(context, wifiOnly)) {
            return SmartDownloadBlockReason.WIFI_REQUIRED
        }
        val (batteryPct, isCharging) = readBatteryState(context)
        if (requireChargingForSchedule && !isCharging) {
            return SmartDownloadBlockReason.LOW_BATTERY
        }
        if (batteryPct in 0 until MIN_BATTERY_PERCENT && !isCharging) {
            return SmartDownloadBlockReason.LOW_BATTERY
        }
        if (!hasSufficientDiskSpace(context)) {
            return SmartDownloadBlockReason.LOW_STORAGE
        }
        val capBytes = (maxStorageGb.toDouble() * 1024.0 * 1024.0 * 1024.0).toLong()
        if (capBytes > 0L && currentSmartBytes >= capBytes) {
            return SmartDownloadBlockReason.STORAGE_CAP_REACHED
        }
        return SmartDownloadBlockReason.OK
    }

    private fun isNetworkAllowed(context: Context, wifiOnly: Boolean): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        if (!wifiOnly) return true
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    private fun readBatteryState(context: Context): Pair<Int, Boolean> {
        val intent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull() ?: return 100 to true
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt() else 100
        return pct to isCharging
    }

    private fun hasSufficientDiskSpace(context: Context): Boolean {
        return runCatching {
            val stat = StatFs(context.filesDir.absolutePath)
            val available = stat.availableBytes
            val total = stat.totalBytes.coerceAtLeast(1L)
            available >= MIN_FREE_BYTES && (available.toDouble() / total.toDouble()) >= MIN_FREE_PERCENT
        }.getOrDefault(true)
    }
}
