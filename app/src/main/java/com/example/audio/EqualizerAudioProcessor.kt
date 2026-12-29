package com.example.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Immutable EQ settings snapshot published atomically from UI/ViewModel to the audio thread.
 */
data class EqSnapshot(
    val enabled: Boolean,
    val gainsDb: DoubleArray,
    val extraBassPercent: Int = 0
) {
    val isFlat: Boolean = gainsDb.all { abs(it) < 1e-6 } && extraBassPercent <= 0
    val isActive: Boolean = enabled && !isFlat

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EqSnapshot) return false
        return enabled == other.enabled &&
            extraBassPercent == other.extraBassPercent &&
            gainsDb.contentEquals(other.gainsDb)
    }

    override fun hashCode(): Int {
        var result = enabled.hashCode()
        result = 31 * result + gainsDb.contentHashCode()
        result = 31 * result + extraBassPercent
        return result
    }

    companion object {
        val BYPASSED = EqSnapshot(enabled = false, gainsDb = DoubleArray(EqPresets.BAND_COUNT), extraBassPercent = 0)
    }
}

/**
 * Custom Media3 [BaseAudioProcessor] implementing a clean, studio-grade 5-band parametric
 * equalizer in double precision:
 *
 * `PCM (16/24/32-bit/float) -> float -> auto-preamp -> 5 RBJ biquads -> -1 dBFS look-ahead limiter -> PCM`
 *
 * Guarantees:
 * - Bit-identical passthrough when EQ is disabled or all bands are 0 dB (no preamp, no limiter).
 * - Mono and stereo processed at any sample rate; other channel layouts passed through untouched.
 * - Bands at or above 45% of sample rate are skipped cleanly.
 * - Smooth 30 ms parameter ramping in 32-frame blocks and 25 ms bypass crossfade (no clicks/zipper).
 * - Zero locks, allocations, logging, or disk I/O on the audio thread.
 */
@UnstableApi
class EqualizerAudioProcessor : BaseAudioProcessor() {

    private val snapshotRef = AtomicReference(EqSnapshot.BYPASSED)

    // Configured stream format
    private var sampleRate: Int = 48_000
    private var channels: Int = 2
    private var encoding: Int = C.ENCODING_PCM_16BIT
    private var bytesPerSample: Int = 2
    private var canProcess: Boolean = false

    // Pre-allocated audio-thread DSP state (zero runtime allocations)
    private val coeffs = Array(EqPresets.BAND_COUNT) { BiquadCoefficients() }
    private val scratchPreampCoeffs = Array(EqPresets.BAND_COUNT) { BiquadCoefficients() }
    private val subsonicCoeff = BiquadCoefficients()
    private val scratchSubsonicCoeff = BiquadCoefficients()
    private val extraBassCoeff = BiquadCoefficients()
    private val scratchExtraBassCoeff = BiquadCoefficients()
    private val subsonicStateL = BiquadState()
    private val subsonicStateR = BiquadState()
    private val extraBassStateL = BiquadState()
    private val extraBassStateR = BiquadState()
    private val stateL = Array(EqPresets.BAND_COUNT) { BiquadState() }
    private val stateR = Array(EqPresets.BAND_COUNT) { BiquadState() }
    private val limiter = LookAheadPeakLimiter()
    private val limiterOut = DoubleArray(2)

    // Delay line for dry signal during bypass crossfade so wet & dry stay phase/time aligned
    private var dryDelayL = DoubleArray(256)
    private var dryDelayR = DoubleArray(256)
    private var dryWritePos = 0

    // Smooth parameter ramping & bypass crossfade state
    private val currentGainsDb = DoubleArray(EqPresets.BAND_COUNT)
    private val targetGainsDb = DoubleArray(EqPresets.BAND_COUNT)
    private val gainStepPerBlock = DoubleArray(EqPresets.BAND_COUNT)
    private var currentExtraBassDb: Double = 0.0
    private var targetExtraBassDb: Double = 0.0
    private var extraBassStepPerBlock: Double = 0.0
    private var subsonicMix: Double = 0.0
    private var targetSubsonicMix: Double = 0.0
    private var subsonicMixStepPerFrame: Double = 0.0
    private var currentPreampLinear: Double = 1.0
    private var targetPreampLinear: Double = 1.0
    private var preampStepPerBlock: Double = 0.0
    private var rampBlocksRemaining: Int = 0
    private var framesUntilCoeffUpdate: Int = 0

    // Bypass crossfade: 0.0 = pure dry, 1.0 = full wet
    private var wetMix: Double = 0.0
    private var targetWetMix: Double = 0.0
    private var wetMixStepPerFrame: Double = 0.0
    private var lastAppliedSnapshot: EqSnapshot? = null
    private var dspEngaged: Boolean = false

    fun updateSettings(enabled: Boolean, gainsDb: DoubleArray, extraBassPercent: Int = 0) {
        val copy = DoubleArray(EqPresets.BAND_COUNT) { i ->
            EqPresets.quantizeDb(if (i < gainsDb.size) gainsDb[i] else 0.0)
        }
        snapshotRef.set(
            EqSnapshot(
                enabled = enabled,
                gainsDb = copy,
                extraBassPercent = ParametricEqDsp.quantizeExtraBassPercent(extraBassPercent)
            )
        )
    }

    fun updateSettingsMb(enabled: Boolean, gainsMb: List<Int>, extraBassPercent: Int = 0) {
        snapshotRef.set(
            EqSnapshot(
                enabled = enabled,
                gainsDb = EqPresets.mbToDb(gainsMb),
                extraBassPercent = ParametricEqDsp.quantizeExtraBassPercent(extraBassPercent)
            )
        )
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val enc = inputAudioFormat.encoding
        val bps = when (enc) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_24BIT -> 3
            C.ENCODING_PCM_32BIT -> 4
            C.ENCODING_PCM_FLOAT -> 4
            else -> return AudioProcessor.AudioFormat.NOT_SET
        }

        sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8_000)
        channels = inputAudioFormat.channelCount
        encoding = enc
        bytesPerSample = bps
        canProcess = (channels == 1 || channels == 2)

        if (canProcess) {
            limiter.configure(sampleRate, channels)
            val delayLen = limiter.lookAheadFrames.coerceAtLeast(1)
            if (dryDelayL.size < delayLen) {
                dryDelayL = DoubleArray(delayLen)
                dryDelayR = DoubleArray(delayLen)
            }
        }
        resetDspStateSnapToSnapshot()
        return inputAudioFormat
    }

    override fun onFlush() {
        resetDspStateSnapToSnapshot()
    }

    override fun onReset() {
        resetDspStateSnapToSnapshot()
    }

    private fun resetDspStateSnapToSnapshot() {
        subsonicStateL.reset()
        subsonicStateR.reset()
        extraBassStateL.reset()
        extraBassStateR.reset()
        for (i in 0 until EqPresets.BAND_COUNT) {
            stateL[i].reset()
            stateR[i].reset()
        }
        limiter.reset()
        dryDelayL.fill(0.0)
        dryDelayR.fill(0.0)
        dryWritePos = 0

        ParametricEqDsp.computeSubsonicHighPass(sampleRate, subsonicCoeff)

        val snap = snapshotRef.get()
        lastAppliedSnapshot = snap
        for (i in 0 until EqPresets.BAND_COUNT) {
            val g = snap.gainsDb[i]
            currentGainsDb[i] = g
            targetGainsDb[i] = g
            gainStepPerBlock[i] = 0.0
            ParametricEqDsp.computeCoefficients(EqPresets.BANDS[i], g, sampleRate, coeffs[i])
        }

        val extraRes = if (snap.isActive) {
            ParametricEqDsp.resolveExtraBass(
                gainsDb = currentGainsDb,
                extraBassPercent = snap.extraBassPercent,
                sampleRate = sampleRate,
                scratchEqCoeffs = scratchPreampCoeffs,
                scratchSubsonic = scratchSubsonicCoeff,
                scratchExtraBass = scratchExtraBassCoeff
            )
        } else {
            ParametricEqDsp.ExtraBassResolution(0.0, 0.0, isLimited = false, subsonicActive = false)
        }
        currentExtraBassDb = extraRes.appliedDb
        targetExtraBassDb = extraRes.appliedDb
        extraBassStepPerBlock = 0.0
        ParametricEqDsp.computeCoefficients(ParametricEqDsp.EXTRA_BASS_SPEC, currentExtraBassDb, sampleRate, extraBassCoeff)

        subsonicMix = if (extraRes.subsonicActive) 1.0 else 0.0
        targetSubsonicMix = subsonicMix
        subsonicMixStepPerFrame = 0.0

        val preampDb = if (snap.isActive) {
            ParametricEqDsp.computeAutoPreampDb(
                gainsDb = currentGainsDb,
                sampleRate = sampleRate,
                scratchCoeffs = scratchPreampCoeffs,
                extraBassPercent = snap.extraBassPercent,
                appliedExtraBassDbOverride = currentExtraBassDb,
                scratchSubsonic = scratchSubsonicCoeff,
                scratchExtraBass = scratchExtraBassCoeff
            )
        } else {
            0.0
        }
        val preampLin = ParametricEqDsp.dbToLinear(preampDb)
        currentPreampLinear = preampLin
        targetPreampLinear = preampLin
        preampStepPerBlock = 0.0
        rampBlocksRemaining = 0
        framesUntilCoeffUpdate = 0

        val active = canProcess && snap.isActive
        wetMix = if (active) 1.0 else 0.0
        targetWetMix = wetMix
        wetMixStepPerFrame = 0.0
        dspEngaged = active
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remainingBytes = inputBuffer.remaining()
        if (remainingBytes == 0) return

        // Unsupported channel layouts (e.g. 5.1/7.1) pass through completely untouched
        if (!canProcess) {
            val out = replaceOutputBuffer(remainingBytes)
            out.put(inputBuffer)
            out.flip()
            return
        }

        pollSnapshotChanges()

        // Bit-identical passthrough when bypassed/flat and crossfade has completely settled
        if (!dspEngaged && targetWetMix == 0.0 && wetMix == 0.0) {
            val out = replaceOutputBuffer(remainingBytes)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val frameSizeBytes = bytesPerSample * channels
        val frameCount = remainingBytes / frameSizeBytes
        if (frameCount <= 0) return

        // If transitioning from pure bypass into active, prime DSP cleanly
        if (!dspEngaged && targetWetMix > 0.0) {
            subsonicStateL.reset()
            subsonicStateR.reset()
            extraBassStateL.reset()
            extraBassStateR.reset()
            for (i in 0 until EqPresets.BAND_COUNT) {
                stateL[i].reset()
                stateR[i].reset()
            }
            limiter.reset()
            dryDelayL.fill(0.0)
            dryDelayR.fill(0.0)
            dryWritePos = 0
            dspEngaged = true
        }

        val outBuffer = replaceOutputBuffer(frameCount * frameSizeBytes)
        val delayLen = limiter.lookAheadFrames

        for (frame in 0 until frameCount) {
            // Update ramped filter coefficients every RAMP_BLOCK_FRAMES (32 frames)
            if (rampBlocksRemaining > 0) {
                if (framesUntilCoeffUpdate <= 0) {
                    stepParameterRamp()
                    framesUntilCoeffUpdate = RAMP_BLOCK_FRAMES
                }
                framesUntilCoeffUpdate--
            }

            // Read input frame as normalized double [-1.0, 1.0]
            val inL = readSample(inputBuffer)
            val inR = if (channels == 2) readSample(inputBuffer) else inL

            // Store dry frame in look-ahead-matched delay ring for click-free bypass crossfade
            val delayedDryL = dryDelayL[dryWritePos]
            val delayedDryR = dryDelayR[dryWritePos]
            dryDelayL[dryWritePos] = inL
            dryDelayR[dryWritePos] = inR
            dryWritePos++
            if (dryWritePos >= delayLen) dryWritePos = 0

            // Signal chain: preamp -> subsonic HPF (crossfaded) -> Extra Bass -> 5 EQ bands -> limiter
            var wetL = inL * currentPreampLinear
            var wetR = inR * currentPreampLinear

            // Advance smooth subsonic HPF crossfade
            if (subsonicMix != targetSubsonicMix) {
                subsonicMix += subsonicMixStepPerFrame
                if ((subsonicMixStepPerFrame > 0.0 && subsonicMix >= targetSubsonicMix) ||
                    (subsonicMixStepPerFrame < 0.0 && subsonicMix <= targetSubsonicMix)
                ) {
                    subsonicMix = targetSubsonicMix
                    subsonicMixStepPerFrame = 0.0
                }
            }
            if (subsonicMix > 0.0) {
                val hpL = subsonicStateL.processSample(wetL, subsonicCoeff)
                val hpR = if (channels == 2) subsonicStateR.processSample(wetR, subsonicCoeff) else hpL
                if (subsonicMix >= 1.0) {
                    wetL = hpL
                    wetR = hpR
                } else {
                    wetL = wetL * (1.0 - subsonicMix) + hpL * subsonicMix
                    wetR = wetR * (1.0 - subsonicMix) + hpR * subsonicMix
                }
            }

            // Extra Bass low-shelf (90 Hz, Q 0.707)
            wetL = extraBassStateL.processSample(wetL, extraBassCoeff)
            if (channels == 2) {
                wetR = extraBassStateR.processSample(wetR, extraBassCoeff)
            }

            // 5 EQ bands in series
            for (b in 0 until EqPresets.BAND_COUNT) {
                val c = coeffs[b]
                wetL = stateL[b].processSample(wetL, c)
                if (channels == 2) {
                    wetR = stateR[b].processSample(wetR, c)
                }
            }
            if (channels == 1) wetR = wetL

            val emitted = limiter.processFrame(wetL, wetR, limiterOut)
            if (emitted) {
                // Advance smooth bypass crossfade
                if (wetMix != targetWetMix) {
                    wetMix += wetMixStepPerFrame
                    if ((wetMixStepPerFrame > 0.0 && wetMix >= targetWetMix) ||
                        (wetMixStepPerFrame < 0.0 && wetMix <= targetWetMix)
                    ) {
                        wetMix = targetWetMix
                        wetMixStepPerFrame = 0.0
                    }
                }

                val mix = wetMix
                val finalL = if (mix >= 1.0) {
                    limiterOut[0]
                } else if (mix <= 0.0) {
                    delayedDryL
                } else {
                    delayedDryL * (1.0 - mix) + limiterOut[0] * mix
                }
                val finalR = if (channels == 2) {
                    if (mix >= 1.0) {
                        limiterOut[1]
                    } else if (mix <= 0.0) {
                        delayedDryR
                    } else {
                        delayedDryR * (1.0 - mix) + limiterOut[1] * mix
                    }
                } else {
                    finalL
                }

                writeSample(outBuffer, finalL)
                if (channels == 2) writeSample(outBuffer, finalR)
            }
        }

        // Once crossfade back to bypass finishes, disengage DSP so subsequent buffers are bit-identical
        if (targetWetMix == 0.0 && wetMix == 0.0) {
            dspEngaged = false
        }

        outBuffer.flip()
    }

    override fun onQueueEndOfStream() {
        if (!canProcess || !dspEngaged) return
        val maxDrain = limiter.lookAheadFrames
        if (maxDrain <= 0) return

        val frameSizeBytes = bytesPerSample * channels
        val outBuffer = replaceOutputBuffer(maxDrain * frameSizeBytes)
        while (limiter.drainFrame(limiterOut)) {
            writeSample(outBuffer, limiterOut[0])
            if (channels == 2) writeSample(outBuffer, limiterOut[1])
        }
        outBuffer.flip()
    }

    private fun pollSnapshotChanges() {
        val snap = snapshotRef.get()
        if (snap === lastAppliedSnapshot) return
        lastAppliedSnapshot = snap

        val desiredActive = snap.isActive
        targetWetMix = if (desiredActive) 1.0 else 0.0
        if (wetMix != targetWetMix) {
            val crossfadeFrames = max(1, (sampleRate * (BYPASS_CROSSFADE_MS / 1000.0)).roundToInt())
            wetMixStepPerFrame = (targetWetMix - wetMix) / crossfadeFrames.toDouble()
        } else {
            wetMixStepPerFrame = 0.0
        }

        // Compute target gains & preamp and schedule smooth 30 ms block ramp
        val rampFrames = max(RAMP_BLOCK_FRAMES, (sampleRate * (PARAM_RAMP_MS / 1000.0)).roundToInt())
        val blocks = max(1, rampFrames / RAMP_BLOCK_FRAMES)
        var anyGainChanged = false

        for (i in 0 until EqPresets.BAND_COUNT) {
            val nextTarget = if (desiredActive) snap.gainsDb[i] else 0.0
            targetGainsDb[i] = nextTarget
            val diff = nextTarget - currentGainsDb[i]
            if (abs(diff) > 1e-6) anyGainChanged = true
            gainStepPerBlock[i] = diff / blocks.toDouble()
        }

        val extraRes = if (desiredActive) {
            ParametricEqDsp.resolveExtraBass(
                gainsDb = targetGainsDb,
                extraBassPercent = snap.extraBassPercent,
                sampleRate = sampleRate,
                scratchEqCoeffs = scratchPreampCoeffs,
                scratchSubsonic = scratchSubsonicCoeff,
                scratchExtraBass = scratchExtraBassCoeff
            )
        } else {
            ParametricEqDsp.ExtraBassResolution(0.0, 0.0, isLimited = false, subsonicActive = false)
        }
        targetExtraBassDb = extraRes.appliedDb
        val extraDiff = targetExtraBassDb - currentExtraBassDb
        if (abs(extraDiff) > 1e-6) anyGainChanged = true
        extraBassStepPerBlock = extraDiff / blocks.toDouble()

        targetSubsonicMix = if (extraRes.subsonicActive) 1.0 else 0.0
        if (subsonicMix != targetSubsonicMix) {
            if (subsonicMix == 0.0 && targetSubsonicMix > 0.0) {
                subsonicStateL.reset()
                subsonicStateR.reset()
            }
            val subCrossfadeFrames = max(1, (sampleRate * (BYPASS_CROSSFADE_MS / 1000.0)).roundToInt())
            subsonicMixStepPerFrame = (targetSubsonicMix - subsonicMix) / subCrossfadeFrames.toDouble()
        } else {
            subsonicMixStepPerFrame = 0.0
        }

        val targetPreampDb = if (desiredActive) {
            ParametricEqDsp.computeAutoPreampDb(
                gainsDb = targetGainsDb,
                sampleRate = sampleRate,
                scratchCoeffs = scratchPreampCoeffs,
                extraBassPercent = snap.extraBassPercent,
                appliedExtraBassDbOverride = targetExtraBassDb,
                scratchSubsonic = scratchSubsonicCoeff,
                scratchExtraBass = scratchExtraBassCoeff
            )
        } else {
            0.0
        }
        targetPreampLinear = ParametricEqDsp.dbToLinear(targetPreampDb)
        val preampDiff = targetPreampLinear - currentPreampLinear
        if (abs(preampDiff) > 1e-7) anyGainChanged = true
        preampStepPerBlock = preampDiff / blocks.toDouble()

        if (anyGainChanged) {
            // If coming straight out of pure bypass, snap coefficients immediately before fading wetMix in
            if (!dspEngaged && desiredActive) {
                for (i in 0 until EqPresets.BAND_COUNT) {
                    currentGainsDb[i] = targetGainsDb[i]
                    ParametricEqDsp.computeCoefficients(EqPresets.BANDS[i], currentGainsDb[i], sampleRate, coeffs[i])
                }
                currentExtraBassDb = targetExtraBassDb
                ParametricEqDsp.computeCoefficients(ParametricEqDsp.EXTRA_BASS_SPEC, currentExtraBassDb, sampleRate, extraBassCoeff)
                subsonicMix = targetSubsonicMix
                subsonicMixStepPerFrame = 0.0
                currentPreampLinear = targetPreampLinear
                rampBlocksRemaining = 0
            } else {
                rampBlocksRemaining = blocks
                framesUntilCoeffUpdate = 0
            }
        }
    }

    private fun stepParameterRamp() {
        rampBlocksRemaining--
        if (rampBlocksRemaining <= 0) {
            for (i in 0 until EqPresets.BAND_COUNT) {
                currentGainsDb[i] = targetGainsDb[i]
                ParametricEqDsp.computeCoefficients(EqPresets.BANDS[i], currentGainsDb[i], sampleRate, coeffs[i])
            }
            currentExtraBassDb = targetExtraBassDb
            ParametricEqDsp.computeCoefficients(ParametricEqDsp.EXTRA_BASS_SPEC, currentExtraBassDb, sampleRate, extraBassCoeff)
            currentPreampLinear = targetPreampLinear
            rampBlocksRemaining = 0
        } else {
            for (i in 0 until EqPresets.BAND_COUNT) {
                currentGainsDb[i] += gainStepPerBlock[i]
                ParametricEqDsp.computeCoefficients(EqPresets.BANDS[i], currentGainsDb[i], sampleRate, coeffs[i])
            }
            currentExtraBassDb += extraBassStepPerBlock
            ParametricEqDsp.computeCoefficients(ParametricEqDsp.EXTRA_BASS_SPEC, currentExtraBassDb, sampleRate, extraBassCoeff)
            currentPreampLinear += preampStepPerBlock
        }
    }

    private fun readSample(buf: ByteBuffer): Double = when (encoding) {
        C.ENCODING_PCM_16BIT -> buf.short.toDouble() * INV_INT16
        C.ENCODING_PCM_24BIT -> {
            val b0 = buf.get().toInt() and 0xFF
            val b1 = buf.get().toInt() and 0xFF
            val b2 = buf.get().toInt() // sign-extended MSB (little-endian)
            val sample24 = (b2 shl 16) or (b1 shl 8) or b0
            sample24.toDouble() * INV_INT24
        }
        C.ENCODING_PCM_32BIT -> buf.int.toDouble() * INV_INT32
        C.ENCODING_PCM_FLOAT -> {
            val f = buf.float.toDouble()
            if (f.isFinite()) f else 0.0
        }
        else -> 0.0
    }

    private fun writeSample(buf: ByteBuffer, value: Double) {
        val safe = if (value.isFinite()) value.coerceIn(-1.0, 1.0) else 0.0
        when (encoding) {
            C.ENCODING_PCM_16BIT -> {
                val s = (safe * INT16_SCALE).roundToInt().coerceIn(-32768, 32767)
                buf.putShort(s.toShort())
            }
            C.ENCODING_PCM_24BIT -> {
                val s = (safe * INT24_SCALE).roundToInt().coerceIn(-8388608, 8388607)
                buf.put((s and 0xFF).toByte())
                buf.put(((s shr 8) and 0xFF).toByte())
                buf.put(((s shr 16) and 0xFF).toByte())
            }
            C.ENCODING_PCM_32BIT -> {
                val s = (safe * INT32_SCALE).toLong().coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
                buf.putInt(s)
            }
            C.ENCODING_PCM_FLOAT -> {
                buf.putFloat(safe.toFloat())
            }
        }
    }

    companion object {
        private const val PARAM_RAMP_MS = 30.0
        private const val BYPASS_CROSSFADE_MS = 25.0
        private const val RAMP_BLOCK_FRAMES = 32

        private const val INV_INT16 = 1.0 / 32768.0
        private const val INT16_SCALE = 32767.0
        private const val INV_INT24 = 1.0 / 8388608.0
        private const val INT24_SCALE = 8388607.0
        private const val INV_INT32 = 1.0 / 2147483648.0
        private const val INT32_SCALE = 2147483647.0
    }
}
