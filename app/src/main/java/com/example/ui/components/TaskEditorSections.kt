package com.example.ui.components

import android.media.AudioAttributes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeMute
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.alarm.AlarmAudioPlayer
import com.example.data.local.AlarmSettings
import com.example.data.local.DeliveryMode
import com.example.data.local.DismissMode
import com.example.data.local.RecurrenceType
import com.example.data.local.SubtaskEntity
import com.example.data.local.VigilSoundCatalog
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.VigilThemeTokens
import com.example.util.TimeFormatters
import java.util.Calendar
import java.util.TimeZone

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TaskEditorNaggingSection(
    state: TaskEditorState,
    settings: AlarmSettings = AlarmSettings(),
) {
    val semantic = VigilThemeTokens.colors
    val nowMillis = remember { System.currentTimeMillis() }
    val effectiveStartMillis = state.nagWindowStartMillis ?: nowMillis
    val currentDurationMs = state.expirationTimeMillis?.let { (it - effectiveStartMillis).takeIf { d -> d > 0L } }
    val tonightEnd = remember(nowMillis) { TimeFormatters.endOfTodayMillis(nowMillis) }
    val next3Am = remember(nowMillis) { TimeFormatters.nextOccurrenceOfTimeMillis(3, 0, nowMillis) }

    EditorSectionHeader("Nagging Window")
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, semantic.critical.copy(alpha = 0.28f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Escalating Window",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.size(2.dp))
                    Text(
                        text = "Starts gentle, tightens toward your deadline: Simple → Pinned → Alarm.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.recurrence != RecurrenceType.NONE && (state.initialTask?.streakCount ?: 0) > 0) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        color = semantic.medium.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(99.dp),
                    ) {
                        Text(
                            text = "${state.initialTask?.streakCount} streak",
                            style = MonoTimeStyle,
                            color = semantic.medium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text(
                text = state.nagWindowStartMillis?.let {
                    "Window Starts: ${TimeFormatters.formatDateTimeCompact(it, nowMillis)}"
                } ?: "Window Starts: Right now",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FilterChip(
                    selected = state.nagWindowStartMillis == null,
                    onClick = { state.nagWindowStartMillis = null },
                    label = { Text("Now") },
                    modifier = Modifier.testTag("nag_start_now"),
                )
                FilterChip(
                    selected = state.nagWindowStartMillis != null,
                    onClick = { state.showWindowStartDatePicker = true },
                    label = {
                        Text(
                            state.nagWindowStartMillis?.let { TimeFormatters.formatDateLabel(it, nowMillis) }
                                ?: "Start Date",
                        )
                    },
                    leadingIcon = { Icon(Icons.Rounded.CalendarToday, contentDescription = null, modifier = Modifier.size(14.dp)) },
                    modifier = Modifier.testTag("nag_start_date"),
                )
                FilterChip(
                    selected = state.nagWindowStartMillis != null,
                    onClick = {
                        if (state.nagWindowStartMillis == null) {
                            state.nagWindowStartMillis = Calendar.getInstance().apply {
                                add(Calendar.HOUR_OF_DAY, 1)
                                set(Calendar.MINUTE, 0)
                                set(Calendar.SECOND, 0)
                                set(Calendar.MILLISECOND, 0)
                            }.timeInMillis
                        }
                        state.showWindowStartTimePicker = true
                    },
                    label = {
                        Text(
                            state.nagWindowStartMillis?.let { TimeFormatters.formatClockTime(it) }
                                ?: "Start Time",
                        )
                    },
                    leadingIcon = { Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(14.dp)) },
                    modifier = Modifier.testTag("nag_start_time"),
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text(
                text = state.expirationTimeMillis?.let {
                    val dur = TimeFormatters.formatIntervalFromMillis((it - effectiveStartMillis).coerceAtLeast(60_000L))
                    "Expires: ${TimeFormatters.formatDateTimeCompact(it, nowMillis)} ($dur window)"
                } ?: "Expires: No deadline (open-ended)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            val durationPresets = listOf(
                2L * 3_600_000L to "2h",
                6L * 3_600_000L to "6h",
                12L * 3_600_000L to "12h",
                24L * 3_600_000L to "24h",
                3L * 24L * 3_600_000L to "3d",
                7L * 24L * 3_600_000L to "7d",
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                durationPresets.forEach { (durMs, label) ->
                    val isSelected = currentDurationMs != null && kotlin.math.abs(currentDurationMs - durMs) < 60_000L
                    FilterChip(
                        selected = isSelected,
                        onClick = { state.expirationTimeMillis = effectiveStartMillis + durMs },
                        label = { Text(label) },
                        modifier = Modifier.testTag("nag_dur_$label"),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { state.showExpirationDatePicker = true },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("nag_end_date"),
                ) {
                    Icon(Icons.Rounded.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = state.expirationTimeMillis?.let { TimeFormatters.formatDateLabel(it, nowMillis) }
                            ?: "End Date",
                        maxLines = 1,
                    )
                }
                OutlinedButton(
                    onClick = {
                        if (state.expirationTimeMillis == null) {
                            state.expirationTimeMillis = effectiveStartMillis + 12L * 3_600_000L
                        }
                        state.showExpirationTimePicker = true
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("nag_end_time"),
                ) {
                    Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = state.expirationTimeMillis?.let { TimeFormatters.formatClockTime(it) }
                            ?: "End Time",
                        maxLines = 1,
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FilterChip(
                    selected = state.expirationTimeMillis?.let { kotlin.math.abs(it - tonightEnd) < 60_000L } == true,
                    onClick = { state.expirationTimeMillis = tonightEnd },
                    label = { Text("Tonight 11:59 PM") },
                )
                FilterChip(
                    selected = state.expirationTimeMillis?.let { kotlin.math.abs(it - next3Am) < 60_000L } == true,
                    onClick = { state.expirationTimeMillis = next3Am },
                    label = { Text("Next 3:00 AM") },
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            val warnColor = semantic.high
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (state.isSuperManualMode) warnColor.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.5.dp, if (state.isSuperManualMode) warnColor else MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { state.isSuperManualMode = !state.isSuperManualMode }
                    .testTag("nag_super_manual_mode_toggle"),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = warnColor,
                        modifier = Modifier.size(20.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "⚡ Super Manual Mode",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (state.isSuperManualMode) warnColor else MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (state.isSuperManualMode) "Advanced: Exactly determine reminder counts & exact stages." else "Tap to unlock precise manual reminder schedule control.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.isSuperManualMode,
                        onCheckedChange = { state.isSuperManualMode = it },
                    )
                }
            }

            if (state.isSuperManualMode) {
                Spacer(modifier = Modifier.height(4.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = warnColor.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, warnColor.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Exact Schedule Calibration",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = warnColor,
                        )
                        Text(
                            text = "Total Reminders: ${state.nagTotalCount} (Simple: ${state.nagSimpleEnd}, Pinned: ${state.nagPinnedEnd - state.nagSimpleEnd}, Alarm: ${state.nagAlarmCount})",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { if (state.nagTotalCount > 1) state.updateNagTotal(state.nagTotalCount - 1) },
                                modifier = Modifier.weight(1f),
                            ) { Text("Less Reminders") }
                            OutlinedButton(
                                onClick = { if (state.nagTotalCount < 30) state.updateNagTotal(state.nagTotalCount + 1) },
                                modifier = Modifier.weight(1f),
                            ) { Text("More Reminders") }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text(
                text = "Repeat This Whole Window (Optional)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                RecurrenceType.entries.forEach { r ->
                    FilterChip(
                        selected = state.recurrence == r,
                        onClick = { state.recurrence = r },
                        label = { Text(r.label) },
                        leadingIcon = if (state.recurrence == r && r != RecurrenceType.NONE) {
                            { Icon(Icons.Rounded.Repeat, contentDescription = null, modifier = Modifier.size(14.dp)) }
                        } else null,
                        modifier = Modifier.testTag("nag_repeat_${r.name.lowercase()}"),
                    )
                }
            }
            if (state.recurrence == RecurrenceType.CUSTOM_DAYS) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Repeat every", style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = { state.recurrenceIntervalDays = (state.recurrenceIntervalDays - 1).coerceAtLeast(1) }) {
                        Text("-")
                    }
                    Text("${state.recurrenceIntervalDays} days", style = MonoTimeStyle)
                    OutlinedButton(onClick = { state.recurrenceIntervalDays = (state.recurrenceIntervalDays + 1).coerceAtMost(365) }) {
                        Text("+")
                    }
                }
            }
        }
    }

    NaggingCurveEditor(
        state = state,
        settings = settings,
        nowMillis = nowMillis,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TaskEditorRegularScheduleSection(state: TaskEditorState) {
    if (state.dueTimeMillis == null) {
        Text(
            text = "Pick a date & time below to schedule this ${state.deliveryMode.label.lowercase()}.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.secondary,
        )
    }

    EditorSectionHeader("Target Date & Time")
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(
            onClick = { state.showDatePicker = true },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Rounded.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = state.dueTimeMillis?.let { TimeFormatters.formatDateLabel(it) } ?: "Pick Target Date",
                maxLines = 1,
            )
        }
        if (state.hasExactTime) {
            OutlinedButton(
                onClick = {
                    if (state.dueTimeMillis == null) state.dueTimeMillis = System.currentTimeMillis() + 3600_000L
                    state.showTimePicker = true
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = state.dueTimeMillis?.let { TimeFormatters.formatClockTime(it) } ?: "Pick Time",
                    maxLines = 1,
                )
            }
        }
    }

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val nowMs = System.currentTimeMillis()
        val horizonPresets = listOf(
            "Today" to TimeFormatters.endOfTodayMillis(nowMs),
            "Tomorrow" to TimeFormatters.endOfTomorrowMillis(nowMs),
            "This Week" to TimeFormatters.endOfWeekMillis(nowMs),
            "Next Week" to (nowMs + 7L * 24L * 60L * 60L * 1000L),
        )
        horizonPresets.forEach { (label, ts) ->
            FilterChip(
                selected = false,
                onClick = {
                    state.dueTimeMillis = ts
                    state.hasExactTime = false
                },
                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
            )
        }
        if (state.dueTimeMillis != null) {
            FilterChip(
                selected = false,
                onClick = { state.dueTimeMillis = null; state.hasExactTime = true },
                label = { Text("Clear Date", style = MaterialTheme.typography.labelSmall) },
                leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(14.dp)) },
            )
        }
    }

    if (state.dueTimeMillis != null) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Exact Time Alarm",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (state.hasExactTime) "Rings and alerts at specific clock time." else "Target date only (no exact alarm).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = state.hasExactTime,
                onCheckedChange = { checked ->
                    state.hasExactTime = checked
                    if (checked && state.dueTimeMillis != null) {
                        state.showTimePicker = true
                    }
                },
                modifier = Modifier.testTag("exact_time_switch"),
            )
        }

        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Re-notify When Overdue",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "If ignored or left uncompleted past due time, re-alert every ${TimeFormatters.formatIntervalCompact(state.renotifyIntervalMinutes)}.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.isRenotifyOverdue,
                        onCheckedChange = { state.isRenotifyOverdue = it },
                        modifier = Modifier.testTag("task_renotify_overdue_switch"),
                    )
                }
                if (state.isRenotifyOverdue) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text("Re-notify interval", style = MaterialTheme.typography.labelMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf(15 to "15m", 30 to "30m", 60 to "1h", 120 to "2h", 240 to "4h").forEach { (mins, label) ->
                            FilterChip(
                                selected = state.renotifyIntervalMinutes == mins,
                                onClick = {
                                    state.renotifyIntervalMinutes = mins
                                    state.renotifyCustomText = mins.toString()
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag("renotify_preset_$mins"),
                            )
                        }
                    }
                    OutlinedTextField(
                        value = state.renotifyCustomText,
                        onValueChange = { raw ->
                            val digits = raw.filter(Char::isDigit).take(4)
                            state.renotifyCustomText = digits
                            digits.toIntOrNull()?.let { parsed ->
                                if (parsed in 1..1440) state.renotifyIntervalMinutes = parsed
                            }
                        },
                        label = { Text("Custom minutes (1–1440)") },
                        suffix = { Text("min") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("task_renotify_minutes_input"),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TaskEditorAlertOptionsSection(
    state: TaskEditorState,
    previewKey: String,
    isPreviewPlaying: Boolean,
) {
    val context = LocalContext.current

    if (!state.isNagging && state.dueTimeMillis != null) {
        EditorSectionHeader("Pre-Reminders (before due time)")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(5, 10, 15, 30, 60, 120, 1440).forEach { min ->
                val selected = state.preReminders.contains(min)
                FilterChip(
                    selected = selected,
                    onClick = {
                        if (selected) state.preReminders.remove(min) else state.preReminders.add(min)
                    },
                    label = { Text(TimeFormatters.formatMinutesChip(min)) },
                )
            }
            FilterChip(
                selected = false,
                onClick = { state.showCustomPreDialog = true },
                label = { Text("+ Custom") },
            )
        }
    }

    EditorSectionHeader("Unique Alert Sound")
    Surface(
        onClick = { state.showSoundPicker = true },
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = VigilSoundCatalog.displayLabel(state.soundKey, state.customSoundUri, state.customSoundLabel),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Tap to preview or assign custom audio",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(Icons.Rounded.PlayArrow, contentDescription = "Choose sound")
        }
    }

    val showAlarmAudioControls = if (state.isNagging) {
        state.nagAlarmCount > 0
    } else {
        state.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM
    }
    if (showAlarmAudioControls) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = when {
                                state.alarmVolumePercent <= 20 -> Icons.AutoMirrored.Rounded.VolumeMute
                                state.alarmVolumePercent <= 60 -> Icons.AutoMirrored.Rounded.VolumeDown
                                else -> Icons.AutoMirrored.Rounded.VolumeUp
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Column {
                            Text(
                                text = "Alarm Volume",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Played on your phone's alarm volume stream",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(99.dp),
                    ) {
                        Text(
                            text = "${state.alarmVolumePercent}%",
                            style = MonoTimeStyle,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }

                Slider(
                    value = state.alarmVolumePercent.toFloat(),
                    onValueChange = { raw ->
                        val next = raw.toInt().coerceIn(5, 100)
                        state.alarmVolumePercent = next
                        if (isPreviewPlaying) {
                            AlarmAudioPlayer.updateVolume(next)
                        }
                    },
                    valueRange = 5f..100f,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("task_alarm_volume_slider"),
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf(25 to "Soft", 55 to "Medium", 80 to "Loud", 100 to "Max").forEach { (pct, label) ->
                        FilterChip(
                            selected = state.alarmVolumePercent == pct,
                            onClick = {
                                state.alarmVolumePercent = pct
                                if (isPreviewPlaying) {
                                    AlarmAudioPlayer.updateVolume(pct)
                                }
                            },
                            label = { Text("$label ($pct%)") },
                            modifier = Modifier.testTag("task_alarm_volume_preset_$pct"),
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        val uri = VigilSoundCatalog.resolveTaskSoundUri(context, state.soundKey, state.customSoundUri)
                        AlarmAudioPlayer.togglePreview(
                            context = context,
                            key = previewKey,
                            uri = uri,
                            volumePercent = state.alarmVolumePercent,
                            usage = AudioAttributes.USAGE_ALARM,
                            loop = true,
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("task_alarm_volume_preview_button"),
                ) {
                    Icon(
                        imageVector = if (isPreviewPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isPreviewPlaying) "Stop Preview" else "Preview at ${state.alarmVolumePercent}% Volume")
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable { state.showAdvancedAlarm = !state.showAdvancedAlarm }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Text("Per-Task Alarm Tweaks", style = MaterialTheme.typography.titleSmall)
            }
            Text(
                text = if (state.showAdvancedAlarm) "Hide" else "Customize",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        if (state.showAdvancedAlarm) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Alarm ring duration override", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(null to "Default", 30 to "30s", 60 to "1m", 120 to "2m", 300 to "5m", 0 to "Infinite").forEach { (sec, label) ->
                        FilterChip(
                            selected = state.customTimeoutSec == sec,
                            onClick = { state.customTimeoutSec = sec },
                            label = { Text(label) },
                        )
                    }
                }
                Text("Dismissal safeguard override", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = state.customDismissModeName == null,
                        onClick = { state.customDismissModeName = null },
                        label = { Text("Default") },
                    )
                    DismissMode.entries.forEach { dm ->
                        FilterChip(
                            selected = state.customDismissModeName == dm.name,
                            onClick = { state.customDismissModeName = dm.name },
                            label = { Text(dm.label.substringBefore(" ")) },
                        )
                    }
                }
            }
        }
    }

    if (!state.isNagging) {
        EditorSectionHeader("Repeat")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            RecurrenceType.entries.forEach { r ->
                FilterChip(
                    selected = state.recurrence == r,
                    onClick = { state.recurrence = r },
                    label = { Text(r.label) },
                    leadingIcon = if (state.recurrence == r && r != RecurrenceType.NONE) {
                        { Icon(Icons.Rounded.Repeat, contentDescription = null, modifier = Modifier.size(14.dp)) }
                    } else null,
                )
            }
        }
        if (state.recurrence == RecurrenceType.CUSTOM_DAYS) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Repeat every", style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = { state.recurrenceIntervalDays = (state.recurrenceIntervalDays - 1).coerceAtLeast(1) }) {
                    Text("-")
                }
                Text("${state.recurrenceIntervalDays} days", style = MonoTimeStyle)
                OutlinedButton(onClick = { state.recurrenceIntervalDays = (state.recurrenceIntervalDays + 1).coerceAtMost(365) }) {
                    Text("+")
                }
            }
        }
    }
}

@Composable
internal fun TaskEditorSubtasksSection(state: TaskEditorState) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    EditorSectionHeader("Subtasks")
    state.subtasks.forEachIndexed { index, sub ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = sub.isCompleted,
                onCheckedChange = { checked ->
                    state.subtasks[index] = sub.copy(isCompleted = checked)
                },
            )
            Text(
                text = sub.title,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { state.subtasks.removeAt(index) }) {
                Icon(Icons.Rounded.Close, contentDescription = "Remove subtask", modifier = Modifier.size(18.dp))
            }
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = state.newSubtaskText,
            onValueChange = { state.newSubtaskText = it },
            placeholder = { Text("Add subtask step...") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f),
        )
        Surface(
            onClick = {
                val trimmed = state.newSubtaskText.trim()
                if (trimmed.isNotEmpty()) {
                    state.subtasks.add(SubtaskEntity(taskId = state.initialTask?.id ?: 0L, title = trimmed))
                    state.newSubtaskText = ""
                }
            },
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.size(48.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Add, contentDescription = "Add subtask", tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TaskEditorDialogs(
    state: TaskEditorState,
    onDelete: (Long) -> Unit,
) {
    val semantic = VigilThemeTokens.colors

    if (state.showDatePicker) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = state.dueTimeMillis ?: System.currentTimeMillis())
        DatePickerDialog(
            onDismissRequest = { state.showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val selectedUtc = pickerState.selectedDateMillis
                    if (selectedUtc != null) {
                        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                            timeInMillis = selectedUtc
                        }
                        val target = Calendar.getInstance().apply {
                            val existingDue = state.dueTimeMillis
                            if (existingDue != null) timeInMillis = existingDue
                            else { set(Calendar.HOUR_OF_DAY, 9); set(Calendar.MINUTE, 0) }
                            set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
                            set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
                            set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        }
                        state.dueTimeMillis = target.timeInMillis
                    }
                    state.showDatePicker = false
                }) { Text("Set Date") }
            },
            dismissButton = { TextButton(onClick = { state.showDatePicker = false }) { Text("Cancel") } },
        ) {
            DatePicker(state = pickerState)
        }
    }

    if (state.showWindowStartDatePicker) {
        val startState = rememberDatePickerState(initialSelectedDateMillis = state.nagWindowStartMillis ?: System.currentTimeMillis())
        DatePickerDialog(
            onDismissRequest = { state.showWindowStartDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val selectedUtc = startState.selectedDateMillis
                    if (selectedUtc != null) {
                        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                            timeInMillis = selectedUtc
                        }
                        val prevStart = state.nagWindowStartMillis ?: System.currentTimeMillis()
                        val prevDuration = state.expirationTimeMillis?.let { (it - prevStart).takeIf { d -> d > 0L } }
                        val target = Calendar.getInstance().apply {
                            timeInMillis = state.nagWindowStartMillis ?: Calendar.getInstance().apply {
                                add(Calendar.HOUR_OF_DAY, 1)
                                set(Calendar.MINUTE, 0)
                            }.timeInMillis
                            set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
                            set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
                            set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        }
                        val nextStart = target.timeInMillis
                        state.nagWindowStartMillis = nextStart
                        val exp = state.expirationTimeMillis
                        if (prevDuration != null && (exp == null || nextStart >= exp)) {
                            state.expirationTimeMillis = nextStart + prevDuration
                        }
                    }
                    state.showWindowStartDatePicker = false
                }) { Text("Set Start Date") }
            },
            dismissButton = { TextButton(onClick = { state.showWindowStartDatePicker = false }) { Text("Cancel") } },
        ) {
            DatePicker(state = startState)
        }
    }

    if (state.showWindowStartTimePicker) {
        val baseCal = Calendar.getInstance().apply {
            timeInMillis = state.nagWindowStartMillis ?: System.currentTimeMillis()
        }
        val tpState = rememberTimePickerState(
            initialHour = baseCal.get(Calendar.HOUR_OF_DAY),
            initialMinute = baseCal.get(Calendar.MINUTE),
        )
        AlertDialog(
            onDismissRequest = { state.showWindowStartTimePicker = false },
            title = { Text("Window Start Time") },
            text = { TimePicker(state = tpState) },
            confirmButton = {
                TextButton(onClick = {
                    val prevStart = state.nagWindowStartMillis ?: System.currentTimeMillis()
                    val prevDuration = state.expirationTimeMillis?.let { (it - prevStart).takeIf { d -> d > 0L } }
                    baseCal.set(Calendar.HOUR_OF_DAY, tpState.hour)
                    baseCal.set(Calendar.MINUTE, tpState.minute)
                    baseCal.set(Calendar.SECOND, 0)
                    baseCal.set(Calendar.MILLISECOND, 0)
                    val nextStart = baseCal.timeInMillis
                    state.nagWindowStartMillis = nextStart
                    val exp = state.expirationTimeMillis
                    if (prevDuration != null && (exp == null || nextStart >= exp)) {
                        state.expirationTimeMillis = nextStart + prevDuration
                    }
                    state.showWindowStartTimePicker = false
                }) { Text("Set Time") }
            },
            dismissButton = {
                TextButton(onClick = { state.showWindowStartTimePicker = false }) { Text("Cancel") }
            },
        )
    }

    if (state.showExpirationDatePicker) {
        val expState = rememberDatePickerState(initialSelectedDateMillis = state.expirationTimeMillis ?: System.currentTimeMillis())
        DatePickerDialog(
            onDismissRequest = { state.showExpirationDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val selectedUtc = expState.selectedDateMillis
                    if (selectedUtc != null) {
                        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                            timeInMillis = selectedUtc
                        }
                        val target = Calendar.getInstance().apply {
                            val currentExp = state.expirationTimeMillis
                            if (currentExp != null) {
                                timeInMillis = currentExp
                            } else {
                                set(Calendar.HOUR_OF_DAY, 23)
                                set(Calendar.MINUTE, 59)
                            }
                            set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
                            set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
                            set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        }
                        state.expirationTimeMillis = target.timeInMillis
                    }
                    state.showExpirationDatePicker = false
                }) { Text("Set Expiration") }
            },
            dismissButton = { TextButton(onClick = { state.showExpirationDatePicker = false }) { Text("Cancel") } },
        ) {
            DatePicker(state = expState)
        }
    }

    if (state.showExpirationTimePicker) {
        val baseCal = Calendar.getInstance().apply {
            timeInMillis = state.expirationTimeMillis ?: (System.currentTimeMillis() + 12L * 3_600_000L)
        }
        val tpState = rememberTimePickerState(
            initialHour = baseCal.get(Calendar.HOUR_OF_DAY),
            initialMinute = baseCal.get(Calendar.MINUTE),
        )
        AlertDialog(
            onDismissRequest = { state.showExpirationTimePicker = false },
            title = { Text("Expiration Time") },
            text = { TimePicker(state = tpState) },
            confirmButton = {
                TextButton(onClick = {
                    baseCal.set(Calendar.HOUR_OF_DAY, tpState.hour)
                    baseCal.set(Calendar.MINUTE, tpState.minute)
                    baseCal.set(Calendar.SECOND, 0)
                    baseCal.set(Calendar.MILLISECOND, 0)
                    state.expirationTimeMillis = baseCal.timeInMillis
                    state.showExpirationTimePicker = false
                }) { Text("Set Time") }
            },
            dismissButton = {
                TextButton(onClick = { state.showExpirationTimePicker = false }) { Text("Cancel") }
            },
        )
    }

    if (state.showTimePicker) {
        val baseCal = Calendar.getInstance().apply {
            timeInMillis = state.dueTimeMillis ?: (System.currentTimeMillis() + 3600_000L)
        }
        val tpState = rememberTimePickerState(
            initialHour = baseCal.get(Calendar.HOUR_OF_DAY),
            initialMinute = baseCal.get(Calendar.MINUTE),
        )
        AlertDialog(
            onDismissRequest = { state.showTimePicker = false },
            title = { Text("Exact Time") },
            text = { TimePicker(state = tpState) },
            confirmButton = {
                TextButton(onClick = {
                    baseCal.set(Calendar.HOUR_OF_DAY, tpState.hour)
                    baseCal.set(Calendar.MINUTE, tpState.minute)
                    baseCal.set(Calendar.SECOND, 0)
                    baseCal.set(Calendar.MILLISECOND, 0)
                    state.dueTimeMillis = baseCal.timeInMillis
                    state.hasExactTime = true
                    state.showTimePicker = false
                }) { Text("Set Time") }
            },
            dismissButton = {
                TextButton(onClick = { state.showTimePicker = false }) { Text("Cancel") }
            },
        )
    }

    if (state.showSoundPicker) {
        SoundPickerDialog(
            title = "Unique Sound for This Task",
            selectedSoundKey = state.soundKey,
            customSoundUri = state.customSoundUri,
            customSoundLabel = state.customSoundLabel,
            previewVolumePercent = state.alarmVolumePercent,
            previewUsage = if ((state.isNagging && state.nagAlarmCount > 0) || (!state.isNagging && state.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM)) {
                AudioAttributes.USAGE_ALARM
            } else {
                AudioAttributes.USAGE_MEDIA
            },
            onSelectBundled = { key ->
                state.soundKey = key
                state.customSoundUri = null
                state.customSoundLabel = null
            },
            onSelectCustomUri = { uri, label ->
                state.customSoundUri = uri
                state.customSoundLabel = label
            },
            onDismiss = { state.showSoundPicker = false },
        )
    }

    if (state.showCustomPreDialog) {
        var customMinText by remember { mutableStateOf("45") }
        AlertDialog(
            onDismissRequest = { state.showCustomPreDialog = false },
            title = { Text("Custom Pre-Reminder") },
            text = {
                OutlinedTextField(
                    value = customMinText,
                    onValueChange = { if (it.length <= 4) customMinText = it.filter(Char::isDigit) },
                    label = { Text("Minutes before due time") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val m = customMinText.toIntOrNull()
                    if (m != null && m in 1..10_080 && !state.preReminders.contains(m)) {
                        state.preReminders.add(m)
                    }
                    state.showCustomPreDialog = false
                }) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { state.showCustomPreDialog = false }) { Text("Cancel") }
            },
        )
    }

    val initialTask = state.initialTask
    if (state.confirmDeleteDialog && initialTask != null) {
        AlertDialog(
            onDismissRequest = { state.confirmDeleteDialog = false },
            title = { Text("Delete task?") },
            text = { Text("This will also cancel all scheduled pre-reminders and alarms for \"${initialTask.title}\".") },
            confirmButton = {
                TextButton(onClick = {
                    state.confirmDeleteDialog = false
                    onDelete(initialTask.id)
                }) { Text("Delete", color = semantic.critical) }
            },
            dismissButton = {
                TextButton(onClick = { state.confirmDeleteDialog = false }) { Text("Cancel") }
            },
        )
    }
}
