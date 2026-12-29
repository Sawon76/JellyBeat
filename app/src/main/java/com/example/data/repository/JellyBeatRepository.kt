package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Immutable
import com.example.audio.ShortSongFilter
import com.example.cloud.CloudSyncManager
import com.example.cloud.CloudSyncMerger
import com.example.cloud.TrackIdentity
import com.example.data.local.BlockedArtistEntity
import com.example.data.local.CachedAutoPlaylist
import com.example.data.local.GeneratedPlaylistCacheStore
import com.example.data.local.LikedTrackEntity
import com.example.data.local.LocalAudioScanner
import com.example.data.local.OfflineStoragePaths
import com.example.data.local.PlayEngagementEvent
import com.example.data.local.PlayEngagementStore
import com.example.data.local.PlayHistoryEntity
import com.example.data.local.PlayOrigin
import com.example.data.local.PlaylistEntity
import com.example.data.local.PlaylistTrackEntity
import com.example.data.local.SearchHistoryStore
import com.example.data.local.SmartPlaylistConfig
import com.example.data.local.SmartPlaylistStore
import com.example.data.local.ShadeDao
import com.example.data.local.SyncTombstoneEntity
import com.example.data.local.SyncTombstoneTypes
import com.example.data.local.TrackMetadataEntity
import com.example.data.local.UserSettings
import com.example.data.local.toLanguageClassification
import com.example.data.local.toLikedEntity
import com.example.data.local.toTrack
import com.example.data.remote.DownloadTaskState
import com.example.data.remote.LrcLibClient
import com.example.data.remote.MusicCatalogClient
import com.example.data.remote.OfflineDownloadManager
import com.example.model.LanguageClassification
import com.example.model.LanguageSource
import com.example.model.LyricLine
import com.example.model.SyncedLyrics
import com.example.model.Track
import com.example.model.TrackLanguage
import com.example.security.InputSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar

@Immutable
data class ArtistStat(
    val artist: String,
    val playCount: Int,
    val totalMinutes: Int
)

@Immutable
data class TrackStat(
    val track: Track,
    val playCount: Int
)

@Immutable
data class ListeningStatsWindow(
    val totalPlays: Int = 0,
    val totalMinutes: Int = 0,
    val uniqueArtists: Int = 0,
    val topTracks: List<TrackStat> = emptyList(),
    val topArtists: List<ArtistStat> = emptyList(),
    val hourlyActivity: List<Int> = List(24) { 0 },
    val hourlyMinutes: List<Int> = List(24) { 0 }
)

@Immutable
data class ListeningStatsSummary(
    val totalPlays: Int = 0,
    val totalMinutes: Int = 0,
    val uniqueArtists: Int = 0,
    val topTracks: List<TrackStat> = emptyList(),
    val topArtists: List<ArtistStat> = emptyList(),
    val hourlyActivity: List<Int> = List(24) { 0 },
    val hourlyMinutes: List<Int> = List(24) { 0 },
    val today: ListeningStatsWindow = ListeningStatsWindow(),
    val last7Days: ListeningStatsWindow = ListeningStatsWindow(),
    val last30Days: ListeningStatsWindow = ListeningStatsWindow(),
    val allTime: ListeningStatsWindow = ListeningStatsWindow()
)

class ShadeRepository(
    private val context: Context,
    private val dao: ShadeDao,
    private val api: MusicCatalogClient = MusicCatalogClient(),
    private val lyricsClient: LrcLibClient = LrcLibClient()
) {
    companion object {
        const val SMART_DOWNLOADS_PLAYLIST_NAME = "Smart Downloads"
        const val LEGACY_AUTO_DOWNLOADED_PLAYLIST_NAME = "Auto Downloaded"
        const val MANUAL_DOWNLOADS_PLAYLIST_NAME = "Downloads"
    }

    private val localScanner = LocalAudioScanner(context)
    private val downloadManager = OfflineDownloadManager.getInstance(context, dao)
    private val engagementStore = PlayEngagementStore(context)
    private val smartPlaylistStore = SmartPlaylistStore(context)
    private val searchHistoryStore = SearchHistoryStore(context)
    private val metadataEnricher = TrackMetadataEnricher(dao)
    private val generatedPlaylistCache = GeneratedPlaylistCacheStore(context)
    private val cloudSync = CloudSyncManager.getInstance(context)

    val likedTracks: Flow<List<Track>> = combine(
        dao.observeLikedTracks(),
        dao.observeLocalFiles()
    ) { liked, localFiles ->
        liked.map { TrackIdentity.resolveTrackForDevice(it.toTrack(), localFiles) }
    }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)

    val likedTrackIds: Flow<Set<String>> = dao.observeLikedTracks()
        .map { list -> list.mapTo(HashSet(list.size)) { it.id } }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)

    val playlists: Flow<List<PlaylistEntity>> = dao.observePlaylists()
        .distinctUntilChanged()

    val allPlaylistTracks: Flow<Map<Long, List<Track>>> = combine(
        dao.observeAllPlaylistTracks(),
        dao.observeLocalFiles()
    ) { rows, localFiles ->
        rows.groupBy { it.playlistId }.mapValues { (_, list) ->
            list.map { TrackIdentity.resolveTrackForDevice(it.toTrack(), localFiles) }
        }
    }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)

    val localTracks: Flow<List<Track>> = dao.observeLocalFiles()
        .map { list -> list.map { it.toTrack() } }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)

    val downloadedTracks: Flow<List<Track>> = dao.observeDownloadedTracks()
        .map { list ->
            list.filter { OfflineStoragePaths.resolveAudioFile(context, it.localAudioPath) != null }
                .map { OfflineStoragePaths.toResolvedTrack(context, it) }
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)

    val downloadedTrackIds: Flow<Set<String>> = dao.observeDownloadedTracks()
        .map { list ->
            list.filter { OfflineStoragePaths.resolveAudioFile(context, it.localAudioPath) != null }
                .mapTo(HashSet()) { it.id }
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)

    val downloadedTotalBytes: Flow<Long> = dao.observeDownloadedTracks()
        .map { list ->
            list.filter { OfflineStoragePaths.resolveAudioFile(context, it.localAudioPath) != null }
                .sumOf { it.fileSizeBytes.coerceAtLeast(0L) }
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)

    val activeDownloads: StateFlow<Map<String, DownloadTaskState>> = downloadManager.activeDownloads

    val recentHistory: Flow<List<Track>> = dao.observePlayHistory()
        .map { list ->
            list.distinctBy { it.trackId }.take(25).map { it.toTrack() }
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)

    val blockedArtists: Flow<List<BlockedArtistEntity>> = dao.observeBlockedArtists()
        .distinctUntilChanged()

    val trackMetadataMap: Flow<Map<String, TrackMetadataEntity>> = dao.observeAllTrackMetadata()
        .map { list -> list.associateBy { it.trackId } }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)

    val listeningStats: Flow<ListeningStatsSummary> = combine(
        dao.observePlayHistory(),
        cloudSync.allInstallStats
    ) { history, installDocs ->
        if (history.isEmpty() && installDocs.isEmpty()) return@combine ListeningStatsSummary()

        fun buildWindow(entries: List<PlayHistoryEntity>): ListeningStatsWindow {
            if (entries.isEmpty()) return ListeningStatsWindow()
            val totalMs = entries.sumOf { it.playedMs.coerceAtLeast(30_000L) }
            val topTracks = entries
                .groupBy { it.trackId }
                .map { (_, group) -> TrackStat(group.first().toTrack(), group.size) }
                .sortedByDescending { it.playCount }
                .take(8)
            val topArtists = entries
                .groupBy { it.artist }
                .map { (artist, group) ->
                    ArtistStat(
                        artist = artist,
                        playCount = group.size,
                        totalMinutes = (group.sumOf { it.playedMs.coerceAtLeast(30_000L) } / 60_000L)
                            .toInt()
                            .coerceAtLeast(1)
                    )
                }
                .sortedByDescending { it.playCount }
                .take(6)
            val hours = MutableList(24) { 0 }
            val hourMs = LongArray(24)
            entries.forEach { entry ->
                val h = entry.hourOfDay
                if (h in 0..23) {
                    hours[h]++
                    hourMs[h] += entry.playedMs.coerceAtLeast(30_000L)
                }
            }
            val hourMins = List(24) { idx ->
                if (hours[idx] == 0) 0 else ((hourMs[idx] + 30_000L) / 60_000L).toInt().coerceAtLeast(1)
            }
            return ListeningStatsWindow(
                totalPlays = entries.size,
                totalMinutes = (totalMs / 60_000L).toInt().coerceAtLeast(1),
                uniqueArtists = entries.map { it.artist.lowercase() }.distinct().size,
                topTracks = topTracks,
                topArtists = topArtists,
                hourlyActivity = hours,
                hourlyMinutes = hourMins
            )
        }

        val now = System.currentTimeMillis()
        val startOfTodayMillis = java.util.Calendar.getInstance().apply {
            timeInMillis = now
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        val sevenDaysAgo = now - 7L * 24L * 60L * 60L * 1000L
        val thirtyDaysAgo = now - 30L * 24L * 60L * 60L * 1000L

        val localAllWindow = buildWindow(history)
        val allWindow = if (installDocs.isNotEmpty()) {
            val agg = CloudSyncMerger.aggregateInstallStats(installDocs)
            if (agg.totalPlays >= localAllWindow.totalPlays) {
                val topTracks = agg.trackCounts.entries
                    .sortedByDescending { it.value }
                    .take(8)
                    .mapNotNull { (id, count) ->
                        val meta = agg.trackMeta[id] ?: return@mapNotNull null
                        TrackStat(meta.toTrack(), count)
                    }
                val topArtists = agg.artistCounts.entries
                    .sortedByDescending { it.value }
                    .take(6)
                    .map { (artist, count) ->
                        val mins = ((agg.artistMs[artist] ?: 0L) / 60_000L).toInt().coerceAtLeast(1)
                        ArtistStat(artist = artist, playCount = count, totalMinutes = mins)
                    }
                val hourMins = List(24) { idx ->
                    val c = agg.hourlyPlays.getOrElse(idx) { 0 }
                    if (c == 0) 0 else ((agg.hourlyMs.getOrElse(idx) { 0L } + 30_000L) / 60_000L).toInt().coerceAtLeast(1)
                }
                ListeningStatsWindow(
                    totalPlays = agg.totalPlays,
                    totalMinutes = (agg.totalPlayedMs / 60_000L).toInt().coerceAtLeast(1),
                    uniqueArtists = agg.artistCounts.keys.map { it.lowercase() }.distinct().size,
                    topTracks = topTracks,
                    topArtists = topArtists,
                    hourlyActivity = agg.hourlyPlays,
                    hourlyMinutes = hourMins
                )
            } else {
                localAllWindow
            }
        } else {
            localAllWindow
        }

        val todayWindow = buildWindow(history.filter { it.playedAt >= startOfTodayMillis })
        val sevenWindow = buildWindow(history.filter { it.playedAt >= sevenDaysAgo })
        val thirtyWindow = buildWindow(history.filter { it.playedAt >= thirtyDaysAgo })

        ListeningStatsSummary(
            totalPlays = allWindow.totalPlays,
            totalMinutes = allWindow.totalMinutes,
            uniqueArtists = allWindow.uniqueArtists,
            topTracks = allWindow.topTracks,
            topArtists = allWindow.topArtists,
            hourlyActivity = allWindow.hourlyActivity,
            hourlyMinutes = allWindow.hourlyMinutes,
            today = todayWindow,
            last7Days = sevenWindow,
            last30Days = thirtyWindow,
            allTime = allWindow
        )
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    @Volatile
    private var shortSongFilterEnabled: Boolean = true

    @Volatile
    private var shortSongThresholdMs: Long = ShortSongFilter.MIN_SONG_DURATION_MS

    fun updateShortSongRule(enabled: Boolean, thresholdMs: Long) {
        shortSongFilterEnabled = enabled
        shortSongThresholdMs = thresholdMs.coerceAtLeast(1_000L)
    }

    /**
     * Background cleanup of previously cached short songs in Room so they stop showing
     * immediately after an app update without requiring the user to clear app data.
     */
    suspend fun cleanupCachedShortSongs(
        minDurationMs: Long = ShortSongFilter.MIN_SONG_DURATION_MS
    ) = withContext(Dispatchers.IO) {
        val safeMin = minDurationMs.coerceAtLeast(1_000L)
        runCatching { dao.deleteShortLocalFiles(safeMin) }
        runCatching { dao.deleteShortLikedTracks(safeMin) }
        runCatching { dao.deleteShortPlaylistTracks(safeMin) }
    }

    suspend fun searchMusic(
        query: String,
        limit: Int = 25,
        country: String? = null
    ): List<Track> = withContext(Dispatchers.IO) {
        val online = runCatching { api.searchMusic(query, limit, country) }.getOrDefault(emptyList())
        if (online.isNotEmpty()) {
            return@withContext ShortSongFilter.filterTracks(
                online,
                enabled = shortSongFilterEnabled,
                thresholdMs = shortSongThresholdMs
            )
        }

        // Offline fallback: search downloaded tracks & local device files
        val q = query.trim().lowercase()
        if (q.isEmpty()) return@withContext emptyList()
        val offlineDownloads = dao.getDownloadedTracksSnapshot()
            .filter { OfflineStoragePaths.resolveAudioFile(context, it.localAudioPath) != null }
            .map { OfflineStoragePaths.toResolvedTrack(context, it) }
        val localFiles = dao.getLocalFilesSnapshot().map { it.toTrack() }
        ShortSongFilter.filterTracks(
            (offlineDownloads + localFiles),
            enabled = shortSongFilterEnabled,
            thresholdMs = shortSongThresholdMs
        )
            .filter {
                it.title.lowercase().contains(q) ||
                    it.artist.lowercase().contains(q) ||
                    it.album.lowercase().contains(q)
            }
            .distinctBy { it.id }
            .take(limit)
    }

    suspend fun fetchInterleavedTracks(
        queries: List<Pair<String, String?>>,
        perQueryLimit: Int = 8,
        totalLimit: Int = 14
    ): List<Track> = api.fetchInterleavedQueries(queries, perQueryLimit, totalLimit)

    suspend fun fetchSimilarTracks(seedTrack: Track, limit: Int = 20): List<Track> =
        api.fetchSimilarTracks(seedTrack, limit)

    suspend fun fetchRadioRelatedWithRetry(seedTrack: Track, limit: Int = 35): List<Track> =
        api.fetchRadioRelatedWithRetry(seedTrack, limit)

    suspend fun fetchLyrics(track: Track): SyncedLyrics? = withContext(Dispatchers.IO) {
        val offline = dao.getDownloadedTrack(track.id)
        if (offline != null) {
            if (offline.lyricsInstrumental) {
                return@withContext SyncedLyrics(synced = false, instrumental = true, source = "OFFLINE")
            }
            if (offline.localLrcContent.isNotBlank()) {
                if (offline.lyricsSynced) {
                    val lines = lyricsClient.parseLrcLines(offline.localLrcContent)
                    if (lines.isNotEmpty()) {
                        return@withContext SyncedLyrics(
                            synced = true,
                            source = "OFFLINE",
                            lines = lines,
                            plainText = offline.localLrcContent
                        )
                    }
                } else {
                    val plainLines = offline.localLrcContent.lines()
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .map { LyricLine(-1L, it) }
                    if (plainLines.isNotEmpty()) {
                        return@withContext SyncedLyrics(
                            synced = false,
                            source = "OFFLINE",
                            lines = plainLines,
                            plainText = offline.localLrcContent
                        )
                    }
                }
            }
        }

        val fetched = lyricsClient.fetchLyrics(track)
        if (fetched != null) {
            if (offline != null && offline.localLrcContent.isBlank() && !offline.lyricsInstrumental) {
                dao.insertDownloadedTrack(
                    offline.copy(
                        localLrcContent = OfflineDownloadManager.serializeLyrics(fetched),
                        lyricsSynced = fetched.synced && fetched.lines.isNotEmpty(),
                        lyricsInstrumental = fetched.instrumental
                    )
                )
            }
            // Opportunistically classify & persist track language + mood/tempo/genre from freshly loaded lyrics
            classifyAndPersistTrackLanguageFromLyrics(track, fetched)
            runCatching { metadataEnricher.enrichTrackIfNeeded(track, lyrics = fetched) }
        }
        fetched
    }

    suspend fun getCachedAutoPlaylists(): Map<String, CachedAutoPlaylist> = withContext(Dispatchers.IO) {
        generatedPlaylistCache.loadAll()
    }

    suspend fun saveCachedAutoPlaylists(entries: List<CachedAutoPlaylist>) = withContext(Dispatchers.IO) {
        generatedPlaylistCache.saveAll(entries)
    }

    suspend fun enrichTrackMetadata(
        track: Track,
        lyrics: SyncedLyrics? = null,
        forceRefresh: Boolean = false
    ): TrackMetadataEntity = metadataEnricher.enrichTrackIfNeeded(track, lyrics = lyrics, forceRefresh = forceRefresh)

    suspend fun buildRecommendationContext(
        settings: UserSettings,
        blockedArtistsLower: Set<String>,
        nowMs: Long = System.currentTimeMillis()
    ): RecommendationContext = withContext(Dispatchers.IO) {
        RecommendationContext(
            history = dao.getAllPlayHistorySnapshot(),
            liked = dao.getAllLikedTracksSnapshot(),
            playlistTracks = dao.getAllPlaylistTracksSnapshot(),
            events = engagementStore.getAllEventsSnapshot(),
            learningState = engagementStore.getLearningState(),
            searchHistory = searchHistoryStore.loadAll(),
            favoriteArtists = settings.favoriteArtists,
            preferredLanguages = settings.preferredLanguages,
            blockedArtists = blockedArtistsLower,
            blockedTrackIds = settings.blockedSmartTrackIds,
            skipExplicit = settings.skipExplicit,
            hideShortSongs = settings.hideShortSongsEnabled,
            minSongDurationMs = settings.minSongDurationMs,
            trackMetadata = dao.getAllTrackMetadataSnapshot().associateBy { it.trackId },
            nowMs = nowMs
        )
    }

    suspend fun getTrackMetadataSnapshotMap(): Map<String, TrackMetadataEntity> = withContext(Dispatchers.IO) {
        dao.getAllTrackMetadataSnapshot().associateBy { it.trackId }
    }

    suspend fun setManualTrackLanguage(track: Track, language: TrackLanguage) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val existing = dao.getTrackMetadata(track.id)
        dao.upsertTrackMetadata(
            (existing ?: TrackMetadataEntity(trackId = track.id)).copy(
                language = language.code,
                languageConfidence = 1.0f,
                languageSource = LanguageSource.MANUAL.name,
                manualOverrideAt = now,
                updatedAt = now
            )
        )
    }

    suspend fun classifyAndCacheTrackLanguage(
        track: Track,
        fetchLyricsIfMissing: Boolean = false
    ): Track = withContext(Dispatchers.IO) {
        val existing = dao.getTrackMetadata(track.id)
        if (existing != null) {
            val stored = existing.toLanguageClassification()
            if (stored.source == LanguageSource.MANUAL ||
                (stored.language != TrackLanguage.UNKNOWN &&
                    stored.confidence >= TrackLanguageClassifier.MIN_CONFIDENT_THRESHOLD)
            ) {
                return@withContext track.copy(
                    language = stored.language,
                    languageConfidence = stored.confidence,
                    languageSource = stored.source
                )
            }
        }

        val offline = dao.getDownloadedTrack(track.id)
        val cachedLyrics: SyncedLyrics? = when {
            offline?.lyricsInstrumental == true -> SyncedLyrics(synced = false, instrumental = true, source = "OFFLINE")
            !offline?.localLrcContent.isNullOrBlank() -> SyncedLyrics(
                synced = offline?.lyricsSynced == true,
                instrumental = false,
                source = "OFFLINE",
                plainText = offline?.localLrcContent.orEmpty()
            )
            else -> lyricsClient.getCachedLyrics(track) ?: if (fetchLyricsIfMissing) {
                runCatching { lyricsClient.fetchLyrics(track) }.getOrNull()
            } else {
                null
            }
        }

        val result = TrackLanguageClassifier.classify(
            track = track,
            manualOverride = null,
            sourceMetadataLanguage = null,
            lyrics = cachedLyrics,
            rawLyricsText = offline?.localLrcContent
        )

        val now = System.currentTimeMillis()
        val shouldWrite = existing == null ||
            (LanguageSource.fromName(existing.languageSource) != LanguageSource.MANUAL &&
                (result.language != TrackLanguage.fromCode(existing.language) ||
                    result.confidence > existing.languageConfidence))
        if (shouldWrite) {
            dao.upsertTrackMetadata(
                (existing ?: TrackMetadataEntity(trackId = track.id)).copy(
                    language = result.language.code,
                    languageConfidence = result.confidence,
                    languageSource = result.source.name,
                    updatedAt = now
                )
            )
        }

        track.copy(
            language = result.language,
            languageConfidence = result.confidence,
            languageSource = result.source
        )
    }

    private suspend fun classifyAndPersistTrackLanguageFromLyrics(track: Track, lyrics: SyncedLyrics) {
        val existing = dao.getTrackMetadata(track.id)
        if (existing != null && LanguageSource.fromName(existing.languageSource) == LanguageSource.MANUAL) {
            return
        }
        val result = TrackLanguageClassifier.classify(track = track, lyrics = lyrics)
        val now = System.currentTimeMillis()
        dao.upsertTrackMetadata(
            (existing ?: TrackMetadataEntity(trackId = track.id)).copy(
                language = result.language.code,
                languageConfidence = result.confidence,
                languageSource = result.source.name,
                updatedAt = now
            )
        )
    }

    suspend fun runLibraryLanguageMigration(
        dryRun: Boolean = false,
        fetchOnlineLyrics: Boolean = false
    ): LanguageMigrationReport = withContext(Dispatchers.IO) {
        val migration = LibraryLanguageMigration(
            dao = dao,
            lyricsLookup = if (fetchOnlineLyrics) { t -> lyricsClient.fetchLyrics(t) } else null
        )
        migration.run(dryRun = dryRun)
    }

    fun downloadTrack(
        track: Track,
        preferLowBitrate: Boolean = false,
        onComplete: ((Boolean, Track) -> Unit)? = null
    ) {
        downloadManager.enqueueDownload(track, preferLowBitrate = preferLowBitrate, onComplete = onComplete)
    }

    fun downloadTracks(tracks: List<Track>, preferLowBitrate: Boolean = false) {
        downloadManager.enqueueBatchDownload(tracks, preferLowBitrate = preferLowBitrate)
    }

    fun cancelDownload(trackId: String) {
        downloadManager.cancelDownload(trackId)
    }

    suspend fun removeDownload(trackId: String) {
        downloadManager.removeDownload(trackId)
    }

    suspend fun getDownloadedTracksSnapshot(): List<Track> = withContext(Dispatchers.IO) {
        dao.getDownloadedTracksSnapshot()
            .filter { OfflineStoragePaths.resolveAudioFile(context, it.localAudioPath) != null }
            .map { OfflineStoragePaths.toResolvedTrack(context, it) }
    }

    suspend fun getTasteProfile(
        timeSlot: DayTimeSlot,
        favoriteArtists: List<String> = emptyList()
    ): UserTasteProfile {
        val history = dao.getPlayHistorySnapshot()
        val liked = dao.getLikedTracksSnapshot()
        val events = engagementStore.getEventsSnapshot()
        return TasteRecommendationEngine.buildTasteProfile(
            history = history,
            liked = liked,
            timeSlot = timeSlot,
            favoriteArtists = favoriteArtists,
            engagementEvents = events
        )
    }

    suspend fun recordPlayEngagement(
        trackId: String,
        origin: PlayOrigin,
        playedFull: Boolean,
        earlySkip: Boolean,
        isFavorite: Boolean,
        hourOfDay: Int,
        sessionId: Long,
        offlinePlay: Boolean,
        privateSession: Boolean,
        artist: String = "",
        secondsPlayed: Int = 0,
        nowMs: Long = System.currentTimeMillis()
    ) = withContext(Dispatchers.IO) {
        if (privateSession) return@withContext
        val weight = TasteRecommendationEngine.computePlayWeight(
            origin = origin,
            playedFull = playedFull,
            isFavorite = isFavorite
        )
        engagementStore.recordEvent(
            PlayEngagementEvent(
                trackId = trackId,
                dayKey = TasteRecommendationEngine.todayDayKey(nowMs),
                timestampMs = nowMs,
                origin = origin,
                playedFull = playedFull,
                isFavorite = isFavorite,
                weight = weight,
                earlySkip = earlySkip,
                hourOfDay = hourOfDay,
                sessionId = sessionId,
                offlinePlay = offlinePlay,
                artist = artist,
                secondsPlayed = secondsPlayed
            )
        )
        if (playedFull || isFavorite) {
            engagementStore.clearCooldownForTrack(trackId)
        }
    }

    suspend fun clearTrackCooldown(trackId: String) = withContext(Dispatchers.IO) {
        engagementStore.clearCooldownForTrack(trackId)
    }

    suspend fun computeSmartDownloadPlan(
        existingSmartIds: Set<String>,
        manualDownloadIds: Set<String>,
        alreadyDownloadedIds: Set<String>,
        pinnedIds: Set<String>,
        blockedTrackIds: Set<String>,
        blockedArtists: Set<String>,
        skipExplicit: Boolean,
        favoriteArtists: List<String>,
        discoveryCandidates: List<Track>,
        coldStartCandidates: List<Track>,
        limit: Int
    ): SmartDownloadPlan = withContext(Dispatchers.IO) {
        val history = dao.getPlayHistorySnapshot()
        val liked = dao.getLikedTracksSnapshot()
        val systemPlaylistIds = dao.getPlaylistsSnapshot()
            .filter {
                it.name.equals(SMART_DOWNLOADS_PLAYLIST_NAME, ignoreCase = true) ||
                    it.name.equals(LEGACY_AUTO_DOWNLOADED_PLAYLIST_NAME, ignoreCase = true) ||
                    it.name.equals(MANUAL_DOWNLOADS_PLAYLIST_NAME, ignoreCase = true)
            }
            .map { it.id }
            .toSet()
        val userPlaylistTracks = dao.getPlaylistsSnapshot()
            .filter { it.id !in systemPlaylistIds }
            .flatMap { dao.getPlaylistTracksSnapshot(it.id) }
        val events = engagementStore.getEventsSnapshot()
        val learningState = engagementStore.getLearningState()
        TasteRecommendationEngine.selectSmartDownloadTracks(
            history = history,
            liked = liked,
            userPlaylistTracks = userPlaylistTracks,
            events = events,
            learningState = learningState,
            existingSmartIds = existingSmartIds,
            manualDownloadIds = manualDownloadIds,
            alreadyDownloadedIds = alreadyDownloadedIds,
            pinnedIds = pinnedIds,
            blockedTrackIds = blockedTrackIds,
            blockedArtists = blockedArtists,
            skipExplicit = skipExplicit,
            favoriteArtists = favoriteArtists,
            discoveryCandidates = discoveryCandidates,
            coldStartCandidates = coldStartCandidates,
            limit = limit
        )
    }

    suspend fun updateSmartDownloadLearning(
        removedIds: Set<String>,
        reasons: Map<String, String>
    ) = withContext(Dispatchers.IO) {
        engagementStore.updateLearningAfterSync(removedIds = removedIds, reasons = reasons)
    }

    suspend fun getSmartDownloadReasons(): Map<String, String> = withContext(Dispatchers.IO) {
        engagementStore.getLearningState().reasons
    }

    suspend fun getSmartDownloadsTotalBytes(smartIds: Set<String>): Long = withContext(Dispatchers.IO) {
        if (smartIds.isEmpty()) return@withContext 0L
        dao.getDownloadedTracksSnapshot()
            .filter { it.id in smartIds }
            .sumOf { it.fileSizeBytes.coerceAtLeast(0L) }
    }

    suspend fun resetSmartDownloadLearning() = withContext(Dispatchers.IO) {
        engagementStore.clear()
    }

    suspend fun getManualDownloadTrackIds(): Set<String> = withContext(Dispatchers.IO) {
        val manualPlaylist = dao.getPlaylistsSnapshot().firstOrNull {
            it.name.equals(MANUAL_DOWNLOADS_PLAYLIST_NAME, ignoreCase = true)
        } ?: return@withContext emptySet()
        dao.getPlaylistTracksSnapshot(manualPlaylist.id).map { it.trackId }.toSet()
    }

    suspend fun hasExistingUserData(): Boolean = withContext(Dispatchers.IO) {
        dao.getPlayHistorySnapshot().isNotEmpty() ||
            dao.getLikedTracksSnapshot().isNotEmpty() ||
            dao.getPlaylistsSnapshot().isNotEmpty() ||
            dao.getDownloadedTracksSnapshot().isNotEmpty() ||
            dao.getLocalFilesSnapshot().isNotEmpty()
    }

    suspend fun resolveArtistAvatar(artistName: String): String = withContext(Dispatchers.IO) {
        api.resolveArtistAvatar(artistName, country = "IN")
    }

    suspend fun searchArtistSuggestions(query: String): List<ArtistSuggestion> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext emptyList()
        val seen = LinkedHashMap<String, ArtistSuggestion>()

        // 1. Official YouTube Music Artists search (returns real artist profile photos)
        val officialArtists = runCatching {
            api.searchArtists(clean, limit = 10, country = "IN")
        }.getOrDefault(emptyList())
        officialArtists.forEach { (artistName, avatarUrl) ->
            val key = artistName.lowercase()
            if (key !in seen) {
                seen[key] = ArtistSuggestion(
                    name = artistName,
                    category = "Artist",
                    artworkUrl = avatarUrl
                )
            }
        }

        // 2. Supplement with song-extracted artists if fewer than 6 official results
        if (seen.size < 6) {
            val tracks = runCatching { searchMusic(clean, limit = 14, country = "IN") }.getOrDefault(emptyList())
            tracks.forEach { track ->
                TasteRecommendationEngine.extractArtists(track.artist).forEach { artistName ->
                    val key = artistName.lowercase()
                    if (key !in seen) {
                        seen[key] = ArtistSuggestion(
                            name = artistName,
                            category = TasteRecommendationEngine.detectLanguage(track),
                            artworkUrl = track.artworkUrl
                        )
                    }
                }
            }
        }

        seen.values
            .sortedByDescending { it.name.contains(clean, ignoreCase = true) }
            .take(10)
    }

    suspend fun getPlayHistorySnapshot(): List<PlayHistoryEntity> = withContext(Dispatchers.IO) {
        dao.getPlayHistorySnapshot()
    }

    suspend fun getLikedTracksSnapshot(): List<LikedTrackEntity> = withContext(Dispatchers.IO) {
        dao.getLikedTracksSnapshot()
    }

    suspend fun getPlaylistsSnapshot(): List<PlaylistEntity> = withContext(Dispatchers.IO) {
        dao.getPlaylistsSnapshot()
    }

    suspend fun upsertNamedPlaylist(
        name: String,
        description: String,
        tracks: List<Track>
    ): Long = withContext(Dispatchers.IO) {
        val cleanName = name.trim()
        val existing = dao.getPlaylistsSnapshot().firstOrNull {
            it.name.equals(cleanName, ignoreCase = true)
        }
        val playlistId = existing?.id ?: dao.insertPlaylist(
            PlaylistEntity(name = cleanName, description = description.trim())
        )
        dao.clearPlaylistTracks(playlistId)
        tracks.distinctBy { it.id }.forEach { track ->
            dao.insertPlaylistTrack(
                PlaylistTrackEntity(
                    playlistId = playlistId,
                    trackId = track.id,
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    artworkUrl = track.artworkUrl,
                    audioUrl = track.audioUrl,
                    durationMs = track.durationMs,
                    source = track.source.name,
                    genre = track.genre,
                    codecBadge = track.codecBadge,
                    bitrateKbps = track.bitrateKbps
                )
            )
        }
        playlistId
    }

    suspend fun addTrackToNamedPlaylist(
        name: String,
        description: String,
        track: Track
    ): Long = withContext(Dispatchers.IO) {
        val cleanName = name.trim()
        val existing = dao.getPlaylistsSnapshot().firstOrNull {
            it.name.equals(cleanName, ignoreCase = true)
        }
        val playlistId = existing?.id ?: dao.insertPlaylist(
            PlaylistEntity(name = cleanName, description = description.trim())
        )
        dao.insertPlaylistTrack(
            PlaylistTrackEntity(
                playlistId = playlistId,
                trackId = track.id,
                title = track.title,
                artist = track.artist,
                album = track.album,
                artworkUrl = track.artworkUrl,
                audioUrl = track.audioUrl,
                durationMs = track.durationMs,
                source = track.source.name,
                genre = track.genre,
                codecBadge = track.codecBadge,
                bitrateKbps = track.bitrateKbps
            )
        )
        playlistId
    }

    suspend fun removeTrackFromNamedPlaylist(name: String, trackId: String) = withContext(Dispatchers.IO) {
        val cleanName = name.trim()
        val existing = dao.getPlaylistsSnapshot().firstOrNull {
            it.name.equals(cleanName, ignoreCase = true)
        } ?: return@withContext
        dao.removePlaylistTrack(existing.id, trackId)
    }

    suspend fun migrateLegacySmartDownloadsPlaylistIfNeeded() = withContext(Dispatchers.IO) {
        val allPlaylists = dao.getPlaylistsSnapshot()
        val legacy = allPlaylists.firstOrNull {
            it.name.equals(LEGACY_AUTO_DOWNLOADED_PLAYLIST_NAME, ignoreCase = true)
        } ?: return@withContext
        val legacyTracks = dao.getPlaylistTracksSnapshot(legacy.id).map { it.toTrack() }
        if (legacyTracks.isNotEmpty()) {
            upsertNamedPlaylist(
                name = SMART_DOWNLOADS_PLAYLIST_NAME,
                description = "Auto-updated & downloaded from your most loved songs",
                tracks = legacyTracks
            )
        }
        dao.clearPlaylistTracks(legacy.id)
        dao.deletePlaylist(legacy.id)
    }

    suspend fun getTopLovedTracksForAutoDownload(
        limit: Int,
        blockedArtists: Set<String>
    ): List<Track> = withContext(Dispatchers.IO) {
        val history = dao.getPlayHistorySnapshot()
        val liked = dao.getLikedTracksSnapshot()
        TasteRecommendationEngine.rankLovedTracks(
            history = history,
            liked = liked,
            blockedArtists = blockedArtists,
            limit = limit
        )
    }

    suspend fun toggleLike(track: Track, isCurrentlyLiked: Boolean) {
        val now = System.currentTimeMillis()
        val canonicalId = TrackIdentity.canonicalId(track)
        if (isCurrentlyLiked) {
            dao.deleteLikedTrack(track.id)
            if (canonicalId != track.id) dao.deleteLikedTrack(canonicalId)
            dao.upsertTombstone(
                SyncTombstoneEntity(
                    entityType = SyncTombstoneTypes.LIKE,
                    entityId = canonicalId,
                    deletedAt = now
                )
            )
        } else {
            dao.deleteTombstone(SyncTombstoneTypes.LIKE, canonicalId)
            dao.insertLikedTrack(track.toLikedEntity().copy(likedAt = now, updatedAt = now))
        }
        cloudSync.markLikesDirty()
    }

    suspend fun createPlaylist(name: String, description: String = ""): Long {
        val cleanName = InputSanitizer.sanitizeText(name, maxLength = 80, fallback = "Playlist")
        val cleanDesc = InputSanitizer.sanitizeText(description, maxLength = 240, fallback = "")
        val now = System.currentTimeMillis()
        val entity = PlaylistEntity(name = cleanName, description = cleanDesc, createdAt = now, updatedAt = now)
        val id = dao.insertPlaylist(entity)
        cloudSync.markPlaylistDirty(entity.syncId)
        return id
    }

    suspend fun getAllPlayEventsSnapshot(): List<PlayEngagementEvent> = withContext(Dispatchers.IO) {
        engagementStore.getAllEventsSnapshot()
    }

    suspend fun getSmartPlaylistConfigsSnapshot(): Map<Long, SmartPlaylistConfig> = withContext(Dispatchers.IO) {
        smartPlaylistStore.getAll()
    }

    suspend fun saveSmartPlaylistConfig(config: SmartPlaylistConfig) = withContext(Dispatchers.IO) {
        smartPlaylistStore.save(config)
    }

    suspend fun replacePlaylistTracksOrdered(playlistId: Long, tracks: List<Track>) = withContext(Dispatchers.IO) {
        dao.clearPlaylistTracks(playlistId)
        val baseTime = System.currentTimeMillis()
        tracks.distinctBy { it.id }.forEachIndexed { idx, track ->
            dao.insertPlaylistTrack(
                PlaylistTrackEntity(
                    playlistId = playlistId,
                    trackId = track.id,
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    artworkUrl = track.artworkUrl,
                    audioUrl = track.audioUrl,
                    durationMs = track.durationMs,
                    source = track.source.name,
                    genre = track.genre,
                    codecBadge = track.codecBadge,
                    bitrateKbps = track.bitrateKbps,
                    addedAt = baseTime - idx.toLong(),
                    position = idx
                )
            )
        }
        dao.touchPlaylistUpdatedAt(playlistId, baseTime)
        dao.getPlaylistById(playlistId)?.let { cloudSync.markPlaylistDirty(it.syncId) }
    }

    suspend fun deletePlaylist(playlistId: Long) {
        val existing = dao.getPlaylistById(playlistId)
        val now = System.currentTimeMillis()
        dao.clearPlaylistTracks(playlistId)
        dao.deletePlaylist(playlistId)
        smartPlaylistStore.delete(playlistId)
        if (existing != null) {
            dao.upsertTombstone(
                SyncTombstoneEntity(
                    entityType = SyncTombstoneTypes.PLAYLIST,
                    entityId = existing.syncId,
                    deletedAt = now
                )
            )
            cloudSync.markPlaylistDirty(existing.syncId)
        }
    }

    suspend fun addTrackToPlaylist(playlistId: Long, track: Track) {
        val now = System.currentTimeMillis()
        val currentTracks = dao.getPlaylistTracksSnapshot(playlistId)
        val nextPos = (currentTracks.maxOfOrNull { it.position } ?: -1) + 1
        dao.insertPlaylistTrack(
            PlaylistTrackEntity(
                playlistId = playlistId,
                trackId = track.id,
                title = track.title,
                artist = track.artist,
                album = track.album,
                artworkUrl = track.artworkUrl,
                audioUrl = track.audioUrl,
                durationMs = track.durationMs,
                source = track.source.name,
                genre = track.genre,
                codecBadge = track.codecBadge,
                bitrateKbps = track.bitrateKbps,
                addedAt = now,
                position = nextPos
            )
        )
        dao.touchPlaylistUpdatedAt(playlistId, now)
        dao.getPlaylistById(playlistId)?.let { cloudSync.markPlaylistDirty(it.syncId) }
    }

    suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: String) {
        val now = System.currentTimeMillis()
        dao.removePlaylistTrack(playlistId, trackId)
        dao.touchPlaylistUpdatedAt(playlistId, now)
        dao.getPlaylistById(playlistId)?.let { cloudSync.markPlaylistDirty(it.syncId) }
    }

    suspend fun importLocalAudioUris(uris: List<Uri>) {
        uris.forEach { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val entity = localScanner.extractMetadata(uri)
            dao.insertLocalFile(entity)
        }
    }

    suspend fun removeLocalFile(uriString: String) {
        dao.deleteLocalFile(uriString)
    }

    suspend fun recordPlay(track: Track, privateSession: Boolean) {
        if (privateSession) return
        val now = System.currentTimeMillis()
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val playedMs = if (track.durationMs > 0) track.durationMs else 180_000L
        dao.insertPlayHistory(
            PlayHistoryEntity(
                trackId = track.id,
                title = track.title,
                artist = track.artist,
                album = track.album,
                artworkUrl = track.artworkUrl,
                audioUrl = track.audioUrl,
                durationMs = track.durationMs,
                source = track.source.name,
                genre = track.genre,
                codecBadge = track.codecBadge,
                bitrateKbps = track.bitrateKbps,
                playedMs = playedMs,
                playedAt = now,
                hourOfDay = hour
            )
        )
        cloudSync.recordPlayLocallyForSync(
            track = track,
            playedMs = playedMs,
            playedAtMs = now,
            hourOfDay = hour
        )
    }

    suspend fun clearHistory() {
        dao.clearPlayHistory()
        engagementStore.clear()
    }

    suspend fun blockArtist(artist: String) {
        val clean = artist.trim()
        if (clean.isEmpty()) return
        val lower = clean.lowercase()
        dao.deleteTombstone(SyncTombstoneTypes.BLOCKED_ARTIST, lower)
        dao.insertBlockedArtist(BlockedArtistEntity(lower, clean))
        cloudSync.markSettingsDirty()
    }

    suspend fun unblockArtist(artistLower: String) {
        val now = System.currentTimeMillis()
        dao.removeBlockedArtist(artistLower)
        dao.upsertTombstone(
            SyncTombstoneEntity(
                entityType = SyncTombstoneTypes.BLOCKED_ARTIST,
                entityId = artistLower,
                deletedAt = now
            )
        )
        cloudSync.markSettingsDirty(now)
    }

    suspend fun markDislikedTrackRemoved(trackId: String) {
        val now = System.currentTimeMillis()
        dao.upsertTombstone(
            SyncTombstoneEntity(
                entityType = SyncTombstoneTypes.DISLIKED_TRACK,
                entityId = trackId,
                deletedAt = now
            )
        )
        cloudSync.markSettingsDirty(now)
    }

    suspend fun markDislikedTrackAdded(trackId: String) {
        dao.deleteTombstone(SyncTombstoneTypes.DISLIKED_TRACK, trackId)
        cloudSync.markSettingsDirty()
    }
}
