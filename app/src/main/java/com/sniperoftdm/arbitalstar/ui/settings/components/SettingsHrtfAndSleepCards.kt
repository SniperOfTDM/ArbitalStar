// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.settings.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.ClayToggleSwitch
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.common.edgeFadedHorizontalScroll
import com.sniperoftdm.arbitalstar.ui.common.formatDurationMs
import com.sniperoftdm.arbitalstar.ui.spatial.ExtensionHubTab
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.viewmodel.SleepTimerState

private val SLEEP_TIMER_MINUTES = listOf(5, 10, 15, 30, 45, 60)

@Composable
internal fun HrtfModelStatusCard(
    activeExternalHrtfName: String?,
    accent: Color,
    onResetToKemar: () -> Unit,
    onOpenExtensionsTab: (ExtensionHubTab) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                        text = "3D Binaural HRTF Model",
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = activeExternalHrtfName?.let {
                            "Active extension: $it (external 48 kHz DF-EQ pack)"
                        } ?: "Built-in MIT KEMAR (DF-EQ · 710 dirs). Download KU100, FABIAN, B&K HATS, HUTUBS & SONICOM extensions or run the blind ear test.",
                        color = GlassClayTokens.TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }
                if (activeExternalHrtfName != null) {
                    ClayButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onResetToKemar()
                        },
                        isGhost = true,
                        cornerRadius = 999.dp,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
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

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .edgeFadedHorizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ClayButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenExtensionsTab(ExtensionHubTab.HEADS)
                    },
                    isAccent = true,
                    cornerRadius = 999.dp,
                    contentPadding = PaddingValues(horizontal = 13.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = "Extensions Store",
                        color = GlassClayTokens.TextOnAccent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                ClayButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenExtensionsTab(ExtensionHubTab.BLIND_WIZARD)
                    },
                    isHighlighted = true,
                    cornerRadius = 999.dp,
                    contentPadding = PaddingValues(horizontal = 13.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = "Blind 5-Head Test",
                        color = accent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                ClayButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenExtensionsTab(ExtensionHubTab.CALIBRATE)
                    },
                    cornerRadius = 999.dp,
                    contentPadding = PaddingValues(horizontal = 13.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = "Ear Calibrate",
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                ClayButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenExtensionsTab(ExtensionHubTab.PRESETS)
                    },
                    cornerRadius = 999.dp,
                    contentPadding = PaddingValues(horizontal = 13.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = "EQ & Stages",
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
internal fun SleepTimerCard(
    sleepTimer: SleepTimerState,
    accent: Color,
    onStartMinutes: (Int) -> Unit,
    onSetEndOfTrack: () -> Unit,
    onSetFadeOut: (Boolean) -> Unit,
    onCancel: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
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
                        text = "Sleep Timer",
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = when {
                            sleepTimer.stopAfterCurrentTrack -> "Pausing after current track finishes"
                            sleepTimer.remainingMs > 0L -> "Pausing in ${formatDurationMs(sleepTimer.remainingMs)}"
                            else -> "Auto-pause with gentle volume fade-out"
                        },
                        color = if (sleepTimer.isActive) accent else GlassClayTokens.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = if (sleepTimer.isActive) FontWeight.SemiBold else FontWeight.Normal
                    )
                }

                if (sleepTimer.isActive) {
                    ClayButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onCancel()
                        },
                        cornerRadius = 999.dp,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Cancel",
                            color = GlassClayTokens.Danger,
                            fontSize = 11.5.sp,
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
                SLEEP_TIMER_MINUTES.forEach { mins ->
                    ClayButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onStartMinutes(mins)
                        },
                        cornerRadius = 999.dp,
                        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = "${mins}m",
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                ClayButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSetEndOfTrack()
                    },
                    isAccent = sleepTimer.stopAfterCurrentTrack,
                    cornerRadius = if (sleepTimer.stopAfterCurrentTrack) 13.dp else 999.dp,
                    contentPadding = PaddingValues(horizontal = 13.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = "End of Track",
                        color = if (sleepTimer.stopAfterCurrentTrack) GlassClayTokens.TextOnAccent else GlassClayTokens.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Smooth 10s volume fade-out",
                    color = GlassClayTokens.TextSecondary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium
                )
                ClayToggleSwitch(
                    checked = sleepTimer.fadeOutEnabled,
                    onCheckedChange = onSetFadeOut,
                    contentDescription = "Toggle sleep timer fade out"
                )
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF090A0F)
@Composable
private fun SleepTimerCardPreview() {
    Box(modifier = Modifier.padding(16.dp)) {
        SleepTimerCard(
            sleepTimer = SleepTimerState(remainingMs = 600_000L, fadeOutEnabled = true),
            accent = Color(0xFFEAB884),
            onStartMinutes = {},
            onSetEndOfTrack = {},
            onSetFadeOut = {},
            onCancel = {}
        )
    }
}
