package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import com.example.ui.theme.SquircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.repository.ArtistStat
import com.example.data.repository.ListeningStatsSummary
import com.example.data.repository.ListeningStatsWindow
import com.example.data.repository.TrackStat
import com.example.model.Track
import com.example.ui.components.LocalLargeScreenForestPalette
import com.example.ui.components.ShadeArtwork
import com.example.ui.theme.LocalShadeTokens
import java.util.Locale

private enum class StatsTimeRange(val id: String, val label: String) {
    TODAY("today", "Today"),
    DAYS_7("7d", "7D"),
    DAYS_30("30d", "30D"),
    ALL_TIME("all", "All Time")
}

@Composable
fun StatsScreen(
    stats: ListeningStatsSummary,
    onBack: () -> Unit,
    onPlayTrack: (Track) -> Unit,
    onStartListening: () -> Unit = onBack
) {
    BackHandler(onBack = onBack)
    val tokens = LocalShadeTokens.current
    val forestPalette = LocalLargeScreenForestPalette.current

    var selectedRange by rememberSaveable { mutableStateOf(StatsTimeRange.TODAY) }
    var selectedHour by rememberSaveable(selectedRange) { mutableStateOf<Int?>(null) }
    var isSamplePreview by rememberSaveable { mutableStateOf(false) }

    val cardFill = forestPalette?.glassSurfaceElevated
        ?: if (tokens.isDark) Color.White.copy(alpha = 0.055f) else tokens.bgRaised.copy(alpha = 0.90f)
    val innerFill = forestPalette?.glassSurface
        ?: if (tokens.isDark) Color.Black.copy(alpha = 0.24f) else tokens.bgOverlay.copy(alpha = 0.85f)
    val cardBorder = forestPalette?.glassBorder
        ?: if (tokens.isDark) Color.White.copy(alpha = 0.10f) else tokens.hairlineDefault
    val dividerColor = forestPalette?.glassBorder
        ?: if (tokens.isDark) Color.White.copy(alpha = 0.075f) else tokens.hairlineDefault
    val accentColor = forestPalette?.sageAccent ?: tokens.accent
    val onAccentText = forestPalette?.titleText
        ?: if (tokens.accent.luminance() > 0.36f) Color(0xFF0A1E15) else Color.White

    val activeWindow: ListeningStatsWindow = remember(stats, selectedRange, isSamplePreview) {
        if (isSamplePreview) {
            buildSampleStatsWindow(selectedRange)
        } else {
            when (selectedRange) {
                StatsTimeRange.TODAY -> stats.today
                StatsTimeRange.DAYS_7 -> stats.last7Days
                StatsTimeRange.DAYS_30 -> stats.last30Days
                StatsTimeRange.ALL_TIME -> if (stats.allTime.totalPlays > 0 || stats.totalPlays == 0) {
                    stats.allTime
                } else {
                    ListeningStatsWindow(
                        totalPlays = stats.totalPlays,
                        totalMinutes = stats.totalMinutes,
                        uniqueArtists = stats.uniqueArtists,
                        topTracks = stats.topTracks,
                        topArtists = stats.topArtists,
                        hourlyActivity = stats.hourlyActivity,
                        hourlyMinutes = stats.hourlyMinutes
                    )
                }
            }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 860.dp)
        ) {
            // Top Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onBack)
                        .testTag("stats_back_button"),
                    shape = CircleShape,
                    color = cardFill,
                    border = BorderStroke(1.dp, cardBorder)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronLeft,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = tokens.fgPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Listening Stats",
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontFamily = if (forestPalette != null) FontFamily.Serif else MaterialTheme.typography.headlineSmall.fontFamily,
                            fontWeight = if (forestPalette != null) FontWeight.Normal else FontWeight.Bold,
                            fontSize = if (forestPalette != null) 24.sp else MaterialTheme.typography.headlineSmall.fontSize
                        ),
                        color = forestPalette?.titleText ?: tokens.fgPrimary
                    )
                    Text(
                        text = "Stored 100% locally on your device",
                        style = MaterialTheme.typography.bodySmall,
                        color = forestPalette?.secondaryText ?: tokens.fgTertiary
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = dividerColor)

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 18.dp,
                    end = 18.dp,
                    top = 14.dp,
                    bottom = if (forestPalette != null) 28.dp else 128.dp
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. Time Range Segmented Selector (Today / 7D / 30D / All Time)
                item(key = "stats_time_range") {
                    Surface(
                        shape = SquircleShape(16.dp),
                        color = innerFill,
                        border = BorderStroke(1.dp, cardBorder),
                        shadowElevation = if (tokens.isDark) 0.dp else 1.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatsTimeRange.entries.forEach { range ->
                                val selected = selectedRange == range
                                val segShape = SquircleShape(12.dp)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(segShape)
                                        .background(
                                            if (selected) {
                                                forestPalette?.sageAccentSoft ?: accentColor
                                            } else {
                                                Color.Transparent
                                            },
                                            segShape
                                        )
                                        .then(
                                            if (selected && forestPalette != null) {
                                                Modifier.border(1.dp, forestPalette.glassBorderActive, segShape)
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .clickable {
                                            selectedRange = range
                                            selectedHour = null
                                        }
                                        .padding(vertical = 10.dp)
                                        .testTag("stats_range_${range.id}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = range.label,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (selected) onAccentText else (forestPalette?.secondaryText ?: tokens.fgSecondary)
                                    )
                                }
                            }
                        }
                    }
                }

                // Sample preview notice banner (when user taps "Preview Sample Data")
                if (isSamplePreview) {
                    item(key = "stats_sample_banner") {
                        Surface(
                            shape = SquircleShape(16.dp),
                            color = tokens.accent.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.30f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Previewing sample listening insights",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = FontWeight.Medium
                                    ),
                                    color = tokens.accent,
                                    modifier = Modifier.weight(1f)
                                )
                                Surface(
                                    modifier = Modifier
                                        .clip(SquircleShape(8.dp))
                                        .clickable {
                                            isSamplePreview = false
                                            selectedHour = null
                                        },
                                    shape = SquircleShape(8.dp),
                                    color = tokens.accent,
                                    border = null
                                ) {
                                    Text(
                                        text = "Exit Preview",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = onAccentText,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // 2. 3 KPI Cards Row (PLAYS, MINUTES, ARTISTS)
                item(key = "stats_kpi_row") {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        StatKpiCard(
                            label = "PLAYS",
                            value = activeWindow.totalPlays.toString(),
                            unitLabel = "tracks",
                            icon = {
                                OutlinedPlayTriangleIcon(
                                    tint = tokens.fgTertiary,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                        StatKpiCard(
                            label = "MINUTES",
                            value = activeWindow.totalMinutes.toString(),
                            unitLabel = "listened",
                            icon = {
                                Icon(
                                    imageVector = Icons.Outlined.Schedule,
                                    contentDescription = null,
                                    tint = tokens.fgTertiary,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                        StatKpiCard(
                            label = "ARTISTS",
                            value = activeWindow.uniqueArtists.toString(),
                            unitLabel = "unique",
                            icon = {
                                Icon(
                                    imageVector = Icons.Outlined.Groups,
                                    contentDescription = null,
                                    tint = tokens.fgTertiary,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // 3. 24-Hour Listening Activity Card
                item(key = "stats_hourly_card") {
                    val hasActivity = activeWindow.totalPlays > 0 &&
                        activeWindow.hourlyActivity.any { it > 0 }
                    val peakHourIdx = remember(activeWindow.hourlyActivity) {
                        activeWindow.hourlyActivity.indices.maxByOrNull {
                            activeWindow.hourlyActivity[it]
                        } ?: 0
                    }

                    Surface(
                        shape = SquircleShape(24.dp),
                        color = cardFill,
                        border = BorderStroke(1.dp, cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Listening Hours (24h)",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = tokens.fgPrimary
                                )

                                Surface(
                                    shape = CircleShape,
                                    color = if (hasActivity) {
                                        tokens.accent.copy(alpha = 0.12f)
                                    } else {
                                        innerFill
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (hasActivity) tokens.accent.copy(alpha = 0.25f) else cardBorder
                                    )
                                ) {
                                    Text(
                                        text = if (hasActivity) {
                                            String.format(Locale.US, "Peak %02d:00", peakHourIdx)
                                        } else {
                                            "No activity yet"
                                        },
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Medium
                                        ),
                                        color = if (hasActivity) tokens.accent else tokens.fgTertiary,
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                                    )
                                }
                            }

                            Spacer(Modifier.height(18.dp))

                            val maxHour = (activeWindow.hourlyActivity.maxOrNull() ?: 1).coerceAtLeast(1)
                            val stubColor = if (tokens.isDark) {
                                Color.White.copy(alpha = 0.085f)
                            } else {
                                tokens.hairlineDefault
                            }
                            val selectedStubColor = if (tokens.isDark) {
                                Color.White.copy(alpha = 0.22f)
                            } else {
                                tokens.hairlineStrong
                            }
                            val midGuideColor = if (tokens.isDark) {
                                Color.White.copy(alpha = 0.08f)
                            } else {
                                tokens.hairlineDefault
                            }

                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(104.dp)
                                    .pointerInput(Unit) {
                                        detectTapGestures { offset ->
                                            val idx = ((offset.x / size.width.coerceAtLeast(1).toFloat()) * 24f)
                                                .toInt()
                                                .coerceIn(0, 23)
                                            selectedHour = if (selectedHour == idx) null else idx
                                        }
                                    }
                            ) {
                                val count = 24
                                val gap = 3.5.dp.toPx()
                                val barW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2f)
                                val midY = size.height * 0.45f

                                // Horizontal dashed reference line
                                drawLine(
                                    color = midGuideColor,
                                    start = Offset(0f, midY),
                                    end = Offset(size.width, midY),
                                    strokeWidth = 1.dp.toPx(),
                                    pathEffect = PathEffect.dashPathEffect(
                                        floatArrayOf(4.dp.toPx(), 4.dp.toPx()),
                                        0f
                                    )
                                )

                                for (h in 0 until count) {
                                    val v = activeWindow.hourlyActivity.getOrElse(h) { 0 }
                                    val isInspected = selectedHour == h
                                    val hasAnySelection = selectedHour != null
                                    val stubH = 7.dp.toPx()
                                    val barH = if (v == 0) {
                                        stubH
                                    } else {
                                        val ratio = (v.toFloat() / maxHour.toFloat()).coerceIn(0.14f, 1f)
                                        (size.height * ratio).coerceAtLeast(stubH * 1.4f)
                                    }

                                    val barColor = when {
                                        v == 0 && isInspected -> selectedStubColor
                                        v == 0 -> stubColor
                                        isInspected -> tokens.accent
                                        hasAnySelection -> tokens.accent.copy(alpha = 0.42f)
                                        else -> tokens.accent
                                    }

                                    drawRoundRect(
                                        color = barColor,
                                        topLeft = Offset(h * (barW + gap), size.height - barH),
                                        size = Size(barW, barH),
                                        cornerRadius = CornerRadius(3.5.dp.toPx(), 3.5.dp.toPx())
                                    )
                                }
                            }

                            Spacer(Modifier.height(8.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                listOf("00:00", "06:00", "12:00", "18:00", "23:00").forEach { label ->
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.fgTertiary
                                    )
                                }
                            }

                            Spacer(Modifier.height(14.dp))

                            // Bottom hour-inspection readout pill bar
                            val inspected = selectedHour
                            val leftInspectText = if (inspected != null) {
                                String.format(Locale.US, "%02d:00 – %02d:59", inspected, inspected)
                            } else {
                                "Tap any bar to inspect hour"
                            }
                            val inspectPlays = if (inspected != null) {
                                activeWindow.hourlyActivity.getOrElse(inspected) { 0 }
                            } else {
                                activeWindow.totalPlays
                            }
                            val inspectMinutes = if (inspected != null) {
                                activeWindow.hourlyMinutes.getOrElse(inspected) { 0 }
                            } else {
                                activeWindow.totalMinutes
                            }
                            val rightInspectText = "$inspectPlays play${if (inspectPlays == 1) "" else "s"} · $inspectMinutes min"

                            Surface(
                                shape = SquircleShape(12.dp),
                                color = innerFill,
                                border = BorderStroke(1.dp, cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 11.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = leftInspectText,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontWeight = if (inspected != null) {
                                                FontWeight.SemiBold
                                            } else {
                                                FontWeight.Normal
                                            }
                                        ),
                                        color = if (inspected != null) tokens.fgPrimary else tokens.fgTertiary
                                    )
                                    Text(
                                        text = rightInspectText,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontWeight = if (inspectPlays > 0) {
                                                FontWeight.SemiBold
                                            } else {
                                                FontWeight.Normal
                                            }
                                        ),
                                        color = if (inspectPlays > 0 && inspected != null) {
                                            tokens.accent
                                        } else {
                                            tokens.fgTertiary
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // 4. Empty State Card OR Top Artists & Most Played Tracks
                if (activeWindow.totalPlays == 0) {
                    item(key = "stats_empty_insights") {
                        Surface(
                            shape = SquircleShape(24.dp),
                            color = cardFill,
                            border = BorderStroke(1.dp, cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 26.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (tokens.isDark) {
                                                Color.White.copy(alpha = 0.045f)
                                            } else {
                                                tokens.bgOverlay
                                            }
                                        )
                                        .border(1.dp, cardBorder, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.GraphicEq,
                                        contentDescription = null,
                                        tint = tokens.accent,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }

                                Spacer(Modifier.height(16.dp))

                                Text(
                                    text = "No listening insights yet",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = tokens.fgPrimary,
                                    textAlign = TextAlign.Center
                                )

                                Spacer(Modifier.height(6.dp))

                                Text(
                                    text = "Start playing songs or local tracks to build\nyour private listening insights.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = tokens.fgTertiary,
                                    textAlign = TextAlign.Center
                                )

                                Spacer(Modifier.height(22.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(SquircleShape(14.dp))
                                            .clickable {
                                                isSamplePreview = true
                                                selectedHour = null
                                            }
                                            .testTag("stats_preview_sample_button"),
                                        shape = SquircleShape(14.dp),
                                        color = tokens.accent
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(
                                                horizontal = 12.dp,
                                                vertical = 13.dp
                                            ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "Preview Sample Data",
                                                style = MaterialTheme.typography.labelLarge.copy(
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                color = onAccentText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(SquircleShape(14.dp))
                                            .clickable(onClick = onStartListening)
                                            .testTag("stats_start_listening_button"),
                                        shape = SquircleShape(14.dp),
                                        color = if (tokens.isDark) {
                                            Color.White.copy(alpha = 0.045f)
                                        } else {
                                            tokens.bgOverlay
                                        },
                                        border = BorderStroke(1.dp, cardBorder)
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(
                                                horizontal = 12.dp,
                                                vertical = 13.dp
                                            ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "Start Listening",
                                                style = MaterialTheme.typography.labelLarge.copy(
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                color = tokens.fgPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    if (activeWindow.topArtists.isNotEmpty()) {
                        item(key = "stats_top_artists") {
                            Surface(
                                shape = SquircleShape(24.dp),
                                color = cardFill,
                                border = BorderStroke(1.dp, cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = "Top Artists",
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = tokens.fgPrimary
                                    )
                                    val maxPlays = activeWindow.topArtists.first().playCount.coerceAtLeast(1)
                                    activeWindow.topArtists.forEach { artist ->
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = artist.artist,
                                                    style = MaterialTheme.typography.titleSmall.copy(
                                                        fontWeight = FontWeight.SemiBold
                                                    ),
                                                    color = tokens.fgPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Spacer(Modifier.width(8.dp))
                                                Text(
                                                    text = "${artist.playCount} plays · ${artist.totalMinutes} min",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = tokens.fgTertiary
                                                )
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(6.dp)
                                                    .background(innerFill, SquircleShape(3.dp))
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth(
                                                            (artist.playCount.toFloat() / maxPlays.toFloat())
                                                                .coerceIn(0.06f, 1f)
                                                        )
                                                        .height(6.dp)
                                                        .background(tokens.accent, SquircleShape(3.dp))
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (activeWindow.topTracks.isNotEmpty()) {
                        item(key = "stats_top_tracks_header") {
                            Text(
                                text = "Most Played Tracks",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                                color = tokens.fgPrimary,
                                modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                            )
                        }
                        itemsIndexed(
                            items = activeWindow.topTracks,
                            key = { idx, item -> "${item.track.id}_$idx" }
                        ) { idx, item ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(SquircleShape(18.dp))
                                    .clickable(enabled = !isSamplePreview) { onPlayTrack(item.track) },
                                shape = SquircleShape(18.dp),
                                color = cardFill,
                                border = BorderStroke(1.dp, cardBorder)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = String.format(Locale.US, "%02d", idx + 1),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = tokens.accent
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    ShadeArtwork(
                                        url = item.track.artworkUrl,
                                        title = item.track.title,
                                        size = 44.dp,
                                        cornerRadius = 10.dp,
                                        source = item.track.source
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.track.title,
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = tokens.fgPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = item.track.artist,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = tokens.fgTertiary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Surface(
                                        shape = SquircleShape(8.dp),
                                        color = tokens.accent.copy(alpha = 0.12f),
                                        border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.24f))
                                    ) {
                                        Text(
                                            text = "${item.playCount}x",
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = tokens.accent,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatKpiCard(
    label: String,
    value: String,
    unitLabel: String,
    icon: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    val cardFill = if (tokens.isDark) Color.White.copy(alpha = 0.055f) else tokens.bgRaised.copy(alpha = 0.90f)
    val cardBorder = if (tokens.isDark) Color.White.copy(alpha = 0.10f) else tokens.hairlineDefault

    Surface(
        modifier = modifier,
        shape = SquircleShape(20.dp),
        color = cardFill,
        border = BorderStroke(1.dp, cardBorder)
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.85.sp
                    ),
                    color = tokens.fgTertiary
                )
                icon()
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.ExtraBold
                ),
                color = tokens.fgPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = unitLabel,
                style = MaterialTheme.typography.bodySmall,
                color = tokens.fgTertiary
            )
        }
    }
}

@Composable
private fun OutlinedPlayTriangleIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val p = Path().apply {
            moveTo(w * 0.24f, h * 0.16f)
            lineTo(w * 0.84f, h * 0.50f)
            lineTo(w * 0.24f, h * 0.84f)
            close()
        }
        drawPath(
            path = p,
            color = tint,
            style = Stroke(
                width = 1.4.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}

private fun buildSampleStatsWindow(range: StatsTimeRange): ListeningStatsWindow {
    val mul = when (range) {
        StatsTimeRange.TODAY -> 1
        StatsTimeRange.DAYS_7 -> 5
        StatsTimeRange.DAYS_30 -> 16
        StatsTimeRange.ALL_TIME -> 34
    }
    val baseHours = listOf(
        0, 0, 0, 0, 0, 0,
        1, 2, 3, 2, 1, 2,
        3, 2, 1, 2, 3, 4,
        6, 8, 9, 11, 7, 3
    )
    val scaledHours = baseHours.map { (it * mul + 2) / 3 }
    val scaledMinutes = scaledHours.map { it * 4 }
    val totalPlays = scaledHours.sum().coerceAtLeast(12)
    val totalMinutes = scaledMinutes.sum().coerceAtLeast(42)
    val uniqueArtists = (6 + mul / 2).coerceAtMost(48)

    val sampleArtists = listOf(
        ArtistStat("Arijit Singh", (9 * mul).coerceAtLeast(6), (34 * mul).coerceAtLeast(22)),
        ArtistStat("The Weeknd", (7 * mul).coerceAtLeast(4), (26 * mul).coerceAtLeast(15)),
        ArtistStat("Pritam", (5 * mul).coerceAtLeast(3), (19 * mul).coerceAtLeast(11)),
        ArtistStat("Shreya Ghoshal", (4 * mul).coerceAtLeast(2), (15 * mul).coerceAtLeast(8))
    )
    val sampleTracks = listOf(
        TrackStat(
            track = Track(
                id = "sample_1",
                title = "Blinding Lights",
                artist = "The Weeknd"
            ),
            playCount = (5 * mul).coerceAtLeast(4)
        ),
        TrackStat(
            track = Track(
                id = "sample_2",
                title = "Kesariya",
                artist = "Pritam · Arijit Singh"
            ),
            playCount = (4 * mul).coerceAtLeast(3)
        ),
        TrackStat(
            track = Track(
                id = "sample_3",
                title = "Tum Hi Ho",
                artist = "Arijit Singh"
            ),
            playCount = (3 * mul).coerceAtLeast(2)
        )
    )

    return ListeningStatsWindow(
        totalPlays = totalPlays,
        totalMinutes = totalMinutes,
        uniqueArtists = uniqueArtists,
        topTracks = sampleTracks,
        topArtists = sampleArtists,
        hourlyActivity = scaledHours,
        hourlyMinutes = scaledMinutes
    )
}
