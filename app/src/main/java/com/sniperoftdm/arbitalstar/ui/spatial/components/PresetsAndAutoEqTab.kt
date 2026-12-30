// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.spatial.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.app.ArbitalExtensionsManager
import com.sniperoftdm.arbitalstar.app.CommunityAutoEqProfile
import com.sniperoftdm.arbitalstar.app.CommunitySoundstagePreset
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens

@Composable
internal fun PresetsAndAutoEqTabContent(
    extensions: ArbitalExtensionsManager,
    accent: Color,
    onApplySoundstagePreset: (CommunitySoundstagePreset) -> Unit,
    onApplyAutoEq: (CommunityAutoEqProfile) -> Unit,
    onApplied: (String) -> Unit
) {
    var presets by remember { mutableStateOf<List<CommunitySoundstagePreset>>(emptyList()) }
    var autoEqs by remember { mutableStateOf<List<CommunityAutoEqProfile>>(emptyList()) }
    var search by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        extensions.fetchCommunityPresets().onSuccess { presets = it }
        extensions.fetchCommunityAutoEq().onSuccess { autoEqs = it }
        loading = false
    }

    if (loading) {
        GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp, contentPadding = PaddingValues(16.dp)) {
            Text("Loading community AutoEQ & 3D soundstage presets...", color = GlassClayTokens.TextSecondary, fontSize = 12.sp)
        }
        return
    }

    Text(
        text = "CURATED 3D SOUNDSTAGE PRESETS (${presets.size})",
        color = GlassClayTokens.TextMuted,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp
    )
    presets.forEach { preset ->
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 16.dp,
            contentPadding = PaddingValues(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(preset.name, color = GlassClayTokens.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                    Text(preset.subtitle, color = GlassClayTokens.TextSecondary, fontSize = 11.sp, lineHeight = 15.sp)
                }
                ClayButton(
                    onClick = {
                        onApplySoundstagePreset(preset)
                        onApplied("Applied 3D preset: ${preset.name}")
                    },
                    isAccent = true,
                    cornerRadius = 999.dp,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text("Apply", color = GlassClayTokens.TextOnAccent, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    Spacer(Modifier.height(4.dp))
    Text(
        text = "COMMUNITY AUTOEQ HEADPHONES & IEMS (${autoEqs.size})",
        color = GlassClayTokens.TextMuted,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp
    )
    OutlinedTextField(
        value = search,
        onValueChange = { search = it },
        placeholder = { Text("Search AirPods, Sony XM5, HD 600, Moondrop...", fontSize = 12.sp) },
        singleLine = true,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = GlassClayTokens.TextPrimary,
            unfocusedTextColor = GlassClayTokens.TextSecondary,
            focusedBorderColor = accent,
            unfocusedBorderColor = Color(0x33FFFFFF)
        ),
        modifier = Modifier.fillMaxWidth()
    )

    val filtered = remember(autoEqs, search) {
        val q = search.trim()
        if (q.isEmpty()) autoEqs else autoEqs.filter {
            it.name.contains(q, ignoreCase = true) || it.category.contains(q, ignoreCase = true)
        }
    }
    filtered.forEach { profile ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0x14FFFFFF))
                .border(1.dp, Color(0x1EFFFFFF), RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(profile.name, color = GlassClayTokens.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                Text(profile.category, color = GlassClayTokens.TextMuted, fontSize = 10.5.sp)
            }
            ClayButton(
                onClick = {
                    onApplyAutoEq(profile)
                    onApplied("Applied AutoEQ: ${profile.name}")
                },
                cornerRadius = 999.dp,
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp)
            ) {
                Text("Apply EQ", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
