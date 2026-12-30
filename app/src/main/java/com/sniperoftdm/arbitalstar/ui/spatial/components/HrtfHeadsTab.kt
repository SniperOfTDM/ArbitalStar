// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.spatial.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.app.ExtensionManifest
import com.sniperoftdm.arbitalstar.app.InstalledHrtfPack
import com.sniperoftdm.arbitalstar.app.RemoteHrtfPack
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.ClayToggleSwitch
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import kotlin.math.roundToInt

@Composable
internal fun HrtfHeadsTabContent(
    manifest: ExtensionManifest?,
    isLoading: Boolean,
    error: String?,
    installedPacks: List<InstalledHrtfPack>,
    activeExternalPath: String?,
    downloadingId: String?,
    downloadProgress: Float,
    disclaimerAccepted: Boolean,
    showRepoSettings: Boolean,
    customRepoUrl: String,
    accent: Color,
    onToggleDisclaimer: (Boolean) -> Unit,
    onToggleRepoSettings: () -> Unit,
    onRepoUrlChange: (String) -> Unit,
    onSaveRepoUrl: () -> Unit,
    onRetry: () -> Unit,
    onImportLocal: () -> Unit,
    onUseBuiltIn: () -> Unit,
    onActivateInstalled: (InstalledHrtfPack) -> Unit,
    onUninstall: (InstalledHrtfPack) -> Unit,
    onDownloadAndActivate: (RemoteHrtfPack) -> Unit,
    packAuditReport: FloatArray? = null,
    packAuditName: String? = null,
    onAuditPack: ((InstalledHrtfPack) -> Unit)? = null,
    onNormalizeActiveDfEq: (() -> Unit)? = null
) {
    // Explicit user-responsibility notice (separates third-party datasets from core F-Droid APK)
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        backgroundColor = Color(0x16FFB020),
        borderColor = Color(0x44FFB020),
        contentPadding = PaddingValues(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "USER-INSTALLED RESEARCH PACKS",
                    color = Color(0xFFFFD070),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
                ClayToggleSwitch(
                    checked = disclaimerAccepted,
                    onCheckedChange = onToggleDisclaimer,
                    contentDescription = "Accept third-party extension terms"
                )
            }
            Text(
                text = manifest?.disclaimer
                    ?: "Extension datasets are optional third-party acoustic research files downloaded at your request. They are not bundled in the ArbitalStar APK. You are responsible for reviewing each dataset's upstream license and listening safely.",
                color = GlassClayTokens.TextSecondary,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }
    }

    // Quick actions: Built-in MIT KEMAR + Import Local .bin + Custom Registry URL
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ClayButton(
            onClick = onUseBuiltIn,
            isHighlighted = activeExternalPath == null,
            cornerRadius = 14.dp,
            contentPadding = PaddingValues(vertical = 10.dp, horizontal = 10.dp),
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = if (activeExternalPath == null) "MIT KEMAR (Active)" else "Use MIT KEMAR",
                color = if (activeExternalPath == null) accent else GlassClayTokens.TextPrimary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
        ClayButton(
            onClick = onImportLocal,
            cornerRadius = 14.dp,
            contentPadding = PaddingValues(vertical = 10.dp, horizontal = 10.dp),
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = "Import .bin",
                color = GlassClayTokens.TextPrimary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
        ClayButton(
            onClick = onToggleRepoSettings,
            cornerRadius = 14.dp,
            contentPadding = PaddingValues(vertical = 10.dp, horizontal = 10.dp)
        ) {
            Text(
                text = "Repo URL",
                color = GlassClayTokens.TextSecondary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }

    if (showRepoSettings) {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 16.dp,
            contentPadding = PaddingValues(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Custom Extension Registry Base URL",
                    color = GlassClayTokens.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                OutlinedTextField(
                    value = customRepoUrl,
                    onValueChange = onRepoUrlChange,
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = GlassClayTokens.TextPrimary,
                        unfocusedTextColor = GlassClayTokens.TextSecondary,
                        focusedBorderColor = accent,
                        unfocusedBorderColor = Color(0x33FFFFFF)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                ClayButton(
                    onClick = onSaveRepoUrl,
                    isAccent = true,
                    cornerRadius = 12.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text("Save & Reload Manifest", color = GlassClayTokens.TextOnAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    // Stage 1.4: Objective HRTF Pack Audit Diff Table + DF-EQ Normalization button
    if (packAuditReport != null && packAuditReport.size >= 14 && packAuditReport[0] > 0.5f) {
        val dfMax = packAuditReport[1]
        val dfMean = packAuditReport[2]
        val dfPass = packAuditReport[3] > 0.5f
        val meanItd = packAuditReport[4]
        val maxItd = packAuditReport[5]
        val refMaxItd = packAuditReport[6]
        val itdPass = packAuditReport[7] > 0.5f
        val meanIld = packAuditReport[8]
        val maxIld = packAuditReport[9]
        val refMaxIld = packAuditReport[10]
        val ildPass = packAuditReport[11] > 0.5f
        val elevDeltaHz = packAuditReport[12]
        val elevPass = packAuditReport[13] > 0.5f

        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 16.dp,
            borderColor = if (dfPass) accent.copy(alpha = 0.55f) else Color(0x88FFB020),
            contentPadding = PaddingValues(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "HRTF AUDIT · ${packAuditName ?: "Imported Pack"}",
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (dfPass) "DF-EQ PASS" else "DF-EQ WARN >3 dB",
                        color = if (dfPass) Color(0xFF5EE89A) else Color(0xFFFFC145),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Text(
                    text = "DF-EQ (0.5–8 kHz): max %.2f dB · mean %.2f dB".format(dfMax, dfMean),
                    color = GlassClayTokens.TextSecondary,
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = "ITD: mean %.0f µs · max %.0f µs (KEMAR %.0f µs) [%s]".format(
                        meanItd, maxItd, refMaxItd, if (itdPass) "PASS" else "WARN"
                    ),
                    color = GlassClayTokens.TextSecondary,
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = "ILD: mean %.1f dB · max %.1f dB (KEMAR %.1f dB) [%s]".format(
                        meanIld, maxIld, refMaxIld, if (ildPass) "PASS" else "WARN"
                    ),
                    color = GlassClayTokens.TextSecondary,
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = "Elevation centroid shift: %+.0f Hz [%s]".format(
                        elevDeltaHz, if (elevPass) "PASS" else "WARN"
                    ),
                    color = GlassClayTokens.TextSecondary,
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace
                )
                if (onNormalizeActiveDfEq != null) {
                    ClayButton(
                        onClick = onNormalizeActiveDfEq,
                        isAccent = !dfPass,
                        cornerRadius = 12.dp,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = "Normalize Active Pack to Diffuse-Field EQ",
                            color = if (!dfPass) GlassClayTokens.TextOnAccent else GlassClayTokens.TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }

    // Installed Packs Section (includes calibrated HUTUBS / SONICOM / imported local packs)
    if (installedPacks.isNotEmpty()) {
        Text(
            text = "INSTALLED ON DEVICE (${installedPacks.size})",
            color = GlassClayTokens.TextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.9.sp
        )
        installedPacks.forEach { pack ->
            val isActive = activeExternalPath == pack.filePath
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 16.dp,
                borderColor = if (isActive) accent.copy(alpha = 0.65f) else GlassClayTokens.GlassBorder,
                contentPadding = PaddingValues(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(pack.name, color = GlassClayTokens.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = "${pack.directions} dirs · ${pack.taps} taps · %.2f MB · ${pack.license}"
                                .format(pack.sizeBytes / (1024f * 1024f)),
                            color = GlassClayTokens.TextMuted,
                            fontSize = 11.sp
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (onAuditPack != null) {
                            ClayButton(
                                onClick = { onAuditPack(pack) },
                                cornerRadius = 999.dp,
                                contentPadding = PaddingValues(horizontal = 9.dp, vertical = 6.dp)
                            ) {
                                Text("Audit", color = GlassClayTokens.TextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        ClayButton(
                            onClick = { onActivateInstalled(pack) },
                            isAccent = isActive,
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = if (isActive) "Active" else "Use",
                                color = if (isActive) GlassClayTokens.TextOnAccent else GlassClayTokens.TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        ClayButton(
                            onClick = { onUninstall(pack) },
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 9.dp, vertical = 6.dp)
                        ) {
                            Text("✕", color = GlassClayTokens.Danger, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    // Community Registry Catalog
    Text(
        text = "OFFICIAL EXTENSION REGISTRY (ARBITAL-EXTENSIONS)",
        color = GlassClayTokens.TextMuted,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.9.sp
    )

    if (isLoading) {
        GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp, contentPadding = PaddingValues(16.dp)) {
            Text("Fetching manifest from arbital-extensions...", color = GlassClayTokens.TextSecondary, fontSize = 12.sp)
        }
    } else if (error != null && manifest == null) {
        GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp, contentPadding = PaddingValues(16.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(error, color = GlassClayTokens.Danger, fontSize = 12.sp)
                ClayButton(onClick = onRetry, cornerRadius = 12.dp, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
                    Text("Retry", color = GlassClayTokens.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    } else {
        manifest?.hrtfPacks?.forEach { remote ->
            val installed = installedPacks.firstOrNull { it.id == remote.id }
            val isActive = installed != null && activeExternalPath == installed.filePath
            val isBusy = downloadingId == remote.id
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 18.dp,
                borderColor = if (isActive) accent.copy(alpha = 0.65f) else GlassClayTokens.GlassBorder,
                contentPadding = PaddingValues(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(remote.name, color = GlassClayTokens.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = "${remote.directions} dirs · ${remote.taps} taps · %.2f MB · ${remote.license}"
                                    .format(remote.sizeBytes / (1024f * 1024f)),
                                color = accent.copy(alpha = 0.88f),
                                fontSize = 10.5.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        ClayButton(
                            onClick = {
                                if (installed != null) onActivateInstalled(installed)
                                else onDownloadAndActivate(remote)
                            },
                            enabled = downloadingId == null,
                            isAccent = isActive || installed == null,
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = when {
                                    isBusy -> "${(downloadProgress * 100).roundToInt()}%"
                                    isActive -> "Active"
                                    installed != null -> "Activate"
                                    else -> "Install"
                                },
                                color = if (isActive || installed == null) GlassClayTokens.TextOnAccent else GlassClayTokens.TextPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Text(remote.tagline, color = GlassClayTokens.TextSecondary, fontSize = 11.5.sp, lineHeight = 16.sp)
                    Text(
                        text = "Source: ${remote.upstream}",
                        color = GlassClayTokens.TextMuted,
                        fontSize = 10.sp
                    )
                }
            }
        }
    }
}
