package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import com.example.ui.theme.SquircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.repository.ArtistSuggestion
import com.example.data.repository.TasteRecommendationEngine
import com.example.ui.components.ShadeArtwork
import com.example.ui.theme.LocalShadeTokens
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ArtistOnboardingScreen(
    searchResults: List<ArtistSuggestion>,
    isSearching: Boolean,
    artistAvatars: Map<String, String> = emptyMap(),
    onSearchQueryChange: (String) -> Unit,
    onComplete: (List<String>) -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
    useExternalAvatar: Boolean = false,
    onAvatarSlotCenterChanged: (Offset) -> Unit = {}
) {
    val tokens = LocalShadeTokens.current
    val selectedArtists = remember { mutableStateListOf<String>() }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf("All") }

    val categories = remember { listOf("All", "Bangla", "Hindi", "English", "Punjabi") }

    val displayedArtists = remember(searchQuery, selectedCategory, searchResults) {
        val trimmed = searchQuery.trim()
        if (trimmed.isNotEmpty()) {
            searchResults
        } else if (selectedCategory == "All") {
            TasteRecommendationEngine.curatedOnboardingArtists
        } else {
            TasteRecommendationEngine.curatedOnboardingArtists.filter {
                it.category.equals(selectedCategory, ignoreCase = true)
            }
        }
    }

    fun toggleArtist(name: String) {
        val existingIdx = selectedArtists.indexOfFirst { it.equals(name, ignoreCase = true) }
        if (existingIdx >= 0) {
            selectedArtists.removeAt(existingIdx)
        } else {
            selectedArtists.add(name.trim())
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(tokens.bgBase)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        tokens.accent.copy(alpha = 0.14f),
                        tokens.bgBase,
                        tokens.bgSunken
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("artist_onboarding_screen")
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .padding(horizontal = 20.dp)
        ) {
            Spacer(Modifier.height(14.dp))

            // Brand + Skip Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .onGloballyPositioned { coords ->
                                val cx = coords.positionInRoot().x + coords.size.width / 2f
                                val cy = coords.positionInRoot().y + coords.size.height / 2f
                                if (cy > 0f) onAvatarSlotCenterChanged(Offset(cx, cy))
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (!useExternalAvatar) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_jellybeat_logo),
                                contentDescription = stringResource(R.string.app_name),
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(SquircleShape(10.dp))
                            )
                        }
                    }
                    Text(
                        text = "WELCOME TO JELLYBEAT",
                        style = MaterialTheme.typography.labelMedium,
                        color = tokens.accent
                    )
                }
                TextButton(
                    onClick = onSkip,
                    modifier = Modifier.testTag("onboarding_skip_button")
                ) {
                    Text("Skip", color = tokens.fgSecondary)
                }
            }

            Spacer(Modifier.height(10.dp))

            Text(
                text = "Pick artists you love",
                style = MaterialTheme.typography.displayMedium,
                color = tokens.fgPrimary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "We'll tune your Home feed & mixes right away. You can update artists anytime in Settings.",
                style = MaterialTheme.typography.bodySmall,
                color = tokens.fgSecondary
            )

            Spacer(Modifier.height(14.dp))

            // Search bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = {
                    searchQuery = it
                    onSearchQueryChange(it)
                },
                placeholder = { Text("Search any artist...", color = tokens.fgTertiary) },
                leadingIcon = {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = tokens.fgSecondary)
                },
                trailingIcon = {
                    when {
                        isSearching -> CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = tokens.accent
                        )
                        searchQuery.isNotEmpty() -> IconButton(
                            onClick = {
                                searchQuery = ""
                                onSearchQueryChange("")
                            }
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = tokens.fgSecondary)
                        }
                    }
                },
                singleLine = true,
                shape = CircleShape,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = tokens.bgRaised,
                    unfocusedContainerColor = tokens.bgRaised,
                    focusedBorderColor = tokens.accent,
                    unfocusedBorderColor = Color.Transparent,
                    focusedTextColor = tokens.fgPrimary,
                    unfocusedTextColor = tokens.fgPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("onboarding_artist_search")
            )

            Spacer(Modifier.height(12.dp))

            // Category Filter Pills (when not searching)
            if (searchQuery.isBlank()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(categories) { category ->
                        val active = selectedCategory == category
                        Surface(
                            modifier = Modifier.clickable { selectedCategory = category },
                            shape = CircleShape,
                            color = if (active) tokens.secondaryContainer else tokens.bgElevated
                        ) {
                            Text(
                                text = category,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (active) tokens.onSecondaryContainer else tokens.fgSecondary,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            } else {
                val trimmed = searchQuery.trim()
                val alreadyListed = displayedArtists.any { it.name.equals(trimmed, ignoreCase = true) }
                if (!alreadyListed && trimmed.length >= 2) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                toggleArtist(trimmed)
                                searchQuery = ""
                                onSearchQueryChange("")
                            },
                        shape = SquircleShape(12.dp),
                        color = tokens.accentTint,
                        border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, tint = tokens.accent, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Add \"$trimmed\"",
                                style = MaterialTheme.typography.labelLarge,
                                color = tokens.accent
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }

            // Selected Artists Strip
            if (selectedArtists.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(selectedArtists, key = { "sel_$it" }) { name ->
                        Surface(
                            modifier = Modifier.clickable { toggleArtist(name) },
                            shape = SquircleShape(20.dp),
                            color = tokens.accentTint,
                            border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.55f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = name,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = tokens.accent
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Remove $name",
                                    tint = tokens.accent,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            // Artist Grid (3 columns on phone, 5-7 columns on tablet)
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 104.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(top = 4.dp, bottom = 100.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                items(displayedArtists, key = { it.name.lowercase() }) { artist ->
                    val isSelected = selectedArtists.any { it.equals(artist.name, ignoreCase = true) }
                    val resolvedArtwork = artist.artworkUrl.ifBlank {
                        artistAvatars[artist.name.lowercase(Locale.ROOT)].orEmpty()
                    }
                    ArtistOnboardingTile(
                        artist = if (resolvedArtwork != artist.artworkUrl) artist.copy(artworkUrl = resolvedArtwork) else artist,
                        isSelected = isSelected,
                        onClick = { toggleArtist(artist.name) }
                    )
                }
            }
        }

        // Sticky Bottom CTA Bar
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            color = tokens.bgBase.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, tokens.hairlineSubtle)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = { onComplete(selectedArtists.toList()) },
                    enabled = selectedArtists.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tokens.accent,
                        contentColor = tokens.onAccent,
                        disabledContainerColor = tokens.bgOverlay,
                        disabledContentColor = tokens.fgTertiary
                    ),
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("onboarding_continue_button")
                ) {
                    Text(
                        text = if (selectedArtists.isEmpty()) {
                            "Select 1 or more artists"
                        } else {
                            "Continue (${selectedArtists.size} selected)"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun ArtistOnboardingTile(
    artist: ArtistSuggestion,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val tokens = LocalShadeTokens.current
    val avatarColors = remember(artist.name) {
        val palettes = listOf(
            Color(0xFF163A2E) to Color(0xFF49D06C),
            Color(0xFF1F2B44) to Color(0xFF7CE0FF),
            Color(0xFF3A1E34) to Color(0xFFFF7EB6),
            Color(0xFF3A2A1B) to Color(0xFFFFB547),
            Color(0xFF22333B) to Color(0xFF9BE564)
        )
        palettes[abs(artist.name.lowercase().hashCode()) % palettes.size]
    }
    val initials = remember(artist.name) {
        artist.name.split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifEmpty { "?" }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(SquircleShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp)
            .testTag("onboarding_artist_${artist.name.lowercase().replace(" ", "_")}")
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (artist.artworkUrl.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .size(78.dp)
                        .clip(CircleShape)
                        .border(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) tokens.accent else tokens.hairlineDefault,
                            shape = CircleShape
                        )
                ) {
                    ShadeArtwork(
                        url = artist.artworkUrl,
                        title = artist.name,
                        size = 78.dp,
                        cornerRadius = 39.dp
                    )
                }
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(78.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    avatarColors.first,
                                    avatarColors.first.copy(alpha = 0.72f)
                                )
                            )
                        )
                        .border(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) tokens.accent else tokens.hairlineDefault,
                            shape = CircleShape
                        )
                ) {
                    Text(
                        text = initials,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (isSelected) tokens.accent else avatarColors.second
                    )
                }
            }

            if (isSelected) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(tokens.accent)
                        .border(2.dp, tokens.bgBase, CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Selected",
                        tint = tokens.onAccent,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = artist.name,
            style = MaterialTheme.typography.labelMedium,
            color = if (isSelected) tokens.accent else tokens.fgPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}
