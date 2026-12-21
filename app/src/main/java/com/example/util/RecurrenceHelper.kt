package com.example.util

import com.example.data.local.RecurrenceType
import java.util.Calendar

object RecurrenceHelper {
    fun nextOccurrenceMillis(
        currentDueMillis: Long,
        recurrence: RecurrenceType,
        intervalDays: Int = 1,
        nowMillis: Long = System.currentTimeMillis(),
    ): Long? {
        if (recurrence == RecurrenceType.NONE) return null

        val cal = Calendar.getInstance().apply { timeInMillis = currentDueMillis }
        val safeInterval = intervalDays.coerceAtLeast(1)

        // Advance until strictly in the future
        var guard = 0
        do {
            when (recurrence) {
                RecurrenceType.DAILY -> cal.add(Calendar.DAY_OF_YEAR, 1)
                RecurrenceType.WEEKDAYS -> {
                    do {
                        cal.add(Calendar.DAY_OF_YEAR, 1)
                    } while (
                        cal.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY ||
                        cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY
                    )
                }
                RecurrenceType.WEEKLY -> cal.add(Calendar.WEEK_OF_YEAR, 1)
                RecurrenceType.BIWEEKLY -> cal.add(Calendar.WEEK_OF_YEAR, 2)
                RecurrenceType.MONTHLY -> cal.add(Calendar.MONTH, 1)
                RecurrenceType.YEARLY -> cal.add(Calendar.YEAR, 1)
                RecurrenceType.CUSTOM_DAYS -> cal.add(Calendar.DAY_OF_YEAR, safeInterval)
                RecurrenceType.NONE -> return null
            }
            guard++
        } while (cal.timeInMillis <= nowMillis && guard < 400)

        return cal.timeInMillis
    }
}
