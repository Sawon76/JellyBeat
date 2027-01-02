package com.example.data.local

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.audio.ShortSongFilter
import com.example.audio.SmartSleepRules
import com.example.model.EqPreset
import com.example.model.TrackLanguage
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.AppIconPreset
import com.example.ui.theme.ShadeThemePreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import org.json.JSONObject

private val Context.shadeDataStore: DataStore<Preferences> by preferencesDataStore(name = "shadetube_prefs")

@Immutable
data class DislikedTrackInfo(
    val id: String,
    val title: String,
    val artist: String,
    val artworkUrl: String = ""
)

data class UserSettings(
    val themePreset: ShadeThemePreset = ShadeThemePreset.CALM,
    val accentPreset: AccentPreset = AccentPreset.DEFAULT,
    val privateSession: Boolean = false,
    val skipExplicit: Boolean = false,
    val autoplayRadio: Boolean = true,
    val playbackSpeed: Float = 1.0f,
    val eqEnabled: Boolean = false,
    val eqPreset: EqPreset = EqPreset.FLAT,
    val eqBandGainsMb: List<Int> = listOf(0, 0, 0, 0, 0),
    val eqCustomBandGainsMb: List<Int> = listOf(0, 0, 0, 0, 0),
    val extraBassPercent: Int = 0,
    val bassBoostStrength: Int = 0,
    val lyricsOffsetMs: Int = 0,
    val lastNotifiedUpdateVersionCode: Int = 0,
    val skipSponsorSegments: Boolean = true,
    val firstPlayTimestampMs: Long = 0L,
    val lastSuggestedDayKey: String = "",
    val autoDownloadPlaylistEnabled: Boolean = false,
    val autoDownloadPlaylistCount: Int = 20,
    val autoDownloadedTrackIds: Set<String> = emptySet(),
    val favoriteArtists: List<String> = emptyList(),
    val preferredLanguages: List<TrackLanguage> = emptyList(),
    val artistOnboardingCompleted: Boolean = false,
    val lastSmartDownloadSyncDayKey: String = "",
    val smartDownloadWifiOnly: Boolean = true,
    val smartDownloadMaxStorageGb: Float = 2.0f,
    val smartDownloadQuality: String = "saver",
    val smartDownloadSchedule: String = "daily",
    val pinnedSmartTrackIds: Set<String> = emptySet(),
    val blockedSmartTrackIds: Set<String> = emptySet(),
    val dislikedTracksInfo: Map<String, DislikedTrackInfo> = emptyMap(),
    val userName: String = "",
    val streamingQuality: String = "high",
    val dataSaverEnabled: Boolean = false,
    val loudnessNormMode: String = "track",
    val loudnessTargetLevel: String = "normal",
    val loudnessPreAnalyzeNext: Boolean = true,
    val pauseOnHeadphonesUnplugged: Boolean = true,
    val autoResumeOnBluetoothReconnect: Boolean = false,
    val headsetLongPressAction: String = "none",
    val hideLockScreenDetails: Boolean = false,
    val pauseOnOtherAppAudio: Boolean = true,
    val duckOnNotifications: Boolean = true,
    val resumeOnWiredConnect: Boolean = false,
    val btAutoResumeSameDeviceOnly: Boolean = true,
    val btAutoResumeWindowMin: Int = 10,
    val resumeAfterCalls: Boolean = true,
    val saveSearchHistory: Boolean = true,
    val playSearchFromResults: Boolean = true,
    val hideShortSongsEnabled: Boolean = true,
    val minSongDurationMs: Long = ShortSongFilter.MIN_SONG_DURATION_MS,
    val smartSleepLastMinutes: Int = SmartSleepRules.DEFAULT_MINUTES,
    val stepSyncSpeedNudgeEnabled: Boolean = false,
    val skipMemoryEnabled: Boolean = true,
    val livingCoverEnabled: Boolean = false,
    val appIconPreset: AppIconPreset = AppIconPreset.DEFAULT
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME = stringPreferencesKey("theme_preset")
        val ACCENT = stringPreferencesKey("accent_preset")
        val PRIVATE_SESSION = booleanPreferencesKey("private_session")
        val SKIP_EXPLICIT = booleanPreferencesKey("skip_explicit")
        val AUTOPLAY_RADIO = booleanPreferencesKey("autoplay_radio")
        val PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        val EQ_PRESET = stringPreferencesKey("eq_preset")
        val EQ_BANDS = stringPreferencesKey("eq_bands")
        val EQ_CUSTOM_BANDS = stringPreferencesKey("eq_custom_bands")
        val EXTRA_BASS_PERCENT = intPreferencesKey("extra_bass_percent")
        val BASS_BOOST = intPreferencesKey("bass_boost")
        val LYRICS_OFFSET = intPreferencesKey("lyrics_offset")
        val LAST_NOTIFIED_UPDATE_VERSION = intPreferencesKey("last_notified_update_version")
        val SKIP_SPONSOR_SEGMENTS = booleanPreferencesKey("skip_sponsor_segments")
        val FIRST_PLAY_TIMESTAMP_MS = longPreferencesKey("first_play_timestamp_ms")
        val LAST_SUGGESTED_DAY_KEY = stringPreferencesKey("last_suggested_day_key")
        val AUTO_DOWNLOAD_PLAYLIST_ENABLED = booleanPreferencesKey("auto_download_playlist_enabled")
        val AUTO_DOWNLOAD_PLAYLIST_COUNT = intPreferencesKey("auto_download_playlist_count")
        val AUTO_DOWNLOADED_TRACK_IDS = stringPreferencesKey("auto_downloaded_track_ids")
        val FAVORITE_ARTISTS = stringPreferencesKey("favorite_artists")
        val PREFERRED_LANGUAGES = stringPreferencesKey("preferred_languages")
        val ARTIST_ONBOARDING_COMPLETED = booleanPreferencesKey("artist_onboarding_completed")
        val LAST_SMART_DOWNLOAD_SYNC_DAY_KEY = stringPreferencesKey("last_smart_download_sync_day_key")
        val SMART_DOWNLOAD_WIFI_ONLY = booleanPreferencesKey("smart_download_wifi_only")
        val SMART_DOWNLOAD_MAX_STORAGE_GB = floatPreferencesKey("smart_download_max_storage_gb")
        val SMART_DOWNLOAD_QUALITY = stringPreferencesKey("smart_download_quality")
        val SMART_DOWNLOAD_SCHEDULE = stringPreferencesKey("smart_download_schedule")
        val PINNED_SMART_TRACK_IDS = stringPreferencesKey("pinned_smart_track_ids")
        val BLOCKED_SMART_TRACK_IDS = stringPreferencesKey("blocked_smart_track_ids")
        val DISLIKED_TRACKS_META = stringPreferencesKey("disliked_tracks_meta")
        val USER_NAME = stringPreferencesKey("user_name")
        val STREAMING_QUALITY = stringPreferencesKey("streaming_quality")
        val DATA_SAVER_ENABLED = booleanPreferencesKey("data_saver_enabled")
        val LOUDNESS_NORM_MODE = stringPreferencesKey("loudness_norm_mode")
        val LOUDNESS_TARGET_LEVEL = stringPreferencesKey("loudness_target_level")
        val LOUDNESS_PRE_ANALYZE_NEXT = booleanPreferencesKey("loudness_pre_analyze_next")
        val PAUSE_ON_UNPLUG = booleanPreferencesKey("pause_on_headphones_unplugged")
        val BT_AUTO_RESUME = booleanPreferencesKey("auto_resume_bluetooth_reconnect")
        val HEADSET_LONG_PRESS = stringPreferencesKey("headset_long_press_action")
        val HIDE_LOCK_SCREEN_DETAILS = booleanPreferencesKey("hide_lock_screen_details")
        val PAUSE_ON_OTHER_APP_AUDIO = booleanPreferencesKey("pause_on_other_app_audio")
        val DUCK_ON_NOTIFICATIONS = booleanPreferencesKey("duck_on_notifications")
        val RESUME_ON_WIRED_CONNECT = booleanPreferencesKey("resume_on_wired_connect")
        val BT_AUTO_RESUME_SAME_DEVICE = booleanPreferencesKey("bt_auto_resume_same_device")
        val BT_AUTO_RESUME_WINDOW_MIN = intPreferencesKey("bt_auto_resume_window_min")
        val RESUME_AFTER_CALLS = booleanPreferencesKey("resume_after_calls")
        val SAVE_SEARCH_HISTORY = booleanPreferencesKey("save_search_history")
        val PLAY_SEARCH_FROM_RESULTS = booleanPreferencesKey("play_search_from_results")
        val HIDE_SHORT_SONGS_ENABLED = booleanPreferencesKey("hide_short_songs_enabled")
        val MIN_SONG_DURATION_MS = longPreferencesKey("min_song_duration_ms")
        val SMART_SLEEP_LAST_MINUTES = intPreferencesKey("smart_sleep_last_minutes")
        val STEP_SYNC_SPEED_NUDGE = booleanPreferencesKey("step_sync_speed_nudge")
        val SKIP_MEMORY_ENABLED = booleanPreferencesKey("skip_memory_enabled")
        val LIVING_COVER_ENABLED = booleanPreferencesKey("living_cover_enabled")
        val APP_ICON = stringPreferencesKey("app_icon_preset")
        val LISTEN_TOGETHER_ROOM_KEY = stringPreferencesKey("listen_together_room_key")
        val LISTEN_TOGETHER_IS_OWNER = booleanPreferencesKey("listen_together_is_owner")
        val LISTEN_TOGETHER_EXPIRES_AT = longPreferencesKey("listen_together_expires_at")
        val LISTEN_TOGETHER_SHARE_PLAYLISTS = booleanPreferencesKey("listen_together_share_playlists")
    }

    val settings: Flow<UserSettings> = context.shadeDataStore.data.map { prefs ->
        val bandList = prefs[Keys.EQ_BANDS]
            ?.split(",")
            ?.mapNotNull { it.toIntOrNull() }
            ?.takeIf { it.size == 5 }
            ?: listOf(0, 0, 0, 0, 0)
        val customBandList = prefs[Keys.EQ_CUSTOM_BANDS]
            ?.split(",")
            ?.mapNotNull { it.toIntOrNull() }
            ?.takeIf { it.size == 5 }
            ?: if (prefs[Keys.EQ_PRESET] == EqPreset.CUSTOM.id) bandList else listOf(0, 0, 0, 0, 0)
        val resolvedPreset = EqPreset.fromId(prefs[Keys.EQ_PRESET] ?: EqPreset.FLAT.id)
        val effectiveBandList = if (resolvedPreset == EqPreset.CUSTOM) {
            customBandList
        } else {
            resolvedPreset.gainsMb
        }

        UserSettings(
            themePreset = ShadeThemePreset.fromId(prefs[Keys.THEME] ?: ShadeThemePreset.CALM.id),
            accentPreset = AccentPreset.fromId(prefs[Keys.ACCENT] ?: AccentPreset.DEFAULT.id),
            privateSession = prefs[Keys.PRIVATE_SESSION] ?: false,
            skipExplicit = prefs[Keys.SKIP_EXPLICIT] ?: false,
            autoplayRadio = prefs[Keys.AUTOPLAY_RADIO] ?: true,
            playbackSpeed = prefs[Keys.PLAYBACK_SPEED] ?: 1.0f,
            eqEnabled = prefs[Keys.EQ_ENABLED] ?: false,
            eqPreset = resolvedPreset,
            eqBandGainsMb = effectiveBandList,
            eqCustomBandGainsMb = customBandList,
            extraBassPercent = com.example.audio.ParametricEqDsp.quantizeExtraBassPercent(
                prefs[Keys.EXTRA_BASS_PERCENT] ?: 0
            ),
            bassBoostStrength = prefs[Keys.BASS_BOOST] ?: 0,
            lyricsOffsetMs = prefs[Keys.LYRICS_OFFSET] ?: 0,
            lastNotifiedUpdateVersionCode = prefs[Keys.LAST_NOTIFIED_UPDATE_VERSION] ?: 0,
            skipSponsorSegments = prefs[Keys.SKIP_SPONSOR_SEGMENTS] ?: true,
            firstPlayTimestampMs = prefs[Keys.FIRST_PLAY_TIMESTAMP_MS] ?: 0L,
            lastSuggestedDayKey = prefs[Keys.LAST_SUGGESTED_DAY_KEY] ?: "",
            autoDownloadPlaylistEnabled = prefs[Keys.AUTO_DOWNLOAD_PLAYLIST_ENABLED] ?: false,
            autoDownloadPlaylistCount = (prefs[Keys.AUTO_DOWNLOAD_PLAYLIST_COUNT] ?: 20).coerceIn(5, 100),
            autoDownloadedTrackIds = prefs[Keys.AUTO_DOWNLOADED_TRACK_IDS]
                ?.split(",")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.toSet()
                ?: emptySet(),
            favoriteArtists = prefs[Keys.FAVORITE_ARTISTS]
                ?.split("||")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.distinctBy { it.lowercase() }
                ?: emptyList(),
            preferredLanguages = prefs[Keys.PREFERRED_LANGUAGES]
                ?.split(",")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.map { TrackLanguage.fromCode(it) }
                ?.filter { it != TrackLanguage.UNKNOWN }
                ?.distinct()
                ?: emptyList(),
            artistOnboardingCompleted = prefs[Keys.ARTIST_ONBOARDING_COMPLETED] ?: false,
            lastSmartDownloadSyncDayKey = prefs[Keys.LAST_SMART_DOWNLOAD_SYNC_DAY_KEY] ?: "",
            smartDownloadWifiOnly = prefs[Keys.SMART_DOWNLOAD_WIFI_ONLY] ?: true,
            smartDownloadMaxStorageGb = (prefs[Keys.SMART_DOWNLOAD_MAX_STORAGE_GB] ?: 2.0f).coerceIn(0.5f, 16.0f),
            smartDownloadQuality = prefs[Keys.SMART_DOWNLOAD_QUALITY] ?: "saver",
            smartDownloadSchedule = prefs[Keys.SMART_DOWNLOAD_SCHEDULE] ?: "daily",
            pinnedSmartTrackIds = parseIdSet(prefs[Keys.PINNED_SMART_TRACK_IDS]),
            blockedSmartTrackIds = parseIdSet(prefs[Keys.BLOCKED_SMART_TRACK_IDS]),
            dislikedTracksInfo = parseDislikedMeta(prefs[Keys.DISLIKED_TRACKS_META]),
            userName = prefs[Keys.USER_NAME]?.trim().orEmpty(),
            streamingQuality = prefs[Keys.STREAMING_QUALITY] ?: "high",
            dataSaverEnabled = prefs[Keys.DATA_SAVER_ENABLED] ?: false,
            loudnessNormMode = prefs[Keys.LOUDNESS_NORM_MODE] ?: "track",
            loudnessTargetLevel = prefs[Keys.LOUDNESS_TARGET_LEVEL] ?: "normal",
            loudnessPreAnalyzeNext = prefs[Keys.LOUDNESS_PRE_ANALYZE_NEXT] ?: true,
            pauseOnHeadphonesUnplugged = prefs[Keys.PAUSE_ON_UNPLUG] ?: true,
            autoResumeOnBluetoothReconnect = prefs[Keys.BT_AUTO_RESUME] ?: false,
            headsetLongPressAction = prefs[Keys.HEADSET_LONG_PRESS] ?: "none",
            hideLockScreenDetails = prefs[Keys.HIDE_LOCK_SCREEN_DETAILS] ?: false,
            pauseOnOtherAppAudio = prefs[Keys.PAUSE_ON_OTHER_APP_AUDIO] ?: true,
            duckOnNotifications = prefs[Keys.DUCK_ON_NOTIFICATIONS] ?: true,
            resumeOnWiredConnect = prefs[Keys.RESUME_ON_WIRED_CONNECT] ?: false,
            btAutoResumeSameDeviceOnly = prefs[Keys.BT_AUTO_RESUME_SAME_DEVICE] ?: true,
            btAutoResumeWindowMin = (prefs[Keys.BT_AUTO_RESUME_WINDOW_MIN] ?: 10).coerceIn(1, 60),
            resumeAfterCalls = prefs[Keys.RESUME_AFTER_CALLS] ?: true,
            saveSearchHistory = prefs[Keys.SAVE_SEARCH_HISTORY] ?: true,
            playSearchFromResults = prefs[Keys.PLAY_SEARCH_FROM_RESULTS] ?: true,
            hideShortSongsEnabled = prefs[Keys.HIDE_SHORT_SONGS_ENABLED] ?: true,
            minSongDurationMs = (prefs[Keys.MIN_SONG_DURATION_MS] ?: ShortSongFilter.MIN_SONG_DURATION_MS).coerceAtLeast(1_000L),
            smartSleepLastMinutes = SmartSleepRules.snapMinutes(
                (prefs[Keys.SMART_SLEEP_LAST_MINUTES] ?: SmartSleepRules.DEFAULT_MINUTES).toFloat()
            ),
            stepSyncSpeedNudgeEnabled = prefs[Keys.STEP_SYNC_SPEED_NUDGE] ?: false,
            skipMemoryEnabled = prefs[Keys.SKIP_MEMORY_ENABLED] ?: true,
            livingCoverEnabled = prefs[Keys.LIVING_COVER_ENABLED] ?: false,
            appIconPreset = AppIconPreset.fromId(prefs[Keys.APP_ICON] ?: AppIconPreset.DEFAULT.id)
        )
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    suspend fun setTheme(preset: ShadeThemePreset) {
        context.shadeDataStore.edit { it[Keys.THEME] = preset.id }
    }

    suspend fun setStreamingQuality(quality: String) {
        val clean = quality.lowercase().takeIf { it in setOf("auto", "low", "medium", "high") } ?: "high"
        context.shadeDataStore.edit { it[Keys.STREAMING_QUALITY] = clean }
    }

    suspend fun setDataSaverEnabled(enabled: Boolean) {
        context.shadeDataStore.edit { it[Keys.DATA_SAVER_ENABLED] = enabled }
    }

    suspend fun setLoudnessNormMode(mode: String) {
        val clean = mode.lowercase().takeIf { it in setOf("off", "track", "album") } ?: "track"
        context.shadeDataStore.edit { it[Keys.LOUDNESS_NORM_MODE] = clean }
    }

    suspend fun setLoudnessTargetLevel(level: String) {
        val clean = level.lowercase().takeIf { it in setOf("quiet", "normal", "loud") } ?: "normal"
        context.shadeDataStore.edit { it[Keys.LOUDNESS_TARGET_LEVEL] = clean }
    }

    suspend fun setPauseOnHeadphonesUnplugged(enabled: Boolean) {
        context.shadeDataStore.edit { it[Keys.PAUSE_ON_UNPLUG] = enabled }
    }

    suspend fun setAutoResumeOnBluetoothReconnect(enabled: Boolean) {
        context.shadeDataStore.edit { it[Keys.BT_AUTO_RESUME] = enabled }
    }

    suspend fun setHeadsetLongPressAction(action: String) {
        val clean = action.lowercase().takeIf { it in setOf("none", "like", "dislike") } ?: "none"
        context.shadeDataStore.edit { it[Keys.HEADSET_LONG_PRESS] = clean }
    }

    suspend fun setHideLockScreenDetails(enabled: Boolean) {
        context.shadeDataStore.edit { it[Keys.HIDE_LOCK_SCREEN_DETAILS] = enabled }
    }

    suspend fun setPauseOnOtherAppAudio(enabled: Boolean) {
        context.shadeDataStore.edit { it[Keys.PAUSE_ON_OTHER_APP_AUDIO] = enabled }
    }

    suspend fun setDuckOnNotifications(enabled: Boolean) {
        context.shadeDataStore.edit { it[Keys.DUCK_ON_NOTIFICATIONS] = enabled }
    }

    suspend fun setResumeOnWiredConnect(enabled: Boolean) {
        context.shadeDataStore.edit { it[Keys.RESUME_ON_WIRED_CONNECT] = enabled }
    }

    suspend fun setBtAutoResumeSameDeviceOnly(enabled: Boolean) {
        context.shadeDataStore.edit { it[Keys.BT_AUTO_RESUME_SAME_DEVICE] = enabled }
    }

    suspend fun setBtAutoResumeWindowMin(minutes: Int) {
        context.shadeDataStore.edit { it[Keys.BT_AUTO_RESUME_WINDOW_MIN] = minutes.coerceIn(1, 60) }
    }

    suspend fun setHideShortSongsEnabled(enabled: Boolean) {
        context.shadeDataStore.edit { it[Keys.HIDE_SHORT_SONGS_ENABLED] = enabled }
    }

    suspend fun setMinSongDurationMs(durationMs: Long) {
        context.shadeDataStore.edit { it[Keys.MIN_SONG_DURATION_MS] = durationMs.coerceIn(5_000L, 600_000L) }
    }

    suspend fun setSmartSleepLastMinutes(minutes: Int) {
        val snapped = SmartSleepRules.snapMinutes(minutes.toFloat())
        context.shadeDataStore.edit { it[Keys.SMART_SLEEP_LAST_MINUTES] = snapped }
    }

    suspend fun setStepSyncSpeedNudgeEnabled(enabled: Boolean) {
        context.shadeDataStore.edit { it[Keys.STEP_SYNC_SPEED_NUDGE] = enabled }
    }

    suspend fun setSkipMemoryEnabled(enabled: Boolean) {
        context.shadeDataStore.edit { it[Keys.SKIP_MEMORY_ENABLED] = enabled }
    }

    suspend fun setLivingCoverEnabled(enabled: Boolean) {
        context.shadeDataStore.edit { it[Keys.LIVING_COVER_ENABLED] = enabled }
    }

    suspend fun saveListenTogetherRoom(roomKey: String, isOwner: Boolean, expiresAtMs: Long) {
        context.shadeDataStore.edit {
            it[Keys.LISTEN_TOGETHER_ROOM_KEY] = roomKey
            it[Keys.LISTEN_TOGETHER_IS_OWNER] = isOwner
            it[Keys.LISTEN_TOGETHER_EXPIRES_AT] = expiresAtMs
        }
    }

    suspend fun getSavedListenTogetherRoom(): Triple<String, Boolean, Long>? {
        val prefs = context.shadeDataStore.data.first()
        val key = prefs[Keys.LISTEN_TOGETHER_ROOM_KEY]?.trim().orEmpty()
        if (key.isBlank()) return null
        val isOwner = prefs[Keys.LISTEN_TOGETHER_IS_OWNER] ?: false
        val expiresAt = prefs[Keys.LISTEN_TOGETHER_EXPIRES_AT] ?: 0L
        return Triple(key, isOwner, expiresAt)
    }

    suspend fun clearListenTogetherRoom() {
        context.shadeDataStore.edit {
            it.remove(Keys.LISTEN_TOGETHER_ROOM_KEY)
            it.remove(Keys.LISTEN_TOGETHER_IS_OWNER)
            it.remove(Keys.LISTEN_TOGETHER_EXPIRES_AT)
        }
    }

    suspend fun getSharePlaylistsWithPartner(): Boolean {
        val prefs = context.shadeDataStore.data.first()
        return prefs[Keys.LISTEN_TOGETHER_SHARE_PLAYLISTS] ?: true
    }

    suspend fun setSharePlaylistsWithPartner(enabled: Boolean) {
        context.shadeDataStore.edit {
            it[Keys.LISTEN_TOGETHER_SHARE_PLAYLISTS] = enabled
        }
    }

    suspend fun setResumeAfterCalls(enabled: Boolean) {
        context.shadeDataStore.edit { it[Keys.RESUME_AFTER_CALLS] = enabled }
    }

    suspend fun setSaveSearchHistory(enabled: Boolean) {
        context.shadeDataStore.edit { it[Keys.SAVE_SEARCH_HISTORY] = enabled }
    }

    suspend fun setPlaySearchFromResults(enabled: Boolean) {
        context.shadeDataStore.edit { it[Keys.PLAY_SEARCH_FROM_RESULTS] = enabled }
    }

    suspend fun setLoudnessPreAnalyzeNext(enabled: Boolean) {
        context.shadeDataStore.edit { it[Keys.LOUDNESS_PRE_ANALYZE_NEXT] = enabled }
    }

    suspend fun setAccent(preset: AccentPreset) {
        context.shadeDataStore.edit { it[Keys.ACCENT] = preset.id }
    }

    suspend fun setAppIcon(preset: AppIconPreset) {
        context.shadeDataStore.edit { it[Keys.APP_ICON] = preset.id }
    }

    suspend fun setPrivateSession(enabled: Boolean) {
        context.shadeDataStore.edit { it[Keys.PRIVATE_SESSION] = enabled }
    }

    suspend fun setSkipExplicit(enabled: Boolean) {
        context.shadeDataStore.edit { it[Keys.SKIP_EXPLICIT] = enabled }
    }

    suspend fun setAutoplayRadio(enabled: Boolean) {
        context.shadeDataStore.edit { it[Keys.AUTOPLAY_RADIO] = enabled }
    }

    suspend fun setPlaybackSpeed(speed: Float) {
        context.shadeDataStore.edit { it[Keys.PLAYBACK_SPEED] = speed.coerceIn(0.5f, 2.0f) }
    }

    suspend fun setEqEnabled(enabled: Boolean) {
        context.shadeDataStore.edit { it[Keys.EQ_ENABLED] = enabled }
    }

    suspend fun setEqPreset(preset: EqPreset) {
        context.shadeDataStore.edit {
            it[Keys.EQ_PRESET] = preset.id
            if (preset == EqPreset.CUSTOM) {
                val savedCustom = it[Keys.EQ_CUSTOM_BANDS]
                if (!savedCustom.isNullOrBlank()) {
                    it[Keys.EQ_BANDS] = savedCustom
                }
            } else {
                // Keep Keys.EQ_CUSTOM_BANDS untouched so Flat / Reset never erases Custom
                it[Keys.EQ_BANDS] = preset.gainsMb.joinToString(",")
            }
        }
    }

    suspend fun setEqBandGains(gainsMb: List<Int>) {
        val quantized = com.example.audio.EqPresets.dbToMb(
            com.example.audio.EqPresets.mbToDb(gainsMb).toList()
        )
        val encoded = quantized.joinToString(",")
        context.shadeDataStore.edit {
            it[Keys.EQ_PRESET] = EqPreset.CUSTOM.id
            it[Keys.EQ_BANDS] = encoded
            it[Keys.EQ_CUSTOM_BANDS] = encoded
        }
    }

    suspend fun setExtraBassPercent(percent: Int) {
        val quantized = com.example.audio.ParametricEqDsp.quantizeExtraBassPercent(percent)
        context.shadeDataStore.edit { it[Keys.EXTRA_BASS_PERCENT] = quantized }
    }

    suspend fun setBassBoost(strength: Int) {
        context.shadeDataStore.edit { it[Keys.BASS_BOOST] = strength.coerceIn(0, 1000) }
    }

    suspend fun setLyricsOffset(offsetMs: Int) {
        context.shadeDataStore.edit { it[Keys.LYRICS_OFFSET] = offsetMs.coerceIn(-10000, 10000) }
    }

    suspend fun setLastNotifiedUpdateVersionCode(versionCode: Int) {
        context.shadeDataStore.edit { it[Keys.LAST_NOTIFIED_UPDATE_VERSION] = versionCode }
    }

    suspend fun setSkipSponsorSegments(enabled: Boolean) {
        context.shadeDataStore.edit { it[Keys.SKIP_SPONSOR_SEGMENTS] = enabled }
    }

    suspend fun recordFirstPlayIfUnset(timestampMs: Long = System.currentTimeMillis()) {
        context.shadeDataStore.edit { prefs ->
            if ((prefs[Keys.FIRST_PLAY_TIMESTAMP_MS] ?: 0L) <= 0L) {
                prefs[Keys.FIRST_PLAY_TIMESTAMP_MS] = timestampMs
            }
        }
    }

    suspend fun setLastSuggestedDayKey(dayKey: String) {
        context.shadeDataStore.edit { it[Keys.LAST_SUGGESTED_DAY_KEY] = dayKey }
    }

    suspend fun setLastSmartDownloadSyncDayKey(dayKey: String) {
        context.shadeDataStore.edit { it[Keys.LAST_SMART_DOWNLOAD_SYNC_DAY_KEY] = dayKey }
    }

    suspend fun setSmartDownloadWifiOnly(wifiOnly: Boolean) {
        context.shadeDataStore.edit { it[Keys.SMART_DOWNLOAD_WIFI_ONLY] = wifiOnly }
    }

    suspend fun setSmartDownloadMaxStorageGb(maxGb: Float) {
        context.shadeDataStore.edit { it[Keys.SMART_DOWNLOAD_MAX_STORAGE_GB] = maxGb.coerceIn(0.5f, 16.0f) }
    }

    suspend fun setSmartDownloadQuality(quality: String) {
        context.shadeDataStore.edit { it[Keys.SMART_DOWNLOAD_QUALITY] = quality }
    }

    suspend fun setSmartDownloadSchedule(schedule: String) {
        context.shadeDataStore.edit { it[Keys.SMART_DOWNLOAD_SCHEDULE] = schedule }
    }

    suspend fun togglePinnedSmartTrack(trackId: String): Boolean {
        var nowPinned = false
        context.shadeDataStore.edit { prefs ->
            val current = parseIdSet(prefs[Keys.PINNED_SMART_TRACK_IDS]).toMutableSet()
            if (trackId in current) {
                current.remove(trackId)
                nowPinned = false
            } else {
                current.add(trackId)
                nowPinned = true
                val blocked = parseIdSet(prefs[Keys.BLOCKED_SMART_TRACK_IDS]).toMutableSet()
                if (blocked.remove(trackId)) {
                    prefs[Keys.BLOCKED_SMART_TRACK_IDS] = blocked.joinToString(",")
                }
            }
            prefs[Keys.PINNED_SMART_TRACK_IDS] = current.joinToString(",")
        }
        return nowPinned
    }

    suspend fun blockSmartTrack(
        trackId: String,
        title: String = "",
        artist: String = "",
        artworkUrl: String = ""
    ) {
        context.shadeDataStore.edit { prefs ->
            val blocked = parseIdSet(prefs[Keys.BLOCKED_SMART_TRACK_IDS]).toMutableSet()
            blocked.add(trackId)
            prefs[Keys.BLOCKED_SMART_TRACK_IDS] = blocked.joinToString(",")
            val pinned = parseIdSet(prefs[Keys.PINNED_SMART_TRACK_IDS]).toMutableSet()
            if (pinned.remove(trackId)) {
                prefs[Keys.PINNED_SMART_TRACK_IDS] = pinned.joinToString(",")
            }
            if (title.isNotBlank() || artist.isNotBlank()) {
                val meta = parseDislikedMeta(prefs[Keys.DISLIKED_TRACKS_META]).toMutableMap()
                meta[trackId] = DislikedTrackInfo(
                    id = trackId,
                    title = title.trim().take(120),
                    artist = artist.trim().take(100),
                    artworkUrl = artworkUrl.trim().take(320)
                )
                prefs[Keys.DISLIKED_TRACKS_META] = encodeDislikedMeta(meta)
            }
        }
    }

    suspend fun unblockSmartTrack(trackId: String) {
        context.shadeDataStore.edit { prefs ->
            val blocked = parseIdSet(prefs[Keys.BLOCKED_SMART_TRACK_IDS]).toMutableSet()
            blocked.remove(trackId)
            prefs[Keys.BLOCKED_SMART_TRACK_IDS] = blocked.joinToString(",")
            val meta = parseDislikedMeta(prefs[Keys.DISLIKED_TRACKS_META]).toMutableMap()
            if (meta.remove(trackId) != null) {
                prefs[Keys.DISLIKED_TRACKS_META] = encodeDislikedMeta(meta)
            }
        }
    }

    private fun parseDislikedMeta(raw: String?): Map<String, DislikedTrackInfo> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val root = JSONObject(raw)
            val out = LinkedHashMap<String, DislikedTrackInfo>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val id = keys.next()
                val obj = root.optJSONObject(id) ?: continue
                out[id] = DislikedTrackInfo(
                    id = id,
                    title = obj.optString("t", ""),
                    artist = obj.optString("a", ""),
                    artworkUrl = obj.optString("u", "")
                )
            }
            out
        }.getOrDefault(emptyMap())
    }

    private fun encodeDislikedMeta(map: Map<String, DislikedTrackInfo>): String {
        val root = JSONObject()
        map.entries.take(300).forEach { (id, info) ->
            root.put(
                id,
                JSONObject().apply {
                    put("t", info.title)
                    put("a", info.artist)
                    if (info.artworkUrl.isNotBlank()) put("u", info.artworkUrl)
                }
            )
        }
        return root.toString()
    }

    suspend fun setUserName(name: String): Boolean {
        val clean = name.trim()
        if (!isValidUserName(clean)) return false
        context.shadeDataStore.edit { it[Keys.USER_NAME] = clean }
        return true
    }

    suspend fun resetSmartDownloadLearning() {
        context.shadeDataStore.edit { prefs ->
            prefs.remove(Keys.LAST_SMART_DOWNLOAD_SYNC_DAY_KEY)
            prefs.remove(Keys.BLOCKED_SMART_TRACK_IDS)
        }
    }

    private fun parseIdSet(raw: String?): Set<String> {
        return raw?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.toSet()
            ?: emptySet()
    }

    suspend fun setAutoDownloadPlaylistEnabled(enabled: Boolean) {
        context.shadeDataStore.edit { it[Keys.AUTO_DOWNLOAD_PLAYLIST_ENABLED] = enabled }
    }

    suspend fun setAutoDownloadPlaylistCount(count: Int) {
        context.shadeDataStore.edit { it[Keys.AUTO_DOWNLOAD_PLAYLIST_COUNT] = count.coerceIn(5, 100) }
    }

    suspend fun setAutoDownloadedTrackIds(trackIds: Set<String>) {
        context.shadeDataStore.edit {
            it[Keys.AUTO_DOWNLOADED_TRACK_IDS] = trackIds.joinToString(",")
        }
    }

    suspend fun hasAnySavedPreferences(): Boolean {
        return context.shadeDataStore.data.first().asMap().isNotEmpty()
    }

    suspend fun setArtistOnboardingCompleted(completed: Boolean) {
        context.shadeDataStore.edit { it[Keys.ARTIST_ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setFavoriteArtists(artists: List<String>) {
        val cleaned = artists
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
        context.shadeDataStore.edit {
            it[Keys.FAVORITE_ARTISTS] = cleaned.joinToString("||")
        }
    }

    suspend fun setPreferredLanguages(languages: List<TrackLanguage>) {
        val cleaned = languages.filter { it != TrackLanguage.UNKNOWN }.distinct()
        context.shadeDataStore.edit {
            it[Keys.PREFERRED_LANGUAGES] = cleaned.joinToString(",") { lang -> lang.code }
        }
    }

    suspend fun addFavoriteArtist(artist: String) {
        val clean = artist.trim()
        if (clean.isEmpty()) return
        context.shadeDataStore.edit { prefs ->
            val current = prefs[Keys.FAVORITE_ARTISTS]
                ?.split("||")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.toMutableList()
                ?: mutableListOf()
            if (current.none { it.equals(clean, ignoreCase = true) }) {
                current.add(0, clean)
            }
            prefs[Keys.FAVORITE_ARTISTS] = current.joinToString("||")
        }
    }

    suspend fun removeFavoriteArtist(artist: String) {
        val target = artist.trim()
        if (target.isEmpty()) return
        context.shadeDataStore.edit { prefs ->
            val updated = prefs[Keys.FAVORITE_ARTISTS]
                ?.split("||")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() && !it.equals(target, ignoreCase = true) }
                ?: emptyList()
            prefs[Keys.FAVORITE_ARTISTS] = updated.joinToString("||")
        }
    }

    /**
     * Applies cloud-synced user preferences atomically into DataStore without touching
     * device-local keys (downloaded track IDs, Listen Together room state, update notices).
     */
    suspend fun applySyncedSettings(
        synced: UserSettings,
        dislikedIds: Set<String>,
        dislikedMeta: Map<String, DislikedTrackInfo>
    ) {
        context.shadeDataStore.edit { prefs ->
            prefs[Keys.THEME] = synced.themePreset.id
            prefs[Keys.ACCENT] = synced.accentPreset.id
            prefs[Keys.PRIVATE_SESSION] = synced.privateSession
            prefs[Keys.SKIP_EXPLICIT] = synced.skipExplicit
            prefs[Keys.AUTOPLAY_RADIO] = synced.autoplayRadio
            prefs[Keys.PLAYBACK_SPEED] = synced.playbackSpeed
            prefs[Keys.EQ_ENABLED] = synced.eqEnabled
            prefs[Keys.EQ_PRESET] = synced.eqPreset.id
            prefs[Keys.EQ_BANDS] = synced.eqBandGainsMb.joinToString(",")
            prefs[Keys.EQ_CUSTOM_BANDS] = synced.eqCustomBandGainsMb.joinToString(",")
            prefs[Keys.EXTRA_BASS_PERCENT] = synced.extraBassPercent
            prefs[Keys.BASS_BOOST] = synced.bassBoostStrength
            prefs[Keys.LYRICS_OFFSET] = synced.lyricsOffsetMs
            prefs[Keys.SKIP_SPONSOR_SEGMENTS] = synced.skipSponsorSegments
            prefs[Keys.FAVORITE_ARTISTS] = synced.favoriteArtists
                .map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
                .joinToString("||")
            prefs[Keys.PREFERRED_LANGUAGES] = synced.preferredLanguages
                .filter { it != TrackLanguage.UNKNOWN }.distinct()
                .joinToString(",") { it.code }
            if (synced.artistOnboardingCompleted) {
                prefs[Keys.ARTIST_ONBOARDING_COMPLETED] = true
            }
            if (synced.userName.isNotBlank()) {
                prefs[Keys.USER_NAME] = synced.userName.trim()
            }
            prefs[Keys.STREAMING_QUALITY] = synced.streamingQuality
            prefs[Keys.DATA_SAVER_ENABLED] = synced.dataSaverEnabled
            prefs[Keys.LOUDNESS_NORM_MODE] = synced.loudnessNormMode
            prefs[Keys.LOUDNESS_TARGET_LEVEL] = synced.loudnessTargetLevel
            prefs[Keys.LOUDNESS_PRE_ANALYZE_NEXT] = synced.loudnessPreAnalyzeNext
            prefs[Keys.PAUSE_ON_UNPLUG] = synced.pauseOnHeadphonesUnplugged
            prefs[Keys.BT_AUTO_RESUME] = synced.autoResumeOnBluetoothReconnect
            prefs[Keys.HEADSET_LONG_PRESS] = synced.headsetLongPressAction
            prefs[Keys.HIDE_LOCK_SCREEN_DETAILS] = synced.hideLockScreenDetails
            prefs[Keys.PAUSE_ON_OTHER_APP_AUDIO] = synced.pauseOnOtherAppAudio
            prefs[Keys.DUCK_ON_NOTIFICATIONS] = synced.duckOnNotifications
            prefs[Keys.RESUME_ON_WIRED_CONNECT] = synced.resumeOnWiredConnect
            prefs[Keys.BT_AUTO_RESUME_SAME_DEVICE] = synced.btAutoResumeSameDeviceOnly
            prefs[Keys.BT_AUTO_RESUME_WINDOW_MIN] = synced.btAutoResumeWindowMin.coerceIn(1, 60)
            prefs[Keys.RESUME_AFTER_CALLS] = synced.resumeAfterCalls
            prefs[Keys.SAVE_SEARCH_HISTORY] = synced.saveSearchHistory
            prefs[Keys.PLAY_SEARCH_FROM_RESULTS] = synced.playSearchFromResults
            prefs[Keys.HIDE_SHORT_SONGS_ENABLED] = synced.hideShortSongsEnabled
            prefs[Keys.MIN_SONG_DURATION_MS] = synced.minSongDurationMs.coerceAtLeast(1_000L)
            prefs[Keys.SMART_SLEEP_LAST_MINUTES] = synced.smartSleepLastMinutes
            prefs[Keys.BLOCKED_SMART_TRACK_IDS] = dislikedIds.joinToString(",")
            val metaRoot = JSONObject()
            dislikedMeta.forEach { (id, info) ->
                metaRoot.put(
                    id,
                    JSONObject().apply {
                        put("t", info.title)
                        put("a", info.artist)
                        put("u", info.artworkUrl)
                    }
                )
            }
            prefs[Keys.DISLIKED_TRACKS_META] = metaRoot.toString()
        }
    }

    /**
     * Clears account-scoped preferences on sign-out / account deletion so a subsequent account
     * never inherits the previous user's taste, artists, disliked tracks, or profile settings.
     * Local download state and device-specific flags remain untouched.
     */
    suspend fun resetAccountScopedSettings() {
        context.shadeDataStore.edit { prefs ->
            prefs.remove(Keys.FAVORITE_ARTISTS)
            prefs.remove(Keys.PREFERRED_LANGUAGES)
            prefs.remove(Keys.BLOCKED_SMART_TRACK_IDS)
            prefs.remove(Keys.DISLIKED_TRACKS_META)
            prefs.remove(Keys.PINNED_SMART_TRACK_IDS)
            prefs.remove(Keys.USER_NAME)
            prefs.remove(Keys.FIRST_PLAY_TIMESTAMP_MS)
            prefs.remove(Keys.LAST_SUGGESTED_DAY_KEY)
        }
    }

    companion object {
        const val MIN_NAME_LENGTH = 4
        const val MAX_NAME_LENGTH = 15

        fun filterUserNameInput(raw: String): String =
            raw.filter { !it.isDigit() }.take(MAX_NAME_LENGTH)

        fun isValidUserName(name: String): Boolean {
            val trimmed = name.trim()
            return trimmed.length in MIN_NAME_LENGTH..MAX_NAME_LENGTH &&
                trimmed.none { it.isDigit() }
        }
    }
}
