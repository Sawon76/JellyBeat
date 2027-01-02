package com.example.ui

import android.app.Activity
import android.app.Application
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.ArriveOnLastNotePlanner
import com.example.audio.ArrivePlanResult
import com.example.audio.ArriveSessionStore
import com.example.audio.ArriveSourceKind
import com.example.audio.AudioBandLevels
import com.example.audio.LoudnessNormalizationMode
import com.example.audio.LoudnessTargetLevel
import com.example.audio.PersistedArriveSession
import com.example.audio.PlaybackUiState
import com.example.audio.QueueRemovalUndo
import com.example.audio.QueueState
import com.example.audio.ShadeAudioEngine
import com.example.audio.SkipMemoryEngine
import com.example.audio.SkipMemoryEntry
import com.example.audio.SkipMemoryStore
import com.example.audio.SkipMemoryTimeSlot
import com.example.cloud.CloudSyncManager
import com.example.cloud.CloudSyncUiState
import com.example.cloud.DeleteAccountResult
import com.example.cloud.SignOutResult
import com.example.data.local.BlockedArtistEntity
import com.example.data.local.CachedAutoPlaylist
import com.example.audio.ShortSongFilter
import com.example.data.local.CacheMaintenanceManager
import com.example.data.local.PlayOrigin
import com.example.data.local.PlaylistEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.SearchHistoryEntry
import com.example.data.local.SearchHistoryStore
import com.example.data.local.ShadeDatabase
import com.example.data.local.SmartPlaylistConfig
import com.example.data.local.SmartPlaylistSize
import com.example.data.local.SmartTimeWindow
import com.example.data.local.TrackMetadataEntity
import com.example.data.local.UserSettings
import com.example.data.local.toLanguageClassification
import com.example.data.local.toTrack
import com.example.data.remote.DownloadTaskState
import com.example.data.remote.RuntimeComponentsManager
import com.example.data.remote.SmartDownloadBlockReason
import com.example.data.remote.SmartDownloadDeviceGuard
import com.example.data.repository.ArtistSuggestion
import com.example.data.repository.AutoPlaylistCatalogGenerator
import com.example.data.repository.AutoplayQueueFilter
import com.example.data.repository.DayTimeSlot
import com.example.data.repository.DecadeFilter
import com.example.data.repository.DiscoverFilterEngine
import com.example.data.repository.DiscoverRepository
import com.example.data.repository.DiscoverSectionData
import com.example.data.repository.DiscoverSectionId
import com.example.data.repository.DiscoverUserContext
import com.example.data.repository.FeedTrackFilter
import com.example.data.repository.ListeningStatsSummary
import com.example.data.repository.OfflineSearchEngine
import com.example.data.repository.PlaylistOverlapTracker
import com.example.data.repository.RecommendationCandidate
import com.example.data.repository.RecommendationConfig
import com.example.data.repository.RecommendationEngine
import com.example.data.repository.RecommendationRequest
import com.example.data.repository.SearchAlbumResult
import com.example.data.repository.SearchArtistResult
import com.example.data.repository.SearchFilterChip
import com.example.data.repository.SearchPlaylistResult
import com.example.data.repository.SearchSuggestion
import com.example.data.repository.ShadeRepository
import com.example.data.repository.SmartArtistOption
import com.example.data.repository.SmartPlaylistEngine
import com.example.data.repository.SmartPlaylistPreview
import com.example.data.repository.SmartPlaylistPreviewTrack
import com.example.data.repository.FestiveCalendarEngine
import com.example.data.repository.SuggestedPlaylist
import com.example.data.repository.TasteRecommendationEngine
import com.example.data.repository.TrackLanguageClassifier
import com.example.data.repository.UserTasteProfile
import com.example.model.EqPreset
import com.example.model.LanguageClassification
import com.example.model.LanguageSource
import com.example.model.SyncedLyrics
import com.example.model.Track
import com.example.model.TrackLanguage
import com.example.model.TrackSource
import com.example.security.InputSanitizer
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.AppIconManager
import com.example.ui.theme.AppIconPreset
import com.example.ui.theme.ShadeThemePreset
import com.example.update.AppUpdateManager
import com.example.update.AppUpdateUiState
import com.example.update.InstallLaunchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

@Immutable
data class HomeShelf(
    val title: String,
    val subtitle: String,
    val tracks: List<Track>,
    val badgeText: String? = null,
    val isFestive: Boolean = false
)

@Immutable
data class HomeUiState(
    val greeting: String = TasteRecommendationEngine.buildDaylistMetadata(
        DayTimeSlot.fromHour(),
        UserTasteProfile(0, 0, emptyList(), emptyList(), emptyList(), emptyList(), emptySet())
    ).greeting,
    val daylistTitle: String = TasteRecommendationEngine.buildDaylistMetadata(
        DayTimeSlot.fromHour(),
        UserTasteProfile(0, 0, emptyList(), emptyList(), emptyList(), emptyList(), emptySet())
    ).title,
    val daylistSubtitle: String = TasteRecommendationEngine.buildDaylistMetadata(
        DayTimeSlot.fromHour(),
        UserTasteProfile(0, 0, emptyList(), emptyList(), emptyList(), emptyList(), emptySet())
    ).subtitle,
    val daylistBadge: String = TasteRecommendationEngine.buildDaylistMetadata(
        DayTimeSlot.fromHour(),
        UserTasteProfile(0, 0, emptyList(), emptyList(), emptyList(), emptyList(), emptySet())
    ).badgeText,
    val daylistTracks: List<Track> = emptyList(),
    val shelves: List<HomeShelf> = emptyList(),
    val suggestedPlaylists: List<SuggestedPlaylist> = emptyList(),
    val isLoading: Boolean = true,
    val errorMessage: String? = null
)

@Immutable
data class SearchUiState(
    val query: String = "",
    val selectedFilter: SearchFilterChip = SearchFilterChip.ALL,
    val isTypingSuggestions: Boolean = false,
    val suggestions: List<SearchSuggestion> = emptyList(),
    val recentSearches: List<SearchHistoryEntry> = emptyList(),
    val musicResults: List<Track> = emptyList(),
    val artistResults: List<SearchArtistResult> = emptyList(),
    val albumResults: List<SearchAlbumResult> = emptyList(),
    val playlistResults: List<SearchPlaylistResult> = emptyList(),
    val downloadedResults: List<Track> = emptyList(),
    val localResults: List<Track> = emptyList(),
    val likedResults: List<Track> = emptyList(),
    val isOfflineFallback: Boolean = false,
    val privateSearchMode: Boolean = false,
    val isLoading: Boolean = false,
    val hasSearched: Boolean = false
)

@Immutable
data class LyricsUiState(
    val trackId: String? = null,
    val isLoading: Boolean = false,
    val lyrics: SyncedLyrics? = null,
    val notFound: Boolean = false
)

@Immutable
data class ArtistDetailUiState(
    val artistName: String = "",
    val artworkUrl: String = "",
    val tracks: List<Track> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

@Immutable
data class DiscoverUiState(
    val sections: List<DiscoverSectionData> = emptyList(),
    val selectedDecade: DecadeFilter = DecadeFilter.DECADES_2000S,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isDecadeLoading: Boolean = false,
    val loadingMoreSections: Set<DiscoverSectionId> = emptySet(),
    val errorMessage: String? = null
)

@Immutable
data class ArriveSessionUiState(
    val isActive: Boolean = false,
    val targetArrivalEpochMs: Long = 0L,
    val remainingSec: Long = 0L,
    val finaleTrackId: String? = null,
    val sourceKind: ArriveSourceKind = ArriveSourceKind.CURRENT_QUEUE,
    val sourcePlaylistId: Long? = null,
    val isPaused: Boolean = false,
    val pausedDurationSec: Long = 0L
)

@Immutable
data class ArrivePreviewUiState(
    val plan: ArrivePlanResult? = null,
    val expectedEndEpochMs: Long = 0L,
    val isFillingRelated: Boolean = false,
    val extraRelatedTracks: List<Track> = emptyList()
)

class ShadeViewModel(application: Application) : AndroidViewModel(application) {

    private val database = ShadeDatabase.getInstance(application)
    private val repository = ShadeRepository(application, database.shadeDao())
    private val prefs = PreferencesRepository(application)
    private val searchHistoryStore = SearchHistoryStore(application)
    private val cloudSync = CloudSyncManager.getInstance(application)

    val cloudSyncState: StateFlow<CloudSyncUiState> = cloudSync.uiState

    val settings: StateFlow<UserSettings> = prefs.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = UserSettings()
    )

    val likedTracks: StateFlow<List<Track>> = combine(repository.likedTracks, settings) { list, s ->
        ShortSongFilter.filterTracks(list, s.hideShortSongsEnabled, s.minSongDurationMs)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val likedTrackIds: StateFlow<Set<String>> = likedTracks.map { list ->
        list.mapTo(HashSet(list.size)) { it.id }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val playlists: StateFlow<List<PlaylistEntity>> = repository.playlists.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )

    val playlistTracks: StateFlow<Map<Long, List<Track>>> = combine(repository.allPlaylistTracks, settings) { map, s ->
        if (!s.hideShortSongsEnabled) map
        else map.mapValues { (_, list) -> ShortSongFilter.filterTracks(list, true, s.minSongDurationMs) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val localTracks: StateFlow<List<Track>> = combine(repository.localTracks, settings) { list, s ->
        ShortSongFilter.filterTracks(list, s.hideShortSongsEnabled, s.minSongDurationMs)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val downloadedTracks: StateFlow<List<Track>> = combine(repository.downloadedTracks, settings) { list, s ->
        ShortSongFilter.filterTracks(list, s.hideShortSongsEnabled, s.minSongDurationMs)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val downloadedTrackIds: StateFlow<Set<String>> = downloadedTracks.map { list ->
        list.mapTo(HashSet(list.size)) { it.id }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val downloadedTotalBytes: StateFlow<Long> = repository.downloadedTotalBytes.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), 0L
    )
    val activeDownloads: StateFlow<Map<String, DownloadTaskState>> = repository.activeDownloads

    val recentHistory: StateFlow<List<Track>> = combine(repository.recentHistory, settings) { list, s ->
        ShortSongFilter.filterTracks(list, s.hideShortSongsEnabled, s.minSongDurationMs)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val listeningStats: StateFlow<ListeningStatsSummary> = repository.listeningStats.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), ListeningStatsSummary()
    )
    val blockedArtists: StateFlow<List<BlockedArtistEntity>> = repository.blockedArtists.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )
    val trackMetadata: StateFlow<Map<String, TrackMetadataEntity>> = repository.trackMetadataMap.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap()
    )

    private val audioEngine = ShadeAudioEngine.getInstance(application)
    private val discoverRepository = DiscoverRepository(application)
    private val listenTogetherManager = com.example.audio.ListenTogetherManager.getInstance(application)
    private val updateManager = AppUpdateManager(application)

    val playback: StateFlow<PlaybackUiState> = audioEngine.state
    val stepSyncState: StateFlow<com.example.audio.StepSyncUiState> = audioEngine.stepSyncState
    val listenTogether: StateFlow<com.example.audio.ListenTogetherUiState> = listenTogetherManager.state
    val queueState: StateFlow<QueueState> = audioEngine.queueState
    val playbackPositionMs: StateFlow<Long> = audioEngine.positionMs
    val pendingPlaylistPickerTrack: StateFlow<Track?> = audioEngine.pendingPlaylistPickerTrack

    private val arriveSessionStore = ArriveSessionStore(application)
    private val skipMemoryStore = SkipMemoryStore(application)
    private val skipMemorySurpriseTrackIds = ConcurrentHashMap.newKeySet<String>()
    @Volatile
    private var skipMemoryIgnoreTrackId: String? = null
    private val _arriveSessionState = MutableStateFlow(ArriveSessionUiState())
    val arriveSessionState: StateFlow<ArriveSessionUiState> = _arriveSessionState.asStateFlow()
    private val _arrivePreviewState = MutableStateFlow(ArrivePreviewUiState())
    val arrivePreviewState: StateFlow<ArrivePreviewUiState> = _arrivePreviewState.asStateFlow()
    private var arriveTickJob: Job? = null
    private var arriveReplanJob: Job? = null
    private var arriveExtraPoolTracks: List<Track> = emptyList()
    private var arriveFadeOutTriggered: Boolean = false
    private var arrivePausedStartedAtMs: Long? = null
    private var arriveNeedsReplanAfterResume: Boolean = false
    private var cachedPlayCounts: Map<String, Int> = emptyMap()
    private var cachedMostPlayedTracks: List<Track> = emptyList()

    fun createListenTogetherRoom(duration: com.example.audio.ListenTogetherDuration) =
        listenTogetherManager.createRoom(duration)

    fun joinListenTogetherRoom(key: String) =
        listenTogetherManager.joinRoom(key)

    fun leaveListenTogetherRoom() =
        listenTogetherManager.leaveRoom()

    fun revokeListenTogetherRoom() =
        listenTogetherManager.revokeRoom()

    fun setListenTogetherSyncPaused(paused: Boolean) =
        listenTogetherManager.setSyncPaused(paused)

    fun setListenTogetherSharePlaylists(enabled: Boolean) =
        listenTogetherManager.setSharePlaylistsEnabled(enabled)

    fun savePartnerPlaylist(playlist: com.example.audio.SharedPartnerPlaylist, partnerName: String) {
        if (playlist.tracks.isEmpty()) return
        val fromLabel = partnerName.trim().ifBlank { "Partner" }
        val desc = playlist.description.ifBlank { "Shared by $fromLabel via Listen Together" }
        saveImportedPlaylist(playlist.name, desc, playlist.tracks)
    }

    fun clearListenTogetherMessages() =
        listenTogetherManager.clearErrorsAndNotices()

    private val _queueUndoEvent = MutableStateFlow<QueueRemovalUndo?>(null)
    val queueUndoEvent: StateFlow<QueueRemovalUndo?> = _queueUndoEvent.asStateFlow()

    fun clearPendingPlaylistPicker() = audioEngine.clearPendingPlaylistPicker()

    private val _updateState = MutableStateFlow(AppUpdateUiState())
    val updateState: StateFlow<AppUpdateUiState> = _updateState.asStateFlow()

    private val _homeState = MutableStateFlow(HomeUiState())
    val homeState: StateFlow<HomeUiState> = _homeState.asStateFlow()

    private val _discoverState = MutableStateFlow(DiscoverUiState())
    val discoverState: StateFlow<DiscoverUiState> = _discoverState.asStateFlow()
    private val _artistDetailState = MutableStateFlow<ArtistDetailUiState?>(null)
    val artistDetailState: StateFlow<ArtistDetailUiState?> = _artistDetailState.asStateFlow()
    private var artistDetailJob: Job? = null
    private var discoverLoadJob: Job? = null
    private var discoverDecadeJob: Job? = null

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    private val _lyricsState = MutableStateFlow(LyricsUiState())
    val lyricsState: StateFlow<LyricsUiState> = _lyricsState.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _onboardingResolved = MutableStateFlow(false)
    val onboardingResolved: StateFlow<Boolean> = _onboardingResolved.asStateFlow()

    private val _showArtistOnboarding = MutableStateFlow(false)
    val showArtistOnboarding: StateFlow<Boolean> = _showArtistOnboarding.asStateFlow()

    private val _showNameOnboarding = MutableStateFlow(false)
    val showNameOnboarding: StateFlow<Boolean> = _showNameOnboarding.asStateFlow()

    private val _artistSearchResults = MutableStateFlow<List<ArtistSuggestion>>(emptyList())
    val artistSearchResults: StateFlow<List<ArtistSuggestion>> = _artistSearchResults.asStateFlow()

    private val _isSearchingArtists = MutableStateFlow(false)
    val isSearchingArtists: StateFlow<Boolean> = _isSearchingArtists.asStateFlow()

    private val _smartDownloadReasons = MutableStateFlow<Map<String, String>>(emptyMap())
    val smartDownloadReasons: StateFlow<Map<String, String>> = _smartDownloadReasons.asStateFlow()

    private val _artistAvatars = MutableStateFlow<Map<String, String>>(emptyMap())
    val artistAvatars: StateFlow<Map<String, String>> = _artistAvatars.asStateFlow()

    private val _smartPlaylistConfigs = MutableStateFlow<Map<Long, SmartPlaylistConfig>>(emptyMap())
    val smartPlaylistConfigs: StateFlow<Map<Long, SmartPlaylistConfig>> = _smartPlaylistConfigs.asStateFlow()

    private val _smartArtistOptions = MutableStateFlow<List<SmartArtistOption>>(emptyList())
    val smartArtistOptions: StateFlow<List<SmartArtistOption>> = _smartArtistOptions.asStateFlow()

    private val _smartPlaylistPreview = MutableStateFlow<SmartPlaylistPreview?>(null)
    val smartPlaylistPreview: StateFlow<SmartPlaylistPreview?> = _smartPlaylistPreview.asStateFlow()

    private val _isGeneratingSmartPreview = MutableStateFlow(false)
    val isGeneratingSmartPreview: StateFlow<Boolean> = _isGeneratingSmartPreview.asStateFlow()

    private val _appCacheBytes = MutableStateFlow(0L)
    val appCacheBytes: StateFlow<Long> = _appCacheBytes.asStateFlow()

    private var smartPreviewJob: Job? = null

    private val artistAvatarSemaphore = Semaphore(6)
    private val inFlightArtistAvatars = ConcurrentHashMap.newKeySet<String>()

    private var searchJob: Job? = null
    private var artistSearchJob: Job? = null
    private var artistPlayJob: Job? = null
    private var lyricsJob: Job? = null
    private var similarQueueJob: Job? = null
    private var topUpQueueJob: Job? = null
    private val sessionPlayedTrackIds = java.util.Collections.synchronizedSet(LinkedHashSet<String>())
    private var updateDownloadJob: Job? = null
    private var homeFeedJob: Job? = null
    private var autoDownloadSyncJob: Job? = null

    private var homeRefreshSeed: Int = 0
    private var lastHomeTimeSlot: DayTimeSlot? = null
    private var lastHomeTasteFingerprint: String = ""
    private var tasteChangesSinceHomeRefresh: Int = 0

    // Internal playback origin & completion tracking for engagement weighting (never shown in UI)
    private val currentSessionId: Long = System.currentTimeMillis()
    private var pendingOriginTrackId: String? = null
    private var pendingOrigin: PlayOrigin = PlayOrigin.QUEUE
    private var activeTrackedTrack: Track? = null
    private var activeTrackedOrigin: PlayOrigin = PlayOrigin.QUEUE
    private var activeTrackedDurationMs: Long = 0L
    private var activeTrackedFinalized: Boolean = false

    init {
        listenTogetherManager.restoreSavedSessionIfAny()
        viewModelScope.launch {
            var initialized = false
            settings.collect { s ->
                repository.updateShortSongRule(s.hideShortSongsEnabled, s.minSongDurationMs)
                audioEngine.setShortSongRule(s.hideShortSongsEnabled, s.minSongDurationMs)
                if (initialized && !cloudSync.uiState.value.isSyncing) {
                    cloudSync.markSettingsDirty()
                }
                initialized = true
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            val s = prefs.settings.first()
            if (s.hideShortSongsEnabled) {
                repository.cleanupCachedShortSongs(s.minSongDurationMs)
            }
        }
        audioEngine.setOnTrackFinishedNaturallyListener { finishedTrack ->
            val current = activeTrackedTrack
            if (current != null && current.id == finishedTrack.id && !activeTrackedFinalized) {
                activeTrackedFinalized = true
                val origin = activeTrackedOrigin
                viewModelScope.launch(Dispatchers.IO) {
                    val isPrivate = settings.value.privateSession
                    val hourNow = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                    repository.recordPlayEngagement(
                        trackId = finishedTrack.id,
                        origin = origin,
                        playedFull = true,
                        earlySkip = false,
                        isFavorite = finishedTrack.id in likedTrackIds.value,
                        hourOfDay = hourNow,
                        sessionId = currentSessionId,
                        offlinePlay = finishedTrack.id in downloadedTrackIds.value,
                        privateSession = isPrivate,
                        artist = finishedTrack.artist,
                        secondsPlayed = ((finishedTrack.durationMs.takeIf { it > 0L } ?: 180_000L) / 1000L).toInt()
                    )
                    if (!isPrivate && settings.value.skipMemoryEnabled) {
                        skipMemoryStore.record(
                            trackId = finishedTrack.id,
                            title = finishedTrack.title,
                            artist = finishedTrack.artist,
                            slot = SkipMemoryTimeSlot.fromHour(hourNow),
                            isFullPlay = true
                        )
                    }
                    if (!isPrivate) {
                        scheduleAutoDownloadedSync()
                    }
                }
            }
        }
        audioEngine.setOnTrackStartedListener { track ->
            val previousTrack = activeTrackedTrack
            val previousOrigin = activeTrackedOrigin
            val previousDuration = activeTrackedDurationMs
            val previousFinalized = activeTrackedFinalized
            val previousPosition = audioEngine.positionMs.value

            val resolvedOrigin = if (pendingOriginTrackId == track.id) {
                pendingOriginTrackId = null
                pendingOrigin
            } else {
                PlayOrigin.QUEUE
            }
            activeTrackedTrack = track
            activeTrackedOrigin = resolvedOrigin
            activeTrackedDurationMs = track.durationMs
            activeTrackedFinalized = false
            synchronized(sessionPlayedTrackIds) {
                sessionPlayedTrackIds.add(track.id)
                if (sessionPlayedTrackIds.size > 150) {
                    val iter = sessionPlayedTrackIds.iterator()
                    if (iter.hasNext()) { iter.next(); iter.remove() }
                }
            }

            viewModelScope.launch(Dispatchers.IO) {
                val isPrivate = settings.value.privateSession
                val hourNow = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                if (previousTrack != null && !previousFinalized) {
                    val dur = previousDuration.takeIf { it > 0L }
                        ?: audioEngine.state.value.durationMs.takeIf { it > 0L }
                        ?: previousTrack.durationMs
                    val playedFull = dur > 0L && (previousPosition >= (dur * 0.80).toLong() || previousPosition >= dur - 8_000L)
                    val earlySkip = previousPosition < 30_000L && !playedFull
                    repository.recordPlayEngagement(
                        trackId = previousTrack.id,
                        origin = previousOrigin,
                        playedFull = playedFull,
                        earlySkip = earlySkip,
                        isFavorite = previousTrack.id in likedTrackIds.value,
                        hourOfDay = hourNow,
                        sessionId = currentSessionId,
                        offlinePlay = previousTrack.id in downloadedTrackIds.value,
                        privateSession = isPrivate,
                        artist = previousTrack.artist,
                        secondsPlayed = (previousPosition / 1000L).toInt().coerceAtLeast(0)
                    )
                    val ignoredId = skipMemoryIgnoreTrackId
                    if (ignoredId == previousTrack.id) {
                        skipMemoryIgnoreTrackId = null
                    } else if (!isPrivate && settings.value.skipMemoryEnabled && !listenTogether.value.isPaired) {
                        val slot = SkipMemoryTimeSlot.fromHour(hourNow)
                        when {
                            SkipMemoryEngine.isFullPlay(previousPosition, dur) -> {
                                skipMemoryStore.record(
                                    trackId = previousTrack.id,
                                    title = previousTrack.title,
                                    artist = previousTrack.artist,
                                    slot = slot,
                                    isFullPlay = true
                                )
                            }
                            SkipMemoryEngine.isEarlySkip(previousPosition, dur) -> {
                                skipMemoryStore.record(
                                    trackId = previousTrack.id,
                                    title = previousTrack.title,
                                    artist = previousTrack.artist,
                                    slot = slot,
                                    isFullPlay = false
                                )
                            }
                        }
                    }
                }
                repository.recordPlay(track, isPrivate)
                if (!isPrivate) {
                    prefs.recordFirstPlayIfUnset()
                    if (resolvedOrigin != PlayOrigin.DISCOVER) {
                        tasteChangesSinceHomeRefresh++
                    }
                    scheduleAutoDownloadedSync()
                }
            }
            loadLyricsForTrack(track)
            maybeTopUpSimilarQueue(track)
        }
        audioEngine.setOnTrackUnplayableListener { badTrack, wasActiveTrack ->
            // Stream/network errors must never be counted as user skips
            skipMemoryIgnoreTrackId = badTrack.id
            removeUnplayableTrackFromUi(badTrack.id, removeFromCurrentSearch = wasActiveTrack)
            if (_arriveSessionState.value.isActive) {
                scheduleArriveReplan(delayMs = 400L)
            }
        }
        audioEngine.setSkipMemoryShuffleOrderer { items ->
            if (!settings.value.skipMemoryEnabled) {
                items.shuffled()
            } else {
                val nowMs = System.currentTimeMillis()
                val slot = SkipMemoryTimeSlot.fromHour(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
                val res = SkipMemoryEngine.orderBySkipMemory(
                    items = items,
                    trackIdOf = { it.track.id },
                    entryProvider = { skipMemoryStore.get(it) },
                    slot = slot,
                    nowMs = nowMs
                )
                skipMemorySurpriseTrackIds.addAll(res.surpriseTrackIds)
                res.ordered
            }
        }
        audioEngine.setOnQueueLowListener { activeTrack ->
            maybeTopUpSimilarQueue(activeTrack)
        }
        restoreArriveSessionOnStartup()
        observeAudioPreferences()
        observeFavoriteArtistAvatars()
        observeTimeOfDayChanges()
        resolveFirstInstallOnboarding(application)
        syncDownloadPlaylistsOnStartup()
        loadAndRefreshSmartPlaylistsOnStartup()
        scheduleLibraryLanguageMigrationOnStartup()
        scheduleCacheMaintenanceOnStartup(application)
        RuntimeComponentsManager.getInstance(application).startBackgroundSync()
        loadHomeFeed()
        checkForAppUpdate()
    }

    private fun syncDownloadPlaylistsOnStartup() {
        viewModelScope.launch(Dispatchers.IO) {
            repository.migrateLegacySmartDownloadsPlaylistIfNeeded()
            val currentPrefs = prefs.settings.first()
            val downloaded = repository.getDownloadedTracksSnapshot()
            val manualTracks = downloaded.filter { it.id !in currentPrefs.autoDownloadedTrackIds }
            if (manualTracks.isNotEmpty()) {
                manualTracks.forEach { track ->
                    repository.addTrackToNamedPlaylist(
                        name = ShadeRepository.MANUAL_DOWNLOADS_PLAYLIST_NAME,
                        description = "Songs you downloaded for offline listening",
                        track = track
                    )
                }
            }
            _smartDownloadReasons.value = repository.getSmartDownloadReasons()
        }
    }

    private fun resolveFirstInstallOnboarding(application: Application) {
        viewModelScope.launch(Dispatchers.IO) {
            val initialSettings = prefs.settings.first()
            val hasSavedPrefs = prefs.hasAnySavedPreferences()
            val hasExistingData = repository.hasExistingUserData()
            val (firstInstallTime, lastUpdateTime) = runCatching {
                val info = application.packageManager.getPackageInfo(application.packageName, 0)
                info.firstInstallTime to info.lastUpdateTime
            }.getOrDefault(0L to 0L)

            val needsNameOnboarding = !PreferencesRepository.isValidUserName(initialSettings.userName)
            val shouldShow = if (needsNameOnboarding && !initialSettings.artistOnboardingCompleted) {
                true
            } else {
                TasteRecommendationEngine.shouldShowArtistOnboarding(
                    onboardingCompleted = initialSettings.artistOnboardingCompleted,
                    hasSavedPrefs = hasSavedPrefs,
                    hasExistingUserData = hasExistingData,
                    firstInstallTimeMs = firstInstallTime,
                    lastUpdateTimeMs = lastUpdateTime
                )
            }
            if (!shouldShow && !initialSettings.artistOnboardingCompleted) {
                prefs.setArtistOnboardingCompleted(true)
            }
            _showNameOnboarding.value = needsNameOnboarding
            _showArtistOnboarding.value = shouldShow
            _onboardingResolved.value = true
        }
    }

    fun completeNameOnboarding(name: String) {
        val clean = name.trim()
        if (!PreferencesRepository.isValidUserName(clean)) return
        viewModelScope.launch {
            if (prefs.setUserName(clean)) {
                _showNameOnboarding.value = false
            }
        }
    }

    fun updateUserName(name: String) {
        val clean = name.trim()
        if (!PreferencesRepository.isValidUserName(clean)) {
            showToast("Name must be 4 to 15 characters")
            return
        }
        viewModelScope.launch {
            if (prefs.setUserName(clean)) {
                showToast("Updated name to $clean")
            }
        }
    }

    fun completeArtistOnboarding(selectedArtists: List<String>) {
        viewModelScope.launch {
            prefs.setFavoriteArtists(selectedArtists)
            prefs.setArtistOnboardingCompleted(true)
            _showArtistOnboarding.value = false
            _artistSearchResults.value = emptyList()
            loadHomeFeed(forceRefresh = true, silent = false)
            if (selectedArtists.isNotEmpty()) {
                showToast("Tuned JellyBeat to ${selectedArtists.size} favorite artist${if (selectedArtists.size > 1) "s" else ""}")
            }
        }
    }

    fun skipArtistOnboarding() {
        viewModelScope.launch {
            prefs.setArtistOnboardingCompleted(true)
            _showArtistOnboarding.value = false
            _artistSearchResults.value = emptyList()
        }
    }

    fun searchArtistsForPicker(query: String) {
        val trimmed = query.trim()
        artistSearchJob?.cancel()
        if (trimmed.isEmpty()) {
            _artistSearchResults.value = emptyList()
            _isSearchingArtists.value = false
            return
        }
        val avatarMap = _artistAvatars.value
        val localMatches = TasteRecommendationEngine.curatedOnboardingArtists.filter {
            it.name.contains(trimmed, ignoreCase = true) || it.category.contains(trimmed, ignoreCase = true)
        }.map { item ->
            val cachedArt = avatarMap[item.name.lowercase(Locale.ROOT)].orEmpty()
            if (item.artworkUrl.isBlank() && cachedArt.isNotBlank()) item.copy(artworkUrl = cachedArt) else item
        }
        _artistSearchResults.value = localMatches
        artistSearchJob = viewModelScope.launch(Dispatchers.Default) {
            _isSearchingArtists.value = true
            delay(260L)
            val remote = repository.searchArtistSuggestions(trimmed)
            val discoveredAvatars = remote.mapNotNull { s ->
                s.artworkUrl.takeIf { it.isNotBlank() }?.let { s.name.lowercase(Locale.ROOT) to it }
            }
            if (discoveredAvatars.isNotEmpty()) {
                _artistAvatars.update { current -> current + discoveredAvatars }
            }
            val merged = (remote + localMatches).distinctBy { it.name.lowercase(Locale.ROOT) }
            _artistSearchResults.value = merged
            _isSearchingArtists.value = false
        }
    }

    fun clearArtistSearchResults() {
        artistSearchJob?.cancel()
        _artistSearchResults.value = emptyList()
        _isSearchingArtists.value = false
    }

    fun addFavoriteArtist(artistName: String) {
        val clean = artistName.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            prefs.addFavoriteArtist(clean)
            tasteChangesSinceHomeRefresh++
            loadHomeFeed(forceRefresh = true, silent = true)
            showToast("Added $clean to favorite artists")
        }
    }

    fun removeFavoriteArtist(artistName: String) {
        val clean = artistName.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            prefs.removeFavoriteArtist(clean)
            tasteChangesSinceHomeRefresh++
            loadHomeFeed(forceRefresh = true, silent = true)
            showToast("Removed $clean from favorite artists")
        }
    }

    private fun observeFavoriteArtistAvatars() {
        viewModelScope.launch {
            settings
                .map { it.favoriteArtists }
                .distinctUntilChanged()
                .collect { favorites ->
                    if (favorites.isNotEmpty()) {
                        preloadArtistAvatars(favorites)
                    }
                }
        }
        viewModelScope.launch {
            _showArtistOnboarding
                .collect { visible ->
                    if (visible) {
                        preloadArtistAvatars(TasteRecommendationEngine.curatedOnboardingArtists.map { it.name })
                    }
                }
        }
    }

    fun preloadArtistAvatars(artistNames: List<String>) {
        val currentMap = _artistAvatars.value
        val toFetch = artistNames
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase(Locale.ROOT) }
            .filter { name ->
                val key = name.lowercase(Locale.ROOT)
                currentMap[key].isNullOrBlank() && inFlightArtistAvatars.add(key)
            }
        if (toFetch.isEmpty()) return

        toFetch.forEach { name ->
            val key = name.lowercase(Locale.ROOT)
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    val url = artistAvatarSemaphore.withPermit {
                        repository.resolveArtistAvatar(name)
                    }
                    if (url.isNotBlank()) {
                        _artistAvatars.update { existing ->
                            if (existing[key] == url) existing else existing + (key to url)
                        }
                    }
                } finally {
                    inFlightArtistAvatars.remove(key)
                }
            }
        }
    }

    private fun observeAudioPreferences() {
        viewModelScope.launch {
            settings
                .map { s ->
                    listOf<Any>(
                        s.playbackSpeed,
                        s.eqEnabled,
                        s.eqBandGainsMb,
                        s.extraBassPercent,
                        s.skipSponsorSegments,
                        s.streamingQuality,
                        s.dataSaverEnabled,
                        s.loudnessNormMode,
                        s.loudnessTargetLevel,
                        s.loudnessPreAnalyzeNext,
                        s.stepSyncSpeedNudgeEnabled
                    )
                }
                .distinctUntilChanged()
                .collectLatest {
                    val s = settings.value
                    audioEngine.setPlaybackSpeed(s.playbackSpeed)
                    audioEngine.applyEqualizer(s.eqEnabled, s.eqBandGainsMb, s.extraBassPercent)
                    audioEngine.setSkipSponsorSegments(s.skipSponsorSegments)
                    audioEngine.setStreamingPreferences(s.streamingQuality, s.dataSaverEnabled)
                    audioEngine.setConstantVolumePreferences(
                        mode = LoudnessNormalizationMode.fromId(s.loudnessNormMode),
                        targetLevel = LoudnessTargetLevel.fromId(s.loudnessTargetLevel),
                        preAnalyzeNext = s.loudnessPreAnalyzeNext
                    )
                    audioEngine.setStepSyncSpeedNudgeEnabled(s.stepSyncSpeedNudgeEnabled)
                }
        }
    }

    fun setLoudnessNormMode(mode: String) = viewModelScope.launch {
        prefs.setLoudnessNormMode(mode)
    }

    fun setStepSyncEnabled(enabled: Boolean): Boolean = audioEngine.setStepSyncEnabled(enabled)

    fun reportStepSyncPermissionDenied() {
        audioEngine.reportStepSyncPermissionDenied()
    }

    fun clearStepSyncStatusMessage() {
        audioEngine.clearStepSyncStatusMessage()
    }

    fun setStepSyncSpeedNudgeEnabled(enabled: Boolean) = viewModelScope.launch {
        prefs.setStepSyncSpeedNudgeEnabled(enabled)
        audioEngine.setStepSyncSpeedNudgeEnabled(enabled)
    }

    fun selectStepSyncPlaylist(playlistId: Long?, playlistName: String?) {
        val tracks = if (playlistId != null) playlistTracks.value[playlistId].orEmpty() else emptyList()
        audioEngine.setStepSyncPlaylistSource(playlistId, playlistName, tracks)
    }

    fun clearBpmCache() {
        audioEngine.clearBpmCache()
    }

    fun getBpmCacheStats(): Pair<Int, Long> = audioEngine.getBpmCacheStats()

    fun setLoudnessTargetLevel(level: String) = viewModelScope.launch {
        prefs.setLoudnessTargetLevel(level)
    }

    fun setLoudnessPreAnalyzeNext(enabled: Boolean) = viewModelScope.launch {
        prefs.setLoudnessPreAnalyzeNext(enabled)
    }

    fun getLoudnessCacheStats(): Pair<Int, Long> = audioEngine.getLoudnessCacheStats()

    fun clearLoudnessCache() {
        audioEngine.clearLoudnessCache()
        showToast("Loudness cache cleared")
    }

    private fun scheduleCacheMaintenanceOnStartup(application: Application) {
        viewModelScope.launch(Dispatchers.IO) {
            // Brief yield so audio cache finishes initializing and startup stays instant
            delay(4_000L)
            CacheMaintenanceManager.runDailyMaintenanceIfDue(application, audioEngine)
            _appCacheBytes.value = CacheMaintenanceManager.computeTotalCacheBytes(application)
        }
    }

    fun refreshAppCacheSize() {
        viewModelScope.launch(Dispatchers.IO) {
            _appCacheBytes.value = CacheMaintenanceManager.computeTotalCacheBytes(getApplication())
        }
    }

    fun clearAppCache() {
        viewModelScope.launch {
            val remaining = CacheMaintenanceManager.clearAllAppCache(getApplication(), audioEngine)
            _appCacheBytes.value = remaining
            showToast("Cache cleared (downloads & playlists preserved)")
        }
    }

    fun setStreamingQuality(quality: String) = viewModelScope.launch {
        prefs.setStreamingQuality(quality)
        val label = when (quality.lowercase()) {
            "low" -> "Low (Data Saver)"
            "medium" -> "Medium (128 kbps)"
            "auto" -> "Auto"
            else -> "High (Best)"
        }
        showToast("Streaming quality set to $label")
    }

    fun setDataSaverEnabled(enabled: Boolean) = viewModelScope.launch {
        prefs.setDataSaverEnabled(enabled)
        showToast(if (enabled) "Data Saver Mode enabled" else "Data Saver Mode disabled")
    }

    private fun observeTimeOfDayChanges() {
        viewModelScope.launch {
            while (isActive) {
                delay(60_000L)
                val currentSlot = DayTimeSlot.fromHour()
                if (lastHomeTimeSlot != null && lastHomeTimeSlot != currentSlot) {
                    loadHomeFeed(forceRefresh = false, silent = true)
                }
            }
        }
    }

    fun refreshHomeIfNeeded() {
        val currentSettings = settings.value
        if (currentSettings.autoDownloadPlaylistEnabled &&
            currentSettings.lastSmartDownloadSyncDayKey != TasteRecommendationEngine.todayDayKey()
        ) {
            scheduleAutoDownloadedSync(immediate = true)
        }
        if (homeFeedJob?.isActive == true) return
        val currentSlot = DayTimeSlot.fromHour()
        val timeChanged = lastHomeTimeSlot != null && lastHomeTimeSlot != currentSlot
        val threshold = if (listeningStats.value.totalPlays <= 3) 1 else 2
        val tasteChanged = tasteChangesSinceHomeRefresh >= threshold
        if (timeChanged || tasteChanged) {
            loadHomeFeed(forceRefresh = false, silent = true)
        }
    }

    fun loadHomeFeed(forceRefresh: Boolean = false, silent: Boolean = false) {
        if (forceRefresh) {
            homeRefreshSeed++
        }
        homeFeedJob?.cancel()
        homeFeedJob = viewModelScope.launch(Dispatchers.Default) {
            val timeSlot = DayTimeSlot.fromHour()
            val currentPrefs = prefs.settings.first()
            val cachedAutoPlaylists = repository.getCachedAutoPlaylists().values
                .map { it.playlist }
                .mapNotNull { pl ->
                    val kept = FeedTrackFilter.filterTracks(pl.tracks)
                    if (kept.isEmpty()) null else pl.copy(tracks = kept)
                }
            val taste = repository.getTasteProfile(timeSlot, currentPrefs.favoriteArtists)
            val meta = TasteRecommendationEngine.buildDaylistMetadata(timeSlot, taste)

            _homeState.update {
                it.copy(
                    greeting = meta.greeting,
                    daylistTitle = meta.title,
                    daylistSubtitle = meta.subtitle,
                    daylistBadge = meta.badgeText,
                    suggestedPlaylists = it.suggestedPlaylists.ifEmpty { cachedAutoPlaylists },
                    isLoading = if ((silent || cachedAutoPlaylists.isNotEmpty()) && it.shelves.isNotEmpty()) false else true,
                    errorMessage = null
                )
            }

            val seed = homeRefreshSeed

            val (dayTracks, shelves, suggestedPlaylists) = coroutineScope {
                val daylistQueries = TasteRecommendationEngine.daylistQueries(timeSlot, taste, seed)
                val dayQueryDeferred = async {
                    repository.fetchInterleavedTracks(daylistQueries, perQueryLimit = 8, totalLimit = 14)
                }
                val daySimilarDeferred = taste.topSeedTracks.firstOrNull()?.let { seedTrack ->
                    async {
                        runCatching { repository.fetchSimilarTracks(seedTrack, 12) }.getOrDefault(emptyList())
                    }
                }

                val shelvesDeferred = async {
                    buildHomeShelves(taste, currentPrefs.favoriteArtists, seed)
                }

                val suggestedDeferred = async {
                    buildDailySuggestedPlaylists(taste, currentPrefs, seed)
                }

                val rawDayQuery = filterAllowed(dayQueryDeferred.await())
                val rawDaySimilar = filterAllowed(daySimilarDeferred?.await().orEmpty())
                val mergedDayTracks = mergePreferFresh(
                    primary = rawDaySimilar,
                    secondary = rawDayQuery,
                    recentIds = taste.recentTrackIds,
                    limit = 14
                )

                Triple(mergedDayTracks, shelvesDeferred.await(), suggestedDeferred.await())
            }

            if (settings.value.autoDownloadPlaylistEnabled) {
                scheduleAutoDownloadedSync(immediate = false)
            }

            lastHomeTimeSlot = timeSlot
            lastHomeTasteFingerprint = taste.fingerprint
            tasteChangesSinceHomeRefresh = 0

            val offlineFallback = if (dayTracks.isEmpty() || shelves.isEmpty()) {
                FeedTrackFilter.filterTracks(repository.getDownloadedTracksSnapshot())
            } else {
                emptyList()
            }
            val filteredSuggestedPlaylists = suggestedPlaylists.mapNotNull { pl ->
                val kept = FeedTrackFilter.filterTracks(pl.tracks)
                if (kept.isEmpty()) null else pl.copy(tracks = kept)
            }
            _homeState.update { current ->
                val effectiveDaylist = when {
                    dayTracks.isNotEmpty() -> dayTracks
                    current.daylistTracks.isNotEmpty() -> current.daylistTracks
                    else -> offlineFallback.take(14)
                }
                val effectiveShelves = when {
                    shelves.isNotEmpty() -> shelves
                    current.shelves.isNotEmpty() -> current.shelves
                    offlineFallback.isNotEmpty() -> listOf(
                        HomeShelf(
                            title = "Available Offline",
                            subtitle = "Your downloaded songs ready without internet",
                            tracks = offlineFallback
                        )
                    )
                    else -> emptyList()
                }
                current.copy(
                    daylistTracks = effectiveDaylist,
                    shelves = effectiveShelves,
                    suggestedPlaylists = filteredSuggestedPlaylists.ifEmpty { current.suggestedPlaylists },
                    isLoading = false,
                    errorMessage = if (effectiveDaylist.isEmpty() && effectiveShelves.isEmpty()) {
                        "Unable to reach music catalog. Check your internet connection or play Downloads / Local Files."
                    } else null
                )
            }
        }
    }

    private suspend fun buildHomeShelves(
        taste: UserTasteProfile,
        favoriteArtists: List<String>,
        seed: Int
    ): List<HomeShelf> = coroutineScope {
        val regionalSpecs = TasteRecommendationEngine.regionalFirstTimeShelfSpecs(seed)
        val trendingSpec = TasteRecommendationEngine.trendingPopularShelfSpec(seed)
        val activeFestival = FestiveCalendarEngine.getActiveFestival(daySeed = seed)

        val festiveDeferred = activeFestival?.let { festival ->
            async {
                val tracks = filterAllowed(
                    repository.fetchInterleavedTracks(festival.queries, perQueryLimit = 8, totalLimit = 14)
                )
                if (tracks.isNotEmpty()) {
                    HomeShelf(
                        title = festival.title,
                        subtitle = festival.subtitle,
                        tracks = tracks,
                        badgeText = festival.badgeText,
                        isFestive = true
                    )
                } else null
            }
        }

        val trendingDeferred = async {
            val tracks = filterAllowed(
                repository.fetchInterleavedTracks(trendingSpec.queries, perQueryLimit = 8, totalLimit = 14)
            )
            if (tracks.isNotEmpty()) HomeShelf(trendingSpec.title, trendingSpec.subtitle, tracks) else null
        }

        // First-time experience: festive (when active) + trending + regional Bangladesh & India songs
        if (!taste.hasTasteData) {
            val regionalShelves = regionalSpecs.map { spec ->
                async {
                    val tracks = filterAllowed(
                        repository.fetchInterleavedTracks(spec.queries, perQueryLimit = 8, totalLimit = 14)
                    )
                    if (tracks.isNotEmpty()) HomeShelf(spec.title, spec.subtitle, tracks) else null
                }
            }.awaitAll().filterNotNull()
            return@coroutineScope buildList {
                festiveDeferred?.await()?.let(::add)
                trendingDeferred.await()?.let(::add)
                addAll(regionalShelves)
            }
        }

        // Taste-driven experience: prioritizes user-selected favorite artists + listening history
        val prioritizedArtists = (favoriteArtists + taste.topArtists)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
        val primaryArtist = prioritizedArtists.firstOrNull()
        val secondaryArtist = prioritizedArtists.getOrNull(1)
        val topGenre = taste.topGenres.firstOrNull()
        val seedTracks = taste.topSeedTracks

        // Shelf 1: Made For Your Taste / From Your Favorite Artists
        val madeForYouDeferred = async {
            val similarBuckets = seedTracks.take(2).map { seedTrack ->
                async {
                    runCatching { repository.fetchSimilarTracks(seedTrack, 12) }.getOrDefault(emptyList())
                }
            }.awaitAll().flatten()

            val artistQueries = prioritizedArtists.take(4).map { "$it top songs" to "IN" }
            val artistTracks = repository.fetchInterleavedTracks(artistQueries, perQueryLimit = 6, totalLimit = 14)

            val combined = mergePreferFresh(
                primary = filterAllowed(artistTracks),
                secondary = filterAllowed(similarBuckets),
                recentIds = taste.recentTrackIds,
                limit = 14
            )
            if (combined.isNotEmpty()) {
                val inspiredBy = prioritizedArtists.take(3).joinToString(", ")
                HomeShelf(
                    title = if (favoriteArtists.isNotEmpty()) "From Your Favorite Artists" else "Made For Your Taste",
                    subtitle = if (inspiredBy.isNotBlank()) "Top songs & picks from $inspiredBy" else "Personalized from your listening",
                    tracks = combined
                )
            } else null
        }

        // Shelf 2: Spotlight for Top Selected / Listened Artist
        val artistSpotlightDeferred = primaryArtist?.let { artist ->
            async {
                val relatedFromSeed = seedTracks.firstOrNull {
                    it.artist.contains(artist, ignoreCase = true)
                }?.let { matchingSeed ->
                    runCatching { repository.fetchSimilarTracks(matchingSeed, 14) }.getOrDefault(emptyList())
                }.orEmpty()

                val directTracks = repository.searchMusic("$artist songs", 12, "IN")
                val combined = mergePreferFresh(
                    primary = filterAllowed(directTracks),
                    secondary = filterAllowed(relatedFromSeed),
                    recentIds = taste.recentTrackIds,
                    limit = 14
                )
                if (combined.isNotEmpty()) {
                    val isPicked = favoriteArtists.any { it.equals(artist, ignoreCase = true) }
                    HomeShelf(
                        title = if (isPicked) "Because You Picked $artist" else "Because You Listen To $artist",
                        subtitle = "Top songs & similar tracks matching your vibe",
                        tracks = combined
                    )
                } else null
            }
        }

        // Shelf 3: Second favorite artist (always shown if >= 2 artists) or favorite genre
        val tasteExpansionDeferred = when {
            secondaryArtist != null && (taste.isEstablished || favoriteArtists.size >= 2) -> async {
                val secondarySeed = seedTracks.firstOrNull {
                    it.artist.contains(secondaryArtist, ignoreCase = true)
                }
                val similar = secondarySeed?.let {
                    runCatching { repository.fetchSimilarTracks(it, 12) }.getOrDefault(emptyList())
                }.orEmpty()
                val direct = repository.searchMusic("$secondaryArtist songs", 12, "IN")
                val combined = mergePreferFresh(
                    primary = filterAllowed(direct),
                    secondary = filterAllowed(similar),
                    recentIds = taste.recentTrackIds,
                    limit = 14
                )
                if (combined.isNotEmpty()) {
                    HomeShelf(
                        title = "More From $secondaryArtist",
                        subtitle = "Popular tracks & similar vibe",
                        tracks = combined
                    )
                } else null
            }
            taste.isEstablished && topGenre != null -> async {
                val tracks = filterAllowed(
                    repository.fetchInterleavedTracks(
                        listOf("$topGenre hits" to "IN", "$topGenre Bangla Hindi" to "IN"),
                        perQueryLimit = 8,
                        totalLimit = 14
                    )
                )
                if (tracks.isNotEmpty()) {
                    HomeShelf(
                        title = "$topGenre You'll Love",
                        subtitle = "Curated around your top genre",
                        tracks = tracks
                    )
                } else null
            }
            else -> null
        }

        val regionalDeferreds = regionalSpecs.take(2).map { spec ->
            async {
                val tracks = filterAllowed(
                    repository.fetchInterleavedTracks(spec.queries, perQueryLimit = 7, totalLimit = 12)
                )
                if (tracks.isNotEmpty()) HomeShelf(spec.title, spec.subtitle, tracks) else null
            }
        }

        buildList {
            festiveDeferred?.await()?.let(::add)
            madeForYouDeferred.await()?.let(::add)
            trendingDeferred.await()?.let(::add)
            artistSpotlightDeferred?.await()?.let(::add)
            tasteExpansionDeferred?.await()?.let(::add)
            regionalDeferreds.awaitAll().filterNotNull().forEach(::add)
        }
    }

    /**
     * Combines track pools while deduplicating by ID and normalized title, putting fresh
     * unplayed tracks first so recommendations keep feeling new and relevant.
     */
    private fun mergePreferFresh(
        primary: List<Track>,
        secondary: List<Track>,
        recentIds: Set<String>,
        limit: Int
    ): List<Track> {
        val seenIds = mutableSetOf<String>()
        val seenTitles = mutableSetOf<String>()
        val fresh = mutableListOf<Track>()
        val familiar = mutableListOf<Track>()

        fun accept(track: Track) {
            val titleKey = track.title.lowercase().replace(Regex("""\([^)]*\)|\[[^\]]*]"""), "").trim()
            if (track.id in seenIds || titleKey.isBlank() || titleKey in seenTitles) return
            seenIds.add(track.id)
            seenTitles.add(titleKey)
            if (track.id in recentIds) {
                familiar.add(track)
            } else {
                fresh.add(track)
            }
        }

        var i = 0
        while (i < maxOf(primary.size, secondary.size)) {
            if (i < primary.size) accept(primary[i])
            if (i < secondary.size) accept(secondary[i])
            i++
        }

        return (fresh + familiar).take(limit)
    }

    private fun filterAllowed(tracks: List<Track>): List<Track> {
        val blocked = blockedArtists.value.map { it.artistNameLower }.toSet()
        val disliked = settings.value.blockedSmartTrackIds
        val unplayable = audioEngine.unplayableTrackIds.value
        val skipExplicit = settings.value.skipExplicit
        return tracks.filter { t ->
            FeedTrackFilter.isAllowedInFeed(t) &&
                t.id !in unplayable &&
                t.id !in disliked &&
                (!skipExplicit || !t.isExplicit) &&
                t.artist.lowercase() !in blocked
        }
    }

    /**
     * Marks a song as disliked ("Not interested") so the app will not suggest or auto-download it again.
     * Also removes it from Home/Suggested Playlists immediately, removes it from [removeFromPlaylistId]
     * if provided, and skips to the next song if it is currently playing.
     */
    fun reportWrongTrackLanguage(track: Track, language: TrackLanguage) {
        viewModelScope.launch {
            repository.setManualTrackLanguage(track, language)
            // Immediately enforce hard language filter on any open language playlists
            _homeState.update { home ->
                val updatedPlaylists = home.suggestedPlaylists.mapNotNull { pl ->
                    val reqLang = pl.requiredLanguage
                    if (reqLang == null) {
                        pl
                    } else if (language != reqLang) {
                        val kept = pl.tracks.filterNot { it.id == track.id }
                        if (kept.isEmpty()) null else pl.copy(tracks = kept)
                    } else {
                        pl.copy(
                            tracks = pl.tracks.map { t ->
                                if (t.id == track.id) {
                                    t.copy(
                                        language = language,
                                        languageConfidence = 1.0f,
                                        languageSource = LanguageSource.MANUAL
                                    )
                                } else t
                            }
                        )
                    }
                }
                home.copy(suggestedPlaylists = updatedPlaylists)
            }
            showToast("Language set to ${language.displayName} for \"${track.title}\"")
        }
    }

    private fun scheduleLibraryLanguageMigrationOnStartup() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                repository.runLibraryLanguageMigration(dryRun = false, fetchOnlineLyrics = false)
            }
        }
    }

    fun dislikeTrack(track: Track, removeFromPlaylistId: Long? = null) {
        viewModelScope.launch {
            prefs.blockSmartTrack(track.id, track.title, track.artist, track.artworkUrl)
            repository.markDislikedTrackAdded(track.id)
            if (track.id in likedTrackIds.value) {
                repository.toggleLike(track, isCurrentlyLiked = true)
            }
            if (removeFromPlaylistId != null) {
                repository.removeTrackFromPlaylist(removeFromPlaylistId, track.id)
            }
            // Immediately remove from Home feed, Daylist, and all Suggested Playlists
            _homeState.update { home ->
                val updatedDaylist = home.daylistTracks.filterNot { it.id == track.id }
                val updatedShelves = home.shelves.mapNotNull { shelf ->
                    val kept = shelf.tracks.filterNot { it.id == track.id }
                    if (kept.isEmpty()) null else shelf.copy(tracks = kept)
                }
                val updatedPlaylists = home.suggestedPlaylists.mapNotNull { pl ->
                    val kept = pl.tracks.filterNot { it.id == track.id }
                    if (kept.isEmpty()) null else pl.copy(tracks = kept)
                }
                home.copy(
                    daylistTracks = updatedDaylist,
                    shelves = updatedShelves,
                    suggestedPlaylists = updatedPlaylists
                )
            }
            if (playback.value.currentTrack?.id == track.id) {
                audioEngine.skipNext()
            }
            removeTrackFromDiscoverUi(track.id)
            showToast(
                if (removeFromPlaylistId != null) {
                    "Removed & won't suggest \"${track.title}\""
                } else {
                    "Won't suggest \"${track.title}\""
                }
            )
        }
    }

    /**
     * For Search results: never pre-hide tracks that failed earlier — if the user searches
     * again, the song remains visible until an explicit attempt to load it fails.
     */
    private fun filterAllowedForSearch(tracks: List<Track>): List<Track> {
        val blocked = blockedArtists.value.map { it.artistNameLower }.toSet()
        val skipExplicit = settings.value.skipExplicit
        return tracks.filter { t ->
            (!skipExplicit || !t.isExplicit) &&
                t.artist.lowercase() !in blocked
        }
    }

    private fun removeUnplayableTrackFromUi(trackId: String, removeFromCurrentSearch: Boolean) {
        // Always remove unplayable songs from the Home page
        _homeState.update { home ->
            val updatedDaylist = home.daylistTracks.filterNot { it.id == trackId }
            val updatedShelves = home.shelves.mapNotNull { shelf ->
                val filtered = shelf.tracks.filterNot { it.id == trackId }
                if (filtered.isEmpty()) null else shelf.copy(tracks = filtered)
            }
            home.copy(daylistTracks = updatedDaylist, shelves = updatedShelves)
        }
        // Only hide from the active Search list if this track just actually failed to load;
        // searching again will still show it until it fails to load.
        if (removeFromCurrentSearch) {
            _searchState.update { search ->
                search.copy(musicResults = search.musicResults.filterNot { it.id == trackId })
            }
        }
    }

    // ---- Search ----

    fun loadSearchHistoryIfNeeded() {
        if (_searchState.value.recentSearches.isNotEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val loaded = searchHistoryStore.loadAll()
            _searchState.update { it.copy(recentSearches = loaded) }
        }
    }

    fun selectSearchFilter(chip: SearchFilterChip) {
        _searchState.update { it.copy(selectedFilter = chip, isTypingSuggestions = false) }
    }

    fun toggleSearchPrivateMode() {
        _searchState.update { it.copy(privateSearchMode = !it.privateSearchMode) }
    }

    fun removeSearchHistoryItem(query: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val updated = searchHistoryStore.remove(query)
            _searchState.update { it.copy(recentSearches = updated) }
        }
    }

    fun clearSearchHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            val updated = searchHistoryStore.clear()
            _searchState.update { it.copy(recentSearches = updated) }
        }
    }

    private fun recordSearchHistoryIfAllowed(query: String, filter: SearchFilterChip) {
        val s = settings.value
        if (!s.saveSearchHistory || s.privateSession || _searchState.value.privateSearchMode) return
        val clean = query.trim()
        if (clean.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val updated = searchHistoryStore.record(clean, filter.name)
            _searchState.update { it.copy(recentSearches = updated) }
        }
    }

    fun updateSearchQuery(query: String) {
        val editableQuery = InputSanitizer.sanitizeEditableText(query, maxLength = 120)
        val clean = InputSanitizer.sanitizeText(editableQuery, maxLength = 120, fallback = "")
        val s = settings.value
        val allowHistorySuggestions = s.saveSearchHistory && !s.privateSession && !_searchState.value.privateSearchMode
        val offlinePool = (downloadedTracks.value + localTracks.value + likedTracks.value + recentHistory.value).distinctBy { it.id }

        if (clean.isBlank()) {
            searchJob?.cancel()
            _searchState.update {
                it.copy(
                    query = editableQuery,
                    isTypingSuggestions = false,
                    suggestions = emptyList(),
                    musicResults = emptyList(),
                    artistResults = emptyList(),
                    albumResults = emptyList(),
                    playlistResults = emptyList(),
                    downloadedResults = emptyList(),
                    localResults = emptyList(),
                    likedResults = emptyList(),
                    isOfflineFallback = false,
                    isLoading = false,
                    hasSearched = false
                )
            }
            return
        }

        // Instant autocomplete suggestions + instant offline results on every keystroke (0ms)
        val liveSuggestions = OfflineSearchEngine.buildSuggestions(
            query = clean,
            history = _searchState.value.recentSearches,
            offlineTracks = offlinePool,
            playlists = playlists.value,
            dislikedTrackIds = s.blockedSmartTrackIds,
            useHistory = allowHistorySuggestions
        )
        val dlHits = OfflineSearchEngine.searchTracksOffline(clean, downloadedTracks.value)
        val localHits = OfflineSearchEngine.searchTracksOffline(clean, localTracks.value)
        val likedHits = OfflineSearchEngine.searchTracksOffline(clean, likedTracks.value)
        val plHits = OfflineSearchEngine.searchPlaylistsOffline(clean, playlists.value, playlistTracks.value)

        _searchState.update {
            it.copy(
                query = editableQuery,
                isTypingSuggestions = true,
                suggestions = liveSuggestions,
                downloadedResults = dlHits,
                localResults = localHits,
                likedResults = likedHits,
                playlistResults = plHits
            )
        }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(360L)
            executeSearch(clean, saveToHistory = false)
        }
    }

    fun submitSearch(explicitQuery: String? = null) {
        val q = InputSanitizer.sanitizeText(explicitQuery ?: _searchState.value.query, maxLength = 120, fallback = "")
        if (q.isBlank()) return
        _searchState.update { it.copy(query = q, isTypingSuggestions = false) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            executeSearch(q, saveToHistory = true)
        }
    }

    fun playSearchSong(track: Track, resultList: List<Track>) {
        recordSearchHistoryIfAllowed(_searchState.value.query, _searchState.value.selectedFilter)
        pendingOriginTrackId = track.id
        pendingOrigin = PlayOrigin.SEARCH
        artistPlayJob?.cancel()
        similarQueueJob?.cancel()
        topUpQueueJob?.cancel()
        // Start playback immediately with ONLY the tapped song (preserving any manually queued
        // PLAY_NEXT / USER_QUEUE tracks ahead of incoming auto-added radio recommendations).
        audioEngine.playSearchSeedPreservingManualQueue(track, sourceLabel = "Search Radio")
        if (track.source == TrackSource.MUSIC_CATALOG) {
            buildSimilarQueueForTrack(track)
        }
    }

    private suspend fun executeSearch(query: String, saveToHistory: Boolean) {
        if (saveToHistory) {
            recordSearchHistoryIfAllowed(query, _searchState.value.selectedFilter)
        }
        val dlHits = OfflineSearchEngine.searchTracksOffline(query, downloadedTracks.value)
        val localHits = OfflineSearchEngine.searchTracksOffline(query, localTracks.value)
        val likedHits = OfflineSearchEngine.searchTracksOffline(query, likedTracks.value)
        val plHits = OfflineSearchEngine.searchPlaylistsOffline(query, playlists.value, playlistTracks.value)

        _searchState.update {
            it.copy(
                isLoading = true,
                hasSearched = true,
                isTypingSuggestions = false,
                downloadedResults = dlHits,
                localResults = localHits,
                likedResults = likedHits,
                playlistResults = plHits
            )
        }

        val (onlineSongs, onlineArtists) = coroutineScope {
            val songsDef = async(Dispatchers.IO) {
                runCatching { filterAllowedForSearch(repository.searchMusic(query, 30)) }.getOrDefault(emptyList())
            }
            val artistsDef = async(Dispatchers.IO) {
                runCatching { repository.searchArtistSuggestions(query).take(8) }.getOrDefault(emptyList())
            }
            songsDef.await() to artistsDef.await()
        }

        val offlineCombined = (dlHits + localHits + likedHits).distinctBy { it.id }
        val isOfflineFallback = onlineSongs.isEmpty() && offlineCombined.isNotEmpty()
        val combinedSongs = if (onlineSongs.isNotEmpty()) {
            onlineSongs
        } else {
            offlineCombined
        }

        val artistItems = onlineArtists.map { a ->
            SearchArtistResult(name = a.name, artworkUrl = a.artworkUrl, subtitle = "Artist")
        }.ifEmpty {
            combinedSongs
                .map { it.artist.trim() to it.artworkUrl }
                .filter { it.first.isNotBlank() }
                .distinctBy { it.first.lowercase() }
                .take(6)
                .map { (name, art) -> SearchArtistResult(name = name, artworkUrl = art, subtitle = "Artist") }
        }

        val albumItems = OfflineSearchEngine.deriveAlbumsFromTracks(combinedSongs + offlineCombined, query)

        _searchState.update {
            it.copy(
                musicResults = combinedSongs,
                artistResults = artistItems,
                albumResults = albumItems,
                playlistResults = plHits,
                downloadedResults = dlHits,
                localResults = localHits,
                likedResults = likedHits,
                isOfflineFallback = isOfflineFallback,
                isLoading = false,
                hasSearched = true
            )
        }
    }

    // ---- Lyrics ----

    private fun loadLyricsForTrack(track: Track) {
        lyricsJob?.cancel()
        _lyricsState.value = LyricsUiState(trackId = track.id, isLoading = true)
        lyricsJob = viewModelScope.launch {
            val found = repository.fetchLyrics(track)
            _lyricsState.value = LyricsUiState(
                trackId = track.id,
                isLoading = false,
                lyrics = found,
                notFound = found == null
            )
            // Silently prefetch lyrics for the next track in the queue so it displays in 0ms on advance
            val snap = playback.value
            val nextTrack = snap.queue.getOrNull(snap.currentIndex + 1)
            if (nextTrack != null && nextTrack.id != track.id) {
                runCatching { repository.fetchLyrics(nextTrack) }
            }
        }
    }

    // ---- Playback Controls ----

    fun playTrack(
        track: Track,
        contextQueue: List<Track> = listOf(track),
        origin: PlayOrigin = PlayOrigin.QUEUE
    ) {
        if (track.unavailableOnDevice) return
        pendingOriginTrackId = track.id
        pendingOrigin = origin
        artistPlayJob?.cancel()
        // Never drop the song the user explicitly clicked; filter only the surrounding queue tracks.
        val allowedOthers = filterAllowed(contextQueue)
            .filterNot { it.id == track.id || it.unavailableOnDevice }
        val initialQueue = listOf(track) + allowedOthers
        audioEngine.playQueue(initialQueue, startIndex = 0, userInitiated = true)
        if (track.source == TrackSource.MUSIC_CATALOG) {
            buildSimilarQueueForTrack(track)
        }
    }

    fun toggleFavoriteArtist(artistName: String) {
        val clean = artistName.trim()
        if (clean.isBlank()) return
        val isAlreadyChosen = settings.value.favoriteArtists.any { it.equals(clean, ignoreCase = true) }
        if (isAlreadyChosen) {
            removeFavoriteArtist(clean)
        } else {
            addFavoriteArtist(clean)
        }
    }

    fun closeArtistDetail() {
        artistDetailJob?.cancel()
        _artistDetailState.value = null
    }

    fun openArtistDetail(artistName: String) {
        val cleanArtist = artistName.trim()
        if (cleanArtist.isEmpty()) return

        artistDetailJob?.cancel()

        fun matchesArtistStrict(track: Track): Boolean {
            val extracted = TasteRecommendationEngine.extractArtists(track.artist)
            return extracted.any { token ->
                token.equals(cleanArtist, ignoreCase = true) ||
                    (cleanArtist.length >= 4 && token.contains(cleanArtist, ignoreCase = true))
            } || track.artist.equals(cleanArtist, ignoreCase = true)
        }

        val existingAvatar = artistAvatars.value[cleanArtist.lowercase()].orEmpty()
        val cachedPool = (
            likedTracks.value +
                downloadedTracks.value +
                recentHistory.value +
                homeState.value.daylistTracks +
                homeState.value.shelves.flatMap { it.tracks } +
                homeState.value.suggestedPlaylists.flatMap { it.tracks } +
                discoverState.value.sections.flatMap { it.tracks } +
                searchState.value.musicResults
            ).distinctBy { it.id }
            .filter { matchesArtistStrict(it) }

        val initialArt = existingAvatar.ifBlank {
            cachedPool.firstOrNull { it.artworkUrl.isNotBlank() }?.artworkUrl.orEmpty()
        }

        _artistDetailState.value = ArtistDetailUiState(
            artistName = cleanArtist,
            artworkUrl = initialArt,
            tracks = cachedPool,
            isLoading = true,
            errorMessage = null
        )

        artistDetailJob = viewModelScope.launch {
            val (onlineRaw, resolvedAvatar) = withContext(Dispatchers.IO) {
                coroutineScope {
                    val songsDef = async {
                        runCatching { repository.searchMusic(cleanArtist, limit = 30) }
                            .getOrDefault(emptyList())
                    }
                    val avatarDef = async {
                        if (existingAvatar.isNotBlank()) existingAvatar
                        else runCatching { repository.resolveArtistAvatar(cleanArtist) }.getOrDefault("")
                    }
                    songsDef.await() to avatarDef.await()
                }
            }

            if (resolvedAvatar.isNotBlank()) {
                _artistAvatars.update { it + (cleanArtist.lowercase() to resolvedAvatar) }
            }

            val onlineStrict = onlineRaw.filter { matchesArtistStrict(it) }
            val merged = (onlineStrict + cachedPool)
                .distinctBy { it.id }
                .filter { it.id !in audioEngine.unplayableTrackIds.value }
            val finalTracks = if (merged.isNotEmpty()) merged else onlineRaw.distinctBy { it.id }
            val bestArt = resolvedAvatar.ifBlank {
                finalTracks.firstOrNull { it.artworkUrl.isNotBlank() }?.artworkUrl.orEmpty()
            }

            _artistDetailState.update { current ->
                if (current == null || !current.artistName.equals(cleanArtist, ignoreCase = true)) {
                    current
                } else {
                    current.copy(
                        artworkUrl = bestArt.ifBlank { current.artworkUrl },
                        tracks = finalTracks,
                        isLoading = false,
                        errorMessage = if (finalTracks.isEmpty()) "No songs found for $cleanArtist" else null
                    )
                }
            }
        }
    }

    /**
     * Plays songs strictly by [artistName], ensuring the first playing track and the entire
     * upcoming queue belong to that clicked artist first (never falling back to random artists).
     */
    fun playFavoriteArtist(artistName: String) {
        val cleanArtist = artistName.trim()
        if (cleanArtist.isEmpty()) return

        similarQueueJob?.cancel()
        artistPlayJob?.cancel()

        fun matchesArtistStrict(track: Track): Boolean {
            val extracted = TasteRecommendationEngine.extractArtists(track.artist)
            return extracted.any { token ->
                token.equals(cleanArtist, ignoreCase = true) ||
                    token.contains(cleanArtist, ignoreCase = true) ||
                    (cleanArtist.length >= 4 && cleanArtist.contains(token, ignoreCase = true) && token.length >= 4)
            } || track.artist.contains(cleanArtist, ignoreCase = true)
        }

        fun primaryArtistRank(track: Track): Int {
            val extracted = TasteRecommendationEngine.extractArtists(track.artist)
            return when {
                extracted.firstOrNull()?.equals(cleanArtist, ignoreCase = true) == true -> 3
                extracted.any { it.equals(cleanArtist, ignoreCase = true) } -> 2
                track.artist.contains(cleanArtist, ignoreCase = true) -> 1
                else -> 0
            }
        }

        fun dedupeByTitle(tracks: List<Track>): List<Track> {
            val seenIds = HashSet<String>()
            val seenTitles = HashSet<String>()
            return tracks.filter { t ->
                val titleKey = t.title.lowercase(Locale.ROOT)
                    .replace(Regex("""\([^)]*\)|\[[^\]]*]"""), " ")
                    .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
                    .replace(Regex("""\s+"""), " ")
                    .trim()
                seenIds.add(t.id) && (titleKey.isBlank() || seenTitles.add(titleKey))
            }
        }

        val homeSnapshot = _homeState.value
        val localPool = (homeSnapshot.shelves.flatMap { it.tracks } +
            homeSnapshot.suggestedPlaylists.flatMap { it.tracks } +
            homeSnapshot.daylistTracks)
        val localMatches = dedupeByTitle(
            filterAllowed(localPool)
                .filter(::matchesArtistStrict)
                .sortedByDescending(::primaryArtistRank)
        )

        val startedLocalTrack = localMatches.firstOrNull()
        if (startedLocalTrack != null) {
            pendingOriginTrackId = startedLocalTrack.id
            pendingOrigin = PlayOrigin.HOME
            audioEngine.playQueue(localMatches, startIndex = 0, userInitiated = true)
        } else {
            showToast("Loading $cleanArtist...")
        }

        artistPlayJob = viewModelScope.launch {
            val remoteTracks = withContext(Dispatchers.IO) {
                val primary = runCatching {
                    repository.searchMusic(cleanArtist, limit = 25, country = "IN")
                }.getOrDefault(emptyList())
                val primaryStrict = primary.filter(::matchesArtistStrict)
                if (primaryStrict.size >= 12) {
                    primary
                } else {
                    val secondary = runCatching {
                        repository.searchMusic("$cleanArtist songs", limit = 20, country = "IN")
                    }.getOrDefault(emptyList())
                    primary + secondary
                }
            }

            val allowedRemote = filterAllowed(remoteTracks)
            val strictRemote = dedupeByTitle(
                allowedRemote
                    .filter(::matchesArtistStrict)
                    .sortedByDescending(::primaryArtistRank)
            )
            val combinedStrict = dedupeByTitle(
                (if (startedLocalTrack != null) listOf(startedLocalTrack) else emptyList()) +
                    strictRemote +
                    localMatches
            )

            val finalQueue = combinedStrict.ifEmpty { dedupeByTitle(allowedRemote) }
            if (finalQueue.isEmpty()) {
                if (startedLocalTrack == null) {
                    showToast("No playable songs found for $cleanArtist")
                }
                return@launch
            }

            if (startedLocalTrack != null && playback.value.currentTrack?.id == startedLocalTrack.id) {
                val upcoming = finalQueue.filterNot { it.id == startedLocalTrack.id }
                if (upcoming.isNotEmpty()) {
                    audioEngine.replaceUpcomingQueue(startedLocalTrack.id, upcoming)
                }
            } else {
                pendingOriginTrackId = finalQueue.first().id
                pendingOrigin = PlayOrigin.HOME
                audioEngine.playQueue(finalQueue, startIndex = 0, userInitiated = true)
            }
        }
    }

    /**
     * Plays an explicit user collection (Offline Downloads, Liked Songs, or a Playlist) while
     * keeping the collection's upcoming tracks intact in the queue.
     */
    fun playCollectionTrack(track: Track, contextQueue: List<Track>) {
        artistPlayJob?.cancel()
        similarQueueJob?.cancel()
        val startIdx = contextQueue.indexOfFirst { it.id == track.id }.takeIf { it >= 0 } ?: 0
        audioEngine.playQueue(contextQueue, startIndex = startIdx, userInitiated = true)
    }

    private suspend fun resolveFilteredAutoplayTracks(
        seedTrack: Track,
        targetCount: Int,
        existingQueueTracks: List<Track>
    ): List<Track> {
        val disliked = settings.value.blockedSmartTrackIds
        val blockedArtistSet = blockedArtists.value.map { it.artistNameLower }.toSet()
        val preferOffline = settings.value.dataSaverEnabled
        val metaMap = repository.getTrackMetadataSnapshotMap()
        val seedMeta = metaMap[seedTrack.id]
        val seedLang = seedMeta?.let { TrackLanguage.fromCode(it.language) }
            ?.takeIf { it != TrackLanguage.UNKNOWN }
            ?: seedTrack.language

        val sessionSnapshot = synchronized(sessionPlayedTrackIds) { sessionPlayedTrackIds.toSet() }

        // Priority 1: Native YouTube Music Radio endpoint (with automatic retry, never title search)
        val rawCandidates: List<Track> = if (preferOffline || seedTrack.source == TrackSource.LOCAL_FILE) {
            val localPool = filterAllowed(downloadedTracks.value + localTracks.value)
            AutoplayQueueFilter.rankFallbackCandidates(
                seedTrack = seedTrack,
                fallbackPool = localPool,
                trackMetadata = metaMap
            )
        } else {
            val radio = filterAllowed(repository.fetchRadioRelatedWithRetry(seedTrack, limit = 35))
            if (radio.isNotEmpty()) {
                radio
            } else {
                // Priority 2 Fallback: Same artist catalog (NEVER title search!) + user library ranked by
                // artist, related artists, language, genre, mood, and era.
                val primaryArtist = TasteRecommendationEngine.extractArtists(seedTrack.artist).firstOrNull().orEmpty()
                val artistCatalog = if (primaryArtist.isNotBlank() &&
                    !primaryArtist.equals("Unknown Artist", ignoreCase = true)
                ) {
                    runCatching { filterAllowed(repository.searchMusic(primaryArtist, 18)) }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                val libraryPool = filterAllowed(
                    likedTracks.value + downloadedTracks.value + recentHistory.value + localTracks.value
                )
                AutoplayQueueFilter.rankFallbackCandidates(
                    seedTrack = seedTrack,
                    fallbackPool = (artistCatalog + libraryPool).distinctBy { it.id },
                    relatedArtists = settings.value.favoriteArtists.toSet(),
                    trackMetadata = metaMap
                )
            }
        }

        val filtered = AutoplayQueueFilter.filterAndOrderCandidates(
            seedTrack = seedTrack,
            candidates = rawCandidates,
            existingQueueTracks = existingQueueTracks,
            sessionPlayedIds = sessionSnapshot,
            dislikedTrackIds = disliked,
            blockedArtists = blockedArtistSet,
            seedLanguage = seedLang,
            trackMetadata = metaMap,
            targetCount = targetCount,
            maxConsecutiveArtist = 2
        )
        if (!settings.value.skipMemoryEnabled || filtered.size <= 1) return filtered
        val nowMs = System.currentTimeMillis()
        val slot = SkipMemoryTimeSlot.fromHour(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
        val res = SkipMemoryEngine.orderBySkipMemory(
            items = filtered,
            trackIdOf = { it.id },
            entryProvider = { skipMemoryStore.get(it) },
            slot = slot,
            nowMs = nowMs
        )
        skipMemorySurpriseTrackIds.addAll(res.surpriseTrackIds)
        return res.ordered
    }

    private fun buildSimilarQueueForTrack(seedTrack: Track) {
        similarQueueJob?.cancel()
        topUpQueueJob?.cancel()
        similarQueueJob = viewModelScope.launch {
            runCatching {
                val disliked = settings.value.blockedSmartTrackIds
                val blockedArtistSet = blockedArtists.value.map { it.artistNameLower }.toSet()
                val offlineIds = downloadedTrackIds.value
                val existingQueue = playback.value.queue

                val similar = resolveFilteredAutoplayTracks(
                    seedTrack = seedTrack,
                    targetCount = 20,
                    existingQueueTracks = existingQueue
                )
                if (similar.isEmpty()) return@runCatching
                val currentPlayback = playback.value
                when {
                    currentPlayback.currentTrack?.id == seedTrack.id -> {
                        audioEngine.replaceUpcomingQueue(
                            anchorTrackId = seedTrack.id,
                            upcomingTracks = similar,
                            dislikedTrackIds = disliked,
                            blockedArtistNames = blockedArtistSet,
                            offlineOnly = false,
                            availableOfflineTrackIds = offlineIds
                        )
                    }
                    currentPlayback.currentTrack == null -> {
                        audioEngine.playQueue(similar, startIndex = 0, userInitiated = false)
                    }
                }
            }
        }
    }

    private fun maybeTopUpSimilarQueue(currentTrack: Track) {
        if (_arriveSessionState.value.isActive) return
        val state = playback.value
        val remainingUpcoming = (state.queue.size - 1 - state.currentIndex).coerceAtLeast(0)
        // Fetch more recommendations when 3 or fewer upcoming tracks remain
        if (remainingUpcoming > 3 || topUpQueueJob?.isActive == true) return

        val disliked = settings.value.blockedSmartTrackIds
        val blockedArtistSet = blockedArtists.value.map { it.artistNameLower }.toSet()
        val offlineIds = downloadedTrackIds.value
        val preferOffline = settings.value.dataSaverEnabled

        topUpQueueJob = viewModelScope.launch {
            runCatching {
                val moreSimilar = resolveFilteredAutoplayTracks(
                    seedTrack = currentTrack,
                    targetCount = 20,
                    existingQueueTracks = playback.value.queue
                )
                if (moreSimilar.isNotEmpty()) {
                    audioEngine.appendUpcomingTracks(
                        tracks = moreSimilar,
                        dislikedTrackIds = disliked,
                        blockedArtistNames = blockedArtistSet,
                        offlineOnly = preferOffline && currentTrack.source == TrackSource.LOCAL_FILE,
                        availableOfflineTrackIds = offlineIds
                    )
                }
            }
        }
    }

    fun startSimilarMix(seedTrack: Track) {
        viewModelScope.launch {
            val related = repository.fetchSimilarTracks(seedTrack, 30)
            val currentSettings = prefs.settings.first()
            val blockedLower = blockedArtists.value.mapTo(HashSet()) { it.artistNameLower }
            val recContext = repository.buildRecommendationContext(currentSettings, blockedLower)
            val candidates = related.mapIndexed { idx, track ->
                RecommendationCandidate(
                    track = track,
                    similarityScore = (1.0 - idx.toDouble() / (related.size + 1)).coerceIn(0.1, 1.0)
                )
            }
            val radioResult = AutoPlaylistCatalogGenerator(RecommendationConfig.DEFAULT)
                .generateSongRadio(seedTrack, candidates, recContext)
            val combined = (listOf(seedTrack) + radioResult.tracks.map { it.track }).distinctBy { it.id }
            audioEngine.playQueue(combined, startIndex = 0, userInitiated = true, sourceLabel = "Song Radio: ${seedTrack.title}")
        }
    }

    fun addToQueue(track: Track) {
        audioEngine.addToQueue(track)
        showToast("Added \"${track.title}\" to queue")
    }

    fun addCollectionToQueue(tracks: List<Track>, label: String = "Playlist") {
        val allowed = filterAllowed(tracks)
        if (allowed.isEmpty()) return
        audioEngine.addTracksToQueue(allowed)
        showToast("Added ${allowed.size} songs from \"$label\" to queue")
    }

    fun playNext(track: Track) {
        audioEngine.playNextInQueue(track)
        showToast("\"${track.title}\" will play next")
    }

    fun playNextCollection(tracks: List<Track>, label: String = "Playlist") {
        val allowed = filterAllowed(tracks)
        if (allowed.isEmpty()) return
        audioEngine.playNextTracks(allowed)
        showToast("Playing ${allowed.size} songs from \"$label\" next")
    }

    fun reorderQueueItem(fromIndex: Int, toIndex: Int) {
        audioEngine.reorderQueueItem(fromIndex, toIndex)
        if (_arriveSessionState.value.isActive) scheduleArriveReplan(delayMs = 500L)
    }

    fun removeFromQueue(index: Int) {
        val undo = audioEngine.removeFromQueue(index)
        if (undo != null) {
            _queueUndoEvent.value = undo
        }
        if (_arriveSessionState.value.isActive) scheduleArriveReplan(delayMs = 500L)
    }

    fun removeQueueItemsByIds(queueItemIds: Set<String>) {
        val undo = audioEngine.removeQueueItemsByIds(queueItemIds)
        if (undo != null) {
            _queueUndoEvent.value = undo
        }
        if (_arriveSessionState.value.isActive) scheduleArriveReplan(delayMs = 500L)
    }

    fun moveQueueItemsToTop(queueItemIds: Set<String>) {
        audioEngine.moveQueueItemsToTop(queueItemIds)
        showToast("Moved ${queueItemIds.size} song${if (queueItemIds.size == 1) "" else "s"} to top")
    }

    fun undoLastQueueRemoval() {
        val restored = audioEngine.undoLastQueueRemoval()
        _queueUndoEvent.value = null
        if (restored) {
            showToast("Queue restored")
        }
    }

    fun dismissQueueUndo() {
        _queueUndoEvent.value = null
    }

    fun clearQueueKeepingCurrent() {
        val undo = audioEngine.clearQueueKeepingCurrent()
        if (undo != null) {
            _queueUndoEvent.value = undo
        }
    }

    fun clearUpcomingQueue() {
        val undo = audioEngine.clearUpcomingQueue()
        if (undo != null) {
            _queueUndoEvent.value = undo
        }
    }

    fun saveQueueAsPlaylist(name: String, includeCurrent: Boolean) {
        val cleanName = InputSanitizer.sanitizeText(name, maxLength = 80, fallback = "")
        if (cleanName.isBlank()) return
        val q = queueState.value
        val tracksToSave = buildList {
            if (includeCurrent) {
                q.currentTrack?.let { add(it) }
            }
            q.upcomingItems.filterNot { it.isUnavailable }.forEach { add(it.track) }
        }
        if (tracksToSave.isEmpty()) {
            showToast("No songs in queue to save")
            return
        }
        viewModelScope.launch {
            repository.upsertNamedPlaylist(
                name = cleanName,
                description = "Saved from Queue (${tracksToSave.size} songs)",
                tracks = tracksToSave
            )
            showToast("Saved \"$cleanName\" (${tracksToSave.size} songs)")
        }
    }

    fun saveQueueItemsToPlaylist(playlistId: Long, playlistName: String, queueItemIds: Set<String>) {
        val selectedTracks = queueState.value.items
            .filter { it.queueItemId in queueItemIds && !it.isUnavailable }
            .map { it.track }
        if (selectedTracks.isEmpty()) return
        viewModelScope.launch {
            selectedTracks.forEach { track ->
                repository.addTrackToPlaylist(playlistId, track)
            }
            showToast("Added ${selectedTracks.size} song${if (selectedTracks.size == 1) "" else "s"} to \"$playlistName\"")
        }
    }

    fun jumpToQueueIndex(index: Int) {
        audioEngine.jumpToQueueIndex(index, userInitiated = true)
        if (_arriveSessionState.value.isActive) scheduleArriveReplan(delayMs = 450L)
    }
    fun togglePlayPause() = audioEngine.togglePlayPause()
    fun seekTo(ms: Long) {
        audioEngine.seekTo(ms)
        if (_arriveSessionState.value.isActive) scheduleArriveReplan(delayMs = 450L)
    }
    fun setVolume(volume: Float) = audioEngine.setVolume(volume)
    fun skipNext() {
        audioEngine.skipNext()
        if (_arriveSessionState.value.isActive) scheduleArriveReplan(delayMs = 450L)
    }
    fun skipPrevious() {
        audioEngine.skipPrevious()
        if (_arriveSessionState.value.isActive) scheduleArriveReplan(delayMs = 450L)
    }

    // -------------------------------------------------------------------------
    // Arrive on the Last Note
    // -------------------------------------------------------------------------

    private fun restoreArriveSessionOnStartup() {
        viewModelScope.launch(Dispatchers.IO) {
            refreshArrivePlayHistoryCache()
            val saved = arriveSessionStore.load() ?: return@launch
            val nowMs = System.currentTimeMillis()
            if (saved.targetArrivalEpochMs <= nowMs) {
                arriveSessionStore.clear()
                return@launch
            }
            val remSec = ((saved.targetArrivalEpochMs - nowMs) / 1000L).coerceAtLeast(0L)
            _arriveSessionState.value = ArriveSessionUiState(
                isActive = true,
                targetArrivalEpochMs = saved.targetArrivalEpochMs,
                remainingSec = remSec,
                finaleTrackId = saved.finaleTrackId,
                sourceKind = saved.sourceKind,
                sourcePlaylistId = saved.sourcePlaylistId
            )
            withContext(Dispatchers.Main) {
                startArriveTicker()
            }
        }
    }

    private suspend fun refreshArrivePlayHistoryCache() {
        val history = runCatching { database.shadeDao().getAllPlayHistorySnapshot() }.getOrDefault(emptyList())
        val counts = HashMap<String, Int>()
        val latestTrackById = LinkedHashMap<String, Track>()
        for (entry in history) {
            counts[entry.trackId] = (counts[entry.trackId] ?: 0) + 1
            if (entry.trackId !in latestTrackById && entry.durationMs > 0L) {
                latestTrackById[entry.trackId] = entry.toTrack()
            }
        }
        cachedPlayCounts = counts
        cachedMostPlayedTracks = latestTrackById.values
            .sortedByDescending { counts[it.id] ?: 0 }
    }

    fun getArriveSourceTracks(
        sourceKind: ArriveSourceKind,
        playlistId: Long?
    ): List<Track> {
        val base = when (sourceKind) {
            ArriveSourceKind.CURRENT_QUEUE -> playback.value.queue
            ArriveSourceKind.PLAYLIST -> playlistId?.let { playlistTracks.value[it].orEmpty() }.orEmpty()
            ArriveSourceKind.LIKED -> likedTracks.value
            ArriveSourceKind.MOST_PLAYED -> cachedMostPlayedTracks.ifEmpty { recentHistory.value }
        }
        return base.filter { it.durationMs > 0L }.distinctBy { it.id }
    }

    fun computeArrivePreview(
        targetDurationSec: Int,
        sourceKind: ArriveSourceKind,
        playlistId: Long?,
        explicitFinaleTrackId: String?,
        keepExtraRelated: Boolean = false
    ) {
        viewModelScope.launch {
            if (cachedPlayCounts.isEmpty()) {
                withContext(Dispatchers.IO) { refreshArrivePlayHistoryCache() }
            }
            val extra = if (keepExtraRelated) _arrivePreviewState.value.extraRelatedTracks else emptyList()
            val pool = (getArriveSourceTracks(sourceKind, playlistId) + extra).distinctBy { it.id }
            val speed = playback.value.playbackSpeed.coerceIn(0.5f, 2.0f)
            val plan = withContext(Dispatchers.Default) {
                ArriveOnLastNotePlanner.plan(
                    candidates = pool,
                    targetDurationSec = targetDurationSec,
                    playbackSpeed = speed,
                    crossfadeSec = ArriveOnLastNotePlanner.DEFAULT_CROSSFADE_SEC,
                    explicitFinaleTrackId = explicitFinaleTrackId,
                    playCounts = cachedPlayCounts
                )
            }
            val endEpoch = System.currentTimeMillis() + plan.totalDurationSec * 1000L
            _arrivePreviewState.value = ArrivePreviewUiState(
                plan = plan,
                expectedEndEpochMs = endEpoch,
                isFillingRelated = false,
                extraRelatedTracks = extra
            )
        }
    }

    fun fillArrivePreviewWithRelated(
        targetDurationSec: Int,
        sourceKind: ArriveSourceKind,
        playlistId: Long?,
        explicitFinaleTrackId: String?
    ) {
        val seed = getArriveSourceTracks(sourceKind, playlistId).firstOrNull()
            ?: playback.value.currentTrack
            ?: likedTracks.value.firstOrNull()
            ?: return
        _arrivePreviewState.update { it.copy(isFillingRelated = true) }
        viewModelScope.launch {
            val related = withContext(Dispatchers.IO) {
                runCatching { repository.fetchSimilarTracks(seed, 30) }.getOrDefault(emptyList())
            }.filter { it.durationMs > 0L }
            val combinedExtra = (_arrivePreviewState.value.extraRelatedTracks + related).distinctBy { it.id }
            _arrivePreviewState.update { it.copy(extraRelatedTracks = combinedExtra, isFillingRelated = false) }
            computeArrivePreview(
                targetDurationSec = targetDurationSec,
                sourceKind = sourceKind,
                playlistId = playlistId,
                explicitFinaleTrackId = explicitFinaleTrackId,
                keepExtraRelated = true
            )
        }
    }

    fun clearArrivePreview() {
        _arrivePreviewState.value = ArrivePreviewUiState()
    }

    fun startArriveSession(
        plan: ArrivePlanResult,
        targetArrivalEpochMs: Long,
        sourceKind: ArriveSourceKind,
        playlistId: Long?
    ) {
        if (plan.tracks.isEmpty()) return
        arriveExtraPoolTracks = _arrivePreviewState.value.extraRelatedTracks
        arriveFadeOutTriggered = false
        arrivePausedStartedAtMs = null
        arriveNeedsReplanAfterResume = false

        val nowMs = System.currentTimeMillis()
        val safeTargetMs = targetArrivalEpochMs.coerceAtLeast(nowMs + 10_000L)
        arriveSessionStore.save(
            PersistedArriveSession(
                targetArrivalEpochMs = safeTargetMs,
                chosenTrackIds = plan.tracks.map { it.id },
                finaleTrackId = plan.finaleTrackId,
                sourceKind = sourceKind,
                sourcePlaylistId = playlistId
            )
        )
        _arriveSessionState.value = ArriveSessionUiState(
            isActive = true,
            targetArrivalEpochMs = safeTargetMs,
            remainingSec = ((safeTargetMs - nowMs) / 1000L).coerceAtLeast(0L),
            finaleTrackId = plan.finaleTrackId,
            sourceKind = sourceKind,
            sourcePlaylistId = playlistId
        )
        audioEngine.playQueue(
            tracks = plan.tracks,
            startIndex = 0,
            userInitiated = true,
            sourceLabel = "Arrive on the Last Note"
        )
        startArriveTicker()
    }

    fun adjustArriveSessionMinutes(deltaMinutes: Int) {
        val cur = _arriveSessionState.value
        if (!cur.isActive) return
        val nowMs = System.currentTimeMillis()
        val newTargetMs = (cur.targetArrivalEpochMs + deltaMinutes * 60_000L).coerceAtLeast(nowMs + 30_000L)
        arriveFadeOutTriggered = false
        _arriveSessionState.update {
            it.copy(
                targetArrivalEpochMs = newTargetMs,
                remainingSec = ((newTargetMs - nowMs) / 1000L).coerceAtLeast(0L)
            )
        }
        persistCurrentArriveSession()
        scheduleArriveReplan(delayMs = 150L)
    }

    fun delayArriveForPause() {
        val cur = _arriveSessionState.value
        if (!cur.isActive || cur.pausedDurationSec <= 0L) return
        val nowMs = System.currentTimeMillis()
        val newTargetMs = cur.targetArrivalEpochMs + cur.pausedDurationSec * 1000L
        arrivePausedStartedAtMs = if (cur.isPaused) nowMs else null
        arriveNeedsReplanAfterResume = false
        arriveFadeOutTriggered = false
        _arriveSessionState.update {
            it.copy(
                targetArrivalEpochMs = newTargetMs,
                remainingSec = ((newTargetMs - nowMs) / 1000L).coerceAtLeast(0L),
                pausedDurationSec = 0L
            )
        }
        persistCurrentArriveSession()
        showToast("Arrival delayed by ${cur.pausedDurationSec}s")
    }

    fun cancelArriveSession() {
        arriveTickJob?.cancel()
        arriveTickJob = null
        arriveReplanJob?.cancel()
        arriveReplanJob = null
        arriveFadeOutTriggered = false
        arrivePausedStartedAtMs = null
        arriveNeedsReplanAfterResume = false
        arriveSessionStore.clear()
        _arriveSessionState.value = ArriveSessionUiState()
    }

    private fun startArriveTicker() {
        arriveTickJob?.cancel()
        arriveTickJob = viewModelScope.launch {
            while (isActive && _arriveSessionState.value.isActive) {
                delay(1_000L)
                val st = _arriveSessionState.value
                if (!st.isActive) break
                val nowMs = System.currentTimeMillis()
                val remSec = ((st.targetArrivalEpochMs - nowMs) / 1000L).coerceAtLeast(0L)
                val pb = playback.value
                val isPlayingNow = pb.isPlaying

                if (!isPlayingNow && !pb.isBuffering && !pb.isResolving) {
                    val pausedStart = arrivePausedStartedAtMs ?: nowMs.also { arrivePausedStartedAtMs = it }
                    val pausedSec = ((nowMs - pausedStart) / 1000L).coerceAtLeast(0L)
                    if (pausedSec >= 30L) {
                        arriveNeedsReplanAfterResume = true
                    }
                    _arriveSessionState.update {
                        it.copy(
                            remainingSec = remSec,
                            isPaused = true,
                            pausedDurationSec = pausedSec
                        )
                    }
                } else {
                    if (arriveNeedsReplanAfterResume) {
                        arriveNeedsReplanAfterResume = false
                        scheduleArriveReplan(delayMs = 200L)
                    }
                    arrivePausedStartedAtMs = null
                    _arriveSessionState.update {
                        it.copy(
                            remainingSec = remSec,
                            isPaused = false,
                            pausedDurationSec = 0L
                        )
                    }

                    // Fade out last song if it would run past arrival time
                    if (!arriveFadeOutTriggered && remSec <= 4L && pb.currentTrack != null) {
                        val trackRemMs = (pb.durationMs - playbackPositionMs.value).coerceAtLeast(0L)
                        if (trackRemMs > 4_500L) {
                            arriveFadeOutTriggered = true
                            audioEngine.fadeOutAndPause(durationMs = (remSec.coerceAtLeast(1L) * 1000L).coerceAtMost(3_500L))
                        }
                    }
                }

                if (remSec <= 0L) {
                    cancelArriveSession()
                    break
                }
            }
        }
    }

    private fun scheduleArriveReplan(delayMs: Long = 350L) {
        if (!_arriveSessionState.value.isActive) return
        arriveReplanJob?.cancel()
        arriveReplanJob = viewModelScope.launch {
            delay(delayMs)
            val st = _arriveSessionState.value
            if (!st.isActive) return@launch
            val pb = playback.value
            val currentTrack = pb.currentTrack ?: return@launch
            val nowMs = System.currentTimeMillis()
            val remSec = ((st.targetArrivalEpochMs - nowMs) / 1000L).toInt()
            if (remSec <= 5) return@launch

            val pool = (
                getArriveSourceTracks(st.sourceKind, st.sourcePlaylistId) +
                    pb.queue.drop(pb.currentIndex + 1) +
                    arriveExtraPoolTracks
                ).distinctBy { it.id }

            val replanned = withContext(Dispatchers.Default) {
                ArriveOnLastNotePlanner.replanRemaining(
                    currentTrack = currentTrack,
                    currentPositionMs = playbackPositionMs.value,
                    remainingTargetSec = remSec,
                    poolCandidates = pool,
                    playbackSpeed = pb.playbackSpeed.coerceIn(0.5f, 2.0f),
                    crossfadeSec = ArriveOnLastNotePlanner.DEFAULT_CROSSFADE_SEC,
                    explicitFinaleTrackId = st.finaleTrackId,
                    playCounts = cachedPlayCounts
                )
            }
            // Replace ONLY upcoming tracks — never cut the currently playing song
            audioEngine.replaceUpcomingForArrive(replanned.tracks)
            persistCurrentArriveSession()
        }
    }

    private fun persistCurrentArriveSession() {
        val st = _arriveSessionState.value
        if (!st.isActive) return
        val pb = playback.value
        val upcomingAndCurrentIds = if (pb.currentIndex in pb.queue.indices) {
            pb.queue.drop(pb.currentIndex).map { it.id }
        } else {
            pb.queue.map { it.id }
        }
        arriveSessionStore.save(
            PersistedArriveSession(
                targetArrivalEpochMs = st.targetArrivalEpochMs,
                chosenTrackIds = upcomingAndCurrentIds,
                finaleTrackId = st.finaleTrackId,
                sourceKind = st.sourceKind,
                sourcePlaylistId = st.sourcePlaylistId
            )
        )
    }
    fun toggleShuffle() = audioEngine.toggleShuffle()
    fun cycleRepeatMode() = audioEngine.cycleRepeatMode()
    fun setSleepTimer(minutes: Int) {
        val wasActive = playback.value.smartSleepActive
        audioEngine.setSleepTimerMinutes(minutes)
        if (minutes > 0) {
            if (minutes >= com.example.audio.SmartSleepRules.MIN_MINUTES) {
                viewModelScope.launch { prefs.setSmartSleepLastMinutes(minutes) }
            }
            val label = if (minutes == 1) "1 min" else "$minutes min"
            showToast(if (wasActive) "Smart Sleep updated to $label" else "Smart Sleep set for $label")
        } else {
            showToast("Smart Sleep turned off")
        }
    }
    fun dismissPlaybackStatus() = audioEngine.dismissStatusMessage()
    fun dismissPlaybackError() = audioEngine.dismissError()

    // ---- Library Actions ----

    fun toggleLike(track: Track) {
        val currentlyLiked = track.id in likedTrackIds.value
        viewModelScope.launch {
            repository.toggleLike(track, currentlyLiked)
            if (!currentlyLiked) {
                prefs.recordFirstPlayIfUnset()
                tasteChangesSinceHomeRefresh++
            }
            scheduleAutoDownloadedSync()
            showToast(if (currentlyLiked) "Removed from Favorites" else "Saved to Favorites")
        }
    }

    fun saveSuggestedPlaylist(playlist: SuggestedPlaylist) {
        viewModelScope.launch {
            val cleanTitle = playlist.title.trim()
            val existing = repository.getPlaylistsSnapshot().firstOrNull {
                it.name.equals(cleanTitle, ignoreCase = true)
            }
            if (existing != null) {
                repository.deletePlaylist(existing.id)
                showToast("Removed \"$cleanTitle\" from Library")
            } else if (playlist.tracks.isNotEmpty()) {
                repository.upsertNamedPlaylist(
                    name = cleanTitle,
                    description = playlist.subtitle,
                    tracks = playlist.tracks
                )
                showToast("Saved \"$cleanTitle\" to Library")
            }
        }
    }

    fun createPlaylist(name: String, description: String = "") {
        val cleanName = InputSanitizer.sanitizeText(name, maxLength = 80, fallback = "")
        val cleanDesc = InputSanitizer.sanitizeText(description, maxLength = 240, fallback = "")
        if (cleanName.isBlank()) return
        viewModelScope.launch {
            repository.createPlaylist(cleanName, cleanDesc)
            showToast("Playlist \"$cleanName\" created")
        }
    }

    fun saveImportedPlaylist(name: String, description: String, tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val cleanName = InputSanitizer.sanitizeText(name, maxLength = 80, fallback = "Imported Playlist")
        val cleanDesc = InputSanitizer.sanitizeText(description, maxLength = 240, fallback = "Imported playlist")
        viewModelScope.launch {
            repository.upsertNamedPlaylist(
                name = cleanName,
                description = cleanDesc,
                tracks = tracks
            )
            showToast("Saved \"$cleanName\" (${tracks.size} tracks)")
        }
    }

    fun createPlaylistAndAddTrack(name: String, track: Track) {
        val cleanName = InputSanitizer.sanitizeText(name, maxLength = 80, fallback = "")
        if (cleanName.isBlank()) return
        viewModelScope.launch {
            val id = repository.createPlaylist(cleanName)
            repository.addTrackToPlaylist(id, track)
            showToast("Created \"$cleanName\" & added track")
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            repository.deletePlaylist(playlistId)
            _smartPlaylistConfigs.update { it - playlistId }
            showToast("Playlist deleted")
        }
    }

    // ---- Smart Playlist Creator, Weekly Auto-Refresh, Pinning & Weighted Shuffle ----

    private fun loadAndRefreshSmartPlaylistsOnStartup() {
        viewModelScope.launch(Dispatchers.IO) {
            val configs = repository.getSmartPlaylistConfigsSnapshot()
            _smartPlaylistConfigs.value = configs
            val now = System.currentTimeMillis()
            val due = configs.values.filter { cfg ->
                cfg.keepUpdated && (now - cfg.lastRefreshedAtMs) >= SmartPlaylistEngine.WEEKLY_REFRESH_INTERVAL_MS
            }
            for (cfg in due) {
                runCatching { refreshSmartPlaylistInternal(cfg, silent = true) }
            }
        }
    }

    fun loadSmartArtistPickerOptions() {
        viewModelScope.launch(Dispatchers.IO) {
            val events = repository.getAllPlayEventsSnapshot()
            val history = repository.getPlayHistorySnapshot()
            val options = SmartPlaylistEngine.buildPickerArtists(
                events = events,
                history = history,
                favoriteArtists = settings.value.favoriteArtists,
                artistAvatars = _artistAvatars.value
            )
            _smartArtistOptions.value = options
            preloadArtistAvatars(options.take(16).map { it.name })
        }
    }

    fun generateSmartPlaylistPreview(
        selectedArtists: List<String>,
        timeWindow: SmartTimeWindow,
        sizeOption: SmartPlaylistSize,
        includeSimilarArtists: Boolean,
        includeFeatured: Boolean
    ) {
        smartPreviewJob?.cancel()
        val cleanArtists = selectedArtists.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase(Locale.ROOT) }
        if (cleanArtists.isEmpty()) {
            _smartPlaylistPreview.value = null
            _isGeneratingSmartPreview.value = false
            return
        }
        smartPreviewJob = viewModelScope.launch {
            _isGeneratingSmartPreview.value = true
            val preview = withContext(Dispatchers.IO) {
                buildSmartPreviewInternal(
                    selectedArtists = cleanArtists,
                    timeWindow = timeWindow,
                    sizeOption = sizeOption,
                    includeSimilarArtists = includeSimilarArtists,
                    includeFeatured = includeFeatured,
                    pinnedPositions = emptyMap()
                )
            }
            _smartPlaylistPreview.value = preview
            _isGeneratingSmartPreview.value = false
        }
    }

    fun clearSmartPlaylistPreview() {
        smartPreviewJob?.cancel()
        _smartPlaylistPreview.value = null
        _isGeneratingSmartPreview.value = false
    }

    fun saveSmartPlaylist(
        name: String,
        tracks: List<SmartPlaylistPreviewTrack>,
        selectedArtists: List<String>,
        timeWindow: SmartTimeWindow,
        sizeOption: SmartPlaylistSize,
        includeSimilarArtists: Boolean,
        includeFeatured: Boolean,
        keepUpdated: Boolean,
        downloadForOffline: Boolean
    ) {
        val cleanName = name.trim().ifBlank { SmartPlaylistEngine.generateAutoName(selectedArtists, sizeOption) }
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            val desc = buildString {
                append(timeWindow.label)
                if (keepUpdated) append(" · Auto-updates weekly") else append(" · Snapshot")
            }
            val playlistId = withContext(Dispatchers.IO) {
                val id = repository.createPlaylist(cleanName, desc)
                repository.replacePlaylistTracksOrdered(id, tracks.map { it.track })
                val pinned = buildMap {
                    tracks.forEachIndexed { idx, item ->
                        if (item.isPinned) put(item.track.id, idx)
                    }
                }
                val counts = tracks.associate { it.track.id to it.validPlayCount }
                val suggested = tracks.filter { it.isSuggested }.mapTo(HashSet()) { it.track.id }
                val config = SmartPlaylistConfig(
                    playlistId = id,
                    selectedArtists = selectedArtists,
                    timeWindow = timeWindow,
                    sizeOption = sizeOption,
                    includeSimilarArtists = includeSimilarArtists,
                    includeFeatured = includeFeatured,
                    keepUpdated = keepUpdated,
                    pinnedPositions = pinned,
                    trackPlayCounts = counts,
                    suggestedTrackIds = suggested,
                    lastRefreshedAtMs = System.currentTimeMillis()
                )
                repository.saveSmartPlaylistConfig(config)
                _smartPlaylistConfigs.update { it + (id to config) }
                id
            }
            if (downloadForOffline && playlistId > 0L) {
                downloadTracks(tracks.map { it.track }, cleanName)
            } else {
                showToast("Saved Smart Playlist \"$cleanName\"")
            }
            clearSmartPlaylistPreview()
        }
    }

    fun toggleSmartPlaylistKeepUpdated(playlistId: Long, keepUpdated: Boolean) {
        val existing = _smartPlaylistConfigs.value[playlistId] ?: return
        val updated = existing.copy(keepUpdated = keepUpdated)
        _smartPlaylistConfigs.update { it + (playlistId to updated) }
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveSmartPlaylistConfig(updated)
        }
        showToast(if (keepUpdated) "Auto-updates weekly enabled" else "Switched to one-time snapshot")
    }

    fun toggleSmartPlaylistPinTrack(playlistId: Long, trackId: String, currentIndex: Int) {
        val existing = _smartPlaylistConfigs.value[playlistId] ?: return
        val updatedPins = existing.pinnedPositions.toMutableMap()
        val pinnedNow = if (trackId in updatedPins) {
            updatedPins.remove(trackId)
            false
        } else {
            updatedPins[trackId] = currentIndex.coerceAtLeast(0)
            true
        }
        val updated = existing.copy(pinnedPositions = updatedPins)
        _smartPlaylistConfigs.update { it + (playlistId to updated) }
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveSmartPlaylistConfig(updated)
        }
        showToast(if (pinnedNow) "Locked at position #${currentIndex + 1}" else "Unlocked track position")
    }

    fun refreshSmartPlaylistNow(playlistId: Long) {
        val existing = _smartPlaylistConfigs.value[playlistId] ?: return
        viewModelScope.launch(Dispatchers.IO) {
            refreshSmartPlaylistInternal(existing, silent = false)
        }
    }

    fun playWeightedShuffle(tracks: List<Track>, playCounts: Map<String, Int>) {
        if (tracks.isEmpty()) return
        val weighted = SmartPlaylistEngine.weightedShuffle(tracks, playCounts)
        val finalOrder = if (settings.value.skipMemoryEnabled && weighted.size > 1) {
            val nowMs = System.currentTimeMillis()
            val slot = SkipMemoryTimeSlot.fromHour(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
            val res = SkipMemoryEngine.orderBySkipMemory(
                items = weighted,
                trackIdOf = { it.id },
                entryProvider = { skipMemoryStore.get(it) },
                slot = slot,
                nowMs = nowMs
            )
            skipMemorySurpriseTrackIds.addAll(res.surpriseTrackIds)
            res.ordered
        } else {
            weighted
        }
        playCollectionTrack(finalOrder.first(), finalOrder)
        showToast("Weighted shuffle by plays")
    }

    // -------------------------------------------------------------------------
    // Skip Memory
    // -------------------------------------------------------------------------

    fun setSkipMemoryEnabled(enabled: Boolean) = viewModelScope.launch {
        prefs.setSkipMemoryEnabled(enabled)
    }

    fun getWhyThisSong(track: Track): String {
        val nowMs = System.currentTimeMillis()
        val slot = SkipMemoryTimeSlot.fromHour(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
        return SkipMemoryEngine.explainTrack(
            entry = skipMemoryStore.get(track.id),
            slot = slot,
            nowMs = nowMs,
            wasSurprisePick = track.id in skipMemorySurpriseTrackIds,
            wasChosenByHand = activeTrackedTrack?.id == track.id && activeTrackedOrigin == PlayOrigin.SEARCH
        )
    }

    fun skipMemoryPlayItMore(track: Track) {
        viewModelScope.launch(Dispatchers.IO) {
            val slot = SkipMemoryTimeSlot.fromHour(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
            skipMemoryStore.record(
                trackId = track.id,
                title = track.title,
                artist = track.artist,
                slot = slot,
                isFullPlay = true,
                weight = 1.5
            )
        }
        showToast("Got it — we'll play this more ${SkipMemoryTimeSlot.fromHour(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)).phrase}")
    }

    fun skipMemoryNotNow(track: Track) {
        skipMemoryIgnoreTrackId = track.id
        viewModelScope.launch(Dispatchers.IO) {
            val slot = SkipMemoryTimeSlot.fromHour(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
            skipMemoryStore.record(
                trackId = track.id,
                title = track.title,
                artist = track.artist,
                slot = slot,
                isFullPlay = false,
                weight = 1.0
            )
        }
        if (playback.value.currentTrack?.id == track.id) {
            audioEngine.skipNext()
        }
    }

    fun getSkipMemoryLearnedEntries(): List<SkipMemoryEntry> = skipMemoryStore.getAllSnapshot()

    fun resetSkipMemory() {
        skipMemoryStore.resetAll()
        skipMemorySurpriseTrackIds.clear()
        showToast("Skip Memory reset")
    }

    // -------------------------------------------------------------------------
    // Living Cover
    // -------------------------------------------------------------------------

    fun setLivingCoverEnabled(enabled: Boolean) = viewModelScope.launch {
        prefs.setLivingCoverEnabled(enabled)
    }

    fun setLivingCoverAudioTapActive(active: Boolean) {
        audioEngine.setAudioBandTapActive(active)
    }

    fun readAudioBandLevels(): AudioBandLevels = audioEngine.readAudioBandLevels()

    fun notifyLivingCoverSaved(success: Boolean) {
        showToast(if (success) "Saved Living Cover to Pictures/JellyBeat" else "Could not save Living Cover image")
    }

    private suspend fun refreshSmartPlaylistInternal(config: SmartPlaylistConfig, silent: Boolean) {
        val preview = buildSmartPreviewInternal(
            selectedArtists = config.selectedArtists,
            timeWindow = config.timeWindow,
            sizeOption = config.sizeOption,
            includeSimilarArtists = config.includeSimilarArtists,
            includeFeatured = config.includeFeatured,
            pinnedPositions = config.pinnedPositions
        )
        if (preview.tracks.isEmpty()) return
        repository.replacePlaylistTracksOrdered(config.playlistId, preview.tracks.map { it.track })
        val updatedConfig = config.copy(
            trackPlayCounts = preview.tracks.associate { it.track.id to it.validPlayCount },
            suggestedTrackIds = preview.tracks.filter { it.isSuggested }.mapTo(HashSet()) { it.track.id },
            lastRefreshedAtMs = System.currentTimeMillis()
        )
        repository.saveSmartPlaylistConfig(updatedConfig)
        _smartPlaylistConfigs.update { it + (config.playlistId to updatedConfig) }
        if (!silent) {
            showToast("Smart Playlist refreshed")
        }
    }

    private suspend fun buildSmartPreviewInternal(
        selectedArtists: List<String>,
        timeWindow: SmartTimeWindow,
        sizeOption: SmartPlaylistSize,
        includeSimilarArtists: Boolean,
        includeFeatured: Boolean,
        pinnedPositions: Map<String, Int>
    ): SmartPlaylistPreview = coroutineScope {
        val events = repository.getAllPlayEventsSnapshot()
        val history = repository.getPlayHistorySnapshot()

        val perArtistLimit = when {
            selectedArtists.size == 1 -> (sizeOption.limit ?: 30).coerceIn(15, 35)
            else -> ((sizeOption.limit ?: 30) / selectedArtists.size + 6).coerceIn(8, 18)
        }

        val catalogBuckets = selectedArtists.map { artist ->
            async(Dispatchers.IO) {
                runCatching {
                    repository.searchMusic(artist, limit = perArtistLimit, country = "IN")
                }.getOrDefault(emptyList())
                    .filter { SmartPlaylistEngine.matchesSelectedArtists(it, listOf(artist), includeFeatured) }
            }
        }.awaitAll()

        // Interleave popular artist tracks so multi-artist suggested fills stay balanced
        val suggested = mutableListOf<Track>()
        var round = 0
        var added = true
        while (added) {
            added = false
            for (bucket in catalogBuckets) {
                if (round < bucket.size) {
                    suggested.add(bucket[round])
                    added = true
                }
            }
            round++
        }

        if (includeSimilarArtists) {
            val seedTrack = suggested.firstOrNull()
                ?: history.firstOrNull { SmartPlaylistEngine.matchesSelectedArtists(it.toTrack(), selectedArtists, includeFeatured) }?.toTrack()
            if (seedTrack != null) {
                val similar = runCatching { repository.fetchSimilarTracks(seedTrack, limit = 14) }
                    .getOrDefault(emptyList())
                suggested.addAll(similar)
            }
        }

        val allowedSuggested = filterAllowed(suggested)
        SmartPlaylistEngine.buildRankedPreview(
            selectedArtists = selectedArtists,
            timeWindow = timeWindow,
            sizeOption = sizeOption,
            includeFeatured = includeFeatured,
            events = events,
            history = history,
            suggestedCatalogTracks = allowedSuggested,
            unplayableTrackIds = audioEngine.unplayableTrackIds.value,
            pinnedPositions = pinnedPositions
        )
    }

    fun addTrackToPlaylist(playlistId: Long, playlistName: String, track: Track) {
        viewModelScope.launch {
            repository.addTrackToPlaylist(playlistId, track)
            showToast("Added to \"$playlistName\"")
        }
    }

    fun importLocalFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            repository.importLocalAudioUris(uris)
            showToast("Imported ${uris.size} local audio file${if (uris.size > 1) "s" else ""}")
        }
    }

    fun removeLocalFile(uriString: String) {
        viewModelScope.launch {
            repository.removeLocalFile(uriString)
            showToast("Removed local file from library")
        }
    }

    // ---- Offline Downloads ----

    fun downloadTrack(track: Track) {
        if (track.source == TrackSource.LOCAL_FILE) return
        if (track.id in downloadedTrackIds.value) {
            viewModelScope.launch {
                repository.addTrackToNamedPlaylist(
                    name = ShadeRepository.MANUAL_DOWNLOADS_PLAYLIST_NAME,
                    description = "Songs you downloaded for offline listening",
                    track = track
                )
            }
            showToast("\"${track.title}\" is already in Downloads")
            return
        }
        if (activeDownloads.value.containsKey(track.id)) {
            showToast("\"${track.title}\" is already downloading")
            return
        }
        showToast("Downloading \"${track.title}\" to Downloads...")
        repository.downloadTrack(track) { success, finishedTrack ->
            if (success) {
                audioEngine.markTrackPlayable(finishedTrack.id)
                viewModelScope.launch {
                    repository.addTrackToNamedPlaylist(
                        name = ShadeRepository.MANUAL_DOWNLOADS_PLAYLIST_NAME,
                        description = "Songs you downloaded for offline listening",
                        track = finishedTrack
                    )
                }
            }
            showToast(
                if (success) {
                    "Saved \"${finishedTrack.title}\" to Downloads playlist"
                } else {
                    "Could not download \"${finishedTrack.title}\""
                }
            )
        }
    }

    fun downloadTracks(tracks: List<Track>, collectionLabel: String = "tracks") {
        val pending = tracks.filter {
            it.source == TrackSource.MUSIC_CATALOG &&
                it.id !in downloadedTrackIds.value &&
                !activeDownloads.value.containsKey(it.id)
        }
        if (pending.isEmpty()) {
            showToast("All $collectionLabel are already downloaded or queued")
            return
        }
        pending.forEach { track ->
            repository.downloadTrack(track) { success, finishedTrack ->
                if (success) {
                    audioEngine.markTrackPlayable(finishedTrack.id)
                    viewModelScope.launch {
                        repository.addTrackToNamedPlaylist(
                            name = ShadeRepository.MANUAL_DOWNLOADS_PLAYLIST_NAME,
                            description = "Songs you downloaded for offline listening",
                            track = finishedTrack
                        )
                    }
                }
            }
        }
        showToast("Downloading ${pending.size} song${if (pending.size > 1) "s" else ""} to Downloads...")
    }

    fun cancelDownload(trackId: String) {
        repository.cancelDownload(trackId)
        showToast("Download canceled")
    }

    fun removeDownload(track: Track) {
        viewModelScope.launch {
            repository.removeDownload(track.id)
            repository.removeTrackFromNamedPlaylist(ShadeRepository.MANUAL_DOWNLOADS_PLAYLIST_NAME, track.id)
            repository.removeTrackFromNamedPlaylist(ShadeRepository.SMART_DOWNLOADS_PLAYLIST_NAME, track.id)
            showToast("Removed offline download for \"${track.title}\"")
        }
    }

    fun toggleDownload(track: Track) {
        when {
            activeDownloads.value.containsKey(track.id) -> cancelDownload(track.id)
            track.id in downloadedTrackIds.value -> removeDownload(track)
            else -> downloadTrack(track)
        }
    }

    fun blockArtist(artist: String) {
        viewModelScope.launch {
            repository.blockArtist(artist)
            showToast("Blocked $artist")
        }
    }

    fun removeDislikedTrack(trackId: String) {
        viewModelScope.launch {
            prefs.unblockSmartTrack(trackId)
            repository.markDislikedTrackRemoved(trackId)
            showToast("Removed from Disliked")
        }
    }

    // ---- Optional Google Sign-In & Cloud Sync ----

    fun signInWithGoogle(activity: Activity) {
        viewModelScope.launch {
            cloudSync.signInWithGoogle(activity)
            // Rebuild personalized Home & Discover after cloud merge
            lastHomeTasteFingerprint = ""
            loadHomeFeed(forceRefresh = true, silent = true)
        }
    }

    fun syncCloudNow() {
        viewModelScope.launch {
            val res = cloudSync.syncNow(force = true, silent = false)
            if (res.isSuccess) {
                lastHomeTasteFingerprint = ""
                loadHomeFeed(forceRefresh = true, silent = true)
            }
        }
    }

    fun signOutFromCloud(forceWithoutUpload: Boolean, onResult: (SignOutResult) -> Unit) {
        viewModelScope.launch {
            val res = cloudSync.signOut(forceWithoutUpload = forceWithoutUpload)
            if (res is SignOutResult.SignedOut) {
                lastHomeTasteFingerprint = ""
                tasteChangesSinceHomeRefresh = 0
                loadHomeFeed(forceRefresh = true, silent = true)
            }
            onResult(res)
        }
    }

    fun deleteCloudAccount(activity: Activity, onResult: (DeleteAccountResult) -> Unit = {}) {
        viewModelScope.launch {
            val res = cloudSync.deleteAccount(activity)
            if (res is DeleteAccountResult.Deleted) {
                lastHomeTasteFingerprint = ""
                tasteChangesSinceHomeRefresh = 0
                loadHomeFeed(forceRefresh = true, silent = true)
            }
            onResult(res)
        }
    }

    fun clearCloudSyncMessages() {
        cloudSync.clearMessages()
    }

    fun onAppForegrounded() {
        cloudSync.onAppForegrounded()
    }

    fun onAppBackgrounded() {
        cloudSync.onAppBackgrounded()
    }

    fun unblockArtist(artistLower: String) {
        viewModelScope.launch {
            repository.unblockArtist(artistLower)
            showToast("Artist unblocked")
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearHistory()
            lastHomeTasteFingerprint = ""
            tasteChangesSinceHomeRefresh = 0
            loadHomeFeed(forceRefresh = true, silent = true)
            showToast("Listening history cleared")
        }
    }

    // ---- Preferences ----

    fun setTheme(preset: ShadeThemePreset) = viewModelScope.launch { prefs.setTheme(preset) }
    fun setAccent(preset: AccentPreset) = viewModelScope.launch { prefs.setAccent(preset) }

    fun setAppIcon(preset: AppIconPreset) = viewModelScope.launch {
        prefs.setAppIcon(preset)
        AppIconManager.applyIcon(getApplication(), preset)
    }
    fun setPrivateSession(enabled: Boolean) = viewModelScope.launch {
        prefs.setPrivateSession(enabled)
        showToast(if (enabled) "Private session active (history paused)" else "Private session off")
    }
    fun setSkipExplicit(enabled: Boolean) = viewModelScope.launch { prefs.setSkipExplicit(enabled) }
    fun setPauseOnHeadphonesUnplugged(enabled: Boolean) = viewModelScope.launch { prefs.setPauseOnHeadphonesUnplugged(enabled) }
    fun setAutoResumeOnBluetoothReconnect(enabled: Boolean) = viewModelScope.launch { prefs.setAutoResumeOnBluetoothReconnect(enabled) }
    fun setHeadsetLongPressAction(action: String) = viewModelScope.launch { prefs.setHeadsetLongPressAction(action) }
    fun setHideLockScreenDetails(enabled: Boolean) = viewModelScope.launch { prefs.setHideLockScreenDetails(enabled) }
    fun setPauseOnOtherAppAudio(enabled: Boolean) = viewModelScope.launch { prefs.setPauseOnOtherAppAudio(enabled) }
    fun setDuckOnNotifications(enabled: Boolean) = viewModelScope.launch { prefs.setDuckOnNotifications(enabled) }
    fun setResumeOnWiredConnect(enabled: Boolean) = viewModelScope.launch { prefs.setResumeOnWiredConnect(enabled) }
    fun setBtAutoResumeSameDeviceOnly(enabled: Boolean) = viewModelScope.launch { prefs.setBtAutoResumeSameDeviceOnly(enabled) }
    fun setBtAutoResumeWindowMin(minutes: Int) = viewModelScope.launch { prefs.setBtAutoResumeWindowMin(minutes) }
    fun setResumeAfterCalls(enabled: Boolean) = viewModelScope.launch { prefs.setResumeAfterCalls(enabled) }
    fun setSaveSearchHistory(enabled: Boolean) = viewModelScope.launch { prefs.setSaveSearchHistory(enabled) }
    fun setPlaySearchFromResults(enabled: Boolean) = viewModelScope.launch { prefs.setPlaySearchFromResults(enabled) }
    fun setPlaybackSpeed(speed: Float) = viewModelScope.launch { prefs.setPlaybackSpeed(speed) }
    fun setEqEnabled(enabled: Boolean) {
        audioEngine.applyEqualizer(enabled, settings.value.eqBandGainsMb, settings.value.extraBassPercent)
        viewModelScope.launch { prefs.setEqEnabled(enabled) }
    }
    fun setEqPreset(preset: EqPreset) {
        val nextBands = if (preset == EqPreset.CUSTOM) {
            settings.value.eqCustomBandGainsMb
        } else {
            preset.gainsMb
        }
        audioEngine.applyEqualizer(settings.value.eqEnabled, nextBands, settings.value.extraBassPercent)
        viewModelScope.launch { prefs.setEqPreset(preset) }
    }
    fun updateEqBand(index: Int, gainMb: Int) {
        val updated = settings.value.eqBandGainsMb.toMutableList()
        if (index in updated.indices) {
            val quantizedMb = (kotlin.math.round(gainMb / 50.0) * 50.0).toInt().coerceIn(-1200, 1200)
            updated[index] = quantizedMb
            audioEngine.applyEqualizer(settings.value.eqEnabled, updated, settings.value.extraBassPercent)
            viewModelScope.launch { prefs.setEqBandGains(updated) }
        }
    }
    fun setExtraBassPercent(percent: Int) {
        val quantized = com.example.audio.ParametricEqDsp.quantizeExtraBassPercent(percent)
        audioEngine.applyEqualizer(settings.value.eqEnabled, settings.value.eqBandGainsMb, quantized)
        viewModelScope.launch { prefs.setExtraBassPercent(quantized) }
    }
    fun setBassBoost(strength: Int) = viewModelScope.launch { prefs.setBassBoost(strength) }
    fun nudgeLyricsOffset(deltaMs: Int) = viewModelScope.launch {
        prefs.setLyricsOffset(settings.value.lyricsOffsetMs + deltaMs)
    }
    fun resetLyricsOffset() = viewModelScope.launch { prefs.setLyricsOffset(0) }

    fun setSkipSponsorSegments(enabled: Boolean) = viewModelScope.launch {
        prefs.setSkipSponsorSegments(enabled)
        audioEngine.setSkipSponsorSegments(enabled)
    }

    fun setHideShortSongsEnabled(enabled: Boolean) = viewModelScope.launch {
        prefs.setHideShortSongsEnabled(enabled)
        val threshold = settings.value.minSongDurationMs
        repository.updateShortSongRule(enabled, threshold)
        audioEngine.setShortSongRule(enabled, threshold)
        if (enabled) {
            launch(Dispatchers.IO) { repository.cleanupCachedShortSongs(threshold) }
        }
    }

    fun setMinSongDurationMs(durationMs: Long) = viewModelScope.launch {
        val safe = durationMs.coerceIn(5_000L, 600_000L)
        prefs.setMinSongDurationMs(safe)
        val enabled = settings.value.hideShortSongsEnabled
        repository.updateShortSongRule(enabled, safe)
        audioEngine.setShortSongRule(enabled, safe)
        if (enabled) {
            launch(Dispatchers.IO) { repository.cleanupCachedShortSongs(safe) }
        }
    }

    fun setAutoDownloadPlaylistEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setAutoDownloadPlaylistEnabled(enabled)
            if (enabled) {
                showToast("Smart Downloads enabled")
                syncAutoDownloadedPlaylist()
            } else {
                autoDownloadSyncJob?.cancel()
                showToast("Smart Downloads turned off")
            }
        }
    }

    fun setAutoDownloadPlaylistCount(count: Int) {
        viewModelScope.launch {
            val clamped = count.coerceIn(5, 100)
            prefs.setAutoDownloadPlaylistCount(clamped)
            if (settings.value.autoDownloadPlaylistEnabled) {
                syncAutoDownloadedPlaylist()
            }
        }
    }

    fun setSmartDownloadWifiOnly(wifiOnly: Boolean) = viewModelScope.launch {
        prefs.setSmartDownloadWifiOnly(wifiOnly)
        if (settings.value.autoDownloadPlaylistEnabled) {
            scheduleAutoDownloadedSync(immediate = true)
        }
    }

    fun setSmartDownloadMaxStorageGb(maxGb: Float) = viewModelScope.launch {
        prefs.setSmartDownloadMaxStorageGb(maxGb)
        if (settings.value.autoDownloadPlaylistEnabled) {
            scheduleAutoDownloadedSync(immediate = true)
        }
    }

    fun setSmartDownloadQuality(quality: String) = viewModelScope.launch {
        prefs.setSmartDownloadQuality(quality)
    }

    fun setSmartDownloadSchedule(schedule: String) = viewModelScope.launch {
        prefs.setSmartDownloadSchedule(schedule)
    }

    fun togglePinSmartTrack(track: Track) {
        viewModelScope.launch {
            val nowPinned = prefs.togglePinnedSmartTrack(track.id)
            if (nowPinned) repository.clearTrackCooldown(track.id)
            showToast(if (nowPinned) "Pinned \"${track.title}\" to Smart Downloads" else "Unpinned \"${track.title}\"")
            if (settings.value.autoDownloadPlaylistEnabled) {
                syncAutoDownloadedPlaylist()
            }
        }
    }

    fun blockSmartTrack(track: Track) {
        viewModelScope.launch {
            prefs.blockSmartTrack(track.id, track.title, track.artist, track.artworkUrl)
            repository.markDislikedTrackAdded(track.id)
            repository.removeTrackFromNamedPlaylist(ShadeRepository.SMART_DOWNLOADS_PLAYLIST_NAME, track.id)
            if (track.id in settings.value.autoDownloadedTrackIds) {
                val manualIds = repository.getManualDownloadTrackIds()
                if (track.id !in manualIds) {
                    runCatching { repository.removeDownload(track.id) }
                }
            }
            showToast("Excluded \"${track.title}\" from Smart Downloads")
            if (settings.value.autoDownloadPlaylistEnabled) {
                syncAutoDownloadedPlaylist()
            }
        }
    }

    fun resetSmartDownloadLearning() {
        viewModelScope.launch {
            repository.resetSmartDownloadLearning()
            prefs.resetSmartDownloadLearning()
            _smartDownloadReasons.value = emptyMap()
            showToast("Smart Downloads learning reset")
            if (settings.value.autoDownloadPlaylistEnabled) {
                syncAutoDownloadedPlaylist()
            }
        }
    }

    private fun scheduleAutoDownloadedSync(immediate: Boolean = false) {
        if (!settings.value.autoDownloadPlaylistEnabled) return
        autoDownloadSyncJob?.cancel()
        autoDownloadSyncJob = viewModelScope.launch {
            if (!immediate) delay(2_500L)
            syncAutoDownloadedPlaylist()
        }
    }

    suspend fun syncAutoDownloadedPlaylist() = withContext(Dispatchers.IO) {
        val currentSettings = prefs.settings.first()
        if (!currentSettings.autoDownloadPlaylistEnabled) return@withContext

        val blockedArtistsSet = blockedArtists.value.map { it.artistNameLower }.toSet()
        val alreadyDownloadedIds = repository.getDownloadedTracksSnapshot().map { it.id }.toSet()
        val manualDownloadIds = repository.getManualDownloadTrackIds()

        val homeStateSnap = _homeState.value
        val discoveryPool = homeStateSnap.shelves.flatMap { it.tracks } +
            homeStateSnap.suggestedPlaylists.flatMap { it.tracks }
        val coldStartPool = homeStateSnap.daylistTracks + discoveryPool

        val plan = repository.computeSmartDownloadPlan(
            existingSmartIds = currentSettings.autoDownloadedTrackIds,
            manualDownloadIds = manualDownloadIds,
            alreadyDownloadedIds = alreadyDownloadedIds,
            pinnedIds = currentSettings.pinnedSmartTrackIds,
            blockedTrackIds = currentSettings.blockedSmartTrackIds,
            blockedArtists = blockedArtistsSet,
            skipExplicit = currentSettings.skipExplicit,
            favoriteArtists = currentSettings.favoriteArtists,
            discoveryCandidates = discoveryPool,
            coldStartCandidates = coldStartPool,
            limit = currentSettings.autoDownloadPlaylistCount
        )

        repository.migrateLegacySmartDownloadsPlaylistIfNeeded()

        if (plan.targetTracks.isNotEmpty()) {
            repository.upsertNamedPlaylist(
                name = ShadeRepository.SMART_DOWNLOADS_PLAYLIST_NAME,
                description = "Auto-updated offline playlist from your listening & favorites",
                tracks = plan.targetTracks
            )
        }

        // Remove songs that decayed or dropped out (never touch manual Downloads)
        plan.toRemoveIds.forEach { staleId ->
            repository.removeTrackFromNamedPlaylist(ShadeRepository.SMART_DOWNLOADS_PLAYLIST_NAME, staleId)
            if (staleId !in manualDownloadIds) {
                runCatching { repository.removeDownload(staleId) }
            }
        }

        repository.updateSmartDownloadLearning(
            removedIds = plan.toRemoveIds,
            reasons = plan.reasons
        )
        _smartDownloadReasons.value = plan.reasons

        val targetIds = plan.targetTracks.map { it.id }.toSet()
        prefs.setAutoDownloadedTrackIds(targetIds)
        prefs.setLastSmartDownloadSyncDayKey(TasteRecommendationEngine.todayDayKey())

        // Enforce device/network/battery/storage/cap rules before downloading new tracks
        if (plan.toDownload.isNotEmpty()) {
            val currentSmartBytes = repository.getSmartDownloadsTotalBytes(currentSettings.autoDownloadedTrackIds)
            val eligibility = SmartDownloadDeviceGuard.checkEligibility(
                context = getApplication(),
                wifiOnly = currentSettings.smartDownloadWifiOnly,
                maxStorageGb = currentSettings.smartDownloadMaxStorageGb,
                currentSmartBytes = currentSmartBytes,
                requireChargingForSchedule = currentSettings.smartDownloadSchedule == "charging_wifi"
            )
            if (eligibility == SmartDownloadBlockReason.OK) {
                val preferLowBitrate = currentSettings.smartDownloadQuality != "high"
                repository.downloadTracks(plan.toDownload, preferLowBitrate = preferLowBitrate)
            }
        }
    }

    private suspend fun buildDailySuggestedPlaylists(
        taste: UserTasteProfile,
        currentSettings: UserSettings,
        seed: Int
    ): List<SuggestedPlaylist> = coroutineScope {
        val history = repository.getPlayHistorySnapshot()
        val liked = repository.getLikedTracksSnapshot()
        val blockedLower = blockedArtists.value.mapTo(HashSet()) { it.artistNameLower }
        val recContext = repository.buildRecommendationContext(currentSettings, blockedLower)
        val trackMetaMap = recContext.trackMetadata
        val existingCache = repository.getCachedAutoPlaylists()

        val hasOneDay = TasteRecommendationEngine.hasOneDayElapsedSinceFirstPlay(
            firstPlayMs = currentSettings.firstPlayTimestampMs,
            history = history,
            liked = liked
        )
        val hasSelectedArtists = currentSettings.favoriteArtists.isNotEmpty()
        if (!hasOneDay && !hasSelectedArtists && existingCache.isEmpty()) {
            return@coroutineScope emptyList()
        }

        val todayKey = TasteRecommendationEngine.todayDayKey()
        val daySeed = TasteRecommendationEngine.dailySeed() + seed
        val forceRefresh = seed > 0

        val artistSpecs = TasteRecommendationEngine.buildArtistPlaylistSpecs(
            favoriteArtists = currentSettings.favoriteArtists,
            topArtists = taste.topArtists,
            daySeed = daySeed
        )
        val dailySpecs = if (hasOneDay) {
            TasteRecommendationEngine.buildDailyPlaylistSpecs(
                history = history,
                liked = liked,
                taste = taste,
                daySeed = daySeed,
                trackMetadata = trackMetaMap
            )
        } else {
            emptyList()
        }
        val specs = (artistSpecs + dailySpecs).distinctBy { it.id }

        // Gather external candidate tracks in parallel (gracefully yields empty list when offline)
        val fetchedCandidates = specs.map { spec ->
            async {
                val similar = if (spec.useSimilarFromTopSeed && spec.seedTracks.isNotEmpty()) {
                    runCatching { repository.fetchSimilarTracks(spec.seedTracks.first(), 15) }
                        .getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                val queried = runCatching {
                    repository.fetchInterleavedTracks(
                        queries = spec.queries,
                        perQueryLimit = if (spec.requiredLanguage != null) 14 else 10,
                        totalLimit = if (spec.requiredLanguage != null) 35 else 25
                    )
                }.getOrDefault(emptyList())

                val rawAll = (spec.seedTracks + similar + queried).distinctBy { it.id }
                val classifiedTracks = if (spec.requiredLanguage != null) {
                    rawAll.map { candidate ->
                        async {
                            val cached = trackMetaMap[candidate.id]
                            if (cached != null) {
                                val cls = cached.toLanguageClassification()
                                if (cls.source == LanguageSource.MANUAL ||
                                    (cls.language != TrackLanguage.UNKNOWN &&
                                        cls.confidence >= TrackLanguageClassifier.MIN_CONFIDENT_THRESHOLD)
                                ) {
                                    candidate.copy(
                                        language = cls.language,
                                        languageConfidence = cls.confidence,
                                        languageSource = cls.source
                                    )
                                } else {
                                    kotlinx.coroutines.withTimeoutOrNull(2_500L) {
                                        repository.classifyAndCacheTrackLanguage(candidate, fetchLyricsIfMissing = true)
                                    } ?: candidate
                                }
                            } else {
                                kotlinx.coroutines.withTimeoutOrNull(2_500L) {
                                    repository.classifyAndCacheTrackLanguage(candidate, fetchLyricsIfMissing = true)
                                } ?: candidate
                            }
                        }
                    }.awaitAll()
                } else {
                    rawAll
                }

                val similarIds = similar.mapIndexed { idx, t -> t.id to (1.0 - idx.toDouble() / (similar.size + 1)) }.toMap()
                classifiedTracks.mapIndexed { idx, t ->
                    RecommendationCandidate(
                        track = t,
                        similarityScore = similarIds[t.id] ?: 0.0,
                        popularityScore = if (spec.id == "trending_popular_mix") {
                            (1.0 - idx.toDouble() / (classifiedTracks.size + 1)).coerceIn(0.1, 1.0)
                        } else 0.0
                    )
                }
            }
        }.awaitAll().flatten().distinctBy { it.track.id }

        val generator = AutoPlaylistCatalogGenerator(RecommendationConfig.DEFAULT)
        val generated = generator.generateAll(
            context = recContext,
            candidatePool = fetchedCandidates,
            existingCache = existingCache,
            forceRefresh = forceRefresh
        )

        if (generated.isNotEmpty()) {
            repository.saveCachedAutoPlaylists(
                generated.map { g ->
                    CachedAutoPlaylist(
                        playlist = g.playlist,
                        cadence = g.cadence,
                        periodKey = g.periodKey,
                        generatedAtMs = g.generatedAtMs
                    )
                }
            )
        }

        val resolved = generated.map { it.playlist }

        if (resolved.isNotEmpty() && currentSettings.lastSuggestedDayKey != todayKey) {
            prefs.setLastSuggestedDayKey(todayKey)
            val savedPlaylists = repository.getPlaylistsSnapshot()
            resolved.forEach { suggested ->
                if (savedPlaylists.any { it.name.equals(suggested.title, ignoreCase = true) }) {
                    repository.upsertNamedPlaylist(
                        name = suggested.title,
                        description = suggested.subtitle,
                        tracks = suggested.tracks
                    )
                }
            }
        }
        resolved
    }

    // ---- In-App Updates (Supabase) ----

    fun checkForAppUpdate() {
        viewModelScope.launch {
            val remote = updateManager.checkForUpdate()
            if (remote == null) {
                _updateState.value = AppUpdateUiState()
                return@launch
            }
            val existingApk = updateManager.getExistingDownloadedApk(remote.versionCode)
            _updateState.update {
                it.copy(
                    availableUpdate = remote,
                    downloadedApkPath = existingApk?.absolutePath,
                    errorMessage = null
                )
            }
            maybePostFirstTimeUpdateNotification(remote)
        }
    }

    private suspend fun maybePostFirstTimeUpdateNotification(update: com.example.update.AppUpdateInfo) {
        val persistedSettings = prefs.settings.first()
        if (update.versionCode > persistedSettings.lastNotifiedUpdateVersionCode) {
            updateManager.postFirstTimeUpdateNotification(update)
            prefs.setLastNotifiedUpdateVersionCode(update.versionCode)
        }
    }

    fun onNotificationPermissionGranted() {
        val update = _updateState.value.availableUpdate ?: return
        viewModelScope.launch {
            maybePostFirstTimeUpdateNotification(update)
        }
    }

    fun startUpdateDownloadAndInstall() {
        val state = _updateState.value
        val update = state.availableUpdate ?: return
        if (state.isDownloading) return

        // If already downloaded, launch Android's package installer directly
        val existingFile = state.downloadedApkPath?.let { File(it) }?.takeIf { it.exists() }
            ?: updateManager.getExistingDownloadedApk(update.versionCode)
        if (existingFile != null) {
            launchInstallerForFile(existingFile)
            return
        }

        updateDownloadJob?.cancel()
        updateDownloadJob = viewModelScope.launch {
            _updateState.update {
                it.copy(
                    isDownloading = true,
                    downloadProgress = 0f,
                    downloadedBytes = 0L,
                    totalBytes = -1L,
                    needsInstallPermission = false,
                    errorMessage = null
                )
            }

            val result = updateManager.downloadApk(update) { downloaded, total, progress ->
                _updateState.update {
                    it.copy(
                        downloadedBytes = downloaded,
                        totalBytes = total,
                        downloadProgress = progress
                    )
                }
            }

            result.onSuccess { apkFile ->
                _updateState.update {
                    it.copy(
                        isDownloading = false,
                        downloadProgress = 1f,
                        downloadedApkPath = apkFile.absolutePath,
                        errorMessage = null
                    )
                }
                launchInstallerForFile(apkFile)
            }.onFailure { err ->
                _updateState.update {
                    it.copy(
                        isDownloading = false,
                        errorMessage = err.localizedMessage ?: "Update download failed. Tap to retry."
                    )
                }
            }
        }
    }

    fun retryInstallIfPermissionGranted() {
        val state = _updateState.value
        if (!state.needsInstallPermission) return
        val apkFile = state.downloadedApkPath?.let { File(it) }?.takeIf { it.exists() } ?: return
        if (updateManager.canRequestPackageInstalls()) {
            launchInstallerForFile(apkFile)
        }
    }

    private fun launchInstallerForFile(apkFile: File) {
        when (updateManager.launchInstall(apkFile)) {
            InstallLaunchResult.LAUNCHED -> {
                _updateState.update { it.copy(needsInstallPermission = false, errorMessage = null) }
            }
            InstallLaunchResult.NEEDS_PERMISSION -> {
                _updateState.update {
                    it.copy(
                        needsInstallPermission = true,
                        errorMessage = null
                    )
                }
                showToast("Enable \"Allow from this source\" for JellyBeat to finish installing.")
            }
            InstallLaunchResult.FAILED -> {
                _updateState.update {
                    it.copy(
                        needsInstallPermission = false,
                        errorMessage = "Could not open installer. Tap to try again."
                    )
                }
            }
        }
    }

    fun markNotInterested(track: Track) {
        dislikeTrack(track)
    }

    private fun removeTrackFromDiscoverUi(trackId: String) {
        _discoverState.update { cur ->
            val updated = cur.sections.mapNotNull { sec ->
                val kept = sec.tracks.filterNot { it.id == trackId }
                if (kept.isEmpty()) null else sec.copy(tracks = kept)
            }
            cur.copy(sections = updated)
        }
    }

    private suspend fun buildDiscoverUserContext(): DiscoverUserContext {
        val s = settings.value
        val liked = likedTrackIds.value
        val history = runCatching { repository.getPlayHistorySnapshot() }.getOrDefault(emptyList())
        val events = runCatching { repository.getAllPlayEventsSnapshot() }.getOrDefault(emptyList())
        val metadata = trackMetadata.value

        val playCounts = mutableMapOf<String, Int>()
        history.forEach { entry ->
            playCounts[entry.trackId] = (playCounts[entry.trackId] ?: 0) + 1
        }
        events.forEach { ev ->
            playCounts[ev.trackId] = maxOf(playCounts[ev.trackId] ?: 0, 1)
        }

        val genreFreq = mutableMapOf<String, Int>()
        val artistFreq = mutableMapOf<String, Int>()
        history.forEach { entry ->
            val g = metadata[entry.trackId]?.resolvedGenre?.ifBlank { entry.genre } ?: entry.genre
            if (g.isNotBlank() && !g.equals("Music", true) && !g.equals("Local", true)) {
                val gl = g.lowercase()
                genreFreq[gl] = (genreFreq[gl] ?: 0) + 1
            }
            val a = entry.artist.lowercase().trim()
            if (a.isNotBlank() && a != "unknown artist") {
                artistFreq[a] = (artistFreq[a] ?: 0) + 1
            }
        }
        likedTracks.value.forEach { t ->
            val g = metadata[t.id]?.resolvedGenre?.ifBlank { t.genre } ?: t.genre
            if (g.isNotBlank() && !g.equals("Music", true) && !g.equals("Local", true)) {
                val gl = g.lowercase()
                genreFreq[gl] = (genreFreq[gl] ?: 0) + 2
            }
            val a = t.artist.lowercase().trim()
            if (a.isNotBlank() && a != "unknown artist") {
                artistFreq[a] = (artistFreq[a] ?: 0) + 2
            }
        }
        s.favoriteArtists.forEach { fav ->
            val a = fav.lowercase().trim()
            if (a.isNotBlank()) artistFreq[a] = (artistFreq[a] ?: 0) + 3
        }

        val topGenres = genreFreq.entries.sortedByDescending { it.value }.take(6).map { it.key }.toSet()
        val topArtists = artistFreq.entries.sortedByDescending { it.value }.take(15).map { it.key }.toSet()
        val blockedArtistsLower = blockedArtists.value.map { it.artistNameLower }.toSet()

        return DiscoverUserContext(
            likedTrackIds = liked,
            playCountsByTrackId = playCounts,
            notInterestedTrackIds = s.blockedSmartTrackIds,
            blockedArtistsLower = blockedArtistsLower,
            topGenresLower = topGenres,
            topArtistsLower = topArtists,
            hasListeningHistory = history.isNotEmpty() || liked.isNotEmpty()
        )
    }

    private fun applyDiscoverSnapshot(
        snapshot: com.example.data.repository.CachedDiscoverSnapshot,
        selectedDecade: DecadeFilter,
        user: DiscoverUserContext
    ): List<DiscoverSectionData> {
        val rawOrdered = buildList {
            DiscoverSectionId.entries.forEach { id ->
                val rawTracks = if (id == DiscoverSectionId.THROUGH_THE_DECADES) {
                    snapshot.decadeTracks[selectedDecade] ?: snapshot.sections[id].orEmpty()
                } else {
                    snapshot.sections[id].orEmpty()
                }
                if (rawTracks.isNotEmpty()) {
                    add(
                        DiscoverSectionData(
                            id = id,
                            tracks = rawTracks,
                            hasMore = true,
                            nextPage = 1
                        )
                    )
                }
            }
        }
        return DiscoverFilterEngine.buildFilteredSections(
            orderedRawSections = rawOrdered,
            user = user,
            perSectionLimit = 12
        )
    }

    fun loadDiscoverIfNeeded(forceRefresh: Boolean = false) {
        val current = _discoverState.value
        if (!forceRefresh && current.sections.isNotEmpty() && !current.isLoading) return
        if (discoverLoadJob?.isActive == true && !forceRefresh) return

        discoverLoadJob?.cancel()
        discoverLoadJob = viewModelScope.launch {
            val selectedDecade = _discoverState.value.selectedDecade
            val user = withContext(Dispatchers.IO) { buildDiscoverUserContext() }

            // 1. Show cached snapshot immediately if available
            val cached = withContext(Dispatchers.IO) { discoverRepository.readCachedSnapshot() }
            if (cached != null) {
                val cachedSections = applyDiscoverSnapshot(cached, selectedDecade, user)
                if (cachedSections.isNotEmpty()) {
                    _discoverState.update {
                        it.copy(
                            sections = cachedSections,
                            isLoading = false,
                            isRefreshing = forceRefresh || !discoverRepository.isCacheFresh(cached),
                            errorMessage = null
                        )
                    }
                    if (!forceRefresh && discoverRepository.isCacheFresh(cached)) {
                        return@launch
                    }
                }
            }

            _discoverState.update {
                it.copy(
                    isLoading = it.sections.isEmpty(),
                    isRefreshing = it.sections.isNotEmpty(),
                    errorMessage = null
                )
            }

            try {
                val fresh = discoverRepository.fetchFreshDiscoverSnapshot(
                    user = user,
                    selectedDecade = selectedDecade,
                    onPartialSnapshot = { partial ->
                        val partialFiltered = applyDiscoverSnapshot(partial, selectedDecade, user)
                        if (partialFiltered.isNotEmpty()) {
                            _discoverState.update { state ->
                                state.copy(
                                    sections = partialFiltered,
                                    isLoading = false,
                                    isRefreshing = true,
                                    errorMessage = null
                                )
                            }
                        }
                    }
                )
                val filtered = applyDiscoverSnapshot(fresh, selectedDecade, user)
                _discoverState.update { state ->
                    if (filtered.isEmpty() && state.sections.isEmpty()) {
                        state.copy(
                            isLoading = false,
                            isRefreshing = false,
                            errorMessage = "Couldn't load Discover right now. Check your connection and try again."
                        )
                    } else {
                        state.copy(
                            sections = if (filtered.isNotEmpty()) filtered else state.sections,
                            isLoading = false,
                            isRefreshing = false,
                            errorMessage = null
                        )
                    }
                }
            } catch (_: Exception) {
                _discoverState.update { state ->
                    state.copy(
                        isLoading = false,
                        isRefreshing = false,
                        errorMessage = if (state.sections.isEmpty()) {
                            "Couldn't load Discover right now. Check your connection and try again."
                        } else {
                            null
                        }
                    )
                }
            }
        }
    }

    fun selectDiscoverDecade(decade: DecadeFilter) {
        if (_discoverState.value.selectedDecade == decade &&
            _discoverState.value.sections.any { it.id == DiscoverSectionId.THROUGH_THE_DECADES }
        ) return

        _discoverState.update { it.copy(selectedDecade = decade, isDecadeLoading = true) }
        discoverDecadeJob?.cancel()
        discoverDecadeJob = viewModelScope.launch {
            val user = withContext(Dispatchers.IO) { buildDiscoverUserContext() }
            val otherIds = _discoverState.value.sections
                .filter { it.id != DiscoverSectionId.THROUGH_THE_DECADES }
                .flatMap { it.tracks }
                .map { it.id }.toSet()
            val otherKeys = _discoverState.value.sections
                .filter { it.id != DiscoverSectionId.THROUGH_THE_DECADES }
                .flatMap { it.tracks }
                .map { DiscoverFilterEngine.normalizeTrackKey(it.title, it.artist) }.toSet()

            val cachedDecade = withContext(Dispatchers.IO) {
                discoverRepository.readCachedSnapshot()?.decadeTracks?.get(decade)
            }
            val raw = if (!cachedDecade.isNullOrEmpty()) {
                cachedDecade
            } else {
                runCatching { discoverRepository.fetchDecadeTracks(decade, page = 0) }.getOrDefault(emptyList())
            }
            val kept = DiscoverFilterEngine.filterAdditionalTracks(
                candidates = raw,
                user = user,
                alreadyShownIds = otherIds,
                alreadyShownKeys = otherKeys
            ).take(12)

            _discoverState.update { state ->
                val withoutDecade = state.sections.filterNot { it.id == DiscoverSectionId.THROUGH_THE_DECADES }
                val updated = if (kept.isNotEmpty()) {
                    withoutDecade + DiscoverSectionData(
                        id = DiscoverSectionId.THROUGH_THE_DECADES,
                        tracks = kept,
                        hasMore = true,
                        nextPage = 1
                    )
                } else {
                    withoutDecade
                }
                state.copy(sections = updated, isDecadeLoading = false)
            }
        }
    }

    fun loadMoreDiscoverSection(sectionId: DiscoverSectionId) {
        val state = _discoverState.value
        val section = state.sections.firstOrNull { it.id == sectionId } ?: return
        if (!section.hasMore || sectionId in state.loadingMoreSections) return

        _discoverState.update { it.copy(loadingMoreSections = it.loadingMoreSections + sectionId) }
        viewModelScope.launch {
            val user = withContext(Dispatchers.IO) { buildDiscoverUserContext() }
            val allShownIds = _discoverState.value.sections.flatMap { it.tracks }.map { it.id }.toSet()
            val allShownKeys = _discoverState.value.sections.flatMap { it.tracks }
                .map { DiscoverFilterEngine.normalizeTrackKey(it.title, it.artist) }.toSet()

            val fetched = runCatching {
                discoverRepository.loadMoreForSection(
                    sectionId = sectionId,
                    decade = _discoverState.value.selectedDecade,
                    user = user,
                    page = section.nextPage
                )
            }.getOrDefault(emptyList())

            val additions = DiscoverFilterEngine.filterAdditionalTracks(
                candidates = fetched,
                user = user,
                alreadyShownIds = allShownIds,
                alreadyShownKeys = allShownKeys
            )

            _discoverState.update { cur ->
                val updatedSections = cur.sections.map { sec ->
                    if (sec.id == sectionId) {
                        sec.copy(
                            tracks = sec.tracks + additions,
                            hasMore = additions.isNotEmpty() && sec.nextPage < 5,
                            nextPage = sec.nextPage + 1
                        )
                    } else {
                        sec
                    }
                }
                cur.copy(
                    sections = updatedSections,
                    loadingMoreSections = cur.loadingMoreSections - sectionId
                )
            }
        }
    }

    fun playDiscoverTrack(track: Track, queue: List<Track>) {
        playTrack(track, queue, PlayOrigin.DISCOVER)
    }

    fun playSurpriseMe() {
        val outside = _discoverState.value.sections
            .firstOrNull { it.id == DiscoverSectionId.OUTSIDE_YOUR_USUAL }
            ?.tracks.orEmpty()
        if (outside.isEmpty()) return
        val shuffled = outside.shuffled()
        playTrack(shuffled.first(), shuffled, PlayOrigin.DISCOVER)
    }

    fun showToast(message: String) {
        // Intentionally suppressed: bottom snackbar messages are disabled.
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    override fun onCleared() {
        super.onCleared()
        homeFeedJob?.cancel()
        updateDownloadJob?.cancel()
        audioEngine.setOnTrackStartedListener(null)
        audioEngine.setOnTrackUnplayableListener(null)
        audioEngine.setOnQueueLowListener(null)
    }
}
