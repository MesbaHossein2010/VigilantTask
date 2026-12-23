package com.example.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.BuildConfig
import com.example.ai.activeAppCheckMode
import com.example.ai.isFirebaseInitialized
import com.example.alarm.VigilNotificationHelper
import com.example.data.local.AlarmSettings
import com.example.guard.VigilGuardBridge
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

/**
 * Privacy-safe rolling diagnostic logger for beta testers.
 * Captures device/OS environment, permission readiness, App Check/AI mode,
 * update events, and uncaught crashes — NEVER logs task titles, notes,
 * chat messages, voice transcripts, emails, or API keys.
 */
object VigilDiagnostics {
    private const val LOG_FILE_NAME = "vigil_diagnostics.log"
    private const val MAX_LINES = 180
    private const val MAX_FILE_BYTES = 48_000

    private val lock = Any()
    private val entries = ArrayDeque<String>()
    private var logFile: File? = null
    private var initialized = false
    private var crashHandlerInstalled = false

    private val tsFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

    fun init(context: Context) {
        val appCtx = context.applicationContext
        synchronized(lock) {
            if (!initialized) {
                val file = File(appCtx.filesDir, LOG_FILE_NAME)
                logFile = file
                if (file.exists()) {
                    runCatching {
                        val lines = file.readLines()
                        lines.takeLast(MAX_LINES).forEach { entries.addLast(it) }
                    }
                }
                initialized = true
                appendLocked("INFO", "App", "Started Vigil v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) channel=${BuildConfig.RELEASE_CHANNEL} debug=${BuildConfig.DEBUG}")
            }
            if (!crashHandlerInstalled) {
                val previous = Thread.getDefaultUncaughtExceptionHandler()
                Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                    runCatching {
                        val stack = throwable.stackTrace.take(18)
                            .joinToString("\n  at ") { it.toString() }
                        synchronized(lock) {
                            appendLocked(
                                level = "CRASH",
                                tag = "Uncaught/${thread.name}",
                                message = "${throwable::class.java.name}: ${throwable.message}\n  at $stack",
                                flushSync = true,
                            )
                        }
                    }
                    previous?.uncaughtException(thread, throwable)
                }
                crashHandlerInstalled = true
            }
        }
    }

    fun log(tag: String, message: String) {
        synchronized(lock) {
            appendLocked("INFO", tag, message)
        }
    }

    fun warn(tag: String, message: String) {
        synchronized(lock) {
            appendLocked("WARN", tag, message)
        }
    }

    fun error(tag: String, message: String, throwable: Throwable? = null) {
        val detail = if (throwable != null) {
            val topFrames = throwable.stackTrace.take(5).joinToString(" | ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
            "$message -> ${throwable::class.java.simpleName}: ${throwable.message.orEmpty()} [$topFrames]"
        } else {
            message
        }
        synchronized(lock) {
            appendLocked("ERROR", tag, detail)
        }
    }

    fun entryCount(): Int = synchronized(lock) { entries.size }

    fun clear(context: Context) {
        synchronized(lock) {
            entries.clear()
            runCatching {
                val file = logFile ?: File(context.applicationContext.filesDir, LOG_FILE_NAME)
                if (file.exists()) file.delete()
            }
            appendLocked("INFO", "Diagnostics", "Logs cleared by user")
        }
    }

    fun buildReport(context: Context, settings: AlarmSettings): String {
        val appCtx = context.applicationContext
        val dm = appCtx.resources.displayMetrics
        val runtime = Runtime.getRuntime()
        val usedMb = ((runtime.totalMemory() - runtime.freeMemory()) / (1024f * 1024f)).roundToInt()
        val maxMb = (runtime.maxMemory() / (1024f * 1024f)).roundToInt()
        val now = Date()
        val nowFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US).format(now)
        val securityPatch = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Build.VERSION.SECURITY_PATCH else "N/A"
        val canInstallUnknown = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { appCtx.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        } else {
            true
        }
        val abis = Build.SUPPORTED_ABIS.joinToString(", ")
        val firebaseReady = isFirebaseInitialized(appCtx)
        val lastCheckAgo = if (settings.updateLastCheckMillis > 0L) {
            val mins = ((System.currentTimeMillis() - settings.updateLastCheckMillis) / 60_000L).coerceAtLeast(0L)
            "${mins}m ago"
        } else {
            "never"
        }

        val logSnapshot = synchronized(lock) { entries.toList() }

        return buildString {
            appendLine("=== Vigil Diagnostic Report ===")
            appendLine("Generated: $nowFmt")
            appendLine()
            appendLine("[App]")
            appendLine("Package: ${appCtx.packageName}")
            appendLine("Version: v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})")
            appendLine("Build Channel: ${BuildConfig.RELEASE_CHANNEL} (debug=${BuildConfig.DEBUG})")
            appendLine("Memory: ${usedMb}MB / ${maxMb}MB max")
            appendLine()
            appendLine("[Device & OS]")
            appendLine("Manufacturer: ${Build.MANUFACTURER}")
            appendLine("Brand / Model: ${Build.BRAND} / ${Build.MODEL}")
            appendLine("Device / Product: ${Build.DEVICE} / ${Build.PRODUCT}")
            appendLine("Hardware: ${Build.HARDWARE}")
            appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Security Patch: $securityPatch")
            appendLine("Build Display: ${Build.DISPLAY}")
            appendLine("ABIs: $abis")
            appendLine("Screen: ${dm.widthPixels}x${dm.heightPixels} @ ${dm.densityDpi}dpi (fontScale=${appCtx.resources.configuration.fontScale})")
            appendLine("Locale / TZ: ${Locale.getDefault().toLanguageTag()} / ${TimeZone.getDefault().id}")
            appendLine()
            appendLine("[Permissions]")
            appendLine("Notifications: ${VigilNotificationHelper.hasNotificationPermission(appCtx)}")
            appendLine("Exact Alarms: ${VigilNotificationHelper.canScheduleExactAlarms(appCtx)}")
            appendLine("Full-Screen Intent: ${VigilNotificationHelper.canUseFullScreenIntent(appCtx)}")
            appendLine("Unrestricted Battery: ${VigilNotificationHelper.isIgnoringBatteryOptimizations(appCtx)}")
            appendLine("Accessibility Guard: ${VigilGuardBridge.isAccessibilityServiceEnabled(appCtx)}")
            appendLine("Install Unknown Apps: $canInstallUnknown")
            appendLine()
            appendLine("[AI & Updates]")
            appendLine("Firebase Initialized: $firebaseReady")
            appendLine("App Check Provider: $activeAppCheckMode")
            appendLine("App Check Token State: ${com.example.ai.lastAppCheckTokenState}")
            com.example.ai.lastAppCheckError?.takeIf { it.isNotBlank() }?.let {
                appendLine("App Check Last Error: $it")
            }
            appendLine("Update Channel: ${settings.updateChannel.name}")
            appendLine("Auto Update Notifications: ${settings.autoCheckUpdatesEnabled} (lastCheck=$lastCheckAgo)")
            appendLine()
            appendLine("[Key Settings]")
            appendLine("Theme: ${settings.themeMode.name} / ${settings.appPalette.name} / dynamic=${settings.dynamicColor}")
            appendLine("Delivery / Dismiss: ${settings.defaultDeliveryMode.name} / ${settings.dismissMode.name}")
            appendLine("Strict Alarm Guard: ${settings.strictAlarmGuard} | Pin Alarm: ${settings.pinScreenOnAlarm}")
            appendLine("Sticky Notifs: ${settings.stickyNotifications} | Repost: ${settings.repostOnSwipe}")
            appendLine("Pre-Reminders: ${settings.defaultPreReminders.joinToString(",")}")
            appendLine()
            appendLine("[Recent Logs (${logSnapshot.size})]")
            if (logSnapshot.isEmpty()) {
                appendLine("(none recorded yet)")
            } else {
                logSnapshot.forEach { appendLine(it) }
            }
            appendLine("=== End Report ===")
        }
    }

    fun copyReportToClipboard(context: Context, settings: AlarmSettings): Int {
        val report = buildReport(context, settings)
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Vigil Diagnostic Logs", report))
        return report.length
    }

    fun shareReport(context: Context, settings: AlarmSettings) {
        val report = buildReport(context, settings)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Vigil v${BuildConfig.VERSION_NAME} Diagnostic Logs")
            putExtra(Intent.EXTRA_TEXT, report)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "Share Vigil Logs").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }
    }

    private fun appendLocked(level: String, tag: String, message: String, flushSync: Boolean = false) {
        val ts = synchronized(tsFormat) { tsFormat.format(Date()) }
        val cleanMsg = message.replace("\r", "").take(1_600)
        val line = "$ts [$level/$tag] $cleanMsg"
        entries.addLast(line)
        while (entries.size > MAX_LINES) {
            entries.removeFirst()
        }
        val file = logFile ?: return
        runCatching {
            file.appendText(line + "\n")
            if (flushSync || file.length() > MAX_FILE_BYTES) {
                // Trim disk file to current ring buffer so it never grows unbounded
                file.writeText(entries.joinToString("\n") + "\n")
            }
        }
    }
}
