// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.spatial

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sniperoftdm.arbitalstar.app.ExtensionManifest
import com.sniperoftdm.arbitalstar.app.UiThemeStyle
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.common.edgeFadedHorizontalScroll
import com.sniperoftdm.arbitalstar.ui.spatial.components.BlindWizardCallbacks
import com.sniperoftdm.arbitalstar.ui.spatial.components.BlindWizardTabContent
import com.sniperoftdm.arbitalstar.ui.spatial.components.ExtensionAudioStatusBar
import com.sniperoftdm.arbitalstar.ui.spatial.components.HrtfHeadsTabContent
import com.sniperoftdm.arbitalstar.ui.spatial.components.HutubsKnnMatcherCard
import com.sniperoftdm.arbitalstar.ui.spatial.components.HutubsMatcherCallbacks
import com.sniperoftdm.arbitalstar.ui.spatial.components.PresetsAndAutoEqTabContent
import com.sniperoftdm.arbitalstar.ui.spatial.components.SonicomPingCalibrationCard
import com.sniperoftdm.arbitalstar.ui.spatial.components.SonicomPingCallbacks
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.IosGlassTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette
import com.sniperoftdm.arbitalstar.ui.theme.LocalUiThemeStyle
import com.sniperoftdm.arbitalstar.ui.viewmodel.PlaybackViewModel
import com.sniperoftdm.arbitalstar.ui.viewmodel.SpatialViewModel
import kotlinx.coroutines.launch

enum class ExtensionHubTab(val label: String) {
    HEADS("HRTF Heads"),
    BLIND_WIZARD("Blind Test"),
    CALIBRATE("Calibrate"),
    PRESETS("EQ & Stages")
}

@Composable
fun HrtfExtensionsOverlay(
    initialTab: ExtensionHubTab = ExtensionHubTab.HEADS,
    playbackViewModel: PlaybackViewModel,
    spatialViewModel: SpatialViewModel? = null,
    onDismiss: () -> Unit
) {
    val accent = LocalArtworkPalette.current.accent
    BackHandler(onBack = onDismiss)
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val extensions = playbackViewModel.extensionsManager
    val appSettings by playbackViewModel.appSettings.collectAsStateWithLifecycle()
    val isPlaying by playbackViewModel.isPlaying.collectAsStateWithLifecycle()
    val currentItem by playbackViewModel.currentItem.collectAsStateWithLifecycle()
    val isHrtfEnabled by playbackViewModel.isHrtfEnabled.collectAsStateWithLifecycle()
    val outputDeviceType by playbackViewModel.outputDeviceType.collectAsStateWithLifecycle()
    val allowSpeakerPreview by playbackViewModel.allowSpeakerPreview.collectAsStateWithLifecycle()
    val audioBalance by playbackViewModel.audioBalance.collectAsStateWithLifecycle()
    var isHoldingStereoAB by remember { mutableStateOf(false) }

    var activeTab by remember { mutableStateOf(initialTab) }
    var manifest by remember { mutableStateOf<ExtensionManifest?>(null) }
    var isLoadingManifest by remember { mutableStateOf(true) }
    var manifestError by remember { mutableStateOf<String?>(null) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var installedPacks by remember { mutableStateOf(extensions.listInstalledHrtfPacks()) }
    var downloadingId by remember { mutableStateOf<String?>(null) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    var disclaimerAccepted by remember { mutableStateOf(extensions.hasAcceptedDisclaimer()) }
    var customRepoUrl by remember { mutableStateOf(extensions.getRegistryBaseUrl()) }
    var showRepoSettings by remember { mutableStateOf(false) }
    var packAuditReport by remember { mutableStateOf<FloatArray?>(null) }
    var packAuditName by remember { mutableStateOf<String?>(null) }

    // Cleanly restore persisted HRTF, stop any audition orbit / calibration ping, and clear temp files on dismiss
    DisposableEffect(Unit) {
        onDispose {
            playbackViewModel.stopCalibrationPingSession()
            playbackViewModel.stopAuditionSweep()
            playbackViewModel.restorePersistedHrtf()
            extensions.clearTempPreviews()
        }
    }

    fun refreshInstalled() {
        installedPacks = extensions.listInstalledHrtfPacks()
    }

    fun loadManifestNow() {
        scope.launch {
            isLoadingManifest = true
            manifestError = null
            extensions.fetchManifest().onSuccess {
                manifest = it
            }.onFailure {
                manifestError = it.message ?: "Could not reach extension registry (offline?)"
            }
            isLoadingManifest = false
        }
    }

    LaunchedEffect(Unit) {
        loadManifestNow()
    }

    val localBinPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val rawName = uri.lastPathSegment?.substringAfterLast('/') ?: "Custom HRTF"
                extensions.importLocalHrtfUri(uri, rawName).onSuccess { pack ->
                    refreshInstalled()
                    playbackViewModel.activateExternalHrtf(pack.filePath, pack.name)
                    packAuditReport = playbackViewModel.auditExternalHrtfPack(pack.filePath)
                    packAuditName = pack.name
                    statusBanner = "Imported & activated ${pack.name} (${pack.directions} dirs, ${pack.taps} taps)"
                }.onFailure {
                    statusBanner = it.message ?: "Invalid .bin HRTF file"
                }
            }
        }
    }

    val isLiquidGlassOverlay = LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (isLiquidGlassOverlay) {
                    Modifier.background(IosGlassTokens.Bg)
                } else {
                    Modifier.background(
                        Brush.verticalGradient(
                            listOf(Color(0xF5070B18), Color(0xFA050814))
                        )
                    )
                }
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Arbital Extensions",
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = appSettings.activeExternalHrtfName?.let { "Active: $it" }
                            ?: "Active: MIT KEMAR (Built-in)",
                        color = accent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                ClayButton(
                    onClick = onDismiss,
                    cornerRadius = 999.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "Done",
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // 4-Tab Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .edgeFadedHorizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ExtensionHubTab.entries.forEach { tab ->
                    val selected = activeTab == tab
                    ClayButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            activeTab = tab
                        },
                        isAccent = selected,
                        cornerRadius = 999.dp,
                        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = tab.label,
                            color = if (selected) GlassClayTokens.TextOnAccent else GlassClayTokens.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            ExtensionAudioStatusBar(
                isHeadphones = outputDeviceType.isHeadphones,
                allowSpeakerPreview = allowSpeakerPreview,
                isHrtfEnabled = isHrtfEnabled,
                isHoldingStereoAB = isHoldingStereoAB,
                isPlaying = isPlaying,
                trackTitle = currentItem?.track?.title,
                accent = accent,
                onTogglePlayOrAudition = {
                    if (isPlaying) {
                        playbackViewModel.togglePlay()
                    } else {
                        playbackViewModel.ensureAudioPlayingForAudition()
                    }
                },
                onEnableSpeaker8D = {
                    playbackViewModel.setAllowSpeakerPreview(true)
                    playbackViewModel.setSpatialEnabled(true)
                },
                onTurn8DOn = { playbackViewModel.setSpatialEnabled(true) },
                onHoldStereoABChanged = { held ->
                    isHoldingStereoAB = held
                    playbackViewModel.setSpatialEnabled(!held)
                }
            )

            statusBanner?.let { msg ->
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 14.dp,
                    backgroundColor = accent.copy(alpha = 0.14f),
                    borderColor = accent.copy(alpha = 0.45f),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = msg,
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (activeTab) {
                    ExtensionHubTab.HEADS -> {
                        HrtfHeadsTabContent(
                            manifest = manifest,
                            isLoading = isLoadingManifest,
                            error = manifestError,
                            installedPacks = installedPacks,
                            activeExternalPath = appSettings.activeExternalHrtfPath,
                            downloadingId = downloadingId,
                            downloadProgress = downloadProgress,
                            disclaimerAccepted = disclaimerAccepted,
                            showRepoSettings = showRepoSettings,
                            customRepoUrl = customRepoUrl,
                            accent = accent,
                            onToggleDisclaimer = { accepted ->
                                disclaimerAccepted = accepted
                                extensions.setDisclaimerAccepted(accepted)
                            },
                            onToggleRepoSettings = { showRepoSettings = !showRepoSettings },
                            onRepoUrlChange = { customRepoUrl = it },
                            onSaveRepoUrl = {
                                extensions.setRegistryBaseUrl(customRepoUrl)
                                statusBanner = "Registry URL updated"
                                loadManifestNow()
                            },
                            onRetry = { loadManifestNow() },
                            onImportLocal = { localBinPicker.launch(arrayOf("application/octet-stream", "*/*")) },
                            onUseBuiltIn = {
                                playbackViewModel.useBuiltInKemarHrtf()
                                playbackViewModel.setSpatialEnabled(true)
                                statusBanner = "8D LIVE · Switched to built-in MIT KEMAR (128-tap DF-EQ)"
                            },
                            onActivateInstalled = { pack ->
                                val ok = playbackViewModel.activateExternalHrtf(pack.filePath, pack.name)
                                statusBanner = if (ok) "8D LIVE · Activated ${pack.name} (${pack.taps}-tap)" else "Failed to load ${pack.name}"
                            },
                            onUninstall = { pack ->
                                if (appSettings.activeExternalHrtfPath == pack.filePath) {
                                    playbackViewModel.useBuiltInKemarHrtf()
                                }
                                extensions.uninstallHrtfPack(pack.id)
                                refreshInstalled()
                                statusBanner = "Removed ${pack.name}"
                            },
                            onDownloadAndActivate = { remote ->
                                if (!disclaimerAccepted) {
                                    statusBanner = "Please accept the third-party dataset notice above before downloading."
                                    return@HrtfHeadsTabContent
                                }
                                scope.launch {
                                    downloadingId = remote.id
                                    downloadProgress = 0f
                                    extensions.downloadHrtfFile(
                                        id = remote.id,
                                        displayName = remote.name,
                                        license = remote.license,
                                        relativePath = remote.path,
                                        expectedSha256 = remote.sha256,
                                        toTempCache = false,
                                        onProgress = { downloadProgress = it }
                                    ).onSuccess { pack ->
                                        refreshInstalled()
                                        playbackViewModel.activateExternalHrtf(pack.filePath, pack.name)
                                        statusBanner = "Installed & activated ${pack.name} (${pack.taps}-tap DF-EQ)"
                                    }.onFailure { err ->
                                        statusBanner = "Download failed: ${err.message}"
                                    }
                                    downloadingId = null
                                }
                            },
                            packAuditReport = packAuditReport,
                            packAuditName = packAuditName,
                            onAuditPack = { pack ->
                                packAuditReport = playbackViewModel.auditExternalHrtfPack(pack.filePath)
                                packAuditName = pack.name
                            },
                            onNormalizeActiveDfEq = {
                                val ok = playbackViewModel.normalizeActiveHrtfDiffuseFieldEq()
                                statusBanner = if (ok) {
                                    "Applied inverse diffuse-field EQ normalization to active HRTF pack"
                                } else {
                                    "DF-EQ normalization unavailable for current pack"
                                }
                            }
                        )
                    }

                    ExtensionHubTab.BLIND_WIZARD -> {
                        BlindWizardTabContent(
                            manifest = manifest,
                            extensions = extensions,
                            isHeadphones = outputDeviceType.isHeadphones,
                            audioBalance = audioBalance,
                            disclaimerAccepted = disclaimerAccepted,
                            accent = accent,
                            callbacks = remember(playbackViewModel) {
                                BlindWizardCallbacks(
                                    onAcceptDisclaimer = {
                                        disclaimerAccepted = true
                                        extensions.setDisclaimerAccepted(true)
                                    },
                                    onPacksInstalled = { summary ->
                                        refreshInstalled()
                                        statusBanner = summary
                                    },
                                    onStartAuditionEngine = {
                                        playbackViewModel.setSpatialEnabled(true)
                                        playbackViewModel.setSpatialEnhancedElevation(true)
                                        playbackViewModel.ensureAudioPlayingForAudition()
                                    },
                                    onPreviewTempHrtf = { playbackViewModel.previewExternalHrtfTemp(it) },
                                    onStartDomeSweep = { playbackViewModel.startAuditionDomeSweep() },
                                    onStopDomeSweep = { playbackViewModel.stopAuditionSweep() },
                                    onActivateExternalHrtf = { path, name ->
                                        playbackViewModel.activateExternalHrtf(path, name)
                                    },
                                    onResetToDefaultKemar = {
                                        playbackViewModel.stopAuditionSweep()
                                        playbackViewModel.useBuiltInKemarHrtf()
                                        playbackViewModel.resetHrtfEarProfileToDefault()
                                    }
                                )
                            }
                        )
                    }

                    ExtensionHubTab.CALIBRATE -> {
                        SonicomPingCalibrationCard(
                            extensions = extensions,
                            isHeadphones = outputDeviceType.isHeadphones,
                            audioBalance = audioBalance,
                            disclaimerAccepted = disclaimerAccepted,
                            accent = accent,
                            callbacks = remember(playbackViewModel) {
                                SonicomPingCallbacks(
                                    onAcceptDisclaimer = {
                                        disclaimerAccepted = true
                                        extensions.setDisclaimerAccepted(true)
                                    },
                                    onInstalledAndActivated = { msg ->
                                        refreshInstalled()
                                        statusBanner = msg
                                    },
                                    onStartPingSession = { useOwnMusic ->
                                        playbackViewModel.startCalibrationPingSession(useOwnMusic = useOwnMusic)
                                    },
                                    onStopPingSession = { playbackViewModel.stopCalibrationPingSession() },
                                    onPreviewTempHrtf = { playbackViewModel.previewExternalHrtfTemp(it) },
                                    onSetPingPosition = { az, el ->
                                        playbackViewModel.setSpatialEnabled(true)
                                        playbackViewModel.setSpatialEnhancedElevation(true)
                                        playbackViewModel.setSpatialSourceSpherical(az, el, 1.15f)
                                    },
                                    onRestorePersistedHrtf = { playbackViewModel.restorePersistedHrtf() },
                                    onActivateExternalHrtf = { path, name ->
                                        playbackViewModel.activateExternalHrtf(path, name)
                                    },
                                    onResetToDefaultKemar = {
                                        playbackViewModel.useBuiltInKemarHrtf()
                                        playbackViewModel.resetHrtfEarProfileToDefault()
                                    }
                                )
                            }
                        )
                        HutubsKnnMatcherCard(
                            extensions = extensions,
                            disclaimerAccepted = disclaimerAccepted,
                            accent = accent,
                            callbacks = remember(playbackViewModel) {
                                HutubsMatcherCallbacks(
                                    onAcceptDisclaimer = {
                                        disclaimerAccepted = true
                                        extensions.setDisclaimerAccepted(true)
                                    },
                                    onInstalledAndActivated = { msg ->
                                        refreshInstalled()
                                        statusBanner = msg
                                    },
                                    onPreviewTempAndAudition = { path ->
                                        playbackViewModel.previewExternalHrtfTemp(path)
                                        playbackViewModel.ensureAudioPlayingForAudition()
                                        playbackViewModel.startAuditionDomeSweep()
                                    },
                                    onInstallAndActivate = { path, name ->
                                        playbackViewModel.stopAuditionSweep()
                                        playbackViewModel.activateExternalHrtf(path, name)
                                    },
                                    onResetToDefaultKemar = {
                                        playbackViewModel.stopAuditionSweep()
                                        playbackViewModel.useBuiltInKemarHrtf()
                                        playbackViewModel.resetHrtfEarProfileToDefault()
                                    }
                                )
                            }
                        )
                    }

                    ExtensionHubTab.PRESETS -> {
                        PresetsAndAutoEqTabContent(
                            extensions = extensions,
                            accent = accent,
                            onApplySoundstagePreset = { playbackViewModel.applySoundstagePreset(it) },
                            onApplyAutoEq = { playbackViewModel.applyCommunityAutoEq(it) },
                            onApplied = { statusBanner = it }
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}
