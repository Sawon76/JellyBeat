package com.example.data.repository

import androidx.compose.runtime.Immutable
import com.example.data.local.PlayEngagementEvent
import com.example.data.local.PlayHistoryEntity
import com.example.data.local.SmartPlaylistSize
import com.example.data.local.SmartTimeWindow
import com.example.data.local.toTrack
import com.example.model.Track
import com.example.model.TrackSource
import java.util.Locale
import kotlin.math.max
import kotlin.math.pow
import kotlin.random.Random

@Immutable
data class SmartArtistOption(
    val name: String,
    val totalPlays: Int,
    val isTopArtist: Boolean,
    val artworkUrl: String = ""
)

@Immutable
data class SmartPlaylistPreviewTrack(
    val track: Track,
    val validPlayCount: Int,
    val recencyScore: Double,
    val lastPlayedAtMs: Long,
    val isSuggested: Boolean = false,
    val isPinned: Boolean = false
)

@Immutable
data class SmartPlaylistPreview(
    val autoName: String,
    val tracks: List<SmartPlaylistPreviewTrack>,
    val skippedUnavailableCount: Int = 0,
    val hasHistory: Boolean = true
)

/**
 * Pure ranking and generation engine for Smart Playlists:
 * - Recency-weighted plays (90-day half-life) with All time / Last 6 months / Last 30 days windows
 * - Real-listen filter (>= 30s played or full listen; ignores skips)
 * - Tie-break by most recent play timestamp
 * - Duplicate collapsing across single / album / remaster / deluxe / radio edit versions
 * - Featured artist toggle (primary-only vs primary + featured)
 * - Manual pin position preservation across weekly auto-refreshes
 * - Play-count weighted shuffle
 */
object SmartPlaylistEngine {

    private const val MIN_VALID_LISTEN_SECONDS = 30
    private const val HALF_LIFE_DAYS = 90.0
    private const val MS_PER_DAY = 24.0 * 60.0 * 60.0 * 1000.0
    const val WEEKLY_REFRESH_INTERVAL_MS = 7L * 24L * 60L * 60L * 1000L

    private val versionTagRegex = Regex(
        """\s*[(\[](?:\d{4}\s+)?(?:remaster(?:ed)?|single|album|deluxe|radio\s+edit|bonus|explicit|clean|official|audio|video|lyric|live|acoustic|version|edit|mix|feat\.?|ft\.?|with)[^)\]]*[)\]]""",
        RegexOption.IGNORE_CASE
    )
    private val trailingDashVersionRegex = Regex(
        """\s*[-–—]\s*(?:\d{4}\s+)?(?:remaster(?:ed)?|single\s+version|album\s+version|radio\s+edit|deluxe|bonus\s+track|live|acoustic).*$""",
        RegexOption.IGNORE_CASE
    )
    private val featSuffixRegex = Regex("""\s+(?:feat\.?|ft\.?|featuring)\s+.*$""", RegexOption.IGNORE_CASE)
    private val nonAlnumRegex = Regex("""[^\p{L}\p{N}\s]""")
    private val multiSpaceRegex = Regex("""\s+""")

    fun isValidListen(event: PlayEngagementEvent): Boolean {
        if (event.earlySkip) return false
        return event.secondsPlayed >= MIN_VALID_LISTEN_SECONDS || event.playedFull
    }

    /**
     * Canonical key that collapses duplicates of the same song (single, album version, remaster,
     * deluxe, radio edit, etc.) into one logical track.
     */
    fun canonicalTrackKey(title: String, artist: String): String {
        val cleanTitle = title
            .replace(versionTagRegex, "")
            .replace(trailingDashVersionRegex, "")
            .replace(featSuffixRegex, "")
            .lowercase(Locale.ROOT)
            .replace(nonAlnumRegex, " ")
            .replace(multiSpaceRegex, " ")
            .trim()
        val primaryArtist = TasteRecommendationEngine.extractArtists(artist)
            .firstOrNull()
            .orEmpty()
            .lowercase(Locale.ROOT)
            .replace(nonAlnumRegex, " ")
            .replace(multiSpaceRegex, " ")
            .trim()
        return "$primaryArtist|$cleanTitle"
    }

    /**
     * Checks whether [track] matches any artist in [selectedArtists], respecting [includeFeatured].
     */
    fun matchesSelectedArtists(
        track: Track,
        selectedArtists: List<String>,
        includeFeatured: Boolean
    ): Boolean {
        if (selectedArtists.isEmpty()) return false
        val extracted = TasteRecommendationEngine.extractArtists(track.artist)
        val primary = extracted.firstOrNull().orEmpty()

        return selectedArtists.any { target ->
            val clean = target.trim()
            if (clean.isEmpty()) return@any false
            val matchesPrimary = primary.equals(clean, ignoreCase = true) ||
                primary.contains(clean, ignoreCase = true)
            if (matchesPrimary) return@any true
            if (!includeFeatured) return@any false
            extracted.drop(1).any { it.equals(clean, ignoreCase = true) || it.contains(clean, ignoreCase = true) } ||
                track.artist.contains(clean, ignoreCase = true) ||
                track.title.contains(clean, ignoreCase = true)
        }
    }

    fun generateAutoName(selectedArtists: List<String>, sizeOption: SmartPlaylistSize): String {
        val clean = selectedArtists.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase(Locale.ROOT) }
        return when (clean.size) {
            0 -> "Your Smart Mix"
            1 -> "Your Top ${clean[0]}"
            2 -> "Your Top ${clean[0]} & ${clean[1]}"
            else -> "Your Top ${clean[0]} + ${clean.size - 1} Artists"
        }
    }

    fun buildShareCardText(
        playlistName: String,
        selectedArtists: List<String>,
        tracks: List<Track>,
        playCounts: Map<String, Int>
    ): String {
        val artistLabel = when (selectedArtists.size) {
            0 -> playlistName
            1 -> selectedArtists[0]
            2 -> "${selectedArtists[0]} & ${selectedArtists[1]}"
            else -> "${selectedArtists[0]} & more"
        }
        val header = "My top ${tracks.size} $artistLabel songs on JellyBeat"
        val topLines = tracks.take(10).mapIndexed { idx, t ->
            val count = playCounts[t.id] ?: 0
            val suffix = if (count > 0) " ($count plays)" else ""
            "${idx + 1}. ${t.title} — ${t.artist}$suffix"
        }
        return buildString {
            appendLine(header)
            appendLine()
            topLines.forEach { appendLine(it) }
            if (tracks.size > 10) {
                appendLine("...and ${tracks.size - 10} more")
            }
        }.trim()
    }

    /**
     * Builds the artist list for the Artist Picker sheet:
     * user's top artists (by total valid plays) pinned first, followed by favorites & curated artists.
     */
    fun buildPickerArtists(
        events: List<PlayEngagementEvent>,
        history: List<PlayHistoryEntity>,
        favoriteArtists: List<String>,
        artistAvatars: Map<String, String>
    ): List<SmartArtistOption> {
        val trackArtistById = history.associate { it.trackId to it.artist }
        val playCounts = LinkedHashMap<String, Int>()
        val displayNames = LinkedHashMap<String, String>()

        fun addPlay(rawArtist: String, amount: Int = 1) {
            TasteRecommendationEngine.extractArtists(rawArtist).forEach { artist ->
                val key = artist.lowercase(Locale.ROOT)
                if (key.isBlank() || key == "unknown artist" || key == "local artist") return@forEach
                displayNames.putIfAbsent(key, artist)
                playCounts[key] = (playCounts[key] ?: 0) + amount
            }
        }

        val validEvents = events.filter(::isValidListen)
        if (validEvents.isNotEmpty()) {
            validEvents.forEach { e ->
                val artistStr = e.artist.ifBlank { trackArtistById[e.trackId].orEmpty() }
                if (artistStr.isNotBlank()) addPlay(artistStr, 1)
            }
        }
        // Supplement with Room play history for tracks not yet in the event log
        val loggedTrackIds = validEvents.mapTo(HashSet()) { it.trackId }
        history.forEach { h ->
            if (h.trackId !in loggedTrackIds) {
                addPlay(h.artist, 1)
            }
        }

        val topPlayed = playCounts.entries
            .sortedByDescending { it.value }
            .map { (key, count) ->
                val name = displayNames[key] ?: key
                SmartArtistOption(
                    name = name,
                    totalPlays = count,
                    isTopArtist = true,
                    artworkUrl = artistAvatars[key].orEmpty()
                )
            }

        val seenKeys = topPlayed.mapTo(HashSet()) { it.name.lowercase(Locale.ROOT) }
        val extras = buildList {
            favoriteArtists.forEach { fav ->
                val clean = fav.trim()
                val key = clean.lowercase(Locale.ROOT)
                if (clean.isNotEmpty() && seenKeys.add(key)) {
                    add(SmartArtistOption(clean, totalPlays = 0, isTopArtist = false, artworkUrl = artistAvatars[key].orEmpty()))
                }
            }
            TasteRecommendationEngine.curatedOnboardingArtists.forEach { cur ->
                val key = cur.name.lowercase(Locale.ROOT)
                if (seenKeys.add(key)) {
                    add(SmartArtistOption(cur.name, totalPlays = 0, isTopArtist = false, artworkUrl = artistAvatars[key].orEmpty()))
                }
            }
        }

        return topPlayed + extras
    }

    /**
     * Ranks played tracks matching [selectedArtists] by recency-weighted valid listens,
     * collapses duplicates (single/album/remaster), breaks ties by most recent play,
     * and fills remaining slots up to [sizeOption] with [suggestedCatalogTracks] (labeled "Suggested").
     */
    fun buildRankedPreview(
        selectedArtists: List<String>,
        timeWindow: SmartTimeWindow,
        sizeOption: SmartPlaylistSize,
        includeFeatured: Boolean,
        events: List<PlayEngagementEvent>,
        history: List<PlayHistoryEntity>,
        suggestedCatalogTracks: List<Track>,
        unplayableTrackIds: Set<String> = emptySet(),
        pinnedPositions: Map<String, Int> = emptyMap(),
        nowMs: Long = System.currentTimeMillis()
    ): SmartPlaylistPreview {
        val windowCutoffMs = timeWindow.days?.let { d -> nowMs - d.toLong() * 24L * 60L * 60L * 1000L } ?: 0L
        val trackById = LinkedHashMap<String, Track>()
        history.forEach { h -> trackById[h.trackId] = h.toTrack() }
        suggestedCatalogTracks.forEach { t -> trackById.putIfAbsent(t.id, t) }

        var skippedUnavailable = 0
        fun isAvailable(t: Track): Boolean {
            if (t.id in unplayableTrackIds) {
                skippedUnavailable++
                return false
            }
            if (t.source == TrackSource.LOCAL_FILE && t.audioUrl.isBlank()) {
                skippedUnavailable++
                return false
            }
            return true
        }

        data class MutableBucket(
            var representative: Track,
            var validCount: Int = 0,
            var recencyScore: Double = 0.0,
            var lastPlayedAtMs: Long = 0L
        )

        val buckets = LinkedHashMap<String, MutableBucket>()
        // Mark every trackId present in the event log (including skips) so skipped-only tracks
        // are not resurrected by the legacy PlayHistoryEntity fallback.
        val loggedTrackIds = events.mapTo(HashSet()) { it.trackId }

        // 1. Score all valid play events within the selected recency window
        events.asSequence()
            .filter { it.timestampMs >= windowCutoffMs && isValidListen(it) }
            .forEach { event ->
                val track = trackById[event.trackId] ?: return@forEach
                if (!matchesSelectedArtists(track, selectedArtists, includeFeatured)) return@forEach
                val key = canonicalTrackKey(track.title, track.artist)
                val ageDays = max(0.0, (nowMs - event.timestampMs) / MS_PER_DAY)
                val decay = 0.5.pow(ageDays / HALF_LIFE_DAYS)
                val bucket = buckets.getOrPut(key) { MutableBucket(representative = track) }
                bucket.validCount += 1
                bucket.recencyScore += decay
                if (event.timestampMs > bucket.lastPlayedAtMs) {
                    bucket.lastPlayedAtMs = event.timestampMs
                    bucket.representative = track
                }
            }

        // 2. Fallback to Room PlayHistoryEntity for older tracks not yet in the detailed event log
        history.forEach { h ->
            if (h.trackId in loggedTrackIds) return@forEach
            if (h.playedAt < windowCutoffMs) return@forEach
            val track = h.toTrack()
            if (!matchesSelectedArtists(track, selectedArtists, includeFeatured)) return@forEach
            val key = canonicalTrackKey(track.title, track.artist)
            val ageDays = max(0.0, (nowMs - h.playedAt) / MS_PER_DAY)
            val decay = 0.5.pow(ageDays / HALF_LIFE_DAYS)
            val bucket = buckets.getOrPut(key) { MutableBucket(representative = track) }
            bucket.validCount += 1
            bucket.recencyScore += decay
            if (h.playedAt > bucket.lastPlayedAtMs) {
                bucket.lastPlayedAtMs = h.playedAt
                bucket.representative = track
            }
        }

        val rankedPlayed = buckets.values
            .filter { isAvailable(it.representative) }
            .sortedWith(
                compareByDescending<MutableBucket> { it.recencyScore }
                    .thenByDescending { it.lastPlayedAtMs }
                    .thenByDescending { it.validCount }
            )
            .map { b ->
                SmartPlaylistPreviewTrack(
                    track = b.representative,
                    validPlayCount = b.validCount,
                    recencyScore = b.recencyScore,
                    lastPlayedAtMs = b.lastPlayedAtMs,
                    isSuggested = false,
                    isPinned = b.representative.id in pinnedPositions
                )
            }

        val targetLimit = sizeOption.limit
        val seenCanonicalKeys = rankedPlayed.mapTo(HashSet()) { canonicalTrackKey(it.track.title, it.track.artist) }
        val seenIds = rankedPlayed.mapTo(HashSet()) { it.track.id }

        val combined = rankedPlayed.toMutableList()

        // 3. Fill remaining slots with Suggested popular/similar tracks if history is thinner than target size
        val fillGoal = targetLimit ?: if (combined.isEmpty()) 15 else combined.size
        if (combined.size < fillGoal) {
            for (cand in suggestedCatalogTracks) {
                if (combined.size >= fillGoal) break
                val key = canonicalTrackKey(cand.title, cand.artist)
                if (cand.id in seenIds || key in seenCanonicalKeys) continue
                if (!isAvailable(cand)) continue
                seenIds.add(cand.id)
                seenCanonicalKeys.add(key)
                combined.add(
                    SmartPlaylistPreviewTrack(
                        track = cand,
                        validPlayCount = 0,
                        recencyScore = 0.0,
                        lastPlayedAtMs = 0L,
                        isSuggested = true,
                        isPinned = cand.id in pinnedPositions
                    )
                )
            }
        }

        val trimmed = if (targetLimit != null) combined.take(targetLimit) else combined
        val mergedWithPins = mergeWithPinnedPositions(trimmed, pinnedPositions)

        return SmartPlaylistPreview(
            autoName = generateAutoName(selectedArtists, sizeOption),
            tracks = mergedWithPins,
            skippedUnavailableCount = skippedUnavailable,
            hasHistory = history.isNotEmpty() || events.any(::isValidListen)
        )
    }

    /**
     * Preserves manually pinned tracks at their locked indices while flowing newly ranked
     * non-pinned tracks smoothly around them.
     */
    fun mergeWithPinnedPositions(
        ranked: List<SmartPlaylistPreviewTrack>,
        pinnedPositions: Map<String, Int>
    ): List<SmartPlaylistPreviewTrack> {
        if (pinnedPositions.isEmpty() || ranked.isEmpty()) return ranked
        val pinnedItems = ranked.filter { it.track.id in pinnedPositions }
            .sortedBy { pinnedPositions[it.track.id] ?: Int.MAX_VALUE }
        val unpinnedItems = ranked.filter { it.track.id !in pinnedPositions }

        val result = arrayOfNulls<SmartPlaylistPreviewTrack>(ranked.size)
        for (item in pinnedItems) {
            val desired = (pinnedPositions[item.track.id] ?: 0).coerceIn(0, ranked.lastIndex)
            var slot = desired
            while (slot < result.size && result[slot] != null) slot++
            if (slot >= result.size) {
                slot = result.indexOfFirst { it == null }
            }
            if (slot in result.indices) {
                result[slot] = item.copy(isPinned = true)
            }
        }
        var uIdx = 0
        for (i in result.indices) {
            if (result[i] == null && uIdx < unpinnedItems.size) {
                result[i] = unpinnedItems[uIdx++]
            }
        }
        return result.filterNotNull()
    }

    /**
     * Play-count weighted shuffle (Efraimidis–Spirakis weighted random permutation):
     * top-played songs appear earlier much more often, without strict deterministic ordering.
     */
    fun weightedShuffle(
        tracks: List<Track>,
        playCounts: Map<String, Int>,
        random: Random = Random.Default
    ): List<Track> {
        if (tracks.size <= 1) return tracks
        return tracks.map { track ->
            val weight = max(1.0, (playCounts[track.id] ?: 0).toDouble() + 1.0)
            val u = random.nextDouble().coerceIn(1e-9, 1.0)
            val key = u.pow(1.0 / weight)
            track to key
        }.sortedByDescending { it.second }.map { it.first }
    }
}
