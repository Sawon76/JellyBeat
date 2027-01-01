package com.example.audio

import com.example.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

class SkipMemoryTest {

    private fun track(id: String) = Track(
        id = id,
        title = "Song $id",
        artist = "Artist",
        album = "Album",
        durationMs = 200_000L,
        artworkUrl = "",
        audioUrl = ""
    )

    @Test
    fun scoringFormula_andThreeEventTimeSlotThreshold() {
        val now = 1_700_000_000_000L

        // Neutral song with no history: (0+1)/(0+0+2) = 0.5
        val emptyEval = SkipMemoryEngine.evaluate(null, SkipMemoryTimeSlot.MORNING, now)
        assertEquals(0.5, emptyEval.score, 1e-6)
        assertFalse(emptyEval.usedTimeSlot)

        // 2 plays in Night (< 3 events in Night) -> uses overall score (2+1)/(2+0+2) = 0.75
        var entry = SkipMemoryEngine.recordEvent(
            null, "t1", "Song 1", "Artist", SkipMemoryTimeSlot.NIGHT, isFullPlay = true, nowMs = now
        )
        entry = SkipMemoryEngine.recordEvent(
            entry, "t1", "Song 1", "Artist", SkipMemoryTimeSlot.NIGHT, isFullPlay = true, nowMs = now
        )
        val under3 = SkipMemoryEngine.evaluate(entry, SkipMemoryTimeSlot.NIGHT, now)
        assertFalse(under3.usedTimeSlot)
        assertEquals(3.0 / 4.0, under3.score, 1e-6)

        // 3rd play in Night (>= 3 events) -> switches to Night slot: (3+1)/(3+0+2) = 0.80
        entry = SkipMemoryEngine.recordEvent(
            entry, "t1", "Song 1", "Artist", SkipMemoryTimeSlot.NIGHT, isFullPlay = true, nowMs = now
        )
        val at3 = SkipMemoryEngine.evaluate(entry, SkipMemoryTimeSlot.NIGHT, now)
        assertTrue(at3.usedTimeSlot)
        assertEquals(4.0 / 5.0, at3.score, 1e-6)
        assertEquals(
            "You usually finish this at night",
            SkipMemoryEngine.explainTrack(entry, SkipMemoryTimeSlot.NIGHT, now)
        )
    }

    @Test
    fun thirtyDayHalfLifeDecay_halvesCountsEvery30Days() {
        val t0 = 1_700_000_000_000L
        val thirtyDaysMs = 30L * 24L * 60L * 60L * 1000L

        assertEquals(1.0, SkipMemoryEngine.decayFactor(0L), 1e-6)
        assertEquals(0.5, SkipMemoryEngine.decayFactor(thirtyDaysMs), 1e-6)
        assertEquals(0.25, SkipMemoryEngine.decayFactor(thirtyDaysMs * 2), 1e-6)

        val entry = SkipMemoryEntry(
            trackId = "t1",
            slots = mapOf(SkipMemoryTimeSlot.MORNING to SlotCounts(plays = 4.0, skips = 2.0)),
            lastUpdatedMs = t0
        )
        val decayed30 = SkipMemoryEngine.decayEntry(entry, t0 + thirtyDaysMs)
        assertEquals(2.0, decayed30.slots[SkipMemoryTimeSlot.MORNING]!!.plays, 1e-6)
        assertEquals(1.0, decayed30.slots[SkipMemoryTimeSlot.MORNING]!!.skips, 1e-6)
    }

    @Test
    fun songSkippedThreeMornings_appearsLessOftenInMorningShuffleButNormallyAtNight() {
        val now = 1_700_000_000_000L
        var skippedEntry: SkipMemoryEntry? = null
        repeat(3) {
            skippedEntry = SkipMemoryEngine.recordEvent(
                existing = skippedEntry,
                trackId = "skipped_morning",
                title = "Heavy Track",
                artist = "Artist",
                slot = SkipMemoryTimeSlot.MORNING,
                isFullPlay = false,
                nowMs = now
            )
        }
        val entries = mapOf("skipped_morning" to skippedEntry!!)
        val tracks = listOf(
            track("skipped_morning"),
            track("other_1"),
            track("other_2"),
            track("other_3"),
            track("other_4")
        )

        // Verify scores directly
        val morningEval = SkipMemoryEngine.evaluate(entries["skipped_morning"], SkipMemoryTimeSlot.MORNING, now)
        val nightEval = SkipMemoryEngine.evaluate(entries["skipped_morning"], SkipMemoryTimeSlot.NIGHT, now)
        assertEquals(1.0 / 5.0, morningEval.score, 1e-6)
        assertEquals(0.5, nightEval.score, 1e-6)

        // Run 400 shuffles in Morning vs Night and count how often "skipped_morning" lands in top 2
        val rng = Random(12345)
        var morningTop2 = 0
        var nightTop2 = 0
        val trials = 400
        repeat(trials) {
            val mOrder = SkipMemoryEngine.orderBySkipMemory(
                items = tracks,
                trackIdOf = { it.id },
                entryProvider = { entries[it] },
                slot = SkipMemoryTimeSlot.MORNING,
                nowMs = now,
                random = rng
            ).ordered
            if (mOrder.take(2).any { it.id == "skipped_morning" }) morningTop2++

            val nOrder = SkipMemoryEngine.orderBySkipMemory(
                items = tracks,
                trackIdOf = { it.id },
                entryProvider = { entries[it] },
                slot = SkipMemoryTimeSlot.NIGHT,
                nowMs = now,
                random = rng
            ).ordered
            if (nOrder.take(2).any { it.id == "skipped_morning" }) nightTop2++
        }

        // At night (uniform among 5 tracks), expected top-2 rate is ~40% (~160/400).
        // In morning, it should appear much less often (mostly via the 15% surprise picks).
        assertTrue("Expected morning top-2 ($morningTop2) < night top-2 ($nightTop2)", morningTop2 < nightTop2 / 2)
        assertTrue("Expected song never permanently hidden in morning (appeared $morningTop2 times)", morningTop2 > 5)
        assertTrue("Expected normal appearance at night ($nightTop2 / $trials)", nightTop2 in 120..210)
    }

    @Test
    fun skipAndFullPlayRules_andSequentialPlaybackUntouched() {
        // Skip before 30% OR before 30s
        assertTrue(SkipMemoryEngine.isEarlySkip(positionMs = 25_000L, durationMs = 200_000L))
        assertTrue(SkipMemoryEngine.isEarlySkip(positionMs = 50_000L, durationMs = 200_000L)) // 25% < 30%
        assertFalse(SkipMemoryEngine.isEarlySkip(positionMs = 70_000L, durationMs = 200_000L)) // 35% >= 30%

        // Full play >= 80%
        assertTrue(SkipMemoryEngine.isFullPlay(positionMs = 160_000L, durationMs = 200_000L))
        assertFalse(SkipMemoryEngine.isFullPlay(positionMs = 150_000L, durationMs = 200_000L))

        // Sequential album/playlist playback must NEVER be reordered by Skip Memory
        val qm = QueueManager()
        qm.shuffleOrderer = { it.reversed() }
        val album = listOf(track("a1"), track("a2"), track("a3"), track("a4"))
        val state = qm.setContextQueue(album, startIndex = 0, keepShuffleAndRepeat = false)
        assertEquals(listOf("a1", "a2", "a3", "a4"), state.tracks.map { it.id })
    }

    @Test
    fun store_capsAt2000EntriesAndResetClearsEverything() {
        val tempFile = File.createTempFile("skip_memory_test_", ".json")
        tempFile.delete()
        try {
            val store = SkipMemoryStore(tempFile, maxEntries = SkipMemoryStore.DEFAULT_MAX_ENTRIES)
            val baseTime = 1_700_000_000_000L
            for (i in 0 until 2_050) {
                store.record(
                    trackId = "track_$i",
                    title = "Song $i",
                    artist = "Artist",
                    slot = SkipMemoryTimeSlot.EVENING,
                    isFullPlay = true,
                    nowMs = baseTime + i * 1_000L,
                    persist = false
                )
            }
            store.flush()

            assertEquals(2_000, store.size())
            // Oldest 50 dropped
            assertNull(store.get("track_0"))
            assertNull(store.get("track_49"))
            assertEquals("Song 2049", store.get("track_2049")?.title)

            // Reload from disk verifies persistence
            val reloaded = SkipMemoryStore(tempFile, maxEntries = SkipMemoryStore.DEFAULT_MAX_ENTRIES)
            assertEquals(2_000, reloaded.size())

            // Reset clears everything in memory and on disk
            reloaded.resetAll()
            assertEquals(0, reloaded.size())
            assertFalse(tempFile.exists())
        } finally {
            tempFile.delete()
        }
    }
}
