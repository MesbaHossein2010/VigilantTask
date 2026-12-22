package com.example.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class UpdateCheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != UpdateNotifier.ACTION_CHECK_UPDATES) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                UpdateNotifier.checkAndNotifyInBackground(context)
            } finally {
                pending.finish()
            }
        }
    }
}
