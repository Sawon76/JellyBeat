package com.example.ui.components

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.audio.ShortSongFilter
import com.example.data.local.PlaylistEntity
import com.example.model.Track
import com.example.share.EncryptedShortLinkShare
import com.example.share.JellyBeatPlaylistShare
import com.example.share.PlaylistShareMatcher
import com.example.ui.theme.LocalShadeTokens
import com.example.ui.theme.SquircleShape
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

/**
 * Offline "Share with JellyBeat friends" bottom sheet for exporting a playlist via:
 *  A) `.jellybeat` gzip file (FileProvider share or Save to device)
 *  B) `JB1:` copy-paste share code (with automatic multi-part splitting for large playlists)
 *  C) Offline ZXing QR code (when <= [JellyBeatPlaylistShare.MAX_QR_TRACKS] and payload fits)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareJellyBeatPlaylistSheet(
    playlistName: String,
    description: String,
    tracks: List<Track>,
    userName: String,
    onDismiss: () -> Unit
) {
    val tokens = LocalShadeTokens.current
    val forestPalette = LocalLargeScreenForestPalette.current
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var includeMyName by remember { mutableStateOf(false) }
    var showQrCode by remember { mutableStateOf(false) }

    val payload = remember(playlistName, description, tracks, includeMyName, userName) {
        JellyBeatPlaylistShare.buildPayload(
            name = playlistName,
            description = description,
            tracks = tracks,
            includeSharerName = includeMyName,
            sharerName = userName
        )
    }
    val codeParts = remember(payload) { JellyBeatPlaylistShare.encodeToShareCodeParts(payload) }
    val offlineShareLink = remember(payload) { JellyBeatPlaylistShare.encodeToShareLink(payload) }
    val offlineQrEligible = remember(payload) { JellyBeatPlaylistShare.canEncodeAsQr(payload) }

    var encryptedShortLink by remember(payload) { mutableStateOf<String?>(null) }
    var isCreatingShortLink by remember(payload) { mutableStateOf(true) }
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(payload) {
        isCreatingShortLink = true
        encryptedShortLink = EncryptedShortLinkShare.createShortLink(context, payload).getOrNull()
        isCreatingShortLink = false
    }

    val effectiveShareLink = encryptedShortLink ?: offlineShareLink
    val qrEligible = encryptedShortLink != null || offlineQrEligible || isCreatingShortLink

    LaunchedEffect(showQrCode, payload, encryptedShortLink, isCreatingShortLink, offlineShareLink) {
        if (showQrCode && !isCreatingShortLink) {
            qrBitmap = withContext(Dispatchers.Default) {
                val qrContent = encryptedShortLink
                    ?: offlineShareLink?.takeIf { it.length <= JellyBeatPlaylistShare.MAX_QR_CHARS }
                    ?: if (offlineQrEligible) JellyBeatPlaylistShare.encodeToShareCode(payload) else null
                qrContent?.let { JellyBeatPlaylistShare.generateQrBitmap(it, sizePx = 720) }
            }
        } else if (showQrCode && isCreatingShortLink) {
            qrBitmap = null
        }
    }

    val safeFileName = remember(payload.name) {
        payload.name
            .replace(Regex("""[^\p{L}\p{N}\-_ ]"""), "")
            .trim()
            .replace(Regex("""\s+"""), "_")
            .take(40)
            .ifBlank { "playlist" } + ".${JellyBeatPlaylistShare.FILE_EXTENSION}"
    }

    val saveFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(JellyBeatPlaylistShare.MIME_TYPE)
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                val bytes = JellyBeatPlaylistShare.encodeToGzipBytes(payload)
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                Toast.makeText(context, "Saved $safeFileName", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(context, "Could not save playlist file", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val cardFill = forestPalette?.glassSurfaceElevated
        ?: if (tokens.isDark) Color.White.copy(alpha = 0.05f) else tokens.bgOverlay
    val cardBorder = forestPalette?.glassBorder
        ?: if (tokens.isDark) Color.White.copy(alpha = 0.11f) else tokens.hairlineDefault
    val titleColor = forestPalette?.titleText ?: tokens.fgPrimary
    val secondaryColor = forestPalette?.secondaryText ?: tokens.fgSecondary
    val tertiaryColor = forestPalette?.tertiaryText ?: tokens.fgTertiary
    val accentColor = forestPalette?.sageAccent ?: tokens.accent
    val onAccentColor = forestPalette?.onPlayButton ?: tokens.onAccent

    val shareContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = if (forestPalette != null) 20.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (forestPalette == null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(bottom = 4.dp)
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(tokens.fgTertiary.copy(alpha = 0.36f))
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PlaylistCoverBanner(
                    tracks = tracks,
                    modifier = Modifier
                        .size(50.dp)
                        .border(1.dp, cardBorder, SquircleShape(14.dp)),
                    cornerRadius = 14.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Share with JellyBeat friends",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = titleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${payload.name} · ${payload.tracks.size} songs · Offline metadata only",
                        style = MaterialTheme.typography.bodySmall,
                        color = secondaryColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val closeInteraction = remember { MutableInteractionSource() }
                Surface(
                    modifier = Modifier
                        .size(36.dp)
                        .tactilePressScale(closeInteraction)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = closeInteraction,
                            indication = null,
                            onClick = onDismiss
                        ),
                    shape = CircleShape,
                    color = cardFill,
                    border = BorderStroke(1.dp, cardBorder)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = secondaryColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Privacy note: default-OFF toggle for sharer name
            Surface(
                shape = SquircleShape(16.dp),
                color = cardFill,
                border = BorderStroke(1.dp, cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Include my name",
                            style = MaterialTheme.typography.titleSmall,
                            color = titleColor
                        )
                        Text(
                            text = "Shares titles, artists, albums & durations only.",
                            style = MaterialTheme.typography.bodySmall,
                            color = tertiaryColor
                        )
                    }
                    LiquidGlassToggle(
                        checked = includeMyName,
                        onCheckedChange = { includeMyName = it },
                        checkedTrackColor = accentColor
                    )
                }
            }

            if (showQrCode && qrEligible) {
                Surface(
                    shape = SquircleShape(18.dp),
                    color = Color.White,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val bmp = qrBitmap
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Playlist QR Code",
                                modifier = Modifier.size(220.dp)
                            )
                            Text(
                                text = if (encryptedShortLink != null) {
                                    "Fixed-size encrypted QR · Key stays in #fragment"
                                } else {
                                    "Offline QR code (no internet connection)"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF4A4A4F)
                            )
                        } else {
                            Box(
                                modifier = Modifier.size(220.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = accentColor)
                            }
                            Text(
                                text = "Generating fixed-size encrypted QR...",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF4A4A4F)
                            )
                        }
                    }
                }
                OutlinedButton(
                    onClick = { showQrCode = false },
                    shape = CircleShape,
                    border = BorderStroke(1.dp, cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                ) {
                    Text("Back to Share Options", color = titleColor)
                }
            } else {
                // D) Tap-to-open Share Link (fixed-size encrypted short link, with offline fallback)
                if (effectiveShareLink != null || isCreatingShortLink) {
                    val linkSubtitle = when {
                        encryptedShortLink != null ->
                            "Fixed-size encrypted link (key stays in #fragment · 30-day link)"
                        isCreatingShortLink ->
                            "Generating fixed-size encrypted link..."
                        else ->
                            "Offline https link (payload stays in #fragment, never sent to a server)"
                    }
                    ShareMethodButton(
                        icon = Icons.Rounded.Link,
                        title = "Share link",
                        subtitle = linkSubtitle,
                        onClick = {
                            val linkToShare = effectiveShareLink
                            if (linkToShare == null) {
                                Toast.makeText(context, "Still generating link, please try again.", Toast.LENGTH_SHORT).show()
                                return@ShareMethodButton
                            }
                            val msg = JellyBeatPlaylistShare.formatShareLinkMessage(payload, linkToShare)
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, payload.name)
                                putExtra(Intent.EXTRA_TEXT, msg)
                            }
                            context.startActivity(Intent.createChooser(intent, "Share playlist link"))
                        }
                    )
                } else {
                    Text(
                        text = "Offline and too large for an inline link — share as a .jellybeat file or code instead.",
                        style = MaterialTheme.typography.bodySmall,
                        color = tertiaryColor
                    )
                }

                // A) .jellybeat file
                ShareMethodButton(
                    icon = Icons.Rounded.Description,
                    title = "Share as .jellybeat file",
                    subtitle = "Best for any playlist size · Works offline via WhatsApp, Telegram, Gmail",
                    onClick = {
                        runCatching {
                            val intent = JellyBeatPlaylistShare.createShareFileIntent(context, payload)
                            context.startActivity(Intent.createChooser(intent, "Share ${payload.name}"))
                        }.onFailure {
                            Toast.makeText(context, "Could not create share file", Toast.LENGTH_SHORT).show()
                        }
                    }
                )
                ShareMethodButton(
                    icon = Icons.Rounded.SaveAlt,
                    title = "Save .jellybeat to device",
                    subtitle = "Save offline copy using the system file picker",
                    onClick = { saveFileLauncher.launch(safeFileName) }
                )

                // B) Share code (JB1:...) — pill CTAs matching Playlist Detail sheet
                val partNote = if (codeParts.size > 1) {
                    "Splits into ${codeParts.size} parts for chat apps"
                } else {
                    "Copy & paste text code (${codeParts.first().length} chars)"
                }
                val copyInteraction = remember { MutableInteractionSource() }
                val shareTextInteraction = remember { MutableInteractionSource() }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val combined = codeParts.joinToString("\n\n")
                            cm.setPrimaryClip(ClipData.newPlainText("JellyBeat Playlist Code", combined))
                            Toast.makeText(
                                context,
                                if (codeParts.size > 1) "Copied ${codeParts.size}-part share code" else "Share code copied",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        interactionSource = copyInteraction,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accentColor,
                            contentColor = onAccentColor
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .tactilePressScale(copyInteraction)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy Code", style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = {
                            val msg = codeParts.joinToString("\n\n") { part ->
                                JellyBeatPlaylistShare.formatShareTextMessage(payload, part)
                            }
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, payload.name)
                                putExtra(Intent.EXTRA_TEXT, msg)
                            }
                            context.startActivity(Intent.createChooser(intent, "Share playlist code"))
                        },
                        interactionSource = shareTextInteraction,
                        shape = CircleShape,
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = cardFill,
                            contentColor = titleColor
                        ),
                        border = BorderStroke(1.dp, cardBorder),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .tactilePressScale(shareTextInteraction)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, tint = titleColor, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share Text", style = MaterialTheme.typography.labelLarge, color = titleColor)
                    }
                }
                Text(
                    text = partNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = tertiaryColor
                )

                // C) QR code (fixed-size encrypted QR works for any playlist size!)
                if (qrEligible) {
                    val qrSubtitle = when {
                        encryptedShortLink != null -> "Fixed-size encrypted QR · Scans instantly for any playlist size"
                        isCreatingShortLink -> "Preparing fixed-size encrypted QR..."
                        else -> "In-person offline sharing (up to ${JellyBeatPlaylistShare.MAX_QR_TRACKS} songs)"
                    }
                    ShareMethodButton(
                        icon = Icons.Rounded.QrCode2,
                        title = "Show QR code",
                        subtitle = qrSubtitle,
                        onClick = { showQrCode = true }
                    )
                } else {
                    Text(
                        text = "Offline QR is hidden for playlists over ${JellyBeatPlaylistShare.MAX_QR_TRACKS} songs. Connect to the internet for a fixed-size encrypted QR, or use a .jellybeat file.",
                        style = MaterialTheme.typography.bodySmall,
                        color = tertiaryColor
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
        }
    }

    if (forestPalette != null) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(max = 500.dp)
                    .fillMaxWidth(0.90f)
                    .heightIn(max = 660.dp),
                shape = SquircleShape(28.dp),
                color = forestPalette.bgTop,
                border = BorderStroke(1.dp, forestPalette.glassBorder),
                shadowElevation = 20.dp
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
                    shareContent()
                }
            }
        }
    } else {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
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
                shareContent()
            }
        }
    }
}

@Composable
private fun ShareMethodButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val tokens = LocalShadeTokens.current
    val forestPalette = LocalLargeScreenForestPalette.current
    val cardFill = forestPalette?.glassSurfaceElevated
        ?: if (tokens.isDark) Color.White.copy(alpha = 0.05f) else tokens.bgOverlay
    val cardBorder = forestPalette?.glassBorder
        ?: if (tokens.isDark) Color.White.copy(alpha = 0.11f) else tokens.hairlineDefault
    val accentColor = forestPalette?.sageAccent ?: tokens.accent
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .tactilePressScale(interactionSource, pressedScale = 0.98f)
            .clip(SquircleShape(16.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        shape = SquircleShape(16.dp),
        color = cardFill,
        border = BorderStroke(1.dp, cardBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(forestPalette?.sageAccentSoft ?: tokens.accent.copy(alpha = 0.14f))
                    .border(1.dp, accentColor.copy(alpha = 0.22f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accentColor, modifier = Modifier.size(19.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = forestPalette?.titleText ?: tokens.fgPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = forestPalette?.secondaryText ?: tokens.fgTertiary
                )
            }
        }
    }
}

/**
 * Offline JellyBeat playlist import sheet with:
 *  - "Import from file" (system document picker)
 *  - "Paste share code" (reads clipboard ONLY when tapped; supports multi-part codes)
 *  - "Scan QR" (on-device CameraX + ZXing; requests CAMERA permission ONLY when tapped)
 *  - Mandatory **Import Preview** screen before saving anything
 */
@Composable
internal fun ImportJellyBeatPlaylistBody(
    initialPayload: JellyBeatPlaylistShare.SharedPlaylistPayload? = null,
    initialError: String? = null,
    existingPlaylists: List<PlaylistEntity>,
    localLibraryTracks: List<Track>,
    hideShortSongsEnabled: Boolean = true,
    minSongDurationMs: Long = ShortSongFilter.MIN_SONG_DURATION_MS,
    showHeader: Boolean = false,
    onConfirmImport: (name: String, tracks: List<Track>, mergeIntoPlaylistId: Long?) -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalShadeTokens.current
    val forestPalette = LocalLargeScreenForestPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var payload by remember(initialPayload) { mutableStateOf(initialPayload) }
    var errorMsg by remember(initialError) { mutableStateOf(initialError) }
    var isMatching by remember { mutableStateOf(false) }
    var isFetchingShortLink by remember { mutableStateOf(false) }
    var matchSummary by remember { mutableStateOf<PlaylistShareMatcher.ImportMatchSummary?>(null) }
    var editableName by remember { mutableStateOf(initialPayload?.name.orEmpty()) }
    var mergeIntoExisting by remember { mutableStateOf(false) }
    var showQrScanner by remember { mutableStateOf(false) }

    // Multi-part collector state
    var pendingPartId by remember { mutableStateOf<String?>(null) }
    var pendingTotalParts by remember { mutableStateOf(0) }
    val pendingParts = remember { mutableStateMapOf<Int, String>() }

    fun handleDecodeResult(result: JellyBeatPlaylistShare.DecodeResult) {
        when (result) {
            is JellyBeatPlaylistShare.DecodeResult.Success -> {
                errorMsg = null
                pendingPartId = null
                pendingTotalParts = 0
                pendingParts.clear()
                payload = result.payload
                editableName = result.payload.name
            }
            is JellyBeatPlaylistShare.DecodeResult.PartReceived -> {
                if (pendingPartId != result.partId) {
                    pendingPartId = result.partId
                    pendingTotalParts = result.totalParts
                    pendingParts.clear()
                }
                pendingParts[result.partIndex] = result.chunk
                if (pendingParts.size >= result.totalParts) {
                    handleDecodeResult(
                        JellyBeatPlaylistShare.combineAndDecodeParts(pendingParts.toMap(), result.totalParts)
                    )
                } else {
                    errorMsg = "Received part ${pendingParts.size} of ${result.totalParts}. Paste or scan the remaining part(s)."
                }
            }
            is JellyBeatPlaylistShare.DecodeResult.Error -> {
                errorMsg = result.message
            }
        }
    }

    fun decodeInputText(raw: String) {
        if (EncryptedShortLinkShare.isShortLink(raw)) {
            isFetchingShortLink = true
            errorMsg = null
            scope.launch {
                val res = EncryptedShortLinkShare.fetchAndDecodeShortLink(raw)
                isFetchingShortLink = false
                handleDecodeResult(res)
            }
        } else {
            handleDecodeResult(JellyBeatPlaylistShare.decodeShareCode(raw))
        }
    }

    LaunchedEffect(payload, localLibraryTracks, hideShortSongsEnabled, minSongDurationMs) {
        val current = payload ?: return@LaunchedEffect
        isMatching = true
        matchSummary = withContext(Dispatchers.Default) {
            PlaylistShareMatcher.matchPlaylist(
                payload = current,
                libraryTracks = localLibraryTracks,
                hideShortSongsEnabled = hideShortSongsEnabled,
                minSongDurationMs = minSongDurationMs
            )
        }
        isMatching = false
    }

    val openFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val res = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        JellyBeatPlaylistShare.decodeFromInputStream(stream)
                    } ?: JellyBeatPlaylistShare.DecodeResult.Error("Could not open the selected file.")
                }.getOrElse {
                    JellyBeatPlaylistShare.DecodeResult.Error("Invalid or unreadable .jellybeat file.")
                }
                withContext(Dispatchers.Main) { handleDecodeResult(res) }
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showQrScanner = true
        } else {
            errorMsg = "Camera permission is required to scan a QR code."
        }
    }

    val cardFill = forestPalette?.glassSurfaceElevated
        ?: if (tokens.isDark) Color.White.copy(alpha = 0.055f) else tokens.bgOverlay
    val cardBorder = forestPalette?.glassBorder
        ?: if (tokens.isDark) Color.White.copy(alpha = 0.11f) else tokens.hairlineDefault

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (showHeader) Modifier.padding(horizontal = 22.dp, vertical = if (forestPalette != null) 20.dp else 10.dp)
                else Modifier
            ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (showHeader) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (payload != null) "Import Preview" else "Import JellyBeat Playlist",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = if (forestPalette != null) FontFamily.Serif else MaterialTheme.typography.titleLarge.fontFamily,
                        fontWeight = if (forestPalette != null) FontWeight.Normal else FontWeight.Bold,
                        fontSize = if (forestPalette != null) 22.sp else MaterialTheme.typography.titleLarge.fontSize
                    ),
                    color = forestPalette?.titleText ?: tokens.fgPrimary
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = forestPalette?.secondaryText ?: tokens.fgSecondary
                    )
                }
            }
        }

                if (!errorMsg.isNullOrBlank()) {
                    Surface(
                        shape = SquircleShape(12.dp),
                        color = tokens.statusError.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, tokens.statusError.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = errorMsg.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.statusError,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                val currentPayload = payload
                when {
                    isFetchingShortLink -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                color = forestPalette?.sageAccent ?: tokens.accent,
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.5.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = "Decrypting shared playlist...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = forestPalette?.secondaryText ?: tokens.fgSecondary
                            )
                        }
                    }
                    showQrScanner -> {
                        OnDeviceQrScannerBox(
                            onCodeDetected = { raw ->
                                showQrScanner = false
                                decodeInputText(raw)
                            },
                            onCancel = { showQrScanner = false }
                        )
                    }
                    currentPayload == null -> {
                        // Entry points: File / Paste Share Code / Scan QR
                        ShareMethodButton(
                            icon = Icons.Rounded.FileOpen,
                            title = "Import from .jellybeat file",
                            subtitle = "Pick a saved or downloaded playlist file",
                            onClick = { openFileLauncher.launch(arrayOf("*/*")) }
                        )
                        ShareMethodButton(
                            icon = Icons.Rounded.ContentPaste,
                            title = "Paste share code or link",
                            subtitle = "Reads clipboard only when you tap here (JB1: or JellyBeat link)",
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val text = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                if (text.isBlank()) {
                                    errorMsg = "Clipboard is empty. Copy a JB1: share code or JellyBeat link first."
                                } else {
                                    decodeInputText(text)
                                }
                            }
                        )
                        ShareMethodButton(
                            icon = Icons.Rounded.QrCodeScanner,
                            title = "Scan QR code",
                            subtitle = "On-device camera scan (no images leave your phone)",
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.CAMERA
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    showQrScanner = true
                                } else {
                                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                }
                            }
                        )
                    }
                    else -> {
                        // Mandatory Import Preview screen before saving anything
                        OutlinedTextField(
                            value = editableName,
                            onValueChange = { editableName = it.take(JellyBeatPlaylistShare.MAX_NAME_LEN) },
                            label = { Text("Playlist name") },
                            singleLine = true,
                            shape = SquircleShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = tokens.accent,
                                unfocusedBorderColor = cardBorder,
                                focusedTextColor = tokens.fgPrimary,
                                unfocusedTextColor = tokens.fgPrimary
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        val summary = matchSummary
                        if (isMatching || summary == null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = tokens.accent)
                            }
                        } else {
                            val clash = existingPlaylists.firstOrNull {
                                it.name.equals(editableName.trim(), ignoreCase = true)
                            }
                            Text(
                                text = "Found ${summary.foundCount} · Possible ${summary.possibleCount} · Missing ${summary.missingCount}" +
                                    if (summary.skippedShortCount > 0) " · Skipped ${summary.skippedShortCount} short" else "",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = tokens.fgSecondary
                            )
                            if (clash != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    val btnMod = Modifier.weight(1f)
                                    OutlinedButton(
                                        onClick = { mergeIntoExisting = false },
                                        shape = SquircleShape(10.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (!mergeIntoExisting) tokens.accent else cardBorder
                                        ),
                                        modifier = btnMod
                                    ) {
                                        Text(
                                            "Create new",
                                            color = if (!mergeIntoExisting) tokens.accent else tokens.fgSecondary
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { mergeIntoExisting = true },
                                        shape = SquircleShape(10.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (mergeIntoExisting) tokens.accent else cardBorder
                                        ),
                                        modifier = btnMod
                                    ) {
                                        Text(
                                            "Merge",
                                            color = if (mergeIntoExisting) tokens.accent else tokens.fgSecondary
                                        )
                                    }
                                }
                            }

                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 260.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                itemsIndexed(summary.results) { _, item ->
                                    val badgeColor = when (item.kind) {
                                        PlaylistShareMatcher.MatchKind.FOUND -> tokens.accent
                                        PlaylistShareMatcher.MatchKind.POSSIBLE_MATCH -> tokens.statusWarning
                                        PlaylistShareMatcher.MatchKind.NOT_FOUND -> tokens.fgTertiary
                                    }
                                    val statusLabel = when (item.kind) {
                                        PlaylistShareMatcher.MatchKind.FOUND -> "Found"
                                        PlaylistShareMatcher.MatchKind.POSSIBLE_MATCH -> "Possible match"
                                        PlaylistShareMatcher.MatchKind.NOT_FOUND -> "Not on this device"
                                    }
                                    Surface(
                                        shape = SquircleShape(12.dp),
                                        color = cardFill,
                                        border = BorderStroke(1.dp, cardBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                imageVector = when (item.kind) {
                                                    PlaylistShareMatcher.MatchKind.FOUND -> Icons.Rounded.CheckCircle
                                                    PlaylistShareMatcher.MatchKind.POSSIBLE_MATCH -> Icons.Rounded.HelpOutline
                                                    PlaylistShareMatcher.MatchKind.NOT_FOUND -> Icons.Rounded.Close
                                                },
                                                contentDescription = statusLabel,
                                                tint = badgeColor,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = item.sharedTrack.title,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = if (item.kind == PlaylistShareMatcher.MatchKind.NOT_FOUND) {
                                                        tokens.fgTertiary
                                                    } else {
                                                        tokens.fgPrimary
                                                    },
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${item.sharedTrack.artist} · $statusLabel",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = tokens.fgTertiary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(thickness = 1.dp, color = cardBorder)

                            val matchedTracks = summary.results.mapNotNull { it.matchedTrack }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onDismiss,
                                    shape = SquircleShape(12.dp),
                                    border = BorderStroke(1.dp, cardBorder),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Cancel", color = tokens.fgSecondary)
                                }
                                Button(
                                    onClick = {
                                        val finalName = if (clash != null && !mergeIntoExisting) {
                                            "${editableName.trim()} (2)"
                                        } else {
                                            editableName.trim().ifBlank { currentPayload.name }
                                        }
                                        onConfirmImport(
                                            finalName,
                                            matchedTracks,
                                            if (clash != null && mergeIntoExisting) clash.id else null
                                        )
                                        onDismiss()
                                    },
                                    enabled = matchedTracks.isNotEmpty(),
                                    shape = SquircleShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = tokens.accent,
                                        contentColor = tokens.onAccent
                                    ),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Import (${matchedTracks.size})")
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportJellyBeatPlaylistSheet(
    initialPayload: JellyBeatPlaylistShare.SharedPlaylistPayload? = null,
    initialError: String? = null,
    existingPlaylists: List<PlaylistEntity>,
    localLibraryTracks: List<Track>,
    hideShortSongsEnabled: Boolean = true,
    minSongDurationMs: Long = ShortSongFilter.MIN_SONG_DURATION_MS,
    onConfirmImport: (name: String, tracks: List<Track>, mergeIntoPlaylistId: Long?) -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalShadeTokens.current
    val forestPalette = LocalLargeScreenForestPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val importBody: @Composable () -> Unit = {
        ImportJellyBeatPlaylistBody(
            initialPayload = initialPayload,
            initialError = initialError,
            existingPlaylists = existingPlaylists,
            localLibraryTracks = localLibraryTracks,
            hideShortSongsEnabled = hideShortSongsEnabled,
            minSongDurationMs = minSongDurationMs,
            showHeader = true,
            onConfirmImport = onConfirmImport,
            onDismiss = onDismiss
        )
    }

    if (forestPalette != null) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(max = 500.dp)
                    .fillMaxWidth(0.90f)
                    .heightIn(max = 660.dp),
                shape = SquircleShape(28.dp),
                color = forestPalette.bgTop,
                border = BorderStroke(1.dp, forestPalette.glassBorder),
                shadowElevation = 20.dp
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                listOf(forestPalette.bgTop, forestPalette.bgMid, forestPalette.bgBottom)
                            )
                        )
                ) {
                    importBody()
                }
            }
        }
    } else {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            shape = SquircleShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = tokens.accentBackground.bgBottom,
            contentColor = tokens.fgPrimary,
            dragHandle = null
        ) {
            Column(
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
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(top = 12.dp, bottom = 2.dp)
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(tokens.fgTertiary.copy(alpha = 0.36f))
                )
                importBody()
            }
        }
    }
}

@Composable
private fun OnDeviceQrScannerBox(
    onCodeDetected: (String) -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    val reader = remember { MultiFormatReader() }
    var handled by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            executor.shutdown()
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .clip(SquircleShape(18.dp))
                .border(1.dp, Color.White.copy(alpha = 0.20f), SquircleShape(18.dp))
        ) {
            AndroidView(
                factory = { ctx ->
                    val previewView = PreviewView(ctx)
                    val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                    cameraProviderFuture.addListener({
                        val provider = cameraProviderFuture.get()
                        val preview = Preview.Builder().build().also {
                            it.setSurfaceProvider(previewView.surfaceProvider)
                        }
                        val analysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                            .also { ia ->
                                ia.setAnalyzer(executor) { imageProxy ->
                                    if (!handled) {
                                        val plane = imageProxy.planes.firstOrNull()
                                        if (plane != null) {
                                            val bytes = ByteArray(plane.buffer.remaining())
                                            plane.buffer.get(bytes)
                                            val source = PlanarYUVLuminanceSource(
                                                bytes,
                                                imageProxy.width,
                                                imageProxy.height,
                                                0,
                                                0,
                                                imageProxy.width,
                                                imageProxy.height,
                                                false
                                            )
                                            val bitmap = BinaryBitmap(HybridBinarizer(source))
                                            val decoded = runCatching { reader.decodeWithState(bitmap)?.text }.getOrNull()
                                            reader.reset()
                                            if (!decoded.isNullOrBlank() &&
                                                (decoded.contains(JellyBeatPlaylistShare.CODE_PREFIX) ||
                                                    decoded.contains("/p#") ||
                                                    EncryptedShortLinkShare.isShortLink(decoded))
                                            ) {
                                                handled = true
                                                previewView.post { onCodeDetected(decoded) }
                                            }
                                        }
                                    }
                                    imageProxy.close()
                                }
                            }
                        runCatching {
                            provider.unbindAll()
                            provider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview,
                                analysis
                            )
                        }
                    }, ContextCompat.getMainExecutor(ctx))
                    previewView
                },
                modifier = Modifier.fillMaxWidth().height(260.dp)
            )
        }
        OutlinedButton(
            onClick = onCancel,
            shape = SquircleShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Cancel Scan")
        }
    }
}
