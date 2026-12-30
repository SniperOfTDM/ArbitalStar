// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.common

import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.app.UiThemeStyle
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.IosGlassTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette
import com.sniperoftdm.arbitalstar.ui.theme.LocalReducedGlassEffects
import com.sniperoftdm.arbitalstar.ui.theme.LocalUiThemeStyle
import com.sniperoftdm.arbitalstar.ui.theme.TrackArtworkPalette
import kotlin.math.PI
import kotlin.math.sin

/**
 * Full-bleed blurred gradient background layer with drifting ambient orbs.
 * Applies Modifier.blur only on API 31+ (RenderEffect); uses darker translucent fallback below.
 */
@Composable
fun AmbientGradientBackground(
    modifier: Modifier = Modifier,
    palette: TrackArtworkPalette = LocalArtworkPalette.current,
    accentGlow: Boolean = true
) {
    if (LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(IosGlassTokens.Bg)
        )
        return
    }
    val reducedEffects = LocalReducedGlassEffects.current
    val phase = if (reducedEffects) {
        0f
    } else {
        val infinite = rememberInfiniteTransition(label = "ambientOrbs")
        val animated by infinite.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 20_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "orbPhase"
        )
        animated
    }

    val blurModifier = if (!reducedEffects && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Modifier.blur(54.dp)
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(GlassClayTokens.BgDeep)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .then(blurModifier)
        ) {
            val w = size.width
            val h = size.height
            val dx1 = sin(phase) * w * 0.08f
            val dy1 = sin(phase * 0.8f + 1f) * h * 0.06f
            val dx2 = sin(phase * 0.9f + 2.4f) * w * 0.09f
            val dy2 = sin(phase * 0.7f + 0.5f) * h * 0.05f
            val dx3 = sin(phase * 0.6f + 4.1f) * w * 0.07f
            val dy3 = sin(phase * 1.1f + 3.2f) * h * 0.07f

            val orbAlpha = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 0.72f else 0.42f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(palette.orb1.copy(alpha = orbAlpha), Color.Transparent),
                    center = Offset(w * 0.12f + dx1, h * 0.14f + dy1),
                    radius = w * 0.68f
                ),
                radius = w * 0.68f,
                center = Offset(w * 0.12f + dx1, h * 0.14f + dy1)
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(palette.orb2.copy(alpha = orbAlpha * 0.9f), Color.Transparent),
                    center = Offset(w * 0.88f + dx2, h * 0.78f + dy2),
                    radius = w * 0.64f
                ),
                radius = w * 0.64f,
                center = Offset(w * 0.88f + dx2, h * 0.78f + dy2)
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(palette.orb3.copy(alpha = orbAlpha * 0.85f), Color.Transparent),
                    center = Offset(w * 0.48f + dx3, h * 0.46f + dy3),
                    radius = w * 0.56f
                ),
                radius = w * 0.56f,
                center = Offset(w * 0.48f + dx3, h * 0.46f + dy3)
            )

            if (accentGlow) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(palette.accent.copy(alpha = 0.14f), Color.Transparent),
                        center = Offset(w * 0.78f, h * 0.42f),
                        radius = w * 0.50f
                    ),
                    radius = w * 0.50f,
                    center = Offset(w * 0.78f, h * 0.42f)
                )
            }
        }

        // Dark frosted glass legibility vignette
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0x66060910),
                            0.38f to Color(0x38060910),
                            0.76f to Color(0x9E060910),
                            1.0f to Color(0xDB05080E)
                        )
                    )
                )
        )
    }
}

/**
 * Directional glass specular rim (top-left catch light -> subtle mid -> soft bottom-right bounce).
 */
fun directionalGlassRim(
    topLeft: Color = Color(0x38FFFFFF),
    mid: Color = Color(0x0FFFFFFF),
    bottomRight: Color = Color(0x20FFFFFF)
): Brush = Brush.linearGradient(
    colorStops = arrayOf(
        0.0f to topLeft,
        0.48f to mid,
        1.0f to bottomRight
    )
)

/**
 * Reusable frosted glass container with directional specular rim and soft inner top sheen.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = GlassClayTokens.RadiusLg,
    backgroundColor: Color = GlassClayTokens.GlassBg,
    borderColor: Color = GlassClayTokens.GlassBorder,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable BoxScope.() -> Unit
) {
    if (LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS) {
        val iosRadius = if (cornerRadius >= 20.dp) IosGlassTokens.CardRadius else cornerRadius
        val iosShape = RoundedCornerShape(iosRadius)
        val iosBg = if (backgroundColor == GlassClayTokens.GlassBg || backgroundColor == GlassClayTokens.GlassBgSubtle) {
            Color(0xD815161D)
        } else {
            backgroundColor
        }
        val iosRim = if (borderColor == GlassClayTokens.GlassBorder) {
            directionalGlassRim()
        } else {
            directionalGlassRim(
                topLeft = borderColor.copy(alpha = 0.72f),
                mid = borderColor.copy(alpha = 0.22f),
                bottomRight = borderColor.copy(alpha = 0.42f)
            )
        }
        Box(
            modifier = modifier
                .clip(iosShape)
                .background(iosBg)
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0x14FFFFFF),
                            0.26f to Color.Transparent,
                            1.0f to Color(0x1A000000)
                        )
                    )
                )
                .border(width = 1.dp, brush = iosRim, shape = iosShape)
                .padding(contentPadding),
            content = content
        )
        return
    }
    val shape = RoundedCornerShape(cornerRadius)
    val resolvedBg = if (backgroundColor == GlassClayTokens.GlassBg || backgroundColor == GlassClayTokens.GlassBgSubtle) {
        Color(0xDE161822)
    } else {
        backgroundColor
    }
    val rimBrush: Brush = if (borderColor == GlassClayTokens.GlassBorder) {
        directionalGlassRim()
    } else {
        directionalGlassRim(
            topLeft = borderColor.copy(alpha = 0.75f),
            mid = borderColor.copy(alpha = 0.24f),
            bottomRight = borderColor.copy(alpha = 0.45f)
        )
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(resolvedBg)
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to Color(0x16FFFFFF),
                        0.24f to Color.Transparent,
                        0.82f to Color.Transparent,
                        1.0f to Color(0x38000000)
                    )
                )
            )
            .border(width = 1.dp, brush = rimBrush, shape = shape)
            .padding(contentPadding),
        content = content
    )
}

/**
 * Floating glass pill toast banner used for non-intrusive feedback (e.g. Library actions).
 */
@Composable
fun GlassToastPill(
    message: String,
    modifier: Modifier = Modifier
) {
    val accent = LocalArtworkPalette.current.accent
    val shape = RoundedCornerShape(999.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(Color(0xCC0E1420))
            .border(1.dp, accent.copy(alpha = 0.42f), shape)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(accent)
        )
        Text(
            text = message,
            color = GlassClayTokens.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

/**
 * Formats milliseconds into m:ss or h:mm:ss.
 */
fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, mins, secs)
    } else {
        "%d:%02d".format(mins, secs)
    }
}
