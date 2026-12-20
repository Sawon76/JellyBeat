package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.audio.LastPlaybackStore
import com.example.audio.PlaybackUiState
import com.example.audio.QueueState
import com.example.audio.ShadeAudioEngine
import com.example.audio.ShadePlaybackService
import com.example.media.AudioOutputDevice
import com.example.media.AudioOutputMonitor
import com.example.media.MediaSurfaceTokens
import com.example.media.WavyProgressMath
import com.example.model.RepeatMode
import com.example.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Per-widget appearance preferences configured via [JellyBeatWidgetConfigActivity].
 */
object WidgetStylePrefs {
    private const val PREFS = "jellybeat_widget_prefs"

    fun useArtBackground(context: Context, widgetId: Int): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean("art_bg_$widgetId", true)

    fun showHeartButton(context: Context, widgetId: Int): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean("show_heart_$widgetId", true)

    fun save(context: Context, widgetId: Int, useArtBg: Boolean, showHeart: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean("art_bg_$widgetId", useArtBg)
            .putBoolean("show_heart_$widgetId", showHeart)
            .apply()
    }

    fun delete(context: Context, widgetId: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove("art_bg_$widgetId")
            .remove("show_heart_$widgetId")
            .apply()
    }
}

enum class WidgetSizeTier {
    COMPACT,       // 4x1 Slim Bar
    STANDARD,      // 4x2 Medium Wide
    MINI_CHIP,     // 2x1 Mini Chip
    ART_FORWARD,   // 3x3 Art-Forward
    LYRICS_PEEK    // 4x2 Lyrics Peek
}

abstract class BaseJellyBeatWidgetProvider(private val tier: WidgetSizeTier) : AppWidgetProvider() {

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        JellyBeatWidgetUpdater.renderAllWidgetsSynchronouslyFromDisk(context)
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        // Render synchronously FIRST so widgets are never black after process death, reboot, or Doze.
        JellyBeatWidgetUpdater.renderAllWidgetsSynchronouslyFromDisk(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        JellyBeatWidgetUpdater.renderAllWidgetsSynchronouslyFromDisk(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                JellyBeatWidgetUpdater.renderAllWidgetsSynchronouslyFromDisk(context)
            }
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { WidgetStylePrefs.delete(context, it) }
    }
}

class JellyBeatCompactWidgetProvider : BaseJellyBeatWidgetProvider(WidgetSizeTier.COMPACT)
class JellyBeatStandardWidgetProvider : BaseJellyBeatWidgetProvider(WidgetSizeTier.STANDARD)
class JellyBeatMiniChipWidgetProvider : BaseJellyBeatWidgetProvider(WidgetSizeTier.MINI_CHIP)
class JellyBeatArtForwardWidgetProvider : BaseJellyBeatWidgetProvider(WidgetSizeTier.ART_FORWARD)
class JellyBeatLyricsPeekWidgetProvider : BaseJellyBeatWidgetProvider(WidgetSizeTier.LYRICS_PEEK)

/**
 * Single updater pushing consistent Material 3 Expressive RemoteViews to all 5 JellyBeat
 * Home Screen Widgets (4x1, 4x2, 2x1, 3x3, and 4x2 Lyrics Peek).
 */
object JellyBeatWidgetUpdater {

    private const val TAG = "JellyBeatWidget"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var lastResolvedPalette: MediaSurfaceTokens.SurfacePalette? = null

    private data class ActiveWidgetIds(
        val compact: IntArray,
        val standard: IntArray,
        val miniChip: IntArray,
        val artForward: IntArray,
        val lyricsPeek: IntArray
    ) {
        val isEmpty: Boolean
            get() = compact.isEmpty() && standard.isEmpty() &&
                miniChip.isEmpty() && artForward.isEmpty() && lyricsPeek.isEmpty()
    }

    private fun collectActiveIds(appCtx: Context, manager: AppWidgetManager): ActiveWidgetIds {
        return ActiveWidgetIds(
            compact = manager.getAppWidgetIds(ComponentName(appCtx, JellyBeatCompactWidgetProvider::class.java)),
            standard = manager.getAppWidgetIds(ComponentName(appCtx, JellyBeatStandardWidgetProvider::class.java)),
            miniChip = manager.getAppWidgetIds(ComponentName(appCtx, JellyBeatMiniChipWidgetProvider::class.java)),
            artForward = manager.getAppWidgetIds(ComponentName(appCtx, JellyBeatArtForwardWidgetProvider::class.java)),
            lyricsPeek = manager.getAppWidgetIds(ComponentName(appCtx, JellyBeatLyricsPeekWidgetProvider::class.java))
        )
    }

    /**
     * Synchronous, zero-network widget renderer used by onUpdate / onEnabled / BOOT_COMPLETED /
     * MY_PACKAGE_REPLACED / resize. Reads persisted [WidgetSnapshotStore] (and falls back to
     * [LastPlaybackStore] or a clean default) + cached `widget_last_art.jpg` so every widget
     * ALWAYS renders with working PendingIntents even when the app process is dead.
     */
    fun renderAllWidgetsSynchronouslyFromDisk(context: Context) {
        val appCtx = context.applicationContext
        val manager = AppWidgetManager.getInstance(appCtx) ?: return
        val ids = collectActiveIds(appCtx, manager)
        if (ids.isEmpty) return

        var snapshot = WidgetSnapshotStore.load(appCtx)
        if (snapshot.title == "Nothing playing" && snapshot.artist == "Tap to open JellyBeat") {
            val saved = LastPlaybackStore(appCtx).load()
            val savedTrack = saved?.queue?.getOrNull(saved.currentIndex)
            if (savedTrack != null) {
                val upcomingRange = (saved.currentIndex + 1) until saved.queue.size
                val upcoming = upcomingRange.take(3).map { idx -> idx to saved.queue[idx] }
                snapshot = snapshot.copy(
                    title = savedTrack.title,
                    artist = savedTrack.artist,
                    artworkUrl = savedTrack.artworkUrl,
                    isPlaying = false,
                    positionMs = saved.positionMs,
                    durationMs = saved.durationMs.takeIf { it > 0L } ?: savedTrack.durationMs,
                    totalUpcomingCount = (saved.queue.size - saved.currentIndex - 1).coerceAtLeast(0),
                    upNextTitles = upcoming.map { it.second.title },
                    upNextArtists = upcoming.map { it.second.artist },
                    upNextArtUrls = upcoming.map { it.second.artworkUrl },
                    upNextIndices = upcoming.map { it.first }
                )
            }
        } else {
            val livePlaying = runCatching { ShadeAudioEngine.getInstance(appCtx).state.value.isPlaying }.getOrDefault(false)
            if (!livePlaying && snapshot.isPlaying) {
                snapshot = snapshot.copy(isPlaying = false)
            }
        }

        val cachedArt = WidgetSnapshotStore.loadCachedArtBitmap(appCtx)
        val output = runCatching { AudioOutputMonitor(appCtx).resolveCurrentOutputDevice() }
            .getOrDefault(AudioOutputDevice(label = snapshot.outputLabel, isBluetooth = snapshot.outputIsBluetooth))

        pushRenderedViews(
            appCtx = appCtx,
            manager = manager,
            ids = ids,
            snapshot = snapshot.copy(outputLabel = output.label, outputIsBluetooth = output.isBluetooth),
            rawArt = cachedArt,
            phaseIndex = 0
        )
    }

    fun refreshFromCurrentOrSavedState(context: Context) {
        renderAllWidgetsSynchronouslyFromDisk(context)
    }

    fun hasActiveWaveWidgets(context: Context): Boolean {
        val appCtx = context.applicationContext
        val manager = AppWidgetManager.getInstance(appCtx) ?: return false
        val ids = collectActiveIds(appCtx, manager)
        return !ids.isEmpty
    }

    /**
     * Ultra-lightweight partial update pushing ONLY the flowing wavy progress bitmap + elapsed
     * timestamp, slowly rotating scalloped Play/Pause outer shape (icon stays stationary),
     * and live synced lyric lines without re-sending background artwork.
     */
    fun updateWaveProgressOnlyAsync(
        context: Context,
        isPlaying: Boolean,
        positionMs: Long,
        durationMs: Long,
        phaseIndex: Int,
        lyricTriple: Triple<String, String, String>? = null
    ) {
        val appCtx = context.applicationContext
        val manager = AppWidgetManager.getInstance(appCtx) ?: return
        val ids = collectActiveIds(appCtx, manager)
        if (ids.isEmpty) return

        val unknownDuration = durationMs <= 0L
        val progress = if (!unknownDuration) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 1f
        val density = appCtx.resources.displayMetrics.density
        val elapsedStr = WidgetExpressiveComponents.formatWidgetTime(positionMs)
        val staticOnly = MediaSurfaceTokens.isReducedMotionEnabled(appCtx)
        val rotationDeg = WidgetArtworkRenderer.scallopRotationDegreesForTime(
            nowMs = System.currentTimeMillis(),
            isPlaying = isPlaying,
            staticOnly = staticOnly
        )
        val palette = lastResolvedPalette ?: MediaSurfaceTokens.resolvePalette(appCtx, null)
        val smallScallop = WidgetArtworkRenderer.renderPlayPauseSurface(
            palette = palette,
            isPlaying = isPlaying,
            sizePx = 84,
            rotationDeg = rotationDeg
        )
        val largeScallop = WidgetArtworkRenderer.renderPlayPauseSurface(
            palette = palette,
            isPlaying = isPlaying,
            sizePx = 104,
            rotationDeg = rotationDeg
        )

        scope.launch {
            fun pushWaveAndScallop(
                widgetIds: IntArray,
                layoutRes: Int,
                hasWave: Boolean,
                hasTimestamp: Boolean,
                heightDp: Float,
                scallopBmp: Bitmap
            ) {
                for (widgetId in widgetIds) {
                    val partial = RemoteViews(appCtx.packageName, layoutRes)
                    partial.setImageViewBitmap(R.id.widget_play_surface, scallopBmp)
                    if (hasWave) {
                        val options = manager.getAppWidgetOptions(widgetId)
                        val (trackW, trackH) = computeTrackPixelSize(options, heightDp, appCtx)
                        val bmp = WidgetArtworkRenderer.renderWavyProgressBitmap(
                            progressFraction = progress,
                            isPlaying = isPlaying,
                            phaseIndex = phaseIndex,
                            widthPx = trackW,
                            heightPx = trackH,
                            density = density,
                            unknownDuration = unknownDuration
                        )
                        partial.setImageViewBitmap(R.id.widget_wavy_progress, bmp)
                    }
                    if (hasTimestamp) {
                        partial.setTextViewText(R.id.widget_time_elapsed, elapsedStr)
                    }
                    runCatching { manager.partiallyUpdateAppWidget(widgetId, partial) }
                }
            }

            pushWaveAndScallop(ids.compact, R.layout.widget_jellybeat_compact, hasWave = true, hasTimestamp = false, heightDp = 12f, scallopBmp = smallScallop)
            pushWaveAndScallop(ids.standard, R.layout.widget_jellybeat_standard, hasWave = true, hasTimestamp = true, heightDp = 20f, scallopBmp = largeScallop)
            pushWaveAndScallop(ids.miniChip, R.layout.widget_jellybeat_mini_chip, hasWave = false, hasTimestamp = false, heightDp = 0f, scallopBmp = smallScallop)
            pushWaveAndScallop(ids.artForward, R.layout.widget_jellybeat_art_forward, hasWave = false, hasTimestamp = false, heightDp = 0f, scallopBmp = largeScallop)

            if (ids.lyricsPeek.isNotEmpty()) {
                for (widgetId in ids.lyricsPeek) {
                    val partial = RemoteViews(appCtx.packageName, R.layout.widget_jellybeat_lyrics_peek)
                    partial.setImageViewBitmap(R.id.widget_play_surface, smallScallop)
                    if (lyricTriple != null) {
                        val (prevL, curL, nextL) = lyricTriple
                        partial.setTextViewText(R.id.widget_lyric_prev, prevL)
                        partial.setTextViewText(
                            R.id.widget_lyric_current,
                            curL.ifBlank { "No synced lyrics for this track" }
                        )
                        partial.setTextViewText(R.id.widget_lyric_next, nextL)
                    }
                    runCatching { manager.partiallyUpdateAppWidget(widgetId, partial) }
                }
            }
        }
    }

    fun updateAllWidgetsAsync(
        context: Context,
        playbackState: PlaybackUiState,
        queueState: QueueState,
        positionMs: Long,
        isLiked: Boolean,
        outputDevice: AudioOutputDevice,
        quickPicks: List<Track> = emptyList(),
        lyricTriple: Triple<String, String, String> = Triple("", "", ""),
        phaseIndex: Int = WavyProgressMath.phaseIndexForTime(
            nowMs = System.currentTimeMillis(),
            isPlaying = playbackState.isPlaying,
            staticOnly = MediaSurfaceTokens.isReducedMotionEnabled(context)
        )
    ) {
        val appCtx = context.applicationContext
        val manager = AppWidgetManager.getInstance(appCtx) ?: return
        val ids = collectActiveIds(appCtx, manager)
        if (ids.isEmpty) return

        scope.launch {
            val saved = if (playbackState.currentTrack == null) LastPlaybackStore(appCtx).load() else null
            val activeTrack = playbackState.currentTrack ?: saved?.queue?.getOrNull(saved.currentIndex)
            val durationMs = playbackState.durationMs.takeIf { it > 0L }
                ?: activeTrack?.durationMs
                ?: saved?.durationMs
                ?: 0L
            val effectivePosMs = if (playbackState.currentTrack != null) positionMs else (saved?.positionMs ?: 0L)

            val upcomingItems = if (queueState.items.isNotEmpty() && queueState.currentIndex >= 0) {
                ((queueState.currentIndex + 1) until queueState.items.size)
                    .asSequence()
                    .filter { !queueState.items[it].isUnavailable }
                    .map { idx -> idx to queueState.items[idx].track }
                    .toList()
            } else {
                emptyList()
            }
            val top3Upcoming = upcomingItems.take(3)
            val top3QuickPicks = quickPicks.take(3)

            val prevSnap = WidgetSnapshotStore.load(appCtx)
            val snapshot = PersistedWidgetSnapshot(
                title = activeTrack?.title ?: "Nothing playing",
                artist = activeTrack?.artist ?: "Tap to open JellyBeat",
                artworkUrl = activeTrack?.artworkUrl.orEmpty(),
                isPlaying = playbackState.isPlaying,
                isLiked = isLiked,
                shuffleEnabled = queueState.shuffleEnabled,
                repeatModeName = queueState.repeatMode.name,
                positionMs = effectivePosMs,
                durationMs = durationMs,
                outputLabel = outputDevice.label,
                outputIsBluetooth = outputDevice.isBluetooth,
                totalUpcomingCount = upcomingItems.size,
                upNextTitles = top3Upcoming.map { it.second.title },
                upNextArtists = top3Upcoming.map { it.second.artist },
                upNextArtUrls = top3Upcoming.map { it.second.artworkUrl },
                upNextIndices = top3Upcoming.map { it.first },
                quickPickTitles = if (top3QuickPicks.isNotEmpty()) top3QuickPicks.map { it.title } else prevSnap.quickPickTitles,
                quickPickIds = if (top3QuickPicks.isNotEmpty()) top3QuickPicks.map { it.id } else prevSnap.quickPickIds,
                quickPickArtUrls = if (top3QuickPicks.isNotEmpty()) top3QuickPicks.map { it.artworkUrl } else prevSnap.quickPickArtUrls,
                lyricPrev = lyricTriple.first,
                lyricCurrent = lyricTriple.second,
                lyricNext = lyricTriple.third
            )
            WidgetSnapshotStore.save(appCtx, snapshot)

            val rawArt = activeTrack?.artworkUrl?.takeIf { it.isNotBlank() }?.let { url ->
                WidgetArtworkRenderer.loadArtworkBitmap(appCtx, url)?.also { bmp ->
                    WidgetSnapshotStore.saveCachedArtBitmap(appCtx, url, bmp)
                }
            } ?: WidgetSnapshotStore.loadCachedArtBitmap(appCtx)

            pushRenderedViews(
                appCtx = appCtx,
                manager = manager,
                ids = ids,
                snapshot = snapshot,
                rawArt = rawArt,
                phaseIndex = phaseIndex
            )
        }
    }

    private fun pushRenderedViews(
        appCtx: Context,
        manager: AppWidgetManager,
        ids: ActiveWidgetIds,
        snapshot: PersistedWidgetSnapshot,
        rawArt: Bitmap?,
        phaseIndex: Int
    ) {
        val palette = MediaSurfaceTokens.resolvePalette(appCtx, rawArt)
        lastResolvedPalette = palette
        val rotationDeg = WidgetArtworkRenderer.scallopRotationDegreesForTime(
            nowMs = System.currentTimeMillis(),
            isPlaying = snapshot.isPlaying,
            staticOnly = MediaSurfaceTokens.isReducedMotionEnabled(appCtx)
        )
        val density = appCtx.resources.displayMetrics.density
        val unknownDuration = snapshot.durationMs <= 0L
        val progress = if (!unknownDuration) {
            (snapshot.positionMs.toFloat() / snapshot.durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        val roundedThumb = WidgetArtworkRenderer.renderRoundedThumb(rawArt, sizePx = 120, cornerRadiusPx = 24f)
        val squircleArt = WidgetArtworkRenderer.renderExpressiveSquircleArt(
            artwork = rawArt,
            palette = palette,
            isPlaying = snapshot.isPlaying,
            sizePx = 144,
            cornerRadiusPx = 30f
        )
        val repeatMode = runCatching { RepeatMode.valueOf(snapshot.repeatModeName) }.getOrDefault(RepeatMode.OFF)

        fun renderAndPush(widgetIds: IntArray, tier: WidgetSizeTier) {
            for (widgetId in widgetIds) {
                val useArtBg = WidgetStylePrefs.useArtBackground(appCtx, widgetId)
                val showHeart = WidgetStylePrefs.showHeartButton(appCtx, widgetId)
                val options = manager.getAppWidgetOptions(widgetId)
                val minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
                val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 120)

                val layoutRes = when (tier) {
                    WidgetSizeTier.COMPACT -> R.layout.widget_jellybeat_compact
                    WidgetSizeTier.STANDARD -> R.layout.widget_jellybeat_standard
                    WidgetSizeTier.MINI_CHIP -> R.layout.widget_jellybeat_mini_chip
                    WidgetSizeTier.ART_FORWARD -> R.layout.widget_jellybeat_art_forward
                    WidgetSizeTier.LYRICS_PEEK -> R.layout.widget_jellybeat_lyrics_peek
                }
                val views = RemoteViews(appCtx.packageName, layoutRes)

                // Background surface: full-bleed art for 3x3 Art-Forward; blurred tinted M3 surface for others
                val bgBitmap = when (tier) {
                    WidgetSizeTier.ART_FORWARD -> WidgetArtworkRenderer.renderCardBackgroundBitmap(
                        artwork = rawArt,
                        palette = palette,
                        widthPx = 320,
                        heightPx = 320,
                        useArtBackground = useArtBg
                    )
                    WidgetSizeTier.MINI_CHIP -> WidgetArtworkRenderer.renderBlurredTintedBackdrop(
                        artwork = if (useArtBg) rawArt else null,
                        palette = palette,
                        widthPx = 220,
                        heightPx = 96
                    )
                    WidgetSizeTier.COMPACT -> WidgetArtworkRenderer.renderBlurredTintedBackdrop(
                        artwork = if (useArtBg) rawArt else null,
                        palette = palette,
                        widthPx = 360,
                        heightPx = 96
                    )
                    WidgetSizeTier.STANDARD, WidgetSizeTier.LYRICS_PEEK -> WidgetArtworkRenderer.renderBlurredTintedBackdrop(
                        artwork = if (useArtBg) rawArt else null,
                        palette = palette,
                        widthPx = 360,
                        heightPx = 180
                    )
                }
                views.setImageViewBitmap(R.id.widget_bg_art, bgBitmap)

                // Common metadata + open app + Play/Pause expressive morph
                views.setTextViewText(R.id.widget_title, snapshot.title)
                views.setTextViewText(R.id.widget_artist, snapshot.artist)
                views.setOnClickPendingIntent(R.id.widget_open_app, buildOpenAppPendingIntent(appCtx, widgetId))

                val playSizePx = when (tier) {
                    WidgetSizeTier.MINI_CHIP, WidgetSizeTier.COMPACT, WidgetSizeTier.LYRICS_PEEK -> 84
                    else -> 104
                }
                WidgetExpressiveComponents.bindPlayPauseButton(
                    views = views,
                    surfaceBgViewId = R.id.widget_play_surface,
                    iconViewId = R.id.widget_btn_play_pause,
                    containerClickId = R.id.widget_play_container,
                    palette = palette,
                    isPlaying = snapshot.isPlaying,
                    clickIntent = buildServiceActionPendingIntent(
                        appCtx,
                        ShadePlaybackService.ACTION_WIDGET_PLAY_PAUSE,
                        1000 + widgetId
                    ),
                    sizePx = playSizePx,
                    rotationDeg = rotationDeg
                )

                // Prev / Next on all tiers except 2x1 Mini Chip
                if (tier != WidgetSizeTier.MINI_CHIP) {
                    views.setOnClickPendingIntent(
                        R.id.widget_btn_prev,
                        buildServiceActionPendingIntent(appCtx, ShadePlaybackService.ACTION_WIDGET_PREV, 2000 + widgetId)
                    )
                    views.setOnClickPendingIntent(
                        R.id.widget_btn_next,
                        buildServiceActionPendingIntent(appCtx, ShadePlaybackService.ACTION_WIDGET_NEXT, 3000 + widgetId)
                    )
                }

                // Tier-specific bindings
                when (tier) {
                    WidgetSizeTier.MINI_CHIP -> {
                        if (roundedThumb != null) views.setImageViewBitmap(R.id.widget_thumb, roundedThumb)
                        else views.setImageViewResource(R.id.widget_thumb, R.drawable.ic_app_play_badge)
                    }

                    WidgetSizeTier.COMPACT -> {
                        if (roundedThumb != null) views.setImageViewBitmap(R.id.widget_thumb, roundedThumb)
                        else views.setImageViewResource(R.id.widget_thumb, R.drawable.ic_app_play_badge)
                        val (trackW, trackH) = computeTrackPixelSize(options, 12f, appCtx)
                        val wavy = WidgetArtworkRenderer.renderWavyProgressBitmap(
                            progressFraction = progress,
                            isPlaying = snapshot.isPlaying,
                            phaseIndex = phaseIndex,
                            widthPx = trackW,
                            heightPx = trackH,
                            density = density,
                            unknownDuration = unknownDuration && snapshot.isPlaying
                        )
                        views.setImageViewBitmap(R.id.widget_wavy_progress, wavy)
                    }

                    WidgetSizeTier.ART_FORWARD -> {
                        views.setViewVisibility(R.id.widget_btn_like, if (showHeart) View.VISIBLE else View.GONE)
                        WidgetExpressiveComponents.bindSecondaryToggle(
                            views = views,
                            iconViewId = R.id.widget_btn_like,
                            iconRes = if (snapshot.isLiked) R.drawable.ic_favorite_filled else R.drawable.ic_favorite_border,
                            isActive = snapshot.isLiked,
                            palette = palette,
                            clickIntent = buildServiceActionPendingIntent(
                                appCtx,
                                ShadePlaybackService.ACTION_WIDGET_TOGGLE_LIKE,
                                4000 + widgetId
                            )
                        )
                    }

                    WidgetSizeTier.STANDARD -> {
                        views.setImageViewBitmap(R.id.widget_squircle_art, squircleArt)
                        views.setViewVisibility(R.id.widget_device_chip, if (minW >= 210) View.VISIBLE else View.GONE)
                        views.setTextViewText(R.id.widget_device_label, snapshot.outputLabel)
                        views.setImageViewResource(
                            R.id.widget_device_icon,
                            if (snapshot.outputIsBluetooth) R.drawable.ic_device_bluetooth else R.drawable.ic_device_phone
                        )
                        val (trackW, trackH) = computeTrackPixelSize(options, 20f, appCtx)
                        val wavy = WidgetArtworkRenderer.renderWavyProgressBitmap(
                            progressFraction = progress,
                            isPlaying = snapshot.isPlaying,
                            phaseIndex = phaseIndex,
                            widthPx = trackW,
                            heightPx = trackH,
                            density = density,
                            unknownDuration = unknownDuration && snapshot.isPlaying
                        )
                        views.setImageViewBitmap(R.id.widget_wavy_progress, wavy)
                        WidgetExpressiveComponents.bindTimeLabels(
                            views = views,
                            elapsedViewId = R.id.widget_time_elapsed,
                            totalViewId = R.id.widget_time_total,
                            positionMs = snapshot.positionMs,
                            durationMs = snapshot.durationMs
                        )

                        // Secondary toggles (gracefully hide shuffle/repeat when narrow)
                        val showSecondary = minW >= 230
                        views.setViewVisibility(R.id.widget_btn_shuffle, if (showSecondary) View.VISIBLE else View.GONE)
                        views.setViewVisibility(R.id.widget_btn_repeat, if (showSecondary) View.VISIBLE else View.GONE)
                        views.setViewVisibility(R.id.widget_btn_like, if (showHeart) View.VISIBLE else View.GONE)

                        WidgetExpressiveComponents.bindSecondaryToggle(
                            views = views,
                            iconViewId = R.id.widget_btn_shuffle,
                            iconRes = R.drawable.ic_media_shuffle,
                            isActive = snapshot.shuffleEnabled,
                            palette = palette,
                            clickIntent = buildServiceActionPendingIntent(
                                appCtx,
                                ShadePlaybackService.ACTION_WIDGET_TOGGLE_SHUFFLE,
                                6000 + widgetId
                            )
                        )
                        WidgetExpressiveComponents.bindSecondaryToggle(
                            views = views,
                            iconViewId = R.id.widget_btn_like,
                            iconRes = if (snapshot.isLiked) R.drawable.ic_favorite_filled else R.drawable.ic_favorite_border,
                            isActive = snapshot.isLiked,
                            palette = palette,
                            clickIntent = buildServiceActionPendingIntent(
                                appCtx,
                                ShadePlaybackService.ACTION_WIDGET_TOGGLE_LIKE,
                                4000 + widgetId
                            )
                        )
                        WidgetExpressiveComponents.bindSecondaryToggle(
                            views = views,
                            iconViewId = R.id.widget_btn_repeat,
                            iconRes = if (repeatMode == RepeatMode.ONE) R.drawable.ic_media_repeat_one else R.drawable.ic_media_repeat,
                            isActive = repeatMode != RepeatMode.OFF,
                            palette = palette,
                            clickIntent = buildServiceActionPendingIntent(
                                appCtx,
                                ShadePlaybackService.ACTION_WIDGET_CYCLE_REPEAT,
                                7000 + widgetId
                            )
                        )
                    }

                    WidgetSizeTier.LYRICS_PEEK -> {
                        if (roundedThumb != null) views.setImageViewBitmap(R.id.widget_thumb, roundedThumb)
                        else views.setImageViewResource(R.id.widget_thumb, R.drawable.ic_app_play_badge)
                        views.setTextViewText(R.id.widget_lyric_prev, snapshot.lyricPrev)
                        views.setTextViewText(
                            R.id.widget_lyric_current,
                            snapshot.lyricCurrent.ifBlank {
                                if (snapshot.title == "Nothing playing") "Play a song to see live lyrics"
                                else "Lyrics appear here when synced"
                            }
                        )
                        views.setTextViewText(R.id.widget_lyric_next, snapshot.lyricNext)
                    }
                }

                runCatching {
                    manager.updateAppWidget(widgetId, views)
                }.onFailure { err ->
                    Log.w(TAG, "Failed to update widget $widgetId ($tier): ${err.message}")
                }
            }
        }

        renderAndPush(ids.compact, WidgetSizeTier.COMPACT)
        renderAndPush(ids.standard, WidgetSizeTier.STANDARD)
        renderAndPush(ids.miniChip, WidgetSizeTier.MINI_CHIP)
        renderAndPush(ids.artForward, WidgetSizeTier.ART_FORWARD)
        renderAndPush(ids.lyricsPeek, WidgetSizeTier.LYRICS_PEEK)
    }

    private fun computeTrackPixelSize(options: Bundle, heightDp: Float, context: Context): Pair<Int, Int> {
        val dm = context.resources.displayMetrics
        val density = dm.density.coerceIn(1f, 4f)
        val screenWidthDp = (dm.widthPixels / density).toInt()
        val optMinW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
        val optMaxW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0)
        val widgetWidthDp = maxOf(optMinW, optMaxW).takeIf { it >= 180 } ?: (screenWidthDp - 24).coerceAtLeast(280)
        val trackDp = (widgetWidthDp - 28).coerceIn(150, 480)
        val widthPx = (trackDp * density).toInt().coerceIn(300, 1200)
        val heightPx = (heightDp * density).toInt().coerceIn(24, 96)
        return widthPx to heightPx
    }

    private fun buildOpenAppPendingIntent(context: Context, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildServiceActionPendingIntent(
        context: Context,
        action: String,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, ShadePlaybackService::class.java).apply {
            this.action = action
            component = ComponentName(context, ShadePlaybackService::class.java)
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PendingIntent.getForegroundService(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        } else {
            PendingIntent.getService(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }

    private fun buildJumpQueuePendingIntent(
        context: Context,
        queueIndex: Int,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, ShadePlaybackService::class.java).apply {
            action = ShadePlaybackService.ACTION_WIDGET_JUMP_QUEUE
            component = ComponentName(context, ShadePlaybackService::class.java)
            putExtra(ShadePlaybackService.EXTRA_QUEUE_INDEX, queueIndex)
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PendingIntent.getForegroundService(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        } else {
            PendingIntent.getService(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }

    private fun buildQuickPickPendingIntent(
        context: Context,
        trackId: String,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, ShadePlaybackService::class.java).apply {
            action = ShadePlaybackService.ACTION_WIDGET_PLAY_QUICK_PICK
            component = ComponentName(context, ShadePlaybackService::class.java)
            putExtra(ShadePlaybackService.EXTRA_QUICK_PICK_ID, trackId)
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PendingIntent.getForegroundService(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        } else {
            PendingIntent.getService(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
