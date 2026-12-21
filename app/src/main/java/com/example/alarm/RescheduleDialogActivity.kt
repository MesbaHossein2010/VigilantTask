package com.example.alarm

import android.app.NotificationManager
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import com.example.VigilApplication
import com.example.ui.theme.VigilTheme
import com.example.util.TimeFormatters
import kotlinx.coroutines.launch

/**
 * Lightweight translucent dialog activity launched from persistent notification
 * "Reschedule" action buttons so users can pick "How many minutes from now?"
 * without leaving whatever app they're currently using.
 */
class RescheduleDialogActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val taskId = intent.getLongExtra(VigilNotificationHelper.EXTRA_TASK_ID, -1L)
        val title = intent.getStringExtra(VigilNotificationHelper.EXTRA_TITLE) ?: "Reschedule task"
        val isTest = intent.getBooleanExtra(VigilNotificationHelper.EXTRA_IS_TEST, false)
        val notifId = intent.getIntExtra(VigilNotificationHelper.EXTRA_NOTIF_ID, 0)
        val app = application as VigilApplication

        setContent {
            VigilTheme(darkTheme = true, dynamicColor = false) {
                CustomMinutesSnoozeDialog(
                    initialMinutes = 15,
                    title = title,
                    onConfirm = { minutes ->
                        lifecycleScope.launch {
                            AlarmRingingService.stop(this@RescheduleDialogActivity)
                            if (notifId != 0) {
                                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                                nm.cancel(notifId)
                            }
                            if (!isTest && taskId > 0L) {
                                val newTrigger = app.repository.snoozeTaskByMinutes(taskId, minutes)
                                if (newTrigger != null) {
                                    Toast.makeText(
                                        this@RescheduleDialogActivity,
                                        "Rescheduled for ${TimeFormatters.formatClockTime(newTrigger)}",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            } else {
                                Toast.makeText(
                                    this@RescheduleDialogActivity,
                                    "Test alert rescheduled +${minutes}m",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                            finish()
                        }
                    },
                    onDismiss = { finish() },
                )
            }
        }
    }
}
