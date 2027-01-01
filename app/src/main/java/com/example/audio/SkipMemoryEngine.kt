package com.example.audio

import kotlin.math.pow
import kotlin.random.Random

/**
 * Time-of-day buckets for Skip Memory:
 * - Morning:   05:00–10:59 (5–11)
 * - Afternoon: 11:00–16:59 (11–17)
 * - Evening:   17:00–21:59 (17–22)
 * - Night:     22:00–04:59 (22–5)
 */
enum class SkipMemoryTimeSlot(val id: String, val label: String, val phrase: String) {
    MORNING("morning", "Morning", "in the morning"),
    AFTERNOON("afternoon", "Afternoon", "in the afternoon"),
    EVENING("evening", "Evening", "in the evening"),
    NIGHT("night", "Night", "at night");

    companion object {
        fun fromHour(hourOfDay: Int): SkipMemoryTimeSlot {
            val h = ((hourOfDay % 24) + 24) % 24
            return when (h) {
                in 5..10 -> MORNING
                in 11..16 -> AFTERNOON
                in 17..21 -> EVENING
                else -> NIGHT
            }
        }

        fun fromId(id: String): SkipMemoryTimeSlot =
            entries.firstOrNull { it.id == id } ?: NIGHT
    }
}

data class SlotCounts(
    val plays: Double = 0.0,
    val skips: Double = 0.0
) {
    val totalEvents: Double get() = plays + skips

    fun decayed(factor: Double): SlotCounts = SlotCounts(
        plays = (plays * factor).takeIf { it >= 1e-4 } ?: 0.0,
        skips = (skips * factor).takeIf { it >= 1e-4 } ?: 0.0
    )
}

data class SkipMemoryEntry(
    val trackId: String,
    val title: String = "",
    val artist: String = "",
    val slots: Map<SkipMemoryTimeSlot, SlotCounts> = emptyMap(),
    val lastUpdatedMs: Long = 0L
)

data class SkipMemoryEvaluation(
    val score: Double,
    val usedTimeSlot: Boolean,
    val slot: SkipMemoryTimeSlot,
    val effectivePlays: Double,
    val effectiveSkips: Double
)

data class SkipMemoryOrderResult<T>(
    val ordered: List<T>,
    val surpriseTrackIds: Set<String>
)

/**
 * Pure-Kotlin scoring, 30-day half-life decay, weighted shuffle ordering (~15% surprise picks),
 * and plain-language explanation engine for Skip Memory.
 */
object SkipMemoryEngine {

    const val HALF_LIFE_DAYS = 30.0
    const val MS_PER_DAY = 24.0 * 60.0 * 60.0 * 1000.0
    const val MIN_SLOT_EVENTS = 3.0
    const val DEFAULT_SURPRISE_RATE = 0.15

    /**
     * Exact skip rule: skipped before 30% of the song OR before 30 seconds.
     */
    fun isEarlySkip(positionMs: Long, durationMs: Long): Boolean {
        val pos = positionMs.coerceAtLeast(0L)
        if (pos < 30_000L) return true
        if (durationMs > 0L && pos < (durationMs * 0.30).toLong()) return true
        return false
    }

    /**
     * Exact full-play rule: at least 80% of the song heard.
     */
    fun isFullPlay(positionMs: Long, durationMs: Long): Boolean {
        if (durationMs <= 0L) return false
        val pos = positionMs.coerceAtLeast(0L)
        return pos >= (durationMs * 0.80).toLong()
    }

    /**
     * Halves counts every 30 days: `0.5^(elapsedDays / 30)`.
     */
    fun decayFactor(elapsedMs: Long): Double {
        if (elapsedMs <= 0L) return 1.0
        val days = elapsedMs / MS_PER_DAY
        return 0.5.pow(days / HALF_LIFE_DAYS)
    }

    fun decayEntry(entry: SkipMemoryEntry, nowMs: Long): SkipMemoryEntry {
        if (entry.lastUpdatedMs <= 0L || nowMs <= entry.lastUpdatedMs) return entry
        val factor = decayFactor(nowMs - entry.lastUpdatedMs)
        val updatedSlots = entry.slots.mapValues { (_, counts) -> counts.decayed(factor) }
        return entry.copy(slots = updatedSlots, lastUpdatedMs = nowMs)
    }

    fun recordEvent(
        existing: SkipMemoryEntry?,
        trackId: String,
        title: String,
        artist: String,
        slot: SkipMemoryTimeSlot,
        isFullPlay: Boolean,
        weight: Double = 1.0,
        nowMs: Long
    ): SkipMemoryEntry {
        val base = existing?.let { decayEntry(it, nowMs) } ?: SkipMemoryEntry(
            trackId = trackId,
            title = title,
            artist = artist,
            lastUpdatedMs = nowMs
        )
        val cur = base.slots[slot] ?: SlotCounts()
        val nextCounts = if (isFullPlay) {
            cur.copy(plays = cur.plays + weight)
        } else {
            cur.copy(skips = cur.skips + weight)
        }
        val nextSlots = base.slots.toMutableMap().apply { put(slot, nextCounts) }
        return base.copy(
            title = title.ifBlank { base.title },
            artist = artist.ifBlank { base.artist },
            slots = nextSlots,
            lastUpdatedMs = nowMs
        )
    }

    /**
     * Computes `Score = (plays + 1) / (plays + skips + 2)`:
     * - Uses time-of-day slot once it has >= 3 events.
     * - Before 3 events in the current slot, falls back to overall score (without letting
     *   a strong localized skip habit from another slot penalize an unvisited time of day).
     */
    fun evaluate(
        entry: SkipMemoryEntry?,
        slot: SkipMemoryTimeSlot,
        nowMs: Long
    ): SkipMemoryEvaluation {
        if (entry == null) {
            return SkipMemoryEvaluation(
                score = 0.5,
                usedTimeSlot = false,
                slot = slot,
                effectivePlays = 0.0,
                effectiveSkips = 0.0
            )
        }
        val decayed = decayEntry(entry, nowMs)
        val slotCounts = decayed.slots[slot] ?: SlotCounts()
        if (slotCounts.totalEvents >= MIN_SLOT_EVENTS) {
            val score = (slotCounts.plays + 1.0) / (slotCounts.plays + slotCounts.skips + 2.0)
            return SkipMemoryEvaluation(
                score = score,
                usedTimeSlot = true,
                slot = slot,
                effectivePlays = slotCounts.plays,
                effectiveSkips = slotCounts.skips
            )
        }

        // Overall fallback before 3 events in this slot:
        // Include all plays, plus skips from slots that haven't formed a separate time-specific skip habit.
        var totalPlays = 0.0
        var totalSkips = 0.0
        for ((otherSlot, counts) in decayed.slots) {
            totalPlays += counts.plays
            val isOtherSlotSpecificSkipHabit = otherSlot != slot &&
                counts.totalEvents >= MIN_SLOT_EVENTS &&
                counts.skips > counts.plays
            if (!isOtherSlotSpecificSkipHabit) {
                totalSkips += counts.skips
            }
        }
        val score = (totalPlays + 1.0) / (totalPlays + totalSkips + 2.0)
        return SkipMemoryEvaluation(
            score = score,
            usedTimeSlot = false,
            slot = slot,
            effectivePlays = totalPlays,
            effectiveSkips = totalSkips
        )
    }

    /**
     * Orders [items] for shuffle, autoplay, or smart playlists:
     * - Favours high-scoring songs for [slot].
     * - Keeps ~15% surprise picks so variety is preserved and no song is ever hidden.
     */
    fun <T> orderBySkipMemory(
        items: List<T>,
        trackIdOf: (T) -> String,
        entryProvider: (String) -> SkipMemoryEntry?,
        slot: SkipMemoryTimeSlot,
        nowMs: Long,
        surpriseRate: Double = DEFAULT_SURPRISE_RATE,
        random: Random = Random.Default
    ): SkipMemoryOrderResult<T> {
        if (items.size <= 1) {
            return SkipMemoryOrderResult(ordered = items, surpriseTrackIds = emptySet())
        }

        data class Candidate<T>(val item: T, val trackId: String, val weight: Double)

        val remaining = items.map { item ->
            val id = trackIdOf(item)
            val eval = evaluate(entryProvider(id), slot, nowMs)
            // Sharpen weight (score^3) so low-scored skipped songs appear significantly later,
            // while keeping a non-zero floor so nothing is ever permanently hidden.
            val w = eval.score.pow(3.0).coerceAtLeast(0.015)
            Candidate(item, id, w)
        }.toMutableList()

        val ordered = ArrayList<T>(items.size)
        val surprises = HashSet<String>()

        while (remaining.isNotEmpty()) {
            val isSurprise = remaining.size > 1 && random.nextDouble() < surpriseRate
            val chosenIdx = if (isSurprise) {
                random.nextInt(remaining.size)
            } else {
                var totalWeight = 0.0
                for (c in remaining) totalWeight += c.weight
                var r = random.nextDouble() * totalWeight
                var picked = remaining.lastIndex
                for (i in remaining.indices) {
                    r -= remaining[i].weight
                    if (r <= 0.0) {
                        picked = i
                        break
                    }
                }
                picked
            }
            val chosen = remaining.removeAt(chosenIdx)
            ordered.add(chosen.item)
            if (isSurprise) {
                surprises.add(chosen.trackId)
            }
        }

        return SkipMemoryOrderResult(ordered = ordered, surpriseTrackIds = surprises)
    }

    /**
     * Produces one plain, human-friendly explanation line for the "Why this song?" panel.
     */
    fun explainTrack(
        entry: SkipMemoryEntry?,
        slot: SkipMemoryTimeSlot,
        nowMs: Long,
        wasSurprisePick: Boolean = false,
        wasChosenByHand: Boolean = false
    ): String {
        if (wasChosenByHand) return "You picked this song yourself"
        if (wasSurprisePick) return "Something different"

        val eval = evaluate(entry, slot, nowMs)
        if (eval.usedTimeSlot) {
            return when {
                eval.score >= 0.65 -> "You usually finish this ${slot.phrase}"
                eval.score <= 0.35 -> "You often skip this ${slot.phrase}"
                else -> "Mixed plays ${slot.phrase}"
            }
        }

        val total = eval.effectivePlays + eval.effectiveSkips
        return when {
            total < 1.0 -> "Something different"
            eval.score >= 0.65 -> "You usually finish this song"
            eval.score <= 0.35 -> "You've skipped this a few times"
            else -> "Picked to keep your mix fresh"
        }
    }
}
