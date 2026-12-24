package com.example.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.VigilApplication
import com.example.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (
            action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            val pendingResult = goAsync()
            val app = context.applicationContext as VigilApplication
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val appSettings = app.settingsRepository.getSettings()
                    AlarmScheduler.rescheduleAll(context, app.dao, appSettings.defaultNagResetHour)
                    val focus = app.focusRepository.getSession()
                    if (focus.isActive) {
                        val now = System.currentTimeMillis()
                        if (focus.endTimeMillis > now) {
                            com.example.guard.VigilGuardBridge.syncFocusSession(context, focus)
                            com.example.focus.FocusNotificationHelper.scheduleFocusEnd(context, focus.endTimeMillis)
                            com.example.focus.FocusNotificationHelper.postOngoingFocusNotification(context, focus)
                        } else {
                            app.focusRepository.finishSession(completedNaturally = true)
                            com.example.focus.FocusNotificationHelper.cancelFocusNotifications(context)
                            com.example.focus.FocusNotificationHelper.postFocusCompleteNotification(
                                context,
                                focus.label,
                                focus.durationMinutes,
                            )
                        }
                    } else {
                        com.example.guard.VigilGuardBridge.clearFocusSession(context)
                    }
                    WidgetUpdater.updateAllWidgets(context)
                    if (appSettings.autoCheckUpdatesEnabled) {
                        com.example.util.UpdateNotifier.schedulePeriodicCheck(context)
                    } else {
                        com.example.util.UpdateNotifier.cancelPeriodicCheck(context)
                    }
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}
