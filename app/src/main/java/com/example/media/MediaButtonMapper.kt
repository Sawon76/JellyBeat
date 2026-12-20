package com.example.media

import android.view.KeyEvent

/**
 * Configurable action for long-press on headset hook (default NONE so system assistant is preserved).
 */
enum class HeadsetLongPressAction(val prefValue: String, val label: String) {
    NONE("none", "System default (Assistant)"),
    LIKE("like", "Toggle Favorite"),
    DISLIKE("dislike", "Dislike & skip");

    companion object {
        fun fromPref(raw: String?): HeadsetLongPressAction =
            entries.firstOrNull { it.prefValue.equals(raw, ignoreCase = true) } ?: NONE
    }
}

/**
 * High-level playback command resolved from a Bluetooth / wired headset key event.
 */
enum class MediaButtonCommand {
    NONE,
    TOGGLE_PLAY_PAUSE,
    PLAY,
    PAUSE,
    STOP,
    NEXT,
    PREVIOUS,
    FAST_FORWARD,
    REWIND,
    TOGGLE_LIKE,
    DISLIKE_AND_SKIP
}

/**
 * Pure, unit-testable Bluetooth & wired headset media-button state machine:
 * - Dedicated keys (`NEXT`, `PREVIOUS`, `FAST_FORWARD`, `REWIND`, `STOP`, `PLAY`, `PAUSE`) resolve immediately.
 * - Headset hook / play-pause multi-tap:
 *     1x tap -> TOGGLE_PLAY_PAUSE
 *     2x tap -> NEXT
 *     3x tap -> PREVIOUS
 * - Long press on headset hook -> configurable ([HeadsetLongPressAction.NONE] by default so
 *   the system voice assistant is never broken).
 */
class MediaButtonMapper(
    private val multiTapWindowMs: Long = DEFAULT_MULTI_TAP_WINDOW_MS
) {
    private var tapCount: Int = 0
    private var lastTapTimestampMs: Long = 0L

    data class KeyResolution(
        val immediateCommand: MediaButtonCommand = MediaButtonCommand.NONE,
        val scheduleFlushDelayMs: Long? = null,
        val consumed: Boolean = false
    )

    fun onKeyEvent(
        keyCode: Int,
        action: Int,
        isLongPress: Boolean = false,
        eventTimeMs: Long = System.currentTimeMillis(),
        longPressAction: HeadsetLongPressAction = HeadsetLongPressAction.NONE
    ): KeyResolution {
        // Long-press on headset hook: only consume if user explicitly configured LIKE or DISLIKE
        if (keyCode == KeyEvent.KEYCODE_HEADSETHOOK && isLongPress) {
            resetMultiTap()
            return when (longPressAction) {
                HeadsetLongPressAction.NONE -> KeyResolution(consumed = false)
                HeadsetLongPressAction.LIKE -> KeyResolution(
                    immediateCommand = MediaButtonCommand.TOGGLE_LIKE,
                    consumed = true
                )
                HeadsetLongPressAction.DISLIKE -> KeyResolution(
                    immediateCommand = MediaButtonCommand.DISLIKE_AND_SKIP,
                    consumed = true
                )
            }
        }

        // Act on ACTION_DOWN (or single-shot dispatch) and ignore ACTION_UP for dedicated keys
        if (action != KeyEvent.ACTION_DOWN) {
            return KeyResolution(consumed = isKnownMediaKey(keyCode))
        }

        return when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY -> {
                resetMultiTap()
                KeyResolution(immediateCommand = MediaButtonCommand.PLAY, consumed = true)
            }
            KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                resetMultiTap()
                KeyResolution(immediateCommand = MediaButtonCommand.PAUSE, consumed = true)
            }
            KeyEvent.KEYCODE_MEDIA_STOP -> {
                resetMultiTap()
                KeyResolution(immediateCommand = MediaButtonCommand.STOP, consumed = true)
            }
            KeyEvent.KEYCODE_MEDIA_NEXT -> {
                resetMultiTap()
                KeyResolution(immediateCommand = MediaButtonCommand.NEXT, consumed = true)
            }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                resetMultiTap()
                KeyResolution(immediateCommand = MediaButtonCommand.PREVIOUS, consumed = true)
            }
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                resetMultiTap()
                KeyResolution(immediateCommand = MediaButtonCommand.FAST_FORWARD, consumed = true)
            }
            KeyEvent.KEYCODE_MEDIA_REWIND -> {
                resetMultiTap()
                KeyResolution(immediateCommand = MediaButtonCommand.REWIND, consumed = true)
            }
            KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                if (eventTimeMs - lastTapTimestampMs <= multiTapWindowMs) {
                    tapCount++
                } else {
                    tapCount = 1
                }
                lastTapTimestampMs = eventTimeMs
                if (tapCount >= 3) {
                    resetMultiTap()
                    KeyResolution(immediateCommand = MediaButtonCommand.PREVIOUS, consumed = true)
                } else {
                    KeyResolution(scheduleFlushDelayMs = multiTapWindowMs, consumed = true)
                }
            }
            else -> KeyResolution(consumed = false)
        }
    }

    /**
     * Called when [multiTapWindowMs] elapses after the last headset-hook / play-pause tap.
     */
    fun flushPendingMultiTap(): MediaButtonCommand {
        val count = tapCount
        resetMultiTap()
        return when (count) {
            1 -> MediaButtonCommand.TOGGLE_PLAY_PAUSE
            2 -> MediaButtonCommand.NEXT
            in 3..Int.MAX_VALUE -> MediaButtonCommand.PREVIOUS
            else -> MediaButtonCommand.NONE
        }
    }

    fun resetMultiTap() {
        tapCount = 0
        lastTapTimestampMs = 0L
    }

    private fun isKnownMediaKey(keyCode: Int): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_HEADSETHOOK,
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
        KeyEvent.KEYCODE_MEDIA_PLAY,
        KeyEvent.KEYCODE_MEDIA_PAUSE,
        KeyEvent.KEYCODE_MEDIA_STOP,
        KeyEvent.KEYCODE_MEDIA_NEXT,
        KeyEvent.KEYCODE_MEDIA_PREVIOUS,
        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
        KeyEvent.KEYCODE_MEDIA_REWIND -> true
        else -> false
    }

    companion object {
        const val DEFAULT_MULTI_TAP_WINDOW_MS = 420L
    }
}
