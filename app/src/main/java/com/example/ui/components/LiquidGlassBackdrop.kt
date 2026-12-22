package com.example.ui.components

import android.graphics.BlurMaskFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint as AndroidPaint
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import com.example.ui.theme.SquircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Provides the active screen-level [LiquidGlassBackdropState] to child screens and popup sheets
 * (such as playlist ModalBottomSheets and dialogs) so they share the exact same frosted glass look.
 */
val LocalLiquidGlassBackdrop = compositionLocalOf<LiquidGlassBackdropState?> { null }

/**
 * Holds a hardware-backed [GraphicsLayer] that captures the screen content scrolling underneath
 * floating Liquid Glass surfaces ([LiquidGlassDock], [MiniPlayerBar], playlist sheets), together
 * with its root and screen coordinates so each surface can sample the exact pixels behind it.
 */
@Stable
class LiquidGlassBackdropState internal constructor(
    internal val graphicsLayer: GraphicsLayer
) {
    internal var originInRoot by mutableStateOf(Offset.Zero)
    internal var originOnScreen by mutableStateOf(Offset.Zero)
    internal var hasRecorded by mutableStateOf(false)
}

@Composable
fun rememberLiquidGlassBackdropState(): LiquidGlassBackdropState {
    val layer = rememberGraphicsLayer()
    return remember(layer) { LiquidGlassBackdropState(layer) }
}

/**
 * Marks a container as the backdrop source for floating Liquid Glass surfaces.
 * Apply this modifier to the scrollable screen content box that sits behind the floating bars.
 */
fun Modifier.liquidGlassBackdropSource(
    state: LiquidGlassBackdropState
): Modifier = composed {
    val view = LocalView.current
    val loc = remember { IntArray(2) }
    this
        .onGloballyPositioned { coords ->
            state.originInRoot = coords.positionInRoot()
            view.getLocationOnScreen(loc)
            val winPos = coords.positionInWindow()
            state.originOnScreen = Offset(loc[0] + winPos.x, loc[1] + winPos.y)
        }
        .drawWithContent {
            state.graphicsLayer.record {
                this@drawWithContent.drawContent()
            }
            state.hasRecorded = true
            drawLayer(state.graphicsLayer)
        }
}

/**
 * Full-capsule frosted smoked-glass surface matching [LiquidGlassDock]:
 * - Soft drop shadow underneath
 * - Hardware 24dp blur + 1.15x saturation backdrop capture (API 31+)
 * - Smoked `#1C1C1E` tint + luminance floor so it stays crisp over both bright and black content
 * - 1dp top-to-bottom inner rim highlight + subtle dark outer edge
 */
@Composable
fun LiquidGlassFrostedCapsule(
    modifier: Modifier = Modifier,
    backdropState: LiquidGlassBackdropState? = null,
    spec: DockSpec = DockSpec.Default,
    content: @Composable BoxScope.() -> Unit
) {
    val density = LocalDensity.current
    var surfaceOriginInRoot by remember { mutableStateOf(Offset.Zero) }

    val shadowPaint = remember(spec.dropShadowAlpha, spec.dropShadowBlur, density) {
        AndroidPaint().apply {
            isAntiAlias = true
            color = Color.Black.copy(alpha = spec.dropShadowAlpha).toArgb()
            val blurPx = with(density) { spec.dropShadowBlur.toPx() }.coerceAtLeast(1f)
            maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
        }
    }

    val backdropRenderEffect = remember(spec.backdropBlurRadius, spec.backdropSaturation, density) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val blurPx = with(density) { spec.backdropBlurRadius.toPx() }.coerceAtLeast(0.5f)
            val satMatrix = ColorMatrix().apply { setSaturation(spec.backdropSaturation) }
            val satEffect = AndroidRenderEffect.createColorFilterEffect(ColorMatrixColorFilter(satMatrix))
            val blurEffect = AndroidRenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
            AndroidRenderEffect.createChainEffect(blurEffect, satEffect).asComposeRenderEffect()
        } else {
            null
        }
    }

    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                surfaceOriginInRoot = coords.positionInRoot()
            }
            .drawBehind {
                val r = size.height * 0.5f
                val offsetY = spec.dropShadowOffsetY.toPx()
                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.drawRoundRect(
                        0f,
                        offsetY,
                        size.width,
                        size.height + offsetY,
                        r,
                        r,
                        shadowPaint
                    )
                }
            }
    ) {
        if (backdropState != null && backdropState.hasRecorded) {
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .clip(CircleShape)
                    .graphicsLayer {
                        if (backdropRenderEffect != null) {
                            renderEffect = backdropRenderEffect
                        }
                        clip = true
                    }
            ) {
                val delta = backdropState.originInRoot - surfaceOriginInRoot
                translate(left = delta.x, top = delta.y) {
                    drawLayer(backdropState.graphicsLayer)
                }
            }
        }

        Canvas(
            modifier = Modifier
                .matchParentSize()
                .clip(CircleShape)
        ) {
            val r = size.height * 0.5f
            val corner = CornerRadius(r, r)

            val fillAlpha = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && backdropState != null) {
                spec.dockFillAlpha
            } else {
                (spec.dockFillAlpha + 0.14f).coerceAtMost(0.92f)
            }

            drawRoundRect(
                color = spec.dockFillColor.copy(alpha = fillAlpha),
                cornerRadius = corner
            )

            if (spec.dockLuminanceFloorAlpha > 0.001f) {
                drawRoundRect(
                    color = Color.White.copy(alpha = spec.dockLuminanceFloorAlpha),
                    cornerRadius = corner
                )
            }

            val rimPx = spec.rimWidth.toPx()
            val halfRim = rimPx * 0.5f
            drawRoundRect(
                brush = Brush.verticalGradient(
                    0.0f to Color.White.copy(alpha = spec.rimTopHighlightAlpha),
                    0.45f to Color.White.copy(alpha = spec.rimTopHighlightAlpha * 0.35f),
                    1.0f to Color.White.copy(alpha = spec.rimBottomHighlightAlpha)
                ),
                topLeft = Offset(halfRim, halfRim),
                size = Size(size.width - rimPx, size.height - rimPx),
                cornerRadius = CornerRadius((r - halfRim).coerceAtLeast(0f), (r - halfRim).coerceAtLeast(0f)),
                style = Stroke(width = rimPx)
            )

            drawRoundRect(
                color = Color.Black.copy(alpha = spec.outerEdgeShadowAlpha),
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = corner,
                style = Stroke(width = rimPx * 0.75f)
            )
        }

        Box(
            modifier = Modifier.clip(CircleShape),
            content = content
        )
    }
}

/**
 * Frosted smoked-glass surface for popup windows (`ModalBottomSheet`s and dialogs) matching
 * [LiquidGlassDock]: 24dp hardware blur + 1.15x saturation over the live screen backdrop aligned
 * across window boundaries, `#1C1C1E` smoked glass tint, luminance floor, and 1dp top-to-bottom
 * inner rim highlight.
 */
@Composable
fun LiquidGlassFrostedSheet(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 28.dp,
    allCornersRounded: Boolean = false,
    showDragHandle: Boolean = true,
    backdropState: LiquidGlassBackdropState? = LocalLiquidGlassBackdrop.current,
    spec: DockSpec = DockSpec.Default,
    content: @Composable ColumnScope.() -> Unit
) {
    val density = LocalDensity.current
    val view = LocalView.current
    val loc = remember { IntArray(2) }
    var sheetOriginOnScreen by remember { mutableStateOf(Offset.Zero) }

    val shape = remember(cornerRadius, allCornersRounded) {
        if (allCornersRounded) {
            SquircleShape(cornerRadius)
        } else {
            SquircleShape(topStart = cornerRadius, topEnd = cornerRadius)
        }
    }

    val backdropRenderEffect = remember(spec.backdropBlurRadius, spec.backdropSaturation, density) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val blurPx = with(density) { spec.backdropBlurRadius.toPx() }.coerceAtLeast(0.5f)
            val satMatrix = ColorMatrix().apply { setSaturation(spec.backdropSaturation) }
            val satEffect = AndroidRenderEffect.createColorFilterEffect(ColorMatrixColorFilter(satMatrix))
            val blurEffect = AndroidRenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
            AndroidRenderEffect.createChainEffect(blurEffect, satEffect).asComposeRenderEffect()
        } else {
            null
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .onGloballyPositioned { coords ->
                view.getLocationOnScreen(loc)
                val winPos = coords.positionInWindow()
                sheetOriginOnScreen = Offset(loc[0] + winPos.x, loc[1] + winPos.y)
            }
    ) {
        // Layer 1: Blurred + lightly saturated screen backdrop aligned across Dialog/Activity windows
        if (backdropState != null && backdropState.hasRecorded) {
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        if (backdropRenderEffect != null) {
                            renderEffect = backdropRenderEffect
                        }
                        clip = true
                    }
            ) {
                val delta = backdropState.originOnScreen - sheetOriginOnScreen
                translate(left = delta.x, top = delta.y) {
                    drawLayer(backdropState.graphicsLayer)
                }
            }
        }

        // Layer 2: Smoked dark glass tint + luminance floor + 1dp top-to-bottom inner rim highlight
        Canvas(modifier = Modifier.matchParentSize()) {
            val r = cornerRadius.toPx()
            val corner = CornerRadius(r, r)

            // Keep dense playlist sheets crisp and legible even when the dock is more translucent
            val fillAlpha = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && backdropState != null) {
                (spec.dockFillAlpha + 0.04f).coerceIn(0.76f, 0.86f)
            } else {
                0.92f
            }

            drawRect(color = spec.dockFillColor.copy(alpha = fillAlpha))

            if (spec.dockLuminanceFloorAlpha > 0.001f) {
                drawRect(color = Color.White.copy(alpha = spec.dockLuminanceFloorAlpha))
            }

            val rimPx = spec.rimWidth.toPx()
            val halfRim = rimPx * 0.5f
            val strokeHeight = if (allCornersRounded) size.height - rimPx else size.height + r
            drawRoundRect(
                brush = Brush.verticalGradient(
                    0.0f to Color.White.copy(alpha = spec.rimTopHighlightAlpha),
                    0.35f to Color.White.copy(alpha = spec.rimTopHighlightAlpha * 0.35f),
                    1.0f to Color.White.copy(alpha = spec.rimBottomHighlightAlpha)
                ),
                topLeft = Offset(halfRim, halfRim),
                size = Size(size.width - rimPx, strokeHeight),
                cornerRadius = CornerRadius((r - halfRim).coerceAtLeast(0f), (r - halfRim).coerceAtLeast(0f)),
                style = Stroke(width = rimPx)
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (showDragHandle) {
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .size(width = 36.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.28f))
                )
                Spacer(Modifier.height(10.dp))
            }
            content()
        }
    }
}
