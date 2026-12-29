package com.example.cloud

import android.app.Activity
import android.content.Context
import android.util.Log
import com.example.data.local.BlockedArtistEntity
import com.example.data.local.DislikedTrackInfo
import com.example.data.local.LikedTrackEntity
import com.example.data.local.PlayEngagementEvent
import com.example.data.local.PlayEngagementStore
import com.example.data.local.PlayHistoryEntity
import com.example.data.local.PlayOrigin
import com.example.data.local.PlaylistEntity
import com.example.data.local.PlaylistTrackEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.SearchHistoryStore
import com.example.data.local.ShadeDatabase
import com.example.data.local.SmartPlaylistStore
import com.example.data.local.SyncTombstoneEntity
import com.example.data.local.SyncTombstoneTypes
import com.example.data.local.UserSettings
import com.example.model.EqPreset
import com.example.model.Track
import com.example.model.TrackLanguage
import com.example.model.TrackSource
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.ShadeThemePreset
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

sealed interface SignOutResult {
    data object SignedOut : SignOutResult
    data class PendingUploadFailed(val message: String) : SignOutResult
}

sealed interface DeleteAccountResult {
    data object Deleted : DeleteAccountResult
    data object Cancelled : DeleteAccountResult
    data class Error(val message: String) : DeleteAccountResult
}

/**
 * Local-first, Spark-plan-compatible cloud sync coordinator backed by Cloud Firestore.
 *
 * All user data is stored exclusively under `users/{uid}/`:
 * - `users/{uid}/profile/meta`
 * - `users/{uid}/playlists/{playlistSyncId}` (one doc per playlist with ordered tracks + tombstones)
 * - `users/{uid}/library/likes_{shard}` (liked tracks + tombstones, sharded at 350 items/doc)
 * - `users/{uid}/settings/preferences` (user preferences + blocked artists + disliked tracks)
 * - `users/{uid}/history/{yyyy-MM}` (capped monthly history for rebuilding suggestions)
 * - `users/{uid}/stats/{yyyy-MM}__{installId}` (per-install monthly counters; totals summed across installs)
 */
class CloudSyncManager private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val dao = ShadeDatabase.getInstance(appContext).shadeDao()
    private val prefs = PreferencesRepository(appContext)
    private val engagementStore = PlayEngagementStore(appContext)
    private val smartPlaylistStore = SmartPlaylistStore(appContext)
    private val searchHistoryStore = SearchHistoryStore(appContext)
    private val installIdStore = InstallIdStore(appContext)
    private val stateStore = CloudSyncStateStore(appContext)
    val authManager = CloudAuthManager(appContext)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncMutex = Mutex()
    private val localWriteMutex = Mutex()
    private var foregroundSyncJob: Job? = null

    private val _uiState = MutableStateFlow(buildInitialUiState())
    val uiState: StateFlow<CloudSyncUiState> = _uiState.asStateFlow()

    private val _allInstallStats = MutableStateFlow<List<InstallMonthlyStatsDoc>>(
        stateStore.readAllInstallStats().values.toList()
    )
    val allInstallStats: StateFlow<List<InstallMonthlyStatsDoc>> = _allInstallStats.asStateFlow()

    val installId: String
        get() = installIdStore.getOrCreateInstallId()

    init {
        scope.launch {
            authManager.account.collect { account ->
                val cursor = stateStore.readCursor()
                _uiState.update {
                    it.copy(
                        account = account,
                        lastSyncedAtMs = if (account != null && cursor.syncedUid == account.uid) cursor.lastSyncedAtMs else 0L,
                        hasPendingChanges = cursor.hasPendingChanges
                    )
                }
            }
        }
    }

    private fun buildInitialUiState(): CloudSyncUiState {
        val account = authManager.currentGoogleAccount()
        val cursor = stateStore.readCursor()
        return CloudSyncUiState(
            account = account,
            lastSyncedAtMs = if (account != null && cursor.syncedUid == account.uid) cursor.lastSyncedAtMs else 0L,
            hasPendingChanges = cursor.hasPendingChanges
        )
    }

    // -------------------------------------------------------------------------
    // Local mutation hooks (local-first: NEVER write to Firestore immediately)
    // -------------------------------------------------------------------------

    fun markPlaylistDirty(syncId: String) {
        if (syncId.isBlank()) return
        val updated = stateStore.updateCursor {
            it.copy(dirtyPlaylistSyncIds = it.dirtyPlaylistSyncIds + syncId)
        }
        _uiState.update { it.copy(hasPendingChanges = updated.hasPendingChanges) }
    }

    fun markLikesDirty() {
        val updated = stateStore.updateCursor { it.copy(dirtyLikes = true) }
        _uiState.update { it.copy(hasPendingChanges = updated.hasPendingChanges) }
    }

    fun markSettingsDirty(nowMs: Long = System.currentTimeMillis()) {
        val updated = stateStore.updateCursor {
            it.copy(dirtySettings = true, settingsUpdatedAtMs = nowMs)
        }
        _uiState.update { it.copy(hasPendingChanges = updated.hasPendingChanges) }
    }

    /**
     * Records a play locally into this install's monthly stats accumulator and queues the month
     * for the next batched sync. Does zero network I/O so playback never waits on the network.
     */
    fun recordPlayLocallyForSync(
        track: Track,
        playedMs: Long,
        playedAtMs: Long,
        hourOfDay: Int
    ) {
        scope.launch {
            localWriteMutex.withLock {
                val monthKey = monthKeyFor(playedAtMs)
                val payload = SyncedTrackPayload.fromTrack(track, addedAt = playedAtMs)
                stateStore.incrementLocalInstallStats(
                    installId = installId,
                    monthKey = monthKey,
                    track = payload,
                    playedMs = playedMs,
                    hourOfDay = hourOfDay,
                    nowMs = playedAtMs
                )
                _allInstallStats.value = stateStore.readAllInstallStats().values.toList()
                val updated = stateStore.updateCursor {
                    it.copy(
                        dirtyHistoryMonths = it.dirtyHistoryMonths + monthKey,
                        dirtyStatsMonths = it.dirtyStatsMonths + monthKey
                    )
                }
                _uiState.update { it.copy(hasPendingChanges = updated.hasPendingChanges) }
            }
        }
    }

    /**
     * Starts a 10-minute periodic auto-sync loop while the app is open in the foreground.
     */
    fun onAppForegrounded() {
        foregroundSyncJob?.cancel()
        foregroundSyncJob = scope.launch {
            while (isActive) {
                delay(CloudSyncMerger.MIN_BACKGROUND_SYNC_INTERVAL_MS)
                if (authManager.currentGoogleAccount() != null) {
                    syncNow(force = false, silent = true)
                }
            }
        }
    }

    fun onAppBackgrounded() {
        foregroundSyncJob?.cancel()
        foregroundSyncJob = null
        if (authManager.currentGoogleAccount() == null) return
        scope.launch {
            syncNow(force = false, silent = true)
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    // -------------------------------------------------------------------------
    // Sign-In, Sync, Sign-Out, and Account Deletion
    // -------------------------------------------------------------------------

    suspend fun signInWithGoogle(activity: Activity): AuthActionResult {
        _uiState.update { it.copy(isAuthBusy = true, errorMessage = null, statusMessage = null) }
        val result = authManager.signInWithGoogle(activity)
        when (result) {
            is AuthActionResult.Success -> {
                _uiState.update {
                    it.copy(
                        account = result.account,
                        isAuthBusy = false,
                        statusMessage = null,
                        errorMessage = null
                    )
                }
                // First sign-in always performs a full bidirectional merge (guest + cloud)
                val cursor = stateStore.readCursor()
                if (cursor.syncedUid != result.account.uid) {
                    stateStore.updateCursor {
                        it.copy(
                            syncedUid = result.account.uid,
                            lastSyncedAtMs = 0L,
                            initialRestoreCompleted = false
                        )
                    }
                }
                syncNow(force = true, silent = false)
            }
            AuthActionResult.Cancelled -> {
                _uiState.update {
                    it.copy(
                        isAuthBusy = false,
                        statusMessage = null
                    )
                }
            }
            is AuthActionResult.Error -> {
                _uiState.update {
                    it.copy(
                        isAuthBusy = false,
                        errorMessage = result.message
                    )
                }
            }
        }
        return result
    }

    /**
     * Runs a batched sync with Firestore.
     * - If `force == false`, enforces the 15-minute throttle and skips if nothing is dirty and
     *   initial restore is already complete.
     * - On first restore (`!initialRestoreCompleted`), downloads all user documents and merges
     *   guest + cloud data without losing either side.
     * - On incremental syncs, downloads only documents with `updatedAt > lastSyncedAtMs`.
     */
    suspend fun syncNow(force: Boolean = true, silent: Boolean = false): Result<Unit> = withContext(Dispatchers.IO) {
        val account = authManager.currentGoogleAccount()
            ?: return@withContext Result.failure(IllegalStateException("Not signed in."))

        if (!authManager.isOnline()) {
            if (!silent) {
                _uiState.update {
                    it.copy(
                        isSyncing = false,
                        errorMessage = "No internet connection. Your changes are saved locally and will sync when you're back online."
                    )
                }
            }
            return@withContext Result.failure(IllegalStateException("Offline"))
        }

        syncMutex.withLock {
            val nowMs = System.currentTimeMillis()
            val cursor = stateStore.readCursor()
            val isSameUid = cursor.syncedUid == account.uid
            val isInitialRestore = !isSameUid || !cursor.initialRestoreCompleted

            if (!isInitialRestore && CloudSyncMerger.shouldThrottleSync(cursor.lastSyncedAtMs, nowMs, force)) {
                return@withLock Result.success(Unit)
            }
            if (!isInitialRestore && !force && !cursor.hasPendingChanges) {
                return@withLock Result.success(Unit)
            }

            _uiState.update {
                it.copy(
                    isSyncing = true,
                    errorMessage = if (silent) it.errorMessage else null,
                    statusMessage = if (silent) it.statusMessage else null
                )
            }

            try {
                val firestore = getFirestore()
                val userRoot = firestore.collection("users").document(account.uid)
                val sinceMs = if (isInitialRestore) 0L else cursor.lastSyncedAtMs

                // Backfill local install stats from Room play_history if this install has none yet
                ensureLocalInstallStatsSeeded(nowMs)

                // 1. Playlists (one document each, with track order & tombstones)
                syncPlaylists(userRoot, isInitialRestore, sinceMs, cursor.dirtyPlaylistSyncIds, nowMs)

                // 2. Liked songs (with tombstones, sharded for < 1 MiB safety)
                syncLikes(userRoot, isInitialRestore, sinceMs, cursor.dirtyLikes, nowMs)

                // 3. Settings, favorite artists, preferred languages, blocked artists & disliked tracks
                syncSettings(userRoot, isInitialRestore, sinceMs, cursor.dirtySettings, cursor.settingsUpdatedAtMs, nowMs)

                // 4. Listening history & engagement events (monthly capped docs, rolling 6 months)
                syncHistory(userRoot, isInitialRestore, sinceMs, cursor.dirtyHistoryMonths, nowMs)

                // 5. Per-install monthly stats (each install writes ONLY its own docs; sum across installs)
                syncInstallStats(userRoot, isInitialRestore, sinceMs, cursor.dirtyStatsMonths, nowMs)

                // 6. Profile meta marker
                userRoot.collection("profile").document("meta")
                    .set(
                        mapOf(
                            "schemaVersion" to 1,
                            "updatedAt" to nowMs,
                            "lastInstallId" to installId
                        ),
                        SetOptions.merge()
                    )
                    .awaitTask()

                val cleanCursor = stateStore.updateCursor {
                    it.copy(
                        syncedUid = account.uid,
                        lastSyncedAtMs = nowMs,
                        initialRestoreCompleted = true,
                        dirtyLikes = false,
                        dirtySettings = false,
                        dirtyPlaylistSyncIds = emptySet(),
                        dirtyHistoryMonths = emptySet(),
                        dirtyStatsMonths = emptySet()
                    )
                }
                _uiState.update {
                    it.copy(
                        isSyncing = false,
                        lastSyncedAtMs = cleanCursor.lastSyncedAtMs,
                        hasPendingChanges = cleanCursor.hasPendingChanges,
                        statusMessage = null,
                        errorMessage = null
                    )
                }
                Result.success(Unit)
            } catch (e: Exception) {
                Log.w(TAG, "Cloud sync failed", e)
                val friendly = mapFirestoreError(e)
                if (!silent) {
                    _uiState.update {
                        it.copy(
                            isSyncing = false,
                            errorMessage = friendly
                        )
                    }
                } else {
                    _uiState.update { it.copy(isSyncing = false) }
                }
                Result.failure(e)
            }
        }
    }

    /**
     * Uploads pending changes before signing out, then clears all account-scoped local data
     * (keeping local audio files & downloaded audio files untouched) so accounts never mix.
     */
    suspend fun signOut(forceWithoutUpload: Boolean = false): SignOutResult = withContext(Dispatchers.IO) {
        _uiState.update { it.copy(isAuthBusy = true, errorMessage = null, statusMessage = null) }

        if (!forceWithoutUpload) {
            // Wait for any in-flight local play recording to finish, then mark all current state dirty
            // so even the very last change is guaranteed to be synced before signing out.
            localWriteMutex.withLock {
                val nowMs = System.currentTimeMillis()
                val currentMonth = monthKeyFor(nowMs)
                val allPlaylistSyncIds = dao.getPlaylistsSnapshot().map { it.syncId }.toSet() +
                    dao.getTombstonesByType(SyncTombstoneTypes.PLAYLIST).map { it.entityId }.toSet()
                stateStore.updateCursor {
                    it.copy(
                        dirtyLikes = true,
                        dirtySettings = true,
                        settingsUpdatedAtMs = it.settingsUpdatedAtMs.coerceAtLeast(nowMs),
                        dirtyPlaylistSyncIds = it.dirtyPlaylistSyncIds + allPlaylistSyncIds,
                        dirtyHistoryMonths = it.dirtyHistoryMonths + currentMonth,
                        dirtyStatsMonths = it.dirtyStatsMonths + currentMonth
                    )
                }
            }
            val uploadResult = syncNow(force = true, silent = true)
            if (uploadResult.isFailure) {
                val msg = uploadResult.exceptionOrNull()?.let { mapFirestoreError(it) }
                    ?: "Could not upload pending changes before signing out."
                _uiState.update { it.copy(isAuthBusy = false, errorMessage = msg) }
                return@withContext SignOutResult.PendingUploadFailed(msg)
            }
        }

        foregroundSyncJob?.cancel()
        foregroundSyncJob = null
        clearAccountScopedLocalData()
        authManager.signOut()

        _uiState.value = CloudSyncUiState(
            account = null,
            isAuthBusy = false,
            isSyncing = false,
            lastSyncedAtMs = 0L,
            hasPendingChanges = false,
            statusMessage = null
        )
        SignOutResult.SignedOut
    }

    /**
     * Deletes the user's cloud data and Firebase Auth account:
     * 1. Re-authenticates via Credential Manager
     * 2. Deletes all documents under `users/{uid}/`
     * 3. Deletes the Firebase Authentication user
     * 4. Clears account-scoped local data (keeps local & downloaded audio files)
     */
    suspend fun deleteAccount(activity: Activity): DeleteAccountResult = withContext(Dispatchers.IO) {
        val account = authManager.currentGoogleAccount()
            ?: return@withContext DeleteAccountResult.Error("You are not signed in.")

        _uiState.update { it.copy(isAuthBusy = true, errorMessage = null, statusMessage = null) }

        when (val reauth = authManager.reauthenticateWithGoogle(activity)) {
            AuthActionResult.Cancelled -> {
                _uiState.update { it.copy(isAuthBusy = false, statusMessage = null) }
                return@withContext DeleteAccountResult.Cancelled
            }
            is AuthActionResult.Error -> {
                _uiState.update { it.copy(isAuthBusy = false, errorMessage = reauth.message) }
                return@withContext DeleteAccountResult.Error(reauth.message)
            }
            is AuthActionResult.Success -> Unit
        }

        try {
            val firestore = getFirestore()
            val userRoot = firestore.collection("users").document(account.uid)
            deleteAllUserFirestoreData(firestore, userRoot)

            val authDelete = authManager.deleteFirebaseAuthUser()
            if (authDelete.isFailure) {
                val msg = authDelete.exceptionOrNull()?.localizedMessage
                    ?: "Cloud data was deleted, but deleting the auth account failed. Please try again."
                _uiState.update { it.copy(isAuthBusy = false, errorMessage = msg) }
                return@withContext DeleteAccountResult.Error(msg)
            }

            foregroundSyncJob?.cancel()
            foregroundSyncJob = null
            clearAccountScopedLocalData()
            _uiState.value = CloudSyncUiState(
                account = null,
                isAuthBusy = false,
                statusMessage = null
            )
            DeleteAccountResult.Deleted
        } catch (e: Exception) {
            Log.w(TAG, "Account deletion failed", e)
            val msg = mapFirestoreError(e)
            _uiState.update { it.copy(isAuthBusy = false, errorMessage = msg) }
            DeleteAccountResult.Error(msg)
        }
    }

    // -------------------------------------------------------------------------
    // Per-collection sync implementations
    // -------------------------------------------------------------------------

    private suspend fun syncPlaylists(
        userRoot: DocumentReference,
        isInitialRestore: Boolean,
        sinceMs: Long,
        dirtySyncIds: Set<String>,
        nowMs: Long
    ) {
        val col = userRoot.collection("playlists")
        val remoteSnap = if (isInitialRestore) {
            col.get().awaitTask()
        } else {
            col.whereGreaterThan("updatedAt", sinceMs).get().awaitTask()
        }

        val remoteMap = LinkedHashMap<String, SyncedPlaylistDoc>()
        remoteSnap.documents.forEach { doc ->
            parsePlaylistDoc(doc.id, doc.data ?: emptyMap())?.let { parsed ->
                remoteMap[parsed.syncId] = parsed
            }
        }

        val localPlaylists = dao.getPlaylistsSnapshot()
        val localTombstones = dao.getTombstonesByType(SyncTombstoneTypes.PLAYLIST)
        val localFiles = dao.getLocalFilesSnapshot()

        val localMap = LinkedHashMap<String, SyncedPlaylistDoc>()
        for (pl in localPlaylists) {
            val tracks = dao.getPlaylistTracksSnapshot(pl.id)
                .map { SyncedTrackPayload.fromPlaylistTrackEntity(it) }
            localMap[pl.syncId] = SyncedPlaylistDoc(
                syncId = pl.syncId,
                name = pl.name,
                description = pl.description,
                createdAt = pl.createdAt,
                updatedAt = pl.updatedAt.coerceAtLeast(pl.createdAt),
                deleted = false,
                deletedAt = 0L,
                tracks = tracks
            )
        }
        localTombstones.forEach { tomb ->
            val existing = localMap[tomb.entityId]
            if (existing == null || tomb.deletedAt >= existing.updatedAt) {
                localMap[tomb.entityId] = SyncedPlaylistDoc(
                    syncId = tomb.entityId,
                    name = "",
                    updatedAt = tomb.deletedAt,
                    deleted = true,
                    deletedAt = tomb.deletedAt
                )
            }
        }

        // Only merge IDs that changed remotely, are dirty locally, or all IDs on initial restore
        val relevantIds = if (isInitialRestore) {
            localMap.keys + remoteMap.keys
        } else {
            remoteMap.keys + dirtySyncIds
        }

        val toUpload = mutableListOf<SyncedPlaylistDoc>()
        for (syncId in relevantIds) {
            val local = localMap[syncId]
            val remote = remoteMap[syncId]
            val winner = CloudSyncMerger.mergePlaylist(local, remote) ?: continue

            val remoteChanged = remote != null && (local == null || winner == remote && remote != local)
            val needsUpload = isInitialRestore && remote == null ||
                (syncId in dirtySyncIds && winner == local) ||
                (local != null && remote != null && winner == local && local.effectiveTimestamp > remote.effectiveTimestamp)

            if (remoteChanged) {
                applyMergedPlaylistLocally(winner, localFiles)
            }
            if (needsUpload) {
                toUpload.add(winner.copy(updatedAt = winner.effectiveTimestamp.coerceAtLeast(nowMs)))
            }
        }

        if (toUpload.isNotEmpty()) {
            val firestore = getFirestore()
            toUpload.chunked(400).forEach { chunk ->
                val batch = firestore.batch()
                chunk.forEach { pl ->
                    batch.set(col.document(pl.syncId), serializePlaylistDoc(pl))
                }
                batch.commit().awaitTask()
            }
        }
    }

    private suspend fun applyMergedPlaylistLocally(
        doc: SyncedPlaylistDoc,
        localFiles: List<com.example.data.local.LocalFileEntity>
    ) {
        val existing = dao.getPlaylistBySyncId(doc.syncId)
        if (doc.deleted) {
            if (existing != null) {
                dao.clearPlaylistTracks(existing.id)
                dao.deletePlaylist(existing.id)
                smartPlaylistStore.delete(existing.id)
            }
            dao.upsertTombstone(
                SyncTombstoneEntity(
                    entityType = SyncTombstoneTypes.PLAYLIST,
                    entityId = doc.syncId,
                    deletedAt = doc.deletedAt.coerceAtLeast(doc.updatedAt)
                )
            )
            return
        }

        dao.deleteTombstone(SyncTombstoneTypes.PLAYLIST, doc.syncId)
        val playlistId = if (existing != null) {
            dao.updatePlaylistMeta(existing.id, doc.name, doc.description, doc.updatedAt)
            existing.id
        } else {
            dao.insertPlaylist(
                PlaylistEntity(
                    name = doc.name,
                    description = doc.description,
                    createdAt = doc.createdAt.takeIf { it > 0L } ?: doc.updatedAt,
                    syncId = doc.syncId,
                    updatedAt = doc.updatedAt
                )
            )
        }

        dao.clearPlaylistTracks(playlistId)
        doc.tracks.forEachIndexed { index, payload ->
            val resolved = TrackIdentity.resolveTrackForDevice(payload.toTrack(), localFiles)
            dao.insertPlaylistTrack(
                PlaylistTrackEntity(
                    playlistId = playlistId,
                    trackId = payload.canonicalId,
                    title = resolved.title,
                    artist = resolved.artist,
                    album = resolved.album,
                    artworkUrl = resolved.artworkUrl,
                    audioUrl = resolved.audioUrl,
                    durationMs = resolved.durationMs,
                    source = resolved.source.name,
                    genre = resolved.genre,
                    codecBadge = resolved.codecBadge,
                    bitrateKbps = resolved.bitrateKbps,
                    addedAt = payload.addedAt.takeIf { it > 0L } ?: doc.updatedAt,
                    position = index
                )
            )
        }
    }

    @Suppress("UNCHECKED_CAST")
    private suspend fun syncLikes(
        userRoot: DocumentReference,
        isInitialRestore: Boolean,
        sinceMs: Long,
        dirtyLikes: Boolean,
        nowMs: Long
    ) {
        val col = userRoot.collection("library")
        val remoteSnap = if (isInitialRestore) {
            col.get().awaitTask()
        } else {
            col.whereGreaterThan("updatedAt", sinceMs).get().awaitTask()
        }

        val remoteLikes = LinkedHashMap<String, SyncedLikeEntry>()
        remoteSnap.documents.forEach { doc ->
            if (!doc.id.startsWith("likes")) return@forEach
            val items = doc.get("items") as? Map<String, Any?> ?: return@forEach
            items.forEach { (key, raw) ->
                val map = raw as? Map<String, Any?> ?: return@forEach
                val deleted = (map["deleted"] as? Boolean) ?: false
                val updatedAt = (map["updatedAt"] as? Number)?.toLong() ?: 0L
                val deletedAt = (map["deletedAt"] as? Number)?.toLong() ?: 0L
                val likedAt = (map["likedAt"] as? Number)?.toLong() ?: updatedAt
                val trackMap = map["track"] as? Map<String, Any?>
                val trackPayload = trackMap?.let { SyncedTrackPayload.fromMap(it) }
                remoteLikes[key] = SyncedLikeEntry(
                    canonicalId = key,
                    likedAt = likedAt,
                    updatedAt = updatedAt,
                    deleted = deleted,
                    deletedAt = deletedAt,
                    track = trackPayload
                )
            }
        }

        if (!isInitialRestore && !dirtyLikes && remoteLikes.isEmpty()) return

        val localLiked = dao.getAllLikedTracksSnapshot()
        val localTombstones = dao.getTombstonesByType(SyncTombstoneTypes.LIKE)
        val localFiles = dao.getLocalFilesSnapshot()

        val localLikes = LinkedHashMap<String, SyncedLikeEntry>()
        localLiked.forEach { entity ->
            val payload = SyncedTrackPayload.fromLikedEntity(entity)
            localLikes[payload.canonicalId] = SyncedLikeEntry(
                canonicalId = payload.canonicalId,
                likedAt = entity.likedAt,
                updatedAt = entity.updatedAt.coerceAtLeast(entity.likedAt),
                deleted = false,
                deletedAt = 0L,
                track = payload
            )
        }
        localTombstones.forEach { tomb ->
            val existing = localLikes[tomb.entityId]
            if (existing == null || tomb.deletedAt >= existing.updatedAt) {
                localLikes[tomb.entityId] = SyncedLikeEntry(
                    canonicalId = tomb.entityId,
                    updatedAt = tomb.deletedAt,
                    deleted = true,
                    deletedAt = tomb.deletedAt,
                    track = null
                )
            }
        }

        val merged = CloudSyncMerger.mergeLikes(localLikes, remoteLikes)

        // Apply merged likes to local Room DB
        merged.values.forEach { entry ->
            if (entry.deleted) {
                dao.deleteLikedTrack(entry.canonicalId)
                dao.upsertTombstone(
                    SyncTombstoneEntity(
                        entityType = SyncTombstoneTypes.LIKE,
                        entityId = entry.canonicalId,
                        deletedAt = entry.deletedAt.coerceAtLeast(entry.updatedAt)
                    )
                )
            } else if (entry.track != null) {
                dao.deleteTombstone(SyncTombstoneTypes.LIKE, entry.canonicalId)
                val resolved = TrackIdentity.resolveTrackForDevice(entry.track.toTrack(), localFiles)
                dao.insertLikedTrack(
                    LikedTrackEntity(
                        id = entry.canonicalId,
                        title = resolved.title,
                        artist = resolved.artist,
                        album = resolved.album,
                        artworkUrl = resolved.artworkUrl,
                        audioUrl = resolved.audioUrl,
                        durationMs = resolved.durationMs,
                        source = resolved.source.name,
                        genre = resolved.genre,
                        codecBadge = resolved.codecBadge,
                        bitrateKbps = resolved.bitrateKbps,
                        likedAt = entry.likedAt.takeIf { it > 0L } ?: nowMs,
                        updatedAt = entry.updatedAt.takeIf { it > 0L } ?: nowMs
                    )
                )
            }
        }

        // Upload merged likes sharded at 350 entries/doc so each doc stays well under 1 MiB
        if (isInitialRestore || dirtyLikes || merged != remoteLikes) {
            val shards = merged.values.toList().chunked(350).ifEmpty { listOf(emptyList()) }
            val firestore = getFirestore()
            val batch = firestore.batch()
            shards.forEachIndexed { idx, chunk ->
                val itemsMap = LinkedHashMap<String, Any>(chunk.size)
                chunk.forEach { entry ->
                    val entryMap = LinkedHashMap<String, Any>()
                    entryMap["likedAt"] = entry.likedAt
                    entryMap["updatedAt"] = entry.updatedAt.takeIf { it > 0L } ?: nowMs
                    entryMap["deleted"] = entry.deleted
                    entryMap["deletedAt"] = entry.deletedAt
                    if (!entry.deleted && entry.track != null) {
                        entryMap["track"] = entry.track.toMap()
                    }
                    itemsMap[entry.canonicalId] = entryMap
                }
                batch.set(
                    col.document("likes_$idx"),
                    mapOf(
                        "shardIndex" to idx,
                        "updatedAt" to nowMs,
                        "items" to itemsMap
                    )
                )
            }
            batch.commit().awaitTask()
        }
    }

    @Suppress("UNCHECKED_CAST")
    private suspend fun syncSettings(
        userRoot: DocumentReference,
        isInitialRestore: Boolean,
        sinceMs: Long,
        dirtySettings: Boolean,
        localSettingsUpdatedAtMs: Long,
        nowMs: Long
    ) {
        val docRef = userRoot.collection("settings").document("preferences")
        val snap = docRef.get().awaitTask()
        val remoteData = if (snap.exists()) snap.data else null
        val remoteUpdatedAt = (remoteData?.get("updatedAt") as? Number)?.toLong() ?: 0L

        if (!isInitialRestore && !dirtySettings && remoteUpdatedAt <= sinceMs) return

        val localSettings = prefs.settings.first()
        val localBlocked = dao.observeBlockedArtists().first()
        val blockedTombstones = dao.getTombstonesByType(SyncTombstoneTypes.BLOCKED_ARTIST)
        val dislikedTombstones = dao.getTombstonesByType(SyncTombstoneTypes.DISLIKED_TRACK)

        // Build local blocked artists map with tombstones
        val localBlockedMap = LinkedHashMap<String, SyncedTombstoneEntry>()
        localBlocked.forEach { b ->
            localBlockedMap[b.artistNameLower] = SyncedTombstoneEntry(
                key = b.artistNameLower,
                displayName = b.displayName,
                updatedAt = b.blockedAt,
                deleted = false
            )
        }
        blockedTombstones.forEach { t ->
            val existing = localBlockedMap[t.entityId]
            if (existing == null || t.deletedAt >= existing.updatedAt) {
                localBlockedMap[t.entityId] = SyncedTombstoneEntry(
                    key = t.entityId,
                    updatedAt = t.deletedAt,
                    deleted = true,
                    deletedAt = t.deletedAt
                )
            }
        }

        // Build local disliked tracks map with tombstones
        val localDislikedMap = LinkedHashMap<String, SyncedTombstoneEntry>()
        localSettings.blockedSmartTrackIds.forEach { id ->
            val meta = localSettings.dislikedTracksInfo[id]
            localDislikedMap[id] = SyncedTombstoneEntry(
                key = id,
                displayName = meta?.title.orEmpty(),
                extraArtist = meta?.artist.orEmpty(),
                extraArtwork = meta?.artworkUrl.orEmpty(),
                updatedAt = localSettingsUpdatedAtMs.takeIf { it > 0L } ?: nowMs,
                deleted = false
            )
        }
        dislikedTombstones.forEach { t ->
            val existing = localDislikedMap[t.entityId]
            if (existing == null || t.deletedAt >= existing.updatedAt) {
                localDislikedMap[t.entityId] = SyncedTombstoneEntry(
                    key = t.entityId,
                    updatedAt = t.deletedAt,
                    deleted = true,
                    deletedAt = t.deletedAt
                )
            }
        }

        val remoteBlockedMap = parseTombstoneMap(remoteData?.get("blockedArtists") as? Map<String, Any?>)
        val remoteDislikedMap = parseTombstoneMap(remoteData?.get("dislikedTracks") as? Map<String, Any?>)

        val mergedBlocked = CloudSyncMerger.mergeTombstoneMap(localBlockedMap, remoteBlockedMap)
        val mergedDisliked = CloudSyncMerger.mergeTombstoneMap(localDislikedMap, remoteDislikedMap)

        // Apply merged blocked artists to Room
        mergedBlocked.values.forEach { entry ->
            if (entry.deleted) {
                dao.removeBlockedArtist(entry.key)
                dao.upsertTombstone(
                    SyncTombstoneEntity(SyncTombstoneTypes.BLOCKED_ARTIST, entry.key, entry.deletedAt)
                )
            } else {
                dao.deleteTombstone(SyncTombstoneTypes.BLOCKED_ARTIST, entry.key)
                dao.insertBlockedArtist(
                    BlockedArtistEntity(
                        artistNameLower = entry.key,
                        displayName = entry.displayName.ifBlank { entry.key },
                        blockedAt = entry.updatedAt.takeIf { it > 0L } ?: nowMs
                    )
                )
            }
        }

        // Apply merged disliked tombstones
        mergedDisliked.values.filter { it.deleted }.forEach { entry ->
            dao.upsertTombstone(
                SyncTombstoneEntity(SyncTombstoneTypes.DISLIKED_TRACK, entry.key, entry.deletedAt)
            )
        }
        val activeDislikedIds = mergedDisliked.values.filter { !it.deleted }.map { it.key }.toSet()
        val activeDislikedMeta = mergedDisliked.values
            .filter { !it.deleted }
            .associate { entry ->
                entry.key to DislikedTrackInfo(
                    id = entry.key,
                    title = entry.displayName,
                    artist = entry.extraArtist,
                    artworkUrl = entry.extraArtwork
                )
            }

        // Merge scalar settings: newest updatedAt wins; on first sign-in merge favoriteArtists & preferredLanguages union
        val remoteWinsScalars = remoteData != null && (remoteUpdatedAt > localSettingsUpdatedAtMs || localSettingsUpdatedAtMs == 0L)
        val baseSettings = if (remoteWinsScalars) {
            parseSettingsFromMap(remoteData!!, localSettings)
        } else {
            localSettings
        }

        val remoteFavArtists = (remoteData?.get("favoriteArtists") as? List<*>)
            ?.mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }
            .orEmpty()
        val mergedFavArtists = if (isInitialRestore) {
            (baseSettings.favoriteArtists + localSettings.favoriteArtists + remoteFavArtists)
                .distinctBy { it.lowercase() }
        } else {
            baseSettings.favoriteArtists
        }

        val remoteLangs = (remoteData?.get("preferredLanguages") as? List<*>)
            ?.mapNotNull { (it as? String)?.let { code -> TrackLanguage.fromCode(code) } }
            ?.filter { it != TrackLanguage.UNKNOWN }
            .orEmpty()
        val mergedLangs = if (isInitialRestore) {
            (baseSettings.preferredLanguages + localSettings.preferredLanguages + remoteLangs).distinct()
        } else {
            baseSettings.preferredLanguages
        }

        val finalSettings = baseSettings.copy(
            favoriteArtists = mergedFavArtists,
            preferredLanguages = mergedLangs,
            artistOnboardingCompleted = localSettings.artistOnboardingCompleted ||
                baseSettings.artistOnboardingCompleted ||
                mergedFavArtists.isNotEmpty()
        )

        if (remoteData != null) {
            prefs.applySyncedSettings(finalSettings, activeDislikedIds, activeDislikedMeta)
        }

        if (isInitialRestore || dirtySettings || remoteData == null || !remoteWinsScalars) {
            val payload = serializeSettings(finalSettings, mergedBlocked, mergedDisliked, nowMs)
            docRef.set(payload).awaitTask()
            stateStore.updateCursor { it.copy(settingsUpdatedAtMs = nowMs) }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private suspend fun syncHistory(
        userRoot: DocumentReference,
        isInitialRestore: Boolean,
        sinceMs: Long,
        dirtyMonths: Set<String>,
        nowMs: Long
    ) {
        val col = userRoot.collection("history")
        val allowedMonths = rollingMonthKeys(nowMs, CloudSyncMerger.ROLLING_HISTORY_MONTHS)
        val remoteSnap = if (isInitialRestore) {
            col.get().awaitTask()
        } else {
            col.whereGreaterThan("updatedAt", sinceMs).get().awaitTask()
        }

        val remoteByMonth = LinkedHashMap<String, List<SyncedHistoryEvent>>()
        remoteSnap.documents.forEach { doc ->
            val monthKey = doc.id
            if (monthKey !in allowedMonths) return@forEach
            val rawEvents = doc.get("events") as? List<Map<String, Any?>> ?: emptyList()
            remoteByMonth[monthKey] = rawEvents.mapNotNull { parseHistoryEvent(it) }
        }

        val localHistory = dao.getAllPlayHistorySnapshot()
        val localEngagement = engagementStore.getAllEventsSnapshot()
            .associateBy { "${it.trackId}_${it.timestampMs / 2_000L}" }

        val localByMonth = localHistory
            .filter { monthKeyFor(it.playedAt) in allowedMonths }
            .groupBy { monthKeyFor(it.playedAt) }
            .mapValues { (_, entries) ->
                entries.map { e ->
                    val src = runCatching { TrackSource.valueOf(e.source) }.getOrDefault(TrackSource.MUSIC_CATALOG)
                    val cid = TrackIdentity.canonicalId(e.trackId, src, e.title, e.artist, e.album, e.durationMs)
                    val eng = localEngagement["${e.trackId}_${e.playedAt / 2_000L}"]
                    SyncedHistoryEvent(
                        trackId = cid,
                        title = e.title,
                        artist = e.artist,
                        album = e.album,
                        artworkUrl = if (TrackIdentity.isLocalTrack(src, e.trackId)) "" else e.artworkUrl,
                        durationMs = e.durationMs,
                        source = src.name,
                        genre = e.genre,
                        playedMs = e.playedMs,
                        playedAt = e.playedAt,
                        hourOfDay = e.hourOfDay,
                        origin = eng?.origin?.name ?: PlayOrigin.QUEUE.name,
                        playedFull = eng?.playedFull ?: (e.durationMs > 0L && e.playedMs >= (e.durationMs * 0.8f).toLong()),
                        earlySkip = eng?.earlySkip ?: (e.playedMs in 1L..25_000L),
                        weight = eng?.weight ?: 0.5
                    )
                }
            }

        val monthsToProcess = if (isInitialRestore) {
            (localByMonth.keys + remoteByMonth.keys).filter { it in allowedMonths }.toSet()
        } else {
            (remoteByMonth.keys + dirtyMonths).filter { it in allowedMonths }.toSet()
        }

        if (monthsToProcess.isEmpty()) return

        val existingLocalKeys = localHistory.map { "${it.trackId}_${it.playedAt / 2_000L}" }.toMutableSet()
        val likedIds = dao.getAllLikedTracksSnapshot().map { it.id }.toSet()
        val toUpload = LinkedHashMap<String, List<SyncedHistoryEvent>>()

        for (month in monthsToProcess) {
            val localEvents = localByMonth[month].orEmpty()
            val remoteEvents = remoteByMonth[month].orEmpty()
            val merged = CloudSyncMerger.mergeHistoryMonth(localEvents, remoteEvents)

            // Insert any newly downloaded remote history entries into Room & PlayEngagementStore
            merged.forEach { ev ->
                val key = ev.dedupeKey()
                if (key !in existingLocalKeys) {
                    existingLocalKeys.add(key)
                    dao.insertPlayHistory(ev.toPlayHistoryEntity())
                    engagementStore.recordEvent(
                        ev.toEngagementEvent(
                            dayKey = dayKeyFor(ev.playedAt),
                            isFavorite = ev.trackId in likedIds
                        )
                    )
                }
            }

            if (isInitialRestore || month in dirtyMonths || merged.size > remoteEvents.size) {
                toUpload[month] = merged
            }
        }

        if (toUpload.isNotEmpty()) {
            val firestore = getFirestore()
            val batch = firestore.batch()
            toUpload.forEach { (month, events) ->
                batch.set(
                    col.document(month),
                    mapOf(
                        "monthKey" to month,
                        "updatedAt" to nowMs,
                        "events" to events.map { serializeHistoryEvent(it) }
                    )
                )
            }
            batch.commit().awaitTask()
        }
    }

    private suspend fun syncInstallStats(
        userRoot: DocumentReference,
        isInitialRestore: Boolean,
        sinceMs: Long,
        dirtyMonths: Set<String>,
        nowMs: Long
    ) {
        val col = userRoot.collection("stats")
        val remoteSnap = if (isInitialRestore) {
            col.get().awaitTask()
        } else {
            col.whereGreaterThan("updatedAt", sinceMs).get().awaitTask()
        }

        val remoteDocs = remoteSnap.documents.mapNotNull { doc ->
            parseStatsDoc(doc.data ?: emptyMap())
        }
        // Only cache remote docs belonging to OTHER installs (our own install is authoritative locally)
        val otherInstallDocs = remoteDocs.filter { it.installId != installId }
        if (otherInstallDocs.isNotEmpty()) {
            stateStore.upsertInstallStats(otherInstallDocs)
        }

        // Upload ONLY this install's own monthly counter documents (idempotent overwrite)
        val allLocalStats = stateStore.readAllInstallStats()
        val myDocs = allLocalStats.values.filter { it.installId == installId }
        val docsToUpload = if (isInitialRestore) {
            myDocs
        } else {
            myDocs.filter { it.monthKey in dirtyMonths }
        }

        if (docsToUpload.isNotEmpty()) {
            val firestore = getFirestore()
            docsToUpload.chunked(400).forEach { chunk ->
                val batch = firestore.batch()
                chunk.forEach { doc ->
                    val trimmed = CloudSyncMerger.trimStatsDocForFirestore(doc.copy(updatedAt = nowMs))
                    batch.set(col.document(trimmed.docId), serializeStatsDoc(trimmed))
                }
                batch.commit().awaitTask()
            }
        }

        _allInstallStats.value = stateStore.readAllInstallStats().values.toList()
    }

    private suspend fun ensureLocalInstallStatsSeeded(nowMs: Long) {
        val existingMine = stateStore.readAllInstallStats().values.any { it.installId == installId }
        if (existingMine) return
        val history = dao.getAllPlayHistorySnapshot()
        if (history.isEmpty()) return
        history.forEach { entry ->
            val src = runCatching { TrackSource.valueOf(entry.source) }.getOrDefault(TrackSource.MUSIC_CATALOG)
            val cid = TrackIdentity.canonicalId(entry.trackId, src, entry.title, entry.artist, entry.album, entry.durationMs)
            val payload = SyncedTrackPayload(
                canonicalId = cid,
                title = entry.title,
                artist = entry.artist,
                album = entry.album,
                artworkUrl = if (TrackIdentity.isLocalTrack(src, entry.trackId)) "" else entry.artworkUrl,
                durationMs = entry.durationMs,
                source = src.name,
                genre = entry.genre,
                codecBadge = entry.codecBadge,
                bitrateKbps = entry.bitrateKbps,
                addedAt = entry.playedAt
            )
            stateStore.incrementLocalInstallStats(
                installId = installId,
                monthKey = monthKeyFor(entry.playedAt.takeIf { it > 0L } ?: nowMs),
                track = payload,
                playedMs = entry.playedMs,
                hourOfDay = entry.hourOfDay,
                nowMs = nowMs
            )
        }
        _allInstallStats.value = stateStore.readAllInstallStats().values.toList()
    }

    private suspend fun deleteAllUserFirestoreData(
        firestore: FirebaseFirestore,
        userRoot: DocumentReference
    ) {
        val subcollections = listOf("playlists", "library", "settings", "history", "stats", "profile")
        for (name in subcollections) {
            val snap = userRoot.collection(name).get().awaitTask()
            snap.documents.chunked(400).forEach { chunk ->
                val batch = firestore.batch()
                chunk.forEach { doc -> batch.delete(doc.reference) }
                batch.commit().awaitTask()
            }
        }
        runCatching { userRoot.delete().awaitTask() }
    }

    /**
     * Clears account-scoped local state on sign-out / account deletion so accounts never mix.
     * Local audio files (`local_files`) and offline audio downloads (`downloaded_tracks`) are
     * intentionally preserved on disk.
     */
    private suspend fun clearAccountScopedLocalData() {
        dao.clearAllPlaylistTracks()
        dao.clearAllPlaylists()
        dao.clearAllLikedTracks()
        dao.clearPlayHistory()
        dao.clearAllBlockedArtists()
        dao.clearAllTombstones()
        engagementStore.clear()
        searchHistoryStore.clear()
        smartPlaylistStore.getAll().keys.forEach { smartPlaylistStore.delete(it) }
        prefs.resetAccountScopedSettings()
        stateStore.clearAll()
        _allInstallStats.value = emptyList()
    }

    // -------------------------------------------------------------------------
    // Firestore serialization / deserialization helpers
    // -------------------------------------------------------------------------

    private fun getFirestore(): FirebaseFirestore {
        if (FirebaseApp.getApps(appContext).isEmpty()) {
            FirebaseApp.initializeApp(appContext)
        }
        return FirebaseFirestore.getInstance()
    }

    private fun serializePlaylistDoc(doc: SyncedPlaylistDoc): Map<String, Any> = mapOf(
        "syncId" to doc.syncId,
        "name" to doc.name,
        "description" to doc.description,
        "createdAt" to doc.createdAt,
        "updatedAt" to doc.updatedAt,
        "deleted" to doc.deleted,
        "deletedAt" to doc.deletedAt,
        "tracks" to if (doc.deleted) emptyList<Map<String, Any>>() else doc.tracks.map { it.toMap() }
    )

    @Suppress("UNCHECKED_CAST")
    private fun parsePlaylistDoc(docId: String, data: Map<String, Any?>): SyncedPlaylistDoc? {
        val syncId = (data["syncId"] as? String)?.ifBlank { docId } ?: docId
        if (syncId.isBlank()) return null
        val deleted = (data["deleted"] as? Boolean) ?: false
        val tracksRaw = data["tracks"] as? List<Map<String, Any?>> ?: emptyList()
        return SyncedPlaylistDoc(
            syncId = syncId,
            name = (data["name"] as? String).orEmpty(),
            description = (data["description"] as? String).orEmpty(),
            createdAt = (data["createdAt"] as? Number)?.toLong() ?: 0L,
            updatedAt = (data["updatedAt"] as? Number)?.toLong() ?: 0L,
            deleted = deleted,
            deletedAt = (data["deletedAt"] as? Number)?.toLong() ?: 0L,
            tracks = if (deleted) emptyList() else tracksRaw.mapNotNull { SyncedTrackPayload.fromMap(it) }
        )
    }

    private fun serializeSettings(
        settings: UserSettings,
        blockedArtists: Map<String, SyncedTombstoneEntry>,
        dislikedTracks: Map<String, SyncedTombstoneEntry>,
        nowMs: Long
    ): Map<String, Any> = mapOf(
        "updatedAt" to nowMs,
        "themePreset" to settings.themePreset.id,
        "accentPreset" to settings.accentPreset.id,
        "privateSession" to settings.privateSession,
        "skipExplicit" to settings.skipExplicit,
        "autoplayRadio" to settings.autoplayRadio,
        "playbackSpeed" to settings.playbackSpeed.toDouble(),
        "eqEnabled" to settings.eqEnabled,
        "eqPreset" to settings.eqPreset.id,
        "eqBandGainsMb" to settings.eqBandGainsMb,
        "eqCustomBandGainsMb" to settings.eqCustomBandGainsMb,
        "extraBassPercent" to settings.extraBassPercent,
        "bassBoostStrength" to settings.bassBoostStrength,
        "lyricsOffsetMs" to settings.lyricsOffsetMs,
        "skipSponsorSegments" to settings.skipSponsorSegments,
        "favoriteArtists" to settings.favoriteArtists,
        "preferredLanguages" to settings.preferredLanguages.map { it.code },
        "artistOnboardingCompleted" to settings.artistOnboardingCompleted,
        "userName" to settings.userName,
        "streamingQuality" to settings.streamingQuality,
        "dataSaverEnabled" to settings.dataSaverEnabled,
        "loudnessNormMode" to settings.loudnessNormMode,
        "loudnessTargetLevel" to settings.loudnessTargetLevel,
        "loudnessPreAnalyzeNext" to settings.loudnessPreAnalyzeNext,
        "pauseOnHeadphonesUnplugged" to settings.pauseOnHeadphonesUnplugged,
        "autoResumeOnBluetoothReconnect" to settings.autoResumeOnBluetoothReconnect,
        "headsetLongPressAction" to settings.headsetLongPressAction,
        "hideLockScreenDetails" to settings.hideLockScreenDetails,
        "pauseOnOtherAppAudio" to settings.pauseOnOtherAppAudio,
        "duckOnNotifications" to settings.duckOnNotifications,
        "resumeOnWiredConnect" to settings.resumeOnWiredConnect,
        "btAutoResumeSameDeviceOnly" to settings.btAutoResumeSameDeviceOnly,
        "btAutoResumeWindowMin" to settings.btAutoResumeWindowMin,
        "resumeAfterCalls" to settings.resumeAfterCalls,
        "saveSearchHistory" to settings.saveSearchHistory,
        "playSearchFromResults" to settings.playSearchFromResults,
        "hideShortSongsEnabled" to settings.hideShortSongsEnabled,
        "minSongDurationMs" to settings.minSongDurationMs,
        "smartSleepLastMinutes" to settings.smartSleepLastMinutes,
        "blockedArtists" to serializeTombstoneMap(blockedArtists),
        "dislikedTracks" to serializeTombstoneMap(dislikedTracks)
    )

    private fun parseSettingsFromMap(data: Map<String, Any?>, fallback: UserSettings): UserSettings {
        val eqBands = (data["eqBandGainsMb"] as? List<*>)
            ?.mapNotNull { (it as? Number)?.toInt() }
            ?.takeIf { it.size == 5 }
            ?: fallback.eqBandGainsMb
        val customEqBands = (data["eqCustomBandGainsMb"] as? List<*>)
            ?.mapNotNull { (it as? Number)?.toInt() }
            ?.takeIf { it.size == 5 }
            ?: fallback.eqCustomBandGainsMb
        val favArtists = (data["favoriteArtists"] as? List<*>)
            ?.mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }
            ?: fallback.favoriteArtists
        val langs = (data["preferredLanguages"] as? List<*>)
            ?.mapNotNull { (it as? String)?.let { code -> TrackLanguage.fromCode(code) } }
            ?.filter { it != TrackLanguage.UNKNOWN }
            ?: fallback.preferredLanguages

        return fallback.copy(
            themePreset = (data["themePreset"] as? String)?.let { ShadeThemePreset.fromId(it) } ?: fallback.themePreset,
            accentPreset = (data["accentPreset"] as? String)?.let { AccentPreset.fromId(it) } ?: fallback.accentPreset,
            privateSession = (data["privateSession"] as? Boolean) ?: fallback.privateSession,
            skipExplicit = (data["skipExplicit"] as? Boolean) ?: fallback.skipExplicit,
            autoplayRadio = (data["autoplayRadio"] as? Boolean) ?: fallback.autoplayRadio,
            playbackSpeed = (data["playbackSpeed"] as? Number)?.toFloat() ?: fallback.playbackSpeed,
            eqEnabled = (data["eqEnabled"] as? Boolean) ?: fallback.eqEnabled,
            eqPreset = (data["eqPreset"] as? String)?.let { EqPreset.fromId(it) } ?: fallback.eqPreset,
            eqBandGainsMb = eqBands,
            eqCustomBandGainsMb = customEqBands,
            extraBassPercent = (data["extraBassPercent"] as? Number)?.toInt() ?: fallback.extraBassPercent,
            bassBoostStrength = (data["bassBoostStrength"] as? Number)?.toInt() ?: fallback.bassBoostStrength,
            lyricsOffsetMs = (data["lyricsOffsetMs"] as? Number)?.toInt() ?: fallback.lyricsOffsetMs,
            skipSponsorSegments = (data["skipSponsorSegments"] as? Boolean) ?: fallback.skipSponsorSegments,
            favoriteArtists = favArtists,
            preferredLanguages = langs,
            artistOnboardingCompleted = (data["artistOnboardingCompleted"] as? Boolean) ?: fallback.artistOnboardingCompleted,
            userName = (data["userName"] as? String)?.trim()?.ifBlank { fallback.userName } ?: fallback.userName,
            streamingQuality = (data["streamingQuality"] as? String) ?: fallback.streamingQuality,
            dataSaverEnabled = (data["dataSaverEnabled"] as? Boolean) ?: fallback.dataSaverEnabled,
            loudnessNormMode = (data["loudnessNormMode"] as? String) ?: fallback.loudnessNormMode,
            loudnessTargetLevel = (data["loudnessTargetLevel"] as? String) ?: fallback.loudnessTargetLevel,
            loudnessPreAnalyzeNext = (data["loudnessPreAnalyzeNext"] as? Boolean) ?: fallback.loudnessPreAnalyzeNext,
            pauseOnHeadphonesUnplugged = (data["pauseOnHeadphonesUnplugged"] as? Boolean) ?: fallback.pauseOnHeadphonesUnplugged,
            autoResumeOnBluetoothReconnect = (data["autoResumeOnBluetoothReconnect"] as? Boolean) ?: fallback.autoResumeOnBluetoothReconnect,
            headsetLongPressAction = (data["headsetLongPressAction"] as? String) ?: fallback.headsetLongPressAction,
            hideLockScreenDetails = (data["hideLockScreenDetails"] as? Boolean) ?: fallback.hideLockScreenDetails,
            pauseOnOtherAppAudio = (data["pauseOnOtherAppAudio"] as? Boolean) ?: fallback.pauseOnOtherAppAudio,
            duckOnNotifications = (data["duckOnNotifications"] as? Boolean) ?: fallback.duckOnNotifications,
            resumeOnWiredConnect = (data["resumeOnWiredConnect"] as? Boolean) ?: fallback.resumeOnWiredConnect,
            btAutoResumeSameDeviceOnly = (data["btAutoResumeSameDeviceOnly"] as? Boolean) ?: fallback.btAutoResumeSameDeviceOnly,
            btAutoResumeWindowMin = (data["btAutoResumeWindowMin"] as? Number)?.toInt() ?: fallback.btAutoResumeWindowMin,
            resumeAfterCalls = (data["resumeAfterCalls"] as? Boolean) ?: fallback.resumeAfterCalls,
            saveSearchHistory = (data["saveSearchHistory"] as? Boolean) ?: fallback.saveSearchHistory,
            playSearchFromResults = (data["playSearchFromResults"] as? Boolean) ?: fallback.playSearchFromResults,
            hideShortSongsEnabled = (data["hideShortSongsEnabled"] as? Boolean) ?: fallback.hideShortSongsEnabled,
            minSongDurationMs = (data["minSongDurationMs"] as? Number)?.toLong() ?: fallback.minSongDurationMs,
            smartSleepLastMinutes = (data["smartSleepLastMinutes"] as? Number)?.toInt() ?: fallback.smartSleepLastMinutes
        )
    }

    private fun serializeTombstoneMap(map: Map<String, SyncedTombstoneEntry>): Map<String, Any> {
        val out = LinkedHashMap<String, Any>(map.size)
        map.forEach { (k, v) ->
            out[k] = mapOf(
                "displayName" to v.displayName,
                "extraArtist" to v.extraArtist,
                "extraArtwork" to v.extraArtwork,
                "updatedAt" to v.updatedAt,
                "deleted" to v.deleted,
                "deletedAt" to v.deletedAt
            )
        }
        return out
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseTombstoneMap(raw: Map<String, Any?>?): Map<String, SyncedTombstoneEntry> {
        if (raw == null) return emptyMap()
        val out = LinkedHashMap<String, SyncedTombstoneEntry>(raw.size)
        raw.forEach { (key, value) ->
            val m = value as? Map<String, Any?> ?: return@forEach
            out[key] = SyncedTombstoneEntry(
                key = key,
                displayName = (m["displayName"] as? String).orEmpty(),
                extraArtist = (m["extraArtist"] as? String).orEmpty(),
                extraArtwork = (m["extraArtwork"] as? String).orEmpty(),
                updatedAt = (m["updatedAt"] as? Number)?.toLong() ?: 0L,
                deleted = (m["deleted"] as? Boolean) ?: false,
                deletedAt = (m["deletedAt"] as? Number)?.toLong() ?: 0L
            )
        }
        return out
    }

    private fun serializeHistoryEvent(ev: SyncedHistoryEvent): Map<String, Any> = mapOf(
        "trackId" to ev.trackId,
        "title" to ev.title,
        "artist" to ev.artist,
        "album" to ev.album,
        "artworkUrl" to ev.artworkUrl,
        "durationMs" to ev.durationMs,
        "source" to ev.source,
        "genre" to ev.genre,
        "playedMs" to ev.playedMs,
        "playedAt" to ev.playedAt,
        "hourOfDay" to ev.hourOfDay,
        "origin" to ev.origin,
        "playedFull" to ev.playedFull,
        "earlySkip" to ev.earlySkip,
        "weight" to ev.weight
    )

    private fun parseHistoryEvent(m: Map<String, Any?>): SyncedHistoryEvent? {
        val trackId = (m["trackId"] as? String)?.trim().orEmpty()
        val title = (m["title"] as? String)?.trim().orEmpty()
        if (trackId.isBlank() || title.isBlank()) return null
        return SyncedHistoryEvent(
            trackId = trackId,
            title = title,
            artist = (m["artist"] as? String).orEmpty(),
            album = (m["album"] as? String).orEmpty(),
            artworkUrl = (m["artworkUrl"] as? String).orEmpty(),
            durationMs = (m["durationMs"] as? Number)?.toLong() ?: 0L,
            source = (m["source"] as? String)?.ifBlank { TrackSource.MUSIC_CATALOG.name }
                ?: TrackSource.MUSIC_CATALOG.name,
            genre = (m["genre"] as? String).orEmpty(),
            playedMs = (m["playedMs"] as? Number)?.toLong() ?: 0L,
            playedAt = (m["playedAt"] as? Number)?.toLong() ?: 0L,
            hourOfDay = (m["hourOfDay"] as? Number)?.toInt() ?: 12,
            origin = (m["origin"] as? String)?.ifBlank { PlayOrigin.QUEUE.name } ?: PlayOrigin.QUEUE.name,
            playedFull = (m["playedFull"] as? Boolean) ?: false,
            earlySkip = (m["earlySkip"] as? Boolean) ?: false,
            weight = (m["weight"] as? Number)?.toDouble() ?: 0.5
        )
    }

    private fun serializeStatsDoc(doc: InstallMonthlyStatsDoc): Map<String, Any> = mapOf(
        "installId" to doc.installId,
        "monthKey" to doc.monthKey,
        "updatedAt" to doc.updatedAt,
        "totalPlays" to doc.totalPlays,
        "totalPlayedMs" to doc.totalPlayedMs,
        "hourlyPlays" to doc.hourlyPlays,
        "hourlyMs" to doc.hourlyMs,
        "trackCounts" to doc.trackCounts,
        "trackMeta" to doc.trackMeta.mapValues { it.value.toMap() },
        "artistCounts" to doc.artistCounts,
        "artistMs" to doc.artistMs
    )

    @Suppress("UNCHECKED_CAST")
    private fun parseStatsDoc(data: Map<String, Any?>): InstallMonthlyStatsDoc? {
        val installId = (data["installId"] as? String)?.trim().orEmpty()
        val monthKey = (data["monthKey"] as? String)?.trim().orEmpty()
        if (installId.isBlank() || monthKey.isBlank()) return null

        val hp = (data["hourlyPlays"] as? List<*>)?.map { (it as? Number)?.toInt() ?: 0 } ?: List(24) { 0 }
        val hm = (data["hourlyMs"] as? List<*>)?.map { (it as? Number)?.toLong() ?: 0L } ?: List(24) { 0L }
        val tc = (data["trackCounts"] as? Map<String, Any?>)?.mapValues { (_, v) -> (v as? Number)?.toInt() ?: 0 }
            ?: emptyMap()
        val tm = (data["trackMeta"] as? Map<String, Any?>)?.mapNotNull { (k, v) ->
            val map = v as? Map<String, Any?> ?: return@mapNotNull null
            SyncedTrackPayload.fromMap(map)?.let { k to it }
        }?.toMap() ?: emptyMap()
        val ac = (data["artistCounts"] as? Map<String, Any?>)?.mapValues { (_, v) -> (v as? Number)?.toInt() ?: 0 }
            ?: emptyMap()
        val am = (data["artistMs"] as? Map<String, Any?>)?.mapValues { (_, v) -> (v as? Number)?.toLong() ?: 0L }
            ?: emptyMap()

        return InstallMonthlyStatsDoc(
            installId = installId,
            monthKey = monthKey,
            updatedAt = (data["updatedAt"] as? Number)?.toLong() ?: 0L,
            totalPlays = (data["totalPlays"] as? Number)?.toInt() ?: 0,
            totalPlayedMs = (data["totalPlayedMs"] as? Number)?.toLong() ?: 0L,
            hourlyPlays = hp,
            hourlyMs = hm,
            trackCounts = tc,
            trackMeta = tm,
            artistCounts = ac,
            artistMs = am
        )
    }

    private fun mapFirestoreError(e: Throwable): String {
        val code = (e as? FirebaseFirestoreException)?.code
        return when (code) {
            FirebaseFirestoreException.Code.UNAVAILABLE ->
                "No internet connection. Your changes are queued and will sync when you're online."
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "Cloud sync permission denied. Please check your Firestore security rules."
            FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                "Your session expired. Please sign in with Google again."
            FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED ->
                "Free cloud quota reached for today. Sync will resume automatically tomorrow."
            else -> e.localizedMessage ?: "Cloud sync failed. Please try again later."
        }
    }

    companion object {
        private const val TAG = "CloudSyncManager"

        @Volatile
        private var instance: CloudSyncManager? = null

        fun getInstance(context: Context): CloudSyncManager {
            return instance ?: synchronized(this) {
                instance ?: CloudSyncManager(context.applicationContext).also { instance = it }
            }
        }

        fun monthKeyFor(timestampMs: Long): String {
            val fmt = SimpleDateFormat("yyyy-MM", Locale.US)
            return fmt.format(Date(timestampMs))
        }

        fun dayKeyFor(timestampMs: Long): String {
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            return fmt.format(Date(timestampMs))
        }

        fun rollingMonthKeys(nowMs: Long, count: Int): Set<String> {
            val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
            val out = LinkedHashSet<String>(count)
            repeat(count) {
                out.add(String.format(Locale.US, "%04d-%02d", cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1))
                cal.add(Calendar.MONTH, -1)
            }
            return out
        }
    }
}
