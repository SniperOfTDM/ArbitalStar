package com.sniperoftdm.arbitalstar.ui.settings

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.ui.common.AppIcons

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

internal data class QuickToggleModel(
    val label: String,
    val status: String,
    val active: Boolean,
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
    val radius by animateDpAsState(
        targetValue = if (model.active) 32.dp else 18.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f),
        label = "quickToggleRadius"
    )
    val shape = RoundedCornerShape(radius)
    val fill = if (model.active) {
        Brush.linearGradient(listOf(Color(0xFFF4D8B8), Color(0xFFD29E6E)))
    } else {
        Brush.linearGradient(listOf(Color(0xE01C1C26), Color(0xE01C1C26)))
    }
    val rim = if (model.active) {
        Brush.verticalGradient(listOf(Color(0x80FFFFFF), Color(0x1AFFFFFF)))
    } else {
        Brush.verticalGradient(listOf(Color(0x2EFFFFFF), Color(0x14FFFFFF)))
    }
    Column(
        modifier = modifier
            .height(64.dp)
            .clip(shape)
            .background(fill)
            .border(1.dp, rim, shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = model.onClick
            )
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = model.label,
            color = if (model.active) HubInk else Color(0xFFF4F2FA),
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = model.status,
            color = if (model.active) HubInk.copy(alpha = 0.72f) else Color(0xFFA6A3B4),
            fontSize = 11.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun BentoHubCard(
    model: BentoModel,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Brush.verticalGradient(listOf(model.tone.top, model.tone.bottom)))
            .border(
                1.dp,
                Brush.verticalGradient(listOf(model.tone.topRim, model.tone.rim)),
                shape
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = model.onClick
            )
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 16.dp, y = 16.dp)
                .size(92.dp)
                .alpha(0.14f)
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
        val stripShape = RoundedCornerShape(22.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(stripShape)
                .background(Color(0xE0161720))
                .border(
                    1.dp,
                    Brush.verticalGradient(listOf(Color(0x2EFFFFFF), Color(0x14FFFFFF))),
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
                Box(
                    modifier = Modifier
                        .clip(pill)
                        .background(Color(0xF01E202C))
                        .border(1.dp, Color(0x57EAB884), pill)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onFooterAction
                        )
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = footerAction,
                        color = Color(0xFFF2CFA7),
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
