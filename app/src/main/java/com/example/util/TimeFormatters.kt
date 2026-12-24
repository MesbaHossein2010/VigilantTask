package com.example.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object TimeFormatters {
    private val timeFormat = SimpleDateFormat("h:mm a", Locale.getDefault())
    private val time24Format = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val dayMonthFormat = SimpleDateFormat("EEE, MMM d", Locale.getDefault())
    private val fullDateFormat = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())

    fun formatClockTime(millis: Long): String = timeFormat.format(Date(millis))

    fun formatCompact24(millis: Long): String = time24Format.format(Date(millis))

    fun formatDateLabel(millis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        val target = Calendar.getInstance().apply { timeInMillis = millis }
        val now = Calendar.getInstance().apply { timeInMillis = nowMillis }

        return when {
            isSameDay(target, now) -> "Today"
            isTomorrow(target, now) -> "Tomorrow"
            isYesterday(target, now) -> "Yesterday"
            target.get(Calendar.YEAR) == now.get(Calendar.YEAR) -> dayMonthFormat.format(Date(millis))
            else -> fullDateFormat.format(Date(millis))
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
        val copy = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }
        return isSameDay(target, copy)
    }

    private fun isYesterday(target: Calendar, now: Calendar): Boolean {
        val copy = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
        return isSameDay(target, copy)
    }

    fun startOfTodayMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        return Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun endOfTodayMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        return Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis
    }

    fun endOfTomorrowMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        return Calendar.getInstance().apply {
            timeInMillis = nowMillis
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis
    }

    fun isToday(millis: Long, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val t = Calendar.getInstance().apply { timeInMillis = millis }
        val n = Calendar.getInstance().apply { timeInMillis = nowMillis }
        return isSameDay(t, n)
    }

    fun isFutureAfterToday(millis: Long, nowMillis: Long = System.currentTimeMillis()): Boolean {
        return millis > endOfTodayMillis(nowMillis)
    }

    /**
     * Returns the streak date key using the configured night-owl reset hour (default 3:00 AM).
     * For example, with resetHour = 3, 2:30 AM still counts as the previous calendar day.
     */
    fun nightOwlDateKey(
        nowMillis: Long = System.currentTimeMillis(),
        resetHour: Int = 3,
    ): String {
        val safeHour = resetHour.coerceIn(0, 23)
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            add(Calendar.HOUR_OF_DAY, -safeHour)
        }
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return fmt.format(cal.time)
    }

    /**
     * Computes the next accelerating nagging interval in milliseconds:
     * - When expiration is > 24h away (weekly, monthly, custom multi-day): scales as a
     *   percentage of the remaining time so reminders are days apart early on and tighten
     *   smoothly as the deadline approaches.
     * - Within the final 24h (or when there is no expiration): uses the daily accelerating
     *   curve anchored to the user's night-owl reset hour (4.5h -> 2.5h -> 1.5h -> 45m).
     */
    fun computeAcceleratingNagIntervalMillis(
        nowMillis: Long = System.currentTimeMillis(),
        expirationTimeMillis: Long? = null,
        resetHour: Int = 3,
    ): Long {
        val hourMs = 3_600_000L
        val dayMs = 24L * hourMs
        val safeHour = resetHour.coerceIn(0, 23)

        val remainingMs = expirationTimeMillis?.let { it - nowMillis }
        if (remainingMs != null && remainingMs > dayMs) {
            val fraction = when {
                remainingMs > 14L * dayMs -> 0.20
                remainingMs > 3L * dayMs -> 0.18
                else -> 0.15
            }
            val scaled = (remainingMs * fraction).toLong()
            val minMs = 2L * hourMs
            val maxMs = (7L * dayMs).coerceAtMost((remainingMs - hourMs).coerceAtLeast(minMs))
            return scaled.coerceIn(minMs, maxMs)
        }

        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val minute = cal.get(Calendar.MINUTE)
        val hoursIntoCycle = ((hour - safeHour + 24) % 24) + (minute / 60.0)
        val hoursLeftInCycle = 24.0 - hoursIntoCycle

        val dailyMinutes = when {
            hoursLeftInCycle > 14.0 -> 270L // 4.5h early in day
            hoursLeftInCycle > 8.0 -> 150L  // 2.5h midday
            hoursLeftInCycle > 4.0 -> 90L   // 1.5h evening
            else -> 45L                     // 45m approaching day-end reset
        }
        val dailyMs = dailyMinutes * 60_000L

        if (remainingMs != null && remainingMs in 1L..dayMs) {
            val pctFinalDay = (remainingMs * 0.25).toLong().coerceAtLeast(20L * 60_000L)
            val chosen = minOf(dailyMs, pctFinalDay)
            return chosen.coerceAtMost((remainingMs - 5L * 60_000L).coerceAtLeast(10L * 60_000L))
        }
        return dailyMs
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

    fun formatResetHour(hour: Int): String {
        val h = hour.coerceIn(0, 23)
        return when (h) {
            0 -> "12:00 AM (Midnight)"
            12 -> "12:00 PM (Noon)"
            in 1..11 -> "$h:00 AM"
            else -> "${h - 12}:00 PM"
        }
    }

    fun formatResetHourShort(hour: Int): String {
        val h = hour.coerceIn(0, 23)
        return when (h) {
            0 -> "12 AM"
            12 -> "12 PM"
            in 1..11 -> "$h AM"
            else -> "${h - 12} PM"
        }
    }

    fun formatDayOfWeek(calendarDay: Int): String = when (calendarDay) {
        Calendar.SUNDAY -> "Sunday"
        Calendar.MONDAY -> "Monday"
        Calendar.TUESDAY -> "Tuesday"
        Calendar.WEDNESDAY -> "Wednesday"
        Calendar.THURSDAY -> "Thursday"
        Calendar.FRIDAY -> "Friday"
        Calendar.SATURDAY -> "Saturday"
        else -> "Sunday"
    }

    fun formatDayOfWeekShort(calendarDay: Int): String = when (calendarDay) {
        Calendar.SUNDAY -> "Sun"
        Calendar.MONDAY -> "Mon"
        Calendar.TUESDAY -> "Tue"
        Calendar.WEDNESDAY -> "Wed"
        Calendar.THURSDAY -> "Thu"
        Calendar.FRIDAY -> "Fri"
        Calendar.SATURDAY -> "Sat"
        else -> "Sun"
    }

    fun formatNagCurveSummary(
        nowMillis: Long,
        expirationTimeMillis: Long?,
        resetHour: Int,
    ): String {
        val nextMs = computeAcceleratingNagIntervalMillis(nowMillis, expirationTimeMillis, resetHour)
        val nextLabel = formatIntervalFromMillis(nextMs)
        val resetLabel = formatResetHourShort(resetHour)
        val dayMs = 24L * 3_600_000L
        val remainingMs = expirationTimeMillis?.let { it - nowMillis }
        return if (remainingMs != null && remainingMs > dayMs) {
            val pct = when {
                remainingMs > 14L * dayMs -> 20
                remainingMs > 3L * dayMs -> 18
                else -> 15
            }
            "Scales at ~$pct% of time left (next in $nextLabel), tightening toward final day · resets $resetLabel"
        } else {
            "Daily curve: 4.5h → 2.5h → 1.5h → 45m (next in $nextLabel) · day ends $resetLabel"
        }
    }

    /**
     * Returns the deadline timestamp representing the end of the current day
     * honoring the user's night-owl reset hour (e.g. resetHour=3 -> next 2:59:59.999 AM).
     */
    fun endOfDayForResetHourMillis(
        nowMillis: Long = System.currentTimeMillis(),
        resetHour: Int = 3,
    ): Long {
        val safeHour = resetHour.coerceIn(0, 23)
        if (safeHour == 0) return endOfTodayMillis(nowMillis)
        return Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, safeHour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= nowMillis) add(Calendar.DAY_OF_YEAR, 1)
            add(Calendar.MILLISECOND, -1)
        }.timeInMillis
    }

    /**
     * Returns the end-of-week deadline matching the configured week reset day and reset hour.
     * When resetHour == 0, ends at 23:59:59.999 of weekResetDay.
     * When resetHour > 0, ends at (resetHour - 1ms) on weekResetDay (e.g. Tue 2:59 AM for Tue 3 AM reset).
     */
    fun endOfWeekMillis(
        nowMillis: Long = System.currentTimeMillis(),
        weekResetDay: Int = Calendar.SUNDAY,
        resetHour: Int = 3,
    ): Long {
        val safeDay = weekResetDay.coerceIn(Calendar.SUNDAY, Calendar.SATURDAY)
        val safeHour = resetHour.coerceIn(0, 23)
        return Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.DAY_OF_WEEK, safeDay)
            if (safeHour == 0) {
                set(Calendar.HOUR_OF_DAY, 23)
                set(Calendar.MINUTE, 59)
                set(Calendar.SECOND, 59)
                set(Calendar.MILLISECOND, 999)
            } else {
                set(Calendar.HOUR_OF_DAY, safeHour)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                add(Calendar.MILLISECOND, -1)
            }
            if (timeInMillis <= nowMillis) add(Calendar.WEEK_OF_YEAR, 1)
        }.timeInMillis
    }

    fun endOfMonthMillis(
        nowMillis: Long = System.currentTimeMillis(),
        resetHour: Int = 0,
    ): Long {
        val safeHour = resetHour.coerceIn(0, 23)
        return Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
            if (safeHour == 0) {
                set(Calendar.HOUR_OF_DAY, 23)
                set(Calendar.MINUTE, 59)
                set(Calendar.SECOND, 59)
                set(Calendar.MILLISECOND, 999)
            } else {
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, safeHour)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                add(Calendar.MILLISECOND, -1)
            }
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

    fun endOfSpecificDateMillis(
        year: Int,
        month: Int,
        dayOfMonth: Int,
        resetHour: Int = 0,
    ): Long {
        val safeHour = resetHour.coerceIn(0, 23)
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month)
            set(Calendar.DAY_OF_MONTH, dayOfMonth)
            if (safeHour == 0) {
                set(Calendar.HOUR_OF_DAY, 23)
                set(Calendar.MINUTE, 59)
                set(Calendar.SECOND, 59)
                set(Calendar.MILLISECOND, 999)
            } else {
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, safeHour)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                add(Calendar.MILLISECOND, -1)
            }
        }.timeInMillis
    }

    fun parseDayOfWeek(raw: String?): Int? {
        val clean = raw?.trim()?.uppercase(Locale.US) ?: return null
        clean.toIntOrNull()?.let { n ->
            if (n in Calendar.SUNDAY..Calendar.SATURDAY) return n
        }
        return when {
            clean.startsWith("SUN") -> Calendar.SUNDAY
            clean.startsWith("MON") -> Calendar.MONDAY
            clean.startsWith("TUE") -> Calendar.TUESDAY
            clean.startsWith("WED") -> Calendar.WEDNESDAY
            clean.startsWith("THU") -> Calendar.THURSDAY
            clean.startsWith("FRI") -> Calendar.FRIDAY
            clean.startsWith("SAT") -> Calendar.SATURDAY
            else -> null
        }
    }
}
