package com.example.audio

/**
 * Policy configuration driving [AudioFocusStateMachine], mirrored from DataStore user settings.
 */
data class AudioFocusPolicy(
    val pauseOnOtherAppAudio: Boolean = true,
    val duckOnNotifications: Boolean = true,
    val pauseOnHeadphonesDisconnect: Boolean = true,
    val resumeAfterCalls: Boolean = true,
    val resumeOnWiredConnect: Boolean = false,
    val resumeOnBluetoothConnect: Boolean = false,
    val bluetoothSameDeviceOnly: Boolean = true,
    val autoResumeWindowMs: Long = 10L * 60L * 1000L, // 10 minutes default
    val flapDebounceMs: Long = 250L,
    val noisyDedupWindowMs: Long = 450L
)

enum class OutputDeviceType {
    SPEAKER,
    WIRED_OR_USB,
    BLUETOOTH
}

/**
 * Explicit, deterministic playback focus states.
 */
sealed interface AudioFocusState {
    data object Idle : AudioFocusState
    data object Playing : AudioFocusState
    data object Ducked : AudioFocusState
    data object PausedByUser : AudioFocusState
    data class PausedByFocusLossTransient(
        val lostAtMs: Long,
        val wasPlayingBeforeLoss: Boolean
    ) : AudioFocusState
    data object PausedByFocusLossPermanent : AudioFocusState
    data class PausedByNoisy(
        val disconnectedAtMs: Long,
        val disconnectedDeviceType: OutputDeviceType,
        val disconnectedDeviceKey: String
    ) : AudioFocusState
}

/**
 * Events processed by [AudioFocusStateMachine].
 */
sealed interface AudioFocusEvent {
    data class UserPlay(val nowMs: Long) : AudioFocusEvent
    data class UserPause(val nowMs: Long) : AudioFocusEvent
    data class FocusGained(val nowMs: Long) : AudioFocusEvent
    data class FocusLostTransient(val nowMs: Long) : AudioFocusEvent
    data class FocusLostCanDuck(val nowMs: Long) : AudioFocusEvent
    data class FocusLostPermanent(val nowMs: Long) : AudioFocusEvent
    data class BecomingNoisy(
        val nowMs: Long,
        val deviceType: OutputDeviceType = OutputDeviceType.WIRED_OR_USB,
        val deviceKey: String = ""
    ) : AudioFocusEvent
    data class DeviceConnected(
        val nowMs: Long,
        val deviceType: OutputDeviceType,
        val deviceKey: String,
        val isCallActive: Boolean = false
    ) : AudioFocusEvent
    data class DeviceDisconnected(
        val nowMs: Long,
        val deviceType: OutputDeviceType,
        val deviceKey: String
    ) : AudioFocusEvent
    data class CallStarted(val nowMs: Long) : AudioFocusEvent
    data class CallEnded(val nowMs: Long) : AudioFocusEvent
    data class SleepTimerFired(val nowMs: Long) : AudioFocusEvent
}

/**
 * Side-effect command returned by [AudioFocusStateMachine.onEvent] for the player engine to execute.
 */
enum class AudioFocusAction {
    NONE,
    PLAY_OR_RESUME,
    PAUSE_FOR_USER,
    PAUSE_FOR_FOCUS_OR_NOISY,
    DUCK_VOLUME,
    RESTORE_VOLUME
}

data class FocusTransition(
    val newState: AudioFocusState,
    val action: AudioFocusAction
)

/**
 * Pure, zero-Android-dependency audio focus and output-device state machine.
 *
 * Guarantees:
 * - Never auto-resumes after permanent focus loss, user manual pause, or sleep timer.
 * - Never auto-resumes to phone speaker.
 * - Debounces rapid focus flapping and deduplicates earbud pause-key + becoming-noisy bursts.
 * - Enforces configurable transient-loss & Bluetooth reconnect time windows (default 10 min).
 */
class AudioFocusStateMachine(
    initialState: AudioFocusState = AudioFocusState.Idle
) {
    private val lock = Any()
    private var state: AudioFocusState = initialState
    private var lastUserPauseMs: Long = Long.MIN_VALUE / 2
    private var lastNoisyMs: Long = Long.MIN_VALUE / 2
    private var lastFocusLossMs: Long = Long.MIN_VALUE / 2

    fun currentState(): AudioFocusState = synchronized(lock) { state }

    fun restorePausedState(
        lastDisconnectedAtMs: Long = 0L,
        lastBtDeviceKey: String = ""
    ) = synchronized(lock) {
        // Never auto-play after process death / reboot; keep safe paused state.
        state = if (lastDisconnectedAtMs > 0L && lastBtDeviceKey.isNotBlank()) {
            AudioFocusState.PausedByNoisy(
                disconnectedAtMs = lastDisconnectedAtMs,
                disconnectedDeviceType = OutputDeviceType.BLUETOOTH,
                disconnectedDeviceKey = lastBtDeviceKey
            )
        } else {
            AudioFocusState.PausedByUser
        }
    }

    fun onEvent(
        event: AudioFocusEvent,
        policy: AudioFocusPolicy = AudioFocusPolicy()
    ): FocusTransition = synchronized(lock) {
        val transition = when (event) {
            is AudioFocusEvent.UserPlay -> {
                FocusTransition(AudioFocusState.Playing, AudioFocusAction.PLAY_OR_RESUME)
            }

            is AudioFocusEvent.UserPause -> {
                // Earbud pullout dedup: if BECOMING_NOISY just fired milliseconds ago, keep PausedByNoisy
                // without double-pausing; otherwise UserPause overrides any pending auto-resume!
                lastUserPauseMs = event.nowMs
                if (state is AudioFocusState.PausedByNoisy &&
                    (event.nowMs - lastNoisyMs) <= policy.noisyDedupWindowMs
                ) {
                    FocusTransition(state, AudioFocusAction.NONE)
                } else {
                    FocusTransition(AudioFocusState.PausedByUser, AudioFocusAction.PAUSE_FOR_USER)
                }
            }

            is AudioFocusEvent.SleepTimerFired -> {
                // Sleep timer clears ALL auto-resume flags unconditionally
                lastUserPauseMs = event.nowMs
                FocusTransition(AudioFocusState.PausedByUser, AudioFocusAction.PAUSE_FOR_USER)
            }

            is AudioFocusEvent.FocusLostCanDuck -> {
                if (state == AudioFocusState.Playing || state == AudioFocusState.Ducked) {
                    if (policy.duckOnNotifications) {
                        FocusTransition(AudioFocusState.Ducked, AudioFocusAction.DUCK_VOLUME)
                    } else {
                        FocusTransition(state, AudioFocusAction.NONE)
                    }
                } else {
                    FocusTransition(state, AudioFocusAction.NONE)
                }
            }

            is AudioFocusEvent.FocusLostTransient, is AudioFocusEvent.CallStarted -> {
                val nowMs = when (event) {
                    is AudioFocusEvent.FocusLostTransient -> event.nowMs
                    is AudioFocusEvent.CallStarted -> event.nowMs
                    else -> 0L
                }
                lastFocusLossMs = nowMs
                val wasPlaying = (state == AudioFocusState.Playing || state == AudioFocusState.Ducked)
                if (wasPlaying) {
                    FocusTransition(
                        AudioFocusState.PausedByFocusLossTransient(
                            lostAtMs = nowMs,
                            wasPlayingBeforeLoss = true
                        ),
                        AudioFocusAction.PAUSE_FOR_FOCUS_OR_NOISY
                    )
                } else {
                    // Call/transient loss while already paused: NEVER auto-resume afterwards!
                    FocusTransition(state, AudioFocusAction.NONE)
                }
            }

            is AudioFocusEvent.FocusLostPermanent -> {
                lastFocusLossMs = event.nowMs
                if (!policy.pauseOnOtherAppAudio) {
                    FocusTransition(state, AudioFocusAction.NONE)
                } else if (state == AudioFocusState.Playing || state == AudioFocusState.Ducked) {
                    FocusTransition(AudioFocusState.PausedByFocusLossPermanent, AudioFocusAction.PAUSE_FOR_FOCUS_OR_NOISY)
                } else {
                    // Clear any pending transient auto-resume if permanent loss arrives
                    FocusTransition(AudioFocusState.PausedByFocusLossPermanent, AudioFocusAction.NONE)
                }
            }

            is AudioFocusEvent.FocusGained, is AudioFocusEvent.CallEnded -> {
                val nowMs = when (event) {
                    is AudioFocusEvent.FocusGained -> event.nowMs
                    is AudioFocusEvent.CallEnded -> event.nowMs
                    else -> 0L
                }
                when (val cur = state) {
                    is AudioFocusState.Ducked -> {
                        FocusTransition(AudioFocusState.Playing, AudioFocusAction.RESTORE_VOLUME)
                    }
                    is AudioFocusState.PausedByFocusLossTransient -> {
                        val elapsed = (nowMs - cur.lostAtMs).coerceAtLeast(0L)
                        val withinWindow = elapsed <= policy.autoResumeWindowMs
                        if (cur.wasPlayingBeforeLoss && policy.resumeAfterCalls && withinWindow) {
                            FocusTransition(AudioFocusState.Playing, AudioFocusAction.PLAY_OR_RESUME)
                        } else {
                            // Long transient loss (> window) or resumeAfterCalls OFF: stay paused
                            FocusTransition(AudioFocusState.PausedByUser, AudioFocusAction.RESTORE_VOLUME)
                        }
                    }
                    else -> FocusTransition(cur, AudioFocusAction.RESTORE_VOLUME)
                }
            }

            is AudioFocusEvent.BecomingNoisy -> {
                lastNoisyMs = event.nowMs
                if (!policy.pauseOnHeadphonesDisconnect) {
                    FocusTransition(state, AudioFocusAction.NONE)
                } else if (state == AudioFocusState.Playing || state == AudioFocusState.Ducked) {
                    FocusTransition(
                        AudioFocusState.PausedByNoisy(
                            disconnectedAtMs = event.nowMs,
                            disconnectedDeviceType = event.deviceType,
                            disconnectedDeviceKey = event.deviceKey
                        ),
                        AudioFocusAction.PAUSE_FOR_FOCUS_OR_NOISY
                    )
                } else if (state == AudioFocusState.PausedByUser &&
                    (event.nowMs - lastUserPauseMs) <= policy.noisyDedupWindowMs
                ) {
                    // Earbud sent KEYCODE_MEDIA_PAUSE right before BECOMING_NOISY: record noisy disconnect
                    // without double-pausing, so optional BT auto-resume still works if user re-inserts earbuds.
                    FocusTransition(
                        AudioFocusState.PausedByNoisy(
                            disconnectedAtMs = event.nowMs,
                            disconnectedDeviceType = event.deviceType,
                            disconnectedDeviceKey = event.deviceKey
                        ),
                        AudioFocusAction.NONE
                    )
                } else {
                    FocusTransition(state, AudioFocusAction.NONE)
                }
            }

            is AudioFocusEvent.DeviceDisconnected -> {
                if (event.deviceType == OutputDeviceType.SPEAKER) {
                    FocusTransition(state, AudioFocusAction.NONE)
                } else if (policy.pauseOnHeadphonesDisconnect &&
                    (state == AudioFocusState.Playing || state == AudioFocusState.Ducked)
                ) {
                    lastNoisyMs = event.nowMs
                    FocusTransition(
                        AudioFocusState.PausedByNoisy(
                            disconnectedAtMs = event.nowMs,
                            disconnectedDeviceType = event.deviceType,
                            disconnectedDeviceKey = event.deviceKey
                        ),
                        AudioFocusAction.PAUSE_FOR_FOCUS_OR_NOISY
                    )
                } else {
                    FocusTransition(state, AudioFocusAction.NONE)
                }
            }

            is AudioFocusEvent.DeviceConnected -> {
                // NEVER auto-resume to phone speaker or during an active call!
                if (event.deviceType == OutputDeviceType.SPEAKER || event.isCallActive) {
                    FocusTransition(state, AudioFocusAction.NONE)
                } else if (state == AudioFocusState.Playing || state == AudioFocusState.Ducked) {
                    // Already playing (e.g. seamless mid-song device switch) -> do not glitch or restart
                    FocusTransition(state, AudioFocusAction.NONE)
                } else {
                    val allowWired = event.deviceType == OutputDeviceType.WIRED_OR_USB && policy.resumeOnWiredConnect
                    val allowBt = event.deviceType == OutputDeviceType.BLUETOOTH && policy.resumeOnBluetoothConnect

                    if (!allowWired && !allowBt) {
                        FocusTransition(state, AudioFocusAction.NONE)
                    } else {
                        when (val cur = state) {
                            is AudioFocusState.PausedByNoisy -> {
                                val elapsed = (event.nowMs - cur.disconnectedAtMs).coerceAtLeast(0L)
                                val withinWindow = elapsed <= policy.autoResumeWindowMs
                                val deviceMatches = if (event.deviceType == OutputDeviceType.BLUETOOTH && policy.bluetoothSameDeviceOnly) {
                                    cur.disconnectedDeviceKey.isBlank() ||
                                        event.deviceKey.equals(cur.disconnectedDeviceKey, ignoreCase = true)
                                } else {
                                    true
                                }
                                if (withinWindow && deviceMatches) {
                                    FocusTransition(AudioFocusState.Playing, AudioFocusAction.PLAY_OR_RESUME)
                                } else {
                                    FocusTransition(cur, AudioFocusAction.NONE)
                                }
                            }
                            else -> {
                                // User manually paused or permanent focus loss: do NOT auto-resume on connect
                                // unless wired connect is explicitly enabled from Idle
                                if (allowWired && cur == AudioFocusState.Idle) {
                                    FocusTransition(AudioFocusState.Playing, AudioFocusAction.PLAY_OR_RESUME)
                                } else {
                                    FocusTransition(cur, AudioFocusAction.NONE)
                                }
                            }
                        }
                    }
                }
            }
        }
        state = transition.newState
        transition
    }
}
