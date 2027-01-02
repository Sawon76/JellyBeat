package com.example.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import com.example.ui.theme.SquircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.ThumbDownOffAlt
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.example.audio.PlaybackUiState
import com.example.data.local.UserSettings
import com.example.data.repository.SuggestedPlaylist
import com.example.model.Track
import com.example.ui.HomeShelf
import com.example.ui.HomeUiState
import com.example.ui.components.ARTIST_CARD_DEFAULT_SIZE
import com.example.ui.components.ArtistCard
import com.example.ui.components.ExpressiveTopHeaderBar
import com.example.ui.components.HorizontalMusicCard
import com.example.ui.components.HomeArtistsRowSkeleton
import com.example.ui.components.HomeDaylistCardSkeleton
import com.example.ui.components.HomeMadeForYouSkeleton
import com.example.ui.components.HomeTrackShelfSkeleton
import com.example.ui.components.MUSIC_CARD_GAP
import com.example.ui.components.MusicCard
import com.example.ui.components.LiquidGlassFrostedSheet
import com.example.ui.components.PlayingBarsIndicator
import com.example.ui.components.PlaylistCoverBanner
import com.example.ui.components.ShadeArtwork
import com.example.ui.components.rememberSkeletonShimmerBrush
import com.example.ui.theme.LocalShadeTokens
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    homeState: HomeUiState,
    playback: PlaybackUiState,
    settings: UserSettings,
    recentTracks: List<Track>,
    savedPlaylistNames: Set<String> = emptySet(),
    likedTrackIds: Set<String> = emptySet(),
    artistAvatars: Map<String, String> = emptyMap(),
    onPlayTrack: (Track, List<Track>) -> Unit,
    onTogglePlayPause: () -> Unit = {},
    onPlayArtist: (String) -> Unit = {},
    onToggleLike: (Track) -> Unit = {},
    onDislikeTrack: (Track) -> Unit = {},
    onPlayNextPlaylist: (List<Track>, String) -> Unit = { _, _ -> },
    onAddPlaylistToQueue: (List<Track>, String) -> Unit = { _, _ -> },
    onSaveSuggestedPlaylist: (SuggestedPlaylist) -> Unit = {},
    onRefreshHome: () -> Unit,
    onOpenListenIdentify: () -> Unit = {},
    onOpenListenTogether: () -> Unit = {},
    isListenTogetherPaired: Boolean = false,
    isListenTogetherPartnerOnline: Boolean = false,
    onOpenEqualizer: () -> Unit,
    onOpenStats: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    hasAppUpdate: Boolean = false,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    var openedPlaylist by remember { mutableStateOf<SuggestedPlaylist?>(null) }
    var selectedMood by rememberSaveable { mutableStateOf("All") }
    var isPullRefreshing by remember { mutableStateOf(false) }

    LaunchedEffect(homeState.isLoading, isPullRefreshing) {
        if (isPullRefreshing && !homeState.isLoading) {
            isPullRefreshing = false
        }
    }

    val pullToRefreshState = rememberPullToRefreshState()
    val pullOffsetFraction by animateFloatAsState(
        targetValue = pullToRefreshState.distanceFraction.coerceIn(0f, 1.35f),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "homePullSpring"
    )

    val moodChips = remember {
        listOf("All", "Relax", "Workout", "Energize", "Feel good", "Playlists", "Artists", "Trending")
    }

    val heroTracks = remember(homeState.daylistTracks, homeState.shelves) {
        homeState.daylistTracks.ifEmpty {
            homeState.shelves.flatMap { it.tracks }.distinctBy { it.id }.take(8)
        }
    }

    val filteredShelves = remember(homeState.shelves, selectedMood) {
        when (selectedMood) {
            "Artists" -> homeState.shelves.filter {
                it.title.contains("Artist", ignoreCase = true) ||
                    it.title.contains("Picked", ignoreCase = true) ||
                    it.title.contains("More From", ignoreCase = true) ||
                    it.title.contains("Because You", ignoreCase = true)
            }.ifEmpty { homeState.shelves }
            "Trending" -> homeState.shelves.filter {
                it.title.contains("Trending", ignoreCase = true) ||
                    it.title.contains("Popular", ignoreCase = true) ||
                    it.title.contains("Hits", ignoreCase = true)
            }.ifEmpty { homeState.shelves }
            "Relax", "Workout", "Energize", "Feel good" -> homeState.shelves.filter {
                it.title.contains(selectedMood, ignoreCase = true) ||
                    it.subtitle.contains(selectedMood, ignoreCase = true)
            }.ifEmpty { homeState.shelves }
            else -> homeState.shelves
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
    ) {
        val isCompact = maxWidth < 360.dp
        val isTablet = maxWidth >= 600.dp
        val sidePad = when {
            isTablet -> 28.dp
            isCompact -> 16.dp
            else -> 20.dp
        }
        val heroArtworkHeight = when {
            isTablet -> 252.dp
            isCompact -> 184.dp
            else -> 212.dp
        }
        val trackCardSize = if (isTablet) {
            172.dp
        } else {
            ((maxWidth - sidePad * 2 - 14.dp) * 0.46f).coerceIn(132.dp, 168.dp)
        }
        val artistAvatarSize = when {
            isTablet -> 88.dp
            isCompact -> 68.dp
            else -> 76.dp
        }
        val madeForYouGroupWidth = if (isTablet) {
            minOf(maxWidth - sidePad * 2 - 24.dp, 460.dp)
        } else {
            (maxWidth - sidePad * 2 - 18.dp).coerceAtLeast(260.dp)
        }
        val showSkeletons = homeState.isLoading && (
            heroTracks.isEmpty() || homeState.shelves.isEmpty() || homeState.suggestedPlaylists.isEmpty()
        )
        val skeletonBrush = if (showSkeletons) rememberSkeletonShimmerBrush() else null

        PullToRefreshBox(
            isRefreshing = isPullRefreshing || (homeState.isLoading && homeState.shelves.isNotEmpty()),
            onRefresh = {
                isPullRefreshing = true
                onRefreshHome()
            },
            state = pullToRefreshState,
            indicator = {
                val refreshingNow = isPullRefreshing || (homeState.isLoading && homeState.shelves.isNotEmpty())
                val fraction = if (refreshingNow) 1f else pullToRefreshState.distanceFraction.coerceIn(0f, 1.35f)
                if (refreshingNow || fraction > 0.04f) {
                    val scale = if (refreshingNow) 1f else fraction.coerceIn(0f, 1f)
                    val topOffset = (fraction.coerceAtMost(1.2f) * 56f - 40f).coerceAtLeast(-40f)
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .graphicsLayer {
                                translationY = topOffset.dp.toPx()
                                scaleX = scale
                                scaleY = scale
                                alpha = scale
                            }
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(
                                if (tokens.isDark) Color(0xB816181A) else tokens.bgRaised.copy(alpha = 0.90f)
                            )
                            .background(tokens.accent.copy(alpha = if (tokens.isDark) 0.16f else 0.12f))
                            .border(
                                width = 1.dp,
                                brush = Brush.verticalGradient(
                                    0.0f to tokens.accent.copy(alpha = 0.58f),
                                    0.5f to Color.White.copy(alpha = 0.18f),
                                    1.0f to tokens.accent.copy(alpha = 0.22f)
                                ),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (refreshingNow) {
                            CircularProgressIndicator(
                                color = tokens.accent,
                                trackColor = tokens.accent.copy(alpha = 0.22f),
                                strokeWidth = 2.4.dp,
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Pull to refresh",
                                tint = tokens.accent,
                                modifier = Modifier
                                    .size(20.dp)
                                    .graphicsLayer {
                                        rotationZ = fraction * 270f
                                    }
                            )
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxSize()
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationY = pullOffsetFraction * 56.dp.toPx()
                    },
                contentPadding = PaddingValues(bottom = 140.dp)
            ) {
        // Expressive Top Header ("Good afternoon, SSAW" + "JellyBeat" + unified 4-button glass capsule)
        item {
            val userLabel = settings.userName.trim()
            val subtitleText = if (userLabel.isNotBlank()) {
                "${homeState.greeting}, $userLabel"
            } else {
                homeState.greeting
            }
            ExpressiveTopHeaderBar(
                title = "JellyBeat",
                subtitle = subtitleText,
                eqEnabled = settings.eqEnabled,
                onHistoryOrRefreshClick = null,
                onStatsClick = null,
                onListenIdentifyClick = onOpenListenIdentify,
                onListenTogetherClick = onOpenListenTogether,
                isListenTogetherPaired = isListenTogetherPaired,
                isListenTogetherPartnerOnline = isListenTogetherPartnerOnline,
                onEqualizerClick = onOpenEqualizer,
                onSettingsClick = onOpenSettings,
                showSettingsUpdateBadge = hasAppUpdate
            )
            if (settings.privateSession) {
                Row(
                    modifier = Modifier.padding(start = sidePad, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = tokens.statusWarning.copy(alpha = 0.16f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VisibilityOff,
                                contentDescription = "Private Session",
                                tint = tokens.statusWarning,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "PRIVATE SESSION",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.statusWarning
                            )
                        }
                    }
                }
            }
        }

        // Mood & Filter Pills Row (translucent accent-harmonized glass pills)
        item {
            val inactiveChipBg = if (tokens.isDark) Color.White.copy(alpha = 0.065f) else tokens.bgRaised.copy(alpha = 0.86f)
            val inactiveChipBorder = if (tokens.isDark) Color.White.copy(alpha = 0.12f) else tokens.hairlineDefault
            LazyRow(
                contentPadding = PaddingValues(horizontal = sidePad),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 4.dp, bottom = 18.dp)
            ) {
                items(moodChips) { chip ->
                    val selected = selectedMood == chip
                    Surface(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { selectedMood = chip },
                        shape = CircleShape,
                        color = if (selected) tokens.accent else inactiveChipBg,
                        border = if (selected) null else BorderStroke(1.dp, inactiveChipBorder)
                    ) {
                        Text(
                            text = chip,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (selected) tokens.onAccent else tokens.fgPrimary.copy(alpha = 0.88f),
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp)
                        )
                    }
                }
            }
        }

        // Framed Glass Daylist Hero Card (or Skeleton while loading)
        if (selectedMood != "Playlists") {
            if (heroTracks.isNotEmpty()) {
                item {
                    val pagerState = rememberPagerState(
                        initialPage = 0,
                        pageCount = { heroTracks.size }
                    )
                    val daylistLabel = remember(homeState.greeting) {
                        val lower = homeState.greeting.lowercase(Locale.ROOT)
                        val slot = when {
                            "morning" in lower -> "morning"
                            "afternoon" in lower -> "afternoon"
                            "evening" in lower -> "evening"
                            else -> "night"
                        }
                        "Your $slot daylist"
                    }
                    HorizontalPager(
                        state = pagerState,
                        contentPadding = PaddingValues(horizontal = sidePad),
                        pageSpacing = 12.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_hero_carousel")
                    ) { page ->
                        val track = heroTracks[page]
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            HeroDaylistGlassCard(
                                track = track,
                                daylistLabel = daylistLabel,
                                artworkHeight = heroArtworkHeight,
                                isCurrent = playback.currentTrack?.id == track.id,
                                isPlaying = playback.isPlaying,
                                onPlay = { onPlayTrack(track, heroTracks) },
                                onShuffle = {
                                    val shuffled = heroTracks.shuffled()
                                    onPlayTrack(shuffled.first(), shuffled)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 560.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            } else if (homeState.isLoading && skeletonBrush != null) {
                item(key = "skeleton_daylist") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = sidePad),
                        contentAlignment = Alignment.Center
                    ) {
                        HomeDaylistCardSkeleton(
                            artworkHeight = heroArtworkHeight,
                            brush = skeletonBrush,
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 560.dp)
                        )
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }

        // Made for you — Unified 4:5 portrait MusicCards
        if (homeState.suggestedPlaylists.isNotEmpty() && (selectedMood == "All" || selectedMood == "Playlists")) {
            item {
                CleanSectionHeader(
                    title = "Made for you",
                    sidePad = sidePad
                )
                if (selectedMood == "Playlists") {
                    val cols = if (isTablet) 3 else 2
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = sidePad),
                        verticalArrangement = Arrangement.spacedBy(MUSIC_CARD_GAP)
                    ) {
                        homeState.suggestedPlaylists.chunked(cols).forEach { rowPlaylists ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(MUSIC_CARD_GAP)
                            ) {
                                rowPlaylists.forEach { playlist ->
                                    val isPlCurrent = playlist.tracks.any { it.id == playback.currentTrack?.id }
                                    val isSaved = playlist.title.lowercase(Locale.ROOT) in savedPlaylistNames
                                    val collageUrls = playlist.tracks.mapNotNull { it.artworkUrl.takeIf(String::isNotBlank) }.distinct().take(4)
                                    val art = collageUrls.firstOrNull().orEmpty()
                                    MusicCard(
                                        title = playlist.title,
                                        subtitle = "${playlist.tracks.size} songs",
                                        artworkUrl = art,
                                        collageArtworkUrls = collageUrls,
                                        isPlaying = isPlCurrent && playback.isPlaying,
                                        onClick = { openedPlaylist = playlist },
                                        onPlayClick = if (playlist.tracks.isNotEmpty()) {
                                            {
                                                if (isPlCurrent) onTogglePlayPause()
                                                else onPlayTrack(playlist.tracks.first(), playlist.tracks)
                                            }
                                        } else null,
                                        isPlaylistAdded = isSaved,
                                        onAddToPlaylistClick = { onSaveSuggestedPlaylist(playlist) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("suggested_playlist_${playlist.id}")
                                    )
                                }
                                repeat(cols - rowPlaylists.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = sidePad),
                        horizontalArrangement = Arrangement.spacedBy(MUSIC_CARD_GAP)
                    ) {
                        items(
                            items = homeState.suggestedPlaylists,
                            key = { "mfy_card_${it.id}" }
                        ) { playlist ->
                            val isPlCurrent = playlist.tracks.any { it.id == playback.currentTrack?.id }
                            val isSaved = playlist.title.lowercase(Locale.ROOT) in savedPlaylistNames
                            val collageUrls = playlist.tracks.mapNotNull { it.artworkUrl.takeIf(String::isNotBlank) }.distinct().take(4)
                            val art = collageUrls.firstOrNull().orEmpty()
                            HorizontalMusicCard(
                                title = playlist.title,
                                subtitle = "${playlist.tracks.size} songs",
                                artworkUrl = art,
                                collageArtworkUrls = collageUrls,
                                isPlaying = isPlCurrent && playback.isPlaying,
                                onClick = { openedPlaylist = playlist },
                                onPlayClick = if (playlist.tracks.isNotEmpty()) {
                                    {
                                        if (isPlCurrent) onTogglePlayPause()
                                        else onPlayTrack(playlist.tracks.first(), playlist.tracks)
                                    }
                                } else null,
                                isPlaylistAdded = isSaved,
                                onAddToPlaylistClick = { onSaveSuggestedPlaylist(playlist) },
                                modifier = Modifier.testTag("suggested_playlist_${playlist.id}")
                            )
                        }
                    }
                }
                Spacer(Modifier.height(26.dp))
            }
        }

        // Your favorite artists — Unified 4:5 portrait MusicCards
        if (settings.favoriteArtists.isNotEmpty() && (selectedMood == "All" || selectedMood == "Artists")) {
            item {
                CleanSectionHeader(
                    title = "Your favorite artists",
                    sidePad = sidePad
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = sidePad),
                    horizontalArrangement = Arrangement.spacedBy(MUSIC_CARD_GAP)
                ) {
                    items(settings.favoriteArtists, key = { "fav_artist_${it.lowercase(Locale.ROOT)}" }) { artistName ->
                        val resolvedAvatar = artistAvatars[artistName.lowercase(Locale.ROOT)].orEmpty()
                        val fallbackArtwork = remember(homeState.shelves, artistName, resolvedAvatar) {
                            if (resolvedAvatar.isNotBlank()) {
                                resolvedAvatar
                            } else {
                                homeState.shelves
                                    .flatMap { it.tracks }
                                    .firstOrNull { it.artist.contains(artistName, ignoreCase = true) && it.artworkUrl.isNotBlank() }
                                    ?.artworkUrl
                                    .orEmpty()
                            }
                        }
                        ArtistCard(
                            name = artistName,
                            artworkUrl = fallbackArtwork,
                            onClick = { onPlayArtist(artistName) },
                            modifier = Modifier.width(ARTIST_CARD_DEFAULT_SIZE)
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }

        // Recently Played
        if (recentTracks.isNotEmpty() && selectedMood == "All") {
            item {
                CleanSectionHeader(
                    title = "Recently played",
                    sidePad = sidePad
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = sidePad),
                    horizontalArrangement = Arrangement.spacedBy(MUSIC_CARD_GAP)
                ) {
                    items(recentTracks.take(12), key = { "recent_${it.id}" }) { track ->
                        val isCurrent = playback.currentTrack?.id == track.id
                        HorizontalMusicCard(
                            title = track.title,
                            subtitle = track.artist,
                            artworkUrl = track.artworkUrl,
                            isPlaying = isCurrent && playback.isPlaying,
                            isLiked = track.id in likedTrackIds,
                            onToggleLike = { onToggleLike(track) },
                            onClick = {
                                if (isCurrent) onTogglePlayPause() else onPlayTrack(track, recentTracks)
                            },
                            onPlayClick = {
                                if (isCurrent) onTogglePlayPause() else onPlayTrack(track, recentTracks)
                            }
                        )
                    }
                }
                Spacer(Modifier.height(26.dp))
            }
        }

        // Loading Skeletons / Error state
        if (homeState.isLoading && homeState.shelves.isEmpty() && skeletonBrush != null) {
            if (homeState.suggestedPlaylists.isEmpty()) {
                item(key = "skeleton_made_for_you") {
                    HomeMadeForYouSkeleton(sidePad = sidePad, brush = skeletonBrush)
                    Spacer(Modifier.height(26.dp))
                }
            }
            if (settings.favoriteArtists.isEmpty()) {
                item(key = "skeleton_artists") {
                    HomeArtistsRowSkeleton(
                        sidePad = sidePad,
                        avatarSize = artistAvatarSize,
                        brush = skeletonBrush
                    )
                    Spacer(Modifier.height(24.dp))
                }
            }
            item(key = "skeleton_shelf_1") {
                HomeTrackShelfSkeleton(
                    sidePad = sidePad,
                    cardSize = trackCardSize,
                    itemSpacing = if (isTablet) 16.dp else 14.dp,
                    brush = skeletonBrush,
                    titleWidth = 140.dp
                )
                Spacer(Modifier.height(26.dp))
            }
            item(key = "skeleton_shelf_2") {
                HomeTrackShelfSkeleton(
                    sidePad = sidePad,
                    cardSize = trackCardSize,
                    itemSpacing = if (isTablet) 16.dp else 14.dp,
                    brush = skeletonBrush,
                    titleWidth = 196.dp
                )
                Spacer(Modifier.height(26.dp))
            }
        } else if (homeState.errorMessage != null && homeState.shelves.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    shape = SquircleShape(22.dp),
                    color = tokens.bgRaised,
                    border = BorderStroke(1.dp, tokens.hairlineDefault),
                    shadowElevation = 0.dp
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(homeState.errorMessage, style = MaterialTheme.typography.bodyMedium, color = tokens.fgSecondary)
                        Button(
                            onClick = onRefreshHome,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = tokens.accent, contentColor = tokens.onAccent)
                        ) {
                            Text("Retry", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }

        // Curated Music Shelves
        if (selectedMood != "Playlists") {
            items(
                items = filteredShelves,
                key = { it.title },
                contentType = { "music_shelf" }
            ) { shelf: HomeShelf ->
                val displayTitle = when {
                    shelf.title.equals("Trending & Most Popular", ignoreCase = true) -> "Trending now"
                    else -> shelf.title
                }
                if (shelf.isFestive) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = sidePad)
                            .padding(bottom = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                if (!shelf.badgeText.isNullOrBlank()) {
                                    Surface(
                                        shape = CircleShape,
                                        color = tokens.accent.copy(alpha = 0.16f),
                                        border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.35f))
                                    ) {
                                        Text(
                                            text = shelf.badgeText,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = tokens.accent,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                        )
                                    }
                                    Spacer(Modifier.height(6.dp))
                                }
                                Text(
                                    text = displayTitle,
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    color = tokens.fgPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (shelf.subtitle.isNotBlank()) {
                                    Text(
                                        text = shelf.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.fgSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (shelf.tracks.isNotEmpty()) {
                                Spacer(Modifier.width(10.dp))
                                Surface(
                                    onClick = { onPlayTrack(shelf.tracks.first(), shelf.tracks) },
                                    shape = CircleShape,
                                    color = tokens.accent
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = "Play festive songs",
                                            tint = tokens.onAccent,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "Play",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = tokens.onAccent
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    CleanSectionHeader(
                        title = displayTitle,
                        sidePad = sidePad
                    )
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = sidePad),
                    horizontalArrangement = Arrangement.spacedBy(MUSIC_CARD_GAP)
                ) {
                    items(
                        items = shelf.tracks,
                        key = { "${shelf.title}_${it.id}" },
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
                            onClick = {
                                if (isCurrent) onTogglePlayPause() else onPlayTrack(track, shelf.tracks)
                            },
                            onPlayClick = {
                                if (isCurrent) onTogglePlayPause() else onPlayTrack(track, shelf.tracks)
                            }
                        )
                    }
                }
                Spacer(Modifier.height(26.dp))
            }
        }
        }
        }
    }

    openedPlaylist?.let { playlist ->
        val isSaved = playlist.title.lowercase(Locale.ROOT) in savedPlaylistNames
        val isPlaylistCurrent = playlist.tracks.any { it.id == playback.currentTrack?.id }
        val isPlaylistPlaying = isPlaylistCurrent && playback.isPlaying
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val screenHeightDp = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
        val actionFill = if (tokens.isDark) Color.White.copy(alpha = 0.08f) else tokens.bgOverlay
        val actionBorder = if (tokens.isDark) Color.White.copy(alpha = 0.12f) else tokens.hairlineDefault
        ModalBottomSheet(
            onDismissRequest = { openedPlaylist = null },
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
                    .navigationBarsPadding()
            ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(bottom = 14.dp)
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(tokens.fgTertiary.copy(alpha = 0.36f))
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    PlaylistCoverBanner(
                        tracks = playlist.tracks,
                        modifier = Modifier.size(72.dp),
                        cornerRadius = 16.dp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = playlist.categoryTag.uppercase(Locale.ROOT),
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.accent
                            )
                            Text(
                                text = "· ${playlist.tracks.size} songs",
                                style = MaterialTheme.typography.labelMedium,
                                color = tokens.fgSecondary
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = playlist.title,
                            style = MaterialTheme.typography.headlineMedium,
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
                            } else if (playlist.tracks.isNotEmpty()) {
                                onPlayTrack(playlist.tracks.first(), playlist.tracks)
                            }
                        },
                        enabled = playlist.tracks.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.accent,
                            contentColor = tokens.onAccent
                        ),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                    ) {
                        Icon(
                            imageVector = if (isPlaylistPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isPlaylistPlaying) "Pause" else "Play Mix",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Surface(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .clickable(enabled = playlist.tracks.isNotEmpty()) {
                                val shuffled = playlist.tracks.shuffled()
                                onPlayTrack(shuffled.first(), shuffled)
                            },
                        shape = CircleShape,
                        color = actionFill,
                        border = BorderStroke(1.dp, actionBorder)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Shuffle, contentDescription = "Shuffle", tint = tokens.fgPrimary, modifier = Modifier.size(18.dp))
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .clickable(enabled = playlist.tracks.isNotEmpty()) {
                                onPlayNextPlaylist(playlist.tracks, playlist.title)
                            },
                        shape = CircleShape,
                        color = actionFill,
                        border = BorderStroke(1.dp, actionBorder)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.QueuePlayNext, contentDescription = "Play playlist next", tint = tokens.fgPrimary, modifier = Modifier.size(18.dp))
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .clickable(enabled = playlist.tracks.isNotEmpty()) {
                                onAddPlaylistToQueue(playlist.tracks, playlist.title)
                            },
                        shape = CircleShape,
                        color = actionFill,
                        border = BorderStroke(1.dp, actionBorder)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = "Add playlist to queue", tint = tokens.fgPrimary, modifier = Modifier.size(18.dp))
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { onSaveSuggestedPlaylist(playlist) },
                        shape = CircleShape,
                        color = if (isSaved) tokens.secondaryContainer else actionFill,
                        border = BorderStroke(1.dp, if (isSaved) tokens.accent.copy(alpha = 0.4f) else actionBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (isSaved) Icons.Rounded.BookmarkAdded else Icons.Rounded.BookmarkAdd,
                                contentDescription = if (isSaved) "Remove from library" else "Save to library",
                                tint = if (isSaved) tokens.onSecondaryContainer else tokens.fgPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (isSaved) "Saved" else "Save",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isSaved) tokens.onSecondaryContainer else tokens.fgPrimary,
                                maxLines = 1
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = actionBorder)
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = (screenHeightDp * 0.46f).coerceIn(240f, 400f).dp),
                    contentPadding = PaddingValues(vertical = 8.dp)
                ) {
                    items(playlist.tracks, key = { "sheet_${playlist.id}_${it.id}" }) { track ->
                        val isCurrent = playback.currentTrack?.id == track.id
                        val isTrackPlaying = isCurrent && playback.isPlaying
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(SquircleShape(14.dp))
                                .background(if (isCurrent) tokens.accentTintSoft else Color.Transparent)
                                .clickable {
                                    if (isCurrent) onTogglePlayPause() else onPlayTrack(track, playlist.tracks)
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ShadeArtwork(
                                url = track.artworkUrl,
                                title = track.title,
                                size = 48.dp,
                                cornerRadius = 10.dp,
                                source = track.source
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = track.title,
                                    style = MaterialTheme.typography.titleSmall,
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
                            val isLiked = track.id in likedTrackIds
                            Icon(
                                imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = if (isLiked) "Remove ${track.title} from Favorites" else "Add ${track.title} to Favorites",
                                tint = if (isLiked) tokens.accent else tokens.fgTertiary,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { onToggleLike(track) }
                                    .padding(6.dp)
                                    .size(18.dp)
                            )
                            Icon(
                                imageVector = Icons.Rounded.ThumbDownOffAlt,
                                contentDescription = "Dislike & remove ${track.title}",
                                tint = tokens.fgTertiary,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable {
                                        onDislikeTrack(track)
                                        val remaining = playlist.tracks.filterNot { it.id == track.id }
                                        openedPlaylist = if (remaining.isEmpty()) null else playlist.copy(tracks = remaining)
                                    }
                                    .padding(6.dp)
                                    .size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = if (isTrackPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isTrackPlaying) "Pause ${track.title}" else "Play ${track.title}",
                                tint = if (isCurrent) tokens.accent else tokens.fgSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
            }
        }
    }
}

@Composable
private fun HeroDaylistGlassCard(
    track: Track,
    daylistLabel: String,
    artworkHeight: androidx.compose.ui.unit.Dp,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    val context = LocalContext.current
    val imageRequest = remember(track.artworkUrl) {
        ImageRequest.Builder(context)
            .data(track.artworkUrl)
            .size(720, 720)
            .precision(Precision.INEXACT)
            .allowHardware(true)
            .crossfade(false)
            .build()
    }
    val cardBg = if (tokens.isDark) Color.White.copy(alpha = 0.065f) else tokens.bgRaised.copy(alpha = 0.90f)
    val cardBorder = if (tokens.isDark) Color.White.copy(alpha = 0.13f) else tokens.hairlineDefault
    val shuffleBg = if (tokens.isDark) Color.White.copy(alpha = 0.10f) else tokens.bgElevated

    Surface(
        modifier = modifier
            .clip(SquircleShape(24.dp))
            .clickable(onClick = onPlay),
        shape = SquircleShape(24.dp),
        color = cardBg,
        border = BorderStroke(1.dp, cardBorder),
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(artworkHeight)
                    .clip(SquircleShape(18.dp))
                    .background(tokens.bgElevated)
            ) {
                if (track.artworkUrl.isNotBlank()) {
                    AsyncImage(
                        model = imageRequest,
                        contentDescription = track.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(tokens.accent.copy(alpha = 0.55f), tokens.bgSunken)
                                )
                            )
                    )
                }

                if (isCurrent) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(10.dp)
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.56f)),
                        contentAlignment = Alignment.Center
                    ) {
                        PlayingBarsIndicator(isPlaying = isPlaying)
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = daylistLabel,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = tokens.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = tokens.fgPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.fgSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(shuffleBg)
                        .border(1.dp, cardBorder, CircleShape)
                        .clickable(onClick = onShuffle)
                        .testTag("daylist_shuffle_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = "Shuffle daylist",
                        tint = tokens.fgPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CleanSectionHeader(
    title: String,
    sidePad: androidx.compose.ui.unit.Dp,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null
) {
    val tokens = LocalShadeTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = sidePad, end = sidePad, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = tokens.fgPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (!actionLabel.isNullOrBlank() && onActionClick != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = tokens.accent,
                maxLines = 1,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onActionClick)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun MadeForYouGroupedCard(
    playlists: List<SuggestedPlaylist>,
    savedPlaylistNames: Set<String>,
    currentTrackId: String?,
    isPlaying: Boolean,
    onOpen: (SuggestedPlaylist) -> Unit,
    onPlay: (SuggestedPlaylist) -> Unit,
    onSave: (SuggestedPlaylist) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    val cardBg = if (tokens.isDark) Color.White.copy(alpha = 0.065f) else tokens.bgRaised.copy(alpha = 0.90f)
    val cardBorder = if (tokens.isDark) Color.White.copy(alpha = 0.12f) else tokens.hairlineDefault
    val dividerColor = if (tokens.isDark) Color.White.copy(alpha = 0.08f) else tokens.hairlineSubtle

    Surface(
        modifier = modifier,
        shape = SquircleShape(22.dp),
        color = cardBg,
        border = BorderStroke(1.dp, cardBorder),
        shadowElevation = 0.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            playlists.forEachIndexed { index, playlist ->
                val isSaved = playlist.title.lowercase(Locale.ROOT) in savedPlaylistNames
                val isPlaylistPlaying = isPlaying && playlist.tracks.any { it.id == currentTrackId }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpen(playlist) }
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                        .testTag("suggested_playlist_${playlist.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PlaylistCoverBanner(
                        tracks = playlist.tracks,
                        modifier = Modifier.size(56.dp),
                        cornerRadius = 12.dp
                    )

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = playlist.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = tokens.fgPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${playlist.tracks.size} songs",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.fgSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .clickable { onSave(playlist) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isSaved) Icons.Rounded.BookmarkAdded else Icons.Outlined.BookmarkBorder,
                            contentDescription = if (isSaved) "Remove ${playlist.title} from library" else "Save ${playlist.title} to library",
                            tint = if (isSaved) tokens.accent else tokens.fgSecondary,
                            modifier = Modifier.size(21.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(tokens.accent)
                            .clickable(enabled = playlist.tracks.isNotEmpty()) { onPlay(playlist) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isPlaylistPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaylistPlaying) "Pause ${playlist.title}" else "Play ${playlist.title}",
                            tint = tokens.onAccent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                if (index < playlists.lastIndex) {
                    HorizontalDivider(
                        color = dividerColor,
                        modifier = Modifier.padding(horizontal = 14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TrackSquareCard(
    track: Track,
    isCurrent: Boolean,
    isPlaying: Boolean,
    cardSize: androidx.compose.ui.unit.Dp = 148.dp,
    onClick: () -> Unit
) {
    val tokens = LocalShadeTokens.current
    Column(
        modifier = Modifier
            .width(cardSize)
            .clickable(onClick = onClick)
    ) {
        Box {
            ShadeArtwork(
                url = track.artworkUrl,
                title = track.title,
                size = cardSize,
                cornerRadius = 16.dp,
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
        Spacer(Modifier.height(8.dp))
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
private fun ArtistCircleItem(
    artistName: String,
    artworkUrl: String,
    avatarSize: androidx.compose.ui.unit.Dp = 76.dp,
    onClick: () -> Unit
) {
    val tokens = LocalShadeTokens.current
    val borderColor = if (tokens.isDark) Color.White.copy(alpha = 0.14f) else tokens.hairlineDefault
    val initials = remember(artistName) {
        artistName.split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifEmpty { "?" }
    }
    val gradientColors = remember(artistName) {
        val palettes = listOf(
            listOf(Color(0xFF1F4E3D), Color(0xFF3E8E6E)),
            listOf(Color(0xFF283A5E), Color(0xFF4A6FA5)),
            listOf(Color(0xFF5A2D4F), Color(0xFFA24D82)),
            listOf(Color(0xFF5C3E24), Color(0xFFB37A3E))
        )
        palettes[abs(artistName.hashCode()) % palettes.size]
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(avatarSize + 6.dp)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .size(avatarSize)
                .clip(CircleShape)
                .border(1.dp, borderColor, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (artworkUrl.isNotBlank()) {
                ShadeArtwork(
                    url = artworkUrl,
                    title = artistName,
                    size = avatarSize,
                    cornerRadius = avatarSize / 2
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.linearGradient(gradientColors)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = initials,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = artistName,
            style = MaterialTheme.typography.labelMedium,
            color = tokens.fgPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}
