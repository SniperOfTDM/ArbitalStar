package com.sniperoftdm.arbitalstar.ui.spatial

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.sniperoftdm.arbitalstar.app.HrtfDataset
import com.sniperoftdm.arbitalstar.app.HrtfEarProfile
import com.sniperoftdm.arbitalstar.app.LiquidGlassNavStyle
import com.sniperoftdm.arbitalstar.app.UiThemeStyle
import com.sniperoftdm.arbitalstar.engine.SpatialMode
import com.sniperoftdm.arbitalstar.ui.common.AmbientGradientBackground
import com.sniperoftdm.arbitalstar.ui.common.AppIcons
import com.sniperoftdm.arbitalstar.ui.common.edgeFadedHorizontalScroll
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.ClaySlider
import com.sniperoftdm.arbitalstar.ui.common.ClayToggleSwitch
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.common.MiniPlayerBar
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette
import com.sniperoftdm.arbitalstar.ui.theme.LocalFullScreenOverlayCallback
import com.sniperoftdm.arbitalstar.ui.theme.LocalLiquidGlassNavStyle
import com.sniperoftdm.arbitalstar.ui.theme.LocalScreenBackdrop
import com.sniperoftdm.arbitalstar.ui.theme.LocalUiThemeStyle
import com.sniperoftdm.arbitalstar.ui.viewmodel.PlaybackViewModel
import com.sniperoftdm.arbitalstar.ui.viewmodel.SpatialChoreography
import com.sniperoftdm.arbitalstar.ui.viewmodel.SpatialSnapPreset
import com.sniperoftdm.arbitalstar.ui.viewmodel.SpatialViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun SpatialScreen(
    spatialViewModel: SpatialViewModel,
    playbackViewModel: PlaybackViewModel,
    onNavigateBack: () -> Unit,
    onOpenPlayer: () -> Unit
) {
    val currentItem by playbackViewModel.currentItem.collectAsStateWithLifecycle()
    val isPlaying by playbackViewModel.isPlaying.collectAsStateWithLifecycle()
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
    val activeDataset = appSettings.hrtfDataset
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
    androidx.compose.runtime.DisposableEffect(Unit) {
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

    fun selectDatasetWithPreview(dataset: HrtfDataset) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (!isHrtfEnabled) {
            spatialViewModel.setHrtfEnabled(true)
        }
        playbackViewModel.setHrtfDataset(dataset)

        datasetPreviewJob?.cancel()
        datasetPreviewLabel = when (dataset) {
            HrtfDataset.NEUMANN_KU100 -> "Previewing Neumann KU100 · Studio Dome Arc..."
            HrtfDataset.MIT_KEMAR_DF -> "Previewing MIT KEMAR · Crisp Pinna Sweep..."
        }

        val shouldAnimateSweep = activeChoreography == SpatialChoreography.MANUAL && earTestSecondsLeft == 0
        val returnAz = displayAzimuth
        val returnEl = displayElevationDeg
        val returnDist = displayDistanceM.coerceIn(0.9f, 2.4f)

        datasetPreviewJob = scope.launch {
            try {
                if (shouldAnimateSweep) {
                    snapAnimJob?.cancel()
                    val waypoints: List<Triple<Float, Float, Float>> = when (dataset) {
                        HrtfDataset.NEUMANN_KU100 -> listOf(
                            Triple(305f, 12f, 1.55f),  // Front-Left wide
                            Triple(0f, 74f, 1.45f),    // Full-sphere Overhead arc
                            Triple(55f, 12f, 1.55f),   // Front-Right wide
                            Triple(returnAz, returnEl, returnDist)
                        )
                        HrtfDataset.MIT_KEMAR_DF -> listOf(
                            Triple(85f, 18f, 1.35f),   // Crisp Right pinna
                            Triple(180f, 0f, 1.50f),   // Rear pinna contrast
                            Triple(275f, 18f, 1.35f),  // Crisp Left pinna
                            Triple(returnAz, returnEl, returnDist)
                        )
                    }
                    var prevAz = displayAzimuth
                    var prevEl = displayElevationDeg
                    var prevDist = displayDistanceM
                    for ((targetAz, targetEl, targetDist) in waypoints) {
                        var deltaAz = targetAz - prevAz
                        if (deltaAz > 180f) deltaAz -= 360f
                        if (deltaAz < -180f) deltaAz += 360f
                        val steps = 18
                        for (s in 1..steps) {
                            val raw = s.toFloat() / steps.toFloat()
                            val t = raw * raw * (3f - 2f * raw)
                            val az = ((prevAz + deltaAz * t) % 360f + 360f) % 360f
                            val el = prevEl + (targetEl - prevEl) * t
                            val dist = prevDist + (targetDist - prevDist) * t
                            spatialViewModel.setSourceSpherical(az, el, dist)
                            delay(24L)
                        }
                        prevAz = targetAz
                        prevEl = targetEl
                        prevDist = targetDist
                    }
                } else {
                    delay(1750L)
                }
            } finally {
                datasetPreviewLabel = null
            }
        }
    }

    val isLiquidGlass = LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS
    val hasBottomPillBar = isLiquidGlass && LocalLiquidGlassNavStyle.current == LiquidGlassNavStyle.GLASS_PILL_BAR
    val useLocalBackdrop = isLiquidGlass && !hasBottomPillBar && !com.sniperoftdm.arbitalstar.ui.theme.LocalReducedGlassEffects.current
    val spatialBackdrop = rememberLayerBackdrop()
    val onOverlayVisibilityChanged = LocalFullScreenOverlayCallback.current

    androidx.compose.runtime.DisposableEffect(extensionsTab != null) {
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
            // TOP BAR: Title + Stereo | HRTF Segmented Toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (isHrtfEnabled) accent else GlassClayTokens.TextMuted)
                        )
                        Text(
                            text = "8D Audio",
                            color = GlassClayTokens.TextPrimary,
                            fontFamily = com.sniperoftdm.arbitalstar.ui.theme.ArbitalDisplayFont,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.5).sp
                        )
                    }
                    val isEffectivelyActive = isHrtfEnabled && (outputDeviceType.isHeadphones || allowSpeakerPreview)
                    Text(
                        text = when {
                            !isHrtfEnabled -> "STEREO BYPASS"
                            outputDeviceType.isHeadphones -> activeExternalName?.uppercase() ?: "MIT KEMAR DF-EQ"
                            allowSpeakerPreview -> "SPEAKER PREVIEW · HRTF ON"
                            else -> "HRTF PAUSED · CONNECT HEADPHONES"
                        },
                        color = if (isEffectivelyActive) accent.copy(alpha = 0.88f) else GlassClayTokens.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp
                    )
                }

                StereoHrtfToggle(
                    isHrtf = isHrtfEnabled,
                    accent = accent,
                    onSelectHrtf = { enabled ->
                        snapAnimJob?.cancel()
                        datasetPreviewJob?.cancel()
                        datasetPreviewLabel = null
                        spatialViewModel.setHrtfEnabled(enabled)
                    }
                )
            }

            // Headphone warning glass banner + optional Speaker Preview override
            AnimatedVisibility(
                visible = !outputDeviceType.isHeadphones,
                enter = fadeIn(tween(220)) + expandVertically(),
                exit = fadeOut(tween(180)) + shrinkVertically()
            ) {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 16.dp,
                    backgroundColor = accent.copy(alpha = if (allowSpeakerPreview) 0.14f else 0.08f),
                    borderColor = accent.copy(alpha = if (allowSpeakerPreview) 0.48f else 0.30f),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AppIcons.Headphones(color = accent, size = 18.dp)
                        Text(
                            text = if (allowSpeakerPreview) {
                                "Speaker preview active (best on headphones)"
                            } else {
                                "HRTF paused on speaker · plug in headphones"
                            },
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        ClayButton(
                            onClick = { spatialViewModel.setAllowSpeakerPreview(!allowSpeakerPreview) },
                            isAccent = allowSpeakerPreview,
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = if (allowSpeakerPreview) "Preview ON" else "Preview",
                                color = if (allowSpeakerPreview) GlassClayTokens.TextOnAccent else GlassClayTokens.TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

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
                            // If user drags horizontally while pinned at zenith/nadir (+/-90°),
                            // tilt elevation smoothly off the pole so the orb moves freely instead of locking at center.
                            val absEl = kotlin.math.abs(displayElevationDeg)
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

                // Quick Pills: Hold-to-Compare Stereo A/B + Depth Curve + Audio Glaze Smoother
                if (hrtfVisualActive) {
                    val pillShape = RoundedCornerShape(999.dp)
                    Row(
                        modifier = Modifier.edgeFadedHorizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(pillShape)
                                .background(
                                    if (isComparingStereo) Color(0xCC2C1A2A) else Color(0x14FFFFFF)
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (isComparingStereo) GlassClayTokens.Danger.copy(alpha = 0.65f) else accent.copy(alpha = 0.35f),
                                    shape = pillShape
                                )
                                .pointerInput(Unit) {
                                    awaitEachGesture {
                                        awaitFirstDown(requireUnconsumed = false)
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        spatialViewModel.setCompareStereoHeld(true)
                                        try {
                                            waitForUpOrCancellation()
                                        } finally {
                                            spatialViewModel.setCompareStereoHeld(false)
                                        }
                                    }
                                }
                                .padding(horizontal = 11.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (isComparingStereo) GlassClayTokens.Danger else accent)
                            )
                            Text(
                                text = if (isComparingStereo) "RAW STEREO" else "Stereo A/B",
                                color = if (isComparingStereo) GlassClayTokens.TextPrimary else GlassClayTokens.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Row(
                            modifier = Modifier
                                .clip(pillShape)
                                .background(
                                    if (wideStereoSpatial) accent.copy(alpha = 0.20f) else Color(0x14FFFFFF)
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (wideStereoSpatial) accent.copy(alpha = 0.60f) else Color(0x28FFFFFF),
                                    shape = pillShape
                                )
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    playbackViewModel.setWideStereoSpatial(!wideStereoSpatial)
                                }
                                .padding(horizontal = 11.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (wideStereoSpatial) "Wide 3D" else "Point 8D",
                                color = if (wideStereoSpatial) accent else GlassClayTokens.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Row(
                            modifier = Modifier
                                .clip(pillShape)
                                .background(
                                    if (spatialRoomMode.nativeIndex > 0) accent.copy(alpha = 0.20f) else Color(0x14FFFFFF)
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (spatialRoomMode.nativeIndex > 0) accent.copy(alpha = 0.60f) else Color(0x28FFFFFF),
                                    shape = pillShape
                                )
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    playbackViewModel.setSpatialRoomMode(spatialRoomMode.next())
                                }
                                .padding(horizontal = 11.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Room: ${spatialRoomMode.label}",
                                color = if (spatialRoomMode.nativeIndex > 0) accent else GlassClayTokens.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Row(
                            modifier = Modifier
                                .clip(pillShape)
                                .background(
                                    if (bassAnchorEnabled) accent.copy(alpha = 0.20f) else Color(0x14FFFFFF)
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (bassAnchorEnabled) accent.copy(alpha = 0.60f) else Color(0x28FFFFFF),
                                    shape = pillShape
                                )
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    playbackViewModel.setBassAnchorEnabled(!bassAnchorEnabled)
                                }
                                .padding(horizontal = 11.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (bassAnchorEnabled) "Bass Anchor ON" else "Bass Anchor",
                                color = if (bassAnchorEnabled) accent else GlassClayTokens.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Row(
                            modifier = Modifier
                                .clip(pillShape)
                                .background(
                                    if (enhancedElevation) accent.copy(alpha = 0.20f) else Color(0x14FFFFFF)
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (enhancedElevation) accent.copy(alpha = 0.60f) else Color(0x28FFFFFF),
                                    shape = pillShape
                                )
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    spatialViewModel.setEnhancedElevation(!enhancedElevation)
                                }
                                .padding(horizontal = 11.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (enhancedElevation) "Depth: 3D+" else "Depth: Natural",
                                color = if (enhancedElevation) accent else GlassClayTokens.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Row(
                            modifier = Modifier
                                .clip(pillShape)
                                .background(
                                    if (audioGlazeEnabled) accent.copy(alpha = 0.20f) else Color(0x14FFFFFF)
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (audioGlazeEnabled) accent.copy(alpha = 0.60f) else Color(0x28FFFFFF),
                                    shape = pillShape
                                )
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    playbackViewModel.setAudioGlazeEnabled(!audioGlazeEnabled)
                                }
                                .padding(horizontal = 11.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (audioGlazeEnabled) accent else GlassClayTokens.TextMuted)
                            )
                            Text(
                                text = if (audioGlazeEnabled) "Glaze ON" else "Glaze OFF",
                                color = if (audioGlazeEnabled) accent else GlassClayTokens.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // LIVE READOUTS GRID: Azimuth, Distance, Elevation
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = controlsAlpha },
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ReadoutCard(
                    label = "AZIMUTH",
                    value = "${displayAzimuth.roundToInt() % 360}",
                    unit = "°",
                    accent = accent,
                    modifier = Modifier.weight(1f)
                )
                ReadoutCard(
                    label = "DISTANCE",
                    value = "%.1f".format(displayDistanceM),
                    unit = "m",
                    accent = accent,
                    modifier = Modifier.weight(1f)
                )
                val roundedEl = displayElevationDeg.roundToInt()
                ReadoutCard(
                    label = "ELEVATION",
                    value = "${if (roundedEl > 0) "+" else ""}$roundedEl",
                    unit = "°",
                    accent = accent,
                    modifier = Modifier.weight(1f)
                )
            }

            // CARD 1: 3D Choreography Chips (Orbit, Figure-8, Helix, Random 3D, Gyro Lock) & Speed
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = controlsAlpha },
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 13.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = "3D Flight Path",
                                color = GlassClayTokens.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (!hrtfVisualActive) {
                                val hintShape = RoundedCornerShape(999.dp)
                                Text(
                                    text = "Enable HRTF to activate",
                                    color = Color(0xFFF2CFA7),
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .padding(vertical = 2.dp)
                                        .clip(hintShape)
                                        .background(Color(0x24EAB884))
                                        .border(1.dp, Color(0x57EAB884), hintShape)
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                text = when {
                                    gyroStatusMessage != null -> gyroStatusMessage!!
                                    activeChoreography == SpatialChoreography.GYRO_LOCK -> "Rotate phone · Sound stays locked in room"
                                    activeChoreography == SpatialChoreography.MANUAL -> "Drag orb or pick a live 3D choreography"
                                    else -> "${activeChoreography.label} choreography active"
                                },
                                color = if (gyroStatusMessage != null) GlassClayTokens.Danger else GlassClayTokens.TextMuted,
                                fontSize = 11.sp
                            )
                        }

                        if (activeChoreography == SpatialChoreography.GYRO_LOCK) {
                            ClayButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    spatialViewModel.recenterGyro()
                                },
                                isHighlighted = true,
                                cornerRadius = 999.dp,
                                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp)
                            ) {
                                AppIcons.ResetArrow(color = accent, size = 12.dp)
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "Recenter",
                                    color = accent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    val modes = listOf(
                        SpatialChoreography.ORBIT,
                        SpatialChoreography.DOME_FLYOVER,
                        SpatialChoreography.HELIX,
                        SpatialChoreography.FIGURE_8,
                        SpatialChoreography.RANDOM_3D,
                        SpatialChoreography.GYRO_LOCK
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .edgeFadedHorizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        modes.forEach { mode ->
                            val isSelected = activeChoreography == mode
                            ClayButton(
                                onClick = {
                                    if (!hrtfVisualActive) return@ClayButton
                                    snapAnimJob?.cancel()
                                    datasetPreviewJob?.cancel()
                                    datasetPreviewLabel = null
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    spatialViewModel.selectChoreography(mode)
                                },
                                enabled = true,
                                isAccent = isSelected && hrtfVisualActive,
                                cornerRadius = if (isSelected && hrtfVisualActive) 13.dp else 999.dp,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = mode.label,
                                    color = if (isSelected && hrtfVisualActive) com.sniperoftdm.arbitalstar.ui.theme.adaptiveOnAccentColor(accent) else GlassClayTokens.TextSecondary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    val speedActive = hrtfVisualActive &&
                        activeChoreography != SpatialChoreography.MANUAL &&
                        activeChoreography != SpatialChoreography.GYRO_LOCK
                    Column(
                        modifier = Modifier.graphicsLayer { alpha = if (speedActive || !hrtfVisualActive) 1f else 0.6f }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Motion Speed",
                                color = GlassClayTokens.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "%.2fx".format(orbitSpeed),
                                color = GlassClayTokens.TextSecondary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        ClaySlider(
                            value = orbitSpeed,
                            onValueChange = { if (hrtfVisualActive) spatialViewModel.setOrbitSpeed(it) },
                            valueRange = SpatialViewModel.MIN_SPEED..SpatialViewModel.MAX_SPEED,
                            enabled = true,
                            accentColor = accent
                        )
                    }
                }
            }

            // CARD 2: Distance & Elevation Sliders
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = controlsAlpha },
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 13.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Collapsible Pro Acoustic Tuner: Virtual Speaker Width, Room Size, Wall Damping & Bass Anchor
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { acousticTunerExpanded = !acousticTunerExpanded }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "PRO ACOUSTIC TUNER · WIDTH, ROOM, BASS & FINE COORDS",
                            color = GlassClayTokens.TextMuted,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.9.sp
                        )
                        Text(
                            text = if (acousticTunerExpanded) "Hide ▲" else "Tune ▼",
                            color = accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    AnimatedVisibility(
                        visible = acousticTunerExpanded,
                        enter = fadeIn(tween(180)) + expandVertically(),
                        exit = fadeOut(tween(140)) + shrinkVertically()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Distance",
                                color = GlassClayTokens.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "%.1f m".format(displayDistanceM),
                                color = GlassClayTokens.TextSecondary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        ClaySlider(
                            value = displayDistanceM,
                            onValueChange = {
                                snapAnimJob?.cancel()
                                spatialViewModel.setDistance(it)
                            },
                            valueRange = SpatialViewModel.MIN_DISTANCE_M..SpatialViewModel.MAX_DISTANCE_M,
                            enabled = isHrtfEnabled,
                            accentColor = accent
                        )
                    }

                    Column {
                        val elInt = displayElevationDeg.roundToInt()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Elevation",
                                color = GlassClayTokens.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "${if (elInt > 0) "+" else ""}$elInt°",
                                color = GlassClayTokens.TextSecondary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        ClaySlider(
                            value = displayElevationDeg,
                            onValueChange = {
                                snapAnimJob?.cancel()
                                spatialViewModel.setElevation(it)
                            },
                            valueRange = SpatialViewModel.MIN_ELEVATION..SpatialViewModel.MAX_ELEVATION,
                            enabled = isHrtfEnabled,
                            accentColor = accent,
                            snapZeroThreshold = 2.5f
                        )
                    }

                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Virtual Speaker Width",
                                        color = GlassClayTokens.TextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = if (stereoSpreadDeg < 1f) "Point 8D (0°)" else "±${stereoSpreadDeg.roundToInt()}°",
                                        color = GlassClayTokens.TextSecondary,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                ClaySlider(
                                    value = stereoSpreadDeg,
                                    onValueChange = { playbackViewModel.setStereoSpreadDeg(it) },
                                    valueRange = 0f..60f,
                                    enabled = isHrtfEnabled,
                                    accentColor = accent
                                )
                            }

                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Room Size",
                                        color = GlassClayTokens.TextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "%.2fx".format(roomSize),
                                        color = GlassClayTokens.TextSecondary,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                ClaySlider(
                                    value = roomSize,
                                    onValueChange = { playbackViewModel.setRoomSize(it) },
                                    valueRange = 0.50f..2.20f,
                                    enabled = isHrtfEnabled,
                                    accentColor = accent
                                )
                            }

                            Column {
                                val wallLabel = when {
                                    roomDamping < 0.25f -> "Dark Velvet"
                                    roomDamping < 0.42f -> "Warm Wood"
                                    else -> "Bright Glass"
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Wall Brightness",
                                        color = GlassClayTokens.TextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = wallLabel,
                                        color = GlassClayTokens.TextSecondary,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                ClaySlider(
                                    value = roomDamping,
                                    onValueChange = { playbackViewModel.setRoomDamping(it) },
                                    valueRange = 0.15f..0.60f,
                                    enabled = isHrtfEnabled,
                                    accentColor = accent
                                )
                            }
                        }
                    }
                }
            }

            // CARD 3: Clay Snap Preset Buttons (Front/Left/Right/Behind + Overhead/Below)
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = controlsAlpha },
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(10.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            SpatialSnapPreset.FRONT,
                            SpatialSnapPreset.LEFT,
                            SpatialSnapPreset.RIGHT,
                            SpatialSnapPreset.BEHIND
                        ).forEach { preset ->
                            val highlighted = activeSnapPreset == preset && isHrtfEnabled
                            ClayButton(
                                onClick = { animateSnapTo(preset) },
                                enabled = isHrtfEnabled,
                                isHighlighted = highlighted,
                                cornerRadius = 15.dp,
                                contentPadding = PaddingValues(vertical = 11.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = preset.label,
                                    color = if (highlighted) accent else GlassClayTokens.TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            SpatialSnapPreset.OVERHEAD to "Overhead (+90°)",
                            SpatialSnapPreset.BELOW to "Below (-70°)"
                        ).forEach { (preset, label) ->
                            val highlighted = activeSnapPreset == preset && isHrtfEnabled
                            ClayButton(
                                onClick = { animateSnapTo(preset) },
                                enabled = isHrtfEnabled,
                                isHighlighted = highlighted,
                                cornerRadius = 15.dp,
                                contentPadding = PaddingValues(vertical = 11.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = label,
                                    color = if (highlighted) accent else GlassClayTokens.TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // Personalized HRTF Head Model & Ear-Profile Selector + 30-second "Tune to Your Ears" blind sweep
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = controlsAlpha },
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Active HRTF Head Model (Built-in MIT KEMAR + external 128/256-tap packs)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "HRTF HEAD MODEL · 128 / 256-TAP ENGINE",
                                color = GlassClayTokens.TextMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 1.0.sp
                            )
                            Text(
                                text = datasetPreviewLabel ?: (
                                    activeExternalName?.let { "$it · External HRTF Extension Active" }
                                        ?: "MIT KEMAR (DF-EQ) built-in · Extra heads available via arbital-extensions"
                                    ),
                                color = if (datasetPreviewLabel != null) accent else GlassClayTokens.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = if (datasetPreviewLabel != null) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                        if (activeExternalName != null) {
                            ClayButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    playbackViewModel.useBuiltInKemarHrtf()
                                },
                                cornerRadius = 999.dp,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "Use KEMAR",
                                    color = GlassClayTokens.TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .edgeFadedHorizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ClayButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                extensionsTab = ExtensionHubTab.HEADS
                            },
                            isAccent = true,
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "Manage heads & ear tests",
                                color = com.sniperoftdm.arbitalstar.ui.theme.adaptiveOnAccentColor(accent),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val shownEarProfile = if (earTestSecondsLeft > 0) (earTestCandidate ?: activeEarProfile) else activeEarProfile
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "EAR PROFILE · TUNED TO YOUR EARS",
                                color = GlassClayTokens.TextMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 1.0.sp
                            )
                            Text(
                                text = "${shownEarProfile.label} · ${shownEarProfile.subtitle}",
                                color = GlassClayTokens.TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (earTestSecondsLeft == 0 && activeEarProfile != HrtfEarProfile.BALANCED) {
                                ClayButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        playbackViewModel.resetHrtfEarProfileToDefault()
                                    },
                                    cornerRadius = 999.dp,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = "Reset",
                                        color = GlassClayTokens.TextSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            ClayButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (earTestSecondsLeft > 0) {
                                        // Commit the chosen candidate ONLY when the user explicitly locks or finishes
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
                                isAccent = earTestSecondsLeft > 0,
                                cornerRadius = 999.dp,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = if (earTestSecondsLeft > 0) "Lock (${earTestSecondsLeft}s)" else "30s Ear Test",
                                    color = if (earTestSecondsLeft > 0) GlassClayTokens.TextOnAccent else GlassClayTokens.TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    if (earTestSecondsLeft > 0) {
                        Text(
                            text = "Tap A – E as the sound flies overhead — changes only save when you tap Lock or the timer finishes.",
                            color = accent.copy(alpha = 0.92f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val tags = listOf("A", "B", "C", "D", "E")
                        val highlightedProfile = if (earTestSecondsLeft > 0) (earTestCandidate ?: activeEarProfile) else activeEarProfile
                        HrtfEarProfile.entries.forEachIndexed { idx, profile ->
                            val selected = highlightedProfile == profile
                            ClayButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (earTestSecondsLeft > 0) {
                                        // Preview live without persisting mid-test so killing the app never leaves a half-saved profile
                                        earTestCandidate = profile
                                        playbackViewModel.previewHrtfPinnaScale(profile.pinnaScale)
                                    } else {
                                        playbackViewModel.setHrtfEarProfile(profile)
                                    }
                                },
                                isHighlighted = selected,
                                cornerRadius = 13.dp,
                                contentPadding = PaddingValues(vertical = 9.dp, horizontal = 2.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = if (earTestSecondsLeft > 0) tags[idx] else profile.shortLabel,
                                        color = if (selected) accent else GlassClayTokens.TextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = "%.2fx".format(profile.pinnaScale),
                                        color = GlassClayTokens.TextMuted,
                                        fontSize = 9.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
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
                showDemoPrompt = playbackViewModel.showDemoPrompt.collectAsStateWithLifecycle().value,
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

@Composable
private fun StereoHrtfToggle(
    isHrtf: Boolean,
    accent: Color,
    onSelectHrtf: (Boolean) -> Unit
) {
    val pillShape = RoundedCornerShape(999.dp)
    val slideFraction by animateFloatAsState(
        targetValue = if (isHrtf) 1f else 0f,
        animationSpec = spring(stiffness = 360f, dampingRatio = 0.72f),
        label = "stereoHrtfSlide"
    )

    BoxWithConstraints(
        modifier = Modifier
            .width(156.dp)
            .height(40.dp)
            .clip(pillShape)
            .background(Color(0x0FFFFFFF))
            .border(1.dp, GlassClayTokens.GlassBorder, pillShape)
            .padding(4.dp)
    ) {
        val halfWidth = maxWidth / 2f

        Box(
            modifier = Modifier
                .width(halfWidth)
                .fillMaxHeight()
                .graphicsLayer {
                    translationX = slideFraction * halfWidth.toPx()
                }
                .clip(pillShape)
                .background(
                    Brush.linearGradient(
                        listOf(accent.copy(alpha = 0.34f), accent.copy(alpha = 0.14f))
                    )
                )
                .border(1.dp, accent.copy(alpha = 0.48f), pillShape)
        )

        Row(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(pillShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onSelectHrtf(false) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Stereo",
                    color = if (!isHrtf) GlassClayTokens.TextPrimary else GlassClayTokens.TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(pillShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onSelectHrtf(true) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "HRTF",
                    color = if (isHrtf) GlassClayTokens.TextPrimary else GlassClayTokens.TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun ReadoutCard(
    label: String,
    value: String,
    unit: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier,
        cornerRadius = 16.dp,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = label,
                color = GlassClayTokens.TextMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp
            )
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = value,
                    color = GlassClayTokens.TextPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(1.dp))
                Text(
                    text = unit,
                    color = accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
