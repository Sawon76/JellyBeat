package com.example.audio

import com.example.ui.components.LivingCoverDna
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class LivingCoverDnaTest {

    @Test
    fun sameTrackId_producesIdenticalDnaAcrossRestarts() {
        val dna1 = LivingCoverDna.fromTrackId("yt_dQw4w9WgXcQ")
        val dna2 = LivingCoverDna.fromTrackId("yt_dQw4w9WgXcQ")

        assertEquals(dna1, dna2)
        assertTrue(dna1.tentacles.size in LivingCoverDna.MIN_TENTACLES..LivingCoverDna.MAX_TENTACLES)
    }

    @Test
    fun differentTrackIds_produceDistinctJellyfish() {
        val dnaA = LivingCoverDna.fromTrackId("yt_track_alpha")
        val dnaB = LivingCoverDna.fromTrackId("yt_track_beta")
        val dnaC = LivingCoverDna.fromTrackId("yt_track_gamma")

        assertNotEquals(dnaA, dnaB)
        assertNotEquals(dnaB, dnaC)
        assertNotEquals(dnaA.bellWidthRatio, dnaB.bellWidthRatio, 0.0001f)
    }

    @Test
    fun tentacleCount_alwaysBetween5And9() {
        for (i in 0 until 100) {
            val dna = LivingCoverDna.fromTrackId("song_id_$i")
            assertTrue(
                "Expected 5..9 tentacles for song_id_$i, got ${dna.tentacles.size}",
                dna.tentacles.size in 5..9
            )
        }
    }

    @Test
    fun threeBandFilter_separatesBassMidAndHighFrequencies() {
        val sr = 48_000
        fun sinePcm(freqHz: Double): ShortArray {
            val len = sr / 2 // 0.5s
            return ShortArray(len) { n ->
                (sin(2.0 * PI * freqHz * n / sr) * 20_000.0).toInt().toShort()
            }
        }

        val bassFilter = ThreeBandEnvelopeFilter(sr)
        bassFilter.processPcm16Array(sinePcm(70.0))
        assertTrue("Expected bass (${bassFilter.bass}) > high (${bassFilter.high}) on 70 Hz tone", bassFilter.bass > bassFilter.high)

        val midFilter = ThreeBandEnvelopeFilter(sr)
        midFilter.processPcm16Array(sinePcm(900.0))
        assertTrue("Expected mid (${midFilter.mid}) > bass (${midFilter.bass}) on 900 Hz tone", midFilter.mid > midFilter.bass)

        val highFilter = ThreeBandEnvelopeFilter(sr)
        highFilter.processPcm16Array(sinePcm(7_500.0))
        assertTrue("Expected high (${highFilter.high}) > bass (${highFilter.bass}) on 7.5 kHz tone", highFilter.high > highFilter.bass)
    }
}
