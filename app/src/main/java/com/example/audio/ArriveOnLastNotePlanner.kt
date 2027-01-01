package com.example.audio

import com.example.model.Track
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

enum class ArriveSourceKind(val id: String, val label: String) {
    CURRENT_QUEUE("current_queue", "Current queue"),
    PLAYLIST("playlist", "Playlist"),
    LIKED("liked", "Liked songs"),
    MOST_PLAYED("most_played", "Most played");

    companion object {
        fun fromId(id: String): ArriveSourceKind =
            entries.firstOrNull { it.id == id } ?: CURRENT_QUEUE
    }
}

data class ArrivePlanResult(
    val tracks: List<Track>,
    val totalDurationSec: Int,
    val targetDurationSec: Int,
    val deltaSec: Int, // totalDurationSec - targetDurationSec
    val finaleTrackId: String?,
    val fadeOutLastSong: Boolean,
    val isShortfall: Boolean,
    val shortfallSec: Int
)

/**
 * Pure-Kotlin trip playlist planner for "Arrive on the Last Note".
 *
 * - Filters out tracks with unknown duration (`durationMs <= 0`).
 * - Accounts for playback speed and crossfade overlap between consecutive tracks.
 * - Uses whole-second 0/1 subset-sum DP (no repeats) to hit within ±30s of target.
 * - Places explicit Finale song last, or falls back to the most-played track among chosen songs.
 * - Flags `fadeOutLastSong` whenever the final song would run past the target arrival time.
 */
object ArriveOnLastNotePlanner {

    const val DEFAULT_CROSSFADE_SEC = 5
    const val MIN_TRACK_SEC_FOR_CROSSFADE = 18
    const val DEFAULT_TOLERANCE_SEC = 30
    private const val MAX_DP_SECONDS = 28_800 // 8 hours
    private const val MAX_DP_CANDIDATES = 120

    fun effectiveTrackDurationSec(track: Track, playbackSpeed: Float = 1.0f): Int {
        if (track.durationMs <= 0L) return 0
        val safeSpeed = playbackSpeed.coerceIn(0.5f, 2.0f)
        return ((track.durationMs / 1000.0) / safeSpeed).roundToInt().coerceAtLeast(1)
    }

    fun crossfadeOverlapSec(outgoingTrack: Track, crossfadeSec: Int, playbackSpeed: Float = 1.0f): Int {
        if (crossfadeSec <= 0) return 0
        val eff = effectiveTrackDurationSec(outgoingTrack, playbackSpeed)
        return if (eff >= MIN_TRACK_SEC_FOR_CROSSFADE) min(crossfadeSec, eff - 1) else 0
    }

    fun computeTotalDurationSec(
        tracks: List<Track>,
        playbackSpeed: Float = 1.0f,
        crossfadeSec: Int = DEFAULT_CROSSFADE_SEC
    ): Int {
        if (tracks.isEmpty()) return 0
        var total = 0
        for (i in tracks.indices) {
            val eff = effectiveTrackDurationSec(tracks[i], playbackSpeed)
            total += eff
            if (i < tracks.lastIndex) {
                total -= crossfadeOverlapSec(tracks[i], crossfadeSec, playbackSpeed)
            }
        }
        return total.coerceAtLeast(0)
    }

    /**
     * Plans a no-repeat sequence of songs from [candidates] whose total duration is closest
     * to [targetDurationSec].
     */
    fun plan(
        candidates: List<Track>,
        targetDurationSec: Int,
        playbackSpeed: Float = 1.0f,
        crossfadeSec: Int = DEFAULT_CROSSFADE_SEC,
        explicitFinaleTrackId: String? = null,
        playCounts: Map<String, Int> = emptyMap(),
        toleranceSec: Int = DEFAULT_TOLERANCE_SEC,
        random: Random = Random.Default
    ): ArrivePlanResult {
        val safeTarget = targetDurationSec.coerceAtLeast(1)
        // Exclude tracks with unknown duration and deduplicate by track ID
        val valid = candidates
            .filter { it.durationMs > 0L }
            .distinctBy { it.id }

        if (valid.isEmpty()) {
            return ArrivePlanResult(
                tracks = emptyList(),
                totalDurationSec = 0,
                targetDurationSec = safeTarget,
                deltaSec = -safeTarget,
                finaleTrackId = null,
                fadeOutLastSong = false,
                isShortfall = true,
                shortfallSec = safeTarget
            )
        }

        val explicitFinale = explicitFinaleTrackId?.let { id -> valid.firstOrNull { it.id == id } }

        // Edge case: target shorter than every candidate (or shorter than explicit finale)
        val shortest = valid.minBy { effectiveTrackDurationSec(it, playbackSpeed) }
        val shortestSec = effectiveTrackDurationSec(shortest, playbackSpeed)
        if (explicitFinale != null) {
            val finaleSec = effectiveTrackDurationSec(explicitFinale, playbackSpeed)
            if (finaleSec >= safeTarget) {
                return ArrivePlanResult(
                    tracks = listOf(explicitFinale),
                    totalDurationSec = finaleSec,
                    targetDurationSec = safeTarget,
                    deltaSec = finaleSec - safeTarget,
                    finaleTrackId = explicitFinale.id,
                    fadeOutLastSong = finaleSec > safeTarget,
                    isShortfall = false,
                    shortfallSec = 0
                )
            }
        } else if (shortestSec > safeTarget) {
            return ArrivePlanResult(
                tracks = listOf(shortest),
                totalDurationSec = shortestSec,
                targetDurationSec = safeTarget,
                deltaSec = shortestSec - safeTarget,
                finaleTrackId = shortest.id,
                fadeOutLastSong = true,
                isShortfall = false,
                shortfallSec = 0
            )
        }

        // Check total available duration across all valid candidates
        val allOrdered = orderWithFinale(valid, explicitFinale, playCounts, random)
        val maxAvailableSec = computeTotalDurationSec(allOrdered, playbackSpeed, crossfadeSec)
        if (maxAvailableSec < safeTarget - toleranceSec) {
            return ArrivePlanResult(
                tracks = allOrdered,
                totalDurationSec = maxAvailableSec,
                targetDurationSec = safeTarget,
                deltaSec = maxAvailableSec - safeTarget,
                finaleTrackId = allOrdered.lastOrNull()?.id,
                fadeOutLastSong = false,
                isShortfall = true,
                shortfallSec = (safeTarget - maxAvailableSec).coerceAtLeast(0)
            )
        }

        val chosen: List<Track> = if (explicitFinale != null) {
            val finaleSec = effectiveTrackDurationSec(explicitFinale, playbackSpeed)
            val prefixPool = valid.filter { it.id != explicitFinale.id }.shuffled(random)
            val prefixTarget = (safeTarget - finaleSec).coerceAtLeast(0)
            val prefixPicked = subsetSumClosest(
                pool = prefixPool,
                targetNetSec = prefixTarget,
                weightOf = { t ->
                    val eff = effectiveTrackDurationSec(t, playbackSpeed)
                    (eff - crossfadeOverlapSec(t, crossfadeSec, playbackSpeed)).coerceAtLeast(1)
                },
                toleranceSec = toleranceSec
            )
            prefixPicked + explicitFinale
        } else {
            val shuffledPool = valid.shuffled(random)
            val credit = crossfadeSec.coerceAtLeast(0)
            val targetNet = (safeTarget - credit).coerceAtLeast(1)
            val picked = subsetSumClosest(
                pool = shuffledPool,
                targetNetSec = targetNet,
                weightOf = { t ->
                    val eff = effectiveTrackDurationSec(t, playbackSpeed)
                    (eff - crossfadeOverlapSec(t, crossfadeSec, playbackSpeed)).coerceAtLeast(1)
                },
                toleranceSec = toleranceSec
            ).ifEmpty { listOf(shortest) }
            orderWithFinale(picked, explicitFinale = null, playCounts = playCounts, random = random)
        }

        val finalTotalSec = computeTotalDurationSec(chosen, playbackSpeed, crossfadeSec)
        val delta = finalTotalSec - safeTarget
        return ArrivePlanResult(
            tracks = chosen,
            totalDurationSec = finalTotalSec,
            targetDurationSec = safeTarget,
            deltaSec = delta,
            finaleTrackId = chosen.lastOrNull()?.id,
            fadeOutLastSong = delta > 2,
            isShortfall = delta < -toleranceSec,
            shortfallSec = if (delta < -toleranceSec) -delta else 0
        )
    }

    /**
     * Re-plans ONLY the remaining upcoming tracks after a skip, seek, manual queue edit,
     * stream failure, or long pause — never cutting or replacing [currentTrack].
     */
    fun replanRemaining(
        currentTrack: Track,
        currentPositionMs: Long,
        remainingTargetSec: Int,
        poolCandidates: List<Track>,
        playbackSpeed: Float = 1.0f,
        crossfadeSec: Int = DEFAULT_CROSSFADE_SEC,
        explicitFinaleTrackId: String? = null,
        playCounts: Map<String, Int> = emptyMap(),
        toleranceSec: Int = DEFAULT_TOLERANCE_SEC,
        random: Random = Random.Default
    ): ArrivePlanResult {
        val safeRemainingTarget = remainingTargetSec.coerceAtLeast(0)
        val curRemainingMs = (currentTrack.durationMs - currentPositionMs.coerceAtLeast(0L)).coerceAtLeast(0L)
        val safeSpeed = playbackSpeed.coerceIn(0.5f, 2.0f)
        val curRemainingSec = ((curRemainingMs / 1000.0) / safeSpeed).roundToInt()

        // If the currently playing track already reaches or exceeds arrival time,
        // keep no upcoming tracks and fade out the current song at arrival.
        val overlapAfterCurrent = if (curRemainingSec >= MIN_TRACK_SEC_FOR_CROSSFADE) {
            min(crossfadeSec.coerceAtLeast(0), curRemainingSec - 1)
        } else {
            0
        }
        val neededAfterCurrentSec = safeRemainingTarget - curRemainingSec + overlapAfterCurrent
        if (neededAfterCurrentSec <= 15) {
            val delta = curRemainingSec - safeRemainingTarget
            return ArrivePlanResult(
                tracks = emptyList(),
                totalDurationSec = curRemainingSec,
                targetDurationSec = safeRemainingTarget,
                deltaSec = delta,
                finaleTrackId = currentTrack.id,
                fadeOutLastSong = delta > 2,
                isShortfall = false,
                shortfallSec = 0
            )
        }

        val filteredPool = poolCandidates.filter { it.id != currentTrack.id && it.durationMs > 0L }
        val upcomingPlan = plan(
            candidates = filteredPool,
            targetDurationSec = neededAfterCurrentSec,
            playbackSpeed = playbackSpeed,
            crossfadeSec = crossfadeSec,
            explicitFinaleTrackId = explicitFinaleTrackId?.takeIf { it != currentTrack.id },
            playCounts = playCounts,
            toleranceSec = toleranceSec,
            random = random
        )

        val combinedTotalSec = curRemainingSec - overlapAfterCurrent + upcomingPlan.totalDurationSec
        val delta = combinedTotalSec - safeRemainingTarget
        return upcomingPlan.copy(
            totalDurationSec = combinedTotalSec,
            targetDurationSec = safeRemainingTarget,
            deltaSec = delta,
            fadeOutLastSong = delta > 2
        )
    }

    private fun orderWithFinale(
        tracks: List<Track>,
        explicitFinale: Track?,
        playCounts: Map<String, Int>,
        random: Random
    ): List<Track> {
        if (tracks.size <= 1) return tracks
        val finale = explicitFinale ?: run {
            val maxPlays = tracks.maxOfOrNull { playCounts[it.id] ?: 0 } ?: 0
            if (maxPlays > 0) {
                tracks.maxBy { playCounts[it.id] ?: 0 }
            } else {
                tracks.last()
            }
        }
        val rest = tracks.filter { it.id != finale.id }.shuffled(random)
        return rest + finale
    }

    /**
     * Exact whole-second 0/1 subset-sum DP with compact IntArray backtracking.
     */
    private fun subsetSumClosest(
        pool: List<Track>,
        targetNetSec: Int,
        weightOf: (Track) -> Int,
        toleranceSec: Int
    ): List<Track> {
        if (pool.isEmpty() || targetNetSec <= 0) return emptyList()

        val items = if (pool.size > MAX_DP_CANDIDATES) pool.take(MAX_DP_CANDIDATES) else pool
        val weights = IntArray(items.size) { weightOf(items[it]).coerceAtLeast(1) }

        val minWeight = weights.minOrNull() ?: 1
        val cap = min(MAX_DP_SECONDS, targetNetSec + max(toleranceSec * 2, minWeight))

        // dpPrevSum[s] = previous sum before adding dpItemIdx[s], or -2 if unreachable, -1 for s == 0
        val dpPrevSum = IntArray(cap + 1) { -2 }
        val dpItemIdx = IntArray(cap + 1) { -1 }
        dpPrevSum[0] = -1

        var maxReachable = 0
        for (idx in items.indices) {
            val w = weights[idx]
            if (w > cap) continue
            val upper = min(maxReachable, cap - w)
            for (s in upper downTo 0) {
                if (dpPrevSum[s] != -2) {
                    val ns = s + w
                    if (dpPrevSum[ns] == -2) {
                        dpPrevSum[ns] = s
                        dpItemIdx[ns] = idx
                        if (ns > maxReachable) maxReachable = ns
                    }
                }
            }
            // Early exit if we hit exact target
            if (targetNetSec <= cap && dpPrevSum[targetNetSec] != -2) break
        }

        var bestSum = -1
        var bestDist = Int.MAX_VALUE
        for (s in 1..maxReachable) {
            if (dpPrevSum[s] == -2) continue
            val dist = abs(s - targetNetSec)
            if (dist < bestDist || (dist == bestDist && s >= targetNetSec)) {
                bestDist = dist
                bestSum = s
            }
        }
        if (bestSum <= 0) return emptyList()

        val picked = ArrayList<Track>()
        var cur = bestSum
        while (cur > 0) {
            val idx = dpItemIdx[cur]
            if (idx < 0) break
            picked.add(items[idx])
            cur = dpPrevSum[cur]
        }
        picked.reverse()
        return picked
    }
}
