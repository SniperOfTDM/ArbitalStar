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
import com.sniperoftdm.arbitalstar.ui.common.ClaySlider
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.viewmodel.SpatialViewModel
import kotlin.math.roundToInt

@Immutable
internal data class ProAcousticTunerValues(
    val distanceM: Float,
    val elevationDeg: Float,
    val stereoSpreadDeg: Float,
    val roomSize: Float,
    val roomDamping: Float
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
    onSetRoomDamping: (Float) -> Unit
) {
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = controlsAlpha },
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 13.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Collapsible Pro Acoustic Tuner: Virtual Speaker Width, Room Size, Wall Damping & Bass Anchor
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
                    text = "PRO ACOUSTIC TUNER · WIDTH, ROOM, BASS & FINE COORDS",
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
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Distance",
                                color = GlassClayTokens.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "%.1f m".format(values.distanceM),
                                color = GlassClayTokens.TextSecondary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        ClaySlider(
                            value = values.distanceM,
                            onValueChange = onSetDistance,
                            valueRange = SpatialViewModel.MIN_DISTANCE_M..SpatialViewModel.MAX_DISTANCE_M,
                            enabled = isHrtfEnabled,
                            accentColor = accent
                        )
                    }

                    Column {
                        val elInt = values.elevationDeg.roundToInt()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Elevation",
                                color = GlassClayTokens.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "${if (elInt > 0) "+" else ""}$elInt°",
                                color = GlassClayTokens.TextSecondary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        ClaySlider(
                            value = values.elevationDeg,
                            onValueChange = onSetElevation,
                            valueRange = SpatialViewModel.MIN_ELEVATION..SpatialViewModel.MAX_ELEVATION,
                            enabled = isHrtfEnabled,
                            accentColor = accent,
                            snapZeroThreshold = 2.5f
                        )
                    }

                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Virtual Speaker Width",
                                color = GlassClayTokens.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = if (values.stereoSpreadDeg < 1f) "Point 8D (0°)" else "±${values.stereoSpreadDeg.roundToInt()}°",
                                color = GlassClayTokens.TextSecondary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        ClaySlider(
                            value = values.stereoSpreadDeg,
                            onValueChange = onSetStereoSpreadDeg,
                            valueRange = 0f..60f,
                            enabled = isHrtfEnabled,
                            accentColor = accent
                        )
                    }

                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Room Size",
                                color = GlassClayTokens.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "%.2fx".format(values.roomSize),
                                color = GlassClayTokens.TextSecondary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        ClaySlider(
                            value = values.roomSize,
                            onValueChange = onSetRoomSize,
                            valueRange = 0.50f..2.20f,
                            enabled = isHrtfEnabled,
                            accentColor = accent
                        )
                    }

                    Column {
                        val wallLabel = when {
                            values.roomDamping < 0.25f -> "Dark Velvet"
                            values.roomDamping < 0.42f -> "Warm Wood"
                            else -> "Bright Glass"
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Wall Brightness",
                                color = GlassClayTokens.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = wallLabel,
                                color = GlassClayTokens.TextSecondary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        ClaySlider(
                            value = values.roomDamping,
                            onValueChange = onSetRoomDamping,
                            valueRange = 0.15f..0.60f,
                            enabled = isHrtfEnabled,
                            accentColor = accent
                        )
                    }
                }
            }
        }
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
