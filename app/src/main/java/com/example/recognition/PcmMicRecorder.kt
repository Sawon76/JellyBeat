package com.example.recognition

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.sqrt

/**
 * In-memory 16 kHz mono 16-bit LE PCM recorder using Android's native [AudioRecord].
 *
 * - Never writes any audio or temp files to disk (max ~384 KB in RAM for 12 seconds).
 * - Emits live normalized RMS level (`0f..1f`) and elapsed seconds for the listening UI.
 * - Supports early-stop checkpoints (e.g., try matching at 5 s, then extend up to 12 s if no match).
 * - Always stops and releases the microphone in a `finally` block on completion, cancel, or error.
 */
object PcmMicRecorder {

    const val SAMPLE_RATE_HZ = 16_000
    const val BYTES_PER_SECOND = SAMPLE_RATE_HZ * 2 // 16-bit mono

    /**
     * Records up to [maxDurationSec] seconds of 16 kHz mono PCM in memory.
     *
     * Calls [onLevel] frequently with `(amplitude01, elapsedSeconds)`.
     * When [earlyCheckpointSec] is reached (default 5 s), invokes [shouldStopEarly] with the
     * PCM bytes captured so far; if it returns `true`, recording stops immediately.
     */
    @SuppressLint("MissingPermission")
    suspend fun recordWithEarlyCheckpoint(
        maxDurationSec: Int = 12,
        earlyCheckpointSec: Int = 5,
        onLevel: (amplitude01: Float, elapsedSec: Float) -> Unit = { _, _ -> },
        shouldStopEarly: suspend (pcmSoFar: ByteArray) -> Boolean = { false }
    ): ByteArray = withContext(Dispatchers.IO) {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val audioRecord = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBuf * 2
        )

        if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
            audioRecord.release()
            throw IllegalStateException("Microphone initialization failed")
        }

        val maxBytes = maxDurationSec * BYTES_PER_SECOND
        val checkpointBytes = earlyCheckpointSec * BYTES_PER_SECOND
        val pcmOut = ByteArrayOutputStream(maxBytes)
        val readBuf = ByteArray(2048) // 64 ms chunks at 16 kHz mono 16-bit
        var earlyChecked = false

        try {
            audioRecord.startRecording()
            while (currentCoroutineContext().isActive && pcmOut.size() < maxBytes) {
                val n = audioRecord.read(readBuf, 0, readBuf.size)
                if (n > 0) {
                    pcmOut.write(readBuf, 0, n)
                    val amp = computeNormalizedRms(readBuf, n)
                    val elapsed = pcmOut.size().toFloat() / BYTES_PER_SECOND.toFloat()
                    onLevel(amp, elapsed)

                    if (!earlyChecked && earlyCheckpointSec in 1 until maxDurationSec && pcmOut.size() >= checkpointBytes) {
                        earlyChecked = true
                        if (shouldStopEarly(pcmOut.toByteArray())) {
                            break
                        }
                    }
                } else if (n < 0) {
                    break
                }
            }
            pcmOut.toByteArray()
        } finally {
            runCatching {
                if (audioRecord.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    audioRecord.stop()
                }
            }
            runCatching { audioRecord.release() }
        }
    }

    private fun computeNormalizedRms(pcmLeBytes: ByteArray, length: Int): Float {
        val sampleCount = length / 2
        if (sampleCount <= 0) return 0f
        var sumSq = 0.0
        var i = 0
        while (i + 1 < length) {
            val lo = pcmLeBytes[i].toInt() and 0xFF
            val hi = pcmLeBytes[i + 1].toInt()
            val sample = (hi shl 8) or lo
            sumSq += (sample * sample).toDouble()
            i += 2
        }
        val rms = sqrt(sumSq / sampleCount)
        return (rms / 8000.0).toFloat().coerceIn(0f, 1f)
    }
}
