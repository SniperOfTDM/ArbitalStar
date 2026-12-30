// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.wheel.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.sniperoftdm.arbitalstar.ui.common.AppIcons
import com.sniperoftdm.arbitalstar.ui.common.directionalGlassRim
import com.sniperoftdm.arbitalstar.ui.navigation.ArbitalRoutes
import com.sniperoftdm.arbitalstar.ui.theme.IosGlassTokens
import com.sniperoftdm.arbitalstar.ui.wheel.WHEEL_ITEMS
import com.sniperoftdm.arbitalstar.ui.wheel.WheelMenuItem
import com.sniperoftdm.arbitalstar.ui.wheel.WheelPhysics

@Composable
internal fun FocusParkingSlot(
    isFastScrolling: Boolean,
    dockPulse: Float,
    accent: Color,
    isLiquidGlass: Boolean = false,
    backdrop: Backdrop? = null
) {
    val slotShape = RoundedCornerShape(if (isLiquidGlass) 36.dp else 34.dp)
    val slotScale = 1f + dockPulse * 0.045f

    if (isLiquidGlass && backdrop != null) {
        Box(
            modifier = Modifier
                .size(WheelPhysics.SLOT_SIZE_DP + 6.dp)
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { slotShape },
                    effects = {
                        vibrancy()
                        blur(6.dp.toPx())
                        lens(16.dp.toPx(), 32.dp.toPx())
                    },
                    highlight = { Highlight.Default },
                    layerBlock = {
                        scaleX = slotScale
                        scaleY = slotScale
                    },
                    onDrawSurface = {
                        drawRect(
                            if (dockPulse > 0.01f) accent.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.08f)
                        )
                    }
                )
        )
        return
    }
    val borderAlpha = when {
        dockPulse > 0.01f -> 0.36f + dockPulse * 0.58f
        isFastScrolling -> 0.16f
        else -> 0.38f
    }

    Box(
        modifier = Modifier
            .size(WheelPhysics.SLOT_SIZE_DP + 14.dp)
            .graphicsLayer {
                scaleX = slotScale
                scaleY = slotScale
            }
            .padding(7.dp)
            .clip(slotShape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.10f),
                        Color(0xF2262B3E),
                        Color(0xF21E2232)
                    )
                )
            )
            .border(
                width = 1.5.dp,
                color = if (isFastScrolling && dockPulse <= 0.01f) {
                    Color(0x29FFFFFF)
                } else {
                    accent.copy(alpha = borderAlpha)
                },
                shape = slotShape
            )
    )
}

@Composable
internal fun WheelClayItem(
    item: WheelMenuItem,
    isFocused: Boolean,
    accent: Color,
    isLiquidGlass: Boolean = false,
    backdrop: Backdrop? = null,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(if (isLiquidGlass) 28.dp else 26.dp)
    val iconColor = if (isFocused) {
        if (isLiquidGlass) Color.White else accent
    } else {
        if (isLiquidGlass) IosGlassTokens.TextSubtitle else Color(0xD6EBF2FF)
    }
    val textColor = if (isFocused) Color.White else if (isLiquidGlass) IosGlassTokens.TextSecondary else Color(0xD9EEF4FF)

    if (isLiquidGlass) {
        val tileRim = if (isFocused) {
            directionalGlassRim(
                topLeft = accent.copy(alpha = 0.78f),
                mid = Color(0x20FFFFFF),
                bottomRight = accent.copy(alpha = 0.36f)
            )
        } else {
            directionalGlassRim(
                topLeft = Color(0x38FFFFFF),
                mid = Color(0x0FFFFFFF),
                bottomRight = Color(0x20FFFFFF)
            )
        }
        val boxSurfaceMod = if (backdrop != null) {
            Modifier
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { shape },
                    effects = {
                        vibrancy()
                        blur(if (isFocused) 4.dp.toPx() else 8.dp.toPx())
                        lens(
                            if (isFocused) 12.dp.toPx() else 8.dp.toPx(),
                            if (isFocused) 24.dp.toPx() else 16.dp.toPx()
                        )
                    },
                    highlight = { Highlight.Default },
                    onDrawSurface = {
                        drawRect(if (isFocused) accent.copy(alpha = 0.24f) else Color(0x9E14161F))
                    }
                )
                .border(width = if (isFocused) 1.25.dp else 1.dp, brush = tileRim, shape = shape)
        } else {
            Modifier
                .clip(shape)
                .background(if (isFocused) IosGlassTokens.Selected else Color(0xCC14161F))
                .border(width = 1.dp, brush = tileRim, shape = shape)
        }
        Box(
            modifier = modifier
                .size(WheelPhysics.ITEM_SIZE_DP)
                .then(boxSurfaceMod),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                when (item.route) {
                    ArbitalRoutes.PLAYER -> AppIcons.PlaySolid(color = iconColor, size = 26.dp)
                    ArbitalRoutes.LIBRARY -> AppIcons.LibraryStacks(color = iconColor, size = 26.dp)
                    ArbitalRoutes.EQUALIZER -> AppIcons.EqualizerSliders(color = iconColor, size = 26.dp)
                    ArbitalRoutes.SPATIAL -> AppIcons.SpatialOrbits(color = iconColor, size = 27.dp)
                    else -> AppIcons.SettingsGear(color = iconColor, size = 25.dp)
                }
                Text(
                    text = item.name,
                    color = textColor,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        return
    }

    Box(
        modifier = modifier
            .size(WheelPhysics.ITEM_SIZE_DP)
            .clip(shape)
            .background(if (isFocused) Color(0xF2262B3E) else Color(0xE01A1C28))
            .border(
                width = if (isFocused) 1.5.dp else 1.dp,
                brush = if (isFocused) {
                    Brush.verticalGradient(listOf(accent, accent.copy(alpha = 0.7f)))
                } else {
                    // crisp top specular rim fading to a quiet side rim
                    Brush.verticalGradient(listOf(Color(0x2EFFFFFF), Color(0x14FFFFFF)))
                },
                shape = shape
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            when (item.route) {
                ArbitalRoutes.PLAYER -> AppIcons.PlaySolid(color = iconColor, size = 26.dp)
                ArbitalRoutes.LIBRARY -> AppIcons.LibraryStacks(color = iconColor, size = 26.dp)
                ArbitalRoutes.EQUALIZER -> AppIcons.EqualizerSliders(color = iconColor, size = 26.dp)
                ArbitalRoutes.SPATIAL -> AppIcons.SpatialOrbits(color = iconColor, size = 27.dp)
                else -> AppIcons.SettingsGear(color = iconColor, size = 25.dp)
            }
            Text(
                text = item.name,
                color = textColor,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Frosted curved half-circle glass rail sweeping along the right side of the Wheel screen
 * (matching Mockup 1's concentric arc track).
 */
@Composable
internal fun WheelArcRailCanvas(
    accent: Color,
    arcRadiusPx: Float,
    isLiquidGlass: Boolean = false,
    glowStrength: Float = 0.9f,
    centerYOffsetPx: Float = 0f,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)) {
        val cy = size.height * 0.5f + centerYOffsetPx
        val wheelCenterX = size.width - 98.dp.toPx()
        val arcRadius = arcRadiusPx
        val circleCenterX = wheelCenterX + arcRadius
        val railThickness = 118.dp.toPx()

        if (isLiquidGlass) {
            // Subtle OLED chrome rim + soft glow along the arc for the Liquid Glass lens to refract
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.80f to Color.Transparent,
                        0.90f to accent.copy(alpha = 0.14f),
                        0.95f to Color(0x18FFFFFF),
                        1.0f to Color.Transparent
                    ),
                    center = Offset(circleCenterX, cy),
                    radius = arcRadius + railThickness * 0.52f
                ),
                radius = arcRadius + railThickness * 0.52f,
                center = Offset(circleCenterX, cy)
            )
            drawCircle(
                color = IosGlassTokens.Separator.copy(alpha = 0.72f),
                radius = arcRadius + railThickness * 0.46f,
                center = Offset(circleCenterX, cy),
                style = Stroke(width = 1.dp.toPx())
            )
            drawCircle(
                color = IosGlassTokens.Separator.copy(alpha = 0.48f),
                radius = arcRadius - railThickness * 0.46f,
                center = Offset(circleCenterX, cy),
                style = Stroke(width = 1.dp.toPx())
            )
            return@Canvas
        }

        val focalCenter = Offset(wheelCenterX, cy)

        // Soft tinted translucent curved track band framing the half-circle path
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.76f to Color.Transparent,
                    0.86f to accent.copy(alpha = 0.07f),
                    0.93f to Color(0x16FFFFFF),
                    1.0f to Color.Transparent
                ),
                center = Offset(circleCenterX, cy),
                radius = arcRadius + railThickness * 0.52f
            ),
            radius = arcRadius + railThickness * 0.52f,
            center = Offset(circleCenterX, cy)
        )

        // Outer & inner crisp glass track borders keeping every card strictly inside the arc
        drawCircle(
            color = accent.copy(alpha = 0.25f),
            radius = arcRadius + railThickness * 0.46f,
            center = Offset(circleCenterX, cy),
            style = Stroke(width = 1.25.dp.toPx())
        )
        drawCircle(
            color = Color(0x24FFFFFF),
            radius = arcRadius - railThickness * 0.46f,
            center = Offset(circleCenterX, cy),
            style = Stroke(width = 1.15.dp.toPx())
        )

        // Let the orbital guide lines dissolve as they enter the focal slot
        val fadeRadius = 118.dp.toPx()
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to Color.Black,
                    0.55f to Color.Black,
                    1.0f to Color.Transparent
                ),
                center = focalCenter,
                radius = fadeRadius
            ),
            radius = fadeRadius,
            center = focalCenter,
            blendMode = BlendMode.DstOut
        )

        // Feathered ambient glow, drawn on the parent layer so nothing can clip it
        val glowRadius = 140.dp.toPx()
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to accent.copy(alpha = 0.34f * glowStrength),
                    0.45f to accent.copy(alpha = 0.12f * glowStrength),
                    0.72f to Color.Transparent
                ),
                center = focalCenter,
                radius = glowRadius
            ),
            radius = glowRadius,
            center = focalCenter
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF090A0F)
@Composable
private fun WheelVisualsPreview() {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(16.dp)) {
        FocusParkingSlot(isFastScrolling = false, dockPulse = 0f, accent = Color(0xFFEAB884))
        WheelClayItem(item = WHEEL_ITEMS.first(), isFocused = true, accent = Color(0xFFEAB884))
    }
}
