// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.spatial.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.app.ArbitalExtensionsManager
import com.sniperoftdm.arbitalstar.app.SonicomArchetype
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.ClayToggleSwitch
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

internal enum class PingDot(
    val label: String,
    val shortLabel: String,
    val azimuthDeg: Float,
    val elevationDeg: Float
) {
    LEFT("Left", "L", 270f, 0f),
    FRONT("Front", "F", 0f, 0f),
    OVERHEAD("Overhead", "TOP", 0f, 82f),
    BEHIND("Behind", "B", 180f, 0f),
    RIGHT("Right", "R", 90f, 0f)
}

private val PING_DOT_ORDER = listOf(
    PingDot.LEFT, PingDot.RIGHT, PingDot.OVERHEAD, PingDot.BEHIND, PingDot.FRONT,
    PingDot.OVERHEAD, PingDot.LEFT, PingDot.BEHIND, PingDot.RIGHT, PingDot.OVERHEAD
)

private val PING_MIDDLE_ROW = listOf(PingDot.LEFT, PingDot.OVERHEAD, PingDot.RIGHT)

@Immutable
internal data class SonicomPingCallbacks(
    val onAcceptDisclaimer: () -> Unit,
    val onInstalledAndActivated: (String) -> Unit,
    val onStartPingSession: (useOwnMusic: Boolean) -> Unit,
    val onStopPingSession: () -> Unit,
    val onPreviewTempHrtf: (String) -> Unit,
    val onSetPingPosition: (azimuthDeg: Float, elevationDeg: Float) -> Unit,
    val onRestorePersistedHrtf: () -> Unit,
    val onActivateExternalHrtf: (String, String) -> Unit,
    val onResetToDefaultKemar: () -> Unit
)

@Composable
internal fun SonicomPingCalibrationCard(
    extensions: ArbitalExtensionsManager,
    isHeadphones: Boolean,
    audioBalance: Float,
    disclaimerAccepted: Boolean,
    accent: Color,
    callbacks: SonicomPingCallbacks
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val systemMonoAudio = rememberSystemMonoAudio(isHeadphones, audioBalance)
    val pingSetupUnsuitableReason: String? = when {
        !isHeadphones ->
            "Phone speaker detected — connect stereo headphones (both ears) to calibrate accurately. Speaker runs are not saved."
        systemMonoAudio ->
            "Android Mono Audio is active — disable Mono Audio in system settings before calibrating."
        abs(audioBalance) > 0.35f ->
            "L/R audio balance is off-center (${(audioBalance * 100).roundToInt()}%) — center balance before calibrating."
        else -> null
    }

    var archetypes by remember { mutableStateOf<List<SonicomArchetype>>(emptyList()) }
    var pingLoading by remember { mutableStateOf(false) }
    var pingStatus by remember { mutableStateOf<String?>(null) }
    var pingRound by remember { mutableIntStateOf(0) } // 1..10 when running, 11 when finished
    var currentTargetDot by remember { mutableStateOf(PingDot.FRONT) }
    var currentCandidateIdx by remember { mutableIntStateOf(0) }
    var correctHits by remember { mutableIntStateOf(0) }
    var leftHits by remember { mutableIntStateOf(0) }
    var rightHits by remember { mutableIntStateOf(0) }
    val pingGuesses = remember { mutableStateListOf<PingDot>() }
    var pingRunHadUnsuitableSetup by remember { mutableStateOf(false) }
    var lastRoundFeedback by remember { mutableStateOf<String?>(null) }
    var useOwnMusicForPing by remember { mutableStateOf(false) }
    val archScores = remember { mutableStateMapOf<Int, Int>() }
    val archPaths = remember { mutableStateMapOf<Int, String>() }
    var winningArchetype by remember { mutableStateOf<SonicomArchetype?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            callbacks.onStopPingSession()
        }
    }

    fun triggerPingRound(roundNum: Int) {
        if (archetypes.isEmpty()) return
        val candIdx = (roundNum - 1) % archetypes.size
        val target = PING_DOT_ORDER[(roundNum - 1) % PING_DOT_ORDER.size]
        currentCandidateIdx = candIdx
        currentTargetDot = target
        pingRound = roundNum

        archPaths[candIdx]?.let { callbacks.onPreviewTempHrtf(it) }
        callbacks.onSetPingPosition(target.azimuthDeg, target.elevationDeg)
    }

    fun handlePingGuess(chosen: PingDot) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (pingSetupUnsuitableReason != null) {
            pingRunHadUnsuitableSetup = true
        }
        pingGuesses.add(chosen)
        val hit = chosen == currentTargetDot
        if (hit) {
            correctHits++
            if (currentTargetDot == PingDot.LEFT) leftHits++
            if (currentTargetDot == PingDot.RIGHT) rightHits++
            archScores[currentCandidateIdx] = (archScores[currentCandidateIdx] ?: 0) + 2
            lastRoundFeedback = "✓ Exact! (${currentTargetDot.label})"
        } else {
            lastRoundFeedback = "That ping was ${currentTargetDot.label} (you tapped ${chosen.label})"
        }
        if (pingRound < 10) {
            triggerPingRound(pingRound + 1)
        } else {
            callbacks.onStopPingSession()
            val bestIdx = archScores.maxByOrNull { it.value }?.key ?: 0
            winningArchetype = archetypes.getOrNull(bestIdx)
            pingRound = 11
        }
    }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 20.dp,
        contentPadding = PaddingValues(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "SONICOM · 10-Step Directional Ping Game",
                color = GlassClayTokens.TextPrimary,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Fires a pinpoint 3D broadband ping (Point 8D, dry acoustic room) from Left, Right, Front, Overhead, or Behind across 8 real human SONICOM archetypes to lock onto your ears.",
                color = GlassClayTokens.TextSecondary,
                fontSize = 11.5.sp,
                lineHeight = 16.sp
            )

            if (pingSetupUnsuitableReason != null) {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 12.dp,
                    backgroundColor = Color(0x22FFB020),
                    borderColor = Color(0x66FFB020),
                    contentPadding = PaddingValues(10.dp)
                ) {
                    Text(
                        text = pingSetupUnsuitableReason,
                        color = Color(0xFFFFD070),
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (pingRound == 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (useOwnMusicForPing) "Stimulus: Your current track" else "Stimulus: 3D Broadband Pinna Ping (Best)",
                        color = GlassClayTokens.TextSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    ClayToggleSwitch(
                        checked = !useOwnMusicForPing,
                        onCheckedChange = { useOwnMusicForPing = !it },
                        contentDescription = "Use broadband 3D pinna ping stimulus"
                    )
                }
                ClayButton(
                    onClick = {
                        if (!disclaimerAccepted) callbacks.onAcceptDisclaimer()
                        scope.launch {
                            pingLoading = true
                            winningArchetype = null
                            lastRoundFeedback = null
                            archScores.clear()
                            archPaths.clear()
                            pingGuesses.clear()
                            correctHits = 0
                            leftHits = 0
                            rightHits = 0
                            pingRunHadUnsuitableSetup = pingSetupUnsuitableReason != null
                            pingStatus = "Loading SONICOM archetype table..."
                            extensions.fetchSonicomArchetypes().onSuccess { list ->
                                archetypes = list
                                for ((idx, arch) in list.withIndex()) {
                                    pingStatus = "Fetching SONICOM human ${idx + 1}/${list.size}..."
                                    extensions.downloadHrtfFile(
                                        id = arch.id,
                                        displayName = arch.name,
                                        license = "CC-BY-SA-3.0",
                                        relativePath = arch.path,
                                        expectedSha256 = arch.sha256,
                                        toTempCache = true
                                    ).onSuccess { local ->
                                        archPaths[idx] = local.filePath
                                        archScores[idx] = 0
                                    }
                                }
                                pingLoading = false
                                pingStatus = null
                                if (archPaths.isNotEmpty()) {
                                    callbacks.onStartPingSession(useOwnMusicForPing)
                                    triggerPingRound(1)
                                } else {
                                    pingStatus = "Could not download SONICOM archetypes."
                                }
                            }.onFailure {
                                pingLoading = false
                                pingStatus = "Offline: ${it.message}"
                            }
                        }
                    },
                    enabled = !pingLoading,
                    isAccent = true,
                    cornerRadius = 14.dp,
                    contentPadding = PaddingValues(vertical = 11.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (pingLoading) (pingStatus ?: "Loading...") else "Start 10-Step Ping Game",
                        color = GlassClayTokens.TextOnAccent,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                pingStatus?.let { Text(it, color = accent, fontSize = 11.sp) }
            } else if (pingRound in 1..10) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Step $pingRound / 10 · Score: $correctHits",
                        color = accent,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    ClayButton(
                        onClick = {
                            callbacks.onStopPingSession()
                            callbacks.onRestorePersistedHrtf()
                            pingRound = 0
                            lastRoundFeedback = null
                        },
                        cornerRadius = 999.dp,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text("Stop", color = GlassClayTokens.TextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
                lastRoundFeedback?.let { fb ->
                    Text(
                        text = fb,
                        color = if (fb.startsWith("✓")) Color(0xFF10F5A0) else GlassClayTokens.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    text = "Tap where the ping is coming from around your head:",
                    color = GlassClayTokens.TextMuted,
                    fontSize = 11.sp
                )
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PingDotButton(PingDot.FRONT, accent) { handlePingGuess(it) }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PING_MIDDLE_ROW.forEach { dot ->
                            PingDotButton(dot, accent) { handlePingGuess(it) }
                        }
                    }
                    PingDotButton(PingDot.BEHIND, accent) { handlePingGuess(it) }
                }
            } else {
                val winner = winningArchetype
                val allSameAnswer = pingGuesses.size >= 10 && pingGuesses.distinct().size <= 1
                val oneEarbudSuspected = (leftHits == 0 && rightHits > 0) || (rightHits == 0 && leftHits > 0) || (leftHits == 0 && rightHits == 0)
                val nearRandomChance = correctHits <= 3
                val unreliableReason: String? = when {
                    pingRunHadUnsuitableSetup || pingSetupUnsuitableReason != null ->
                        "Result not saved: phone speaker, mono audio, or off-center balance was detected during this test. Connect stereo headphones (both ears) and retry."
                    allSameAnswer ->
                        "Result unreliable: the same direction was tapped for every round. Keeping your current / default MIT KEMAR profile."
                    oneEarbudSuspected ->
                        "Result unreliable: Left or Right pings were missed (common when wearing only one earbud). Wear both earbuds and retry."
                    nearRandomChance ->
                        "Result unreliable ($correctHits/10 is near random guessing). Retry in a quiet spot with both earbuds on, or reset to balanced MIT KEMAR."
                    else -> null
                }

                Text(
                    text = if (unreliableReason == null) {
                        "Calibration Complete · $correctHits / 10 Accurate"
                    } else {
                        "Calibration Unreliable · $correctHits / 10"
                    },
                    color = if (unreliableReason == null) accent else Color(0xFFFFD070),
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold
                )
                if (unreliableReason != null) {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 12.dp,
                        backgroundColor = Color(0x22FFB020),
                        borderColor = Color(0x66FFB020),
                        contentPadding = PaddingValues(10.dp)
                    ) {
                        Text(
                            text = unreliableReason,
                            color = Color(0xFFFFD070),
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ClayButton(
                            onClick = {
                                callbacks.onRestorePersistedHrtf()
                                pingRound = 0
                            },
                            isAccent = true,
                            cornerRadius = 12.dp,
                            contentPadding = PaddingValues(vertical = 10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Retry", color = GlassClayTokens.TextOnAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        ClayButton(
                            onClick = {
                                callbacks.onResetToDefaultKemar()
                                extensions.clearTempPreviews()
                                callbacks.onInstalledAndActivated("Reset to default MIT KEMAR (Balanced 1.00x)")
                                pingRound = 0
                            },
                            cornerRadius = 12.dp,
                            contentPadding = PaddingValues(vertical = 10.dp),
                            modifier = Modifier.weight(1.3f)
                        ) {
                            Text("Reset to Default", color = GlassClayTokens.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                } else if (winner != null) {
                    Text(
                        text = "Matched: ${winner.name} (${winner.subjectId})\n${winner.description}",
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ClayButton(
                            onClick = {
                                callbacks.onRestorePersistedHrtf()
                                pingRound = 0
                            },
                            cornerRadius = 12.dp,
                            contentPadding = PaddingValues(vertical = 10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Retry", color = GlassClayTokens.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        ClayButton(
                            onClick = {
                                val installed = extensions.promoteTempPackToInstalled(
                                    winner.id,
                                    winner.name,
                                    "CC-BY-SA-3.0"
                                )
                                extensions.clearTempPreviews()
                                if (installed != null) {
                                    callbacks.onActivateExternalHrtf(installed.filePath, installed.name)
                                    callbacks.onInstalledAndActivated("Installed & activated ${winner.name}")
                                }
                                pingRound = 0
                            },
                            isAccent = true,
                            cornerRadius = 12.dp,
                            contentPadding = PaddingValues(vertical = 10.dp),
                            modifier = Modifier.weight(1.5f)
                        ) {
                            Text("Keep & Activate", color = GlassClayTokens.TextOnAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    ClayButton(
                        onClick = {
                            callbacks.onResetToDefaultKemar()
                            extensions.clearTempPreviews()
                            callbacks.onInstalledAndActivated("Reset to default MIT KEMAR (Balanced 1.00x)")
                            pingRound = 0
                        },
                        cornerRadius = 12.dp,
                        contentPadding = PaddingValues(vertical = 8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Reset to Default (MIT KEMAR)", color = GlassClayTokens.TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun PingDotButton(
    dot: PingDot,
    accent: Color,
    onSelect: (PingDot) -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable { onSelect(dot) }
            .padding(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.22f))
                .border(1.5.dp, accent.copy(alpha = 0.72f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = dot.shortLabel,
                color = GlassClayTokens.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.height(3.dp))
        Text(dot.label, color = GlassClayTokens.TextSecondary, fontSize = 10.sp)
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF090A0F)
@Composable
private fun PingDotButtonPreview() {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(12.dp)) {
        PingDotButton(PingDot.LEFT, Color(0xFFEAB884)) {}
        PingDotButton(PingDot.OVERHEAD, Color(0xFFEAB884)) {}
        PingDotButton(PingDot.RIGHT, Color(0xFFEAB884)) {}
    }
}
