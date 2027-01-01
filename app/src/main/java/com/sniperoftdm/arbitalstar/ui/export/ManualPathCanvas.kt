// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.export

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.export.ManualPathMath
import com.sniperoftdm.arbitalstar.export.PathPoint
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.adaptiveOnAccentColor

/**
 * Interactive 2D Manual Path Editor (Stage 2.2):
 * - Horizontal axis: Azimuth 0° .. 360°
 * - Vertical axis: Elevation +90° (top) .. -90° (bottom)
 * - Drag to draw continuous curve or tap to append keyframes
 * - Auto-resamples strokes to keyframes at [resampleIntervalMs]
 * - Supports Loop vs One-shot, Preview 5 s, and Reset
 */
@Composable
fun ManualPathEditorPanel(
    points: List<PathPoint>,
    loop: Boolean,
    durationSec: Float,
    resampleIntervalMs: Int,
    previewProgress: Float?,
    accent: Color,
    onPointsChanged: (List<PathPoint>) -> Unit,
    onLoopChanged: (Boolean) -> Unit,
    onResampleIntervalChanged: (Int) -> Unit,
    onPreview5s: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val latestPoints by rememberUpdatedState(points)
    val latestDuration by rememberUpdatedState(durationSec)
    val latestInterval by rememberUpdatedState(resampleIntervalMs)
    val strokeBuffer = remember { mutableStateListOf<Pair<Float, Float>>() }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Draw path · drag curve or tap points",
                color = GlassClayTokens.TextSecondary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "${points.size} pts",
                color = accent,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Text(
            text = "Left -> Right circles your head (Front -> Right -> Back -> Left). Top = above you, Middle = ear level, Bottom = below.",
            color = GlassClayTokens.TextMuted,
            fontSize = 10.5.sp,
            lineHeight = 14.5.sp
        )

        // 2D Azimuth (0..360°) x Elevation (-90°..+90°) interactive grid
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF0E1019))
                .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(16.dp))
        ) {
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            val az = ((offset.x / size.width.coerceAtLeast(1)) * 360f).coerceIn(0f, 360f)
                            val el = (90f - (offset.y / size.height.coerceAtLeast(1)) * 180f).coerceIn(-90f, 90f)
                            val existing = latestPoints
                            val appended = if (existing.isEmpty()) {
                                listOf(PathPoint(0f, az, el))
                            } else {
                                val raw = existing + PathPoint(1f, az, el)
                                raw.mapIndexed { i, p ->
                                    p.copy(tNorm = i.toFloat() / (raw.size - 1).coerceAtLeast(1))
                                }
                            }
                            onPointsChanged(appended)
                        }
                    }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { start ->
                                strokeBuffer.clear()
                                val az = ((start.x / size.width.coerceAtLeast(1)) * 360f).coerceIn(0f, 360f)
                                val el = (90f - (start.y / size.height.coerceAtLeast(1)) * 180f).coerceIn(-90f, 90f)
                                strokeBuffer.add(az to el)
                            },
                            onDrag = { change, _ ->
                                val pos = change.position
                                val az = ((pos.x / size.width.coerceAtLeast(1)) * 360f).coerceIn(0f, 360f)
                                val el = (90f - (pos.y / size.height.coerceAtLeast(1)) * 180f).coerceIn(-90f, 90f)
                                strokeBuffer.add(az to el)
                                val n = strokeBuffer.size
                                val raw = strokeBuffer.mapIndexed { idx, (a, e) ->
                                    PathPoint(
                                        tNorm = idx.toFloat() / (n - 1).coerceAtLeast(1),
                                        azDeg = a,
                                        elDeg = e
                                    )
                                }
                                onPointsChanged(raw)
                            },
                            onDragEnd = {
                                if (strokeBuffer.size >= 2) {
                                    val n = strokeBuffer.size
                                    val raw = strokeBuffer.mapIndexed { idx, (a, e) ->
                                        PathPoint(
                                            tNorm = idx.toFloat() / (n - 1).coerceAtLeast(1),
                                            azDeg = a,
                                            elDeg = e
                                        )
                                    }
                                    val resampled = ManualPathMath.resample(
                                        rawPoints = raw,
                                        durationSec = latestDuration,
                                        intervalMs = latestInterval
                                    )
                                    onPointsChanged(resampled)
                                }
                            }
                        )
                    }
            ) {
                val w = size.width
                val h = size.height
                val gridColor = Color(0x22FFFFFF)
                val centerLineColor = Color(0x40FFFFFF)

                // Vertical azimuth grid: 0°, 90°, 180°, 270°, 360°
                for (i in 1..3) {
                    val x = w * (i / 4f)
                    drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
                }
                // Horizontal elevation grid: +45°, 0°, -45°
                drawLine(gridColor, Offset(0f, h * 0.25f), Offset(w, h * 0.25f), strokeWidth = 1f)
                drawLine(centerLineColor, Offset(0f, h * 0.5f), Offset(w, h * 0.5f), strokeWidth = 1.4f)
                drawLine(gridColor, Offset(0f, h * 0.75f), Offset(w, h * 0.75f), strokeWidth = 1f)

                if (points.size >= 2) {
                    val path = Path()
                    points.forEachIndexed { idx, pt ->
                        val x = (pt.azDeg.coerceIn(0f, 360f) / 360f) * w
                        val y = ((90f - pt.elDeg.coerceIn(-90f, 90f)) / 180f) * h
                        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(
                        path = path,
                        color = accent,
                        style = Stroke(width = 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }

                // Draw sampled keyframe dots (decimated if dense for readability)
                val stride = (points.size / 24).coerceAtLeast(1)
                points.forEachIndexed { idx, pt ->
                    if (idx == 0 || idx == points.lastIndex || idx % stride == 0) {
                        val x = (pt.azDeg.coerceIn(0f, 360f) / 360f) * w
                        val y = ((90f - pt.elDeg.coerceIn(-90f, 90f)) / 180f) * h
                        drawCircle(
                            color = if (idx == 0) Color(0xFF10F5A0) else if (idx == points.lastIndex) Color(0xFFFF6B4A) else accent,
                            radius = if (idx == 0 || idx == points.lastIndex) 5.5f else 3f,
                            center = Offset(x, y)
                        )
                    }
                }

                // Live 5 s preview playhead indicator
                if (previewProgress != null && points.isNotEmpty()) {
                    val (az, el) = ManualPathMath.evaluate(
                        points = points,
                        elapsedSec = previewProgress * durationSec,
                        durationSec = durationSec,
                        loop = loop
                    )
                    val px = (az.coerceIn(0f, 360f) / 360f) * w
                    val py = ((90f - el.coerceIn(-90f, 90f)) / 180f) * h
                    drawCircle(color = Color.White, radius = 8f, center = Offset(px, py))
                    drawCircle(color = accent, radius = 5f, center = Offset(px, py))
                }
            }

            // Axis corner labels
            Text(
                text = "+90° Above",
                color = GlassClayTokens.TextMuted,
                fontSize = 9.sp,
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
            )
            Text(
                text = "0° Ear level",
                color = GlassClayTokens.TextMuted.copy(alpha = 0.75f),
                fontSize = 9.sp,
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 6.dp)
            )
            Text(
                text = "-90° Below",
                color = GlassClayTokens.TextMuted,
                fontSize = 9.sp,
                modifier = Modifier.align(Alignment.BottomStart).padding(6.dp)
            )
            Text(
                text = "Front -> Right -> Back -> Left",
                color = GlassClayTokens.TextMuted,
                fontSize = 9.sp,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
            )
        }

        // Loop vs One-shot + Keyframe resample cadence
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ClayButton(
                    onClick = { onLoopChanged(true) },
                    isAccent = loop,
                    cornerRadius = 999.dp,
                    contentPadding = PaddingValues(horizontal = 11.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "Loop",
                        color = if (loop) adaptiveOnAccentColor(accent) else GlassClayTokens.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                ClayButton(
                    onClick = { onLoopChanged(false) },
                    isAccent = !loop,
                    cornerRadius = 999.dp,
                    contentPadding = PaddingValues(horizontal = 11.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "One-shot",
                        color = if (!loop) adaptiveOnAccentColor(accent) else GlassClayTokens.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf(50, 100, 250).forEach { stepMs ->
                    val sel = resampleIntervalMs == stepMs
                    ClayButton(
                        onClick = { onResampleIntervalChanged(stepMs) },
                        isAccent = sel,
                        cornerRadius = 999.dp,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "${stepMs}ms",
                            color = if (sel) adaptiveOnAccentColor(accent) else GlassClayTokens.TextMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Figure-8 starter + Preview 5 s + Reset buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ClayButton(
                onClick = {
                    onPointsChanged(
                        ManualPathMath.buildFigure8Starter(
                            durationSec = latestDuration,
                            intervalMs = latestInterval
                        )
                    )
                },
                isHighlighted = true,
                cornerRadius = 12.dp,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "Figure-8",
                    color = accent,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            ClayButton(
                onClick = onPreview5s,
                isAccent = previewProgress != null,
                cornerRadius = 12.dp,
                contentPadding = PaddingValues(vertical = 8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = if (previewProgress != null) "Previewing…" else "Preview 5 s",
                    color = if (previewProgress != null) adaptiveOnAccentColor(accent) else GlassClayTokens.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            ClayButton(
                onClick = onReset,
                cornerRadius = 12.dp,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "Reset",
                    color = GlassClayTokens.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
