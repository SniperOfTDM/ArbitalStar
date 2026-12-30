// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.sniperoftdm.arbitalstar.app.ArtworkLoader
import com.sniperoftdm.arbitalstar.queue.QueueItem
import com.sniperoftdm.arbitalstar.queue.QueueState
import com.sniperoftdm.arbitalstar.ui.common.AppIcons
import com.sniperoftdm.arbitalstar.ui.common.PlayingBarsIndicator
import com.sniperoftdm.arbitalstar.ui.common.TrackArtworkBox
import com.sniperoftdm.arbitalstar.ui.common.formatDurationMs
import com.sniperoftdm.arbitalstar.ui.common.segmentedRowShape
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Draggable bottom "Next:" peek sheet ported from player.html + queue reorder/swipe gestures.
 * - Rests cleanly at bottom showing grabber + "Next: <title> · <artist>".
 * - Drag up or tap handle to spring open; backdrop fades in smoothly.
 * - Rows: tap to jumpTo, swipe left to removeAt, drag handle to reorder (move).
 */
@Composable
fun QueuePeekSheet(
    queueState: QueueState,
    isPlaying: Boolean,
    artworkLoader: ArtworkLoader,
    onJumpTo: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onRemoveAt: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalArtworkPalette.current.accent
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    var isOpen by rememberSaveable { mutableStateOf(false) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val totalHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val sheetHeightDp = maxHeight * 0.68f
        val sheetHeightPx = with(density) { sheetHeightDp.toPx() }
        val peekHeightPx = with(density) { 68.dp.toPx() }
        val maxOffsetPx = (sheetHeightPx - peekHeightPx).coerceAtLeast(120f)

        val offsetY = remember { Animatable(maxOffsetPx) }

        LaunchedEffect(maxOffsetPx) {
            offsetY.snapTo(if (isOpen) 0f else maxOffsetPx)
        }

        fun animateSheet(open: Boolean) {
            isOpen = open
            scope.launch {
                offsetY.animateTo(
                    targetValue = if (open) 0f else maxOffsetPx,
                    animationSpec = spring(stiffness = 260f, dampingRatio = 0.82f)
                )
            }
        }

        BackHandler(enabled = isOpen) {
            animateSheet(false)
        }

        val progress = (1f - (offsetY.value / maxOffsetPx)).coerceIn(0f, 1f)

        // Strong dark backdrop behind open sheet so Now Playing art & controls vanish cleanly
        if (progress > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = progress }
                    .background(Color(0xDC000000))
                    .then(
                        if (isOpen) {
                            Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { animateSheet(false) }
                        } else {
                            Modifier
                        }
                    )
            )
        }

        val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        val glassAlpha = (progress * 1.85f).coerceIn(0f, 1f)
        val bodyAlpha = ((progress - 0.08f) / 0.92f).coerceIn(0f, 1f)

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(sheetHeightDp)
                .graphicsLayer {
                    translationY = offsetY.value
                }
                .clip(sheetShape)
        ) {
            // Opaque smoked glass sheet container so album art & buttons never bleed through
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = glassAlpha }
                    .background(Color(0xFE0B0C12))
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color(0x16FFFFFF),
                                0.14f to Color.Transparent
                            )
                        )
                    )
                    .border(
                        width = 1.dp,
                        brush = com.sniperoftdm.arbitalstar.ui.common.directionalGlassRim(),
                        shape = sheetShape
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
            ) {
                // Draggable & tappable peek handle
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(maxOffsetPx) {
                            var moved = 0f
                            detectVerticalDragGestures(
                                onDragStart = { moved = 0f },
                                onVerticalDrag = { change, dragAmount ->
                                    change.consume()
                                    moved += kotlin.math.abs(dragAmount)
                                    val next = (offsetY.value + dragAmount).coerceIn(-24f, maxOffsetPx + 24f)
                                    scope.launch { offsetY.snapTo(next) }
                                },
                                onDragEnd = {
                                    if (moved < 8f) {
                                        animateSheet(!isOpen)
                                    } else {
                                        val threshold = if (isOpen) maxOffsetPx * 0.28f else maxOffsetPx * 0.72f
                                        animateSheet(offsetY.value < threshold)
                                    }
                                },
                                onDragCancel = {
                                    animateSheet(isOpen)
                                }
                            )
                        }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { animateSheet(!isOpen) }
                        .padding(horizontal = 22.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(38.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(if (isOpen) 0x5CFFFFFF else 0x38FFFFFF))
                    )

                    val nextItem = queueState.nextItem
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (nextItem != null && nextItem.uid != queueState.currentItem?.uid) {
                            Text(
                                text = buildAnnotatedString {
                                    withStyle(SpanStyle(color = accent, fontWeight = FontWeight.Bold, fontSize = 12.sp)) {
                                        append("Next: ")
                                    }
                                    withStyle(SpanStyle(color = GlassClayTokens.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)) {
                                        append(nextItem.track.title)
                                    }
                                    if (nextItem.track.artistName.isNotBlank()) {
                                        withStyle(SpanStyle(color = GlassClayTokens.TextMuted, fontWeight = FontWeight.Normal, fontSize = 12.sp)) {
                                            append(" · ${nextItem.track.artistName}")
                                        }
                                    }
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                        } else {
                            Text(
                                text = "Queue",
                                color = accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "${queueState.size} ${if (queueState.size == 1) "track" else "tracks"}",
                                color = GlassClayTokens.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                // Subtle divider when open
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp)
                        .height(1.dp)
                        .graphicsLayer { alpha = glassAlpha }
                        .background(Color(0x18FFFFFF))
                )

                // Queue body list
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .graphicsLayer { alpha = bodyAlpha }
                ) {
                    if (queueState.items.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Queue is empty",
                                color = GlassClayTokens.TextMuted,
                                fontSize = 14.sp
                            )
                        }
                    } else {
                        var draggingIndex by remember { mutableIntStateOf(-1) }
                        var dragDeltaY by remember { mutableFloatStateOf(0f) }
                        val rowStepPx = with(density) { 70.dp.toPx() }

                        val latestItems by rememberUpdatedState(queueState.items)
                        val latestOnMove by rememberUpdatedState(onMove)

                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 12.dp,
                                bottom = 24.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            item(key = "header") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 9.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "UP NEXT & QUEUE",
                                        color = GlassClayTokens.TextMuted,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.sp
                                    )
                                    Text(
                                        text = "Drag handle · Swipe left",
                                        color = GlassClayTokens.TextMuted,
                                        fontSize = 11.sp
                                    )
                                }
                            }

                            itemsIndexed(
                                items = queueState.items,
                                key = { _, item -> item.uid }
                            ) { index, item ->
                                val isCurrent = index == queueState.currentIndex
                                val isBeingDragged = index == draggingIndex

                                QueueTrackRow(
                                    item = item,
                                    isCurrent = isCurrent,
                                    isPlaying = isPlaying,
                                    isLifted = isBeingDragged,
                                    dragOffsetY = if (isBeingDragged) dragDeltaY else 0f,
                                    rowShape = segmentedRowShape(index, queueState.items.size),
                                    artworkLoader = artworkLoader,
                                    onTap = { onJumpTo(index) },
                                    onRemove = { onRemoveAt(index) },
                                    onDragHandleStart = {
                                        draggingIndex = index
                                        dragDeltaY = 0f
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    },
                                    onDragHandleDelta = { deltaY ->
                                        if (draggingIndex < 0) return@QueueTrackRow
                                        dragDeltaY += deltaY
                                        val stepShift = (dragDeltaY / rowStepPx).roundToInt()
                                        if (stepShift != 0) {
                                            val target = (draggingIndex + stepShift)
                                                .coerceIn(0, latestItems.lastIndex)
                                            if (target != draggingIndex) {
                                                latestOnMove(draggingIndex, target)
                                                dragDeltaY -= (target - draggingIndex) * rowStepPx
                                                draggingIndex = target
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                        }
                                    },
                                    onDragHandleEnd = {
                                        draggingIndex = -1
                                        dragDeltaY = 0f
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

@Composable
private fun QueueTrackRow(
    item: QueueItem,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isLifted: Boolean,
    dragOffsetY: Float,
    rowShape: Shape,
    artworkLoader: ArtworkLoader,
    onTap: () -> Unit,
    onRemove: () -> Unit,
    onDragHandleStart: () -> Unit,
    onDragHandleDelta: (Float) -> Unit,
    onDragHandleEnd: () -> Unit
) {
    val accent = LocalArtworkPalette.current.accent
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val swipeThresholdPx = with(density) { 88.dp.toPx() }
    val maxSwipePx = with(density) { 150.dp.toPx() }
    val swipeOffsetX = remember(item.uid) { Animatable(0f) }

    val latestOnRemove by rememberUpdatedState(onRemove)
    val latestOnDragStart by rememberUpdatedState(onDragHandleStart)
    val latestOnDragDelta by rememberUpdatedState(onDragHandleDelta)
    val latestOnDragEnd by rememberUpdatedState(onDragHandleEnd)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(if (isLifted) 10f else 0f)
            .graphicsLayer {
                translationY = dragOffsetY
                scaleX = if (isLifted) 1.03f else 1f
                scaleY = if (isLifted) 1.03f else 1f
            }
            .clip(rowShape)
    ) {
        // Red swipe-to-remove background
        if (swipeOffsetX.value < -4f) {
            Row(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                GlassClayTokens.Danger.copy(alpha = 0.2f),
                                GlassClayTokens.Danger.copy(alpha = 0.85f)
                            )
                        )
                    )
                    .padding(end = 18.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppIcons.Trash(color = Color.White, size = 16.dp)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Remove",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Foreground row matching Library SegmentedStack style
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = swipeOffsetX.value }
                .clip(rowShape)
                .background(if (isLifted) Color(0xFF242736) else Color(0xEB181922))
                .background(if (isCurrent && !isLifted) Color(0x1FEAB884) else Color.Transparent)
                .border(
                    width = 1.dp,
                    color = when {
                        isLifted -> Color(0x88EAB884)
                        isCurrent -> Color(0x66EAB884)
                        else -> Color(0x10FFFFFF)
                    },
                    shape = rowShape
                )
                .pointerInput(item.uid) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val next = (swipeOffsetX.value + dragAmount).coerceIn(-maxSwipePx, 0f)
                            scope.launch { swipeOffsetX.snapTo(next) }
                        },
                        onDragEnd = {
                            if (swipeOffsetX.value < -swipeThresholdPx) {
                                latestOnRemove()
                            } else {
                                scope.launch {
                                    swipeOffsetX.animateTo(
                                        0f,
                                        spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.78f)
                                    )
                                }
                            }
                        },
                        onDragCancel = {
                            scope.launch { swipeOffsetX.animateTo(0f) }
                        }
                    )
                }
                .clickable(onClick = onTap)
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            TrackArtworkBox(
                track = item.track,
                artworkLoader = artworkLoader,
                modifier = Modifier.size(44.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                if (isCurrent) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0x7A050A16)),
                        contentAlignment = Alignment.Center
                    ) {
                        PlayingBarsIndicator(isPlaying = isPlaying, color = accent)
                    }
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.track.title,
                    color = if (isCurrent) Color(0xFFF4D8B8) else GlassClayTokens.TextPrimary,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.track.artistName,
                    color = Color(0xFFA6A3B4),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Text(
                text = formatDurationMs(item.track.durationMs),
                color = Color(0xFF7C798C),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = FontFamily.Monospace,
                style = TextStyle(fontFeatureSettings = "tnum")
            )

            // Drag handle for reordering
            Box(
                modifier = Modifier
                    .size(width = 34.dp, height = 36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isLifted) accent.copy(alpha = 0.18f) else Color(0x0DFFFFFF))
                    .pointerInput(item.uid) {
                        detectVerticalDragGestures(
                            onDragStart = { latestOnDragStart() },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                latestOnDragDelta(dragAmount)
                            },
                            onDragEnd = { latestOnDragEnd() },
                            onDragCancel = { latestOnDragEnd() }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                AppIcons.DragHandle(
                    color = if (isLifted) accent else GlassClayTokens.TextMuted,
                    size = 18.dp
                )
            }
        }
    }
}
