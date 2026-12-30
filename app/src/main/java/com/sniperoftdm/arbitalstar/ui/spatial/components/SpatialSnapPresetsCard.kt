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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.viewmodel.SpatialSnapPreset

private val HORIZONTAL_SNAP_PRESETS = listOf(
    SpatialSnapPreset.FRONT,
    SpatialSnapPreset.LEFT,
    SpatialSnapPreset.RIGHT,
    SpatialSnapPreset.BEHIND
)

private val VERTICAL_SNAP_PRESETS = listOf(
    SpatialSnapPreset.OVERHEAD to "Overhead (+90°)",
    SpatialSnapPreset.BELOW to "Below (-70°)"
)

@Composable
internal fun SpatialSnapPresetsCard(
    activeSnapPreset: SpatialSnapPreset?,
    isHrtfEnabled: Boolean,
    controlsAlpha: Float,
    accent: Color,
    onSnapTo: (SpatialSnapPreset) -> Unit
) {
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = controlsAlpha },
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(10.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HORIZONTAL_SNAP_PRESETS.forEach { preset ->
                    val highlighted = activeSnapPreset == preset && isHrtfEnabled
                    ClayButton(
                        onClick = { onSnapTo(preset) },
                        enabled = isHrtfEnabled,
                        isHighlighted = highlighted,
                        cornerRadius = 15.dp,
                        contentPadding = PaddingValues(vertical = 11.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = preset.label,
                            color = if (highlighted) accent else GlassClayTokens.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VERTICAL_SNAP_PRESETS.forEach { (preset, label) ->
                    val highlighted = activeSnapPreset == preset && isHrtfEnabled
                    ClayButton(
                        onClick = { onSnapTo(preset) },
                        enabled = isHrtfEnabled,
                        isHighlighted = highlighted,
                        cornerRadius = 15.dp,
                        contentPadding = PaddingValues(vertical = 11.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = label,
                            color = if (highlighted) accent else GlassClayTokens.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF090A0F)
@Composable
private fun SpatialSnapPresetsCardPreview() {
    Box(modifier = Modifier.padding(16.dp)) {
        SpatialSnapPresetsCard(
            activeSnapPreset = SpatialSnapPreset.FRONT,
            isHrtfEnabled = true,
            controlsAlpha = 1f,
            accent = Color(0xFFEAB884),
            onSnapTo = {}
        )
    }
}
