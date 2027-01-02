package com.example.util

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.BuildConfig
import com.example.MainActivity
import com.example.R
import com.example.VigilApplication
import com.example.alarm.VigilNotificationHelper
import com.example.data.local.AlarmSettings

object UpdateNotifier {
    const val CHANNEL_UPDATES_ID = "vigil_app_updates_v1"
    const val NOTIFICATION_ID = 90_401
    private const val REQUEST_PERIODIC_CHECK = 90_402
    private const val REQUEST_OPEN_DIALOG = 90_403
    private const val REQUEST_ACTION_UPDATE = 90_404
    private const val REQUEST_ACTION_LATER = 90_405
    private const val REQUEST_ACTION_NEVER = 90_406

    const val ACTION_CHECK_UPDATES = "com.example.util.ACTION_CHECK_UPDATES"
    const val ACTION_REMIND_LATER = "com.example.util.ACTION_REMIND_LATER"
    const val ACTION_NEVER_SHOW = "com.example.util.ACTION_NEVER_SHOW"

    const val EXTRA_OPEN_UPDATE_DIALOG = "extra_open_update_dialog"
    const val EXTRA_AUTO_START_UPDATE = "extra_auto_start_update"
    const val EXTRA_RELEASE_TITLE = "extra_release_title"
    const val EXTRA_RELEASE_VERSION_NAME = "extra_release_version_name"
    const val EXTRA_RELEASE_VERSION_CODE = "extra_release_version_code"
    const val EXTRA_RELEASE_TAG = "extra_release_tag"
    const val EXTRA_RELEASE_NOTES = "extra_release_notes"
    const val EXTRA_RELEASE_APK_URL = "extra_release_apk_url"
    const val EXTRA_RELEASE_KEY = "extra_release_key"
    const val EXTRA_RELEASE_IS_PRERELEASE = "extra_release_is_prerelease"

    /** Minimum gap between automatic background or launch checks. */
    const val CHECK_THROTTLE_MILLIS = 6L * 60L * 60L * 1000L // 6 hours

    /** How long "Remind Me Later" silences update prompts. */
    const val REMIND_LATER_MILLIS = 24L * 60L * 60L * 1000L // 24 hours

    private const val PERIODIC_INTERVAL_MILLIS = AlarmManager.INTERVAL_HALF_DAY // 12 hours

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_UPDATES_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_UPDATES_ID,
            context.getString(R.string.notif_channel_updates_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.notif_channel_updates_desc)
            enableVibration(false)
        }
        nm.createNotificationChannel(channel)
    }

    fun schedulePeriodicCheck(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = periodicCheckPendingIntent(context)
        val firstTrigger = System.currentTimeMillis() + CHECK_THROTTLE_MILLIS
        alarmManager.setInexactRepeating(
            AlarmManager.RTC,
            firstTrigger,
            PERIODIC_INTERVAL_MILLIS,
            pending,
        )
    }

    fun cancelPeriodicCheck(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(periodicCheckPendingIntent(context))
    }

    private fun periodicCheckPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, UpdateCheckReceiver::class.java).apply {
            action = ACTION_CHECK_UPDATES
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_PERIODIC_CHECK,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun shouldPromptRelease(
        release: GitHubReleaseInfo,
        settings: AlarmSettings,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        if (!release.isNewerThan(BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME)) return false
        if (settings.updateIgnoredVersionKey == release.uniqueKey) return false
        if (nowMillis < settings.updateRemindAfterMillis) return false
        return true
    }

    fun shouldRunAutoCheck(
        settings: AlarmSettings,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        if (!settings.autoCheckUpdatesEnabled) return false
        return (nowMillis - settings.updateLastCheckMillis) >= CHECK_THROTTLE_MILLIS
    }

    suspend fun checkAndNotifyInBackground(context: Context) {
        val app = context.applicationContext as VigilApplication
        val settings = app.settingsRepository.getSettings()
        if (!settings.autoCheckUpdatesEnabled) return

        val now = System.currentTimeMillis()
        app.settingsRepository.update { it.copy(updateLastCheckMillis = now) }

        // System tray notifications are strictly for Stable releases only.
        val result = GitHubUpdateChecker.fetchLatestRelease(com.example.data.local.UpdateChannel.STABLE)
        if (result !is UpdateCheckResult.Success) {
            if (result is UpdateCheckResult.Error) {
                VigilDiagnostics.warn("UpdateNotifier", "Background stable check failed: ${result.message}")
            }
            return
        }
        val release = result.release
        if (release.isPrerelease) return
        if (!shouldPromptRelease(release, settings, now)) return

        // Don't re-post the exact same tray notification unless Remind Later expired and cleared the key
        if (settings.updateLastNotifiedVersionKey == release.uniqueKey) return

        VigilDiagnostics.log("UpdateNotifier", "Posting stable update notification for ${release.tagName}")
        postUpdateNotification(context, release)
        app.settingsRepository.update { it.copy(updateLastNotifiedVersionKey = release.uniqueKey) }
    }

    fun postUpdateNotification(context: Context, release: GitHubReleaseInfo) {
        if (release.isPrerelease) return
        if (!VigilNotificationHelper.hasNotificationPermission(context)) return
        ensureChannel(context)

        val summary = release.releaseNotes.trim()
            .ifBlank { "A new version of Vigil is ready. Tap to see what's new and update." }
        val shortSummary = if (summary.length > 90) summary.take(87).trimEnd() + "..." else summary

        val openIntent = buildLaunchIntent(context, release, autoStart = false)
        val openPending = PendingIntent.getActivity(
            context,
            REQUEST_OPEN_DIALOG,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val updatePending = PendingIntent.getActivity(
            context,
            REQUEST_ACTION_UPDATE,
            buildLaunchIntent(context, release, autoStart = true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val laterPending = PendingIntent.getBroadcast(
            context,
            REQUEST_ACTION_LATER,
            Intent(context, UpdateActionReceiver::class.java).apply {
                action = ACTION_REMIND_LATER
                putExtra(EXTRA_RELEASE_KEY, release.uniqueKey)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val neverPending = PendingIntent.getBroadcast(
            context,
            REQUEST_ACTION_NEVER,
            Intent(context, UpdateActionReceiver::class.java).apply {
                action = ACTION_NEVER_SHOW
                putExtra(EXTRA_RELEASE_KEY, release.uniqueKey)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val titleText = "Stable update · ${release.displayLabel}"
        val views = com.example.alarm.VigilNotificationHelper.buildActionRemoteViewsSet(
            context = context,
            title = titleText,
            collapsedBody = shortSummary,
            expandedBody = summary,
            primaryLabel = "Update",
            primaryPending = updatePending,
            secondaryLabel = "Later",
            secondaryPending = laterPending,
            tertiaryLabel = "Never show",
            tertiaryPending = neverPending,
            headsUpTertiaryLabel = "Never",
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_UPDATES_ID)
            .setSmallIcon(R.drawable.ic_stat_vigil)
            .setContentTitle(titleText)
            .setContentText(shortSummary)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(views.collapsed)
            .setCustomHeadsUpContentView(views.headsUp)
            .setCustomBigContentView(views.expanded)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, notification)
    }

    fun cancelNotification(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NOTIFICATION_ID)
    }

    fun releaseFromIntent(intent: Intent?): GitHubReleaseInfo? {
        if (intent == null || !intent.getBooleanExtra(EXTRA_OPEN_UPDATE_DIALOG, false)) return null
        val versionName = intent.getStringExtra(EXTRA_RELEASE_VERSION_NAME) ?: return null
        val tagName = intent.getStringExtra(EXTRA_RELEASE_TAG) ?: "v$versionName"
        val versionCode = intent.getIntExtra(EXTRA_RELEASE_VERSION_CODE, -1).takeIf { it > 0 }
        return GitHubReleaseInfo(
            title = intent.getStringExtra(EXTRA_RELEASE_TITLE).orEmpty(),
            versionName = versionName,
            versionCode = versionCode,
            tagName = tagName,
            releaseNotes = intent.getStringExtra(EXTRA_RELEASE_NOTES).orEmpty(),
            apkDownloadUrl = intent.getStringExtra(EXTRA_RELEASE_APK_URL)?.takeIf { it.isNotBlank() },
            isPrerelease = intent.getBooleanExtra(EXTRA_RELEASE_IS_PRERELEASE, false),
        )
    }

    private fun buildLaunchIntent(
        context: Context,
        release: GitHubReleaseInfo,
        autoStart: Boolean,
    ): Intent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        putExtra(EXTRA_OPEN_UPDATE_DIALOG, true)
        putExtra(EXTRA_AUTO_START_UPDATE, autoStart)
        putExtra(EXTRA_RELEASE_TITLE, release.title)
        putExtra(EXTRA_RELEASE_VERSION_NAME, release.versionName)
        putExtra(EXTRA_RELEASE_VERSION_CODE, release.versionCode ?: -1)
        putExtra(EXTRA_RELEASE_TAG, release.tagName)
        putExtra(EXTRA_RELEASE_NOTES, release.releaseNotes)
        putExtra(EXTRA_RELEASE_APK_URL, release.apkDownloadUrl.orEmpty())
        putExtra(EXTRA_RELEASE_IS_PRERELEASE, release.isPrerelease)
    }
}
