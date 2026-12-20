package com.example.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class WavyProgressMathTest {

    @Test
    fun `paused state produces flat straight line with zero amplitude`() {
        val pts = WavyProgressMath.samplePlayedWave(
            startX = 8f,
            endX = 240f,
            centerY = 20f,
            amplitudePx = 7f,
            wavelengthPx = 42f,
            phaseRadians = 1.2,
            isPlaying = false
        )
        assertEquals(2, pts.size)
        assertEquals(8f, pts.first().x, 0.001f)
        assertEquals(240f, pts.last().x, 0.001f)
        assertTrue(pts.all { abs(it.y - 20f) < 0.001f })
    }

    @Test
    fun `wavelength remains strictly constant regardless of progress length`() {
        val wavelength = 40f
        val shortSeg = WavyProgressMath.samplePlayedWave(
            startX = 10f,
            endX = 130f,
            centerY = 20f,
            amplitudePx = 6f,
            wavelengthPx = wavelength,
            phaseRadians = 0.0,
            isPlaying = true,
            stepPx = 1f
        )
        val longSeg = WavyProgressMath.samplePlayedWave(
            startX = 10f,
            endX = 350f,
            centerY = 20f,
            amplitudePx = 6f,
            wavelengthPx = wavelength,
            phaseRadians = 0.0,
            isPlaying = true,
            stepPx = 1f
        )

        // Compare y values at the exact same interior x coordinate (x = 70f, away from start/end tapers)
        val yShort = shortSeg.first { abs(it.x - 70f) < 0.6f }.y
        val yLong = longSeg.first { abs(it.x - 70f) < 0.6f }.y
        assertEquals("Wave must not stretch as progress grows", yShort, yLong, 0.01f)
    }

    @Test
    fun `start and end points align cleanly with track start and thumb center`() {
        val pts = WavyProgressMath.samplePlayedWave(
            startX = 12f,
            endX = 185f,
            centerY = 18f,
            amplitudePx = 6f,
            wavelengthPx = 36f,
            phaseRadians = 0.8,
            isPlaying = true
        )
        assertTrue(pts.size > 10)
        assertEquals(12f, pts.first().x, 0.001f)
        assertEquals(185f, pts.last().x, 0.001f)
        assertEquals(18f, pts.last().y, 0.001f)
    }

    @Test
    fun `zero length returns empty and short segment tapers smoothly`() {
        val empty = WavyProgressMath.samplePlayedWave(
            startX = 10f,
            endX = 10f,
            centerY = 20f,
            amplitudePx = 6f,
            wavelengthPx = 40f,
            phaseRadians = 0.0,
            isPlaying = true
        )
        assertTrue(empty.isEmpty())

        val tiny = WavyProgressMath.samplePlayedWave(
            startX = 10f,
            endX = 24f, // shorter than 1 wavelength (40px)
            centerY = 20f,
            amplitudePx = 6f,
            wavelengthPx = 40f,
            phaseRadians = 0.0,
            isPlaying = true
        )
        assertTrue(tiny.isNotEmpty())
        assertEquals(10f, tiny.first().x, 0.001f)
        assertEquals(24f, tiny.last().x, 0.001f)
        assertTrue(tiny.all { abs(it.y - 20f) <= 6.01f })
    }

    @Test
    fun `phase index advances while playing and freezes when paused or staticOnly`() {
        assertEquals(0, WavyProgressMath.phaseIndexForTime(500L, isPlaying = false, staticOnly = false))
        assertEquals(0, WavyProgressMath.phaseIndexForTime(500L, isPlaying = true, staticOnly = true))

        val p0 = WavyProgressMath.phaseIndexForTime(0L, isPlaying = true, staticOnly = false)
        val pMid = WavyProgressMath.phaseIndexForTime(WavyProgressTokens.FLOW_PERIOD_MS / 2, isPlaying = true, staticOnly = false)
        assertTrue("Expected phase to advance over time", pMid > p0)
    }
}
