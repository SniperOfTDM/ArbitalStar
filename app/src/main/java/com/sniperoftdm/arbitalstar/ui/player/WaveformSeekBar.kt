package com.sniperoftdm.arbitalstar.ui.player

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.extractors.WaveformData
import com.sniperoftdm.arbitalstar.extractors.WaveformExtractor
import com.sniperoftdm.arbitalstar.ui.common.formatDurationMs
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import kotlinx.coroutines.isActive
import kotlin.math.abs

/**
 * Spotify/SoundCloud-style mirrored acoustic waveform progress bar.
 * - Highlights bass/high-energy peaks from [WaveformData].
 * - Smoothly morphs bar heights when transitioning between tracks (paired with 30s preloading).
 * - Supports instant tap & drag scrubbing with a glowing circular playhead thumb.
 */
@Composable
fun WaveformSeekBar(
    positionMs: Long,
    durationMs: Long,
    waveform: WaveformData?,
    accent: Color,
    onSeekRelease: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val barCount = WaveformExtractor.BAR_COUNT
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    var widthPx by remember { mutableFloatStateOf(1f) }

    val safeDuration = durationMs.coerceAtLeast(1L)
    val liveFraction = (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val displayFraction = if (isScrubbing) scrubFraction else liveFraction
    val displayPositionMs = if (isScrubbing) (scrubFraction * safeDuration).toLong() else positionMs

    val latestOnSeekRelease by rememberUpdatedState(onSeekRelease)
    val latestDuration by rememberUpdatedState(safeDuration)

    // Smoothed bar arrays so switching tracks morphs seamlessly between waveforms
    val displayAmps = remember { FloatArray(barCount) { 0.22f } }
    val displayBass = remember { FloatArray(barCount) { 0f } }
    var morphTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(waveform) {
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
                val maxHalfH = (size.height * 0.46f).coerceAtLeast(6f)
                val step = usableW / barCount
                val barW = (step * 0.56f).coerceIn(1.6.dp.toPx(), 3.2.dp.toPx())
                val playheadX = padX + usableW * displayFraction

                // Draw mirrored symmetric vertical waveform bars
                for (i in 0 until barCount) {
                    val barCenterX = padX + (i + 0.5f) * step
                    val amp = displayAmps[i].coerceIn(0.08f, 1f)
                    val bass = displayBass[i].coerceIn(0f, 1f)
                    val halfH = (amp * maxHalfH).coerceAtLeast(2.dp.toPx())
                    val isPlayed = barCenterX <= playheadX

                    if (isPlayed) {
                        val coreColor = lerp(Color(0xFFE6F4FF), accent, 0.25f + bass * 0.45f)
                        // Subtle bloom behind bass peaks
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

                // Luminous circular scrubber thumb (matching Mockup 2)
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
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatDurationMs(displayPositionMs),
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
