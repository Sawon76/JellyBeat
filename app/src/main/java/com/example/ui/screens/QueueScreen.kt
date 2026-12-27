package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import com.example.ui.theme.SquircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.audio.QueueItem
import com.example.audio.QueueSection
import com.example.audio.QueueState
import com.example.data.local.PlaylistEntity
import com.example.model.RepeatMode
import com.example.model.Track
import com.example.ui.components.ShadeArtwork
import com.example.ui.theme.LocalShadeTokens

private sealed interface QueueListEntry {
    val stableKey: String

    data class Header(
        override val stableKey: String,
        val title: String,
        val subtitle: String? = null
    ) : QueueListEntry

    data class RowItem(
        val queueIndex: Int,
        val item: QueueItem,
        val isCurrent: Boolean,
        val isHistory: Boolean
    ) : QueueListEntry {
        override val stableKey: String get() = item.queueItemId
    }
}

/**
 * Full-featured Queue Management screen used inside NowPlayingScreen (phone tab + tablet side pane)
 * and as a modal bottom sheet opened from MiniPlayerBar.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun QueueManagementPane(
    queueState: QueueState,
    isPlaying: Boolean,
    playlists: List<PlaylistEntity>,
    onJumpTo: (Int) -> Unit,
    onReorder: (Int, Int) -> Unit,
    onRemoveAt: (Int) -> Unit,
    onRemoveByIds: (Set<String>) -> Unit,
    onMoveIdsToTop: (Set<String>) -> Unit,
    onPlayNext: (Track) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onClearQueue: () -> Unit,
    onClearUpcoming: () -> Unit,
    onSaveQueueAsPlaylist: (name: String, includeCurrent: Boolean) -> Unit,
    onSaveSelectedToPlaylist: (playlistId: Long, playlistName: String, queueItemIds: Set<String>) -> Unit,
    onBrowseMusic: () -> Unit,
    modifier: Modifier = Modifier,
    useLightSurfaceColors: Boolean = false,
    transparentContainer: Boolean = false
) {
    val tokens = LocalShadeTokens.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val listState = rememberLazyListState()

    val primaryText = if (useLightSurfaceColors) tokens.fgPrimary else Color.White
    val secondaryText = if (useLightSurfaceColors) tokens.fgSecondary else Color.White.copy(alpha = 0.65f)
    val surfaceColor = if (useLightSurfaceColors) tokens.bgRaised.copy(alpha = 0.94f) else Color.White.copy(alpha = 0.08f)
    val borderColor = if (useLightSurfaceColors) tokens.hairlineDefault else Color.White.copy(alpha = 0.12f)

    var multiSelectMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showClearDialog by remember { mutableStateOf(false) }
    var showSaveQueueDialog by remember { mutableStateOf(false) }
    var showSaveSelectedPlaylistDialog by remember { mutableStateOf(false) }

    // Drag-and-drop state (60fps translationY + incremental index swaps)
    var draggingQueueItemId by remember { mutableStateOf<String?>(null) }
    var draggingQueueIndex by remember { mutableIntStateOf(-1) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val rowHeightPx = with(density) { 68.dp.toPx() }

    // Clear stale selections if items disappear
    LaunchedEffect(queueState.items) {
        if (selectedIds.isNotEmpty()) {
            val validIds = queueState.items.mapTo(HashSet()) { it.queueItemId }
            selectedIds = selectedIds.intersect(validIds)
            if (selectedIds.isEmpty() && queueState.items.isEmpty()) {
                multiSelectMode = false
            }
        }
    }

    // Build visually separated sections: History -> Now Playing -> Next in Queue -> Auto-Suggested / Up Next
    val entries = remember(queueState.items, queueState.currentIndex, queueState.sourceLabel) {
        buildList<QueueListEntry> {
            val items = queueState.items
            val curIdx = queueState.currentIndex
            if (items.isEmpty()) return@buildList

            if (curIdx > 0) {
                add(QueueListEntry.Header("hdr_history", "Previously Played", "$curIdx"))
                for (i in 0 until curIdx.coerceAtMost(items.size)) {
                    add(QueueListEntry.RowItem(i, items[i], isCurrent = false, isHistory = true))
                }
            }

            if (curIdx in items.indices) {
                add(QueueListEntry.Header("hdr_now", "Now Playing"))
                add(QueueListEntry.RowItem(curIdx, items[curIdx], isCurrent = true, isHistory = false))
            }

            val startUpcoming = (curIdx + 1).coerceAtLeast(0)
            var addedUserHeader = false
            var addedAutoHeader = false

            for (i in startUpcoming until items.size) {
                val item = items[i]
                val isUserSection = item.section == QueueSection.PLAY_NEXT || item.section == QueueSection.USER_QUEUE
                if (isUserSection) {
                    if (!addedUserHeader) {
                        val userCount = items.subList(startUpcoming, items.size).count {
                            it.section == QueueSection.PLAY_NEXT || it.section == QueueSection.USER_QUEUE
                        }
                        add(QueueListEntry.Header("hdr_next_user", "Next in Queue", "$userCount"))
                        addedUserHeader = true
                    }
                } else {
                    if (!addedAutoHeader) {
                        val restCount = items.subList(startUpcoming, items.size).count {
                            it.section == QueueSection.CONTEXT || it.section == QueueSection.AUTO_SUGGESTED
                        }
                        val autoTitle = if (item.section == QueueSection.AUTO_SUGGESTED) {
                            "Auto-Suggested · Up Next"
                        } else if (queueState.sourceLabel.isNotBlank()) {
                            "Up Next · ${queueState.sourceLabel}"
                        } else {
                            "Up Next"
                        }
                        add(QueueListEntry.Header("hdr_auto", autoTitle, "$restCount"))
                        addedAutoHeader = true
                    }
                }
                add(QueueListEntry.RowItem(i, item, isCurrent = false, isHistory = false))
            }
        }
    }

    // Auto-scroll to "Now Playing" whenever the active song changes (unless dragging)
    LaunchedEffect(queueState.currentIndex) {
        if (draggingQueueItemId == null && queueState.currentIndex in queueState.items.indices) {
            val nowHeaderIdx = entries.indexOfFirst { it.stableKey == "hdr_now" }
            if (nowHeaderIdx >= 0) {
                runCatching { listState.animateScrollToItem(nowHeaderIdx) }
            }
        }
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        shape = SquircleShape(24.dp),
        color = if (transparentContainer) Color.Transparent else surfaceColor,
        border = if (transparentContainer) null else BorderStroke(1.dp, borderColor)
    ) {
        if (queueState.items.isEmpty()) {
            // Empty queue state with Browse Music CTA
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = tokens.accent.copy(alpha = 0.16f),
                        modifier = Modifier.size(64.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                                contentDescription = null,
                                tint = tokens.accent,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                    Text(
                        text = "Your queue is empty",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = primaryText
                    )
                    Text(
                        text = "Pick a song, album, or playlist to start listening.",
                        style = MaterialTheme.typography.bodySmall,
                        color = secondaryText
                    )
                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = onBrowseMusic,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.accent,
                            contentColor = tokens.onAccent
                        )
                    ) {
                        Icon(Icons.Rounded.Explore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Browse music", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                // ---- Top Header: Title + Quick Controls ----
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = null,
                            tint = tokens.accent,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = "Queue",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = primaryText
                            )
                            Text(
                                text = "${queueState.items.size} songs",
                                style = MaterialTheme.typography.labelSmall,
                                color = secondaryText
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onToggleShuffle,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shuffle,
                                contentDescription = if (queueState.shuffleEnabled) "Shuffle on" else "Shuffle off",
                                tint = if (queueState.shuffleEnabled) tokens.accent else secondaryText,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = onCycleRepeat,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = if (queueState.repeatMode == RepeatMode.ONE) {
                                    Icons.Rounded.RepeatOne
                                } else {
                                    Icons.Rounded.Repeat
                                },
                                contentDescription = "Repeat mode: ${queueState.repeatMode.name}",
                                tint = if (queueState.repeatMode != RepeatMode.OFF) tokens.accent else secondaryText,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                multiSelectMode = !multiSelectMode
                                if (!multiSelectMode) selectedIds = emptySet()
                            },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = if (multiSelectMode) Icons.Rounded.Close else Icons.Rounded.SelectAll,
                                contentDescription = if (multiSelectMode) "Exit multi-select" else "Select multiple songs",
                                tint = if (multiSelectMode) tokens.accent else secondaryText,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = { showSaveQueueDialog = true },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Save,
                                contentDescription = "Save queue as playlist",
                                tint = secondaryText,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = { showClearDialog = true },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteSweep,
                                contentDescription = "Clear queue",
                                tint = secondaryText,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // ---- Multi-Select Contextual Action Bar ----
                AnimatedVisibility(visible = multiSelectMode) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        shape = SquircleShape(14.dp),
                        color = tokens.accent.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${selectedIds.size} selected",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = primaryText
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                IconButton(
                                    onClick = {
                                        if (selectedIds.isNotEmpty()) {
                                            onMoveIdsToTop(selectedIds)
                                            selectedIds = emptySet()
                                            multiSelectMode = false
                                        }
                                    },
                                    enabled = selectedIds.isNotEmpty()
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.VerticalAlignTop,
                                        contentDescription = "Move selected to top",
                                        tint = primaryText
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        if (selectedIds.isNotEmpty()) {
                                            showSaveSelectedPlaylistDialog = true
                                        }
                                    },
                                    enabled = selectedIds.isNotEmpty()
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                        contentDescription = "Save selected to playlist",
                                        tint = primaryText
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        if (selectedIds.isNotEmpty()) {
                                            onRemoveByIds(selectedIds)
                                            selectedIds = emptySet()
                                            multiSelectMode = false
                                        }
                                    },
                                    enabled = selectedIds.isNotEmpty()
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Remove selected",
                                        tint = Color(0xFFFF6B6B)
                                    )
                                }
                            }
                        }
                    }
                }

                // ---- Lazy Queue List (supports 1000+ songs smoothly) ----
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    itemsIndexed(
                        items = entries,
                        key = { _, entry -> entry.stableKey },
                        contentType = { _, entry -> if (entry is QueueListEntry.Header) "header" else "row" }
                    ) { _, entry ->
                        when (entry) {
                            is QueueListEntry.Header -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 8.dp, end = 8.dp, top = 10.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = entry.title.uppercase(),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.8.sp
                                        ),
                                        color = if (entry.stableKey == "hdr_now") tokens.accent else secondaryText
                                    )
                                    if (!entry.subtitle.isNullOrBlank()) {
                                        Text(
                                            text = entry.subtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = secondaryText.copy(alpha = 0.7f)
                                        )
                                    }
                                }
                            }

                            is QueueListEntry.RowItem -> {
                                val item = entry.item
                                val isDragged = draggingQueueItemId == item.queueItemId
                                val isSelected = item.queueItemId in selectedIds

                                val currentMultiSelectMode by rememberUpdatedState(multiSelectMode)
                                val currentOnRemoveByIds by rememberUpdatedState(onRemoveByIds)
                                val dismissState = rememberSwipeToDismissBoxState(
                                    confirmValueChange = { value ->
                                        value == SwipeToDismissBoxValue.EndToStart && !currentMultiSelectMode
                                    }
                                )

                                LaunchedEffect(dismissState.currentValue, item.queueItemId) {
                                    if (dismissState.currentValue == SwipeToDismissBoxValue.EndToStart && !currentMultiSelectMode) {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        currentOnRemoveByIds(setOf(item.queueItemId))
                                        // Safety reset in case removal is rejected so a ghost delete row can never remain stuck
                                        dismissState.snapTo(SwipeToDismissBoxValue.Settled)
                                    }
                                }

                                SwipeToDismissBox(
                                    state = dismissState,
                                    enableDismissFromStartToEnd = false,
                                    enableDismissFromEndToStart = !multiSelectMode && draggingQueueItemId == null,
                                    modifier = Modifier
                                        .zIndex(if (isDragged) 2f else 0f)
                                        .graphicsLayer {
                                            if (isDragged) {
                                                translationY = dragOffsetY
                                                scaleX = 1.02f
                                                scaleY = 1.02f
                                                shadowElevation = 12f
                                            }
                                        },
                                    backgroundContent = {
                                        val isSwipingLeft = dismissState.dismissDirection == SwipeToDismissBoxValue.EndToStart
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(SquircleShape(14.dp))
                                                .background(Color.Transparent)
                                                .padding(horizontal = 20.dp),
                                            contentAlignment = Alignment.CenterEnd
                                        ) {
                                            if (isSwipingLeft) {
                                                Icon(
                                                    imageVector = Icons.Rounded.DeleteOutline,
                                                    contentDescription = "Remove from queue",
                                                    tint = secondaryText
                                                )
                                            }
                                        }
                                    }
                                ) {
                                    QueueTrackRow(
                                        entry = entry,
                                        totalCount = queueState.items.size,
                                        isPlaying = isPlaying,
                                        isSelected = isSelected,
                                        multiSelectMode = multiSelectMode,
                                        isDragged = isDragged,
                                        primaryText = primaryText,
                                        secondaryText = secondaryText,
                                        accentColor = tokens.accent,
                                        onTap = {
                                            if (multiSelectMode) {
                                                selectedIds = if (isSelected) {
                                                    selectedIds - item.queueItemId
                                                } else {
                                                    selectedIds + item.queueItemId
                                                }
                                            } else if (!item.isUnavailable) {
                                                onJumpTo(entry.queueIndex)
                                            }
                                        },
                                        onStartDrag = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            draggingQueueItemId = item.queueItemId
                                            draggingQueueIndex = entry.queueIndex
                                            dragOffsetY = 0f
                                        },
                                        onDragDelta = { deltaY ->
                                            if (draggingQueueItemId != item.queueItemId) return@QueueTrackRow
                                            dragOffsetY += deltaY
                                            val steps = (dragOffsetY / rowHeightPx).toInt()
                                            if (steps != 0) {
                                                val target = (draggingQueueIndex + steps)
                                                    .coerceIn(0, queueState.items.lastIndex)
                                                if (target != draggingQueueIndex) {
                                                    onReorder(draggingQueueIndex, target)
                                                    draggingQueueIndex = target
                                                    dragOffsetY -= steps * rowHeightPx
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                }
                                            }
                                        },
                                        onEndDrag = {
                                            draggingQueueItemId = null
                                            draggingQueueIndex = -1
                                            dragOffsetY = 0f
                                        },
                                        onMoveUp = {
                                            if (entry.queueIndex > 0) {
                                                onReorder(entry.queueIndex, entry.queueIndex - 1)
                                            }
                                        },
                                        onMoveDown = {
                                            if (entry.queueIndex < queueState.items.lastIndex) {
                                                onReorder(entry.queueIndex, entry.queueIndex + 1)
                                            }
                                        },
                                        onPlayNext = { onPlayNext(item.track) },
                                        onRemove = { onRemoveAt(entry.queueIndex) },
                                        onEnterMultiSelect = {
                                            multiSelectMode = true
                                            selectedIds = setOf(item.queueItemId)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // ---- Clear Queue Confirmation Dialog ----
    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Clear Queue?") },
            text = {
                Text("Choose whether to clear only upcoming songs or the entire queue (the currently playing song will keep playing).")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        onClearQueue()
                    }
                ) {
                    Text("Clear all", color = Color(0xFFFF6B6B), fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            showClearDialog = false
                            onClearUpcoming()
                        }
                    ) {
                        Text("Clear upcoming")
                    }
                    TextButton(onClick = { showClearDialog = false }) {
                        Text("Cancel")
                    }
                }
            }
        )
    }

    // ---- Save Queue As Playlist Dialog ----
    if (showSaveQueueDialog) {
        var playlistName by remember { mutableStateOf("My Queue") }
        var includeCurrent by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { showSaveQueueDialog = false },
            title = { Text("Save Queue as Playlist") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = playlistName,
                        onValueChange = { if (it.length <= 80) playlistName = it },
                        label = { Text("Playlist name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { includeCurrent = !includeCurrent }
                    ) {
                        Checkbox(
                            checked = includeCurrent,
                            onCheckedChange = { includeCurrent = it }
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Include currently playing song", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (playlistName.isNotBlank()) {
                            onSaveQueueAsPlaylist(playlistName.trim(), includeCurrent)
                            showSaveQueueDialog = false
                        }
                    },
                    enabled = playlistName.isNotBlank()
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveQueueDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // ---- Save Selected Multi-Select Items to Existing Playlist Dialog ----
    if (showSaveSelectedPlaylistDialog) {
        AlertDialog(
            onDismissRequest = { showSaveSelectedPlaylistDialog = false },
            title = { Text("Add ${selectedIds.size} songs to playlist") },
            text = {
                if (playlists.isEmpty()) {
                    Text("No playlists yet. Create one in your Library or use Save Queue as Playlist.")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        playlists.forEach { pl ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(SquircleShape(10.dp))
                                    .clickable {
                                        onSaveSelectedToPlaylist(pl.id, pl.name, selectedIds)
                                        selectedIds = emptySet()
                                        multiSelectMode = false
                                        showSaveSelectedPlaylistDialog = false
                                    },
                                color = tokens.bgOverlay
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null, tint = tokens.accent)
                                    Spacer(Modifier.width(10.dp))
                                    Text(pl.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showSaveSelectedPlaylistDialog = false }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
private fun QueueTrackRow(
    entry: QueueListEntry.RowItem,
    totalCount: Int,
    isPlaying: Boolean,
    isSelected: Boolean,
    multiSelectMode: Boolean,
    isDragged: Boolean,
    primaryText: Color,
    secondaryText: Color,
    accentColor: Color,
    onTap: () -> Unit,
    onStartDrag: () -> Unit,
    onDragDelta: (Float) -> Unit,
    onEndDrag: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onPlayNext: () -> Unit,
    onRemove: () -> Unit,
    onEnterMultiSelect: () -> Unit
) {
    val item = entry.item
    val track = item.track
    var menuExpanded by remember { mutableStateOf(false) }

    val rowBg = when {
        isDragged -> accentColor.copy(alpha = 0.24f)
        isSelected -> accentColor.copy(alpha = 0.20f)
        entry.isCurrent -> accentColor.copy(alpha = 0.16f)
        else -> Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SquircleShape(14.dp))
            .background(rowBg)
            .alpha(if (item.isUnavailable) 0.45f else if (entry.isHistory) 0.72f else 1f)
            .clickable(onClick = onTap)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (multiSelectMode) {
            Icon(
                imageVector = if (isSelected) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                contentDescription = if (isSelected) "Selected" else "Not selected",
                tint = if (isSelected) accentColor else secondaryText,
                modifier = Modifier
                    .padding(end = 8.dp)
                    .size(22.dp)
            )
        } else {
            // Drag Handle (60fps pointer drag with generous touch target)
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .semantics { contentDescription = "Reorder ${track.title}" }
                    .pointerInput(item.queueItemId) {
                        detectDragGestures(
                            onDragStart = { onStartDrag() },
                            onDragEnd = { onEndDrag() },
                            onDragCancel = { onEndDrag() },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                onDragDelta(dragAmount.y)
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.DragHandle,
                    contentDescription = "Drag to reorder",
                    tint = if (isDragged) accentColor else secondaryText.copy(alpha = 0.6f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // Thumbnail with animated equalizer overlay when currently playing
        Box(modifier = Modifier.size(46.dp)) {
            ShadeArtwork(
                url = track.artworkUrl,
                title = track.title,
                size = 46.dp,
                cornerRadius = 10.dp,
                source = track.source
            )
            if (entry.isCurrent) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clip(SquircleShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.48f)),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedEqualizerBars(
                        isPlaying = isPlaying,
                        barColor = accentColor
                    )
                }
            }
        }

        Spacer(Modifier.width(10.dp))

        // Title + Artist + Section/Unavailable badge
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = if (entry.isCurrent) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = if (entry.isCurrent) accentColor else primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (item.isUnavailable) {
                    Surface(
                        shape = SquircleShape(6.dp),
                        color = Color(0xFFFF6B6B).copy(alpha = 0.2f)
                    ) {
                        Text(
                            text = "Unavailable",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = Color(0xFFFF8A80),
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                } else if (!entry.isCurrent && !entry.isHistory && item.section == QueueSection.PLAY_NEXT) {
                    Surface(
                        shape = SquircleShape(6.dp),
                        color = accentColor.copy(alpha = 0.2f)
                    ) {
                        Text(
                            text = "Next",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = accentColor,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
            }
            Text(
                text = track.artist,
                style = MaterialTheme.typography.bodySmall,
                color = secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Duration
        if (track.durationMs > 0L) {
            Text(
                text = formatQueueDuration(track.durationMs),
                style = MaterialTheme.typography.labelSmall,
                color = secondaryText.copy(alpha = 0.78f),
                modifier = Modifier.padding(horizontal = 6.dp)
            )
        }

        // Overflow menu (includes accessible Move Up / Move Down alternatives to drag)
        if (!multiSelectMode) {
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "More options for ${track.title}",
                        tint = secondaryText,
                        modifier = Modifier.size(18.dp)
                    )
                }
                val tokens = LocalShadeTokens.current
                val menuBg = if (tokens.isDark) tokens.accentBackground.bgTop else tokens.bgOverlay
                val menuBorder = if (tokens.isDark) Color.White.copy(alpha = 0.14f) else tokens.hairlineDefault
                val iconBadgeBg = if (tokens.isDark) Color.White.copy(alpha = 0.08f) else tokens.bgElevated
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    shape = SquircleShape(20.dp),
                    containerColor = menuBg,
                    tonalElevation = 0.dp,
                    shadowElevation = if (tokens.isDark) 10.dp else 4.dp,
                    border = BorderStroke(1.dp, menuBorder)
                ) {
                    if (!entry.isCurrent) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "Play next",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = tokens.fgPrimary
                                )
                            },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(SquircleShape(8.dp))
                                        .background(tokens.accent.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Rounded.QueuePlayNext,
                                        contentDescription = null,
                                        tint = tokens.accent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            },
                            onClick = { menuExpanded = false; onPlayNext() }
                        )
                    }
                    if (entry.queueIndex > 0) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "Move up",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = tokens.fgPrimary
                                )
                            },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(SquircleShape(8.dp))
                                        .background(iconBadgeBg),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Rounded.ArrowUpward,
                                        contentDescription = null,
                                        tint = tokens.fgPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            },
                            onClick = { menuExpanded = false; onMoveUp() }
                        )
                    }
                    if (entry.queueIndex < totalCount - 1) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "Move down",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = tokens.fgPrimary
                                )
                            },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(SquircleShape(8.dp))
                                        .background(iconBadgeBg),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Rounded.ArrowDownward,
                                        contentDescription = null,
                                        tint = tokens.fgPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            },
                            onClick = { menuExpanded = false; onMoveDown() }
                        )
                    }
                    DropdownMenuItem(
                        text = {
                            Text(
                                "Select multiple",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = tokens.fgPrimary
                            )
                        },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(SquircleShape(8.dp))
                                    .background(iconBadgeBg),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = tokens.fgPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        },
                        onClick = { menuExpanded = false; onEnterMultiSelect() }
                    )
                    androidx.compose.material3.HorizontalDivider(
                        color = menuBorder,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                "Remove from queue",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = tokens.statusError
                            )
                        },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(SquircleShape(8.dp))
                                    .background(tokens.statusError.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    tint = tokens.statusError,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        },
                        onClick = { menuExpanded = false; onRemove() }
                    )
                }
            }
        }
    }
}

@Composable
private fun AnimatedEqualizerBars(
    isPlaying: Boolean,
    barColor: Color
) {
    val transition = rememberInfiniteTransition(label = "eq_bars")
    val bar1 by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(420, easing = LinearEasing), AnimRepeatMode.Reverse),
        label = "b1"
    )
    val bar2 by transition.animateFloat(
        initialValue = 0.9f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(tween(340, easing = LinearEasing), AnimRepeatMode.Reverse),
        label = "b2"
    )
    val bar3 by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(480, easing = LinearEasing), AnimRepeatMode.Reverse),
        label = "b3"
    )
    val heights = if (isPlaying) listOf(bar1, bar2, bar3) else listOf(0.35f, 0.55f, 0.35f)
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.Bottom,
        modifier = Modifier.height(16.dp)
    ) {
        heights.forEach { frac ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height((16f * frac).dp)
                    .clip(SquircleShape(2.dp))
                    .background(barColor)
            )
        }
    }
}

private fun formatQueueDuration(durationMs: Long): String {
    val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}
