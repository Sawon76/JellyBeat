package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import com.example.ui.theme.SquircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.audio.EqPresets
import com.example.audio.ParametricEqDsp
import com.example.data.local.UserSettings
import com.example.model.EqPreset
import com.example.ui.components.LiquidGlassHorizontalSlider
import com.example.ui.components.LiquidGlassToggle
import com.example.ui.components.LiquidGlassVerticalEqSlider
import com.example.ui.components.LocalLargeScreenForestPalette
import com.example.ui.theme.LocalShadeTokens
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max

private val DEFAULT_EQ_BAND_LABELS = listOf("60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz")

@Composable
fun EqualizerScreen(
    settings: UserSettings,
    bandLabels: List<String>,
    onBack: () -> Unit,
    onToggleEq: (Boolean) -> Unit,
    onSelectPreset: (EqPreset) -> Unit,
    onUpdateBand: (Int, Int) -> Unit,
    onUpdateExtraBass: (Int) -> Unit = {},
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

    val formattedBands = remember {
        EqPresets.BANDS.map { it.label }
    }

    val bandGains = remember(settings.eqBandGainsMb) {
        if (settings.eqBandGainsMb.size >= 5) {
            settings.eqBandGainsMb.take(5)
        } else {
            settings.eqBandGainsMb + List(5 - settings.eqBandGainsMb.size) { 0 }
        }
    }

    val bandGainsDb = remember(bandGains) { EqPresets.mbToDb(bandGains) }
    val extraBassPct = settings.extraBassPercent
    val extraBassResolution = remember(bandGainsDb, extraBassPct) {
        ParametricEqDsp.resolveExtraBass(bandGainsDb, extraBassPct, sampleRate = 48_000)
    }
    val responseCurve = remember(bandGainsDb, extraBassPct) {
        ParametricEqDsp.evaluateResponseCurve(
            gainsDb = bandGainsDb,
            sampleRate = 48_000,
            pointCount = 128,
            extraBassPercent = extraBassPct
        )
    }
    val autoPreampDb = remember(bandGainsDb, extraBassPct, extraBassResolution) {
        ParametricEqDsp.computeAutoPreampDb(
            gainsDb = bandGainsDb,
            sampleRate = 48_000,
            extraBassPercent = extraBassPct,
            appliedExtraBassDbOverride = extraBassResolution.appliedDb
        )
    }
    val headroomLabel = remember(autoPreampDb, settings.eqEnabled) {
        if (!settings.eqEnabled || abs(autoPreampDb) < 0.05) {
            "Headroom 0.0 dB"
        } else {
            String.format(Locale.US, "Headroom −%.1f dB", abs(autoPreampDb))
        }
    }
    val graphAxisMaxDb = remember(responseCurve) {
        val peak = responseCurve.maxOfOrNull { abs(it.second) } ?: 12.0
        val padded = max(12.0, peak + 1.0)
        (ceil(padded / 6.0) * 6.0).toInt().coerceIn(12, 30)
    }

    val presetScrollState = rememberScrollState()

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
                            "Software DSP · ${settings.eqPreset.label}"
                        } else {
                            "Software DSP · 5-band parametric EQ"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = forestPalette?.secondaryText ?: tokens.fgTertiary
                    )
                }
                LiquidGlassToggle(
                    checked = settings.eqEnabled,
                    onCheckedChange = onToggleEq,
                    checkedTrackColor = accentColor,
                    modifier = Modifier
                        .semantics {
                            contentDescription = if (settings.eqEnabled) "Disable equalizer" else "Enable equalizer"
                        }
                        .testTag("eq_master_switch")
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
                // 1. Clean 2-row horizontally scrollable Preset Chips Strip (all 26 presets)
                item(key = "eq_presets") {
                    val chipShape = SquircleShape(13.dp)
                    val inactiveChipFill = forestPalette?.glassSurface
                        ?: if (tokens.isDark) Color.White.copy(alpha = 0.045f) else tokens.bgRaised.copy(alpha = 0.88f)
                    val activeChipFill = forestPalette?.sageAccentSoft
                        ?: if (tokens.isDark) tokens.accent.copy(alpha = 0.16f) else tokens.accent
                    val activeChipBorder = forestPalette?.glassBorderActive
                        ?: if (tokens.isDark) tokens.accent.copy(alpha = 0.52f) else tokens.accent
                    val activeChipText = when {
                        forestPalette != null -> forestPalette.titleText
                        tokens.isDark -> tokens.accent
                        else -> onAccentText
                    }
                    val inactiveChipText = forestPalette?.secondaryText ?: tokens.fgSecondary
                    val (topRowPresets, bottomRowPresets) = remember {
                        val half = (EqPreset.entries.size + 1) / 2
                        EqPreset.entries.take(half) to EqPreset.entries.drop(half)
                    }

                    @Composable
                    fun PresetChipRow(presets: List<EqPreset>) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            presets.forEach { preset ->
                                val selected = settings.eqPreset == preset
                                Surface(
                                    modifier = Modifier
                                        .clip(chipShape)
                                        .clickable { onSelectPreset(preset) }
                                        .semantics {
                                            contentDescription = "${preset.label} preset${if (selected) ", selected" else ""}"
                                        }
                                        .testTag("eq_preset_${preset.id}"),
                                    shape = chipShape,
                                    color = if (selected) activeChipFill else inactiveChipFill,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) activeChipBorder else cardBorder
                                    )
                                ) {
                                    Text(
                                        text = preset.label,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontSize = 13.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                        ),
                                        color = if (selected) activeChipText else inactiveChipText,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(presetScrollState),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PresetChipRow(topRowPresets)
                        PresetChipRow(bottomRowPresets)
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
                                    Column {
                                        Text(
                                            text = "Frequency Response",
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = tokens.fgPrimary
                                        )
                                        Text(
                                            text = headroomLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = tokens.fgTertiary,
                                            modifier = Modifier.testTag("eq_headroom_readout")
                                        )
                                    }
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
                                        text = "+$graphAxisMaxDb",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = tokens.fgTertiary
                                    )
                                    Text(
                                        text = "0",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = tokens.fgTertiary
                                    )
                                    Text(
                                        text = "-$graphAxisMaxDb",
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
                                    Color.White.copy(alpha = 0.16f)
                                } else {
                                    tokens.hairlineStrong
                                }
                                val lineColor = if (settings.eqEnabled) tokens.accent else tokens.fgTertiary
                                val dotHaloColor = if (tokens.isDark) Color(0xFF141816) else tokens.bgRaised

                                Canvas(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .semantics {
                                            contentDescription = "Combined 5-band frequency response graph, $headroomLabel"
                                        }
                                ) {
                                    val w = size.width
                                    val h = size.height
                                    val topY = 12.dp.toPx()
                                    val botY = (h - 12.dp.toPx()).coerceAtLeast(topY + 1f)
                                    val midY = (topY + botY) * 0.5f
                                    val halfSpan = (botY - topY) * 0.5f
                                    val maxDbF = graphAxisMaxDb.toFloat()

                                    // Top (+maxDb) & bottom (-maxDb) solid reference lines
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

                                    if (responseCurve.size >= 2) {
                                        val lastIdx = responseCurve.lastIndex.toFloat()
                                        val curvePath = Path().apply {
                                            responseCurve.forEachIndexed { idx, (_, db) ->
                                                val x = w * (idx / lastIdx)
                                                val norm = (db.toFloat() / maxDbF).coerceIn(-1f, 1f)
                                                val y = midY - norm * halfSpan
                                                if (idx == 0) moveTo(x, y) else lineTo(x, y)
                                            }
                                        }

                                        val hasBoostOrCut = bandGains.any { abs(it) >= 50 } || extraBassPct > 0
                                        if (hasBoostOrCut) {
                                            val fillPath = Path().apply {
                                                addPath(curvePath)
                                                lineTo(w, midY)
                                                lineTo(0f, midY)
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

                                        // Mark each of the 5 band label frequencies (60, 230, 910, 3600, 14000 Hz)
                                        // on the exact same 20 Hz .. 20 kHz log-frequency axis as the curve & X-axis labels.
                                        val logMin = kotlin.math.ln(ParametricEqDsp.MIN_EVAL_HZ)
                                        val logMax = kotlin.math.ln(ParametricEqDsp.MAX_EVAL_HZ)
                                        val coeffs = Array(EqPresets.BAND_COUNT) { i ->
                                            ParametricEqDsp.computeCoefficients(EqPresets.BANDS[i], bandGainsDb[i], 48_000)
                                        }
                                        val subsonicCoeff = if (extraBassResolution.subsonicActive) {
                                            ParametricEqDsp.computeSubsonicHighPass(48_000)
                                        } else null
                                        val extraCoeff = if (extraBassResolution.appliedDb > 1e-6) {
                                            ParametricEqDsp.computeCoefficients(
                                                ParametricEqDsp.EXTRA_BASS_SPEC,
                                                extraBassResolution.appliedDb,
                                                48_000
                                            )
                                        } else null
                                        val labelFreqsHz = doubleArrayOf(60.0, 230.0, 910.0, 3600.0, 14000.0)
                                        labelFreqsHz.forEach { freqHz ->
                                            val frac = ((kotlin.math.ln(freqHz) - logMin) / (logMax - logMin))
                                                .toFloat().coerceIn(0f, 1f)
                                            var dbAtBand = ParametricEqDsp.combinedMagnitudeDb(freqHz, 48_000, coeffs)
                                            if (subsonicCoeff != null) dbAtBand += ParametricEqDsp.biquadMagnitudeDb(freqHz, 48_000, subsonicCoeff)
                                            if (extraCoeff != null) dbAtBand += ParametricEqDsp.biquadMagnitudeDb(freqHz, 48_000, extraCoeff)
                                            val pt = Offset(
                                                x = w * frac,
                                                y = midY - (dbAtBand.toFloat() / maxDbF).coerceIn(-1f, 1f) * halfSpan
                                            )
                                            drawCircle(color = dotHaloColor, radius = 5.dp.toPx(), center = pt)
                                            drawCircle(color = lineColor, radius = 3.4.dp.toPx(), center = pt)
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(4.dp))

                            // X-axis frequency labels centered directly under each dot's exact log-frequency X position
                            val labelFractions = remember {
                                val logMin = kotlin.math.ln(ParametricEqDsp.MIN_EVAL_HZ)
                                val logMax = kotlin.math.ln(ParametricEqDsp.MAX_EVAL_HZ)
                                doubleArrayOf(60.0, 230.0, 910.0, 3600.0, 14000.0).map { f ->
                                    ((kotlin.math.ln(f) - logMin) / (logMax - logMin)).toFloat().coerceIn(0f, 1f)
                                }
                            }
                            Layout(
                                content = {
                                    formattedBands.forEach { freq ->
                                        Text(
                                            text = freq,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                            color = tokens.fgTertiary,
                                            maxLines = 1
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 36.dp)
                            ) { measurables, constraints ->
                                val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0)) }
                                val width = constraints.maxWidth
                                val height = placeables.maxOfOrNull { it.height } ?: 0
                                layout(width, height) {
                                    placeables.forEachIndexed { index, placeable ->
                                        val frac = labelFractions.getOrElse(index) { 0.5f }
                                        val idealX = (width * frac - placeable.width * 0.5f).toInt()
                                        val clampedX = idealX.coerceIn(0, (width - placeable.width).coerceAtLeast(0))
                                        placeable.placeRelative(clampedX, 0)
                                    }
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
                                        .semantics {
                                            contentDescription = "Reset equalizer to Flat preset"
                                        }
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

                                        // Vertical fader (always editable even when BYPASSED; applies when turned on)
                                        LiquidGlassVerticalEqSlider(
                                            valueMb = gainMb,
                                            onValueChange = { nextMb -> onUpdateBand(index, nextMb) },
                                            onDoubleTapReset = { onUpdateBand(index, 0) },
                                            enabled = true,
                                            activeTrackColor = if (settings.eqEnabled) tokens.accent else tokens.fgTertiary,
                                            modifier = Modifier
                                                .height(178.dp)
                                                .semantics {
                                                    contentDescription = "${formattedBands.getOrElse(index) { "Band ${index + 1}" }} band, $dbText decibels, double tap to reset to zero"
                                                }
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

                // 4. Extra Bass Card (independent of presets; 0–100% in 5% steps, double-tap to 0%)
                item(key = "eq_extra_bass") {
                    val badgeText = if (extraBassPct <= 0) "Off" else "$extraBassPct%"
                    val isExtraActive = settings.eqEnabled && extraBassPct > 0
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
                                            imageVector = Icons.Rounded.Speaker,
                                            contentDescription = null,
                                            tint = tokens.accent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Text(
                                        text = "Extra Bass",
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = tokens.fgPrimary
                                    )
                                }

                                Surface(
                                    shape = SquircleShape(8.dp),
                                    color = if (isExtraActive) {
                                        tokens.accent.copy(alpha = 0.14f)
                                    } else {
                                        innerFill
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (isExtraActive) {
                                            tokens.accent.copy(alpha = 0.28f)
                                        } else {
                                            cardBorder.copy(alpha = 0.5f)
                                        }
                                    )
                                ) {
                                    Text(
                                        text = badgeText,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = if (isExtraActive) tokens.accent else tokens.fgTertiary,
                                        modifier = Modifier
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                            .testTag("eq_extra_bass_badge")
                                    )
                                }
                            }

                            LiquidGlassHorizontalSlider(
                                value = extraBassPct.toFloat(),
                                onValueChange = { next -> onUpdateExtraBass(next.toInt()) },
                                valueRange = 0f..100f,
                                step = 5f,
                                onDoubleTapReset = { onUpdateExtraBass(0) },
                                enabled = true,
                                activeTrackColor = if (settings.eqEnabled) tokens.accent else tokens.fgTertiary,
                                modifier = Modifier
                                    .semantics {
                                        contentDescription = "Extra Bass, $badgeText, double tap to turn off"
                                    }
                                    .testTag("eq_extra_bass_slider")
                            )

                            if (extraBassResolution.isLimited) {
                                Text(
                                    text = "Limited to protect sound",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.statusWarning,
                                    modifier = Modifier.testTag("eq_extra_bass_limited_notice")
                                )
                            }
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
