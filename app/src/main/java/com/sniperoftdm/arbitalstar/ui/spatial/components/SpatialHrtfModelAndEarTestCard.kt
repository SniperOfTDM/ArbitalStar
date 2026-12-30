// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.spatial.components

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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.app.HrtfEarProfile
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.common.edgeFadedHorizontalScroll
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.adaptiveOnAccentColor

private val EAR_TEST_TAGS = listOf("A", "B", "C", "D", "E")

@Composable
internal fun SpatialHrtfModelAndEarTestCard(
    controlsAlpha: Float,
    datasetPreviewLabel: String?,
    activeExternalName: String?,
    activeEarProfile: HrtfEarProfile,
    earTestSecondsLeft: Int,
    earTestCandidate: HrtfEarProfile?,
    accent: Color,
    onUseBuiltInKemar: () -> Unit,
    onOpenExtensions: () -> Unit,
    onResetEarProfile: () -> Unit,
    onToggleEarTest: () -> Unit,
    onSelectEarProfile: (HrtfEarProfile) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = controlsAlpha },
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Active HRTF Head Model (Built-in MIT KEMAR + external 128/256-tap packs)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "HRTF HEAD MODEL · 128 / 256-TAP ENGINE",
                        color = GlassClayTokens.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.0.sp
                    )
                    Text(
                        text = datasetPreviewLabel ?: (
                            activeExternalName?.let { "$it · External HRTF Extension Active" }
                                ?: "MIT KEMAR (DF-EQ) built-in · Extra heads available via arbital-extensions"
                            ),
                        color = if (datasetPreviewLabel != null) accent else GlassClayTokens.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = if (datasetPreviewLabel != null) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
                if (activeExternalName != null) {
                    ClayButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onUseBuiltInKemar()
                        },
                        cornerRadius = 999.dp,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Use KEMAR",
                            color = GlassClayTokens.TextPrimary,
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
                ClayButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenExtensions()
                    },
                    isAccent = true,
                    cornerRadius = 999.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "Manage heads & ear tests",
                        color = adaptiveOnAccentColor(accent),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val shownEarProfile = if (earTestSecondsLeft > 0) (earTestCandidate ?: activeEarProfile) else activeEarProfile
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "EAR PROFILE · TUNED TO YOUR EARS",
                        color = GlassClayTokens.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.0.sp
                    )
                    Text(
                        text = "${shownEarProfile.label} · ${shownEarProfile.subtitle}",
                        color = GlassClayTokens.TextSecondary,
                        fontSize = 11.sp
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (earTestSecondsLeft == 0 && activeEarProfile != HrtfEarProfile.BALANCED) {
                        ClayButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onResetEarProfile()
                            },
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "Reset",
                                color = GlassClayTokens.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    ClayButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleEarTest()
                        },
                        isAccent = earTestSecondsLeft > 0,
                        cornerRadius = 999.dp,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (earTestSecondsLeft > 0) "Lock (${earTestSecondsLeft}s)" else "30s Ear Test",
                            color = if (earTestSecondsLeft > 0) GlassClayTokens.TextOnAccent else GlassClayTokens.TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (earTestSecondsLeft > 0) {
                Text(
                    text = "Tap A – E as the sound flies overhead — changes only save when you tap Lock or the timer finishes.",
                    color = accent.copy(alpha = 0.92f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val highlightedProfile = if (earTestSecondsLeft > 0) (earTestCandidate ?: activeEarProfile) else activeEarProfile
                HrtfEarProfile.entries.forEachIndexed { idx, profile ->
                    val selected = highlightedProfile == profile
                    ClayButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectEarProfile(profile)
                        },
                        isHighlighted = selected,
                        cornerRadius = 13.dp,
                        contentPadding = PaddingValues(vertical = 9.dp, horizontal = 2.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = if (earTestSecondsLeft > 0) EAR_TEST_TAGS[idx] else profile.shortLabel,
                                color = if (selected) accent else GlassClayTokens.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Text(
                                text = "%.2fx".format(profile.pinnaScale),
                                color = GlassClayTokens.TextMuted,
                                fontSize = 9.5.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1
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
private fun SpatialHrtfModelAndEarTestCardPreview() {
    Box(modifier = Modifier.padding(16.dp)) {
        SpatialHrtfModelAndEarTestCard(
            controlsAlpha = 1f,
            datasetPreviewLabel = null,
            activeExternalName = null,
            activeEarProfile = HrtfEarProfile.BALANCED,
            earTestSecondsLeft = 0,
            earTestCandidate = null,
            accent = Color(0xFFEAB884),
            onUseBuiltInKemar = {},
            onOpenExtensions = {},
            onResetEarProfile = {},
            onToggleEarTest = {},
            onSelectEarProfile = {}
        )
    }
}
