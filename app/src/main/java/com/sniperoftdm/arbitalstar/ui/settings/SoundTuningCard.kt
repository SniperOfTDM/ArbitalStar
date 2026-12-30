package com.sniperoftdm.arbitalstar.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import com.sniperoftdm.arbitalstar.ui.common.edgeFadedHorizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.ClaySlider
import com.sniperoftdm.arbitalstar.ui.common.ClayToggleSwitch
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.common.SegmentedStackColumn
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun SoundTuningCard(
    playbackSpeed: Float,
    audioBalance: Float,
    normalizationEnabled: Boolean,
    audioGlazeEnabled: Boolean,
    gaplessPlaybackEnabled: Boolean,
    isHrtfEnabled: Boolean,
    accent: Color,
    onSpeedChange: (Float) -> Unit,
    onBalanceChange: (Float) -> Unit,
    onNormalizationChange: (Boolean) -> Unit,
    onAudioGlazeChange: (Boolean) -> Unit,
    onGaplessPlaybackChange: (Boolean) -> Unit,
    onApplySlowedAnd8D: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
    targetLufs: Float = -16f,
    dynamicLoudnessEnabled: Boolean = false,
    dynamicEqEnabled: Boolean = false,
    wsolaVarispeedEnabled: Boolean = false,
    loudnessTelemetry: FloatArray? = null,
    onTargetLufsChange: ((Float) -> Unit)? = null,
    onDynamicLoudnessChange: ((Boolean) -> Unit)? = null,
    onDynamicEqChange: ((Boolean) -> Unit)? = null,
    onWsolaVarispeedChange: ((Boolean) -> Unit)? = null,
    gaplessCrossfadeMs: Float = 5f,
    hrtfLongCrossfadeEnabled: Boolean = false,
    onGaplessCrossfadeMsChange: ((Float) -> Unit)? = null,
    onHrtfLongCrossfadeChange: ((Boolean) -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    val isModified = abs(playbackSpeed - 1f) > 0.01f || abs(audioBalance) > 0.02f || normalizationEnabled

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Native Sound Tuning",
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "C++20 varispeed, L/R balance & loudness normalization",
                        color = GlassClayTokens.TextSecondary,
                        fontSize = 12.sp
                    )
                }

                if (isModified) {
                    ClayButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onReset()
                        },
                        isGhost = true,
                        cornerRadius = 999.dp,
                        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Reset",
                            color = Color(0xFFF2CFA7),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // 1-Tap Speed & Slowed + 8D Showcase Presets
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .edgeFadedHorizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val isSlowed8D = abs(playbackSpeed - 0.85f) < 0.02f && isHrtfEnabled
                val isSlowed = abs(playbackSpeed - 0.85f) < 0.02f && !isHrtfEnabled
                val isNormal = abs(playbackSpeed - 1.0f) < 0.02f
                val isNightcore = abs(playbackSpeed - 1.20f) < 0.02f

                ClayButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onApplySlowedAnd8D()
                    },
                    isAccent = isSlowed8D,
                    cornerRadius = if (isSlowed8D) 13.dp else 999.dp,
                    contentPadding = PaddingValues(horizontal = 13.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = "Slowed + 8D",
                        color = if (isSlowed8D) GlassClayTokens.TextOnAccent else GlassClayTokens.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                SpeedPresetChip("Slowed 0.85x", isSlowed) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSpeedChange(0.85f)
                }
                SpeedPresetChip("Normal 1.0x", isNormal) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSpeedChange(1.0f)
                }
                SpeedPresetChip("Nightcore 1.2x", isNightcore) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSpeedChange(1.20f)
                }
            }

            // Playback Speed Slider (0.50x - 2.00x)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Playback Speed",
                        color = GlassClayTokens.TextSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "%.2fx".format(playbackSpeed),
                        color = if (abs(playbackSpeed - 1f) > 0.01f) Color(0xFFF2CFA7) else GlassClayTokens.TextPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSpeedChange(1.0f) }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                ClaySlider(
                    value = playbackSpeed,
                    onValueChange = { raw ->
                        val snapped = (raw * 20f).roundToInt() / 20f
                        onSpeedChange(snapped.coerceIn(0.5f, 2.0f))
                    },
                    valueRange = 0.5f..2.0f,
                    accentColor = accent
                )
            }

            // L/R Channel Balance Slider (-100% L .. Center .. +100% R)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val pct = (audioBalance * 100f).roundToInt()
                val balLabel = when {
                    abs(pct) <= 2 -> "Center"
                    pct < 0 -> "${-pct}% Left"
                    else -> "${pct}% Right"
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "L / R Channel Balance",
                        color = GlassClayTokens.TextSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = balLabel,
                        color = if (abs(pct) > 2) Color(0xFFF2CFA7) else GlassClayTokens.TextPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onBalanceChange(0f) }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                ClaySlider(
                    value = audioBalance,
                    onValueChange = { raw ->
                        val snapped = if (abs(raw) < 0.04f) 0f else raw
                        onBalanceChange(snapped.coerceIn(-1f, 1f))
                    },
                    valueRange = -1f..1f,
                    accentColor = accent,
                    snapZeroThreshold = 0.04f
                )
            }
        }
    }

    // Segmented 22dp / 6dp / 3dp DSP processing stack
    SegmentedStackColumn(
        items = listOf(
            {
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
                            text = "Audio Normalization",
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Auto-level quiet and loud tracks in real time before output limiting.",
                            color = Color(0xFFA6A3B4),
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                    ClayToggleSwitch(
                        checked = normalizationEnabled,
                        onCheckedChange = onNormalizationChange,
                        contentDescription = "Toggle audio normalization"
                    )
                }
            },
            {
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
                            text = "Audio Glaze Smoother",
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Soft-knee transient glaze & sub-block spatial slewing to eliminate heavy-bass jitter.",
                            color = Color(0xFFA6A3B4),
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                    ClayToggleSwitch(
                        checked = audioGlazeEnabled,
                        onCheckedChange = onAudioGlazeChange,
                        contentDescription = "Toggle Audio Glaze smoother"
                    )
                }
            },
            {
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
                            text = "Gapless Playback",
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Pre-decodes the next track into a standby ring buffer for zero-gap transitions.",
                            color = Color(0xFFA6A3B4),
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                    ClayToggleSwitch(
                        checked = gaplessPlaybackEnabled,
                        onCheckedChange = onGaplessPlaybackChange,
                        contentDescription = "Toggle gapless playback"
                    )
                }
            },
            {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "BS.1770-4 Target Loudness",
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${targetLufs.roundToInt()} LUFS",
                            color = accent,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (loudnessTelemetry != null && loudnessTelemetry.size >= 26) {
                        val intLufs = loudnessTelemetry[23]
                        val tpDb = loudnessTelemetry[24]
                        val lra = loudnessTelemetry[25]
                        Text(
                            text = "Meter: %.1f LUFS · TP %.1f dBTP · LRA %.1f LU".format(intLufs, tpDb, lra),
                            color = Color(0xFFA6A3B4),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    ClaySlider(
                        value = targetLufs,
                        onValueChange = { onTargetLufsChange?.invoke(it) },
                        valueRange = -30f..0f,
                        enabled = onTargetLufsChange != null,
                        accentColor = accent
                    )
                }
            },
            {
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
                            text = "ISO 226 Dynamic Loudness",
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Low-level equal-loudness bass (<100 Hz) & air (>4 kHz) compensation.",
                            color = Color(0xFFA6A3B4),
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                    ClayToggleSwitch(
                        checked = dynamicLoudnessEnabled,
                        onCheckedChange = { onDynamicLoudnessChange?.invoke(it) },
                        contentDescription = "Toggle ISO 226 dynamic loudness"
                    )
                }
            },
            {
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
                            text = "Dynamic EQ Band (3 kHz)",
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Dynamically tames harsh upper-mid peaks above -18 dBFS.",
                            color = Color(0xFFA6A3B4),
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                    ClayToggleSwitch(
                        checked = dynamicEqEnabled,
                        onCheckedChange = { onDynamicEqChange?.invoke(it) },
                        contentDescription = "Toggle dynamic EQ band"
                    )
                }
            },
            {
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
                            text = "Formant-Preserving WSOLA",
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Changes tempo (0.5x–2.0x) without altering vocal pitch (no chipmunk effect).",
                            color = Color(0xFFA6A3B4),
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                    ClayToggleSwitch(
                        checked = wsolaVarispeedEnabled,
                        onCheckedChange = { onWsolaVarispeedChange?.invoke(it) },
                        contentDescription = "Toggle WSOLA formant-preserving varispeed"
                    )
                }
            },
            {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Gapless Boundary Crossfade",
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (gaplessCrossfadeMs < 0.5f) "0 ms (Pure Gapless)" else "${gaplessCrossfadeMs.roundToInt()} ms",
                            color = accent,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    ClaySlider(
                        value = gaplessCrossfadeMs,
                        onValueChange = { onGaplessCrossfadeMsChange?.invoke(it) },
                        valueRange = 0f..200f,
                        enabled = onGaplessCrossfadeMsChange != null,
                        accentColor = accent
                    )
                }
            },
            {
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
                            text = "Long HRTF Pack Crossfade (120 ms)",
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Uses 120 ms ITD-aligned crossfade for A/B head swaps (OFF = 24 ms).",
                            color = Color(0xFFA6A3B4),
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                    ClayToggleSwitch(
                        checked = hrtfLongCrossfadeEnabled,
                        onCheckedChange = { onHrtfLongCrossfadeChange?.invoke(it) },
                        contentDescription = "Toggle 120 ms HRTF pack crossfade"
                    )
                }
            }
        )
    )
    }
}

@Composable
private fun SpeedPresetChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    ClayButton(
        onClick = onClick,
        isAccent = active,
        cornerRadius = if (active) 13.dp else 999.dp,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            color = if (active) GlassClayTokens.TextOnAccent else GlassClayTokens.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
