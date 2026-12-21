package com.example.focus

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.sqrt

/**
 * Tracks real physical steps using Android's hardware Step Counter when available,
 * with a calibrated Accelerometer peak-detection fallback for devices without a step sensor.
 */
class StepChallengeTracker(
    context: Context,
    private val onStepDelta: (totalSteps: Int) -> Unit,
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val stepCounterSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
    private val accelSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private var usingHardwareStepCounter = false
    private var baselineSteps: Float? = null
    private var currentSteps: Int = 0

    // Accelerometer fallback state
    private var lastAccelMag = SensorManager.GRAVITY_EARTH
    private var smoothedAccel = 0f
    private var lastPeakTimeMs = 0L
    private var aboveThreshold = false

    val hasHardwareStepSensor: Boolean get() = stepCounterSensor != null

    fun start(useHardwareFirst: Boolean = true) {
        stop()
        baselineSteps = null
        currentSteps = 0
        aboveThreshold = false

        if (useHardwareFirst && stepCounterSensor != null) {
            usingHardwareStepCounter = sensorManager.registerListener(
                this,
                stepCounterSensor,
                SensorManager.SENSOR_DELAY_UI,
            )
        }

        if (!usingHardwareStepCounter && accelSensor != null) {
            sensorManager.registerListener(
                this,
                accelSensor,
                SensorManager.SENSOR_DELAY_GAME,
            )
        }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
        usingHardwareStepCounter = false
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_STEP_COUNTER -> {
                val total = event.values.firstOrNull() ?: return
                val base = baselineSteps
                if (base == null) {
                    baselineSteps = total
                    currentSteps = 0
                } else {
                    val delta = (total - base).toInt().coerceAtLeast(0)
                    if (delta != currentSteps) {
                        currentSteps = delta
                        onStepDelta(currentSteps)
                    }
                }
            }
            Sensor.TYPE_ACCELEROMETER -> {
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                val mag = sqrt(x * x + y * y + z * z)
                val delta = mag - lastAccelMag
                lastAccelMag = mag
                smoothedAccel = smoothedAccel * 0.85f + delta

                val now = System.currentTimeMillis()
                if (smoothedAccel > 2.35f && !aboveThreshold && (now - lastPeakTimeMs) > 320L) {
                    aboveThreshold = true
                    lastPeakTimeMs = now
                    currentSteps++
                    onStepDelta(currentSteps)
                } else if (smoothedAccel < 0.8f) {
                    aboveThreshold = false
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
