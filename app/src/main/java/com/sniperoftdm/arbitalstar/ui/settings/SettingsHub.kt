// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.settings

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.app.UiThemeStyle
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette
import com.sniperoftdm.arbitalstar.ui.theme.LocalUiThemeStyle
import com.sniperoftdm.arbitalstar.ui.theme.onAccentContentColor

/** Every Settings sub-screen. The hub is the landing page. */
internal enum class SettingsPage(val title: String, val subtitle: String) {
    HUB("Settings", "ArbitalStar · Audio & Visual Engine"),
    SOUND("Sound & DSP", "Varispeed, balance, normalization and glaze"),
    HRTF("3D HRTF & Ears", "Head models, extensions and ear tests"),
    LOOK("Look & Wheel", "Theme, playing bar, quality badge and wheel colors"),
    LIBRARY("Library & Cache", "Lyrics, track bars and short clip filter"),
    SLEEP("Sleep Timer", "Auto-pause with a gentle fade-out"),
    UPDATES("Updates & Guide", "App updates and the spatial quick guide")
}

internal enum class QuickToggleGlyph {
    THEME_STYLE,
    GAPLESS,
    NORMALIZE,
    GLAZE,
    QUALITY_BADGE,
    SLEEP_TIMER
}

internal data class QuickToggleModel(
    val label: String,
    val status: String,
    val active: Boolean,
    val glyph: QuickToggleGlyph,
    val isModeSwitch: Boolean = false,
    val onClick: () -> Unit
)

internal enum class BentoTone(
    val top: Color,
    val bottom: Color,
    val rim: Color,
    val topRim: Color
) {
    COBALT(Color(0xA62C3A66), Color(0xDB141A30), Color(0x309AB6FF), Color(0x4DBED2FF)),
    VIOLET(Color(0x9E543070), Color(0xE01C122C), Color(0x2ECDA8F5), Color(0x47E2C6FF)),
    TEAL(Color(0x9E2A5262), Color(0xE012222C), Color(0x2E9CDCF2), Color(0x47BEEBFC)),
    UMBER(Color(0x9E6C4426), Color(0xE0261810), Color(0x33F2BE8C), Color(0x4DFCD8B2))
}

internal data class BentoModel(
    val title: String,
    val summary: String,
    val tone: BentoTone,
    val watermark: @Composable (Color) -> Unit,
    val onClick: () -> Unit
)

private val HubInk = Color(0xFF1A130D)

@Composable
internal fun QuickToggleTile(
    model: QuickToggleModel,
    modifier: Modifier = Modifier
) {
    val isLiquid = LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS
    val accent = LocalArtworkPalette.current.accent
    val isPill = model.active || model.isModeSwitch
    val radius by animateDpAsState(
        targetValue = if (isPill) 32.dp else 18.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f),
        label = "quickToggleRadius"
    )
    val shape = RoundedCornerShape(radius)

    val fill: Brush
    val rim: Brush
    val titleColor: Color
    val statusColor: Color
    val iconColor: Color

    if (isLiquid) {
        when {
            model.isModeSwitch || model.active -> {
                // Frosted OLED dark translucent glass pill accented by the active theme color
                fill = Brush.linearGradient(
                    listOf(
                        accent.copy(alpha = 0.22f),
                        Color(0xD814161F),
                        Color(0xE00C0D13)
                    )
                )
                rim = Brush.linearGradient(
                    colorStops = arrayOf(
                        0.0f to accent.copy(alpha = 0.72f),
                        0.48f to Color(0x14FFFFFF),
                        1.0f to accent.copy(alpha = 0.30f)
                    )
                )
                titleColor = Color(0xFFF5F7FF)
                statusColor = accent
                iconColor = accent
            }
            else -> {
                fill = Brush.linearGradient(listOf(Color(0xD414151C), Color(0xDC0E0F14)))
                rim = Brush.linearGradient(
                    colorStops = arrayOf(
                        0.0f to Color(0x36FFFFFF),
                        0.48f to Color(0x0EFFFFFF),
                        1.0f to Color(0x1EFFFFFF)
                    )
                )
                titleColor = Color(0xFFF4F2FA)
                statusColor = Color(0xFF98989F)
                iconColor = Color(0xFF98989F)
            }
        }
    } else {
        when {
            model.isModeSwitch && !model.active -> {
                // Active neutral-warm mode indicator for Glass-Clay (never reads like an "Off" toggle)
                fill = Brush.linearGradient(listOf(Color(0xEB2A2422), Color(0xEB1D1A1E)))
                rim = Brush.linearGradient(
                    colorStops = arrayOf(
                        0.0f to Color(0x66F4D8B8),
                        0.48f to Color(0x1AFFFFFF),
                        1.0f to Color(0x2EEAB884)
                    )
                )
                titleColor = Color(0xFFF4F2FA)
                statusColor = Color(0xFFF2CFA7)
                iconColor = Color(0xFFF4D8B8)
            }
            model.isModeSwitch && model.active -> {
                fill = Brush.linearGradient(listOf(Color(0xEB1F2B3E), Color(0xEB151D2B)))
                rim = Brush.linearGradient(
                    colorStops = arrayOf(
                        0.0f to Color(0x709CCBFF),
                        0.48f to Color(0x1AFFFFFF),
                        1.0f to Color(0x335FA2FF)
                    )
                )
                titleColor = Color(0xFFF4F2FA)
                statusColor = Color(0xFFAAD2FF)
                iconColor = Color(0xFFAAD2FF)
            }
            model.active -> {
                fill = Brush.linearGradient(listOf(Color(0xFFF4D8B8), Color(0xFFD29E6E)))
                rim = Brush.linearGradient(
                    colorStops = arrayOf(
                        0.0f to Color(0x88FFFFFF),
                        0.5f to Color(0x20FFFFFF),
                        1.0f to Color(0x38FFFFFF)
                    )
                )
                titleColor = HubInk
                statusColor = HubInk.copy(alpha = 0.72f)
                iconColor = HubInk
            }
            else -> {
                fill = Brush.linearGradient(listOf(Color(0xDE1B1C26), Color(0xE414151E)))
                rim = Brush.linearGradient(
                    colorStops = arrayOf(
                        0.0f to Color(0x38FFFFFF),
                        0.48f to Color(0x0FFFFFFF),
                        1.0f to Color(0x20FFFFFF)
                    )
                )
                titleColor = Color(0xFFF4F2FA)
                statusColor = Color(0xFFA6A3B4)
                iconColor = Color(0xFFA6A3B4)
            }
        }
    }

    Row(
        modifier = modifier
            .height(64.dp)
            .clip(shape)
            .background(fill)
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to Color(if (isLiquid || !model.active) 0x12FFFFFF else 0x1EFFFFFF),
                        0.34f to Color.Transparent
                    )
                )
            )
            .border(1.dp, rim, shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = model.onClick
            )
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        QuickToggleIcon(
            glyph = model.glyph,
            color = iconColor,
            modifier = Modifier.size(19.dp)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = model.label,
                color = titleColor,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (model.isModeSwitch) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                }
                Text(
                    text = model.status,
                    color = statusColor,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun QuickToggleIcon(
    glyph: QuickToggleGlyph,
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = 1.65.dp.toPx()
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)

        when (glyph) {
            QuickToggleGlyph.THEME_STYLE -> {
                // 4-point sparkle representing visual material style
                val path = Path().apply {
                    moveTo(w * 0.50f, h * 0.10f)
                    quadraticTo(w * 0.54f, h * 0.46f, w * 0.90f, h * 0.50f)
                    quadraticTo(w * 0.54f, h * 0.54f, w * 0.50f, h * 0.90f)
                    quadraticTo(w * 0.46f, h * 0.54f, w * 0.10f, h * 0.50f)
                    quadraticTo(w * 0.46f, h * 0.46f, w * 0.50f, h * 0.10f)
                    close()
                }
                drawPath(path, color = color, style = stroke)
            }

            QuickToggleGlyph.GAPLESS -> {
                // Infinity loop for seamless gapless playback
                val r = h * 0.21f
                drawCircle(color = color, radius = r, center = Offset(w * 0.30f, h * 0.50f), style = stroke)
                drawCircle(color = color, radius = r, center = Offset(w * 0.70f, h * 0.50f), style = stroke)
            }

            QuickToggleGlyph.NORMALIZE -> {
                // Smooth sine wave for audio normalization / leveling
                val path = Path().apply {
                    moveTo(w * 0.10f, h * 0.54f)
                    cubicTo(w * 0.28f, h * 0.14f, w * 0.42f, h * 0.14f, w * 0.50f, h * 0.50f)
                    cubicTo(w * 0.58f, h * 0.86f, w * 0.72f, h * 0.86f, w * 0.90f, h * 0.46f)
                }
                drawPath(path, color = color, style = stroke)
            }

            QuickToggleGlyph.GLAZE -> {
                // Soft diamond for transient glaze smoothing
                val path = Path().apply {
                    moveTo(w * 0.50f, h * 0.14f)
                    lineTo(w * 0.86f, h * 0.50f)
                    lineTo(w * 0.50f, h * 0.86f)
                    lineTo(w * 0.14f, h * 0.50f)
                    close()
                }
                drawPath(path, color = color, style = stroke)
                drawCircle(color = color, radius = w * 0.08f, center = Offset(w * 0.50f, h * 0.50f))
            }

            QuickToggleGlyph.QUALITY_BADGE -> {
                // Hi-Res badge frame with live dot inside
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.12f, h * 0.24f),
                    size = Size(w * 0.76f, h * 0.52f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                    style = stroke
                )
                drawCircle(color = color, radius = w * 0.10f, center = Offset(w * 0.35f, h * 0.50f))
                drawLine(color, Offset(w * 0.54f, h * 0.50f), Offset(w * 0.74f, h * 0.50f), sw, StrokeCap.Round)
            }

            QuickToggleGlyph.SLEEP_TIMER -> {
                // Minimal clock face with hands
                drawCircle(color = color, radius = w * 0.38f, center = Offset(w * 0.50f, h * 0.52f), style = stroke)
                drawLine(color, Offset(w * 0.50f, h * 0.52f), Offset(w * 0.50f, h * 0.32f), sw, StrokeCap.Round)
                drawLine(color, Offset(w * 0.50f, h * 0.52f), Offset(w * 0.66f, h * 0.58f), sw, StrokeCap.Round)
            }
        }
    }
}

@Composable
internal fun BentoHubCard(
    model: BentoModel,
    modifier: Modifier = Modifier
) {
    val isLiquid = LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS
    val accent = LocalArtworkPalette.current.accent
    val shape = RoundedCornerShape(26.dp)
    val bgBrush = if (isLiquid) {
        // Sleek OLED translucent smoked glass gently tinted to match the dynamic dock
        Brush.verticalGradient(
            listOf(
                Color(0xE0151720),
                Color(0xEB0B0C11)
            )
        )
    } else {
        Brush.verticalGradient(listOf(model.tone.top, model.tone.bottom))
    }
    val rimBrush = if (isLiquid) {
        Brush.linearGradient(
            colorStops = arrayOf(
                0.0f to Color(0x38FFFFFF),
                0.48f to Color(0x0FFFFFFF),
                1.0f to accent.copy(alpha = 0.24f)
            )
        )
    } else {
        Brush.linearGradient(
            colorStops = arrayOf(
                0.0f to model.tone.topRim,
                0.48f to Color(0x12FFFFFF),
                1.0f to model.tone.rim
            )
        )
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(bgBrush)
            .background(
                if (isLiquid) {
                    Brush.linearGradient(
                        listOf(model.tone.top.copy(alpha = 0.16f), Color.Transparent)
                    )
                } else {
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0x14FFFFFF),
                            0.28f to Color.Transparent
                        )
                    )
                }
            )
            .border(1.dp, rimBrush, shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = model.onClick
            )
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 18.dp, y = 18.dp)
                .size(76.dp)
                .alpha(0.075f)
        ) {
            model.watermark(Color.White)
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = model.title,
                color = Color(0xFFF4F2FA),
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 21.sp,
                maxLines = 2
            )
            Text(
                text = model.summary,
                color = Color(0xFFC9C6D6),
                fontSize = 12.sp,
                lineHeight = 16.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun SettingsHubContent(
    quickToggles: List<QuickToggleModel>,
    sound: BentoModel,
    hrtf: BentoModel,
    look: BentoModel,
    library: BentoModel,
    footerTitle: String,
    footerStatus: String,
    footerAction: String?,
    onFooterAction: () -> Unit,
    onFooterClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionLabel("QUICK TOGGLES")
            quickToggles.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { QuickToggleTile(it, Modifier.weight(1f)) }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionLabel("ENGINE & PERSONALIZATION")
            BentoHubCard(sound, Modifier.fillMaxWidth().height(104.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BentoHubCard(hrtf, Modifier.weight(1f).height(218.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BentoHubCard(look, Modifier.fillMaxWidth().height(104.dp))
                    BentoHubCard(library, Modifier.fillMaxWidth().height(104.dp))
                }
            }
        }

        // Compact bottom strip: version, update status, quick check pill
        val isLiquid = LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS
        val accent = LocalArtworkPalette.current.accent
        val stripShape = RoundedCornerShape(22.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(stripShape)
                .background(if (isLiquid) Color(0xDE121319) else Color(0xE0161720))
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0x12FFFFFF),
                            0.32f to Color.Transparent
                        )
                    )
                )
                .border(
                    1.dp,
                    Brush.linearGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0x38FFFFFF),
                            0.48f to Color(0x0FFFFFFF),
                            1.0f to Color(0x20FFFFFF)
                        )
                    ),
                    stripShape
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onFooterClick
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    text = footerTitle,
                    color = Color(0xFFF4F2FA),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = footerStatus,
                    color = Color(0xFFA6A3B4),
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (footerAction != null) {
                val pill = RoundedCornerShape(999.dp)
                val pillTint = if (isLiquid) accent else Color(0xFFF2CFA7)
                Box(
                    modifier = Modifier
                        .clip(pill)
                        .background(if (isLiquid) accent.copy(alpha = 0.16f) else Color(0xF01E202C))
                        .border(1.dp, if (isLiquid) accent.copy(alpha = 0.55f) else Color(0x57EAB884), pill)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onFooterAction
                        )
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = footerAction,
                        color = pillTint,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = Color(0xFF7C798C),
        fontSize = 10.5.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
        modifier = Modifier.padding(start = 4.dp)
    )
}
