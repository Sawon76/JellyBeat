package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.provider.Settings
import androidx.core.graphics.ColorUtils

/**
 * Shared visual design tokens applied consistently across Notification, Lock Screen,
 * Home Screen Widgets (Compact 4x1, Standard 4x2, Large 4x3), and Android Auto.
 *
 * Matches the reference Material 3 full-bleed art card:
 *   - Card radius: 28dp (follows system_app_widget_background_radius on Android 12+)
 *   - Inner chip / art / squircle play button radius: 16dp
 *   - Spacing scale: 4 / 8 / 12 / 16 / 24dp
 *   - Typography: title 16sp Medium, artist 14sp Regular (80% white), chip 12sp Medium
 */
object MediaSurfaceTokens {
    const val CARD_CORNER_RADIUS_DP = 28f
    const val INNER_CORNER_RADIUS_DP = 16f
    const val SPACE_XS_DP = 4
    const val SPACE_SM_DP = 8
    const val SPACE_MD_DP = 12
    const val SPACE_LG_DP = 16
    const val SPACE_XL_DP = 24

    const val TITLE_SP = 16f
    const val ARTIST_SP = 14f
    const val CHIP_SP = 12f

    const val MAX_WIDGET_ART_PX = 512

    // Default Material 3 tonal blue matching the reference notification card
    const val DEFAULT_TONAL_CONTAINER = 0xFFD0E4FF.toInt()
    const val DEFAULT_ON_TONAL_CONTAINER = 0xFF062E56.toInt()
    const val DEFAULT_CARD_FALLBACK_TOP = 0xFF202A36.toInt()
    const val DEFAULT_CARD_FALLBACK_BOTTOM = 0xFF10151C.toInt()
    const val SCRIM_TOP_ARGB = 0x1F000000
    const val SCRIM_MID_ARGB = 0x66000000
    const val SCRIM_BOTTOM_ARGB = 0xBA000000.toInt() // ~73% black for >= 4.5:1 white text contrast

    const val TEXT_PRIMARY_WHITE = 0xFFFFFFFF.toInt()
    const val TEXT_SECONDARY_WHITE_80 = 0xCCFFFFFF.toInt()
    const val PROGRESS_REMAINING_WHITE_35 = 0x59FFFFFF

    data class SurfacePalette(
        val tonalContainer: Int,
        val onTonalContainer: Int,
        val accentTint: Int,
        val fallbackBgTop: Int,
        val fallbackBgBottom: Int,
        val surfaceContainer: Int = 0xFF1D242E.toInt(),
        val surfaceContainerHigh: Int = 0xFF283240.toInt(),
        val secondaryContainer: Int = 0x33FFFFFF
    )

    /**
     * Resolves Material 3 dynamic colors on Android 12+ when available, or derives a high-contrast
     * tonal palette from [artwork] (pure-Kotlin fast downsample, zero extra dependencies).
     */
    fun resolvePalette(context: Context, artwork: Bitmap?): SurfacePalette {
        // When album art is present, prefer album-art tonal derivation (Material You music suite)
        if (artwork != null && !artwork.isRecycled) {
            return extractTonalPaletteFromBitmap(artwork)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val dynamicContainer = runCatching {
                context.getColor(android.R.color.system_accent1_100)
            }.getOrNull()
            val dynamicOnContainer = runCatching {
                context.getColor(android.R.color.system_accent1_900)
            }.getOrNull()
            val dynamicAccent = runCatching {
                context.getColor(android.R.color.system_accent1_200)
            }.getOrNull()
            val dynamicBgTop = runCatching {
                context.getColor(android.R.color.system_neutral1_800)
            }.getOrNull()
            val dynamicBgBottom = runCatching {
                context.getColor(android.R.color.system_neutral1_900)
            }.getOrNull()
            if (dynamicContainer != null && dynamicOnContainer != null && dynamicAccent != null) {
                return SurfacePalette(
                    tonalContainer = dynamicContainer,
                    onTonalContainer = dynamicOnContainer,
                    accentTint = dynamicAccent,
                    fallbackBgTop = dynamicBgTop ?: DEFAULT_CARD_FALLBACK_TOP,
                    fallbackBgBottom = dynamicBgBottom ?: DEFAULT_CARD_FALLBACK_BOTTOM,
                    surfaceContainer = dynamicBgBottom ?: 0xFF1A2029.toInt(),
                    surfaceContainerHigh = dynamicBgTop ?: 0xFF252D38.toInt(),
                    secondaryContainer = 0x33FFFFFF
                )
            }
        }
        return extractTonalPaletteFromBitmap(null)
    }

    /**
     * Extracts a pleasant, accessible tonal palette directly from an album art bitmap.
     * Guarantees >= 4.5:1 contrast between [SurfacePalette.tonalContainer] and [SurfacePalette.onTonalContainer].
     */
    fun extractTonalPaletteFromBitmap(artwork: Bitmap?): SurfacePalette {
        if (artwork == null || artwork.width <= 0 || artwork.height <= 0) {
            return SurfacePalette(
                tonalContainer = DEFAULT_TONAL_CONTAINER,
                onTonalContainer = DEFAULT_ON_TONAL_CONTAINER,
                accentTint = DEFAULT_TONAL_CONTAINER,
                fallbackBgTop = DEFAULT_CARD_FALLBACK_TOP,
                fallbackBgBottom = DEFAULT_CARD_FALLBACK_BOTTOM,
                surfaceContainer = 0xFF1A222C.toInt(),
                surfaceContainerHigh = 0xFF263140.toInt(),
                secondaryContainer = 0x33FFFFFF
            )
        }
        val sampleStepX = (artwork.width / 12).coerceAtLeast(1)
        val sampleStepY = (artwork.height / 12).coerceAtLeast(1)
        var count = 0L
        val hsl = FloatArray(3)
        var bestHue = 212f
        var bestSat = 0f

        var y = 0
        while (y < artwork.height) {
            var x = 0
            while (x < artwork.width) {
                val px = artwork.getPixel(x, y)
                val r = Color.red(px)
                val g = Color.green(px)
                val b = Color.blue(px)
                count++
                ColorUtils.RGBToHSL(r, g, b, hsl)
                if (hsl[2] in 0.18f..0.82f && hsl[1] > bestSat) {
                    bestSat = hsl[1]
                    bestHue = hsl[0]
                }
                x += sampleStepX
            }
            y += sampleStepY
        }

        if (count == 0L) {
            return extractTonalPaletteFromBitmap(null)
        }
        val sat = bestSat.coerceIn(0.30f, 0.72f)
        val tonalContainer = ColorUtils.HSLToColor(floatArrayOf(bestHue, sat, 0.87f))
        val onTonal = ColorUtils.HSLToColor(floatArrayOf(bestHue, (sat * 0.85f).coerceIn(0.2f, 0.75f), 0.16f))
        val accent = ColorUtils.HSLToColor(floatArrayOf(bestHue, (sat * 1.05f).coerceIn(0.35f, 0.85f), 0.78f))
        val bgTop = ColorUtils.HSLToColor(floatArrayOf(bestHue, (sat * 0.62f).coerceAtMost(0.52f), 0.25f))
        val bgBottom = ColorUtils.HSLToColor(floatArrayOf(bestHue, (sat * 0.56f).coerceAtMost(0.46f), 0.15f))
        val surfaceContainer = ColorUtils.HSLToColor(floatArrayOf(bestHue, (sat * 0.52f).coerceAtMost(0.42f), 0.12f))
        val surfaceContainerHigh = ColorUtils.HSLToColor(floatArrayOf(bestHue, (sat * 0.58f).coerceAtMost(0.48f), 0.19f))
        val secondaryContainer = ColorUtils.setAlphaComponent(
            ColorUtils.HSLToColor(floatArrayOf(bestHue, sat, 0.90f)),
            48
        )

        return SurfacePalette(
            tonalContainer = tonalContainer,
            onTonalContainer = onTonal,
            accentTint = accent,
            fallbackBgTop = bgTop,
            fallbackBgBottom = bgBottom,
            surfaceContainer = surfaceContainer,
            surfaceContainerHigh = surfaceContainerHigh,
            secondaryContainer = secondaryContainer
        )
    }

    /**
     * Respects system reduced-motion / animator-duration-scale = 0 accessibility preference.
     */
    fun isReducedMotionEnabled(context: Context): Boolean {
        return runCatching {
            val scale = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1.0f
            )
            scale == 0f
        }.getOrDefault(false)
    }
}
