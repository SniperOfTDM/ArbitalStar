// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.spatial.components

import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens

@Composable
internal fun rememberSystemMonoAudio(vararg keys: Any?): Boolean {
    val context = LocalContext.current
    return remember(*keys) {
        runCatching {
            Settings.System.getInt(context.contentResolver, "master_mono", 0) == 1
        }.getOrDefault(false)
    }
}

@Composable
internal fun ExtensionAudioStatusBar(
    isHeadphones: Boolean,
    allowSpeakerPreview: Boolean,
    isHrtfEnabled: Boolean,
    isHoldingStereoAB: Boolean,
    isPlaying: Boolean,
    trackTitle: String?,
    accent: Color,
    onTogglePlayOrAudition: () -> Unit,
    onEnableSpeaker8D: () -> Unit,
    onTurn8DOn: () -> Unit,
    onHoldStereoABChanged: (Boolean) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val isSpeakerLocked = !isHeadphones && !allowSpeakerPreview
    val is8dActiveNow = isHrtfEnabled && !isSpeakerLocked && !isHoldingStereoAB

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
        borderColor = if (is8dActiveNow) accent.copy(alpha = 0.50f) else Color(0x55FFB020),
        backgroundColor = if (is8dActiveNow) accent.copy(alpha = 0.10f) else Color(0x1AFFB020),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = when {
                            isHoldingStereoAB -> "STEREO A/B · DRY BYPASS HELD"
                            isSpeakerLocked -> "SPEAKER OUTPUT · 8D BYPASSED"
                            isHrtfEnabled -> "8D HRTF LIVE · ${if (isHeadphones) "HEADPHONES" else "SPEAKER PREVIEW"}"
                            else -> "8D HRTF OFF · TAP TO CONNECT"
                        },
                        color = if (is8dActiveNow) accent else Color(0xFFFFD070),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.7.sp
                    )
                    Text(
                        text = trackTitle ?: "No track loaded (tap Play to start audition)",
                        color = GlassClayTokens.TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ClayButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onTogglePlayOrAudition()
                        },
                        cornerRadius = 999.dp,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (isPlaying) "Pause" else "Play",
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (isSpeakerLocked) {
                        ClayButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onEnableSpeaker8D()
                            },
                            isAccent = true,
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "Enable 8D",
                                color = GlassClayTokens.TextOnAccent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else if (!isHrtfEnabled) {
                        ClayButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onTurn8DOn()
                            },
                            isAccent = true,
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "Turn 8D ON",
                                color = GlassClayTokens.TextOnAccent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (isHoldingStereoAB) accent else Color(0x22FFFFFF))
                                .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                                .pointerInput(Unit) {
                                    awaitEachGesture {
                                        awaitFirstDown(requireUnconsumed = false)
                                        onHoldStereoABChanged(true)
                                        waitForUpOrCancellation()
                                        onHoldStereoABChanged(false)
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isHoldingStereoAB) "Stereo" else "Hold A/B",
                                color = if (isHoldingStereoAB) GlassClayTokens.TextOnAccent else accent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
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
private fun ExtensionAudioStatusBarPreview() {
    Box(modifier = Modifier.padding(16.dp)) {
        ExtensionAudioStatusBar(
            isHeadphones = true,
            allowSpeakerPreview = false,
            isHrtfEnabled = true,
            isHoldingStereoAB = false,
            isPlaying = true,
            trackTitle = "Sample Track",
            accent = Color(0xFFEAB884),
            onTogglePlayOrAudition = {},
            onEnableSpeaker8D = {},
            onTurn8DOn = {},
            onHoldStereoABChanged = {}
        )
    }
}
