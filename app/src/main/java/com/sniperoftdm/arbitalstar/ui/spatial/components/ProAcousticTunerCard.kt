// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.spatial.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.app.RoomEnginePreset
import com.sniperoftdm.arbitalstar.app.WallMaterialPreset
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.ClaySlider
import com.sniperoftdm.arbitalstar.ui.common.ClayToggleSwitch
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.common.edgeFadedHorizontalScroll
import com.sniperoftdm.arbitalstar.ui.labels.PlainSwitchTitleWithInfo
import com.sniperoftdm.arbitalstar.ui.labels.PlainSwitchToggleRow
import com.sniperoftdm.arbitalstar.ui.labels.SwitchId
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.viewmodel.SpatialViewModel
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

@Immutable
internal data class ProAcousticTunerValues(
    val distanceM: Float,
    val elevationDeg: Float,
    val stereoSpreadDeg: Float,
    val roomSize: Float,
    val roomDamping: Float,
    val roomPreset: RoomEnginePreset = RoomEnginePreset.SMALL_ROOM,
    val roomRt60Sec: Float = 0.8f,
    val roomSizeMeters: Float = 5.5f,
    val roomMixTimeMs: Float = 30f,
    val wallMaterial: WallMaterialPreset = WallMaterialPreset.WOOD,
    val wallDampingLow: Float = 0.10f,
    val wallDampingMid: Float = 0.15f,
    val wallDampingHigh: Float = 0.20f,
    val roomDryWetRatio: Float = 0.24f,
    val roomAirAbsorption: Float = 0.0f,
    val roomListenerOffsetX: Float = 0.0f,
    val earlyReflectionHrtf: Boolean = false,
    val dopplerEnabled: Boolean = false,
    val minPhaseHrirEnabled: Boolean = false,
    val magnitudeItdInterpEnabled: Boolean = false,
    val nearFieldHrtfEnabled: Boolean = false,
    val pinnaNotchEnabled: Boolean = false,
    val elevationEqEnabled: Boolean = false,
    val frontBackEqEnabled: Boolean = false
)

@Composable
internal fun ProAcousticTunerCard(
    expanded: Boolean,
    isHrtfEnabled: Boolean,
    controlsAlpha: Float,
    values: ProAcousticTunerValues,
    accent: Color,
    onToggleExpanded: () -> Unit,
    onSetDistance: (Float) -> Unit,
    onSetElevation: (Float) -> Unit,
    onSetStereoSpreadDeg: (Float) -> Unit,
    onSetRoomSize: (Float) -> Unit,
    onSetRoomDamping: (Float) -> Unit,
    onSelectRoomPreset: (RoomEnginePreset) -> Unit = {},
    onSelectWallMaterial: (WallMaterialPreset) -> Unit = {},
    onSetRoomRt60: (Float) -> Unit = {},
    onSetRoomSizeMeters: (Float) -> Unit = {},
    onSetRoomMixTimeMs: (Float) -> Unit = {},
    onSetWallDamping3Band: (Float, Float, Float) -> Unit = { _, _, _ -> },
    onSetRoomDryWet: (Float) -> Unit = {},
    onSetRoomAirAbsorption: (Float) -> Unit = {},
    onSetRoomListenerOffsetX: (Float) -> Unit = {},
    onSetEarlyReflectionHrtf: (Boolean) -> Unit = {},
    onSetDopplerEnabled: (Boolean) -> Unit = {},
    onSetMinPhaseHrir: (Boolean) -> Unit = {},
    onSetMagnitudeItdInterp: (Boolean) -> Unit = {},
    onSetNearFieldHrtf: (Boolean) -> Unit = {},
    onSetPinnaNotch: (Boolean) -> Unit = {},
    onSetElevationEq: (Boolean) -> Unit = {},
    onSetFrontBackEq: (Boolean) -> Unit = {},
    onNormalizeDfEq: () -> Unit = {}
) {
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = controlsAlpha },
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 13.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onToggleExpanded)
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "PRO ACOUSTIC TUNER · ROOM ENGINE, WIDTH & COORDS",
                    color = GlassClayTokens.TextMuted,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.9.sp
                )
                Text(
                    text = if (expanded) "Hide ▲" else "Tune ▼",
                    color = accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn(tween(180)) + expandVertically(),
                exit = fadeOut(tween(140)) + shrinkVertically()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // --- Position & Speaker Width ---
                    TunerSliderRow(
                        label = "Distance",
                        valueLabel = "%.1f m".format(values.distanceM),
                        value = values.distanceM,
                        valueRange = SpatialViewModel.MIN_DISTANCE_M..SpatialViewModel.MAX_DISTANCE_M,
                        enabled = isHrtfEnabled,
                        accent = accent,
                        onValueChange = onSetDistance
                    )

                    val elInt = values.elevationDeg.roundToInt()
                    TunerSliderRow(
                        label = "Elevation",
                        valueLabel = "${if (elInt > 0) "+" else ""}$elInt°",
                        value = values.elevationDeg,
                        valueRange = SpatialViewModel.MIN_ELEVATION..SpatialViewModel.MAX_ELEVATION,
                        enabled = isHrtfEnabled,
                        accent = accent,
                        snapZeroThreshold = 2.5f,
                        onValueChange = onSetElevation
                    )

                    TunerSliderRow(
                        label = "Virtual Speaker Width",
                        valueLabel = if (values.stereoSpreadDeg < 1f) "Point 8D (0°)" else "±${values.stereoSpreadDeg.roundToInt()}°",
                        value = values.stereoSpreadDeg,
                        valueRange = 0f..60f,
                        enabled = isHrtfEnabled,
                        accent = accent,
                        onValueChange = onSetStereoSpreadDeg
                    )

                    // --- Room Engine Presets (6 presets) ---
                    Text(
                        text = "ROOM ACOUSTICS ENGINE (6-WALL IS + 16-LINE FDN)",
                        color = GlassClayTokens.TextMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .edgeFadedHorizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        RoomEnginePreset.entries.forEach { preset ->
                            val selected = values.roomPreset == preset
                            ClayButton(
                                onClick = { if (isHrtfEnabled) onSelectRoomPreset(preset) },
                                isAccent = selected,
                                cornerRadius = if (selected) 12.dp else 999.dp,
                                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = preset.label,
                                    color = if (selected) GlassClayTokens.TextOnAccent else GlassClayTokens.TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    // --- RT60 (log scale 0.2 .. 8.0 s) ---
                    val rt60LogPos = (ln((values.roomRt60Sec.coerceIn(0.2f, 8.0f) / 0.2f).toDouble()) / ln(40.0)).toFloat().coerceIn(0f, 1f)
                    PlainTunerSliderRow(
                        switchId = SwitchId.RT60,
                        valueLabel = "%.2f s".format(values.roomRt60Sec),
                        value = rt60LogPos,
                        valueRange = 0f..1f,
                        enabled = isHrtfEnabled,
                        accent = accent,
                        onValueChange = { t ->
                            val sec = (0.2 * 40.0.pow(t.toDouble())).toFloat().coerceIn(0.2f, 8.0f)
                            onSetRoomRt60(sec)
                        }
                    )

                    // --- Room Size (2 .. 40 m) ---
                    PlainTunerSliderRow(
                        switchId = SwitchId.ROOM_SIZE,
                        valueLabel = "%.1f m".format(values.roomSizeMeters),
                        value = values.roomSizeMeters,
                        valueRange = 2.0f..40.0f,
                        enabled = isHrtfEnabled,
                        accent = accent,
                        onValueChange = { m ->
                            onSetRoomSizeMeters(m)
                            onSetRoomSize((m / 5.5f).coerceIn(0.50f, 2.20f))
                        }
                    )

                    // --- Mix Time (10 .. 120 ms) ---
                    PlainTunerSliderRow(
                        switchId = SwitchId.MIX_TIME,
                        valueLabel = "${values.roomMixTimeMs.roundToInt()} ms",
                        value = values.roomMixTimeMs,
                        valueRange = 10f..120f,
                        enabled = isHrtfEnabled,
                        accent = accent,
                        onValueChange = onSetRoomMixTimeMs
                    )

                    // --- Dry / Wet (0 .. 100%, distance-coupled) ---
                    PlainTunerSliderRow(
                        switchId = SwitchId.DRY_WET,
                        valueLabel = "${(values.roomDryWetRatio * 100f).roundToInt()}%",
                        value = values.roomDryWetRatio,
                        valueRange = 0f..1f,
                        enabled = isHrtfEnabled,
                        accent = accent,
                        onValueChange = onSetRoomDryWet
                    )

                    // --- Air Absorption (0 .. 100%) ---
                    PlainTunerSliderRow(
                        switchId = SwitchId.AIR_ABSORPTION,
                        valueLabel = "${(values.roomAirAbsorption * 100f).roundToInt()}%",
                        value = values.roomAirAbsorption,
                        valueRange = 0f..1f,
                        enabled = isHrtfEnabled,
                        accent = accent,
                        onValueChange = onSetRoomAirAbsorption
                    )

                    // --- Wall Material Selector + 3-Band Damping ---
                    Text(
                        text = "WALL MATERIAL",
                        color = GlassClayTokens.TextMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .edgeFadedHorizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        WallMaterialPreset.entries.forEach { mat ->
                            val selected = values.wallMaterial == mat
                            ClayButton(
                                onClick = { if (isHrtfEnabled) onSelectWallMaterial(mat) },
                                isAccent = selected,
                                cornerRadius = if (selected) 12.dp else 999.dp,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = mat.label,
                                    color = if (selected) GlassClayTokens.TextOnAccent else GlassClayTokens.TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    if (values.wallMaterial == WallMaterialPreset.CUSTOM) {
                        TunerSliderRow(
                            label = "Wall Damping Low (<250 Hz)",
                            valueLabel = "${(values.wallDampingLow * 100f).roundToInt()}%",
                            value = values.wallDampingLow,
                            valueRange = 0f..1f,
                            enabled = isHrtfEnabled,
                            accent = accent,
                            onValueChange = { onSetWallDamping3Band(it, values.wallDampingMid, values.wallDampingHigh) }
                        )
                        TunerSliderRow(
                            label = "Wall Damping Mid (250 Hz–2 kHz)",
                            valueLabel = "${(values.wallDampingMid * 100f).roundToInt()}%",
                            value = values.wallDampingMid,
                            valueRange = 0f..1f,
                            enabled = isHrtfEnabled,
                            accent = accent,
                            onValueChange = { onSetWallDamping3Band(values.wallDampingLow, it, values.wallDampingHigh) }
                        )
                        TunerSliderRow(
                            label = "Wall Damping High (>2 kHz)",
                            valueLabel = "${(values.wallDampingHigh * 100f).roundToInt()}%",
                            value = values.wallDampingHigh,
                            valueRange = 0f..1f,
                            enabled = isHrtfEnabled,
                            accent = accent,
                            onValueChange = {
                                onSetWallDamping3Band(values.wallDampingLow, values.wallDampingMid, it)
                                onSetRoomDamping((0.60f - it * 0.45f).coerceIn(0.15f, 0.60f))
                            }
                        )
                    }

                    // --- Listener Offset (-40% .. +40% asymmetric room position) ---
                    val offPct = (values.roomListenerOffsetX * 100f).roundToInt()
                    val offLabel = when {
                        abs(offPct) <= 2 -> "Center"
                        offPct < 0 -> "${-offPct}% Left Wall"
                        else -> "${offPct}% Right Wall"
                    }
                    TunerSliderRow(
                        label = "Listener Room Offset",
                        valueLabel = offLabel,
                        value = values.roomListenerOffsetX,
                        valueRange = -0.40f..0.40f,
                        enabled = isHrtfEnabled,
                        accent = accent,
                        snapZeroThreshold = 0.03f,
                        onValueChange = onSetRoomListenerOffsetX
                    )

                    // --- Toggles: Early Reflection HRTF & Doppler ---
                    PlainSwitchToggleRow(
                        switchId = SwitchId.EARLY_REFLECTION_HRTF,
                        checked = values.earlyReflectionHrtf,
                        accent = accent,
                        onCheckedChange = onSetEarlyReflectionHrtf
                    )
                    PlainSwitchToggleRow(
                        switchId = SwitchId.DOPPLER_SHIFT,
                        checked = values.dopplerEnabled,
                        accent = accent,
                        onCheckedChange = onSetDopplerEnabled
                    )

                    Text(
                        text = "HEAD MODEL FINE-TUNING",
                        color = GlassClayTokens.TextMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    PlainSwitchToggleRow(
                        switchId = SwitchId.MIN_PHASE_HRIR,
                        checked = values.minPhaseHrirEnabled,
                        accent = accent,
                        onCheckedChange = onSetMinPhaseHrir
                    )
                    PlainSwitchToggleRow(
                        switchId = SwitchId.INTERP_MODE,
                        checked = values.magnitudeItdInterpEnabled,
                        accent = accent,
                        onCheckedChange = onSetMagnitudeItdInterp
                    )
                    PlainSwitchToggleRow(
                        switchId = SwitchId.NEAR_FIELD_HRTF,
                        checked = values.nearFieldHrtfEnabled,
                        accent = accent,
                        onCheckedChange = onSetNearFieldHrtf
                    )
                    PlainSwitchToggleRow(
                        switchId = SwitchId.ELEVATION_NOTCH,
                        checked = values.pinnaNotchEnabled,
                        accent = accent,
                        onCheckedChange = onSetPinnaNotch
                    )
                    PlainSwitchToggleRow(
                        switchId = SwitchId.ELEVATION_EQ,
                        checked = values.elevationEqEnabled,
                        accent = accent,
                        onCheckedChange = onSetElevationEq
                    )
                    PlainSwitchToggleRow(
                        switchId = SwitchId.FRONT_BACK_EQ,
                        checked = values.frontBackEqEnabled,
                        accent = accent,
                        onCheckedChange = onSetFrontBackEq
                    )
                    ClayButton(
                        onClick = { if (isHrtfEnabled) onNormalizeDfEq() },
                        cornerRadius = 12.dp,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Normalize Active Pack to Diffuse-Field EQ",
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlainTunerSliderRow(
    switchId: SwitchId,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    accent: Color,
    snapZeroThreshold: Float = 0f,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        PlainSwitchTitleWithInfo(
            switchId = switchId,
            accent = accent,
            trailingValue = valueLabel
        )
        ClaySlider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            enabled = enabled,
            accentColor = accent,
            snapZeroThreshold = snapZeroThreshold
        )
    }
}

@Composable
private fun TunerSliderRow(
    label: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    accent: Color,
    snapZeroThreshold: Float = 0f,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                color = GlassClayTokens.TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = valueLabel,
                color = GlassClayTokens.TextSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        ClaySlider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            enabled = enabled,
            accentColor = accent,
            snapZeroThreshold = snapZeroThreshold
        )
    }
}

@Composable
private fun TunerToggleRow(
    label: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = label,
                color = GlassClayTokens.TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                color = GlassClayTokens.TextMuted,
                fontSize = 10.5.sp
            )
        }
        ClayToggleSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            contentDescription = label
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF090A0F)
@Composable
private fun ProAcousticTunerCardPreview() {
    Box(modifier = Modifier.padding(16.dp)) {
        ProAcousticTunerCard(
            expanded = true,
            isHrtfEnabled = true,
            controlsAlpha = 1f,
            values = ProAcousticTunerValues(1.2f, 0f, 30f, 1.0f, 0.35f),
            accent = Color(0xFFEAB884),
            onToggleExpanded = {},
            onSetDistance = {},
            onSetElevation = {},
            onSetStereoSpreadDeg = {},
            onSetRoomSize = {},
            onSetRoomDamping = {}
        )
    }
}
