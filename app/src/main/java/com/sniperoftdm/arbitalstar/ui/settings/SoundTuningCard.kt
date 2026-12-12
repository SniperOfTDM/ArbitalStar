package com.sniperoftdm.arbitalstar.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.ClayToggleSwitch
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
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
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val isModified = abs(playbackSpeed - 1f) > 0.01f || abs(audioBalance) > 0.02f || normalizationEnabled

    GlassCard(
        modifier = modifier.fillMaxWidth(),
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
                        cornerRadius = 999.dp,
                        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Reset",
                            color = accent,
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
                    .horizontalScroll(rememberScrollState()),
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
                    isHighlighted = !isSlowed8D,
                    cornerRadius = 999.dp,
                    contentPadding = PaddingValues(horizontal = 13.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = "Slowed + 8D",
                        color = if (isSlowed8D) GlassClayTokens.TextOnAccent else accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                SpeedPresetChip("Slowed 0.85x", isSlowed, accent) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSpeedChange(0.85f)
                }
                SpeedPresetChip("Normal 1.0x", isNormal, accent) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSpeedChange(1.0f)
                }
                SpeedPresetChip("Nightcore 1.2x", isNightcore, accent) {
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
                        color = if (abs(playbackSpeed - 1f) > 0.01f) accent else GlassClayTokens.TextPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSpeedChange(1.0f) }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Slider(
                    value = playbackSpeed,
                    onValueChange = { raw ->
                        val snapped = (raw * 20f).roundToInt() / 20f
                        onSpeedChange(snapped.coerceIn(0.5f, 2.0f))
                    },
                    valueRange = 0.5f..2.0f,
                    colors = SliderDefaults.colors(
                        thumbColor = accent,
                        activeTrackColor = accent,
                        inactiveTrackColor = Color(0x28FFFFFF)
                    )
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
                        color = if (abs(pct) > 2) accent else GlassClayTokens.TextPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onBalanceChange(0f) }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Slider(
                    value = audioBalance,
                    onValueChange = { raw ->
                        val snapped = if (abs(raw) < 0.04f) 0f else raw
                        onBalanceChange(snapped.coerceIn(-1f, 1f))
                    },
                    valueRange = -1f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = accent,
                        activeTrackColor = accent,
                        inactiveTrackColor = Color(0x28FFFFFF)
                    )
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color(0x18FFFFFF))
            )

            // Audio Normalization / ReplayGain Limiter Toggle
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
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Auto-level quiet and loud tracks in real time before output limiting.",
                        color = GlassClayTokens.TextSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp
                    )
                }
                ClayToggleSwitch(
                    checked = normalizationEnabled,
                    onCheckedChange = onNormalizationChange,
                    contentDescription = "Toggle audio normalization"
                )
            }

            // Audio Glaze Smoother Toggle (removes heavy-hitter transient jitter & Bluetooth stair-stepping)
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
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Soft-knee transient glaze & sub-block spatial slewing to eliminate heavy-bass jitter.",
                        color = GlassClayTokens.TextSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp
                    )
                }
                ClayToggleSwitch(
                    checked = audioGlazeEnabled,
                    onCheckedChange = onAudioGlazeChange,
                    contentDescription = "Toggle Audio Glaze smoother"
                )
            }

            // Gapless Playback Toggle (sample-accurate dual-slot native pre-decode handoff)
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
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Pre-decodes the next track into a standby ring buffer for zero-gap transitions.",
                        color = GlassClayTokens.TextSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp
                    )
                }
                ClayToggleSwitch(
                    checked = gaplessPlaybackEnabled,
                    onCheckedChange = onGaplessPlaybackChange,
                    contentDescription = "Toggle gapless playback"
                )
            }
        }
    }
}

@Composable
private fun SpeedPresetChip(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    ClayButton(
        onClick = onClick,
        isHighlighted = active,
        cornerRadius = 999.dp,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            color = if (active) accent else GlassClayTokens.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
