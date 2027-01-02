package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.ThumbDownOffAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.audio.PlaybackUiState
import com.example.model.RepeatMode
import com.example.model.Track
import com.example.ui.LyricsUiState
import com.example.ui.theme.AppIconPreset
import com.example.ui.theme.LocalShadeTokens
import com.example.ui.theme.SquircleShape
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.flow.StateFlow

/**
 * Navigation tabs displayed in the large-screen left glass sidebar.
 */
enum class LargeScreenNavTab(val label: String) {
    HOME("Home"),
    DISCOVER("Discover"),
    NOW_PLAYING("Now Playing"),
    YOUR_LIBRARY("Your Library")
}

/**
 * Deep forest-green dark palette (with a matching soft sage light variant when the user toggles
 * to a light theme preset) used across the large-screen three-column shell and sub-screens.
 */
@Immutable
data class ForestGlassPalette(
    val isDark: Boolean,
    val bgTop: Color,
    val bgMid: Color,
    val bgBottom: Color,
    val bgGlow: Color,
    val glassSurface: Color,
    val glassSurfaceElevated: Color,
    val glassBorder: Color,
    val glassBorderActive: Color,
    val sageAccent: Color,
    val sageAccentSoft: Color,
    val sageGlow: Color,
    val artistGreen: Color,
    val titleText: Color,
    val secondaryText: Color,
    val tertiaryText: Color,
    val shadowColor: Color,
    val onPlayButton: Color
)

/**
 * Non-null ONLY on large screens (tablets & laptops >= 600dp). Phone layouts see `null` and remain
 * 100% untouched.
 */
val LocalLargeScreenForestPalette = compositionLocalOf<ForestGlassPalette?> { null }

@Composable
fun rememberForestGlassPalette(): ForestGlassPalette {
    val tokens = LocalShadeTokens.current
    return remember(tokens.isDark, tokens.accent) {
        if (tokens.isDark) {
            ForestGlassPalette(
                isDark = true,
                bgTop = Color(0xFF101D17),
                bgMid = Color(0xFF0C1611),
                bgBottom = Color(0xFF09110D),
                bgGlow = Color(0xFF2B4A38).copy(alpha = 0.36f),
                glassSurface = Color(0xFF14211A).copy(alpha = 0.80f),
                glassSurfaceElevated = Color(0xFF1B2C23).copy(alpha = 0.86f),
                glassBorder = Color(0xFFD5E6D9).copy(alpha = 0.11f),
                glassBorderActive = Color(0xFF8FB594).copy(alpha = 0.38f),
                sageAccent = Color(0xFF86AA89),
                sageAccentSoft = Color(0xFF86AA89).copy(alpha = 0.17f),
                sageGlow = Color(0xFF7FA682).copy(alpha = 0.42f),
                artistGreen = Color(0xFF9AC09E),
                titleText = Color(0xFFF0F3EE),
                secondaryText = Color(0xFF9EB0A3),
                tertiaryText = Color(0xFF708276),
                shadowColor = Color(0xFF040906).copy(alpha = 0.55f),
                onPlayButton = Color(0xFFF4F7F3)
            )
        } else {
            ForestGlassPalette(
                isDark = false,
                bgTop = Color(0xFFEAF1EC),
                bgMid = Color(0xFFF1F5F2),
                bgBottom = Color(0xFFE6EEE8),
                bgGlow = Color(0xFF7FA682).copy(alpha = 0.22f),
                glassSurface = Color(0xFFF7FAF8).copy(alpha = 0.86f),
                glassSurfaceElevated = Color(0xFFEBF2ED).copy(alpha = 0.92f),
                glassBorder = Color(0xFF284233).copy(alpha = 0.11f),
                glassBorderActive = Color(0xFF4D7557).copy(alpha = 0.38f),
                sageAccent = Color(0xFF4D7557),
                sageAccentSoft = Color(0xFF4D7557).copy(alpha = 0.14f),
                sageGlow = Color(0xFF5D8A68).copy(alpha = 0.34f),
                artistGreen = Color(0xFF3E6B49),
                titleText = Color(0xFF15221A),
                secondaryText = Color(0xFF4D6254),
                tertiaryText = Color(0xFF73887A),
                shadowColor = Color(0xFF1B3325).copy(alpha = 0.14f),
                onPlayButton = Color(0xFFFFFFFF)
            )
        }
    }
}

/**
 * Calm three-column forest-glass shell for Tablets (`MEDIUM`) and Laptops (`EXPANDED`):
 * - Opens on **Home** by default.
 * - Top bar has greeting on left, live interactive Search input in center, and
 *   Identify Music, Play Together, and Equalizer icons on right.
 * - Left sidebar has logo, Home / Now Playing / Your Library, and Settings / Stats / Theme at bottom.
 * - Right column shows Up Next (and collapses into a slide-over drawer on medium tablets).
 */
@Composable
fun LargeScreenShell(
    windowClass: AppWindowClass,
    currentRoute: String,
    userName: String,
    isDarkTheme: Boolean,
    eqEnabled: Boolean,
    searchQuery: String,
    isPrivateSearchMode: Boolean,
    appIconPreset: AppIconPreset,
    playback: PlaybackUiState,
    positionFlow: StateFlow<Long>,
    lyricsState: LyricsUiState,
    lyricsOffsetMs: Int,
    likedTrackIds: Set<String>,
    recentTracks: List<Track>,
    upcomingQueue: List<Track>,
    fallbackTracks: List<Track>,
    hasAppUpdate: Boolean,
    isListenTogetherPaired: Boolean,
    isListenTogetherPartnerOnline: Boolean,
    onNavigate: (String) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSubmitSearch: (String?) -> Unit,
    onTogglePrivateSearchMode: () -> Unit,
    onOpenListenIdentify: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenListenTogether: () -> Unit,
    onToggleTheme: () -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onToggleLike: (Track) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSetVolume: (Float) -> Unit,
    onNudgeLyricsOffset: (Int) -> Unit,
    onResetLyricsOffset: () -> Unit,
    onAddToPlaylist: (Track) -> Unit = {},
    onDislikeTrack: (Track) -> Unit = {},
    onTrackMore: (Track) -> Unit,
    centerContent: @Composable () -> Unit
) {
    val palette = rememberForestGlassPalette()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val isExpanded = windowClass == AppWindowClass.EXPANDED
    var activeNavTab by rememberSaveable { mutableStateOf(LargeScreenNavTab.HOME) }
    var showTabletRightDrawer by rememberSaveable { mutableStateOf(false) }

    val dismissSearchFocus: () -> Unit = {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
    }

    val effectiveNavTab = remember(activeNavTab, currentRoute) {
        when (currentRoute) {
            "discover" -> LargeScreenNavTab.DISCOVER
            "library" -> LargeScreenNavTab.YOUR_LIBRARY
            "home" -> if (activeNavTab == LargeScreenNavTab.NOW_PLAYING) {
                LargeScreenNavTab.NOW_PLAYING
            } else {
                LargeScreenNavTab.HOME
            }
            else -> activeNavTab
        }
    }

    val showCenterHeroPlayer = currentRoute == "home" && effectiveNavTab == LargeScreenNavTab.NOW_PLAYING

    val allCandidateTracks = remember(upcomingQueue, recentTracks, fallbackTracks) {
        (upcomingQueue + recentTracks + fallbackTracks).distinctBy { it.id }
    }

    val heroTrack = playback.currentTrack ?: allCandidateTracks.firstOrNull()

    val upNextTracks = remember(upcomingQueue, recentTracks, fallbackTracks, heroTrack?.id) {
        val base = when {
            upcomingQueue.isNotEmpty() -> upcomingQueue
            recentTracks.isNotEmpty() -> recentTracks
            else -> fallbackTracks
        }
        val filtered = base.filter { it.id != heroTrack?.id }
        if (filtered.isNotEmpty()) filtered else base
    }

    val onSelectSidebarTab: (LargeScreenNavTab) -> Unit = { tab ->
        dismissSearchFocus()
        activeNavTab = tab
        when (tab) {
            LargeScreenNavTab.HOME -> {
                onNavigate("home")
            }
            LargeScreenNavTab.DISCOVER -> {
                onNavigate("discover")
            }
            LargeScreenNavTab.NOW_PLAYING -> {
                if (currentRoute != "home") onNavigate("home")
            }
            LargeScreenNavTab.YOUR_LIBRARY -> {
                onNavigate("library")
            }
        }
    }

    CompositionLocalProvider(LocalLargeScreenForestPalette provides palette) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val outerPad = if (isExpanded) 18.dp else 12.dp
            val colGap = if (isExpanded) 18.dp else 12.dp
            val leftSidebarWidth = if (isExpanded) {
                (maxWidth * 0.185f).coerceIn(196.dp, 238.dp)
            } else {
                74.dp
            }
            val rightColumnWidth = (maxWidth * 0.225f).coerceIn(236.dp, 286.dp)

            ForestAtmosphereBackdrop(palette = palette)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = outerPad, vertical = if (isExpanded) 14.dp else 10.dp),
                verticalArrangement = Arrangement.spacedBy(if (isExpanded) 14.dp else 10.dp)
            ) {
                // ---- TOP BAR ----
                LargeScreenTopBar(
                    userName = userName,
                    currentRoute = currentRoute,
                    eqEnabled = eqEnabled,
                    searchQuery = searchQuery,
                    isPrivateSearchMode = isPrivateSearchMode,
                    palette = palette,
                    showQueueToggle = !isExpanded,
                    isQueueDrawerOpen = showTabletRightDrawer,
                    isListenTogetherPaired = isListenTogetherPaired,
                    isListenTogetherPartnerOnline = isListenTogetherPartnerOnline,
                    onSearchFocus = {
                        if (currentRoute != "search") onNavigate("search")
                    },
                    onSearchQueryChange = { q ->
                        if (currentRoute != "search") onNavigate("search")
                        onSearchQueryChange(q)
                    },
                    onSubmitSearch = { q ->
                        if (currentRoute != "search") onNavigate("search")
                        onSubmitSearch(q)
                    },
                    onTogglePrivateSearchMode = onTogglePrivateSearchMode,
                    onToggleQueueDrawer = { showTabletRightDrawer = !showTabletRightDrawer },
                    onOpenListenIdentify = {
                        dismissSearchFocus()
                        onOpenListenIdentify()
                    },
                    onOpenListenTogether = {
                        dismissSearchFocus()
                        onOpenListenTogether()
                    },
                    onOpenEqualizer = {
                        dismissSearchFocus()
                        onOpenEqualizer()
                    }
                )

                // ---- MAIN 3-COLUMN (LAPTOP) / 2-COLUMN (TABLET) WORKSPACE ----
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .pointerInput(Unit) {
                            detectTapGestures(onTap = { dismissSearchFocus() })
                        },
                    horizontalArrangement = Arrangement.spacedBy(colGap)
                ) {
                    // 1. LEFT GLASS SIDEBAR
                    LeftForestSidebar(
                        collapsed = !isExpanded,
                        activeTab = effectiveNavTab,
                        currentRoute = currentRoute,
                        isDarkTheme = isDarkTheme,
                        appIconPreset = appIconPreset,
                        hasAppUpdate = hasAppUpdate,
                        palette = palette,
                        onSelectTab = onSelectSidebarTab,
                        onOpenSettings = {
                            dismissSearchFocus()
                            onOpenSettings()
                        },
                        onOpenStats = {
                            dismissSearchFocus()
                            onOpenStats()
                        },
                        onToggleTheme = {
                            dismissSearchFocus()
                            onToggleTheme()
                        },
                        modifier = Modifier
                            .width(leftSidebarWidth)
                            .fillMaxHeight()
                    )

                    // 2. CENTER COLUMN
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        if (showCenterHeroPlayer) {
                            CenterHeroPlayerStage(
                                track = heroTrack,
                                playback = playback,
                                positionFlow = positionFlow,
                                lyricsState = lyricsState,
                                lyricsOffsetMs = lyricsOffsetMs,
                                isLiked = heroTrack?.id in likedTrackIds,
                                palette = palette,
                                onToggleLike = { heroTrack?.let(onToggleLike) },
                                onTogglePlayPause = {
                                    if (playback.currentTrack != null) {
                                        onTogglePlayPause()
                                    } else if (heroTrack != null) {
                                        onPlayTrack(heroTrack, allCandidateTracks)
                                    }
                                },
                                onSkipPrevious = onSkipPrevious,
                                onSkipNext = onSkipNext,
                                onToggleShuffle = onToggleShuffle,
                                onCycleRepeat = onCycleRepeat,
                                onSeekTo = onSeekTo,
                                onSetVolume = onSetVolume,
                                onNudgeLyricsOffset = onNudgeLyricsOffset,
                                onResetLyricsOffset = onResetLyricsOffset,
                                onAddToPlaylist = { heroTrack?.let(onAddToPlaylist) },
                                onDislikeTrack = { heroTrack?.let(onDislikeTrack) },
                                onTrackMore = { heroTrack?.let(onTrackMore) },
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .shadow(
                                            elevation = 12.dp,
                                            shape = SquircleShape(26.dp),
                                            ambientColor = palette.shadowColor,
                                            spotColor = palette.shadowColor
                                        ),
                                    shape = SquircleShape(26.dp),
                                    color = palette.glassSurface,
                                    border = BorderStroke(1.dp, palette.glassBorder)
                                ) {
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        centerContent()
                                    }
                                }

                                if (playback.currentTrack != null) {
                                    CompactForestMiniPlayerBar(
                                        playback = playback,
                                        positionFlow = positionFlow,
                                        palette = palette,
                                        onOpenPlayer = { onSelectSidebarTab(LargeScreenNavTab.NOW_PLAYING) },
                                        onTogglePlayPause = onTogglePlayPause,
                                        onSkipPrevious = onSkipPrevious,
                                        onSkipNext = onSkipNext
                                    )
                                }
                            }
                        }
                    }

                    // 3. RIGHT COLUMN (Up Next card on Laptop / Expanded >= 960dp)
                    if (isExpanded) {
                        RightUpNextCard(
                            upNextTracks = upNextTracks,
                            currentTrackId = playback.currentTrack?.id,
                            palette = palette,
                            onPlayTrack = { track -> onPlayTrack(track, upNextTracks) },
                            onTrackMore = onTrackMore,
                            modifier = Modifier
                                .width(rightColumnWidth)
                                .fillMaxHeight()
                        )
                    }
                }
            }

            // ---- TABLET SLIDE-OVER PANEL FOR UP NEXT ----
            if (!isExpanded) {
                AnimatedVisibility(
                    visible = showTabletRightDrawer,
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(150))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.45f))
                            .clickable { showTabletRightDrawer = false }
                    )
                }

                AnimatedVisibility(
                    visible = showTabletRightDrawer,
                    enter = slideInHorizontally(
                        animationSpec = tween(240, easing = FastOutSlowInEasing),
                        initialOffsetX = { it }
                    ) + fadeIn(tween(180)),
                    exit = slideOutHorizontally(
                        animationSpec = tween(200, easing = FastOutSlowInEasing),
                        targetOffsetX = { it }
                    ) + fadeOut(tween(150)),
                    modifier = Modifier.align(Alignment.CenterEnd)
                ) {
                    Surface(
                        modifier = Modifier
                            .width(300.dp)
                            .fillMaxHeight()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(12.dp)
                            .shadow(
                                elevation = 20.dp,
                                shape = SquircleShape(26.dp),
                                ambientColor = palette.shadowColor,
                                spotColor = palette.shadowColor
                            ),
                        shape = SquircleShape(26.dp),
                        color = palette.bgTop.copy(alpha = 0.96f),
                        border = BorderStroke(1.dp, palette.glassBorder)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Up Next",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = palette.titleText
                                )
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(palette.glassSurfaceElevated)
                                        .clickable { showTabletRightDrawer = false },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Close panel",
                                        tint = palette.secondaryText,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            RightUpNextCard(
                                upNextTracks = upNextTracks,
                                currentTrackId = playback.currentTrack?.id,
                                palette = palette,
                                onPlayTrack = { track ->
                                    onPlayTrack(track, upNextTracks)
                                    showTabletRightDrawer = false
                                },
                                onTrackMore = onTrackMore,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ForestAtmosphereBackdrop(
    palette: ForestGlassPalette,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(
            brush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.0f to palette.bgTop,
                    0.48f to palette.bgMid,
                    1.0f to palette.bgBottom
                ),
                start = Offset(0f, 0f),
                end = Offset(size.width, size.height)
            )
        )

        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to palette.bgGlow,
                    0.55f to palette.bgGlow.copy(alpha = palette.bgGlow.alpha * 0.25f),
                    1.0f to Color.Transparent
                ),
                center = Offset(size.width * 0.50f, size.height * 0.42f),
                radius = maxOf(size.width, size.height) * 0.52f
            ),
            radius = maxOf(size.width, size.height) * 0.52f,
            center = Offset(size.width * 0.50f, size.height * 0.42f)
        )

        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to palette.bgGlow.copy(alpha = palette.bgGlow.alpha * 0.55f),
                    1.0f to Color.Transparent
                ),
                center = Offset(size.width * 0.88f, size.height * 0.10f),
                radius = maxOf(size.width, size.height) * 0.36f
            ),
            radius = maxOf(size.width, size.height) * 0.36f,
            center = Offset(size.width * 0.88f, size.height * 0.10f)
        )
    }
}

@Composable
private fun LargeScreenTopBar(
    userName: String,
    currentRoute: String,
    eqEnabled: Boolean,
    searchQuery: String,
    isPrivateSearchMode: Boolean,
    palette: ForestGlassPalette,
    showQueueToggle: Boolean,
    isQueueDrawerOpen: Boolean,
    isListenTogetherPaired: Boolean,
    isListenTogetherPartnerOnline: Boolean,
    onSearchFocus: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSubmitSearch: (String?) -> Unit,
    onTogglePrivateSearchMode: () -> Unit,
    onToggleQueueDrawer: () -> Unit,
    onOpenListenIdentify: () -> Unit,
    onOpenListenTogether: () -> Unit,
    onOpenEqualizer: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val searchFocusRequester = remember { FocusRequester() }
    val searchInteractionSource = remember { MutableInteractionSource() }
    var isSearchFocused by remember { mutableStateOf(false) }

    val greeting = remember {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        when {
            hour < 12 -> "Good morning"
            hour < 18 -> "Good afternoon"
            else -> "Good evening"
        }
    }
    val displayName = userName.trim().ifEmpty { "Listener" }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Left: Greeting + leaf icon
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(
                text = "$greeting, $displayName",
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.1.sp
                ),
                color = palette.titleText.copy(alpha = 0.90f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Icon(
                imageVector = Icons.Rounded.Eco,
                contentDescription = null,
                tint = palette.sageAccent,
                modifier = Modifier.size(16.dp)
            )
        }

        // Center: Live interactive pill search input
        Surface(
            shape = CircleShape,
            color = if (isSearchFocused) palette.glassSurfaceElevated else palette.glassSurface,
            border = BorderStroke(
                1.dp,
                if (isSearchFocused) palette.glassBorderActive else palette.glassBorder
            ),
            modifier = Modifier
                .widthIn(min = 210.dp, max = 380.dp)
                .weight(1.25f, fill = false)
                .height(40.dp)
                .clickable(
                    interactionSource = searchInteractionSource,
                    indication = null
                ) {
                    searchFocusRequester.requestFocus()
                    keyboardController?.show()
                    onSearchFocus()
                }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = "Search",
                    tint = if (isSearchFocused) palette.sageAccent else palette.secondaryText,
                    modifier = Modifier.size(17.dp)
                )

                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = "Search songs, artists, albums…",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.secondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = onSearchQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            color = palette.titleText
                        ),
                        cursorBrush = SolidColor(palette.sageAccent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                onSubmitSearch(searchQuery)
                                focusManager.clearFocus()
                                keyboardController?.hide()
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(searchFocusRequester)
                            .onFocusChanged { state ->
                                isSearchFocused = state.isFocused
                                if (state.isFocused) {
                                    onSearchFocus()
                                }
                            }
                            .testTag("top_bar_search_input")
                    )
                }

                if (searchQuery.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .clickable { onSearchQueryChange("") },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear search",
                            tint = palette.secondaryText,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                if (currentRoute == "search") {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(if (isPrivateSearchMode) palette.sageAccentSoft else Color.Transparent)
                            .clickable(onClick = onTogglePrivateSearchMode),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VisibilityOff,
                            contentDescription = if (isPrivateSearchMode) "Private search on" else "Toggle private search",
                            tint = if (isPrivateSearchMode) palette.sageAccent else palette.tertiaryText,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }

        // Right: Tablet Up Next trigger (when collapsed), Identify Music, Play Together, Equalizer
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
        ) {
            if (showQueueToggle) {
                Surface(
                    shape = CircleShape,
                    color = if (isQueueDrawerOpen) palette.sageAccentSoft else palette.glassSurfaceElevated,
                    border = BorderStroke(
                        1.dp,
                        if (isQueueDrawerOpen) palette.glassBorderActive else palette.glassBorder
                    ),
                    modifier = Modifier
                        .height(34.dp)
                        .clip(CircleShape)
                        .spatialFocusRing(CircleShape)
                        .clickable(onClick = onToggleQueueDrawer)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = "Up Next",
                            tint = if (isQueueDrawerOpen) palette.sageAccent else palette.secondaryText,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Up Next",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = if (isQueueDrawerOpen) palette.titleText else palette.secondaryText
                        )
                    }
                }
            }

            // 1. Identify Music icon button (placed to the left of Play Together)
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(palette.glassSurfaceElevated)
                    .border(1.dp, palette.glassBorder, CircleShape)
                    .spatialFocusRing(CircleShape)
                    .clickable(onClick = onOpenListenIdentify)
                    .testTag("top_bar_listen_identify"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_music_identify),
                    contentDescription = "Identify playing music",
                    tint = palette.secondaryText,
                    modifier = Modifier.size(17.dp)
                )
            }

            // 2. Play Together icon button
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (isListenTogetherPaired) palette.sageAccentSoft else palette.glassSurfaceElevated)
                    .border(
                        1.dp,
                        if (isListenTogetherPaired) palette.glassBorderActive else palette.glassBorder,
                        CircleShape
                    )
                    .spatialFocusRing(CircleShape)
                    .clickable(onClick = onOpenListenTogether)
                    .testTag("top_bar_listen_together"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_listen_together),
                    contentDescription = "Play Together",
                    tint = if (isListenTogetherPaired) palette.sageAccent else palette.secondaryText,
                    modifier = Modifier.size(17.dp)
                )
                if (isListenTogetherPaired) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 5.dp, end = 5.dp)
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(
                                if (isListenTogetherPartnerOnline) Color(0xFF56C97D) else palette.sageAccent
                            )
                    )
                }
            }

            // 3. Equalizer icon button
            val eqActive = eqEnabled || currentRoute == "equalizer"
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (eqActive) palette.sageAccentSoft else palette.glassSurfaceElevated)
                    .border(
                        1.dp,
                        if (eqActive) palette.glassBorderActive else palette.glassBorder,
                        CircleShape
                    )
                    .spatialFocusRing(CircleShape)
                    .clickable(onClick = onOpenEqualizer)
                    .testTag("top_bar_equalizer"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = "Equalizer",
                    tint = if (eqActive) palette.sageAccent else palette.secondaryText,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun LeftForestSidebar(
    collapsed: Boolean,
    activeTab: LargeScreenNavTab,
    currentRoute: String,
    isDarkTheme: Boolean,
    appIconPreset: AppIconPreset,
    hasAppUpdate: Boolean,
    palette: ForestGlassPalette,
    onSelectTab: (LargeScreenNavTab) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenStats: () -> Unit,
    onToggleTheme: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.shadow(
            elevation = 16.dp,
            shape = SquircleShape(26.dp),
            ambientColor = palette.shadowColor,
            spotColor = palette.shadowColor
        ),
        shape = SquircleShape(26.dp),
        color = palette.glassSurface,
        border = BorderStroke(1.dp, palette.glassBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    horizontal = if (collapsed) 10.dp else 14.dp,
                    vertical = if (collapsed) 16.dp else 20.dp
                ),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Brand Logo
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .clip(SquircleShape(14.dp))
                    .clickable { onSelectTab(LargeScreenNavTab.HOME) }
                    .padding(vertical = 4.dp)
            ) {
                Image(
                    painter = painterResource(id = appIconPreset.previewRes),
                    contentDescription = "JellyBeat",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(if (collapsed) 34.dp else 36.dp)
                        .clip(SquircleShape(11.dp))
                        .border(1.dp, palette.glassBorderActive, SquircleShape(11.dp))
                        .testTag("rail_app_logo")
                )
                if (!collapsed) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "J E L L Y B E A T",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Medium,
                                letterSpacing = 2.6.sp,
                                fontSize = 12.sp
                            ),
                            color = palette.titleText,
                            maxLines = 1
                        )
                        Text(
                            text = "M U S I C",
                            style = MaterialTheme.typography.labelSmall.copy(
                                letterSpacing = 3.sp,
                                fontSize = 9.sp
                            ),
                            color = palette.secondaryText,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(Modifier.height(if (collapsed) 18.dp else 24.dp))

            // Primary Navigation Items: Home, Now Playing, Your Library
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                SidebarNavItem(
                    icon = if (activeTab == LargeScreenNavTab.HOME) Icons.Rounded.Home else Icons.Outlined.Home,
                    label = LargeScreenNavTab.HOME.label,
                    selected = activeTab == LargeScreenNavTab.HOME && currentRoute == "home",
                    collapsed = collapsed,
                    palette = palette,
                    testTag = "nav_home",
                    onClick = { onSelectTab(LargeScreenNavTab.HOME) }
                )
                SidebarNavItem(
                    icon = if (activeTab == LargeScreenNavTab.DISCOVER) Icons.Rounded.Explore else Icons.Outlined.Explore,
                    label = LargeScreenNavTab.DISCOVER.label,
                    selected = activeTab == LargeScreenNavTab.DISCOVER && currentRoute == "discover",
                    collapsed = collapsed,
                    palette = palette,
                    testTag = "nav_discover",
                    onClick = { onSelectTab(LargeScreenNavTab.DISCOVER) }
                )
                SidebarNavItem(
                    icon = Icons.Rounded.GraphicEq,
                    label = LargeScreenNavTab.NOW_PLAYING.label,
                    selected = activeTab == LargeScreenNavTab.NOW_PLAYING && currentRoute == "home",
                    collapsed = collapsed,
                    palette = palette,
                    testTag = "nav_now_playing",
                    onClick = { onSelectTab(LargeScreenNavTab.NOW_PLAYING) }
                )
                SidebarNavItem(
                    icon = if (activeTab == LargeScreenNavTab.YOUR_LIBRARY) Icons.Rounded.LibraryMusic else Icons.Outlined.LibraryMusic,
                    label = LargeScreenNavTab.YOUR_LIBRARY.label,
                    selected = activeTab == LargeScreenNavTab.YOUR_LIBRARY && currentRoute == "library",
                    collapsed = collapsed,
                    palette = palette,
                    testTag = "nav_library",
                    onClick = { onSelectTab(LargeScreenNavTab.YOUR_LIBRARY) }
                )
            }

            Spacer(Modifier.weight(1f))

            // Bottom Row (Expanded) / Column (Collapsed): Settings, Stats, Theme
            if (collapsed) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    SidebarUtilityIcon(
                        icon = Icons.Outlined.Settings,
                        contentDescription = "Settings",
                        active = currentRoute == "settings",
                        showBadge = hasAppUpdate,
                        palette = palette,
                        onClick = onOpenSettings
                    )
                    SidebarUtilityIcon(
                        icon = Icons.Rounded.Insights,
                        contentDescription = "Listening Stats",
                        active = currentRoute == "stats",
                        showBadge = false,
                        palette = palette,
                        onClick = onOpenStats
                    )
                    SidebarUtilityIcon(
                        icon = if (isDarkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                        contentDescription = "Switch Theme",
                        active = false,
                        showBadge = false,
                        palette = palette,
                        onClick = onToggleTheme
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SidebarUtilityIcon(
                        icon = Icons.Outlined.Settings,
                        contentDescription = "Settings",
                        active = currentRoute == "settings",
                        showBadge = hasAppUpdate,
                        palette = palette,
                        onClick = onOpenSettings
                    )
                    SidebarUtilityIcon(
                        icon = Icons.Rounded.Insights,
                        contentDescription = "Listening Stats",
                        active = currentRoute == "stats",
                        showBadge = false,
                        palette = palette,
                        onClick = onOpenStats
                    )
                    SidebarUtilityIcon(
                        icon = if (isDarkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                        contentDescription = "Switch Theme",
                        active = false,
                        showBadge = false,
                        palette = palette,
                        onClick = onToggleTheme
                    )
                }
            }
        }
    }
}

@Composable
private fun SidebarNavItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    collapsed: Boolean,
    palette: ForestGlassPalette,
    testTag: String,
    onClick: () -> Unit
) {
    val shape = SquircleShape(14.dp)
    if (collapsed) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(shape)
                .background(if (selected) palette.sageAccentSoft else Color.Transparent)
                .then(
                    if (selected) Modifier.border(1.dp, palette.glassBorderActive, shape)
                    else Modifier
                )
                .spatialFocusRing(shape)
                .clickable(onClick = onClick)
                .testTag(testTag),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) palette.sageAccent else palette.secondaryText,
                modifier = Modifier.size(20.dp)
            )
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(if (selected) palette.sageAccentSoft else Color.Transparent)
                .then(
                    if (selected) Modifier.border(1.dp, palette.glassBorderActive, shape)
                    else Modifier
                )
                .spatialFocusRing(shape)
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .testTag(testTag),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) palette.sageAccent else palette.secondaryText,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                ),
                color = if (selected) palette.titleText else palette.secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SidebarUtilityIcon(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    showBadge: Boolean,
    palette: ForestGlassPalette,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(if (active) palette.sageAccentSoft else Color.Transparent)
            .spatialFocusRing(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) palette.sageAccent else palette.secondaryText,
            modifier = Modifier.size(18.dp)
        )
        if (showBadge) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 5.dp, end = 5.dp)
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFFF8A00))
            )
        }
    }
}

@Composable
private fun CenterHeroPlayerStage(
    track: Track?,
    playback: PlaybackUiState,
    positionFlow: StateFlow<Long>,
    lyricsState: LyricsUiState,
    lyricsOffsetMs: Int,
    isLiked: Boolean,
    palette: ForestGlassPalette,
    onToggleLike: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSetVolume: (Float) -> Unit,
    onNudgeLyricsOffset: (Int) -> Unit,
    onResetLyricsOffset: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onDislikeTrack: () -> Unit,
    onTrackMore: () -> Unit,
    modifier: Modifier = Modifier
) {
    val positionMs by positionFlow.collectAsState()
    val isCurrentTrackPlaying = playback.currentTrack != null && playback.currentTrack.id == track?.id
    val durationMs = (if (isCurrentTrackPlaying) playback.durationMs else (track?.durationMs ?: 0L))
        .coerceAtLeast(1L)
    val effectivePositionMs = if (isCurrentTrackPlaying) positionMs else 0L

    var showLyrics by rememberSaveable { mutableStateOf(false) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    val displayProgress = if (isScrubbing) {
        scrubFraction
    } else {
        (effectivePositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    }

    var localVolume by remember(playback.volume) { mutableFloatStateOf(playback.volume.coerceIn(0f, 1f)) }

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        val artSize = minOf(
            maxHeight * 0.42f,
            maxWidth * 0.48f
        ).coerceIn(154.dp, 310.dp)
        val showSideWaveforms = maxWidth >= 420.dp
        val compactVertical = maxHeight < 500.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = if (compactVertical) 4.dp else 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Subtle Player | Lyrics pill switcher (locked at top for both Player & Lyrics)
            Surface(
                shape = CircleShape,
                color = palette.glassSurface,
                border = BorderStroke(1.dp, palette.glassBorder)
            ) {
                Row(
                    modifier = Modifier.padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(false to "Player", true to "Lyrics").forEach { (isLyricsTab, label) ->
                        val active = showLyrics == isLyricsTab
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (active) palette.sageAccentSoft else Color.Transparent)
                                .then(
                                    if (active) Modifier.border(1.dp, palette.glassBorderActive, CircleShape)
                                    else Modifier
                                )
                                .clickable { showLyrics = isLyricsTab }
                                .padding(horizontal = 14.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            if (isLyricsTab) {
                                Icon(
                                    imageVector = Icons.Rounded.Lyrics,
                                    contentDescription = null,
                                    tint = if (active) palette.sageAccent else palette.secondaryText,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (active) palette.titleText else palette.secondaryText
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(if (compactVertical) 6.dp else 10.dp))

            // Shared middle stage (weight(1f)) so the bottom controls stay in the EXACT same
            // vertical position on both Player and Lyrics, while giving Lyrics maximum height.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                if (showLyrics) {
                    // Forest-glass synced lyrics stage filling the entire middle area
                    LargeScreenForestLyricsCard(
                        track = track,
                        lyricsState = lyricsState,
                        positionMs = effectivePositionMs,
                        lyricsOffsetMs = lyricsOffsetMs,
                        isLiked = isLiked,
                        palette = palette,
                        onToggleLike = onToggleLike,
                        onSeekTo = onSeekTo,
                        onNudgeOffset = onNudgeLyricsOffset,
                        onResetOffset = onResetLyricsOffset,
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 580.dp)
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        // 1. Large Rounded Album Art + Side Waveform Bars
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            if (showSideWaveforms) {
                                SoftWaveformBars(
                                    isPlaying = playback.isPlaying && isCurrentTrackPlaying,
                                    accentColor = palette.sageAccent,
                                    mirrored = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .widthIn(min = 56.dp, max = 140.dp)
                                        .height(artSize * 0.36f)
                                        .padding(end = 18.dp)
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .size(artSize)
                                    .shadow(
                                        elevation = 24.dp,
                                        shape = SquircleShape(26.dp),
                                        ambientColor = palette.shadowColor,
                                        spotColor = palette.shadowColor
                                    )
                                    .clip(SquircleShape(26.dp))
                                    .background(palette.glassSurfaceElevated)
                                    .border(1.dp, palette.glassBorder, SquircleShape(26.dp))
                            ) {
                                if (track != null) {
                                    ShadeArtwork(
                                        url = track.artworkUrl,
                                        title = track.title,
                                        size = artSize,
                                        cornerRadius = 26.dp,
                                        source = track.source
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(
                                                Brush.radialGradient(
                                                    listOf(palette.sageAccentSoft, palette.glassSurface)
                                                )
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.MusicNote,
                                            contentDescription = null,
                                            tint = palette.sageAccent,
                                            modifier = Modifier.size(artSize * 0.32f)
                                        )
                                    }
                                }
                            }

                            if (showSideWaveforms) {
                                SoftWaveformBars(
                                    isPlaying = playback.isPlaying && isCurrentTrackPlaying,
                                    accentColor = palette.sageAccent,
                                    mirrored = false,
                                    modifier = Modifier
                                        .weight(1f)
                                        .widthIn(min = 56.dp, max = 140.dp)
                                        .height(artSize * 0.36f)
                                        .padding(start = 18.dp)
                                )
                            }
                        }

                        Spacer(Modifier.height(if (compactVertical) 12.dp else 16.dp))

                        // 2. Song Title (Serif) + Heart Icon + Light-Green Artist Name
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.widthIn(max = 520.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = track?.title ?: "Nothing playing",
                                    style = MaterialTheme.typography.headlineMedium.copy(
                                        fontFamily = FontFamily.Serif,
                                        fontWeight = FontWeight.Normal,
                                        fontSize = if (compactVertical) 24.sp else 28.sp,
                                        letterSpacing = 0.2.sp
                                    ),
                                    color = palette.titleText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (track != null) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .spatialFocusRing(CircleShape)
                                            .clickable(onClick = onToggleLike),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                                            contentDescription = if (isLiked) "Unlike" else "Like",
                                            tint = if (isLiked) palette.sageAccent else palette.secondaryText,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }
                            }

                            Text(
                                text = track?.artist ?: "Pick a track to start listening",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.Normal,
                                    letterSpacing = 0.2.sp
                                ),
                                color = palette.artistGreen,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(if (compactVertical) 6.dp else 10.dp))

            // 3. Progress Bar with Times
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 500.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = formatTimeMs(
                        if (isScrubbing) (scrubFraction * durationMs).toLong() else effectivePositionMs
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.secondaryText
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(22.dp)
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
                                    scrubFraction = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                },
                                onDragEnd = {
                                    onSeekTo((scrubFraction * durationMs).toLong())
                                    isScrubbing = false
                                },
                                onDragCancel = { isScrubbing = false },
                                onHorizontalDrag = { change, _ ->
                                    change.consume()
                                    scrubFraction = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                    ) {
                        val trackHeight = size.height
                        val corner = CornerRadius(trackHeight / 2f, trackHeight / 2f)
                        drawRoundRect(
                            color = palette.secondaryText.copy(alpha = 0.22f),
                            topLeft = Offset.Zero,
                            size = size,
                            cornerRadius = corner
                        )
                        val activeW = (size.width * displayProgress).coerceIn(0f, size.width)
                        if (activeW > 0f) {
                            drawRoundRect(
                                color = palette.sageAccent,
                                topLeft = Offset.Zero,
                                size = Size(activeW, trackHeight),
                                cornerRadius = corner
                            )
                        }
                        val thumbRadius = 5.5.dp.toPx()
                        val cx = activeW.coerceIn(thumbRadius, (size.width - thumbRadius).coerceAtLeast(thumbRadius))
                        drawCircle(
                            color = palette.sageGlow,
                            radius = thumbRadius * 1.9f,
                            center = Offset(cx, trackHeight / 2f)
                        )
                        drawCircle(
                            color = palette.titleText,
                            radius = thumbRadius,
                            center = Offset(cx, trackHeight / 2f)
                        )
                    }
                }

                Text(
                    text = formatTimeMs(durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.secondaryText
                )
            }

            Spacer(Modifier.height(if (compactVertical) 4.dp else 6.dp))

            // 4. Playback Controls
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compactVertical) 16.dp else 22.dp)
            ) {
                LabeledTransportIcon(
                    icon = Icons.Rounded.Shuffle,
                    label = "Shuffle",
                    active = playback.shuffleEnabled,
                    showLabel = !compactVertical,
                    palette = palette,
                    onClick = onToggleShuffle
                )

                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .spatialFocusRing(CircleShape)
                        .clickable(onClick = onSkipPrevious),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = "Previous",
                        tint = palette.titleText.copy(alpha = 0.90f),
                        modifier = Modifier.size(26.dp)
                    )
                }

                GlowingSagePlayButton(
                    isPlaying = playback.isPlaying && isCurrentTrackPlaying,
                    isLoading = playback.isBuffering || playback.isResolving,
                    palette = palette,
                    buttonSize = if (compactVertical) 54.dp else 62.dp,
                    onClick = onTogglePlayPause
                )

                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .spatialFocusRing(CircleShape)
                        .clickable(onClick = onSkipNext),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = "Next",
                        tint = palette.titleText.copy(alpha = 0.90f),
                        modifier = Modifier.size(26.dp)
                    )
                }

                LabeledTransportIcon(
                    icon = if (playback.repeatMode == RepeatMode.ONE) {
                        Icons.Rounded.RepeatOne
                    } else {
                        Icons.Rounded.Repeat
                    },
                    label = "Repeat",
                    active = playback.repeatMode != RepeatMode.OFF,
                    showLabel = !compactVertical,
                    palette = palette,
                    onClick = onCycleRepeat
                )
            }

            Spacer(Modifier.height(if (compactVertical) 4.dp else 6.dp))

            // 5. Volume Slider + Equalizer Button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 500.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.VolumeDown,
                        contentDescription = "Decrease volume",
                        tint = palette.secondaryText,
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .clickable {
                                val next = (localVolume - 0.1f).coerceIn(0f, 1f)
                                localVolume = next
                                onSetVolume(next)
                            }
                    )

                    Box(
                        modifier = Modifier
                            .widthIn(min = 84.dp, max = 148.dp)
                            .weight(1f, fill = false)
                            .height(20.dp)
                            .pointerInput(Unit) {
                                detectTapGestures { offset ->
                                    val v = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    localVolume = v
                                    onSetVolume(v)
                                }
                            }
                            .pointerInput(Unit) {
                                detectHorizontalDragGestures { change, _ ->
                                    change.consume()
                                    val v = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    localVolume = v
                                    onSetVolume(v)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.5.dp)
                        ) {
                            val r = size.height / 2f
                            drawRoundRect(
                                color = palette.secondaryText.copy(alpha = 0.22f),
                                topLeft = Offset.Zero,
                                size = size,
                                cornerRadius = CornerRadius(r, r)
                            )
                            val activeW = (size.width * localVolume).coerceIn(0f, size.width)
                            if (activeW > 0f) {
                                drawRoundRect(
                                    color = palette.sageAccent,
                                    topLeft = Offset.Zero,
                                    size = Size(activeW, size.height),
                                    cornerRadius = CornerRadius(r, r)
                                )
                            }
                            val thumbR = 4.5.dp.toPx()
                            val cx = activeW.coerceIn(thumbR, (size.width - thumbR).coerceAtLeast(thumbR))
                            drawCircle(
                                color = palette.titleText,
                                radius = thumbR,
                                center = Offset(cx, size.height / 2f)
                            )
                        }
                    }

                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = "Increase volume",
                        tint = palette.secondaryText,
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .clickable {
                                val next = (localVolume + 0.1f).coerceIn(0f, 1f)
                                localVolume = next
                                onSetVolume(next)
                            }
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .spatialFocusRing(CircleShape)
                            .clickable(onClick = onAddToPlaylist),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                            contentDescription = "Add to playlist",
                            tint = palette.secondaryText,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .spatialFocusRing(CircleShape)
                            .clickable(onClick = onDislikeTrack),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ThumbDownOffAlt,
                            contentDescription = "Dislike song",
                            tint = palette.secondaryText,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .spatialFocusRing(CircleShape)
                            .clickable(onClick = onTrackMore),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "More options",
                            tint = palette.secondaryText,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LargeScreenForestLyricsCard(
    track: Track?,
    lyricsState: LyricsUiState,
    positionMs: Long,
    lyricsOffsetMs: Int,
    isLiked: Boolean,
    palette: ForestGlassPalette,
    onToggleLike: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onNudgeOffset: (Int) -> Unit,
    onResetOffset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lyrics = lyricsState.lyrics
    val syncedLines = lyrics?.lines.orEmpty()
    val hasSynced = lyrics != null && lyrics.synced && syncedLines.isNotEmpty()
    val adjustedPositionMs = (positionMs + lyricsOffsetMs).coerceAtLeast(0L)

    val activeLineIndex = remember(syncedLines, adjustedPositionMs, hasSynced) {
        if (!hasSynced) -1
        else syncedLines.indexOfLast { it.timeMs <= adjustedPositionMs }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(activeLineIndex) {
        if (activeLineIndex >= 0 && syncedLines.isNotEmpty()) {
            listState.animateScrollToItem(
                index = (activeLineIndex - 2).coerceAtLeast(0)
            )
        }
    }

    Surface(
        modifier = modifier.shadow(
            elevation = 14.dp,
            shape = SquircleShape(26.dp),
            ambientColor = palette.shadowColor,
            spotColor = palette.shadowColor
        ),
        shape = SquircleShape(26.dp),
        color = palette.glassSurface,
        border = BorderStroke(1.dp, palette.glassBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            // Compact Track Header + Sync Offset Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (track != null) {
                    ShadeArtwork(
                        url = track.artworkUrl,
                        title = track.title,
                        size = 42.dp,
                        cornerRadius = 11.dp,
                        source = track.source
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track?.title ?: "Lyrics",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Normal,
                            fontSize = 18.sp
                        ),
                        color = palette.titleText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = track?.artist ?: "",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.artistGreen,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (hasSynced) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = palette.glassSurfaceElevated,
                            border = BorderStroke(1.dp, palette.glassBorder),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { onNudgeOffset(-250) }
                        ) {
                            Text(
                                text = "-0.25s",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = palette.secondaryText,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        if (lyricsOffsetMs != 0) {
                            Surface(
                                shape = CircleShape,
                                color = palette.sageAccentSoft,
                                border = BorderStroke(1.dp, palette.glassBorderActive),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable(onClick = onResetOffset)
                            ) {
                                Text(
                                    text = "${if (lyricsOffsetMs > 0) "+" else ""}${lyricsOffsetMs}ms",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = palette.titleText,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = palette.glassSurfaceElevated,
                            border = BorderStroke(1.dp, palette.glassBorder),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { onNudgeOffset(250) }
                        ) {
                            Text(
                                text = "+0.25s",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = palette.secondaryText,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                if (track != null) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onToggleLike),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = if (isLiked) "Unlike" else "Like",
                            tint = if (isLiked) palette.sageAccent else palette.secondaryText,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.glassBorder)
            )
            Spacer(Modifier.height(10.dp))

            // Main Lyrics Body
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                when {
                    track == null -> {
                        Text(
                            text = "Play a song to view synced lyrics.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.secondaryText,
                            textAlign = TextAlign.Center
                        )
                    }
                    lyricsState.isLoading -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(26.dp),
                                color = palette.sageAccent,
                                strokeWidth = 2.4.dp
                            )
                            Text(
                                text = "Finding lyrics…",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.secondaryText
                            )
                        }
                    }
                    lyrics?.instrumental == true -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = palette.sageAccent,
                                modifier = Modifier.size(28.dp)
                            )
                            Text(
                                text = "Instrumental track",
                                style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Serif),
                                color = palette.titleText
                            )
                        }
                    }
                    hasSynced -> {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(vertical = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            itemsIndexed(
                                items = syncedLines,
                                key = { idx, line -> "ls_lyric_${idx}_${line.timeMs}" }
                            ) { idx, line ->
                                val isActive = idx == activeLineIndex
                                val isPast = activeLineIndex >= 0 && idx < activeLineIndex
                                val rowShape = SquircleShape(14.dp)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(rowShape)
                                        .background(if (isActive) palette.sageAccentSoft else Color.Transparent)
                                        .then(
                                            if (isActive) Modifier.border(1.dp, palette.glassBorderActive, rowShape)
                                            else Modifier
                                        )
                                        .clickable { onSeekTo(line.timeMs) }
                                        .padding(horizontal = 14.dp, vertical = if (isActive) 10.dp else 6.dp)
                                ) {
                                    Text(
                                        text = line.text.ifBlank { "♪" },
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            fontFamily = if (isActive) FontFamily.Serif else MaterialTheme.typography.bodyLarge.fontFamily,
                                            fontSize = if (isActive) 20.sp else 15.sp,
                                            lineHeight = if (isActive) 28.sp else 22.sp,
                                            fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal
                                        ),
                                        color = when {
                                            isActive -> palette.titleText
                                            isPast -> palette.tertiaryText
                                            else -> palette.secondaryText
                                        }
                                    )
                                }
                            }
                        }
                    }
                    lyrics != null && lyrics.plainText.isNotBlank() -> {
                        val plainLines = remember(lyrics.plainText) {
                            lyrics.plainText.lines()
                        }
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            itemsIndexed(
                                items = plainLines,
                                key = { idx, _ -> "ls_plain_$idx" }
                            ) { _, line ->
                                Text(
                                    text = line,
                                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 23.sp),
                                    color = palette.titleText.copy(alpha = 0.88f),
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )
                            }
                        }
                    }
                    else -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lyrics,
                                contentDescription = null,
                                tint = palette.tertiaryText,
                                modifier = Modifier.size(28.dp)
                            )
                            Text(
                                text = "No lyrics found for this track",
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.secondaryText,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SoftWaveformBars(
    isPlaying: Boolean,
    accentColor: Color,
    mirrored: Boolean,
    modifier: Modifier = Modifier
) {
    val barCount = 20
    val baseProfile = remember {
        listOf(
            0.14f, 0.22f, 0.18f, 0.32f, 0.26f, 0.42f, 0.34f, 0.56f, 0.48f, 0.72f,
            0.86f, 0.96f, 0.78f, 0.90f, 0.68f, 0.82f, 0.62f, 0.50f, 0.38f, 0.24f
        )
    }

    val phase = if (isPlaying) {
        val transition = rememberInfiniteTransition(label = "waveform")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2400, easing = LinearEasing),
                repeatMode = AnimRepeatMode.Restart
            ),
            label = "waveformPhase"
        ).value
    } else {
        0f
    }

    Canvas(modifier = modifier) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        val step = size.width / barCount
        val strokeW = (step * 0.36f).coerceIn(1.5.dp.toPx(), 3.dp.toPx())
        val midY = size.height / 2f

        for (i in 0 until barCount) {
            val profileIndex = if (mirrored) i else (barCount - 1 - i)
            val baseAmp = baseProfile[profileIndex]
            val animatedMod = if (isPlaying) {
                0.76f + 0.24f * sin(phase + i * 0.55f)
            } else {
                0.85f
            }
            val barHalfH = (size.height * 0.48f * baseAmp * animatedMod).coerceAtLeast(2.dp.toPx())
            val x = step * i + step / 2f
            val proximityToArt = if (mirrored) {
                (i.toFloat() / (barCount - 1)).coerceIn(0f, 1f)
            } else {
                1f - (i.toFloat() / (barCount - 1)).coerceIn(0f, 1f)
            }
            val alpha = (0.14f + 0.66f * proximityToArt) * (0.55f + 0.45f * baseAmp)

            drawLine(
                color = accentColor.copy(alpha = alpha.coerceIn(0.08f, 0.85f)),
                start = Offset(x, midY - barHalfH),
                end = Offset(x, midY + barHalfH),
                strokeWidth = strokeW,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun LabeledTransportIcon(
    icon: ImageVector,
    label: String,
    active: Boolean,
    showLabel: Boolean,
    palette: ForestGlassPalette,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .clip(SquircleShape(12.dp))
            .spatialFocusRing(SquircleShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) palette.sageAccent else palette.secondaryText,
            modifier = Modifier.size(19.dp)
        )
        if (showLabel) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                color = if (active) palette.sageAccent else palette.tertiaryText,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun GlowingSagePlayButton(
    isPlaying: Boolean,
    isLoading: Boolean,
    palette: ForestGlassPalette,
    buttonSize: Dp,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier.size(buttonSize + 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to palette.sageGlow,
                        0.55f to palette.sageGlow.copy(alpha = palette.sageGlow.alpha * 0.35f),
                        1.0f to Color.Transparent
                    ),
                    center = center,
                    radius = size.minDimension / 2f
                )
            )
        }

        Box(
            modifier = Modifier
                .size(buttonSize)
                .shadow(
                    elevation = 14.dp,
                    shape = CircleShape,
                    ambientColor = palette.sageAccent,
                    spotColor = palette.sageAccent
                )
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            palette.sageAccent.copy(alpha = 0.96f),
                            palette.sageAccent.copy(alpha = 0.72f)
                        )
                    )
                )
                .border(1.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                .spatialFocusRing(CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    color = palette.onPlayButton,
                    strokeWidth = 2.2.dp
                )
            } else {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = palette.onPlayButton,
                    modifier = Modifier.size(buttonSize * 0.46f)
                )
            }
        }
    }
}

@Composable
private fun RightUpNextCard(
    upNextTracks: List<Track>,
    currentTrackId: String?,
    palette: ForestGlassPalette,
    onPlayTrack: (Track) -> Unit,
    onTrackMore: (Track) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.shadow(
            elevation = 14.dp,
            shape = SquircleShape(24.dp),
            ambientColor = palette.shadowColor,
            spotColor = palette.shadowColor
        ),
        shape = SquircleShape(24.dp),
        color = palette.glassSurface,
        border = BorderStroke(1.dp, palette.glassBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 14.dp)
        ) {
            Text(
                text = "UP NEXT",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.4.sp,
                    fontSize = 10.sp
                ),
                color = palette.secondaryText,
                modifier = Modifier.padding(start = 6.dp, bottom = 8.dp)
            )

            if (upNextTracks.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Queue is quiet.\nPick a song to begin.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.tertiaryText,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(bottom = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    itemsIndexed(
                        items = upNextTracks.take(30),
                        key = { idx, track -> "upnext_${idx}_${track.id}" }
                    ) { _, track ->
                        val isCurrent = track.id == currentTrackId
                        val rowShape = SquircleShape(12.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(rowShape)
                                .background(if (isCurrent) palette.sageAccentSoft else Color.Transparent)
                                .spatialFocusRing(rowShape)
                                .clickable { onPlayTrack(track) }
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ShadeArtwork(
                                url = track.artworkUrl,
                                title = track.title,
                                size = 38.dp,
                                cornerRadius = 10.dp,
                                source = track.source
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = track.title,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.Medium
                                    ),
                                    color = if (isCurrent) palette.sageAccent else palette.titleText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = track.artist,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                    color = palette.secondaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (track.durationMs > 0L) {
                                Text(
                                    text = formatTimeMs(track.durationMs),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                    color = palette.tertiaryText
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "Track options",
                                tint = palette.tertiaryText,
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .clickable { onTrackMore(track) }
                                    .padding(3.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactForestMiniPlayerBar(
    playback: PlaybackUiState,
    positionFlow: StateFlow<Long>,
    palette: ForestGlassPalette,
    onOpenPlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit
) {
    val track = playback.currentTrack ?: return
    val positionMs by positionFlow.collectAsState()
    val durationMs = playback.durationMs.coerceAtLeast(1L)
    val progress = (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)

    Surface(
        shape = SquircleShape(20.dp),
        color = palette.glassSurfaceElevated,
        border = BorderStroke(1.dp, palette.glassBorder),
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 10.dp,
                shape = SquircleShape(20.dp),
                ambientColor = palette.shadowColor,
                spotColor = palette.shadowColor
            )
            .clip(SquircleShape(20.dp))
            .clickable(onClick = onOpenPlayer)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ShadeArtwork(
                    url = track.artworkUrl,
                    title = track.title,
                    size = 40.dp,
                    cornerRadius = 10.dp,
                    source = track.source
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Medium
                        ),
                        color = palette.titleText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.artistGreen,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onSkipPrevious),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = "Previous",
                            tint = palette.secondaryText,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    val isLoading = playback.isBuffering || playback.isResolving
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(palette.sageAccent)
                            .clickable(onClick = onTogglePlayPause),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = palette.onPlayButton,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (playback.isPlaying) "Pause" else "Play",
                                tint = palette.onPlayButton,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onSkipNext),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "Next",
                            tint = palette.secondaryText,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(palette.secondaryText.copy(alpha = 0.14f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .fillMaxHeight()
                        .background(palette.sageAccent)
                )
            }
        }
    }
}
