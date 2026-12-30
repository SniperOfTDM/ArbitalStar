// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.viewmodel

import com.sniperoftdm.arbitalstar.app.AppSettingsStore
import com.sniperoftdm.arbitalstar.app.ArbitalExtensionsManager
import com.sniperoftdm.arbitalstar.app.CommunityAutoEqProfile
import com.sniperoftdm.arbitalstar.app.CommunitySoundstagePreset
import com.sniperoftdm.arbitalstar.app.DemoTrackGenerator
import com.sniperoftdm.arbitalstar.app.HrtfDataset
import com.sniperoftdm.arbitalstar.app.HrtfEarProfile
import com.sniperoftdm.arbitalstar.app.RoomEnginePreset
import com.sniperoftdm.arbitalstar.app.SpatialRoomMode
import com.sniperoftdm.arbitalstar.app.WallMaterialPreset
import com.sniperoftdm.arbitalstar.engine.GeneratorConfig
import com.sniperoftdm.arbitalstar.engine.LoopBehavior
import com.sniperoftdm.arbitalstar.engine.PositionMode
import com.sniperoftdm.arbitalstar.engine.SpatialEngine
import com.sniperoftdm.arbitalstar.engine.SpatialKeyframe
import com.sniperoftdm.arbitalstar.engine.SpatialPath
import com.sniperoftdm.arbitalstar.engine.SphericalPosition
import com.sniperoftdm.arbitalstar.engine.TransitionProfile
import com.sniperoftdm.arbitalstar.queue.QueueItem
import com.sniperoftdm.arbitalstar.queue.QueueManager
import com.sniperoftdm.arbitalstar.spatial.presets.PresetMotionMode
import com.sniperoftdm.arbitalstar.spatial.presets.SpatialPreset
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class PlaybackSpatialDspController(
    private val spatialEngine: SpatialEngine,
    private val settingsStore: AppSettingsStore,
    private val extensionsManager: ArbitalExtensionsManager,
    private val demoTrackGenerator: DemoTrackGenerator,
    private val queueManager: QueueManager,
    private val engineMutex: Mutex,
    private val scope: CoroutineScope,
    private val onTogglePlay: () -> Unit,
    private val onPlayDemoShowcase: () -> Unit,
    private val onLoadTrackIntoEngine: suspend (QueueItem, Long, Boolean) -> Unit
) {
    @Volatile
    var isCalibrationPingActive: Boolean = false
        private set

    private var savedBeforePingSpreadDeg: Float = 30f
    private var savedBeforePingRoomMode: Int = 1
    private var savedBeforePingEnhancedElev: Boolean = false
    private var savedBeforePingPosMs: Long = 0L
    private var savedBeforePingWasPlaying: Boolean = false

    fun applyInitialEngineSettings() {
        val initialSettings = settingsStore.settings.value
        spatialEngine.setBalance(initialSettings.audioBalance)
        spatialEngine.setPlaybackSpeed(initialSettings.playbackSpeed)
        spatialEngine.setNormalizationEnabled(initialSettings.normalizationEnabled)
        spatialEngine.setAudioGlazeEnabled(initialSettings.audioGlazeEnabled)
        spatialEngine.setHrtfPinnaScale(initialSettings.hrtfEarProfile.pinnaScale)
        restorePersistedHrtf()
        spatialEngine.setStereoSpreadDeg(initialSettings.stereoSpreadDeg)
        spatialEngine.setRoomMode(initialSettings.spatialRoomMode.nativeIndex)
        spatialEngine.setRoomSize(initialSettings.roomSize)
        spatialEngine.setRoomDamping(initialSettings.roomDamping)
        spatialEngine.setRoomRt60(initialSettings.roomRt60Sec)
        spatialEngine.setRoomSizeMeters(initialSettings.roomSizeMeters)
        spatialEngine.setRoomMixTimeMs(initialSettings.roomMixTimeMs)
        spatialEngine.setRoomWallDamping3Band(
            initialSettings.wallDampingLow,
            initialSettings.wallDampingMid,
            initialSettings.wallDampingHigh
        )
        spatialEngine.setRoomDryWet(initialSettings.roomDryWetRatio)
        spatialEngine.setRoomAirAbsorption(initialSettings.roomAirAbsorption)
        spatialEngine.setRoomListenerOffset(initialSettings.roomListenerOffsetX, 0f)
        spatialEngine.setEarlyReflectionHrtfEnabled(initialSettings.earlyReflectionHrtf)
        spatialEngine.setDopplerEnabled(initialSettings.dopplerEnabled)
        spatialEngine.setHrirRepresentationMode(if (initialSettings.minPhaseHrirEnabled) 1 else 0)
        spatialEngine.setHrtfInterpolationMode(if (initialSettings.magnitudeItdInterpEnabled) 1 else 0)
        spatialEngine.setNearFieldEnabled(initialSettings.nearFieldHrtfEnabled)
        spatialEngine.setPinnaNotchEnabled(initialSettings.pinnaNotchEnabled)
        spatialEngine.setElevationEqEnabled(initialSettings.elevationEqEnabled)
        spatialEngine.setFrontBackEqEnabled(initialSettings.frontBackEqEnabled)
        spatialEngine.setTargetLufs(initialSettings.targetLufs)
        spatialEngine.setDynamicLoudnessEnabled(initialSettings.dynamicLoudnessEnabled)
        spatialEngine.setDynamicEqEnabled(initialSettings.dynamicEqEnabled)
        spatialEngine.setVarispeedMode(if (initialSettings.wsolaVarispeedEnabled) 1 else 0)
        spatialEngine.setGaplessCrossfadeMs(initialSettings.gaplessCrossfadeMs)
        spatialEngine.setDatasetCrossfadeLongEnabled(initialSettings.hrtfLongCrossfadeEnabled)
        spatialEngine.setBassAnchorEnabled(initialSettings.bassAnchorEnabled)
        spatialEngine.setEqEnabled(initialSettings.eqEnabled)
        initialSettings.eqBandGainsDb.forEachIndexed { idx, gain ->
            if (idx in spatialEngine.eqBandFrequenciesHz.indices) {
                spatialEngine.setEqBandGain(idx, gain)
            }
        }
        spatialEngine.setGaplessEnabled(initialSettings.gaplessPlaybackEnabled)
    }

    fun setAudioBalance(balance: Float) {
        val clamped = balance.coerceIn(-1f, 1f)
        settingsStore.setAudioBalance(clamped)
        spatialEngine.setBalance(clamped)
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        settingsStore.setPlaybackSpeed(clamped)
        spatialEngine.setPlaybackSpeed(clamped)
    }

    fun setNormalizationEnabled(enabled: Boolean) {
        settingsStore.setNormalizationEnabled(enabled)
        spatialEngine.setNormalizationEnabled(enabled)
    }

    fun setAudioGlazeEnabled(enabled: Boolean) {
        settingsStore.setAudioGlazeEnabled(enabled)
        spatialEngine.setAudioGlazeEnabled(enabled)
    }

    fun setHrtfEarProfile(profile: HrtfEarProfile) {
        settingsStore.setHrtfEarProfile(profile)
        spatialEngine.setHrtfPinnaScale(profile.pinnaScale)
    }

    fun previewHrtfPinnaScale(scale: Float) {
        spatialEngine.setHrtfPinnaScale(scale.coerceIn(0.80f, 1.25f))
    }

    fun restorePersistedEarProfile() {
        spatialEngine.setHrtfPinnaScale(settingsStore.settings.value.hrtfEarProfile.pinnaScale)
    }

    fun resetHrtfEarProfileToDefault() {
        setHrtfEarProfile(HrtfEarProfile.BALANCED)
    }

    fun setHrtfDataset(dataset: HrtfDataset) {
        settingsStore.setHrtfDataset(dataset)
        spatialEngine.setHrtfDataset(dataset.nativeIndex)
    }

    fun setWideStereoSpatial(enabled: Boolean) {
        settingsStore.setWideStereoSpatial(enabled)
        spatialEngine.setWideStereoEnabled(enabled)
    }

    fun setStereoSpreadDeg(spreadDeg: Float) {
        settingsStore.setStereoSpreadDeg(spreadDeg)
        spatialEngine.setStereoSpreadDeg(spreadDeg)
    }

    fun setSpatialRoomMode(mode: SpatialRoomMode) {
        settingsStore.setSpatialRoomMode(mode)
        spatialEngine.setRoomMode(mode.nativeIndex)
    }

    fun setRoomSize(size: Float) {
        settingsStore.setRoomSize(size)
        spatialEngine.setRoomSize(size)
    }

    fun setRoomDamping(damping: Float) {
        settingsStore.setRoomDamping(damping)
        spatialEngine.setRoomDamping(damping)
    }

    fun setRoomPreset(preset: RoomEnginePreset) {
        settingsStore.setRoomPreset(preset)
        if (preset != RoomEnginePreset.CUSTOM) {
            spatialEngine.setRoomPreset(preset.nativeIndex)
        }
    }

    fun setWallMaterial(material: WallMaterialPreset) {
        settingsStore.setWallMaterial(material)
        if (material != WallMaterialPreset.CUSTOM) {
            spatialEngine.setWallMaterial(material.nativeIndex)
        }
    }

    fun setRoomRt60Sec(rt60: Float) {
        settingsStore.setRoomRt60Sec(rt60)
        spatialEngine.setRoomRt60(rt60)
    }

    fun setRoomSizeMeters(meters: Float) {
        settingsStore.setRoomSizeMeters(meters)
        spatialEngine.setRoomSizeMeters(meters)
    }

    fun setRoomMixTimeMs(mixMs: Float) {
        settingsStore.setRoomMixTimeMs(mixMs)
        spatialEngine.setRoomMixTimeMs(mixMs)
    }

    fun setWallDamping3Band(low: Float, mid: Float, high: Float) {
        settingsStore.setWallDamping3Band(low, mid, high)
        spatialEngine.setRoomWallDamping3Band(low, mid, high)
    }

    fun setRoomDryWetRatio(ratio: Float) {
        settingsStore.setRoomDryWetRatio(ratio)
        spatialEngine.setRoomDryWet(ratio)
    }

    fun setRoomAirAbsorption(airAbs: Float) {
        settingsStore.setRoomAirAbsorption(airAbs)
        spatialEngine.setRoomAirAbsorption(airAbs)
    }

    fun setRoomListenerOffsetX(offsetX: Float) {
        settingsStore.setRoomListenerOffsetX(offsetX)
        spatialEngine.setRoomListenerOffset(offsetX, 0f)
    }

    fun setEarlyReflectionHrtf(enabled: Boolean) {
        settingsStore.setEarlyReflectionHrtf(enabled)
        spatialEngine.setEarlyReflectionHrtfEnabled(enabled)
    }

    fun setDopplerEnabled(enabled: Boolean) {
        settingsStore.setDopplerEnabled(enabled)
        spatialEngine.setDopplerEnabled(enabled)
    }

    fun setMinPhaseHrirEnabled(enabled: Boolean) {
        settingsStore.setMinPhaseHrirEnabled(enabled)
        spatialEngine.setHrirRepresentationMode(if (enabled) 1 else 0)
    }

    fun setMagnitudeItdInterpEnabled(enabled: Boolean) {
        settingsStore.setMagnitudeItdInterpEnabled(enabled)
        spatialEngine.setHrtfInterpolationMode(if (enabled) 1 else 0)
    }

    fun setNearFieldHrtfEnabled(enabled: Boolean) {
        settingsStore.setNearFieldHrtfEnabled(enabled)
        spatialEngine.setNearFieldEnabled(enabled)
    }

    fun setPinnaNotchEnabled(enabled: Boolean) {
        settingsStore.setPinnaNotchEnabled(enabled)
        spatialEngine.setPinnaNotchEnabled(enabled)
    }

    fun setElevationEqEnabled(enabled: Boolean) {
        settingsStore.setElevationEqEnabled(enabled)
        spatialEngine.setElevationEqEnabled(enabled)
    }

    fun setFrontBackEqEnabled(enabled: Boolean) {
        settingsStore.setFrontBackEqEnabled(enabled)
        spatialEngine.setFrontBackEqEnabled(enabled)
    }

    fun auditExternalHrtfPack(path: String): FloatArray = spatialEngine.auditExternalHrtfPack(path)
    fun normalizeActiveHrtfDiffuseFieldEq(): Boolean = spatialEngine.normalizeActiveHrtfDiffuseFieldEq()

    fun setTargetLufs(targetLufs: Float) {
        val clamped = targetLufs.coerceIn(-30f, 0f)
        settingsStore.setTargetLufs(clamped)
        spatialEngine.setTargetLufs(clamped)
    }

    fun setDynamicLoudnessEnabled(enabled: Boolean) {
        settingsStore.setDynamicLoudnessEnabled(enabled)
        spatialEngine.setDynamicLoudnessEnabled(enabled)
    }

    fun setDynamicEqEnabled(enabled: Boolean) {
        settingsStore.setDynamicEqEnabled(enabled)
        spatialEngine.setDynamicEqEnabled(enabled)
    }

    fun setWsolaVarispeedEnabled(enabled: Boolean) {
        settingsStore.setWsolaVarispeedEnabled(enabled)
        spatialEngine.setVarispeedMode(if (enabled) 1 else 0)
    }

    fun setGaplessCrossfadeMs(ms: Float) {
        val clamped = ms.coerceIn(0f, 200f)
        settingsStore.setGaplessCrossfadeMs(clamped)
        spatialEngine.setGaplessCrossfadeMs(clamped)
    }

    fun setHrtfLongCrossfadeEnabled(enabled: Boolean) {
        settingsStore.setHrtfLongCrossfadeEnabled(enabled)
        spatialEngine.setDatasetCrossfadeLongEnabled(enabled)
    }

    fun getDspTelemetry(): FloatArray = spatialEngine.getDspTelemetry()

    fun setBassAnchorEnabled(enabled: Boolean) {
        settingsStore.setBassAnchorEnabled(enabled)
        spatialEngine.setBassAnchorEnabled(enabled)
    }

    fun activateExternalHrtf(path: String, displayName: String): Boolean {
        val ok = spatialEngine.loadExternalHrtfFile(path)
        if (ok) {
            settingsStore.setActiveExternalHrtf(path, displayName)
            spatialEngine.setEnabled(true)
        }
        return ok
    }

    fun useBuiltInKemarHrtf() {
        spatialEngine.useBuiltInHrtf()
        settingsStore.setActiveExternalHrtf(null, null)
        settingsStore.setHrtfDataset(HrtfDataset.MIT_KEMAR_DF)
    }

    fun previewExternalHrtfTemp(path: String): Boolean {
        val ok = spatialEngine.loadExternalHrtfFile(path)
        if (ok) {
            spatialEngine.setEnabled(true)
        }
        return ok
    }

    fun restorePersistedHrtf() {
        val savedPath = settingsStore.settings.value.activeExternalHrtfPath
        if (!savedPath.isNullOrBlank()) {
            val savedFile = File(savedPath)
            val loaded = savedFile.isFile && savedFile.length() >= 12L && spatialEngine.loadExternalHrtfFile(savedPath)
            if (!loaded) {
                settingsStore.setActiveExternalHrtf(null, null)
                spatialEngine.useBuiltInHrtf()
            }
        } else {
            spatialEngine.useBuiltInHrtf()
        }
    }

    fun setSpatialEnabled(enabled: Boolean) = spatialEngine.setEnabled(enabled)
    fun setAllowSpeakerPreview(allow: Boolean) = spatialEngine.setAllowSpeakerPreview(allow)
    fun setSpatialEnhancedElevation(enhanced: Boolean) = spatialEngine.setEnhancedElevation(enhanced)
    fun setSpatialSourceSpherical(azimuthDeg: Float, elevationDeg: Float, distanceM: Float) =
        spatialEngine.setSourcePosition(azimuthDeg, elevationDeg, distanceM)

    fun startAuditionDomeSweep() {
        spatialEngine.setEnabled(true)
        val steps = 36
        val keyframes = (0 until steps).map { idx ->
            val frac = idx.toFloat() / steps.toFloat()
            val az = frac * 360f
            val el = (sin(frac * 2.0 * PI) * 52.0 + 18.0).toFloat()
            SpatialKeyframe(
                position = SphericalPosition(az, el, 1.45f).toCartesian(),
                durationMs = 240L,
                transitionProfile = TransitionProfile.GLIDE
            )
        }
        spatialEngine.startAlgorithmicPath(
            SpatialPath(
                keyframes = keyframes,
                loopBehavior = LoopBehavior.LOOP,
                name = "Blind Audition 3D Dome",
                config = GeneratorConfig(
                    seed = 120L,
                    stepCount = steps,
                    positionMode = PositionMode.FREE_RANGE,
                    transitionProfile = TransitionProfile.GLIDE,
                    speedMultiplier = 1.0f
                )
            )
        )
    }

    fun stopAuditionSweep() {
        spatialEngine.stopAlgorithmicPath()
        spatialEngine.setSourcePosition(0f, 0f, 1.5f)
    }

    fun ensureAudioPlayingForAudition() {
        spatialEngine.setEnabled(true)
        if (spatialEngine.isPlaying.value) return
        if (queueManager.currentItem.value != null) {
            onTogglePlay()
        } else {
            onPlayDemoShowcase()
        }
    }

    fun startCalibrationPingSession(useOwnMusic: Boolean = false) {
        if (!isCalibrationPingActive) {
            savedBeforePingSpreadDeg = spatialEngine.stereoSpreadDeg.value
            savedBeforePingRoomMode = spatialEngine.roomMode.value
            savedBeforePingEnhancedElev = spatialEngine.enhancedElevation.value
            savedBeforePingPosMs = spatialEngine.getPositionMs()
            savedBeforePingWasPlaying = spatialEngine.isPlaying.value
        }
        spatialEngine.stopAlgorithmicPath()
        spatialEngine.setEnabled(true)
        spatialEngine.setStereoSpreadDeg(0f) // Pure Point 8D for razor-sharp Left/Front/Overhead/Behind/Right
        spatialEngine.setRoomMode(0)         // Dry acoustic room so reflections never blur direction
        spatialEngine.setEnhancedElevation(true)

        if (useOwnMusic && queueManager.currentItem.value != null) {
            isCalibrationPingActive = false
            if (!spatialEngine.isPlaying.value) onTogglePlay()
            return
        }

        isCalibrationPingActive = true
        scope.launch {
            val pingFile = runCatching { demoTrackGenerator.ensureCalibrationPingTrack() }.getOrNull()
                ?: return@launch
            engineMutex.withLock {
                withContext(Dispatchers.IO) {
                    spatialEngine.loadTrack(
                        uri = "file://${pingFile.absolutePath}",
                        startPositionMs = 0L,
                        autoPlay = true
                    )
                }
            }
        }
    }

    fun stopCalibrationPingSession() {
        val wasPing = isCalibrationPingActive
        isCalibrationPingActive = false
        spatialEngine.setStereoSpreadDeg(savedBeforePingSpreadDeg)
        spatialEngine.setRoomMode(savedBeforePingRoomMode)
        spatialEngine.setEnhancedElevation(savedBeforePingEnhancedElev)
        spatialEngine.setSourcePosition(0f, 0f, 1.5f)
        if (wasPing) {
            val prevItem = queueManager.currentItem.value
            scope.launch {
                if (prevItem != null) {
                    onLoadTrackIntoEngine(
                        prevItem,
                        savedBeforePingPosMs.coerceAtLeast(0L),
                        savedBeforePingWasPlaying
                    )
                } else {
                    engineMutex.withLock {
                        withContext(Dispatchers.IO) { spatialEngine.stop() }
                    }
                }
            }
        }
    }

    fun applyCommunityAutoEq(profile: CommunityAutoEqProfile) {
        spatialEngine.setEqEnabled(true)
        profile.gainsDb.forEachIndexed { idx, gain ->
            if (idx in spatialEngine.eqBandFrequenciesHz.indices) {
                spatialEngine.setEqBandGain(idx, gain)
            }
        }
        settingsStore.setEqProfile(enabled = true, gainsDb = profile.gainsDb, presetName = profile.name)
    }

    fun applySoundstagePreset(preset: CommunitySoundstagePreset) {
        spatialEngine.setEnabled(true)
        setStereoSpreadDeg(preset.spreadDeg)
        val roomMode = SpatialRoomMode.entries
            .firstOrNull { it.nativeIndex == preset.roomMode }
            ?: SpatialRoomMode.STUDIO
        setSpatialRoomMode(roomMode)
        setRoomSize(preset.roomSize)
        setRoomDamping(preset.roomDamping)
        setBassAnchorEnabled(preset.bassAnchor)
        spatialEngine.setEnhancedElevation(preset.enhancedElevation)
        setAudioGlazeEnabled(preset.audioGlaze)
        if (preset.eqGainsDb.any { abs(it) > 0.05f }) {
            spatialEngine.setEqEnabled(true)
            preset.eqGainsDb.forEachIndexed { idx, gain ->
                if (idx in spatialEngine.eqBandFrequenciesHz.indices) {
                    spatialEngine.setEqBandGain(idx, gain)
                }
            }
            settingsStore.setEqProfile(enabled = true, gainsDb = preset.eqGainsDb, presetName = preset.name)
        }
        val installedPath = extensionsManager.installedPackPath(preset.recommendedHrtf)
        if (installedPath != null) {
            val installedName = extensionsManager.listInstalledHrtfPacks()
                .firstOrNull { it.id == preset.recommendedHrtf }?.name
                ?: preset.recommendedHrtf
            activateExternalHrtf(installedPath, installedName)
        }
    }

    fun applySlowedAnd8D() {
        setPlaybackSpeed(0.85f)
        spatialEngine.setEnabled(true)
        val steps = 24
        val keyframes = (0 until steps).map { idx ->
            val az = (idx * 360f) / steps
            SpatialKeyframe(
                position = SphericalPosition(az, 0f, 1.85f).toCartesian(),
                durationMs = 460L,
                transitionProfile = TransitionProfile.GLIDE
            )
        }
        spatialEngine.startAlgorithmicPath(
            SpatialPath(
                keyframes = keyframes,
                loopBehavior = LoopBehavior.LOOP,
                name = "Slowed + 8D Orbit",
                config = GeneratorConfig(
                    seed = 85L,
                    stepCount = steps,
                    positionMode = PositionMode.FREE_RANGE,
                    transitionProfile = TransitionProfile.GLIDE,
                    speedMultiplier = 0.75f
                )
            )
        )
    }

    fun resetSoundTuning() {
        setAudioBalance(0f)
        setPlaybackSpeed(1f)
        setNormalizationEnabled(false)
    }

    fun applySpatialPreset(preset: SpatialPreset) {
        settingsStore.setActiveSpatialPresetId(preset.id)
        if (!preset.roomEnabled || preset.dryWetRatio <= 0.005f) {
            setSpatialRoomMode(SpatialRoomMode.DRY)
            setRoomDryWetRatio(0f)
            setRoomRt60Sec(0.2f)
        } else {
            val mode = if (preset.rt60Seconds >= 1.6f) SpatialRoomMode.HALL else SpatialRoomMode.STUDIO
            setSpatialRoomMode(mode)
            setRoomRt60Sec(preset.rt60Seconds.coerceIn(0.2f, 8.0f))
            setRoomSizeMeters(preset.roomSizeMeters.coerceIn(2.0f, 40.0f))
            setRoomMixTimeMs(preset.mixTimeMs.coerceIn(10f, 120f))
            setWallDamping3Band(preset.wallDampingLow, preset.wallDampingMid, preset.wallDampingHigh)
            setRoomDryWetRatio(preset.dryWetRatio.coerceIn(0f, 1f))
            setRoomAirAbsorption(preset.airAbsorption.coerceIn(0f, 1f))
        }
        setNormalizationEnabled(preset.lufsNormalizationEnabled)
        setTargetLufs(preset.lufsTarget)
        setAudioGlazeEnabled(preset.limiterEnabled)
        setDynamicLoudnessEnabled(preset.dynamicLoudnessEnabled)
        setStereoSpreadDeg(preset.stereoSpreadDeg)
        setBassAnchorEnabled(preset.bassAnchorEnabled)
        setNearFieldHrtfEnabled(preset.nearFieldEnabled)
        setPinnaNotchEnabled(preset.elevationNotchEnabled)
        if (preset.motionMode == PresetMotionMode.OFF) {
            spatialEngine.stopAlgorithmicPath()
        } else if (preset.motionMode == PresetMotionMode.ORBIT) {
            spatialEngine.setEnabled(true)
            val steps = 36
            val cycleSec = if (preset.motionSpeedDegPerSec > 0.5f) 360f / preset.motionSpeedDegPerSec else 12f
            val stepMs = ((cycleSec * 1000f) / steps).toLong().coerceAtLeast(36L)
            val bobAmp = preset.elevationBobAmplitudeDeg
            val keyframes = (0 until steps).map { idx ->
                val frac = idx.toFloat() / steps.toFloat()
                val az = frac * 360f
                val el = (sin(frac * 2.0 * PI) * bobAmp).toFloat()
                SpatialKeyframe(
                    position = SphericalPosition(az, el, 1.6f).toCartesian(),
                    durationMs = stepMs,
                    transitionProfile = TransitionProfile.GLIDE
                )
            }
            spatialEngine.startAlgorithmicPath(
                SpatialPath(
                    keyframes = keyframes,
                    loopBehavior = LoopBehavior.LOOP,
                    name = preset.name,
                    config = GeneratorConfig(
                        seed = 8L,
                        stepCount = steps,
                        positionMode = PositionMode.FREE_RANGE,
                        transitionProfile = TransitionProfile.GLIDE,
                        speedMultiplier = 1.0f
                    )
                )
            )
        }
    }

    fun saveCustomSpatialPreset(preset: SpatialPreset) {
        settingsStore.saveCustomSpatialPreset(preset)
        applySpatialPreset(preset)
    }
}
