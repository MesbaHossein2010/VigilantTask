package com.example.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.VigilApplication
import com.example.data.local.DeliveryMode
import com.example.data.local.RecurrenceType
import com.example.util.NagCurveHelper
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
                        val oldStart = task.nagWindowStartMillis ?: task.createdAt
                        val shiftedCustom = if (task.customNagScheduleJson.isNotBlank()) {
                            NagCurveHelper.shiftCustomSchedule(task.customNagScheduleJson, nextStart - oldStart)
                        } else {
                            ""
                        }
                        val baseRolled = task.copy(
                            nagWindowStartMillis = nextStart,
                            expirationTimeMillis = nextExp,
                            customNagScheduleJson = shiftedCustom,
                            nagNextIndex = 0,
                            nagMissed = false,
                            streakCount = 0, // Missed this cycle -> streak resets
                            snoozedUntilMillis = null,
                            snoozeCount = 0,
                            updatedAt = now,
                        )
                        val nextStep = NagCurveHelper.nextStepForTask(baseRolled, now, settings)
                        val rolled = baseRolled.copy(
                            nextNagAtMillis = nextStep?.triggerAtMillis,
                            nagNextIndex = nextStep?.index ?: 0,
                        )
                        app.dao.updateTask(rolled)
                        VigilNotificationHelper.postNagMissedNotification(
                            context = context,
                            task = task,
                            nextExpirationMillis = nextExp,
                            nextWindowStartMillis = nextStart,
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
                        VigilNotificationHelper.postNagMissedNotification(context, task, null)
                        AlarmScheduler.cancelTask(context, task.id, task.preReminderMinutes)
                    }
                    com.example.widget.WidgetUpdater.updateAllWidgets(context)
                    return@launch
                }

                if (isPreReminder) {
                    if (task.isNagging) return@launch
                    VigilNotificationHelper.postReminderNotification(
                        context = context,
                        task = task,
                        settings = settings,
                        isPreReminder = true,
                        preMinutes = preMinutes,
                    )
                } else {
                    if (task.isNagging && task.nagMissed) return@launch
                    val effectiveMode = if (task.isNagging) {
                        intent.getStringExtra(VigilNotificationHelper.EXTRA_DELIVERY_MODE)
                            ?.let { DeliveryMode.fromName(it) }
                            ?: NagCurveHelper.deliveryModeForTask(task, task.nagNextIndex)
                    } else {
                        task.deliveryMode
                    }
                    when (effectiveMode) {
                        DeliveryMode.FULL_SCREEN_ALARM -> {
                            AlarmRingingService.start(
                                context = context,
                                taskId = task.id,
                                isTest = false,
                                nagStepNumber = if (task.isNagging) task.nagNextIndex + 1 else 0,
                                initialTitle = task.title,
                                initialIsNagging = task.isNagging,
                                initialIsReminder = task.isReminder,
                                initialSnoozeMinutes = settings.defaultSnoozeMinutes,
                            )
                        }
                        DeliveryMode.PERSISTENT, DeliveryMode.STANDARD -> {
                            val stageSubtitle = if (task.isNagging) {
                                val totalForTask = NagCurveHelper.totalCountForTask(task)
                                val stepNum = (task.nagNextIndex + 1).coerceAtMost(totalForTask)
                                val baseCopy = TimeFormatters.nagNotificationCopy(now, task.nagWindowStartMillis, task.expirationTimeMillis)
                                "#$stepNum/$totalForTask · $baseCopy"
                            } else {
                                null
                            }
                            VigilNotificationHelper.postReminderNotification(
                                context = context,
                                task = task,
                                settings = settings,
                                isPreReminder = false,
                                customSubtitle = stageSubtitle,
                                effectiveDeliveryMode = effectiveMode,
                            )
                        }
                    }
                    if (task.isNagging) {
                        val advanced = task.copy(nagNextIndex = task.nagNextIndex + 1)
                        val nextStep = NagCurveHelper.nextStepForTask(advanced, now, settings)
                        val updated = advanced.copy(
                            nextNagAtMillis = nextStep?.triggerAtMillis,
                            nagNextIndex = nextStep?.index ?: advanced.nagNextIndex,
                            snoozedUntilMillis = null,
                            updatedAt = now,
                        )
                        app.dao.updateTask(updated)
                        AlarmScheduler.scheduleTask(context, updated, settings)
                    } else if (!task.isReminder && task.isRenotifyOverdue) {
                        AlarmScheduler.scheduleTask(context, task, settings)
                    }
                    com.example.widget.WidgetUpdater.updateAllWidgets(context)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
