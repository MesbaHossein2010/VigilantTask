package com.example

import com.example.data.local.DeliveryMode
import com.example.data.local.NaggingMode
import com.example.util.NagCurveHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class NagCurveHelperTest {

    @Test
    fun acceleratingCurve_hasStrictlyDecreasingGaps() {
        val start = 0L
        val end = 12L * 3_600_000L
        val steps = NagCurveHelper.buildSchedule(
            startMillis = start,
            expirationMillis = end,
            totalCount = 10,
            simpleEnd = 6,
            pinnedEnd = 9,
            mode = NaggingMode.ACCELERATING,
        )
        assertEquals(10, steps.size)
        val gaps = mutableListOf<Long>()
        var prev = start
        for (step in steps) {
            gaps.add(step.triggerAtMillis - prev)
            prev = step.triggerAtMillis
        }
        for (i in 1 until gaps.size) {
            assertTrue("Expected gap $i (${gaps[i]}) < gap ${i - 1} (${gaps[i - 1]})", gaps[i] < gaps[i - 1])
        }
    }

    @Test
    fun split15Simple2Pinned1Alarm_assignsExactDeliveryModes() {
        val steps = NagCurveHelper.buildSchedule(
            startMillis = 0L,
            expirationMillis = 24L * 3_600_000L,
            totalCount = 18,
            simpleEnd = 15,
            pinnedEnd = 17,
            mode = NaggingMode.ACCELERATING,
        )
        assertEquals(18, steps.size)
        assertEquals(15, steps.count { it.deliveryMode == DeliveryMode.STANDARD })
        assertEquals(2, steps.count { it.deliveryMode == DeliveryMode.PERSISTENT })
        assertEquals(1, steps.count { it.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM })
        assertEquals(DeliveryMode.STANDARD, steps[14].deliveryMode)
        assertEquals(DeliveryMode.PERSISTENT, steps[15].deliveryMode)
        assertEquals(DeliveryMode.PERSISTENT, steps[16].deliveryMode)
        assertEquals(DeliveryMode.FULL_SCREEN_ALARM, steps[17].deliveryMode)
    }

    @Test
    fun sanitizeSplit_preventsCrossingAndAllowsAllAlarms() {
        val crossed = NagCurveHelper.sanitizeSplit(totalCount = 10, simpleEnd = 8, pinnedEnd = 3)
        assertEquals(8, crossed.simpleEnd)
        assertEquals(8, crossed.pinnedEnd)

        val allAlarms = NagCurveHelper.sanitizeSplit(totalCount = 6, simpleEnd = 0, pinnedEnd = 0)
        assertEquals(0, allAlarms.simpleCount)
        assertEquals(0, allAlarms.pinnedCount)
        assertEquals(6, allAlarms.alarmCount)
    }

    @Test
    fun quietHours_skipsSimpleAndPinnedButKeepsAlarms() {
        val start = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 25, 22, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val end = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 26, 6, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val steps = NagCurveHelper.buildSchedule(
            startMillis = start,
            expirationMillis = end,
            totalCount = 6,
            simpleEnd = 3,
            pinnedEnd = 5,
            mode = NaggingMode.STEADY,
            quietHoursEnabled = true,
            quietStartHour = 23,
            quietEndHour = 7,
        )

        assertTrue(steps.any { it.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM })
        assertTrue(
            steps.filter { it.deliveryMode != DeliveryMode.FULL_SCREEN_ALARM }.none {
                NagCurveHelper.isInQuietHours(it.triggerAtMillis, 23, 7)
            }
        )
    }
}
