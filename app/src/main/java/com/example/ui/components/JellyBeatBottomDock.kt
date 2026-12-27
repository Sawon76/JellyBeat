package com.example.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.example.ui.theme.LocalShadeTokens

@Immutable
data class DockDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

/**
 * Floating bottom navigation dock for JellyBeat, powered by [LiquidGlassDock].
 *
 * Supports live 1-to-1 horizontal page scrubbing via [onScrubProgress] and bidirectional sync
 * with a `HorizontalPager` via [externalScrollFraction] / [isExternalScrollActive].
 */
@Composable
fun JellyBeatBottomDock(
    destinations: List<DockDestination>,
    currentRoute: String,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
    backdropState: LiquidGlassBackdropState? = null,
    spec: DockSpec = DockSpec.Default,
    onScrubProgress: ((Float) -> Unit)? = null,
    externalScrollFraction: (() -> Float)? = null,
    isExternalScrollActive: Boolean = false
) {
    val tokens = LocalShadeTokens.current
    val resolvedLabels = destinations.map { stringResource(it.labelRes) }
    val tabs = remember(destinations, resolvedLabels) {
        destinations.mapIndexed { index, dest ->
            LiquidGlassTab(
                id = dest.route,
                label = resolvedLabels[index],
                outlineIcon = dest.unselectedIcon,
                filledIcon = dest.selectedIcon
            )
        }
    }

    val selectedIndex = destinations.indexOfFirst { it.route == currentRoute }.coerceAtLeast(0)
    val effectiveSpec = remember(spec, tokens.isDark) {
        if (tokens.isDark) spec else spec.copy(restingPillAlpha = 0.16f)
    }

    LiquidGlassDock(
        tabs = tabs,
        selectedIndex = selectedIndex,
        onSelectTab = { index ->
            destinations.getOrNull(index)?.let { dest ->
                onNavigate(dest.route)
            }
        },
        modifier = modifier,
        spec = effectiveSpec,
        backdropState = backdropState,
        selectedContentColor = tokens.accent,
        onScrubProgress = onScrubProgress,
        externalScrollFraction = externalScrollFraction,
        isExternalScrollActive = isExternalScrollActive
    )
}
