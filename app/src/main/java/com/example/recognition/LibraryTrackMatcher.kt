package com.example.recognition

import com.example.model.Track
import java.util.Locale

/**
 * Case-insensitive, punctuation-tolerant matcher that finds a recognized song in the user's
 * local JellyBeat library (local files, downloads, favorites, and saved playlists).
 */
object LibraryTrackMatcher {

    private val PAREN_NOISE = Regex("""[\(\[].*?[\)\]]""")
    private val NON_ALNUM = Regex("""[^a-z0-9\s]""")
    private val MULTI_SPACE = Regex("""\s+""")

    fun normalize(text: String): String {
        val stripped = PAREN_NOISE.replace(text.lowercase(Locale.ROOT), " ")
        val clean = NON_ALNUM.replace(stripped, " ")
        return MULTI_SPACE.replace(clean, " ").trim()
    }

    fun findBestMatch(result: RecognitionResult, libraryTracks: List<Track>): Track? {
        if (libraryTracks.isEmpty()) return null
        val targetTitle = normalize(result.title)
        val targetArtist = normalize(result.artist)
        if (targetTitle.isBlank()) return null

        // 1. Exact normalized title + artist match
        libraryTracks.firstOrNull { track ->
            normalize(track.title) == targetTitle &&
                (targetArtist.isBlank() ||
                    normalize(track.artist).contains(targetArtist) ||
                    targetArtist.contains(normalize(track.artist)))
        }?.let { return it }

        // 2. Title contains + artist overlap
        libraryTracks.firstOrNull { track ->
            val tTitle = normalize(track.title)
            val tArtist = normalize(track.artist)
            val titleMatch = tTitle == targetTitle || tTitle.contains(targetTitle) || targetTitle.contains(tTitle)
            val artistMatch = targetArtist.isBlank() || tArtist.contains(targetArtist) || targetArtist.contains(tArtist)
            titleMatch && artistMatch
        }?.let { return it }

        return null
    }
}
