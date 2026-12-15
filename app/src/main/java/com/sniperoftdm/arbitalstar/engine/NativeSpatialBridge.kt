package com.sniperoftdm.arbitalstar.engine

import android.content.res.AssetManager
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Low-level JNI bindings matching `SpatialEngineBridge.cpp`.
 */
class NativeSpatialEngine {
    companion object {
        init {
            System.loadLibrary("arbiter-spatial-engine")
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
    external fun setBassAnchorEnabled(enabled: Boolean)
    external fun notifyOutputDeviceType(type: Int)
    external fun getVisualizationMetrics(): FloatArray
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
    fun setBassAnchorEnabled(enabled: Boolean)
    fun notifyOutputDeviceType(type: Int)
    fun getVisualizationMetrics(): FloatArray
}

class OboeNativeSpatialBridge(
    private val native: NativeSpatialEngine = NativeSpatialEngine()
) : SpatialBridge {
    override fun create() = native.create()
    override fun destroy() = native.destroy()
    override fun initHrtfAssets(assetManager: AssetManager): Boolean = native.initHrtfAssets(assetManager)
    override fun load(fd: Int, offset: Long, length: Long, startPositionMs: Long, autoPlay: Boolean): Boolean =
        native.loadAndStart(fd, offset, length, startPositionMs, autoPlay)
    override fun preloadNext(fd: Int, offset: Long, length: Long): Boolean =
        native.preloadNext(fd, offset, length)
    override fun clearPreloadedNext() = native.clearPreloadedNext()
    override fun setGaplessEnabled(enabled: Boolean) = native.setGaplessEnabled(enabled)
    override fun consumeGaplessTransition(): Boolean = native.consumeGaplessTransition()

    override fun start() = native.start()
    override fun pause() = native.pause()
    override fun stop() = native.stop()
    override fun seekTo(positionMs: Long) = native.seekTo(positionMs)
    override fun setVolume(volume: Float) = native.setVolume(volume)
    override fun setBalance(balance: Float) = native.setBalance(balance)
    override fun setPlaybackSpeed(speed: Float) = native.setPlaybackSpeed(speed)
    override fun setNormalizationEnabled(enabled: Boolean) = native.setNormalizationEnabled(enabled)
    override fun setAudioGlazeEnabled(enabled: Boolean) = native.setAudioGlazeEnabled(enabled)
    override fun setEqEnabled(enabled: Boolean) = native.setEqEnabled(enabled)
    override fun setEqBandLevel(bandIndex: Int, levelDb: Float) = native.setEqBandLevel(bandIndex, levelDb)
    override fun getPositionMs(): Long = native.getPositionMs()
    override fun getDurationMs(): Long = native.getDurationMs()
    override fun isPlaying(): Boolean = native.isPlaying()
    override fun isTrackFinished(): Boolean = native.isTrackFinished()
    override fun setPosition(x: Float, y: Float, z: Float) = native.setSpatialPosition(x, y, z)
    override fun setSphericalPosition(azimuthDeg: Float, elevationDeg: Float, distance: Float) =
        native.setSpatialSphericalPosition(azimuthDeg, elevationDeg, distance)

    override fun getPosition(): FloatArray = native.getSpatialPosition()
    override fun setSpatialEnabled(enabled: Boolean) = native.setSpatialEnabled(enabled)
    override fun setEnhancedElevationEnabled(enhanced: Boolean) = native.setEnhancedElevationEnabled(enhanced)
    override fun setHrtfPinnaScale(scale: Float) = native.setHrtfPinnaScale(scale)
    override fun setHrtfDataset(datasetIndex: Int) = native.setHrtfDataset(datasetIndex)
    override fun setWideStereoEnabled(enabled: Boolean) = native.setWideStereoEnabled(enabled)
    override fun setRoomMode(roomMode: Int) = native.setRoomMode(roomMode)
    override fun loadExternalHrtfFile(path: String): Boolean = native.loadExternalHrtfFile(path)
    override fun useBuiltInHrtf() = native.useBuiltInHrtf()
    override fun setStereoSpreadDeg(spreadDeg: Float) = native.setStereoSpreadDeg(spreadDeg)
    override fun setRoomSize(sizeScale: Float) = native.setRoomSize(sizeScale)
    override fun setRoomDamping(dampingAlpha: Float) = native.setRoomDamping(dampingAlpha)
    override fun setBassAnchorEnabled(enabled: Boolean) = native.setBassAnchorEnabled(enabled)
    override fun notifyOutputDeviceType(type: Int) = native.notifyOutputDeviceType(type)
    override fun getVisualizationMetrics(): FloatArray = native.getVisualizationMetrics()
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
}
