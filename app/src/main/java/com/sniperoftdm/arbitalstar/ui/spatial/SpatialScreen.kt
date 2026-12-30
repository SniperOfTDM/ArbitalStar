// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.spatial

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.sniperoftdm.arbitalstar.app.HrtfEarProfile
import com.sniperoftdm.arbitalstar.app.LiquidGlassNavStyle
import com.sniperoftdm.arbitalstar.app.UiThemeStyle
import com.sniperoftdm.arbitalstar.ui.common.AmbientGradientBackground
import com.sniperoftdm.arbitalstar.ui.common.MiniPlayerBar
import com.sniperoftdm.arbitalstar.ui.spatial.components.HeadphoneWarningBanner
import com.sniperoftdm.arbitalstar.ui.spatial.components.ProAcousticTunerCard
import com.sniperoftdm.arbitalstar.ui.spatial.components.ProAcousticTunerValues
import com.sniperoftdm.arbitalstar.ui.spatial.components.SpatialFlightPathCard
import com.sniperoftdm.arbitalstar.ui.spatial.components.SpatialHrtfModelAndEarTestCard
import com.sniperoftdm.arbitalstar.ui.spatial.components.SpatialPresetCarouselCard
import com.sniperoftdm.arbitalstar.ui.spatial.components.SpatialQuickPillsRow
import com.sniperoftdm.arbitalstar.ui.spatial.components.SpatialQuickPillsState
import com.sniperoftdm.arbitalstar.ui.spatial.components.SpatialReadoutsRow
import com.sniperoftdm.arbitalstar.ui.spatial.components.SpatialSnapPresetsCard
import com.sniperoftdm.arbitalstar.ui.spatial.components.SpatialTopBar
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette
import com.sniperoftdm.arbitalstar.ui.theme.LocalFullScreenOverlayCallback
import com.sniperoftdm.arbitalstar.ui.theme.LocalLiquidGlassNavStyle
import com.sniperoftdm.arbitalstar.ui.theme.LocalReducedGlassEffects
import com.sniperoftdm.arbitalstar.ui.theme.LocalScreenBackdrop
import com.sniperoftdm.arbitalstar.ui.theme.LocalUiThemeStyle
import com.sniperoftdm.arbitalstar.ui.viewmodel.PlaybackViewModel
import com.sniperoftdm.arbitalstar.ui.viewmodel.SpatialChoreography
import com.sniperoftdm.arbitalstar.ui.viewmodel.SpatialSnapPreset
import com.sniperoftdm.arbitalstar.ui.viewmodel.SpatialViewModel
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Composable
fun SpatialScreen(
    spatialViewModel: SpatialViewModel,
    playbackViewModel: PlaybackViewModel,
    onNavigateBack: () -> Unit,
    onOpenPlayer: () -> Unit
) {
    val currentItem by playbackViewModel.currentItem.collectAsStateWithLifecycle()
    val isPlaying by playbackViewModel.isPlaying.collectAsStateWithLifecycle()
    val showDemoPrompt by playbackViewModel.showDemoPrompt.collectAsStateWithLifecycle()
    val isHrtfEnabled by spatialViewModel.isHrtfEnabled.collectAsStateWithLifecycle()
    val outputDeviceType by spatialViewModel.outputDeviceType.collectAsStateWithLifecycle()
    val allowSpeakerPreview by spatialViewModel.allowSpeakerPreview.collectAsStateWithLifecycle()
    val enhancedElevation by spatialViewModel.enhancedElevation.collectAsStateWithLifecycle()
    val audioGlazeEnabled by playbackViewModel.audioGlazeEnabled.collectAsStateWithLifecycle()
    val orbitSpeed by spatialViewModel.orbitSpeed.collectAsStateWithLifecycle()
    val activeChoreography by spatialViewModel.activeChoreography.collectAsStateWithLifecycle()
    val gyroStatusMessage by spatialViewModel.gyroStatusMessage.collectAsStateWithLifecycle()
    val activeSnapPreset by spatialViewModel.activeSnapPreset.collectAsStateWithLifecycle()
    val isComparingStereo by spatialViewModel.isComparingStereo.collectAsStateWithLifecycle()
    val appSettings by playbackViewModel.appSettings.collectAsStateWithLifecycle()
    val activeEarProfile = appSettings.hrtfEarProfile
    val activeExternalName = appSettings.activeExternalHrtfName
    val wideStereoSpatial = appSettings.wideStereoSpatial
    val stereoSpreadDeg = appSettings.stereoSpreadDeg
    val spatialRoomMode = appSettings.spatialRoomMode
    val roomSize = appSettings.roomSize
    val roomDamping = appSettings.roomDamping
    val bassAnchorEnabled = appSettings.bassAnchorEnabled

    var earTestSecondsLeft by remember { mutableIntStateOf(0) }
    var earTestJob by remember { mutableStateOf<Job?>(null) }
    var earTestCandidate by remember { mutableStateOf<HrtfEarProfile?>(null) }
    var datasetPreviewLabel by remember { mutableStateOf<String?>(null) }
    var datasetPreviewJob by remember { mutableStateOf<Job?>(null) }
    var acousticTunerExpanded by remember { mutableStateOf(false) }
    var extensionsTab by remember { mutableStateOf<ExtensionHubTab?>(null) }

    // If the user leaves SpatialScreen mid-ear-test or while holding Stereo A/B, restore cleanly
    DisposableEffect(Unit) {
        onDispose {
            spatialViewModel.setCompareStereoHeld(false)
            if (earTestSecondsLeft > 0) {
                earTestJob?.cancel()
                playbackViewModel.restorePersistedEarProfile()
            }
        }
    }

    val accent = LocalArtworkPalette.current.accent
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    // Live polled visualization state (per-frame while screen is visible)
    var displayAzimuth by remember { mutableFloatStateOf(0f) }
    var displayDistanceM by remember { mutableFloatStateOf(1.0f) }
    var displayElevationDeg by remember { mutableFloatStateOf(0f) }
    var liveRmsEnergy by remember { mutableFloatStateOf(0f) }
    var liveRmsLeft by remember { mutableFloatStateOf(0f) }
    var liveRmsRight by remember { mutableFloatStateOf(0f) }
    var lastDtSec by remember { mutableFloatStateOf(0.016f) }
    var frameTick by remember { mutableIntStateOf(0) }
    var snapAnimJob by remember { mutableStateOf<Job?>(null) }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var lastFrameNs = 0L
            while (isActive) {
                withFrameNanos { nowNs ->
                    if (lastFrameNs != 0L) {
                        lastDtSec = ((nowNs - lastFrameNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                    }
                    lastFrameNs = nowNs

                    val viz = spatialViewModel.pollVisualizationState()
                    displayAzimuth = ((viz.spherical.azimuthDeg % 360f) + 360f) % 360f
                    displayDistanceM = viz.spherical.distance.coerceIn(0f, SpatialViewModel.MAX_DISTANCE_M)
                    displayElevationDeg = viz.spherical.elevationDeg.coerceIn(
                        SpatialViewModel.MIN_ELEVATION,
                        SpatialViewModel.MAX_ELEVATION
                    )
                    liveRmsLeft = viz.rmsLeft.coerceIn(0f, 1f)
                    liveRmsRight = viz.rmsRight.coerceIn(0f, 1f)
                    liveRmsEnergy = ((liveRmsLeft + liveRmsRight) * 0.5f).coerceIn(0f, 1f)
                    frameTick++
                }
            }
        }
    }

    val hrtfVisualActive = isHrtfEnabled || isComparingStereo
    val controlsAlpha by animateFloatAsState(
        targetValue = if (hrtfVisualActive) 1f else 0.52f,
        animationSpec = tween(260),
        label = "spatialControlsAlpha"
    )

    fun animateSnapTo(preset: SpatialSnapPreset) {
        if (!isHrtfEnabled) return
        snapAnimJob?.cancel()
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)

        val startAz = displayAzimuth
        val targetAz = preset.azimuthDeg
        // Shortest signed angular delta in [-180, 180]
        var deltaAz = targetAz - startAz
        if (deltaAz > 180f) deltaAz -= 360f
        if (deltaAz < -180f) deltaAz += 360f

        val startDist = displayDistanceM
        val targetDist = if (startDist > 0.75f) startDist.coerceIn(0.9f, 2.85f) else 2.16f
        val startEl = displayElevationDeg
        val targetEl = preset.elevationDeg

        snapAnimJob = scope.launch {
            val anim = Animatable(0f)
            anim.animateTo(
                targetValue = 1f,
                animationSpec = spring(stiffness = 195f, dampingRatio = 0.76f)
            ) {
                val t = value
                val az = ((startAz + deltaAz * t) % 360f + 360f) % 360f
                val dist = startDist + (targetDist - startDist) * t
                val el = startEl + (targetEl - startEl) * t
                spatialViewModel.pushSnapStep(az, el, dist, preset)
            }
        }
    }

    fun animateElevationToZero() {
        if (!isHrtfEnabled) return
        snapAnimJob?.cancel()
        datasetPreviewJob?.cancel()
        datasetPreviewLabel = null
        val startEl = displayElevationDeg
        snapAnimJob = scope.launch {
            val anim = Animatable(startEl)
            anim.animateTo(
                targetValue = 0f,
                animationSpec = spring(stiffness = 220f, dampingRatio = 0.78f)
            ) {
                spatialViewModel.setElevation(value)
            }
        }
    }

    val isLiquidGlass = LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS
    val hasBottomPillBar = isLiquidGlass && LocalLiquidGlassNavStyle.current == LiquidGlassNavStyle.GLASS_PILL_BAR
    val useLocalBackdrop = isLiquidGlass && !hasBottomPillBar && !LocalReducedGlassEffects.current
    val spatialBackdrop = rememberLayerBackdrop()
    val onOverlayVisibilityChanged = LocalFullScreenOverlayCallback.current

    DisposableEffect(extensionsTab != null) {
        onOverlayVisibilityChanged(extensionsTab != null)
        onDispose { onOverlayVisibilityChanged(false) }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (useLocalBackdrop) Modifier.layerBackdrop(spatialBackdrop) else Modifier)
        ) {
            AmbientGradientBackground()

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = if (hasBottomPillBar) 196.dp else 116.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SpatialTopBar(
                    isHrtfEnabled = isHrtfEnabled,
                    isHeadphones = outputDeviceType.isHeadphones,
                    allowSpeakerPreview = allowSpeakerPreview,
                    activeExternalName = activeExternalName,
                    accent = accent,
                    onSelectHrtf = { enabled ->
                        snapAnimJob?.cancel()
                        datasetPreviewJob?.cancel()
                        datasetPreviewLabel = null
                        spatialViewModel.setHrtfEnabled(enabled)
                    }
                )

                HeadphoneWarningBanner(
                    visible = !outputDeviceType.isHeadphones,
                    allowSpeakerPreview = allowSpeakerPreview,
                    accent = accent,
                    onToggleSpeakerPreview = { spatialViewModel.setAllowSpeakerPreview(!allowSpeakerPreview) }
                )

                SpatialPresetCarouselCard(
                    activePresetId = appSettings.activeSpatialPresetId,
                    customPresets = appSettings.customSpatialPresets,
                    accent = accent,
                    onSelectPreset = { preset -> playbackViewModel.applySpatialPreset(preset) },
                    onSaveCustomPreset = { preset -> playbackViewModel.saveCustomSpatialPreset(preset) }
                )

                // CENTER: Interactive 3D Circular Stage + Vertical Altitude Rail + Compare & 3D Depth Mode
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SpatialStageCanvas(
                            azimuthDeg = displayAzimuth,
                            distanceM = displayDistanceM,
                            elevationDeg = displayElevationDeg,
                            rmsEnergy = liveRmsEnergy,
                            rmsLeft = liveRmsLeft,
                            rmsRight = liveRmsRight,
                            isHrtfEnabled = isHrtfEnabled,
                            isGyroLockActive = activeChoreography == SpatialChoreography.GYRO_LOCK,
                            dtSec = lastDtSec,
                            frameTick = frameTick,
                            accent = accent,
                            onDragStart = {
                                snapAnimJob?.cancel()
                                datasetPreviewJob?.cancel()
                                datasetPreviewLabel = null
                            },
                            onDragSpherical = { az, distM ->
                                val absEl = abs(displayElevationDeg)
                                val dragEl = if (absEl > 72f && distM > 0.22f) {
                                    val sign = if (displayElevationDeg >= 0f) 1f else -1f
                                    val radialFrac = ((distM - 0.22f) / (SpatialViewModel.MAX_DISTANCE_M - 0.22f))
                                        .coerceIn(0f, 1f)
                                    sign * (72f - radialFrac * 38f)
                                } else {
                                    displayElevationDeg
                                }
                                spatialViewModel.setSourceSpherical(az, dragEl, distM)
                            },
                            onDragEnd = {},
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .widthIn(max = 276.dp)
                        )

                        Spacer(Modifier.width(10.dp))

                        VerticalAltitudeRail(
                            elevationDeg = displayElevationDeg,
                            enabled = isHrtfEnabled,
                            accent = accent,
                            onElevationChange = { deg ->
                                snapAnimJob?.cancel()
                                spatialViewModel.setElevation(deg)
                            },
                            onResetToZero = { animateElevationToZero() },
                            railHeight = 224.dp
                        )
                    }

                    if (hrtfVisualActive) {
                        SpatialQuickPillsRow(
                            state = SpatialQuickPillsState(
                                isComparingStereo = isComparingStereo,
                                wideStereoSpatial = wideStereoSpatial,
                                spatialRoomMode = spatialRoomMode,
                                bassAnchorEnabled = bassAnchorEnabled,
                                enhancedElevation = enhancedElevation,
                                audioGlazeEnabled = audioGlazeEnabled
                            ),
                            accent = accent,
                            onSetCompareStereoHeld = { spatialViewModel.setCompareStereoHeld(it) },
                            onToggleWideStereo = { playbackViewModel.setWideStereoSpatial(!wideStereoSpatial) },
                            onCycleRoomMode = { playbackViewModel.setSpatialRoomMode(spatialRoomMode.next()) },
                            onToggleBassAnchor = { playbackViewModel.setBassAnchorEnabled(!bassAnchorEnabled) },
                            onToggleEnhancedElevation = { spatialViewModel.setEnhancedElevation(!enhancedElevation) },
                            onToggleAudioGlaze = { playbackViewModel.setAudioGlazeEnabled(!audioGlazeEnabled) }
                        )
                    }
                }

                SpatialReadoutsRow(
                    displayAzimuth = displayAzimuth,
                    displayDistanceM = displayDistanceM,
                    displayElevationDeg = displayElevationDeg,
                    controlsAlpha = controlsAlpha,
                    accent = accent
                )

                SpatialFlightPathCard(
                    hrtfVisualActive = hrtfVisualActive,
                    controlsAlpha = controlsAlpha,
                    activeChoreography = activeChoreography,
                    gyroStatusMessage = gyroStatusMessage,
                    orbitSpeed = orbitSpeed,
                    accent = accent,
                    onRecenterGyro = { spatialViewModel.recenterGyro() },
                    onSelectChoreography = { mode ->
                        snapAnimJob?.cancel()
                        datasetPreviewJob?.cancel()
                        datasetPreviewLabel = null
                        spatialViewModel.selectChoreography(mode)
                    },
                    onSetOrbitSpeed = { spatialViewModel.setOrbitSpeed(it) }
                )

                ProAcousticTunerCard(
                    expanded = acousticTunerExpanded,
                    isHrtfEnabled = isHrtfEnabled,
                    controlsAlpha = controlsAlpha,
                    values = ProAcousticTunerValues(
                        distanceM = displayDistanceM,
                        elevationDeg = displayElevationDeg,
                        stereoSpreadDeg = stereoSpreadDeg,
                        roomSize = roomSize,
                        roomDamping = roomDamping,
                        roomPreset = appSettings.roomPreset,
                        roomRt60Sec = appSettings.roomRt60Sec,
                        roomSizeMeters = appSettings.roomSizeMeters,
                        roomMixTimeMs = appSettings.roomMixTimeMs,
                        wallMaterial = appSettings.wallMaterial,
                        wallDampingLow = appSettings.wallDampingLow,
                        wallDampingMid = appSettings.wallDampingMid,
                        wallDampingHigh = appSettings.wallDampingHigh,
                        roomDryWetRatio = appSettings.roomDryWetRatio,
                        roomAirAbsorption = appSettings.roomAirAbsorption,
                        roomListenerOffsetX = appSettings.roomListenerOffsetX,
                        earlyReflectionHrtf = appSettings.earlyReflectionHrtf,
                        dopplerEnabled = appSettings.dopplerEnabled,
                        minPhaseHrirEnabled = appSettings.minPhaseHrirEnabled,
                        magnitudeItdInterpEnabled = appSettings.magnitudeItdInterpEnabled,
                        nearFieldHrtfEnabled = appSettings.nearFieldHrtfEnabled,
                        pinnaNotchEnabled = appSettings.pinnaNotchEnabled,
                        elevationEqEnabled = appSettings.elevationEqEnabled,
                        frontBackEqEnabled = appSettings.frontBackEqEnabled
                    ),
                    accent = accent,
                    onToggleExpanded = { acousticTunerExpanded = !acousticTunerExpanded },
                    onSetDistance = {
                        snapAnimJob?.cancel()
                        spatialViewModel.setDistance(it)
                    },
                    onSetElevation = {
                        snapAnimJob?.cancel()
                        spatialViewModel.setElevation(it)
                    },
                    onSetStereoSpreadDeg = { playbackViewModel.setStereoSpreadDeg(it) },
                    onSetRoomSize = { playbackViewModel.setRoomSize(it) },
                    onSetRoomDamping = { playbackViewModel.setRoomDamping(it) },
                    onSelectRoomPreset = { playbackViewModel.setRoomPreset(it) },
                    onSelectWallMaterial = { playbackViewModel.setWallMaterial(it) },
                    onSetRoomRt60 = { playbackViewModel.setRoomRt60Sec(it) },
                    onSetRoomSizeMeters = { playbackViewModel.setRoomSizeMeters(it) },
                    onSetRoomMixTimeMs = { playbackViewModel.setRoomMixTimeMs(it) },
                    onSetWallDamping3Band = { l, m, h -> playbackViewModel.setWallDamping3Band(l, m, h) },
                    onSetRoomDryWet = { playbackViewModel.setRoomDryWetRatio(it) },
                    onSetRoomAirAbsorption = { playbackViewModel.setRoomAirAbsorption(it) },
                    onSetRoomListenerOffsetX = { playbackViewModel.setRoomListenerOffsetX(it) },
                    onSetEarlyReflectionHrtf = { playbackViewModel.setEarlyReflectionHrtf(it) },
                    onSetDopplerEnabled = { playbackViewModel.setDopplerEnabled(it) },
                    onSetMinPhaseHrir = { playbackViewModel.setMinPhaseHrirEnabled(it) },
                    onSetMagnitudeItdInterp = { playbackViewModel.setMagnitudeItdInterpEnabled(it) },
                    onSetNearFieldHrtf = { playbackViewModel.setNearFieldHrtfEnabled(it) },
                    onSetPinnaNotch = { playbackViewModel.setPinnaNotchEnabled(it) },
                    onSetElevationEq = { playbackViewModel.setElevationEqEnabled(it) },
                    onSetFrontBackEq = { playbackViewModel.setFrontBackEqEnabled(it) },
                    onNormalizeDfEq = { playbackViewModel.normalizeActiveHrtfDiffuseFieldEq() }
                )

                SpatialSnapPresetsCard(
                    activeSnapPreset = activeSnapPreset,
                    isHrtfEnabled = isHrtfEnabled,
                    controlsAlpha = controlsAlpha,
                    accent = accent,
                    onSnapTo = { animateSnapTo(it) }
                )

                SpatialHrtfModelAndEarTestCard(
                    controlsAlpha = controlsAlpha,
                    datasetPreviewLabel = datasetPreviewLabel,
                    activeExternalName = activeExternalName,
                    activeEarProfile = activeEarProfile,
                    earTestSecondsLeft = earTestSecondsLeft,
                    earTestCandidate = earTestCandidate,
                    accent = accent,
                    onUseBuiltInKemar = { playbackViewModel.useBuiltInKemarHrtf() },
                    onOpenExtensions = { extensionsTab = ExtensionHubTab.HEADS },
                    onResetEarProfile = { playbackViewModel.resetHrtfEarProfileToDefault() },
                    onToggleEarTest = {
                        if (earTestSecondsLeft > 0) {
                            earTestJob?.cancel()
                            earTestJob = null
                            earTestSecondsLeft = 0
                            earTestCandidate?.let { playbackViewModel.setHrtfEarProfile(it) }
                            earTestCandidate = null
                            spatialViewModel.selectChoreography(SpatialChoreography.MANUAL)
                        } else {
                            if (!isHrtfEnabled) spatialViewModel.setHrtfEnabled(true)
                            spatialViewModel.setEnhancedElevation(true)
                            if (activeChoreography != SpatialChoreography.DOME_FLYOVER) {
                                spatialViewModel.selectChoreography(SpatialChoreography.DOME_FLYOVER)
                            }
                            earTestCandidate = activeEarProfile
                            earTestJob?.cancel()
                            earTestJob = scope.launch {
                                for (sec in 30 downTo 1) {
                                    earTestSecondsLeft = sec
                                    delay(1000L)
                                }
                                earTestSecondsLeft = 0
                                earTestCandidate?.let { playbackViewModel.setHrtfEarProfile(it) }
                                earTestCandidate = null
                                spatialViewModel.selectChoreography(SpatialChoreography.MANUAL)
                            }
                        }
                    },
                    onSelectEarProfile = { profile ->
                        if (earTestSecondsLeft > 0) {
                            earTestCandidate = profile
                            playbackViewModel.previewHrtfPinnaScale(profile.pinnaScale)
                        } else {
                            playbackViewModel.setHrtfEarProfile(profile)
                        }
                    }
                )
            }
        }

        // Persistent Now Playing Mini-Bar (sibling of spatialBackdrop for real Liquid Glass refraction)
        CompositionLocalProvider(
            LocalScreenBackdrop provides if (useLocalBackdrop) spatialBackdrop else null
        ) {
            MiniPlayerBar(
                track = currentItem?.track,
                isPlaying = isPlaying,
                artworkLoader = playbackViewModel.artworkLoader,
                onBack = onNavigateBack,
                onOpenPlayer = onOpenPlayer,
                onTogglePlay = { playbackViewModel.togglePlay() },
                onNext = { playbackViewModel.next() },
                onPlayDemo = { playbackViewModel.playDemoShowcase() },
                showDemoPrompt = showDemoPrompt,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }

        extensionsTab?.let { tab ->
            HrtfExtensionsOverlay(
                initialTab = tab,
                playbackViewModel = playbackViewModel,
                spatialViewModel = spatialViewModel,
                onDismiss = { extensionsTab = null }
            )
        }
    }
}
