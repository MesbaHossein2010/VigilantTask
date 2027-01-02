package com.example.alarm

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.AlarmSettings
import com.example.data.local.DeliveryMode
import com.example.data.local.TaskEntity
import com.example.data.local.VigilSoundCatalog
import com.example.util.NagCurveHelper
import com.example.util.TimeFormatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

object VigilNotificationHelper {
    const val CHANNEL_ALARM_ID = "vigil_full_screen_alarms_v1"
    const val CHANNEL_GENERAL_ID = "vigil_general_reminders_v1"
    const val CHANNEL_SILENT_REMINDERS_ID = "vigil_custom_volume_reminders_v1"
    const val CHANNEL_PRE_PREFIX = "vigil_sound_channel_"

    const val EXTRA_TASK_ID = "extra_task_id"
    const val EXTRA_IS_PRE_REMINDER = "extra_is_pre_reminder"
    const val EXTRA_PRE_MINUTES = "extra_pre_minutes"
    const val EXTRA_IS_TEST = "extra_is_test"
    const val EXTRA_SNOOZE_MINUTES = "extra_snooze_minutes"
    const val EXTRA_TITLE = "extra_title"
    const val EXTRA_SOUND_KEY = "extra_sound_key"
    const val EXTRA_CUSTOM_URI = "extra_custom_uri"
    const val EXTRA_NOTIF_ID = "extra_notif_id"
    const val EXTRA_DELIVERY_MODE = "extra_delivery_mode"
    const val EXTRA_DUE_TIME = "extra_due_time"
    const val EXTRA_IS_REMINDER = "extra_is_reminder"

    const val ACTION_DONE = "com.example.alarm.ACTION_DONE"
    const val ACTION_SNOOZE = "com.example.alarm.ACTION_SNOOZE"
    const val ACTION_DISMISS = "com.example.alarm.ACTION_DISMISS"
    const val ACTION_ACKNOWLEDGE_REMINDER = "com.example.alarm.ACTION_ACKNOWLEDGE_REMINDER"
    const val ACTION_REPOST_CHECK = "com.example.alarm.ACTION_REPOST_CHECK"
    const val ACTION_FIRE_MAIN = "com.example.alarm.ACTION_FIRE_MAIN"
    const val ACTION_FIRE_PRE = "com.example.alarm.ACTION_FIRE_PRE"
    const val ACTION_FIRE_EXPIRE = "com.example.alarm.ACTION_FIRE_EXPIRE"

    private val _activeNotifiedTaskIds = MutableStateFlow<Set<Long>>(emptySet())
    val activeNotifiedTaskIds: StateFlow<Set<Long>> = _activeNotifiedTaskIds.asStateFlow()

    fun getActiveNotifiedTaskIds(context: Context): Set<Long> {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val activeIds = runCatching {
            nm.activeNotifications
                .asSequence()
                .filter { sbn ->
                    !sbn.notification.extras.getBoolean(EXTRA_IS_PRE_REMINDER, false) &&
                        !sbn.notification.extras.getBoolean(EXTRA_IS_TEST, false)
                }
                .mapNotNull { sbn ->
                    val tid = sbn.notification.extras.getLong(EXTRA_TASK_ID, -1L)
                    tid.takeIf { it > 0L }
                }
                .toSet()
        }.getOrDefault(emptySet())
        _activeNotifiedTaskIds.value = activeIds
        return activeIds
    }

    fun refreshActiveNotifications(context: Context) {
        getActiveNotifiedTaskIds(context)
    }

    suspend fun refreshActiveNotificationsAsync(context: Context) {
        withContext(Dispatchers.IO) {
            getActiveNotifiedTaskIds(context.applicationContext)
        }
    }

    fun notificationIdForTask(taskId: Long, isPreReminder: Boolean = false, preMinutes: Int = 0): Int {
        val base = (taskId.hashCode() and 0x00FFFFFF)
        return if (isPreReminder) 20_000 + ((base * 31 + preMinutes) and 0x00FFFFFF) else 10_000 + base
    }

    fun ensureBaseChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // Alarm channel is intentionally silent because AlarmRingingService plays the exact per-task audio stream
        val alarmChannel = NotificationChannel(
            CHANNEL_ALARM_ID,
            context.getString(R.string.notif_channel_alarm_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.notif_channel_alarm_desc)
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setBypassDnd(true)
        }
        nm.createNotificationChannel(alarmChannel)

        val defaultReminder = NotificationChannel(
            CHANNEL_GENERAL_ID,
            context.getString(R.string.notif_channel_persistent_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.notif_channel_persistent_desc)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            enableVibration(true)
        }
        nm.createNotificationChannel(defaultReminder)

        // High-importance reminder channel with NO channel audio so Vigil can play each task's
        // chosen sound at its exact customized volume percentage instead of full system volume.
        val silentReminders = NotificationChannel(
            CHANNEL_SILENT_REMINDERS_ID,
            context.getString(R.string.notif_channel_reminders_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.notif_channel_reminders_desc)
            setSound(null, null)
            enableVibration(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(silentReminders)

        com.example.util.UpdateNotifier.ensureChannel(context)
    }

    /**
     * Android 8+ caches notification channel sound permanently after creation.
     * Creating a channel keyed by soundKey (or hashed custom URI) ensures unique per-task sounds truly work.
     */
    fun ensureSoundChannel(context: Context, soundKey: String, customUri: String?): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return CHANNEL_GENERAL_ID
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val suffix = if (!customUri.isNullOrBlank()) {
            "custom_${customUri.hashCode().toUInt().toString(16)}"
        } else {
            soundKey
        }
        val channelId = "$CHANNEL_PRE_PREFIX$suffix"
        if (nm.getNotificationChannel(channelId) != null) return channelId

        val uri: Uri = VigilSoundCatalog.resolveTaskSoundUri(context, soundKey, customUri)
        val label = if (!customUri.isNullOrBlank()) "Custom Sound" else VigilSoundCatalog.byKey(soundKey).label
        val audioAttrs = AudioAttributes.Builder()
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
            .build()

        val channel = NotificationChannel(
            channelId,
            "Alerts · $label",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Task reminder notifications using $label."
            setSound(uri, audioAttrs)
            enableVibration(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(channel)
        return channelId
    }

    fun buildRingingAlarmNotification(
        context: Context,
        taskId: Long,
        title: String,
        subtitle: String,
        isTest: Boolean,
        defaultSnoozeMinutes: Int,
        isNagging: Boolean = false,
        isReminder: Boolean = false,
    ): Notification {
        ensureBaseChannels(context)
        val fullScreenIntent = Intent(context, AlarmActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_NO_USER_ACTION
            putExtra(EXTRA_TASK_ID, taskId)
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_IS_TEST, isTest)
        }
        val reqBase = (taskId.hashCode() and 0x00FFFFFF)
        val fullScreenPendingIntent = PendingIntent.getActivity(
            context,
            reqBase * 7 + 1,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val snoozeIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = ACTION_SNOOZE
            putExtra(EXTRA_TASK_ID, taskId)
            putExtra(EXTRA_SNOOZE_MINUTES, defaultSnoozeMinutes)
            putExtra(EXTRA_IS_TEST, isTest)
        }
        val snoozePending = PendingIntent.getBroadcast(
            context,
            (taskId.toInt() * 7 + 2),
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val doneIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = if (isTest) ACTION_DISMISS else ACTION_DONE
            putExtra(EXTRA_TASK_ID, taskId)
            putExtra(EXTRA_IS_TEST, isTest)
        }
        val donePending = PendingIntent.getBroadcast(
            context,
            (taskId.toInt() * 7 + 3),
            doneIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val okayIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = ACTION_DISMISS
            putExtra(EXTRA_TASK_ID, taskId)
            putExtra(EXTRA_IS_TEST, isTest)
            putExtra("extra_silent_dismiss", true)
        }
        val okayPending = PendingIntent.getBroadcast(
            context,
            (taskId.toInt() * 7 + 4),
            okayIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val ackReminderIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = if (isTest) ACTION_DISMISS else ACTION_ACKNOWLEDGE_REMINDER
            putExtra(EXTRA_TASK_ID, taskId)
            putExtra(EXTRA_IS_TEST, isTest)
            putExtra(EXTRA_IS_REMINDER, true)
        }
        val ackReminderPending = PendingIntent.getBroadcast(
            context,
            (taskId.toInt() * 7 + 5),
            ackReminderIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val reschedulePending = createReschedulePendingIntent(context, taskId, title, isTest)

        val builder = NotificationCompat.Builder(context, CHANNEL_ALARM_ID)
            .setSmallIcon(R.drawable.ic_stat_vigil)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            // Do NOT call setSilent(true) here — Android/OEM SystemUI treats silent notifications as
            // non-alerting and suppresses the full-screen alarm pop-up. CHANNEL_ALARM_ID already has
            // setSound(null, null) and enableVibration(false) so AlarmRingingService owns the audio.
            .setDefaults(0)
            .addExtras(
                Bundle().apply {
                    putLong(EXTRA_TASK_ID, taskId)
                    putBoolean(EXTRA_IS_PRE_REMINDER, false)
                    putBoolean(EXTRA_IS_TEST, isTest)
                }
            )
            .setContentIntent(fullScreenPendingIntent)
            .setFullScreenIntent(fullScreenPendingIntent, true)

        val views = when {
            isReminder && !isTest -> buildActionRemoteViewsSet(
                context = context,
                title = title,
                collapsedBody = subtitle,
                expandedBody = subtitle,
                primaryLabel = context.getString(R.string.action_got_it),
                primaryPending = ackReminderPending,
                secondaryLabel = "Snooze ${defaultSnoozeMinutes}m",
                secondaryPending = snoozePending,
            )
            isNagging && !isTest -> buildActionRemoteViewsSet(
                context = context,
                title = title,
                collapsedBody = subtitle,
                expandedBody = subtitle,
                primaryLabel = context.getString(R.string.action_done),
                primaryPending = donePending,
                secondaryLabel = context.getString(R.string.action_okay),
                secondaryPending = okayPending,
            )
            else -> buildActionRemoteViewsSet(
                context = context,
                title = title,
                collapsedBody = subtitle,
                expandedBody = subtitle,
                primaryLabel = if (isTest) context.getString(R.string.action_dismiss) else context.getString(R.string.action_done),
                primaryPending = donePending,
                secondaryLabel = "+${defaultSnoozeMinutes}m",
                secondaryPending = snoozePending,
                tertiaryLabel = context.getString(R.string.action_reschedule),
                tertiaryPending = reschedulePending,
            )
        }

        builder
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(views.collapsed)
            .setCustomHeadsUpContentView(views.headsUp)
            .setCustomBigContentView(views.expanded)

        return builder.build().apply {
            flags = flags or Notification.FLAG_NO_CLEAR or Notification.FLAG_ONGOING_EVENT
        }
    }

    fun postReminderNotification(
        context: Context,
        task: TaskEntity,
        settings: AlarmSettings,
        isPreReminder: Boolean,
        preMinutes: Int = 0,
        customSubtitle: String? = null,
        isTest: Boolean = false,
        effectiveDeliveryMode: DeliveryMode? = null,
        playSound: Boolean = true,
    ) {
        if (!hasNotificationPermission(context)) return
        ensureBaseChannels(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val resolvedMode = effectiveDeliveryMode
            ?: if (task.isNagging) NagCurveHelper.deliveryModeForTask(task, task.nagNextIndex) else task.deliveryMode
        val isPersistent = when {
            isPreReminder -> false
            task.isNagging -> resolvedMode == DeliveryMode.PERSISTENT
            else -> resolvedMode != DeliveryMode.STANDARD || settings.stickyNotifications
        }
        val channelId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            CHANNEL_SILENT_REMINDERS_ID
        } else {
            CHANNEL_GENERAL_ID
        }
        val notifId = notificationIdForTask(task.id, isPreReminder, preMinutes)

        val now = System.currentTimeMillis()
        val contentText = customSubtitle ?: when {
            task.isNagging ->
                TimeFormatters.nagNotificationCopy(now, task.nagWindowStartMillis, task.expirationTimeMillis)
            isPreReminder && task.dueTimeMillis != null -> {
                val noun = if (task.isReminder) "Reminder" else "Due"
                "$noun in ${TimeFormatters.formatMinutesChip(preMinutes).replace(" before", "")} · ${TimeFormatters.formatClockTime(task.dueTimeMillis)}"
            }
            task.snoozedUntilMillis != null ->
                "Snoozed · ${TimeFormatters.formatClockTime(task.snoozedUntilMillis)}"
            task.isReminder && task.dueTimeMillis != null ->
                "Reminder · ${TimeFormatters.formatClockTime(task.dueTimeMillis)}"
            task.dueTimeMillis != null ->
                "Due now · ${TimeFormatters.formatClockTime(task.dueTimeMillis)}"
            task.isReminder -> "Reminder"
            else -> "Tap to view task"
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_TASK_ID, task.id)
        }
        val openPending = PendingIntent.getActivity(
            context,
            notifId + 1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val doneIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = if (isTest) ACTION_DISMISS else ACTION_DONE
            putExtra(EXTRA_TASK_ID, task.id)
            putExtra(EXTRA_NOTIF_ID, notifId)
            putExtra(EXTRA_IS_TEST, isTest)
        }
        val donePending = PendingIntent.getBroadcast(
            context,
            notifId + 2,
            doneIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val snoozeIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = ACTION_SNOOZE
            putExtra(EXTRA_TASK_ID, task.id)
            putExtra(EXTRA_SNOOZE_MINUTES, settings.defaultSnoozeMinutes)
            putExtra(EXTRA_NOTIF_ID, notifId)
            putExtra(EXTRA_IS_TEST, isTest)
        }
        val snoozePending = PendingIntent.getBroadcast(
            context,
            notifId + 3,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val reschedulePending = createReschedulePendingIntent(context, task.id, task.title, isTest, notifId)

        val deleteIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = ACTION_REPOST_CHECK
            putExtra(EXTRA_TASK_ID, task.id)
            putExtra(EXTRA_TITLE, task.title)
            putExtra(EXTRA_SOUND_KEY, task.soundKey)
            putExtra(EXTRA_CUSTOM_URI, task.customSoundUri)
            putExtra(EXTRA_IS_PRE_REMINDER, isPreReminder)
            putExtra(EXTRA_PRE_MINUTES, preMinutes)
            putExtra(EXTRA_NOTIF_ID, notifId)
            putExtra(EXTRA_DELIVERY_MODE, resolvedMode.name)
            putExtra(EXTRA_DUE_TIME, task.dueTimeMillis ?: 0L)
        }
        val deletePending = PendingIntent.getBroadcast(
            context,
            notifId + 4,
            deleteIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val titlePrefix = when {
            isTest -> "[Test] "
            isPreReminder -> "Heads up · "
            task.isReminder -> ""
            task.priorityLevel >= 2 -> "Priority · "
            else -> ""
        }

        val titleText = "$titlePrefix${task.title}"
        val expandedBody = buildString {
            append(contentText)
            if (task.notes.isNotBlank()) {
                append("\n")
                append(task.notes)
            }
        }
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_vigil)
            .setContentTitle(titleText)
            .setContentText(contentText)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(
                if (isPersistent) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT
            )
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(isPersistent)
            .setAutoCancel(!isPersistent)
            .addExtras(
                Bundle().apply {
                    putLong(EXTRA_TASK_ID, task.id)
                    putBoolean(EXTRA_IS_PRE_REMINDER, isPreReminder)
                    putBoolean(EXTRA_IS_TEST, isTest)
                    putBoolean(EXTRA_IS_REMINDER, task.isReminder)
                }
            )
            .setContentIntent(openPending)
        val dismissIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = if (task.isReminder && !isPreReminder && !isTest) ACTION_ACKNOWLEDGE_REMINDER else ACTION_DISMISS
            putExtra(EXTRA_TASK_ID, task.id)
            putExtra(EXTRA_NOTIF_ID, notifId)
            putExtra(EXTRA_IS_TEST, isTest)
            putExtra(EXTRA_IS_PRE_REMINDER, isPreReminder)
            putExtra(EXTRA_IS_REMINDER, task.isReminder)
            putExtra("extra_silent_dismiss", task.isNagging || isPreReminder || task.isReminder)
        }
        val dismissPending = PendingIntent.getBroadcast(
            context,
            notifId + 5,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val views = when {
            // Pre-reminders (for BOTH Tasks and Reminders): Okay only — never show Done before it starts!
            isPreReminder && !isTest -> buildActionRemoteViewsSet(
                context = context,
                title = titleText,
                collapsedBody = contentText,
                expandedBody = expandedBody,
                primaryLabel = context.getString(R.string.action_okay),
                primaryPending = dismissPending,
            )
            // Pure Reminders: Pinned shows Got it + +Xm nudge; Simple shows Okay only
            task.isReminder && !isTest -> if (isPersistent) {
                buildActionRemoteViewsSet(
                    context = context,
                    title = titleText,
                    collapsedBody = contentText,
                    expandedBody = expandedBody,
                    primaryLabel = context.getString(R.string.action_got_it),
                    primaryPending = dismissPending,
                    secondaryLabel = "+${settings.defaultSnoozeMinutes}m",
                    secondaryPending = snoozePending,
                )
            } else {
                buildActionRemoteViewsSet(
                    context = context,
                    title = titleText,
                    collapsedBody = contentText,
                    expandedBody = expandedBody,
                    primaryLabel = context.getString(R.string.action_okay),
                    primaryPending = dismissPending,
                )
            }
            // Nagging notifications: Done + Okay
            task.isNagging && !isTest -> buildActionRemoteViewsSet(
                context = context,
                title = titleText,
                collapsedBody = contentText,
                expandedBody = expandedBody,
                primaryLabel = context.getString(R.string.action_done),
                primaryPending = donePending,
                secondaryLabel = context.getString(R.string.action_okay),
                secondaryPending = dismissPending,
            )
            else -> buildActionRemoteViewsSet(
                context = context,
                title = titleText,
                collapsedBody = contentText,
                expandedBody = expandedBody,
                primaryLabel = if (isTest) context.getString(R.string.action_dismiss) else context.getString(R.string.action_done),
                primaryPending = donePending,
                secondaryLabel = "+${settings.defaultSnoozeMinutes}m",
                secondaryPending = snoozePending,
                tertiaryLabel = context.getString(R.string.action_reschedule),
                tertiaryPending = reschedulePending,
            )
        }

        builder
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(views.collapsed)
            .setCustomHeadsUpContentView(views.headsUp)
            .setCustomBigContentView(views.expanded)

        if (isPersistent && settings.repostOnSwipe && !isTest) {
            builder.setDeleteIntent(deletePending)
        }

        val notification = builder
            .setDefaults(0)
            .build().apply {
                if (isPersistent) {
                    flags = flags or Notification.FLAG_NO_CLEAR or Notification.FLAG_ONGOING_EVENT
                }
            }
        nm.notify(notifId, notification)
        if (playSound) {
            AlarmAudioPlayer.playReminderSound(
                context = context,
                soundKey = task.soundKey,
                customUri = task.customSoundUri,
                volumePercent = task.alarmVolumePercent,
            )
        }
        if (!isPreReminder && !isTest) {
            refreshActiveNotifications(context)
        }
    }

    fun postNagMissedNotification(
        context: Context,
        task: TaskEntity,
        nextExpirationMillis: Long?,
        nextWindowStartMillis: Long? = null,
    ) {
        if (!hasNotificationPermission(context)) return
        ensureBaseChannels(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notifId = 500_000 + (task.id.hashCode() and 0x000FFFFF)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_TASK_ID, task.id)
        }
        val openPending = PendingIntent.getActivity(
            context,
            notifId + 1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val now = System.currentTimeMillis()
        val title = if (nextExpirationMillis != null) {
            "Missed · ${task.title}"
        } else {
            "Expired · ${task.title}"
        }
        val body = when {
            nextExpirationMillis != null && nextWindowStartMillis != null && nextWindowStartMillis > now + 5_000L -> {
                val openLabel = TimeFormatters.formatDateTimeCompact(nextWindowStartMillis, now)
                val endLabel = TimeFormatters.formatDateTimeCompact(nextExpirationMillis, now)
                "You didn't finish this window in time. Next window opens $openLabel (until $endLabel)."
            }
            nextExpirationMillis != null -> {
                val nextLabel = TimeFormatters.formatDateTimeCompact(nextExpirationMillis, now)
                "You didn't finish this in time. Next window is open until $nextLabel."
            }
            else -> {
                "This task's window expired before completion. Tap to extend or mark done late."
            }
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_GENERAL_ID)
            .setSmallIcon(R.drawable.ic_stat_vigil)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .build()
        nm.notify(notifId, notification)
    }

    internal data class ActionRemoteViewsSet(
        val collapsed: RemoteViews,
        val headsUp: RemoteViews,
        val expanded: RemoteViews,
    )

    internal fun buildActionRemoteViewsSet(
        context: Context,
        title: String,
        collapsedBody: String,
        expandedBody: String,
        primaryLabel: String,
        primaryPending: PendingIntent,
        secondaryLabel: String? = null,
        secondaryPending: PendingIntent? = null,
        tertiaryLabel: String? = null,
        tertiaryPending: PendingIntent? = null,
        headsUpTertiaryLabel: String? = tertiaryLabel,
    ): ActionRemoteViewsSet {
        val collapsed = RemoteViews(context.packageName, R.layout.notif_action_collapsed).apply {
            setTextViewText(R.id.notif_title, title)
            if (collapsedBody.isNotBlank()) {
                setTextViewText(R.id.notif_body, collapsedBody)
                setViewVisibility(R.id.notif_body, View.VISIBLE)
            } else {
                setViewVisibility(R.id.notif_body, View.GONE)
            }
        }
        val headsUp = bindActionLayout(
            context = context,
            layoutRes = R.layout.notif_action_headsup,
            title = title,
            body = collapsedBody,
            primaryLabel = primaryLabel,
            primaryPending = primaryPending,
            secondaryLabel = secondaryLabel,
            secondaryPending = secondaryPending,
            tertiaryLabel = headsUpTertiaryLabel,
            tertiaryPending = tertiaryPending,
        )
        val expanded = bindActionLayout(
            context = context,
            layoutRes = R.layout.notif_action_expanded,
            title = title,
            body = expandedBody,
            primaryLabel = primaryLabel,
            primaryPending = primaryPending,
            secondaryLabel = secondaryLabel,
            secondaryPending = secondaryPending,
            tertiaryLabel = tertiaryLabel,
            tertiaryPending = tertiaryPending,
        )
        return ActionRemoteViewsSet(
            collapsed = collapsed,
            headsUp = headsUp,
            expanded = expanded,
        )
    }

    private fun bindActionLayout(
        context: Context,
        layoutRes: Int,
        title: String,
        body: String,
        primaryLabel: String,
        primaryPending: PendingIntent,
        secondaryLabel: String?,
        secondaryPending: PendingIntent?,
        tertiaryLabel: String?,
        tertiaryPending: PendingIntent?,
    ): RemoteViews = RemoteViews(context.packageName, layoutRes).apply {
        setTextViewText(R.id.notif_title, title)
        if (body.isNotBlank()) {
            setTextViewText(R.id.notif_body, body)
            setViewVisibility(R.id.notif_body, View.VISIBLE)
        } else {
            setViewVisibility(R.id.notif_body, View.GONE)
        }

        val hasSecond = !secondaryLabel.isNullOrBlank() && secondaryPending != null
        val hasThird = hasSecond && !tertiaryLabel.isNullOrBlank() && tertiaryPending != null

        setViewVisibility(R.id.notif_actions_one, if (!hasSecond) View.VISIBLE else View.GONE)
        setViewVisibility(R.id.notif_actions_two, if (hasSecond && !hasThird) View.VISIBLE else View.GONE)
        setViewVisibility(R.id.notif_actions_three, if (hasThird) View.VISIBLE else View.GONE)

        when {
            hasThird -> {
                setTextViewText(R.id.notif_three_primary, primaryLabel)
                setOnClickPendingIntent(R.id.notif_three_primary, primaryPending)
                setTextViewText(R.id.notif_three_secondary, secondaryLabel)
                setOnClickPendingIntent(R.id.notif_three_secondary, secondaryPending)
                setTextViewText(R.id.notif_three_tertiary, tertiaryLabel)
                setOnClickPendingIntent(R.id.notif_three_tertiary, tertiaryPending)
            }
            hasSecond -> {
                setTextViewText(R.id.notif_two_primary, primaryLabel)
                setOnClickPendingIntent(R.id.notif_two_primary, primaryPending)
                setTextViewText(R.id.notif_two_secondary, secondaryLabel)
                setOnClickPendingIntent(R.id.notif_two_secondary, secondaryPending)
            }
            else -> {
                setTextViewText(R.id.notif_one_primary, primaryLabel)
                setOnClickPendingIntent(R.id.notif_one_primary, primaryPending)
            }
        }
    }

    private fun createReschedulePendingIntent(
        context: Context,
        taskId: Long,
        title: String,
        isTest: Boolean,
        notifId: Int = 0,
    ): PendingIntent {
        val rescheduleIntent = Intent(context, RescheduleDialogActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_TASK_ID, taskId)
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_IS_TEST, isTest)
            putExtra(EXTRA_NOTIF_ID, notifId)
        }
        return PendingIntent.getActivity(
            context,
            (taskId.hashCode() * 13 + notifId + 9),
            rescheduleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun cancelTaskNotifications(context: Context, taskId: Long, preReminderMinutes: List<Int> = listOf(5, 10, 15, 30, 60, 120, 1440)) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(notificationIdForTask(taskId, isPreReminder = false))
        preReminderMinutes.forEach { min ->
            nm.cancel(notificationIdForTask(taskId, isPreReminder = true, preMinutes = min))
        }
        refreshActiveNotifications(context)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true
    }

    fun canScheduleExactAlarms(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            am.canScheduleExactAlarms()
        } else true
    }

    fun canUseFullScreenIntent(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.canUseFullScreenIntent()
        } else true
    }

    fun exactAlarmSettingsIntent(context: Context): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        }

    fun fullScreenIntentSettingsIntent(context: Context): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        } else {
            notificationSettingsIntent(context)
        }

    fun notificationSettingsIntent(context: Context): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun batteryOptimizationSettingsIntent(): Intent =
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)

    fun appDetailsSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
}
