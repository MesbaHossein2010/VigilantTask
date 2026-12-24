package com.example.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.VigilApplication
import com.example.data.local.DeliveryMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val taskId = intent.getLongExtra(VigilNotificationHelper.EXTRA_TASK_ID, -1L)
        val isPreReminder = intent.getBooleanExtra(VigilNotificationHelper.EXTRA_IS_PRE_REMINDER, false)
        val preMinutes = intent.getIntExtra(VigilNotificationHelper.EXTRA_PRE_MINUTES, 0)
        val app = context.applicationContext as VigilApplication

        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (taskId <= 0L) return@launch
                val task = app.dao.getTaskById(taskId) ?: return@launch
                if (task.isCompleted) return@launch
                val now = System.currentTimeMillis()
                if (task.expirationTimeMillis != null && now > task.expirationTimeMillis) return@launch
                val settings = app.settingsRepository.getSettings()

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
                    if (task.isNagging || task.isRenotifyOverdue) {
                        AlarmScheduler.scheduleTask(context, task, settings.defaultNagResetHour)
                    }
                    com.example.widget.WidgetUpdater.updateAllWidgets(context)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
