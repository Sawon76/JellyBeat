package com.example.audio

import androidx.compose.runtime.Immutable
import com.example.model.RepeatMode
import com.example.model.Track
import java.util.UUID

/**
 * Logical priority tier of a track inside the playback queue.
 * Ordering after the active track (`currentIndex`):
 *   1. [PLAY_NEXT]      — User-tapped "Play Next" items (FIFO within this group)
 *   2. [USER_QUEUE]     — User-tapped "Add to Queue" items (before source context)
 *   3. [CONTEXT]        — Album / playlist / artist context that started playback
 *   4. [AUTO_SUGGESTED] — Taste-matched / Smart Playlist tracks appended near queue end
 */
enum class QueueSection {
    PLAY_NEXT,
    USER_QUEUE,
    CONTEXT,
    AUTO_SUGGESTED
}

/**
 * A single entry in the playback queue.
 * [queueItemId] is a unique stable identifier separate from [Track.id], allowing the same song
 * to appear multiple times in the queue with independent drag/remove/multi-select state.
 */
@Immutable
data class QueueItem(
    val queueItemId: String = UUID.randomUUID().toString(),
    val track: Track,
    val section: QueueSection = QueueSection.CONTEXT,
    val originalOrder: Int = 0,
    val isUnavailable: Boolean = false
)

/**
 * Snapshot of the entire playback queue, serving as the single source of truth for
 * playback, Media3 notifications, lock screen, mini player, lyrics, and QueueScreen.
 */
@Immutable
data class QueueState(
    val items: List<QueueItem> = emptyList(),
    val currentIndex: Int = -1,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val sourceLabel: String = ""
) {
    val currentItem: QueueItem?
        get() = items.getOrNull(currentIndex)

    val currentTrack: Track?
        get() = currentItem?.track

    val tracks: List<Track>
        get() = items.map { it.track }

    val historyItems: List<QueueItem>
        get() = if (currentIndex > 0) items.subList(0, currentIndex.coerceAtMost(items.size)) else emptyList()

    val upcomingItems: List<QueueItem>
        get() = if (currentIndex in items.indices && currentIndex + 1 < items.size) {
            items.subList(currentIndex + 1, items.size)
        } else {
            emptyList()
        }

    val upcomingUserItems: List<QueueItem>
        get() = upcomingItems.filter {
            it.section == QueueSection.PLAY_NEXT || it.section == QueueSection.USER_QUEUE
        }

    val upcomingContextAndAutoItems: List<QueueItem>
        get() = upcomingItems.filter {
            it.section == QueueSection.CONTEXT || it.section == QueueSection.AUTO_SUGGESTED
        }
}

/**
 * Undo snapshot captured before a single or batch removal so the user can restore removed items
 * in their exact prior positions via Snackbar Undo.
 */
data class QueueRemovalUndo(
    val previousState: QueueState,
    val removedCount: Int,
    val label: String
)
