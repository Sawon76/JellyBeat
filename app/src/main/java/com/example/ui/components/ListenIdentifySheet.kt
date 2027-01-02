package com.example.ui.components

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.SquircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.model.Track
import com.example.recognition.LibraryTrackMatcher
import com.example.recognition.PcmMicRecorder
import com.example.recognition.RecognitionOutcome
import com.example.recognition.RecognitionResult
import com.example.recognition.ShazamUnofficialRecognizer
import com.example.recognition.SongRecognizer
import com.example.ui.theme.LocalShadeTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.sin
import kotlin.math.sqrt

private sealed class ListenStage {
    data object PermissionDenied : ListenStage()
    data class Listening(val remainingSec: Int, val retryingLonger: Boolean = false) : ListenStage()
    data object Identifying : ListenStage()
    data class Result(val result: RecognitionResult, val libraryMatch: Track?) : ListenStage()
    data class Error(val title: String, val detail: String, val isOffline: Boolean = false) : ListenStage()
}

/**
 * Modal bottom sheet for "Listen & Identify" (unofficial Shazam recognition).
 *
 * - Pauses JellyBeat playback on entry and restores it on close if it was playing.
 * - Captures 16 kHz mono PCM strictly in memory (early check at 5 s, retries up to 12 s).
 * - Matches JellyBeat's active Accent Color + accent-synced gradient backdrop with high contrast.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListenIdentifySheet(
    wasPlayingBeforeOpen: Boolean,
    libraryTracks: List<Track>,
    onPausePlaybackForMic: () -> Unit,
    onResumePlaybackAfterMic: () -> Unit,
    onPlayLibraryTrack: (Track) -> Unit,
    onSearchRecognizedTrack: (String) -> Unit,
    onDismiss: () -> Unit,
    recognizer: SongRecognizer = remember { ShazamUnofficialRecognizer() }
) {
    val context = LocalContext.current
    val tokens = LocalShadeTokens.current
    val forestPalette = LocalLargeScreenForestPalette.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val effectiveAccent = forestPalette?.sageAccent ?: tokens.accent
    val effectiveOnAccent = forestPalette?.onPlayButton ?: tokens.onAccent

    var stage by remember { mutableStateOf<ListenStage>(ListenStage.Listening(remainingSec = 12)) }
    var micAmplitude by remember { mutableFloatStateOf(0f) }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    var runTrigger by remember { mutableIntStateOf(0) }
    var userChoseLibraryTrack by remember { mutableStateOf(false) }

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            runTrigger++
        } else {
            stage = ListenStage.PermissionDenied
        }
    }

    // Pause JellyBeat playback immediately while listening so mic does not hear our own audio;
    // resume automatically on dismiss if it was playing and the user didn't start a matched track.
    DisposableEffect(Unit) {
        if (wasPlayingBeforeOpen) {
            onPausePlaybackForMic()
        }
        onDispose {
            activeJob?.cancel()
            if (wasPlayingBeforeOpen && !userChoseLibraryTrack) {
                onResumePlaybackAfterMic()
            }
        }
    }

    fun startRecognitionFlow() {
        activeJob?.cancel()
        if (!hasMicPermission) {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        if (!isNetworkAvailable(context)) {
            stage = ListenStage.Error(
                title = "No internet connection",
                detail = "Connect to Wi-Fi or mobile data and try again.",
                isOffline = true
            )
            return
        }

        stage = ListenStage.Listening(remainingSec = 12, retryingLonger = false)
        micAmplitude = 0f

        activeJob = scope.launch {
            try {
                var earlyOutcome: RecognitionOutcome? = null

                val fullPcm = PcmMicRecorder.recordWithEarlyCheckpoint(
                    maxDurationSec = 12,
                    earlyCheckpointSec = 5,
                    onLevel = { amp, elapsed ->
                        micAmplitude = amp
                        val rem = ceil(12f - elapsed).toInt().coerceIn(0, 12)
                        val cur = stage
                        if (cur is ListenStage.Listening) {
                            stage = cur.copy(remainingSec = rem)
                        }
                    },
                    shouldStopEarly = { pcm5s ->
                        // Try fast match at 5 seconds; if matched or fatal error, stop mic immediately
                        stage = ListenStage.Identifying
                        val outcome = recognizer.identifyDetailed(pcm5s)
                        when (outcome) {
                            is RecognitionOutcome.Match,
                            is RecognitionOutcome.NoInternet,
                            is RecognitionOutcome.RateLimited,
                            is RecognitionOutcome.ServiceUnavailable -> {
                                earlyOutcome = outcome
                                true
                            }
                            else -> {
                                // Continue listening up to 12 s for a stronger signature
                                stage = ListenStage.Listening(remainingSec = 7, retryingLonger = true)
                                false
                            }
                        }
                    }
                )

                val finalOutcome = earlyOutcome ?: run {
                    stage = ListenStage.Identifying
                    recognizer.identifyDetailed(fullPcm)
                }

                stage = when (finalOutcome) {
                    is RecognitionOutcome.Match -> {
                        val matchedLocal = LibraryTrackMatcher.findBestMatch(finalOutcome.result, libraryTracks)
                        ListenStage.Result(finalOutcome.result, matchedLocal)
                    }
                    is RecognitionOutcome.NoMatch -> ListenStage.Error(
                        title = "No match found",
                        detail = "Try again closer to the speaker."
                    )
                    is RecognitionOutcome.NoInternet -> ListenStage.Error(
                        title = "No internet connection",
                        detail = "Check your connection and try again.",
                        isOffline = true
                    )
                    is RecognitionOutcome.Timeout -> ListenStage.Error(
                        title = "Timed out",
                        detail = "Recognition took longer than 15 seconds. Please try again."
                    )
                    is RecognitionOutcome.RateLimited -> ListenStage.Error(
                        title = "Too many requests",
                        detail = "Shazam rate-limited requests (HTTP 429). Please wait ${finalOutcome.cooldownSec}s and try again."
                    )
                    is RecognitionOutcome.HttpError -> ListenStage.Error(
                        title = "Recognition failed",
                        detail = "Server returned an error (HTTP ${finalOutcome.code}). Please try again."
                    )
                    is RecognitionOutcome.ServiceUnavailable -> ListenStage.Error(
                        title = "Service unavailable",
                        detail = "Song recognition is temporarily unavailable."
                    )
                }
            } catch (_: CancellationException) {
                // Cancelled cleanly by user or sheet dismissal; mic already released in finally
            } catch (err: Exception) {
                stage = ListenStage.Error(
                    title = "Microphone error",
                    detail = err.message ?: "Could not access the microphone."
                )
            }
        }
    }

    LaunchedEffect(runTrigger) {
        if (hasMicPermission) {
            startRecognitionFlow()
        } else {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val contentBody: @Composable () -> Unit = {
        val accentWash = if (forestPalette != null) {
            Brush.verticalGradient(
                colors = listOf(
                    forestPalette.bgTop,
                    forestPalette.bgMid,
                    forestPalette.bgBottom
                )
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    tokens.accentBackground.bgTop,
                    tokens.accentBackground.bgMid,
                    tokens.accentBackground.bgBottom
                )
            )
        }

        val showBottomGlow = stage is ListenStage.Listening || stage is ListenStage.Identifying
        val isActivelyListening = stage is ListenStage.Listening

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(accentWash)
        ) {
            // Beat-reactive iridescent voice/music horizon glow along the bottom edge
            BottomVoiceAuroraGlow(
                amplitude = if (isActivelyListening) micAmplitude else 0f,
                isVisible = showBottomGlow,
                isListening = isActivelyListening,
                accent = effectiveAccent,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(115.dp)
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (forestPalette == null) Modifier.navigationBarsPadding() else Modifier)
                    .verticalScroll(rememberScrollState())
                    .padding(
                        start = 22.dp,
                        end = 22.dp,
                        top = if (forestPalette != null) 20.dp else 14.dp,
                        bottom = if (showBottomGlow) 56.dp else 14.dp
                    ),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
            if (forestPalette == null) {
                Box(
                    modifier = Modifier
                        .padding(bottom = 12.dp)
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(tokens.fgTertiary.copy(alpha = 0.36f))
                )
            }
            // Header row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = effectiveAccent,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Listen & Identify",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = if (forestPalette != null) FontFamily.Serif else MaterialTheme.typography.titleMedium.fontFamily,
                            fontWeight = if (forestPalette != null) FontWeight.Normal else FontWeight.Bold,
                            fontSize = if (forestPalette != null) 22.sp else MaterialTheme.typography.titleMedium.fontSize
                        ),
                        color = forestPalette?.titleText ?: tokens.fgPrimary
                    )
                }
                IconButton(
                    onClick = {
                        activeJob?.cancel()
                        onDismiss()
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = forestPalette?.secondaryText ?: tokens.fgSecondary
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            when (val current = stage) {
                is ListenStage.Listening -> {
                    ListeningPulseView(
                        amplitude = micAmplitude,
                        accent = effectiveAccent,
                        onAccent = effectiveOnAccent
                    )
                    Spacer(Modifier.height(20.dp))
                    Text(
                        text = if (current.retryingLonger) "Listening a little longer…" else "Listening…",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = tokens.fgPrimary
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Hold your phone near the music · ${current.remainingSec}s left",
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.fgSecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(22.dp))
                    OutlinedButton(
                        onClick = {
                            activeJob?.cancel()
                            onDismiss()
                        },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, tokens.hairlineStrong)
                    ) {
                        Text("Cancel", color = tokens.fgPrimary, fontWeight = FontWeight.SemiBold)
                    }
                }

                is ListenStage.Identifying -> {
                    Box(
                        modifier = Modifier.size(120.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(104.dp),
                            color = tokens.accent,
                            strokeWidth = 4.dp
                        )
                        Surface(
                            shape = CircleShape,
                            color = tokens.accent.copy(alpha = 0.18f),
                            modifier = Modifier.size(72.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    tint = tokens.accent,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                    Text(
                        text = "Identifying song…",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = tokens.fgPrimary
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Matching audio fingerprint",
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.fgSecondary
                    )
                    Spacer(Modifier.height(22.dp))
                    OutlinedButton(
                        onClick = {
                            activeJob?.cancel()
                            onDismiss()
                        },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, tokens.hairlineStrong)
                    ) {
                        Text("Cancel", color = tokens.fgPrimary, fontWeight = FontWeight.SemiBold)
                    }
                }

                is ListenStage.Result -> {
                    val res = current.result
                    Surface(
                        shape = SquircleShape(22.dp),
                        color = tokens.bgOverlay,
                        border = BorderStroke(1.dp, tokens.hairlineDefault),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(76.dp)
                                    .clip(SquircleShape(16.dp))
                                    .background(tokens.accent.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (!res.coverArtUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = res.coverArtUrl,
                                        contentDescription = res.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(76.dp)
                                            .clip(SquircleShape(16.dp))
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.MusicNote,
                                        contentDescription = null,
                                        tint = tokens.accent,
                                        modifier = Modifier.size(32.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = res.title,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = tokens.fgPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = res.artist,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = tokens.fgSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!res.album.isNullOrBlank()) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = res.album,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.fgTertiary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    // Side-by-side actions: Play from library + Try again
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = {
                                if (current.libraryMatch != null) {
                                    userChoseLibraryTrack = true
                                    onPlayLibraryTrack(current.libraryMatch)
                                } else {
                                    onSearchRecognizedTrack("${res.title} ${res.artist}")
                                }
                                onDismiss()
                            },
                            modifier = Modifier.weight(1.15f),
                            shape = CircleShape,
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tokens.accent,
                                contentColor = tokens.onAccent
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LibraryMusic,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (current.libraryMatch != null) "Play from library" else "Find in library",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = { startRecognitionFlow() },
                            modifier = Modifier.weight(0.85f),
                            shape = CircleShape,
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            border = BorderStroke(1.dp, tokens.hairlineStrong)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = tokens.fgPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Try again",
                                color = tokens.fgPrimary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                is ListenStage.PermissionDenied -> {
                    Surface(
                        shape = CircleShape,
                        color = tokens.statusWarning.copy(alpha = 0.16f),
                        modifier = Modifier.size(76.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.MicOff,
                                contentDescription = null,
                                tint = tokens.statusWarning,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "Microphone permission needed",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = tokens.fgPrimary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Allow JellyBeat to use the microphone only while you tap Listen. Audio is never saved.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.fgSecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(20.dp))
                    Button(
                        onClick = {
                            runCatching {
                                val intent = Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null)
                                )
                                context.startActivity(intent)
                            }
                        },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.accent,
                            contentColor = tokens.onAccent
                        )
                    ) {
                        Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Open App Settings", fontWeight = FontWeight.Bold)
                    }
                }

                is ListenStage.Error -> {
                    Surface(
                        shape = CircleShape,
                        color = tokens.bgOverlay,
                        modifier = Modifier.size(76.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (current.isOffline) Icons.Rounded.WifiOff else Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = tokens.accent,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = current.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = tokens.fgPrimary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = current.detail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.fgSecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(20.dp))
                    Button(
                        onClick = { startRecognitionFlow() },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = effectiveAccent,
                            contentColor = effectiveOnAccent
                        )
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Try again", fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            }
        }
    }

    if (forestPalette != null) {
        Dialog(
            onDismissRequest = {
                activeJob?.cancel()
                onDismiss()
            },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(max = 440.dp)
                    .fillMaxWidth(0.90f),
                shape = SquircleShape(28.dp),
                color = forestPalette.bgTop,
                border = BorderStroke(1.dp, forestPalette.glassBorder),
                shadowElevation = 20.dp
            ) {
                contentBody()
            }
        }
    } else {
        ModalBottomSheet(
            onDismissRequest = {
                activeJob?.cancel()
                onDismiss()
            },
            sheetState = sheetState,
            containerColor = tokens.accentBackground.bgBottom,
            contentColor = tokens.fgPrimary,
            shape = SquircleShape(topStart = 28.dp, topEnd = 28.dp),
            dragHandle = null
        ) {
            contentBody()
        }
    }
}

@Composable
private fun BottomVoiceAuroraGlow(
    amplitude: Float,
    isVisible: Boolean,
    isListening: Boolean,
    accent: Color,
    modifier: Modifier = Modifier
) {
    // Track adaptive noise floor + transient beat punch so even quiet/moderate room music
    // makes the horizon arc rise and fall visibly on every beat.
    var noiseFloor by remember { mutableFloatStateOf(0.08f) }
    var beatEnergy by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(amplitude, isListening) {
        if (!isListening) {
            beatEnergy = 0.16f
            return@LaunchedEffect
        }
        val perceptual = sqrt(amplitude.coerceIn(0f, 1f).toDouble()).toFloat()
        // Slow baseline adapts to ambient room volume; fast transient detects beats above floor
        noiseFloor += (perceptual - noiseFloor) * 0.08f
        val transient = ((perceptual - noiseFloor * 0.72f) * 2.4f).coerceIn(0f, 1f)
        beatEnergy = (perceptual * 0.55f + transient * 0.75f).coerceIn(0f, 1f)
    }

    val smoothBeat by animateFloatAsState(
        targetValue = if (isListening) beatEnergy else 0.18f,
        animationSpec = tween(durationMillis = 75, easing = FastOutSlowInEasing),
        label = "auroraBeat"
    )
    val visibilityAlpha by animateFloatAsState(
        targetValue = if (isVisible) 1f else 0f,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "auroraVisibility"
    )
    if (visibilityAlpha <= 0.01f) return

    val infinite = rememberInfiniteTransition(label = "auroraDrift")
    val driftPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5200, easing = androidx.compose.animation.core.LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "driftPhase"
    )
    val idleWave by infinite.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "auroraIdleWave"
    )

    val arcPath = remember { Path() }
    val domePath = remember { Path() }

    // Hardware-accelerated Gaussian blur melts the dome & horizon arc into a pure,
    // silky-smooth optical glow with zero sharp edges or concentric banding.
    Canvas(
        modifier = modifier.blur(
            radius = 18.dp,
            edgeTreatment = BlurredEdgeTreatment.Unbounded
        )
    ) {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas

        // Dynamic beat-driven vertical surge of the glowing horizon arc (kept compact)
        val beatLift = (smoothBeat * 0.36f + idleWave * 0.03f).coerceIn(-0.04f, 0.40f)
        val crestY = h * (0.68f - beatLift * 0.52f)
        val edgeY = h * 1.06f
        val sway = sin(driftPhase.toDouble()).toFloat() * w * 0.045f
        val sway2 = sin((driftPhase * 1.35f + 1.2f).toDouble()).toFloat() * w * 0.055f
        val alphaMul = visibilityAlpha * (0.76f + smoothBeat * 0.24f)

        // ---------------------------------------------------------------------
        // Layer 1: Upper diffused vertical aurora mist rising gently above the arc
        // ---------------------------------------------------------------------
        val mistCenterY = crestY + h * (0.12f - smoothBeat * 0.08f)
        val sideMistRadius = minOf(w * 0.34f, h * (1.05f + smoothBeat * 0.22f))
        val centerMistRadius = minOf(w * 0.34f, h * (1.08f + smoothBeat * 0.28f))

        // Left warm amber/gold mist
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFE09F3E).copy(alpha = (0.42f * alphaMul).coerceIn(0f, 0.75f)),
                    Color(0xFF9E5A3C).copy(alpha = (0.16f * alphaMul).coerceIn(0f, 0.45f)),
                    Color.Transparent
                ),
                center = Offset(w * 0.16f + sway, mistCenterY + h * 0.14f),
                radius = sideMistRadius
            ),
            radius = sideMistRadius,
            center = Offset(w * 0.16f + sway, mistCenterY + h * 0.14f),
            blendMode = BlendMode.Screen
        )

        // Center violet-magenta mist column
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFBA68C8).copy(alpha = (0.48f * alphaMul).coerceIn(0f, 0.80f)),
                    Color(0xFF8E44AD).copy(alpha = (0.20f * alphaMul).coerceIn(0f, 0.48f)),
                    Color.Transparent
                ),
                center = Offset(w * 0.50f + sway2, mistCenterY + h * 0.04f),
                radius = centerMistRadius
            ),
            radius = centerMistRadius,
            center = Offset(w * 0.50f + sway2, mistCenterY + h * 0.04f),
            blendMode = BlendMode.Screen
        )

        // Right cool teal-cyan mist
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF2EC4B6).copy(alpha = (0.40f * alphaMul).coerceIn(0f, 0.72f)),
                    accent.copy(alpha = (0.16f * alphaMul).coerceIn(0f, 0.42f)),
                    Color.Transparent
                ),
                center = Offset(w * 0.84f - sway, mistCenterY + h * 0.12f),
                radius = sideMistRadius
            ),
            radius = sideMistRadius,
            center = Offset(w * 0.84f - sway, mistCenterY + h * 0.12f),
            blendMode = BlendMode.Screen
        )

        // ---------------------------------------------------------------------
        // Layer 2: Softly blurred curved luminous horizon dome
        // ---------------------------------------------------------------------
        arcPath.reset()
        arcPath.moveTo(-w * 0.04f, edgeY)
        arcPath.cubicTo(
            w * 0.22f, crestY,
            w * 0.78f, crestY,
            w * 1.04f, edgeY
        )

        domePath.reset()
        domePath.addPath(arcPath)
        domePath.lineTo(w * 1.04f, h * 1.18f)
        domePath.lineTo(-w * 0.04f, h * 1.18f)
        domePath.close()

        val spectrumStops = arrayOf(
            0.00f to Color(0xFF4A2566).copy(alpha = 0.28f * alphaMul),
            0.16f to Color(0xFFFFB85C).copy(alpha = 0.68f * alphaMul),
            0.34f to Color(0xFFFFE5B4).copy(alpha = 0.72f * alphaMul),
            0.50f to Color(0xFF8BE2FF).copy(alpha = 0.82f * alphaMul),
            0.68f to Color(0xFF66E0D0).copy(alpha = 0.72f * alphaMul),
            0.86f to Color(0xFFFFC168).copy(alpha = 0.56f * alphaMul),
            1.00f to Color(0xFF3E2A5C).copy(alpha = 0.24f * alphaMul)
        )

        drawPath(
            path = domePath,
            brush = Brush.horizontalGradient(
                colorStops = spectrumStops,
                startX = 0f,
                endX = w
            ),
            blendMode = BlendMode.Screen
        )

        // Soft lavender-violet center glow at bottom edge
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFD08CFF).copy(alpha = (0.78f * alphaMul).coerceIn(0f, 0.95f)),
                    Color(0xFF9C6ADE).copy(alpha = (0.40f * alphaMul).coerceIn(0f, 0.68f)),
                    Color.Transparent
                ),
                center = Offset(w * 0.52f + sway * 0.5f, h * 0.98f),
                radius = w * (0.28f + smoothBeat * 0.10f)
            ),
            radius = w * (0.28f + smoothBeat * 0.10f),
            center = Offset(w * 0.52f + sway * 0.5f, h * 0.98f),
            blendMode = BlendMode.Screen
        )

        // ---------------------------------------------------------------------
        // Layer 3: Single smooth luminous crest ribbon (blurred seamlessly)
        // ---------------------------------------------------------------------
        val ribbonBrush = Brush.horizontalGradient(
            colorStops = arrayOf(
                0.04f to Color.Transparent,
                0.18f to Color(0xFFFFB85C).copy(alpha = (0.85f * alphaMul).coerceIn(0f, 0.98f)),
                0.36f to Color(0xFFFFF2D9).copy(alpha = (0.92f * alphaMul).coerceIn(0f, 1.0f)),
                0.50f to Color(0xFFE0F8FF).copy(alpha = (0.98f * alphaMul).coerceIn(0f, 1.0f)),
                0.66f to Color(0xFF88ECE0).copy(alpha = (0.88f * alphaMul).coerceIn(0f, 0.98f)),
                0.84f to Color(0xFFFFC56E).copy(alpha = (0.72f * alphaMul).coerceIn(0f, 0.92f)),
                0.96f to Color.Transparent
            ),
            startX = 0f,
            endX = w
        )

        drawPath(
            path = arcPath,
            brush = ribbonBrush,
            style = Stroke(width = 18.dp.toPx() * (1f + smoothBeat * 0.45f), cap = StrokeCap.Round),
            blendMode = BlendMode.Screen
        )
    }
}

@Composable
private fun ListeningPulseView(
    amplitude: Float,
    accent: Color,
    onAccent: Color
) {
    val infinite = rememberInfiniteTransition(label = "listenPulse")
    val ring1 by infinite.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.45f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring1"
    )
    val ring2 by infinite.animateFloat(
        initialValue = 0.70f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, delayMillis = 450, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring2"
    )
    val ampScale by animateFloatAsState(
        targetValue = 1f + (amplitude * 0.25f),
        animationSpec = tween(120),
        label = "ampScale"
    )

    Box(
        modifier = Modifier.size(144.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .scale(ring1)
                .clip(CircleShape)
                .background(accent.copy(alpha = (1.45f - ring1).coerceIn(0f, 0.35f)))
        )
        Box(
            modifier = Modifier
                .size(96.dp)
                .scale(ring2)
                .clip(CircleShape)
                .background(accent.copy(alpha = (1.25f - ring2).coerceIn(0f, 0.40f)))
        )
        Surface(
            shape = CircleShape,
            color = accent,
            modifier = Modifier
                .size(80.dp)
                .scale(ampScale)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = "Listening",
                    tint = onAccent,
                    modifier = Modifier.size(36.dp)
                )
            }
        }
    }
}

private fun isNetworkAvailable(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}
