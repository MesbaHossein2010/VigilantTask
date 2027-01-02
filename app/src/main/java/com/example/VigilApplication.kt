package com.example

import android.app.Application
import com.example.alarm.VigilNotificationHelper
import com.example.data.local.LocalPreviewSeeder
import com.example.data.local.VigilDatabase
import com.example.data.preferences.FocusRepository
import com.example.data.preferences.SettingsRepository
import com.example.data.repository.TaskRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class VigilApplication : Application() {
    val database: VigilDatabase by lazy { VigilDatabase.getInstance(this) }
    val dao by lazy { database.vigilDao() }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(this) }
    val focusRepository: FocusRepository by lazy { FocusRepository(this) }
    val repository: TaskRepository by lazy { TaskRepository(this, dao, settingsRepository) }
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        com.example.util.VigilDiagnostics.init(this)
        VigilNotificationHelper.ensureBaseChannels(this)
        com.example.util.UpdateNotifier.schedulePeriodicCheck(this)
        appScope.launch {
            LocalPreviewSeeder.seedIfEnabled(this@VigilApplication, dao)
        }
    }
}
