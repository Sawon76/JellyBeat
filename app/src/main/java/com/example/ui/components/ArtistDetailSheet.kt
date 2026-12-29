package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.audio.PlaybackUiState
import com.example.data.remote.DownloadTaskState
import com.example.model.Track
import com.example.ui.ArtistDetailUiState
import com.example.ui.theme.LocalShadeTokens
import com.example.ui.theme.SquircleShape

/**
 * Playlist-style sheet/dialog displaying an artist's songs with Play/Pause, Shuffle, Queue actions,
 * and a button to add or remove the artist from the user's chosen favorite artists list.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtistDetailSheet(
    state: ArtistDetailUiState,
    isFavoriteArtist: Boolean,
    playback: PlaybackUiState,
    likedTrackIds: Set<String>,
    downloadedTrackIds: Set<String>,
    activeDownloads: Map<String, DownloadTaskState>,
    onDismiss: () -> Unit,
    onToggleFavoriteArtist: () -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onTogglePlayPause: () -> Unit,
    onPlayNextAll: (List<Track>, String) -> Unit,
    onAddAllToQueue: (List<Track>, String) -> Unit,
    onToggleLike: (Track) -> Unit,
    onTrackMore: (Track) -> Unit
) {
    val tokens = LocalShadeTokens.current
    val forestPalette = LocalLargeScreenForestPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val isTabletSheet = screenWidthDp >= 600

    val tracks = state.tracks
    val isArtistCurrent = tracks.any { it.id == playback.currentTrack?.id }
    val isArtistPlaying = isArtistCurrent && playback.isPlaying

    val popupAccent = forestPalette?.sageAccent ?: tokens.accent
    val popupOnAccent = forestPalette?.onPlayButton ?: tokens.onAccent
    val popupTitleColor = forestPalette?.titleText ?: tokens.fgPrimary
    val popupSecondaryColor = forestPalette?.secondaryText ?: tokens.fgSecondary
    val popupActionBg = forestPalette?.glassSurfaceElevated
        ?: if (tokens.isDark) Color.White.copy(alpha = 0.08f) else tokens.bgOverlay
    val popupActionBorder = forestPalette?.glassBorder
        ?: if (tokens.isDark) Color.White.copy(alpha = 0.14f) else tokens.hairlineDefault

    val content: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = if (forestPalette != null) 20.dp else 14.dp)
        ) {
            if (forestPalette == null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(bottom = 14.dp)
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(tokens.fgTertiary.copy(alpha = 0.36f))
                )
            }

            // Artist Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                ShadeArtwork(
                    url = state.artworkUrl,
                    title = state.artistName,
                    size = if (forestPalette != null) 78.dp else 72.dp,
                    cornerRadius = 39.dp,
                    modifier = Modifier.border(1.dp, popupActionBorder, CircleShape)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.artistName,
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontFamily = if (forestPalette != null) FontFamily.Serif else MaterialTheme.typography.headlineSmall.fontFamily,
                            fontWeight = if (forestPalette != null) FontWeight.Normal else FontWeight.Bold,
                            fontSize = if (forestPalette != null) 24.sp else MaterialTheme.typography.headlineSmall.fontSize
                        ),
                        color = popupTitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = when {
                            state.isLoading && tracks.isEmpty() -> "Loading songs..."
                            else -> "${tracks.size} ${if (tracks.size == 1) "song" else "songs"}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = popupSecondaryColor,
                        maxLines = 1
                    )
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onToggleFavoriteArtist)
                            .testTag("artist_toggle_favorite_button"),
                        shape = CircleShape,
                        color = if (isFavoriteArtist) {
                            forestPalette?.sageAccentSoft ?: tokens.accent.copy(alpha = 0.16f)
                        } else {
                            popupActionBg
                        },
                        border = BorderStroke(
                            1.dp,
                            if (isFavoriteArtist) {
                                forestPalette?.glassBorderActive ?: tokens.accent.copy(alpha = 0.55f)
                            } else {
                                popupActionBorder
                            }
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = if (isFavoriteArtist) Icons.Rounded.Check else Icons.Rounded.Add,
                                contentDescription = null,
                                tint = if (isFavoriteArtist) popupAccent else popupTitleColor,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (isFavoriteArtist) "Added · Remove" else "Add artist",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isFavoriteArtist) popupAccent else popupTitleColor,
                                maxLines = 1
                            )
                        }
                    }
                }
                if (forestPalette != null) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = popupSecondaryColor
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // Playlist-style action controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        if (isArtistCurrent) {
                            onTogglePlayPause()
                        } else if (tracks.isNotEmpty()) {
                            onPlayTrack(tracks.first(), tracks)
                        }
                    },
                    enabled = tracks.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = popupAccent,
                        contentColor = popupOnAccent
                    ),
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                ) {
                    Icon(
                        imageVector = if (isArtistPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isArtistPlaying) "Pause" else "Play",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                @Composable
                fun ArtistActionCircle(
                    onClick: () -> Unit,
                    enabled: Boolean = true,
                    icon: @Composable () -> Unit
                ) {
                    Surface(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .clickable(enabled = enabled, onClick = onClick),
                        shape = CircleShape,
                        color = popupActionBg,
                        border = BorderStroke(1.dp, popupActionBorder)
                    ) {
                        Box(contentAlignment = Alignment.Center) { icon() }
                    }
                }

                ArtistActionCircle(
                    enabled = tracks.isNotEmpty(),
                    onClick = {
                        if (tracks.isNotEmpty()) {
                            val sh = tracks.shuffled()
                            onPlayTrack(sh.first(), sh)
                        }
                    }
                ) {
                    Icon(
                        Icons.Rounded.Shuffle,
                        contentDescription = "Shuffle ${state.artistName}",
                        tint = if (tracks.isNotEmpty()) popupTitleColor else tokens.fgTertiary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                ArtistActionCircle(
                    enabled = tracks.isNotEmpty(),
                    onClick = { if (tracks.isNotEmpty()) onPlayNextAll(tracks, state.artistName) }
                ) {
                    Icon(
                        Icons.Rounded.QueuePlayNext,
                        contentDescription = "Play next",
                        tint = if (tracks.isNotEmpty()) popupTitleColor else tokens.fgTertiary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                ArtistActionCircle(
                    enabled = tracks.isNotEmpty(),
                    onClick = { if (tracks.isNotEmpty()) onAddAllToQueue(tracks, state.artistName) }
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.QueueMusic,
                        contentDescription = "Add to queue",
                        tint = if (tracks.isNotEmpty()) popupTitleColor else tokens.fgTertiary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = tokens.hairlineSubtle)

            when {
                state.isLoading && tracks.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = popupAccent)
                    }
                }

                tracks.isEmpty() -> {
                    Text(
                        text = state.errorMessage ?: "No songs found for ${state.artistName}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.fgTertiary,
                        modifier = Modifier.padding(vertical = 28.dp)
                    )
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (isTabletSheet) 440.dp else 360.dp),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    ) {
                        items(tracks, key = { "artist_detail_${it.id}" }) { tr ->
                            val isCurrent = playback.currentTrack?.id == tr.id
                            TrackListRow(
                                track = tr,
                                isCurrent = isCurrent,
                                isPlaying = playback.isPlaying,
                                isLiked = tr.id in likedTrackIds,
                                isDownloaded = tr.id in downloadedTrackIds,
                                downloadProgress = activeDownloads[tr.id]?.progress,
                                onClick = {
                                    if (isCurrent) onTogglePlayPause() else onPlayTrack(tr, tracks)
                                },
                                onToggleLike = { onToggleLike(tr) },
                                onMoreClick = { onTrackMore(tr) }
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }

    if (forestPalette != null) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth(0.92f)
                    .heightIn(max = 660.dp),
                shape = SquircleShape(28.dp),
                color = forestPalette.bgTop,
                border = BorderStroke(1.dp, forestPalette.glassBorder),
                shadowElevation = 22.dp
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(forestPalette.bgTop, forestPalette.bgMid, forestPalette.bgBottom)
                            )
                        )
                ) {
                    content()
                }
            }
        }
    } else {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            sheetMaxWidth = if (screenWidthDp >= 760) 860.dp else 640.dp,
            shape = SquircleShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = tokens.accentBackground.bgBottom,
            contentColor = tokens.fgPrimary,
            dragHandle = null
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                tokens.accentBackground.bgTop,
                                tokens.accentBackground.bgMid,
                                tokens.accentBackground.bgBottom
                            )
                        )
                    )
                    .navigationBarsPadding()
            ) {
                content()
            }
        }
    }
}
