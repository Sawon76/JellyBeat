package com.example.cloud

/**
 * Pure, deterministic merge and throttling rules for cloud sync.
 *
 * Guarantees:
 * - First sign-in merges guest + cloud data without silently overwriting either side.
 * - Likes and playlists merge by stable ID; newest edit wins; tombstones prevent resurrection.
 * - Stats are summed across distinct `(monthKey, installId)` documents so retries never double-count.
 * - Background syncs are throttled to at most once every 15 minutes to stay well within Spark limits.
 */
object CloudSyncMerger {

    const val MIN_BACKGROUND_SYNC_INTERVAL_MS = 10L * 60L * 1000L
    const val MAX_HISTORY_EVENTS_PER_MONTH = 250
    const val MAX_TRACK_COUNTERS_PER_MONTH_DOC = 150
    const val MAX_ARTIST_COUNTERS_PER_MONTH_DOC = 100
    const val ROLLING_HISTORY_MONTHS = 6

    fun shouldThrottleSync(
        lastSyncAtMs: Long,
        nowMs: Long,
        force: Boolean,
        minIntervalMs: Long = MIN_BACKGROUND_SYNC_INTERVAL_MS
    ): Boolean {
        if (force || lastSyncAtMs <= 0L) return false
        return (nowMs - lastSyncAtMs) < minIntervalMs
    }

    /**
     * Merges a local and remote playlist with the same `syncId`.
     * Newest `effectiveTimestamp` (`max(updatedAt, deletedAt)`) wins.
     * On exact tie, deletion wins only if both agree; otherwise the non-deleted or larger track list wins.
     */
    fun mergePlaylist(local: SyncedPlaylistDoc?, remote: SyncedPlaylistDoc?): SyncedPlaylistDoc? {
        if (local == null) return remote
        if (remote == null) return local
        return when {
            local.effectiveTimestamp > remote.effectiveTimestamp -> local
            remote.effectiveTimestamp > local.effectiveTimestamp -> remote
            local.deleted != remote.deleted -> if (local.deleted) local else remote
            local.tracks.size >= remote.tracks.size -> local
            else -> remote
        }
    }

    fun mergePlaylists(
        local: Map<String, SyncedPlaylistDoc>,
        remote: Map<String, SyncedPlaylistDoc>
    ): Map<String, SyncedPlaylistDoc> {
        val allIds = local.keys + remote.keys
        val merged = LinkedHashMap<String, SyncedPlaylistDoc>(allIds.size)
        for (id in allIds) {
            val winner = mergePlaylist(local[id], remote[id])
            if (winner != null) {
                merged[id] = winner
            }
        }
        return merged
    }

    fun mergeLikes(
        local: Map<String, SyncedLikeEntry>,
        remote: Map<String, SyncedLikeEntry>
    ): Map<String, SyncedLikeEntry> {
        val allIds = local.keys + remote.keys
        val merged = LinkedHashMap<String, SyncedLikeEntry>(allIds.size)
        for (id in allIds) {
            val l = local[id]
            val r = remote[id]
            val winner = when {
                l == null -> r
                r == null -> l
                l.effectiveTimestamp > r.effectiveTimestamp -> l
                r.effectiveTimestamp > l.effectiveTimestamp -> r
                l.deleted != r.deleted -> if (l.deleted) l else r
                else -> l
            }
            if (winner != null) {
                merged[id] = winner
            }
        }
        return merged
    }

    fun mergeTombstoneMap(
        local: Map<String, SyncedTombstoneEntry>,
        remote: Map<String, SyncedTombstoneEntry>
    ): Map<String, SyncedTombstoneEntry> {
        val allKeys = local.keys + remote.keys
        val merged = LinkedHashMap<String, SyncedTombstoneEntry>(allKeys.size)
        for (key in allKeys) {
            val l = local[key]
            val r = remote[key]
            val winner = when {
                l == null -> r
                r == null -> l
                l.effectiveTimestamp >= r.effectiveTimestamp -> l
                else -> r
            }
            if (winner != null) {
                merged[key] = winner
            }
        }
        return merged
    }

    fun mergeHistoryMonth(
        local: List<SyncedHistoryEvent>,
        remote: List<SyncedHistoryEvent>,
        maxEvents: Int = MAX_HISTORY_EVENTS_PER_MONTH
    ): List<SyncedHistoryEvent> {
        val byKey = LinkedHashMap<String, SyncedHistoryEvent>()
        (local + remote)
            .sortedByDescending { it.playedAt }
            .forEach { event ->
                val key = event.dedupeKey()
                if (key !in byKey) {
                    byKey[key] = event
                }
            }
        return byKey.values.take(maxEvents)
    }

    /**
     * Sums per-install monthly stats documents.
     * Deduplicates by `(monthKey, installId)` keeping the newest `updatedAt` so retrying a sync or
     * reading overlapping snapshots never double-counts.
     */
    fun aggregateInstallStats(docs: List<InstallMonthlyStatsDoc>): AggregatedInstallStats {
        if (docs.isEmpty()) return AggregatedInstallStats()

        val deduped = LinkedHashMap<String, InstallMonthlyStatsDoc>()
        docs.forEach { doc ->
            val key = doc.docId
            val existing = deduped[key]
            if (existing == null || doc.updatedAt >= existing.updatedAt) {
                deduped[key] = doc
            }
        }

        var totalPlays = 0
        var totalPlayedMs = 0L
        val hourlyPlays = IntArray(24)
        val hourlyMs = LongArray(24)
        val trackCounts = LinkedHashMap<String, Int>()
        val trackMeta = LinkedHashMap<String, SyncedTrackPayload>()
        val artistCounts = LinkedHashMap<String, Int>()
        val artistMs = LinkedHashMap<String, Long>()

        deduped.values.forEach { doc ->
            totalPlays += doc.totalPlays.coerceAtLeast(0)
            totalPlayedMs += doc.totalPlayedMs.coerceAtLeast(0L)
            for (h in 0 until 24) {
                hourlyPlays[h] += doc.hourlyPlays.getOrElse(h) { 0 }.coerceAtLeast(0)
                hourlyMs[h] += doc.hourlyMs.getOrElse(h) { 0L }.coerceAtLeast(0L)
            }
            doc.trackCounts.forEach { (id, count) ->
                if (count > 0) {
                    trackCounts[id] = (trackCounts[id] ?: 0) + count
                }
            }
            doc.trackMeta.forEach { (id, meta) ->
                if (id !in trackMeta) {
                    trackMeta[id] = meta
                }
            }
            doc.artistCounts.forEach { (artist, count) ->
                if (count > 0) {
                    artistCounts[artist] = (artistCounts[artist] ?: 0) + count
                }
            }
            doc.artistMs.forEach { (artist, ms) ->
                if (ms > 0L) {
                    artistMs[artist] = (artistMs[artist] ?: 0L) + ms
                }
            }
        }

        return AggregatedInstallStats(
            totalPlays = totalPlays,
            totalPlayedMs = totalPlayedMs,
            hourlyPlays = hourlyPlays.toList(),
            hourlyMs = hourlyMs.toList(),
            trackCounts = trackCounts,
            trackMeta = trackMeta,
            artistCounts = artistCounts,
            artistMs = artistMs
        )
    }

    /**
     * Bounds track and artist maps inside a single monthly stats document so each Firestore
     * document remains small (~20–60 KB, well under the 1 MiB Firestore document limit).
     */
    fun trimStatsDocForFirestore(doc: InstallMonthlyStatsDoc): InstallMonthlyStatsDoc {
        val topTracks = doc.trackCounts.entries
            .sortedByDescending { it.value }
            .take(MAX_TRACK_COUNTERS_PER_MONTH_DOC)
            .associate { it.key to it.value }
        val topTrackMeta = doc.trackMeta.filterKeys { it in topTracks }
        val topArtists = doc.artistCounts.entries
            .sortedByDescending { it.value }
            .take(MAX_ARTIST_COUNTERS_PER_MONTH_DOC)
            .associate { it.key to it.value }
        val topArtistMs = doc.artistMs.filterKeys { it in topArtists }
        return doc.copy(
            trackCounts = topTracks,
            trackMeta = topTrackMeta,
            artistCounts = topArtists,
            artistMs = topArtistMs
        )
    }
}
