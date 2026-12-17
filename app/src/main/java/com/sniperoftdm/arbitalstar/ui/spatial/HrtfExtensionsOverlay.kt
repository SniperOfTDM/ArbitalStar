package com.sniperoftdm.arbitalstar.ui.spatial

import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import kotlin.math.abs
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import com.sniperoftdm.arbitalstar.ui.common.edgeFadedHorizontalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sniperoftdm.arbitalstar.app.CommunityAutoEqProfile
import com.sniperoftdm.arbitalstar.app.CommunitySoundstagePreset
import com.sniperoftdm.arbitalstar.app.ExtensionManifest
import com.sniperoftdm.arbitalstar.app.HutubsCalibrationTable
import com.sniperoftdm.arbitalstar.app.InstalledHrtfPack
import com.sniperoftdm.arbitalstar.app.RemoteHrtfPack
import com.sniperoftdm.arbitalstar.app.SonicomArchetype
import com.sniperoftdm.arbitalstar.app.UiThemeStyle
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.ClaySlider
import com.sniperoftdm.arbitalstar.ui.common.ClayToggleSwitch
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.IosGlassTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette
import com.sniperoftdm.arbitalstar.ui.theme.LocalUiThemeStyle
import com.sniperoftdm.arbitalstar.ui.viewmodel.PlaybackViewModel
import com.sniperoftdm.arbitalstar.ui.viewmodel.SpatialViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.random.Random

enum class ExtensionHubTab(val label: String) {
    HEADS("HRTF Heads"),
    BLIND_WIZARD("Blind Test"),
    CALIBRATE("Calibrate"),
    PRESETS("EQ & Stages")
}

private enum class PingDot(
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

@Composable
fun HrtfExtensionsOverlay(
    initialTab: ExtensionHubTab = ExtensionHubTab.HEADS,
    playbackViewModel: PlaybackViewModel,
    spatialViewModel: SpatialViewModel? = null,
    onDismiss: () -> Unit
) {
    val accent = LocalArtworkPalette.current.accent
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val extensions = playbackViewModel.extensionsManager
    val appSettings by playbackViewModel.appSettings.collectAsStateWithLifecycle()
    val isPlaying by playbackViewModel.isPlaying.collectAsStateWithLifecycle()
    val currentItem by playbackViewModel.currentItem.collectAsStateWithLifecycle()
    val isHrtfEnabled by playbackViewModel.isHrtfEnabled.collectAsStateWithLifecycle()
    val outputDeviceType by playbackViewModel.outputDeviceType.collectAsStateWithLifecycle()
    val allowSpeakerPreview by playbackViewModel.allowSpeakerPreview.collectAsStateWithLifecycle()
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

            // Live 8D Audio Engine Status + Instant Play/Pause + Hold Stereo A/B Bar
            val isSpeakerLocked = !outputDeviceType.isHeadphones && !allowSpeakerPreview
            val is8dActiveNow = isHrtfEnabled && !isSpeakerLocked && !isHoldingStereoAB
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 16.dp,
                borderColor = if (is8dActiveNow) accent.copy(alpha = 0.50f) else Color(0x55FFB020),
                backgroundColor = if (is8dActiveNow) accent.copy(alpha = 0.10f) else Color(0x1AFFB020),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = when {
                                    isHoldingStereoAB -> "STEREO A/B · DRY BYPASS HELD"
                                    isSpeakerLocked -> "SPEAKER OUTPUT · 8D BYPASSED"
                                    isHrtfEnabled -> "8D HRTF LIVE · ${if (outputDeviceType.isHeadphones) "HEADPHONES" else "SPEAKER PREVIEW"}"
                                    else -> "8D HRTF OFF · TAP TO CONNECT"
                                },
                                color = if (is8dActiveNow) accent else Color(0xFFFFD070),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.7.sp
                            )
                            Text(
                                text = currentItem?.track?.title ?: "No track loaded (tap Play to start audition)",
                                color = GlassClayTokens.TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ClayButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (isPlaying) {
                                        playbackViewModel.togglePlay()
                                    } else {
                                        playbackViewModel.ensureAudioPlayingForAudition()
                                    }
                                },
                                cornerRadius = 999.dp,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = if (isPlaying) "Pause" else "Play",
                                    color = GlassClayTokens.TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (isSpeakerLocked) {
                                ClayButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        playbackViewModel.setAllowSpeakerPreview(true)
                                        playbackViewModel.setSpatialEnabled(true)
                                    },
                                    isAccent = true,
                                    cornerRadius = 999.dp,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = "Enable 8D",
                                        color = GlassClayTokens.TextOnAccent,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            } else if (!isHrtfEnabled) {
                                ClayButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        playbackViewModel.setSpatialEnabled(true)
                                    },
                                    isAccent = true,
                                    cornerRadius = 999.dp,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = "Turn 8D ON",
                                        color = GlassClayTokens.TextOnAccent,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (isHoldingStereoAB) accent else Color(0x22FFFFFF))
                                        .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                                        .pointerInput(Unit) {
                                            awaitEachGesture {
                                                awaitFirstDown(requireUnconsumed = false)
                                                isHoldingStereoAB = true
                                                playbackViewModel.setSpatialEnabled(false)
                                                waitForUpOrCancellation()
                                                isHoldingStereoAB = false
                                                playbackViewModel.setSpatialEnabled(true)
                                            }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (isHoldingStereoAB) "Stereo" else "Hold A/B",
                                        color = if (isHoldingStereoAB) GlassClayTokens.TextOnAccent else accent,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }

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
                            }
                        )
                    }

                    ExtensionHubTab.BLIND_WIZARD -> {
                        BlindWizardTabContent(
                            manifest = manifest,
                            isPlaying = isPlaying,
                            playbackViewModel = playbackViewModel,
                            spatialViewModel = spatialViewModel,
                            disclaimerAccepted = disclaimerAccepted,
                            accent = accent,
                            onAcceptDisclaimer = {
                                disclaimerAccepted = true
                                extensions.setDisclaimerAccepted(true)
                            },
                            onPacksInstalled = { summary ->
                                refreshInstalled()
                                statusBanner = summary
                            }
                        )
                    }

                    ExtensionHubTab.CALIBRATE -> {
                        CalibrateTabContent(
                            playbackViewModel = playbackViewModel,
                            spatialViewModel = spatialViewModel,
                            isPlaying = isPlaying,
                            disclaimerAccepted = disclaimerAccepted,
                            accent = accent,
                            onAcceptDisclaimer = {
                                disclaimerAccepted = true
                                extensions.setDisclaimerAccepted(true)
                            },
                            onInstalledAndActivated = { msg ->
                                refreshInstalled()
                                statusBanner = msg
                            }
                        )
                    }

                    ExtensionHubTab.PRESETS -> {
                        PresetsAndAutoEqTabContent(
                            playbackViewModel = playbackViewModel,
                            accent = accent,
                            onApplied = { statusBanner = it }
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun HrtfHeadsTabContent(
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
    onDownloadAndActivate: (RemoteHrtfPack) -> Unit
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

@Composable
private fun BlindWizardTabContent(
    manifest: ExtensionManifest?,
    isPlaying: Boolean,
    playbackViewModel: PlaybackViewModel,
    spatialViewModel: SpatialViewModel?,
    disclaimerAccepted: Boolean,
    accent: Color,
    onAcceptDisclaimer: () -> Unit,
    onPacksInstalled: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val extensions = playbackViewModel.extensionsManager
    val outputDeviceType by playbackViewModel.outputDeviceType.collectAsStateWithLifecycle()
    val audioBalance by playbackViewModel.audioBalance.collectAsStateWithLifecycle()
    val systemMonoAudio = remember(outputDeviceType, audioBalance) {
        runCatching {
            Settings.System.getInt(context.contentResolver, "master_mono", 0) == 1
        }.getOrDefault(false)
    }
    var confirmedBothEars by remember { mutableStateOf(false) }

    val setupWarning: String? = when {
        !outputDeviceType.isHeadphones ->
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
            playbackViewModel.stopAuditionSweep()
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
                    checked = confirmedBothEars && outputDeviceType.isHeadphones,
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
                        if (!disclaimerAccepted) onAcceptDisclaimer()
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
                                playbackViewModel.setSpatialEnabled(true)
                                playbackViewModel.setSpatialEnhancedElevation(true)
                                playbackViewModel.ensureAudioPlayingForAudition()
                                val first = shuffledCandidates.first()
                                auditioningId = first.id
                                tempPaths[first.id]?.let { playbackViewModel.previewExternalHrtfTemp(it) }
                                if (orbitAuditionEnabled) {
                                    playbackViewModel.startAuditionDomeSweep()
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
                        playbackViewModel.startAuditionDomeSweep()
                    } else {
                        playbackViewModel.stopAuditionSweep()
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
        val codeNames = listOf("Model A", "Model B", "Model C", "Model D", "Model E")
        shuffledCandidates.forEachIndexed { idx, pack ->
            val isListening = auditioningId == pack.id
            val isLiked = likedIds[pack.id] == true
            val isPrimary = primaryId == pack.id
            val title = if (hideBrandNames && !revealed) {
                codeNames.getOrElse(idx) { "Model ${idx + 1}" }
            } else {
                "${codeNames.getOrElse(idx) { "" }} · ${pack.name}"
            }

            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        auditioningId = pack.id
                        playbackViewModel.setSpatialEnabled(true)
                        playbackViewModel.ensureAudioPlayingForAudition()
                        tempPaths[pack.id]?.let { playbackViewModel.previewExternalHrtfTemp(it) }
                        if (orbitAuditionEnabled) {
                            playbackViewModel.startAuditionDomeSweep()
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
                    if (!canSaveCalibration) {
                        onPacksInstalled(setupWarning ?: "Connect both stereo headphones before saving.")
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
                    playbackViewModel.stopAuditionSweep()
                    activePack?.let { playbackViewModel.activateExternalHrtf(it.filePath, it.name) }
                    auditionReady = false
                    revealed = false
                    onPacksInstalled("Installed $installedCount pack(s) · Active: ${activePack?.name ?: "MIT KEMAR"}")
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
                playbackViewModel.stopAuditionSweep()
                playbackViewModel.useBuiltInKemarHrtf()
                playbackViewModel.resetHrtfEarProfileToDefault()
                extensions.clearTempPreviews()
                auditionReady = false
                revealed = false
                onPacksInstalled("Reset to default built-in MIT KEMAR (Balanced 1.00x)")
            },
            cornerRadius = 14.dp,
            contentPadding = PaddingValues(vertical = 9.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Reset to Default (MIT KEMAR)", color = GlassClayTokens.TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun CalibrateTabContent(
    playbackViewModel: PlaybackViewModel,
    spatialViewModel: SpatialViewModel?,
    isPlaying: Boolean,
    disclaimerAccepted: Boolean,
    accent: Color,
    onAcceptDisclaimer: () -> Unit,
    onInstalledAndActivated: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val extensions = playbackViewModel.extensionsManager
    val outputDeviceType by playbackViewModel.outputDeviceType.collectAsStateWithLifecycle()
    val audioBalance by playbackViewModel.audioBalance.collectAsStateWithLifecycle()
    val systemMonoAudio = remember(outputDeviceType, audioBalance) {
        runCatching {
            Settings.System.getInt(context.contentResolver, "master_mono", 0) == 1
        }.getOrDefault(false)
    }
    val pingSetupUnsuitableReason: String? = when {
        !outputDeviceType.isHeadphones ->
            "Phone speaker detected — connect stereo headphones (both ears) to calibrate accurately. Speaker runs are not saved."
        systemMonoAudio ->
            "Android Mono Audio is active — disable Mono Audio in system settings before calibrating."
        abs(audioBalance) > 0.35f ->
            "L/R audio balance is off-center (${(audioBalance * 100).roundToInt()}%) — center balance before calibrating."
        else -> null
    }

    // --- PART 1: SONICOM 10-Step 5-Dot Directional Ping Game ---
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
            playbackViewModel.stopCalibrationPingSession()
        }
    }

    fun triggerPingRound(roundNum: Int) {
        if (archetypes.isEmpty()) return
        val candIdx = (roundNum - 1) % archetypes.size
        // Start with crystal-clear Left / Right so user immediately confirms 3D ping is active,
        // then test Overhead, Behind & Front where ear-specific pinna cues matter most!
        val dotOrder = listOf(
            PingDot.LEFT, PingDot.RIGHT, PingDot.OVERHEAD, PingDot.BEHIND, PingDot.FRONT,
            PingDot.OVERHEAD, PingDot.LEFT, PingDot.BEHIND, PingDot.RIGHT, PingDot.OVERHEAD
        )
        val target = dotOrder[(roundNum - 1) % dotOrder.size]
        currentCandidateIdx = candIdx
        currentTargetDot = target
        pingRound = roundNum

        archPaths[candIdx]?.let { playbackViewModel.previewExternalHrtfTemp(it) }
        playbackViewModel.setSpatialEnabled(true)
        playbackViewModel.setSpatialEnhancedElevation(true)
        playbackViewModel.setSpatialSourceSpherical(target.azimuthDeg, target.elevationDeg, 1.15f)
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
            playbackViewModel.stopCalibrationPingSession()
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
                        if (!disclaimerAccepted) onAcceptDisclaimer()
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
                                    playbackViewModel.startCalibrationPingSession(useOwnMusic = useOwnMusicForPing)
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
                            playbackViewModel.stopCalibrationPingSession()
                            playbackViewModel.restorePersistedHrtf()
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
                // Interactive 5-Dot Spatial Layout (Top=Front, Center=Overhead, Left/Right, Bottom=Behind)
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
                        listOf(PingDot.LEFT, PingDot.OVERHEAD, PingDot.RIGHT).forEach { dot ->
                            PingDotButton(dot, accent) { handlePingGuess(it) }
                        }
                    }
                    PingDotButton(PingDot.BEHIND, accent) { handlePingGuess(it) }
                }
            } else {
                // Results card — guard against unsuitable setups (speaker / 1 earbud) and unreliable (all-same / random) answers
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
                                playbackViewModel.restorePersistedHrtf()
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
                                playbackViewModel.useBuiltInKemarHrtf()
                                playbackViewModel.resetHrtfEarProfileToDefault()
                                extensions.clearTempPreviews()
                                onInstalledAndActivated("Reset to default MIT KEMAR (Balanced 1.00x)")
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
                                playbackViewModel.restorePersistedHrtf()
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
                                    playbackViewModel.activateExternalHrtf(installed.filePath, installed.name)
                                    onInstalledAndActivated("Installed & activated ${winner.name}")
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
                            playbackViewModel.useBuiltInKemarHrtf()
                            playbackViewModel.resetHrtfEarProfileToDefault()
                            extensions.clearTempPreviews()
                            onInstalledAndActivated("Reset to default MIT KEMAR (Balanced 1.00x)")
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

    // --- PART 2: HUTUBS Anthropometric Visual KNN Matcher ---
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
                                    if (!disclaimerAccepted) onAcceptDisclaimer()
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
                                            playbackViewModel.previewExternalHrtfTemp(pack.filePath)
                                            playbackViewModel.ensureAudioPlayingForAudition()
                                            playbackViewModel.startAuditionDomeSweep()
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
                                    if (!disclaimerAccepted) onAcceptDisclaimer()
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
                                            playbackViewModel.stopAuditionSweep()
                                            playbackViewModel.activateExternalHrtf(pack.filePath, pack.name)
                                            onInstalledAndActivated("Calibrated & activated ${pack.name} ($pct% match)")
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
                        playbackViewModel.stopAuditionSweep()
                        playbackViewModel.useBuiltInKemarHrtf()
                        playbackViewModel.resetHrtfEarProfileToDefault()
                        onInstalledAndActivated("Reset ear matcher to default MIT KEMAR (Balanced 1.00x)")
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

@Composable
private fun PresetsAndAutoEqTabContent(
    playbackViewModel: PlaybackViewModel,
    accent: Color,
    onApplied: (String) -> Unit
) {
    val extensions = playbackViewModel.extensionsManager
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
                        playbackViewModel.applySoundstagePreset(preset)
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
                    playbackViewModel.applyCommunityAutoEq(profile)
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
