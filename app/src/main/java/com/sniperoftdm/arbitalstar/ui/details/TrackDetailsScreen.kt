// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.details

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sniperoftdm.arbitalstar.export.ExportRenderConfig
import com.sniperoftdm.arbitalstar.export.ExportUiState
import com.sniperoftdm.arbitalstar.export.OfflineExportService
import com.sniperoftdm.arbitalstar.ui.common.AmbientGradientBackground
import com.sniperoftdm.arbitalstar.ui.common.AppIcons
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.ClayCircleButton
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.common.GlassToastPill
import com.sniperoftdm.arbitalstar.ui.common.MiniPlayerBar
import com.sniperoftdm.arbitalstar.ui.common.TrackArtworkBox
import com.sniperoftdm.arbitalstar.ui.common.formatDurationMs
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette
import com.sniperoftdm.arbitalstar.ui.viewmodel.PlaybackViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class TrackDetailsTab {
    OVERVIEW,
    LYRICS_EDITOR,
    TAG_EDITOR
}

/**
 * Track Details screen opened from the Player top-right ••• button.
 * Custom layout: Music Name + Artist on the left, Cover Art on the right,
 * Lyrics Editor & Tag Editor buttons directly underneath, plus file details.
 */
@Composable
fun TrackDetailsScreen(
    playbackViewModel: PlaybackViewModel,
    exportService: OfflineExportService? = null,
    onNavigateBack: () -> Unit,
    onOpenPlayer: () -> Unit,
    onOpenCustomExport: () -> Unit = {}
) {
    val currentItem by playbackViewModel.currentItem.collectAsStateWithLifecycle()
    val isPlaying by playbackViewModel.isPlaying.collectAsStateWithLifecycle()
    val currentQuality by playbackViewModel.currentQuality.collectAsStateWithLifecycle()
    val currentLyrics by playbackViewModel.currentLyrics.collectAsStateWithLifecycle()
    val appSettings by playbackViewModel.appSettings.collectAsStateWithLifecycle()
    val isHrtfEnabled by playbackViewModel.isHrtfEnabled.collectAsStateWithLifecycle()
    val accent = LocalArtworkPalette.current.accent
    val scope = rememberCoroutineScope()

    var activeTab by remember { mutableStateOf(TrackDetailsTab.OVERVIEW) }
    var toastMessage by remember { mutableStateOf<String?>(null) }
    var quickExportState by remember { mutableStateOf<ExportUiState>(ExportUiState.Idle) }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(2_400L)
            toastMessage = null
        }
    }

    BackHandler(enabled = activeTab != TrackDetailsTab.OVERVIEW) {
        activeTab = TrackDetailsTab.OVERVIEW
    }

    val track = currentItem?.track

    Box(modifier = Modifier.fillMaxSize()) {
        AmbientGradientBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Fixed Top Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ClayCircleButton(
                    onClick = {
                        if (activeTab != TrackDetailsTab.OVERVIEW) {
                            activeTab = TrackDetailsTab.OVERVIEW
                        } else {
                            onNavigateBack()
                        }
                    },
                    size = 38.dp,
                    contentDescription = "Back"
                ) {
                    AppIcons.ChevronLeft(color = GlassClayTokens.TextPrimary, size = 17.dp)
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when (activeTab) {
                            TrackDetailsTab.OVERVIEW -> "Track Details"
                            TrackDetailsTab.LYRICS_EDITOR -> "Lyrics Editor"
                            TrackDetailsTab.TAG_EDITOR -> "Tag Editor"
                        },
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.5).sp
                    )
                    Text(
                        text = when (activeTab) {
                            TrackDetailsTab.OVERVIEW -> "MODIFY LYRICS, TAGS & COVER ART"
                            TrackDetailsTab.LYRICS_EDITOR -> "LRCLIB SYNC & EMBEDDED LRC"
                            TrackDetailsTab.TAG_EDITOR -> "TAP COVER OR EDIT METADATA"
                        },
                        color = GlassClayTokens.TextMuted,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp
                    )
                }
            }

            if (track == null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No track currently playing",
                        color = GlassClayTokens.TextSecondary,
                        fontSize = 15.sp
                    )
                }
            } else {
                AnimatedContent(
                    targetState = activeTab,
                    transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    label = "trackDetailsPane"
                ) { tab ->
                    when (tab) {
                        TrackDetailsTab.OVERVIEW -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = if (com.sniperoftdm.arbitalstar.ui.theme.LocalUiThemeStyle.current == com.sniperoftdm.arbitalstar.app.UiThemeStyle.LIQUID_GLASS && com.sniperoftdm.arbitalstar.ui.theme.LocalLiquidGlassNavStyle.current == com.sniperoftdm.arbitalstar.app.LiquidGlassNavStyle.GLASS_PILL_BAR) 196.dp else 116.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                // HERO CARD: Music Name + Artist underneath on LEFT, Album/Music Cover on RIGHT
                                GlassCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    cornerRadius = 24.dp,
                                    contentPadding = PaddingValues(16.dp)
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                                        ) {
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                Text(
                                                    text = track.title,
                                                    color = GlassClayTokens.TextPrimary,
                                                    fontSize = 20.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    lineHeight = 25.sp,
                                                    maxLines = 3,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = track.artistName,
                                                    color = accent,
                                                    fontSize = 14.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (track.albumName.isNotBlank()) {
                                                    Text(
                                                        text = track.albumName,
                                                        color = GlassClayTokens.TextMuted,
                                                        fontSize = 12.5.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }

                                            // Cover art on the right side (tapping jumps straight into Tag Editor)
                                            TrackArtworkBox(
                                                track = track,
                                                artworkLoader = playbackViewModel.artworkLoader,
                                                shape = RoundedCornerShape(18.dp),
                                                borderWidth = 1.2.dp,
                                                borderColor = accent.copy(alpha = 0.42f),
                                                showMusicFallbackIcon = true,
                                                modifier = Modifier
                                                    .size(92.dp)
                                                    .clickable { activeTab = TrackDetailsTab.TAG_EDITOR }
                                            )
                                        }

                                        // 2 Action Buttons directly underneath: Lyrics Editor & Tag Editor
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            ClayButton(
                                                onClick = { activeTab = TrackDetailsTab.LYRICS_EDITOR },
                                                isAccent = true,
                                                cornerRadius = 16.dp,
                                                contentPadding = PaddingValues(vertical = 13.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text(
                                                    text = "Lyrics Editor",
                                                    color = GlassClayTokens.TextOnAccent,
                                                    fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }

                                            ClayButton(
                                                onClick = { activeTab = TrackDetailsTab.TAG_EDITOR },
                                                isHighlighted = true,
                                                cornerRadius = 16.dp,
                                                contentPadding = PaddingValues(vertical = 13.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text(
                                                    text = "Tag Editor",
                                                    color = GlassClayTokens.TextPrimary,
                                                    fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }

                                // Offline Export 8D Card: Quick Export (one tap) + Custom Render (full 7-section UI)
                                GlassCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    cornerRadius = 22.dp,
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text(
                                            text = "EXPORT 8D…",
                                            color = GlassClayTokens.TextMuted,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.9.sp
                                        )
                                        Text(
                                            text = "Render this track offline with the exact same 8D sound engine.",
                                            color = GlassClayTokens.TextSecondary,
                                            fontSize = 12.sp
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            val isQuickBusy = quickExportState is ExportUiState.Rendering
                                            ClayButton(
                                                onClick = {
                                                    if (exportService == null || isQuickBusy) return@ClayButton
                                                    val snap = ExportRenderConfig.fromLiveSnapshot(
                                                        settings = appSettings,
                                                        trackTitle = track.title,
                                                        isHrtfEnabled = isHrtfEnabled
                                                    )
                                                    quickExportState = ExportUiState.Rendering(0f, "Quick Export…")
                                                    scope.launch {
                                                        val res = exportService.exportTrack(
                                                            sourceUri = track.contentUri,
                                                            sourceFilePath = track.filePath,
                                                            config = snap,
                                                            onProgress = { p, msg ->
                                                                quickExportState = ExportUiState.Rendering(p, msg)
                                                            }
                                                        )
                                                        quickExportState = res
                                                        toastMessage = when (res) {
                                                            is ExportUiState.Completed -> "Saved: ${res.displayLocation}"
                                                            is ExportUiState.Failed -> res.message
                                                            else -> null
                                                        }
                                                    }
                                                },
                                                isAccent = true,
                                                cornerRadius = 15.dp,
                                                contentPadding = PaddingValues(vertical = 12.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                val btnLabel = when (val s = quickExportState) {
                                                    is ExportUiState.Rendering -> "Exporting ${(s.progress * 100).toInt()}%"
                                                    else -> "Quick Export"
                                                }
                                                Text(
                                                    text = btnLabel,
                                                    color = GlassClayTokens.TextOnAccent,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            ClayButton(
                                                onClick = onOpenCustomExport,
                                                isHighlighted = true,
                                                cornerRadius = 15.dp,
                                                contentPadding = PaddingValues(vertical = 12.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text(
                                                    text = "Custom Render",
                                                    color = GlassClayTokens.TextPrimary,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }

                                // File & Lyrics Summary Card
                                GlassCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    cornerRadius = 22.dp,
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text(
                                            text = "FILE & AUDIO DETAILS",
                                            color = GlassClayTokens.TextMuted,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.9.sp
                                        )
                                        DetailRow("Format", currentQuality?.badgeText ?: "Local Audio")
                                        DetailRow("Duration", formatDurationMs(track.durationMs))
                                        DetailRow(
                                            "Lyrics",
                                            when {
                                                currentLyrics?.isSynced == true -> "Synced LRC (${currentLyrics!!.lines.size} lines)"
                                                currentLyrics != null -> "Plain text (${currentLyrics!!.lines.size} lines)"
                                                else -> "None · Use Lyrics Editor to fetch via LRCLib"
                                            }
                                        )
                                        if (track.sizeBytes > 0L) {
                                            val mb = track.sizeBytes / (1024.0 * 1024.0)
                                            DetailRow("Size", "%.2f MB".format(mb))
                                        }
                                        if (track.filePath.isNotBlank()) {
                                            DetailRow("Path", track.filePath)
                                        }
                                    }
                                }
                            }
                        }

                        TrackDetailsTab.LYRICS_EDITOR -> {
                            LyricsEditorPane(
                                track = track,
                                playbackViewModel = playbackViewModel,
                                onShowToast = { toastMessage = it },
                                onSavedAndDone = { activeTab = TrackDetailsTab.OVERVIEW }
                            )
                        }

                        TrackDetailsTab.TAG_EDITOR -> {
                            TagEditorPane(
                                track = track,
                                playbackViewModel = playbackViewModel,
                                onShowToast = { toastMessage = it },
                                onSavedAndDone = { activeTab = TrackDetailsTab.OVERVIEW }
                            )
                        }
                    }
                }
            }
        }

        if (activeTab == TrackDetailsTab.OVERVIEW) {
            MiniPlayerBar(
                track = track,
                isPlaying = isPlaying,
                artworkLoader = playbackViewModel.artworkLoader,
                onBack = onNavigateBack,
                onOpenPlayer = onOpenPlayer,
                onTogglePlay = { playbackViewModel.togglePlay() },
                onNext = { playbackViewModel.next() },
                onPlayDemo = { playbackViewModel.playDemoShowcase() },
                showDemoPrompt = playbackViewModel.showDemoPrompt.collectAsStateWithLifecycle().value,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }

        AnimatedVisibility(
            visible = toastMessage != null,
            enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (activeTab == TrackDetailsTab.OVERVIEW) 86.dp else 22.dp)
        ) {
            toastMessage?.let { GlassToastPill(message = it) }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            color = GlassClayTokens.TextMuted,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.width(74.dp)
        )
        Text(
            text = value,
            color = GlassClayTokens.TextPrimary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}
