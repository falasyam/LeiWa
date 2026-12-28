package com.falasyam.leiwa.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

class HorizonLevelSensor(
    context: Context,
    private val onAngleChanged: (rollDegrees: Float, pitchDegrees: Float, isLevel: Boolean) -> Unit
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accelerometer: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    fun start() {
        accelerometer?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        event ?: return
        val ax = event.values[0]
        val ay = event.values[1]
        val az = event.values[2]

        val roll = Math.toDegrees(atan2(ax.toDouble(), ay.toDouble())).toFloat()
        val pitch = Math.toDegrees(atan2(az.toDouble(), sqrt((ax * ax + ay * ay).toDouble()))).toFloat()
        val isLevel = abs(roll) < 1.5f && abs(pitch) < 2.0f
        onAngleChanged(roll, pitch, isLevel)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
