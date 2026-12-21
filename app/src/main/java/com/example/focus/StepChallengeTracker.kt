package com.example.focus

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

enum class StepSensorMode(val label: String) {
    HARDWARE_DETECTOR("Hardware Step Detector"),
    HARDWARE_COUNTER("Hardware Step Counter"),
    BUTTERWORTH_ADAPTIVE("Adaptive Butterworth Pedometer"),
}

data class StepTrackerUpdate(
    val totalSteps: Int,
    val mode: StepSensorMode,
    val warmupSteps: Int = 0,
    val statusHint: String = "Start walking — your footsteps will pulse below.",
    val warningActive: Boolean = false,
    val waveformSamples: List<Float> = emptyList(),
    val sampleRateHz: Int = 0,
)

/**
 * 2nd-order Butterworth Low-Pass Filter with dynamic coefficient recomputation
 * so it matches any phone's actual hardware delivery frequency (20Hz..200Hz).
 */
private class AdaptiveButterworthLPF(private val cutoffHz: Double) {
    private var lastSampleRate = 0.0
    private var b0 = 0.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var a1 = 0.0
    private var a2 = 0.0

    private var x1 = 0.0
    private var x2 = 0.0
    private var y1 = 0.0
    private var y2 = 0.0
    private var initialized = false

    private fun updateCoefficients(sampleRateHz: Double) {
        val safeFs = sampleRateHz.coerceIn(15.0, 250.0)
        val safeFc = cutoffHz.coerceAtMost(safeFs * 0.4)
        val wc = Math.tan(PI * safeFc / safeFs)
        val k1 = sqrt(2.0) * wc
        val k2 = wc * wc
        val norm = 1.0 / (1.0 + k1 + k2)
        b0 = k2 * norm
        b1 = 2.0 * b0
        b2 = b0
        a1 = 2.0 * (k2 - 1.0) * norm
        a2 = (1.0 - k1 + k2) * norm
        lastSampleRate = safeFs
    }

    fun filter(input: Double, sampleRateHz: Double): Double {
        if (!initialized) {
            initialized = true
            x1 = input
            x2 = input
            y1 = input
            y2 = input
            updateCoefficients(sampleRateHz)
            return input
        }
        if (lastSampleRate == 0.0 || kotlin.math.abs(sampleRateHz - lastSampleRate) / lastSampleRate > 0.25) {
            updateCoefficients(sampleRateHz)
        }
        val output = b0 * input + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
        x2 = x1
        x1 = input
        y2 = y1
        y1 = output
        return output
    }

    fun reset() {
        initialized = false
        lastSampleRate = 0.0
    }
}

/**
 * Production-grade Alarmy-style step counter using dual-sensor fusion:
 *
 *  1) Software Pedometer Pipeline (always running for live waveform + stall-safe accuracy):
 *     - Orientation-independent magnitude: M = sqrt(x^2 + y^2 + z^2) (works flat, tilted, or in pocket).
 *     - Real sample-rate measurement from event.timestamp nanoseconds (fixes OEM 20Hz..200Hz mismatch).
 *     - 2nd-order Butterworth Low-Pass Filter (fc = 3.2 Hz) removes high-frequency taps & jitter.
 *     - Adaptive DC baseline removal (slow exponential moving average) strips gravity cleanly.
 *     - Rolling 1.25-second dynamic peak/valley threshold with hysteresis + refractory period (270ms).
 *     - Gentle 3-step warmup confirmation (ignores single bumps/twists without punishing corner turns!).
 *
 *  2) Hardware Sensor Fusion (when ACTIVITY_RECOGNITION is granted):
 *     - Registers TYPE_STEP_DETECTOR (preferred) or TYPE_STEP_COUNTER.
 *     - If the hardware sensor reports steps, we trust hardware.
 *     - If the OEM hardware coprocessor stalls/reports 0 steps while the Butterworth pipeline detects
 *       >= 4 real rhythmic steps over 4+ seconds, we seamlessly promote Butterworth so walking ALWAYS counts!
 */
class StepChallengeTracker(
    context: Context,
    private val onUpdate: (StepTrackerUpdate) -> Unit,
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val stepDetectorSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
    private val stepCounterSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
    private val accelSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private var hardwareRegistered = false
    private var hardwareMode: StepSensorMode? = null
    private var hardwareDeliveredAnyEvent = false
    private var activeMode: StepSensorMode = StepSensorMode.BUTTERWORTH_ADAPTIVE
    private var startedAtMs = 0L

    private var baselineCounterSteps: Float? = null
    private var hardwareSteps = 0
    private var softwareSteps = 0
    private var displayedSteps = 0

    // Signal processing state (Butterworth + DC removal + Dynamic Threshold)
    private val butterworth = AdaptiveButterworthLPF(cutoffHz = 3.2)
    private var lastEventNs = 0L
    private var estimatedSampleRateHz = 50.0
    private var gravityBaseline = SensorManager.GRAVITY_EARTH.toDouble()
    private var baselineInitialized = false

    // Rolling sliding window (~1.25s) for dynamic min/max threshold
    private data class SamplePoint(val timeMs: Long, val value: Double)
    private val windowSamples = ArrayDeque<SamplePoint>(96)
    private val waveform = ArrayDeque<Float>(WAVEFORM_SIZE)
    private var lastWaveformEmitMs = 0L

    // Hysteresis & cadence state machine
    private var isAboveThreshold = false
    private var lastStepMs = 0L
    private var warmupCount = 0
    private var warmupLocked = false
    private var lastWarningMs = 0L

    val hasHardwareStepSensor: Boolean get() = stepDetectorSensor != null || stepCounterSensor != null

    fun start(useHardwareFirst: Boolean = true) {
        stop()
        startedAtMs = System.currentTimeMillis()
        hardwareRegistered = false
        hardwareMode = null
        hardwareDeliveredAnyEvent = false
        baselineCounterSteps = null
        hardwareSteps = 0
        softwareSteps = 0
        displayedSteps = 0

        butterworth.reset()
        lastEventNs = 0L
        estimatedSampleRateHz = 50.0
        gravityBaseline = SensorManager.GRAVITY_EARTH.toDouble()
        baselineInitialized = false
        windowSamples.clear()
        waveform.clear()
        isAboveThreshold = false
        lastStepMs = 0L
        warmupCount = 0
        warmupLocked = false

        // 1) Try hardware step sensor first when permitted
        if (useHardwareFirst && stepDetectorSensor != null) {
            hardwareRegistered = sensorManager.registerListener(
                this,
                stepDetectorSensor,
                SensorManager.SENSOR_DELAY_FASTEST,
                0,
            )
            if (hardwareRegistered) hardwareMode = StepSensorMode.HARDWARE_DETECTOR
        }
        if (!hardwareRegistered && useHardwareFirst && stepCounterSensor != null) {
            hardwareRegistered = sensorManager.registerListener(
                this,
                stepCounterSensor,
                SensorManager.SENSOR_DELAY_FASTEST,
                0,
            )
            if (hardwareRegistered) hardwareMode = StepSensorMode.HARDWARE_COUNTER
        }

        // 2) ALWAYS run the calibrated Butterworth accelerometer pipeline for live waveform & OEM stall protection
        if (accelSensor != null) {
            sensorManager.registerListener(
                this,
                accelSensor,
                SensorManager.SENSOR_DELAY_GAME,
                0,
            )
        }

        activeMode = hardwareMode ?: StepSensorMode.BUTTERWORTH_ADAPTIVE
        emitUpdate(
            hint = when (activeMode) {
                StepSensorMode.HARDWARE_DETECTOR, StepSensorMode.HARDWARE_COUNTER ->
                    "Hardware + Butterworth fusion ready. Walk normally!"
                StepSensorMode.BUTTERWORTH_ADAPTIVE ->
                    "Adaptive pedometer ready. Walk steadily to count!"
            },
            warning = false,
        )
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_STEP_DETECTOR -> {
                val count = event.values.firstOrNull()?.toInt()?.coerceAtLeast(1) ?: 1
                hardwareDeliveredAnyEvent = true
                hardwareSteps += count
                if (hardwareMode != null) {
                    activeMode = hardwareMode!!
                }
                displayedSteps = maxOf(displayedSteps, hardwareSteps)
                emitUpdate(hint = "Step counted (hardware sensor)", warning = false)
            }

            Sensor.TYPE_STEP_COUNTER -> {
                val rawTotal = event.values.firstOrNull() ?: return
                val base = baselineCounterSteps
                if (base == null) {
                    baselineCounterSteps = rawTotal
                    return
                }
                val delta = (rawTotal - base).toInt().coerceAtLeast(0)
                if (delta > 0) {
                    hardwareDeliveredAnyEvent = true
                    hardwareSteps = delta
                    if (hardwareMode != null) activeMode = hardwareMode!!
                    displayedSteps = maxOf(displayedSteps, hardwareSteps)
                    emitUpdate(hint = "Steps counted (hardware counter)", warning = false)
                }
            }

            Sensor.TYPE_ACCELEROMETER -> processAccelerometerSample(event)
        }
    }

    private fun processAccelerometerSample(event: SensorEvent) {
        val nowMs = System.currentTimeMillis()
        val tsNs = event.timestamp

        // Measure actual delivery sample rate dynamically (handles 20Hz..200Hz OEM differences)
        if (lastEventNs > 0L && tsNs > lastEventNs) {
            val dtSec = (tsNs - lastEventNs) / 1_000_000_000.0
            if (dtSec in 0.002..0.25) {
                val instRate = 1.0 / dtSec
                estimatedSampleRateHz = estimatedSampleRateHz * 0.85 + instRate * 0.15
            }
        }
        lastEventNs = tsNs

        // 1) Orientation-independent Euclidean magnitude (works tilted, flat, or in pocket)
        val x = event.values[0].toDouble()
        val y = event.values[1].toDouble()
        val z = event.values[2].toDouble()
        val rawMag = sqrt(x * x + y * y + z * z)

        // 2) 2nd-order Butterworth Low-Pass Filter (strips high-frequency taps/noise)
        val lpfMag = butterworth.filter(rawMag, estimatedSampleRateHz)

        // 3) Slow adaptive DC baseline removal (strips Earth's gravity & phone calibration bias)
        if (!baselineInitialized) {
            baselineInitialized = true
            gravityBaseline = lpfMag
            return
        }
        val dcAlpha = (0.35 / estimatedSampleRateHz.coerceAtLeast(15.0)).coerceIn(0.005, 0.04)
        gravityBaseline = gravityBaseline * (1.0 - dcAlpha) + lpfMag * dcAlpha
        val acSignal = lpfMag - gravityBaseline

        // Push to rolling 1.25-second dynamic threshold window
        windowSamples.addLast(SamplePoint(nowMs, acSignal))
        val cutoffTime = nowMs - DYNAMIC_WINDOW_MS
        while (windowSamples.isNotEmpty() && windowSamples.first().timeMs < cutoffTime) {
            windowSamples.removeFirst()
        }

        // Update normalized live waveform (~20 fps to avoid excessive recomposition)
        if (nowMs - lastWaveformEmitMs >= 65L) {
            val norm = ((acSignal / 4.5).toFloat()).coerceIn(-1f, 1f)
            if (waveform.size >= WAVEFORM_SIZE) waveform.removeFirst()
            waveform.addLast(norm)
            lastWaveformEmitMs = nowMs
            // Refresh live UI pulse smoothly
            emitUpdate(hint = currentHint(), warning = (nowMs - lastWarningMs) < 1200L)
        }

        // 4) Compute dynamic local peak & valley from rolling window
        if (windowSamples.size < 6) return
        var localMax = Double.NEGATIVE_INFINITY
        var localMin = Double.POSITIVE_INFINITY
        for (s in windowSamples) {
            if (s.value > localMax) localMax = s.value
            if (s.value < localMin) localMin = s.value
        }

        val dynamicRange = localMax - localMin
        // Require realistic walking swing (rejects desk stillness & gentle breathing)
        if (dynamicRange < MIN_DYNAMIC_RANGE) {
            isAboveThreshold = false
            return
        }

        // Reject extreme violent shaking spikes (impossible during normal walking)
        if (dynamicRange > MAX_WALKING_RANGE) {
            if (nowMs - lastWarningMs > 1200L) {
                lastWarningMs = nowMs
                emitUpdate(
                    hint = "Violent shake ignored — walk naturally instead.",
                    warning = true,
                )
            }
            return
        }

        val dynamicThreshold = (localMax + localMin) * 0.5
        val hysteresis = (dynamicRange * 0.14).coerceIn(0.22, 0.75)

        // Reset warmup only after a true stop (> 2.2 seconds idle)
        if (lastStepMs > 0L && (nowMs - lastStepMs) > IDLE_RESET_MS) {
            warmupCount = 0
            warmupLocked = false
        }

        // 5) Hysteresis rising-edge peak detection with human cadence bounds
        if (!isAboveThreshold && acSignal > dynamicThreshold + hysteresis && acSignal > MIN_PEAK_HEIGHT) {
            isAboveThreshold = true
            val sinceLast = if (lastStepMs == 0L) 1000L else (nowMs - lastStepMs)
            if (sinceLast >= MIN_STEP_INTERVAL_MS) {
                lastStepMs = nowMs
                onSoftwareStepCandidate(nowMs)
            }
        } else if (isAboveThreshold && acSignal < dynamicThreshold - hysteresis) {
            isAboveThreshold = false
        }
    }

    private fun onSoftwareStepCandidate(nowMs: Long) {
        if (warmupLocked) {
            softwareSteps++
        } else {
            warmupCount++
            if (warmupCount >= WARMUP_STEPS_REQUIRED) {
                warmupLocked = true
                softwareSteps += warmupCount
                warmupCount = 0
            }
        }

        // Promote software Butterworth pedometer automatically if:
        //  - hardware wasn't available/permitted, OR
        //  - OEM hardware sensor stayed completely silent for >= 4s while user is clearly walking!
        val hardwareStalled = hardwareRegistered && !hardwareDeliveredAnyEvent &&
            (nowMs - startedAtMs) >= 3500L && softwareSteps >= WARMUP_STEPS_REQUIRED

        if (!hardwareRegistered || hardwareStalled) {
            activeMode = StepSensorMode.BUTTERWORTH_ADAPTIVE
            displayedSteps = maxOf(displayedSteps, softwareSteps)
            emitUpdate(
                hint = if (hardwareStalled) {
                    "Walking detected! Switched to Adaptive Butterworth tracker."
                } else {
                    currentHint()
                },
                warning = false,
            )
        } else if (hardwareDeliveredAnyEvent && softwareSteps > hardwareSteps + 5) {
            // If hardware coprocessor severely undercounts during slow indoor walking, take the cleaner higher verified count
            activeMode = StepSensorMode.BUTTERWORTH_ADAPTIVE
            displayedSteps = maxOf(displayedSteps, softwareSteps)
            emitUpdate(hint = "Adaptive Butterworth keeping pace live.", warning = false)
        } else {
            emitUpdate(hint = currentHint(), warning = false)
        }
    }

    private fun currentHint(): String = when {
        displayedSteps > 0 -> "Counting footsteps live — keep walking!"
        warmupCount > 0 -> "Warming up walking rhythm ($warmupCount/$WARMUP_STEPS_REQUIRED)..."
        else -> "Walk normally — waveform pulses with each step."
    }

    private fun emitUpdate(hint: String, warning: Boolean) {
        onUpdate(
            StepTrackerUpdate(
                totalSteps = displayedSteps,
                mode = activeMode,
                warmupSteps = if (displayedSteps == 0) warmupCount else 0,
                statusHint = hint,
                warningActive = warning,
                waveformSamples = waveform.toList(),
                sampleRateHz = estimatedSampleRateHz.toInt(),
            )
        )
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    companion object {
        const val WARMUP_STEPS_REQUIRED = 3
        private const val DYNAMIC_WINDOW_MS = 1250L
        private const val MIN_STEP_INTERVAL_MS = 270L // max ~3.7 steps/sec (fast jog)
        private const val IDLE_RESET_MS = 2200L
        private const val MIN_DYNAMIC_RANGE = 1.15 // m/s^2 peak-to-valley minimum
        private const val MIN_PEAK_HEIGHT = 0.45   // m/s^2 above gravity baseline
        private const val MAX_WALKING_RANGE = 19.0 // m/s^2 violent shake ceiling
        private const val WAVEFORM_SIZE = 38
    }
}
