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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.WarningAmber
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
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
 * Allows exact per-stage reminder counts (Simple / Pinned / Alarm) and previews every
 * computed reminder time without relying on the drag curve.
 */
@Composable
private fun SuperManualModeFooter(
    state: TaskEditorState,
    settings: AlarmSettings,
) {
    val semantic = VigilThemeTokens.colors
    val warnColor = semantic.high
    val now = remember(
        state.nagWindowStartMillis,
        state.expirationTimeMillis,
        state.nagTotalCount,
        state.nagSimpleEnd,
        state.nagPinnedEnd,
        state.naggingMode,
    ) { System.currentTimeMillis() }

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
                .clickable { state.isSuperManualMode = !state.isSuperManualMode }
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
                text = if (state.isSuperManualMode) "Hide" else "Advanced",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
            )
            Icon(
                imageVector = if (state.isSuperManualMode) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = if (state.isSuperManualMode) "Collapse Super Manual Mode" else "Expand Super Manual Mode",
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(18.dp),
            )
        }

        AnimatedVisibility(visible = state.isSuperManualMode) {
            val simpleCount = state.nagSimpleEnd
            val pinnedCount = (state.nagPinnedEnd - state.nagSimpleEnd).coerceAtLeast(0)
            val alarmCount = state.nagAlarmCount
            val totalCount = state.nagTotalCount
            val expMillis = state.expirationTimeMillis
            val startMillis = state.nagWindowStartMillis ?: now

            val scheduleSteps = remember(
                startMillis,
                expMillis,
                totalCount,
                state.nagSimpleEnd,
                state.nagPinnedEnd,
                state.naggingMode,
                settings.nagQuietHoursEnabled,
                settings.nagQuietStartHour,
                settings.nagQuietEndHour,
            ) {
                if (expMillis != null && expMillis > startMillis + 10_000L) {
                    NagCurveHelper.buildSchedule(
                        startMillis = startMillis,
                        expirationMillis = expMillis,
                        totalCount = totalCount,
                        simpleEnd = state.nagSimpleEnd,
                        pinnedEnd = state.nagPinnedEnd,
                        mode = state.naggingMode,
                        quietHoursEnabled = settings.nagQuietHoursEnabled,
                        quietStartHour = settings.nagQuietStartHour,
                        quietEndHour = settings.nagQuietEndHour,
                    )
                } else {
                    emptyList()
                }
            }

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
                        text = "Manual stage control overrides the balanced curve preset. Keep at least 1 reminder total (max ${NagCurveHelper.MAX_TOTAL_COUNT}).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    ManualStageStepperRow(
                        label = "Simple notifications",
                        accentColor = MaterialTheme.colorScheme.primary,
                        count = simpleCount,
                        canDecrement = simpleCount > 0 && totalCount > NagCurveHelper.MIN_TOTAL_COUNT,
                        canIncrement = totalCount < NagCurveHelper.MAX_TOTAL_COUNT,
                        onDecrement = {
                            val newTotal = totalCount - 1
                            val newSimple = simpleCount - 1
                            val newPinnedEnd = newSimple + pinnedCount
                            state.nagTotalCount = newTotal
                            state.nagSimpleEnd = newSimple
                            state.nagPinnedEnd = newPinnedEnd.coerceIn(newSimple, newTotal)
                        },
                        onIncrement = {
                            val newTotal = totalCount + 1
                            val newSimple = simpleCount + 1
                            val newPinnedEnd = newSimple + pinnedCount
                            state.nagTotalCount = newTotal
                            state.nagSimpleEnd = newSimple
                            state.nagPinnedEnd = newPinnedEnd.coerceIn(newSimple, newTotal)
                        },
                        testTagPrefix = "nag_manual_simple",
                    )

                    ManualStageStepperRow(
                        label = "Pinned notifications",
                        accentColor = semantic.medium,
                        count = pinnedCount,
                        canDecrement = pinnedCount > 0 && totalCount > NagCurveHelper.MIN_TOTAL_COUNT,
                        canIncrement = totalCount < NagCurveHelper.MAX_TOTAL_COUNT,
                        onDecrement = {
                            val newTotal = totalCount - 1
                            val newPinnedEnd = simpleCount + (pinnedCount - 1)
                            state.nagTotalCount = newTotal
                            state.nagPinnedEnd = newPinnedEnd.coerceIn(simpleCount, newTotal)
                        },
                        onIncrement = {
                            val newTotal = totalCount + 1
                            val newPinnedEnd = simpleCount + (pinnedCount + 1)
                            state.nagTotalCount = newTotal
                            state.nagPinnedEnd = newPinnedEnd.coerceIn(simpleCount, newTotal)
                        },
                        testTagPrefix = "nag_manual_pinned",
                    )

                    ManualStageStepperRow(
                        label = "Full-screen alarms",
                        accentColor = semantic.critical,
                        count = alarmCount,
                        canDecrement = alarmCount > 0 && totalCount > NagCurveHelper.MIN_TOTAL_COUNT,
                        canIncrement = totalCount < NagCurveHelper.MAX_TOTAL_COUNT,
                        onDecrement = {
                            val newTotal = totalCount - 1
                            state.nagTotalCount = newTotal
                            state.nagPinnedEnd = state.nagPinnedEnd.coerceAtMost(newTotal)
                        },
                        onIncrement = {
                            state.nagTotalCount = totalCount + 1
                        },
                        testTagPrefix = "nag_manual_alarm",
                    )

                    HorizontalDivider(color = warnColor.copy(alpha = 0.2f))

                    Text(
                        text = "Scheduled timestamps (${scheduleSteps.size} active)",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )

                    if (scheduleSteps.isEmpty()) {
                        Text(
                            text = "Set an end time in the future to preview every reminder timestamp.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            scheduleSteps.forEachIndexed { idx, step ->
                                val (stageLabel, stageColor) = when (step.deliveryMode) {
                                    DeliveryMode.STANDARD -> "Simple" to MaterialTheme.colorScheme.primary
                                    DeliveryMode.PERSISTENT -> "Pinned" to semantic.medium
                                    DeliveryMode.FULL_SCREEN_ALARM -> "Alarm" to semantic.critical
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = "#${idx + 1}",
                                        style = MonoTimeStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.width(28.dp),
                                    )
                                    Text(
                                        text = TimeFormatters.formatDateTimeCompact(step.triggerAtMillis, now),
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = stageColor.copy(alpha = 0.14f),
                                    ) {
                                        Text(
                                            text = stageLabel,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = stageColor,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (settings.nagQuietHoursEnabled && scheduleSteps.size < totalCount) {
                        Text(
                            text = "${totalCount - scheduleSteps.size} Simple/Pinned alert(s) fall in quiet hours (${NagCurveHelper.formatHourLabel(settings.nagQuietStartHour)}–${NagCurveHelper.formatHourLabel(settings.nagQuietEndHour)}) and will be skipped.",
                            style = MaterialTheme.typography.bodySmall,
                            color = warnColor,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ManualStageStepperRow(
    label: String,
    accentColor: Color,
    count: Int,
    canDecrement: Boolean,
    canIncrement: Boolean,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    testTagPrefix: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(accentColor, CircleShape)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = onDecrement,
            enabled = canDecrement,
            modifier = Modifier.testTag("${testTagPrefix}_dec"),
        ) {
            Icon(Icons.Rounded.Remove, contentDescription = "Decrease $label")
        }
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = accentColor,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(24.dp),
        )
        IconButton(
            onClick = onIncrement,
            enabled = canIncrement,
            modifier = Modifier.testTag("${testTagPrefix}_inc"),
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "Increase $label")
        }
    }
}
