package com.example.audio

import android.content.ComponentName
import android.content.Context
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import androidx.annotation.OptIn
import androidx.compose.runtime.Immutable
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider
import androidx.media3.exoplayer.audio.DefaultAudioTrackProvider
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.data.local.OfflineStoragePaths
import com.example.data.local.PreferencesRepository
import com.example.data.local.ShadeDatabase
import com.example.data.remote.ResolvedAudioStream
import com.example.data.remote.SkipSegment
import com.example.data.remote.StreamSourceRouter
import com.example.model.RepeatMode
import com.example.model.Track
import com.example.model.TrackSource
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

@Immutable
data class PlaybackUiState(
    val currentTrack: Track? = null,
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isResolving: Boolean = false,
    val durationMs: Long = 0L,
    val volume: Float = 1.0f,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val playbackSpeed: Float = 1.0f,
    val sleepTimerRemainingSec: Int = 0,
    val smartSleepActive: Boolean = false,
    val smartSleepFinishingLastSong: Boolean = false,
    val activeSourceLabel: String = "",
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val eqBandLabels: List<String> = listOf("60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz")
)

private data class StandbyPreload(
    val queueIndex: Int,
    val track: Track,
    val resolved: ResolvedAudioStream?,
    val deckIndex: Int,
    val preparedAtMs: Long = System.currentTimeMillis()
)

class ShadeAudioEngine private constructor(
    context: Context
) {
    private val appContext: Context = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    // Dedicated high-frequency position flow so 4Hz seekbar updates never recompose Home/Search/Library
    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _unplayableTrackIds = MutableStateFlow<Set<String>>(emptySet())
    val unplayableTrackIds: StateFlow<Set<String>> = _unplayableTrackIds.asStateFlow()

    private val _pendingPlaylistPickerTrack = MutableStateFlow<Track?>(null)
    val pendingPlaylistPickerTrack: StateFlow<Track?> = _pendingPlaylistPickerTrack.asStateFlow()

    fun requestPlaylistPickerForCurrentTrack(): Track? {
        val current = _state.value.currentTrack ?: return null
        _pendingPlaylistPickerTrack.value = current
        return current
    }

    fun clearPendingPlaylistPicker() {
        _pendingPlaylistPickerTrack.value = null
    }

    @Volatile
    private var onTrackStartedListener: ((Track) -> Unit)? = null

    @Volatile
    private var onTrackFinishedNaturallyListener: ((Track) -> Unit)? = null

    @Volatile
    private var onTrackUnplayableListener: ((Track, Boolean) -> Unit)? = null

    @Volatile
    private var onQueueLowListener: ((Track) -> Unit)? = null

    @Volatile
    private var onActiveSessionPlayerChanged: ((Player) -> Unit)? = null

    interface ListenTogetherEngineBridge {
        fun onUserSelectTrack(track: Track, positionMs: Long, isPlaying: Boolean)
        fun onUserPlayPause(isPlaying: Boolean, positionMs: Long)
        fun onUserSeek(positionMs: Long, isPlaying: Boolean)
        fun onNaturalTrackEnd(finishedTrack: Track, nextCandidate: Track?): Boolean
        fun onLocalResumeCatchUp(): Boolean
        fun onRemoteTrackUnavailable(track: Track)
    }

    @Volatile
    private var listenTogetherBridge: ListenTogetherEngineBridge? = null

    @Volatile
    private var isApplyingRemoteSync: Boolean = false

    @Volatile
    private var wasLocallyInterrupted: Boolean = false

    @Volatile
    private var pendingRemoteSyncTrackId: String? = null

    @Volatile
    private var pendingRemoteSyncPositionProvider: (() -> Long)? = null

    @Volatile
    private var pendingRemoteSyncShouldPlay: Boolean = true

    fun setListenTogetherBridge(bridge: ListenTogetherEngineBridge?) {
        listenTogetherBridge = bridge
        if (bridge == null) {
            pendingRemoteSyncTrackId = null
            pendingRemoteSyncPositionProvider = null
            wasLocallyInterrupted = false
        }
    }

    fun currentPlaybackPositionMs(): Long {
        val st = activePlayer.playbackState
        return if (st == Player.STATE_READY || st == Player.STATE_BUFFERING) {
            activePlayer.currentPosition.coerceAtLeast(0L)
        } else {
            _positionMs.value.coerceAtLeast(0L)
        }
    }

    fun isActivePlayerReady(): Boolean = activePlayer.playbackState == Player.STATE_READY

    fun isLocallyInterrupted(): Boolean = wasLocallyInterrupted

    fun applyRemoteTrack(
        track: Track,
        targetPositionMsProvider: () -> Long,
        shouldPlay: Boolean
    ) {
        isApplyingRemoteSync = true
        wasLocallyInterrupted = false
        try {
            val current = _state.value.currentTrack
            val currentVid = current?.youtubeVideoId().orEmpty()
            val targetVid = track.youtubeVideoId()
            val sameTrack = current != null && (
                current.id == track.id ||
                    (currentVid.isNotBlank() && currentVid == targetVid)
                )
            if (sameTrack && activePlayer.playbackState == Player.STATE_READY) {
                pendingRemoteSyncTrackId = null
                pendingRemoteSyncPositionProvider = null
                val targetPos = targetPositionMsProvider().coerceAtLeast(0L)
                val dur = activePlayer.duration.takeIf { it > 0L && it != C.TIME_UNSET }
                    ?: track.durationMs
                val clamped = if (dur > 1_500L) targetPos.coerceIn(0L, dur - 500L) else targetPos
                activePlayer.seekTo(clamped)
                _positionMs.value = clamped
                if (shouldPlay && (!_state.value.isPlaying || !activePlayer.isPlaying)) {
                    focusStateMachine.onEvent(AudioFocusEvent.UserPlay(System.currentTimeMillis()), focusPolicy)
                    playOrResumeWithFade()
                } else if (!shouldPlay && (_state.value.isPlaying || activePlayer.isPlaying)) {
                    focusStateMachine.onEvent(AudioFocusEvent.UserPause(System.currentTimeMillis()), focusPolicy)
                    pauseWithFade(durationMs = 120L)
                }
                return
            }

            pendingRemoteSyncTrackId = track.id
            pendingRemoteSyncPositionProvider = targetPositionMsProvider
            pendingRemoteSyncShouldPlay = shouldPlay
            _unplayableTrackIds.update { it - track.id }
            prefetchedStreams.remove(track.id)

            // If this track already exists in the current queue, jump to it; otherwise play it cleanly
            val existingIdx = _state.value.queue.indexOfFirst {
                it.id == track.id || (targetVid.isNotBlank() && it.youtubeVideoId() == targetVid)
            }
            if (existingIdx >= 0) {
                jumpToQueueIndex(existingIdx, allowCrossfade = false, userInitiated = false)
            } else {
                playQueue(listOf(track), startIndex = 0, userInitiated = false, sourceLabel = "Listen Together")
            }
        } finally {
            isApplyingRemoteSync = false
        }
    }

    fun applyRemotePlayPause(shouldPlay: Boolean, targetPositionMs: Long? = null) {
        if (_state.value.currentTrack == null) return
        isApplyingRemoteSync = true
        wasLocallyInterrupted = false
        try {
            if (targetPositionMs != null && activePlayer.playbackState == Player.STATE_READY) {
                val dur = activePlayer.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: 0L
                val clamped = if (dur > 1_500L) targetPositionMs.coerceIn(0L, dur - 500L) else targetPositionMs.coerceAtLeast(0L)
                activePlayer.seekTo(clamped)
                _positionMs.value = clamped
            }
            if (shouldPlay) {
                if (!_state.value.isPlaying || !activePlayer.isPlaying) {
                    focusStateMachine.onEvent(AudioFocusEvent.UserPlay(System.currentTimeMillis()), focusPolicy)
                    playOrResumeWithFade()
                }
            } else {
                if (_state.value.isPlaying || activePlayer.isPlaying || _state.value.isResolving || _state.value.isBuffering) {
                    focusStateMachine.onEvent(AudioFocusEvent.UserPause(System.currentTimeMillis()), focusPolicy)
                    pauseWithFade(durationMs = 120L)
                }
            }
        } finally {
            isApplyingRemoteSync = false
        }
    }

    fun applyRemoteSeek(targetPositionMs: Long) {
        if (_state.value.currentTrack == null) return
        isApplyingRemoteSync = true
        try {
            val dur = activePlayer.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: 0L
            val clamped = if (dur > 1_500L) targetPositionMs.coerceIn(0L, dur - 500L) else targetPositionMs.coerceAtLeast(0L)
            activePlayer.seekTo(clamped)
            _positionMs.value = clamped
        } finally {
            isApplyingRemoteSync = false
        }
    }

    @Volatile
    private var hideShortSongsEnabled: Boolean = true

    @Volatile
    private var minSongDurationMs: Long = ShortSongFilter.MIN_SONG_DURATION_MS

    fun setShortSongRule(enabled: Boolean, thresholdMs: Long) {
        hideShortSongsEnabled = enabled
        minSongDurationMs = thresholdMs.coerceAtLeast(1_000L)
    }

    private fun isShortSongBlocked(durationMs: Long?): Boolean =
        !ShortSongFilter.isDurationAllowed(durationMs, hideShortSongsEnabled, minSongDurationMs)

    private var consecutiveUnplayableSkips: Int = 0
    private var consecutivePreloadFailures: Int = 0
    private var queuePrecacheJob: Job? = null
    private val precachedKeys = ConcurrentHashMap<String, Boolean>()

    fun setOnTrackStartedListener(listener: ((Track) -> Unit)?) {
        onTrackStartedListener = listener
    }

    fun setOnTrackFinishedNaturallyListener(listener: ((Track) -> Unit)?) {
        onTrackFinishedNaturallyListener = listener
    }

    fun setOnTrackUnplayableListener(listener: ((Track, Boolean) -> Unit)?) {
        onTrackUnplayableListener = listener
    }

    fun setOnQueueLowListener(listener: ((Track) -> Unit)?) {
        onQueueLowListener = listener
    }

    fun setOnActiveSessionPlayerChanged(listener: ((Player) -> Unit)?) {
        onActiveSessionPlayerChanged = listener
    }

    fun setSkipMemoryShuffleOrderer(orderer: ((List<QueueItem>) -> List<QueueItem>)?) {
        queueManager.shuffleOrderer = orderer
    }

    fun markTrackPlayable(trackId: String) {
        _unplayableTrackIds.update { it - trackId }
    }

    private val media3AudioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .setSpatializationBehavior(C.SPATIALIZATION_BEHAVIOR_NEVER)
        .build()

    // Centralized audio focus & output-device state machine so both A/B decks can overlap
    // smoothly during crossfade without stealing focus from each other, while reacting
    // deterministically to calls, navigation, alarms, other apps, and headphone/BT events.
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus: Boolean = false
    private var duckMultiplier: Float = 1.0f
    private val focusStateMachine = AudioFocusStateMachine()
    @Volatile
    private var focusPolicy: AudioFocusPolicy = AudioFocusPolicy()
    private var focusFlapJob: Job? = null

    fun setAudioFocusPolicy(policy: AudioFocusPolicy) {
        focusPolicy = policy
    }

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        scope.launch {
            val nowMs = System.currentTimeMillis()
            val event = when (focusChange) {
                AudioManager.AUDIOFOCUS_LOSS -> {
                    hasAudioFocus = false
                    AudioFocusEvent.FocusLostPermanent(nowMs)
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    hasAudioFocus = false
                    AudioFocusEvent.FocusLostTransient(nowMs)
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                    AudioFocusEvent.FocusLostCanDuck(nowMs)
                }
                AudioManager.AUDIOFOCUS_GAIN -> {
                    hasAudioFocus = true
                    AudioFocusEvent.FocusGained(nowMs)
                }
                else -> return@launch
            }
            // Debounce rapid focus-gain flapping (e.g. < 250ms transient glitches)
            if (event is AudioFocusEvent.FocusGained && focusPolicy.flapDebounceMs > 0L) {
                focusFlapJob?.cancel()
                focusFlapJob = scope.launch {
                    delay(focusPolicy.flapDebounceMs)
                    executeFocusAction(focusStateMachine.onEvent(event, focusPolicy).action)
                }
            } else {
                focusFlapJob?.cancel()
                executeFocusAction(focusStateMachine.onEvent(event, focusPolicy).action)
            }
        }
    }

    private fun executeFocusAction(action: AudioFocusAction) {
        when (action) {
            AudioFocusAction.NONE -> Unit
            AudioFocusAction.DUCK_VOLUME -> animateDuckMultiplier(targetDuck = 0.25f, durationMs = 220L)
            AudioFocusAction.RESTORE_VOLUME -> animateDuckMultiplier(targetDuck = 1.0f, durationMs = 360L)
            AudioFocusAction.PAUSE_FOR_USER -> pauseWithFade(durationMs = 220L)
            AudioFocusAction.PAUSE_FOR_FOCUS_OR_NOISY -> {
                wasLocallyInterrupted = true
                pauseBothDecksForFocusOrNoisy()
            }
            AudioFocusAction.PLAY_OR_RESUME -> {
                animateDuckMultiplier(targetDuck = 1.0f, durationMs = 320L)
                if (wasLocallyInterrupted) {
                    wasLocallyInterrupted = false
                    if (listenTogetherBridge?.onLocalResumeCatchUp() == true) {
                        return
                    }
                }
                if (_state.value.currentTrack != null) {
                    playOrResumeWithFade(fromAutoResume = true)
                } else {
                    resumeOrRestorePlayback()
                }
            }
        }
    }

    private fun pauseBothDecksForFocusOrNoisy() {
        crossfadeJob?.cancel()
        isCrossfading = false
        // Pause standby deck immediately if we were mid-crossfade so both decks stop cleanly
        if (standbyPlayer.isPlaying) {
            standbyPlayer.volume = 0f
            standbyPlayer.pause()
        }
        pauseWithFade(durationMs = 140L)
    }

    fun onBecomingNoisy(
        deviceType: OutputDeviceType = OutputDeviceType.WIRED_OR_USB,
        deviceKey: String = ""
    ) {
        val transition = focusStateMachine.onEvent(
            AudioFocusEvent.BecomingNoisy(System.currentTimeMillis(), deviceType, deviceKey),
            focusPolicy
        )
        executeFocusAction(transition.action)
    }

    fun onOutputDeviceConnected(
        deviceType: OutputDeviceType,
        deviceKey: String,
        isCallActive: Boolean
    ) {
        val transition = focusStateMachine.onEvent(
            AudioFocusEvent.DeviceConnected(
                nowMs = System.currentTimeMillis(),
                deviceType = deviceType,
                deviceKey = deviceKey,
                isCallActive = isCallActive
            ),
            focusPolicy
        )
        executeFocusAction(transition.action)
    }

    fun onOutputDeviceDisconnected(deviceType: OutputDeviceType, deviceKey: String) {
        val transition = focusStateMachine.onEvent(
            AudioFocusEvent.DeviceDisconnected(System.currentTimeMillis(), deviceType, deviceKey),
            focusPolicy
        )
        executeFocusAction(transition.action)
    }

    /**
     * 250 MB on-device LRU audio disk cache shared across both Deck A and Deck B.
     * Initialized asynchronously on Dispatchers.IO so app startup never blocks the Main UI thread.
     */
    @OptIn(UnstableApi::class)
    @Volatile
    private var audioCache: SimpleCache? = null

    @Volatile
    private var activeCacheKey: String? = null

    // Dedicated HTTP factories per deck so provider headers on Deck A never collide with Deck B
    @OptIn(UnstableApi::class)
    private val httpFactoryA: DefaultHttpDataSource.Factory = createHttpDataSourceFactory()

    @OptIn(UnstableApi::class)
    private val httpFactoryB: DefaultHttpDataSource.Factory = createHttpDataSourceFactory()

    @OptIn(UnstableApi::class)
    private fun createHttpDataSourceFactory(): DefaultHttpDataSource.Factory {
        return DefaultHttpDataSource.Factory()
            .setUserAgent(StreamSourceRouter.USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(8_000)
            .setReadTimeoutMs(10_000)
    }

    private data class OfflinePlaybackData(
        val resolved: ResolvedAudioStream,
        val localArtworkUri: String,
        val artworkBytes: ByteArray?
    )

    private suspend fun findOfflinePlaybackData(track: Track): OfflinePlaybackData? =
        withContext(Dispatchers.IO) {
            val entity = runCatching { shadeDao.getDownloadedTrack(track.id) }.getOrNull()
                ?: return@withContext null
            val audioFile = OfflineStoragePaths.resolveAudioFile(appContext, entity.localAudioPath)
                ?: return@withContext null

            var localArtUri = ""
            var artBytes: ByteArray? = null
            val artFile = OfflineStoragePaths.resolveArtworkFile(appContext, entity.localArtworkPath)
            if (artFile != null) {
                localArtUri = Uri.fromFile(artFile).toString()
                artBytes = runCatching { artFile.readBytes() }.getOrNull()
            }

            val resolved = ResolvedAudioStream(
                providerId = PROVIDER_OFFLINE_FILE,
                providerLabel = "Offline",
                streamUrl = Uri.fromFile(audioFile).toString(),
                codecBadge = entity.codecBadge,
                bitrateKbps = entity.bitrateKbps,
                durationMs = if (entity.durationMs > 0L) entity.durationMs else track.durationMs,
                pipedVideoId = entity.videoId,
                providerTrackId = entity.videoId
            )
            OfflinePlaybackData(resolved, localArtUri, artBytes)
        }

    private fun isHlsStreamUrl(url: String): Boolean {
        return url.contains(".m3u8", ignoreCase = true) || url.contains("/manifest/hls", ignoreCase = true)
    }

    @OptIn(UnstableApi::class)
    private fun applyHeadersToFactory(
        httpFactory: DefaultHttpDataSource.Factory,
        headers: Map<String, String>
    ) {
        val ua = headers.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
            ?.value
            ?.takeIf { it.isNotBlank() }
            ?: StreamSourceRouter.USER_AGENT
        val nonUaHeaders = headers.filterKeys { !it.equals("User-Agent", ignoreCase = true) }
        httpFactory.setUserAgent(ua)
        httpFactory.setDefaultRequestProperties(nonUaHeaders)
    }

    @OptIn(UnstableApi::class)
    private fun createDeckDataSourceFactory(
        httpFactory: DefaultHttpDataSource.Factory
    ): DataSource.Factory {
        val dynamicCachedHttp = DataSource.Factory {
            val cache = audioCache
            if (cache != null) {
                CacheDataSource.Factory()
                    .setCache(cache)
                    .setUpstreamDataSourceFactory(httpFactory)
                    .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                    .createDataSource()
            } else {
                httpFactory.createDataSource()
            }
        }
        return DefaultDataSource.Factory(appContext, dynamicCachedHttp)
    }

    /**
     * Tuned to eliminate mid-song rebuffering: builds a solid 2.2s cushion before audio
     * starts and keeps 45s-120s buffered ahead in RAM + 250 MB on disk.
     */
    @OptIn(UnstableApi::class)
    private fun createLoadControl(): DefaultLoadControl {
        return DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 45_000,
                /* maxBufferMs = */ 120_000,
                /* bufferForPlaybackMs = */ 900,
                /* bufferForPlaybackAfterRebufferMs = */ 2_000
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
    }

    @OptIn(UnstableApi::class)
    private fun createSafeRenderersFactory(
        masterProcessor: CleanMasterAudioProcessor,
        eqProcessor: EqualizerAudioProcessor,
        bandTap: AudioBandLevelTap
    ): DefaultRenderersFactory {
        val defaultAudioTrackProvider = DefaultAudioTrackProvider()
        val safeAudioTrackProvider = DefaultAudioSink.AudioTrackProvider { config, attrs, audioSessionId ->
            // Media3 1.6.1 passes AudioManager.ERROR (-1) into DefaultAudioSink if
            // AudioManager.generateAudioSessionId() fails at player init. Clamp <= 0 to
            // C.AUDIO_SESSION_ID_UNSET (0) so AudioTrack.Builder auto-generates a valid session ID.
            val safeSessionId = if (audioSessionId > 0) audioSessionId else C.AUDIO_SESSION_ID_UNSET
            defaultAudioTrackProvider.getAudioTrack(config, attrs, safeSessionId)
        }
        val bufferSizeProvider = DefaultAudioTrackBufferSizeProvider.Builder()
            // Larger 500ms-1000ms PCM AudioTrack buffer eliminates underrun crackling / "old radio" static
            .setMinPcmBufferDurationUs(500_000)
            .setMaxPcmBufferDurationUs(1_000_000)
            .setPcmBufferMultiplicationFactor(4)
            .build()
        return object : DefaultRenderersFactory(appContext) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    // Keep float output & audio offload disabled so our PCM EqualizerAudioProcessor always runs
                    .setEnableFloatOutput(false)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(masterProcessor, eqProcessor, bandTap.processor))
                    .setAudioTrackBufferSizeProvider(bufferSizeProvider)
                    .setAudioTrackProvider(safeAudioTrackProvider)
                    .build()
            }
        }.setEnableDecoderFallback(true)
    }

    @OptIn(UnstableApi::class)
    private fun ensureValidAudioSessionId(player: ExoPlayer) {
        if (player.audioSessionId <= 0) {
            val freshId = runCatching { audioManager.generateAudioSessionId() }.getOrDefault(0)
            if (freshId > 0) {
                player.audioSessionId = freshId
            }
        }
    }

    private fun isAudioSinkFailure(error: PlaybackException): Boolean {
        var cause: Throwable? = error.cause
        while (cause != null) {
            if (cause is AudioSink.InitializationException || cause is AudioSink.WriteException) {
                return true
            }
            cause = cause.cause
        }
        return false
    }

    @OptIn(UnstableApi::class)
    private fun createDeckPlayer(
        httpFactory: DefaultHttpDataSource.Factory,
        masterProcessor: CleanMasterAudioProcessor,
        eqProcessor: EqualizerAudioProcessor,
        bandTap: AudioBandLevelTap
    ): ExoPlayer {
        return ExoPlayer.Builder(appContext, createSafeRenderersFactory(masterProcessor, eqProcessor, bandTap))
            .setMediaSourceFactory(DefaultMediaSourceFactory(createDeckDataSourceFactory(httpFactory)))
            .setLoadControl(createLoadControl())
            // Focus & BECOMING_NOISY are managed centrally by ShadeAudioEngine's AudioFocusStateMachine
            // so both decks can overlap during crossfade and user headphone settings are honored.
            .setAudioAttributes(media3AudioAttributes, /* handleAudioFocus = */ false)
            .setHandleAudioBecomingNoisy(false)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
            .apply {
                trackSelectionParameters = trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                    .build()
            }
    }

    // Dual-Deck A/B Architecture with independent loudness, 5-band parametric EQ & Living Cover band tap
    @OptIn(UnstableApi::class)
    private val masterProcessorA = CleanMasterAudioProcessor()
    @OptIn(UnstableApi::class)
    private val masterProcessorB = CleanMasterAudioProcessor()
    @OptIn(UnstableApi::class)
    private val eqProcessorA = EqualizerAudioProcessor()
    @OptIn(UnstableApi::class)
    private val eqProcessorB = EqualizerAudioProcessor()
    @OptIn(UnstableApi::class)
    private val bandTapA = AudioBandLevelTap()
    @OptIn(UnstableApi::class)
    private val bandTapB = AudioBandLevelTap()
    private val playerA: ExoPlayer = createDeckPlayer(httpFactoryA, masterProcessorA, eqProcessorA, bandTapA)
    private val playerB: ExoPlayer = createDeckPlayer(httpFactoryB, masterProcessorB, eqProcessorB, bandTapB)
    private var activeDeck: Int = 0

    @OptIn(UnstableApi::class)
    fun setAudioBandTapActive(active: Boolean) {
        bandTapA.active = active
        bandTapB.active = active
        if (!active) {
            bandTapA.resetLevels()
            bandTapB.resetLevels()
        }
    }

    @OptIn(UnstableApi::class)
    fun readAudioBandLevels(): AudioBandLevels {
        if (!_state.value.isPlaying) return AudioBandLevels()
        return if (activeDeck == 0) bandTapA.readLevels() else bandTapB.readLevels()
    }

    @OptIn(UnstableApi::class)
    private fun masterProcessorForDeck(deckIndex: Int): CleanMasterAudioProcessor =
        if (deckIndex == 0) masterProcessorA else masterProcessorB

    private val activePlayer: ExoPlayer
        get() = if (activeDeck == 0) playerA else playerB

    private val standbyPlayer: ExoPlayer
        get() = if (activeDeck == 0) playerB else playerA

    private val standbyDeckIndex: Int
        get() = if (activeDeck == 0) 1 else 0

    private fun playerForDeck(deckIndex: Int): ExoPlayer = if (deckIndex == 0) playerA else playerB

    @OptIn(UnstableApi::class)
    private fun httpFactoryForDeck(deckIndex: Int): DefaultHttpDataSource.Factory {
        return if (deckIndex == 0) httpFactoryA else httpFactoryB
    }

    private val streamRouter = StreamSourceRouter(appContext)
    private val loudnessService = LoudnessNormalizerService(appContext)
    private val lastPlaybackStore = LastPlaybackStore(appContext)
    private val queueManager = QueueManager()
    val queueState: StateFlow<QueueState> = queueManager.state

    @Volatile
    private var stepSyncSpeedRatio: Float = 1.0f

    private val stepSyncManager: StepSyncManager = StepSyncManager(
        context = appContext,
        scope = scope,
        onTargetPaceOrCandidatesUpdated = { syncStepSyncCandidatesAndReorder() },
        onSpeedNudgeUpdated = { ratio ->
            stepSyncSpeedRatio = ratio.coerceIn(0.95f, 1.05f)
            applyEffectivePlaybackSpeed()
        }
    )
    val stepSyncState: StateFlow<StepSyncUiState> = stepSyncManager.uiState
    private val shadeDao by lazy { ShadeDatabase.getInstance(appContext).shadeDao() }
    private var lastPlaybackPersistedAtMs: Long = 0L
    private var persistDebounceJob: Job? = null
    private var pendingRestoreTrackId: String? = null
    private var pendingRestorePositionMs: Long = 0L
    private var controllerFuture: ListenableFuture<MediaController>? = null

    @Volatile
    private var skipSponsorSegmentsEnabled: Boolean = true
    @Volatile
    private var streamingQuality: String = "high"
    @Volatile
    private var dataSaverEnabled: Boolean = false
    private var activeSkipSegments: List<SkipSegment> = emptyList()
    private val skippedSegmentStarts = mutableSetOf<Long>()
    private var sponsorBlockJob: Job? = null

    fun setSkipSponsorSegments(enabled: Boolean) {
        skipSponsorSegmentsEnabled = enabled
    }

    fun setStreamingPreferences(quality: String, dataSaver: Boolean) {
        val changed = streamingQuality != quality || dataSaverEnabled != dataSaver
        streamingQuality = quality
        dataSaverEnabled = dataSaver
        if (changed) {
            prefetchedStreams.clear()
            clearStandbyPreloadIfIdle()
        }
    }

    @OptIn(UnstableApi::class)
    fun setConstantVolumePreferences(
        mode: LoudnessNormalizationMode,
        targetLevel: LoudnessTargetLevel,
        preAnalyzeNext: Boolean
    ) {
        val changed = loudnessService.mode != mode ||
            loudnessService.targetLevel != targetLevel ||
            loudnessService.preAnalyzeNext != preAnalyzeNext
        loudnessService.updateSettings(mode, targetLevel, preAnalyzeNext)
        if (!changed) return

        // Smoothly update active deck gain (~1s ramp) if a song is currently playing
        val current = _state.value
        val activeTrack = current.currentTrack
        if (activeTrack != null) {
            val newGainDb = if (mode == LoudnessNormalizationMode.OFF) {
                0f
            } else {
                loudnessService.computeGainDbForTrack(activeTrack, current.queue, current.currentIndex) ?: 0f
            }
            masterProcessorForDeck(activeDeck).setNormalizationGainDb(newGainDb, rampMs = 1_000L)
        }
        syncLoudnessLookAhead()
    }

    fun getLoudnessCacheStats(): Pair<Int, Long> = loudnessService.getCacheStats()

    fun clearLoudnessCache() {
        loudnessService.clearCache()
    }

    /**
     * Removes streamed audio cache entries that haven't been touched in [maxAgeDays] days
     * so cache naturally shrinks over time without affecting currently playing or next-up tracks.
     */
    @OptIn(UnstableApi::class)
    fun pruneStaleAudioCacheEntries(
        maxAgeDays: Int = 7,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val cache = audioCache ?: return
        val cutoffMs = nowMs - maxAgeDays.toLong() * 24L * 60L * 60L * 1000L
        val protectedKey = activeCacheKey
        runCatching {
            val keysSnapshot = cache.keys.toList()
            for (key in keysSnapshot) {
                if (key == protectedKey) continue
                val spans = cache.getCachedSpans(key)
                val latestTouch = spans.maxOfOrNull { it.lastTouchTimestamp } ?: 0L
                if (latestTouch in 1L until cutoffMs) {
                    runCatching { cache.removeResource(key) }
                    precachedKeys.remove(key)
                }
            }
        }
    }

    /**
     * Clears all cached streamed audio bytes (preserving the currently playing track's cache key
     * so active playback never interrupts). Offline Downloads in `filesDir` are untouched.
     */
    @OptIn(UnstableApi::class)
    fun clearAudioStreamCache() {
        val cache = audioCache ?: return
        val protectedKey = activeCacheKey
        runCatching {
            val keysSnapshot = cache.keys.toList()
            for (key in keysSnapshot) {
                if (key == protectedKey) continue
                runCatching { cache.removeResource(key) }
                precachedKeys.remove(key)
            }
        }
    }

    @OptIn(UnstableApi::class)
    private fun applyLoudnessForDeck(
        deckIndex: Int,
        track: Track,
        youtubeLoudnessDb: Float?,
        isInitialStart: Boolean
    ) {
        val processor = masterProcessorForDeck(deckIndex)
        processor.cancelLiveStreamEstimate()

        if (loudnessService.mode == LoudnessNormalizationMode.OFF) {
            processor.setNormalizationGainDb(0f, rampMs = if (isInitialStart) 0L else 1_000L)
            return
        }

        // If YouTube provided loudnessDb metadata, record it immediately (relative to -14 LUFS)
        LoudnessTagReader.fromYouTubeLoudnessDb(youtubeLoudnessDb)?.let { ytLufs ->
            val isStableId = track.id.startsWith("yt_")
            loudnessService.recordStreamMeasurement(
                songId = track.id,
                measuredLufs = ytLufs,
                peakLinear = 0.95f,
                isStableSongId = isStableId,
                isFinal = true
            )
        }

        val current = _state.value
        val readyGainDb = loudnessService.computeGainDbForTrack(track, current.queue, current.currentIndex)
        if (readyGainDb != null) {
            processor.setNormalizationGainDb(readyGainDb, rampMs = if (isInitialStart) 0L else 1_000L)
            return
        }

        // Not analyzed yet: start at neutral gain (0 dB) immediately without blocking playback
        processor.setNormalizationGainDb(0f, rampMs = 0L)

        // For remote network streams without a tag, run a live 24s in-memory PCM estimate
        // purely to populate LoudnessGainCache for future plays — never yank volume mid-song.
        if (track.source == TrackSource.MUSIC_CATALOG && activeProviderId != PROVIDER_OFFLINE_FILE) {
            val isStableId = track.id.startsWith("yt_")
            processor.startLiveStreamEstimate(track.id) { measuredTrackId, lufs, peak ->
                loudnessService.recordStreamMeasurement(
                    songId = measuredTrackId,
                    measuredLufs = lufs,
                    peakLinear = peak,
                    isStableSongId = isStableId,
                    isFinal = true
                )
            }
        }
    }

    @OptIn(UnstableApi::class)
    private fun syncLoudnessLookAhead() {
        val current = _state.value
        if (current.queue.isEmpty() || current.currentIndex !in current.queue.indices) return
        loudnessService.updateLookAheadWindow(
            queue = current.queue,
            currentIndex = current.currentIndex,
            repeatMode = current.repeatMode,
            shuffleEnabled = current.shuffleEnabled,
            plannedShuffleNextIndex = plannedShuffleNextIndex,
            onActiveTrackGainReady = { _, _, _ ->
                // Upcoming tracks are pre-analyzed and cached so normalization applies
                // cleanly from 0:00 at track start without mid-song volume drift.
            }
        )
        if (stepSyncManager.isEnabled()) {
            syncStepSyncCandidatesAndReorder()
        }
    }

    fun setStepSyncEnabled(enabled: Boolean): Boolean {
        val active = stepSyncManager.setEnabled(enabled)
        if (active) {
            stepSyncManager.onCurrentTrackChanged(_state.value.currentTrack)
            attachLiveBpmTapIfNeeded(activeDeck, _state.value.currentTrack)
            syncStepSyncCandidatesAndReorder()
        } else {
            masterProcessorA.cancelLiveBpmEstimate()
            masterProcessorB.cancelLiveBpmEstimate()
        }
        return active
    }

    fun reportStepSyncPermissionDenied() {
        stepSyncManager.reportPermissionDenied()
    }

    fun clearStepSyncStatusMessage() {
        stepSyncManager.clearStatusMessage()
    }

    fun setStepSyncSpeedNudgeEnabled(enabled: Boolean) {
        stepSyncManager.setSpeedNudgeEnabled(enabled)
    }

    fun setStepSyncPlaylistSource(playlistId: Long?, playlistName: String?, tracks: List<Track>) {
        stepSyncManager.setPlaylistSource(playlistId, playlistName, tracks)
    }

    fun clearBpmCache() {
        stepSyncManager.tempoService.clearCache()
    }

    fun getBpmCacheStats(): Pair<Int, Long> = stepSyncManager.tempoService.getCacheStats()

    @OptIn(UnstableApi::class)
    private fun attachLiveBpmTapIfNeeded(deckIndex: Int, track: Track?) {
        val processor = masterProcessorForDeck(deckIndex)
        if (!stepSyncManager.isEnabled() || track == null) {
            processor.cancelLiveBpmEstimate()
            return
        }
        val cached = stepSyncManager.tempoService.getCachedBpm(track.id)
        if (cached != null) {
            processor.cancelLiveBpmEstimate()
            stepSyncManager.onCurrentTrackChanged(track)
            return
        }
        processor.startLiveBpmEstimate(track.id) { measuredTrackId, bpm ->
            scope.launch {
                stepSyncManager.onTrackBpmDiscovered(measuredTrackId, bpm)
            }
        }
    }

    private fun syncStepSyncCandidatesAndReorder() {
        if (!stepSyncManager.isEnabled()) return
        val qState = queueManager.currentState()
        val currentTrack = qState.currentTrack
        val currentIdx = qState.currentIndex

        val playlistCandidates = stepSyncManager.getPlaylistCandidates()
            .filter { it.id != currentTrack?.id }
        val upcomingQueueTracks = qState.upcomingItems.map { it.track }

        // Analyze only the next few candidate songs (never the whole library)
        val candidatesToAnalyze = buildList {
            if (currentTrack != null && stepSyncManager.tempoService.getCachedBpm(currentTrack.id) == null) {
                add(currentTrack)
            }
            if (playlistCandidates.isNotEmpty()) {
                addAll(playlistCandidates.take(TempoAnalyzerService.MAX_CANDIDATES))
            } else {
                addAll(upcomingQueueTracks.take(TempoAnalyzerService.MAX_CANDIDATES))
            }
        }

        stepSyncManager.tempoService.analyzeCandidates(
            candidates = candidatesToAnalyze,
            resolveRemoteStreamUrl = { candidate ->
                val cachedStream = prefetchedStreams[candidate.id]
                    ?.takeIf { System.currentTimeMillis() - it.resolvedAtMs <= PREFETCH_TTL_MS }
                if (cachedStream != null) {
                    cachedStream.streamUrl to cachedStream.headers
                } else {
                    runCatching {
                        streamRouter.resolveNextStream(
                            track = candidate,
                            skipProviders = emptySet(),
                            targetMaxBitrateKbps = 72,
                            onTryingAnotherSource = {}
                        )
                    }.getOrNull()?.let { resolved ->
                        resolved.streamUrl to resolved.headers
                    }
                }
            },
            onBpmReady = { trackId, bpm ->
                scope.launch {
                    stepSyncManager.onTrackBpmDiscovered(trackId, bpm)
                }
            }
        )

        val targetPace = stepSyncManager.getCurrentTargetPace() ?: return
        if (isCrossfading || currentIdx !in qState.items.indices) return

        // Reorder ONLY upcoming tracks — never cut or touch currentIndex
        if (playlistCandidates.isNotEmpty()) {
            val best = StepSyncTrackSelector.selectBestUpcoming(
                upcomingTracks = playlistCandidates,
                bpmProvider = { stepSyncManager.tempoService.getCachedBpm(it) },
                targetPaceSpm = targetPace
            ) ?: return

            val nextTrackId = qState.items.getOrNull(currentIdx + 1)?.track?.id
            if (nextTrackId == best.track.id) return

            val existingUpcomingIdx = qState.upcomingItems.indexOfFirst { it.track.id == best.track.id }
            if (existingUpcomingIdx > 0) {
                reorderQueueItem(currentIdx + 1 + existingUpcomingIdx, currentIdx + 1)
            } else if (existingUpcomingIdx < 0) {
                playNextInQueue(best.track)
            }
        } else if (upcomingQueueTracks.size > 1) {
            val best = StepSyncTrackSelector.selectBestUpcoming(
                upcomingTracks = upcomingQueueTracks,
                bpmProvider = { stepSyncManager.tempoService.getCachedBpm(it) },
                targetPaceSpm = targetPace
            ) ?: return

            if (best.upcomingIndex > 0) {
                reorderQueueItem(currentIdx + 1 + best.upcomingIndex, currentIdx + 1)
            }
        }
    }

    private fun effectivePlaybackSpeed(): Float {
        return (_state.value.playbackSpeed * stepSyncSpeedRatio).coerceIn(0.5f, 2.0f)
    }

    private fun applyEffectivePlaybackSpeed() {
        val params = PlaybackParameters(effectivePlaybackSpeed(), 1.0f)
        playerA.playbackParameters = params
        playerB.playbackParameters = params
    }

    private fun effectiveMaxBitrateKbps(): Int {
        if (dataSaverEnabled) return 72
        return when (streamingQuality.lowercase()) {
            "low" -> 72
            "medium" -> 132
            else -> 320
        }
    }

    private var activeTrackId: String? = null
    private var activeProviderId: String? = null
    private var activePipedVideoId: String = ""
    private var activeTrackUserInitiated: Boolean = false
    private val failedProvidersForTrack = mutableSetOf<String>()
    private val failedPipedVideoIdsForTrack = mutableSetOf<String>()

    /**
     * Short-lived in-memory pre-resolved streams for upcoming queue tracks (6-min TTL).
     * Never persisted in the queue or database; evicted on expiry or playback error.
     */
    private val prefetchedStreams = ConcurrentHashMap<String, ResolvedAudioStream>()

    // Tracks the pre-buffered track sitting ready on standbyPlayer
    private var standbyPreload: StandbyPreload? = null
    private var plannedShuffleNextIndex: Int? = null

    // Smooth fade & crossfade state
    private var targetVolume: Float = 1.0f
    private var isPauseFading: Boolean = false
    private var isCrossfading: Boolean = false
    private var fadeJob: Job? = null
    private var duckJob: Job? = null
    private var crossfadeJob: Job? = null

    private var sleepTimerJob: Job? = null
    @Volatile
    private var smartSleepEndElapsedMs: Long = 0L
    @Volatile
    private var smartSleepFinishingLastSong: Boolean = false
    private var smartSleepWakeLock: android.os.PowerManager.WakeLock? = null

    private fun acquireSmartSleepWakeLock(durationMs: Long) {
        releaseSmartSleepWakeLock()
        runCatching {
            val pm = appContext.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
            val wl = pm?.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "JellyBeat:SmartSleep")
            wl?.setReferenceCounted(false)
            wl?.acquire((durationMs + 20L * 60_000L).coerceAtMost(4L * 60L * 60_000L))
            smartSleepWakeLock = wl
        }
    }

    private fun releaseSmartSleepWakeLock() {
        runCatching {
            smartSleepWakeLock?.let { if (it.isHeld) it.release() }
        }
        smartSleepWakeLock = null
    }

    private fun smartSleepRemainingMs(): Long {
        val end = smartSleepEndElapsedMs
        if (end <= 0L) return Long.MAX_VALUE
        return (end - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L)
    }

    private fun enterSmartSleepLastSong() {
        if (smartSleepFinishingLastSong) return
        smartSleepFinishingLastSong = true
        preloadJob?.cancel()
        crossfadeJob?.cancel()
        outgoingFadeOutJob?.cancel()
        isCrossfading = false
        clearStandbyPreloadIfIdle()
        playerA.pauseAtEndOfMediaItems = true
        playerB.pauseAtEndOfMediaItems = true
        // Ensure full volume for the final song (do not fade out or cut its ending)
        activePlayer.volume = _state.value.volume.coerceIn(0f, 1f)
        focusStateMachine.onEvent(AudioFocusEvent.SleepTimerFired(System.currentTimeMillis()), focusPolicy)
        _state.update {
            it.copy(
                sleepTimerRemainingSec = 0,
                smartSleepActive = true,
                smartSleepFinishingLastSong = true
            )
        }
    }

    private fun clearSmartSleep(restoreNormalPlayback: Boolean) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        smartSleepEndElapsedMs = 0L
        smartSleepFinishingLastSong = false
        playerA.pauseAtEndOfMediaItems = false
        playerB.pauseAtEndOfMediaItems = false
        releaseSmartSleepWakeLock()
        _state.update {
            it.copy(
                sleepTimerRemainingSec = 0,
                smartSleepActive = false,
                smartSleepFinishingLastSong = false
            )
        }
        if (restoreNormalPlayback && activePlayer.playbackState == Player.STATE_READY) {
            scheduleNextTrackPreload()
        }
    }
    private var positionJob: Job? = null
    private var resolveJob: Job? = null
    private var preloadJob: Job? = null
    private var bufferingWatchdogJob: Job? = null

    private val sessionPlayerA: Player = createDeckSessionPlayer(playerA)
    private val sessionPlayerB: Player = createDeckSessionPlayer(playerB)

    val mediaSessionPlayer: Player
        get() = if (activeDeck == 0) sessionPlayerA else sessionPlayerB

    /**
     * ForwardingPlayer exposed to MediaSessionService so lock-screen and notification
     * play/pause, next, previous, and seek buttons use smooth ear-friendly fades and
     * ShadeAudioEngine's dual-deck crossfade queue directly.
     */
    @OptIn(UnstableApi::class)
    private fun createDeckSessionPlayer(wrapped: ExoPlayer): Player = object : ForwardingPlayer(wrapped) {

        override fun getAvailableCommands(): Player.Commands {
            val builder = super.getAvailableCommands().buildUpon()
            if (_state.value.queue.isNotEmpty()) {
                builder.addAll(
                    Player.COMMAND_SEEK_TO_NEXT,
                    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    Player.COMMAND_SEEK_TO_PREVIOUS,
                    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM
                )
            }
            return builder.build()
        }

        override fun isCommandAvailable(command: Int): Boolean {
            if (_state.value.queue.isNotEmpty() &&
                (command == Player.COMMAND_SEEK_TO_NEXT ||
                    command == Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM ||
                    command == Player.COMMAND_SEEK_TO_PREVIOUS ||
                    command == Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            ) {
                return true
            }
            return super.isCommandAvailable(command)
        }

        override fun hasNextMediaItem(): Boolean = hasNextInQueue()

        override fun hasPreviousMediaItem(): Boolean = _state.value.queue.isNotEmpty()

        override fun seekToNext() {
            skipNext()
        }

        override fun seekToNextMediaItem() {
            skipNext()
        }

        override fun seekToPrevious() {
            skipPrevious()
        }

        override fun seekToPreviousMediaItem() {
            skipPrevious()
        }

        override fun pause() {
            pauseWithFade()
        }

        override fun play() {
            playOrResumeWithFade()
        }

        override fun setPlayWhenReady(playWhenReady: Boolean) {
            if (playWhenReady) {
                playOrResumeWithFade()
            } else {
                pauseWithFade()
            }
        }
    }

    @OptIn(UnstableApi::class)
    private fun initAudioCacheAsync() {
        scope.launch(Dispatchers.IO) {
            // Wipe legacy cache directories that could contain mismatched or 5.1 surround cached streams
            for (oldDirName in listOf(LEGACY_AUDIO_CACHE_DIR_NAME, LEGACY_AUDIO_CACHE_V2_DIR_NAME)) {
                runCatching {
                    val legacyDir = File(appContext.cacheDir, oldDirName)
                    if (legacyDir.exists()) {
                        legacyDir.deleteRecursively()
                    }
                }
            }
            audioCache = runCatching {
                val cacheDir = File(appContext.cacheDir, AUDIO_CACHE_DIR_NAME)
                SimpleCache(
                    cacheDir,
                    LeastRecentlyUsedCacheEvictor(AUDIO_CACHE_MAX_BYTES),
                    StandaloneDatabaseProvider(appContext)
                )
            }.getOrNull()
        }
    }

    init {
        restoreSavedEqBeforeFirstPlayback()
        initAudioCacheAsync()
        attachDeckListener(deckIndex = 0, player = playerA)
        attachDeckListener(deckIndex = 1, player = playerB)
        restoreLastPlaybackAsync()
        startPositionTicker()
    }

    @OptIn(UnstableApi::class)
    private fun restoreSavedEqBeforeFirstPlayback() {
        runCatching {
            val saved = kotlinx.coroutines.runBlocking(Dispatchers.IO) {
                kotlinx.coroutines.withTimeoutOrNull(350L) {
                    PreferencesRepository(appContext).settings.first()
                }
            }
            if (saved != null) {
                eqProcessorA.updateSettingsMb(saved.eqEnabled, saved.eqBandGainsMb, saved.extraBassPercent)
                eqProcessorB.updateSettingsMb(saved.eqEnabled, saved.eqBandGainsMb, saved.extraBassPercent)
            }
        }
    }

    private fun restoreLastPlaybackAsync() {
        scope.launch {
            val saved = withContext(Dispatchers.IO) { lastPlaybackStore.load() } ?: return@launch
            // Only restore if the user hasn't already started playing something during startup
            if (_state.value.currentTrack != null) return@launch

            val baseItems = if (saved.queueItems.isNotEmpty()) {
                saved.queueItems
            } else {
                saved.queue.mapIndexed { idx, t ->
                    QueueItem(queueItemId = "restored_${idx}_${t.id}", track = t, originalOrder = idx)
                }
            }
            // Validate local file URIs so deleted files are gracefully flagged as unavailable
            val validatedItems = withContext(Dispatchers.IO) {
                baseItems
                    .filter { ShortSongFilter.isAllowed(it.track, hideShortSongsEnabled, minSongDurationMs) }
                    .map { item ->
                        if (item.track.source == TrackSource.LOCAL_FILE && item.track.audioUrl.isNotBlank()) {
                            val exists = runCatching {
                                appContext.contentResolver.openAssetFileDescriptor(Uri.parse(item.track.audioUrl), "r")?.use { true } ?: false
                            }.getOrDefault(false)
                            if (!exists) item.copy(isUnavailable = true) else item
                        } else {
                            item
                        }
                    }
            }
            if (validatedItems.isEmpty()) return@launch
            val restoredState = queueManager.restoreState(
                QueueState(
                    items = validatedItems,
                    currentIndex = saved.currentIndex,
                    shuffleEnabled = saved.shuffleEnabled,
                    repeatMode = saved.repeatMode,
                    sourceLabel = saved.sourceLabel
                )
            )
            // If the restored active item is unavailable, point to the first playable item (still paused)
            val resolvedIndex = if (restoredState.currentItem?.isUnavailable == true) {
                restoredState.items.indexOfFirst { !it.isUnavailable }.takeIf { it >= 0 } ?: restoredState.currentIndex
            } else {
                restoredState.currentIndex
            }
            val finalQueueState = if (resolvedIndex != restoredState.currentIndex) {
                queueManager.jumpTo(resolvedIndex)
            } else {
                restoredState
            }

            val track = finalQueueState.currentTrack ?: return@launch
            val safeDuration = saved.durationMs.takeIf { it > 0L && resolvedIndex == saved.currentIndex } ?: track.durationMs
            val safePos = if (resolvedIndex == saved.currentIndex && safeDuration > 2_000L) {
                saved.positionMs.coerceIn(0L, safeDuration - 1_500L)
            } else {
                0L
            }
            pendingRestoreTrackId = track.id
            pendingRestorePositionMs = safePos
            _positionMs.value = safePos
            _state.update { current ->
                if (current.currentTrack != null) {
                    current
                } else {
                    current.copy(
                        currentTrack = track,
                        queue = finalQueueState.tracks,
                        currentIndex = finalQueueState.currentIndex,
                        durationMs = safeDuration,
                        shuffleEnabled = finalQueueState.shuffleEnabled,
                        repeatMode = finalQueueState.repeatMode,
                        isPlaying = false,
                        isBuffering = false,
                        isResolving = false,
                        activeSourceLabel = if (track.source == TrackSource.LOCAL_FILE) "Local" else ""
                    )
                }
            }
        }
    }

    private fun persistQueueDebounced() {
        persistDebounceJob?.cancel()
        persistDebounceJob = scope.launch {
            delay(500L)
            persistLastPlaybackAsync(force = true)
        }
    }

    private fun persistLastPlaybackAsync(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && (now - lastPlaybackPersistedAtMs) < 10_000L) return
        val current = _state.value
        val qState = queueManager.currentState()
        if (current.currentTrack == null || qState.items.isEmpty() || qState.currentIndex !in qState.items.indices) return
        lastPlaybackPersistedAtMs = now
        val pos = activePlayer.currentPosition
            .takeIf { it > 0L && (activePlayer.isPlaying || activePlayer.playbackState == Player.STATE_READY) }
            ?: _positionMs.value
        val snapshot = LastPlaybackSnapshot(
            queue = qState.tracks,
            currentIndex = qState.currentIndex,
            positionMs = pos.coerceAtLeast(0L),
            durationMs = current.durationMs,
            shuffleEnabled = qState.shuffleEnabled,
            repeatMode = qState.repeatMode,
            queueItems = qState.items,
            sourceLabel = qState.sourceLabel
        )
        scope.launch(Dispatchers.IO) {
            lastPlaybackStore.save(snapshot)
        }
    }

    private fun attachDeckListener(deckIndex: Int, player: ExoPlayer) {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (deckIndex != activeDeck) return
                // Keep UI showing paused state immediately once a fade-out pause starts
                if (isPauseFading && isPlaying) return
                _state.update { it.copy(isPlaying = isPlaying) }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (deckIndex != activeDeck) {
                    if (playbackState == Player.STATE_READY) {
                        consecutivePreloadFailures = 0
                    }
                    return
                }
                val dur = player.duration.takeIf { it > 0 && it != C.TIME_UNSET }
                    ?: _state.value.currentTrack?.durationMs ?: 0L
                _state.update { current ->
                    current.copy(
                        isBuffering = playbackState == Player.STATE_BUFFERING || current.isResolving,
                        durationMs = dur
                    )
                }
                if (playbackState == Player.STATE_READY) {
                    bufferingWatchdogJob?.cancel()
                    // Layer 3 last line of defense: if real prepared duration is shorter than threshold,
                    // silently skip to the next valid track (with infinite-loop protection).
                    val realPreparedDur = player.duration.takeIf { it > 0L && it != C.TIME_UNSET }
                    if (realPreparedDur != null && isShortSongBlocked(realPreparedDur)) {
                        skipShortTrackSilently()
                        return
                    }
                    consecutiveUnplayableSkips = 0
                    _state.value.currentTrack?.id?.let { playedId ->
                        if (playedId in _unplayableTrackIds.value) {
                            _unplayableTrackIds.update { it - playedId }
                        }
                        if (pendingRemoteSyncTrackId == playedId) {
                            val freshTarget = pendingRemoteSyncPositionProvider?.invoke() ?: 0L
                            val shouldPlayRemote = pendingRemoteSyncShouldPlay
                            pendingRemoteSyncTrackId = null
                            pendingRemoteSyncPositionProvider = null
                            val clampedTarget = if (dur > 1_500L) {
                                freshTarget.coerceIn(0L, dur - 500L)
                            } else {
                                freshTarget.coerceAtLeast(0L)
                            }
                            if (clampedTarget > 500L) {
                                player.seekTo(clampedTarget)
                                _positionMs.value = clampedTarget
                            }
                            if (!shouldPlayRemote) {
                                isApplyingRemoteSync = true
                                try {
                                    player.pause()
                                    _state.update { it.copy(isPlaying = false, isBuffering = false) }
                                } finally {
                                    isApplyingRemoteSync = false
                                }
                            }
                        } else if (pendingRestoreTrackId == playedId && pendingRestorePositionMs > 1_000L) {
                            val targetPos = if (dur > 2_000L) {
                                pendingRestorePositionMs.coerceIn(0L, dur - 1_500L)
                            } else {
                                pendingRestorePositionMs
                            }
                            pendingRestoreTrackId = null
                            pendingRestorePositionMs = 0L
                            player.seekTo(targetPos)
                            _positionMs.value = targetPos
                        }
                    }
                    scheduleNextTrackPreload()
                } else if (playbackState == Player.STATE_BUFFERING && player.playWhenReady) {
                    startBufferingWatchdog(deckIndex, player)
                } else if (playbackState == Player.STATE_ENDED) {
                    bufferingWatchdogJob?.cancel()
                    handleTrackEnded()
                }
            }

            @OptIn(UnstableApi::class)
            override fun onPlayerError(error: PlaybackException) {
                if (deckIndex != activeDeck) {
                    // Standby preload failed in background — silently disappear it and load the next track
                    val failedPreload = standbyPreload
                    if (failedPreload != null && failedPreload.deckIndex == deckIndex) {
                        prefetchedStreams.remove(failedPreload.track.id)
                        failedPreload.resolved?.let { r ->
                            evictCacheKeyAsync(buildCacheKey(failedPreload.track.id, r.providerId, r.providerTrackId.ifBlank { r.pipedVideoId }))
                        }
                        standbyPreload = null
                        player.stop()
                        player.clearMediaItems()
                        handleUnplayableTrack(failedPreload.track, wasActiveTrack = false)
                    } else {
                        player.stop()
                        player.clearMediaItems()
                    }
                    return
                }

                bufferingWatchdogJob?.cancel()
                if (isAudioSinkFailure(error)) {
                    // Device audio hardware/session error — do not loop across stream providers.
                    _state.update {
                        it.copy(
                            isPlaying = false,
                            isBuffering = false,
                            isResolving = false,
                            errorMessage = "Audio output error on this device. Tap play to retry."
                        )
                    }
                    return
                }
                failOverActiveTrack()
            }
        })
    }

    private fun effectiveTargetVolume(): Float {
        return (targetVolume * duckMultiplier).coerceIn(0f, 1f)
    }

    private fun requestAudioFocus(): Boolean {
        if (hasAudioFocus) return true
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val attrs = android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attrs)
                .setAcceptsDelayedFocusGain(true)
                .setWillPauseWhenDucked(false)
                .setOnAudioFocusChangeListener(audioFocusChangeListener)
                .build()
            audioFocusRequest = req
            audioManager.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                audioFocusChangeListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            )
        }
        hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        return hasAudioFocus
    }

    private fun abandonAudioFocus() {
        if (!hasAudioFocus && audioFocusRequest == null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            audioFocusRequest = null
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(audioFocusChangeListener)
        }
        hasAudioFocus = false
    }

    private fun animateDuckMultiplier(targetDuck: Float, durationMs: Long) {
        duckJob?.cancel()
        val startDuck = duckMultiplier
        duckJob = scope.launch {
            val steps = max(1, (durationMs / FADE_STEP_MS).toInt())
            for (step in 1..steps) {
                val p = step.toFloat() / steps.toFloat()
                duckMultiplier = startDuck + (targetDuck - startDuck) * p
                if (!isPauseFading && !isCrossfading && fadeJob?.isActive != true) {
                    activePlayer.volume = effectiveTargetVolume()
                }
                delay(FADE_STEP_MS)
            }
            duckMultiplier = targetDuck
            if (!isPauseFading && !isCrossfading && fadeJob?.isActive != true) {
                activePlayer.volume = effectiveTargetVolume()
            }
        }
    }

    /**
     * Smoothly ramps audio down to 0 over [durationMs] using a steep perceptual decay curve
     * before pausing ExoPlayer — fast and responsive while eliminating harsh ear-pressure clicks.
     */
    private fun pauseWithFade(durationMs: Long = PAUSE_FADE_MS) {
        persistLastPlaybackAsync(force = true)
        val currentActive = activePlayer
        val currentStandby = standbyPlayer
        val wasCrossfading = isCrossfading

        // Cancel any in-flight track resolution, stall watchdog, or track-switch fade so nothing starts playing after pause
        resolveJob?.cancel()
        bufferingWatchdogJob?.cancel()
        outgoingFadeOutJob?.cancel()
        fadeJob?.cancel()
        if (wasCrossfading) {
            crossfadeJob?.cancel()
            isCrossfading = false
        }

        val activeAudible = currentActive.isPlaying && currentActive.volume > 0.005f
        val standbyAudible = currentStandby.isPlaying && currentStandby.volume > 0.005f

        if (!activeAudible && !standbyAudible) {
            isPauseFading = false
            currentActive.volume = 0f
            currentActive.pause()
            if (currentStandby.isPlaying) {
                currentStandby.volume = 0f
                currentStandby.stop()
                currentStandby.clearMediaItems()
            }
            _state.update {
                it.copy(
                    isPlaying = false,
                    isResolving = false,
                    isBuffering = false
                )
            }
            return
        }

        isPauseFading = true
        _state.update {
            it.copy(
                isPlaying = false,
                isResolving = false,
                isBuffering = false
            )
        }

        val startActiveVol = if (activeAudible) currentActive.volume else 0f
        val startStandbyVol = if (standbyAudible) currentStandby.volume else 0f

        fadeJob = scope.launch {
            val steps = max(1, (durationMs / FADE_STEP_MS).toInt())
            for (step in 1..steps) {
                if (!isActive) return@launch
                val progress = step.toFloat() / steps.toFloat()
                // Steep quadratic decay: drops loudness immediately with zero ear pop
                val inv = (1f - progress).coerceIn(0f, 1f)
                val factor = inv * inv
                if (startActiveVol > 0f) {
                    currentActive.volume = startActiveVol * factor
                }
                if (startStandbyVol > 0f) {
                    currentStandby.volume = startStandbyVol * factor
                }
                delay(FADE_STEP_MS)
            }
            currentActive.volume = 0f
            currentActive.pause()
            if (standbyAudible || wasCrossfading) {
                currentStandby.volume = 0f
                currentStandby.stop()
                currentStandby.clearMediaItems()
            }
            isPauseFading = false
        }
    }

    /**
     * Smoothly ramps audio up from silence (or current volume if catching a mid-fade pause)
     * to the target listening volume so resuming is equally gentle on the ears.
     */
    private fun resumeWithFade(durationMs: Long = RESUME_FADE_MS, fromAutoResume: Boolean = false) {
        fadeJob?.cancel()
        isPauseFading = false
        val granted = requestAudioFocus()
        if (!granted) {
            // Focus denied by another app (e.g. active phone call): stay paused without looping
            _state.update {
                it.copy(
                    isPlaying = false,
                    statusMessage = if (fromAutoResume) null else "Audio focus held by another app"
                )
            }
            return
        }
        if (!fromAutoResume) {
            focusStateMachine.onEvent(AudioFocusEvent.UserPlay(System.currentTimeMillis()), focusPolicy)
        }

        val player = activePlayer
        val startVol = if (player.isPlaying) player.volume else 0f
        if (!player.isPlaying) {
            player.volume = 0f
            player.play()
        }
        _state.update { it.copy(isPlaying = true, statusMessage = null) }

        fadeJob = scope.launch {
            val steps = max(1, (durationMs / FADE_STEP_MS).toInt())
            for (step in 1..steps) {
                if (!isActive) return@launch
                val progress = step.toFloat() / steps.toFloat()
                // Smooth perceptual ease-in curve so volume rises gently from silence instead of jumping up immediately
                val factor = (progress * progress).coerceIn(0f, 1f)
                val dest = effectiveTargetVolume()
                player.volume = (startVol + (dest - startVol) * factor).coerceIn(0f, 1f)
                delay(FADE_STEP_MS)
            }
            player.volume = effectiveTargetVolume()
        }
    }

    private fun playOrResumeWithFade(fromAutoResume: Boolean = false) {
        val current = _state.value
        val track = current.currentTrack ?: return
        if (current.isResolving) return
        val player = activePlayer
        when {
            player.playbackState == Player.STATE_ENDED -> {
                if (track.source == TrackSource.MUSIC_CATALOG) {
                    prepareAndPlayTrack(track, resetFailedProviders = true)
                } else {
                    player.seekTo(0L)
                    resumeWithFade(fromAutoResume = fromAutoResume)
                }
            }
            player.playbackState == Player.STATE_IDLE || player.mediaItemCount == 0 -> {
                prepareAndPlayTrack(track, resetFailedProviders = true)
            }
            else -> resumeWithFade(fromAutoResume = fromAutoResume)
        }
    }

    @OptIn(UnstableApi::class)
    private fun evictCacheKeyAsync(cacheKey: String) {
        val cache = audioCache ?: return
        scope.launch(Dispatchers.IO) {
            runCatching { cache.removeResource(cacheKey) }
        }
    }

    private fun buildCacheKey(trackId: String, providerId: String, variantId: String = ""): String {
        val cleanVariant = variantId.trim()
        return if (cleanVariant.isNotEmpty()) "${trackId}_${providerId}_${cleanVariant}" else "${trackId}_${providerId}"
    }

    private fun ensurePlaybackServiceConnected() {
        if (controllerFuture != null) return
        runCatching {
            val token = SessionToken(
                appContext,
                ComponentName(appContext, ShadePlaybackService::class.java)
            )
            controllerFuture = MediaController.Builder(appContext, token).buildAsync()
        }
    }

    private fun startPositionTicker() {
        positionJob?.cancel()
        positionJob = scope.launch {
            var eofStallKey: String? = null
            var eofLastPosMs = -1L
            var eofStallStartElapsedMs = 0L
            var eofHandledKey: String? = null

            while (isActive) {
                val current = _state.value
                val player = activePlayer
                if (current.currentTrack != null &&
                    (player.isPlaying || player.playbackState == Player.STATE_READY)
                ) {
                    val pos = player.currentPosition.coerceAtLeast(0L)
                    if (_positionMs.value != pos) {
                        _positionMs.value = pos
                    }
                    val dur = player.duration.takeIf { it > 0 && it != C.TIME_UNSET }
                        ?: current.currentTrack.durationMs
                    if (dur > 0L && current.durationMs != dur) {
                        _state.update { it.copy(durationMs = dur) }
                    }

                    // Skip non-music intros, sponsor ads, or promo segments seamlessly
                    maybeSkipPromoSegment(pos, dur)

                    // Check if it's time to merge the last few seconds into the preloaded next track
                    maybeTriggerAutoCrossfade(pos, dur)

                    // Self-heal if AudioTrack drain hangs at EOF in STATE_READY (e.g. WSA / emulator / HAL quirk)
                    // where ExoPlayer never transitions to STATE_ENDED and stays at duration with isPlaying == true.
                    val trackKey = "${current.currentTrack.id}_${activeDeck}_${current.currentIndex}"
                    val nearEof = player.isPlaying &&
                        !isCrossfading &&
                        !isPauseFading &&
                        !current.isResolving &&
                        dur >= 5_000L &&
                        (dur - pos) <= EOF_STALL_WINDOW_MS
                    if (nearEof) {
                        if (eofStallKey != trackKey || pos > eofLastPosMs + 50L) {
                            eofStallKey = trackKey
                            eofLastPosMs = pos
                            eofStallStartElapsedMs = android.os.SystemClock.elapsedRealtime()
                        } else if (eofHandledKey != trackKey &&
                            (android.os.SystemClock.elapsedRealtime() - eofStallStartElapsedMs) >= EOF_STALL_TIMEOUT_MS
                        ) {
                            eofHandledKey = trackKey
                            eofStallKey = null
                            eofLastPosMs = -1L
                            eofStallStartElapsedMs = 0L
                            handleTrackEnded()
                            delay(250L)
                            continue
                        }
                    } else {
                        eofStallKey = null
                        eofLastPosMs = -1L
                        eofStallStartElapsedMs = 0L
                        if (eofHandledKey == trackKey && dur > 0L && pos < dur - 2_000L) {
                            eofHandledKey = null
                        }
                    }

                    // Periodically save playback state so closing/swiping away the app remembers the last track
                    if (player.isPlaying) {
                        persistLastPlaybackAsync(force = false)
                    }
                } else if (current.currentTrack != null &&
                    !isCrossfading &&
                    !isPauseFading &&
                    !current.isResolving &&
                    player.playbackState == Player.STATE_ENDED &&
                    (current.isPlaying || player.playWhenReady)
                ) {
                    eofStallKey = null
                    eofLastPosMs = -1L
                    eofStallStartElapsedMs = 0L
                    // Self-heal if STATE_ENDED fired during a crossfade or emulator audio drain quirk
                    handleTrackEnded()
                } else {
                    eofStallKey = null
                    eofLastPosMs = -1L
                    eofStallStartElapsedMs = 0L
                }
                delay(250L)
            }
        }
    }

    private fun maybeSkipPromoSegment(positionMs: Long, durationMs: Long) {
        if (!skipSponsorSegmentsEnabled || isCrossfading || isPauseFading) return
        if (smartSleepFinishingLastSong) return
        if (!activePlayer.isPlaying) return
        val segments = activeSkipSegments
        if (segments.isEmpty()) return

        for (seg in segments) {
            if (seg.startMs in skippedSegmentStarts) continue
            if (positionMs in (seg.startMs - 200L).coerceAtLeast(0L)..(seg.endMs - 600L)) {
                skippedSegmentStarts.add(seg.startMs)
                if (seg.category == "outro" &&
                    durationMs > 0L &&
                    seg.endMs >= durationMs - 2_000L &&
                    hasNextInQueue()
                ) {
                    skipNext()
                } else {
                    val targetPos = if (durationMs > 0L) seg.endMs.coerceAtMost(durationMs - 400L) else seg.endMs
                    activePlayer.seekTo(targetPos.coerceAtLeast(0L))
                    _positionMs.value = targetPos.coerceAtLeast(0L)
                }
                return
            }
        }
    }

    private fun loadSkipSegmentsForActiveTrack(trackId: String, resolved: ResolvedAudioStream?) {
        sponsorBlockJob?.cancel()
        skippedSegmentStarts.clear()
        val preloaded = resolved?.skipSegments.orEmpty()
        activeSkipSegments = preloaded
        if (preloaded.isNotEmpty() || !skipSponsorSegmentsEnabled) return
        val videoId = resolved?.pipedVideoId.orEmpty()
        if (videoId.isBlank()) return

        sponsorBlockJob = scope.launch {
            val fetched = runCatching { streamRouter.fetchSkipSegments(videoId) }.getOrDefault(emptyList())
            if (isActive && activeTrackId == trackId && fetched.isNotEmpty()) {
                activeSkipSegments = fetched
            }
        }
    }

    private fun maybeTriggerAutoCrossfade(positionMs: Long, durationMs: Long) {
        if (isCrossfading || isPauseFading) return
        if (!activePlayer.isPlaying) return
        if (_state.value.repeatMode == RepeatMode.ONE) return
        if (durationMs < MIN_TRACK_DURATION_FOR_CROSSFADE_MS) return

        val remainingMs = durationMs - positionMs
        if (remainingMs !in 450L..CROSSFADE_DURATION_MS) return

        // Smart Sleep transition edge case: if timer is finishing or will expire during
        // this transition, do NOT start the crossfade — treat the current song as the last one.
        if (SmartSleepRules.shouldBlockTransition(
                timerActive = _state.value.smartSleepActive,
                finishingLastSong = smartSleepFinishingLastSong,
                remainingMs = smartSleepRemainingMs(),
                transitionDurationMs = remainingMs
            )
        ) {
            enterSmartSleepLastSong()
            return
        }

        val preload = standbyPreload ?: return
        if (preload.deckIndex != standbyDeckIndex) return
        // Never crossfade into a stale/expired preloaded stream URL
        if (System.currentTimeMillis() - preload.preparedAtMs > PREFETCH_TTL_MS) {
            clearStandbyPreloadIfIdle()
            return
        }
        val expectedNextIdx = peekNextQueueIndex() ?: return
        val expectedNextTrack = _state.value.queue.getOrNull(expectedNextIdx) ?: return
        if (preload.queueIndex != expectedNextIdx || preload.track.id != expectedNextTrack.id) return

        // Ensure the preloaded next track is decoded and poised in STATE_READY
        if (standbyPlayer.playbackState != Player.STATE_READY) return

        val fadeDuration = remainingMs.coerceIn(1_200L, CROSSFADE_DURATION_MS)
        beginCrossfadeToStandby(preload, fadeDuration)
    }

    /**
     * Merges the outgoing track's tail with the preloaded incoming track's intro using
     * an equal-power (cos/sin) crossfade so perceived volume remains silky smooth.
     */
    private fun beginCrossfadeToStandby(
        preload: StandbyPreload,
        crossfadeDurationMs: Long
    ) {
        fadeJob?.cancel()
        crossfadeJob?.cancel()
        preloadJob?.cancel()
        bufferingWatchdogJob?.cancel()
        isPauseFading = false
        isCrossfading = true

        val outgoingDeck = activeDeck
        val outgoingPlayer = playerForDeck(outgoingDeck)
        val incomingDeck = preload.deckIndex
        val incomingPlayer = playerForDeck(incomingDeck)
        val startOutVol = outgoingPlayer.volume.coerceAtLeast(0.05f)

        // Promote incoming deck to active immediately so UI, lyrics, and lock screen show the new song
        activeDeck = incomingDeck
        standbyPreload = null
        plannedShuffleNextIndex = null
        activeTrackId = preload.track.id
        activeProviderId = preload.resolved?.providerId
        activePipedVideoId = preload.resolved?.pipedVideoId.orEmpty()
        activeTrackUserInitiated = false
        failedProvidersForTrack.clear()
        failedPipedVideoIdsForTrack.clear()
        loadSkipSegmentsForActiveTrack(preload.track.id, preload.resolved)

        val updatedTrack = preload.track
        _positionMs.value = 0L
        activeCacheKey = preload.resolved?.takeUnless { it.providerId == PROVIDER_OFFLINE_FILE }?.let { r ->
            buildCacheKey(updatedTrack.id, r.providerId, r.providerTrackId.ifBlank { r.pipedVideoId })
        }
        queueManager.jumpTo(preload.queueIndex)
        _state.update { current ->
            val updatedQueue = current.queue.mapIndexed { idx, item ->
                if (idx == preload.queueIndex && item.id == updatedTrack.id) updatedTrack else item
            }
            current.copy(
                queue = updatedQueue,
                currentIndex = preload.queueIndex,
                currentTrack = updatedTrack,
                durationMs = updatedTrack.durationMs,
                activeSourceLabel = preload.resolved?.providerLabel
                    ?: if (updatedTrack.source == TrackSource.LOCAL_FILE) "Local" else current.activeSourceLabel,
                isPlaying = true,
                isResolving = false,
                isBuffering = false,
                errorMessage = null
            )
        }

        // Notify MediaSessionService to point lock-screen & notification controls at the newly active deck
        onActiveSessionPlayerChanged?.invoke(mediaSessionPlayer)
        onTrackStartedListener?.invoke(updatedTrack)
        stepSyncManager.onCurrentTrackChanged(updatedTrack)
        attachLiveBpmTapIfNeeded(activeDeck, updatedTrack)
        syncLoudnessLookAhead()
        persistLastPlaybackAsync(force = true)

        requestAudioFocus()
        incomingPlayer.playbackParameters = PlaybackParameters(effectivePlaybackSpeed(), 1.0f)
        incomingPlayer.volume = 0f
        incomingPlayer.play()

        crossfadeJob = scope.launch {
            val steps = max(1, (crossfadeDurationMs / FADE_STEP_MS).toInt())
            for (step in 1..steps) {
                if (!isActive) return@launch
                val p = step.toFloat() / steps.toFloat()
                val target = effectiveTargetVolume()
                // Equal-power crossfade: cos^2 + sin^2 = 1.0 -> constant perceived loudness
                val outCurve = cos(p * PI / 2.0).toFloat().coerceIn(0f, 1f)
                val inCurve = sin(p * PI / 2.0).toFloat().coerceIn(0f, 1f)

                outgoingPlayer.volume = (startOutVol * outCurve).coerceIn(0f, 1f)
                incomingPlayer.volume = (target * inCurve).coerceIn(0f, 1f)
                delay(FADE_STEP_MS)
            }

            outgoingPlayer.volume = 0f
            outgoingPlayer.stop()
            outgoingPlayer.clearMediaItems()

            incomingPlayer.volume = effectiveTargetVolume()
            isCrossfading = false

            // Verify incoming deck didn't stall or end during the crossfade window
            when (incomingPlayer.playbackState) {
                Player.STATE_ENDED -> {
                    handleTrackEnded()
                }
                Player.STATE_BUFFERING -> {
                    if (incomingPlayer.playWhenReady) {
                        startBufferingWatchdog(activeDeck, incomingPlayer)
                    }
                }
                Player.STATE_READY -> {
                    if (incomingPlayer.playWhenReady && !incomingPlayer.isPlaying) {
                        incomingPlayer.play()
                    }
                    // Immediately queue up preloading for the track after this one
                    scheduleNextTrackPreload()
                }
                else -> {
                    scheduleNextTrackPreload()
                }
            }
        }
    }

    /**
     * Atomically updates the software 5-band parametric EQ on both ExoPlayer decks.
     * No HAL effects, no player recreation, zero audio-thread locks or allocations.
     */
    @OptIn(UnstableApi::class)
    fun applyEqualizer(enabled: Boolean, gainsMb: List<Int>, extraBassPercent: Int = 0) {
        eqProcessorA.updateSettingsMb(enabled, gainsMb, extraBassPercent)
        eqProcessorB.updateSettingsMb(enabled, gainsMb, extraBassPercent)
    }

    /**
     * Strips any stream URL from catalog tracks before placing them in the queue so
     * expiring stream URLs are never stored in the queue.
     */
    private fun sanitizeForQueue(track: Track): Track {
        return if (track.source == TrackSource.MUSIC_CATALOG && track.audioUrl.isNotEmpty()) {
            track.copy(audioUrl = "")
        } else {
            track
        }
    }

    fun playQueue(
        tracks: List<Track>,
        startIndex: Int = 0,
        userInitiated: Boolean = true,
        sourceLabel: String = ""
    ) {
        if (userInitiated && smartSleepFinishingLastSong) {
            clearSmartSleep(restoreNormalPlayback = false)
        }
        if (tracks.isEmpty()) return
        val requestedTrack = tracks.getOrNull(startIndex)
        if (userInitiated && requestedTrack != null) {
            // User explicitly clicked this song — never skip it because of an earlier failure;
            // clear cached misses and try hard to load it.
            _unplayableTrackIds.update { it - requestedTrack.id }
            prefetchedStreams.remove(requestedTrack.id)
        }
        val blocked = _unplayableTrackIds.value
        val playableTracks = tracks.filter { t ->
            ShortSongFilter.isAllowed(t, hideShortSongsEnabled, minSongDurationMs) &&
                ((userInitiated && t.id == requestedTrack?.id) || t.id !in blocked)
        }
        if (playableTracks.isEmpty()) {
            if (hideShortSongsEnabled && tracks.any { !ShortSongFilter.isAllowed(it, true, minSongDurationMs) }) {
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        statusMessage = ShortSongFilter.noValidTracksMessage(minSongDurationMs)
                    )
                }
            }
            return
        }
        val sanitized = playableTracks.map(::sanitizeForQueue)
        val requestedId = requestedTrack?.id
        val safeIndex = requestedId?.let { id -> sanitized.indexOfFirst { it.id == id } }
            ?.takeIf { it >= 0 }
            ?: startIndex.coerceIn(0, sanitized.lastIndex)

        val qState = queueManager.setContextQueue(
            tracks = sanitized,
            startIndex = safeIndex,
            sourceLabel = sourceLabel,
            keepShuffleAndRepeat = true
        )
        val track = qState.currentTrack ?: return
        pendingRestoreTrackId = null
        pendingRestorePositionMs = 0L
        activeTrackUserInitiated = userInitiated
        consecutiveUnplayableSkips = 0
        consecutivePreloadFailures = 0
        plannedShuffleNextIndex = null
        clearStandbyPreloadIfIdle()
        _positionMs.value = 0L
        _state.update {
            it.copy(
                queue = qState.tracks,
                currentIndex = qState.currentIndex,
                currentTrack = track,
                durationMs = track.durationMs,
                shuffleEnabled = qState.shuffleEnabled,
                repeatMode = qState.repeatMode,
                isBuffering = true,
                statusMessage = null,
                errorMessage = null
            )
        }
        prepareAndPlayTrack(track, resetFailedProviders = true)
        if (userInitiated && !isApplyingRemoteSync) {
            wasLocallyInterrupted = false
            listenTogetherBridge?.onUserSelectTrack(track, 0L, isPlaying = true)
        }
    }

    fun playSingle(track: Track) {
        playQueue(listOf(track), 0, userInitiated = true)
    }

    /**
     * Plays [seedTrack] from Search immediately with ONLY that song (plus any previously
     * user-queued PLAY_NEXT / USER_QUEUE tracks preserved right after it), clearing all old
     * auto-suggested / context tracks from prior sessions.
     */
    fun playSearchSeedPreservingManualQueue(
        seedTrack: Track,
        sourceLabel: String = "Search Radio"
    ) {
        if (smartSleepFinishingLastSong) {
            clearSmartSleep(restoreNormalPlayback = false)
        }
        _unplayableTrackIds.update { it - seedTrack.id }
        prefetchedStreams.remove(seedTrack.id)

        val cleanSeed = sanitizeForQueue(seedTrack)
        val qState = queueManager.setSearchSeedPreservingManualQueue(cleanSeed, sourceLabel = sourceLabel)
        plannedShuffleNextIndex = null
        clearStandbyPreloadIfIdle()
        _positionMs.value = 0L
        _state.update {
            it.copy(
                queue = qState.tracks,
                currentIndex = qState.currentIndex,
                currentTrack = cleanSeed,
                durationMs = cleanSeed.durationMs,
                shuffleEnabled = qState.shuffleEnabled,
                repeatMode = qState.repeatMode,
                isBuffering = true,
                statusMessage = null,
                errorMessage = null
            )
        }
        prepareAndPlayTrack(cleanSeed, resetFailedProviders = true)
        if (!isApplyingRemoteSync) {
            wasLocallyInterrupted = false
            listenTogetherBridge?.onUserSelectTrack(cleanSeed, 0L, isPlaying = true)
        }
    }

    /**
     * Appends auto-suggested / similar tracks for [anchorTrackId] to the tail of the queue
     * without disturbing any user-added PLAY_NEXT / USER_QUEUE tracks.
     */
    fun replaceUpcomingQueue(
        anchorTrackId: String,
        upcomingTracks: List<Track>,
        dislikedTrackIds: Set<String> = emptySet(),
        blockedArtistNames: Set<String> = emptySet(),
        offlineOnly: Boolean = false,
        availableOfflineTrackIds: Set<String> = emptySet()
    ) {
        val qBefore = queueManager.currentState()
        val activeTrack = qBefore.currentTrack ?: return
        if (activeTrack.id != anchorTrackId) return

        val blocked = _unplayableTrackIds.value
        val candidates = upcomingTracks
            .filter { it.id !in blocked && ShortSongFilter.isAllowed(it, hideShortSongsEnabled, minSongDurationMs) }
            .distinctBy { it.id }
            .map(::sanitizeForQueue)
        if (candidates.isEmpty()) return

        val oldNextId = qBefore.items.getOrNull(qBefore.currentIndex + 1)?.track?.id
        val qAfter = queueManager.appendAutoSuggested(
            candidates = candidates,
            dislikedTrackIds = dislikedTrackIds,
            blockedArtistNames = blockedArtistNames,
            offlineOnly = offlineOnly,
            availableOfflineTrackIds = availableOfflineTrackIds
        )
        if (qAfter == qBefore) return

        val newNextId = qAfter.items.getOrNull(qAfter.currentIndex + 1)?.track?.id
        plannedShuffleNextIndex = null
        _state.update { it.copy(queue = qAfter.tracks, currentIndex = qAfter.currentIndex) }
        persistQueueDebounced()

        if (!isCrossfading) {
            if (oldNextId != newNextId || standbyPreload?.track?.id != newNextId) {
                clearStandbyPreloadIfIdle()
                scheduleNextTrackPreload()
            }
        }
        syncLoudnessLookAhead()
    }

    /**
     * Replaces ONLY the upcoming tracks after the currently playing song for "Arrive on the Last Note"
     * re-planning. Never interrupts or cuts the currently playing track.
     */
    fun replaceUpcomingForArrive(upcomingTracks: List<Track>) {
        val qBefore = queueManager.currentState()
        if (qBefore.currentIndex !in qBefore.items.indices) return
        val oldNextId = qBefore.items.getOrNull(qBefore.currentIndex + 1)?.track?.id
        val clean = upcomingTracks
            .filter { it.id !in _unplayableTrackIds.value }
            .distinctBy { it.id }
            .map(::sanitizeForQueue)
        val qAfter = queueManager.replaceUpcomingPreservingCurrent(clean)
        if (qAfter == qBefore) return

        val newNextId = qAfter.items.getOrNull(qAfter.currentIndex + 1)?.track?.id
        plannedShuffleNextIndex = null
        _state.update { it.copy(queue = qAfter.tracks, currentIndex = qAfter.currentIndex) }
        persistQueueDebounced()
        if (!isCrossfading && (oldNextId != newNextId || standbyPreload?.track?.id != newNextId)) {
            clearStandbyPreloadIfIdle()
            scheduleNextTrackPreload()
        }
        syncLoudnessLookAhead()
    }

    /**
     * Gently fades out the currently playing song and pauses (used when the final song in
     * "Arrive on the Last Note" reaches the target arrival time).
     */
    fun fadeOutAndPause(durationMs: Long = 3_500L) {
        if (_state.value.isPlaying || activePlayer.isPlaying) {
            pauseWithFade(durationMs = durationMs.coerceIn(500L, 6_000L))
            persistLastPlaybackAsync(force = true)
        }
    }

    /**
     * Appends additional auto-suggested tracks to the end of the queue and starts parallel
     * preloading if the standby deck doesn't already have a next track ready.
     */
    fun appendUpcomingTracks(
        tracks: List<Track>,
        dislikedTrackIds: Set<String> = emptySet(),
        blockedArtistNames: Set<String> = emptySet(),
        offlineOnly: Boolean = false,
        availableOfflineTrackIds: Set<String> = emptySet()
    ) {
        if (_state.value.currentTrack == null) return
        val blocked = _unplayableTrackIds.value
        val candidates = tracks
            .filter { it.id !in blocked && ShortSongFilter.isAllowed(it, hideShortSongsEnabled, minSongDurationMs) }
            .distinctBy { it.id }
            .map(::sanitizeForQueue)
        if (candidates.isEmpty()) return

        val qBefore = queueManager.currentState()
        val qAfter = queueManager.appendAutoSuggested(
            candidates = candidates,
            dislikedTrackIds = dislikedTrackIds,
            blockedArtistNames = blockedArtistNames,
            offlineOnly = offlineOnly,
            availableOfflineTrackIds = availableOfflineTrackIds
        )
        if (qAfter == qBefore) return

        _state.update { it.copy(queue = qAfter.tracks, currentIndex = qAfter.currentIndex) }
        persistQueueDebounced()
        if (!isCrossfading && standbyPreload == null) {
            scheduleNextTrackPreload()
        }
        syncLoudnessLookAhead()
    }

    fun addToQueue(track: Track) = addTracksToQueue(listOf(track))

    fun addTracksToQueue(tracks: List<Track>) {
        val cleanList = tracks
            .filter { it.id !in _unplayableTrackIds.value && ShortSongFilter.isAllowed(it, hideShortSongsEnabled, minSongDurationMs) }
            .map(::sanitizeForQueue)
        if (cleanList.isEmpty()) return
        if (_state.value.currentTrack == null) {
            playQueue(cleanList, startIndex = 0, userInitiated = true)
            return
        }
        val oldNextId = queueManager.currentState().let { q -> q.items.getOrNull(q.currentIndex + 1)?.track?.id }
        val qAfter = queueManager.addToQueue(cleanList)
        val newNextId = qAfter.items.getOrNull(qAfter.currentIndex + 1)?.track?.id
        _state.update { it.copy(queue = qAfter.tracks, currentIndex = qAfter.currentIndex) }
        persistQueueDebounced()
        if (!isCrossfading && (oldNextId != newNextId || standbyPreload == null)) {
            clearStandbyPreloadIfIdle()
            scheduleNextTrackPreload()
        }
        syncLoudnessLookAhead()
    }

    fun playNextInQueue(track: Track) = playNextTracks(listOf(track))

    fun playNextTracks(tracks: List<Track>) {
        val cleanList = tracks
            .filter { it.id !in _unplayableTrackIds.value && ShortSongFilter.isAllowed(it, hideShortSongsEnabled, minSongDurationMs) }
            .map(::sanitizeForQueue)
        if (cleanList.isEmpty()) return
        if (_state.value.currentTrack == null) {
            playQueue(cleanList, startIndex = 0, userInitiated = true)
            return
        }
        val qAfter = queueManager.playNext(cleanList)
        plannedShuffleNextIndex = null
        clearStandbyPreloadIfIdle()
        _state.update { it.copy(queue = qAfter.tracks, currentIndex = qAfter.currentIndex) }
        persistQueueDebounced()
        scheduleNextTrackPreload()
        syncLoudnessLookAhead()
    }

    fun reorderQueueItem(fromIndex: Int, toIndex: Int) {
        val qBefore = queueManager.currentState()
        val oldNextId = qBefore.items.getOrNull(qBefore.currentIndex + 1)?.track?.id
        val qAfter = queueManager.reorder(fromIndex, toIndex)
        if (qAfter == qBefore) return
        val newNextId = qAfter.items.getOrNull(qAfter.currentIndex + 1)?.track?.id
        plannedShuffleNextIndex = null
        _state.update { it.copy(queue = qAfter.tracks, currentIndex = qAfter.currentIndex) }
        persistQueueDebounced()
        if (!isCrossfading && oldNextId != newNextId) {
            clearStandbyPreloadIfIdle()
            scheduleNextTrackPreload()
        }
        syncLoudnessLookAhead()
    }

    fun removeFromQueue(index: Int): QueueRemovalUndo? {
        val (qAfter, removedActive) = queueManager.removeAt(index)
        val undo = queueManager.peekUndo()
        applyQueueRemovalResult(qAfter, removedActive)
        return undo
    }

    fun removeQueueItemsByIds(queueItemIds: Set<String>): QueueRemovalUndo? {
        val (qAfter, removedActive) = queueManager.removeByIds(queueItemIds)
        val undo = queueManager.peekUndo()
        applyQueueRemovalResult(qAfter, removedActive)
        return undo
    }

    fun moveQueueItemsToTop(queueItemIds: Set<String>) {
        val qBefore = queueManager.currentState()
        val qAfter = queueManager.moveToTop(queueItemIds)
        if (qAfter == qBefore) return
        plannedShuffleNextIndex = null
        clearStandbyPreloadIfIdle()
        _state.update { it.copy(queue = qAfter.tracks, currentIndex = qAfter.currentIndex) }
        persistQueueDebounced()
        scheduleNextTrackPreload()
        syncLoudnessLookAhead()
    }

    fun undoLastQueueRemoval(): Boolean {
        val prevActiveId = queueManager.currentState().currentItem?.queueItemId
        val restored = queueManager.undoLastRemoval() ?: return false
        plannedShuffleNextIndex = null
        clearStandbyPreloadIfIdle()
        _state.update {
            it.copy(
                queue = restored.tracks,
                currentIndex = restored.currentIndex,
                currentTrack = restored.currentTrack,
                shuffleEnabled = restored.shuffleEnabled,
                repeatMode = restored.repeatMode
            )
        }
        persistQueueDebounced()
        if (restored.currentItem?.queueItemId != prevActiveId && restored.currentTrack != null) {
            prepareAndPlayTrack(restored.currentTrack!!, resetFailedProviders = true)
        } else {
            scheduleNextTrackPreload()
        }
        syncLoudnessLookAhead()
        return true
    }

    fun clearQueueKeepingCurrent(): QueueRemovalUndo? {
        val qAfter = queueManager.clearQueueKeepingCurrent()
        val undo = queueManager.peekUndo()
        plannedShuffleNextIndex = null
        clearStandbyPreloadIfIdle()
        _state.update { it.copy(queue = qAfter.tracks, currentIndex = qAfter.currentIndex) }
        persistQueueDebounced()
        syncLoudnessLookAhead()
        return undo
    }

    fun clearUpcomingQueue(): QueueRemovalUndo? {
        val qAfter = queueManager.clearUpcoming()
        val undo = queueManager.peekUndo()
        plannedShuffleNextIndex = null
        clearStandbyPreloadIfIdle()
        _state.update { it.copy(queue = qAfter.tracks, currentIndex = qAfter.currentIndex) }
        persistQueueDebounced()
        syncLoudnessLookAhead()
        return undo
    }

    private fun applyQueueRemovalResult(qAfter: QueueState, removedActive: Boolean) {
        plannedShuffleNextIndex = null
        clearStandbyPreloadIfIdle()
        if (qAfter.items.isEmpty()) {
            resolveJob?.cancel()
            playerA.stop(); playerA.clearMediaItems()
            playerB.stop(); playerB.clearMediaItems()
            abandonAudioFocus()
            _positionMs.value = 0L
            _state.update {
                it.copy(
                    queue = emptyList(),
                    currentIndex = -1,
                    currentTrack = null,
                    isPlaying = false,
                    isBuffering = false,
                    isResolving = false
                )
            }
            persistQueueDebounced()
            return
        }

        _state.update {
            it.copy(
                queue = qAfter.tracks,
                currentIndex = qAfter.currentIndex,
                currentTrack = qAfter.currentTrack ?: it.currentTrack
            )
        }
        persistQueueDebounced()

        if (removedActive) {
            val nextPlayable = qAfter.currentItem?.takeUnless { it.isUnavailable }?.track
                ?: queueManager.peekNextPlayableIndex(userInitiated = true)?.let { idx ->
                    queueManager.jumpTo(idx).currentTrack
                }
            if (nextPlayable != null) {
                _positionMs.value = 0L
                prepareAndPlayTrack(nextPlayable, resetFailedProviders = true)
            } else {
                playerA.stop(); playerB.stop()
                abandonAudioFocus()
                _state.update { it.copy(isPlaying = false, isBuffering = false, isResolving = false) }
            }
        } else {
            scheduleNextTrackPreload()
        }
        syncLoudnessLookAhead()
    }

    fun jumpToQueueIndex(
        index: Int,
        allowCrossfade: Boolean = true,
        userInitiated: Boolean = false
    ) {
        if (userInitiated && smartSleepFinishingLastSong) {
            clearSmartSleep(restoreNormalPlayback = false)
        }
        val qCurrent = queueManager.currentState()
        if (index !in qCurrent.items.indices) return

        // If the target track is already decoded and ready on standbyPlayer, crossfade straight into it!
        val targetTrack = qCurrent.items[index].track
        val preload = standbyPreload
        if (allowCrossfade &&
            !isCrossfading &&
            activePlayer.isPlaying &&
            preload != null &&
            preload.queueIndex == index &&
            preload.track.id == targetTrack.id &&
            preload.deckIndex == standbyDeckIndex &&
            standbyPlayer.playbackState == Player.STATE_READY
        ) {
            beginCrossfadeToStandby(preload, MANUAL_SKIP_CROSSFADE_MS)
            if (userInitiated && !isApplyingRemoteSync) {
                wasLocallyInterrupted = false
                listenTogetherBridge?.onUserSelectTrack(targetTrack, 0L, isPlaying = true)
            }
            return
        }

        val qNext = queueManager.jumpTo(index)
        val track = qNext.currentTrack ?: return
        pendingRestoreTrackId = null
        pendingRestorePositionMs = 0L
        if (userInitiated) {
            _unplayableTrackIds.update { it - track.id }
            queueManager.markTrackUnavailable(track.id, unavailable = false)
        }
        activeTrackUserInitiated = userInitiated
        plannedShuffleNextIndex = null
        clearStandbyPreloadIfIdle()
        _positionMs.value = 0L
        _state.update {
            it.copy(
                queue = qNext.tracks,
                currentIndex = qNext.currentIndex,
                currentTrack = track,
                durationMs = track.durationMs,
                isBuffering = true,
                errorMessage = null
            )
        }
        persistQueueDebounced()
        prepareAndPlayTrack(track, resetFailedProviders = true)
        if (userInitiated && !isApplyingRemoteSync) {
            wasLocallyInterrupted = false
            listenTogetherBridge?.onUserSelectTrack(track, 0L, isPlaying = true)
        }
    }

    private fun clearStandbyPreloadIfIdle() {
        preloadJob?.cancel()
        if (!isCrossfading) {
            standbyPreload = null
            standbyPlayer.stop()
            standbyPlayer.clearMediaItems()
        }
    }

    private fun peekNextQueueIndex(): Int? {
        val next = queueManager.peekNextPlayableIndex(userInitiated = false)
        return if (next != null && next != queueManager.currentState().currentIndex) next else null
    }

    private fun consumeFreshPrefetchedStream(trackId: String): ResolvedAudioStream? {
        val cached = prefetchedStreams.remove(trackId) ?: return null
        val ageMs = System.currentTimeMillis() - cached.resolvedAtMs
        return if (ageMs in 0..PREFETCH_TTL_MS && cached.providerId !in failedProvidersForTrack) {
            cached
        } else {
            null
        }
    }

    /**
     * Immediately resolves, verifies, and pre-caches audio bytes for the next 4 upcoming songs
     * in the queue (and pre-buffers Track N+1 onto standbyPlayer) IN PARALLEL with the active song.
     * Any song that cannot be resolved or downloaded is silently removed from the queue and UI,
     * and the next song in line takes its place automatically.
     */
    private fun scheduleNextTrackPreload() {
        if (isCrossfading || dataSaverEnabled) return
        if (SmartSleepRules.shouldBlockTransition(
                timerActive = _state.value.smartSleepActive,
                finishingLastSong = smartSleepFinishingLastSong,
                remainingMs = smartSleepRemainingMs(),
                transitionDurationMs = CROSSFADE_DURATION_MS
            )
        ) {
            return
        }
        val nextIndex = peekNextQueueIndex() ?: return
        val nextTrack = _state.value.queue.getOrNull(nextIndex) ?: return
        if (nextTrack.id in _unplayableTrackIds.value) {
            handleUnplayableTrack(nextTrack, wasActiveTrack = false)
            return
        }

        val existingPreload = standbyPreload
        val standbyAlreadyReady = existingPreload != null &&
            existingPreload.queueIndex == nextIndex &&
            existingPreload.track.id == nextTrack.id &&
            existingPreload.deckIndex == standbyDeckIndex &&
            (System.currentTimeMillis() - existingPreload.preparedAtMs) < PREFETCH_TTL_MS

        if (!standbyAlreadyReady) {
            preloadJob?.cancel()
            preloadJob = scope.launch {
                if (!isActive || isCrossfading) return@launch

                var resolved: ResolvedAudioStream? = null
                if (nextTrack.source == TrackSource.MUSIC_CATALOG) {
                    resolved = findOfflinePlaybackData(nextTrack)?.resolved
                        ?: resolveAndPrecacheTrack(nextTrack, PRECACHE_NEXT_BYTES)
                    if (!isActive || isCrossfading) return@launch
                    if (resolved == null) {
                        handleUnplayableTrack(nextTrack, wasActiveTrack = false)
                        return@launch
                    }
                } else if (nextTrack.audioUrl.isBlank()) {
                    handleUnplayableTrack(nextTrack, wasActiveTrack = false)
                    return@launch
                }

                // Wait only if the standby deck is finishing a 100ms track-switch fade-out
                outgoingFadeOutJob?.join()

                if (!isActive || isCrossfading) return@launch
                val freshIndex = peekNextQueueIndex() ?: return@launch
                val freshNextTrack = _state.value.queue.getOrNull(freshIndex) ?: return@launch
                if (freshNextTrack.id != nextTrack.id) return@launch

                prepareTrackOnStandbyDeck(freshIndex, freshNextTrack, resolved)
            }
        }

        // Also pre-resolve and pre-cache songs +2, +3, +4 in the queue beforehand so there is
        // zero mid-song buffering and dead songs are weeded out long before you reach them.
        launchUpcomingQueuePrecache()
    }

    private fun launchUpcomingQueuePrecache() {
        queuePrecacheJob?.cancel()
        queuePrecacheJob = scope.launch(Dispatchers.IO) {
            // Brief yield so Track N and Track N+1 grab initial bandwidth first
            delay(600L)
            var verifiedAhead = 0
            val inspectedIds = mutableSetOf<String>()

            while (isActive && verifiedAhead < PRELOAD_LOOKAHEAD_COUNT) {
                val snapshot = _state.value
                val baseIdx = snapshot.currentIndex
                val q = snapshot.queue
                if (baseIdx !in q.indices || q.size <= 1) break

                // Collect upcoming candidates (offsets 1..PRELOAD_LOOKAHEAD_COUNT+3) not yet inspected
                val nextCandidate = (1..minOf(q.size - 1, PRELOAD_LOOKAHEAD_COUNT + 4))
                    .mapNotNull { offset ->
                        val idx = if (baseIdx + offset < q.size) {
                            baseIdx + offset
                        } else if (snapshot.repeatMode == RepeatMode.ALL) {
                            (baseIdx + offset) % q.size
                        } else {
                            -1
                        }
                        if (idx in q.indices && idx != baseIdx) q[idx] else null
                    }
                    .firstOrNull { it.id !in inspectedIds && it.id !in _unplayableTrackIds.value }
                    ?: break

                inspectedIds.add(nextCandidate.id)

                if (nextCandidate.source != TrackSource.MUSIC_CATALOG) {
                    if (nextCandidate.audioUrl.isBlank()) {
                        withContext(Dispatchers.Main.immediate) {
                            handleUnplayableTrack(nextCandidate, wasActiveTrack = false)
                        }
                    } else {
                        verifiedAhead++
                    }
                    continue
                }

                if (findOfflinePlaybackData(nextCandidate) != null) {
                    verifiedAhead++
                    continue
                }

                // Track N+1 gets handled by preloadJob with 4.5MB; +2..+4 get 2.5MB (~60s+ AAC)
                val nextIdxNow = peekNextQueueIndex()
                val isImmediateNext = nextIdxNow != null && q.getOrNull(nextIdxNow)?.id == nextCandidate.id
                val targetBytes = if (isImmediateNext) PRECACHE_NEXT_BYTES else PRECACHE_LOOKAHEAD_BYTES

                val resolved = resolveAndPrecacheTrack(nextCandidate, targetBytes)
                if (!isActive) break
                if (resolved == null) {
                    withContext(Dispatchers.Main.immediate) {
                        handleUnplayableTrack(nextCandidate, wasActiveTrack = false)
                    }
                } else {
                    verifiedAhead++
                }
                delay(250L)
            }
        }
    }

    /**
     * Resolves a track across providers and pre-downloads up to [targetBytes] directly into
     * SimpleCache so playback is instant and never buffers mid-song. Automatically tries
     * fallback providers if a stream fails to download.
     */
    private suspend fun resolveAndPrecacheTrack(
        track: Track,
        targetBytes: Long
    ): ResolvedAudioStream? {
        val triedProviders = mutableSetOf<String>()

        // Fast path: reuse fresh prefetched stream if already cached to disk
        val existing = prefetchedStreams[track.id]?.takeIf {
            (System.currentTimeMillis() - it.resolvedAtMs) < PREFETCH_TTL_MS
        }
        if (existing != null) {
            val key = buildCacheKey(track.id, existing.providerId, existing.providerTrackId.ifBlank { existing.pipedVideoId })
            if (precachedKeys[key] == true) return existing
            if (precacheStreamToDisk(existing.streamUrl, existing.headers, key, targetBytes)) {
                precachedKeys[key] = true
                return existing
            }
            triedProviders.add(existing.providerId)
            prefetchedStreams.remove(track.id)
            evictCacheKeyAsync(key)
        }

        // Try up to 5 provider rounds until one both resolves AND streams real audio bytes
        repeat(5) {
            if (!streamRouter.hasRemainingProviders(triedProviders)) return null
            val resolved = runCatching {
                streamRouter.resolveNextStream(
                    track = track,
                    skipProviders = triedProviders.toSet(),
                    targetMaxBitrateKbps = effectiveMaxBitrateKbps(),
                    onTryingAnotherSource = {}
                )
            }.getOrNull() ?: return null

            val key = buildCacheKey(track.id, resolved.providerId, resolved.providerTrackId.ifBlank { resolved.pipedVideoId })
            val cachedOk = precacheStreamToDisk(resolved.streamUrl, resolved.headers, key, targetBytes)
            if (cachedOk) {
                pruneExpiredPrefetches()
                prefetchedStreams[track.id] = resolved
                precachedKeys[key] = true
                return resolved
            }

            triedProviders.add(resolved.providerId)
            evictCacheKeyAsync(key)
        }
        return null
    }

    @OptIn(UnstableApi::class)
    private suspend fun precacheStreamToDisk(
        url: String,
        headers: Map<String, String>,
        cacheKey: String,
        targetBytes: Long
    ): Boolean = withContext(Dispatchers.IO) {
        if (isHlsStreamUrl(url)) {
            return@withContext true
        }
        val cache = audioCache ?: return@withContext true
        if (cache.getCachedBytes(cacheKey, 0L, targetBytes) >= MIN_VERIFIED_CACHE_BYTES) {
            return@withContext true
        }

        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(6_000)
            .setReadTimeoutMs(8_000)
        applyHeadersToFactory(httpFactory, headers)

        val cacheDataSource = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(httpFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            .createDataSourceForDownloading()

        val dataSpec = DataSpec.Builder()
            .setUri(Uri.parse(url))
            .setKey(cacheKey)
            .build()

        val targetReached = AtomicBoolean(false)
        var writerRef: CacheWriter? = null
        val progressListener = CacheWriter.ProgressListener { _, bytesCached, _ ->
            if (!isActive) {
                writerRef?.cancel()
            } else if (bytesCached >= targetBytes) {
                targetReached.set(true)
                writerRef?.cancel()
            }
        }

        val writer = CacheWriter(cacheDataSource, dataSpec, ByteArray(64 * 1024), progressListener)
        writerRef = writer

        try {
            writer.cache()
            // Reached natural EOF (entire song cached!) — verify at least a minimal audio payload
            cache.getCachedBytes(cacheKey, 0L, targetBytes) >= MIN_VERIFIED_CACHE_BYTES
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            if (!isActive) {
                false
            } else {
                targetReached.get() ||
                    cache.getCachedBytes(cacheKey, 0L, targetBytes) >= MIN_VERIFIED_CACHE_BYTES
            }
        }
    }

    /**
     * Silently removes an unplayable song from the queue and notifies the UI so it disappears
     * everywhere, then immediately plays or preloads the next song with zero warnings.
     */
    private fun handleUnplayableTrack(badTrack: Track, wasActiveTrack: Boolean) {
        _unplayableTrackIds.update { it + badTrack.id }
        prefetchedStreams.remove(badTrack.id)
        onTrackUnplayableListener?.invoke(badTrack, wasActiveTrack)

        val qMarked = queueManager.markTrackUnavailable(badTrack.id, unavailable = true)
        plannedShuffleNextIndex = null
        persistQueueDebounced()

        if (!wasActiveTrack) {
            _state.update {
                it.copy(
                    queue = qMarked.tracks,
                    currentIndex = qMarked.currentIndex,
                    statusMessage = null,
                    errorMessage = null
                )
            }
            consecutivePreloadFailures++
            val remainingUpcoming = qMarked.upcomingItems.count { !it.isUnavailable }
            if (remainingUpcoming < PRELOAD_LOOKAHEAD_COUNT + 1) {
                qMarked.currentTrack?.let { active ->
                    onQueueLowListener?.invoke(active)
                }
            }
            if (consecutivePreloadFailures <= MAX_CONSECUTIVE_UNPLAYABLE_SKIPS && remainingUpcoming > 0) {
                scheduleNextTrackPreload()
            }
            return
        }

        // Active track failed: if this was a remote Listen Together track, notify the UI clearly
        if (pendingRemoteSyncTrackId == badTrack.id) {
            pendingRemoteSyncTrackId = null
            pendingRemoteSyncPositionProvider = null
            listenTogetherBridge?.onRemoteTrackUnavailable(badTrack)
            _state.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    isResolving = false,
                    errorMessage = "\"${badTrack.title}\" is unavailable on this device."
                )
            }
            return
        }

        // Active track failed: keep subtle unavailable state in queue and auto-advance to next playable song
        resolveJob?.cancel()
        consecutiveUnplayableSkips++

        val candidateIndex = queueManager.peekNextPlayableIndex(userInitiated = true)
        if (candidateIndex == null || consecutiveUnplayableSkips > MAX_CONSECUTIVE_UNPLAYABLE_SKIPS) {
            preloadJob?.cancel()
            standbyPreload = null
            playerA.volume = 0f
            playerA.stop()
            playerA.clearMediaItems()
            playerB.volume = 0f
            playerB.stop()
            playerB.clearMediaItems()
            _state.update {
                it.copy(
                    queue = qMarked.tracks,
                    currentIndex = qMarked.currentIndex,
                    currentTrack = qMarked.currentTrack,
                    isPlaying = false,
                    isBuffering = false,
                    isResolving = false,
                    statusMessage = null,
                    errorMessage = null
                )
            }
            return
        }

        val nextTrack = qMarked.items[candidateIndex].track

        // If the next track was already parallel-loaded and ready on standbyPlayer, promote it instantly!
        val readyPreload = standbyPreload
        if (readyPreload != null &&
            readyPreload.track.id == nextTrack.id &&
            readyPreload.deckIndex == standbyDeckIndex &&
            standbyPlayer.playbackState == Player.STATE_READY
        ) {
            _state.update {
                it.copy(
                    queue = qMarked.tracks,
                    currentIndex = candidateIndex,
                    statusMessage = null,
                    errorMessage = null
                )
            }
            beginCrossfadeToStandby(readyPreload.copy(queueIndex = candidateIndex), 120L)
            return
        }

        jumpToQueueIndex(candidateIndex, allowCrossfade = false, userInitiated = false)
    }

    @OptIn(UnstableApi::class)
    private fun prepareTrackOnStandbyDeck(
        queueIndex: Int,
        track: Track,
        resolved: ResolvedAudioStream?
    ) {
        if (isCrossfading) return
        val deckIdx = standbyDeckIndex
        val player = playerForDeck(deckIdx)
        val httpFactory = httpFactoryForDeck(deckIdx)

        val streamUrl: String
        val headers: Map<String, String>
        val cacheKey: String?
        val updatedTrack: Track

        if (track.source == TrackSource.LOCAL_FILE) {
            if (track.audioUrl.isBlank()) return
            streamUrl = track.audioUrl
            headers = emptyMap()
            cacheKey = null
            updatedTrack = track
        } else {
            val r = resolved ?: return
            streamUrl = r.streamUrl
            headers = r.headers
            cacheKey = if (r.providerId == PROVIDER_OFFLINE_FILE) {
                null
            } else {
                buildCacheKey(track.id, r.providerId, r.providerTrackId.ifBlank { r.pipedVideoId })
            }
            updatedTrack = track.copy(
                audioUrl = "",
                pipedVideoId = r.pipedVideoId.ifBlank { track.pipedVideoId },
                codecBadge = r.codecBadge,
                bitrateKbps = r.bitrateKbps,
                durationMs = if (r.durationMs > 0L) r.durationMs else track.durationMs
            )
        }

        applyHeadersToFactory(httpFactory, headers)
        applyLoudnessForDeck(deckIdx, updatedTrack, resolved?.loudnessDb, isInitialStart = true)

        val mediaItem = buildMediaItem(
            url = streamUrl,
            track = updatedTrack,
            artworkBytes = null,
            cacheKey = cacheKey
        )

        ensureValidAudioSessionId(player)
        player.stop()
        player.clearMediaItems()
        player.volume = 0f
        player.playWhenReady = false
        player.playbackParameters = PlaybackParameters(effectivePlaybackSpeed(), 1.0f)
        player.setMediaItem(mediaItem)
        player.prepare()

        standbyPreload = StandbyPreload(
            queueIndex = queueIndex,
            track = updatedTrack,
            resolved = resolved,
            deckIndex = deckIdx
        )
    }

    private fun pruneExpiredPrefetches() {
        val now = System.currentTimeMillis()
        prefetchedStreams.entries.removeIf { (_, value) ->
            (now - value.resolvedAtMs) > PREFETCH_TTL_MS
        }
        if (prefetchedStreams.size > MAX_PREFETCH_ENTRIES) {
            val oldestKey = prefetchedStreams.minByOrNull { it.value.resolvedAtMs }?.key
            if (oldestKey != null) {
                prefetchedStreams.remove(oldestKey)
            }
        }
    }

    private var outgoingFadeOutJob: Job? = null

    private fun fadeOutAndStopDeck(deckToFade: ExoPlayer, durationMs: Long = TRACK_SWITCH_FADE_MS) {
        outgoingFadeOutJob?.cancel()
        val startVol = deckToFade.volume
        if (!deckToFade.isPlaying || startVol <= 0.01f) {
            deckToFade.volume = 0f
            deckToFade.stop()
            deckToFade.clearMediaItems()
            return
        }
        outgoingFadeOutJob = scope.launch {
            val steps = max(1, (durationMs / FADE_STEP_MS).toInt())
            for (step in 1..steps) {
                if (!isActive) return@launch
                val p = step.toFloat() / steps.toFloat()
                val inv = (1f - p).coerceIn(0f, 1f)
                val factor = inv * inv
                deckToFade.volume = (startVol * factor).coerceIn(0f, 1f)
                delay(FADE_STEP_MS)
            }
            deckToFade.volume = 0f
            deckToFade.stop()
            deckToFade.clearMediaItems()
        }
    }

    @kotlin.OptIn(ExperimentalCoroutinesApi::class)
    private fun prepareAndPlayTrack(track: Track, resetFailedProviders: Boolean) {
        resolveJob?.cancel()
        preloadJob?.cancel()
        queuePrecacheJob?.cancel()
        bufferingWatchdogJob?.cancel()
        fadeJob?.cancel()
        crossfadeJob?.cancel()
        outgoingFadeOutJob?.cancel()
        isCrossfading = false
        isPauseFading = false
        standbyPreload = null
        ensurePlaybackServiceConnected()

        val previousPlayer = activePlayer
        val wasAudible = previousPlayer.isPlaying && previousPlayer.volume > 0.01f

        if (wasAudible) {
            // Swap to the other deck immediately so the new track resolves/buffers with zero delay
            // while the old deck smoothly fades out to 0 with no ear pressure or click.
            val nextDeck = standbyDeckIndex
            val nextPlayer = playerForDeck(nextDeck)
            nextPlayer.volume = 0f
            nextPlayer.stop()
            nextPlayer.clearMediaItems()
            activeDeck = nextDeck
            onActiveSessionPlayerChanged?.invoke(mediaSessionPlayer)
            fadeOutAndStopDeck(previousPlayer, TRACK_SWITCH_FADE_MS)
        } else {
            playerA.volume = 0f
            playerA.stop()
            playerA.clearMediaItems()
            playerB.volume = 0f
            playerB.stop()
            playerB.clearMediaItems()
        }

        activeTrackId = track.id
        activeProviderId = null
        activePipedVideoId = ""
        sponsorBlockJob?.cancel()
        activeSkipSegments = emptyList()
        skippedSegmentStarts.clear()
        if (resetFailedProviders) {
            failedProvidersForTrack.clear()
            failedPipedVideoIdsForTrack.clear()
        }

        // Wait until the active track reaches STATE_READY before starting background precaching
        // so the song the user just tapped gets 100% of mobile bandwidth and starts immediately.

        // Local audio files play directly from their content:// URI
        if (track.source == TrackSource.LOCAL_FILE) {
            if (track.audioUrl.isBlank()) {
                handleUnplayableTrack(track, wasActiveTrack = true)
                return
            }
            _state.update {
                it.copy(
                    isResolving = false,
                    isBuffering = true,
                    activeSourceLabel = "Local",
                    statusMessage = null,
                    errorMessage = null
                )
            }
            startExoPlayback(
                url = track.audioUrl,
                track = track,
                headers = emptyMap(),
                artworkBytes = null,
                cacheKey = null,
                loudnessDb = null
            )
            return
        }

        // Fast path: check offline download first inside resolveJob, then fresh pre-resolved stream.
        _state.update {
            it.copy(
                isPlaying = false,
                isBuffering = true,
                isResolving = true,
                statusMessage = null,
                errorMessage = null
            )
        }
        resolveJob = scope.launch {
            if (PROVIDER_OFFLINE_FILE !in failedProvidersForTrack) {
                val offlineData = findOfflinePlaybackData(track)
                if (offlineData != null) {
                    if (_state.value.currentTrack?.id != track.id) return@launch
                    val trackWithArt = if (offlineData.localArtworkUri.isNotBlank()) {
                        track.copy(artworkUrl = offlineData.localArtworkUri)
                    } else {
                        track
                    }
                    applyResolvedStreamAndPlay(trackWithArt, offlineData.resolved, offlineData.artworkBytes)
                    return@launch
                }
            }

            if (resetFailedProviders) {
                val prefetched = consumeFreshPrefetchedStream(track.id)
                if (prefetched != null) {
                    if (_state.value.currentTrack?.id != track.id) return@launch
                    applyResolvedStreamAndPlay(track, prefetched, artworkBytes = null)
                    return@launch
                }
            }

            val artworkDeferred = if (track.artworkUrl.isNotBlank()) {
                async { streamRouter.fetchArtworkBytes(track.artworkUrl) }
            } else {
                null
            }
            val skipSnapshot = failedProvidersForTrack.toSet()
            val excludedVideos = failedPipedVideoIdsForTrack.toSet()
            val tryHard = activeTrackUserInitiated

            val resolved = streamRouter.resolveNextStream(
                track = track,
                skipProviders = skipSnapshot,
                tryHard = tryHard,
                excludeVideoIds = excludedVideos,
                targetMaxBitrateKbps = effectiveMaxBitrateKbps(),
                onTryingAnotherSource = {
                    // Silent failover — never show unavailable warning banners
                }
            )
            if (_state.value.currentTrack?.id != track.id) {
                artworkDeferred?.cancel()
                return@launch
            }

            if (resolved == null) {
                artworkDeferred?.cancel()
                handleUnplayableTrack(track, wasActiveTrack = true)
                return@launch
            }

            // Never delay playback waiting on artwork download. Use bytes if already ready;
            // otherwise cancel the competing image fetch and let Media3 load setArtworkUri.
            val artworkBytes = if (artworkDeferred != null && artworkDeferred.isCompleted && !artworkDeferred.isCancelled) {
                runCatching { artworkDeferred.getCompleted() }.getOrNull()
            } else {
                artworkDeferred?.cancel()
                null
            }

            applyResolvedStreamAndPlay(track, resolved, artworkBytes)
        }
    }

    private fun applyResolvedStreamAndPlay(
        track: Track,
        resolved: ResolvedAudioStream,
        artworkBytes: ByteArray?
    ) {
        activeProviderId = resolved.providerId
        activePipedVideoId = resolved.pipedVideoId
        loadSkipSegmentsForActiveTrack(track.id, resolved)

        // Keep audioUrl empty on catalog tracks in the queue (save only pipedVideoId if resolved via Piped)
        val updatedTrack = track.copy(
            audioUrl = "",
            pipedVideoId = resolved.pipedVideoId.ifBlank { track.pipedVideoId },
            codecBadge = resolved.codecBadge,
            bitrateKbps = resolved.bitrateKbps,
            durationMs = if (resolved.durationMs > 0L) resolved.durationMs else track.durationMs
        )
        updateCurrentTrackInQueue(updatedTrack)
        _state.update {
            it.copy(
                durationMs = updatedTrack.durationMs,
                activeSourceLabel = resolved.providerLabel,
                isResolving = false,
                isBuffering = true,
                errorMessage = null
            )
        }

        val cacheKey = if (resolved.providerId == PROVIDER_OFFLINE_FILE) {
            null
        } else {
            buildCacheKey(updatedTrack.id, resolved.providerId, resolved.providerTrackId.ifBlank { resolved.pipedVideoId })
        }
        activeCacheKey = cacheKey
        startExoPlayback(
            url = resolved.streamUrl,
            track = updatedTrack,
            headers = resolved.headers,
            artworkBytes = artworkBytes,
            cacheKey = cacheKey,
            loudnessDb = resolved.loudnessDb
        )
    }

    private fun updateCurrentTrackInQueue(updatedTrack: Track) {
        _state.update { current ->
            val updatedQueue = current.queue.mapIndexed { idx, item ->
                if (idx == current.currentIndex && item.id == updatedTrack.id) updatedTrack else item
            }
            current.copy(
                currentTrack = updatedTrack,
                queue = updatedQueue
            )
        }
    }

    private fun buildMediaItem(
        url: String,
        track: Track,
        artworkBytes: ByteArray?,
        cacheKey: String?
    ): MediaItem {
        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setDisplayTitle(track.title)
            .setSubtitle(track.artist)
            .setIsPlayable(true)
        if (track.durationMs > 0L) {
            metadataBuilder.setDurationMs(track.durationMs)
        }

        if (track.album.isNotBlank()) {
            metadataBuilder.setAlbumTitle(track.album)
        }
        if (track.artworkUrl.isNotBlank()) {
            metadataBuilder.setArtworkUri(Uri.parse(track.artworkUrl))
        }
        if (artworkBytes != null && artworkBytes.isNotEmpty()) {
            metadataBuilder.setArtworkData(artworkBytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
        }

        val mediaItemBuilder = MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(Uri.parse(url))
            .setMediaMetadata(metadataBuilder.build())

        if (isHlsStreamUrl(url)) {
            mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        } else if (!cacheKey.isNullOrBlank()) {
            mediaItemBuilder.setCustomCacheKey(cacheKey)
        }

        return mediaItemBuilder.build()
    }

    @OptIn(UnstableApi::class)
    private fun startExoPlayback(
        url: String,
        track: Track,
        headers: Map<String, String>,
        artworkBytes: ByteArray?,
        cacheKey: String?,
        loudnessDb: Float?
    ) {
        val player = activePlayer
        val httpFactory = httpFactoryForDeck(activeDeck)

        applyHeadersToFactory(httpFactory, headers)
        applyLoudnessForDeck(activeDeck, track, loudnessDb, isInitialStart = true)
        stepSyncManager.onCurrentTrackChanged(track)
        attachLiveBpmTapIfNeeded(activeDeck, track)
        syncLoudnessLookAhead()
        persistLastPlaybackAsync(force = true)

        val mediaItem = buildMediaItem(url, track, artworkBytes, cacheKey)

        requestAudioFocus()
        focusStateMachine.onEvent(AudioFocusEvent.UserPlay(System.currentTimeMillis()), focusPolicy)
        ensureValidAudioSessionId(player)
        player.setMediaItem(mediaItem)
        player.playbackParameters = PlaybackParameters(effectivePlaybackSpeed(), 1.0f)
        player.volume = 0f
        player.prepare()
        player.playWhenReady = true
        onTrackStartedListener?.invoke(track)
        if (track.source == TrackSource.MUSIC_CATALOG) {
            startBufferingWatchdog(activeDeck, player)
        }

        // Gentle fade-in on new track start so volume never shocks the ear
        fadeJob?.cancel()
        fadeJob = scope.launch {
            val steps = max(1, (START_FADE_MS / FADE_STEP_MS).toInt())
            for (step in 1..steps) {
                if (!isActive || isCrossfading || isPauseFading) return@launch
                val p = step.toFloat() / steps.toFloat()
                val factor = sin(p * PI / 2.0).toFloat().coerceIn(0f, 1f)
                player.volume = (effectiveTargetVolume() * factor).coerceIn(0f, 1f)
                delay(FADE_STEP_MS)
            }
            if (!isCrossfading && !isPauseFading) {
                player.volume = effectiveTargetVolume()
            }
        }
    }

    /**
     * Detects silent network/CDN stalls where ExoPlayer stays stuck in STATE_BUFFERING
     * without throwing a PlaybackException, and automatically fails over to the next provider.
     */
    private fun startBufferingWatchdog(deckIndex: Int, player: ExoPlayer) {
        val track = _state.value.currentTrack ?: return
        if (track.source != TrackSource.MUSIC_CATALOG) return
        val watchedTrackId = track.id
        val watchedProviderId = activeProviderId ?: return
        if (watchedProviderId == PROVIDER_OFFLINE_FILE) return
        val startPos = player.currentPosition.coerceAtLeast(0L)

        bufferingWatchdogJob?.cancel()
        bufferingWatchdogJob = scope.launch {
            delay(BUFFERING_STALL_TIMEOUT_MS)
            if (!isActive) return@launch
            if (deckIndex != activeDeck || isPauseFading || isCrossfading) return@launch
            if (activeTrackId != watchedTrackId || activeProviderId != watchedProviderId) return@launch
            if (!player.playWhenReady) return@launch
            val stalledInBuffering = player.playbackState == Player.STATE_BUFFERING &&
                player.currentPosition <= startPos + 150L
            if (stalledInBuffering) {
                failOverActiveTrack()
            }
        }
    }

    private fun failOverActiveTrack() {
        val currentTrack = _state.value.currentTrack
        val failedProvider = activeProviderId
        if (currentTrack != null &&
            currentTrack.source == TrackSource.MUSIC_CATALOG &&
            activeTrackId == currentTrack.id &&
            failedProvider != null
        ) {
            prefetchedStreams.remove(currentTrack.id)
            activeCacheKey?.let { evictCacheKeyAsync(it) }
            evictCacheKeyAsync(buildCacheKey(currentTrack.id, failedProvider, activePipedVideoId))

            val isYoutube = StreamSourceRouter.isYoutubeProvider(failedProvider)
            val isPiped = failedProvider == StreamSourceRouter.PROVIDER_NEWPIPE ||
                failedProvider == StreamSourceRouter.PROVIDER_YTDLP
            if (isYoutube && activePipedVideoId.isNotBlank()) {
                // Only blacklist the videoId if it failed on Piped/Invidious, or if all InnerTube clients failed;
                // switching VR -> iOS -> Testsuite should retry the same good videoId first.
                if (isPiped) {
                    failedPipedVideoIdsForTrack.add(activePipedVideoId)
                }
            }

            val canRetryAlternatePipedVideo = isPiped &&
                activeTrackUserInitiated &&
                failedPipedVideoIdsForTrack.size < MAX_TRY_HARD_PIPED_VIDEOS

            if (!canRetryAlternatePipedVideo) {
                failedProvidersForTrack.add(failedProvider)
            }

            if (canRetryAlternatePipedVideo || streamRouter.hasRemainingProviders(failedProvidersForTrack)) {
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = true,
                        isResolving = true,
                        statusMessage = null,
                        errorMessage = null
                    )
                }
                prepareAndPlayTrack(currentTrack, resetFailedProviders = false)
                return
            }
        }

        if (currentTrack != null) {
            handleUnplayableTrack(currentTrack, wasActiveTrack = true)
        } else {
            _state.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    isResolving = false,
                    statusMessage = null,
                    errorMessage = null
                )
            }
        }
    }

    fun togglePlayPause() {
        val current = _state.value
        if (current.currentTrack == null) return
        if (current.isResolving || current.isBuffering || (current.isPlaying && !isPauseFading)) {
            wasLocallyInterrupted = false
            focusStateMachine.onEvent(AudioFocusEvent.UserPause(System.currentTimeMillis()), focusPolicy)
            pauseWithFade()
            if (!isApplyingRemoteSync) {
                listenTogetherBridge?.onUserPlayPause(isPlaying = false, positionMs = currentPlaybackPositionMs())
            }
        } else {
            val resumingAfterLocalInterrupt = wasLocallyInterrupted
            wasLocallyInterrupted = false
            if (resumingAfterLocalInterrupt && !isApplyingRemoteSync &&
                listenTogetherBridge?.onLocalResumeCatchUp() == true
            ) {
                return
            }
            focusStateMachine.onEvent(AudioFocusEvent.UserPlay(System.currentTimeMillis()), focusPolicy)
            playOrResumeWithFade()
            if (!isApplyingRemoteSync) {
                listenTogetherBridge?.onUserPlayPause(isPlaying = true, positionMs = currentPlaybackPositionMs())
            }
        }
    }

    fun setVolume(volume: Float) {
        val safe = volume.coerceIn(0f, 1f)
        targetVolume = safe
        if (!isPauseFading && !isCrossfading && fadeJob?.isActive != true) {
            activePlayer.volume = effectiveTargetVolume()
        }
        _state.update { it.copy(volume = safe) }
    }

    private var onSeekListener: (() -> Unit)? = null

    fun setOnSeekListener(listener: (() -> Unit)?) {
        onSeekListener = listener
    }

    fun seekTo(positionMs: Long) {
        if (_state.value.currentTrack == null) return
        val clamped = positionMs.coerceAtLeast(0L)
        pendingRestoreTrackId = null
        pendingRestorePositionMs = 0L
        activePlayer.seekTo(clamped)
        _positionMs.value = clamped
        onSeekListener?.invoke()
        persistLastPlaybackAsync(force = true)
        if (!isApplyingRemoteSync) {
            listenTogetherBridge?.onUserSeek(clamped, _state.value.isPlaying)
        }
    }

    fun fastForward(stepMs: Long = 10_000L) {
        seekTo(_positionMs.value + stepMs)
    }

    fun rewind(stepMs: Long = 10_000L) {
        seekTo((_positionMs.value - stepMs).coerceAtLeast(0L))
    }

    fun stopPlayback() {
        pauseWithFade(durationMs = 150L)
        persistLastPlaybackAsync(force = true)
    }

    fun pauseForAudioBecomingNoisy() {
        if (_state.value.isPlaying || activePlayer.isPlaying) {
            pauseWithFade(durationMs = 120L)
        }
    }

    fun resumeOrRestorePlayback() {
        val current = _state.value.currentTrack
        if (current != null) {
            if (!_state.value.isPlaying && !activePlayer.isPlaying) {
                togglePlayPause()
            }
            return
        }
        scope.launch {
            val saved = withContext(Dispatchers.IO) { lastPlaybackStore.load() } ?: return@launch
            if (saved.queue.isEmpty()) return@launch
            playQueue(saved.queue, startIndex = saved.currentIndex, userInitiated = true, sourceLabel = saved.sourceLabel)
        }
    }

    fun seekBy(deltaMs: Long) {
        val pos = (_positionMs.value + deltaMs).coerceAtLeast(0L)
        seekTo(pos)
    }

    private fun hasNextInQueue(): Boolean {
        val current = _state.value
        if (current.queue.isEmpty()) return false
        return current.repeatMode == RepeatMode.ALL ||
            (current.shuffleEnabled && current.queue.size > 1) ||
            (current.currentIndex + 1 < current.queue.size)
    }

    fun skipNext() {
        if (smartSleepFinishingLastSong) {
            clearSmartSleep(restoreNormalPlayback = false)
        }
        val nextIndex = queueManager.peekNextPlayableIndex(userInitiated = true) ?: return
        jumpToQueueIndex(nextIndex, allowCrossfade = true, userInitiated = true)
    }

    fun skipPrevious() {
        val current = _state.value
        if (current.queue.isEmpty()) return
        if (_positionMs.value > 3_500L) {
            seekTo(0L)
            return
        }
        if (smartSleepFinishingLastSong) {
            clearSmartSleep(restoreNormalPlayback = false)
        }
        val prevIndex = queueManager.peekPreviousPlayableIndex() ?: 0
        jumpToQueueIndex(prevIndex, allowCrossfade = false, userInitiated = true)
    }

    private fun skipShortTrackSilently() {
        resolveJob?.cancel()
        bufferingWatchdogJob?.cancel()
        val currentTrack = _state.value.currentTrack
        val qState = if (currentTrack != null) {
            queueManager.markTrackUnavailable(currentTrack.id)
        } else {
            queueManager.currentState()
        }
        consecutiveUnplayableSkips++
        val candidateIndex = queueManager.peekNextPlayableIndex(userInitiated = false)
        if (candidateIndex == null || consecutiveUnplayableSkips > MAX_CONSECUTIVE_UNPLAYABLE_SKIPS) {
            preloadJob?.cancel()
            standbyPreload = null
            playerA.volume = 0f
            playerA.stop()
            playerA.clearMediaItems()
            playerB.volume = 0f
            playerB.stop()
            playerB.clearMediaItems()
            _state.update {
                it.copy(
                    queue = qState.tracks,
                    currentIndex = qState.currentIndex,
                    currentTrack = qState.currentTrack,
                    isPlaying = false,
                    isBuffering = false,
                    isResolving = false,
                    statusMessage = ShortSongFilter.noValidTracksMessage(minSongDurationMs),
                    errorMessage = null
                )
            }
            return
        }
        val moved = queueManager.jumpTo(candidateIndex)
        val nextTrack = moved.currentTrack ?: return
        _positionMs.value = 0L
        _state.update {
            it.copy(
                queue = moved.tracks,
                currentIndex = moved.currentIndex,
                currentTrack = nextTrack,
                durationMs = nextTrack.durationMs,
                isBuffering = true,
                statusMessage = null,
                errorMessage = null
            )
        }
        prepareAndPlayTrack(nextTrack, resetFailedProviders = false)
    }

    private fun handleTrackEnded() {
        if (isCrossfading) return
        val current = _state.value
        current.currentTrack?.let { onTrackFinishedNaturallyListener?.invoke(it) }

        // Smart Finish: stop cleanly at full end of last song regardless of Repeat/Shuffle/Autoplay.
        if (smartSleepFinishingLastSong ||
            (current.smartSleepActive && smartSleepEndElapsedMs > 0L && smartSleepRemainingMs() <= 0L)
        ) {
            playerA.pause()
            playerB.pause()
            clearSmartSleep(restoreNormalPlayback = false)
            _state.update { it.copy(isPlaying = false, isBuffering = false) }
            focusStateMachine.onEvent(AudioFocusEvent.SleepTimerFired(System.currentTimeMillis()), focusPolicy)
            abandonAudioFocus()
            return
        }

        val endedTrack = current.currentTrack
        if (endedTrack != null && listenTogetherBridge != null) {
            val nextCandidate = when (current.repeatMode) {
                RepeatMode.ONE -> endedTrack
                else -> queueManager.peekNextPlayableIndex(userInitiated = false)
                    ?.let { queueManager.currentState().items.getOrNull(it)?.track }
            }
            if (listenTogetherBridge?.onNaturalTrackEnd(endedTrack, nextCandidate) == true) {
                return
            }
        }

        when (current.repeatMode) {
            RepeatMode.ONE -> {
                val track = current.currentTrack
                if (track != null && track.source == TrackSource.MUSIC_CATALOG) {
                    prepareAndPlayTrack(track, resetFailedProviders = true)
                } else {
                    activePlayer.seekTo(0L)
                    resumeWithFade()
                }
            }
            RepeatMode.ALL -> skipNext()
            RepeatMode.OFF -> {
                val nextIndex = queueManager.peekNextPlayableIndex(userInitiated = false)
                if (nextIndex != null) {
                    jumpToQueueIndex(nextIndex, allowCrossfade = true)
                } else {
                    activePlayer.pause()
                    _state.update { it.copy(isPlaying = false, isBuffering = false) }
                    abandonAudioFocus()
                }
            }
        }
    }

    fun toggleShuffle() {
        plannedShuffleNextIndex = null
        clearStandbyPreloadIfIdle()
        val qAfter = queueManager.toggleShuffle()
        _state.update {
            it.copy(
                queue = qAfter.tracks,
                currentIndex = qAfter.currentIndex,
                shuffleEnabled = qAfter.shuffleEnabled
            )
        }
        if (activePlayer.playbackState == Player.STATE_READY) {
            scheduleNextTrackPreload()
        }
        syncLoudnessLookAhead()
        persistQueueDebounced()
    }

    fun cycleRepeatMode() {
        clearStandbyPreloadIfIdle()
        val qAfter = queueManager.cycleRepeatMode()
        _state.update { it.copy(repeatMode = qAfter.repeatMode) }
        if (activePlayer.playbackState == Player.STATE_READY) {
            scheduleNextTrackPreload()
        }
        syncLoudnessLookAhead()
        persistQueueDebounced()
    }

    fun setPlaybackSpeed(speed: Float) {
        val safe = speed.coerceIn(0.5f, 2.0f)
        _state.update { it.copy(playbackSpeed = safe) }
        applyEffectivePlaybackSpeed()
    }

    fun setSleepTimerMinutes(minutes: Int) {
        if (minutes <= 0) {
            clearSmartSleep(restoreNormalPlayback = true)
            return
        }
        sleepTimerJob?.cancel()
        val durationMs = minutes * 60_000L
        smartSleepEndElapsedMs = android.os.SystemClock.elapsedRealtime() + durationMs
        val wasFinishing = smartSleepFinishingLastSong
        smartSleepFinishingLastSong = false
        playerA.pauseAtEndOfMediaItems = false
        playerB.pauseAtEndOfMediaItems = false
        acquireSmartSleepWakeLock(durationMs)

        val totalSec = minutes * 60
        _state.update {
            it.copy(
                sleepTimerRemainingSec = totalSec,
                smartSleepActive = true,
                smartSleepFinishingLastSong = false
            )
        }
        if (wasFinishing && activePlayer.playbackState == Player.STATE_READY) {
            scheduleNextTrackPreload()
        }

        sleepTimerJob = scope.launch {
            while (isActive) {
                val remMs = smartSleepRemainingMs()
                if (remMs <= 0L) {
                    enterSmartSleepLastSong()
                    break
                }
                val remSec = ((remMs + 999L) / 1000L).toInt().coerceAtLeast(1)
                _state.update {
                    if (it.sleepTimerRemainingSec == remSec && it.smartSleepActive) it
                    else it.copy(sleepTimerRemainingSec = remSec, smartSleepActive = true, smartSleepFinishingLastSong = false)
                }
                // Check again when timer nears crossfade window or next second tick
                delay(minOf(1000L, remMs))
            }
        }
    }

    fun dismissStatusMessage() {
        _state.update { it.copy(statusMessage = null) }
    }

    fun dismissError() {
        _state.update { it.copy(errorMessage = null) }
    }

    @OptIn(UnstableApi::class)
    fun release() {
        val current = _state.value
        if (current.currentTrack != null && current.queue.isNotEmpty() && current.currentIndex in current.queue.indices) {
            lastPlaybackStore.save(
                LastPlaybackSnapshot(
                    queue = current.queue,
                    currentIndex = current.currentIndex,
                    positionMs = _positionMs.value,
                    durationMs = current.durationMs,
                    shuffleEnabled = current.shuffleEnabled,
                    repeatMode = current.repeatMode
                )
            )
        }
        resolveJob?.cancel()
        preloadJob?.cancel()
        queuePrecacheJob?.cancel()
        bufferingWatchdogJob?.cancel()
        sponsorBlockJob?.cancel()
        fadeJob?.cancel()
        duckJob?.cancel()
        crossfadeJob?.cancel()
        outgoingFadeOutJob?.cancel()
        sleepTimerJob?.cancel()
        releaseSmartSleepWakeLock()
        positionJob?.cancel()
        persistDebounceJob?.cancel()
        focusFlapJob?.cancel()
        prefetchedStreams.clear()
        precachedKeys.clear()
        standbyPreload = null
        abandonAudioFocus()
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        loudnessService.release()
        stepSyncManager.release()
        playerA.release()
        playerB.release()
        runCatching { audioCache?.release() }
        scope.cancel()
    }

    companion object {
        const val MSG_TRYING_ANOTHER_SOURCE = "song unavailable, trying another source"
        private const val LEGACY_AUDIO_CACHE_DIR_NAME = "shade_audio_cache"
        private const val LEGACY_AUDIO_CACHE_V2_DIR_NAME = "jellybeat_audio_cache_v2"
        private const val AUDIO_CACHE_DIR_NAME = "jellybeat_audio_cache_v3"
        private const val AUDIO_CACHE_MAX_BYTES = 45L * 1024L * 1024L // 45 MB LRU disk cache (~10-15 songs for instant seek/replay)
        private const val PREFETCH_TTL_MS = 10L * 60L * 1000L // 10 minutes in-memory freshness window
        private const val MAX_PREFETCH_ENTRIES = 12

        // Pre-caching 2 songs ahead in SimpleCache keeps gapless/crossfade instant while minimizing cache footprint
        private const val PRELOAD_LOOKAHEAD_COUNT = 2
        private const val PRECACHE_NEXT_BYTES = 2_000_000L // ~2.0 MB (~60s+ AAC/Opus cushion for immediate next track)
        private const val PRECACHE_LOOKAHEAD_BYTES = 1_000_000L // ~1.0 MB (~30s+ cushion for track +2)
        private const val MIN_VERIFIED_CACHE_BYTES = 64L * 1024L // 64 KB minimum verified audio bytes

        // Smooth ear-friendly ramp and equal-power crossfade timings
        private const val FADE_STEP_MS = 10L
        private const val PAUSE_FADE_MS = 160L
        private const val RESUME_FADE_MS = 900L
        private const val START_FADE_MS = 140L
        private const val TRACK_SWITCH_FADE_MS = 100L
        private const val CROSSFADE_DURATION_MS = 5_000L
        private const val MANUAL_SKIP_CROSSFADE_MS = 110L
        private const val MIN_TRACK_DURATION_FOR_CROSSFADE_MS = 18_000L
        private const val PROVIDER_OFFLINE_FILE = "offline_file"
        private const val MAX_CONSECUTIVE_UNPLAYABLE_SKIPS = 10
        private const val MAX_TRY_HARD_PIPED_VIDEOS = 3
        private const val BUFFERING_STALL_TIMEOUT_MS = 11_000L
        private const val EOF_STALL_WINDOW_MS = 1_000L
        private const val EOF_STALL_TIMEOUT_MS = 1_250L

        @Volatile
        private var instance: ShadeAudioEngine? = null

        fun getInstance(context: Context): ShadeAudioEngine {
            return instance ?: synchronized(this) {
                instance ?: ShadeAudioEngine(context.applicationContext).also { instance = it }
            }
        }
    }
}
