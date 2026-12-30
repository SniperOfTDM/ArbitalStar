// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.details

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sniperoftdm.arbitalstar.app.TrackTagOverride
import com.sniperoftdm.arbitalstar.extractors.CoverArtDownloader
import com.sniperoftdm.arbitalstar.extractors.LrcLibClient
import com.sniperoftdm.arbitalstar.extractors.LyricsExtractor
import com.sniperoftdm.arbitalstar.library.model.Track
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.common.TrackArtworkBox
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette
import com.sniperoftdm.arbitalstar.ui.viewmodel.PlaybackViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Synced LRC Lyrics Editor with automatic LRCLib lookup:
 * - If LRCLib API finds lyrics directly -> populates, saves/embeds, and reports "Done" without opening browser.
 * - If LRCLib API returns empty -> opens lrclib.net search in the browser; when the user copies
 *   synced `[mm:ss.xx]` lyrics and returns to the app, clipboard is auto-detected & pasted automatically.
 */
@Composable
fun LyricsEditorPane(
    track: Track,
    playbackViewModel: PlaybackViewModel,
    onShowToast: (String) -> Unit,
    onSavedAndDone: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val accent = LocalArtworkPalette.current.accent
    val scope = rememberCoroutineScope()

    var lyricsText by remember(track.id) {
        mutableStateOf(LyricsExtractor.loadRawTextForTrack(track, playbackViewModel.overridesStore))
    }
    var isFetching by remember { mutableStateOf(false) }
    var awaitingBrowserClipboard by remember { mutableStateOf(false) }

    // Auto-detect synced LRC lyrics copied from browser when returning to the app
    DisposableEffect(lifecycleOwner, track.id) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && awaitingBrowserClipboard) {
                awaitingBrowserClipboard = false
                scope.launch {
                    // Android 10+ grants clipboard access once window focus settles after ON_RESUME
                    for (waitMs in listOf(180L, 350L)) {
                        delay(waitMs)
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        val clipText = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                        if (!clipText.isNullOrBlank() && LyricsExtractor.isSyncedLrcFormat(clipText)) {
                            lyricsText = clipText
                            playbackViewModel.saveTrackLyrics(track, clipText)
                            onShowToast("Done · Synced lyrics detected from clipboard & saved")
                            return@launch
                        }
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // LRCLib Auto-Fetch + Quick Paste/Clear toolbar
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 20.dp,
            contentPadding = PaddingValues(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ClayButton(
                        onClick = {
                            if (isFetching) return@ClayButton
                            isFetching = true
                            scope.launch {
                                val outcome = LrcLibClient.fetchLyricsWithStatus(
                                    title = track.title,
                                    artist = track.artistName,
                                    album = track.albumName,
                                    durationMs = track.durationMs
                                )
                                isFetching = false
                                when (outcome) {
                                    is com.sniperoftdm.arbitalstar.extractors.LrcLibOutcome.Found -> {
                                        val best = outcome.result.bestLyrics
                                        if (!best.isNullOrBlank()) {
                                            lyricsText = best
                                            playbackViewModel.saveTrackLyrics(track, best)
                                            val kind = if (outcome.result.hasSynced) "Synced lyrics" else "Lyrics"
                                            onShowToast("Done · $kind loaded from LRCLib")
                                        }
                                    }
                                    is com.sniperoftdm.arbitalstar.extractors.LrcLibOutcome.Offline -> {
                                        onShowToast("Offline · Check your internet connection")
                                    }
                                    is com.sniperoftdm.arbitalstar.extractors.LrcLibOutcome.CaptivePortal -> {
                                        onShowToast("Wi-Fi sign-in required (captive portal detected)")
                                    }
                                    is com.sniperoftdm.arbitalstar.extractors.LrcLibOutcome.Timeout -> {
                                        onShowToast("LRCLib timed out · Connection is too slow right now")
                                    }
                                    is com.sniperoftdm.arbitalstar.extractors.LrcLibOutcome.RateLimited -> {
                                        onShowToast("LRCLib is busy · Try again in ${outcome.retryAfterSec}s")
                                    }
                                    is com.sniperoftdm.arbitalstar.extractors.LrcLibOutcome.Error -> {
                                        onShowToast("Lyrics lookup failed · ${outcome.message}")
                                    }
                                    is com.sniperoftdm.arbitalstar.extractors.LrcLibOutcome.NotFound -> {
                                        awaitingBrowserClipboard = true
                                        onShowToast("Not found automatically · Opening LRCLib (copy synced LRC)")
                                        val url = LrcLibClient.buildBrowserSearchUrl(track.title, track.artistName)
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                        }
                                    }
                                }
                            }
                        },
                        enabled = !isFetching,
                        isAccent = true,
                        cornerRadius = 14.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        if (isFetching) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(15.dp),
                                color = GlassClayTokens.TextOnAccent,
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Searching LRCLib...",
                                color = GlassClayTokens.TextOnAccent,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        } else {
                            Text(
                                text = "Auto Fetch (LRCLib)",
                                color = GlassClayTokens.TextOnAccent,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    ClayButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val clip = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                            if (!clip.isNullOrBlank()) {
                                lyricsText = clip.trim()
                                onShowToast("Pasted from clipboard")
                            } else {
                                onShowToast("Clipboard is empty")
                            }
                        },
                        cornerRadius = 14.dp,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "Paste",
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Text(
                    text = if (LyricsExtractor.isSyncedLrcFormat(lyricsText)) {
                        "Format detected: Synced LRC [mm:ss.xx] · Ready to embed"
                    } else {
                        "Paste [mm:ss.xx] synced lyrics or tap Auto Fetch (LRCLib)"
                    },
                    color = if (LyricsExtractor.isSyncedLrcFormat(lyricsText)) accent else GlassClayTokens.TextMuted,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // Editable LRC Lyrics Field
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            cornerRadius = 20.dp,
            contentPadding = PaddingValues(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            ) {
                if (lyricsText.isEmpty()) {
                    Text(
                        text = "[00:12.40] Paste or type custom lyrics here...\n[00:16.80] Timestamps enable auto-scroll & tap-to-seek",
                        color = GlassClayTokens.TextMuted,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        lineHeight = 20.sp
                    )
                }
                BasicTextField(
                    value = lyricsText,
                    onValueChange = { lyricsText = it },
                    cursorBrush = SolidColor(accent),
                    textStyle = TextStyle(
                        color = GlassClayTokens.TextPrimary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        lineHeight = 20.sp
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Bottom Save & Embed / Clear Actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ClayButton(
                onClick = {
                    lyricsText = ""
                    playbackViewModel.clearTrackLyrics(track)
                    onShowToast("Lyrics cleared")
                },
                cornerRadius = 16.dp,
                contentPadding = PaddingValues(vertical = 13.dp),
                modifier = Modifier.weight(0.36f)
            ) {
                Text(
                    text = "Clear",
                    color = GlassClayTokens.Danger,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            ClayButton(
                onClick = {
                    val wroteSidecar = playbackViewModel.saveTrackLyrics(track, lyricsText)
                    onShowToast(
                        if (wroteSidecar) "Done · Lyrics saved & .lrc embedded"
                        else "Done · Lyrics saved to track"
                    )
                    onSavedAndDone()
                },
                isAccent = true,
                cornerRadius = 16.dp,
                contentPadding = PaddingValues(vertical = 13.dp),
                modifier = Modifier.weight(0.64f)
            ) {
                Text(
                    text = "Save & Embed Lyrics",
                    color = GlassClayTokens.TextOnAccent,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/**
 * Tag Editor allowing modification of Cover Art (Download, Local Storage, Web Search,
 * Restore Default, Remove Cover) and metadata tags (Title, Album, Artist, AlbumArtist,
 * Composer, Conductor, Publisher — left blank when not embedded).
 */
@Composable
fun TagEditorPane(
    track: Track,
    playbackViewModel: PlaybackViewModel,
    onShowToast: (String) -> Unit,
    onSavedAndDone: () -> Unit
) {
    val context = LocalContext.current
    val accent = LocalArtworkPalette.current.accent
    val scope = rememberCoroutineScope()

    val existingOverride = remember(track.id) {
        playbackViewModel.overridesStore.getTagOverride(track.id)
    }

    var title by remember(track.id) { mutableStateOf(existingOverride?.title ?: track.title) }
    var album by remember(track.id) { mutableStateOf(existingOverride?.album ?: track.albumName) }
    var artist by remember(track.id) { mutableStateOf(existingOverride?.artist ?: track.artistName) }
    var albumArtist by remember(track.id) { mutableStateOf(existingOverride?.albumArtist ?: track.albumArtistName.orEmpty()) }
    var composer by remember(track.id) { mutableStateOf(existingOverride?.composer.orEmpty()) }
    var conductor by remember(track.id) { mutableStateOf(existingOverride?.conductor.orEmpty()) }
    var publisher by remember(track.id) { mutableStateOf(existingOverride?.publisher.orEmpty()) }

    // Pre-fill embedded tags if present in the audio file; leave blank when absent
    LaunchedEffect(track.id) {
        if (existingOverride == null && track.contentUri.isNotBlank()) {
            val embedded = withContext(Dispatchers.IO) {
                val retriever = MediaMetadataRetriever()
                try {
                    val uri = Uri.parse(track.contentUri)
                    if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                        retriever.setDataSource(uri.path)
                    } else {
                        retriever.setDataSource(context, uri)
                    }
                    Triple(
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST).orEmpty().trim(),
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_COMPOSER).orEmpty().trim(),
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_AUTHOR).orEmpty().trim()
                    )
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    Triple("", "", "")
                } finally {
                    runCatching { retriever.release() }
                }
            }
            if (albumArtist.isBlank() && embedded.first.isNotBlank()) albumArtist = embedded.first
            if (composer.isBlank() && embedded.second.isNotBlank()) composer = embedded.second
            if (publisher.isBlank() && embedded.third.isNotBlank()) publisher = embedded.third
        }
    }

    var showCoverSheet by remember { mutableStateOf(false) }
    var isDownloadingCover by remember { mutableStateOf(false) }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val bytes = withContext(Dispatchers.IO) {
                    runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
                }
                if (bytes != null && bytes.isNotEmpty()) {
                    playbackViewModel.saveCustomTrackCover(track, bytes)
                    onShowToast("Cover art updated from storage")
                } else {
                    onShowToast("Couldn't read selected image")
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Centered Tappable Song Cover
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(152.dp)
                    .clickable { showCoverSheet = true },
                contentAlignment = Alignment.Center
            ) {
                TrackArtworkBox(
                    track = track,
                    artworkLoader = playbackViewModel.artworkLoader,
                    shape = RoundedCornerShape(24.dp),
                    borderWidth = 1.4.dp,
                    borderColor = accent.copy(alpha = 0.48f),
                    showMusicFallbackIcon = true,
                    modifier = Modifier.fillMaxSize()
                )
                if (isDownloadingCover) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color(0x99050A16)),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = accent, strokeWidth = 2.5.dp)
                    }
                }
            }

            Text(
                text = "Tap cover to download, pick, search, restore or remove",
                color = accent.copy(alpha = 0.88f),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        // 7 Editable Metadata Tag Fields
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 22.dp,
            contentPadding = PaddingValues(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TagInputField("Title", title, { title = it }, accent)
                TagInputField("Album", album, { album = it }, accent)
                TagInputField("Artist", artist, { artist = it }, accent)
                TagInputField("Album Artist", albumArtist, { albumArtist = it }, accent, placeholder = "Blank if not embedded")
                TagInputField("Composer", composer, { composer = it }, accent, placeholder = "Blank if not embedded")
                TagInputField("Conductor", conductor, { conductor = it }, accent, placeholder = "Blank if not embedded")
                TagInputField("Publisher", publisher, { publisher = it }, accent, placeholder = "Blank if not embedded")
            }
        }

        var isSavingTags by remember { mutableStateOf(false) }

        ClayButton(
            onClick = {
                if (isSavingTags) return@ClayButton
                isSavingTags = true
                scope.launch {
                    val result = playbackViewModel.saveTrackTags(
                        track = track,
                        override = TrackTagOverride(
                            title = title.trim().ifBlank { null },
                            album = album.trim().ifBlank { null },
                            artist = artist.trim().ifBlank { null },
                            albumArtist = albumArtist.trim().ifBlank { null },
                            composer = composer.trim().ifBlank { null },
                            conductor = conductor.trim().ifBlank { null },
                            publisher = publisher.trim().ifBlank { null }
                        )
                    )
                    isSavingTags = false
                    when (result) {
                        is com.sniperoftdm.arbitalstar.extractors.TagWriteResult.FileUpdated -> {
                            onShowToast(result.message)
                            onSavedAndDone()
                        }
                        is com.sniperoftdm.arbitalstar.extractors.TagWriteResult.ReadOnlyOrDenied -> {
                            onShowToast(result.errorMessage)
                        }
                    }
                }
            },
            enabled = !isSavingTags,
            isAccent = true,
            cornerRadius = 18.dp,
            contentPadding = PaddingValues(vertical = 14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = if (isSavingTags) "Saving Tags..." else "Save Tags",
                color = GlassClayTokens.TextOnAccent,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }

    if (showCoverSheet) {
        CoverActionDialog(
            accent = accent,
            onDismiss = { showCoverSheet = false },
            onDownloadCover = {
                showCoverSheet = false
                isDownloadingCover = true
                scope.launch {
                    val bytes = CoverArtDownloader.downloadCoverBytes(
                        title = title.ifBlank { track.title },
                        artist = artist.ifBlank { track.artistName },
                        album = album.ifBlank { track.albumName }
                    )
                    isDownloadingCover = false
                    if (bytes != null && bytes.isNotEmpty()) {
                        playbackViewModel.saveCustomTrackCover(track, bytes)
                        onShowToast("Downloaded cover art!")
                    } else {
                        onShowToast("No online cover found · Try Web Search")
                    }
                }
            },
            onPickFromStorage = {
                showCoverSheet = false
                imagePicker.launch("image/*")
            },
            onWebSearch = {
                showCoverSheet = false
                val url = CoverArtDownloader.buildWebImageSearchUrl(
                    title = title.ifBlank { track.title },
                    artist = artist.ifBlank { track.artistName },
                    album = album.ifBlank { track.albumName }
                )
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                }
            },
            onRestoreDefault = {
                showCoverSheet = false
                playbackViewModel.restoreDefaultTrackCover(track)
                onShowToast("Restored default cover")
            },
            onRemoveCover = {
                showCoverSheet = false
                playbackViewModel.removeTrackCover(track)
                onShowToast("Cover removed")
            }
        )
    }
}

@Composable
private fun TagInputField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    accent: Color,
    placeholder: String = ""
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            text = label.uppercase(),
            color = GlassClayTokens.TextMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp
        )
        val shape = RoundedCornerShape(13.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(Color(0x88070C18))
                .border(1.dp, Color(0x26FFFFFF), shape)
                .padding(horizontal = 12.dp, vertical = 11.dp)
        ) {
            if (value.isEmpty() && placeholder.isNotEmpty()) {
                Text(
                    text = placeholder,
                    color = GlassClayTokens.TextMuted.copy(alpha = 0.65f),
                    fontSize = 14.sp
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                cursorBrush = SolidColor(accent),
                textStyle = TextStyle(
                    color = GlassClayTokens.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun CoverActionDialog(
    accent: Color,
    onDismiss: () -> Unit,
    onDownloadCover: () -> Unit,
    onPickFromStorage: () -> Unit,
    onWebSearch: () -> Unit,
    onRestoreDefault: () -> Unit,
    onRemoveCover: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 26.dp,
            backgroundColor = Color(0xEC0E1426),
            borderColor = accent.copy(alpha = 0.40f),
            contentPadding = PaddingValues(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Song Cover Art",
                    color = GlassClayTokens.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(2.dp))

                CoverActionItem("Download Image Cover", accent, isAccent = true, onClick = onDownloadCover)
                CoverActionItem("Pick From Local Storage", GlassClayTokens.TextPrimary, onClick = onPickFromStorage)
                CoverActionItem("Web Search", GlassClayTokens.TextPrimary, onClick = onWebSearch)
                CoverActionItem("Restore Default", GlassClayTokens.TextSecondary, onClick = onRestoreDefault)
                CoverActionItem("Remove Cover", GlassClayTokens.Danger, onClick = onRemoveCover)
            }
        }
    }
}

@Composable
private fun CoverActionItem(
    label: String,
    textColor: Color,
    isAccent: Boolean = false,
    onClick: () -> Unit
) {
    ClayButton(
        onClick = onClick,
        isAccent = isAccent,
        cornerRadius = 14.dp,
        contentPadding = PaddingValues(vertical = 12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = label,
            color = if (isAccent) GlassClayTokens.TextOnAccent else textColor,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
