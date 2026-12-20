package com.example.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFocusStateMachineTest {

    @Test
    fun `transient focus loss pauses and auto-resumes when focus returns within window`() {
        val sm = AudioFocusStateMachine(AudioFocusState.Playing)
        val policy = AudioFocusPolicy(autoResumeWindowMs = 600_000L, resumeAfterCalls = true)

        val t1 = sm.onEvent(AudioFocusEvent.FocusLostTransient(nowMs = 1_000L), policy)
        assertEquals(AudioFocusAction.PAUSE_FOR_FOCUS_OR_NOISY, t1.action)
        assertTrue(t1.newState is AudioFocusState.PausedByFocusLossTransient)

        val t2 = sm.onEvent(AudioFocusEvent.FocusGained(nowMs = 120_000L), policy)
        assertEquals(AudioFocusAction.PLAY_OR_RESUME, t2.action)
        assertEquals(AudioFocusState.Playing, t2.newState)
    }

    @Test
    fun `transient focus loss exceeding timeout does not auto-resume`() {
        val sm = AudioFocusStateMachine(AudioFocusState.Playing)
        val policy = AudioFocusPolicy(autoResumeWindowMs = 600_000L, resumeAfterCalls = true)

        sm.onEvent(AudioFocusEvent.FocusLostTransient(nowMs = 1_000L), policy)
        val t2 = sm.onEvent(AudioFocusEvent.FocusGained(nowMs = 700_000L), policy)
        assertEquals(AudioFocusAction.RESTORE_VOLUME, t2.action)
        assertEquals(AudioFocusState.PausedByUser, t2.newState)
    }

    @Test
    fun `call arriving while already paused does not auto-resume afterwards`() {
        val sm = AudioFocusStateMachine(AudioFocusState.PausedByUser)
        val policy = AudioFocusPolicy(resumeAfterCalls = true)

        val t1 = sm.onEvent(AudioFocusEvent.CallStarted(nowMs = 1_000L), policy)
        assertEquals(AudioFocusAction.NONE, t1.action)

        val t2 = sm.onEvent(AudioFocusEvent.CallEnded(nowMs = 20_000L), policy)
        assertEquals(AudioFocusAction.RESTORE_VOLUME, t2.action)
        assertEquals(AudioFocusState.PausedByUser, t2.newState)
    }

    @Test
    fun `manual pause during transient loss cancels auto-resume`() {
        val sm = AudioFocusStateMachine(AudioFocusState.Playing)
        val policy = AudioFocusPolicy(resumeAfterCalls = true)

        sm.onEvent(AudioFocusEvent.FocusLostTransient(nowMs = 1_000L), policy)
        val manual = sm.onEvent(AudioFocusEvent.UserPause(nowMs = 2_000L), policy)
        assertEquals(AudioFocusState.PausedByUser, manual.newState)

        val gain = sm.onEvent(AudioFocusEvent.FocusGained(nowMs = 5_000L), policy)
        assertEquals(AudioFocusAction.RESTORE_VOLUME, gain.action)
        assertEquals(AudioFocusState.PausedByUser, gain.newState)
    }

    @Test
    fun `ducking lowers volume without pausing and restores smoothly on focus gain`() {
        val sm = AudioFocusStateMachine(AudioFocusState.Playing)
        val duckOn = AudioFocusPolicy(duckOnNotifications = true)

        val t1 = sm.onEvent(AudioFocusEvent.FocusLostCanDuck(nowMs = 1_000L), duckOn)
        assertEquals(AudioFocusAction.DUCK_VOLUME, t1.action)
        assertEquals(AudioFocusState.Ducked, t1.newState)

        val t2 = sm.onEvent(AudioFocusEvent.FocusGained(nowMs = 4_000L), duckOn)
        assertEquals(AudioFocusAction.RESTORE_VOLUME, t2.action)
        assertEquals(AudioFocusState.Playing, t2.newState)

        // When ducking disabled, ignore LOSS_TRANSIENT_CAN_DUCK
        val duckOff = AudioFocusPolicy(duckOnNotifications = false)
        val t3 = sm.onEvent(AudioFocusEvent.FocusLostCanDuck(nowMs = 6_000L), duckOff)
        assertEquals(AudioFocusAction.NONE, t3.action)
        assertEquals(AudioFocusState.Playing, t3.newState)
    }

    @Test
    fun `permanent focus loss pauses and never auto-resumes`() {
        val sm = AudioFocusStateMachine(AudioFocusState.Playing)
        val policy = AudioFocusPolicy(pauseOnOtherAppAudio = true)

        val t1 = sm.onEvent(AudioFocusEvent.FocusLostPermanent(nowMs = 1_000L), policy)
        assertEquals(AudioFocusAction.PAUSE_FOR_FOCUS_OR_NOISY, t1.action)
        assertEquals(AudioFocusState.PausedByFocusLossPermanent, t1.newState)

        val t2 = sm.onEvent(AudioFocusEvent.FocusGained(nowMs = 5_000L), policy)
        assertEquals(AudioFocusAction.RESTORE_VOLUME, t2.action)
        assertEquals(AudioFocusState.PausedByFocusLossPermanent, t2.newState)
    }

    @Test
    fun `sleep timer clears all auto-resume flags`() {
        val sm = AudioFocusStateMachine(AudioFocusState.Playing)
        val policy = AudioFocusPolicy(resumeAfterCalls = true, resumeOnBluetoothConnect = true)

        sm.onEvent(AudioFocusEvent.FocusLostTransient(nowMs = 1_000L), policy)
        val sleep = sm.onEvent(AudioFocusEvent.SleepTimerFired(nowMs = 2_000L), policy)
        assertEquals(AudioFocusAction.PAUSE_FOR_USER, sleep.action)
        assertEquals(AudioFocusState.PausedByUser, sleep.newState)

        val gain = sm.onEvent(AudioFocusEvent.FocusGained(nowMs = 3_000L), policy)
        assertEquals(AudioFocusAction.RESTORE_VOLUME, gain.action)
        assertEquals(AudioFocusState.PausedByUser, gain.newState)
    }

    @Test
    fun `bluetooth reconnect auto-resume enforces same-device, window, active-call, and never-speaker guards`() {
        val sm = AudioFocusStateMachine(AudioFocusState.Playing)
        val policy = AudioFocusPolicy(
            pauseOnHeadphonesDisconnect = true,
            resumeOnBluetoothConnect = true,
            bluetoothSameDeviceOnly = true,
            autoResumeWindowMs = 600_000L
        )

        // Disconnect BT headset AA:BB -> PausedByNoisy
        val noisy = sm.onEvent(
            AudioFocusEvent.BecomingNoisy(1_000L, OutputDeviceType.BLUETOOTH, "AA:BB"),
            policy
        )
        assertEquals(AudioFocusAction.PAUSE_FOR_FOCUS_OR_NOISY, noisy.action)

        // Phone speaker connect must NEVER auto-resume
        val speaker = sm.onEvent(
            AudioFocusEvent.DeviceConnected(2_000L, OutputDeviceType.SPEAKER, "speaker"),
            policy
        )
        assertEquals(AudioFocusAction.NONE, speaker.action)

        // Different BT device CC:DD rejected when sameDeviceOnly = true
        val otherBt = sm.onEvent(
            AudioFocusEvent.DeviceConnected(3_000L, OutputDeviceType.BLUETOOTH, "CC:DD"),
            policy
        )
        assertEquals(AudioFocusAction.NONE, otherBt.action)

        // Same BT device during an active call -> rejected
        val inCall = sm.onEvent(
            AudioFocusEvent.DeviceConnected(4_000L, OutputDeviceType.BLUETOOTH, "AA:BB", isCallActive = true),
            policy
        )
        assertEquals(AudioFocusAction.NONE, inCall.action)

        // Same BT device within window & no active call -> auto-resumes!
        val ok = sm.onEvent(
            AudioFocusEvent.DeviceConnected(5_000L, OutputDeviceType.BLUETOOTH, "AA:BB", isCallActive = false),
            policy
        )
        assertEquals(AudioFocusAction.PLAY_OR_RESUME, ok.action)
        assertEquals(AudioFocusState.Playing, ok.newState)
    }

    @Test
    fun `earbud pullout deduplicates pause key plus becoming noisy burst`() {
        val sm = AudioFocusStateMachine(AudioFocusState.Playing)
        val policy = AudioFocusPolicy(
            pauseOnHeadphonesDisconnect = true,
            resumeOnBluetoothConnect = true,
            noisyDedupWindowMs = 450L
        )

        // Earbud sends PAUSE key at t=1000ms, then BECOMING_NOISY arrives 150ms later
        val p1 = sm.onEvent(AudioFocusEvent.UserPause(1_000L), policy)
        assertEquals(AudioFocusAction.PAUSE_FOR_USER, p1.action)

        val p2 = sm.onEvent(
            AudioFocusEvent.BecomingNoisy(1_150L, OutputDeviceType.BLUETOOTH, "buds_1"),
            policy
        )
        assertEquals(AudioFocusAction.NONE, p2.action) // Not double-paused
        assertTrue(p2.newState is AudioFocusState.PausedByNoisy)
    }
}
