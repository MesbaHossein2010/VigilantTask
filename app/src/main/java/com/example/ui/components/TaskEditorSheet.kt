package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import android.media.AudioAttributes
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeMute
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Slider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.alarm.AlarmAudioPlayer
import com.example.data.local.AlarmSettings
import com.example.data.local.DeliveryMode
import com.example.data.local.DismissMode
import com.example.data.local.RecurrenceType
import com.example.data.local.SubtaskEntity
import com.example.data.local.TaskEntity
import com.example.data.local.TaskListEntity
import com.example.data.local.TaskPriority
import com.example.data.local.TaskWithDetails
import com.example.data.local.VigilSoundCatalog
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.VigilThemeTokens
import com.example.util.TimeFormatters
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskEditorContent(
    existing: TaskWithDetails?,
    lists: List<TaskListEntity>,
    settings: AlarmSettings,
    defaultPriority: TaskPriority = TaskPriority.MEDIUM,
    onSave: (TaskEntity, List<SubtaskEntity>) -> Unit,
    onDelete: (Long) -> Unit,
    onTestAlarm: (Long) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = VigilThemeTokens.colors
    val isNew = existing == null
    val initialTask = existing?.task

    var title by remember(initialTask?.id) { mutableStateOf(initialTask?.title ?: "") }
    var notes by remember(initialTask?.id) { mutableStateOf(initialTask?.notes ?: "") }
    var selectedListId by remember(initialTask?.id, lists) {
        mutableStateOf(
            initialTask?.listId
                ?: lists.firstOrNull { it.isDefault }?.id
                ?: lists.firstOrNull()?.id
                ?: 1L
        )
    }
    var priority by remember(initialTask?.id) {
        mutableStateOf(initialTask?.priority ?: defaultPriority)
    }
    var isStarred by remember(initialTask?.id) {
        mutableStateOf(initialTask?.isStarred ?: (defaultPriority.level >= 2))
    }
    var dueTimeMillis by remember(initialTask?.id) {
        mutableStateOf(initialTask?.dueTimeMillis)
    }
    var hasExactTime by remember(initialTask?.id) {
        mutableStateOf(initialTask?.hasExactTime ?: true)
    }
    var deliveryMode by remember(initialTask?.id) {
        mutableStateOf(
            initialTask?.deliveryMode ?: if (defaultPriority.level >= 2) DeliveryMode.FULL_SCREEN_ALARM else settings.defaultDeliveryMode
        )
    }
    var deliveryModeManuallyChosen by remember(initialTask?.id) {
        mutableStateOf(!isNew)
    }
    val preReminders = remember(initialTask?.id) {
        mutableStateListOf<Int>().apply {
            if (initialTask != null) {
                addAll(initialTask.preReminderMinutes)
            } else if (defaultPriority.level >= 2) {
                addAll(settings.defaultPreReminders)
            }
        }
    }
    var soundKey by remember(initialTask?.id) {
        mutableStateOf(
            initialTask?.soundKey
                ?: if (deliveryMode == DeliveryMode.FULL_SCREEN_ALARM) settings.defaultAlarmSoundKey else settings.defaultNotifSoundKey
        )
    }
    var customSoundUri by remember(initialTask?.id) { mutableStateOf(initialTask?.customSoundUri) }
    var customSoundLabel by remember(initialTask?.id) { mutableStateOf(initialTask?.customSoundLabel) }
    var alarmVolumePercent by remember(initialTask?.id) {
        mutableIntStateOf((initialTask?.alarmVolumePercent ?: 60).coerceIn(5, 100))
    }
    var customTimeoutSec by remember(initialTask?.id) { mutableStateOf(initialTask?.customAlarmTimeoutSec) }
    var customDismissModeName by remember(initialTask?.id) { mutableStateOf(initialTask?.customDismissModeName) }
    val context = LocalContext.current
    val playingPreviewKey by AlarmAudioPlayer.playingKey.collectAsStateWithLifecycle()
    val previewKey = remember(initialTask?.id, soundKey, customSoundUri) {
        "editor_alarm_preview_${initialTask?.id ?: -1L}_${customSoundUri ?: soundKey}"
    }
    val isPreviewPlaying = playingPreviewKey == previewKey

    DisposableEffect(Unit) {
        onDispose { AlarmAudioPlayer.stop() }
    }
    var recurrence by remember(initialTask?.id) {
        mutableStateOf(initialTask?.recurrence ?: RecurrenceType.NONE)
    }
    var recurrenceIntervalDays by remember(initialTask?.id) {
        mutableIntStateOf(initialTask?.recurrenceIntervalDays ?: 2)
    }
    val subtasks = remember(initialTask?.id) {
        mutableStateListOf<SubtaskEntity>().apply {
            if (existing != null) addAll(existing.subtasks.sortedBy { it.sortOrder })
        }
    }
    var newSubtaskText by remember { mutableStateOf("") }

    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showSoundPicker by remember { mutableStateOf(false) }
    var showCustomPreDialog by remember { mutableStateOf(false) }
    var showAdvancedAlarm by remember { mutableStateOf(false) }
    var confirmDeleteDialog by remember { mutableStateOf(false) }

    val submitTask: () -> Unit = {
        val safeTitle = title.trim()
        if (safeTitle.isNotEmpty()) {
            val entity = TaskEntity(
                id = initialTask?.id ?: 0L,
                listId = selectedListId,
                title = safeTitle,
                notes = notes.trim(),
                priorityLevel = priority.level,
                isStarred = isStarred,
                isCompleted = initialTask?.isCompleted ?: false,
                completedAt = initialTask?.completedAt,
                dueTimeMillis = dueTimeMillis,
                hasExactTime = hasExactTime,
                deliveryModeName = deliveryMode.name,
                preRemindersCsv = preReminders.distinct().sortedDescending().joinToString(","),
                soundKey = soundKey,
                customSoundUri = customSoundUri,
                customSoundLabel = customSoundLabel,
                alarmVolumePercent = alarmVolumePercent.coerceIn(5, 100),
                customAlarmTimeoutSec = customTimeoutSec,
                customDismissModeName = customDismissModeName,
                recurrenceName = recurrence.name,
                recurrenceIntervalDays = recurrenceIntervalDays,
                snoozedUntilMillis = null,
                snoozeCount = 0,
                createdAt = initialTask?.createdAt ?: System.currentTimeMillis(),
            )
            onSave(entity, subtasks.toList())
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
    ) {
        // Sticky Floating Top Action Bar — always reachable without scrolling
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close editor",
                    )
                }
                Text(
                    text = if (isNew) "New Task" else "Edit Task",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { isStarred = !isStarred }) {
                    Icon(
                        imageVector = if (isStarred) Icons.Rounded.Star else Icons.Outlined.StarOutline,
                        contentDescription = "Toggle star",
                        tint = if (isStarred) semantic.medium else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!isNew) {
                    IconButton(
                        onClick = {
                            if (settings.confirmDelete) confirmDeleteDialog = true
                            else onDelete(initialTask!!.id)
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete task",
                            tint = semantic.critical,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(4.dp))
                Button(
                    onClick = submitTask,
                    enabled = title.isNotBlank(),
                    shape = RoundedCornerShape(99.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("editor_save_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isNew) "Create" else "Save",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
        // Title & Notes
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("What needs to get done?") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("editor_title_input"),
        )

        OutlinedTextField(
            value = notes,
            onValueChange = { notes = it },
            label = { Text("Notes (optional)") },
            minLines = 2,
            maxLines = 4,
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
        )

        // List Selector
        EditorSectionHeader("List")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            lists.forEach { list ->
                val selected = list.id == selectedListId
                FilterChip(
                    selected = selected,
                    onClick = { selectedListId = list.id },
                    label = { Text(list.name) },
                    leadingIcon = {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .background(Color(list.colorHex), CircleShape)
                        )
                    },
                )
            }
        }

        // Priority Selector
        EditorSectionHeader("Priority")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TaskPriority.entries.forEach { p ->
                val selected = p == priority
                val c = priorityColor(p)
                Surface(
                    onClick = {
                        priority = p
                        if (!deliveryModeManuallyChosen) {
                            val suggested = DeliveryMode.defaultForPriority(p)
                            deliveryMode = suggested
                            if (customSoundUri.isNullOrBlank() &&
                                (soundKey == settings.defaultAlarmSoundKey || soundKey == settings.defaultNotifSoundKey)
                            ) {
                                soundKey = if (suggested == DeliveryMode.FULL_SCREEN_ALARM) {
                                    settings.defaultAlarmSoundKey
                                } else {
                                    settings.defaultNotifSoundKey
                                }
                            }
                        }
                    },
                    color = if (selected) c.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        if (selected) 1.5.dp else 1.dp,
                        if (selected) c else MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("priority_chip_${p.name.lowercase()}"),
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = p.label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = if (selected) c else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        Text(
            text = "Priority sets style & a default alert — pick any alert type below to override (e.g., High priority with a simple notification).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Alert Delivery Mode — ALWAYS visible regardless of priority or whether a date is set yet
        EditorSectionHeader("Alert Delivery Mode")
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DeliveryMode.entries.forEach { mode ->
                val selected = mode == deliveryMode
                val modeColor = when (mode) {
                    DeliveryMode.FULL_SCREEN_ALARM -> semantic.critical
                    DeliveryMode.PERSISTENT -> semantic.medium
                    DeliveryMode.STANDARD -> semantic.low
                }
                val modeIcon = when (mode) {
                    DeliveryMode.FULL_SCREEN_ALARM -> Icons.Rounded.Alarm
                    DeliveryMode.PERSISTENT -> Icons.Rounded.NotificationsActive
                    DeliveryMode.STANDARD -> Icons.Outlined.Notifications
                }
                Surface(
                    onClick = {
                        deliveryMode = mode
                        deliveryModeManuallyChosen = true
                        if (customSoundUri.isNullOrBlank() &&
                            (soundKey == settings.defaultAlarmSoundKey || soundKey == settings.defaultNotifSoundKey)
                        ) {
                            soundKey = if (mode == DeliveryMode.FULL_SCREEN_ALARM) {
                                settings.defaultAlarmSoundKey
                            } else {
                                settings.defaultNotifSoundKey
                            }
                        }
                    },
                    color = if (selected) modeColor.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        if (selected) 1.5.dp else 1.dp,
                        if (selected) modeColor else MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier.testTag("delivery_mode_${mode.name.lowercase()}"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(modeColor.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(modeIcon, contentDescription = null, tint = modeColor, modifier = Modifier.size(20.dp))
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = mode.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (selected) {
                            Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = modeColor)
                        }
                    }
                }
            }
        }
        if (dueTimeMillis == null) {
            Text(
                text = "Pick a date & time below to schedule this ${deliveryMode.label.lowercase()}.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
            )
        }

        // Target Date & Expiration Horizon
        EditorSectionHeader("Target Date & Expiration Horizon")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = { showDatePicker = true },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Rounded.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = dueTimeMillis?.let { TimeFormatters.formatDateLabel(it) } ?: "Pick Target Date",
                    maxLines = 1,
                )
            }
            if (hasExactTime) {
                OutlinedButton(
                    onClick = {
                        if (dueTimeMillis == null) dueTimeMillis = System.currentTimeMillis() + 3600_000L
                        showTimePicker = true
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = dueTimeMillis?.let { TimeFormatters.formatClockTime(it) } ?: "Pick Time",
                        maxLines = 1,
                    )
                }
            }
        }

        // Quick expiration horizon presets
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val horizonPresets = listOf(
                "Today" to Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59); set(Calendar.SECOND, 59)
                }.timeInMillis,
                "Tomorrow" to Calendar.getInstance().apply {
                    add(Calendar.DAY_OF_YEAR, 1)
                    set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59); set(Calendar.SECOND, 59)
                }.timeInMillis,
                "This Week" to Calendar.getInstance().apply {
                    set(Calendar.DAY_OF_WEEK, Calendar.SUNDAY)
                    set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59); set(Calendar.SECOND, 59)
                    if (timeInMillis <= System.currentTimeMillis()) add(Calendar.WEEK_OF_YEAR, 1)
                }.timeInMillis,
                "Next Week" to (System.currentTimeMillis() + 7L * 24L * 60L * 60L * 1000L),
            )
            horizonPresets.forEach { (label, ts) ->
                FilterChip(
                    selected = false,
                    onClick = {
                        dueTimeMillis = ts
                        hasExactTime = false // expiration date without exact alarm time
                    },
                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                )
            }
            if (dueTimeMillis != null) {
                FilterChip(
                    selected = false,
                    onClick = { dueTimeMillis = null; hasExactTime = true },
                    label = { Text("Clear Date", style = MaterialTheme.typography.labelSmall) },
                    leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(14.dp)) },
                )
            }
        }

        // Exact Time Alarm Toggle
        if (dueTimeMillis != null) {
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
                        text = if (hasExactTime) "Rings and alerts at specific clock time." else "Target expiration date only (no alarm).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                androidx.compose.material3.Switch(
                    checked = hasExactTime,
                    onCheckedChange = { checked ->
                        hasExactTime = checked
                        if (checked && dueTimeMillis != null) {
                            showTimePicker = true
                        }
                    },
                    modifier = Modifier.testTag("exact_time_switch"),
                )
            }
        }

        // Schedule-specific Alert Options (Pre-reminders, Sound, Tweaks, Repeat)
        if (dueTimeMillis != null) {

            // Pre-Reminders multi-select
            EditorSectionHeader("Pre-Reminders (before due time)")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(5, 10, 15, 30, 60, 120, 1440).forEach { min ->
                    val selected = preReminders.contains(min)
                    FilterChip(
                        selected = selected,
                        onClick = {
                            if (selected) preReminders.remove(min) else preReminders.add(min)
                        },
                        label = { Text(TimeFormatters.formatMinutesChip(min)) },
                    )
                }
                FilterChip(
                    selected = false,
                    onClick = { showCustomPreDialog = true },
                    label = { Text("+ Custom") },
                )
            }

            // Unique Sound Picker for this task
            EditorSectionHeader("Unique Alert Sound")
            Surface(
                onClick = { showSoundPicker = true },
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
                            text = VigilSoundCatalog.displayLabel(soundKey, customSoundUri, customSoundLabel),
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

            // Per-alarm Volume Slider & Live Preview (always visible for full-screen alarms)
            if (deliveryMode == DeliveryMode.FULL_SCREEN_ALARM) {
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
                                        alarmVolumePercent <= 20 -> Icons.AutoMirrored.Rounded.VolumeMute
                                        alarmVolumePercent <= 60 -> Icons.AutoMirrored.Rounded.VolumeDown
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
                                    text = "$alarmVolumePercent%",
                                    style = MonoTimeStyle,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }

                        Slider(
                            value = alarmVolumePercent.toFloat(),
                            onValueChange = { raw ->
                                val next = raw.toInt().coerceIn(5, 100)
                                alarmVolumePercent = next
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
                                    selected = alarmVolumePercent == pct,
                                    onClick = {
                                        alarmVolumePercent = pct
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
                                val uri = VigilSoundCatalog.resolveTaskSoundUri(context, soundKey, customSoundUri)
                                AlarmAudioPlayer.togglePreview(
                                    context = context,
                                    key = previewKey,
                                    uri = uri,
                                    volumePercent = alarmVolumePercent,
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
                            Text(if (isPreviewPlaying) "Stop Preview" else "Preview at $alarmVolumePercent% Volume")
                        }
                    }
                }
            }

            // Per-task Alarm Override controls
            if (deliveryMode == DeliveryMode.FULL_SCREEN_ALARM) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showAdvancedAlarm = !showAdvancedAlarm }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Text("Per-Task Alarm Tweaks", style = MaterialTheme.typography.titleSmall)
                    }
                    Text(
                        text = if (showAdvancedAlarm) "Hide" else "Customize",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                if (showAdvancedAlarm) {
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
                                    selected = customTimeoutSec == sec,
                                    onClick = { customTimeoutSec = sec },
                                    label = { Text(label) },
                                )
                            }
                        }
                        Text("Dismissal safeguard override", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = customDismissModeName == null,
                                onClick = { customDismissModeName = null },
                                label = { Text("Default") },
                            )
                            DismissMode.entries.forEach { dm ->
                                FilterChip(
                                    selected = customDismissModeName == dm.name,
                                    onClick = { customDismissModeName = dm.name },
                                    label = { Text(dm.label.substringBefore(" ")) },
                                )
                            }
                        }
                    }
                }
            }

            // Recurrence
            EditorSectionHeader("Repeat")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                RecurrenceType.entries.forEach { r ->
                    FilterChip(
                        selected = recurrence == r,
                        onClick = { recurrence = r },
                        label = { Text(r.label) },
                        leadingIcon = if (recurrence == r && r != RecurrenceType.NONE) {
                            { Icon(Icons.Rounded.Repeat, contentDescription = null, modifier = Modifier.size(14.dp)) }
                        } else null,
                    )
                }
            }
            if (recurrence == RecurrenceType.CUSTOM_DAYS) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Repeat every", style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = { recurrenceIntervalDays = (recurrenceIntervalDays - 1).coerceAtLeast(1) }) {
                        Text("-")
                    }
                    Text("$recurrenceIntervalDays days", style = MonoTimeStyle)
                    OutlinedButton(onClick = { recurrenceIntervalDays = (recurrenceIntervalDays + 1).coerceAtMost(365) }) {
                        Text("+")
                    }
                }
            }
        }

        // Subtasks Checklist
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        EditorSectionHeader("Subtasks")
        subtasks.forEachIndexed { index, sub ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = sub.isCompleted,
                    onCheckedChange = { checked ->
                        subtasks[index] = sub.copy(isCompleted = checked)
                    },
                )
                Text(
                    text = sub.title,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { subtasks.removeAt(index) }) {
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
                value = newSubtaskText,
                onValueChange = { newSubtaskText = it },
                placeholder = { Text("Add subtask step...") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f),
            )
            Surface(
                onClick = {
                    val trimmed = newSubtaskText.trim()
                    if (trimmed.isNotEmpty()) {
                        subtasks.add(SubtaskEntity(taskId = initialTask?.id ?: 0L, title = trimmed))
                        newSubtaskText = ""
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

        Spacer(modifier = Modifier.height(6.dp))

        if (!isNew && deliveryMode == DeliveryMode.FULL_SCREEN_ALARM) {
            OutlinedButton(
                onClick = { onTestAlarm(initialTask!!.id) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(Icons.Rounded.Snooze, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Preview This Full-Screen Alarm")
            }
        }

        Spacer(modifier = Modifier.height(28.dp))
        }
    }

    if (showDatePicker) {
        val state = rememberDatePickerState(initialSelectedDateMillis = dueTimeMillis ?: System.currentTimeMillis())
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val selectedUtc = state.selectedDateMillis
                    if (selectedUtc != null) {
                        val utcCal = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
                            timeInMillis = selectedUtc
                        }
                        val target = Calendar.getInstance().apply {
                            if (dueTimeMillis != null) timeInMillis = dueTimeMillis!!
                            else { set(Calendar.HOUR_OF_DAY, 9); set(Calendar.MINUTE, 0) }
                            set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
                            set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
                            set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        }
                        dueTimeMillis = target.timeInMillis
                    }
                    showDatePicker = false
                }) { Text("Set Date") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Cancel") } },
        ) {
            DatePicker(state = state)
        }
    }

    if (showTimePicker) {
        val baseCal = Calendar.getInstance().apply {
            timeInMillis = dueTimeMillis ?: (System.currentTimeMillis() + 3600_000L)
        }
        val tpState = rememberTimePickerState(
            initialHour = baseCal.get(Calendar.HOUR_OF_DAY),
            initialMinute = baseCal.get(Calendar.MINUTE),
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Exact Time") },
            text = { TimePicker(state = tpState) },
            confirmButton = {
                TextButton(onClick = {
                    baseCal.set(Calendar.HOUR_OF_DAY, tpState.hour)
                    baseCal.set(Calendar.MINUTE, tpState.minute)
                    baseCal.set(Calendar.SECOND, 0)
                    baseCal.set(Calendar.MILLISECOND, 0)
                    dueTimeMillis = baseCal.timeInMillis
                    hasExactTime = true
                    showTimePicker = false
                }) { Text("Set Time") }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("Cancel") }
            },
        )
    }

    if (showSoundPicker) {
        SoundPickerDialog(
            title = "Unique Sound for This Task",
            selectedSoundKey = soundKey,
            customSoundUri = customSoundUri,
            customSoundLabel = customSoundLabel,
            previewVolumePercent = alarmVolumePercent,
            previewUsage = if (deliveryMode == DeliveryMode.FULL_SCREEN_ALARM) {
                AudioAttributes.USAGE_ALARM
            } else {
                AudioAttributes.USAGE_MEDIA
            },
            onSelectBundled = { key ->
                soundKey = key
                customSoundUri = null
                customSoundLabel = null
            },
            onSelectCustomUri = { uri, label ->
                customSoundUri = uri
                customSoundLabel = label
            },
            onDismiss = { showSoundPicker = false },
        )
    }

    if (showCustomPreDialog) {
        var customMinText by remember { mutableStateOf("45") }
        AlertDialog(
            onDismissRequest = { showCustomPreDialog = false },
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
                    if (m != null && m in 1..10_080 && !preReminders.contains(m)) {
                        preReminders.add(m)
                    }
                    showCustomPreDialog = false
                }) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { showCustomPreDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (confirmDeleteDialog && initialTask != null) {
        AlertDialog(
            onDismissRequest = { confirmDeleteDialog = false },
            title = { Text("Delete task?") },
            text = { Text("This will also cancel all scheduled pre-reminders and alarms for \"${initialTask.title}\".") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeleteDialog = false
                    onDelete(initialTask.id)
                }) { Text("Delete", color = semantic.critical) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun EditorSectionHeader(text: String) {
    Text(
        text = text.uppercase(),
        style = MonoTimeStyle,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
    )
}
