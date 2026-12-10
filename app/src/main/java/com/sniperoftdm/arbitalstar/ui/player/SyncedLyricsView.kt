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
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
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

    // Viewport-centered smooth auto-alignment whenever active line changes or browsing ends
    LaunchedEffect(activeIdx, userBrowsing, lyrics) {
        if (lyrics == null || !lyrics.isSynced || activeIdx !in lyrics.lines.indices) return@LaunchedEffect
        if (userBrowsing || isDragged) return@LaunchedEffect

        val layoutInfo = listState.layoutInfo
        val viewportHeight = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
        if (viewportHeight <= 0) return@LaunchedEffect

        val activeItem = layoutInfo.visibleItemsInfo.find { it.index == activeIdx }
        val lineDuration = (lyrics.lines[activeIdx].endTimestampMs - lyrics.lines[activeIdx].timestampMs)
            .coerceAtLeast(300L)
        val scrollDuration = (lineDuration / 2L).coerceIn(240L, 680L).toInt()

        if (activeItem != null) {
            val targetOffset = (viewportHeight * 0.44f) - (activeItem.size / 2f)
            val delta = activeItem.offset - targetOffset
            if (abs(delta) > 4f) {
                listState.animateScrollBy(
                    value = delta,
                    animationSpec = tween(durationMillis = scrollDuration, easing = FastOutSlowInEasing)
                )
            }
        } else {
            val targetOffset = (viewportHeight * 0.44f).toInt()
            listState.animateScrollToItem(
                index = activeIdx,
                scrollOffset = -targetOffset
            )
        }
    }

    GlassCard(
        modifier = modifier,
        cornerRadius = 26.dp,
        backgroundColor = Color(0xC2090E1C),
        borderColor = accent.copy(alpha = 0.34f),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header row: status label | Center/Left align toggle | Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (lyrics?.isSynced == true) "SYNCED LYRICS · TAP TO SEEK" else "LYRICS",
                    color = accent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.9.sp
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (lyrics != null && lyrics.lines.isNotEmpty()) {
                        val chipShape = RoundedCornerShape(999.dp)
                        Box(
                            modifier = Modifier
                                .clip(chipShape)
                                .background(Color(0x1CFFFFFF))
                                .border(0.8.dp, accent.copy(alpha = 0.35f), chipShape)
                                .clickable { centerAligned = !centerAligned }
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = if (centerAligned) "Center" else "Left",
                                color = GlassClayTokens.TextPrimary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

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
                            fontSize = 16.sp,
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
                    val halfPad = (maxHeight * 0.36f).coerceIn(44.dp, 130.dp)
                    val density = LocalDensity.current

                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                            .drawWithContent {
                                drawContent()
                                val fadePx = with(density) { 38.dp.toPx() }.coerceAtMost(size.height * 0.22f)
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0f to Color.Transparent,
                                            (fadePx / size.height).coerceIn(0.01f, 0.25f) to Color.Black,
                                            (1f - fadePx / size.height).coerceIn(0.75f, 0.99f) to Color.Black,
                                            1f to Color.Transparent
                                        )
                                    ),
                                    blendMode = BlendMode.DstIn
                                )
                            },
                        verticalArrangement = Arrangement.spacedBy(14.dp),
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
                                SyncedLyricLineRow(
                                    line = line,
                                    isActive = isActive,
                                    isPast = isPast,
                                    distanceFromActive = distance,
                                    allowBlur = lyrics.isSynced && !userBrowsing && !isDragged,
                                    centerAligned = centerAligned,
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
private fun SyncedLyricLineRow(
    line: LyricLine,
    isActive: Boolean,
    isPast: Boolean,
    distanceFromActive: Int,
    allowBlur: Boolean,
    centerAligned: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    val scale by animateFloatAsState(
        targetValue = if (isActive) 1.06f else 0.96f,
        animationSpec = spring(stiffness = 260f, dampingRatio = 0.78f),
        label = "lyricScale"
    )
    val alpha by animateFloatAsState(
        targetValue = when {
            isActive -> 1f
            isPast -> 0.34f
            distanceFromActive == 1 -> 0.68f
            distanceFromActive == 2 -> 0.48f
            else -> 0.32f
        },
        animationSpec = tween(320),
        label = "lyricAlpha"
    )
    val blurPx by animateFloatAsState(
        targetValue = when {
            !allowBlur || isActive -> 0f
            distanceFromActive == 1 -> 1.4f
            else -> 3.0f
        },
        animationSpec = tween(320),
        label = "lyricBlur"
    )

    val textAlign = if (centerAligned) TextAlign.Center else TextAlign.Start
    val pivot = if (centerAligned) TransformOrigin.Center else TransformOrigin(0f, 0.5f)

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
            style = TextStyle(
                color = if (isActive) Color.White else GlassClayTokens.TextPrimary,
                fontSize = if (isActive) 19.sp else 16.5.sp,
                fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.SemiBold,
                lineHeight = if (isActive) 26.sp else 23.sp,
                shadow = if (isActive) {
                    Shadow(
                        color = accent.copy(alpha = 0.55f),
                        offset = Offset(0f, 0f),
                        blurRadius = 14f
                    )
                } else {
                    Shadow.None
                }
            ),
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
                val baseRadius = 5.2.dp.toPx()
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

                    // Soft glow halo on active dot
                    if (dotFill > 0.1f) {
                        drawCircle(
                            color = accent.copy(alpha = 0.28f * dotFill),
                            radius = radius * 1.85f,
                            center = dotCenter
                        )
                    }
                    // Main rolling dot blending accent into crisp white as it fills
                    val dotColor = Color(
                        red = accent.red + (1f - accent.red) * (0.45f * dotFill),
                        green = accent.green + (1f - accent.green) * (0.45f * dotFill),
                        blue = accent.blue + (1f - accent.blue) * (0.45f * dotFill),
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

        // Subtle resting 3-dot spacer when inactive so interlude remains tappable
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
