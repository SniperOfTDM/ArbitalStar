// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.spatial.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.app.ArbitalExtensionsManager
import com.sniperoftdm.arbitalstar.app.ExtensionManifest
import com.sniperoftdm.arbitalstar.app.InstalledHrtfPack
import com.sniperoftdm.arbitalstar.app.RemoteHrtfPack
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.ClayToggleSwitch
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.launch

@Immutable
internal data class BlindWizardCallbacks(
    val onAcceptDisclaimer: () -> Unit,
    val onPacksInstalled: (String) -> Unit,
    val onStartAuditionEngine: () -> Unit,
    val onPreviewTempHrtf: (String) -> Unit,
    val onStartDomeSweep: () -> Unit,
    val onStopDomeSweep: () -> Unit,
    val onActivateExternalHrtf: (String, String) -> Unit,
    val onResetToDefaultKemar: () -> Unit
)

private val BLIND_CODE_NAMES = listOf("Model A", "Model B", "Model C", "Model D", "Model E")

@Composable
internal fun BlindWizardTabContent(
    manifest: ExtensionManifest?,
    extensions: ArbitalExtensionsManager,
    isHeadphones: Boolean,
    audioBalance: Float,
    disclaimerAccepted: Boolean,
    accent: Color,
    callbacks: BlindWizardCallbacks
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val systemMonoAudio = rememberSystemMonoAudio(isHeadphones, audioBalance)
    var confirmedBothEars by remember { mutableStateOf(false) }

    val setupWarning: String? = when {
        !isHeadphones ->
            "Phone speaker detected. Binaural ear tests require stereo headphones (both ears) — results cannot be saved on speaker."
        systemMonoAudio ->
            "Android Mono Audio is enabled. Turn off Mono Audio in system accessibility settings so Left and Right cues work."
        abs(audioBalance) > 0.35f ->
            "L/R audio balance is heavily off-center (${(audioBalance * 100).roundToInt()}%). Center balance before calibrating."
        !confirmedBothEars ->
            "Wearing only one earbud invalidates binaural cues. Confirm both Left & Right earbuds/headphones are worn before saving."
        else -> null
    }
    val canSaveCalibration = setupWarning == null

    var hideBrandNames by remember { mutableStateOf(true) }
    var orbitAuditionEnabled by remember { mutableStateOf(true) }
    var isDownloadingAll by remember { mutableStateOf(false) }
    var downloadStatus by remember { mutableStateOf<String?>(null) }
    var auditionReady by remember { mutableStateOf(false) }
    var revealed by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            callbacks.onStopDomeSweep()
        }
    }

    val shuffledCandidates = remember { mutableStateListOf<RemoteHrtfPack>() }
    val tempPaths = remember { mutableStateMapOf<String, String>() }
    val likedIds = remember { mutableStateMapOf<String, Boolean>() }
    var auditioningId by remember { mutableStateOf<String?>(null) }
    var primaryId by remember { mutableStateOf<String?>(null) }

    val candidates = remember(manifest) {
        manifest?.hrtfPacks?.filter { it.blindWizardCandidate }.orEmpty()
    }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 20.dp,
        contentPadding = PaddingValues(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Blind 5-Head Audition Wizard",
                color = GlassClayTokens.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Trust your ears, not the brand name. We fetch all 5 full-quality head models into temp cache, shuffle them as Model A–E, and let you audition live & keep as many as you love.",
                color = GlassClayTokens.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 17.sp
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Hide dataset brand names (Blind Mode)", color = GlassClayTokens.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                ClayToggleSwitch(
                    checked = hideBrandNames,
                    onCheckedChange = { hideBrandNames = it },
                    contentDescription = "Hide dataset brand names"
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Wearing stereo headphones (both ears)", color = GlassClayTokens.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                ClayToggleSwitch(
                    checked = confirmedBothEars && isHeadphones,
                    onCheckedChange = { confirmedBothEars = it },
                    contentDescription = "Confirm both headphones or earbuds are worn"
                )
            }
            if (setupWarning != null) {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 12.dp,
                    backgroundColor = Color(0x22FFB020),
                    borderColor = Color(0x66FFB020),
                    contentPadding = PaddingValues(10.dp)
                ) {
                    Text(
                        text = setupWarning,
                        color = Color(0xFFFFD070),
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (!auditionReady) {
                ClayButton(
                    onClick = {
                        if (candidates.isEmpty()) return@ClayButton
                        if (!disclaimerAccepted) callbacks.onAcceptDisclaimer()
                        scope.launch {
                            isDownloadingAll = true
                            revealed = false
                            shuffledCandidates.clear()
                            tempPaths.clear()
                            likedIds.clear()
                            primaryId = null
                            auditioningId = null

                            val order = candidates.shuffled(Random(System.currentTimeMillis()))
                            var done = 0
                            for (pack in order) {
                                downloadStatus = "Fetching blind preview ${done + 1}/${order.size}..."
                                val res = extensions.downloadHrtfFile(
                                    id = pack.id,
                                    displayName = pack.name,
                                    license = pack.license,
                                    relativePath = pack.path,
                                    expectedSha256 = pack.sha256,
                                    toTempCache = true
                                )
                                res.onSuccess { local ->
                                    shuffledCandidates.add(pack)
                                    tempPaths[pack.id] = local.filePath
                                }
                                done++
                            }
                            isDownloadingAll = false
                            if (shuffledCandidates.isNotEmpty()) {
                                auditionReady = true
                                downloadStatus = null
                                callbacks.onStartAuditionEngine()
                                val first = shuffledCandidates.first()
                                auditioningId = first.id
                                tempPaths[first.id]?.let { callbacks.onPreviewTempHrtf(it) }
                                if (orbitAuditionEnabled) {
                                    callbacks.onStartDomeSweep()
                                }
                            } else {
                                downloadStatus = "Failed to fetch previews — check internet connection."
                            }
                        }
                    },
                    enabled = !isDownloadingAll && candidates.isNotEmpty(),
                    isAccent = true,
                    cornerRadius = 16.dp,
                    contentPadding = PaddingValues(vertical = 12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (isDownloadingAll) (downloadStatus ?: "Preparing...") else "Start Blind 5-Head Test",
                        color = GlassClayTokens.TextOnAccent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                downloadStatus?.let {
                    Text(it, color = accent, fontSize = 11.5.sp)
                }
            }
        }
    }

    if (auditionReady) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (orbitAuditionEnabled) "3D Dome Orbit running — tap Models A–E to compare" else "Stationary stage — toggle Orbit to sweep 360° + overhead",
                color = GlassClayTokens.TextSecondary,
                fontSize = 11.sp,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            ClayButton(
                onClick = {
                    orbitAuditionEnabled = !orbitAuditionEnabled
                    if (orbitAuditionEnabled) {
                        callbacks.onStartDomeSweep()
                    } else {
                        callbacks.onStopDomeSweep()
                    }
                },
                isAccent = orbitAuditionEnabled,
                cornerRadius = 999.dp,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = if (orbitAuditionEnabled) "3D Orbit ON" else "3D Orbit OFF",
                    color = if (orbitAuditionEnabled) GlassClayTokens.TextOnAccent else GlassClayTokens.TextPrimary,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        shuffledCandidates.forEachIndexed { idx, pack ->
            val isListening = auditioningId == pack.id
            val isLiked = likedIds[pack.id] == true
            val isPrimary = primaryId == pack.id
            val title = if (hideBrandNames && !revealed) {
                BLIND_CODE_NAMES.getOrElse(idx) { "Model ${idx + 1}" }
            } else {
                "${BLIND_CODE_NAMES.getOrElse(idx) { "" }} · ${pack.name}"
            }

            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        auditioningId = pack.id
                        callbacks.onStartAuditionEngine()
                        tempPaths[pack.id]?.let { callbacks.onPreviewTempHrtf(it) }
                        if (orbitAuditionEnabled) {
                            callbacks.onStartDomeSweep()
                        }
                    },
                cornerRadius = 16.dp,
                borderColor = if (isListening) accent else GlassClayTokens.GlassBorder,
                backgroundColor = if (isListening) accent.copy(alpha = 0.14f) else GlassClayTokens.GlassBg,
                contentPadding = PaddingValues(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(title, color = GlassClayTokens.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = if (hideBrandNames && !revealed) {
                                    if (isListening) "Now auditioning live · tap Keep if you like it" else "Tap card to audition live"
                                } else {
                                    "${pack.tagline} (${pack.license})"
                                },
                                color = if (isListening) accent else GlassClayTokens.TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ClayButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val nextLike = !isLiked
                                    likedIds[pack.id] = nextLike
                                    if (nextLike && primaryId == null) {
                                        primaryId = pack.id
                                    } else if (!nextLike && primaryId == pack.id) {
                                        primaryId = likedIds.entries.firstOrNull { it.value }?.key
                                    }
                                },
                                isHighlighted = isLiked,
                                cornerRadius = 999.dp,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = if (isLiked) "♥ Kept" else "♡ Keep",
                                    color = if (isLiked) accent else GlassClayTokens.TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (isLiked) {
                                ClayButton(
                                    onClick = { primaryId = pack.id },
                                    isAccent = isPrimary,
                                    cornerRadius = 999.dp,
                                    contentPadding = PaddingValues(horizontal = 9.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = if (isPrimary) "★ #1" else "☆",
                                        color = if (isPrimary) GlassClayTokens.TextOnAccent else GlassClayTokens.TextSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        val keptPacks = shuffledCandidates.filter { likedIds[it.id] == true }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!revealed) {
                ClayButton(
                    onClick = { revealed = true },
                    isHighlighted = true,
                    cornerRadius = 14.dp,
                    contentPadding = PaddingValues(vertical = 11.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Reveal Names", color = accent, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
            }
            ClayButton(
                onClick = {
                    val warning = setupWarning
                    if (warning != null) {
                        callbacks.onPacksInstalled(warning)
                        return@ClayButton
                    }
                    val toInstall = keptPacks.ifEmpty {
                        shuffledCandidates.firstOrNull { it.id == auditioningId }?.let { listOf(it) }.orEmpty()
                    }
                    var installedCount = 0
                    var activePack: InstalledHrtfPack? = null
                    val winnerId = primaryId ?: toInstall.firstOrNull()?.id
                    for (p in toInstall) {
                        val promoted = extensions.promoteTempPackToInstalled(p.id, p.name, p.license)
                        if (promoted != null) {
                            installedCount++
                            if (p.id == winnerId || activePack == null) {
                                activePack = promoted
                            }
                        }
                    }
                    extensions.clearTempPreviews()
                    callbacks.onStopDomeSweep()
                    activePack?.let { callbacks.onActivateExternalHrtf(it.filePath, it.name) }
                    auditionReady = false
                    revealed = false
                    callbacks.onPacksInstalled("Installed $installedCount pack(s) · Active: ${activePack?.name ?: "MIT KEMAR"}")
                },
                enabled = canSaveCalibration,
                isAccent = canSaveCalibration,
                cornerRadius = 14.dp,
                contentPadding = PaddingValues(vertical = 11.dp),
                modifier = Modifier.weight(1.3f)
            ) {
                Text(
                    text = when {
                        !canSaveCalibration -> "Headphones Required"
                        keptPacks.isEmpty() -> "Install Current"
                        else -> "Install ${keptPacks.size} Kept Pack(s)"
                    },
                    color = if (canSaveCalibration) GlassClayTokens.TextOnAccent else GlassClayTokens.TextMuted,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        ClayButton(
            onClick = {
                callbacks.onResetToDefaultKemar()
                extensions.clearTempPreviews()
                auditionReady = false
                revealed = false
                callbacks.onPacksInstalled("Reset to default built-in MIT KEMAR (Balanced 1.00x)")
            },
            cornerRadius = 14.dp,
            contentPadding = PaddingValues(vertical = 9.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Reset to Default (MIT KEMAR)", color = GlassClayTokens.TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
        }
    }
}
