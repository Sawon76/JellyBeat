package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.audio.PlaybackUiState
import com.example.audio.SmartSleepRules
import com.example.ui.theme.LocalShadeTokens
import com.example.ui.theme.SquircleShape

/**
 * **Smart Sleep** bottom sheet.
 *
 * Reuses [LiquidGlassHorizontalSlider] from the Equalizer with the exact same track, thumb,
 * colors, glow, and animation, laid out horizontally across `10..100` minutes snapping
 * every `5` minutes with major tick marks every `10` minutes and light haptic feedback.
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
    val cardBorder = if (tokens.isDark) Color.White.copy(alpha = 0.12f) else tokens.hairlineDefault
    val cardFill = if (tokens.isDark) Color.White.copy(alpha = 0.055f) else tokens.bgOverlay

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color.Transparent,
        dragHandle = null
    ) {
        LiquidGlassFrostedSheet(
            cornerRadius = 28.dp,
            showDragHandle = true
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bedtime,
                            contentDescription = "Smart Sleep",
                            tint = tokens.accent
                        )
                        Text(
                            text = "Smart Sleep",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = tokens.fgPrimary
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = tokens.fgSecondary)
                    }
                }

                // Live status badge while active
                if (isActive) {
                    Spacer(Modifier.height(4.dp))
                    Surface(
                        shape = SquircleShape(12.dp),
                        color = tokens.accent.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.30f))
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

                Spacer(Modifier.height(18.dp))

                // Large selected duration readout
                Text(
                    text = "$selectedMinutes min",
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 38.sp
                    ),
                    color = tokens.fgPrimary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Finishes the current song at full volume, then stops",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.fgTertiary
                )

                Spacer(Modifier.height(18.dp))

                // Equalizer's LiquidGlassHorizontalSlider (unchanged look & feel)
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

                Spacer(Modifier.height(20.dp))

                // Actions: "Start" when off; "Update" + "Turn off" while running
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
                            shape = SquircleShape(14.dp),
                            border = BorderStroke(1.dp, cardBorder),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Turn off", color = tokens.fgPrimary)
                        }
                        Button(
                            onClick = {
                                onStartOrUpdate(selectedMinutes)
                                onDismiss()
                            },
                            shape = SquircleShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tokens.accent,
                                contentColor = tokens.onAccent
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Update")
                        }
                    }
                } else {
                    Button(
                        onClick = {
                            onStartOrUpdate(selectedMinutes)
                            onDismiss()
                        },
                        shape = SquircleShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.accent,
                            contentColor = tokens.onAccent
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Start")
                    }
                }

                // Debug-only 1-minute quick timer button for testing
                if (BuildConfig.DEBUG) {
                    Spacer(Modifier.height(6.dp))
                    TextButton(
                        onClick = {
                            onStartOrUpdate(SmartSleepRules.DEBUG_ONE_MINUTE)
                            onDismiss()
                        }
                    ) {
                        Text(
                            text = "Debug: Set 1 min timer",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.fgTertiary
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
            }
        }
    }
}
