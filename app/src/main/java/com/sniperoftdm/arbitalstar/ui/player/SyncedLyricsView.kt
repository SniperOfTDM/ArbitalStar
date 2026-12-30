// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.player

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.StartOffsetType
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.extractors.LyricLine
import com.sniperoftdm.arbitalstar.extractors.LyricsExtractor
import com.sniperoftdm.arbitalstar.extractors.TrackLyrics
import com.sniperoftdm.arbitalstar.ui.common.AppIcons
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun SyncedLyricsPane(
    lyrics: TrackLyrics?,
    positionMs: Long,
    accent: Color,
    isExpanded: Boolean = false,
    onToggleExpand: () -> Unit = {},
    onSeekTo: (Long) -> Unit,
    onOpenTrackDetails: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val isDragged by listState.interactionSource.collectIsDraggedAsState()
    var userBrowsing by remember { mutableStateOf(false) }
    var lastManualDragMs by remember { mutableLongStateOf(0L) }
    var centerAligned by remember { mutableStateOf(true) }

    LaunchedEffect(isDragged) {
        if (isDragged) {
            userBrowsing = true
            lastManualDragMs = System.currentTimeMillis()
        } else if (userBrowsing) {
            delay(2_400L)
            if (System.currentTimeMillis() - lastManualDragMs >= 2_300L) {
                userBrowsing = false
            }
        }
    }

    val adjustedPositionMs = positionMs + (lyrics?.offsetMs ?: 0L)
    val activeIdx by remember(lyrics, positionMs) {
        derivedStateOf {
            if (lyrics != null) LyricsExtractor.activeLineIndex(lyrics, positionMs) else -1
        }
    }

    val prevActiveIdxHolder = remember(lyrics) { object { var value = -1 } }

    // Viewport-centered smooth auto-alignment whenever active line changes or browsing ends.
    // On large seeks (jumping > 6 lines forward or backward), snap instantaneously to avoid stutter.
    LaunchedEffect(activeIdx, userBrowsing, lyrics, isExpanded) {
        if (lyrics == null || !lyrics.isSynced || activeIdx !in lyrics.lines.indices) return@LaunchedEffect
        val prevIdx = prevActiveIdxHolder.value
        val jumpDistance = if (prevIdx >= 0) abs(activeIdx - prevIdx) else 0
        prevActiveIdxHolder.value = activeIdx

        if (jumpDistance > 6 && !isDragged) {
            userBrowsing = false
        }
        if (userBrowsing || isDragged) return@LaunchedEffect

        val layoutInfo = listState.layoutInfo
        val viewportHeight = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
        if (viewportHeight <= 0) return@LaunchedEffect

        val activeItem = layoutInfo.visibleItemsInfo.find { it.index == activeIdx }
        val lineDuration = (lyrics.lines[activeIdx].endTimestampMs - lyrics.lines[activeIdx].timestampMs)
            .coerceAtLeast(300L)
        val scrollDuration = (lineDuration / 2L).coerceIn(220L, 640L).toInt()

        if (activeItem != null && jumpDistance <= 6) {
            val targetOffset = (viewportHeight * 0.44f) - (activeItem.size / 2f)
            val delta = activeItem.offset - targetOffset
            if (abs(delta) > 4f) {
                listState.animateScrollBy(
                    value = delta,
                    animationSpec = tween(durationMillis = scrollDuration, easing = FastOutSlowInEasing)
                )
            }
        } else if (jumpDistance > 6) {
            val targetOffset = (viewportHeight * 0.44f).toInt()
            listState.scrollToItem(
                index = activeIdx,
                scrollOffset = -targetOffset
            )
        } else {
            val targetOffset = (viewportHeight * 0.44f).toInt()
            listState.animateScrollToItem(
                index = activeIdx,
                scrollOffset = -targetOffset
            )
        }
    }

    // Gentle ambient aura breathing behind the centered lyric focal band
    val auraTransition = rememberInfiniteTransition(label = "lyricsAura")
    val auraPulse by auraTransition.animateFloat(
        initialValue = 0.86f,
        targetValue = 1.14f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4_200, easing = EaseInOut),
            repeatMode = RepeatMode.Reverse
        ),
        label = "lyricsAuraPulse"
    )

    val containerShape = RoundedCornerShape(if (isExpanded) 28.dp else 26.dp)
    Box(
        modifier = modifier
            .clip(containerShape)
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to Color(0x6E080D1C),
                        0.45f to Color(0x52090F22),
                        1.0f to Color(0x88060A16)
                    )
                )
            )
            .drawBehind {
                val center = Offset(size.width * 0.5f, size.height * 0.45f)
                val radius = size.minDimension * 0.68f * auraPulse
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to accent.copy(alpha = 0.20f),
                            0.48f to accent.copy(alpha = 0.06f),
                            1.0f to Color.Transparent
                        ),
                        center = center,
                        radius = radius
                    ),
                    radius = radius,
                    center = center
                )
            }
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.22f),
                        accent.copy(alpha = 0.24f),
                        Color.White.copy(alpha = 0.08f)
                    )
                ),
                shape = containerShape
            )
            .padding(horizontal = 16.dp, vertical = 13.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Minimal translucent top chrome
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(accent)
                    )
                    Text(
                        text = if (lyrics?.isSynced == true) "SYNCED LYRICS" else "LYRICS",
                        color = accent.copy(alpha = 0.92f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.1.sp
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (lyrics != null && lyrics.lines.isNotEmpty()) {
                        LyricsHeaderChip(
                            label = if (centerAligned) "Center" else "Left",
                            accent = accent,
                            onClick = { centerAligned = !centerAligned }
                        )
                        LyricsHeaderChip(
                            label = if (isExpanded) "Compact" else "Expand",
                            accent = accent,
                            onClick = onToggleExpand
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(0xF01E202C))
                            .border(
                                1.dp,
                                Brush.verticalGradient(listOf(Color(0x2EFFFFFF), Color(0x14FFFFFF))),
                                CircleShape
                            )
                            .clickable(onClick = onClose),
                        contentAlignment = Alignment.Center
                    ) {
                        AppIcons.Close(color = GlassClayTokens.TextPrimary, size = 12.dp)
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            if (lyrics == null || lyrics.lines.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "No synced lyrics yet",
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Fetch synced lyrics automatically from LRCLib or paste custom LRC in Track Details.",
                            color = GlassClayTokens.TextSecondary,
                            fontSize = 12.5.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = 18.sp
                        )
                        ClayButton(
                            onClick = onOpenTrackDetails,
                            isAccent = true,
                            cornerRadius = 14.dp,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = "Open Lyrics Editor (LRCLib)",
                                color = GlassClayTokens.TextOnAccent,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val halfPad = (maxHeight * 0.36f).coerceIn(48.dp, 160.dp)
                    val density = LocalDensity.current

                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                            .drawWithContent {
                                drawContent()
                                val fadePx = with(density) { 46.dp.toPx() }.coerceAtMost(size.height * 0.24f)
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0f to Color.Transparent,
                                            (fadePx / size.height).coerceIn(0.01f, 0.26f) to Color.Black,
                                            (1f - fadePx / size.height).coerceIn(0.74f, 0.99f) to Color.Black,
                                            1f to Color.Transparent
                                        )
                                    ),
                                    blendMode = BlendMode.DstIn
                                )
                            },
                        verticalArrangement = Arrangement.spacedBy(if (isExpanded) 20.dp else 16.dp),
                        contentPadding = PaddingValues(top = halfPad, bottom = halfPad)
                    ) {
                        itemsIndexed(
                            items = lyrics.lines,
                            key = { _, line -> line.id }
                        ) { index, line ->
                            val isActive = lyrics.isSynced && index == activeIdx
                            val distance = if (activeIdx >= 0) abs(index - activeIdx) else 0
                            val isPast = lyrics.isSynced && activeIdx >= 0 && index < activeIdx

                            if (line.isInterlude) {
                                InterludeDotsLine(
                                    isActive = isActive,
                                    centerAligned = centerAligned,
                                    accent = accent,
                                    positionMs = adjustedPositionMs,
                                    startMs = line.timestampMs,
                                    endMs = line.endTimestampMs,
                                    onClick = {
                                        if (lyrics.isSynced) {
                                            userBrowsing = false
                                            onSeekTo((line.timestampMs - lyrics.offsetMs).coerceAtLeast(0L))
                                        }
                                    }
                                )
                            } else {
                                val lineSpan = (line.endTimestampMs - line.timestampMs).coerceAtLeast(300L)
                                val lineProgress = if (isActive) {
                                    ((adjustedPositionMs - line.timestampMs).toFloat() / lineSpan.toFloat())
                                        .coerceIn(0f, 1f)
                                } else {
                                    0f
                                }

                                SyncedLyricLineRow(
                                    line = line,
                                    isActive = isActive,
                                    isPast = isPast,
                                    lineProgress = lineProgress,
                                    distanceFromActive = distance,
                                    allowBlur = lyrics.isSynced && !userBrowsing && !isDragged,
                                    centerAligned = centerAligned,
                                    isExpanded = isExpanded,
                                    accent = accent,
                                    onClick = {
                                        if (lyrics.isSynced) {
                                            userBrowsing = false
                                            onSeekTo((line.timestampMs - lyrics.offsetMs).coerceAtLeast(0L))
                                        }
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
private fun LyricsHeaderChip(
    label: String,
    accent: Color,
    onClick: () -> Unit
) {
    val chipShape = RoundedCornerShape(999.dp)
    Box(
        modifier = Modifier
            .clip(chipShape)
            .background(Color(0xF01E202C))
            .border(
                1.dp,
                Brush.verticalGradient(listOf(Color(0x2EFFFFFF), Color(0x14FFFFFF))),
                chipShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            color = GlassClayTokens.TextPrimary,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun SyncedLyricLineRow(
    line: LyricLine,
    isActive: Boolean,
    isPast: Boolean,
    lineProgress: Float,
    distanceFromActive: Int,
    allowBlur: Boolean,
    centerAligned: Boolean,
    isExpanded: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    val scale by animateFloatAsState(
        targetValue = if (isActive) 1.07f else 0.95f,
        animationSpec = spring(stiffness = 240f, dampingRatio = 0.76f),
        label = "lyricScale"
    )
    val alpha by animateFloatAsState(
        targetValue = when {
            isActive -> 1f
            isPast -> 0.30f
            distanceFromActive == 1 -> 0.64f
            distanceFromActive == 2 -> 0.44f
            else -> 0.28f
        },
        animationSpec = tween(340),
        label = "lyricAlpha"
    )
    val blurPx by animateFloatAsState(
        targetValue = when {
            !allowBlur || isActive -> 0f
            distanceFromActive == 1 -> 1.6f
            else -> 3.4f
        },
        animationSpec = tween(340),
        label = "lyricBlur"
    )

    val textAlign = if (centerAligned) TextAlign.Center else TextAlign.Start
    val pivot = if (centerAligned) TransformOrigin.Center else TransformOrigin(0f, 0.5f)
    val activeFontSize = if (isExpanded) 23.sp else 21.sp
    val inactiveFontSize = if (isExpanded) 18.sp else 16.5.sp

    val sweepStop = (0.18f + lineProgress * 0.82f).coerceIn(0.18f, 1.0f)
    val softAccentHighlight = Color(
        red = accent.red * 0.25f + 0.75f,
        green = accent.green * 0.25f + 0.75f,
        blue = accent.blue * 0.25f + 0.75f,
        alpha = 1f
    )
    val activeStyle = if (isActive) {
        TextStyle(
            brush = Brush.horizontalGradient(
                colorStops = arrayOf(
                    0.0f to Color.White,
                    sweepStop to softAccentHighlight,
                    (sweepStop + 0.14f).coerceAtMost(1f) to Color(0xCCFFFFFF),
                    1.0f to Color(0xB8FFFFFF)
                )
            ),
            fontSize = activeFontSize,
            fontWeight = FontWeight.ExtraBold,
            lineHeight = if (isExpanded) 31.sp else 28.sp,
            letterSpacing = (-0.3).sp,
            shadow = Shadow(
                color = accent.copy(alpha = 0.62f),
                offset = Offset(0f, 0f),
                blurRadius = 18f
            )
        )
    } else {
        TextStyle(
            color = GlassClayTokens.TextPrimary,
            fontSize = inactiveFontSize,
            fontWeight = FontWeight.SemiBold,
            lineHeight = if (isExpanded) 25.sp else 23.sp
        )
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = if (centerAligned) 10.dp else 4.dp, vertical = 2.dp),
        contentAlignment = if (centerAligned) Alignment.Center else Alignment.CenterStart
    ) {
        Text(
            text = line.text,
            textAlign = textAlign,
            style = activeStyle,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    transformOrigin = pivot
                    scaleX = scale
                    scaleY = scale
                    this.alpha = alpha
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPx > 0.25f) {
                        renderEffect = BlurEffect(blurPx, blurPx, TileMode.Decal)
                    }
                }
        )
    }
}

/**
 * Animated rolling 3-dots indicator rendered during instrumental intros and blank lyric breaks.
 * Dots progressively illuminate left-to-right across the break duration while rolling smoothly,
 * then pulse gently right before the next lyric line enters.
 */
@Composable
private fun InterludeDotsLine(
    isActive: Boolean,
    centerAligned: Boolean,
    accent: Color,
    positionMs: Long,
    startMs: Long,
    endMs: Long,
    onClick: () -> Unit
) {
    val span = (endMs - startMs).coerceAtLeast(1L)
    val progress = ((positionMs - startMs).toFloat() / span.toFloat()).coerceIn(0f, 1f)

    val infinite = rememberInfiniteTransition(label = "interludeRoll")
    val wavePhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_550, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "dotWavePhase"
    )
    val driftX by infinite.animateFloat(
        initialValue = -2.2f,
        targetValue = 2.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_900, easing = EaseInOut),
            repeatMode = RepeatMode.Reverse,
            initialStartOffset = StartOffset(300, StartOffsetType.FastForward)
        ),
        label = "dotDriftX"
    )

    val anticipationScale by animateFloatAsState(
        targetValue = if (isActive && progress >= 0.93f) 1.24f else 1f,
        animationSpec = spring(stiffness = 380f, dampingRatio = 0.55f),
        label = "dotPulseBeforeLine"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(vertical = if (isActive) 8.dp else 2.dp),
        contentAlignment = if (centerAligned) Alignment.Center else Alignment.CenterStart
    ) {
        AnimatedVisibility(
            visible = isActive,
            enter = fadeIn(tween(260)) + scaleIn(tween(300), initialScale = 0.72f),
            exit = fadeOut(tween(220)) + scaleOut(tween(240), targetScale = 0.72f)
        ) {
            Canvas(
                modifier = Modifier
                    .size(width = 76.dp, height = 28.dp)
                    .graphicsLayer {
                        scaleX = anticipationScale
                        scaleY = anticipationScale
                    }
            ) {
                val baseRadius = 5.4.dp.toPx()
                val spacing = 19.dp.toPx()
                val centerX = size.width / 2f
                val centerY = size.height / 2f

                for (i in 0 until 3) {
                    val dotStart = i * (1f / 3f)
                    val dotFill = ((progress - dotStart) / (1f / 3f)).coerceIn(0f, 1f)
                    val wave = sin(wavePhase - i * 0.95f)
                    val yOffset = wave * 4.2.dp.toPx()
                    val xShift = driftX * (1f - i * 0.5f) * 1.1.dp.toPx()
                    val radius = baseRadius * (0.86f + 0.24f * dotFill + 0.08f * ((wave + 1f) * 0.5f))
                    val dotAlpha = (0.30f + 0.70f * dotFill).coerceIn(0.25f, 1f)
                    val dotCenter = Offset(centerX + (i - 1) * spacing + xShift, centerY + yOffset)

                    if (dotFill > 0.1f) {
                        drawCircle(
                            color = accent.copy(alpha = 0.30f * dotFill),
                            radius = radius * 1.9f,
                            center = dotCenter
                        )
                    }
                    val dotColor = Color(
                        red = accent.red + (1f - accent.red) * (0.48f * dotFill),
                        green = accent.green + (1f - accent.green) * (0.48f * dotFill),
                        blue = accent.blue + (1f - accent.blue) * (0.48f * dotFill),
                        alpha = dotAlpha
                    )
                    drawCircle(
                        color = dotColor,
                        radius = radius,
                        center = dotCenter
                    )
                }
            }
        }

        if (!isActive) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = if (centerAligned) 0.dp else 6.dp)
            ) {
                repeat(3) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.20f))
                    )
                }
            }
        }
    }
}
