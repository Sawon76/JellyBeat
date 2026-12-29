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
    val languageSource: LanguageSource = LanguageSource.NONE,
    val unavailableOnDevice: Boolean = false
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

enum class EqPreset(val id: String) {
    // Flat first, existing presets next
    FLAT("flat"),
    BASS_BOOST("bass"),
    VOCAL("vocal"),
    ELECTRONIC("electronic"),
    ROCK("rock"),
    ACOUSTIC("acoustic"),
    LATE_NIGHT("night"),
    // Genre
    POP("pop"),
    HIP_HOP("hip_hop"),
    RNB("rnb"),
    DANCE("dance"),
    METAL("metal"),
    JAZZ("jazz"),
    CLASSICAL("classical"),
    COUNTRY("country"),
    LATIN("latin"),
    REGGAE("reggae"),
    PIANO("piano"),
    // Sound shaping
    WARM("warm"),
    TREBLE_BOOST("treble_boost"),
    BASS_REDUCER("bass_reducer"),
    TREBLE_REDUCER("treble_reducer"),
    // Voice and situation
    LOUDNESS("loudness"),
    SMALL_SPEAKERS("small_speakers"),
    // Custom always last
    CUSTOM("custom");

    private val def: com.example.audio.EqPresetDefinition
        get() = com.example.audio.EqPresets.DEFINITIONS_BY_ID.getValue(id)

    val label: String get() = def.name
    val description: String get() = def.description
    val category: com.example.audio.EqPresetCategory get() = def.category
    val gainsDb: List<Double> get() = def.gainsDb
    val gainsMb: List<Int> get() = com.example.audio.EqPresets.dbToMb(def.gainsDb)

    companion object {
        fun fromId(id: String): EqPreset = entries.firstOrNull { it.id == id } ?: FLAT
    }
}
