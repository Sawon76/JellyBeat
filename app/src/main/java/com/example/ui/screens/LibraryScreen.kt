package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import com.example.ui.theme.SquircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.ThumbDownOffAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.audio.PlaybackUiState
import com.example.data.local.PlaylistEntity
import com.example.data.local.SmartPlaylistConfig
import com.example.data.local.SmartPlaylistSize
import com.example.data.local.SmartTimeWindow
import com.example.data.remote.DownloadStatus
import com.example.data.remote.DownloadTaskState
import com.example.data.repository.ArtistSuggestion
import com.example.data.repository.SmartArtistOption
import com.example.data.repository.SmartPlaylistPreview
import com.example.data.repository.SmartPlaylistPreviewTrack
import com.example.model.Track
import com.example.ui.ArriveSessionUiState
import com.example.ui.components.ExpressiveTopHeaderBar
import com.example.ui.components.formatArriveCountdown
import com.example.ui.components.LiquidGlassFrostedSheet
import com.example.ui.components.LocalLargeScreenForestPalette
import com.example.ui.components.MUSIC_CARD_GAP
import com.example.ui.components.MusicCard
import com.example.ui.components.PlaylistCoverBanner
import com.example.ui.components.ShadeArtwork
import com.example.ui.components.SmartPlaylistCreatorSheet
import com.example.ui.components.ShareJellyBeatPlaylistSheet
import com.example.ui.components.SmartPlaylistShareCardDialog
import com.example.ui.components.TrackListRow
import com.example.ui.theme.LocalShadeTokens

private const val FAVORITES_PLAYLIST_ID = -1001L

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    likedTracks: List<Track>,
    likedTrackIds: Set<String>,
    downloadedTracks: List<Track>,
    downloadedTrackIds: Set<String>,
    downloadedTotalBytes: Long,
    activeDownloads: Map<String, DownloadTaskState>,
    playlists: List<PlaylistEntity>,
    playlistTracks: Map<Long, List<Track>>,
    localTracks: List<Track>,
    playback: PlaybackUiState,
    smartDownloadReasons: Map<String, String> = emptyMap(),
    pinnedSmartTrackIds: Set<String> = emptySet(),
    smartDownloadsEnabled: Boolean = false,
    smartDownloadsCount: Int = 20,
    eqEnabled: Boolean = false,
    smartPlaylistConfigs: Map<Long, SmartPlaylistConfig> = emptyMap(),
    smartArtistOptions: List<SmartArtistOption> = emptyList(),
    artistSearchResults: List<ArtistSuggestion> = emptyList(),
    isSearchingArtists: Boolean = false,
    artistAvatars: Map<String, String> = emptyMap(),
    smartPlaylistPreview: SmartPlaylistPreview? = null,
    isGeneratingSmartPreview: Boolean = false,
    onOpenSmartPlaylistCreator: () -> Unit = {},
    onSearchArtists: (String) -> Unit = {},
    onGenerateSmartPreview: (List<String>, SmartTimeWindow, SmartPlaylistSize, Boolean, Boolean) -> Unit = { _, _, _, _, _ -> },
    onClearSmartPreview: () -> Unit = {},
    onSaveSmartPlaylist: (String, List<SmartPlaylistPreviewTrack>, List<String>, SmartTimeWindow, SmartPlaylistSize, Boolean, Boolean, Boolean, Boolean) -> Unit = { _, _, _, _, _, _, _, _, _ -> },
    onToggleSmartKeepUpdated: (Long, Boolean) -> Unit = { _, _ -> },
    onToggleSmartPinTrack: (Long, String, Int) -> Unit = { _, _, _ -> },
    onRefreshSmartPlaylist: (Long) -> Unit = {},
    onPlayWeightedShuffle: (List<Track>, Map<String, Int>) -> Unit = { _, _ -> },
    onPlayTrack: (Track, List<Track>) -> Unit,
    onPlayCollectionTrack: (Track, List<Track>) -> Unit,
    onTogglePlayPause: () -> Unit = {},
    onDislikeFromPlaylist: (Track, Long) -> Unit = { _, _ -> },
    onPlayNextPlaylist: (List<Track>, String) -> Unit = { _, _ -> },
    onAddPlaylistToQueue: (List<Track>, String) -> Unit = { _, _ -> },
    onToggleLike: (Track) -> Unit,
    onTrackMore: (Track) -> Unit,
    onCreatePlaylist: (String, String) -> Unit,
    onDeletePlaylist: (Long) -> Unit,
    onDownloadBatch: (List<Track>, String) -> Unit,
    onCancelDownload: (String) -> Unit,
    onRemoveDownload: (Track) -> Unit,
    onImportLocalUris: (List<Uri>) -> Unit,
    onRemoveLocalFile: (String) -> Unit,
    onEnableSmartDownloads: (Int) -> Unit = {},
    onOpenStats: () -> Unit = {},
    onOpenListenIdentify: () -> Unit = {},
    onOpenImportPlaylist: () -> Unit = {},
    onOpenOfflineImportPlaylist: () -> Unit = {},
    currentUserName: String = "",
    onOpenEqualizer: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    hasAppUpdate: Boolean = false,
    openCreatePlaylistNonce: Int = 0,
    arriveSessionState: ArriveSessionUiState = ArriveSessionUiState(),
    onOpenArriveWithMusic: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    val forestPalette = LocalLargeScreenForestPalette.current
    val safeTab = selectedTab.coerceIn(0, 2)
    var showCreateDialog by remember { mutableStateOf(false) }
    LaunchedEffect(openCreatePlaylistNonce) {
        if (openCreatePlaylistNonce > 0) {
            onSelectTab(0)
            showCreateDialog = true
        }
    }
    var showSmartPlaylistCreator by remember { mutableStateOf(false) }
    var shareCardPlaylistId by remember { mutableStateOf<Long?>(null) }
    var shareSheetPlaylistId by remember { mutableStateOf<Long?>(null) }
    var showSmartDownloadSetupDialog by remember { mutableStateOf(false) }
    var openedPlaylistId by remember { mutableStateOf<Long?>(null) }
    var sortByName by rememberSaveable { mutableStateOf(false) }
    var sortAscending by rememberSaveable { mutableStateOf(false) }

    val favoritesPlaylist = remember {
        PlaylistEntity(
            id = FAVORITES_PLAYLIST_ID,
            name = "Favorites",
            description = "Your favorite songs",
            createdAt = Long.MAX_VALUE
        )
    }

    val sortedPlaylists = remember(playlists, sortByName, sortAscending) {
        val base = if (sortByName) {
            playlists.sortedBy { it.name.lowercase() }
        } else {
            playlists.sortedBy { it.createdAt }
        }
        if (sortAscending) base else base.reversed()
    }

    val displayPlaylists = remember(favoritesPlaylist, sortedPlaylists) {
        listOf(favoritesPlaylist) + sortedPlaylists
    }

    val smartDownloadsPlaylist = remember(playlists) {
        playlists.firstOrNull { it.name.equals("Smart Downloads", ignoreCase = true) }
    }
    val smartDownloadTracks = remember(smartDownloadsPlaylist, playlistTracks) {
        smartDownloadsPlaylist?.let { playlistTracks[it.id].orEmpty() }.orEmpty()
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onImportLocalUris(uris)
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
    ) {
        val isTablet = maxWidth >= 600.dp
        val isWideTablet = maxWidth >= 760.dp
        val playlistColumns = when {
            maxWidth >= 920.dp -> 4
            maxWidth >= 600.dp -> 3
            else -> 2
        }
        val sidePad = if (isTablet) 26.dp else 18.dp

        Column(modifier = Modifier.fillMaxSize()) {
            if (forestPalette != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = sidePad, end = sidePad, top = 18.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Your Library",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Normal,
                            fontSize = 26.sp
                        ),
                        color = forestPalette.titleText
                    )
                }
            } else {
                ExpressiveTopHeaderBar(
                    title = "Library",
                    eqEnabled = eqEnabled,
                    onStatsClick = null,
                    onListenIdentifyClick = onOpenListenIdentify,
                    onEqualizerClick = onOpenEqualizer,
                    onSettingsClick = onOpenSettings,
                    showSettingsUpdateBadge = hasAppUpdate
                )
            }

            // Persistent Navigation Pills: 3-column single row on wide tablets, 1 + 2 rows on phones
            if (isWideTablet) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = sidePad, end = sidePad, top = 4.dp, bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LibraryShortcutPill(
                        icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                        label = "Playlists",
                        count = displayPlaylists.size,
                        isSelected = safeTab == 0,
                        onClick = { onSelectTab(0) },
                        modifier = Modifier.weight(1f).testTag("library_tab_0")
                    )
                    LibraryShortcutPill(
                        icon = Icons.Rounded.AutoAwesome,
                        label = "Smart Download",
                        count = if (smartDownloadsEnabled) smartDownloadTracks.size else 0,
                        isSelected = safeTab == 1,
                        onClick = {
                            if (!smartDownloadsEnabled) {
                                showSmartDownloadSetupDialog = true
                            } else {
                                onSelectTab(1)
                            }
                        },
                        modifier = Modifier.weight(1f).testTag("library_smart_download_pill")
                    )
                    LibraryShortcutPill(
                        icon = Icons.Rounded.FolderOpen,
                        label = "Local Files",
                        count = localTracks.size,
                        isSelected = safeTab == 2,
                        onClick = { onSelectTab(2) },
                        modifier = Modifier.weight(1f).testTag("library_tab_2")
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = sidePad, end = sidePad, top = 4.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LibraryShortcutPill(
                        icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                        label = "Playlists",
                        count = displayPlaylists.size,
                        isSelected = safeTab == 0,
                        onClick = { onSelectTab(0) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("library_tab_0")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        LibraryShortcutPill(
                            icon = Icons.Rounded.AutoAwesome,
                            label = "Smart Download",
                            count = if (smartDownloadsEnabled) smartDownloadTracks.size else 0,
                            isSelected = safeTab == 1,
                            onClick = {
                                if (!smartDownloadsEnabled) {
                                    showSmartDownloadSetupDialog = true
                                } else {
                                    onSelectTab(1)
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("library_smart_download_pill")
                        )
                        LibraryShortcutPill(
                            icon = Icons.Rounded.FolderOpen,
                            label = "Local Files",
                            count = localTracks.size,
                            isSelected = safeTab == 2,
                            onClick = { onSelectTab(2) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("library_tab_2")
                        )
                    }
                }
            }

            // "Arrive with music" quick action bar (responsive on phone & tablet)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = sidePad, end = sidePad, bottom = 10.dp)
                    .clip(SquircleShape(16.dp))
                    .clickable(onClick = onOpenArriveWithMusic),
                shape = SquircleShape(16.dp),
                color = if (arriveSessionState.isActive) {
                    tokens.accent.copy(alpha = 0.18f)
                } else {
                    forestPalette?.glassSurfaceElevated
                        ?: if (tokens.isDark) Color.White.copy(alpha = 0.07f) else tokens.bgRaised
                },
                border = BorderStroke(
                    1.dp,
                    if (arriveSessionState.isActive) tokens.accent.copy(alpha = 0.45f)
                    else forestPalette?.glassBorder ?: tokens.hairlineSubtle
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Flag,
                            contentDescription = null,
                            tint = tokens.accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (arriveSessionState.isActive) {
                                "Arriving in ${formatArriveCountdown(arriveSessionState.remainingSec)}"
                            } else {
                                "Arrive with music"
                            },
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = forestPalette?.titleText ?: tokens.fgPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = if (arriveSessionState.isActive) "Adjust" else "Plan trip",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = tokens.accent
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(
                    start = sidePad,
                    end = sidePad,
                    top = 2.dp,
                    bottom = if (forestPalette != null) 88.dp else 156.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (safeTab) {
                    // PLAYLISTS
                    0 -> {
                        // Row 1: "Playlists" heading + compact glass sort controls; Row 2: equal-width single-line action pills
                        item {
                            val glassFill = forestPalette?.glassSurfaceElevated
                                ?: if (tokens.isDark) Color.White.copy(alpha = 0.075f) else tokens.bgRaised.copy(alpha = 0.85f)
                            val glassBorder = forestPalette?.glassBorder
                                ?: if (tokens.isDark) Color.White.copy(alpha = 0.13f) else tokens.hairlineDefault
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Playlists",
                                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                    color = tokens.fgPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                Surface(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { sortByName = !sortByName },
                                    shape = CircleShape,
                                    color = glassFill,
                                    border = BorderStroke(1.dp, glassBorder)
                                ) {
                                    Text(
                                        text = if (sortByName) "Name" else "Date added",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = tokens.fgPrimary.copy(alpha = 0.85f),
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                    )
                                }
                                Surface(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .clickable { sortAscending = !sortAscending },
                                    shape = CircleShape,
                                    color = glassFill,
                                    border = BorderStroke(1.dp, glassBorder)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (sortAscending) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = "Toggle sort order",
                                            tint = tokens.fgPrimary.copy(alpha = 0.85f),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(CircleShape)
                                        .clickable(onClick = onOpenImportPlaylist)
                                        .testTag("library_import_playlist_button"),
                                    shape = CircleShape,
                                    color = glassFill,
                                    border = BorderStroke(1.dp, glassBorder)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Download,
                                            contentDescription = null,
                                            tint = tokens.fgPrimary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = "Import",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                            color = forestPalette?.titleText ?: tokens.fgPrimary,
                                            maxLines = 1
                                        )
                                    }
                                }
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(CircleShape)
                                        .clickable {
                                            onOpenSmartPlaylistCreator()
                                            showSmartPlaylistCreator = true
                                        }
                                        .testTag("library_smart_playlist_button"),
                                    shape = CircleShape,
                                    color = forestPalette?.sageAccentSoft ?: tokens.accent.copy(alpha = if (tokens.isDark) 0.16f else 0.14f),
                                    border = BorderStroke(1.dp, forestPalette?.glassBorderActive ?: tokens.accent.copy(alpha = 0.45f))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.AutoAwesome,
                                            contentDescription = null,
                                            tint = tokens.accent,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = "Smart",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                            color = tokens.accent,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }

                        val activeList = activeDownloads.values.toList()
                        if (activeList.isNotEmpty()) {
                            item {
                                Text(
                                    text = "Downloading (${activeList.size})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = tokens.accent,
                                    modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)
                                )
                            }
                            items(activeList, key = { "dl_${it.trackId}" }) { task ->
                                ActiveDownloadCard(
                                    task = task,
                                    onCancel = { onCancelDownload(task.trackId) }
                                )
                            }
                        }

                        val rows = displayPlaylists.chunked(playlistColumns)
                        items(rows, key = { row -> "pl_row_${playlistColumns}_${row.first().id}" }) { rowPlaylists ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(MUSIC_CARD_GAP)
                            ) {
                                rowPlaylists.forEach { pl ->
                                    val isFavorites = pl.id == FAVORITES_PLAYLIST_ID
                                    val tracks = if (isFavorites) likedTracks else playlistTracks[pl.id].orEmpty()
                                    val isPlaylistCurrent = tracks.any { it.id == playback.currentTrack?.id }
                                    val isPlaylistPlaying = isPlaylistCurrent && playback.isPlaying
                                    val collageUrls = tracks.mapNotNull { it.artworkUrl.takeIf(String::isNotBlank) }.distinct().take(4)
                                    val artUrl = collageUrls.firstOrNull().orEmpty()
                                    MusicCard(
                                        title = pl.name,
                                        subtitle = "${tracks.size} ${if (tracks.size == 1) "song" else "songs"}",
                                        artworkUrl = artUrl,
                                        collageArtworkUrls = collageUrls,
                                        isPlaying = isPlaylistPlaying,
                                        onClick = { openedPlaylistId = pl.id },
                                        onPlayClick = if (tracks.isNotEmpty()) {
                                            {
                                                if (isPlaylistCurrent) {
                                                    onTogglePlayPause()
                                                } else {
                                                    onPlayCollectionTrack(tracks.first(), tracks)
                                                }
                                            }
                                        } else null,
                                        fallbackIcon = if (isFavorites) Icons.Rounded.Favorite else Icons.AutoMirrored.Rounded.PlaylistPlay,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("library_playlist_card_${pl.id}")
                                    )
                                }
                                repeat(playlistColumns - rowPlaylists.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    // SMART DOWNLOADS
                    1 -> {
                        item {
                            Text(
                                text = "Smart Downloads",
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                color = tokens.fgPrimary
                            )
                        }
                        if (!smartDownloadsEnabled) {
                            item {
                                EmptyLibraryCard(
                                    icon = Icons.Rounded.AutoAwesome,
                                    title = "Smart Downloads Is Off",
                                    body = "Automatically download your favorite & most-played songs so they are always available offline.",
                                    actionLabel = "Turn On Smart Downloads",
                                    onAction = { showSmartDownloadSetupDialog = true }
                                )
                            }
                        } else if (smartDownloadTracks.isEmpty()) {
                            item {
                                EmptyLibraryCard(
                                    icon = Icons.Rounded.AutoAwesome,
                                    title = "Building Your Smart Downloads",
                                    body = "Keep listening and liking songs — JellyBeat will automatically download up to $smartDownloadsCount tracks here for offline playback."
                                )
                            }
                        } else {
                            item {
                                LibraryPlayControlsRow(
                                    countLabel = "${smartDownloadTracks.size} smart offline tracks",
                                    onPlayAll = { onPlayCollectionTrack(smartDownloadTracks.first(), smartDownloadTracks) },
                                    onShuffle = {
                                        val sh = smartDownloadTracks.shuffled()
                                        onPlayCollectionTrack(sh.first(), sh)
                                    }
                                )
                            }
                            items(
                                items = smartDownloadTracks,
                                key = { "smart_${it.id}" },
                                contentType = { "smart_track_row" }
                            ) { tr ->
                                val reason = smartDownloadReasons[tr.id]
                                Column {
                                    TrackListRow(
                                        track = tr,
                                        isCurrent = playback.currentTrack?.id == tr.id,
                                        isPlaying = playback.isPlaying,
                                        isLiked = tr.id in likedTrackIds,
                                        isDownloaded = tr.id in downloadedTrackIds,
                                        downloadProgress = activeDownloads[tr.id]?.progress,
                                        onClick = { onPlayCollectionTrack(tr, smartDownloadTracks) },
                                        onToggleLike = { onToggleLike(tr) },
                                        onMoreClick = { onTrackMore(tr) }
                                    )
                                    if (!reason.isNullOrBlank()) {
                                        Text(
                                            text = if (tr.id in pinnedSmartTrackIds) "Pinned · $reason" else reason,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = tokens.accent,
                                            modifier = Modifier.padding(start = 74.dp, bottom = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // LOCAL FILES
                    2 -> {
                        item {
                            Text(
                                text = "Local Files",
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                color = tokens.fgPrimary
                            )
                        }
                        if (localTracks.isEmpty()) {
                            item {
                                EmptyLibraryCard(
                                    icon = Icons.Rounded.FolderOpen,
                                    title = "Play Your Device Audio",
                                    body = "Import MP3, FLAC, M4A, OGG, or WAV files securely via Android's document picker.",
                                    actionLabel = "Select Audio Files",
                                    onAction = { audioPickerLauncher.launch(arrayOf("audio/*")) }
                                )
                            }
                        } else {
                            item {
                                LibraryPlayControlsRow(
                                    countLabel = "${localTracks.size} local audio files",
                                    onPlayAll = { onPlayTrack(localTracks.first(), localTracks) },
                                    onShuffle = {
                                        val sh = localTracks.shuffled()
                                        onPlayTrack(sh.first(), sh)
                                    }
                                )
                            }
                            items(
                                items = localTracks,
                                key = { it.id },
                                contentType = { "local_track_row" }
                            ) { track ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TrackListRow(
                                        track = track,
                                        isCurrent = playback.currentTrack?.id == track.id,
                                        isPlaying = playback.isPlaying,
                                        isLiked = track.id in likedTrackIds,
                                        onClick = { onPlayTrack(track, localTracks) },
                                        onToggleLike = { onToggleLike(track) },
                                        onMoreClick = { onTrackMore(track) },
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = { onRemoveLocalFile(track.audioUrl) }) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Remove local file",
                                            tint = tokens.fgTertiary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Expressive Rounded-Square Floating Action Button floating cleanly above the dock & mini-player
        if (safeTab == 0 || safeTab == 2) {
            if (forestPalette != null) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 20.dp, bottom = 20.dp)
                        .size(54.dp)
                        .clip(CircleShape)
                        .clickable {
                            if (safeTab == 0) {
                                showCreateDialog = true
                            } else {
                                audioPickerLauncher.launch(arrayOf("audio/*"))
                            }
                        }
                        .testTag(if (safeTab == 0) "create_playlist_button" else "import_local_files_button"),
                    shape = CircleShape,
                    color = forestPalette.sageAccent,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                    shadowElevation = 10.dp
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (safeTab == 0) Icons.Rounded.Add else Icons.Rounded.FolderOpen,
                            contentDescription = if (safeTab == 0) "New Playlist" else stringResource(R.string.cd_add_local_files),
                            tint = forestPalette.onPlayButton,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            } else {
                val fabBottomClearance = if (isTablet) {
                    if (playback.currentTrack != null) 94.dp else 24.dp
                } else {
                    if (playback.currentTrack != null) 152.dp else 86.dp
                }
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 20.dp, bottom = fabBottomClearance)
                        .size(56.dp)
                        .clip(SquircleShape(16.dp))
                        .clickable {
                            if (safeTab == 0) {
                                showCreateDialog = true
                            } else {
                                audioPickerLauncher.launch(arrayOf("audio/*"))
                            }
                        }
                        .testTag(if (safeTab == 0) "create_playlist_button" else "import_local_files_button"),
                    shape = SquircleShape(16.dp),
                    color = tokens.accent,
                    shadowElevation = 6.dp
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (safeTab == 0) Icons.Rounded.Add else Icons.Rounded.FolderOpen,
                            contentDescription = if (safeTab == 0) "New Playlist" else stringResource(R.string.cd_add_local_files),
                            tint = tokens.onAccent,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            }
        }
    }

    if (showSmartDownloadSetupDialog) {
        var selectedCount by remember {
            mutableStateOf(
                if (smartDownloadsCount in listOf(20, 40, 60, 80, 100)) smartDownloadsCount else 20
            )
        }
        val dialogGlassBg = forestPalette?.bgTop?.copy(alpha = 0.96f)
            ?: if (tokens.isDark) {
                androidx.compose.ui.graphics.lerp(tokens.bgBase, tokens.accent, 0.09f).copy(alpha = 0.94f)
            } else {
                tokens.bgRaised.copy(alpha = 0.96f)
            }
        val innerGlassFill = forestPalette?.glassSurfaceElevated
            ?: if (tokens.isDark) Color.White.copy(alpha = 0.075f) else tokens.bgOverlay.copy(alpha = 0.80f)
        val glassBorder = forestPalette?.glassBorder
            ?: if (tokens.isDark) Color.White.copy(alpha = 0.14f) else tokens.hairlineDefault
        val popupAccent = forestPalette?.sageAccent ?: tokens.accent
        val popupOnAccent = forestPalette?.onPlayButton ?: tokens.onAccent
        val popupTitleColor = forestPalette?.titleText ?: tokens.fgPrimary
        val popupSecondaryColor = forestPalette?.secondaryText ?: tokens.fgSecondary
        AlertDialog(
            onDismissRequest = { showSmartDownloadSetupDialog = false },
            shape = SquircleShape(28.dp),
            containerColor = dialogGlassBg,
            titleContentColor = popupTitleColor,
            textContentColor = popupSecondaryColor,
            icon = {
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .background(forestPalette?.sageAccentSoft ?: tokens.accent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = popupAccent,
                        modifier = Modifier.size(24.dp)
                    )
                }
            },
            title = {
                Text(
                    text = "Turn On Smart Downloads",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = if (forestPalette != null) FontFamily.Serif else MaterialTheme.typography.titleLarge.fontFamily,
                        fontWeight = if (forestPalette != null) FontWeight.Normal else FontWeight.Bold
                    )
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(
                        text = "Automatically download your most loved songs into the Smart Downloads playlist so they are always ready offline.",
                        style = MaterialTheme.typography.bodySmall,
                        color = popupSecondaryColor
                    )
                    Text(
                        text = "How many songs to keep offline?",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = popupTitleColor
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(20, 40, 60, 80, 100).forEach { count ->
                            val active = selectedCount == count
                            Surface(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { selectedCount = count }
                                    .testTag("smart_dl_popup_count_$count"),
                                shape = CircleShape,
                                color = if (active) {
                                    forestPalette?.sageAccentSoft ?: tokens.accent
                                } else {
                                    innerGlassFill
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (active) {
                                        forestPalette?.glassBorderActive ?: Color.Transparent
                                    } else {
                                        glassBorder
                                    }
                                )
                            ) {
                                Text(
                                    text = "$count songs",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (active) {
                                        forestPalette?.titleText ?: tokens.onAccent
                                    } else {
                                        popupSecondaryColor
                                    },
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onEnableSmartDownloads(selectedCount)
                        showSmartDownloadSetupDialog = false
                        onSelectTab(1)
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = popupAccent,
                        contentColor = popupOnAccent
                    ),
                    modifier = Modifier.testTag("smart_dl_popup_enable")
                ) {
                    Text("Turn On", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSmartDownloadSetupDialog = false }) {
                    Text("Not now", color = popupSecondaryColor)
                }
            }
        )
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        val dialogGlassBg = if (tokens.isDark) {
            androidx.compose.ui.graphics.lerp(tokens.bgBase, tokens.accent, 0.09f).copy(alpha = 0.94f)
        } else {
            tokens.bgRaised.copy(alpha = 0.96f)
        }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            shape = SquircleShape(28.dp),
            containerColor = dialogGlassBg,
            titleContentColor = tokens.fgPrimary,
            textContentColor = tokens.fgSecondary,
            title = { Text("New Playlist", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Playlist name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("playlist_name_input")
                    )
                    OutlinedTextField(
                        value = desc,
                        onValueChange = { desc = it },
                        label = { Text("Description (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (name.isNotBlank()) {
                            onCreatePlaylist(name, desc)
                            showCreateDialog = false
                        }
                    },
                    modifier = Modifier.testTag("confirm_create_playlist")
                ) {
                    Text("Create", color = tokens.accent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("Cancel", color = tokens.fgSecondary)
                }
            }
        )
    }

    val isOpenedFavorites = openedPlaylistId == FAVORITES_PLAYLIST_ID
    val openedPlaylist = if (isOpenedFavorites) {
        favoritesPlaylist
    } else {
        playlists.firstOrNull { it.id == openedPlaylistId }
    }
    if (openedPlaylist != null) {
        val tracks = if (isOpenedFavorites) likedTracks else playlistTracks[openedPlaylist.id].orEmpty()
        val allDownloaded = tracks.isNotEmpty() && tracks.all { it.id in downloadedTrackIds }
        val isPlaylistCurrent = tracks.any { it.id == playback.currentTrack?.id }
        val isPlaylistPlaying = isPlaylistCurrent && playback.isPlaying
        val smartCfg = if (isOpenedFavorites) null else smartPlaylistConfigs[openedPlaylist.id]
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val screenWidthDp = LocalConfiguration.current.screenWidthDp
        val isTabletSheet = screenWidthDp >= 600
        val popupAccent = forestPalette?.sageAccent ?: tokens.accent
        val popupOnAccent = forestPalette?.onPlayButton ?: tokens.onAccent
        val popupTitleColor = forestPalette?.titleText ?: tokens.fgPrimary
        val popupSecondaryColor = forestPalette?.secondaryText ?: tokens.fgSecondary
        val popupActionBg = forestPalette?.glassSurfaceElevated
            ?: if (tokens.isDark) Color.White.copy(alpha = 0.08f) else tokens.bgOverlay
        val popupActionBorder = forestPalette?.glassBorder
            ?: if (tokens.isDark) Color.White.copy(alpha = 0.14f) else tokens.hairlineDefault

        val playlistDetailContent: @Composable () -> Unit = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = if (forestPalette != null) 20.dp else 14.dp)
            ) {
                if (forestPalette == null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(bottom = 14.dp)
                            .width(38.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(tokens.fgTertiary.copy(alpha = 0.36f))
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    PlaylistCoverBanner(
                        tracks = tracks,
                        modifier = Modifier
                            .size(if (forestPalette != null) 78.dp else 72.dp)
                            .border(1.dp, popupActionBorder, SquircleShape(18.dp)),
                        cornerRadius = 18.dp,
                        emptyIcon = if (isOpenedFavorites) Icons.Rounded.Favorite else Icons.AutoMirrored.Rounded.PlaylistPlay
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = openedPlaylist.name,
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFamily = if (forestPalette != null) FontFamily.Serif else MaterialTheme.typography.headlineSmall.fontFamily,
                                    fontWeight = if (forestPalette != null) FontWeight.Normal else FontWeight.Bold,
                                    fontSize = if (forestPalette != null) 24.sp else MaterialTheme.typography.headlineSmall.fontSize
                                ),
                                color = popupTitleColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (smartCfg != null) {
                                Surface(
                                    shape = CircleShape,
                                    color = forestPalette?.sageAccentSoft ?: tokens.accentTint,
                                    border = if (forestPalette != null) BorderStroke(1.dp, forestPalette.glassBorderActive) else null
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = popupAccent, modifier = Modifier.size(11.dp))
                                        Text("SMART", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = popupAccent)
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = if (smartCfg != null) {
                                "${tracks.size} songs · ${smartCfg.timeWindow.label} · ${if (smartCfg.keepUpdated) "Auto-updates weekly" else "Snapshot"}"
                            } else {
                                "${tracks.size} songs" + if (openedPlaylist.description.isNotBlank()) " · ${openedPlaylist.description}" else ""
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = popupSecondaryColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (!isOpenedFavorites || tracks.isNotEmpty()) {
                        IconButton(onClick = { shareSheetPlaylistId = openedPlaylist.id }) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = "Share playlist",
                                tint = popupAccent
                            )
                        }
                    }
                    if (!isOpenedFavorites) {
                        IconButton(
                            onClick = {
                                onDeletePlaylist(openedPlaylist.id)
                                openedPlaylistId = null
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete playlist",
                                tint = popupSecondaryColor
                            )
                        }
                    }
                    if (forestPalette != null) {
                        IconButton(onClick = { openedPlaylistId = null }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close",
                                tint = popupSecondaryColor
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            if (isPlaylistCurrent) {
                                onTogglePlayPause()
                            } else if (tracks.isNotEmpty()) {
                                onPlayCollectionTrack(tracks.first(), tracks)
                            }
                        },
                        enabled = tracks.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = popupAccent,
                            contentColor = popupOnAccent
                        ),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                    ) {
                        Icon(
                            imageVector = if (isPlaylistPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isPlaylistPlaying) "Pause" else "Play",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    @Composable
                    fun PlaylistActionCircle(
                        onClick: () -> Unit,
                        enabled: Boolean = true,
                        highlighted: Boolean = false,
                        content: @Composable () -> Unit
                    ) {
                        Surface(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .clickable(enabled = enabled, onClick = onClick),
                            shape = CircleShape,
                            color = if (highlighted) (forestPalette?.sageAccentSoft ?: tokens.accentTint) else popupActionBg,
                            border = BorderStroke(
                                1.dp,
                                if (highlighted) (forestPalette?.glassBorderActive ?: tokens.accent) else popupActionBorder
                            )
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                content()
                            }
                        }
                    }

                    PlaylistActionCircle(
                        enabled = tracks.isNotEmpty(),
                        onClick = {
                            if (tracks.isNotEmpty()) {
                                if (smartCfg != null) {
                                    onPlayWeightedShuffle(tracks, smartCfg.trackPlayCounts)
                                } else {
                                    val sh = tracks.shuffled()
                                    onPlayCollectionTrack(sh.first(), sh)
                                }
                            }
                        }
                    ) {
                        Icon(
                            Icons.Rounded.Shuffle,
                            contentDescription = if (smartCfg != null) "Weighted Shuffle by plays" else "Shuffle",
                            tint = if (tracks.isNotEmpty()) tokens.fgPrimary else tokens.fgTertiary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    PlaylistActionCircle(
                        enabled = tracks.isNotEmpty(),
                        onClick = { if (tracks.isNotEmpty()) onPlayNextPlaylist(tracks, openedPlaylist.name) }
                    ) {
                        Icon(
                            Icons.Rounded.QueuePlayNext,
                            contentDescription = "Play playlist next",
                            tint = if (tracks.isNotEmpty()) tokens.fgPrimary else tokens.fgTertiary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    PlaylistActionCircle(
                        enabled = tracks.isNotEmpty(),
                        onClick = { if (tracks.isNotEmpty()) onAddPlaylistToQueue(tracks, openedPlaylist.name) }
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = "Add playlist to queue",
                            tint = if (tracks.isNotEmpty()) tokens.fgPrimary else tokens.fgTertiary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    if (smartCfg != null) {
                        PlaylistActionCircle(
                            onClick = { onRefreshSmartPlaylist(openedPlaylist.id) }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Refresh Smart Playlist",
                                tint = tokens.fgPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    if (tracks.isNotEmpty()) {
                        PlaylistActionCircle(
                            highlighted = allDownloaded,
                            onClick = { onDownloadBatch(tracks, openedPlaylist.name) }
                        ) {
                            Icon(
                                imageVector = if (allDownloaded) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                                contentDescription = "Download playlist",
                                tint = if (allDownloaded) tokens.accent else tokens.fgPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                if (smartCfg != null) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { onToggleSmartKeepUpdated(openedPlaylist.id, !smartCfg.keepUpdated) },
                            shape = CircleShape,
                            color = if (smartCfg.keepUpdated) tokens.accentTint else tokens.bgElevated,
                            border = BorderStroke(1.dp, if (smartCfg.keepUpdated) tokens.accent else tokens.hairlineSubtle)
                        ) {
                            Text(
                                text = if (smartCfg.keepUpdated) "Keep updated: Weekly ON" else "Keep updated: OFF (Snapshot)",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (smartCfg.keepUpdated) tokens.accent else tokens.fgSecondary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                        Text(
                            text = "Tap pin to lock song position",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.fgTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = tokens.hairlineSubtle)
                if (tracks.isEmpty()) {
                    Text(
                        text = if (isOpenedFavorites) {
                            "No favorite songs yet. Tap the heart icon on any song to add it here."
                        } else {
                            "Empty playlist. Use the menu (⋮) or Playlist button on any song to add tracks here."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.fgTertiary,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (isTabletSheet) 460.dp else 360.dp),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    ) {
                        itemsIndexed(tracks, key = { _, tr -> "lib_pl_${openedPlaylist.id}_${tr.id}" }) { index, tr ->
                            val isSmartDownloadPlaylist = openedPlaylist.name.equals("Smart Downloads", ignoreCase = true)
                            val reason = if (isSmartDownloadPlaylist) smartDownloadReasons[tr.id] else null
                            val isPinnedInSmart = smartCfg != null && tr.id in smartCfg.pinnedPositions
                            val smartPlayCount = smartCfg?.trackPlayCounts?.get(tr.id) ?: 0
                            val isSuggestedInSmart = smartCfg != null && tr.id in smartCfg.suggestedTrackIds
                            Column {
                                val isCurrent = playback.currentTrack?.id == tr.id
                                TrackListRow(
                                    track = tr,
                                    isCurrent = isCurrent,
                                    isPlaying = playback.isPlaying,
                                    isLiked = tr.id in likedTrackIds,
                                    isDownloaded = tr.id in downloadedTrackIds,
                                    downloadProgress = activeDownloads[tr.id]?.progress,
                                    onClick = {
                                        if (isCurrent) onTogglePlayPause() else onPlayCollectionTrack(tr, tracks)
                                    },
                                    onToggleLike = { onToggleLike(tr) },
                                    onMoreClick = { onTrackMore(tr) },
                                    trailingExtra = {
                                        if (!isOpenedFavorites) {
                                            IconButton(
                                                onClick = { onDislikeFromPlaylist(tr, openedPlaylist.id) },
                                                modifier = Modifier.size(34.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.ThumbDownOffAlt,
                                                    contentDescription = "Dislike & remove ${tr.title}",
                                                    tint = tokens.fgTertiary,
                                                    modifier = Modifier.size(17.dp)
                                                )
                                            }
                                        }
                                        if (smartCfg != null) {
                                            IconButton(
                                                onClick = { onToggleSmartPinTrack(openedPlaylist.id, tr.id, index) },
                                                modifier = Modifier.size(34.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.PushPin,
                                                    contentDescription = if (isPinnedInSmart) "Unlock position" else "Lock position",
                                                    tint = if (isPinnedInSmart) tokens.accent else tokens.fgTertiary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                )
                                if (smartCfg != null) {
                                    val label = when {
                                        isSuggestedInSmart -> "Suggested"
                                        smartPlayCount > 0 -> "$smartPlayCount valid play${if (smartPlayCount == 1) "" else "s"}"
                                        else -> null
                                    }
                                    if (label != null) {
                                        Text(
                                            text = if (isPinnedInSmart) "Locked #${index + 1} · $label" else label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isSuggestedInSmart) tokens.fgTertiary else tokens.accent,
                                            modifier = Modifier.padding(start = 74.dp, bottom = 4.dp)
                                        )
                                    }
                                } else if (!reason.isNullOrBlank()) {
                                    Text(
                                        text = if (tr.id in pinnedSmartTrackIds) "Pinned · $reason" else reason,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.accent,
                                        modifier = Modifier.padding(start = 74.dp, bottom = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }

        if (forestPalette != null) {
            Dialog(
                onDismissRequest = { openedPlaylistId = null },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Surface(
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxWidth(0.92f)
                        .heightIn(max = 660.dp),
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
                        playlistDetailContent()
                    }
                }
            }
        } else {
            ModalBottomSheet(
                onDismissRequest = { openedPlaylistId = null },
                sheetState = sheetState,
                sheetMaxWidth = if (screenWidthDp >= 760) 860.dp else 640.dp,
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
                        .navigationBarsPadding()
                ) {
                    playlistDetailContent()
                }
            }
        }
    }

    if (showSmartPlaylistCreator) {
        SmartPlaylistCreatorSheet(
            pickerArtists = smartArtistOptions,
            searchResults = artistSearchResults,
            isSearchingArtists = isSearchingArtists,
            artistAvatars = artistAvatars,
            preview = smartPlaylistPreview,
            isGeneratingPreview = isGeneratingSmartPreview,
            onSearchArtists = onSearchArtists,
            onGeneratePreview = onGenerateSmartPreview,
            onClearPreview = onClearSmartPreview,
            onSave = onSaveSmartPlaylist,
            onDismiss = { showSmartPlaylistCreator = false }
        )
    }

    shareSheetPlaylistId?.let { shareId ->
        val pl = if (shareId == FAVORITES_PLAYLIST_ID) {
            favoritesPlaylist
        } else {
            playlists.firstOrNull { it.id == shareId }
        }
        val plTracks = if (shareId == FAVORITES_PLAYLIST_ID) {
            likedTracks
        } else {
            playlistTracks[shareId].orEmpty()
        }
        if (pl != null) {
            ShareJellyBeatPlaylistSheet(
                playlistName = pl.name,
                description = pl.description,
                tracks = plTracks,
                userName = currentUserName,
                onDismiss = { shareSheetPlaylistId = null }
            )
        }
    }

    shareCardPlaylistId?.let { shareId ->
        val pl = playlists.firstOrNull { it.id == shareId }
        val cfg = smartPlaylistConfigs[shareId]
        val plTracks = playlistTracks[shareId].orEmpty()
        if (pl != null && cfg != null) {
            SmartPlaylistShareCardDialog(
                playlistName = pl.name,
                selectedArtists = cfg.selectedArtists,
                tracks = plTracks,
                playCounts = cfg.trackPlayCounts,
                onDismiss = { shareCardPlaylistId = null }
            )
        }
    }
}

@Composable
private fun LibraryShortcutPill(
    icon: ImageVector,
    label: String,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false
) {
    val tokens = LocalShadeTokens.current
    val forestPalette = LocalLargeScreenForestPalette.current
    val glassFill = forestPalette?.glassSurfaceElevated
        ?: if (tokens.isDark) Color.White.copy(alpha = 0.075f) else tokens.bgRaised.copy(alpha = 0.85f)
    val glassBorder = forestPalette?.glassBorder
        ?: if (tokens.isDark) Color.White.copy(alpha = 0.13f) else tokens.hairlineDefault
    val selectedBg = forestPalette?.sageAccentSoft ?: tokens.accent
    val selectedBorder = if (forestPalette != null) BorderStroke(1.dp, forestPalette.glassBorderActive) else null
    val activeIconTint = forestPalette?.sageAccent ?: tokens.onAccent
    val activeTextColor = forestPalette?.titleText ?: tokens.onAccent
    Surface(
        modifier = modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = if (isSelected) selectedBg else glassFill,
        border = if (isSelected) selectedBorder else BorderStroke(1.dp, glassBorder),
        shadowElevation = if (tokens.isDark) 0.dp else 1.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(
                        if (isSelected) {
                            forestPalette?.sageAccent?.copy(alpha = 0.22f) ?: tokens.onAccent.copy(alpha = 0.16f)
                        } else {
                            forestPalette?.sageAccentSoft ?: tokens.accent.copy(alpha = 0.15f)
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (isSelected) activeIconTint else (forestPalette?.sageAccent ?: tokens.accent),
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (isSelected) activeTextColor else (forestPalette?.secondaryText ?: tokens.fgPrimary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (count > 0) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            if (isSelected) {
                                forestPalette?.sageAccent?.copy(alpha = 0.22f) ?: tokens.onAccent.copy(alpha = 0.16f)
                            } else {
                                Color.White.copy(alpha = if (tokens.isDark) 0.09f else 0.0f)
                            }
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = count.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (isSelected) activeTextColor else (forestPalette?.secondaryText ?: tokens.fgSecondary)
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryPlaylistCard(
    playlist: PlaylistEntity,
    tracks: List<Track>,
    isPlaying: Boolean = false,
    isSmart: Boolean = false,
    isFavorites: Boolean = false,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    Surface(
        modifier = modifier
            .clickable(onClick = onOpen)
            .testTag("library_playlist_card_${playlist.id}"),
        shape = SquircleShape(22.dp),
        color = if (tokens.isDark) Color.White.copy(alpha = 0.075f) else tokens.bgRaised.copy(alpha = 0.96f),
        border = BorderStroke(
            1.dp,
            if (isSmart || isFavorites) tokens.accent.copy(alpha = 0.42f)
            else if (tokens.isDark) Color.White.copy(alpha = 0.13f)
            else tokens.hairlineDefault
        ),
        shadowElevation = if (tokens.isDark) 0.dp else 2.dp
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Box(modifier = Modifier.fillMaxWidth()) {
                PlaylistCoverBanner(
                    tracks = tracks,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f),
                    cornerRadius = 14.dp,
                    emptyIcon = if (isFavorites) Icons.Rounded.Favorite else Icons.AutoMirrored.Rounded.PlaylistPlay
                )
                if (isSmart) {
                    Surface(
                        shape = CircleShape,
                        color = tokens.bgBase.copy(alpha = 0.86f),
                        border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = tokens.accent, modifier = Modifier.size(11.dp))
                            Text(
                                text = "SMART",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = tokens.accent
                            )
                        }
                    }
                } else if (isFavorites && tracks.isNotEmpty()) {
                    Surface(
                        shape = CircleShape,
                        color = tokens.bgBase.copy(alpha = 0.86f),
                        border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .size(26.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Favorite,
                                contentDescription = null,
                                tint = tokens.accent,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = playlist.name,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = tokens.fgPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${tracks.size} ${if (tracks.size == 1) "song" else "songs"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.fgSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(if (tracks.isNotEmpty()) tokens.accent else tokens.bgElevated)
                        .clickable(enabled = tracks.isNotEmpty(), onClick = onPlay),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pause ${playlist.name}" else "Play ${playlist.name}",
                        tint = if (tracks.isNotEmpty()) tokens.onAccent else tokens.fgTertiary,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ActiveDownloadCard(
    task: DownloadTaskState,
    onCancel: () -> Unit
) {
    val tokens = LocalShadeTokens.current
    val pct = (task.progress * 100f).toInt().coerceIn(0, 100)
    Surface(
        shape = SquircleShape(18.dp),
        color = if (tokens.isDark) Color.White.copy(alpha = 0.075f) else tokens.bgRaised.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, if (tokens.isDark) Color.White.copy(alpha = 0.13f) else tokens.hairlineDefault),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ShadeArtwork(
                    url = task.artworkUrl,
                    title = task.title,
                    size = 44.dp,
                    cornerRadius = 10.dp
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = tokens.fgPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val statusText = if (task.status == DownloadStatus.QUEUED) {
                        "Queued · ${task.artist}"
                    } else {
                        "Downloading $pct% · ${task.artist}"
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.fgSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onCancel) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Cancel download",
                        tint = tokens.fgSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { task.progress.coerceIn(0.02f, 1f) },
                color = tokens.accent,
                trackColor = tokens.hairlineSubtle,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape)
            )
        }
    }
}

@Composable
private fun LibraryPlayControlsRow(
    countLabel: String,
    onPlayAll: () -> Unit,
    onShuffle: () -> Unit,
    onDownloadAll: (() -> Unit)? = null
) {
    val tokens = LocalShadeTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = countLabel,
            style = MaterialTheme.typography.labelMedium,
            color = tokens.fgSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onDownloadAll != null) {
                IconButton(
                    onClick = onDownloadAll,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = "Download all for offline",
                        tint = tokens.accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            OutlinedButton(
                onClick = onShuffle,
                border = BorderStroke(1.dp, tokens.hairlineStrong),
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Rounded.Shuffle, contentDescription = null, tint = tokens.fgPrimary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Shuffle", color = tokens.fgPrimary)
            }
            Button(
                onClick = onPlayAll,
                colors = ButtonDefaults.buttonColors(containerColor = tokens.accent, contentColor = tokens.onAccent),
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Play", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun EmptyLibraryCard(
    icon: ImageVector,
    title: String,
    body: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val tokens = LocalShadeTokens.current
    val glassFill = if (tokens.isDark) Color.White.copy(alpha = 0.075f) else tokens.bgRaised.copy(alpha = 0.85f)
    val glassBorder = if (tokens.isDark) Color.White.copy(alpha = 0.13f) else tokens.hairlineDefault
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        shape = SquircleShape(24.dp),
        color = glassFill,
        border = BorderStroke(1.dp, glassBorder)
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                modifier = Modifier.size(56.dp),
                shape = SquircleShape(18.dp),
                color = tokens.accent.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.30f))
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(imageVector = icon, contentDescription = null, tint = tokens.accent, modifier = Modifier.size(26.dp))
                }
            }
            Text(text = title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = tokens.fgPrimary)
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = tokens.fgSecondary,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = onAction,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = tokens.accent, contentColor = tokens.onAccent)
                ) {
                    Text(actionLabel, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                }
            }
        }
    }
}
