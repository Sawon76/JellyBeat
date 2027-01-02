package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import com.example.ui.theme.SquircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbDownOffAlt
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.audio.AudioBandLevels
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.sin
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.example.R
import com.example.audio.PlaybackUiState
import com.example.data.local.PlaylistEntity
import com.example.data.remote.DownloadTaskState
import com.example.model.Track
import com.example.model.TrackLanguage
import com.example.model.TrackSource
import com.example.ui.theme.LocalShadeTokens
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private const val COOKIE_STEPS = 120

private fun buildCookieLut(lobes: Int, depthFraction: Float): FloatArray {
    val lut = FloatArray((COOKIE_STEPS + 1) * 2)
    for (i in 0..COOKIE_STEPS) {
        val angle = (2.0 * PI * i) / COOKIE_STEPS
        val mod = (1.0 - (depthFraction / 2.0) + (depthFraction / 2.0) * cos(lobes * angle)).toFloat()
        lut[i * 2] = mod * cos(angle).toFloat()
        lut[i * 2 + 1] = mod * sin(angle).toFloat()
    }
    return lut
}

private val DefaultExpressiveCookieShape: Shape = run {
    val lut = buildCookieLut(lobes = 10, depthFraction = 0.11f)
    GenericShape { size, _ ->
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val r = minOf(cx, cy)
        for (i in 0..COOKIE_STEPS) {
            val x = cx + r * lut[i * 2]
            val y = cy + r * lut[i * 2 + 1]
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
}

/**
 * Material 3 Expressive 10-lobe scalloped cookie/starburst shape used on the
 * floating Mini-Player Play/Pause button and the Now Playing hero Play/Pause button.
 * Uses a precomputed unit-circle LUT for zero trig allocations during layout/draw.
 */
fun ScallopedCookieShape(
    lobes: Int = 10,
    depthFraction: Float = 0.11f
): Shape {
    if (lobes == 10 && depthFraction == 0.11f) return DefaultExpressiveCookieShape
    val lut = buildCookieLut(lobes, depthFraction)
    return GenericShape { size, _ ->
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val r = minOf(cx, cy)
        for (i in 0..COOKIE_STEPS) {
            val x = cx + r * lut[i * 2]
            val y = cy + r * lut[i * 2 + 1]
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
}

/**
 * Tactile 0.95x press scale modifier (Apple DESIGN.md micro-interaction for pill CTAs & chips).
 * Animates scale smoothly on press using a GPU graphicsLayer with zero layout invalidations.
 */
fun Modifier.tactilePressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.95f
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 900f),
        label = "tactilePressScale"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Expressive scalloped Play/Pause button whose outer cookie shape slowly and smoothly rotates
 * on the GPU while music is playing (pausing cleanly at its current angle with zero snap-back),
 * while the Play/Pause icon inside remains completely stationary.
 */
@Composable
fun RotatingScallopedPlayButton(
    isPlaying: Boolean,
    isLoading: Boolean,
    containerColor: Color,
    contentColor: Color,
    buttonSize: Dp,
    iconSize: Dp,
    spinnerSize: Dp,
    spinnerStrokeWidth: Dp = 2.5.dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cookieShape = remember { ScallopedCookieShape(lobes = 10, depthFraction = 0.11f) }
    val rotation = remember { Animatable(0f) }
    val interactionSource = remember { MutableInteractionSource() }

    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            while (isActive) {
                val start = rotation.value % 360f
                rotation.snapTo(start)
                rotation.animateTo(
                    targetValue = start + 360f,
                    animationSpec = tween(durationMillis = 16_000, easing = LinearEasing)
                )
            }
        }
    }

    Box(
        modifier = modifier
            .size(buttonSize)
            .tactilePressScale(interactionSource)
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        // Rotating scalloped outer shape only (GPU graphicsLayer — 0 recompositions)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { rotationZ = rotation.value }
                .clip(cookieShape)
                .background(containerColor)
        )

        // Stationary Play / Pause icon (never rotates)
        if (isLoading) {
            CircularProgressIndicator(
                color = contentColor,
                strokeWidth = spinnerStrokeWidth,
                modifier = Modifier.size(spinnerSize)
            )
        } else {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = stringResource(
                    if (isPlaying) R.string.cd_pause else R.string.cd_play
                ),
                tint = contentColor,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

/**
 * Unified expressive top header bar matching the Home and Library reference screens:
 * bold title on the left + 4 crisp action icons on the right (History/Refresh, Stats, EQ, ringed Settings).
 */
@Composable
fun ExpressiveTopHeaderBar(
    title: String,
    subtitle: String? = null,
    eqEnabled: Boolean = false,
    onHistoryOrRefreshClick: (() -> Unit)? = null,
    onStatsClick: (() -> Unit)? = null,
    onListenIdentifyClick: (() -> Unit)? = null,
    onListenTogetherClick: (() -> Unit)? = null,
    isListenTogetherPaired: Boolean = false,
    isListenTogetherPartnerOnline: Boolean = false,
    onEqualizerClick: (() -> Unit)? = null,
    onSettingsClick: (() -> Unit)? = null,
    showSettingsUpdateBadge: Boolean = false,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    val pillBg = if (tokens.isDark) Color.White.copy(alpha = 0.075f) else tokens.bgRaised.copy(alpha = 0.90f)
    val pillBorder = if (tokens.isDark) Color.White.copy(alpha = 0.14f) else tokens.hairlineDefault
    val hasAnyAction = onHistoryOrRefreshClick != null ||
        onStatsClick != null ||
        onListenTogetherClick != null ||
        onListenIdentifyClick != null ||
        onEqualizerClick != null ||
        onSettingsClick != null

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val compact = maxWidth < 360.dp
        val sidePad = if (compact) 16.dp else 20.dp
        val btnSize = if (compact) 34.dp else 38.dp
        val iconSize = if (compact) 18.dp else 20.dp

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = sidePad, end = sidePad, top = 14.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = tokens.fgSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = title,
                    style = (if (compact) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineLarge)
                        .copy(fontWeight = FontWeight.Bold),
                    color = tokens.fgPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (hasAnyAction) {
                Surface(
                    shape = CircleShape,
                    color = pillBg,
                    border = BorderStroke(1.dp, pillBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = if (compact) 4.dp else 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (compact) 0.dp else 2.dp)
                    ) {
                        if (onHistoryOrRefreshClick != null) {
                            Box(
                                modifier = Modifier
                                    .size(btnSize)
                                    .clip(CircleShape)
                                    .clickable(onClick = onHistoryOrRefreshClick),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.History,
                                    contentDescription = "Refresh feed",
                                    tint = tokens.fgPrimary.copy(alpha = 0.88f),
                                    modifier = Modifier.size(iconSize)
                                )
                            }
                        }
                        if (onStatsClick != null) {
                            Box(
                                modifier = Modifier
                                    .size(btnSize)
                                    .clip(CircleShape)
                                    .clickable(onClick = onStatsClick),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Insights,
                                    contentDescription = "Listening Stats",
                                    tint = tokens.fgPrimary.copy(alpha = 0.88f),
                                    modifier = Modifier.size(iconSize)
                                )
                            }
                        }
                        if (onListenTogetherClick != null) {
                            Box(
                                modifier = Modifier
                                    .size(btnSize)
                                    .clip(CircleShape)
                                    .background(if (isListenTogetherPaired) tokens.accent.copy(alpha = 0.18f) else Color.Transparent)
                                    .clickable(onClick = onListenTogetherClick)
                                    .testTag("header_listen_together_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_listen_together),
                                    contentDescription = "Listen Together",
                                    tint = if (isListenTogetherPaired) tokens.accent else tokens.fgPrimary.copy(alpha = 0.90f),
                                    modifier = Modifier.size(iconSize)
                                )
                                if (isListenTogetherPaired) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(top = 5.dp, end = 5.dp)
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(if (isListenTogetherPartnerOnline) Color(0xFF38D46A) else tokens.accent)
                                            .border(1.5.dp, tokens.bgBase, CircleShape)
                                    )
                                }
                            }
                        }
                        if (onListenIdentifyClick != null) {
                            Box(
                                modifier = Modifier
                                    .size(btnSize)
                                    .clip(CircleShape)
                                    .clickable(onClick = onListenIdentifyClick)
                                    .testTag("header_listen_identify_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_music_identify),
                                    contentDescription = "Identify playing music",
                                    tint = tokens.fgPrimary.copy(alpha = 0.90f),
                                    modifier = Modifier.size(iconSize)
                                )
                            }
                        }
                        if (onEqualizerClick != null) {
                            Box(
                                modifier = Modifier
                                    .size(btnSize)
                                    .clip(CircleShape)
                                    .background(if (eqEnabled) tokens.accent.copy(alpha = 0.16f) else Color.Transparent)
                                    .clickable(onClick = onEqualizerClick)
                                    .testTag("home_eq_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = stringResource(R.string.cd_equalizer),
                                    tint = if (eqEnabled) tokens.accent else tokens.fgPrimary.copy(alpha = 0.90f),
                                    modifier = Modifier.size(iconSize)
                                )
                            }
                        }
                        if (onSettingsClick != null) {
                            Box(
                                modifier = Modifier
                                    .size(btnSize)
                                    .clip(CircleShape)
                                    .clickable(onClick = onSettingsClick)
                                    .testTag("header_settings_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = if (showSettingsUpdateBadge) {
                                        "${stringResource(R.string.nav_settings)}, update available"
                                    } else {
                                        stringResource(R.string.nav_settings)
                                    },
                                    tint = tokens.fgPrimary.copy(alpha = 0.90f),
                                    modifier = Modifier.size(iconSize)
                                )
                                if (showSettingsUpdateBadge) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(top = 5.dp, end = 5.dp)
                                            .size(8.dp)
                                            .background(Color(0xFFFF8A00), CircleShape)
                                            .border(1.5.dp, tokens.bgBase, CircleShape)
                                            .testTag("header_settings_update_dot")
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

fun formatTimeMs(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSec = ms / 1000L
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hours > 0) {
        String.format("%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format("%d:%02d", mins, secs)
    }
}

@Composable
fun ShadeArtwork(
    url: String,
    title: String,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
    cornerRadius: Dp = 10.dp,
    source: TrackSource = TrackSource.MUSIC_CATALOG
) {
    val tokens = LocalShadeTokens.current
    val shape = SquircleShape(cornerRadius)

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(tokens.bgElevated),
        contentAlignment = Alignment.Center
    ) {
        if (url.isNotBlank()) {
            val context = LocalContext.current
            val targetPx = with(LocalDensity.current) { size.roundToPx().coerceIn(96, 512) }
            val imageRequest = remember(url, targetPx) {
                ImageRequest.Builder(context)
                    .data(url)
                    .size(targetPx, targetPx)
                    .precision(Precision.INEXACT)
                    .allowHardware(true)
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = imageRequest,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            val icon = if (source == TrackSource.LOCAL_FILE) Icons.Rounded.GraphicEq else Icons.Rounded.Album
            Icon(
                imageVector = icon,
                contentDescription = stringResource(R.string.cd_album_art),
                tint = tokens.fgTertiary,
                modifier = Modifier.size(size * 0.44f)
            )
        }
    }
}

/**
 * Playlist collage banner:
 * - 0 songs: clean placeholder icon
 * - 1 song: single full cover
 * - 2 songs: 2 covers side-by-side
 * - 3 songs: 2x2 grid with 3 covers and 1 blank cell
 * - 4+ songs: 2x2 grid using the first 4 songs
 */
@Composable
fun PlaylistCoverBanner(
    tracks: List<Track>,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 16.dp,
    emptyIcon: androidx.compose.ui.graphics.vector.ImageVector = Icons.AutoMirrored.Rounded.PlaylistPlay
) {
    val tokens = LocalShadeTokens.current
    val shape = SquircleShape(cornerRadius)
    Box(
        modifier = modifier
            .clip(shape)
            .background(tokens.bgSunken),
        contentAlignment = Alignment.Center
    ) {
        when (tracks.size) {
            0 -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(tokens.bgOverlay),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = emptyIcon,
                        contentDescription = null,
                        tint = tokens.accent,
                        modifier = Modifier.size(44.dp)
                    )
                }
            }
            1 -> {
                PlaylistBannerTile(
                    track = tracks[0],
                    modifier = Modifier.fillMaxSize()
                )
            }
            2 -> {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    PlaylistBannerTile(
                        track = tracks[0],
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    PlaylistBannerTile(
                        track = tracks[1],
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
            }
            3 -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        PlaylistBannerTile(
                            track = tracks[0],
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        PlaylistBannerTile(
                            track = tracks[1],
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                    }
                    Row(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        PlaylistBannerTile(
                            track = tracks[2],
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(tokens.bgOverlay)
                        )
                    }
                }
            }
            else -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        PlaylistBannerTile(
                            track = tracks[0],
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        PlaylistBannerTile(
                            track = tracks[1],
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                    }
                    Row(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        PlaylistBannerTile(
                            track = tracks[2],
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        PlaylistBannerTile(
                            track = tracks[3],
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistBannerTile(
    track: Track,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    Box(
        modifier = modifier.background(tokens.bgElevated),
        contentAlignment = Alignment.Center
    ) {
        if (track.artworkUrl.isNotBlank()) {
            val context = LocalContext.current
            val imageRequest = remember(track.artworkUrl) {
                ImageRequest.Builder(context)
                    .data(track.artworkUrl)
                    .size(256, 256)
                    .precision(Precision.INEXACT)
                    .allowHardware(true)
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = imageRequest,
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = if (track.source == TrackSource.LOCAL_FILE) Icons.Rounded.GraphicEq else Icons.Rounded.Album,
                contentDescription = null,
                tint = tokens.fgTertiary,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
fun CodecBadge(
    text: String,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    Surface(
        modifier = modifier,
        shape = SquircleShape(6.dp),
        color = tokens.bgOverlay,
        border = BorderStroke(1.dp, tokens.hairlineDefault)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = tokens.fgSecondary,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
fun PlayingBarsIndicator(
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    if (!isPlaying) {
        Canvas(modifier = modifier.size(16.dp)) {
            val heights = listOf(0.3f, 0.55f, 0.35f)
            val barWidth = size.width / 5f
            val gap = barWidth * 0.65f
            val startX = (size.width - (barWidth * 3 + gap * 2)) / 2f
            heights.forEachIndexed { idx, h ->
                val bh = size.height * h
                drawRoundRect(
                    color = tokens.accent,
                    topLeft = Offset(startX + idx * (barWidth + gap), size.height - bh),
                    size = Size(barWidth, bh),
                    cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                )
            }
        }
        return
    }

    val transition = rememberInfiniteTransition(label = "eqBars")
    val p1 by transition.animateFloat(
        initialValue = 0.25f, targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(420, easing = LinearEasing), AnimRepeatMode.Reverse),
        label = "b1"
    )
    val p2 by transition.animateFloat(
        initialValue = 0.9f, targetValue = 0.2f,
        animationSpec = infiniteRepeatable(tween(340, easing = LinearEasing), AnimRepeatMode.Reverse),
        label = "b2"
    )
    val p3 by transition.animateFloat(
        initialValue = 0.4f, targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(510, easing = LinearEasing), AnimRepeatMode.Reverse),
        label = "b3"
    )

    Canvas(modifier = modifier.size(16.dp)) {
        val heights = listOf(p1, p2, p3)
        val barWidth = size.width / 5f
        val gap = barWidth * 0.65f
        val startX = (size.width - (barWidth * 3 + gap * 2)) / 2f
        heights.forEachIndexed { idx, h ->
            val bh = size.height * h
            drawRoundRect(
                color = tokens.accent,
                topLeft = Offset(startX + idx * (barWidth + gap), size.height - bh),
                size = Size(barWidth, bh),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

@Composable
fun TrackListRow(
    track: Track,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isLiked: Boolean,
    onClick: () -> Unit,
    onToggleLike: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
    isDownloaded: Boolean = false,
    downloadProgress: Float? = null,
    trailingExtra: (@Composable RowScope.() -> Unit)? = null
) {
    val tokens = LocalShadeTokens.current
    val isUnavailable = track.unavailableOnDevice
    val containerColor = if (isCurrent) tokens.accentTintSoft else Color.Transparent
    val contentAlpha = if (isUnavailable) 0.52f else 1f

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(SquircleShape(12.dp))
            .background(containerColor)
            .clickable(enabled = !isUnavailable, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(contentAlignment = Alignment.Center) {
            ShadeArtwork(
                url = track.artworkUrl,
                title = track.title,
                size = 50.dp,
                cornerRadius = 10.dp,
                source = track.source
            )
            if (isCurrent) {
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(SquircleShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center
                ) {
                    PlayingBarsIndicator(isPlaying = isPlaying)
                }
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleSmall,
                color = (if (isCurrent) tokens.accent else tokens.fgPrimary).copy(alpha = contentAlpha),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isUnavailable) {
                    Surface(
                        shape = SquircleShape(4.dp),
                        color = tokens.bgElevated
                    ) {
                        Text(
                            text = "Not on this device",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.fgTertiary,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                } else if (downloadProgress != null) {
                    CircularProgressIndicator(
                        progress = { downloadProgress.coerceIn(0.05f, 1f) },
                        color = tokens.accent,
                        trackColor = tokens.hairlineDefault,
                        strokeWidth = 1.8.dp,
                        modifier = Modifier.size(13.dp)
                    )
                } else if (isDownloaded) {
                    Icon(
                        imageVector = Icons.Rounded.DownloadDone,
                        contentDescription = "Available offline",
                        tint = tokens.accent,
                        modifier = Modifier.size(14.dp)
                    )
                }
                if (track.isExplicit) {
                    Surface(
                        shape = SquircleShape(4.dp),
                        color = tokens.bgElevated
                    ) {
                        Text(
                            text = "E",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.fgSecondary,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.fgSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (track.durationMs > 0L) {
                    Text(
                        text = "· ${formatTimeMs(track.durationMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.fgTertiary,
                        maxLines = 1
                    )
                }
            }
        }

        val actionSize = if (trailingExtra != null) 34.dp else 40.dp
        IconButton(
            onClick = onToggleLike,
            modifier = Modifier.size(actionSize).testTag("track_like_${track.id}")
        ) {
            Icon(
                imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                contentDescription = stringResource(R.string.cd_like),
                tint = if (isLiked) tokens.accent else tokens.fgTertiary,
                modifier = Modifier.size(19.dp)
            )
        }

        if (trailingExtra != null) {
            trailingExtra()
        }

        IconButton(
            onClick = onMoreClick,
            modifier = Modifier.size(actionSize).testTag("track_more_${track.id}")
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = stringResource(R.string.cd_more_options),
                tint = tokens.fgSecondary,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

@Composable
fun MiniPlayerBar(
    playback: PlaybackUiState,
    positionFlow: StateFlow<Long>,
    isLiked: Boolean,
    onOpenNowPlaying: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onToggleLike: () -> Unit,
    modifier: Modifier = Modifier,
    onSkipPrevious: (() -> Unit)? = null,
    onOpenQueue: (() -> Unit)? = null,
    isWideLayout: Boolean = false,
    isListenTogetherPaired: Boolean = false,
    isListenTogetherPartnerOnline: Boolean = false,
    listenTogetherPartnerName: String = "",
    isListenTogetherSyncPaused: Boolean = false,
    backdropState: LiquidGlassBackdropState? = null,
    spec: DockSpec = DockSpec.Default
) {
    val track = playback.currentTrack ?: return
    val tokens = LocalShadeTokens.current

    LiquidGlassFrostedCapsule(
        backdropState = backdropState,
        spec = spec,
        modifier = modifier
            .fillMaxWidth()
            .then(if (isWideLayout) Modifier.widthIn(max = 720.dp) else Modifier)
            .padding(
                start = if (isWideLayout) 20.dp else 14.dp,
                end = if (isWideLayout) 20.dp else 14.dp,
                top = 4.dp,
                bottom = 2.dp
            )
            .testTag("mini_player_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenNowPlaying)
                .padding(start = 8.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MiniPlayerCircularArtworkProgress(
                url = track.artworkUrl,
                title = track.title,
                source = track.source,
                positionFlow = positionFlow,
                durationMs = playback.durationMs
            )

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = tokens.fgPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isListenTogetherPaired) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isListenTogetherSyncPaused -> tokens.statusWarning
                                        isListenTogetherPartnerOnline -> Color(0xFF38D46A)
                                        else -> tokens.accent
                                    }
                                )
                        )
                    }
                    val partnerTag = listenTogetherPartnerName.ifBlank { "Partner" }
                    Text(
                        text = when {
                            isListenTogetherPaired && isListenTogetherSyncPaused -> "Sync Paused · ${track.artist}"
                            isListenTogetherPaired && isListenTogetherPartnerOnline -> "With $partnerTag · ${track.artist}"
                            isListenTogetherPaired -> "Listening Together · ${track.artist}"
                            else -> track.artist
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isListenTogetherPaired) tokens.accent else tokens.fgSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (onSkipPrevious != null) {
                IconButton(
                    onClick = onSkipPrevious,
                    modifier = Modifier.size(34.dp).testTag("mini_prev_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = stringResource(R.string.cd_previous),
                        tint = tokens.fgPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(Modifier.width(2.dp))

            RotatingScallopedPlayButton(
                isPlaying = playback.isPlaying,
                isLoading = playback.isBuffering || playback.isResolving,
                containerColor = tokens.accent,
                contentColor = tokens.onAccent,
                buttonSize = 46.dp,
                iconSize = 22.dp,
                spinnerSize = 18.dp,
                spinnerStrokeWidth = 2.dp,
                onClick = onTogglePlayPause,
                modifier = Modifier.testTag("mini_play_pause_button")
            )

            Spacer(Modifier.width(2.dp))

            IconButton(
                onClick = onSkipNext,
                modifier = Modifier.size(34.dp).testTag("mini_next_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = stringResource(R.string.cd_next),
                    tint = tokens.fgPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }

            if (onOpenQueue != null) {
                IconButton(
                    onClick = onOpenQueue,
                    modifier = Modifier.size(34.dp).testTag("mini_queue_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                        contentDescription = "Open queue",
                        tint = tokens.fgSecondary,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniPlayerCircularArtworkProgress(
    url: String,
    title: String,
    source: TrackSource,
    positionFlow: StateFlow<Long>,
    durationMs: Long
) {
    val tokens = LocalShadeTokens.current
    // Read positionState.value strictly inside the Canvas draw phase so 4Hz playback ticks
    // never trigger Composition or Layout — only a 0.1ms GPU arc draw!
    val positionState = positionFlow.collectAsStateWithLifecycle()

    Box(
        modifier = Modifier.size(50.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 2.4.dp.toPx()
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(
                color = tokens.hairlineStrong,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            val progress = if (durationMs > 0L) {
                (positionState.value.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            } else 0f
            if (progress > 0f) {
                drawArc(
                    color = tokens.accent,
                    startAngle = -90f,
                    sweepAngle = 360f * progress,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
        }
        ShadeArtwork(
            url = url,
            title = title,
            size = 42.dp,
            cornerRadius = 21.dp,
            source = source
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackOptionsSheet(
    track: Track,
    isLiked: Boolean,
    playlists: List<PlaylistEntity>,
    onDismiss: () -> Unit,
    onToggleLike: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onStartSimilarMix: () -> Unit,
    onAddToPlaylist: (PlaylistEntity) -> Unit,
    onCreatePlaylistAndAdd: (String) -> Unit,
    onBlockArtist: () -> Unit,
    isDownloaded: Boolean = false,
    downloadTask: DownloadTaskState? = null,
    onDownload: () -> Unit = {},
    onCancelDownload: () -> Unit = {},
    onRemoveDownload: () -> Unit = {},
    isPinnedInSmartDownloads: Boolean = false,
    onTogglePinSmart: (() -> Unit)? = null,
    onExcludeSmart: (() -> Unit)? = null,
    onNotInterested: (() -> Unit)? = null,
    isDisliked: Boolean = false,
    onDislikeTrack: (() -> Unit)? = null,
    eqEnabled: Boolean = false,
    onOpenEqualizer: (() -> Unit)? = null,
    onWhyThisSong: (() -> Unit)? = null,
    currentLanguage: TrackLanguage = track.language,
    onReportWrongLanguage: ((TrackLanguage) -> Unit)? = null
) {
    val tokens = LocalShadeTokens.current
    val forestPalette = LocalLargeScreenForestPalette.current
    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showPlaylistPicker by remember { mutableStateOf(false) }
    var showLanguagePicker by remember { mutableStateOf(false) }

    val effectiveAccent = forestPalette?.sageAccent ?: tokens.accent
    val titleColor = forestPalette?.titleText ?: tokens.fgPrimary
    val secondaryColor = forestPalette?.secondaryText ?: tokens.fgSecondary
    val artistColor = forestPalette?.artistGreen ?: tokens.fgSecondary
    val cardBg = forestPalette?.glassSurfaceElevated
        ?: if (tokens.isDark) Color.White.copy(alpha = 0.06f) else tokens.bgOverlay
    val cardBorder = forestPalette?.glassBorder
        ?: if (tokens.isDark) Color.White.copy(alpha = 0.12f) else tokens.hairlineDefault

    val optionsBody: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = if (forestPalette != null) 20.dp else 14.dp)
        ) {
            if (forestPalette == null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(bottom = 14.dp)
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(tokens.fgTertiary.copy(alpha = 0.36f))
                )
            }

            // Track header card
            Surface(
                shape = SquircleShape(20.dp),
                color = cardBg,
                border = BorderStroke(1.dp, cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ShadeArtwork(
                        url = track.artworkUrl,
                        title = track.title,
                        size = 54.dp,
                        cornerRadius = 13.dp,
                        source = track.source
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = if (forestPalette != null) FontFamily.Serif else MaterialTheme.typography.titleMedium.fontFamily,
                                fontWeight = if (forestPalette != null) FontWeight.Normal else FontWeight.SemiBold
                            ),
                            color = titleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = track.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = artistColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    val badge = if (track.bitrateKbps > 0) "${track.codecBadge} ${track.bitrateKbps}k" else track.codecBadge
                    CodecBadge(text = badge)
                    if (forestPalette != null) {
                        Spacer(Modifier.width(4.dp))
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close",
                                tint = secondaryColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            SheetActionItem(
                icon = if (isLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                label = if (isLiked) "Remove from Favorites" else "Save to Favorites",
                tint = if (isLiked) effectiveAccent else titleColor,
                highlighted = isLiked,
                onClick = { onToggleLike(); onDismiss() }
            )
            onDislikeTrack?.let { dislike ->
                SheetActionItem(
                    icon = if (isDisliked) Icons.Rounded.ThumbDown else Icons.Rounded.ThumbDownOffAlt,
                    label = if (isDisliked) "Disliked" else "Dislike",
                    tint = if (isDisliked) effectiveAccent else titleColor,
                    highlighted = isDisliked,
                    onClick = { dislike(); onDismiss() }
                )
            }
            onOpenEqualizer?.let { openEq ->
                SheetActionItem(
                    icon = Icons.Rounded.Equalizer,
                    label = if (eqEnabled) "Equalizer (On)" else "Equalizer",
                    tint = if (eqEnabled) effectiveAccent else titleColor,
                    highlighted = eqEnabled,
                    onClick = { onDismiss(); openEq() }
                )
            }
            onWhyThisSong?.let { openWhy ->
                SheetActionItem(
                    icon = Icons.Rounded.Insights,
                    label = "Why this song?",
                    tint = titleColor,
                    onClick = { onDismiss(); openWhy() }
                )
            }
            if (track.source == TrackSource.MUSIC_CATALOG) {
                when {
                    downloadTask != null -> {
                        val pct = (downloadTask.progress * 100f).toInt().coerceIn(0, 100)
                        SheetActionItem(
                            icon = Icons.Rounded.Close,
                            label = "Cancel download ($pct%)",
                            tint = tokens.statusWarning,
                            onClick = { onCancelDownload(); onDismiss() }
                        )
                    }
                    isDownloaded -> {
                        SheetActionItem(
                            icon = Icons.Rounded.DeleteOutline,
                            label = "Remove offline download",
                            tint = titleColor,
                            onClick = { onRemoveDownload(); onDismiss() }
                        )
                    }
                    else -> {
                        SheetActionItem(
                            icon = Icons.Rounded.Download,
                            label = "Download for offline",
                            tint = effectiveAccent,
                            highlighted = true,
                            onClick = { onDownload(); onDismiss() }
                        )
                    }
                }
            }
            SheetActionItem(
                icon = Icons.Rounded.QueuePlayNext,
                label = "Play next",
                tint = titleColor,
                onClick = { onPlayNext(); onDismiss() }
            )
            SheetActionItem(
                icon = Icons.AutoMirrored.Rounded.QueueMusic,
                label = "Add to queue",
                tint = titleColor,
                onClick = { onAddToQueue(); onDismiss() }
            )
            SheetActionItem(
                icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                label = "Add to playlist",
                tint = titleColor,
                onClick = { showPlaylistPicker = true }
            )
            if (track.source == TrackSource.MUSIC_CATALOG) {
                SheetActionItem(
                    icon = Icons.Rounded.AutoAwesome,
                    label = "Play similar mix",
                    tint = titleColor,
                    onClick = { onStartSimilarMix(); onDismiss() }
                )
                onTogglePinSmart?.let { togglePin ->
                    SheetActionItem(
                        icon = Icons.Rounded.PushPin,
                        label = if (isPinnedInSmartDownloads) "Unpin from Smart Downloads" else "Pin to Smart Downloads",
                        tint = if (isPinnedInSmartDownloads) effectiveAccent else titleColor,
                        highlighted = isPinnedInSmartDownloads,
                        onClick = { togglePin(); onDismiss() }
                    )
                }
                onExcludeSmart?.let { excludeSmart ->
                    SheetActionItem(
                        icon = Icons.Rounded.ThumbDown,
                        label = "Not interested (Smart Downloads)",
                        tint = secondaryColor,
                        onClick = { excludeSmart(); onDismiss() }
                    )
                }
                onNotInterested?.let { markNotInterested ->
                    SheetActionItem(
                        icon = Icons.Rounded.ThumbDown,
                        label = "Not interested",
                        tint = secondaryColor,
                        onClick = { markNotInterested(); onDismiss() }
                    )
                }
            }
            onReportWrongLanguage?.let {
                SheetActionItem(
                    icon = Icons.Rounded.Translate,
                    label = "Wrong language? (${currentLanguage.displayName})",
                    tint = titleColor,
                    onClick = { showLanguagePicker = true }
                )
            }
            Spacer(Modifier.height(4.dp))
            HorizontalDivider(color = cardBorder)
            Spacer(Modifier.height(4.dp))
            SheetActionItem(
                icon = Icons.Rounded.Block,
                label = "Block artist (${track.artist})",
                tint = tokens.statusError,
                onClick = { onBlockArtist(); onDismiss() }
            )
            Spacer(Modifier.height(if (forestPalette != null) 4.dp else 18.dp))
        }
    }

    if (forestPalette != null) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth(0.90f)
                    .heightIn(max = 620.dp),
                shape = SquircleShape(28.dp),
                color = forestPalette.bgTop,
                border = BorderStroke(1.dp, forestPalette.glassBorder),
                shadowElevation = 22.dp
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(forestPalette.bgTop, forestPalette.bgMid, forestPalette.bgBottom)
                            )
                        )
                ) {
                    optionsBody()
                }
            }
        }
    } else {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            containerColor = tokens.accentBackground.bgBottom,
            contentColor = tokens.fgPrimary,
            shape = SquircleShape(topStart = 28.dp, topEnd = 28.dp),
            dragHandle = null
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                tokens.accentBackground.bgTop,
                                tokens.accentBackground.bgMid,
                                tokens.accentBackground.bgBottom
                            )
                        )
                    )
            ) {
                optionsBody()
            }
        }
    }

    if (showLanguagePicker && onReportWrongLanguage != null) {
        WrongLanguageDialog(
            trackTitle = track.title,
            currentLanguage = currentLanguage,
            onDismiss = { showLanguagePicker = false },
            onSelectLanguage = { chosen ->
                onReportWrongLanguage(chosen)
                showLanguagePicker = false
                onDismiss()
            }
        )
    }

    if (showPlaylistPicker) {
        AddToPlaylistDialog(
            playlists = playlists,
            onDismiss = { showPlaylistPicker = false },
            onAddToPlaylist = { pl ->
                onAddToPlaylist(pl)
                showPlaylistPicker = false
                onDismiss()
            },
            onCreatePlaylistAndAdd = { name ->
                onCreatePlaylistAndAdd(name)
                showPlaylistPicker = false
                onDismiss()
            }
        )
    }
}

@Composable
fun AddToPlaylistDialog(
    playlists: List<PlaylistEntity>,
    onDismiss: () -> Unit,
    onAddToPlaylist: (PlaylistEntity) -> Unit,
    onCreatePlaylistAndAdd: (String) -> Unit
) {
    val tokens = LocalShadeTokens.current
    val forestPalette = LocalLargeScreenForestPalette.current
    var newPlaylistName by remember { mutableStateOf("") }

    val effectiveAccent = forestPalette?.sageAccent ?: tokens.accent
    val effectiveOnAccent = forestPalette?.onPlayButton ?: tokens.onAccent
    val titleColor = forestPalette?.titleText ?: tokens.fgPrimary
    val secondaryColor = forestPalette?.secondaryText ?: tokens.fgSecondary
    val itemBg = forestPalette?.glassSurfaceElevated
        ?: if (tokens.isDark) Color.White.copy(alpha = 0.06f) else tokens.bgOverlay
    val itemBorder = forestPalette?.glassBorder
        ?: if (tokens.isDark) Color.White.copy(alpha = 0.12f) else tokens.hairlineDefault
    val bgBrush = if (forestPalette != null) {
        Brush.verticalGradient(listOf(forestPalette.bgTop, forestPalette.bgMid, forestPalette.bgBottom))
    } else {
        Brush.verticalGradient(
            listOf(
                tokens.accentBackground.bgTop,
                tokens.accentBackground.bgMid,
                tokens.accentBackground.bgBottom
            )
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 440.dp)
                .fillMaxWidth(0.90f)
                .heightIn(max = 560.dp),
            shape = SquircleShape(28.dp),
            color = forestPalette?.bgTop ?: tokens.accentBackground.bgBottom,
            border = BorderStroke(1.dp, itemBorder),
            shadowElevation = 20.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(bgBrush)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                            contentDescription = null,
                            tint = effectiveAccent,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = "Add to playlist",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = if (forestPalette != null) FontFamily.Serif else MaterialTheme.typography.titleLarge.fontFamily,
                                fontWeight = if (forestPalette != null) FontWeight.Normal else FontWeight.Bold
                            ),
                            color = titleColor
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = secondaryColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                if (playlists.isEmpty()) {
                    Text(
                        text = "No playlists yet. Create one below:",
                        style = MaterialTheme.typography.bodySmall,
                        color = secondaryColor
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        playlists.forEach { pl ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(SquircleShape(14.dp))
                                    .clickable { onAddToPlaylist(pl) },
                                shape = SquircleShape(14.dp),
                                color = itemBg,
                                border = BorderStroke(1.dp, itemBorder)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                                        contentDescription = null,
                                        tint = effectiveAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = pl.name,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                                        color = titleColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    placeholder = { Text("New playlist name", color = secondaryColor) },
                    singleLine = true,
                    shape = SquircleShape(16.dp),
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = itemBg,
                        unfocusedContainerColor = itemBg,
                        focusedBorderColor = effectiveAccent,
                        unfocusedBorderColor = itemBorder,
                        focusedTextColor = titleColor,
                        unfocusedTextColor = titleColor,
                        cursorColor = effectiveAccent
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = secondaryColor)
                    }
                    androidx.compose.material3.Button(
                        onClick = {
                            if (newPlaylistName.isNotBlank()) {
                                onCreatePlaylistAndAdd(newPlaylistName.trim())
                            }
                        },
                        enabled = newPlaylistName.isNotBlank(),
                        shape = CircleShape,
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                            containerColor = effectiveAccent,
                            contentColor = effectiveOnAccent
                        )
                    ) {
                        Text("Create & Add", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun WrongLanguageDialog(
    trackTitle: String,
    currentLanguage: TrackLanguage,
    onDismiss: () -> Unit,
    onSelectLanguage: (TrackLanguage) -> Unit
) {
    val tokens = LocalShadeTokens.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = SquircleShape(24.dp),
            color = tokens.bgOverlay,
            tonalElevation = 0.dp,
            border = BorderStroke(1.dp, tokens.hairlineDefault),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Set song language",
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.fgPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = trackTitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.fgSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                TrackLanguage.selectableLanguages.forEach { lang ->
                    val selected = lang == currentLanguage
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(SquircleShape(12.dp))
                            .background(if (selected) tokens.accent.copy(alpha = 0.14f) else Color.Transparent)
                            .clickable { onSelectLanguage(lang) }
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = lang.displayName,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (selected) tokens.accent else tokens.fgPrimary,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Selected",
                                tint = tokens.accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = tokens.fgSecondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetActionItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = LocalShadeTokens.current.fgPrimary,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    val tokens = LocalShadeTokens.current
    val forestPalette = LocalLargeScreenForestPalette.current
    val badgeBg = when {
        highlighted -> forestPalette?.sageAccentSoft ?: tokens.accent.copy(alpha = 0.14f)
        forestPalette != null -> forestPalette.glassSurfaceElevated
        tokens.isDark -> Color.White.copy(alpha = 0.06f)
        else -> tokens.bgOverlay
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SquircleShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(SquircleShape(11.dp))
                .background(badgeBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = label, tint = tint, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.width(14.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
