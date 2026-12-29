package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.local.AlarmSettings
import com.example.data.local.AppPalette
import com.example.data.local.DeliveryMode
import com.example.data.local.DismissMode
import com.example.data.local.ThemeMode
import com.example.data.local.TimeoutAction
import com.example.data.local.UpdateChannel
import com.example.data.local.VibrationPattern
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.vigilDataStore: DataStore<Preferences> by preferencesDataStore(name = "vigil_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val APP_PALETTE = stringPreferencesKey("app_palette")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val DEFAULT_ALARM_SOUND = stringPreferencesKey("default_alarm_sound")
        val DEFAULT_NOTIF_SOUND = stringPreferencesKey("default_notif_sound")
        val ALARM_TIMEOUT_SEC = intPreferencesKey("alarm_timeout_sec")
        val TIMEOUT_ACTION = stringPreferencesKey("timeout_action")
        val FADE_IN_SEC = intPreferencesKey("fade_in_sec")
        val VIBRATION_ENABLED = booleanPreferencesKey("vibration_enabled")
        val VIBRATION_PATTERN = stringPreferencesKey("vibration_pattern")
        val DISMISS_MODE = stringPreferencesKey("dismiss_mode")
        val OVERRIDE_SILENT = booleanPreferencesKey("override_silent")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val STRICT_ALARM_GUARD = booleanPreferencesKey("strict_alarm_guard")
        val PIN_SCREEN_ON_ALARM = booleanPreferencesKey("pin_screen_on_alarm_opt_in")
        val DEFAULT_SNOOZE_MIN = intPreferencesKey("default_snooze_min")
        val SNOOZE_PRESETS = stringPreferencesKey("snooze_presets")
        val MAX_AUTO_SNOOZES = intPreferencesKey("max_auto_snoozes")
        val DEFAULT_PRE_REMINDERS = stringPreferencesKey("default_pre_reminders")
        val STICKY_NOTIFS = booleanPreferencesKey("sticky_notifs")
        val REPOST_ON_SWIPE = booleanPreferencesKey("repost_on_swipe")
        val NAG_QUIET_HOURS_ENABLED = booleanPreferencesKey("nag_quiet_hours_enabled")
        val NAG_QUIET_START_HOUR = intPreferencesKey("nag_quiet_start_hour")
        val NAG_QUIET_END_HOUR = intPreferencesKey("nag_quiet_end_hour")
        val DEFAULT_DELIVERY = stringPreferencesKey("default_delivery")
        val CONFIRM_DELETE = booleanPreferencesKey("confirm_delete")
        val TASK_COMPLETION_ENABLED = booleanPreferencesKey("task_completion_enabled")
        val TASK_COMPLETION_SOUND = stringPreferencesKey("task_completion_sound")
        val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        val UPDATE_CHANNEL = stringPreferencesKey("update_channel")
        val UPDATE_IGNORED_KEY = stringPreferencesKey("update_ignored_version_key")
        val UPDATE_REMIND_AFTER = longPreferencesKey("update_remind_after_millis")
        val UPDATE_LAST_CHECK = longPreferencesKey("update_last_check_millis")
        val UPDATE_LAST_NOTIFIED_KEY = stringPreferencesKey("update_last_notified_version_key")
        val ASSISTANT_CUSTOM_INSTRUCTIONS = stringPreferencesKey("assistant_custom_instructions")
        val ASSISTANT_CLARIFY_ENABLED = booleanPreferencesKey("assistant_clarify_enabled")
        val ASSISTANT_WEB_SEARCH_ENABLED = booleanPreferencesKey("assistant_web_search_enabled")
        val ASSISTANT_WEB_SEARCH_ORDER = stringPreferencesKey("assistant_web_search_order")
        val ASSISTANT_WEB_SEARCH_DISABLED = stringPreferencesKey("assistant_web_search_disabled")
    }

    val settingsFlow: Flow<AlarmSettings> = context.vigilDataStore.data.map { prefs ->
        val defaultSettings = AlarmSettings()
        AlarmSettings(
            themeMode = ThemeMode.fromName(prefs[Keys.THEME_MODE] ?: defaultSettings.themeMode.name),
            appPalette = AppPalette.fromName(prefs[Keys.APP_PALETTE] ?: defaultSettings.appPalette.name),
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: defaultSettings.dynamicColor,
            defaultAlarmSoundKey = prefs[Keys.DEFAULT_ALARM_SOUND] ?: defaultSettings.defaultAlarmSoundKey,
            defaultNotifSoundKey = prefs[Keys.DEFAULT_NOTIF_SOUND] ?: defaultSettings.defaultNotifSoundKey,
            alarmTimeoutSeconds = prefs[Keys.ALARM_TIMEOUT_SEC] ?: defaultSettings.alarmTimeoutSeconds,
            timeoutAction = TimeoutAction.fromName(prefs[Keys.TIMEOUT_ACTION] ?: defaultSettings.timeoutAction.name),
            fadeInSeconds = prefs[Keys.FADE_IN_SEC] ?: defaultSettings.fadeInSeconds,
            vibrationEnabled = prefs[Keys.VIBRATION_ENABLED] ?: defaultSettings.vibrationEnabled,
            vibrationPattern = VibrationPattern.fromName(
                prefs[Keys.VIBRATION_PATTERN] ?: defaultSettings.vibrationPattern.name
            ),
            dismissMode = DismissMode.fromName(prefs[Keys.DISMISS_MODE] ?: defaultSettings.dismissMode.name),
            overrideSilentMode = prefs[Keys.OVERRIDE_SILENT] ?: defaultSettings.overrideSilentMode,
            keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: defaultSettings.keepScreenOn,
            strictAlarmGuard = prefs[Keys.STRICT_ALARM_GUARD] ?: defaultSettings.strictAlarmGuard,
            pinScreenOnAlarm = prefs[Keys.PIN_SCREEN_ON_ALARM] ?: defaultSettings.pinScreenOnAlarm,
            defaultSnoozeMinutes = prefs[Keys.DEFAULT_SNOOZE_MIN] ?: defaultSettings.defaultSnoozeMinutes,
            snoozePresets = prefs[Keys.SNOOZE_PRESETS]
                ?.split(",")
                ?.mapNotNull { it.trim().toIntOrNull() }
                ?.filter { it in 1..240 }
                ?.distinct()
                ?.sorted()
                ?.takeIf { it.isNotEmpty() }
                ?: defaultSettings.snoozePresets,
            maxAutoSnoozes = prefs[Keys.MAX_AUTO_SNOOZES] ?: defaultSettings.maxAutoSnoozes,
            defaultPreReminders = prefs[Keys.DEFAULT_PRE_REMINDERS]
                ?.let { csv ->
                    if (csv.isBlank()) emptyList()
                    else csv.split(",").mapNotNull { it.trim().toIntOrNull() }.filter { it > 0 }.distinct().sortedDescending()
                } ?: defaultSettings.defaultPreReminders,
            stickyNotifications = prefs[Keys.STICKY_NOTIFS] ?: defaultSettings.stickyNotifications,
            repostOnSwipe = prefs[Keys.REPOST_ON_SWIPE] ?: defaultSettings.repostOnSwipe,
            nagQuietHoursEnabled = prefs[Keys.NAG_QUIET_HOURS_ENABLED] ?: defaultSettings.nagQuietHoursEnabled,
            nagQuietStartHour = (prefs[Keys.NAG_QUIET_START_HOUR] ?: defaultSettings.nagQuietStartHour).coerceIn(0, 23),
            nagQuietEndHour = (prefs[Keys.NAG_QUIET_END_HOUR] ?: defaultSettings.nagQuietEndHour).coerceIn(0, 23),
            defaultDeliveryMode = DeliveryMode.fromName(
                prefs[Keys.DEFAULT_DELIVERY] ?: defaultSettings.defaultDeliveryMode.name
            ),
            confirmDelete = prefs[Keys.CONFIRM_DELETE] ?: defaultSettings.confirmDelete,
            taskCompletionSoundEnabled = prefs[Keys.TASK_COMPLETION_ENABLED] ?: defaultSettings.taskCompletionSoundEnabled,
            taskCompletionSoundKey = prefs[Keys.TASK_COMPLETION_SOUND] ?: defaultSettings.taskCompletionSoundKey,
            autoCheckUpdatesEnabled = prefs[Keys.AUTO_CHECK_UPDATES] ?: defaultSettings.autoCheckUpdatesEnabled,
            updateChannel = UpdateChannel.fromName(prefs[Keys.UPDATE_CHANNEL] ?: defaultSettings.updateChannel.name),
            updateIgnoredVersionKey = prefs[Keys.UPDATE_IGNORED_KEY] ?: defaultSettings.updateIgnoredVersionKey,
            updateRemindAfterMillis = prefs[Keys.UPDATE_REMIND_AFTER] ?: defaultSettings.updateRemindAfterMillis,
            updateLastCheckMillis = prefs[Keys.UPDATE_LAST_CHECK] ?: defaultSettings.updateLastCheckMillis,
            updateLastNotifiedVersionKey = prefs[Keys.UPDATE_LAST_NOTIFIED_KEY] ?: defaultSettings.updateLastNotifiedVersionKey,
            assistantCustomInstructions = prefs[Keys.ASSISTANT_CUSTOM_INSTRUCTIONS] ?: defaultSettings.assistantCustomInstructions,
            assistantClarifyEnabled = prefs[Keys.ASSISTANT_CLARIFY_ENABLED] ?: defaultSettings.assistantClarifyEnabled,
            assistantWebSearchEnabled = prefs[Keys.ASSISTANT_WEB_SEARCH_ENABLED] ?: defaultSettings.assistantWebSearchEnabled,
            assistantWebSearchOrder = prefs[Keys.ASSISTANT_WEB_SEARCH_ORDER]
                ?.split(",")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.let { com.example.data.local.WebSearchBackend.normalizeOrder(it).map { b -> b.name } }
                ?: defaultSettings.assistantWebSearchOrder,
            assistantWebSearchDisabled = prefs[Keys.ASSISTANT_WEB_SEARCH_DISABLED]
                ?.split(",")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.toSet()
                ?.let { com.example.data.local.WebSearchBackend.normalizeDisabled(it).map { b -> b.name }.toSet() }
                ?: defaultSettings.assistantWebSearchDisabled,
        )
    }

    suspend fun getSettings(): AlarmSettings = settingsFlow.first()

    suspend fun update(transform: (AlarmSettings) -> AlarmSettings) {
        val current = getSettings()
        val updated = transform(current)
        context.vigilDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = updated.themeMode.name
            prefs[Keys.APP_PALETTE] = updated.appPalette.name
            prefs[Keys.DYNAMIC_COLOR] = updated.dynamicColor
            prefs[Keys.DEFAULT_ALARM_SOUND] = updated.defaultAlarmSoundKey
            prefs[Keys.DEFAULT_NOTIF_SOUND] = updated.defaultNotifSoundKey
            prefs[Keys.ALARM_TIMEOUT_SEC] = updated.alarmTimeoutSeconds
            prefs[Keys.TIMEOUT_ACTION] = updated.timeoutAction.name
            prefs[Keys.FADE_IN_SEC] = updated.fadeInSeconds
            prefs[Keys.VIBRATION_ENABLED] = updated.vibrationEnabled
            prefs[Keys.VIBRATION_PATTERN] = updated.vibrationPattern.name
            prefs[Keys.DISMISS_MODE] = updated.dismissMode.name
            prefs[Keys.OVERRIDE_SILENT] = updated.overrideSilentMode
            prefs[Keys.KEEP_SCREEN_ON] = updated.keepScreenOn
            prefs[Keys.STRICT_ALARM_GUARD] = updated.strictAlarmGuard
            prefs[Keys.PIN_SCREEN_ON_ALARM] = updated.pinScreenOnAlarm
            prefs[Keys.DEFAULT_SNOOZE_MIN] = updated.defaultSnoozeMinutes
            prefs[Keys.SNOOZE_PRESETS] = updated.snoozePresets.joinToString(",")
            prefs[Keys.MAX_AUTO_SNOOZES] = updated.maxAutoSnoozes
            prefs[Keys.DEFAULT_PRE_REMINDERS] = updated.defaultPreReminders.joinToString(",")
            prefs[Keys.STICKY_NOTIFS] = updated.stickyNotifications
            prefs[Keys.REPOST_ON_SWIPE] = updated.repostOnSwipe
            prefs[Keys.NAG_QUIET_HOURS_ENABLED] = updated.nagQuietHoursEnabled
            prefs[Keys.NAG_QUIET_START_HOUR] = updated.nagQuietStartHour.coerceIn(0, 23)
            prefs[Keys.NAG_QUIET_END_HOUR] = updated.nagQuietEndHour.coerceIn(0, 23)
            prefs[Keys.DEFAULT_DELIVERY] = updated.defaultDeliveryMode.name
            prefs[Keys.CONFIRM_DELETE] = updated.confirmDelete
            prefs[Keys.TASK_COMPLETION_ENABLED] = updated.taskCompletionSoundEnabled
            prefs[Keys.TASK_COMPLETION_SOUND] = updated.taskCompletionSoundKey
            prefs[Keys.AUTO_CHECK_UPDATES] = updated.autoCheckUpdatesEnabled
            prefs[Keys.UPDATE_CHANNEL] = updated.updateChannel.name
            prefs[Keys.UPDATE_IGNORED_KEY] = updated.updateIgnoredVersionKey
            prefs[Keys.UPDATE_REMIND_AFTER] = updated.updateRemindAfterMillis
            prefs[Keys.UPDATE_LAST_CHECK] = updated.updateLastCheckMillis
            prefs[Keys.UPDATE_LAST_NOTIFIED_KEY] = updated.updateLastNotifiedVersionKey
            prefs[Keys.ASSISTANT_CUSTOM_INSTRUCTIONS] = updated.assistantCustomInstructions.trim().take(2000)
            prefs[Keys.ASSISTANT_CLARIFY_ENABLED] = updated.assistantClarifyEnabled
            prefs[Keys.ASSISTANT_WEB_SEARCH_ENABLED] = updated.assistantWebSearchEnabled
            prefs[Keys.ASSISTANT_WEB_SEARCH_ORDER] =
                com.example.data.local.WebSearchBackend.normalizeOrder(updated.assistantWebSearchOrder)
                    .joinToString(",") { it.name }
            prefs[Keys.ASSISTANT_WEB_SEARCH_DISABLED] =
                com.example.data.local.WebSearchBackend.normalizeDisabled(updated.assistantWebSearchDisabled)
                    .joinToString(",") { it.name }
        }
    }
}
