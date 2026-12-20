package com.example.audio

import com.example.model.RepeatMode
import com.example.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.charset.StandardCharsets
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.sin

class LoudnessNormalizerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun gainCalculation_matchesTargetMinusMeasured() {
        // Loud track (-8 LUFS) -> -6 dB at Normal (-14 LUFS) target
        val loudGain = LoudnessNormalizerService.computeSafeGainDb(
            measuredLufs = -8.0f,
            peakLinear = 0.95f,
            targetLufs = LoudnessTargetLevel.NORMAL.targetLufs
        )
        assertEquals(-6.0f, loudGain, 0.05f)

        // Quiet track (-20 LUFS) with low peak (0.25 ~= -12 dBFS) -> +6 dB boost allowed
        val quietGain = LoudnessNormalizerService.computeSafeGainDb(
            measuredLufs = -20.0f,
            peakLinear = 0.25f,
            targetLufs = LoudnessTargetLevel.NORMAL.targetLufs
        )
        assertEquals(6.0f, quietGain, 0.05f)

        // Quiet (-18 LUFS) target on -14 LUFS track -> -4 dB
        val quietTargetGain = LoudnessNormalizerService.computeSafeGainDb(
            measuredLufs = -14.0f,
            peakLinear = 0.90f,
            targetLufs = LoudnessTargetLevel.QUIET.targetLufs
        )
        assertEquals(-4.0f, quietTargetGain, 0.05f)
    }

    @Test
    fun clippingProtection_capsPositiveGainSoPeakPlusGainNeverExceedsMinus1Dbfs() {
        // Quiet integrated loudness (-22 LUFS) would want +8 dB at -14 LUFS target,
        // but peak is 0.707 (-3.01 dBFS), so max safe gain is (-1.0 - (-3.01)) = +2.01 dB.
        val peak = 0.70710678f
        val gain = LoudnessNormalizerService.computeSafeGainDb(
            measuredLufs = -22.0f,
            peakLinear = peak,
            targetLufs = -14.0f
        )
        val peakDbfs = (20.0 * log10(peak.toDouble())).toFloat()
        assertTrue("Expected peak + gain <= -1.0 dBFS, got ${peakDbfs + gain}", peakDbfs + gain <= -0.99f)
        assertEquals(2.01f, gain, 0.08f)
    }

    @Test
    fun ebuR128Meter_measures1kHzSineAndHandlesSilenceSafely() {
        val sampleRate = 48_000
        val meter = EbuR128Meter(sampleRate = sampleRate, channels = 2)
        // Generate 2 seconds of stereo 1 kHz sine at -14 dBFS peak (amplitude ~0.2)
        val amp = 0.2
        val totalFrames = sampleRate * 2
        val pcm = ShortArray(totalFrames * 2)
        for (i in 0 until totalFrames) {
            val s = (sin(2.0 * PI * 1000.0 * i / sampleRate) * amp * 32767.0).toInt().toShort()
            pcm[i * 2] = s
            pcm[i * 2 + 1] = s
        }
        meter.processPcm16(pcm, pcm.size)
        val lufs = meter.computeIntegratedLufs()
        assertNotNull(lufs)
        // Stereo 1 kHz sine at amplitude 0.2 has RMS ~0.1414 per channel -> sum of 2 channels ~ -14.6 LUFS
        assertTrue("Expected reasonable LUFS near -14.6, got $lufs", lufs!! in -17.0f..-12.0f)
        assertEquals(0.2f, meter.maxPeakLinear, 0.01f)

        // Pure silence returns null (neutral gain, no NaN)
        val silentMeter = EbuR128Meter(sampleRate = sampleRate, channels = 2)
        silentMeter.processPcm16(ShortArray(sampleRate * 2), sampleRate * 2)
        assertNull(silentMeter.computeIntegratedLufs())
        assertEquals(0f, LoudnessNormalizerService.computeSafeGainDb(-80f, 0.0f, -14f), 0.001f)
    }

    @Test
    fun tagReader_parsesReplayGainAndR128Tags() {
        val header = "ID3\u0003\u0000TXXX\u0000REPLAYGAIN_TRACK_GAIN\u0000-5.50 dB\u0000REPLAYGAIN_ALBUM_GAIN\u0000-4.20 dB\u0000REPLAYGAIN_TRACK_PEAK\u00000.912"
            .toByteArray(StandardCharsets.ISO_8859_1)
        val parsed = LoudnessTagReader.parseTagsFromBytes(header)
        assertNotNull(parsed)
        // ReplayGain reference is -18 LUFS -> -5.50 dB gain means track is -12.5 LUFS
        assertEquals(-12.5f, parsed!!.trackLufs!!, 0.05f)
        assertEquals(-13.8f, parsed.albumLufs!!, 0.05f)
        assertEquals(0.912f, parsed.trackPeakLinear!!, 0.002f)

        val r128Header = "OpusTags\u0000R128_TRACK_GAIN=-512\u0000".toByteArray(StandardCharsets.ISO_8859_1)
        val parsedR128 = LoudnessTagReader.parseTagsFromBytes(r128Header)
        assertNotNull(parsedR128)
        // -512 / 256 = -2.0 dB relative to -23 LUFS -> track is -21 LUFS
        assertEquals(-21.0f, parsedR128!!.trackLufs!!, 0.05f)
    }

    @Test
    fun gainCache_lruEvictionFingerprintInvalidationAndCompactSize() {
        val file = File(tempFolder.root, "loudness_cache.bin")
        val cache = LoudnessGainCache(file, maxEntries = 3)

        val fp1 = LoudnessGainCache.computeFileFingerprint(1000L, 5000L)
        cache.put("s1", LoudnessCacheEntry(-12f, 0.9f, Float.NaN, fp1))
        cache.put("s2", LoudnessCacheEntry(-14f, 0.8f, Float.NaN, 0L))
        cache.put("s3", LoudnessCacheEntry(-16f, 0.7f, Float.NaN, 0L))

        // Touch s1 so s2 becomes least-recently-used
        assertNotNull(cache.get("s1", fp1))
        // Adding s4 must evict s2
        cache.put("s4", LoudnessCacheEntry(-10f, 0.95f, Float.NaN, 0L))

        assertEquals(3, cache.size())
        assertNull(cache.get("s2"))
        assertNotNull(cache.get("s1", fp1))
        assertNotNull(cache.get("s4"))

        // Changed file fingerprint invalidates s1
        val changedFp = LoudnessGainCache.computeFileFingerprint(1024L, 6000L)
        assertNull(cache.get("s1", changedFp))

        // Verify compact storage budget: 29 bytes/entry * 10,000 entries < 300 KB
        val bulkFile = File(tempFolder.root, "bulk_cache.bin")
        val bulkCache = LoudnessGainCache(bulkFile, maxEntries = 20_000)
        for (i in 0 until 10_000) {
            bulkCache.put("track_$i", LoudnessCacheEntry(-14f, 0.9f), persist = false)
        }
        bulkCache.flush()
        assertTrue("Expected < 300 KB for 10,000 songs, got ${bulkFile.length()} bytes", bulkFile.length() < 300_000L)
    }

    @Test
    fun lookAheadQueue_followsNormalRepeatAndShuffleOrder() {
        val q = (0..5).map { Track(id = "t$it", title = "Song $it", artist = "Artist", album = "Album A") }

        // Normal sequential from index 1 -> [t1, t2, t3, t4]
        val seq = LoudnessNormalizerService.computeLookAheadTracks(q, 1, RepeatMode.OFF, shuffleEnabled = false)
        assertEquals(listOf("t1", "t2", "t3", "t4"), seq.map { it.id })

        // Repeat ONE -> only current track [t1]
        val repOne = LoudnessNormalizerService.computeLookAheadTracks(q, 1, RepeatMode.ONE, shuffleEnabled = false)
        assertEquals(listOf("t1"), repOne.map { it.id })

        // Repeat ALL at end of queue (index 4) -> wraps to t0, t1
        val repAll = LoudnessNormalizerService.computeLookAheadTracks(q, 4, RepeatMode.ALL, shuffleEnabled = false)
        assertEquals(listOf("t4", "t5", "t0", "t1"), repAll.map { it.id })

        // Shuffle with plannedShuffleNextIndex = 5 -> t5 is prioritized right after current t1
        val shuf = LoudnessNormalizerService.computeLookAheadTracks(
            q, 1, RepeatMode.OFF, shuffleEnabled = true, plannedShuffleNextIndex = 5, lookAheadCount = 3
        )
        assertEquals("t1", shuf[0].id)
        assertEquals("t5", shuf[1].id)
        assertEquals(4, shuf.size)
    }

    @Test
    fun albumMode_averagesContiguousAlbumTracks() {
        val q = listOf(
            Track(id = "a1", title = "Intro", artist = "Band", album = "Dark Side"),
            Track(id = "a2", title = "Main", artist = "Band", album = "Dark Side"),
            Track(id = "other", title = "Single", artist = "Other", album = "Other")
        )
        val data = mapOf(
            "a1" to TrackLoudnessData("a1", measuredLufs = -20.0f, peakLinear = 0.4f),
            "a2" to TrackLoudnessData("a2", measuredLufs = -10.0f, peakLinear = 0.9f),
            "other" to TrackLoudnessData("other", measuredLufs = -6.0f, peakLinear = 0.95f)
        )
        // Average of Dark Side = (-20 + -10) / 2 = -15 LUFS -> at -14 LUFS target, gain = +1.0 dB
        // (preserving quiet Intro's relative dynamics instead of boosting it +6 dB!)
        val introGain = LoudnessNormalizerService.computeAlbumGainDb(q[0], q, 0, -14.0f, data)
        assertNotNull(introGain)
        assertEquals(1.0f, introGain!!, 0.05f)
    }
}
