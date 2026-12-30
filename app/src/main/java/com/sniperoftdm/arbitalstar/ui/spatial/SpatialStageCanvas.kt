// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.spatial

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.viewmodel.SpatialViewModel
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class TrailPoint(
    val x: Float,
    val y: Float,
    var age: Float = 0f,
    val maxAge: Float = 0.72f
)

data class AcousticRipple(
    val x: Float,
    val y: Float,
    val angleToHeadRad: Float,
    val distToHead: Float,
    val intensity: Float,
    var age: Float = 0f,
    val duration: Float = 0.95f
)

/**
 * Interactive top-down 8D spatial arena ported from spatial.html.
 * Coordinate mapping matches SphericalPosition 1:1:
 *   0° = Front (top), 90° = Right, 180° = Behind (bottom), 270° = Left.
 */
@Composable
fun SpatialStageCanvas(
    azimuthDeg: Float,
    distanceM: Float,
    elevationDeg: Float,
    rmsEnergy: Float,
    rmsLeft: Float = rmsEnergy,
    rmsRight: Float = rmsEnergy,
    isHrtfEnabled: Boolean,
    isGyroLockActive: Boolean = false,
    dtSec: Float,
    frameTick: Int,
    accent: Color,
    onDragStart: () -> Unit,
    onDragSpherical: (azimuthDeg: Float, distanceM: Float) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var stageSizePx by remember { mutableFloatStateOf(300f) }
    var isDragging by remember { mutableStateOf(false) }

    // Cardinal crossing visual detent & haptic feedback
    var pulsedCardinal by remember { mutableIntStateOf(-1) }
    var lastAzimuth by remember { mutableFloatStateOf(azimuthDeg) }
    var lastCardinalNs by remember { mutableStateOf(0L) }

    LaunchedEffect(pulsedCardinal) {
        if (pulsedCardinal >= 0) {
            delay(220L)
            pulsedCardinal = -1
        }
    }

    // Particle buffers updated in frame loop (no allocations in compose tree)
    val trailPoints = remember { ArrayList<TrailPoint>(56) }
    val ripples = remember { ArrayList<AcousticRipple>(20) }
    val rippleState = remember {
        object {
            var timer = 0f
            var lastTick = -1
            var smoothL = 0f
            var smoothR = 0f
            var smoothInit = false
            var smoothFloorX = 0f
            var smoothFloorY = 0f
            var smoothOrbY = 0f
        }
    }

    val stageAlpha by animateFloatAsState(
        targetValue = if (isHrtfEnabled) 1f else 0.42f,
        animationSpec = tween(280),
        label = "stageEnabledAlpha"
    )

    val latestEnabled by rememberUpdatedState(isHrtfEnabled)
    val latestOnStart by rememberUpdatedState(onDragStart)
    val latestOnDrag by rememberUpdatedState(onDragSpherical)
    val latestOnEnd by rememberUpdatedState(onDragEnd)

    // Convert spherical (azimuthDeg, distanceM) to normalized stage coordinates (nx, ny)
    // 0° -> (0, -1), 90° -> (+1, 0), 180° -> (0, +1), 270° -> (-1, 0)
    val normDist = (distanceM / SpatialViewModel.MAX_DISTANCE_M).coerceIn(0f, 1f)
    val azRad = azimuthDeg * (PI.toFloat() / 180f)
    val nx = sin(azRad) * normDist
    val ny = -cos(azRad) * normDist

    // Check cardinal crossings (0°, 90°, 180°, 270°)
    LaunchedEffect(frameTick) {
        if (!isHrtfEnabled || normDist < 0.12f) {
            lastAzimuth = azimuthDeg
            return@LaunchedEffect
        }
        var delta = azimuthDeg - lastAzimuth
        if (delta > 180f) delta -= 360f
        if (delta < -180f) delta += 360f
        lastAzimuth = azimuthDeg

        if (kotlin.math.abs(delta) in 0.05f..70f) {
            val nowNs = System.nanoTime()
            if (nowNs - lastCardinalNs > 140_000_000L) {
                val cardinals = intArrayOf(0, 90, 180, 270)
                for (c in cardinals) {
                    val prev = azimuthDeg - delta
                    val a = (((prev - c) + 540f) % 360f) - 180f
                    val b = a + delta
                    if ((a < 0f && b >= 0f) || (a > 0f && b <= 0f)) {
                        lastCardinalNs = nowNs
                        pulsedCardinal = c
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        break
                    }
                }
            }
        }
    }

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .graphicsLayer { alpha = stageAlpha }
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to accent.copy(alpha = 0.09f),
                        0.48f to Color(0x0AFFFFFF),
                        1.0f to Color(0x8C060A18)
                    )
                )
            )
            .border(1.dp, Color(0x26FFFFFF), CircleShape)
            .systemGestureExclusion()
            .onSizeChanged { stageSizePx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!latestEnabled) return@awaitEachGesture
                    down.consume()
                    isDragging = true
                    latestOnStart()

                    fun emitForOffset(pos: Offset) {
                        if (!pos.x.isFinite() || !pos.y.isFinite()) return
                        val cx = stageSizePx / 2f
                        val cy = stageSizePx / 2f
                        val maxR = ((stageSizePx / 2f) * 0.84f).coerceAtLeast(1f)
                        var dx = (pos.x - cx) / maxR
                        var dy = (pos.y - cy) / maxR
                        val dist = hypot(dx, dy)
                        if (!dist.isFinite()) return
                        if (dist > 1f) {
                            dx /= dist
                            dy /= dist
                        }
                        val clampedDist = dist.coerceIn(0f, 1f)
                        val az = if (clampedDist > 0.01f) {
                            val rawAz = ((atan2(dx, -dy) * (180f / PI.toFloat())) + 360f) % 360f
                            if (rawAz.isFinite()) rawAz else 0f
                        } else {
                            0f
                        }
                        val distMeters = (clampedDist * SpatialViewModel.MAX_DISTANCE_M)
                            .coerceIn(SpatialViewModel.MIN_DISTANCE_M, SpatialViewModel.MAX_DISTANCE_M)
                        latestOnDrag(az, distMeters)
                    }

                    try {
                        var activePointerId = down.id
                        emitForOffset(down.position)
                        while (true) {
                            val event = awaitPointerEvent()
                            val activeChange = event.changes.firstOrNull { it.id == activePointerId }
                            if (activeChange == null || !activeChange.pressed) {
                                // Hand off smoothly to a remaining pressed finger or finish cleanly without getting stuck
                                val nextPressed = event.changes.firstOrNull { it.pressed }
                                if (nextPressed != null) {
                                    activePointerId = nextPressed.id
                                    nextPressed.consume()
                                    emitForOffset(nextPressed.position)
                                    continue
                                }
                                break
                            }
                            // Consume all pointers on the stage so secondary fingers never trigger parent scroll/back gestures
                            event.changes.forEach { it.consume() }
                            emitForOffset(activeChange.position)
                        }
                    } finally {
                        isDragging = false
                        latestOnEnd()
                    }
                }
            }
    ) {
        // Main 60fps Canvas: distance rings, crosshairs, glowing trail, RMS ripples, clay head & orb
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h / 2f
            val maxR = (w / 2f) * 0.84f

            val elRad = elevationDeg * (PI.toFloat() / 180f)
            val elevNorm = (elevationDeg / 90f).coerceIn(-1f, 1f)
            // Exact cos(el) horizontal projection at rest; keep a small floor while dragging off poles
            val horizProj = if (isDragging) {
                cos(elRad).coerceIn(0.26f, 1f)
            } else {
                cos(elRad).coerceIn(0f, 1f)
            }
            val targetFloorX = cx + nx * maxR * horizProj
            val targetFloorY = cy + ny * maxR * horizProj
            val liftPx = -sin(elRad) * (w * 0.16f)
            val targetOrbY = (targetFloorY + liftPx).coerceIn(h * 0.10f, h * 0.90f)
            val closeness = (1f - normDist).coerceIn(0f, 1f)
            val heightNorm = ((elevationDeg - SpatialViewModel.MIN_ELEVATION) /
                (SpatialViewModel.MAX_ELEVATION - SpatialViewModel.MIN_ELEVATION)).coerceIn(0f, 1f)
            val orbAccent = when {
                elevNorm > 0f -> lerp(accent, Color(0xFF7CF8FF), elevNorm * 0.65f)
                elevNorm < 0f -> lerp(accent, Color(0xFFA855F7), (-elevNorm) * 0.80f)
                else -> accent
            }

            // Update particle physics & continuous non-drag orb smoothing once per animation frame
            if (rippleState.lastTick != frameTick) {
                rippleState.lastTick = frameTick
                val dt = dtSec.coerceIn(0.001f, 0.05f)

                if (!rippleState.smoothInit || isDragging) {
                    rippleState.smoothFloorX = targetFloorX
                    rippleState.smoothFloorY = targetFloorY
                    rippleState.smoothOrbY = targetOrbY
                    rippleState.smoothInit = true
                } else {
                    val follow = (1f - kotlin.math.exp(-dt * 24f)).coerceIn(0.12f, 1f)
                    rippleState.smoothFloorX += (targetFloorX - rippleState.smoothFloorX) * follow
                    rippleState.smoothFloorY += (targetFloorY - rippleState.smoothFloorY) * follow
                    rippleState.smoothOrbY += (targetOrbY - rippleState.smoothOrbY) * follow
                }

                val curOrbX = rippleState.smoothFloorX
                val curOrbY = rippleState.smoothOrbY

                if (isHrtfEnabled) {
                    val lastPt = trailPoints.lastOrNull()
                    val moved = if (lastPt != null) hypot(curOrbX - lastPt.x, curOrbY - lastPt.y) else 999f
                    if (moved > 2.2f) {
                        trailPoints.add(TrailPoint(curOrbX, curOrbY))
                        if (trailPoints.size > 48) trailPoints.removeAt(0)
                    }
                }
                for (i in trailPoints.lastIndex downTo 0) {
                    trailPoints[i].age += dt
                    if (trailPoints[i].age >= trailPoints[i].maxAge) {
                        trailPoints.removeAt(i)
                    }
                }

                // Smooth perceptual L/R ear-level RMS for reactive ILD meters
                val targetL = sqrt(rmsLeft.coerceIn(0f, 1f))
                val targetR = sqrt(rmsRight.coerceIn(0f, 1f))
                val envCoeff = (dt * 14f).coerceIn(0.08f, 0.45f)
                rippleState.smoothL += (targetL - rippleState.smoothL) * envCoeff
                rippleState.smoothR += (targetR - rippleState.smoothR) * envCoeff

                // Ripple intensity & cadence modulated by live L/R RMS
                val rmsBoost = sqrt(rmsEnergy.coerceIn(0f, 1f))
                val spawnInterval = (0.28f + (1f - closeness) * 0.48f - rmsBoost * 0.14f)
                    .coerceIn(0.16f, 0.82f)
                rippleState.timer += dt
                if (isHrtfEnabled && rippleState.timer >= spawnInterval) {
                    rippleState.timer = 0f
                    val distToHead = hypot(cx - curOrbX, cy - curOrbY)
                    val angleToHead = atan2(cy - curOrbY, cx - curOrbX)
                    ripples.add(
                        AcousticRipple(
                            x = curOrbX,
                            y = curOrbY,
                            angleToHeadRad = angleToHead,
                            distToHead = distToHead,
                            intensity = (0.45f + rmsBoost * 0.85f).coerceIn(0.4f, 1.3f),
                            duration = 0.72f + (1f - closeness) * 0.50f
                        )
                    )
                }
                for (i in ripples.lastIndex downTo 0) {
                    ripples[i].age += dt
                    if (ripples[i].age >= ripples[i].duration) {
                        ripples.removeAt(i)
                    }
                }
            }

            val floorX = if (rippleState.smoothInit) rippleState.smoothFloorX else targetFloorX
            val floorY = if (rippleState.smoothInit) rippleState.smoothFloorY else targetFloorY
            val orbX = floorX
            val orbY = if (rippleState.smoothInit) rippleState.smoothOrbY else targetOrbY

            // 1. Concentric Glass Distance Rings
            val ringColor = Color(0x18FFFFFF)
            drawCircle(Color(0x04FFFFFF), radius = w * 0.18f, center = Offset(cx, cy))
            drawCircle(ringColor, radius = w * 0.18f, center = Offset(cx, cy), style = Stroke(1.dp.toPx()))
            drawCircle(ringColor, radius = w * 0.32f, center = Offset(cx, cy), style = Stroke(1.dp.toPx()))
            drawCircle(
                color = Color(0x14FFFFFF),
                radius = w * 0.45f,
                center = Offset(cx, cy),
                style = Stroke(
                    width = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx()))
                )
            )

            // 2. Faint Crosshairs
            val axisColor = Color(0x10FFFFFF)
            drawLine(axisColor, Offset(cx, h * 0.09f), Offset(cx, h * 0.91f), 1.dp.toPx())
            drawLine(axisColor, Offset(w * 0.09f, cy), Offset(w * 0.91f, cy), 1.dp.toPx())

            // 3. Fading Glowing Trail
            if (trailPoints.size > 1) {
                for (i in 1 until trailPoints.size) {
                    val p0 = trailPoints[i - 1]
                    val p1 = trailPoints[i]
                    if (hypot(p1.x - p0.x, p1.y - p0.y) > w * 0.25f) continue
                    val life = (1f - p1.age / p1.maxAge).coerceIn(0f, 1f)
                    if (life <= 0f) continue
                    drawLine(
                        color = accent.copy(alpha = life * life * 0.58f),
                        start = Offset(p0.x, p0.y),
                        end = Offset(p1.x, p1.y),
                        strokeWidth = max(1.5.dp.toPx(), life * (8.dp.toPx() + closeness * 4.dp.toPx())),
                        cap = StrokeCap.Round
                    )
                }
            }

            // 4. Acoustic Ripples Radiating from Orb Toward the Head
            for (r in ripples) {
                val t = (r.age / r.duration).coerceIn(0f, 1f)
                val ease = 1f - (1f - t).pow(2.2f)
                val fade = (sin(t * PI.toFloat()) * (0.42f + closeness * 0.25f + heightNorm * 0.12f) * r.intensity)
                    .coerceIn(0f, 1f)
                val ringRadius = 14.dp.toPx() + ease * max(44.dp.toPx(), r.distToHead * 0.92f)

                // Ambient expanding ring
                drawCircle(
                    color = accent.copy(alpha = (fade * 0.32f).coerceIn(0f, 1f)),
                    radius = ringRadius,
                    center = Offset(r.x, r.y),
                    style = Stroke(width = 1.4.dp.toPx())
                )

                // Focused wavefront arc traveling directly toward listener head
                if (r.distToHead > 18.dp.toPx()) {
                    val startDeg = (r.angleToHeadRad * (180f / PI.toFloat())) - 36f
                    drawArc(
                        color = accent.copy(alpha = (fade * 0.85f).coerceIn(0f, 1f)),
                        startAngle = startDeg,
                        sweepAngle = 72f,
                        useCenter = false,
                        topLeft = Offset(r.x - ringRadius, r.y - ringRadius),
                        size = Size(ringRadius * 2f, ringRadius * 2f),
                        style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }

            // 5. Center Clay Head Icon (Top-Down, Nose Pointing Up = 0°)
            val headW = 40.dp.toPx()
            val headH = 44.dp.toPx()

            // Forward listener heading cone when Gyro Lock is active
            if (isGyroLockActive && isHrtfEnabled) {
                val coneRadius = w * 0.28f
                drawArc(
                    brush = Brush.radialGradient(
                        colors = listOf(accent.copy(alpha = 0.24f), Color.Transparent),
                        center = Offset(cx, cy),
                        radius = coneRadius
                    ),
                    startAngle = -118f,
                    sweepAngle = 56f,
                    useCenter = true,
                    topLeft = Offset(cx - coneRadius, cy - coneRadius),
                    size = Size(coneRadius * 2f, coneRadius * 2f)
                )
            }

            // Live L/R Ear-Level ILD Meter Arcs (visually proving left/right KEMAR energy balance)
            val earLvlL = (rippleState.smoothL * 1.45f).coerceIn(0f, 1f)
            val earLvlR = (rippleState.smoothR * 1.45f).coerceIn(0f, 1f)
            val ildArcR = headW * 0.88f
            val ildTrackColor = Color(0x1EFFFFFF)
            // Left ear background & live arc (centered at 180° = left)
            drawArc(
                color = ildTrackColor,
                startAngle = 142f,
                sweepAngle = 76f,
                useCenter = false,
                topLeft = Offset(cx - ildArcR, cy - ildArcR),
                size = Size(ildArcR * 2f, ildArcR * 2f),
                style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
            )
            if (earLvlL > 0.02f) {
                val sweepL = 76f * earLvlL
                drawArc(
                    color = accent.copy(alpha = 0.28f + 0.72f * earLvlL),
                    startAngle = 180f - sweepL * 0.5f,
                    sweepAngle = sweepL,
                    useCenter = false,
                    topLeft = Offset(cx - ildArcR, cy - ildArcR),
                    size = Size(ildArcR * 2f, ildArcR * 2f),
                    style = Stroke(width = 4.5.dp.toPx(), cap = StrokeCap.Round)
                )
            }
            // Right ear background & live arc (centered at 0° = right)
            drawArc(
                color = ildTrackColor,
                startAngle = -38f,
                sweepAngle = 76f,
                useCenter = false,
                topLeft = Offset(cx - ildArcR, cy - ildArcR),
                size = Size(ildArcR * 2f, ildArcR * 2f),
                style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
            )
            if (earLvlR > 0.02f) {
                val sweepR = 76f * earLvlR
                drawArc(
                    color = accent.copy(alpha = 0.28f + 0.72f * earLvlR),
                    startAngle = -sweepR * 0.5f,
                    sweepAngle = sweepR,
                    useCenter = false,
                    topLeft = Offset(cx - ildArcR, cy - ildArcR),
                    size = Size(ildArcR * 2f, ildArcR * 2f),
                    style = Stroke(width = 4.5.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Drop shadow
            drawOval(
                color = Color(0x88000000),
                topLeft = Offset(cx - headW / 2f, cy - headH / 2f + 6.dp.toPx()),
                size = Size(headW, headH)
            )
            // Nose pointing up
            val noseW = 12.dp.toPx()
            val noseH = 14.dp.toPx()
            drawOval(
                brush = Brush.verticalGradient(listOf(Color(0xFF4A5985), Color(0xFF263050))),
                topLeft = Offset(cx - noseW / 2f, cy - headH / 2f - 5.dp.toPx()),
                size = Size(noseW, noseH)
            )
            // Headphone earcups (left & right) with live ILD rim glow
            val earW = 9.dp.toPx()
            val earH = 18.dp.toPx()
            drawRoundRect(
                brush = Brush.linearGradient(listOf(Color(0xFF323E61), Color(0xFF192138))),
                topLeft = Offset(cx - headW / 2f - 5.dp.toPx(), cy - earH / 2f),
                size = Size(earW, earH),
                cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
            )
            if (earLvlL > 0.05f) {
                drawRoundRect(
                    color = accent.copy(alpha = 0.75f * earLvlL),
                    topLeft = Offset(cx - headW / 2f - 5.dp.toPx(), cy - earH / 2f),
                    size = Size(earW, earH),
                    cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
                    style = Stroke(width = 1.6.dp.toPx())
                )
            }
            drawRoundRect(
                brush = Brush.linearGradient(listOf(Color(0xFF323E61), Color(0xFF192138))),
                topLeft = Offset(cx + headW / 2f - 4.dp.toPx(), cy - earH / 2f),
                size = Size(earW, earH),
                cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
            )
            if (earLvlR > 0.05f) {
                drawRoundRect(
                    color = accent.copy(alpha = 0.75f * earLvlR),
                    topLeft = Offset(cx + headW / 2f - 4.dp.toPx(), cy - earH / 2f),
                    size = Size(earW, earH),
                    cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
                    style = Stroke(width = 1.6.dp.toPx())
                )
            }
            // Cranium
            drawOval(
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xFF3A466B), Color(0xFF222B47), Color(0xFF151C30)),
                    start = Offset(cx - headW / 2f, cy - headH / 2f),
                    end = Offset(cx + headW / 2f, cy + headH / 2f)
                ),
                topLeft = Offset(cx - headW / 2f, cy - headH / 2f),
                size = Size(headW, headH)
            )
            // Subtle headband arc across center
            val bandW = 42.dp.toPx()
            val bandH = 5.dp.toPx()
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.34f),
                        Color(0x28FFFFFF),
                        accent.copy(alpha = 0.34f)
                    ),
                    startX = cx - bandW / 2f,
                    endX = cx + bandW / 2f
                ),
                topLeft = Offset(cx - bandW / 2f, cy - bandH / 2f),
                size = Size(bandW, bandH),
                cornerRadius = CornerRadius(bandH / 2f, bandH / 2f)
            )

            // 6. 3D Floor Shadow + Vertical Dashed Altitude Tether + Glowing Floating Clay Orb
            val orbScale = 0.76f + closeness * 0.26f + heightNorm * 0.30f + if (isDragging) 0.08f else 0f
            val baseOrbR = 19.dp.toPx() * orbScale
            val haloAlpha = (0.42f + closeness * 0.32f + heightNorm * 0.24f).coerceIn(0.35f, 1f)
            val tetherLen = kotlin.math.abs(orbY - floorY)

            // Grounded floor projection ellipse (shrinks & softens as orb rises overhead)
            val shadowScale = (1.0f - elevNorm * 0.42f).coerceIn(0.45f, 1.35f)
            val shadowW = baseOrbR * 1.65f * shadowScale
            val shadowH = baseOrbR * 0.72f * shadowScale
            val shadowAlpha = (0.52f - elevNorm * 0.22f).coerceIn(0.18f, 0.72f)
            drawOval(
                color = if (elevNorm < -0.05f) Color(0xFF1A0B38).copy(alpha = shadowAlpha) else Color.Black.copy(alpha = shadowAlpha),
                topLeft = Offset(floorX - shadowW / 2f, floorY - shadowH / 2f),
                size = Size(shadowW, shadowH)
            )

            // Vertical dashed altitude tether connecting floor projection to floating 3D orb
            if (tetherLen > 4.dp.toPx()) {
                drawCircle(
                    color = orbAccent.copy(alpha = 0.55f),
                    radius = 3.5.dp.toPx(),
                    center = Offset(floorX, floorY)
                )
                drawCircle(
                    color = orbAccent.copy(alpha = 0.28f),
                    radius = 7.dp.toPx(),
                    center = Offset(floorX, floorY),
                    style = Stroke(width = 1.dp.toPx())
                )
                drawLine(
                    brush = Brush.verticalGradient(
                        colors = listOf(orbAccent.copy(alpha = 0.82f), orbAccent.copy(alpha = 0.26f)),
                        startY = orbY,
                        endY = floorY
                    ),
                    start = Offset(orbX, orbY),
                    end = Offset(floorX, floorY),
                    strokeWidth = 1.8.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
                )
            }

            // Outer glowing halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        orbAccent.copy(alpha = 0.62f * haloAlpha),
                        orbAccent.copy(alpha = 0.18f * haloAlpha),
                        Color.Transparent
                    ),
                    center = Offset(orbX, orbY),
                    radius = baseOrbR * 2.15f
                ),
                radius = baseOrbR * 2.15f,
                center = Offset(orbX, orbY)
            )
            // Clay sphere body (sky-cyan overhead, accent ear-level, deep violet below)
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to Color(0xFFF0FEFF),
                        0.28f to lerp(Color(0xFF52F1FF), orbAccent, 0.45f),
                        0.68f to orbAccent,
                        1.0f to lerp(Color(0xFF005570), Color(0xFF2D0F5E), (-elevNorm).coerceAtLeast(0f))
                    ),
                    center = Offset(orbX - baseOrbR * 0.32f, orbY - baseOrbR * 0.32f),
                    radius = baseOrbR * 1.55f
                ),
                radius = baseOrbR,
                center = Offset(orbX, orbY)
            )
            // Bright specular rim
            drawCircle(
                color = Color(if (elevNorm >= 0f) 0xCCFFFFFF else 0x88E4CCFF),
                radius = baseOrbR - 0.8.dp.toPx(),
                center = Offset(orbX, orbY),
                style = Stroke(width = 1.1.dp.toPx())
            )
        }

        // Cardinal Angle Labels (0° top, 90° right, 180° bottom, 270° left)
        CardinalTick("0°", pulsedCardinal == 0, accent, Modifier.align(Alignment.TopCenter).padding(top = 8.dp))
        CardinalTick("90°", pulsedCardinal == 90, accent, Modifier.align(Alignment.CenterEnd).padding(end = 8.dp))
        CardinalTick("180°", pulsedCardinal == 180, accent, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp))
        CardinalTick("270°", pulsedCardinal == 270, accent, Modifier.align(Alignment.CenterStart).padding(start = 8.dp))
    }
}

@Composable
private fun CardinalTick(
    text: String,
    pulsed: Boolean,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val scale by animateFloatAsState(
        targetValue = if (pulsed) 1.22f else 1f,
        animationSpec = tween(160),
        label = "cardinalScale"
    )
    Text(
        text = text,
        color = if (pulsed) accent else GlassClayTokens.TextMuted,
        fontFamily = FontFamily.Monospace,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        modifier = modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
    )
}
