package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.LruCache
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistAddCheck
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.ui.theme.LocalShadeTokens
import com.example.ui.theme.SquircleShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

val MUSIC_CARD_DEFAULT_WIDTH: Dp = 170.dp
const val MUSIC_CARD_ASPECT_RATIO: Float = 0.8f // 4:5 portrait (~170dp x 212dp)
val MUSIC_CARD_CORNER_RADIUS: Dp = 22.dp
val MUSIC_CARD_GAP: Dp = 15.dp
val ARTIST_CARD_DEFAULT_SIZE: Dp = 136.dp

/**
 * Strips noisy soundtrack/video suffixes on cards only (never modifies stored track data)
 * while preserving meaningful edition tags like Remix, Live, Acoustic, Unplugged, Reprise, etc.
 */
object MusicCardTitleFormatter {
    private val STRIP_PARENS_REGEX = Regex(
        """\s*[\(\[]\s*(?:from\s+["'“”]?[^)\]]+["'“”]?|original\s+motion\s+picture\s+soundtrack|motion\s+picture\s+soundtrack|official\s+(?:music\s+)?video|official\s+audio|official\s+lyric\s+video|lyric\s+video|lyrics?\s+video|full\s+(?:video|song|audio)|audio\s+only|video\s+song|hd\s+video|4k\s+video)\s*[\)\]]""",
        RegexOption.IGNORE_CASE
    )
    private val STRIP_DASH_FROM_REGEX = Regex(
        """\s*[-–—]\s*from\s+["'“”]?[^-–—]+["'“”]?\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val TRAILING_TRUNCATED_FROM_REGEX = Regex(
        """\s*[\(\[]\s*from\s+["'“”]?.*$""",
        RegexOption.IGNORE_CASE
    )

    fun cleanCardTitle(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return raw
        var out = STRIP_PARENS_REGEX.replace(trimmed, "")
        out = STRIP_DASH_FROM_REGEX.replace(out, "")
        out = TRAILING_TRUNCATED_FROM_REGEX.replace(out, "")
        out = out.replace(Regex("""\s{2,}"""), " ").trim()
        return out.ifBlank { trimmed }
    }
}

private data class ProcessedCardArtwork(
    val baseArtwork: ImageBitmap,
    val blurredBottomOverlay: ImageBitmap,
    val topRightBlurPatch: ImageBitmap,
    val dominantColor: Color
)

private object MusicCardArtworkCache {
    private val cache = LruCache<String, ProcessedCardArtwork>(96)

    fun get(url: String): ProcessedCardArtwork? = synchronized(cache) { cache.get(url) }

    fun put(url: String, item: ProcessedCardArtwork) {
        synchronized(cache) { cache.put(url, item) }
    }

    suspend fun loadOrProcess(context: Context, url: String): ProcessedCardArtwork? {
        if (url.isBlank()) return null
        get(url)?.let { return it }

        return withContext(Dispatchers.IO) {
            get(url)?.let { return@withContext it }
            val request = ImageRequest.Builder(context)
                .data(url)
                .size(340, 425)
                .allowHardware(false)
                .build()
            val result = runCatching { context.imageLoader.execute(request) }.getOrNull()
            val drawable = (result as? SuccessResult)?.drawable ?: return@withContext null
            val rawBitmap = runCatching { drawable.toBitmap() }.getOrNull() ?: return@withContext null

            withContext(Dispatchers.Default) {
                val base = centerCropTo4x5(rawBitmap, targetW = 340, targetH = 425)
                val smallForBlur = Bitmap.createScaledBitmap(base, 112, 140, true)
                val dominant = extractDominantColor(smallForBlur)
                val (overlay, topRightPatch) = buildBlurredOverlays(smallForBlur)
                smallForBlur.recycle()
                val processed = ProcessedCardArtwork(
                    baseArtwork = base.asImageBitmap(),
                    blurredBottomOverlay = overlay.asImageBitmap(),
                    topRightBlurPatch = topRightPatch.asImageBitmap(),
                    dominantColor = dominant
                )
                put(url, processed)
                processed
            }
        }
    }

    suspend fun loadOrProcessCollage(context: Context, urls: List<String>): ProcessedCardArtwork? {
        val clean = urls.filter { it.isNotBlank() }.take(4)
        if (clean.isEmpty()) return null
        if (clean.size == 1) return loadOrProcess(context, clean.first())
        val key = "collage:${clean.joinToString("|")}"
        get(key)?.let { return it }

        return withContext(Dispatchers.IO) {
            get(key)?.let { return@withContext it }
            val bitmaps = coroutineScope {
                clean.map { url ->
                    async {
                        val req = ImageRequest.Builder(context)
                            .data(url)
                            .size(220, 220)
                            .allowHardware(false)
                            .build()
                        val res = runCatching { context.imageLoader.execute(req) }.getOrNull()
                        val drawable = (res as? SuccessResult)?.drawable
                        drawable?.let { runCatching { it.toBitmap() }.getOrNull() }
                    }
                }.mapNotNull { it.await() }
            }
            if (bitmaps.isEmpty()) return@withContext null

            withContext(Dispatchers.Default) {
                val baseComposite = composeCollage4x5(bitmaps, targetW = 340, targetH = 425, gapPx = 4)
                val smallForBlur = Bitmap.createScaledBitmap(baseComposite, 112, 140, true)
                val dominant = extractDominantColor(smallForBlur)
                val (overlay, topRightPatch) = buildBlurredOverlays(smallForBlur)
                smallForBlur.recycle()
                val processed = ProcessedCardArtwork(
                    baseArtwork = baseComposite.asImageBitmap(),
                    blurredBottomOverlay = overlay.asImageBitmap(),
                    topRightBlurPatch = topRightPatch.asImageBitmap(),
                    dominantColor = dominant
                )
                put(key, processed)
                processed
            }
        }
    }

    private fun composeCollage4x5(bitmaps: List<Bitmap>, targetW: Int, targetH: Int, gapPx: Int = 4): Bitmap {
        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val halfGap = gapPx / 2
        val halfW = targetW / 2
        val halfH = targetH / 2

        fun drawCropped(src: Bitmap, dstLeft: Int, dstTop: Int, dstRight: Int, dstBottom: Int) {
            val dw = (dstRight - dstLeft).coerceAtLeast(1)
            val dh = (dstBottom - dstTop).coerceAtLeast(1)
            val sw = src.width.coerceAtLeast(1)
            val sh = src.height.coerceAtLeast(1)
            val dstRatio = dw.toFloat() / dh.toFloat()
            val srcRatio = sw.toFloat() / sh.toFloat()
            val cropW: Int
            val cropH: Int
            if (srcRatio > dstRatio) {
                cropH = sh
                cropW = (sh * dstRatio).toInt().coerceIn(1, sw)
            } else {
                cropW = sw
                cropH = (sw / dstRatio).toInt().coerceIn(1, sh)
            }
            val left = ((sw - cropW) / 2).coerceAtLeast(0)
            val top = ((sh - cropH) / 2).coerceAtLeast(0)
            canvas.drawBitmap(
                src,
                android.graphics.Rect(left, top, left + cropW, top + cropH),
                android.graphics.Rect(dstLeft, dstTop, dstRight, dstBottom),
                paint
            )
        }

        when (bitmaps.size) {
            1 -> drawCropped(bitmaps[0], 0, 0, targetW, targetH)
            2 -> {
                drawCropped(bitmaps[0], 0, 0, halfW - halfGap, targetH)
                drawCropped(bitmaps[1], halfW + halfGap, 0, targetW, targetH)
            }
            3 -> {
                drawCropped(bitmaps[0], 0, 0, halfW - halfGap, halfH - halfGap)
                drawCropped(bitmaps[1], halfW + halfGap, 0, targetW, halfH - halfGap)
                drawCropped(bitmaps[2], 0, halfH + halfGap, targetW, targetH)
            }
            else -> {
                drawCropped(bitmaps[0], 0, 0, halfW - halfGap, halfH - halfGap)
                drawCropped(bitmaps[1], halfW + halfGap, 0, targetW, halfH - halfGap)
                drawCropped(bitmaps[2], 0, halfH + halfGap, halfW - halfGap, targetH)
                drawCropped(bitmaps[3], halfW + halfGap, halfH + halfGap, targetW, targetH)
            }
        }
        return out
    }

    private fun centerCropTo4x5(src: Bitmap, targetW: Int, targetH: Int): Bitmap {
        val sw = src.width.coerceAtLeast(1)
        val sh = src.height.coerceAtLeast(1)
        val targetRatio = targetW.toFloat() / targetH.toFloat()
        val srcRatio = sw.toFloat() / sh.toFloat()
        val cropW: Int
        val cropH: Int
        if (srcRatio > targetRatio) {
            cropH = sh
            cropW = (sh * targetRatio).toInt().coerceIn(1, sw)
        } else {
            cropW = sw
            cropH = (sw / targetRatio).toInt().coerceIn(1, sh)
        }
        val left = ((sw - cropW) / 2).coerceAtLeast(0)
        val top = ((sh - cropH) / 2).coerceAtLeast(0)
        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val srcRect = android.graphics.Rect(left, top, left + cropW, top + cropH)
        val dstRect = android.graphics.Rect(0, 0, targetW, targetH)
        canvas.drawBitmap(src, srcRect, dstRect, Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    private fun extractDominantColor(bmp: Bitmap): Color {
        val w = bmp.width
        val h = bmp.height
        val startY = (h * 0.45f).toInt().coerceIn(0, h - 1)
        var rSum = 0L
        var gSum = 0L
        var bSum = 0L
        var count = 0L
        val stepX = max(1, w / 16)
        val stepY = max(1, (h - startY) / 12)
        var y = startY
        while (y < h) {
            var x = 0
            while (x < w) {
                val px = bmp.getPixel(x, y)
                rSum += (px shr 16) and 0xFF
                gSum += (px shr 8) and 0xFF
                bSum += px and 0xFF
                count++
                x += stepX
            }
            y += stepY
        }
        if (count == 0L) return Color(0xFF1A1F1C)
        return Color(
            red = (rSum / count).toInt().coerceIn(0, 255),
            green = (gSum / count).toInt().coerceIn(0, 255),
            blue = (bSum / count).toInt().coerceIn(0, 255)
        )
    }

    /**
     * Builds both:
     * 1. The bottom-45% progressive-blurred bitmap (0 blur at top edge of the 45% zone,
     *    smoothly rising to ~24px blur radius at the bottom, with no hard seam).
     * 2. A feathered circular blur patch for the top-right playlist action button.
     */
    private fun buildBlurredOverlays(full4x5: Bitmap): Pair<Bitmap, Bitmap> {
        val w = full4x5.width
        val h = full4x5.height
        val stripStartY = (h * 0.55f).toInt().coerceIn(0, h - 1)
        val stripH = (h - stripStartY).coerceAtLeast(1)

        // Two blur stages blended vertically for true progressive blur without any visible edge
        val lightBlurFull = stackBlurCopy(full4x5, radius = 6)
        val heavyBlurFull = stackBlurCopy(full4x5, radius = 18)

        val lightStrip = Bitmap.createBitmap(lightBlurFull, 0, stripStartY, w, stripH)
        val heavyStrip = Bitmap.createBitmap(heavyBlurFull, 0, stripStartY, w, stripH)

        // Mask lightStrip from 0 -> 1 over the top 45% of the strip
        applyVerticalAlphaMask(
            bitmap = lightStrip,
            stops = floatArrayOf(0f, 0.25f, 0.50f, 1f),
            alphas = intArrayOf(0x00, 0x88, 0xFF, 0xFF)
        )
        // Mask heavyStrip from 0 -> 1 over the middle-to-bottom so blur progressively intensifies
        applyVerticalAlphaMask(
            bitmap = heavyStrip,
            stops = floatArrayOf(0f, 0.20f, 0.52f, 1f),
            alphas = intArrayOf(0x00, 0x00, 0xCC, 0xFF)
        )

        val combined = Bitmap.createBitmap(w, stripH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(combined)
        canvas.drawBitmap(lightStrip, 0f, 0f, null)
        canvas.drawBitmap(heavyStrip, 0f, 0f, null)

        // Crop a 36x36 top-right patch from the heavy blur and apply a soft radial feather
        val patchSize = min(36, min(w, h))
        val patchX = (w - patchSize).coerceAtLeast(0)
        val topRightPatch = Bitmap.createBitmap(heavyBlurFull, patchX, 0, patchSize, patchSize)
            .copy(Bitmap.Config.ARGB_8888, true)
        applyRadialAlphaMask(topRightPatch)

        lightBlurFull.recycle()
        heavyBlurFull.recycle()
        lightStrip.recycle()
        heavyStrip.recycle()
        return combined to topRightPatch
    }

    private fun applyRadialAlphaMask(bitmap: Bitmap) {
        val canvas = Canvas(bitmap)
        val cx = bitmap.width * 0.5f
        val cy = bitmap.height * 0.5f
        val radius = min(cx, cy).coerceAtLeast(1f)
        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx, cy, radius,
                intArrayOf(0xFF000000.toInt(), 0xE6000000.toInt(), 0x55000000, 0x00000000),
                floatArrayOf(0f, 0.58f, 0.82f, 1f),
                Shader.TileMode.CLAMP
            )
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        canvas.drawRect(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat(), maskPaint)
    }

    private fun applyVerticalAlphaMask(bitmap: Bitmap, stops: FloatArray, alphas: IntArray) {
        val canvas = Canvas(bitmap)
        val colors = IntArray(alphas.size) { i -> (alphas[i] shl 24) }
        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, bitmap.height.toFloat(),
                colors,
                stops,
                Shader.TileMode.CLAMP
            )
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        canvas.drawRect(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat(), maskPaint)
    }

    /**
     * Pure-Kotlin StackBlur (works identically on API 24–36, no RenderScript or extra library).
     */
    private fun stackBlurCopy(src: Bitmap, radius: Int): Bitmap {
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)

        val wm = w - 1
        val hm = h - 1
        val wh = w * h
        val div = radius + radius + 1

        val r = IntArray(wh)
        val g = IntArray(wh)
        val b = IntArray(wh)
        val vmin = IntArray(max(w, h))

        var divsum = (div + 1) shr 1
        divsum *= divsum
        val dv = IntArray(256 * divsum) { it / divsum }

        val stack = Array(div) { IntArray(3) }
        val r1 = radius + 1

        var yw = 0
        var yi = 0
        for (y in 0 until h) {
            var rinsum = 0; var ginsum = 0; var binsum = 0
            var routsum = 0; var goutsum = 0; var boutsum = 0
            var rsum = 0; var gsum = 0; var bsum = 0
            for (i in -radius..radius) {
                val p = pix[yi + min(wm, max(i, 0))]
                val sir = stack[i + radius]
                sir[0] = (p and 0xff0000) shr 16
                sir[1] = (p and 0x00ff00) shr 8
                sir[2] = p and 0x0000ff
                val rbs = r1 - abs(i)
                rsum += sir[0] * rbs
                gsum += sir[1] * rbs
                bsum += sir[2] * rbs
                if (i > 0) {
                    rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2]
                } else {
                    routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2]
                }
            }
            var stackpointer = radius
            for (x in 0 until w) {
                r[yi] = dv[rsum]
                g[yi] = dv[gsum]
                b[yi] = dv[bsum]
                rsum -= routsum; gsum -= goutsum; bsum -= boutsum
                val stackstart = stackpointer - radius + div
                val sir = stack[stackstart % div]
                routsum -= sir[0]; goutsum -= sir[1]; boutsum -= sir[2]
                if (y == 0) vmin[x] = min(x + radius + 1, wm)
                val p = pix[yw + vmin[x]]
                sir[0] = (p and 0xff0000) shr 16
                sir[1] = (p and 0x00ff00) shr 8
                sir[2] = p and 0x0000ff
                rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2]
                rsum += rinsum; gsum += ginsum; bsum += binsum
                stackpointer = (stackpointer + 1) % div
                val sirNext = stack[stackpointer % div]
                routsum += sirNext[0]; goutsum += sirNext[1]; boutsum += sirNext[2]
                rinsum -= sirNext[0]; ginsum -= sirNext[1]; binsum -= sirNext[2]
                yi++
            }
            yw += w
        }

        for (x in 0 until w) {
            var rinsum = 0; var ginsum = 0; var binsum = 0
            var routsum = 0; var goutsum = 0; var boutsum = 0
            var rsum = 0; var gsum = 0; var bsum = 0
            var yp = -radius * w
            for (i in -radius..radius) {
                yi = max(0, yp) + x
                val sir = stack[i + radius]
                sir[0] = r[yi]; sir[1] = g[yi]; sir[2] = b[yi]
                val rbs = r1 - abs(i)
                rsum += r[yi] * rbs
                gsum += g[yi] * rbs
                bsum += b[yi] * rbs
                if (i > 0) {
                    rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2]
                } else {
                    routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2]
                }
                if (i < hm) yp += w
            }
            yi = x
            var stackpointer = radius
            for (y in 0 until h) {
                pix[yi] = (0xff000000.toInt()) or (dv[rsum] shl 16) or (dv[gsum] shl 8) or dv[bsum]
                rsum -= routsum; gsum -= goutsum; bsum -= boutsum
                val stackstart = stackpointer - radius + div
                val sir = stack[stackstart % div]
                routsum -= sir[0]; goutsum -= sir[1]; boutsum -= sir[2]
                if (x == 0) vmin[y] = min(y + r1, hm) * w
                val p = x + vmin[y]
                sir[0] = r[p]; sir[1] = g[p]; sir[2] = b[p]
                rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2]
                rsum += rinsum; gsum += ginsum; bsum += binsum
                stackpointer = (stackpointer + 1) % div
                val sirNext = stack[stackpointer]
                routsum += sirNext[0]; goutsum += sirNext[1]; boutsum += sirNext[2]
                rinsum -= sirNext[0]; ginsum -= sirNext[1]; binsum -= sirNext[2]
                yi += w
            }
        }

        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pix, 0, w, 0, 0, w, h)
        }
    }
}

/**
 * Shared 4:5 portrait music card used everywhere in JellyBeat (songs, albums, playlists, mixes,
 * and artists) in both dark and light modes.
 *
 * Features full-bleed center-cropped artwork, a cached progressive-blurred bottom 45% overlay
 * tinted with the artwork's dominant color, sharp bottom-left title/subtitle, and an optional
 * bottom-right 34dp translucent play/pause button inside a 48dp touch area.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MusicCard(
    title: String,
    subtitle: String,
    artworkUrl: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    collageArtworkUrls: List<String> = emptyList(),
    onLongClick: (() -> Unit)? = null,
    isPlaying: Boolean = false,
    onPlayClick: (() -> Unit)? = null,
    isLiked: Boolean = false,
    onToggleLike: (() -> Unit)? = null,
    isPlaylistAdded: Boolean = false,
    onAddToPlaylistClick: (() -> Unit)? = null,
    fallbackIcon: ImageVector = Icons.Rounded.MusicNote
) {
    val tokens = LocalShadeTokens.current
    val isDark = tokens.isDark
    val context = LocalContext.current
    val shape = SquircleShape(MUSIC_CARD_CORNER_RADIUS)

    val displayTitle = remember(title) { MusicCardTitleFormatter.cleanCardTitle(title) }
    val effectiveCollage = remember(collageArtworkUrls) {
        collageArtworkUrls.filter { it.isNotBlank() }.take(4)
    }
    val useCollage = effectiveCollage.size >= 2
    val effectiveSingleUrl = if (useCollage) "" else (effectiveCollage.firstOrNull() ?: artworkUrl)
    val cacheLookupKey = remember(effectiveCollage, effectiveSingleUrl) {
        if (useCollage) "collage:${effectiveCollage.joinToString("|")}" else effectiveSingleUrl
    }

    var processed by remember(cacheLookupKey) {
        mutableStateOf(if (cacheLookupKey.isNotBlank()) MusicCardArtworkCache.get(cacheLookupKey) else null)
    }

    LaunchedEffect(cacheLookupKey) {
        if (cacheLookupKey.isNotBlank() && processed == null) {
            processed = if (useCollage) {
                MusicCardArtworkCache.loadOrProcessCollage(context, effectiveCollage)
            } else {
                MusicCardArtworkCache.loadOrProcess(context, effectiveSingleUrl)
            }
        }
    }

    val dominantColor = processed?.dominantColor
        ?: if (isDark) Color(0xFF141816) else Color(0xFFDCE3DF)

    val bottomTintColor = remember(dominantColor, isDark) {
        if (isDark) {
            lerp(dominantColor, Color.Black, 0.58f).copy(alpha = 0.65f)
        } else {
            lerp(dominantColor, Color.White, 0.82f).copy(alpha = 0.80f)
        }
    }

    val borderColor = if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f)
    val titleColor = if (isDark) Color.White else Color(0xFF1C1C1E)
    val subtitleColor = if (isDark) Color.White.copy(alpha = 0.70f) else Color(0xFF55555A)
    val playBtnFill = if (isDark) Color.White.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.76f)
    val playBtnRim = if (isDark) Color.White.copy(alpha = 0.24f) else Color.Black.copy(alpha = 0.08f)
    val playIconTint = if (isDark) Color.White else Color(0xFF1C1C1E)

    val artworkAlpha by animateFloatAsState(
        targetValue = if (processed != null) 1f else 0f,
        animationSpec = tween(durationMillis = 160),
        label = "musicCardArtAlpha"
    )

    Surface(
        modifier = modifier
            .aspectRatio(MUSIC_CARD_ASPECT_RATIO)
            .clip(shape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        shape = shape,
        color = if (isDark) Color(0xFF161A18) else Color(0xFFEAEFEA),
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 0.dp
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 1. Atomic artwork + progressive blur + dominant tint: all appear in the exact same frame
            val ready = processed
            if (ready != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(artworkAlpha)
                ) {
                    Image(
                        bitmap = ready.baseArtwork,
                        contentDescription = displayTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Image(
                        bitmap = ready.blurredBottomOverlay,
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(0.45f)
                            .align(Alignment.BottomCenter)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(0.52f)
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color.Transparent,
                                    0.35f to bottomTintColor.copy(alpha = bottomTintColor.alpha * 0.45f),
                                    1.0f to bottomTintColor
                                )
                            )
                    )
                }
            } else {
                // Clean placeholder while loading (or when playlist has 0 songs)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                if (isDark) {
                                    listOf(Color(0xFF232B26), Color(0xFF141816))
                                } else {
                                    listOf(Color(0xFFE3EAE5), Color(0xFFD2DDD5))
                                }
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (cacheLookupKey.isBlank()) {
                        Icon(
                            imageVector = fallbackIcon,
                            contentDescription = null,
                            tint = if (isDark) Color.White.copy(alpha = 0.35f) else Color(0xFF55555A).copy(alpha = 0.45f),
                            modifier = Modifier.size(44.dp)
                        )
                    }
                }
            }

            // 3b. Top-right action button with feathered blur halo:
            // - Heart (Favorite) on song cards
            // - Add-to-Playlist on suggested/search playlist cards
            val topRightAction = onToggleLike ?: onAddToPlaylistClick
            if (topRightAction != null) {
                val isHeartAction = onToggleLike != null
                val isActive = if (isHeartAction) isLiked else isPlaylistAdded
                val actionInteraction = remember { MutableInteractionSource() }
                val actionBg = if (isActive) {
                    tokens.accent.copy(alpha = if (isDark) 0.34f else 0.24f)
                } else {
                    if (isDark) Color.Black.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.68f)
                }
                val actionRim = if (isActive) {
                    tokens.accent.copy(alpha = 0.65f)
                } else {
                    playBtnRim
                }
                val actionIconTint = if (isActive) tokens.accent else playIconTint
                val actionIcon = if (isHeartAction) {
                    if (isLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder
                } else {
                    if (isPlaylistAdded) Icons.AutoMirrored.Rounded.PlaylistAddCheck else Icons.AutoMirrored.Rounded.PlaylistAdd
                }
                val actionDescription = if (isHeartAction) {
                    if (isLiked) "Remove $displayTitle from favorites" else "Add $displayTitle to favorites"
                } else {
                    if (isPlaylistAdded) "Added $displayTitle to playlists" else "Add $displayTitle to playlists"
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 4.dp, end = 4.dp)
                        .size(48.dp)
                        .tactilePressScale(actionInteraction)
                        .clickable(
                            interactionSource = actionInteraction,
                            indication = null,
                            onClick = topRightAction
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    // Cached blurred artwork halo around & behind the button
                    processed?.topRightBlurPatch?.let { blurPatch ->
                        Image(
                            bitmap = blurPatch,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(46.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(actionBg)
                            .border(0.8.dp, actionRim, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = actionIcon,
                            contentDescription = actionDescription,
                            tint = actionIconTint,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // 4. Sharp foreground content: Title, Subtitle (left 12dp, bottom 16dp) + Play button (right 12dp, 48dp touch area)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomStart)
                    .padding(
                        start = 12.dp,
                        end = if (onPlayClick != null) 5.dp else 12.dp,
                        bottom = if (onPlayClick != null) 9.dp else 16.dp
                    ),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(bottom = if (onPlayClick != null) 7.dp else 0.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = displayTitle,
                        style = TextStyle(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 18.sp
                        ),
                        color = titleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = TextStyle(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Normal,
                                lineHeight = 15.sp
                            ),
                            color = subtitleColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (onPlayClick != null) {
                    val interactionSource = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .tactilePressScale(interactionSource)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                onClick = onPlayClick
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(playBtnFill)
                                .border(0.8.dp, playBtnRim, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Pause $displayTitle" else "Play $displayTitle",
                                tint = playIconTint,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Convenience helper for horizontal rows (fixed ~170dp width, 4:5 portrait ratio).
 */
@Composable
fun HorizontalMusicCard(
    title: String,
    subtitle: String,
    artworkUrl: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = MUSIC_CARD_DEFAULT_WIDTH,
    collageArtworkUrls: List<String> = emptyList(),
    onLongClick: (() -> Unit)? = null,
    isPlaying: Boolean = false,
    onPlayClick: (() -> Unit)? = null,
    isLiked: Boolean = false,
    onToggleLike: (() -> Unit)? = null,
    isPlaylistAdded: Boolean = false,
    onAddToPlaylistClick: (() -> Unit)? = null,
    fallbackIcon: ImageVector = Icons.Rounded.MusicNote
) {
    MusicCard(
        title = title,
        subtitle = subtitle,
        artworkUrl = artworkUrl,
        onClick = onClick,
        modifier = modifier.width(width),
        collageArtworkUrls = collageArtworkUrls,
        onLongClick = onLongClick,
        isPlaying = isPlaying,
        onPlayClick = onPlayClick,
        isLiked = isLiked,
        onToggleLike = onToggleLike,
        isPlaylistAdded = isPlaylistAdded,
        onAddToPlaylistClick = onAddToPlaylistClick,
        fallbackIcon = fallbackIcon
    )
}

/**
 * Circular portrait card exclusively for Artists: full-bleed center-cropped portrait,
 * cached progressive blur + dominant-color gradient over the bottom, subtle luminous rim border,
 * and ONLY the artist's name centered near the bottom.
 */
@Composable
fun ArtistCard(
    name: String,
    artworkUrl: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    val isDark = tokens.isDark
    val context = LocalContext.current

    var processed by remember(artworkUrl) {
        mutableStateOf(if (artworkUrl.isNotBlank()) MusicCardArtworkCache.get(artworkUrl) else null)
    }

    LaunchedEffect(artworkUrl) {
        if (artworkUrl.isNotBlank() && processed == null) {
            processed = MusicCardArtworkCache.loadOrProcess(context, artworkUrl)
        }
    }

    val dominantColor = processed?.dominantColor
        ?: if (isDark) Color(0xFF1A221E) else Color(0xFFD8E0DC)

    val bottomTintColor = remember(dominantColor, isDark) {
        if (isDark) {
            lerp(dominantColor, Color.Black, 0.45f).copy(alpha = 0.72f)
        } else {
            lerp(dominantColor, Color.White, 0.78f).copy(alpha = 0.82f)
        }
    }

    val nameColor = if (isDark) Color.White else Color(0xFF1C1C1E)
    val rimBrush = if (isDark) {
        Brush.verticalGradient(
            0.0f to Color.White.copy(alpha = 0.34f),
            0.5f to Color.White.copy(alpha = 0.14f),
            1.0f to Color.White.copy(alpha = 0.08f)
        )
    } else {
        Brush.verticalGradient(
            0.0f to Color.Black.copy(alpha = 0.12f),
            1.0f to Color.Black.copy(alpha = 0.06f)
        )
    }

    val artistArtAlpha by animateFloatAsState(
        targetValue = if (processed != null) 1f else 0f,
        animationSpec = tween(durationMillis = 160),
        label = "artistCardArtAlpha"
    )

    Surface(
        modifier = modifier
            .aspectRatio(1f)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = if (isDark) Color(0xFF161C19) else Color(0xFFE7EDE9),
        border = BorderStroke(1.25.dp, rimBrush),
        shadowElevation = 0.dp
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val ready = processed
            if (ready != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(artistArtAlpha)
                ) {
                    Image(
                        bitmap = ready.baseArtwork,
                        contentDescription = name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Image(
                        bitmap = ready.blurredBottomOverlay,
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(0.45f)
                            .align(Alignment.BottomCenter)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(0.50f)
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color.Transparent,
                                    0.42f to bottomTintColor.copy(alpha = bottomTintColor.alpha * 0.50f),
                                    1.0f to bottomTintColor
                                )
                            )
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                if (isDark) {
                                    listOf(Color(0xFF27312C), Color(0xFF141916))
                                } else {
                                    listOf(Color(0xFFE3EAE5), Color(0xFFD0DCD4))
                                }
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (artworkUrl.isBlank()) {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = null,
                            tint = if (isDark) Color.White.copy(alpha = 0.35f) else Color(0xFF55555A).copy(alpha = 0.45f),
                            modifier = Modifier.size(44.dp)
                        )
                    }
                }
            }

            // Artist name only, centered near the bottom
            Text(
                text = name,
                style = TextStyle(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 17.sp
                ),
                color = nameColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 18.dp)
            )
        }
    }
}
