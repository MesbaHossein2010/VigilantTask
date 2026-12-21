package com.example.data.local

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import com.example.R

enum class TaskPriority(val level: Int, val label: String) {
    LOW(0, "Low"),
    MEDIUM(1, "Medium"),
    HIGH(2, "High"),
    CRITICAL(3, "Critical");

    companion object {
        fun fromLevel(level: Int): TaskPriority =
            entries.firstOrNull { it.level == level } ?: LOW
    }
}

enum class DeliveryMode(val label: String, val description: String) {
    STANDARD("Simple Notification", "Quiet standard notification that can be swiped or cleared normally."),
    PERSISTENT("Pinned Notification", "Stays pinned past Clear All with Done, Snooze & Reschedule."),
    FULL_SCREEN_ALARM("Full-Screen Alarm", "Wakes screen with warning audio and requires manual dismissal.");

    companion object {
        fun fromName(name: String): DeliveryMode =
            entries.firstOrNull { it.name == name } ?: STANDARD

        fun defaultForPriority(priority: TaskPriority): DeliveryMode = when (priority) {
            TaskPriority.CRITICAL, TaskPriority.HIGH -> FULL_SCREEN_ALARM
            TaskPriority.MEDIUM -> PERSISTENT
            TaskPriority.LOW -> STANDARD
        }
    }
}

enum class RecurrenceType(val label: String) {
    NONE("One-time"),
    DAILY("Daily"),
    WEEKDAYS("Weekdays (Mon–Fri)"),
    WEEKLY("Weekly"),
    BIWEEKLY("Every 2 weeks"),
    MONTHLY("Monthly"),
    YEARLY("Yearly"),
    CUSTOM_DAYS("Every N days");

    companion object {
        fun fromName(name: String): RecurrenceType =
            entries.firstOrNull { it.name == name } ?: NONE
    }
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark");

    companion object {
        fun fromName(name: String): ThemeMode =
            entries.firstOrNull { it.name == name } ?: SYSTEM
    }
}

enum class DismissMode(val label: String, val description: String) {
    SLIDE("Slide to Dismiss", "Prevents accidental wake-up taps."),
    HOLD("Hold 1.5s to Dismiss", "Press and hold deliberately to silence."),
    TAP("Single Tap", "Dismiss instantly with one tap.");

    companion object {
        fun fromName(name: String): DismissMode =
            entries.firstOrNull { it.name == name } ?: SLIDE
    }
}

enum class TimeoutAction(val label: String, val description: String) {
    AUTO_SNOOZE("Auto-snooze", "Stops ringing and automatically snoozes using your default duration."),
    STOP_KEEP_PERSISTENT("Silence & keep pinned", "Stops audio and leaves a persistent notification."),
    REPEAT_SOON("Re-alert in 2 min", "Pauses briefly, then rings again until dismissed.");

    companion object {
        fun fromName(name: String): TimeoutAction =
            entries.firstOrNull { it.name == name } ?: AUTO_SNOOZE
    }
}

enum class VibrationPattern(val label: String, val timings: LongArray) {
    URGENT("Urgent Pulse", longArrayOf(0, 500, 200, 500, 200, 800, 400)),
    HEARTBEAT("Heartbeat", longArrayOf(0, 180, 120, 280, 600)),
    STEADY("Steady Ring", longArrayOf(0, 700, 500)),
    GENTLE("Gentle Tap", longArrayOf(0, 150, 350, 150, 750));

    companion object {
        fun fromName(name: String): VibrationPattern =
            entries.firstOrNull { it.name == name } ?: URGENT
    }
}

enum class SortOption(val label: String) {
    DUE_DATE("Due Time"),
    PRIORITY("Priority"),
    TITLE("Alphabetical"),
    CREATED("Recently Added");
}

enum class SmartList(val label: String) {
    TODAY("Today"),
    UPCOMING("Upcoming"),
    OVERDUE("Overdue"),
    STARRED("Starred"),
    ALL("All Tasks"),
    COMPLETED("Completed");
}

data class SoundOption(
    val key: String,
    val label: String,
    val category: String,
    val rawResId: Int? = null,
    val isSystemAlarm: Boolean = false,
    val isSystemNotification: Boolean = false,
) {
    fun resolveUri(context: Context): Uri {
        return when {
            rawResId != null -> Uri.parse(
                "${ContentResolver.SCHEME_ANDROID_RESOURCE}://${context.packageName}/$rawResId"
            )
            isSystemAlarm -> android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM)
                ?: android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_RINGTONE)
            isSystemNotification -> android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
                ?: android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM)
            else -> android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM)
        }
    }
}

object VigilSoundCatalog {
    val bundledSounds: List<SoundOption> = listOf(
        SoundOption("siren_pulse", "Siren Pulse", "Urgent Alarm", R.raw.tone_siren_pulse),
        SoundOption("classic_digital", "Classic Digital", "Alarm", R.raw.tone_classic_digital),
        SoundOption("horizon_bell", "Horizon Bell", "Alarm", R.raw.tone_horizon_bell),
        SoundOption("radar_ping", "Radar Ping", "Tactical", R.raw.tone_radar_ping),
        SoundOption("marimba_chime", "Marimba Chime", "Warm Chime", R.raw.tone_marimba_chime),
        SoundOption("crystal_drop", "Crystal Drop", "Gentle", R.raw.tone_crystal_drop),
        SoundOption("system_alarm", "Device Alarm Tone", "System", isSystemAlarm = true),
        SoundOption("system_notif", "Device Notification", "System", isSystemNotification = true),
    )

    fun byKey(key: String?): SoundOption =
        bundledSounds.firstOrNull { it.key == key } ?: bundledSounds.first()

    fun resolveTaskSoundUri(context: Context, soundKey: String, customUri: String?): Uri {
        if (!customUri.isNullOrBlank()) {
            return runCatching { Uri.parse(customUri) }.getOrElse { byKey(soundKey).resolveUri(context) }
        }
        return byKey(soundKey).resolveUri(context)
    }

    fun displayLabel(soundKey: String, customUri: String?, customLabel: String?): String {
        if (!customUri.isNullOrBlank()) {
            return customLabel?.takeIf { it.isNotBlank() } ?: "Custom Audio"
        }
        return byKey(soundKey).label
    }
}

data class AlarmSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val defaultAlarmSoundKey: String = "siren_pulse",
    val defaultNotifSoundKey: String = "radar_ping",
    val alarmTimeoutSeconds: Int = 120, // 0 means infinite until manually dismissed
    val timeoutAction: TimeoutAction = TimeoutAction.AUTO_SNOOZE,
    val fadeInSeconds: Int = 15,
    val vibrationEnabled: Boolean = true,
    val vibrationPattern: VibrationPattern = VibrationPattern.URGENT,
    val dismissMode: DismissMode = DismissMode.SLIDE,
    val overrideSilentMode: Boolean = true,
    val keepScreenOn: Boolean = true,
    val strictAlarmGuard: Boolean = true,
    val pinScreenOnAlarm: Boolean = true,
    val defaultSnoozeMinutes: Int = 10,
    val snoozePresets: List<Int> = listOf(5, 10, 15, 30, 60),
    val maxAutoSnoozes: Int = 3,
    val defaultPreReminders: List<Int> = listOf(30, 15, 5),
    val stickyNotifications: Boolean = true,
    val repostOnSwipe: Boolean = true,
    val defaultDeliveryMode: DeliveryMode = DeliveryMode.PERSISTENT,
    val confirmDelete: Boolean = true,
)
