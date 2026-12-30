// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.engine

import kotlinx.coroutines.flow.StateFlow

/**
 * Snapshot read by UI visualizers (radar / 3D orb / VU meter) without touching audio threads.
 */
data class SpatialVisualizationState(
    val cartesian: SpatialPosition,
    val spherical: SphericalPosition,
    val rmsLeft: Float,
    val rmsRight: Float,
    val isSpatialActive: Boolean
)

/**
 * Clean UI-free public API for the HRTF spatial audio playback engine.
 */
interface SpatialEngine {
    val isPlaying: StateFlow<Boolean>
    val isEnabled: StateFlow<Boolean>
    val activeMode: StateFlow<SpatialMode>
    val sourcePosition: StateFlow<SpatialPosition>
    val outputDeviceType: StateFlow<OutputDeviceType>
    val allowSpeakerPreview: StateFlow<Boolean>
    val enhancedElevation: StateFlow<Boolean>
    val hrtfPinnaScale: StateFlow<Float>
    val hrtfDatasetIndex: StateFlow<Int>
    val wideStereoEnabled: StateFlow<Boolean>
    val stereoSpreadDeg: StateFlow<Float>
    val roomMode: StateFlow<Int>
    val roomSize: StateFlow<Float>
    val roomDamping: StateFlow<Float>
    val bassAnchorEnabled: StateFlow<Boolean>
    val positionMs: StateFlow<Long>
    val durationMs: StateFlow<Long>
    val eqEnabled: StateFlow<Boolean>
    val eqBandGainsDb: StateFlow<List<Float>>
    val eqBandFrequenciesHz: List<Float>
    val balance: StateFlow<Float>
    val playbackSpeed: StateFlow<Float>
    val normalizationEnabled: StateFlow<Boolean>
    val audioGlazeEnabled: StateFlow<Boolean>

    fun initialize(): Boolean
    fun loadTrack(uri: String, startPositionMs: Long = 0L, autoPlay: Boolean = true): Boolean
    fun preloadNextTrack(uri: String): Boolean
    fun clearPreloadedNextTrack()
    fun setGaplessEnabled(enabled: Boolean)
    fun start()
    fun pause()
    fun stop()
    fun seekTo(positionMs: Long)
    fun setVolume(volume: Float)
    fun setBalance(balance: Float)
    fun setPlaybackSpeed(speed: Float)
    fun setNormalizationEnabled(enabled: Boolean)
    fun setAudioGlazeEnabled(enabled: Boolean)

    fun setEqEnabled(enabled: Boolean)
    fun setEqBandGain(bandIndex: Int, gainDb: Float)
    fun resetEq()

    fun setSourcePosition(azimuthDeg: Float, elevationDeg: Float, distance: Float)
    fun setSourceCartesian(position: SpatialPosition)
    fun setEnabled(enabled: Boolean)
    fun setAllowSpeakerPreview(allow: Boolean)
    fun setEnhancedElevation(enhanced: Boolean)
    fun setHrtfPinnaScale(scale: Float)
    fun setHrtfDataset(datasetIndex: Int)
    fun setWideStereoEnabled(enabled: Boolean)
    fun setStereoSpreadDeg(spreadDeg: Float)
    fun setRoomMode(roomMode: Int)
    fun setRoomSize(sizeScale: Float)
    fun setRoomDamping(dampingAlpha: Float)
    fun setRoomPreset(presetIndex: Int) = Unit
    fun setWallMaterial(materialIndex: Int) = Unit
    fun setRoomRt60(rt60Seconds: Float) = Unit
    fun setRoomSizeMeters(sizeMeters: Float) = Unit
    fun setRoomMixTimeMs(mixTimeMs: Float) = Unit
    fun setRoomWallDamping3Band(low: Float, mid: Float, high: Float) = Unit
    fun setRoomDryWet(dryWetRatio: Float) = Unit
    fun setRoomAirAbsorption(hfAirAbsorption: Float) = Unit
    fun setRoomListenerOffset(offsetXNorm: Float, offsetZNorm: Float) = Unit
    fun setEarlyReflectionHrtfEnabled(enabled: Boolean) = Unit
    fun setHrirRepresentationMode(mode: Int) = Unit
    fun setHrtfInterpolationMode(mode: Int) = Unit
    fun setNearFieldEnabled(enabled: Boolean) = Unit
    fun setPinnaNotchEnabled(enabled: Boolean) = Unit
    fun setElevationEqEnabled(enabled: Boolean) = Unit
    fun setFrontBackEqEnabled(enabled: Boolean) = Unit
    fun auditExternalHrtfPack(path: String): FloatArray = FloatArray(14)
    fun normalizeActiveHrtfDiffuseFieldEq(): Boolean = false
    fun setPhysicalDistanceRolloffEnabled(enabled: Boolean) = Unit
    fun setDistanceRolloffExponent(exponent: Float) = Unit
    fun setDopplerEnabled(enabled: Boolean) = Unit
    fun setBassAnchorEnabled(enabled: Boolean)
    fun loadExternalHrtfFile(path: String): Boolean
    fun useBuiltInHrtf()

    // Q4: Native 100-200 Hz quaternion head tracking + telemetry
    fun setHeadTrackingEnabled(enabled: Boolean) = Unit
    fun setHeadTrackingAnchor(anchorAzDeg: Float, anchorElDeg: Float, distanceM: Float) = Unit
    fun submitHeadQuaternion(qx: Float, qy: Float, qz: Float, qw: Float, timestampNs: Long) = Unit
    fun recenterHeadTracking() = Unit
    fun setMagnetometerDriftCorrectionEnabled(enabled: Boolean) = Unit
    fun submitMagnetometerQuaternion(qx: Float, qy: Float, qz: Float, qw: Float, timestampNs: Long) = Unit
    fun setSensorAgeHorizonCapEnabled(enabled: Boolean) = Unit
    fun setTargetLufs(targetLufs: Float) = Unit
    fun setDynamicLoudnessEnabled(enabled: Boolean) = Unit
    fun setDynamicEqEnabled(enabled: Boolean) = Unit
    fun setDynamicEqParams(freqHz: Float, thresholdDb: Float, ratio: Float, attackMs: Float, releaseMs: Float, q: Float) = Unit
    fun setVarispeedMode(mode: Int) = Unit
    fun setGaplessCrossfadeMs(crossfadeMs: Float) = Unit
    fun setDatasetCrossfadeLongEnabled(enabled: Boolean) = Unit
    fun getDspTelemetry(): FloatArray = FloatArray(26)

    fun startAlgorithmicPath(path: SpatialPath)
    fun stopAlgorithmicPath()

    fun getPositionMs(): Long
    fun getDurationMs(): Long
    fun getVisualizationState(): SpatialVisualizationState

    fun setOnTrackCompletedListener(listener: (() -> Unit)?)
    fun setOnGaplessAdvancedListener(listener: (() -> Unit)?)
    fun release()
}
