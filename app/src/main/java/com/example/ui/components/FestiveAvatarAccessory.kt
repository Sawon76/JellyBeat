package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.cos
import kotlin.math.sin

/**
 * Renders crisp, 3D-shaded, date-driven festive hats and cultural accessories anchored
 * directly to the 3D jellyfish avatar's exact coordinate frame.
 *
 * Rendered inside the same `graphicsLayer` as the jellyfish so it moves, floats, tilts,
 * squishes, shrinks, and drags in 100% lockstep with zero misframing or hitching, while
 * preserving true festive colors above the avatar's dynamic accent hue filter.
 */
@Composable
fun FestiveAvatarAccessory(
    festivalId: String?,
    modifier: Modifier = Modifier
) {
    if (festivalId.isNullOrBlank()) return

    Canvas(modifier = modifier) {
        when (festivalId) {
            "christmas" -> drawSantaHat()
            "durga_puja" -> drawDurgaPujaMukut()
            "diwali_kali_puja" -> drawDiwaliDiyaCrown()
            "holi_dol" -> drawHoliGulal()
            "saraswati_puja" -> drawSaraswatiLotusCrown()
            "janmashtami" -> drawJanmashtamiPeacockCrown()
            "maha_shivaratri" -> drawShivaratriCrescentAndTripundra()
            "pohela_boishakh" -> drawBoishakhiFloralCrown()
            "pohela_falgun" -> drawFalgunMarigoldCrown()
            "eid_ul_fitr", "eid_ul_adha" -> drawEidTopi()
            "new_year" -> drawNewYearPartyHat()
            "buddha_purnima" -> drawBuddhaLotusHalo()
        }
    }
}

/** Plush 3D red & white Santa hat perched over the headphone arch. */
private fun DrawScope.drawSantaHat() {
    val w = size.width
    val h = size.height

    // Soft drop shadow on top of headband
    drawOval(
        color = Color(0x45000000),
        topLeft = Offset(w * 0.24f, h * 0.12f),
        size = Size(w * 0.52f, h * 0.10f)
    )

    // Curved red velvet hat cone leaning playfully to the right
    val cone = Path().apply {
        moveTo(w * 0.25f, h * 0.16f)
        cubicTo(w * 0.30f, -h * 0.04f, w * 0.58f, -h * 0.08f, w * 0.78f, h * 0.08f)
        cubicTo(w * 0.70f, h * 0.08f, w * 0.68f, h * 0.12f, w * 0.74f, h * 0.16f)
        close()
    }
    drawPath(
        path = cone,
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFFFF4D5A), Color(0xFFD61F2C), Color(0xFF9E111B)),
            start = Offset(w * 0.35f, 0f),
            end = Offset(w * 0.75f, h * 0.18f)
        )
    )

    // Fluffy white fur trim along the brim
    val brimY = h * 0.16f
    val puffs = listOf(0.28f, 0.35f, 0.43f, 0.51f, 0.59f, 0.67f, 0.72f)
    puffs.forEachIndexed { idx, xFrac ->
        val r = w * if (idx % 2 == 0) 0.056f else 0.062f
        val yOff = if (idx == 0 || idx == puffs.lastIndex) h * 0.01f else 0f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFFFFFF), Color(0xFFE6ECF5)),
                center = Offset(w * xFrac - r * 0.2f, brimY + yOff - r * 0.2f),
                radius = r * 1.2f
            ),
            radius = r,
            center = Offset(w * xFrac, brimY + yOff)
        )
    }

    // Fluffy white pom-pom at the drooping tip
    val pomCenter = Offset(w * 0.79f, h * 0.10f)
    val pomR = w * 0.062f
    drawCircle(
        color = Color(0x38000000),
        radius = pomR,
        center = Offset(pomCenter.x, pomCenter.y + h * 0.012f)
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFFFFFFF), Color(0xFFDCE4F0)),
            center = Offset(pomCenter.x - pomR * 0.25f, pomCenter.y - pomR * 0.25f),
            radius = pomR * 1.25f
        ),
        radius = pomR,
        center = pomCenter
    )
}

/** Golden Devi Mukut (crown) + sacred red sindoor & white chandan tilak for Durga Puja. */
private fun DrawScope.drawDurgaPujaMukut() {
    val w = size.width
    val h = size.height

    // Golden 3-peak ornate Mukut crown resting cleanly on top of the headband
    val crown = Path().apply {
        moveTo(w * 0.28f, h * 0.16f)
        lineTo(w * 0.32f, h * 0.04f)
        lineTo(w * 0.41f, h * 0.09f)
        lineTo(w * 0.50f, -h * 0.02f)
        lineTo(w * 0.59f, h * 0.09f)
        lineTo(w * 0.68f, h * 0.04f)
        lineTo(w * 0.72f, h * 0.16f)
        close()
    }
    drawPath(
        path = crown,
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFFFFE57F), Color(0xFFFFB300), Color(0xFFE68A00)),
            start = Offset(w * 0.5f, -h * 0.02f),
            end = Offset(w * 0.5f, h * 0.17f)
        )
    )
    drawPath(
        path = crown,
        color = Color(0xFFFFF8DC).copy(alpha = 0.7f),
        style = Stroke(width = w * 0.012f)
    )

    // Ruby centerpiece gem + pearl tips
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFFF6B81), Color(0xFFC81D3A)),
            center = Offset(w * 0.49f, h * 0.10f),
            radius = w * 0.032f
        ),
        radius = w * 0.028f,
        center = Offset(w * 0.50f, h * 0.11f)
    )
    listOf(Offset(w * 0.32f, h * 0.04f), Offset(w * 0.50f, -h * 0.02f), Offset(w * 0.68f, h * 0.04f)).forEach { pt ->
        drawCircle(color = Color(0xFFFFF8E7), radius = w * 0.020f, center = pt)
    }

    // Sacred red sindoor teep + subtle white chandan dots on the forehead
    drawCircle(
        color = Color(0xFFD91E36),
        radius = w * 0.026f,
        center = Offset(w * 0.50f, h * 0.34f)
    )
    listOf(-0.048f, 0.048f).forEach { dx ->
        drawCircle(
            color = Color(0xFFFFF5E1),
            radius = w * 0.011f,
            center = Offset(w * (0.50f + dx), h * 0.35f)
        )
    }
}

/** Warm glowing golden diya crown & sparkles for Diwali / Kali Puja. */
private fun DrawScope.drawDiwaliDiyaCrown() {
    val w = size.width
    val h = size.height

    // Soft warm golden aura above the head
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0x99FFD54F), Color(0x33FF8F00), Color.Transparent),
            center = Offset(w * 0.50f, h * 0.04f),
            radius = w * 0.24f
        ),
        radius = w * 0.24f,
        center = Offset(w * 0.50f, h * 0.04f)
    )

    // Terracotta-gold diya bowl resting on the headband
    val bowl = Path().apply {
        moveTo(w * 0.38f, h * 0.11f)
        cubicTo(w * 0.40f, h * 0.19f, w * 0.60f, h * 0.19f, w * 0.62f, h * 0.11f)
        close()
    }
    drawPath(
        path = bowl,
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFFFFB74D), Color(0xFFD86A28)),
            startY = h * 0.11f,
            endY = h * 0.19f
        )
    )

    // Glowing diya flame
    val flame = Path().apply {
        moveTo(w * 0.50f, -h * 0.02f)
        cubicTo(w * 0.56f, h * 0.04f, w * 0.55f, h * 0.11f, w * 0.50f, h * 0.11f)
        cubicTo(w * 0.45f, h * 0.11f, w * 0.44f, h * 0.04f, w * 0.50f, -h * 0.02f)
        close()
    }
    drawPath(
        path = flame,
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFFFFFDE7), Color(0xFFFFD54F), Color(0xFFFF6F00)),
            startY = -h * 0.02f,
            endY = h * 0.11f
        )
    )

    // Tiny golden 4-point sparkles
    drawSparkle(Offset(w * 0.28f, h * 0.06f), w * 0.032f, Color(0xFFFFE082))
    drawSparkle(Offset(w * 0.72f, h * 0.05f), w * 0.028f, Color(0xFFFFD54F))
}

/** Playful colorful Holi / Dol Jatra gulal splashes on cheeks & forehead. */
private fun DrawScope.drawHoliGulal() {
    val w = size.width
    val h = size.height

    val splashes = listOf(
        Triple(Offset(w * 0.30f, h * 0.53f), w * 0.062f, Color(0xFFFF3D8B)), // Pink left cheek
        Triple(Offset(w * 0.70f, h * 0.52f), w * 0.062f, Color(0xFFFFD600)), // Yellow right cheek
        Triple(Offset(w * 0.46f, h * 0.30f), w * 0.044f, Color(0xFF00E5FF)), // Cyan forehead
        Triple(Offset(w * 0.56f, h * 0.28f), w * 0.038f, Color(0xFF69F0AE)), // Green forehead
        Triple(Offset(w * 0.35f, h * 0.27f), w * 0.032f, Color(0xFFFF9100))  // Orange temple
    )
    splashes.forEach { (center, r, col) ->
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(col.copy(alpha = 0.78f), col.copy(alpha = 0.28f), Color.Transparent),
                center = center,
                radius = r
            ),
            radius = r,
            center = center
        )
    }
}

/** White lotus & marigold floral crown + yellow chandan tilak for Saraswati Puja. */
private fun DrawScope.drawSaraswatiLotusCrown() {
    val w = size.width
    val h = size.height

    // Side golden marigolds
    listOf(Offset(w * 0.34f, h * 0.14f), Offset(w * 0.66f, h * 0.14f)).forEach { pt ->
        drawMarigold(pt, w * 0.046f)
    }
    // Center white & soft pink lotus blossom
    drawLotus(Offset(w * 0.50f, h * 0.11f), w * 0.075f, Color(0xFFFFFDFE), Color(0xFFFFC1D9))

    // Soft yellow chandan tilak on forehead
    drawRoundRect(
        color = Color(0xFFFFD54F),
        topLeft = Offset(w * 0.488f, h * 0.30f),
        size = Size(w * 0.024f, h * 0.068f),
        cornerRadius = CornerRadius(w * 0.012f, w * 0.012f)
    )
}

/** Iconic peacock feather (Mayur Pankh) + golden band + tilak for Janmashtami. */
private fun DrawScope.drawJanmashtamiPeacockCrown() {
    val w = size.width
    val h = size.height

    // Peacock feather tucked at a jaunty angle
    rotate(degrees = 18f, pivot = Offset(w * 0.52f, h * 0.14f)) {
        // Stem
        drawLine(
            color = Color(0xFFFFD54F),
            start = Offset(w * 0.52f, h * 0.15f),
            end = Offset(w * 0.52f, -h * 0.01f),
            strokeWidth = w * 0.014f,
            cap = StrokeCap.Round
        )
        // Outer emerald feather oval
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF00C853), Color(0xFF00897B)),
                center = Offset(w * 0.52f, h * 0.02f),
                radius = w * 0.095f
            ),
            topLeft = Offset(w * 0.44f, -h * 0.06f),
            size = Size(w * 0.16f, h * 0.15f)
        )
        // Golden ring
        drawOval(
            color = Color(0xFFFFD54F),
            topLeft = Offset(w * 0.47f, -h * 0.03f),
            size = Size(w * 0.10f, h * 0.095f)
        )
        // Deep royal blue eye
        drawOval(
            color = Color(0xFF1A237E),
            topLeft = Offset(w * 0.49f, -h * 0.005f),
            size = Size(w * 0.06f, h * 0.055f)
        )
    }

    // Golden forehead band accent + tilak
    drawCircle(
        color = Color(0xFFFFD54F),
        radius = w * 0.022f,
        center = Offset(w * 0.50f, h * 0.14f)
    )
    drawRoundRect(
        color = Color(0xFFFFECB3),
        topLeft = Offset(w * 0.488f, h * 0.30f),
        size = Size(w * 0.024f, h * 0.065f),
        cornerRadius = CornerRadius(w * 0.012f, w * 0.012f)
    )
}

/** Silver crescent moon + sacred white Tripundra lines for Maha Shivaratri. */
private fun DrawScope.drawShivaratriCrescentAndTripundra() {
    val w = size.width
    val h = size.height

    // Glowing silver crescent moon on top-right
    val moonCenter = Offset(w * 0.64f, h * 0.07f)
    val moonR = w * 0.065f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0x66E3F2FD), Color.Transparent),
            center = moonCenter,
            radius = moonR * 1.9f
        ),
        radius = moonR * 1.9f,
        center = moonCenter
    )
    val crescent = Path().apply {
        moveTo(moonCenter.x - moonR * 0.35f, moonCenter.y - moonR * 0.85f)
        cubicTo(
            moonCenter.x - moonR * 0.95f, moonCenter.y - moonR * 0.15f,
            moonCenter.x - moonR * 0.55f, moonCenter.y + moonR * 0.85f,
            moonCenter.x + moonR * 0.55f, moonCenter.y + moonR * 0.55f
        )
        cubicTo(
            moonCenter.x - moonR * 0.15f, moonCenter.y + moonR * 0.45f,
            moonCenter.x - moonR * 0.35f, moonCenter.y - moonR * 0.15f,
            moonCenter.x - moonR * 0.35f, moonCenter.y - moonR * 0.85f
        )
        close()
    }
    drawPath(crescent, color = Color(0xFFF5F9FF))

    // Sacred 3-line white Tripundra + tiny red center dot on forehead
    val lineW = w * 0.15f
    val strokeW = w * 0.013f
    listOf(0.31f, 0.34f, 0.37f).forEach { yFrac ->
        drawLine(
            color = Color(0xFFF8FAFC),
            start = Offset(w * 0.50f - lineW * 0.5f, h * yFrac),
            end = Offset(w * 0.50f + lineW * 0.5f, h * yFrac),
            strokeWidth = strokeW,
            cap = StrokeCap.Round
        )
    }
    drawCircle(color = Color(0xFFE53935), radius = w * 0.016f, center = Offset(w * 0.50f, h * 0.34f))
}

/** Red & white Boishakhi floral crown + red bindi/teep for Pohela Boishakh. */
private fun DrawScope.drawBoishakhiFloralCrown() {
    val w = size.width
    val h = size.height

    val flowerPositions = listOf(
        Triple(Offset(w * 0.31f, h * 0.16f), w * 0.044f, Color(0xFFE53935)),
        Triple(Offset(w * 0.40f, h * 0.12f), w * 0.046f, Color(0xFFFFFFFF)),
        Triple(Offset(w * 0.50f, h * 0.11f), w * 0.052f, Color(0xFFE53935)),
        Triple(Offset(w * 0.60f, h * 0.12f), w * 0.046f, Color(0xFFFFFFFF)),
        Triple(Offset(w * 0.69f, h * 0.16f), w * 0.044f, Color(0xFFE53935))
    )
    flowerPositions.forEach { (center, r, petalCol) ->
        for (i in 0 until 5) {
            val ang = i * (2.0 * Math.PI / 5.0)
            val px = center.x + (r * 0.52f * cos(ang)).toFloat()
            val py = center.y + (r * 0.52f * sin(ang)).toFloat()
            drawCircle(color = petalCol, radius = r * 0.46f, center = Offset(px, py))
        }
        drawCircle(color = Color(0xFFFFD54F), radius = r * 0.28f, center = center)
    }

    // Classic red Boishakhi teep (bindi)
    drawCircle(color = Color(0xFFD91E36), radius = w * 0.026f, center = Offset(w * 0.50f, h * 0.34f))
}

/** Bright yellow marigold (Gada Phul) floral crown for Pohela Falgun. */
private fun DrawScope.drawFalgunMarigoldCrown() {
    val w = size.width
    val h = size.height
    listOf(
        Offset(w * 0.31f, h * 0.16f),
        Offset(w * 0.40f, h * 0.12f),
        Offset(w * 0.50f, h * 0.11f),
        Offset(w * 0.60f, h * 0.12f),
        Offset(w * 0.69f, h * 0.16f)
    ).forEachIndexed { i, pt ->
        drawMarigold(pt, w * if (i == 2) 0.054f else 0.045f)
    }
}

/** Crisp white & gold embroidered Eid Topi + glowing golden crescent. */
private fun DrawScope.drawEidTopi() {
    val w = size.width
    val h = size.height

    // Soft shadow
    drawOval(
        color = Color(0x38000000),
        topLeft = Offset(w * 0.29f, h * 0.13f),
        size = Size(w * 0.42f, h * 0.07f)
    )

    // Crisp white 3D topi dome
    val topi = Path().apply {
        moveTo(w * 0.31f, h * 0.15f)
        cubicTo(w * 0.31f, h * 0.00f, w * 0.69f, h * 0.00f, w * 0.69f, h * 0.15f)
        close()
    }
    drawPath(
        path = topi,
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFFFFFFFF), Color(0xFFE8EEF5)),
            startY = h * 0.02f,
            endY = h * 0.16f
        )
    )

    // Golden embroidered trim band
    drawRoundRect(
        brush = Brush.horizontalGradient(
            colors = listOf(Color(0xFFE6A817), Color(0xFFFFE082), Color(0xFFE6A817))
        ),
        topLeft = Offset(w * 0.305f, h * 0.125f),
        size = Size(w * 0.39f, h * 0.032f),
        cornerRadius = CornerRadius(w * 0.015f, w * 0.015f)
    )

    // Tiny golden crescent sparkle floating beside the topi
    drawSparkle(Offset(w * 0.74f, h * 0.06f), w * 0.034f, Color(0xFFFFD54F))
}

/** Festive golden-violet party cone hat for New Year. */
private fun DrawScope.drawNewYearPartyHat() {
    val w = size.width
    val h = size.height

    val cone = Path().apply {
        moveTo(w * 0.34f, h * 0.15f)
        lineTo(w * 0.50f, -h * 0.05f)
        lineTo(w * 0.66f, h * 0.15f)
        close()
    }
    drawPath(
        path = cone,
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFFAB47BC), Color(0xFF5E35B1)),
            start = Offset(w * 0.50f, -h * 0.05f),
            end = Offset(w * 0.50f, h * 0.15f)
        )
    )
    // Gold ribbon stripe
    drawLine(
        color = Color(0xFFFFD54F),
        start = Offset(w * 0.42f, h * 0.06f),
        end = Offset(w * 0.58f, h * 0.06f),
        strokeWidth = w * 0.022f,
        cap = StrokeCap.Round
    )
    // Golden pom-pom
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFFFF59D), Color(0xFFFFB300)),
            center = Offset(w * 0.50f, -h * 0.05f),
            radius = w * 0.048f
        ),
        radius = w * 0.042f,
        center = Offset(w * 0.50f, -h * 0.05f)
    )
    drawSparkle(Offset(w * 0.28f, h * 0.05f), w * 0.030f, Color(0xFFFFD54F))
    drawSparkle(Offset(w * 0.72f, h * 0.07f), w * 0.028f, Color(0xFF80DEEA))
}

/** Soft golden halo & serene pink lotus for Buddha Purnima. */
private fun DrawScope.drawBuddhaLotusHalo() {
    val w = size.width
    val h = size.height

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0x55FFE082), Color(0x18FFD54F), Color.Transparent),
            center = Offset(w * 0.50f, h * 0.10f),
            radius = w * 0.26f
        ),
        radius = w * 0.26f,
        center = Offset(w * 0.50f, h * 0.10f)
    )
    drawLotus(Offset(w * 0.50f, h * 0.12f), w * 0.070f, Color(0xFFFFD1E3), Color(0xFFF48FB1))
}

private fun DrawScope.drawMarigold(center: Offset, radius: Float) {
    for (i in 0 until 7) {
        val ang = i * (2.0 * Math.PI / 7.0)
        val px = center.x + (radius * 0.48f * cos(ang)).toFloat()
        val py = center.y + (radius * 0.48f * sin(ang)).toFloat()
        drawCircle(color = Color(0xFFFFB300), radius = radius * 0.42f, center = Offset(px, py))
    }
    drawCircle(color = Color(0xFFFFE082), radius = radius * 0.45f, center = center)
    drawCircle(color = Color(0xFFF57C00), radius = radius * 0.20f, center = center)
}

private fun DrawScope.drawLotus(center: Offset, width: Float, outerColor: Color, innerColor: Color) {
    val petalH = width * 0.85f
    listOf(-28f, 28f, 0f).forEachIndexed { idx, angle ->
        rotate(degrees = angle, pivot = center) {
            drawOval(
                color = if (idx == 2) innerColor else outerColor,
                topLeft = Offset(center.x - width * 0.24f, center.y - petalH * 0.72f),
                size = Size(width * 0.48f, petalH * 0.85f)
            )
        }
    }
    drawCircle(color = Color(0xFFFFD54F), radius = width * 0.16f, center = center)
}

private fun DrawScope.drawSparkle(center: Offset, radius: Float, color: Color) {
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        quadraticTo(center.x, center.y, center.x + radius, center.y)
        quadraticTo(center.x, center.y, center.x, center.y + radius)
        quadraticTo(center.x, center.y, center.x - radius, center.y)
        quadraticTo(center.x, center.y, center.x, center.y - radius)
        close()
    }
    drawPath(path, color = color)
}
