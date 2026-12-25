package com.example.ui.theme

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import androidx.annotation.RawRes
import com.example.R

enum class AppIconPreset(
    val id: String,
    val label: String,
    val aliasClassName: String,
    @DrawableRes val previewRes: Int,
    @DrawableRes val notificationSmallIconRes: Int,
    @RawRes val animationRes: Int
) {
    MINT_CHILL(
        id = "mint_chill",
        label = "Mint",
        aliasClassName = "com.example.MainActivityMintChill",
        previewRes = R.drawable.ic_app_icon_mint_chill_preview,
        notificationSmallIconRes = R.mipmap.ic_launcher,
        animationRes = R.raw.mascot_anim_mint
    ),
    OCEAN_CHILL(
        id = "ocean_chill",
        label = "Ocean",
        aliasClassName = "com.example.MainActivityOceanChill",
        previewRes = R.drawable.ic_app_icon_ocean_chill_preview,
        notificationSmallIconRes = R.mipmap.ic_launcher_ocean_chill,
        animationRes = R.raw.mascot_anim_ocean
    ),
    VIOLET_CHILL(
        id = "violet_chill",
        label = "Violet",
        aliasClassName = "com.example.MainActivityVioletChill",
        previewRes = R.drawable.ic_app_icon_violet_chill_preview,
        notificationSmallIconRes = R.mipmap.ic_launcher_violet_chill,
        animationRes = R.raw.mascot_anim_violet
    ),
    BERRY_CHILL(
        id = "berry_chill",
        label = "Berry",
        aliasClassName = "com.example.MainActivityBerryChill",
        previewRes = R.drawable.ic_app_icon_berry_chill_preview,
        notificationSmallIconRes = R.mipmap.ic_launcher_berry_chill,
        animationRes = R.raw.mascot_anim_berry
    );

    companion object {
        val DEFAULT = MINT_CHILL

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
