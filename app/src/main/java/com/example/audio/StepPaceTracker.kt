package com.example.audio

import kotlin.math.abs

/**
 * Snapshot emitted by [StepPaceTracker] on each step or periodic tick.
 */
data class StepPaceSnapshot(
    val rawStepsPerMin: Float = 0f,
    val smoothedStepsPerMin: Float = 0f,
    val targetPaceSpm: Float? = null,
    val isWalking: Boolean = false,
    val targetChanged: Boolean = false
)

/**
 * Pure-Kotlin walking/running pace tracker with rolling window, EMA smoothing, and hysteresis:
 * - Calculates steps per minute over a rolling 15-second window and smooths it with EMA.
 * - Changes [StepPaceSnapshot.targetPaceSpm] only when the smoothed pace differs from the
 *   current target by more than [hysteresisDeltaSpm] (8) for at least [hysteresisHoldMs] (20s).
 * - When the user stops walking (no step for [stopTimeoutMs]), marks `isWalking = false`
 *   without cutting playback or resetting the queue.
 */
class StepPaceTracker(
    private val windowMs: Long = DEFAULT_WINDOW_MS,
    private val smoothingAlpha: Float = DEFAULT_SMOOTHING_ALPHA,
    private val hysteresisDeltaSpm: Float = DEFAULT_HYSTERESIS_DELTA_SPM,
    private val hysteresisHoldMs: Long = DEFAULT_HYSTERESIS_HOLD_MS,
    private val stopTimeoutMs: Long = DEFAULT_STOP_TIMEOUT_MS,
    private val minStepsForReading: Int = DEFAULT_MIN_STEPS_FOR_READING,
    private val initialLockDelayMs: Long = DEFAULT_INITIAL_LOCK_DELAY_MS
) {
    private val stepTimestamps = ArrayDeque<Long>()

    private var smoothedSpm: Float = 0f
    private var hasSmoothed: Boolean = false
    private var targetPaceSpm: Float? = null

    private var walkStartedAtMs: Long? = null
    private var divergenceStartedAtMs: Long? = null
    private var lastStepMs: Long? = null

    fun reset() {
        stepTimestamps.clear()
        smoothedSpm = 0f
        hasSmoothed = false
        targetPaceSpm = null
        walkStartedAtMs = null
        divergenceStartedAtMs = null
        lastStepMs = null
    }

    fun onStep(timestampMs: Long): StepPaceSnapshot {
        // Guard against out-of-order sensor timestamps or duplicate bounce (< 150ms = > 400 spm)
        val prev = lastStepMs
        if (prev != null && timestampMs - prev < MIN_STEP_INTERVAL_MS) {
            return evaluateAt(timestampMs)
        }
        stepTimestamps.addLast(timestampMs)
        lastStepMs = timestampMs
        if (walkStartedAtMs == null) {
            walkStartedAtMs = timestampMs
        }
        return evaluateAt(timestampMs)
    }

    fun onTick(nowMs: Long): StepPaceSnapshot = evaluateAt(nowMs)

    private fun evaluateAt(nowMs: Long): StepPaceSnapshot {
        // Evict timestamps outside the rolling 15-second window
        val cutoff = nowMs - windowMs
        while (stepTimestamps.isNotEmpty() && stepTimestamps.first() < cutoff) {
            stepTimestamps.removeFirst()
        }

        val last = lastStepMs
        val isStopped = last == null || (nowMs - last) >= stopTimeoutMs

        if (isStopped || stepTimestamps.size < minStepsForReading) {
            if (isStopped) {
                smoothedSpm = 0f
                hasSmoothed = false
                walkStartedAtMs = null
                divergenceStartedAtMs = null
            }
            return StepPaceSnapshot(
                rawStepsPerMin = 0f,
                smoothedStepsPerMin = if (isStopped) 0f else smoothedSpm,
                targetPaceSpm = targetPaceSpm,
                isWalking = false,
                targetChanged = false
            )
        }

        // Compute cadence over the active span within the 15s rolling window.
        // Using span = max(first-to-last, minSpan) gives fast convergence during the first 15s
        // and exact steps / 15s once the window fills.
        val count = stepTimestamps.size
        val firstTs = stepTimestamps.first()
        val lastTs = stepTimestamps.last()
        val spanMs = (lastTs - firstTs).coerceAtLeast(1_000L)
        val rawSpm = if (nowMs - firstTs >= windowMs - 1_500L) {
            // Window is full: count steps in window / window duration
            (count.toFloat() / (windowMs / 60_000f))
        } else {
            // Ramp-up during initial < 15s: use inter-step intervals `(count - 1) / span`
            ((count - 1).toFloat() / (spanMs / 60_000f))
        }.coerceIn(MIN_VALID_SPM, MAX_VALID_SPM)

        smoothedSpm = if (!hasSmoothed) {
            hasSmoothed = true
            rawSpm
        } else {
            smoothingAlpha * rawSpm + (1f - smoothingAlpha) * smoothedSpm
        }

        var targetChanged = false
        val currentTarget = targetPaceSpm
        if (currentTarget == null) {
            // Acquire initial target once the user has been walking steadily for initialLockDelayMs
            val started = walkStartedAtMs ?: firstTs
            if (nowMs - started >= initialLockDelayMs) {
                targetPaceSpm = smoothedSpm
                divergenceStartedAtMs = null
                targetChanged = true
            }
        } else {
            val delta = abs(smoothedSpm - currentTarget)
            if (delta > hysteresisDeltaSpm) {
                val divStart = divergenceStartedAtMs
                if (divStart == null) {
                    divergenceStartedAtMs = nowMs
                } else if (nowMs - divStart >= hysteresisHoldMs) {
                    targetPaceSpm = smoothedSpm
                    divergenceStartedAtMs = null
                    targetChanged = true
                }
            } else {
                // Pace returned within +/- 8 spm of target: reset hold timer
                divergenceStartedAtMs = null
            }
        }

        return StepPaceSnapshot(
            rawStepsPerMin = rawSpm,
            smoothedStepsPerMin = smoothedSpm,
            targetPaceSpm = targetPaceSpm,
            isWalking = true,
            targetChanged = targetChanged
        )
    }

    companion object {
        const val DEFAULT_WINDOW_MS = 15_000L
        const val DEFAULT_SMOOTHING_ALPHA = 0.28f
        const val DEFAULT_HYSTERESIS_DELTA_SPM = 8f
        const val DEFAULT_HYSTERESIS_HOLD_MS = 20_000L
        const val DEFAULT_STOP_TIMEOUT_MS = 5_000L
        const val DEFAULT_MIN_STEPS_FOR_READING = 4
        const val DEFAULT_INITIAL_LOCK_DELAY_MS = 4_000L

        private const val MIN_STEP_INTERVAL_MS = 150L
        private const val MIN_VALID_SPM = 40f
        private const val MAX_VALID_SPM = 240f
    }
}
