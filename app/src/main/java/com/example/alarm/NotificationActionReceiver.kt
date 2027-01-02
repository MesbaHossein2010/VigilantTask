package com.example.alarm

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.VigilApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val taskId = intent.getLongExtra(VigilNotificationHelper.EXTRA_TASK_ID, -1L)
        val isTest = intent.getBooleanExtra(VigilNotificationHelper.EXTRA_IS_TEST, false)
        val notifId = intent.getIntExtra(VigilNotificationHelper.EXTRA_NOTIF_ID, 0)
        val snoozeMinutes = intent.getIntExtra(VigilNotificationHelper.EXTRA_SNOOZE_MINUTES, 10)
        val app = context.applicationContext as VigilApplication

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                when (intent.action) {
                    VigilNotificationHelper.ACTION_DISMISS -> {
                        if (notifId != 0) nm.cancel(notifId)
                        val isPreDismiss = intent.getBooleanExtra(VigilNotificationHelper.EXTRA_IS_PRE_REMINDER, false)
                        AlarmAudioPlayer.stopReminderSounds()
                        if (!isPreDismiss) {
                            AlarmRingingService.stop(context)
                        }
                        VigilNotificationHelper.refreshActiveNotifications(context)
                        com.example.widget.WidgetUpdater.updateAllWidgets(context)
                        // Never play the celebratory completion chime on Dismiss / Okay.
                    }
                    VigilNotificationHelper.ACTION_ACKNOWLEDGE_REMINDER -> {
                        AlarmAudioPlayer.stopReminderSounds()
                        AlarmRingingService.stop(context)
                        if (notifId != 0) nm.cancel(notifId)
                        if (!isTest && taskId > 0L) {
                            app.repository.acknowledgeReminder(taskId, cancelNotifications = true)
                        } else {
                            VigilNotificationHelper.refreshActiveNotifications(context)
                        }
                        com.example.widget.WidgetUpdater.updateAllWidgets(context)
                        // Never play the celebratory completion chime on Reminders.
                    }
                    VigilNotificationHelper.ACTION_DONE -> {
                        AlarmAudioPlayer.stopReminderSounds()
                        AlarmRingingService.stop(context)
                        if (notifId != 0) nm.cancel(notifId)
                        if (!isTest && taskId > 0L) {
                            app.repository.completeTask(taskId, completed = true)
                            VigilNotificationHelper.cancelTaskNotifications(context, taskId)
                        } else {
                            VigilNotificationHelper.refreshActiveNotifications(context)
                        }
                        AlarmAudioPlayer.playCompletionChimeIfEnabled(context, app.settingsRepository)
                    }
                    VigilNotificationHelper.ACTION_SNOOZE -> {
                        AlarmRingingService.stop(context)
                        if (notifId != 0) nm.cancel(notifId)
                        if (!isTest && taskId > 0L) {
                            app.repository.snoozeTaskByMinutes(taskId, snoozeMinutes)
                        } else {
                            VigilNotificationHelper.refreshActiveNotifications(context)
                        }
                    }
                    VigilNotificationHelper.ACTION_REPOST_CHECK -> {
                        if (taskId <= 0L) return@launch
                        val settings = app.settingsRepository.getSettings()
                        if (!settings.repostOnSwipe) {
                            VigilNotificationHelper.refreshActiveNotifications(context)
                            com.example.widget.WidgetUpdater.updateAllWidgets(context)
                            return@launch
                        }
                        delay(450L)
                        val task = app.dao.getTaskById(taskId) ?: return@launch
                        val now = System.currentTimeMillis()
                        val expired = task.isNagging && (task.nagMissed || (task.expirationTimeMillis != null && now >= task.expirationTimeMillis))
                        val isPre = intent.getBooleanExtra(VigilNotificationHelper.EXTRA_IS_PRE_REMINDER, false)
                        if (isPre) {
                            return@launch
                        }
                        if (!task.isCompleted && !expired) {
                            val preMin = intent.getIntExtra(VigilNotificationHelper.EXTRA_PRE_MINUTES, 0)
                            val modeOverride = intent.getStringExtra(VigilNotificationHelper.EXTRA_DELIVERY_MODE)
                                ?.let { com.example.data.local.DeliveryMode.fromName(it) }
                            VigilNotificationHelper.postReminderNotification(
                                context = context,
                                task = task,
                                settings = settings,
                                isPreReminder = false,
                                preMinutes = preMin,
                                effectiveDeliveryMode = modeOverride,
                                playSound = false,
                            )
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
