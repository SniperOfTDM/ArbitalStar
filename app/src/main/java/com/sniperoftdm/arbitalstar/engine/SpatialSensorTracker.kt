// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.engine

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.hypot

data class DeviceOrientationDelta(
    val yawDeltaDeg: Float = 0f,
    val pitchDeltaDeg: Float = 0f
)

data class SensorTelemetry(
    val lastSensorAgeMs: Float = 0f,
    val sensorUpdateRateHz: Float = 0f,
    val quaternionDeadbandHits: Long = 0L,
    val totalEvents: Long = 0L
)

/**
 * Gimbal-lock-free 3D gyroscope / rotation-vector tracker powering Spatial Anchor.
 * Computes relative Yaw and Pitch from TYPE_GAME_ROTATION_VECTOR via 3x3 rotation matrix
 * multiplication against the anchor reference frame (zero Euler subtraction).
 */
class SpatialSensorTracker(context: Context) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val rotationSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val magnetometerRotationSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

    @Volatile
    private var magnetometerDriftCorrectionEnabled = false
    private val magQuaternionBuf = FloatArray(4)

    @Volatile
    private var onMagQuaternionListener: ((qx: Float, qy: Float, qz: Float, qw: Float, timestampNs: Long) -> Unit)? = null

    fun setOnMagnetometerQuaternionListener(
        listener: ((qx: Float, qy: Float, qz: Float, qw: Float, timestampNs: Long) -> Unit)?
    ) {
        onMagQuaternionListener = listener
    }

    fun setMagnetometerDriftCorrectionEnabled(enabled: Boolean) {
        if (magnetometerDriftCorrectionEnabled == enabled) return
        magnetometerDriftCorrectionEnabled = enabled
        val manager = sensorManager ?: return
        val magSensor = magnetometerRotationSensor ?: return
        if (isListening && magSensor != rotationSensor) {
            if (enabled) {
                runCatching { manager.registerListener(this, magSensor, 50_000) } // 20 Hz slow drift ref
            } else {
                runCatching { manager.unregisterListener(this, magSensor) }
            }
        }
    }

    val isAvailable: Boolean
        get() = rotationSensor != null

    private val _orientationDelta = MutableStateFlow(DeviceOrientationDelta())
    val orientationDelta: StateFlow<DeviceOrientationDelta> = _orientationDelta.asStateFlow()

    // Pre-allocated 3x3 row-major matrices & quaternion buffer (zero per-event allocations)
    private val currentMatrix = FloatArray(9)
    private val anchorMatrix = FloatArray(9)
    private val relMatrix = FloatArray(9)
    private val quaternionBuf = FloatArray(4)

    @Volatile
    private var onQuaternionListener: ((qx: Float, qy: Float, qz: Float, qw: Float, timestampNs: Long) -> Unit)? = null

    fun setOnQuaternionListener(
        listener: ((qx: Float, qy: Float, qz: Float, qw: Float, timestampNs: Long) -> Unit)?
    ) {
        onQuaternionListener = listener
    }

    // Anchor's orthonormal world-horizontal basis (fwd, right, up=(0,0,1))
    private var anchorFwdX = 0f
    private var anchorFwdY = 1f
    private var anchorRightX = 1f
    private var anchorRightY = 0f

    @Volatile
    private var isListening = false
    private var hasReference = false
    private var hasCurrentSample = false
    private var prevRawYawDeg = 0f
    private var prevRawPitchDeg = 0f
    private var hasPrevRaw = false
    private var yawDriftOffsetDeg = 0f
    private var lastEmittedYawDeg = 0f
    private var lastEmittedPitchDeg = 0f

    // Q0.4: Pre-allocated sensor telemetry state (zero per-event allocations)
    private val eventTimestampsNs = LongArray(100)
    private var eventTimestampCursor = 0
    private var eventTimestampCount = 0
    @Volatile
    private var lastSensorTimestampNs = 0L
    @Volatile
    private var cachedUpdateRateHz = 0f
    @Volatile
    private var deadbandHits = 0L
    @Volatile
    private var totalSensorEvents = 0L

    fun getSensorTelemetry(): SensorTelemetry {
        val lastTs = lastSensorTimestampNs
        val ageMs = if (lastTs > 0L) {
            ((SystemClock.elapsedRealtimeNanos() - lastTs).coerceAtLeast(0L)) / 1_000_000f
        } else {
            0f
        }
        return SensorTelemetry(
            lastSensorAgeMs = ageMs,
            sensorUpdateRateHz = cachedUpdateRateHz,
            quaternionDeadbandHits = deadbandHits,
            totalEvents = totalSensorEvents
        )
    }

    fun start(): Boolean {
        val manager = sensorManager ?: return false
        val sensor = rotationSensor ?: return false
        if (isListening) return true
        hasReference = false
        hasCurrentSample = false
        hasPrevRaw = false
        yawDriftOffsetDeg = 0f
        lastEmittedYawDeg = 0f
        lastEmittedPitchDeg = 0f
        eventTimestampCursor = 0
        eventTimestampCount = 0
        lastSensorTimestampNs = 0L
        cachedUpdateRateHz = 0f
        deadbandHits = 0L
        totalSensorEvents = 0L
        _orientationDelta.value = DeviceOrientationDelta()
        isListening = runCatching {
            // Q4.1: Upgrade 50 Hz SENSOR_DELAY_GAME -> 200 Hz (5000 us) with SENSOR_DELAY_FASTEST fallback
            val requestedPeriodUs = maxOf(5_000, sensor.minDelay.coerceAtLeast(0))
            val ok = manager.registerListener(this, sensor, requestedPeriodUs) ||
                manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_FASTEST)
            if (ok && magnetometerDriftCorrectionEnabled && magnetometerRotationSensor != null && magnetometerRotationSensor != sensor) {
                runCatching { manager.registerListener(this, magnetometerRotationSensor, 50_000) }
            }
            ok
        }.getOrDefault(false)
        return isListening
    }

    fun stop() {
        if (!isListening) return
        runCatching { sensorManager?.unregisterListener(this) }
        isListening = false
        hasReference = false
        hasCurrentSample = false
        hasPrevRaw = false
        yawDriftOffsetDeg = 0f
    }

    fun recenter() {
        if (hasCurrentSample) {
            captureAnchorFromCurrent()
        } else {
            hasReference = false
        }
        hasPrevRaw = false
        yawDriftOffsetDeg = 0f
        lastEmittedYawDeg = 0f
        lastEmittedPitchDeg = 0f
        _orientationDelta.value = DeviceOrientationDelta(0f, 0f)
    }

    override fun onSensorChanged(event: SensorEvent) {
        val vals = event.values
        if (vals.size < 3 || vals.any { !it.isFinite() }) return

        // Q7 Stage 3.1: Parallel TYPE_ROTATION_VECTOR magnetometer stream (slow yaw drift correction only)
        if (event.sensor.type == Sensor.TYPE_ROTATION_VECTOR && rotationSensor?.type == Sensor.TYPE_GAME_ROTATION_VECTOR) {
            if (magnetometerDriftCorrectionEnabled) {
                SensorManager.getQuaternionFromVector(magQuaternionBuf, vals)
                val qw = magQuaternionBuf[0]
                val qx = magQuaternionBuf[1]
                val qy = magQuaternionBuf[2]
                val qz = magQuaternionBuf[3]
                if (qw.isFinite() && qx.isFinite() && qy.isFinite() && qz.isFinite()) {
                    onMagQuaternionListener?.invoke(qx, qy, qz, qw, event.timestamp)
                }
            }
            return
        }

        // Q0.4: Record rolling sensor update rate & timestamp age (zero allocation)
        val tsNs = event.timestamp
        if (tsNs > 0L) {
            lastSensorTimestampNs = tsNs
            eventTimestampsNs[eventTimestampCursor] = tsNs
            eventTimestampCursor = (eventTimestampCursor + 1) % eventTimestampsNs.size
            if (eventTimestampCount < eventTimestampsNs.size) {
                eventTimestampCount++
            }
            if (eventTimestampCount >= 2) {
                val oldestIdx = if (eventTimestampCount < eventTimestampsNs.size) 0 else eventTimestampCursor
                val oldestTs = eventTimestampsNs[oldestIdx]
                val spanNs = tsNs - oldestTs
                if (spanNs > 0L) {
                    cachedUpdateRateHz = ((eventTimestampCount - 1) * 1_000_000_000.0 / spanNs).toFloat()
                }
            }
        }
        totalSensorEvents++

        // Q4.1: Forward every raw unit quaternion + monotonic event.timestamp directly to native C++ HeadTracker
        SensorManager.getQuaternionFromVector(quaternionBuf, vals)
        val qw = quaternionBuf[0]
        val qx = quaternionBuf[1]
        val qy = quaternionBuf[2]
        val qz = quaternionBuf[3]
        if (qw.isFinite() && qx.isFinite() && qy.isFinite() && qz.isFinite()) {
            onQuaternionListener?.invoke(qx, qy, qz, qw, tsNs)
        }

        // Uses physical device -> world ENU rotation matrix directly (never display-remapped),
        // so screen rotations and split-screen resizes keep the soundstage locked to the room.
        SensorManager.getRotationMatrixFromVector(currentMatrix, vals)
        hasCurrentSample = true

        if (!hasReference) {
            captureAnchorFromCurrent()
            hasPrevRaw = false
            yawDriftOffsetDeg = 0f
            lastEmittedYawDeg = 0f
            lastEmittedPitchDeg = 0f
            _orientationDelta.value = DeviceOrientationDelta(0f, 0f)
            return
        }

        // World-space relative rotation: R_rel = R_current * R_anchor^T
        multiplyWithTranspose(currentMatrix, anchorMatrix, relMatrix)

        // Rotate anchor horizontal forward vector (anchorFwdX, anchorFwdY, 0) by R_rel
        val fx = relMatrix[0] * anchorFwdX + relMatrix[1] * anchorFwdY
        val fy = relMatrix[3] * anchorFwdX + relMatrix[4] * anchorFwdY
        val fz = relMatrix[6] * anchorFwdX + relMatrix[7] * anchorFwdY

        // Project onto anchor basis (right, fwd, world-up) for gimbal-lock-free Yaw & Pitch
        val localRight = fx * anchorRightX + fy * anchorRightY
        val localFwd = fx * anchorFwdX + fy * anchorFwdY
        val localUp = fz.coerceIn(-1f, 1f)

        val rawYaw = atan2(localRight, localFwd) * RAD_TO_DEG
        val rawPitch = (asin(localUp) * RAD_TO_DEG).coerceIn(-85f, 85f)
        if (!rawYaw.isFinite() || !rawPitch.isFinite()) return

        // Suppress slow MEMS gyro yaw drift when the phone lies flat/stationary on a table
        if (hasPrevRaw) {
            var stepYaw = rawYaw - prevRawYawDeg
            if (stepYaw > 180f) stepYaw -= 360f
            if (stepYaw < -180f) stepYaw += 360f
            val stepPitch = rawPitch - prevRawPitchDeg
            val isRestingFlat = kotlin.math.abs(currentMatrix[8]) > 0.92f
            val driftThresh = if (isRestingFlat) 0.08f else 0.045f
            if (kotlin.math.abs(stepYaw) < driftThresh && kotlin.math.abs(stepPitch) < driftThresh) {
                yawDriftOffsetDeg += stepYaw
                prevRawYawDeg = rawYaw
                prevRawPitchDeg = rawPitch
                return
            }
        }
        prevRawYawDeg = rawYaw
        prevRawPitchDeg = rawPitch
        hasPrevRaw = true

        var correctedYaw = (rawYaw - yawDriftOffsetDeg) % 360f
        if (correctedYaw > 180f) correctedYaw -= 360f
        if (correctedYaw < -180f) correctedYaw += 360f

        // Q4.1: Reduced micro-deadband (0.02 deg, down from 0.15 deg); native alpha-beta filter handles smoothing
        var diffYaw = correctedYaw - lastEmittedYawDeg
        if (diffYaw > 180f) diffYaw -= 360f
        if (diffYaw < -180f) diffYaw += 360f
        val diffPitch = rawPitch - lastEmittedPitchDeg
        if (kotlin.math.abs(diffYaw) < 0.02f && kotlin.math.abs(diffPitch) < 0.02f) {
            deadbandHits++
            return
        }

        lastEmittedYawDeg = correctedYaw
        lastEmittedPitchDeg = rawPitch
        _orientationDelta.value = DeviceOrientationDelta(
            yawDeltaDeg = correctedYaw,
            pitchDeltaDeg = rawPitch
        )
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun captureAnchorFromCurrent() {
        System.arraycopy(currentMatrix, 0, anchorMatrix, 0, 9)

        // World-space projection of device -Z (rear camera forward); fallback to +Y if phone is held flat
        var wx = -anchorMatrix[2]
        var wy = -anchorMatrix[5]
        var horizLen = hypot(wx, wy)
        if (horizLen < 0.25f) {
            wx = anchorMatrix[1]
            wy = anchorMatrix[4]
            horizLen = hypot(wx, wy)
        }
        if (horizLen > 1e-4f) {
            anchorFwdX = wx / horizLen
            anchorFwdY = wy / horizLen
        } else {
            anchorFwdX = 0f
            anchorFwdY = 1f
        }
        // Right = fwd x (0, 0, 1) = (fwdY, -fwdX, 0)
        anchorRightX = anchorFwdY
        anchorRightY = -anchorFwdX
        hasReference = true
    }

    // out = a * b^T (both 3x3 row-major)
    private fun multiplyWithTranspose(a: FloatArray, b: FloatArray, out: FloatArray) {
        for (row in 0 until 3) {
            val r = row * 3
            val a0 = a[r]
            val a1 = a[r + 1]
            val a2 = a[r + 2]
            for (col in 0 until 3) {
                val c = col * 3
                out[r + col] = a0 * b[c] + a1 * b[c + 1] + a2 * b[c + 2]
            }
        }
    }

    companion object {
        private const val RAD_TO_DEG = (180.0 / PI).toFloat()
    }
}
