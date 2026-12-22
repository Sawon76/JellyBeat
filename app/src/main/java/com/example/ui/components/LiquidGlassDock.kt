package com.example.ui.components

import android.graphics.BlurMaskFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint as AndroidPaint
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

private data class ClampedLensGeometry(
    val centerXInDock: Float,
    val halfWidth: Float,
    val halfHeight: Float
)

/**
 * Floating iOS 26 "Liquid Glass" bottom dock for Jetpack Compose.
 *
 * - Renders screen content from [backdropState] blurred (24dp) + lightly saturated (1.15x)
 *   behind smoked dark glass with a luminance floor so the resting `#0B0B0B` pill remains
 *   clearly visible on pure black backgrounds while bright backdrops remain smoked dark grey.
 * - Uses ONE persistent lens (`lensCenterX`, `lensWidth`, `lensScale`, `glassAmount` Animatables)
 *   that physically glides across tabs with continuous mid-flight retargeting, velocity stretch,
 *   and midpoint-crossing outline <-> filled icon swaps.
 * - Strictly clamps the lens horizontally within `[dock.left + 2dp, dock.right - 2dp]` and
 *   vertically to at most 2dp beyond the dock, and masks the AGSL shader output to
 *   `(lens capsule ∩ dock capsule)` with all sample coordinates clamped to the dock layer.
 */
@Composable
fun LiquidGlassDock(
    tabs: List<LiquidGlassTab>,
    selectedIndex: Int,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier,
    spec: DockSpec = DockSpec.Default,
    backdropState: LiquidGlassBackdropState? = null,
    selectedContentColor: Color = Color.White,
    onScrubProgress: ((Float) -> Unit)? = null,
    externalScrollFraction: (() -> Float)? = null,
    isExternalScrollActive: Boolean = false
) {
    if (tabs.isEmpty()) return
    val clampedSelectedIndex = selectedIndex.coerceIn(0, tabs.lastIndex)

    val density = LocalDensity.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val viewConfig = LocalViewConfiguration.current
    val coroutineScope = rememberCoroutineScope()
    val textMeasurer = rememberTextMeasurer()

    val currentOnSelectTab by rememberUpdatedState(onSelectTab)
    val currentOnScrubProgress by rememberUpdatedState(onScrubProgress)
    val currentExternalScrollFraction by rememberUpdatedState(externalScrollFraction)
    val currentSpec by rememberUpdatedState(spec)
    val currentSelectedIndex by rememberUpdatedState(clampedSelectedIndex)

    // Load AGSL shader source once on API 33+ from res/raw/liquid_glass_lens.agsl
    val runtimeShader = remember(context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val source = runCatching {
                context.resources.openRawResource(R.raw.liquid_glass_lens)
                    .bufferedReader()
                    .use { it.readText() }
            }.getOrElse { FALLBACK_AGSL_SOURCE }
            runCatching { RuntimeShader(source) }.getOrNull()
        } else {
            null
        }
    }

    // Measure each tab's SemiBold label width: width = max(88dp, labelWidth + 36dp)
    val baseTabPillWidthsPx = remember(
        tabs,
        spec.labelFontSize,
        spec.indicatorMinWidth,
        spec.indicatorLabelHorizontalPadding,
        density
    ) {
        val minWidthPx = with(density) { spec.indicatorMinWidth.toPx() }
        val horizPadPx = with(density) { spec.indicatorLabelHorizontalPadding.toPx() }
        val measureStyle = TextStyle(
            fontSize = spec.labelFontSize,
            fontWeight = FontWeight.SemiBold
        )
        tabs.map { tab ->
            val measured = textMeasurer.measure(
                text = tab.label,
                style = measureStyle,
                maxLines = 1,
                softWrap = false
            ).size.width.toFloat()
            max(minWidthPx, measured + horizPadPx)
        }
    }

    val centerFractions = remember(tabs.size, spec.fiveTabCenters) {
        spec.resolveTabCenters(tabs.size)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(
                start = spec.horizontalMargin,
                end = spec.horizontalMargin,
                bottom = spec.bottomMargin
            )
            .height(spec.dockHeight),
        contentAlignment = Alignment.Center
    ) {
        val concentricInsetDp = ((spec.dockHeight - spec.indicatorHeight) * 0.5f).coerceAtLeast(0.dp)
        val dockWidthDp = if (tabs.size < 5) {
            minOf(maxWidth, spec.compactTabSlotWidth * tabs.size + concentricInsetDp * 2)
        } else {
            maxWidth
        }
        val dockHeightDp = spec.dockHeight
        val dockWidthPx = with(density) { dockWidthDp.toPx() }.coerceAtLeast(1f)
        val dockHeightPx = with(density) { dockHeightDp.toPx() }.coerceAtLeast(1f)
        val bleedPx = with(density) { spec.lensBleedPadding.toPx() }
        val indicatorHeightPx = with(density) { spec.indicatorHeight.toPx() }
        val maxHorizontalOverflowPx = with(density) { spec.maxHorizontalOverflow.toPx() }
        val maxVerticalOverflowPx = with(density) { spec.maxVerticalOverflow.toPx() }
        val concentricInsetPx = ((dockHeightPx - indicatorHeightPx) * 0.5f).coerceAtLeast(0f)

        // Size pills cleanly: 5 tabs use exact WhatsApp content-sized widths;
        // fewer tabs (e.g. 3 tabs) fill the dock concentrically with 4dp side insets.
        val tabPillWidthsPx = remember(baseTabPillWidthsPx, dockWidthPx, concentricInsetPx, tabs.size) {
            if (tabs.size == 5) {
                baseTabPillWidthsPx
            } else {
                val slotWidth = (dockWidthPx - concentricInsetPx * 2f) / tabs.size.coerceAtLeast(1)
                baseTabPillWidthsPx.map { base -> max(base, slotWidth) }
            }
        }

        // Layout-computed centers (used as initial fallback before onGloballyPositioned reports)
        val layoutTabCentersPx = remember(centerFractions, tabPillWidthsPx, dockWidthPx, concentricInsetPx, tabs.size) {
            if (tabs.size == 5) {
                centerFractions.map { it * dockWidthPx }
            } else if (tabs.size == 1) {
                listOf(dockWidthPx * 0.5f)
            } else {
                val firstCenter = concentricInsetPx + tabPillWidthsPx.first() * 0.5f
                val lastCenter = dockWidthPx - concentricInsetPx - tabPillWidthsPx.last() * 0.5f
                val span = (lastCenter - firstCenter).coerceAtLeast(0f)
                List(tabs.size) { i ->
                    firstCenter + span * (i.toFloat() / (tabs.size - 1))
                }
            }
        }

        // Actual measured tab centers reported by onGloballyPositioned on each tab item
        val measuredTabCentersPx = remember(tabs.size) {
            mutableStateListOf<Float>().apply {
                repeat(tabs.size) { add(Float.NaN) }
            }
        }

        fun resolveTabCenterPx(index: Int): Float {
            val safeIdx = index.coerceIn(0, tabs.lastIndex)
            val measured = measuredTabCentersPx.getOrNull(safeIdx)
            return if (measured != null && !measured.isNaN() && measured > 0f) {
                measured
            } else {
                layoutTabCentersPx[safeIdx]
            }
        }

        fun resolveAllTabCentersPx(): List<Float> =
            List(tabs.size) { i -> resolveTabCenterPx(i) }

        // ONE persistent set of Animatables for the whole dock (never recreated per tab)
        val lensCenterX = remember { Animatable(layoutTabCentersPx[clampedSelectedIndex]) }
        val lensWidth = remember { Animatable(tabPillWidthsPx[clampedSelectedIndex]) }
        val lensScale = remember { Animatable(1f) }
        val glassAmount = remember { Animatable(0f) }

        // Separate coroutine jobs so retargeting NEVER cancels/snaps live X/width velocity
        var moveXJob by remember { mutableStateOf<Job?>(null) }
        var moveWidthJob by remember { mutableStateOf<Job?>(null) }
        var inflateDeflateJob by remember { mutableStateOf<Job?>(null) }

        var dragVelocityPxPerSec by remember { mutableFloatStateOf(0f) }
        var isDragging by remember { mutableStateOf(false) }
        var isFingerDown by remember { mutableStateOf(false) }
        var initialized by remember { mutableStateOf(false) }
        var lastKnownDockWidthPx by remember { mutableFloatStateOf(dockWidthPx) }
        var lastTargetIndex by remember { mutableIntStateOf(clampedSelectedIndex) }

        val currentTabPillWidthsPx by rememberUpdatedState(tabPillWidthsPx)

        // Snap ONLY on very first layout or dock width resize / rotation
        LaunchedEffect(dockWidthPx, tabs.size) {
            val resized = abs(dockWidthPx - lastKnownDockWidthPx) > 1f
            if (!initialized || resized) {
                lastKnownDockWidthPx = dockWidthPx
                val targetX = resolveTabCenterPx(currentSelectedIndex)
                val targetW = tabPillWidthsPx[currentSelectedIndex]
                lensCenterX.snapTo(targetX)
                lensWidth.snapTo(targetW)
                initialized = true
                lastTargetIndex = currentSelectedIndex
            }
        }

        // Helper: inflate immediately (e.g. on finger down) while keeping lens in clear glass
        fun inflateGlass() {
            val s = currentSpec
            val timeScale = if (s.slowMotion) 5f else 1f
            val stiffnessScale = 1f / (timeScale * timeScale)
            inflateDeflateJob?.cancel()
            inflateDeflateJob = coroutineScope.launch {
                try {
                    launch {
                        glassAmount.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(durationMillis = (s.inflateFadeDurationMs * timeScale).roundToInt())
                        )
                    }
                    launch {
                        lensScale.animateTo(
                            targetValue = s.inflatedScale,
                            animationSpec = spring(
                                dampingRatio = s.scaleDampingRatio,
                                stiffness = s.scaleStiffness * stiffnessScale
                            )
                        )
                    }
                } catch (_: CancellationException) {
                }
            }
        }

        // Helper: continuously glide the ONE persistent lens toward targetIndex, preserving velocity
        fun animateLensToTab(targetIndex: Int, fromDragRelease: Boolean = false) {
            val safeIdx = targetIndex.coerceIn(0, tabs.lastIndex)
            val s = currentSpec
            val timeScale = if (s.slowMotion) 5f else 1f
            val stiffnessScale = 1f / (timeScale * timeScale)

            val targetX = resolveTabCenterPx(safeIdx)
            val targetW = currentTabPillWidthsPx[safeIdx]
            val changedTab = safeIdx != lastTargetIndex
            lastTargetIndex = safeIdx

            val xSpring: SpringSpec<Float> = spring(
                dampingRatio = s.xDampingRatio,
                stiffness = s.xStiffness * stiffnessScale
            )
            val wSpring: SpringSpec<Float> = spring(
                dampingRatio = s.widthDampingRatio,
                stiffness = s.widthStiffness * stiffnessScale
            )
            val scaleSpring: SpringSpec<Float> = spring(
                dampingRatio = s.scaleDampingRatio,
                stiffness = s.scaleStiffness * stiffnessScale
            )

            // Retarget X & width springs directly — Animatable preserves current velocity automatically!
            moveXJob?.cancel()
            moveXJob = coroutineScope.launch {
                try {
                    lensCenterX.animateTo(targetValue = targetX, animationSpec = xSpring)
                } catch (_: CancellationException) {
                }
            }

            moveWidthJob?.cancel()
            moveWidthJob = coroutineScope.launch {
                try {
                    lensWidth.animateTo(targetValue = targetW, animationSpec = wSpring)
                } catch (_: CancellationException) {
                }
            }

            // Inflate -> brief travel + capped hold (<= 120ms after release) -> deflate
            inflateDeflateJob?.cancel()
            inflateDeflateJob = coroutineScope.launch {
                try {
                    launch {
                        glassAmount.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(durationMillis = (s.inflateFadeDurationMs * timeScale).roundToInt())
                        )
                    }
                    launch {
                        lensScale.animateTo(
                            targetValue = s.inflatedScale,
                            animationSpec = scaleSpring
                        )
                    }

                    // Smooth continuous flow: travel (~155ms) + brief settle hold -> deflate
                    val travelAndHoldMs = if (fromDragRelease) {
                        min(s.holdDurationMs, 60L)
                    } else {
                        val travelMs = if (changedTab) 155L else 105L
                        travelMs + min(s.holdDurationMs, 120L)
                    }
                    delay((travelAndHoldMs * timeScale).toLong())

                    if (s.enableHaptics && (changedTab || fromDragRelease)) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }

                    // Only deflate if finger is not currently held down
                    if (!isFingerDown) {
                        launch {
                            lensScale.animateTo(
                                targetValue = 1f,
                                animationSpec = scaleSpring
                            )
                        }
                        launch {
                            glassAmount.animateTo(
                                targetValue = 0f,
                                animationSpec = tween(durationMillis = (s.deflateFadeDurationMs * timeScale).roundToInt())
                            )
                        }
                    }
                } catch (_: CancellationException) {
                }
            }
        }

        // React to external selectedIndex changes (e.g. pager swipe settle, back button, or programmatic nav)
        LaunchedEffect(clampedSelectedIndex) {
            if (initialized && clampedSelectedIndex != lastTargetIndex && !isDragging && !isExternalScrollActive) {
                animateLensToTab(clampedSelectedIndex)
            }
        }

        // Sync lens X & width live when the user swipes the HorizontalPager directly
        LaunchedEffect(isExternalScrollActive) {
            if (isExternalScrollActive && currentExternalScrollFraction != null && !isDragging && !isFingerDown) {
                moveXJob?.cancel()
                moveWidthJob?.cancel()
                while (true) {
                    val frac = currentExternalScrollFraction?.invoke() ?: break
                    val centers = resolveAllTabCentersPx()
                    val widths = currentTabPillWidthsPx
                    val clampedFrac = frac.coerceIn(0f, tabs.lastIndex.toFloat())
                    val low = clampedFrac.toInt().coerceIn(0, tabs.lastIndex)
                    val high = (low + 1).coerceAtMost(tabs.lastIndex)
                    val t = clampedFrac - low
                    val interpX = centers[low] + (centers[high] - centers[low]) * t
                    val interpW = widths[low] + (widths[high] - widths[low]) * t
                    lensCenterX.snapTo(interpX)
                    lensWidth.snapTo(interpW)
                    lastTargetIndex = clampedFrac.roundToInt().coerceIn(0, tabs.lastIndex)
                    kotlinx.coroutines.delay(8L)
                }
            }
        }

        // Smoothly decay dragVelocityPxPerSec when the finger pauses mid-drag so the water bubble
        // relaxes back to its full width whenever motion stops, even while still holding the finger down.
        LaunchedEffect(isDragging) {
            if (isDragging) {
                while (true) {
                    delay(16L)
                    dragVelocityPxPerSec *= 0.78f
                    if (abs(dragVelocityPxPerSec) < 4f) {
                        dragVelocityPxPerSec = 0f
                    }
                }
            }
        }

        // Helper: compute strictly clamped lens geometry so vertical height bulges slightly
        // beyond the dock when pressed while horizontal length contracts slightly when in motion
        // (like a round surface-tension water droplet) and returns to full size when motion stops.
        fun computeClampedLens(activeVel: Float): ClampedLensGeometry {
            val s = currentSpec
            val timeScale = if (s.slowMotion) 5f else 1f
            val effectiveVel = abs(activeVel) * timeScale
            val speedNorm = (effectiveVel / (dockWidthPx * 1.4f)).coerceIn(0f, 1f)
            val motionShrink = (speedNorm * s.maxVelocityStretch).coerceIn(0f, 0.30f)

            // Normalized inflation progress 0..1 from lensScale (1f -> s.inflatedScale)
            val inflateDenom = (s.inflatedScale - 1f).coerceAtLeast(0.01f)
            val inflateProgress = ((lensScale.value - 1f) / inflateDenom).coerceIn(0f, 1.25f)

            // Contracts horizontally while moving (1f - motionShrink), relaxes to baseScaleX when stopped
            val baseScaleX = 1f + (s.inflatedHorizontalScale - 1f) * inflateProgress
            val scaleX = baseScaleX * (1f - motionShrink)
            val scaleY = lensScale.value * (1f + motionShrink * s.velocityStretchScaleYRatio)

            val maxAllowedHeight = dockHeightPx + maxVerticalOverflowPx
            val rawHalfH = min(indicatorHeightPx * 0.5f * scaleY, maxAllowedHeight * 0.5f)

            val maxAllowedHalfW = ((dockWidthPx + maxHorizontalOverflowPx * 2f) * 0.5f).coerceAtLeast(rawHalfH)
            val rawHalfW = (lensWidth.value * 0.5f * scaleX).coerceIn(rawHalfH, maxAllowedHalfW)

            // When inflated near the left or right end tab, bias the bubble outward so the rounded
            // glass endcap wraps generously beyond the dock's left/right end (matching iOS 26),
            // while remaining concentrically inset inside the dock at rest (inflateProgress == 0).
            val dockMidX = dockWidthPx * 0.5f
            val endNorm = ((lensCenterX.value - dockMidX) / dockMidX.coerceAtLeast(1f)).coerceIn(-1f, 1f)
            val endOutwardBiasPx = endNorm * (maxHorizontalOverflowPx * 0.78f) * inflateProgress.coerceIn(0f, 1f)
            val biasedCenterX = lensCenterX.value + endOutwardBiasPx

            // Allow outer edge to extend up to maxHorizontalOverflowPx beyond dock ends when inflated
            val allowedOverhang = maxHorizontalOverflowPx * inflateProgress.coerceIn(0f, 1f)
            val minCenter = -allowedOverhang + rawHalfW
            val maxCenter = (dockWidthPx + allowedOverhang - rawHalfW).coerceAtLeast(minCenter)

            val leftOvershoot = (minCenter - biasedCenterX).coerceAtLeast(0f)
            val rightOvershoot = (biasedCenterX - maxCenter).coerceAtLeast(0f)
            val edgeOvershoot = max(leftOvershoot, rightOvershoot)

            // Convert extra spring overshoot beyond allowedOverhang into elastic droplet squash
            val squashPx = (edgeOvershoot * 0.75f).coerceAtMost(rawHalfW * 0.16f)
            val finalHalfW = (rawHalfW - squashPx).coerceAtLeast(rawHalfH)
            val finalCenterX = when {
                leftOvershoot > 0f -> -allowedOverhang + finalHalfW
                rightOvershoot > 0f -> dockWidthPx + allowedOverhang - finalHalfW
                else -> biasedCenterX
            }
            val finalHalfH = min(rawHalfH + squashPx * 0.18f, maxAllowedHeight * 0.5f)

            return ClampedLensGeometry(
                centerXInDock = finalCenterX,
                halfWidth = finalHalfW,
                halfHeight = finalHalfH
            )
        }

        // Icons switch outline <-> filled the moment lensCenterX crosses a tab's midpoint boundary!
        val visualSelectedIndex by remember(layoutTabCentersPx) {
            derivedStateOf {
                findSlotIndex(lensCenterX.value, resolveAllTabCentersPx())
            }
        }

        var dockOriginInRoot by remember { mutableStateOf(Offset.Zero) }
        var hostOriginInRoot by remember { mutableStateOf(Offset.Zero) }
        val fallbackDockLayer = rememberGraphicsLayer()

        // Soft drop shadow paint underneath the dock capsule
        val shadowPaint = remember(spec.dropShadowAlpha, spec.dropShadowBlur, density) {
            AndroidPaint().apply {
                isAntiAlias = true
                color = Color.Black.copy(alpha = spec.dropShadowAlpha).toArgb()
                val blurPx = with(density) { spec.dropShadowBlur.toPx() }.coerceAtLeast(1f)
                maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
            }
        }

        // Chained RenderEffect for API 31+ backdrop blur (24dp) + gentle saturation (1.15x)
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

        // Static soft drop shadow drawn OUTSIDE the RuntimeShader layer so it is never
        // re-rasterized on every lens animation frame (eliminates GPU stutter).
        Box(
            modifier = Modifier
                .size(width = dockWidthDp, height = dockHeightDp)
                .drawBehind {
                    val r = spec.dockCornerRadius.toPx().coerceAtMost(size.height * 0.5f)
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
        )

        // Padded host layer: gives room for vertical/horizontal bubble overhang and live
        // backdrop refraction samples while keeping the RuntimeShader render target compact.
        Box(
            modifier = Modifier
                .requiredSize(
                    width = dockWidthDp + spec.lensBleedPadding * 2,
                    height = dockHeightDp + spec.lensBleedPadding * 2
                )
                .onGloballyPositioned { coords ->
                    hostOriginInRoot = coords.positionInRoot()
                }
                // Tap & Press-and-Drag gesture detector directly on the dock surface
                .pointerInput(tabs.size, dockWidthPx) {
                    val touchSlop = viewConfig.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downLocalX = (down.position.x - bleedPx).coerceIn(0f, dockWidthPx)
                        val downLocalY = down.position.y - bleedPx
                        if (downLocalY < -8f || downLocalY > dockHeightPx + 8f) return@awaitEachGesture

                        isFingerDown = true
                        val centers = resolveAllTabCentersPx()
                        val widths = currentTabPillWidthsPx
                        val downTab = findSlotIndex(downLocalX, centers)

                        // Inflate glass lens immediately on touch-down (stays glass while finger is down)
                        inflateGlass()

                        val velocityTracker = VelocityTracker()
                        velocityTracker.addPosition(down.uptimeMillis, down.position)
                        var dragged = false

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                isFingerDown = false
                                val wasDragging = dragged
                                isDragging = false
                                dragVelocityPxPerSec = 0f

                                val releaseLocalX = (change.position.x - bleedPx).coerceIn(0f, dockWidthPx)
                                val targetTab = if (wasDragging) {
                                    findSlotIndex(releaseLocalX, centers)
                                } else {
                                    downTab
                                }

                                // Launch continuous glide first, then always notify on drag release
                                // so a partial drag back to the original tab snaps the pager back too.
                                animateLensToTab(targetTab, fromDragRelease = wasDragging)
                                if (wasDragging || targetTab != currentSelectedIndex) {
                                    currentOnSelectTab(targetTab)
                                }
                                break
                            }

                            val delta = change.positionChange()
                            if (delta != Offset.Zero) {
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                val currentLocalX = change.position.x - bleedPx
                                if (!dragged && abs(currentLocalX - downLocalX) > touchSlop) {
                                    dragged = true
                                    isDragging = true
                                    moveXJob?.cancel()
                                }
                                if (dragged) {
                                    change.consume()
                                    val minC = centers.first()
                                    val maxC = centers.last()
                                    val rubberX = when {
                                        currentLocalX < minC -> minC - rubberBand(minC - currentLocalX, dockWidthPx * 0.16f)
                                        currentLocalX > maxC -> maxC + rubberBand(currentLocalX - maxC, dockWidthPx * 0.16f)
                                        else -> currentLocalX
                                    }
                                    // Smooth instantaneous velocity blend so droplet contraction feels fluid
                                    val rawVel = velocityTracker.calculateVelocity().x
                                    dragVelocityPxPerSec = dragVelocityPxPerSec * 0.35f + rawVel * 0.65f
                                    val nearest = findSlotIndex(rubberX, centers)
                                    val s = currentSpec
                                    // Notify continuous fractional tab position (0f..lastIndex) for live page scrubbing
                                    currentOnScrubProgress?.invoke(computeFractionalIndex(rubberX, centers))
                                    coroutineScope.launch {
                                        lensCenterX.snapTo(rubberX)
                                    }
                                    moveWidthJob?.cancel()
                                    moveWidthJob = coroutineScope.launch {
                                        try {
                                            lensWidth.animateTo(
                                                widths[nearest],
                                                spring(s.widthDampingRatio, s.widthStiffness)
                                            )
                                        } catch (_: CancellationException) {
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                // API 33+ AGSL RuntimeShader RenderEffect applied to the entire dock + icons layer
                .graphicsLayer {
                    val g = glassAmount.value
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        runtimeShader != null &&
                        g > 0.002f
                    ) {
                        val activeVel = if (isDragging) dragVelocityPxPerSec else lensCenterX.velocity
                        val timeScale = if (spec.slowMotion) 5f else 1f
                        val speedNorm = (abs(activeVel) * timeScale / (dockWidthPx * 2.2f)).coerceIn(0f, 1f)
                        val clamped = computeClampedLens(activeVel)

                        val centerX = bleedPx + clamped.centerXInDock
                        val centerY = bleedPx + dockHeightPx * 0.5f
                        val dockCornerPx = with(density) { spec.dockCornerRadius.toPx() }.coerceAtMost(dockHeightPx * 0.5f)

                        val pinchPx = with(density) { spec.dockPinchDepth.toPx() }
                        val rimPx = with(density) { spec.lensRimWidth.toPx() }
                        val refractPx = with(density) { spec.refractionStrength.toPx() }
                        val baseDispPx = with(density) { spec.dispersionOffset.toPx() }
                        val boostedDispPx = baseDispPx * (1f + speedNorm * spec.velocityDispersionBoost)
                        val borderPx = with(density) { spec.lensBorderWidth.toPx() }

                        runtimeShader.setFloatUniform("resolution", size.width, size.height)
                        runtimeShader.setFloatUniform(
                            "dockBounds",
                            bleedPx,
                            bleedPx,
                            bleedPx + dockWidthPx,
                            bleedPx + dockHeightPx
                        )
                        runtimeShader.setFloatUniform("dockCornerRadius", dockCornerPx)
                        runtimeShader.setFloatUniform("lensCenter", centerX, centerY)
                        runtimeShader.setFloatUniform("lensHalfSize", clamped.halfWidth, clamped.halfHeight)
                        runtimeShader.setFloatUniform("cornerRadius", clamped.halfHeight)
                        runtimeShader.setFloatUniform("glassAmount", g)
                        runtimeShader.setFloatUniform("magnification", spec.magnification)
                        runtimeShader.setFloatUniform("dockPinchPx", pinchPx)
                        runtimeShader.setFloatUniform("rimWidth", rimPx)
                        runtimeShader.setFloatUniform("refractionStrength", refractPx)
                        runtimeShader.setFloatUniform("dispersionOffset", boostedDispPx)
                        runtimeShader.setFloatUniform("specularIntensity", spec.specularIntensity)
                        runtimeShader.setFloatUniform("borderWidth", borderPx)
                        runtimeShader.setFloatUniform(
                            "debugSampleCoords",
                            if (spec.debugShaderSampleCoords) 1f else 0f
                        )

                        renderEffect = AndroidRenderEffect
                            .createRuntimeShaderEffect(runtimeShader, "content")
                            .asComposeRenderEffect()
                    } else {
                        renderEffect = null
                    }
                    clip = false
                }
                // API < 33 graceful fallback: magnify 1.1x + rim stroke + highlight gradient
                // strictly masked to (lens capsule ∩ dock capsule)
                .drawWithContent {
                    val useFallback = (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || runtimeShader == null)
                    val g = glassAmount.value
                    if (!useFallback || g <= 0.002f) {
                        drawContent()
                    } else {
                        fallbackDockLayer.record {
                            this@drawWithContent.drawContent()
                        }
                        drawLayer(fallbackDockLayer)

                        val activeVel = if (isDragging) dragVelocityPxPerSec else lensCenterX.velocity
                        val clamped = computeClampedLens(activeVel)
                        val center = Offset(bleedPx + clamped.centerXInDock, bleedPx + dockHeightPx * 0.5f)
                        val rect = Rect(
                            left = center.x - clamped.halfWidth,
                            top = center.y - clamped.halfHeight,
                            right = center.x + clamped.halfWidth,
                            bottom = center.y + clamped.halfHeight
                        )
                        val capsulePath = Path().apply {
                            addRoundRect(RoundRect(rect, CornerRadius(clamped.halfHeight, clamped.halfHeight)))
                        }

                        clipPath(capsulePath) {
                            // Live unblurred backdrop inside the bubble overhang (behind the dock)
                            if (backdropState != null && backdropState.hasRecorded) {
                                val delta = backdropState.originInRoot - hostOriginInRoot
                                translate(left = delta.x, top = delta.y) {
                                    drawLayer(backdropState.graphicsLayer)
                                }
                            } else {
                                drawRect(
                                    color = Color(0xFF0A0A0E).copy(alpha = 0.45f * g),
                                    topLeft = rect.topLeft,
                                    size = rect.size
                                )
                            }

                            // Magnified dock interior
                            val mag = 1f + (spec.fallbackMagnifyScale - 1f) * g
                            scale(scale = mag, pivot = center) {
                                drawLayer(fallbackDockLayer)
                            }

                            // Clear glass specular top & bottom arcs
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0.0f to Color.White.copy(alpha = 0.36f * spec.specularIntensity * g),
                                    0.14f to Color.White.copy(alpha = 0.06f * g),
                                    0.50f to Color.White.copy(alpha = 0.03f * g),
                                    0.86f to Color.White.copy(alpha = 0.04f * g),
                                    1.0f to Color.White.copy(alpha = 0.24f * spec.specularIntensity * g),
                                    startY = rect.top,
                                    endY = rect.bottom
                                ),
                                topLeft = rect.topLeft,
                                size = rect.size
                            )
                        }

                        val strokePx = with(density) { spec.lensBorderWidth.toPx() }
                        drawRoundRect(
                            color = Color(0xFF08080C).copy(alpha = 0.56f * g),
                            topLeft = rect.topLeft,
                            size = rect.size,
                            cornerRadius = CornerRadius(clamped.halfHeight, clamped.halfHeight),
                            style = Stroke(width = strokePx)
                        )
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            // Layer 0 (API 33+): Live unblurred screen backdrop across the padded bleed halo
            // when the glass lens is active. The AGSL shader masks everything outside
            // (dock ∪ lens) to transparent, so this supplies real crisp screen pixels for the
            // overhanging top/bottom/side curved rims of the liquid glass bubble to refract!
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                runtimeShader != null &&
                backdropState != null &&
                backdropState.hasRecorded
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds()
                ) {
                    if (glassAmount.value > 0.002f) {
                        val delta = backdropState.originInRoot - hostOriginInRoot
                        translate(left = delta.x, top = delta.y) {
                            drawLayer(backdropState.graphicsLayer)
                        }
                    }
                }
            }

            // Actual dock pill centered inside the compact bleed host
            Box(
                modifier = Modifier
                    .size(width = dockWidthDp, height = dockHeightDp)
                    .onGloballyPositioned { coords ->
                        dockOriginInRoot = coords.positionInRoot()
                    }
            ) {
                val capsuleShape = RoundedCornerShape(spec.dockCornerRadius)

                // Layer 1: Blurred (22dp) + saturated (1.45x) screen backdrop behind dock
                if (backdropState != null && backdropState.hasRecorded) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .drawWithContent {
                                val g = glassAmount.value
                                val pinchPx = spec.dockPinchDepth.toPx()
                                if (g > 0.002f && pinchPx > 0.1f) {
                                    val activeVel = if (isDragging) dragVelocityPxPerSec else lensCenterX.velocity
                                    val clamped = computeClampedLens(activeVel)
                                    val r = spec.dockCornerRadius.toPx().coerceAtMost(size.height * 0.5f)
                                    val pinchPath = buildPinchedDockPath(
                                        width = size.width,
                                        height = size.height,
                                        cornerRadius = r,
                                        bubbleCenterX = clamped.centerXInDock,
                                        bubbleHalfW = clamped.halfWidth,
                                        pinchPx = pinchPx,
                                        glassAmount = g
                                    )
                                    clipPath(pinchPath) {
                                        this@drawWithContent.drawContent()
                                    }
                                } else {
                                    drawContent()
                                }
                            }
                    ) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(capsuleShape)
                                .graphicsLayer {
                                    if (backdropRenderEffect != null) {
                                        renderEffect = backdropRenderEffect
                                    }
                                    clip = true
                                }
                        ) {
                            val delta = backdropState.originInRoot - dockOriginInRoot
                            translate(left = delta.x, top = delta.y) {
                                drawLayer(backdropState.graphicsLayer)
                            }
                        }
                    }
                }

                // Layer 2: Luminous frosted liquid glass dock body + luminance floor +
                // subtle glass sheen + crisp top & bottom specular bevel rim + thin dark outer edge
                Canvas(
                    modifier = Modifier.fillMaxSize()
                ) {
                    val r = spec.dockCornerRadius.toPx().coerceAtMost(size.height * 0.5f)
                    val corner = CornerRadius(r, r)
                    val g = glassAmount.value
                    val pinchPx = spec.dockPinchDepth.toPx()
                    val rimPx = spec.rimWidth.toPx()
                    val halfRim = rimPx * 0.5f

                    val fillAlpha = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && backdropState != null) {
                        spec.dockFillAlpha
                    } else {
                        (spec.dockFillAlpha + 0.36f).coerceAtMost(0.88f)
                    }

                    val glassSheenBrush = Brush.verticalGradient(
                        0.0f to Color.White.copy(alpha = 0.09f),
                        0.15f to Color.White.copy(alpha = 0.02f),
                        0.50f to Color.Transparent,
                        0.85f to Color.White.copy(alpha = 0.015f),
                        1.0f to Color.White.copy(alpha = 0.055f)
                    )

                    val rimBrush = Brush.verticalGradient(
                        0.0f to Color.White.copy(alpha = spec.rimTopHighlightAlpha),
                        0.20f to Color.White.copy(alpha = spec.rimTopHighlightAlpha * 0.36f),
                        0.52f to Color.White.copy(alpha = 0.10f),
                        0.82f to Color.White.copy(alpha = spec.rimBottomHighlightAlpha * 0.48f),
                        1.0f to Color.White.copy(alpha = spec.rimBottomHighlightAlpha)
                    )

                    if (g <= 0.002f || pinchPx <= 0.1f) {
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
                        drawRoundRect(
                            brush = glassSheenBrush,
                            cornerRadius = corner
                        )
                        drawRoundRect(
                            brush = rimBrush,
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
                            style = Stroke(width = rimPx * 0.8f)
                        )
                    } else {
                        val activeVel = if (isDragging) dragVelocityPxPerSec else lensCenterX.velocity
                        val clamped = computeClampedLens(activeVel)
                        val outerPath = buildPinchedDockPath(
                            width = size.width,
                            height = size.height,
                            cornerRadius = r,
                            bubbleCenterX = clamped.centerXInDock,
                            bubbleHalfW = clamped.halfWidth,
                            pinchPx = pinchPx,
                            glassAmount = g,
                            insetPx = 0f
                        )
                        val innerRimPath = buildPinchedDockPath(
                            width = size.width,
                            height = size.height,
                            cornerRadius = r,
                            bubbleCenterX = clamped.centerXInDock,
                            bubbleHalfW = clamped.halfWidth,
                            pinchPx = pinchPx,
                            glassAmount = g,
                            insetPx = halfRim
                        )
                        drawPath(
                            path = outerPath,
                            color = spec.dockFillColor.copy(alpha = fillAlpha)
                        )
                        if (spec.dockLuminanceFloorAlpha > 0.001f) {
                            drawPath(
                                path = outerPath,
                                color = Color.White.copy(alpha = spec.dockLuminanceFloorAlpha)
                            )
                        }
                        drawPath(
                            path = outerPath,
                            brush = glassSheenBrush
                        )
                        drawPath(
                            path = innerRimPath,
                            brush = rimBrush,
                            style = Stroke(width = rimPx)
                        )
                        drawPath(
                            path = outerPath,
                            color = Color.Black.copy(alpha = spec.outerEdgeShadowAlpha),
                            style = Stroke(width = rimPx * 0.8f)
                        )
                    }
                }

                // Layer 3: Resting near-black selection capsule (#0B0B0B)
                // Clamped strictly inside dock bounds and fades rapidly as glassAmount rises
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val restingFade = (1f - glassAmount.value * 4.5f).coerceIn(0f, 1f)
                    val restingAlpha = spec.restingPillAlpha * restingFade * restingFade
                    if (restingAlpha > 0.005f) {
                        val activeVel = if (isDragging) dragVelocityPxPerSec else lensCenterX.velocity
                        val clamped = computeClampedLens(activeVel)
                        val left = clamped.centerXInDock - clamped.halfWidth
                        val top = (size.height * 0.5f) - clamped.halfHeight
                        drawRoundRect(
                            color = spec.restingPillColor.copy(alpha = restingAlpha),
                            topLeft = Offset(left, top),
                            size = Size(clamped.halfWidth * 2f, clamped.halfHeight * 2f),
                            cornerRadius = CornerRadius(clamped.halfHeight, clamped.halfHeight)
                        )
                    }
                }

                // Layer 4: Dual-layer partial-clipped tab icons + labels.
                // - Layer 4A (outside the bubble/pill): outline icon + unselected white, untouched.
                // - Layer 4B (inside the bubble/pill): solid-filled icon + accent color.
                // Clipped dynamically in the draw phase to the exact live bubble capsule so when
                // the bubble overlaps one or two icons, ONLY the portion inside the bubble switches
                // to solid fill + accent color while the outside portion remains untouched!
                val buildLensClipPath: (Float) -> Path = { dockH ->
                    val activeVel = if (isDragging) dragVelocityPxPerSec else lensCenterX.velocity
                    val clamped = computeClampedLens(activeVel)
                    val left = clamped.centerXInDock - clamped.halfWidth
                    val top = dockH * 0.5f - clamped.halfHeight
                    Path().apply {
                        addRoundRect(
                            RoundRect(
                                rect = Rect(
                                    left = left,
                                    top = top,
                                    right = left + clamped.halfWidth * 2f,
                                    bottom = top + clamped.halfHeight * 2f
                                ),
                                cornerRadius = CornerRadius(clamped.halfHeight, clamped.halfHeight)
                            )
                        )
                    }
                }

                // Layer 4A: Unselected tabs (outline + white) clipped strictly OUTSIDE the bubble
                Layout(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithContent {
                            clipPath(buildLensClipPath(size.height), clipOp = ClipOp.Difference) {
                                this@drawWithContent.drawContent()
                            }
                        },
                    content = {
                        tabs.forEachIndexed { index, tab ->
                            val isVisuallySelected = (index == visualSelectedIndex)
                            Box(
                                modifier = Modifier.onGloballyPositioned { coords ->
                                    val centerX = coords.positionInParent().x + coords.size.width * 0.5f
                                    if (index < measuredTabCentersPx.size) {
                                        measuredTabCentersPx[index] = centerX
                                    }
                                }
                            ) {
                                DockTabItem(
                                    tab = tab,
                                    isSelected = false,
                                    isSemanticallySelected = isVisuallySelected,
                                    includeSemantics = true,
                                    selectedContentColor = selectedContentColor,
                                    spec = spec
                                )
                            }
                        }
                    }
                ) { measurables, constraints ->
                    val width = constraints.maxWidth
                    val height = constraints.maxHeight
                    val loose = Constraints(
                        minWidth = 0,
                        maxWidth = width,
                        minHeight = 0,
                        maxHeight = height
                    )
                    val placeables = measurables.map { it.measure(loose) }
                    layout(width, height) {
                        placeables.forEachIndexed { index, placeable ->
                            val cx = layoutTabCentersPx[index].roundToInt()
                            val x = (cx - placeable.width / 2).coerceIn(0, (width - placeable.width).coerceAtLeast(0))
                            val y = ((height - placeable.height) / 2).coerceAtLeast(0)
                            placeable.placeRelative(x, y)
                        }
                    }
                }

                // Layer 4B: Selected tabs (solid filled + accent color) clipped strictly INSIDE the bubble
                Layout(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithContent {
                            clipPath(buildLensClipPath(size.height), clipOp = ClipOp.Intersect) {
                                this@drawWithContent.drawContent()
                            }
                        },
                    content = {
                        tabs.forEach { tab ->
                            DockTabItem(
                                tab = tab,
                                isSelected = true,
                                isSemanticallySelected = true,
                                includeSemantics = false,
                                selectedContentColor = selectedContentColor,
                                spec = spec
                            )
                        }
                    }
                ) { measurables, constraints ->
                    val width = constraints.maxWidth
                    val height = constraints.maxHeight
                    val loose = Constraints(
                        minWidth = 0,
                        maxWidth = width,
                        minHeight = 0,
                        maxHeight = height
                    )
                    val placeables = measurables.map { it.measure(loose) }
                    layout(width, height) {
                        placeables.forEachIndexed { index, placeable ->
                            val cx = layoutTabCentersPx[index].roundToInt()
                            val x = (cx - placeable.width / 2).coerceIn(0, (width - placeable.width).coerceAtLeast(0))
                            val y = ((height - placeable.height) / 2).coerceAtLeast(0)
                            placeable.placeRelative(x, y)
                        }
                    }
                }
            }
        }

        // Optional Debug Overlay: outlines dock bounds (cyan), clamped lens bounds (lime),
        // lensCenterX crosshair, and live numeric readout
        if (spec.showDebugOverlay) {
            Box(
                modifier = Modifier.size(width = dockWidthDp, height = dockHeightDp)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val dockR = spec.dockCornerRadius.toPx().coerceAtMost(size.height * 0.5f)
                    // Dock bounds (cyan)
                    drawRoundRect(
                        color = Color(0xFF00E5FF),
                        cornerRadius = CornerRadius(dockR, dockR),
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                    // Clamped lens bounds (lime)
                    val activeVel = if (isDragging) dragVelocityPxPerSec else lensCenterX.velocity
                    val clamped = computeClampedLens(activeVel)
                    val left = clamped.centerXInDock - clamped.halfWidth
                    val top = size.height * 0.5f - clamped.halfHeight
                    drawRoundRect(
                        color = Color(0xFF76FF03),
                        topLeft = Offset(left, top),
                        size = Size(clamped.halfWidth * 2f, clamped.halfHeight * 2f),
                        cornerRadius = CornerRadius(clamped.halfHeight, clamped.halfHeight),
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                    // lensCenterX vertical crosshair (magenta)
                    drawLine(
                        color = Color(0xFFFF4081),
                        start = Offset(clamped.centerXInDock, 0f),
                        end = Offset(clamped.centerXInDock, size.height),
                        strokeWidth = 1.5.dp.toPx()
                    )
                }

                Text(
                    text = "cx=${lensCenterX.value.roundToInt()}px  g=${"%.2f".format(glassAmount.value)}  v=${lensCenterX.velocity.roundToInt()}",
                    color = Color(0xFF76FF03),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .background(Color(0xCC000000), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                )
            }
        }
    }
}

@Composable
private fun DockTabItem(
    tab: LiquidGlassTab,
    isSelected: Boolean,
    isSemanticallySelected: Boolean = isSelected,
    includeSemantics: Boolean = true,
    selectedContentColor: Color,
    spec: DockSpec
) {
    val iconColor = if (isSelected) selectedContentColor else Color.White.copy(alpha = spec.unselectedIconAlpha)
    val labelColor = if (isSelected) selectedContentColor else Color.White.copy(alpha = spec.unselectedLabelAlpha)
    // Match weight across selected/unselected layers so text sliced across the bubble edge aligns seamlessly
    val labelWeight = FontWeight.SemiBold

    val itemModifier = if (includeSemantics) {
        Modifier
            .testTag("nav_${tab.id}")
            .semantics {
                role = Role.Tab
                selected = isSemanticallySelected
                contentDescription = tab.label
            }
    } else {
        Modifier
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = itemModifier
    ) {
        Box(
            modifier = Modifier.size(if (tab.isAvatar) spec.avatarSize else spec.iconSize),
            contentAlignment = Alignment.Center
        ) {
            if (tab.isAvatar) {
                if (tab.avatarContent != null) {
                    Box(
                        modifier = Modifier
                            .size(spec.avatarSize)
                            .clip(CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        tab.avatarContent.invoke()
                    }
                } else {
                    DefaultProfileAvatar(
                        isSelected = isSelected,
                        modifier = Modifier.size(spec.avatarSize)
                    )
                }
            } else {
                val vector = if (isSelected) {
                    tab.filledIcon ?: tab.outlineIcon
                } else {
                    tab.outlineIcon ?: tab.filledIcon
                }
                if (vector != null) {
                    Icon(
                        imageVector = vector,
                        contentDescription = null,
                        tint = iconColor,
                        modifier = Modifier.size(spec.iconSize)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(spec.iconLabelGap))

        Text(
            text = tab.label,
            color = labelColor,
            fontSize = spec.labelFontSize,
            fontWeight = labelWeight,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Visible,
            lineHeight = spec.labelFontSize
        )
    }
}

@Composable
private fun DefaultProfileAvatar(
    isSelected: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF43C6AC),
                        Color(0xFF2E86DE),
                        Color(0xFF7B4397)
                    )
                )
            )
            .drawBehind {
                if (isSelected) {
                    drawCircle(
                        color = Color.White.copy(alpha = 0.85f),
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            drawCircle(
                color = Color.White.copy(alpha = 0.92f),
                radius = size.width * 0.19f,
                center = Offset(cx, size.height * 0.37f)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.88f),
                radius = size.width * 0.34f,
                center = Offset(cx, size.height * 0.92f)
            )
        }
    }
}

/**
 * Converts a dock-local X coordinate into a continuous fractional tab index in `0f..centers.lastIndex`.
 */
private fun computeFractionalIndex(x: Float, centers: List<Float>): Float {
    if (centers.size <= 1) return 0f
    if (x <= centers.first()) return 0f
    if (x >= centers.last()) return centers.lastIndex.toFloat()
    for (i in 0 until centers.lastIndex) {
        val c0 = centers[i]
        val c1 = centers[i + 1]
        if (x <= c1) {
            val span = (c1 - c0).coerceAtLeast(1f)
            return i + ((x - c0) / span).coerceIn(0f, 1f)
        }
    }
    return centers.lastIndex.toFloat()
}

/**
 * Finds the tab slot containing [x], using midpoints between adjacent tab centers as boundaries.
 */
private fun findSlotIndex(x: Float, centers: List<Float>): Int {
    if (centers.size <= 1) return 0
    for (i in 0 until centers.lastIndex) {
        val boundary = (centers[i] + centers[i + 1]) * 0.5f
        if (x < boundary) return i
    }
    return centers.lastIndex
}

/**
 * Soft iOS-style rubber-banding for dragging past the first or last tab.
 */
private fun rubberBand(overshoot: Float, maxRange: Float): Float {
    if (overshoot <= 0f || maxRange <= 0f) return 0f
    val c = 0.55f
    return (1f - (1f / ((overshoot * c / maxRange) + 1f))) * maxRange
}

/**
 * Builds the pinched dock capsule Path matching `sdPinchedDock` in AGSL (`───╲_________╱───`):
 * - Straight horizontal plateau (`pinchPx * glassAmount` inset top & bottom) across the interior of
 *   the bubble (`|x - cx| <= 0.56 * bubbleHalfW`).
 * - Smooth `C1` ramp extending out to `1.24 * bubbleHalfW` outside the bubble's left & right shoulders
 *   so the outside dock edge connects seamlessly into the straight inside shrink line.
 */
private fun buildPinchedDockPath(
    width: Float,
    height: Float,
    cornerRadius: Float,
    bubbleCenterX: Float,
    bubbleHalfW: Float,
    pinchPx: Float,
    glassAmount: Float,
    insetPx: Float = 0f,
    offsetX: Float = 0f,
    offsetY: Float = 0f
): Path {
    val path = Path()
    val w = (width - insetPx * 2f).coerceAtLeast(2f)
    val h = (height - insetPx * 2f).coerceAtLeast(2f)
    val dockHalfH = h * 0.5f
    val baseR = (cornerRadius - insetPx).coerceIn(0f, dockHalfH)
    val centerY = offsetY + height * 0.5f
    val flatEnd = bubbleHalfW * 0.62f
    val rampEnd = max(bubbleHalfW * 1.08f, flatEnd + 1f)
    val steps = 110

    fun halfSpanAt(u: Float): Pair<Float, Float> {
        val localX = w * u
        val xInDock = insetPx + localX
        val dx = abs(xInDock - bubbleCenterX)
        val t = ((dx - flatEnd) / (rampEnd - flatEnd)).coerceIn(0f, 1f)
        val smooth = t * t * (3f - 2f * t)
        val pFactor = 1f - smooth
        val localHalfH = (dockHalfH - pinchPx * pFactor * glassAmount).coerceAtLeast(8f)
        val localR = min(baseR, localHalfH)
        val endDist = min(localX, w - localX)
        val halfSpanY = if (endDist >= localR) {
            localHalfH
        } else {
            val dxEnd = localR - endDist
            sqrt((localR * localR - dxEnd * dxEnd).coerceAtLeast(0f))
        }
        return (offsetX + xInDock) to halfSpanY
    }

    for (i in 0..steps) {
        val u = ((1.0 - cos(PI * i / steps)) * 0.5).toFloat()
        val (px, halfSpanY) = halfSpanAt(u)
        val topY = centerY - halfSpanY
        if (i == 0) path.moveTo(px, topY) else path.lineTo(px, topY)
    }
    for (i in steps downTo 0) {
        val u = ((1.0 - cos(PI * i / steps)) * 0.5).toFloat()
        val (px, halfSpanY) = halfSpanAt(u)
        val botY = centerY + halfSpanY
        path.lineTo(px, botY)
    }
    path.close()
    return path
}

private const val FALLBACK_AGSL_SOURCE = """
uniform shader content;
uniform float2 resolution;
uniform float4 dockBounds;
uniform float dockCornerRadius;
uniform float2 lensCenter;
uniform float2 lensHalfSize;
uniform float cornerRadius;
uniform float glassAmount;
uniform float magnification;
uniform float dockPinchPx;
uniform float rimWidth;
uniform float refractionStrength;
uniform float dispersionOffset;
uniform float specularIntensity;
uniform float borderWidth;
uniform float debugSampleCoords;

float sdRoundedBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r);
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

float2 sdNormal(float2 p, float2 b, float r) {
    float eps = 1.0;
    float dx = sdRoundedBox(p + float2(eps, 0.0), b, r) - sdRoundedBox(p - float2(eps, 0.0), b, r);
    float dy = sdRoundedBox(p + float2(0.0, eps), b, r) - sdRoundedBox(p - float2(0.0, eps), b, r);
    return normalize(float2(dx, dy) + float2(1e-5, 1e-5));
}

half4 sampleScene(float2 pt) {
    float2 clampedPt = clamp(pt, float2(1.0), max(resolution - float2(1.0), float2(1.0)));
    half4 c = content.eval(clampedPt);
    if (c.a < half(0.98)) {
        half fallbackA = half(0.42);
        half4 fallback = half4(0.03 * fallbackA, 0.03 * fallbackA, 0.035 * fallbackA, fallbackA);
        c = c + fallback * (half(1.0) - c.a);
    }
    return c;
}

half4 main(float2 coord) {
    half4 orig = content.eval(coord);
    if (glassAmount <= 0.001) return orig;
    float2 dockCenter = 0.5 * (dockBounds.xy + dockBounds.zw);
    float2 dockHalfSize = 0.5 * (dockBounds.zw - dockBounds.xy);
    float dockR = min(dockCornerRadius, dockHalfSize.y);
    float dDock = sdRoundedBox(coord - dockCenter, dockHalfSize, dockR);
    float dockMask = 1.0 - smoothstep(-0.85, 0.85, dDock);
    half4 origDockOnly = orig * half(dockMask);
    float2 p = coord - lensCenter;
    float r = min(cornerRadius, min(lensHalfSize.x, lensHalfSize.y));
    float d = sdRoundedBox(p, lensHalfSize, r);
    float aa = 0.85;
    float shadowRange = 6.0;
    if (d > shadowRange) return origDockOnly;
    if (d > borderWidth + aa) {
        float shadowBand = (1.0 - smoothstep(0.0, shadowRange, d)) * dockMask;
        origDockOnly.rgb *= half(1.0 - shadowBand * 0.18 * glassAmount);
        return origDockOnly;
    }
    float insideMask = 1.0 - smoothstep(-aa, aa, d);
    float strictInside = 1.0 - smoothstep(-1.0, 0.0, d);
    float rimW = max(rimWidth, 2.0);
    float edge = clamp(1.0 + d / rimW, 0.0, 1.0) * strictInside;
    float rimSmooth = edge * edge * (3.0 - 2.0 * edge);
    float domeSlope = edge / sqrt(max(1.0 - edge * edge * 0.86, 0.14));
    float slopeNorm = clamp(domeSlope / 2.67, 0.0, 1.0);
    float2 n = sdNormal(p, lensHalfSize, r);
    float circleDelta = sqrt(max(r * r - dockHalfSize.y * dockHalfSize.y, 0.0));
    float xMeet = max(lensHalfSize.x - r, 0.0) + circleDelta;
    float flatEnd = max(lensHalfSize.x - r * 0.92, 0.0);
    float pinchX = 1.0 - smoothstep(flatEnd, max(xMeet, flatEnd + 1.0), abs(p.x));
    float effMagX = mix(1.0, max(magnification, 1.0), glassAmount);
    float effMagY = mix(1.0, 1.0 + (max(magnification, 1.0) - 1.0) * 0.22, glassAmount * pinchX);
    float distFromDockEndX = min(coord.x - dockBounds.x, dockBounds.z - coord.x);
    float endCapOverhang = 1.0 - smoothstep(-2.0, max(rimW * 1.1, 16.0), distFromDockEndX);
    float refractXMag = (rimSmooth * 0.35 + slopeNorm * 0.65) * (refractionStrength * 0.82) * glassAmount;
    float refractXDir = mix(-1.0, 0.45, endCapOverhang);
    float refractY = (rimSmooth * 0.45 + slopeNorm * 0.55) * refractionStrength * glassAmount * pinchX;
    float iconZoneY = 1.0 - smoothstep(dockHalfSize.y * 0.58, dockHalfSize.y * 0.86, abs(p.y));
    float cornerWarpY = -n.y * refractXMag * 0.52 * (1.0 - pinchX) * iconZoneY * (1.0 - endCapOverhang);
    float2 baseSample = float2(
        lensCenter.x + p.x / effMagX + n.x * refractXMag * refractXDir,
        lensCenter.y + p.y / effMagY + n.y * refractY + cornerWarpY
    );
    if (debugSampleCoords > 0.5) {
        float2 uv = clamp(baseSample / max(resolution, float2(1.0)), float2(0.0), float2(1.0));
        return mix(origDockOnly, half4(half(uv.x), half(uv.y), half(pinchX), 1.0), half(insideMask * glassAmount));
    }
    float dispProfile = rimSmooth * 0.40 + slopeNorm * 0.60;
    float dispScale = dispProfile * dispersionOffset * glassAmount;
    float2 dispVec = float2(n.x * 1.25, n.y * 0.45 * pinchX + n.y * 0.65 * (1.0 - pinchX) * iconZoneY) * dispScale;
    half4 sR2 = sampleScene(baseSample - dispVec * 1.25);
    half4 sR1 = sampleScene(baseSample - dispVec * 0.60);
    half4 sG0 = sampleScene(baseSample);
    half4 sB1 = sampleScene(baseSample + dispVec * 0.60);
    half4 sB2 = sampleScene(baseSample + dispVec * 1.25);
    half rCh = sR2.r * half(0.50) + sR1.r * half(0.50);
    half gCh = sR1.g * half(0.30) + sG0.g * half(0.40) + sB1.g * half(0.30);
    half bCh = sB1.b * half(0.50) + sB2.b * half(0.50);
    half aCh = max(sG0.a, max(max(sR2.a, sB2.a), max(sR1.a, sB1.a)));
    half4 refracted = half4(rCh, gCh, bCh, aCh);
    float centerClarity = 0.018 * glassAmount * strictInside;
    refracted.rgb += half3(centerClarity) * refracted.a;
    float tightLip = smoothstep(0.76, 0.96, edge) * (1.0 - smoothstep(0.96, 1.02, edge));
    float topArc = smoothstep(-0.15, -0.88, n.y);
    float bottomArc = smoothstep(0.20, 0.90, n.y);
    float ax = abs(n.x);
    float sideGlint = ax * ax * ax * ax;
    float specularLight = (
        tightLip * (topArc * 0.36 + bottomArc * 0.18 + sideGlint * 0.10)
    ) * specularIntensity * glassAmount;
    refracted.rgb += half3(specularLight) * refracted.a;
    float innerLipShade = smoothstep(0.90, 1.0, edge) * (0.12 + 0.10 * ax) * glassAmount;
    refracted.rgb *= half(1.0 - innerLipShade);
    refracted.rgb = clamp(refracted.rgb, half3(0.0), half3(1.0));
    refracted.a = clamp(max(refracted.a, max(refracted.r, max(refracted.g, refracted.b))), half(0.0), half(1.0));
    half4 result = mix(origDockOnly, refracted, half(insideMask * glassAmount));
    float outlineMask = (1.0 - smoothstep(0.0, max(borderWidth, 0.60), abs(d))) * glassAmount;
    half outlineA = half(outlineMask * 0.64);
    half4 darkRim = half4(0.02 * outlineA, 0.02 * outlineA, 0.03 * outlineA, outlineA);
    return mix(result, darkRim, outlineA);
}
"""
