// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sniperoftdm.arbitalstar.engine.GeneratorConfig
import com.sniperoftdm.arbitalstar.engine.LoopBehavior
import com.sniperoftdm.arbitalstar.engine.OutputDeviceType
import com.sniperoftdm.arbitalstar.engine.PositionMode
import com.sniperoftdm.arbitalstar.engine.SpatialEngine
import com.sniperoftdm.arbitalstar.engine.SpatialKeyframe
import com.sniperoftdm.arbitalstar.engine.SpatialMode
import com.sniperoftdm.arbitalstar.engine.SpatialPath
import com.sniperoftdm.arbitalstar.engine.SpatialPosition
import com.sniperoftdm.arbitalstar.engine.SpatialSensorTracker
import com.sniperoftdm.arbitalstar.engine.SpatialVisualizationState
import com.sniperoftdm.arbitalstar.engine.SphericalPosition
import com.sniperoftdm.arbitalstar.engine.TransitionProfile
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

enum class SpatialSnapPreset(val label: String, val azimuthDeg: Float, val elevationDeg: Float = 0f) {
    FRONT("Front", 0f, 0f),
    LEFT("Left", 270f, 0f),
    RIGHT("Right", 90f, 0f),
    BEHIND("Behind", 180f, 0f),
    OVERHEAD("Overhead", 0f, 90f),
    BELOW("Below", 0f, -70f)
}

enum class SpatialChoreography(val label: String) {
    MANUAL("Manual"),
    ORBIT("Orbit"),
    DOME_FLYOVER("Dome Flyover"),
    FIGURE_8("Figure-8"),
    HELIX("3D Helix"),
    RANDOM_3D("Random 3D"),
    GYRO_LOCK("Gyro Lock")
}

class SpatialViewModel(
    private val spatialEngine: SpatialEngine,
    private val sensorTracker: SpatialSensorTracker
) : ViewModel() {

    val isHrtfEnabled: StateFlow<Boolean> = spatialEngine.isEnabled
    val activeMode: StateFlow<SpatialMode> = spatialEngine.activeMode
    val outputDeviceType: StateFlow<OutputDeviceType> = spatialEngine.outputDeviceType
    val allowSpeakerPreview: StateFlow<Boolean> = spatialEngine.allowSpeakerPreview
    val enhancedElevation: StateFlow<Boolean> = spatialEngine.enhancedElevation
    val audioGlazeEnabled: StateFlow<Boolean> = spatialEngine.audioGlazeEnabled
    val sourcePosition: StateFlow<SpatialPosition> = spatialEngine.sourcePosition
    val isGyroAvailable: Boolean = sensorTracker.isAvailable

    private val _orbitSpeed = MutableStateFlow(0.55f)
    val orbitSpeed: StateFlow<Float> = _orbitSpeed.asStateFlow()

    private val _activeChoreography = MutableStateFlow(SpatialChoreography.MANUAL)
    val activeChoreography: StateFlow<SpatialChoreography> = _activeChoreography.asStateFlow()

    private val _activeSnapPreset = MutableStateFlow<SpatialSnapPreset?>(null)
    val activeSnapPreset: StateFlow<SpatialSnapPreset?> = _activeSnapPreset.asStateFlow()

    private val _isComparingStereo = MutableStateFlow(false)
    val isComparingStereo: StateFlow<Boolean> = _isComparingStereo.asStateFlow()

    private val _gyroYawDeg = MutableStateFlow(0f)
    val gyroYawDeg: StateFlow<Float> = _gyroYawDeg.asStateFlow()

    private val _gyroStatusMessage = MutableStateFlow<String?>(null)
    val gyroStatusMessage: StateFlow<String?> = _gyroStatusMessage.asStateFlow()

    // Cached spherical radius/elevation so choreographies preserve user's chosen distance & elevation
    private var lastDistanceM: Float = 1.8f
    private var lastElevationDeg: Float = 0f
    private var lastStableAzimuthDeg: Float = 0f
    private var gyroAnchorAzimuthDeg: Float = 0f
    private var gyroAnchorElevationDeg: Float = 0f
    private var gyroJob: Job? = null
    private var hrtfBeforeCompare: Boolean = false

    fun setHrtfEnabled(enabled: Boolean) {
        _isComparingStereo.value = false
        if (!enabled) {
            stopAllMotion()
        }
        spatialEngine.setEnabled(enabled)
    }

    fun setAllowSpeakerPreview(allow: Boolean) {
        spatialEngine.setAllowSpeakerPreview(allow)
    }

    fun setEnhancedElevation(enhanced: Boolean) {
        spatialEngine.setEnhancedElevation(enhanced)
    }

    fun setAudioGlazeEnabled(enabled: Boolean) {
        spatialEngine.setAudioGlazeEnabled(enabled)
    }

    /**
     * Hold-to-Compare A/B: temporarily bypasses native KEMAR HRTF while held without
     * cancelling the active orbit/gyro choreography, then restores HRTF on release.
     */
    fun setCompareStereoHeld(held: Boolean) {
        if (held) {
            if (!_isComparingStereo.value && isHrtfEnabled.value) {
                hrtfBeforeCompare = true
                _isComparingStereo.value = true
                spatialEngine.setEnabled(false)
            }
        } else {
            if (_isComparingStereo.value) {
                _isComparingStereo.value = false
                if (hrtfBeforeCompare) {
                    hrtfBeforeCompare = false
                    spatialEngine.setEnabled(true)
                }
            }
        }
    }

    fun setSourceSpherical(azimuthDeg: Float, elevationDeg: Float, distanceM: Float) {
        val normAz = ((azimuthDeg % 360f) + 360f) % 360f
        val clampedEl = elevationDeg.coerceIn(MIN_ELEVATION, MAX_ELEVATION)
        val clampedDist = distanceM.coerceIn(MIN_DISTANCE_M, MAX_DISTANCE_M)
        lastDistanceM = clampedDist
        lastElevationDeg = clampedEl
        stopGyroTracking()
        _activeChoreography.value = SpatialChoreography.MANUAL
        _activeSnapPreset.value = null
        spatialEngine.setSourcePosition(normAz, clampedEl, clampedDist)
    }

    fun pushSnapStep(azimuthDeg: Float, elevationDeg: Float, distanceM: Float, preset: SpatialSnapPreset) {
        val normAz = ((azimuthDeg % 360f) + 360f) % 360f
        val clampedEl = elevationDeg.coerceIn(MIN_ELEVATION, MAX_ELEVATION)
        val clampedDist = distanceM.coerceIn(MIN_DISTANCE_M, MAX_DISTANCE_M)
        lastDistanceM = clampedDist
        lastElevationDeg = clampedEl
        stopGyroTracking()
        _activeChoreography.value = SpatialChoreography.MANUAL
        _activeSnapPreset.value = preset
        spatialEngine.setSourcePosition(normAz, clampedEl, clampedDist)
    }

    fun setDistance(distanceM: Float) {
        val clamped = distanceM.coerceIn(MIN_DISTANCE_M, MAX_DISTANCE_M)
        lastDistanceM = clamped
        _activeSnapPreset.value = null
        val sph = currentDisplayedSpherical()
        when (_activeChoreography.value) {
            SpatialChoreography.ORBIT -> startCircularOrbit(sph.azimuthDeg, clamped, lastElevationDeg)
            SpatialChoreography.DOME_FLYOVER -> startDomeFlyoverPath(clamped)
            SpatialChoreography.FIGURE_8 -> startFigureEightPath(clamped, lastElevationDeg)
            SpatialChoreography.HELIX -> startHelixPath(sph.azimuthDeg, clamped)
            SpatialChoreography.GYRO_LOCK -> {
                spatialEngine.setHeadTrackingAnchor(gyroAnchorAzimuthDeg, gyroAnchorElevationDeg, clamped)
                spatialEngine.setSourcePosition(sph.azimuthDeg, sph.elevationDeg, clamped)
            }
            else -> spatialEngine.setSourcePosition(sph.azimuthDeg, lastElevationDeg, clamped)
        }
    }

    fun setElevation(elevationDeg: Float) {
        val clamped = elevationDeg.coerceIn(MIN_ELEVATION, MAX_ELEVATION)
        lastElevationDeg = clamped
        val sph = currentDisplayedSpherical()
        when (_activeChoreography.value) {
            SpatialChoreography.ORBIT -> startCircularOrbit(sph.azimuthDeg, lastDistanceM, clamped)
            SpatialChoreography.FIGURE_8 -> startFigureEightPath(lastDistanceM, clamped)
            SpatialChoreography.GYRO_LOCK -> {
                gyroAnchorElevationDeg = clamped
                spatialEngine.setHeadTrackingAnchor(gyroAnchorAzimuthDeg, gyroAnchorElevationDeg, lastDistanceM)
                spatialEngine.setSourcePosition(sph.azimuthDeg, clamped, lastDistanceM)
            }
            else -> spatialEngine.setSourcePosition(sph.azimuthDeg, clamped, lastDistanceM)
        }
    }

    fun selectChoreography(mode: SpatialChoreography) {
        if (mode == _activeChoreography.value && mode != SpatialChoreography.MANUAL) {
            stopAllMotion()
            return
        }
        if (mode == SpatialChoreography.MANUAL) {
            stopAllMotion()
            return
        }
        if (!isHrtfEnabled.value && !_isComparingStereo.value) {
            spatialEngine.setEnabled(true)
        }
        _activeSnapPreset.value = null
        _gyroStatusMessage.value = null
        stopGyroTracking()

        val sph = currentDisplayedSpherical()
        val radius = sph.distance.coerceIn(0.8f, MAX_DISTANCE_M)
        lastDistanceM = radius

        when (mode) {
            SpatialChoreography.ORBIT -> {
                _activeChoreography.value = SpatialChoreography.ORBIT
                startCircularOrbit(sph.azimuthDeg, radius, lastElevationDeg)
            }
            SpatialChoreography.DOME_FLYOVER -> {
                _activeChoreography.value = SpatialChoreography.DOME_FLYOVER
                startDomeFlyoverPath(radius)
            }
            SpatialChoreography.FIGURE_8 -> {
                _activeChoreography.value = SpatialChoreography.FIGURE_8
                startFigureEightPath(radius, lastElevationDeg)
            }
            SpatialChoreography.HELIX -> {
                _activeChoreography.value = SpatialChoreography.HELIX
                startHelixPath(sph.azimuthDeg, radius)
            }
            SpatialChoreography.RANDOM_3D -> {
                _activeChoreography.value = SpatialChoreography.RANDOM_3D
                startRandom3dPath()
            }
            SpatialChoreography.GYRO_LOCK -> {
                startGyroAnchor(sph.azimuthDeg, lastElevationDeg)
            }
            SpatialChoreography.MANUAL -> stopAllMotion()
        }
    }

    fun recenterGyro() {
        if (_activeChoreography.value != SpatialChoreography.GYRO_LOCK) return
        sensorTracker.recenter()
        gyroAnchorAzimuthDeg = 0f
        gyroAnchorElevationDeg = 0f
        lastElevationDeg = 0f
        _gyroYawDeg.value = 0f
        spatialEngine.setHeadTrackingAnchor(0f, 0f, lastDistanceM)
        spatialEngine.recenterHeadTracking()
        spatialEngine.setSourcePosition(0f, 0f, lastDistanceM)
    }

    fun setOrbitSpeed(speed: Float) {
        val clamped = speed.coerceIn(MIN_SPEED, MAX_SPEED)
        _orbitSpeed.value = clamped
        val sph = currentDisplayedSpherical()
        val radius = lastDistanceM.coerceIn(0.8f, MAX_DISTANCE_M)
        when (_activeChoreography.value) {
            SpatialChoreography.ORBIT -> startCircularOrbit(sph.azimuthDeg, radius, lastElevationDeg)
            SpatialChoreography.DOME_FLYOVER -> startDomeFlyoverPath(radius)
            SpatialChoreography.FIGURE_8 -> startFigureEightPath(radius, lastElevationDeg)
            SpatialChoreography.HELIX -> startHelixPath(sph.azimuthDeg, radius)
            SpatialChoreography.RANDOM_3D -> startRandom3dPath()
            else -> Unit
        }
    }

    fun pollVisualizationState(): SpatialVisualizationState {
        val raw = spatialEngine.getVisualizationState()
        val pos = raw.cartesian
        val sphRaw = pos.toSpherical()
        val horizDist = kotlin.math.hypot(pos.x, pos.z)
        val stableAz = if (horizDist > 0.03f) {
            lastStableAzimuthDeg = sphRaw.azimuthDeg
            sphRaw.azimuthDeg
        } else {
            lastStableAzimuthDeg
        }
        return raw.copy(
            cartesian = pos,
            spherical = sphRaw.copy(azimuthDeg = stableAz)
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

    private fun stopAllMotion() {
        stopGyroTracking()
        spatialEngine.stopAlgorithmicPath()
        _activeChoreography.value = SpatialChoreography.MANUAL
    }

    fun setMagnetometerDriftCorrectionEnabled(enabled: Boolean) {
        sensorTracker.setMagnetometerDriftCorrectionEnabled(enabled)
        spatialEngine.setMagnetometerDriftCorrectionEnabled(enabled)
    }

    private fun stopGyroTracking() {
        gyroJob?.cancel()
        gyroJob = null
        sensorTracker.setOnQuaternionListener(null)
        sensorTracker.setOnMagnetometerQuaternionListener(null)
        sensorTracker.stop()
        spatialEngine.setHeadTrackingEnabled(false)
        _gyroYawDeg.value = 0f
    }

    private fun startGyroAnchor(anchorAz: Float, anchorEl: Float) {
        spatialEngine.stopAlgorithmicPath()
        sensorTracker.setOnQuaternionListener { qx, qy, qz, qw, tsNs ->
            spatialEngine.submitHeadQuaternion(qx, qy, qz, qw, tsNs)
        }
        sensorTracker.setOnMagnetometerQuaternionListener { qx, qy, qz, qw, tsNs ->
            spatialEngine.submitMagnetometerQuaternion(qx, qy, qz, qw, tsNs)
        }
        if (!sensorTracker.isAvailable || !sensorTracker.start()) {
            sensorTracker.setOnQuaternionListener(null)
            _activeChoreography.value = SpatialChoreography.MANUAL
            _gyroStatusMessage.value = "Gyroscope sensor not available on this device"
            return
        }
        _gyroStatusMessage.value = null
        gyroAnchorAzimuthDeg = anchorAz
        gyroAnchorElevationDeg = anchorEl
        spatialEngine.setHeadTrackingAnchor(anchorAz, anchorEl, lastDistanceM)
        spatialEngine.recenterHeadTracking()
        spatialEngine.setHeadTrackingEnabled(true)
        _activeChoreography.value = SpatialChoreography.GYRO_LOCK

        gyroJob?.cancel()
        gyroJob = viewModelScope.launch {
            sensorTracker.orientationDelta.collect { delta ->
                _gyroYawDeg.value = delta.yawDeltaDeg
                // Turning the phone right (+yaw) shifts the anchored sound source left (-yaw)
                val targetAz = ((gyroAnchorAzimuthDeg - delta.yawDeltaDeg) % 360f + 360f) % 360f
                val targetEl = (gyroAnchorElevationDeg + delta.pitchDeltaDeg)
                    .coerceIn(MIN_ELEVATION, MAX_ELEVATION)
                spatialEngine.setSourcePosition(targetAz, targetEl, lastDistanceM)
            }
        }
    }

    private fun startCircularOrbit(startAzimuthDeg: Float, radiusM: Float, elevationDeg: Float) {
        val speed = _orbitSpeed.value.coerceIn(MIN_SPEED, MAX_SPEED)
        val steps = ORBIT_KEYFRAME_COUNT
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
        launchLoopingPath("Auto-Orbit", keyframes, speed)
    }

    private fun startFigureEightPath(radiusM: Float, elevationDeg: Float) {
        val speed = _orbitSpeed.value.coerceIn(MIN_SPEED, MAX_SPEED)
        val steps = 48
        val cycleMs = (8_500f / speed).coerceIn(2_600f, 55_000f)
        val stepDurationMs = (cycleMs / steps).roundToInt().toLong().coerceAtLeast(36L)

        val scale = radiusM.coerceIn(1.0f, 2.5f)
        val y = (scale * sin(elevationDeg * (PI / 180.0))).toFloat()
        val keyframes = List(steps) { idx ->
            val theta = (2.0 * PI * (idx + 1) / steps).toFloat()
            val x = scale * sin(theta)
            val z = -scale * sin(theta) * cos(theta) * 1.45f
            SpatialKeyframe(
                position = SpatialPosition(x, y, z),
                durationMs = stepDurationMs,
                transitionProfile = TransitionProfile.GLIDE
            )
        }
        launchLoopingPath("Figure-8", keyframes, speed)
    }

    private fun startDomeFlyoverPath(radiusM: Float) {
        val speed = _orbitSpeed.value.coerceIn(MIN_SPEED, MAX_SPEED)
        val steps = 48
        val cycleMs = (7_800f / speed).coerceIn(2_400f, 52_000f)
        val stepDurationMs = (cycleMs / steps).roundToInt().toLong().coerceAtLeast(36L)

        // Vertical sagittal great-circle flyover: Front (0°) -> Overhead (+90°) -> Behind (180°) -> Below (-90°)
        val r = radiusM.coerceIn(1.2f, 2.4f)
        val keyframes = List(steps) { idx ->
            val theta = (2.0 * PI * (idx + 1) / steps).toFloat()
            val y = r * sin(theta)
            val z = -r * cos(theta)
            val x = r * 0.16f * sin(theta * 2f) // slight gentle lateral shimmer so flyover feels vivid
            SpatialKeyframe(
                position = SpatialPosition(x, y, z),
                durationMs = stepDurationMs,
                transitionProfile = TransitionProfile.GLIDE
            )
        }
        launchLoopingPath("Dome Flyover", keyframes, speed)
    }

    private fun startHelixPath(startAzimuthDeg: Float, radiusM: Float) {
        val speed = _orbitSpeed.value.coerceIn(MIN_SPEED, MAX_SPEED)
        val steps = 48
        val cycleMs = (9_000f / speed).coerceIn(2_800f, 60_000f)
        val stepDurationMs = (cycleMs / steps).roundToInt().toLong().coerceAtLeast(36L)

        val keyframes = List(steps) { idx ->
            val frac = (idx + 1).toFloat() / steps
            val az = (startAzimuthDeg + frac * 720f) % 360f
            val el = (12f + 72f * sin(frac * 2f * PI.toFloat())).coerceIn(MIN_ELEVATION, MAX_ELEVATION)
            val r = (radiusM * (0.82f + 0.25f * cos(frac * 2f * PI.toFloat())))
                .coerceIn(0.75f, MAX_DISTANCE_M)
            SpatialKeyframe(
                position = SphericalPosition(az, el, r).toCartesian(),
                durationMs = stepDurationMs,
                transitionProfile = TransitionProfile.GLIDE
            )
        }
        launchLoopingPath("3D Helix", keyframes, speed)
    }

    private fun startRandom3dPath() {
        val speed = _orbitSpeed.value.coerceIn(MIN_SPEED, MAX_SPEED)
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

    private fun launchLoopingPath(name: String, keyframes: List<SpatialKeyframe>, speed: Float) {
        val path = SpatialPath(
            keyframes = keyframes,
            loopBehavior = LoopBehavior.LOOP,
            name = name,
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

    override fun onCleared() {
        stopGyroTracking()
        super.onCleared()
    }

    companion object {
        const val MIN_DISTANCE_M = 0.05f
        const val MAX_DISTANCE_M = 3.0f
        const val MIN_ELEVATION = -90f
        const val MAX_ELEVATION = 90f
        const val MIN_SPEED = 0.15f
        const val MAX_SPEED = 2.0f
        private const val ORBIT_KEYFRAME_COUNT = 36
    }
}
