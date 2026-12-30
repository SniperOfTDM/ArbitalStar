// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.sniperoftdm.arbitalstar.app.LiquidGlassNavStyle
import com.sniperoftdm.arbitalstar.app.UiThemeStyle
import com.sniperoftdm.arbitalstar.ui.player.components.AlbumCoverCarousel
import com.sniperoftdm.arbitalstar.ui.player.components.EmptyQueuePlayerState
import com.sniperoftdm.arbitalstar.ui.player.components.PlaybackControlsRow
import com.sniperoftdm.arbitalstar.ui.player.components.PlayerBlurredBackdrop
import com.sniperoftdm.arbitalstar.ui.player.components.PlayerErrorBanner
import com.sniperoftdm.arbitalstar.ui.player.components.PlayerLoadingPill
import com.sniperoftdm.arbitalstar.ui.player.components.PlayerTopBar
import com.sniperoftdm.arbitalstar.ui.player.components.TrackMetadataHeader
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette
import com.sniperoftdm.arbitalstar.ui.theme.LocalLiquidGlassNavStyle
import com.sniperoftdm.arbitalstar.ui.theme.LocalReducedGlassEffects
import com.sniperoftdm.arbitalstar.ui.theme.LocalScreenBackdrop
import com.sniperoftdm.arbitalstar.ui.theme.LocalUiThemeStyle
import com.sniperoftdm.arbitalstar.ui.viewmodel.PlaybackViewModel

@Composable
fun PlayerScreen(
    playbackViewModel: PlaybackViewModel,
    onOpenWheel: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenSettings: () -> Unit = {},
    onOpenTrackDetails: () -> Unit = {},
    onOpenArtist: (Long) -> Unit = {},
    onOpenAlbum: (Long) -> Unit = {}
) {
    val queueState by playbackViewModel.queueState.collectAsStateWithLifecycle()
    val currentItem by playbackViewModel.currentItem.collectAsStateWithLifecycle()
    val isPlaying by playbackViewModel.isPlaying.collectAsStateWithLifecycle()
    val durationMs by playbackViewModel.durationMs.collectAsStateWithLifecycle()
    val shuffleEnabled by playbackViewModel.shuffleEnabled.collectAsStateWithLifecycle()
    val repeatMode by playbackViewModel.repeatMode.collectAsStateWithLifecycle()
    val currentArtwork by playbackViewModel.currentArtwork.collectAsStateWithLifecycle()
    val currentQuality by playbackViewModel.currentQuality.collectAsStateWithLifecycle()
    val currentWaveform by playbackViewModel.currentWaveform.collectAsStateWithLifecycle()
    val currentLyrics by playbackViewModel.currentLyrics.collectAsStateWithLifecycle()
    val isFavorite by playbackViewModel.isCurrentTrackFavorite.collectAsStateWithLifecycle()
    val appSettings by playbackViewModel.appSettings.collectAsStateWithLifecycle()
    val isLoadingTrack by playbackViewModel.isLoadingTrack.collectAsStateWithLifecycle()
    val showDemoPrompt by playbackViewModel.showDemoPrompt.collectAsStateWithLifecycle()
    val playbackError by playbackViewModel.playbackError.collectAsStateWithLifecycle()
    val sleepTimer by playbackViewModel.sleepTimer.collectAsStateWithLifecycle()

    var showLyrics by remember { mutableStateOf(false) }
    var lyricsExpanded by remember { mutableStateOf(false) }
    BackHandler(enabled = showLyrics) {
        lyricsExpanded = false
        showLyrics = false
    }
    val accent = LocalArtworkPalette.current.accent
    val isLiquidGlass = LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS
    val hasBottomPillBar = isLiquidGlass && LocalLiquidGlassNavStyle.current == LiquidGlassNavStyle.GLASS_PILL_BAR
    val useLocalBackdrop = isLiquidGlass && !hasBottomPillBar && !LocalReducedGlassEffects.current
    val playerBackdrop = rememberLayerBackdrop()

    Box(modifier = Modifier.fillMaxSize()) {
        // Crossfading blurred album art background recorded as sibling backdrop only when no outer rootBackdrop is active
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (useLocalBackdrop) Modifier.layerBackdrop(playerBackdrop) else Modifier)
        ) {
            PlayerBlurredBackdrop(artwork = currentArtwork, isLiquidGlass = isLiquidGlass)
        }

        CompositionLocalProvider(
            LocalScreenBackdrop provides if (useLocalBackdrop) playerBackdrop else null
        ) {
            if (queueState.items.isEmpty() || currentItem == null) {
                EmptyQueuePlayerState(
                    isLoading = isLoadingTrack,
                    showDemoPrompt = showDemoPrompt,
                    onPlayDemo = { playbackViewModel.playDemoShowcase() },
                    onOpenLibrary = onOpenLibrary,
                    onOpenWheel = onOpenWheel,
                    onOpenSettings = onOpenSettings
                )
            } else {
                val activeItem = currentItem!!
                val effectiveDurationMs = if (durationMs > 0L) durationMs else activeItem.track.durationMs

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(top = 8.dp, bottom = if (hasBottomPillBar) 138.dp else 74.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    // TOP BAR: Down-Arrow (-> Library) | NOW PLAYING | Optional Red Audio Badge | ••• (-> Track Details)
                    PlayerTopBar(
                        qualityInfo = currentQuality,
                        showQualityBadge = appSettings.showAudioQualityBadge,
                        onOpenLibrary = onOpenLibrary,
                        onOpenSettings = onOpenSettings,
                        onOpenTrackDetails = onOpenTrackDetails
                    )

                    // CENTER: Swipeable Album Cover Carousel (tap cover for Synced Lyrics) OR Synced LRC Lyrics Panel
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        if (showLyrics) {
                            val liveLyricsPositionMs by playbackViewModel.positionMs.collectAsStateWithLifecycle()
                            SyncedLyricsPane(
                                lyrics = currentLyrics,
                                positionMs = liveLyricsPositionMs,
                                accent = accent,
                                isExpanded = lyricsExpanded,
                                onToggleExpand = { lyricsExpanded = !lyricsExpanded },
                                onSeekTo = { targetMs -> playbackViewModel.seekTo(targetMs) },
                                onOpenTrackDetails = onOpenTrackDetails,
                                onClose = {
                                    lyricsExpanded = false
                                    showLyrics = false
                                },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(
                                        horizontal = if (lyricsExpanded) 14.dp else 22.dp,
                                        vertical = if (lyricsExpanded) 6.dp else 10.dp
                                    )
                            )
                        } else {
                            AlbumCoverCarousel(
                                items = queueState.items,
                                currentIndex = queueState.currentIndex.coerceIn(0, queueState.items.lastIndex),
                                isPlaying = isPlaying,
                                artworkLoader = playbackViewModel.artworkLoader,
                                onPageSettledByUser = { index -> playbackViewModel.jumpTo(index) },
                                onTapCover = { showLyrics = true },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    // LOWER STACK: Track Info (Title->Wheel + Heart Fav + Artist->Artist Page + Album Pill) + Waveform + Controls
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 22.dp),
                        verticalArrangement = Arrangement.spacedBy(if (showLyrics && lyricsExpanded) 10.dp else 16.dp)
                    ) {
                        if (!(showLyrics && lyricsExpanded)) {
                            TrackMetadataHeader(
                                item = activeItem,
                                isFavorite = isFavorite,
                                sleepTimer = sleepTimer,
                                artworkLoader = playbackViewModel.artworkLoader,
                                onOpenWheel = onOpenWheel,
                                onToggleFavorite = { playbackViewModel.toggleFavoriteCurrentTrack() },
                                onOpenArtist = {
                                    if (activeItem.track.artistId > 0L) {
                                        onOpenArtist(activeItem.track.artistId)
                                    } else {
                                        onOpenLibrary()
                                    }
                                },
                                onOpenAlbum = {
                                    if (activeItem.track.albumId > 0L) {
                                        onOpenAlbum(activeItem.track.albumId)
                                    } else {
                                        onOpenLibrary()
                                    }
                                },
                                onOpenSettings = onOpenSettings
                            )

                            // Selectable Glass-Clay seek bar (Classic, Liquid Wave, Studio Meter, or Adaptive Waveform)
                            PlayerPositionSeekBar(
                                playbackViewModel = playbackViewModel,
                                durationMs = effectiveDurationMs,
                                waveform = currentWaveform,
                                accent = accent,
                                style = appSettings.progressBarStyle,
                                isPlaying = isPlaying
                            )
                        }

                        // Claymorphic Playback Controls
                        PlaybackControlsRow(
                            isPlaying = isPlaying,
                            shuffleEnabled = shuffleEnabled,
                            repeatMode = repeatMode,
                            accent = accent,
                            onToggleShuffle = { playbackViewModel.toggleShuffle() },
                            onPrevious = { playbackViewModel.previous() },
                            onTogglePlay = { playbackViewModel.togglePlay() },
                            onNext = { playbackViewModel.next() },
                            onCycleRepeat = { playbackViewModel.cycleRepeat() }
                        )
                    }
                }

                // Bottom "Next:" draggable queue peek sheet
                QueuePeekSheet(
                    queueState = queueState,
                    isPlaying = isPlaying,
                    artworkLoader = playbackViewModel.artworkLoader,
                    onJumpTo = { idx -> playbackViewModel.jumpTo(idx) },
                    onMove = { from, to -> playbackViewModel.move(from, to) },
                    onRemoveAt = { idx -> playbackViewModel.removeAt(idx) },
                    modifier = if (hasBottomPillBar) Modifier.padding(bottom = 68.dp) else Modifier
                )
            }
        }

        // Loading indicator pill
        PlayerLoadingPill(
            visible = isLoadingTrack,
            accent = accent,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 56.dp)
        )

        // Dismissible playback error banner
        PlayerErrorBanner(
            errorMessage = playbackError,
            accent = accent,
            onRetry = { playbackViewModel.retryCurrentTrack() },
            onDismiss = { playbackViewModel.clearPlaybackError() },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 18.dp, vertical = 54.dp)
        )
    }
}

@Composable
private fun PlayerPositionSeekBar(
    playbackViewModel: PlaybackViewModel,
    durationMs: Long,
    waveform: com.sniperoftdm.arbitalstar.extractors.WaveformData?,
    accent: androidx.compose.ui.graphics.Color,
    style: com.sniperoftdm.arbitalstar.app.ProgressBarStyle,
    isPlaying: Boolean
) {
    val positionState = playbackViewModel.positionMs.collectAsStateWithLifecycle()
    WaveformSeekBar(
        positionMsProvider = { positionState.value },
        durationMs = durationMs,
        waveform = waveform,
        accent = accent,
        onSeekRelease = { targetMs -> playbackViewModel.seekTo(targetMs) },
        style = style,
        isPlaying = isPlaying
    )
}
