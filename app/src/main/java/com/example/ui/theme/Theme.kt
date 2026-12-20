package com.example.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

val LocalShadeTokens = compositionLocalOf { tokensFor(ShadeThemePreset.CALM, AccentPreset.DEFAULT) }

val ShadeShapes = Shapes(
    extraSmall = SquircleShape(SquircleTokens.Xs),
    small = SquircleShape(10.dp),
    medium = SquircleShape(SquircleTokens.Md),
    large = SquircleShape(SquircleTokens.Lg),
    extraLarge = SquircleShape(SquircleTokens.Xl)
)

@Composable
fun ShadeTubeTheme(
    themePreset: ShadeThemePreset = ShadeThemePreset.CALM,
    accentPreset: AccentPreset = AccentPreset.DEFAULT,
    content: @Composable () -> Unit
) {
    val tokens = remember(themePreset, accentPreset) {
        tokensFor(themePreset, accentPreset)
    }

    val colorScheme = remember(tokens) {
        if (tokens.isDark) {
            darkColorScheme(
                primary = tokens.accent,
                onPrimary = tokens.onAccent,
                primaryContainer = tokens.bgElevated,
                onPrimaryContainer = tokens.accentText,
                secondary = tokens.statusInfo,
                onSecondary = tokens.bgBase,
                secondaryContainer = tokens.bgOverlay,
                onSecondaryContainer = tokens.fgPrimary,
                tertiary = tokens.statusSuccess,
                onTertiary = tokens.bgBase,
                background = tokens.bgBase,
                onBackground = tokens.fgPrimary,
                surface = tokens.bgBase,
                onSurface = tokens.fgPrimary,
                surfaceVariant = tokens.bgRaised,
                onSurfaceVariant = tokens.fgSecondary,
                surfaceContainerLowest = tokens.bgSunken,
                surfaceContainerLow = tokens.bgRaised,
                surfaceContainer = tokens.bgOverlay,
                surfaceContainerHigh = tokens.bgElevated,
                surfaceContainerHighest = tokens.bgElevated,
                outline = tokens.hairlineStrong,
                outlineVariant = tokens.hairlineDefault,
                error = tokens.statusError,
                onError = tokens.bgBase
            )
        } else {
            lightColorScheme(
                primary = tokens.accent,
                onPrimary = tokens.onAccent,
                primaryContainer = tokens.bgSunken,
                onPrimaryContainer = tokens.accent,
                secondary = tokens.statusInfo,
                onSecondary = tokens.bgBase,
                secondaryContainer = tokens.bgOverlay,
                onSecondaryContainer = tokens.fgPrimary,
                tertiary = tokens.statusSuccess,
                onTertiary = tokens.bgBase,
                background = tokens.bgBase,
                onBackground = tokens.fgPrimary,
                surface = tokens.bgBase,
                onSurface = tokens.fgPrimary,
                surfaceVariant = tokens.bgRaised,
                onSurfaceVariant = tokens.fgSecondary,
                surfaceContainerLowest = tokens.bgOverlay,
                surfaceContainerLow = tokens.bgRaised,
                surfaceContainer = tokens.bgSunken,
                surfaceContainerHigh = tokens.bgOverlay,
                surfaceContainerHighest = tokens.bgElevated,
                outline = tokens.hairlineStrong,
                outlineVariant = tokens.hairlineDefault,
                error = tokens.statusError,
                onError = tokens.bgOverlay
            )
        }
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !tokens.isDark
            controller.isAppearanceLightNavigationBars = !tokens.isDark
        }
    }

    CompositionLocalProvider(LocalShadeTokens provides tokens) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = ShadeTypography,
            shapes = ShadeShapes,
            content = content
        )
    }
}
