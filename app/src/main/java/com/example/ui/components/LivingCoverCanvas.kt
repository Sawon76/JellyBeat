package com.example.ui.components

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.provider.MediaStore
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Immutable
data class LivingCoverPalette(
    val primaryArgb: Int,
    val secondaryArgb: Int,
    val highlightArgb: Int,
    val bgTopArgb: Int,
    val bgBottomArgb: Int
) {
    companion object {
        fun fromAccent(accent: Color): LivingCoverPalette {
            val base = accent.toArgb()
            val hsv = FloatArray(3)
            AndroidColor.colorToHSV(base, hsv)

            val primary = ensureBioluminescent(hsv[0], hsv[1].coerceIn(0.45f, 0.85f), hsv[2].coerceIn(0.75f, 0.96f))
            val secHue = (hsv[0] + 34f) % 360f
            val secondary = ensureBioluminescent(secHue, (hsv[1] * 0.85f).coerceIn(0.38f, 0.80f), 0.88f)
            val highlight = AndroidColor.HSVToColor(floatArrayOf(hsv[0], 0.25f, 0.98f))
            val bgTop = AndroidColor.HSVToColor(floatArrayOf(hsv[0], 0.45f, 0.10f))
            val bgBottom = AndroidColor.HSVToColor(floatArrayOf((hsv[0] + 18f) % 360f, 0.55f, 0.04f))

            return LivingCoverPalette(
                primaryArgb = primary,
                secondaryArgb = secondary,
                highlightArgb = highlight,
                bgTopArgb = bgTop,
                bgBottomArgb = bgBottom
            )
        }

        fun fromAndroidPalette(palette: Palette, fallbackAccent: Color): LivingCoverPalette {
            val fallback = fromAccent(fallbackAccent)
            val primaryRaw = palette.lightVibrantSwatch?.rgb
                ?: palette.vibrantSwatch?.rgb
                ?: palette.lightMutedSwatch?.rgb
                ?: palette.dominantSwatch?.rgb
                ?: return fallback

            val secondaryRaw = palette.vibrantSwatch?.rgb?.takeIf { it != primaryRaw }
                ?: palette.mutedSwatch?.rgb
                ?: palette.lightMutedSwatch?.rgb
                ?: fallback.secondaryArgb

            val darkRaw = palette.darkMutedSwatch?.rgb
                ?: palette.darkVibrantSwatch?.rgb
                ?: primaryRaw

            val pHsv = FloatArray(3).also { AndroidColor.colorToHSV(primaryRaw, it) }
            val sHsv = FloatArray(3).also { AndroidColor.colorToHSV(secondaryRaw, it) }
            val dHsv = FloatArray(3).also { AndroidColor.colorToHSV(darkRaw, it) }

            val primary = ensureBioluminescent(pHsv[0], pHsv[1].coerceIn(0.42f, 0.88f), pHsv[2].coerceIn(0.76f, 0.96f))
            val secondary = ensureBioluminescent(
                if (kotlin.math.abs(sHsv[0] - pHsv[0]) < 15f) (pHsv[0] + 38f) % 360f else sHsv[0],
                sHsv[1].coerceIn(0.38f, 0.84f),
                sHsv[2].coerceIn(0.72f, 0.92f)
            )
            val highlight = AndroidColor.HSVToColor(floatArrayOf(pHsv[0], 0.24f, 0.99f))
            val bgTop = AndroidColor.HSVToColor(floatArrayOf(dHsv[0], dHsv[1].coerceIn(0.35f, 0.65f), 0.11f))
            val bgBottom = AndroidColor.HSVToColor(floatArrayOf(dHsv[0], dHsv[1].coerceIn(0.40f, 0.70f), 0.04f))

            return LivingCoverPalette(
                primaryArgb = primary,
                secondaryArgb = secondary,
                highlightArgb = highlight,
                bgTopArgb = bgTop,
                bgBottomArgb = bgBottom
            )
        }

        private fun ensureBioluminescent(hue: Float, sat: Float, value: Float): Int {
            return AndroidColor.HSVToColor(floatArrayOf(hue, sat, value))
        }
    }
}

/**
 * Pre-allocated, zero-allocation Skia Canvas drawer for the Living Cover jellyfish.
 * Used both for real-time 30 fps rendering and crisp 1080x1080 off-screen PNG export.
 */
class LivingCoverDrawer {
    // Reusable Paint & Path instances — zero allocations inside draw()
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bellFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bellCorePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bellRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val ribPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val tentacleGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val tentacleCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val particleGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val particleCorePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val bellPath = Path()
    private val tentaclePath = Path()
    private val ribPath = Path()
    private val shaderMatrix = Matrix()

    // Cached shaders rebuilt only when canvas size or palette changes (0 allocations per frame)
    private var cachedWidth = -1f
    private var cachedHeight = -1f
    private var cachedPalette: LivingCoverPalette? = null
    private var haloShader: RadialGradient? = null
    private var bellFillShader: RadialGradient? = null
    private var bellCoreShader: RadialGradient? = null

    private fun ensureShaders(width: Float, height: Float, palette: LivingCoverPalette) {
        if (width == cachedWidth && height == cachedHeight && palette == cachedPalette) return
        cachedWidth = width
        cachedHeight = height
        cachedPalette = palette

        bgPaint.shader = LinearGradient(
            0f, 0f, 0f, height.coerceAtLeast(1f),
            palette.bgTopArgb,
            palette.bgBottomArgb,
            Shader.TileMode.CLAMP
        )
        haloShader = RadialGradient(
            0f, 0f, 1f,
            intArrayOf(
                withAlpha(palette.primaryArgb, 0.42f),
                withAlpha(palette.secondaryArgb, 0.14f),
                AndroidColor.TRANSPARENT
            ),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        bellFillShader = RadialGradient(
            0f, 0f, 1f,
            intArrayOf(
                withAlpha(palette.highlightArgb, 0.64f),
                withAlpha(palette.primaryArgb, 0.46f),
                withAlpha(palette.secondaryArgb, 0.18f)
            ),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        bellCoreShader = RadialGradient(
            0f, 0f, 1f,
            intArrayOf(
                withAlpha(palette.highlightArgb, 0.80f),
                withAlpha(palette.primaryArgb, 0.28f),
                AndroidColor.TRANSPARENT
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        haloPaint.shader = haloShader
        bellFillPaint.shader = bellFillShader
        bellCorePaint.shader = bellCoreShader
    }

    fun drawBackdrop(canvas: AndroidCanvas, width: Float, height: Float, palette: LivingCoverPalette) {
        ensureShaders(width, height, palette)
        canvas.drawRect(0f, 0f, width, height, bgPaint)
    }

    /**
     * Draws one translucent jellyfish + bioluminescent particles with overall [alphaMultiplier] (0..1)
     * to support smooth 1-second song crossfades.
     */
    fun drawJellyfish(
        canvas: AndroidCanvas,
        width: Float,
        height: Float,
        dna: LivingCoverDna,
        palette: LivingCoverPalette,
        timeSec: Float,
        bass: Float,
        mid: Float,
        high: Float,
        alphaMultiplier: Float = 1f
    ) {
        if (alphaMultiplier <= 0.005f || width <= 1f || height <= 1f) return
        val aMul = alphaMultiplier.coerceIn(0f, 1f)
        val minDim = kotlin.math.min(width, height)

        // 1. Subtle bioluminescent light particles (react gently to high frequencies)
        drawParticles(canvas, width, height, minDim, dna, palette, timeSec, high, aMul)

        // 2. Calm organic drift & gentle bass propulsion pulse
        val driftPhase = timeSec * dna.driftSpeed
        val driftX = sin(driftPhase.toDouble()).toFloat() * width * dna.driftRadiusX
        val driftY = cos((driftPhase * 0.72f).toDouble()).toFloat() * height * dna.driftRadiusY
        val tiltDeg = dna.baseTiltDeg + sin((driftPhase * 0.6f).toDouble()).toFloat() * 5.5f + mid * 4f

        val pulseCycle = sin((timeSec * 1.45f).toDouble()).toFloat() * 0.035f
        val bassExpand = bass * 0.13f + pulseCycle
        val bellW = width * dna.bellWidthRatio * (1f + bassExpand)
        val bellH = height * dna.bellHeightRatio * (1f - bassExpand * 0.45f)

        val centerX = width * 0.5f + driftX
        val centerY = height * 0.37f + driftY

        canvas.save()
        canvas.translate(centerX, centerY)
        canvas.rotate(tiltDeg)

        // 3. Soft radial ambient glow behind the bell (zero-allocation matrix transform)
        ensureShaders(width, height, palette)
        val haloRadius = kotlin.math.max(bellW, bellH) * (1.25f + bass * 0.25f)
        haloShader?.let { shader ->
            shaderMatrix.reset()
            shaderMatrix.setScale(haloRadius.coerceAtLeast(1f), haloRadius.coerceAtLeast(1f))
            shaderMatrix.postTranslate(0f, -bellH * 0.12f)
            shader.setLocalMatrix(shaderMatrix)
            haloPaint.alpha = ((0.82f + bass * 0.18f) * aMul * 255f).toInt().coerceIn(0, 255)
            canvas.drawCircle(0f, -bellH * 0.12f, haloRadius, haloPaint)
        }

        // 4. Flowing tentacles (5 to 9) swaying gracefully with mid frequencies
        drawTentacles(canvas, width, height, minDim, bellW, bellH, dna, palette, timeSec, mid, aMul)

        // 5. Translucent layered bell dome + inner ribs + luminous core
        drawBell(canvas, minDim, bellW, bellH, dna, palette, timeSec, bass, aMul)

        canvas.restore()
    }

    private fun drawParticles(
        canvas: AndroidCanvas,
        width: Float,
        height: Float,
        minDim: Float,
        dna: LivingCoverDna,
        palette: LivingCoverPalette,
        timeSec: Float,
        high: Float,
        aMul: Float
    ) {
        val particles = dna.particles
        val highBoost = 1f + high * 1.15f
        for (i in particles.indices) {
            val p = particles[i]
            val yProgress = (p.baseY - timeSec * 0.018f * p.driftSpeed) % 1f
            val py = (if (yProgress < 0f) yProgress + 1f else yProgress) * height
            val px = (p.baseX + sin((timeSec * p.driftSpeed + p.phase).toDouble()).toFloat() * 0.03f) * width

            val twinkle = 0.45f + 0.55f * sin((timeSec * 1.8f + p.phase).toDouble()).toFloat()
            val radius = minDim * p.radiusFraction * (0.85f + high * 0.55f)
            val glowAlpha = (0.18f * twinkle * highBoost * aMul).coerceIn(0f, 0.55f)
            val coreAlpha = (0.55f * twinkle * highBoost * aMul).coerceIn(0f, 0.95f)

            particleGlowPaint.color = withAlpha(palette.primaryArgb, glowAlpha)
            canvas.drawCircle(px, py, radius * 2.8f, particleGlowPaint)

            particleCorePaint.color = withAlpha(palette.highlightArgb, coreAlpha)
            canvas.drawCircle(px, py, radius, particleCorePaint)
        }
    }

    private fun drawTentacles(
        canvas: AndroidCanvas,
        width: Float,
        height: Float,
        minDim: Float,
        bellW: Float,
        bellH: Float,
        dna: LivingCoverDna,
        palette: LivingCoverPalette,
        timeSec: Float,
        mid: Float,
        aMul: Float
    ) {
        val tentacles = dna.tentacles
        val swayBoost = 1f + mid * 1.45f
        val segments = 14
        val scalePx = minDim / 300f

        for (i in tentacles.indices) {
            val t = tentacles[i]
            val startX = t.anchorXFraction * (bellW * 0.46f)
            val startY = bellH * 0.24f
            val totalLen = height * t.lengthFraction

            tentaclePath.reset()
            tentaclePath.moveTo(startX, startY)

            var prevX = startX
            var prevY = startY
            for (s in 1..segments) {
                val frac = s.toFloat() / segments
                val env = frac * frac // gentle near bell, wider graceful sway at tail
                val wave = sin((timeSec * t.waveFreq - frac * 3.8f + t.phaseOffset).toDouble()).toFloat()
                val curX = startX + wave * width * t.waveAmp * env * swayBoost
                val curY = startY + totalLen * frac
                val midX = 0.5f * (prevX + curX)
                val midY = 0.5f * (prevY + curY)
                tentaclePath.quadTo(prevX, prevY, midX, midY)
                prevX = curX
                prevY = curY
            }
            tentaclePath.lineTo(prevX, prevY)

            val strokeW = t.thicknessDp * scalePx
            val baseColor = if (t.isRibbon) palette.primaryArgb else palette.secondaryArgb

            // Soft outer glow stroke
            tentacleGlowPaint.strokeWidth = strokeW * 3.1f
            tentacleGlowPaint.color = withAlpha(baseColor, (if (t.isRibbon) 0.22f else 0.14f) * aMul)
            canvas.drawPath(tentaclePath, tentacleGlowPaint)

            // Crisp translucent inner filament
            tentacleCorePaint.strokeWidth = strokeW
            tentacleCorePaint.color = withAlpha(palette.highlightArgb, (if (t.isRibbon) 0.58f else 0.42f) * aMul)
            canvas.drawPath(tentaclePath, tentacleCorePaint)
        }
    }

    private fun drawBell(
        canvas: AndroidCanvas,
        minDim: Float,
        bellW: Float,
        bellH: Float,
        dna: LivingCoverDna,
        palette: LivingCoverPalette,
        timeSec: Float,
        bass: Float,
        aMul: Float
    ) {
        val halfW = bellW * 0.5f
        val topY = -bellH * (0.68f + dna.domePointiness * 0.25f)
        val rimY = bellH * 0.26f

        bellPath.reset()
        bellPath.moveTo(-halfW, rimY)
        // Smooth left-to-apex umbrella curve
        bellPath.cubicTo(
            -halfW * (1.05f - dna.domePointiness * 0.15f), topY * 0.35f,
            -halfW * (0.58f - dna.domePointiness * 0.18f), topY,
            0f, topY
        )
        // Smooth apex-to-right umbrella curve
        bellPath.cubicTo(
            halfW * (0.58f - dna.domePointiness * 0.18f), topY,
            halfW * (1.05f - dna.domePointiness * 0.15f), topY * 0.35f,
            halfW, rimY
        )

        // Gentle scalloped lower rim (right back to left)
        val lobes = dna.scallopLobes
        val lobeStep = bellW / lobes
        val waveAmp = bellH * dna.rimWaveDepth * (1f + bass * 0.35f)
        for (l in 0 until lobes) {
            val x1 = halfW - l * lobeStep
            val x2 = x1 - lobeStep
            val midX = 0.5f * (x1 + x2)
            val ripple = sin((timeSec * 1.6f + l * 1.1f).toDouble()).toFloat() * waveAmp * 0.35f
            bellPath.quadTo(midX, rimY + waveAmp + ripple, x2, rimY)
        }
        bellPath.close()

        // Translucent glowing bell fill (zero-allocation matrix transform)
        val fillRadius = (bellW * 0.72f).coerceAtLeast(1f)
        bellFillShader?.let { shader ->
            shaderMatrix.reset()
            shaderMatrix.setScale(fillRadius, fillRadius)
            shaderMatrix.postTranslate(0f, topY * 0.35f)
            shader.setLocalMatrix(shaderMatrix)
            bellFillPaint.alpha = ((0.86f + bass * 0.14f) * aMul * 255f).toInt().coerceIn(0, 255)
            canvas.drawPath(bellPath, bellFillPaint)
        }

        // Glowing inner bell organ core
        val coreR = (bellW * (0.23f + bass * 0.04f)).coerceAtLeast(1f)
        val coreY = topY * (0.25f + dna.innerGlowShift * 0.4f)
        bellCoreShader?.let { shader ->
            shaderMatrix.reset()
            shaderMatrix.setScale(coreR, coreR)
            shaderMatrix.postTranslate(0f, coreY)
            shader.setLocalMatrix(shaderMatrix)
            bellCorePaint.alpha = ((0.86f + bass * 0.14f) * aMul * 255f).toInt().coerceIn(0, 255)
            canvas.drawCircle(0f, coreY, coreR, bellCorePaint)
        }

        // Delicate translucent internal radial ribs
        val scalePx = minDim / 300f
        ribPaint.strokeWidth = 1.1f * scalePx
        ribPaint.color = withAlpha(palette.highlightArgb, 0.22f * aMul)
        for (r in -2..2) {
            val endX = r * (halfW * 0.34f)
            ribPath.reset()
            ribPath.moveTo(0f, topY * 0.92f)
            ribPath.quadTo(endX * 0.75f, topY * 0.25f, endX, rimY * 0.92f)
            canvas.drawPath(ribPath, ribPaint)
        }

        // Specular translucent bell rim stroke
        bellRimPaint.strokeWidth = 1.8f * scalePx
        bellRimPaint.color = withAlpha(palette.highlightArgb, (0.55f + bass * 0.18f) * aMul)
        canvas.drawPath(bellPath, bellRimPaint)
    }

    private fun withAlpha(argb: Int, alphaFraction: Float): Int {
        val a = (alphaFraction.coerceIn(0f, 1f) * 255f).toInt()
        return (argb and 0x00FFFFFF) or (a shl 24)
    }
}

/**
 * Renders the current Living Cover jellyfish frame off-screen at 1080x1080 and saves it as a PNG
 * in `Pictures/JellyBeat`.
 */
suspend fun saveLivingCoverFrameToGallery(
    context: Context,
    trackTitle: String,
    dna: LivingCoverDna,
    palette: LivingCoverPalette,
    timeSec: Float,
    levels: AudioBandLevels
): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val size = 1080
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(bitmap)
        val drawer = LivingCoverDrawer()
        drawer.drawBackdrop(canvas, size.toFloat(), size.toFloat(), palette)
        drawer.drawJellyfish(
            canvas = canvas,
            width = size.toFloat(),
            height = size.toFloat(),
            dna = dna,
            palette = palette,
            timeSec = timeSec,
            bass = levels.bass,
            mid = levels.mid,
            high = levels.high,
            alphaMultiplier = 1f
        )

        val safeName = trackTitle.replace(Regex("[^a-zA-Z0-9_\\- ]"), "").trim()
            .ifBlank { "JellyBeat" }.take(32)
        val fileName = "JellyBeat_${safeName}_${System.currentTimeMillis()}.png"
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/JellyBeat")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return@runCatching false
        resolver.openOutputStream(uri)?.use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        } ?: return@runCatching false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        bitmap.recycle()
        true
    }.getOrDefault(false)
}

private fun isReducedMotionOrBatterySaver(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    if (pm?.isPowerSaveMode == true) return true
    val animScale = runCatching {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }.getOrDefault(1f)
    return animScale <= 0f
}

/**
 * Interactive 30 fps Living Cover Composable:
 * - Deterministic jellyfish per `trackId`.
 * - Colours extracted from `artworkUrl` via AndroidX Palette (falling back to accent colour).
 * - Smooth 1-second cross-fade between songs.
 * - Stops drawing when screen is off or app is backgrounded; uses a still frame in battery saver
 *   or when system animations are disabled.
 */
@Composable
fun LivingCoverCanvas(
    trackId: String,
    artworkUrl: String,
    isPlaying: Boolean,
    readAudioBandLevels: () -> AudioBandLevels,
    onAudioTapActiveChanged: (Boolean) -> Unit,
    onCaptureStateReady: ((dna: LivingCoverDna, palette: LivingCoverPalette, timeSec: Float, levels: AudioBandLevels) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tokens = LocalShadeTokens.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val drawer = remember { LivingCoverDrawer() }

    val fallbackPalette = remember(tokens.accent) { LivingCoverPalette.fromAccent(tokens.accent) }
    val currentDna = remember(trackId) { LivingCoverDna.fromTrackId(trackId) }
    var currentPalette by remember(trackId, fallbackPalette) { mutableStateOf(fallbackPalette) }

    // 1-second song crossfade state
    var previousDna by remember { mutableStateOf<LivingCoverDna?>(null) }
    var previousPalette by remember { mutableStateOf<LivingCoverPalette?>(null) }
    var crossfadeProgress by remember { mutableFloatStateOf(1f) }
    var lastTrackId by remember { mutableStateOf(trackId) }

    LaunchedEffect(trackId) {
        if (trackId != lastTrackId) {
            previousDna = LivingCoverDna.fromTrackId(lastTrackId)
            previousPalette = currentPalette
            lastTrackId = trackId
            crossfadeProgress = 0f
        }
    }

    // Extract album art colours via AndroidX Palette on background thread
    LaunchedEffect(trackId, artworkUrl, fallbackPalette) {
        if (artworkUrl.isBlank()) {
            currentPalette = fallbackPalette
            return@LaunchedEffect
        }
        val extracted = withContext(Dispatchers.IO) {
            runCatching {
                val loader = ImageLoader(context)
                val req = ImageRequest.Builder(context)
                    .data(artworkUrl)
                    .allowHardware(false)
                    .size(128)
                    .build()
                val result = loader.execute(req)
                val bmp = (result as? SuccessResult)?.drawable?.let { (it as? BitmapDrawable)?.bitmap }
                if (bmp != null) {
                    val pal = Palette.from(bmp).generate()
                    LivingCoverPalette.fromAndroidPalette(pal, tokens.accent)
                } else {
                    null
                }
            }.getOrNull()
        }
        currentPalette = extracted ?: fallbackPalette
    }

    val staticMode = remember(context) { isReducedMotionOrBatterySaver(context) }

    var animTimeSec by remember { mutableFloatStateOf(1.8f) }
    var smoothedBass by remember { mutableFloatStateOf(0f) }
    var smoothedMid by remember { mutableFloatStateOf(0f) }
    var smoothedHigh by remember { mutableFloatStateOf(0f) }

    // Activate Media3 TeeAudioProcessor only while Living Cover is visible, playing, and animated
    DisposableEffect(isPlaying, staticMode) {
        onAudioTapActiveChanged(isPlaying && !staticMode)
        onDispose {
            onAudioTapActiveChanged(false)
        }
    }

    // 30 fps loop that automatically pauses when screen is off or app is backgrounded
    LaunchedEffect(lifecycleOwner, isPlaying, staticMode) {
        if (staticMode) {
            smoothedBass = 0.15f
            smoothedMid = 0.15f
            smoothedHigh = 0.2f
            crossfadeProgress = 1f
            onCaptureStateReady?.invoke(currentDna, currentPalette, animTimeSec, AudioBandLevels(0.15f, 0.15f, 0.2f))
            return@LaunchedEffect
        }
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val frameMs = 33L // ~30 fps
            val dtSec = frameMs / 1000f
            while (isActive) {
                val levels = if (isPlaying) readAudioBandLevels() else AudioBandLevels()
                val speedFactor = if (isPlaying) 1.0f else 0.38f // slow calm drift when paused
                animTimeSec += dtSec * speedFactor

                // Smooth UI-side interpolation so motion is always fluid and calm
                smoothedBass += (levels.bass - smoothedBass) * 0.22f
                smoothedMid += (levels.mid - smoothedMid) * 0.20f
                smoothedHigh += (levels.high - smoothedHigh) * 0.25f

                if (crossfadeProgress < 1f) {
                    crossfadeProgress = (crossfadeProgress + dtSec).coerceAtMost(1f) // 1.0 second crossfade
                    if (crossfadeProgress >= 1f) {
                        previousDna = null
                        previousPalette = null
                    }
                }
                onCaptureStateReady?.invoke(
                    currentDna,
                    currentPalette,
                    animTimeSec,
                    AudioBandLevels(smoothedBass, smoothedMid, smoothedHigh)
                )
                delay(frameMs)
            }
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val t = animTimeSec
        val b = smoothedBass
        val m = smoothedMid
        val hi = smoothedHigh
        val cf = crossfadeProgress

        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            drawer.drawBackdrop(native, w, h, currentPalette)

            val prevDna = previousDna
            val prevPal = previousPalette
            if (prevDna != null && prevPal != null && cf < 1f) {
                drawer.drawJellyfish(
                    canvas = native,
                    width = w,
                    height = h,
                    dna = prevDna,
                    palette = prevPal,
                    timeSec = t,
                    bass = b,
                    mid = m,
                    high = hi,
                    alphaMultiplier = 1f - cf
                )
            }

            drawer.drawJellyfish(
                canvas = native,
                width = w,
                height = h,
                dna = currentDna,
                palette = currentPalette,
                timeSec = t,
                bass = b,
                mid = m,
                high = hi,
                alphaMultiplier = cf
            )
        }
    }
}
