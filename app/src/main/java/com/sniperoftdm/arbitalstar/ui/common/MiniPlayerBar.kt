// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.common

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.sniperoftdm.arbitalstar.app.ArtworkLoader
import com.sniperoftdm.arbitalstar.app.LiquidGlassNavStyle
import com.sniperoftdm.arbitalstar.app.UiThemeStyle
import com.sniperoftdm.arbitalstar.library.model.Track
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette
import com.sniperoftdm.arbitalstar.ui.theme.LocalLiquidGlassNavStyle
import com.sniperoftdm.arbitalstar.ui.theme.LocalReducedGlassEffects
import com.sniperoftdm.arbitalstar.ui.theme.LocalScreenBackdrop
import com.sniperoftdm.arbitalstar.ui.theme.LocalUiThemeStyle

/**
 * Animated 3-bar equalizer indicator shown on the currently playing song row and wheel mini-bar.
 */
@Composable
fun PlayingBarsIndicator(
    isPlaying: Boolean,
    color: Color = LocalArtworkPalette.current.accent,
    modifier: Modifier = Modifier.size(width = 16.dp, height = 14.dp)
) {
    val infinite = rememberInfiniteTransition(label = "eqBars")
    val b1 by infinite.animateFloat(
        initialValue = 0.28f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse),
        label = "bar1"
    )
    val b2 by infinite.animateFloat(
        initialValue = 0.95f,
        targetValue = 0.30f,
        animationSpec = infiniteRepeatable(tween(530), RepeatMode.Reverse),
        label = "bar2"
    )
    val b3 by infinite.animateFloat(
        initialValue = 0.40f,
        targetValue = 0.90f,
        animationSpec = infiniteRepeatable(tween(470), RepeatMode.Reverse),
        label = "bar3"
    )

    Canvas(modifier = modifier) {
        val barW = size.width / 5f
        val gap = barW
        val levels = if (isPlaying) floatArrayOf(b1, b2, b3) else floatArrayOf(0.35f, 0.45f, 0.30f)
        levels.forEachIndexed { idx, frac ->
            val h = size.height * frac
            val x = idx * (barW + gap)
            drawRoundRect(
                color = color,
                topLeft = Offset(x, size.height - h),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
        }
    }
}

/**
 * Compact persistent frosted-glass transport strip shown on Spatial, Equalizer, and Library
 * so playback can be controlled continuously while adjusting DSP or browsing.
 */
@Composable
fun MiniPlayerBar(
    track: Track?,
    isPlaying: Boolean,
    artworkLoader: ArtworkLoader,
    onBack: () -> Unit,
    onOpenPlayer: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPlayDemo: () -> Unit,
    showDemoPrompt: Boolean = false,
    modifier: Modifier = Modifier
) {
    val accent = LocalArtworkPalette.current.accent
    val isLiquid = LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS
    val hasBottomPillBar = isLiquid && LocalLiquidGlassNavStyle.current == LiquidGlassNavStyle.GLASS_PILL_BAR
    val screenBackdrop = if (LocalReducedGlassEffects.current) null else LocalScreenBackdrop.current
    val morphProgress by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = tween(180),
        label = "miniPlayMorph"
    )

    // Continuous non-clickable bottom scrim behind the Mini-Player (and 5-tab Nav Bar + gesture bar when dual dock is active)
    val dockScrim = Modifier.drawBehind {
        val topLead = 42.dp.toPx()
        val bottomExtend = if (hasBottomPillBar) 168.dp.toPx() else 64.dp.toPx()
        val scrimTop = -topLead
        val scrimHeight = size.height + topLead + bottomExtend
        val baseDark = if (isLiquid) Color(0xFF000000) else Color(0xFF090A0F)
        drawRect(
            brush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to Color.Transparent,
                    0.26f to baseDark.copy(alpha = 0.88f),
                    0.50f to baseDark.copy(alpha = 0.96f),
                    1.0f to baseDark
                ),
                startY = scrimTop,
                endY = scrimTop + scrimHeight
            ),
            topLeft = Offset(-64.dp.toPx(), scrimTop),
            size = androidx.compose.ui.geometry.Size(size.width + 128.dp.toPx(), scrimHeight)
        )
    }
    val containerModifier = if (hasBottomPillBar) {
        modifier.padding(bottom = 72.dp).fillMaxWidth().then(dockScrim)
    } else {
        modifier.fillMaxWidth().then(dockScrim)
    }

    val miniContent: @Composable BoxScope.() -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            if (!hasBottomPillBar) {
                ClayCircleButton(
                    onClick = onBack,
                    size = 34.dp,
                    contentDescription = "Back"
                ) {
                    AppIcons.ChevronLeft(color = GlassClayTokens.TextPrimary, size = 16.dp)
                }
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = if (track != null || !showDemoPrompt) onOpenPlayer else onPlayDemo
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TrackArtworkBox(
                    track = track,
                    artworkLoader = artworkLoader,
                    modifier = Modifier.size(36.dp),
                    shape = RoundedCornerShape(11.dp)
                ) {
                    if (track != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0x66050A16)),
                            contentAlignment = Alignment.Center
                        ) {
                            PlayingBarsIndicator(
                                isPlaying = isPlaying,
                                color = accent,
                                modifier = Modifier.size(width = 14.dp, height = 12.dp)
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track?.title ?: if (showDemoPrompt) "Tap for 8D Demo Track" else "Nothing Playing",
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = track?.artistName ?: if (showDemoPrompt) {
                            "No track loaded · 1-tap showcase"
                        } else {
                            "Pick a track from your library"
                        },
                        color = if (track != null || !showDemoPrompt) GlassClayTokens.TextSecondary else accent,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            val onAccentInk = com.sniperoftdm.arbitalstar.ui.theme.adaptiveOnAccentColor(accent)
            if (track != null) {
                ClayCircleButton(
                    onClick = onTogglePlay,
                    size = 38.dp,
                    isAccent = true,
                    contentDescription = if (isPlaying) "Pause" else "Play"
                ) {
                    AppIcons.PlayPauseMorph(
                        progress = morphProgress,
                        color = onAccentInk,
                        modifier = Modifier.size(18.dp)
                    )
                }

                ClayCircleButton(
                    onClick = onNext,
                    size = 34.dp,
                    contentDescription = "Next track"
                ) {
                    AppIcons.Next(color = GlassClayTokens.TextPrimary, size = 16.dp)
                }
            } else if (showDemoPrompt) {
                ClayButton(
                    onClick = onPlayDemo,
                    isAccent = true,
                    cornerRadius = 999.dp,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = "Demo",
                        color = onAccentInk,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    if (isLiquid && screenBackdrop != null) {
        val pillShape = RoundedCornerShape(999.dp)
        Box(
            modifier = containerModifier
                .drawBackdrop(
                    backdrop = screenBackdrop,
                    shape = { pillShape },
                    effects = {
                        vibrancy()
                        blur(16.dp.toPx())
                        lens(12.dp.toPx(), 24.dp.toPx())
                    },
                    highlight = { Highlight.Default },
                    onDrawSurface = { drawRect(Color(0xD80D0E14)) }
                )
                .border(
                    width = 1.dp,
                    brush = directionalGlassRim(
                        topLeft = Color(0x42FFFFFF),
                        mid = Color(0x10FFFFFF),
                        bottomRight = Color(0x24FFFFFF)
                    ),
                    shape = pillShape
                )
                .padding(horizontal = 12.dp, vertical = 8.dp),
            content = miniContent
        )
    } else {
        val dockShape = RoundedCornerShape(if (isLiquid) 999.dp else 22.dp)
        val dockRim = if (isLiquid) {
            directionalGlassRim(
                topLeft = Color(0x40FFFFFF),
                mid = Color(0x10FFFFFF),
                bottomRight = Color(0x22FFFFFF)
            )
        } else if (isPlaying) {
            directionalGlassRim(
                topLeft = Color(0x4AF4D8B8),
                mid = Color(0x14FFFFFF),
                bottomRight = Color(0x26EAB884)
            )
        } else {
            directionalGlassRim()
        }
        Box(
            modifier = containerModifier
                .clip(dockShape)
                .background(if (isLiquid) Color(0xE6111219) else Color(0xFA0D0E14))
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0x14FFFFFF),
                            0.35f to Color.Transparent
                        )
                    )
                )
                .border(width = 1.dp, brush = dockRim, shape = dockShape)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            content = miniContent
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF090A0F)
@Composable
private fun PlayingBarsIndicatorPreview() {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(12.dp)) {
        PlayingBarsIndicator(isPlaying = true)
        PlayingBarsIndicator(isPlaying = false)
    }
}
