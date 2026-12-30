// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.spatial

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.viewmodel.SpatialViewModel
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Tactile vertical 3D Altitude Rail (-90° Below <-> 0° Ear Level <-> +90° Overhead).
 * Supports smooth vertical scrubbing with a 0° haptic detent and double-tap to snap back to 0°.
 */
@Composable
fun VerticalAltitudeRail(
    elevationDeg: Float,
    enabled: Boolean,
    accent: Color,
    onElevationChange: (Float) -> Unit,
    onResetToZero: () -> Unit,
    modifier: Modifier = Modifier,
    railHeight: Dp = 236.dp
) {
    val haptic = LocalHapticFeedback.current
    val latestEnabled by rememberUpdatedState(enabled)
    val latestOnChange by rememberUpdatedState(onElevationChange)
    val latestOnReset by rememberUpdatedState(onResetToZero)

    var trackHeightPx by remember { mutableFloatStateOf(200f) }
    var lastTapMs by remember { mutableLongStateOf(0L) }
    var lastCrossedZeroSign by remember { mutableFloatStateOf(if (elevationDeg >= 0f) 1f else -1f) }

    val elevNorm = (elevationDeg / 90f).coerceIn(-1f, 1f)
    val railColor = when {
        elevNorm > 0f -> lerp(accent, Color(0xFF7CF8FF), elevNorm * 0.65f)
        elevNorm < 0f -> lerp(accent, Color(0xFFA855F7), (-elevNorm) * 0.80f)
        else -> accent
    }

    Column(
        modifier = modifier
            .width(52.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.42f },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            text = "UP",
            color = if (elevationDeg > 10f) Color(0xFF7CF8FF) else GlassClayTokens.TextMuted,
            fontFamily = FontFamily.Monospace,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp
        )

        val pillShape = RoundedCornerShape(999.dp)
        Box(
            modifier = Modifier
                .width(44.dp)
                .height(railHeight)
                .clip(pillShape)
                .background(Color(0x52080E1E))
                .border(1.dp, railColor.copy(alpha = 0.34f), pillShape)
                .onSizeChanged { trackHeightPx = it.height.toFloat().coerceAtLeast(1f) }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (!latestEnabled) return@awaitEachGesture
                        down.consume()

                        val startPos = down.position
                        val downTimeMs = down.uptimeMillis
                        var maxMove = 0f

                        fun emitFromY(y: Float) {
                            val pad = 16.dp.toPx()
                            val usable = (trackHeightPx - pad * 2f).coerceAtLeast(1f)
                            val frac = (1f - ((y - pad) / usable)).coerceIn(0f, 1f)
                            var deg = SpatialViewModel.MIN_ELEVATION +
                                frac * (SpatialViewModel.MAX_ELEVATION - SpatialViewModel.MIN_ELEVATION)
                            // Gentle magnetic detent right at 0° ear level
                            if (abs(deg) < 3.5f) {
                                deg = 0f
                            }
                            val sign = if (deg >= 0f) 1f else -1f
                            if ((deg == 0f || sign != lastCrossedZeroSign) && abs(deg) <= 6f) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            lastCrossedZeroSign = sign
                            latestOnChange(deg)
                        }

                        var didDrag = false
                        drag(down.id) { change ->
                            change.consume()
                            val move = hypot(change.position.x - startPos.x, change.position.y - startPos.y)
                            if (move > maxMove) maxMove = move
                            if (maxMove > 8f) {
                                didDrag = true
                                emitFromY(change.position.y)
                            }
                        }

                        if (!didDrag) {
                            val nowMs = android.os.SystemClock.uptimeMillis()
                            if (nowMs - lastTapMs <= 320L && (nowMs - downTimeMs) < 260L) {
                                // Double-tap: snap cleanly back to 0° ear level
                                lastTapMs = 0L
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                latestOnReset()
                            } else {
                                lastTapMs = nowMs
                                emitFromY(startPos.y)
                            }
                        }
                    }
                }
                .padding(vertical = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val topY = 4.dp.toPx()
                val bottomY = size.height - 4.dp.toPx()
                val midY = (topY + bottomY) / 2f
                val trackW = 5.dp.toPx()

                // Recessed vertical track
                drawRoundRect(
                    color = Color(0x24FFFFFF),
                    topLeft = Offset(cx - trackW / 2f, topY),
                    size = Size(trackW, bottomY - topY),
                    cornerRadius = CornerRadius(trackW / 2f, trackW / 2f)
                )

                // Center 0° ear-level notch ticks
                drawLine(
                    color = Color(0x88FFFFFF),
                    start = Offset(cx - 12.dp.toPx(), midY),
                    end = Offset(cx - 5.dp.toPx(), midY),
                    strokeWidth = 1.4.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = Color(0x88FFFFFF),
                    start = Offset(cx + 5.dp.toPx(), midY),
                    end = Offset(cx + 12.dp.toPx(), midY),
                    strokeWidth = 1.4.dp.toPx(),
                    cap = StrokeCap.Round
                )

                val frac = ((elevationDeg - SpatialViewModel.MIN_ELEVATION) /
                    (SpatialViewModel.MAX_ELEVATION - SpatialViewModel.MIN_ELEVATION)).coerceIn(0f, 1f)
                val thumbY = bottomY - frac * (bottomY - topY)

                // Glowing active fill from 0° center notch to current thumb height
                val fillTop = minOf(midY, thumbY)
                val fillBottom = maxOf(midY, thumbY)
                if (fillBottom - fillTop > 1f) {
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(railColor, accent.copy(alpha = 0.72f)),
                            startY = fillTop,
                            endY = fillBottom
                        ),
                        topLeft = Offset(cx - trackW / 2f, fillTop),
                        size = Size(trackW, fillBottom - fillTop),
                        cornerRadius = CornerRadius(trackW / 2f, trackW / 2f)
                    )
                }

                // Glowing clay thumb
                val thumbR = 11.dp.toPx()
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(railColor.copy(alpha = 0.55f), Color.Transparent),
                        center = Offset(cx, thumbY),
                        radius = thumbR * 1.9f
                    ),
                    radius = thumbR * 1.9f,
                    center = Offset(cx, thumbY)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to Color.White,
                            0.35f to railColor,
                            1.0f to Color(0xFF101830)
                        ),
                        center = Offset(cx - 3.dp.toPx(), thumbY - 3.dp.toPx()),
                        radius = thumbR * 1.3f
                    ),
                    radius = thumbR,
                    center = Offset(cx, thumbY)
                )
                drawCircle(
                    color = Color(0xCCFFFFFF),
                    radius = thumbR - 0.8.dp.toPx(),
                    center = Offset(cx, thumbY),
                    style = Stroke(width = 1.dp.toPx())
                )
            }
        }

        val rounded = elevationDeg.roundToInt()
        Text(
            text = "${if (rounded > 0) "+" else ""}${rounded}°",
            color = if (rounded != 0) railColor else GlassClayTokens.TextSecondary,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "2x=0°",
            color = GlassClayTokens.TextMuted,
            fontSize = 8.5.sp,
            fontWeight = FontWeight.Medium
        )
    }
}
