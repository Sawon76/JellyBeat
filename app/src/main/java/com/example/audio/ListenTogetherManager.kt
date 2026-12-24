package com.example.audio

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Immutable
import com.example.data.local.PreferencesRepository
import com.example.data.local.ShadeDatabase
import com.example.data.local.toTrack
import com.example.model.Track
import com.example.model.TrackSource
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.MutableData
import com.google.firebase.database.ServerValue
import com.google.firebase.database.Transaction
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.security.SecureRandom
import kotlin.coroutines.resume
import kotlin.math.abs

enum class ListenTogetherDuration(val label: String, val durationMs: Long) {
    ONE_HOUR("1 hour", 1L * 3600_000L),
    TWENTY_FOUR_HOURS("24 hours", 24L * 3600_000L),
    SEVEN_DAYS("7 days", 7L * 24L * 3600_000L),
    THIRTY_DAYS("30 days", 30L * 24L * 3600_000L)
}

@Immutable
data class SharedPartnerPlaylist(
    val id: String,
    val name: String,
    val description: String = "",
    val tracks: List<Track> = emptyList(),
    val updatedAt: Long = 0L
)

@Immutable
data class ListenTogetherUiState(
    val isPaired: Boolean = false,
    val isOwner: Boolean = false,
    val roomKey: String = "",
    val expiresAtMs: Long = 0L,
    val remainingMs: Long = 0L,
    val partnerJoined: Boolean = false,
    val partnerOnline: Boolean = false,
    val partnerName: String = "",
    val isSyncPaused: Boolean = false,
    val sharePlaylistsEnabled: Boolean = true,
    val partnerPlaylists: List<SharedPartnerPlaylist> = emptyList(),
    val isConnected: Boolean = false,
    val isBusy: Boolean = false,
    val statusNotice: String? = null,
    val errorMessage: String? = null
)

private data class RemotePlaybackState(
    val songId: String,
    val title: String,
    val artist: String,
    val artworkUrl: String,
    val durationMs: Long,
    val isPlaying: Boolean,
    val positionMs: Long,
    val updatedAt: Long,
    val updatedBy: String,
    val revision: Long
)

/**
 * Coordinates two-device "Listen Together" playback synchronization over Firebase Realtime Database
 * (Spark plan compatible: Anonymous Auth, `.info/serverTimeOffset`, `revision` transactions,
 * `.info/connected` + `onDisconnect()` presence, and `goOffline()` whenever idle).
 *
 * Process-level singleton attached to [ShadeAudioEngine] so syncing continues seamlessly while
 * [ShadePlaybackService] runs in the background or with the screen off.
 */
class ListenTogetherManager private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = PreferencesRepository(appContext)
    private val dao = ShadeDatabase.getInstance(appContext).shadeDao()
    private val engine = ShadeAudioEngine.getInstance(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val rng = SecureRandom()

    private val _state = MutableStateFlow(ListenTogetherUiState())
    val state: StateFlow<ListenTogetherUiState> = _state.asStateFlow()

    @Volatile
    private var serverTimeOffsetMs: Long = 0L

    @Volatile
    private var myUid: String = ""

    @Volatile
    private var ownerUid: String = ""

    @Volatile
    private var guestUid: String = ""

    @Volatile
    private var lastAppliedRevision: Long = -1L

    @Volatile
    private var lastRemotePlayback: RemotePlaybackState? = null

    private var activeRoomRef: DatabaseReference? = null
    private var metaListener: ValueEventListener? = null
    private var playbackListener: ValueEventListener? = null
    private var presenceListener: ValueEventListener? = null
    private var profilesListener: ValueEventListener? = null
    private var sharedPlaylistsListener: ValueEventListener? = null
    private var connectedListener: ValueEventListener? = null
    private var offsetListener: ValueEventListener? = null

    private var driftJob: Job? = null
    private var countdownJob: Job? = null
    private var playlistSyncJob: Job? = null
    private var restoreAttempted = false

    private fun serverNowMs(): Long = System.currentTimeMillis() + serverTimeOffsetMs

    private val engineBridge = object : ShadeAudioEngine.ListenTogetherEngineBridge {
        override fun onUserSelectTrack(track: Track, positionMs: Long, isPlaying: Boolean) {
            val st = _state.value
            if (!st.isPaired || st.isSyncPaused) return
            val videoId = track.youtubeVideoId()
            if (track.source != TrackSource.MUSIC_CATALOG || videoId.isBlank()) {
                _state.update {
                    it.copy(statusNotice = "Local files can't be synced with your partner — choose an online song to listen together.")
                }
                return
            }
            _state.update { it.copy(statusNotice = null) }
            publishPlaybackAction(
                songId = videoId,
                title = track.title,
                artist = track.artist,
                artworkUrl = track.artworkUrl,
                durationMs = track.durationMs.coerceAtLeast(0L),
                isPlaying = isPlaying,
                positionMs = positionMs.coerceAtLeast(0L)
            )
        }

        override fun onUserPlayPause(isPlaying: Boolean, positionMs: Long) {
            val st = _state.value
            if (!st.isPaired || st.isSyncPaused) return
            val current = engine.state.value.currentTrack
            val videoId = current?.youtubeVideoId().orEmpty()
            if (current == null || current.source != TrackSource.MUSIC_CATALOG || videoId.isBlank()) return
            publishPlaybackAction(
                songId = videoId,
                title = current.title,
                artist = current.artist,
                artworkUrl = current.artworkUrl,
                durationMs = engine.state.value.durationMs.coerceAtLeast(current.durationMs),
                isPlaying = isPlaying,
                positionMs = positionMs.coerceAtLeast(0L)
            )
        }

        override fun onUserSeek(positionMs: Long, isPlaying: Boolean) {
            val st = _state.value
            if (!st.isPaired || st.isSyncPaused) return
            val current = engine.state.value.currentTrack
            val videoId = current?.youtubeVideoId().orEmpty()
            if (current == null || current.source != TrackSource.MUSIC_CATALOG || videoId.isBlank()) return
            publishPlaybackAction(
                songId = videoId,
                title = current.title,
                artist = current.artist,
                artworkUrl = current.artworkUrl,
                durationMs = engine.state.value.durationMs.coerceAtLeast(current.durationMs),
                isPlaying = isPlaying,
                positionMs = positionMs.coerceAtLeast(0L)
            )
        }

        override fun onNaturalTrackEnd(finishedTrack: Track, nextCandidate: Track?): Boolean {
            val st = _state.value
            if (!st.isPaired || st.isSyncPaused) return false
            // Single auto-advance: owner advances when online; guest advances only if owner is offline
            val iAmLeader = st.isOwner || !st.partnerOnline
            if (!iAmLeader) {
                // Non-leader pauses locally and waits for the leader's revision update
                engine.applyRemotePlayPause(shouldPlay = false)
                return true
            }
            val nextVid = nextCandidate?.youtubeVideoId().orEmpty()
            if (nextCandidate != null && nextCandidate.source == TrackSource.MUSIC_CATALOG && nextVid.isNotBlank()) {
                val expectedRev = lastAppliedRevision.coerceAtLeast(0L)
                publishPlaybackAction(
                    songId = nextVid,
                    title = nextCandidate.title,
                    artist = nextCandidate.artist,
                    artworkUrl = nextCandidate.artworkUrl,
                    durationMs = nextCandidate.durationMs.coerceAtLeast(0L),
                    isPlaying = true,
                    positionMs = 0L,
                    expectedMinRevision = expectedRev
                )
                engine.applyRemoteTrack(nextCandidate, { 0L }, shouldPlay = true)
            } else {
                // Queue finished: publish paused at end
                val vid = finishedTrack.youtubeVideoId()
                if (vid.isNotBlank()) {
                    publishPlaybackAction(
                        songId = vid,
                        title = finishedTrack.title,
                        artist = finishedTrack.artist,
                        artworkUrl = finishedTrack.artworkUrl,
                        durationMs = finishedTrack.durationMs.coerceAtLeast(0L),
                        isPlaying = false,
                        positionMs = finishedTrack.durationMs.coerceAtLeast(0L)
                    )
                }
                engine.applyRemotePlayPause(shouldPlay = false)
            }
            return true
        }

        override fun onLocalResumeCatchUp(): Boolean {
            val st = _state.value
            if (!st.isPaired || st.isSyncPaused) return false
            val remote = lastRemotePlayback ?: return false
            if (remote.songId.isBlank()) return false
            applyRemotePlayback(remote, forceApply = true)
            return true
        }

        override fun onRemoteTrackUnavailable(track: Track) {
            _state.update {
                it.copy(statusNotice = "\"${track.title}\" is unavailable on this device.")
            }
        }
    }

    fun setSyncPaused(paused: Boolean) {
        val st = _state.value
        if (!st.isPaired || st.isSyncPaused == paused) return
        _state.update {
            it.copy(
                isSyncPaused = paused,
                statusNotice = if (paused) {
                    "Partner sharing paused — your music won't sync until resumed."
                } else {
                    null
                }
            )
        }
        if (!paused) {
            // Immediately catch up to the shared room state when resuming sharing
            val remote = lastRemotePlayback
            if (remote != null && remote.songId.isNotBlank() && !engine.isLocallyInterrupted()) {
                applyRemotePlayback(remote, forceApply = true)
            }
        }
    }

    fun setSharePlaylistsEnabled(enabled: Boolean) {
        scope.launch {
            prefs.setSharePlaylistsWithPartner(enabled)
            _state.update { it.copy(sharePlaylistsEnabled = enabled) }
            val roomRef = activeRoomRef
            val uid = myUid
            if (!_state.value.isPaired || roomRef == null || uid.isBlank()) return@launch
            if (enabled) {
                startLocalPlaylistSync(roomRef, uid)
            } else {
                playlistSyncJob?.cancel()
                playlistSyncJob = null
                runCatching { roomRef.child("sharedPlaylists").child(uid).removeValue() }
            }
        }
    }

    fun clearErrorsAndNotices() {
        _state.update { it.copy(errorMessage = null, statusNotice = null) }
    }

    /** Restores any saved non-expired Listen Together room on app/service startup. */
    fun restoreSavedSessionIfAny() {
        if (restoreAttempted) return
        restoreAttempted = true
        scope.launch {
            val saved = prefs.getSavedListenTogetherRoom() ?: run {
                goOfflineQuietly()
                return@launch
            }
            val (savedKey, savedIsOwner, savedExpiresAt) = saved
            if (savedExpiresAt > 0L && System.currentTimeMillis() >= savedExpiresAt) {
                prefs.clearListenTogetherRoom()
                goOfflineQuietly()
                return@launch
            }
            rejoinSavedRoom(savedKey, savedIsOwner)
        }
    }

    fun createRoom(duration: ListenTogetherDuration) {
        scope.launch {
            _state.update { it.copy(isBusy = true, errorMessage = null, statusNotice = null) }
            val (db, uid) = prepareFirebaseAndAuth() ?: return@launch

            // Wait briefly for serverTimeOffset if available
            attachServerOffsetListener(db)
            delay(150L)

            val now = serverNowMs()
            val expiresAt = now + duration.durationMs

            var createdKey: String? = null
            for (attempt in 0 until 5) {
                val candidateKey = generateRoomKey()
                val ok = tryCreateRoomMetaTransaction(db, candidateKey, uid, expiresAt)
                if (ok) {
                    createdKey = candidateKey
                    break
                }
            }

            if (createdKey == null) {
                _state.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = "Could not create a room right now. Check your connection and try again."
                    )
                }
                goOfflineQuietly()
                return@launch
            }

            myUid = uid
            ownerUid = uid
            guestUid = ""
            lastAppliedRevision = -1L
            lastRemotePlayback = null

            prefs.saveListenTogetherRoom(createdKey, isOwner = true, expiresAtMs = expiresAt)
            attachActiveRoom(db, createdKey, isOwner = true, expiresAtMs = expiresAt, partnerAlreadyJoined = false)

            // If user already has an online song loaded, publish it as revision 1
            val currentTrack = engine.state.value.currentTrack
            val currentVid = currentTrack?.youtubeVideoId().orEmpty()
            if (currentTrack != null && currentTrack.source == TrackSource.MUSIC_CATALOG && currentVid.isNotBlank()) {
                publishPlaybackAction(
                    songId = currentVid,
                    title = currentTrack.title,
                    artist = currentTrack.artist,
                    artworkUrl = currentTrack.artworkUrl,
                    durationMs = engine.state.value.durationMs.coerceAtLeast(currentTrack.durationMs),
                    isPlaying = engine.state.value.isPlaying,
                    positionMs = engine.currentPlaybackPositionMs()
                )
            }
        }
    }

    fun joinRoom(rawKey: String) {
        val normalizedKey = normalizeRoomKey(rawKey)
        if (normalizedKey.length < 8) {
            _state.update { it.copy(errorMessage = "Enter a valid 8-character key.") }
            return
        }

        scope.launch {
            _state.update { it.copy(isBusy = true, errorMessage = null, statusNotice = null) }
            val (db, uid) = prepareFirebaseAndAuth() ?: return@launch

            attachServerOffsetListener(db)
            delay(150L)

            val metaSnap = readOnce(db.reference.child("rooms").child(normalizedKey).child("meta"))
            if (metaSnap == null) {
                _state.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = "Unable to connect. Check your internet connection and try again."
                    )
                }
                goOfflineQuietly()
                return@launch
            }
            if (!metaSnap.exists()) {
                _state.update {
                    it.copy(isBusy = false, errorMessage = "Invalid key. No active session found.")
                }
                goOfflineQuietly()
                return@launch
            }

            val metaOwner = metaSnap.child("ownerUid").getValue(String::class.java).orEmpty()
            val metaGuest = metaSnap.child("guestUid").getValue(String::class.java).orEmpty()
            val expiresAt = metaSnap.child("expiresAt").getValue(Long::class.java) ?: 0L

            if (expiresAt <= serverNowMs()) {
                _state.update {
                    it.copy(isBusy = false, errorMessage = "This key has expired.")
                }
                goOfflineQuietly()
                return@launch
            }

            if (metaOwner == uid) {
                // Rejoining own room
                myUid = uid
                ownerUid = metaOwner
                guestUid = metaGuest
                lastAppliedRevision = -1L
                lastRemotePlayback = null
                prefs.saveListenTogetherRoom(normalizedKey, isOwner = true, expiresAtMs = expiresAt)
                attachActiveRoom(
                    db = db,
                    roomKey = normalizedKey,
                    isOwner = true,
                    expiresAtMs = expiresAt,
                    partnerAlreadyJoined = metaGuest.isNotBlank()
                )
                return@launch
            }

            if (metaGuest.isNotBlank() && metaGuest != uid) {
                _state.update {
                    it.copy(isBusy = false, errorMessage = "This key is already in use by another pair.")
                }
                goOfflineQuietly()
                return@launch
            }

            // Claim guestUid atomically via transaction if empty
            if (metaGuest.isBlank()) {
                val claimed = tryClaimGuestTransaction(db, normalizedKey, uid)
                if (!claimed) {
                    _state.update {
                        it.copy(isBusy = false, errorMessage = "This key is already in use or has expired.")
                    }
                    goOfflineQuietly()
                    return@launch
                }
            }

            myUid = uid
            ownerUid = metaOwner
            guestUid = uid
            lastAppliedRevision = -1L
            lastRemotePlayback = null
            prefs.saveListenTogetherRoom(normalizedKey, isOwner = false, expiresAtMs = expiresAt)
            attachActiveRoom(
                db = db,
                roomKey = normalizedKey,
                isOwner = false,
                expiresAtMs = expiresAt,
                partnerAlreadyJoined = true
            )
        }
    }

    fun leaveRoom() {
        scope.launch {
            val roomRef = activeRoomRef
            val uid = myUid
            if (roomRef != null && uid.isNotBlank()) {
                runCatching {
                    roomRef.child("presence").child(uid).setValue(false)
                    roomRef.child("sharedPlaylists").child(uid).removeValue()
                }
            }
            teardownSession(
                notice = "Left Listen Together session.",
                clearSaved = true
            )
        }
    }

    fun revokeRoom() {
        scope.launch {
            val st = _state.value
            val roomRef = activeRoomRef
            if (!st.isPaired || !st.isOwner || roomRef == null) return@launch
            _state.update { it.copy(isBusy = true, errorMessage = null) }
            val deleted = removeOnce(roomRef)
            if (!deleted) {
                _state.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = "Could not revoke key right now. Check your connection."
                    )
                }
                return@launch
            }
            teardownSession(
                notice = "Key revoked. Both devices are now unpaired.",
                clearSaved = true
            )
        }
    }

    private suspend fun rejoinSavedRoom(roomKey: String, expectedOwner: Boolean) {
        val (db, uid) = prepareFirebaseAndAuth(silentOnError = true) ?: return
        attachServerOffsetListener(db)
        delay(150L)

        val metaSnap = readOnce(db.reference.child("rooms").child(roomKey).child("meta")) ?: return
        if (!metaSnap.exists()) {
            prefs.clearListenTogetherRoom()
            goOfflineQuietly()
            return
        }
        val metaOwner = metaSnap.child("ownerUid").getValue(String::class.java).orEmpty()
        val metaGuest = metaSnap.child("guestUid").getValue(String::class.java).orEmpty()
        val expiresAt = metaSnap.child("expiresAt").getValue(Long::class.java) ?: 0L

        if (expiresAt <= serverNowMs() || (metaOwner != uid && metaGuest != uid)) {
            prefs.clearListenTogetherRoom()
            goOfflineQuietly()
            return
        }

        val actualIsOwner = (metaOwner == uid) || expectedOwner && metaOwner == uid
        myUid = uid
        ownerUid = metaOwner
        guestUid = metaGuest
        lastAppliedRevision = -1L
        lastRemotePlayback = null
        attachActiveRoom(
            db = db,
            roomKey = roomKey,
            isOwner = actualIsOwner,
            expiresAtMs = expiresAt,
            partnerAlreadyJoined = metaGuest.isNotBlank()
        )
    }

    private suspend fun prepareFirebaseAndAuth(silentOnError: Boolean = false): Pair<FirebaseDatabase, String>? {
        val db = runCatching {
            if (FirebaseApp.getApps(appContext).isEmpty()) {
                FirebaseApp.initializeApp(appContext)
            }
            FirebaseDatabase.getInstance().apply { goOnline() }
        }.getOrElse { err ->
            Log.w(TAG, "Firebase Database unavailable", err)
            if (!silentOnError) {
                _state.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = "Firebase is not configured yet. Add google-services.json and enable Realtime Database."
                    )
                }
            }
            return null
        }

        val auth = runCatching { FirebaseAuth.getInstance() }.getOrElse { err ->
            Log.w(TAG, "Firebase Auth unavailable", err)
            if (!silentOnError) {
                _state.update {
                    it.copy(isBusy = false, errorMessage = "Unable to initialize Firebase Auth.")
                }
            }
            goOfflineQuietly()
            return null
        }

        val existingUid = auth.currentUser?.uid
        if (!existingUid.isNullOrBlank()) {
            return db to existingUid
        }

        val signedInUid = signInAnonymously(auth)
        if (signedInUid.isNullOrBlank()) {
            if (!silentOnError) {
                _state.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = "Could not connect to Listen Together. Check your internet connection."
                    )
                }
            }
            goOfflineQuietly()
            return null
        }
        return db to signedInUid
    }

    private fun attachServerOffsetListener(db: FirebaseDatabase) {
        if (offsetListener != null) return
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                serverTimeOffsetMs = snapshot.getValue(Long::class.java) ?: 0L
            }

            override fun onCancelled(error: DatabaseError) = Unit
        }
        offsetListener = listener
        db.getReference(".info/serverTimeOffset").addValueEventListener(listener)
    }

    private fun attachActiveRoom(
        db: FirebaseDatabase,
        roomKey: String,
        isOwner: Boolean,
        expiresAtMs: Long,
        partnerAlreadyJoined: Boolean
    ) {
        detachRoomListeners(db)

        val roomRef = db.reference.child("rooms").child(roomKey)
        activeRoomRef = roomRef

        engine.setListenTogetherBridge(engineBridge)

        _state.value = ListenTogetherUiState(
            isPaired = true,
            isOwner = isOwner,
            roomKey = roomKey,
            expiresAtMs = expiresAtMs,
            remainingMs = (expiresAtMs - serverNowMs()).coerceAtLeast(0L),
            partnerJoined = partnerAlreadyJoined,
            partnerOnline = false,
            partnerName = "",
            isSyncPaused = false,
            isConnected = true,
            isBusy = false,
            statusNotice = null,
            errorMessage = null
        )

        // Publish our display name from onboarding/settings to /rooms/{key}/profiles/{myUid}
        // and auto-sync local playlists if enabled
        scope.launch {
            val myName = runCatching { prefs.settings.first().userName.trim() }
                .getOrDefault("")
                .take(64)
            if (myUid.isNotBlank()) {
                roomRef.child("profiles").child(myUid).setValue(myName)
            }
            val shareEnabled = runCatching { prefs.getSharePlaylistsWithPartner() }.getOrDefault(true)
            _state.update { it.copy(sharePlaylistsEnabled = shareEnabled) }
            if (shareEnabled && myUid.isNotBlank()) {
                startLocalPlaylistSync(roomRef, myUid)
            }
        }

        // 1. Connection & onDisconnect() presence registration
        val connListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val connected = snapshot.getValue(Boolean::class.java) == true
                _state.update { it.copy(isConnected = connected) }
                if (connected && myUid.isNotBlank()) {
                    val myPresence = roomRef.child("presence").child(myUid)
                    myPresence.onDisconnect().setValue(false)
                    myPresence.setValue(true)
                    // Resync to latest room playback on reconnect (unless paused or in a phone call)
                    lastRemotePlayback?.let { latest ->
                        if (latest.songId.isNotBlank() &&
                            !engine.isLocallyInterrupted() &&
                            !_state.value.isSyncPaused
                        ) {
                            applyRemotePlayback(latest, forceApply = true)
                        }
                    }
                }
            }

            override fun onCancelled(error: DatabaseError) = Unit
        }
        connectedListener = connListener
        db.getReference(".info/connected").addValueEventListener(connListener)

        // 2. Meta listener (detect partner joining or host revoking/deleting room)
        val mListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (!snapshot.exists()) {
                    teardownSession(
                        notice = "Session ended — the key was revoked.",
                        clearSaved = true
                    )
                    return
                }
                val newOwner = snapshot.child("ownerUid").getValue(String::class.java).orEmpty()
                val newGuest = snapshot.child("guestUid").getValue(String::class.java).orEmpty()
                val partnerChanged = (if (_state.value.isOwner) newGuest != guestUid else newOwner != ownerUid)
                ownerUid = newOwner
                guestUid = newGuest
                _state.update { it.copy(partnerJoined = newGuest.isNotBlank()) }
                val partnerUid = if (_state.value.isOwner) newGuest else newOwner
                if (partnerChanged && partnerUid.isNotBlank()) {
                    roomRef.child("profiles").child(partnerUid).get().addOnSuccessListener { pSnap ->
                        val name = pSnap.getValue(String::class.java)?.trim().orEmpty()
                        if (name.isNotBlank()) {
                            _state.update { it.copy(partnerName = name) }
                        }
                    }
                    roomRef.child("presence").child(partnerUid).get().addOnSuccessListener { prSnap ->
                        val online = prSnap.getValue(Boolean::class.java) == true
                        _state.update { it.copy(partnerOnline = online) }
                    }
                    roomRef.child("sharedPlaylists").child(partnerUid).get().addOnSuccessListener { plSnap ->
                        _state.update { it.copy(partnerPlaylists = parsePartnerPlaylists(plSnap)) }
                    }
                }
            }

            override fun onCancelled(error: DatabaseError) {
                if (error.code == DatabaseError.PERMISSION_DENIED) {
                    teardownSession(
                        notice = "Listen Together session ended.",
                        clearSaved = true
                    )
                }
            }
        }
        metaListener = mListener
        roomRef.child("meta").addValueEventListener(mListener)

        // 3. Presence listener (partner online/offline)
        val prListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val partnerUid = if (_state.value.isOwner) guestUid else ownerUid
                val online = if (partnerUid.isNotBlank()) {
                    snapshot.child(partnerUid).getValue(Boolean::class.java) == true
                } else {
                    false
                }
                _state.update { it.copy(partnerOnline = online) }
            }

            override fun onCancelled(error: DatabaseError) = Unit
        }
        presenceListener = prListener
        roomRef.child("presence").addValueEventListener(prListener)

        // 3b. Profiles listener (partner display name from onboarding/settings)
        val pfListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val partnerUid = if (_state.value.isOwner) guestUid else ownerUid
                val name = if (partnerUid.isNotBlank()) {
                    snapshot.child(partnerUid).getValue(String::class.java)?.trim().orEmpty()
                } else {
                    ""
                }
                _state.update { it.copy(partnerName = name) }
            }

            override fun onCancelled(error: DatabaseError) = Unit
        }
        profilesListener = pfListener
        roomRef.child("profiles").addValueEventListener(pfListener)

        // 3c. Shared playlists listener (automatically shows partner's playlists in real time)
        val spListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val partnerUid = if (_state.value.isOwner) guestUid else ownerUid
                val playlists = if (partnerUid.isNotBlank()) {
                    parsePartnerPlaylists(snapshot.child(partnerUid))
                } else {
                    emptyList()
                }
                _state.update { it.copy(partnerPlaylists = playlists) }
            }

            override fun onCancelled(error: DatabaseError) = Unit
        }
        sharedPlaylistsListener = spListener
        roomRef.child("sharedPlaylists").addValueEventListener(spListener)

        // 4. Playback listener
        val pbListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (!snapshot.exists()) return
                val remote = parseRemotePlayback(snapshot) ?: return
                val isInitialAttach = lastAppliedRevision < 0L
                if (remote.revision <= lastAppliedRevision) return
                lastAppliedRevision = remote.revision
                lastRemotePlayback = remote
                // If user paused partner sharing or is currently interrupted (e.g. phone call),
                // remember the latest state but do NOT interrupt local audio — we will catch up on resume!
                if (_state.value.isSyncPaused || engine.isLocallyInterrupted()) return
                // Skip our own live echoes, but still sync on initial attach/restart if needed
                if (!isInitialAttach && remote.updatedBy == myUid) return
                if (isInitialAttach && remote.updatedBy == myUid) {
                    val curVid = engine.state.value.currentTrack?.youtubeVideoId().orEmpty()
                    if (curVid == remote.songId && engine.state.value.isPlaying == remote.isPlaying) return
                }
                applyRemotePlayback(remote, forceApply = isInitialAttach)
            }

            override fun onCancelled(error: DatabaseError) {
                if (error.code == DatabaseError.PERMISSION_DENIED && serverNowMs() >= expiresAtMs) {
                    teardownSession(
                        notice = "Listen Together key expired.",
                        clearSaved = true
                    )
                }
            }
        }
        playbackListener = pbListener
        roomRef.child("playback").addValueEventListener(pbListener)

        // 5. Drift correction loop (every 4s, seek only if drift > 1.5s)
        driftJob?.cancel()
        driftJob = scope.launch {
            while (isActive) {
                delay(DRIFT_CHECK_INTERVAL_MS)
                val st = _state.value
                if (!st.isPaired || !st.isConnected || st.isSyncPaused) continue
                if (engine.isLocallyInterrupted() || !engine.isActivePlayerReady()) continue
                val remote = lastRemotePlayback ?: continue
                if (!remote.isPlaying || remote.songId.isBlank()) continue
                val currentVid = engine.state.value.currentTrack?.youtubeVideoId().orEmpty()
                if (currentVid != remote.songId) continue
                val targetPos = computeTargetPositionMs(remote)
                val actualPos = engine.currentPlaybackPositionMs()
                if (abs(actualPos - targetPos) > DRIFT_THRESHOLD_MS) {
                    engine.applyRemoteSeek(targetPos)
                }
            }
        }

        // 6. Expiry countdown loop (1s tick)
        countdownJob?.cancel()
        countdownJob = scope.launch {
            while (isActive) {
                val rem = (expiresAtMs - serverNowMs()).coerceAtLeast(0L)
                _state.update { it.copy(remainingMs = rem) }
                if (rem <= 0L) {
                    teardownSession(
                        notice = "Listen Together key expired.",
                        clearSaved = true
                    )
                    break
                }
                delay(1_000L)
            }
        }
    }

    private fun applyRemotePlayback(remote: RemotePlaybackState, forceApply: Boolean) {
        if (remote.songId.isBlank()) return
        val currentTrack = engine.state.value.currentTrack
        val currentVid = currentTrack?.youtubeVideoId().orEmpty()

        if (currentVid != remote.songId) {
            val remoteTrack = Track(
                id = "yt_${remote.songId}",
                title = remote.title.ifBlank { "Shared Track" },
                artist = remote.artist.ifBlank { "Unknown Artist" },
                artworkUrl = remote.artworkUrl,
                pipedVideoId = remote.songId,
                durationMs = remote.durationMs,
                source = TrackSource.MUSIC_CATALOG
            )
            engine.applyRemoteTrack(
                track = remoteTrack,
                targetPositionMsProvider = {
                    val latest = lastRemotePlayback?.takeIf { it.songId == remote.songId } ?: remote
                    computeTargetPositionMs(latest)
                },
                shouldPlay = remote.isPlaying
            )
            return
        }

        val targetPos = computeTargetPositionMs(remote)
        val actualPos = engine.currentPlaybackPositionMs()
        val needsSeek = forceApply || abs(actualPos - targetPos) > DRIFT_THRESHOLD_MS
        engine.applyRemotePlayPause(
            shouldPlay = remote.isPlaying,
            targetPositionMs = if (needsSeek) targetPos else null
        )
    }

    private fun computeTargetPositionMs(remote: RemotePlaybackState): Long {
        val raw = if (remote.isPlaying && remote.updatedAt > 0L) {
            val elapsed = (serverNowMs() - remote.updatedAt).coerceAtLeast(0L)
            remote.positionMs + elapsed
        } else {
            remote.positionMs
        }
        return if (remote.durationMs > 1_000L) {
            raw.coerceIn(0L, remote.durationMs - 500L)
        } else {
            raw.coerceAtLeast(0L)
        }
    }

    private fun publishPlaybackAction(
        songId: String,
        title: String,
        artist: String,
        artworkUrl: String,
        durationMs: Long,
        isPlaying: Boolean,
        positionMs: Long,
        expectedMinRevision: Long? = null
    ) {
        val roomRef = activeRoomRef ?: return
        val uid = myUid
        if (uid.isBlank() || songId.isBlank()) return

        val playbackRef = roomRef.child("playback")
        playbackRef.runTransaction(object : Transaction.Handler {
            override fun doTransaction(currentData: MutableData): Transaction.Result {
                val currentRev = currentData.child("revision").getValue(Long::class.java) ?: 0L
                if (expectedMinRevision != null && currentRev > expectedMinRevision) {
                    return Transaction.abort()
                }
                val nextRev = currentRev + 1L
                currentData.value = mapOf(
                    "songId" to songId,
                    "title" to title.take(240),
                    "artist" to artist.take(240),
                    "artworkUrl" to artworkUrl.take(1024),
                    "durationMs" to durationMs.coerceIn(0L, 86_400_000L),
                    "isPlaying" to isPlaying,
                    "positionMs" to positionMs.coerceIn(0L, 86_400_000L),
                    "updatedAt" to ServerValue.TIMESTAMP,
                    "updatedBy" to uid,
                    "revision" to nextRev
                )
                return Transaction.success(currentData)
            }

            override fun onComplete(
                error: DatabaseError?,
                committed: Boolean,
                currentData: DataSnapshot?
            ) {
                if (error != null) {
                    Log.w(TAG, "Playback transaction failed: ${error.message}")
                    if (error.code == DatabaseError.PERMISSION_DENIED &&
                        serverNowMs() >= _state.value.expiresAtMs
                    ) {
                        teardownSession(notice = "Listen Together key expired.", clearSaved = true)
                    }
                } else if (committed && currentData != null) {
                    parseRemotePlayback(currentData)?.let { parsed ->
                        if (parsed.revision > lastAppliedRevision) {
                            lastAppliedRevision = parsed.revision
                            lastRemotePlayback = parsed
                        }
                    }
                }
            }
        }, false)
    }

    private fun teardownSession(notice: String?, clearSaved: Boolean) {
        driftJob?.cancel()
        driftJob = null
        countdownJob?.cancel()
        countdownJob = null
        playlistSyncJob?.cancel()
        playlistSyncJob = null

        engine.setListenTogetherBridge(null)
        runCatching { detachRoomListeners(FirebaseDatabase.getInstance()) }
        activeRoomRef = null
        ownerUid = ""
        guestUid = ""
        lastAppliedRevision = -1L
        lastRemotePlayback = null

        if (clearSaved) {
            scope.launch { prefs.clearListenTogetherRoom() }
        }
        goOfflineQuietly()

        _state.value = ListenTogetherUiState(
            isPaired = false,
            statusNotice = notice
        )
    }

    private fun detachRoomListeners(db: FirebaseDatabase) {
        val ref = activeRoomRef
        if (ref != null) {
            metaListener?.let { ref.child("meta").removeEventListener(it) }
            playbackListener?.let { ref.child("playback").removeEventListener(it) }
            presenceListener?.let { ref.child("presence").removeEventListener(it) }
            profilesListener?.let { ref.child("profiles").removeEventListener(it) }
            sharedPlaylistsListener?.let { ref.child("sharedPlaylists").removeEventListener(it) }
        }
        connectedListener?.let { db.getReference(".info/connected").removeEventListener(it) }
        offsetListener?.let { db.getReference(".info/serverTimeOffset").removeEventListener(it) }
        metaListener = null
        playbackListener = null
        presenceListener = null
        profilesListener = null
        sharedPlaylistsListener = null
        connectedListener = null
        offsetListener = null
    }

    private fun goOfflineQuietly() {
        runCatching {
            if (FirebaseApp.getApps(appContext).isNotEmpty()) {
                FirebaseDatabase.getInstance().goOffline()
            }
        }
    }

    private fun startLocalPlaylistSync(roomRef: DatabaseReference, uid: String) {
        playlistSyncJob?.cancel()
        playlistSyncJob = scope.launch(Dispatchers.IO) {
            combine(
                dao.observePlaylists(),
                dao.observeAllPlaylistTracks()
            ) { playlists, allTracks ->
                val byPlaylistId = allTracks.groupBy { it.playlistId }
                val payload = LinkedHashMap<String, Any>()
                for (pl in playlists.take(MAX_SHARED_PLAYLISTS)) {
                    val tracks = byPlaylistId[pl.id]
                        .orEmpty()
                        .map { it.toTrack() }
                        .filter { it.source == TrackSource.MUSIC_CATALOG && it.youtubeVideoId().isNotBlank() }
                        .take(MAX_TRACKS_PER_SHARED_PLAYLIST)
                    if (tracks.isEmpty()) continue
                    val tracksMap = LinkedHashMap<String, Any>()
                    tracks.forEachIndexed { idx, t ->
                        tracksMap[idx.toString()] = mapOf(
                            "songId" to t.youtubeVideoId().take(64),
                            "title" to t.title.take(240),
                            "artist" to t.artist.take(240),
                            "artworkUrl" to t.artworkUrl.take(1024),
                            "durationMs" to t.durationMs.coerceIn(0L, 86_400_000L)
                        )
                    }
                    payload["pl_${pl.id}"] = mapOf(
                        "name" to pl.name.trim().ifBlank { "Playlist" }.take(100),
                        "description" to pl.description.trim().take(240),
                        "updatedAt" to pl.createdAt,
                        "tracks" to tracksMap
                    )
                }
                payload
            }.collect { payload ->
                if (!_state.value.isPaired || !_state.value.sharePlaylistsEnabled) return@collect
                delay(500L) // Light debounce for rapid edits
                runCatching {
                    val target = roomRef.child("sharedPlaylists").child(uid)
                    if (payload.isEmpty()) {
                        target.removeValue()
                    } else {
                        target.setValue(payload)
                    }
                }
            }
        }
    }

    private fun parsePartnerPlaylists(partnerNode: DataSnapshot): List<SharedPartnerPlaylist> {
        if (!partnerNode.exists()) return emptyList()
        val result = mutableListOf<SharedPartnerPlaylist>()
        for (plSnap in partnerNode.children) {
            val id = plSnap.key.orEmpty()
            val name = plSnap.child("name").getValue(String::class.java)?.trim().orEmpty()
            if (id.isBlank() || name.isBlank()) continue
            val desc = plSnap.child("description").getValue(String::class.java)?.trim().orEmpty()
            val updatedAt = plSnap.child("updatedAt").getValue(Long::class.java) ?: 0L
            val tracks = mutableListOf<Track>()
            val trackNodes = plSnap.child("tracks").children
                .sortedBy { it.key?.toIntOrNull() ?: Int.MAX_VALUE }
            for (tSnap in trackNodes) {
                val songId = tSnap.child("songId").getValue(String::class.java)?.trim().orEmpty()
                val title = tSnap.child("title").getValue(String::class.java)?.trim().orEmpty()
                if (songId.isBlank() || title.isBlank()) continue
                tracks.add(
                    Track(
                        id = "yt_$songId",
                        title = title,
                        artist = tSnap.child("artist").getValue(String::class.java)?.trim().orEmpty().ifBlank { "Unknown Artist" },
                        artworkUrl = tSnap.child("artworkUrl").getValue(String::class.java)?.trim().orEmpty(),
                        pipedVideoId = songId,
                        durationMs = tSnap.child("durationMs").getValue(Long::class.java) ?: 0L,
                        source = TrackSource.MUSIC_CATALOG
                    )
                )
            }
            if (tracks.isNotEmpty()) {
                result.add(
                    SharedPartnerPlaylist(
                        id = id,
                        name = name,
                        description = desc,
                        tracks = tracks,
                        updatedAt = updatedAt
                    )
                )
            }
        }
        return result.sortedByDescending { it.updatedAt }
    }

    private fun parseRemotePlayback(snapshot: DataSnapshot): RemotePlaybackState? {
        val songId = snapshot.child("songId").getValue(String::class.java)?.trim().orEmpty()
        if (songId.isBlank()) return null
        return RemotePlaybackState(
            songId = songId,
            title = snapshot.child("title").getValue(String::class.java).orEmpty(),
            artist = snapshot.child("artist").getValue(String::class.java).orEmpty(),
            artworkUrl = snapshot.child("artworkUrl").getValue(String::class.java).orEmpty(),
            durationMs = snapshot.child("durationMs").getValue(Long::class.java) ?: 0L,
            isPlaying = snapshot.child("isPlaying").getValue(Boolean::class.java) ?: false,
            positionMs = snapshot.child("positionMs").getValue(Long::class.java) ?: 0L,
            updatedAt = snapshot.child("updatedAt").getValue(Long::class.java) ?: 0L,
            updatedBy = snapshot.child("updatedBy").getValue(String::class.java).orEmpty(),
            revision = snapshot.child("revision").getValue(Long::class.java) ?: 0L
        )
    }

    private fun generateRoomKey(): String {
        val sb = StringBuilder(KEY_LENGTH)
        repeat(KEY_LENGTH) {
            sb.append(KEY_ALPHABET[rng.nextInt(KEY_ALPHABET.length)])
        }
        return sb.toString()
    }

    private suspend fun signInAnonymously(auth: FirebaseAuth): String? =
        suspendCancellableCoroutine { cont ->
            auth.signInAnonymously()
                .addOnSuccessListener { result ->
                    if (cont.isActive) cont.resume(result.user?.uid)
                }
                .addOnFailureListener { err ->
                    Log.w(TAG, "Anonymous sign-in failed", err)
                    if (cont.isActive) cont.resume(null)
                }
        }

    private suspend fun readOnce(ref: DatabaseReference): DataSnapshot? =
        suspendCancellableCoroutine { cont ->
            ref.get()
                .addOnSuccessListener { snap ->
                    if (cont.isActive) cont.resume(snap)
                }
                .addOnFailureListener { err ->
                    Log.w(TAG, "RTDB read failed: ${err.message}")
                    if (cont.isActive) cont.resume(null)
                }
        }

    private suspend fun removeOnce(ref: DatabaseReference): Boolean =
        suspendCancellableCoroutine { cont ->
            ref.removeValue()
                .addOnSuccessListener { if (cont.isActive) cont.resume(true) }
                .addOnFailureListener { if (cont.isActive) cont.resume(false) }
        }

    private suspend fun tryCreateRoomMetaTransaction(
        db: FirebaseDatabase,
        roomKey: String,
        ownerUid: String,
        expiresAtMs: Long
    ): Boolean = suspendCancellableCoroutine { cont ->
        val metaRef = db.reference.child("rooms").child(roomKey).child("meta")
        metaRef.runTransaction(object : Transaction.Handler {
            override fun doTransaction(currentData: MutableData): Transaction.Result {
                if (currentData.value != null) {
                    return Transaction.abort()
                }
                currentData.value = mapOf(
                    "ownerUid" to ownerUid,
                    "guestUid" to "",
                    "createdAt" to ServerValue.TIMESTAMP,
                    "expiresAt" to expiresAtMs
                )
                return Transaction.success(currentData)
            }

            override fun onComplete(
                error: DatabaseError?,
                committed: Boolean,
                currentData: DataSnapshot?
            ) {
                if (cont.isActive) cont.resume(error == null && committed)
            }
        }, false)
    }

    private suspend fun tryClaimGuestTransaction(
        db: FirebaseDatabase,
        roomKey: String,
        guestUid: String
    ): Boolean = suspendCancellableCoroutine { cont ->
        val guestRef = db.reference.child("rooms").child(roomKey).child("meta").child("guestUid")
        guestRef.runTransaction(object : Transaction.Handler {
            override fun doTransaction(currentData: MutableData): Transaction.Result {
                val existing = currentData.getValue(String::class.java).orEmpty()
                if (existing.isNotBlank() && existing != guestUid) {
                    return Transaction.abort()
                }
                currentData.value = guestUid
                return Transaction.success(currentData)
            }

            override fun onComplete(
                error: DatabaseError?,
                committed: Boolean,
                currentData: DataSnapshot?
            ) {
                if (cont.isActive) cont.resume(error == null && committed)
            }
        }, false)
    }

    companion object {
        private const val TAG = "ListenTogether"
        private const val KEY_LENGTH = 8
        private const val KEY_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789" // No 0/O, 1/I
        private const val DRIFT_CHECK_INTERVAL_MS = 4_000L
        private const val DRIFT_THRESHOLD_MS = 1_500L
        private const val MAX_SHARED_PLAYLISTS = 20
        private const val MAX_TRACKS_PER_SHARED_PLAYLIST = 100

        @Volatile
        private var instance: ListenTogetherManager? = null

        fun getInstance(context: Context): ListenTogetherManager {
            return instance ?: synchronized(this) {
                instance ?: ListenTogetherManager(context.applicationContext).also { instance = it }
            }
        }

        fun normalizeRoomKey(raw: String): String =
            raw.uppercase().filter { it in KEY_ALPHABET }

        fun formatRemaining(remainingMs: Long): String {
            val totalSec = (remainingMs / 1_000L).coerceAtLeast(0L)
            val days = totalSec / 86_400L
            val hours = (totalSec % 86_400L) / 3_600L
            val mins = (totalSec % 3_600L) / 60L
            val secs = totalSec % 60L
            return when {
                days > 0L -> "${days}d ${hours}h left"
                hours > 0L -> "${hours}h ${mins}m left"
                mins > 0L -> "${mins}m ${secs}s left"
                else -> "${secs}s left"
            }
        }
    }
}
