package com.example.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Normalized RBJ biquad filter coefficients in double precision (a0 = 1.0).
 */
class BiquadCoefficients(
    var b0: Double = 1.0,
    var b1: Double = 0.0,
    var b2: Double = 0.0,
    var a1: Double = 0.0,
    var a2: Double = 0.0
) {
    fun setIdentity() {
        b0 = 1.0
        b1 = 0.0
        b2 = 0.0
        a1 = 0.0
        a2 = 0.0
    }

    fun copyFrom(other: BiquadCoefficients) {
        b0 = other.b0
        b1 = other.b1
        b2 = other.b2
        a1 = other.a1
        a2 = other.a2
    }
}

/**
 * Transposed Direct Form II biquad filter state in double precision.
 * Zero allocations on the audio thread.
 */
class BiquadState {
    var z1: Double = 0.0
    var z2: Double = 0.0

    fun reset() {
        z1 = 0.0
        z2 = 0.0
    }

    fun processSample(x: Double, c: BiquadCoefficients): Double {
        val y = c.b0 * x + z1
        z1 = c.b1 * x - c.a1 * y + z2
        z2 = c.b2 * x - c.a2 * y
        return y
    }
}

/**
 * RBJ Audio EQ Cookbook math, combined magnitude evaluation, and automatic preamp calculation.
 * Shared by both [EqualizerAudioProcessor] and the Equalizer frequency-response graph so the
 * visual curve matches the exact DSP transfer function.
 */
object ParametricEqDsp {
    const val MIN_EVAL_HZ = 20.0
    const val MAX_EVAL_HZ = 20_000.0
    const val PREAMP_EVAL_POINTS = 256
    const val NYQUIST_SKIP_RATIO = 0.45
    const val SUBSONIC_HPF_HZ = 25.0
    const val SUBSONIC_HPF_Q = 0.7071067811865476
    const val EXTRA_BASS_MAX_DB = 9.0
    const val EXTRA_BASS_PEAK_CAP_DB = 12.0

    val EXTRA_BASS_SPEC = EqBandSpec(
        label = "Extra Bass",
        type = EqBandType.LOW_SHELF,
        frequencyHz = 90.0,
        q = 0.707
    )

    data class ExtraBassResolution(
        val requestedDb: Double,
        val appliedDb: Double,
        val isLimited: Boolean,
        val subsonicActive: Boolean
    )

    /**
     * Computes 2nd-order Butterworth high-pass coefficients at 25 Hz to remove inaudible rumble
     * when Extra Bass is active.
     */
    fun computeSubsonicHighPass(
        sampleRate: Int,
        out: BiquadCoefficients = BiquadCoefficients()
    ): BiquadCoefficients {
        if (sampleRate <= 0 || SUBSONIC_HPF_HZ >= sampleRate * NYQUIST_SKIP_RATIO) {
            out.setIdentity()
            return out
        }
        val w0 = 2.0 * PI * SUBSONIC_HPF_HZ / sampleRate.toDouble()
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 / (2.0 * SUBSONIC_HPF_Q)

        val b0 = (1.0 + cosW0) * 0.5
        val b1 = -(1.0 + cosW0)
        val b2 = (1.0 + cosW0) * 0.5
        val a0 = 1.0 + alpha
        val a1 = -2.0 * cosW0
        val a2 = 1.0 - alpha

        val invA0 = 1.0 / a0
        out.b0 = b0 * invA0
        out.b1 = b1 * invA0
        out.b2 = b2 * invA0
        out.a1 = a1 * invA0
        out.a2 = a2 * invA0
        return out
    }

    /**
     * Resolves the safe Extra Bass gain in dB so Extra Bass never pushes the combined peak above
     * +12 dB (or above the EQ's own peak if EQ alone already exceeds +12 dB).
     */
    fun resolveExtraBass(
        gainsDb: DoubleArray,
        extraBassPercent: Int,
        sampleRate: Int,
        scratchEqCoeffs: Array<BiquadCoefficients>? = null,
        scratchSubsonic: BiquadCoefficients? = null,
        scratchExtraBass: BiquadCoefficients? = null
    ): ExtraBassResolution {
        val clampedPct = quantizeExtraBassPercent(extraBassPercent)
        if (clampedPct <= 0) {
            return ExtraBassResolution(0.0, 0.0, isLimited = false, subsonicActive = false)
        }
        val requestedDb = (clampedPct / 100.0) * EXTRA_BASS_MAX_DB
        val safeRate = sampleRate.coerceAtLeast(8_000)

        val eqCoeffs = scratchEqCoeffs ?: Array(EqPresets.BAND_COUNT) { BiquadCoefficients() }
        for (i in 0 until EqPresets.BAND_COUNT) {
            computeCoefficients(
                spec = EqPresets.BANDS[i],
                gainDb = if (i < gainsDb.size) gainsDb[i] else 0.0,
                sampleRate = safeRate,
                out = eqCoeffs[i]
            )
        }
        val subsonic = computeSubsonicHighPass(safeRate, scratchSubsonic ?: BiquadCoefficients())
        val extraCoeff = scratchExtraBass ?: BiquadCoefficients()

        val maxFreq = min(MAX_EVAL_HZ, safeRate * 0.49).coerceAtLeast(MIN_EVAL_HZ + 1.0)
        val logMin = ln(MIN_EVAL_HZ)
        val logSpan = ln(maxFreq) - logMin
        val invDenom = 1.0 / (PREAMP_EVAL_POINTS - 1).toDouble()

        // Measure EQ-only peak
        var eqOnlyPeak = 0.0
        for (i in 0 until PREAMP_EVAL_POINTS) {
            val freq = exp(logMin + (i * invDenom) * logSpan)
            val db = combinedMagnitudeDb(freq, safeRate, eqCoeffs)
            if (db > eqOnlyPeak) eqOnlyPeak = db
        }
        val allowedPeak = max(EXTRA_BASS_PEAK_CAP_DB, eqOnlyPeak)

        fun peakWithExtra(extraDb: Double): Double {
            computeCoefficients(EXTRA_BASS_SPEC, extraDb, safeRate, extraCoeff)
            var peak = Double.NEGATIVE_INFINITY
            for (i in 0 until PREAMP_EVAL_POINTS) {
                val freq = exp(logMin + (i * invDenom) * logSpan)
                val db = biquadMagnitudeDb(freq, safeRate, subsonic) +
                    biquadMagnitudeDb(freq, safeRate, extraCoeff) +
                    combinedMagnitudeDb(freq, safeRate, eqCoeffs)
                if (db > peak) peak = db
            }
            return peak
        }

        if (peakWithExtra(requestedDb) <= allowedPeak + 0.02) {
            return ExtraBassResolution(requestedDb, requestedDb, isLimited = false, subsonicActive = true)
        }

        // Binary search for the highest safe Extra Bass gain that respects allowedPeak
        var lo = 0.0
        var hi = requestedDb
        repeat(14) {
            val mid = (lo + hi) * 0.5
            if (peakWithExtra(mid) <= allowedPeak) {
                lo = mid
            } else {
                hi = mid
            }
        }
        val applied = lo.coerceAtLeast(0.0)
        return ExtraBassResolution(
            requestedDb = requestedDb,
            appliedDb = applied,
            isLimited = (requestedDb - applied) > 0.15,
            subsonicActive = true
        )
    }

    fun quantizeExtraBassPercent(percent: Int): Int {
        val clamped = percent.coerceIn(0, 100)
        return ((clamped + 2) / 5) * 5
    }

    /**
     * Computes RBJ biquad coefficients for [spec] at [gainDb] and [sampleRate] into [out].
     * Skips any band whose design frequency is at or above 45% of [sampleRate].
     */
    fun computeCoefficients(
        spec: EqBandSpec,
        gainDb: Double,
        sampleRate: Int,
        out: BiquadCoefficients = BiquadCoefficients()
    ): BiquadCoefficients {
        if (sampleRate <= 0 || spec.frequencyHz >= sampleRate * NYQUIST_SKIP_RATIO || abs(gainDb) < 1e-6) {
            out.setIdentity()
            return out
        }

        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * spec.frequencyHz / sampleRate.toDouble()
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 / (2.0 * spec.q)

        val b0: Double
        val b1: Double
        val b2: Double
        val a0: Double
        val a1: Double
        val a2: Double

        when (spec.type) {
            EqBandType.PEAKING -> {
                b0 = 1.0 + alpha * a
                b1 = -2.0 * cosW0
                b2 = 1.0 - alpha * a
                a0 = 1.0 + alpha / a
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha / a
            }

            EqBandType.LOW_SHELF -> {
                val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
                val aPlus1 = a + 1.0
                val aMinus1 = a - 1.0
                b0 = a * (aPlus1 - aMinus1 * cosW0 + twoSqrtAAlpha)
                b1 = 2.0 * a * (aMinus1 - aPlus1 * cosW0)
                b2 = a * (aPlus1 - aMinus1 * cosW0 - twoSqrtAAlpha)
                a0 = aPlus1 + aMinus1 * cosW0 + twoSqrtAAlpha
                a1 = -2.0 * (aMinus1 + aPlus1 * cosW0)
                a2 = aPlus1 + aMinus1 * cosW0 - twoSqrtAAlpha
            }

            EqBandType.HIGH_SHELF -> {
                val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
                val aPlus1 = a + 1.0
                val aMinus1 = a - 1.0
                b0 = a * (aPlus1 + aMinus1 * cosW0 + twoSqrtAAlpha)
                b1 = -2.0 * a * (aMinus1 + aPlus1 * cosW0)
                b2 = a * (aPlus1 + aMinus1 * cosW0 - twoSqrtAAlpha)
                a0 = aPlus1 - aMinus1 * cosW0 + twoSqrtAAlpha
                a1 = 2.0 * (aMinus1 - aPlus1 * cosW0)
                a2 = aPlus1 - aMinus1 * cosW0 - twoSqrtAAlpha
            }
        }

        if (abs(a0) < 1e-18 || !a0.isFinite()) {
            out.setIdentity()
            return out
        }

        val invA0 = 1.0 / a0
        out.b0 = b0 * invA0
        out.b1 = b1 * invA0
        out.b2 = b2 * invA0
        out.a1 = a1 * invA0
        out.a2 = a2 * invA0
        return out
    }

    /**
     * Exact magnitude response |H(e^{j*w})| in dB of a single normalized biquad at [freqHz].
     */
    fun biquadMagnitudeDb(freqHz: Double, sampleRate: Int, c: BiquadCoefficients): Double {
        val w = 2.0 * PI * freqHz / sampleRate.toDouble()
        val cosW = cos(w)
        val sinW = sin(w)
        val cos2W = 2.0 * cosW * cosW - 1.0
        val sin2W = 2.0 * sinW * cosW

        val numRe = c.b0 + c.b1 * cosW + c.b2 * cos2W
        val numIm = -(c.b1 * sinW + c.b2 * sin2W)
        val denRe = 1.0 + c.a1 * cosW + c.a2 * cos2W
        val denIm = -(c.a1 * sinW + c.a2 * sin2W)

        val numMagSq = numRe * numRe + numIm * numIm
        val denMagSq = (denRe * denRe + denIm * denIm).coerceAtLeast(1e-30)
        val ratio = (numMagSq / denMagSq).coerceAtLeast(1e-30)
        return 10.0 * log10(ratio)
    }

    /**
     * Evaluates the combined magnitude response (in dB) of all 5 bands in series at [freqHz].
     */
    fun combinedMagnitudeDb(
        freqHz: Double,
        sampleRate: Int,
        coeffs: Array<BiquadCoefficients>
    ): Double {
        var totalDb = 0.0
        for (i in coeffs.indices) {
            totalDb += biquadMagnitudeDb(freqHz, sampleRate, coeffs[i])
        }
        return totalDb
    }

    /**
     * Evaluates the combined filter response (including optional Subsonic HPF and Extra Bass shelf)
     * at [pointCount] log-spaced frequencies between 20 Hz and min(20 kHz, 0.49 * sampleRate).
     */
    fun evaluateResponseCurve(
        gainsDb: DoubleArray,
        sampleRate: Int = 48_000,
        pointCount: Int = PREAMP_EVAL_POINTS,
        extraBassPercent: Int = 0
    ): Array<Pair<Double, Double>> {
        val safeRate = sampleRate.coerceAtLeast(8_000)
        val coeffs = Array(EqPresets.BAND_COUNT) { i ->
            computeCoefficients(
                spec = EqPresets.BANDS[i],
                gainDb = gainsDb.getOrElse(i) { 0.0 },
                sampleRate = safeRate
            )
        }
        val extraRes = resolveExtraBass(gainsDb, extraBassPercent, safeRate)
        val subsonic = if (extraRes.subsonicActive) computeSubsonicHighPass(safeRate) else null
        val extraCoeff = if (extraRes.appliedDb > 1e-6) {
            computeCoefficients(EXTRA_BASS_SPEC, extraRes.appliedDb, safeRate)
        } else {
            null
        }
        val maxFreq = min(MAX_EVAL_HZ, safeRate * 0.49).coerceAtLeast(MIN_EVAL_HZ + 1.0)
        val logMin = ln(MIN_EVAL_HZ)
        val logMax = ln(maxFreq)
        val n = pointCount.coerceAtLeast(2)
        return Array(n) { idx ->
            val frac = idx.toDouble() / (n - 1).toDouble()
            val freq = exp(logMin + frac * (logMax - logMin))
            var db = combinedMagnitudeDb(freq, safeRate, coeffs)
            if (subsonic != null) db += biquadMagnitudeDb(freq, safeRate, subsonic)
            if (extraCoeff != null) db += biquadMagnitudeDb(freq, safeRate, extraCoeff)
            freq to db
        }
    }

    /**
     * Computes automatic preamp headroom in dB: `-max(0, highest point of the combined response curve)`
     * including optional Subsonic HPF and Extra Bass low-shelf.
     * Flat or cut-only curves always receive 0.0 dB.
     */
    fun computeAutoPreampDb(
        gainsDb: DoubleArray,
        sampleRate: Int,
        scratchCoeffs: Array<BiquadCoefficients>? = null,
        extraBassPercent: Int = 0,
        appliedExtraBassDbOverride: Double? = null,
        scratchSubsonic: BiquadCoefficients? = null,
        scratchExtraBass: BiquadCoefficients? = null
    ): Double {
        val safePct = quantizeExtraBassPercent(extraBassPercent)
        var anyPositive = safePct > 0 || (appliedExtraBassDbOverride != null && appliedExtraBassDbOverride > 1e-6)
        if (!anyPositive) {
            for (i in 0 until min(gainsDb.size, EqPresets.BAND_COUNT)) {
                if (gainsDb[i] > 1e-6) {
                    anyPositive = true
                    break
                }
            }
        }
        if (!anyPositive) return 0.0

        val safeRate = sampleRate.coerceAtLeast(8_000)
        val coeffs = scratchCoeffs ?: Array(EqPresets.BAND_COUNT) { BiquadCoefficients() }
        for (i in 0 until EqPresets.BAND_COUNT) {
            computeCoefficients(
                spec = EqPresets.BANDS[i],
                gainDb = if (i < gainsDb.size) gainsDb[i] else 0.0,
                sampleRate = safeRate,
                out = coeffs[i]
            )
        }
        val appliedExtra = appliedExtraBassDbOverride ?: if (safePct > 0) {
            resolveExtraBass(gainsDb, safePct, safeRate, coeffs, scratchSubsonic, scratchExtraBass).appliedDb
        } else {
            0.0
        }
        val subsonicActive = safePct > 0
        val subsonic = if (subsonicActive) {
            computeSubsonicHighPass(safeRate, scratchSubsonic ?: BiquadCoefficients())
        } else {
            null
        }
        val extraCoeff = if (appliedExtra > 1e-6) {
            computeCoefficients(EXTRA_BASS_SPEC, appliedExtra, safeRate, scratchExtraBass ?: BiquadCoefficients())
        } else {
            null
        }

        val maxFreq = min(MAX_EVAL_HZ, safeRate * 0.49).coerceAtLeast(MIN_EVAL_HZ + 1.0)
        val logMin = ln(MIN_EVAL_HZ)
        val logSpan = ln(maxFreq) - logMin
        val invDenom = 1.0 / (PREAMP_EVAL_POINTS - 1).toDouble()

        var maxDb = 0.0
        for (i in 0 until PREAMP_EVAL_POINTS) {
            val freq = exp(logMin + (i * invDenom) * logSpan)
            var db = combinedMagnitudeDb(freq, safeRate, coeffs)
            if (subsonic != null) db += biquadMagnitudeDb(freq, safeRate, subsonic)
            if (extraCoeff != null) db += biquadMagnitudeDb(freq, safeRate, extraCoeff)
            if (db > maxDb) maxDb = db
        }
        return if (maxDb > 0.0) -maxDb else 0.0
    }

    fun dbToLinear(db: Double): Double = 10.0.pow(db / 20.0)
}

/**
 * Transparent stereo-linked look-ahead peak safety limiter.
 *
 * - Ceiling: -1.0 dBFS (`0.8912509...`)
 * - Look-ahead: ~5 ms
 * - Release: ~120 ms
 * - Unity gain (1.0) whenever all peaks in the look-ahead window are below the ceiling.
 * - Zero makeup gain, zero compression, zero allocations on the audio thread.
 */
class LookAheadPeakLimiter(
    private val ceilingLinear: Double = CEILING_MINUS_1_DBFS,
    private val lookAheadMs: Double = 5.0,
    private val releaseMs: Double = 120.0
) {
    private var sampleRate: Int = 48_000
    private var channels: Int = 2
    var lookAheadFrames: Int = 240
        private set

    // Interleaved circular delay buffer (size = lookAheadFrames * channels)
    private var delayBuffer: DoubleArray = DoubleArray(240 * 2)
    private var peakBuffer: DoubleArray = DoubleArray(240)
    private var writePos: Int = 0
    private var bufferedFrames: Int = 0

    // Monotonic decreasing deque of indices for O(1) sliding-window max peak
    private var dequePos: IntArray = IntArray(256)
    private var dequeVal: DoubleArray = DoubleArray(256)
    private var dequeHead: Int = 0
    private var dequeTail: Int = 0
    private var frameCounter: Int = 0

    // Smoothed stereo-linked gain state
    private var currentGain: Double = 1.0
    private var releaseCoeff: Double = 0.9998

    fun configure(sampleRate: Int, channels: Int) {
        this.sampleRate = sampleRate.coerceAtLeast(8_000)
        this.channels = channels.coerceIn(1, 2)
        lookAheadFrames = (this.sampleRate * (lookAheadMs / 1000.0)).roundToInt().coerceIn(1, 2048)

        val bufSize = lookAheadFrames * this.channels
        if (delayBuffer.size < bufSize) {
            delayBuffer = DoubleArray(bufSize)
        }
        if (peakBuffer.size < lookAheadFrames) {
            peakBuffer = DoubleArray(lookAheadFrames)
        }
        val dqCap = (lookAheadFrames + 4).coerceAtLeast(16)
        if (dequePos.size < dqCap) {
            dequePos = IntArray(dqCap)
            dequeVal = DoubleArray(dqCap)
        }
        releaseCoeff = exp(-1.0 / (this.sampleRate * (releaseMs / 1000.0)))
        reset()
    }

    fun reset() {
        delayBuffer.fill(0.0)
        peakBuffer.fill(0.0)
        writePos = 0
        bufferedFrames = 0
        dequeHead = 0
        dequeTail = 0
        frameCounter = 0
        currentGain = 1.0
    }

    /**
     * Pushes one stereo/mono frame into the look-ahead buffer.
     * Returns `true` and writes the delayed, peak-limited output frame into [outFrame] once the
     * look-ahead buffer is full; returns `false` while priming the initial [lookAheadFrames].
     */
    fun processFrame(inL: Double, inR: Double, outFrame: DoubleArray): Boolean {
        val safeL = if (inL.isFinite()) inL else 0.0
        val safeR = if (inR.isFinite()) inR else 0.0
        val inPeak = if (channels == 1) abs(safeL) else max(abs(safeL), abs(safeR))

        val hasOutput = bufferedFrames >= lookAheadFrames
        val outL: Double
        val outR: Double
        if (hasOutput) {
            val base = writePos * channels
            outL = delayBuffer[base]
            outR = if (channels == 2) delayBuffer[base + 1] else outL
        } else {
            outL = 0.0
            outR = 0.0
        }

        // Write incoming frame into ring buffer
        val base = writePos * channels
        delayBuffer[base] = safeL
        if (channels == 2) delayBuffer[base + 1] = safeR
        peakBuffer[writePos] = inPeak
        writePos++
        if (writePos >= lookAheadFrames) writePos = 0
        if (bufferedFrames < lookAheadFrames) bufferedFrames++

        // Push into monotonic deque (O(1) amortized sliding-window maximum)
        val cap = dequePos.size
        while (dequeHead != dequeTail) {
            val backIdx = (dequeTail - 1 + cap) % cap
            if (dequeVal[backIdx] <= inPeak) {
                dequeTail = backIdx
            } else {
                break
            }
        }
        dequePos[dequeTail] = frameCounter
        dequeVal[dequeTail] = inPeak
        dequeTail = (dequeTail + 1) % cap

        // Evict entries older than lookAheadFrames
        val minValidFrame = frameCounter - lookAheadFrames + 1
        while (dequeHead != dequeTail && dequePos[dequeHead] < minValidFrame) {
            dequeHead = (dequeHead + 1) % cap
        }
        frameCounter++

        if (!hasOutput) return false

        val windowMaxPeak = if (dequeHead != dequeTail) dequeVal[dequeHead] else inPeak
        val targetGain = if (windowMaxPeak > ceilingLinear) {
            ceilingLinear / windowMaxPeak
        } else {
            1.0
        }

        // Smooth linear attack over look-ahead window; exponential release over ~120 ms
        if (targetGain < currentGain) {
            val step = (currentGain - targetGain) / lookAheadFrames.toDouble()
            currentGain = max(targetGain, currentGain - step)
        } else {
            currentGain = releaseCoeff * currentGain + (1.0 - releaseCoeff) * targetGain
            if (currentGain > 0.999999) currentGain = 1.0
        }

        // Strict peak guarantee on the delayed frame so no sample ever exceeds -1 dBFS
        val delayedPeak = if (channels == 1) abs(outL) else max(abs(outL), abs(outR))
        val effectiveGain = if (delayedPeak * currentGain > ceilingLinear && delayedPeak > 0.0) {
            val exact = ceilingLinear / delayedPeak
            currentGain = min(currentGain, exact)
            exact
        } else {
            currentGain
        }

        outFrame[0] = outL * effectiveGain
        if (channels == 2) outFrame[1] = outR * effectiveGain
        return true
    }

    /**
     * Drains one remaining delayed frame at end-of-stream by feeding silence.
     * Returns `true` if a frame was emitted, `false` when fully drained.
     */
    fun drainFrame(outFrame: DoubleArray): Boolean {
        if (bufferedFrames <= 0) return false
        val remaining = bufferedFrames
        // Force read from oldest buffered frame even if track was shorter than lookAheadFrames
        val readIdx = (writePos - remaining + lookAheadFrames) % lookAheadFrames
        val base = readIdx * channels
        val outL = delayBuffer[base]
        val outR = if (channels == 2) delayBuffer[base + 1] else outL
        bufferedFrames--

        val delayedPeak = if (channels == 1) abs(outL) else max(abs(outL), abs(outR))
        val targetGain = if (delayedPeak > ceilingLinear && delayedPeak > 0.0) {
            ceilingLinear / delayedPeak
        } else {
            1.0
        }
        if (targetGain < currentGain) {
            currentGain = targetGain
        } else {
            currentGain = releaseCoeff * currentGain + (1.0 - releaseCoeff) * targetGain
            if (currentGain > 0.999999) currentGain = 1.0
        }
        val effectiveGain = if (delayedPeak * currentGain > ceilingLinear && delayedPeak > 0.0) {
            ceilingLinear / delayedPeak
        } else {
            currentGain
        }

        outFrame[0] = outL * effectiveGain
        if (channels == 2) outFrame[1] = outR * effectiveGain
        return true
    }

    companion object {
        // 10^(-1.0 / 20.0) = -1.0 dBFS
        const val CEILING_MINUS_1_DBFS: Double = 0.8912509381337456
    }
}
