// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.spatial.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.ui.common.AppIcons
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.theme.ArbitalDisplayFont
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens

@Composable
internal fun SpatialTopBar(
    isHrtfEnabled: Boolean,
    isHeadphones: Boolean,
    allowSpeakerPreview: Boolean,
    activeExternalName: String?,
    accent: Color,
    onSelectHrtf: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (isHrtfEnabled) accent else GlassClayTokens.TextMuted)
                )
                Text(
                    text = "8D Audio",
                    color = GlassClayTokens.TextPrimary,
                    fontFamily = ArbitalDisplayFont,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.5).sp
                )
            }
            val isEffectivelyActive = isHrtfEnabled && (isHeadphones || allowSpeakerPreview)
            Text(
                text = when {
                    !isHrtfEnabled -> "STEREO BYPASS"
                    isHeadphones -> activeExternalName?.uppercase() ?: "MIT KEMAR DF-EQ"
                    allowSpeakerPreview -> "SPEAKER PREVIEW · HRTF ON"
                    else -> "HRTF PAUSED · CONNECT HEADPHONES"
                },
                color = if (isEffectivelyActive) accent.copy(alpha = 0.88f) else GlassClayTokens.TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp
            )
        }

        StereoHrtfToggle(
            isHrtf = isHrtfEnabled,
            accent = accent,
            onSelectHrtf = onSelectHrtf
        )
    }
}

@Composable
internal fun HeadphoneWarningBanner(
    visible: Boolean,
    allowSpeakerPreview: Boolean,
    accent: Color,
    onToggleSpeakerPreview: () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(220)) + expandVertically(),
        exit = fadeOut(tween(180)) + shrinkVertically()
    ) {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 16.dp,
            backgroundColor = accent.copy(alpha = if (allowSpeakerPreview) 0.14f else 0.08f),
            borderColor = accent.copy(alpha = if (allowSpeakerPreview) 0.48f else 0.30f),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AppIcons.Headphones(color = accent, size = 18.dp)
                Text(
                    text = if (allowSpeakerPreview) {
                        "Speaker preview active (best on headphones)"
                    } else {
                        "HRTF paused on speaker · plug in headphones"
                    },
                    color = GlassClayTokens.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                ClayButton(
                    onClick = onToggleSpeakerPreview,
                    isAccent = allowSpeakerPreview,
                    cornerRadius = 999.dp,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = if (allowSpeakerPreview) "Preview ON" else "Preview",
                        color = if (allowSpeakerPreview) GlassClayTokens.TextOnAccent else GlassClayTokens.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
internal fun StereoHrtfToggle(
    isHrtf: Boolean,
    accent: Color,
    onSelectHrtf: (Boolean) -> Unit
) {
    val pillShape = RoundedCornerShape(999.dp)
    val slideFraction by animateFloatAsState(
        targetValue = if (isHrtf) 1f else 0f,
        animationSpec = spring(stiffness = 360f, dampingRatio = 0.72f),
        label = "stereoHrtfSlide"
    )

    BoxWithConstraints(
        modifier = Modifier
            .width(156.dp)
            .height(40.dp)
            .clip(pillShape)
            .background(Color(0x0FFFFFFF))
            .border(1.dp, GlassClayTokens.GlassBorder, pillShape)
            .padding(4.dp)
    ) {
        val halfWidth = maxWidth / 2f

        Box(
            modifier = Modifier
                .width(halfWidth)
                .fillMaxHeight()
                .graphicsLayer {
                    translationX = slideFraction * halfWidth.toPx()
                }
                .clip(pillShape)
                .background(
                    Brush.linearGradient(
                        listOf(accent.copy(alpha = 0.34f), accent.copy(alpha = 0.14f))
                    )
                )
                .border(1.dp, accent.copy(alpha = 0.48f), pillShape)
        )

        Row(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(pillShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onSelectHrtf(false) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Stereo",
                    color = if (!isHrtf) GlassClayTokens.TextPrimary else GlassClayTokens.TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(pillShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onSelectHrtf(true) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "HRTF",
                    color = if (isHrtf) GlassClayTokens.TextPrimary else GlassClayTokens.TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF090A0F)
@Composable
private fun SpatialTopBarPreview() {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(16.dp)) {
        SpatialTopBar(
            isHrtfEnabled = true,
            isHeadphones = true,
            allowSpeakerPreview = false,
            activeExternalName = null,
            accent = Color(0xFFEAB884),
            onSelectHrtf = {}
        )
        HeadphoneWarningBanner(
            visible = true,
            allowSpeakerPreview = false,
            accent = Color(0xFFEAB884),
            onToggleSpeakerPreview = {}
        )
    }
}
