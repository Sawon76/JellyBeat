package com.example.cloud

import android.content.Context
import java.util.UUID

/**
 * Generates and persists a random per-install identifier stored in a dedicated SharedPreferences
 * file (`jellybeat_install_id.xml`) that is explicitly excluded from Android Auto Backup and
 * device-to-device transfer (`backup_rules.xml` & `data_extraction_rules.xml`).
 *
 * Each app installation writes stats counters only under its own install ID so retries never
 * double-count and multi-device totals can be summed cleanly.
 */
class InstallIdStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getOrCreateInstallId(): String {
        val existing = prefs.getString(KEY_INSTALL_ID, null)?.trim()
        if (!existing.isNullOrBlank()) return existing
        val generated = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_INSTALL_ID, generated).apply()
        return generated
    }

    companion object {
        const val PREFS_NAME = "jellybeat_install_id"
        private const val KEY_INSTALL_ID = "install_id"
    }
}
