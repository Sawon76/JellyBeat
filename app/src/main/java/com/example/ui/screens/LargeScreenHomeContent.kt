package com.example.ui.screens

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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.audio.PlaybackUiState
import com.example.data.local.UserSettings
import com.example.data.repository.SuggestedPlaylist
import com.example.model.Track
import com.example.ui.HomeShelf
import com.example.ui.HomeUiState
import com.example.ui.components.LargeScreenHeroSplitSkeleton
import com.example.ui.components.LargeScreenPlaylistRowSkeleton
import com.example.ui.components.LargeScreenSongShelfSkeleton
import com.example.ui.components.PlayingBarsIndicator
import com.example.ui.components.PlaylistCoverBanner
import com.example.ui.components.ShadeArtwork
import com.example.ui.components.formatTimeMs
import com.example.ui.components.rememberSkeletonShimmerBrush
import com.example.ui.components.spatialFocusRing
import com.example.ui.theme.LocalShadeTokens
import com.example.ui.theme.SquircleShape
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

/**
 * Spatial glass Home dashboard rendered inside the center pane of [com.example.ui.components.LargeScreenShell]
 * for Tablets, Laptops, and Android TV.
 *
 * Shows both visual Playlist Cards ("Made for you") and curated Music Shelves (songs) on the
 * primary Home ("For You") tab, plus dedicated Playlists grid, Artists grid, Trending, Downloads,
 * Favorites, and an in-pane Playlist Detail view.
 */
@Composable
fun LargeScreenHomeContent(
    homeState: HomeUiState,
    playback: PlaybackUiState,
    positionFlow: StateFlow<Long>,
    settings: UserSettings,
    likedTracks: List<Track>,
    likedTrackIds: Set<String>,
    downloadedTracks: List<Track>,
    savedPlaylistNames: Set<String> = emptySet(),
    artistAvatars: Map<String, String>,
    isListenTogetherPaired: Boolean,
    isListenTogetherPartnerOnline: Boolean,
    hasAppUpdate: Boolean,
    onOpenSearch: () -> Unit,
    onOpenListenTogether: () -> Unit,
    onOpenListenIdentify: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenSettings: () -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onTogglePlayPause: () -> Unit,
    onPlayArtist: (String) -> Unit,
    onToggleLike: (Track) -> Unit,
    onSaveSuggestedPlaylist: (SuggestedPlaylist) -> Unit = {},
    onTrackMore: (Track) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    val positionMs by positionFlow.collectAsState()
    var selectedMood by rememberSaveable { mutableStateOf("All") }
    var selectedTab by rememberSaveable { mutableStateOf("For You") }
    var openedPlaylistId by rememberSaveable { mutableStateOf<String?>(null) }

    val moodChips = remember {
        listOf("All", "Energize", "Feel good", "Relax", "Workout", "Sad", "Party", "Focus", "Romance", "Sleep")
    }
    val contentTabs = remember {
        listOf("For You", "Playlists", "Artists", "Trending", "Downloads", "Favorites")
    }

    val daylistTracks = remember(homeState.daylistTracks, homeState.shelves) {
        homeState.daylistTracks.ifEmpty {
            homeState.shelves.flatMap { it.tracks }.distinctBy { it.id }.take(20)
        }
    }
    val spotlightTrack = playback.currentTrack ?: daylistTracks.firstOrNull()

    val filteredPlaylists = remember(homeState.suggestedPlaylists, selectedMood) {
        if (selectedMood == "All") {
            homeState.suggestedPlaylists
        } else {
            homeState.suggestedPlaylists.filter { pl ->
                pl.title.contains(selectedMood, ignoreCase = true) ||
                    pl.categoryTag.contains(selectedMood, ignoreCase = true) ||
                    (selectedMood == "Relax" && pl.title.contains("Calm", ignoreCase = true)) ||
                    (selectedMood == "Feel good" && pl.title.contains("Cheer", ignoreCase = true)) ||
                    (selectedMood == "Energize" && pl.title.contains("Dance", ignoreCase = true)) ||
                    (selectedMood == "Romance" && pl.title.contains("Romantic", ignoreCase = true))
            }.ifEmpty { homeState.suggestedPlaylists }
        }
    }

    val filteredShelves = remember(homeState.shelves, selectedMood) {
        if (selectedMood == "All") {
            homeState.shelves
        } else {
            homeState.shelves.filter { shelf ->
                shelf.title.contains(selectedMood, ignoreCase = true) ||
                    shelf.subtitle.contains(selectedMood, ignoreCase = true)
            }.ifEmpty { homeState.shelves }
        }
    }

    val openedPlaylist = remember(homeState.suggestedPlaylists, openedPlaylistId) {
        openedPlaylistId?.let { id -> homeState.suggestedPlaylists.firstOrNull { it.id == id } }
    }

    val trendingTracks = remember(homeState.shelves, homeState.suggestedPlaylists) {
        homeState.suggestedPlaylists.firstOrNull { it.id == "trending_popular_mix" }?.tracks
            ?: homeState.shelves.firstOrNull { it.title.contains("Trending", ignoreCase = true) }?.tracks
            ?: daylistTracks
    }

    val surfaceSubtle = if (tokens.isDark) Color.White.copy(alpha = 0.07f) else tokens.bgElevated.copy(alpha = 0.78f)
    val borderSubtle = if (tokens.isDark) Color.White.copy(alpha = 0.12f) else tokens.hairlineDefault
    val showSkeletons = homeState.isLoading && (
        daylistTracks.isEmpty() || filteredPlaylists.isEmpty() || filteredShelves.isEmpty()
    )
    val skeletonBrush = if (showSkeletons) rememberSkeletonShimmerBrush() else null

    // If user clicked a playlist card, render the crisp in-pane Playlist Detail view
    if (openedPlaylist != null) {
        LargeScreenPlaylistDetailPane(
            playlist = openedPlaylist,
            playback = playback,
            likedTrackIds = likedTrackIds,
            isSaved = openedPlaylist.title.lowercase(Locale.ROOT) in savedPlaylistNames,
            surfaceSubtle = surfaceSubtle,
            borderSubtle = borderSubtle,
            onBack = { openedPlaylistId = null },
            onPlayTrack = onPlayTrack,
            onTogglePlayPause = onTogglePlayPause,
            onToggleLike = onToggleLike,
            onSave = { onSaveSuggestedPlaylist(openedPlaylist) },
            onTrackMore = onTrackMore,
            modifier = modifier
        )
        return
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(top = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Top Bar: Pill Search Bar + 4-Button Action Capsule (keeping current Settings icon)
        item(key = "spatial_top_bar") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = SquircleShape(14.dp),
                    color = surfaceSubtle,
                    border = BorderStroke(1.dp, borderSubtle),
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(SquircleShape(14.dp))
                        .spatialFocusRing(SquircleShape(14.dp))
                        .clickable(onClick = onOpenSearch)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Search",
                            tint = tokens.fgSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Search by artists, songs or albums",
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.fgSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = surfaceSubtle,
                    border = BorderStroke(1.dp, borderSubtle)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .spatialFocusRing(CircleShape)
                                .clickable(onClick = onOpenListenTogether)
                                .testTag("header_listen_together_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_listen_together),
                                contentDescription = "Listen Together",
                                tint = if (isListenTogetherPaired) tokens.accent else tokens.fgPrimary.copy(alpha = 0.90f),
                                modifier = Modifier.size(19.dp)
                            )
                            if (isListenTogetherPaired) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 5.dp, end = 5.dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (isListenTogetherPartnerOnline) Color(0xFF38D46A) else tokens.accent)
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .spatialFocusRing(CircleShape)
                                .clickable(onClick = onOpenListenIdentify)
                                .testTag("header_listen_identify_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_music_identify),
                                contentDescription = "Identify playing music",
                                tint = tokens.fgPrimary.copy(alpha = 0.90f),
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .spatialFocusRing(CircleShape)
                                .clickable(onClick = onOpenEqualizer)
                                .testTag("home_eq_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = "Equalizer",
                                tint = if (settings.eqEnabled) tokens.accent else tokens.fgPrimary.copy(alpha = 0.90f),
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .spatialFocusRing(CircleShape)
                                .clickable(onClick = onOpenSettings)
                                .testTag("header_settings_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "Settings",
                                tint = tokens.fgPrimary.copy(alpha = 0.90f),
                                modifier = Modifier.size(19.dp)
                            )
                            if (hasAppUpdate) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 5.dp, end = 5.dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFFFF8A00))
                                        .testTag("header_settings_update_dot")
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. Mood Filter Chips Row
        item(key = "spatial_mood_chips") {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(moodChips) { chip ->
                    val selected = selectedMood == chip
                    Surface(
                        shape = CircleShape,
                        color = if (selected) tokens.accent else surfaceSubtle,
                        border = if (selected) null else BorderStroke(1.dp, borderSubtle),
                        modifier = Modifier
                            .clip(CircleShape)
                            .spatialFocusRing(CircleShape)
                            .clickable { selectedMood = chip }
                    ) {
                        Text(
                            text = chip,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (selected) tokens.onAccent else tokens.fgPrimary.copy(alpha = 0.88f),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }

        // 3. Dual Hero Split Banner (or Skeleton while loading)
        item(key = "spatial_hero_split") {
            if (daylistTracks.isEmpty() && homeState.isLoading && skeletonBrush != null) {
                LargeScreenHeroSplitSkeleton(brush = skeletonBrush)
            } else {
            val totalMins = remember(daylistTracks) {
                (daylistTracks.sumOf { it.durationMs.takeIf { d -> d > 0L } ?: 200_000L } / 60_000L).toInt()
            }
            val durationLabel = remember(totalMins) {
                if (totalMins >= 60) "${totalMins / 60} hr ${totalMins % 60} min" else "$totalMins min"
            }
            val daylistLeadTrack = daylistTracks.firstOrNull()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(216.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Left Card: Playlist of the day
                Box(
                    modifier = Modifier
                        .weight(0.38f)
                        .fillMaxHeight()
                        .clip(SquircleShape(20.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(tokens.accent.copy(alpha = 0.24f), Color(0xFF1A2220))
                            )
                        )
                        .border(1.dp, tokens.accent.copy(alpha = 0.28f), SquircleShape(20.dp))
                        .spatialFocusRing(SquircleShape(20.dp))
                        .clickable {
                            if (daylistTracks.isNotEmpty()) {
                                onPlayTrack(daylistTracks.first(), daylistTracks)
                            }
                        }
                ) {
                    if (daylistLeadTrack != null && daylistLeadTrack.artworkUrl.isNotBlank()) {
                        AsyncImage(
                            model = daylistLeadTrack.artworkUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            alpha = 0.18f,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0f to Color.Black.copy(alpha = 0.45f),
                                        0.6f to tokens.accent.copy(alpha = 0.14f),
                                        1f to Color.Black.copy(alpha = 0.62f)
                                    )
                                )
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "${daylistTracks.size} songs · $durationLabel",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "Playlist of the day",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(26.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.18f))
                                )
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(52.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.28f))
                                )
                            }

                            Spacer(Modifier.width(12.dp))

                            Box(
                                modifier = Modifier
                                    .size(126.dp)
                                    .clip(SquircleShape(18.dp))
                                    .border(1.dp, Color.White.copy(alpha = 0.18f), SquircleShape(18.dp))
                            ) {
                                if (daylistLeadTrack != null && daylistLeadTrack.artworkUrl.isNotBlank()) {
                                    ShadeArtwork(
                                        url = daylistLeadTrack.artworkUrl,
                                        title = daylistLeadTrack.title,
                                        size = 126.dp,
                                        cornerRadius = 18.dp,
                                        source = daylistLeadTrack.source
                                    )
                                } else {
                                    PlaylistCoverBanner(
                                        tracks = daylistTracks,
                                        modifier = Modifier.fillMaxSize(),
                                        cornerRadius = 18.dp
                                    )
                                }
                            }

                            Spacer(Modifier.width(12.dp))

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(52.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.28f))
                                )
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(26.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.18f))
                                )
                            }
                        }
                    }
                }

                // Right Card: Featured Track / Now Playing Spotlight
                Box(
                    modifier = Modifier
                        .weight(0.62f)
                        .fillMaxHeight()
                        .clip(SquircleShape(20.dp))
                        .background(tokens.bgElevated)
                        .border(1.dp, borderSubtle, SquircleShape(20.dp))
                        .spatialFocusRing(SquircleShape(20.dp))
                        .clickable {
                            val sp = spotlightTrack
                            if (sp != null) {
                                if (playback.currentTrack?.id == sp.id) {
                                    onTogglePlayPause()
                                } else {
                                    onPlayTrack(sp, daylistTracks)
                                }
                            }
                        }
                ) {
                    if (spotlightTrack != null && spotlightTrack.artworkUrl.isNotBlank()) {
                        AsyncImage(
                            model = spotlightTrack.artworkUrl,
                            contentDescription = spotlightTrack.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Black.copy(alpha = 0.52f),
                                    0.5f to Color.Black.copy(alpha = 0.28f),
                                    1f to Color.Black.copy(alpha = 0.78f)
                                )
                            )
                    )

                    if (spotlightTrack != null) {
                        val isSpCurrent = playback.currentTrack?.id == spotlightTrack.id
                        val isSpPlaying = isSpCurrent && playback.isPlaying
                        val isSpLiked = spotlightTrack.id in likedTrackIds

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopStart)
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                val metaLine = listOfNotNull(
                                    spotlightTrack.artist.takeIf { it.isNotBlank() },
                                    spotlightTrack.releaseYear.takeIf { it.isNotBlank() }
                                ).joinToString(" · ")
                                Text(
                                    text = metaLine,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.80f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = spotlightTrack.title,
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(
                                    imageVector = if (isSpLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                                    contentDescription = "Like",
                                    tint = if (isSpLiked) tokens.accent else Color.White,
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .clickable { onToggleLike(spotlightTrack) }
                                        .padding(5.dp)
                                )
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "More options",
                                    tint = Color.White,
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .clickable { onTrackMore(spotlightTrack) }
                                        .padding(5.dp)
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.92f))
                                .clickable {
                                    if (isSpCurrent) onTogglePlayPause() else onPlayTrack(spotlightTrack, daylistTracks)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isSpPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isSpPlaying) "Pause" else "Play",
                                tint = Color(0xFF101214),
                                modifier = Modifier.size(28.dp)
                            )
                        }

                        val spDuration = (if (isSpCurrent) playback.durationMs else spotlightTrack.durationMs).coerceAtLeast(1L)
                        val spPos = if (isSpCurrent) positionMs else 0L
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomCenter)
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            LinearProgressIndicator(
                                progress = { (spPos.toFloat() / spDuration.toFloat()).coerceIn(0f, 1f) },
                                color = Color.White,
                                trackColor = Color.White.copy(alpha = 0.25f),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(3.dp)
                                    .clip(CircleShape)
                            )
                            Text(
                                text = "${formatTimeMs(spPos)} / ${formatTimeMs(spDuration)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
            }
            }
        }

        // 4. Tabbed Bar (For You | Playlists | Artists | Trending | Downloads | Favorites)
        item(key = "spatial_content_tabs") {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(22.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    contentTabs.forEach { tab ->
                        val active = selectedTab == tab
                        Column(
                            modifier = Modifier
                                .clip(SquircleShape(8.dp))
                                .spatialFocusRing(SquircleShape(8.dp))
                                .clickable { selectedTab = tab }
                                .padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.Start
                        ) {
                            Text(
                                text = tab,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (active) tokens.fgPrimary else tokens.fgSecondary
                            )
                            Spacer(Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .width(34.dp)
                                    .height(2.5.dp)
                                    .clip(CircleShape)
                                    .background(if (active) tokens.accent else Color.Transparent)
                            )
                        }
                    }
                }
                HorizontalDivider(color = borderSubtle)
            }
        }

        // 5. Tab Content
        when (selectedTab) {
            "For You" -> {
                // 5a. Made for you — Horizontal visual Playlist Cards (or skeleton while loading)
                if (filteredPlaylists.isNotEmpty()) {
                    item(key = "for_you_playlists_section") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Made for you",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = tokens.fgPrimary
                                )
                                Text(
                                    text = "See all",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = tokens.accent,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { selectedTab = "Playlists" }
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                items(filteredPlaylists, key = { "fy_pl_${it.id}" }) { pl ->
                                    val isPlCurrent = pl.tracks.any { it.id == playback.currentTrack?.id }
                                    LargeScreenPlaylistCard(
                                        playlist = pl,
                                        isSaved = pl.title.lowercase(Locale.ROOT) in savedPlaylistNames,
                                        isPlaying = isPlCurrent && playback.isPlaying,
                                        surfaceSubtle = surfaceSubtle,
                                        borderSubtle = borderSubtle,
                                        onOpen = { openedPlaylistId = pl.id },
                                        onPlay = {
                                            if (isPlCurrent) onTogglePlayPause()
                                            else if (pl.tracks.isNotEmpty()) onPlayTrack(pl.tracks.first(), pl.tracks)
                                        },
                                        onSave = { onSaveSuggestedPlaylist(pl) },
                                        modifier = Modifier.width(172.dp)
                                    )
                                }
                            }
                        }
                    }
                } else if (homeState.isLoading && skeletonBrush != null) {
                    item(key = "ls_skeleton_playlists") {
                        LargeScreenPlaylistRowSkeleton(brush = skeletonBrush)
                    }
                }

                // 5b. Curated Music Shelves (or skeletons while loading)
                if (filteredShelves.isNotEmpty()) {
                    items(
                        items = filteredShelves,
                        key = { "fy_shelf_${it.title}" }
                    ) { shelf: HomeShelf ->
                        val displayTitle = if (shelf.title.equals("Trending & Most Popular", ignoreCase = true)) {
                            "Trending now"
                        } else {
                            shelf.title
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = displayTitle,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = tokens.fgPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                items(shelf.tracks, key = { "fy_trk_${shelf.title}_${it.id}" }) { track ->
                                    LargeScreenSongCard(
                                        track = track,
                                        isCurrent = playback.currentTrack?.id == track.id,
                                        isPlaying = playback.isPlaying,
                                        onClick = { onPlayTrack(track, shelf.tracks) }
                                    )
                                }
                            }
                        }
                    }
                } else if (homeState.isLoading && skeletonBrush != null) {
                    item(key = "ls_skeleton_shelf_1") {
                        LargeScreenSongShelfSkeleton(brush = skeletonBrush, titleWidth = 144.dp)
                    }
                    item(key = "ls_skeleton_shelf_2") {
                        LargeScreenSongShelfSkeleton(brush = skeletonBrush, titleWidth = 188.dp)
                    }
                }
            }

            "Playlists" -> {
                // Multi-column grid of visual Playlist Cards
                items(filteredPlaylists.chunked(3), key = { "pl_grid_${it.first().id}" }) { rowPlaylists ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        rowPlaylists.forEach { pl ->
                            val isPlCurrent = pl.tracks.any { it.id == playback.currentTrack?.id }
                            LargeScreenPlaylistCard(
                                playlist = pl,
                                isSaved = pl.title.lowercase(Locale.ROOT) in savedPlaylistNames,
                                isPlaying = isPlCurrent && playback.isPlaying,
                                surfaceSubtle = surfaceSubtle,
                                borderSubtle = borderSubtle,
                                onOpen = { openedPlaylistId = pl.id },
                                onPlay = {
                                    if (isPlCurrent) onTogglePlayPause()
                                    else if (pl.tracks.isNotEmpty()) onPlayTrack(pl.tracks.first(), pl.tracks)
                                },
                                onSave = { onSaveSuggestedPlaylist(pl) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(3 - rowPlaylists.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            "Artists" -> {
                val artists = settings.favoriteArtists.ifEmpty {
                    daylistTracks.map { it.artist }.distinct().take(12)
                }
                items(artists.chunked(4), key = { "art_row_${it.first()}" }) { rowArtists ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        rowArtists.forEach { artistName ->
                            val avatar = artistAvatars[artistName.lowercase(Locale.ROOT)].orEmpty()
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(SquircleShape(16.dp))
                                    .background(surfaceSubtle)
                                    .border(1.dp, borderSubtle, SquircleShape(16.dp))
                                    .spatialFocusRing(SquircleShape(16.dp))
                                    .clickable { onPlayArtist(artistName) }
                                    .padding(12.dp)
                            ) {
                                ShadeArtwork(
                                    url = avatar,
                                    title = artistName,
                                    size = 72.dp,
                                    cornerRadius = 36.dp
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = artistName,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = tokens.fgPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                        repeat(4 - rowArtists.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            else -> {
                val tableTracks = when (selectedTab) {
                    "Trending" -> trendingTracks
                    "Downloads" -> downloadedTracks
                    "Favorites" -> likedTracks
                    else -> emptyList()
                }
                itemsIndexed(tableTracks, key = { idx, t -> "tbl_${selectedTab}_${idx}_${t.id}" }) { index, track ->
                    LargeScreenTrackTableRow(
                        index = index,
                        track = track,
                        isCurrent = playback.currentTrack?.id == track.id,
                        isPlaying = playback.isPlaying,
                        isLiked = track.id in likedTrackIds,
                        onPlay = {
                            if (playback.currentTrack?.id == track.id) onTogglePlayPause()
                            else onPlayTrack(track, tableTracks)
                        },
                        onToggleLike = { onToggleLike(track) },
                        onTrackMore = { onTrackMore(track) }
                    )
                }
            }
        }
    }
}

@Composable
private fun LargeScreenPlaylistCard(
    playlist: SuggestedPlaylist,
    isSaved: Boolean,
    isPlaying: Boolean,
    surfaceSubtle: Color,
    borderSubtle: Color,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    Surface(
        modifier = modifier
            .clip(SquircleShape(18.dp))
            .spatialFocusRing(SquircleShape(18.dp))
            .clickable(onClick = onOpen),
        shape = SquircleShape(18.dp),
        color = surfaceSubtle,
        border = BorderStroke(1.dp, borderSubtle)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
            ) {
                PlaylistCoverBanner(
                    tracks = playlist.tracks,
                    modifier = Modifier.fillMaxSize(),
                    cornerRadius = 12.dp
                )
                // Top-right Save bookmark badge
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.54f))
                        .clickable(onClick = onSave),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isSaved) Icons.Rounded.BookmarkAdded else Icons.Outlined.BookmarkBorder,
                        contentDescription = if (isSaved) "Saved" else "Save playlist",
                        tint = if (isSaved) tokens.accent else Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                }
                // Bottom-right accent Play/Pause circle
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(tokens.accent)
                        .clickable(enabled = playlist.tracks.isNotEmpty(), onClick = onPlay),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = tokens.onAccent,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = playlist.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = tokens.fgPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${playlist.tracks.size} songs · ${playlist.subtitle}",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.fgSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.height(30.dp)
                )
            }
        }
    }
}

@Composable
private fun LargeScreenSongCard(
    track: Track,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit
) {
    val tokens = LocalShadeTokens.current
    Column(
        modifier = Modifier
            .width(142.dp)
            .clip(SquircleShape(16.dp))
            .spatialFocusRing(SquircleShape(16.dp))
            .clickable(onClick = onClick)
            .padding(2.dp)
    ) {
        Box {
            ShadeArtwork(
                url = track.artworkUrl,
                title = track.title,
                size = 138.dp,
                cornerRadius = 14.dp,
                source = track.source
            )
            if (isCurrent) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center
                ) {
                    PlayingBarsIndicator(isPlaying = isPlaying)
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = track.title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (isCurrent) tokens.accent else tokens.fgPrimary,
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

@Composable
private fun LargeScreenPlaylistDetailPane(
    playlist: SuggestedPlaylist,
    playback: PlaybackUiState,
    likedTrackIds: Set<String>,
    isSaved: Boolean,
    surfaceSubtle: Color,
    borderSubtle: Color,
    onBack: () -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onTogglePlayPause: () -> Unit,
    onToggleLike: (Track) -> Unit,
    onSave: () -> Unit,
    onTrackMore: (Track) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    val isPlCurrent = playlist.tracks.any { it.id == playback.currentTrack?.id }
    val isPlPlaying = isPlCurrent && playback.isPlaying

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(top = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "pl_detail_header") {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .clip(CircleShape)
                        .spatialFocusRing(CircleShape)
                        .clickable(onClick = onBack)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = tokens.fgPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Back to Home",
                        style = MaterialTheme.typography.labelLarge,
                        color = tokens.fgPrimary
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    PlaylistCoverBanner(
                        tracks = playlist.tracks,
                        modifier = Modifier.size(92.dp),
                        cornerRadius = 16.dp
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "${playlist.categoryTag.uppercase(Locale.ROOT)} · ${playlist.tracks.size} songs",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.accent
                        )
                        Text(
                            text = playlist.title,
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = tokens.fgPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = playlist.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.fgSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = {
                                if (isPlCurrent) onTogglePlayPause()
                                else if (playlist.tracks.isNotEmpty()) onPlayTrack(playlist.tracks.first(), playlist.tracks)
                            },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = tokens.accent, contentColor = tokens.onAccent)
                        ) {
                            Icon(
                                imageVector = if (isPlPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (isPlPlaying) "Pause" else "Play")
                        }
                        Surface(
                            shape = CircleShape,
                            color = surfaceSubtle,
                            border = BorderStroke(1.dp, borderSubtle),
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .clickable {
                                    if (playlist.tracks.isNotEmpty()) {
                                        val shuffled = playlist.tracks.shuffled()
                                        onPlayTrack(shuffled.first(), shuffled)
                                    }
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Shuffle, contentDescription = "Shuffle", tint = tokens.fgPrimary, modifier = Modifier.size(18.dp))
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = if (isSaved) tokens.accent.copy(alpha = 0.20f) else surfaceSubtle,
                            border = BorderStroke(1.dp, if (isSaved) tokens.accent else borderSubtle),
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onSave)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isSaved) Icons.Rounded.BookmarkAdded else Icons.Outlined.BookmarkBorder,
                                    contentDescription = if (isSaved) "Saved" else "Save",
                                    tint = if (isSaved) tokens.accent else tokens.fgPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(color = borderSubtle)
            }
        }

        itemsIndexed(playlist.tracks, key = { idx, t -> "pld_${playlist.id}_${idx}_${t.id}" }) { index, track ->
            LargeScreenTrackTableRow(
                index = index,
                track = track,
                isCurrent = playback.currentTrack?.id == track.id,
                isPlaying = playback.isPlaying,
                isLiked = track.id in likedTrackIds,
                onPlay = {
                    if (playback.currentTrack?.id == track.id) onTogglePlayPause()
                    else onPlayTrack(track, playlist.tracks)
                },
                onToggleLike = { onToggleLike(track) },
                onTrackMore = { onTrackMore(track) }
            )
        }
    }
}

@Composable
private fun LargeScreenTrackTableRow(
    index: Int,
    track: Track,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isLiked: Boolean,
    onPlay: () -> Unit,
    onToggleLike: () -> Unit,
    onTrackMore: () -> Unit
) {
    val tokens = LocalShadeTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SquircleShape(12.dp))
            .background(if (isCurrent) tokens.accent.copy(alpha = 0.14f) else Color.Transparent)
            .spatialFocusRing(SquircleShape(12.dp))
            .clickable(onClick = onPlay)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier.width(26.dp),
            contentAlignment = Alignment.Center
        ) {
            if (isCurrent) {
                PlayingBarsIndicator(isPlaying = isPlaying)
            } else {
                Text(
                    text = "${index + 1}",
                    style = MaterialTheme.typography.labelMedium,
                    color = tokens.fgTertiary
                )
            }
        }

        ShadeArtwork(
            url = track.artworkUrl,
            title = track.title,
            size = 42.dp,
            cornerRadius = 10.dp,
            source = track.source
        )

        Text(
            text = track.title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (isCurrent) tokens.accent else tokens.fgPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(0.42f)
        )

        Text(
            text = track.artist,
            style = MaterialTheme.typography.bodySmall,
            color = tokens.fgSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(0.32f)
        )

        Text(
            text = if (track.durationMs > 0L) formatTimeMs(track.durationMs) else "--:--",
            style = MaterialTheme.typography.labelSmall,
            color = tokens.fgTertiary,
            modifier = Modifier.width(44.dp),
            textAlign = TextAlign.End
        )

        Icon(
            imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
            contentDescription = if (isLiked) "Unlike" else "Like",
            tint = if (isLiked) tokens.accent else tokens.fgTertiary,
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .clickable(onClick = onToggleLike)
                .padding(5.dp)
        )
        Icon(
            imageVector = Icons.Rounded.MoreVert,
            contentDescription = "Track options",
            tint = tokens.fgSecondary,
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .clickable(onClick = onTrackMore)
                .padding(5.dp)
        )
    }
}
