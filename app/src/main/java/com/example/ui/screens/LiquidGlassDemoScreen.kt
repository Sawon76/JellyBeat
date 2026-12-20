package com.example.ui.screens

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import com.example.ui.theme.SquircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.DockSpec
import com.example.ui.components.LiquidGlassDock
import com.example.ui.components.LiquidGlassToggle
import com.example.ui.components.liquidGlassBackdropSource
import com.example.ui.components.rememberLiquidGlassBackdropState
import java.util.Locale

private data class DemoRow(
    val title: String,
    val subtitle: String,
    val timestamp: String,
    val initials: String,
    val avatarColors: List<Color>,
    val unreadCount: Int = 0
)

private val DemoRows = listOf(
    DemoRow("Design Systems Guild", "Check the new refractive rim dispersion on API 33+", "14:22", "DS", listOf(Color(0xFF00D2FF), Color(0xFF0078FF)), 3),
    DemoRow("Maya Lin", "Are we still on for coffee at 5?", "14:15", "ML", listOf(Color(0xFF16A085), Color(0xFF2ECC71)), 1),
    DemoRow("Alex Rivera", "Sent a photo · Golden hour skyline", "13:58", "AR", listOf(Color(0xFFFF5F6D), Color(0xFFFFC371))),
    DemoRow("Audio Lab", "New 24-bit vinyl rip uploaded to shared folder", "13:41", "AL", listOf(Color(0xFF8E2DE2), Color(0xFF4A00E0)), 5),
    DemoRow("Samira Patel", "The spring overshoot feels super crisp now!", "12:30", "SP", listOf(Color(0xFF00B4DB), Color(0xFF0083B0))),
    DemoRow("Weekend Hikers", "Trailhead parking fills up before 7:30 AM", "11:47", "WH", listOf(Color(0xFF11998E), Color(0xFF38EF7D)), 2),
    DemoRow("Jordan Brooks", "Voice message (0:42)", "11:09", "JB", listOf(Color(0xFFF7971E), Color(0xFFFFD200))),
    DemoRow("Elena Vance", "Let's test rapid retargeting across all 5 tabs", "10:52", "EV", listOf(Color(0xFFEC008C), Color(0xFFFC6767))),
    DemoRow("Compose Graphics", "AGSL SDF normal math is running at 120fps", "09:33", "CG", listOf(Color(0xFF06BEB6), Color(0xFF48B1BF)), 4),
    DemoRow("Marcus Chen", "Just landed in Tokyo, see you tomorrow!", "08:45", "MC", listOf(Color(0xFFDA22FF), Color(0xFF9733EE))),
    DemoRow("Studio Synth Club", "Anyone bringing a Prophet-6 tonight?", "Yesterday", "SS", listOf(Color(0xFFFF416C), Color(0xFFFF4B2B))),
    DemoRow("Priya Nair", "Thanks for sending over the prototype build", "Yesterday", "PN", listOf(Color(0xFF00C9FF), Color(0xFF92FE9D))),
    DemoRow("Daniel Kim", "Look at the teal glow bleeding through the glass", "Yesterday", "DK", listOf(Color(0xFF00B09B), Color(0xFF96C93D)), 1),
    DemoRow("Chloe Moreau", "Drafting the release notes now", "Monday", "CM", listOf(Color(0xFFFC466B), Color(0xFF3F5EFB))),
    DemoRow("Liam O'Connor", "See you at the standup", "Monday", "LO", listOf(Color(0xFFF857A6), Color(0xFFFF5858))),
    DemoRow("Nadia Hassan", "Pinned a message in Communities", "Sunday", "NH", listOf(Color(0xFF1FA2FF), Color(0xFF12D8FA))),
    DemoRow("Owen Wright", "Scroll all the way down — last row clears the dock!", "Sunday", "OW", listOf(Color(0xFF56AB2F), Color(0xFFA8E063)))
)

/**
 * Standalone dark-theme demo screen showcasing [LiquidGlassDock] with the 5 WhatsApp iOS 26 tabs
 * (`Updates`, `Calls`, `Communities`, `Chats` [initial], `You` [profile avatar]), a scrolling
 * coloured-avatar list visible through the blurred glass dock, and a collapsible debug panel
 * exposing every spring, scale, blur, magnification, dispersion, and geometry tunable in [DockSpec].
 */
@Composable
fun LiquidGlassDemoScreen(
    modifier: Modifier = Modifier
) {
    val tabs = remember { DockSpec.whatsAppDemoTabs() }
    var selectedIndex by remember { mutableIntStateOf(3) } // Initial selected tab: "Chats"
    var spec by remember { mutableStateOf(DockSpec.Default) }
    var debugExpanded by remember { mutableStateOf(false) }

    val backdropState = rememberLiquidGlassBackdropState()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val listBottomPadding = spec.dockHeight + spec.bottomMargin + navBarBottom + 24.dp

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0B0B0D))
    ) {
        // Scrollable screen content captured by LiquidGlassBackdropState
        Box(
            modifier = Modifier
                .fillMaxSize()
                .liquidGlassBackdropSource(backdropState)
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding(),
                contentPadding = PaddingValues(
                    top = 72.dp,
                    bottom = listBottomPadding
                )
            ) {
                item(key = "header") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = tabs[selectedIndex].label,
                            color = Color.White,
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                "AGSL Liquid Glass Lens Active (API ${Build.VERSION.SDK_INT})"
                            } else {
                                "Fallback Magnifier Active (API ${Build.VERSION.SDK_INT})"
                            },
                            color = Color(0xFF8E8E93),
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }

                itemsIndexed(DemoRows, key = { idx, row -> "${idx}_${row.title}" }) { idx, row ->
                    DemoChatRow(row = row)
                    if (idx < DemoRows.lastIndex) {
                        HorizontalDivider(
                            color = Color.White.copy(alpha = 0.06f),
                            modifier = Modifier.padding(start = 82.dp, end = 16.dp)
                        )
                    }
                }
            }
        }

        // Top bar with collapsible debug panel toggle
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 12.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0xCC1C1C1E))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                    .clickable { debugExpanded = !debugExpanded }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = if (debugExpanded) Icons.Rounded.Close else Icons.Rounded.Tune,
                    contentDescription = "Toggle debug panel",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (debugExpanded) "Hide Tunables" else "Debug Tunables",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Collapsible debug panel for live tuning every DockSpec value
        AnimatedVisibility(
            visible = debugExpanded,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 56.dp, start = 16.dp, end = 16.dp)
        ) {
            LiquidGlassDebugPanel(
                spec = spec,
                onSpecChange = { spec = it },
                onReset = { spec = DockSpec.Default }
            )
        }

        // Floating Liquid Glass bottom dock
        LiquidGlassDock(
            tabs = tabs,
            selectedIndex = selectedIndex,
            onSelectTab = { selectedIndex = it },
            spec = spec,
            backdropState = backdropState,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

@Composable
private fun DemoChatRow(row: DemoRow) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(row.avatarColors)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = row.initials,
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = row.title,
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = row.timestamp,
                    color = if (row.unreadCount > 0) Color(0xFF25D366) else Color(0xFF8E8E93),
                    fontSize = 12.sp
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = row.subtitle,
                    color = Color(0xFFA0A0A8),
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (row.unreadCount > 0) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF25D366)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = row.unreadCount.toString(),
                            color = Color.Black,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LiquidGlassDebugPanel(
    spec: DockSpec,
    onSpecChange: (DockSpec) -> Unit,
    onReset: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 420.dp)
            .clip(SquircleShape(20.dp))
            .background(Color(0xEB161618))
            .border(1.dp, Color.White.copy(alpha = 0.14f), SquircleShape(20.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "DockSpec Tunables",
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.10f))
                    .clickable(onClick = onReset)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Reset defaults",
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
                Text("Reset", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        SectionHeader("Verification & Debug")
        DebugToggleRow("Slow Motion (5x)", spec.slowMotion) {
            onSpecChange(spec.copy(slowMotion = it))
        }
        DebugToggleRow("Debug Bounds & CenterX Overlay", spec.showDebugOverlay) {
            onSpecChange(spec.copy(showDebugOverlay = it))
        }
        DebugToggleRow("Shader Sample Coords View", spec.debugShaderSampleCoords) {
            onSpecChange(spec.copy(debugShaderSampleCoords = it))
        }

        SectionHeader("Spring Physics")
        TunableSlider("X Damping", spec.xDampingRatio, 0.30f..1.00f, "%.2f") {
            onSpecChange(spec.copy(xDampingRatio = it))
        }
        TunableSlider("X Stiffness", spec.xStiffness, 150f..1400f, "%.0f") {
            onSpecChange(spec.copy(xStiffness = it))
        }
        TunableSlider("Width Damping", spec.widthDampingRatio, 0.30f..1.00f, "%.2f") {
            onSpecChange(spec.copy(widthDampingRatio = it))
        }
        TunableSlider("Width Stiffness", spec.widthStiffness, 150f..1400f, "%.0f") {
            onSpecChange(spec.copy(widthStiffness = it))
        }
        TunableSlider("Scale Damping", spec.scaleDampingRatio, 0.25f..1.00f, "%.2f") {
            onSpecChange(spec.copy(scaleDampingRatio = it))
        }
        TunableSlider("Scale Stiffness", spec.scaleStiffness, 150f..1400f, "%.0f") {
            onSpecChange(spec.copy(scaleStiffness = it))
        }
        TunableSlider("Hold Time (ms)", spec.holdDurationMs.toFloat(), 0f..350f, "%.0f ms") {
            onSpecChange(spec.copy(holdDurationMs = it.toLong()))
        }
        TunableSlider("Inflate Fade (ms)", spec.inflateFadeDurationMs.toFloat(), 20f..200f, "%.0f ms") {
            onSpecChange(spec.copy(inflateFadeDurationMs = it.toInt()))
        }
        TunableSlider("Deflate Fade (ms)", spec.deflateFadeDurationMs.toFloat(), 20f..200f, "%.0f ms") {
            onSpecChange(spec.copy(deflateFadeDurationMs = it.toInt()))
        }
        TunableSlider("Velocity Stretch", spec.maxVelocityStretch, 0f..0.25f, "%.2f") {
            onSpecChange(spec.copy(maxVelocityStretch = it))
        }

        SectionHeader("Lens Optics & Shader")
        TunableSlider("Inflated Scale", spec.inflatedScale, 1.00f..1.40f, "%.2fx") {
            onSpecChange(spec.copy(inflatedScale = it))
        }
        TunableSlider("Magnification", spec.magnification, 1.00f..1.50f, "%.2fx") {
            onSpecChange(spec.copy(magnification = it))
        }
        TunableSlider("Dock Pinch Depth (dp)", spec.dockPinchDepth.value, 0f..12f, "%.1f dp") {
            onSpecChange(spec.copy(dockPinchDepth = it.dp))
        }
        TunableSlider("Rim Width (dp)", spec.lensRimWidth.value, 2f..22f, "%.1f dp") {
            onSpecChange(spec.copy(lensRimWidth = it.dp))
        }
        TunableSlider("Refraction (dp)", spec.refractionStrength.value, 0f..24f, "%.1f dp") {
            onSpecChange(spec.copy(refractionStrength = it.dp))
        }
        TunableSlider("Dispersion (dp)", spec.dispersionOffset.value, 0f..8f, "%.1f dp") {
            onSpecChange(spec.copy(dispersionOffset = it.dp))
        }
        TunableSlider("Vel Dispersion Boost", spec.velocityDispersionBoost, 0f..2.0f, "%.2f") {
            onSpecChange(spec.copy(velocityDispersionBoost = it))
        }
        TunableSlider("Specular Intensity", spec.specularIntensity, 0f..1.5f, "%.2f") {
            onSpecChange(spec.copy(specularIntensity = it))
        }

        SectionHeader("Backdrop & Geometry")
        TunableSlider("Backdrop Blur (dp)", spec.backdropBlurRadius.value, 0f..40f, "%.0f dp") {
            onSpecChange(spec.copy(backdropBlurRadius = it.dp))
        }
        TunableSlider("Backdrop Saturation", spec.backdropSaturation, 0.5f..2.5f, "%.2fx") {
            onSpecChange(spec.copy(backdropSaturation = it))
        }
        TunableSlider("Dock Fill Alpha", spec.dockFillAlpha, 0.50f..0.95f, "%.2f") {
            onSpecChange(spec.copy(dockFillAlpha = it))
        }
        TunableSlider("Luminance Floor", spec.dockLuminanceFloorAlpha, 0.00f..0.20f, "%.3f") {
            onSpecChange(spec.copy(dockLuminanceFloorAlpha = it))
        }
        TunableSlider("Resting Pill Alpha", spec.restingPillAlpha, 0.40f..1.00f, "%.2f") {
            onSpecChange(spec.copy(restingPillAlpha = it))
        }
        TunableSlider("Dock Height (dp)", spec.dockHeight.value, 52f..76f, "%.0f dp") {
            onSpecChange(spec.copy(dockHeight = it.dp, dockCornerRadius = (it * 0.5f).dp))
        }
        TunableSlider("Indicator Height (dp)", spec.indicatorHeight.value, 42f..64f, "%.0f dp") {
            onSpecChange(spec.copy(indicatorHeight = it.dp))
        }
        TunableSlider("Indicator Min W (dp)", spec.indicatorMinWidth.value, 64f..120f, "%.0f dp") {
            onSpecChange(spec.copy(indicatorMinWidth = it.dp))
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Landing Haptics", color = Color(0xFFD1D1D6), fontSize = 12.sp)
            LiquidGlassToggle(
                checked = spec.enableHaptics,
                onCheckedChange = { onSpecChange(spec.copy(enableHaptics = it)) },
                checkedTrackColor = Color(0xFF2ED158)
            )
        }
    }
}

@Composable
private fun DebugToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, color = Color(0xFFD1D1D6), fontSize = 12.sp)
        LiquidGlassToggle(
            checked = checked,
            onCheckedChange = onCheckedChange,
            checkedTrackColor = Color(0xFF2ED158)
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title.uppercase(Locale.ROOT),
        color = Color(0xFF0A84FF),
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        modifier = Modifier.padding(top = 6.dp)
    )
}

@Composable
private fun TunableSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    format: String,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, color = Color(0xFFD1D1D6), fontSize = 12.sp)
            Text(
                text = String.format(Locale.US, format, value),
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color(0xFF0A84FF),
                inactiveTrackColor = Color.White.copy(alpha = 0.16f)
            ),
            modifier = Modifier.height(28.dp)
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0B0D)
@Composable
private fun LiquidGlassDemoScreenPreview() {
    LiquidGlassDemoScreen()
}
