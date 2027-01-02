package com.example.ui.components

import android.content.Intent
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import com.example.R
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.audio.ListenTogetherDuration
import com.example.audio.ListenTogetherManager
import com.example.audio.ListenTogetherUiState
import com.example.audio.SharedPartnerPlaylist
import com.example.ui.theme.LocalShadeTokens
import com.example.ui.theme.SquircleShape
import kotlinx.coroutines.delay

/**
 * **Listen Together** modal bottom sheet matching [ListenIdentifySheet] and [SmartSleepSheet].
 *
 * Allows pairing exactly two devices with an 8-character key (valid for 1h, 24h, 7d, or 30d),
 * showing live partner online/offline presence, remaining time, Copy/Share, Leave, and Revoke.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListenTogetherSheet(
    state: ListenTogetherUiState,
    onCreateRoom: (ListenTogetherDuration) -> Unit,
    onJoinRoom: (String) -> Unit,
    onLeaveRoom: () -> Unit,
    onRevokeRoom: () -> Unit,
    onToggleSyncPaused: (Boolean) -> Unit,
    onToggleSharePlaylists: (Boolean) -> Unit = {},
    onPlayPartnerPlaylist: (SharedPartnerPlaylist) -> Unit = {},
    onSavePartnerPlaylist: (SharedPartnerPlaylist) -> Unit = {},
    onClearMessages: () -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalShadeTokens.current
    val forestPalette = LocalLargeScreenForestPalette.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedDuration by remember { mutableStateOf(ListenTogetherDuration.TWENTY_FOUR_HOURS) }
    var joinKeyInput by remember { mutableStateOf("") }
    var copiedFeedback by remember { mutableStateOf(false) }
    var confirmRevoke by remember { mutableStateOf(false) }
    var savedPlaylistIds by remember { mutableStateOf(setOf<String>()) }
    var expandedPlaylistId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(copiedFeedback) {
        if (copiedFeedback) {
            delay(1_800L)
            copiedFeedback = false
        }
    }

    LaunchedEffect(state.isPaired) {
        confirmRevoke = false
        if (state.isPaired) {
            joinKeyInput = ""
        }
    }

    val cardBg = forestPalette?.glassSurfaceElevated
        ?: if (tokens.isDark) Color.White.copy(alpha = 0.055f) else tokens.bgOverlay
    val cardBorder = forestPalette?.glassBorder
        ?: if (tokens.isDark) Color.White.copy(alpha = 0.12f) else tokens.hairlineDefault

    val sheetContent: @Composable () -> Unit = {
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

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(accentWash)
                .then(
                    if (forestPalette == null) Modifier.navigationBarsPadding().imePadding()
                    else Modifier
                )
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = if (forestPalette != null) 20.dp else 14.dp),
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
            // Header row matching ListenIdentifySheet & SmartSleepSheet
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_listen_together),
                        contentDescription = "Listen Together",
                        tint = forestPalette?.sageAccent ?: tokens.accent,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Listen Together",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = if (forestPalette != null) FontFamily.Serif else MaterialTheme.typography.titleMedium.fontFamily,
                            fontWeight = if (forestPalette != null) FontWeight.Normal else FontWeight.Bold,
                            fontSize = if (forestPalette != null) 22.sp else MaterialTheme.typography.titleMedium.fontSize
                        ),
                        color = forestPalette?.titleText ?: tokens.fgPrimary
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = forestPalette?.secondaryText ?: tokens.fgSecondary
                    )
                }
            }

            // Inline error or notice banner
            if (!state.errorMessage.isNullOrBlank()) {
                Spacer(Modifier.height(12.dp))
                Surface(
                    shape = SquircleShape(14.dp),
                    color = tokens.statusError.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, tokens.statusError.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = tokens.statusError,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = state.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.fgPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            } else if (!state.statusNotice.isNullOrBlank()) {
                Spacer(Modifier.height(12.dp))
                Surface(
                    shape = SquircleShape(14.dp),
                    color = tokens.accent.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.28f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = tokens.accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = state.statusNotice,
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.fgPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            if (!state.isPaired) {
                // --- UNPAIRED STATE: Create Key + Join with Key ---
                Text(
                    text = "Pair two devices to hear the exact same song in real time. Either person can play, pause, seek, or switch tracks.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.fgSecondary,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(18.dp))

                // Card 1: Generate a Key
                Surface(
                    shape = SquircleShape(20.dp),
                    color = cardBg,
                    border = BorderStroke(1.dp, cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Start a Session",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = tokens.fgPrimary
                        )
                        Text(
                            text = "Key valid for",
                            style = MaterialTheme.typography.labelMedium,
                            color = tokens.fgSecondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ListenTogetherDuration.entries.forEach { option ->
                                val selected = selectedDuration == option
                                val shortLabel = when (option) {
                                    ListenTogetherDuration.ONE_HOUR -> "1h"
                                    ListenTogetherDuration.TWENTY_FOUR_HOURS -> "24h"
                                    ListenTogetherDuration.SEVEN_DAYS -> "7d"
                                    ListenTogetherDuration.THIRTY_DAYS -> "30d"
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = if (selected) {
                                        forestPalette?.sageAccentSoft ?: tokens.accent
                                    } else {
                                        Color.Transparent
                                    },
                                    border = if (selected) {
                                        if (forestPalette != null) BorderStroke(1.dp, forestPalette.glassBorderActive) else null
                                    } else {
                                        BorderStroke(1.dp, cardBorder)
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(CircleShape)
                                        .clickable(enabled = !state.isBusy) {
                                            selectedDuration = option
                                            onClearMessages()
                                        }
                                ) {
                                    Text(
                                        text = shortLabel,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (selected) {
                                            forestPalette?.titleText ?: tokens.onAccent
                                        } else {
                                            forestPalette?.secondaryText ?: tokens.fgPrimary
                                        },
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(vertical = 8.dp)
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = { onCreateRoom(selectedDuration) },
                            enabled = !state.isBusy,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = forestPalette?.sageAccent ?: tokens.accent,
                                contentColor = forestPalette?.onPlayButton ?: tokens.onAccent
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (state.isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = forestPalette?.onPlayButton ?: tokens.onAccent
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Text("Generate Key", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Card 2: Join with Key
                Surface(
                    shape = SquircleShape(20.dp),
                    color = cardBg,
                    border = BorderStroke(1.dp, cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Join with Key",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = tokens.fgPrimary
                        )
                        OutlinedTextField(
                            value = joinKeyInput,
                            onValueChange = { raw ->
                                joinKeyInput = ListenTogetherManager.normalizeRoomKey(raw).take(12)
                                if (state.errorMessage != null) onClearMessages()
                            },
                            placeholder = {
                                Text(
                                    text = "e.g. ABCD2345",
                                    color = tokens.fgTertiary,
                                    fontFamily = FontFamily.Monospace
                                )
                            },
                            singleLine = true,
                            enabled = !state.isBusy,
                            textStyle = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 2.sp,
                                color = tokens.fgPrimary
                            ),
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Characters,
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Ascii,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    if (joinKeyInput.length >= 8 && !state.isBusy) {
                                        onJoinRoom(joinKeyInput)
                                    }
                                }
                            ),
                            shape = SquircleShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = tokens.accent,
                                unfocusedBorderColor = cardBorder,
                                cursorColor = tokens.accent
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedButton(
                            onClick = { onJoinRoom(joinKeyInput) },
                            enabled = joinKeyInput.length >= 8 && !state.isBusy,
                            shape = CircleShape,
                            border = BorderStroke(
                                1.dp,
                                if (joinKeyInput.length >= 8) tokens.accent else tokens.hairlineStrong
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Join Session",
                                color = if (joinKeyInput.length >= 8) tokens.accent else tokens.fgSecondary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            } else {
                // --- PAIRED STATE: Partner Name, Live Status, Pause Sharing, (Key hidden while connected), Leave/Revoke ---
                val partnerLabel = state.partnerName.ifBlank { "Partner" }
                val dotColor = when {
                    !state.isConnected -> tokens.statusWarning
                    state.isSyncPaused -> tokens.statusWarning
                    state.partnerOnline -> Color(0xFF38D46A)
                    else -> tokens.fgTertiary
                }
                val partnerStatusText = when {
                    !state.isConnected -> "Reconnecting…"
                    state.isSyncPaused && state.partnerOnline -> "$partnerLabel · Sync Paused"
                    state.partnerOnline -> "$partnerLabel Online"
                    state.partnerJoined -> "$partnerLabel Offline"
                    else -> "Waiting for partner…"
                }

                // Live partner status + countdown pill
                Surface(
                    shape = CircleShape,
                    color = tokens.accent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.30f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Text(
                            text = partnerStatusText,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = tokens.fgPrimary
                        )
                        Text(
                            text = "·",
                            style = MaterialTheme.typography.labelLarge,
                            color = tokens.fgTertiary
                        )
                        Text(
                            text = ListenTogetherManager.formatRemaining(state.remainingMs),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = tokens.accent
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))

                if (state.partnerOnline) {
                    // Partner is connected: hide the session code and display the partner's name cleanly
                    val initial = partnerLabel.firstOrNull()?.uppercaseChar()?.toString() ?: "P"
                    Surface(
                        shape = SquircleShape(20.dp),
                        color = cardBg,
                        border = BorderStroke(1.dp, cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(tokens.accent.copy(alpha = 0.20f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = initial,
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    color = tokens.accent
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (state.isSyncPaused) "CONNECTED · SYNC PAUSED" else "LISTENING WITH",
                                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
                                    color = if (state.isSyncPaused) tokens.statusWarning else tokens.fgTertiary
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = partnerLabel,
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    color = tokens.fgPrimary
                                )
                            }
                        }
                    }
                } else {
                    // Partner not yet connected (or left/offline): show session key card with Copy & Share
                    val formattedKey = if (state.roomKey.length == 8) {
                        "${state.roomKey.substring(0, 4)} · ${state.roomKey.substring(4)}"
                    } else {
                        state.roomKey
                    }

                    Surface(
                        shape = SquircleShape(20.dp),
                        color = cardBg,
                        border = BorderStroke(1.dp, cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = if (state.isOwner) "YOUR SESSION KEY" else "PAIRED SESSION KEY",
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                                color = tokens.fgTertiary
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = formattedKey,
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 3.sp
                                ),
                                color = tokens.fgPrimary
                            )
                            Spacer(Modifier.height(16.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(state.roomKey))
                                        copiedFeedback = true
                                    },
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, tokens.hairlineStrong),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = if (copiedFeedback) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                        contentDescription = null,
                                        tint = if (copiedFeedback) tokens.accent else tokens.fgPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (copiedFeedback) "Copied" else "Copy",
                                        color = if (copiedFeedback) tokens.accent else tokens.fgPrimary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Button(
                                    onClick = {
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(
                                                Intent.EXTRA_TEXT,
                                                "Join my JellyBeat Listen Together session! Key: ${state.roomKey}"
                                            )
                                        }
                                        context.startActivity(Intent.createChooser(shareIntent, "Share Listen Together Key"))
                                    },
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = tokens.accent,
                                        contentColor = tokens.onAccent
                                    ),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Share,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Share", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Pause Partner Sharing + Share My Playlists toggles (both sides)
                Surface(
                    shape = SquircleShape(18.dp),
                    color = cardBg,
                    border = BorderStroke(1.dp, cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleSyncPaused(!state.isSyncPaused) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    text = "Pause Partner Sharing",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = tokens.fgPrimary
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "Stay connected without syncing music playback",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.fgSecondary
                                )
                            }
                            LiquidGlassToggle(
                                checked = state.isSyncPaused,
                                onCheckedChange = onToggleSyncPaused
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .height(1.dp)
                                .background(cardBorder)
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleSharePlaylists(!state.sharePlaylistsEnabled) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    text = "Share My Playlists",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = tokens.fgPrimary
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "Let $partnerLabel browse and save your playlists automatically",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.fgSecondary
                                )
                            }
                            LiquidGlassToggle(
                                checked = state.sharePlaylistsEnabled,
                                onCheckedChange = onToggleSharePlaylists
                            )
                        }
                    }
                }

                // Partner's Shared Playlists section
                if (state.partnerJoined) {
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LibraryMusic,
                                contentDescription = null,
                                tint = tokens.accent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "$partnerLabel's Playlists",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = tokens.fgPrimary
                            )
                        }
                        if (state.partnerPlaylists.isNotEmpty()) {
                            Text(
                                text = "${state.partnerPlaylists.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = tokens.fgTertiary
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    if (state.partnerPlaylists.isEmpty()) {
                        Surface(
                            shape = SquircleShape(16.dp),
                            color = cardBg,
                            border = BorderStroke(1.dp, cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "No playlists shared by $partnerLabel yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.fgTertiary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp)
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            state.partnerPlaylists.forEach { playlist ->
                                val isSaved = playlist.id in savedPlaylistIds
                                val isExpanded = expandedPlaylistId == playlist.id
                                val coverArt = playlist.tracks.firstOrNull { it.artworkUrl.isNotBlank() }?.artworkUrl.orEmpty()

                                Surface(
                                    shape = SquircleShape(18.dp),
                                    color = cardBg,
                                    border = BorderStroke(1.dp, cardBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    expandedPlaylistId = if (isExpanded) null else playlist.id
                                                }
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .clip(SquircleShape(10.dp))
                                                    .background(tokens.accent.copy(alpha = 0.16f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (coverArt.isNotBlank()) {
                                                    AsyncImage(
                                                        model = coverArt,
                                                        contentDescription = playlist.name,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.size(44.dp)
                                                    )
                                                } else {
                                                    Icon(
                                                        imageVector = Icons.Rounded.LibraryMusic,
                                                        contentDescription = null,
                                                        tint = tokens.accent,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }

                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = playlist.name,
                                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                                    color = tokens.fgPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${playlist.tracks.size} ${if (playlist.tracks.size == 1) "song" else "songs"}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = tokens.fgSecondary
                                                )
                                            }

                                            IconButton(
                                                onClick = { onPlayPartnerPlaylist(playlist) },
                                                modifier = Modifier.size(34.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.PlayArrow,
                                                    contentDescription = "Play ${playlist.name}",
                                                    tint = tokens.fgPrimary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }

                                            Surface(
                                                shape = CircleShape,
                                                color = if (isSaved) tokens.accent.copy(alpha = 0.18f) else tokens.accent,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .clickable(enabled = !isSaved) {
                                                        savedPlaylistIds = savedPlaylistIds + playlist.id
                                                        onSavePartnerPlaylist(playlist)
                                                    }
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = if (isSaved) Icons.Rounded.Check else Icons.Rounded.BookmarkAdd,
                                                        contentDescription = null,
                                                        tint = if (isSaved) tokens.accent else tokens.onAccent,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                    Text(
                                                        text = if (isSaved) "Saved" else "Save",
                                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                        color = if (isSaved) tokens.accent else tokens.onAccent
                                                    )
                                                }
                                            }

                                            Icon(
                                                imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                                contentDescription = null,
                                                tint = tokens.fgTertiary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }

                                        if (isExpanded) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp)
                                                    .height(1.dp)
                                                    .background(cardBorder)
                                            )
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                playlist.tracks.take(8).forEachIndexed { idx, track ->
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Text(
                                                            text = "${idx + 1}.",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = tokens.fgTertiary
                                                        )
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                text = track.title,
                                                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                                                color = tokens.fgPrimary,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                            Text(
                                                                text = track.artist,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = tokens.fgSecondary,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        }
                                                    }
                                                }
                                                if (playlist.tracks.size > 8) {
                                                    Text(
                                                        text = "+${playlist.tracks.size - 8} more songs",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = tokens.fgTertiary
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

                Spacer(Modifier.height(18.dp))

                // Leave & Revoke actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onLeaveRoom,
                        enabled = !state.isBusy,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, tokens.hairlineStrong),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LinkOff,
                            contentDescription = null,
                            tint = tokens.fgPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Leave", color = tokens.fgPrimary, fontWeight = FontWeight.SemiBold)
                    }

                    if (state.isOwner) {
                        OutlinedButton(
                            onClick = {
                                if (!confirmRevoke) {
                                    confirmRevoke = true
                                } else {
                                    onRevokeRoom()
                                }
                            },
                            enabled = !state.isBusy,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, tokens.statusError.copy(alpha = 0.65f)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = tokens.statusError,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (confirmRevoke) "Confirm Revoke" else "Revoke Key",
                                color = tokens.statusError,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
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
                    .heightIn(max = 660.dp),
                shape = SquircleShape(28.dp),
                color = forestPalette.bgTop,
                border = BorderStroke(1.dp, forestPalette.glassBorder),
                shadowElevation = 20.dp
            ) {
                sheetContent()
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
            sheetContent()
        }
    }
}
