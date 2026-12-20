package com.example.importer

import com.example.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlaylistImporterTest {

    @Test
    fun `URL parser detects and normalizes Spotify and YouTube playlists`() {
        val sp1 = PlaylistUrlParser.parse("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M?si=12345abc")
        assertTrue(sp1 is ParsedPlaylistUrl.Spotify)
        assertEquals("37i9dQZF1DXcBWIGoYBM5M", (sp1 as ParsedPlaylistUrl.Spotify).playlistId)

        val spIntl = PlaylistUrlParser.parse("https://open.spotify.com/intl-de/playlist/37i9dQZF1DXcBWIGoYBM5M?si=xyz")
        assertTrue(spIntl is ParsedPlaylistUrl.Spotify)
        assertEquals("37i9dQZF1DXcBWIGoYBM5M", (spIntl as ParsedPlaylistUrl.Spotify).playlistId)

        val spUri = PlaylistUrlParser.parse("spotify:playlist:37i9dQZF1DXcBWIGoYBM5M")
        assertTrue(spUri is ParsedPlaylistUrl.Spotify)
        assertEquals("37i9dQZF1DXcBWIGoYBM5M", (spUri as ParsedPlaylistUrl.Spotify).playlistId)

        val sharedText = PlaylistUrlParser.parse("Listen to this! https://music.youtube.com/playlist?list=PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI")
        assertTrue(sharedText is ParsedPlaylistUrl.YouTube)
        assertEquals(
            "https://www.youtube.com/playlist?list=PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI",
            (sharedText as ParsedPlaylistUrl.YouTube).canonicalUrl
        )

        val youtuBe = PlaylistUrlParser.parse("https://youtu.be/dQw4w9WgXcQ?list=PL1234567890abcdef")
        assertTrue(youtuBe is ParsedPlaylistUrl.YouTube)
        assertEquals("PL1234567890abcdef", (youtuBe as ParsedPlaylistUrl.YouTube).listId)
    }

    @Test
    fun `URL parser rejects unsupported Spotify albums, Liked Songs, and YouTube Mixes`() {
        assertTrue(PlaylistUrlParser.parse("https://open.spotify.com/album/1DFixLWuPkv3KT3TnV35m3") is ParsedPlaylistUrl.Unsupported)
        assertTrue(PlaylistUrlParser.parse("https://open.spotify.com/collection/tracks") is ParsedPlaylistUrl.Unsupported)
        assertTrue(PlaylistUrlParser.parse("https://www.youtube.com/watch?v=abc12345678&list=RDMMabc12345678") is ParsedPlaylistUrl.Unsupported)
        assertTrue(PlaylistUrlParser.parse("https://www.youtube.com/playlist?list=WL") is ParsedPlaylistUrl.Unsupported)
        assertTrue(PlaylistUrlParser.parse("not a url at all") is ParsedPlaylistUrl.Invalid)
    }

    @Test
    fun `embed HTML parser extracts anonymous token and track list and rejects private playlists`() {
        val sampleEmbedHtml = """
            <html><head></head><body>
            <script id="__NEXT_DATA__" type="application/json">
            {
              "props": {
                "pageProps": {
                  "state": {
                    "settings": {
                      "session": {
                        "accessToken": "anon_token_xyz",
                        "accessTokenExpirationTimestampMs": 1999999999000,
                        "isAnonymous": true
                      }
                    },
                    "data": {
                      "entity": {
                        "name": "Late Night Drive",
                        "subtitle": "JellyBeat User",
                        "coverArt": {"sources": [{"url": "https://i.scdn.co/image/cover.jpg", "width": 640}]},
                        "trackList": [
                          {"uri": "spotify:track:6b2oQwSGFkzsMtQruIWm2p", "title": "Borderline", "subtitle": "Tame Impala", "duration": 237800},
                          {"uri": "spotify:track:1eyzqe2QqGZUmfcPZtrIyt", "title": "Midnight City", "subtitle": "M83", "duration": 243960}
                        ]
                      }
                    }
                  }
                }
              }
            }
            </script></body></html>
        """.trimIndent()

        val parsed = SpotifyPlaylistImporter.parseEmbedHtml(sampleEmbedHtml)
        assertNotNull(parsed)
        assertEquals("anon_token_xyz", parsed!!.accessToken)
        assertEquals("Late Night Drive", parsed.playlistName)
        assertEquals("JellyBeat User", parsed.owner)
        assertEquals("https://i.scdn.co/image/cover.jpg", parsed.coverUrl)
        assertEquals(2, parsed.embedTracks.size)
        assertEquals("Borderline", parsed.embedTracks[0].title)
        assertEquals("Tame Impala", parsed.embedTracks[0].artist)
        assertEquals(237_800L, parsed.embedTracks[0].durationMs)

        // Private / unavailable playlist marker
        val privateHtml = """<script id="__NEXT_DATA__" type="application/json">{"props":{"pageProps":{"status":404,"forbiddenReason":"PRIVATE"}}}</script>"""
        assertNull(SpotifyPlaylistImporter.parseEmbedHtml(privateHtml))
    }

    @Test
    fun `pathfinder JSON parser extracts full track metadata including album and ISRC`() {
        val samplePathfinder = """
            {
              "data": {
                "playlistV2": {
                  "name": "Synthwave Essentials",
                  "ownerV2": {"data": {"name": "Curator"}},
                  "images": {"items": [{"sources": [{"url": "https://i.scdn.co/image/pl.jpg", "width": 640}]}]},
                  "content": {
                    "totalCount": 140,
                    "items": [
                      {
                        "itemV2": {
                          "data": {
                            "__typename": "Track",
                            "uri": "spotify:track:1eyzqe2QqGZUmfcPZtrIyt",
                            "name": "Midnight City",
                            "trackDuration": {"totalMilliseconds": 243960},
                            "externalIds": {"isrc": "FR9W11101122"},
                            "artists": {"items": [{"profile": {"name": "M83"}}]},
                            "albumOfTrack": {
                              "name": "Hurry Up, We're Dreaming",
                              "coverArt": {"sources": [{"url": "https://i.scdn.co/image/alb.jpg", "width": 640}]}
                            }
                          }
                        }
                      }
                    ]
                  }
                }
              }
            }
        """.trimIndent()

        val page = SpotifyPlaylistImporter.parsePathfinderPage(samplePathfinder)
        assertNotNull(page)
        assertEquals("Synthwave Essentials", page!!.playlistName)
        assertEquals(140, page.totalCount)
        assertEquals(1, page.tracks.size)
        assertEquals("Hurry Up, We're Dreaming", page.tracks[0].album)
        assertEquals("FR9W11101122", page.tracks[0].isrc)
        assertEquals(243_960L, page.tracks[0].durationMs)
    }

    @Test
    fun `title normalization and match scoring apply duration tolerance and live-remix-cover penalties`() {
        assertEquals(
            "borderline",
            SpotifyToYouTubeMatcher.normalizeForQuery("Borderline (Remastered 2020) - Radio Edit")
        )
        assertEquals(
            "starboy",
            SpotifyToYouTubeMatcher.normalizeForQuery("Starboy (feat. Daft Punk)")
        )

        val src = SourcePlaylistTrack(
            sourceId = "sp1",
            title = "Borderline",
            artist = "Tame Impala",
            durationMs = 238_000L
        )
        val officialStudio = Track(
            id = "yt_abc12345678",
            title = "Borderline",
            artist = "Tame Impala - Topic",
            durationMs = 239_000L // within +/- 5s
        )
        val liveCover = Track(
            id = "yt_def12345678",
            title = "Borderline (Live Acoustic Cover)",
            artist = "Random Cover Band",
            durationMs = 290_000L
        )
        val slowedRemix = Track(
            id = "yt_ghi12345678",
            title = "Borderline (Slowed + Reverb Remix)",
            artist = "Tame Impala",
            durationMs = 275_000L
        )

        val studioScore = SpotifyToYouTubeMatcher.scoreCandidate(src, officialStudio)
        val liveScore = SpotifyToYouTubeMatcher.scoreCandidate(src, liveCover)
        val slowedScore = SpotifyToYouTubeMatcher.scoreCandidate(src, slowedRemix)

        assertTrue("Expected official studio track >= 0.70, was $studioScore", studioScore >= SpotifyToYouTubeMatcher.MATCH_THRESHOLD)
        assertTrue("Live cover must score much lower than studio", liveScore < 0.50)
        assertTrue("Slowed remix must be penalized below threshold", slowedScore < SpotifyToYouTubeMatcher.MATCH_THRESHOLD)

        // When Spotify track itself is a Live version, "live" must NOT be penalized
        val srcLive = src.copy(title = "Borderline (Live)")
        val ytLive = officialStudio.copy(title = "Borderline (Live)")
        val liveMatchScore = SpotifyToYouTubeMatcher.scoreCandidate(srcLive, ytLive)
        assertTrue("Matching live-to-live should score >= 0.70, was $liveMatchScore", liveMatchScore >= SpotifyToYouTubeMatcher.MATCH_THRESHOLD)
    }

    @Test
    fun `SpotifyConfig isolates endpoint and hash updates`() {
        val custom = SpotifyConfig(
            pathfinderUrl = "https://example.invalid/pathfinder/v2/query",
            playlistPersistedQueryHash = "deadbeef1234"
        )
        val url = custom.buildPathfinderPlaylistUrl("PL_TEST", offset = 100, limit = 100)
        assertTrue(url.startsWith("https://example.invalid/pathfinder/v2/query?"))
        assertTrue(url.contains("deadbeef1234"))
        assertTrue(url.contains("offset%22%3A100"))
    }
}
