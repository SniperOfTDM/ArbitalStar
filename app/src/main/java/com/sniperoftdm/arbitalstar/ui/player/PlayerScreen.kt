package com.sniperoftdm.arbitalstar.ui.player

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sniperoftdm.arbitalstar.app.ArtworkResult
import com.sniperoftdm.arbitalstar.queue.QueueItem
import com.sniperoftdm.arbitalstar.queue.RepeatMode as QueueRepeatMode
import com.sniperoftdm.arbitalstar.ui.common.AmbientGradientBackground
import com.sniperoftdm.arbitalstar.ui.common.AppIcons
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.ClayCircleButton
import com.sniperoftdm.arbitalstar.ui.common.ClaySlider
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.common.TrackArtworkBox
import com.sniperoftdm.arbitalstar.ui.common.formatDurationMs
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette
import com.sniperoftdm.arbitalstar.ui.viewmodel.PlaybackViewModel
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
    val isLoadingTrack by playbackViewModel.isLoadingTrack.collectAsStateWithLifecycle()
    val playbackError by playbackViewModel.playbackError.collectAsStateWithLifecycle()
    val isHrtfEnabled by playbackViewModel.isHrtfEnabled.collectAsStateWithLifecycle()
    val eqEnabled by playbackViewModel.eqEnabled.collectAsStateWithLifecycle()

    val accent = LocalArtworkPalette.current.accent

    Box(modifier = Modifier.fillMaxSize()) {
        // Crossfading blurred album art background
        PlayerBlurredBackdrop(artwork = currentArtwork)

        if (queueState.items.isEmpty() || currentItem == null) {
            EmptyQueuePlayerState(
                isLoading = isLoadingTrack,
                onPlayDemo = { playbackViewModel.playDemoShowcase() },
                onOpenLibrary = onOpenLibrary,
                onOpenWheel = onOpenWheel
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
                // TOP BAR: 1-tap DSP Status Pills (8D HRTF, EQ) + Wheel shortcut
                PlayerTopDspBar(
                    isHrtfEnabled = isHrtfEnabled,
                    eqEnabled = eqEnabled,
                    accent = accent,
                    onOpenSpatial = onOpenSpatial,
                    onOpenEqualizer = onOpenEqualizer,
                    onOpenWheel = onOpenWheel
                )

                // CENTER: Swipeable Album Cover Carousel
                AlbumCoverCarousel(
                    items = queueState.items,
                    currentIndex = queueState.currentIndex.coerceIn(0, queueState.items.lastIndex),
                    isPlaying = isPlaying,
                    artworkLoader = playbackViewModel.artworkLoader,
                    onPageSettledByUser = { index -> playbackViewModel.jumpTo(index) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )

                // LOWER STACK: Track Info + Seek Bar + Controls
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    // Track Title (tappable -> opens Wheel) + Artist + Album
                    TrackMetadataHeader(
                        item = activeItem,
                        accent = accent,
                        onOpenWheel = onOpenWheel
                    )

                    // Glass Seek Bar reading ONLY positionMs / durationMs StateFlows
                    PlayerSeekPanel(
                        positionMs = positionMs,
                        durationMs = effectiveDurationMs,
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
                .padding(top = 12.dp)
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
                .padding(horizontal = 18.dp, vertical = 12.dp)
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
private fun PlayerTopDspBar(
    isHrtfEnabled: Boolean,
    eqEnabled: Boolean,
    accent: Color,
    onOpenSpatial: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenWheel: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DspQuickPill(
                label = "8D HRTF",
                active = isHrtfEnabled,
                accent = accent,
                onClick = onOpenSpatial
            )
            DspQuickPill(
                label = "EQ",
                active = eqEnabled,
                accent = accent,
                onClick = onOpenEqualizer
            )
        }

        val pillShape = RoundedCornerShape(999.dp)
        Row(
            modifier = Modifier
                .clip(pillShape)
                .background(Color(0x14FFFFFF))
                .border(1.dp, Color(0x24FFFFFF), pillShape)
                .clickable(onClick = onOpenWheel)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AppIcons.LibraryStacks(color = GlassClayTokens.TextSecondary, size = 14.dp)
            Text(
                text = "Wheel",
                color = GlassClayTokens.TextSecondary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun DspQuickPill(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    val pillShape = RoundedCornerShape(999.dp)
    Row(
        modifier = Modifier
            .clip(pillShape)
            .background(if (active) accent.copy(alpha = 0.18f) else Color(0x12FFFFFF))
            .border(
                width = 1.dp,
                color = if (active) accent.copy(alpha = 0.55f) else Color(0x22FFFFFF),
                shape = pillShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(if (active) accent else GlassClayTokens.TextMuted)
        )
        Text(
            text = label,
            color = if (active) accent else GlassClayTokens.TextSecondary,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.3.sp
        )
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
    artworkLoader: com.sniperoftdm.arbitalstar.app.ArtworkLoader,
    onPageSettledByUser: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val pagerState = rememberPagerState(
        initialPage = currentIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)),
        pageCount = { items.size }
    )

    // Guard against feedback loops between pager settle and external currentIndex updates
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
        targetValue = if (isPlaying) 1f else 0.92f,
        animationSpec = spring(stiffness = 220f, dampingRatio = 0.78f),
        label = "pausedCoverScale"
    )

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        val coverSize = minOf(maxWidth * 0.68f, maxHeight * 0.84f, 280.dp)
        val horizontalPadding = ((maxWidth - coverSize) / 2f).coerceAtLeast(24.dp)

        HorizontalPager(
            state = pagerState,
            key = { idx -> items.getOrNull(idx)?.uid ?: idx },
            contentPadding = PaddingValues(horizontal = horizontalPadding),
            pageSpacing = 8.dp,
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
                            1f - pageOffset * 0.22f
                        } else {
                            (0.78f - (pageOffset - 1f) * 0.14f).coerceAtLeast(0.62f)
                        }
                        val centerWeight = (1f - pageOffset).coerceIn(0f, 1f)
                        val combinedScale = carouselScale * (1f - centerWeight * (1f - playPauseScale))

                        scaleX = combinedScale
                        scaleY = combinedScale
                        alpha = if (pageOffset <= 1f) {
                            1f - pageOffset * 0.60f
                        } else {
                            (0.40f * (1f - (pageOffset - 1f) / 0.9f)).coerceAtLeast(0f)
                        }
                        translationY = minOf(pageOffset, 1.5f) * 10.dp.toPx()
                    },
                contentAlignment = Alignment.Center
            ) {
                val coverShape = RoundedCornerShape(30.dp)
                TrackArtworkBox(
                    track = item.track,
                    artworkLoader = artworkLoader,
                    shape = coverShape,
                    showMusicFallbackIcon = true,
                    modifier = Modifier
                        .size(coverSize)
                        .aspectRatio(1f)
                        .drawBehind {
                            val r = 30.dp.toPx()
                            drawRoundRect(
                                color = Color(if (isPlaying) 0x8F000000 else 0x66000000),
                                topLeft = Offset(0f, 18.dp.toPx()),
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
    accent: Color,
    onOpenWheel: () -> Unit
) {
    val infinite = rememberInfiniteTransition(label = "chevronPulse")
    val chevronShift by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 2.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "chevronY"
    )
    val chevronScale by infinite.animateFloat(
        initialValue = 1f,
        targetValue = 1.07f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "chevronScale"
    )

    AnimatedContent(
        targetState = item,
        transitionSpec = {
            (fadeIn(tween(260)) + slideInVertically(tween(260)) { it / 6 }) togetherWith
                (fadeOut(tween(150)) + slideOutVertically(tween(150)) { -it / 8 })
        },
        label = "trackMetadata"
    ) { active ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Tappable title pill with pulsing chevron opens Navigation Wheel
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onOpenWheel
                    )
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = active.track.title,
                    color = GlassClayTokens.TextPrimary,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )

                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .graphicsLayer {
                            translationY = chevronShift.dp.toPx()
                            scaleX = chevronScale
                            scaleY = chevronScale
                        }
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.16f))
                        .border(1.dp, accent.copy(alpha = 0.36f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    AppIcons.ChevronDown(color = accent, size = 12.dp)
                }
            }

            Spacer(Modifier.height(4.dp))

            Text(
                text = active.track.artistName,
                color = accent,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (active.track.albumName.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = active.track.albumName,
                    color = GlassClayTokens.TextMuted,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PlayerSeekPanel(
    positionMs: Long,
    durationMs: Long,
    accent: Color,
    onSeekRelease: (Long) -> Unit
) {
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    val safeDuration = durationMs.coerceAtLeast(1L)
    val liveFraction = (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val displayFraction = if (isScrubbing) scrubFraction else liveFraction
    val displayPositionMs = if (isScrubbing) (scrubFraction * safeDuration).toLong() else positionMs

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            ClaySlider(
                value = displayFraction,
                onValueChange = { next ->
                    isScrubbing = true
                    scrubFraction = next
                },
                onValueChangeFinished = {
                    val target = (scrubFraction * safeDuration).toLong().coerceIn(0L, safeDuration)
                    isScrubbing = false
                    onSeekRelease(target)
                },
                valueRange = 0f..1f,
                trackHeight = 8.dp,
                thumbSize = 22.dp,
                accentColor = accent
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = formatDurationMs(displayPositionMs),
                    color = GlassClayTokens.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = formatDurationMs(durationMs),
                    color = GlassClayTokens.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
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
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Shuffle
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

        // Previous
        ClayCircleButton(
            onClick = onPrevious,
            size = 58.dp,
            contentDescription = "Previous track"
        ) {
            AppIcons.Previous(color = GlassClayTokens.TextPrimary, size = 24.dp)
        }

        // Big Clay Play / Pause
        ClayCircleButton(
            onClick = onTogglePlay,
            size = 80.dp,
            isAccent = true,
            contentDescription = if (isPlaying) "Pause" else "Play"
        ) {
            AppIcons.PlayPauseMorph(
                progress = morphProgress,
                color = Color(0xFF051621),
                modifier = Modifier.size(32.dp)
            )
        }

        // Next
        ClayCircleButton(
            onClick = onNext,
            size = 58.dp,
            contentDescription = "Next track"
        ) {
            AppIcons.Next(color = GlassClayTokens.TextPrimary, size = 24.dp)
        }

        // Repeat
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
    onOpenWheel: () -> Unit
) {
    val accent = LocalArtworkPalette.current.accent

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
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
