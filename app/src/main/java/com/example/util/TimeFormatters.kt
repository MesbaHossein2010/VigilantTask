package com.example.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object TimeFormatters {
    private val timeFormatLocal = ThreadLocal.withInitial { SimpleDateFormat("h:mm a", Locale.getDefault()) }
    private val time24FormatLocal = ThreadLocal.withInitial { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    private val dayMonthFormatLocal = ThreadLocal.withInitial { SimpleDateFormat("EEE, MMM d", Locale.getDefault()) }
    private val fullDateFormatLocal = ThreadLocal.withInitial { SimpleDateFormat("MMM d, yyyy", Locale.getDefault()) }

    private val scratchCalA = ThreadLocal.withInitial { Calendar.getInstance() }
    private val scratchCalB = ThreadLocal.withInitial { Calendar.getInstance() }

    fun formatClockTime(millis: Long): String = timeFormatLocal.get()!!.format(Date(millis))

    fun formatCompact24(millis: Long): String = time24FormatLocal.get()!!.format(Date(millis))

    fun formatDateLabel(millis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        val target = scratchCalA.get()!!.apply { timeInMillis = millis }
        val now = scratchCalB.get()!!.apply { timeInMillis = nowMillis }

        return when {
            isSameDay(target, now) -> "Today"
            isTomorrow(target, now) -> "Tomorrow"
            isYesterday(target, now) -> "Yesterday"
            target.get(Calendar.YEAR) == now.get(Calendar.YEAR) -> dayMonthFormatLocal.get()!!.format(Date(millis))
            else -> fullDateFormatLocal.get()!!.format(Date(millis))
        }
    }

    fun formatDueSummary(
        dueMillis: Long?,
        hasExactTime: Boolean,
        snoozedUntilMillis: Long? = null,
        nowMillis: Long = System.currentTimeMillis(),
    ): String {
        val target = snoozedUntilMillis ?: dueMillis ?: return "No due date"
        val dateLabel = formatDateLabel(target, nowMillis)
        val suffix = if (snoozedUntilMillis != null) " (snoozed)" else ""
        return if (hasExactTime || snoozedUntilMillis != null) {
            "$dateLabel · ${formatClockTime(target)}$suffix"
        } else {
            "$dateLabel · All day"
        }
    }

    fun formatMinutesChip(minutes: Int): String = when {
        minutes < 60 -> "${minutes}m before"
        minutes % 1440 == 0 -> {
            val d = minutes / 1440
            if (d == 1) "1d before" else "${d}d before"
        }
        minutes % 60 == 0 -> "${minutes / 60}h before"
        else -> "${minutes / 60}h ${minutes % 60}m before"
    }

    fun formatSnoozeChip(minutes: Int): String = when {
        minutes < 60 -> "+${minutes}m"
        minutes % 60 == 0 -> "+${minutes / 60}h"
        else -> "+${minutes / 60}h${minutes % 60}m"
    }

    fun formatCountdown(targetMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        val diff = targetMillis - nowMillis
        if (diff <= 0L) {
            val overdueMin = TimeUnit.MILLISECONDS.toMinutes(-diff)
            return when {
                overdueMin < 1 -> "Due now"
                overdueMin < 60 -> "${overdueMin}m overdue"
                overdueMin < 1440 -> "${overdueMin / 60}h ${overdueMin % 60}m overdue"
                else -> "${overdueMin / 1440}d overdue"
            }
        }
        val totalMin = TimeUnit.MILLISECONDS.toMinutes(diff)
        val totalSec = TimeUnit.MILLISECONDS.toSeconds(diff)
        return when {
            totalMin < 1 -> "in ${totalSec.coerceAtLeast(1)}s"
            totalMin < 60 -> "in ${totalMin}m"
            totalMin < 1440 -> "in ${totalMin / 60}h ${totalMin % 60}m"
            else -> "in ${totalMin / 1440}d ${(totalMin % 1440) / 60}h"
        }
    }

    fun formatDurationSeconds(seconds: Int): String = when {
        seconds == 0 -> "Until dismissed"
        seconds < 60 -> "${seconds}s"
        seconds % 60 == 0 -> "${seconds / 60} min"
        else -> "${seconds / 60}m ${seconds % 60}s"
    }

    fun isSameDay(a: Calendar, b: Calendar): Boolean =
        a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
            a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)

    private fun isTomorrow(target: Calendar, now: Calendar): Boolean {
        now.add(Calendar.DAY_OF_YEAR, 1)
        val same = isSameDay(target, now)
        now.add(Calendar.DAY_OF_YEAR, -1)
        return same
    }

    private fun isYesterday(target: Calendar, now: Calendar): Boolean {
        now.add(Calendar.DAY_OF_YEAR, -1)
        val same = isSameDay(target, now)
        now.add(Calendar.DAY_OF_YEAR, 1)
        return same
    }

    fun startOfTodayMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        return scratchCalA.get()!!.apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun endOfTodayMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        return scratchCalA.get()!!.apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis
    }

    fun endOfTomorrowMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        return scratchCalA.get()!!.apply {
            timeInMillis = nowMillis
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis
    }

    fun isToday(millis: Long, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val t = scratchCalA.get()!!.apply { timeInMillis = millis }
        val n = scratchCalB.get()!!.apply { timeInMillis = nowMillis }
        return isSameDay(t, n)
    }

    fun isFutureAfterToday(millis: Long, nowMillis: Long = System.currentTimeMillis()): Boolean {
        return millis > endOfTodayMillis(nowMillis)
    }

    /**
     * Next occurrence of the given local clock time strictly in the future
     * (e.g., 3:00 AM today if it's currently 1:00 AM, otherwise 3:00 AM tomorrow).
     */
    fun nextOccurrenceOfTimeMillis(
        hourOfDay: Int,
        minute: Int = 0,
        nowMillis: Long = System.currentTimeMillis(),
    ): Long {
        return Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, hourOfDay.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= nowMillis) add(Calendar.DAY_OF_YEAR, 1)
        }.timeInMillis
    }

    /** Represents a concrete nagging time window with exact start and expiration. */
    data class NagWindow(
        val startMillis: Long,
        val expirationMillis: Long,
    ) {
        val durationMillis: Long get() = (expirationMillis - startMillis).coerceAtLeast(60_000L)
    }

    /** Approximate cycle length in millis for a recurrence rule, used to tell full-cycle windows from gapped windows. */
    fun approximateCycleMillis(
        recurrence: com.example.data.local.RecurrenceType,
        intervalDays: Int = 1,
    ): Long? {
        val dayMs = 24L * 3_600_000L
        return when (recurrence) {
            com.example.data.local.RecurrenceType.NONE -> null
            com.example.data.local.RecurrenceType.DAILY -> dayMs
            com.example.data.local.RecurrenceType.WEEKDAYS -> dayMs
            com.example.data.local.RecurrenceType.WEEKLY -> 7L * dayMs
            com.example.data.local.RecurrenceType.BIWEEKLY -> 14L * dayMs
            com.example.data.local.RecurrenceType.MONTHLY -> 30L * dayMs
            com.example.data.local.RecurrenceType.YEARLY -> 365L * dayMs
            com.example.data.local.RecurrenceType.CUSTOM_DAYS -> intervalDays.coerceAtLeast(1).toLong() * dayMs
        }
    }

    /** True when the window duration spans virtually the entire recurrence cycle (e.g. a 24h daily window ending at 3 AM). */
    fun isFullCycleWindow(
        windowStartMillis: Long?,
        expirationTimeMillis: Long?,
        recurrence: com.example.data.local.RecurrenceType,
        intervalDays: Int = 1,
    ): Boolean {
        if (windowStartMillis == null || expirationTimeMillis == null) return false
        val cycleMs = approximateCycleMillis(recurrence, intervalDays) ?: return false
        val durationMs = (expirationTimeMillis - windowStartMillis).coerceAtLeast(0L)
        return durationMs >= (cycleMs * 0.90).toLong()
    }

    /**
     * Advances a repeating nagging window as a whole unit (preserving its exact start clock time
     * and duration). Example: "Every Tuesday 1:00 PM for 12h" shifts to next Tuesday 1:00 PM ->
     * Wednesday 1:00 AM; "Every day ending 3:00 AM (24h)" shifts to tomorrow 3:00 AM -> day after 3:00 AM.
     */
    fun nextRepeatingNagWindow(
        currentWindowStartMillis: Long?,
        currentExpirationMillis: Long,
        recurrence: com.example.data.local.RecurrenceType,
        intervalDays: Int = 1,
        nowMillis: Long = System.currentTimeMillis(),
    ): NagWindow? {
        if (recurrence == com.example.data.local.RecurrenceType.NONE) return null
        val anchorStart = currentWindowStartMillis ?: currentExpirationMillis
        val durationMs = if (currentWindowStartMillis != null && currentExpirationMillis > currentWindowStartMillis) {
            (currentExpirationMillis - currentWindowStartMillis).coerceAtLeast(15L * 60_000L)
        } else {
            // Legacy task with expiration only -> fill the recurrence cycle
            approximateCycleMillis(recurrence, intervalDays) ?: (24L * 3_600_000L)
        }

        var nextStart = RecurrenceHelper.nextOccurrenceMillis(
            currentDueMillis = anchorStart,
            recurrence = recurrence,
            intervalDays = intervalDays,
            nowMillis = anchorStart,
        ) ?: return null

        // Fast-forward if the user was away for multiple cycles so the next window's end is strictly in the future
        var guard = 0
        while (nextStart + durationMs <= nowMillis && guard < 400) {
            nextStart = RecurrenceHelper.nextOccurrenceMillis(
                currentDueMillis = nextStart,
                recurrence = recurrence,
                intervalDays = intervalDays,
                nowMillis = nextStart,
            ) ?: return null
            guard++
        }
        return NagWindow(
            startMillis = nextStart,
            expirationMillis = nextStart + durationMs,
        )
    }

    /**
     * Computes the exact timestamp of the next nagging nudge using a single smooth
     * percentage-of-remaining-time curve — zero cliff jumps and zero hardcoded clock assumptions.
     *
     * - Open-ended (no expiration): steady gentle check-in every 6 hours (or at `windowStartMillis` if deferred).
     * - Future window (`windowStartMillis > now`):
     *   - For gapped/scheduled windows (e.g. "Every Tuesday 1 PM for 12h"): rests silently until
     *     `windowStartMillis`, then fires the opening nudge right when the window begins!
     *   - For full-cycle windows (e.g. 24h daily window ending 3 AM): stays quiet through the boundary
     *     and schedules the first nudge ~25% into the new cycle (capped at 2 days).
     * - Active window: next interval = 25% of remaining time, smoothly shrinking from
     *   up to 5 days apart down to ~15 minutes as expiration approaches.
     */
    fun computeNextNagTriggerMillis(
        nowMillis: Long,
        windowStartMillis: Long?,
        expirationTimeMillis: Long?,
        recurrence: com.example.data.local.RecurrenceType = com.example.data.local.RecurrenceType.NONE,
        recurrenceIntervalDays: Int = 1,
    ): Long? {
        val minuteMs = 60_000L
        val hourMs = 60L * minuteMs
        val dayMs = 24L * hourMs

        if (expirationTimeMillis == null) {
            // Deferred open-ended window starts at windowStartMillis; otherwise calm 6h check-in
            return if (windowStartMillis != null && windowStartMillis > nowMillis + 5_000L) {
                windowStartMillis
            } else {
                nowMillis + 6L * hourMs
            }
        }
        if (nowMillis >= expirationTimeMillis) {
            return null
        }

        // Window hasn't opened yet (resting silently until windowStartMillis)
        if (windowStartMillis != null && windowStartMillis > nowMillis + 5_000L) {
            val fullCycle = isFullCycleWindow(windowStartMillis, expirationTimeMillis, recurrence, recurrenceIntervalDays)
            return if (fullCycle) {
                val cycleMs = (expirationTimeMillis - windowStartMillis).coerceAtLeast(30L * minuteMs)
                val offsetMs = (cycleMs * 0.25).toLong()
                    .coerceAtLeast((cycleMs * 0.15).toLong().coerceAtLeast(10L * minuteMs))
                    .coerceAtMost(2L * dayMs)
                (windowStartMillis + offsetMs)
                    .coerceAtMost((expirationTimeMillis - 5L * minuteMs).coerceAtLeast(windowStartMillis + minuteMs))
            } else {
                // Gapped / custom-start window: start nagging right when the window opens
                windowStartMillis
            }
        }

        val remainingMs = expirationTimeMillis - nowMillis
        if (remainingMs <= 10L * minuteMs) {
            // Close enough that the expiration notification itself will handle it cleanly
            return null
        }

        val minIntervalMs = if (remainingMs > 90L * minuteMs) 30L * minuteMs else 15L * minuteMs
        val maxIntervalMs = 5L * dayMs
        val intervalMs = (remainingMs * 0.25).toLong().coerceIn(minIntervalMs, maxIntervalMs)
        val rawTrigger = nowMillis + intervalMs
        val latestSafeTrigger = expirationTimeMillis - 5L * minuteMs
        return rawTrigger.coerceAtMost(latestSafeTrigger).takeIf { it > nowMillis + minuteMs }
    }

    /** Progress through the current nagging window from 0f (not started/just started) to 1f (expired). */
    fun nagWindowProgress(
        nowMillis: Long,
        windowStartMillis: Long?,
        expirationTimeMillis: Long?,
    ): Float {
        if (expirationTimeMillis == null) return 0f
        val start = windowStartMillis ?: (expirationTimeMillis - 24L * 3_600_000L)
        if (nowMillis <= start) return 0f
        val total = (expirationTimeMillis - start).coerceAtLeast(60_000L)
        return ((nowMillis - start).toFloat() / total.toFloat()).coerceIn(0f, 1f)
    }

    fun formatIntervalCompact(minutes: Int): String = when {
        minutes < 60 -> "${minutes}m"
        minutes % 1440 == 0 -> "${minutes / 1440}d"
        minutes > 1440 -> "${minutes / 1440}d ${(minutes % 1440) / 60}h"
        minutes % 60 == 0 -> "${minutes / 60}h"
        else -> "${minutes / 60}h ${minutes % 60}m"
    }

    fun formatIntervalFromMillis(millis: Long): String {
        val totalMinutes = (millis / 60_000L).toInt().coerceAtLeast(1)
        return formatIntervalCompact(totalMinutes)
    }

    fun formatRemainingWindow(
        expirationTimeMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
    ): String {
        val diff = expirationTimeMillis - nowMillis
        if (diff <= 0L) return "Expired"
        val totalMin = (diff / 60_000L).toInt().coerceAtLeast(1)
        return "${formatIntervalCompact(totalMin)} left"
    }

    fun formatDateTimeCompact(millis: Long, nowMillis: Long = System.currentTimeMillis()): String =
        "${formatDateLabel(millis, nowMillis)} ${formatClockTime(millis)}"

    fun nagNotificationCopy(
        nowMillis: Long,
        windowStartMillis: Long?,
        expirationTimeMillis: Long?,
    ): String {
        if (expirationTimeMillis == null) {
            return "Gentle check-in · complete anytime"
        }
        val remainingMs = expirationTimeMillis - nowMillis
        if (remainingMs <= 0L) return "This task's window has expired"
        val left = formatRemainingWindow(expirationTimeMillis, nowMillis)
        val progress = nagWindowProgress(nowMillis, windowStartMillis, expirationTimeMillis)
        val expiresLabel = formatDateTimeCompact(expirationTimeMillis, nowMillis)
        val justOpened = windowStartMillis != null &&
            nowMillis >= windowStartMillis - 60_000L &&
            nowMillis <= windowStartMillis + 5L * 60_000L
        return when {
            justOpened ->
                "Window open · $left (expires $expiresLabel)"
            remainingMs <= 2L * 3_600_000L || progress >= 0.85f ->
                "Expiring soon ($left) · expires $expiresLabel"
            progress >= 0.50f ->
                "$left · keep this on your radar before $expiresLabel"
            else ->
                "Whenever you're ready · $left (expires $expiresLabel)"
        }
    }

    fun formatNagScheduleSummary(
        nowMillis: Long,
        windowStartMillis: Long?,
        expirationTimeMillis: Long?,
        recurrence: com.example.data.local.RecurrenceType,
        recurrenceIntervalDays: Int = 1,
    ): String {
        val isRepeating = recurrence != com.example.data.local.RecurrenceType.NONE
        val repeatText = if (recurrence == com.example.data.local.RecurrenceType.CUSTOM_DAYS) {
            "every ${recurrenceIntervalDays}d"
        } else {
            recurrence.label.lowercase()
        }
        if (expirationTimeMillis == null) {
            val startLine = if (windowStartMillis != null && windowStartMillis > nowMillis + 5_000L) {
                "Starts ${formatDateTimeCompact(windowStartMillis, nowMillis)} · then check-in every 6h."
            } else {
                "No expiration · gentle check-in every 6h until done."
            }
            return startLine
        }
        val effectiveStart = windowStartMillis ?: nowMillis
        val durationText = formatIntervalFromMillis((expirationTimeMillis - effectiveStart).coerceAtLeast(60_000L))
        val isResting = windowStartMillis != null && windowStartMillis > nowMillis + 5_000L
        val next = computeNextNagTriggerMillis(
            nowMillis = nowMillis,
            windowStartMillis = windowStartMillis,
            expirationTimeMillis = expirationTimeMillis,
            recurrence = recurrence,
            recurrenceIntervalDays = recurrenceIntervalDays,
        )
        val windowLine = if (isResting) {
            "Window: ${formatDateTimeCompact(windowStartMillis!!, nowMillis)} → ${formatDateTimeCompact(expirationTimeMillis, nowMillis)} ($durationText)"
        } else {
            "Active $durationText window · closes ${formatDateTimeCompact(expirationTimeMillis, nowMillis)}"
        }
        val nudgeLine = when {
            next != null && isResting ->
                "Rests silently · first nudge ${formatDateTimeCompact(next, nowMillis)}, tightening to expiration."
            next != null ->
                "Next nudge in ${formatIntervalFromMillis(next - nowMillis)} · tightens smoothly as deadline nears."
            else ->
                "Expires very soon."
        }
        val cycleLine = if (isRepeating) {
            "Repeats $repeatText: the whole $durationText window shifts together when done or missed."
        } else {
            "One-time window: finishes once done, or marks expired if missed."
        }
        return "$windowLine\n$nudgeLine\n$cycleLine"
    }

    fun endOfWeekMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        return Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.DAY_OF_WEEK, Calendar.SUNDAY)
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
            if (timeInMillis <= nowMillis) add(Calendar.WEEK_OF_YEAR, 1)
        }.timeInMillis
    }

    fun endOfMonthMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        return Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
            if (timeInMillis <= nowMillis) {
                timeInMillis = nowMillis
                add(Calendar.MONTH, 1)
                set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
                set(Calendar.HOUR_OF_DAY, 23)
                set(Calendar.MINUTE, 59)
                set(Calendar.SECOND, 59)
                set(Calendar.MILLISECOND, 999)
            }
        }.timeInMillis
    }
}
