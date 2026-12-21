package com.example.audio

/**
 * Shared constants and pure decision logic for **Smart Sleep**.
 *
 * Uses elapsed-realtime milliseconds so wall-clock changes never affect the countdown.
 */
object SmartSleepRules {
    const val MIN_MINUTES = 10
    const val MAX_MINUTES = 100
    const val STEP_MINUTES = 5
    const val DEFAULT_MINUTES = 30
    const val DEBUG_ONE_MINUTE = 1

    /** Snaps any raw slider value into `10, 15, 20, ..., 100`. */
    fun snapMinutes(raw: Float): Int {
        val clamped = raw.coerceIn(MIN_MINUTES.toFloat(), MAX_MINUTES.toFloat())
        val steps = kotlin.math.round((clamped - MIN_MINUTES) / STEP_MINUTES.toFloat()).toInt()
        return (MIN_MINUTES + steps * STEP_MINUTES).coerceIn(MIN_MINUTES, MAX_MINUTES)
    }

    /** Returns `true` if [minute] is a major 10-minute tick mark (`10, 20, ..., 100`). */
    fun isMajorTick(minute: Int): Boolean = minute % 10 == 0

    /** Formats remaining countdown seconds as `mm:ss`. */
    fun formatRemaining(remainingSec: Int): String {
        val safe = remainingSec.coerceAtLeast(0)
        val m = safe / 60
        val s = safe % 60
        return String.format("%02d:%02d", m, s)
    }

    /**
     * Returns `true` when an upcoming transition (crossfade, gapless preload, or next-track
     * fade-in) must NOT start because Smart Sleep is already finishing the last song or the
     * timer would expire during [transitionDurationMs].
     */
    fun shouldBlockTransition(
        timerActive: Boolean,
        finishingLastSong: Boolean,
        remainingMs: Long,
        transitionDurationMs: Long
    ): Boolean {
        if (!timerActive) return false
        if (finishingLastSong) return true
        return remainingMs <= transitionDurationMs.coerceAtLeast(0L)
    }
}
