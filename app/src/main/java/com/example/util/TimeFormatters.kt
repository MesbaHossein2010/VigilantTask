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

    /** Formats minutes since local midnight (0..1439) into a compact 12-hour clock label like "8:00 AM". */
    fun formatMinutesOfDay(minutesOfDay: Int): String {
        val safe = ((minutesOfDay % 1440) + 1440) % 1440
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, safe / 60)
            set(Calendar.MINUTE, safe % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return formatClockTime(cal.timeInMillis)
    }

    /** Parses either raw minutes-of-day ("480"), "HH:mm" ("23:30"), or "8:00 AM" into 0..1439. */
    fun parseTimeToMinutesOfDay(raw: String): Int? {
        val clean = raw.trim()
        clean.toIntOrNull()?.let { if (it in 0..1439) return it }
        val patterns = listOf("HH:mm", "H:mm", "h:mm a", "h:mma", "h a", "ha")
        for (pattern in patterns) {
            runCatching {
                val fmt = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }
                val parsed = fmt.parse(clean.uppercase(Locale.US)) ?: return@runCatching null
                val cal = Calendar.getInstance().apply { time = parsed }
                return cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            }
        }
        return null
    }

    /** True if `millis` falls within the local daily Quiet Hours range (supports overnight wrap-around). */
    fun isInsideQuietHours(
        millis: Long,
        startMinutes: Int,
        endMinutes: Int,
    ): Boolean {
        val s = ((startMinutes % 1440) + 1440) % 1440
        val e = ((endMinutes % 1440) + 1440) % 1440
        if (s == e) return false
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        val minuteOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return if (s < e) {
            minuteOfDay in s until e
        } else {
            minuteOfDay >= s || minuteOfDay < e
        }
    }

    /** Returns exact (quietStartMillis, quietEndMillis) containing `millis`, or null if outside Quiet Hours. */
    fun quietWindowBoundsContaining(
        millis: Long,
        startMinutes: Int,
        endMinutes: Int,
    ): Pair<Long, Long>? {
        val s = ((startMinutes % 1440) + 1440) % 1440
        val e = ((endMinutes % 1440) + 1440) % 1440
        if (s == e || !isInsideQuietHours(millis, s, e)) return null

        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        val minuteOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)

        val qStart = (cal.clone() as Calendar).apply {
            if (s > e && minuteOfDay < e) add(Calendar.DAY_OF_YEAR, -1)
            set(Calendar.HOUR_OF_DAY, s / 60)
            set(Calendar.MINUTE, s % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val qEnd = (cal.clone() as Calendar).apply {
            if (s > e && minuteOfDay >= s) add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, e / 60)
            set(Calendar.MINUTE, e % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        return qStart to qEnd
    }

    /** Exact timestamp when the Quiet Hours window containing `millis` ends (or `millis` if not inside). */
    fun nextQuietWindowEndAfter(
        millis: Long,
        startMinutes: Int,
        endMinutes: Int,
    ): Long = quietWindowBoundsContaining(millis, startMinutes, endMinutes)?.second ?: millis

    /**
     * Moves automatic nagging nudges out of sleep / midnight Quiet Hours into usable daytime hours:
     * - If the task still has plenty of time left after Quiet Hours end -> snaps forward to Quiet Hours end.
     * - If the task expires inside Quiet Hours (e.g. "before 3:00 AM") -> schedules a calm last-call
     *   nudge shortly before Quiet Hours begin (if still in the future), or skips quietly if too late.
     */
    fun adjustForQuietHours(
        candidateMillis: Long,
        nowMillis: Long,
        expirationTimeMillis: Long?,
        quietHoursEnabled: Boolean,
        quietStartMinutes: Int,
        quietEndMinutes: Int,
    ): Long? {
        if (!quietHoursEnabled || !isInsideQuietHours(candidateMillis, quietStartMinutes, quietEndMinutes)) {
            return candidateMillis
        }
        val (qStart, qEnd) = quietWindowBoundsContaining(candidateMillis, quietStartMinutes, quietEndMinutes)
            ?: return candidateMillis

        val minuteMs = 60_000L
        // Open-ended or plenty of usable daytime remaining after sleep -> morning check-in
        if (expirationTimeMillis == null || expirationTimeMillis > qEnd + 15L * minuteMs) {
            return qEnd
        }

        // Expiration itself falls inside (or just after) Quiet Hours -> last-call before sleep begins
        val candidates = listOf(qStart - 30L * minuteMs, qStart - 10L * minuteMs, qStart - minuteMs)
        val latestSafe = expirationTimeMillis - 5L * minuteMs
        for (slot in candidates) {
            if (slot > nowMillis + 2L * minuteMs && slot < latestSafe) {
                return slot
            }
        }
        return null
    }

    /** Resolves the effective delivery mode for a nagging task at `nowMillis` (handles custom 3-stage escalation splits). */
    fun resolveNagDeliveryMode(
        naggingMode: String,
        fallbackMode: com.example.data.local.DeliveryMode,
        nowMillis: Long,
        windowStartMillis: Long?,
        expirationTimeMillis: Long?,
    ): com.example.data.local.DeliveryMode {
        if (!com.example.data.local.TaskEntity.isEscalatingMode(naggingMode) || expirationTimeMillis == null) {
            return fallbackMode
        }
        val (pinPermille, alarmPermille) = com.example.data.local.TaskEntity.parseEscalationPermilles(naggingMode)
        val progressPermille = (nagWindowProgress(nowMillis, windowStartMillis, expirationTimeMillis) * 1000f).toInt()
        return when {
            alarmPermille < 1000 && progressPermille >= alarmPermille ->
                com.example.data.local.DeliveryMode.FULL_SCREEN_ALARM
            pinPermille < 1000 && progressPermille >= pinPermille ->
                com.example.data.local.DeliveryMode.PERSISTENT
            else ->
                com.example.data.local.DeliveryMode.STANDARD
        }
    }

    /** Returns (pinnedStartMillis, alarmStartMillis) for previewing escalating nagging delivery stages (null if turned off). */
    fun escalationStageBounds(
        windowStartMillis: Long?,
        expirationTimeMillis: Long,
        naggingMode: String = com.example.data.local.TaskEntity.NAG_MODE_ESCALATING,
    ): Pair<Long?, Long?> {
        val start = windowStartMillis ?: (expirationTimeMillis - 24L * 3_600_000L)
        val totalMs = (expirationTimeMillis - start).coerceAtLeast(60_000L)
        val (pinPermille, alarmPermille) = com.example.data.local.TaskEntity.parseEscalationPermilles(naggingMode)
        val pinnedAt = if (pinPermille < 1000) start + (totalMs * pinPermille) / 1000L else null
        val alarmAt = if (alarmPermille < 1000) start + (totalMs * alarmPermille) / 1000L else null
        return pinnedAt to alarmAt
    }

    /**
     * Simulates the exact sequence of automatic nagging notification timestamps inside
     * [windowStartMillis, expirationTimeMillis] using the real accelerating curve and
     * Quiet Hours / daytime snapping rules. Used by the two-node escalation timeline slider.
     */
    fun computeNagScheduleTimestamps(
        nowMillis: Long,
        windowStartMillis: Long?,
        expirationTimeMillis: Long,
        recurrence: com.example.data.local.RecurrenceType = com.example.data.local.RecurrenceType.NONE,
        recurrenceIntervalDays: Int = 1,
        quietHoursEnabled: Boolean = false,
        quietStartMinutes: Int = 0,
        quietEndMinutes: Int = 480,
        maxPoints: Int = 20,
    ): List<Long> {
        val start = windowStartMillis ?: nowMillis
        if (expirationTimeMillis <= start + 60_000L) return emptyList()

        val result = mutableListOf<Long>()
        var cursor = if (start > nowMillis + 5_000L) {
            // Simulate from before the window opens so the very first nudge uses the exact opening rule
            start - 10_000L
        } else {
            nowMillis
        }

        // Include window start itself when it's a future gapped window (handled inside computeNextNagTriggerMillis)
        for (step in 0 until maxPoints) {
            val next = computeNextNagTriggerMillis(
                nowMillis = cursor,
                windowStartMillis = start,
                expirationTimeMillis = expirationTimeMillis,
                recurrence = recurrence,
                recurrenceIntervalDays = recurrenceIntervalDays,
                quietHoursEnabled = quietHoursEnabled,
                quietStartMinutes = quietStartMinutes,
                quietEndMinutes = quietEndMinutes,
            ) ?: break
            if (next >= expirationTimeMillis) break
            // Guard against stalling on the exact same Quiet Hours end timestamp
            val last = result.lastOrNull()
            if (last != null && next <= last + 60_000L) {
                cursor = last + 15L * 60_000L
                if (cursor >= expirationTimeMillis) break
                continue
            }
            result.add(next)
            cursor = maxOf(next, start)
        }
        return result
    }

    /** Progress permille (0..1000) of `timestampMillis` within `[windowStartMillis, expirationTimeMillis]`. */
    fun progressPermilleOf(
        timestampMillis: Long,
        windowStartMillis: Long,
        expirationTimeMillis: Long,
    ): Int {
        val total = (expirationTimeMillis - windowStartMillis).coerceAtLeast(60_000L)
        return (((timestampMillis - windowStartMillis).toDouble() / total.toDouble()) * 1000.0)
            .toInt()
            .coerceIn(0, 1000)
    }

    /** Converts a discrete stop index `0..nudges.size` into a drift-resistant permille boundary (1000 = off). */
    fun stopIndexToPermille(
        stopIndex: Int,
        nudges: List<Long>,
        windowStartMillis: Long,
        expirationTimeMillis: Long,
    ): Int {
        if (nudges.isEmpty()) return 1000
        val idx = stopIndex.coerceIn(0, nudges.size)
        return when {
            idx == 0 -> 0
            idx >= nudges.size -> 1000
            else -> {
                val prevP = progressPermilleOf(nudges[idx - 1], windowStartMillis, expirationTimeMillis)
                val currP = progressPermilleOf(nudges[idx], windowStartMillis, expirationTimeMillis)
                if (currP <= prevP) currP.coerceIn(1, 999)
                else ((prevP + currP) / 2).coerceIn(1, 999)
            }
        }
    }

    /** Maps a saved permille boundary back to the exact discrete stop index `0..nudges.size`. */
    fun permilleToStopIndex(
        permille: Int,
        nudges: List<Long>,
        windowStartMillis: Long,
        expirationTimeMillis: Long,
    ): Int {
        if (nudges.isEmpty() || permille >= 1000) return nudges.size
        if (permille <= 0) return 0
        val idx = nudges.indexOfFirst { ts ->
            progressPermilleOf(ts, windowStartMillis, expirationTimeMillis) >= permille
        }
        return if (idx == -1) nudges.size else idx
    }

    /**
     * Computes the exact timestamp of the next nagging nudge using a single smooth
     * percentage-of-remaining-time curve — zero cliff jumps and automatic daytime / Quiet Hours
     * snapping so multi-day and overnight nudges arrive during usable awake hours.
     */
    fun computeNextNagTriggerMillis(
        nowMillis: Long,
        windowStartMillis: Long?,
        expirationTimeMillis: Long?,
        recurrence: com.example.data.local.RecurrenceType = com.example.data.local.RecurrenceType.NONE,
        recurrenceIntervalDays: Int = 1,
        quietHoursEnabled: Boolean = false,
        quietStartMinutes: Int = 0,
        quietEndMinutes: Int = 480,
    ): Long? {
        val minuteMs = 60_000L
        val hourMs = 60L * minuteMs
        val dayMs = 24L * hourMs

        if (expirationTimeMillis == null) {
            // Deferred open-ended window starts at windowStartMillis; otherwise calm 6h check-in
            val raw = if (windowStartMillis != null && windowStartMillis > nowMillis + 5_000L) {
                windowStartMillis
            } else {
                nowMillis + 6L * hourMs
            }
            return adjustForQuietHours(raw, nowMillis, null, quietHoursEnabled, quietStartMinutes, quietEndMinutes)
                ?: raw
        }
        if (nowMillis >= expirationTimeMillis) {
            return null
        }

        // Window hasn't opened yet (resting silently until windowStartMillis)
        if (windowStartMillis != null && windowStartMillis > nowMillis + 5_000L) {
            val fullCycle = isFullCycleWindow(windowStartMillis, expirationTimeMillis, recurrence, recurrenceIntervalDays)
            val raw = if (fullCycle) {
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
            return adjustForQuietHours(raw, nowMillis, expirationTimeMillis, quietHoursEnabled, quietStartMinutes, quietEndMinutes)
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
        val clamped = rawTrigger.coerceAtMost(latestSafeTrigger).takeIf { it > nowMillis + minuteMs }
            ?: return null
        return adjustForQuietHours(clamped, nowMillis, expirationTimeMillis, quietHoursEnabled, quietStartMinutes, quietEndMinutes)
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
        quietHoursEnabled: Boolean = false,
        quietStartMinutes: Int = 0,
        quietEndMinutes: Int = 480,
    ): String {
        val isRepeating = recurrence != com.example.data.local.RecurrenceType.NONE
        val repeatText = if (recurrence == com.example.data.local.RecurrenceType.CUSTOM_DAYS) {
            "every ${recurrenceIntervalDays}d"
        } else {
            recurrence.label.lowercase()
        }
        val quietSuffix = if (quietHoursEnabled && quietStartMinutes != quietEndMinutes) {
            "\nNudges stay in awake hours (${formatMinutesOfDay(quietEndMinutes)} – ${formatMinutesOfDay(quietStartMinutes)})."
        } else ""
        if (expirationTimeMillis == null) {
            val startLine = if (windowStartMillis != null && windowStartMillis > nowMillis + 5_000L) {
                "Starts ${formatDateTimeCompact(windowStartMillis, nowMillis)} · then check-in every 6h."
            } else {
                "No expiration · gentle check-in every 6h until done."
            }
            return "$startLine$quietSuffix"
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
            quietHoursEnabled = quietHoursEnabled,
            quietStartMinutes = quietStartMinutes,
            quietEndMinutes = quietEndMinutes,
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
            quietHoursEnabled ->
                "Remaining window falls inside Quiet Hours — no sleep-time nudges."
            else ->
                "Expires very soon."
        }
        val cycleLine = if (isRepeating) {
            "Repeats $repeatText: the whole $durationText window shifts together when done or missed."
        } else {
            "One-time window: finishes once done, or marks expired if missed."
        }
        return "$windowLine\n$nudgeLine\n$cycleLine$quietSuffix"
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
