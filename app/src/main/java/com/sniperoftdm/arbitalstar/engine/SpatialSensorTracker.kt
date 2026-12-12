package com.sniperoftdm.arbitalstar.engine

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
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

    val isAvailable: Boolean
        get() = rotationSensor != null

    private val _orientationDelta = MutableStateFlow(DeviceOrientationDelta())
    val orientationDelta: StateFlow<DeviceOrientationDelta> = _orientationDelta.asStateFlow()

    // Pre-allocated 3x3 row-major matrices (zero per-event allocations)
    private val currentMatrix = FloatArray(9)
    private val anchorMatrix = FloatArray(9)
    private val relMatrix = FloatArray(9)

    // Anchor's orthonormal world-horizontal basis (fwd, right, up=(0,0,1))
    private var anchorFwdX = 0f
    private var anchorFwdY = 1f
    private var anchorRightX = 1f
    private var anchorRightY = 0f

    @Volatile
    private var isListening = false
    private var hasReference = false
    private var hasCurrentSample = false

    fun start(): Boolean {
        val manager = sensorManager ?: return false
        val sensor = rotationSensor ?: return false
        if (isListening) return true
        hasReference = false
        hasCurrentSample = false
        _orientationDelta.value = DeviceOrientationDelta()
        isListening = runCatching {
            manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
        }.getOrDefault(false)
        return isListening
    }

    fun stop() {
        if (!isListening) return
        runCatching { sensorManager?.unregisterListener(this) }
        isListening = false
        hasReference = false
        hasCurrentSample = false
    }

    fun recenter() {
        if (hasCurrentSample) {
            captureAnchorFromCurrent()
        } else {
            hasReference = false
        }
        _orientationDelta.value = DeviceOrientationDelta(0f, 0f)
    }

    override fun onSensorChanged(event: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(currentMatrix, event.values)
        hasCurrentSample = true

        if (!hasReference) {
            captureAnchorFromCurrent()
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

        val yawDelta = atan2(localRight, localFwd) * RAD_TO_DEG
        val pitchDelta = (asin(localUp) * RAD_TO_DEG).coerceIn(-85f, 85f)

        _orientationDelta.value = DeviceOrientationDelta(
            yawDeltaDeg = yawDelta,
            pitchDeltaDeg = pitchDelta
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
