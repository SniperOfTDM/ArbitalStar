// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.spatial.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.spatial.presets.HybridSelectionSource
import com.sniperoftdm.arbitalstar.spatial.presets.SpatialPreset
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.ClaySlider
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.common.edgeFadedHorizontalScroll
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.adaptiveOnAccentColor
import kotlin.math.roundToInt

/**
 * 5-Preset Carousel (`Reference · Studio · Club · Hall · 8D Orbit · ✦ Blend`) + saved custom mixes,
 * with plain-language one-line tooltip copy and inline Hybrid Blend controls.
 */
@Composable
fun SpatialPresetCarouselCard(
    activePresetId: String,
    customPresets: List<SpatialPreset>,
    accent: Color,
    onSelectPreset: (SpatialPreset) -> Unit,
    onSaveCustomPreset: (SpatialPreset) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var blendExpanded by remember { mutableStateOf(false) }
    var presetA by remember { mutableStateOf(SpatialPreset.CLUB) }
    var presetB by remember { mutableStateOf(SpatialPreset.HALL) }
    var blendPercent by remember { mutableFloatStateOf(50f) }
    var motionSource by remember { mutableStateOf(HybridSelectionSource.FROM_A) }
    var headModelSource by remember { mutableStateOf(HybridSelectionSource.FROM_A) }
    var wallSource by remember { mutableStateOf(HybridSelectionSource.FROM_A) }

    val allPresets = remember(customPresets) { SpatialPreset.BUILT_IN + customPresets }
    val activePreset = remember(activePresetId, allPresets) {
        allPresets.firstOrNull { it.id == activePresetId } ?: SpatialPreset.FIRST_LAUNCH_DEFAULT
    }

    GlassCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 13.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "SOUND SPACES",
                    color = GlassClayTokens.TextMuted,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.9.sp
                )
                Text(
                    text = if (blendExpanded) SpatialPreset.BLEND_PILL_LABEL else activePreset.name,
                    color = accent,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .edgeFadedHorizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                allPresets.forEach { preset ->
                    val selected = !blendExpanded && activePreset.id == preset.id
                    ClayButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            blendExpanded = false
                            onSelectPreset(preset)
                        },
                        isAccent = selected,
                        cornerRadius = if (selected) 13.dp else 999.dp,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = preset.name,
                            color = if (selected) adaptiveOnAccentColor(accent) else GlassClayTokens.TextPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                ClayButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        blendExpanded = !blendExpanded
                        if (blendExpanded) {
                            onSelectPreset(
                                SpatialPreset.blend(
                                    presetA,
                                    presetB,
                                    blendPercent,
                                    motionSource,
                                    headModelSource,
                                    wallSource
                                )
                            )
                        }
                    },
                    isAccent = blendExpanded,
                    cornerRadius = if (blendExpanded) 13.dp else 999.dp,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = SpatialPreset.BLEND_PILL_LABEL,
                        color = if (blendExpanded) adaptiveOnAccentColor(accent) else accent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Text(
                text = if (blendExpanded) SpatialPreset.BLEND_TOOLTIP else activePreset.tooltip,
                color = GlassClayTokens.TextSecondary,
                fontSize = 11.5.sp
            )

            AnimatedVisibility(
                visible = blendExpanded,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(
                    modifier = Modifier.padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PresetSelectorRow(
                        label = "Room A",
                        selected = presetA,
                        accent = accent,
                        onSelect = { chosen ->
                            presetA = chosen
                            onSelectPreset(
                                SpatialPreset.blend(
                                    chosen, presetB, blendPercent, motionSource, headModelSource, wallSource
                                )
                            )
                        }
                    )
                    PresetSelectorRow(
                        label = "Room B",
                        selected = presetB,
                        accent = accent,
                        onSelect = { chosen ->
                            presetB = chosen
                            onSelectPreset(
                                SpatialPreset.blend(
                                    presetA, chosen, blendPercent, motionSource, headModelSource, wallSource
                                )
                            )
                        }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${presetA.name} <-> ${presetB.name}",
                            color = GlassClayTokens.TextSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "${blendPercent.roundToInt()}%",
                            color = accent,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    ClaySlider(
                        value = blendPercent,
                        onValueChange = { pct ->
                            blendPercent = pct
                            onSelectPreset(
                                SpatialPreset.blend(
                                    presetA, presetB, pct, motionSource, headModelSource, wallSource
                                )
                            )
                        },
                        valueRange = 0f..100f,
                        accentColor = accent
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Movement:",
                            color = GlassClayTokens.TextMuted,
                            fontSize = 11.sp
                        )
                        HybridSelectionSource.entries.forEach { src ->
                            val sel = motionSource == src
                            ClayButton(
                                onClick = {
                                    motionSource = src
                                    onSelectPreset(
                                        SpatialPreset.blend(
                                            presetA, presetB, blendPercent, src, headModelSource, wallSource
                                        )
                                    )
                                },
                                isAccent = sel,
                                cornerRadius = 999.dp,
                                contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = src.plainLabel,
                                    color = if (sel) adaptiveOnAccentColor(accent) else GlassClayTokens.TextSecondary,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Head model:",
                            color = GlassClayTokens.TextMuted,
                            fontSize = 11.sp
                        )
                        listOf(HybridSelectionSource.FROM_A, HybridSelectionSource.FROM_B).forEach { src ->
                            val sel = headModelSource == src
                            ClayButton(
                                onClick = {
                                    headModelSource = src
                                    onSelectPreset(
                                        SpatialPreset.blend(
                                            presetA, presetB, blendPercent, motionSource, src, wallSource
                                        )
                                    )
                                },
                                isAccent = sel,
                                cornerRadius = 999.dp,
                                contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = src.plainLabel,
                                    color = if (sel) adaptiveOnAccentColor(accent) else GlassClayTokens.TextSecondary,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    ClayButton(
                        onClick = {
                            val saved = SpatialPreset.blend(
                                presetA = presetA,
                                presetB = presetB,
                                blendPercent = blendPercent,
                                motionSource = motionSource,
                                headModelSource = headModelSource,
                                wallMaterialSource = wallSource,
                                customName = "My ${presetA.name}-${presetB.name} Mix"
                            ).copy(id = "custom_${System.currentTimeMillis()}")
                            onSaveCustomPreset(saved)
                            blendExpanded = false
                        },
                        isHighlighted = true,
                        cornerRadius = 12.dp,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Save as custom preset (My ${presetA.name}-${presetB.name} Mix)",
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PresetSelectorRow(
    label: String,
    selected: SpatialPreset,
    accent: Color,
    onSelect: (SpatialPreset) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .edgeFadedHorizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "$label:",
            color = GlassClayTokens.TextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
        SpatialPreset.BUILT_IN.forEach { preset ->
            val isSel = selected.id == preset.id
            ClayButton(
                onClick = { onSelect(preset) },
                isAccent = isSel,
                cornerRadius = 999.dp,
                contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Text(
                    text = preset.name,
                    color = if (isSel) adaptiveOnAccentColor(accent) else GlassClayTokens.TextSecondary,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
