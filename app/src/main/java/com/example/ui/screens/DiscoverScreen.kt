package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.ThumbDownOffAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.PlaybackUiState
import com.example.data.remote.DownloadTaskState
import com.example.data.repository.DecadeFilter
import com.example.data.repository.DiscoverSectionData
import com.example.data.repository.DiscoverSectionId
import com.example.model.Track
import com.example.ui.DiscoverUiState
import com.example.ui.components.ExpressiveTopHeaderBar
import com.example.ui.components.HorizontalMusicCard
import com.example.ui.components.HomeTrackShelfSkeleton
import com.example.ui.components.LocalLargeScreenForestPalette
import com.example.ui.components.MUSIC_CARD_GAP
import com.example.ui.components.TrackListRow
import com.example.ui.components.rememberSkeletonShimmerBrush
import com.example.ui.theme.LocalShadeTokens
import com.example.ui.theme.SquircleShape

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    discoverState: DiscoverUiState,
    playback: PlaybackUiState,
    likedTrackIds: Set<String>,
    downloadedTrackIds: Set<String>,
    activeDownloads: Map<String, DownloadTaskState>,
    eqEnabled: Boolean = false,
    hasAppUpdate: Boolean = false,
    onLoadIfNeeded: () -> Unit,
    onRefresh: () -> Unit,
    onSelectDecade: (DecadeFilter) -> Unit,
    onLoadMoreSection: (DiscoverSectionId) -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSurpriseMe: () -> Unit,
    onToggleLike: (Track) -> Unit,
    onNotInterested: (Track) -> Unit,
    onTrackMore: (Track) -> Unit,
    onOpenListenIdentify: () -> Unit = {},
    onOpenEqualizer: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val forestPalette = LocalLargeScreenForestPalette.current
    var seeAllSectionName by rememberSaveable { mutableStateOf<String?>(null) }
    val seeAllSectionId = remember(seeAllSectionName) {
        seeAllSectionName?.let { name -> DiscoverSectionId.entries.firstOrNull { it.name == name } }
    }

    LaunchedEffect(Unit) {
        onLoadIfNeeded()
    }

    BackHandler(enabled = seeAllSectionId != null) {
        seeAllSectionName = null
    }

    if (seeAllSectionId != null) {
        val section = discoverState.sections.firstOrNull { it.id == seeAllSectionId }
        DiscoverSeeAllScreen(
            sectionId = seeAllSectionId,
            section = section,
            selectedDecade = discoverState.selectedDecade,
            isLoadingMore = seeAllSectionId in discoverState.loadingMoreSections,
            isDecadeLoading = discoverState.isDecadeLoading,
            playback = playback,
            likedTrackIds = likedTrackIds,
            downloadedTrackIds = downloadedTrackIds,
            activeDownloads = activeDownloads,
            onBack = { seeAllSectionName = null },
            onSelectDecade = onSelectDecade,
            onLoadMore = { onLoadMoreSection(seeAllSectionId) },
            onPlayTrack = onPlayTrack,
            onTogglePlayPause = onTogglePlayPause,
            onSurpriseMe = onSurpriseMe,
            onToggleLike = onToggleLike,
            onNotInterested = onNotInterested,
            onTrackMore = onTrackMore,
            modifier = modifier
        )
        return
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isCompact = maxWidth < 360.dp
        val isTablet = maxWidth >= 600.dp
        val sidePad = when {
            isTablet -> 28.dp
            isCompact -> 16.dp
            else -> 20.dp
        }
        val trackCardSize = if (isTablet) {
            172.dp
        } else {
            ((maxWidth - sidePad * 2 - 14.dp) * 0.46f).coerceIn(132.dp, 168.dp)
        }
        val itemSpacing = if (isTablet) 16.dp else 14.dp
        val showSkeletons = (discoverState.isLoading && discoverState.sections.isEmpty()) || discoverState.isDecadeLoading
        val skeletonBrush = if (showSkeletons) rememberSkeletonShimmerBrush() else null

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
                        text = "Discover",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Normal,
                            fontSize = 26.sp
                        ),
                        color = forestPalette.titleText
                    )
                    if (discoverState.isRefreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = forestPalette.sageAccent
                        )
                    } else {
                        IconButton(onClick = onRefresh) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Refresh Discover",
                                tint = forestPalette.secondaryText
                            )
                        }
                    }
                }
            } else {
                ExpressiveTopHeaderBar(
                    title = "Discover",
                    eqEnabled = eqEnabled,
                    onStatsClick = null,
                    onListenIdentifyClick = onOpenListenIdentify,
                    onEqualizerClick = onOpenEqualizer,
                    onSettingsClick = onOpenSettings,
                    showSettingsUpdateBadge = hasAppUpdate
                )
            }

            PullToRefreshBox(
                isRefreshing = discoverState.isRefreshing && discoverState.sections.isNotEmpty(),
                onRefresh = onRefresh,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("discover_feed_list"),
                    contentPadding = PaddingValues(
                        top = 6.dp,
                        bottom = if (forestPalette != null) 92.dp else 148.dp
                    )
                ) {
                    when {
                        discoverState.isLoading && discoverState.sections.isEmpty() && skeletonBrush != null -> {
                            item(key = "discover_skeleton_1") {
                                HomeTrackShelfSkeleton(
                                    sidePad = sidePad,
                                    cardSize = trackCardSize,
                                    itemSpacing = itemSpacing,
                                    brush = skeletonBrush,
                                    titleWidth = 172.dp
                                )
                                Spacer(Modifier.height(26.dp))
                            }
                            item(key = "discover_skeleton_2") {
                                HomeTrackShelfSkeleton(
                                    sidePad = sidePad,
                                    cardSize = trackCardSize,
                                    itemSpacing = itemSpacing,
                                    brush = skeletonBrush,
                                    titleWidth = 136.dp
                                )
                                Spacer(Modifier.height(26.dp))
                            }
                            item(key = "discover_skeleton_3") {
                                HomeTrackShelfSkeleton(
                                    sidePad = sidePad,
                                    cardSize = trackCardSize,
                                    itemSpacing = itemSpacing,
                                    brush = skeletonBrush,
                                    titleWidth = 152.dp
                                )
                            }
                        }

                        discoverState.errorMessage != null && discoverState.sections.isEmpty() -> {
                            item {
                                DiscoverStatusCard(
                                    icon = Icons.Rounded.CloudOff,
                                    title = "Unable to load Discover",
                                    body = discoverState.errorMessage,
                                    actionLabel = "Retry",
                                    onAction = onRefresh,
                                    modifier = Modifier.padding(horizontal = sidePad, vertical = 16.dp)
                                )
                            }
                        }

                        discoverState.sections.isEmpty() -> {
                            item {
                                DiscoverStatusCard(
                                    icon = Icons.Rounded.Explore,
                                    title = "Nothing new right now",
                                    body = "Pull down or tap refresh to load fresh tracks.",
                                    actionLabel = "Refresh",
                                    onAction = onRefresh,
                                    modifier = Modifier.padding(horizontal = sidePad, vertical = 16.dp)
                                )
                            }
                        }

                        else -> {
                            items(
                                items = discoverState.sections,
                                key = { it.id.name }
                            ) { section ->
                                DiscoverSectionShelf(
                                    section = section,
                                    selectedDecade = discoverState.selectedDecade,
                                    isDecadeLoading = discoverState.isDecadeLoading &&
                                        section.id == DiscoverSectionId.THROUGH_THE_DECADES,
                                    skeletonBrush = skeletonBrush,
                                    playback = playback,
                                    likedTrackIds = likedTrackIds,
                                    sidePad = sidePad,
                                    cardSize = trackCardSize,
                                    itemSpacing = itemSpacing,
                                    onSelectDecade = onSelectDecade,
                                    onSeeAll = { seeAllSectionName = section.id.name },
                                    onSurpriseMe = onSurpriseMe,
                                    onPlayTrack = { track ->
                                        if (playback.currentTrack?.id == track.id) {
                                            onTogglePlayPause()
                                        } else {
                                            onPlayTrack(track, section.tracks)
                                        }
                                    },
                                    onToggleLike = onToggleLike,
                                    onTrackMore = onTrackMore
                                )
                                Spacer(Modifier.height(26.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoverSectionShelf(
    section: DiscoverSectionData,
    selectedDecade: DecadeFilter,
    isDecadeLoading: Boolean,
    skeletonBrush: androidx.compose.ui.graphics.Brush?,
    playback: PlaybackUiState,
    likedTrackIds: Set<String>,
    sidePad: Dp,
    cardSize: Dp,
    itemSpacing: Dp,
    onSelectDecade: (DecadeFilter) -> Unit,
    onSeeAll: () -> Unit,
    onSurpriseMe: () -> Unit,
    onPlayTrack: (Track) -> Unit,
    onToggleLike: (Track) -> Unit,
    onTrackMore: (Track) -> Unit
) {
    val tokens = LocalShadeTokens.current
    val forestPalette = LocalLargeScreenForestPalette.current
    val titleColor = forestPalette?.titleText ?: tokens.fgPrimary
    val accentColor = forestPalette?.sageAccent ?: tokens.accent
    val pillBg = forestPalette?.glassSurfaceElevated
        ?: if (tokens.isDark) Color.White.copy(alpha = 0.08f) else tokens.bgRaised.copy(alpha = 0.90f)
    val pillBorder = forestPalette?.glassBorder
        ?: if (tokens.isDark) Color.White.copy(alpha = 0.12f) else tokens.hairlineDefault

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("discover_section_${section.id.name}")
    ) {
        // Clean editorial section header matching HomeScreen's CleanSectionHeader
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = sidePad, end = sidePad, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = section.title,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (section.id == DiscoverSectionId.OUTSIDE_YOUR_USUAL) {
                    Surface(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onSurpriseMe)
                            .testTag("discover_surprise_me_button"),
                        shape = CircleShape,
                        color = pillBg,
                        border = BorderStroke(1.dp, pillBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shuffle,
                                contentDescription = null,
                                tint = titleColor,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Surprise me",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                color = titleColor,
                                maxLines = 1
                            )
                        }
                    }
                }
                Text(
                    text = "See all",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = accentColor,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onSeeAll)
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag("discover_see_all_${section.id.name}")
                )
            }
        }

        if (section.id == DiscoverSectionId.THROUGH_THE_DECADES) {
            DecadeFilterChipsRow(
                selectedDecade = selectedDecade,
                onSelectDecade = onSelectDecade,
                sidePad = sidePad
            )
            Spacer(Modifier.height(12.dp))
        }

        if (isDecadeLoading && skeletonBrush != null) {
            HomeTrackShelfSkeleton(
                sidePad = sidePad,
                cardSize = cardSize,
                itemSpacing = itemSpacing,
                brush = skeletonBrush,
                titleWidth = 0.dp
            )
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = sidePad),
                horizontalArrangement = Arrangement.spacedBy(MUSIC_CARD_GAP)
            ) {
                items(
                    items = section.tracks.take(10),
                    key = { "${section.id.name}_${it.id}" },
                    contentType = { "music_card" }
                ) { track ->
                    val isCurrent = playback.currentTrack?.id == track.id
                    HorizontalMusicCard(
                        title = track.title,
                        subtitle = track.artist,
                        artworkUrl = track.artworkUrl,
                        isPlaying = isCurrent && playback.isPlaying,
                        isLiked = track.id in likedTrackIds,
                        onToggleLike = { onToggleLike(track) },
                        onClick = { onPlayTrack(track) },
                        onPlayClick = { onPlayTrack(track) },
                        onLongClick = { onTrackMore(track) }
                    )
                }
            }
        }
    }
}

@Composable
private fun DecadeFilterChipsRow(
    selectedDecade: DecadeFilter,
    onSelectDecade: (DecadeFilter) -> Unit,
    sidePad: Dp
) {
    val tokens = LocalShadeTokens.current
    val forestPalette = LocalLargeScreenForestPalette.current
    val inactiveBg = forestPalette?.glassSurfaceElevated
        ?: if (tokens.isDark) Color.White.copy(alpha = 0.065f) else tokens.bgRaised.copy(alpha = 0.86f)
    val inactiveBorder = forestPalette?.glassBorder
        ?: if (tokens.isDark) Color.White.copy(alpha = 0.12f) else tokens.hairlineDefault

    LazyRow(
        contentPadding = PaddingValues(horizontal = sidePad),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(DecadeFilter.entries, key = { it.name }) { decade ->
            val selected = decade == selectedDecade
            Surface(
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { onSelectDecade(decade) }
                    .testTag("discover_decade_${decade.label}"),
                shape = CircleShape,
                color = if (selected) {
                    forestPalette?.sageAccent ?: tokens.accent
                } else {
                    inactiveBg
                },
                border = if (selected) null else BorderStroke(1.dp, inactiveBorder)
            ) {
                Text(
                    text = decade.label,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                    ),
                    color = if (selected) {
                        forestPalette?.onPlayButton ?: tokens.onAccent
                    } else {
                        forestPalette?.secondaryText ?: tokens.fgPrimary
                    },
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        }
    }
}

@Composable
private fun DiscoverSeeAllScreen(
    sectionId: DiscoverSectionId,
    section: DiscoverSectionData?,
    selectedDecade: DecadeFilter,
    isLoadingMore: Boolean,
    isDecadeLoading: Boolean,
    playback: PlaybackUiState,
    likedTrackIds: Set<String>,
    downloadedTrackIds: Set<String>,
    activeDownloads: Map<String, DownloadTaskState>,
    onBack: () -> Unit,
    onSelectDecade: (DecadeFilter) -> Unit,
    onLoadMore: () -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSurpriseMe: () -> Unit,
    onToggleLike: (Track) -> Unit,
    onNotInterested: (Track) -> Unit,
    onTrackMore: (Track) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    val forestPalette = LocalLargeScreenForestPalette.current
    val titleColor = forestPalette?.titleText ?: tokens.fgPrimary
    val accentColor = forestPalette?.sageAccent ?: tokens.accent
    val onAccentColor = forestPalette?.onPlayButton ?: tokens.onAccent
    val tracks = section?.tracks.orEmpty()
    val listState = rememberLazyListState()

    val shouldLoadMore by remember(tracks.size, section?.hasMore, isLoadingMore) {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            (section?.hasMore == true) && !isLoadingMore && total > 0 && lastVisible >= total - 3
        }
    }

    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) {
            onLoadMore()
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val sidePad = if (maxWidth >= 600.dp) 28.dp else 20.dp

        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = (sidePad - 10.dp).coerceAtLeast(8.dp), end = sidePad, top = 14.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("discover_see_all_back")) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = titleColor
                    )
                }
                Text(
                    text = sectionId.title,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontFamily = if (forestPalette != null) FontFamily.Serif else MaterialTheme.typography.headlineSmall.fontFamily,
                        fontWeight = if (forestPalette != null) FontWeight.Normal else FontWeight.Bold
                    ),
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            if (sectionId == DiscoverSectionId.THROUGH_THE_DECADES) {
                DecadeFilterChipsRow(
                    selectedDecade = selectedDecade,
                    onSelectDecade = onSelectDecade,
                    sidePad = sidePad
                )
                Spacer(Modifier.height(10.dp))
            }

            if (tracks.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = sidePad, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { onPlayTrack(tracks.first(), tracks) },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = accentColor, contentColor = onAccentColor)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Play all", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            if (sectionId == DiscoverSectionId.OUTSIDE_YOUR_USUAL) {
                                onSurpriseMe()
                            } else {
                                val shuffled = tracks.shuffled()
                                onPlayTrack(shuffled.first(), shuffled)
                            }
                        },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, forestPalette?.glassBorder ?: tokens.hairlineStrong)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shuffle,
                            contentDescription = null,
                            tint = titleColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = if (sectionId == DiscoverSectionId.OUTSIDE_YOUR_USUAL) "Surprise me" else "Shuffle",
                            color = titleColor
                        )
                    }
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(
                    start = sidePad,
                    end = sidePad,
                    top = 4.dp,
                    bottom = if (forestPalette != null) 92.dp else 148.dp
                ),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (isDecadeLoading && tracks.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = accentColor)
                        }
                    }
                } else if (tracks.isEmpty()) {
                    item {
                        DiscoverStatusCard(
                            icon = Icons.Rounded.Explore,
                            title = "No songs available",
                            body = "Try another filter or come back later.",
                            actionLabel = "Go back",
                            onAction = onBack,
                            modifier = Modifier.padding(vertical = 16.dp)
                        )
                    }
                } else {
                    items(
                        items = tracks,
                        key = { "see_all_${sectionId.name}_${it.id}" }
                    ) { track ->
                        val isCurrent = playback.currentTrack?.id == track.id
                        TrackListRow(
                            track = track,
                            isCurrent = isCurrent,
                            isPlaying = playback.isPlaying,
                            isLiked = track.id in likedTrackIds,
                            isDownloaded = track.id in downloadedTrackIds,
                            downloadProgress = activeDownloads[track.id]?.progress,
                            onClick = {
                                if (isCurrent) onTogglePlayPause() else onPlayTrack(track, tracks)
                            },
                            onToggleLike = { onToggleLike(track) },
                            onMoreClick = { onTrackMore(track) },
                            trailingExtra = {
                                IconButton(
                                    onClick = { onNotInterested(track) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ThumbDownOffAlt,
                                        contentDescription = "Not interested",
                                        tint = tokens.fgTertiary,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        )
                    }
                    if (isLoadingMore) {
                        item(key = "see_all_loading_more") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 18.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    strokeWidth = 2.4.dp,
                                    color = accentColor
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoverStatusCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    val forestPalette = LocalLargeScreenForestPalette.current
    val cardBg = forestPalette?.glassSurfaceElevated ?: tokens.bgRaised
    val cardBorder = forestPalette?.glassBorder ?: tokens.hairlineDefault
    val accent = forestPalette?.sageAccent ?: tokens.accent
    val onAccent = forestPalette?.onPlayButton ?: tokens.onAccent

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = SquircleShape(22.dp),
        color = cardBg,
        border = BorderStroke(1.dp, cardBorder),
        shadowElevation = if (tokens.isDark) 0.dp else 1.5.dp
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = forestPalette?.secondaryText ?: tokens.fgSecondary,
                modifier = Modifier.size(28.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = forestPalette?.titleText ?: tokens.fgPrimary,
                textAlign = TextAlign.Center
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = forestPalette?.secondaryText ?: tokens.fgSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(2.dp))
            Button(
                onClick = onAction,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent)
            ) {
                Text(actionLabel, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
