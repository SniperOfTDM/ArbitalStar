// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.spatial.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.app.ArbitalExtensionsManager
import com.sniperoftdm.arbitalstar.app.HutubsCalibrationTable
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.ClaySlider
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Immutable
internal data class HutubsMatcherCallbacks(
    val onAcceptDisclaimer: () -> Unit,
    val onInstalledAndActivated: (String) -> Unit,
    val onPreviewTempAndAudition: (String) -> Unit,
    val onInstallAndActivate: (String, String) -> Unit,
    val onResetToDefaultKemar: () -> Unit
)

@Composable
internal fun HutubsKnnMatcherCard(
    extensions: ArbitalExtensionsManager,
    disclaimerAccepted: Boolean,
    accent: Color,
    callbacks: HutubsMatcherCallbacks
) {
    val scope = rememberCoroutineScope()
    var hutubsTable by remember { mutableStateOf<HutubsCalibrationTable?>(null) }
    var headWidthNorm by remember { mutableFloatStateOf(0.5f) }
    var earSizeNorm by remember { mutableFloatStateOf(0.5f) }
    var earFlareNorm by remember { mutableFloatStateOf(0.5f) }
    var hutubsBusyId by remember { mutableStateOf<String?>(null) }
    var hutubsPreviewingId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        extensions.fetchHutubsTable().onSuccess { hutubsTable = it }
    }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 20.dp,
        contentPadding = PaddingValues(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "HUTUBS · Anthropometric KNN Ear Matcher",
                color = GlassClayTokens.TextPrimary,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Adjust your head & outer ear proportions — Euclidean KNN matches you against real measured HUTUBS human subjects (CC-BY-4.0). Tap Preview to audition live in 3D before installing.",
                color = GlassClayTokens.TextSecondary,
                fontSize = 11.5.sp,
                lineHeight = 16.sp
            )

            val tbl = hutubsTable
            if (tbl == null) {
                Text("Fetching HUTUBS anthropometric table...", color = GlassClayTokens.TextMuted, fontSize = 12.sp)
            } else {
                val estHeadCm = tbl.headWidthMinCm + headWidthNorm * (tbl.headWidthMaxCm - tbl.headWidthMinCm)
                val estEarCm = tbl.pinnaHeightMinCm + earSizeNorm * (tbl.pinnaHeightMaxCm - tbl.pinnaHeightMinCm)
                val estFlareDeg = tbl.earFlareMinDeg + earFlareNorm * (tbl.earFlareMaxDeg - tbl.earFlareMinDeg)

                AnthroSliderRow("Head Width", "%.1f cm".format(estHeadCm), headWidthNorm, accent) { headWidthNorm = it }
                AnthroSliderRow("Ear Height", "%.1f cm".format(estEarCm), earSizeNorm, accent) { earSizeNorm = it }
                AnthroSliderRow("Ear Flare Angle", "${estFlareDeg.roundToInt()}°", earFlareNorm, accent) { earFlareNorm = it }

                val topMatches = remember(tbl, headWidthNorm, earSizeNorm, earFlareNorm) {
                    extensions.matchHutubsKnn(tbl, headWidthNorm, earSizeNorm, earFlareNorm, k = 3)
                }

                Text(
                    text = "TOP 3 REAL HUMAN MATCHES",
                    color = GlassClayTokens.TextMuted,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
                topMatches.forEach { (subject, pct) ->
                    val isPreviewing = hutubsPreviewingId == subject.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isPreviewing) accent.copy(alpha = 0.16f) else Color(0x14FFFFFF))
                            .border(
                                1.dp,
                                if (isPreviewing) accent.copy(alpha = 0.65f) else Color.Transparent,
                                RoundedCornerShape(12.dp)
                            )
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                            Text(
                                text = "HUTUBS ${subject.subjectId.uppercase()} · $pct% Match",
                                color = if (isPreviewing) accent else GlassClayTokens.TextPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Head %.1fcm · Ear %.1fcm · Flare %.0f°"
                                    .format(subject.headWidthCm, subject.pinnaHeightCm, subject.earFlareDeg),
                                color = GlassClayTokens.TextMuted,
                                fontSize = 10.5.sp
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ClayButton(
                                onClick = {
                                    if (!disclaimerAccepted) callbacks.onAcceptDisclaimer()
                                    scope.launch {
                                        hutubsBusyId = subject.id
                                        extensions.downloadHrtfFile(
                                            id = subject.id,
                                            displayName = "HUTUBS ${subject.subjectId.uppercase()}",
                                            license = "CC-BY-4.0",
                                            relativePath = subject.path,
                                            expectedSha256 = subject.sha256,
                                            toTempCache = true
                                        ).onSuccess { pack ->
                                            hutubsPreviewingId = subject.id
                                            callbacks.onPreviewTempAndAudition(pack.filePath)
                                        }
                                        hutubsBusyId = null
                                    }
                                },
                                enabled = hutubsBusyId == null,
                                isHighlighted = isPreviewing,
                                cornerRadius = 999.dp,
                                contentPadding = PaddingValues(horizontal = 9.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = if (isPreviewing) "Live" else "Try",
                                    color = if (isPreviewing) accent else GlassClayTokens.TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            ClayButton(
                                onClick = {
                                    if (!disclaimerAccepted) callbacks.onAcceptDisclaimer()
                                    scope.launch {
                                        hutubsBusyId = subject.id
                                        extensions.downloadHrtfFile(
                                            id = subject.id,
                                            displayName = "HUTUBS ${subject.subjectId.uppercase()}",
                                            license = "CC-BY-4.0",
                                            relativePath = subject.path,
                                            expectedSha256 = subject.sha256,
                                            toTempCache = false
                                        ).onSuccess { pack ->
                                            callbacks.onInstallAndActivate(pack.filePath, pack.name)
                                            callbacks.onInstalledAndActivated("Calibrated & activated ${pack.name} ($pct% match)")
                                        }
                                        hutubsBusyId = null
                                    }
                                },
                                enabled = hutubsBusyId == null,
                                isAccent = true,
                                cornerRadius = 999.dp,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = if (hutubsBusyId == subject.id) "..." else "Install",
                                    color = GlassClayTokens.TextOnAccent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
                ClayButton(
                    onClick = {
                        headWidthNorm = 0.5f
                        earSizeNorm = 0.5f
                        earFlareNorm = 0.5f
                        hutubsPreviewingId = null
                        callbacks.onResetToDefaultKemar()
                        callbacks.onInstalledAndActivated("Reset ear matcher to default MIT KEMAR (Balanced 1.00x)")
                    },
                    cornerRadius = 12.dp,
                    contentPadding = PaddingValues(vertical = 9.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Reset Matcher & Profile to Default",
                        color = GlassClayTokens.TextSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun AnthroSliderRow(
    label: String,
    valueLabel: String,
    value: Float,
    accent: Color,
    onChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = GlassClayTokens.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Text(valueLabel, color = accent, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        ClaySlider(
            value = value,
            onValueChange = onChange,
            valueRange = 0f..1f,
            accentColor = accent
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF090A0F)
@Composable
private fun AnthroSliderRowPreview() {
    Box(modifier = Modifier.padding(16.dp)) {
        AnthroSliderRow(
            label = "Head Width",
            valueLabel = "15.2 cm",
            value = 0.5f,
            accent = Color(0xFFEAB884),
            onChange = {}
        )
    }
}
