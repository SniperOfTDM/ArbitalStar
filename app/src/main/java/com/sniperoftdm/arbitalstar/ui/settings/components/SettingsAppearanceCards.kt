// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.settings.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.app.LiquidGlassAccentMode
import com.sniperoftdm.arbitalstar.app.LiquidGlassNavStyle
import com.sniperoftdm.arbitalstar.app.ProgressBarStyle
import com.sniperoftdm.arbitalstar.app.UiThemeStyle
import com.sniperoftdm.arbitalstar.ui.common.ClayToggleSwitch
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.common.IosSegmentedPill
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.IosGlassTokens
import kotlin.math.PI
import kotlin.math.sin

private val ADAPTIVE_WAVEFORM_PATTERN = floatArrayOf(
    0.3f, 0.55f, 0.4f, 0.85f, 0.95f, 0.5f, 0.35f, 0.7f, 1.0f,
    0.75f, 0.45f, 0.6f, 0.9f, 0.65f, 0.4f, 0.75f, 0.5f, 0.3f
)

@Immutable
internal data class AppearanceSettingsState(
    val uiThemeStyle: UiThemeStyle,
    val liquidGlassAccentMode: LiquidGlassAccentMode,
    val liquidGlassNavStyle: LiquidGlassNavStyle,
    val liquidGlassIslandPill: Boolean,
    val reducedGlassEffects: Boolean
)

@Composable
internal fun UiStyleAppearanceCard(
    state: AppearanceSettingsState,
    onSelectThemeStyle: (UiThemeStyle) -> Unit,
    onSelectAccentMode: (LiquidGlassAccentMode) -> Unit,
    onSelectNavStyle: (LiquidGlassNavStyle) -> Unit,
    onToggleIslandPill: (Boolean) -> Unit,
    onToggleReducedGlass: (Boolean) -> Unit
) {
    val isLiquidGlass = state.uiThemeStyle == UiThemeStyle.LIQUID_GLASS
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "UI Style & Appearance",
                    color = GlassClayTokens.TextPrimary,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = state.uiThemeStyle.subtitle,
                    color = GlassClayTokens.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            }

            IosSegmentedPill(
                labels = UiThemeStyle.entries.map { it.label },
                selectedIndex = state.uiThemeStyle.ordinal,
                onSelect = { idx -> onSelectThemeStyle(UiThemeStyle.entries[idx]) }
            )

            AnimatedVisibility(
                visible = isLiquidGlass,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(IosGlassTokens.Separator.copy(alpha = 0.65f))
                    )

                    // Accent Style (iOS Semantic vs Album-Art Tinted)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "ACCENT PALETTE",
                            color = IosGlassTokens.TextSecondary,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.8.sp
                        )
                        IosSegmentedPill(
                            labels = LiquidGlassAccentMode.entries.map { it.label },
                            selectedIndex = state.liquidGlassAccentMode.ordinal,
                            onSelect = { idx ->
                                onSelectAccentMode(LiquidGlassAccentMode.entries[idx])
                            },
                            height = 38.dp
                        )
                    }

                    // Navigation Mode (Liquid Glass Rotary Wheel vs Floating iOS 26 Bottom Pill Bar)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "NAVIGATION STYLE",
                            color = IosGlassTokens.TextSecondary,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.8.sp
                        )
                        IosSegmentedPill(
                            labels = LiquidGlassNavStyle.entries.map { it.label },
                            selectedIndex = state.liquidGlassNavStyle.ordinal,
                            onSelect = { idx ->
                                onSelectNavStyle(LiquidGlassNavStyle.entries[idx])
                            },
                            height = 38.dp
                        )
                        Text(
                            text = state.liquidGlassNavStyle.subtitle,
                            color = IosGlassTokens.TextSecondary,
                            fontSize = 11.5.sp
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(IosGlassTokens.Separator.copy(alpha = 0.65f))
                    )

                    // Optional In-App Dynamic Island Pill
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f).padding(end = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Dynamic Island Pill",
                                color = GlassClayTokens.TextPrimary,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Top status pill when toggling 8D, HRTF heads, or headphones.",
                                color = GlassClayTokens.TextSecondary,
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp
                            )
                        }
                        ClayToggleSwitch(
                            checked = state.liquidGlassIslandPill,
                            onCheckedChange = onToggleIslandPill,
                            contentDescription = "Toggle Dynamic Island status pill"
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(IosGlassTokens.Separator.copy(alpha = 0.55f))
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f).padding(end = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Reduced Glass Effects",
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Disables live blur & refraction shaders for smooth 60fps scrolling on low-RAM or older GPUs.",
                        color = GlassClayTokens.TextSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp
                    )
                }
                ClayToggleSwitch(
                    checked = state.reducedGlassEffects,
                    onCheckedChange = onToggleReducedGlass,
                    contentDescription = "Toggle Reduced Glass Effects performance fallback"
                )
            }
        }
    }
}

@Composable
internal fun ProgressBarStyleCard(
    selectedStyle: ProgressBarStyle,
    accent: Color,
    onSelectStyle: (ProgressBarStyle) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Playing Bar Style",
                    color = GlassClayTokens.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Pick your Now Playing scrubber — Adaptive uses persistent per-track acoustic bars.",
                    color = GlassClayTokens.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            }

            val styleRows = ProgressBarStyle.entries.chunked(2)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                styleRows.forEach { rowStyles ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowStyles.forEach { styleOption ->
                            val selected = selectedStyle == styleOption
                            val tileShape = RoundedCornerShape(16.dp)
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(tileShape)
                                    .background(
                                        if (selected) accent.copy(alpha = 0.16f) else Color(0x18FFFFFF)
                                    )
                                    .border(
                                        width = if (selected) 1.3.dp else 1.dp,
                                        color = if (selected) accent.copy(alpha = 0.72f) else Color(0x22FFFFFF),
                                        shape = tileShape
                                    )
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelectStyle(styleOption)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                ProgressBarStylePreview(
                                    style = styleOption,
                                    accent = if (selected) accent else Color(0xFFB4C5DC),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(18.dp)
                                )
                                Text(
                                    text = styleOption.label,
                                    color = if (selected) accent else GlassClayTokens.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                                Text(
                                    text = styleOption.subtitle,
                                    color = GlassClayTokens.TextSecondary,
                                    fontSize = 11.sp,
                                    lineHeight = 14.sp,
                                    maxLines = 2
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgressBarStylePreview(
    style: ProgressBarStyle,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val midY = size.height * 0.5f
        val splitX = size.width * 0.58f
        val muted = Color(0x40AEC0D8)

        when (style) {
            ProgressBarStyle.CLASSIC -> {
                val h = 4.dp.toPx()
                val r = CornerRadius(h * 0.5f, h * 0.5f)
                drawRoundRect(muted, Offset(0f, midY - h * 0.5f), Size(size.width, h), r)
                drawRoundRect(accent, Offset(0f, midY - h * 0.5f), Size(splitX, h), r)
                drawCircle(Color.White, 4.dp.toPx(), Offset(splitX, midY))
            }

            ProgressBarStyle.LIQUID_WAVE -> {
                val strokeW = 2.dp.toPx()
                drawLine(muted, Offset(splitX, midY), Offset(size.width, midY), strokeW, StrokeCap.Round)
                val path = Path()
                val steps = 28
                val amp = 4.2.dp.toPx()
                for (i in 0..steps) {
                    val f = i.toFloat() / steps
                    val x = splitX * f
                    val y = midY + sin(f * 3.5f * 2f * PI.toFloat()) * amp * sin(f * PI.toFloat())
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, accent, style = Stroke(strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawCircle(Color.White, 3.6.dp.toPx(), Offset(splitX, midY))
            }

            ProgressBarStyle.STUDIO_METER -> {
                val count = 14
                val step = size.width / count
                val w = step * 0.56f
                val h = 9.dp.toPx()
                for (i in 0 until count) {
                    val cx = (i + 0.5f) * step
                    drawRoundRect(
                        color = if (cx <= splitX) accent else muted,
                        topLeft = Offset(cx - w * 0.5f, midY - h * 0.5f),
                        size = Size(w, h),
                        cornerRadius = CornerRadius(w * 0.45f, w * 0.45f)
                    )
                }
            }

            ProgressBarStyle.ADAPTIVE_WAVEFORM -> {
                val step = size.width / ADAPTIVE_WAVEFORM_PATTERN.size
                val w = step * 0.55f
                val maxH = size.height * 0.48f
                ADAPTIVE_WAVEFORM_PATTERN.forEachIndexed { idx, p ->
                    val cx = (idx + 0.5f) * step
                    val hh = maxH * p
                    drawRoundRect(
                        color = if (cx <= splitX) accent else muted,
                        topLeft = Offset(cx - w * 0.5f, midY - hh),
                        size = Size(w, hh * 2f),
                        cornerRadius = CornerRadius(w * 0.5f, w * 0.5f)
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF090A0F)
@Composable
private fun ProgressBarStyleCardPreview() {
    Box(modifier = Modifier.padding(16.dp)) {
        ProgressBarStyleCard(
            selectedStyle = ProgressBarStyle.ADAPTIVE_WAVEFORM,
            accent = Color(0xFFEAB884),
            onSelectStyle = {}
        )
    }
}
