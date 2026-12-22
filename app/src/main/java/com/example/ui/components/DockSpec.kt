package com.example.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Update
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Update
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Data-driven tab descriptor for [LiquidGlassDock].
 *
 * When [isAvatar] is true, [avatarContent] (or a built-in circular profile avatar) is rendered
 * at [DockSpec.avatarSize] in the exact vertical slot of the tab icons.
 */
@Immutable
data class LiquidGlassTab(
    val id: String,
    val label: String,
    val outlineIcon: ImageVector? = null,
    val filledIcon: ImageVector? = null,
    val isAvatar: Boolean = false,
    val avatarContent: (@Composable () -> Unit)? = null
)

/**
 * Single source of truth for every geometry, optical, shader, and spring-physics tunable of
 * [LiquidGlassDock]. Every parameter is exposed in the demo debug panel for live tuning.
 */
@Immutable
data class DockSpec(
    // --- Geometry ---
    val dockHeight: Dp = 54.dp,
    val dockCornerRadius: Dp = 27.dp,
    val horizontalMargin: Dp = 20.dp,
    val bottomMargin: Dp = 10.dp,
    val compactTabSlotWidth: Dp = 80.dp,
    val iconSize: Dp = 21.dp,
    val avatarSize: Dp = 23.dp,
    val iconLabelGap: Dp = 1.dp,
    val labelFontSize: TextUnit = 10.sp,
    val indicatorHeight: Dp = 46.dp,
    val indicatorMinWidth: Dp = 74.dp,
    val indicatorLabelHorizontalPadding: Dp = 26.dp,
    val lensBleedPadding: Dp = 22.dp,

    // Normalized tab center X positions across dock width for the 5-tab WhatsApp layout
    // ("Communities" gets a wider slot because its label is longer).
    val fiveTabCenters: List<Float> = listOf(0.13f, 0.30f, 0.50f, 0.71f, 0.88f),

    // --- Resting Look (Luminous Frosted Liquid Glass + Translucent Dark Pill) ---
    val dockFillColor: Color = Color(0xFF1C1C1E),
    val dockFillAlpha: Float = 0.24f,
    val dockLuminanceFloorAlpha: Float = 0.135f,
    val backdropBlurRadius: Dp = 24.dp,
    val backdropSaturation: Float = 1.55f,
    val rimTopHighlightAlpha: Float = 0.40f,
    val rimBottomHighlightAlpha: Float = 0.24f,
    val rimWidth: Dp = 1.dp,
    val outerEdgeShadowAlpha: Float = 0.32f,
    val dropShadowAlpha: Float = 0.24f,
    val dropShadowBlur: Dp = 20.dp,
    val dropShadowOffsetY: Dp = 6.dp,
    val restingPillColor: Color = Color(0xFF050507),
    val restingPillAlpha: Float = 0.54f,
    val unselectedIconAlpha: Float = 0.96f,
    val unselectedLabelAlpha: Float = 0.90f,

    // --- Lens Optics (AGSL Shader on API 33+, Fallback below) ---
    val inflatedScale: Float = 1.37f,          // Vertical bulge: ~63dp on a 54dp dock (+4.5dp top & bottom)
    val inflatedHorizontalScale: Float = 1.18f, // Capsule width growth so end tabs wrap beyond dock ends
    val maxVerticalOverflow: Dp = 9.dp,        // Total vertical overflow beyond dockHeight (~4.5dp top & bottom)
    val maxHorizontalOverflow: Dp = 12.dp,     // How far the bubble can extend beyond left/right dock ends
    val horizontalClampInset: Dp = 1.5.dp,
    val fallbackMagnifyScale: Float = 1.14f,
    val magnification: Float = 1.16f,
    val dockPinchDepth: Dp = 0.dp,             // Undeformed straight dock capsule behind the refractive bubble
    val lensRimWidth: Dp = 14.dp,
    val refractionStrength: Dp = 8.5.dp,
    val dispersionOffset: Dp = 6.0.dp,
    val velocityDispersionBoost: Float = 0.45f,
    val specularIntensity: Float = 0.72f,
    val lensBorderWidth: Dp = 0.9.dp,

    // --- Spring Physics & Timing ---
    val xDampingRatio: Float = 0.68f,
    val xStiffness: Float = 260f,
    val widthDampingRatio: Float = 0.74f,
    val widthStiffness: Float = 280f,
    val scaleDampingRatio: Float = 0.65f,
    val scaleStiffness: Float = 550f,
    val inflateFadeDurationMs: Int = 55,
    val deflateFadeDurationMs: Int = 90,
    val holdDurationMs: Long = 55L,
    val maxVelocityStretch: Float = 0.16f,     // Horizontal water-bubble contraction while in motion
    val velocityStretchScaleYRatio: Float = 0.16f,
    val enableHaptics: Boolean = true,

    // --- Debug & Verification Tools ---
    val slowMotion: Boolean = false,
    val showDebugOverlay: Boolean = false,
    val debugShaderSampleCoords: Boolean = false
) {
    /**
     * Resolves normalized center X positions (0..1) for any tab count.
     * Uses [fiveTabCenters] for 5 tabs, and balanced content-friendly centers otherwise.
     */
    fun resolveTabCenters(tabCount: Int): List<Float> {
        if (tabCount <= 0) return emptyList()
        if (tabCount == 1) return listOf(0.5f)
        if (tabCount == 5 && fiveTabCenters.size == 5) return fiveTabCenters
        if (tabCount == 3) return listOf(0.18f, 0.50f, 0.82f)
        val edgeInset = 0.14f
        val span = 1f - edgeInset * 2f
        return List(tabCount) { i -> edgeInset + span * (i.toFloat() / (tabCount - 1)) }
    }

    companion object {
        val Default = DockSpec()

        /**
         * Reference 5-tab WhatsApp iOS 26 tab list in order:
         * Updates, Calls, Communities, Chats (initial), You (avatar).
         */
        fun whatsAppDemoTabs(): List<LiquidGlassTab> = listOf(
            LiquidGlassTab(
                id = "updates",
                label = "Updates",
                outlineIcon = Icons.Outlined.Update,
                filledIcon = Icons.Filled.Update
            ),
            LiquidGlassTab(
                id = "calls",
                label = "Calls",
                outlineIcon = Icons.Outlined.Call,
                filledIcon = Icons.Filled.Call
            ),
            LiquidGlassTab(
                id = "communities",
                label = "Communities",
                outlineIcon = Icons.Outlined.Groups,
                filledIcon = Icons.Filled.Groups
            ),
            LiquidGlassTab(
                id = "chats",
                label = "Chats",
                outlineIcon = Icons.Outlined.ChatBubbleOutline,
                filledIcon = Icons.Filled.ChatBubble
            ),
            LiquidGlassTab(
                id = "you",
                label = "You",
                isAvatar = true
            )
        )
    }
}
