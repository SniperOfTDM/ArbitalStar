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

data class DeviceOrientationDelta(
    val yawDeltaDeg: Float = 0f,
    val pitchDeltaDeg: Float = 0f
)

/**
 * Zero-dependency gyroscope / rotation-vector tracker powering "Gyro Lock" (Spatial Anchor).
 * Measures relative yaw & pitch from the last [recenter] heading at ~50 Hz.
 */
class SpatialSensorTracker(context: Context) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val rotationSensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

    val isAvailable: Boolean
        get() = rotationSensor != null

    private val _orientationDelta = MutableStateFlow(DeviceOrientationDelta())
    val orientationDelta: StateFlow<DeviceOrientationDelta> = _orientationDelta.asStateFlow()

    private val rotationMatrix = FloatArray(9)
    private val orientationAngles = FloatArray(3)

    @Volatile
    private var isListening = false
    private var hasReference = false
    private var refYawDeg = 0f
    private var refPitchDeg = 0f
    private var lastRawYawDeg = 0f
    private var lastRawPitchDeg = 0f

    fun start(): Boolean {
        val sensor = rotationSensor ?: return false
        if (isListening) return true
        hasReference = false
        _orientationDelta.value = DeviceOrientationDelta()
        isListening = sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
        return isListening
    }

    fun stop() {
        if (!isListening) return
        sensorManager.unregisterListener(this)
        isListening = false
        hasReference = false
    }

    fun recenter() {
        refYawDeg = lastRawYawDeg
        refPitchDeg = lastRawPitchDeg
        hasReference = true
        _orientationDelta.value = DeviceOrientationDelta(0f, 0f)
    }

    override fun onSensorChanged(event: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
        SensorManager.getOrientation(rotationMatrix, orientationAngles)

        // orientationAngles[0] = azimuth/yaw in radians, [1] = pitch in radians
        val rawYawDeg = orientationAngles[0] * RAD_TO_DEG
        val rawPitchDeg = (-orientationAngles[1]) * RAD_TO_DEG

        lastRawYawDeg = rawYawDeg
        lastRawPitchDeg = rawPitchDeg

        if (!hasReference) {
            refYawDeg = rawYawDeg
            refPitchDeg = rawPitchDeg
            hasReference = true
        }

        val yawDelta = wrapSigned180(rawYawDeg - refYawDeg)
        val pitchDelta = (rawPitchDeg - refPitchDeg).coerceIn(-60f, 60f)

        _orientationDelta.value = DeviceOrientationDelta(
            yawDeltaDeg = yawDelta,
            pitchDeltaDeg = pitchDelta
        )
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun wrapSigned180(deg: Float): Float {
        var d = (deg + 180f) % 360f
        if (d < 0f) d += 360f
        return d - 180f
    }

    companion object {
        private const val RAD_TO_DEG = (180.0 / PI).toFloat()
    }
}
