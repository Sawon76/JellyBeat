package com.example.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.widget.ImageView
import androidx.annotation.RawRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.audio.AudioBandLevels
import com.example.data.repository.FestiveCalendarEngine
import com.example.model.Track
import com.example.ui.theme.LocalShadeTokens
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Lock-free holder for global finger/scroll coordinates observed without consuming touch events.
 * Uses `@Volatile` fields instead of Compose snapshot state so 120Hz touch moves cause
 * ZERO recompositions anywhere in the app.
 */
class AvatarScrollGazeState {
    @Volatile var isScrolling: Boolean = false
    @Volatile var fingerX: Float = 0f
    @Volatile var fingerY: Float = 0f
}

/**
 * Lifecycle stage for the single persistent 3D jellyfish avatar.
 * Keeping one avatar instance mounted across all stages guarantees continuous,
 * uninterrupted animation and seamless GPU shrink-and-glide transitions.
 */
enum class JellyAvatarStage {
    /** Large (184.dp) and centered on the startup splash screen. */
    SPLASH,
    /** Medium (108.dp) gliding into the slot above the first-launch name input card. */
    NAME_ONBOARDING,
    /** Compact (52.dp) nestled in the header of the first-launch artist selection page. */
    ARTIST_ONBOARDING,
    /** Compact (74.dp) interactive, edge-snapping in-app floating companion. */
    COMPANION,
    /** Softly faded/scaled out (e.g. during full-screen Now Playing) without tearing down drawables. */
    HIDDEN
}

private enum class SongMood {
    CALM,
    ENERGETIC,
    DREAMY,
    DEFAULT_VIBE
}

private fun classifySongMood(track: Track?): SongMood {
    if (track == null) return SongMood.DEFAULT_VIBE
    val text = buildString {
        append(track.title)
        append(' ')
        append(track.artist)
        append(' ')
        append(track.album)
        append(' ')
        append(track.genre)
    }.lowercase(Locale.ROOT)

    val calmKeywords = listOf(
        "lofi", "lo-fi", "lo fi", "chill", "acoustic", "study", "ambient", "instrumental",
        "piano", "coffee", "rain", "sleep", "focus", "meditat", "calm", "unplugged",
        "rabindra", "ghazal", "jazz", "bossa", "relax", "peaceful"
    )
    val energeticKeywords = listOf(
        "rock", "metal", "punk", "hip hop", "hip-hop", "rap", "edm", "dance", "party",
        "workout", "gym", "remix", "phonk", "bhangra", "club", "trap", "drill", "bass boost",
        "upbeat", "anthem", "hard", "artcell", "warfaze", "fossils", "aurthohin", "nemesis",
        "linkin park", "metallica", "nirvana", "green day", "imagine dragons", "ac/dc",
        "badshah", "honey singh", "diljit", "karan aujla", "ap dhillon", "shubh"
    )
    val dreamyKeywords = listOf(
        "slowed", "reverb", "slow", "ballad", "sad", "melanchol", "romantic", "heartbreak",
        "lullaby", "midnight", "night", "dreamy", "dream", "ethereal", "sufi", "emotional",
        "nostalg", "lana del rey", "cigarettes after sex", "billie eilish", "arijit",
        "atif aslam", "tahsan", "arnob", "anupam roy", "shreya ghoshal", "soft"
    )

    if (calmKeywords.any { text.contains(it) }) return SongMood.CALM
    if (energeticKeywords.any { text.contains(it) }) return SongMood.ENERGETIC
    if (dreamyKeywords.any { text.contains(it) }) return SongMood.DREAMY
    return SongMood.DEFAULT_VIBE
}

private enum class JellyAvatarMood(
    @RawRes val rawRes: Int,
    val isOneShot: Boolean = false,
    val durationMs: Long = 0L
) {
    IDLE_BLINK(R.raw.avatar_idle_blink),
    PLAYING_VIBE(R.raw.avatar_playing_vibe),
    PLAYING_CALM(R.raw.avatar_playing_calm),
    PLAYING_ENERGETIC(R.raw.avatar_playing_energetic),
    PLAYING_DREAMY(R.raw.avatar_playing_dreamy),
    STATE_DROWSY(R.raw.avatar_state_drowsy),
    STATE_SLEEPING(R.raw.avatar_state_sleeping),
    STATE_PUZZLED(R.raw.avatar_state_puzzled),
    STATE_DOWNLOADING(R.raw.avatar_state_downloading),
    STATE_GAZE_BASE(R.raw.avatar_state_gaze_base),
    REACT_WINK(R.raw.avatar_react_wink, isOneShot = true, durationMs = 1_758L),
    REACT_SURPRISED(R.raw.avatar_react_surprised, isOneShot = true, durationMs = 1_463L),
    REACT_LAUGH(R.raw.avatar_react_laugh, isOneShot = true, durationMs = 1_350L),
    REACT_LOVE(R.raw.avatar_react_love, isOneShot = true, durationMs = 1_400L),
    REACT_STARRY(R.raw.avatar_react_starry, isOneShot = true, durationMs = 1_400L),
    REACT_COOL(R.raw.avatar_react_cool, isOneShot = true, durationMs = 1_400L),
    REACT_SHY(R.raw.avatar_react_shy, isOneShot = true, durationMs = 1_400L)
}

/** Base hue (degrees) of the pastel periwinkle jellyfish body in the source WebP clips. */
private const val BASE_JELLY_HUE_DEG = 225f

internal data class JellyTintProfile(
    val hueDegrees: Float,
    val saturation: Float,
    val glowColor: Color
)

/**
 * Computes the shortest hue rotation from the source periwinkle jellyfish (`225°`) to any
 * [accentColor] (e.g. Sage, Emerald, Volt, Coral, Ice, Magenta, or theme defaults), while
 * preserving luminance so the dark grey headphones remain neutral.
 */
internal fun tintProfileForAccent(accentColor: Color): JellyTintProfile {
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(accentColor.toArgb(), hsv)
    val targetHue = hsv[0]
    val targetSat = hsv[1]
    val deltaHue = ((targetHue - BASE_JELLY_HUE_DEG + 540f) % 360f) - 180f
    val satBoost = (1.05f + targetSat * 0.22f).coerceIn(1.05f, 1.28f)
    return JellyTintProfile(
        hueDegrees = deltaHue,
        saturation = satBoost,
        glowColor = accentColor
    )
}

/**
 * Builds a luminance-preserving hue rotation + saturation [ColorMatrix] so the pastel
 * jellyfish body shifts smoothly to Mint / Ocean / Violet / Berry while the low-saturation
 * dark grey headphones stay naturally neutral.
 */
internal fun buildHueSaturationColorFilter(hueDegrees: Float, saturation: Float): ColorMatrixColorFilter {
    val rad = hueDegrees * (PI / 180.0)
    val cosA = cos(rad).toFloat()
    val sinA = sin(rad).toFloat()

    val lumR = 0.213f
    val lumG = 0.715f
    val lumB = 0.072f

    val hueMatrix = ColorMatrix(
        floatArrayOf(
            lumR + cosA * (1f - lumR) + sinA * (-lumR),
            lumG + cosA * (-lumG) + sinA * (-lumG),
            lumB + cosA * (-lumB) + sinA * (1f - lumB),
            0f, 0f,

            lumR + cosA * (-lumR) + sinA * (0.143f),
            lumG + cosA * (1f - lumG) + sinA * (0.140f),
            lumB + cosA * (-lumB) + sinA * (-0.283f),
            0f, 0f,

            lumR + cosA * (-lumR) + sinA * (-(1f - lumR)),
            lumG + cosA * (-lumG) + sinA * (lumG),
            lumB + cosA * (1f - lumB) + sinA * (lumB),
            0f, 0f,

            0f, 0f, 0f, 1f, 0f
        )
    )

    val satMatrix = ColorMatrix().apply { setSaturation(saturation) }
    hueMatrix.postConcat(satMatrix)
    return ColorMatrixColorFilter(hueMatrix)
}

private const val AVATAR_PREFS_NAME = "jelly_companion_avatar_prefs"
private const val KEY_POS_X_FRAC = "pos_x_frac"
private const val KEY_POS_Y_FRAC = "pos_y_frac"

private val SPLASH_BASE_SIZE = 184.dp
private val ONBOARDING_TARGET_SIZE = 108.dp
private val ARTIST_ONBOARDING_TARGET_SIZE = 52.dp

/**
 * Single persistent 3D jellyfish avatar spanning Splash -> Name Onboarding -> In-App Companion.
 *
 * - Renders at a fixed [SPLASH_BASE_SIZE] (184.dp) inside a compact [avatarSize] (74.dp) hit box
 *   and GPU-scales cleanly per [stage] so it is razor-sharp on Splash and unobtrusive in-app.
 * - Pre-decodes `avatar_idle_blink` first on `Dispatchers.IO` so splash motion starts smoothly
 *   with zero main-thread stutter, then decodes the remaining expressions in the background.
 * - Uses continuous `withFrameNanos` phase integration so floating, sway, and blinking never
 *   pause, jump, or reset across stage transitions or playback changes.
 */
@Composable
fun FloatingJellyAvatar(
    isPlaying: Boolean,
    accentColor: Color = LocalShadeTokens.current.accent,
    modifier: Modifier = Modifier,
    currentTrack: Track? = null,
    isBuffering: Boolean = false,
    isDownloading: Boolean = false,
    sleepTimerRemainingSec: Int = 0,
    isSmartSleepFinishing: Boolean = false,
    scrollGazeState: AvatarScrollGazeState? = null,
    stage: JellyAvatarStage = JellyAvatarStage.COMPANION,
    onboardingSlotCenter: Offset? = null,
    artistSlotCenter: Offset? = null,
    avatarSize: Dp = 74.dp,
    readAudioBandLevels: (() -> AudioBandLevels)? = null
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val prefs = remember(context) {
        context.getSharedPreferences(AVATAR_PREFS_NAME, Context.MODE_PRIVATE)
    }

    // Load persisted normalized vertical-edge position (left=0f or right=1f)
    var savedXFrac by remember {
        val rawX = prefs.getFloat(KEY_POS_X_FRAC, 1f).coerceIn(0f, 1f)
        mutableFloatStateOf(if (rawX < 0.5f) 0f else 1f)
    }
    var savedYFrac by remember {
        mutableFloatStateOf(prefs.getFloat(KEY_POS_Y_FRAC, 0.76f).coerceIn(0f, 1f))
    }

    // Ultra-fast cold-start + low-RAM on-demand decoding strategy:
    // - At launch, decode ONLY IDLE_BLINK (1 clip) so startup CPU & RAM stay 100% free for Home.
    // - Never pre-decode all 15 clips at startup (which previously caused >140 MB native heap churn
    //   and GC pauses right while the user opened the app and scrolled Home).
    // - Decode any other mood strictly ON DEMAND when needed, keeping at most 4 drawables cached.
    val decodedDrawables = remember { mutableStateMapOf<JellyAvatarMood, Drawable>() }
    val lruOrder = remember { mutableListOf<JellyAvatarMood>() }
    var staticFallback by remember { mutableStateOf<Drawable?>(null) }

    suspend fun ensureDecoded(mood: JellyAvatarMood) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        if (decodedDrawables.containsKey(mood)) {
            lruOrder.remove(mood)
            lruOrder.add(mood)
            return
        }
        val drawable = withContext(Dispatchers.IO) {
            runCatching {
                val source = ImageDecoder.createSource(context.resources, mood.rawRes)
                ImageDecoder.decodeDrawable(source)
            }.getOrNull()
        }
        if (drawable is AnimatedImageDrawable) {
            drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
        }
        if (drawable != null) {
            decodedDrawables[mood] = drawable
            lruOrder.remove(mood)
            lruOrder.add(mood)
            // Keep memory footprint tiny (max 4 decoded animated drawables in RAM at once)
            while (lruOrder.size > 4) {
                val evict = lruOrder.firstOrNull { it != JellyAvatarMood.IDLE_BLINK && it != mood } ?: break
                lruOrder.remove(evict)
                val removed = decodedDrawables.remove(evict)
                if (removed is AnimatedImageDrawable) removed.stop()
            }
        }
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            ensureDecoded(JellyAvatarMood.IDLE_BLINK)
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    context.resources.openRawResource(R.raw.avatar_idle_static).use { stream ->
                        val bmp = BitmapFactory.decodeStream(stream)
                        if (bmp != null) {
                            withContext(Dispatchers.Main) {
                                staticFallback = BitmapDrawable(context.resources, bmp)
                            }
                        }
                    }
                }
            }
        }
    }

    val isCompanion = stage == JellyAvatarStage.COMPANION
    // Lazily pre-warm ONLY the lightweight gaze base long after Home finishes loading
    LaunchedEffect(isCompanion) {
        if (!isCompanion || Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return@LaunchedEffect
        delay(2_200L)
        ensureDecoded(JellyAvatarMood.STATE_GAZE_BASE)
    }

    DisposableEffect(Unit) {
        onDispose {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                decodedDrawables.values.forEach { d ->
                    if (d is AnimatedImageDrawable) d.stop()
                }
            }
        }
    }

    // Expression state machine (only reacts to music/taps in COMPANION stage)
    // Debounce `isPlaying == false` by 500ms so brief ExoPlayer buffering, seeking, or track-change
    // blips NEVER accidentally flash IDLE_BLINK (open eyes) while music is playing.
    var debouncedIsPlaying by remember { mutableStateOf(isPlaying) }
    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            debouncedIsPlaying = true
        } else {
            delay(500L)
            debouncedIsPlaying = false
        }
    }

    var activeReaction by remember { mutableStateOf<JellyAvatarMood?>(null) }
    var reactionNonce by remember { mutableIntStateOf(0) }
    var nextReactionIndex by remember { mutableIntStateOf(0) }

    LaunchedEffect(isCompanion) {
        if (!isCompanion) {
            activeReaction = null
        }
    }

    LaunchedEffect(reactionNonce) {
        val reaction = activeReaction
        if (reactionNonce > 0 && reaction != null) {
            delay(reaction.durationMs.coerceAtLeast(1_200L))
            activeReaction = null
        }
    }

    // Live offline observer so avatar shows puzzled face when device is offline
    var isOffline by remember { mutableStateOf(false) }
    DisposableEffect(context) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        fun checkOnline(): Boolean {
            if (cm == null) return true
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }
        isOffline = !checkOnline()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                isOffline = false
            }
            override fun onLost(network: Network) {
                isOffline = !checkOnline()
            }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                isOffline = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            }
        }
        runCatching { cm?.registerDefaultNetworkCallback(callback) }
        onDispose {
            runCatching { cm?.unregisterNetworkCallback(callback) }
        }
    }

    // Debounce buffering briefly (260ms) so fast seeks don't flicker the puzzled face
    var debouncedBuffering by remember { mutableStateOf(false) }
    LaunchedEffect(isBuffering) {
        if (isBuffering) {
            delay(260L)
            debouncedBuffering = true
        } else {
            debouncedBuffering = false
        }
    }

    // Gradual sleepiness (0f = awake, 1f = deeply asleep) as sleep timer counts down
    val isSleepTimerRunning = sleepTimerRemainingSec > 0 || isSmartSleepFinishing
    val sleepiness = when {
        isSmartSleepFinishing -> 1f
        sleepTimerRemainingSec > 0 -> (1f - (sleepTimerRemainingSec / 600f).coerceIn(0f, 1f)).coerceIn(0.25f, 1f)
        else -> 0f
    }

    // Classify current song into Calm (lo-fi), Energetic (rock/upbeat), Dreamy (slow), or Default Vibe
    val songMood = remember(currentTrack?.id, currentTrack?.title, currentTrack?.artist, currentTrack?.genre) {
        classifySongMood(currentTrack)
    }
    val playingMoodForSong = when (songMood) {
        SongMood.CALM -> JellyAvatarMood.PLAYING_CALM
        SongMood.ENERGETIC -> JellyAvatarMood.PLAYING_ENERGETIC
        SongMood.DREAMY -> JellyAvatarMood.PLAYING_DREAMY
        SongMood.DEFAULT_VIBE -> JellyAvatarMood.PLAYING_VIBE
    }

    // Live 3D scroll gaze & eye-tracking state (read only in withFrameNanos / graphicsLayer / Canvas)
    val gazeXState = remember { mutableFloatStateOf(0f) }
    val gazeYState = remember { mutableFloatStateOf(0f) }
    val gazeBlendState = remember { mutableFloatStateOf(0f) }
    var isGazeModeActive by remember { mutableStateOf(false) }

    val currentMood = if (!isCompanion) {
        JellyAvatarMood.IDLE_BLINK
    } else {
        when {
            activeReaction != null -> activeReaction!!
            isGazeModeActive && decodedDrawables.containsKey(JellyAvatarMood.STATE_GAZE_BASE) -> JellyAvatarMood.STATE_GAZE_BASE
            isDownloading -> JellyAvatarMood.STATE_DOWNLOADING
            debouncedBuffering || isOffline -> JellyAvatarMood.STATE_PUZZLED
            isSmartSleepFinishing || (sleepTimerRemainingSec in 1..120) -> JellyAvatarMood.STATE_SLEEPING
            sleepTimerRemainingSec > 120 -> JellyAvatarMood.STATE_DROWSY
            debouncedIsPlaying -> playingMoodForSong
            else -> JellyAvatarMood.IDLE_BLINK
        }
    }

    // Decode the currently active mood strictly on demand on Dispatchers.IO (zero startup tax!)
    LaunchedEffect(currentMood) {
        ensureDecoded(currentMood)
    }

    // Accent-matched dynamic hue rotation (reacts immediately whenever user changes Accent Color or Theme)
    val targetTint = remember(accentColor) { tintProfileForAccent(accentColor) }
    val animatedHue by animateFloatAsState(
        targetValue = targetTint.hueDegrees,
        animationSpec = tween(durationMillis = 380),
        label = "jellyHue"
    )
    val animatedSat by animateFloatAsState(
        targetValue = targetTint.saturation,
        animationSpec = tween(durationMillis = 380),
        label = "jellySat"
    )
    val colorFilter = remember(animatedHue, animatedSat) {
        buildHueSaturationColorFilter(animatedHue, animatedSat)
    }

    // Continuous phase integration driven by withFrameNanos (never pauses or jumps across stages or song moods!)
    val effectivePlaying = isCompanion && debouncedIsPlaying
    val playEnergyState = animateFloatAsState(
        targetValue = if (effectivePlaying) 1f else 0f,
        animationSpec = tween(durationMillis = 650),
        label = "jellyPlayEnergy"
    )
    // Smoothly blend float speed, sway, amplitude, and beat bounce per song mood & gradual sleepiness
    val baseFloatOmega = when {
        !effectivePlaying -> 1.75f
        songMood == SongMood.CALM -> 1.95f
        songMood == SongMood.ENERGETIC -> 3.25f
        songMood == SongMood.DREAMY -> 1.55f
        else -> 2.65f
    }
    val baseSwayOmega = when {
        !effectivePlaying -> 1.28f
        songMood == SongMood.CALM -> 1.38f
        songMood == SongMood.ENERGETIC -> 2.35f
        songMood == SongMood.DREAMY -> 1.15f
        else -> 1.90f
    }
    val baseAmpDp = when {
        !effectivePlaying -> 4.8f
        songMood == SongMood.CALM -> 5.6f
        songMood == SongMood.ENERGETIC -> 9.4f
        songMood == SongMood.DREAMY -> 7.2f
        else -> 8.2f
    }
    val baseBeatGain = when {
        !effectivePlaying -> 0f
        songMood == SongMood.CALM -> 0.032f
        songMood == SongMood.ENERGETIC -> 0.085f
        songMood == SongMood.DREAMY -> 0.028f
        else -> 0.055f
    }
    // Gradually slow floating & soften bounce as sleep timer winds down
    val targetFloatOmega = if (isSleepTimerRunning) baseFloatOmega * (1f - 0.52f * sleepiness) else baseFloatOmega
    val targetSwayOmega = if (isSleepTimerRunning) baseSwayOmega * (1f - 0.50f * sleepiness) else baseSwayOmega
    val targetAmpDp = if (isSleepTimerRunning) baseAmpDp * (1f - 0.42f * sleepiness) else baseAmpDp
    val targetBeatGain = if (isSleepTimerRunning) baseBeatGain * (1f - 0.80f * sleepiness) else baseBeatGain
    val floatOmegaState = animateFloatAsState(targetFloatOmega, tween(650), label = "jellyFloatOmega")
    val swayOmegaState = animateFloatAsState(targetSwayOmega, tween(650), label = "jellySwayOmega")
    val ampDpState = animateFloatAsState(targetAmpDp, tween(650), label = "jellyAmpDp")
    val beatGainState = animateFloatAsState(targetBeatGain, tween(650), label = "jellyBeatGain")

    val floatPhaseState = remember { mutableFloatStateOf(0f) }
    val swayPhaseState = remember { mutableFloatStateOf(0f) }
    val beatPulseState = remember { mutableFloatStateOf(0f) }
    val effectivePlayingLatest = remember { mutableStateOf(effectivePlaying) }
    effectivePlayingLatest.value = effectivePlaying
    val isCompanionLatest = remember { mutableStateOf(isCompanion) }
    isCompanionLatest.value = isCompanion
    val bandReaderLatest = remember { mutableStateOf(readAudioBandLevels) }
    bandReaderLatest.value = readAudioBandLevels
    val scrollGazeLatest = remember { mutableStateOf(scrollGazeState) }
    scrollGazeLatest.value = scrollGazeState
    val avatarCenterXRef = remember { mutableFloatStateOf(0f) }
    val avatarCenterYRef = remember { mutableFloatStateOf(0f) }
    val viewportWRef = remember { mutableFloatStateOf(1080f) }
    val viewportHRef = remember { mutableFloatStateOf(2200f) }
    val isDraggingGlobalRef = remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val twoPi = (2.0 * PI).toFloat()
        var lastNanos = 0L
        var smoothedBeat = 0f
        while (isActive) {
            withFrameNanos { frameNanos ->
                val dt = if (lastNanos == 0L) {
                    0f
                } else {
                    ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                }
                lastNanos = frameNanos

                floatPhaseState.floatValue = (floatPhaseState.floatValue + dt * floatOmegaState.value) % twoPi
                swayPhaseState.floatValue = (swayPhaseState.floatValue + dt * swayOmegaState.value) % twoPi

                val reader = bandReaderLatest.value
                val targetBeat = if (effectivePlayingLatest.value && reader != null) {
                    val levels = reader()
                    (levels.bass * 0.65f + levels.mid * 0.35f).coerceIn(0f, 1f)
                } else {
                    0f
                }
                val alpha = 1f - exp(-dt * 9f)
                smoothedBeat += (targetBeat - smoothedBeat) * alpha
                beatPulseState.floatValue = smoothedBeat

                // Smooth 3D scroll-gaze tracking & slow, silky return when scrolling stops
                val gazeSrc = scrollGazeLatest.value
                val activelyLooking = isCompanionLatest.value &&
                    !isDraggingGlobalRef.value &&
                    gazeSrc != null &&
                    gazeSrc.isScrolling

                val targetGx: Float
                val targetGy: Float
                val targetBlend: Float
                val followRate: Float
                if (activelyLooking && gazeSrc != null) {
                    val normW = (viewportWRef.floatValue * 0.42f).coerceAtLeast(180f)
                    val normH = (viewportHRef.floatValue * 0.36f).coerceAtLeast(240f)
                    targetGx = ((gazeSrc.fingerX - avatarCenterXRef.floatValue) / normW).coerceIn(-1f, 1f)
                    targetGy = ((gazeSrc.fingerY - avatarCenterYRef.floatValue) / normH).coerceIn(-1f, 1f)
                    targetBlend = 1f
                    followRate = 11.5f // Responsive liquid tracking while scrolling
                } else {
                    targetGx = 0f
                    targetGy = 0f
                    targetBlend = 0f
                    followRate = 2.8f // Slow, graceful return to resting position when scrolling stops
                }

                val k = 1f - exp(-dt * followRate)
                gazeXState.floatValue += (targetGx - gazeXState.floatValue) * k
                gazeYState.floatValue += (targetGy - gazeYState.floatValue) * k
                gazeBlendState.floatValue += (targetBlend - gazeBlendState.floatValue) * k

                // Hysteresis toggle for gaze-eye overlay so it never flickers at the boundary
                val b = gazeBlendState.floatValue
                if (!isGazeModeActive && b > 0.14f) {
                    isGazeModeActive = true
                } else if (isGazeModeActive && b < 0.04f) {
                    isGazeModeActive = false
                }
            }
        }
    }

    val statusTopPx = with(density) { WindowInsets.statusBars.asPaddingValues().calculateTopPadding().toPx() }
    val navBottomPx = with(density) { WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding().toPx() }
    val marginPx = with(density) { 8.dp.toPx() }
    val avatarSizePx = with(density) { avatarSize.toPx() }
    val oneDpPx = with(density) { 1.dp.toPx() }

    val companionScale = avatarSize.value / SPLASH_BASE_SIZE.value
    val onboardingScale = ONBOARDING_TARGET_SIZE.value / SPLASH_BASE_SIZE.value
    val artistOnboardingScale = ARTIST_ONBOARDING_TARGET_SIZE.value / SPLASH_BASE_SIZE.value

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val maxW = constraints.maxWidth.toFloat()
        val maxH = constraints.maxHeight.toFloat()
        viewportWRef.floatValue = maxW
        viewportHRef.floatValue = maxH

        val minX = marginPx
        val maxX = (maxW - avatarSizePx - marginPx).coerceAtLeast(minX)
        val minY = statusTopPx + marginPx
        val maxY = (maxH - navBottomPx - avatarSizePx - marginPx).coerceAtLeast(minY)

        fun companionTargetPos(): Offset {
            val x = (minX + (maxX - minX) * savedXFrac).coerceIn(minX, maxX)
            val y = (minY + (maxY - minY) * savedYFrac).coerceIn(minY, maxY)
            return Offset(x, y)
        }

        fun targetPosFor(targetStage: JellyAvatarStage): Offset = when (targetStage) {
            JellyAvatarStage.SPLASH -> Offset(
                x = (maxW - avatarSizePx) * 0.5f,
                y = (maxH - avatarSizePx) * 0.5f
            )
            JellyAvatarStage.NAME_ONBOARDING -> {
                val slot = onboardingSlotCenter
                if (slot != null && slot.y > 0f) {
                    Offset(slot.x - avatarSizePx * 0.5f, slot.y - avatarSizePx * 0.5f)
                } else {
                    Offset((maxW - avatarSizePx) * 0.5f, maxH * 0.25f - avatarSizePx * 0.5f)
                }
            }
            JellyAvatarStage.ARTIST_ONBOARDING -> {
                val slot = artistSlotCenter
                if (slot != null && slot.y > 0f) {
                    Offset(slot.x - avatarSizePx * 0.5f, slot.y - avatarSizePx * 0.5f)
                } else {
                    Offset(marginPx * 3f, statusTopPx + marginPx * 2.5f)
                }
            }
            JellyAvatarStage.COMPANION, JellyAvatarStage.HIDDEN -> companionTargetPos()
        }

        fun targetScaleFor(targetStage: JellyAvatarStage): Float = when (targetStage) {
            JellyAvatarStage.SPLASH -> 1.0f
            JellyAvatarStage.NAME_ONBOARDING -> onboardingScale
            JellyAvatarStage.ARTIST_ONBOARDING -> artistOnboardingScale
            JellyAvatarStage.COMPANION -> companionScale
            JellyAvatarStage.HIDDEN -> companionScale * 0.72f
        }

        fun targetAlphaFor(targetStage: JellyAvatarStage): Float = when (targetStage) {
            JellyAvatarStage.HIDDEN -> 0f
            else -> 1f
        }

        // Initialize directly at the initial stage's exact position & scale (zero jump on frame 0!)
        val initialPos = remember { targetPosFor(stage) }
        val posXState = remember { mutableFloatStateOf(initialPos.x) }
        val posYState = remember { mutableFloatStateOf(initialPos.y) }
        val stageScaleState = remember { mutableFloatStateOf(targetScaleFor(stage)) }
        val stageAlphaState = remember { mutableFloatStateOf(targetAlphaFor(stage)) }

        val tiltState = remember { mutableFloatStateOf(0f) }
        val squishXState = remember { mutableFloatStateOf(1f) }
        val squishYState = remember { mutableFloatStateOf(1f) }
        val floatWeightState = remember { mutableFloatStateOf(1f) }

        val activeAnimJobs = remember { mutableListOf<Job>() }
        fun cancelActiveAnims() {
            activeAnimJobs.forEach { it.cancel() }
            activeAnimJobs.clear()
        }

        val isDraggingRef = isDraggingGlobalRef
        val hasInitializedStage = remember { mutableStateOf(false) }
        val smoothGlideEasing = remember { CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f) }

        // Animate seamlessly whenever stage changes (Splash -> Name -> Artist -> Companion, or Splash -> Companion)
        LaunchedEffect(stage, onboardingSlotCenter, artistSlotCenter, maxW, maxH) {
            if (isDraggingRef.value) return@LaunchedEffect
            val targetPos = targetPosFor(stage)
            val targetScale = targetScaleFor(stage)
            val targetAlpha = targetAlphaFor(stage)

            if (!hasInitializedStage.value) {
                hasInitializedStage.value = true
                posXState.floatValue = targetPos.x
                posYState.floatValue = targetPos.y
                stageScaleState.floatValue = targetScale
                stageAlphaState.floatValue = targetAlpha
                return@LaunchedEffect
            }

            cancelActiveAnims()
            val glideDuration = when (stage) {
                JellyAvatarStage.HIDDEN -> 240
                JellyAvatarStage.NAME_ONBOARDING -> 700
                JellyAvatarStage.ARTIST_ONBOARDING -> 680
                JellyAvatarStage.COMPANION -> 760
                JellyAvatarStage.SPLASH -> 500
            }
            val posSpec = tween<Float>(durationMillis = glideDuration, easing = smoothGlideEasing)
            val scaleSpec = tween<Float>(durationMillis = glideDuration, easing = smoothGlideEasing)
            val alphaSpec = tween<Float>(durationMillis = if (stage == JellyAvatarStage.HIDDEN) 200 else 320)

            activeAnimJobs += launch {
                val a = Animatable(posXState.floatValue)
                a.animateTo(targetPos.x, posSpec) { posXState.floatValue = value }
            }
            activeAnimJobs += launch {
                val a = Animatable(posYState.floatValue)
                a.animateTo(targetPos.y, posSpec) { posYState.floatValue = value }
            }
            activeAnimJobs += launch {
                val a = Animatable(stageScaleState.floatValue)
                a.animateTo(targetScale, scaleSpec) { stageScaleState.floatValue = value }
            }
            activeAnimJobs += launch {
                val a = Animatable(stageAlphaState.floatValue)
                a.animateTo(targetAlpha, alphaSpec) { stageAlphaState.floatValue = value }
            }
            // Subtle jelly squish-stretch settle when gliding into a new stage
            if (stage == JellyAvatarStage.COMPANION ||
                stage == JellyAvatarStage.NAME_ONBOARDING ||
                stage == JellyAvatarStage.ARTIST_ONBOARDING
            ) {
                activeAnimJobs += launch {
                    val a = Animatable(0f)
                    a.animateTo(1f, tween(glideDuration, easing = smoothGlideEasing)) {
                        val stretch = sin(value * PI).toFloat() * 0.06f
                        squishXState.floatValue = 1f - stretch * 0.55f
                        squishYState.floatValue = 1f + stretch
                    }
                    squishXState.floatValue = 1f
                    squishYState.floatValue = 1f
                }
            }
        }

        val activeDrawable = decodedDrawables[currentMood]
            ?: (if (debouncedIsPlaying) decodedDrawables[JellyAvatarMood.PLAYING_VIBE] else null)
            ?: decodedDrawables[JellyAvatarMood.IDLE_BLINK]
            ?: staticFallback
        val activeFestivalId = remember { FestiveCalendarEngine.getActiveFestival()?.id }

        val companionPointerModifier = if (isCompanion) {
            Modifier.pointerInput(minX, maxX, minY, maxY) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    cancelActiveAnims()

                    var dragged = false
                    var totalDx = 0f
                    var totalDy = 0f
                    var smoothVx = 0f
                    var smoothSpeed = 0f

                    activeAnimJobs += scope.launch {
                        val a = Animatable(squishXState.floatValue)
                        a.animateTo(1.07f, tween(80)) { squishXState.floatValue = value }
                    }
                    activeAnimJobs += scope.launch {
                        val a = Animatable(squishYState.floatValue)
                        a.animateTo(0.93f, tween(80)) { squishYState.floatValue = value }
                    }

                    val pointerId = down.id
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == pointerId }
                            ?: event.changes.firstOrNull()
                            ?: break

                        if (!change.pressed) break

                        val delta = change.positionChange()
                        if (delta != Offset.Zero) {
                            totalDx += delta.x
                            totalDy += delta.y
                            if (!dragged && hypot(totalDx, totalDy) > touchSlop) {
                                dragged = true
                                isDraggingRef.value = true
                                cancelActiveAnims()
                                val currentFloatY = sin(floatPhaseState.floatValue) *
                                    (ampDpState.value * oneDpPx) *
                                    floatWeightState.floatValue
                                posYState.floatValue = (posYState.floatValue + currentFloatY).coerceIn(minY, maxY)
                                floatWeightState.floatValue = 0f
                            }
                            if (dragged) {
                                change.consume()
                                posXState.floatValue = (posXState.floatValue + delta.x).coerceIn(minX, maxX)
                                posYState.floatValue = (posYState.floatValue + delta.y).coerceIn(minY, maxY)

                                smoothVx += (delta.x - smoothVx) * 0.24f
                                val stepDist = hypot(delta.x, delta.y)
                                smoothSpeed += (stepDist - smoothSpeed) * 0.22f

                                tiltState.floatValue = (smoothVx * 0.85f).coerceIn(-15f, 15f)
                                val stretch = (smoothSpeed * 0.0045f).coerceIn(0f, 0.11f)
                                squishXState.floatValue = 1f - stretch * 0.45f
                                squishYState.floatValue = 1f + stretch
                            }
                        } else if (dragged) {
                            smoothVx *= 0.82f
                            smoothSpeed *= 0.82f
                            tiltState.floatValue = (smoothVx * 0.85f).coerceIn(-15f, 15f)
                            val stretch = (smoothSpeed * 0.0045f).coerceIn(0f, 0.11f)
                            squishXState.floatValue = 1f - stretch * 0.45f
                            squishYState.floatValue = 1f + stretch
                        }
                    }

                    if (dragged) {
                        isDraggingRef.value = false
                        cancelActiveAnims()

                        val centerX = posXState.floatValue + avatarSizePx * 0.5f
                        val snapRight = centerX >= maxW * 0.5f
                        val targetEdgeX = if (snapRight) maxX else minX
                        val fx = if (snapRight) 1f else 0f
                        val fy = if (maxY > minY) ((posYState.value - minY) / (maxY - minY)).coerceIn(0f, 1f) else 0.5f
                        savedXFrac = fx
                        savedYFrac = fy
                        prefs.edit()
                            .putFloat(KEY_POS_X_FRAC, fx)
                            .putFloat(KEY_POS_Y_FRAC, fy)
                            .apply()

                        val edgeSnapSpring = spring<Float>(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                        val jellySpring = spring<Float>(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessLow
                        )
                        activeAnimJobs += scope.launch {
                            val a = Animatable(posXState.floatValue)
                            a.animateTo(targetEdgeX, edgeSnapSpring) { posXState.floatValue = value }
                        }
                        activeAnimJobs += scope.launch {
                            val a = Animatable(tiltState.floatValue)
                            a.animateTo(0f, jellySpring) { tiltState.floatValue = value }
                        }
                        activeAnimJobs += scope.launch {
                            val a = Animatable(squishXState.floatValue)
                            a.animateTo(1f, jellySpring) { squishXState.floatValue = value }
                        }
                        activeAnimJobs += scope.launch {
                            val a = Animatable(squishYState.floatValue)
                            a.animateTo(1f, jellySpring) { squishYState.floatValue = value }
                        }
                        activeAnimJobs += scope.launch {
                            val a = Animatable(floatWeightState.floatValue)
                            a.animateTo(1f, tween(320)) { floatWeightState.floatValue = value }
                        }
                    } else {
                        cancelActiveAnims()
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val reactions = listOf(
                            JellyAvatarMood.REACT_WINK,
                            JellyAvatarMood.REACT_LAUGH,
                            JellyAvatarMood.REACT_LOVE,
                            JellyAvatarMood.REACT_SURPRISED,
                            JellyAvatarMood.REACT_STARRY,
                            JellyAvatarMood.REACT_COOL,
                            JellyAvatarMood.REACT_SHY
                        )
                        activeReaction = reactions[nextReactionIndex % reactions.size]
                        nextReactionIndex += 1
                        reactionNonce += 1

                        val popSpring = spring<Float>(
                            dampingRatio = 0.42f,
                            stiffness = 360f
                        )
                        activeAnimJobs += scope.launch {
                            val a = Animatable(1.22f)
                            squishXState.floatValue = 1.22f
                            a.animateTo(1f, popSpring) { squishXState.floatValue = value }
                        }
                        activeAnimJobs += scope.launch {
                            val a = Animatable(0.80f)
                            squishYState.floatValue = 0.80f
                            a.animateTo(1f, popSpring) { squishYState.floatValue = value }
                        }
                        activeAnimJobs += scope.launch {
                            val startTilt = if (nextReactionIndex % 2 == 0) 8f else -8f
                            val a = Animatable(startTilt)
                            tiltState.floatValue = startTilt
                            a.animateTo(0f, popSpring) { tiltState.floatValue = value }
                        }
                    }
                }
            }
        } else {
            Modifier
        }

        Box(
            modifier = Modifier
                .offset {
                    // Only posX/posY live in layout offset (changes ONLY on drag/stage transition);
                    // continuous 120Hz floatY lives strictly on GPU graphicsLayer.translationY -> ZERO layout passes!
                    val curX = posXState.floatValue
                    val curY = posYState.floatValue
                    avatarCenterXRef.floatValue = curX + avatarSizePx * 0.5f
                    avatarCenterYRef.floatValue = curY + avatarSizePx * 0.5f
                    IntOffset(
                        x = curX.roundToInt(),
                        y = curY.roundToInt()
                    )
                }
                .size(avatarSize)
                .then(companionPointerModifier)
                .semantics {
                    contentDescription = "JellyBeat companion avatar"
                    if (isCompanion) role = Role.Button
                }
                .testTag(if (stage == JellyAvatarStage.SPLASH || stage == JellyAvatarStage.NAME_ONBOARDING) "startup_mascot_animation" else "floating_jelly_companion"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .requiredSize(SPLASH_BASE_SIZE)
                    .graphicsLayer {
                        val energy = playEnergyState.value
                        val fw = floatWeightState.floatValue
                        val baseScale = stageScaleState.floatValue
                        val floatY = sin(floatPhaseState.floatValue) * (ampDpState.value * oneDpPx) * fw
                        val swayRot = sin(swayPhaseState.floatValue) * (3.0f + 3.2f * energy) * fw
                        val breatheWave = sin(floatPhaseState.floatValue - 0.8f) * (0.024f + 0.020f * energy) * fw
                        val beatBounce = beatPulseState.floatValue * beatGainState.value * fw
                        val gb = gazeBlendState.floatValue
                        val gx = gazeXState.floatValue
                        val gy = gazeYState.floatValue

                        cameraDistance = 12f * this.density
                        alpha = stageAlphaState.floatValue
                        translationY = floatY
                        scaleX = baseScale * (1f - breatheWave + beatBounce) * squishXState.floatValue
                        scaleY = baseScale * (1f + breatheWave - beatBounce * 0.65f) * squishYState.floatValue
                        rotationY = gx * 28f * gb
                        rotationX = -gy * 22f * gb
                        rotationZ = swayRot * (1f - 0.5f * gb) + tiltState.floatValue + (gx * gy * 5f * gb)
                    }
                    .drawBehind {
                        val energy = playEnergyState.value
                        val glowAlpha = (0.18f + 0.14f * energy + beatPulseState.floatValue * 0.10f) * stageAlphaState.floatValue
                        if (glowAlpha > 0.01f) {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        targetTint.glowColor.copy(alpha = glowAlpha),
                                        targetTint.glowColor.copy(alpha = glowAlpha * 0.30f),
                                        Color.Transparent
                                    ),
                                    center = Offset(size.width / 2f, size.height * 0.56f),
                                    radius = size.minDimension * 0.62f
                                ),
                                radius = size.minDimension * 0.62f,
                                center = Offset(size.width / 2f, size.height * 0.56f)
                            )
                        }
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
                                val previous = imageView.drawable
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                                    previous is AnimatedImageDrawable &&
                                    previous.isRunning
                                ) {
                                    previous.stop()
                                }
                                imageView.setImageDrawable(activeDrawable)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                                    activeDrawable is AnimatedImageDrawable
                                ) {
                                    activeDrawable.stop()
                                    activeDrawable.start()
                                }
                            } else if (!currentMood.isOneShot &&
                                Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                                activeDrawable is AnimatedImageDrawable &&
                                !activeDrawable.isRunning
                            ) {
                                activeDrawable.start()
                            }
                            if (imageView.colorFilter !== colorFilter) {
                                imageView.colorFilter = colorFilter
                                activeDrawable.colorFilter = colorFilter
                                imageView.invalidate()
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                // Live 120fps 3D eye-tracking overlay while user is scrolling (locked inside same 3D graphicsLayer)
                if (currentMood == JellyAvatarMood.STATE_GAZE_BASE) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        val gx = gazeXState.floatValue
                        val gy = gazeYState.floatValue
                        val eyeRadius = w * 0.060f
                        val shiftX = gx * w * 0.025f
                        val shiftY = gy * h * 0.021f

                        val centers = listOf(
                            Offset(w * 0.384f, h * 0.471f),
                            Offset(w * 0.656f, h * 0.463f)
                        )
                        centers.forEach { socket ->
                            // Subtle 3D socket rim + soft sclera so gaze direction reads crisply
                            drawCircle(
                                color = Color(0x361B2038),
                                radius = eyeRadius * 1.08f,
                                center = Offset(socket.x, socket.y + h * 0.004f)
                            )
                            drawCircle(
                                color = Color(0xFFF0F5FF),
                                radius = eyeRadius,
                                center = socket
                            )
                            // Moving dark glossy 3D iris/pupil tracking the finger
                            val irisCenter = Offset(socket.x + shiftX, socket.y + shiftY)
                            val irisRadius = eyeRadius * 0.78f
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(Color(0xFF33395A), Color(0xFF16192A)),
                                    center = Offset(irisCenter.x - irisRadius * 0.25f, irisCenter.y - irisRadius * 0.25f),
                                    radius = irisRadius * 1.25f
                                ),
                                radius = irisRadius,
                                center = irisCenter
                            )
                            // Primary glossy specular catchlight + tiny lower sparkle
                            drawCircle(
                                color = Color.White,
                                radius = irisRadius * 0.30f,
                                center = Offset(irisCenter.x - irisRadius * 0.30f, irisCenter.y - irisRadius * 0.32f)
                            )
                            drawCircle(
                                color = Color(0xBBDAE8FF),
                                radius = irisRadius * 0.14f,
                                center = Offset(irisCenter.x + irisRadius * 0.26f, irisCenter.y + irisRadius * 0.28f)
                            )
                        }
                    }
                }
                // Date-driven festive hat / cultural accessory locked to the exact same graphicsLayer
                FestiveAvatarAccessory(
                    festivalId = activeFestivalId,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}
