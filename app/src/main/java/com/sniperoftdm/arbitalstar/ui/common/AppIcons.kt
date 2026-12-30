// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sniperoftdm.arbitalstar.queue.RepeatMode

/**
 * Custom Canvas icons faithfully matching the inline SVGs across the 5 HTML prototypes.
 */
object AppIcons {

    @Composable
    fun PlayPauseMorph(
        progress: Float, // 0f = Play triangle, 1f = Pause bars
        color: Color,
        modifier: Modifier = Modifier.size(32.dp)
    ) {
        // Matches player.html vertex interpolation
        val t = progress.coerceIn(0f, 1f)
        val eased = if (t < 0.5f) 2f * t * t else 1f - ((-2f * t + 2f) * (-2f * t + 2f)) / 2f

        Canvas(modifier = modifier) {
            val sx = size.width / 24f
            val sy = size.height / 24f

            fun lerpPt(x0: Float, y0: Float, x1: Float, y1: Float): Offset =
                Offset((x0 + (x1 - x0) * eased) * sx, (y0 + (y1 - y0) * eased) * sy)

            val left = Path().apply {
                val p0 = lerpPt(7.4f, 5.2f, 6.2f, 5.2f)
                val p1 = lerpPt(13.8f, 8.6f, 10.2f, 5.2f)
                val p2 = lerpPt(13.8f, 15.4f, 10.2f, 18.8f)
                val p3 = lerpPt(7.4f, 18.8f, 6.2f, 18.8f)
                moveTo(p0.x, p0.y)
                lineTo(p1.x, p1.y)
                lineTo(p2.x, p2.y)
                lineTo(p3.x, p3.y)
                close()
            }
            val right = Path().apply {
                val p0 = lerpPt(13.8f, 8.6f, 13.8f, 5.2f)
                val p1 = lerpPt(20.2f, 12.0f, 17.8f, 5.2f)
                val p2 = lerpPt(20.2f, 12.0f, 17.8f, 18.8f)
                val p3 = lerpPt(13.8f, 15.4f, 13.8f, 18.8f)
                moveTo(p0.x, p0.y)
                lineTo(p1.x, p1.y)
                lineTo(p2.x, p2.y)
                lineTo(p3.x, p3.y)
                close()
            }

            val stroke = Stroke(width = 1.2f * sx, join = StrokeJoin.Round, cap = StrokeCap.Round)
            drawPath(left, color)
            drawPath(left, color, style = stroke)
            drawPath(right, color)
            drawPath(right, color, style = stroke)
        }
    }

    @Composable
    fun PlaySolid(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) {
        Canvas(modifier = modifier.size(size)) {
            val sx = this.size.width / 24f
            val sy = this.size.height / 24f
            val path = Path().apply {
                moveTo(7.5f * sx, 4.8f * sy)
                lineTo(19.5f * sx, 12f * sy)
                lineTo(7.5f * sx, 19.2f * sy)
                close()
            }
            drawPath(path, color)
            drawPath(path, color, style = Stroke(width = 1.8f * sx, join = StrokeJoin.Round))
        }
    }

    @Composable
    fun Previous(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) {
        Canvas(modifier = modifier.size(size)) {
            val sx = this.size.width / 24f
            val sy = this.size.height / 24f
            drawRoundRect(
                color = color,
                topLeft = Offset(4f * sx, 5f * sy),
                size = Size(2.8f * sx, 14f * sy),
                cornerRadius = CornerRadius(1.4f * sx, 1.4f * sy)
            )
            val tri = Path().apply {
                moveTo(19.6f * sx, 6f * sy)
                lineTo(19.6f * sx, 18f * sy)
                lineTo(9.4f * sx, 12f * sy)
                close()
            }
            drawPath(tri, color)
            drawPath(tri, color, style = Stroke(width = 1.4f * sx, join = StrokeJoin.Round))
        }
    }

    @Composable
    fun Next(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) {
        Canvas(modifier = modifier.size(size)) {
            val sx = this.size.width / 24f
            val sy = this.size.height / 24f
            drawRoundRect(
                color = color,
                topLeft = Offset(17.2f * sx, 5f * sy),
                size = Size(2.8f * sx, 14f * sy),
                cornerRadius = CornerRadius(1.4f * sx, 1.4f * sy)
            )
            val tri = Path().apply {
                moveTo(4.4f * sx, 6f * sy)
                lineTo(4.4f * sx, 18f * sy)
                lineTo(14.6f * sx, 12f * sy)
                close()
            }
            drawPath(tri, color)
            drawPath(tri, color, style = Stroke(width = 1.4f * sx, join = StrokeJoin.Round))
        }
    }

    @Composable
    fun Shuffle(color: Color, size: Dp = 20.dp, modifier: Modifier = Modifier) {
        Canvas(modifier = modifier.size(size)) {
            val sx = this.size.width / 24f
            val sy = this.size.height / 24f
            val stroke = Stroke(width = 2f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawLine(color, Offset(4f * sx, 20f * sy), Offset(21f * sx, 3f * sy), strokeWidth = 2f * sx, cap = StrokeCap.Round)
            drawLine(color, Offset(4f * sx, 4f * sy), Offset(9f * sx, 9f * sy), strokeWidth = 2f * sx, cap = StrokeCap.Round)
            drawLine(color, Offset(15f * sx, 15f * sy), Offset(21f * sx, 21f * sy), strokeWidth = 2f * sx, cap = StrokeCap.Round)
            val topArrow = Path().apply {
                moveTo(16f * sx, 3f * sy)
                lineTo(21f * sx, 3f * sy)
                lineTo(21f * sx, 8f * sy)
            }
            val botArrow = Path().apply {
                moveTo(21f * sx, 16f * sy)
                lineTo(21f * sx, 21f * sy)
                lineTo(16f * sx, 21f * sy)
            }
            drawPath(topArrow, color, style = stroke)
            drawPath(botArrow, color, style = stroke)
        }
    }

    @Composable
    fun Repeat(color: Color, mode: RepeatMode = RepeatMode.OFF, size: Dp = 20.dp, modifier: Modifier = Modifier) {
        Canvas(modifier = modifier.size(size)) {
            val sx = this.size.width / 24f
            val sy = this.size.height / 24f
            val stroke = Stroke(width = 2f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val top = Path().apply {
                moveTo(3f * sx, 11f * sy)
                lineTo(3f * sx, 9f * sy)
                cubicTo(3f * sx, 6.8f * sy, 4.8f * sx, 5f * sy, 7f * sx, 5f * sy)
                lineTo(21f * sx, 5f * sy)
            }
            val topHead = Path().apply {
                moveTo(17f * sx, 1.5f * sy)
                lineTo(21f * sx, 5f * sy)
                lineTo(17f * sx, 8.5f * sy)
            }
            val bot = Path().apply {
                moveTo(21f * sx, 13f * sy)
                lineTo(21f * sx, 15f * sy)
                cubicTo(21f * sx, 17.2f * sy, 19.2f * sx, 19f * sy, 17f * sx, 19f * sy)
                lineTo(3f * sx, 19f * sy)
            }
            val botHead = Path().apply {
                moveTo(7f * sx, 22.5f * sy)
                lineTo(3f * sx, 19f * sy)
                lineTo(7f * sx, 15.5f * sy)
            }
            drawPath(top, color, style = stroke)
            drawPath(topHead, color, style = stroke)
            drawPath(bot, color, style = stroke)
            drawPath(botHead, color, style = stroke)

            if (mode == RepeatMode.ONE) {
                // Draw crisp "1" indicator in center
                drawLine(color, Offset(12f * sx, 9.2f * sy), Offset(12f * sx, 14.8f * sy), strokeWidth = 2f * sx, cap = StrokeCap.Round)
                drawLine(color, Offset(10.6f * sx, 10.4f * sy), Offset(12f * sx, 9.2f * sy), strokeWidth = 1.8f * sx, cap = StrokeCap.Round)
            }
        }
    }

    @Composable
    fun LibraryStacks(color: Color, size: Dp = 27.dp, modifier: Modifier = Modifier) {
        Canvas(modifier = modifier.size(size)) {
            val sx = this.size.width / 24f
            val sy = this.size.height / 24f
            val stroke = Stroke(width = 2f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val p1 = Path().apply {
                moveTo(4f * sx, 19f * sy)
                lineTo(4f * sx, 5f * sy)
                cubicTo(4f * sx, 3.9f * sy, 4.9f * sx, 3f * sy, 6f * sx, 3f * sy)
                lineTo(7f * sx, 3f * sy)
            }
            val p2 = Path().apply {
                moveTo(9f * sx, 21f * sy)
                lineTo(9f * sx, 5f * sy)
                cubicTo(9f * sx, 3.9f * sy, 9.9f * sx, 3f * sy, 11f * sx, 3f * sy)
                lineTo(12f * sx, 3f * sy)
            }
            drawPath(p1, color, style = stroke)
            drawPath(p2, color, style = stroke)
            drawRoundRect(
                color = color,
                topLeft = Offset(14f * sx, 4f * sy),
                size = Size(6f * sx, 16f * sy),
                cornerRadius = CornerRadius(2f * sx, 2f * sy),
                style = stroke
            )
        }
    }

    @Composable
    fun EqualizerSliders(color: Color, size: Dp = 27.dp, modifier: Modifier = Modifier) {
        Canvas(modifier = modifier.size(size)) {
            val sx = this.size.width / 24f
            val sy = this.size.height / 24f
            val w = 2.1f * sx
            drawLine(color, Offset(6f * sx, 4f * sy), Offset(6f * sx, 20f * sy), w, StrokeCap.Round)
            drawCircle(color, 2.5f * sx, Offset(6f * sx, 14f * sy))
            drawLine(color, Offset(12f * sx, 4f * sy), Offset(12f * sx, 20f * sy), w, StrokeCap.Round)
            drawCircle(color, 2.5f * sx, Offset(12f * sx, 8.5f * sy))
            drawLine(color, Offset(18f * sx, 4f * sy), Offset(18f * sx, 20f * sy), w, StrokeCap.Round)
            drawCircle(color, 2.5f * sx, Offset(18f * sx, 15.5f * sy))
        }
    }

    @Composable
    fun SpatialOrbits(color: Color, size: Dp = 28.dp, modifier: Modifier = Modifier) {
        Canvas(modifier = modifier.size(size)) {
            val sx = this.size.width / 24f
            val sy = this.size.height / 24f
            val stroke = Stroke(width = 1.9f * sx)
            drawCircle(color, 2.6f * sx, center)
            val ovalSize = Size(19f * sx, 9f * sy)
            val topLeft = Offset((this.size.width - ovalSize.width) / 2f, (this.size.height - ovalSize.height) / 2f)
            rotate(-24f) {
                drawOval(color, topLeft = topLeft, size = ovalSize, style = stroke)
            }
            rotate(24f) {
                drawOval(color, topLeft = topLeft, size = ovalSize, style = stroke)
            }
        }
    }

    @Composable
    fun ChevronDown(color: Color, size: Dp = 14.dp, modifier: Modifier = Modifier) {
        Canvas(modifier = modifier.size(size)) {
            val sx = this.size.width / 24f
            val sy = this.size.height / 24f
            val path = Path().apply {
                moveTo(6f * sx, 9f * sy)
                lineTo(12f * sx, 15f * sy)
                lineTo(18f * sx, 9f * sy)
            }
            drawPath(path, color, style = Stroke(2.6f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    @Composable
    fun ChevronRight(color: Color, size: Dp = 16.dp, modifier: Modifier = Modifier) {
        Canvas(modifier = modifier.size(size)) {
            val sx = this.size.width / 24f
            val sy = this.size.height / 24f
            val path = Path().apply {
                moveTo(9f * sx, 6f * sy)
                lineTo(15f * sx, 12f * sy)
                lineTo(9f * sx, 18f * sy)
            }
            drawPath(path, color, style = Stroke(2.4f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    @Composable
    fun ArrowRight(color: Color, size: Dp = 14.dp, modifier: Modifier = Modifier) {
        Canvas(modifier = modifier.size(size)) {
            val sx = this.size.width / 24f
            val sy = this.size.height / 24f
            val stroke = Stroke(2.4f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawLine(color, Offset(5f * sx, 12f * sy), Offset(19f * sx, 12f * sy), 2.4f * sx, StrokeCap.Round)
            val head = Path().apply {
                moveTo(13f * sx, 6f * sy)
                lineTo(19f * sx, 12f * sy)
                lineTo(13f * sx, 18f * sy)
            }
            drawPath(head, color, style = stroke)
        }
    }

    @Composable
    fun ChevronLeft(color: Color, size: Dp = 18.dp, modifier: Modifier = Modifier) {
        Canvas(modifier = modifier.size(size)) {
            val sx = this.size.width / 24f
            val sy = this.size.height / 24f
            val path = Path().apply {
                moveTo(15f * sx, 18f * sy)
                lineTo(9f * sx, 12f * sy)
                lineTo(15f * sx, 6f * sy)
            }
            drawPath(path, color, style = Stroke(2.4f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    @Composable
    fun Search(color: Color, size: Dp = 18.dp, modifier: Modifier = Modifier) {
        Canvas(modifier = modifier.size(size)) {
            val sx = this.size.width / 24f
            val sy = this.size.height / 24f
            val stroke = Stroke(2.2f * sx, cap = StrokeCap.Round)
            drawCircle(color, 7f * sx, Offset(11f * sx, 11f * sy), style = stroke)
            drawLine(color, Offset(16.2f * sx, 16.2f * sy), Offset(21f * sx, 21f * sy), 2.2f * sx, StrokeCap.Round)
        }
    }

    @Composable
    fun Close(color: Color, size: Dp = 16.dp, modifier: Modifier = Modifier) {
        Canvas(modifier = modifier.size(size)) {
            val sx = this.size.width / 24f
            val sy = this.size.height / 24f
            drawLine(color, Offset(6f * sx, 6f * sy), Offset(18f * sx, 18f * sy), 2.4f * sx, StrokeCap.Round)
            drawLine(color, Offset(18f * sx, 6f * sy), Offset(6f * sx, 18f * sy), 2.4f * sx, StrokeCap.Round)
        }
    }

    @Composable
    fun Plus(color: Color, size: Dp = 20.dp, modifier: Modifier = Modifier) {
        Canvas(modifier = modifier.size(size)) {
            val sx = this.size.width / 24f
            val sy = this.size.height / 24f
            drawLine(color, Offset(12f * sx, 5f * sy), Offset(12f * sx, 19f * sy), 2.5f * sx, StrokeCap.Round)
            drawLine(color, Offset(5f * sx, 12f * sy), Offset(19f * sx, 12f * sy), 2.5f * sx, StrokeCap.Round)
        }
    }

    @Composable
    fun MoreDots(color: Color, size: Dp = 18.dp, modifier: Modifier = Modifier) {
        Canvas(modifier = modifier.size(size)) {
            val sx = this.size.width / 24f
            val sy = this.size.height / 24f
            val r = 1.8f * sx
            drawCircle(color, r, Offset(12f * sx, 5.5f * sy))
            drawCircle(color, r, Offset(12f * sx, 12f * sy))
            drawCircle(color, r, Offset(12f * sx, 18.5f * sy))
        }
    }

    @Composable
    fun DragHandle(color: Color, size: Dp = 18.dp, modifier: Modifier = Modifier) {
        Canvas(modifier = modifier.size(size)) {
            val sx = this.size.width / 24f
            val sy = this.size.height / 24f
            val w = 2f * sx
            drawLine(color, Offset(5f * sx, 8.5f * sy), Offset(19f * sx, 8.5f * sy), w, StrokeCap.Round)
            drawLine(color, Offset(5f * sx, 15.5f * sy), Offset(19f * sx, 15.5f * sy), w, StrokeCap.Round)
        }
    }

    @Composable
    fun ResetArrow(color: Color, size: Dp = 16.dp, modifier: Modifier = Modifier) {
        Canvas(modifier = modifier.size(size)) {
            val sx = this.size.width / 24f
            val sy = this.size.height / 24f
            val stroke = Stroke(2.4f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawArc(
                color = color,
                startAngle = -140f,
                sweepAngle = 290f,
                useCenter = false,
                topLeft = Offset(3.5f * sx, 3.5f * sy),
                size = Size(17f * sx, 17f * sy),
                style = stroke
            )
            val head = Path().apply {
                moveTo(3.5f * sx, 3.5f * sy)
                lineTo(3.5f * sx, 8.5f * sy)
                lineTo(8.5f * sx, 8.5f * sy)
            }
            drawPath(head, color, style = stroke)
        }
    }

    @Composable
    fun Trash(color: Color, size: Dp = 18.dp, modifier: Modifier = Modifier) {
        Canvas(modifier = modifier.size(size)) {
            val sx = this.size.width / 24f
            val sy = this.size.height / 24f
            val stroke = Stroke(2f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawLine(color, Offset(3f * sx, 6f * sy), Offset(21f * sx, 6f * sy), 2f * sx, StrokeCap.Round)
            drawLine(color, Offset(8f * sx, 6f * sy), Offset(9.5f * sx, 3.5f * sy), 2f * sx, StrokeCap.Round)
            drawLine(color, Offset(14.5f * sx, 3.5f * sy), Offset(16f * sx, 6f * sy), 2f * sx, StrokeCap.Round)
            drawLine(color, Offset(9.5f * sx, 3.5f * sy), Offset(14.5f * sx, 3.5f * sy), 2f * sx, StrokeCap.Round)
            val body = Path().apply {
                moveTo(6f * sx, 6f * sy)
                lineTo(7.2f * sx, 19.5f * sy)
                lineTo(16.8f * sx, 19.5f * sy)
                lineTo(18f * sx, 6f * sy)
            }
            drawPath(body, color, style = stroke)
        }
    }

    @Composable
    fun MusicNote(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) {
        Canvas(modifier = modifier.size(size)) {
            val sx = this.size.width / 24f
            val sy = this.size.height / 24f
            val stroke = Stroke(2f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val stem = Path().apply {
                moveTo(9f * sx, 17f * sy)
                lineTo(9f * sx, 5.5f * sy)
                lineTo(19f * sx, 4f * sy)
                lineTo(19f * sx, 15.5f * sy)
            }
            drawPath(stem, color, style = stroke)
            drawCircle(color, 2.5f * sx, Offset(6.5f * sx, 17.5f * sy), style = stroke)
            drawCircle(color, 2.5f * sx, Offset(16.5f * sx, 16f * sy), style = stroke)
        }
    }

    @Composable
    fun Headphones(color: Color, size: Dp = 18.dp, modifier: Modifier = Modifier) {
        Canvas(modifier = modifier.size(size)) {
            val sx = this.size.width / 24f
            val sy = this.size.height / 24f
            val stroke = Stroke(2f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawArc(
                color = color,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(3.5f * sx, 4f * sy),
                size = Size(17f * sx, 16f * sy),
                style = stroke
            )
            drawRoundRect(
                color = color,
                topLeft = Offset(3f * sx, 12.5f * sy),
                size = Size(4f * sx, 7f * sy),
                cornerRadius = CornerRadius(2f * sx, 2f * sy),
                style = stroke
            )
            drawRoundRect(
                color = color,
                topLeft = Offset(17f * sx, 12.5f * sy),
                size = Size(4f * sx, 7f * sy),
                cornerRadius = CornerRadius(2f * sx, 2f * sy),
                style = stroke
            )
        }
    }

    @Composable
    fun QueueNext(color: Color, size: Dp = 18.dp, modifier: Modifier = Modifier) {
        Canvas(modifier = modifier.size(size)) {
            val sx = this.size.width / 24f
            val sy = this.size.height / 24f
            val w = 2f * sx
            drawLine(color, Offset(4f * sx, 6f * sy), Offset(16f * sx, 6f * sy), w, StrokeCap.Round)
            drawLine(color, Offset(4f * sx, 12f * sy), Offset(12f * sx, 12f * sy), w, StrokeCap.Round)
            drawLine(color, Offset(4f * sx, 18f * sy), Offset(12f * sx, 18f * sy), w, StrokeCap.Round)
            val tri = Path().apply {
                moveTo(15f * sx, 12f * sy)
                lineTo(20.5f * sx, 15.5f * sy)
                lineTo(15f * sx, 19f * sy)
                close()
            }
            drawPath(tri, color)
        }
    }

    @Composable
    fun PlaylistAdd(color: Color, size: Dp = 18.dp, modifier: Modifier = Modifier) {
        Canvas(modifier = modifier.size(size)) {
            val sx = this.size.width / 24f
            val sy = this.size.height / 24f
            val w = 2f * sx
            drawLine(color, Offset(4f * sx, 6f * sy), Offset(16f * sx, 6f * sy), w, StrokeCap.Round)
            drawLine(color, Offset(4f * sx, 12f * sy), Offset(12f * sx, 12f * sy), w, StrokeCap.Round)
            drawLine(color, Offset(4f * sx, 18f * sy), Offset(10f * sx, 18f * sy), w, StrokeCap.Round)
            drawLine(color, Offset(17f * sx, 12f * sy), Offset(17f * sx, 20f * sy), w, StrokeCap.Round)
            drawLine(color, Offset(13f * sx, 16f * sy), Offset(21f * sx, 16f * sy), w, StrokeCap.Round)
        }
    }

    @Composable
    fun Heart(
        filled: Boolean,
        color: Color,
        size: Dp = 22.dp,
        modifier: Modifier = Modifier
    ) {
        Canvas(modifier = modifier.size(size)) {
            val sx = this.size.width / 24f
            val sy = this.size.height / 24f
            val path = Path().apply {
                moveTo(12f * sx, 20.6f * sy)
                cubicTo(12f * sx, 20.6f * sy, 3.5f * sx, 14.9f * sy, 3.5f * sx, 8.8f * sy)
                cubicTo(3.5f * sx, 5.6f * sy, 6.0f * sx, 3.5f * sy, 8.7f * sx, 3.5f * sy)
                cubicTo(10.3f * sx, 3.5f * sy, 11.4f * sx, 4.3f * sy, 12f * sx, 5.3f * sy)
                cubicTo(12.6f * sx, 4.3f * sy, 13.7f * sx, 3.5f * sy, 15.3f * sx, 3.5f * sy)
                cubicTo(18.0f * sx, 3.5f * sy, 20.5f * sx, 5.6f * sy, 20.5f * sx, 8.8f * sy)
                cubicTo(20.5f * sx, 14.9f * sy, 12f * sx, 20.6f * sy, 12f * sx, 20.6f * sy)
                close()
            }
            if (filled) {
                drawPath(path, color)
            } else {
                drawPath(path, color, style = Stroke(width = 1.9f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }

    @Composable
    fun MoreDotsHorizontal(color: Color, size: Dp = 18.dp, modifier: Modifier = Modifier) {
        Canvas(modifier = modifier.size(size)) {
            val sx = this.size.width / 24f
            val sy = this.size.height / 24f
            val r = 1.75f * sx
            drawCircle(color, r, Offset(6f * sx, 12f * sy))
            drawCircle(color, r, Offset(12f * sx, 12f * sy))
            drawCircle(color, r, Offset(18f * sx, 12f * sy))
        }
    }

    @Composable
    fun SettingsGear(color: Color, size: Dp = 26.dp, modifier: Modifier = Modifier) {
        Canvas(modifier = modifier.size(size)) {
            val sx = this.size.width / 24f
            val sy = this.size.height / 24f
            val stroke = Stroke(width = 1.9f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawCircle(color, 3.2f * sx, center, style = stroke)
            drawCircle(color, 7.2f * sx, center, style = stroke)
            for (k in 0 until 8) {
                rotate(k * 45f) {
                    drawLine(
                        color = color,
                        start = Offset(12f * sx, 2.2f * sy),
                        end = Offset(12f * sx, 4.6f * sy),
                        strokeWidth = 2.2f * sx,
                        cap = StrokeCap.Round
                    )
                }
            }
        }
    }
}
