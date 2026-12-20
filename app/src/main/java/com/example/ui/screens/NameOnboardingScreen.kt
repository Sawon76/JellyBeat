package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import com.example.ui.theme.SquircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.PreferencesRepository
import com.example.ui.theme.LocalShadeTokens

@Composable
fun NameOnboardingScreen(
    onSubmitName: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalShadeTokens.current
    var nameInput by rememberSaveable { mutableStateOf("") }
    val trimmed = nameInput.trim()
    val isValid = PreferencesRepository.isValidUserName(trimmed)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(tokens.bgBase)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 24.dp)
            .testTag("name_onboarding_screen"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp),
            shape = SquircleShape(24.dp),
            color = tokens.bgRaised
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(SquircleShape(14.dp))
                            .background(tokens.secondaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_jellybeat_logo),
                            contentDescription = stringResource(R.string.app_name),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Column {
                        Text(
                            text = "JELLYBEAT",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.secondary
                        )
                        Text(
                            text = "What should we call you?",
                            style = MaterialTheme.typography.headlineLarge,
                            color = tokens.fgPrimary
                        )
                    }
                }

                Text(
                    text = "Your name will appear at the top of your Home screen. You can change it anytime in Settings.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.fgSecondary
                )

                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { updated ->
                        if (updated.length <= PreferencesRepository.MAX_NAME_LENGTH) {
                            nameInput = updated
                        }
                    },
                    placeholder = { Text("Enter your name", color = tokens.fgTertiary) },
                    leadingIcon = {
                        Icon(Icons.Rounded.Person, contentDescription = null, tint = tokens.accent)
                    },
                    singleLine = true,
                    shape = CircleShape,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (isValid) onSubmitName(trimmed)
                        }
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = tokens.bgElevated,
                        unfocusedContainerColor = tokens.bgElevated,
                        focusedBorderColor = tokens.accent,
                        unfocusedBorderColor = Color.Transparent,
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

                Spacer(Modifier.height(4.dp))

                Button(
                    onClick = { if (isValid) onSubmitName(trimmed) },
                    enabled = isValid,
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
}
