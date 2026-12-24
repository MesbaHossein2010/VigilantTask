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
     * Returns the streak date key using a 3:00 AM reset hour (night-owl friendly).
     * If it is 2:30 AM, it counts as the previous calendar day's session.
     */
    fun nightOwlDateKey(nowMillis: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            add(Calendar.HOUR_OF_DAY, -3)
        }
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return fmt.format(cal.time)
    }

    /**
     * Computes the next accelerating nagging interval in milliseconds based on time of day:
     * - Morning (6am - 12pm): ~4.5 hours
     * - Afternoon (12pm - 6pm): ~2.5 hours
     * - Evening (6pm - 10pm): ~1.5 hours
     * - Night (10pm - 6am): ~45 minutes
     */
    fun computeAcceleratingNagIntervalMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val minutes = when (hour) {
            in 6..11 -> 270L
            in 12..17 -> 150L
            in 18..21 -> 90L
            else -> 45L
        }
        return minutes * 60_000L
    }

    fun formatIntervalCompact(minutes: Int): String = when {
        minutes < 60 -> "${minutes}m"
        minutes % 60 == 0 -> "${minutes / 60}h"
        else -> "${minutes / 60}h ${minutes % 60}m"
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
        }.timeInMillis
    }
}
