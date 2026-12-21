package com.example.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartSleepRulesTest {

    @Test
    fun snapMinutes_clampsAndSnapsEveryFiveMinutes() {
        assertEquals(10, SmartSleepRules.snapMinutes(0f))
        assertEquals(10, SmartSleepRules.snapMinutes(10f))
        assertEquals(10, SmartSleepRules.snapMinutes(12.4f))
        assertEquals(15, SmartSleepRules.snapMinutes(12.6f))
        assertEquals(30, SmartSleepRules.snapMinutes(30f))
        assertEquals(45, SmartSleepRules.snapMinutes(47f))
        assertEquals(100, SmartSleepRules.snapMinutes(100f))
        assertEquals(100, SmartSleepRules.snapMinutes(250f))
    }

    @Test
    fun majorTicks_everyTenMinutes() {
        assertTrue(SmartSleepRules.isMajorTick(10))
        assertTrue(SmartSleepRules.isMajorTick(20))
        assertTrue(SmartSleepRules.isMajorTick(100))
        assertFalse(SmartSleepRules.isMajorTick(15))
        assertFalse(SmartSleepRules.isMajorTick(25))
    }

    @Test
    fun shouldBlockTransition_blocksWhenFinishingOrExpiringDuringTransition() {
        // Inactive timer never blocks
        assertFalse(SmartSleepRules.shouldBlockTransition(timerActive = false, finishingLastSong = false, remainingMs = 0L, transitionDurationMs = 5_000L))
        // Already finishing last song always blocks
        assertTrue(SmartSleepRules.shouldBlockTransition(timerActive = true, finishingLastSong = true, remainingMs = 60_000L, transitionDurationMs = 1_000L))
        // Timer expires during crossfade window -> block
        assertTrue(SmartSleepRules.shouldBlockTransition(timerActive = true, finishingLastSong = false, remainingMs = 3_000L, transitionDurationMs = 5_000L))
        assertTrue(SmartSleepRules.shouldBlockTransition(timerActive = true, finishingLastSong = false, remainingMs = 5_000L, transitionDurationMs = 5_000L))
        // Enough time left after transition -> allow
        assertFalse(SmartSleepRules.shouldBlockTransition(timerActive = true, finishingLastSong = false, remainingMs = 10_000L, transitionDurationMs = 5_000L))
    }

    @Test
    fun formatRemaining_formatsMmSs() {
        assertEquals("00:00", SmartSleepRules.formatRemaining(0))
        assertEquals("00:05", SmartSleepRules.formatRemaining(5))
        assertEquals("01:00", SmartSleepRules.formatRemaining(60))
        assertEquals("45:30", SmartSleepRules.formatRemaining(45 * 60 + 30))
        assertEquals("00:00", SmartSleepRules.formatRemaining(-10))
    }
}
