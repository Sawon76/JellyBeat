package com.example.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.util.LruCache
import com.example.data.remote.SharedHttpClient
import com.example.media.MediaSurfaceTokens
import com.example.media.WavyProgressMath
import com.example.media.WavyProgressTokens
import com.example.security.InputSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Lightweight, memory-safe bitmap loader & renderer for Home Screen Widgets:
 * - Strict <= 512px decode ceiling (prevents RemoteViews Binder transaction limits).
 * - Compact 4 MB in-memory LRU cache (respecting JellyBeat's v5.3 cache budget).
 * - Renders:
 *     1. Full-bleed center-cropped album art with Material 3 scrim gradient (0% -> 73% black).
 *     2. Rounded thumbnail artwork (16dp radius).
 *     3. Wavy squiggle progress bar with vertical thumb handle (matching the notification player),
 *        or flat progress bar when reduced-motion is enabled.
 */
object WidgetArtworkRenderer {

    private const val MAX_CACHE_KB = 4 * 1024 // 4 MB max RAM for artwork
    private const val MAX_WAVE_CACHE_KB = 1536 // 1.5 MB max RAM for pre-rendered wave frames
    private const val MAX_SCALLOP_CACHE_KB = 768 // 768 KB max RAM for rotating scalloped play button frames
    private const val MAX_ART_BYTES = 5 * 1024 * 1024

    // Exact 10-lobe scalloped cookie parameters matching NowPlayingScreen's RotatingScallopedPlayButton
    private const val SCALLOP_LOBES = 10
    private const val SCALLOP_DEPTH = 0.11
    private const val SCALLOP_STEPS = 120
    private const val SCALLOP_PERIOD_MS = 16_000L // 1 full revolution every 16s (same as main player)
    private const val SCALLOP_ANGLE_BUCKETS = 18  // 18 crisp frames across the 36° symmetry period (2°/step)

    private val rawArtCache = object : LruCache<String, Bitmap>(MAX_CACHE_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    private val waveFrameCache = object : LruCache<String, Bitmap>(MAX_WAVE_CACHE_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    private val scallopFrameCache = object : LruCache<String, Bitmap>(MAX_SCALLOP_CACHE_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    suspend fun loadArtworkBitmap(context: Context, artworkUrl: String): Bitmap? = withContext(Dispatchers.IO) {
        val clean = artworkUrl.trim()
        if (clean.isBlank()) return@withContext null
        rawArtCache.get(clean)?.takeIf { !it.isRecycled }?.let { return@withContext it }

        val decoded = when {
            clean.startsWith("file://", ignoreCase = true) -> {
                val path = runCatching { Uri.parse(clean).path }.getOrNull()
                if (path != null && File(path).exists()) {
                    decodeSampledFile(path, MediaSurfaceTokens.MAX_WIDGET_ART_PX)
                } else null
            }
            clean.startsWith("content://", ignoreCase = true) -> {
                runCatching {
                    context.contentResolver.openInputStream(Uri.parse(clean))?.use { stream ->
                        decodeSampledBytes(stream.readBytes(), MediaSurfaceTokens.MAX_WIDGET_ART_PX)
                    }
                }.getOrNull()
            }
            InputSanitizer.isSafeHttpsUrl(clean) -> {
                fetchBoundedArtworkBytes(clean)?.let { bytes ->
                    decodeSampledBytes(bytes, MediaSurfaceTokens.MAX_WIDGET_ART_PX)
                }
            }
            else -> null
        }

        if (decoded != null) {
            rawArtCache.put(clean, decoded)
        }
        decoded
    }

    /**
     * Renders full-bleed center-cropped album art with the reference vertical dark scrim
     * (transparent at top -> 73% black at bottom) so white text stays >= 4.5:1 contrast.
     * Falls back to a smooth tonal gradient when [artwork] is null or solid-tonal mode is chosen.
     */
    fun renderCardBackgroundBitmap(
        artwork: Bitmap?,
        palette: MediaSurfaceTokens.SurfacePalette,
        widthPx: Int = 384,
        heightPx: Int = 200,
        useArtBackground: Boolean = true
    ): Bitmap {
        // Keep well within Android's 1 MB RemoteViews Binder limit across all OEMs
        val w = widthPx.coerceIn(120, 384)
        val h = heightPx.coerceIn(80, 300)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        if (useArtBackground && artwork != null && !artwork.isRecycled) {
            // Center-crop fill
            val scale = maxOf(w.toFloat() / artwork.width, h.toFloat() / artwork.height)
            val srcW = (w / scale).toInt().coerceAtMost(artwork.width)
            val srcH = (h / scale).toInt().coerceAtMost(artwork.height)
            val srcLeft = ((artwork.width - srcW) / 2).coerceAtLeast(0)
            val srcTop = ((artwork.height - srcH) / 2).coerceAtLeast(0)
            val srcRect = Rect(srcLeft, srcTop, srcLeft + srcW, srcTop + srcH)
            val dstRect = Rect(0, 0, w, h)
            val artPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(artwork, srcRect, dstRect, artPaint)

            // Vertical dark scrim gradient
            val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, 0f, h.toFloat(),
                    intArrayOf(
                        MediaSurfaceTokens.SCRIM_TOP_ARGB,
                        MediaSurfaceTokens.SCRIM_MID_ARGB,
                        MediaSurfaceTokens.SCRIM_BOTTOM_ARGB
                    ),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), scrimPaint)
        } else {
            val gradPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, 0f, h.toFloat(),
                    palette.fallbackBgTop,
                    palette.fallbackBgBottom,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), gradPaint)
        }
        return out
    }

    /**
     * Renders a soft, blurred, album-art-tinted backdrop (Material 3 Expressive surface) so the
     * 4x2, 4x3, 4x4, and Lyrics Peek widgets feel integrated with the user's wallpaper while
     * maintaining >= 4.5:1 white text contrast.
     */
    fun renderBlurredTintedBackdrop(
        artwork: Bitmap?,
        palette: MediaSurfaceTokens.SurfacePalette,
        widthPx: Int = 360,
        heightPx: Int = 200
    ): Bitmap {
        val w = widthPx.coerceIn(120, 384)
        val h = heightPx.coerceIn(80, 300)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        // Base tonal gradient
        val gradPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                palette.fallbackBgTop,
                palette.fallbackBgBottom,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), gradPaint)

        // Soft downsampled blur of album art blended softly underneath the tonal veil
        if (artwork != null && !artwork.isRecycled) {
            val tinyW = 24
            val tinyH = ((24f * h) / w).toInt().coerceIn(10, 24)
            val blurred = Bitmap.createScaledBitmap(artwork, tinyW, tinyH, true)
            val artPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                alpha = 95
            }
            canvas.drawBitmap(blurred, null, Rect(0, 0, w, h), artPaint)
            blurred.recycle()

            // Tonal scrim veil guaranteeing crisp >= 4.5:1 contrast
            val veil = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = androidx.core.graphics.ColorUtils.setAlphaComponent(palette.fallbackBgBottom, 165)
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), veil)
        }
        return out
    }

    /**
     * Renders an expressive squircle album art with an optional subtle accent "now playing" ring.
     */
    fun renderExpressiveSquircleArt(
        artwork: Bitmap?,
        palette: MediaSurfaceTokens.SurfacePalette,
        isPlaying: Boolean,
        sizePx: Int = 160,
        cornerRadiusPx: Float = 32f
    ): Bitmap {
        val s = sizePx.coerceIn(64, 220)
        val out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val inset = if (isPlaying) 5f else 0f
        val rect = RectF(inset, inset, s - inset, s - inset)

        val clipBmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val clipCanvas = Canvas(clipBmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        clipCanvas.drawRoundRect(rect, cornerRadiusPx, cornerRadiusPx, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)

        if (artwork != null && !artwork.isRecycled) {
            val side = min(artwork.width, artwork.height)
            val left = (artwork.width - side) / 2
            val top = (artwork.height - side) / 2
            clipCanvas.drawBitmap(artwork, Rect(left, top, left + side, top + side), rect, paint)
        } else {
            paint.xfermode = null
            val grad = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, 0f, s.toFloat(), s.toFloat(), palette.fallbackBgTop, palette.fallbackBgBottom, Shader.TileMode.CLAMP)
            }
            clipCanvas.drawRoundRect(rect, cornerRadiusPx, cornerRadiusPx, grad)
        }
        canvas.drawBitmap(clipBmp, 0f, 0f, null)
        clipBmp.recycle()

        if (isPlaying) {
            val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3.5f
                color = palette.tonalContainer
            }
            canvas.drawRoundRect(RectF(2.5f, 2.5f, s - 2.5f, s - 2.5f), cornerRadiusPx + 2f, cornerRadiusPx + 2f, ringPaint)
        }
        return out
    }

    /**
     * Computes the slow, smooth rotation angle (matching [RotatingScallopedPlayButton]'s 16s/rev
     * speed in the main player) for the scalloped Play/Pause background.
     */
    fun scallopRotationDegreesForTime(
        nowMs: Long,
        isPlaying: Boolean,
        staticOnly: Boolean = false
    ): Float {
        if (!isPlaying || staticOnly) return 0f
        val frac = (nowMs % SCALLOP_PERIOD_MS).toFloat() / SCALLOP_PERIOD_MS.toFloat()
        return frac * 360f
    }

    /**
     * Renders the exact 10-lobe scalloped cookie/starburst Play/Pause shape from the main player
     * (`lobes = 10`, `depthFraction = 0.11f`), rotated by [rotationDeg] while the inner Play/Pause
     * icon in its own ImageView remains completely stationary.
     * Exploits 36° 10-fold rotational symmetry + LRU caching for ultra-low memory & zero stutter.
     */
    fun renderPlayPauseSurface(
        palette: MediaSurfaceTokens.SurfacePalette,
        isPlaying: Boolean,
        sizePx: Int = 104,
        rotationDeg: Float = 0f
    ): Bitmap {
        val s = sizePx.coerceIn(64, 140)
        val symmetryDeg = 360f / SCALLOP_LOBES.toFloat() // 36°
        val normDeg = if (isPlaying) {
            ((rotationDeg % symmetryDeg) + symmetryDeg) % symmetryDeg
        } else {
            0f
        }
        val bucket = ((normDeg / symmetryDeg) * SCALLOP_ANGLE_BUCKETS).toInt()
            .coerceIn(0, SCALLOP_ANGLE_BUCKETS - 1)
        val cacheKey = "${s}_${palette.tonalContainer}_$bucket"
        scallopFrameCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { return it }

        val quantizedRad = (bucket.toDouble() / SCALLOP_ANGLE_BUCKETS.toDouble()) * (2.0 * PI / SCALLOP_LOBES)
        val out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val cx = s * 0.5f
        val cy = s * 0.5f
        val radius = (s * 0.5f) - 1.5f
        val path = Path()
        for (i in 0..SCALLOP_STEPS) {
            val theta = (2.0 * PI * i) / SCALLOP_STEPS
            val mod = (1.0 - (SCALLOP_DEPTH / 2.0) + (SCALLOP_DEPTH / 2.0) * cos(SCALLOP_LOBES * theta)).toFloat()
            val rotTheta = theta + quantizedRad
            val x = cx + radius * mod * cos(rotTheta).toFloat()
            val y = cy + radius * mod * sin(rotTheta).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.tonalContainer
            style = Paint.Style.FILL
        }
        canvas.drawPath(path, paint)
        scallopFrameCache.put(cacheKey, out)
        return out
    }

    /**
     * Renders a rounded nested tonal `surfaceContainer` backdrop (20dp inner radius) for the
     * 4x3 Queue panel and 4x4 Library Hub Quick Picks panel.
     */
    fun renderTonalContainerBackdrop(
        colorArgb: Int,
        widthPx: Int = 360,
        heightPx: Int = 140,
        cornerRadiusPx: Float = 26f
    ): Bitmap {
        val w = widthPx.coerceIn(100, 384)
        val h = heightPx.coerceIn(48, 220)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorArgb
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), cornerRadiusPx, cornerRadiusPx, paint)
        return out
    }

    /**
     * Renders a square center-cropped rounded artwork thumbnail for the Compact (4x1) widget.
     */
    fun renderRoundedThumb(artwork: Bitmap?, sizePx: Int = 144, cornerRadiusPx: Float = 28f): Bitmap? {
        if (artwork == null || artwork.isRecycled) return null
        val s = sizePx.coerceIn(48, 256)
        val out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val rect = RectF(0f, 0f, s.toFloat(), s.toFloat())
        canvas.drawRoundRect(rect, cornerRadiusPx, cornerRadiusPx, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)

        val side = min(artwork.width, artwork.height)
        val left = (artwork.width - side) / 2
        val top = (artwork.height - side) / 2
        canvas.drawBitmap(artwork, Rect(left, top, left + side, top + side), Rect(0, 0, s, s), paint)
        return out
    }

    /**
     * Renders the Material 3 wavy progress bar + vertical thumb into an exact-size ARGB_8888 Bitmap
     * driven by [WavyProgressTokens] and [WavyProgressMath]:
     * - [isPlaying] == true  -> smooth sine wave anchored to track start + animated [phaseIndex]
     * - [isPlaying] == false -> flat straight line (amplitude = 0, same stroke)
     * - [unknownDuration]    -> full-width flowing wave with no moving thumb while playing
     * - Constant wavelength regardless of progress; cached per `(w, h, playing, phase, progressBucket)`.
     */
    fun renderWavyProgressBitmap(
        progressFraction: Float,
        isPlaying: Boolean,
        phaseIndex: Int,
        widthPx: Int,
        heightPx: Int,
        density: Float,
        unknownDuration: Boolean = false
    ): Bitmap {
        // Preserve exact track aspect ratio while capping max bitmap width at 480px (~65 KB)
        // so RemoteViews Binder transactions never fail with TransactionTooLargeException.
        val rawW = widthPx.coerceAtLeast(160)
        val rawH = heightPx.coerceAtLeast(24)
        val scale = if (rawW > 480) 480f / rawW.toFloat() else 1f
        val w = (rawW * scale).toInt().coerceIn(160, 480)
        val h = (rawH * scale).toInt().coerceIn(24, 64)
        val safeDensity = (density * scale).coerceIn(0.8f, 3.5f)
        val p = if (unknownDuration) 1f else progressFraction.coerceIn(0f, 1f)
        val effectivePhase = if (isPlaying) {
            ((phaseIndex % WavyProgressTokens.PHASE_FRAME_COUNT) + WavyProgressTokens.PHASE_FRAME_COUNT) %
                WavyProgressTokens.PHASE_FRAME_COUNT
        } else {
            0
        }
        val progressBucket = (p * w).toInt()
        val cacheKey = "${w}x${h}_${if (isPlaying) 1 else 0}_${effectivePhase}_${progressBucket}_${if (unknownDuration) 1 else 0}"
        waveFrameCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { return it }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val thumbHalfW = (WavyProgressTokens.THUMB_WIDTH_DP * safeDensity) / 2f
        val thumbHalfH = ((WavyProgressTokens.THUMB_HEIGHT_DP * safeDensity) / 2f).coerceAtMost((h / 2f) - 1f)
        val padX = (thumbHalfW + 2f).coerceAtLeast(4f)
        val usableW = (w - padX * 2f).coerceAtLeast(1f)
        val centerY = h / 2f
        val thumbX = padX + usableW * p

        // 1. Unplayed flat thin track (thumb -> end)
        if (!unknownDuration && thumbX < w - padX) {
            val unplayedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = WavyProgressTokens.UNPLAYED_COLOR_ARGB
                strokeWidth = (WavyProgressTokens.UNPLAYED_STROKE_DP * safeDensity).coerceIn(1.5f, 4f)
                strokeCap = Paint.Cap.ROUND
                style = Paint.Style.STROKE
            }
            val unplayedStart = (thumbX + thumbHalfW + 1f).coerceAtMost(w - padX)
            canvas.drawLine(unplayedStart, centerY, w - padX, centerY, unplayedPaint)
        }

        // 2. Played wave (start -> thumb, or full width if unknownDuration)
        val playedEndX = if (unknownDuration) w - padX else thumbX
        val points = WavyProgressMath.samplePlayedWave(
            startX = padX,
            endX = playedEndX,
            centerY = centerY,
            amplitudePx = (WavyProgressTokens.WAVE_AMPLITUDE_DP * safeDensity).coerceAtMost((h / 2f) - 3f),
            wavelengthPx = (WavyProgressTokens.WAVE_LENGTH_DP * safeDensity).coerceAtLeast(14f),
            phaseRadians = WavyProgressMath.phaseRadiansForIndex(effectivePhase),
            isPlaying = isPlaying,
            stepPx = 1.5f
        )
        if (points.size >= 2) {
            val playedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = WavyProgressTokens.PLAYED_COLOR_ARGB
                strokeWidth = (WavyProgressTokens.PLAYED_STROKE_DP * safeDensity).coerceIn(2.5f, 7f)
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                style = Paint.Style.STROKE
            }
            val path = Path().apply {
                moveTo(points[0].x, points[0].y)
                for (i in 1 until points.size) {
                    lineTo(points[i].x, points[i].y)
                }
            }
            canvas.drawPath(path, playedPaint)
        }

        // 3. Vertical rounded pill thumb handle (hidden only on unknownDuration live streams)
        if (!unknownDuration) {
            val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = WavyProgressTokens.THUMB_COLOR_ARGB
                style = Paint.Style.FILL
            }
            canvas.drawRoundRect(
                RectF(thumbX - thumbHalfW, centerY - thumbHalfH, thumbX + thumbHalfW, centerY + thumbHalfH),
                thumbHalfW,
                thumbHalfW,
                thumbPaint
            )
        }

        waveFrameCache.put(cacheKey, out)
        return out
    }

    private fun fetchBoundedArtworkBytes(url: String): ByteArray? {
        return runCatching {
            val req = Request.Builder().url(url).build()
            SharedHttpClient.fast.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body ?: return@use null
                if (body.contentLength() > MAX_ART_BYTES) return@use null
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                val input = body.byteStream()
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > MAX_ART_BYTES) return@use null
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
        }.getOrNull()
    }

    private fun decodeSampledBytes(bytes: ByteArray, maxDim: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        val sample = computeInSampleSize(opts.outWidth, opts.outHeight, maxDim)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
    }

    private fun decodeSampledFile(path: String, maxDim: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        val sample = computeInSampleSize(opts.outWidth, opts.outHeight, maxDim)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(path, decodeOpts)
    }

    private fun computeInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        if (width <= 0 || height <= 0) return 1
        var sample = 1
        while ((width / sample) > maxDim * 2 || (height / sample) > maxDim * 2) {
            sample *= 2
        }
        return sample
    }
}
