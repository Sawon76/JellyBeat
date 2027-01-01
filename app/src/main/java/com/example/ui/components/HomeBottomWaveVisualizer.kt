package com.example.ui.components

import android.graphics.Color as AndroidColor
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.palette.graphics.Palette
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.audio.AudioBandLevels
import com.example.ui.theme.LocalShadeTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

private data class WaveColors(
    val left: Color,
    val mid: Color,
    val right: Color
)

private fun defaultWaveColors(accent: Color): WaveColors = WaveColors(
    left = Color(0xFFFF8C42),
    mid = Color(0xFFFF2A6D),
    right = accent
)

private fun extractWaveColorsFromPalette(palette: Palette, accent: Color): WaveColors {
    val fallback = defaultWaveColors(accent)
    val c1Raw = palette.vibrantSwatch?.rgb
        ?: palette.lightVibrantSwatch?.rgb
        ?: palette.dominantSwatch?.rgb
        ?: return fallback

    val c2Raw = palette.lightVibrantSwatch?.rgb?.takeIf { it != c1Raw }
        ?: palette.mutedSwatch?.rgb?.takeIf { it != c1Raw }
        ?: palette.dominantSwatch?.rgb?.takeIf { it != c1Raw }

    val c3Raw = palette.lightMutedSwatch?.rgb?.takeIf { it != c1Raw && it != c2Raw }
        ?: palette.darkVibrantSwatch?.rgb?.takeIf { it != c1Raw && it != c2Raw }
        ?: palette.mutedSwatch?.rgb?.takeIf { it != c1Raw && it != c2Raw }

    fun boostNeon(rgb: Int, hueShiftIfNeeded: Float = 0f): Color {
        val hsv = FloatArray(3)
        AndroidColor.colorToHSV(rgb, hsv)
        hsv[0] = (hsv[0] + hueShiftIfNeeded + 360f) % 360f
        hsv[1] = hsv[1].coerceIn(0.55f, 0.95f)
        hsv[2] = hsv[2].coerceIn(0.82f, 1.0f)
        return Color(AndroidColor.HSVToColor(hsv))
    }

    val left = boostNeon(c1Raw)
    val mid = if (c2Raw != null) {
        val h1 = FloatArray(3).also { AndroidColor.colorToHSV(c1Raw, it) }[0]
        val h2 = FloatArray(3).also { AndroidColor.colorToHSV(c2Raw, it) }[0]
        val diff = abs(h1 - h2)
        if (diff < 22f || diff > 338f) boostNeon(c1Raw, 42f) else boostNeon(c2Raw)
    } else {
        boostNeon(c1Raw, 42f)
    }
    val right = if (c3Raw != null) {
        boostNeon(c3Raw)
    } else {
        boostNeon(c1Raw, 155f)
    }
    return WaveColors(left = left, mid = mid, right = right)
}

/**
 * Continuous 3-line glowing neon ribbon waveform visualizer visible behind the bottom dock
 * across Home, Discover, Search, and Library:
 * - Adapts its colours smoothly from the currently playing song's cover art via AndroidX Palette.
 * - Renders 3 continuous phase- & peak-shifted wave lines (zero hard clamps, zero sharp corners).
 * - Reacts to real-time bass/mid/high beats when playing, and flows calmly when idle/paused.
 */
@Composable
fun HomeBottomWaveVisualizer(
    isPlaying: Boolean,
    artworkUrl: String,
    readAudioBandLevels: () -> AudioBandLevels,
    onAudioTapActiveChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tokens = LocalShadeTokens.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val fallbackColors = remember(tokens.accent) { defaultWaveColors(tokens.accent) }
    var targetColors by remember(fallbackColors) { mutableStateOf(fallbackColors) }

    // Extract vibrant wave colours from the current song's cover photo
    LaunchedEffect(artworkUrl, fallbackColors) {
        if (artworkUrl.isBlank()) {
            targetColors = fallbackColors
            return@LaunchedEffect
        }
        val extracted = withContext(Dispatchers.IO) {
            runCatching {
                val loader = ImageLoader(context)
                val req = ImageRequest.Builder(context)
                    .data(artworkUrl)
                    .allowHardware(false)
                    .size(96)
                    .build()
                val result = loader.execute(req)
                val bmp = (result as? SuccessResult)?.drawable?.let { (it as? BitmapDrawable)?.bitmap }
                if (bmp != null) {
                    val pal = Palette.from(bmp).generate()
                    extractWaveColorsFromPalette(pal, tokens.accent)
                } else {
                    null
                }
            }.getOrNull()
        }
        targetColors = extracted ?: fallbackColors
    }

    val colorLeft by animateColorAsState(targetColors.left, tween(900), label = "waveColorL")
    val colorMid by animateColorAsState(targetColors.mid, tween(900), label = "waveColorM")
    val colorRight by animateColorAsState(targetColors.right, tween(900), label = "waveColorR")

    var phase by remember { mutableFloatStateOf(0f) }
    var smoothBass by remember { mutableFloatStateOf(0f) }
    var smoothMid by remember { mutableFloatStateOf(0f) }
    var smoothHigh by remember { mutableFloatStateOf(0f) }
    var frameTick by remember { mutableIntStateOf(0) }

    // Pre-allocated paths & sample buffers for 3 continuous waves — zero draw-loop allocations
    val wavePath1 = remember { Path() }
    val wavePath2 = remember { Path() }
    val wavePath3 = remember { Path() }
    val fillPath1 = remember { Path() }
    val samples1 = remember { FloatArray(65) }
    val samples2 = remember { FloatArray(65) }
    val samples3 = remember { FloatArray(65) }

    DisposableEffect(isPlaying) {
        if (isPlaying) {
            onAudioTapActiveChanged(true)
        }
        onDispose {
            if (isPlaying) {
                onAudioTapActiveChanged(false)
            }
        }
    }

    LaunchedEffect(lifecycleOwner, isPlaying) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                val levels = if (isPlaying) readAudioBandLevels() else AudioBandLevels()
                val speed = if (isPlaying) 0.11f else 0.024f
                phase += speed

                val targetBass = if (isPlaying) levels.bass.coerceIn(0f, 1f) else 0f
                val targetMid = if (isPlaying) levels.mid.coerceIn(0f, 1f) else 0f
                val targetHigh = if (isPlaying) levels.high.coerceIn(0f, 1f) else 0f

                smoothBass += (targetBass - smoothBass) * if (targetBass > smoothBass) 0.40f else 0.16f
                smoothMid += (targetMid - smoothMid) * if (targetMid > smoothMid) 0.38f else 0.16f
                smoothHigh += (targetHigh - smoothHigh) * if (targetHigh > smoothHigh) 0.42f else 0.18f

                computeContinuousWave(
                    out = samples1,
                    phase = phase,
                    baseLevel = 0.27f,
                    peakShiftX = 0.00f,
                    phaseOffset = 0.0f,
                    freqScale = 1.00f,
                    ampScale = 1.00f,
                    isPlaying = isPlaying,
                    bass = smoothBass,
                    mid = smoothMid,
                    high = smoothHigh
                )
                computeContinuousWave(
                    out = samples2,
                    phase = phase * 0.86f,
                    baseLevel = 0.18f,
                    peakShiftX = 0.18f,
                    phaseOffset = 2.15f,
                    freqScale = 0.82f,
                    ampScale = 0.86f,
                    isPlaying = isPlaying,
                    bass = smoothMid * 0.7f + smoothBass * 0.3f,
                    mid = smoothHigh * 0.5f + smoothMid * 0.5f,
                    high = smoothBass * 0.6f + smoothHigh * 0.4f
                )
                computeContinuousWave(
                    out = samples3,
                    phase = phase * 1.14f,
                    baseLevel = 0.35f,
                    peakShiftX = -0.17f,
                    phaseOffset = 4.30f,
                    freqScale = 1.24f,
                    ampScale = 0.76f,
                    isPlaying = isPlaying,
                    bass = smoothHigh * 0.5f + smoothBass * 0.5f,
                    mid = smoothBass * 0.5f + smoothMid * 0.5f,
                    high = smoothMid * 0.7f + smoothHigh * 0.3f
                )

                frameTick++
                delay(33L) // Smooth 30 fps
            }
        }
    }

    val coreLeft = remember(colorLeft) { brightenCore(colorLeft) }
    val coreMid = remember(colorMid) { brightenCore(colorMid) }
    val coreRight = remember(colorRight) { brightenCore(colorRight) }

    Box(modifier = modifier.clipToBounds()) {
        // Subtle blurred under-glow for all 3 waves
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .blur(radius = 10.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
        ) {
            val tick = frameTick
            if (tick < 0) return@Canvas
            val w = size.width
            val h = size.height
            if (w <= 1f || h <= 1f) return@Canvas

            buildWavePath(wavePath1, fillPath1, samples1, w, h)
            buildWavePath(wavePath2, null, samples2, w, h)
            buildWavePath(wavePath3, null, samples3, w, h)

            val brush1 = Brush.horizontalGradient(
                colorStops = arrayOf(0.0f to colorLeft, 0.52f to colorMid, 1.0f to colorRight),
                startX = 0f,
                endX = w
            )
            val brush2 = Brush.horizontalGradient(
                colorStops = arrayOf(0.0f to colorMid, 0.52f to colorRight, 1.0f to colorLeft),
                startX = 0f,
                endX = w
            )
            val brush3 = Brush.horizontalGradient(
                colorStops = arrayOf(0.0f to colorRight, 0.52f to colorLeft, 1.0f to colorMid),
                startX = 0f,
                endX = w
            )

            // Gentle translucent mist beneath the primary wave
            drawPath(
                path = fillPath1,
                brush = brush1,
                alpha = if (isPlaying) 0.14f else 0.08f,
                blendMode = BlendMode.Screen
            )

            // Soft, restrained outer blooms for all 3 waves
            drawPath(
                path = wavePath3,
                brush = brush3,
                alpha = if (isPlaying) 0.18f else 0.12f,
                style = Stroke(width = 4.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                blendMode = BlendMode.Screen
            )
            drawPath(
                path = wavePath2,
                brush = brush2,
                alpha = if (isPlaying) 0.24f else 0.16f,
                style = Stroke(width = 5.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                blendMode = BlendMode.Screen
            )
            drawPath(
                path = wavePath1,
                brush = brush1,
                alpha = if (isPlaying) 0.36f else 0.24f,
                style = Stroke(width = 6.0.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                blendMode = BlendMode.Screen
            )
        }

        // Clean continuous filaments for all 3 waves (no over-blown white clipping)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val tick = frameTick
            if (tick < 0) return@Canvas
            val w = size.width
            val h = size.height
            if (w <= 1f || h <= 1f) return@Canvas

            buildWavePath(wavePath1, null, samples1, w, h)
            buildWavePath(wavePath2, null, samples2, w, h)
            buildWavePath(wavePath3, null, samples3, w, h)

            val brush1 = Brush.horizontalGradient(
                colorStops = arrayOf(0.0f to colorLeft, 0.52f to colorMid, 1.0f to colorRight),
                startX = 0f,
                endX = w
            )
            val brush2 = Brush.horizontalGradient(
                colorStops = arrayOf(0.0f to colorMid, 0.52f to colorRight, 1.0f to colorLeft),
                startX = 0f,
                endX = w
            )
            val brush3 = Brush.horizontalGradient(
                colorStops = arrayOf(0.0f to colorRight, 0.52f to colorLeft, 1.0f to colorMid),
                startX = 0f,
                endX = w
            )
            val coreBrush = Brush.horizontalGradient(
                colorStops = arrayOf(0.0f to coreLeft, 0.52f to coreMid, 1.0f to coreRight),
                startX = 0f,
                endX = w
            )

            // Wave 3 (back, distinct phase & frequency)
            drawPath(
                path = wavePath3,
                brush = brush3,
                alpha = if (isPlaying) 0.40f else 0.28f,
                style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // Wave 2 (middle, distinct phase & frequency)
            drawPath(
                path = wavePath2,
                brush = brush2,
                alpha = if (isPlaying) 0.54f else 0.38f,
                style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // Wave 1 (front primary ribbon + subtle bright inner thread)
            drawPath(
                path = wavePath1,
                brush = brush1,
                alpha = if (isPlaying) 0.72f else 0.52f,
                style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawPath(
                path = wavePath1,
                brush = coreBrush,
                alpha = if (isPlaying) 0.52f else 0.34f,
                style = Stroke(width = 1.0.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}

private fun brightenCore(color: Color): Color {
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(color.toArgb(), hsv)
    hsv[1] = (hsv[1] * 0.38f).coerceIn(0.12f, 0.45f)
    hsv[2] = 1.0f
    return Color(AndroidColor.HSVToColor(hsv))
}

private fun computeContinuousWave(
    out: FloatArray,
    phase: Float,
    baseLevel: Float,
    peakShiftX: Float,
    phaseOffset: Float,
    freqScale: Float,
    ampScale: Float,
    isPlaying: Boolean,
    bass: Float,
    mid: Float,
    high: Float
) {
    val n = out.size - 1
    val energy = (bass * 0.45f + mid * 0.35f + high * 0.20f)
    for (i in 0..n) {
        val x = i.toFloat() / n.toFloat()

        // Smooth C-infinity traveling wave with distinct baseline, frequency & phase per line
        val idleWave = (
            baseLevel +
                0.085f * sin((x * 5.2f * freqScale - phase * 1.1f + phaseOffset).toDouble()).toFloat() +
                0.042f * sin((x * 9.5f * freqScale + phase * 0.75f - phaseOffset * 0.6f).toDouble()).toFloat()
            ) * ampScale

        // Organic shifted Gaussian peaks reacting to bass / mid / high when playing
        val c1 = (0.16f + peakShiftX + 0.04f * sin((phase * 0.6f + phaseOffset).toDouble()).toFloat())
        val d1 = x - c1
        val peak1 = exp(-d1 * d1 / 0.016).toFloat() * (0.30f + bass * 0.58f)

        val c2 = (0.43f + peakShiftX + 0.05f * sin((phase * 0.85f + 1.1f + phaseOffset).toDouble()).toFloat())
        val d2 = x - c2
        val peak2 = exp(-d2 * d2 / 0.012).toFloat() * (0.24f + (bass * 0.4f + mid * 0.6f) * 0.66f)

        val c3 = (0.63f + peakShiftX + 0.04f * sin((phase * 1.05f + 2.3f + phaseOffset).toDouble()).toFloat())
        val d3 = x - c3
        val peak3 = exp(-d3 * d3 / 0.008).toFloat() * (0.20f + mid * 0.68f)

        val c4 = (0.78f + peakShiftX + 0.035f * sin((phase * 1.25f + 3.6f + phaseOffset).toDouble()).toFloat())
        val d4 = x - c4
        val peak4 = exp(-d4 * d4 / 0.006).toFloat() * (0.22f + (mid * 0.35f + high * 0.65f) * 0.76f)

        val beatSignal = (peak1 + peak2 + peak3 + peak4) * (0.25f + energy * 1.05f) * ampScale
        out[i] = if (isPlaying) {
            val raw = (idleWave * 0.55f + beatSignal).coerceAtLeast(0f)
            0.06f + 0.86f * tanh((raw / 0.86f).toDouble()).toFloat()
        } else {
            idleWave
        }
    }
}

private fun buildWavePath(
    wavePath: Path,
    fillPath: Path?,
    samples: FloatArray,
    width: Float,
    height: Float
) {
    val n = samples.size - 1
    if (n <= 0) return
    val topMargin = height * 0.10f
    val usableHeight = (height - topMargin).coerceAtLeast(1f)
    val stepX = width / n.toFloat()

    wavePath.reset()
    val y0 = height - samples[0].coerceIn(0f, 1f) * usableHeight
    wavePath.moveTo(0f, y0)

    var prevX = 0f
    var prevY = y0
    for (i in 1..n) {
        val cx = i * stepX
        val cy = height - samples[i].coerceIn(0f, 1f) * usableHeight
        val midX = 0.5f * (prevX + cx)
        val midY = 0.5f * (prevY + cy)
        wavePath.quadraticTo(prevX, prevY, midX, midY)
        prevX = cx
        prevY = cy
    }
    wavePath.lineTo(prevX, prevY)

    if (fillPath != null) {
        fillPath.reset()
        fillPath.addPath(wavePath)
        fillPath.lineTo(width, height)
        fillPath.lineTo(0f, height)
        fillPath.close()
    }
}
