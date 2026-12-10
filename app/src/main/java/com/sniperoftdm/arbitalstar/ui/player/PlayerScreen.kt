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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.sniperoftdm.arbitalstar.app.ArtworkLoader
import com.sniperoftdm.arbitalstar.app.ArtworkResult
import com.sniperoftdm.arbitalstar.extractors.AudioQualityInfo
import com.sniperoftdm.arbitalstar.extractors.LyricsExtractor
import com.sniperoftdm.arbitalstar.extractors.TrackLyrics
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
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette
import com.sniperoftdm.arbitalstar.ui.viewmodel.PlaybackViewModel
import com.sniperoftdm.arbitalstar.ui.viewmodel.SleepTimerState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs

@Composable
fun PlayerScreen(
    playbackViewModel: PlaybackViewModel,
    onOpenWheel: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenSpatial: () -> Unit,
    onOpenSettings: () -> Unit = {},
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
    val playbackError by playbackViewModel.playbackError.collectAsStateWithLifecycle()
    val isHrtfEnabled by playbackViewModel.isHrtfEnabled.collectAsStateWithLifecycle()
    val eqEnabled by playbackViewModel.eqEnabled.collectAsStateWithLifecycle()
    val sleepTimer by playbackViewModel.sleepTimer.collectAsStateWithLifecycle()

    var showLyrics by remember { mutableStateOf(false) }
    val accent = LocalArtworkPalette.current.accent

    Box(modifier = Modifier.fillMaxSize()) {
        // Crossfading blurred album art background
        PlayerBlurredBackdrop(artwork = currentArtwork)

        if (queueState.items.isEmpty() || currentItem == null) {
            EmptyQueuePlayerState(
                isLoading = isLoadingTrack,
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
                    .padding(top = 8.dp, bottom = 74.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // TOP BAR: Down-Arrow (-> Library) | NOW PLAYING | Optional Red Audio Badge | ••• (-> Settings)
                PlayerTopBar(
                    qualityInfo = currentQuality,
                    showQualityBadge = appSettings.showAudioQualityBadge,
                    onOpenLibrary = onOpenLibrary,
                    onOpenSettings = onOpenSettings
                )

                // CENTER: Swipeable Album Cover Carousel OR Synced LRC Lyrics Panel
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
                            onSeekTo = { targetMs -> playbackViewModel.seekTo(targetMs) },
                            onClose = { showLyrics = false },
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 22.dp, vertical = 10.dp)
                        )
                    } else {
                        AlbumCoverCarousel(
                            items = queueState.items,
                            currentIndex = queueState.currentIndex.coerceIn(0, queueState.items.lastIndex),
                            isPlaying = isPlaying,
                            artworkLoader = playbackViewModel.artworkLoader,
                            onPageSettledByUser = { index -> playbackViewModel.jumpTo(index) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                // LOWER STACK: Track Info (Title->Wheel + Heart Fav + Artist->Artist Page + Album Pill) + Waveform + Controls
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    TrackMetadataHeader(
                        item = activeItem,
                        isFavorite = isFavorite,
                        isHrtfEnabled = isHrtfEnabled,
                        eqEnabled = eqEnabled,
                        showLyrics = showLyrics,
                        hasLyrics = currentLyrics != null,
                        sleepTimer = sleepTimer,
                        accent = accent,
                        artworkLoader = playbackViewModel.artworkLoader,
                        onOpenWheel = onOpenWheel,
                        onToggleFavorite = { playbackViewModel.toggleFavoriteCurrentTrack() },
                        onToggleLyrics = { showLyrics = !showLyrics },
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
                        onOpenSpatial = onOpenSpatial,
                        onOpenEqualizer = onOpenEqualizer,
                        onOpenSettings = onOpenSettings
                    )

                    // Spotify-style acoustic bass/energy waveform seek bar (preloaded at <= 30s remaining)
                    WaveformSeekBar(
                        positionMs = positionMs,
                        durationMs = effectiveDurationMs,
                        waveform = currentWaveform,
                        accent = accent,
                        onSeekRelease = { targetMs -> playbackViewModel.seekTo(targetMs) }
                    )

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
                onRemoveAt = { idx -> playbackViewModel.removeAt(idx) }
            )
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
    onOpenSettings: () -> Unit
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
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Far right: ••• Options button opens SettingsScreen
        ClayCircleButton(
            onClick = onOpenSettings,
            size = 36.dp,
            contentDescription = "Open Settings"
        ) {
            AppIcons.MoreDotsHorizontal(color = GlassClayTokens.TextPrimary, size = 16.dp)
        }
    }
}

@Composable
private fun PlayerBlurredBackdrop(artwork: ArtworkResult) {
    Crossfade(
        targetState = artwork,
        animationSpec = tween(GlassClayTokens.DurationCrossfadeMs),
        label = "playerBgCrossfade"
    ) { art ->
        Box(modifier = Modifier.fillMaxSize()) {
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
                            alpha = 0.62f
                        }
                        .blur(56.dp)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color(0x73060910),
                                    0.38f to Color(0x3D060910),
                                    0.76f to Color(0xA6060910),
                                    1.0f to Color(0xE005080E)
                                )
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
    modifier: Modifier = Modifier
) {
    val pagerState = rememberPagerState(
        initialPage = currentIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)),
        pageCount = { items.size }
    )

    var programmaticTarget by remember { mutableIntStateOf(currentIndex) }
    var initializedSync by remember { mutableStateOf(false) }

    LaunchedEffect(currentIndex, items.size) {
        val safeTarget = currentIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        if (!initializedSync) {
            initializedSync = true
            programmaticTarget = safeTarget
            if (pagerState.currentPage != safeTarget) {
                pagerState.scrollToPage(safeTarget)
            }
            return@LaunchedEffect
        }
        if (pagerState.currentPage != safeTarget && !pagerState.isScrollInProgress) {
            programmaticTarget = safeTarget
            pagerState.animateScrollToPage(
                page = safeTarget,
                animationSpec = spring(stiffness = 250f, dampingRatio = 0.85f)
            )
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { settled ->
                if (settled == programmaticTarget) {
                    programmaticTarget = -1
                } else if (settled != currentIndex && settled in items.indices) {
                    programmaticTarget = settled
                    onPageSettledByUser(settled)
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
                TrackArtworkBox(
                    track = item.track,
                    artworkLoader = artworkLoader,
                    shape = coverShape,
                    borderWidth = 1.4.dp,
                    borderColor = Color(0x52FFFFFF),
                    showMusicFallbackIcon = true,
                    modifier = Modifier
                        .size(coverSize)
                        .aspectRatio(1f)
                        .drawBehind {
                            val r = 26.dp.toPx()
                            drawRoundRect(
                                color = Color(if (isPlaying) 0x8F000000 else 0x66000000),
                                topLeft = Offset(0f, 16.dp.toPx()),
                                size = size,
                                cornerRadius = CornerRadius(r, r)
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
    isHrtfEnabled: Boolean,
    eqEnabled: Boolean,
    showLyrics: Boolean,
    hasLyrics: Boolean,
    sleepTimer: SleepTimerState,
    accent: Color,
    artworkLoader: ArtworkLoader,
    onOpenWheel: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleLyrics: () -> Unit,
    onOpenArtist: () -> Unit,
    onOpenAlbum: () -> Unit,
    onOpenSpatial: () -> Unit,
    onOpenEqualizer: () -> Unit,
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

            // Row 3: Album pill with squeezed album art cover on the right + subtle DSP status chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (active.track.albumName.isNotBlank()) {
                    val albumShape = RoundedCornerShape(9.dp)
                    Row(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clip(albumShape)
                            .background(Color(0x16FFFFFF))
                            .border(0.9.dp, Color(0x24FFFFFF), albumShape)
                            .clickable(onClick = onOpenAlbum)
                            .padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = active.track.albumName,
                            color = GlassClayTokens.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        // Squeezed mini album art thumbnail on the right side
                        TrackArtworkBox(
                            track = active.track,
                            artworkLoader = artworkLoader,
                            shape = RoundedCornerShape(5.dp),
                            borderWidth = 0.7.dp,
                            borderColor = Color(0x45FFFFFF),
                            modifier = Modifier.size(width = 24.dp, height = 16.dp)
                        )
                    }
                } else {
                    Spacer(Modifier.width(1.dp))
                }

                // Compact quick DSP pills (LYR / 8D / EQ / active Sleep Timer) tucked cleanly on the right
                Row(
                    modifier = Modifier.padding(start = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (sleepTimer.isActive) {
                        MicroDspChip(
                            label = if (sleepTimer.stopAfterCurrentTrack) "END" else formatDurationMs(sleepTimer.remainingMs),
                            active = true,
                            accent = Color(0xFFFFB020),
                            onClick = onOpenSettings
                        )
                    }
                    MicroDspChip(
                        label = "LYR",
                        active = showLyrics || hasLyrics,
                        accent = if (showLyrics) accent else GlassClayTokens.TextSecondary,
                        onClick = onToggleLyrics
                    )
                    MicroDspChip(
                        label = "8D",
                        active = isHrtfEnabled,
                        accent = accent,
                        onClick = onOpenSpatial
                    )
                    MicroDspChip(
                        label = "EQ",
                        active = eqEnabled,
                        accent = accent,
                        onClick = onOpenEqualizer
                    )
                }
            }
        }
    }
}

@Composable
private fun SyncedLyricsPane(
    lyrics: TrackLyrics?,
    positionMs: Long,
    accent: Color,
    onSeekTo: (Long) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val activeIdx = remember(lyrics, positionMs) {
        if (lyrics != null) LyricsExtractor.activeLineIndex(lyrics, positionMs) else -1
    }

    LaunchedEffect(activeIdx) {
        if (activeIdx >= 0) {
            listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0))
        }
    }

    GlassCard(
        modifier = modifier,
        cornerRadius = 26.dp,
        backgroundColor = Color(0xB80A1020),
        borderColor = accent.copy(alpha = 0.34f),
        contentPadding = PaddingValues(18.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (lyrics?.isSynced == true) "SYNCED LYRICS · TAP LINE TO SEEK" else "LYRICS",
                    color = accent,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.9.sp
                )
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(0x1CFFFFFF))
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center
                ) {
                    AppIcons.Close(color = GlassClayTokens.TextPrimary, size = 13.dp)
                }
            }

            Spacer(Modifier.height(10.dp))

            if (lyrics == null || lyrics.lines.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "No .lrc lyrics file found",
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Place a matching .lrc file next to this song, or play the 8D Demo Track for live synced lyrics.",
                            color = GlassClayTokens.TextSecondary,
                            fontSize = 12.5.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = 18.sp
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(vertical = 8.dp)
                ) {
                    itemsIndexed(lyrics.lines) { index, line ->
                        val isActive = lyrics.isSynced && index == activeIdx
                        Text(
                            text = line.text,
                            color = when {
                                isActive -> Color.White
                                lyrics.isSynced && index < activeIdx -> GlassClayTokens.TextMuted
                                else -> GlassClayTokens.TextSecondary
                            },
                            fontSize = if (isActive) 19.sp else 15.sp,
                            fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.Medium,
                            lineHeight = if (isActive) 25.sp else 21.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .then(
                                    if (lyrics.isSynced) {
                                        Modifier.clickable { onSeekTo(line.timestampMs) }
                                    } else {
                                        Modifier
                                    }
                                )
                                .padding(vertical = 3.dp, horizontal = 4.dp)
                        )
                    }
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

        // Sculpted Clay Center Play / Pause matching Mockup 2
        ClayCircleButton(
            onClick = onTogglePlay,
            size = 78.dp,
            isActive = isPlaying,
            contentDescription = if (isPlaying) "Pause" else "Play"
        ) {
            AppIcons.PlayPauseMorph(
                progress = morphProgress,
                color = Color.White,
                modifier = Modifier.size(30.dp)
            )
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
            onOpenSettings = onOpenSettings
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

                    ClayButton(
                        onClick = onOpenLibrary,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 12.dp)
                    ) {
                        Text(
                            text = "Browse Library",
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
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
