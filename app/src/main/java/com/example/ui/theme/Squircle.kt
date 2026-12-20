package com.example.ui.theme

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Design-token constants for Apple-style G2 continuous corners (squircles).
 */
object SquircleTokens {
    /** Default iOS / Figma corner smoothing factor (0 = circular, 0.6 ≈ iOS continuous). */
    const val DEFAULT_SMOOTHING: Float = 0.6f

    val Xs: Dp = 6.dp
    val Sm: Dp = 8.dp
    val Md: Dp = 12.dp
    val Lg: Dp = 16.dp
    val Xl: Dp = 24.dp
    val Sheet: Dp = 28.dp
}

/**
 * Pure Kotlin geometric parameters computed by the Figma/Apple corner smoothing algorithm
 * for a single corner. Exposed internally/publicly so unit tests can assert exact values.
 */
@Immutable
data class SquircleCornerParams(
    val radius: Float,
    val smoothing: Float,
    val p: Float,
    val arcMeasureDeg: Float,
    val arcSectionLen: Float,
    val angleAlphaDeg: Float,
    val p3p4Distance: Float,
    val angleBetaDeg: Float,
    val c: Float,
    val d: Float,
    val b: Float,
    val a: Float
)

/**
 * Generates Apple-style continuous-corner (squircle) [Path] geometry using the
 * Figma/Apple corner smoothing algorithm (G2 continuity).
 *
 * Paths are cached in a bounded LRU map keyed by quantized `(w, h, tl, tr, br, bl, s)`
 * to avoid per-frame allocations during recompositions and animations.
 */
object SquirclePathGenerator {
    private const val MAX_CACHE_ENTRIES = 256

    private data class CacheKey(
        val widthHalfPx: Int,
        val heightHalfPx: Int,
        val tlHalfPx: Int,
        val trHalfPx: Int,
        val brHalfPx: Int,
        val blHalfPx: Int,
        val smoothingPct: Int
    )

    private val pathCache = object : LinkedHashMap<CacheKey, Path>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<CacheKey, Path>?): Boolean {
            return size > MAX_CACHE_ENTRIES
        }
    }

    /**
     * Computes exact corner smoothing curve parameters for a corner of requested radius [rawRadius]
     * inside a box of size `[width] x [height]`.
     */
    fun computeCornerParams(
        width: Float,
        height: Float,
        rawRadius: Float,
        rawSmoothing: Float = SquircleTokens.DEFAULT_SMOOTHING
    ): SquircleCornerParams {
        val maxRadius = (min(width, height) * 0.5f).coerceAtLeast(0f)
        val r = rawRadius.coerceIn(0f, maxRadius)
        if (r <= 0f) {
            return SquircleCornerParams(
                radius = 0f, smoothing = 0f, p = 0f,
                arcMeasureDeg = 0f, arcSectionLen = 0f, angleAlphaDeg = 0f,
                p3p4Distance = 0f, angleBetaDeg = 0f, c = 0f, d = 0f, b = 0f, a = 0f
            )
        }

        var s = rawSmoothing.coerceIn(0f, 1f)
        var p = (1f + s) * r
        if (p > maxRadius) {
            s = min(s, maxRadius / r - 1f).coerceAtLeast(0f)
            p = min((1f + s) * r, maxRadius)
        }

        val arcMeasureDeg = 90f * (1f - s)
        val arcSectionLen = sin(degToRad(arcMeasureDeg * 0.5f)) * r * sqrt(2f)
        val angleAlphaDeg = (90f - arcMeasureDeg) * 0.5f
        val p3p4Distance = r * tan(degToRad(angleAlphaDeg * 0.5f))
        val angleBetaDeg = 45f * s
        val c = p3p4Distance * cos(degToRad(angleBetaDeg))
        val d = c * tan(degToRad(angleBetaDeg))
        val b = ((p - arcSectionLen - c - d) / 3f).coerceAtLeast(0f)
        val a = 2f * b

        return SquircleCornerParams(
            radius = r,
            smoothing = s,
            p = p,
            arcMeasureDeg = arcMeasureDeg,
            arcSectionLen = arcSectionLen,
            angleAlphaDeg = angleAlphaDeg,
            p3p4Distance = p3p4Distance,
            angleBetaDeg = angleBetaDeg,
            c = c,
            d = d,
            b = b,
            a = a
        )
    }

    /**
     * Returns a cached [Path] for a continuous rounded rectangle with per-corner radii.
     */
    fun getOrCreatePath(
        width: Float,
        height: Float,
        topLeft: Float,
        topRight: Float,
        bottomRight: Float,
        bottomLeft: Float,
        smoothing: Float = SquircleTokens.DEFAULT_SMOOTHING
    ): Path {
        if (width <= 0f || height <= 0f) return Path()

        val key = CacheKey(
            widthHalfPx = (width * 2f).toInt(),
            heightHalfPx = (height * 2f).toInt(),
            tlHalfPx = (topLeft * 2f).toInt(),
            trHalfPx = (topRight * 2f).toInt(),
            brHalfPx = (bottomRight * 2f).toInt(),
            blHalfPx = (bottomLeft * 2f).toInt(),
            smoothingPct = (smoothing.coerceIn(0f, 1f) * 100f).toInt()
        )

        synchronized(pathCache) {
            pathCache[key]?.let { return it }
        }

        val built = buildPath(width, height, topLeft, topRight, bottomRight, bottomLeft, smoothing)
        synchronized(pathCache) {
            pathCache[key] = built
        }
        return built
    }

    /**
     * Builds a fresh closed clockwise [Path] with continuous G2 corners.
     */
    fun buildPath(
        width: Float,
        height: Float,
        topLeft: Float,
        topRight: Float,
        bottomRight: Float,
        bottomLeft: Float,
        smoothing: Float = SquircleTokens.DEFAULT_SMOOTHING
    ): Path {
        val w = width.coerceAtLeast(0f)
        val h = height.coerceAtLeast(0f)
        val tr = computeCornerParams(w, h, topRight, smoothing)
        val br = computeCornerParams(w, h, bottomRight, smoothing)
        val bl = computeCornerParams(w, h, bottomLeft, smoothing)
        val tl = computeCornerParams(w, h, topLeft, smoothing)

        return Path().apply {
            // Start at end of top edge, just before top-right corner
            moveTo(w - tr.p, 0f)

            // Top-Right corner
            if (tr.radius > 0f) {
                cubicTo(
                    w - tr.p + tr.a, 0f,
                    w - tr.p + tr.a + tr.b, 0f,
                    w - tr.p + tr.a + tr.b + tr.c, tr.d
                )
                if (tr.arcMeasureDeg > 0.001f) {
                    arcTo(
                        rect = Rect(w - 2f * tr.radius, 0f, w, 2f * tr.radius),
                        startAngleDegrees = -90f + tr.angleAlphaDeg,
                        sweepAngleDegrees = tr.arcMeasureDeg,
                        forceMoveTo = false
                    )
                }
                cubicTo(
                    w, tr.p - (tr.a + tr.b),
                    w, tr.p - tr.a,
                    w, tr.p
                )
            } else {
                lineTo(w, 0f)
            }

            // Right edge -> Bottom-Right corner
            lineTo(w, h - br.p)
            if (br.radius > 0f) {
                cubicTo(
                    w, h - br.p + br.a,
                    w, h - br.p + br.a + br.b,
                    w - br.d, h - br.p + br.a + br.b + br.c
                )
                if (br.arcMeasureDeg > 0.001f) {
                    arcTo(
                        rect = Rect(w - 2f * br.radius, h - 2f * br.radius, w, h),
                        startAngleDegrees = br.angleAlphaDeg,
                        sweepAngleDegrees = br.arcMeasureDeg,
                        forceMoveTo = false
                    )
                }
                cubicTo(
                    w - br.p + (br.a + br.b), h,
                    w - br.p + br.a, h,
                    w - br.p, h
                )
            } else {
                lineTo(w, h)
            }

            // Bottom edge -> Bottom-Left corner
            lineTo(bl.p, h)
            if (bl.radius > 0f) {
                cubicTo(
                    bl.p - bl.a, h,
                    bl.p - (bl.a + bl.b), h,
                    bl.p - (bl.a + bl.b + bl.c), h - bl.d
                )
                if (bl.arcMeasureDeg > 0.001f) {
                    arcTo(
                        rect = Rect(0f, h - 2f * bl.radius, 2f * bl.radius, h),
                        startAngleDegrees = 90f + bl.angleAlphaDeg,
                        sweepAngleDegrees = bl.arcMeasureDeg,
                        forceMoveTo = false
                    )
                }
                cubicTo(
                    0f, h - bl.p + (bl.a + bl.b),
                    0f, h - bl.p + bl.a,
                    0f, h - bl.p
                )
            } else {
                lineTo(0f, h)
            }

            // Left edge -> Top-Left corner
            lineTo(0f, tl.p)
            if (tl.radius > 0f) {
                cubicTo(
                    0f, tl.p - tl.a,
                    0f, tl.p - (tl.a + tl.b),
                    tl.d, tl.p - (tl.a + tl.b + tl.c)
                )
                if (tl.arcMeasureDeg > 0.001f) {
                    arcTo(
                        rect = Rect(0f, 0f, 2f * tl.radius, 2f * tl.radius),
                        startAngleDegrees = 180f + tl.angleAlphaDeg,
                        sweepAngleDegrees = tl.arcMeasureDeg,
                        forceMoveTo = false
                    )
                }
                cubicTo(
                    tl.p - (tl.a + tl.b), 0f,
                    tl.p - tl.a, 0f,
                    tl.p, 0f
                )
            } else {
                lineTo(0f, 0f)
            }

            close()
        }
    }

    private fun degToRad(deg: Float): Float = (deg * (PI / 180.0)).toFloat()
}

/**
 * Reusable Jetpack Compose [CornerBasedShape] rendering Apple-style G2 continuous corners (squircles).
 *
 * Works seamlessly with `Surface(shape = ...)`, `Modifier.clip(...)`, `Modifier.background(..., shape)`,
 * `Modifier.border(..., shape)`, `Modifier.shadow(..., shape)`, and Material 3 `Shapes`.
 */
@Immutable
class SquircleShape(
    topStart: CornerSize,
    topEnd: CornerSize,
    bottomEnd: CornerSize,
    bottomStart: CornerSize,
    val smoothing: Float = SquircleTokens.DEFAULT_SMOOTHING
) : CornerBasedShape(
    topStart = topStart,
    topEnd = topEnd,
    bottomEnd = bottomEnd,
    bottomStart = bottomStart
) {
    constructor(
        topStart: Dp = 0.dp,
        topEnd: Dp = 0.dp,
        bottomEnd: Dp = 0.dp,
        bottomStart: Dp = 0.dp,
        smoothing: Float = SquircleTokens.DEFAULT_SMOOTHING
    ) : this(
        topStart = CornerSize(topStart),
        topEnd = CornerSize(topEnd),
        bottomEnd = CornerSize(bottomEnd),
        bottomStart = CornerSize(bottomStart),
        smoothing = smoothing
    )

    constructor(
        radius: Dp,
        smoothing: Float = SquircleTokens.DEFAULT_SMOOTHING
    ) : this(
        topStart = CornerSize(radius),
        topEnd = CornerSize(radius),
        bottomEnd = CornerSize(radius),
        bottomStart = CornerSize(radius),
        smoothing = smoothing
    )

    override fun createOutline(
        size: Size,
        topStart: Float,
        topEnd: Float,
        bottomEnd: Float,
        bottomStart: Float,
        layoutDirection: LayoutDirection
    ): Outline {
        val ts = topStart.coerceAtLeast(0f)
        val te = topEnd.coerceAtLeast(0f)
        val be = bottomEnd.coerceAtLeast(0f)
        val bs = bottomStart.coerceAtLeast(0f)

        val isLtr = layoutDirection == LayoutDirection.Ltr
        val tl = if (isLtr) ts else te
        val tr = if (isLtr) te else ts
        val br = if (isLtr) be else bs
        val bl = if (isLtr) bs else be

        val path = SquirclePathGenerator.getOrCreatePath(
            width = size.width,
            height = size.height,
            topLeft = tl,
            topRight = tr,
            bottomRight = br,
            bottomLeft = bl,
            smoothing = smoothing
        )
        return Outline.Generic(path)
    }

    override fun copy(
        topStart: CornerSize,
        topEnd: CornerSize,
        bottomEnd: CornerSize,
        bottomStart: CornerSize
    ): SquircleShape = SquircleShape(
        topStart = topStart,
        topEnd = topEnd,
        bottomEnd = bottomEnd,
        bottomStart = bottomStart,
        smoothing = smoothing
    )

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SquircleShape) return false
        if (topStart != other.topStart) return false
        if (topEnd != other.topEnd) return false
        if (bottomEnd != other.bottomEnd) return false
        if (bottomStart != other.bottomStart) return false
        return smoothing == other.smoothing
    }

    override fun hashCode(): Int {
        var result = topStart.hashCode()
        result = 31 * result + topEnd.hashCode()
        result = 31 * result + bottomEnd.hashCode()
        result = 31 * result + bottomStart.hashCode()
        result = 31 * result + smoothing.hashCode()
        return result
    }

    override fun toString(): String =
        "SquircleShape(topStart=$topStart, topEnd=$topEnd, bottomEnd=$bottomEnd, bottomStart=$bottomStart, smoothing=$smoothing)"
}
