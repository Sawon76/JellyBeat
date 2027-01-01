package com.example.audio

import com.example.model.RepeatMode
import com.example.model.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import kotlin.random.Random

/**
 * Thread-safe, deterministic domain-layer Queue Manager.
 *
 * Enforces priority ordering after [QueueState.currentIndex]:
 *   Current -> PLAY_NEXT (FIFO) -> USER_QUEUE -> CONTEXT -> AUTO_SUGGESTED
 *
 * All mutations are synchronized on [lock] so rapid taps, drag-and-drop gestures,
 * background auto-suggestions, and Media3 callbacks never race.
 */
class QueueManager(
    private val random: Random = Random.Default
) {
    private val lock = Any()

    private val _state = MutableStateFlow(QueueState())
    val state: StateFlow<QueueState> = _state.asStateFlow()

    @Volatile
    private var lastUndo: QueueRemovalUndo? = null

    /**
     * Optional Skip Memory weighted shuffle orderer. Applied ONLY when shuffle is ON;
     * never reorders an album or playlist played sequentially.
     */
    @Volatile
    var shuffleOrderer: ((List<QueueItem>) -> List<QueueItem>)? = null

    private var nextOriginalOrder: Int = 0

    fun currentState(): QueueState = _state.value

    /**
     * Replaces the entire queue with a new playback context (album, playlist, search, etc.).
     * Preserves current shuffle/repeat preferences; if shuffle is ON, shuffles upcoming items
     * while keeping [startIndex] as the active track.
     */
    fun setContextQueue(
        tracks: List<Track>,
        startIndex: Int = 0,
        sourceLabel: String = "",
        keepShuffleAndRepeat: Boolean = true
    ): QueueState = synchronized(lock) {
        if (tracks.isEmpty()) {
            val empty = QueueState(
                shuffleEnabled = if (keepShuffleAndRepeat) _state.value.shuffleEnabled else false,
                repeatMode = if (keepShuffleAndRepeat) _state.value.repeatMode else RepeatMode.OFF
            )
            _state.value = empty
            return@synchronized empty
        }

        val clampedStart = startIndex.coerceIn(0, tracks.lastIndex)
        nextOriginalOrder = 0
        val created = tracks.map { track ->
            QueueItem(
                queueItemId = newId(),
                track = track,
                section = QueueSection.CONTEXT,
                originalOrder = nextOriginalOrder++
            )
        }

        val prev = _state.value
        val shuffle = if (keepShuffleAndRepeat) prev.shuffleEnabled else false
        val repeat = if (keepShuffleAndRepeat) prev.repeatMode else RepeatMode.OFF

        val finalItems = if (shuffle && created.size > 2) {
            // Keep selected song at index 0 when starting shuffled playback, order the rest
            val active = created[clampedStart]
            val others = created.filterIndexed { i, _ -> i != clampedStart }
            val shuffledOthers = shuffleOrderer?.invoke(others) ?: others.shuffled(random)
            listOf(active) + shuffledOthers
        } else {
            created
        }
        val finalIndex = if (shuffle && created.size > 2) 0 else clampedStart

        val next = QueueState(
            items = finalItems,
            currentIndex = finalIndex,
            shuffleEnabled = shuffle,
            repeatMode = repeat,
            sourceLabel = sourceLabel
        )
        lastUndo = null
        _state.value = next
        next
    }

    /**
     * Starts playback from Search with ONLY [seedTrack] as the active track, clearing all
     * previous CONTEXT and AUTO_SUGGESTED tracks while preserving any user-queued
     * ([QueueSection.PLAY_NEXT] and [QueueSection.USER_QUEUE]) tracks right after [seedTrack]
     * so manually added songs always play before auto-added recommendations.
     */
    fun setSearchSeedPreservingManualQueue(
        seedTrack: Track,
        sourceLabel: String = "Search Radio"
    ): QueueState = synchronized(lock) {
        val prev = _state.value
        val preservedManual = if (prev.currentIndex in prev.items.indices) {
            prev.items
                .drop(prev.currentIndex + 1)
                .filter {
                    (it.section == QueueSection.PLAY_NEXT || it.section == QueueSection.USER_QUEUE) &&
                        it.track.id != seedTrack.id
                }
        } else {
            emptyList()
        }

        nextOriginalOrder = 0
        val seedItem = QueueItem(
            queueItemId = newId(),
            track = seedTrack,
            section = QueueSection.CONTEXT,
            originalOrder = nextOriginalOrder++
        )
        val reindexedManual = preservedManual.map { it.copy(originalOrder = nextOriginalOrder++) }
        val next = QueueState(
            items = listOf(seedItem) + reindexedManual,
            currentIndex = 0,
            shuffleEnabled = prev.shuffleEnabled,
            repeatMode = prev.repeatMode,
            sourceLabel = sourceLabel
        )
        lastUndo = null
        _state.value = next
        next
    }

    /**
     * Restores a persisted [QueueState] (e.g. after app restart / process death).
     */
    fun restoreState(restored: QueueState): QueueState = synchronized(lock) {
        val validIndex = if (restored.items.isEmpty()) -1 else restored.currentIndex.coerceIn(0, restored.items.lastIndex)
        nextOriginalOrder = (restored.items.maxOfOrNull { it.originalOrder } ?: -1) + 1
        val normalized = restored.copy(currentIndex = validIndex)
        lastUndo = null
        _state.value = normalized
        normalized
    }

    /**
     * Inserts one or more tracks into the [QueueSection.PLAY_NEXT] tier immediately after the
     * active song and any existing PLAY_NEXT items (FIFO within the Play Next group).
     * Allows duplicates (each gets a unique [QueueItem.queueItemId]).
     */
    fun playNext(tracks: List<Track>): QueueState = synchronized(lock) {
        if (tracks.isEmpty()) return@synchronized _state.value
        val cur = _state.value
        if (cur.items.isEmpty() || cur.currentIndex !in cur.items.indices) {
            return@synchronized setContextQueue(tracks, startIndex = 0)
        }

        // FIFO within PLAY_NEXT: insert right after the last contiguous PLAY_NEXT item following currentIndex
        var insertAt = cur.currentIndex + 1
        while (insertAt < cur.items.size && cur.items[insertAt].section == QueueSection.PLAY_NEXT) {
            insertAt++
        }

        val newItems = tracks.map { track ->
            QueueItem(
                queueItemId = newId(),
                track = track,
                section = QueueSection.PLAY_NEXT,
                originalOrder = nextOriginalOrder++
            )
        }
        val updated = cur.items.toMutableList().apply { addAll(insertAt, newItems) }
        val next = cur.copy(items = updated)
        _state.value = next
        next
    }

    fun playNext(track: Track): QueueState = playNext(listOf(track))

    /**
     * Appends one or more tracks to the end of the user-added queue ([QueueSection.USER_QUEUE]),
     * strictly BEFORE [QueueSection.CONTEXT] and [QueueSection.AUTO_SUGGESTED] upcoming tracks.
     * Allows duplicates.
     */
    fun addToQueue(tracks: List<Track>): QueueState = synchronized(lock) {
        if (tracks.isEmpty()) return@synchronized _state.value
        val cur = _state.value
        if (cur.items.isEmpty() || cur.currentIndex !in cur.items.indices) {
            return@synchronized setContextQueue(tracks, startIndex = 0)
        }

        // Insert after all contiguous PLAY_NEXT and USER_QUEUE items following currentIndex
        var insertAt = cur.currentIndex + 1
        while (
            insertAt < cur.items.size &&
            (cur.items[insertAt].section == QueueSection.PLAY_NEXT ||
                cur.items[insertAt].section == QueueSection.USER_QUEUE)
        ) {
            insertAt++
        }

        val newItems = tracks.map { track ->
            QueueItem(
                queueItemId = newId(),
                track = track,
                section = QueueSection.USER_QUEUE,
                originalOrder = nextOriginalOrder++
            )
        }
        val updated = cur.items.toMutableList().apply { addAll(insertAt, newItems) }
        val next = cur.copy(items = updated)
        _state.value = next
        next
    }

    fun addToQueue(track: Track): QueueState = addToQueue(listOf(track))

    /**
     * Appends auto-suggested / Smart Playlist tracks to the end of the queue.
     * Strictly excludes:
     *   - any track ID in [dislikedTrackIds]
     *   - any track whose artist matches [blockedArtistNames] (case-insensitive)
     *   - any track already present in the queue
     *   - if [offlineOnly] is true, only keeps tracks whose ID is in [availableOfflineTrackIds]
     *     or whose source is `LOCAL_FILE`.
     */
    fun appendAutoSuggested(
        candidates: List<Track>,
        dislikedTrackIds: Set<String> = emptySet(),
        blockedArtistNames: Set<String> = emptySet(),
        offlineOnly: Boolean = false,
        availableOfflineTrackIds: Set<String> = emptySet(),
        maxToAdd: Int = 20
    ): QueueState = synchronized(lock) {
        if (candidates.isEmpty() || maxToAdd <= 0) return@synchronized _state.value
        val cur = _state.value
        val existingIds = cur.items.mapTo(HashSet()) { it.track.id }
        val blockedLower = blockedArtistNames.mapTo(HashSet()) { it.lowercase() }

        val filtered = buildList {
            for (track in candidates) {
                if (size >= maxToAdd) break
                if (track.id in dislikedTrackIds) continue
                if (track.id in existingIds) continue
                val artistLower = track.artist.lowercase()
                if (blockedLower.any { b -> b.isNotBlank() && artistLower.contains(b) }) continue
                if (offlineOnly &&
                    track.source != com.example.model.TrackSource.LOCAL_FILE &&
                    track.id !in availableOfflineTrackIds
                ) {
                    continue
                }
                existingIds.add(track.id)
                add(
                    QueueItem(
                        queueItemId = newId(),
                        track = track,
                        section = QueueSection.AUTO_SUGGESTED,
                        originalOrder = nextOriginalOrder++
                    )
                )
            }
        }
        if (filtered.isEmpty()) return@synchronized cur

        val next = cur.copy(items = cur.items + filtered)
        _state.value = next
        next
    }

    /**
     * Reorders an item from [fromIndex] to [toIndex], updating [QueueState.currentIndex]
     * accurately even when dragging across the currently playing track.
     * Does NOT interrupt playback.
     */
    fun reorder(fromIndex: Int, toIndex: Int): QueueState = synchronized(lock) {
        val cur = _state.value
        if (fromIndex !in cur.items.indices || toIndex !in cur.items.indices || fromIndex == toIndex) {
            return@synchronized cur
        }
        val mutable = cur.items.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)

        val newCurrentIndex = when {
            cur.currentIndex == fromIndex -> toIndex
            fromIndex < cur.currentIndex && toIndex >= cur.currentIndex -> cur.currentIndex - 1
            fromIndex > cur.currentIndex && toIndex <= cur.currentIndex -> cur.currentIndex + 1
            else -> cur.currentIndex
        }

        // Update section of the moved item if dragged into the user-queue zone above context
        val adjustedSection = if (toIndex > newCurrentIndex && moved.section == QueueSection.AUTO_SUGGESTED) {
            // If dragged ahead of any CONTEXT/USER item, promote to USER_QUEUE so it stays pinned
            val nextItem = mutable.getOrNull(toIndex + 1)
            if (nextItem != null && nextItem.section != QueueSection.AUTO_SUGGESTED) {
                QueueSection.USER_QUEUE
            } else {
                moved.section
            }
        } else {
            moved.section
        }
        if (adjustedSection != moved.section) {
            mutable[toIndex] = moved.copy(section = adjustedSection)
        }

        val next = cur.copy(items = mutable, currentIndex = newCurrentIndex)
        _state.value = next
        next
    }

    /**
     * Removes the item at [index].
     * Returns a pair of `(newState, removedWasActiveTrack)` so the audio engine knows whether to
     * advance to the next track (or stop if queue is now empty).
     * Captures a [QueueRemovalUndo] snapshot for Snackbar Undo.
     */
    fun removeAt(index: Int): Pair<QueueState, Boolean> = synchronized(lock) {
        val cur = _state.value
        if (index !in cur.items.indices) return@synchronized cur to false

        val removed = cur.items[index]
        lastUndo = QueueRemovalUndo(
            previousState = cur,
            removedCount = 1,
            label = "Removed \"${removed.track.title}\""
        )

        val mutable = cur.items.toMutableList()
        mutable.removeAt(index)
        val removedWasCurrent = (index == cur.currentIndex)

        val newCurrentIndex = when {
            mutable.isEmpty() -> -1
            removedWasCurrent -> index.coerceAtMost(mutable.lastIndex)
            index < cur.currentIndex -> cur.currentIndex - 1
            else -> cur.currentIndex
        }

        val next = cur.copy(items = mutable, currentIndex = newCurrentIndex)
        _state.value = next
        next to removedWasCurrent
    }

    /**
     * Removes all items whose [QueueItem.queueItemId] is in [queueItemIds].
     * Returns `(newState, removedIncludedCurrent)`.
     */
    fun removeByIds(queueItemIds: Set<String>): Pair<QueueState, Boolean> = synchronized(lock) {
        if (queueItemIds.isEmpty()) return@synchronized _state.value to false
        val cur = _state.value
        val currentId = cur.currentItem?.queueItemId
        val removedCount = cur.items.count { it.queueItemId in queueItemIds }
        if (removedCount == 0) return@synchronized cur to false

        lastUndo = QueueRemovalUndo(
            previousState = cur,
            removedCount = removedCount,
            label = if (removedCount == 1) "Removed 1 song" else "Removed $removedCount songs"
        )

        val removedCurrent = currentId != null && currentId in queueItemIds
        val filtered = cur.items.filterNot { it.queueItemId in queueItemIds }
        val newCurrentIndex = when {
            filtered.isEmpty() -> -1
            !removedCurrent && currentId != null -> filtered.indexOfFirst { it.queueItemId == currentId }
            else -> cur.currentIndex.coerceAtMost(filtered.lastIndex)
        }

        val next = cur.copy(items = filtered, currentIndex = newCurrentIndex)
        _state.value = next
        next to removedCurrent
    }

    /**
     * Removes all occurrences of a specific [trackId] (e.g. when a track is disliked or blocked).
     * Never removes the currently playing track unless [includeCurrent] is true.
     */
    fun removeTrackId(trackId: String, includeCurrent: Boolean = false): Pair<QueueState, Boolean> = synchronized(lock) {
        val cur = _state.value
        val currentId = cur.currentItem?.queueItemId
        val toRemove = cur.items.filter { item ->
            item.track.id == trackId && (includeCurrent || item.queueItemId != currentId)
        }.mapTo(HashSet()) { it.queueItemId }
        if (toRemove.isEmpty()) return@synchronized cur to false
        removeByIds(toRemove)
    }

    /**
     * Moves selected [queueItemIds] to the top of the upcoming queue (as [QueueSection.PLAY_NEXT]),
     * preserving their relative order. Never moves the currently playing song.
     */
    fun moveToTop(queueItemIds: Set<String>): QueueState = synchronized(lock) {
        if (queueItemIds.isEmpty()) return@synchronized _state.value
        val cur = _state.value
        if (cur.currentIndex !in cur.items.indices) return@synchronized cur
        val activeId = cur.items[cur.currentIndex].queueItemId

        val selected = cur.items.filter { it.queueItemId in queueItemIds && it.queueItemId != activeId }
        if (selected.isEmpty()) return@synchronized cur

        val remaining = cur.items.filterNot { it.queueItemId in queueItemIds && it.queueItemId != activeId }
        val newActiveIdx = remaining.indexOfFirst { it.queueItemId == activeId }
        if (newActiveIdx < 0) return@synchronized cur

        val promoted = selected.map { it.copy(section = QueueSection.PLAY_NEXT) }
        val updated = remaining.toMutableList().apply {
            addAll(newActiveIdx + 1, promoted)
        }
        val next = cur.copy(items = updated, currentIndex = newActiveIdx)
        _state.value = next
        next
    }

    /**
     * Restores the state captured before the last removal, if available.
     */
    fun undoLastRemoval(): QueueState? = synchronized(lock) {
        val undo = lastUndo ?: return@synchronized null
        lastUndo = null
        _state.value = undo.previousState
        undo.previousState
    }

    fun peekUndo(): QueueRemovalUndo? = lastUndo

    /**
     * Clears the entire queue EXCEPT the currently playing song (keeps playback uninterrupted).
     */
    fun clearQueueKeepingCurrent(): QueueState = synchronized(lock) {
        val cur = _state.value
        val active = cur.currentItem ?: return@synchronized cur
        if (cur.items.size <= 1) return@synchronized cur

        lastUndo = QueueRemovalUndo(
            previousState = cur,
            removedCount = cur.items.size - 1,
            label = "Cleared queue"
        )
        val next = cur.copy(
            items = listOf(active),
            currentIndex = 0
        )
        _state.value = next
        next
    }

    /**
     * Clears only the upcoming songs (keeps history + currently playing song).
     */
    fun clearUpcoming(): QueueState = synchronized(lock) {
        val cur = _state.value
        if (cur.currentIndex !in cur.items.indices || cur.currentIndex >= cur.items.lastIndex) {
            return@synchronized cur
        }
        val removedCount = cur.items.size - (cur.currentIndex + 1)
        lastUndo = QueueRemovalUndo(
            previousState = cur,
            removedCount = removedCount,
            label = "Cleared $removedCount upcoming"
        )
        val next = cur.copy(items = cur.items.subList(0, cur.currentIndex + 1).toList())
        _state.value = next
        next
    }

    /**
     * Jumps to [index]. Songs before [index] remain in history so the user can scroll up.
     */
    fun jumpTo(index: Int): QueueState = synchronized(lock) {
        val cur = _state.value
        if (index !in cur.items.indices) return@synchronized cur
        val next = cur.copy(currentIndex = index)
        _state.value = next
        next
    }

    /**
     * Marks a queue item as unavailable (deleted local file, removed download, unresolvable stream).
     */
    fun markUnavailable(queueItemId: String, unavailable: Boolean = true): QueueState = synchronized(lock) {
        val cur = _state.value
        val idx = cur.items.indexOfFirst { it.queueItemId == queueItemId }
        if (idx < 0) return@synchronized cur
        val updated = cur.items.toMutableList()
        updated[idx] = updated[idx].copy(isUnavailable = unavailable)
        val next = cur.copy(items = updated)
        _state.value = next
        next
    }

    /**
     * Marks all queue items matching [trackId] as unavailable.
     */
    fun markTrackUnavailable(trackId: String, unavailable: Boolean = true): QueueState = synchronized(lock) {
        val cur = _state.value
        if (cur.items.none { it.track.id == trackId }) return@synchronized cur
        val updated = cur.items.map { item ->
            if (item.track.id == trackId) item.copy(isUnavailable = unavailable) else item
        }
        val next = cur.copy(items = updated)
        _state.value = next
        next
    }

    /**
     * Toggles Shuffle mode:
     * - Turning ON: keeps history (`0..currentIndex`), keeps `PLAY_NEXT` items pinned immediately
     *   after `currentIndex`, and shuffles only the remaining upcoming items.
     * - Turning OFF: restores upcoming non-`PLAY_NEXT` items to their [QueueItem.originalOrder]
     *   while keeping the active track and `PLAY_NEXT` items in place.
     */
    fun toggleShuffle(): QueueState = synchronized(lock) {
        val cur = _state.value
        val nextShuffle = !cur.shuffleEnabled
        if (cur.items.isEmpty() || cur.currentIndex !in cur.items.indices) {
            val next = cur.copy(shuffleEnabled = nextShuffle)
            _state.value = next
            return@synchronized next
        }

        val prefix = cur.items.subList(0, cur.currentIndex + 1)
        val upcoming = cur.items.subList(cur.currentIndex + 1, cur.items.size)
        val playNextPinned = upcoming.takeWhile { it.section == QueueSection.PLAY_NEXT }
        val rest = upcoming.drop(playNextPinned.size)

        val reorderedRest = if (nextShuffle) {
            shuffleOrderer?.invoke(rest) ?: rest.shuffled(random)
        } else {
            // Restore original order, keeping USER_QUEUE ahead of CONTEXT / AUTO_SUGGESTED
            val userQueue = rest.filter { it.section == QueueSection.USER_QUEUE }.sortedBy { it.originalOrder }
            val others = rest.filterNot { it.section == QueueSection.USER_QUEUE }.sortedBy { it.originalOrder }
            userQueue + others
        }

        val next = cur.copy(
            items = prefix + playNextPinned + reorderedRest,
            shuffleEnabled = nextShuffle
        )
        _state.value = next
        next
    }

    fun cycleRepeatMode(): QueueState = synchronized(lock) {
        val cur = _state.value
        val nextMode = when (cur.repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        val next = cur.copy(repeatMode = nextMode)
        _state.value = next
        next
    }

    fun setRepeatMode(mode: RepeatMode): QueueState = synchronized(lock) {
        val next = _state.value.copy(repeatMode = mode)
        _state.value = next
        next
    }

    /**
     * Resolves the next playable index respecting [RepeatMode] and skipping unavailable items.
     * - [RepeatMode.ONE] with [userInitiated] == false returns `currentIndex` (repeats active track).
     * - [RepeatMode.ONE] with [userInitiated] == true advances to the next track like normal skip.
     * - [RepeatMode.ALL] wraps around to index 0 after the end of the queue.
     * - [RepeatMode.OFF] returns `null` when no playable upcoming track remains.
     */
    fun peekNextPlayableIndex(userInitiated: Boolean = false): Int? = synchronized(lock) {
        val cur = _state.value
        if (cur.items.isEmpty() || cur.currentIndex !in cur.items.indices) return@synchronized null

        if (!userInitiated && cur.repeatMode == RepeatMode.ONE) {
            return@synchronized cur.currentIndex
        }

        // Search forward from currentIndex + 1
        for (i in (cur.currentIndex + 1) until cur.items.size) {
            if (!cur.items[i].isUnavailable) return@synchronized i
        }

        // Wrap around on RepeatMode.ALL
        if (cur.repeatMode == RepeatMode.ALL) {
            for (i in 0..cur.currentIndex) {
                if (!cur.items[i].isUnavailable) return@synchronized i
            }
        }
        null
    }

    /**
     * Resolves the previous playable index respecting [RepeatMode.ALL] wrap-around and skipping
     * unavailable items.
     */
    fun peekPreviousPlayableIndex(): Int? = synchronized(lock) {
        val cur = _state.value
        if (cur.items.isEmpty() || cur.currentIndex !in cur.items.indices) return@synchronized null

        for (i in (cur.currentIndex - 1) downTo 0) {
            if (!cur.items[i].isUnavailable) return@synchronized i
        }
        if (cur.repeatMode == RepeatMode.ALL) {
            for (i in cur.items.lastIndex downTo cur.currentIndex) {
                if (!cur.items[i].isUnavailable) return@synchronized i
            }
        }
        null
    }

    /**
     * Replaces ONLY the upcoming items strictly after [QueueState.currentIndex] with [upcomingTracks],
     * leaving the currently playing track and history untouched.
     */
    fun replaceUpcomingPreservingCurrent(upcomingTracks: List<Track>): QueueState = synchronized(lock) {
        val cur = _state.value
        if (cur.items.isEmpty() || cur.currentIndex !in cur.items.indices) return@synchronized cur
        val prefix = cur.items.subList(0, cur.currentIndex + 1)
        val newUpcoming = upcomingTracks.map { track ->
            QueueItem(
                queueItemId = newId(),
                track = track,
                section = QueueSection.CONTEXT,
                originalOrder = nextOriginalOrder++
            )
        }
        val next = cur.copy(items = prefix + newUpcoming)
        _state.value = next
        next
    }

    private fun newId(): String = UUID.randomUUID().toString()
}
