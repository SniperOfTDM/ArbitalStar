package com.sniperoftdm.arbitalstar.ui.player

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.sniperoftdm.arbitalstar.app.ArtworkLoader
import com.sniperoftdm.arbitalstar.app.ArtworkResult
import com.sniperoftdm.arbitalstar.app.LiquidGlassNavStyle
import com.sniperoftdm.arbitalstar.app.UiThemeStyle
import com.sniperoftdm.arbitalstar.extractors.AudioQualityInfo
import com.sniperoftdm.arbitalstar.queue.QueueItem
import com.sniperoftdm.arbitalstar.queue.RepeatMode as QueueRepeatMode
import com.sniperoftdm.arbitalstar.ui.common.AmbientGradientBackground
import com.sniperoftdm.arbitalstar.ui.common.AppIcons
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.ClayCircleButton
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.common.TrackArtworkBox
import com.sniperoftdm.arbitalstar.ui.common.formatDurationMs
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.IosGlassTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette
import com.sniperoftdm.arbitalstar.ui.theme.LocalLiquidGlassNavStyle
import com.sniperoftdm.arbitalstar.ui.theme.LocalScreenBackdrop
import com.sniperoftdm.arbitalstar.ui.theme.LocalUiThemeStyle
import com.sniperoftdm.arbitalstar.ui.viewmodel.PlaybackViewModel
import com.sniperoftdm.arbitalstar.ui.viewmodel.SleepTimerState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs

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
    val positionMs by playbackViewModel.positionMs.collectAsStateWithLifecycle()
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
    val accent = LocalArtworkPalette.current.accent
    val isLiquidGlass = LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS
    val hasBottomPillBar = isLiquidGlass && LocalLiquidGlassNavStyle.current == LiquidGlassNavStyle.GLASS_PILL_BAR
    val useLocalBackdrop = isLiquidGlass && !hasBottomPillBar && !com.sniperoftdm.arbitalstar.ui.theme.LocalReducedGlassEffects.current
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
                        SyncedLyricsPane(
                            lyrics = currentLyrics,
                            positionMs = positionMs,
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
                        WaveformSeekBar(
                            positionMs = positionMs,
                            durationMs = effectiveDurationMs,
                            waveform = currentWaveform,
                            accent = accent,
                            onSeekRelease = { targetMs -> playbackViewModel.seekTo(targetMs) },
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
        AnimatedVisibility(
            visible = isLoadingTrack,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 56.dp)
        ) {
            val pillShape = RoundedCornerShape(999.dp)
            Row(
                modifier = Modifier
                    .clip(pillShape)
                    .background(Color(0xD40A1020))
                    .border(1.dp, accent.copy(alpha = 0.45f), pillShape)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    color = accent,
                    strokeWidth = 2.dp
                )
                Text(
                    text = "Loading audio...",
                    color = GlassClayTokens.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Dismissible playback error banner
        AnimatedVisibility(
            visible = playbackError != null,
            enter = fadeIn(tween(200)) + slideInVertically(tween(220)) { -it / 2 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 18.dp, vertical = 54.dp)
        ) {
            playbackError?.let { errorMsg ->
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 18.dp,
                    backgroundColor = Color(0xE0260C18),
                    borderColor = GlassClayTokens.Danger.copy(alpha = 0.55f),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = errorMsg,
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        ClayButton(
                            onClick = { playbackViewModel.retryCurrentTrack() },
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = "Retry",
                                color = accent,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .clickable { playbackViewModel.clearPlaybackError() },
                            contentAlignment = Alignment.Center
                        ) {
                            AppIcons.Close(color = GlassClayTokens.TextSecondary, size = 14.dp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerTopBar(
    qualityInfo: AudioQualityInfo?,
    showQualityBadge: Boolean,
    onOpenLibrary: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTrackDetails: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Left: Down Arrow always opens Library
        ClayCircleButton(
            onClick = onOpenLibrary,
            size = 36.dp,
            contentDescription = "Open Library"
        ) {
            AppIcons.ChevronDown(color = GlassClayTokens.TextPrimary, size = 15.dp)
        }

        // Center: NOW PLAYING + optional Red Audio / Format Quality capsule
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "NOW PLAYING",
                color = GlassClayTokens.TextPrimary.copy(alpha = 0.88f),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.2.sp,
                maxLines = 1
            )

            if (showQualityBadge && qualityInfo != null) {
                Spacer(Modifier.width(8.dp))
                val badgeShape = RoundedCornerShape(7.dp)
                val isRed = qualityInfo.isHiRes || qualityInfo.isLossless
                val badgeBorder = if (isRed) Color(0x80FF3B5C) else Color(0x38FFFFFF)
                val badgeBg = if (isRed) Color(0x2EFF2B50) else Color(0x16FFFFFF)

                Row(
                    modifier = Modifier
                        .clip(badgeShape)
                        .background(badgeBg)
                        .border(0.9.dp, badgeBorder, badgeShape)
                        .clickable(onClick = onOpenSettings)
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (isRed) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFFF3B5C))
                        )
                    }
                    Text(
                        text = qualityInfo.badgeText,
                        color = if (isRed) Color(0xFFFFD8DF) else GlassClayTokens.TextSecondary,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Far right: ••• Options button opens Track Details
        ClayCircleButton(
            onClick = onOpenTrackDetails,
            size = 36.dp,
            contentDescription = "Track Details"
        ) {
            AppIcons.MoreDotsHorizontal(color = GlassClayTokens.TextPrimary, size = 16.dp)
        }
    }
}

@Composable
private fun PlayerBlurredBackdrop(
    artwork: ArtworkResult,
    isLiquidGlass: Boolean = false
) {
    Crossfade(
        targetState = artwork,
        animationSpec = tween(GlassClayTokens.DurationCrossfadeMs),
        label = "playerBgCrossfade"
    ) { art ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (isLiquidGlass) IosGlassTokens.Bg else Color.Transparent)
        ) {
            if (art.imageBitmap != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Image(
                    bitmap = art.imageBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 1.18f
                            scaleY = 1.18f
                            alpha = if (isLiquidGlass) 0.44f else 0.62f
                        }
                        .blur(if (isLiquidGlass) 28.dp else 32.dp)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops = if (isLiquidGlass) {
                                    arrayOf(
                                        0.0f to Color(0x99000000),
                                        0.40f to Color(0x55000000),
                                        0.76f to Color(0xBF000000),
                                        1.0f to Color(0xF0000000)
                                    )
                                } else {
                                    arrayOf(
                                        0.0f to Color(0x73060910),
                                        0.38f to Color(0x3D060910),
                                        0.76f to Color(0xA6060910),
                                        1.0f to Color(0xE005080E)
                                    )
                                }
                            )
                        )
                )
            } else {
                AmbientGradientBackground(palette = art.palette)
            }
        }
    }
}

@Composable
private fun AlbumCoverCarousel(
    items: List<QueueItem>,
    currentIndex: Int,
    isPlaying: Boolean,
    artworkLoader: ArtworkLoader,
    onPageSettledByUser: (Int) -> Unit,
    onTapCover: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pagerState = rememberPagerState(
        initialPage = currentIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)),
        pageCount = { items.size }
    )

    val latestCurrentIndex by rememberUpdatedState(currentIndex)
    val latestItems by rememberUpdatedState(items)
    val latestOnPageSettledByUser by rememberUpdatedState(onPageSettledByUser)

    var userDraggedPager by remember { mutableStateOf(false) }
    var initializedSync by remember { mutableStateOf(false) }
    var lastSyncedUid by remember { mutableStateOf(items.getOrNull(currentIndex)?.uid) }
    val activeTrackUid = items.getOrNull(currentIndex)?.uid

    // Track genuine finger drags so programmatic scrolls or shuffle reorders can never trigger a skip.
    LaunchedEffect(pagerState) {
        pagerState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) {
                userDraggedPager = true
            }
        }
    }

    LaunchedEffect(currentIndex, activeTrackUid, items.size) {
        val safeTarget = currentIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        val sameTrackReordered = initializedSync && activeTrackUid != null && activeTrackUid == lastSyncedUid
        lastSyncedUid = activeTrackUid

        if (!initializedSync || sameTrackReordered) {
            initializedSync = true
            userDraggedPager = false
            if (pagerState.currentPage != safeTarget || pagerState.currentPageOffsetFraction != 0f) {
                pagerState.scrollToPage(safeTarget)
            }
            return@LaunchedEffect
        }

        if (pagerState.currentPage != safeTarget) {
            userDraggedPager = false
            if (abs(safeTarget - pagerState.currentPage) == 1) {
                pagerState.animateScrollToPage(
                    page = safeTarget,
                    animationSpec = spring(stiffness = 250f, dampingRatio = 0.85f)
                )
            } else {
                pagerState.scrollToPage(safeTarget)
            }
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage to pagerState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { (settled, scrolling) ->
                if (!scrolling && userDraggedPager) {
                    userDraggedPager = false
                    val idxNow = latestCurrentIndex
                    val queueNow = latestItems
                    if (settled != idxNow && settled in queueNow.indices) {
                        lastSyncedUid = queueNow[settled].uid
                        latestOnPageSettledByUser(settled)
                    }
                }
            }
    }

    val playPauseScale by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.93f,
        animationSpec = spring(stiffness = 220f, dampingRatio = 0.78f),
        label = "pausedCoverScale"
    )

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        val coverSize = minOf(maxWidth * 0.72f, maxHeight * 0.88f, 300.dp)
        val horizontalPadding = ((maxWidth - coverSize) / 2f).coerceAtLeast(22.dp)

        HorizontalPager(
            state = pagerState,
            key = { idx -> items.getOrNull(idx)?.uid ?: idx },
            contentPadding = PaddingValues(horizontal = horizontalPadding),
            pageSpacing = 12.dp,
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxWidth()
        ) { page ->
            val item = items.getOrNull(page) ?: return@HorizontalPager
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val pageOffset = abs(
                            (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                        )
                        val carouselScale = if (pageOffset <= 1f) {
                            1f - pageOffset * 0.20f
                        } else {
                            (0.80f - (pageOffset - 1f) * 0.14f).coerceAtLeast(0.64f)
                        }
                        val centerWeight = (1f - pageOffset).coerceIn(0f, 1f)
                        val combinedScale = carouselScale * (1f - centerWeight * (1f - playPauseScale))

                        scaleX = combinedScale
                        scaleY = combinedScale
                        alpha = if (pageOffset <= 1f) {
                            1f - pageOffset * 0.58f
                        } else {
                            (0.42f * (1f - (pageOffset - 1f) / 0.9f)).coerceAtLeast(0f)
                        }
                        translationY = minOf(pageOffset, 1.5f) * 10.dp.toPx()
                    },
                contentAlignment = Alignment.Center
            ) {
                val coverShape = RoundedCornerShape(26.dp)
                val coverGlowAccent = LocalArtworkPalette.current.accent
                TrackArtworkBox(
                    track = item.track,
                    artworkLoader = artworkLoader,
                    shape = coverShape,
                    borderWidth = 1.dp,
                    borderColor = Color(0x30FFFFFF),
                    showMusicFallbackIcon = true,
                    modifier = Modifier
                        .size(coverSize)
                        .aspectRatio(1f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onTapCover
                        )
                        .drawBehind {
                            val glowCenter = Offset(size.width / 2f, size.height * 0.56f + 14.dp.toPx())
                            val glowRadius = size.maxDimension * 0.68f
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colorStops = arrayOf(
                                        0.0f to Color(if (isPlaying) 0x66000000 else 0x45000000),
                                        0.48f to coverGlowAccent.copy(alpha = if (isPlaying) 0.18f else 0.08f),
                                        1.0f to Color.Transparent
                                    ),
                                    center = glowCenter,
                                    radius = glowRadius
                                ),
                                radius = glowRadius,
                                center = glowCenter
                            )
                        }
                )
            }
        }
    }
}

@Composable
private fun TrackMetadataHeader(
    item: QueueItem,
    isFavorite: Boolean,
    sleepTimer: SleepTimerState,
    artworkLoader: ArtworkLoader,
    onOpenWheel: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenArtist: () -> Unit,
    onOpenAlbum: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val heartScale by animateFloatAsState(
        targetValue = if (isFavorite) 1.15f else 1f,
        animationSpec = spring(stiffness = 420f, dampingRatio = 0.52f),
        label = "favHeartScale"
    )

    AnimatedContent(
        targetState = item,
        transitionSpec = {
            (fadeIn(tween(240)) + slideInVertically(tween(240)) { it / 6 }) togetherWith
                (fadeOut(tween(150)) + slideOutVertically(tween(150)) { -it / 8 })
        },
        label = "trackMetadata"
    ) { active ->
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            // Row 1: Left-aligned bold Track Title (tappable -> Wheel) + Heart Favorite icon on right
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val wheelHidden = LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS &&
                    LocalLiquidGlassNavStyle.current == LiquidGlassNavStyle.GLASS_PILL_BAR
                Text(
                    text = active.track.title,
                    color = GlassClayTokens.TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                    lineHeight = 27.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(
                            enabled = !wheelHidden,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onOpenWheel
                        )
                )

                // Heart Favorite Button (adds/removes from dedicated "Favorites" playlist)
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .graphicsLayer {
                            scaleX = heartScale
                            scaleY = heartScale
                        }
                        .clip(CircleShape)
                        .background(if (isFavorite) Color(0x26FF3B6B) else Color.Transparent)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleFavorite()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AppIcons.Heart(
                        filled = isFavorite,
                        color = if (isFavorite) Color(0xFFFF3B6B) else GlassClayTokens.TextSecondary,
                        size = 22.dp
                    )
                }
            }

            // Row 2: Tappable Artist Name -> navigates directly to Artist's own page in Library
            Text(
                text = active.track.artistName,
                color = GlassClayTokens.TextSecondary,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenArtist)
                    .padding(vertical = 1.dp)
            )

            // Row 3: Low-profile smoked-glass album pill aligned cleanly below artist
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 3.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (active.track.albumName.isNotBlank()) {
                    val albumShape = RoundedCornerShape(999.dp)
                    Row(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .height(28.dp)
                            .clip(albumShape)
                            .background(Color(0xD8161720))
                            .border(
                                1.dp,
                                Brush.verticalGradient(listOf(Color(0x28FFFFFF), Color(0x12FFFFFF))),
                                albumShape
                            )
                            .clickable(onClick = onOpenAlbum)
                            .padding(start = 10.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = active.track.albumName,
                            color = GlassClayTokens.TextSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        TrackArtworkBox(
                            track = active.track,
                            artworkLoader = artworkLoader,
                            shape = RoundedCornerShape(999.dp),
                            borderWidth = 0.7.dp,
                            borderColor = Color(0x36FFFFFF),
                            modifier = Modifier.size(width = 22.dp, height = 16.dp)
                        )
                    }
                } else {
                    Spacer(Modifier.width(1.dp))
                }

                if (sleepTimer.isActive) {
                    MicroDspChip(
                        label = if (sleepTimer.stopAfterCurrentTrack) "END" else formatDurationMs(sleepTimer.remainingMs),
                        active = true,
                        accent = Color(0xFFFFB020),
                        onClick = onOpenSettings
                    )
                }
            }
        }
    }
}

@Composable
private fun MicroDspChip(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(999.dp)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(if (active) accent.copy(alpha = 0.18f) else Color(0x10FFFFFF))
            .border(0.9.dp, if (active) accent.copy(alpha = 0.55f) else Color(0x1EFFFFFF), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(if (active) accent else GlassClayTokens.TextMuted)
        )
        Text(
            text = label,
            color = if (active) accent else GlassClayTokens.TextMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun PlaybackControlsRow(
    isPlaying: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: QueueRepeatMode,
    accent: Color,
    onToggleShuffle: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onCycleRepeat: () -> Unit
) {
    val morphProgress by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = tween(durationMillis = 190),
        label = "playPauseMorph"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        ClayCircleButton(
            onClick = onToggleShuffle,
            size = 48.dp,
            isActive = shuffleEnabled,
            contentDescription = "Shuffle"
        ) {
            AppIcons.Shuffle(
                color = if (shuffleEnabled) accent else GlassClayTokens.TextSecondary,
                size = 20.dp
            )
        }

        ClayCircleButton(
            onClick = onPrevious,
            size = 56.dp,
            contentDescription = "Previous track"
        ) {
            AppIcons.Previous(color = GlassClayTokens.TextPrimary, size = 23.dp)
        }

        // Warm-glow center Play / Pause button with auto-contrast on dynamic accents
        val playIconColor = com.sniperoftdm.arbitalstar.ui.theme.adaptiveOnAccentColor(accent)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.drawBehind {
                val glowR = size.maxDimension * 0.85f
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to accent.copy(alpha = if (isPlaying) 0.36f else 0.18f),
                            0.55f to accent.copy(alpha = if (isPlaying) 0.12f else 0.05f),
                            1.0f to Color.Transparent
                        ),
                        center = center,
                        radius = glowR
                    ),
                    radius = glowR,
                    center = center
                )
            }
        ) {
            ClayCircleButton(
                onClick = onTogglePlay,
                size = 78.dp,
                isAccent = true,
                isActive = isPlaying,
                contentDescription = if (isPlaying) "Pause" else "Play"
            ) {
                AppIcons.PlayPauseMorph(
                    progress = morphProgress,
                    color = playIconColor,
                    modifier = Modifier.size(30.dp)
                )
            }
        }

        ClayCircleButton(
            onClick = onNext,
            size = 56.dp,
            contentDescription = "Next track"
        ) {
            AppIcons.Next(color = GlassClayTokens.TextPrimary, size = 23.dp)
        }

        val repeatActive = repeatMode != QueueRepeatMode.OFF
        ClayCircleButton(
            onClick = onCycleRepeat,
            size = 48.dp,
            isActive = repeatActive,
            contentDescription = "Repeat mode"
        ) {
            AppIcons.Repeat(
                color = if (repeatActive) accent else GlassClayTokens.TextSecondary,
                mode = repeatMode,
                size = 20.dp
            )
        }
    }
}

@Composable
private fun EmptyQueuePlayerState(
    isLoading: Boolean,
    showDemoPrompt: Boolean,
    onPlayDemo: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenWheel: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val accent = LocalArtworkPalette.current.accent

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Keep consistent top bar even when empty
        PlayerTopBar(
            qualityInfo = null,
            showQualityBadge = false,
            onOpenLibrary = onOpenLibrary,
            onOpenSettings = onOpenSettings,
            onOpenTrackDetails = onOpenSettings
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 28.dp,
                contentPadding = PaddingValues(28.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    val shape = RoundedCornerShape(24.dp)
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(shape)
                            .background(
                                Brush.linearGradient(
                                    listOf(GlassClayTokens.ClayFocusedTop, GlassClayTokens.ClayFocusedBottom)
                                )
                            )
                            .border(1.dp, accent.copy(alpha = 0.42f), shape),
                        contentAlignment = Alignment.Center
                    ) {
                        AppIcons.MusicNote(color = accent, size = 34.dp)
                    }

                    Text(
                        text = "Nothing Playing",
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Pick a song, album, or playlist from your library to start lossless & 8D spatial playback.",
                        color = GlassClayTokens.TextSecondary,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp
                    )

                    Spacer(Modifier.height(4.dp))

                    if (showDemoPrompt) {
                        ClayButton(
                            onClick = onPlayDemo,
                            enabled = !isLoading,
                            isAccent = true,
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(vertical = 14.dp)
                        ) {
                            AppIcons.SpatialOrbits(color = GlassClayTokens.TextOnAccent, size = 18.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (isLoading) "Preparing 8D Demo..." else "Play 8D Demo Track",
                                color = GlassClayTokens.TextOnAccent,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    ClayButton(
                        onClick = onOpenLibrary,
                        isAccent = !showDemoPrompt,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = if (showDemoPrompt) 12.dp else 14.dp)
                    ) {
                        Text(
                            text = "Browse Library",
                            color = if (showDemoPrompt) GlassClayTokens.TextPrimary else GlassClayTokens.TextOnAccent,
                            fontSize = if (showDemoPrompt) 14.sp else 15.sp,
                            fontWeight = if (showDemoPrompt) FontWeight.SemiBold else FontWeight.Bold
                        )
                    }

                    ClayButton(
                        onClick = onOpenWheel,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 12.dp)
                    ) {
                        Text(
                            text = "Open Navigation Wheel",
                            color = GlassClayTokens.TextSecondary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}
