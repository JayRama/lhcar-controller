package app.rccar

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Display
import app.rccar.proto.TiltSteering

/**
 * Tilt-to-steer from the gravity sensor (or a smoothed accelerometer where there is none).
 * [onSteer] gets -100..100 on the main thread while started.
 */
class TiltInput(context: Context, private val display: () -> Display?, private val onSteer: (Float) -> Unit) : SensorEventListener {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val gravity = sensors?.getDefaultSensor(Sensor.TYPE_GRAVITY)
    private val accel = sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val g = FloatArray(3)
    private var primed = false

    @Volatile var steer = 0f
        private set

    val available get() = gravity != null || accel != null

    fun start() {
        val s = gravity ?: accel ?: return
        primed = false
        sensors?.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME)
    }

    fun stop() {
        sensors?.unregisterListener(this)
        steer = 0f
        onSteer(0f)
    }

    override fun onSensorChanged(e: SensorEvent) {
        if (e.sensor.type == Sensor.TYPE_ACCELEROMETER && primed) {
            for (i in 0..2) g[i] += 0.2f * (e.values[i] - g[i]) // low-pass: keep gravity, drop bumps
        } else {
            for (i in 0..2) g[i] = e.values[i]
            primed = true
        }
        steer = TiltSteering.steer(g[0], g[1], g[2], display()?.rotation ?: 1)
        onSteer(steer)
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {}
}
