package com.example.ui.screens

import android.content.ComponentName
import android.content.Intent
import android.appwidget.AppWidgetManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.AlarmSettings
import com.example.data.local.AppPalette
import com.example.data.local.DeliveryMode
import com.example.data.local.DismissMode
import com.example.data.local.ThemeMode
import com.example.data.local.TimeoutAction
import com.example.data.local.VibrationPattern
import com.example.data.local.VigilSoundCatalog
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.VigilThemeTokens
import com.example.util.TimeFormatters
import com.example.widget.NextAlarmWidgetProvider
import com.example.widget.TodayListWidgetProvider
import com.example.widget.WidgetConfigureActivity
import com.example.widget.WidgetUpdater

@Composable
internal fun SettingsCard(
    title: String,
    icon: ImageVector,
    accent: Color,
    content: @Composable () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                }
                Text(title, style = MaterialTheme.typography.titleLarge)
            }
            content()
        }
    }
}

@Composable
internal fun GuidedPermissionRow(
    label: String,
    isGranted: Boolean,
    description: String,
    statusText: String? = null,
    buttonLabel: String? = null,
    onShowGuide: () -> Unit,
) {
    val semantic = VigilThemeTokens.colors
    val tint = if (isGranted) semantic.success else semantic.medium
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (isGranted) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = onShowGuide) {
            Text(
                text = buttonLabel ?: if (isGranted) (statusText ?: "OK") else "How to fix",
                color = if (isGranted) semantic.success else MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AlarmAudioCard(
    settings: AlarmSettings,
    onUpdateSettings: ((AlarmSettings) -> AlarmSettings) -> Unit,
    onPickAlarmSound: () -> Unit,
) {
    val semantic = VigilThemeTokens.colors
    SettingsCard(title = "Alarm Audio & Duration", icon = Icons.Rounded.Alarm, accent = semantic.critical) {
        SoundSelectRow(
            label = "Default alarm sound",
            soundLabel = VigilSoundCatalog.byKey(settings.defaultAlarmSoundKey).label,
            onClick = onPickAlarmSound,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text("Ring duration before timeout", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(30, 60, 120, 300, 600, 0).forEach { sec ->
                FilterChip(
                    selected = settings.alarmTimeoutSeconds == sec,
                    onClick = { onUpdateSettings { it.copy(alarmTimeoutSeconds = sec) } },
                    label = { Text(TimeFormatters.formatDurationSeconds(sec)) },
                )
            }
        }

        Text("When alarm times out", style = MaterialTheme.typography.titleSmall)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TimeoutAction.entries.forEach { action ->
                val selected = settings.timeoutAction == action
                Surface(
                    onClick = { onUpdateSettings { it.copy(timeoutAction = action) } },
                    color = if (selected) semantic.critical.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(12.dp),
                    border = if (selected) BorderStroke(1.2.dp, semantic.critical) else null,
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                        Text(action.label, style = MaterialTheme.typography.titleSmall)
                        Text(action.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        Text("Volume fade-in", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0 to "Off", 10 to "10s", 15 to "15s", 30 to "30s", 60 to "60s").forEach { (sec, label) ->
                FilterChip(
                    selected = settings.fadeInSeconds == sec,
                    onClick = { onUpdateSettings { it.copy(fadeInSeconds = sec) } },
                    label = { Text(label) },
                )
            }
        }

        Text("Dismissal safeguard", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DismissMode.entries.forEach { dm ->
                FilterChip(
                    selected = settings.dismissMode == dm,
                    onClick = { onUpdateSettings { it.copy(dismissMode = dm) } },
                    label = { Text(dm.label) },
                )
            }
        }

        SwitchRow(
            title = "Override silent / ring mode",
            subtitle = "Uses dedicated Alarm audio stream so alerts stay audible",
            checked = settings.overrideSilentMode,
            onCheckedChange = { c -> onUpdateSettings { it.copy(overrideSilentMode = c) } },
        )
        SwitchRow(
            title = "Keep screen awake while ringing",
            subtitle = "Prevents display timeout until you respond",
            checked = settings.keepScreenOn,
            onCheckedChange = { c -> onUpdateSettings { it.copy(keepScreenOn = c) } },
        )
        SwitchRow(
            title = "Strict alarm guard (no easy exit)",
            subtitle = "Re-alerts and brings the alarm right back if minimized without Snooze, Complete, or Dismiss",
            checked = settings.strictAlarmGuard,
            onCheckedChange = { c -> onUpdateSettings { it.copy(strictAlarmGuard = c) } },
        )
        SwitchRow(
            title = "Pin screen while ringing",
            subtitle = "Also uses Android Screen Pinning on top of Accessibility Guard to block home/recents swipes",
            checked = settings.pinScreenOnAlarm,
            onCheckedChange = { c -> onUpdateSettings { it.copy(pinScreenOnAlarm = c) } },
        )
        SwitchRow(
            title = "Vibration",
            subtitle = "Vibrate alongside warning audio",
            checked = settings.vibrationEnabled,
            onCheckedChange = { c -> onUpdateSettings { it.copy(vibrationEnabled = c) } },
        )
        if (settings.vibrationEnabled) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                VibrationPattern.entries.forEach { vp ->
                    FilterChip(
                        selected = settings.vibrationPattern == vp,
                        onClick = { onUpdateSettings { it.copy(vibrationPattern = vp) } },
                        label = { Text(vp.label) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SnoozeAndPreRemindersCard(
    settings: AlarmSettings,
    onUpdateSettings: ((AlarmSettings) -> AlarmSettings) -> Unit,
) {
    val semantic = VigilThemeTokens.colors
    SettingsCard(title = "Snooze & Pre-Reminders", icon = Icons.Rounded.Snooze, accent = semantic.medium) {
        Text("Default snooze duration", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(3, 5, 10, 15, 20, 30).forEach { min ->
                FilterChip(
                    selected = settings.defaultSnoozeMinutes == min,
                    onClick = { onUpdateSettings { it.copy(defaultSnoozeMinutes = min) } },
                    label = { Text("${min}m") },
                )
            }
        }

        Text("Quick snooze buttons on alarm screen", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(3, 5, 10, 15, 20, 30, 45, 60).forEach { min ->
                val active = settings.snoozePresets.contains(min)
                FilterChip(
                    selected = active,
                    onClick = {
                        onUpdateSettings { s ->
                            val next = if (active && s.snoozePresets.size > 1) s.snoozePresets - min
                            else (s.snoozePresets + min).distinct().sorted()
                            s.copy(snoozePresets = next)
                        }
                    },
                    label = { Text(TimeFormatters.formatSnoozeChip(min)) },
                )
            }
        }

        Text("Max auto-snooze repeats", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(1, 2, 3, 5, 10).forEach { count ->
                FilterChip(
                    selected = settings.maxAutoSnoozes == count,
                    onClick = { onUpdateSettings { it.copy(maxAutoSnoozes = count) } },
                    label = { Text("${count}×") },
                )
            }
        }

        Text("Default pre-reminders for new priority tasks", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(5, 10, 15, 30, 60, 120).forEach { min ->
                val active = settings.defaultPreReminders.contains(min)
                FilterChip(
                    selected = active,
                    onClick = {
                        onUpdateSettings { s ->
                            val next = if (active) s.defaultPreReminders - min
                            else (s.defaultPreReminders + min).distinct().sortedDescending()
                            s.copy(defaultPreReminders = next)
                        }
                    },
                    label = { Text(TimeFormatters.formatMinutesChip(min)) },
                )
            }
        }

        Text("Default alert mode for new tasks", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DeliveryMode.entries.forEach { mode ->
                FilterChip(
                    selected = settings.defaultDeliveryMode == mode,
                    onClick = { onUpdateSettings { it.copy(defaultDeliveryMode = mode) } },
                    label = { Text(mode.label.substringBefore(" ")) },
                )
            }
        }
    }
}

@Composable
internal fun PersistentNotificationsCard(
    settings: AlarmSettings,
    onUpdateSettings: ((AlarmSettings) -> AlarmSettings) -> Unit,
    onPickNotifSound: () -> Unit,
) {
    val semantic = VigilThemeTokens.colors
    SettingsCard(title = "Persistent Notifications", icon = Icons.Rounded.NotificationsActive, accent = semantic.low) {
        SoundSelectRow(
            label = "Default notification sound",
            soundLabel = VigilSoundCatalog.byKey(settings.defaultNotifSoundKey).label,
            onClick = onPickNotifSound,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SwitchRow(
            title = "Resist Clear All button",
            subtitle = "Pins reminders as ongoing alerts so clearing your shade won't lose them",
            checked = settings.stickyNotifications,
            onCheckedChange = { c -> onUpdateSettings { it.copy(stickyNotifications = c) } },
        )
        SwitchRow(
            title = "Re-post if accidentally swiped",
            subtitle = "Automatically brings back incomplete pinned reminders until Done or Rescheduled",
            checked = settings.repostOnSwipe,
            onCheckedChange = { c -> onUpdateSettings { it.copy(repostOnSwipe = c) } },
        )
        SwitchRow(
            title = "Confirm before deleting tasks",
            subtitle = "Show confirmation dialog before deleting tasks & canceling alarms",
            checked = settings.confirmDelete,
            onCheckedChange = { c -> onUpdateSettings { it.copy(confirmDelete = c) } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun QuietHoursCard(
    settings: AlarmSettings,
    onUpdateSettings: ((AlarmSettings) -> AlarmSettings) -> Unit,
) {
    val semantic = VigilThemeTokens.colors
    var pickingStart by remember { mutableStateOf(false) }
    var pickingEnd by remember { mutableStateOf(false) }

    SettingsCard(title = "Quiet Hours & Sleep Protection", icon = Icons.Rounded.Bedtime, accent = semantic.medium) {
        SwitchRow(
            title = "Pause notifications during sleep",
            subtitle = if (settings.quietHoursEnabled) {
                "Quiet ${TimeFormatters.formatMinutesOfDay(settings.quietHoursStartMinutes)} – ${TimeFormatters.formatMinutesOfDay(settings.quietHoursEndMinutes)} · nagging nudges automatically shift into usable daytime hours."
            } else {
                "Disabled · nagging nudges and notifications can arrive anytime, including overnight."
            },
            checked = settings.quietHoursEnabled,
            onCheckedChange = { c -> onUpdateSettings { it.copy(quietHoursEnabled = c) } },
        )

        if (settings.quietHoursEnabled) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { pickingStart = true },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quiet_hours_start_btn"),
                ) {
                    Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Column {
                        Text("Starts", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(TimeFormatters.formatMinutesOfDay(settings.quietHoursStartMinutes), style = MonoTimeStyle, maxLines = 1)
                    }
                }
                OutlinedButton(
                    onClick = { pickingEnd = true },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quiet_hours_end_btn"),
                ) {
                    Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Column {
                        Text("Ends", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(TimeFormatters.formatMinutesOfDay(settings.quietHoursEndMinutes), style = MonoTimeStyle, maxLines = 1)
                    }
                }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    Triple("11 PM–7 AM", 23 * 60, 7 * 60),
                    Triple("12–8 AM", 0, 8 * 60),
                    Triple("1–9 AM", 60, 9 * 60),
                    Triple("2–10 AM", 120, 10 * 60),
                ).forEach { (label, sMin, eMin) ->
                    val selected = settings.quietHoursStartMinutes == sMin && settings.quietHoursEndMinutes == eMin
                    FilterChip(
                        selected = selected,
                        onClick = {
                            onUpdateSettings { it.copy(quietHoursStartMinutes = sMin, quietHoursEndMinutes = eMin) }
                        },
                        label = { Text(label) },
                    )
                }
            }

            SwitchRow(
                title = "Allow wake-up alarms during Quiet Hours",
                subtitle = "Lets explicit full-screen alarms still ring while keeping nagging nudges & reminders quiet",
                checked = settings.quietHoursAllowAlarms,
                onCheckedChange = { c -> onUpdateSettings { it.copy(quietHoursAllowAlarms = c) } },
            )
            Text(
                text = "Smart daytime scheduling: weekly or overnight nagging nudges never fire at bare midnight — they move to ${TimeFormatters.formatMinutesOfDay(settings.quietHoursEndMinutes)} (or right before ${TimeFormatters.formatMinutesOfDay(settings.quietHoursStartMinutes)} if a task expires while you sleep).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (pickingStart) {
        val state = rememberTimePickerState(
            initialHour = settings.quietHoursStartMinutes / 60,
            initialMinute = settings.quietHoursStartMinutes % 60,
        )
        AlertDialog(
            onDismissRequest = { pickingStart = false },
            title = { Text("Quiet Hours Start") },
            text = { TimePicker(state = state) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onUpdateSettings { it.copy(quietHoursStartMinutes = state.hour * 60 + state.minute) }
                        pickingStart = false
                    }
                ) { Text("Set") }
            },
            dismissButton = {
                TextButton(onClick = { pickingStart = false }) { Text("Cancel") }
            },
        )
    }

    if (pickingEnd) {
        val state = rememberTimePickerState(
            initialHour = settings.quietHoursEndMinutes / 60,
            initialMinute = settings.quietHoursEndMinutes % 60,
        )
        AlertDialog(
            onDismissRequest = { pickingEnd = false },
            title = { Text("Quiet Hours End") },
            text = { TimePicker(state = state) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onUpdateSettings { it.copy(quietHoursEndMinutes = state.hour * 60 + state.minute) }
                        pickingEnd = false
                    }
                ) { Text("Set") }
            },
            dismissButton = {
                TextButton(onClick = { pickingEnd = false }) { Text("Cancel") }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppearanceCard(
    settings: AlarmSettings,
    onUpdateSettings: ((AlarmSettings) -> AlarmSettings) -> Unit,
) {
    SettingsCard(title = "Appearance", icon = Icons.Rounded.Palette, accent = MaterialTheme.colorScheme.primary) {
        Text("Theme mode", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemeMode.entries.forEach { mode ->
                FilterChip(
                    selected = settings.themeMode == mode,
                    onClick = { onUpdateSettings { it.copy(themeMode = mode) } },
                    label = { Text(mode.label) },
                )
            }
        }
        Text("Color palette", style = MaterialTheme.typography.titleSmall)
        Text(
            text = if (settings.dynamicColor) {
                "Wallpaper Dynamic Color is currently active. Tap any palette below to switch immediately — widgets sync automatically."
            } else {
                "Choose a curated Light & Dark palette. Home screen widgets following app theme update automatically."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AppPalette.entries.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    pair.forEach { palette ->
                        val selected = !settings.dynamicColor && settings.appPalette == palette
                        PaletteSwatchCard(
                            palette = palette,
                            selected = selected,
                            dimmed = settings.dynamicColor,
                            onClick = {
                                onUpdateSettings {
                                    it.copy(appPalette = palette, dynamicColor = false)
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SwitchRow(
            title = "Material You Dynamic Color",
            subtitle = "Blend system wallpaper tones on Android 12+",
            checked = settings.dynamicColor,
            onCheckedChange = { checked -> onUpdateSettings { it.copy(dynamicColor = checked) } },
        )
    }
}

@Composable
private fun PaletteSwatchCard(
    palette: AppPalette,
    selected: Boolean,
    dimmed: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        onClick = onClick,
        color = if (selected) accent.copy(alpha = 0.09f) else MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = if (selected) 1.8.dp else 1.dp,
            color = if (selected) accent else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = modifier
            .alpha(if (dimmed) 0.72f else 1f)
            .testTag("palette_card_${palette.name.lowercase()}"),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                // Split light/dark swatch preview dots
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(Color(palette.lightPrimaryHex)),
                    )
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(Color(palette.lightAccentHex)),
                    )
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(Color(palette.darkBgHex)),
                    )
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(Color(palette.darkAccentHex)),
                    )
                }
                if (selected) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected palette",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
            }
            Column {
                Text(
                    text = palette.label,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = palette.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun WidgetsManagerCard() {
    val context = LocalContext.current
    SettingsCard(title = "Home Screen Widgets", icon = Icons.Rounded.Palette, accent = MaterialTheme.colorScheme.secondary) {
        Text(
            text = "Customize colors, opacity, corner shape (Rounded, Beveled Cut, Notched, Sharp), and radius per widget. Inner padding adjusts automatically so header text always stays inside the shape.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val widgetManager = AppWidgetManager.getInstance(context)
        val todayIds = widgetManager.getAppWidgetIds(ComponentName(context, TodayListWidgetProvider::class.java))
        val nextIds = widgetManager.getAppWidgetIds(ComponentName(context, NextAlarmWidgetProvider::class.java))
        val allIds = todayIds.map { it to "Tasks Widget" } + nextIds.map { it to "Next Alarm Widget" }

        if (allIds.isNotEmpty()) {
            allIds.forEachIndexed { idx, (id, label) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("$label #${idx + 1}", style = MaterialTheme.typography.titleSmall)
                    TextButton(
                        onClick = {
                            val i = Intent(context, WidgetConfigureActivity::class.java).apply {
                                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                            }
                            context.startActivity(i)
                        },
                    ) {
                        Text("Customize")
                    }
                }
            }
        } else {
            Text(
                text = "Add a Vigil widget from your home screen launcher to customize its colors and corner shape here.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedButton(
            onClick = { WidgetUpdater.updateAllWidgets(context) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        ) {
            Text("Refresh & Sync All Widgets")
        }
    }
}

@Composable
internal fun GoogleTasksImportCard(onOpenImport: () -> Unit) {
    SettingsCard(
        title = "Google Tasks Import",
        icon = Icons.Rounded.CloudDownload,
        accent = MaterialTheme.colorScheme.secondary,
    ) {
        Text(
            text = "Import directly from Google Tasks without a server using on-device OAuth or a Google Takeout Tasks.json export. Review every task and assign Vigil priorities and alert types before saving.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
            onClick = onOpenImport,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(12.dp),
        ) {
            Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Import & Prioritize Tasks")
        }
    }
}

@Composable
internal fun LocalBackupCard(
    onExport: () -> Unit,
    onImport: () -> Unit,
) {
    SettingsCard(title = "Local Backup & Restore", icon = Icons.Rounded.Download, accent = MaterialTheme.colorScheme.primary) {
        Text(
            text = "Tasks are stored privately on this device. Export a JSON snapshot anytime to back up or move your lists.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onExport,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Export JSON")
            }
            OutlinedButton(
                onClick = onImport,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Import JSON")
            }
        }
    }
}

@Composable
private fun SoundSelectRow(
    label: String,
    soundLabel: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleSmall)
                Text(soundLabel, style = MonoTimeStyle, color = MaterialTheme.colorScheme.primary)
            }
            Text("Change", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
internal fun TaskCompletionSoundCard(
    settings: AlarmSettings,
    onUpdateSettings: ((AlarmSettings) -> AlarmSettings) -> Unit,
    onPickCompletionSound: () -> Unit,
) {
    val semantic = VigilThemeTokens.colors
    SettingsCard(title = "Task Sound Effect", icon = Icons.Rounded.MusicNote, accent = semantic.success) {
        SwitchRow(
            title = "Completion & dismiss sound",
            subtitle = "Play a sound when completing or dismissing a task, or tapping the widget circle",
            checked = settings.taskCompletionSoundEnabled,
            onCheckedChange = { c -> onUpdateSettings { it.copy(taskCompletionSoundEnabled = c) } },
        )
        if (settings.taskCompletionSoundEnabled) {
            SoundSelectRow(
                label = "Completion soundtrack",
                soundLabel = com.example.data.local.VigilCompletionSounds.byKey(settings.taskCompletionSoundKey).label,
                onClick = onPickCompletionSound,
            )
        }
    }
}

