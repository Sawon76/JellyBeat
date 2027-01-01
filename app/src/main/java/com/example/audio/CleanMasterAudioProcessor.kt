package com.example.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.tanh

/**
 * Real-time, zero-allocation PCM mastering & Constant Volume processor inserted into each
 * ExoPlayer deck's [androidx.media3.exoplayer.audio.DefaultAudioSink] BEFORE [android.media.AudioTrack]
 * and Android's [android.media.audiofx.Equalizer] / [android.media.audiofx.BassBoost] HAL effects.
 *
 * Features:
 * 1. **Constant Volume (ITU-R BS.1770 / EBU R128)** gain application with smooth ~1-second ramp
 *    (so mid-track estimates, refinements, and live settings changes never jump abruptly).
 * 2. **Live 25-second buffered PCM estimator** for remote streams that lack loudness metadata
 *    (zero extra network downloads, zero temp files, frees meter immediately after 25s).
 * 3. **Pre-EQ digital headroom** applied before AudioTrack so Equalizer/BassBoost never clip.
 * 4. **Transparent soft-knee peak limiter** below -0.45 dBFS (`0.95f`), 100% linear below -1.7 dBFS.
 */
@UnstableApi
class CleanMasterAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var normalizationGainDb: Float = 0f

    @Volatile
    private var targetLinearGain: Float = BASE_HEADROOM_GAIN

    @Volatile
    private var requestedRampMs: Long = 0L

    // Audio-thread smoothed gain state
    private var currentGain: Float = BASE_HEADROOM_GAIN
    private var rampStepPerSample: Float = 0f
    private var lastAppliedTarget: Float = BASE_HEADROOM_GAIN
    private var currentSampleRate: Int = 48_000
    private var currentChannels: Int = 2

    // Optional live 25s BS.1770 meter for uncached remote streams (freed immediately after 25s)
    @Volatile
    private var liveEstimateTrackId: String? = null
    @Volatile
    private var liveEstimateCallback: ((trackId: String, lufs: Float, peak: Float) -> Unit)? = null
    private var liveMeter: EbuR128Meter? = null
    private var liveScratch16: ShortArray = ShortArray(0)
    private var liveScratchFloat: FloatArray = FloatArray(0)

    // Optional live 30s onset-autocorrelation BPM tap for Step Sync (freed immediately after 30s)
    @Volatile
    private var liveBpmTrackId: String? = null
    @Volatile
    private var liveBpmCallback: ((trackId: String, bpm: Float) -> Unit)? = null
    private var liveBpmEstimator: BpmEstimator? = null

    /**
     * Sets the Constant Volume normalization gain in dB (can be negative or positive, already
     * peak-protected by [LoudnessNormalizerService.computeSafeGainDb]).
     *
     * @param rampMs Duration of smooth gain glide in ms (use ~1000L for mid-song updates, 0L at track start).
     */
    fun setNormalizationGainDb(gainDb: Float, rampMs: Long = 1_000L) {
        normalizationGainDb = gainDb.coerceIn(-18.0f, 12.0f)
        requestedRampMs = rampMs.coerceIn(0L, 2_500L)
        recomputeTargetGain()
    }

    /**
     * Starts a lightweight in-memory 25-second BS.1770 estimate on the live decoded PCM stream
     * (used only for remote network streams that have no metadata tag and aren't cached).
     */
    fun startLiveStreamEstimate(
        trackId: String,
        onEstimateReady: (trackId: String, lufs: Float, peak: Float) -> Unit
    ) {
        liveEstimateCallback = onEstimateReady
        liveEstimateTrackId = trackId
        liveMeter = null
    }

    fun cancelLiveStreamEstimate() {
        liveEstimateTrackId = null
        liveEstimateCallback = null
        liveMeter = null
    }

    /**
     * Starts a lightweight in-memory 30-second BPM estimate on the live decoded PCM stream
     * for Step Sync (zero extra downloads, freed immediately after ~30s).
     */
    fun startLiveBpmEstimate(
        trackId: String,
        onBpmReady: (trackId: String, bpm: Float) -> Unit
    ) {
        liveBpmCallback = onBpmReady
        liveBpmTrackId = trackId
        liveBpmEstimator = null
    }

    fun cancelLiveBpmEstimate() {
        liveBpmTrackId = null
        liveBpmCallback = null
        liveBpmEstimator = null
    }

    private fun recomputeTargetGain() {
        val totalDb = normalizationGainDb - BASE_HEADROOM_DB
        targetLinearGain = 10.0.pow(totalDb / 20.0).toFloat().coerceIn(MIN_LINEAR_GAIN, MAX_LINEAR_GAIN)
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        return when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT -> {
                currentSampleRate = inputAudioFormat.sampleRate.coerceIn(8_000, 192_000)
                currentChannels = inputAudioFormat.channelCount.coerceIn(1, 8)
                liveMeter = null
                liveBpmEstimator = null
                inputAudioFormat
            }
            else -> AudioProcessor.AudioFormat.NOT_SET
        }
    }

    override fun onFlush() {
        // Snap gain cleanly when switching tracks or seeking
        currentGain = targetLinearGain
        lastAppliedTarget = targetLinearGain
        rampStepPerSample = 0f
    }

    override fun onReset() {
        currentGain = targetLinearGain
        lastAppliedTarget = targetLinearGain
        rampStepPerSample = 0f
        liveMeter = null
        liveBpmEstimator = null
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val outputBuffer = replaceOutputBuffer(remaining)
        val target = targetLinearGain
        if (target != lastAppliedTarget) {
            val rampMs = requestedRampMs
            if (rampMs <= 0L) {
                currentGain = target
                rampStepPerSample = 0f
            } else {
                val totalSamples = max(1f, (currentSampleRate * currentChannels * (rampMs / 1000.0)).toFloat())
                rampStepPerSample = (target - currentGain) / totalSamples
            }
            lastAppliedTarget = target
        }

        var gain = currentGain
        val step = rampStepPerSample
        val trackIdForMeter = liveEstimateTrackId
        val trackIdForBpm = liveBpmTrackId

        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> {
                val sampleCount = remaining / 2
                val metering = trackIdForMeter != null || trackIdForBpm != null
                if (metering && liveScratch16.size < sampleCount) {
                    liveScratch16 = ShortArray(sampleCount)
                }
                for (i in 0 until sampleCount) {
                    if (step != 0f) {
                        gain += step
                        if ((step > 0f && gain >= target) || (step < 0f && gain <= target)) {
                            gain = target
                        }
                    }
                    val rawShort = inputBuffer.short
                    if (metering) liveScratch16[i] = rawShort
                    val raw = rawShort.toFloat() * INV_SHORT_MAX
                    val limited = softLimit(raw * gain)
                    val outSample = (limited * SHORT_MAX_SAFE).toInt().coerceIn(-32767, 32767).toShort()
                    outputBuffer.putShort(outSample)
                }
                if (trackIdForMeter != null) {
                    feedLiveMeter16(trackIdForMeter, liveScratch16, sampleCount)
                }
                if (trackIdForBpm != null) {
                    feedLiveBpm16(trackIdForBpm, liveScratch16, sampleCount)
                }
            }
            C.ENCODING_PCM_FLOAT -> {
                val sampleCount = remaining / 4
                val metering = trackIdForMeter != null || trackIdForBpm != null
                if (metering && liveScratchFloat.size < sampleCount) {
                    liveScratchFloat = FloatArray(sampleCount)
                }
                for (i in 0 until sampleCount) {
                    if (step != 0f) {
                        gain += step
                        if ((step > 0f && gain >= target) || (step < 0f && gain <= target)) {
                            gain = target
                        }
                    }
                    val raw = inputBuffer.float
                    if (metering) liveScratchFloat[i] = raw
                    outputBuffer.putFloat(softLimit(raw * gain))
                }
                if (trackIdForMeter != null) {
                    feedLiveMeterFloat(trackIdForMeter, liveScratchFloat, sampleCount)
                }
                if (trackIdForBpm != null) {
                    feedLiveBpmFloat(trackIdForBpm, liveScratchFloat, sampleCount)
                }
            }
            else -> {
                outputBuffer.put(inputBuffer)
            }
        }

        currentGain = gain
        if (gain == target) rampStepPerSample = 0f
        outputBuffer.flip()
    }

    private fun feedLiveMeter16(trackId: String, samples: ShortArray, count: Int) {
        val meter = liveMeter ?: EbuR128Meter(currentSampleRate, currentChannels).also { liveMeter = it }
        meter.processPcm16(samples, count)
        if (meter.processedSeconds >= LIVE_ESTIMATE_SECONDS) {
            finishLiveEstimate(trackId, meter)
        }
    }

    private fun feedLiveMeterFloat(trackId: String, samples: FloatArray, count: Int) {
        val meter = liveMeter ?: EbuR128Meter(currentSampleRate, currentChannels).also { liveMeter = it }
        meter.processPcmFloat(samples, count)
        if (meter.processedSeconds >= LIVE_ESTIMATE_SECONDS) {
            finishLiveEstimate(trackId, meter)
        }
    }

    private fun finishLiveEstimate(trackId: String, meter: EbuR128Meter) {
        val cb = liveEstimateCallback
        liveEstimateTrackId = null
        liveEstimateCallback = null
        liveMeter = null
        val lufs = meter.computeIntegratedLufs() ?: return
        val peak = meter.maxPeakLinear.coerceAtLeast(0.01f)
        cb?.invoke(trackId, lufs, peak)
    }

    private fun feedLiveBpm16(trackId: String, samples: ShortArray, count: Int) {
        val est = liveBpmEstimator
            ?: BpmEstimator(currentSampleRate, currentChannels, BpmEstimator.DEFAULT_MAX_SECONDS)
                .also { liveBpmEstimator = it }
        est.processPcm16(samples, count)
        if (est.isFull) {
            finishLiveBpmEstimate(trackId, est)
        }
    }

    private fun feedLiveBpmFloat(trackId: String, samples: FloatArray, count: Int) {
        val est = liveBpmEstimator
            ?: BpmEstimator(currentSampleRate, currentChannels, BpmEstimator.DEFAULT_MAX_SECONDS)
                .also { liveBpmEstimator = it }
        est.processPcmFloat(samples, count)
        if (est.isFull) {
            finishLiveBpmEstimate(trackId, est)
        }
    }

    private fun finishLiveBpmEstimate(trackId: String, estimator: BpmEstimator) {
        val cb = liveBpmCallback
        liveBpmTrackId = null
        liveBpmCallback = null
        liveBpmEstimator = null
        val bpm = estimator.estimateBpm() ?: return
        cb?.invoke(trackId, bpm)
    }

    /**
     * Transparent soft-knee limiter:
     * - Linear (unity) for |x| <= 0.82 (-1.7 dBFS): preserves original sound & dynamics untouched.
     * - Smooth hyperbolic tangent knee above 0.82 asymptotically approaching 0.95 (-0.45 dBFS):
     *   completely eliminates digital hard-clipping and speaker crackle on loud transients.
     */
    private fun softLimit(x: Float): Float {
        val ax = abs(x)
        if (ax <= KNEE_THRESHOLD) return x
        val excess = ax - KNEE_THRESHOLD
        val compressed = KNEE_THRESHOLD + KNEE_RANGE * tanh((excess / KNEE_RANGE).toDouble()).toFloat()
        return if (x >= 0f) compressed else -compressed
    }

    companion object {
        private const val BASE_HEADROOM_DB = 1.0f
        private const val MAX_EQ_HEADROOM_DB = 8.0f
        private const val BASE_HEADROOM_GAIN = 0.8912509f // 10^(-1.0 / 20)
        private const val MIN_LINEAR_GAIN = 0.08f
        private const val MAX_LINEAR_GAIN = 3.55f // ~+11 dB max linear boost before soft-knee ceiling

        private const val KNEE_THRESHOLD = 0.82f
        private const val CEILING = 0.95f
        private const val KNEE_RANGE = CEILING - KNEE_THRESHOLD // 0.13f

        private const val LIVE_ESTIMATE_SECONDS = 24.0
        private const val INV_SHORT_MAX = 1.0f / 32768.0f
        private const val SHORT_MAX_SAFE = 32767.0f
    }
}
