package com.example.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.MainActivity
import com.example.data.local.DeliveryMode
import com.example.data.local.TaskEntity
import com.example.data.local.VigilDao

object AlarmScheduler {

    private fun mainRequestCode(taskId: Long): Int = ((taskId.hashCode() and 0x000FFFFF) * 2)

    private fun preRequestCode(taskId: Long, minutesBefore: Int): Int =
        1_000_000 + (((taskId.hashCode() and 0x0000FFFF) * 37 + minutesBefore) and 0x00FFFFFF)

    fun scheduleTask(context: Context, task: TaskEntity, defaultNagResetHour: Int = 3) {
        cancelTask(context, task.id, task.preReminderMinutes)
        if (task.isCompleted) return

        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val now = System.currentTimeMillis()

        // If task has expired, do not schedule anything further
        val expiration = task.expirationTimeMillis
        if (expiration != null && now >= expiration) {
            return
        }

        val baseTrigger = task.effectiveTriggerMillis
        val trigger = when {
            task.isNagging -> {
                if (baseTrigger != null && baseTrigger > now) {
                    baseTrigger
                } else {
                    val effectiveResetHour = task.nagResetHour ?: defaultNagResetHour
                    now + com.example.util.TimeFormatters.computeAcceleratingNagIntervalMillis(
                        nowMillis = now,
                        expirationTimeMillis = expiration,
                        resetHour = effectiveResetHour,
                    )
                }
            }
            baseTrigger == null -> return
            task.isRenotifyOverdue && baseTrigger <= now -> {
                val safeMinutes = task.renotifyIntervalMinutes.coerceIn(1, 1440)
                now + (safeMinutes.toLong() * 60_000L)
            }
            else -> baseTrigger
        }

        if (expiration != null && trigger > expiration) {
            return // Next trigger would fall past expiration deadline
        }

        // For regular non-nagging, non-renotifying date-only tasks without snooze, skip intrusive alarms
        val isOverdueRenotify = task.isRenotifyOverdue && baseTrigger != null && baseTrigger <= now
        if (!task.hasExactTime && task.snoozedUntilMillis == null && !task.isNagging && !isOverdueRenotify) return

        // Schedule main due/snoozed alarm if in the future
        if (trigger > now) {
            val intent = Intent(context, AlarmReceiver::class.java).apply {
                action = VigilNotificationHelper.ACTION_FIRE_MAIN
                putExtra(VigilNotificationHelper.EXTRA_TASK_ID, task.id)
                putExtra(VigilNotificationHelper.EXTRA_IS_PRE_REMINDER, false)
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                mainRequestCode(task.id),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            scheduleExactSafe(context, am, trigger, pendingIntent, isAlarmClock = task.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM)
        }

        // Schedule pre-reminders only for regular (non-nagging) tasks when NOT snoozed and based on dueTimeMillis
        val due = task.dueTimeMillis
        if (!task.isNagging && task.snoozedUntilMillis == null && due != null) {
            task.preReminderMinutes.forEach { minutesBefore ->
                val preTrigger = due - (minutesBefore * 60_000L)
                if (preTrigger > now) {
                    val preIntent = Intent(context, AlarmReceiver::class.java).apply {
                        action = VigilNotificationHelper.ACTION_FIRE_PRE
                        putExtra(VigilNotificationHelper.EXTRA_TASK_ID, task.id)
                        putExtra(VigilNotificationHelper.EXTRA_IS_PRE_REMINDER, true)
                        putExtra(VigilNotificationHelper.EXTRA_PRE_MINUTES, minutesBefore)
                    }
                    val prePending = PendingIntent.getBroadcast(
                        context,
                        preRequestCode(task.id, minutesBefore),
                        preIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    scheduleExactSafe(context, am, preTrigger, prePending, isAlarmClock = false)
                }
            }
        }
    }

    private fun scheduleExactSafe(
        context: Context,
        am: AlarmManager,
        triggerAtMillis: Long,
        operation: PendingIntent,
        isAlarmClock: Boolean,
    ) {
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) am.canScheduleExactAlarms() else true
        runCatching {
            when {
                isAlarmClock && canExact -> {
                    val showIntent = PendingIntent.getActivity(
                        context,
                        0,
                        Intent(context, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        },
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    val info = AlarmManager.AlarmClockInfo(triggerAtMillis, showIntent)
                    am.setAlarmClock(info, operation)
                }
                canExact -> {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, operation)
                }
                else -> {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, operation)
                }
            }
        }.onFailure {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, operation)
        }
    }

    fun cancelTask(context: Context, taskId: Long, knownPreMinutes: List<Int> = listOf(1, 2, 5, 10, 15, 20, 30, 45, 60, 120, 180, 1440)) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        val mainIntent = Intent(context, AlarmReceiver::class.java).apply {
            action = VigilNotificationHelper.ACTION_FIRE_MAIN
        }
        val mainPending = PendingIntent.getBroadcast(
            context,
            mainRequestCode(taskId),
            mainIntent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        mainPending?.let {
            am.cancel(it)
            it.cancel()
        }

        val allPresets = (knownPreMinutes + listOf(1, 2, 5, 10, 15, 20, 30, 45, 60, 120, 180, 360, 1440)).distinct()
        allPresets.forEach { min ->
            val preIntent = Intent(context, AlarmReceiver::class.java).apply {
                action = VigilNotificationHelper.ACTION_FIRE_PRE
            }
            val prePending = PendingIntent.getBroadcast(
                context,
                preRequestCode(taskId, min),
                preIntent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            )
            prePending?.let {
                am.cancel(it)
                it.cancel()
            }
        }
    }

    suspend fun rescheduleAll(context: Context, dao: VigilDao, defaultNagResetHour: Int = 3) {
        val tasks = dao.getScheduledActiveTasksSync()
        tasks.forEach { scheduleTask(context, it, defaultNagResetHour) }
    }
}
