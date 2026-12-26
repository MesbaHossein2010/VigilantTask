package com.example.util

import com.example.data.local.AlarmSettings
import com.example.data.local.DeliveryMode
import com.example.data.local.NaggingMode
import com.example.data.local.TaskEntity
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import kotlin.math.pow

/**
 * Pure, deterministic schedule math for windowed nagging tasks with a 3-stage
 * escalation curve: Simple -> Pinned -> Alarm.
 */
object NagCurveHelper {

    const val MIN_TOTAL_COUNT = 1
    const val MAX_TOTAL_COUNT = 30
    const val DEFAULT_TOTAL_COUNT = 8
    const val DEFAULT_SIMPLE_END = 5
    const val DEFAULT_PINNED_END = 7

    data class NagStep(
        val index: Int,
        val triggerAtMillis: Long,
        val deliveryMode: DeliveryMode,
        val shiftedForQuietHours: Boolean = false,
    )

    data class SplitBounds(
        val totalCount: Int,
        val simpleEnd: Int,
        val pinnedEnd: Int,
    ) {
        val simpleCount: Int get() = simpleEnd
        val pinnedCount: Int get() = pinnedEnd - simpleEnd
        val alarmCount: Int get() = totalCount - pinnedEnd
    }

    /** Clamps total count and split points so `0 <= simpleEnd <= pinnedEnd <= total`. */
    fun sanitizeSplit(
        totalCount: Int,
        simpleEnd: Int,
        pinnedEnd: Int,
    ): SplitBounds {
        val safeTotal = totalCount.coerceIn(MIN_TOTAL_COUNT, MAX_TOTAL_COUNT)
        val safeSimple = simpleEnd.coerceIn(0, safeTotal)
        val safePinned = pinnedEnd.coerceIn(safeSimple, safeTotal)
        return SplitBounds(
            totalCount = safeTotal,
            simpleEnd = safeSimple,
            pinnedEnd = safePinned,
        )
    }

    /** Scales existing split boundaries proportionally when the user changes total count. */
    fun rescaleSplit(
        oldTotal: Int,
        oldSimpleEnd: Int,
        oldPinnedEnd: Int,
        newTotal: Int,
    ): SplitBounds {
        val safeNew = newTotal.coerceIn(MIN_TOTAL_COUNT, MAX_TOTAL_COUNT)
        val safeOld = oldTotal.coerceAtLeast(1)
        val old = sanitizeSplit(safeOld, oldSimpleEnd, oldPinnedEnd)
        val simpleRatio = old.simpleEnd.toDouble() / safeOld.toDouble()
        val pinnedRatio = old.pinnedEnd.toDouble() / safeOld.toDouble()
        val scaledSimple = kotlin.math.round(simpleRatio * safeNew).toInt().coerceIn(0, safeNew)
        val scaledPinned = kotlin.math.round(pinnedRatio * safeNew).toInt().coerceIn(scaledSimple, safeNew)
        return SplitBounds(safeNew, scaledSimple, scaledPinned)
    }

    /** Delivery mode for the 0-based nag index within a window. */
    fun deliveryModeForIndex(
        index: Int,
        simpleEnd: Int,
        pinnedEnd: Int,
    ): DeliveryMode = when {
        index < simpleEnd -> DeliveryMode.STANDARD
        index < pinnedEnd -> DeliveryMode.PERSISTENT
        else -> DeliveryMode.FULL_SCREEN_ALARM
    }

    /** Parses custom per-reminder Super Manual Mode JSON sorted chronologically. */
    fun parseCustomSteps(json: String): List<NagStep> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            val raw = mutableListOf<Pair<Long, DeliveryMode>>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val ts = obj.optLong("t", 0L)
                if (ts <= 0L) continue
                val mode = DeliveryMode.fromName(obj.optString("m", DeliveryMode.STANDARD.name))
                raw.add(ts to mode)
            }
            raw.sortedBy { it.first }
                .take(MAX_TOTAL_COUNT)
                .mapIndexed { idx, (ts, mode) ->
                    NagStep(index = idx, triggerAtMillis = ts, deliveryMode = mode)
                }
        }.getOrDefault(emptyList())
    }

    /** Serializes custom per-reminder Super Manual Mode steps sorted chronologically. */
    fun serializeCustomSteps(steps: List<Pair<Long, DeliveryMode>>): String {
        val sorted = steps.filter { it.first > 0L }.sortedBy { it.first }.take(MAX_TOTAL_COUNT)
        if (sorted.isEmpty()) return ""
        val arr = JSONArray()
        sorted.forEach { (ts, mode) ->
            arr.put(
                JSONObject().apply {
                    put("t", ts)
                    put("m", mode.name)
                }
            )
        }
        return arr.toString()
    }

    /** Shifts every custom reminder timestamp by deltaMillis when a repeating window rolls over. */
    fun shiftCustomSchedule(json: String, deltaMillis: Long): String {
        val steps = parseCustomSteps(json)
        if (steps.isEmpty()) return ""
        return serializeCustomSteps(steps.map { (it.triggerAtMillis + deltaMillis) to it.deliveryMode })
    }

    fun hasCustomSchedule(task: TaskEntity): Boolean =
        task.customNagScheduleJson.isNotBlank() && parseCustomSteps(task.customNagScheduleJson).isNotEmpty()

    fun totalCountForTask(task: TaskEntity): Int {
        val custom = parseCustomSteps(task.customNagScheduleJson)
        return if (custom.isNotEmpty()) custom.size else task.nagTotalCount
    }

    fun deliveryModeForTask(task: TaskEntity, index: Int = task.nagNextIndex): DeliveryMode {
        val custom = parseCustomSteps(task.customNagScheduleJson)
        if (custom.isNotEmpty()) {
            return custom.getOrNull(index.coerceIn(0, custom.lastIndex))?.deliveryMode ?: custom.last().deliveryMode
        }
        val split = sanitizeSplit(task.nagTotalCount, task.nagSimpleEnd, task.nagPinnedEnd)
        return deliveryModeForIndex(index, split.simpleEnd, split.pinnedEnd)
    }

    /** Geometric shrinking factor per gap (lower = steeper tightening toward deadline). */
    fun shrinkRatio(mode: NaggingMode): Double = when (mode) {
        NaggingMode.ACCELERATING -> 0.82
        NaggingMode.GENTLE -> 0.91
        NaggingMode.STEADY -> 1.0
    }

    /**
     * Generates all scheduled notification steps inside `[startMillis, expirationMillis]`.
     *
     * Every gap is strictly tighter than the previous one when `mode` is ACCELERATING or GENTLE.
     * The final notification sits just before `expirationMillis` so it fires cleanly before the
     * expiration handler marks the window missed or rolls it over.
     *
     * If quiet hours are enabled, Simple & Pinned steps inside quiet hours are skipped cleanly
     * (never spamming a pile of delayed alerts at wake-up time); Alarm-stage steps still fire so
     * a user never sleeps through a deadline alarm they explicitly scheduled.
     */
    fun buildSchedule(
        startMillis: Long,
        expirationMillis: Long,
        totalCount: Int,
        simpleEnd: Int,
        pinnedEnd: Int,
        mode: NaggingMode = NaggingMode.ACCELERATING,
        quietHoursEnabled: Boolean = false,
        quietStartHour: Int = 23,
        quietEndHour: Int = 7,
    ): List<NagStep> {
        val split = sanitizeSplit(totalCount, simpleEnd, pinnedEnd)
        val rawDuration = (expirationMillis - startMillis).coerceAtLeast(10_000L)
        val endBuffer = (rawDuration / 20L).coerceIn(1_000L, 60_000L)
        val effectiveEnd = (expirationMillis - endBuffer).coerceAtLeast(startMillis + 1_000L)
        val spanMs = (effectiveEnd - startMillis).coerceAtLeast(1_000L)

        val ratio = shrinkRatio(mode)
        val n = split.totalCount
        val weights = DoubleArray(n) { i -> ratio.pow(i.toDouble()) }
        val weightSum = weights.sum().coerceAtLeast(1e-9)

        val rawSteps = ArrayList<NagStep>(n)
        var elapsed = 0.0
        var prevTs = startMillis
        for (i in 0 until n) {
            elapsed += (weights[i] / weightSum) * spanMs.toDouble()
            val candidate = if (i == n - 1) {
                effectiveEnd
            } else {
                (startMillis + elapsed.toLong()).coerceIn(prevTs + 1_000L, effectiveEnd)
            }
            val safeTs = candidate.coerceAtMost(effectiveEnd)
            prevTs = safeTs
            val delivery = deliveryModeForIndex(i, split.simpleEnd, split.pinnedEnd)
            rawSteps.add(NagStep(index = i, triggerAtMillis = safeTs, deliveryMode = delivery))
        }

        if (!quietHoursEnabled || quietStartHour == quietEndHour) {
            return rawSteps
        }

        // Apply quiet hours: suppress Simple & Pinned nags that fall in quiet hours.
        // Alarm-stage alerts are preserved so hard deadlines are never silently slept through.
        return rawSteps.filter { step ->
            if (step.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM) {
                true
            } else {
                !isInQuietHours(step.triggerAtMillis, quietStartHour, quietEndHour)
            }
        }
    }

    /** True if the local clock hour at `millis` falls within `[startHour, endHour)`. */
    fun isInQuietHours(millis: Long, startHour: Int, endHour: Int): Boolean {
        val s = startHour.coerceIn(0, 23)
        val e = endHour.coerceIn(0, 23)
        if (s == e) return false
        val hour = Calendar.getInstance().apply { timeInMillis = millis }.get(Calendar.HOUR_OF_DAY)
        return if (s < e) {
            hour in s until e
        } else {
            // Overnight wrap, e.g. 23 -> 7
            hour >= s || hour < e
        }
    }

    /**
     * Finds the next step to schedule for a task at `nowMillis`.
     * Returns null if all steps have already passed or fired.
     */
    fun nextStepForTask(
        task: TaskEntity,
        nowMillis: Long,
        settings: AlarmSettings,
    ): NagStep? {
        val exp = task.expirationTimeMillis
        val customSteps = parseCustomSteps(task.customNagScheduleJson)
        if (customSteps.isNotEmpty()) {
            if (exp != null && nowMillis >= exp) return null
            // Super Manual Mode: honor every exact user-picked timestamp & delivery mode verbatim (never drop for quiet hours)
            return customSteps.firstOrNull { step ->
                step.triggerAtMillis > nowMillis + 500L && (exp == null || step.triggerAtMillis < exp)
            }
        }
        if (exp == null) return null
        if (nowMillis >= exp) return null
        val start = (task.nagWindowStartMillis ?: task.createdAt).coerceAtMost(exp - 10_000L)
        val steps = buildSchedule(
            startMillis = start,
            expirationMillis = exp,
            totalCount = task.nagTotalCount,
            simpleEnd = task.nagSimpleEnd,
            pinnedEnd = task.nagPinnedEnd,
            mode = NaggingMode.fromName(task.naggingMode),
            quietHoursEnabled = settings.nagQuietHoursEnabled,
            quietStartHour = settings.nagQuietStartHour,
            quietEndHour = settings.nagQuietEndHour,
        )
        return steps.firstOrNull { step ->
            step.index >= task.nagNextIndex && step.triggerAtMillis > nowMillis + 500L && step.triggerAtMillis < exp
        }
    }

    /** Compact stage summary string, e.g. "5 Simple · 2 Pinned · 1 Alarm". */
    fun formatSplitSummary(totalCount: Int, simpleEnd: Int, pinnedEnd: Int): String {
        val split = sanitizeSplit(totalCount, simpleEnd, pinnedEnd)
        val parts = buildList {
            if (split.simpleCount > 0) add("${split.simpleCount} Simple")
            if (split.pinnedCount > 0) add("${split.pinnedCount} Pinned")
            if (split.alarmCount > 0) add("${split.alarmCount} Alarm")
        }
        return if (parts.isEmpty()) "No alerts" else parts.joinToString(" · ")
    }

    /** Short hour label like "11:00 PM" or "7:00 AM". */
    fun formatHourLabel(hour24: Int): String {
        val h = hour24.coerceIn(0, 23)
        return when {
            h == 0 -> "12:00 AM"
            h < 12 -> "$h:00 AM"
            h == 12 -> "12:00 PM"
            else -> "${h - 12}:00 PM"
        }
    }
}
