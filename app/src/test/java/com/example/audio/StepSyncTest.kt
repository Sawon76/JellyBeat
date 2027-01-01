package com.example.audio

import com.example.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

class StepSyncTest {

    // -------------------------------------------------------------------------
    // 1. BPM Estimation against click tracks at 80, 120, and 160 BPM
    // -------------------------------------------------------------------------

    private fun generateClickTrack(
        bpm: Double,
        durationSeconds: Double = 28.0,
        sampleRate: Int = 44_100
    ): ShortArray {
        val totalSamples = (durationSeconds * sampleRate).toInt()
        val pcm = ShortArray(totalSamples)
        val beatIntervalSamples = sampleRate * 60.0 / bpm
        val clickLenSamples = (sampleRate * 0.025).toInt() // 25ms percussive click

        var beatStart = 0.0
        while (beatStart < totalSamples) {
            val startIdx = beatStart.toInt()
            for (k in 0 until clickLenSamples) {
                val idx = startIdx + k
                if (idx >= totalSamples) break
                val t = k.toDouble() / sampleRate
                val env = exp(-t * 140.0)
                val tone = sin(2.0 * PI * 1000.0 * t) + 0.5 * sin(2.0 * PI * 180.0 * t)
                val sample = (env * tone * 22_000.0).toInt().coerceIn(-32_767, 32_767)
                pcm[idx] = sample.toShort()
            }
            beatStart += beatIntervalSamples
        }
        return pcm
    }

    @Test
    fun bpmEstimator_detects80BpmClickTrack() {
        val pcm = generateClickTrack(bpm = 80.0)
        val estimated = BpmEstimator.estimateFromPcm16(pcm, sampleRate = 44_100, channels = 1)
        assertNotNull("Expected non-null BPM for 80 BPM click track", estimated)
        assertEquals(80.0f, estimated!!, 2.0f)
    }

    @Test
    fun bpmEstimator_detects120BpmClickTrack() {
        val pcm = generateClickTrack(bpm = 120.0)
        val estimated = BpmEstimator.estimateFromPcm16(pcm, sampleRate = 44_100, channels = 1)
        assertNotNull("Expected non-null BPM for 120 BPM click track", estimated)
        assertEquals(120.0f, estimated!!, 2.0f)
    }

    @Test
    fun bpmEstimator_detects160BpmClickTrack() {
        val pcm = generateClickTrack(bpm = 160.0)
        val estimated = BpmEstimator.estimateFromPcm16(pcm, sampleRate = 44_100, channels = 1)
        assertNotNull("Expected non-null BPM for 160 BPM click track", estimated)
        assertEquals(160.0f, estimated!!, 2.5f)
    }

    @Test
    fun bpmEstimator_returnsNullOnSilence() {
        val silence = ShortArray(44_100 * 15)
        val estimated = BpmEstimator.estimateFromPcm16(silence, sampleRate = 44_100, channels = 1)
        assertNull(estimated)
    }

    // -------------------------------------------------------------------------
    // 2. StepPaceTracker: rolling 15s window, smoothing, >8 for >=20s hysteresis
    // -------------------------------------------------------------------------

    @Test
    fun paceTracker_convergesWithin20sAndEnforcesHysteresis() {
        val tracker = StepPaceTracker()
        var nowMs = 0L

        // Walk steadily at 110 steps/min (545 ms/step) for 20 seconds
        val step110Ms = (60_000.0 / 110.0).toLong()
        var snap = StepPaceSnapshot()
        while (nowMs <= 20_000L) {
            snap = tracker.onStep(nowMs)
            nowMs += step110Ms
        }
        assertTrue(snap.isWalking)
        assertNotNull(snap.targetPaceSpm)
        assertEquals(110f, snap.smoothedStepsPerMin, 6f)
        val initialTarget = snap.targetPaceSpm!!

        // Small pace bump (+5 spm -> 115 spm) for 25 seconds should NOT change target (<= 8 spm)
        val step115Ms = (60_000.0 / 115.0).toLong()
        val smallBumpEnd = nowMs + 25_000L
        while (nowMs <= smallBumpEnd) {
            snap = tracker.onStep(nowMs)
            nowMs += step115Ms
        }
        assertEquals(initialTarget, snap.targetPaceSpm!!, 0.01f)

        // Large pace jump to 145 spm for only 10 seconds should NOT change target yet (< 20s)
        val step145Ms = (60_000.0 / 145.0).toLong()
        val shortFastEnd = nowMs + 10_000L
        while (nowMs <= shortFastEnd) {
            snap = tracker.onStep(nowMs)
            nowMs += step145Ms
        }
        assertEquals(initialTarget, snap.targetPaceSpm!!, 0.01f)

        // Continue at 145 spm for another 25 seconds -> target MUST update near 145 spm
        val longFastEnd = nowMs + 25_000L
        while (nowMs <= longFastEnd) {
            snap = tracker.onStep(nowMs)
            nowMs += step145Ms
        }
        assertTrue(
            "Expected target pace to shift > 8 spm after >= 20s, got ${snap.targetPaceSpm}",
            abs(snap.targetPaceSpm!! - initialTarget) > 8f
        )
        assertEquals(145f, snap.targetPaceSpm!!, 8f)

        // Stop walking for 6 seconds -> isWalking becomes false
        val stoppedSnap = tracker.onTick(nowMs + 6_000L)
        assertFalse(stoppedSnap.isWalking)
    }

    // -------------------------------------------------------------------------
    // 3. StepSyncTrackSelector: half/double tempo, 6% window, fallback, ±4% nudge
    // -------------------------------------------------------------------------

    private fun track(id: String) = Track(
        id = id,
        title = "Track $id",
        artist = "Artist",
        album = "Album",
        durationMs = 180_000L,
        artworkUrl = "",
        audioUrl = ""
    )

    @Test
    fun selector_treatsHalfAndDoubleTempoAsMatches() {
        val t1 = track("t1") // 95 BPM
        val t2 = track("t2") // 60 BPM -> 2x = 120 BPM (exact match for 120 spm!)
        val t3 = track("t3") // 135 BPM
        val bpms = mapOf("t1" to 95f, "t2" to 60f, "t3" to 135f)

        val result = StepSyncTrackSelector.selectBestUpcoming(
            upcomingTracks = listOf(t1, t2, t3),
            bpmProvider = { bpms[it] },
            targetPaceSpm = 120f
        )
        assertNotNull(result)
        assertEquals("t2", result!!.track.id)
        assertTrue(result.withinTolerance)
        assertEquals(2.0f, result.match.multiplier, 0.001f)
    }

    @Test
    fun selector_fallsBackToClosestWhenNothingWithin6Percent() {
        val t1 = track("t1") // 90 BPM
        val t2 = track("t2") // 104 BPM (closest to 118 spm, ~11.8% off)
        val t3 = track("t3") // 150 BPM
        val bpms = mapOf("t1" to 90f, "t2" to 104f, "t3" to 150f)

        val result = StepSyncTrackSelector.selectBestUpcoming(
            upcomingTracks = listOf(t1, t2, t3),
            bpmProvider = { bpms[it] },
            targetPaceSpm = 118f
        )
        assertNotNull(result)
        assertEquals("t2", result!!.track.id)
        assertFalse(result.withinTolerance)
    }

    @Test
    fun selector_speedNudgeRespects4PercentCapAndWalkingState() {
        // 116 BPM song vs 120 spm walk -> +3.45% nudge
        val nudged = StepSyncTrackSelector.computeNudgedSpeed(
            baseSpeed = 1.0f,
            songBpm = 116f,
            targetPaceSpm = 120f,
            isWalking = true,
            nudgeEnabled = true
        )
        assertEquals(120f / 116f, nudged, 0.002f)

        // 110 BPM song vs 120 spm walk -> clamped to +4% (1.04)
        val clamped = StepSyncTrackSelector.computeNudgedSpeed(
            baseSpeed = 1.0f,
            songBpm = 110f,
            targetPaceSpm = 120f,
            isWalking = true,
            nudgeEnabled = true
        )
        assertEquals(1.04f, clamped, 0.001f)

        // Stopped walking -> returns baseSpeed unchanged
        val stopped = StepSyncTrackSelector.computeNudgedSpeed(
            baseSpeed = 1.0f,
            songBpm = 116f,
            targetPaceSpm = 120f,
            isWalking = false,
            nudgeEnabled = true
        )
        assertEquals(1.0f, stopped, 0.001f)
    }

    // -------------------------------------------------------------------------
    // 4. BpmCache: 2,000-entry LRU cap & small binary persistence
    // -------------------------------------------------------------------------

    @Test
    fun bpmCache_persistsAndCapsAt2000Entries() {
        val tempFile = File.createTempFile("bpm_cache_test_", ".bin")
        tempFile.delete()
        try {
            val cache = BpmCache(tempFile, maxEntries = BpmCache.DEFAULT_MAX_ENTRIES)
            for (i in 0 until 2_250) {
                cache.put("track_$i", 100f + (i % 60), persist = false)
            }
            cache.flush()

            assertEquals(2_000, cache.size())
            // Oldest entries (0..249) should be evicted by LRU
            assertNull(cache.get("track_0"))
            assertNotNull(cache.get("track_2249"))
            // 2,000 entries * 12 bytes + 8 byte header = 24,008 bytes (< 32 KB)
            assertTrue("Cache file should stay tiny, was ${cache.fileSizeBytes()} bytes", cache.fileSizeBytes() < 32_768L)

            // Reload from disk in a fresh instance
            val reloaded = BpmCache(tempFile, maxEntries = BpmCache.DEFAULT_MAX_ENTRIES)
            assertEquals(2_000, reloaded.size())
            assertEquals(100f + (2_249 % 60), reloaded.get("track_2249")!!, 0.01f)
        } finally {
            tempFile.delete()
        }
    }
}
