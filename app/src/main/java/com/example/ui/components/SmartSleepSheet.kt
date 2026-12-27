package com.example.ui.components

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.PlaybackUiState
import com.example.audio.SmartSleepRules
import com.example.ui.theme.LocalShadeTokens
import com.example.ui.theme.SquircleShape

/**
 * **Smart Sleep** bottom sheet.
 *
 * Matches the accent-washed sheet design of [ListenIdentifySheet], with the horizontal
 * [LiquidGlassHorizontalSlider] across `10..100` minutes snapping every `5` minutes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartSleepSheet(
    playback: PlaybackUiState,
    defaultMinutes: Int,
    onStartOrUpdate: (Int) -> Unit,
    onTurnOff: () -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalShadeTokens.current
    val haptics = LocalHapticFeedback.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedMinutes by remember {
        mutableIntStateOf(SmartSleepRules.snapMinutes(defaultMinutes.toFloat()))
    }

    val isActive = playback.smartSleepActive
    val isFinishing = playback.smartSleepFinishingLastSong

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = tokens.accentBackground.bgBottom,
        contentColor = tokens.fgPrimary,
        shape = SquircleShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = null
    ) {
        val accentWash = Brush.verticalGradient(
            colors = listOf(
                tokens.accentBackground.bgTop,
                tokens.accentBackground.bgMid,
                tokens.accentBackground.bgBottom
            )
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(accentWash)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .padding(bottom = 12.dp)
                    .width(38.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(tokens.fgTertiary.copy(alpha = 0.36f))
            )

            // Header row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Bedtime,
                        contentDescription = "Sleep",
                        tint = tokens.accent,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Sleep",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = tokens.fgPrimary
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = tokens.fgSecondary
                    )
                }
            }

            // Live status badge while active
            if (isActive) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = CircleShape,
                    color = tokens.accent.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.32f))
                ) {
                    Text(
                        text = if (isFinishing) {
                            "Finishing last song"
                        } else {
                            "Time remaining: ${SmartSleepRules.formatRemaining(playback.sleepTimerRemainingSec)}"
                        },
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = tokens.accent,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            // Large selected duration readout
            Text(
                text = "$selectedMinutes min",
                style = MaterialTheme.typography.displaySmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 38.sp
                ),
                color = tokens.fgPrimary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Finishes the current song at full volume, then stops",
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.fgSecondary,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(20.dp))

            // Equalizer's LiquidGlassHorizontalSlider
            LiquidGlassHorizontalSlider(
                value = selectedMinutes.toFloat(),
                onValueChange = { raw ->
                    val snapped = SmartSleepRules.snapMinutes(raw)
                    if (snapped != selectedMinutes) {
                        selectedMinutes = snapped
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                },
                valueRange = SmartSleepRules.MIN_MINUTES.toFloat()..SmartSleepRules.MAX_MINUTES.toFloat(),
                activeTrackColor = tokens.accent,
                modifier = Modifier.fillMaxWidth()
            )

            // Tick marks aligned with sidePad = 21.dp of LiquidGlassHorizontalSlider
            val minorTickColor = tokens.fgTertiary.copy(alpha = 0.35f)
            val majorTickColor = tokens.fgSecondary.copy(alpha = 0.65f)
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .padding(horizontal = 21.dp)
            ) {
                val count = (SmartSleepRules.MAX_MINUTES - SmartSleepRules.MIN_MINUTES) / SmartSleepRules.STEP_MINUTES
                for (i in 0..count) {
                    val minute = SmartSleepRules.MIN_MINUTES + i * SmartSleepRules.STEP_MINUTES
                    val x = size.width * (i.toFloat() / count.toFloat())
                    val isMajor = SmartSleepRules.isMajorTick(minute)
                    val tickH = if (isMajor) 10.dp.toPx() else 5.dp.toPx()
                    drawLine(
                        color = if (isMajor) majorTickColor else minorTickColor,
                        start = Offset(x, 0f),
                        end = Offset(x, tickH),
                        strokeWidth = if (isMajor) 2.dp.toPx() else 1.2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("${SmartSleepRules.MIN_MINUTES}m", style = MaterialTheme.typography.labelSmall, color = tokens.fgTertiary)
                Text("30m", style = MaterialTheme.typography.labelSmall, color = tokens.fgTertiary)
                Text("60m", style = MaterialTheme.typography.labelSmall, color = tokens.fgTertiary)
                Text("${SmartSleepRules.MAX_MINUTES}m", style = MaterialTheme.typography.labelSmall, color = tokens.fgTertiary)
            }

            Spacer(Modifier.height(22.dp))

            // Pill action buttons matching ListenIdentifySheet
            if (isActive) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onTurnOff()
                            onDismiss()
                        },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, tokens.hairlineStrong),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Turn off", color = tokens.fgPrimary, fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = {
                            onStartOrUpdate(selectedMinutes)
                            onDismiss()
                        },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.accent,
                            contentColor = tokens.onAccent
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Update", fontWeight = FontWeight.SemiBold)
                    }
                }
            } else {
                Button(
                    onClick = {
                        onStartOrUpdate(selectedMinutes)
                        onDismiss()
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tokens.accent,
                        contentColor = tokens.onAccent
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Start", fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}
