package com.example.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.cloud.CloudSyncUiState
import com.example.cloud.SignOutResult
import com.example.ui.theme.LocalShadeTokens
import com.example.ui.theme.SquircleShape

@Composable
fun CloudAccountSection(
    state: CloudSyncUiState,
    glassFill: Color,
    innerGlassFill: Color,
    glassBorder: Color,
    dividerColor: Color,
    onSignInWithGoogle: (Activity) -> Unit,
    onSyncNow: () -> Unit,
    onSignOut: (forceWithoutUpload: Boolean, onResult: (SignOutResult) -> Unit) -> Unit,
    onDeleteAccount: (Activity) -> Unit,
    onDismissMessage: () -> Unit,
    forceExpanded: Boolean = false,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    val forestPalette = LocalLargeScreenForestPalette.current
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }

    var expanded by rememberSaveable { mutableStateOf(false) }
    var showSignOutConfirm by remember { mutableStateOf(false) }
    var offlineSignOutError by remember { mutableStateOf<String?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    // Auto-expand only if an actual error needs attention
    LaunchedEffect(state.errorMessage) {
        if (!state.errorMessage.isNullOrBlank()) {
            expanded = true
        }
    }

    val isExpanded = forceExpanded || expanded
    val account = state.account
    val busy = state.isAuthBusy || state.isSyncing

    // Match ExpandableSettingsCard & LargeScreenForestPalette seamlessly across phone and desktop/tablet
    val outerFill = forestPalette?.glassSurfaceElevated
        ?: if (tokens.isDark) Color.White.copy(alpha = 0.055f) else tokens.bgRaised.copy(alpha = 0.90f)
    val outerBorder = forestPalette?.glassBorder ?: glassBorder
    val innerFill = forestPalette?.glassSurface ?: innerGlassFill
    val sepColor = forestPalette?.glassBorder ?: dividerColor
    val accent = forestPalette?.sageAccent ?: tokens.accent
    val primaryText = forestPalette?.titleText ?: tokens.fgPrimary
    val secondaryText = forestPalette?.secondaryText ?: tokens.fgSecondary
    val tertiaryText = forestPalette?.tertiaryText ?: tokens.fgTertiary

    Surface(
        shape = SquircleShape(24.dp),
        color = outerFill,
        border = BorderStroke(1.dp, outerBorder),
        shadowElevation = if (tokens.isDark) 0.dp else 1.5.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_cloud_account_card")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Compact collapsible header matching ExpandableSettingsCard
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 18.dp, vertical = 16.dp)
                    .testTag("settings_cloud_account_header"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (account != null && account.photoUrl.isNotBlank()) {
                    AsyncImage(
                        model = account.photoUrl,
                        contentDescription = account.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .border(1.dp, outerBorder, CircleShape)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(SquircleShape(12.dp))
                            .background(accent.copy(alpha = 0.11f))
                            .border(1.dp, accent.copy(alpha = 0.24f), SquircleShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (account != null) Icons.Rounded.AccountCircle else Icons.Outlined.CloudQueue,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = account?.displayName?.ifBlank { "Google Account" } ?: "Cloud Sync",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = primaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = when {
                            account == null -> "Back up your playlists and stats"
                            state.isSyncing -> "Syncing…"
                            else -> account.email.ifBlank { formatLastSynced(state.lastSyncedAtMs, false) }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(Modifier.width(10.dp))

                Icon(
                    imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (isExpanded) "Collapse Cloud Sync" else "Expand Cloud Sync",
                    tint = secondaryText,
                    modifier = Modifier.size(20.dp)
                )
            }

            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 18.dp, bottom = 18.dp)
                ) {
                    HorizontalDivider(thickness = 1.dp, color = sepColor)
                    Spacer(Modifier.height(14.dp))

                    if (account == null) {
                        // Signed-out action button matching glass pill style
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(SquircleShape(14.dp))
                                .clickable(enabled = !busy && activity != null) {
                                    if (activity != null) onSignInWithGoogle(activity)
                                }
                                .testTag("settings_google_sign_in_button"),
                            shape = SquircleShape(14.dp),
                            color = accent.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.30f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                if (state.isAuthBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = accent
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = "Signing in…",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = accent
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.AccountCircle,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Sign in with Google",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = accent
                                    )
                                }
                            }
                        }
                    } else {
                        // Minimal essential sync metadata
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CloudDone,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = formatLastSynced(state.lastSyncedAtMs, state.isSyncing),
                                style = MaterialTheme.typography.labelSmall,
                                color = tertiaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(Modifier.height(12.dp))

                        // Cohesive glass action buttons (works cleanly on both narrow phones & wide desktops)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(SquircleShape(13.dp))
                                    .clickable(enabled = !busy, onClick = onSyncNow)
                                    .testTag("settings_sync_now_button"),
                                shape = SquircleShape(13.dp),
                                color = accent.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.30f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    if (state.isSyncing) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp,
                                            color = accent
                                        )
                                        Spacer(Modifier.width(7.dp))
                                        Text(
                                            text = "Syncing…",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                                            color = accent,
                                            maxLines = 1
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Sync,
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "Sync now",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                                            color = accent,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }

                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(SquircleShape(13.dp))
                                    .clickable(enabled = !busy) { showSignOutConfirm = true }
                                    .testTag("settings_sign_out_button"),
                                shape = SquircleShape(13.dp),
                                color = innerFill,
                                border = BorderStroke(1.dp, outerBorder)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Logout,
                                        contentDescription = null,
                                        tint = primaryText,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Sign out",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                                        color = primaryText,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        // Understated Delete Account action
                        Row(
                            modifier = Modifier
                                .clip(SquircleShape(10.dp))
                                .clickable(enabled = !busy && activity != null) { showDeleteConfirm = true }
                                .padding(horizontal = 6.dp, vertical = 6.dp)
                                .testTag("settings_delete_account_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteForever,
                                contentDescription = null,
                                tint = tokens.statusError.copy(alpha = 0.85f),
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Delete account",
                                style = MaterialTheme.typography.labelMedium,
                                color = tokens.statusError.copy(alpha = 0.85f)
                            )
                        }
                    }

                    // Show only actual errors — no noisy success/status banners
                    val errText = state.errorMessage
                    if (!errText.isNullOrBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = errText,
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.statusError,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = onDismissMessage,
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss",
                                    tint = secondaryText,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Sign-out confirmation dialog
    if (showSignOutConfirm) {
        AlertDialog(
            onDismissRequest = { showSignOutConfirm = false },
            title = { Text("Sign out?") },
            text = {
                Text(
                    "Your latest changes will be synced first, then synced playlists, favorites, and history will be cleared from this device. Your local audio files will stay untouched."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSignOutConfirm = false
                        onSignOut(false) { result ->
                            if (result is SignOutResult.PendingUploadFailed) {
                                offlineSignOutError = result.message
                            }
                        }
                    }
                ) {
                    Text("Sync & Sign out")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Offline sign-out fallback dialog
    val pendingErr = offlineSignOutError
    if (pendingErr != null) {
        AlertDialog(
            onDismissRequest = { offlineSignOutError = null },
            title = { Text("Couldn't sync latest changes") },
            text = {
                Text(
                    "$pendingErr\n\nSigning out now will discard unsynced changes on this device (your audio files will be kept)."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        offlineSignOutError = null
                        onSignOut(true) { }
                    }
                ) {
                    Text("Sign out anyway", color = tokens.statusError)
                }
            },
            dismissButton = {
                TextButton(onClick = { offlineSignOutError = null }) {
                    Text("Keep signed in")
                }
            }
        )
    }

    // Delete account confirmation dialog
    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete cloud account?") },
            text = {
                Text(
                    "After confirming your Google sign-in, all synced playlists, favorites, history, stats, and settings will be permanently deleted from the cloud. Local audio files will not be deleted."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        if (activity != null) {
                            onDeleteAccount(activity)
                        }
                    }
                ) {
                    Text("Delete permanently", color = tokens.statusError)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

private fun formatLastSynced(lastSyncedAtMs: Long, isSyncing: Boolean): String {
    if (isSyncing) return "Syncing…"
    if (lastSyncedAtMs <= 0L) return "Not synced yet"
    val now = System.currentTimeMillis()
    if (now - lastSyncedAtMs < 60_000L) return "Last synced just now"
    val relative = DateUtils.getRelativeTimeSpanString(
        lastSyncedAtMs,
        now,
        DateUtils.MINUTE_IN_MILLIS,
        DateUtils.FORMAT_ABBREV_RELATIVE
    ).toString()
    return "Last synced $relative"
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
