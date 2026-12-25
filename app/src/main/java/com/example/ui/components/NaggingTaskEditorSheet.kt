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
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.alarm.AlarmAudioPlayer
import com.example.data.local.AlarmSettings
import com.example.data.local.SubtaskEntity
import com.example.data.local.TaskEntity
import com.example.data.local.TaskListEntity
import com.example.data.local.TaskPriority
import com.example.data.local.TaskWithDetails
import com.example.ui.theme.VigilThemeTokens

/**
 * Dedicated editor sheet for Nagging Tasks (windowed escalating reminders:
 * Simple -> Pinned -> Alarm). Kept separate from the normal TaskEditorContent so
 * neither form feels crowded or overwhelming.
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
            onSave(entity, state.subtasks.toList())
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

            TaskEditorSubtasksSection(state = state)

            if (!isNew && initialTask != null && state.nagAlarmCount > 0) {
                OutlinedButton(
                    onClick = { onTestAlarm(initialTask.id) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(Icons.Rounded.Snooze, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Preview Alarm Stage")
                }
            }

            Spacer(modifier = Modifier.height(28.dp))
        }
    }

    TaskEditorDialogs(state = state, onDelete = onDelete)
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
