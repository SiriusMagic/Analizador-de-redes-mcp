package com.zirakusa.redes

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.zirakusa.redes.data.StepDetector
import kotlin.math.abs

/**
 * The walk of an exploration, from the phone's own sensors and without any permission: steps from the accelerometer
 * ([StepDetector]) and the way the phone faces from the rotation sensor (the compass). Held upright to look through the
 * camera, the heading is the camera's; lying flat, the top of the phone's. Listens only while an exploration is open.
 */
class Motion(context: Context) : SensorEventListener {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val detector = StepDetector()
    private val matrix = FloatArray(9)
    private val upright = FloatArray(9)
    private val angles = FloatArray(3)
    private var onStep: () -> Unit = {}
    private var onHeading: (Float) -> Unit = {}

    /** Whether this phone can tell its way (no rotation sensor: the walk would be a straight line). */
    val canTurn get() = sensors?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null || sensors?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) != null

    fun start(onHeading: (Float) -> Unit, onStep: () -> Unit) {
        val s = sensors ?: return
        this.onHeading = onHeading; this.onStep = onStep
        s.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { s.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        (s.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) ?: s.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR))
            ?.let { s.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
    }

    fun stop() { sensors?.unregisterListener(this); onStep = {}; onHeading = {} }

    override fun onSensorChanged(e: SensorEvent) {
        when (e.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> if (detector.feed(e.values[0], e.values[1], e.values[2], e.timestamp / 1_000_000)) onStep()
            else -> {
                SensorManager.getRotationMatrixFromVector(matrix, e.values)
                SensorManager.getOrientation(matrix, angles)
                // More than 45° up from flat: the phone is held up, so the camera's direction is what matters.
                val m = if (abs(angles[1]) > Math.PI / 4) {
                    SensorManager.remapCoordinateSystem(matrix, SensorManager.AXIS_X, SensorManager.AXIS_Z, upright); upright
                } else matrix
                SensorManager.getOrientation(m, angles)
                onHeading(angles[0])
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
