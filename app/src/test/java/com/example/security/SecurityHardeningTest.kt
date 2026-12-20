package com.example.security

import com.example.audio.EbuR128Meter
import com.example.audio.LoudnessNormalizerService
import com.example.data.local.OfflineStoragePaths
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SecurityHardeningTest {

    @Test
    fun `sanitizeText strips control chars collapses whitespace and enforces length cap`() {
        val dirty = "  Hello\u0000\u0007\u200B   World\n\rTest  "
        assertEquals("Hello World Test", InputSanitizer.sanitizeText(dirty, maxLength = 80))
        assertEquals("Hello", InputSanitizer.sanitizeText(dirty, maxLength = 5))
        assertEquals("Fallback", InputSanitizer.sanitizeText("\u0000\u200B   ", maxLength = 40, fallback = "Fallback"))
        assertEquals("Fallback", InputSanitizer.sanitizeText(null, maxLength = 40, fallback = "Fallback"))
    }

    @Test
    fun `isValidYouTubeVideoId accepts valid 11-char IDs and rejects injection payloads`() {
        assertTrue(InputSanitizer.isValidYouTubeVideoId("dQw4w9WgXcQ"))
        assertTrue(InputSanitizer.isValidYouTubeVideoId("-_AbC012349"))

        assertFalse(InputSanitizer.isValidYouTubeVideoId(""))
        assertFalse(InputSanitizer.isValidYouTubeVideoId(null))
        assertFalse(InputSanitizer.isValidYouTubeVideoId("short"))
        assertFalse(InputSanitizer.isValidYouTubeVideoId("dQw4w9WgXcQ&list=PL123"))
        assertFalse(InputSanitizer.isValidYouTubeVideoId("--exec=rm"))
        assertFalse(InputSanitizer.isValidYouTubeVideoId("../../etc/p"))
        assertFalse(InputSanitizer.isValidYouTubeVideoId("abc 1234567"))
    }

    @Test
    fun `isSafeHttpsUrl rejects cleartext http and untrusted hosts`() {
        val allowed = setOf("github.com", "repo1.maven.org")

        assertTrue(InputSanitizer.isSafeHttpsUrl("https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp", allowed))
        assertTrue(InputSanitizer.isSafeHttpsUrl("https://objects.github.com/asset.bin", allowed))
        assertTrue(InputSanitizer.isSafeHttpsUrl("https://repo1.maven.org/maven2/test.aar", allowed))

        // Reject cleartext HTTP
        assertFalse(InputSanitizer.isSafeHttpsUrl("http://github.com/yt-dlp/yt-dlp", allowed))
        assertFalse(InputSanitizer.isSafeHttpsUrl("http://example.com/audio.m4a"))

        // Reject lookalike / suffix-spoofed hosts
        assertFalse(InputSanitizer.isSafeHttpsUrl("https://evilgithub.com/yt-dlp", allowed))
        assertFalse(InputSanitizer.isSafeHttpsUrl("https://github.com.evil.org/yt-dlp", allowed))
        assertFalse(InputSanitizer.isSafeHttpsUrl("file:///etc/passwd"))
        assertFalse(InputSanitizer.isSafeHttpsUrl("javascript:alert(1)"))
        assertFalse(InputSanitizer.isSafeHttpsUrl("not a url"))
    }

    @Test
    fun `isInsideDirectory blocks path traversal outside offline root`() {
        val root = File(System.getProperty("java.io.tmpdir"), "jellybeat_sec_test_root").canonicalFile
        val validChild = File(root, "track_123.m4a").canonicalFile
        val siblingPrefixTrick = File(root.parentFile, "${root.name}_evil/track.m4a").canonicalFile
        val parentEscape = File(root, "../../etc/passwd").canonicalFile

        assertTrue(OfflineStoragePaths.isInsideDirectory(validChild, root))
        assertFalse(OfflineStoragePaths.isInsideDirectory(siblingPrefixTrick, root))
        assertFalse(OfflineStoragePaths.isInsideDirectory(parentEscape, root))
    }

    @Test
    fun `ebuR128Meter handles silent and malformed inputs without crashing`() {
        val meter = EbuR128Meter(sampleRate = 48_000, channels = 2)
        // Pure silence -> gated loudness returns null (neutral gain)
        val silence = ShortArray(4096)
        meter.processPcm16(silence, silence.size)
        assertNull(meter.computeIntegratedLufs())

        // Non-finite inputs to computeSafeGainDb never produce NaN/Infinity or unsafe positive boost
        assertEquals(0f, LoudnessNormalizerService.computeSafeGainDb(Float.NaN, 0.5f, -14f), 0.001f)
        val infPeakGain = LoudnessNormalizerService.computeSafeGainDb(-14f, Float.POSITIVE_INFINITY, -14f)
        assertTrue(infPeakGain.isFinite() && infPeakGain <= 0f)
    }
}
