package com.example.ui.components

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import com.example.ui.theme.SquircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.SmartPlaylistSize
import com.example.data.local.SmartTimeWindow
import com.example.data.repository.ArtistSuggestion
import com.example.data.repository.SmartArtistOption
import com.example.data.repository.SmartPlaylistEngine
import com.example.data.repository.SmartPlaylistPreview
import com.example.data.repository.SmartPlaylistPreviewTrack
import com.example.model.Track
import com.example.ui.theme.LocalShadeTokens
import java.util.Locale

/**
 * 2-step Smart Playlist Creator Sheet (phone & tablet responsive):
 *  - On phones: vertical sheet flow
 *  - On tablets (>= 600dp): wide two-pane layout (Artist Picker left + Ranking Rules right;
 *    Playlist Name/Summary/Actions left + Editable Preview Track List right)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartPlaylistCreatorSheet(
    pickerArtists: List<SmartArtistOption>,
    searchResults: List<ArtistSuggestion>,
    isSearchingArtists: Boolean,
    artistAvatars: Map<String, String>,
    preview: SmartPlaylistPreview?,
    isGeneratingPreview: Boolean,
    onSearchArtists: (String) -> Unit,
    onGeneratePreview: (
        selectedArtists: List<String>,
        timeWindow: SmartTimeWindow,
        sizeOption: SmartPlaylistSize,
        includeSimilarArtists: Boolean,
        includeFeatured: Boolean
    ) -> Unit,
    onClearPreview: () -> Unit,
    onSave: (
        name: String,
        tracks: List<SmartPlaylistPreviewTrack>,
        selectedArtists: List<String>,
        timeWindow: SmartTimeWindow,
        sizeOption: SmartPlaylistSize,
        includeSimilarArtists: Boolean,
        includeFeatured: Boolean,
        keepUpdated: Boolean,
        downloadForOffline: Boolean
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalShadeTokens.current
    val forestPalette = LocalLargeScreenForestPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val config = LocalConfiguration.current
    val screenWidthDp = config.screenWidthDp
    val screenHeightDp = config.screenHeightDp
    val sheetMaxWidth = if (screenWidthDp >= 720) 920.dp else 640.dp
    val maxSheetContentHeight = (screenHeightDp * 0.84f).coerceAtLeast(360f).dp

    var step by rememberSaveable { mutableStateOf(0) } // 0 = Artist Picker, 1 = Preview
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val selectedArtists = remember { mutableStateListOf<String>() }

    var timeWindow by remember { mutableStateOf(SmartTimeWindow.ALL_TIME) }
    var sizeOption by remember { mutableStateOf(SmartPlaylistSize.TOP_25) }
    var includeFeatured by rememberSaveable { mutableStateOf(true) }
    var includeSimilar by rememberSaveable { mutableStateOf(false) }
    var keepUpdated by rememberSaveable { mutableStateOf(true) }
    var downloadForOffline by rememberSaveable { mutableStateOf(false) }

    var editableName by rememberSaveable { mutableStateOf("") }
    val editableTracks = remember { mutableStateListOf<SmartPlaylistPreviewTrack>() }

    LaunchedEffect(preview) {
        if (preview != null) {
            editableName = preview.autoName
            editableTracks.clear()
            editableTracks.addAll(preview.tracks)
        }
    }

    val hasAnyHistory = remember(pickerArtists) { pickerArtists.any { it.totalPlays > 0 } }

    fun toggleArtist(name: String) {
        val idx = selectedArtists.indexOfFirst { it.equals(name, ignoreCase = true) }
        if (idx >= 0) selectedArtists.removeAt(idx) else selectedArtists.add(name.trim())
    }

    val displayedOptions = remember(searchQuery, pickerArtists, searchResults, artistAvatars) {
        val trimmed = searchQuery.trim()
        if (trimmed.isEmpty()) {
            pickerArtists.map { opt ->
                val resolved = opt.artworkUrl.ifBlank { artistAvatars[opt.name.lowercase(Locale.ROOT)].orEmpty() }
                if (resolved != opt.artworkUrl) opt.copy(artworkUrl = resolved) else opt
            }
        } else {
            val localFiltered = pickerArtists.filter { it.name.contains(trimmed, ignoreCase = true) }
            val existingKeys = localFiltered.mapTo(HashSet()) { it.name.lowercase(Locale.ROOT) }
            val remoteMapped = searchResults
                .filter { it.name.lowercase(Locale.ROOT) !in existingKeys }
                .map { s ->
                    SmartArtistOption(
                        name = s.name,
                        totalPlays = 0,
                        isTopArtist = false,
                        artworkUrl = s.artworkUrl.ifBlank { artistAvatars[s.name.lowercase(Locale.ROOT)].orEmpty() }
                    )
                }
            localFiltered + remoteMapped
        }
    }

    val sheetInnerContent: @Composable () -> Unit = {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = if (forestPalette != null) 20.dp else 0.dp, bottom = 20.dp)
        ) {
            val isTablet = maxWidth >= 600.dp

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxSheetContentHeight)
            ) {
                // Sheet Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(tokens.accentTint),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = tokens.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (step == 0) "Create Smart Playlist" else "Preview Smart Playlist",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = tokens.fgPrimary
                        )
                        Text(
                            text = if (step == 0) {
                                "Pick one or more artists · ranked by recency-weighted plays"
                            } else {
                                "Reorder, pin, or remove tracks before saving"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.fgSecondary
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                if (step == 0) {
                    // ---- STEP 1: ARTIST PICKER & RULES ----
                    if (isTablet) {
                        // Tablet two-pane: Artist Picker (left) + Ranking Rules (right)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false),
                            horizontalArrangement = Arrangement.spacedBy(18.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1.12f)) {
                                if (!hasAnyHistory) {
                                    EmptyHistoryNotice()
                                    Spacer(Modifier.height(10.dp))
                                }
                                ArtistSearchBar(
                                    searchQuery = searchQuery,
                                    isSearchingArtists = isSearchingArtists,
                                    onQueryChange = {
                                        searchQuery = it
                                        onSearchArtists(it)
                                    }
                                )
                                if (selectedArtists.isNotEmpty()) {
                                    Spacer(Modifier.height(10.dp))
                                    SelectedArtistsChipsRow(
                                        selectedArtists = selectedArtists,
                                        onRemove = ::toggleArtist
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f, fill = false),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (searchQuery.isBlank() && displayedOptions.any { it.isTopArtist }) {
                                        item {
                                            Text(
                                                text = "YOUR TOP ARTISTS",
                                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                                                color = tokens.accent
                                            )
                                        }
                                    }
                                    items(displayedOptions.take(24), key = { "pick_${it.name.lowercase(Locale.ROOT)}" }) { option ->
                                        val isSelected = selectedArtists.any { it.equals(option.name, ignoreCase = true) }
                                        SmartArtistPickerRow(
                                            option = option,
                                            isSelected = isSelected,
                                            onClick = { toggleArtist(option.name) }
                                        )
                                    }
                                }
                            }

                            Surface(
                                modifier = Modifier.weight(0.88f),
                                shape = SquircleShape(20.dp),
                                color = forestPalette?.glassSurfaceElevated ?: tokens.bgElevated,
                                border = BorderStroke(1.dp, forestPalette?.glassBorder ?: tokens.hairlineSubtle)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .padding(16.dp)
                                        .verticalScroll(rememberScrollState())
                                ) {
                                    Text(
                                        text = "RANKING & RULES",
                                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                                        color = forestPalette?.sageAccent ?: tokens.accent
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    SmartRankingRulesControls(
                                        timeWindow = timeWindow,
                                        onTimeWindowChange = { timeWindow = it },
                                        sizeOption = sizeOption,
                                        onSizeOptionChange = { sizeOption = it },
                                        includeFeatured = includeFeatured,
                                        onIncludeFeaturedChange = { includeFeatured = it },
                                        includeSimilar = includeSimilar,
                                        onIncludeSimilarChange = { includeSimilar = it },
                                        keepUpdated = keepUpdated,
                                        onKeepUpdatedChange = { keepUpdated = it }
                                    )
                                }
                            }
                        }
                    } else {
                        // Compact phone layout
                        if (!hasAnyHistory) {
                            EmptyHistoryNotice()
                            Spacer(Modifier.height(10.dp))
                        }
                        ArtistSearchBar(
                            searchQuery = searchQuery,
                            isSearchingArtists = isSearchingArtists,
                            onQueryChange = {
                                searchQuery = it
                                onSearchArtists(it)
                            }
                        )
                        if (selectedArtists.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            SelectedArtistsChipsRow(
                                selectedArtists = selectedArtists,
                                onRemove = ::toggleArtist
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (searchQuery.isBlank() && displayedOptions.any { it.isTopArtist }) {
                                item {
                                    Text(
                                        text = "YOUR TOP ARTISTS",
                                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                                        color = tokens.accent
                                    )
                                }
                            }
                            items(displayedOptions.take(20), key = { "pick_${it.name.lowercase(Locale.ROOT)}" }) { option ->
                                val isSelected = selectedArtists.any { it.equals(option.name, ignoreCase = true) }
                                SmartArtistPickerRow(
                                    option = option,
                                    isSelected = isSelected,
                                    onClick = { toggleArtist(option.name) }
                                )
                            }
                            item {
                                Spacer(Modifier.height(8.dp))
                                HorizontalDivider(color = tokens.hairlineSubtle)
                                Spacer(Modifier.height(10.dp))
                                SmartRankingRulesControls(
                                    timeWindow = timeWindow,
                                    onTimeWindowChange = { timeWindow = it },
                                    sizeOption = sizeOption,
                                    onSizeOptionChange = { sizeOption = it },
                                    includeFeatured = includeFeatured,
                                    onIncludeFeaturedChange = { includeFeatured = it },
                                    includeSimilar = includeSimilar,
                                    onIncludeSimilarChange = { includeSimilar = it },
                                    keepUpdated = keepUpdated,
                                    onKeepUpdatedChange = { keepUpdated = it }
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Button(
                            onClick = {
                                step = 1
                                onGeneratePreview(
                                    selectedArtists.toList(),
                                    timeWindow,
                                    sizeOption,
                                    includeSimilar,
                                    includeFeatured
                                )
                            },
                            enabled = selectedArtists.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tokens.accent,
                                contentColor = tokens.onAccent
                            ),
                            shape = CircleShape,
                            modifier = Modifier
                                .then(if (isTablet) Modifier.widthIn(min = 280.dp, max = 420.dp) else Modifier.fillMaxWidth())
                                .height(48.dp)
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (selectedArtists.isEmpty()) {
                                    "Select 1 or more artists"
                                } else {
                                    "Preview Playlist (${selectedArtists.size} artist${if (selectedArtists.size > 1) "s" else ""})"
                                },
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                } else {
                    // ---- STEP 2: PREVIEW BEFORE SAVING ----
                    if (isGeneratingPreview) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(if (isTablet) 300.dp else 220.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(color = tokens.accent)
                                Text(
                                    text = "Ranking your listens & filling tracks...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.fgSecondary
                                )
                            }
                        }
                    } else if (isTablet) {
                        // Tablet two-pane preview: Details & Save (left) + Editable Track List (right)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false),
                            horizontalArrangement = Arrangement.spacedBy(18.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Surface(
                                modifier = Modifier.weight(0.75f),
                                shape = SquircleShape(20.dp),
                                color = tokens.bgElevated,
                                border = BorderStroke(1.dp, tokens.hairlineSubtle)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .padding(16.dp)
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    OutlinedTextField(
                                        value = editableName,
                                        onValueChange = { editableName = it },
                                        label = { Text("Playlist name") },
                                        singleLine = true,
                                        shape = SquircleShape(14.dp),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = tokens.accent,
                                            unfocusedBorderColor = tokens.hairlineDefault,
                                            focusedTextColor = tokens.fgPrimary,
                                            unfocusedTextColor = tokens.fgPrimary
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Text(
                                        text = "${editableTracks.size} tracks · ${timeWindow.label} · ${if (keepUpdated) "Auto-updates weekly" else "One-time snapshot"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.fgSecondary
                                    )
                                    if ((preview?.skippedUnavailableCount ?: 0) > 0) {
                                        Text(
                                            text = "Skipped ${preview?.skippedUnavailableCount} unavailable track(s).",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = tokens.fgTertiary
                                        )
                                    }
                                    DownloadForOfflineRow(
                                        checked = downloadForOffline,
                                        onCheckedChange = { downloadForOffline = it }
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = { step = 0 },
                                            shape = CircleShape,
                                            border = BorderStroke(1.dp, tokens.hairlineStrong),
                                            modifier = Modifier.weight(0.42f).height(46.dp)
                                        ) {
                                            Text("Back", color = tokens.fgPrimary)
                                        }
                                        Button(
                                            onClick = {
                                                onSave(
                                                    editableName,
                                                    editableTracks.toList(),
                                                    selectedArtists.toList(),
                                                    timeWindow,
                                                    sizeOption,
                                                    includeSimilar,
                                                    includeFeatured,
                                                    keepUpdated,
                                                    downloadForOffline
                                                )
                                                onDismiss()
                                            },
                                            enabled = editableTracks.isNotEmpty(),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = tokens.accent,
                                                contentColor = tokens.onAccent
                                            ),
                                            shape = CircleShape,
                                            modifier = Modifier.weight(0.58f).height(46.dp)
                                        ) {
                                            Text("Save (${editableTracks.size})", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }

                            Box(modifier = Modifier.weight(1.25f)) {
                                PreviewTracksList(
                                    editableTracks = editableTracks,
                                    maxHeightDp = (screenHeightDp * 0.62f).toInt().coerceIn(220, 460)
                                )
                            }
                        }
                    } else {
                        // Compact phone preview
                        OutlinedTextField(
                            value = editableName,
                            onValueChange = { editableName = it },
                            label = { Text("Playlist name") },
                            singleLine = true,
                            shape = SquircleShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = tokens.accent,
                                unfocusedBorderColor = tokens.hairlineDefault,
                                focusedTextColor = tokens.fgPrimary,
                                unfocusedTextColor = tokens.fgPrimary
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        if ((preview?.skippedUnavailableCount ?: 0) > 0) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Skipped ${preview?.skippedUnavailableCount} unavailable track(s).",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.fgTertiary
                            )
                        }

                        Spacer(Modifier.height(10.dp))

                        PreviewTracksList(
                            editableTracks = editableTracks,
                            maxHeightDp = 320
                        )

                        Spacer(Modifier.height(10.dp))

                        DownloadForOfflineRow(
                            checked = downloadForOffline,
                            onCheckedChange = { downloadForOffline = it }
                        )

                        Spacer(Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { step = 0 },
                                shape = CircleShape,
                                border = BorderStroke(1.dp, tokens.hairlineStrong),
                                modifier = Modifier.weight(0.4f).height(46.dp)
                            ) {
                                Text("Back", color = tokens.fgPrimary)
                            }
                            Button(
                                onClick = {
                                    onSave(
                                        editableName,
                                        editableTracks.toList(),
                                        selectedArtists.toList(),
                                        timeWindow,
                                        sizeOption,
                                        includeSimilar,
                                        includeFeatured,
                                        keepUpdated,
                                        downloadForOffline
                                    )
                                    onDismiss()
                                },
                                enabled = editableTracks.isNotEmpty(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = forestPalette?.sageAccent ?: tokens.accent,
                                    contentColor = forestPalette?.onPlayButton ?: tokens.onAccent
                                ),
                                shape = CircleShape,
                                modifier = Modifier.weight(0.6f).height(46.dp)
                            ) {
                                Text("Save (${editableTracks.size})", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }

    if (forestPalette != null) {
        Dialog(
            onDismissRequest = {
                onClearPreview()
                onDismiss()
            },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(max = 780.dp)
                    .fillMaxWidth(0.92f)
                    .heightIn(max = 640.dp),
                shape = SquircleShape(28.dp),
                color = forestPalette.bgTop,
                border = BorderStroke(1.dp, forestPalette.glassBorder),
                shadowElevation = 22.dp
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
                    sheetInnerContent()
                }
            }
        }
    } else {
        ModalBottomSheet(
            onDismissRequest = {
                onClearPreview()
                onDismiss()
            },
            sheetState = sheetState,
            sheetMaxWidth = sheetMaxWidth,
            shape = SquircleShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = tokens.accentBackground.bgBottom,
            contentColor = tokens.fgPrimary,
            dragHandle = null
        ) {
            Column(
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
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(top = 12.dp, bottom = 10.dp)
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(tokens.fgTertiary.copy(alpha = 0.36f))
                )
                sheetInnerContent()
            }
        }
    }
}

@Composable
private fun EmptyHistoryNotice() {
    val tokens = LocalShadeTokens.current
    Surface(
        shape = SquircleShape(14.dp),
        color = tokens.accentTintSoft,
        border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.3f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Rounded.Info, contentDescription = null, tint = tokens.accent, modifier = Modifier.size(16.dp))
            Text(
                text = "Listen a bit first to rank your plays — or pick artists below to start with Suggested tracks.",
                style = MaterialTheme.typography.bodySmall,
                color = tokens.fgPrimary
            )
        }
    }
}

@Composable
private fun ArtistSearchBar(
    searchQuery: String,
    isSearchingArtists: Boolean,
    onQueryChange: (String) -> Unit
) {
    val tokens = LocalShadeTokens.current
    val forestPalette = LocalLargeScreenForestPalette.current
    OutlinedTextField(
        value = searchQuery,
        onValueChange = onQueryChange,
        placeholder = { Text("Search artists...", color = forestPalette?.secondaryText ?: tokens.fgTertiary) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = forestPalette?.secondaryText ?: tokens.fgSecondary) },
        trailingIcon = {
            when {
                isSearchingArtists -> CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = forestPalette?.sageAccent ?: tokens.accent
                )
                searchQuery.isNotEmpty() -> IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = forestPalette?.secondaryText ?: tokens.fgSecondary)
                }
            }
        },
        singleLine = true,
        shape = CircleShape,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = forestPalette?.glassSurfaceElevated
                ?: if (tokens.isDark) Color.White.copy(alpha = 0.06f) else tokens.bgElevated,
            unfocusedContainerColor = forestPalette?.glassSurfaceElevated
                ?: if (tokens.isDark) Color.White.copy(alpha = 0.06f) else tokens.bgElevated,
            focusedBorderColor = forestPalette?.glassBorderActive ?: tokens.accent,
            unfocusedBorderColor = forestPalette?.glassBorder
                ?: if (tokens.isDark) Color.White.copy(alpha = 0.11f) else tokens.hairlineSubtle,
            focusedTextColor = forestPalette?.titleText ?: tokens.fgPrimary,
            unfocusedTextColor = forestPalette?.titleText ?: tokens.fgPrimary
        ),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun SelectedArtistsChipsRow(
    selectedArtists: List<String>,
    onRemove: (String) -> Unit
) {
    val tokens = LocalShadeTokens.current
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(selectedArtists, key = { "sel_smart_$it" }) { artist ->
            Surface(
                modifier = Modifier.clickable { onRemove(artist) },
                shape = CircleShape,
                color = tokens.accentTint,
                border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.55f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(artist, style = MaterialTheme.typography.labelMedium, color = tokens.accent)
                    Icon(Icons.Rounded.Close, contentDescription = "Remove", tint = tokens.accent, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

@Composable
private fun SmartRankingRulesControls(
    timeWindow: SmartTimeWindow,
    onTimeWindowChange: (SmartTimeWindow) -> Unit,
    sizeOption: SmartPlaylistSize,
    onSizeOptionChange: (SmartPlaylistSize) -> Unit,
    includeFeatured: Boolean,
    onIncludeFeaturedChange: (Boolean) -> Unit,
    includeSimilar: Boolean,
    onIncludeSimilarChange: (Boolean) -> Unit,
    keepUpdated: Boolean,
    onKeepUpdatedChange: (Boolean) -> Unit
) {
    val tokens = LocalShadeTokens.current
    val forestPalette = LocalLargeScreenForestPalette.current
    Text(
        text = "Recency window",
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        color = forestPalette?.titleText ?: tokens.fgPrimary
    )
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SmartTimeWindow.entries.forEach { w ->
            val active = timeWindow == w
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .clickable { onTimeWindowChange(w) },
                shape = CircleShape,
                color = if (active) (forestPalette?.sageAccentSoft ?: tokens.accent) else (forestPalette?.glassSurface ?: tokens.bgRaised),
                border = BorderStroke(
                    1.dp,
                    if (active) (forestPalette?.glassBorderActive ?: tokens.accent) else (forestPalette?.glassBorder ?: tokens.hairlineSubtle)
                )
            ) {
                Box(
                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = w.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (active) (forestPalette?.titleText ?: tokens.onAccent) else (forestPalette?.secondaryText ?: tokens.fgSecondary),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }

    Spacer(Modifier.height(12.dp))

    Text(
        text = "Playlist length",
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        color = forestPalette?.titleText ?: tokens.fgPrimary
    )
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SmartPlaylistSize.entries.forEach { sz ->
            val active = sizeOption == sz
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .clickable { onSizeOptionChange(sz) },
                shape = CircleShape,
                color = if (active) (forestPalette?.sageAccentSoft ?: tokens.accent) else (forestPalette?.glassSurface ?: tokens.bgRaised),
                border = BorderStroke(
                    1.dp,
                    if (active) (forestPalette?.glassBorderActive ?: tokens.accent) else (forestPalette?.glassBorder ?: tokens.hairlineSubtle)
                )
            ) {
                Box(
                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = sz.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (active) (forestPalette?.titleText ?: tokens.onAccent) else (forestPalette?.secondaryText ?: tokens.fgSecondary),
                        maxLines = 1
                    )
                }
            }
        }
    }

    Spacer(Modifier.height(10.dp))

    SmartOptionSwitchRow(
        title = "Include featured tracks",
        subtitle = "Count songs where the artist is featured",
        checked = includeFeatured,
        onCheckedChange = onIncludeFeaturedChange
    )
    SmartOptionSwitchRow(
        title = "Include similar artists",
        subtitle = "Blend discovery tracks from similar artists",
        checked = includeSimilar,
        onCheckedChange = onIncludeSimilarChange
    )
    SmartOptionSwitchRow(
        title = "Keep updated weekly",
        subtitle = "Re-rank automatically every week (off = snapshot)",
        checked = keepUpdated,
        onCheckedChange = onKeepUpdatedChange
    )
}

@Composable
private fun PreviewTracksList(
    editableTracks: androidx.compose.runtime.snapshots.SnapshotStateList<SmartPlaylistPreviewTrack>,
    maxHeightDp: Int
) {
    val tokens = LocalShadeTokens.current
    if (editableTracks.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 32.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No tracks found for this selection. Try another artist or turn on Similar Artists.",
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.fgSecondary
            )
        }
        return
    }
    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = maxHeightDp.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        itemsIndexed(editableTracks, key = { _, item -> "prev_${item.track.id}" }) { index, item ->
            Surface(
                shape = SquircleShape(14.dp),
                color = tokens.bgElevated,
                border = BorderStroke(
                    1.dp,
                    if (item.isPinned) tokens.accent.copy(alpha = 0.5f) else tokens.hairlineSubtle
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${index + 1}",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (item.isPinned) tokens.accent else tokens.fgTertiary,
                        modifier = Modifier.width(24.dp)
                    )
                    ShadeArtwork(
                        url = item.track.artworkUrl,
                        title = item.track.title,
                        size = 40.dp,
                        cornerRadius = 8.dp,
                        source = item.track.source
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.track.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = tokens.fgPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = item.track.artist,
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.fgSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Surface(
                                shape = CircleShape,
                                color = if (item.isSuggested) tokens.secondaryContainer else tokens.accentTint
                            ) {
                                Text(
                                    text = if (item.isSuggested) "Suggested" else "${item.validPlayCount} play${if (item.validPlayCount == 1) "" else "s"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (item.isSuggested) tokens.onSecondaryContainer else tokens.accent,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = { editableTracks[index] = item.copy(isPinned = !item.isPinned) },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PushPin,
                            contentDescription = if (item.isPinned) "Unlock position" else "Lock position",
                            tint = if (item.isPinned) tokens.accent else tokens.fgTertiary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    if (index > 0) {
                        IconButton(
                            onClick = {
                                val moved = editableTracks.removeAt(index)
                                editableTracks.add(index - 1, moved)
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up", tint = tokens.fgSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                    if (index < editableTracks.lastIndex) {
                        IconButton(
                            onClick = {
                                val moved = editableTracks.removeAt(index)
                                editableTracks.add(index + 1, moved)
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down", tint = tokens.fgSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                    IconButton(
                        onClick = { editableTracks.removeAt(index) },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Remove", tint = tokens.fgTertiary, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadForOfflineRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val tokens = LocalShadeTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SquircleShape(12.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(checkedColor = tokens.accent, checkmarkColor = tokens.onAccent)
        )
        Icon(Icons.Rounded.Download, contentDescription = null, tint = tokens.accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            text = "Download for offline when saved",
            style = MaterialTheme.typography.bodySmall,
            color = tokens.fgPrimary
        )
    }
}

@Composable
private fun SmartArtistPickerRow(
    option: SmartArtistOption,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val tokens = LocalShadeTokens.current
    val forestPalette = LocalLargeScreenForestPalette.current
    val initials = remember(option.name) {
        option.name.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }.ifEmpty { "?" }
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SquircleShape(14.dp))
            .clickable(onClick = onClick),
        shape = SquircleShape(14.dp),
        color = if (isSelected) {
            forestPalette?.sageAccentSoft ?: tokens.accentTint
        } else {
            forestPalette?.glassSurfaceElevated
                ?: if (tokens.isDark) Color.White.copy(alpha = 0.06f) else tokens.bgElevated
        },
        border = BorderStroke(
            1.dp,
            if (isSelected) {
                forestPalette?.glassBorderActive ?: tokens.accent
            } else {
                forestPalette?.glassBorder
                    ?: if (tokens.isDark) Color.White.copy(alpha = 0.11f) else tokens.hairlineSubtle
            }
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (option.artworkUrl.isNotBlank()) {
                ShadeArtwork(
                    url = option.artworkUrl,
                    title = option.name,
                    size = 42.dp,
                    cornerRadius = 21.dp
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(tokens.bgOverlay),
                    contentAlignment = Alignment.Center
                ) {
                    Text(initials, style = MaterialTheme.typography.labelLarge, color = tokens.fgPrimary)
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = option.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isSelected) tokens.accent else tokens.fgPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (option.totalPlays > 0) {
                    Text(
                        text = "${option.totalPlays} valid listen${if (option.totalPlays == 1) "" else "s"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.fgSecondary
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) tokens.accent else Color.Transparent)
                    .border(1.5.dp, if (isSelected) tokens.accent else tokens.hairlineStrong, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = tokens.onAccent, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun SmartOptionSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val tokens = LocalShadeTokens.current
    val forestPalette = LocalLargeScreenForestPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = forestPalette?.titleText ?: tokens.fgPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = forestPalette?.secondaryText ?: tokens.fgTertiary)
        }
        LiquidGlassToggle(
            checked = checked,
            onCheckedChange = onCheckedChange,
            checkedTrackColor = forestPalette?.sageAccent ?: tokens.accent
        )
    }
}

/**
 * Visual Share Card dialog ("My Top N [Artist] Songs") with tablet-scaled preview and one-tap Android share.
 */
@Composable
fun SmartPlaylistShareCardDialog(
    playlistName: String,
    selectedArtists: List<String>,
    tracks: List<Track>,
    playCounts: Map<String, Int>,
    onDismiss: () -> Unit
) {
    val tokens = LocalShadeTokens.current
    val context = LocalContext.current
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600
    val previewCount = if (isTablet) 7 else 5
    val artistLabel = when (selectedArtists.size) {
        0 -> playlistName
        1 -> selectedArtists[0]
        2 -> "${selectedArtists[0]} & ${selectedArtists[1]}"
        else -> "${selectedArtists[0]} & more"
    }
    val cardTitle = "My Top ${tracks.size} $artistLabel Songs"

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.bgRaised,
        modifier = Modifier.widthIn(max = 520.dp),
        title = null,
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(SquircleShape(20.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                tokens.accent.copy(alpha = 0.25f),
                                tokens.bgSunken
                            )
                        )
                    )
                    .border(1.dp, tokens.accent.copy(alpha = 0.4f), SquircleShape(20.dp))
                    .padding(if (isTablet) 20.dp else 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    PlaylistCoverBanner(
                        tracks = tracks,
                        modifier = Modifier.size(if (isTablet) 80.dp else 64.dp),
                        cornerRadius = 16.dp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "JELLYBEAT SMART PLAYLIST",
                            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.9.sp),
                            color = tokens.accent
                        )
                        Text(
                            text = cardTitle,
                            style = (if (isTablet) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium)
                                .copy(fontWeight = FontWeight.Bold),
                            color = tokens.fgPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                HorizontalDivider(color = tokens.hairlineSubtle)
                tracks.take(previewCount).forEachIndexed { idx, track ->
                    val plays = playCounts[track.id] ?: 0
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${idx + 1}.",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = tokens.accent,
                            modifier = Modifier.width(22.dp)
                        )
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = tokens.fgPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (plays > 0) {
                            Text(
                                text = "$plays×",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.fgSecondary
                            )
                        }
                    }
                }
                if (tracks.size > previewCount) {
                    Text(
                        text = "+${tracks.size - previewCount} more tracks",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.fgTertiary
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val shareText = SmartPlaylistEngine.buildShareCardText(
                        playlistName = playlistName,
                        selectedArtists = selectedArtists,
                        tracks = tracks,
                        playCounts = playCounts
                    )
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, cardTitle)
                        putExtra(Intent.EXTRA_TEXT, shareText)
                    }
                    context.startActivity(Intent.createChooser(intent, "Share Smart Playlist"))
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = tokens.accent, contentColor = tokens.onAccent),
                shape = CircleShape
            ) {
                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Share")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = tokens.fgSecondary)
            }
        }
    )
}
