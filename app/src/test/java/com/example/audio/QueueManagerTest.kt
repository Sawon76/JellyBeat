package com.example.audio

import com.example.model.RepeatMode
import com.example.model.Track
import com.example.model.TrackSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class QueueManagerTest {

    private fun track(
        id: String,
        artist: String = "Artist $id",
        source: TrackSource = TrackSource.MUSIC_CATALOG
    ) = Track(
        id = id,
        title = "Song $id",
        artist = artist,
        source = source,
        durationMs = 180_000L
    )

    @Test
    fun `playNext preserves FIFO order right after current song`() {
        val manager = QueueManager(Random(42))
        manager.setContextQueue(listOf(track("A"), track("B"), track("C")), startIndex = 0)

        manager.playNext(track("X"))
        manager.playNext(track("Y"))

        val ids = manager.currentState().tracks.map { it.id }
        assertEquals(listOf("A", "X", "Y", "B", "C"), ids)
        assertEquals(QueueSection.PLAY_NEXT, manager.currentState().items[1].section)
        assertEquals(QueueSection.PLAY_NEXT, manager.currentState().items[2].section)
    }

    @Test
    fun `addToQueue inserts after playNext and before context and autoSuggested`() {
        val manager = QueueManager(Random(42))
        manager.setContextQueue(listOf(track("A"), track("C1"), track("C2")), startIndex = 0)
        manager.appendAutoSuggested(listOf(track("AUTO1")))
        manager.playNext(track("PN1"))
        manager.addToQueue(track("UQ1"))
        manager.addToQueue(track("UQ2"))

        val ids = manager.currentState().tracks.map { it.id }
        assertEquals(listOf("A", "PN1", "UQ1", "UQ2", "C1", "C2", "AUTO1"), ids)
    }

    @Test
    fun `duplicate tracks are allowed with distinct queueItemIds`() {
        val manager = QueueManager(Random(42))
        manager.setContextQueue(listOf(track("A"), track("B")), startIndex = 0)
        manager.addToQueue(track("A"))
        manager.playNext(track("A"))

        val items = manager.currentState().items
        assertEquals(4, items.size)
        assertEquals(4, items.map { it.queueItemId }.toSet().size)
    }

    @Test
    fun `reorder updates currentIndex accurately across current song`() {
        val manager = QueueManager(Random(42))
        manager.setContextQueue(listOf(track("0"), track("1"), track("2"), track("3")), startIndex = 1)

        // Move item before current (0) to after current (2) -> current shifts from 1 to 0
        manager.reorder(0, 2)
        assertEquals(0, manager.currentState().currentIndex)
        assertEquals("1", manager.currentState().currentTrack?.id)

        // Move item after current (3) to before current (0) -> current shifts from 0 to 1
        manager.reorder(3, 0)
        assertEquals(1, manager.currentState().currentIndex)
        assertEquals("1", manager.currentState().currentTrack?.id)

        // Drag current song itself (1 -> 2)
        manager.reorder(1, 2)
        assertEquals(2, manager.currentState().currentIndex)
        assertEquals("1", manager.currentState().currentTrack?.id)
    }

    @Test
    fun `remove active song advances cleanly and undo restores exact prior state`() {
        val manager = QueueManager(Random(42))
        manager.setContextQueue(listOf(track("A"), track("B"), track("C")), startIndex = 1)

        val (afterRemove, removedActive) = manager.removeAt(1)
        assertTrue(removedActive)
        assertEquals(listOf("A", "C"), afterRemove.tracks.map { it.id })
        assertEquals(1, afterRemove.currentIndex)
        assertEquals("C", afterRemove.currentTrack?.id)

        val restored = manager.undoLastRemoval()
        assertNotNull(restored)
        assertEquals(listOf("A", "B", "C"), restored!!.tracks.map { it.id })
        assertEquals(1, restored.currentIndex)
        assertEquals("B", restored.currentTrack?.id)
    }

    @Test
    fun `clearQueueKeepingCurrent and clearUpcoming behave as specified`() {
        val manager = QueueManager(Random(42))
        manager.setContextQueue(listOf(track("H1"), track("CUR"), track("U1"), track("U2")), startIndex = 1)

        val afterUpcoming = manager.clearUpcoming()
        assertEquals(listOf("H1", "CUR"), afterUpcoming.tracks.map { it.id })
        assertEquals(1, afterUpcoming.currentIndex)

        val afterAll = manager.clearQueueKeepingCurrent()
        assertEquals(listOf("CUR"), afterAll.tracks.map { it.id })
        assertEquals(0, afterAll.currentIndex)
    }

    @Test
    fun `shuffle ON keeps current and playNext pinned and shuffle OFF restores original order`() {
        val manager = QueueManager(Random(7))
        val base = (0..9).map { track("T$it") }
        manager.setContextQueue(base, startIndex = 0)
        manager.playNext(track("PN1"))
        manager.playNext(track("PN2"))

        val beforeShuffleUpcoming = manager.currentState().items.drop(3).map { it.track.id }

        val shuffled = manager.toggleShuffle()
        assertTrue(shuffled.shuffleEnabled)
        assertEquals("T0", shuffled.items[0].track.id)
        assertEquals("PN1", shuffled.items[1].track.id)
        assertEquals("PN2", shuffled.items[2].track.id)
        val shuffledUpcoming = shuffled.items.drop(3).map { it.track.id }
        assertNotEquals(beforeShuffleUpcoming, shuffledUpcoming)

        val unshuffled = manager.toggleShuffle()
        assertFalse(unshuffled.shuffleEnabled)
        assertEquals("T0", unshuffled.items[0].track.id)
        assertEquals("PN1", unshuffled.items[1].track.id)
        assertEquals("PN2", unshuffled.items[2].track.id)
        assertEquals(beforeShuffleUpcoming, unshuffled.items.drop(3).map { it.track.id })
    }

    @Test
    fun `repeat modes and unavailable skipping work correctly`() {
        val manager = QueueManager(Random(42))
        manager.setContextQueue(listOf(track("A"), track("B"), track("C")), startIndex = 0)
        manager.markTrackUnavailable("B", unavailable = true)

        // Repeat OFF skips unavailable B -> goes straight to C (index 2)
        assertEquals(2, manager.peekNextPlayableIndex(userInitiated = false))

        // At last track with Repeat OFF -> null
        manager.jumpTo(2)
        assertNull(manager.peekNextPlayableIndex(userInitiated = false))

        // Repeat ALL wraps around to index 0
        manager.setRepeatMode(RepeatMode.ALL)
        assertEquals(0, manager.peekNextPlayableIndex(userInitiated = false))

        // Repeat ONE stays on current index for natural end, advances on manual skip
        manager.setRepeatMode(RepeatMode.ONE)
        assertEquals(2, manager.peekNextPlayableIndex(userInitiated = false))
        assertNull(manager.peekNextPlayableIndex(userInitiated = true))
    }

    @Test
    fun `autoSuggested excludes disliked tracks, blocked artists, duplicates, and non-offline tracks when offline`() {
        val manager = QueueManager(Random(42))
        manager.setContextQueue(listOf(track("A")), startIndex = 0)

        val candidates = listOf(
            track("A"), // duplicate
            track("DISLIKED"),
            track("BLOCKED", artist = "Blocked Singer"),
            track("ONLINE_ONLY"),
            track("DOWNLOADED"),
            track("LOCAL_1", source = TrackSource.LOCAL_FILE)
        )

        val after = manager.appendAutoSuggested(
            candidates = candidates,
            dislikedTrackIds = setOf("DISLIKED"),
            blockedArtistNames = setOf("blocked singer"),
            offlineOnly = true,
            availableOfflineTrackIds = setOf("DOWNLOADED")
        )

        assertEquals(listOf("A", "DOWNLOADED", "LOCAL_1"), after.tracks.map { it.id })
        assertEquals(QueueSection.AUTO_SUGGESTED, after.items[1].section)
        assertEquals(QueueSection.AUTO_SUGGESTED, after.items[2].section)
    }

    @Test
    fun `restoreState preserves sections, index, shuffle, and repeat after restart`() {
        val original = QueueManager(Random(42))
        original.setContextQueue(listOf(track("A"), track("B")), startIndex = 1, sourceLabel = "Chill Mix")
        original.playNext(track("PN"))
        original.setRepeatMode(RepeatMode.ALL)
        val snapshot = original.currentState()

        val restarted = QueueManager(Random(42))
        val restored = restarted.restoreState(snapshot)

        assertEquals(snapshot.items.map { it.queueItemId }, restored.items.map { it.queueItemId })
        assertEquals(snapshot.items.map { it.section }, restored.items.map { it.section })
        assertEquals(1, restored.currentIndex)
        assertEquals(RepeatMode.ALL, restored.repeatMode)
        assertEquals("Chill Mix", restored.sourceLabel)
    }
}
