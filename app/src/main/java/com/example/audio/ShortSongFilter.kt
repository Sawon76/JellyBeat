package com.example.audio

import com.example.model.Track

/**
 * Single source of truth for hiding and skipping short audio tracks
 * (voice notes, ringtones, notification sounds, clips, short intros).
 *
 * Never hardcode `60_000L` elsewhere — always reference [MIN_SONG_DURATION_MS].
 */
object ShortSongFilter {
    /** Default minimum allowed song duration: exactly 60,000 ms (1 minute). */
    const val MIN_SONG_DURATION_MS: Long = 60_000L

    /** Preset duration choices exposed in Settings. */
    val PRESET_DURATIONS_MS: List<Long> = listOf(
        30_000L,
        MIN_SONG_DURATION_MS,
        90_000L,
        120_000L
    )

    /**
     * Returns `true` if a track with [durationMs] is allowed to be shown / played.
     *
     * Rules:
     * - If [enabled] is `false`, all tracks are allowed.
     * - If [durationMs] is `null`, `0`, or negative (unknown duration), it is ALLOWED at list
     *   level so the real duration can be resolved by `MediaMetadataRetriever` or ExoPlayer
     *   (Layer 3 enforces the threshold once real duration is known).
     * - Otherwise, allowed iff `durationMs >= thresholdMs`.
     */
    fun isDurationAllowed(
        durationMs: Long?,
        enabled: Boolean = true,
        thresholdMs: Long = MIN_SONG_DURATION_MS
    ): Boolean {
        if (!enabled) return true
        val dur = durationMs ?: return true
        if (dur <= 0L) return true
        return dur >= thresholdMs.coerceAtLeast(1_000L)
    }

    /** Convenience check for a [Track] model. */
    fun isAllowed(
        track: Track,
        enabled: Boolean = true,
        thresholdMs: Long = MIN_SONG_DURATION_MS
    ): Boolean = isDurationAllowed(track.durationMs, enabled, thresholdMs)

    /** Filters a list of [Track]s according to the active short-song setting. */
    fun filterTracks(
        tracks: List<Track>,
        enabled: Boolean = true,
        thresholdMs: Long = MIN_SONG_DURATION_MS
    ): List<Track> {
        if (!enabled) return tracks
        return tracks.filter { isAllowed(it, enabled = true, thresholdMs = thresholdMs) }
    }

    /** Human-readable label for notifications and settings chips. */
    fun formatThresholdLabel(thresholdMs: Long): String {
        val sec = (thresholdMs / 1000L).coerceAtLeast(1L)
        return when {
            sec == 60L -> "1 minute"
            sec % 60L == 0L -> "${sec / 60L} minutes"
            else -> "$sec seconds"
        }
    }

    /** Compact label for segmented selector buttons. */
    fun formatCompactLabel(thresholdMs: Long): String {
        val sec = (thresholdMs / 1000L).coerceAtLeast(1L)
        return when {
            sec % 60L == 0L && sec >= 120L -> "${sec / 60L} min"
            else -> "$sec s"
        }
    }

    /** Non-blocking message shown when a queue contains only short songs. */
    fun noValidTracksMessage(thresholdMs: Long): String =
        "No songs longer than ${formatThresholdLabel(thresholdMs)} found"
}

