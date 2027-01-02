package com.example.ui.components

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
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
import com.example.util.TimeFormatters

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
    onSwitchToNagging: (() -> Unit)? = null,
    forceReminder: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val semantic = VigilThemeTokens.colors
    val state = rememberTaskEditorState(
        existing = existing,
        lists = lists,
        settings = settings,
        defaultPriority = defaultPriority,
        forceReminder = forceReminder,
    )
    val initialTask = state.initialTask
    val isNew = state.isNew

    val playingPreviewKey by AlarmAudioPlayer.playingKey.collectAsStateWithLifecycle()
    val previewKey = remember(initialTask?.id, state.soundKey, state.customSoundUri) {
        "editor_alarm_preview_${initialTask?.id ?: -1L}_${state.customSoundUri ?: state.soundKey}"
    }
    val isPreviewPlaying = playingPreviewKey == previewKey

    DisposableEffect(Unit) {
        onDispose { AlarmAudioPlayer.stop() }
    }

    val submitTask: () -> Unit = {
        state.buildTaskEntity()?.let { entity ->
            onSave(entity, state.subtasks.toList())
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
    ) {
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
                    text = when {
                        isNew && state.isReminder -> "New Reminder"
                        isNew && state.isNagging -> "New Nagging Task"
                        isNew -> "New Task"
                        state.isReminder -> "Edit Reminder"
                        state.isNagging -> "Edit Nagging Task"
                        else -> "Edit Task"
                    },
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
                            contentDescription = "Delete task",
                            tint = semantic.critical,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(4.dp))
                Button(
                    onClick = submitTask,
                    enabled = state.title.isNotBlank(),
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
            TaskEditorBasicsSection(
                state = state,
                lists = lists,
                settings = settings,
                onSwitchToNagging = if (isNew && !state.isReminder) onSwitchToNagging else null,
            )

            TaskIconAndColorSection(
                selectedIconKey = state.iconKey,
                selectedColorHex = state.iconColorHex,
                isReminder = state.isReminder,
                fallbackColor = if (state.isReminder) MaterialTheme.colorScheme.tertiary else priorityColor(state.priority),
                onIconSelected = { state.iconKey = it },
                onColorSelected = { state.iconColorHex = it },
            )

            TaskEditorRegularScheduleSection(state = state)

            if (state.dueTimeMillis != null || state.isNagging) {
                TaskEditorAlertOptionsSection(
                    state = state,
                    previewKey = previewKey,
                    isPreviewPlaying = isPreviewPlaying,
                )
            }

            if (!state.isReminder) {
                TaskEditorSubtasksSection(state = state)
            }

            Spacer(modifier = Modifier.height(6.dp))

            if (!isNew && initialTask != null && state.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM) {
                OutlinedButton(
                    onClick = { onTestAlarm(initialTask.id) },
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

    TaskEditorDialogs(state = state, onDelete = onDelete)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskEditorBasicsSection(
    state: TaskEditorState,
    lists: List<TaskListEntity>,
    settings: AlarmSettings,
    onSwitchToNagging: (() -> Unit)? = null,
) {
    val semantic = VigilThemeTokens.colors

    if (onSwitchToNagging != null) {
        Surface(
            onClick = onSwitchToNagging,
            color = semantic.critical.copy(alpha = 0.08f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, semantic.critical.copy(alpha = 0.28f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("switch_to_nagging_button"),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsActive,
                    contentDescription = null,
                    tint = semantic.critical,
                    modifier = Modifier.size(18.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Need escalating reminders instead?",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Open the dedicated Nagging Task creator",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = "Open",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = semantic.critical,
                )
            }
        }
    }

    OutlinedTextField(
        value = state.title,
        onValueChange = { state.title = it },
        label = { Text(if (state.isReminder) "What should Vigil remind you of?" else "What needs to get done?") },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("editor_title_input"),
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

    if (!state.isReminder) {
        // Pure Reminders are calm time-based events — no task checkbox or priority pressure needed.
    }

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

    if (!state.isReminder) {
        EditorSectionHeader("Priority")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TaskPriority.entries.forEach { p ->
                val selected = p == state.priority
                val c = priorityColor(p)
                Surface(
                    onClick = {
                        state.priority = p
                        if (!state.deliveryModeManuallyChosen) {
                            val suggested = DeliveryMode.defaultForPriority(p)
                            state.deliveryMode = suggested
                            if (state.customSoundUri.isNullOrBlank() &&
                                (state.soundKey == settings.defaultAlarmSoundKey || state.soundKey == settings.defaultNotifSoundKey)
                            ) {
                                state.soundKey = if (suggested == DeliveryMode.FULL_SCREEN_ALARM) {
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
    }

    EditorSectionHeader("Alert Delivery Mode")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DeliveryMode.entries.forEach { mode ->
            val selected = mode == state.deliveryMode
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
                    state.deliveryMode = mode
                    state.deliveryModeManuallyChosen = true
                    if (state.customSoundUri.isNullOrBlank() &&
                        (state.soundKey == settings.defaultAlarmSoundKey || state.soundKey == settings.defaultNotifSoundKey)
                    ) {
                        state.soundKey = if (mode == DeliveryMode.FULL_SCREEN_ALARM) {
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
}

@Composable
internal fun EditorSectionHeader(text: String) {
    Text(
        text = text.uppercase(),
        style = MonoTimeStyle,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
    )
}
