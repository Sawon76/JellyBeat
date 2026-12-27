package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.audio.PlaybackUiState
import com.example.data.local.PlaylistEntity
import com.example.model.RepeatMode
import com.example.model.Track
import com.example.ui.theme.AppIconPreset
import com.example.ui.theme.LocalShadeTokens
import com.example.ui.theme.SquircleShape
import kotlinx.coroutines.flow.StateFlow

/**
 * Spatial frosted-glass 2-pane (Medium Tablet) / 3-pane (Large Tablet, Laptop, Android TV) shell:
 * - Left Rail: Navigation glass card + "Your Library" glass card with Liked Songs, playlists & "+ New playlist"
 * - Center Glass Panel: Primary workspace hosting Home, Search, Library, Settings, Equalizer, or Stats
 * - Right Rail (Expanded >= 960dp): "Recent Played" / "Up Next" glass card + dismissible Smart Offline card
 * - Floating Bottom Playback Bar: Track info, Prev/Play/Next, seekable progress bar, volume slider & Expand
 */
@Composable
fun LargeScreenShell(
    windowClass: AppWindowClass,
    currentRoute: String,
    appIconPreset: AppIconPreset,
    playback: PlaybackUiState,
    positionFlow: StateFlow<Long>,
    likedCount: Int,
    likedTrackIds: Set<String>,
    playlists: List<PlaylistEntity>,
    playlistTracks: Map<Long, List<Track>>,
    downloadedCount: Int,
    recentTracks: List<Track>,
    upcomingQueue: List<Track>,
    hasAppUpdate: Boolean,
    showNowPlaying: Boolean,
    onNavigate: (String) -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenSettings: () -> Unit,
    onCreatePlaylist: () -> Unit,
    onOpenLibraryTab: () -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onToggleLike: (Track) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSetVolume: (Float) -> Unit,
    onOpenQueue: () -> Unit,
    onOpenNowPlaying: () -> Unit,
    centerContent: @Composable () -> Unit
) {
    val tokens = LocalShadeTokens.current
    val glassBg = if (tokens.isDark) Color(0xCC16181A) else tokens.bgRaised.copy(alpha = 0.92f)
    val glassBorder = if (tokens.isDark) Color.White.copy(alpha = 0.12f) else tokens.hairlineDefault
    val outerPad = if (windowClass == AppWindowClass.EXPANDED) 16.dp else 12.dp
    val paneGap = if (windowClass == AppWindowClass.EXPANDED) 14.dp else 10.dp
    val leftRailWidth = if (windowClass == AppWindowClass.EXPANDED) 244.dp else 216.dp
    val rightRailWidth = 264.dp
    val hasPlayerBar = playback.currentTrack != null && !showNowPlaying

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(outerPad),
        verticalArrangement = Arrangement.spacedBy(paneGap)
    ) {
        // Main 2-pane / 3-pane workspace row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(paneGap)
        ) {
            // ---- LEFT RAIL ----
            LeftNavigationAndLibraryRail(
                currentRoute = currentRoute,
                appIconPreset = appIconPreset,
                likedCount = likedCount,
                playlists = playlists,
                playlistTracks = playlistTracks,
                downloadedCount = downloadedCount,
                hasAppUpdate = hasAppUpdate,
                glassBg = glassBg,
                glassBorder = glassBorder,
                onNavigate = onNavigate,
                onOpenEqualizer = onOpenEqualizer,
                onOpenStats = onOpenStats,
                onOpenSettings = onOpenSettings,
                onCreatePlaylist = onCreatePlaylist,
                onOpenLibraryTab = onOpenLibraryTab,
                onPlayPlaylist = { plTracks ->
                    if (plTracks.isNotEmpty()) onPlayTrack(plTracks.first(), plTracks)
                },
                modifier = Modifier
                    .width(leftRailWidth)
                    .fillMaxHeight()
            )

            // ---- CENTER GLASS PANEL ----
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                shape = SquircleShape(24.dp),
                color = glassBg,
                border = BorderStroke(1.dp, glassBorder)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    centerContent()
                }
            }

            // ---- RIGHT RAIL (Expanded >= 960dp: Large Tablet / Laptop / Android TV) ----
            if (windowClass.showRightRail) {
                RightRecentAndQueueRail(
                    recentTracks = recentTracks,
                    upcomingQueue = upcomingQueue,
                    likedTrackIds = likedTrackIds,
                    currentTrackId = playback.currentTrack?.id,
                    downloadedCount = downloadedCount,
                    glassBg = glassBg,
                    glassBorder = glassBorder,
                    onPlayTrack = onPlayTrack,
                    onToggleLike = onToggleLike,
                    onSeeAll = onOpenLibraryTab,
                    modifier = Modifier
                        .width(rightRailWidth)
                        .fillMaxHeight()
                )
            }
        }

        // ---- FLOATING BOTTOM PLAYBACK BAR ----
        if (hasPlayerBar) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                SpatialFloatingPlaybackBar(
                    playback = playback,
                    positionFlow = positionFlow,
                    glassBg = glassBg,
                    glassBorder = glassBorder,
                    onTogglePlayPause = onTogglePlayPause,
                    onSkipNext = onSkipNext,
                    onSkipPrevious = onSkipPrevious,
                    onToggleShuffle = onToggleShuffle,
                    onCycleRepeat = onCycleRepeat,
                    onSeekTo = onSeekTo,
                    onSetVolume = onSetVolume,
                    onOpenQueue = onOpenQueue,
                    onOpenNowPlaying = onOpenNowPlaying,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 860.dp)
                )
            }
        }
    }
}

@Composable
private fun LeftNavigationAndLibraryRail(
    currentRoute: String,
    appIconPreset: AppIconPreset,
    likedCount: Int,
    playlists: List<PlaylistEntity>,
    playlistTracks: Map<Long, List<Track>>,
    downloadedCount: Int,
    hasAppUpdate: Boolean,
    glassBg: Color,
    glassBorder: Color,
    onNavigate: (String) -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenSettings: () -> Unit,
    onCreatePlaylist: () -> Unit,
    onOpenLibraryTab: () -> Unit,
    onPlayPlaylist: (List<Track>) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    var selectedLibChip by rememberSaveable { mutableStateOf("Playlists") }
    val libChips = remember { listOf("Playlists", "Downloads") }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Top Navigation Card
        Surface(
            shape = SquircleShape(22.dp),
            color = glassBg,
            border = BorderStroke(1.dp, glassBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Image(
                        painter = painterResource(id = appIconPreset.previewRes),
                        contentDescription = "JellyBeat",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(SquircleShape(8.dp))
                            .testTag("rail_app_logo")
                    )
                    Text(
                        text = "JellyBeat",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = tokens.fgPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(Modifier.height(4.dp))

                LeftNavRow(
                    icon = Icons.Rounded.Home,
                    label = "Home",
                    selected = currentRoute == "home",
                    onClick = { onNavigate("home") },
                    testTag = "nav_home"
                )
                LeftNavRow(
                    icon = Icons.Rounded.Search,
                    label = "Search",
                    selected = currentRoute == "search",
                    onClick = { onNavigate("search") },
                    testTag = "nav_search"
                )
                LeftNavRow(
                    icon = Icons.Rounded.LibraryMusic,
                    label = "Library",
                    selected = currentRoute == "library",
                    onClick = { onNavigate("library") },
                    testTag = "nav_library"
                )
            }
        }

        // 2. Bottom "Your Library" Card
        Surface(
            shape = SquircleShape(22.dp),
            color = glassBg,
            border = BorderStroke(1.dp, glassBorder),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LibraryMusic,
                            contentDescription = null,
                            tint = tokens.fgSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Your Library",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = tokens.fgPrimary
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search library",
                        tint = tokens.fgSecondary,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onOpenLibraryTab)
                            .padding(5.dp)
                    )
                }

                Spacer(Modifier.height(10.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    libChips.forEach { chip ->
                        val active = selectedLibChip == chip
                        Surface(
                            shape = CircleShape,
                            color = if (active) tokens.accent.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.06f),
                            border = BorderStroke(
                                1.dp,
                                if (active) tokens.accent.copy(alpha = 0.5f) else glassBorder
                            ),
                            modifier = Modifier
                                .clip(CircleShape)
                                .spatialFocusRing(CircleShape)
                                .clickable { selectedLibChip = chip }
                        ) {
                            Text(
                                text = chip,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = if (active) tokens.accent else tokens.fgSecondary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // Pinned Liked Songs row
                    item(key = "pinned_liked") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(SquircleShape(12.dp))
                                .spatialFocusRing(SquircleShape(12.dp))
                                .clickable(onClick = onOpenLibraryTab)
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(SquircleShape(10.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(tokens.accent, tokens.accent.copy(alpha = 0.55f))
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Favorite,
                                    contentDescription = null,
                                    tint = tokens.onAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Liked Songs",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = tokens.fgPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Playlist · $likedCount songs",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.fgSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    if (selectedLibChip == "Downloads") {
                        item(key = "offline_downloads_row") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(SquircleShape(12.dp))
                                    .spatialFocusRing(SquircleShape(12.dp))
                                    .clickable(onClick = onOpenLibraryTab)
                                    .padding(horizontal = 6.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(SquircleShape(10.dp))
                                        .background(tokens.accentTintSoft),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DownloadDone,
                                        contentDescription = null,
                                        tint = tokens.accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Offline Downloads",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = tokens.fgPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "$downloadedCount tracks ready",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.fgSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    } else {
                        items(playlists, key = { "rail_pl_${it.id}" }) { pl ->
                            val tracks = playlistTracks[pl.id].orEmpty()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(SquircleShape(12.dp))
                                    .spatialFocusRing(SquircleShape(12.dp))
                                    .clickable {
                                        if (tracks.isNotEmpty()) onPlayPlaylist(tracks) else onOpenLibraryTab()
                                    }
                                    .padding(horizontal = 6.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                PlaylistCoverBanner(
                                    tracks = tracks,
                                    modifier = Modifier.size(40.dp),
                                    cornerRadius = 10.dp
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = pl.name,
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                                        color = tokens.fgPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Playlist · ${tracks.size} songs",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.fgSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // "+ New playlist" pill button
                Surface(
                    shape = CircleShape,
                    color = if (tokens.isDark) Color.White.copy(alpha = 0.09f) else tokens.bgElevated,
                    border = BorderStroke(1.dp, glassBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CircleShape)
                        .spatialFocusRing(CircleShape)
                        .clickable(onClick = onCreatePlaylist)
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = tokens.fgPrimary,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "New playlist",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = tokens.fgPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LeftNavRow(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val tokens = LocalShadeTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SquircleShape(12.dp))
            .background(if (selected) tokens.accent.copy(alpha = 0.16f) else Color.Transparent)
            .spatialFocusRing(SquircleShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) tokens.accent else tokens.fgSecondary,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            ),
            color = if (selected) tokens.fgPrimary else tokens.fgSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CompactRailToolButton(
    icon: ImageVector,
    contentDescription: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val tokens = LocalShadeTokens.current
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(if (selected) tokens.accent.copy(alpha = 0.18f) else Color.Transparent)
            .spatialFocusRing(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (selected) tokens.accent else tokens.fgSecondary,
            modifier = Modifier.size(19.dp)
        )
    }
}

@Composable
private fun RightRecentAndQueueRail(
    recentTracks: List<Track>,
    upcomingQueue: List<Track>,
    likedTrackIds: Set<String>,
    currentTrackId: String?,
    downloadedCount: Int,
    glassBg: Color,
    glassBorder: Color,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onToggleLike: (Track) -> Unit,
    onSeeAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    var showQueue by rememberSaveable { mutableStateOf(false) }
    var showOfflineCard by rememberSaveable { mutableStateOf(true) }
    val activeList = if (showQueue && upcomingQueue.isNotEmpty()) upcomingQueue else recentTracks

    Surface(
        modifier = modifier,
        shape = SquircleShape(24.dp),
        color = glassBg,
        border = BorderStroke(1.dp, glassBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (showQueue) "Up Next" else "Recent Played",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = tokens.fgPrimary,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { if (upcomingQueue.isNotEmpty()) showQueue = !showQueue }
                )
                Text(
                    text = if (upcomingQueue.isNotEmpty()) {
                        if (showQueue) "Recent" else "Up Next"
                    } else "See All",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = tokens.fgSecondary,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable {
                            if (upcomingQueue.isNotEmpty()) showQueue = !showQueue else onSeeAll()
                        }
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }

            Spacer(Modifier.height(10.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(activeList.take(18), key = { idx, track -> "right_${showQueue}_${idx}_${track.id}" }) { _, track ->
                    val isLiked = track.id in likedTrackIds
                    val isCurrent = track.id == currentTrackId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(SquircleShape(12.dp))
                            .background(if (isCurrent) tokens.accent.copy(alpha = 0.14f) else Color.Transparent)
                            .spatialFocusRing(SquircleShape(12.dp))
                            .clickable { onPlayTrack(track, activeList) }
                            .padding(horizontal = 6.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ShadeArtwork(
                            url = track.artworkUrl,
                            title = track.title,
                            size = 42.dp,
                            cornerRadius = 10.dp,
                            source = track.source
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isCurrent) tokens.accent else tokens.fgPrimary,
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
                        Icon(
                            imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = if (isLiked) "Unlike" else "Like",
                            tint = if (isLiked) tokens.accent else tokens.fgTertiary,
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .clickable { onToggleLike(track) }
                                .padding(5.dp)
                        )
                    }
                }
            }

            if (showOfflineCard) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = SquircleShape(18.dp),
                    color = tokens.accent.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.36f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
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
                                    imageVector = Icons.Rounded.DownloadDone,
                                    contentDescription = null,
                                    tint = tokens.accent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Listen offline",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = tokens.fgPrimary
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Dismiss",
                                tint = tokens.fgSecondary,
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .clickable { showOfflineCard = false }
                                    .padding(2.dp)
                            )
                        }
                        Text(
                            text = if (downloadedCount > 0) {
                                "$downloadedCount tracks cached offline for instant playback."
                            } else {
                                "Download your favorite mixes for uninterrupted offline listening."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.fgSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            shape = CircleShape,
                            color = tokens.accent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CircleShape)
                                .spatialFocusRing(CircleShape)
                                .clickable(onClick = onSeeAll)
                        ) {
                            Text(
                                text = if (downloadedCount > 0) "Open Downloads" else "Manage Offline",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = tokens.onAccent,
                                modifier = Modifier
                                    .padding(vertical = 8.dp)
                                    .fillMaxWidth(),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpatialFloatingPlaybackBar(
    playback: PlaybackUiState,
    positionFlow: StateFlow<Long>,
    glassBg: Color,
    glassBorder: Color,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSetVolume: (Float) -> Unit,
    onOpenQueue: () -> Unit,
    onOpenNowPlaying: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    val track = playback.currentTrack ?: return
    val positionMs by positionFlow.collectAsState()
    val durationMs = playback.durationMs.coerceAtLeast(1L)
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubValue by remember { mutableFloatStateOf(0f) }
    val displayProgress = if (isScrubbing) scrubValue else (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    var volume by remember { mutableFloatStateOf(0.85f) }

    Surface(
        modifier = modifier,
        shape = SquircleShape(20.dp),
        color = glassBg,
        border = BorderStroke(1.dp, glassBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Left: artwork + title + artist
            Row(
                modifier = Modifier
                    .weight(0.28f)
                    .clip(SquircleShape(12.dp))
                    .clickable(onClick = onOpenNowPlaying)
                    .padding(2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ShadeArtwork(
                    url = track.artworkUrl,
                    title = track.title,
                    size = 44.dp,
                    cornerRadius = 10.dp,
                    source = track.source
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = tokens.fgPrimary,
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
            }

            // Center: Main-player matching transport buttons + sleek flat timeline
            Column(
                modifier = Modifier.weight(0.48f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .spatialFocusRing(CircleShape)
                            .clickable(onClick = onToggleShuffle),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shuffle,
                            contentDescription = "Shuffle",
                            tint = if (playback.shuffleEnabled) tokens.accent else tokens.fgSecondary.copy(alpha = 0.72f),
                            modifier = Modifier.size(17.dp)
                        )
                    }

                    // Frosted squircle Previous button (matches main player)
                    Surface(
                        modifier = Modifier
                            .size(width = 38.dp, height = 34.dp)
                            .clip(SquircleShape(11.dp))
                            .spatialFocusRing(SquircleShape(11.dp))
                            .clickable(onClick = onSkipPrevious),
                        shape = SquircleShape(11.dp),
                        color = Color.White.copy(alpha = 0.14f)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = "Previous",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // Bold white RotatingScallopedPlayButton (exact same as main player)
                    RotatingScallopedPlayButton(
                        isPlaying = playback.isPlaying,
                        isLoading = playback.isBuffering || playback.isResolving,
                        containerColor = Color.White,
                        contentColor = Color(0xFF1A1A1A),
                        buttonSize = 42.dp,
                        iconSize = 22.dp,
                        spinnerSize = 18.dp,
                        spinnerStrokeWidth = 2.2.dp,
                        onClick = onTogglePlayPause
                    )

                    // Frosted squircle Next button (matches main player)
                    Surface(
                        modifier = Modifier
                            .size(width = 38.dp, height = 34.dp)
                            .clip(SquircleShape(11.dp))
                            .spatialFocusRing(SquircleShape(11.dp))
                            .clickable(onClick = onSkipNext),
                        shape = SquircleShape(11.dp),
                        color = Color.White.copy(alpha = 0.14f)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = "Next",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .spatialFocusRing(CircleShape)
                            .clickable(onClick = onCycleRepeat),
                        contentAlignment = Alignment.Center
                    ) {
                        val repeatIcon = if (playback.repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat
                        Icon(
                            imageVector = repeatIcon,
                            contentDescription = "Repeat",
                            tint = if (playback.repeatMode != RepeatMode.OFF) tokens.accent else tokens.fgSecondary.copy(alpha = 0.72f),
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }

                // Sleek flat timeline bar matching main player's ExpressiveFlatSeekBar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = formatTimeMs(if (isScrubbing) (scrubValue * durationMs).toLong() else positionMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.80f)
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(18.dp)
                            .pointerInput(durationMs) {
                                detectTapGestures { offset ->
                                    val ratio = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    onSeekTo((ratio * durationMs).toLong())
                                }
                            }
                            .pointerInput(durationMs) {
                                detectHorizontalDragGestures(
                                    onDragStart = { offset ->
                                        isScrubbing = true
                                        scrubValue = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    },
                                    onDragEnd = {
                                        onSeekTo((scrubValue * durationMs).toLong())
                                        isScrubbing = false
                                    },
                                    onDragCancel = { isScrubbing = false },
                                    onHorizontalDrag = { change, _ ->
                                        change.consume()
                                        scrubValue = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    }
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                        ) {
                            if (size.width > 0f && size.height > 0f) {
                                val r = size.height / 2f
                                drawRoundRect(
                                    color = Color.White.copy(alpha = 0.24f),
                                    topLeft = Offset.Zero,
                                    size = size,
                                    cornerRadius = CornerRadius(r, r)
                                )
                                val minW = minOf(size.height, size.width)
                                val activeW = (size.width * displayProgress).coerceIn(minW, size.width)
                                drawRoundRect(
                                    color = Color.White,
                                    topLeft = Offset.Zero,
                                    size = Size(activeW, size.height),
                                    cornerRadius = CornerRadius(r, r)
                                )
                            }
                        }
                    }
                    Text(
                        text = formatTimeMs(durationMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.80f)
                    )
                }
            }

            // Right: Slim 4dp volume bar + queue + expand
            Row(
                modifier = Modifier.weight(0.24f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = "Volume",
                    tint = tokens.fgSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .width(74.dp)
                        .height(20.dp)
                        .pointerInput(Unit) {
                            detectTapGestures { offset ->
                                val v = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                volume = v
                                onSetVolume(v)
                            }
                        }
                        .pointerInput(Unit) {
                            detectHorizontalDragGestures { change, _ ->
                                change.consume()
                                val v = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                volume = v
                                onSetVolume(v)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                    ) {
                        if (size.width > 0f && size.height > 0f) {
                            val r = size.height / 2f
                            drawRoundRect(
                                color = Color.White.copy(alpha = 0.22f),
                                topLeft = Offset.Zero,
                                size = size,
                                cornerRadius = CornerRadius(r, r)
                            )
                            val activeW = (size.width * volume).coerceIn(0f, size.width)
                            drawRoundRect(
                                color = Color.White,
                                topLeft = Offset.Zero,
                                size = Size(activeW, size.height),
                                cornerRadius = CornerRadius(r, r)
                            )
                            val thumbR = 5.dp.toPx()
                            val cx = if (size.width > thumbR * 2f) {
                                activeW.coerceIn(thumbR, size.width - thumbR)
                            } else {
                                size.width / 2f
                            }
                            drawCircle(
                                color = Color.White,
                                radius = thumbR,
                                center = Offset(cx, size.height / 2f)
                            )
                        }
                    }
                }
                Spacer(Modifier.width(10.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                    contentDescription = "Queue",
                    tint = tokens.fgSecondary,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .spatialFocusRing(CircleShape)
                        .clickable(onClick = onOpenQueue)
                        .padding(4.dp)
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Rounded.OpenInFull,
                    contentDescription = "Open Now Playing",
                    tint = tokens.fgSecondary,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .spatialFocusRing(CircleShape)
                        .clickable(onClick = onOpenNowPlaying)
                        .padding(4.dp)
                )
            }
        }
    }
}
