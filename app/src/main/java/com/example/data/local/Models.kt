package com.example.data.local

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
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

enum class NaggingMode(val label: String, val shortLabel: String, val description: String) {
    ACCELERATING(
        label = "Accelerating",
        shortLabel = "Accelerating",
        description = "Starts relaxed and tightens smoothly as expiration nears.",
    ),
    STEADY(
        label = "Steady Pace",
        shortLabel = "Steady",
        description = "Evenly spaced check-ins throughout your flexible window.",
    ),
    GENTLE(
        label = "Gentle",
        shortLabel = "Gentle",
        description = "Lighter, less frequent reminders with extra breathing room.",
    );

    companion object {
        fun fromName(name: String?): NaggingMode =
            entries.firstOrNull { it.name == name } ?: ACCELERATING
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
        subtitle = "Cobalt & warm coral",
        lightPrimaryHex = 0xFF0B4F6CL,
        lightAccentHex = 0xFFD95D39L,
        lightBgHex = 0xFFF2F6FAL,
        darkBgHex = 0xFF09131CL,
        darkAccentHex = 0xFFFF8C61L,
        widgetLightBg = 0xFFF7FAFD.toInt(),
        widgetLightAccent = 0xFFD95D39.toInt(),
        widgetDarkBg = 0xFF111E2B.toInt(),
        widgetDarkAccent = 0xFFFF8C61.toInt(),
    ),
    FOREST(
        label = "Forest Sage",
        subtitle = "Deep pine & amber",
        lightPrimaryHex = 0xFF1B4332L,
        lightAccentHex = 0xFFC97A16L,
        lightBgHex = 0xFFF3F6F1L,
        darkBgHex = 0xFF0B1410L,
        darkAccentHex = 0xFFF4B942L,
        widgetLightBg = 0xFFF6F9F5.toInt(),
        widgetLightAccent = 0xFFC97A16.toInt(),
        widgetDarkBg = 0xFF13211B.toInt(),
        widgetDarkAccent = 0xFFF4B942.toInt(),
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
        subtitle = "Indigo & crimson rose",
        lightPrimaryHex = 0xFF3B1E6EL,
        lightAccentHex = 0xFFC23B68L,
        lightBgHex = 0xFFF7F4FAL,
        darkBgHex = 0xFF120D1AL,
        darkAccentHex = 0xFFFF6B9EL,
        widgetLightBg = 0xFFFAF7FC.toInt(),
        widgetLightAccent = 0xFFC23B68.toInt(),
        widgetDarkBg = 0xFF1C1528.toInt(),
        widgetDarkAccent = 0xFFFF6B9E.toInt(),
    ),
    MONO(
        label = "Mono Ink",
        subtitle = "Graphite & signal red",
        lightPrimaryHex = 0xFF171A1FL,
        lightAccentHex = 0xFFD94E28L,
        lightBgHex = 0xFFF4F5F6L,
        darkBgHex = 0xFF0D0E10L,
        darkAccentHex = 0xFFFF6B4AL,
        widgetLightBg = 0xFFFFFFFF.toInt(),
        widgetLightAccent = 0xFFD94E28.toInt(),
        widgetDarkBg = 0xFF17191D.toInt(),
        widgetDarkAccent = 0xFFFF6B4A.toInt(),
    ),
    MIDNIGHT(
        label = "Midnight Gold",
        subtitle = "Deep indigo & champagne",
        lightPrimaryHex = 0xFF1E2240L,
        lightAccentHex = 0xFFB8860BL,
        lightBgHex = 0xFFF5F4F0L,
        darkBgHex = 0xFF090B14L,
        darkAccentHex = 0xFFF0C659L,
        widgetLightBg = 0xFFFAF9F5.toInt(),
        widgetLightAccent = 0xFFB8860B.toInt(),
        widgetDarkBg = 0xFF131728.toInt(),
        widgetDarkAccent = 0xFFF0C659.toInt(),
    ),
    SAKURA(
        label = "Sakura Rose",
        subtitle = "Blossom wine & slate",
        lightPrimaryHex = 0xFF8C2D4FL,
        lightAccentHex = 0xFFD95377L,
        lightBgHex = 0xFFFCF4F6L,
        darkBgHex = 0xFF170D12L,
        darkAccentHex = 0xFFFF85A8L,
        widgetLightBg = 0xFFFFF8FA.toInt(),
        widgetLightAccent = 0xFFD95377.toInt(),
        widgetDarkBg = 0xFF24151D.toInt(),
        widgetDarkAccent = 0xFFFF85A8.toInt(),
    ),
    MATCHA(
        label = "Matcha Mint",
        subtitle = "Soft tea & warm citrus",
        lightPrimaryHex = 0xFF3E6334L,
        lightAccentHex = 0xFFC87D1BL,
        lightBgHex = 0xFFF4F7F0L,
        darkBgHex = 0xFF0E140CL,
        darkAccentHex = 0xFFEBC058L,
        widgetLightBg = 0xFFF8FBF4.toInt(),
        widgetLightAccent = 0xFFC87D1B.toInt(),
        widgetDarkBg = 0xFF172114.toInt(),
        widgetDarkAccent = 0xFFEBC058.toInt(),
    ),
    ARCTIC(
        label = "Arctic Teal",
        subtitle = "Glacier cyan & tangerine",
        lightPrimaryHex = 0xFF0C5F66L,
        lightAccentHex = 0xFFD95D2BL,
        lightBgHex = 0xFFF0F7F7L,
        darkBgHex = 0xFF071314L,
        darkAccentHex = 0xFFFF8B5EL,
        widgetLightBg = 0xFFF5FBFB.toInt(),
        widgetLightAccent = 0xFFD95D2B.toInt(),
        widgetDarkBg = 0xFF102224.toInt(),
        widgetDarkAccent = 0xFFFF8B5E.toInt(),
    ),
    SAND(
        label = "Desert Sand",
        subtitle = "Limestone olive & rust",
        lightPrimaryHex = 0xFF5A5233L,
        lightAccentHex = 0xFFBC4F29L,
        lightBgHex = 0xFFF8F4EBL,
        darkBgHex = 0xFF14120DL,
        darkAccentHex = 0xFFF08A5DL,
        widgetLightBg = 0xFFFDFBF5.toInt(),
        widgetLightAccent = 0xFFBC4F29.toInt(),
        widgetDarkBg = 0xFF211E16.toInt(),
        widgetDarkAccent = 0xFFF08A5D.toInt(),
    ),
    COBALT(
        label = "Electric Cobalt",
        subtitle = "Ultramarine & volt amber",
        lightPrimaryHex = 0xFF1D4ED8L,
        lightAccentHex = 0xFFD97706L,
        lightBgHex = 0xFFF3F6FDL,
        darkBgHex = 0xFF090F1EL,
        darkAccentHex = 0xFFFBBF24L,
        widgetLightBg = 0xFFF8FAFF.toInt(),
        widgetLightAccent = 0xFF1D4ED8.toInt(),
        widgetDarkBg = 0xFF121C34.toInt(),
        widgetDarkAccent = 0xFF60A5FA.toInt(),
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
    ALL("All"),
    PRIORITY("High Priority"),
    STARRED("Starred"),
    TODAY("Today"),
    OVERDUE("Overdue"),
    UPCOMING("Upcoming"),
    COMPLETED("Past");
}

@Immutable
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

    private val soundByKey: Map<String, SoundOption> = bundledSounds.associateBy { it.key }

    fun byKey(key: String?): SoundOption =
        if (key == null) bundledSounds.first() else soundByKey[key] ?: bundledSounds.first()

    fun resolveKeyFlexible(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().lowercase().replace("-", "_").replace(" ", "_")
        soundByKey[cleaned]?.let { return it.key }
        bundledSounds.firstOrNull {
            it.label.lowercase().replace(" ", "_") == cleaned ||
                it.label.lowercase() == raw.trim().lowercase()
        }?.let { return it.key }
        return null
    }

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

/** Dedicated sound effects designed specifically for completing or dismissing a task. */
object VigilCompletionSounds {
    val options: List<SoundOption> = listOf(
        SoundOption("done_spark", "Ascending Spark", "Playful two-note pop · upbeat check-off", R.raw.sfx_done_spark),
        SoundOption("done_ding", "Crisp Ding", "Bright glass bell ping · classic clean done", R.raw.sfx_done_ding),
        SoundOption("done_bloom", "Warm Bloom", "Soft Major 9th harp roll · gentle reward", R.raw.sfx_done_bloom),
        SoundOption("done_triumph", "Victory Triad", "Celebratory four-note flourish · big win", R.raw.sfx_done_triumph),
        SoundOption("done_pop", "Velvet Pop", "Subtle tactile bubble pop · rapid checklists", R.raw.sfx_done_pop),
        SoundOption("done_zen", "Zen Bowl", "Calm singing-bowl shimmer · mindful finish", R.raw.sfx_done_zen),
    )

    private val optionByKey: Map<String, SoundOption> = options.associateBy { it.key }

    fun byKey(key: String?): SoundOption =
        if (key == null) options.first() else optionByKey[key] ?: options.first()
}

enum class UpdateChannel(val label: String, val description: String) {
    STABLE("Stable", "Only verified releases where every feature works. Receives update notifications."),
    PREVIEW("Unstable", "Test builds with incomplete or in-progress features. No update notifications.");

    companion object {
        fun fromName(name: String?): UpdateChannel =
            entries.firstOrNull { it.name == name } ?: STABLE
    }
}

@Immutable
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
    val pinScreenOnAlarm: Boolean = false,
    val defaultSnoozeMinutes: Int = 10,
    val snoozePresets: List<Int> = listOf(5, 10, 15, 30, 60),
    val maxAutoSnoozes: Int = 3,
    val defaultPreReminders: List<Int> = listOf(30, 15, 5),
    val stickyNotifications: Boolean = true,
    val repostOnSwipe: Boolean = true,
    val nagQuietHoursEnabled: Boolean = false,
    val nagQuietStartHour: Int = 23,
    val nagQuietEndHour: Int = 7,
    val defaultDeliveryMode: DeliveryMode = DeliveryMode.PERSISTENT,
    val confirmDelete: Boolean = true,
    val taskCompletionSoundEnabled: Boolean = true,
    val taskCompletionSoundKey: String = "done_spark",
    val autoCheckUpdatesEnabled: Boolean = true,
    val updateChannel: UpdateChannel = UpdateChannel.STABLE,
    val updateIgnoredVersionKey: String = "",
    val updateRemindAfterMillis: Long = 0L,
    val updateLastCheckMillis: Long = 0L,
    val updateLastNotifiedVersionKey: String = "",
    val assistantCustomInstructions: String = "",
    val assistantClarifyEnabled: Boolean = true,
    val assistantWebSearchEnabled: Boolean = true,
    val assistantWebSearchOrder: List<String> = WebSearchBackend.defaultOrderNames,
    val assistantWebSearchDisabled: Set<String> = emptySet(),
)

enum class WebSearchBackend(val displayName: String, val shortLabel: String) {
    TAVILY("Tavily", "Tavily"),
    DUCKDUCKGO("DuckDuckGo", "DuckDuckGo"),
    GEMINI_GROUNDING("Gemini Google Search", "Gemini Search");

    companion object {
        val defaultOrder: List<WebSearchBackend> = listOf(TAVILY, DUCKDUCKGO, GEMINI_GROUNDING)
        val defaultOrderNames: List<String> = defaultOrder.map { it.name }

        fun fromName(raw: String?): WebSearchBackend? =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }

        fun normalizeOrder(rawNames: List<String>): List<WebSearchBackend> {
            val resolved = rawNames.mapNotNull { fromName(it) }.distinct().toMutableList()
            defaultOrder.forEach { if (it !in resolved) resolved.add(it) }
            return resolved
        }

        fun normalizeDisabled(rawNames: Set<String>): Set<WebSearchBackend> =
            rawNames.mapNotNull { fromName(it) }.toSet()
    }
}
