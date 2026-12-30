// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.labels

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.ui.common.ClayToggleSwitch
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens

/**
 * Plain-language header with a 3-tier disclosure:
 * - Visible: [SwitchLabel.plainName] + [SwitchLabel.whatItDoes]
 * - Info icon (`ⓘ`): reveals [SwitchLabel.ifCurious]
 * - "More" link inside info box: reveals [SwitchLabel.technicalName] (the only place jargon appears)
 */
@Composable
fun PlainSwitchTitleWithInfo(
    switchId: SwitchId,
    accent: Color,
    modifier: Modifier = Modifier,
    showSubtitle: Boolean = true,
    trailingValue: String? = null
) {
    val label = remember(switchId) { SwitchLabelRegistry.get(switchId) }
    var infoOpen by remember(switchId) { mutableStateOf(false) }
    var technicalOpen by remember(switchId) { mutableStateOf(false) }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = label.plainName,
                    color = GlassClayTokens.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(if (infoOpen) accent.copy(alpha = 0.22f) else Color(0x18FFFFFF))
                        .border(
                            1.dp,
                            if (infoOpen) accent.copy(alpha = 0.65f) else Color(0x33FFFFFF),
                            CircleShape
                        )
                        .clickable {
                            infoOpen = !infoOpen
                            if (!infoOpen) technicalOpen = false
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "i",
                        color = if (infoOpen) accent else GlassClayTokens.TextMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            if (trailingValue != null) {
                Text(
                    text = trailingValue,
                    color = accent,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (showSubtitle) {
            Text(
                text = label.whatItDoes,
                color = GlassClayTokens.TextMuted,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }

        AnimatedVisibility(
            visible = infoOpen,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 3.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x1AFFFFFF))
                    .border(1.dp, Color(0x28FFFFFF), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = label.ifCurious,
                    color = GlassClayTokens.TextSecondary,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
                Text(
                    text = if (technicalOpen) "Hide details" else "More",
                    color = accent,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { technicalOpen = !technicalOpen }
                )
                if (technicalOpen) {
                    Text(
                        text = label.technicalName,
                        color = GlassClayTokens.TextMuted,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        lineHeight = 14.sp
                    )
                }
            }
        }
    }
}

@Composable
fun PlainSwitchToggleRow(
    switchId: SwitchId,
    checked: Boolean,
    accent: Color,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val label = remember(switchId) { SwitchLabelRegistry.get(switchId) }
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        PlainSwitchTitleWithInfo(
            switchId = switchId,
            accent = accent,
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp)
        )
        ClayToggleSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            contentDescription = label.plainName
        )
    }
}
