package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import com.example.ui.theme.SquircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.local.PlayOrigin
import com.example.model.Track
import com.example.ui.ShadeViewModel
import com.example.share.JellyBeatPlaylistShare
import com.example.ui.components.AddToPlaylistDialog
import com.example.ui.components.ArriveActiveControlSheet
import com.example.ui.components.ArriveSetupBottomSheet
import com.example.ui.components.HomeBottomWaveVisualizer
import com.example.ui.components.SkipMemoryLearnedSheet
import com.example.ui.components.WhyThisSongSheet
import com.example.ui.components.AppWindowClass
import com.example.ui.components.ArtistDetailSheet
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import com.example.ui.components.AvatarScrollGazeState
import com.example.ui.components.DockDestination
import com.example.ui.components.FloatingJellyAvatar
import com.example.ui.components.JellyAvatarStage
import com.example.ui.components.ImportJellyBeatPlaylistSheet
import com.example.ui.components.ImportPlaylistSheet
import com.example.ui.components.ShareJellyBeatPlaylistSheet
import com.example.ui.components.JellyBeatBottomDock
import com.example.ui.components.LargeScreenShell
import com.example.ui.components.LocalLargeScreenForestPalette
import com.example.ui.components.LiquidGlassFrostedSheet
import com.example.ui.components.ListenIdentifySheet
import com.example.ui.components.ListenTogetherSheet
import com.example.ui.components.LocalLiquidGlassBackdrop
import com.example.ui.components.MiniPlayerBar
import com.example.ui.components.TrackOptionsSheet
import com.example.ui.components.liquidGlassBackdropSource
import com.example.ui.components.rememberForestGlassPalette
import com.example.ui.components.rememberLiquidGlassBackdropState
import com.example.ui.screens.ArtistOnboardingScreen
import com.example.ui.screens.DiscoverScreen
import com.example.ui.screens.EqualizerScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LargeScreenHomeContent
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.MascotSplashAndOnboardingScreen
import com.example.ui.screens.NowPlayingScreen
import com.example.ui.screens.QueueManagementPane
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StatsScreen
import com.example.ui.theme.AccentGradientBackdrop
import com.example.ui.theme.AppIconManager
import com.example.ui.theme.LocalShadeTokens
import com.example.ui.theme.ShadeThemePreset
import com.example.ui.theme.ShadeTubeTheme
import com.example.update.AppUpdateManager
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

const val ROUTE_HOME = "home"
const val ROUTE_DISCOVER = "discover"
const val ROUTE_SEARCH = "search"
const val ROUTE_LIBRARY = "library"
const val ROUTE_SETTINGS = "settings"
const val ROUTE_EQUALIZER = "equalizer"
const val ROUTE_STATS = "stats"

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_OPEN_PLAYLIST_PICKER = "extra_open_playlist_picker"
    }

    private val openSettingsNonce = mutableIntStateOf(0)
    private val openPlaylistPickerNonce = mutableIntStateOf(0)
    private val sharedImportUrlState = mutableStateOf<String?>(null)
    private val sharedOfflineResultState = mutableStateOf<JellyBeatPlaylistShare.DecodeResult?>(null)
    private var appViewModel: ShadeViewModel? = null

    private fun handleShareIntent(intent: Intent?) {
        val act = intent?.action ?: return
        val mime = intent.type.orEmpty()
        val dataUri = intent.data
            ?: @Suppress("DEPRECATION") intent.getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM)

        // Incoming Android App Link: https://<LINK_DOMAIN>/p?id=<id>#k=<key> OR /p#<payload>
        if (act == Intent.ACTION_VIEW && dataUri != null &&
            dataUri.scheme.equals("https", ignoreCase = true) &&
            dataUri.path == JellyBeatPlaylistShare.LINK_PATH
        ) {
            val urlStr = dataUri.toString()
            if (com.example.share.EncryptedShortLinkShare.isShortLink(urlStr)) {
                lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                    val res = com.example.share.EncryptedShortLinkShare.fetchAndDecodeShortLink(urlStr)
                    sharedOfflineResultState.value = res
                }
            } else {
                sharedOfflineResultState.value = JellyBeatPlaylistShare.decodeShareLink(urlStr)
            }
            return
        }

        val isJellyBeatFile = mime == JellyBeatPlaylistShare.MIME_TYPE ||
            dataUri?.lastPathSegment?.endsWith(".${JellyBeatPlaylistShare.FILE_EXTENSION}", ignoreCase = true) == true ||
            dataUri?.toString()?.contains(".${JellyBeatPlaylistShare.FILE_EXTENSION}", ignoreCase = true) == true

        if ((act == Intent.ACTION_VIEW || act == Intent.ACTION_SEND) && isJellyBeatFile && dataUri != null) {
            lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                val res = runCatching {
                    contentResolver.openInputStream(dataUri)?.use { stream ->
                        JellyBeatPlaylistShare.decodeFromInputStream(stream)
                    } ?: JellyBeatPlaylistShare.DecodeResult.Error("Could not open playlist file.")
                }.getOrElse {
                    JellyBeatPlaylistShare.DecodeResult.Error("Invalid or corrupted .jellybeat file.")
                }
                sharedOfflineResultState.value = res
            }
            return
        }

        if (act == Intent.ACTION_SEND && mime == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
            if (!sharedText.isNullOrBlank()) {
                if (com.example.share.EncryptedShortLinkShare.isShortLink(sharedText)) {
                    lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                        val res = com.example.share.EncryptedShortLinkShare.fetchAndDecodeShortLink(sharedText)
                        sharedOfflineResultState.value = res
                    }
                } else if (sharedText.contains(JellyBeatPlaylistShare.CODE_PREFIX) || sharedText.contains("/p#")) {
                    sharedOfflineResultState.value = JellyBeatPlaylistShare.decodeShareCode(sharedText)
                } else {
                    sharedImportUrlState.value = sharedText
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (intent?.getBooleanExtra(AppUpdateManager.EXTRA_OPEN_SETTINGS, false) == true) {
            openSettingsNonce.intValue++
        }
        if (intent?.getBooleanExtra(EXTRA_OPEN_PLAYLIST_PICKER, false) == true) {
            openPlaylistPickerNonce.intValue++
        }
        handleShareIntent(intent)
        setContent {
            val viewModel: ShadeViewModel = viewModel()
            appViewModel = viewModel
            ShadeTubeApp(
                viewModel = viewModel,
                openSettingsNonce = openSettingsNonce.intValue,
                openPlaylistPickerNonce = openPlaylistPickerNonce.intValue,
                sharedImportUrl = sharedImportUrlState.value,
                sharedOfflineResult = sharedOfflineResultState.value,
                onConsumeSharedOfflineResult = { sharedOfflineResultState.value = null },
                onConsumeSharedImportUrl = { sharedImportUrlState.value = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(AppUpdateManager.EXTRA_OPEN_SETTINGS, false)) {
            openSettingsNonce.intValue++
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_PLAYLIST_PICKER, false)) {
            openPlaylistPickerNonce.intValue++
        }
        handleShareIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        appViewModel?.retryInstallIfPermissionGranted()
        appViewModel?.refreshHomeIfNeeded()
        appViewModel?.onAppForegrounded()
    }

    override fun onStop() {
        super.onStop()
        appViewModel?.onAppBackgrounded()
    }
}

@Composable
fun ShadeTubeApp(
    viewModel: ShadeViewModel,
    openSettingsNonce: Int = 0,
    openPlaylistPickerNonce: Int = 0,
    sharedImportUrl: String? = null,
    sharedOfflineResult: JellyBeatPlaylistShare.DecodeResult? = null,
    onConsumeSharedOfflineResult: () -> Unit = {},
    onConsumeSharedImportUrl: () -> Unit = {}
) {
    // Only root-essential flows are collected here; heavy per-screen flows are scoped inside each NavHost route
    // so typing in Search, loading Home, or updating Stats never recomposes the root shell, dock, or mini-player.
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val listenTogetherState by viewModel.listenTogether.collectAsStateWithLifecycle()
    val stepSyncState by viewModel.stepSyncState.collectAsStateWithLifecycle()
    val arriveSessionState by viewModel.arriveSessionState.collectAsStateWithLifecycle()
    val arrivePreviewState by viewModel.arrivePreviewState.collectAsStateWithLifecycle()
    val queueState by viewModel.queueState.collectAsStateWithLifecycle()
    val pendingPlaylistTrack by viewModel.pendingPlaylistPickerTrack.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val likedTrackIds by viewModel.likedTrackIds.collectAsStateWithLifecycle()
    val trackMetadata by viewModel.trackMetadata.collectAsStateWithLifecycle()
    val downloadedTrackIds by viewModel.downloadedTrackIds.collectAsStateWithLifecycle()
    val activeDownloads by viewModel.activeDownloads.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val onboardingResolved by viewModel.onboardingResolved.collectAsStateWithLifecycle()
    val showNameOnboarding by viewModel.showNameOnboarding.collectAsStateWithLifecycle()
    val showArtistOnboarding by viewModel.showArtistOnboarding.collectAsStateWithLifecycle()

    ShadeTubeTheme(
        themePreset = settings.themePreset,
        accentPreset = settings.accentPreset
    ) {
        val tokens = LocalShadeTokens.current
        val rootContext = LocalContext.current
        val initialIconPreset = remember(rootContext) { AppIconManager.getActiveIcon(rootContext) }
        val splashIconPreset = if (onboardingResolved) settings.appIconPreset else initialIconPreset

        var mainShellWarmReady by rememberSaveable { mutableStateOf(false) }
        var splashMinTimeElapsed by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            if (!mainShellWarmReady) {
                // Let the first splash frame render immediately, then warm Home underneath
                delay(220L)
                mainShellWarmReady = true
            }
            if (!splashMinTimeElapsed) {
                delay(530L)
                splashMinTimeElapsed = true
            }
        }

        val isSplashPhase = !onboardingResolved || !splashMinTimeElapsed
        var onboardingSlotCenter by remember { mutableStateOf<Offset?>(null) }
        var artistSlotCenter by remember { mutableStateOf<Offset?>(null) }
        var showNowPlaying by rememberSaveable { mutableStateOf(false) }
        val avatarScrollGazeState = remember { AvatarScrollGazeState() }

        val showMainShell = onboardingResolved && !showNameOnboarding && !showArtistOnboarding && mainShellWarmReady
        val avatarStage = when {
            isSplashPhase -> JellyAvatarStage.SPLASH
            showNameOnboarding -> JellyAvatarStage.NAME_ONBOARDING
            showArtistOnboarding -> JellyAvatarStage.ARTIST_ONBOARDING
            showNowPlaying && playback.currentTrack != null -> JellyAvatarStage.HIDDEN
            else -> JellyAvatarStage.COMPANION
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(avatarScrollGazeState) {
                    val slop = viewConfiguration.touchSlop * 0.55f
                    awaitPointerEventScope {
                        var downPos: Offset? = null
                        var trackingScroll = false
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val active = event.changes.firstOrNull { it.pressed }
                            if (active == null) {
                                downPos = null
                                trackingScroll = false
                                avatarScrollGazeState.isScrolling = false
                            } else {
                                val pos = active.position
                                if (downPos == null) {
                                    downPos = pos
                                    trackingScroll = false
                                } else {
                                    if (!trackingScroll) {
                                        val dx = pos.x - downPos.x
                                        val dy = pos.y - downPos.y
                                        if (dx * dx + dy * dy > slop * slop) {
                                            trackingScroll = true
                                        }
                                    }
                                    if (trackingScroll) {
                                        avatarScrollGazeState.fingerX = pos.x
                                        avatarScrollGazeState.fingerY = pos.y
                                        avatarScrollGazeState.isScrolling = true
                                    }
                                }
                            }
                        }
                    }
                }
        ) {
            if (!isSplashPhase && !showNameOnboarding && showArtistOnboarding) {
                val artistSearchResults by viewModel.artistSearchResults.collectAsStateWithLifecycle()
                val isSearchingArtists by viewModel.isSearchingArtists.collectAsStateWithLifecycle()
                val artistAvatars by viewModel.artistAvatars.collectAsStateWithLifecycle()
                ArtistOnboardingScreen(
                    searchResults = artistSearchResults,
                    isSearching = isSearchingArtists,
                    artistAvatars = artistAvatars,
                    onSearchQueryChange = viewModel::searchArtistsForPicker,
                    onComplete = viewModel::completeArtistOnboarding,
                    onSkip = viewModel::skipArtistOnboarding,
                    useExternalAvatar = true,
                    onAvatarSlotCenterChanged = { artistSlotCenter = it }
                )
            }

            if (showMainShell) {
        val navController = rememberNavController()
        val backStackEntry by navController.currentBackStackEntryAsState()
        val navRoute = backStackEntry?.destination?.route ?: ROUTE_HOME
        val primaryRoutes = remember { listOf(ROUTE_HOME, ROUTE_DISCOVER, ROUTE_SEARCH, ROUTE_LIBRARY) }
        val pagerState = rememberPagerState(initialPage = 0, pageCount = { primaryRoutes.size })
        val pagerScope = rememberCoroutineScope()
        val dockScrubFlow = remember { MutableStateFlow<Float?>(null) }
        var isDockScrubbing by remember { mutableStateOf(false) }
        var pagerAnimJob by remember { mutableStateOf<Job?>(null) }
        // Persistent spring driver so Home (0) and Library (2) get the exact same overshoot
        // bounce as Search (1) instead of being hard-clamped flat at pager edges.
        val pagerSpringDriver = remember { Animatable(0f) }
        var pagerEdgeOvershootFraction by remember { mutableStateOf(0f) }

        val showPrimaryNav = navRoute == ROUTE_HOME
        val currentRoute = if (showPrimaryNav) primaryRoutes[pagerState.currentPage] else navRoute

        // Conflated 1-to-1 horizontal page scrubbing driven by sliding on the Liquid Glass dock
        LaunchedEffect(Unit) {
            dockScrubFlow.collectLatest { fraction ->
                if (fraction != null) {
                    pagerEdgeOvershootFraction = 0f
                    val clamped = fraction.coerceIn(0f, (primaryRoutes.size - 1).toFloat())
                    val page = clamped.roundToInt().coerceIn(0, primaryRoutes.lastIndex)
                    val offset = (clamped - page).coerceIn(-0.5f, 0.5f)
                    pagerState.scrollToPage(page, offset)
                }
            }
        }

        var showMiniQueueSheet by rememberSaveable { mutableStateOf(false) }
        var showListenIdentifySheet by remember { mutableStateOf(false) }
        var showListenTogetherSheet by remember { mutableStateOf(false) }
        var showArriveSetupSheet by remember { mutableStateOf(false) }
        var showArriveControlSheet by remember { mutableStateOf(false) }
        var whyThisSongTrack by remember { mutableStateOf<Track?>(null) }
        var showSkipMemoryLearnedSheet by remember { mutableStateOf(false) }
        var showImportPlaylistSheet by remember { mutableStateOf(false) }
        var showOfflineImportSheet by remember { mutableStateOf(false) }
        var createPlaylistTriggerNonce by remember { mutableStateOf(0) }
        var pendingOfflinePayload by remember { mutableStateOf<JellyBeatPlaylistShare.SharedPlaylistPayload?>(null) }
        var pendingOfflineError by remember { mutableStateOf<String?>(null) }
        var pendingImportUrl by remember { mutableStateOf<String?>(null) }

        LaunchedEffect(sharedImportUrl) {
            if (!sharedImportUrl.isNullOrBlank()) {
                pendingImportUrl = sharedImportUrl
                showImportPlaylistSheet = true
                onConsumeSharedImportUrl()
            }
        }

        LaunchedEffect(sharedOfflineResult) {
            when (sharedOfflineResult) {
                is JellyBeatPlaylistShare.DecodeResult.Success -> {
                    pendingOfflinePayload = sharedOfflineResult.payload
                    pendingOfflineError = null
                    showOfflineImportSheet = true
                    onConsumeSharedOfflineResult()
                }
                is JellyBeatPlaylistShare.DecodeResult.PartReceived -> {
                    pendingOfflinePayload = null
                    pendingOfflineError = "Received part ${sharedOfflineResult.partIndex}/${sharedOfflineResult.totalParts}. Open Import to paste the remaining part(s)."
                    showOfflineImportSheet = true
                    onConsumeSharedOfflineResult()
                }
                is JellyBeatPlaylistShare.DecodeResult.Error -> {
                    pendingOfflinePayload = null
                    pendingOfflineError = sharedOfflineResult.message
                    showOfflineImportSheet = true
                    onConsumeSharedOfflineResult()
                }
                null -> Unit
            }
        }
        var libraryTab by rememberSaveable { mutableIntStateOf(0) }
        var optionsTrack by remember { mutableStateOf<Track?>(null) }
        var playlistPickerTrack by remember { mutableStateOf<Track?>(null) }

        val context = LocalContext.current
        var notificationPermissionRequested by rememberSaveable { mutableStateOf(false) }
        val notificationPermissionLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) {
                viewModel.onNotificationPermissionGranted()
            }
        }

        LaunchedEffect(playback.currentTrack?.id, updateState.availableUpdate?.versionCode) {
            if ((playback.currentTrack != null || updateState.availableUpdate != null) &&
                !notificationPermissionRequested &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
            ) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) {
                    notificationPermissionRequested = true
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }

        LaunchedEffect(openSettingsNonce) {
            if (openSettingsNonce > 0) {
                showNowPlaying = false
                navController.navigate(ROUTE_SETTINGS) {
                    popUpTo(navController.graph.findStartDestination().id) {
                        saveState = true
                    }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        }

        LaunchedEffect(openPlaylistPickerNonce, pendingPlaylistTrack) {
            val targetTrack = pendingPlaylistTrack
                ?: if (openPlaylistPickerNonce > 0) playback.currentTrack else null
            if (targetTrack != null) {
                showNowPlaying = true
                playlistPickerTrack = targetTrack
                viewModel.clearPendingPlaylistPicker()
            }
        }

        LaunchedEffect(currentRoute) {
            if (currentRoute == ROUTE_HOME) {
                viewModel.refreshHomeIfNeeded()
            } else if (currentRoute == ROUTE_DISCOVER) {
                viewModel.loadDiscoverIfNeeded()
            }
        }

        val destinations = remember {
            listOf(
                DockDestination(ROUTE_HOME, R.string.nav_home, Icons.Rounded.Home, Icons.Outlined.Home),
                DockDestination(ROUTE_DISCOVER, R.string.nav_discover, Icons.Rounded.Explore, Icons.Outlined.Explore),
                DockDestination(ROUTE_SEARCH, R.string.nav_search, Icons.Rounded.Search, Icons.Outlined.Search),
                DockDestination(ROUTE_LIBRARY, R.string.nav_library, Icons.Rounded.LibraryMusic, Icons.Outlined.LibraryMusic)
            )
        }

        val pageSpringSpec = remember {
            spring<Float>(
                dampingRatio = 0.68f,
                stiffness = 260f
            )
        }

        val navigateTopLevel: (String) -> Unit = remember(navController, pagerState, pagerScope, pageSpringSpec) {
            { route ->
                val targetPage = primaryRoutes.indexOf(route)
                if (targetPage >= 0) {
                    isDockScrubbing = false
                    dockScrubFlow.value = null
                    if (navController.currentDestination?.route != ROUTE_HOME) {
                        navController.popBackStack(ROUTE_HOME, inclusive = false)
                    }
                    val currentPos = (pagerState.currentPage + pagerState.currentPageOffsetFraction) +
                        pagerEdgeOvershootFraction
                    val maxPageF = primaryRoutes.lastIndex.toFloat()
                    pagerAnimJob?.cancel()
                    pagerAnimJob = pagerScope.launch {
                        try {
                            pagerSpringDriver.snapTo(currentPos)
                            pagerSpringDriver.animateTo(
                                targetValue = targetPage.toFloat(),
                                animationSpec = pageSpringSpec
                            ) {
                                val v = value
                                val clamped = v.coerceIn(0f, maxPageF)
                                pagerEdgeOvershootFraction = v - clamped
                                val page = clamped.roundToInt().coerceIn(0, primaryRoutes.lastIndex)
                                val offset = (clamped - page).coerceIn(-0.5f, 0.5f)
                                pagerScope.launch {
                                    pagerState.scrollToPage(page, offset)
                                }
                            }
                        } finally {
                            pagerEdgeOvershootFraction = 0f
                        }
                    }
                } else if (navController.currentDestination?.route != route) {
                    navController.navigate(route) {
                        popUpTo(navController.graph.findStartDestination().id) {
                            saveState = true
                        }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            }
        }

        BackHandler(enabled = showPrimaryNav && pagerState.currentPage != 0 && !showNowPlaying) {
            navigateTopLevel(ROUTE_HOME)
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val windowClass = AppWindowClass.fromWidth(maxWidth)
            val useRail = windowClass.isLargeScreen
            val dockBackdropState = rememberLiquidGlassBackdropState()

            // Single fixed viewport-level accent-synced gradient shared across all screens
            AccentGradientBackdrop(palette = tokens.accentBackground)

            val mainNavHost: @Composable () -> Unit = {
                NavHost(
                    navController = navController,
                    startDestination = ROUTE_HOME,
                    enterTransition = {
                        fadeIn(animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing))
                    },
                    exitTransition = {
                        fadeOut(animationSpec = tween(durationMillis = 110, easing = FastOutSlowInEasing))
                    },
                    popEnterTransition = {
                        fadeIn(animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing))
                    },
                    popExitTransition = {
                        fadeOut(animationSpec = tween(durationMillis = 110, easing = FastOutSlowInEasing))
                    }
                ) {
                    composable(ROUTE_HOME) {
                        HorizontalPager(
                            state = pagerState,
                            beyondViewportPageCount = 1,
                            userScrollEnabled = false,
                            flingBehavior = PagerDefaults.flingBehavior(
                                state = pagerState,
                                snapAnimationSpec = pageSpringSpec
                            ),
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    // Renders elastic horizontal bounce past Home (0) and Library (2)
                                    // matching the exact spring overshoot of Search (1).
                                    translationX = -pagerEdgeOvershootFraction * size.width * 0.65f
                                }
                        ) { page ->
                            when (page) {
                                0 -> {
                                    val homeState by viewModel.homeState.collectAsStateWithLifecycle()
                                    val recentHistory by viewModel.recentHistory.collectAsStateWithLifecycle()
                                    val savedPlaylistNames = remember(playlists) {
                                        playlists.mapTo(HashSet(playlists.size)) { it.name.lowercase(Locale.ROOT) }
                                    }
                                    val artistAvatars by viewModel.artistAvatars.collectAsStateWithLifecycle()
                                    if (useRail) {
                                        val likedTracks by viewModel.likedTracks.collectAsStateWithLifecycle()
                                        val downloadedTracks by viewModel.downloadedTracks.collectAsStateWithLifecycle()
                                        LargeScreenHomeContent(
                                            homeState = homeState,
                                            playback = playback,
                                            positionFlow = viewModel.playbackPositionMs,
                                            settings = settings,
                                            likedTracks = likedTracks,
                                            likedTrackIds = likedTrackIds,
                                            downloadedTracks = downloadedTracks,
                                            savedPlaylistNames = savedPlaylistNames,
                                            artistAvatars = artistAvatars,
                                            isListenTogetherPaired = listenTogetherState.isPaired,
                                            isListenTogetherPartnerOnline = listenTogetherState.partnerOnline,
                                            hasAppUpdate = updateState.availableUpdate != null,
                                            onOpenSearch = { navigateTopLevel(ROUTE_SEARCH) },
                                            onOpenListenTogether = { showListenTogetherSheet = true },
                                            onOpenListenIdentify = { showListenIdentifySheet = true },
                                            onOpenEqualizer = { navController.navigate(ROUTE_EQUALIZER) },
                                            onOpenSettings = { navController.navigate(ROUTE_SETTINGS) },
                                            onPlayTrack = { track, queue -> viewModel.playTrack(track, queue, PlayOrigin.HOME) },
                                            onTogglePlayPause = viewModel::togglePlayPause,
                                            onPlayArtist = viewModel::openArtistDetail,
                                            onToggleLike = viewModel::toggleLike,
                                            onSaveSuggestedPlaylist = viewModel::saveSuggestedPlaylist,
                                            onTrackMore = { optionsTrack = it }
                                        )
                                    } else {
                                        val homeRecentTracks = remember(recentHistory) {
                                            com.example.data.repository.FeedTrackFilter.filterTracks(recentHistory)
                                        }
                                        HomeScreen(
                                            homeState = homeState,
                                            playback = playback,
                                            settings = settings,
                                            recentTracks = homeRecentTracks,
                                            savedPlaylistNames = savedPlaylistNames,
                                            likedTrackIds = likedTrackIds,
                                            artistAvatars = artistAvatars,
                                            onPlayTrack = { track, queue -> viewModel.playTrack(track, queue, PlayOrigin.HOME) },
                                            onTogglePlayPause = viewModel::togglePlayPause,
                                            onPlayArtist = viewModel::openArtistDetail,
                                            onToggleLike = viewModel::toggleLike,
                                            onDislikeTrack = { track -> viewModel.dislikeTrack(track) },
                                            onPlayNextPlaylist = viewModel::playNextCollection,
                                            onAddPlaylistToQueue = viewModel::addCollectionToQueue,
                                            onSaveSuggestedPlaylist = viewModel::saveSuggestedPlaylist,
                                            onRefreshHome = { viewModel.loadHomeFeed(forceRefresh = true) },
                                            onOpenListenIdentify = { showListenIdentifySheet = true },
                                            onOpenListenTogether = { showListenTogetherSheet = true },
                                            isListenTogetherPaired = listenTogetherState.isPaired,
                                            isListenTogetherPartnerOnline = listenTogetherState.partnerOnline,
                                            onOpenEqualizer = { navController.navigate(ROUTE_EQUALIZER) },
                                            onOpenStats = { navController.navigate(ROUTE_STATS) },
                                            onOpenSettings = { navController.navigate(ROUTE_SETTINGS) },
                                            hasAppUpdate = updateState.availableUpdate != null
                                        )
                                    }
                                }

                                        1 -> {
                                            val discoverState by viewModel.discoverState.collectAsStateWithLifecycle()
                                            DiscoverScreen(
                                                discoverState = discoverState,
                                                playback = playback,
                                                likedTrackIds = likedTrackIds,
                                                downloadedTrackIds = downloadedTrackIds,
                                                activeDownloads = activeDownloads,
                                                eqEnabled = settings.eqEnabled,
                                                hasAppUpdate = updateState.availableUpdate != null,
                                                onLoadIfNeeded = { viewModel.loadDiscoverIfNeeded() },
                                                onRefresh = { viewModel.loadDiscoverIfNeeded(forceRefresh = true) },
                                                onSelectDecade = viewModel::selectDiscoverDecade,
                                                onLoadMoreSection = viewModel::loadMoreDiscoverSection,
                                                onPlayTrack = viewModel::playDiscoverTrack,
                                                onTogglePlayPause = viewModel::togglePlayPause,
                                                onSurpriseMe = viewModel::playSurpriseMe,
                                                onToggleLike = viewModel::toggleLike,
                                                onNotInterested = viewModel::markNotInterested,
                                                onTrackMore = { optionsTrack = it },
                                                onOpenListenIdentify = { showListenIdentifySheet = true },
                                                onOpenEqualizer = { navController.navigate(ROUTE_EQUALIZER) },
                                                onOpenSettings = { navController.navigate(ROUTE_SETTINGS) }
                                            )
                                        }

                                        2 -> {
                                            val searchState by viewModel.searchState.collectAsStateWithLifecycle()
                                            val recentHistory by viewModel.recentHistory.collectAsStateWithLifecycle()
                                            SearchScreen(
                                                searchState = searchState,
                                                playback = playback,
                                                likedTrackIds = likedTrackIds,
                                                recentTracks = recentHistory,
                                                downloadedTrackIds = downloadedTrackIds,
                                                activeDownloads = activeDownloads,
                                                onQueryChange = viewModel::updateSearchQuery,
                                                onSubmitSearch = viewModel::submitSearch,
                                                onPlayTrack = viewModel::playSearchSong,
                                                onToggleLike = viewModel::toggleLike,
                                                onTrackMore = { optionsTrack = it },
                                                onLoadHistory = viewModel::loadSearchHistoryIfNeeded,
                                                onSelectFilter = viewModel::selectSearchFilter,
                                                onTogglePrivateMode = viewModel::toggleSearchPrivateMode,
                                                onRemoveHistoryItem = viewModel::removeSearchHistoryItem,
                                                onClearHistory = viewModel::clearSearchHistory,
                                                onPlayArtist = viewModel::openArtistDetail,
                                                onPlayCollection = viewModel::playCollectionTrack,
                                                savedPlaylistNames = remember(playlists) {
                                                    playlists.mapTo(HashSet(playlists.size)) { it.name.lowercase(Locale.ROOT) }
                                                },
                                                onSavePlaylist = { pl ->
                                                    if (pl.tracks.isNotEmpty()) {
                                                        viewModel.saveImportedPlaylist(pl.name, "", pl.tracks)
                                                    }
                                                }
                                            )
                                        }

                                        3 -> {
                                            val likedTracks by viewModel.likedTracks.collectAsStateWithLifecycle()
                                            val downloadedTracks by viewModel.downloadedTracks.collectAsStateWithLifecycle()
                                            val downloadedTotalBytes by viewModel.downloadedTotalBytes.collectAsStateWithLifecycle()
                                            val playlistTracks by viewModel.playlistTracks.collectAsStateWithLifecycle()
                                            val localTracks by viewModel.localTracks.collectAsStateWithLifecycle()
                                            val smartDownloadReasons by viewModel.smartDownloadReasons.collectAsStateWithLifecycle()
                                            val smartPlaylistConfigs by viewModel.smartPlaylistConfigs.collectAsStateWithLifecycle()
                                            val smartArtistOptions by viewModel.smartArtistOptions.collectAsStateWithLifecycle()
                                            val artistSearchResults by viewModel.artistSearchResults.collectAsStateWithLifecycle()
                                            val isSearchingArtists by viewModel.isSearchingArtists.collectAsStateWithLifecycle()
                                            val artistAvatars by viewModel.artistAvatars.collectAsStateWithLifecycle()
                                            val smartPlaylistPreview by viewModel.smartPlaylistPreview.collectAsStateWithLifecycle()
                                            val isGeneratingSmartPreview by viewModel.isGeneratingSmartPreview.collectAsStateWithLifecycle()

                                            LibraryScreen(
                                                selectedTab = libraryTab,
                                                onSelectTab = { libraryTab = it },
                                                likedTracks = likedTracks,
                                                likedTrackIds = likedTrackIds,
                                                downloadedTracks = downloadedTracks,
                                                downloadedTrackIds = downloadedTrackIds,
                                                downloadedTotalBytes = downloadedTotalBytes,
                                                activeDownloads = activeDownloads,
                                                playlists = playlists,
                                                playlistTracks = playlistTracks,
                                                localTracks = localTracks,
                                                playback = playback,
                                                smartDownloadReasons = smartDownloadReasons,
                                                pinnedSmartTrackIds = settings.pinnedSmartTrackIds,
                                                smartDownloadsEnabled = settings.autoDownloadPlaylistEnabled,
                                                smartDownloadsCount = settings.autoDownloadPlaylistCount,
                                                eqEnabled = settings.eqEnabled,
                                                smartPlaylistConfigs = smartPlaylistConfigs,
                                                smartArtistOptions = smartArtistOptions,
                                                artistSearchResults = artistSearchResults,
                                                isSearchingArtists = isSearchingArtists,
                                                artistAvatars = artistAvatars,
                                                smartPlaylistPreview = smartPlaylistPreview,
                                                isGeneratingSmartPreview = isGeneratingSmartPreview,
                                                onOpenSmartPlaylistCreator = viewModel::loadSmartArtistPickerOptions,
                                                onSearchArtists = viewModel::searchArtistsForPicker,
                                                onGenerateSmartPreview = viewModel::generateSmartPlaylistPreview,
                                                onClearSmartPreview = viewModel::clearSmartPlaylistPreview,
                                                onSaveSmartPlaylist = viewModel::saveSmartPlaylist,
                                                onToggleSmartKeepUpdated = viewModel::toggleSmartPlaylistKeepUpdated,
                                                onToggleSmartPinTrack = viewModel::toggleSmartPlaylistPinTrack,
                                                onRefreshSmartPlaylist = viewModel::refreshSmartPlaylistNow,
                                                onPlayWeightedShuffle = viewModel::playWeightedShuffle,
                                                onPlayTrack = viewModel::playTrack,
                                                onPlayCollectionTrack = viewModel::playCollectionTrack,
                                                onTogglePlayPause = viewModel::togglePlayPause,
                                                onDislikeFromPlaylist = { track, playlistId -> viewModel.dislikeTrack(track, removeFromPlaylistId = playlistId) },
                                                onPlayNextPlaylist = viewModel::playNextCollection,
                                                onAddPlaylistToQueue = viewModel::addCollectionToQueue,
                                                onToggleLike = viewModel::toggleLike,
                                                onTrackMore = { optionsTrack = it },
                                                onCreatePlaylist = viewModel::createPlaylist,
                                                onDeletePlaylist = viewModel::deletePlaylist,
                                                onDownloadBatch = viewModel::downloadTracks,
                                                onCancelDownload = viewModel::cancelDownload,
                                                onRemoveDownload = viewModel::removeDownload,
                                                onImportLocalUris = viewModel::importLocalFiles,
                                                onRemoveLocalFile = viewModel::removeLocalFile,
                                                onEnableSmartDownloads = { count ->
                                                    viewModel.setAutoDownloadPlaylistCount(count)
                                                    viewModel.setAutoDownloadPlaylistEnabled(true)
                                                },
                                                onOpenStats = { navController.navigate(ROUTE_STATS) },
                                                onOpenListenIdentify = { showListenIdentifySheet = true },
                                                onOpenImportPlaylist = {
                                                    pendingImportUrl = null
                                                    showImportPlaylistSheet = true
                                                },
                                                onOpenOfflineImportPlaylist = {
                                                    pendingOfflinePayload = null
                                                    pendingOfflineError = null
                                                    showOfflineImportSheet = true
                                                },
                                                currentUserName = settings.userName,
                                                onOpenEqualizer = { navController.navigate(ROUTE_EQUALIZER) },
                                                onOpenSettings = { navController.navigate(ROUTE_SETTINGS) },
                                                hasAppUpdate = updateState.availableUpdate != null,
                                                openCreatePlaylistNonce = createPlaylistTriggerNonce,
                                                arriveSessionState = arriveSessionState,
                                                onOpenArriveWithMusic = {
                                                    if (arriveSessionState.isActive) showArriveControlSheet = true
                                                    else showArriveSetupSheet = true
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            composable(ROUTE_SETTINGS) {
                                val blockedArtists by viewModel.blockedArtists.collectAsStateWithLifecycle()
                                val artistSearchResults by viewModel.artistSearchResults.collectAsStateWithLifecycle()
                                val isSearchingArtists by viewModel.isSearchingArtists.collectAsStateWithLifecycle()
                                val appCacheBytes by viewModel.appCacheBytes.collectAsStateWithLifecycle()
                                val recentHistory by viewModel.recentHistory.collectAsStateWithLifecycle()
                                val localTracks by viewModel.localTracks.collectAsStateWithLifecycle()
                                val downloadedTracks by viewModel.downloadedTracks.collectAsStateWithLifecycle()
                                val dislikedFallback = remember(recentHistory, localTracks, downloadedTracks) {
                                    (recentHistory + localTracks + downloadedTracks).distinctBy { it.id }
                                }

                                val cloudSyncState by viewModel.cloudSyncState.collectAsStateWithLifecycle()

                                SettingsScreen(
                                    settings = settings,
                                    blockedArtists = blockedArtists,
                                    updateState = updateState,
                                    artistSearchResults = artistSearchResults,
                                    isSearchingArtists = isSearchingArtists,
                                    onBack = { navController.popBackStack() },
                                    onUpdateUserName = viewModel::updateUserName,
                                    onSearchArtists = viewModel::searchArtistsForPicker,
                                    onAddFavoriteArtist = viewModel::addFavoriteArtist,
                                    onRemoveFavoriteArtist = viewModel::removeFavoriteArtist,
                                    onSelectTheme = viewModel::setTheme,
                                    onSelectAccent = viewModel::setAccent,
                                    onSelectAppIcon = viewModel::setAppIcon,
                                    onSelectStreamingQuality = viewModel::setStreamingQuality,
                                    onToggleDataSaver = viewModel::setDataSaverEnabled,
                                    onToggleHideShortSongs = viewModel::setHideShortSongsEnabled,
                                    onSelectMinSongDurationMs = viewModel::setMinSongDurationMs,
                                    isStepSensorAvailable = stepSyncState.isSensorAvailable,
                                    onToggleStepSyncSpeedNudge = viewModel::setStepSyncSpeedNudgeEnabled,
                                    onToggleSkipMemory = viewModel::setSkipMemoryEnabled,
                                    onViewSkipMemoryLearned = { showSkipMemoryLearnedSheet = true },
                                    onResetSkipMemory = viewModel::resetSkipMemory,
                                    onToggleLivingCover = viewModel::setLivingCoverEnabled,
                                    appCacheBytes = appCacheBytes,
                                    onRefreshAppCacheSize = viewModel::refreshAppCacheSize,
                                    onClearAppCache = viewModel::clearAppCache,
                                    onSelectLoudnessMode = viewModel::setLoudnessNormMode,
                                    onSelectLoudnessTarget = viewModel::setLoudnessTargetLevel,
                                    onToggleLoudnessPreAnalyze = viewModel::setLoudnessPreAnalyzeNext,
                                    onClearLoudnessCache = viewModel::clearLoudnessCache,
                                    loudnessCacheStatsProvider = viewModel::getLoudnessCacheStats,
                                    onTogglePrivateSession = viewModel::setPrivateSession,
                                    onToggleSkipExplicit = viewModel::setSkipExplicit,
                                    onToggleSkipSponsorSegments = viewModel::setSkipSponsorSegments,
                                    onTogglePauseOnUnplug = viewModel::setPauseOnHeadphonesUnplugged,
                                    onToggleBtAutoResume = viewModel::setAutoResumeOnBluetoothReconnect,
                                    onSelectHeadsetLongPress = viewModel::setHeadsetLongPressAction,
                                    onToggleHideLockScreenDetails = viewModel::setHideLockScreenDetails,
                                    onTogglePauseOnOtherAppAudio = viewModel::setPauseOnOtherAppAudio,
                                    onToggleDuckOnNotifications = viewModel::setDuckOnNotifications,
                                    onToggleResumeOnWiredConnect = viewModel::setResumeOnWiredConnect,
                                    onToggleBtSameDeviceOnly = viewModel::setBtAutoResumeSameDeviceOnly,
                                    onSelectBtWindowMin = viewModel::setBtAutoResumeWindowMin,
                                    onToggleResumeAfterCalls = viewModel::setResumeAfterCalls,
                                    onToggleSaveSearchHistory = viewModel::setSaveSearchHistory,
                                    onTogglePlaySearchFromResults = viewModel::setPlaySearchFromResults,
                                    onToggleAutoDownloadPlaylist = viewModel::setAutoDownloadPlaylistEnabled,
                                    onSelectAutoDownloadCount = viewModel::setAutoDownloadPlaylistCount,
                                    onToggleSmartWifiOnly = viewModel::setSmartDownloadWifiOnly,
                                    onSelectSmartMaxStorageGb = viewModel::setSmartDownloadMaxStorageGb,
                                    onSelectSmartQuality = viewModel::setSmartDownloadQuality,
                                    onSelectSmartSchedule = viewModel::setSmartDownloadSchedule,
                                    onResetSmartLearning = viewModel::resetSmartDownloadLearning,
                                    dislikedFallbackTracks = dislikedFallback,
                                    onRemoveDislikedTrack = viewModel::removeDislikedTrack,
                                    onUnblockArtist = viewModel::unblockArtist,
                                    onClearHistory = viewModel::clearHistory,
                                    onOpenEqualizer = { navController.navigate(ROUTE_EQUALIZER) },
                                    onOpenStats = { navController.navigate(ROUTE_STATS) },
                                    onDownloadAndInstallUpdate = viewModel::startUpdateDownloadAndInstall,
                                    cloudSyncState = cloudSyncState,
                                    onSignInWithGoogle = viewModel::signInWithGoogle,
                                    onSyncCloudNow = viewModel::syncCloudNow,
                                    onSignOutCloud = viewModel::signOutFromCloud,
                                    onDeleteCloudAccount = { act -> viewModel.deleteCloudAccount(act) },
                                    onDismissCloudSyncMessage = viewModel::clearCloudSyncMessages
                                )
                            }

                            composable(ROUTE_EQUALIZER) {
                                EqualizerScreen(
                                    settings = settings,
                                    bandLabels = playback.eqBandLabels,
                                    onBack = { navController.popBackStack() },
                                    onToggleEq = viewModel::setEqEnabled,
                                    onSelectPreset = viewModel::setEqPreset,
                                    onUpdateBand = viewModel::updateEqBand,
                                    onUpdateExtraBass = viewModel::setExtraBassPercent
                                )
                            }

                            composable(ROUTE_STATS) {
                                val listeningStats by viewModel.listeningStats.collectAsStateWithLifecycle()
                                StatsScreen(
                                    stats = listeningStats,
                                    onBack = { navController.popBackStack() },
                                    onPlayTrack = { track -> viewModel.playTrack(track) },
                                    onStartListening = {
                                        navController.popBackStack(ROUTE_HOME, inclusive = false)
                                    }
                                )
                            }
                        }
            }

            CompositionLocalProvider(LocalLiquidGlassBackdrop provides dockBackdropState) {
                if (useRail) {
                    val recentHistory by viewModel.recentHistory.collectAsStateWithLifecycle()
                    val homeState by viewModel.homeState.collectAsStateWithLifecycle()
                    val searchState by viewModel.searchState.collectAsStateWithLifecycle()
                    val lyricsState by viewModel.lyricsState.collectAsStateWithLifecycle()
                    val upcomingQueue = remember(queueState) {
                        queueState.tracks.drop((queueState.currentIndex + 1).coerceAtLeast(0))
                    }
                    val fallbackTracks = remember(homeState.daylistTracks, homeState.shelves) {
                        (homeState.daylistTracks + homeState.shelves.flatMap { it.tracks })
                            .distinctBy { it.id }
                    }
                    LargeScreenShell(
                        windowClass = windowClass,
                        currentRoute = currentRoute,
                        userName = settings.userName,
                        isDarkTheme = tokens.isDark,
                        eqEnabled = settings.eqEnabled,
                        searchQuery = searchState.query,
                        isPrivateSearchMode = searchState.privateSearchMode,
                        appIconPreset = settings.appIconPreset,
                        playback = playback,
                        positionFlow = viewModel.playbackPositionMs,
                        lyricsState = lyricsState,
                        lyricsOffsetMs = settings.lyricsOffsetMs,
                        likedTrackIds = likedTrackIds,
                        recentTracks = recentHistory,
                        upcomingQueue = upcomingQueue,
                        fallbackTracks = fallbackTracks,
                        hasAppUpdate = updateState.availableUpdate != null,
                        isListenTogetherPaired = listenTogetherState.isPaired,
                        isListenTogetherPartnerOnline = listenTogetherState.partnerOnline,
                        onNavigate = navigateTopLevel,
                        onSearchQueryChange = viewModel::updateSearchQuery,
                        onSubmitSearch = viewModel::submitSearch,
                        onTogglePrivateSearchMode = viewModel::toggleSearchPrivateMode,
                        onOpenListenIdentify = { showListenIdentifySheet = true },
                        onOpenEqualizer = { navController.navigate(ROUTE_EQUALIZER) },
                        onOpenStats = { navController.navigate(ROUTE_STATS) },
                        onOpenSettings = { navController.navigate(ROUTE_SETTINGS) },
                        onOpenListenTogether = { showListenTogetherSheet = true },
                        onToggleTheme = {
                            val nextPreset = if (tokens.isDark) {
                                ShadeThemePreset.CALM_LIGHT
                            } else {
                                ShadeThemePreset.CALM
                            }
                            viewModel.setTheme(nextPreset)
                        },
                        onPlayTrack = { track, queue -> viewModel.playTrack(track, queue, PlayOrigin.HOME) },
                        onToggleLike = viewModel::toggleLike,
                        onTogglePlayPause = viewModel::togglePlayPause,
                        onSkipNext = viewModel::skipNext,
                        onSkipPrevious = viewModel::skipPrevious,
                        onToggleShuffle = viewModel::toggleShuffle,
                        onCycleRepeat = viewModel::cycleRepeatMode,
                        onSeekTo = viewModel::seekTo,
                        onSetVolume = viewModel::setVolume,
                        onNudgeLyricsOffset = viewModel::nudgeLyricsOffset,
                        onResetLyricsOffset = viewModel::resetLyricsOffset,
                        onAddToPlaylist = { playlistPickerTrack = it },
                        onDislikeTrack = { viewModel.dislikeTrack(it) },
                        onTrackMore = { optionsTrack = it },
                        centerContent = mainNavHost
                    )
                } else {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .liquidGlassBackdropSource(dockBackdropState)
                        ) {
                            AccentGradientBackdrop(palette = tokens.accentBackground)
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .statusBarsPadding()
                            ) {
                                mainNavHost()
                            }

                            // Smooth bottom scrim matching current dark or light theme
                            if (showPrimaryNav) {
                                val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                                val scrimBase = if (tokens.isDark) Color.Black else tokens.accentBackground.bgBottom
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .height(navBarBottom + 64.dp)
                                        .background(
                                            Brush.verticalGradient(
                                                0.0f to Color.Transparent,
                                                0.35f to scrimBase.copy(alpha = if (tokens.isDark) 0.28f else 0.45f),
                                                0.70f to scrimBase.copy(alpha = if (tokens.isDark) 0.72f else 0.85f),
                                                1.0f to scrimBase
                                            )
                                        )
                                )
                                if (showPrimaryNav && !showNowPlaying) {
                                    HomeBottomWaveVisualizer(
                                        isPlaying = playback.isPlaying,
                                        artworkUrl = playback.currentTrack?.artworkUrl.orEmpty(),
                                        readAudioBandLevels = viewModel::readAudioBandLevels,
                                        onAudioTapActiveChanged = viewModel::setLivingCoverAudioTapActive,
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .fillMaxWidth()
                                            .height(navBarBottom + 96.dp)
                                    )
                                }
                            }
                        }

                        // True floating Mini-Player + Liquid Glass Bottom Dock (100% untouched on phones)
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            if (playback.currentTrack != null && !showNowPlaying) {
                                MiniPlayerBar(
                                    playback = playback,
                                    positionFlow = viewModel.playbackPositionMs,
                                    isLiked = playback.currentTrack?.id in likedTrackIds,
                                    onOpenNowPlaying = { showNowPlaying = true },
                                    onTogglePlayPause = viewModel::togglePlayPause,
                                    onSkipNext = viewModel::skipNext,
                                    onSkipPrevious = viewModel::skipPrevious,
                                    onOpenQueue = { showMiniQueueSheet = true },
                                    onToggleLike = {
                                        playback.currentTrack?.let(viewModel::toggleLike)
                                    },
                                    isWideLayout = false,
                                    isListenTogetherPaired = listenTogetherState.isPaired,
                                    isListenTogetherPartnerOnline = listenTogetherState.partnerOnline,
                                    listenTogetherPartnerName = listenTogetherState.partnerName,
                                    isListenTogetherSyncPaused = listenTogetherState.isSyncPaused,
                                    backdropState = dockBackdropState,
                                    modifier = if (!showPrimaryNav) Modifier.navigationBarsPadding() else Modifier
                                )
                            }
                            if (showPrimaryNav) {
                                JellyBeatBottomDock(
                                    destinations = destinations,
                                    currentRoute = currentRoute,
                                    onNavigate = navigateTopLevel,
                                    backdropState = dockBackdropState,
                                    onScrubProgress = { fraction ->
                                        isDockScrubbing = true
                                        pagerAnimJob?.cancel()
                                        dockScrubFlow.value = fraction
                                    },
                                    externalScrollFraction = null,
                                    isExternalScrollActive = false
                                )
                            }
                        }
                    }
                }
            }

            // Full-Screen Now Playing Overlay (hardware-layer promoted for 120fps slide motion)
            val modalSlideSpring = remember {
                spring<IntOffset>(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            }
            AnimatedVisibility(
                visible = showNowPlaying && playback.currentTrack != null,
                enter = slideInVertically(animationSpec = modalSlideSpring, initialOffsetY = { it }) +
                    fadeIn(animationSpec = tween(160, easing = FastOutSlowInEasing)),
                exit = slideOutVertically(animationSpec = modalSlideSpring, targetOffsetY = { it }) +
                    fadeOut(animationSpec = tween(140, easing = FastOutSlowInEasing)),
                modifier = Modifier
                    .align(Alignment.Center)
                    .graphicsLayer()
            ) {
                val lyricsState by viewModel.lyricsState.collectAsStateWithLifecycle()
                NowPlayingScreen(
                    playback = playback,
                    positionFlow = viewModel.playbackPositionMs,
                    lyricsState = lyricsState,
                    settings = settings,
                    isLiked = playback.currentTrack?.id in likedTrackIds,
                    onDismiss = { showNowPlaying = false },
                    onTogglePlayPause = viewModel::togglePlayPause,
                    onSkipNext = viewModel::skipNext,
                    onSkipPrevious = viewModel::skipPrevious,
                    onSeekTo = viewModel::seekTo,
                    onSetVolume = viewModel::setVolume,
                    onToggleShuffle = viewModel::toggleShuffle,
                    onCycleRepeat = viewModel::cycleRepeatMode,
                    onToggleLike = viewModel::toggleLike,
                    onTrackMore = { optionsTrack = it },
                    onAddToPlaylist = { playlistPickerTrack = it },
                    onDislikeTrack = { viewModel.dislikeTrack(it) },
                    onOpenEqualizer = {
                        showNowPlaying = false
                        navController.navigate(ROUTE_EQUALIZER)
                    },
                    onSetSleepTimer = viewModel::setSleepTimer,
                    onNudgeLyricsOffset = viewModel::nudgeLyricsOffset,
                    onResetLyricsOffset = viewModel::resetLyricsOffset,
                    onJumpQueueIndex = viewModel::jumpToQueueIndex,
                    onRemoveQueueIndex = viewModel::removeFromQueue,
                    queueState = queueState,
                    playlists = playlists,
                    onReorderQueue = viewModel::reorderQueueItem,
                    onRemoveQueueIds = viewModel::removeQueueItemsByIds,
                    onMoveQueueIdsToTop = viewModel::moveQueueItemsToTop,
                    onPlayNextTrack = viewModel::playNext,
                    onClearQueue = viewModel::clearQueueKeepingCurrent,
                    onClearUpcoming = viewModel::clearUpcomingQueue,
                    onSaveQueueAsPlaylist = viewModel::saveQueueAsPlaylist,
                    onSaveSelectedToPlaylist = viewModel::saveQueueItemsToPlaylist,
                    onBrowseMusic = {
                        showNowPlaying = false
                        navigateTopLevel(ROUTE_HOME)
                    },
                    isDownloaded = playback.currentTrack?.id in downloadedTrackIds,
                    downloadProgress = playback.currentTrack?.id?.let { activeDownloads[it]?.progress },
                    onToggleDownload = viewModel::toggleDownload,
                    listenTogetherState = listenTogetherState,
                    onOpenListenTogether = { showListenTogetherSheet = true },
                    stepSyncState = stepSyncState,
                    onToggleStepSync = { enabled -> viewModel.setStepSyncEnabled(enabled) },
                    onStepSyncPermissionDenied = viewModel::reportStepSyncPermissionDenied,
                    onDismissStepSyncMessage = viewModel::clearStepSyncStatusMessage,
                    onToggleStepSyncSpeedNudge = viewModel::setStepSyncSpeedNudgeEnabled,
                    onSelectStepSyncPlaylist = viewModel::selectStepSyncPlaylist,
                    arriveSessionState = arriveSessionState,
                    onOpenArriveWithMusic = { showArriveSetupSheet = true },
                    onOpenArriveControls = { showArriveControlSheet = true },
                    readAudioBandLevels = viewModel::readAudioBandLevels,
                    onLivingCoverAudioTapActive = viewModel::setLivingCoverAudioTapActive,
                    onToggleLivingCover = viewModel::setLivingCoverEnabled,
                    onLivingCoverSaved = viewModel::notifyLivingCoverSaved
                )
            }

            if (showMiniQueueSheet) {
                @OptIn(ExperimentalMaterial3Api::class)
                val queueSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                @OptIn(ExperimentalMaterial3Api::class)
                ModalBottomSheet(
                    onDismissRequest = { showMiniQueueSheet = false },
                    sheetState = queueSheetState,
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
                            .navigationBarsPadding(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 12.dp, bottom = 6.dp)
                                .size(width = 38.dp, height = 4.dp)
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .background(tokens.fgTertiary.copy(alpha = 0.36f))
                        )
                        QueueManagementPane(
                            queueState = queueState,
                            isPlaying = playback.isPlaying,
                            playlists = playlists,
                            onJumpTo = viewModel::jumpToQueueIndex,
                            onReorder = viewModel::reorderQueueItem,
                            onRemoveAt = viewModel::removeFromQueue,
                            onRemoveByIds = viewModel::removeQueueItemsByIds,
                            onMoveIdsToTop = viewModel::moveQueueItemsToTop,
                            onPlayNext = viewModel::playNext,
                            onToggleShuffle = viewModel::toggleShuffle,
                            onCycleRepeat = viewModel::cycleRepeatMode,
                            onClearQueue = viewModel::clearQueueKeepingCurrent,
                            onClearUpcoming = viewModel::clearUpcomingQueue,
                            onSaveQueueAsPlaylist = viewModel::saveQueueAsPlaylist,
                            onSaveSelectedToPlaylist = viewModel::saveQueueItemsToPlaylist,
                            onBrowseMusic = {
                                showMiniQueueSheet = false
                                navigateTopLevel(ROUTE_HOME)
                            },
                            useLightSurfaceColors = true,
                            transparentContainer = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(580.dp)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            // Artist Detail Sheet / Large-Screen Dialog (opened when tapping any artist anywhere in the app)
            val artistDetail by viewModel.artistDetailState.collectAsStateWithLifecycle()
            artistDetail?.let { detail ->
                val isFavorite = settings.favoriteArtists.any {
                    it.equals(detail.artistName, ignoreCase = true)
                }
                val largePalette = if (useRail) rememberForestGlassPalette() else null
                CompositionLocalProvider(LocalLargeScreenForestPalette provides largePalette) {
                    ArtistDetailSheet(
                        state = detail,
                        isFavoriteArtist = isFavorite,
                        playback = playback,
                        likedTrackIds = likedTrackIds,
                        downloadedTrackIds = downloadedTrackIds,
                        activeDownloads = activeDownloads,
                        onDismiss = viewModel::closeArtistDetail,
                        onToggleFavoriteArtist = { viewModel.toggleFavoriteArtist(detail.artistName) },
                        onPlayTrack = viewModel::playCollectionTrack,
                        onTogglePlayPause = viewModel::togglePlayPause,
                        onPlayNextAll = viewModel::playNextCollection,
                        onAddAllToQueue = viewModel::addCollectionToQueue,
                        onToggleLike = viewModel::toggleLike,
                        onTrackMore = { optionsTrack = it }
                    )
                }
            }

            // Track Action Bottom Sheet / Large-Screen Dialog
            optionsTrack?.let { tr ->
                val resolvedLang = trackMetadata[tr.id]?.let {
                    com.example.model.TrackLanguage.fromCode(it.language)
                } ?: tr.language
                val largePalette = if (useRail) rememberForestGlassPalette() else null
                CompositionLocalProvider(LocalLargeScreenForestPalette provides largePalette) {
                    TrackOptionsSheet(
                        track = tr,
                        isLiked = tr.id in likedTrackIds,
                        isDownloaded = tr.id in downloadedTrackIds,
                        downloadTask = activeDownloads[tr.id],
                        playlists = playlists,
                        onDismiss = { optionsTrack = null },
                        onToggleLike = { viewModel.toggleLike(tr) },
                        onDownload = { viewModel.downloadTrack(tr) },
                        onCancelDownload = { viewModel.cancelDownload(tr.id) },
                        onRemoveDownload = { viewModel.removeDownload(tr) },
                        isPinnedInSmartDownloads = tr.id in settings.pinnedSmartTrackIds,
                        onTogglePinSmart = { viewModel.togglePinSmartTrack(tr) },
                        onExcludeSmart = { viewModel.blockSmartTrack(tr) },
                        isDisliked = tr.id in settings.blockedSmartTrackIds,
                        onDislikeTrack = { viewModel.dislikeTrack(tr) },
                        eqEnabled = settings.eqEnabled,
                        onOpenEqualizer = {
                            showNowPlaying = false
                            navController.navigate(ROUTE_EQUALIZER)
                        },
                        onWhyThisSong = if (settings.skipMemoryEnabled) {
                            { whyThisSongTrack = tr }
                        } else null,
                        currentLanguage = resolvedLang,
                        onNotInterested = { viewModel.markNotInterested(tr) },
                        onReportWrongLanguage = { chosen ->
                            viewModel.reportWrongTrackLanguage(tr, chosen)
                        },
                        onPlayNext = { viewModel.playNext(tr) },
                        onAddToQueue = { viewModel.addToQueue(tr) },
                        onStartSimilarMix = { viewModel.startSimilarMix(tr) },
                        onAddToPlaylist = { pl -> viewModel.addTrackToPlaylist(pl.id, pl.name, tr) },
                        onCreatePlaylistAndAdd = { name ->
                            viewModel.createPlaylistAndAddTrack(name, tr)
                        },
                        onBlockArtist = { viewModel.blockArtist(tr.artist) }
                    )
                }
            }

            playlistPickerTrack?.let { tr ->
                AddToPlaylistDialog(
                    playlists = playlists,
                    onDismiss = { playlistPickerTrack = null },
                    onAddToPlaylist = { pl ->
                        viewModel.addTrackToPlaylist(pl.id, pl.name, tr)
                        playlistPickerTrack = null
                    },
                    onCreatePlaylistAndAdd = { name ->
                        viewModel.createPlaylistAndAddTrack(name, tr)
                        playlistPickerTrack = null
                    }
                )
            }

            if (showImportPlaylistSheet || showOfflineImportSheet) {
                val localTracks by viewModel.localTracks.collectAsStateWithLifecycle()
                val downloadedTracks by viewModel.downloadedTracks.collectAsStateWithLifecycle()
                val likedTracks by viewModel.likedTracks.collectAsStateWithLifecycle()
                val allLibraryTracks = remember(localTracks, downloadedTracks, likedTracks) {
                    (localTracks + downloadedTracks + likedTracks).distinctBy { it.id }
                }
                val largePalette = if (useRail) rememberForestGlassPalette() else null
                CompositionLocalProvider(LocalLargeScreenForestPalette provides largePalette) {
                    ImportPlaylistSheet(
                        initialSharedUrl = pendingImportUrl,
                        initialTab = if (showOfflineImportSheet && pendingImportUrl.isNullOrBlank()) 1 else 0,
                        initialOfflinePayload = pendingOfflinePayload,
                        initialOfflineError = pendingOfflineError,
                        existingPlaylists = playlists,
                        localLibraryTracks = allLibraryTracks,
                        hideShortSongsEnabled = settings.hideShortSongsEnabled,
                        minSongDurationMs = settings.minSongDurationMs,
                        onSavePlaylist = { name, desc, tracks ->
                            viewModel.saveImportedPlaylist(name, desc, tracks)
                        },
                        onConfirmOfflineImport = { name, tracks, mergePlaylistId ->
                            if (mergePlaylistId != null) {
                                tracks.forEach { t -> viewModel.addTrackToPlaylist(mergePlaylistId, name, t) }
                            } else {
                                viewModel.saveImportedPlaylist(name, "Imported offline playlist", tracks)
                            }
                        },
                        onDismiss = {
                            showImportPlaylistSheet = false
                            showOfflineImportSheet = false
                            pendingImportUrl = null
                            pendingOfflinePayload = null
                            pendingOfflineError = null
                        }
                    )
                }
            }

            if (showListenIdentifySheet) {
                val localTracks by viewModel.localTracks.collectAsStateWithLifecycle()
                val downloadedTracks by viewModel.downloadedTracks.collectAsStateWithLifecycle()
                val likedTracks by viewModel.likedTracks.collectAsStateWithLifecycle()
                val allLibraryTracks = remember(localTracks, downloadedTracks, likedTracks) {
                    (localTracks + downloadedTracks + likedTracks).distinctBy { it.id }
                }
                val wasPlayingSnapshot = remember { playback.isPlaying }

                val largePalette = if (useRail) rememberForestGlassPalette() else null
                CompositionLocalProvider(LocalLargeScreenForestPalette provides largePalette) {
                    ListenIdentifySheet(
                        wasPlayingBeforeOpen = wasPlayingSnapshot,
                        libraryTracks = allLibraryTracks,
                        onPausePlaybackForMic = {
                            if (viewModel.playback.value.isPlaying) {
                                viewModel.togglePlayPause()
                            }
                        },
                        onResumePlaybackAfterMic = {
                            if (!viewModel.playback.value.isPlaying) {
                                viewModel.togglePlayPause()
                            }
                        },
                        onPlayLibraryTrack = { matched ->
                            viewModel.playTrack(matched, allLibraryTracks)
                        },
                        onSearchRecognizedTrack = { query ->
                            viewModel.updateSearchQuery(query)
                            viewModel.submitSearch(query)
                            navigateTopLevel(ROUTE_SEARCH)
                        },
                        onDismiss = { showListenIdentifySheet = false }
                    )
                }
            }

            if (showListenTogetherSheet) {
                val largePalette = if (useRail) rememberForestGlassPalette() else null
                CompositionLocalProvider(LocalLargeScreenForestPalette provides largePalette) {
                    ListenTogetherSheet(
                        state = listenTogetherState,
                        onCreateRoom = viewModel::createListenTogetherRoom,
                        onJoinRoom = viewModel::joinListenTogetherRoom,
                        onLeaveRoom = viewModel::leaveListenTogetherRoom,
                        onRevokeRoom = viewModel::revokeListenTogetherRoom,
                        onToggleSyncPaused = viewModel::setListenTogetherSyncPaused,
                        onToggleSharePlaylists = viewModel::setListenTogetherSharePlaylists,
                        onPlayPartnerPlaylist = { playlist ->
                            playlist.tracks.firstOrNull()?.let { first ->
                                viewModel.playTrack(first, playlist.tracks)
                            }
                        },
                        onSavePartnerPlaylist = { playlist ->
                            viewModel.savePartnerPlaylist(playlist, listenTogetherState.partnerName)
                        },
                        onClearMessages = viewModel::clearListenTogetherMessages,
                        onDismiss = { showListenTogetherSheet = false }
                    )
                }
            }

            if (showArriveSetupSheet) {
                ArriveSetupBottomSheet(
                    playlists = playlists,
                    previewState = arrivePreviewState,
                    sourceTracksProvider = viewModel::getArriveSourceTracks,
                    onRequestPreview = { sec, src, plId, finaleId ->
                        viewModel.computeArrivePreview(
                            targetDurationSec = sec,
                            sourceKind = src,
                            playlistId = plId,
                            explicitFinaleTrackId = finaleId
                        )
                    },
                    onFillWithRelated = { sec, src, plId, finaleId ->
                        viewModel.fillArrivePreviewWithRelated(
                            targetDurationSec = sec,
                            sourceKind = src,
                            playlistId = plId,
                            explicitFinaleTrackId = finaleId
                        )
                    },
                    onStart = { plan, targetEpochMs, src, plId ->
                        viewModel.startArriveSession(plan, targetEpochMs, src, plId)
                    },
                    onDismiss = {
                        showArriveSetupSheet = false
                        viewModel.clearArrivePreview()
                    }
                )
            }

            if (showArriveControlSheet && arriveSessionState.isActive) {
                ArriveActiveControlSheet(
                    state = arriveSessionState,
                    onAdjustMinutes = viewModel::adjustArriveSessionMinutes,
                    onDelayForPause = viewModel::delayArriveForPause,
                    onCancel = viewModel::cancelArriveSession,
                    onDismiss = { showArriveControlSheet = false }
                )
            }

            whyThisSongTrack?.let { tr ->
                val reason = remember(tr.id) { viewModel.getWhyThisSong(tr) }
                WhyThisSongSheet(
                    track = tr,
                    reasonLine = reason,
                    onPlayItMore = { viewModel.skipMemoryPlayItMore(tr) },
                    onNotNow = { viewModel.skipMemoryNotNow(tr) },
                    onDismiss = { whyThisSongTrack = null }
                )
            }

            if (showSkipMemoryLearnedSheet) {
                val learned = remember(showSkipMemoryLearnedSheet) {
                    viewModel.getSkipMemoryLearnedEntries()
                }
                SkipMemoryLearnedSheet(
                    entries = learned,
                    onResetAll = viewModel::resetSkipMemory,
                    onDismiss = { showSkipMemoryLearnedSheet = false }
                )
            }
        }
            } // end if (showMainShell)

            // Splash + First-launch Name Onboarding overlay: fades out smoothly to reveal the
            // already-mounted Home screen while the shared 3D avatar shrinks into the corner.
            AnimatedVisibility(
                visible = isSplashPhase || showNameOnboarding,
                exit = fadeOut(animationSpec = tween(durationMillis = 460, easing = FastOutSlowInEasing)),
                modifier = Modifier.fillMaxSize()
            ) {
                MascotSplashAndOnboardingScreen(
                    iconPreset = splashIconPreset,
                    showNameInput = !isSplashPhase && showNameOnboarding,
                    onSubmitName = viewModel::completeNameOnboarding,
                    useExternalAvatar = true,
                    onMascotSlotCenterChanged = { onboardingSlotCenter = it }
                )
            }

            // Single persistent 3D jellyfish avatar spanning Splash -> Name -> Artist -> In-App Companion
            FloatingJellyAvatar(
                isPlaying = playback.isPlaying,
                accentColor = tokens.accent,
                currentTrack = playback.currentTrack,
                isBuffering = playback.isBuffering || playback.isResolving,
                isDownloading = activeDownloads.isNotEmpty(),
                sleepTimerRemainingSec = playback.sleepTimerRemainingSec,
                isSmartSleepFinishing = playback.smartSleepFinishingLastSong,
                scrollGazeState = avatarScrollGazeState,
                stage = avatarStage,
                onboardingSlotCenter = onboardingSlotCenter,
                artistSlotCenter = artistSlotCenter,
                readAudioBandLevels = viewModel::readAudioBandLevels,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
