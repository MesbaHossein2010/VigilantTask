package com.example.focus

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.VigilApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class FocusEndReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_FOCUS_COMPLETE) return
        val pendingResult = goAsync()
        val app = context.applicationContext as VigilApplication
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val session = app.focusRepository.getSession()
                if (session.isActive) {
                    app.focusRepository.finishSession(completedNaturally = true)
                    FocusNotificationHelper.cancelFocusNotifications(context)
                    FocusNotificationHelper.postFocusCompleteNotification(
                        context = context,
                        label = session.label,
                        durationMinutes = session.durationMinutes,
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_FOCUS_COMPLETE = "com.example.focus.ACTION_FOCUS_COMPLETE"
    }
}
