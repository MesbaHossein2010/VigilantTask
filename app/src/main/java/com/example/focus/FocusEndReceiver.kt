package com.example.focus

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import com.example.VigilApplication
import com.example.guard.VigilGuardAccessibilityService
import com.example.guard.VigilGuardBridge
import com.example.util.VigilDiagnostics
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
                    VigilGuardBridge.clearFocusSession(context)
                    VigilGuardAccessibilityService.onFocusSessionStopped()
                    FocusNotificationHelper.cancelFocusNotifications(context)

                    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                    if (pm != null && !pm.isInteractive) {
                        @Suppress("DEPRECATION")
                        val wakeLock = pm.newWakeLock(
                            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                            "vigil:focus_complete_wakeup",
                        )
                        runCatching { wakeLock.acquire(15_000L) }
                    }

                    FocusNotificationHelper.postFocusCompleteNotification(
                        context = context,
                        label = session.label,
                        durationMinutes = session.durationMinutes,
                        useFullScreenIntent = true,
                    )

                    runCatching {
                        context.startActivity(
                            FocusNotificationHelper.buildFocusCompleteIntent(
                                context = context,
                                label = session.label,
                                durationMinutes = session.durationMinutes,
                            )
                        )
                    }.onFailure { err ->
                        VigilDiagnostics.warn(
                            "FocusEndReceiver",
                            "Direct Focus complete activity launch blocked (relying on full-screen notification): ${err.message}",
                        )
                    }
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
