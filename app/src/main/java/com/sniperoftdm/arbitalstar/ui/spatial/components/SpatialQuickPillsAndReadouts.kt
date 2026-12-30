// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.spatial.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.app.SpatialRoomMode
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.common.edgeFadedHorizontalScroll
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import kotlin.math.roundToInt

@Immutable
internal data class SpatialQuickPillsState(
    val isComparingStereo: Boolean,
    val wideStereoSpatial: Boolean,
    val spatialRoomMode: SpatialRoomMode,
    val bassAnchorEnabled: Boolean,
    val enhancedElevation: Boolean,
    val audioGlazeEnabled: Boolean
)

@Composable
internal fun SpatialQuickPillsRow(
    state: SpatialQuickPillsState,
    accent: Color,
    onSetCompareStereoHeld: (Boolean) -> Unit,
    onToggleWideStereo: () -> Unit,
    onCycleRoomMode: () -> Unit,
    onToggleBassAnchor: () -> Unit,
    onToggleEnhancedElevation: () -> Unit,
    onToggleAudioGlaze: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val pillShape = RoundedCornerShape(999.dp)
    Row(
        modifier = Modifier.edgeFadedHorizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .clip(pillShape)
                .background(
                    if (state.isComparingStereo) Color(0xCC2C1A2A) else Color(0x14FFFFFF)
                )
                .border(
                    width = 1.dp,
                    color = if (state.isComparingStereo) GlassClayTokens.Danger.copy(alpha = 0.65f) else accent.copy(alpha = 0.35f),
                    shape = pillShape
                )
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSetCompareStereoHeld(true)
                        try {
                            waitForUpOrCancellation()
                        } finally {
                            onSetCompareStereoHeld(false)
                        }
                    }
                }
                .padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (state.isComparingStereo) GlassClayTokens.Danger else accent)
            )
            Text(
                text = if (state.isComparingStereo) "RAW STEREO" else "Stereo A/B",
                color = if (state.isComparingStereo) GlassClayTokens.TextPrimary else GlassClayTokens.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        Row(
            modifier = Modifier
                .clip(pillShape)
                .background(
                    if (state.wideStereoSpatial) accent.copy(alpha = 0.20f) else Color(0x14FFFFFF)
                )
                .border(
                    width = 1.dp,
                    color = if (state.wideStereoSpatial) accent.copy(alpha = 0.60f) else Color(0x28FFFFFF),
                    shape = pillShape
                )
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleWideStereo()
                }
                .padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (state.wideStereoSpatial) "Wide 3D" else "Point 8D",
                color = if (state.wideStereoSpatial) accent else GlassClayTokens.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Row(
            modifier = Modifier
                .clip(pillShape)
                .background(
                    if (state.spatialRoomMode.nativeIndex > 0) accent.copy(alpha = 0.20f) else Color(0x14FFFFFF)
                )
                .border(
                    width = 1.dp,
                    color = if (state.spatialRoomMode.nativeIndex > 0) accent.copy(alpha = 0.60f) else Color(0x28FFFFFF),
                    shape = pillShape
                )
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCycleRoomMode()
                }
                .padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Room: ${state.spatialRoomMode.label}",
                color = if (state.spatialRoomMode.nativeIndex > 0) accent else GlassClayTokens.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Row(
            modifier = Modifier
                .clip(pillShape)
                .background(
                    if (state.bassAnchorEnabled) accent.copy(alpha = 0.20f) else Color(0x14FFFFFF)
                )
                .border(
                    width = 1.dp,
                    color = if (state.bassAnchorEnabled) accent.copy(alpha = 0.60f) else Color(0x28FFFFFF),
                    shape = pillShape
                )
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleBassAnchor()
                }
                .padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (state.bassAnchorEnabled) "Bass Anchor ON" else "Bass Anchor",
                color = if (state.bassAnchorEnabled) accent else GlassClayTokens.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Row(
            modifier = Modifier
                .clip(pillShape)
                .background(
                    if (state.enhancedElevation) accent.copy(alpha = 0.20f) else Color(0x14FFFFFF)
                )
                .border(
                    width = 1.dp,
                    color = if (state.enhancedElevation) accent.copy(alpha = 0.60f) else Color(0x28FFFFFF),
                    shape = pillShape
                )
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleEnhancedElevation()
                }
                .padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (state.enhancedElevation) "Depth: 3D+" else "Depth: Natural",
                color = if (state.enhancedElevation) accent else GlassClayTokens.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Row(
            modifier = Modifier
                .clip(pillShape)
                .background(
                    if (state.audioGlazeEnabled) accent.copy(alpha = 0.20f) else Color(0x14FFFFFF)
                )
                .border(
                    width = 1.dp,
                    color = if (state.audioGlazeEnabled) accent.copy(alpha = 0.60f) else Color(0x28FFFFFF),
                    shape = pillShape
                )
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleAudioGlaze()
                }
                .padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (state.audioGlazeEnabled) accent else GlassClayTokens.TextMuted)
            )
            Text(
                text = if (state.audioGlazeEnabled) "Glaze ON" else "Glaze OFF",
                color = if (state.audioGlazeEnabled) accent else GlassClayTokens.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
internal fun SpatialReadoutsRow(
    displayAzimuth: Float,
    displayDistanceM: Float,
    displayElevationDeg: Float,
    controlsAlpha: Float,
    accent: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = controlsAlpha },
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ReadoutCard(
            label = "AZIMUTH",
            value = "${displayAzimuth.roundToInt() % 360}",
            unit = "°",
            accent = accent,
            modifier = Modifier.weight(1f)
        )
        ReadoutCard(
            label = "DISTANCE",
            value = "%.1f".format(displayDistanceM),
            unit = "m",
            accent = accent,
            modifier = Modifier.weight(1f)
        )
        val roundedEl = displayElevationDeg.roundToInt()
        ReadoutCard(
            label = "ELEVATION",
            value = "${if (roundedEl > 0) "+" else ""}$roundedEl",
            unit = "°",
            accent = accent,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
internal fun ReadoutCard(
    label: String,
    value: String,
    unit: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier,
        cornerRadius = 16.dp,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = label,
                color = GlassClayTokens.TextMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp
            )
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = value,
                    color = GlassClayTokens.TextPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(1.dp))
                Text(
                    text = unit,
                    color = accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF090A0F)
@Composable
private fun SpatialReadoutsPreview() {
    Box(modifier = Modifier.padding(16.dp)) {
        SpatialReadoutsRow(
            displayAzimuth = 45f,
            displayDistanceM = 1.4f,
            displayElevationDeg = 12f,
            controlsAlpha = 1f,
            accent = Color(0xFFEAB884)
        )
    }
}
