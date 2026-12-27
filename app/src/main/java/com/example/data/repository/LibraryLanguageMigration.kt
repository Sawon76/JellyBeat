package com.example.data.repository

import com.example.data.local.ShadeDao
import com.example.data.local.TrackMetadataEntity
import com.example.data.local.toTrack
import com.example.model.LanguageClassification
import com.example.model.LanguageSource
import com.example.model.SyncedLyrics
import com.example.model.Track
import com.example.model.TrackLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

data class LanguageMigrationChange(
    val trackId: String,
    val title: String,
    val artist: String,
    val previousLanguage: TrackLanguage,
    val previousSource: LanguageSource,
    val newLanguage: TrackLanguage,
    val newConfidence: Float,
    val newSource: LanguageSource,
    val reason: String
)

data class UncertainTrackRecord(
    val trackId: String,
    val title: String,
    val artist: String,
    val language: TrackLanguage,
    val confidence: Float,
    val reason: String
)

data class LanguageMigrationReport(
    val dryRun: Boolean,
    val totalTracksScanned: Int,
    val changedTracks: List<LanguageMigrationChange>,
    val unchangedCount: Int,
    val manualPreservedCount: Int,
    val uncertainTracks: List<UncertainTrackRecord>,
    val countsByLanguage: Map<TrackLanguage, Int>
) {
    fun toSummaryText(): String = buildString {
        appendLine("Language Migration Report (${if (dryRun) "DRY RUN" else "APPLIED"})")
        appendLine("Total tracks scanned: $totalTracksScanned")
        appendLine("Changed: ${changedTracks.size} | Unchanged: $unchangedCount | Manual preserved: $manualPreservedCount")
        appendLine("Uncertain / Unknown: ${uncertainTracks.size}")
        appendLine("Breakdown: " + countsByLanguage.entries.joinToString(", ") { "${it.key.displayName}=${it.value}" })
    }.trim()
}

/**
 * Re-runnable migration that reclassifies every track in the local library
 * (`liked_tracks`, `playlist_tracks`, `play_history`, `downloaded_tracks`, `local_files`).
 *
 * - Always preserves [LanguageSource.MANUAL] overrides on re-runs.
 * - Supports [dryRun] = true to preview all changes and uncertain tracks without writing to Room.
 */
class LibraryLanguageMigration(
    private val dao: ShadeDao,
    private val lyricsLookup: (suspend (Track) -> SyncedLyrics?)? = null,
    private val audioDetector: AudioLanguageDetector = NoOpAudioLanguageDetector
) {
    suspend fun run(
        dryRun: Boolean = true,
        nowMs: Long = System.currentTimeMillis()
    ): LanguageMigrationReport = withContext(Dispatchers.IO) {
        val liked = dao.getAllLikedTracksSnapshot()
        val playlistTracks = dao.getAllPlaylistTracksSnapshot()
        val history = dao.getAllPlayHistorySnapshot()
        val downloads = dao.getDownloadedTracksSnapshot()
        val localFiles = dao.getLocalFilesSnapshot()
        val existingMetadata = dao.getAllTrackMetadataSnapshot().associateBy { it.trackId }

        val downloadedById = downloads.associateBy { it.id }

        // Deduplicate all unique tracks across the library
        val allTracks = LinkedHashMap<String, Track>()
        downloads.forEach { d -> allTracks.putIfAbsent(d.id, d.toTrack()) }
        liked.forEach { l -> allTracks.putIfAbsent(l.id, l.toTrack()) }
        playlistTracks.forEach { p -> allTracks.putIfAbsent(p.trackId, p.toTrack()) }
        history.forEach { h -> allTracks.putIfAbsent(h.trackId, h.toTrack()) }
        localFiles.forEach { f ->
            val t = f.toTrack()
            allTracks.putIfAbsent(t.id, t)
        }

        val changed = mutableListOf<LanguageMigrationChange>()
        val uncertain = mutableListOf<UncertainTrackRecord>()
        val toUpsert = mutableListOf<TrackMetadataEntity>()
        val countsByLanguage = linkedMapOf<TrackLanguage, Int>()
        var unchangedCount = 0
        var manualPreservedCount = 0

        for ((trackId, track) in allTracks) {
            val prev = existingMetadata[trackId]
            val prevLang = TrackLanguage.fromCode(prev?.language)
            val prevSource = LanguageSource.fromName(prev?.languageSource)
            val prevConf = prev?.languageConfidence ?: 0f

            // Always preserve manual overrides across re-runs
            if (prev != null && prevSource == LanguageSource.MANUAL) {
                manualPreservedCount++
                countsByLanguage[prevLang] = (countsByLanguage[prevLang] ?: 0) + 1
                if (prevLang == TrackLanguage.UNKNOWN) {
                    uncertain += UncertainTrackRecord(
                        trackId = trackId,
                        title = track.title,
                        artist = track.artist,
                        language = prevLang,
                        confidence = prevConf,
                        reason = "Manually marked Unknown"
                    )
                }
                continue
            }

            // Use cached offline lyrics first; optionally query lyricsLookup if provided
            val dl = downloadedById[trackId]
            val cachedLyrics = when {
                dl?.lyricsInstrumental == true -> SyncedLyrics(synced = false, instrumental = true, source = "OFFLINE")
                !dl?.localLrcContent.isNullOrBlank() -> SyncedLyrics(
                    synced = dl?.lyricsSynced == true,
                    instrumental = false,
                    source = "OFFLINE",
                    plainText = dl?.localLrcContent.orEmpty()
                )
                else -> lyricsLookup?.let { runCatching { it(track) }.getOrNull() }
            }

            val result: LanguageClassification = TrackLanguageClassifier.classifySuspend(
                track = track,
                manualOverride = null,
                sourceMetadataLanguage = null,
                lyrics = cachedLyrics,
                rawLyricsText = dl?.localLrcContent,
                audioDetector = audioDetector
            )

            countsByLanguage[result.language] = (countsByLanguage[result.language] ?: 0) + 1

            if (result.language == TrackLanguage.UNKNOWN ||
                result.confidence < TrackLanguageClassifier.MIN_CONFIDENT_THRESHOLD
            ) {
                uncertain += UncertainTrackRecord(
                    trackId = trackId,
                    title = track.title,
                    artist = track.artist,
                    language = result.language,
                    confidence = result.confidence,
                    reason = result.reason
                )
            }

            val isDifferent = prev == null ||
                prevLang != result.language ||
                prevSource != result.source ||
                abs(prevConf - result.confidence) > 0.01f

            if (isDifferent) {
                changed += LanguageMigrationChange(
                    trackId = trackId,
                    title = track.title,
                    artist = track.artist,
                    previousLanguage = prevLang,
                    previousSource = prevSource,
                    newLanguage = result.language,
                    newConfidence = result.confidence,
                    newSource = result.source,
                    reason = result.reason
                )
                toUpsert += (prev ?: TrackMetadataEntity(trackId = trackId)).copy(
                    language = result.language.code,
                    languageConfidence = result.confidence,
                    languageSource = result.source.name,
                    updatedAt = nowMs
                )
            } else {
                unchangedCount++
            }
        }

        if (!dryRun && toUpsert.isNotEmpty()) {
            toUpsert.chunked(200).forEach { batch ->
                dao.upsertTrackMetadataBatch(batch)
            }
        }

        LanguageMigrationReport(
            dryRun = dryRun,
            totalTracksScanned = allTracks.size,
            changedTracks = changed,
            unchangedCount = unchangedCount,
            manualPreservedCount = manualPreservedCount,
            uncertainTracks = uncertain,
            countsByLanguage = countsByLanguage
        )
    }
}
