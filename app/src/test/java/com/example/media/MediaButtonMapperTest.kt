package com.example.media

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class MediaButtonMapperTest {

    @Test
    fun `single double and triple headset hook taps map to play-pause next and previous`() {
        val mapper = MediaButtonMapper(multiTapWindowMs = 400L)

        // Single tap -> schedules flush -> flushes to TOGGLE_PLAY_PAUSE
        val r1 = mapper.onKeyEvent(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_DOWN, eventTimeMs = 1000L)
        assertTrue(r1.consumed)
        assertEquals(MediaButtonCommand.NONE, r1.immediateCommand)
        assertNotNull(r1.scheduleFlushDelayMs)
        assertEquals(MediaButtonCommand.TOGGLE_PLAY_PAUSE, mapper.flushPendingMultiTap())

        // Double tap within window -> flushes to NEXT
        mapper.onKeyEvent(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_DOWN, eventTimeMs = 2000L)
        mapper.onKeyEvent(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_DOWN, eventTimeMs = 2200L)
        assertEquals(MediaButtonCommand.NEXT, mapper.flushPendingMultiTap())

        // Triple tap within window -> resolves immediately to PREVIOUS
        mapper.onKeyEvent(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_DOWN, eventTimeMs = 3000L)
        mapper.onKeyEvent(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_DOWN, eventTimeMs = 3150L)
        val r3 = mapper.onKeyEvent(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_DOWN, eventTimeMs = 3300L)
        assertEquals(MediaButtonCommand.PREVIOUS, r3.immediateCommand)
        assertEquals(MediaButtonCommand.NONE, mapper.flushPendingMultiTap())
    }

    @Test
    fun `dedicated media keys resolve immediately`() {
        val mapper = MediaButtonMapper()

        assertEquals(
            MediaButtonCommand.NEXT,
            mapper.onKeyEvent(KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.ACTION_DOWN).immediateCommand
        )
        assertEquals(
            MediaButtonCommand.PREVIOUS,
            mapper.onKeyEvent(KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.ACTION_DOWN).immediateCommand
        )
        assertEquals(
            MediaButtonCommand.PLAY,
            mapper.onKeyEvent(KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.ACTION_DOWN).immediateCommand
        )
        assertEquals(
            MediaButtonCommand.PAUSE,
            mapper.onKeyEvent(KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.ACTION_DOWN).immediateCommand
        )
        assertEquals(
            MediaButtonCommand.STOP,
            mapper.onKeyEvent(KeyEvent.KEYCODE_MEDIA_STOP, KeyEvent.ACTION_DOWN).immediateCommand
        )
        assertEquals(
            MediaButtonCommand.FAST_FORWARD,
            mapper.onKeyEvent(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.ACTION_DOWN).immediateCommand
        )
        assertEquals(
            MediaButtonCommand.REWIND,
            mapper.onKeyEvent(KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.ACTION_DOWN).immediateCommand
        )
    }

    @Test
    fun `headset long-press preserves system assistant by default and honors user config`() {
        val mapper = MediaButtonMapper()

        // Default NONE -> NOT consumed so system voice assistant still triggers
        val def = mapper.onKeyEvent(
            KeyEvent.KEYCODE_HEADSETHOOK,
            KeyEvent.ACTION_DOWN,
            isLongPress = true,
            longPressAction = HeadsetLongPressAction.NONE
        )
        assertFalse(def.consumed)
        assertEquals(MediaButtonCommand.NONE, def.immediateCommand)

        // Configured LIKE -> consumed & toggles favorite
        val like = mapper.onKeyEvent(
            KeyEvent.KEYCODE_HEADSETHOOK,
            KeyEvent.ACTION_DOWN,
            isLongPress = true,
            longPressAction = HeadsetLongPressAction.LIKE
        )
        assertTrue(like.consumed)
        assertEquals(MediaButtonCommand.TOGGLE_LIKE, like.immediateCommand)

        // Configured DISLIKE -> consumed & dislikes + skips
        val dislike = mapper.onKeyEvent(
            KeyEvent.KEYCODE_HEADSETHOOK,
            KeyEvent.ACTION_DOWN,
            isLongPress = true,
            longPressAction = HeadsetLongPressAction.DISLIKE
        )
        assertTrue(dislike.consumed)
        assertEquals(MediaButtonCommand.DISLIKE_AND_SKIP, dislike.immediateCommand)
    }

    @Test
    fun `default tonal surface tokens meet WCAG AA 4_5 to 1 contrast`() {
        val palette = MediaSurfaceTokens.extractTonalPaletteFromBitmap(null)
        val buttonContrast = wcagContrast(palette.onTonalContainer, palette.tonalContainer)
        assertTrue("Expected >= 4.5:1 button contrast, got $buttonContrast", buttonContrast >= 4.5)

        val compositedScrimOverWhite = compositeOver(MediaSurfaceTokens.SCRIM_BOTTOM_ARGB, 0xFFFFFFFF.toInt())
        val textOverScrimContrast = wcagContrast(MediaSurfaceTokens.TEXT_PRIMARY_WHITE, compositedScrimOverWhite)
        assertTrue("Expected >= 4.5:1 white text over bottom scrim, got $textOverScrimContrast", textOverScrimContrast >= 4.5)
    }

    private fun compositeOver(fgArgb: Int, bgArgb: Int): Int {
        val a = ((fgArgb ushr 24) and 0xFF) / 255.0
        val fr = (fgArgb ushr 16) and 0xFF
        val fg = (fgArgb ushr 8) and 0xFF
        val fb = fgArgb and 0xFF
        val br = (bgArgb ushr 16) and 0xFF
        val bg = (bgArgb ushr 8) and 0xFF
        val bb = bgArgb and 0xFF
        val r = (fr * a + br * (1.0 - a)).toInt().coerceIn(0, 255)
        val g = (fg * a + bg * (1.0 - a)).toInt().coerceIn(0, 255)
        val b = (fb * a + bb * (1.0 - a)).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun relativeLuminance(argb: Int): Double {
        fun lin(c: Int): Double {
            val s = c / 255.0
            return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        val r = lin((argb ushr 16) and 0xFF)
        val g = lin((argb ushr 8) and 0xFF)
        val b = lin(argb and 0xFF)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun wcagContrast(c1: Int, c2: Int): Double {
        val l1 = relativeLuminance(c1)
        val l2 = relativeLuminance(c2)
        val hi = maxOf(l1, l2)
        val lo = minOf(l1, l2)
        return (hi + 0.05) / (lo + 0.05)
    }
}
