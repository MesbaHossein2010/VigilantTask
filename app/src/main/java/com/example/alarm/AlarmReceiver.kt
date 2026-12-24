package com.example.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.VigilApplication
import com.example.data.local.DeliveryMode
import com.example.data.local.RecurrenceType
import com.example.util.TimeFormatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val taskId = intent.getLongExtra(VigilNotificationHelper.EXTRA_TASK_ID, -1L)
        val isPreReminder = intent.getBooleanExtra(VigilNotificationHelper.EXTRA_IS_PRE_REMINDER, false)
        val preMinutes = intent.getIntExtra(VigilNotificationHelper.EXTRA_PRE_MINUTES, 0)
        val action = intent.action
        val app = context.applicationContext as VigilApplication

        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (taskId <= 0L) return@launch
                val task = app.dao.getTaskById(taskId) ?: return@launch
                if (task.isCompleted) return@launch
                val now = System.currentTimeMillis()
                val settings = app.settingsRepository.getSettings()

                // Handle exact nagging expiration event
                if (action == VigilNotificationHelper.ACTION_FIRE_EXPIRE ||
                    (task.isNagging && task.expirationTimeMillis != null && now >= task.expirationTimeMillis && !isPreReminder)
                ) {
                    if (!task.isNagging || task.nagMissed) return@launch
                    val exp = task.expirationTimeMillis ?: return@launch
                    VigilNotificationHelper.cancelTaskNotifications(context, task.id, task.preReminderMinutes)

                    if (task.recurrence != RecurrenceType.NONE) {
                        val nextWindow = TimeFormatters.nextRepeatingNagWindow(
                            currentWindowStartMillis = task.nagWindowStartMillis,
                            currentExpirationMillis = exp,
                            recurrence = task.recurrence,
                            intervalDays = task.recurrenceIntervalDays,
                            nowMillis = now,
                        )
                        val nextStart = nextWindow?.startMillis ?: now
                        val nextExp = nextWindow?.expirationMillis
                        val nextNag = TimeFormatters.computeNextNagTriggerMillis(
                            nowMillis = now,
                            windowStartMillis = nextStart,
                            expirationTimeMillis = nextExp,
                            recurrence = task.recurrence,
                            recurrenceIntervalDays = task.recurrenceIntervalDays,
                            quietHoursEnabled = settings.quietHoursEnabled,
                            quietStartMinutes = settings.quietHoursStartMinutes,
                            quietEndMinutes = settings.quietHoursEndMinutes,
                        )
                        val rolled = task.copy(
                            nagWindowStartMillis = nextStart,
                            expirationTimeMillis = nextExp,
                            nextNagAtMillis = nextNag,
                            nagMissed = false,
                            streakCount = 0, // Missed this cycle -> streak resets
                            snoozedUntilMillis = null,
                            snoozeCount = 0,
                            updatedAt = now,
                        )
                        app.dao.updateTask(rolled)
                        val quietNow = settings.quietHoursEnabled && TimeFormatters.isInsideQuietHours(
                            now, settings.quietHoursStartMinutes, settings.quietHoursEndMinutes,
                        )
                        VigilNotificationHelper.postNagMissedNotification(
                            context = context,
                            task = task,
                            nextExpirationMillis = nextExp,
                            nextWindowStartMillis = nextStart,
                            silent = quietNow,
                        )
                        AlarmScheduler.scheduleTask(context, rolled, settings)
                    } else {
                        val expired = task.copy(
                            nagMissed = true,
                            nextNagAtMillis = null,
                            snoozedUntilMillis = null,
                            updatedAt = now,
                        )
                        app.dao.updateTask(expired)
                        val quietNow = settings.quietHoursEnabled && TimeFormatters.isInsideQuietHours(
                            now, settings.quietHoursStartMinutes, settings.quietHoursEndMinutes,
                        )
                        VigilNotificationHelper.postNagMissedNotification(context, task, null, silent = quietNow)
                        AlarmScheduler.cancelTask(context, task.id, task.preReminderMinutes)
                    }
                    com.example.widget.WidgetUpdater.updateAllWidgets(context)
                    return@launch
                }

                val insideQuietHours = settings.quietHoursEnabled && TimeFormatters.isInsideQuietHours(
                    now, settings.quietHoursStartMinutes, settings.quietHoursEndMinutes,
                )

                if (isPreReminder) {
                    if (task.isNagging || insideQuietHours) return@launch
                    VigilNotificationHelper.postReminderNotification(
                        context = context,
                        task = task,
                        settings = settings,
                        isPreReminder = true,
                        preMinutes = preMinutes,
                    )
                } else {
                    if (task.isNagging && task.nagMissed) return@launch

                    if (task.isNagging) {
                        val wasSnoozed = task.snoozedUntilMillis != null
                        if (insideQuietHours && !wasSnoozed) {
                            // Never interrupt sleep for automatic nagging nudges — defer into daytime hours
                            val deferredNag = TimeFormatters.adjustForQuietHours(
                                candidateMillis = now,
                                nowMillis = now,
                                expirationTimeMillis = task.expirationTimeMillis,
                                quietHoursEnabled = true,
                                quietStartMinutes = settings.quietHoursStartMinutes,
                                quietEndMinutes = settings.quietHoursEndMinutes,
                            )
                            val updated = task.copy(
                                nextNagAtMillis = deferredNag,
                                snoozedUntilMillis = null,
                                updatedAt = now,
                            )
                            app.dao.updateTask(updated)
                            AlarmScheduler.scheduleTask(context, updated, settings)
                            com.example.widget.WidgetUpdater.updateAllWidgets(context)
                            return@launch
                        }

                        val effectiveMode = TimeFormatters.resolveNagDeliveryMode(
                            naggingMode = task.naggingMode,
                            fallbackMode = task.deliveryMode,
                            nowMillis = now,
                            windowStartMillis = task.nagWindowStartMillis,
                            expirationTimeMillis = task.expirationTimeMillis,
                        )
                        when (effectiveMode) {
                            DeliveryMode.FULL_SCREEN_ALARM -> {
                                AlarmRingingService.start(context, task.id, isTest = false)
                            }
                            DeliveryMode.PERSISTENT, DeliveryMode.STANDARD -> {
                                VigilNotificationHelper.postReminderNotification(
                                    context = context,
                                    task = task,
                                    settings = settings,
                                    isPreReminder = false,
                                )
                            }
                        }

                        val effectiveNow = maxOf(now, task.nagWindowStartMillis ?: now)
                        val exp = task.expirationTimeMillis
                        val nextNag = if (task.isEscalatingNagging && effectiveMode == DeliveryMode.FULL_SCREEN_ALARM) {
                            // Avoid repeated alarm spam during the final stretch — fire once (or at most hourly if time remains)
                            val hourLater = now + 60L * 60_000L
                            if (exp != null && hourLater < exp - 10L * 60_000L) {
                                TimeFormatters.adjustForQuietHours(
                                    candidateMillis = hourLater,
                                    nowMillis = now,
                                    expirationTimeMillis = exp,
                                    quietHoursEnabled = settings.quietHoursEnabled,
                                    quietStartMinutes = settings.quietHoursStartMinutes,
                                    quietEndMinutes = settings.quietHoursEndMinutes,
                                )
                            } else {
                                null
                            }
                        } else {
                            TimeFormatters.computeNextNagTriggerMillis(
                                nowMillis = effectiveNow,
                                windowStartMillis = task.nagWindowStartMillis,
                                expirationTimeMillis = exp,
                                recurrence = task.recurrence,
                                recurrenceIntervalDays = task.recurrenceIntervalDays,
                                quietHoursEnabled = settings.quietHoursEnabled,
                                quietStartMinutes = settings.quietHoursStartMinutes,
                                quietEndMinutes = settings.quietHoursEndMinutes,
                            )
                        }
                        val updated = task.copy(
                            nextNagAtMillis = nextNag,
                            snoozedUntilMillis = null,
                            updatedAt = now,
                        )
                        app.dao.updateTask(updated)
                        AlarmScheduler.scheduleTask(context, updated, settings)
                    } else {
                        val isAlarm = task.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM
                        val allowDuringQuiet = !insideQuietHours || (isAlarm && settings.quietHoursAllowAlarms)
                        if (allowDuringQuiet) {
                            when (task.deliveryMode) {
                                DeliveryMode.FULL_SCREEN_ALARM -> {
                                    AlarmRingingService.start(context, task.id, isTest = false)
                                }
                                DeliveryMode.PERSISTENT, DeliveryMode.STANDARD -> {
                                    VigilNotificationHelper.postReminderNotification(
                                        context = context,
                                        task = task,
                                        settings = settings,
                                        isPreReminder = false,
                                    )
                                }
                            }
                        }
                        if (task.isRenotifyOverdue) {
                            AlarmScheduler.scheduleTask(context, task, settings)
                        }
                    }
                    com.example.widget.WidgetUpdater.updateAllWidgets(context)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
