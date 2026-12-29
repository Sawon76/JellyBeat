package com.example.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.LocalShadeTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Horizontal slider using JellyBeat's iOS 26 "Liquid Glass" toggle-style pill button thumb.
 *
 * At rest: crisp white stadium pill button (`28×18dp`) over a two-tone rounded track.
 * On press/slide: inflates into a 3D refractive Liquid Glass droplet (`40×27dp`) that refracts
 * the active/inactive slider track beneath it with accent rim light-piping.
 */
@Composable
fun LiquidGlassHorizontalSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    enabled: Boolean = true,
    activeTrackColor: Color? = null,
    inactiveTrackColor: Color? = null,
    step: Float = 0f,
    onDoubleTapReset: (() -> Unit)? = null
) {
    val tokens = LocalShadeTokens.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val viewConfig = LocalViewConfiguration.current
    val coroutineScope = rememberCoroutineScope()

    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnDoubleTapReset by rememberUpdatedState(onDoubleTapReset)
    val currentRange by rememberUpdatedState(valueRange)
    val currentStep by rememberUpdatedState(step)

    val activeCol = activeTrackColor ?: tokens.accent
    val inactiveCol = inactiveTrackColor ?: if (tokens.isDark) {
        Color.White.copy(alpha = 0.24f)
    } else {
        Color.Black.copy(alpha = 0.16f)
    }
    val zeroTickColor = if (tokens.isDark) {
        Color.White.copy(alpha = 0.45f)
    } else {
        Color.Black.copy(alpha = 0.30f)
    }

    val runtimeShader = remember(context) { loadSliderRuntimeShader(context) }

    val rangeSpan = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-5f)
    val fraction = ((value - valueRange.start) / rangeSpan).coerceIn(0f, 1f)

    val glassAmount = remember { Animatable(0f) }
    val lensInflate = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var dragVelPx by remember { mutableFloatStateOf(0f) }
    var lastTapUptimeMs by remember { mutableLongStateOf(0L) }
    var glassJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(isDragging) {
        if (isDragging) {
            while (true) {
                delay(16L)
                dragVelPx *= 0.78f
                if (abs(dragVelPx) < 4f) dragVelPx = 0f
            }
        }
    }

    fun inflateThumb() {
        glassJob?.cancel()
        glassJob = coroutineScope.launch {
            launch { glassAmount.animateTo(1f, tween(55)) }
            launch {
                lensInflate.animateTo(
                    1f,
                    spring(dampingRatio = 0.58f, stiffness = 640f)
                )
            }
        }
    }

    fun deflateThumb() {
        glassJob?.cancel()
        glassJob = coroutineScope.launch {
            try {
                delay(50L)
                launch { glassAmount.animateTo(0f, tween(90)) }
                launch {
                    lensInflate.animateTo(
                        0f,
                        spring(dampingRatio = 0.76f, stiffness = 560f)
                    )
                }
            } catch (_: CancellationException) {
            }
        }
    }

    val restThumbW = 28.dp
    val restThumbH = 18.dp
    val inflatedThumbW = 40.dp
    val inflatedThumbH = 27.dp
    val trackHeight = 6.dp
    val sidePad = 21.dp

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .then(
                if (enabled) {
                    Modifier.pointerInput(Unit) {
                        val sidePadPx = sidePad.toPx()
                        val doubleTapTimeout = viewConfig.doubleTapTimeoutMillis
                        val touchSlop = viewConfig.touchSlop
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()

                            val now = down.uptimeMillis
                            val isDoubleTapCandidate = currentOnDoubleTapReset != null &&
                                (now - lastTapUptimeMs) in 1..doubleTapTimeout

                            inflateThumb()

                            if (isDoubleTapCandidate) {
                                lastTapUptimeMs = 0L
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                currentOnDoubleTapReset?.invoke()
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val ch = ev.changes.firstOrNull { it.id == down.id }
                                        ?: ev.changes.firstOrNull()
                                    if (ch == null || !ch.pressed) {
                                        deflateThumb()
                                        break
                                    }
                                    ch.consume()
                                }
                                return@awaitEachGesture
                            }

                            lastTapUptimeMs = now
                            isDragging = true
                            var movedFar = false

                            val velocityTracker = VelocityTracker()
                            velocityTracker.addPosition(down.uptimeMillis, down.position)

                            fun emitForX(x: Float) {
                                val minX = sidePadPx
                                val maxX = (size.width - sidePadPx).coerceAtLeast(minX + 1f)
                                val f = ((x - minX) / (maxX - minX)).coerceIn(0f, 1f)
                                val r = currentRange
                                val rawVal = r.start + f * (r.endInclusive - r.start)
                                val s = currentStep
                                val nextVal = if (s > 0f) {
                                    (kotlin.math.round((rawVal - r.start) / s) * s + r.start)
                                        .coerceIn(r.start, r.endInclusive)
                                } else {
                                    rawVal
                                }
                                currentOnValueChange(nextVal)
                            }

                            emitForX(down.position.x)

                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                    ?: event.changes.firstOrNull()
                                if (change == null || !change.pressed) {
                                    isDragging = false
                                    dragVelPx = 0f
                                    if (movedFar) lastTapUptimeMs = 0L
                                    deflateThumb()
                                    break
                                }
                                val delta = change.positionChange()
                                if (delta != Offset.Zero) {
                                    if (abs(change.position.x - down.position.x) > touchSlop) {
                                        movedFar = true
                                    }
                                    change.consume()
                                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                                    val vx = velocityTracker.calculateVelocity().x
                                    dragVelPx = dragVelPx * 0.35f + vx * 0.65f
                                    emitForX(change.position.x)
                                }
                            }
                        }
                    }
                } else {
                    Modifier
                }
            )
    ) {
        val padPx = sidePad.toPx()
        val trkH = trackHeight.toPx()
        val cy = size.height * 0.5f
        val trackLeft = padPx
        val trackRight = (size.width - padPx).coerceAtLeast(trackLeft + 1f)
        val trackTop = cy - trkH * 0.5f
        val trackBottom = cy + trkH * 0.5f
        val trackR = trkH * 0.5f

        val thumbX = trackLeft + (trackRight - trackLeft) * fraction
        val thumbY = cy

        val g = glassAmount.value.coerceIn(0f, 1f)
        val inf = lensInflate.value.coerceIn(0f, 1.25f)
        val speedNorm = (abs(dragVelPx) / (size.width.coerceAtLeast(1f) * 2.5f)).coerceIn(0f, 1f)
        val shrink = speedNorm * 0.08f * g

        val rW = restThumbW.toPx()
        val rH = restThumbH.toPx()
        val fW = inflatedThumbW.toPx()
        val fH = inflatedThumbH.toPx()
        val curW = (rW + (fW - rW) * inf) * (1f - shrink)
        val curH = (rH + (fH - rH) * inf) * (1f + shrink * 0.14f)
        val halfW = curW * 0.5f
        val halfH = curH * 0.5f
        val borderPx = 1.dp.toPx()
        val alphaMul = if (enabled) 1f else 0.48f

        val actCol = activeCol.copy(alpha = activeCol.alpha * alphaMul)
        val inactCol = inactiveCol.copy(alpha = inactiveCol.alpha * alphaMul)
        val activeStart = trackLeft
        val activeEnd = max(trackLeft, thumbX)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && runtimeShader != null) {
            runtimeShader.setFloatUniform("resolution", size.width, size.height)
            runtimeShader.setFloatUniform("trackBounds", trackLeft, trackTop, trackRight, trackBottom)
            runtimeShader.setFloatUniform("trackCornerRadius", trackR)
            runtimeShader.setFloatUniform("activeRange", activeStart, activeEnd)
            runtimeShader.setFloatUniform("isVertical", 0f)
            runtimeShader.setFloatUniform("activeColor", actCol.red, actCol.green, actCol.blue, actCol.alpha)
            runtimeShader.setFloatUniform("inactiveColor", inactCol.red, inactCol.green, inactCol.blue, inactCol.alpha)
            runtimeShader.setFloatUniform("lensCenter", thumbX, thumbY)
            runtimeShader.setFloatUniform("lensHalfSize", halfW, halfH)
            runtimeShader.setFloatUniform("lensCornerRadius", halfH)
            runtimeShader.setFloatUniform("glassAmount", g)
            runtimeShader.setFloatUniform("thumbAlpha", if (enabled) 1f else 0.55f)
            runtimeShader.setFloatUniform("borderWidth", borderPx)

            drawRect(
                brush = ShaderBrush(runtimeShader),
                topLeft = Offset.Zero,
                size = size
            )
        } else {
            drawSliderCanvasFallback(
                trackRect = Rect(trackLeft, trackTop, trackRight, trackBottom),
                trackR = trackR,
                activeRect = if (activeEnd - activeStart > 0.75f) {
                    Rect(activeStart, trackTop, activeEnd, trackBottom)
                } else {
                    null
                },
                activeCol = actCol,
                inactiveCol = inactCol,
                lensCenter = Offset(thumbX, thumbY),
                halfW = halfW,
                halfH = halfH,
                glassAmount = g,
                thumbAlpha = if (enabled) 1f else 0.55f,
                borderPx = borderPx,
                hasActiveUnderThumb = fraction > 0.03f
            )
        }
    }
}

/**
 * Vertical bipolar graphic EQ fader slider (`-1200..+1200 mB`) using JellyBeat's
 * iOS 26 "Liquid Glass" toggle-style pill button thumb, with center-zero active fill
 * and double-tap-to-center (`0.0 dB`).
 */
@Composable
fun LiquidGlassVerticalEqSlider(
    valueMb: Int,
    onValueChange: (Int) -> Unit,
    onDoubleTapReset: () -> Unit,
    modifier: Modifier = Modifier,
    minMb: Int = -1200,
    maxMb: Int = 1200,
    enabled: Boolean = true,
    activeTrackColor: Color? = null,
    inactiveTrackColor: Color? = null
) {
    val tokens = LocalShadeTokens.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val viewConfig = LocalViewConfiguration.current
    val coroutineScope = rememberCoroutineScope()

    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnDoubleTapReset by rememberUpdatedState(onDoubleTapReset)

    val activeCol = activeTrackColor ?: tokens.accent
    val inactiveCol = inactiveTrackColor ?: if (tokens.isDark) {
        Color.White.copy(alpha = 0.24f)
    } else {
        Color.Black.copy(alpha = 0.16f)
    }
    val zeroTickColor = if (tokens.isDark) {
        Color.White.copy(alpha = 0.45f)
    } else {
        Color.Black.copy(alpha = 0.30f)
    }

    val runtimeShader = remember(context) { loadSliderRuntimeShader(context) }

    val span = (maxMb - minMb).coerceAtLeast(1).toFloat()
    // norm: 0f = bottom (-12 dB), 0.5f = center (0 dB), 1f = top (+12 dB)
    val norm = ((valueMb - minMb).toFloat() / span).coerceIn(0f, 1f)

    val glassAmount = remember { Animatable(0f) }
    val lensInflate = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var dragVelPy by remember { mutableFloatStateOf(0f) }
    var lastTapUptimeMs by remember { mutableLongStateOf(0L) }
    var glassJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(isDragging) {
        if (isDragging) {
            while (true) {
                delay(16L)
                dragVelPy *= 0.78f
                if (abs(dragVelPy) < 4f) dragVelPy = 0f
            }
        }
    }

    fun inflateThumb() {
        glassJob?.cancel()
        glassJob = coroutineScope.launch {
            launch { glassAmount.animateTo(1f, tween(55)) }
            launch {
                lensInflate.animateTo(
                    1f,
                    spring(dampingRatio = 0.58f, stiffness = 640f)
                )
            }
        }
    }

    fun deflateThumb() {
        glassJob?.cancel()
        glassJob = coroutineScope.launch {
            try {
                delay(50L)
                launch { glassAmount.animateTo(0f, tween(90)) }
                launch {
                    lensInflate.animateTo(
                        0f,
                        spring(dampingRatio = 0.76f, stiffness = 560f)
                    )
                }
            } catch (_: CancellationException) {
            }
        }
    }

    // Horizontal toggle-style stadium fader button: 28x18dp at rest -> 38x25dp Liquid Glass droplet on press/slide
    val restThumbW = 28.dp
    val restThumbH = 18.dp
    val inflatedThumbW = 38.dp
    val inflatedThumbH = 25.dp
    val trackWidth = 6.dp
    val vertPad = 16.dp

    Canvas(
        modifier = modifier
            .width(52.dp)
            .fillMaxHeight()
            .then(
                if (enabled) {
                    Modifier.pointerInput(minMb, maxMb) {
                        val vertPadPx = vertPad.toPx()
                        val doubleTapTimeout = viewConfig.doubleTapTimeoutMillis
                        val touchSlop = viewConfig.touchSlop

                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()

                            val now = down.uptimeMillis
                            val isDoubleTapCandidate = (now - lastTapUptimeMs) in 1..doubleTapTimeout

                            inflateThumb()

                            if (isDoubleTapCandidate) {
                                lastTapUptimeMs = 0L
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                currentOnDoubleTapReset()
                                // Wait for finger up cleanly without overriding the reset value
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val ch = ev.changes.firstOrNull { it.id == down.id }
                                        ?: ev.changes.firstOrNull()
                                    if (ch == null || !ch.pressed) {
                                        deflateThumb()
                                        break
                                    }
                                    ch.consume()
                                }
                                return@awaitEachGesture
                            }

                            lastTapUptimeMs = now
                            isDragging = true
                            val velocityTracker = VelocityTracker()
                            velocityTracker.addPosition(down.uptimeMillis, down.position)
                            var movedFar = false

                            fun emitForY(y: Float) {
                                val topY = vertPadPx
                                val botY = (size.height - vertPadPx).coerceAtLeast(topY + 1f)
                                // Top = maxMb (+1200), Bottom = minMb (-1200), quantized to 0.5 dB (50 mB) steps
                                val f = (1f - ((y - topY) / (botY - topY))).coerceIn(0f, 1f)
                                val rawMb = minMb + f * (maxMb - minMb)
                                val quantizedMb = ((rawMb / 50f).let { kotlin.math.round(it) } * 50f)
                                    .toInt()
                                    .coerceIn(minMb, maxMb)
                                currentOnValueChange(quantizedMb)
                            }

                            emitForY(down.position.y)

                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                    ?: event.changes.firstOrNull()
                                if (change == null || !change.pressed) {
                                    isDragging = false
                                    dragVelPy = 0f
                                    if (movedFar) {
                                        lastTapUptimeMs = 0L
                                    }
                                    deflateThumb()
                                    break
                                }
                                val delta = change.positionChange()
                                if (delta != Offset.Zero) {
                                    if (abs(change.position.y - down.position.y) > touchSlop) {
                                        movedFar = true
                                    }
                                    change.consume()
                                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                                    val vy = velocityTracker.calculateVelocity().y
                                    dragVelPy = dragVelPy * 0.35f + vy * 0.65f
                                    emitForY(change.position.y)
                                }
                            }
                        }
                    }
                } else {
                    Modifier
                }
            )
    ) {
        val padPx = vertPad.toPx()
        val trkW = trackWidth.toPx()
        val cx = size.width * 0.5f
        val trackTop = padPx
        val trackBottom = (size.height - padPx).coerceAtLeast(trackTop + 1f)
        val trackLeft = cx - trkW * 0.5f
        val trackRight = cx + trkW * 0.5f
        val trackR = trkW * 0.5f
        val midY = (trackTop + trackBottom) * 0.5f

        // Top = norm 1f, Bottom = norm 0f
        val thumbY = trackBottom - (trackBottom - trackTop) * norm
        val thumbX = cx

        val g = glassAmount.value.coerceIn(0f, 1f)
        val inf = lensInflate.value.coerceIn(0f, 1.25f)
        val speedNorm = (abs(dragVelPy) / (size.height.coerceAtLeast(1f) * 2.5f)).coerceIn(0f, 1f)
        val shrink = speedNorm * 0.08f * g

        val rW = restThumbW.toPx()
        val rH = restThumbH.toPx()
        val fW = inflatedThumbW.toPx()
        val fH = inflatedThumbH.toPx()
        // Subtle water-droplet contraction horizontally while moving vertically fast
        val curW = (rW + (fW - rW) * inf) * (1f - shrink * 0.85f)
        val curH = (rH + (fH - rH) * inf) * (1f + shrink * 0.25f)
        val halfW = curW * 0.5f
        val halfH = curH * 0.5f
        val borderPx = 1.dp.toPx()
        val alphaMul = if (enabled) 1f else 0.48f

        val actCol = activeCol.copy(alpha = activeCol.alpha * alphaMul)
        val inactCol = inactiveCol.copy(alpha = inactiveCol.alpha * alphaMul)

        // Bipolar active track range: from center (0 dB) to current thumbY
        val activeStart = min(midY, thumbY)
        val activeEnd = max(midY, thumbY)

        // Draw crisp 0 dB center reference tick across the track behind the thumb
        val tickHalfW = 9.dp.toPx()
        drawLine(
            color = zeroTickColor,
            start = Offset(cx - tickHalfW, midY),
            end = Offset(cx + tickHalfW, midY),
            strokeWidth = 1.5.dp.toPx(),
            cap = StrokeCap.Round
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && runtimeShader != null) {
            runtimeShader.setFloatUniform("resolution", size.width, size.height)
            runtimeShader.setFloatUniform("trackBounds", trackLeft, trackTop, trackRight, trackBottom)
            runtimeShader.setFloatUniform("trackCornerRadius", trackR)
            runtimeShader.setFloatUniform("activeRange", activeStart, activeEnd)
            runtimeShader.setFloatUniform("isVertical", 1f)
            runtimeShader.setFloatUniform("activeColor", actCol.red, actCol.green, actCol.blue, actCol.alpha)
            runtimeShader.setFloatUniform("inactiveColor", inactCol.red, inactCol.green, inactCol.blue, inactCol.alpha)
            runtimeShader.setFloatUniform("lensCenter", thumbX, thumbY)
            runtimeShader.setFloatUniform("lensHalfSize", halfW, halfH)
            runtimeShader.setFloatUniform("lensCornerRadius", halfH)
            runtimeShader.setFloatUniform("glassAmount", g)
            runtimeShader.setFloatUniform("thumbAlpha", if (enabled) 1f else 0.55f)
            runtimeShader.setFloatUniform("borderWidth", borderPx)

            drawRect(
                brush = ShaderBrush(runtimeShader),
                topLeft = Offset.Zero,
                size = size
            )
        } else {
            drawSliderCanvasFallback(
                trackRect = Rect(trackLeft, trackTop, trackRight, trackBottom),
                trackR = trackR,
                activeRect = if (activeEnd - activeStart > 0.75f) {
                    Rect(trackLeft, activeStart, trackRight, activeEnd)
                } else {
                    null
                },
                activeCol = actCol,
                inactiveCol = inactCol,
                lensCenter = Offset(thumbX, thumbY),
                halfW = halfW,
                halfH = halfH,
                glassAmount = g,
                thumbAlpha = if (enabled) 1f else 0.55f,
                borderPx = borderPx,
                hasActiveUnderThumb = abs(norm - 0.5f) > 0.03f
            )
        }
    }
}

private fun loadSliderRuntimeShader(context: android.content.Context): RuntimeShader? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
    val src = runCatching {
        context.resources.openRawResource(R.raw.liquid_glass_slider)
            .bufferedReader()
            .use { it.readText() }
    }.getOrNull() ?: return null
    return runCatching { RuntimeShader(src) }.getOrNull()
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSliderCanvasFallback(
    trackRect: Rect,
    trackR: Float,
    activeRect: Rect?,
    activeCol: Color,
    inactiveCol: Color,
    lensCenter: Offset,
    halfW: Float,
    halfH: Float,
    glassAmount: Float,
    thumbAlpha: Float,
    borderPx: Float,
    hasActiveUnderThumb: Boolean
) {
    // 1. Inactive base track
    drawRoundRect(
        color = inactiveCol,
        topLeft = trackRect.topLeft,
        size = trackRect.size,
        cornerRadius = CornerRadius(trackR, trackR)
    )
    // 2. Active segment
    if (activeRect != null) {
        drawRoundRect(
            color = activeCol,
            topLeft = activeRect.topLeft,
            size = activeRect.size,
            cornerRadius = CornerRadius(trackR, trackR)
        )
    }

    val lensRect = Rect(
        left = lensCenter.x - halfW,
        top = lensCenter.y - halfH,
        right = lensCenter.x + halfW,
        bottom = lensCenter.y + halfH
    )
    val lensCorner = CornerRadius(halfH, halfH)

    // Soft ambient shadow
    drawRoundRect(
        color = Color.Black.copy(alpha = (0.24f + 0.10f * glassAmount) * thumbAlpha),
        topLeft = Offset(lensRect.left, lensRect.top + 2.dp.toPx()),
        size = lensRect.size,
        cornerRadius = lensCorner
    )

    if (glassAmount > 0.01f) {
        val lensPath = Path().apply {
            addRoundRect(RoundRect(lensRect, lensCorner))
        }
        clipPath(lensPath) {
            drawRect(
                color = Color(0xFF212226).copy(alpha = 0.88f * glassAmount * thumbAlpha),
                topLeft = lensRect.topLeft,
                size = lensRect.size
            )
            // Demagnified refracted track inside dome
            val demag = 1.32f
            val rx1 = lensCenter.x + (trackRect.left - lensCenter.x) / demag
            val ry1 = lensCenter.y + (trackRect.top - lensCenter.y) / demag
            val rx2 = lensCenter.x + (trackRect.right - lensCenter.x) / demag
            val ry2 = lensCenter.y + (trackRect.bottom - lensCenter.y) / demag
            val rr = trackR / demag
            drawRoundRect(
                color = inactiveCol.copy(alpha = inactiveCol.alpha * glassAmount),
                topLeft = Offset(rx1, ry1),
                size = Size((rx2 - rx1).coerceAtLeast(1f), (ry2 - ry1).coerceAtLeast(1f)),
                cornerRadius = CornerRadius(rr, rr)
            )
            if (activeRect != null) {
                val ax1 = lensCenter.x + (activeRect.left - lensCenter.x) / demag
                val ay1 = lensCenter.y + (activeRect.top - lensCenter.y) / demag
                val ax2 = lensCenter.x + (activeRect.right - lensCenter.x) / demag
                val ay2 = lensCenter.y + (activeRect.bottom - lensCenter.y) / demag
                drawRoundRect(
                    color = activeCol.copy(alpha = activeCol.alpha * glassAmount),
                    topLeft = Offset(ax1, ay1),
                    size = Size((ax2 - ax1).coerceAtLeast(1f), (ay2 - ay1).coerceAtLeast(1f)),
                    cornerRadius = CornerRadius(rr, rr)
                )
            }
        }
        val rimTint = if (hasActiveUnderThumb) {
            lerp(Color(0xFFCBCED4), activeCol, 0.55f)
        } else {
            Color(0xFFCBCED4)
        }
        drawRoundRect(
            brush = Brush.verticalGradient(
                0.0f to rimTint.copy(alpha = 0.72f * glassAmount * thumbAlpha),
                0.5f to rimTint.copy(alpha = 0.22f * glassAmount * thumbAlpha),
                1.0f to rimTint.copy(alpha = 0.68f * glassAmount * thumbAlpha),
                startY = lensRect.top,
                endY = lensRect.bottom
            ),
            topLeft = lensRect.topLeft + Offset(borderPx, borderPx),
            size = Size(
                (lensRect.width - borderPx * 2f).coerceAtLeast(1f),
                (lensRect.height - borderPx * 2f).coerceAtLeast(1f)
            ),
            cornerRadius = CornerRadius(
                (halfH - borderPx).coerceAtLeast(0f),
                (halfH - borderPx).coerceAtLeast(0f)
            ),
            style = Stroke(width = borderPx)
        )
        drawRoundRect(
            color = Color(0xFF0A0A0D).copy(alpha = 0.80f * glassAmount * thumbAlpha),
            topLeft = lensRect.topLeft,
            size = lensRect.size,
            cornerRadius = lensCorner,
            style = Stroke(width = borderPx)
        )
    }

    val whiteFade = (1f - glassAmount * 1.35f).coerceIn(0f, 1f)
    if (whiteFade > 0.005f) {
        drawRoundRect(
            color = Color.White.copy(alpha = whiteFade * whiteFade * thumbAlpha),
            topLeft = lensRect.topLeft,
            size = lensRect.size,
            cornerRadius = lensCorner
        )
    }
}
