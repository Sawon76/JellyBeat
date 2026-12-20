package com.example.recognition

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import java.util.TreeMap
import java.util.zip.CRC32
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin

/**
 * Pure-Kotlin port of the Shazam acoustic signature generator (studied from SongRec & vibra).
 *
 * Pipeline (100% in-memory, zero temp files, deterministic):
 * 1. Input: 16 kHz mono signed 16-bit little-endian PCM (`ByteArray` or `ShortArray`).
 * 2. Sliding 2048-sample ring buffer advanced in 128-sample hops (8 ms), multiplied by a
 *    2048-point Hann window (`0.5 * (1 - cos(2*PI*(i+1)/2049))`).
 * 3. 2048-point radix-2 real FFT -> 1025 power bins `max((re^2 + im^2) / (1 << 17), 1e-10)`.
 * 4. Peak spreading across frequency `[0..+2]` and time `[-1, -3, -6]` into a 256-frame ring.
 * 5. Local-maximum peak extraction with parabolic frequency-bin interpolation into 4 bands:
 *    250-520 Hz, 520-1450 Hz, 1450-3500 Hz, 3500-5500 Hz.
 * 6. Binary `.sig` serialization (magic `0xcafe2580`, IEEE CRC-32, `0x94119c00`, sample-rate
 *    id `3 << 27`, band chunks `0x60030040 + band`) -> `data:audio/vnd.shazam.sig;base64,...`.
 */
object ShazamSignatureGenerator {

    const val SAMPLE_RATE = 16_000
    private const val FFT_SIZE = 2048
    private const val FFT_OUTPUT_SIZE = FFT_SIZE / 2 + 1 // 1025
    private const val HOP_SIZE = 128
    private const val RING_FRAMES = 256
    private const val MIN_POWER = 1e-10
    private const val POWER_SCALE = 1.0 / (1 shl 17)

    private val OTHER_OFFSETS = intArrayOf(
        -53, -45, 165, 172, 179, 186, 193,
        200, 214, 221, 228, 235, 242, 249
    )
    private val NEIGHBOR_OFFSETS = intArrayOf(-10, -7, -4, -3, 1, 2, 5, 8)
    private val SPREAD_TIME_OFFSETS = intArrayOf(-1, -3, -6)

    // Precomputed 2048-point Hann window matching vibra's kHannigMatrix (np.hanning(2050)[1:-1])
    private val hannWindow = DoubleArray(FFT_SIZE) { i ->
        0.5 * (1.0 - cos(2.0 * PI * (i + 1) / (FFT_SIZE + 1)))
    }

    // Precomputed bit-reversal & twiddle tables for fast 2048-point radix-2 FFT
    private val bitRev = IntArray(FFT_SIZE).also { table ->
        val bits = Integer.numberOfTrailingZeros(FFT_SIZE)
        for (i in 0 until FFT_SIZE) {
            table[i] = Integer.reverse(i) ushr (32 - bits)
        }
    }
    private val cosTable = DoubleArray(FFT_SIZE / 2) { k -> cos(-2.0 * PI * k / FFT_SIZE) }
    private val sinTable = DoubleArray(FFT_SIZE / 2) { k -> sin(-2.0 * PI * k / FFT_SIZE) }

    data class GeneratedSignature(
        val uri: String,
        val sampleMs: Int,
        val peakCount: Int
    )

    private data class FrequencyPeak(
        val fftPassNumber: Int,
        val peakMagnitude: Int,
        val correctedPeakFreqBin: Int
    )

    /**
     * Generates a deterministic Shazam signature URI from 16 kHz mono signed 16-bit LE PCM bytes.
     */
    fun generateFromPcm16kMono(pcm16kMono: ByteArray): GeneratedSignature {
        val sampleCount = pcm16kMono.size / 2
        val samples = ShortArray(sampleCount)
        val bb = ByteBuffer.wrap(pcm16kMono).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until sampleCount) {
            samples[i] = bb.short
        }
        return generateFromSamples(samples)
    }

    /**
     * Generates a deterministic Shazam signature URI from 16 kHz mono PCM [ShortArray] samples.
     */
    fun generateFromSamples(samples: ShortArray): GeneratedSignature {
        require(samples.size >= HOP_SIZE) { "Need at least $HOP_SIZE PCM samples at 16 kHz" }

        val samplesRing = ShortArray(FFT_SIZE)
        var samplesRingPos = 0

        val fftOutputs = Array(RING_FRAMES) { DoubleArray(FFT_OUTPUT_SIZE) }
        var fftOutputsPos = 0

        val spreadFfts = Array(RING_FRAMES) { DoubleArray(FFT_OUTPUT_SIZE) }
        var spreadFftsPos = 0
        var spreadFftsWritten = 0

        // Reusable scratch buffers for zero-GC-pressure FFT execution
        val fftReal = DoubleArray(FFT_SIZE)
        val fftImag = DoubleArray(FFT_SIZE)

        val bandPeaks = TreeMap<Int, MutableList<FrequencyPeak>>()
        var processedSamples = 0

        var offset = 0
        while (offset + HOP_SIZE <= samples.size) {
            // 1. Copy 128-sample hop into the 2048-sample ring buffer
            System.arraycopy(samples, offset, samplesRing, samplesRingPos, HOP_SIZE)
            samplesRingPos = (samplesRingPos + HOP_SIZE) % FFT_SIZE
            processedSamples += HOP_SIZE
            offset += HOP_SIZE

            // 2. Unwrap ring buffer chronologically & apply Hann window
            val tailLen = FFT_SIZE - samplesRingPos
            for (i in 0 until tailLen) {
                fftReal[i] = samplesRing[samplesRingPos + i].toDouble() * hannWindow[i]
                fftImag[i] = 0.0
            }
            for (i in 0 until samplesRingPos) {
                val dst = tailLen + i
                fftReal[dst] = samplesRing[i].toDouble() * hannWindow[dst]
                fftImag[dst] = 0.0
            }

            // 3. 2048-point radix-2 FFT & power spectrum
            computeFftInPlace(fftReal, fftImag)
            val currentFft = fftOutputs[fftOutputsPos]
            for (i in 0 until FFT_OUTPUT_SIZE) {
                val re = fftReal[i]
                val im = fftImag[i]
                val power = (re * re + im * im) * POWER_SCALE
                currentFft[i] = if (power < MIN_POWER) MIN_POWER else power
            }
            fftOutputsPos = (fftOutputsPos + 1) % RING_FRAMES

            // 4. Peak spreading
            val lastFft = fftOutputs[wrap(fftOutputsPos, -1, RING_FRAMES)]
            val spreadLast = spreadFfts[spreadFftsPos]
            System.arraycopy(lastFft, 0, spreadLast, 0, FFT_OUTPUT_SIZE)

            for (pos in 0 until FFT_OUTPUT_SIZE) {
                if (pos < FFT_OUTPUT_SIZE - 2) {
                    val m = max(spreadLast[pos], max(spreadLast[pos + 1], spreadLast[pos + 2]))
                    spreadLast[pos] = m
                }
                var maxVal = spreadLast[pos]
                for (formerOffset in SPREAD_TIME_OFFSETS) {
                    val former = spreadFfts[wrap(spreadFftsPos, formerOffset, RING_FRAMES)]
                    if (former[pos] > maxVal) {
                        maxVal = former[pos]
                    }
                    former[pos] = maxVal
                }
            }
            spreadFftsPos = (spreadFftsPos + 1) % RING_FRAMES
            spreadFftsWritten++

            // 5. Peak recognition once 47 frames have been accumulated
            if (spreadFftsWritten >= 47) {
                val fftMinus46 = fftOutputs[wrap(fftOutputsPos, -46, RING_FRAMES)]
                val fftMinus49 = spreadFfts[wrap(spreadFftsPos, -49, RING_FRAMES)]

                for (bin in 10 until (FFT_OUTPUT_SIZE - 8)) {
                    val centerVal = fftMinus46[bin]
                    if (centerVal >= (1.0 / 64.0) && centerVal >= fftMinus49[bin]) {
                        var maxNeighbor = 0.0
                        for (nOff in NEIGHBOR_OFFSETS) {
                            val v = fftMinus49[bin + nOff]
                            if (v > maxNeighbor) maxNeighbor = v
                        }
                        if (centerVal > maxNeighbor) {
                            var maxOther = maxNeighbor
                            for (oOff in OTHER_OFFSETS) {
                                val v = spreadFfts[wrap(spreadFftsPos, oOff, RING_FRAMES)][bin - 1]
                                if (v > maxOther) maxOther = v
                            }
                            if (centerVal > maxOther) {
                                val fftNumber = spreadFftsWritten - 46
                                val mag = ln(max(1.0 / 64.0, centerVal)) * 1477.3 + 6144.0
                                val magBefore = ln(max(1.0 / 64.0, fftMinus46[bin - 1])) * 1477.3 + 6144.0
                                val magAfter = ln(max(1.0 / 64.0, fftMinus46[bin + 1])) * 1477.3 + 6144.0

                                val variation1 = mag * 2.0 - magBefore - magAfter
                                if (variation1 == 0.0) continue
                                val variation2 = (magAfter - magBefore) * 32.0 / variation1
                                val correctedBin = bin * 64.0 + variation2
                                val freqHz = correctedBin * (SAMPLE_RATE.toDouble() / 2.0 / 1024.0 / 64.0)

                                val bandId = when {
                                    freqHz < 250.0 || freqHz > 5500.0 -> continue
                                    freqHz < 520.0 -> 0
                                    freqHz < 1450.0 -> 1
                                    freqHz < 3500.0 -> 2
                                    else -> 3
                                }
                                bandPeaks.getOrPut(bandId) { mutableListOf() }.add(
                                    FrequencyPeak(
                                        fftPassNumber = fftNumber,
                                        peakMagnitude = mag.toInt().coerceIn(0, 65535),
                                        correctedPeakFreqBin = correctedBin.toInt().coerceIn(0, 65535)
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

        val totalPeaks = bandPeaks.values.sumOf { it.size }
        val encodedUri = encodeSignatureBinary(processedSamples, bandPeaks)
        val sampleMs = ((processedSamples.toLong() * 1000L) / SAMPLE_RATE).toInt()
        return GeneratedSignature(uri = encodedUri, sampleMs = sampleMs, peakCount = totalPeaks)
    }

    private fun encodeSignatureBinary(
        numSamples: Int,
        bandPeaks: TreeMap<Int, MutableList<FrequencyPeak>>
    ): String {
        // 1. Serialize frequency band chunks
        val contents = ByteArrayOutputStream()
        for ((bandId, peaks) in bandPeaks) {
            val peakBuf = ByteArrayOutputStream()
            var lastPass = 0
            for (peak in peaks) {
                if (peak.fftPassNumber - lastPass >= 255) {
                    peakBuf.write(0xFF)
                    writeUInt32LE(peakBuf, peak.fftPassNumber)
                    lastPass = peak.fftPassNumber
                }
                peakBuf.write((peak.fftPassNumber - lastPass) and 0xFF)
                writeUInt16LE(peakBuf, peak.peakMagnitude)
                writeUInt16LE(peakBuf, peak.correctedPeakFreqBin)
                lastPass = peak.fftPassNumber
            }
            val peakBytes = peakBuf.toByteArray()
            writeUInt32LE(contents, 0x60030040 + bandId)
            writeUInt32LE(contents, peakBytes.size)
            contents.write(peakBytes)
            val pad = (4 - (peakBytes.size % 4)) % 4
            repeat(pad) { contents.write(0) }
        }
        val contentBytes = contents.toByteArray()

        // 2. Build 48-byte RawSignatureHeader + 8-byte subheader + contents
        val totalLen = 48 + 8 + contentBytes.size
        val buf = ByteBuffer.allocate(totalLen).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(0xCAFE2580.toInt())                                    // magic1 (0..3)
        buf.putInt(0)                                                     // crc32 placeholder (4..7)
        buf.putInt(contentBytes.size + 8)                                 // size_minus_header (8..11)
        buf.putInt(0x94119C00.toInt())                                    // magic2 (12..15)
        buf.putInt(0); buf.putInt(0); buf.putInt(0)                       // void1[3] (16..27)
        buf.putInt(3 shl 27)                                              // shifted_sample_rate_id (16 kHz) (28..31)
        buf.putInt(0); buf.putInt(0)                                      // void2[2] (32..39)
        buf.putInt((numSamples + SAMPLE_RATE * 0.24).toInt())             // number_samples_plus_divided_sample_rate (40..43)
        buf.putInt((15 shl 19) + 0x40000)                                 // fixed_value (44..47)
        buf.putInt(0x40000000)                                            // subheader tag (48..51)
        buf.putInt(contentBytes.size + 8)                                 // subheader size (52..55)
        buf.put(contentBytes)

        val rawBytes = buf.array()
        // 3. Compute IEEE CRC-32 over bytes [8..end] and write at offset 4
        val crc = CRC32().apply { update(rawBytes, 8, rawBytes.size - 8) }.value.toInt()
        ByteBuffer.wrap(rawBytes, 4, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(crc)

        val b64 = Base64.getEncoder().encodeToString(rawBytes)
        return "data:audio/vnd.shazam.sig;base64,$b64"
    }

    private fun computeFftInPlace(real: DoubleArray, imag: DoubleArray) {
        for (i in 0 until FFT_SIZE) {
            val j = bitRev[i]
            if (j > i) {
                val tr = real[i]; real[i] = real[j]; real[j] = tr
                val ti = imag[i]; imag[i] = imag[j]; imag[j] = ti
            }
        }
        var size = 2
        while (size <= FFT_SIZE) {
            val half = size ushr 1
            val step = FFT_SIZE / size
            var i = 0
            while (i < FFT_SIZE) {
                var k = 0
                for (j in 0 until half) {
                    val wr = cosTable[k]
                    val wi = sinTable[k]
                    val idx1 = i + j
                    val idx2 = idx1 + half
                    val tr = wr * real[idx2] - wi * imag[idx2]
                    val ti = wr * imag[idx2] + wi * real[idx2]
                    real[idx2] = real[idx1] - tr
                    imag[idx2] = imag[idx1] - ti
                    real[idx1] += tr
                    imag[idx1] += ti
                    k += step
                }
                i += size
            }
            size = size shl 1
        }
    }

    private fun wrap(position: Int, offset: Int, size: Int): Int {
        var idx = (position + offset) % size
        if (idx < 0) idx += size
        return idx
    }

    private fun writeUInt16LE(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
    }

    private fun writeUInt32LE(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write((value ushr 16) and 0xFF)
        out.write((value ushr 24) and 0xFF)
    }
}
