package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import com.example.ui.theme.SquircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.audio.PlaybackUiState
import com.example.data.remote.DownloadTaskState
import com.example.data.repository.SearchAlbumResult
import com.example.data.repository.SearchArtistResult
import com.example.data.repository.SearchFilterChip
import com.example.data.repository.SearchPlaylistResult
import com.example.data.repository.SearchSuggestion
import com.example.data.repository.SuggestionSource
import com.example.model.Track
import com.example.ui.SearchUiState
import com.example.ui.components.ARTIST_CARD_DEFAULT_SIZE
import com.example.ui.components.ArtistCard
import com.example.ui.components.HorizontalMusicCard
import com.example.ui.components.LocalLargeScreenForestPalette
import com.example.ui.components.MUSIC_CARD_GAP
import com.example.ui.components.ShadeArtwork
import com.example.ui.components.TrackListRow
import com.example.ui.theme.LocalShadeTokens

private data class GenreCardSpec(
    val title: String,
    val query: String,
    val startColor: Color,
    val midColor: Color,
    val endColor: Color,
    val icon: ImageVector
)

@Composable
fun SearchScreen(
    searchState: SearchUiState,
    playback: PlaybackUiState,
    likedTrackIds: Set<String>,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: (String?) -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onToggleLike: (Track) -> Unit,
    onTrackMore: (Track) -> Unit,
    modifier: Modifier = Modifier,
    recentTracks: List<Track> = emptyList(),
    downloadedTrackIds: Set<String> = emptySet(),
    activeDownloads: Map<String, DownloadTaskState> = emptyMap(),
    onLoadHistory: () -> Unit = {},
    onSelectFilter: (SearchFilterChip) -> Unit = {},
    onTogglePrivateMode: () -> Unit = {},
    onRemoveHistoryItem: (String) -> Unit = {},
    onClearHistory: () -> Unit = {},
    onPlayArtist: (String) -> Unit = {},
    onPlayCollection: (Track, List<Track>) -> Unit = { t, q -> onPlayTrack(t, q) },
    savedPlaylistNames: Set<String> = emptySet(),
    onSavePlaylist: ((SearchPlaylistResult) -> Unit)? = null
) {
    val tokens = LocalShadeTokens.current
    val forestPalette = LocalLargeScreenForestPalette.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()
    var showClearHistoryDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { onLoadHistory() }

    val voiceSearchLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!spoken.isNullOrBlank()) {
                onSubmitSearch(spoken)
            }
        }
    }

    val dismissKeyboard: () -> Unit = {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
    }

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            dismissKeyboard()
        }
    }

    val genreCards = remember {
        listOf(
            GenreCardSpec("Hits", "Top Hits", Color(0xFFF59E0B), Color(0xFFD97706), Color(0xFF451A03), Icons.Rounded.Whatshot),
            GenreCardSpec("Pop", "Pop Music", Color(0xFFEC4899), Color(0xFFBE185D), Color(0xFF500724), Icons.Rounded.MusicNote),
            GenreCardSpec("Alternative", "Alternative Rock", Color(0xFF84CC16), Color(0xFF4D7C0F), Color(0xFF1A2E05), Icons.Rounded.GraphicEq),
            GenreCardSpec("Hip-Hop", "Hip Hop", Color(0xFF3B82F6), Color(0xFF1D4ED8), Color(0xFF172554), Icons.Rounded.Headphones),
            GenreCardSpec("Dance", "Dance Electronic", Color(0xFF10B981), Color(0xFF0284C7), Color(0xFF082F49), Icons.Rounded.Equalizer),
            GenreCardSpec("Rock", "Classic Rock", Color(0xFFEF4444), Color(0xFFB91C1C), Color(0xFF3B0A0A), Icons.Rounded.Album),
            GenreCardSpec("Country", "Country Music", Color(0xFFD97706), Color(0xFF92400E), Color(0xFF2E1405), Icons.Rounded.MusicNote),
            GenreCardSpec("Latin", "Latin Hits", Color(0xFFF43F5E), Color(0xFFF59E0B), Color(0xFF78350F), Icons.Rounded.Whatshot),
            GenreCardSpec("R&B", "R&B Soul", Color(0xFF8B5CF6), Color(0xFF6D28D9), Color(0xFF2E1065), Icons.Rounded.Headphones),
            GenreCardSpec("Bangla", "Bangla Songs", Color(0xFF06B6D4), Color(0xFF0E7490), Color(0xFF164E63), Icons.Rounded.GraphicEq),
            GenreCardSpec("Bollywood", "Bollywood Hits", Color(0xFFF97316), Color(0xFFEA580C), Color(0xFF431407), Icons.Rounded.Album),
            GenreCardSpec("Chill", "Lo-Fi Chill", Color(0xFF14B8A6), Color(0xFF0F766E), Color(0xFF134E4A), Icons.Rounded.Equalizer)
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onTap = { dismissKeyboard() })
            },
        contentAlignment = Alignment.TopCenter
    ) {
        val genreColumns = when {
            maxWidth >= 900.dp -> 4
            maxWidth >= 600.dp -> 3
            else -> 2
        }
        val genreCardHeight = if (maxWidth >= 600.dp) 114.dp else 98.dp
        val sidePad = if (maxWidth >= 600.dp) 28.dp else 20.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 1040.dp)
        ) {
            // ---- Top Header & Search Bar (shown on phones; large screens use the top shell search pill) ----
            if (forestPalette == null) {
            val glassFill = if (tokens.isDark) Color.White.copy(alpha = 0.075f) else tokens.bgRaised.copy(alpha = 0.85f)
            val glassFillFocused = if (tokens.isDark) Color.White.copy(alpha = 0.11f) else tokens.bgRaised
            val glassBorder = if (tokens.isDark) Color.White.copy(alpha = 0.13f) else tokens.hairlineDefault
            Column(modifier = Modifier.padding(start = sidePad, end = sidePad, top = 16.dp, bottom = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Search",
                        style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                        color = tokens.fgPrimary
                    )
                    Surface(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onTogglePrivateMode),
                        shape = CircleShape,
                        color = if (searchState.privateSearchMode) tokens.accent.copy(alpha = 0.20f) else glassFill,
                        border = BorderStroke(
                            1.dp,
                            if (searchState.privateSearchMode) tokens.accent.copy(alpha = 0.65f) else glassBorder
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VisibilityOff,
                                contentDescription = "Toggle private search",
                                tint = if (searchState.privateSearchMode) tokens.accent else tokens.fgPrimary.copy(alpha = 0.80f),
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (searchState.privateSearchMode) "Private On" else "Private",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (searchState.privateSearchMode) tokens.accent else tokens.fgPrimary.copy(alpha = 0.84f)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = searchState.query,
                    onValueChange = onQueryChange,
                    placeholder = {
                        Text(
                            text = "Songs, artists, albums, downloads…",
                            color = tokens.fgTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        if (searchState.query.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    dismissKeyboard()
                                    onQueryChange("")
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Clear and go back",
                                    tint = tokens.fgSecondary
                                )
                            }
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = stringResource(R.string.cd_search),
                                tint = tokens.fgSecondary
                            )
                        }
                    },
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (searchState.query.isNotEmpty()) {
                                IconButton(
                                    onClick = { onQueryChange("") },
                                    modifier = Modifier.testTag("search_clear_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.cd_close),
                                        tint = tokens.fgSecondary
                                    )
                                }
                            } else {
                                IconButton(
                                    onClick = {
                                        runCatching {
                                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                                putExtra(
                                                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                                                )
                                                putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a song or artist")
                                            }
                                            voiceSearchLauncher.launch(intent)
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Mic,
                                        contentDescription = "Voice search",
                                        tint = tokens.fgSecondary
                                    )
                                }
                            }
                        }
                    },
                    singleLine = true,
                    shape = CircleShape,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            dismissKeyboard()
                            onSubmitSearch(null)
                        }
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = glassFillFocused,
                        unfocusedContainerColor = glassFill,
                        focusedBorderColor = tokens.accent.copy(alpha = 0.78f),
                        unfocusedBorderColor = glassBorder,
                        focusedTextColor = tokens.fgPrimary,
                        unfocusedTextColor = tokens.fgPrimary,
                        focusedLeadingIconColor = tokens.accent,
                        unfocusedLeadingIconColor = tokens.fgPrimary.copy(alpha = 0.75f),
                        cursorColor = tokens.accent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_input")
                )
            }
            } else {
                Spacer(Modifier.height(14.dp))
            }

            // ---- Filter Chips Row (visible whenever a query is active) ----
            if (searchState.query.isNotBlank()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = sidePad, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(SearchFilterChip.entries, key = { it.name }) { chip ->
                        val selected = searchState.selectedFilter == chip
                        Surface(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable {
                                    dismissKeyboard()
                                    onSelectFilter(chip)
                                },
                            shape = CircleShape,
                            color = if (selected) tokens.accent else tokens.bgRaised,
                            border = BorderStroke(1.dp, if (selected) tokens.accent else tokens.hairlineSubtle)
                        ) {
                            Text(
                                text = chip.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (selected) tokens.onAccent else tokens.fgPrimary,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            // ---- Main Content: Empty State | Typing Suggestions | Results ----
            when {
                // 1. Typing Autocomplete Suggestions
                searchState.query.isNotBlank() && searchState.isTypingSuggestions && searchState.suggestions.isNotEmpty() -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = sidePad, end = sidePad, top = 6.dp, bottom = 140.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        items(searchState.suggestions, key = { "${it.source}_${it.text}" }) { sug ->
                            SuggestionRow(
                                suggestion = sug,
                                query = searchState.query,
                                onClick = {
                                    dismissKeyboard()
                                    onSubmitSearch(sug.text)
                                }
                            )
                        }
                    }
                }

                // 2. Loading Spinner (only when no offline results are visible yet)
                searchState.isLoading &&
                    searchState.musicResults.isEmpty() &&
                    searchState.downloadedResults.isEmpty() &&
                    searchState.localResults.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = tokens.accent)
                    }
                }

                // 3. Empty State (before typing): Recent Searches -> Recently Played -> Browse Genres
                searchState.query.isBlank() -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = sidePad, end = sidePad, top = 6.dp, bottom = 140.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        if (searchState.recentSearches.isNotEmpty()) {
                            item(key = "hdr_recent_searches") {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Recent searches",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = tokens.fgPrimary
                                    )
                                    TextButton(onClick = { showClearHistoryDialog = true }) {
                                        Text("Clear all", color = tokens.accent)
                                    }
                                }
                            }
                            items(
                                items = searchState.recentSearches.take(8),
                                key = { "hist_${it.query.lowercase()}" }
                            ) { entry ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(SquircleShape(14.dp))
                                        .clickable {
                                            dismissKeyboard()
                                            onSubmitSearch(entry.query)
                                        }
                                        .padding(horizontal = 8.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.History,
                                        contentDescription = null,
                                        tint = tokens.fgSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        text = entry.query,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = tokens.fgPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { onRemoveHistoryItem(entry.query) },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Remove ${entry.query}",
                                            tint = tokens.fgTertiary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (recentTracks.isNotEmpty()) {
                            item(key = "hdr_recently_played") {
                                Text(
                                    text = "Recently played",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = tokens.fgPrimary
                                )
                            }
                            item(key = "row_recently_played") {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(recentTracks.take(10), key = { "rec_${it.id}" }) { tr ->
                                        Column(
                                            modifier = Modifier
                                                .width(104.dp)
                                                .clip(SquircleShape(14.dp))
                                                .clickable { onPlayTrack(tr, recentTracks) }
                                        ) {
                                            ShadeArtwork(
                                                url = tr.artworkUrl,
                                                title = tr.title,
                                                size = 104.dp,
                                                cornerRadius = 16.dp,
                                                source = tr.source
                                            )
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = tr.title,
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = tokens.fgPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = tr.artist,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = tokens.fgSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "hdr_genres") {
                            Text(
                                text = "Browse all",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = tokens.fgPrimary
                            )
                        }
                        val rows = genreCards.chunked(genreColumns)
                        items(rows, key = { row -> "genre_${genreColumns}_${row.first().title}" }) { rowCards ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                rowCards.forEach { card ->
                                    GenreGradientCard(
                                        spec = card,
                                        cardHeight = genreCardHeight,
                                        onClick = {
                                            dismissKeyboard()
                                            onSubmitSearch(card.query)
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                repeat(genreColumns - rowCards.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                // 4. Results State (Filtered by selected chip)
                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = sidePad, end = sidePad, top = 6.dp, bottom = 140.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (searchState.isOfflineFallback) {
                            item(key = "offline_banner") {
                                Surface(
                                    shape = SquircleShape(14.dp),
                                    color = tokens.bgRaised,
                                    border = BorderStroke(1.dp, tokens.hairlineDefault)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Rounded.CloudOff, contentDescription = null, tint = tokens.accent, modifier = Modifier.size(18.dp))
                                        Text(
                                            text = "Offline mode · Showing downloaded & local matches",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = tokens.fgSecondary
                                        )
                                    }
                                }
                            }
                        }

                        when (searchState.selectedFilter) {
                            SearchFilterChip.ALL -> {
                                val topSong = searchState.musicResults.firstOrNull()
                                if (topSong != null) {
                                    item(key = "top_result") {
                                        val isCurrent = playback.currentTrack?.id == topSong.id
                                        HorizontalMusicCard(
                                            title = topSong.title,
                                            subtitle = topSong.artist,
                                            artworkUrl = topSong.artworkUrl,
                                            isPlaying = isCurrent && playback.isPlaying,
                                            isLiked = topSong.id in likedTrackIds,
                                            onToggleLike = { onToggleLike(topSong) },
                                            onClick = { onPlayTrack(topSong, searchState.musicResults) },
                                            onPlayClick = { onPlayTrack(topSong, searchState.musicResults) },
                                            onLongClick = { onTrackMore(topSong) }
                                        )
                                    }
                                }

                                if (searchState.musicResults.isNotEmpty()) {
                                    item(key = "sec_songs") {
                                        SectionHeaderWithSeeAll("Songs") { onSelectFilter(SearchFilterChip.SONGS) }
                                    }
                                    items(searchState.musicResults.take(4), key = { "all_song_${it.id}" }) { tr ->
                                        TrackListRow(
                                            track = tr,
                                            isCurrent = playback.currentTrack?.id == tr.id,
                                            isPlaying = playback.isPlaying && playback.currentTrack?.id == tr.id,
                                            isLiked = tr.id in likedTrackIds,
                                            isDownloaded = tr.id in downloadedTrackIds,
                                            downloadProgress = activeDownloads[tr.id]?.progress,
                                            onClick = { onPlayTrack(tr, searchState.musicResults) },
                                            onToggleLike = { onToggleLike(tr) },
                                            onMoreClick = { onTrackMore(tr) }
                                        )
                                    }
                                }

                                if (searchState.artistResults.isNotEmpty()) {
                                    item(key = "sec_artists") {
                                        SectionHeaderWithSeeAll("Artists") { onSelectFilter(SearchFilterChip.ARTISTS) }
                                    }
                                    item(key = "row_artists") {
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(MUSIC_CARD_GAP)) {
                                            items(searchState.artistResults.take(8), key = { "art_${it.name.lowercase()}" }) { artist ->
                                                ArtistCard(
                                                    name = artist.name,
                                                    artworkUrl = artist.artworkUrl,
                                                    onClick = { onPlayArtist(artist.name) },
                                                    modifier = Modifier.width(ARTIST_CARD_DEFAULT_SIZE)
                                                )
                                            }
                                        }
                                    }
                                }

                                if (searchState.albumResults.isNotEmpty()) {
                                    item(key = "sec_albums") {
                                        SectionHeaderWithSeeAll("Albums") { onSelectFilter(SearchFilterChip.ALBUMS) }
                                    }
                                    item(key = "row_albums") {
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(MUSIC_CARD_GAP)) {
                                            items(searchState.albumResults.take(8), key = { "all_alb_${it.title.lowercase()}" }) { album ->
                                                val isAlbPlaying = playback.isPlaying && album.tracks.any { it.id == playback.currentTrack?.id }
                                                HorizontalMusicCard(
                                                    title = album.title,
                                                    subtitle = album.artist.ifBlank { "${album.tracks.size} songs" },
                                                    artworkUrl = album.artworkUrl,
                                                    isPlaying = isAlbPlaying,
                                                    onClick = {
                                                        album.tracks.firstOrNull()?.let { first -> onPlayCollection(first, album.tracks) }
                                                    },
                                                    onPlayClick = if (album.tracks.isNotEmpty()) {
                                                        { album.tracks.firstOrNull()?.let { first -> onPlayCollection(first, album.tracks) } }
                                                    } else null
                                                )
                                            }
                                        }
                                    }
                                }

                                if (searchState.playlistResults.isNotEmpty()) {
                                    item(key = "sec_playlists") {
                                        SectionHeaderWithSeeAll("Playlists") { onSelectFilter(SearchFilterChip.PLAYLISTS) }
                                    }
                                    item(key = "row_playlists") {
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(MUSIC_CARD_GAP)) {
                                            items(searchState.playlistResults.take(8), key = { "all_pl_${it.id}" }) { pl ->
                                                val isPlPlaying = playback.isPlaying && pl.tracks.any { it.id == playback.currentTrack?.id }
                                                val isSaved = pl.name.lowercase() in savedPlaylistNames
                                                val collageUrls = pl.tracks.mapNotNull { it.artworkUrl.takeIf(String::isNotBlank) }.distinct().take(4)
                                                HorizontalMusicCard(
                                                    title = pl.name,
                                                    subtitle = "${pl.tracks.size} songs",
                                                    artworkUrl = pl.artworkUrl.ifBlank { collageUrls.firstOrNull().orEmpty() },
                                                    collageArtworkUrls = collageUrls,
                                                    isPlaying = isPlPlaying,
                                                    onClick = {
                                                        pl.tracks.firstOrNull()?.let { first -> onPlayCollection(first, pl.tracks) }
                                                    },
                                                    onPlayClick = if (pl.tracks.isNotEmpty()) {
                                                        { pl.tracks.firstOrNull()?.let { first -> onPlayCollection(first, pl.tracks) } }
                                                    } else null,
                                                    isPlaylistAdded = isSaved,
                                                    onAddToPlaylistClick = onSavePlaylist?.let { save -> { save(pl) } }
                                                )
                                            }
                                        }
                                    }
                                }

                                if (searchState.musicResults.isEmpty() &&
                                    searchState.artistResults.isEmpty() &&
                                    searchState.albumResults.isEmpty() &&
                                    searchState.playlistResults.isEmpty() &&
                                    !searchState.isLoading
                                ) {
                                    item(key = "empty_all") {
                                        EmptySearchResultNotice("No matches for \"${searchState.query}\"")
                                    }
                                }
                            }

                            SearchFilterChip.SONGS -> {
                                if (searchState.musicResults.isEmpty() && !searchState.isLoading) {
                                    item { EmptySearchResultNotice("No songs found for \"${searchState.query}\"") }
                                } else {
                                    items(searchState.musicResults, key = { "song_${it.id}" }) { tr ->
                                        TrackListRow(
                                            track = tr,
                                            isCurrent = playback.currentTrack?.id == tr.id,
                                            isPlaying = playback.isPlaying && playback.currentTrack?.id == tr.id,
                                            isLiked = tr.id in likedTrackIds,
                                            isDownloaded = tr.id in downloadedTrackIds,
                                            downloadProgress = activeDownloads[tr.id]?.progress,
                                            onClick = { onPlayTrack(tr, searchState.musicResults) },
                                            onToggleLike = { onToggleLike(tr) },
                                            onMoreClick = { onTrackMore(tr) }
                                        )
                                    }
                                }
                            }

                            SearchFilterChip.ARTISTS -> {
                                if (searchState.artistResults.isEmpty() && !searchState.isLoading) {
                                    item { EmptySearchResultNotice("No artists found for \"${searchState.query}\"") }
                                } else {
                                    items(searchState.artistResults, key = { "artist_${it.name.lowercase()}" }) { artist ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(SquircleShape(16.dp))
                                                .clickable { onPlayArtist(artist.name) }
                                                .padding(vertical = 6.dp, horizontal = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            ShadeArtwork(
                                                url = artist.artworkUrl,
                                                title = artist.name,
                                                size = 52.dp,
                                                cornerRadius = 26.dp
                                            )
                                            Spacer(Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(artist.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = tokens.fgPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(artist.subtitle, style = MaterialTheme.typography.bodySmall, color = tokens.fgSecondary)
                                            }
                                        }
                                    }
                                }
                            }

                            SearchFilterChip.ALBUMS -> {
                                if (searchState.albumResults.isEmpty() && !searchState.isLoading) {
                                    item { EmptySearchResultNotice("No albums found for \"${searchState.query}\"") }
                                } else {
                                    items(searchState.albumResults, key = { "alb_${it.title.lowercase()}" }) { album ->
                                        AlbumSearchRow(
                                            album = album,
                                            onClick = { album.tracks.firstOrNull()?.let { first -> onPlayCollection(first, album.tracks) } }
                                        )
                                    }
                                }
                            }

                            SearchFilterChip.PLAYLISTS -> {
                                if (searchState.playlistResults.isEmpty() && !searchState.isLoading) {
                                    item { EmptySearchResultNotice("No playlists found for \"${searchState.query}\"") }
                                } else {
                                    items(searchState.playlistResults, key = { "pl_${it.id}" }) { pl ->
                                        PlaylistSearchRow(
                                            playlist = pl,
                                            onClick = { pl.tracks.firstOrNull()?.let { first -> onPlayCollection(first, pl.tracks) } }
                                        )
                                    }
                                }
                            }

                            SearchFilterChip.DOWNLOADS -> {
                                if (searchState.downloadedResults.isEmpty()) {
                                    item { EmptySearchResultNotice("No downloaded songs match \"${searchState.query}\"") }
                                } else {
                                    items(searchState.downloadedResults, key = { "dl_${it.id}" }) { tr ->
                                        TrackListRow(
                                            track = tr,
                                            isCurrent = playback.currentTrack?.id == tr.id,
                                            isPlaying = playback.isPlaying && playback.currentTrack?.id == tr.id,
                                            isLiked = tr.id in likedTrackIds,
                                            isDownloaded = true,
                                            onClick = { onPlayTrack(tr, searchState.downloadedResults) },
                                            onToggleLike = { onToggleLike(tr) },
                                            onMoreClick = { onTrackMore(tr) }
                                        )
                                    }
                                }
                            }

                            SearchFilterChip.LOCAL -> {
                                if (searchState.localResults.isEmpty()) {
                                    item { EmptySearchResultNotice("No local files match \"${searchState.query}\"") }
                                } else {
                                    items(searchState.localResults, key = { "loc_${it.id}" }) { tr ->
                                        TrackListRow(
                                            track = tr,
                                            isCurrent = playback.currentTrack?.id == tr.id,
                                            isPlaying = playback.isPlaying && playback.currentTrack?.id == tr.id,
                                            isLiked = tr.id in likedTrackIds,
                                            isDownloaded = false,
                                            onClick = { onPlayTrack(tr, searchState.localResults) },
                                            onToggleLike = { onToggleLike(tr) },
                                            onMoreClick = { onTrackMore(tr) }
                                        )
                                    }
                                }
                            }

                            SearchFilterChip.LIKED -> {
                                if (searchState.likedResults.isEmpty()) {
                                    item { EmptySearchResultNotice("No favorite songs match \"${searchState.query}\"") }
                                } else {
                                    items(searchState.likedResults, key = { "lik_${it.id}" }) { tr ->
                                        TrackListRow(
                                            track = tr,
                                            isCurrent = playback.currentTrack?.id == tr.id,
                                            isPlaying = playback.isPlaying && playback.currentTrack?.id == tr.id,
                                            isLiked = true,
                                            isDownloaded = tr.id in downloadedTrackIds,
                                            onClick = { onPlayTrack(tr, searchState.likedResults) },
                                            onToggleLike = { onToggleLike(tr) },
                                            onMoreClick = { onTrackMore(tr) }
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

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            title = { Text("Clear search history?") },
            text = { Text("This removes all saved recent searches from this device.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearHistoryDialog = false
                        onClearHistory()
                    }
                ) {
                    Text("Clear all", color = tokens.statusError, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SuggestionRow(
    suggestion: SearchSuggestion,
    query: String,
    onClick: () -> Unit
) {
    val tokens = LocalShadeTokens.current
    val icon = when (suggestion.source) {
        SuggestionSource.HISTORY -> Icons.Rounded.History
        SuggestionSource.OFFLINE_ARTIST -> Icons.Rounded.Person
        SuggestionSource.PLAYLIST -> Icons.AutoMirrored.Rounded.QueueMusic
        SuggestionSource.OFFLINE_TRACK -> Icons.Rounded.MusicNote
    }
    val annotated = remember(suggestion.text, query) {
        buildAnnotatedString {
            val idx = suggestion.text.indexOf(query.trim(), ignoreCase = true)
            if (idx >= 0 && query.isNotBlank()) {
                val end = (idx + query.trim().length).coerceAtMost(suggestion.text.length)
                append(suggestion.text.substring(0, idx))
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = tokens.accent)) {
                    append(suggestion.text.substring(idx, end))
                }
                append(suggestion.text.substring(end))
            } else {
                append(suggestion.text)
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SquircleShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = tokens.fgSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = annotated,
                style = MaterialTheme.typography.bodyLarge,
                color = tokens.fgPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (suggestion.subtitle.isNotBlank()) {
                Text(
                    text = suggestion.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.fgTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun TopResultCard(
    track: Track,
    onPlay: () -> Unit,
    onMore: () -> Unit
) {
    val tokens = LocalShadeTokens.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SquircleShape(28.dp))
            .clickable(onClick = onPlay),
        shape = SquircleShape(28.dp),
        color = tokens.bgRaised,
        border = BorderStroke(1.dp, tokens.hairlineDefault)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ShadeArtwork(
                url = track.artworkUrl,
                title = track.title,
                size = 72.dp,
                cornerRadius = 16.dp,
                source = track.source
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "TOP RESULT",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    ),
                    color = tokens.accent
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = tokens.fgPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.fgSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                modifier = Modifier
                    .size(48.dp)
                    .clip(SquircleShape(16.dp))
                    .clickable(onClick = onPlay),
                shape = SquircleShape(16.dp),
                color = tokens.accent
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Play top result",
                        tint = tokens.onAccent,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeaderWithSeeAll(title: String, onSeeAll: () -> Unit) {
    val tokens = LocalShadeTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = tokens.fgPrimary
        )
        TextButton(onClick = onSeeAll) {
            Text("See all", color = tokens.accent, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ArtistSearchTile(artist: SearchArtistResult, onClick: () -> Unit) {
    val tokens = LocalShadeTokens.current
    Column(
        modifier = Modifier
            .width(88.dp)
            .clip(SquircleShape(14.dp))
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ShadeArtwork(
            url = artist.artworkUrl,
            title = artist.name,
            size = 76.dp,
            cornerRadius = 38.dp
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = artist.name,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = tokens.fgPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AlbumSearchRow(album: SearchAlbumResult, onClick: () -> Unit) {
    val tokens = LocalShadeTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SquircleShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ShadeArtwork(url = album.artworkUrl, title = album.title, size = 52.dp, cornerRadius = 12.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = album.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = tokens.fgPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val meta = listOfNotNull(
                album.artist.takeIf { it.isNotBlank() },
                album.releaseYear.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
            Text(
                text = meta.ifBlank { "${album.tracks.size} songs" },
                style = MaterialTheme.typography.bodySmall,
                color = tokens.fgSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PlaylistSearchRow(playlist: SearchPlaylistResult, onClick: () -> Unit) {
    val tokens = LocalShadeTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SquircleShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ShadeArtwork(url = playlist.artworkUrl, title = playlist.name, size = 52.dp, cornerRadius = 12.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = playlist.name,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = tokens.fgPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${playlist.owner} · ${playlist.tracks.size} songs",
                style = MaterialTheme.typography.bodySmall,
                color = tokens.fgSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun EmptySearchResultNotice(message: String) {
    val tokens = LocalShadeTokens.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 40.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = tokens.fgSecondary
        )
    }
}

@Composable
private fun GenreGradientCard(
    spec: GenreCardSpec,
    cardHeight: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(cardHeight)
            .clip(SquircleShape(22.dp))
            .clickable(onClick = onClick),
        shape = SquircleShape(22.dp),
        color = Color.Transparent
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        listOf(spec.startColor, spec.midColor, spec.endColor)
                    )
                )
        ) {
            Icon(
                imageVector = spec.icon,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.20f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(64.dp)
                    .offset(x = 12.dp, y = 10.dp)
                    .rotate(-18f)
            )
            Text(
                text = spec.title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(14.dp)
            )
        }
    }
}
