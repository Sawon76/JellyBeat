package com.example.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import com.example.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Immutable
data class StepSyncUiState(
    val isSensorAvailable: Boolean = false,
    val isEnabled: Boolean = false,
    val isWalking: Boolean = false,
    val currentStepsPerMin: Int? = null,
    val targetStepsPerMin: Int? = null,
    val currentSongBpm: Int? = null,
    val isAnalyzingCurrentSong: Boolean = false,
    val speedNudgeEnabled: Boolean = false,
    val appliedSpeedRatio: Float = 1.0f,
    val selectedPlaylistId: Long? = null,
    val selectedPlaylistName: String? = null,
    val statusMessage: String? = null
)

/**
 * Coordinates Step Sync inside [ShadeAudioEngine]:
 * - Registers [Sensor.TYPE_STEP_DETECTOR] **only** while Step Sync is enabled.
 * - Tracks cadence with [StepPaceTracker] (15s rolling window, EMA smoothing, >8 spm for >=20s hysteresis).
 * - Analyzes current + next ~5 candidate songs on-device via [TempoAnalyzerService] (2,000-entry LRU cache).
 * - Reorders **only upcoming** queue songs (never cuts the active track) and optionally nudges
 *   playback speed up to ±4% with pitch unchanged.
 */
class StepSyncManager(
    context: Context,
    private val scope: CoroutineScope,
    private val onTargetPaceOrCandidatesUpdated: () -> Unit,
    private val onSpeedNudgeUpdated: (Float) -> Unit
) : SensorEventListener {

    private val appContext = context.applicationContext
    private val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val stepSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)

    private val paceTracker = StepPaceTracker()
    val tempoService = TempoAnalyzerService(appContext)

    private val _uiState = MutableStateFlow(
        StepSyncUiState(isSensorAvailable = stepSensor != null)
    )
    val uiState: StateFlow<StepSyncUiState> = _uiState.asStateFlow()

    private var sensorRegistered = false
    private var tickJob: Job? = null
    private var playlistCandidateTracks: List<Track> = emptyList()

    @Volatile
    private var currentTrackId: String? = null

    fun isSensorAvailable(): Boolean = stepSensor != null

    fun isEnabled(): Boolean = _uiState.value.isEnabled

    fun hasActivityPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.ACTIVITY_RECOGNITION
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun setSpeedNudgeEnabled(enabled: Boolean) {
        if (_uiState.value.speedNudgeEnabled == enabled) return
        _uiState.update { it.copy(speedNudgeEnabled = enabled) }
        recomputeSpeedNudge()
    }

    fun setPlaylistSource(playlistId: Long?, playlistName: String?, tracks: List<Track>) {
        playlistCandidateTracks = if (playlistId != null) tracks else emptyList()
        _uiState.update {
            it.copy(
                selectedPlaylistId = playlistId,
                selectedPlaylistName = playlistName
            )
        }
        if (_uiState.value.isEnabled) {
            onTargetPaceOrCandidatesUpdated()
        }
    }

    fun getPlaylistCandidates(): List<Track> = playlistCandidateTracks

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun reportPermissionDenied() {
        disableInternal(
            statusMessage = "Step Sync needs Physical Activity permission to read your walking pace."
        )
    }

    fun setEnabled(enabled: Boolean): Boolean {
        if (!enabled) {
            disableInternal(statusMessage = null)
            return false
        }
        if (stepSensor == null || sensorManager == null) {
            disableInternal(statusMessage = "Step sensor unavailable on this device.")
            return false
        }
        if (!hasActivityPermission()) {
            reportPermissionDenied()
            return false
        }

        paceTracker.reset()
        val registered = registerStepSensor()
        if (!registered) {
            disableInternal(statusMessage = "Could not start step sensor.")
            return false
        }

        val currentBpm = currentTrackId?.let { tempoService.getCachedBpm(it) }
        _uiState.update {
            it.copy(
                isEnabled = true,
                isWalking = false,
                currentStepsPerMin = null,
                targetStepsPerMin = null,
                currentSongBpm = currentBpm?.roundToInt(),
                isAnalyzingCurrentSong = currentTrackId != null && currentBpm == null,
                appliedSpeedRatio = 1.0f,
                statusMessage = null
            )
        }
        startTickLoop()
        onTargetPaceOrCandidatesUpdated()
        return true
    }

    private fun disableInternal(statusMessage: String?) {
        unregisterStepSensor()
        tickJob?.cancel()
        tickJob = null
        tempoService.cancelAllJobs()
        paceTracker.reset()
        _uiState.update {
            it.copy(
                isEnabled = false,
                isWalking = false,
                currentStepsPerMin = null,
                targetStepsPerMin = null,
                isAnalyzingCurrentSong = false,
                appliedSpeedRatio = 1.0f,
                statusMessage = statusMessage
            )
        }
        onSpeedNudgeUpdated(1.0f)
    }

    private fun registerStepSensor(): Boolean {
        if (sensorRegistered) return true
        val sm = sensorManager ?: return false
        val sensor = stepSensor ?: return false
        // Batching-friendly latency (1s) works reliably with screen off / phone in pocket
        val ok = runCatching {
            sm.registerListener(
                this,
                sensor,
                SensorManager.SENSOR_DELAY_NORMAL,
                SENSOR_MAX_REPORT_LATENCY_US
            )
        }.getOrDefault(false)
        sensorRegistered = ok
        return ok
    }

    private fun unregisterStepSensor() {
        if (!sensorRegistered) return
        runCatching { sensorManager?.unregisterListener(this) }
        sensorRegistered = false
    }

    private fun startTickLoop() {
        tickJob?.cancel()
        tickJob = scope.launch {
            while (isActive && _uiState.value.isEnabled) {
                delay(1_000L)
                val snap = paceTracker.onTick(SystemClock.elapsedRealtime())
                applyPaceSnapshot(snap)
            }
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || event.sensor.type != Sensor.TYPE_STEP_DETECTOR) return
        if (!_uiState.value.isEnabled) return
        // SensorEvent.timestamp is in nanoseconds since boot (elapsedRealtimeNanos)
        val stepMs = if (event.timestamp > 0L) {
            event.timestamp / 1_000_000L
        } else {
            SystemClock.elapsedRealtime()
        }
        scope.launch {
            if (!_uiState.value.isEnabled) return@launch
            val snap = paceTracker.onStep(stepMs)
            applyPaceSnapshot(snap)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun applyPaceSnapshot(snap: StepPaceSnapshot) {
        val prevWalking = _uiState.value.isWalking
        val prevTarget = _uiState.value.targetStepsPerMin
        val newTargetRounded = snap.targetPaceSpm?.roundToInt()
        val liveRounded = if (snap.isWalking && snap.smoothedStepsPerMin > 0f) {
            snap.smoothedStepsPerMin.roundToInt()
        } else {
            null
        }

        _uiState.update {
            it.copy(
                isWalking = snap.isWalking,
                currentStepsPerMin = liveRounded,
                targetStepsPerMin = newTargetRounded
            )
        }

        if (snap.targetChanged || prevTarget != newTargetRounded) {
            onTargetPaceOrCandidatesUpdated()
        }
        if (snap.targetChanged || prevWalking != snap.isWalking) {
            recomputeSpeedNudge()
        }
    }

    fun onCurrentTrackChanged(track: Track?) {
        currentTrackId = track?.id
        val cachedBpm = track?.id?.let { tempoService.getCachedBpm(it) }
        _uiState.update {
            it.copy(
                currentSongBpm = cachedBpm?.roundToInt(),
                isAnalyzingCurrentSong = it.isEnabled && track != null && cachedBpm == null
            )
        }
        if (_uiState.value.isEnabled) {
            recomputeSpeedNudge()
        }
    }

    fun onTrackBpmDiscovered(trackId: String, bpm: Float) {
        tempoService.recordBpm(trackId, bpm)
        if (trackId == currentTrackId) {
            _uiState.update {
                it.copy(
                    currentSongBpm = bpm.roundToInt(),
                    isAnalyzingCurrentSong = false
                )
            }
            if (_uiState.value.isEnabled) {
                recomputeSpeedNudge()
            }
        } else if (_uiState.value.isEnabled && _uiState.value.targetStepsPerMin != null) {
            onTargetPaceOrCandidatesUpdated()
        }
    }

    fun getCurrentTargetPace(): Float? = _uiState.value.targetStepsPerMin?.toFloat()

    private fun recomputeSpeedNudge() {
        val st = _uiState.value
        val ratio = if (!st.isEnabled || !st.speedNudgeEnabled || !st.isWalking) {
            1.0f
        } else {
            val songBpm = currentTrackId?.let { tempoService.getCachedBpm(it) }
            val target = st.targetStepsPerMin?.toFloat() ?: st.currentStepsPerMin?.toFloat()
            StepSyncTrackSelector.computeNudgedSpeed(
                baseSpeed = 1.0f,
                songBpm = songBpm,
                targetPaceSpm = target,
                isWalking = st.isWalking,
                nudgeEnabled = st.speedNudgeEnabled
            )
        }
        if (st.appliedSpeedRatio != ratio) {
            _uiState.update { it.copy(appliedSpeedRatio = ratio) }
        }
        onSpeedNudgeUpdated(ratio)
    }

    fun release() {
        unregisterStepSensor()
        tickJob?.cancel()
        tickJob = null
        tempoService.release()
    }

    companion object {
        private const val SENSOR_MAX_REPORT_LATENCY_US = 1_000_000 // 1s hardware batching
    }
}
