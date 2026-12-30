// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sniperoftdm.arbitalstar.app.UiThemeStyle
import com.sniperoftdm.arbitalstar.ui.theme.IosGlassTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalUiThemeStyle

/**
 * Computes Orion-style segmented stack corners:
 * - Single item: 22dp all around
 * - First item: 22dp top, 6dp bottom
 * - Middle item: 6dp all around
 * - Last item: 6dp top, 22dp bottom
 */
fun segmentedRowShape(
    index: Int,
    count: Int,
    outer: Dp = 22.dp,
    inner: Dp = 6.dp
): RoundedCornerShape {
    val top = if (index == 0) outer else inner
    val bottom = if (index >= count - 1) outer else inner
    return RoundedCornerShape(
        topStart = top,
        topEnd = top,
        bottomStart = bottom,
        bottomEnd = bottom
    )
}

/**
 * Single smoked-glass row belonging to a segmented stack (22dp / 6dp / 3dp rhythm).
 */
@Composable
fun SegmentedStackRow(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    accent: Color = Color(0xFFEAB884),
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 13.dp),
    content: @Composable BoxScope.() -> Unit
) {
    val isLiquid = LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS
    val shape = segmentedRowShape(index, count)
    val baseFill = if (isLiquid) Color(0xD815161D) else Color(0xE2161822)
    val rimBrush = if (highlighted) {
        directionalGlassRim(
            topLeft = accent.copy(alpha = 0.65f),
            mid = accent.copy(alpha = 0.22f),
            bottomRight = accent.copy(alpha = 0.38f)
        )
    } else {
        directionalGlassRim(
            topLeft = Color(0x32FFFFFF),
            mid = Color(0x0DFFFFFF),
            bottomRight = Color(0x1CFFFFFF)
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(baseFill)
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to Color(0x10FFFFFF),
                        0.32f to Color.Transparent
                    )
                )
            )
            .background(if (highlighted) accent.copy(alpha = 0.10f) else Color.Transparent)
            .border(1.dp, rimBrush, shape)
            .padding(contentPadding),
        content = content
    )
}

/**
 * Vertical container that renders child sections with a crisp 3dp dark gap between segmented rows.
 */
@Composable
fun SegmentedStackColumn(
    items: List<@Composable BoxScope.() -> Unit>,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        items.forEachIndexed { idx, rowContent ->
            SegmentedStackRow(
                index = idx,
                count = items.size,
                contentPadding = contentPadding,
                content = rowContent
            )
        }
    }
}
