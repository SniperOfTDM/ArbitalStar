// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.common

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Horizontal scrolling chip strip whose edges fade out instead of being cut mid-letter.
 * The trailing padding lets the last chip scroll fully clear of the fade.
 */
fun Modifier.edgeFadedHorizontalScroll(
    state: ScrollState,
    fade: Dp = 28.dp,
    startPadding: Dp = 0.dp,
    endPadding: Dp = 24.dp
): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val fadePx = fade.toPx().coerceAtMost(size.width / 2f)
        val canScrollBack = state.value > 0
        val canScrollForward = state.value < state.maxValue
        val startAlpha = if (canScrollBack) 0f else 1f
        val endAlpha = if (canScrollForward) 0f else 1f
        drawRect(
            brush = Brush.horizontalGradient(
                colorStops = arrayOf(
                    0f to Color.Black.copy(alpha = startAlpha),
                    (fadePx / size.width) to Color.Black,
                    (1f - fadePx / size.width) to Color.Black,
                    1f to Color.Black.copy(alpha = endAlpha)
                ),
                startX = 0f,
                endX = size.width
            ),
            topLeft = Offset.Zero,
            size = size,
            blendMode = BlendMode.DstIn
        )
    }
    .horizontalScroll(state)
    .padding(PaddingValues(start = startPadding, end = endPadding))
