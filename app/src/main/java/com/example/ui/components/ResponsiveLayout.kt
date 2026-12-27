package com.example.ui.components

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalShadeTokens
import com.example.ui.theme.SquircleShape

/**
 * Window size classes matching Material 3 adaptive breakpoints:
 * - [COMPACT]: Phones (< 600dp) — uses mobile UI + Liquid Glass bottom dock.
 * - [MEDIUM]: Small tablets & foldables (600dp..959dp) — 2-pane spatial glass layout (Left Rail + Center + Bottom Player).
 * - [EXPANDED]: Large tablets, laptops, ChromeOS, Android TV (>= 960dp) — full 3-pane spatial glass layout.
 */
enum class AppWindowClass {
    COMPACT,
    MEDIUM,
    EXPANDED;

    val isLargeScreen: Boolean get() = this != COMPACT
    val showRightRail: Boolean get() = this == EXPANDED

    companion object {
        fun fromWidth(width: Dp): AppWindowClass = when {
            width >= 960.dp -> EXPANDED
            width >= 600.dp -> MEDIUM
            else -> COMPACT
        }
    }
}

@Composable
fun rememberIsAndroidTv(): Boolean {
    val context = LocalContext.current
    return remember(context) { isAndroidTvDevice(context) }
}

fun isAndroidTvDevice(context: Context): Boolean {
    val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    return uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
}

/**
 * D-pad / keyboard / Android TV focus ring modifier: adds a crisp accent border and subtle
 * scale lift whenever an interactive element receives hardware focus.
 */
fun Modifier.spatialFocusRing(
    shape: Shape = SquircleShape(14.dp),
    scaleOnFocus: Float = 1.025f
): Modifier = composed {
    val tokens = LocalShadeTokens.current
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) scaleOnFocus else 1f,
        label = "spatialFocusScale"
    )
    this
        .onFocusChanged { isFocused = it.isFocused }
        .focusable()
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .then(
            if (isFocused) {
                Modifier.border(2.dp, tokens.accent, shape)
            } else {
                Modifier
            }
        )
}
