package com.example.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.VigilApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class UpdateActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != UpdateNotifier.ACTION_REMIND_LATER && action != UpdateNotifier.ACTION_NEVER_SHOW) return

        val releaseKey = intent.getStringExtra(UpdateNotifier.EXTRA_RELEASE_KEY).orEmpty()
        UpdateNotifier.cancelNotification(context)

        val pending = goAsync()
        val app = context.applicationContext as VigilApplication
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (action) {
                    UpdateNotifier.ACTION_REMIND_LATER -> {
                        val nextPromptAt = System.currentTimeMillis() + UpdateNotifier.REMIND_LATER_MILLIS
                        app.settingsRepository.update {
                            it.copy(
                                updateRemindAfterMillis = nextPromptAt,
                                updateLastNotifiedVersionKey = "",
                            )
                        }
                    }
                    UpdateNotifier.ACTION_NEVER_SHOW -> {
                        if (releaseKey.isNotBlank()) {
                            app.settingsRepository.update {
                                it.copy(
                                    updateIgnoredVersionKey = releaseKey,
                                    updateRemindAfterMillis = 0L,
                                )
                            }
                        }
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
