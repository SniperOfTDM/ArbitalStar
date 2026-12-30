// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.engine

import android.content.res.AssetManager
import android.util.Log
import androidx.annotation.Keep
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Low-level JNI bindings matching `SpatialEngineBridge.cpp`.
 */
@Keep
class NativeSpatialEngine {
    companion object {
        @Volatile
        var isLibraryLoaded: Boolean = false
            private set

        init {
            isLibraryLoaded = try {
                System.loadLibrary("arbiter-spatial-engine")
                true
            } catch (e: UnsatisfiedLinkError) {
                Log.e("NativeSpatialEngine", "Failed to load native audio engine library", e)
                false
            } catch (e: SecurityException) {
                Log.e("NativeSpatialEngine", "Security error loading native audio engine library", e)
                false
            }
        }
    }

    external fun create()
    external fun destroy()
    external fun initHrtfAssets(assetManager: AssetManager): Boolean

    external fun loadAndStart(
        fd: Int,
        offset: Long,
        length: Long,
        startPositionMs: Long,
        autoPlay: Boolean
    ): Boolean

    external fun preloadNext(fd: Int, offset: Long, length: Long): Boolean
    external fun clearPreloadedNext()
    external fun setGaplessEnabled(enabled: Boolean)
    external fun consumeGaplessTransition(): Boolean

    external fun start()
    external fun pause()
    external fun stop()
    external fun seekTo(positionMs: Long)
    external fun setVolume(volume: Float)
    external fun setBalance(balance: Float)
    external fun setPlaybackSpeed(speed: Float)
    external fun setNormalizationEnabled(enabled: Boolean)
    external fun setAudioGlazeEnabled(enabled: Boolean)
    external fun setEqEnabled(enabled: Boolean)
    external fun setEqBandLevel(bandIndex: Int, levelDb: Float)

    external fun getPositionMs(): Long
    external fun getDurationMs(): Long
    external fun isPlaying(): Boolean
    external fun isTrackFinished(): Boolean

    external fun setSpatialPosition(x: Float, y: Float, z: Float)
    external fun setSpatialSphericalPosition(azimuthDeg: Float, elevationDeg: Float, distance: Float)
    external fun getSpatialPosition(): FloatArray
    external fun setSpatialEnabled(enabled: Boolean)
    external fun setEnhancedElevationEnabled(enhanced: Boolean)
    external fun setHrtfPinnaScale(scale: Float)
    external fun setHrtfDataset(datasetIndex: Int)
    external fun setWideStereoEnabled(enabled: Boolean)
    external fun setRoomMode(roomMode: Int)
    external fun loadExternalHrtfFile(path: String): Boolean
    external fun useBuiltInHrtf()
    external fun setStereoSpreadDeg(spreadDeg: Float)
    external fun setRoomSize(sizeScale: Float)
    external fun setRoomDamping(dampingAlpha: Float)
    external fun setRoomPreset(presetIndex: Int)
    external fun setWallMaterial(materialIndex: Int)
    external fun setRoomRt60(rt60Seconds: Float)
    external fun setRoomSizeMeters(sizeMeters: Float)
    external fun setRoomMixTimeMs(mixTimeMs: Float)
    external fun setRoomWallDamping3Band(low: Float, mid: Float, high: Float)
    external fun setRoomDryWet(dryWetRatio: Float)
    external fun setRoomAirAbsorption(hfAirAbsorption: Float)
    external fun setRoomListenerOffset(offsetXNorm: Float, offsetZNorm: Float)
    external fun setEarlyReflectionHrtfEnabled(enabled: Boolean)
    external fun setHrirRepresentationMode(mode: Int)
    external fun setHrtfInterpolationMode(mode: Int)
    external fun setNearFieldEnabled(enabled: Boolean)
    external fun setPinnaNotchEnabled(enabled: Boolean)
    external fun setElevationEqEnabled(enabled: Boolean)
    external fun setFrontBackEqEnabled(enabled: Boolean)
    external fun auditExternalHrtfPack(path: String): FloatArray
    external fun normalizeActiveHrtfDiffuseFieldEq(): Boolean
    external fun setPhysicalDistanceRolloffEnabled(enabled: Boolean)
    external fun setDistanceRolloffExponent(exponent: Float)
    external fun setDopplerEnabled(enabled: Boolean)
    external fun setBassAnchorEnabled(enabled: Boolean)
    external fun notifyOutputDeviceType(type: Int)
    external fun getVisualizationMetrics(): FloatArray
    external fun getDspTelemetry(): FloatArray
    external fun getOutputLatencyNs(): Long
    external fun setNativeOutputSampleRate(sampleRate: Int)
    external fun setHeadTrackingEnabled(enabled: Boolean)
    external fun setHeadTrackingAnchor(anchorAzDeg: Float, anchorElDeg: Float, distanceM: Float)
    external fun submitHeadQuaternion(qx: Float, qy: Float, qz: Float, qw: Float, timestampNs: Long)
    external fun recenterHeadTracking()
    external fun setMagnetometerDriftCorrectionEnabled(enabled: Boolean)
    external fun submitMagnetometerQuaternion(qx: Float, qy: Float, qz: Float, qw: Float, timestampNs: Long)
    external fun setSensorAgeHorizonCapEnabled(enabled: Boolean)
    external fun setTargetLufs(targetLufs: Float)
    external fun setDynamicLoudnessEnabled(enabled: Boolean)
    external fun setDynamicEqEnabled(enabled: Boolean)
    external fun setDynamicEqParams(freqHz: Float, thresholdDb: Float, ratio: Float, attackMs: Float, releaseMs: Float, q: Float)
    external fun setVarispeedMode(mode: Int)
    external fun setGaplessCrossfadeMs(crossfadeMs: Float)
    external fun setDatasetCrossfadeLongEnabled(enabled: Boolean)
}

/**
 * Abstraction over [NativeSpatialEngine] so callers and tests can swap in a fake bridge.
 */
interface SpatialBridge {
    fun create()
    fun destroy()
    fun initHrtfAssets(assetManager: AssetManager): Boolean
    fun load(fd: Int, offset: Long, length: Long, startPositionMs: Long, autoPlay: Boolean): Boolean
    fun preloadNext(fd: Int, offset: Long, length: Long): Boolean
    fun clearPreloadedNext()
    fun setGaplessEnabled(enabled: Boolean)
    fun consumeGaplessTransition(): Boolean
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
    fun setEqBandLevel(bandIndex: Int, levelDb: Float)
    fun getPositionMs(): Long
    fun getDurationMs(): Long
    fun isPlaying(): Boolean
    fun isTrackFinished(): Boolean
    fun setPosition(x: Float, y: Float, z: Float)
    fun setSphericalPosition(azimuthDeg: Float, elevationDeg: Float, distance: Float)
    fun getPosition(): FloatArray
    fun setSpatialEnabled(enabled: Boolean)
    fun setEnhancedElevationEnabled(enhanced: Boolean)
    fun setHrtfPinnaScale(scale: Float)
    fun setHrtfDataset(datasetIndex: Int)
    fun setWideStereoEnabled(enabled: Boolean)
    fun setRoomMode(roomMode: Int)
    fun loadExternalHrtfFile(path: String): Boolean
    fun useBuiltInHrtf()
    fun setStereoSpreadDeg(spreadDeg: Float)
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
    fun notifyOutputDeviceType(type: Int)
    fun getVisualizationMetrics(): FloatArray
    fun getDspTelemetry(): FloatArray
    fun getOutputLatencyNs(): Long
    fun setNativeOutputSampleRate(sampleRate: Int)
    fun setHeadTrackingEnabled(enabled: Boolean)
    fun setHeadTrackingAnchor(anchorAzDeg: Float, anchorElDeg: Float, distanceM: Float)
    fun submitHeadQuaternion(qx: Float, qy: Float, qz: Float, qw: Float, timestampNs: Long)
    fun recenterHeadTracking()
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
}

class OboeNativeSpatialBridge(
    private val native: NativeSpatialEngine = NativeSpatialEngine()
) : SpatialBridge {
    private inline fun runNative(block: () -> Unit) {
        if (!NativeSpatialEngine.isLibraryLoaded) return
        try {
            block()
        } catch (_: UnsatisfiedLinkError) {
            // Native library unavailable on this ABI
        }
    }

    private inline fun <T> callNative(fallback: T, block: () -> T): T {
        if (!NativeSpatialEngine.isLibraryLoaded) return fallback
        return try {
            block()
        } catch (_: UnsatisfiedLinkError) {
            fallback
        }
    }

    override fun create() = runNative { native.create() }
    override fun destroy() = runNative { native.destroy() }
    override fun initHrtfAssets(assetManager: AssetManager): Boolean =
        callNative(false) { native.initHrtfAssets(assetManager) }
    override fun load(fd: Int, offset: Long, length: Long, startPositionMs: Long, autoPlay: Boolean): Boolean =
        callNative(false) { native.loadAndStart(fd, offset, length, startPositionMs, autoPlay) }
    override fun preloadNext(fd: Int, offset: Long, length: Long): Boolean =
        callNative(false) { native.preloadNext(fd, offset, length) }
    override fun clearPreloadedNext() = runNative { native.clearPreloadedNext() }
    override fun setGaplessEnabled(enabled: Boolean) = runNative { native.setGaplessEnabled(enabled) }
    override fun consumeGaplessTransition(): Boolean =
        callNative(false) { native.consumeGaplessTransition() }

    override fun start() = runNative { native.start() }
    override fun pause() = runNative { native.pause() }
    override fun stop() = runNative { native.stop() }
    override fun seekTo(positionMs: Long) = runNative { native.seekTo(positionMs) }
    override fun setVolume(volume: Float) = runNative { native.setVolume(volume) }
    override fun setBalance(balance: Float) = runNative { native.setBalance(balance) }
    override fun setPlaybackSpeed(speed: Float) = runNative { native.setPlaybackSpeed(speed) }
    override fun setNormalizationEnabled(enabled: Boolean) = runNative { native.setNormalizationEnabled(enabled) }
    override fun setAudioGlazeEnabled(enabled: Boolean) = runNative { native.setAudioGlazeEnabled(enabled) }
    override fun setEqEnabled(enabled: Boolean) = runNative { native.setEqEnabled(enabled) }
    override fun setEqBandLevel(bandIndex: Int, levelDb: Float) = runNative { native.setEqBandLevel(bandIndex, levelDb) }
    override fun getPositionMs(): Long = callNative(0L) { native.getPositionMs() }
    override fun getDurationMs(): Long = callNative(0L) { native.getDurationMs() }
    override fun isPlaying(): Boolean = callNative(false) { native.isPlaying() }
    override fun isTrackFinished(): Boolean = callNative(false) { native.isTrackFinished() }
    override fun setPosition(x: Float, y: Float, z: Float) = runNative { native.setSpatialPosition(x, y, z) }
    override fun setSphericalPosition(azimuthDeg: Float, elevationDeg: Float, distance: Float) =
        runNative { native.setSpatialSphericalPosition(azimuthDeg, elevationDeg, distance) }

    override fun getPosition(): FloatArray =
        callNative(floatArrayOf(0f, 0f, -1f)) { native.getSpatialPosition() }
    override fun setSpatialEnabled(enabled: Boolean) = runNative { native.setSpatialEnabled(enabled) }
    override fun setEnhancedElevationEnabled(enhanced: Boolean) = runNative { native.setEnhancedElevationEnabled(enhanced) }
    override fun setHrtfPinnaScale(scale: Float) = runNative { native.setHrtfPinnaScale(scale) }
    override fun setHrtfDataset(datasetIndex: Int) = runNative { native.setHrtfDataset(datasetIndex) }
    override fun setWideStereoEnabled(enabled: Boolean) = runNative { native.setWideStereoEnabled(enabled) }
    override fun setRoomMode(roomMode: Int) = runNative { native.setRoomMode(roomMode) }
    override fun loadExternalHrtfFile(path: String): Boolean =
        callNative(false) { native.loadExternalHrtfFile(path) }
    override fun useBuiltInHrtf() = runNative { native.useBuiltInHrtf() }
    override fun setStereoSpreadDeg(spreadDeg: Float) = runNative { native.setStereoSpreadDeg(spreadDeg) }
    override fun setRoomSize(sizeScale: Float) = runNative { native.setRoomSize(sizeScale) }
    override fun setRoomDamping(dampingAlpha: Float) = runNative { native.setRoomDamping(dampingAlpha) }
    override fun setRoomPreset(presetIndex: Int) = runNative { native.setRoomPreset(presetIndex) }
    override fun setWallMaterial(materialIndex: Int) = runNative { native.setWallMaterial(materialIndex) }
    override fun setRoomRt60(rt60Seconds: Float) = runNative { native.setRoomRt60(rt60Seconds) }
    override fun setRoomSizeMeters(sizeMeters: Float) = runNative { native.setRoomSizeMeters(sizeMeters) }
    override fun setRoomMixTimeMs(mixTimeMs: Float) = runNative { native.setRoomMixTimeMs(mixTimeMs) }
    override fun setRoomWallDamping3Band(low: Float, mid: Float, high: Float) =
        runNative { native.setRoomWallDamping3Band(low, mid, high) }
    override fun setRoomDryWet(dryWetRatio: Float) = runNative { native.setRoomDryWet(dryWetRatio) }
    override fun setRoomAirAbsorption(hfAirAbsorption: Float) = runNative { native.setRoomAirAbsorption(hfAirAbsorption) }
    override fun setRoomListenerOffset(offsetXNorm: Float, offsetZNorm: Float) =
        runNative { native.setRoomListenerOffset(offsetXNorm, offsetZNorm) }
    override fun setEarlyReflectionHrtfEnabled(enabled: Boolean) =
        runNative { native.setEarlyReflectionHrtfEnabled(enabled) }
    override fun setHrirRepresentationMode(mode: Int) = runNative { native.setHrirRepresentationMode(mode) }
    override fun setHrtfInterpolationMode(mode: Int) = runNative { native.setHrtfInterpolationMode(mode) }
    override fun setNearFieldEnabled(enabled: Boolean) = runNative { native.setNearFieldEnabled(enabled) }
    override fun setPinnaNotchEnabled(enabled: Boolean) = runNative { native.setPinnaNotchEnabled(enabled) }
    override fun setElevationEqEnabled(enabled: Boolean) = runNative { native.setElevationEqEnabled(enabled) }
    override fun setFrontBackEqEnabled(enabled: Boolean) = runNative { native.setFrontBackEqEnabled(enabled) }
    override fun auditExternalHrtfPack(path: String): FloatArray =
        callNative(FloatArray(14)) { native.auditExternalHrtfPack(path) }
    override fun normalizeActiveHrtfDiffuseFieldEq(): Boolean =
        callNative(false) { native.normalizeActiveHrtfDiffuseFieldEq() }
    override fun setPhysicalDistanceRolloffEnabled(enabled: Boolean) =
        runNative { native.setPhysicalDistanceRolloffEnabled(enabled) }
    override fun setDistanceRolloffExponent(exponent: Float) =
        runNative { native.setDistanceRolloffExponent(exponent) }
    override fun setDopplerEnabled(enabled: Boolean) =
        runNative { native.setDopplerEnabled(enabled) }
    override fun setBassAnchorEnabled(enabled: Boolean) = runNative { native.setBassAnchorEnabled(enabled) }
    override fun notifyOutputDeviceType(type: Int) = runNative { native.notifyOutputDeviceType(type) }
    override fun getVisualizationMetrics(): FloatArray =
        callNative(floatArrayOf(0f, 0f, -1f, 0f, 0f)) { native.getVisualizationMetrics() }
    override fun getDspTelemetry(): FloatArray =
        callNative(FloatArray(26)) { native.getDspTelemetry() }
    override fun getOutputLatencyNs(): Long =
        callNative(0L) { native.getOutputLatencyNs() }
    override fun setNativeOutputSampleRate(sampleRate: Int) =
        runNative { native.setNativeOutputSampleRate(sampleRate) }
    override fun setHeadTrackingEnabled(enabled: Boolean) =
        runNative { native.setHeadTrackingEnabled(enabled) }
    override fun setHeadTrackingAnchor(anchorAzDeg: Float, anchorElDeg: Float, distanceM: Float) =
        runNative { native.setHeadTrackingAnchor(anchorAzDeg, anchorElDeg, distanceM) }
    override fun submitHeadQuaternion(qx: Float, qy: Float, qz: Float, qw: Float, timestampNs: Long) =
        runNative { native.submitHeadQuaternion(qx, qy, qz, qw, timestampNs) }
    override fun recenterHeadTracking() =
        runNative { native.recenterHeadTracking() }
    override fun setMagnetometerDriftCorrectionEnabled(enabled: Boolean) =
        runNative { native.setMagnetometerDriftCorrectionEnabled(enabled) }
    override fun submitMagnetometerQuaternion(qx: Float, qy: Float, qz: Float, qw: Float, timestampNs: Long) =
        runNative { native.submitMagnetometerQuaternion(qx, qy, qz, qw, timestampNs) }
    override fun setSensorAgeHorizonCapEnabled(enabled: Boolean) =
        runNative { native.setSensorAgeHorizonCapEnabled(enabled) }
    override fun setTargetLufs(targetLufs: Float) =
        runNative { native.setTargetLufs(targetLufs) }
    override fun setDynamicLoudnessEnabled(enabled: Boolean) =
        runNative { native.setDynamicLoudnessEnabled(enabled) }
    override fun setDynamicEqEnabled(enabled: Boolean) =
        runNative { native.setDynamicEqEnabled(enabled) }
    override fun setDynamicEqParams(freqHz: Float, thresholdDb: Float, ratio: Float, attackMs: Float, releaseMs: Float, q: Float) =
        runNative { native.setDynamicEqParams(freqHz, thresholdDb, ratio, attackMs, releaseMs, q) }
    override fun setVarispeedMode(mode: Int) =
        runNative { native.setVarispeedMode(mode) }
    override fun setGaplessCrossfadeMs(crossfadeMs: Float) =
        runNative { native.setGaplessCrossfadeMs(crossfadeMs) }
    override fun setDatasetCrossfadeLongEnabled(enabled: Boolean) =
        runNative { native.setDatasetCrossfadeLongEnabled(enabled) }
}

class FakeSpatialBridge : SpatialBridge {
    private val position = AtomicReference(floatArrayOf(0f, 0f, -1f))
    private val enabled = AtomicBoolean(false)
    private val playing = AtomicBoolean(false)
    private val deviceType = AtomicInteger(OutputDeviceType.SPEAKER.toNativeInt())
    private val positionMs = AtomicLong(0L)
    private val durationMs = AtomicLong(180_000L)

    override fun create() = Unit
    override fun destroy() { playing.set(false) }
    override fun initHrtfAssets(assetManager: AssetManager): Boolean = true
    override fun load(fd: Int, offset: Long, length: Long, startPositionMs: Long, autoPlay: Boolean): Boolean {
        positionMs.set(startPositionMs)
        playing.set(autoPlay)
        return true
    }
    override fun preloadNext(fd: Int, offset: Long, length: Long): Boolean = false
    override fun clearPreloadedNext() = Unit
    override fun setGaplessEnabled(enabled: Boolean) = Unit
    override fun consumeGaplessTransition(): Boolean = false

    override fun start() { playing.set(true) }
    override fun pause() { playing.set(false) }
    override fun stop() {
        playing.set(false)
        positionMs.set(0L)
    }

    override fun seekTo(positionMs: Long) { this.positionMs.set(positionMs) }
    override fun setVolume(volume: Float) = Unit
    override fun setBalance(balance: Float) = Unit
    override fun setPlaybackSpeed(speed: Float) = Unit
    override fun setNormalizationEnabled(enabled: Boolean) = Unit
    override fun setAudioGlazeEnabled(enabled: Boolean) = Unit
    override fun setEqEnabled(enabled: Boolean) = Unit
    override fun setEqBandLevel(bandIndex: Int, levelDb: Float) = Unit
    override fun getPositionMs(): Long = positionMs.get()
    override fun getDurationMs(): Long = durationMs.get()
    override fun isPlaying(): Boolean = playing.get()
    override fun isTrackFinished(): Boolean = false

    override fun setPosition(x: Float, y: Float, z: Float) {
        position.set(floatArrayOf(x, y, z))
    }

    override fun setSphericalPosition(azimuthDeg: Float, elevationDeg: Float, distance: Float) {
        val c = SphericalPosition(azimuthDeg, elevationDeg, distance).toCartesian()
        setPosition(c.x, c.y, c.z)
    }

    override fun getPosition(): FloatArray = position.get().clone()
    override fun setSpatialEnabled(enabled: Boolean) { this.enabled.set(enabled) }
    override fun setEnhancedElevationEnabled(enhanced: Boolean) = Unit
    override fun setHrtfPinnaScale(scale: Float) = Unit
    override fun setHrtfDataset(datasetIndex: Int) = Unit
    override fun setWideStereoEnabled(enabled: Boolean) = Unit
    override fun setRoomMode(roomMode: Int) = Unit
    override fun loadExternalHrtfFile(path: String): Boolean = true
    override fun useBuiltInHrtf() = Unit
    override fun setStereoSpreadDeg(spreadDeg: Float) = Unit
    override fun setRoomSize(sizeScale: Float) = Unit
    override fun setRoomDamping(dampingAlpha: Float) = Unit
    override fun setBassAnchorEnabled(enabled: Boolean) = Unit
    override fun notifyOutputDeviceType(type: Int) { deviceType.set(type) }
    override fun getVisualizationMetrics(): FloatArray {
        val p = position.get()
        return floatArrayOf(p[0], p[1], p[2], 0f, 0f)
    }
    override fun getDspTelemetry(): FloatArray = FloatArray(26)
    override fun getOutputLatencyNs(): Long = 0L
    override fun setNativeOutputSampleRate(sampleRate: Int) = Unit
    override fun setHeadTrackingEnabled(enabled: Boolean) = Unit
    override fun setHeadTrackingAnchor(anchorAzDeg: Float, anchorElDeg: Float, distanceM: Float) = Unit
    override fun submitHeadQuaternion(qx: Float, qy: Float, qz: Float, qw: Float, timestampNs: Long) = Unit
    override fun recenterHeadTracking() = Unit
}
