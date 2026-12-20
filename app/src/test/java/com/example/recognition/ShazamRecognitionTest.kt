package com.example.recognition

import com.example.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import java.util.zip.CRC32

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ShazamRecognitionTest {

    @Test
    fun `signature generation on bundled 10s test WAV is deterministic and valid`() {
        val wavStream = javaClass.classLoader?.getResourceAsStream("test_10s_16k_mono.wav")
        assertNotNull("Bundled 10s test WAV must exist in test resources", wavStream)
        val wavBytes = wavStream!!.use { it.readBytes() }
        // Standard 44-byte RIFF PCM header + 10 s * 16,000 Hz * 2 bytes = 320,044 bytes
        assertEquals(44 + 16_000 * 10 * 2, wavBytes.size)
        val pcm16kMono = wavBytes.copyOfRange(44, wavBytes.size)

        val sig1 = ShazamSignatureGenerator.generateFromPcm16kMono(pcm16kMono)
        val sig2 = ShazamSignatureGenerator.generateFromPcm16kMono(pcm16kMono)

        // Determinism
        assertEquals(sig1.uri, sig2.uri)
        assertEquals(sig1.peakCount, sig2.peakCount)
        assertEquals(10_000, sig1.sampleMs)
        assertTrue("Expected spectral peaks from 10s multi-band audio", sig1.peakCount > 0)

        // Binary header + IEEE CRC-32 validation
        val prefix = "data:audio/vnd.shazam.sig;base64,"
        assertTrue(sig1.uri.startsWith(prefix))
        val raw = Base64.getDecoder().decode(sig1.uri.removePrefix(prefix))
        assertTrue(raw.size > 56)

        val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0xCAFE2580.toInt(), bb.getInt(0))
        val storedCrc = bb.getInt(4)
        val computedCrc = CRC32().apply { update(raw, 8, raw.size - 8) }.value.toInt()
        assertEquals("CRC-32 over bytes [8..end] must match header", computedCrc, storedCrc)
        assertEquals(0x94119C00.toInt(), bb.getInt(12))
        assertEquals(3 shl 27, bb.getInt(28)) // 16 kHz sample rate ID
        assertEquals(0x40000000, bb.getInt(48))
    }

    @Test
    fun `response parser handles successful Shazam match`() {
        val sampleJson = """
            {
              "matches": [{"id": "123456", "offset": 42.5}],
              "tagid": "abc-123",
              "track": {
                "title": "Borderline",
                "subtitle": "Tame Impala",
                "url": "https://www.shazam.com/track/465595649/borderline",
                "images": {
                  "coverart": "https://is1-ssl.mzstatic.com/image/cover.jpg",
                  "coverarthq": "https://is1-ssl.mzstatic.com/image/cover_hq.jpg"
                },
                "sections": [
                  {
                    "type": "SONG",
                    "metadata": [
                      {"title": "Album", "text": "The Slow Rush"},
                      {"title": "Released", "text": "2020"}
                    ]
                  }
                ]
              }
            }
        """.trimIndent()

        val outcome = ShazamUnofficialRecognizer.parseResponse(sampleJson, nowMs = 1_700_000_000_000L)
        assertTrue(outcome is RecognitionOutcome.Match)
        val res = (outcome as RecognitionOutcome.Match).result
        assertEquals("Borderline", res.title)
        assertEquals("Tame Impala", res.artist)
        assertEquals("The Slow Rush", res.album)
        assertEquals("https://is1-ssl.mzstatic.com/image/cover_hq.jpg", res.coverArtUrl)
        assertEquals(listOf("https://www.shazam.com/track/465595649/borderline"), res.links)
        assertEquals(1_700_000_000_000L, res.recognizedAt)
    }

    @Test
    fun `response parser handles no-match response`() {
        val noMatchJson = """{"matches":[],"retryms":3000,"tagid":"xyz-999"}"""
        val outcome = ShazamUnofficialRecognizer.parseResponse(noMatchJson)
        assertEquals(RecognitionOutcome.NoMatch, outcome)
    }

    @Test
    fun `response parser handles malformed and empty error responses`() {
        assertTrue(ShazamUnofficialRecognizer.parseResponse("") is RecognitionOutcome.HttpError)
        assertTrue(ShazamUnofficialRecognizer.parseResponse("<html>502 Bad Gateway</html>") is RecognitionOutcome.HttpError)
        assertTrue(ShazamUnofficialRecognizer.parseResponse("""{"error":"blocked"}""") is RecognitionOutcome.HttpError)
    }

    @Test
    fun `endpoint config isolates URL and header changes`() {
        val custom = ShazamEndpointConfig(
            baseTagUrl = "https://example.invalid/discovery/v6/en/US/android/-/tag",
            queryParams = linkedMapOf("sync" to "true")
        )
        val built = custom.buildTagUrl(uuid1 = "UUID-1", uuid2 = "UUID-2")
        assertEquals("https://example.invalid/discovery/v6/en/US/android/-/tag/UUID-1/UUID-2?sync=true", built)
    }

    @Test
    fun `library matcher performs normalized case-insensitive title and artist match`() {
        val library = listOf(
            Track(id = "1", title = "Borderline (Single Version)", artist = "Tame Impala"),
            Track(id = "2", title = "Midnight City", artist = "M83")
        )
        val matched = LibraryTrackMatcher.findBestMatch(
            RecognitionResult(title = "borderline", artist = "tame impala"),
            library
        )
        assertNotNull(matched)
        assertEquals("1", matched?.id)

        val missing = LibraryTrackMatcher.findBestMatch(
            RecognitionResult(title = "Nonexistent Track", artist = "Nobody"),
            library
        )
        assertNull(missing)
    }
}
