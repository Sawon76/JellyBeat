package com.example.ui.components

import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.widget.ImageView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.data.repository.FestiveCalendarEngine
import com.example.ui.theme.AppIconPreset
import com.example.ui.theme.LocalShadeTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.sin

/**
 * Renders the 3D transparent jellyfish mascot tinted dynamically to match [AppIconPreset]
 * (`Mint`, `Ocean`, `Violet`, `Berry`) with smooth, zero-recomposition GPU floating & jelly
 * breathing motion.
 *
 * - On Android 9 (API 28)+, decodes `R.raw.avatar_idle_blink` natively via [ImageDecoder] into
 *   a hardware-accelerated [AnimatedImageDrawable] looping seamlessly.
 * - Immediately displays `R.raw.avatar_idle_static` during decode (and on API < 28) so the very
 *   first splash frame is never blank.
 */
@Composable
fun AnimatedMascotIcon(
    preset: AppIconPreset,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") cornerRadius: Dp = 36.dp,
    @Suppress("UNUSED_PARAMETER") shadowElevation: Dp = 18.dp
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val accentColor = LocalShadeTokens.current.accent

    val targetTint = remember(accentColor) { tintProfileForAccent(accentColor) }
    val animatedHue by animateFloatAsState(
        targetValue = targetTint.hueDegrees,
        animationSpec = tween(durationMillis = 420),
        label = "mascot_tint_hue"
    )
    val animatedSat by animateFloatAsState(
        targetValue = targetTint.saturation,
        animationSpec = tween(durationMillis = 420),
        label = "mascot_tint_sat"
    )
    val colorFilter = remember(animatedHue, animatedSat) {
        buildHueSaturationColorFilter(animatedHue, animatedSat)
    }

    // Immediate static fallback decoded once so splash frame 0 is never empty
    val staticDrawable = remember(context) {
        runCatching {
            context.resources.openRawResource(R.raw.avatar_idle_static).use { stream ->
                BitmapFactory.decodeStream(stream)?.let { BitmapDrawable(context.resources, it) }
            }
        }.getOrNull()
    }

    var animatedDrawable by remember { mutableStateOf<Drawable?>(null) }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        LaunchedEffect(Unit) {
            val drawable = withContext(Dispatchers.IO) {
                runCatching {
                    val source = ImageDecoder.createSource(context.resources, R.raw.avatar_idle_blink)
                    ImageDecoder.decodeDrawable(source)
                }.getOrNull()
            }
            if (drawable is AnimatedImageDrawable) {
                drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                drawable.start()
            }
            animatedDrawable = drawable
        }

        DisposableEffect(animatedDrawable) {
            val current = animatedDrawable
            onDispose {
                if (current is AnimatedImageDrawable) {
                    current.stop()
                }
            }
        }
    }

    // Pure GPU-phase float & jelly breathing (State<Float> read ONLY inside graphicsLayer -> 0 recompositions)
    val infinite = rememberInfiniteTransition(label = "mascot_jelly_float")
    val floatPhaseState = infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "mascot_float_phase"
    )
    val swayPhaseState = infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "mascot_sway_phase"
    )
    val floatAmpPx = with(density) { 6.dp.toPx() }

    val activeDrawable = animatedDrawable ?: staticDrawable
    val activeFestivalId = remember { FestiveCalendarEngine.getActiveFestival()?.id }

    Box(
        modifier = modifier
            .semantics { contentDescription = "JellyBeat mascot" }
            .graphicsLayer {
                val fp = floatPhaseState.value
                val sp = swayPhaseState.value
                val breathe = sin(fp - 0.8f) * 0.024f
                translationY = sin(fp) * floatAmpPx
                rotationZ = sin(sp) * 2.8f
                scaleX = 1f - breathe
                scaleY = 1f + breathe
            }
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            targetTint.glowColor.copy(alpha = 0.24f),
                            targetTint.glowColor.copy(alpha = 0.08f),
                            Color.Transparent
                        ),
                        center = Offset(size.width / 2f, size.height * 0.56f),
                        radius = size.minDimension * 0.62f
                    ),
                    radius = size.minDimension * 0.62f,
                    center = Offset(size.width / 2f, size.height * 0.56f)
                )
            }
    ) {
        if (activeDrawable != null) {
            AndroidView(
                factory = { ctx ->
                    ImageView(ctx).apply {
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        adjustViewBounds = false
                        setImageDrawable(activeDrawable)
                        this.colorFilter = colorFilter
                    }
                },
                update = { imageView ->
                    if (imageView.drawable !== activeDrawable) {
                        imageView.setImageDrawable(activeDrawable)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                            activeDrawable is AnimatedImageDrawable
                        ) {
                            activeDrawable.start()
                        }
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                        activeDrawable is AnimatedImageDrawable &&
                        !activeDrawable.isRunning
                    ) {
                        activeDrawable.start()
                    }
                    if (imageView.colorFilter !== colorFilter) {
                        imageView.colorFilter = colorFilter
                    }
                    activeDrawable.colorFilter = colorFilter
                    imageView.invalidate()
                },
                modifier = Modifier.fillMaxSize()
            )
        }
        FestiveAvatarAccessory(
            festivalId = activeFestivalId,
            modifier = Modifier.fillMaxSize()
        )
    }
}
