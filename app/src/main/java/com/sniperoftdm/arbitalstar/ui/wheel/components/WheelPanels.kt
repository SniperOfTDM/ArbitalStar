// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.wheel.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.sniperoftdm.arbitalstar.app.ArtworkLoader
import com.sniperoftdm.arbitalstar.library.model.Track
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.common.PlayingBarsIndicator
import com.sniperoftdm.arbitalstar.ui.common.TrackArtworkBox
import com.sniperoftdm.arbitalstar.ui.common.directionalGlassRim
import com.sniperoftdm.arbitalstar.ui.theme.ArbitalDisplayFont
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.wheel.WHEEL_ITEMS
import com.sniperoftdm.arbitalstar.ui.wheel.WheelMenuItem
import com.sniperoftdm.arbitalstar.ui.wheel.WheelPhysics

@Composable
internal fun WheelNowPlayingBar(
    trackTitle: String,
    artistName: String?,
    track: Track?,
    isPlaying: Boolean,
    artworkLoader: ArtworkLoader,
    accent: Color,
    isLiquidGlass: Boolean = false,
    backdrop: Backdrop? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val barContent: @Composable BoxScope.() -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TrackArtworkBox(
                track = track,
                artworkLoader = artworkLoader,
                modifier = Modifier.size(36.dp),
                shape = RoundedCornerShape(12.dp)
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
                            color = Color.White,
                            modifier = Modifier.size(width = 14.dp, height = 12.dp)
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "NOW PLAYING",
                    color = accent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = GlassClayTokens.TextPrimary)) {
                            append(trackTitle)
                        }
                        if (!artistName.isNullOrBlank()) {
                            withStyle(SpanStyle(fontWeight = FontWeight.Normal, color = GlassClayTokens.TextSecondary)) {
                                append(" · $artistName")
                            }
                        }
                    },
                    fontSize = 13.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // "Menu" pill
            val pillShape = RoundedCornerShape(999.dp)
            Row(
                modifier = Modifier
                    .clip(pillShape)
                    .background(Color(0x14FFFFFF))
                    .border(1.dp, Color(0x1FFFFFFF), pillShape)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Text(
                    text = "Menu",
                    color = GlassClayTokens.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }

    if (isLiquidGlass && backdrop != null) {
        val barShape = RoundedCornerShape(999.dp)
        Box(
            modifier = modifier
                .fillMaxWidth()
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { barShape },
                    effects = {
                        vibrancy()
                        blur(12.dp.toPx())
                        lens(12.dp.toPx(), 24.dp.toPx())
                    },
                    highlight = { Highlight.Default },
                    onDrawSurface = { drawRect(Color(0xB814161F)) }
                )
                .border(
                    width = 1.dp,
                    brush = directionalGlassRim(
                        topLeft = Color(0x42FFFFFF),
                        mid = Color(0x10FFFFFF),
                        bottomRight = Color(0x24FFFFFF)
                    ),
                    shape = barShape
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick
                )
                .padding(horizontal = 14.dp, vertical = 7.dp),
            content = barContent
        )
    } else {
        GlassCard(
            modifier = modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick
                ),
            cornerRadius = if (isLiquidGlass) 999.dp else 22.dp,
            backgroundColor = if (isLiquidGlass) Color(0xD814161F) else Color(0xE01A1C28),
            borderColor = GlassClayTokens.GlassBorder,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp),
            content = barContent
        )
    }
}

@Composable
internal fun WheelInfoPanel(
    item: WheelMenuItem,
    isFastScrolling: Boolean,
    slideDirection: Int,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val fastAlpha by animateFloatAsState(
        targetValue = if (isFastScrolling) 0f else 1f,
        animationSpec = tween(WheelPhysics.TEXT_TRANSITION_MS),
        label = "infoFastAlpha"
    )
    val titleAlpha by animateFloatAsState(
        targetValue = if (isFastScrolling) 0.34f else 1f,
        animationSpec = tween(WheelPhysics.TEXT_TRANSITION_MS),
        label = "infoTitleAlpha"
    )
    val accentLineScale by animateFloatAsState(
        targetValue = if (isFastScrolling) 0.55f else 1f,
        animationSpec = tween(WheelPhysics.TEXT_TRANSITION_MS),
        label = "accentLineScale"
    )

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center
    ) {
        // Accent pill bar
        Box(
            modifier = Modifier
                .width(24.dp)
                .height(3.dp)
                .graphicsLayer {
                    scaleX = accentLineScale
                    alpha = 0.2f + 0.8f * fastAlpha
                }
                .clip(RoundedCornerShape(999.dp))
                .background(accent)
        )

        Spacer(Modifier.height(14.dp))

        // Flexible min-height stack for smooth ~150ms crossfade + slide without clipping at 1.3x font scale
        Box(modifier = Modifier.heightIn(min = 124.dp)) {
            AnimatedContent(
                targetState = item,
                transitionSpec = {
                    val enterY = if (slideDirection >= 0) 24 else -24
                    (fadeIn(tween(WheelPhysics.TEXT_TRANSITION_MS)) +
                        slideInVertically(tween(WheelPhysics.TEXT_TRANSITION_MS)) { enterY }) togetherWith
                        (fadeOut(tween(WheelPhysics.TEXT_TRANSITION_MS)) +
                            slideOutVertically(tween(WheelPhysics.TEXT_TRANSITION_MS)) { -enterY })
                },
                label = "wheelLeftInfo"
            ) { current ->
                Column {
                    Text(
                        text = current.name,
                        color = GlassClayTokens.TextPrimary,
                        fontFamily = ArbitalDisplayFont,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.7).sp,
                        lineHeight = 35.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.graphicsLayer { alpha = titleAlpha }
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = current.description,
                        color = Color(0xFFA6A3B4),
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.graphicsLayer {
                            alpha = fastAlpha
                            translationY = (1f - fastAlpha) * 14f
                        }
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF090A0F)
@Composable
private fun WheelInfoPanelPreview() {
    WheelInfoPanel(
        item = WHEEL_ITEMS.first(),
        isFastScrolling = false,
        slideDirection = 1,
        accent = Color(0xFFEAB884),
        modifier = Modifier.padding(16.dp)
    )
}
