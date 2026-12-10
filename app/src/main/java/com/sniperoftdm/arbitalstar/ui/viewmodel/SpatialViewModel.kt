package com.sniperoftdm.arbitalstar.ui.viewmodel

import androidx.lifecycle.ViewModel
import com.sniperoftdm.arbitalstar.engine.GeneratorConfig
import com.sniperoftdm.arbitalstar.engine.LoopBehavior
import com.sniperoftdm.arbitalstar.engine.OutputDeviceType
import com.sniperoftdm.arbitalstar.engine.PositionMode
import com.sniperoftdm.arbitalstar.engine.SpatialEngine
import com.sniperoftdm.arbitalstar.engine.SpatialKeyframe
import com.sniperoftdm.arbitalstar.engine.SpatialMode
import com.sniperoftdm.arbitalstar.engine.SpatialPath
import com.sniperoftdm.arbitalstar.engine.SpatialPosition
import com.sniperoftdm.arbitalstar.engine.SpatialVisualizationState
import com.sniperoftdm.arbitalstar.engine.SphericalPosition
import com.sniperoftdm.arbitalstar.engine.TransitionProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

enum class SpatialSnapPreset(val label: String, val azimuthDeg: Float) {
    FRONT("Front", 0f),
    LEFT("Left", 270f),
    RIGHT("Right", 90f),
    BEHIND("Behind", 180f)
}

class SpatialViewModel(
    private val spatialEngine: SpatialEngine
) : ViewModel() {

    val isHrtfEnabled: StateFlow<Boolean> = spatialEngine.isEnabled
    val activeMode: StateFlow<SpatialMode> = spatialEngine.activeMode
    val outputDeviceType: StateFlow<OutputDeviceType> = spatialEngine.outputDeviceType
    val allowSpeakerPreview: StateFlow<Boolean> = spatialEngine.allowSpeakerPreview
    val sourcePosition: StateFlow<SpatialPosition> = spatialEngine.sourcePosition

    private val _orbitSpeed = MutableStateFlow(0.55f)
    val orbitSpeed: StateFlow<Float> = _orbitSpeed.asStateFlow()

    private val _isRandom3d = MutableStateFlow(false)
    val isRandom3d: StateFlow<Boolean> = _isRandom3d.asStateFlow()

    private val _activeSnapPreset = MutableStateFlow<SpatialSnapPreset?>(null)
    val activeSnapPreset: StateFlow<SpatialSnapPreset?> = _activeSnapPreset.asStateFlow()

    // Cached spherical radius/elevation so Auto-Orbit preserves user's chosen distance & elevation
    private var lastDistanceM: Float = 1.8f
    private var lastElevationDeg: Float = 0f

    fun setHrtfEnabled(enabled: Boolean) {
        if (!enabled) {
            spatialEngine.stopAlgorithmicPath()
            _isRandom3d.value = false
        }
        spatialEngine.setEnabled(enabled)
    }

    fun setAllowSpeakerPreview(allow: Boolean) {
        spatialEngine.setAllowSpeakerPreview(allow)
    }

    fun setSourceSpherical(azimuthDeg: Float, elevationDeg: Float, distanceM: Float) {
        val normAz = ((azimuthDeg % 360f) + 360f) % 360f
        val clampedEl = elevationDeg.coerceIn(MIN_ELEVATION, MAX_ELEVATION)
        val clampedDist = distanceM.coerceIn(MIN_DISTANCE_M, MAX_DISTANCE_M)
        lastDistanceM = clampedDist
        lastElevationDeg = clampedEl
        _isRandom3d.value = false
        _activeSnapPreset.value = null
        spatialEngine.setSourcePosition(normAz, clampedEl, clampedDist)
    }

    fun pushSnapStep(azimuthDeg: Float, elevationDeg: Float, distanceM: Float, preset: SpatialSnapPreset) {
        val normAz = ((azimuthDeg % 360f) + 360f) % 360f
        val clampedEl = elevationDeg.coerceIn(MIN_ELEVATION, MAX_ELEVATION)
        val clampedDist = distanceM.coerceIn(MIN_DISTANCE_M, MAX_DISTANCE_M)
        lastDistanceM = clampedDist
        lastElevationDeg = clampedEl
        _isRandom3d.value = false
        _activeSnapPreset.value = preset
        spatialEngine.setSourcePosition(normAz, clampedEl, clampedDist)
    }

    fun setDistance(distanceM: Float) {
        val clamped = distanceM.coerceIn(MIN_DISTANCE_M, MAX_DISTANCE_M)
        lastDistanceM = clamped
        _activeSnapPreset.value = null
        val sph = currentDisplayedSpherical()
        if (activeMode.value == SpatialMode.ALGORITHMIC && !_isRandom3d.value) {
            startCircularOrbit(startAzimuthDeg = sph.azimuthDeg, radiusM = clamped, elevationDeg = lastElevationDeg)
        } else {
            spatialEngine.setSourcePosition(sph.azimuthDeg, lastElevationDeg, clamped)
        }
    }

    fun setElevation(elevationDeg: Float) {
        val clamped = elevationDeg.coerceIn(MIN_ELEVATION, MAX_ELEVATION)
        lastElevationDeg = clamped
        val sph = currentDisplayedSpherical()
        if (activeMode.value == SpatialMode.ALGORITHMIC && !_isRandom3d.value) {
            startCircularOrbit(startAzimuthDeg = sph.azimuthDeg, radiusM = lastDistanceM, elevationDeg = clamped)
        } else {
            spatialEngine.setSourcePosition(sph.azimuthDeg, clamped, lastDistanceM)
        }
    }

    fun setAutoOrbit(enabled: Boolean) {
        if (!enabled) {
            _isRandom3d.value = false
            spatialEngine.stopAlgorithmicPath()
            return
        }
        if (!isHrtfEnabled.value) {
            spatialEngine.setEnabled(true)
        }
        _isRandom3d.value = false
        _activeSnapPreset.value = null
        val sph = currentDisplayedSpherical()
        val radius = sph.distance.coerceIn(0.6f, MAX_DISTANCE_M)
        lastDistanceM = radius
        startCircularOrbit(startAzimuthDeg = sph.azimuthDeg, radiusM = radius, elevationDeg = lastElevationDeg)
    }

    fun setRandom3d(enabled: Boolean) {
        if (!enabled) {
            _isRandom3d.value = false
            spatialEngine.stopAlgorithmicPath()
            return
        }
        if (!isHrtfEnabled.value) {
            spatialEngine.setEnabled(true)
        }
        _isRandom3d.value = true
        _activeSnapPreset.value = null
        val speed = _orbitSpeed.value
        val config = GeneratorConfig(
            seed = System.currentTimeMillis(),
            stepCount = 16,
            positionMode = PositionMode.FREE_RANGE,
            transitionProfile = TransitionProfile.GLIDE,
            speedMultiplier = speed
        )
        spatialEngine.startAlgorithmicPath(
            SpatialPath(
                keyframes = emptyList(),
                loopBehavior = LoopBehavior.CONTINUE_GENERATING,
                name = "Random 3D",
                config = config
            )
        )
    }

    fun setOrbitSpeed(speed: Float) {
        val clamped = speed.coerceIn(MIN_SPEED, MAX_SPEED)
        _orbitSpeed.value = clamped
        if (activeMode.value == SpatialMode.ALGORITHMIC) {
            if (_isRandom3d.value) {
                setRandom3d(true)
            } else {
                val sph = currentDisplayedSpherical()
                startCircularOrbit(
                    startAzimuthDeg = sph.azimuthDeg,
                    radiusM = lastDistanceM.coerceIn(0.6f, MAX_DISTANCE_M),
                    elevationDeg = lastElevationDeg
                )
            }
        }
    }

    fun pollVisualizationState(): SpatialVisualizationState {
        val raw = spatialEngine.getVisualizationState()
        // When headphones aren't connected, native bridge gating leaves native position static
        // while engine.sourcePosition still tracks algorithmic / manual updates.
        val pos = if (raw.isSpatialActive) raw.cartesian else spatialEngine.sourcePosition.value
        return raw.copy(
            cartesian = pos,
            spherical = pos.toSpherical()
        )
    }

    fun currentDisplayedSpherical(): SphericalPosition {
        val sph = pollVisualizationState().spherical
        return SphericalPosition(
            azimuthDeg = sph.azimuthDeg,
            elevationDeg = sph.elevationDeg.coerceIn(MIN_ELEVATION, MAX_ELEVATION),
            distance = sph.distance.coerceIn(0f, MAX_DISTANCE_M)
        )
    }

    private fun startCircularOrbit(startAzimuthDeg: Float, radiusM: Float, elevationDeg: Float) {
        val speed = _orbitSpeed.value.coerceIn(MIN_SPEED, MAX_SPEED)
        val steps = ORBIT_KEYFRAME_COUNT
        // Full 360 deg revolution duration scaled smoothly by speedMultiplier
        val revolutionMs = (6_000f / speed).coerceIn(1_800f, 45_000f)
        val stepDurationMs = (revolutionMs / steps).roundToInt().toLong().coerceAtLeast(36L)

        val keyframes = List(steps) { idx ->
            val az = (startAzimuthDeg + ((idx + 1) * (360f / steps))) % 360f
            SpatialKeyframe(
                position = SphericalPosition(az, elevationDeg, radiusM).toCartesian(),
                durationMs = stepDurationMs,
                transitionProfile = TransitionProfile.GLIDE
            )
        }

        val path = SpatialPath(
            keyframes = keyframes,
            loopBehavior = LoopBehavior.LOOP,
            name = "Auto-Orbit",
            config = GeneratorConfig(
                seed = 0L,
                stepCount = keyframes.size,
                positionMode = PositionMode.FREE_RANGE,
                transitionProfile = TransitionProfile.GLIDE,
                speedMultiplier = speed
            )
        )
        spatialEngine.startAlgorithmicPath(path)
    }

    companion object {
        const val MIN_DISTANCE_M = 0.05f
        const val MAX_DISTANCE_M = 3.0f
        const val MIN_ELEVATION = -45f
        const val MAX_ELEVATION = 90f
        const val MIN_SPEED = 0.15f
        const val MAX_SPEED = 2.0f
        private const val ORBIT_KEYFRAME_COUNT = 36
    }
}
