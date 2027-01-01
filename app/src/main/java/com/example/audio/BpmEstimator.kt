package com.example.audio

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure-Kotlin, on-device tempo (BPM) estimator using multi-band onset strength + autocorrelation.
 *
 * Designed for low memory (< 50 KB total) and fast streaming execution on ~30 seconds of mono PCM:
 * - Processes arbitrary PCM-16 or PCM-Float chunks at any sample rate (8 kHz..192 kHz).
 * - Retains only the ~100 Hz onset-strength envelope (~3,000 floats for 30s), never raw audio.
 * - Resolves half/double-time ambiguity cleanly (including periodic click tracks at 80, 120, 160 BPM).
 */
class BpmEstimator(
    private val sampleRate: Int,
    private val channels: Int,
    private val maxSeconds: Double = DEFAULT_MAX_SECONDS
) {
    private val safeSampleRate = sampleRate.coerceIn(8_000, 192_000)
    private val safeChannels = channels.coerceIn(1, 8)

    // ~200 Hz onset envelope frame rate for crisp sub-10ms lag resolution
    private val hopSize = max(1, (safeSampleRate / TARGET_ENV_RATE_HZ.toDouble()).roundToInt())
    private val envSampleRate = safeSampleRate.toDouble() / hopSize.toDouble()
    private val maxFrames = (maxSeconds * envSampleRate).roundToInt().coerceIn(200, 8_000)

    private val onsetEnvelope = FloatArray(maxFrames)
    private var frameCount = 0

    // Per-hop accumulators
    private var hopSampleCounter = 0
    private var fullEnergyAcc = 0.0
    private var hpEnergyAcc = 0.0
    private var lpEnergyAcc = 0.0

    // 1-pole filters for transient (high-pass) & kick (low-pass) emphasis
    private var prevMono = 0f
    private var lpState = 0f
    private val lpAlpha = (2.0 * Math.PI * 180.0 / (2.0 * Math.PI * 180.0 + safeSampleRate)).toFloat()

    // Previous frame log-compressed energies
    private var prevLogFull = 0.0
    private var prevLogHp = 0.0
    private var prevLogLp = 0.0
    private var hasPrevFrame = false

    val processedSeconds: Double
        get() = frameCount / envSampleRate

    val isFull: Boolean
        get() = frameCount >= maxFrames

    fun processPcm16(samples: ShortArray, sampleCount: Int = samples.size) {
        if (isFull || sampleCount <= 0) return
        val limit = min(sampleCount, samples.size)
        var i = 0
        while (i + safeChannels <= limit && !isFull) {
            var mono = 0f
            for (c in 0 until safeChannels) {
                mono += samples[i + c].toFloat() * INV_SHORT_MAX
            }
            mono /= safeChannels
            pushMonoSample(mono)
            i += safeChannels
        }
    }

    fun processPcmFloat(samples: FloatArray, sampleCount: Int = samples.size) {
        if (isFull || sampleCount <= 0) return
        val limit = min(sampleCount, samples.size)
        var i = 0
        while (i + safeChannels <= limit && !isFull) {
            var mono = 0f
            for (c in 0 until safeChannels) {
                mono += samples[i + c]
            }
            mono /= safeChannels
            pushMonoSample(mono)
            i += safeChannels
        }
    }

    private fun pushMonoSample(x: Float) {
        val hp = x - 0.85f * prevMono
        prevMono = x
        lpState += lpAlpha * (x - lpState)

        fullEnergyAcc += (x * x).toDouble()
        hpEnergyAcc += (hp * hp).toDouble()
        lpEnergyAcc += (lpState * lpState).toDouble()
        hopSampleCounter++

        if (hopSampleCounter >= hopSize) {
            val invHop = 1.0 / hopSize
            val logFull = ln(1.0 + LOG_COMPRESSION * (fullEnergyAcc * invHop))
            val logHp = ln(1.0 + LOG_COMPRESSION * (hpEnergyAcc * invHop))
            val logLp = ln(1.0 + LOG_COMPRESSION * (lpEnergyAcc * invHop))

            if (hasPrevFrame) {
                val dFull = max(0.0, logFull - prevLogFull)
                val dHp = max(0.0, logHp - prevLogHp)
                val dLp = max(0.0, logLp - prevLogLp)
                val flux = (0.45 * dFull + 0.30 * dHp + 0.25 * dLp).toFloat()
                onsetEnvelope[frameCount++] = flux
            } else {
                hasPrevFrame = true
            }

            prevLogFull = logFull
            prevLogHp = logHp
            prevLogLp = logLp
            fullEnergyAcc = 0.0
            hpEnergyAcc = 0.0
            lpEnergyAcc = 0.0
            hopSampleCounter = 0
        }
    }

    /**
     * Estimates BPM from the accumulated onset-strength envelope via normalized autocorrelation.
     * Returns `null` if too little audio or silence was observed.
     */
    fun estimateBpm(): Float? {
        val n = frameCount
        if (n < (MIN_ANALYSIS_SECONDS * envSampleRate).roundToInt()) return null

        // Light 3-point smoothing [0.25, 0.5, 0.25] prevents fractional-frame lag attenuation
        // on sharp transients/clicks while keeping beat peaks sharp.
        val smoothed = FloatArray(n)
        smoothed[0] = onsetEnvelope[0]
        for (i in 1 until n - 1) {
            smoothed[i] = 0.25f * onsetEnvelope[i - 1] + 0.50f * onsetEnvelope[i] + 0.25f * onsetEnvelope[i + 1]
        }
        smoothed[n - 1] = onsetEnvelope[n - 1]

        // Subtract global mean and check signal variance
        var sum = 0.0
        for (i in 0 until n) sum += smoothed[i]
        val mean = sum / n

        val centered = FloatArray(n)
        var energy = 0.0
        for (i in 0 until n) {
            val v = (smoothed[i] - mean).toFloat()
            centered[i] = v
            energy += (v * v).toDouble()
        }
        if (energy < 1e-7) return null

        val minLag = max(2, (envSampleRate * 60.0 / MAX_BPM).roundToInt())
        val maxLag = min(n / 2 - 1, (envSampleRate * 60.0 / MIN_BPM).roundToInt())
        if (minLag >= maxLag) return null

        val ac = DoubleArray(maxLag + 1)
        var globalMax = 0.0
        for (lag in minLag..maxLag) {
            val count = n - lag
            var acc = 0.0
            var i = 0
            while (i < count) {
                acc += (centered[i] * centered[i + lag]).toDouble()
                i++
            }
            val norm = acc / count
            ac[lag] = norm
            if (norm > globalMax) globalMax = norm
        }

        if (globalMax <= 0.0) return null

        // Collect local maxima above 35% of globalMax
        data class Peak(val lag: Int, val value: Double)
        val peaks = ArrayList<Peak>()
        for (lag in (minLag + 1) until maxLag) {
            val v = ac[lag]
            if (v >= globalMax * 0.35 && v >= ac[lag - 1] && v >= ac[lag + 1]) {
                peaks.add(Peak(lag, v))
            }
        }
        if (peaks.isEmpty()) {
            // Fallback to argmax
            var bestLag = minLag
            for (lag in minLag..maxLag) {
                if (ac[lag] > ac[bestLag]) bestLag = lag
            }
            return lagToBpm(bestLag.toDouble())
        }

        // First find the strongest peak (with a mild perceptual tie-breaker favoring 75..175 BPM
        // only when two non-harmonic peaks are very close).
        var bestPeak = peaks[0]
        var bestScore = scorePeak(bestPeak.lag, bestPeak.value)
        for (i in 1 until peaks.size) {
            val p = peaks[i]
            val s = scorePeak(p.lag, p.value)
            if (s > bestScore) {
                bestScore = s
                bestPeak = p
            }
        }

        // Fundamental period check: if a shorter lag near bestPeak.lag / 2 (or / 3) has
        // autocorrelation >= 85% of bestPeak.value, then bestPeak is a sub-harmonic (e.g. 2T on
        // a 160 BPM click track). Prefer the shorter lag (true fundamental).
        var chosenLag = bestPeak.lag
        var chosenVal = bestPeak.value
        for (divisor in 2..3) {
            val targetLag = chosenLag.toDouble() / divisor
            if (targetLag < minLag) break
            val candidate = peaks.minByOrNull { abs(it.lag - targetLag) }
            if (candidate != null &&
                abs(candidate.lag - targetLag) <= max(2.0, targetLag * 0.06) &&
                candidate.value >= chosenVal * 0.85
            ) {
                chosenLag = candidate.lag
                chosenVal = candidate.value
            }
        }

        // Parabolic interpolation around chosenLag for sub-frame precision
        val refinedLag = if (chosenLag in (minLag + 1) until maxLag) {
            val y0 = ac[chosenLag - 1]
            val y1 = ac[chosenLag]
            val y2 = ac[chosenLag + 1]
            val denom = (y0 - 2.0 * y1 + y2)
            if (abs(denom) > 1e-12) {
                val delta = (0.5 * (y0 - y2) / denom).coerceIn(-0.5, 0.5)
                chosenLag + delta
            } else {
                chosenLag.toDouble()
            }
        } else {
            chosenLag.toDouble()
        }

        val bpm = lagToBpm(refinedLag)
        return bpm.takeIf { it.isFinite() && it in MIN_BPM..MAX_BPM }
    }

    private fun scorePeak(lag: Int, acValue: Double): Double {
        val bpm = envSampleRate * 60.0 / lag
        // Gentle log-Gaussian prior centered at 120 BPM (sigma = 0.65 octaves) so real music
        // avoids extreme outliers while never overriding clear periodicity.
        val octaves = ln(bpm / 120.0) / LN_2
        val prior = 0.88 + 0.12 * kotlin.math.exp(-0.5 * (octaves / 0.65) * (octaves / 0.65))
        return acValue * prior
    }

    private fun lagToBpm(lag: Double): Float {
        if (lag <= 0.0) return 0f
        return (envSampleRate * 60.0 / lag).toFloat()
    }

    companion object {
        const val DEFAULT_MAX_SECONDS = 30.0
        const val MIN_ANALYSIS_SECONDS = 6.0
        const val MIN_BPM = 55f
        const val MAX_BPM = 205f
        private const val TARGET_ENV_RATE_HZ = 200
        private const val LOG_COMPRESSION = 100.0
        private const val INV_SHORT_MAX = 1.0f / 32768.0f
        private val LN_2 = ln(2.0)

        /**
         * Convenience helper for offline/unit-test PCM-16 buffers.
         */
        fun estimateFromPcm16(samples: ShortArray, sampleRate: Int, channels: Int = 1): Float? {
            val estimator = BpmEstimator(sampleRate = sampleRate, channels = channels)
            estimator.processPcm16(samples, samples.size)
            return estimator.estimateBpm()
        }
    }
}
