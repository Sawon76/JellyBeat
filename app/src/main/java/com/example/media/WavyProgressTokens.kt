package com.example.media

import kotlin.math.PI
import kotlin.math.sin

/**
 * Shared visual tokens & pure geometry math for the Material 3 wavy progress bar
 * used across Home Screen Widgets and in-app Compose surfaces.
 *
 * Tuned to match the reference notification player:
 * - Played wave: white, round caps, 2.5dp stroke, 2.5dp peak amplitude, 14dp wavelength
 * - Flow speed: 1 full wavelength every 1.5 s (phase shifts right smoothly)
 * - Vertical thumb: off-white rounded bar, 3.5dp wide × 15dp tall
 * - Unplayed track: flat thin line, 1.4dp stroke, white at 38% opacity
 * - Paused / stopped: played segment flattens to amplitude = 0 (straight line, same stroke)
 */
object WavyProgressTokens {
    const val PLAYED_STROKE_DP = 2.2f
    const val UNPLAYED_STROKE_DP = 1.4f
    const val WAVE_AMPLITUDE_DP = 1.45f
    const val WAVE_LENGTH_DP = 18.0f
    const val FLOW_PERIOD_MS = 3_000L

    const val THUMB_WIDTH_DP = 3.2f
    const val THUMB_HEIGHT_DP = 14.0f

    const val PLAYED_COLOR_ARGB = 0xFFFFFFFF.toInt()
    const val THUMB_COLOR_ARGB = 0xFFF5F5F7.toInt()
    const val UNPLAYED_COLOR_ARGB = 0x61FFFFFF // ~38% white

    // Pre-rendered phase frames covering 1 full wavelength (0 .. 2π)
    const val PHASE_FRAME_COUNT = 20
    // Gentle ~5.5 fps widget animation cadence while playing & screen on
    const val WIDGET_ANIM_FRAME_MS = 180L
    // Fallback cadence when reduced-motion or Power Saver is active (static wave, position only)
    const val WIDGET_STATIC_TICK_MS = 1_000L
}

data class WavePoint(val x: Float, val y: Float)

/**
 * Pure, zero-Android-dependency wave path sampler so Canvas (widget Bitmap) and Compose
 * share identical math and can be unit-tested deterministically.
 */
object WavyProgressMath {

    /**
     * Computes phase index `0 until PHASE_FRAME_COUNT` for a monotonic timestamp [nowMs].
     */
    fun phaseIndexForTime(nowMs: Long, isPlaying: Boolean, staticOnly: Boolean): Int {
        if (!isPlaying || staticOnly) return 0
        val cyclePos = ((nowMs % WavyProgressTokens.FLOW_PERIOD_MS).toFloat() / WavyProgressTokens.FLOW_PERIOD_MS.toFloat())
            .coerceIn(0f, 0.9999f)
        return (cyclePos * WavyProgressTokens.PHASE_FRAME_COUNT).toInt()
            .coerceIn(0, WavyProgressTokens.PHASE_FRAME_COUNT - 1)
    }

    /**
     * Converts a discrete [phaseIndex] into radians (flowing to the right as phase increases).
     */
    fun phaseRadiansForIndex(phaseIndex: Int): Double {
        val wrapped = ((phaseIndex % WavyProgressTokens.PHASE_FRAME_COUNT) + WavyProgressTokens.PHASE_FRAME_COUNT) %
            WavyProgressTokens.PHASE_FRAME_COUNT
        return (wrapped.toDouble() / WavyProgressTokens.PHASE_FRAME_COUNT.toDouble()) * 2.0 * PI
    }

    /**
     * Samples the played segment from [startX] to [endX] along [centerY]:
     * - Wavelength [wavelengthPx] is strictly constant regardless of progress length.
     * - Amplitude is 0 when [isPlaying] is false (flat straight line).
     * - Smoothly tapers the final ~6px before [endX] so the wave meets the vertical thumb cleanly
     *   with zero gap, zero overlap, and zero glitch even when the played segment is shorter than
     *   one wavelength.
     */
    fun samplePlayedWave(
        startX: Float,
        endX: Float,
        centerY: Float,
        amplitudePx: Float,
        wavelengthPx: Float,
        phaseRadians: Double,
        isPlaying: Boolean,
        stepPx: Float = 1.5f
    ): List<WavePoint> {
        val length = endX - startX
        if (length <= 0.5f) return emptyList()

        val effAmp = if (isPlaying) amplitudePx.coerceAtLeast(0f) else 0f
        val safeWavelength = wavelengthPx.coerceAtLeast(4f)
        val safeStep = stepPx.coerceIn(0.5f, 4f)

        if (effAmp == 0f) {
            return listOf(WavePoint(startX, centerY), WavePoint(endX, centerY))
        }

        // Taper smoothly over the last few pixels near the thumb (and proportionally on very short segments)
        val taperLen = minOf(safeWavelength * 0.45f, length * 0.45f).coerceAtLeast(1f)
        val out = ArrayList<WavePoint>((length / safeStep).toInt() + 2)

        var x = startX
        while (x < endX) {
            val distFromStart = x - startX
            val distFromEnd = endX - x
            val startTaper = (distFromStart / taperLen).coerceIn(0f, 1f)
            val endTaper = (distFromEnd / taperLen).coerceIn(0f, 1f)
            val envelope = minOf(startTaper, endTaper)
            // Subtract phaseRadians so crests visibly flow to the right as time advances
            val angle = ((distFromStart / safeWavelength) * 2.0 * PI) - phaseRadians
            val y = centerY + (effAmp * envelope * sin(angle).toFloat())
            out.add(WavePoint(x, y))
            x += safeStep
        }
        // Guarantee exact right-end alignment at the thumb center
        out.add(WavePoint(endX, centerY))
        return out
    }
}
