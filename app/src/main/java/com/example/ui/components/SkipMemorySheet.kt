package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.audio.SkipMemoryEngine
import com.example.audio.SkipMemoryEntry
import com.example.audio.SkipMemoryStore
import com.example.audio.SkipMemoryTimeSlot
import com.example.model.Track
import com.example.ui.theme.LocalShadeTokens
import com.example.ui.theme.SquircleShape
import java.util.Calendar
import kotlin.math.roundToInt

/**
 * "Why this song?" panel opened from the player:
 * displays one plain explanation line + "Play it more" / "Not now" actions.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhyThisSongSheet(
    track: Track,
    reasonLine: String,
    onPlayItMore: () -> Unit,
    onNotNow: () -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalShadeTokens.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val cardBg = if (tokens.isDark) Color.White.copy(alpha = 0.06f) else tokens.bgOverlay
    val cardBorder = if (tokens.isDark) Color.White.copy(alpha = 0.12f) else tokens.hairlineDefault

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = SquircleShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = tokens.accentBackground.bgBottom,
        contentColor = tokens.fgPrimary,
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
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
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
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = tokens.accent,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Why this song?",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = tokens.fgPrimary
                        )
                    }
                    Surface(
                        modifier = Modifier
                            .size(34.dp)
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

                // Track + single plain reason line
                Surface(
                    shape = SquircleShape(18.dp),
                    color = cardBg,
                    border = BorderStroke(1.dp, cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = tokens.fgPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = reasonLine,
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.accent
                        )
                    }
                }

                // "Play it more" / "Not now" pair
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onNotNow()
                            onDismiss()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, cardBorder)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                            tint = tokens.fgPrimary
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Not now", color = tokens.fgPrimary, fontWeight = FontWeight.SemiBold)
                    }

                    Button(
                        onClick = {
                            onPlayItMore()
                            onDismiss()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.accent,
                            contentColor = tokens.onAccent
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ThumbUp,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Play it more", fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

/**
 * Settings modal showing what Skip Memory has learned locally, with a "Reset all" button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkipMemoryLearnedSheet(
    entries: List<SkipMemoryEntry>,
    onResetAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalShadeTokens.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val cardBg = if (tokens.isDark) Color.White.copy(alpha = 0.06f) else tokens.bgOverlay
    val cardBorder = if (tokens.isDark) Color.White.copy(alpha = 0.12f) else tokens.hairlineDefault
    val nowMs = System.currentTimeMillis()
    val currentSlot = SkipMemoryTimeSlot.fromHour(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = SquircleShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = tokens.accentBackground.bgBottom,
        contentColor = tokens.fgPrimary,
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
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Skip Memory",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = tokens.fgPrimary
                        )
                        Text(
                            text = "${entries.size} / ${SkipMemoryStore.DEFAULT_MAX_ENTRIES} songs remembered on this phone",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.fgSecondary
                        )
                    }
                    if (entries.isNotEmpty()) {
                        TextButton(
                            onClick = {
                                onResetAll()
                                onDismiss()
                            }
                        ) {
                            Text("Reset all", color = tokens.statusError, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = cardBorder)

                if (entries.isEmpty()) {
                    Text(
                        text = "Nothing learned yet. As you play or skip songs in shuffle, autoplay, or smart playlists, JellyBeat learns which songs fit each time of day.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.fgSecondary,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(entries.take(100), key = { it.trackId }) { entry ->
                            val eval = SkipMemoryEngine.evaluate(entry, currentSlot, nowMs)
                            val pct = (eval.score * 100.0).roundToInt()
                            val summary = SkipMemoryEngine.explainTrack(entry, currentSlot, nowMs)
                            Surface(
                                shape = SquircleShape(14.dp),
                                color = cardBg,
                                border = BorderStroke(1.dp, cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.title.ifBlank { entry.trackId },
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = tokens.fgPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (entry.artist.isNotBlank()) {
                                            Text(
                                                text = entry.artist,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = tokens.fgSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = summary,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = tokens.accent
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "$pct%",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = if (pct >= 60) tokens.accent else tokens.fgSecondary
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
            }
        }
    }
}
