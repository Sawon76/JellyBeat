package com.example.ui.screens

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import kotlin.math.PI
import kotlin.math.sin
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.data.local.PreferencesRepository
import com.example.ui.components.AnimatedMascotIcon
import com.example.ui.theme.AccentGradientBackdrop
import com.example.ui.theme.AppIconPreset
import com.example.ui.theme.LocalShadeTokens
import com.example.ui.theme.SquircleShape

/**
 * Shared startup screen for both the Splash phase and first-launch Name Onboarding phase.
 *
 * Uses pure GPU [graphicsLayer] transforms (scale + translationY + alpha) on a fixed-size
 * [AnimatedMascotIcon] and pre-laid-out onboarding card so there is ZERO AndroidView re-measure,
 * ZERO SquircleShape rebuild, and ZERO Column re-layout during the transition.
 */
@Composable
fun MascotSplashAndOnboardingScreen(
    iconPreset: AppIconPreset,
    showNameInput: Boolean,
    onSubmitName: (String) -> Unit,
    modifier: Modifier = Modifier,
    useExternalAvatar: Boolean = false,
    onMascotSlotCenterChanged: (Offset) -> Unit = {}
) {
    val tokens = LocalShadeTokens.current
    val density = LocalDensity.current
    var nameInput by rememberSaveable { mutableStateOf("") }
    val trimmed = nameInput.trim()
    val isValid = PreferencesRepository.isValidUserName(trimmed)

    // 0f = Splash (mascot large & centered), 1f = Name Onboarding (mascot smaller & moved up)
    // Kept as State<Float> and read strictly inside graphicsLayer {} so the entire 720ms
    // glide runs in the GPU draw phase with ZERO recompositions and ZERO re-layouts.
    val smoothJellyEasing = remember { CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f) }
    val transitionProgressState = animateFloatAsState(
        targetValue = if (showNameInput) 1f else 0f,
        animationSpec = tween(durationMillis = 720, easing = smoothJellyEasing),
        label = "splash_to_name_progress"
    )

    // Measure exact vertical delta between viewport center and the mascot's resting slot
    // so the mascot starts dead-center during splash and glides smoothly to its slot above the card.
    val rootCenterY = remember { mutableFloatStateOf(0f) }
    val mascotSlotCenterY = remember { mutableFloatStateOf(0f) }
    val hasMeasuredPositions = remember { mutableStateOf(false) }

    val fallbackDeltaPx = with(density) { 168.dp.toPx() }
    val cardSlideDistancePx = with(density) { 36.dp.toPx() }
    val largeSizeDp = 184.dp
    val compactSizeDp = 108.dp
    val compactScale = compactSizeDp.value / largeSizeDp.value // ~0.587f
    val splashTitleOffsetYPx = with(density) { (largeSizeDp / 2 + 28.dp).toPx() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                rootCenterY.floatValue = coords.positionInRoot().y + coords.size.height / 2f
                if (mascotSlotCenterY.floatValue > 0f) hasMeasuredPositions.value = true
            }
            .testTag(if (showNameInput) "name_onboarding_screen" else "mascot_splash_screen")
    ) {
        AccentGradientBackdrop(palette = tokens.accentBackground)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Resting slot for the mascot (fixed 108.dp layout footprint; GPU-scaled up to 184.dp in splash)
            Box(
                modifier = Modifier
                    .size(compactSizeDp)
                    .zIndex(2f)
                    .onGloballyPositioned { coords ->
                        val cx = coords.positionInRoot().x + coords.size.width / 2f
                        val cy = coords.positionInRoot().y + coords.size.height / 2f
                        mascotSlotCenterY.floatValue = cy
                        if (rootCenterY.floatValue > 0f) hasMeasuredPositions.value = true
                        if (cy > 0f) onMascotSlotCenterChanged(Offset(cx, cy))
                    },
                contentAlignment = Alignment.Center
            ) {
                if (!useExternalAvatar) {
                    AnimatedMascotIcon(
                        preset = iconPreset,
                        cornerRadius = 44.dp,
                        shadowElevation = 20.dp,
                        modifier = Modifier
                            .requiredSize(largeSizeDp)
                            .graphicsLayer {
                                val p = transitionProgressState.value
                                val deltaY = if (hasMeasuredPositions.value) {
                                    rootCenterY.floatValue - mascotSlotCenterY.floatValue
                                } else {
                                    fallbackDeltaPx
                                }
                                val s = 1f - (1f - compactScale) * p
                                // Subtle jelly-like upward glide stretch mid-flight that settles to 1.0 cleanly
                                val glideStretch = sin(p * PI).toFloat() * 0.055f
                                scaleX = s * (1f - glideStretch * 0.6f)
                                scaleY = s * (1f + glideStretch)
                                translationY = deltaY * (1f - p)
                            }
                            .testTag("startup_mascot_animation")
                    )
                }
            }

            Spacer(Modifier.height(22.dp))

            // Name Input Card (always laid out to prevent per-frame re-layout; GPU alpha + slide only)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
                    .graphicsLayer {
                        val p = transitionProgressState.value
                        val cardAlpha = ((p - 0.25f) / 0.75f).coerceIn(0f, 1f)
                        alpha = cardAlpha
                        translationY = cardSlideDistancePx * (1f - cardAlpha)
                    },
                shape = SquircleShape(24.dp),
                color = tokens.bgRaised.copy(alpha = 0.94f)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "JELLYBEAT",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.secondary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "What should we call you?",
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontWeight = FontWeight.Bold
                            ),
                            color = tokens.fgPrimary,
                            textAlign = TextAlign.Center
                        )
                    }

                    Text(
                        text = "Your name will appear at the top of your Home screen. You can change it anytime in Settings.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.fgSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { updated ->
                            if (showNameInput && updated.length <= PreferencesRepository.MAX_NAME_LENGTH) {
                                nameInput = updated
                            }
                        },
                        enabled = showNameInput,
                        placeholder = { Text("Enter your name", color = tokens.fgTertiary) },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.Person,
                                contentDescription = null,
                                tint = tokens.accent
                            )
                        },
                        singleLine = true,
                        shape = CircleShape,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                if (showNameInput && isValid) onSubmitName(trimmed)
                            }
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = tokens.bgElevated,
                            unfocusedContainerColor = tokens.bgElevated,
                            disabledContainerColor = tokens.bgElevated,
                            focusedBorderColor = tokens.accent,
                            unfocusedBorderColor = Color.Transparent,
                            disabledBorderColor = Color.Transparent,
                            focusedTextColor = tokens.fgPrimary,
                            unfocusedTextColor = tokens.fgPrimary,
                            cursorColor = tokens.accent
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("name_onboarding_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val helperText = when {
                            trimmed.isEmpty() -> "4 to 15 characters required"
                            trimmed.length < PreferencesRepository.MIN_NAME_LENGTH -> "Must be more than 3 letters"
                            trimmed.length > PreferencesRepository.MAX_NAME_LENGTH -> "Must be less than 16 letters"
                            else -> "Looks great!"
                        }
                        Text(
                            text = helperText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isValid) tokens.accent else tokens.fgSecondary
                        )
                        Text(
                            text = "${trimmed.length}/${PreferencesRepository.MAX_NAME_LENGTH}",
                            style = MaterialTheme.typography.labelMedium,
                            color = tokens.fgTertiary
                        )
                    }

                    Spacer(Modifier.height(2.dp))

                    Button(
                        onClick = { if (showNameInput && isValid) onSubmitName(trimmed) },
                        enabled = showNameInput && isValid,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.accent,
                            contentColor = tokens.onAccent,
                            disabledContainerColor = tokens.bgElevated,
                            disabledContentColor = tokens.fgTertiary
                        ),
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("name_onboarding_continue")
                    ) {
                        Text(
                            text = "Continue",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Splash brand title positioned right under the centered splash mascot; fades out cleanly via GPU alpha
        Text(
            text = "JellyBeat",
            style = MaterialTheme.typography.headlineMedium.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp
            ),
            color = tokens.fgPrimary,
            modifier = Modifier
                .align(Alignment.Center)
                .graphicsLayer {
                    val p = transitionProgressState.value
                    alpha = (1f - p * 2.5f).coerceIn(0f, 1f)
                    translationY = splashTitleOffsetYPx
                }
        )
    }
}

@Composable
fun NameOnboardingScreen(
    onSubmitName: (String) -> Unit,
    iconPreset: AppIconPreset = AppIconPreset.DEFAULT,
    modifier: Modifier = Modifier
) {
    MascotSplashAndOnboardingScreen(
        iconPreset = iconPreset,
        showNameInput = true,
        onSubmitName = onSubmitName,
        modifier = modifier
    )
}
