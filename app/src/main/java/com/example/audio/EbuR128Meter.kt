package com.example.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin streaming ITU-R BS.1770-4 / EBU R128 loudness & peak meter.
 *
 * - Processes arbitrary PCM chunks in-place with negligible RAM (stores only 100ms block energies).
 * - Implements K-weighting (Stage 1: +4 dB acoustic head shelf; Stage 2: RLB high-pass).
 * - Computes integrated loudness with BS.1770 absolute gate (-70 LUFS) and relative gate (-10 LU).
 * - Tracks linear sample peak (0.0 .. 1.0+) for clipping protection.
 */
class EbuR128Meter(
    private val sampleRate: Int,
    private val channels: Int
) {
    private val safeChannels = channels.coerceIn(1, 8)
    private val safeRate = sampleRate.coerceIn(8_000, 192_000)

    // Two cascaded biquad filters per channel (Stage 1: Pre-filter shelf, Stage 2: RLB high-pass)
    private val shelf = BiquadCoeffs.kWeightingShelf(safeRate)
    private val rlb = BiquadCoeffs.kWeightingHighPass(safeRate)

    // Direct Form II Transposed filter states per channel
    private val s1z1 = DoubleArray(safeChannels)
    private val s1z2 = DoubleArray(safeChannels)
    private val s2z1 = DoubleArray(safeChannels)
    private val s2z2 = DoubleArray(safeChannels)

    // 100ms sub-block accumulators (4 overlapping 100ms sub-blocks = 400ms BS.1770 gating block)
    private val framesPerHop = max(1, (safeRate * 0.1).toInt())
    private var hopFrameCount = 0
    private val hopChannelSumSq = DoubleArray(safeChannels)

    // Ring buffer of last 4 hop energies (weighted across channels)
    private val recentHopEnergies = DoubleArray(4)
    private var totalHops = 0

    // Stores weighted mean-square energy of each 400ms block (~10 doubles/sec = ~24 KB for a 5-min song)
    private val blockEnergies = DoubleArrayList()

    var maxPeakLinear: Float = 0f
        private set

    var totalFramesProcessed: Long = 0L
        private set

    val processedSeconds: Double
        get() = totalFramesProcessed.toDouble() / safeRate.toDouble()

    /**
     * Feeds interleaved 16-bit signed little-endian PCM samples into the meter.
     */
    fun processPcm16(samples: ShortArray, sampleCount: Int) {
        val frames = sampleCount / safeChannels
        var idx = 0
        for (f in 0 until frames) {
            for (ch in 0 until safeChannels) {
                val x = samples[idx++].toDouble() / 32768.0
                val ax = abs(x).toFloat()
                if (ax > maxPeakLinear) maxPeakLinear = ax

                val y1 = shelf.b0 * x + s1z1[ch]
                s1z1[ch] = shelf.b1 * x - shelf.a1 * y1 + s1z2[ch]
                s1z2[ch] = shelf.b2 * x - shelf.a2 * y1

                val y2 = rlb.b0 * y1 + s2z1[ch]
                s2z1[ch] = rlb.b1 * y1 - rlb.a1 * y2 + s2z2[ch]
                s2z2[ch] = rlb.b2 * y1 - rlb.a2 * y2

                hopChannelSumSq[ch] += y2 * y2
            }
            totalFramesProcessed++
            hopFrameCount++
            if (hopFrameCount >= framesPerHop) {
                commitHop()
            }
        }
    }

    /**
     * Feeds interleaved 32-bit float PCM samples into the meter.
     */
    fun processPcmFloat(samples: FloatArray, sampleCount: Int) {
        val frames = sampleCount / safeChannels
        var idx = 0
        for (f in 0 until frames) {
            for (ch in 0 until safeChannels) {
                val x = samples[idx++].toDouble()
                val ax = abs(x).toFloat()
                if (ax > maxPeakLinear) maxPeakLinear = ax

                val y1 = shelf.b0 * x + s1z1[ch]
                s1z1[ch] = shelf.b1 * x - shelf.a1 * y1 + s1z2[ch]
                s1z2[ch] = shelf.b2 * x - shelf.a2 * y1

                val y2 = rlb.b0 * y1 + s2z1[ch]
                s2z1[ch] = rlb.b1 * y1 - rlb.a1 * y2 + s2z2[ch]
                s2z2[ch] = rlb.b2 * y1 - rlb.a2 * y2

                hopChannelSumSq[ch] += y2 * y2
            }
            totalFramesProcessed++
            hopFrameCount++
            if (hopFrameCount >= framesPerHop) {
                commitHop()
            }
        }
    }

    private fun commitHop() {
        var weightedEnergy = 0.0
        for (ch in 0 until safeChannels) {
            val chWeight = channelWeight(ch, safeChannels)
            weightedEnergy += chWeight * (hopChannelSumSq[ch] / hopFrameCount.toDouble())
            hopChannelSumSq[ch] = 0.0
        }
        hopFrameCount = 0
        recentHopEnergies[totalHops % 4] = weightedEnergy
        totalHops++
        if (totalHops >= 4) {
            val blockMeanSq = (recentHopEnergies[0] + recentHopEnergies[1] + recentHopEnergies[2] + recentHopEnergies[3]) * 0.25
            blockEnergies.add(blockMeanSq)
        }
    }

    /**
     * Computes BS.1770 gated integrated loudness in LUFS.
     * Returns `null` for completely silent or ultra-short (< 0.4s) audio.
     */
    fun computeIntegratedLufs(): Float? {
        if (blockEnergies.size == 0) {
            // Very short track (< 400ms): fall back to ungated energy if above silence floor
            if (totalHops == 0) return null
            var sum = 0.0
            for (i in 0 until totalHops) sum += recentHopEnergies[i]
            val mean = sum / totalHops.toDouble()
            return if (mean <= ABSOLUTE_GATE_ENERGY) null else energyToLufs(mean).toFloat()
        }

        // 1. Absolute gate: keep blocks above -70 LUFS
        var absSum = 0.0
        var absCount = 0
        for (i in 0 until blockEnergies.size) {
            val e = blockEnergies[i]
            if (e > ABSOLUTE_GATE_ENERGY) {
                absSum += e
                absCount++
            }
        }
        if (absCount == 0) return null

        val ungatedLufs = energyToLufs(absSum / absCount.toDouble())
        val relativeThresholdEnergy = lufsToEnergy(ungatedLufs - 10.0)

        // 2. Relative gate: keep blocks above (ungatedLufs - 10 LU)
        var relSum = 0.0
        var relCount = 0
        for (i in 0 until blockEnergies.size) {
            val e = blockEnergies[i]
            if (e > ABSOLUTE_GATE_ENERGY && e > relativeThresholdEnergy) {
                relSum += e
                relCount++
            }
        }
        if (relCount == 0) return ungatedLufs.toFloat()

        return energyToLufs(relSum / relCount.toDouble()).toFloat()
    }

    private fun channelWeight(channelIndex: Int, totalChannels: Int): Double {
        if (totalChannels <= 2) return 1.0
        // BS.1770 weights: L/R/C = 1.0, LFE (ch 3) = 0.0, Ls/Rs (ch 4,5) = 1.41
        return when (channelIndex) {
            3 -> 0.0
            4, 5 -> 1.41
            else -> 1.0
        }
    }

    private data class BiquadCoeffs(
        val b0: Double,
        val b1: Double,
        val b2: Double,
        val a1: Double,
        val a2: Double
    ) {
        companion object {
            /**
             * ITU-R BS.1770 Stage 1: +4 dB high-shelf acoustic head filter, computed for any sample rate.
             */
            fun kWeightingShelf(sampleRate: Int): BiquadCoeffs {
                if (sampleRate == 48_000) {
                    return BiquadCoeffs(
                        b0 = 1.53512485958697,
                        b1 = -2.69169618940638,
                        b2 = 1.19839281085285,
                        a1 = -1.69065929318241,
                        a2 = 0.73248077421585
                    )
                }
                val db = 3.999843853973347
                val f0 = 1681.974450955533
                val q = 0.7071752369554196
                val k = kotlin.math.tan(PI * f0 / sampleRate.toDouble())
                val vh = 10.0.pow(db / 20.0)
                val vb = vh.pow(0.4996667741545416)
                val a0 = 1.0 + k / q + k * k
                return BiquadCoeffs(
                    b0 = (vh + vb * k / q + k * k) / a0,
                    b1 = 2.0 * (k * k - vh) / a0,
                    b2 = (vh - vb * k / q + k * k) / a0,
                    a1 = 2.0 * (k * k - 1.0) / a0,
                    a2 = (1.0 - k / q + k * k) / a0
                )
            }

            /**
             * ITU-R BS.1770 Stage 2: RLB high-pass filter (~38 Hz), computed for any sample rate.
             */
            fun kWeightingHighPass(sampleRate: Int): BiquadCoeffs {
                if (sampleRate == 48_000) {
                    return BiquadCoeffs(
                        b0 = 1.0,
                        b1 = -2.0,
                        b2 = 1.0,
                        a1 = -1.99004745483398,
                        a2 = 0.99007225036621
                    )
                }
                val f0 = 38.13547087602444
                val q = 0.5003270373238773
                val k = kotlin.math.tan(PI * f0 / sampleRate.toDouble())
                val a0 = 1.0 + k / q + k * k
                return BiquadCoeffs(
                    b0 = 1.0 / a0,
                    b1 = -2.0 / a0,
                    b2 = 1.0 / a0,
                    a1 = 2.0 * (k * k - 1.0) / a0,
                    a2 = (1.0 - k / q + k * k) / a0
                )
            }
        }
    }

    private class DoubleArrayList(initialCapacity: Int = 256) {
        private var data = DoubleArray(initialCapacity)
        var size: Int = 0
            private set

        fun add(value: Double) {
            if (size == data.size) {
                data = data.copyOf(data.size * 2)
            }
            data[size++] = value
        }

        operator fun get(index: Int): Double = data[index]
    }

    companion object {
        private const val LUFS_OFFSET = -0.691
        private val ABSOLUTE_GATE_ENERGY = lufsToEnergy(-70.0)

        fun energyToLufs(meanSquare: Double): Double =
            LUFS_OFFSET + 10.0 * log10(meanSquare.coerceAtLeast(1e-12))

        fun lufsToEnergy(lufs: Double): Double =
            10.0.pow((lufs - LUFS_OFFSET) / 10.0)
    }
}
