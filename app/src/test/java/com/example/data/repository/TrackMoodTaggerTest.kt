package com.example.data.repository

import com.example.model.SyncedLyrics
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackMoodTaggerTest {

    @Test
    fun `never guesses mood when no real genre, tempo, energy, or lyrics exist`() {
        val tags = TrackMoodTagger.tag(genre = "Music", tempoBpm = -1f, energy = -1f, lyrics = null)
        assertTrue("Should not invent moods without real signals", tags.moods.isEmpty())
    }

    @Test
    fun `tags Dance, Workout, and Party from real BPM, energy, and genre`() {
        val tags = TrackMoodTagger.tag(
            genre = "EDM",
            tempoBpm = 128f,
            energy = 0.84f
        )
        assertTrue(TrackMood.DANCE in tags.moods)
        assertTrue(TrackMood.WORKOUT in tags.moods)
        assertTrue(TrackMood.PARTY in tags.moods)
        assertFalse(TrackMood.SLEEP in tags.moods)
        assertFalse(TrackMood.CALM in tags.moods)
    }

    @Test
    fun `tags Calm, Sleep, and Focus for slow low-energy instrumental ambient`() {
        val tags = TrackMoodTagger.tag(
            genre = "Ambient",
            tempoBpm = 72f,
            energy = 0.22f,
            isInstrumental = true
        )
        assertTrue(TrackMood.CALM in tags.moods)
        assertTrue(TrackMood.SLEEP in tags.moods)
        assertTrue(TrackMood.FOCUS in tags.moods)
        assertFalse(TrackMood.DANCE in tags.moods)
        assertFalse(TrackMood.WORKOUT in tags.moods)
    }

    @Test
    fun `tags Romantic and Sad from multilingual lyrics themes`() {
        val romanticHindi = TrackMoodTagger.tag(
            genre = "Bollywood",
            tempoBpm = 90f,
            energy = 0.45f,
            lyrics = SyncedLyrics(
                synced = false,
                plainText = "Tera pyaar mera ishq mohabbat sanam humsafar dhadkan baahon mein piya"
            )
        )
        assertTrue(TrackMood.ROMANTIC in romanticHindi.moods)

        val sadBangla = TrackMoodTagger.tag(
            genre = "Indie",
            tempoBpm = 78f,
            energy = 0.35f,
            lyrics = SyncedLyrics(
                synced = false,
                plainText = "Kosto bedona dukkho kanna oshru biroho ekla shunno hariye gechi"
            )
        )
        assertTrue(TrackMood.SAD in sadBangla.moods)
        assertTrue(TrackMood.CALM in sadBangla.moods)
    }
}
