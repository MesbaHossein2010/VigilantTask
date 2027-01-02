package com.example.alarm

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.content.ContextCompat
import com.example.VigilApplication
import com.example.data.local.AlarmSettings
import com.example.data.local.TaskEntity
import com.example.data.local.TimeoutAction
import com.example.data.local.VigilSoundCatalog
import com.example.util.TimeFormatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class RingingAlarmState(
    val taskId: Long,
    val title: String,
    val notes: String,
    val listName: String,
    val priorityLevel: Int,
    val soundLabel: String,
    val snoozeCount: Int,
    val dueLabel: String,
    val subtasksPreview: List<String>,
    val isTest: Boolean,
    val startedAtMillis: Long,
    val elapsedSeconds: Int,
    val timeoutSeconds: Int,
    val dismissModeName: String,
    val snoozePresets: List<Int>,
    val defaultSnoozeMinutes: Int,
    val keepScreenOn: Boolean,
    val strictAlarmGuard: Boolean,
    val pinScreenOnAlarm: Boolean,
    val isNagging: Boolean = false,
    val nagProgressLabel: String = "",
    val isReminder: Boolean = false,
)

class AlarmRingingService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaPlayer: MediaPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var screenWakeLock: PowerManager.WakeLock? = null
    private var vibrator: Vibrator? = null
    private var fadeJob: Job? = null
    private var tickerJob: Job? = null
    private var activeTaskId: Long = -1L
    private var activeIsTest: Boolean = false
    private var currentSettings: AlarmSettings = AlarmSettings()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopAlarmAndService()
                return START_NOT_STICKY
            }
            ACTION_RESURFACE -> {
                resurfaceAlarmScreen()
                return START_STICKY
            }
            ACTION_START_ALARM, null -> {
                val taskId = intent?.getLongExtra(VigilNotificationHelper.EXTRA_TASK_ID, -1L) ?: -1L
                val isTest = intent?.getBooleanExtra(VigilNotificationHelper.EXTRA_IS_TEST, false) ?: false
                val nagStepNumber = intent?.getIntExtra(EXTRA_NAG_STEP, 0) ?: 0
                val initialTitle = intent?.getStringExtra(EXTRA_INITIAL_TITLE)
                val initialIsNagging = intent?.getBooleanExtra(EXTRA_INITIAL_IS_NAGGING, false) ?: false
                val initialIsReminder = intent?.getBooleanExtra(EXTRA_INITIAL_IS_REMINDER, false) ?: false
                val initialSnoozeMinutes = intent?.getIntExtra(EXTRA_INITIAL_SNOOZE_MINUTES, 10) ?: 10
                startAlarm(
                    taskId = taskId,
                    isTest = isTest,
                    nagStepNumber = nagStepNumber,
                    initialTitle = initialTitle,
                    initialIsNagging = initialIsNagging,
                    initialIsReminder = initialIsReminder,
                    initialSnoozeMinutes = initialSnoozeMinutes,
                )
            }
        }
        return START_STICKY
    }

    private fun startAlarm(
        taskId: Long,
        isTest: Boolean,
        nagStepNumber: Int = 0,
        initialTitle: String? = null,
        initialIsNagging: Boolean = false,
        initialIsReminder: Boolean = false,
        initialSnoozeMinutes: Int = 10,
    ) {
        activeTaskId = taskId
        activeIsTest = isTest
        AlarmAudioPlayer.stop()
        AlarmAudioPlayer.stopReminderSounds()

        val app = application as VigilApplication
        val canFsi = VigilNotificationHelper.canUseFullScreenIntent(this)
        if (!canFsi) {
            com.example.util.VigilDiagnostics.warn(
                "AlarmRingingService",
                "Full-screen intent permission denied on Android 14+; alarm may stay in shade until unlocked (taskId=$taskId, isTest=$isTest).",
            )
        }

        // Mark service active AND populate a bootstrap state synchronously BEFORE calling startForeground()
        // so AlarmActivity can render instantly on cold wake-up instead of seeing null and finishing itself.
        val resolvedInitialTitle = initialTitle?.takeIf { it.isNotBlank() }
            ?: if (isTest) "Vigil Priority Alarm Test" else "Priority Task Alarm"
        val startedAtBoot = System.currentTimeMillis()
        _isServiceActive.value = true
        _ringingState.value = RingingAlarmState(
            taskId = taskId,
            title = resolvedInitialTitle,
            notes = if (isTest) "Your full-screen alarm is ringing." else "",
            listName = "Vigil",
            priorityLevel = 3,
            soundLabel = "Alarm",
            snoozeCount = 0,
            dueLabel = TimeFormatters.formatClockTime(startedAtBoot),
            subtasksPreview = emptyList(),
            isTest = isTest,
            startedAtMillis = startedAtBoot,
            elapsedSeconds = 0,
            timeoutSeconds = 120,
            dismissModeName = "SLIDE",
            snoozePresets = listOf(5, 10, 15, 30),
            defaultSnoozeMinutes = initialSnoozeMinutes,
            keepScreenOn = true,
            strictAlarmGuard = true,
            pinScreenOnAlarm = false,
            isNagging = initialIsNagging,
            nagProgressLabel = if (initialIsNagging && nagStepNumber > 0) "NAGGING #$nagStepNumber" else "",
            isReminder = initialIsReminder,
        )

        // Immediately enter foreground with real title (when provided by AlarmReceiver) so Android's
        // full-screen intent launches cleanly on the first call without getting clobbered by a placeholder update.
        val hasInitialMetadata = !initialTitle.isNullOrBlank()
        val initialNotif = VigilNotificationHelper.buildRingingAlarmNotification(
            context = this,
            taskId = taskId,
            title = resolvedInitialTitle,
            subtitle = when {
                initialIsReminder -> "Reminder · Tap Got it"
                initialIsNagging -> "Tap Okay or Done"
                else -> "Waking screen · Manual dismissal required"
            },
            isTest = isTest,
            defaultSnoozeMinutes = initialSnoozeMinutes,
            isNagging = initialIsNagging,
            isReminder = initialIsReminder,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                initialNotif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
        } else {
            startForeground(NOTIFICATION_ID, initialNotif)
        }

        acquireWakeLock()

        scope.launch {
            val settings = app.settingsRepository.getSettings()
            currentSettings = settings

            val details = if (taskId > 0L) app.dao.getTaskWithDetails(taskId) else null
            val task = details?.task
            val listName = task?.let { app.dao.getListById(it.listId)?.name } ?: "Vigil"

            val title = if (isTest && task == null) "Vigil Priority Alarm Test" else (task?.title ?: "Scheduled Task")
            val notes = if (isTest && task == null) "Your full-screen alarm, audio fade-in, vibration, and custom snooze are working properly." else (task?.notes ?: "")
            val soundKey = task?.soundKey ?: settings.defaultAlarmSoundKey
            val customUri = task?.customSoundUri
            val soundLabel = VigilSoundCatalog.displayLabel(soundKey, customUri, task?.customSoundLabel)
            val volumePercent = (task?.alarmVolumePercent ?: 60).coerceIn(5, 100)
            val timeoutSec = task?.customAlarmTimeoutSec ?: settings.alarmTimeoutSeconds
            val dismissMode = task?.customDismissModeName ?: settings.dismissMode.name
            val startedAt = System.currentTimeMillis()

            // Test Alarm always mirrors full real alarm lockdown so users can verify lock behavior
            val effectiveStrictGuard = if (isTest) true else settings.strictAlarmGuard
            val effectivePinScreen = settings.pinScreenOnAlarm

            val state = RingingAlarmState(
                taskId = taskId,
                title = title,
                notes = notes,
                listName = listName,
                priorityLevel = task?.priorityLevel ?: 3,
                soundLabel = soundLabel,
                snoozeCount = task?.snoozeCount ?: 0,
                dueLabel = if (isTest && task == null) {
                    "Test · ${TimeFormatters.formatClockTime(startedAt)}"
                } else {
                    TimeFormatters.formatDueSummary(task?.dueTimeMillis, task?.hasExactTime ?: true, task?.snoozedUntilMillis)
                },
                subtasksPreview = details?.subtasks?.filter { !it.isCompleted }?.map { it.title }?.take(4) ?: emptyList(),
                isTest = isTest,
                startedAtMillis = startedAt,
                elapsedSeconds = 0,
                timeoutSeconds = timeoutSec,
                dismissModeName = dismissMode,
                snoozePresets = settings.snoozePresets,
                defaultSnoozeMinutes = settings.defaultSnoozeMinutes,
                keepScreenOn = settings.keepScreenOn,
                strictAlarmGuard = effectiveStrictGuard,
                pinScreenOnAlarm = effectivePinScreen,
                isNagging = task?.isNagging == true,
                nagProgressLabel = if (task?.isNagging == true) {
                    val stepNum = if (nagStepNumber > 0) {
                        nagStepNumber.coerceIn(1, task.nagTotalCount)
                    } else {
                        task.nagNextIndex.coerceIn(1, task.nagTotalCount)
                    }
                    "NAGGING #$stepNum/${task.nagTotalCount}"
                } else {
                    ""
                },
                isReminder = task?.isReminder == true,
            )
            _ringingState.value = state
            com.example.guard.VigilGuardBridge.setAlarmRinging(
                this@AlarmRingingService,
                active = true,
                strict = effectiveStrictGuard,
            )

            // Only re-notify if we launched with placeholder metadata so we don't clobber an in-flight full-screen launch.
            if (!hasInitialMetadata || initialTitle != title || initialSnoozeMinutes != settings.defaultSnoozeMinutes ||
                initialIsNagging != (task?.isNagging == true) || initialIsReminder != (task?.isReminder == true)
            ) {
                val realNotif = VigilNotificationHelper.buildRingingAlarmNotification(
                    context = this@AlarmRingingService,
                    taskId = taskId,
                    title = title,
                    subtitle = "$listName · $soundLabel · Tap to open",
                    isTest = isTest,
                    defaultSnoozeMinutes = settings.defaultSnoozeMinutes,
                    isNagging = task?.isNagging == true,
                    isReminder = task?.isReminder == true,
                )
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
                nm.notify(NOTIFICATION_ID, realNotif)
            }

            // Direct launch fallback for unlocked/active screens or OEM ROMs that honor alarm-clock BAL exemptions.
            val activityIntent = Intent(this@AlarmRingingService, AlarmActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_NO_USER_ACTION
                putExtra(VigilNotificationHelper.EXTRA_TASK_ID, taskId)
                putExtra(VigilNotificationHelper.EXTRA_TITLE, title)
                putExtra(VigilNotificationHelper.EXTRA_IS_TEST, isTest)
            }
            runCatching { startActivity(activityIntent) }.onFailure { err ->
                com.example.util.VigilDiagnostics.warn(
                    "AlarmRingingService",
                    "Direct startActivity fallback blocked/failed: ${err.javaClass.simpleName}: ${err.message}",
                )
            }

            startAudio(soundKey, customUri, settings, volumePercent)
            if (settings.vibrationEnabled) {
                startVibration(settings.vibrationPattern.timings)
            }

            startTicker(timeoutSec, settings, task, isTest)
        }
    }

    private fun startAudio(soundKey: String, customUri: String?, settings: AlarmSettings, volumePercent: Int) {
        stopAudio()
        val uri = VigilSoundCatalog.resolveTaskSoundUri(this, soundKey, customUri)
        val usage = if (settings.overrideSilentMode) {
            AudioAttributes.USAGE_ALARM
        } else {
            AudioAttributes.USAGE_NOTIFICATION_EVENT
        }

        // Check if ringtone volume is audible if not overriding silent
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (!settings.overrideSilentMode && audioManager.ringerMode == AudioManager.RINGER_MODE_SILENT) {
            return
        }

        val targetGain = AlarmAudioPlayer.volumeGain(volumePercent)

        runCatching {
            val fadeSec = settings.fadeInSeconds.coerceAtLeast(0)
            val initialGain = if (fadeSec > 0) (targetGain * 0.12f).coerceAtLeast(0.002f) else targetGain
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(usage)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(this@AlarmRingingService, uri)
                isLooping = true
                setVolume(initialGain, initialGain)
                prepare()
                start()
            }
            mediaPlayer = mp

            if (fadeSec > 0) {
                fadeJob = scope.launch {
                    val steps = (fadeSec * 2).coerceAtLeast(1)
                    val stepDelay = (fadeSec * 1000L) / steps
                    for (i in 1..steps) {
                        if (!isActive) break
                        delay(stepDelay)
                        val vol = (initialGain + ((targetGain - initialGain) * i / steps)).coerceIn(0f, targetGain)
                        runCatching { mediaPlayer?.setVolume(vol, vol) }
                    }
                }
            }
        }.onFailure {
            // Fallback to built-in siren pulse at the SAME safe configured volume
            runCatching {
                val fallback = VigilSoundCatalog.byKey("siren_pulse").resolveUri(this)
                mediaPlayer = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    setDataSource(this@AlarmRingingService, fallback)
                    isLooping = true
                    setVolume(targetGain, targetGain)
                    prepare()
                    start()
                }
            }
        }
    }

    private fun startVibration(timings: LongArray) {
        stopVibration()
        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vm.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createWaveform(timings, 0))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(timings, 0)
            }
        }
    }

    private fun startTicker(
        timeoutSec: Int,
        settings: AlarmSettings,
        task: TaskEntity?,
        isTest: Boolean,
    ) {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            var elapsed = 0
            while (isActive) {
                delay(1000L)
                elapsed++
                _ringingState.value = _ringingState.value?.copy(elapsedSeconds = elapsed)

                if (timeoutSec > 0 && elapsed >= timeoutSec) {
                    handleTimeout(settings, task, isTest)
                    break
                }
            }
        }
    }

    private suspend fun handleTimeout(
        settings: AlarmSettings,
        task: TaskEntity?,
        isTest: Boolean,
    ) {
        if (isTest || task == null) {
            stopAlarmAndService()
            return
        }
        if (task.isNagging) {
            // Leave the nagging curve schedule untouched; keep a pinned notification with Okay + Done.
            VigilNotificationHelper.postReminderNotification(
                context = this,
                task = task,
                settings = settings,
                isPreReminder = false,
                customSubtitle = "Alarm silenced · Tap Okay (wait for next) or Done",
                effectiveDeliveryMode = com.example.data.local.DeliveryMode.PERSISTENT,
                playSound = false,
            )
            stopAlarmAndService()
            return
        }
        if (task.isReminder) {
            VigilNotificationHelper.postReminderNotification(
                context = this,
                task = task,
                settings = settings,
                isPreReminder = false,
                customSubtitle = "Reminder silenced · Tap Got it",
                effectiveDeliveryMode = com.example.data.local.DeliveryMode.PERSISTENT,
                playSound = false,
            )
            stopAlarmAndService()
            return
        }
        val app = application as VigilApplication
        when (settings.timeoutAction) {
            TimeoutAction.AUTO_SNOOZE -> {
                if (task.snoozeCount < settings.maxAutoSnoozes) {
                    app.repository.snoozeTaskByMinutes(task.id, settings.defaultSnoozeMinutes)
                    val until = System.currentTimeMillis() + settings.defaultSnoozeMinutes * 60_000L
                    VigilNotificationHelper.postReminderNotification(
                        context = this,
                        task = task.copy(snoozedUntilMillis = until, snoozeCount = task.snoozeCount + 1),
                        settings = settings,
                        isPreReminder = false,
                        customSubtitle = "Auto-snoozed until ${TimeFormatters.formatClockTime(until)} (${task.snoozeCount + 1}/${settings.maxAutoSnoozes})",
                        playSound = false,
                    )
                } else {
                    VigilNotificationHelper.postReminderNotification(
                        context = this,
                        task = task,
                        settings = settings,
                        isPreReminder = false,
                        customSubtitle = "Missed alarm · Tap Done or Reschedule",
                        playSound = false,
                    )
                }
            }
            TimeoutAction.STOP_KEEP_PERSISTENT -> {
                VigilNotificationHelper.postReminderNotification(
                    context = this,
                    task = task,
                    settings = settings,
                    isPreReminder = false,
                    customSubtitle = "Alarm silenced · Still awaiting your action",
                    playSound = false,
                )
            }
            TimeoutAction.REPEAT_SOON -> {
                app.repository.snoozeTaskByMinutes(task.id, 2)
                val until = System.currentTimeMillis() + 2 * 60_000L
                VigilNotificationHelper.postReminderNotification(
                    context = this,
                    task = task.copy(snoozedUntilMillis = until),
                    settings = settings,
                    isPreReminder = false,
                    customSubtitle = "Will re-alert at ${TimeFormatters.formatClockTime(until)}",
                    playSound = false,
                )
            }
        }
        stopAlarmAndService()
    }

    @Suppress("DEPRECATION")
    private fun acquireWakeLock() {
        releaseWakeLock()
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "vigil:alarm_wake_lock").apply {
            acquire(15 * 60 * 1000L) // Safe 15-minute ceiling
        }
        // Briefly wake a sleeping display so stubborn OEM lock screens actually light up for the alarm.
        if (!pm.isInteractive) {
            runCatching {
                screenWakeLock = pm.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK or
                        PowerManager.ACQUIRE_CAUSES_WAKEUP or
                        PowerManager.ON_AFTER_RELEASE,
                    "vigil:alarm_screen_wake",
                ).apply {
                    acquire(15_000L)
                }
            }
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (screenWakeLock?.isHeld == true) screenWakeLock?.release()
        }
        screenWakeLock = null
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    private fun stopAudio() {
        fadeJob?.cancel()
        fadeJob = null
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
    }

    private fun stopVibration() {
        runCatching { vibrator?.cancel() }
        vibrator = null
    }

    private fun stopAlarmAndService() {
        tickerJob?.cancel()
        tickerJob = null
        stopAudio()
        stopVibration()
        releaseWakeLock()
        _isServiceActive.value = false
        _ringingState.value = null
        com.example.guard.VigilGuardBridge.setAlarmRinging(this, active = false, strict = false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun resurfaceAlarmScreen() {
        val state = _ringingState.value ?: return
        if (!state.strictAlarmGuard) return
        scope.launch {
            delay(180L)
            val current = _ringingState.value ?: return@launch
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            val notif = VigilNotificationHelper.buildRingingAlarmNotification(
                context = this@AlarmRingingService,
                taskId = current.taskId,
                title = current.title,
                subtitle = when {
                    current.isReminder -> "Still ringing · Tap Got it or Snooze"
                    current.isNagging -> "Still ringing · Tap Okay or Done"
                    else -> "Still ringing · Must Snooze, Complete, or Dismiss"
                },
                isTest = current.isTest,
                defaultSnoozeMinutes = current.defaultSnoozeMinutes,
                isNagging = current.isNagging,
                isReminder = current.isReminder,
            )
            nm.notify(NOTIFICATION_ID, notif)
            val activityIntent = Intent(this@AlarmRingingService, AlarmActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(VigilNotificationHelper.EXTRA_TASK_ID, current.taskId)
                putExtra(VigilNotificationHelper.EXTRA_TITLE, current.title)
                putExtra(VigilNotificationHelper.EXTRA_IS_TEST, current.isTest)
            }
            runCatching { startActivity(activityIntent) }
        }
    }

    override fun onDestroy() {
        tickerJob?.cancel()
        stopAudio()
        stopVibration()
        releaseWakeLock()
        _isServiceActive.value = false
        _ringingState.value = null
        com.example.guard.VigilGuardBridge.setAlarmRinging(this, active = false, strict = false)
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val NOTIFICATION_ID = 9001
        const val ACTION_START_ALARM = "com.example.alarm.ACTION_START_ALARM"
        const val ACTION_RESURFACE = "com.example.alarm.ACTION_RESURFACE"
        const val ACTION_STOP = "com.example.alarm.ACTION_STOP"
        const val EXTRA_NAG_STEP = "extra_nag_step"
        const val EXTRA_INITIAL_TITLE = "extra_initial_title"
        const val EXTRA_INITIAL_IS_NAGGING = "extra_initial_is_nagging"
        const val EXTRA_INITIAL_IS_REMINDER = "extra_initial_is_reminder"
        const val EXTRA_INITIAL_SNOOZE_MINUTES = "extra_initial_snooze_minutes"

        private val _isServiceActive = MutableStateFlow(false)
        val isServiceActive: StateFlow<Boolean> = _isServiceActive.asStateFlow()

        private val _ringingState = MutableStateFlow<RingingAlarmState?>(null)
        val ringingState: StateFlow<RingingAlarmState?> = _ringingState.asStateFlow()

        fun start(
            context: Context,
            taskId: Long,
            isTest: Boolean = false,
            nagStepNumber: Int = 0,
            initialTitle: String? = null,
            initialIsNagging: Boolean = false,
            initialIsReminder: Boolean = false,
            initialSnoozeMinutes: Int = 10,
        ) {
            val intent = Intent(context, AlarmRingingService::class.java).apply {
                action = ACTION_START_ALARM
                putExtra(VigilNotificationHelper.EXTRA_TASK_ID, taskId)
                putExtra(VigilNotificationHelper.EXTRA_IS_TEST, isTest)
                if (nagStepNumber > 0) putExtra(EXTRA_NAG_STEP, nagStepNumber)
                if (!initialTitle.isNullOrBlank()) putExtra(EXTRA_INITIAL_TITLE, initialTitle)
                putExtra(EXTRA_INITIAL_IS_NAGGING, initialIsNagging)
                putExtra(EXTRA_INITIAL_IS_REMINDER, initialIsReminder)
                putExtra(EXTRA_INITIAL_SNOOZE_MINUTES, initialSnoozeMinutes)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun resurface(context: Context) {
            val intent = Intent(context, AlarmRingingService::class.java).apply {
                action = ACTION_RESURFACE
            }
            runCatching { context.startService(intent) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, AlarmRingingService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
