package com.example.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class MusicCardTitleFormatterTest {

    @Test
    fun `strips movie soundtrack and video suffixes on cards`() {
        assertEquals(
            "Purano Sei Diner Kotha",
            MusicCardTitleFormatter.cleanCardTitle("""Purano Sei Diner Kotha (From "Pather Panchali")""")
        )
        assertEquals(
            "Kesariya",
            MusicCardTitleFormatter.cleanCardTitle("""Kesariya (From "Brahmastra")""")
        )
        assertEquals(
            "Blinding Lights",
            MusicCardTitleFormatter.cleanCardTitle("Blinding Lights (Official Music Video)")
        )
        assertEquals(
            "Creepin'",
            MusicCardTitleFormatter.cleanCardTitle("Creepin' (Official Audio)")
        )
        assertEquals(
            "Tum Hi Ho",
            MusicCardTitleFormatter.cleanCardTitle("""Tum Hi Ho - From "Aashiqui 2"""")
        )
    }

    @Test
    fun `preserves remix live acoustic unplugged and reprise tags`() {
        assertEquals(
            "Blinding Lights (Remix)",
            MusicCardTitleFormatter.cleanCardTitle("Blinding Lights (Remix)")
        )
        assertEquals(
            "Hotel California (Live)",
            MusicCardTitleFormatter.cleanCardTitle("Hotel California (Live)")
        )
        assertEquals(
            "Shape of You (Acoustic)",
            MusicCardTitleFormatter.cleanCardTitle("Shape of You (Acoustic)")
        )
        assertEquals(
            "Saiyaara (Reprise)",
            MusicCardTitleFormatter.cleanCardTitle("""Saiyaara (Reprise) (From "Ek Tha Tiger")""")
        )
    }
}
