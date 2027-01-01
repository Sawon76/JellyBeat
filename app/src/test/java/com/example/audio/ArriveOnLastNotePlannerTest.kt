package com.example.audio

import com.example.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class ArriveOnLastNotePlannerTest {

    private fun track(id: String, durationSec: Int) = Track(
        id = id,
        title = "Song $id",
        artist = "Artist",
        album = "Album",
        durationMs = durationSec * 1000L,
        artworkUrl = "",
        audioUrl = ""
    )

    private fun sampleLibrary(): List<Track> {
        val durations = listOf(
            183, 197, 205, 212, 224, 231, 238, 245, 253, 261,
            174, 189, 201, 218, 229, 242, 256, 268, 279, 294,
            165, 192, 209, 216, 235
        )
        return durations.mapIndexed { idx, sec -> track("song_$idx", sec) }
    }

    @Test
    fun thirtyMinuteRequest_endsWithin30SecondsWithNoRepeats() {
        val library = sampleLibrary()
        val targetSec = 30 * 60 // 1800s

        val result = ArriveOnLastNotePlanner.plan(
            candidates = library,
            targetDurationSec = targetSec,
            playbackSpeed = 1.0f,
            crossfadeSec = ArriveOnLastNotePlanner.DEFAULT_CROSSFADE_SEC,
            random = Random(42)
        )

        assertFalse(result.isShortfall)
        assertTrue("Expected non-empty track list", result.tracks.isNotEmpty())
        // No repeats
        assertEquals(result.tracks.size, result.tracks.map { it.id }.distinct().size)
        // Within 30 seconds of 30 minutes
        assertTrue(
            "Expected total ${result.totalDurationSec}s to be within 30s of ${targetSec}s (delta=${result.deltaSec}s)",
            abs(result.totalDurationSec - targetSec) <= 30
        )
        // Crossfade-aware duration check matches reported totalDurationSec
        assertEquals(
            ArriveOnLastNotePlanner.computeTotalDurationSec(result.tracks, 1.0f, 5),
            result.totalDurationSec
        )
    }

    @Test
    fun skippingTwoSongs_replanStillEndsWithin60Seconds() {
        val library = sampleLibrary()
        val targetSec = 30 * 60 // 1800s

        val initial = ArriveOnLastNotePlanner.plan(
            candidates = library,
            targetDurationSec = targetSec,
            playbackSpeed = 1.0f,
            crossfadeSec = 5,
            random = Random(7)
        )
        assertTrue(initial.tracks.size >= 4)

        // Simulate user listening for 20s on track 0, skipping track 0 -> track 1 (15s),
        // skipping track 1 -> now on track 2 at position 0s.
        val elapsedSec = 35
        val remainingTargetSec = targetSec - elapsedSec
        val currentTrack = initial.tracks[2]
        val skippedIds = setOf(initial.tracks[0].id, initial.tracks[1].id)
        val remainingPool = library.filter { it.id !in skippedIds && it.id != currentTrack.id }

        val replanned = ArriveOnLastNotePlanner.replanRemaining(
            currentTrack = currentTrack,
            currentPositionMs = 0L,
            remainingTargetSec = remainingTargetSec,
            poolCandidates = remainingPool,
            playbackSpeed = 1.0f,
            crossfadeSec = 5,
            explicitFinaleTrackId = initial.finaleTrackId,
            random = Random(99)
        )

        assertFalse(replanned.isShortfall)
        // Must not include currentTrack or skipped songs in upcoming list
        assertTrue(replanned.tracks.none { it.id == currentTrack.id || it.id in skippedIds })
        // Combined remaining duration (currentTrack + replanned upcoming) within 60s of remainingTargetSec
        assertTrue(
            "Expected replanned total ${replanned.totalDurationSec}s within 60s of ${remainingTargetSec}s",
            abs(replanned.totalDurationSec - remainingTargetSec) <= 60
        )
    }

    @Test
    fun explicitFinalePlaysLast_andDefaultUsesMostPlayed() {
        val library = sampleLibrary()
        val explicitFinale = library[3]

        val withExplicit = ArriveOnLastNotePlanner.plan(
            candidates = library,
            targetDurationSec = 20 * 60,
            explicitFinaleTrackId = explicitFinale.id,
            random = Random(11)
        )
        assertEquals(explicitFinale.id, withExplicit.tracks.last().id)
        assertEquals(explicitFinale.id, withExplicit.finaleTrackId)

        // Without explicit finale, pick most played among chosen tracks
        val playCounts = library.associate { it.id to 1 }.toMutableMap()
        // Give one track in the chosen set a clearly higher play count
        val boostedId = withExplicit.tracks.first().id
        playCounts[boostedId] = 99

        val withDefaultFinale = ArriveOnLastNotePlanner.plan(
            candidates = withExplicit.tracks, // exact pool so boostedId is guaranteed chosen
            targetDurationSec = withExplicit.totalDurationSec,
            explicitFinaleTrackId = null,
            playCounts = playCounts,
            random = Random(12)
        )
        assertEquals(boostedId, withDefaultFinale.tracks.last().id)
    }

    @Test
    fun playbackSpeedIsAccountedFor() {
        val library = sampleLibrary()
        val targetSec = 20 * 60 // 1200s wall clock
        val speed = 1.25f

        val result = ArriveOnLastNotePlanner.plan(
            candidates = library,
            targetDurationSec = targetSec,
            playbackSpeed = speed,
            crossfadeSec = 5,
            random = Random(5)
        )

        assertTrue(abs(result.totalDurationSec - targetSec) <= 30)
        // Raw audio duration should be roughly 1.25x wall clock (~1500s)
        val rawAudioSec = result.tracks.sumOf { (it.durationMs / 1000L).toInt() }
        assertTrue("Expected raw audio > 1350s at 1.25x speed, got $rawAudioSec", rawAudioSec > 1350)
    }

    @Test
    fun edgeCases_unknownDuration_shortTarget_andShortfall() {
        val unknown = track("unknown", 0)
        val short1 = track("s1", 210)
        val short2 = track("s2", 240)

        // Unknown duration song must be excluded
        val filtered = ArriveOnLastNotePlanner.plan(
            candidates = listOf(unknown, short1, short2),
            targetDurationSec = 445
        )
        assertTrue(filtered.tracks.none { it.id == "unknown" })

        // Target shorter than any song -> play 1 song and fade out
        val tooShort = ArriveOnLastNotePlanner.plan(
            candidates = listOf(short1, short2),
            targetDurationSec = 90
        )
        assertEquals(1, tooShort.tracks.size)
        assertTrue(tooShort.fadeOutLastSong)

        // Not enough songs -> flags shortfall
        val shortfall = ArriveOnLastNotePlanner.plan(
            candidates = listOf(short1, short2),
            targetDurationSec = 30 * 60
        )
        assertTrue(shortfall.isShortfall)
        assertTrue(shortfall.shortfallSec > 1000)
    }

    @Test
    fun queueManager_replaceUpcomingPreservingCurrent_neverCutsActiveTrack() {
        val qm = QueueManager()
        val t0 = track("t0", 200)
        val t1 = track("t1", 210)
        val t2 = track("t2", 220)
        val t3 = track("t3", 230)

        qm.setContextQueue(listOf(t0, t1, t2), startIndex = 0)
        val after = qm.replaceUpcomingPreservingCurrent(listOf(t3))

        assertEquals(0, after.currentIndex)
        assertEquals("t0", after.currentTrack?.id)
        assertEquals(listOf("t0", "t3"), after.tracks.map { it.id })
    }
}
