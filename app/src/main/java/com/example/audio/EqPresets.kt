package com.example.audio

import kotlin.math.roundToInt

enum class EqBandType {
    LOW_SHELF,
    PEAKING,
    HIGH_SHELF
}

enum class EqPresetCategory(val label: String) {
    GENRE("Genre"),
    SOUND_SHAPING("Sound shaping"),
    VOICE_AND_SITUATION("Voice and situation")
}

data class EqBandSpec(
    val label: String,
    val type: EqBandType,
    val frequencyHz: Double,
    val q: Double
)

data class EqPresetDefinition(
    val id: String,
    val name: String,
    val category: EqPresetCategory,
    val gainsDb: List<Double>,
    val description: String
)

/**
 * Single source of truth for the 5-band parametric EQ topology and all 26 preset gain tables (in dB).
 */
object EqPresets {
    const val BAND_COUNT = 5
    const val MIN_GAIN_DB = -12.0
    const val MAX_GAIN_DB = 12.0
    const val GAIN_STEP_DB = 0.5

    val BANDS: List<EqBandSpec> = listOf(
        EqBandSpec(label = "60 Hz", type = EqBandType.LOW_SHELF, frequencyHz = 105.0, q = 0.707),
        EqBandSpec(label = "230 Hz", type = EqBandType.PEAKING, frequencyHz = 230.0, q = 0.7),
        EqBandSpec(label = "910 Hz", type = EqBandType.PEAKING, frequencyHz = 910.0, q = 0.7),
        EqBandSpec(label = "3.6 kHz", type = EqBandType.PEAKING, frequencyHz = 3600.0, q = 0.7),
        EqBandSpec(label = "14 kHz", type = EqBandType.HIGH_SHELF, frequencyHz = 9000.0, q = 0.707)
    )

    // Existing presets
    val FLAT_DB = listOf(0.0, 0.0, 0.0, 0.0, 0.0)
    val BASS_BOOST_DB = listOf(5.0, 3.0, 0.0, 0.0, 0.0)
    val VOCAL_CLARITY_DB = listOf(-2.0, -1.0, 2.0, 3.0, 1.0)
    val ELECTRONIC_DB = listOf(4.0, 1.0, -2.0, 1.0, 3.0)
    val ROCK_DB = listOf(3.0, 1.0, -1.0, 2.0, 2.0)
    val ACOUSTIC_DB = listOf(2.0, 1.0, 0.0, 1.0, 2.0)
    val LATE_NIGHT_DB = listOf(-4.0, -1.0, 1.0, 1.0, -2.0)

    // New Genre presets
    val POP_DB = listOf(1.0, 0.0, 1.0, 3.0, 2.0)
    val HIP_HOP_DB = listOf(5.0, 3.0, -1.0, 0.0, 1.0)
    val RNB_DB = listOf(3.0, 2.0, -1.0, 2.0, 1.0)
    val DANCE_DB = listOf(5.0, 1.0, -1.0, 2.0, 2.0)
    val METAL_DB = listOf(4.0, 1.0, -3.0, 2.0, 3.0)
    val JAZZ_DB = listOf(2.0, 2.0, -1.0, 1.0, 2.0)
    val CLASSICAL_DB = listOf(2.0, 0.0, -1.0, 0.0, 2.0)
    val COUNTRY_DB = listOf(0.0, 1.0, 1.0, 2.0, 2.0)
    val LATIN_DB = listOf(3.0, 0.0, -1.0, 2.0, 4.0)
    val REGGAE_DB = listOf(4.0, 0.0, -2.0, 2.0, 0.0)
    val PIANO_DB = listOf(0.0, -1.0, 1.0, 2.0, 1.0)

    // New Sound shaping presets
    val WARM_DB = listOf(2.0, 3.0, 0.0, -1.0, -3.0)
    val TREBLE_BOOST_DB = listOf(0.0, 0.0, 0.0, 3.0, 5.0)
    val BASS_REDUCER_DB = listOf(-5.0, -3.0, 0.0, 0.0, 0.0)
    val TREBLE_REDUCER_DB = listOf(0.0, 0.0, 0.0, -3.0, -5.0)

    // New Voice and listening situation presets
    val LOUDNESS_DB = listOf(5.0, 1.0, -2.0, 0.0, 4.0)
    val SMALL_SPEAKERS_DB = listOf(-3.0, 3.0, 1.0, 2.0, 2.0)

    val ALL_DEFINITIONS: List<EqPresetDefinition> = listOf(
        // Flat first, existing presets next
        EqPresetDefinition("flat", "Flat", EqPresetCategory.SOUND_SHAPING, FLAT_DB, "Neutral, uncolored sound"),
        EqPresetDefinition("bass", "Bass Boost", EqPresetCategory.SOUND_SHAPING, BASS_BOOST_DB, "Deeper sub-bass and warmth"),
        EqPresetDefinition("vocal", "Vocal Clarity", EqPresetCategory.VOICE_AND_SITUATION, VOCAL_CLARITY_DB, "Present vocals, reduced mud"),
        EqPresetDefinition("electronic", "Electronic", EqPresetCategory.GENRE, ELECTRONIC_DB, "Deep bass and crisp highs"),
        EqPresetDefinition("rock", "Rock", EqPresetCategory.GENRE, ROCK_DB, "Punchy lows and lively guitars"),
        EqPresetDefinition("acoustic", "Acoustic", EqPresetCategory.GENRE, ACOUSTIC_DB, "Natural warmth and string detail"),
        EqPresetDefinition("night", "Late Night", EqPresetCategory.VOICE_AND_SITUATION, LATE_NIGHT_DB, "Gentle lows and highs for quiet listening"),
        // 11 new Genre presets
        EqPresetDefinition("pop", "Pop", EqPresetCategory.GENRE, POP_DB, "Forward vocals and sparkle"),
        EqPresetDefinition("hip_hop", "Hip-Hop", EqPresetCategory.GENRE, HIP_HOP_DB, "Heavy, full low end"),
        EqPresetDefinition("rnb", "R&B", EqPresetCategory.GENRE, RNB_DB, "Smooth bass, clear voice"),
        EqPresetDefinition("dance", "Dance", EqPresetCategory.GENRE, DANCE_DB, "Punchy kick and lively top"),
        EqPresetDefinition("metal", "Metal", EqPresetCategory.GENRE, METAL_DB, "Scooped mids, sharp attack"),
        EqPresetDefinition("jazz", "Jazz", EqPresetCategory.GENRE, JAZZ_DB, "Warm bass, open cymbals"),
        EqPresetDefinition("classical", "Classical", EqPresetCategory.GENRE, CLASSICAL_DB, "Gentle and natural"),
        EqPresetDefinition("country", "Country", EqPresetCategory.GENRE, COUNTRY_DB, "Clear voice and strings"),
        EqPresetDefinition("latin", "Latin", EqPresetCategory.GENRE, LATIN_DB, "Bright percussion"),
        EqPresetDefinition("reggae", "Reggae", EqPresetCategory.GENRE, REGGAE_DB, "Deep bass, crisp offbeat"),
        EqPresetDefinition("piano", "Piano", EqPresetCategory.GENRE, PIANO_DB, "Defined notes, less mud"),
        // 4 new Sound shaping presets
        EqPresetDefinition("warm", "Warm", EqPresetCategory.SOUND_SHAPING, WARM_DB, "Soft and relaxed"),
        EqPresetDefinition("treble_boost", "Treble Boost", EqPresetCategory.SOUND_SHAPING, TREBLE_BOOST_DB, "More detail and air"),
        EqPresetDefinition("bass_reducer", "Bass Reducer", EqPresetCategory.SOUND_SHAPING, BASS_REDUCER_DB, "Less boom"),
        EqPresetDefinition("treble_reducer", "Treble Reducer", EqPresetCategory.SOUND_SHAPING, TREBLE_REDUCER_DB, "Less harshness"),
        // 2 new Voice and situation presets
        EqPresetDefinition("loudness", "Loudness", EqPresetCategory.VOICE_AND_SITUATION, LOUDNESS_DB, "Fuller sound at low volume"),
        EqPresetDefinition("small_speakers", "Small Speakers", EqPresetCategory.VOICE_AND_SITUATION, SMALL_SPEAKERS_DB, "For phone and tiny speakers"),
        // Custom always last
        EqPresetDefinition("custom", "Custom", EqPresetCategory.SOUND_SHAPING, FLAT_DB, "Your saved custom EQ curve")
    )

    val DEFINITIONS_BY_ID: Map<String, EqPresetDefinition> = ALL_DEFINITIONS.associateBy { it.id }

    fun quantizeDb(gainDb: Double): Double {
        val clamped = gainDb.coerceIn(MIN_GAIN_DB, MAX_GAIN_DB)
        return (clamped / GAIN_STEP_DB).roundToInt() * GAIN_STEP_DB
    }

    fun dbToMb(gainsDb: List<Double>): List<Int> =
        gainsDb.map { (quantizeDb(it) * 100.0).roundToInt() }

    fun mbToDb(gainsMb: List<Int>): DoubleArray {
        val out = DoubleArray(BAND_COUNT)
        for (i in 0 until BAND_COUNT) {
            val mb = gainsMb.getOrElse(i) { 0 }
            out[i] = quantizeDb(mb / 100.0)
        }
        return out
    }
}
