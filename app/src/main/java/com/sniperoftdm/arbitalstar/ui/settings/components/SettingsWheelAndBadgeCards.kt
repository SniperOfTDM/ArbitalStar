// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.settings.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.app.AppSettings
import com.sniperoftdm.arbitalstar.ui.common.AppIcons
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.ClayToggleSwitch
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.navigation.ArbitalRoutes
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens

private data class WheelRouteColorOption(
    val route: String,
    val label: String
)

private val WHEEL_COLOR_TARGETS = listOf(
    WheelRouteColorOption(ArbitalRoutes.PLAYER, "Player"),
    WheelRouteColorOption(ArbitalRoutes.LIBRARY, "Library"),
    WheelRouteColorOption(ArbitalRoutes.EQUALIZER, "Equalizer"),
    WheelRouteColorOption(ArbitalRoutes.SPATIAL, "8D Audio"),
    WheelRouteColorOption(ArbitalRoutes.SETTINGS, "Settings")
)

@Composable
internal fun AudioQualityBadgeCard(
    showAudioQualityBadge: Boolean,
    onToggleShowBadge: (Boolean) -> Unit
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFF3B5C))
                    )
                    Text(
                        text = "Red Audio Quality Badge",
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = "Show live format, bit depth & sample rate (e.g. FLAC · 24-bit/48kHz) on the Player top bar.",
                    color = GlassClayTokens.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
            }

            ClayToggleSwitch(
                checked = showAudioQualityBadge,
                onCheckedChange = onToggleShowBadge,
                contentDescription = "Toggle Red Audio quality badge"
            )
        }
    }
}

@Composable
internal fun WheelColorsCard(
    settings: AppSettings,
    onSetRandomizeWheelColors: (Boolean) -> Unit,
    onShuffleWheelPalette: () -> Unit,
    onResetWheelColors: () -> Unit,
    onSelectRouteColor: (route: String, argb: Long) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Randomize Wheel Colors",
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Pick a fresh accent tint automatically each time a screen docks on the Wheel.",
                        color = GlassClayTokens.TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }

                ClayToggleSwitch(
                    checked = settings.randomizeWheelColors,
                    onCheckedChange = onSetRandomizeWheelColors,
                    contentDescription = "Randomize wheel screen colors"
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ClayButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onShuffleWheelPalette()
                    },
                    isAccent = true,
                    cornerRadius = 999.dp,
                    contentPadding = PaddingValues(vertical = 10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "Shuffle Colors",
                        color = GlassClayTokens.TextOnAccent,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                ClayButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onResetWheelColors()
                    },
                    isGhost = true,
                    cornerRadius = 999.dp,
                    contentPadding = PaddingValues(vertical = 10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    AppIcons.ResetArrow(color = Color(0xFFF2CFA7), size = 13.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Reset Defaults",
                        color = Color(0xFFF2CFA7),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color(0x18FFFFFF))
            )

            Text(
                text = "PER-SCREEN WHEEL ACCENTS",
                color = GlassClayTokens.TextMuted,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.9.sp
            )

            WHEEL_COLOR_TARGETS.forEach { target ->
                val selectedColor = settings.colorForRoute(target.route)
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(selectedColor)
                        )
                        Text(
                            text = target.label,
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppSettings.AVAILABLE_SWATCHES.forEach { swatch ->
                            val isChosen = settings.wheelColorsByRoute[target.route] == swatch.argb
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(swatch.color.copy(alpha = if (isChosen) 1f else 0.65f))
                                    .border(
                                        width = if (isChosen) 2.5.dp else 1.dp,
                                        color = if (isChosen) Color.White else Color(0x38FFFFFF),
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelectRouteColor(target.route, swatch.argb)
                                    }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF090A0F)
@Composable
private fun AudioQualityBadgeCardPreview() {
    Box(modifier = Modifier.padding(16.dp)) {
        AudioQualityBadgeCard(showAudioQualityBadge = true, onToggleShowBadge = {})
    }
}
