package com.example.model

enum class TrackSource(val label: String) {
    MUSIC_CATALOG("Music"),
    LOCAL_FILE("Local File")
}

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val artworkUrl: String = "",
    val audioUrl: String = "",
    val pipedVideoId: String = "",
    val durationMs: Long = 0L,
    val source: TrackSource = TrackSource.MUSIC_CATALOG,
    val genre: String = "",
    val codecBadge: String = "M4A",
    val bitrateKbps: Int = 256,
    val isExplicit: Boolean = false,
    val releaseYear: String = "",
    val language: TrackLanguage = TrackLanguage.UNKNOWN,
    val languageConfidence: Float = 0f,
    val languageSource: LanguageSource = LanguageSource.NONE
) {
    /** YouTube videoId for catalog tracks (`yt_<id>`), or empty when unknown (e.g. legacy/local tracks). */
    fun youtubeVideoId(): String {
        if (pipedVideoId.isNotBlank()) return pipedVideoId
        return if (source == TrackSource.MUSIC_CATALOG && id.startsWith("yt_")) id.removePrefix("yt_") else ""
    }
}

data class LyricLine(
    val timeMs: Long,
    val text: String
)

data class SyncedLyrics(
    val synced: Boolean,
    val instrumental: Boolean = false,
    val source: String = "LRCLIB",
    val lines: List<LyricLine> = emptyList(),
    val plainText: String = ""
)

enum class RepeatMode(val label: String) {
    OFF("Off"),
    ALL("All"),
    ONE("One")
}

enum class EqPreset(val id: String, val label: String, val gainsMb: List<Int>) {
    FLAT("flat", "Flat", listOf(0, 0, 0, 0, 0)),
    BASS_BOOST("bass", "Bass Boost", listOf(600, 400, 0, 100, 200)),
    VOCAL("vocal", "Vocal Clarity", listOf(-200, 100, 500, 400, 100)),
    ELECTRONIC("electronic", "Electronic", listOf(500, 200, -100, 300, 500)),
    ROCK("rock", "Rock", listOf(400, 200, -150, 250, 450)),
    ACOUSTIC("acoustic", "Acoustic", listOf(200, 300, 200, 350, 200)),
    LATE_NIGHT("night", "Late Night", listOf(350, 150, 0, -100, -200)),
    CUSTOM("custom", "Custom", listOf(0, 0, 0, 0, 0));

    companion object {
        fun fromId(id: String): EqPreset = entries.firstOrNull { it.id == id } ?: FLAT
    }
}
