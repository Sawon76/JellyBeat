package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

enum class ShadeThemePreset(val id: String, val label: String, val isDark: Boolean) {
    CALM("calm", "Calm Dark", true),
    CALM_LIGHT("calm_light", "Calm Light", false),
    GRAPHITE("graphite", "Graphite", true),
    NORD("nord", "Nord", true),
    PASTEL("pastel", "Pastel", false),
    SNOW("snow", "Snow", false);

    companion object {
        fun fromId(id: String): ShadeThemePreset = entries.firstOrNull { it.id == id } ?: CALM
    }
}

enum class AccentPreset(val id: String, val label: String, val color: Color?, val onAccent: Color?) {
    DEFAULT("default", "Sage", null, null),
    EMERALD("emerald", "Emerald", Color(0xFF4CA07A), Color(0xFF002F1D)),
    VOLT("volt", "Volt", Color(0xFFDDFF47), Color(0xFF0F0D0B)),
    CORAL("coral", "Coral", Color(0xFFFF5C3A), Color(0xFFF3EDE4)),
    ICE("ice", "Ice", Color(0xFF7CE0FF), Color(0xFF0F0D0B)),
    MAGENTA("magenta", "Magenta", Color(0xFFFF4FA3), Color(0xFFF3EDE4));

    companion object {
        fun fromId(id: String): AccentPreset = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

@Immutable
data class ShadeTokens(
    val isDark: Boolean,
    val bgBase: Color,
    val bgRaised: Color,
    val bgOverlay: Color,
    val bgSunken: Color,
    val bgElevated: Color,
    val bgHighest: Color = bgElevated,
    val fgPrimary: Color,
    val fgSecondary: Color,
    val fgTertiary: Color,
    val fgDisabled: Color,
    val hairlineSubtle: Color,
    val hairlineDefault: Color,
    val hairlineStrong: Color,
    val accent: Color,
    val onAccent: Color,
    val accentText: Color = accent,
    val accentBackground: AccentBackgroundPalette = AccentBackgroundEngine.buildAccentBackground(
        accent = accent,
        accentPreset = AccentPreset.DEFAULT,
        isDark = isDark,
        primaryText = fgPrimary,
        baseCardSurface = bgRaised
    ),
    val secondary: Color = if (isDark) Color(0xFFADCEBA) else Color(0xFF466555),
    val secondaryContainer: Color = if (isDark) Color(0xFF314F40) else Color(0xFFC8EBD6),
    val onSecondaryContainer: Color = if (isDark) Color(0xFF9FC0AC) else Color(0xFF4C6B5A),
    val statusError: Color,
    val statusWarning: Color,
    val statusSuccess: Color,
    val statusInfo: Color,
    val statusLive: Color
) {
    val accentGlow: Color get() = accent.copy(alpha = 0.20f)
    val accentTint: Color get() = accent.copy(alpha = 0.14f)
    val accentTintSoft: Color get() = accent.copy(alpha = 0.08f)
}

fun tokensFor(preset: ShadeThemePreset, accentPreset: AccentPreset = AccentPreset.DEFAULT): ShadeTokens {
    val base = when (preset) {
        ShadeThemePreset.CALM -> ShadeTokens(
            isDark = true,
            bgBase = Color(0xFF131313),
            bgRaised = Color(0xFF1C1B1B),
            bgOverlay = Color(0xFF201F1F),
            bgSunken = Color(0xFF0E0E0E),
            bgElevated = Color(0xFF2A2A2A),
            bgHighest = Color(0xFF353534),
            fgPrimary = Color(0xFFE5E2E1),
            fgSecondary = Color(0xFFBEC9C1),
            fgTertiary = Color(0xFF88938B),
            fgDisabled = Color(0xFF5A635D),
            hairlineSubtle = Color(0x1F3F4943),
            hairlineDefault = Color(0x4D3F4943),
            hairlineStrong = Color(0x8A3F4943),
            accent = Color(0xFF83D7AE),
            onAccent = Color(0xFF003824),
            secondary = Color(0xFFADCEBA),
            secondaryContainer = Color(0xFF314F40),
            onSecondaryContainer = Color(0xFF9FC0AC),
            statusError = Color(0xFFFFB4AB),
            statusWarning = Color(0xFFFFD180),
            statusSuccess = Color(0xFF83D7AE),
            statusInfo = Color(0xFF9FC0AC),
            statusLive = Color(0xFFFFB3B4)
        )
        ShadeThemePreset.CALM_LIGHT -> ShadeTokens(
            isDark = false,
            bgBase = Color(0xFFFCF9F8),
            bgRaised = Color(0xFFF6F3F2),
            bgOverlay = Color(0xFFF0EDEC),
            bgSunken = Color(0xFFE5E2E1),
            bgElevated = Color(0xFFEBE7E7),
            bgHighest = Color(0xFFE5E2E1),
            fgPrimary = Color(0xFF1C1B1B),
            fgSecondary = Color(0xFF3F4943),
            fgTertiary = Color(0xFF6F7A72),
            fgDisabled = Color(0xFF9AA39C),
            hairlineSubtle = Color(0x1F6F7A72),
            hairlineDefault = Color(0x4DBEC9C1),
            hairlineStrong = Color(0x8A6F7A72),
            accent = Color(0xFF016948),
            onAccent = Color(0xFFFFFFFF),
            secondary = Color(0xFF466555),
            secondaryContainer = Color(0xFFC8EBD6),
            onSecondaryContainer = Color(0xFF4C6B5A),
            statusError = Color(0xFFBA1A1A),
            statusWarning = Color(0xFFB36B00),
            statusSuccess = Color(0xFF016948),
            statusInfo = Color(0xFF466555),
            statusLive = Color(0xFF924448)
        )
        ShadeThemePreset.GRAPHITE -> ShadeTokens(
            isDark = true,
            bgBase = Color(0xFF26282C),
            bgRaised = Color(0xFF2E3035),
            bgOverlay = Color(0xFF383B40),
            bgSunken = Color(0xFF1F2124),
            bgElevated = Color(0xFF42454B),
            fgPrimary = Color(0xFFFFFFFF),
            fgSecondary = Color(0xFFD5D8DD),
            fgTertiary = Color(0xFFA9AEB6),
            fgDisabled = Color(0xFF6F737A),
            hairlineSubtle = Color(0x1FFFFFFF),
            hairlineDefault = Color(0x2EFFFFFF),
            hairlineStrong = Color(0x42FFFFFF),
            accent = Color(0xFFFFD166),
            onAccent = Color(0xFF16171A),
            statusError = Color(0xFFFF8080),
            statusWarning = Color(0xFFFFC857),
            statusSuccess = Color(0xFF7FE3AA),
            statusInfo = Color(0xFF84D2FF),
            statusLive = Color(0xFFFF6B6B)
        )
        ShadeThemePreset.NORD -> ShadeTokens(
            isDark = true,
            bgBase = Color(0xFF2E3440),
            bgRaised = Color(0xFF353C4A),
            bgOverlay = Color(0xFF3B4252),
            bgSunken = Color(0xFF272C36),
            bgElevated = Color(0xFF434C5E),
            fgPrimary = Color(0xFFECEFF4),
            fgSecondary = Color(0xFFB4BCCB),
            fgTertiary = Color(0xFF848EA1),
            fgDisabled = Color(0xFF5D6679),
            hairlineSubtle = Color(0x12D8DEE9),
            hairlineDefault = Color(0x1CD8DEE9),
            hairlineStrong = Color(0x2BD8DEE9),
            accent = Color(0xFF88C0D0),
            onAccent = Color(0xFF2E3440),
            statusError = Color(0xFFD8737D),
            statusWarning = Color(0xFFEBCB8B),
            statusSuccess = Color(0xFFA3BE8C),
            statusInfo = Color(0xFF81A1C1),
            statusLive = Color(0xFFE06C75)
        )
        ShadeThemePreset.PASTEL -> ShadeTokens(
            isDark = false,
            bgBase = Color(0xFFF5F1FA),
            bgRaised = Color(0xFFFBF9FD),
            bgOverlay = Color(0xFFFFFFFF),
            bgSunken = Color(0xFFECE6F4),
            bgElevated = Color(0xFFFFFFFF),
            fgPrimary = Color(0xFF241F33),
            fgSecondary = Color(0xFF595270),
            fgTertiary = Color(0xFF857E99),
            fgDisabled = Color(0xFFBAB4C9),
            hairlineSubtle = Color(0x12241F33),
            hairlineDefault = Color(0x1C241F33),
            hairlineStrong = Color(0x2B241F33),
            accent = Color(0xFF6A4BC4),
            onAccent = Color(0xFFF5F1FA),
            statusError = Color(0xFFC4364A),
            statusWarning = Color(0xFFA2690A),
            statusSuccess = Color(0xFF2C8253),
            statusInfo = Color(0xFF2F72B0),
            statusLive = Color(0xFFD92B3A)
        )
        ShadeThemePreset.SNOW -> ShadeTokens(
            isDark = false,
            bgBase = Color(0xFFECEFF4),
            bgRaised = Color(0xFFF5F7FA),
            bgOverlay = Color(0xFFFFFFFF),
            bgSunken = Color(0xFFE2E6ED),
            bgElevated = Color(0xFFFFFFFF),
            fgPrimary = Color(0xFF232831),
            fgSecondary = Color(0xFF4C566A),
            fgTertiary = Color(0xFF737D90),
            fgDisabled = Color(0xFFAEB5C2),
            hairlineSubtle = Color(0x12232831),
            hairlineDefault = Color(0x1C232831),
            hairlineStrong = Color(0x2B232831),
            accent = Color(0xFF46699A),
            onAccent = Color(0xFFECEFF4),
            statusError = Color(0xFFB23A48),
            statusWarning = Color(0xFF9A6A10),
            statusSuccess = Color(0xFF3F7D4E),
            statusInfo = Color(0xFF3B6EA8),
            statusLive = Color(0xFFC8323F)
        )
    }

    val resolvedBase = if (accentPreset.color != null && accentPreset.onAccent != null) {
        val adjustedAccent = if (!base.isDark && accentPreset == AccentPreset.VOLT) {
            Color(0xFF6A8A00)
        } else {
            accentPreset.color
        }
        base.copy(accent = adjustedAccent)
    } else {
        base
    }

    val bgPalette = AccentBackgroundEngine.buildAccentBackground(
        accent = resolvedBase.accent,
        accentPreset = accentPreset,
        isDark = resolvedBase.isDark,
        primaryText = resolvedBase.fgPrimary,
        baseCardSurface = resolvedBase.bgRaised
    )

    return if (resolvedBase.isDark) {
        resolvedBase.copy(
            bgBase = bgPalette.bgBottom,
            bgRaised = bgPalette.cardSurface,
            hairlineSubtle = bgPalette.cardBorder,
            onAccent = bgPalette.onAccent,
            accentText = bgPalette.accentText,
            accentBackground = bgPalette
        )
    } else {
        resolvedBase.copy(
            onAccent = bgPalette.onAccent,
            accentText = bgPalette.accentText,
            accentBackground = bgPalette
        )
    }
}
