package com.example.focus

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.abs
import kotlin.math.sqrt

enum class StepSensorMode(val label: String) {
    HARDWARE_DETECTOR("Hardware Step Detector (Anti-Cheat)"),
    HARDWARE_COUNTER("Hardware Step Counter (Anti-Cheat)"),
    MOTION_GAIT_FALLBACK("Motion Gait Tracker (Anti-Cheat)"),
}

data class StepTrackerUpdate(
    val totalSteps: Int,
    val mode: StepSensorMode,
    val pendingGaitSteps: Int = 0,
    val statusHint: String = "Start walking normally to begin counting.",
    val warningActive: Boolean = false,
)

/**
 * Multi-stage, anti-cheese physical step tracker:
 * 1) Prefers Android's hardware TYPE_STEP_DETECTOR (instant, DSP gait-tuned, ignores wrist twists).
 * 2) Falls back to TYPE_STEP_COUNTER baseline delta if detector isn't exposed.
 * 3) If ACTIVITY_RECOGNITION isn't granted or hardware sensors are missing, runs a gravity-projected
 *    vertical-axis stride detector with:
 *      - low-pass gravity separation (removes static orientation)
 *      - dot-product projection onto Earth's gravity vector (ignores horizontal wrist twists!)
 *      - positive peak -> negative valley full-stride requirement
 *      - cadence window (320ms..1150ms) and violent-shake rejection (> 11.5 m/s^2)
 *      - 6-step rhythmic gait confirmation buffer (single twists/shakes are discarded)
 */
class StepChallengeTracker(
    context: Context,
    private val onUpdate: (StepTrackerUpdate) -> Unit,
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val stepDetectorSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
    private val stepCounterSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
    private val accelSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private var activeMode: StepSensorMode = StepSensorMode.MOTION_GAIT_FALLBACK
    private var baselineCounterSteps: Float? = null
    private var totalSteps: Int = 0

    // Accelerometer gravity-projected gait detector state
    private var gravityInit = false
    private val gravity = FloatArray(3)
    private var filteredVertical = 0f
    private var peakState = 0 // 0 = seeking peak, 1 = saw heel-strike peak, seeking valley
    private var lastPeakValue = 0f
    private var lastValleyValue = 0f
    private var lastStepTimestampMs = 0L
    private var lastWarningMs = 0L

    // Anti-cheese rhythmic buffer: require 6 consistent steps before committing
    private var pendingGaitSteps = 0
    private var gaitLocked = false
    private var recentIntervalAvgMs = 0f

    val hasHardwareStepSensor: Boolean get() = stepDetectorSensor != null || stepCounterSensor != null

    fun start(useHardwareFirst: Boolean = true) {
        stop()
        baselineCounterSteps = null
        totalSteps = 0
        gravityInit = false
        filteredVertical = 0f
        peakState = 0
        lastPeakValue = 0f
        lastValleyValue = 0f
        lastStepTimestampMs = 0L
        pendingGaitSteps = 0
        gaitLocked = false
        recentIntervalAvgMs = 0f

        var registered = false
        if (useHardwareFirst && stepDetectorSensor != null) {
            registered = sensorManager.registerListener(
                this,
                stepDetectorSensor,
                SensorManager.SENSOR_DELAY_FASTEST,
                0, // zero batching latency
            )
            if (registered) {
                activeMode = StepSensorMode.HARDWARE_DETECTOR
            }
        }

        if (!registered && useHardwareFirst && stepCounterSensor != null) {
            registered = sensorManager.registerListener(
                this,
                stepCounterSensor,
                SensorManager.SENSOR_DELAY_FASTEST,
                0,
            )
            if (registered) {
                activeMode = StepSensorMode.HARDWARE_COUNTER
            }
        }

        if (!registered && accelSensor != null) {
            sensorManager.registerListener(
                this,
                accelSensor,
                SensorManager.SENSOR_DELAY_GAME,
                0,
            )
            activeMode = StepSensorMode.MOTION_GAIT_FALLBACK
        }

        onUpdate(
            StepTrackerUpdate(
                totalSteps = 0,
                mode = activeMode,
                statusHint = when (activeMode) {
                    StepSensorMode.HARDWARE_DETECTOR, StepSensorMode.HARDWARE_COUNTER ->
                        "Walk steadily — hardware gait sensor rejects twists & shakes."
                    StepSensorMode.MOTION_GAIT_FALLBACK ->
                        "Walk 6 steady steps to lock your gait (twists & shakes ignored)."
                },
            )
        )
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_STEP_DETECTOR -> {
                val count = event.values.firstOrNull()?.toInt()?.coerceAtLeast(1) ?: 1
                totalSteps += count
                onUpdate(
                    StepTrackerUpdate(
                        totalSteps = totalSteps,
                        mode = activeMode,
                        statusHint = "Step verified by hardware gait sensor.",
                    )
                )
            }

            Sensor.TYPE_STEP_COUNTER -> {
                val rawTotal = event.values.firstOrNull() ?: return
                val base = baselineCounterSteps
                if (base == null) {
                    baselineCounterSteps = rawTotal
                    totalSteps = 0
                } else {
                    val delta = (rawTotal - base).toInt().coerceAtLeast(0)
                    if (delta != totalSteps) {
                        totalSteps = delta
                        onUpdate(
                            StepTrackerUpdate(
                                totalSteps = totalSteps,
                                mode = activeMode,
                                statusHint = "Steps verified by hardware step counter.",
                            )
                        )
                    }
                }
            }

            Sensor.TYPE_ACCELEROMETER -> handleAccelerometerGait(event)
        }
    }

    private fun handleAccelerometerGait(event: SensorEvent) {
        val ax = event.values[0]
        val ay = event.values[1]
        val az = event.values[2]
        val now = System.currentTimeMillis()

        // 1) Low-pass filter to estimate Earth's gravity vector
        val alphaG = 0.88f
        if (!gravityInit) {
            gravity[0] = ax
            gravity[1] = ay
            gravity[2] = az
            gravityInit = true
            return
        }
        gravity[0] = alphaG * gravity[0] + (1f - alphaG) * ax
        gravity[1] = alphaG * gravity[1] + (1f - alphaG) * ay
        gravity[2] = alphaG * gravity[2] + (1f - alphaG) * az

        val gMag = sqrt(gravity[0] * gravity[0] + gravity[1] * gravity[1] + gravity[2] * gravity[2])
        if (gMag < 6.0f) return

        // 2) Linear acceleration = raw - gravity
        val lx = ax - gravity[0]
        val ly = ay - gravity[1]
        val lz = az - gravity[2]

        // 3) Project onto the gravity axis ONLY (eliminates horizontal wrist twists!)
        val verticalLinear = (lx * gravity[0] + ly * gravity[1] + lz * gravity[2]) / gMag

        // Compute horizontal magnitude ratio — pure twists/shakes have massive lateral jerk vs vertical stride
        val totalLinearMag = sqrt(lx * lx + ly * ly + lz * lz)

        // Smooth out high-frequency wrist flicks
        filteredVertical = filteredVertical * 0.65f + verticalLinear * 0.35f

        // 4) Reject violent unnatural shaking (> 11.5 m/s^2 vertical or huge lateral spin)
        if (abs(verticalLinear) > 11.5f || (totalLinearMag > 13.5f && abs(verticalLinear) < 3.5f)) {
            pendingGaitSteps = 0
            gaitLocked = false
            peakState = 0
            if (now - lastWarningMs > 1200L) {
                lastWarningMs = now
                onUpdate(
                    StepTrackerUpdate(
                        totalSteps = totalSteps,
                        mode = activeMode,
                        pendingGaitSteps = 0,
                        statusHint = "Too erratic — hold phone normally and walk, don't shake or twist.",
                        warningActive = true,
                    )
                )
            }
            return
        }

        // Expire stale pending gait if user stopped walking
        if (lastStepTimestampMs > 0L && (now - lastStepTimestampMs) > 1600L) {
            if (pendingGaitSteps > 0 || gaitLocked) {
                pendingGaitSteps = 0
                gaitLocked = false
                recentIntervalAvgMs = 0f
            }
        }

        // 5) Full stride state machine: heel-strike peak (>= 1.15) -> valley (<= -0.85)
        when (peakState) {
            0 -> {
                if (filteredVertical >= 1.15f) {
                    peakState = 1
                    lastPeakValue = filteredVertical
                }
            }
            1 -> {
                if (filteredVertical > lastPeakValue) {
                    lastPeakValue = filteredVertical
                } else if (filteredVertical <= -0.85f) {
                    lastValleyValue = filteredVertical
                    peakState = 0
                    val peakToPeak = lastPeakValue - lastValleyValue
                    // Must represent a genuine walking vertical oscillation (2.1..14 m/s^2)
                    if (peakToPeak in 2.1f..14.0f) {
                        registerCandidateStride(now)
                    }
                }
            }
        }
    }

    private fun registerCandidateStride(nowMs: Long) {
        val prev = lastStepTimestampMs
        if (prev == 0L) {
            lastStepTimestampMs = nowMs
            pendingGaitSteps = 1
            onUpdate(
                StepTrackerUpdate(
                    totalSteps = totalSteps,
                    mode = activeMode,
                    pendingGaitSteps = pendingGaitSteps,
                    statusHint = "Detecting walking rhythm ($pendingGaitSteps/$GAIT_LOCK_THRESHOLD)...",
                )
            )
            return
        }

        val interval = nowMs - prev
        // Realistic human walking step interval: 320ms (fast jog/walk) to 1150ms (slow walk)
        if (interval < 320L) {
            // Too fast — likely shaking/tapping
            return
        }
        if (interval > 1150L) {
            // Pause between steps — restart rhythmic buffer
            lastStepTimestampMs = nowMs
            pendingGaitSteps = 1
            gaitLocked = false
            recentIntervalAvgMs = 0f
            onUpdate(
                StepTrackerUpdate(
                    totalSteps = totalSteps,
                    mode = activeMode,
                    pendingGaitSteps = 1,
                    statusHint = "Keep walking steadily (1/$GAIT_LOCK_THRESHOLD to lock gait)...",
                )
            )
            return
        }

        // Check cadence consistency so random uneven arm waves don't accumulate
        if (recentIntervalAvgMs > 0f) {
            val deviation = abs(interval - recentIntervalAvgMs) / recentIntervalAvgMs
            if (deviation > 0.55f) {
                pendingGaitSteps = 1
                gaitLocked = false
                recentIntervalAvgMs = interval.toFloat()
                lastStepTimestampMs = nowMs
                onUpdate(
                    StepTrackerUpdate(
                        totalSteps = totalSteps,
                        mode = activeMode,
                        pendingGaitSteps = 1,
                        statusHint = "Uneven rhythm detected — walk at a steady pace.",
                        warningActive = true,
                    )
                )
                return
            }
            recentIntervalAvgMs = recentIntervalAvgMs * 0.7f + interval * 0.3f
        } else {
            recentIntervalAvgMs = interval.toFloat()
        }

        lastStepTimestampMs = nowMs

        if (gaitLocked) {
            totalSteps++
            onUpdate(
                StepTrackerUpdate(
                    totalSteps = totalSteps,
                    mode = activeMode,
                    statusHint = "Walking gait verified — counting live.",
                )
            )
        } else {
            pendingGaitSteps++
            if (pendingGaitSteps >= GAIT_LOCK_THRESHOLD) {
                gaitLocked = true
                totalSteps += pendingGaitSteps
                pendingGaitSteps = 0
                onUpdate(
                    StepTrackerUpdate(
                        totalSteps = totalSteps,
                        mode = activeMode,
                        statusHint = "Walking gait locked! Counting every step.",
                    )
                )
            } else {
                onUpdate(
                    StepTrackerUpdate(
                        totalSteps = totalSteps,
                        mode = activeMode,
                        pendingGaitSteps = pendingGaitSteps,
                        statusHint = "Detecting walking rhythm ($pendingGaitSteps/$GAIT_LOCK_THRESHOLD)...",
                    )
                )
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    companion object {
        const val GAIT_LOCK_THRESHOLD = 6
    }
}
