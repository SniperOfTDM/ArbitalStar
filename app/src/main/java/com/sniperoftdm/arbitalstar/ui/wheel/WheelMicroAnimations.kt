// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.wheel

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.sniperoftdm.arbitalstar.ui.navigation.ArbitalRoutes
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Sprinkled, small, tilted continuous micro-animations that pop out around the focused
 * Wheel screen name and left stage when settled (and tuck away during fast scrolling).
 */
@Composable
fun WheelMicroAnimationsOverlay(
    route: String,
    isFastScrolling: Boolean,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val popScale by animateFloatAsState(
        targetValue = if (isFastScrolling) 0f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.62f),
        label = "microIconsPop"
    )

    val infinite = rememberInfiniteTransition(label = "wheelMicroLoop")
    val beatPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "beatPhase"
    )
    val slowPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "slowPhase"
    )
    val toggleSlide by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "toggleSlide"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = popScale
            }
    ) {
        AnimatedContent(
            targetState = route,
            transitionSpec = {
                (fadeIn(tween(220)) + scaleIn(initialScale = 0.55f, animationSpec = spring(dampingRatio = 0.6f, stiffness = 320f))) togetherWith
                    (fadeOut(tween(130)) + scaleOut(targetScale = 0.72f, animationSpec = tween(130)))
            },
            label = "wheelMicroRoute"
        ) { activeRoute ->
            Box(modifier = Modifier.fillMaxSize()) {
                when (activeRoute) {
                    ArbitalRoutes.EQUALIZER -> EqualizerMicroSprinkles(beatPhase, slowPhase, accent, popScale)
                    ArbitalRoutes.PLAYER -> PlayerMicroSprinkles(beatPhase, slowPhase, accent, popScale)
                    ArbitalRoutes.LIBRARY -> LibraryMicroSprinkles(beatPhase, slowPhase, accent, popScale)
                    ArbitalRoutes.SPATIAL -> SpatialMicroSprinkles(beatPhase, slowPhase, accent, popScale)
                    ArbitalRoutes.SETTINGS -> SettingsMicroSprinkles(slowPhase, toggleSlide, accent, popScale)
                }
            }
        }
    }
}

@Composable
private fun BoxScope.EqualizerMicroSprinkles(
    beatPhase: Float,
    slowPhase: Float,
    accent: Color,
    popScale: Float
) {
    val bob = sin(beatPhase * 2f) // snappy DJ head-nod beat
    val sway = sin(slowPhase)

    // 1. Tiny DJ bobbing up & down behind a mini DJ deck right above the "Equalizer" title!
    Canvas(
        modifier = Modifier
            .align(Alignment.CenterStart)
            .offset(x = 128.dp, y = (-72).dp)
            .size(30.dp)
            .graphicsLayer {
                rotationZ = -10f + sway * 3f
                scaleX = popScale
                scaleY = popScale
            }
    ) {
        val sx = size.width / 30f
        val sy = size.height / 30f
        val headBobY = bob * 1.9f * sy
        val stroke = Stroke(width = 1.6f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round)

        // DJ head + headphones bobbing up & down
        drawCircle(accent, 3.6f * sx, Offset(15f * sx, 8.2f * sy + headBobY), style = stroke)
        // Headphones arc over DJ's head
        drawArc(
            color = Color.White.copy(alpha = 0.9f),
            startAngle = 190f,
            sweepAngle = 160f,
            useCenter = false,
            topLeft = Offset(10.2f * sx, 3.4f * sy + headBobY),
            size = Size(9.6f * sx, 8.8f * sy),
            style = Stroke(width = 1.4f * sx, cap = StrokeCap.Round)
        )
        // Little shoulders / arms moving on the decks
        val armL = sin(beatPhase) * 1.2f * sy
        val armR = -armL
        drawLine(accent.copy(alpha = 0.9f), Offset(12.2f * sx, 12.6f * sy + headBobY * 0.5f), Offset(7.5f * sx, 18.2f * sy + armL), 1.6f * sx, StrokeCap.Round)
        drawLine(accent.copy(alpha = 0.9f), Offset(17.8f * sx, 12.6f * sy + headBobY * 0.5f), Offset(22.5f * sx, 18.2f * sy + armR), 1.6f * sx, StrokeCap.Round)
        // Mini DJ console / board
        drawRoundRect(
            color = accent.copy(alpha = 0.25f),
            topLeft = Offset(2.5f * sx, 18.5f * sy),
            size = Size(25f * sx, 8.5f * sy),
            cornerRadius = CornerRadius(3f * sx, 3f * sx)
        )
        drawRoundRect(
            color = accent,
            topLeft = Offset(2.5f * sx, 18.5f * sy),
            size = Size(25f * sx, 8.5f * sy),
            cornerRadius = CornerRadius(3f * sx, 3f * sx),
            style = stroke
        )
        // Left & right spinning turntables on the DJ board
        drawCircle(Color.White.copy(alpha = 0.85f), 2.5f * sx, Offset(8f * sx, 22.8f * sy), style = Stroke(1.2f * sx))
        drawCircle(Color.White.copy(alpha = 0.85f), 2.5f * sx, Offset(22f * sx, 22.8f * sy), style = Stroke(1.2f * sx))
        // Crossfader sliding in middle
        val faderX = (15f + sin(slowPhase) * 2.2f) * sx
        drawLine(Color.White, Offset(12.5f * sx, 22.8f * sy), Offset(17.5f * sx, 22.8f * sy), 1.1f * sx, StrokeCap.Round)
        drawCircle(accent, 1.3f * sx, Offset(faderX, 22.8f * sy))
    }

    // 2. Small tilted bouncing mini EQ bars near bottom-left of description
    Canvas(
        modifier = Modifier
            .align(Alignment.CenterStart)
            .offset(x = 22.dp, y = 94.dp)
            .size(20.dp)
            .graphicsLayer {
                rotationZ = 15f
                translationY = sway * 3f
                scaleX = popScale
                scaleY = popScale
            }
    ) {
        val w = size.width
        val h = size.height
        val bars = floatArrayOf(
            0.35f + 0.55f * (0.5f + 0.5f * sin(beatPhase)),
            0.40f + 0.55f * (0.5f + 0.5f * sin(beatPhase + 1.8f)),
            0.30f + 0.60f * (0.5f + 0.5f * sin(beatPhase + 3.4f))
        )
        bars.forEachIndexed { idx, frac ->
            val bw = w * 0.22f
            val bh = h * frac
            val x = idx * (bw + w * 0.14f)
            drawRoundRect(
                color = accent.copy(alpha = 0.85f),
                topLeft = Offset(x, h - bh),
                size = Size(bw, bh),
                cornerRadius = CornerRadius(bw * 0.5f, bw * 0.5f)
            )
        }
    }

    // 3. Tiny tilted sliding fader icon sprinkled upper-left
    Canvas(
        modifier = Modifier
            .align(Alignment.CenterStart)
            .offset(x = 40.dp, y = (-122).dp)
            .size(18.dp)
            .graphicsLayer {
                rotationZ = -20f
                translationY = -sway * 3.5f
                scaleX = popScale
                scaleY = popScale
            }
    ) {
        val sx = size.width / 18f
        val sy = size.height / 18f
        drawLine(accent.copy(alpha = 0.65f), Offset(5f * sx, 2f * sy), Offset(5f * sx, 16f * sy), 1.6f * sx, StrokeCap.Round)
        drawLine(accent.copy(alpha = 0.65f), Offset(13f * sx, 2f * sy), Offset(13f * sx, 16f * sy), 1.6f * sx, StrokeCap.Round)
        drawCircle(Color.White, 2.3f * sx, Offset(5f * sx, (9f + sin(beatPhase) * 4f) * sy))
        drawCircle(accent, 2.3f * sx, Offset(13f * sx, (9f - sin(beatPhase) * 4f) * sy))
    }
}

@Composable
private fun BoxScope.PlayerMicroSprinkles(
    beatPhase: Float,
    slowPhase: Float,
    accent: Color,
    popScale: Float
) {
    val sway = sin(slowPhase)
    val bob = sin(beatPhase)

    // 1. Small spinning vinyl disc popped out beside "Player"
    Canvas(
        modifier = Modifier
            .align(Alignment.CenterStart)
            .offset(x = 128.dp, y = (-68).dp)
            .size(24.dp)
            .graphicsLayer {
                rotationZ = (slowPhase * (180f / PI.toFloat()))
                scaleX = popScale
                scaleY = popScale
            }
    ) {
        val r = size.minDimension * 0.45f
        drawCircle(accent.copy(alpha = 0.22f), r, center)
        drawCircle(accent, r, center, style = Stroke(1.6.dp.toPx()))
        drawCircle(Color.White.copy(alpha = 0.7f), r * 0.58f, center, style = Stroke(0.9.dp.toPx()))
        drawCircle(Color.White, r * 0.22f, center)
        drawArc(
            color = Color.White.copy(alpha = 0.85f),
            startAngle = -35f,
            sweepAngle = 55f,
            useCenter = false,
            topLeft = Offset(center.x - r * 0.78f, center.y - r * 0.78f),
            size = Size(r * 1.56f, r * 1.56f),
            style = Stroke(1.4.dp.toPx(), cap = StrokeCap.Round)
        )
    }

    // 2. Small tilted floating music note below description
    Canvas(
        modifier = Modifier
            .align(Alignment.CenterStart)
            .offset(x = 132.dp, y = 86.dp)
            .size(19.dp)
            .graphicsLayer {
                rotationZ = 18f + sway * 6f
                translationY = bob * 4f
                scaleX = popScale
                scaleY = popScale
            }
    ) {
        val sx = size.width / 20f
        val sy = size.height / 20f
        val stroke = Stroke(1.7f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val stem = Path().apply {
            moveTo(7f * sx, 14.5f * sy)
            lineTo(7f * sx, 4.5f * sy)
            lineTo(15.5f * sx, 3f * sy)
            lineTo(15.5f * sx, 13f * sy)
        }
        drawPath(stem, accent, style = stroke)
        drawCircle(Color.White, 2.2f * sx, Offset(5.2f * sx, 15f * sy))
        drawCircle(accent, 2.2f * sx, Offset(13.7f * sx, 13.5f * sy))
    }

    // 3. Tiny tilted play triangle pulsing upper-left
    Canvas(
        modifier = Modifier
            .align(Alignment.CenterStart)
            .offset(x = 34.dp, y = (-116).dp)
            .size(16.dp)
            .graphicsLayer {
                rotationZ = -18f
                val pulse = 1f + bob * 0.12f
                scaleX = popScale * pulse
                scaleY = popScale * pulse
            }
    ) {
        val w = size.width
        val h = size.height
        val tri = Path().apply {
            moveTo(w * 0.25f, h * 0.18f)
            lineTo(w * 0.85f, h * 0.50f)
            lineTo(w * 0.25f, h * 0.82f)
            close()
        }
        drawPath(tri, accent.copy(alpha = 0.75f))
    }
}

@Composable
private fun BoxScope.LibraryMicroSprinkles(
    beatPhase: Float,
    slowPhase: Float,
    accent: Color,
    popScale: Float
) {
    val sway = sin(slowPhase)
    val fan = (0.5f + 0.5f * sin(beatPhase))

    // 1. Small tilted album sleeves gently fanning open beside "Library"
    Canvas(
        modifier = Modifier
            .align(Alignment.CenterStart)
            .offset(x = 128.dp, y = (-68).dp)
            .size(24.dp)
            .graphicsLayer {
                rotationZ = -14f
                scaleX = popScale
                scaleY = popScale
            }
    ) {
        val sx = size.width / 24f
        val sy = size.height / 24f
        val stroke = Stroke(1.5f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round)
        // Peeking vinyl disc sliding out & in
        drawCircle(Color.White.copy(alpha = 0.78f), 5.2f * sx, Offset((15f + fan * 3.5f) * sx, 12f * sy), style = stroke)
        // Front sleeve
        drawRoundRect(
            color = accent.copy(alpha = 0.26f),
            topLeft = Offset(3f * sx, 5f * sy),
            size = Size(13f * sx, 14f * sy),
            cornerRadius = CornerRadius(2.5f * sx, 2.5f * sx)
        )
        drawRoundRect(
            color = accent,
            topLeft = Offset(3f * sx, 5f * sy),
            size = Size(13f * sx, 14f * sy),
            cornerRadius = CornerRadius(2.5f * sx, 2.5f * sx),
            style = stroke
        )
    }

    // 2. Tiny tilted tilted sparkle + playlist lines lower-left
    Canvas(
        modifier = Modifier
            .align(Alignment.CenterStart)
            .offset(x = 28.dp, y = 92.dp)
            .size(18.dp)
            .graphicsLayer {
                rotationZ = 16f + sway * 5f
                translationY = sway * 3.5f
                scaleX = popScale
                scaleY = popScale
            }
    ) {
        val sx = size.width / 18f
        val sy = size.height / 18f
        drawLine(accent, Offset(2f * sx, 5f * sy), Offset(14f * sx, 5f * sy), 1.8f * sx, StrokeCap.Round)
        drawLine(Color.White.copy(alpha = 0.8f), Offset(2f * sx, 9.5f * sy), Offset(11f * sx, 9.5f * sy), 1.8f * sx, StrokeCap.Round)
        drawLine(accent.copy(alpha = 0.75f), Offset(2f * sx, 14f * sy), Offset(9f * sx, 14f * sy), 1.8f * sx, StrokeCap.Round)
    }

    // 3. Tiny tilted magnifying glass upper-left
    Canvas(
        modifier = Modifier
            .align(Alignment.CenterStart)
            .offset(x = 44.dp, y = (-118).dp)
            .size(17.dp)
            .graphicsLayer {
                rotationZ = -18f + sway * 8f
                scaleX = popScale
                scaleY = popScale
            }
    ) {
        val sx = size.width / 18f
        val sy = size.height / 18f
        drawCircle(accent.copy(alpha = 0.82f), 5f * sx, Offset(7.5f * sx, 7.5f * sy), style = Stroke(1.6f * sx))
        drawLine(Color.White.copy(alpha = 0.8f), Offset(11.3f * sx, 11.3f * sy), Offset(15.5f * sx, 15.5f * sy), 1.8f * sx, StrokeCap.Round)
    }
}

@Composable
private fun BoxScope.SpatialMicroSprinkles(
    beatPhase: Float,
    slowPhase: Float,
    accent: Color,
    popScale: Float
) {
    val orbit = slowPhase * 1.4f
    val pulse = 0.5f + 0.5f * sin(beatPhase)

    // 1. Tiny orbiting 3D satellite around a mini core beside "8D Audio"
    Canvas(
        modifier = Modifier
            .align(Alignment.CenterStart)
            .offset(x = 136.dp, y = (-66).dp)
            .size(26.dp)
            .graphicsLayer {
                rotationZ = -16f
                scaleX = popScale
                scaleY = popScale
            }
    ) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val rx = size.width * 0.42f
        val ry = size.height * 0.22f
        drawOval(
            color = accent.copy(alpha = 0.45f),
            topLeft = Offset(cx - rx, cy - ry),
            size = Size(rx * 2f, ry * 2f),
            style = Stroke(1.2.dp.toPx())
        )
        drawCircle(Color.White.copy(alpha = 0.85f), 2.8.dp.toPx(), Offset(cx, cy))
        val satX = cx + cos(orbit) * rx
        val satY = cy + sin(orbit) * ry
        drawCircle(accent, 3.0.dp.toPx(), Offset(satX, satY))
    }

    // 2. Small tilted headphones with pulsing sound wave arcs below description
    Canvas(
        modifier = Modifier
            .align(Alignment.CenterStart)
            .offset(x = 120.dp, y = 88.dp)
            .size(21.dp)
            .graphicsLayer {
                rotationZ = 14f
                translationY = sin(slowPhase) * 3f
                scaleX = popScale
                scaleY = popScale
            }
    ) {
        val sx = size.width / 22f
        val sy = size.height / 22f
        val stroke = Stroke(1.6f * sx, cap = StrokeCap.Round)
        drawArc(accent, 180f, 180f, false, Offset(4f * sx, 5f * sy), Size(14f * sx, 13f * sy), style = stroke)
        drawRoundRect(Color.White, Offset(3f * sx, 11.5f * sy), Size(3.5f * sx, 6.2f * sy), CornerRadius(1.8f * sx, 1.8f * sx))
        drawRoundRect(Color.White, Offset(15.5f * sx, 11.5f * sy), Size(3.5f * sx, 6.2f * sy), CornerRadius(1.8f * sx, 1.8f * sx))
        // Tiny pulsing wave arc above headband
        drawArc(
            color = accent.copy(alpha = 0.25f + 0.7f * pulse),
            startAngle = 215f,
            sweepAngle = 110f,
            useCenter = false,
            topLeft = Offset(2f * sx, 1.5f * sy),
            size = Size(18f * sx, 10f * sy),
            style = Stroke(1.2f * sx, cap = StrokeCap.Round)
        )
    }

    // 3. Tiny radar ripple dot upper-left
    Canvas(
        modifier = Modifier
            .align(Alignment.CenterStart)
            .offset(x = 38.dp, y = (-116).dp)
            .size(16.dp)
            .graphicsLayer {
                scaleX = popScale
                scaleY = popScale
            }
    ) {
        drawCircle(accent.copy(alpha = (1f - pulse) * 0.65f), size.minDimension * (0.22f + pulse * 0.26f), center, style = Stroke(1.2.dp.toPx()))
        drawCircle(accent, 2.2.dp.toPx(), center)
    }
}

@Composable
private fun BoxScope.SettingsMicroSprinkles(
    slowPhase: Float,
    toggleSlide: Float,
    accent: Color,
    popScale: Float
) {
    val deg = slowPhase * (180f / PI.toFloat())

    // 1. Two tiny interlocking spinning gears beside "Settings"
    Canvas(
        modifier = Modifier
            .align(Alignment.CenterStart)
            .offset(x = 132.dp, y = (-68).dp)
            .size(26.dp)
            .graphicsLayer {
                scaleX = popScale
                scaleY = popScale
            }
    ) {
        val c1 = Offset(size.width * 0.36f, size.height * 0.56f)
        val c2 = Offset(size.width * 0.72f, size.height * 0.30f)

        rotate(deg, pivot = c1) {
            drawCircle(accent, 4.8.dp.toPx(), c1, style = Stroke(1.4.dp.toPx()))
            for (k in 0 until 6) {
                rotate(k * 60f, pivot = c1) {
                    drawLine(accent, Offset(c1.x, c1.y - 6.8.dp.toPx()), Offset(c1.x, c1.y - 4.8.dp.toPx()), 1.6.dp.toPx(), StrokeCap.Round)
                }
            }
        }
        rotate(-deg * 1.4f, pivot = c2) {
            drawCircle(Color.White.copy(alpha = 0.85f), 3.2.dp.toPx(), c2, style = Stroke(1.3.dp.toPx()))
            for (k in 0 until 6) {
                rotate(k * 60f, pivot = c2) {
                    drawLine(Color.White.copy(alpha = 0.85f), Offset(c2.x, c2.y - 4.8.dp.toPx()), Offset(c2.x, c2.y - 3.2.dp.toPx()), 1.4.dp.toPx(), StrokeCap.Round)
                }
            }
        }
    }

    // 2. Small tilted toggle switch gently sliding back & forth below description
    Canvas(
        modifier = Modifier
            .align(Alignment.CenterStart)
            .offset(x = 30.dp, y = 92.dp)
            .size(width = 24.dp, height = 14.dp)
            .graphicsLayer {
                rotationZ = -14f
                scaleX = popScale
                scaleY = popScale
            }
    ) {
        val r = size.height / 2f
        drawRoundRect(
            color = accent.copy(alpha = 0.25f + toggleSlide * 0.25f),
            size = size,
            cornerRadius = CornerRadius(r, r)
        )
        drawRoundRect(
            color = accent.copy(alpha = 0.85f),
            size = size,
            cornerRadius = CornerRadius(r, r),
            style = Stroke(1.2.dp.toPx())
        )
        val knobX = r + toggleSlide * (size.width - size.height)
        drawCircle(Color.White, r * 0.62f, Offset(knobX, r))
    }

    // 3. Tiny tilted diamond sparkle upper-left
    Canvas(
        modifier = Modifier
            .align(Alignment.CenterStart)
            .offset(x = 42.dp, y = (-116).dp)
            .size(14.dp)
            .graphicsLayer {
                rotationZ = 18f + sin(slowPhase) * 14f
                scaleX = popScale
                scaleY = popScale
            }
    ) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val p = Path().apply {
            moveTo(cx, 0f)
            lineTo(cx + size.width * 0.18f, cy - size.height * 0.18f)
            lineTo(size.width, cy)
            lineTo(cx + size.width * 0.18f, cy + size.height * 0.18f)
            lineTo(cx, size.height)
            lineTo(cx - size.width * 0.18f, cy + size.height * 0.18f)
            lineTo(0f, cy)
            lineTo(cx - size.width * 0.18f, cy - size.height * 0.18f)
            close()
        }
        drawPath(p, accent.copy(alpha = 0.8f))
    }
}
