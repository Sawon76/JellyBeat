package com.example.ui.theme

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import com.example.R

enum class AppIconPreset(
    val id: String,
    val label: String,
    val aliasClassName: String,
    @DrawableRes val previewRes: Int,
    @DrawableRes val notificationSmallIconRes: Int
) {
    CLASSIC(
        id = "classic",
        label = "Classic",
        aliasClassName = "com.example.MainActivityClassic",
        previewRes = R.drawable.ic_app_icon_classic_preview,
        notificationSmallIconRes = R.mipmap.ic_launcher
    ),
    SUNSET(
        id = "sunset",
        label = "Sunset",
        aliasClassName = "com.example.MainActivitySunset",
        previewRes = R.drawable.ic_app_icon_sunset_preview,
        notificationSmallIconRes = R.mipmap.ic_launcher_sunset
    ),
    MIDNIGHT(
        id = "midnight",
        label = "Midnight",
        aliasClassName = "com.example.MainActivityMidnight",
        previewRes = R.drawable.ic_app_icon_midnight_preview,
        notificationSmallIconRes = R.mipmap.ic_launcher_midnight
    ),
    MONO(
        id = "mono",
        label = "Mono",
        aliasClassName = "com.example.MainActivityMono",
        previewRes = R.drawable.ic_app_icon_mono_preview,
        notificationSmallIconRes = R.mipmap.ic_launcher_mono
    ),
    MINT(
        id = "mint",
        label = "Mint",
        aliasClassName = "com.example.MainActivityMint",
        previewRes = R.drawable.ic_app_icon_mint_preview,
        notificationSmallIconRes = R.mipmap.ic_launcher_mint
    );

    companion object {
        val DEFAULT = CLASSIC

        fun fromId(id: String?): AppIconPreset {
            return entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: DEFAULT
        }
    }
}

/**
 * Switches JellyBeat's launcher icon (app drawer, home screen shortcuts, and recent apps)
 * by enabling the selected `<activity-alias>` and disabling the others with `DONT_KILL_APP`.
 */
object AppIconManager {

    fun getActiveIcon(context: Context): AppIconPreset {
        val pm = context.packageManager
        val pkg = context.packageName
        AppIconPreset.entries.forEach { preset ->
            val state = pm.getComponentEnabledSetting(ComponentName(pkg, preset.aliasClassName))
            if (state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                return preset
            }
        }
        return AppIconPreset.DEFAULT
    }

    fun applyIcon(context: Context, target: AppIconPreset) {
        val pm = context.packageManager
        val pkg = context.packageName
        // Enable the target first so there is never a moment with zero launcher entries.
        val targetComponent = ComponentName(pkg, target.aliasClassName)
        if (pm.getComponentEnabledSetting(targetComponent) != PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
            pm.setComponentEnabledSetting(
                targetComponent,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
        }
        AppIconPreset.entries
            .filter { it != target }
            .forEach { other ->
                val comp = ComponentName(pkg, other.aliasClassName)
                if (pm.getComponentEnabledSetting(comp) != PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
                    pm.setComponentEnabledSetting(
                        comp,
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP
                    )
                }
            }
    }
}
