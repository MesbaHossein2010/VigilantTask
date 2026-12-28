package com.example.focus

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.R
import com.example.data.local.FocusSessionState

object FocusNotificationHelper {
    const val CHANNEL_ONGOING = "vigil_focus_ongoing_v1"
    const val CHANNEL_COMPLETE = "vigil_focus_complete_v1"
    const val NOTIF_ID_ONGOING = 88401
    const val NOTIF_ID_COMPLETE = 88402
    private const val REQUEST_CODE_FOCUS_END = 88410
    private const val REQUEST_CODE_OPEN_LOCK = 88411
    private const val REQUEST_CODE_OPEN_COMPLETE = 88412

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val ongoingChannel = NotificationChannel(
            CHANNEL_ONGOING,
            "Active Focus Timer",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Persistent countdown while a Vigil Focus Lock session is active."
            setShowBadge(false)
            lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
        }

        val soundUri = Uri.parse("android.resource://${context.packageName}/${R.raw.tone_horizon_bell}")
        val completeChannel = NotificationChannel(
            CHANNEL_COMPLETE,
            "Focus Session Complete",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Alerts you when a committed Focus Lock timer finishes."
            enableVibration(true)
            lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            setSound(
                soundUri,
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
        }

        nm.createNotificationChannel(ongoingChannel)
        nm.createNotificationChannel(completeChannel)
    }

    fun scheduleFocusEnd(context: Context, endTimeMillis: Long) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, FocusEndReceiver::class.java).apply {
            action = FocusEndReceiver.ACTION_FOCUS_COMPLETE
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_FOCUS_END,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            am.canScheduleExactAlarms()
        } else {
            true
        }

        try {
            if (canExact) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endTimeMillis, pendingIntent)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endTimeMillis, pendingIntent)
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endTimeMillis, pendingIntent)
        }
    }

    fun cancelFocusEnd(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, FocusEndReceiver::class.java).apply {
            action = FocusEndReceiver.ACTION_FOCUS_COMPLETE
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_FOCUS_END,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (pendingIntent != null) {
            am.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }

    fun postOngoingFocusNotification(context: Context, session: FocusSessionState) {
        ensureChannels(context)
        val openIntent = Intent(context, FocusLockActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val contentPi = PendingIntent.getActivity(
            context,
            REQUEST_CODE_OPEN_LOCK,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ONGOING)
            .setSmallIcon(R.drawable.ic_stat_vigil)
            .setContentTitle("Focus Lock · ${session.label}")
            .setContentText("Unlock challenge: ${session.challengeType.label} · Tap to return")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setWhen(session.endTimeMillis)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setContentIntent(contentPi)
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID_ONGOING, notification)
    }

    fun postFocusCompleteNotification(
        context: Context,
        label: String,
        durationMinutes: Int,
        useFullScreenIntent: Boolean = true,
    ) {
        ensureChannels(context)
        val openIntent = buildFocusCompleteIntent(context, label, durationMinutes)
        val contentPi = PendingIntent.getActivity(
            context,
            REQUEST_CODE_OPEN_COMPLETE,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_COMPLETE)
            .setSmallIcon(R.drawable.ic_stat_vigil)
            .setContentTitle("Focus Complete · $label")
            .setContentText("You stayed locked in for $durationMinutes minutes. Great discipline!")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(contentPi)

        if (useFullScreenIntent) {
            if (!com.example.alarm.VigilNotificationHelper.canUseFullScreenIntent(context)) {
                com.example.util.VigilDiagnostics.warn(
                    "FocusNotificationHelper",
                    "Full-screen intent permission missing when Focus completed; posting notification fallback.",
                )
            }
            builder.setFullScreenIntent(contentPi, true)
        }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID_COMPLETE, builder.build())
    }

    fun buildFocusCompleteIntent(
        context: Context,
        label: String,
        durationMinutes: Int,
    ): Intent = Intent(context, FocusLockActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or
            Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_NO_USER_ACTION
        putExtra(FocusLockActivity.EXTRA_SHOW_COMPLETE, true)
        putExtra(FocusLockActivity.EXTRA_COMPLETE_LABEL, label)
        putExtra(FocusLockActivity.EXTRA_COMPLETE_MINUTES, durationMinutes)
    }

    fun cancelFocusNotifications(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NOTIF_ID_ONGOING)
    }

    fun cancelAllFocusNotifications(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NOTIF_ID_ONGOING)
        nm.cancel(NOTIF_ID_COMPLETE)
    }
}
