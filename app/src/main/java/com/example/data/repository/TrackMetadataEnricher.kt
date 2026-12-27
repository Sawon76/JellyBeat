package com.example.data.repository

import com.example.data.local.ShadeDao
import com.example.data.local.TrackMetadataEntity
import com.example.data.remote.SharedHttpClient
import com.example.model.SyncedLyrics
import com.example.model.Track
import com.example.model.TrackLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale

data class EnrichedTrackFeatures(
    val genre: String = "",
    val releaseYear: String = "",
    val tempoBpm: Float = -1f,
    val energy: Float = -1f,
    val moods: Set<TrackMood> = emptySet()
)

/**
 * Lazy, free, keyless background metadata enricher for tracks that lack real genre, release year,
 * tempo (BPM), energy, or mood tags (YouTube Music InnerTube hardcodes `genre = "Music"`).
 *
 * Sources:
 * - iTunes Search API (keyless): `primaryGenreName` + `releaseDate` (4-digit year)
 * - Deezer public API (keyless): `bpm` + `gain` (mapped to 0..1 energy proxy)
 * - [TrackMoodTagger]: combines genre, BPM, energy, instrumental flag, and cached lyrics
 *
 * Results are cached in Room's `track_metadata` table so each track is enriched at most once.
 */
class TrackMetadataEnricher(
    private val dao: ShadeDao,
    private val client: OkHttpClient = SharedHttpClient.fast
) {
    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun getString(url: String): String? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "JellyBeat/7.0")
            .header("Accept", "application/json")
            .build()
        client.newCall(req).execute().use { resp ->
            if (resp.isSuccessful) resp.body?.string() else null
        }
    }.getOrNull()

    suspend fun enrichTrackIfNeeded(
        track: Track,
        lyrics: SyncedLyrics? = null,
        rawLyricsText: String? = null,
        forceRefresh: Boolean = false
    ): TrackMetadataEntity = withContext(Dispatchers.IO) {
        val existing = dao.getTrackMetadata(track.id)
        val now = System.currentTimeMillis()

        if (!forceRefresh && existing != null && existing.enrichedAt > 0L) {
            // Re-run mood tagger locally if lyrics just became available and moods were empty
            if (existing.moodsCsv.isBlank() && (lyrics != null || !rawLyricsText.isNullOrBlank())) {
                val updatedTags = TrackMoodTagger.tag(
                    genre = existing.resolvedGenre.ifBlank { track.genre },
                    tempoBpm = existing.tempoBpm,
                    energy = existing.energy,
                    lyrics = lyrics,
                    rawLyricsText = rawLyricsText,
                    isInstrumental = TrackLanguage.fromCode(existing.language) == TrackLanguage.INSTRUMENTAL
                )
                if (updatedTags.moods.isNotEmpty()) {
                    val updated = existing.copy(
                        moodsCsv = TrackMood.toCsv(updatedTags.moods),
                        energy = if (updatedTags.energy >= 0f) updatedTags.energy else existing.energy,
                        updatedAt = now
                    )
                    dao.upsertTrackMetadata(updated)
                    return@withContext updated
                }
            }
            return@withContext existing
        }

        val cleanTitle = cleanQueryPart(track.title)
        val primaryArtist = TasteRecommendationEngine.extractArtists(track.artist).firstOrNull().orEmpty()
        val query = listOf(cleanTitle, primaryArtist).filter { it.isNotBlank() }.joinToString(" ")

        val (itunes, deezer) = if (query.isNotBlank()) {
            coroutineScope {
                val iDef = async { fetchFromItunes(query, cleanTitle, primaryArtist) }
                val dDef = async { fetchFromDeezer(query, cleanTitle, primaryArtist) }
                iDef.await() to dDef.await()
            }
        } else {
            null to null
        }

        val resolvedGenre = itunes?.genre?.takeIf { it.isNotBlank() }
            ?: existing?.resolvedGenre?.takeIf { it.isNotBlank() }
            ?: track.genre.takeUnless { it.equals("Music", true) || it.equals("Local", true) }.orEmpty()

        val resolvedYear = itunes?.releaseYear?.takeIf { it.length == 4 }
            ?: existing?.releaseYear?.takeIf { it.length == 4 }
            ?: track.releaseYear.takeIf { it.length == 4 }.orEmpty()

        val bpm = deezer?.tempoBpm?.takeIf { it in 40f..220f }
            ?: existing?.tempoBpm?.takeIf { it in 40f..220f }
            ?: -1f

        val energy = deezer?.energy?.takeIf { it in 0f..1f }
            ?: existing?.energy?.takeIf { it in 0f..1f }
            ?: -1f

        val offline = dao.getDownloadedTrack(track.id)
        val effectiveLyricsText = rawLyricsText ?: offline?.localLrcContent
        val isInstrumental = offline?.lyricsInstrumental == true ||
            lyrics?.instrumental == true ||
            TrackLanguage.fromCode(existing?.language) == TrackLanguage.INSTRUMENTAL

        val tagged = TrackMoodTagger.tag(
            genre = resolvedGenre,
            tempoBpm = bpm,
            energy = energy,
            lyrics = lyrics,
            rawLyricsText = effectiveLyricsText,
            isInstrumental = isInstrumental
        )

        val entity = (existing ?: TrackMetadataEntity(trackId = track.id)).copy(
            resolvedGenre = tagged.genre.ifBlank { resolvedGenre },
            releaseYear = resolvedYear,
            moodsCsv = TrackMood.toCsv(tagged.moods),
            energy = tagged.energy,
            tempoBpm = tagged.tempoBpm,
            enrichedAt = now,
            updatedAt = now
        )
        dao.upsertTrackMetadata(entity)
        entity
    }

    private data class ItunesResult(val genre: String, val releaseYear: String)
    private data class DeezerResult(val tempoBpm: Float, val energy: Float)

    private fun fetchFromItunes(query: String, cleanTitle: String, primaryArtist: String): ItunesResult? {
        val raw = getString("https://itunes.apple.com/search?term=${encode(query)}&entity=song&limit=5")
            ?: return null
        val results = runCatching { JSONObject(raw).optJSONArray("results") }.getOrNull() ?: return null
        val normTitle = normalize(cleanTitle)
        val normArtist = normalize(primaryArtist)

        for (i in 0 until results.length()) {
            val item = results.optJSONObject(i) ?: continue
            val tName = normalize(item.optString("trackName", ""))
            val aName = normalize(item.optString("artistName", ""))
            val titleMatch = normTitle.isNotBlank() && (tName == normTitle || tName.contains(normTitle) || normTitle.contains(tName))
            val artistMatch = normArtist.isBlank() || aName.contains(normArtist) || normArtist.contains(aName)
            if (titleMatch && artistMatch) {
                val genre = item.optString("primaryGenreName", "").trim()
                val year = item.optString("releaseDate", "").take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }.orEmpty()
                if (genre.isNotBlank() || year.isNotBlank()) {
                    return ItunesResult(genre, year)
                }
            }
        }
        return null
    }

    private fun fetchFromDeezer(query: String, cleanTitle: String, primaryArtist: String): DeezerResult? {
        val raw = getString("https://api.deezer.com/search?q=${encode(query)}&limit=5") ?: return null
        val data = runCatching { JSONObject(raw).optJSONArray("data") }.getOrNull() ?: return null
        val normTitle = normalize(cleanTitle)
        val normArtist = normalize(primaryArtist)

        var matchedId = -1L
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val tName = normalize(item.optString("title", ""))
            val aName = normalize(item.optJSONObject("artist")?.optString("name", "").orEmpty())
            val titleMatch = normTitle.isNotBlank() && (tName == normTitle || tName.contains(normTitle) || normTitle.contains(tName))
            val artistMatch = normArtist.isBlank() || aName.contains(normArtist) || normArtist.contains(aName)
            if (titleMatch && artistMatch) {
                matchedId = item.optLong("id", -1L)
                if (matchedId > 0L) break
            }
        }
        if (matchedId <= 0L) return null

        // Fetch full track detail from Deezer to get real `bpm` and `gain`
        val detailRaw = getString("https://api.deezer.com/track/$matchedId") ?: return null
        val detail = runCatching { JSONObject(detailRaw) }.getOrNull() ?: return null
        val bpm = detail.optDouble("bpm", -1.0).toFloat().takeIf { it in 40f..220f } ?: -1f
        val gain = if (detail.has("gain") && !detail.isNull("gain")) detail.optDouble("gain", Double.NaN).toFloat() else null
        val energy = TrackMoodTagger.estimateEnergyFromGainAndBpm(
            gainDb = gain?.takeUnless { it.isNaN() },
            tempoBpm = bpm.takeIf { it > 0f }
        )
        return if (bpm > 0f || energy >= 0f) DeezerResult(bpm, energy) else null
    }

    private fun cleanQueryPart(raw: String): String = raw
        .replace(Regex("""\([^)]*\)|\[[^\]]*\]"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()

    private fun normalize(raw: String): String = raw
        .lowercase(Locale.ROOT)
        .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()
}
