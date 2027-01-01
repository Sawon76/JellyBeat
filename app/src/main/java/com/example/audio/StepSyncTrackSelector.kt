package com.example.audio

import com.example.model.Track
import kotlin.math.abs

data class TempoMatch(
    val songBpm: Float,
    val effectiveBpm: Float,
    val multiplier: Float,
    val relativeError: Float
)

data class StepSyncSelectionResult(
    val upcomingIndex: Int,
    val track: Track,
    val match: TempoMatch,
    val withinTolerance: Boolean
)

/**
 * Pure-Kotlin tempo matching, next-song selection, and ±4% pitch-locked speed nudge helper.
 */
object StepSyncTrackSelector {

    const val DEFAULT_MATCH_TOLERANCE = 0.06f // 6%
    const val MAX_SPEED_NUDGE = 0.04f         // ±4%

    /**
     * Evaluates how well [songBpm] matches [targetPaceSpm], treating half-time (0.5x) and
     * double-time (2x) as valid matches (e.g. 60 BPM suits 120 steps/min).
     */
    fun matchTempo(songBpm: Float, targetPaceSpm: Float): TempoMatch? {
        if (!songBpm.isFinite() || songBpm <= 0f || !targetPaceSpm.isFinite() || targetPaceSpm <= 0f) {
            return null
        }
        val candidates = floatArrayOf(0.5f, 1.0f, 2.0f)
        var bestMult = 1.0f
        var bestEffective = songBpm
        var bestErr = Float.MAX_VALUE

        for (mult in candidates) {
            val eff = songBpm * mult
            val err = abs(eff - targetPaceSpm) / targetPaceSpm
            // Slight preference for 1.0x on exact ties
            if (err < bestErr - 1e-5f || (abs(err - bestErr) <= 1e-5f && mult == 1.0f)) {
                bestErr = err
                bestMult = mult
                bestEffective = eff
            }
        }
        return TempoMatch(
            songBpm = songBpm,
            effectiveBpm = bestEffective,
            multiplier = bestMult,
            relativeError = bestErr
        )
    }

    /**
     * Picks the best next song from [upcomingTracks] (never including the current track):
     * - Prefers the closest tempo within [tolerance] (6%), accounting for half/double tempo.
     * - If nothing matches within 6%, falls back to the closest known song.
     * - Returns `null` if no upcoming track has a known BPM yet.
     */
    fun selectBestUpcoming(
        upcomingTracks: List<Track>,
        bpmProvider: (String) -> Float?,
        targetPaceSpm: Float,
        tolerance: Float = DEFAULT_MATCH_TOLERANCE
    ): StepSyncSelectionResult? {
        if (upcomingTracks.isEmpty() || !targetPaceSpm.isFinite() || targetPaceSpm <= 0f) return null

        var bestResult: StepSyncSelectionResult? = null
        upcomingTracks.forEachIndexed { index, track ->
            val bpm = bpmProvider(track.id) ?: return@forEachIndexed
            val match = matchTempo(bpm, targetPaceSpm) ?: return@forEachIndexed
            val currentBest = bestResult
            if (currentBest == null || match.relativeError < currentBest.match.relativeError) {
                bestResult = StepSyncSelectionResult(
                    upcomingIndex = index,
                    track = track,
                    match = match,
                    withinTolerance = match.relativeError <= tolerance
                )
            }
        }
        return bestResult
    }

    /**
     * Computes the effective playback speed when Step Sync's optional ±4% pitch-locked speed nudge
     * is enabled. Returns [baseSpeed] unchanged when disabled, not walking, or BPM/pace is unknown.
     */
    fun computeNudgedSpeed(
        baseSpeed: Float,
        songBpm: Float?,
        targetPaceSpm: Float?,
        isWalking: Boolean,
        nudgeEnabled: Boolean,
        maxNudge: Float = MAX_SPEED_NUDGE
    ): Float {
        val safeBase = baseSpeed.coerceIn(0.5f, 2.0f)
        if (!nudgeEnabled || !isWalking || songBpm == null || targetPaceSpm == null) {
            return safeBase
        }
        val match = matchTempo(songBpm, targetPaceSpm) ?: return safeBase
        // Only nudge when the song is reasonably close to the walking pace (within 15%)
        if (match.relativeError > 0.15f) return safeBase
        val ratio = (targetPaceSpm / match.effectiveBpm).coerceIn(1f - maxNudge, 1f + maxNudge)
        return (safeBase * ratio).coerceIn(0.5f, 2.0f)
    }
}
