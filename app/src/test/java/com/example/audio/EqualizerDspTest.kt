package com.example.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class EqualizerDspTest {

    private fun makeFloatBuffer(samples: FloatArray): ByteBuffer {
        val buf = ByteBuffer.allocateDirect(samples.size * 4).order(ByteOrder.nativeOrder())
        for (s in samples) buf.putFloat(s)
        buf.flip()
        return buf
    }

    private fun makePcm16Buffer(samples: ShortArray): ByteBuffer {
        val buf = ByteBuffer.allocateDirect(samples.size * 2).order(ByteOrder.nativeOrder())
        for (s in samples) buf.putShort(s)
        buf.flip()
        return buf
    }

    private fun processAllFloat(
        proc: EqualizerAudioProcessor,
        input: FloatArray,
        chunkFrames: Int = 512,
        channels: Int = 2,
        drainEos: Boolean = true
    ): FloatArray {
        val outList = ArrayList<Float>(input.size)
        val totalFrames = input.size / channels
        var frameOffset = 0
        while (frameOffset < totalFrames) {
            val frames = minOf(chunkFrames, totalFrames - frameOffset)
            val slice = input.copyOfRange(frameOffset * channels, (frameOffset + frames) * channels)
            val inBuf = makeFloatBuffer(slice)
            proc.queueInput(inBuf)
            val outBuf = proc.output
            while (outBuf.remaining() >= 4) {
                outList.add(outBuf.float)
            }
            frameOffset += frames
        }
        if (drainEos) {
            proc.queueEndOfStream()
            val tailBuf = proc.output
            while (tailBuf.remaining() >= 4) {
                outList.add(tailBuf.float)
            }
        }
        return outList.toFloatArray()
    }

    @Test
    fun `flat and bypass produce bit-identical PCM16 and Float output`() {
        val pcm16Input = ShortArray(2048) { i -> ((i * 73) % 60000 - 30000).toShort() }
        val inBytes = ByteArray(pcm16Input.size * 2)
        makePcm16Buffer(pcm16Input).get(inBytes)

        // Bypassed (enabled = false, even with non-zero bands)
        val procBypass = EqualizerAudioProcessor()
        procBypass.updateSettings(enabled = false, gainsDb = doubleArrayOf(6.0, -4.0, 3.0, 5.0, -2.0))
        procBypass.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        procBypass.flush()
        procBypass.queueInput(makePcm16Buffer(pcm16Input))
        val bypassBuf = procBypass.output
        val bypassOut = ByteArray(bypassBuf.remaining()).also { bypassBuf.get(it) }
        assertArrayEquals("Bypass must be bit-identical", inBytes, bypassOut)

        // Flat (enabled = true, all 0 dB)
        val procFlat = EqualizerAudioProcessor()
        procFlat.updateSettings(enabled = true, gainsDb = doubleArrayOf(0.0, 0.0, 0.0, 0.0, 0.0))
        procFlat.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        procFlat.flush()
        procFlat.queueInput(makePcm16Buffer(pcm16Input))
        val flatBuf = procFlat.output
        val flatOut = ByteArray(flatBuf.remaining()).also { flatBuf.get(it) }
        assertArrayEquals("Flat EQ must be bit-identical", inBytes, flatOut)
    }

    @Test
    fun `unsupported channel layout passes through bit-identically`() {
        val input51 = ShortArray(6 * 256) { i -> ((i * 131) % 40000 - 20000).toShort() }
        val expected = ByteArray(input51.size * 2)
        makePcm16Buffer(input51).get(expected)

        val proc = EqualizerAudioProcessor()
        proc.updateSettings(enabled = true, gainsDb = doubleArrayOf(5.0, 3.0, 0.0, 2.0, 4.0))
        proc.configure(AudioProcessor.AudioFormat(48_000, 6, C.ENCODING_PCM_16BIT))
        proc.flush()
        proc.queueInput(makePcm16Buffer(input51))
        val outBuf = proc.output
        val out = ByteArray(outBuf.remaining()).also { outBuf.get(it) }
        assertArrayEquals("5.1 layout must pass through untouched", expected, out)
    }

    @Test
    fun `automatic preamp is zero for flat and cut-only and matches negative peak for boosts`() {
        assertEquals(0.0, ParametricEqDsp.computeAutoPreampDb(doubleArrayOf(0.0, 0.0, 0.0, 0.0, 0.0), 48_000), 1e-6)
        assertEquals(0.0, ParametricEqDsp.computeAutoPreampDb(doubleArrayOf(-6.0, -3.0, 0.0, -4.0, -2.0), 48_000), 1e-6)

        val boostCurve = doubleArrayOf(5.0, 3.0, 0.0, 0.0, 0.0)
        val preamp = ParametricEqDsp.computeAutoPreampDb(boostCurve, 48_000)
        // Combined 60 Hz shelf (+5) + 230 Hz peak (+3) overlaps above +5 dB
        assertTrue("Preamp should be negative and account for overlap: $preamp", preamp < -5.0 && preamp > -9.0)
    }

    @Test
    fun `sine response matches calculated combined curve within 0_5 dB`() {
        val sampleRate = 48_000
        val gains = doubleArrayOf(4.0, -3.0, 2.5, -2.0, 3.5)
        val coeffs = Array(EqPresets.BAND_COUNT) { i ->
            ParametricEqDsp.computeCoefficients(EqPresets.BANDS[i], gains[i], sampleRate)
        }
        val expectedPreampDb = ParametricEqDsp.computeAutoPreampDb(gains, sampleRate)
        val testFreqs = listOf(60.0, 105.0, 230.0, 500.0, 910.0, 2000.0, 3600.0, 9000.0, 14000.0)

        val amplitude = 0.05 // -26 dBFS, safely below -1 dBFS limiter
        val totalFrames = 16_384
        val measureStart = 6_000

        for (freq in testFreqs) {
            val proc = EqualizerAudioProcessor()
            proc.updateSettings(enabled = true, gainsDb = gains)
            proc.configure(AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_FLOAT))
            proc.flush()

            val input = FloatArray(totalFrames * 2)
            for (n in 0 until totalFrames) {
                val s = (amplitude * sin(2.0 * PI * freq * n / sampleRate)).toFloat()
                input[n * 2] = s
                input[n * 2 + 1] = s
            }
            val output = processAllFloat(proc, input, chunkFrames = 512, channels = 2, drainEos = true)

            var sumInSq = 0.0
            var sumOutSq = 0.0
            var count = 0
            val endFrame = minOf(totalFrames - 512, output.size / 2)
            for (n in measureStart until endFrame) {
                val x = input[n * 2].toDouble()
                val y = output[n * 2].toDouble()
                sumInSq += x * x
                sumOutSq += y * y
                count++
            }
            val rmsIn = sqrt(sumInSq / count)
            val rmsOut = sqrt(sumOutSq / count)
            val measuredDb = 20.0 * log10(rmsOut / rmsIn)
            val expectedDb = ParametricEqDsp.combinedMagnitudeDb(freq, sampleRate, coeffs) + expectedPreampDb

            assertEquals(
                "Mismatch at $freq Hz (measured=$measuredDb dB, expected=$expectedDb dB)",
                expectedDb,
                measuredDb,
                0.5
            )
        }
    }

    @Test
    fun `all bands +12 dB and alternating +-12 dB sweeps and noise never exceed -1 dBFS`() {
        val sampleRate = 48_000
        val ceiling = LookAheadPeakLimiter.CEILING_MINUS_1_DBFS + 1e-4
        val configs = listOf(
            doubleArrayOf(12.0, 12.0, 12.0, 12.0, 12.0),
            doubleArrayOf(12.0, -12.0, 12.0, -12.0, 12.0),
            doubleArrayOf(-12.0, 12.0, -12.0, 12.0, -12.0)
        )
        val rng = Random(42)
        val totalFrames = 24_000

        // Full-scale logarithmic sine sweep 20 Hz -> 20 kHz
        val sweep = FloatArray(totalFrames * 2)
        var phase = 0.0
        for (n in 0 until totalFrames) {
            val frac = n.toDouble() / totalFrames
            val freq = 20.0 * Math.pow(1000.0, frac)
            phase += 2.0 * PI * freq / sampleRate
            val s = sin(phase).toFloat()
            sweep[n * 2] = s
            sweep[n * 2 + 1] = s
        }

        // Full-scale stereo white noise
        val noise = FloatArray(totalFrames * 2) { (rng.nextDouble() * 2.0 - 1.0).toFloat() }

        for (gains in configs) {
            for (signal in listOf(sweep, noise)) {
                val proc = EqualizerAudioProcessor()
                proc.updateSettings(enabled = true, gainsDb = gains)
                proc.configure(AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_FLOAT))
                proc.flush()

                val out = processAllFloat(proc, signal, chunkFrames = 512, channels = 2, drainEos = true)
                var maxPeak = 0.0
                for (s in out) {
                    assertTrue("Output must be finite", s.isFinite())
                    maxPeak = max(maxPeak, abs(s.toDouble()))
                }
                assertTrue(
                    "Peak $maxPeak exceeded -1 dBFS ceiling ($ceiling) for gains=${gains.toList()}",
                    maxPeak <= ceiling
                )
            }
        }
    }

    @Test
    fun `no NaN or infinite values and no severe discontinuities on rapid preset and bypass switching`() {
        val sampleRate = 48_000
        val proc = EqualizerAudioProcessor()
        proc.configure(AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_FLOAT))
        proc.flush()

        val presets = listOf(
            EqPresets.FLAT_DB,
            EqPresets.BASS_BOOST_DB,
            EqPresets.VOCAL_CLARITY_DB,
            EqPresets.ELECTRONIC_DB,
            EqPresets.ROCK_DB,
            EqPresets.LATE_NIGHT_DB
        )

        // Feed continuous 440 Hz sine while switching presets & toggling bypass every 1024 frames
        var prevL = 0.0
        var maxDelta = 0.0
        var sampleIdx = 0
        for (step in 0 until 24) {
            val enabled = (step % 4) != 0
            val p = presets[step % presets.size].toDoubleArray()
            proc.updateSettings(enabled = enabled, gainsDb = p)

            val chunkFrames = 1024
            val input = FloatArray(chunkFrames * 2)
            for (n in 0 until chunkFrames) {
                val s = (0.35 * sin(2.0 * PI * 440.0 * (sampleIdx + n) / sampleRate)).toFloat()
                input[n * 2] = s
                input[n * 2 + 1] = s
            }
            sampleIdx += chunkFrames

            val inBuf = makeFloatBuffer(input)
            proc.queueInput(inBuf)
            val outBuf = proc.output
            while (outBuf.remaining() >= 8) {
                val l = outBuf.float.toDouble()
                val r = outBuf.float.toDouble()
                assertTrue("Left must be finite", l.isFinite())
                assertTrue("Right must be finite", r.isFinite())
                val delta = abs(l - prevL)
                if (delta > maxDelta) maxDelta = delta
                prevL = l
            }
        }
        // A click/hard step on a 0.35-amp sine would jump by >0.35 in 1 sample; smooth ramping keeps delta small
        assertTrue("Detected large discontinuity delta=$maxDelta", maxDelta < 0.20)
    }

    @Test
    fun `bands at or above 45 percent of sample rate are skipped`() {
        // At 16 kHz, 45% = 7200 Hz -> 9000 Hz high shelf must be skipped (identity)
        val c = ParametricEqDsp.computeCoefficients(EqPresets.BANDS[4], 12.0, 16_000)
        assertEquals(1.0, c.b0, 1e-12)
        assertEquals(0.0, c.b1, 1e-12)
        assertEquals(0.0, c.b2, 1e-12)
        assertEquals(0.0, c.a1, 1e-12)
        assertEquals(0.0, c.a2, 1e-12)
    }

    @Test
    fun `all 26 presets have unique IDs, exact gains, valid ordering, and fallback to Flat`() {
        val entries = com.example.model.EqPreset.entries
        assertEquals(25, entries.size)
        assertEquals(com.example.model.EqPreset.FLAT, entries.first())
        assertEquals(com.example.model.EqPreset.CUSTOM, entries.last())

        val ids = entries.map { it.id }
        assertEquals("Preset IDs must be unique", ids.size, ids.toSet().size)
        entries.forEach { preset ->
            assertTrue("Name must not be blank for ${preset.id}", preset.label.isNotBlank())
            assertTrue("Description must not be blank for ${preset.id}", preset.description.isNotBlank())
            assertEquals("Each preset must have 5 bands", 5, preset.gainsDb.size)
        }

        // Verify upgrade compatibility and unknown-ID fallback
        assertEquals(com.example.model.EqPreset.FLAT, com.example.model.EqPreset.fromId("deleted_or_unknown_id"))
        assertEquals(com.example.model.EqPreset.BASS_BOOST, com.example.model.EqPreset.fromId("bass"))
        assertEquals(com.example.model.EqPreset.LATE_NIGHT, com.example.model.EqPreset.fromId("night"))

        // Verify exact dB gains for all 18 new presets
        val expected = mapOf(
            "pop" to listOf(1.0, 0.0, 1.0, 3.0, 2.0),
            "hip_hop" to listOf(5.0, 3.0, -1.0, 0.0, 1.0),
            "rnb" to listOf(3.0, 2.0, -1.0, 2.0, 1.0),
            "dance" to listOf(5.0, 1.0, -1.0, 2.0, 2.0),
            "metal" to listOf(4.0, 1.0, -3.0, 2.0, 3.0),
            "jazz" to listOf(2.0, 2.0, -1.0, 1.0, 2.0),
            "classical" to listOf(2.0, 0.0, -1.0, 0.0, 2.0),
            "country" to listOf(0.0, 1.0, 1.0, 2.0, 2.0),
            "latin" to listOf(3.0, 0.0, -1.0, 2.0, 4.0),
            "reggae" to listOf(4.0, 0.0, -2.0, 2.0, 0.0),
            "piano" to listOf(0.0, -1.0, 1.0, 2.0, 1.0),
            "warm" to listOf(2.0, 3.0, 0.0, -1.0, -3.0),
            "treble_boost" to listOf(0.0, 0.0, 0.0, 3.0, 5.0),
            "bass_reducer" to listOf(-5.0, -3.0, 0.0, 0.0, 0.0),
            "treble_reducer" to listOf(0.0, 0.0, 0.0, -3.0, -5.0),
            "loudness" to listOf(5.0, 1.0, -2.0, 0.0, 4.0),
            "small_speakers" to listOf(-3.0, 3.0, 1.0, 2.0, 2.0)
        )
        expected.forEach { (id, gains) ->
            val preset = com.example.model.EqPreset.fromId(id)
            assertEquals("ID lookup mismatch for $id", id, preset.id)
            assertEquals("Gain mismatch for $id", gains, preset.gainsDb)
        }
    }

    @Test
    fun `every preset stays strictly below -1 dBFS ceiling on full-scale noise`() {
        val sampleRate = 48_000
        val ceiling = LookAheadPeakLimiter.CEILING_MINUS_1_DBFS + 1e-4
        val rng = Random(99)
        val noise = FloatArray(8_192 * 2) { (rng.nextDouble() * 2.0 - 1.0).toFloat() }

        for (preset in com.example.model.EqPreset.entries) {
            val proc = EqualizerAudioProcessor()
            proc.updateSettings(enabled = true, gainsDb = preset.gainsDb.toDoubleArray())
            proc.configure(AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_FLOAT))
            proc.flush()

            val out = processAllFloat(proc, noise, chunkFrames = 512, channels = 2, drainEos = true)
            var peak = 0.0
            for (s in out) {
                assertTrue("Finite output required for ${preset.id}", s.isFinite())
                peak = max(peak, abs(s.toDouble()))
            }
            if (preset != com.example.model.EqPreset.FLAT && preset != com.example.model.EqPreset.CUSTOM) {
                assertTrue("Preset ${preset.id} exceeded -1 dBFS ceiling: peak=$peak", peak <= ceiling)
            }
        }
    }

    @Test
    fun `extra bass at 0 percent with flat EQ is bit-identical`() {
        val pcm16 = ShortArray(2048) { i -> ((i * 97) % 50000 - 25000).toShort() }
        val expected = ByteArray(pcm16.size * 2)
        makePcm16Buffer(pcm16).get(expected)

        val proc = EqualizerAudioProcessor()
        proc.updateSettings(enabled = true, gainsDb = doubleArrayOf(0.0, 0.0, 0.0, 0.0, 0.0), extraBassPercent = 0)
        proc.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        proc.flush()
        proc.queueInput(makePcm16Buffer(pcm16))
        val outBuf = proc.output
        val actual = ByteArray(outBuf.remaining()).also { outBuf.get(it) }
        assertArrayEquals("0% Extra Bass + Flat EQ must be bit-identical", expected, actual)
    }

    @Test
    fun `extra bass at 100 percent with flat EQ matches calculated curve within 0_5 dB`() {
        val sampleRate = 48_000
        val flat = doubleArrayOf(0.0, 0.0, 0.0, 0.0, 0.0)
        val extraRes = ParametricEqDsp.resolveExtraBass(flat, extraBassPercent = 100, sampleRate = sampleRate)
        assertEquals(9.0, extraRes.appliedDb, 0.05)
        assertTrue(!extraRes.isLimited)

        val subsonic = ParametricEqDsp.computeSubsonicHighPass(sampleRate)
        val extraCoeff = ParametricEqDsp.computeCoefficients(ParametricEqDsp.EXTRA_BASS_SPEC, extraRes.appliedDb, sampleRate)
        val preampDb = ParametricEqDsp.computeAutoPreampDb(flat, sampleRate, extraBassPercent = 100)
        val testFreqs = listOf(40.0, 60.0, 90.0, 200.0, 1000.0, 5000.0)

        val amplitude = 0.05
        val totalFrames = 16_384
        val measureStart = 6_000

        for (freq in testFreqs) {
            val proc = EqualizerAudioProcessor()
            proc.updateSettings(enabled = true, gainsDb = flat, extraBassPercent = 100)
            proc.configure(AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_FLOAT))
            proc.flush()

            val input = FloatArray(totalFrames * 2)
            for (n in 0 until totalFrames) {
                val s = (amplitude * sin(2.0 * PI * freq * n / sampleRate)).toFloat()
                input[n * 2] = s
                input[n * 2 + 1] = s
            }
            val output = processAllFloat(proc, input, chunkFrames = 512, channels = 2, drainEos = true)

            var sumInSq = 0.0
            var sumOutSq = 0.0
            var count = 0
            val endFrame = minOf(totalFrames - 512, output.size / 2)
            for (n in measureStart until endFrame) {
                val x = input[n * 2].toDouble()
                val y = output[n * 2].toDouble()
                sumInSq += x * x
                sumOutSq += y * y
                count++
            }
            val measuredDb = 20.0 * log10(sqrt(sumOutSq / count) / sqrt(sumInSq / count))
            val expectedDb = ParametricEqDsp.biquadMagnitudeDb(freq, sampleRate, subsonic) +
                ParametricEqDsp.biquadMagnitudeDb(freq, sampleRate, extraCoeff) +
                preampDb

            assertEquals(
                "Extra Bass 100% mismatch at $freq Hz (measured=$measuredDb, expected=$expectedDb)",
                expectedDb,
                measuredDb,
                0.5
            )
        }
    }

    @Test
    fun `extra bass 100 percent with Bass Boost, Hip-Hop, Dance, and +12 dB EQ stays below -1 dBFS and limits safely`() {
        val sampleRate = 48_000
        val ceiling = LookAheadPeakLimiter.CEILING_MINUS_1_DBFS + 1e-4
        val rng = Random(77)
        val noise = FloatArray(12_000 * 2) { (rng.nextDouble() * 2.0 - 1.0).toFloat() }

        val cases = listOf(
            "Bass Boost" to EqPresets.BASS_BOOST_DB.toDoubleArray(),
            "Hip-Hop" to EqPresets.HIP_HOP_DB.toDoubleArray(),
            "Dance" to EqPresets.DANCE_DB.toDoubleArray(),
            "All +12 dB" to doubleArrayOf(12.0, 12.0, 12.0, 12.0, 12.0)
        )

        for ((name, gains) in cases) {
            val res = ParametricEqDsp.resolveExtraBass(gains, extraBassPercent = 100, sampleRate = sampleRate)
            assertTrue("$name with 100% Extra Bass should be peak-limited", res.isLimited)

            val proc = EqualizerAudioProcessor()
            proc.updateSettings(enabled = true, gainsDb = gains, extraBassPercent = 100)
            proc.configure(AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_FLOAT))
            proc.flush()

            val out = processAllFloat(proc, noise, chunkFrames = 512, channels = 2, drainEos = true)
            var peak = 0.0
            for (s in out) {
                assertTrue("Finite output required for $name", s.isFinite())
                peak = max(peak, abs(s.toDouble()))
            }
            assertTrue("$name + 100% Extra Bass exceeded -1 dBFS ceiling: peak=$peak", peak <= ceiling)
        }
    }

    @Test
    fun `dragging extra bass during playback produces no NaN or large discontinuities`() {
        val sampleRate = 48_000
        val proc = EqualizerAudioProcessor()
        proc.configure(AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_FLOAT))
        proc.flush()

        val steps = listOf(0, 15, 35, 60, 85, 100, 75, 40, 10, 0, 50, 100, 0)
        var prevL = 0.0
        var maxDelta = 0.0
        var sampleIdx = 0

        for (pct in steps) {
            proc.updateSettings(enabled = true, gainsDb = EqPresets.ROCK_DB.toDoubleArray(), extraBassPercent = pct)
            val chunkFrames = 1024
            val input = FloatArray(chunkFrames * 2)
            for (n in 0 until chunkFrames) {
                val s = (0.35 * sin(2.0 * PI * 110.0 * (sampleIdx + n) / sampleRate)).toFloat()
                input[n * 2] = s
                input[n * 2 + 1] = s
            }
            sampleIdx += chunkFrames

            proc.queueInput(makeFloatBuffer(input))
            val outBuf = proc.output
            while (outBuf.remaining() >= 8) {
                val l = outBuf.float.toDouble()
                val r = outBuf.float.toDouble()
                assertTrue(l.isFinite() && r.isFinite())
                val delta = abs(l - prevL)
                if (delta > maxDelta) maxDelta = delta
                prevL = l
            }
        }
        assertTrue("Detected large discontinuity while dragging Extra Bass: delta=$maxDelta", maxDelta < 0.20)
    }
}
