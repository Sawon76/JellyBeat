package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import com.example.ui.theme.SquircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.audio.ShortSongFilter
import com.example.data.local.PlaylistEntity
import com.example.importer.ImportProgressState
import com.example.importer.ImportedPlaylistDraft
import com.example.importer.ImportedTrackItem
import com.example.importer.ParsedPlaylistUrl
import com.example.importer.PlaylistImportCoordinator
import com.example.importer.PlaylistUrlParser
import com.example.importer.TrackMatchStatus
import com.example.model.Track
import com.example.share.JellyBeatPlaylistShare
import com.example.ui.theme.LocalShadeTokens

/**
 * Modal bottom sheet for importing public Spotify and YouTube / YouTube Music playlists.
 *
 * Uses [PlaylistImportCoordinator] so leaving the sheet never cancels an active import.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportPlaylistSheet(
    initialSharedUrl: String? = null,
    initialTab: Int = 0,
    initialOfflinePayload: JellyBeatPlaylistShare.SharedPlaylistPayload? = null,
    initialOfflineError: String? = null,
    existingPlaylists: List<PlaylistEntity> = emptyList(),
    localLibraryTracks: List<Track> = emptyList(),
    hideShortSongsEnabled: Boolean = true,
    minSongDurationMs: Long = ShortSongFilter.MIN_SONG_DURATION_MS,
    onSavePlaylist: (name: String, description: String, tracks: List<Track>) -> Unit,
    onConfirmOfflineImport: (name: String, tracks: List<Track>, mergeIntoPlaylistId: Long?) -> Unit = { name, tracks, _ ->
        onSavePlaylist(name, "Imported offline playlist", tracks)
    },
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val tokens = LocalShadeTokens.current
    val forestPalette = LocalLargeScreenForestPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val effectiveAccent = forestPalette?.sageAccent ?: tokens.accent
    val effectiveOnAccent = forestPalette?.onPlayButton ?: tokens.onAccent
    val importState by PlaylistImportCoordinator.state.collectAsStateWithLifecycle()

    var selectedTab by rememberSaveable(initialTab, initialOfflinePayload, initialOfflineError) {
        mutableStateOf(if (initialOfflinePayload != null || !initialOfflineError.isNullOrBlank()) 1 else initialTab.coerceIn(0, 1))
    }
    var urlInput by remember(initialSharedUrl) { mutableStateOf(initialSharedUrl.orEmpty()) }
    var manualOverrideTarget by remember { mutableStateOf<Pair<Int, ImportedTrackItem>?>(null) }
    var manualLinkInput by remember { mutableStateOf("") }
    var manualLinkError by remember { mutableStateOf<String?>(null) }

    // Auto-start if launched from an Android "Share to JellyBeat" intent
    LaunchedEffect(initialSharedUrl) {
        if (!initialSharedUrl.isNullOrBlank() && importState is ImportProgressState.Idle) {
            selectedTab = 0
            PlaylistImportCoordinator.startImport(context, initialSharedUrl)
        }
    }

    val sheetBody: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = if (forestPalette != null) 20.dp else 18.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.PlaylistAdd,
                        contentDescription = null,
                        tint = effectiveAccent,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Import Playlist",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = if (forestPalette != null) FontFamily.Serif else MaterialTheme.typography.titleMedium.fontFamily,
                            fontWeight = if (forestPalette != null) FontWeight.Normal else FontWeight.Bold,
                            fontSize = if (forestPalette != null) 22.sp else MaterialTheme.typography.titleMedium.fontSize
                        ),
                        color = forestPalette?.titleText ?: tokens.fgPrimary
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = forestPalette?.secondaryText ?: tokens.fgSecondary)
                }
            }

            Spacer(Modifier.height(12.dp))

            // Unified 2-tab switcher: YouTube / Spotify link vs From Friend (file / share code / QR)
            val tabTrackBg = forestPalette?.glassSurface
                ?: if (tokens.isDark) Color.White.copy(alpha = 0.06f) else tokens.bgOverlay
            val tabTrackBorder = forestPalette?.glassBorder
                ?: if (tokens.isDark) Color.White.copy(alpha = 0.11f) else tokens.hairlineDefault
            Surface(
                shape = CircleShape,
                color = tabTrackBg,
                border = BorderStroke(1.dp, tabTrackBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf("YouTube / Spotify", "From Friend").forEachIndexed { idx, label ->
                        val active = selectedTab == idx
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(CircleShape)
                                .background(
                                    if (active) {
                                        forestPalette?.sageAccentSoft ?: tokens.accent
                                    } else {
                                        Color.Transparent
                                    }
                                )
                                .then(
                                    if (active && forestPalette != null) {
                                        Modifier.border(1.dp, forestPalette.glassBorderActive, CircleShape)
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable { selectedTab = idx }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (active) {
                                    forestPalette?.titleText ?: tokens.onAccent
                                } else {
                                    forestPalette?.secondaryText ?: tokens.fgSecondary
                                },
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            if (selectedTab == 1) {
                ImportJellyBeatPlaylistBody(
                    initialPayload = initialOfflinePayload,
                    initialError = initialOfflineError,
                    existingPlaylists = existingPlaylists,
                    localLibraryTracks = localLibraryTracks,
                    hideShortSongsEnabled = hideShortSongsEnabled,
                    minSongDurationMs = minSongDurationMs,
                    showHeader = false,
                    onConfirmImport = onConfirmOfflineImport,
                    onDismiss = onDismiss
                )
            } else when (val state = importState) {
                is ImportProgressState.Idle,
                is ImportProgressState.Error -> {
                    val parsed = remember(urlInput) {
                        if (urlInput.isBlank()) null else PlaylistUrlParser.parse(urlInput)
                    }

                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = {
                            Text(
                                "Paste Spotify or YouTube playlist link",
                                color = forestPalette?.secondaryText ?: tokens.fgTertiary
                            )
                        },
                        singleLine = true,
                        shape = SquircleShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = forestPalette?.glassSurfaceElevated ?: Color.Transparent,
                            unfocusedContainerColor = forestPalette?.glassSurfaceElevated ?: Color.Transparent,
                            focusedBorderColor = forestPalette?.glassBorderActive ?: tokens.accent,
                            unfocusedBorderColor = forestPalette?.glassBorder ?: tokens.hairlineStrong,
                            focusedTextColor = tokens.fgPrimary,
                            unfocusedTextColor = tokens.fgPrimary,
                            cursorColor = tokens.accent
                        ),
                        leadingIcon = {
                            val (icon, tint) = when (parsed) {
                                is ParsedPlaylistUrl.Spotify -> Icons.Rounded.MusicNote to Color(0xFF1DB954)
                                is ParsedPlaylistUrl.YouTube -> Icons.Rounded.PlayCircle to Color(0xFFFF4E45)
                                else -> Icons.Rounded.Link to tokens.fgTertiary
                            }
                            Icon(icon, contentDescription = null, tint = tint)
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = {
                                    val clip = clipboard.getText()?.text?.toString().orEmpty()
                                    if (clip.isNotBlank()) urlInput = clip
                                }
                            ) {
                                Icon(
                                    Icons.Rounded.ContentPaste,
                                    contentDescription = "Paste link",
                                    tint = tokens.accent
                                )
                            }
                        }
                    )

                    // Inline source / validation badge
                    if (parsed != null) {
                        Spacer(Modifier.height(8.dp))
                        val (badgeText, badgeColor) = when (parsed) {
                            is ParsedPlaylistUrl.Spotify -> "Detected: Public Spotify Playlist" to Color(0xFF1DB954)
                            is ParsedPlaylistUrl.YouTube -> "Detected: YouTube / YouTube Music Playlist" to Color(0xFFFF6B63)
                            is ParsedPlaylistUrl.Unsupported -> parsed.reason to tokens.statusWarning
                            is ParsedPlaylistUrl.Invalid -> parsed.reason to tokens.fgTertiary
                        }
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.bodySmall,
                            color = badgeColor
                        )
                    }

                    if (state is ImportProgressState.Error) {
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            shape = SquircleShape(14.dp),
                            color = tokens.statusWarning.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, tokens.statusWarning.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.Warning,
                                    contentDescription = null,
                                    tint = tokens.statusWarning,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = state.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.fgPrimary
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    val canStart = parsed is ParsedPlaylistUrl.Spotify || parsed is ParsedPlaylistUrl.YouTube
                    Button(
                        onClick = { PlaylistImportCoordinator.startImport(context, urlInput) },
                        enabled = canStart,
                        modifier = Modifier.fillMaxWidth(),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.accent,
                            contentColor = tokens.onAccent
                        )
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Import Playlist", fontWeight = FontWeight.Bold)
                    }

                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Spotify import uses an unofficial method and may stop working.",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.fgTertiary
                    )
                }

                is ImportProgressState.ReadingPlaylist -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(color = tokens.accent, strokeWidth = 3.5.dp)
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = "Reading ${state.source.label} playlist…",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = tokens.fgPrimary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "You can close this sheet — import continues in the background.",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.fgSecondary
                        )
                        Spacer(Modifier.height(18.dp))
                        OutlinedButton(
                            onClick = { PlaylistImportCoordinator.cancelImport() },
                            shape = CircleShape,
                            border = BorderStroke(1.dp, tokens.hairlineStrong)
                        ) {
                            Text("Cancel", color = tokens.fgPrimary)
                        }
                    }
                }

                is ImportProgressState.Matching -> {
                    val progress = if (state.total > 0) state.completed.toFloat() / state.total.toFloat() else 0f
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Matching ${state.completed}/${state.total}",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = tokens.fgPrimary
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = state.currentTrackTitle.ifBlank { "Finding YouTube Music tracks…" },
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.fgSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(14.dp))
                        LinearProgressIndicator(
                            progress = { progress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                            color = tokens.accent,
                            trackColor = tokens.bgOverlay
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "${state.matchedSoFar} matched so far",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.fgTertiary
                        )
                        Spacer(Modifier.height(18.dp))
                        OutlinedButton(
                            onClick = { PlaylistImportCoordinator.cancelImport() },
                            shape = CircleShape,
                            border = BorderStroke(1.dp, tokens.hairlineStrong)
                        ) {
                            Text("Cancel", color = tokens.fgPrimary)
                        }
                    }
                }

                is ImportProgressState.Ready -> {
                    ImportResultContent(
                        draft = state.draft,
                        onRetryTrack = { idx -> PlaylistImportCoordinator.retryTrack(idx) },
                        onRequestManualOverride = { idx, item ->
                            manualOverrideTarget = idx to item
                            manualLinkInput = ""
                            manualLinkError = null
                        },
                        onSkipTrack = { idx -> PlaylistImportCoordinator.skipTrack(idx) },
                        onSave = { finalName ->
                            val tracks = state.draft.readyTracksToSave()
                            if (tracks.isNotEmpty()) {
                                val desc = buildString {
                                    append("Imported from ${state.draft.source.label}")
                                    if (state.draft.owner.isNotBlank()) append(" · by ${state.draft.owner}")
                                }
                                onSavePlaylist(finalName.ifBlank { state.draft.name }, desc, tracks)
                                PlaylistImportCoordinator.reset()
                                onDismiss()
                            }
                        },
                        onImportAnother = {
                            urlInput = ""
                            PlaylistImportCoordinator.reset()
                        }
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
        }
    }

    if (forestPalette != null) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(max = 500.dp)
                    .fillMaxWidth(0.90f)
                    .heightIn(max = 640.dp),
                shape = SquircleShape(28.dp),
                color = forestPalette.bgTop,
                border = BorderStroke(1.dp, forestPalette.glassBorder),
                shadowElevation = 20.dp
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
                    sheetBody()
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
                sheetBody()
            }
        }
    }

    // Manual YouTube link override dialog
    manualOverrideTarget?.let { (idx, item) ->
        AlertDialog(
            onDismissRequest = { manualOverrideTarget = null },
            containerColor = tokens.bgRaised,
            titleContentColor = tokens.fgPrimary,
            textContentColor = tokens.fgSecondary,
            title = { Text("Paste YouTube link", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(
                        text = "${item.source.title} · ${item.source.artist}",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.fgSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = manualLinkInput,
                        onValueChange = {
                            manualLinkInput = it
                            manualLinkError = null
                        },
                        placeholder = { Text("https://youtu.be/... or youtube.com/watch?v=...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!manualLinkError.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(manualLinkError!!, color = tokens.statusWarning, style = MaterialTheme.typography.labelSmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val ok = PlaylistImportCoordinator.overrideTrackWithYouTubeUrl(idx, manualLinkInput)
                        if (ok) {
                            manualOverrideTarget = null
                        } else {
                            manualLinkError = "Could not extract a YouTube video ID from that link."
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tokens.accent,
                        contentColor = tokens.onAccent
                    )
                ) {
                    Text("Apply")
                }
            },
            dismissButton = {
                TextButton(onClick = { manualOverrideTarget = null }) {
                    Text("Cancel", color = tokens.fgSecondary)
                }
            }
        )
    }
}

@Composable
private fun ImportResultContent(
    draft: ImportedPlaylistDraft,
    onRetryTrack: (Int) -> Unit,
    onRequestManualOverride: (Int, ImportedTrackItem) -> Unit,
    onSkipTrack: (Int) -> Unit,
    onSave: (String) -> Unit,
    onImportAnother: () -> Unit
) {
    val tokens = LocalShadeTokens.current
    var editableName by remember(draft.name) { mutableStateOf(draft.name) }
    val reviewItems = remember(draft.items) {
        draft.items.mapIndexedNotNull { idx, item ->
            if (item.status == TrackMatchStatus.NOT_MATCHED || item.status == TrackMatchStatus.LOW_CONFIDENCE) {
                idx to item
            } else null
        }
    }
    val saveableCount = draft.readyTracksToSave().size

    // Summary header card
    Surface(
        shape = SquircleShape(20.dp),
        color = tokens.bgOverlay,
        border = BorderStroke(1.dp, tokens.hairlineDefault),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(SquircleShape(14.dp))
                    .background(tokens.accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                if (draft.coverUrl.isNotBlank()) {
                    AsyncImage(
                        model = draft.coverUrl,
                        contentDescription = draft.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(SquircleShape(14.dp))
                    )
                } else {
                    Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = tokens.accent, modifier = Modifier.size(28.dp))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = editableName,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = tokens.fgPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${draft.matchedCount + draft.lowConfidenceCount} matched · ${draft.unmatchedCount} not matched",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.fgSecondary
                )
                if (draft.lowConfidenceCount > 0) {
                    Text(
                        text = "${draft.lowConfidenceCount} low confidence — review below",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.accent
                    )
                }
            }
            Icon(
                Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = tokens.accent,
                modifier = Modifier.size(22.dp)
            )
        }
    }

    if (!draft.warningMessage.isNullOrBlank()) {
        Spacer(Modifier.height(8.dp))
        Surface(
            shape = SquircleShape(12.dp),
            color = tokens.statusWarning.copy(alpha = 0.14f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = draft.warningMessage,
                style = MaterialTheme.typography.bodySmall,
                color = tokens.fgPrimary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    }

    Spacer(Modifier.height(12.dp))

    // Save playlist button (available at any time)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Button(
            onClick = { onSave(editableName) },
            enabled = saveableCount > 0,
            modifier = Modifier.weight(1f),
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = tokens.accent,
                contentColor = tokens.onAccent
            )
        ) {
            Text("Save playlist ($saveableCount)", fontWeight = FontWeight.Bold)
        }
        OutlinedButton(
            onClick = onImportAnother,
            shape = CircleShape,
            border = BorderStroke(1.dp, tokens.hairlineStrong)
        ) {
            Text("New", color = tokens.fgPrimary)
        }
    }

    if (reviewItems.isNotEmpty()) {
        Spacer(Modifier.height(14.dp))
        Text(
            text = "Needs review (${reviewItems.size})",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = tokens.fgPrimary
        )
        Spacer(Modifier.height(8.dp))
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 260.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 8.dp)
        ) {
            itemsIndexed(reviewItems, key = { _, pair -> "${pair.first}_${pair.second.source.sourceId}" }) { _, (origIdx, item) ->
                Surface(
                    shape = SquircleShape(16.dp),
                    color = tokens.bgOverlay,
                    border = BorderStroke(1.dp, tokens.hairlineDefault),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.source.title,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = tokens.fgPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.source.artist,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.fgSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = if (item.status == TrackMatchStatus.LOW_CONFIDENCE) {
                                    tokens.accent.copy(alpha = 0.18f)
                                } else {
                                    tokens.statusWarning.copy(alpha = 0.18f)
                                }
                            ) {
                                Text(
                                    text = if (item.status == TrackMatchStatus.LOW_CONFIDENCE) "Low match" else "Not matched",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (item.status == TrackMatchStatus.LOW_CONFIDENCE) tokens.accent else tokens.statusWarning,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { onRetryTrack(origIdx) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                shape = CircleShape,
                                border = BorderStroke(1.dp, tokens.hairlineStrong)
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(14.dp), tint = tokens.fgPrimary)
                                Spacer(Modifier.width(4.dp))
                                Text("Search again", style = MaterialTheme.typography.labelSmall, color = tokens.fgPrimary)
                            }
                            OutlinedButton(
                                onClick = { onRequestManualOverride(origIdx, item) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                shape = CircleShape,
                                border = BorderStroke(1.dp, tokens.hairlineStrong)
                            ) {
                                Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(14.dp), tint = tokens.accent)
                                Spacer(Modifier.width(4.dp))
                                Text("Paste YT link", style = MaterialTheme.typography.labelSmall, color = tokens.fgPrimary)
                            }
                            TextButton(
                                onClick = { onSkipTrack(origIdx) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text("Skip", style = MaterialTheme.typography.labelSmall, color = tokens.fgTertiary)
                            }
                        }
                    }
                }
            }
        }
    }
}
