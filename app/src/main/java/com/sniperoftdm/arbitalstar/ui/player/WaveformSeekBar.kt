// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import com.sniperoftdm.arbitalstar.app.ProgressBarStyle
import com.sniperoftdm.arbitalstar.extractors.WaveformData
import com.sniperoftdm.arbitalstar.extractors.WaveformExtractor
import com.sniperoftdm.arbitalstar.ui.common.formatDurationMs
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/**
 * Multi-style Glass-Clay playback progress bar with 4 selectable visual modes:
 * 1. [ProgressBarStyle.CLASSIC] — Sleek frosted glass pill slider with glowing fill.
 * 2. [ProgressBarStyle.LIQUID_WAVE] — Animated glowing sine wave while playing.
 * 3. [ProgressBarStyle.STUDIO_METER] — 36-segment hardware LED meter blocks.
 * 4. [ProgressBarStyle.ADAPTIVE_WAVEFORM] — Persistent 72-bar mirrored acoustic waveform & bass bloom.
 */
@Composable
fun WaveformSeekBar(
    positionMs: Long,
    durationMs: Long,
    waveform: WaveformData?,
    accent: Color,
    onSeekRelease: (Long) -> Unit,
    style: ProgressBarStyle = ProgressBarStyle.ADAPTIVE_WAVEFORM,
    isPlaying: Boolean = false,
    modifier: Modifier = Modifier
) {
    WaveformSeekBar(
        positionMsProvider = { positionMs },
        durationMs = durationMs,
        waveform = waveform,
        accent = accent,
        onSeekRelease = onSeekRelease,
        style = style,
        isPlaying = isPlaying,
        modifier = modifier
    )
}

@Composable
fun WaveformSeekBar(
    positionMsProvider: () -> Long,
    durationMs: Long,
    waveform: WaveformData?,
    accent: Color,
    onSeekRelease: (Long) -> Unit,
    style: ProgressBarStyle = ProgressBarStyle.ADAPTIVE_WAVEFORM,
    isPlaying: Boolean = false,
    modifier: Modifier = Modifier
) {
    val barCount = WaveformExtractor.BAR_COUNT
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    var widthPx by remember { mutableFloatStateOf(1f) }

    val safeDuration = durationMs.coerceAtLeast(1L)
    val latestPositionProvider by rememberUpdatedState(positionMsProvider)
    val displaySecondText by remember(safeDuration) {
        derivedStateOf {
            val ms = if (isScrubbing) (scrubFraction * safeDuration).toLong() else latestPositionProvider()
            formatDurationMs((ms / 1000L) * 1000L)
        }
    }

    val latestOnSeekRelease by rememberUpdatedState(onSeekRelease)
    val latestDuration by rememberUpdatedState(safeDuration)
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    // Smoothed bar arrays so switching tracks morphs seamlessly in ADAPTIVE_WAVEFORM mode
    val displayAmps = remember { FloatArray(barCount) { 0.22f } }
    val displayBass = remember { FloatArray(barCount) { 0f } }
    var morphTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(waveform, style) {
        if (style != ProgressBarStyle.ADAPTIVE_WAVEFORM) return@LaunchedEffect
        val targetAmps = waveform?.amplitudes ?: FloatArray(barCount) { 0.22f }
        val targetBass = waveform?.bassIntensity ?: FloatArray(barCount) { 0f }
        var settled = false
        while (isActive && !settled) {
            withFrameNanos {
                var maxDiff = 0f
                for (i in 0 until barCount) {
                    val ta = targetAmps.getOrElse(i) { 0.22f }
                    val tb = targetBass.getOrElse(i) { 0f }
                    val da = ta - displayAmps[i]
                    val db = tb - displayBass[i]
                    displayAmps[i] += da * 0.22f
                    displayBass[i] += db * 0.22f
                    val d = abs(da)
                    if (d > maxDiff) maxDiff = d
                }
                morphTick++
                if (maxDiff < 0.004f) {
                    for (i in 0 until barCount) {
                        displayAmps[i] = targetAmps.getOrElse(i) { 0.22f }
                        displayBass[i] = targetBass.getOrElse(i) { 0f }
                    }
                    morphTick++
                    settled = true
                }
            }
        }
    }

    // Smooth continuous phase & amplitude envelope for LIQUID_WAVE
    var wavePhase by remember { mutableFloatStateOf(0f) }
    val waveAmpScale by animateFloatAsState(
        targetValue = if (isPlaying && !isScrubbing) 1f else 0f,
        animationSpec = tween(320),
        label = "liquidWaveAmp"
    )
    LaunchedEffect(style, isPlaying) {
        if (style != ProgressBarStyle.LIQUID_WAVE || !isPlaying) return@LaunchedEffect
        var lastNs = 0L
        while (isActive) {
            withFrameNanos { nowNs ->
                if (lastNs != 0L) {
                    val dtSec = ((nowNs - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    wavePhase = (wavePhase + dtSec * 4.4f) % (2f * PI.toFloat())
                }
                lastNs = nowNs
            }
        }
    }

    val thumbScale by animateFloatAsState(
        targetValue = if (isScrubbing) 1.24f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.68f),
        label = "waveThumbScale"
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        isScrubbing = true
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)

                        fun updateFromX(xPx: Float) {
                            val pad = 10.dp.toPx()
                            val usable = (widthPx - pad * 2f).coerceAtLeast(1f)
                            scrubFraction = ((xPx - pad) / usable).coerceIn(0f, 1f)
                        }

                        updateFromX(down.position.x)
                        drag(down.id) { change ->
                            change.consume()
                            updateFromX(change.position.x)
                        }
                        val targetMs = (scrubFraction * latestDuration).toLong().coerceIn(0L, latestDuration)
                        isScrubbing = false
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        latestOnSeekRelease(targetMs)
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                @Suppress("UNUSED_VARIABLE")
                val tick = morphTick

                val padX = 10.dp.toPx()
                val usableW = (size.width - padX * 2f).coerceAtLeast(1f)
                val midY = size.height * 0.5f
                val drawFraction = if (isScrubbing) {
                    scrubFraction
                } else {
                    (latestPositionProvider().toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
                }
                val playheadX = padX + usableW * drawFraction

                when (style) {
                    ProgressBarStyle.CLASSIC -> drawClassicPillBar(
                        padX = padX,
                        usableW = usableW,
                        midY = midY,
                        playheadX = playheadX,
                        accent = accent
                    )

                    ProgressBarStyle.LIQUID_WAVE -> drawLiquidWaveBar(
                        padX = padX,
                        usableW = usableW,
                        midY = midY,
                        playheadX = playheadX,
                        accent = accent,
                        phase = wavePhase,
                        ampScale = waveAmpScale
                    )

                    ProgressBarStyle.STUDIO_METER -> drawStudioMeterBar(
                        padX = padX,
                        usableW = usableW,
                        midY = midY,
                        playheadX = playheadX,
                        accent = accent
                    )

                    ProgressBarStyle.ADAPTIVE_WAVEFORM -> drawAdaptiveWaveformBar(
                        padX = padX,
                        usableW = usableW,
                        midY = midY,
                        playheadX = playheadX,
                        barCount = barCount,
                        displayAmps = displayAmps,
                        displayBass = displayBass,
                        accent = accent
                    )
                }

                // Signature luminous Glass-Clay circular scrubber thumb shared across all 4 styles
                drawPlayheadThumb(
                    playheadX = playheadX,
                    midY = midY,
                    thumbScale = thumbScale,
                    accent = accent
                )
            }

            // Floating Glass-Clay scrub timestamp bubble directly above thumb while dragging
            val padPx = with(density) { 10.dp.toPx() }
            val bubbleHalfW = with(density) { 30.dp.toPx() }
            val bubbleOffsetY = with(density) { (-26).dp.roundToPx() }

            androidx.compose.animation.AnimatedVisibility(
                visible = isScrubbing,
                enter = fadeIn(tween(110)) + scaleIn(initialScale = 0.85f, animationSpec = tween(110)),
                exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.88f, animationSpec = tween(120)),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset {
                        val rawThumbX = padPx + (widthPx - padPx * 2f).coerceAtLeast(1f) * scrubFraction
                        val clampedBubbleX = (rawThumbX - bubbleHalfW).coerceIn(0f, (widthPx - bubbleHalfW * 2f).coerceAtLeast(0f))
                        IntOffset(clampedBubbleX.roundToInt(), bubbleOffsetY)
                    }
            ) {
                val pillShape = RoundedCornerShape(999.dp)
                Box(
                    modifier = Modifier
                        .clip(pillShape)
                        .background(Color(0xE80A1020))
                        .border(1.dp, accent.copy(alpha = 0.65f), pillShape)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = displaySecondText,
                        color = GlassClayTokens.TextPrimary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = displaySecondText,
                color = GlassClayTokens.TextSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = formatDurationMs(durationMs),
                color = GlassClayTokens.TextSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

private fun DrawScope.drawClassicPillBar(
    padX: Float,
    usableW: Float,
    midY: Float,
    playheadX: Float,
    accent: Color
) {
    val trackH = 6.5.dp.toPx()
    val radius = CornerRadius(trackH * 0.5f, trackH * 0.5f)
    val playedW = (playheadX - padX).coerceAtLeast(0f)

    // Frosted unplayed glass track
    drawRoundRect(
        color = Color(0x30AEC0D8),
        topLeft = Offset(padX, midY - trackH * 0.5f),
        size = Size(usableW, trackH),
        cornerRadius = radius
    )
    drawRoundRect(
        color = Color(0x28FFFFFF),
        topLeft = Offset(padX, midY - trackH * 0.5f),
        size = Size(usableW, trackH),
        cornerRadius = radius,
        style = Stroke(width = 0.8.dp.toPx())
    )

    if (playedW > 1f) {
        // Soft outer accent bloom
        drawRoundRect(
            color = accent.copy(alpha = 0.24f),
            topLeft = Offset(padX, midY - trackH * 0.95f),
            size = Size(playedW, trackH * 1.9f),
            cornerRadius = CornerRadius(trackH, trackH)
        )
        // Luminous played pill gradient
        drawRoundRect(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    accent.copy(alpha = 0.82f),
                    lerp(accent, Color.White, 0.45f),
                    Color.White
                ),
                startX = padX,
                endX = (padX + playedW).coerceAtLeast(padX + 1f)
            ),
            topLeft = Offset(padX, midY - trackH * 0.5f),
            size = Size(playedW, trackH),
            cornerRadius = radius
        )
    }
}

private fun DrawScope.drawLiquidWaveBar(
    padX: Float,
    usableW: Float,
    midY: Float,
    playheadX: Float,
    accent: Color,
    phase: Float,
    ampScale: Float
) {
    val endX = padX + usableW
    val strokeW = 3.2.dp.toPx()

    // Calm straight unplayed track after playhead
    if (playheadX < endX) {
        drawLine(
            color = Color(0x38AEC0D8),
            start = Offset(playheadX, midY),
            end = Offset(endX, midY),
            strokeWidth = strokeW,
            cap = StrokeCap.Round
        )
    }

    val playedW = (playheadX - padX).coerceAtLeast(0f)
    if (playedW <= 1f) return

    val maxWaveAmp = 6.2.dp.toPx() * ampScale
    val wavelengthPx = 28.dp.toPx()
    val samples = (playedW / 2.dp.toPx()).toInt().coerceIn(8, 180)
    val path = Path()

    for (s in 0..samples) {
        val frac = s.toFloat() / samples.toFloat()
        val x = padX + playedW * frac
        // Smoothly taper amplitude at left edge and right playhead so it meets the thumb cleanly
        val edgeTaper = sin(frac * PI.toFloat()).coerceIn(0f, 1f)
        val env = edgeTaper.coerceAtMost(1f)
        val y = midY + sin((x - padX) / wavelengthPx * 2f * PI.toFloat() - phase) * maxWaveAmp * env
        if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }

    // Soft glow under the wave
    drawPath(
        path = path,
        color = accent.copy(alpha = 0.28f),
        style = Stroke(width = strokeW * 2.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
    // Main luminous wave ribbon
    drawPath(
        path = path,
        brush = Brush.horizontalGradient(
            colors = listOf(
                accent.copy(alpha = 0.85f),
                lerp(accent, Color.White, 0.5f),
                Color.White
            ),
            startX = padX,
            endX = playheadX.coerceAtLeast(padX + 1f)
        ),
        style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

private fun DrawScope.drawStudioMeterBar(
    padX: Float,
    usableW: Float,
    midY: Float,
    playheadX: Float,
    accent: Color
) {
    val segments = 36
    val step = usableW / segments
    val segW = (step * 0.56f).coerceIn(2.6.dp.toPx(), 5.dp.toPx())
    val baseHalfH = 7.dp.toPx()
    val peakBoostH = 6.dp.toPx()

    for (i in 0 until segments) {
        val cx = padX + (i + 0.5f) * step
        val dist = abs(cx - playheadX)
        // Subtle tactile swell right around the playhead
        val prox = exp(-(dist * dist) / (2f * (step * 2.2f) * (step * 2.2f)))
        val halfH = baseHalfH + peakBoostH * prox
        val isPlayed = cx <= playheadX

        if (isPlayed) {
            val segColor = lerp(accent, Color.White, 0.22f + prox * 0.58f)
            if (prox > 0.25f) {
                drawRoundRect(
                    color = accent.copy(alpha = 0.22f * prox),
                    topLeft = Offset(cx - segW * 0.9f, midY - halfH - 1.5.dp.toPx()),
                    size = Size(segW * 1.8f, halfH * 2f + 3.dp.toPx()),
                    cornerRadius = CornerRadius(segW, segW)
                )
            }
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        segColor.copy(alpha = 0.78f),
                        Color.White,
                        segColor.copy(alpha = 0.78f)
                    ),
                    startY = midY - halfH,
                    endY = midY + halfH
                ),
                topLeft = Offset(cx - segW * 0.5f, midY - halfH),
                size = Size(segW, halfH * 2f),
                cornerRadius = CornerRadius(segW * 0.45f, segW * 0.45f)
            )
        } else {
            drawRoundRect(
                color = Color(0x36AEC0D8),
                topLeft = Offset(cx - segW * 0.5f, midY - halfH),
                size = Size(segW, halfH * 2f),
                cornerRadius = CornerRadius(segW * 0.45f, segW * 0.45f)
            )
        }
    }
}

private fun DrawScope.drawAdaptiveWaveformBar(
    padX: Float,
    usableW: Float,
    midY: Float,
    playheadX: Float,
    barCount: Int,
    displayAmps: FloatArray,
    displayBass: FloatArray,
    accent: Color
) {
    val maxHalfH = (size.height * 0.46f).coerceAtLeast(6f)
    val step = usableW / barCount
    val barW = (step * 0.56f).coerceIn(1.6.dp.toPx(), 3.2.dp.toPx())

    for (i in 0 until barCount) {
        val barCenterX = padX + (i + 0.5f) * step
        val amp = displayAmps[i].coerceIn(0.08f, 1f)
        val bass = displayBass[i].coerceIn(0f, 1f)
        val halfH = (amp * maxHalfH).coerceAtLeast(2.dp.toPx())
        val isPlayed = barCenterX <= playheadX

        if (isPlayed) {
            val coreColor = lerp(Color(0xFFE6F4FF), accent, 0.25f + bass * 0.45f)
            if (bass > 0.45f) {
                drawRoundRect(
                    color = accent.copy(alpha = 0.22f * bass),
                    topLeft = Offset(barCenterX - barW * 1.15f, midY - halfH - 1.5.dp.toPx()),
                    size = Size(barW * 2.3f, halfH * 2f + 3.dp.toPx()),
                    cornerRadius = CornerRadius(barW, barW)
                )
            }
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        coreColor.copy(alpha = 0.72f),
                        Color.White,
                        coreColor.copy(alpha = 0.72f)
                    ),
                    startY = midY - halfH,
                    endY = midY + halfH
                ),
                topLeft = Offset(barCenterX - barW * 0.5f, midY - halfH),
                size = Size(barW, halfH * 2f),
                cornerRadius = CornerRadius(barW * 0.5f, barW * 0.5f)
            )
        } else {
            val unplayedAlpha = 0.20f + amp * 0.24f
            drawRoundRect(
                color = Color(0xFFAEC0D8).copy(alpha = unplayedAlpha),
                topLeft = Offset(barCenterX - barW * 0.5f, midY - halfH),
                size = Size(barW, halfH * 2f),
                cornerRadius = CornerRadius(barW * 0.5f, barW * 0.5f)
            )
        }
    }
}

private fun DrawScope.drawPlayheadThumb(
    playheadX: Float,
    midY: Float,
    thumbScale: Float,
    accent: Color
) {
    val outerRingR = 11.dp.toPx() * thumbScale
    val innerDotR = 4.8.dp.toPx() * thumbScale

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.45f),
                accent.copy(alpha = 0.22f),
                Color.Transparent
            ),
            center = Offset(playheadX, midY),
            radius = outerRingR * 1.9f
        ),
        radius = outerRingR * 1.9f,
        center = Offset(playheadX, midY)
    )
    drawCircle(
        color = Color(0x55121B2B),
        radius = outerRingR,
        center = Offset(playheadX, midY)
    )
    drawCircle(
        color = Color(0x99FFFFFF),
        radius = outerRingR,
        center = Offset(playheadX, midY),
        style = Stroke(width = 1.2.dp.toPx())
    )
    drawCircle(
        color = Color.White,
        radius = innerDotR,
        center = Offset(playheadX, midY)
    )
}
