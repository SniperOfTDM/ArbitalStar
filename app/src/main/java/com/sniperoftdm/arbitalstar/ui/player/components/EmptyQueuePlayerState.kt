// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.player.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.ui.common.AppIcons
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette

@Composable
internal fun EmptyQueuePlayerState(
    isLoading: Boolean,
    showDemoPrompt: Boolean,
    onPlayDemo: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenWheel: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val accent = LocalArtworkPalette.current.accent

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Keep consistent top bar even when empty
        PlayerTopBar(
            qualityInfo = null,
            showQualityBadge = false,
            onOpenLibrary = onOpenLibrary,
            onOpenSettings = onOpenSettings,
            onOpenTrackDetails = onOpenSettings
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 28.dp,
                contentPadding = PaddingValues(28.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    val shape = RoundedCornerShape(24.dp)
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(shape)
                            .background(
                                Brush.linearGradient(
                                    listOf(GlassClayTokens.ClayFocusedTop, GlassClayTokens.ClayFocusedBottom)
                                )
                            )
                            .border(1.dp, accent.copy(alpha = 0.42f), shape),
                        contentAlignment = Alignment.Center
                    ) {
                        AppIcons.MusicNote(color = accent, size = 34.dp)
                    }

                    Text(
                        text = "Nothing Playing",
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Pick a song, album, or playlist from your library to start lossless & 8D spatial playback.",
                        color = GlassClayTokens.TextSecondary,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp
                    )

                    Spacer(Modifier.height(4.dp))

                    if (showDemoPrompt) {
                        ClayButton(
                            onClick = onPlayDemo,
                            enabled = !isLoading,
                            isAccent = true,
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(vertical = 14.dp)
                        ) {
                            AppIcons.SpatialOrbits(color = GlassClayTokens.TextOnAccent, size = 18.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (isLoading) "Preparing 8D Demo..." else "Play 8D Demo Track",
                                color = GlassClayTokens.TextOnAccent,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    ClayButton(
                        onClick = onOpenLibrary,
                        isAccent = !showDemoPrompt,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = if (showDemoPrompt) 12.dp else 14.dp)
                    ) {
                        Text(
                            text = "Browse Library",
                            color = if (showDemoPrompt) GlassClayTokens.TextPrimary else GlassClayTokens.TextOnAccent,
                            fontSize = if (showDemoPrompt) 14.sp else 15.sp,
                            fontWeight = if (showDemoPrompt) FontWeight.SemiBold else FontWeight.Bold
                        )
                    }

                    ClayButton(
                        onClick = onOpenWheel,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 12.dp)
                    ) {
                        Text(
                            text = "Open Navigation Wheel",
                            color = GlassClayTokens.TextSecondary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF090A0F)
@Composable
private fun EmptyQueuePlayerStatePreview() {
    EmptyQueuePlayerState(
        isLoading = false,
        showDemoPrompt = true,
        onPlayDemo = {},
        onOpenLibrary = {},
        onOpenWheel = {},
        onOpenSettings = {}
    )
}
