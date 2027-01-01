package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.ArrivePlanResult
import com.example.audio.ArriveSourceKind
import com.example.data.local.PlaylistEntity
import com.example.model.Track
import com.example.ui.ArrivePreviewUiState
import com.example.ui.ArriveSessionUiState
import com.example.ui.theme.LocalShadeTokens
import com.example.ui.theme.SquircleShape
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

fun formatArriveCountdown(remainingSec: Long): String {
    val safe = remainingSec.coerceAtLeast(0L)
    val hrs = safe / 3600L
    val mins = (safe % 3600L) / 60L
    val secs = safe % 60L
    return if (hrs > 0L) {
        String.format(Locale.getDefault(), "%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format(Locale.getDefault(), "%d:%02d", mins, secs)
    }
}

private fun formatClockTime(epochMs: Long): String {
    val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
    return fmt.format(Date(epochMs))
}

/**
 * Live pill shown on the player while an "Arrive on the Last Note" session is active:
 * e.g. "Arriving in 12:40". Tapping opens [ArriveActiveControlSheet].
 */
@Composable
fun ArriveActivePill(
    state: ArriveSessionUiState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    val countdown = formatArriveCountdown(state.remainingSec)
    val label = if (state.isPaused) "Paused · Arriving in $countdown" else "Arriving in $countdown"

    Surface(
        modifier = modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = tokens.accent.copy(alpha = 0.20f),
        border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Flag,
                contentDescription = null,
                tint = tokens.accent,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = tokens.fgPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Bottom-anchored glass sheet container that never moves or rubber-bands when pulling down,
 * so vertical wheel swipes never shift or dismiss the page.
 */
@Composable
private fun FixedBottomSheetDialog(
    onDismiss: () -> Unit,
    fillScreenHeight: Boolean = false,
    content: @Composable () -> Unit
) {
    val tokens = LocalShadeTokens.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = true
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.52f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.BottomCenter
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (fillScreenHeight) Modifier.fillMaxHeight(0.94f) else Modifier)
                    .statusBarsPadding()
                    .padding(top = if (fillScreenHeight) 8.dp else 24.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                shape = SquircleShape(topStart = 28.dp, topEnd = 28.dp),
                color = tokens.accentBackground.bgBottom,
                contentColor = tokens.fgPrimary
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (fillScreenHeight) Modifier.fillMaxHeight() else Modifier)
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
                    content()
                }
            }
        }
    }
}

/**
 * Control sheet when tapping the active "Arriving in MM:SS" pill:
 * add/remove 5 minutes, delay arrival after a pause, or cancel.
 */
@Composable
fun ArriveActiveControlSheet(
    state: ArriveSessionUiState,
    onAdjustMinutes: (Int) -> Unit,
    onDelayForPause: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalShadeTokens.current
    val cardBorder = if (tokens.isDark) Color.White.copy(alpha = 0.12f) else tokens.hairlineDefault

    FixedBottomSheetDialog(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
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
                        imageVector = Icons.Rounded.Flag,
                        contentDescription = null,
                        tint = tokens.accent,
                        modifier = Modifier.size(22.dp)
                    )
                    Column {
                        Text(
                            text = "Arriving in ${formatArriveCountdown(state.remainingSec)}",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = tokens.fgPrimary
                        )
                        Text(
                            text = "Target end · ${formatClockTime(state.targetArrivalEpochMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.fgSecondary
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = tokens.fgSecondary
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { onAdjustMinutes(-5) },
                    modifier = Modifier.weight(1f),
                    shape = SquircleShape(14.dp),
                    border = BorderStroke(1.dp, cardBorder)
                ) {
                    Icon(Icons.Rounded.Remove, contentDescription = null, modifier = Modifier.size(16.dp), tint = tokens.fgPrimary)
                    Spacer(Modifier.width(4.dp))
                    Text("-5 min", color = tokens.fgPrimary, fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = { onAdjustMinutes(5) },
                    modifier = Modifier.weight(1f),
                    shape = SquircleShape(14.dp),
                    border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.55f))
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = tokens.accent)
                    Spacer(Modifier.width(4.dp))
                    Text("+5 min", color = tokens.accent, fontWeight = FontWeight.SemiBold)
                }
            }

            if (state.isPaused && state.pausedDurationSec >= 5L) {
                Button(
                    onClick = {
                        onDelayForPause()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = SquircleShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tokens.accent.copy(alpha = 0.20f),
                        contentColor = tokens.accent
                    )
                ) {
                    Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Delay arrival (+${formatArriveCountdown(state.pausedDurationSec)})",
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            TextButton(
                onClick = {
                    onCancel()
                    onDismiss()
                },
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Text("Cancel Arrive with Music", color = tokens.statusError, fontWeight = FontWeight.SemiBold)
            }

            Spacer(Modifier.height(6.dp))
        }
    }
}

/**
 * Setup & preview bottom sheet matching JellyBeat's accent-tinted glass sheet design
 * (same vertical gradient backdrop and glass cards as TrackOptionsSheet).
 *
 * - Fixed bottom-anchored sheet that never moves when pulling down.
 * - Single unified 24-hour Apple-style wheel picker (hours & minutes, no seconds, no title/mode tabs).
 * - Full left-half swipe zone for hours and full right-half swipe zone for minutes.
 * - Fixed-width tabular numbers so digits never shift left or right, with focused digit bold.
 * - 2-second settle debounce after timer movement before re-selecting songs.
 */
@Composable
fun ArriveSetupBottomSheet(
    playlists: List<PlaylistEntity>,
    previewState: ArrivePreviewUiState,
    sourceTracksProvider: (ArriveSourceKind, Long?) -> List<Track>,
    onRequestPreview: (targetDurationSec: Int, source: ArriveSourceKind, playlistId: Long?, finaleId: String?) -> Unit,
    onFillWithRelated: (targetDurationSec: Int, source: ArriveSourceKind, playlistId: Long?, finaleId: String?) -> Unit,
    onStart: (plan: ArrivePlanResult, targetArrivalEpochMs: Long, source: ArriveSourceKind, playlistId: Long?) -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalShadeTokens.current

    val cardBg = if (tokens.isDark) Color.White.copy(alpha = 0.06f) else tokens.bgOverlay
    val cardBorder = if (tokens.isDark) Color.White.copy(alpha = 0.12f) else tokens.hairlineDefault

    // Single unified 24h wheel timer (0..23 hours, 0..59 minutes; default 0h 30m)
    var durationHours by rememberSaveable { mutableIntStateOf(0) }
    var durationMinutes by rememberSaveable { mutableIntStateOf(30) }

    var isWheelScrolling by remember { mutableStateOf(false) }
    var isWaitingForSettle by remember { mutableStateOf(false) }
    var hasLoadedInitialPreview by remember { mutableStateOf(false) }

    var selectedSource by rememberSaveable { mutableStateOf(ArriveSourceKind.CURRENT_QUEUE) }
    var selectedPlaylistId by rememberSaveable { mutableStateOf(playlists.firstOrNull()?.id) }
    var selectedFinaleId by rememberSaveable { mutableStateOf<String?>(null) }
    var showFinalePicker by remember { mutableStateOf(false) }
    var shuffleNonce by remember { mutableIntStateOf(0) }

    fun computeTargetEpochAndSec(): Pair<Long, Int> {
        val nowMs = System.currentTimeMillis()
        val totalMins = (durationHours * 60 + durationMinutes).coerceAtLeast(1)
        val sec = totalMins * 60
        return (nowMs + sec * 1000L) to sec
    }

    val (_, targetDurationSec) = computeTargetEpochAndSec()
    val availableSourceTracks = remember(selectedSource, selectedPlaylistId, previewState.extraRelatedTracks) {
        (sourceTracksProvider(selectedSource, selectedPlaylistId) + previewState.extraRelatedTracks).distinctBy { it.id }
    }

    // Immediate update on initial open or when source, playlist, finale, or shuffle changes
    LaunchedEffect(selectedSource, selectedPlaylistId, selectedFinaleId, shuffleNonce) {
        isWaitingForSettle = false
        onRequestPreview(targetDurationSec, selectedSource, selectedPlaylistId, selectedFinaleId)
        hasLoadedInitialPreview = true
    }

    // Debounced 2-second update only after the timer wheel stops moving for 2 seconds
    LaunchedEffect(durationHours, durationMinutes, isWheelScrolling) {
        if (!hasLoadedInitialPreview) return@LaunchedEffect
        if (isWheelScrolling) {
            isWaitingForSettle = true
            return@LaunchedEffect
        }
        isWaitingForSettle = true
        delay(2_000L)
        isWaitingForSettle = false
        val (_, settledSec) = computeTargetEpochAndSec()
        onRequestPreview(settledSec, selectedSource, selectedPlaylistId, selectedFinaleId)
    }

    FixedBottomSheetDialog(onDismiss = onDismiss, fillScreenHeight = true) {
        val plan = previewState.plan
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
        ) {
            // Top bar: Shuffle + Start buttons alongside the top-right close (×) button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = { shuffleNonce++ },
                    enabled = (plan?.tracks?.size ?: 0) > 1,
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, cardBorder),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = tokens.fgPrimary
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Shuffle",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = tokens.fgPrimary,
                        maxLines = 1
                    )
                }

                Button(
                    onClick = {
                        val readyPlan = plan ?: return@Button
                        val (finalEpoch, _) = computeTargetEpochAndSec()
                        onStart(readyPlan, finalEpoch, selectedSource, selectedPlaylistId)
                        onDismiss()
                    },
                    enabled = (plan?.tracks?.isNotEmpty() == true) && !isWaitingForSettle,
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tokens.accent,
                        contentColor = tokens.onAccent
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Start",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                }

                Surface(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDismiss),
                    shape = CircleShape,
                    color = cardBg,
                    border = BorderStroke(1.dp, cardBorder)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = tokens.fgPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 38.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {

                // Unified Apple-style 24h wheel timer (full left half = hours, full right half = minutes)
                Apple24hWheelPicker(
                    hour = durationHours,
                    minute = durationMinutes,
                    onHourChange = { durationHours = it },
                    onMinuteChange = { durationMinutes = it },
                    onScrollingChanged = { isWheelScrolling = it }
                )

                // Music source chips
                Text(
                    text = "Music source",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = tokens.fgSecondary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ArriveSourceKind.entries.forEach { kind ->
                        ArriveChoiceChip(
                            label = kind.label,
                            selected = selectedSource == kind,
                            onClick = {
                                selectedSource = kind
                                selectedFinaleId = null
                                if (kind == ArriveSourceKind.PLAYLIST && selectedPlaylistId == null) {
                                    selectedPlaylistId = playlists.firstOrNull()?.id
                                }
                            }
                        )
                    }
                }

                if (selectedSource == ArriveSourceKind.PLAYLIST && playlists.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        playlists.forEach { pl ->
                            ArriveChoiceChip(
                                label = pl.name,
                                selected = selectedPlaylistId == pl.id,
                                onClick = {
                                    selectedPlaylistId = pl.id
                                    selectedFinaleId = null
                                }
                            )
                        }
                    }
                }

                // Optional Finale song selector
                val selectedFinaleTrack = availableSourceTracks.firstOrNull { it.id == selectedFinaleId }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(SquircleShape(18.dp))
                        .clickable { showFinalePicker = !showFinalePicker },
                    shape = SquircleShape(18.dp),
                    color = cardBg,
                    border = BorderStroke(1.dp, cardBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Finale song (plays last)",
                                style = MaterialTheme.typography.labelMedium,
                                color = tokens.fgSecondary
                            )
                            Text(
                                text = selectedFinaleTrack?.title ?: "Auto (most played)",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (selectedFinaleTrack != null) tokens.accent else tokens.fgPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = if (showFinalePicker) "Done" else "Choose",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = tokens.accent
                        )
                    }
                }

                if (showFinalePicker && availableSourceTracks.isNotEmpty()) {
                    Surface(
                        shape = SquircleShape(18.dp),
                        color = cardBg,
                        border = BorderStroke(1.dp, cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 170.dp)
                    ) {
                        LazyColumn(modifier = Modifier.fillMaxWidth()) {
                            item(key = "finale_auto") {
                                FinaleOptionRow(
                                    title = "Auto (most played)",
                                    subtitle = "Automatically puts your top song last",
                                    selected = selectedFinaleId == null,
                                    onClick = {
                                        selectedFinaleId = null
                                        showFinalePicker = false
                                    }
                                )
                            }
                            itemsIndexed(availableSourceTracks, key = { _, t -> "f_${t.id}" }) { _, t ->
                                FinaleOptionRow(
                                    title = t.title,
                                    subtitle = "${t.artist} · ${formatTimeMs(t.durationMs)}",
                                    selected = selectedFinaleId == t.id,
                                    onClick = {
                                        selectedFinaleId = t.id
                                        showFinalePicker = false
                                    }
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = cardBorder)

                // Preview summary + track list
                if (plan != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${plan.tracks.size} songs · ${formatArriveCountdown(plan.totalDurationSec.toLong())}",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = tokens.fgPrimary
                            )
                            val endLabel = "Arrives around ${formatClockTime(previewState.expectedEndEpochMs)}"
                            val fadeNote = if (plan.fadeOutLastSong) " · Last song fades out" else ""
                            Text(
                                text = endLabel + fadeNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.fgSecondary
                            )
                        }
                        if (isWaitingForSettle) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(13.dp),
                                    strokeWidth = 1.8.dp,
                                    color = tokens.accent
                                )
                                Text(
                                    text = "Matching…",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.accent
                                )
                            }
                        }
                    }

                    if (plan.isShortfall) {
                        Surface(
                            shape = SquircleShape(16.dp),
                            color = tokens.statusWarning.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, tokens.statusWarning.copy(alpha = 0.40f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Not enough songs (short by ${formatArriveCountdown(plan.shortfallSec.toLong())})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.fgPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                TextButton(
                                    enabled = !previewState.isFillingRelated,
                                    onClick = {
                                        onFillWithRelated(
                                            targetDurationSec,
                                            selectedSource,
                                            selectedPlaylistId,
                                            selectedFinaleId
                                        )
                                    }
                                ) {
                                    if (previewState.isFillingRelated) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = tokens.accent
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.AutoAwesome,
                                            contentDescription = null,
                                            tint = tokens.accent,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text("Fill related", color = tokens.accent, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }

                    if (plan.tracks.isNotEmpty()) {
                        Surface(
                            shape = SquircleShape(20.dp),
                            color = cardBg,
                            border = BorderStroke(1.dp, cardBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(vertical = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                itemsIndexed(plan.tracks, key = { idx, t -> "${idx}_${t.id}" }) { idx, track ->
                                    val isFinale = idx == plan.tracks.lastIndex
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${idx + 1}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = tokens.fgTertiary,
                                            modifier = Modifier.width(22.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = track.title,
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    fontWeight = if (isFinale) FontWeight.SemiBold else FontWeight.Normal
                                                ),
                                                color = if (isFinale) tokens.accent else tokens.fgPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = track.artist,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = tokens.fgSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (isFinale) {
                                            Surface(
                                                shape = CircleShape,
                                                color = tokens.accent.copy(alpha = 0.18f),
                                                modifier = Modifier.padding(end = 8.dp)
                                            ) {
                                                Text(
                                                    text = "Finale",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                    color = tokens.accent,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = formatTimeMs(track.durationMs),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = tokens.fgSecondary
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "No songs with known duration in this source. Choose another source or tap Fill related.",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.fgSecondary
                        )
                    }
                }
            }
        }
    }
}

/**
 * Apple-style 24-hour cylindrical wheel picker:
 * - Full left half is swipeable for Hours (0..23); full right half is swipeable for Minutes (0..59).
 * - Uses fixed-width tabular figures (`tnum`) and fixed label anchors so digits never shift left/right.
 * - Focused center number is bold.
 */
@Composable
private fun Apple24hWheelPicker(
    hour: Int,
    minute: Int,
    onHourChange: (Int) -> Unit,
    onMinuteChange: (Int) -> Unit,
    onScrollingChanged: (Boolean) -> Unit
) {
    val tokens = LocalShadeTokens.current
    val itemHeight = 44.dp
    val pickerHeight = itemHeight * 5
    val cardBg = if (tokens.isDark) Color.White.copy(alpha = 0.05f) else tokens.bgOverlay
    val cardBorder = if (tokens.isDark) Color.White.copy(alpha = 0.12f) else tokens.hairlineDefault
    val pillFill = if (tokens.isDark) Color.White.copy(alpha = 0.09f) else tokens.accent.copy(alpha = 0.14f)
    val pillBorder = tokens.accent.copy(alpha = 0.34f)

    var hourScrolling by remember { mutableStateOf(false) }
    var minuteScrolling by remember { mutableStateOf(false) }
    LaunchedEffect(hourScrolling, minuteScrolling) {
        onScrollingChanged(hourScrolling || minuteScrolling)
    }

    Surface(
        shape = SquircleShape(22.dp),
        color = cardBg,
        border = BorderStroke(1.dp, cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .height(pickerHeight)
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            // Center rounded highlight pill
            Surface(
                shape = CircleShape,
                color = pillFill,
                border = BorderStroke(1.dp, pillBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .height(itemHeight)
            ) {}

            // Full-half swipeable wheel columns (left half = hours, right half = minutes)
            Row(modifier = Modifier.fillMaxSize()) {
                // Left half: Hours (0..23)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center
                ) {
                    WheelColumn(
                        range = 0..23,
                        selectedValue = hour.coerceIn(0, 23),
                        itemHeight = itemHeight,
                        numberEndPadding = 52.dp,
                        onValueChange = onHourChange,
                        onScrollingChanged = { hourScrolling = it },
                        modifier = Modifier.fillMaxSize()
                    )
                    // Non-intercepting fixed-anchor unit label so touches pass straight to the wheel
                    Text(
                        text = if (hour == 1) "hour" else "hours",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp
                        ),
                        color = tokens.fgPrimary,
                        textAlign = TextAlign.Start,
                        modifier = Modifier
                            .padding(start = 58.dp)
                            .width(56.dp)
                    )
                }

                // Right half: Minutes (0..59)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center
                ) {
                    WheelColumn(
                        range = 0..59,
                        selectedValue = minute.coerceIn(0, 59),
                        itemHeight = itemHeight,
                        numberEndPadding = 44.dp,
                        onValueChange = onMinuteChange,
                        onScrollingChanged = { minuteScrolling = it },
                        modifier = Modifier.fillMaxSize()
                    )
                    Text(
                        text = "min",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp
                        ),
                        color = tokens.fgPrimary,
                        textAlign = TextAlign.Start,
                        modifier = Modifier
                            .padding(start = 52.dp)
                            .width(44.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun WheelColumn(
    range: IntRange,
    selectedValue: Int,
    itemHeight: Dp,
    numberEndPadding: Dp,
    onValueChange: (Int) -> Unit,
    onScrollingChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    val values = remember(range) { range.toList() }
    val initialIndex = (selectedValue - range.first).coerceIn(0, values.lastIndex)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)
    val flingBehavior = rememberSnapFlingBehavior(lazyListState = listState)
    val itemHeightPx = with(LocalDensity.current) { itemHeight.toPx() }.coerceAtLeast(1f)

    LaunchedEffect(listState.isScrollInProgress) {
        onScrollingChanged(listState.isScrollInProgress)
    }

    val centeredIndex by remember(listState, itemHeightPx, values.size) {
        derivedStateOf {
            val base = listState.firstVisibleItemIndex
            val offset = listState.firstVisibleItemScrollOffset
            val idx = if (offset > itemHeightPx / 2f) base + 1 else base
            idx.coerceIn(0, values.lastIndex)
        }
    }

    LaunchedEffect(centeredIndex) {
        val newVal = values[centeredIndex]
        if (newVal != selectedValue) {
            onValueChange(newVal)
        }
    }

    LazyColumn(
        state = listState,
        flingBehavior = flingBehavior,
        contentPadding = PaddingValues(vertical = itemHeight * 2),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        itemsIndexed(values, key = { _, v -> v }) { index, value ->
            val distance = abs(index - centeredIndex).toFloat()
            val signedDelta = (index - centeredIndex).toFloat().coerceIn(-2.5f, 2.5f)
            val isSelected = index == centeredIndex

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(itemHeight)
                    .padding(end = numberEndPadding)
                    .graphicsLayer {
                        val norm = (distance / 2.2f).coerceIn(0f, 1f)
                        alpha = (1f - norm * 0.78f).coerceIn(0.15f, 1f)
                        scaleY = (1f - norm * 0.22f).coerceIn(0.74f, 1f)
                        rotationX = signedDelta * -18f
                        cameraDistance = 14f * density
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = value.toString(),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = if (isSelected) 24.sp else 19.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        fontFeatureSettings = "tnum"
                    ),
                    color = if (isSelected) tokens.fgPrimary else tokens.fgSecondary,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(42.dp)
                )
            }
        }
    }
}

@Composable
private fun ArriveChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    val idleBg = if (tokens.isDark) Color.White.copy(alpha = 0.06f) else tokens.bgOverlay
    val idleBorder = if (tokens.isDark) Color.White.copy(alpha = 0.12f) else tokens.hairlineDefault
    Surface(
        modifier = modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = if (selected) tokens.accent.copy(alpha = 0.22f) else idleBg,
        border = BorderStroke(
            1.dp,
            if (selected) tokens.accent.copy(alpha = 0.55f) else idleBorder
        )
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (selected) tokens.accent else tokens.fgPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun FinaleOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val tokens = LocalShadeTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = if (selected) tokens.accent else tokens.fgTertiary,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                ),
                color = if (selected) tokens.accent else tokens.fgPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = tokens.fgSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = tokens.accent,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
