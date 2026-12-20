package com.example.share

import com.example.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.zip.GZIPOutputStream

@RunWith(RobolectricTestRunner::class)
class JellyBeatPlaylistShareTest {

    private fun sampleUnicodeTracks(): List<Track> = listOf(
        Track(id = "yt_bn1", title = "ভালোবাসার গান 🎶", artist = "অরিজিৎ সিং", album = "রাত", durationMs = 240_000L),
        Track(id = "yt_hi1", title = "तुम ही हो", artist = "अरिजीत सिंह", album = "आशिकी", durationMs = 262_000L),
        Track(id = "yt_ko1", title = "사랑해", artist = "아이유", durationMs = 198_000L),
        Track(id = "yt_ja1", title = "ありがとう", artist = "宇多田ヒカル", durationMs = 215_000L),
        Track(id = "yt_ar1", title = "حبيبي", artist = "فيروز", durationMs = 205_000L)
    )

    @Test
    fun fileRoundTrip_preservesUnicodeAndEmoji_andOmitsSharerByDefault() {
        val payload = JellyBeatPlaylistShare.buildPayload(
            name = "Mix বাংলা 🎵",
            description = "Offline test",
            tracks = sampleUnicodeTracks(),
            includeSharerName = false,
            sharerName = "SecretUser"
        )
        assertNull(payload.sharedBy)

        val gz = JellyBeatPlaylistShare.encodeToGzipBytes(payload)
        val res = JellyBeatPlaylistShare.decodeFromGzipBytes(gz)
        assertTrue(res is JellyBeatPlaylistShare.DecodeResult.Success)
        val decoded = (res as JellyBeatPlaylistShare.DecodeResult.Success).payload
        assertEquals("Mix বাংলা 🎵", decoded.name)
        assertEquals(5, decoded.tracks.size)
        assertEquals("ভালোবাসার গান 🎶", decoded.tracks[0].title)
        assertEquals("तुम ही हो", decoded.tracks[1].title)
        assertEquals("사랑해", decoded.tracks[2].title)
        assertEquals("ありがとう", decoded.tracks[3].title)
        assertEquals("حبيبي", decoded.tracks[4].title)
        assertNull(decoded.sharedBy)
    }

    @Test
    fun shareCodeRoundTrip_handlesSurroundingTextAndNewlines() {
        val payload = JellyBeatPlaylistShare.buildPayload(
            name = "Late Night",
            description = "",
            tracks = sampleUnicodeTracks()
        )
        val code = JellyBeatPlaylistShare.encodeToShareCode(payload)
        assertTrue(code.startsWith(JellyBeatPlaylistShare.CODE_PREFIX))

        val pasted = "Hey check this out!\n${JellyBeatPlaylistShare.formatShareTextMessage(payload, code)}\nEnjoy!"
        val res = JellyBeatPlaylistShare.decodeShareCode(pasted)
        assertTrue(res is JellyBeatPlaylistShare.DecodeResult.Success)
        assertEquals(5, (res as JellyBeatPlaylistShare.DecodeResult.Success).payload.tracks.size)
    }

    @Test
    fun shareCode_detectsCorruptedChecksum() {
        val payload = JellyBeatPlaylistShare.buildPayload("Test", "", sampleUnicodeTracks())
        val code = JellyBeatPlaylistShare.encodeToShareCode(payload)
        val tampered = code.dropLast(1) + if (code.last() == 'A') 'B' else 'A'
        val res = JellyBeatPlaylistShare.decodeShareCode(tampered)
        assertTrue(res is JellyBeatPlaylistShare.DecodeResult.Error)
        assertTrue((res as JellyBeatPlaylistShare.DecodeResult.Error).message.contains("Checksum", ignoreCase = true))
    }

    @Test
    fun futureSchemaVersion_promptsUpdate() {
        val json = """{"format":"jellybeat-playlist","version":99,"name":"Future","tracks":[]}"""
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { it.write(json.toByteArray(StandardCharsets.UTF_8)) }
        val res = JellyBeatPlaylistShare.decodeFromGzipBytes(bos.toByteArray())
        assertTrue(res is JellyBeatPlaylistShare.DecodeResult.Error)
        assertTrue((res as JellyBeatPlaylistShare.DecodeResult.Error).message.contains("update JellyBeat", ignoreCase = true))
    }

    @Test
    fun unknownFieldsIgnored_andControlCharsStripped() {
        val json = """{"format":"jellybeat-playlist","version":1,"name":"Clean\u0007Name","extraField":"ignored","tracks":[{"title":"Song\u0000One","artist":"Art","durationMs":180000,"unknown":123}]}"""
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { it.write(json.toByteArray(StandardCharsets.UTF_8)) }
        val res = JellyBeatPlaylistShare.decodeFromGzipBytes(bos.toByteArray())
        assertTrue(res is JellyBeatPlaylistShare.DecodeResult.Success)
        val p = (res as JellyBeatPlaylistShare.DecodeResult.Success).payload
        assertEquals("CleanName", p.name)
        assertEquals("SongOne", p.tracks[0].title)
    }

    @Test
    fun multiPartSplitAndCombine_worksForLargePlaylists() {
        val rng = java.util.Random(42L)
        val chars = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789 "
        fun randStr(len: Int): String = buildString(len) {
            repeat(len) { append(chars[rng.nextInt(chars.length)]) }
        }
        val bigTracks = (1..400).map { i ->
            Track(
                id = "yt_${randStr(11).replace(' ', 'x')}",
                title = "Track $i ${randStr(48)}",
                artist = "Artist ${randStr(24)}",
                album = "Album ${randStr(24)}",
                durationMs = 180_000L + i * 100L
            )
        }
        val payload = JellyBeatPlaylistShare.buildPayload("Big List", "Stress test", bigTracks)
        val parts = JellyBeatPlaylistShare.encodeToShareCodeParts(payload)
        assertTrue(parts.size >= 2)
        assertFalse(JellyBeatPlaylistShare.canEncodeAsQr(payload))

        val collected = mutableMapOf<Int, String>()
        var total = 0
        parts.forEach { raw ->
            val r = JellyBeatPlaylistShare.decodeShareCode(raw)
            assertTrue(r is JellyBeatPlaylistShare.DecodeResult.PartReceived)
            val pr = r as JellyBeatPlaylistShare.DecodeResult.PartReceived
            total = pr.totalParts
            collected[pr.partIndex] = pr.chunk
        }
        val combined = JellyBeatPlaylistShare.combineAndDecodeParts(collected, total)
        assertTrue(combined is JellyBeatPlaylistShare.DecodeResult.Success)
        assertEquals(400, (combined as JellyBeatPlaylistShare.DecodeResult.Success).payload.tracks.size)
    }

    @Test
    fun invalidInputs_failSafely() {
        assertTrue(JellyBeatPlaylistShare.decodeShareCode("no code here") is JellyBeatPlaylistShare.DecodeResult.Error)
        assertTrue(JellyBeatPlaylistShare.decodeShareCode("JB1:12345678:!!!bad!!!") is JellyBeatPlaylistShare.DecodeResult.Error)
        assertTrue(JellyBeatPlaylistShare.decodeFromGzipBytes(ByteArray(0)) is JellyBeatPlaylistShare.DecodeResult.Error)
        val junkB64 = Base64.getUrlEncoder().withoutPadding().encodeToString("not-gzip".toByteArray())
        assertTrue(JellyBeatPlaylistShare.decodeShareCode("JB1:00000000:$junkB64") is JellyBeatPlaylistShare.DecodeResult.Error)
        assertTrue(JellyBeatPlaylistShare.decodeShareLink("https://example.web.app/p") is JellyBeatPlaylistShare.DecodeResult.Error)
        assertTrue(JellyBeatPlaylistShare.decodeShareLink("https://example.web.app/p#bad") is JellyBeatPlaylistShare.DecodeResult.Error)
    }

    @Test
    fun shareLinkRoundTrip_andPasteIntoShareCodeDecoder() {
        val payload = JellyBeatPlaylistShare.buildPayload(
            name = "Link Mix <script>alert(1)</script> বাংলা",
            description = "",
            tracks = sampleUnicodeTracks()
        )
        val link = JellyBeatPlaylistShare.encodeToShareLink(payload, domain = "demo.web.app")
        assertTrue(link != null && link.startsWith("https://demo.web.app/p#"))
        assertTrue(link!!.length <= JellyBeatPlaylistShare.MAX_LINK_CHARS)

        val direct = JellyBeatPlaylistShare.decodeShareLink(link)
        assertTrue(direct is JellyBeatPlaylistShare.DecodeResult.Success)
        val directPayload = (direct as JellyBeatPlaylistShare.DecodeResult.Success).payload
        assertEquals(5, directPayload.tracks.size)
        assertEquals("Link Mix <script>alert(1)</script> বাংলা", directPayload.name)

        // Pasting full link with surrounding chat text into Paste share code works identically
        val pasted = "Check this playlist!\n$link\nOpen in JellyBeat"
        val viaCode = JellyBeatPlaylistShare.decodeShareCode(pasted)
        assertTrue(viaCode is JellyBeatPlaylistShare.DecodeResult.Success)
        assertEquals(directPayload.tracks.map { it.title }, (viaCode as JellyBeatPlaylistShare.DecodeResult.Success).payload.tracks.map { it.title })
    }

    @Test
    fun shareLink_returnsNullWhenExceedingLimit() {
        val rng = java.util.Random(7L)
        val chars = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789 "
        fun randStr(len: Int): String = buildString(len) {
            repeat(len) { append(chars[rng.nextInt(chars.length)]) }
        }
        val hugeTracks = (1..200).map { i ->
            Track(id = "yt_${i}x", title = "Song $i ${randStr(40)}", artist = "Artist ${randStr(20)}", durationMs = 190_000L)
        }
        val payload = JellyBeatPlaylistShare.buildPayload("Huge", "", hugeTracks)
        assertNull(JellyBeatPlaylistShare.encodeToShareLink(payload, domain = "demo.web.app"))
    }
}
