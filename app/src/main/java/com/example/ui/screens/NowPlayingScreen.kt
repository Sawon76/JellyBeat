package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import com.example.ui.theme.SquircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbDownOffAlt
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.example.R
import com.example.audio.AudioBandLevels
import com.example.audio.ListenTogetherUiState
import com.example.audio.PlaybackUiState
import com.example.audio.QueueState
import com.example.audio.SmartSleepRules
import com.example.audio.StepSyncUiState
import com.example.data.local.PlaylistEntity
import com.example.data.local.UserSettings
import com.example.lyrics.LyricsRomanizer
import com.example.lyrics.RomanizedToken
import com.example.model.RepeatMode
import com.example.model.Track
import com.example.model.TrackSource
import com.example.ui.ArriveSessionUiState
import com.example.ui.LyricsUiState
import com.example.ui.components.ArriveActivePill
import com.example.ui.components.LivingCoverCanvas
import com.example.ui.components.LivingCoverDna
import com.example.ui.components.LivingCoverPalette
import com.example.ui.components.PlayingBarsIndicator
import com.example.ui.components.RotatingScallopedPlayButton
import com.example.ui.components.ShadeArtwork
import com.example.ui.components.SmartSleepSheet
import com.example.ui.components.StepSyncNoticeBanner
import com.example.ui.components.StepSyncOptionsSheet
import com.example.ui.components.StepSyncPermissionRationaleDialog
import com.example.ui.components.StepSyncStatusPill
import com.example.ui.components.formatTimeMs
import com.example.ui.components.saveLivingCoverFrameToGallery
import com.example.ui.components.tactilePressScale
import com.example.ui.theme.AccentGradientBackdrop
import com.example.ui.theme.LocalShadeTokens
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs

private enum class NowPlayingTab(val label: String, val icon: ImageVector) {
    COVER("Song", Icons.Rounded.MusicNote),
    LYRICS("Lyrics", Icons.Rounded.Lyrics),
    QUEUE("Queue", Icons.AutoMirrored.Rounded.QueueMusic)
}

private enum class TabletSideTab(val label: String) {
    LYRICS("Lyrics"),
    QUEUE("Queue")
}

private fun trackMoodBaseColor(track: Track): Color {
    val palettes = listOf(
        Color(0xFF5D1914), // Deep crimson
        Color(0xFF153447), // Midnight teal
        Color(0xFF3E1945), // Deep plum
        Color(0xFF163C2B), // Deep emerald
        Color(0xFF4F2B14), // Warm amber-brown
        Color(0xFF1F2B52)  // Deep indigo
    )
    return palettes[abs((track.title + track.artist).hashCode()) % palettes.size]
}

@Composable
fun NowPlayingScreen(
    playback: PlaybackUiState,
    positionFlow: StateFlow<Long>,
    lyricsState: LyricsUiState,
    settings: UserSettings,
    isLiked: Boolean,
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSetVolume: (Float) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleLike: (Track) -> Unit,
    onTrackMore: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit = {},
    onDislikeTrack: (Track) -> Unit = {},
    onOpenEqualizer: () -> Unit,
    onSetSleepTimer: (Int) -> Unit,
    onNudgeLyricsOffset: (Int) -> Unit,
    onResetLyricsOffset: () -> Unit,
    onJumpQueueIndex: (Int) -> Unit,
    onRemoveQueueIndex: (Int) -> Unit,
    queueState: QueueState = QueueState(),
    playlists: List<PlaylistEntity> = emptyList(),
    onReorderQueue: (Int, Int) -> Unit = { _, _ -> },
    onRemoveQueueIds: (Set<String>) -> Unit = {},
    onMoveQueueIdsToTop: (Set<String>) -> Unit = {},
    onPlayNextTrack: (Track) -> Unit = {},
    onClearQueue: () -> Unit = {},
    onClearUpcoming: () -> Unit = {},
    onSaveQueueAsPlaylist: (String, Boolean) -> Unit = { _, _ -> },
    onSaveSelectedToPlaylist: (Long, String, Set<String>) -> Unit = { _, _, _ -> },
    onBrowseMusic: () -> Unit = onDismiss,
    isDownloaded: Boolean = false,
    downloadProgress: Float? = null,
    onToggleDownload: (Track) -> Unit = {},
    listenTogetherState: ListenTogetherUiState = ListenTogetherUiState(),
    onOpenListenTogether: () -> Unit = {},
    stepSyncState: StepSyncUiState = StepSyncUiState(),
    onToggleStepSync: (Boolean) -> Unit = {},
    onStepSyncPermissionDenied: () -> Unit = {},
    onDismissStepSyncMessage: () -> Unit = {},
    onToggleStepSyncSpeedNudge: (Boolean) -> Unit = {},
    onSelectStepSyncPlaylist: (Long?, String?) -> Unit = { _, _ -> },
    arriveSessionState: ArriveSessionUiState = ArriveSessionUiState(),
    onOpenArriveWithMusic: () -> Unit = {},
    onOpenArriveControls: () -> Unit = {},
    readAudioBandLevels: () -> AudioBandLevels = { AudioBandLevels() },
    onLivingCoverAudioTapActive: (Boolean) -> Unit = {},
    onToggleLivingCover: (Boolean) -> Unit = {},
    onLivingCoverSaved: (Boolean) -> Unit = {}
) {
    BackHandler(onBack = onDismiss)

    val context = LocalContext.current
    var showStepSyncRationale by remember { mutableStateOf(false) }
    var showStepSyncOptions by remember { mutableStateOf(false) }
    val activityPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onToggleStepSync(true)
        } else {
            onStepSyncPermissionDenied()
        }
    }

    val handleStepSyncToggle: () -> Unit = {
        if (stepSyncState.isEnabled) {
            onToggleStepSync(false)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val hasPerm = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACTIVITY_RECOGNITION
            ) == PackageManager.PERMISSION_GRANTED
            if (hasPerm) {
                onToggleStepSync(true)
            } else {
                showStepSyncRationale = true
            }
        } else {
            onToggleStepSync(true)
        }
    }

    if (showStepSyncRationale) {
        StepSyncPermissionRationaleDialog(
            onConfirm = {
                showStepSyncRationale = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    activityPermissionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                } else {
                    onToggleStepSync(true)
                }
            },
            onDismiss = {
                showStepSyncRationale = false
            }
        )
    }

    if (showStepSyncOptions && stepSyncState.isEnabled) {
        StepSyncOptionsSheet(
            state = stepSyncState,
            playlists = playlists,
            onToggleSpeedNudge = onToggleStepSyncSpeedNudge,
            onSelectPlaylist = onSelectStepSyncPlaylist,
            onTurnOff = { onToggleStepSync(false) },
            onDismiss = { showStepSyncOptions = false }
        )
    }

    val track = playback.currentTrack ?: run {
        onDismiss()
        return
    }
    val moodColor = remember(track.id) { trackMoodBaseColor(track) }
    val deepFloor = Color(0xFF120B0A)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to Color(0xFF120B0A),
                    0.45f to moodColor.copy(alpha = 0.85f),
                    1f to deepFloor
                )
            )
    ) {
        val isTabletSplit = maxWidth >= 720.dp || (maxWidth >= 600.dp && maxWidth > maxHeight)

        if (isTabletSplit) {
            TabletNowPlayingLayout(
                track = track,
                moodColor = moodColor,
                playback = playback,
                positionFlow = positionFlow,
                lyricsState = lyricsState,
                settings = settings,
                isLiked = isLiked,
                onDismiss = onDismiss,
                onTogglePlayPause = onTogglePlayPause,
                onSkipNext = onSkipNext,
                onSkipPrevious = onSkipPrevious,
                onSeekTo = onSeekTo,
                onToggleShuffle = onToggleShuffle,
                onCycleRepeat = onCycleRepeat,
                onToggleLike = onToggleLike,
                onTrackMore = onTrackMore,
                onAddToPlaylist = onAddToPlaylist,
                onDislikeTrack = onDislikeTrack,
                onOpenEqualizer = onOpenEqualizer,
                onSetSleepTimer = onSetSleepTimer,
                onNudgeLyricsOffset = onNudgeLyricsOffset,
                onResetLyricsOffset = onResetLyricsOffset,
                onJumpQueueIndex = onJumpQueueIndex,
                onRemoveQueueIndex = onRemoveQueueIndex,
                queueState = queueState,
                playlists = playlists,
                onReorderQueue = onReorderQueue,
                onRemoveQueueIds = onRemoveQueueIds,
                onMoveQueueIdsToTop = onMoveQueueIdsToTop,
                onPlayNextTrack = onPlayNextTrack,
                onClearQueue = onClearQueue,
                onClearUpcoming = onClearUpcoming,
                onSaveQueueAsPlaylist = onSaveQueueAsPlaylist,
                onSaveSelectedToPlaylist = onSaveSelectedToPlaylist,
                onBrowseMusic = onBrowseMusic,
                isDownloaded = isDownloaded,
                downloadProgress = downloadProgress,
                onToggleDownload = onToggleDownload,
                listenTogetherState = listenTogetherState,
                onOpenListenTogether = onOpenListenTogether,
                stepSyncState = stepSyncState,
                onToggleStepSync = handleStepSyncToggle,
                onOpenStepSyncOptions = { showStepSyncOptions = true },
                onDismissStepSyncMessage = onDismissStepSyncMessage,
                arriveSessionState = arriveSessionState,
                onOpenArriveWithMusic = onOpenArriveWithMusic,
                onOpenArriveControls = onOpenArriveControls,
                readAudioBandLevels = readAudioBandLevels,
                onLivingCoverAudioTapActive = onLivingCoverAudioTapActive,
                onToggleLivingCover = onToggleLivingCover,
                onLivingCoverSaved = onLivingCoverSaved
            )
        } else {
            CompactNowPlayingLayout(
                track = track,
                moodColor = moodColor,
                playback = playback,
                positionFlow = positionFlow,
                lyricsState = lyricsState,
                settings = settings,
                isLiked = isLiked,
                onDismiss = onDismiss,
                onTogglePlayPause = onTogglePlayPause,
                onSkipNext = onSkipNext,
                onSkipPrevious = onSkipPrevious,
                onSeekTo = onSeekTo,
                onToggleShuffle = onToggleShuffle,
                onCycleRepeat = onCycleRepeat,
                onToggleLike = onToggleLike,
                onTrackMore = onTrackMore,
                onAddToPlaylist = onAddToPlaylist,
                onDislikeTrack = onDislikeTrack,
                onOpenEqualizer = onOpenEqualizer,
                onSetSleepTimer = onSetSleepTimer,
                onNudgeLyricsOffset = onNudgeLyricsOffset,
                onResetLyricsOffset = onResetLyricsOffset,
                onJumpQueueIndex = onJumpQueueIndex,
                onRemoveQueueIndex = onRemoveQueueIndex,
                queueState = queueState,
                playlists = playlists,
                onReorderQueue = onReorderQueue,
                onRemoveQueueIds = onRemoveQueueIds,
                onMoveQueueIdsToTop = onMoveQueueIdsToTop,
                onPlayNextTrack = onPlayNextTrack,
                onClearQueue = onClearQueue,
                onClearUpcoming = onClearUpcoming,
                onSaveQueueAsPlaylist = onSaveQueueAsPlaylist,
                onSaveSelectedToPlaylist = onSaveSelectedToPlaylist,
                onBrowseMusic = onBrowseMusic,
                isDownloaded = isDownloaded,
                downloadProgress = downloadProgress,
                onToggleDownload = onToggleDownload,
                listenTogetherState = listenTogetherState,
                onOpenListenTogether = onOpenListenTogether,
                stepSyncState = stepSyncState,
                onToggleStepSync = handleStepSyncToggle,
                onOpenStepSyncOptions = { showStepSyncOptions = true },
                onDismissStepSyncMessage = onDismissStepSyncMessage,
                arriveSessionState = arriveSessionState,
                onOpenArriveWithMusic = onOpenArriveWithMusic,
                onOpenArriveControls = onOpenArriveControls,
                readAudioBandLevels = readAudioBandLevels,
                onLivingCoverAudioTapActive = onLivingCoverAudioTapActive,
                onToggleLivingCover = onToggleLivingCover,
                onLivingCoverSaved = onLivingCoverSaved
            )
        }
    }
}

@Composable
private fun CompactNowPlayingLayout(
    track: Track,
    moodColor: Color,
    playback: PlaybackUiState,
    positionFlow: StateFlow<Long>,
    lyricsState: LyricsUiState,
    settings: UserSettings,
    isLiked: Boolean,
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleLike: (Track) -> Unit,
    onTrackMore: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onDislikeTrack: (Track) -> Unit,
    onOpenEqualizer: () -> Unit,
    onSetSleepTimer: (Int) -> Unit,
    onNudgeLyricsOffset: (Int) -> Unit,
    onResetLyricsOffset: () -> Unit,
    onJumpQueueIndex: (Int) -> Unit,
    onRemoveQueueIndex: (Int) -> Unit,
    queueState: QueueState,
    playlists: List<PlaylistEntity>,
    onReorderQueue: (Int, Int) -> Unit,
    onRemoveQueueIds: (Set<String>) -> Unit,
    onMoveQueueIdsToTop: (Set<String>) -> Unit,
    onPlayNextTrack: (Track) -> Unit,
    onClearQueue: () -> Unit,
    onClearUpcoming: () -> Unit,
    onSaveQueueAsPlaylist: (String, Boolean) -> Unit,
    onSaveSelectedToPlaylist: (Long, String, Set<String>) -> Unit,
    onBrowseMusic: () -> Unit,
    isDownloaded: Boolean,
    downloadProgress: Float?,
    onToggleDownload: (Track) -> Unit,
    listenTogetherState: ListenTogetherUiState,
    onOpenListenTogether: () -> Unit,
    stepSyncState: StepSyncUiState,
    onToggleStepSync: () -> Unit,
    onOpenStepSyncOptions: () -> Unit,
    onDismissStepSyncMessage: () -> Unit,
    arriveSessionState: ArriveSessionUiState,
    onOpenArriveWithMusic: () -> Unit,
    onOpenArriveControls: () -> Unit,
    readAudioBandLevels: () -> AudioBandLevels,
    onLivingCoverAudioTapActive: (Boolean) -> Unit,
    onToggleLivingCover: (Boolean) -> Unit,
    onLivingCoverSaved: (Boolean) -> Unit
) {
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { NowPlayingTab.entries.size })
    val pagerScope = rememberCoroutineScope()
    val activeTab = NowPlayingTab.entries[pagerState.currentPage]
    val context = LocalContext.current

    val qualityBadge = remember(playback.isResolving, track.codecBadge, track.bitrateKbps) {
        when {
            playback.isResolving -> "RESOLVING"
            track.bitrateKbps > 0 -> "${track.codecBadge} · ${track.bitrateKbps} kbps"
            else -> track.codecBadge
        }
    }

    val tokens = LocalShadeTokens.current
    val glassFill = if (tokens.isDark) Color.White.copy(alpha = 0.08f) else tokens.bgOverlay.copy(alpha = 0.86f)
    val glassCardFill = if (tokens.isDark) Color.White.copy(alpha = 0.055f) else tokens.bgRaised.copy(alpha = 0.90f)
    val glassBorder = if (tokens.isDark) Color.White.copy(alpha = 0.13f) else tokens.hairlineDefault
    val fgPrimary = tokens.fgPrimary
    val fgSecondary = tokens.fgSecondary

    Box(modifier = Modifier.fillMaxSize()) {
        // Unified app accent-synced gradient backdrop matching Home, Search, Library, and popups
        AccentGradientBackdrop(palette = tokens.accentBackground)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top Glass Segmented Pill Switcher + Dismiss Chevron + Listen Together
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDismiss)
                        .testTag("now_playing_dismiss"),
                    shape = CircleShape,
                    color = glassFill,
                    border = BorderStroke(1.dp, glassBorder)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = stringResource(R.string.cd_close),
                            tint = fgPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Centered glass pill switcher: Song | Lyrics | Queue
                Surface(
                    shape = CircleShape,
                    color = glassFill,
                    border = BorderStroke(1.dp, glassBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        NowPlayingTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            Surface(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable {
                                        pagerScope.launch { pagerState.animateScrollToPage(tab.ordinal) }
                                    }
                                    .testTag("now_playing_tab_${tab.name.lowercase()}"),
                                shape = CircleShape,
                                color = if (selected) tokens.accent else Color.Transparent
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = null,
                                        tint = if (selected) tokens.onAccent else fgSecondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (selected) tokens.onAccent else fgSecondary
                                    )
                                }
                            }
                        }
                    }
                }

                Box(modifier = Modifier.size(38.dp)) {
                    Surface(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .clickable(onClick = onOpenListenTogether),
                        shape = CircleShape,
                        color = if (listenTogetherState.isPaired) tokens.accent.copy(alpha = 0.22f) else glassFill,
                        border = BorderStroke(
                            1.dp,
                            if (listenTogetherState.isPaired) tokens.accent.copy(alpha = 0.55f) else glassBorder
                        )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_listen_together),
                                contentDescription = "Listen Together",
                                tint = if (listenTogetherState.isPaired) tokens.accent else fgPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    if (listenTogetherState.isPaired) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(
                                    if (listenTogetherState.partnerOnline) Color(0xFF38D46A) else Color(0xFFFFB74D)
                                )
                                .border(1.5.dp, tokens.accentBackground.bgTop, CircleShape)
                        )
                    }
                }
            }

            if (listenTogetherState.isPaired) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.Center
                ) {
                    Surface(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onOpenListenTogether),
                        shape = CircleShape,
                        color = glassFill,
                        border = BorderStroke(1.dp, glassBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val partnerLabel = listenTogetherState.partnerName.ifBlank { "Partner" }
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            listenTogetherState.isSyncPaused -> Color(0xFFFFB74D)
                                            listenTogetherState.partnerOnline -> Color(0xFF38D46A)
                                            else -> Color(0xFFFFB74D)
                                        }
                                    )
                            )
                            Text(
                                text = when {
                                    listenTogetherState.isSyncPaused -> "Sync Paused · $partnerLabel"
                                    listenTogetherState.partnerOnline -> "Listening with $partnerLabel"
                                    listenTogetherState.partnerJoined -> "$partnerLabel · Offline"
                                    else -> "Listening Together · Waiting"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = fgPrimary
                            )
                        }
                    }
                }
            }

            // Main Pager Stage: Song | Lyrics | Queue
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("now_playing_pager")
            ) { page ->
                when (NowPlayingTab.entries[page]) {
                    NowPlayingTab.COVER -> {
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 22.dp)
                        ) {
                            val artSize = minOf(maxWidth - 16.dp, maxHeight * 0.44f).coerceIn(176.dp, 340.dp)
                            val compactHeight = maxHeight < 580.dp

                            Column(
                                modifier = Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                // Framed rounded album artwork / Living Cover (tap to switch, long-press to save frame)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f),
                                    contentAlignment = Alignment.Center
                                ) {
                                    LivingCoverArtworkFrame(
                                        track = track,
                                        isPlaying = playback.isPlaying,
                                        showLivingCover = settings.livingCoverEnabled,
                                        artSize = artSize,
                                        cornerRadius = 28.dp,
                                        cardFill = glassCardFill,
                                        cardBorder = glassBorder,
                                        readAudioBandLevels = readAudioBandLevels,
                                        onAudioTapActiveChanged = onLivingCoverAudioTapActive,
                                        onToggleLivingCover = onToggleLivingCover,
                                        onLivingCoverSaved = onLivingCoverSaved
                                    )
                                }

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = if (compactHeight) 8.dp else 14.dp)
                                ) {
                                    // Title + Artist on left, Glass Action Pills on right
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = track.title,
                                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                                color = fgPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = track.artist,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = fgSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        Spacer(Modifier.width(10.dp))

                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (track.source == TrackSource.MUSIC_CATALOG) {
                                                ExpressiveWhiteActionPill(
                                                    onClick = { onToggleDownload(track) },
                                                    shape = SquircleShape(
                                                        topStart = 20.dp, bottomStart = 20.dp,
                                                        topEnd = 10.dp, bottomEnd = 10.dp
                                                    ),
                                                    highlighted = isDownloaded,
                                                    modifier = Modifier.testTag("now_playing_download")
                                                ) {
                                                    if (downloadProgress != null) {
                                                        CircularProgressIndicator(
                                                            progress = { downloadProgress.coerceIn(0.05f, 1f) },
                                                            color = tokens.accent,
                                                            trackColor = glassBorder,
                                                            strokeWidth = 2.dp,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    } else {
                                                        Icon(
                                                            imageVector = if (isDownloaded) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                                                            contentDescription = "Download",
                                                            tint = if (isDownloaded) tokens.accent else fgPrimary,
                                                            modifier = Modifier.size(19.dp)
                                                        )
                                                    }
                                                }
                                            }

                                            ExpressiveWhiteActionPill(
                                                onClick = { onTrackMore(track) },
                                                shape = SquircleShape(10.dp),
                                                modifier = Modifier.testTag("now_playing_more")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.MoreHoriz,
                                                    contentDescription = stringResource(R.string.cd_more_options),
                                                    tint = fgPrimary,
                                                    modifier = Modifier.size(19.dp)
                                                )
                                            }

                                            ExpressiveWhiteActionPill(
                                                onClick = { onToggleLike(track) },
                                                shape = SquircleShape(
                                                    topStart = 10.dp, bottomStart = 10.dp,
                                                    topEnd = 20.dp, bottomEnd = 20.dp
                                                ),
                                                highlighted = isLiked,
                                                modifier = Modifier.testTag("now_playing_like")
                                            ) {
                                                Icon(
                                                    imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                                                    contentDescription = stringResource(R.string.cd_like),
                                                    tint = if (isLiked) tokens.accent else fgPrimary,
                                                    modifier = Modifier.size(19.dp)
                                                )
                                            }
                                        }
                                    }

                                    if (arriveSessionState.isActive) {
                                        Spacer(Modifier.height(10.dp))
                                        Box(
                                            modifier = Modifier.fillMaxWidth(),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            ArriveActivePill(
                                                state = arriveSessionState,
                                                onClick = onOpenArriveControls
                                            )
                                        }
                                    }

                                    if (stepSyncState.isSensorAvailable && stepSyncState.isEnabled) {
                                        Spacer(Modifier.height(10.dp))
                                        Box(
                                            modifier = Modifier.fillMaxWidth(),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            StepSyncStatusPill(
                                                state = stepSyncState,
                                                onClick = onOpenStepSyncOptions
                                            )
                                        }
                                    } else if (stepSyncState.statusMessage != null) {
                                        Spacer(Modifier.height(10.dp))
                                        StepSyncNoticeBanner(
                                            message = stepSyncState.statusMessage,
                                            onDismiss = onDismissStepSyncMessage
                                        )
                                    }

                                    Spacer(Modifier.height(if (compactHeight) 14.dp else 20.dp))

                                    ExpressiveFlatSeekBar(
                                        positionFlow = positionFlow,
                                        durationMs = playback.durationMs,
                                        qualityBadge = qualityBadge,
                                        onSeekTo = onSeekTo
                                    )

                                    Spacer(Modifier.height(if (compactHeight) 14.dp else 18.dp))

                                    ExpressiveHeroTransportRow(
                                        playback = playback,
                                        onToggleShuffle = onToggleShuffle,
                                        onSkipPrevious = onSkipPrevious,
                                        onTogglePlayPause = onTogglePlayPause,
                                        onSkipNext = onSkipNext,
                                        onCycleRepeat = onCycleRepeat
                                    )

                                    Spacer(Modifier.height(if (compactHeight) 14.dp else 18.dp))

                                    NowPlayingUtilityStrip(
                                        track = track,
                                        playback = playback,
                                        settings = settings,
                                        stepSyncState = stepSyncState,
                                        onToggleStepSync = onToggleStepSync,
                                        arriveSessionState = arriveSessionState,
                                        onOpenArrive = {
                                            if (arriveSessionState.isActive) onOpenArriveControls()
                                            else onOpenArriveWithMusic()
                                        },
                                        onAddToPlaylist = onAddToPlaylist,
                                        onDislikeTrack = onDislikeTrack,
                                        onSetSleepTimer = onSetSleepTimer,
                                        onOpenEqualizer = onOpenEqualizer
                                    )
                                }
                            }
                        }
                    }

                    NowPlayingTab.LYRICS -> {
                        // Glass-framed Synced Lyrics view matching overall app UI
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = SquircleShape(24.dp),
                                color = glassCardFill,
                                border = BorderStroke(1.dp, glassBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            ) {
                                ImmersiveSyncedLyricsPane(
                                    lyricsState = lyricsState,
                                    positionFlow = positionFlow,
                                    durationMs = playback.durationMs,
                                    offsetMs = settings.lyricsOffsetMs,
                                    onSeekTo = onSeekTo,
                                    onNudgeOffset = onNudgeLyricsOffset,
                                    onResetOffset = onResetLyricsOffset,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            // Compact glass bottom track bar + seekbar + accent transport
                            Surface(
                                shape = SquircleShape(24.dp),
                                color = glassCardFill,
                                border = BorderStroke(1.dp, glassBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        ShadeArtwork(
                                            url = track.artworkUrl,
                                            title = track.title,
                                            size = 44.dp,
                                            cornerRadius = 11.dp,
                                            source = track.source
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = track.title,
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                color = fgPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = track.artist,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = fgSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Surface(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .clickable { onAddToPlaylist(track) },
                                            shape = CircleShape,
                                            color = glassFill,
                                            border = BorderStroke(1.dp, glassBorder)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                                    contentDescription = "Add to playlist",
                                                    tint = fgPrimary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Surface(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .clickable { onTrackMore(track) },
                                            shape = CircleShape,
                                            color = glassFill,
                                            border = BorderStroke(1.dp, glassBorder)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Rounded.MoreHoriz,
                                                    contentDescription = stringResource(R.string.cd_more_options),
                                                    tint = fgPrimary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }

                                    Spacer(Modifier.height(10.dp))

                                    ExpressiveFlatSeekBar(
                                        positionFlow = positionFlow,
                                        durationMs = playback.durationMs,
                                        qualityBadge = qualityBadge,
                                        onSeekTo = onSeekTo
                                    )

                                    Spacer(Modifier.height(10.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceEvenly,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconButton(
                                            onClick = onSkipPrevious,
                                            modifier = Modifier.size(44.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.SkipPrevious,
                                                contentDescription = stringResource(R.string.cd_previous),
                                                tint = fgPrimary,
                                                modifier = Modifier.size(30.dp)
                                            )
                                        }
                                        RotatingScallopedPlayButton(
                                            isPlaying = playback.isPlaying,
                                            isLoading = playback.isBuffering || playback.isResolving,
                                            containerColor = tokens.accent,
                                            contentColor = tokens.onAccent,
                                            buttonSize = 56.dp,
                                            iconSize = 28.dp,
                                            spinnerSize = 22.dp,
                                            spinnerStrokeWidth = 2.6.dp,
                                            onClick = onTogglePlayPause
                                        )
                                        IconButton(
                                            onClick = onSkipNext,
                                            modifier = Modifier.size(44.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.SkipNext,
                                                contentDescription = stringResource(R.string.cd_next),
                                                tint = fgPrimary,
                                                modifier = Modifier.size(30.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    NowPlayingTab.QUEUE -> {
                        Surface(
                            shape = SquircleShape(24.dp),
                            color = glassCardFill,
                            border = BorderStroke(1.dp, glassBorder),
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                        ) {
                            QueueManagementPane(
                                queueState = queueState,
                                isPlaying = playback.isPlaying,
                                playlists = playlists,
                                onJumpTo = onJumpQueueIndex,
                                onReorder = onReorderQueue,
                                onRemoveAt = onRemoveQueueIndex,
                                onRemoveByIds = onRemoveQueueIds,
                                onMoveIdsToTop = onMoveQueueIdsToTop,
                                onPlayNext = onPlayNextTrack,
                                onToggleShuffle = onToggleShuffle,
                                onCycleRepeat = onCycleRepeat,
                                onClearQueue = onClearQueue,
                                onClearUpcoming = onClearUpcoming,
                                onSaveQueueAsPlaylist = onSaveQueueAsPlaylist,
                                onSaveSelectedToPlaylist = onSaveSelectedToPlaylist,
                                onBrowseMusic = onBrowseMusic,
                                useLightSurfaceColors = !tokens.isDark,
                                transparentContainer = true,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabletNowPlayingLayout(
    track: Track,
    moodColor: Color,
    playback: PlaybackUiState,
    positionFlow: StateFlow<Long>,
    lyricsState: LyricsUiState,
    settings: UserSettings,
    isLiked: Boolean,
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleLike: (Track) -> Unit,
    onTrackMore: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onDislikeTrack: (Track) -> Unit,
    onOpenEqualizer: () -> Unit,
    onSetSleepTimer: (Int) -> Unit,
    onNudgeLyricsOffset: (Int) -> Unit,
    onResetLyricsOffset: () -> Unit,
    onJumpQueueIndex: (Int) -> Unit,
    onRemoveQueueIndex: (Int) -> Unit,
    queueState: QueueState,
    playlists: List<PlaylistEntity>,
    onReorderQueue: (Int, Int) -> Unit,
    onRemoveQueueIds: (Set<String>) -> Unit,
    onMoveQueueIdsToTop: (Set<String>) -> Unit,
    onPlayNextTrack: (Track) -> Unit,
    onClearQueue: () -> Unit,
    onClearUpcoming: () -> Unit,
    onSaveQueueAsPlaylist: (String, Boolean) -> Unit,
    onSaveSelectedToPlaylist: (Long, String, Set<String>) -> Unit,
    onBrowseMusic: () -> Unit,
    isDownloaded: Boolean,
    downloadProgress: Float?,
    onToggleDownload: (Track) -> Unit,
    listenTogetherState: ListenTogetherUiState,
    onOpenListenTogether: () -> Unit,
    stepSyncState: StepSyncUiState,
    onToggleStepSync: () -> Unit,
    onOpenStepSyncOptions: () -> Unit,
    onDismissStepSyncMessage: () -> Unit,
    arriveSessionState: ArriveSessionUiState,
    onOpenArriveWithMusic: () -> Unit,
    onOpenArriveControls: () -> Unit,
    readAudioBandLevels: () -> AudioBandLevels,
    onLivingCoverAudioTapActive: (Boolean) -> Unit,
    onToggleLivingCover: (Boolean) -> Unit,
    onLivingCoverSaved: (Boolean) -> Unit
) {
    val sidePagerState = rememberPagerState(initialPage = 0, pageCount = { TabletSideTab.entries.size })
    val pagerScope = rememberCoroutineScope()
    val activeSideTab = TabletSideTab.entries[sidePagerState.currentPage]
    val qualityBadge = remember(playback.isResolving, track.codecBadge, track.bitrateKbps) {
        when {
            playback.isResolving -> "RESOLVING"
            track.bitrateKbps > 0 -> "${track.codecBadge} · ${track.bitrateKbps} kbps"
            else -> track.codecBadge
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .widthIn(max = 1240.dp)
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onDismiss, modifier = Modifier.testTag("now_playing_dismiss")) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = stringResource(R.string.cd_close), tint = Color.White, modifier = Modifier.size(28.dp))
            }
            Text(
                text = playback.activeSourceLabel.ifBlank { track.source.label }.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.72f)
            )
            IconButton(onClick = { onTrackMore(track) }, modifier = Modifier.testTag("now_playing_more")) {
                Icon(Icons.Rounded.MoreHoriz, contentDescription = stringResource(R.string.cd_more_options), tint = Color.White)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center
            ) {
                val artworkSize = minOf(maxWidth * 0.68f, maxHeight * 0.44f).coerceIn(136.dp, 320.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 460.dp)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    LivingCoverArtworkFrame(
                        track = track,
                        isPlaying = playback.isPlaying,
                        showLivingCover = settings.livingCoverEnabled,
                        artSize = artworkSize,
                        cornerRadius = 24.dp,
                        cardFill = Color.White.copy(alpha = 0.08f),
                        cardBorder = Color.White.copy(alpha = 0.14f),
                        readAudioBandLevels = readAudioBandLevels,
                        onAudioTapActiveChanged = onLivingCoverAudioTapActive,
                        onToggleLivingCover = onToggleLivingCover,
                        onLivingCoverSaved = onLivingCoverSaved
                    )
                    Spacer(Modifier.height(18.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(track.title, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(track.artist, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.78f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (track.source == TrackSource.MUSIC_CATALOG) {
                            IconButton(onClick = { onToggleDownload(track) }, modifier = Modifier.testTag("now_playing_download")) {
                                Icon(
                                    imageVector = if (isDownloaded) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                                    contentDescription = "Download",
                                    tint = Color.White
                                )
                            }
                        }
                        IconButton(onClick = { onToggleLike(track) }, modifier = Modifier.testTag("now_playing_like")) {
                            Icon(
                                imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = stringResource(R.string.cd_like),
                                tint = if (isLiked) Color(0xFFFF4D6D) else Color.White
                            )
                        }
                    }
                    if (arriveSessionState.isActive) {
                        Spacer(Modifier.height(10.dp))
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            ArriveActivePill(
                                state = arriveSessionState,
                                onClick = onOpenArriveControls
                            )
                        }
                    }
                    if (stepSyncState.isSensorAvailable && stepSyncState.isEnabled) {
                        Spacer(Modifier.height(10.dp))
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            StepSyncStatusPill(
                                state = stepSyncState,
                                onClick = onOpenStepSyncOptions
                            )
                        }
                    } else if (stepSyncState.statusMessage != null) {
                        Spacer(Modifier.height(10.dp))
                        StepSyncNoticeBanner(
                            message = stepSyncState.statusMessage,
                            onDismiss = onDismissStepSyncMessage
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    ExpressiveFlatSeekBar(
                        positionFlow = positionFlow,
                        durationMs = playback.durationMs,
                        qualityBadge = qualityBadge,
                        onSeekTo = onSeekTo
                    )
                    Spacer(Modifier.height(16.dp))
                    ExpressiveHeroTransportRow(
                        playback = playback,
                        onToggleShuffle = onToggleShuffle,
                        onSkipPrevious = onSkipPrevious,
                        onTogglePlayPause = onTogglePlayPause,
                        onSkipNext = onSkipNext,
                        onCycleRepeat = onCycleRepeat
                    )
                    Spacer(Modifier.height(14.dp))
                    NowPlayingUtilityStrip(
                        track = track,
                        playback = playback,
                        settings = settings,
                        stepSyncState = stepSyncState,
                        onToggleStepSync = onToggleStepSync,
                        arriveSessionState = arriveSessionState,
                        onOpenArrive = {
                            if (arriveSessionState.isActive) onOpenArriveControls()
                            else onOpenArriveWithMusic()
                        },
                        onAddToPlaylist = onAddToPlaylist,
                        onDislikeTrack = onDislikeTrack,
                        onSetSleepTimer = onSetSleepTimer,
                        onOpenEqualizer = onOpenEqualizer
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .testTag("tablet_now_playing_side_pane"),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
                ) {
                    TabletSideTab.entries.forEach { tab ->
                        val selected = activeSideTab == tab
                        Surface(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable {
                                    pagerScope.launch { sidePagerState.animateScrollToPage(tab.ordinal) }
                                }
                                .testTag("now_playing_tab_${tab.name.lowercase()}"),
                            shape = CircleShape,
                            color = if (selected) Color.White.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.08f)
                        ) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                HorizontalPager(
                    state = sidePagerState,
                    beyondViewportPageCount = 1,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("now_playing_pager")
                ) { page ->
                    when (TabletSideTab.entries[page]) {
                        TabletSideTab.LYRICS -> ImmersiveSyncedLyricsPane(
                            lyricsState = lyricsState,
                            positionFlow = positionFlow,
                            durationMs = playback.durationMs,
                            offsetMs = settings.lyricsOffsetMs,
                            onSeekTo = onSeekTo,
                            onNudgeOffset = onNudgeLyricsOffset,
                            onResetOffset = onResetLyricsOffset,
                            modifier = Modifier.fillMaxSize()
                        )
                        TabletSideTab.QUEUE -> QueueManagementPane(
                            queueState = queueState,
                            isPlaying = playback.isPlaying,
                            playlists = playlists,
                            onJumpTo = onJumpQueueIndex,
                            onReorder = onReorderQueue,
                            onRemoveAt = onRemoveQueueIndex,
                            onRemoveByIds = onRemoveQueueIds,
                            onMoveIdsToTop = onMoveQueueIdsToTop,
                            onPlayNext = onPlayNextTrack,
                            onToggleShuffle = onToggleShuffle,
                            onCycleRepeat = onCycleRepeat,
                            onClearQueue = onClearQueue,
                            onClearUpcoming = onClearUpcoming,
                            onSaveQueueAsPlaylist = onSaveQueueAsPlaylist,
                            onSaveSelectedToPlaylist = onSaveSelectedToPlaylist,
                            onBrowseMusic = onBrowseMusic,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpressiveWhiteActionPill(
    onClick: () -> Unit,
    shape: SquircleShape,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    content: @Composable () -> Unit
) {
    val tokens = LocalShadeTokens.current
    val fill = when {
        highlighted -> tokens.accent.copy(alpha = 0.20f)
        tokens.isDark -> Color.White.copy(alpha = 0.09f)
        else -> tokens.bgOverlay
    }
    val borderColor = when {
        highlighted -> tokens.accent.copy(alpha = 0.45f)
        tokens.isDark -> Color.White.copy(alpha = 0.14f)
        else -> tokens.hairlineDefault
    }
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        modifier = modifier
            .size(width = 42.dp, height = 40.dp)
            .tactilePressScale(interactionSource)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        shape = shape,
        color = fill,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

@Composable
private fun ExpressiveFlatSeekBar(
    positionFlow: StateFlow<Long>,
    durationMs: Long,
    qualityBadge: String,
    onSeekTo: (Long) -> Unit
) {
    val tokens = LocalShadeTokens.current
    val positionMs by positionFlow.collectAsStateWithLifecycle()
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubValue by remember { mutableFloatStateOf(0f) }

    val dur = durationMs.coerceAtLeast(1L)
    val displayProgress = if (isScrubbing) scrubValue else (positionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
    val trackBg = if (tokens.isDark) Color.White.copy(alpha = 0.18f) else tokens.hairlineStrong

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                .testTag("now_playing_seekbar")
                .pointerInput(dur) {
                    detectTapGestures { offset ->
                        val ratio = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        onSeekTo((ratio * dur).toLong())
                    }
                }
                .pointerInput(dur) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            isScrubbing = true
                            scrubValue = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            onSeekTo((scrubValue * dur).toLong())
                            isScrubbing = false
                        },
                        onDragCancel = {
                            isScrubbing = false
                        },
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
                    .height(6.dp)
            ) {
                val r = size.height / 2f
                drawRoundRect(
                    color = trackBg,
                    topLeft = Offset.Zero,
                    size = size,
                    cornerRadius = CornerRadius(r, r)
                )
                val activeWidth = (size.width * displayProgress).coerceIn(size.height, size.width)
                drawRoundRect(
                    color = tokens.accent,
                    topLeft = Offset.Zero,
                    size = Size(activeWidth, size.height),
                    cornerRadius = CornerRadius(r, r)
                )
                val thumbR = 6.dp.toPx()
                val cx = activeWidth.coerceIn(thumbR, (size.width - thumbR).coerceAtLeast(thumbR))
                drawCircle(
                    color = tokens.accent.copy(alpha = 0.30f),
                    radius = thumbR * 1.75f,
                    center = Offset(cx, size.height / 2f)
                )
                drawCircle(
                    color = if (tokens.isDark) Color.White else tokens.accent,
                    radius = thumbR,
                    center = Offset(cx, size.height / 2f)
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatTimeMs(if (isScrubbing) (scrubValue * dur).toLong() else positionMs),
                style = MaterialTheme.typography.labelMedium,
                color = tokens.fgSecondary
            )

            Text(
                text = formatTimeMs(durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = tokens.fgSecondary
            )
        }
    }
}

@Composable
private fun ExpressiveHeroTransportRow(
    playback: PlaybackUiState,
    onToggleShuffle: () -> Unit,
    onSkipPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onCycleRepeat: () -> Unit
) {
    val tokens = LocalShadeTokens.current
    val btnFill = if (tokens.isDark) Color.White.copy(alpha = 0.09f) else tokens.bgOverlay
    val btnBorder = if (tokens.isDark) Color.White.copy(alpha = 0.14f) else tokens.hairlineDefault

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        IconButton(
            onClick = onToggleShuffle,
            modifier = Modifier.size(40.dp).testTag("np_shuffle_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.Shuffle,
                contentDescription = stringResource(R.string.cd_shuffle),
                tint = if (playback.shuffleEnabled) tokens.accent else tokens.fgSecondary,
                modifier = Modifier.size(21.dp)
            )
        }

        // Glass squircle Previous button
        Surface(
            modifier = Modifier
                .size(width = 64.dp, height = 60.dp)
                .clip(SquircleShape(20.dp))
                .clickable(onClick = onSkipPrevious)
                .testTag("np_prev_button"),
            shape = SquircleShape(20.dp),
            color = btnFill,
            border = BorderStroke(1.dp, btnBorder)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = stringResource(R.string.cd_previous),
                    tint = tokens.fgPrimary,
                    modifier = Modifier.size(28.dp)
                )
            }
        }

        // Accent-synced scalloped Play/Pause button (outer shape slowly rotates while playing)
        RotatingScallopedPlayButton(
            isPlaying = playback.isPlaying,
            isLoading = playback.isBuffering || playback.isResolving,
            containerColor = tokens.accent,
            contentColor = tokens.onAccent,
            buttonSize = 76.dp,
            iconSize = 36.dp,
            spinnerSize = 26.dp,
            spinnerStrokeWidth = 2.8.dp,
            onClick = onTogglePlayPause,
            modifier = Modifier.testTag("np_play_pause_button")
        )

        // Glass squircle Next button
        Surface(
            modifier = Modifier
                .size(width = 64.dp, height = 60.dp)
                .clip(SquircleShape(20.dp))
                .clickable(onClick = onSkipNext)
                .testTag("np_next_button"),
            shape = SquircleShape(20.dp),
            color = btnFill,
            border = BorderStroke(1.dp, btnBorder)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = stringResource(R.string.cd_next),
                    tint = tokens.fgPrimary,
                    modifier = Modifier.size(28.dp)
                )
            }
        }

        IconButton(
            onClick = onCycleRepeat,
            modifier = Modifier.size(40.dp).testTag("np_repeat_button")
        ) {
            val icon = if (playback.repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat
            Icon(
                imageVector = icon,
                contentDescription = stringResource(R.string.cd_repeat),
                tint = if (playback.repeatMode != RepeatMode.OFF) tokens.accent else tokens.fgSecondary,
                modifier = Modifier.size(21.dp)
            )
        }
    }
}

@Composable
private fun NowPlayingUtilityStrip(
    track: Track,
    playback: PlaybackUiState,
    settings: UserSettings,
    stepSyncState: StepSyncUiState,
    onToggleStepSync: () -> Unit,
    arriveSessionState: ArriveSessionUiState,
    onOpenArrive: () -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onDislikeTrack: (Track) -> Unit,
    onSetSleepTimer: (Int) -> Unit,
    onOpenEqualizer: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showSleepMenu by remember { mutableStateOf(false) }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            UtilityGlassPill(
                icon = Icons.Rounded.Flag,
                label = "Arrive",
                active = arriveSessionState.isActive,
                onClick = onOpenArrive
            )

            if (stepSyncState.isSensorAvailable) {
                UtilityGlassPill(
                    icon = Icons.AutoMirrored.Rounded.DirectionsWalk,
                    label = "Step Sync",
                    active = stepSyncState.isEnabled,
                    onClick = onToggleStepSync
                )
            }

            UtilityGlassPill(
                icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                label = "Playlist",
                active = false,
                onClick = { onAddToPlaylist(track) }
            )

            Box {
                val sleepLabel = when {
                    playback.smartSleepFinishingLastSong -> "Finishing..."
                    playback.smartSleepActive && playback.sleepTimerRemainingSec > 0 ->
                        SmartSleepRules.formatRemaining(playback.sleepTimerRemainingSec)
                    else -> "Sleep"
                }
                UtilityGlassPill(
                    icon = Icons.Rounded.Bedtime,
                    label = sleepLabel,
                    active = playback.smartSleepActive,
                    onClick = { showSleepMenu = true }
                )
                if (showSleepMenu) {
                    SmartSleepSheet(
                        playback = playback,
                        defaultMinutes = settings.smartSleepLastMinutes,
                        onStartOrUpdate = { min -> onSetSleepTimer(min) },
                        onTurnOff = { onSetSleepTimer(0) },
                        onDismiss = { showSleepMenu = false }
                    )
                }
            }
        }
    }
}

@Composable
private fun UtilityGlassPill(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val tokens = LocalShadeTokens.current
    val fill = when {
        active -> tokens.accent.copy(alpha = 0.22f)
        tokens.isDark -> Color.White.copy(alpha = 0.08f)
        else -> tokens.bgOverlay
    }
    val border = when {
        active -> tokens.accent.copy(alpha = 0.45f)
        tokens.isDark -> Color.White.copy(alpha = 0.13f)
        else -> tokens.hairlineDefault
    }
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        modifier = Modifier
            .height(34.dp)
            .tactilePressScale(interactionSource)
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        shape = CircleShape,
        color = fill,
        border = BorderStroke(1.dp, border)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) tokens.accent else tokens.fgPrimary.copy(alpha = 0.90f),
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp),
                color = if (active) tokens.accent else tokens.fgPrimary.copy(alpha = 0.88f),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ImmersiveSyncedLyricsPane(
    lyricsState: LyricsUiState,
    positionFlow: StateFlow<Long>,
    durationMs: Long,
    offsetMs: Int,
    onSeekTo: (Long) -> Unit,
    onNudgeOffset: (Int) -> Unit,
    onResetOffset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    val listState = rememberLazyListState()
    val chipFill = if (tokens.isDark) Color.White.copy(alpha = 0.10f) else tokens.bgElevated
    val chipActiveFill = if (tokens.isDark) Color.White.copy(alpha = 0.22f) else tokens.accent.copy(alpha = 0.16f)

    Box(modifier = modifier) {
        when {
            lyricsState.isLoading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(color = tokens.accent)
                        Text("Fetching synced lyrics...", style = MaterialTheme.typography.bodySmall, color = tokens.fgSecondary)
                    }
                }
            }
            lyricsState.lyrics?.instrumental == true -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Lyrics, contentDescription = null, tint = tokens.accent, modifier = Modifier.size(36.dp))
                        Text("Instrumental Track", style = MaterialTheme.typography.titleMedium, color = tokens.fgPrimary)
                        Text("Sit back and enjoy the sound.", style = MaterialTheme.typography.bodySmall, color = tokens.fgSecondary)
                    }
                }
            }
            lyricsState.lyrics == null || lyricsState.lyrics.lines.isEmpty() -> {
                Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Lyrics, contentDescription = null, tint = tokens.fgTertiary, modifier = Modifier.size(36.dp))
                        Text("No Synced Lyrics Found", style = MaterialTheme.typography.titleMedium, color = tokens.fgPrimary)
                        Text(
                            "Lyrics are sourced live from LRCLIB for music tracks.",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.fgSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
            else -> {
                val lyrics = lyricsState.lyrics
                val positionMs by positionFlow.collectAsStateWithLifecycle()
                val effectivePos = (positionMs + offsetMs).coerceAtLeast(0L)
                var highlightActiveLine by rememberSaveable { mutableStateOf(true) }
                var showRomanized by rememberSaveable { mutableStateOf(true) }
                val hasAnyNonLatin = remember(lyrics) {
                    lyrics.lines.any { LyricsRomanizer.hasNonLatinScript(it.text) }
                }
                val activeIndex = remember(effectivePos, durationMs, lyrics) {
                    if (lyrics.lines.isEmpty()) {
                        -1
                    } else if (lyrics.synced) {
                        val idx = lyrics.lines.indexOfLast { it.timeMs <= effectivePos }
                        // Before the first timestamp (intro), highlight line 0 once within 1.5s of it
                        if (idx < 0 && lyrics.lines.first().timeMs <= effectivePos + 1_500L) 0 else idx
                    } else if (durationMs > 0L) {
                        // Plain-lyrics fallback: estimate active line smoothly across the vocal window (6%..94%)
                        val introMs = (durationMs * 0.06).toLong()
                        val outroMs = (durationMs * 0.94).toLong()
                        val vocalSpan = (outroMs - introMs).coerceAtLeast(1L)
                        val progress = ((effectivePos - introMs).toFloat() / vocalSpan.toFloat()).coerceIn(0f, 0.9999f)
                        (progress * lyrics.lines.size).toInt().coerceIn(0, lyrics.lines.lastIndex)
                    } else {
                        0
                    }
                }

                LaunchedEffect(activeIndex) {
                    if (activeIndex >= 0) {
                        listState.animateScrollToItem((activeIndex - 2).coerceAtLeast(0))
                    }
                }

                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // Toggleable Highlight & Zoom option for both synced and plain lyrics
                            Surface(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { highlightActiveLine = !highlightActiveLine }
                                    .testTag("lyrics_highlight_toggle"),
                                shape = CircleShape,
                                color = if (highlightActiveLine) chipActiveFill else chipFill
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = "Toggle active lyric highlight",
                                        tint = if (highlightActiveLine) {
                                            if (tokens.isDark) Color.White else tokens.accent
                                        } else {
                                            tokens.fgSecondary
                                        },
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = if (highlightActiveLine) "Highlight On" else "Highlight Off",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (highlightActiveLine) {
                                            if (tokens.isDark) Color.White else tokens.accent
                                        } else {
                                            tokens.fgSecondary
                                        }
                                    )
                                }
                            }

                            if (hasAnyNonLatin) {
                                Surface(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { showRomanized = !showRomanized }
                                        .testTag("lyrics_romanize_toggle"),
                                    shape = CircleShape,
                                    color = if (showRomanized) chipActiveFill else chipFill
                                ) {
                                    Text(
                                        text = if (showRomanized) "Aa On" else "Aa Off",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (showRomanized) {
                                            if (tokens.isDark) Color.White else tokens.accent
                                        } else {
                                            tokens.fgSecondary
                                        },
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }

                        if (lyrics.synced) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "-0.25s",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.fgSecondary,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(chipFill)
                                        .clickable { onNudgeOffset(-250) }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                                Text(
                                    text = if (offsetMs == 0) "Sync" else "${offsetMs}ms",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.fgPrimary,
                                    modifier = Modifier
                                        .clickable { onResetOffset() }
                                        .padding(horizontal = 4.dp)
                                )
                                Text(
                                    text = "+0.25s",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.fgSecondary,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(chipFill)
                                        .clickable { onNudgeOffset(250) }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 22.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        itemsIndexed(
                            items = lyrics.lines,
                            key = { idx, line -> "${idx}_${line.timeMs}" },
                            contentType = { _, _ -> "lyric_line" }
                        ) { idx, line ->
                            val isActive = idx == activeIndex
                            val isNext = idx == activeIndex + 1
                            SyncedLyricLineItem(
                                text = line.text,
                                isActive = isActive,
                                isNext = isNext,
                                highlightEnabled = highlightActiveLine,
                                showRomanized = showRomanized,
                                clickable = lyrics.synced && line.timeMs >= 0,
                                onClick = { onSeekTo(line.timeMs) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SyncedLyricLineItem(
    text: String,
    isActive: Boolean,
    isNext: Boolean,
    highlightEnabled: Boolean,
    showRomanized: Boolean,
    clickable: Boolean,
    onClick: () -> Unit
) {
    val tokens = LocalShadeTokens.current
    val baseInk = tokens.fgPrimary
    val activeHighlighted = isActive && highlightEnabled
    val romanizedTokens: List<RomanizedToken>? = remember(text, showRomanized) {
        if (!showRomanized || !LyricsRomanizer.hasNonLatinScript(text)) {
            null
        } else {
            LyricsRomanizer.romanizeLine(text).takeIf { tokens -> tokens.any { it.romanized != null } }
        }
    }

    // Smooth Apple Music / Spotify style spring text scale while this line is being sung
    val lineScale by animateFloatAsState(
        targetValue = if (activeHighlighted) 1.12f else 1.0f,
        animationSpec = spring(
            dampingRatio = 0.78f,
            stiffness = 340f
        ),
        label = "lyricScale"
    )

    val textAlpha by animateFloatAsState(
        targetValue = when {
            activeHighlighted -> 1.0f
            !highlightEnabled && isActive -> 0.95f
            !highlightEnabled -> 0.72f
            isNext -> if (tokens.isDark) 0.45f else 0.56f
            else -> if (tokens.isDark) 0.28f else 0.40f
        },
        animationSpec = tween(durationMillis = 260),
        label = "lyricAlpha"
    )

    val verticalPad by animateDpAsState(
        targetValue = if (activeHighlighted) 8.dp else 3.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "lyricPadV"
    )

    val activeGlow = if (activeHighlighted && tokens.isDark) {
        Shadow(
            color = Color.White.copy(alpha = 0.32f),
            offset = Offset.Zero,
            blurRadius = 14f
        )
    } else {
        null
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = clickable, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = verticalPad)
    ) {
        if (romanizedTokens == null) {
            Text(
                text = text,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 21.sp,
                    lineHeight = 29.sp,
                    fontWeight = if (activeHighlighted) FontWeight.Bold else FontWeight.SemiBold,
                    shadow = activeGlow
                ),
                color = baseInk.copy(alpha = textAlpha),
                modifier = Modifier
                    .fillMaxWidth(0.89f)
                    .graphicsLayer {
                        scaleX = lineScale
                        scaleY = lineScale
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    }
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth(0.89f)
                    .graphicsLayer {
                        scaleX = lineScale
                        scaleY = lineScale
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    }
            ) {
                romanizedTokens.forEach { token ->
                    Column(horizontalAlignment = Alignment.Start) {
                        Text(
                            text = token.text,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontSize = 20.sp,
                                lineHeight = 25.sp,
                                fontWeight = if (activeHighlighted) FontWeight.Bold else FontWeight.SemiBold,
                                shadow = activeGlow
                            ),
                            color = baseInk.copy(alpha = textAlpha)
                        )
                        if (token.romanized != null) {
                            Text(
                                text = token.romanized,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = 12.sp,
                                    lineHeight = 14.sp,
                                    fontWeight = if (activeHighlighted) FontWeight.SemiBold else FontWeight.Normal,
                                    shadow = if (activeHighlighted && tokens.isDark) {
                                        Shadow(
                                            color = Color.White.copy(alpha = 0.22f),
                                            offset = Offset.Zero,
                                            blurRadius = 10f
                                        )
                                    } else {
                                        null
                                    }
                                ),
                                color = baseInk.copy(alpha = (textAlpha * 0.78f).coerceIn(0f, 1f))
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QueuePane(
    playback: PlaybackUiState,
    onJumpTo: (Int) -> Unit,
    onRemoveAt: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    Surface(
        modifier = modifier.fillMaxSize(),
        shape = SquircleShape(24.dp),
        color = Color.Black.copy(alpha = 0.36f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null, tint = tokens.accent, modifier = Modifier.size(20.dp))
                    Text("Up Next", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = Color.White)
                }
                Text("${playback.queue.size} tracks", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.65f))
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(playback.queue) { index, item ->
                    val isCurrent = index == playback.currentIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(SquircleShape(14.dp))
                            .background(if (isCurrent) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                            .clickable { onJumpTo(index) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ShadeArtwork(
                            url = item.artworkUrl,
                            title = item.title,
                            size = 44.dp,
                            cornerRadius = 10.dp,
                            source = item.source
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isCurrent) tokens.accent else Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = item.artist,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.70f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (isCurrent) {
                            PlayingBarsIndicator(isPlaying = playback.isPlaying)
                        } else {
                            IconButton(onClick = { onRemoveAt(index) }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Remove from queue",
                                    tint = Color.White.copy(alpha = 0.60f),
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


@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LivingCoverArtworkFrame(
    track: Track,
    isPlaying: Boolean,
    showLivingCover: Boolean,
    artSize: androidx.compose.ui.unit.Dp,
    cornerRadius: androidx.compose.ui.unit.Dp,
    cardFill: Color,
    cardBorder: Color,
    readAudioBandLevels: () -> AudioBandLevels,
    onAudioTapActiveChanged: (Boolean) -> Unit,
    onToggleLivingCover: (Boolean) -> Unit,
    onLivingCoverSaved: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val captureHolder = remember {
        object {
            var dna: LivingCoverDna? = null
            var palette: LivingCoverPalette? = null
            var timeSec: Float = 1.8f
            var levels: AudioBandLevels = AudioBandLevels()
        }
    }

    val artShape = SquircleShape(cornerRadius)
    Surface(
        modifier = Modifier
            .size(artSize)
            .shadow(
                elevation = 24.dp,
                shape = artShape,
                ambientColor = Color.Black.copy(alpha = 0.22f),
                spotColor = Color.Black.copy(alpha = 0.22f)
            )
            .clip(artShape)
            .combinedClickable(
                onClick = { onToggleLivingCover(!showLivingCover) },
                onLongClick = {
                    if (showLivingCover) {
                        val dna = captureHolder.dna ?: LivingCoverDna.fromTrackId(track.id)
                        val pal = captureHolder.palette ?: return@combinedClickable
                        val t = captureHolder.timeSec
                        val lv = captureHolder.levels
                        scope.launch {
                            val ok = saveLivingCoverFrameToGallery(
                                context = context,
                                trackTitle = track.title,
                                dna = dna,
                                palette = pal,
                                timeSec = t,
                                levels = lv
                            )
                            onLivingCoverSaved(ok)
                        }
                    }
                }
            ),
        shape = artShape,
        color = cardFill,
        border = BorderStroke(1.dp, cardBorder),
        shadowElevation = 0.dp
    ) {
        Crossfade(
            targetState = showLivingCover,
            animationSpec = tween(420),
            label = "living_cover_toggle"
        ) { living ->
            if (living) {
                LivingCoverCanvas(
                    trackId = track.id,
                    artworkUrl = track.artworkUrl,
                    isPlaying = isPlaying,
                    readAudioBandLevels = readAudioBandLevels,
                    onAudioTapActiveChanged = onAudioTapActiveChanged,
                    onCaptureStateReady = { dna, pal, t, lv ->
                        captureHolder.dna = dna
                        captureHolder.palette = pal
                        captureHolder.timeSec = t
                        captureHolder.levels = lv
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                ShadeArtwork(
                    url = track.artworkUrl,
                    title = track.title,
                    size = artSize,
                    cornerRadius = cornerRadius,
                    source = track.source
                )
            }
        }
    }
}
