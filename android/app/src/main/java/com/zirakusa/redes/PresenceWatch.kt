package com.zirakusa.redes

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import com.zirakusa.redes.data.PresenceSensor
import com.zirakusa.redes.data.Rssi
import com.zirakusa.redes.data.Stillness

/**
 * «Descubrir › Movimiento (beta)»: reads the connected Wi‑Fi's signal every [STEP_MS] into the shared [PresenceSensor]
 * and, with the accelerometer, notices when the phone itself is moved. Runs only between «Empezar» and «Detener» (or
 * leaving the tab or the app). No permission, nothing kept, nothing sent.
 */
class PresenceWatch(context: Context, private val phone: Phone, private val sensor: PresenceSensor) : SensorEventListener {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val stillness = Stillness()
    private var onReading: () -> Unit = {}
    private var running = false

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            val now = System.currentTimeMillis()
            val dbm = phone.rssi()
            if (dbm == null) sensor.noWifi(now) else sensor.feed(Rssi(now, dbm))
            onReading()
            main.postDelayed(this, STEP_MS)
        }
    }

    fun start(onReading: () -> Unit) {
        if (running) return
        running = true; this.onReading = onReading
        sensor.reset()
        sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        main.post(tick)
    }

    fun stop() {
        if (!running) return
        running = false; onReading = {}
        main.removeCallbacks(tick)
        sensors?.unregisterListener(this)
    }

    override fun onSensorChanged(e: SensorEvent) {
        if (running && stillness.moved(e.values[0], e.values[1], e.values[2])) { sensor.phoneMoved(System.currentTimeMillis()); onReading() }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    companion object { const val STEP_MS = 500L }
}
