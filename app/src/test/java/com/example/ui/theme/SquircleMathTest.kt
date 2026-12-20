package com.example.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SquircleMathTest {

    @Test
    fun workedExample_R20_s06_matchesFigmaAppleAlgorithm() {
        val params = SquirclePathGenerator.computeCornerParams(
            width = 200f,
            height = 200f,
            rawRadius = 20f,
            rawSmoothing = 0.6f
        )

        assertEquals(20f, params.radius, 0.001f)
        assertEquals(0.6f, params.smoothing, 0.001f)
        assertEquals(32f, params.p, 0.001f)
        assertEquals(36f, params.arcMeasureDeg, 0.01f)
        assertEquals(8.740f, params.arcSectionLen, 0.005f)
        assertEquals(27f, params.angleAlphaDeg, 0.01f)
        assertEquals(4.802f, params.p3p4Distance, 0.005f)
        assertEquals(27f, params.angleBetaDeg, 0.01f)
        assertEquals(4.279f, params.c, 0.005f)
        assertEquals(2.180f, params.d, 0.005f)
        assertEquals(5.600f, params.b, 0.005f)
        assertEquals(11.200f, params.a, 0.005f)
    }

    @Test
    fun smoothingZero_degeneratesToOrdinaryCircularArc() {
        val params = SquirclePathGenerator.computeCornerParams(
            width = 100f,
            height = 100f,
            rawRadius = 20f,
            rawSmoothing = 0f
        )

        assertEquals(20f, params.p, 0.001f)
        assertEquals(90f, params.arcMeasureDeg, 0.01f)
        assertEquals(0f, params.angleAlphaDeg, 0.01f)
        assertEquals(0f, params.d, 0.001f)
    }

    @Test
    fun verySmallBox_clampsRadiusAndReducesSmoothing() {
        // Box height is 30 -> maxRadius = 15. Requested R = 24 -> clamped to 15, s reduced to 0.
        val params = SquirclePathGenerator.computeCornerParams(
            width = 120f,
            height = 30f,
            rawRadius = 24f,
            rawSmoothing = 0.6f
        )

        assertEquals(15f, params.radius, 0.001f)
        assertEquals(0f, params.smoothing, 0.001f)
        assertEquals(15f, params.p, 0.001f)
    }

    @Test
    fun wideBox_reducesSmoothingSoCurveFitsHalfHeight() {
        // Box height is 50 -> maxRadius = 25. Requested R = 20, s = 0.6 -> p = 32 > 25.
        val params = SquirclePathGenerator.computeCornerParams(
            width = 300f,
            height = 50f,
            rawRadius = 20f,
            rawSmoothing = 0.6f
        )

        assertEquals(20f, params.radius, 0.001f)
        assertEquals(0.25f, params.smoothing, 0.001f)
        assertEquals(25f, params.p, 0.001f)
        assertTrue(params.b >= 0f)
        assertTrue(params.a >= 0f)
    }

    @Test
    fun zeroRadius_returnsSharpCornerParams() {
        val params = SquirclePathGenerator.computeCornerParams(
            width = 100f,
            height = 100f,
            rawRadius = 0f,
            rawSmoothing = 0.6f
        )

        assertEquals(0f, params.radius, 0.001f)
        assertEquals(0f, params.p, 0.001f)
        assertEquals(0f, params.arcMeasureDeg, 0.001f)
    }
}
