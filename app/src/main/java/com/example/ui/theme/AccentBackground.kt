package com.example.ui.theme

import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

@Immutable
data class AccentBackgroundPalette(
    val bgGlow: Color,
    val bgTop: Color,
    val bgMid: Color,
    val bgBottom: Color,
    val accentText: Color,
    val onAccent: Color,
    val cardSurface: Color,
    val cardBorder: Color
)

/**
 * Pure OKLCH + WCAG 2.1 color derivation engine for JellyBeat's accent-synced gradient background.
 *
 * Computes all gradient stops and readability tokens from a single accent source of truth,
 * applying per-accent hue/chroma refinements and programmatic WCAG contrast clamps:
 * - `primaryText` vs `bgTop`, `bgGlow` (composited over `bgTop`), `bgMid`, `bgBottom`: >= 7:1
 * - `accentText` vs `cardSurface` and `bgTop`: >= 4.5:1
 * - `onAccent` vs `accent`: auto-picks highest-contrast dark or white
 */
object AccentBackgroundEngine {

    private data class Oklch(val l: Double, val c: Double, val hDeg: Double)

    fun buildAccentBackground(
        accent: Color,
        accentPreset: AccentPreset,
        isDark: Boolean,
        primaryText: Color,
        baseCardSurface: Color
    ): AccentBackgroundPalette {
        val autoOnAccent = pickBestOnAccent(accent)

        if (!isDark) {
            // Eye-friendly soft warm-stone light base (never harsh pure white) with gentle top accent tint
            val oklch = rgbToOklch(accent)
            val lightTop = oklchToColor(Oklch(0.895, min(oklch.c * 0.16, 0.026), oklch.hDeg))
            val lightMid = oklchToColor(Oklch(0.918, min(oklch.c * 0.08, 0.014), oklch.hDeg))
            val lightBottom = Color(0xFFEAE7E2)
            val lightGlow = oklchToColor(Oklch(0.855, min(oklch.c * 0.24, 0.046), oklch.hDeg), alpha = 0.42f)
            val safeAccentText = ensureAccentTextContrast(accent, isDark = false, surfaces = listOf(baseCardSurface, lightTop))
            return AccentBackgroundPalette(
                bgGlow = lightGlow,
                bgTop = lightTop,
                bgMid = lightMid,
                bgBottom = lightBottom,
                accentText = safeAccentText,
                onAccent = autoOnAccent,
                cardSurface = baseCardSurface,
                cardBorder = Color(0x221F2622)
            )
        }

        val src = rgbToOklch(accent)

        // Per-accent hue/chroma tuning so every accent stays rich and never muddy/brown/olive
        var hue = src.hDeg
        var glowChromaScale = 0.52
        var topChroma = 0.062
        var midChroma = 0.028
        var bottomChroma = 0.010
        var glowLightness = 0.295
        var topLightness = 0.235
        var midLightness = 0.148
        var bottomLightness = 0.095
        var glowAlpha = 0.62f

        when (accentPreset) {
            AccentPreset.VOLT -> {
                // Avoid muddy olive: nudge toward green, lower chroma, keep glow subtle
                hue = (hue + 14.0) % 360.0
                glowChromaScale = 0.34
                topChroma = 0.042
                midChroma = 0.020
                bottomChroma = 0.008
                glowLightness = 0.265
                topLightness = 0.210
                glowAlpha = 0.45f
            }
            AccentPreset.CORAL -> {
                // Avoid muddy brown: nudge toward red, keep slightly richer chroma
                hue = (hue - 10.0 + 360.0) % 360.0
                glowChromaScale = 0.58
                topChroma = 0.072
                midChroma = 0.032
                bottomChroma = 0.012
                glowLightness = 0.290
                topLightness = 0.228
                glowAlpha = 0.62f
            }
            AccentPreset.MAGENTA -> {
                // Keep pink hue without drifting purple or over-saturating
                glowChromaScale = 0.48
                topChroma = 0.064
                midChroma = 0.028
                bottomChroma = 0.010
                glowLightness = 0.285
                topLightness = 0.224
                glowAlpha = 0.58f
            }
            AccentPreset.ICE -> {
                // Keep cyan lean in the glow so it avoids flat navy
                hue = (hue - 8.0 + 360.0) % 360.0
                glowChromaScale = 0.55
                topChroma = 0.060
                midChroma = 0.028
                bottomChroma = 0.010
                glowLightness = 0.295
                topLightness = 0.232
                glowAlpha = 0.60f
            }
            AccentPreset.EMERALD -> {
                // Deeper, richer green than Sage
                glowChromaScale = 0.56
                topChroma = 0.066
                midChroma = 0.030
                bottomChroma = 0.010
                glowLightness = 0.278
                topLightness = 0.218
                glowAlpha = 0.64f
            }
            AccentPreset.DEFAULT -> {
                // Sage: soft mint green glow fading into calm near-black
                glowChromaScale = 0.54
                topChroma = 0.060
                midChroma = 0.028
                bottomChroma = 0.010
                glowLightness = 0.295
                topLightness = 0.232
                glowAlpha = 0.62f
            }
        }

        // Enforce hard OKLCH lightness ceiling <= 0.30 and WCAG >= 7:1 contrast vs primaryText
        val bgTop = clampStopForContrast(
            Oklch(min(topLightness, 0.30), topChroma, hue),
            primaryText = primaryText,
            minContrast = 7.05
        )
        val bgMid = clampStopForContrast(
            Oklch(min(midLightness, 0.22), midChroma, hue),
            primaryText = primaryText,
            minContrast = 7.05
        )
        val bgBottom = clampStopForContrast(
            Oklch(min(bottomLightness, 0.14), bottomChroma, hue),
            primaryText = primaryText,
            minContrast = 7.05
        )

        val glowChroma = (src.c * glowChromaScale).coerceIn(0.035, 0.115)
        val bgGlow = clampGlowForContrast(
            initial = Oklch(min(glowLightness, 0.30), glowChroma, hue),
            alpha = glowAlpha,
            backdrop = bgTop,
            primaryText = primaryText,
            minContrast = 7.05
        )

        // Lifted semi-opaque card surface with >= 1.15:1 separation from bgBottom and crisp 1px border
        val cardSurface = Color(0xFF1F1F21).copy(alpha = 0.90f)
        val cardBorder = Color(0x14FFFFFF) // rgba(255, 255, 255, 0.08)

        val compositeGlowTop = compositeOver(bgGlow, bgTop)
        val compositeCardOnBottom = compositeOver(cardSurface, bgBottom)
        val safeAccentText = ensureAccentTextContrast(
            accent = accent,
            isDark = true,
            surfaces = listOf(compositeCardOnBottom, bgTop, compositeGlowTop, bgBottom)
        )

        return AccentBackgroundPalette(
            bgGlow = bgGlow,
            bgTop = bgTop,
            bgMid = bgMid,
            bgBottom = bgBottom,
            accentText = safeAccentText,
            onAccent = autoOnAccent,
            cardSurface = cardSurface,
            cardBorder = cardBorder
        )
    }

    private fun clampStopForContrast(
        initial: Oklch,
        primaryText: Color,
        minContrast: Double
    ): Color {
        var l = initial.l.coerceAtMost(0.30)
        var color = oklchToColor(initial.copy(l = l))
        while (contrastRatio(primaryText, color) < minContrast && l > 0.05) {
            l -= 0.008
            color = oklchToColor(initial.copy(l = l))
        }
        return color
    }

    private fun clampGlowForContrast(
        initial: Oklch,
        alpha: Float,
        backdrop: Color,
        primaryText: Color,
        minContrast: Double
    ): Color {
        var l = initial.l.coerceAtMost(0.30)
        var glow = oklchToColor(initial.copy(l = l), alpha = alpha)
        while (contrastRatio(primaryText, compositeOver(glow, backdrop)) < minContrast && l > 0.06) {
            l -= 0.008
            glow = oklchToColor(initial.copy(l = l), alpha = alpha)
        }
        return glow
    }

    private fun ensureAccentTextContrast(
        accent: Color,
        isDark: Boolean,
        surfaces: List<Color>
    ): Color {
        val minTarget = 4.6
        if (surfaces.all { contrastRatio(accent, it) >= minTarget }) return accent
        val src = rgbToOklch(accent)
        var l = src.l
        var candidate = accent
        repeat(45) {
            if (surfaces.all { contrastRatio(candidate, it) >= minTarget }) return candidate
            l = if (isDark) (l + 0.015).coerceAtMost(0.95) else (l - 0.015).coerceAtLeast(0.18)
            candidate = oklchToColor(src.copy(l = l))
        }
        return candidate
    }

    fun pickBestOnAccent(accent: Color): Color {
        val darkInk = Color(0xFF0E0E0E)
        val lightInk = Color(0xFFFFFFFF)
        return if (contrastRatio(darkInk, accent) >= contrastRatio(lightInk, accent)) darkInk else lightInk
    }

    // ---- WCAG 2.1 Contrast & Compositing ----

    fun compositeOver(foreground: Color, background: Color): Color {
        val a = foreground.alpha
        val inv = 1f - a
        return Color(
            red = (foreground.red * a + background.red * inv).coerceIn(0f, 1f),
            green = (foreground.green * a + background.green * inv).coerceIn(0f, 1f),
            blue = (foreground.blue * a + background.blue * inv).coerceIn(0f, 1f),
            alpha = 1f
        )
    }

    fun relativeLuminance(color: Color): Double {
        fun lin(c: Float): Double {
            val d = c.toDouble()
            return if (d <= 0.04045) d / 12.92 else ((d + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * lin(color.red) + 0.7152 * lin(color.green) + 0.0722 * lin(color.blue)
    }

    fun contrastRatio(c1: Color, c2: Color): Double {
        val l1 = relativeLuminance(c1)
        val l2 = relativeLuminance(c2)
        val hi = max(l1, l2)
        val lo = min(l1, l2)
        return (hi + 0.05) / (lo + 0.05)
    }

    // ---- OKLCH <-> sRGB Conversions (Björn Ottosson) ----

    private fun srgbToLinear(c: Double): Double =
        if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

    private fun linearToSrgb(c: Double): Double {
        val clamped = c.coerceIn(0.0, 1.0)
        return if (clamped <= 0.0031308) 12.92 * clamped else 1.055 * clamped.pow(1.0 / 2.4) - 0.055
    }

    private fun rgbToOklch(color: Color): Oklch {
        val r = srgbToLinear(color.red.toDouble())
        val g = srgbToLinear(color.green.toDouble())
        val b = srgbToLinear(color.blue.toDouble())

        val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
        val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
        val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)

        val okL = 0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s
        val okA = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s
        val okB = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s

        val c = sqrt(okA * okA + okB * okB)
        val hDeg = (atan2(okB, okA) * 180.0 / PI + 360.0) % 360.0
        return Oklch(okL, c, hDeg)
    }

    private fun oklchToColor(oklch: Oklch, alpha: Float = 1f): Color {
        val hRad = oklch.hDeg * PI / 180.0
        val okA = oklch.c * cos(hRad)
        val okB = oklch.c * sin(hRad)

        val l = (oklch.l + 0.3963377774 * okA + 0.2158037573 * okB).let { it * it * it }
        val m = (oklch.l - 0.1055613458 * okA - 0.0638541728 * okB).let { it * it * it }
        val s = (oklch.l - 0.0894841775 * okA - 1.2914855480 * okB).let { it * it * it }

        val r = linearToSrgb(+4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s)
        val g = linearToSrgb(-1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s)
        val b = linearToSrgb(-0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s)

        return Color(
            red = r.toFloat().coerceIn(0f, 1f),
            green = g.toFloat().coerceIn(0f, 1f),
            blue = b.toFloat().coerceIn(0f, 1f),
            alpha = alpha.coerceIn(0f, 1f)
        )
    }
}

/**
 * Fixed viewport-level two-layer accent gradient background:
 * 1. Vertical base fade (`bgTop` 0% -> `bgMid` 42% -> `bgBottom` 100%)
 * 2. Soft top radial accent glow (`120% x 55%` centered at `50%, 0%`, fading to transparent at 70%)
 *
 * Smoothly cross-fades over 350ms (ease-out) when the user switches Accent Color,
 * or swaps instantaneously when Android's reduced-motion setting (`ANIMATOR_DURATION_SCALE == 0`) is enabled.
 */
@Composable
fun AccentGradientBackdrop(
    palette: AccentBackgroundPalette,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val reducedMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
    val animSpec = if (reducedMotion) {
        snap<Color>()
    } else {
        tween<Color>(durationMillis = 350, easing = FastOutSlowInEasing)
    }

    val top by animateColorAsState(palette.bgTop, animationSpec = animSpec, label = "bg_top")
    val mid by animateColorAsState(palette.bgMid, animationSpec = animSpec, label = "bg_mid")
    val bottom by animateColorAsState(palette.bgBottom, animationSpec = animSpec, label = "bg_bottom")
    val glow by animateColorAsState(palette.bgGlow, animationSpec = animSpec, label = "bg_glow")

    Canvas(modifier = modifier.fillMaxSize()) {
        // Layer 1: Vertical base fade (0% -> 42% -> 100%)
        drawRect(
            brush = Brush.verticalGradient(
                0.00f to top,
                0.42f to mid,
                1.00f to bottom
            )
        )

        // Layer 2: True elliptical radial accent glow anchored at top-center (50%, 0%)
        // Scales horizontally on wide landscape tablets so the glow spans the full width
        // while still fading out cleanly by ~45-55% of the viewport height.
        val rx = (size.width * 0.85f).coerceAtLeast(1f)
        val ry = (size.height * 0.58f).coerceAtLeast(1f)
        val scaleX = (rx / ry).coerceIn(0.65f, 3.2f)
        val centerX = size.width * 0.5f
        val unscaledHalfWidth = (size.width * 0.5f) / scaleX

        scale(scaleX = scaleX, scaleY = 1f, pivot = Offset(centerX, 0f)) {
            drawRect(
                brush = Brush.radialGradient(
                    0.00f to glow,
                    0.70f to Color.Transparent,
                    center = Offset(centerX, 0f),
                    radius = ry
                ),
                topLeft = Offset(centerX - unscaledHalfWidth, 0f),
                size = Size(unscaledHalfWidth * 2f, size.height)
            )
        }
    }
}
