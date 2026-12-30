// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.spatial.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.ui.common.AppIcons
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.ClaySlider
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.common.edgeFadedHorizontalScroll
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.adaptiveOnAccentColor
import com.sniperoftdm.arbitalstar.ui.viewmodel.SpatialChoreography
import com.sniperoftdm.arbitalstar.ui.viewmodel.SpatialViewModel

private val CHOREOGRAPHY_MODES = listOf(
    SpatialChoreography.ORBIT,
    SpatialChoreography.DOME_FLYOVER,
    SpatialChoreography.HELIX,
    SpatialChoreography.FIGURE_8,
    SpatialChoreography.RANDOM_3D,
    SpatialChoreography.GYRO_LOCK
)

@Composable
internal fun SpatialFlightPathCard(
    hrtfVisualActive: Boolean,
    controlsAlpha: Float,
    activeChoreography: SpatialChoreography,
    gyroStatusMessage: String?,
    orbitSpeed: Float,
    accent: Color,
    onRecenterGyro: () -> Unit,
    onSelectChoreography: (SpatialChoreography) -> Unit,
    onSetOrbitSpeed: (Float) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = controlsAlpha },
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 13.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = "3D Flight Path",
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (!hrtfVisualActive) {
                        val hintShape = RoundedCornerShape(999.dp)
                        Text(
                            text = "Enable HRTF to activate",
                            color = Color(0xFFF2CFA7),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .padding(vertical = 2.dp)
                                .clip(hintShape)
                                .background(Color(0x24EAB884))
                                .border(1.dp, Color(0x57EAB884), hintShape)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = when {
                            gyroStatusMessage != null -> gyroStatusMessage
                            activeChoreography == SpatialChoreography.GYRO_LOCK -> "Rotate phone · Sound stays locked in room"
                            activeChoreography == SpatialChoreography.MANUAL -> "Drag orb or pick a live 3D choreography"
                            else -> "${activeChoreography.label} choreography active"
                        },
                        color = if (gyroStatusMessage != null) GlassClayTokens.Danger else GlassClayTokens.TextMuted,
                        fontSize = 11.sp
                    )
                }

                if (activeChoreography == SpatialChoreography.GYRO_LOCK) {
                    ClayButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onRecenterGyro()
                        },
                        isHighlighted = true,
                        cornerRadius = 999.dp,
                        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp)
                    ) {
                        AppIcons.ResetArrow(color = accent, size = 12.dp)
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Recenter",
                            color = accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .edgeFadedHorizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CHOREOGRAPHY_MODES.forEach { mode ->
                    val isSelected = activeChoreography == mode
                    ClayButton(
                        onClick = {
                            if (!hrtfVisualActive) return@ClayButton
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectChoreography(mode)
                        },
                        enabled = true,
                        isAccent = isSelected && hrtfVisualActive,
                        cornerRadius = if (isSelected && hrtfVisualActive) 13.dp else 999.dp,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = mode.label,
                            color = if (isSelected && hrtfVisualActive) adaptiveOnAccentColor(accent) else GlassClayTokens.TextSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            val speedActive = hrtfVisualActive &&
                activeChoreography != SpatialChoreography.MANUAL &&
                activeChoreography != SpatialChoreography.GYRO_LOCK
            Column(
                modifier = Modifier.graphicsLayer { alpha = if (speedActive || !hrtfVisualActive) 1f else 0.6f }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Motion Speed",
                        color = GlassClayTokens.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "%.2fx".format(orbitSpeed),
                        color = GlassClayTokens.TextSecondary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                ClaySlider(
                    value = orbitSpeed,
                    onValueChange = { if (hrtfVisualActive) onSetOrbitSpeed(it) },
                    valueRange = SpatialViewModel.MIN_SPEED..SpatialViewModel.MAX_SPEED,
                    enabled = true,
                    accentColor = accent
                )
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF090A0F)
@Composable
private fun SpatialFlightPathCardPreview() {
    Box(modifier = Modifier.padding(16.dp)) {
        SpatialFlightPathCard(
            hrtfVisualActive = true,
            controlsAlpha = 1f,
            activeChoreography = SpatialChoreography.ORBIT,
            gyroStatusMessage = null,
            orbitSpeed = 1f,
            accent = Color(0xFFEAB884),
            onRecenterGyro = {},
            onSelectChoreography = {},
            onSetOrbitSpeed = {}
        )
    }
}
