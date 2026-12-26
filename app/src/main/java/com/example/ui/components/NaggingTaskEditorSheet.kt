package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.alarm.AlarmAudioPlayer
import com.example.data.local.AlarmSettings
import com.example.data.local.DeliveryMode
import com.example.data.local.SubtaskEntity
import com.example.data.local.TaskEntity
import com.example.data.local.TaskListEntity
import com.example.data.local.TaskPriority
import com.example.data.local.TaskWithDetails
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.VigilThemeTokens
import com.example.util.NagCurveHelper
import com.example.util.TimeFormatters
import java.util.Calendar
import java.util.TimeZone

/**
 * Dedicated editor sheet for Nagging Tasks (windowed escalating reminders:
 * Simple -> Pinned -> Alarm, or fully custom per-reminder timestamps in Super Manual Mode).
 * Kept separate from the normal TaskEditorContent so neither form feels crowded.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NaggingTaskEditorContent(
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
    val state = rememberTaskEditorState(
        existing = existing,
        lists = lists,
        settings = settings,
        defaultPriority = defaultPriority,
        forceNagging = true,
    )
    val initialTask = state.initialTask
    val isNew = state.isNew

    val playingPreviewKey by AlarmAudioPlayer.playingKey.collectAsStateWithLifecycle()
    val previewKey = remember(initialTask?.id, state.soundKey, state.customSoundUri) {
        "nag_editor_preview_${initialTask?.id ?: -1L}_${state.customSoundUri ?: state.soundKey}"
    }
    val isPreviewPlaying = playingPreviewKey == previewKey

    DisposableEffect(Unit) {
        onDispose { AlarmAudioPlayer.stop() }
    }

    val submitTask: () -> Unit = {
        state.buildTaskEntity()?.let { entity ->
            onSave(entity, emptyList())
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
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
                    Icon(Icons.Rounded.Close, contentDescription = "Close nagging editor")
                }
                Icon(
                    imageVector = Icons.Rounded.NotificationsActive,
                    contentDescription = null,
                    tint = semantic.critical,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isNew) "New Nagging Task" else "Edit Nagging Task",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { state.isStarred = !state.isStarred }) {
                    Icon(
                        imageVector = if (state.isStarred) Icons.Rounded.Star else Icons.Outlined.StarOutline,
                        contentDescription = "Toggle star",
                        tint = if (state.isStarred) semantic.medium else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!isNew && initialTask != null) {
                    IconButton(
                        onClick = {
                            if (settings.confirmDelete) state.confirmDeleteDialog = true
                            else onDelete(initialTask.id)
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete nagging task",
                            tint = semantic.critical,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(4.dp))
                Button(
                    onClick = submitTask,
                    enabled = state.title.isNotBlank() && state.expirationTimeMillis != null,
                    shape = RoundedCornerShape(99.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = semantic.critical,
                        contentColor = Color.White,
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("nag_editor_save_button"),
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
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
            NaggingBasicsSection(state = state, lists = lists)

            TaskEditorNaggingSection(state = state, settings = settings)

            TaskEditorAlertOptionsSection(
                state = state,
                previewKey = previewKey,
                isPreviewPlaying = isPreviewPlaying,
            )

            if (!isNew && initialTask != null && state.nagAlarmCount > 0) {
                OutlinedButton(
                    onClick = { onTestAlarm(initialTask.id) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(Icons.Rounded.Snooze, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Preview Alarm Stage")
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            SuperManualModeFooter(state = state, settings = settings)

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    TaskEditorDialogs(state = state, onDelete = onDelete)
    ManualReminderPickers(state = state)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NaggingBasicsSection(
    state: TaskEditorState,
    lists: List<TaskListEntity>,
) {
    OutlinedTextField(
        value = state.title,
        onValueChange = { state.title = it },
        label = { Text("What should Vigil nag you about?") },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("nag_editor_title_input"),
    )

    OutlinedTextField(
        value = state.notes,
        onValueChange = { state.notes = it },
        label = { Text("Notes (optional)") },
        minLines = 2,
        maxLines = 4,
        shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth(),
    )

    EditorSectionHeader("List")
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        lists.forEach { list ->
            val selected = list.id == state.selectedListId
            FilterChip(
                selected = selected,
                onClick = { state.selectedListId = list.id },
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

    EditorSectionHeader("Priority")
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TaskPriority.entries.forEach { p ->
            val selected = p == state.priority
            val c = priorityColor(p)
            Surface(
                onClick = { state.priority = p },
                color = if (selected) c.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    if (selected) 1.5.dp else 1.dp,
                    if (selected) c else MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier.weight(1f),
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
}

/**
 * Intentionally understated advanced section tucked at the very bottom of the nagging editor.
 * Completely bypasses the automatic curve: assign an exact date, time, and alert type
 * (Simple, Pinned, or Alarm) to every single reminder in ANY order with arbitrary gaps.
 */
@Composable
private fun SuperManualModeFooter(
    state: TaskEditorState,
    settings: AlarmSettings,
) {
    val semantic = VigilThemeTokens.colors
    val warnColor = semantic.high
    var panelExpanded by remember { mutableStateOf(state.isSuperManualMode) }
    val now = remember(state.manualReminders.size) { System.currentTimeMillis() }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable {
                    panelExpanded = !panelExpanded
                    if (panelExpanded && state.manualReminders.isEmpty()) {
                        state.seedManualFromCurve(settings)
                    }
                }
                .padding(horizontal = 4.dp, vertical = 8.dp)
                .testTag("nag_super_manual_mode_toggle"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = if (state.isSuperManualMode) warnColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = "Super Manual Mode",
                style = MaterialTheme.typography.labelMedium,
                color = if (state.isSuperManualMode) warnColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier.weight(1f),
            )
            Text(
                text = when {
                    state.isSuperManualMode -> "${state.manualReminders.size} custom"
                    panelExpanded -> "Hide"
                    else -> "Advanced"
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (state.isSuperManualMode) warnColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
            )
            Icon(
                imageVector = if (panelExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = if (panelExpanded) "Collapse Super Manual Mode" else "Expand Super Manual Mode",
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(18.dp),
            )
        }

        AnimatedVisibility(visible = panelExpanded) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = warnColor.copy(alpha = 0.06f),
                border = BorderStroke(1.dp, warnColor.copy(alpha = 0.28f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Bypasses the curve completely. Set an exact date, time, and alert type for each reminder in any order — even Alarm first, then Pinned, then Simple.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (!state.isSuperManualMode) {
                            Button(
                                onClick = {
                                    if (state.manualReminders.isEmpty()) {
                                        state.seedManualFromCurve(settings)
                                    }
                                    state.isSuperManualMode = true
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = warnColor,
                                    contentColor = Color.White,
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("nag_super_manual_enable_button"),
                            ) {
                                Text("Enable Manual Schedule")
                            }
                        } else {
                            OutlinedButton(
                                onClick = { state.seedManualFromCurve(settings) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("nag_super_manual_reset_button"),
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Seed from Curve", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            TextButton(
                                onClick = { state.isSuperManualMode = false },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("nag_super_manual_disable_button"),
                            ) {
                                Text("Use Curve")
                            }
                        }
                    }

                    if (state.isSuperManualMode) {
                        val sorted = state.manualReminders.sortedBy { it.triggerAtMillis }

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            sorted.forEachIndexed { idx, reminder ->
                                val prevTs = if (idx > 0) sorted[idx - 1].triggerAtMillis else null
                                val gapText = prevTs?.let {
                                    val delta = (reminder.triggerAtMillis - it).coerceAtLeast(0L)
                                    "+${TimeFormatters.formatIntervalFromMillis(delta.coerceAtLeast(60_000L))} gap"
                                }
                                ManualReminderItemCard(
                                    index = idx,
                                    reminder = reminder,
                                    nowMillis = now,
                                    gapLabel = gapText,
                                    canRemove = sorted.size > 1,
                                    onPickDate = {
                                        state.editingManualReminderId = reminder.id
                                        state.showManualDatePicker = true
                                    },
                                    onPickTime = {
                                        state.editingManualReminderId = reminder.id
                                        state.showManualTimePicker = true
                                    },
                                    onSelectMode = { mode ->
                                        state.updateManualReminderMode(reminder.id, mode)
                                    },
                                    onRemove = { state.removeManualReminder(reminder.id) },
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = { state.addManualReminder() },
                            enabled = state.manualReminders.size < NagCurveHelper.MAX_TOTAL_COUNT,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("nag_manual_add_reminder_button"),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add Custom Reminder (${state.manualReminders.size}/${NagCurveHelper.MAX_TOTAL_COUNT})")
                        }

                        Text(
                            text = "Note: Window bounds expand automatically if a custom reminder falls outside your start/end time. Quiet hours do not suppress manually placed reminders.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ManualReminderItemCard(
    index: Int,
    reminder: ManualNagReminder,
    nowMillis: Long,
    gapLabel: String?,
    canRemove: Boolean,
    onPickDate: () -> Unit,
    onPickTime: () -> Unit,
    onSelectMode: (DeliveryMode) -> Unit,
    onRemove: () -> Unit,
) {
    val semantic = VigilThemeTokens.colors
    val modeColor = when (reminder.deliveryMode) {
        DeliveryMode.STANDARD -> MaterialTheme.colorScheme.primary
        DeliveryMode.PERSISTENT -> semantic.medium
        DeliveryMode.FULL_SCREEN_ALARM -> semantic.critical
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, modeColor.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("nag_manual_item_$index"),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = modeColor.copy(alpha = 0.14f),
                ) {
                    Text(
                        text = "#${index + 1}",
                        style = MonoTimeStyle,
                        color = modeColor,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
                Text(
                    text = gapLabel ?: "First reminder",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onRemove,
                    enabled = canRemove,
                    modifier = Modifier.testTag("nag_manual_delete_$index"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Remove reminder #${index + 1}",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onPickDate,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("nag_manual_date_$index"),
                ) {
                    Icon(Icons.Rounded.CalendarToday, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = TimeFormatters.formatDateLabel(reminder.triggerAtMillis, nowMillis),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedButton(
                    onClick = onPickTime,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("nag_manual_time_$index"),
                ) {
                    Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = TimeFormatters.formatClockTime(reminder.triggerAtMillis),
                        maxLines = 1,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val options = listOf(
                    DeliveryMode.STANDARD to "Simple",
                    DeliveryMode.PERSISTENT to "Pinned",
                    DeliveryMode.FULL_SCREEN_ALARM to "Alarm",
                )
                options.forEach { (mode, label) ->
                    val selected = reminder.deliveryMode == mode
                    val c = when (mode) {
                        DeliveryMode.STANDARD -> MaterialTheme.colorScheme.primary
                        DeliveryMode.PERSISTENT -> semantic.medium
                        DeliveryMode.FULL_SCREEN_ALARM -> semantic.critical
                    }
                    Surface(
                        onClick = { onSelectMode(mode) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) c.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(
                            if (selected) 1.5.dp else 1.dp,
                            if (selected) c else MaterialTheme.colorScheme.outlineVariant,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("nag_manual_mode_${index}_${mode.name.lowercase()}"),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = if (selected) c else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManualReminderPickers(state: TaskEditorState) {
    val target = state.manualReminders.firstOrNull { it.id == state.editingManualReminderId } ?: return

    if (state.showManualDatePicker) {
        val localCal = remember(target.triggerAtMillis) {
            Calendar.getInstance().apply { timeInMillis = target.triggerAtMillis }
        }
        val initialUtcMillis = remember(target.triggerAtMillis) {
            Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                clear()
                set(
                    localCal.get(Calendar.YEAR),
                    localCal.get(Calendar.MONTH),
                    localCal.get(Calendar.DAY_OF_MONTH),
                )
            }.timeInMillis
        }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialUtcMillis)
        DatePickerDialog(
            onDismissRequest = { state.showManualDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { pickedUtc ->
                            val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                                timeInMillis = pickedUtc
                            }
                            val updated = Calendar.getInstance().apply {
                                timeInMillis = target.triggerAtMillis
                                set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
                                set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
                                set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
                                set(Calendar.SECOND, 0)
                                set(Calendar.MILLISECOND, 0)
                            }.timeInMillis
                            state.updateManualReminderTime(target.id, updated)
                        }
                        state.showManualDatePicker = false
                    }
                ) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { state.showManualDatePicker = false }) { Text("Cancel") }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (state.showManualTimePicker) {
        val localCal = remember(target.triggerAtMillis) {
            Calendar.getInstance().apply { timeInMillis = target.triggerAtMillis }
        }
        val timePickerState = rememberTimePickerState(
            initialHour = localCal.get(Calendar.HOUR_OF_DAY),
            initialMinute = localCal.get(Calendar.MINUTE),
        )
        AlertDialog(
            onDismissRequest = { state.showManualTimePicker = false },
            title = { Text("Reminder Time") },
            text = { TimePicker(state = timePickerState) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val updated = Calendar.getInstance().apply {
                            timeInMillis = target.triggerAtMillis
                            set(Calendar.HOUR_OF_DAY, timePickerState.hour)
                            set(Calendar.MINUTE, timePickerState.minute)
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        }.timeInMillis
                        state.updateManualReminderTime(target.id, updated)
                        state.showManualTimePicker = false
                    }
                ) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { state.showManualTimePicker = false }) { Text("Cancel") }
            },
        )
    }
}
