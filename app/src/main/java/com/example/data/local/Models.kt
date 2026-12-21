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

enum class AppPalette(
    val label: String,
    val subtitle: String,
    val lightPrimaryHex: Long,
    val lightAccentHex: Long,
    val lightBgHex: Long,
    val darkBgHex: Long,
    val darkAccentHex: Long,
    val widgetLightBg: Int,
    val widgetLightAccent: Int,
    val widgetDarkBg: Int,
    val widgetDarkAccent: Int,
) {
    CLASSIC(
        label = "Vigil Classic",
        subtitle = "Navy & coral paper",
        lightPrimaryHex = 0xFF14213DL,
        lightAccentHex = 0xFFD94E28L,
        lightBgHex = 0xFFF6F4EFL,
        darkBgHex = 0xFF0C0F15L,
        darkAccentHex = 0xFFFF6B4AL,
        widgetLightBg = 0xFFFFFFFF.toInt(),
        widgetLightAccent = 0xFFD94E28.toInt(),
        widgetDarkBg = 0xFF141A24.toInt(),
        widgetDarkAccent = 0xFFFF6B4A.toInt(),
    ),
    OCEAN(
        label = "Ocean Slate",
        subtitle = "Cobalt & crisp sky",
        lightPrimaryHex = 0xFF0B4F6CL,
        lightAccentHex = 0xFF0089A7L,
        lightBgHex = 0xFFF2F6FAL,
        darkBgHex = 0xFF09131CL,
        darkAccentHex = 0xFF38BDF8L,
        widgetLightBg = 0xFFF7FAFD.toInt(),
        widgetLightAccent = 0xFF0B4F6C.toInt(),
        widgetDarkBg = 0xFF111E2B.toInt(),
        widgetDarkAccent = 0xFF38BDF8.toInt(),
    ),
    FOREST(
        label = "Forest Sage",
        subtitle = "Deep pine & ochre",
        lightPrimaryHex = 0xFF1B4332L,
        lightAccentHex = 0xFFC97A16L,
        lightBgHex = 0xFFF3F6F1L,
        darkBgHex = 0xFF0B1410L,
        darkAccentHex = 0xFF74C69DL,
        widgetLightBg = 0xFFF6F9F5.toInt(),
        widgetLightAccent = 0xFF1B4332.toInt(),
        widgetDarkBg = 0xFF13211B.toInt(),
        widgetDarkAccent = 0xFF74C69D.toInt(),
    ),
    SUNSET(
        label = "Sunset Amber",
        subtitle = "Espresso & terracotta",
        lightPrimaryHex = 0xFF4A2511L,
        lightAccentHex = 0xFFC84B24L,
        lightBgHex = 0xFFFBF5EEL,
        darkBgHex = 0xFF16100DL,
        darkAccentHex = 0xFFFF7B54L,
        widgetLightBg = 0xFFFFFBF7.toInt(),
        widgetLightAccent = 0xFFC84B24.toInt(),
        widgetDarkBg = 0xFF221915.toInt(),
        widgetDarkAccent = 0xFFFF7B54.toInt(),
    ),
    PLUM(
        label = "Royal Plum",
        subtitle = "Indigo & warm rose",
        lightPrimaryHex = 0xFF3B1E6EL,
        lightAccentHex = 0xFFC23B68L,
        lightBgHex = 0xFFF7F4FAL,
        darkBgHex = 0xFF120D1AL,
        darkAccentHex = 0xFFFF6B9EL,
        widgetLightBg = 0xFFFAF7FC.toInt(),
        widgetLightAccent = 0xFF3B1E6E.toInt(),
        widgetDarkBg = 0xFF1C1528.toInt(),
        widgetDarkAccent = 0xFFFF6B9E.toInt(),
    ),
    MONO(
        label = "Mono Ink",
        subtitle = "Graphite & silver",
        lightPrimaryHex = 0xFF171A1FL,
        lightAccentHex = 0xFF4A5568L,
        lightBgHex = 0xFFF4F5F6L,
        darkBgHex = 0xFF0D0E10L,
        darkAccentHex = 0xFFE2E7EEL,
        widgetLightBg = 0xFFFFFFFF.toInt(),
        widgetLightAccent = 0xFF171A1F.toInt(),
        widgetDarkBg = 0xFF17191D.toInt(),
        widgetDarkAccent = 0xFFE2E7EE.toInt(),
    );

    companion object {
        fun fromName(name: String?): AppPalette =
            entries.firstOrNull { it.name == name } ?: CLASSIC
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
    ALARMS("Alarms"),
    OVERDUE("Overdue"),
    UPCOMING("Upcoming"),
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
    val appPalette: AppPalette = AppPalette.CLASSIC,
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
