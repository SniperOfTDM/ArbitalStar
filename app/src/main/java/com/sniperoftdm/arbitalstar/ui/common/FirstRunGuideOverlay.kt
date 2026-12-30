// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.engine.OutputDeviceType
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette

/**
 * 3-step first-run onboarding guide:
 * 1. Put on headphones (shows live detected output status)
 * 2. Move the 3D sound orb (azimuth, distance, elevation & flight paths)
 * 3. Flip Stereo A/B & tune to your ears
 */
@Composable
fun FirstRunGuideOverlay(
    outputDeviceType: OutputDeviceType,
    onFinish: () -> Unit,
    onLaunchBlindWizard: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val accent = LocalArtworkPalette.current.accent
    var step by remember { mutableIntStateOf(0) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xD805070E))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 22.dp, vertical = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 28.dp,
            borderColor = accent.copy(alpha = 0.45f),
            contentPadding = PaddingValues(22.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "QUICK START · ${step + 1} / 3",
                        color = accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp
                    )
                    Text(
                        text = "Skip",
                        color = GlassClayTokens.TextMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onFinish() }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                AnimatedContent(
                    targetState = step,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "onboardingStep"
                ) { current ->
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        listOf(accent.copy(alpha = 0.34f), accent.copy(alpha = 0.08f))
                                    )
                                )
                                .border(1.5.dp, accent.copy(alpha = 0.55f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            when (current) {
                                0 -> AppIcons.Headphones(color = accent, size = 34.dp)
                                1 -> AppIcons.SpatialOrbits(color = accent, size = 34.dp)
                                else -> AppIcons.EqualizerSliders(color = accent, size = 34.dp)
                            }
                        }

                        val title = when (current) {
                            0 -> "Put On Headphones"
                            1 -> "Move the 3D Sound Orb"
                            else -> "Flip Stereo A/B & Tune Ears"
                        }
                        val body = when (current) {
                            0 -> "ArbitalStar renders true MIT KEMAR binaural HRTF audio in real-time C++20. Earbuds or over-ear headphones isolate left and right ear cues so instruments step outside your head."
                            1 -> "Open 8D Audio from the Wheel to drag music anywhere in 360° azimuth, push it closer or farther, lift it overhead with the altitude rail, or launch Orbit, Dome Flyover & Gyro Lock."
                            else -> "Hold Stereo A/B to compare raw stereo vs. 3D binaural anytime, or launch the Blind 5-Head Setup Wizard to audition hidden 256-tap studio & human HRTF extensions and install the ones your ears prefer."
                        }

                        Text(
                            text = title,
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = body,
                            color = GlassClayTokens.TextSecondary,
                            fontSize = 13.5.sp,
                            lineHeight = 20.sp,
                            textAlign = TextAlign.Center
                        )

                        if (current == 0) {
                            val badgeText = when (outputDeviceType) {
                                OutputDeviceType.WIRED_HEADPHONES -> "Detected: Wired / USB Headphones Ready"
                                OutputDeviceType.BLUETOOTH_A2DP -> "Detected: Bluetooth Headphones Ready"
                                OutputDeviceType.SPEAKER -> "Detected: Phone Speaker (plug in headphones for 3D)"
                                else -> "Detected: External Audio Output"
                            }
                            val badgeColor = if (outputDeviceType.isHeadphones) Color(0xFF10F5A0) else Color(0xFFFFB020)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(badgeColor.copy(alpha = 0.14f))
                                    .border(1.dp, badgeColor.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                                    .padding(horizontal = 14.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = badgeText,
                                    color = badgeColor,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))

                // Step dots
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(3) { idx ->
                        val active = idx == step
                        Box(
                            modifier = Modifier
                                .size(width = if (active) 22.dp else 7.dp, height = 7.dp)
                                .clip(CircleShape)
                                .background(if (active) accent else Color(0x38FFFFFF))
                        )
                    }
                }

                if (step == 2 && onLaunchBlindWizard != null) {
                    ClayButton(
                        onClick = onLaunchBlindWizard,
                        isHighlighted = true,
                        cornerRadius = 16.dp,
                        contentPadding = PaddingValues(vertical = 12.dp, horizontal = 14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Run Blind 5-Head Setup Wizard",
                            color = accent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (step > 0) {
                        ClayButton(
                            onClick = { step-- },
                            cornerRadius = 16.dp,
                            contentPadding = PaddingValues(vertical = 13.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "Back",
                                color = GlassClayTokens.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    ClayButton(
                        onClick = {
                            if (step < 2) step++ else onFinish()
                        },
                        isAccent = true,
                        cornerRadius = 16.dp,
                        contentPadding = PaddingValues(vertical = 13.dp),
                        modifier = Modifier.weight(1.4f)
                    ) {
                        Text(
                            text = if (step < 2) "Next" else "Start Listening",
                            color = GlassClayTokens.TextOnAccent,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }
}
