package com.example.widget

import android.app.PendingIntent
import android.graphics.Bitmap
import android.view.View
import android.widget.RemoteViews
import com.example.R
import com.example.media.MediaSurfaceTokens

/**
 * Reusable Material 3 Expressive RemoteViews component binders shared across all 7 JellyBeat
 * home-screen widgets (4x2 Medium Wide, 4x3 Large Expanded, 4x1 Slim Bar, 2x1 Mini Chip,
 * 3x3 Art-Forward, 4x4 Library Hub, and 4x2 Lyrics Peek).
 */
object WidgetExpressiveComponents {

    /**
     * Formats milliseconds into clean M:SS or H:MM:SS timestamps for widget seek bars.
     */
    fun formatWidgetTime(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return if (hours > 0L) {
            String.format("%d:%02d:%02d", hours, mins, secs)
        } else {
            String.format("%d:%02d", mins, secs)
        }
    }

    /**
     * Binds the scalloped Play/Pause button from the main player (10-lobe cookie outer shape
     * slowly rotating at [rotationDeg] while playing; inner Play/Pause icon stays stationary).
     */
    fun bindPlayPauseButton(
        views: RemoteViews,
        surfaceBgViewId: Int,
        iconViewId: Int,
        containerClickId: Int,
        palette: MediaSurfaceTokens.SurfacePalette,
        isPlaying: Boolean,
        clickIntent: PendingIntent,
        sizePx: Int = 104,
        rotationDeg: Float = 0f
    ) {
        val surfaceBmp = WidgetArtworkRenderer.renderPlayPauseSurface(
            palette = palette,
            isPlaying = isPlaying,
            sizePx = sizePx,
            rotationDeg = rotationDeg
        )
        views.setImageViewBitmap(surfaceBgViewId, surfaceBmp)
        views.setImageViewResource(
            iconViewId,
            if (isPlaying) R.drawable.ic_media_pause else R.drawable.ic_media_play
        )
        views.setInt(iconViewId, "setColorFilter", palette.onTonalContainer)
        views.setOnClickPendingIntent(containerClickId, clickIntent)
    }

    /**
     * Binds elapsed / total time labels under the wavy seek bar.
     */
    fun bindTimeLabels(
        views: RemoteViews,
        elapsedViewId: Int,
        totalViewId: Int,
        positionMs: Long,
        durationMs: Long
    ) {
        views.setTextViewText(elapsedViewId, formatWidgetTime(positionMs))
        views.setTextViewText(
            totalViewId,
            if (durationMs > 0L) formatWidgetTime(durationMs) else "--:--"
        )
    }

    /**
     * Binds a secondary toggle icon (Shuffle, Like, Repeat) with subtle active accent tinting.
     */
    fun bindSecondaryToggle(
        views: RemoteViews,
        iconViewId: Int,
        iconRes: Int,
        isActive: Boolean,
        palette: MediaSurfaceTokens.SurfacePalette,
        clickIntent: PendingIntent
    ) {
        views.setImageViewResource(iconViewId, iconRes)
        views.setInt(
            iconViewId,
            "setColorFilter",
            if (isActive) palette.accentTint else 0xB8FFFFFF.toInt()
        )
        views.setOnClickPendingIntent(iconViewId, clickIntent)
    }

    /**
     * Binds a spacious queue row inside the 4x3 Large Expanded widget's nested `surfaceContainer`.
     * Shows a 42dp rounded thumbnail, single-line ellipsized title, artist below, and a subtle
     * "Next" accent pill on slot 0.
     */
    fun bindQueueRow(
        views: RemoteViews,
        rowContainerId: Int,
        thumbViewId: Int,
        titleViewId: Int,
        artistViewId: Int,
        nextBadgeViewId: Int?,
        title: String?,
        artist: String?,
        thumbBitmap: Bitmap?,
        palette: MediaSurfaceTokens.SurfacePalette,
        clickIntent: PendingIntent?
    ) {
        if (title.isNullOrBlank() || clickIntent == null) {
            views.setViewVisibility(rowContainerId, View.GONE)
            return
        }
        views.setViewVisibility(rowContainerId, View.VISIBLE)
        views.setTextViewText(titleViewId, title)
        views.setTextViewText(artistViewId, artist.orEmpty().ifBlank { "JellyBeat" })
        if (thumbBitmap != null) {
            views.setImageViewBitmap(thumbViewId, thumbBitmap)
        } else {
            views.setImageViewResource(thumbViewId, R.drawable.ic_app_play_badge)
        }
        if (nextBadgeViewId != null) {
            views.setViewVisibility(nextBadgeViewId, View.VISIBLE)
            views.setTextColor(nextBadgeViewId, palette.onTonalContainer)
        }
        views.setOnClickPendingIntent(rowContainerId, clickIntent)
    }

    /**
     * Binds a Quick Pick cover tile inside the 4x4 Library Hub widget's nested `surfaceContainer`.
     */
    fun bindQuickPickTile(
        views: RemoteViews,
        tileContainerId: Int,
        coverViewId: Int,
        labelViewId: Int,
        title: String?,
        coverBitmap: Bitmap?,
        clickIntent: PendingIntent?
    ) {
        if (title.isNullOrBlank() || clickIntent == null) {
            views.setViewVisibility(tileContainerId, View.GONE)
            return
        }
        views.setViewVisibility(tileContainerId, View.VISIBLE)
        views.setTextViewText(labelViewId, title)
        if (coverBitmap != null) {
            views.setImageViewBitmap(coverViewId, coverBitmap)
        } else {
            views.setImageViewResource(coverViewId, R.drawable.ic_app_play_badge)
        }
        views.setOnClickPendingIntent(tileContainerId, clickIntent)
    }
}
