package com.example.audio

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.util.Log
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.example.MainActivity
import com.example.R
import com.example.data.local.OfflineStoragePaths
import com.example.data.local.PreferencesRepository
import com.example.data.local.ShadeDatabase
import com.example.data.local.UserSettings
import com.example.data.local.toLikedEntity
import com.example.data.local.toTrack
import com.example.data.remote.LrcLibClient
import com.example.media.AndroidAutoBrowseTree
import com.example.media.AudioOutputMonitor
import com.example.media.HeadsetLongPressAction
import com.example.media.MediaButtonCommand
import com.example.media.MediaButtonMapper
import com.example.media.MediaSurfaceTokens
import com.example.media.WavyProgressMath
import com.example.media.WavyProgressTokens
import com.example.model.RepeatMode
import com.example.model.SyncedLyrics
import com.example.model.Track
import com.example.widget.JellyBeatWidgetUpdater
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Unified Media3 [MediaLibraryService] serving as the single source of truth for:
 * 1. Notification & Lock Screen controls (album art, seek bar, Like/Dislike/Shuffle/Repeat, privacy visibility)
 * 2. Bluetooth / Wired Headset media buttons (multi-tap, long-press, becoming-noisy, BT reconnect)
 * 3. Android Auto browse tree & voice search (4 tabs, offline-friendly)
 * 4. Home Screen Widgets (event-driven + screen-aware throttled progress updates, process-death safe)
 */
@OptIn(UnstableApi::class)
class ShadePlaybackService : MediaLibraryService() {

    private var mediaLibrarySession: MediaLibrarySession? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var engine: ShadeAudioEngine
    private lateinit var prefs: PreferencesRepository
    private lateinit var browseTree: AndroidAutoBrowseTree
    private lateinit var outputMonitor: AudioOutputMonitor
    private val mediaButtonMapper = MediaButtonMapper()

    private var multiTapFlushJob: Job? = null
    private var widgetProgressJob: Job? = null
    private var widgetLyricsFetchJob: Job? = null
    private var cachedSearchResults: List<Track> = emptyList()
    private var lastSearchQuery: String = ""
    private val lyricsClient = LrcLibClient()

    @Volatile
    private var cachedQuickPicks: List<Track> = emptyList()

    @Volatile
    private var currentSyncedLyrics: SyncedLyrics? = null

    @Volatile
    private var currentLyricsTrackId: String? = null

    @Volatile
    private var currentTrackLiked: Boolean = false

    @Volatile
    private var currentSettings: UserSettings = UserSettings()

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                val dev = outputMonitor.outputDevice.value
                engine.onBecomingNoisy(dev.type, dev.deviceKey)
            }
        }
    }
    private var noisyReceiverRegistered = false

    private fun buildCustomLayout(
        isLiked: Boolean,
        shuffleEnabled: Boolean,
        repeatMode: RepeatMode
    ): List<CommandButton> {
        val likeButton = CommandButton.Builder(
            if (isLiked) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED
        )
            .setDisplayName(if (isLiked) "Remove from Favorites" else "Add to Favorites")
            .setCustomIconResId(if (isLiked) R.drawable.ic_favorite_filled else R.drawable.ic_favorite_border)
            .setSessionCommand(SessionCommand(ACTION_TOGGLE_FAVORITE, Bundle.EMPTY))
            .build()

        val dislikeButton = CommandButton.Builder(CommandButton.ICON_THUMB_DOWN_UNFILLED)
            .setDisplayName("Dislike & skip")
            .setCustomIconResId(R.drawable.ic_media_dislike)
            .setSessionCommand(SessionCommand(ACTION_DISLIKE_SKIP, Bundle.EMPTY))
            .build()

        val shuffleButton = CommandButton.Builder(
            if (shuffleEnabled) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF
        )
            .setDisplayName(if (shuffleEnabled) "Shuffle on" else "Shuffle off")
            .setCustomIconResId(R.drawable.ic_media_shuffle)
            .setSessionCommand(SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY))
            .build()

        val repeatIcon = when (repeatMode) {
            RepeatMode.ONE -> CommandButton.ICON_REPEAT_ONE
            RepeatMode.ALL -> CommandButton.ICON_REPEAT_ALL
            RepeatMode.OFF -> CommandButton.ICON_REPEAT_OFF
        }
        val repeatRes = if (repeatMode == RepeatMode.ONE) R.drawable.ic_media_repeat_one else R.drawable.ic_media_repeat
        val repeatButton = CommandButton.Builder(repeatIcon)
            .setDisplayName("Repeat: ${repeatMode.name.lowercase()}")
            .setCustomIconResId(repeatRes)
            .setSessionCommand(SessionCommand(ACTION_CYCLE_REPEAT, Bundle.EMPTY))
            .build()

        return listOf(likeButton, dislikeButton, shuffleButton, repeatButton)
    }

    private fun refreshSessionCustomLayout() {
        val q = engine.queueState.value
        val layout = buildCustomLayout(currentTrackLiked, q.shuffleEnabled, q.repeatMode)
        mediaLibrarySession?.setCustomLayout(layout)
    }

    override fun onCreate() {
        super.onCreate()
        engine = ShadeAudioEngine.getInstance(applicationContext)
        prefs = PreferencesRepository(applicationContext)
        ListenTogetherManager.getInstance(applicationContext).restoreSavedSessionIfAny()
        val dao = ShadeDatabase.getInstance(applicationContext).shadeDao()
        browseTree = AndroidAutoBrowseTree(applicationContext, dao, prefs)
        outputMonitor = AudioOutputMonitor(applicationContext)

        // Register ACTION_AUDIO_BECOMING_NOISY (headphones unplugged / BT disconnected)
        runCatching {
            ContextCompat.registerReceiver(
                this,
                noisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            noisyReceiverRegistered = true
        }

        // Observe output device ("This phone" / Bluetooth name) & route connect/disconnect through state machine
        outputMonitor.start(
            onDeviceConnected = { device, isCallActive ->
                // Guard against Android 14/15 ForegroundServiceStartNotAllowedException on background auto-resume
                runCatching {
                    engine.onOutputDeviceConnected(device.type, device.deviceKey, isCallActive)
                }
                pushWidgetUpdate()
            },
            onDeviceDisconnected = { device ->
                engine.onOutputDeviceDisconnected(device.type, device.deviceKey)
                pushWidgetUpdate()
            }
        )

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivityPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val customCommands = listOf(
            SessionCommand(ACTION_TOGGLE_FAVORITE, Bundle.EMPTY),
            SessionCommand(ACTION_DISLIKE_SKIP, Bundle.EMPTY),
            SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY),
            SessionCommand(ACTION_CYCLE_REPEAT, Bundle.EMPTY)
        )

        val libraryCallback = object : MediaLibrarySession.Callback {
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo
            ): MediaSession.ConnectionResult {
                val builder = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                customCommands.forEach { builder.add(it) }
                val q = engine.queueState.value
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(builder.build())
                    .setCustomLayout(buildCustomLayout(currentTrackLiked, q.shuffleEnabled, q.repeatMode))
                    .build()
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle
            ): ListenableFuture<SessionResult> {
                when (customCommand.customAction) {
                    ACTION_TOGGLE_FAVORITE -> {
                        toggleCurrentTrackFavorite(dao)
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                    ACTION_DISLIKE_SKIP -> {
                        dislikeCurrentTrackAndSkip()
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                    ACTION_TOGGLE_SHUFFLE -> {
                        engine.toggleShuffle()
                        refreshSessionCustomLayout()
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                    ACTION_CYCLE_REPEAT -> {
                        engine.cycleRepeatMode()
                        refreshSessionCustomLayout()
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                }
                return super.onCustomCommand(session, controller, customCommand, args)
            }

            override fun onMediaButtonEvent(
                session: MediaSession,
                controllerInfo: MediaSession.ControllerInfo,
                intent: Intent
            ): Boolean {
                val keyEvent: KeyEvent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
                }
                if (keyEvent == null) return super.onMediaButtonEvent(session, controllerInfo, intent)

                val longPressAction = HeadsetLongPressAction.fromPref(currentSettings.headsetLongPressAction)
                val resolution = mediaButtonMapper.onKeyEvent(
                    keyCode = keyEvent.keyCode,
                    action = keyEvent.action,
                    isLongPress = keyEvent.isLongPress,
                    eventTimeMs = keyEvent.eventTime.takeIf { it > 0L } ?: System.currentTimeMillis(),
                    longPressAction = longPressAction
                )
                if (!resolution.consumed) {
                    return super.onMediaButtonEvent(session, controllerInfo, intent)
                }
                if (resolution.immediateCommand != MediaButtonCommand.NONE) {
                    multiTapFlushJob?.cancel()
                    dispatchMediaButtonCommand(resolution.immediateCommand, dao)
                } else if (resolution.scheduleFlushDelayMs != null) {
                    multiTapFlushJob?.cancel()
                    multiTapFlushJob = serviceScope.launch {
                        delay(resolution.scheduleFlushDelayMs)
                        val cmd = mediaButtonMapper.flushPendingMultiTap()
                        dispatchMediaButtonCommand(cmd, dao)
                    }
                }
                return true
            }

            override fun onPlaybackResumption(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo
            ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
                serviceScope.launch(Dispatchers.IO) {
                    val saved = LastPlaybackStore(applicationContext).load()
                    val filteredQueue = saved?.queue?.let {
                        ShortSongFilter.filterTracks(
                            it,
                            currentSettings.hideShortSongsEnabled,
                            currentSettings.minSongDurationMs
                        )
                    }.orEmpty()
                    if (saved != null && filteredQueue.isNotEmpty()) {
                        val items = filteredQueue.map { browseTree.toPlayableMediaItem(it) }
                        future.set(
                            MediaSession.MediaItemsWithStartPosition(
                                items,
                                saved.currentIndex.coerceIn(0, items.lastIndex),
                                saved.positionMs.coerceAtLeast(0L)
                            )
                        )
                        serviceScope.launch(Dispatchers.Main.immediate) {
                            engine.playQueue(filteredQueue, startIndex = saved.currentIndex.coerceIn(0, filteredQueue.lastIndex), userInitiated = true, sourceLabel = saved.sourceLabel)
                        }
                    } else {
                        future.setException(IllegalStateException("No saved queue to resume"))
                    }
                }
                return future
            }

            // ---- Android Auto / MediaLibraryService Browse Tree ----

            override fun onGetLibraryRoot(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<MediaItem>> {
                return Futures.immediateFuture(LibraryResult.ofItem(browseTree.rootItem(), params))
            }

            override fun onGetChildren(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                parentId: String,
                page: Int,
                pageSize: Int,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
                val future = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
                serviceScope.launch {
                    runCatching {
                        val all = browseTree.getChildren(parentId)
                        val fromIdx = (page * pageSize).coerceAtMost(all.size)
                        val toIdx = (fromIdx + pageSize).coerceAtMost(all.size)
                        val slice = if (fromIdx < toIdx) ImmutableList.copyOf(all.subList(fromIdx, toIdx)) else ImmutableList.of()
                        future.set(LibraryResult.ofItemList(slice, params))
                    }.onFailure {
                        future.set(LibraryResult.ofError(SessionError.ERROR_UNKNOWN))
                    }
                }
                return future
            }

            override fun onGetItem(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                mediaId: String
            ): ListenableFuture<LibraryResult<MediaItem>> {
                val future = SettableFuture.create<LibraryResult<MediaItem>>()
                serviceScope.launch {
                    val resolved = browseTree.resolvePlayableSelection(mediaId)
                    if (resolved != null) {
                        future.set(LibraryResult.ofItem(browseTree.toPlayableMediaItem(resolved.first), null))
                    } else {
                        future.set(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
                    }
                }
                return future
            }

            override fun onAddMediaItems(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo,
                mediaItems: MutableList<MediaItem>
            ): ListenableFuture<MutableList<MediaItem>> {
                val firstId = mediaItems.firstOrNull()?.mediaId.orEmpty()
                if (firstId.isNotBlank()) {
                    serviceScope.launch {
                        val fromSearch = cachedSearchResults.firstOrNull { it.id == firstId || it.id == firstId.substringAfterLast(':') }
                        if (fromSearch != null) {
                            val idx = cachedSearchResults.indexOfFirst { it.id == fromSearch.id }.coerceAtLeast(0)
                            engine.playQueue(cachedSearchResults, startIndex = idx, userInitiated = true, sourceLabel = "Search: $lastSearchQuery")
                        } else {
                            val resolved = browseTree.resolvePlayableSelection(firstId)
                            if (resolved != null) {
                                val (selected, pool) = resolved
                                val idx = pool.indexOfFirst { it.id == selected.id }.coerceAtLeast(0)
                                engine.playQueue(pool, startIndex = idx, userInitiated = true)
                            }
                        }
                    }
                }
                return Futures.immediateFuture(mediaItems)
            }

            override fun onSearch(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                query: String,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<Void>> {
                val future = SettableFuture.create<LibraryResult<Void>>()
                serviceScope.launch {
                    lastSearchQuery = query
                    cachedSearchResults = browseTree.searchTracks(query)
                    session.notifySearchResultChanged(browser, query, cachedSearchResults.size, params)
                    future.set(LibraryResult.ofVoid(params))
                }
                return future
            }

            override fun onGetSearchResult(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                query: String,
                page: Int,
                pageSize: Int,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
                val future = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
                serviceScope.launch {
                    val tracks = if (query == lastSearchQuery && cachedSearchResults.isNotEmpty()) {
                        cachedSearchResults
                    } else {
                        lastSearchQuery = query
                        browseTree.searchTracks(query).also { cachedSearchResults = it }
                    }
                    val fromIdx = (page * pageSize).coerceAtMost(tracks.size)
                    val toIdx = (fromIdx + pageSize).coerceAtMost(tracks.size)
                    val items = if (fromIdx < toIdx) {
                        ImmutableList.copyOf(tracks.subList(fromIdx, toIdx).map { browseTree.toPlayableMediaItem(it, prefix = "search:") })
                    } else {
                        ImmutableList.of()
                    }
                    future.set(LibraryResult.ofItemList(items, params))
                }
                return future
            }
        }

        // Custom notification provider respecting lock-screen privacy setting
        val baseProvider = DefaultMediaNotificationProvider.Builder(this).build()
        setMediaNotificationProvider(object : MediaNotification.Provider {
            override fun createNotification(
                mediaSession: MediaSession,
                customLayout: ImmutableList<CommandButton>,
                actionFactory: MediaNotification.ActionFactory,
                onNotificationChangedCallback: MediaNotification.Provider.Callback
            ): MediaNotification {
                val notif = baseProvider.createNotification(
                    mediaSession,
                    customLayout,
                    actionFactory,
                    onNotificationChangedCallback
                )
                if (currentSettings.hideLockScreenDetails) {
                    notif.notification.visibility = NotificationCompat.VISIBILITY_PRIVATE
                } else {
                    notif.notification.visibility = NotificationCompat.VISIBILITY_PUBLIC
                }
                return notif
            }

            override fun handleCustomCommand(session: MediaSession, action: String, extras: Bundle): Boolean {
                return baseProvider.handleCustomCommand(session, action, extras)
            }
        })

        val initialQueue = engine.queueState.value
        mediaLibrarySession = MediaLibrarySession.Builder(this, engine.mediaSessionPlayer, libraryCallback)
            .setSessionActivity(sessionActivityPendingIntent)
            .setCustomLayout(buildCustomLayout(currentTrackLiked, initialQueue.shuffleEnabled, initialQueue.repeatMode))
            .build()

        engine.setOnActiveSessionPlayerChanged { newActivePlayer ->
            mediaLibrarySession?.player = newActivePlayer
            refreshSessionCustomLayout()
        }
        engine.setOnSeekListener {
            pushWidgetUpdate()
        }

        // Keep user settings synced for lock screen privacy, audio focus policy, becoming-noisy, BT auto-resume
        serviceScope.launch {
            prefs.settings.collect { s ->
                currentSettings = s
                engine.setAudioFocusPolicy(
                    AudioFocusPolicy(
                        pauseOnOtherAppAudio = s.pauseOnOtherAppAudio,
                        duckOnNotifications = s.duckOnNotifications,
                        pauseOnHeadphonesDisconnect = s.pauseOnHeadphonesUnplugged,
                        resumeAfterCalls = s.resumeAfterCalls,
                        resumeOnWiredConnect = s.resumeOnWiredConnect,
                        resumeOnBluetoothConnect = s.autoResumeOnBluetoothReconnect,
                        bluetoothSameDeviceOnly = s.btAutoResumeSameDeviceOnly,
                        autoResumeWindowMs = s.btAutoResumeWindowMin.toLong().coerceIn(1L, 60L) * 60_000L
                    )
                )
            }
        }

        // Keep notification Favorite heart icon & Widgets synchronized with Room & current track
        serviceScope.launch {
            combine(
                engine.state.map { it.currentTrack?.id }.distinctUntilChanged(),
                dao.observeLikedTracks().map { list -> list.mapTo(HashSet(list.size)) { it.id } }
            ) { trackId, likedIds ->
                trackId != null && trackId in likedIds
            }.distinctUntilChanged().collect { liked ->
                currentTrackLiked = liked
                refreshSessionCustomLayout()
                pushWidgetUpdate()
            }
        }

        // Event-driven Widget updates on track, play/pause, shuffle/repeat, or queue change
        serviceScope.launch {
            combine(
                engine.state.map { Triple(it.currentTrack?.id, it.isPlaying, it.durationMs) }.distinctUntilChanged(),
                engine.queueState.map { Triple(it.currentIndex, it.items.size, it.shuffleEnabled to it.repeatMode) }.distinctUntilChanged(),
                outputMonitor.outputDevice
            ) { _, _, _ -> Unit }.collect {
                refreshSessionCustomLayout()
                refreshQuickPicksAndLyricsForWidgets(dao)
                pushWidgetUpdate()
            }
        }

        // Flowing wave animation + live Lyrics Peek scheduler for Home Screen Widgets:
        // - ~6.25 fps (160ms) lightweight partial updates ONLY while playing + screen on + not Power Saver + not reduced motion + widget active
        // - 1 fps static wave position updates if Power Saver or reduced motion is enabled
        // - Completely idle (zero updates, zero wake locks) when paused, screen off, or no widgets placed
        widgetProgressJob = serviceScope.launch {
            val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
            while (isActive) {
                val state = engine.state.value
                val screenOn = powerManager?.isInteractive ?: true
                val hasWidgets = JellyBeatWidgetUpdater.hasActiveWaveWidgets(applicationContext)
                if (state.isPlaying && screenOn && hasWidgets) {
                    val staticOnly = (powerManager?.isPowerSaveMode == true) ||
                        MediaSurfaceTokens.isReducedMotionEnabled(applicationContext)
                    val phase = WavyProgressMath.phaseIndexForTime(
                        nowMs = System.currentTimeMillis(),
                        isPlaying = true,
                        staticOnly = staticOnly
                    )
                    val posMs = engine.positionMs.value
                    val durationMs = state.durationMs.takeIf { it > 0L } ?: (state.currentTrack?.durationMs ?: 0L)
                    JellyBeatWidgetUpdater.updateWaveProgressOnlyAsync(
                        context = applicationContext,
                        isPlaying = true,
                        positionMs = posMs,
                        durationMs = durationMs,
                        phaseIndex = phase,
                        lyricTriple = computeActiveLyricTriple(posMs)
                    )
                    delay(if (staticOnly) WavyProgressTokens.WIDGET_STATIC_TICK_MS else WavyProgressTokens.WIDGET_ANIM_FRAME_MS)
                } else {
                    delay(1_000L)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        val isWidgetAction = action == ACTION_WIDGET_PLAY_PAUSE ||
            action == ACTION_WIDGET_NEXT ||
            action == ACTION_WIDGET_PREV ||
            action == ACTION_WIDGET_TOGGLE_LIKE ||
            action == ACTION_WIDGET_JUMP_QUEUE ||
            action == ACTION_WIDGET_TOGGLE_SHUFFLE ||
            action == ACTION_WIDGET_CYCLE_REPEAT ||
            action == ACTION_WIDGET_PLAY_QUICK_PICK

        // CRITICAL for Android 12/13/14/15 cold-start from widget:
        // PendingIntent.getForegroundService() requires startForeground() immediately,
        // BEFORE async stream resolution or queue restoration completes.
        if (isWidgetAction) {
            ensureImmediateForegroundNotification()
        }

        val dao = ShadeDatabase.getInstance(applicationContext).shadeDao()
        when (action) {
            ACTION_WIDGET_PLAY_PAUSE -> {
                if (engine.state.value.currentTrack != null) {
                    engine.togglePlayPause()
                    pushWidgetUpdate()
                } else {
                    coldStartRestoreAndRun(openAppIfEmpty = true) { saved ->
                        engine.playQueue(
                            saved.queue,
                            startIndex = saved.currentIndex,
                            userInitiated = true,
                            sourceLabel = saved.sourceLabel
                        )
                    }
                }
            }
            ACTION_WIDGET_NEXT -> {
                if (engine.state.value.currentTrack != null) {
                    engine.skipNext()
                    pushWidgetUpdate()
                } else {
                    coldStartRestoreAndRun(openAppIfEmpty = true) { saved ->
                        val nextIdx = (saved.currentIndex + 1).coerceAtMost(saved.queue.lastIndex)
                        engine.playQueue(saved.queue, startIndex = nextIdx, userInitiated = true, sourceLabel = saved.sourceLabel)
                    }
                }
            }
            ACTION_WIDGET_PREV -> {
                if (engine.state.value.currentTrack != null) {
                    engine.skipPrevious()
                    pushWidgetUpdate()
                } else {
                    coldStartRestoreAndRun(openAppIfEmpty = true) { saved ->
                        val prevIdx = (saved.currentIndex - 1).coerceAtLeast(0)
                        engine.playQueue(saved.queue, startIndex = prevIdx, userInitiated = true, sourceLabel = saved.sourceLabel)
                    }
                }
            }
            ACTION_WIDGET_TOGGLE_LIKE -> {
                if (engine.state.value.currentTrack != null) {
                    toggleCurrentTrackFavorite(dao)
                } else {
                    coldStartRestoreAndRun(openAppIfEmpty = false) { saved ->
                        val track = saved.queue.getOrNull(saved.currentIndex) ?: return@coldStartRestoreAndRun
                        serviceScope.launch(Dispatchers.IO) {
                            val liked = dao.observeLikedTracks().first().any { it.id == track.id }
                            if (liked) dao.deleteLikedTrack(track.id) else dao.insertLikedTrack(track.toLikedEntity())
                        }
                    }
                }
            }
            ACTION_WIDGET_JUMP_QUEUE -> {
                val index = intent.getIntExtra(EXTRA_QUEUE_INDEX, -1)
                if (index >= 0) {
                    if (engine.state.value.queue.isNotEmpty()) {
                        engine.jumpToQueueIndex(index, userInitiated = true)
                        pushWidgetUpdate()
                    } else {
                        coldStartRestoreAndRun(openAppIfEmpty = true) { saved ->
                            val clamped = index.coerceIn(0, saved.queue.lastIndex)
                            engine.playQueue(saved.queue, startIndex = clamped, userInitiated = true, sourceLabel = saved.sourceLabel)
                        }
                    }
                }
            }
            ACTION_WIDGET_TOGGLE_SHUFFLE -> {
                engine.toggleShuffle()
                refreshSessionCustomLayout()
                pushWidgetUpdate()
            }
            ACTION_WIDGET_CYCLE_REPEAT -> {
                engine.cycleRepeatMode()
                refreshSessionCustomLayout()
                pushWidgetUpdate()
            }
            ACTION_WIDGET_PLAY_QUICK_PICK -> {
                val pickId = intent.getStringExtra(EXTRA_QUICK_PICK_ID).orEmpty()
                if (pickId.isNotBlank()) {
                    serviceScope.launch(Dispatchers.IO) {
                        val pool = loadQuickPicksPool(dao)
                        val matchIdx = pool.indexOfFirst { it.id == pickId }
                        if (matchIdx >= 0) {
                            serviceScope.launch(Dispatchers.Main.immediate) {
                                engine.playQueue(pool, startIndex = matchIdx, userInitiated = true, sourceLabel = "Quick Picks")
                                pushWidgetUpdate()
                            }
                        } else {
                            coldStartRestoreAndRun(openAppIfEmpty = true) { saved ->
                                engine.playQueue(saved.queue, startIndex = saved.currentIndex, userInitiated = true, sourceLabel = saved.sourceLabel)
                            }
                        }
                    }
                }
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    private fun ensureImmediateForegroundNotification() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                if (nm != null && nm.getNotificationChannel(COLD_START_CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        COLD_START_CHANNEL_ID,
                        "Playback Controls",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        setShowBadge(false)
                        setSound(null, null)
                    }
                    nm.createNotificationChannel(channel)
                }
            }
            val openApp = PendingIntent.getActivity(
                this,
                990,
                Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val snap = com.example.widget.WidgetSnapshotStore.load(applicationContext)
            val notif = NotificationCompat.Builder(this, COLD_START_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_app_play_badge)
                .setContentTitle(snap.title)
                .setContentText(snap.artist)
                .setContentIntent(openApp)
                .setSilent(true)
                .setOngoing(true)
                .setVisibility(
                    if (currentSettings.hideLockScreenDetails) NotificationCompat.VISIBILITY_PRIVATE
                    else NotificationCompat.VISIBILITY_PUBLIC
                )
                .build()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    COLD_START_NOTIFICATION_ID,
                    notif,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(COLD_START_NOTIFICATION_ID, notif)
            }
        }.onFailure { err ->
            Log.w(TAG, "Unable to enter foreground on widget cold-start (check battery optimization): ${err.message}")
        }
    }

    private fun coldStartRestoreAndRun(
        openAppIfEmpty: Boolean,
        onSavedLoaded: (LastPlaybackSnapshot) -> Unit
    ) {
        serviceScope.launch(Dispatchers.IO) {
            val saved = LastPlaybackStore(applicationContext).load()
            serviceScope.launch(Dispatchers.Main.immediate) {
                if (saved != null && saved.queue.isNotEmpty()) {
                    onSavedLoaded(saved)
                    pushWidgetUpdate()
                } else if (openAppIfEmpty) {
                    runCatching {
                        startActivity(
                            Intent(applicationContext, MainActivity::class.java).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                            }
                        )
                    }.onFailure { err ->
                        Log.w(TAG, "No saved queue and unable to launch MainActivity from background: ${err.message}")
                    }
                }
            }
        }
    }

    private fun dispatchMediaButtonCommand(
        command: MediaButtonCommand,
        dao: com.example.data.local.ShadeDao
    ) {
        when (command) {
            MediaButtonCommand.TOGGLE_PLAY_PAUSE -> {
                if (engine.state.value.currentTrack != null) engine.togglePlayPause()
                else engine.resumeOrRestorePlayback()
            }
            MediaButtonCommand.PLAY -> engine.resumeOrRestorePlayback()
            MediaButtonCommand.PAUSE -> engine.pauseForAudioBecomingNoisy()
            MediaButtonCommand.STOP -> engine.stopPlayback()
            MediaButtonCommand.NEXT -> engine.skipNext()
            MediaButtonCommand.PREVIOUS -> engine.skipPrevious()
            MediaButtonCommand.FAST_FORWARD -> engine.fastForward()
            MediaButtonCommand.REWIND -> engine.rewind()
            MediaButtonCommand.TOGGLE_LIKE -> toggleCurrentTrackFavorite(dao)
            MediaButtonCommand.DISLIKE_AND_SKIP -> dislikeCurrentTrackAndSkip()
            MediaButtonCommand.NONE -> Unit
        }
        pushWidgetUpdate()
    }

    private fun toggleCurrentTrackFavorite(dao: com.example.data.local.ShadeDao) {
        val track = engine.state.value.currentTrack ?: return
        val nextLiked = !currentTrackLiked
        currentTrackLiked = nextLiked
        refreshSessionCustomLayout()
        pushWidgetUpdate()
        serviceScope.launch(Dispatchers.IO) {
            if (nextLiked) {
                dao.insertLikedTrack(track.toLikedEntity())
            } else {
                dao.deleteLikedTrack(track.id)
            }
        }
    }

    private fun dislikeCurrentTrackAndSkip() {
        val track = engine.state.value.currentTrack ?: return
        serviceScope.launch(Dispatchers.IO) {
            prefs.blockSmartTrack(track.id, track.title, track.artist, track.artworkUrl)
        }
        val curIdx = engine.queueState.value.currentIndex
        if (curIdx >= 0) {
            engine.removeFromQueue(curIdx)
        } else {
            engine.skipNext()
        }
        pushWidgetUpdate()
    }

    private fun refreshQuickPicksAndLyricsForWidgets(dao: com.example.data.local.ShadeDao) {
        val currentTrack = engine.state.value.currentTrack
        // Refresh Quick Picks pool from Room in background
        serviceScope.launch(Dispatchers.IO) {
            val picks = loadQuickPicksPool(dao)
            if (picks.isNotEmpty()) {
                cachedQuickPicks = picks
            }
        }
        // Fetch synced lyrics once per track for the 4x2 Lyrics Peek widget
        val trackId = currentTrack?.id
        if (trackId != null && trackId != currentLyricsTrackId) {
            currentLyricsTrackId = trackId
            currentSyncedLyrics = lyricsClient.getCachedLyrics(currentTrack)
            widgetLyricsFetchJob?.cancel()
            if (currentSyncedLyrics == null) {
                widgetLyricsFetchJob = serviceScope.launch(Dispatchers.IO) {
                    val fetched = runCatching { lyricsClient.fetchLyrics(currentTrack) }.getOrNull()
                    if (currentLyricsTrackId == trackId) {
                        currentSyncedLyrics = fetched
                        serviceScope.launch(Dispatchers.Main.immediate) { pushWidgetUpdate() }
                    }
                }
            }
        } else if (trackId == null) {
            currentLyricsTrackId = null
            currentSyncedLyrics = null
        }
    }

    private suspend fun loadQuickPicksPool(dao: com.example.data.local.ShadeDao): List<Track> {
        val disliked = runCatching { prefs.settings.first().blockedSmartTrackIds }.getOrDefault(emptySet())
        val recent = runCatching { dao.getPlayHistorySnapshot().map { it.toTrack() } }.getOrDefault(emptyList())
        val liked = runCatching { dao.observeLikedTracks().first().map { it.toTrack() } }.getOrDefault(emptyList())
        val downloaded = runCatching {
            dao.observeDownloadedTracks().first().map { OfflineStoragePaths.toResolvedTrack(applicationContext, it) }
        }.getOrDefault(emptyList())
        return (recent + liked + downloaded)
            .filterNot { it.id in disliked }
            .distinctBy { it.id }
            .take(12)
    }

    private fun computeActiveLyricTriple(positionMs: Long): Triple<String, String, String> {
        val lyrics = currentSyncedLyrics ?: return Triple("", "", "")
        if (lyrics.instrumental) return Triple("", "♪ Instrumental ♪", "")
        val lines = lyrics.lines
        if (lines.isNotEmpty()) {
            var activeIdx = -1
            for (i in lines.indices) {
                if (lines[i].timeMs <= positionMs + 250L) activeIdx = i else break
            }
            if (activeIdx < 0) {
                return Triple("", lines.first().text, lines.getOrNull(1)?.text.orEmpty())
            }
            val prev = lines.getOrNull(activeIdx - 1)?.text.orEmpty()
            val cur = lines[activeIdx].text
            val next = lines.getOrNull(activeIdx + 1)?.text.orEmpty()
            return Triple(prev, cur, next)
        }
        val plainLines = lyrics.plainText.lines().map { it.trim() }.filter { it.isNotBlank() }
        if (plainLines.isNotEmpty()) {
            return Triple("", plainLines.first(), plainLines.getOrNull(1).orEmpty())
        }
        return Triple("", "", "")
    }

    private fun pushWidgetUpdate() {
        val posMs = engine.positionMs.value
        JellyBeatWidgetUpdater.updateAllWidgetsAsync(
            context = applicationContext,
            playbackState = engine.state.value,
            queueState = engine.queueState.value,
            positionMs = posMs,
            isLiked = currentTrackLiked,
            outputDevice = outputMonitor.outputDevice.value,
            quickPicks = cachedQuickPicks,
            lyricTriple = computeActiveLyricTriple(posMs)
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        return mediaLibrarySession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaLibrarySession?.player
        if (player == null ||
            !player.playWhenReady ||
            player.mediaItemCount == 0 ||
            player.playbackState == Player.STATE_ENDED
        ) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        widgetProgressJob?.cancel()
        widgetLyricsFetchJob?.cancel()
        multiTapFlushJob?.cancel()
        outputMonitor.stop()
        if (noisyReceiverRegistered) {
            runCatching { unregisterReceiver(noisyReceiver) }
            noisyReceiverRegistered = false
        }
        serviceScope.cancel()
        val eng = ShadeAudioEngine.getInstance(applicationContext)
        eng.setOnActiveSessionPlayerChanged(null)
        eng.setOnSeekListener(null)
        mediaLibrarySession?.release()
        mediaLibrarySession = null
        super.onDestroy()
    }

    companion object {
        private const val TAG = "ShadePlaybackService"
        private const val COLD_START_CHANNEL_ID = "jellybeat_media_cold_start"
        private const val COLD_START_NOTIFICATION_ID = 1001

        const val ACTION_TOGGLE_FAVORITE = "com.jelly.beat.action.TOGGLE_FAVORITE"
        const val ACTION_DISLIKE_SKIP = "com.jelly.beat.action.DISLIKE_SKIP"
        const val ACTION_TOGGLE_SHUFFLE = "com.jelly.beat.action.TOGGLE_SHUFFLE"
        const val ACTION_CYCLE_REPEAT = "com.jelly.beat.action.CYCLE_REPEAT"

        const val ACTION_WIDGET_PLAY_PAUSE = "com.jelly.beat.widget.PLAY_PAUSE"
        const val ACTION_WIDGET_NEXT = "com.jelly.beat.widget.NEXT"
        const val ACTION_WIDGET_PREV = "com.jelly.beat.widget.PREV"
        const val ACTION_WIDGET_TOGGLE_LIKE = "com.jelly.beat.widget.TOGGLE_LIKE"
        const val ACTION_WIDGET_JUMP_QUEUE = "com.jelly.beat.widget.JUMP_QUEUE"
        const val ACTION_WIDGET_TOGGLE_SHUFFLE = "com.jelly.beat.widget.TOGGLE_SHUFFLE"
        const val ACTION_WIDGET_CYCLE_REPEAT = "com.jelly.beat.widget.CYCLE_REPEAT"
        const val ACTION_WIDGET_PLAY_QUICK_PICK = "com.jelly.beat.widget.PLAY_QUICK_PICK"
        const val EXTRA_QUEUE_INDEX = "extra_queue_index"
        const val EXTRA_QUICK_PICK_ID = "extra_quick_pick_id"
    }
}
