package com.nordic.measure.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.nordic.measure.domain.LevelState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * High-frequency sensor-fusion spirit level & clinometer using TYPE_ROTATION_VECTOR
 * with low-pass smoothing, hysteresis mode switching, and tare/zero calibration.
 */
class LevelSensorManager(context: Context) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val rotationSensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)

    private val _state = MutableStateFlow(LevelState())
    val state: StateFlow<LevelState> = _state.asStateFlow()

    private val rotationMatrix = FloatArray(9)
    private val orientationAngles = FloatArray(3)
    private var smoothedPitch = 0f
    private var smoothedRoll = 0f
    private var hasInitialSample = false

    fun start() {
        rotationSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    fun calibrateZero() {
        _state.update { current ->
            current.copy(
                tarePitchDeg = current.rawPitchDeg,
                tareRollDeg = current.rawRollDeg
            )
        }
    }

    /** Restores a saved calibration (see [calibrateZero]). */
    fun setTare(pitchDeg: Float, rollDeg: Float) {
        _state.update { it.copy(tarePitchDeg = pitchDeg, tareRollDeg = rollDeg) }
    }

    fun resetCalibration() {
        _state.update { current ->
            current.copy(tarePitchDeg = 0f, tareRollDeg = 0f)
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_ROTATION_VECTOR &&
            event.sensor.type != Sensor.TYPE_GAME_ROTATION_VECTOR
        ) return

        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
        SensorManager.getOrientation(rotationMatrix, orientationAngles)

        val pitchDeg = Math.toDegrees(orientationAngles[1].toDouble()).toFloat()
        val rollDeg = Math.toDegrees(orientationAngles[2].toDouble()).toFloat()

        if (!hasInitialSample) {
            smoothedPitch = pitchDeg
            smoothedRoll = rollDeg
            hasInitialSample = true
        } else {
            val alpha = 0.16f
            smoothedPitch += alpha * (pitchDeg - smoothedPitch)
            smoothedRoll += alpha * (rollDeg - smoothedRoll)
        }

        _state.update { current ->
            val isFlat = LevelState.computeFlatModeWithHysteresis(
                wasFlat = current.isFlatMode,
                pitchDeg = smoothedPitch,
                rollDeg = smoothedRoll
            )
            current.copy(
                rawPitchDeg = smoothedPitch,
                rawRollDeg = smoothedRoll,
                isFlatMode = isFlat
            )
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
