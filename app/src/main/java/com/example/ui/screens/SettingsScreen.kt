package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.example.cloud.CloudSyncUiState
import com.example.cloud.SignOutResult
import com.example.ui.components.CloudAccountSection
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import com.example.ui.theme.SquircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.ThumbDownOffAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.R
import com.example.audio.ShortSongFilter
import com.example.data.local.BlockedArtistEntity
import com.example.data.local.DislikedTrackInfo
import com.example.data.local.PreferencesRepository
import com.example.data.local.UserSettings
import com.example.data.repository.ArtistSuggestion
import com.example.model.Track
import com.example.ui.components.LiquidGlassToggle
import com.example.ui.components.LocalLargeScreenForestPalette
import com.example.ui.components.ShadeArtwork
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.AppIconPreset
import com.example.ui.theme.LocalShadeTokens
import com.example.ui.theme.ShadeThemePreset
import com.example.ui.theme.tokensFor
import com.example.update.AppUpdateUiState

private val DEFAULT_SUGGESTED_ARTISTS = listOf(
    "Arijit Singh",
    "Pritam",
    "Shreya Ghoshal",
    "Atif Aslam",
    "The Weeknd"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: UserSettings,
    blockedArtists: List<BlockedArtistEntity>,
    updateState: AppUpdateUiState,
    artistSearchResults: List<ArtistSuggestion> = emptyList(),
    isSearchingArtists: Boolean = false,
    onBack: () -> Unit = {},
    onUpdateUserName: (String) -> Unit = {},
    onSearchArtists: (String) -> Unit = {},
    onAddFavoriteArtist: (String) -> Unit = {},
    onRemoveFavoriteArtist: (String) -> Unit = {},
    onSelectTheme: (ShadeThemePreset) -> Unit,
    onSelectAccent: (AccentPreset) -> Unit,
    onSelectAppIcon: (AppIconPreset) -> Unit = {},
    onSelectStreamingQuality: (String) -> Unit = {},
    onToggleDataSaver: (Boolean) -> Unit = {},
    onToggleHideShortSongs: (Boolean) -> Unit = {},
    onSelectMinSongDurationMs: (Long) -> Unit = {},
    isStepSensorAvailable: Boolean = false,
    onToggleStepSyncSpeedNudge: (Boolean) -> Unit = {},
    onToggleSkipMemory: (Boolean) -> Unit = {},
    onViewSkipMemoryLearned: () -> Unit = {},
    onResetSkipMemory: () -> Unit = {},
    onToggleLivingCover: (Boolean) -> Unit = {},
    appCacheBytes: Long = 0L,
    onRefreshAppCacheSize: () -> Unit = {},
    onClearAppCache: () -> Unit = {},
    onSelectLoudnessMode: (String) -> Unit = {},
    onSelectLoudnessTarget: (String) -> Unit = {},
    onToggleLoudnessPreAnalyze: (Boolean) -> Unit = {},
    onClearLoudnessCache: () -> Unit = {},
    loudnessCacheStatsProvider: () -> Pair<Int, Long> = { 0 to 0L },
    onTogglePrivateSession: (Boolean) -> Unit,
    onToggleSkipExplicit: (Boolean) -> Unit,
    onToggleSkipSponsorSegments: (Boolean) -> Unit,
    onTogglePauseOnUnplug: (Boolean) -> Unit = {},
    onToggleBtAutoResume: (Boolean) -> Unit = {},
    onSelectHeadsetLongPress: (String) -> Unit = {},
    onToggleHideLockScreenDetails: (Boolean) -> Unit = {},
    onTogglePauseOnOtherAppAudio: (Boolean) -> Unit = {},
    onToggleDuckOnNotifications: (Boolean) -> Unit = {},
    onToggleResumeOnWiredConnect: (Boolean) -> Unit = {},
    onToggleBtSameDeviceOnly: (Boolean) -> Unit = {},
    onSelectBtWindowMin: (Int) -> Unit = {},
    onToggleResumeAfterCalls: (Boolean) -> Unit = {},
    onToggleSaveSearchHistory: (Boolean) -> Unit = {},
    onTogglePlaySearchFromResults: (Boolean) -> Unit = {},
    onToggleAutoDownloadPlaylist: (Boolean) -> Unit = {},
    onSelectAutoDownloadCount: (Int) -> Unit = {},
    onToggleSmartWifiOnly: (Boolean) -> Unit = {},
    onSelectSmartMaxStorageGb: (Float) -> Unit = {},
    onSelectSmartQuality: (String) -> Unit = {},
    onSelectSmartSchedule: (String) -> Unit = {},
    onResetSmartLearning: () -> Unit = {},
    dislikedFallbackTracks: List<Track> = emptyList(),
    onRemoveDislikedTrack: (String) -> Unit = {},
    onUnblockArtist: (String) -> Unit,
    onClearHistory: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenStats: () -> Unit,
    onDownloadAndInstallUpdate: () -> Unit,
    cloudSyncState: CloudSyncUiState = CloudSyncUiState(),
    onSignInWithGoogle: (Activity) -> Unit = {},
    onSyncCloudNow: () -> Unit = {},
    onSignOutCloud: (Boolean, (SignOutResult) -> Unit) -> Unit = { _, cb -> cb(SignOutResult.SignedOut) },
    onDeleteCloudAccount: (Activity) -> Unit = {},
    onDismissCloudSyncMessage: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    val focusManager = LocalFocusManager.current
    BackHandler(onBack = onBack)
    LaunchedEffect(Unit) { onRefreshAppCacheSize() }

    var settingsSearchQuery by rememberSaveable { mutableStateOf("") }
    var profileExpanded by rememberSaveable { mutableStateOf(false) }
    var nameDraft by rememberSaveable(settings.userName) { mutableStateOf(settings.userName) }
    var artistsExpanded by rememberSaveable { mutableStateOf(false) }
    var artistSearchQuery by rememberSaveable { mutableStateOf("") }
    var dislikedExpanded by rememberSaveable { mutableStateOf(false) }
    var appearanceExpanded by rememberSaveable { mutableStateOf(false) }
    var playbackDataExpanded by rememberSaveable { mutableStateOf(false) }
    var constantVolumeExpanded by rememberSaveable { mutableStateOf(false) }
    var loudnessCacheRefreshTick by remember { mutableStateOf(0) }
    var audioHeadphonesExpanded by rememberSaveable { mutableStateOf(false) }
    var offlinePlaylistExpanded by rememberSaveable { mutableStateOf(false) }
    var privacyExpanded by rememberSaveable { mutableStateOf(false) }

    val localContext = LocalContext.current
    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        onToggleBtAutoResume(true)
    }

    val glassFill = if (tokens.isDark) Color.White.copy(alpha = 0.055f) else tokens.bgRaised.copy(alpha = 0.88f)
    val innerGlassFill = if (tokens.isDark) Color.White.copy(alpha = 0.045f) else tokens.bgOverlay.copy(alpha = 0.78f)
    val glassBorder = if (tokens.isDark) Color.White.copy(alpha = 0.10f) else tokens.hairlineDefault
    val dividerColor = if (tokens.isDark) Color.White.copy(alpha = 0.075f) else tokens.hairlineDefault

    val fallbackById = remember(dislikedFallbackTracks) {
        dislikedFallbackTracks.associateBy { it.id }
    }
    val dislikedItems = remember(settings.blockedSmartTrackIds, settings.dislikedTracksInfo, fallbackById) {
        settings.blockedSmartTrackIds.map { id ->
            val stored = settings.dislikedTracksInfo[id]
            val fb = fallbackById[id]
            DislikedTrackInfo(
                id = id,
                title = stored?.title?.takeIf { it.isNotBlank() }
                    ?: fb?.title?.takeIf { it.isNotBlank() }
                    ?: "Disliked Song",
                artist = stored?.artist?.takeIf { it.isNotBlank() }
                    ?: fb?.artist?.takeIf { it.isNotBlank() }
                    ?: id.removePrefix("yt_"),
                artworkUrl = stored?.artworkUrl?.takeIf { it.isNotBlank() }
                    ?: fb?.artworkUrl.orEmpty()
            )
        }
    }

    // Search matching logic across all categories, card titles, and inner options
    val trimmedSearch = settingsSearchQuery.trim()
    val isSearching = trimmedSearch.isNotEmpty()
    val queryTokens = remember(trimmedSearch) {
        trimmedSearch.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    }

    fun matchesSetting(vararg keywords: String): Boolean {
        if (queryTokens.isEmpty()) return true
        val haystack = keywords.joinToString(" ").lowercase()
        return queryTokens.all { token -> haystack.contains(token) }
    }

    val matchAccountSync = matchesSetting(
        "account", "cloud", "sync", "google", "sign in", "backup", "back up", "sign out",
        "delete account", "playlists", "stats",
        cloudSyncState.account?.email.orEmpty(),
        cloudSyncState.account?.displayName.orEmpty()
    )
    val matchEqualizer = matchesSetting(
        "equalizer", "eq", "bass", "treble", "sound", "bands", "audio preset", settings.eqPreset.label
    )
    val matchStats = matchesSetting(
        "stats", "statistics", "local insights", "listening time", "analytics", "history chart"
    )
    val matchUpdate = updateState.availableUpdate != null && matchesSetting(
        "app update", "version", "download update", "install", updateState.availableUpdate.versionName
    )

    val matchYourName = matchesSetting(
        "profile & taste", "your name", "display name", "username", "enter your name",
        "personalize home header", settings.userName
    )
    val matchArtists = matchesSetting(
        "profile & taste", "artists", "favorite artists", "personalize music feed", "suggested",
        DEFAULT_SUGGESTED_ARTISTS.joinToString(" "),
        settings.favoriteArtists.joinToString(" ")
    )
    val matchDisliked = matchesSetting(
        "profile & taste", "disliked songs", "excluded recommendations", "hidden songs", "remove disliked",
        dislikedItems.joinToString(" ") { "${it.title} ${it.artist}" }
    )
    val matchBlockedArtists = blockedArtists.isNotEmpty() && matchesSetting(
        "profile & taste", "blocked artists", "unblock artist", "filtered discovery",
        blockedArtists.joinToString(" ") { it.displayName }
    )
    val showProfileGroup = matchYourName || matchArtists || matchDisliked || matchBlockedArtists

    val matchAppearance = matchesSetting(
        "appearance", "theme studio", "crafted palettes", "dark", "light",
        "calm dark", "calm light", "graphite", "nord", "pastel", "snow",
        "accent color", "highlight brush", "sage", "emerald", "volt", "coral", "ice", "magenta",
        "app icon", "icon", "launcher", "classic", "sunset", "midnight", "mono", "mint"
    )

    val matchPlaybackData = matchesSetting(
        "audio & playback", "playback & data", "data saver mode", "lower bitrate", "mobile data",
        "pre-caching", "streaming audio quality", "auto", "64k", "128k", "high", "best",
        "hide short songs", "ringtones", "voice notes", "clips", "duration", "30 s", "60 s", "90 s", "2 min", "custom",
        "storage & cache", "clear cache", "cached"
    )
    val matchConstantVolume = matchesSetting(
        "audio & playback", "constant volume", "loudness", "normalization mode", "off", "track", "album",
        "target loudness level", "lufs", "dbfs", "quiet -18", "normal -14", "loud -11",
        "pre-analyze next songs", "low battery", "loudness cache", "clear"
    )
    val matchAudioHeadphones = matchesSetting(
        "audio & playback", "audio & headphones", "focus", "ducking", "smart pause & ducking",
        "pause when headphones disconnect", "unplug", "pause when another app plays audio",
        "lower volume for navigation & notifications", "maps", "auto-resume", "resume after calls",
        "resume when headphones connect", "wired", "usb", "resume when bluetooth connects",
        "phone speaker", "same device only", "time window", "headset long-press action",
        "assistant", "favorite", "dislike", "battery unrestricted", "samsung xiaomi hyperos oppo vivo"
    )
    val showAudioGroup = matchPlaybackData || matchConstantVolume || matchAudioHeadphones

    val matchSmartDownloads = matchesSetting(
        "downloads & storage", "smart downloads", "auto-download", "most loved songs", "offline listening",
        "songs to keep offline", "wi-fi only", "wifi only", "cellular", "max storage cap", "gb",
        "download quality", "data saver", "balanced", "high", "refresh trigger", "daily", "weekly",
        "charging", "reset smart downloads learning"
    )

    val matchPrivacyFilters = matchesSetting(
        "privacy & filters", "private session", "listening history", "skip promo & non-music parts",
        "sponsor", "intros", "outros", "skip explicit tracks", "explicit", "hide lock screen details",
        "media notification", "save search history", "play from search results", "queue",
        "clear local listening history"
    )

    val matchAboutMe = matchesSetting(
        "about", "about me", "sawon mukherjee", "creator", "developer",
        "github", "star", "repository", "open source"
    )

    val anySearchMatch = matchEqualizer || matchStats || matchUpdate ||
        showProfileGroup || matchAppearance || showAudioGroup ||
        matchSmartDownloads || matchPrivacyFilters || matchAboutMe

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp)
        ) {
            // Top Header with translucent glass back button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onBack)
                        .testTag("settings_back_button"),
                    shape = CircleShape,
                    color = glassFill,
                    border = BorderStroke(1.dp, glassBorder)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = tokens.fgPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = tokens.fgPrimary
                    )
                    Text(
                        text = "JellyBeat · Private & local-first",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.fgTertiary
                    )
                }
            }

            // Top Settings Search Bar
            SettingsSearchBar(
                query = settingsSearchQuery,
                onQueryChange = { settingsSearchQuery = it },
                onClear = {
                    settingsSearchQuery = ""
                    focusManager.clearFocus()
                },
                onSearchSubmit = { focusManager.clearFocus() },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 18.dp, bottom = 10.dp)
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 128.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Optional Google Sign-In & Cloud Sync Card
                if (matchAccountSync) {
                    item(key = "cloud_account_sync") {
                        CloudAccountSection(
                            state = cloudSyncState,
                            glassFill = glassFill,
                            innerGlassFill = innerGlassFill,
                            glassBorder = glassBorder,
                            dividerColor = dividerColor,
                            onSignInWithGoogle = onSignInWithGoogle,
                            onSyncNow = onSyncCloudNow,
                            onSignOut = onSignOutCloud,
                            onDeleteAccount = onDeleteCloudAccount,
                            onDismissMessage = onDismissCloudSyncMessage,
                            forceExpanded = isSearching
                        )
                    }
                }

                // Quick-Access Translucent Accent-Glass Pills: Equalizer & Stats
                if (matchEqualizer || matchStats) {
                    item(key = "quick_pills") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (matchEqualizer) {
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(SquircleShape(18.dp))
                                        .clickable(onClick = onOpenEqualizer)
                                        .testTag("settings_open_eq"),
                                    shape = SquircleShape(18.dp),
                                    color = glassFill,
                                    border = BorderStroke(1.dp, glassBorder)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(SquircleShape(10.dp))
                                                .background(tokens.accent.copy(alpha = 0.12f))
                                                .border(1.dp, tokens.accent.copy(alpha = 0.24f), SquircleShape(10.dp)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                Icons.Rounded.Equalizer,
                                                contentDescription = null,
                                                tint = tokens.accent,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                "Equalizer",
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                                color = tokens.fgPrimary
                                            )
                                            Text(
                                                if (settings.eqEnabled) settings.eqPreset.label else "Off",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = tokens.fgSecondary
                                            )
                                        }
                                    }
                                }
                            }

                            if (matchStats) {
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(SquircleShape(18.dp))
                                        .clickable(onClick = onOpenStats)
                                        .testTag("settings_open_stats"),
                                    shape = SquircleShape(18.dp),
                                    color = glassFill,
                                    border = BorderStroke(1.dp, glassBorder)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(SquircleShape(10.dp))
                                                .background(tokens.accent.copy(alpha = 0.12f))
                                                .border(1.dp, tokens.accent.copy(alpha = 0.24f), SquircleShape(10.dp)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                Icons.Rounded.BarChart,
                                                contentDescription = null,
                                                tint = tokens.accent,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                "Stats",
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                                color = tokens.fgPrimary
                                            )
                                            Text(
                                                "Local insights",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = tokens.fgSecondary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // App Update Card (only when a newer version is available)
                val availableUpdate = updateState.availableUpdate
                if (availableUpdate != null && (!isSearching || matchUpdate)) {
                    item(key = "app_update_card") {
                        Surface(
                            shape = SquircleShape(24.dp),
                            color = glassFill,
                            border = BorderStroke(1.5.dp, tokens.accent.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_app_update_card")
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.SystemUpdate,
                                        contentDescription = "App update available",
                                        tint = tokens.accent,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "App Update Available",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = tokens.fgPrimary
                                        )
                                        Text(
                                            text = "v${BuildConfig.VERSION_NAME} → v${availableUpdate.versionName}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = tokens.accent
                                        )
                                    }
                                }

                                if (availableUpdate.releaseNotes.isNotBlank()) {
                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        text = availableUpdate.releaseNotes,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.fgSecondary
                                    )
                                }

                                if (updateState.isDownloading) {
                                    Spacer(Modifier.height(12.dp))
                                    if (updateState.totalBytes > 0L) {
                                        LinearProgressIndicator(
                                            progress = { updateState.downloadProgress },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(SquircleShape(6.dp)),
                                            color = tokens.accent,
                                            trackColor = innerGlassFill
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        val downloadedMb = updateState.downloadedBytes / (1024f * 1024f)
                                        val totalMb = updateState.totalBytes / (1024f * 1024f)
                                        Text(
                                            text = String.format(
                                                "Downloading update... %.1f / %.1f MB (%d%%)",
                                                downloadedMb,
                                                totalMb,
                                                (updateState.downloadProgress * 100).toInt()
                                            ),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = tokens.fgSecondary
                                        )
                                    } else {
                                        LinearProgressIndicator(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(SquircleShape(6.dp)),
                                            color = tokens.accent,
                                            trackColor = innerGlassFill
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        val downloadedMb = updateState.downloadedBytes / (1024f * 1024f)
                                        Text(
                                            text = String.format("Downloading update... %.1f MB", downloadedMb),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = tokens.fgSecondary
                                        )
                                    }
                                }

                                if (!updateState.errorMessage.isNullOrBlank()) {
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = updateState.errorMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.statusError
                                    )
                                }

                                Spacer(Modifier.height(12.dp))
                                val buttonText = when {
                                    updateState.isDownloading -> "Downloading..."
                                    updateState.needsInstallPermission -> "Install Update Now"
                                    updateState.downloadedApkPath != null -> "Install v${availableUpdate.versionName}"
                                    else -> "Download & Install v${availableUpdate.versionName}"
                                }
                                Button(
                                    onClick = onDownloadAndInstallUpdate,
                                    enabled = !updateState.isDownloading,
                                    shape = SquircleShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = tokens.accent,
                                        contentColor = tokens.onAccent
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("settings_update_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(text = buttonText, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }

                // ──────────────────────────────────────────────────────────────
                // GROUP 1: PROFILE & TASTE (Your Name, Artists, Disliked Songs)
                // ──────────────────────────────────────────────────────────────
                if (showProfileGroup) {
                    item(key = "header_profile_taste") {
                        SettingsCategoryHeader("PROFILE & TASTE")
                    }

                    // 1. Your Name
                    if (matchYourName) {
                        item(key = "card_your_name") {
                            val trimmedName = nameDraft.trim()
                            val isNameValid = PreferencesRepository.isValidUserName(trimmedName)
                            val canSaveName = isNameValid && trimmedName != settings.userName
                            ExpandableSettingsCard(
                                icon = Icons.Outlined.Person,
                                accentBadge = true,
                                title = "Your Name",
                                subtitle = settings.userName.ifBlank { "Not set" },
                                expanded = isSearching || profileExpanded,
                                onToggle = { profileExpanded = !profileExpanded },
                                tag = "settings_profile_dropdown"
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        SettingsCompactInputField(
                                            value = nameDraft,
                                            onValueChange = { updated ->
                                                if (updated.length <= PreferencesRepository.MAX_NAME_LENGTH) {
                                                    nameDraft = updated
                                                }
                                            },
                                            placeholder = "Enter your name",
                                            imeAction = ImeAction.Done,
                                            onImeAction = {
                                                if (canSaveName) {
                                                    onUpdateUserName(trimmedName)
                                                    focusManager.clearFocus()
                                                }
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("settings_user_name_input")
                                        )

                                        val saveBtnFill = when {
                                            canSaveName -> tokens.accent.copy(alpha = 0.18f)
                                            tokens.isDark -> Color.White.copy(alpha = 0.045f)
                                            else -> tokens.bgOverlay
                                        }
                                        val saveBtnBorder = when {
                                            canSaveName -> tokens.accent.copy(alpha = 0.45f)
                                            tokens.isDark -> Color.White.copy(alpha = 0.09f)
                                            else -> tokens.hairlineDefault
                                        }
                                        val saveBtnText = if (canSaveName) tokens.accent else tokens.fgTertiary

                                        Surface(
                                            modifier = Modifier
                                                .height(46.dp)
                                                .clip(SquircleShape(12.dp))
                                                .clickable(enabled = canSaveName) {
                                                    onUpdateUserName(trimmedName)
                                                    focusManager.clearFocus()
                                                }
                                                .testTag("settings_save_name_button"),
                                            shape = SquircleShape(12.dp),
                                            color = saveBtnFill,
                                            border = BorderStroke(1.dp, saveBtnBorder)
                                        ) {
                                            Box(
                                                modifier = Modifier.padding(horizontal = 18.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "Save",
                                                    style = MaterialTheme.typography.labelLarge.copy(
                                                        fontWeight = FontWeight.SemiBold
                                                    ),
                                                    color = saveBtnText
                                                )
                                            }
                                        }
                                    }

                                    val showLengthWarning = trimmedName.isNotEmpty() && !isNameValid
                                    Text(
                                        text = if (showLengthWarning) {
                                            "Must be 4–15 characters · ${trimmedName.length}/15"
                                        } else {
                                            "4–15 characters · ${trimmedName.length}/15"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (showLengthWarning) tokens.statusWarning else tokens.fgTertiary
                                    )
                                }
                            }
                        }
                    }

                    // 2. Artists
                    if (matchArtists) {
                        item(key = "card_artists") {
                            val artistsSubtitle = if (settings.favoriteArtists.isEmpty()) {
                                "None selected"
                            } else {
                                val preview = settings.favoriteArtists.take(3).joinToString(", ")
                                val extra = if (settings.favoriteArtists.size > 3) {
                                    " +${settings.favoriteArtists.size - 3}"
                                } else {
                                    ""
                                }
                                "$preview$extra"
                            }

                            ExpandableSettingsCard(
                                icon = Icons.Outlined.Groups,
                                accentBadge = true,
                                title = "Artists",
                                subtitle = artistsSubtitle,
                                expanded = isSearching || artistsExpanded,
                                onToggle = { artistsExpanded = !artistsExpanded },
                                tag = "settings_artists_dropdown"
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(
                                        text = "Pick favorite artists to personalize your music feed.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = tokens.fgSecondary
                                    )

                                    if (settings.favoriteArtists.isNotEmpty()) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            settings.favoriteArtists.forEach { artist ->
                                                Surface(
                                                    shape = SquircleShape(10.dp),
                                                    color = tokens.accent.copy(alpha = 0.12f),
                                                    border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.35f))
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(
                                                            start = 12.dp,
                                                            end = 6.dp,
                                                            top = 6.dp,
                                                            bottom = 6.dp
                                                        ),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        Text(
                                                            text = artist,
                                                            style = MaterialTheme.typography.labelLarge,
                                                            color = tokens.accent
                                                        )
                                                        Box(
                                                            modifier = Modifier
                                                                .size(20.dp)
                                                                .clip(CircleShape)
                                                                .clickable { onRemoveFavoriteArtist(artist) },
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Close,
                                                                contentDescription = "Remove $artist",
                                                                tint = tokens.accent,
                                                                modifier = Modifier.size(14.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    val trimmedArtistDraft = artistSearchQuery.trim()
                                    val canDirectAdd = trimmedArtistDraft.length >= 2 &&
                                        settings.favoriteArtists.none { it.equals(trimmedArtistDraft, ignoreCase = true) }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        SettingsCompactInputField(
                                            value = artistSearchQuery,
                                            onValueChange = {
                                                artistSearchQuery = it
                                                onSearchArtists(it)
                                            },
                                            placeholder = "Search & add artist...",
                                            imeAction = ImeAction.Done,
                                            onImeAction = {
                                                if (canDirectAdd) {
                                                    onAddFavoriteArtist(trimmedArtistDraft)
                                                    artistSearchQuery = ""
                                                    onSearchArtists("")
                                                }
                                            },
                                            trailingContent = {
                                                when {
                                                    isSearchingArtists -> CircularProgressIndicator(
                                                        modifier = Modifier.size(16.dp),
                                                        strokeWidth = 2.dp,
                                                        color = tokens.accent
                                                    )
                                                    artistSearchQuery.isNotEmpty() -> Box(
                                                        modifier = Modifier
                                                            .size(24.dp)
                                                            .clip(CircleShape)
                                                            .clickable {
                                                                artistSearchQuery = ""
                                                                onSearchArtists("")
                                                            },
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Icon(
                                                            Icons.Rounded.Close,
                                                            contentDescription = "Clear",
                                                            tint = tokens.fgSecondary,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                }
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("settings_artist_search_field")
                                        )

                                        Surface(
                                            modifier = Modifier
                                                .height(46.dp)
                                                .clip(SquircleShape(12.dp))
                                                .clickable {
                                                    if (canDirectAdd) {
                                                        onAddFavoriteArtist(trimmedArtistDraft)
                                                        artistSearchQuery = ""
                                                        onSearchArtists("")
                                                    } else if (trimmedArtistDraft.isNotEmpty()) {
                                                        onSearchArtists(trimmedArtistDraft)
                                                    }
                                                }
                                                .testTag("settings_artist_search_button"),
                                            shape = SquircleShape(12.dp),
                                            color = tokens.accent.copy(alpha = 0.16f),
                                            border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.28f))
                                        ) {
                                            Box(
                                                modifier = Modifier.padding(horizontal = 18.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "Add",
                                                    style = MaterialTheme.typography.labelLarge.copy(
                                                        fontWeight = FontWeight.SemiBold
                                                    ),
                                                    color = tokens.accent
                                                )
                                            }
                                        }
                                    }

                                    // Live catalog search suggestions while typing
                                    if (trimmedArtistDraft.isNotEmpty()) {
                                        val liveSuggestions = artistSearchResults.filterNot { res ->
                                            settings.favoriteArtists.any { it.equals(res.name, ignoreCase = true) }
                                        }
                                        if (liveSuggestions.isNotEmpty()) {
                                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                liveSuggestions.take(5).forEach { suggestion ->
                                                    Surface(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clip(SquircleShape(10.dp))
                                                            .clickable {
                                                                onAddFavoriteArtist(suggestion.name)
                                                                artistSearchQuery = ""
                                                                onSearchArtists("")
                                                            },
                                                        shape = SquircleShape(10.dp),
                                                        color = innerGlassFill,
                                                        border = BorderStroke(1.dp, glassBorder)
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(
                                                                horizontal = 12.dp,
                                                                vertical = 10.dp
                                                            ),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.SpaceBetween
                                                        ) {
                                                            Column(modifier = Modifier.weight(1f)) {
                                                                Text(
                                                                    suggestion.name,
                                                                    style = MaterialTheme.typography.titleSmall,
                                                                    color = tokens.fgPrimary
                                                                )
                                                                Text(
                                                                    suggestion.category,
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = tokens.fgTertiary
                                                                )
                                                            }
                                                            Icon(
                                                                imageVector = Icons.Rounded.Add,
                                                                contentDescription = "Add ${suggestion.name}",
                                                                tint = tokens.accent,
                                                                modifier = Modifier.size(18.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    // Default quick-pick Suggested chips
                                    val availableSuggested = DEFAULT_SUGGESTED_ARTISTS.filterNot { candidate ->
                                        settings.favoriteArtists.any { it.equals(candidate, ignoreCase = true) }
                                    }
                                    if (availableSuggested.isNotEmpty()) {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                text = "Suggested",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = tokens.fgTertiary
                                            )
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                availableSuggested.forEach { suggested ->
                                                    Surface(
                                                        modifier = Modifier
                                                            .clip(SquircleShape(10.dp))
                                                            .clickable { onAddFavoriteArtist(suggested) },
                                                        shape = SquircleShape(10.dp),
                                                        color = innerGlassFill,
                                                        border = BorderStroke(1.dp, glassBorder)
                                                    ) {
                                                        Text(
                                                            text = "+ $suggested",
                                                            style = MaterialTheme.typography.labelLarge.copy(
                                                                fontWeight = FontWeight.Medium
                                                            ),
                                                            color = tokens.fgSecondary,
                                                            modifier = Modifier.padding(
                                                                horizontal = 13.dp,
                                                                vertical = 8.dp
                                                            )
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 3. Disliked Songs
                    if (matchDisliked) {
                        item(key = "card_disliked_songs") {
                            val dislikedCount = settings.blockedSmartTrackIds.size
                            ExpandableSettingsCard(
                                icon = Icons.Rounded.ThumbDownOffAlt,
                                accentBadge = false,
                                title = "Disliked Songs",
                                subtitle = if (dislikedCount == 0) {
                                    "No disliked songs"
                                } else {
                                    "$dislikedCount song${if (dislikedCount == 1) "" else "s"} hidden from suggestions"
                                },
                                expanded = isSearching || dislikedExpanded,
                                onToggle = { dislikedExpanded = !dislikedExpanded },
                                tag = "settings_section_disliked_songs"
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    SettingsInfoBox(
                                        text = "Disliked songs are excluded from Home recommendations, auto-queue, and Smart Downloads. Remove any song below to allow it again."
                                    )

                                    if (dislikedItems.isEmpty()) {
                                        val dashedColor = if (tokens.isDark) {
                                            Color.White.copy(alpha = 0.13f)
                                        } else {
                                            tokens.hairlineStrong
                                        }
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .drawBehind {
                                                    val cr = 14.dp.toPx()
                                                    drawRoundRect(
                                                        color = dashedColor,
                                                        cornerRadius = CornerRadius(cr, cr),
                                                        style = Stroke(
                                                            width = 1.dp.toPx(),
                                                            pathEffect = PathEffect.dashPathEffect(
                                                                floatArrayOf(6.dp.toPx(), 5.dp.toPx()),
                                                                0f
                                                            )
                                                        )
                                                    )
                                                }
                                                .padding(horizontal = 16.dp, vertical = 22.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "You haven't disliked any songs yet.",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = tokens.fgTertiary,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    } else {
                                        dislikedItems.forEach { item ->
                                            Surface(
                                                shape = SquircleShape(14.dp),
                                                color = innerGlassFill,
                                                border = BorderStroke(1.dp, glassBorder),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    ShadeArtwork(
                                                        url = item.artworkUrl,
                                                        title = item.title,
                                                        size = 40.dp,
                                                        cornerRadius = 10.dp
                                                    )
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = item.title,
                                                            style = MaterialTheme.typography.titleSmall.copy(
                                                                fontWeight = FontWeight.SemiBold
                                                            ),
                                                            color = tokens.fgPrimary,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = item.artist,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = tokens.fgSecondary,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    Surface(
                                                        modifier = Modifier
                                                            .clip(SquircleShape(10.dp))
                                                            .clickable { onRemoveDislikedTrack(item.id) }
                                                            .testTag("remove_disliked_${item.id}"),
                                                        shape = SquircleShape(10.dp),
                                                        color = tokens.accent.copy(alpha = 0.14f),
                                                        border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.35f))
                                                    ) {
                                                        Text(
                                                            text = "Remove",
                                                            style = MaterialTheme.typography.labelSmall.copy(
                                                                fontWeight = FontWeight.SemiBold
                                                            ),
                                                            color = tokens.accent,
                                                            modifier = Modifier.padding(
                                                                horizontal = 12.dp,
                                                                vertical = 6.dp
                                                            )
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 4. Blocked Artists (shown when non-empty)
                    if (matchBlockedArtists) {
                        item(key = "card_blocked_artists") {
                            SettingsCard(
                                title = "Blocked Artists",
                                subtitle = "Filtered from discovery and mixes"
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    blockedArtists.forEach { artist ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(SquircleShape(12.dp))
                                                .background(innerGlassFill)
                                                .border(1.dp, glassBorder, SquircleShape(12.dp))
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                artist.displayName,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = tokens.fgPrimary
                                            )
                                            IconButton(onClick = { onUnblockArtist(artist.artistNameLower) }) {
                                                Icon(
                                                    Icons.Rounded.Close,
                                                    contentDescription = "Unblock",
                                                    tint = tokens.fgSecondary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // ──────────────────────────────────────────────────────────────
                // GROUP 2: APPEARANCE (kept exactly as in current app)
                // ──────────────────────────────────────────────────────────────
                if (matchAppearance) {
                    item(key = "header_appearance") {
                        SettingsCategoryHeader("APPEARANCE")
                    }
                    item(key = "card_appearance") {
                        AppearanceSettingsCard(
                            themePreset = settings.themePreset,
                            accentPreset = settings.accentPreset,
                            appIconPreset = settings.appIconPreset,
                            expanded = isSearching || appearanceExpanded,
                            onToggle = { appearanceExpanded = !appearanceExpanded },
                            onSelectTheme = onSelectTheme,
                            onSelectAccent = onSelectAccent,
                            onSelectAppIcon = onSelectAppIcon
                        )
                    }
                }

                // ──────────────────────────────────────────────────────────────
                // GROUP 3: AUDIO & PLAYBACK
                // (Playback & Data, Constant Volume, Audio & Headphones)
                // ──────────────────────────────────────────────────────────────
                if (showAudioGroup) {
                    item(key = "header_audio_playback") {
                        SettingsCategoryHeader("AUDIO & PLAYBACK")
                    }

                    // 1. Playback & Data
                    if (matchPlaybackData) {
                        item(key = "card_playback_data") {
                            val qualityLabel = when (settings.streamingQuality.lowercase()) {
                                "low" -> "Low (64k)"
                                "medium" -> "Medium (128k)"
                                "auto" -> "Auto"
                                else -> "High (Best)"
                            }
                            val cacheSizeLabel = if (appCacheBytes >= 1024L * 1024L) {
                                String.format("%.1f MB", appCacheBytes / (1024.0 * 1024.0))
                            } else {
                                "${(appCacheBytes / 1024L).coerceAtLeast(0L)} KB"
                            }
                            val playbackSubtitle = if (settings.dataSaverEnabled) {
                                "Data Saver · $cacheSizeLabel cached"
                            } else {
                                "$qualityLabel · $cacheSizeLabel cached"
                            }

                            ExpandableSettingsCard(
                                icon = Icons.Rounded.GraphicEq,
                                accentBadge = true,
                                title = "Playback & Data",
                                subtitle = playbackSubtitle,
                                expanded = isSearching || playbackDataExpanded,
                                onToggle = { playbackDataExpanded = !playbackDataExpanded },
                                tag = "settings_playback_data_dropdown"
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                    SettingsToggleRow(
                                        title = "Data Saver Mode",
                                        subtitle = "Lower bitrate & pause queue pre-caching on mobile data",
                                        checked = settings.dataSaverEnabled,
                                        onCheckedChange = onToggleDataSaver,
                                        tag = "toggle_data_saver_mode"
                                    )

                                    HorizontalDivider(thickness = 1.dp, color = dividerColor)

                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text(
                                            text = "Streaming Audio Quality",
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = if (!settings.dataSaverEnabled) tokens.fgPrimary else tokens.fgTertiary
                                        )
                                        SettingsSegmentedRow(
                                            options = listOf(
                                                "auto" to "Auto",
                                                "low" to "64k",
                                                "medium" to "128k",
                                                "high" to "Best"
                                            ),
                                            selectedKey = settings.streamingQuality.lowercase(),
                                            enabled = !settings.dataSaverEnabled,
                                            onSelect = onSelectStreamingQuality,
                                            tagProvider = { id -> "streaming_quality_$id" }
                                        )
                                        if (settings.dataSaverEnabled) {
                                            Text(
                                                text = "Data Saver automatically locks streaming to Low quality (~64–72 kbps) to minimize data usage.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = tokens.accent
                                            )
                                        }
                                    }

                                    HorizontalDivider(thickness = 1.dp, color = dividerColor)

                                    // Hide short songs toggle & threshold selector
                                    var customDurationDraft by rememberSaveable(settings.minSongDurationMs) {
                                        mutableStateOf((settings.minSongDurationMs / 1000L).toString())
                                    }
                                    var showCustomDurationInput by rememberSaveable {
                                        mutableStateOf(settings.minSongDurationMs !in ShortSongFilter.PRESET_DURATIONS_MS)
                                    }
                                    SettingsToggleRow(
                                        title = "Hide short songs",
                                        subtitle = "Hide & skip clips, ringtones & voice notes shorter than ${ShortSongFilter.formatThresholdLabel(settings.minSongDurationMs)}",
                                        checked = settings.hideShortSongsEnabled,
                                        onCheckedChange = onToggleHideShortSongs,
                                        tag = "toggle_hide_short_songs"
                                    )
                                    AnimatedVisibility(visible = settings.hideShortSongsEnabled) {
                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            val isCustomSelected = showCustomDurationInput ||
                                                settings.minSongDurationMs !in ShortSongFilter.PRESET_DURATIONS_MS
                                            val selectedKey = if (isCustomSelected) {
                                                "custom"
                                            } else {
                                                settings.minSongDurationMs.toString()
                                            }
                                            SettingsSegmentedRow(
                                                options = ShortSongFilter.PRESET_DURATIONS_MS.map { ms ->
                                                    ms.toString() to ShortSongFilter.formatCompactLabel(ms)
                                                } + ("custom" to "Custom"),
                                                selectedKey = selectedKey,
                                                onSelect = { key ->
                                                    if (key == "custom") {
                                                        showCustomDurationInput = true
                                                    } else {
                                                        showCustomDurationInput = false
                                                        key.toLongOrNull()?.let(onSelectMinSongDurationMs)
                                                    }
                                                },
                                                tagProvider = { id -> "min_song_duration_$id" }
                                            )
                                            if (isCustomSelected) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    SettingsCompactInputField(
                                                        value = customDurationDraft,
                                                        onValueChange = { raw ->
                                                            customDurationDraft = raw.filter { it.isDigit() }.take(3)
                                                        },
                                                        placeholder = "Seconds (5–600)",
                                                        imeAction = ImeAction.Done,
                                                        onImeAction = {
                                                            val sec = customDurationDraft.toLongOrNull()
                                                            if (sec != null && sec in 5..600) {
                                                                onSelectMinSongDurationMs(sec * 1000L)
                                                                focusManager.clearFocus()
                                                            }
                                                        },
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .testTag("custom_min_duration_input")
                                                    )
                                                    Surface(
                                                        modifier = Modifier
                                                            .height(46.dp)
                                                            .clip(SquircleShape(12.dp))
                                                            .clickable {
                                                                val sec = customDurationDraft.toLongOrNull()
                                                                if (sec != null && sec in 5..600) {
                                                                    onSelectMinSongDurationMs(sec * 1000L)
                                                                    focusManager.clearFocus()
                                                                }
                                                            }
                                                            .testTag("custom_min_duration_apply"),
                                                        shape = SquircleShape(12.dp),
                                                        color = tokens.accent.copy(alpha = 0.16f),
                                                        border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.30f))
                                                    ) {
                                                        Box(
                                                            modifier = Modifier.padding(horizontal = 16.dp),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            Text(
                                                                text = "Apply",
                                                                style = MaterialTheme.typography.labelLarge.copy(
                                                                    fontWeight = FontWeight.SemiBold
                                                                ),
                                                                color = tokens.accent
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    if (isStepSensorAvailable) {
                                        HorizontalDivider(thickness = 1.dp, color = dividerColor)

                                        SettingsToggleRow(
                                            title = "Step Sync speed nudge (±4%)",
                                            subtitle = "Subtly adjust tempo up to 4% without changing pitch while walking",
                                            checked = settings.stepSyncSpeedNudgeEnabled,
                                            onCheckedChange = onToggleStepSyncSpeedNudge,
                                            tag = "settings_step_sync_speed_nudge"
                                        )
                                    }

                                    HorizontalDivider(thickness = 1.dp, color = dividerColor)

                                    SettingsToggleRow(
                                        title = "Living Cover",
                                        subtitle = "Animated jellyfish cover reacting to your music; tap album art to switch",
                                        checked = settings.livingCoverEnabled,
                                        onCheckedChange = onToggleLivingCover,
                                        tag = "settings_living_cover_toggle"
                                    )

                                    HorizontalDivider(thickness = 1.dp, color = dividerColor)

                                    SettingsToggleRow(
                                        title = "Skip Memory",
                                        subtitle = "Learn which songs fit each time of day in shuffle, autoplay, and smart playlists",
                                        checked = settings.skipMemoryEnabled,
                                        onCheckedChange = onToggleSkipMemory,
                                        tag = "settings_skip_memory_toggle"
                                    )

                                    SettingsActionRow(
                                        title = "Skip Memory data",
                                        subtitle = "View what was learned on this phone",
                                        actionLabel = "View",
                                        onAction = onViewSkipMemoryLearned,
                                        actionTag = "settings_skip_memory_view"
                                    )

                                    SettingsActionRow(
                                        title = "Reset Skip Memory",
                                        subtitle = "Clear all time-of-day play and skip counts",
                                        actionLabel = "Reset all",
                                        onAction = onResetSkipMemory,
                                        actionTag = "settings_skip_memory_reset"
                                    )

                                    HorizontalDivider(thickness = 1.dp, color = dividerColor)

                                    SettingsActionRow(
                                        title = "Storage & Cache",
                                        subtitle = "$cacheSizeLabel cached · Auto-cleans after 7 days",
                                        actionLabel = "Clear",
                                        onAction = onClearAppCache,
                                        actionTag = "settings_clear_app_cache_button"
                                    )
                                }
                            }
                        }
                    }

                    // 2. Constant Volume
                    if (matchConstantVolume) {
                        item(key = "card_constant_volume") {
                            val normModeLabel = when (settings.loudnessNormMode.lowercase()) {
                                "off" -> "Off"
                                "album" -> "Album"
                                else -> "Track"
                            }
                            val targetLabel = when (settings.loudnessTargetLevel.lowercase()) {
                                "quiet" -> "-18 LUFS"
                                "loud" -> "-11 LUFS"
                                else -> "-14 LUFS"
                            }
                            val cvSubtitle = if (settings.loudnessNormMode.equals("off", ignoreCase = true)) {
                                "Off · Original mastered loudness"
                            } else {
                                "$normModeLabel · $targetLabel · Safe (-1 dBFS)"
                            }
                            val (cachedCount, cachedBytes) = remember(
                                constantVolumeExpanded,
                                isSearching,
                                loudnessCacheRefreshTick
                            ) {
                                loudnessCacheStatsProvider()
                            }
                            val cachedKb = ((cachedBytes + 1023L) / 1024L).coerceAtLeast(0L)

                            ExpandableSettingsCard(
                                icon = Icons.AutoMirrored.Outlined.VolumeUp,
                                accentBadge = true,
                                title = "Constant Volume",
                                subtitle = cvSubtitle,
                                expanded = isSearching || constantVolumeExpanded,
                                onToggle = { constantVolumeExpanded = !constantVolumeExpanded },
                                tag = "settings_constant_volume_dropdown"
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text(
                                            text = "Normalization Mode",
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = tokens.fgPrimary
                                        )
                                        SettingsSegmentedRow(
                                            options = listOf(
                                                "off" to "Off",
                                                "track" to "Track",
                                                "album" to "Album"
                                            ),
                                            selectedKey = settings.loudnessNormMode.lowercase(),
                                            onSelect = onSelectLoudnessMode,
                                            tagProvider = { id -> "loudness_mode_$id" }
                                        )
                                    }

                                    val normActive = !settings.loudnessNormMode.equals("off", ignoreCase = true)
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text(
                                            text = "Target Loudness Level",
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = if (normActive) tokens.fgPrimary else tokens.fgTertiary
                                        )
                                        SettingsSegmentedRow(
                                            options = listOf(
                                                "quiet" to "Quiet (-18)",
                                                "normal" to "Normal (-14)",
                                                "loud" to "Loud (-11)"
                                            ),
                                            selectedKey = settings.loudnessTargetLevel.lowercase(),
                                            enabled = normActive,
                                            onSelect = onSelectLoudnessTarget,
                                            tagProvider = { id -> "loudness_target_$id" }
                                        )
                                    }

                                    HorizontalDivider(thickness = 1.dp, color = dividerColor)

                                    SettingsToggleRow(
                                        title = "Pre-analyze next songs",
                                        subtitle = "Quietly measure next 2–3 songs; paused on low battery",
                                        checked = settings.loudnessPreAnalyzeNext,
                                        onCheckedChange = onToggleLoudnessPreAnalyze,
                                        tag = "toggle_loudness_pre_analyze"
                                    )

                                    HorizontalDivider(thickness = 1.dp, color = dividerColor)

                                    SettingsActionRow(
                                        title = "Loudness Cache",
                                        subtitle = "$cachedCount song${if (cachedCount == 1) "" else "s"} · $cachedKb KB on disk",
                                        actionLabel = "Clear",
                                        onAction = {
                                            onClearLoudnessCache()
                                            loudnessCacheRefreshTick++
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // 3. Audio & Headphones
                    if (matchAudioHeadphones) {
                        item(key = "card_audio_headphones") {
                            ExpandableSettingsCard(
                                icon = Icons.Outlined.Headphones,
                                accentBadge = false,
                                title = "Audio & Headphones",
                                subtitle = "Focus, ducking & headset controls",
                                expanded = isSearching || audioHeadphonesExpanded,
                                onToggle = { audioHeadphonesExpanded = !audioHeadphonesExpanded },
                                tag = "settings_audio_headphones_dropdown"
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                    // Sub-section 1: SMART PAUSE & DUCKING
                                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        SettingsInnerSectionLabel("SMART PAUSE & DUCKING")
                                        SettingsToggleRow(
                                            title = "Pause when headphones disconnect",
                                            checked = settings.pauseOnHeadphonesUnplugged,
                                            onCheckedChange = onTogglePauseOnUnplug,
                                            tag = "toggle_pause_unplug"
                                        )
                                        SettingsToggleRow(
                                            title = "Pause when another app plays audio",
                                            checked = settings.pauseOnOtherAppAudio,
                                            onCheckedChange = onTogglePauseOnOtherAppAudio,
                                            tag = "toggle_pause_other_app"
                                        )
                                        SettingsToggleRow(
                                            title = "Lower volume for navigation & notifications",
                                            checked = settings.duckOnNotifications,
                                            onCheckedChange = onToggleDuckOnNotifications,
                                            tag = "toggle_duck_notifications"
                                        )
                                    }

                                    HorizontalDivider(thickness = 1.dp, color = dividerColor)

                                    // Sub-section 2: AUTO-RESUME
                                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        SettingsInnerSectionLabel("AUTO-RESUME")
                                        SettingsToggleRow(
                                            title = "Resume after calls",
                                            checked = settings.resumeAfterCalls,
                                            onCheckedChange = onToggleResumeAfterCalls,
                                            tag = "toggle_resume_calls"
                                        )
                                        SettingsToggleRow(
                                            title = "Resume when headphones connect",
                                            checked = settings.resumeOnWiredConnect,
                                            onCheckedChange = onToggleResumeOnWiredConnect,
                                            tag = "toggle_resume_wired"
                                        )
                                        SettingsToggleRow(
                                            title = "Resume when Bluetooth connects",
                                            subtitle = "Never auto-resumes on phone speaker",
                                            checked = settings.autoResumeOnBluetoothReconnect,
                                            onCheckedChange = { enable ->
                                                if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                                    val granted = ContextCompat.checkSelfPermission(
                                                        localContext,
                                                        Manifest.permission.BLUETOOTH_CONNECT
                                                    ) == PackageManager.PERMISSION_GRANTED
                                                    if (!granted) {
                                                        btPermissionLauncher.launch(
                                                            Manifest.permission.BLUETOOTH_CONNECT
                                                        )
                                                    } else {
                                                        onToggleBtAutoResume(true)
                                                    }
                                                } else {
                                                    onToggleBtAutoResume(enable)
                                                }
                                            },
                                            tag = "toggle_bt_auto_resume"
                                        )

                                        AnimatedVisibility(visible = settings.autoResumeOnBluetoothReconnect) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(top = 4.dp),
                                                verticalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                SettingsToggleRow(
                                                    title = "Same device only",
                                                    subtitle = "Only resume when the same Bluetooth device reconnects",
                                                    checked = settings.btAutoResumeSameDeviceOnly,
                                                    onCheckedChange = onToggleBtSameDeviceOnly,
                                                    tag = "toggle_bt_same_device"
                                                )
                                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Text(
                                                        text = "Auto-resume time window",
                                                        style = MaterialTheme.typography.titleSmall.copy(
                                                            fontWeight = FontWeight.SemiBold
                                                        ),
                                                        color = tokens.fgPrimary
                                                    )
                                                    SettingsSegmentedRow(
                                                        options = listOf(
                                                            "5" to "5 min",
                                                            "10" to "10 min",
                                                            "30" to "30 min"
                                                        ),
                                                        selectedKey = settings.btAutoResumeWindowMin.toString(),
                                                        onSelect = { key ->
                                                            key.toIntOrNull()?.let(onSelectBtWindowMin)
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    HorizontalDivider(thickness = 1.dp, color = dividerColor)

                                    // Headset long-press action
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text(
                                            text = "Headset long-press action",
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = tokens.fgPrimary
                                        )
                                        SettingsSegmentedRow(
                                            options = listOf(
                                                "none" to "Assistant",
                                                "like" to "Favorite",
                                                "dislike" to "Dislike"
                                            ),
                                            selectedKey = settings.headsetLongPressAction.lowercase(),
                                            onSelect = onSelectHeadsetLongPress
                                        )
                                    }

                                    // OEM battery unrestricted tip callout box
                                    SettingsInfoBox(
                                        text = "On Samsung, Xiaomi/HyperOS, Oppo, or Vivo devices, set JellyBeat's battery mode to Unrestricted if background Bluetooth controls pause unexpectedly.",
                                        leadingIcon = Icons.Outlined.Info
                                    )
                                }
                            }
                        }
                    }
                }

                // ──────────────────────────────────────────────────────────────
                // GROUP 4: DOWNLOADS & STORAGE (Smart Downloads)
                // ──────────────────────────────────────────────────────────────
                if (matchSmartDownloads) {
                    item(key = "header_downloads_storage") {
                        SettingsCategoryHeader("DOWNLOADS & STORAGE")
                    }
                    item(key = "card_smart_downloads") {
                        ExpandableSettingsCard(
                            icon = Icons.Outlined.FileDownload,
                            accentBadge = true,
                            title = "Smart Downloads",
                            subtitle = if (settings.autoDownloadPlaylistEnabled) {
                                "Active · ${settings.autoDownloadPlaylistCount} songs offline"
                            } else {
                                "Off"
                            },
                            expanded = isSearching || offlinePlaylistExpanded,
                            onToggle = { offlinePlaylistExpanded = !offlinePlaylistExpanded },
                            tag = "settings_offline_auto_dropdown"
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                SettingsToggleRow(
                                    title = "Smart Downloads",
                                    subtitle = "Auto-download your most loved songs for offline listening",
                                    checked = settings.autoDownloadPlaylistEnabled,
                                    onCheckedChange = onToggleAutoDownloadPlaylist,
                                    tag = "toggle_auto_download_playlist"
                                )

                                if (!settings.autoDownloadPlaylistEnabled && !isSearching) {
                                    SettingsInfoBox(
                                        text = "Enable Smart Downloads to configure offline limits, storage cap, and refresh schedule."
                                    )
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                        HorizontalDivider(thickness = 1.dp, color = dividerColor)

                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Text(
                                                text = "Songs to keep offline",
                                                style = MaterialTheme.typography.titleSmall.copy(
                                                    fontWeight = FontWeight.SemiBold
                                                ),
                                                color = if (settings.autoDownloadPlaylistEnabled) {
                                                    tokens.fgPrimary
                                                } else {
                                                    tokens.fgTertiary
                                                }
                                            )
                                            SettingsSegmentedRow(
                                                options = listOf(20, 40, 60, 80, 100).map { "$it" to "$it" },
                                                selectedKey = settings.autoDownloadPlaylistCount.toString(),
                                                enabled = settings.autoDownloadPlaylistEnabled,
                                                onSelect = { key ->
                                                    key.toIntOrNull()?.let(onSelectAutoDownloadCount)
                                                },
                                                tagProvider = { id -> "auto_download_count_$id" }
                                            )
                                        }

                                        HorizontalDivider(thickness = 1.dp, color = dividerColor)

                                        SettingsToggleRow(
                                            title = "Wi-Fi Only",
                                            subtitle = "Pause Smart Downloads on cellular data",
                                            checked = settings.smartDownloadWifiOnly,
                                            onCheckedChange = onToggleSmartWifiOnly,
                                            tag = "toggle_smart_wifi_only"
                                        )

                                        HorizontalDivider(thickness = 1.dp, color = dividerColor)

                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Text(
                                                text = "Max storage cap",
                                                style = MaterialTheme.typography.titleSmall.copy(
                                                    fontWeight = FontWeight.SemiBold
                                                ),
                                                color = if (settings.autoDownloadPlaylistEnabled) {
                                                    tokens.fgPrimary
                                                } else {
                                                    tokens.fgTertiary
                                                }
                                            )
                                            SettingsSegmentedRow(
                                                options = listOf(1.0f, 2.0f, 4.0f, 8.0f).map { gb ->
                                                    "$gb" to "${gb.toInt()} GB"
                                                },
                                                selectedKey = settings.smartDownloadMaxStorageGb.toString(),
                                                enabled = settings.autoDownloadPlaylistEnabled,
                                                onSelect = { key ->
                                                    key.toFloatOrNull()?.let(onSelectSmartMaxStorageGb)
                                                }
                                            )
                                        }

                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Text(
                                                text = "Download quality",
                                                style = MaterialTheme.typography.titleSmall.copy(
                                                    fontWeight = FontWeight.SemiBold
                                                ),
                                                color = if (settings.autoDownloadPlaylistEnabled) {
                                                    tokens.fgPrimary
                                                } else {
                                                    tokens.fgTertiary
                                                }
                                            )
                                            SettingsSegmentedRow(
                                                options = listOf(
                                                    "saver" to "Saver",
                                                    "balanced" to "Balanced",
                                                    "high" to "High"
                                                ),
                                                selectedKey = settings.smartDownloadQuality.lowercase(),
                                                enabled = settings.autoDownloadPlaylistEnabled,
                                                onSelect = onSelectSmartQuality
                                            )
                                        }

                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Text(
                                                text = "Refresh trigger",
                                                style = MaterialTheme.typography.titleSmall.copy(
                                                    fontWeight = FontWeight.SemiBold
                                                ),
                                                color = if (settings.autoDownloadPlaylistEnabled) {
                                                    tokens.fgPrimary
                                                } else {
                                                    tokens.fgTertiary
                                                }
                                            )
                                            SettingsSegmentedRow(
                                                options = listOf(
                                                    "daily" to "Daily",
                                                    "weekly" to "Weekly",
                                                    "charging_wifi" to "Wi-Fi + Charge"
                                                ),
                                                selectedKey = settings.smartDownloadSchedule.lowercase(),
                                                enabled = settings.autoDownloadPlaylistEnabled,
                                                onSelect = onSelectSmartSchedule
                                            )
                                        }

                                        Surface(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(SquircleShape(14.dp))
                                                .clickable(onClick = onResetSmartLearning)
                                                .testTag("reset_smart_learning_button"),
                                            shape = SquircleShape(14.dp),
                                            color = innerGlassFill,
                                            border = BorderStroke(1.dp, glassBorder)
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 14.dp, vertical = 13.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.Center
                                            ) {
                                                Icon(
                                                    Icons.Rounded.DeleteOutline,
                                                    contentDescription = null,
                                                    tint = tokens.fgSecondary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(Modifier.width(8.dp))
                                                Text(
                                                    "Reset Smart Downloads learning",
                                                    style = MaterialTheme.typography.labelLarge.copy(
                                                        fontWeight = FontWeight.SemiBold
                                                    ),
                                                    color = tokens.fgPrimary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // ──────────────────────────────────────────────────────────────
                // GROUP 5: PRIVACY & FILTERS
                // ──────────────────────────────────────────────────────────────
                if (matchPrivacyFilters) {
                    item(key = "header_privacy_filters") {
                        SettingsCategoryHeader("PRIVACY & FILTERS")
                    }
                    item(key = "card_privacy_filters") {
                        val activePrivacyCount = listOf(
                            settings.privateSession,
                            settings.skipSponsorSegments,
                            settings.skipExplicit,
                            settings.hideLockScreenDetails,
                            settings.saveSearchHistory,
                            settings.playSearchFromResults
                        ).count { it }

                        ExpandableSettingsCard(
                            icon = Icons.Outlined.Shield,
                            accentBadge = false,
                            title = "Privacy & Filters",
                            subtitle = if (activePrivacyCount == 0) "None active" else "$activePrivacyCount active",
                            expanded = isSearching || privacyExpanded,
                            onToggle = { privacyExpanded = !privacyExpanded },
                            tag = "settings_privacy_dropdown"
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                SettingsToggleRow(
                                    title = "Private Session",
                                    subtitle = "Pause recording listening history & stats",
                                    checked = settings.privateSession,
                                    onCheckedChange = onTogglePrivateSession,
                                    tag = "toggle_private_session"
                                )

                                HorizontalDivider(thickness = 1.dp, color = dividerColor)

                                SettingsToggleRow(
                                    title = "Skip Promo & Non-Music Parts",
                                    subtitle = "Auto-skip sponsor reads, dialogue intros & subscribe outros",
                                    checked = settings.skipSponsorSegments,
                                    onCheckedChange = onToggleSkipSponsorSegments,
                                    tag = "toggle_skip_sponsor_segments"
                                )

                                HorizontalDivider(thickness = 1.dp, color = dividerColor)

                                SettingsToggleRow(
                                    title = "Skip Explicit Tracks",
                                    subtitle = "Hide explicit catalog results automatically",
                                    checked = settings.skipExplicit,
                                    onCheckedChange = onToggleSkipExplicit,
                                    tag = "toggle_skip_explicit"
                                )

                                HorizontalDivider(thickness = 1.dp, color = dividerColor)

                                SettingsToggleRow(
                                    title = "Hide Lock Screen Details",
                                    subtitle = "Mark lock screen media notification as private",
                                    checked = settings.hideLockScreenDetails,
                                    onCheckedChange = onToggleHideLockScreenDetails,
                                    tag = "toggle_hide_lockscreen_details"
                                )

                                HorizontalDivider(thickness = 1.dp, color = dividerColor)

                                SettingsToggleRow(
                                    title = "Save Search History",
                                    subtitle = "Remember your last 50 searches for quick suggestions",
                                    checked = settings.saveSearchHistory,
                                    onCheckedChange = onToggleSaveSearchHistory,
                                    tag = "toggle_save_search_history"
                                )

                                HorizontalDivider(thickness = 1.dp, color = dividerColor)

                                SettingsToggleRow(
                                    title = "Play from Search Results",
                                    subtitle = "Queue surrounding search results when tapping a song",
                                    checked = settings.playSearchFromResults,
                                    onCheckedChange = onTogglePlaySearchFromResults,
                                    tag = "toggle_play_search_results"
                                )

                                Spacer(Modifier.height(2.dp))

                                // Centered crimson-tinted destructive button
                                val dangerColor = if (tokens.isDark) Color(0xFFFF6B6B) else tokens.statusError
                                val dangerFill = dangerColor.copy(alpha = if (tokens.isDark) 0.10f else 0.08f)
                                val dangerBorder = dangerColor.copy(alpha = 0.28f)
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(SquircleShape(14.dp))
                                        .clickable(onClick = onClearHistory)
                                        .testTag("clear_history_button"),
                                    shape = SquircleShape(14.dp),
                                    color = dangerFill,
                                    border = BorderStroke(1.dp, dangerBorder)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 13.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = null,
                                            tint = dangerColor,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "Clear local listening history",
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = dangerColor
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // ──────────────────────────────────────────────────────────────
                // GROUP 6: ABOUT ME
                // ──────────────────────────────────────────────────────────────
                if (matchAboutMe) {
                    item(key = "header_about_me") {
                        SettingsCategoryHeader("ABOUT")
                    }
                    item(key = "card_about_me") {
                        val githubRepoUrl = "https://github.com/Sawon76/JellyBeat"

                        Surface(
                            shape = SquircleShape(24.dp),
                            color = glassFill,
                            border = BorderStroke(1.dp, glassBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_about_me_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .clip(SquircleShape(12.dp))
                                            .background(tokens.accent.copy(alpha = 0.12f))
                                            .border(1.dp, tokens.accent.copy(alpha = 0.25f), SquircleShape(12.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Info,
                                            contentDescription = "About me",
                                            tint = tokens.accent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Column {
                                        Text(
                                            text = "About Me",
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            color = tokens.fgPrimary
                                        )
                                        Text(
                                            text = "JellyBeat · v${BuildConfig.VERSION_NAME}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = tokens.fgTertiary
                                        )
                                    }
                                }

                                Text(
                                    text = "I am Sawon Mukherjee, creator of JellyBeat. I built this fast, ad-free, privacy-first music player to make listening simple and enjoyable.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = tokens.fgSecondary
                                )

                                // Clickable GitHub repo card
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(SquircleShape(14.dp))
                                        .clickable {
                                            runCatching {
                                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(githubRepoUrl))
                                                localContext.startActivity(intent)
                                            }
                                        }
                                        .testTag("settings_github_link"),
                                    shape = SquircleShape(14.dp),
                                    color = tokens.accent.copy(alpha = if (tokens.isDark) 0.11f else 0.09f),
                                    border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.30f))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Star,
                                            contentDescription = "Star on GitHub",
                                            tint = tokens.accent,
                                            modifier = Modifier.size(19.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "github.com/Sawon76/JellyBeat",
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                                color = tokens.accent
                                            )
                                            Text(
                                                text = "If you like the app, please consider giving it a star.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = tokens.fgSecondary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Empty search results state
                if (isSearching && !anySearchMatch) {
                    item(key = "empty_settings_search") {
                        Surface(
                            shape = SquircleShape(22.dp),
                            color = glassFill,
                            border = BorderStroke(1.dp, glassBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "No settings found for \"$trimmedSearch\"",
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = tokens.fgPrimary,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = "Try searching for Theme, Bluetooth, Loudness, Cache, Offline, or Privacy.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.fgTertiary,
                                    textAlign = TextAlign.Center
                                )
                                Surface(
                                    modifier = Modifier
                                        .padding(top = 4.dp)
                                        .clip(SquircleShape(10.dp))
                                        .clickable { settingsSearchQuery = "" },
                                    shape = SquircleShape(10.dp),
                                    color = tokens.accent.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.30f))
                                ) {
                                    Text(
                                        text = "Clear search",
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = tokens.accent,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    onSearchSubmit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    var isFocused by remember { mutableStateOf(false) }
    val fill = if (tokens.isDark) Color.White.copy(alpha = 0.055f) else tokens.bgRaised.copy(alpha = 0.90f)
    val border = when {
        isFocused -> tokens.accent.copy(alpha = 0.68f)
        tokens.isDark -> Color.White.copy(alpha = 0.10f)
        else -> tokens.hairlineDefault
    }

    Surface(
        modifier = modifier.height(46.dp),
        shape = SquircleShape(14.dp),
        color = fill,
        border = BorderStroke(1.dp, border)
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
                contentDescription = "Search settings",
                tint = if (isFocused || query.isNotEmpty()) tokens.accent else tokens.fgTertiary,
                modifier = Modifier.size(19.dp)
            )
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = "Search settings...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.fgTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = tokens.fgPrimary),
                    cursorBrush = SolidColor(tokens.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearchSubmit() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { isFocused = it.isFocused }
                        .testTag("settings_search_input")
                )
            }
            if (query.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onClear)
                        .testTag("settings_search_clear"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear search",
                        tint = tokens.fgSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsCategoryHeader(title: String) {
    val tokens = LocalShadeTokens.current
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium.copy(
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.35.sp
        ),
        color = tokens.fgTertiary,
        modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp)
    )
}

@Composable
private fun SettingsInnerSectionLabel(title: String) {
    val tokens = LocalShadeTokens.current
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.15.sp
        ),
        color = tokens.fgTertiary
    )
}

@Composable
private fun SettingsCompactInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    imeAction: ImeAction = ImeAction.Default,
    onImeAction: () -> Unit = {},
    trailingContent: (@Composable () -> Unit)? = null
) {
    val tokens = LocalShadeTokens.current
    var isFocused by remember { mutableStateOf(false) }
    val fill = if (tokens.isDark) Color.Black.copy(alpha = 0.22f) else tokens.bgOverlay.copy(alpha = 0.85f)
    val borderColor = when {
        isFocused -> tokens.accent.copy(alpha = 0.72f)
        tokens.isDark -> Color.White.copy(alpha = 0.10f)
        else -> tokens.hairlineDefault
    }

    Surface(
        modifier = modifier.height(46.dp),
        shape = SquircleShape(12.dp),
        color = fill,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.fgTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = tokens.fgPrimary),
                    cursorBrush = SolidColor(tokens.accent),
                    keyboardOptions = KeyboardOptions(imeAction = imeAction),
                    keyboardActions = KeyboardActions(
                        onDone = { onImeAction() },
                        onSearch = { onImeAction() }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { isFocused = it.isFocused }
                )
            }
            if (trailingContent != null) {
                trailingContent()
            }
        }
    }
}

@Composable
private fun SettingsSegmentedRow(
    options: List<Pair<String, String>>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tagProvider: ((String) -> String)? = null
) {
    val tokens = LocalShadeTokens.current
    val trackFill = if (tokens.isDark) Color.Black.copy(alpha = 0.22f) else tokens.bgOverlay.copy(alpha = 0.85f)
    val trackBorder = if (tokens.isDark) Color.White.copy(alpha = 0.08f) else tokens.hairlineDefault
    val activeTextColor = checkContrastFor(tokens.accent)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = SquircleShape(14.dp),
        color = trackFill,
        border = BorderStroke(1.dp, trackBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEach { (key, label) ->
                val selected = selectedKey.equals(key, ignoreCase = true)
                val segShape = SquircleShape(10.dp)
                val segModifier = Modifier
                    .weight(1f)
                    .clip(segShape)
                    .clickable(enabled = enabled) { onSelect(key) }
                    .let { base ->
                        val tag = tagProvider?.invoke(key)
                        if (tag != null) base.testTag(tag) else base
                    }

                Box(
                    modifier = segModifier
                        .background(
                            if (selected && enabled) tokens.accent else Color.Transparent,
                            segShape
                        )
                        .padding(vertical = 10.dp, horizontal = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (selected && enabled) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = when {
                            !enabled -> tokens.fgDisabled
                            selected -> activeTextColor
                            else -> tokens.fgSecondary
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsActionRow(
    title: String,
    subtitle: String,
    actionLabel: String,
    onAction: () -> Unit,
    actionTag: String? = null
) {
    val tokens = LocalShadeTokens.current
    val btnFill = if (tokens.isDark) Color.White.copy(alpha = 0.045f) else tokens.bgOverlay
    val btnBorder = if (tokens.isDark) Color.White.copy(alpha = 0.11f) else tokens.hairlineStrong

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = tokens.fgPrimary
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = tokens.fgTertiary
            )
        }
        Spacer(Modifier.width(12.dp))
        Surface(
            modifier = Modifier
                .clip(SquircleShape(10.dp))
                .clickable(onClick = onAction)
                .let { if (actionTag != null) it.testTag(actionTag) else it },
            shape = SquircleShape(10.dp),
            color = btnFill,
            border = BorderStroke(1.dp, btnBorder)
        ) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = tokens.fgPrimary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
            )
        }
    }
}

@Composable
private fun SettingsInfoBox(
    text: String,
    leadingIcon: ImageVector? = null
) {
    val tokens = LocalShadeTokens.current
    val boxFill = if (tokens.isDark) Color.White.copy(alpha = 0.035f) else tokens.bgOverlay.copy(alpha = 0.78f)
    val boxBorder = if (tokens.isDark) Color.White.copy(alpha = 0.08f) else tokens.hairlineDefault

    Surface(
        shape = SquircleShape(14.dp),
        color = boxFill,
        border = BorderStroke(1.dp, boxBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = tokens.fgTertiary,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(16.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = tokens.fgSecondary,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ExpandableSettingsCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    tag: String,
    accentBadge: Boolean = true,
    content: @Composable () -> Unit
) {
    val tokens = LocalShadeTokens.current
    val outerFill = if (tokens.isDark) Color.White.copy(alpha = 0.055f) else tokens.bgRaised.copy(alpha = 0.90f)
    val outerBorder = if (tokens.isDark) Color.White.copy(alpha = 0.10f) else tokens.hairlineDefault
    val dividerColor = if (tokens.isDark) Color.White.copy(alpha = 0.075f) else tokens.hairlineDefault

    val badgeFill = when {
        accentBadge -> tokens.accent.copy(alpha = 0.11f)
        tokens.isDark -> Color.White.copy(alpha = 0.045f)
        else -> tokens.bgOverlay
    }
    val badgeBorder = when {
        accentBadge -> tokens.accent.copy(alpha = 0.24f)
        tokens.isDark -> Color.White.copy(alpha = 0.10f)
        else -> tokens.hairlineDefault
    }
    val badgeIconTint = if (accentBadge) tokens.accent else tokens.fgSecondary

    Surface(
        shape = SquircleShape(24.dp),
        color = outerFill,
        border = BorderStroke(1.dp, outerBorder),
        shadowElevation = if (tokens.isDark) 0.dp else 1.5.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 18.dp, vertical = 16.dp)
                    .testTag(tag),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(SquircleShape(12.dp))
                        .background(badgeFill)
                        .border(1.dp, badgeBorder, SquircleShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = badgeIconTint,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = tokens.fgPrimary
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.fgSecondary
                    )
                }
                Spacer(Modifier.width(10.dp))
                Icon(
                    imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                    tint = tokens.fgSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 18.dp, bottom = 20.dp)
                ) {
                    HorizontalDivider(thickness = 1.dp, color = dividerColor)
                    Spacer(Modifier.height(16.dp))
                    content()
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    subtitle: String,
    content: @Composable () -> Unit
) {
    val tokens = LocalShadeTokens.current
    val glassFill = if (tokens.isDark) Color.White.copy(alpha = 0.055f) else tokens.bgRaised.copy(alpha = 0.90f)
    val glassBorder = if (tokens.isDark) Color.White.copy(alpha = 0.10f) else tokens.hairlineDefault
    Surface(
        shape = SquircleShape(24.dp),
        color = glassFill,
        border = BorderStroke(1.dp, glassBorder),
        shadowElevation = if (tokens.isDark) 0.dp else 1.5.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = tokens.fgPrimary
            )
            Spacer(Modifier.height(2.dp))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = tokens.fgSecondary)
            Spacer(Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String,
    subtitle: String? = null
) {
    val tokens = LocalShadeTokens.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = tokens.fgPrimary
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.fgTertiary
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        LiquidGlassToggle(
            checked = checked,
            onCheckedChange = onCheckedChange,
            checkedTrackColor = tokens.accent,
            modifier = Modifier.testTag(tag)
        )
    }
}

private data class ThemePreviewMockupPalette(
    val windowBg: Color,
    val windowBorder: Color,
    val cardBg: Color,
    val cardBorder: Color,
    val accentBar: Color,
    val subBar: Color,
    val chromeDot: Color
)

private fun previewMockupFor(preset: ShadeThemePreset): ThemePreviewMockupPalette = when (preset) {
    ShadeThemePreset.CALM -> ThemePreviewMockupPalette(
        windowBg = Color(0xFF121413),
        windowBorder = Color.White.copy(alpha = 0.06f),
        cardBg = Color(0xFF191D1B),
        cardBorder = Color.White.copy(alpha = 0.08f),
        accentBar = Color(0xFF83D7AE),
        subBar = Color.White.copy(alpha = 0.18f),
        chromeDot = Color.White.copy(alpha = 0.16f)
    )
    ShadeThemePreset.CALM_LIGHT -> ThemePreviewMockupPalette(
        windowBg = Color(0xFFF3F4F4),
        windowBorder = Color.Black.copy(alpha = 0.08f),
        cardBg = Color(0xFFFFFFFF),
        cardBorder = Color.Black.copy(alpha = 0.07f),
        accentBar = Color(0xFF0E7452),
        subBar = Color.Black.copy(alpha = 0.14f),
        chromeDot = Color.Black.copy(alpha = 0.14f)
    )
    ShadeThemePreset.GRAPHITE -> ThemePreviewMockupPalette(
        windowBg = Color(0xFF141518),
        windowBorder = Color.White.copy(alpha = 0.06f),
        cardBg = Color(0xFF1D1E23),
        cardBorder = Color.White.copy(alpha = 0.08f),
        accentBar = Color(0xFFF6C95E),
        subBar = Color.White.copy(alpha = 0.18f),
        chromeDot = Color.White.copy(alpha = 0.16f)
    )
    ShadeThemePreset.NORD -> ThemePreviewMockupPalette(
        windowBg = Color(0xFF1F2430),
        windowBorder = Color(0xFFD8DEE9).copy(alpha = 0.10f),
        cardBg = Color(0xFF282F3E),
        cardBorder = Color(0xFFD8DEE9).copy(alpha = 0.12f),
        accentBar = Color(0xFF88C0D0),
        subBar = Color(0xFFD8DEE9).copy(alpha = 0.22f),
        chromeDot = Color(0xFFD8DEE9).copy(alpha = 0.18f)
    )
    ShadeThemePreset.PASTEL -> ThemePreviewMockupPalette(
        windowBg = Color(0xFFF4EFFA),
        windowBorder = Color(0xFF241F33).copy(alpha = 0.08f),
        cardBg = Color(0xFFFFFFFF),
        cardBorder = Color(0xFF241F33).copy(alpha = 0.08f),
        accentBar = Color(0xFF704AE0),
        subBar = Color(0xFF241F33).copy(alpha = 0.15f),
        chromeDot = Color(0xFF241F33).copy(alpha = 0.14f)
    )
    ShadeThemePreset.SNOW -> ThemePreviewMockupPalette(
        windowBg = Color(0xFFF2F4F8),
        windowBorder = Color(0xFF232831).copy(alpha = 0.08f),
        cardBg = Color(0xFFFFFFFF),
        cardBorder = Color(0xFF232831).copy(alpha = 0.08f),
        accentBar = Color(0xFF46699A),
        subBar = Color(0xFF232831).copy(alpha = 0.15f),
        chromeDot = Color(0xFF232831).copy(alpha = 0.14f)
    )
}

private fun checkContrastFor(swatch: Color): Color =
    if (swatch.luminance() > 0.36f) Color(0xFF0A1E15) else Color.White

@Composable
private fun AppearanceSettingsCard(
    themePreset: ShadeThemePreset,
    accentPreset: AccentPreset,
    appIconPreset: AppIconPreset = AppIconPreset.DEFAULT,
    expanded: Boolean,
    onToggle: () -> Unit,
    onSelectTheme: (ShadeThemePreset) -> Unit,
    onSelectAccent: (AccentPreset) -> Unit,
    onSelectAppIcon: (AppIconPreset) -> Unit = {}
) {
    val tokens = LocalShadeTokens.current
    val outerFill = if (tokens.isDark) Color.White.copy(alpha = 0.06f) else tokens.bgRaised.copy(alpha = 0.90f)
    val outerBorder = if (tokens.isDark) Color.White.copy(alpha = 0.10f) else tokens.hairlineDefault
    val dividerColor = if (tokens.isDark) Color.White.copy(alpha = 0.08f) else tokens.hairlineDefault
    val chevronFill = if (tokens.isDark) Color.White.copy(alpha = 0.04f) else tokens.bgOverlay
    val chevronBorder = if (tokens.isDark) Color.White.copy(alpha = 0.11f) else tokens.hairlineDefault

    Surface(
        shape = SquircleShape(24.dp),
        color = outerFill,
        border = BorderStroke(1.dp, outerBorder),
        shadowElevation = if (tokens.isDark) 0.dp else 1.5.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Header row: rounded-square palette badge + title/subtitle + circular collapse chevron
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 18.dp, vertical = 16.dp)
                    .testTag("settings_appearance_dropdown"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(SquircleShape(12.dp))
                        .background(tokens.accent.copy(alpha = 0.12f))
                        .border(1.dp, tokens.accent.copy(alpha = 0.28f), SquircleShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    AppearancePaletteIcon(
                        tint = tokens.accent,
                        modifier = Modifier.size(21.dp)
                    )
                }

                Spacer(Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    val forestPalette = LocalLargeScreenForestPalette.current
                    Text(
                        text = "Appearance",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = tokens.fgPrimary
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (forestPalette != null) {
                            "App Icon · ${appIconPreset.label}"
                        } else {
                            "${themePreset.label} · ${accentPreset.label}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.fgSecondary
                    )
                }

                Spacer(Modifier.width(10.dp))

                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(chevronFill)
                        .border(1.dp, chevronBorder, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                        contentDescription = if (expanded) "Collapse Appearance" else "Expand Appearance",
                        tint = tokens.fgSecondary,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 18.dp, bottom = 22.dp)
                ) {
                    val forestPalette = LocalLargeScreenForestPalette.current
                    HorizontalDivider(thickness = 1.dp, color = dividerColor)
                    Spacer(Modifier.height(18.dp))

                    if (forestPalette == null) {
                    // Theme Studio section (Calm Dark & Calm Light only)
                    val studioThemes = remember { listOf(ShadeThemePreset.CALM, ShadeThemePreset.CALM_LIGHT) }
                    Text(
                        text = "Theme Studio",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = tokens.fgPrimary
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "Calm Dark & Calm Light",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.fgTertiary
                    )
                    Spacer(Modifier.height(14.dp))

                    // 2-column row of miniature window theme preview cards
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        studioThemes.forEach { preset ->
                            ThemeStudioPresetCard(
                                preset = preset,
                                selected = themePreset == preset,
                                activeAccent = tokens.accent,
                                onClick = { onSelectTheme(preset) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Spacer(Modifier.height(20.dp))
                    HorizontalDivider(thickness = 1.dp, color = dividerColor)
                    Spacer(Modifier.height(18.dp))

                    // Accent Color section
                    Text(
                        text = "Accent Color",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = tokens.fgPrimary
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "Override active highlight brush",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.fgTertiary
                    )
                    Spacer(Modifier.height(16.dp))

                    // 6 circular accent swatches with glowing active ring + label below
                    val defaultThemeAccent = remember(themePreset) {
                        tokensFor(themePreset, AccentPreset.DEFAULT).accent
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AccentPreset.entries.forEach { acc ->
                            val selected = accentPreset == acc
                            val swatchColor = acc.color ?: defaultThemeAccent
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(SquircleShape(12.dp))
                                    .clickable { onSelectAccent(acc) }
                                    .padding(vertical = 4.dp)
                                    .testTag("accent_preset_${acc.id}"),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .drawBehind {
                                            if (selected) {
                                                val glowRadius = size.minDimension * 0.68f
                                                drawCircle(
                                                    brush = Brush.radialGradient(
                                                        colors = listOf(
                                                            swatchColor.copy(alpha = 0.34f),
                                                            swatchColor.copy(alpha = 0.12f),
                                                            Color.Transparent
                                                        ),
                                                        center = center,
                                                        radius = glowRadius
                                                    ),
                                                    radius = glowRadius,
                                                    center = center
                                                )
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (selected) {
                                        Box(
                                            modifier = Modifier
                                                .size(41.dp)
                                                .border(2.dp, swatchColor, CircleShape)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(31.dp)
                                                .clip(CircleShape)
                                                .background(swatchColor),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = "Selected",
                                                tint = checkContrastFor(swatchColor),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(33.dp)
                                                .clip(CircleShape)
                                                .background(swatchColor)
                                                .then(
                                                    if (!tokens.isDark) {
                                                        Modifier.border(
                                                            1.dp,
                                                            Color.Black.copy(alpha = 0.08f),
                                                            CircleShape
                                                        )
                                                    } else {
                                                        Modifier
                                                    }
                                                )
                                        )
                                    }
                                }

                                Spacer(Modifier.height(7.dp))

                                Text(
                                    text = acc.label,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (selected) tokens.fgPrimary else tokens.fgTertiary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(20.dp))
                    HorizontalDivider(thickness = 1.dp, color = dividerColor)
                    Spacer(Modifier.height(18.dp))
                    }

                    // App Icon section
                    Text(
                        text = "App Icon",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = tokens.fgPrimary
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "Updates your home screen & app drawer icon",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.fgTertiary
                    )
                    Spacer(Modifier.height(14.dp))

                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        AppIconPreset.entries.chunked(4).forEach { rowIcons ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowIcons.forEach { iconPreset ->
                                    val selected = appIconPreset == iconPreset
                                    val cardBg = if (selected) {
                                        tokens.accent.copy(alpha = if (tokens.isDark) 0.14f else 0.10f)
                                    } else {
                                        if (tokens.isDark) Color.White.copy(alpha = 0.04f) else tokens.bgOverlay
                                    }
                                    val cardBorder = if (selected) {
                                        tokens.accent
                                    } else {
                                        if (tokens.isDark) Color.White.copy(alpha = 0.10f) else tokens.hairlineDefault
                                    }
                                    Surface(
                                        shape = SquircleShape(14.dp),
                                        color = cardBg,
                                        border = BorderStroke(if (selected) 1.5.dp else 1.dp, cardBorder),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(SquircleShape(14.dp))
                                            .clickable { onSelectAppIcon(iconPreset) }
                                            .testTag("app_icon_preset_${iconPreset.id}")
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 10.dp, horizontal = 4.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Box(modifier = Modifier.size(48.dp)) {
                                                Image(
                                                    painter = painterResource(id = iconPreset.previewRes),
                                                    contentDescription = "${iconPreset.label} app icon",
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .clip(SquircleShape(13.dp))
                                                        .border(
                                                            1.dp,
                                                            Color.White.copy(alpha = if (tokens.isDark) 0.12f else 0.25f),
                                                            SquircleShape(13.dp)
                                                        )
                                                )
                                                if (selected) {
                                                    Box(
                                                        modifier = Modifier
                                                            .align(Alignment.TopEnd)
                                                            .size(16.dp)
                                                            .clip(CircleShape)
                                                            .background(tokens.accent)
                                                            .border(1.5.dp, tokens.bgBase, CircleShape),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Check,
                                                            contentDescription = "Selected",
                                                            tint = checkContrastFor(tokens.accent),
                                                            modifier = Modifier.size(10.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = iconPreset.label,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                ),
                                                color = if (selected) tokens.fgPrimary else tokens.fgTertiary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                repeat(4 - rowIcons.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemeStudioPresetCard(
    preset: ShadeThemePreset,
    selected: Boolean,
    activeAccent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    val mockup = remember(preset) { previewMockupFor(preset) }
    val cardShape = SquircleShape(15.dp)
    val cardFill = when {
        selected && tokens.isDark -> activeAccent.copy(alpha = 0.11f)
        selected -> activeAccent.copy(alpha = 0.09f)
        tokens.isDark -> Color.White.copy(alpha = 0.035f)
        else -> tokens.bgOverlay.copy(alpha = 0.72f)
    }
    val cardBorderColor = when {
        selected -> activeAccent.copy(alpha = 0.90f)
        tokens.isDark -> Color.White.copy(alpha = 0.09f)
        else -> tokens.hairlineDefault
    }

    Surface(
        modifier = modifier
            .drawBehind {
                if (selected) {
                    val spread1 = 2.5.dp.toPx()
                    val spread2 = 5.5.dp.toPx()
                    val r1 = 17.5.dp.toPx()
                    val r2 = 20.5.dp.toPx()
                    drawRoundRect(
                        color = activeAccent.copy(alpha = 0.07f),
                        topLeft = Offset(-spread2, -spread2),
                        size = Size(size.width + spread2 * 2f, size.height + spread2 * 2f),
                        cornerRadius = CornerRadius(r2, r2)
                    )
                    drawRoundRect(
                        color = activeAccent.copy(alpha = 0.13f),
                        topLeft = Offset(-spread1, -spread1),
                        size = Size(size.width + spread1 * 2f, size.height + spread1 * 2f),
                        cornerRadius = CornerRadius(r1, r1)
                    )
                }
            }
            .clip(cardShape)
            .clickable(onClick = onClick)
            .testTag("theme_preset_${preset.id}"),
        shape = cardShape,
        color = cardFill,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, cardBorderColor)
    ) {
        Column(
            modifier = Modifier.padding(start = 7.dp, end = 7.dp, top = 7.dp, bottom = 10.dp)
        ) {
            // Miniature window preview mockup
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .clip(SquircleShape(10.dp))
                    .background(mockup.windowBg)
                    .border(1.dp, mockup.windowBorder, SquircleShape(10.dp))
                    .padding(7.dp)
            ) {
                // Top-left 3 window chrome dots
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 1.dp, top = 1.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.5.dp)
                ) {
                    repeat(3) {
                        Box(
                            modifier = Modifier
                                .size(4.5.dp)
                                .clip(CircleShape)
                                .background(mockup.chromeDot)
                        )
                    }
                }

                // Top-right active checkmark badge
                if (selected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(activeAccent),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = checkContrastFor(activeAccent),
                            modifier = Modifier.size(11.dp)
                        )
                    }
                }

                // Bottom inner raised preview card with accent & subtitle pill bars
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .clip(SquircleShape(6.dp))
                        .background(mockup.cardBg)
                        .border(1.dp, mockup.cardBorder, SquircleShape(6.dp))
                        .padding(horizontal = 7.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.64f)
                            .height(4.5.dp)
                            .clip(CircleShape)
                            .background(mockup.accentBar)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.38f)
                            .height(3.5.dp)
                            .clip(CircleShape)
                            .background(mockup.subBar)
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = preset.label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold
                ),
                color = if (selected) tokens.fgPrimary else tokens.fgPrimary.copy(alpha = 0.88f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 3.dp)
            )
        }
    }
}

@Composable
private fun AppearancePaletteIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    val paletteOutline = remember {
        PathParser().parsePathString(
            "M12 2C6.5 2 2 6.5 2 12s4.5 10 10 10c.926 0 1.648-.746 1.648-1.688 " +
                "0-.437-.18-.835-.437-1.125-.29-.289-.438-.652-.438-1.125a1.64 1.64 0 0 1 " +
                "1.668-1.668h1.996c3.051 0 5.555-2.503 5.555-5.554C21.965 6.012 17.461 2 12 2z"
        ).toPath()
    }
    Canvas(modifier = modifier) {
        val sx = size.width / 24f
        val sy = size.height / 24f
        withTransform({
            scale(scaleX = sx, scaleY = sy, pivot = Offset.Zero)
        }) {
            drawPath(
                path = paletteOutline,
                color = tint,
                style = Stroke(
                    width = 1.85f,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
            drawCircle(color = tint, radius = 1.15f, center = Offset(13.5f, 6.5f))
            drawCircle(color = tint, radius = 1.15f, center = Offset(17.5f, 10.5f))
            drawCircle(color = tint, radius = 1.15f, center = Offset(8.5f, 7.5f))
            drawCircle(color = tint, radius = 1.15f, center = Offset(6.5f, 12.5f))
        }
    }
}
