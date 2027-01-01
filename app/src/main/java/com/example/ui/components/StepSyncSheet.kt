package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.audio.StepSyncUiState
import com.example.data.local.PlaylistEntity
import com.example.ui.theme.LocalShadeTokens
import com.example.ui.theme.SquircleShape
import kotlin.math.roundToInt

/**
 * Live status pill shown on the player while Step Sync is active, e.g. "112 steps/min · 114 BPM".
 */
@Composable
fun StepSyncStatusPill(
    state: StepSyncUiState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    val pacePart = when {
        state.isWalking && state.currentStepsPerMin != null -> "${state.currentStepsPerMin} steps/min"
        state.targetStepsPerMin != null -> "Waiting · target ${state.targetStepsPerMin}"
        else -> "Waiting for steps"
    }
    val bpmPart = when {
        state.currentSongBpm != null -> "${state.currentSongBpm} BPM"
        state.isAnalyzingCurrentSong -> "Scanning BPM…"
        else -> "— BPM"
    }
    val nudgePct = ((state.appliedSpeedRatio - 1.0f) * 100f).roundToInt()
    val label = buildString {
        append(pacePart)
        append(" · ")
        append(bpmPart)
        if (state.speedNudgeEnabled && nudgePct != 0) {
            append(if (nudgePct > 0) " (+$nudgePct%)" else " ($nudgePct%)")
        }
    }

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
                imageVector = Icons.AutoMirrored.Rounded.DirectionsWalk,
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
            Icon(
                imageVector = Icons.Rounded.Tune,
                contentDescription = "Step Sync options",
                tint = tokens.fgSecondary,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

/**
 * Dismissible notice banner shown when Step Sync could not be enabled (e.g. permission denied).
 */
@Composable
fun StepSyncNoticeBanner(
    message: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = SquircleShape(14.dp),
        color = tokens.bgOverlay.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, tokens.hairlineDefault)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = tokens.fgPrimary,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Dismiss",
                tint = tokens.fgSecondary,
                modifier = Modifier
                    .size(18.dp)
                    .clickable(onClick = onDismiss)
            )
        }
    }
}

/**
 * First-use rationale dialog explaining why Step Sync requests ACTIVITY_RECOGNITION (Android 10+).
 */
@Composable
fun StepSyncPermissionRationaleDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalShadeTokens.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.bgRaised,
        titleContentColor = tokens.fgPrimary,
        textContentColor = tokens.fgSecondary,
        title = {
            Text(
                text = "Allow Physical Activity?",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
            )
        },
        text = {
            Text(
                text = "Step Sync reads your phone's step sensor to match upcoming songs to your walking or running pace. All pace and tempo analysis stays on your phone, and the sensor turns off whenever Step Sync is off.",
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Continue", color = tokens.accent, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Not now", color = tokens.fgSecondary)
            }
        }
    )
}

/**
 * Bottom sheet for Step Sync options: ±4% pitch-locked speed nudge & optional playlist source.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StepSyncOptionsSheet(
    state: StepSyncUiState,
    playlists: List<PlaylistEntity>,
    onToggleSpeedNudge: (Boolean) -> Unit,
    onSelectPlaylist: (Long?, String?) -> Unit,
    onTurnOff: () -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalShadeTokens.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = SquircleShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = tokens.accentBackground.bgBottom,
        contentColor = tokens.fgPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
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
                        imageVector = Icons.AutoMirrored.Rounded.DirectionsWalk,
                        contentDescription = null,
                        tint = tokens.accent,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Step Sync",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = tokens.fgPrimary
                    )
                }
                TextButton(
                    onClick = {
                        onTurnOff()
                        onDismiss()
                    }
                ) {
                    Text("Turn Off", color = tokens.statusError, fontWeight = FontWeight.SemiBold)
                }
            }

            // Optional ±4% pitch-locked speed nudge toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Nudge playback speed (±4%)",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = tokens.fgPrimary
                    )
                    Text(
                        text = "Subtly match song tempo to your steps without changing pitch",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.fgSecondary
                    )
                }
                LiquidGlassToggle(
                    checked = state.speedNudgeEnabled,
                    onCheckedChange = onToggleSpeedNudge
                )
            }

            HorizontalDivider(thickness = 1.dp, color = tokens.hairlineSubtle)

            Text(
                text = "Next song source",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = tokens.fgSecondary
            )

            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item(key = "source_current_queue") {
                    StepSyncSourceRow(
                        label = "Current queue",
                        selected = state.selectedPlaylistId == null,
                        onClick = { onSelectPlaylist(null, null) }
                    )
                }
                items(playlists, key = { it.id }) { pl ->
                    StepSyncSourceRow(
                        label = pl.name,
                        selected = state.selectedPlaylistId == pl.id,
                        onClick = { onSelectPlaylist(pl.id, pl.name) }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun StepSyncSourceRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val tokens = LocalShadeTokens.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SquircleShape(14.dp))
            .clickable(onClick = onClick),
        shape = SquircleShape(14.dp),
        color = if (selected) tokens.accent.copy(alpha = 0.16f) else tokens.bgRaised,
        border = BorderStroke(
            1.dp,
            if (selected) tokens.accent.copy(alpha = 0.45f) else tokens.hairlineSubtle
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                ),
                color = if (selected) tokens.accent else tokens.fgPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = tokens.accent,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
