// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.player.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.sniperoftdm.arbitalstar.app.ArtworkLoader
import com.sniperoftdm.arbitalstar.queue.QueueItem
import com.sniperoftdm.arbitalstar.ui.common.TrackArtworkBox
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette
import kotlin.math.abs
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
internal fun AlbumCoverCarousel(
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
