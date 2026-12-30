// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.common

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sniperoftdm.arbitalstar.app.UiThemeStyle
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.IosGlassTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette
import com.sniperoftdm.arbitalstar.ui.theme.LocalScreenBackdrop
import com.sniperoftdm.arbitalstar.ui.theme.LocalUiThemeStyle

/**
 * Reusable inflated claymorphic button with layered drop shadow, inner specular highlight,
 * and spring press feedback.
 */
@Composable
fun ClayButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isAccent: Boolean = false,
    isHighlighted: Boolean = false,
    isGhost: Boolean = false,
    cornerRadius: Dp = 18.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    content: @Composable RowScope.() -> Unit
) {
    val accent = LocalArtworkPalette.current.accent
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    if (LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS) {
        val iosScale by animateFloatAsState(
            targetValue = if (pressed && enabled) 1.04f else 1f,
            animationSpec = spring(dampingRatio = 0.55f, stiffness = 500f),
            label = "iosBtnScale"
        )
        val iosShape = RoundedCornerShape(cornerRadius)
        val iosBg = when {
            isAccent -> accent
            isHighlighted -> IosGlassTokens.Selected
            pressed -> IosGlassTokens.Selected
            isGhost -> Color.Transparent
            else -> IosGlassTokens.Raised
        }
        Row(
            modifier = modifier
                .graphicsLayer {
                    scaleX = iosScale
                    scaleY = iosScale
                    alpha = if (enabled) 1f else 0.45f
                }
                .clip(iosShape)
                .background(iosBg)
                .border(
                    width = 0.75.dp,
                    color = if (isAccent) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f),
                    shape = iosShape
                )
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick
                )
                .padding(contentPadding),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
        return
    }
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.96f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.7f),
        label = "clayBtnScale"
    )
    val shape = RoundedCornerShape(cornerRadius)

    // Three tiers only: matte ivory primary, smoked glass secondary, ghost outline
    val fillBrush: Brush = when {
        isAccent -> Brush.linearGradient(listOf(Color(0xFFF4D8B8), Color(0xFFD29E6E)))
        isGhost -> androidx.compose.ui.graphics.SolidColor(Color.Transparent)
        pressed -> androidx.compose.ui.graphics.SolidColor(Color(0xF0171923))
        isHighlighted -> androidx.compose.ui.graphics.SolidColor(Color(0xF02A2D3E))
        else -> androidx.compose.ui.graphics.SolidColor(Color(0xF01E202C))
    }
    val borderBrush: Brush = when {
        isAccent -> Brush.verticalGradient(listOf(Color(0x66FFFFFF), Color(0x14FFFFFF)))
        isGhost -> androidx.compose.ui.graphics.SolidColor(Color(0x57EAB884))
        isHighlighted -> androidx.compose.ui.graphics.SolidColor(Color(0x8CEAB884))
        else -> Brush.verticalGradient(listOf(Color(0x2EFFFFFF), Color(0x14FFFFFF)))
    }

    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.45f
            }
            .clip(shape)
            .background(fillBrush)
            .border(1.dp, borderBrush, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
            .padding(contentPadding),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

/**
 * Circular claymorphic icon button (used for transport controls, back button, etc.).
 */
@Composable
fun ClayCircleButton(
    onClick: () -> Unit,
    size: Dp,
    modifier: Modifier = Modifier,
    isAccent: Boolean = false,
    isActive: Boolean = false,
    enabled: Boolean = true,
    contentDescription: String? = null,
    content: @Composable BoxScope.() -> Unit
) {
    if (LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS) {
        LiquidGlassCircleButton(
            onClick = onClick,
            size = size,
            backdrop = LocalScreenBackdrop.current,
            modifier = modifier,
            isAccent = isAccent,
            isActive = isActive,
            enabled = enabled,
            contentDescription = contentDescription,
            content = content
        )
        return
    }
    val accent = LocalArtworkPalette.current.accent
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.92f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.6f),
        label = "clayCircleScale"
    )

    val bgBrush: Brush = when {
        isAccent -> Brush.linearGradient(listOf(Color(0xFFF4D8B8), Color(0xFFD29E6E)))
        pressed -> androidx.compose.ui.graphics.SolidColor(Color(0xF0171923))
        else -> androidx.compose.ui.graphics.SolidColor(Color(0xF01E202C))
    }

    val borderBrush: Brush = when {
        isAccent -> Brush.verticalGradient(listOf(Color(0x66FFFFFF), Color(0x14FFFFFF)))
        isActive -> androidx.compose.ui.graphics.SolidColor(Color(0x8CEAB884))
        else -> Brush.verticalGradient(listOf(Color(0x2EFFFFFF), Color(0x14FFFFFF)))
    }

    Box(
        modifier = modifier
            .size(size)
            .semantics {
                if (contentDescription != null) {
                    this.contentDescription = contentDescription
                }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.45f
            }
            .clip(CircleShape)
            .background(bgBrush)
            .border(1.dp, borderBrush, CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        content()
        if (isActive && !isAccent) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 5.dp)
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF090A0F)
@Composable
private fun ClayButtonsPreview() {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(12.dp)) {
        ClayButton(onClick = {}, isAccent = true) {
            Text("Primary", color = Color(0xFF1A130D))
        }
        ClayButton(onClick = {}) {
            Text("Secondary", color = GlassClayTokens.TextPrimary)
        }
        ClayCircleButton(onClick = {}, size = 44.dp, isActive = true) {
            Text("+", color = GlassClayTokens.TextPrimary)
        }
    }
}
