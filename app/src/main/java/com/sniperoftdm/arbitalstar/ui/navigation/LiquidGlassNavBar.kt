// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.navigation

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.sniperoftdm.arbitalstar.ui.common.AppIcons
import com.sniperoftdm.arbitalstar.ui.common.directionalGlassRim
import com.sniperoftdm.arbitalstar.ui.theme.IosGlassTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette

private data class GlassNavTab(
    val route: String,
    val label: String
)

private val GLASS_NAV_TABS = listOf(
    GlassNavTab(ArbitalRoutes.PLAYER, "Play"),
    GlassNavTab(ArbitalRoutes.LIBRARY, "Library"),
    GlassNavTab(ArbitalRoutes.SPATIAL, "8D"),
    GlassNavTab(ArbitalRoutes.EQUALIZER, "EQ"),
    GlassNavTab(ArbitalRoutes.SETTINGS, "Settings")
)

/**
 * Floating iOS 26 Liquid Glass bottom pill navigation bar (5 tabs: Player, Library, 8D, EQ, Settings).
 * Must be placed as a SIBLING of the layerBackdrop() it refracts (never a child).
 */
@Composable
fun FloatingGlassNavPill(
    currentRoute: String?,
    backdrop: Backdrop?,
    onSelectRoute: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalArtworkPalette.current.accent
    val haptic = LocalHapticFeedback.current
    val selectedIdx = GLASS_NAV_TABS.indexOfFirst { it.route == currentRoute }.coerceAtLeast(0)

    val glassRim = directionalGlassRim(
        topLeft = Color(0x42FFFFFF),
        mid = Color(0x10FFFFFF),
        bottomRight = Color(0x26FFFFFF)
    )
    val containerSurface = if (backdrop != null) {
        Modifier
            .drawBackdrop(
                backdrop = backdrop,
                shape = { CircleShape },
                effects = {
                    vibrancy()
                    blur(14.dp.toPx())
                    lens(14.dp.toPx(), 28.dp.toPx())
                },
                highlight = { Highlight.Default },
                onDrawSurface = { drawRect(Color(0xB812131A)) }
            )
            .border(1.dp, glassRim, CircleShape)
    } else {
        Modifier
            .clip(CircleShape)
            .background(Color(0xE814151D))
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to Color(0x16FFFFFF),
                        0.36f to Color.Transparent
                    )
                )
            )
            .border(1.dp, glassRim, CircleShape)
    }

    // Bottom edge fade extending under the nav bar and behind the system gesture bar
    val bottomEdgeScrim = Modifier.drawBehind {
        val topLead = 26.dp.toPx()
        val bottomExtend = 64.dp.toPx()
        val scrimTop = -topLead
        val scrimH = size.height + topLead + bottomExtend
        drawRect(
            brush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to Color.Transparent,
                    0.38f to Color(0xD8000000),
                    0.75f to Color(0xF5000000),
                    1.0f to Color(0xFF000000)
                ),
                startY = scrimTop,
                endY = scrimTop + scrimH
            ),
            topLeft = Offset(-64.dp.toPx(), scrimTop),
            size = Size(size.width + 128.dp.toPx(), scrimH)
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .then(bottomEdgeScrim)
            .height(60.dp)
            .then(containerSurface)
            .padding(4.dp)
    ) {
        val tabW = maxWidth / GLASS_NAV_TABS.size
        val pillX by animateDpAsState(
            targetValue = tabW * selectedIdx,
            animationSpec = spring(dampingRatio = 0.72f, stiffness = 360f),
            label = "glassNavPillX"
        )

        // Sliding active pill inside the refractive bar
        Box(
            modifier = Modifier
                .offset(x = pillX)
                .width(tabW)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(IosGlassTokens.Selected.copy(alpha = 0.85f))
                .border(0.75.dp, Color.White.copy(alpha = 0.18f), CircleShape)
        )

        Row(modifier = Modifier.fillMaxSize()) {
            GLASS_NAV_TABS.forEachIndexed { idx, tab ->
                val selected = idx == selectedIdx
                val tint = if (selected) accent else IosGlassTokens.TextSubtitle
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (tab.route != currentRoute) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectRoute(tab.route)
                            }
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
                ) {
                    when (tab.route) {
                        ArbitalRoutes.PLAYER -> AppIcons.PlaySolid(color = tint, size = 18.dp)
                        ArbitalRoutes.LIBRARY -> AppIcons.LibraryStacks(color = tint, size = 18.dp)
                        ArbitalRoutes.SPATIAL -> AppIcons.SpatialOrbits(color = tint, size = 19.dp)
                        ArbitalRoutes.EQUALIZER -> AppIcons.EqualizerSliders(color = tint, size = 18.dp)
                        else -> AppIcons.SettingsGear(color = tint, size = 18.dp)
                    }
                    Text(
                        text = tab.label,
                        color = if (selected) IosGlassTokens.TextPrimary else IosGlassTokens.TextSecondary,
                        fontSize = 10.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
