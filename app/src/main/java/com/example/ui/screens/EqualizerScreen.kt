package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import com.example.ui.theme.SquircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.UserSettings
import com.example.model.EqPreset
import com.example.ui.components.LiquidGlassHorizontalSlider
import com.example.ui.components.LiquidGlassToggle
import com.example.ui.components.LiquidGlassVerticalEqSlider
import com.example.ui.components.LocalLargeScreenForestPalette
import com.example.ui.theme.LocalShadeTokens
import java.util.Locale
import kotlin.math.abs

private val DEFAULT_EQ_BAND_LABELS = listOf("60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz")

@Composable
fun EqualizerScreen(
    settings: UserSettings,
    bandLabels: List<String>,
    onBack: () -> Unit,
    onToggleEq: (Boolean) -> Unit,
    onSelectPreset: (EqPreset) -> Unit,
    onUpdateBand: (Int, Int) -> Unit,
    onUpdateBassBoost: (Int) -> Unit,
    @Suppress("UNUSED_PARAMETER")
    onUpdateSpeed: (Float) -> Unit = {}
) {
    BackHandler(onBack = onBack)
    val tokens = LocalShadeTokens.current
    val forestPalette = LocalLargeScreenForestPalette.current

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

    val formattedBands = remember(bandLabels) {
        (0 until 5).map { idx ->
            val raw = bandLabels.getOrNull(idx)?.takeIf { it.isNotBlank() }
            if (raw != null) formatEqFrequencyLabel(raw) else DEFAULT_EQ_BAND_LABELS[idx]
        }
    }

    val bandGains = remember(settings.eqBandGainsMb) {
        if (settings.eqBandGainsMb.size >= 5) {
            settings.eqBandGainsMb.take(5)
        } else {
            settings.eqBandGainsMb + List(5 - settings.eqBandGainsMb.size) { 0 }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp)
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
                        .testTag("eq_back_button"),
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
                        text = "Equalizer",
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontFamily = if (forestPalette != null) FontFamily.Serif else MaterialTheme.typography.headlineSmall.fontFamily,
                            fontWeight = if (forestPalette != null) FontWeight.Normal else FontWeight.Bold,
                            fontSize = if (forestPalette != null) 24.sp else MaterialTheme.typography.headlineSmall.fontSize
                        ),
                        color = forestPalette?.titleText ?: tokens.fgPrimary
                    )
                    Text(
                        text = if (settings.eqEnabled) {
                            "Hardware DSP · ${settings.eqPreset.label}"
                        } else {
                            "Hardware DSP · 5-band audio engine"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = forestPalette?.secondaryText ?: tokens.fgTertiary
                    )
                }
                LiquidGlassToggle(
                    checked = settings.eqEnabled,
                    onCheckedChange = onToggleEq,
                    checkedTrackColor = accentColor,
                    modifier = Modifier.testTag("eq_master_switch")
                )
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
                // 1. Preset Pills Row
                item(key = "eq_presets") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(EqPreset.entries, key = { it.id }) { preset ->
                            val selected = settings.eqPreset == preset
                            Surface(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { onSelectPreset(preset) }
                                    .testTag("eq_preset_${preset.id}"),
                                shape = CircleShape,
                                color = if (selected) {
                                    forestPalette?.sageAccentSoft ?: tokens.accent
                                } else {
                                    cardFill
                                },
                                border = if (selected) {
                                    if (forestPalette != null) BorderStroke(1.dp, forestPalette.glassBorderActive) else null
                                } else {
                                    BorderStroke(1.dp, cardBorder)
                                }
                            ) {
                                Text(
                                    text = preset.label,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold
                                    ),
                                    color = if (selected) onAccentText else (forestPalette?.secondaryText ?: tokens.fgPrimary.copy(alpha = 0.88f)),
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }

                // 2. Frequency Response Card
                item(key = "eq_frequency_response") {
                    Surface(
                        shape = SquircleShape(24.dp),
                        color = cardFill,
                        border = BorderStroke(1.dp, cardBorder),
                        shadowElevation = if (tokens.isDark) 0.dp else 1.5.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    EqHeaderIconBadge {
                                        Icon(
                                            imageVector = Icons.Rounded.GraphicEq,
                                            contentDescription = null,
                                            tint = tokens.accent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Text(
                                        text = "Frequency Response",
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = tokens.fgPrimary
                                    )
                                }

                                Surface(
                                    shape = CircleShape,
                                    color = if (settings.eqEnabled) {
                                        tokens.accent.copy(alpha = 0.14f)
                                    } else {
                                        innerFill
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (settings.eqEnabled) {
                                            tokens.accent.copy(alpha = 0.26f)
                                        } else {
                                            cardBorder
                                        }
                                    )
                                ) {
                                    Text(
                                        text = if (settings.eqEnabled) "ACTIVE" else "BYPASSED",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.6.sp
                                        ),
                                        color = if (settings.eqEnabled) tokens.accent else tokens.fgTertiary,
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                                    )
                                }
                            }

                            Spacer(Modifier.height(16.dp))

                            // Chart with +12 / 0 / -12 Y-axis and aligned 5-band X-axis
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(106.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier
                                        .width(28.dp)
                                        .fillMaxHeight()
                                        .padding(vertical = 8.dp),
                                    verticalArrangement = Arrangement.SpaceBetween,
                                    horizontalAlignment = Alignment.End
                                ) {
                                    Text(
                                        text = "+12",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = tokens.fgTertiary
                                    )
                                    Text(
                                        text = "0",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = tokens.fgTertiary
                                    )
                                    Text(
                                        text = "-12",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = tokens.fgTertiary
                                    )
                                }

                                Spacer(Modifier.width(8.dp))

                                val gridSolidColor = if (tokens.isDark) {
                                    Color.White.copy(alpha = 0.07f)
                                } else {
                                    tokens.hairlineDefault
                                }
                                val gridDashedColor = if (tokens.isDark) {
                                    Color.White.copy(alpha = 0.13f)
                                } else {
                                    tokens.hairlineStrong
                                }
                                val lineColor = if (settings.eqEnabled) tokens.accent else tokens.fgTertiary
                                val dotHaloColor = if (tokens.isDark) Color(0xFF141816) else tokens.bgRaised

                                Canvas(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                ) {
                                    val w = size.width
                                    val h = size.height
                                    val topY = 14.dp.toPx()
                                    val botY = (h - 14.dp.toPx()).coerceAtLeast(topY + 1f)
                                    val midY = (topY + botY) * 0.5f
                                    val halfSpan = (botY - topY) * 0.5f

                                    // Top (+12 dB) & bottom (-12 dB) solid reference lines
                                    drawLine(
                                        color = gridSolidColor,
                                        start = Offset(0f, topY),
                                        end = Offset(w, topY),
                                        strokeWidth = 1.dp.toPx()
                                    )
                                    drawLine(
                                        color = gridSolidColor,
                                        start = Offset(0f, botY),
                                        end = Offset(w, botY),
                                        strokeWidth = 1.dp.toPx()
                                    )
                                    // Center (0 dB) dashed reference line
                                    drawLine(
                                        color = gridDashedColor,
                                        start = Offset(0f, midY),
                                        end = Offset(w, midY),
                                        strokeWidth = 1.dp.toPx(),
                                        pathEffect = PathEffect.dashPathEffect(
                                            floatArrayOf(4.dp.toPx(), 4.dp.toPx()),
                                            0f
                                        )
                                    )

                                    if (bandGains.size >= 2) {
                                        val count = bandGains.size
                                        val points = bandGains.mapIndexed { idx, mb ->
                                            val x = w * (idx + 0.5f) / count.toFloat()
                                            val norm = (mb.toFloat() / 1200f).coerceIn(-1f, 1f)
                                            val y = midY - norm * halfSpan
                                            Offset(x, y)
                                        }

                                        val curvePath = Path().apply {
                                            moveTo(points.first().x, points.first().y)
                                            for (i in 0 until points.lastIndex) {
                                                val p0 = points[i]
                                                val p1 = points[i + 1]
                                                val midX = (p0.x + p1.x) * 0.5f
                                                cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                                            }
                                        }

                                        val hasBoostOrCut = bandGains.any { abs(it) > 20 }
                                        if (hasBoostOrCut) {
                                            val fillPath = Path().apply {
                                                addPath(curvePath)
                                                lineTo(points.last().x, botY)
                                                lineTo(points.first().x, botY)
                                                close()
                                            }
                                            drawPath(
                                                path = fillPath,
                                                brush = Brush.verticalGradient(
                                                    colors = listOf(
                                                        lineColor.copy(
                                                            alpha = if (settings.eqEnabled) 0.22f else 0.08f
                                                        ),
                                                        Color.Transparent
                                                    ),
                                                    startY = topY,
                                                    endY = botY
                                                )
                                            )
                                        }

                                        drawPath(
                                            path = curvePath,
                                            color = lineColor,
                                            style = Stroke(
                                                width = 2.4.dp.toPx(),
                                                cap = StrokeCap.Round,
                                                join = StrokeJoin.Round
                                            )
                                        )

                                        points.forEach { pt ->
                                            drawCircle(
                                                color = dotHaloColor,
                                                radius = 5.5.dp.toPx(),
                                                center = pt
                                            )
                                            drawCircle(
                                                color = lineColor,
                                                radius = 3.8.dp.toPx(),
                                                center = pt
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(4.dp))

                            // X-axis frequency labels aligned under the 5 points
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 36.dp)
                            ) {
                                formattedBands.forEach { freq ->
                                    Text(
                                        text = freq,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                        color = tokens.fgTertiary,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. 5-Band Graphic EQ Card (Vertical faders with Toggle-Style Liquid Glass thumbs)
                item(key = "eq_5_band_faders") {
                    Surface(
                        shape = SquircleShape(24.dp),
                        color = cardFill,
                        border = BorderStroke(1.dp, cardBorder),
                        shadowElevation = if (tokens.isDark) 0.dp else 1.5.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    EqHeaderIconBadge {
                                        VerticalFadersIcon(
                                            tint = tokens.accent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Text(
                                        text = "5-Band Graphic EQ",
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = tokens.fgPrimary
                                    )
                                }

                                Surface(
                                    modifier = Modifier
                                        .clip(SquircleShape(10.dp))
                                        .clickable { onSelectPreset(EqPreset.FLAT) }
                                        .testTag("eq_reset_bands_button"),
                                    shape = SquircleShape(10.dp),
                                    color = if (tokens.isDark) {
                                        Color.White.copy(alpha = 0.045f)
                                    } else {
                                        tokens.bgOverlay
                                    },
                                    border = BorderStroke(1.dp, cardBorder)
                                ) {
                                    Text(
                                        text = "Reset",
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = tokens.fgSecondary,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                    )
                                }
                            }

                            Spacer(Modifier.height(18.dp))

                            // 5 side-by-side vertical fader columns
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                bandGains.forEachIndexed { index, gainMb ->
                                    val db = gainMb / 100f
                                    val dbText = if (abs(db) < 0.05f) {
                                        "0.0"
                                    } else {
                                        String.format(Locale.US, "%+.1f", db)
                                    }
                                    val nonZero = abs(gainMb) >= 50

                                    Column(
                                        modifier = Modifier.weight(1f),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        // Top dB readout pill
                                        Surface(
                                            shape = SquircleShape(7.dp),
                                            color = if (nonZero && settings.eqEnabled) {
                                                tokens.accent.copy(alpha = 0.14f)
                                            } else {
                                                innerFill
                                            },
                                            border = BorderStroke(
                                                1.dp,
                                                if (nonZero && settings.eqEnabled) {
                                                    tokens.accent.copy(alpha = 0.28f)
                                                } else {
                                                    cardBorder.copy(alpha = 0.5f)
                                                }
                                            )
                                        ) {
                                            Text(
                                                text = dbText,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontWeight = FontWeight.SemiBold
                                                ),
                                                color = when {
                                                    !settings.eqEnabled -> tokens.fgTertiary
                                                    nonZero -> tokens.accent
                                                    else -> tokens.fgSecondary
                                                },
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }

                                        Spacer(Modifier.height(6.dp))

                                        // Vertical fader with Liquid Glass Toggle-Style Button thumb
                                        LiquidGlassVerticalEqSlider(
                                            valueMb = gainMb,
                                            onValueChange = { nextMb -> onUpdateBand(index, nextMb) },
                                            onDoubleTapReset = { onUpdateBand(index, 0) },
                                            enabled = settings.eqEnabled,
                                            activeTrackColor = tokens.accent,
                                            modifier = Modifier
                                                .height(178.dp)
                                                .testTag("eq_band_slider_$index")
                                        )

                                        Spacer(Modifier.height(6.dp))

                                        // Bottom frequency label
                                        Text(
                                            text = formattedBands.getOrElse(index) { "Band ${index + 1}" },
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.Medium
                                            ),
                                            color = tokens.fgSecondary,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(14.dp))

                            Text(
                                text = "Double-tap any band to center",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.fgTertiary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                // 4. Bass Boost Card (Playback Speed removed; uses Liquid Glass Toggle-Style Button slider)
                item(key = "eq_bass_boost") {
                    val bassPct = (settings.bassBoostStrength / 10).coerceIn(0, 100)
                    Surface(
                        shape = SquircleShape(24.dp),
                        color = cardFill,
                        border = BorderStroke(1.dp, cardBorder),
                        shadowElevation = if (tokens.isDark) 0.dp else 1.5.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    EqHeaderIconBadge {
                                        Icon(
                                            imageVector = Icons.Outlined.Speed,
                                            contentDescription = null,
                                            tint = tokens.accent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Text(
                                        text = "Bass Boost",
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = tokens.fgPrimary
                                    )
                                }

                                Surface(
                                    shape = SquircleShape(8.dp),
                                    color = if (settings.eqEnabled) {
                                        tokens.accent.copy(alpha = 0.14f)
                                    } else {
                                        innerFill
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (settings.eqEnabled && bassPct > 0) {
                                            tokens.accent.copy(alpha = 0.28f)
                                        } else {
                                            cardBorder.copy(alpha = 0.5f)
                                        }
                                    )
                                ) {
                                    Text(
                                        text = "$bassPct%",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = if (settings.eqEnabled) tokens.accent else tokens.fgTertiary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            LiquidGlassHorizontalSlider(
                                value = settings.bassBoostStrength.toFloat(),
                                onValueChange = { onUpdateBassBoost(it.toInt()) },
                                valueRange = 0f..1000f,
                                enabled = settings.eqEnabled,
                                activeTrackColor = tokens.accent,
                                modifier = Modifier.testTag("eq_bass_boost_slider")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EqHeaderIconBadge(
    content: @Composable () -> Unit
) {
    val tokens = LocalShadeTokens.current
    val fill = tokens.accent.copy(alpha = 0.11f)
    val border = tokens.accent.copy(alpha = 0.22f)
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(SquircleShape(10.dp))
            .background(fill)
            .border(1.dp, border, SquircleShape(10.dp)),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun VerticalFadersIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = 1.65.dp.toPx()
        val capW = 3.6.dp.toPx()
        val topY = h * 0.15f
        val botY = h * 0.85f

        val xs = listOf(w * 0.24f, w * 0.50f, w * 0.76f)
        val knobYs = listOf(h * 0.36f, h * 0.64f, h * 0.42f)

        xs.forEachIndexed { i, x ->
            drawLine(
                color = tint,
                start = Offset(x, topY),
                end = Offset(x, botY),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
            val ky = knobYs[i]
            drawLine(
                color = tint,
                start = Offset(x - capW * 0.5f, ky),
                end = Offset(x + capW * 0.5f, ky),
                strokeWidth = stroke * 1.15f,
                cap = StrokeCap.Round
            )
        }
    }
}

private fun formatEqFrequencyLabel(raw: String): String {
    val cleaned = raw.trim()
    val numericPart = cleaned
        .lowercase(Locale.US)
        .replace("khz", "")
        .replace("hz", "")
        .trim()
    val isKhz = cleaned.lowercase(Locale.US).contains("khz")
    val value = numericPart.toFloatOrNull() ?: return cleaned
    val hz = if (isKhz) value * 1000f else value
    return if (hz >= 1000f) {
        val khz = hz / 1000f
        if (abs(khz - khz.toInt().toFloat()) < 0.05f) {
            "${khz.toInt()} kHz"
        } else {
            String.format(Locale.US, "%.1f kHz", khz)
        }
    } else {
        "${hz.toInt()} Hz"
    }
}
