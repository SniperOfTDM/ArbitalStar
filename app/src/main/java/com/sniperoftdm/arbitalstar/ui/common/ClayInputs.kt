// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.common

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sniperoftdm.arbitalstar.app.UiThemeStyle
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette
import com.sniperoftdm.arbitalstar.ui.theme.LocalUiThemeStyle
import kotlin.math.abs

/**
 * Glass groove + inflated clay knob toggle switch (matches equalizer.html & spatial.html).
 */
@Composable
fun ClayToggleSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentDescription: String? = null
) {
    if (LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS) {
        LiquidSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            enabled = enabled,
            contentDescription = contentDescription
        )
        return
    }
    val haptic = LocalHapticFeedback.current
    val knobOffset by animateDpAsState(
        targetValue = if (checked) 29.dp else 5.dp,
        animationSpec = spring(stiffness = 380f, dampingRatio = 0.72f),
        label = "switchKnobOffset"
    )
    val trackShape = RoundedCornerShape(999.dp)

    Box(
        modifier = modifier
            .size(width = 56.dp, height = 32.dp)
            .semantics {
                if (contentDescription != null) {
                    this.contentDescription = contentDescription
                }
            }
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .clip(trackShape)
            .background(if (checked) Color(0x47EAB884) else Color(0xFF222430))
            .border(
                1.5.dp,
                if (checked) Color(0xFFEAB884) else Color(0x28FFFFFF),
                trackShape
            )
            .clickable(
                enabled = enabled,
                role = Role.Switch,
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(!checked)
            }
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .graphicsLayer { translationX = knobOffset.toPx() }
                .size(22.dp)
                .clip(CircleShape)
                .background(if (checked) Color(0xFFF4D8B8) else Color(0xFF6A697B)),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(10.dp)) {
                val ink = if (checked) Color(0xFF1A130D) else Color(0xFF1B1C26)
                val sw = 1.8.dp.toPx()
                if (checked) {
                    drawLine(ink, Offset(size.width * 0.08f, size.height * 0.55f), Offset(size.width * 0.38f, size.height * 0.85f), sw, androidx.compose.ui.graphics.StrokeCap.Round)
                    drawLine(ink, Offset(size.width * 0.38f, size.height * 0.85f), Offset(size.width * 0.92f, size.height * 0.15f), sw, androidx.compose.ui.graphics.StrokeCap.Round)
                } else {
                    drawLine(ink, Offset(size.width * 0.12f, size.height * 0.12f), Offset(size.width * 0.88f, size.height * 0.88f), sw, androidx.compose.ui.graphics.StrokeCap.Round)
                    drawLine(ink, Offset(size.width * 0.88f, size.height * 0.12f), Offset(size.width * 0.12f, size.height * 0.88f), sw, androidx.compose.ui.graphics.StrokeCap.Round)
                }
            }
        }
    }
}

/**
 * Horizontal glass-groove slider with glowing neon fill and inflated clay thumb.
 */
@Composable
fun ClaySlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
    trackHeight: Dp = 8.dp,
    thumbSize: Dp = 20.dp,
    accentColor: Color = LocalArtworkPalette.current.accent,
    snapZeroThreshold: Float = 0f
) {
    if (LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS) {
        LiquidCapsuleSlider(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            valueRange = valueRange,
            enabled = enabled,
            onValueChangeFinished = onValueChangeFinished,
            accentColor = accentColor,
            snapZeroThreshold = snapZeroThreshold
        )
        return
    }
    val haptic = LocalHapticFeedback.current
    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    var isDragging by remember { mutableStateOf(false) }

    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestOnFinished by rememberUpdatedState(onValueChangeFinished)
    val latestEnabled by rememberUpdatedState(enabled)
    val latestRange by rememberUpdatedState(valueRange)
    val latestValue by rememberUpdatedState(value)

    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging) 1.18f else 1f,
        animationSpec = spring(stiffness = 400f, dampingRatio = 0.7f),
        label = "sliderThumbScale"
    )

    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-5f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp)
            .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!latestEnabled) return@awaitEachGesture
                    down.consume()
                    isDragging = true
                    var lastVal = latestValue

                    fun emitForX(xPx: Float) {
                        val thumbRadius = thumbSize.toPx() / 2f
                        val usable = (trackWidthPx - thumbRadius * 2f).coerceAtLeast(1f)
                        val pct = ((xPx - thumbRadius) / usable).coerceIn(0f, 1f)
                        val r = latestRange
                        var nextVal = r.start + pct * (r.endInclusive - r.start)
                        if (snapZeroThreshold > 0f && abs(nextVal) < snapZeroThreshold) {
                            nextVal = 0f
                        }
                        if (snapZeroThreshold > 0f && ((lastVal < 0f && nextVal >= 0f) || (lastVal > 0f && nextVal <= 0f))) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        lastVal = nextVal
                        latestOnChange(nextVal)
                    }

                    emitForX(down.position.x)
                    drag(down.id) { change ->
                        change.consume()
                        emitForX(change.position.x)
                    }
                    isDragging = false
                    latestOnFinished?.invoke()
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = if (enabled) 1f else 0.42f }
        ) {
            val thumbR = (thumbSize.toPx() / 2f)
            val usableW = (size.width - thumbR * 2f).coerceAtLeast(1f)
            val railH = trackHeight.toPx()
            val railY = (size.height - railH) / 2f
            val corner = CornerRadius(railH / 2f, railH / 2f)

            // Dark rail
            drawRoundRect(
                color = Color(0xFF252634),
                topLeft = Offset(thumbR, railY),
                size = Size(usableW, railH),
                cornerRadius = corner
            )

            val knobCx = thumbR + usableW * fraction
            val knobCy = size.height / 2f
            val detentFraction = if (valueRange.start < 0f && valueRange.endInclusive > 0f) {
                (0f - valueRange.start) / span
            } else null

            // Warm ivory-amber active fill (from the detent for bipolar controls)
            val fillStartX = thumbR + usableW * (detentFraction ?: 0f)
            val fillLeft = minOf(fillStartX, knobCx)
            val fillW = kotlin.math.abs(knobCx - fillStartX)
            if (fillW > 0.5f) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color(0xFFC78C59), Color(0xFFF3D5B3)),
                        startX = fillLeft,
                        endX = fillLeft + fillW
                    ),
                    topLeft = Offset(fillLeft, railY),
                    size = Size(fillW, railH),
                    cornerRadius = corner
                )
            }

            // Center detent mark
            if (detentFraction != null) {
                val dx = thumbR + usableW * detentFraction
                drawRoundRect(
                    color = Color(0x8CF3D5B3),
                    topLeft = Offset(dx - 1.dp.toPx(), size.height / 2f - 7.dp.toPx()),
                    size = Size(2.dp.toPx(), 14.dp.toPx()),
                    cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
                )
            }

            // Matte ivory pill thumb with a dark cutout border
            val pillW = 16.dp.toPx() * (if (isDragging) 1.08f else 1f)
            val pillH = 26.dp.toPx() * (if (isDragging) 1.08f else 1f)
            drawRoundRect(
                color = Color(0xFF14151D),
                topLeft = Offset(knobCx - pillW / 2f - 2.dp.toPx(), knobCy - pillH / 2f - 2.dp.toPx()),
                size = Size(pillW + 4.dp.toPx(), pillH + 4.dp.toPx()),
                cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
            )
            drawRoundRect(
                color = Color(0xFFF6E2C8),
                topLeft = Offset(knobCx - pillW / 2f, knobCy - pillH / 2f),
                size = Size(pillW, pillH),
                cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF090A0F)
@Composable
private fun ClayInputsPreview() {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(16.dp)
    ) {
        ClayToggleSwitch(checked = true, onCheckedChange = {})
        ClayToggleSwitch(checked = false, onCheckedChange = {})
        ClaySlider(value = 0.6f, onValueChange = {})
        ClaySlider(value = 0.25f, onValueChange = {}, valueRange = -1f..1f)
    }
}
