package com.example.ui.components

import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.widget.ImageView
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.ui.theme.AppIconPreset
import com.example.ui.theme.LocalShadeTokens
import com.example.ui.theme.SquircleShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Renders the animated WebP mascot matching the user's selected [AppIconPreset].
 *
 * - On Android 9 (API 28)+, decodes the raw animated `.webp` natively via [ImageDecoder] into
 *   a hardware-accelerated [AnimatedImageDrawable] looping continuously.
 * - Shows the static [AppIconPreset.previewRes] underneath during decode (and on API < 28 with
 *   a gentle breathing motion) so there is never a blank frame.
 */
@Composable
fun AnimatedMascotIcon(
    preset: AppIconPreset,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 36.dp,
    shadowElevation: Dp = 18.dp
) {
    val context = LocalContext.current
    val tokens = LocalShadeTokens.current
    val shape = SquircleShape(cornerRadius)

    var decodedDrawable by remember(preset.animationRes) { mutableStateOf<Drawable?>(null) }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        LaunchedEffect(preset.animationRes) {
            val drawable = withContext(Dispatchers.IO) {
                runCatching {
                    val source = ImageDecoder.createSource(context.resources, preset.animationRes)
                    ImageDecoder.decodeDrawable(source)
                }.getOrNull()
            }
            if (drawable is AnimatedImageDrawable) {
                drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                drawable.start()
            }
            decodedDrawable = drawable
        }

        DisposableEffect(decodedDrawable) {
            val current = decodedDrawable
            onDispose {
                if (current is AnimatedImageDrawable) {
                    current.stop()
                }
            }
        }
    }

    val fallbackScale = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
        val infinite = rememberInfiniteTransition(label = "mascot_fallback_pulse")
        val s by infinite.animateFloat(
            initialValue = 0.98f,
            targetValue = 1.02f,
            animationSpec = infiniteRepeatable(
                animation = tween(1400, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "mascot_pulse_scale"
        )
        s
    } else {
        1f
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = fallbackScale
                scaleY = fallbackScale
            }
            .shadow(
                elevation = shadowElevation,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.35f),
                spotColor = Color.Black.copy(alpha = 0.45f)
            )
            .clip(shape)
            .border(
                width = 1.dp,
                color = Color.White.copy(alpha = if (tokens.isDark) 0.16f else 0.32f),
                shape = shape
            )
    ) {
        // Immediate static layer so the very first frame is never empty
        Image(
            painter = painterResource(id = preset.previewRes),
            contentDescription = stringResource(R.string.app_name),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        val liveDrawable = decodedDrawable
        if (liveDrawable != null) {
            AndroidView(
                factory = { ctx ->
                    ImageView(ctx).apply {
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        adjustViewBounds = false
                        setImageDrawable(liveDrawable)
                    }
                },
                update = { imageView ->
                    if (imageView.drawable !== liveDrawable) {
                        imageView.setImageDrawable(liveDrawable)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                        liveDrawable is AnimatedImageDrawable &&
                        !liveDrawable.isRunning
                    ) {
                        liveDrawable.start()
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
