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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.TrendingUp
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
import androidx.compose.material3.Switch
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
                if (!initialTask.isNagging) addAll(initialTask.preReminderMinutes)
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
    var isNagging by remember(initialTask?.id) { mutableStateOf(initialTask?.isNagging ?: false) }
    var nagEscalateDelivery by remember(initialTask?.id) {
        mutableStateOf(TaskEntity.isEscalatingMode(initialTask?.naggingMode))
    }
    val initialSplit = remember(initialTask?.id) {
        TaskEntity.parseEscalationPermilles(initialTask?.naggingMode)
    }
    var nagPinPermille by remember(initialTask?.id) { mutableIntStateOf(initialSplit.first) }
    var nagAlarmPermille by remember(initialTask?.id) { mutableIntStateOf(initialSplit.second) }
    var nagWindowStartMillis by remember(initialTask?.id) {
        mutableStateOf(
            if (initialTask?.isNagging == true) initialTask.nagWindowStartMillis else null
        )
    }
    var expirationTimeMillis by remember(initialTask?.id) { mutableStateOf(initialTask?.expirationTimeMillis) }
    var isRenotifyOverdue by remember(initialTask?.id) { mutableStateOf(initialTask?.isRenotifyOverdue ?: false) }
    var renotifyIntervalMinutes by remember(initialTask?.id) { mutableIntStateOf((initialTask?.renotifyIntervalMinutes ?: 30).coerceIn(1, 1440)) }
    var renotifyCustomText by remember(initialTask?.id) { mutableStateOf((initialTask?.renotifyIntervalMinutes ?: 30).coerceIn(1, 1440).toString()) }
    val subtasks = remember(initialTask?.id) {
        mutableStateListOf<SubtaskEntity>().apply {
            if (existing != null) addAll(existing.subtasks.sortedBy { it.sortOrder })
        }
    }
    var newSubtaskText by remember { mutableStateOf("") }

    // Categorized section expand state — clean & scannable by default
    var scheduleExpanded by remember(initialTask?.id) { mutableStateOf(true) }
    var alertsExpanded by remember(initialTask?.id) { mutableStateOf(true) }
    var soundExpanded by remember(initialTask?.id) {
        mutableStateOf(
            deliveryMode == DeliveryMode.FULL_SCREEN_ALARM ||
                TaskEntity.isEscalatingMode(initialTask?.naggingMode) ||
                initialTask?.customSoundUri != null
        )
    }
    var subtasksExpanded by remember(initialTask?.id) {
        mutableStateOf(existing?.subtasks?.isNotEmpty() == true)
    }

    var showDatePicker by remember { mutableStateOf(false) }
    var showWindowStartDatePicker by remember { mutableStateOf(false) }
    var showWindowStartTimePicker by remember { mutableStateOf(false) }
    var showExpirationDatePicker by remember { mutableStateOf(false) }
    var showExpirationTimePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showSoundPicker by remember { mutableStateOf(false) }
    var showCustomPreDialog by remember { mutableStateOf(false) }
    var showAdvancedAlarm by remember { mutableStateOf(false) }
    var confirmDeleteDialog by remember { mutableStateOf(false) }

    val usesAlarmAudio = deliveryMode == DeliveryMode.FULL_SCREEN_ALARM ||
        (isNagging && nagEscalateDelivery && expirationTimeMillis != null && nagAlarmPermille < 1000)

    val submitTask: () -> Unit = {
        val safeTitle = title.trim()
        if (safeTitle.isNotEmpty()) {
            val now = System.currentTimeMillis()
            val resolvedStart = if (isNagging) {
                nagWindowStartMillis ?: if (
                    initialTask?.isNagging == true &&
                    initialTask.expirationTimeMillis == expirationTimeMillis &&
                    !initialTask.nagMissed
                ) {
                    initialTask.nagWindowStartMillis ?: now
                } else {
                    now
                }
            } else null
            val resolvedNaggingMode = if (isNagging && nagEscalateDelivery && expirationTimeMillis != null) {
                TaskEntity.encodeEscalatingMode(nagPinPermille, nagAlarmPermille)
            } else {
                TaskEntity.NAG_MODE_FIXED
            }
            val entity = TaskEntity(
                id = initialTask?.id ?: 0L,
                listId = selectedListId,
                title = safeTitle,
                notes = notes.trim(),
                priorityLevel = priority.level,
                isStarred = isStarred,
                isCompleted = initialTask?.isCompleted ?: false,
                completedAt = initialTask?.completedAt,
                dueTimeMillis = if (isNagging) null else dueTimeMillis,
                hasExactTime = if (isNagging) false else hasExactTime,
                deliveryModeName = deliveryMode.name,
                preRemindersCsv = if (isNagging) "" else preReminders.distinct().sortedDescending().joinToString(","),
                soundKey = soundKey,
                customSoundUri = customSoundUri,
                customSoundLabel = customSoundLabel,
                alarmVolumePercent = alarmVolumePercent.coerceIn(5, 100),
                customAlarmTimeoutSec = customTimeoutSec,
                customDismissModeName = customDismissModeName,
                recurrenceName = recurrence.name,
                recurrenceIntervalDays = recurrenceIntervalDays,
                isNagging = isNagging,
                naggingMode = resolvedNaggingMode,
                expirationTimeMillis = if (isNagging) expirationTimeMillis else null,
                nagWindowStartMillis = resolvedStart,
                nextNagAtMillis = if (isNagging) initialTask?.nextNagAtMillis else null,
                nagMissed = false,
                isRenotifyOverdue = if (!isNagging && dueTimeMillis != null) isRenotifyOverdue else false,
                renotifyIntervalMinutes = renotifyIntervalMinutes.coerceIn(1, 1440),
                streakCount = initialTask?.streakCount ?: 0,
                lastStreakDateKey = initialTask?.lastStreakDateKey ?: "",
                snoozedUntilMillis = null,
                snoozeCount = 0,
                createdAt = initialTask?.createdAt ?: now,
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
                    text = when {
                        isNew && isNagging -> "New Nagging Task"
                        isNew -> "New Task"
                        isNagging -> "Edit Nagging Task"
                        else -> "Edit Task"
                    },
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
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Task Type Segmented Switcher
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    Triple(false, "Regular Task", Icons.Rounded.Schedule),
                    Triple(true, "Nagging Task", Icons.Rounded.NotificationsActive),
                ).forEach { (nagOption, label, icon) ->
                    val selected = isNagging == nagOption
                    val accent = if (nagOption) semantic.critical else MaterialTheme.colorScheme.primary
                    Surface(
                        onClick = {
                            isNagging = nagOption
                            if (nagOption) {
                                preReminders.clear()
                                dueTimeMillis = null
                                hasExactTime = false
                                isRenotifyOverdue = false
                                if (deliveryMode == DeliveryMode.FULL_SCREEN_ALARM) {
                                    deliveryMode = DeliveryMode.PERSISTENT
                                    if (customSoundUri.isNullOrBlank() && soundKey == settings.defaultAlarmSoundKey) {
                                        soundKey = settings.defaultNotifSoundKey
                                    }
                                }
                                if (expirationTimeMillis == null) {
                                    expirationTimeMillis = TimeFormatters.endOfTodayMillis()
                                }
                            } else {
                                expirationTimeMillis = null
                                nagWindowStartMillis = null
                                nagEscalateDelivery = false
                            }
                        },
                        color = if (selected) accent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            if (selected) 1.5.dp else 1.dp,
                            if (selected) accent else MaterialTheme.colorScheme.outlineVariant,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag(if (nagOption) "task_type_nagging" else "task_type_regular"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Column {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    ),
                                    color = if (selected) accent else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                )
                                Text(
                                    text = if (nagOption) "Flexible time window" else "Scheduled date & time",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            // 2. Essentials Card (always open — fast task capture)
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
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
                        minLines = 1,
                        maxLines = 3,
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    EditorSectionHeader("List")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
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

                    EditorSectionHeader("Priority")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        TaskPriority.entries.forEach { p ->
                            val selected = p == priority
                            val c = priorityColor(p)
                            Surface(
                                onClick = {
                                    priority = p
                                    if (!deliveryModeManuallyChosen && !isNagging) {
                                        val suggested = DeliveryMode.defaultForPriority(p)
                                        deliveryMode = suggested
                                        if (suggested == DeliveryMode.FULL_SCREEN_ALARM) soundExpanded = true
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
                                color = if (selected) c.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surface,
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
                                    modifier = Modifier.padding(vertical = 11.dp),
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
            }

            // 3. When & Repeat Card (Schedule or Nagging Window)
            val nowMillis = remember { System.currentTimeMillis() }
            val effectiveStartMillis = nagWindowStartMillis ?: nowMillis
            val currentDurationMs = expirationTimeMillis?.let { (it - effectiveStartMillis).takeIf { d -> d > 0L } }
            val repeatSummary = if (recurrence == RecurrenceType.NONE) "" else {
                " · " + if (recurrence == RecurrenceType.CUSTOM_DAYS) "Every ${recurrenceIntervalDays}d" else recurrence.label
            }
            val scheduleSummary = if (isNagging) {
                val base = when {
                    expirationTimeMillis == null -> "Open-ended · every 6h"
                    currentDurationMs != null -> "${TimeFormatters.formatIntervalFromMillis(currentDurationMs)} window"
                    else -> "Until ${TimeFormatters.formatDateTimeCompact(expirationTimeMillis!!, nowMillis)}"
                }
                base + repeatSummary
            } else {
                val base = dueTimeMillis?.let {
                    TimeFormatters.formatDueSummary(it, hasExactTime, nowMillis = nowMillis)
                } ?: "No date set"
                base + repeatSummary
            }

            CollapsibleEditorCard(
                title = if (isNagging) "Window & Repeat" else "Schedule & Repeat",
                summary = scheduleSummary,
                icon = if (isNagging) Icons.Rounded.NotificationsActive else Icons.Rounded.CalendarToday,
                accent = if (isNagging) semantic.critical else MaterialTheme.colorScheme.primary,
                expanded = scheduleExpanded,
                onToggle = { scheduleExpanded = !scheduleExpanded },
                testTag = "editor_section_schedule",
            ) {
                if (isNagging) {
                    val tonightEnd = remember(nowMillis) { TimeFormatters.endOfTodayMillis(nowMillis) }
                    val next3Am = remember(nowMillis) { TimeFormatters.nextOccurrenceOfTimeMillis(3, 0, nowMillis) }

                    // Live smart preview banner
                    Surface(
                        color = semantic.critical.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, semantic.critical.copy(alpha = 0.22f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = TimeFormatters.formatNagScheduleSummary(
                                    nowMillis = nowMillis,
                                    windowStartMillis = nagWindowStartMillis,
                                    expirationTimeMillis = expirationTimeMillis,
                                    recurrence = recurrence,
                                    recurrenceIntervalDays = recurrenceIntervalDays,
                                    quietHoursEnabled = settings.quietHoursEnabled,
                                    quietStartMinutes = settings.quietHoursStartMinutes,
                                    quietEndMinutes = settings.quietHoursEndMinutes,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            if (recurrence != RecurrenceType.NONE && (initialTask?.streakCount ?: 0) > 0) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    color = semantic.medium.copy(alpha = 0.18f),
                                    shape = RoundedCornerShape(99.dp),
                                ) {
                                    Text(
                                        text = "${initialTask?.streakCount} streak",
                                        style = MonoTimeStyle,
                                        color = semantic.medium,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = nagWindowStartMillis?.let {
                            "Starts: ${TimeFormatters.formatDateTimeCompact(it, nowMillis)}"
                        } ?: "Starts: Right now",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        FilterChip(
                            selected = nagWindowStartMillis == null,
                            onClick = { nagWindowStartMillis = null },
                            label = { Text("Now") },
                            modifier = Modifier.testTag("nag_start_now"),
                        )
                        FilterChip(
                            selected = nagWindowStartMillis != null,
                            onClick = { showWindowStartDatePicker = true },
                            label = {
                                Text(nagWindowStartMillis?.let { TimeFormatters.formatDateLabel(it, nowMillis) } ?: "Start Date")
                            },
                            leadingIcon = { Icon(Icons.Rounded.CalendarToday, contentDescription = null, modifier = Modifier.size(14.dp)) },
                            modifier = Modifier.testTag("nag_start_date"),
                        )
                        FilterChip(
                            selected = nagWindowStartMillis != null,
                            onClick = {
                                if (nagWindowStartMillis == null) {
                                    nagWindowStartMillis = Calendar.getInstance().apply {
                                        add(Calendar.HOUR_OF_DAY, 1)
                                        set(Calendar.MINUTE, 0)
                                        set(Calendar.SECOND, 0)
                                        set(Calendar.MILLISECOND, 0)
                                    }.timeInMillis
                                }
                                showWindowStartTimePicker = true
                            },
                            label = {
                                Text(nagWindowStartMillis?.let { TimeFormatters.formatClockTime(it) } ?: "Start Time")
                            },
                            leadingIcon = { Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(14.dp)) },
                            modifier = Modifier.testTag("nag_start_time"),
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        text = expirationTimeMillis?.let {
                            val dur = TimeFormatters.formatIntervalFromMillis((it - effectiveStartMillis).coerceAtLeast(60_000L))
                            "Expires: ${TimeFormatters.formatDateTimeCompact(it, nowMillis)} ($dur window)"
                        } ?: "Expires: No deadline (open-ended)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf(
                            2L * 3_600_000L to "2h",
                            6L * 3_600_000L to "6h",
                            12L * 3_600_000L to "12h",
                            24L * 3_600_000L to "24h",
                            3L * 24L * 3_600_000L to "3d",
                            7L * 24L * 3_600_000L to "7d",
                        ).forEach { (durMs, label) ->
                            val isSelected = currentDurationMs != null && kotlin.math.abs(currentDurationMs - durMs) < 60_000L
                            FilterChip(
                                selected = isSelected,
                                onClick = { expirationTimeMillis = effectiveStartMillis + durMs },
                                label = { Text(label) },
                                modifier = Modifier.testTag("nag_dur_$label"),
                            )
                        }
                        FilterChip(
                            selected = expirationTimeMillis == null,
                            onClick = { expirationTimeMillis = null },
                            label = { Text("No End") },
                            modifier = Modifier.testTag("nag_dur_none"),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { showExpirationDatePicker = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).testTag("nag_end_date"),
                        ) {
                            Icon(Icons.Rounded.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(expirationTimeMillis?.let { TimeFormatters.formatDateLabel(it, nowMillis) } ?: "End Date", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                if (expirationTimeMillis == null) expirationTimeMillis = effectiveStartMillis + 12L * 3_600_000L
                                showExpirationTimePicker = true
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).testTag("nag_end_time"),
                        ) {
                            Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(expirationTimeMillis?.let { TimeFormatters.formatClockTime(it) } ?: "End Time", maxLines = 1)
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        FilterChip(
                            selected = expirationTimeMillis != null && kotlin.math.abs(expirationTimeMillis!! - tonightEnd) < 60_000L,
                            onClick = { expirationTimeMillis = tonightEnd },
                            label = { Text("Tonight 11:59 PM") },
                        )
                        FilterChip(
                            selected = expirationTimeMillis != null && kotlin.math.abs(expirationTimeMillis!! - next3Am) < 60_000L,
                            onClick = { expirationTimeMillis = next3Am },
                            label = { Text("Next 3:00 AM") },
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        text = "Repeat This Whole Window",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        RecurrenceType.entries.forEach { r ->
                            FilterChip(
                                selected = recurrence == r,
                                onClick = { recurrence = r },
                                label = { Text(r.label) },
                                leadingIcon = if (recurrence == r && r != RecurrenceType.NONE) {
                                    { Icon(Icons.Rounded.Repeat, contentDescription = null, modifier = Modifier.size(14.dp)) }
                                } else null,
                                modifier = Modifier.testTag("nag_repeat_${r.name.lowercase()}"),
                            )
                        }
                    }
                    if (recurrence == RecurrenceType.CUSTOM_DAYS) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Repeat every", style = MaterialTheme.typography.bodyMedium)
                            OutlinedButton(onClick = { recurrenceIntervalDays = (recurrenceIntervalDays - 1).coerceAtLeast(1) }) { Text("-") }
                            Text("$recurrenceIntervalDays days", style = MonoTimeStyle)
                            OutlinedButton(onClick = { recurrenceIntervalDays = (recurrenceIntervalDays + 1).coerceAtMost(365) }) { Text("+") }
                        }
                    }
                } else {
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
                            Text(dueTimeMillis?.let { TimeFormatters.formatDateLabel(it) } ?: "Pick Date", maxLines = 1)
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
                                Text(dueTimeMillis?.let { TimeFormatters.formatClockTime(it) } ?: "Pick Time", maxLines = 1)
                            }
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf(
                            "Today" to TimeFormatters.endOfTodayMillis(nowMillis),
                            "Tomorrow" to TimeFormatters.endOfTomorrowMillis(nowMillis),
                            "This Week" to TimeFormatters.endOfWeekMillis(nowMillis),
                            "Next Week" to (nowMillis + 7L * 24L * 3_600_000L),
                        ).forEach { (label, ts) ->
                            FilterChip(
                                selected = false,
                                onClick = { dueTimeMillis = ts; hasExactTime = false },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                        if (dueTimeMillis != null) {
                            FilterChip(
                                selected = false,
                                onClick = { dueTimeMillis = null; hasExactTime = true },
                                label = { Text("Clear", style = MaterialTheme.typography.labelSmall) },
                                leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(14.dp)) },
                            )
                        }
                    }
                    if (dueTimeMillis != null) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Exact Time Alarm", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                                Text(
                                    text = if (hasExactTime) "Alerts at the specific clock time." else "Date only (no exact clock alarm).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = hasExactTime,
                                onCheckedChange = { checked ->
                                    hasExactTime = checked
                                    if (checked && dueTimeMillis != null) showTimePicker = true
                                },
                                modifier = Modifier.testTag("exact_time_switch"),
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        EditorSectionHeader("Repeat")
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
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
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("Repeat every", style = MaterialTheme.typography.bodyMedium)
                                OutlinedButton(onClick = { recurrenceIntervalDays = (recurrenceIntervalDays - 1).coerceAtLeast(1) }) { Text("-") }
                                Text("$recurrenceIntervalDays days", style = MonoTimeStyle)
                                OutlinedButton(onClick = { recurrenceIntervalDays = (recurrenceIntervalDays + 1).coerceAtMost(365) }) { Text("+") }
                            }
                        }
                    }
                }
            }

            // 4. Alerts & Sound Card
            val alertSummary = buildString {
                if (isNagging && nagEscalateDelivery && expirationTimeMillis != null) {
                    val stages = buildList {
                        if (nagPinPermille > 0) add("Normal")
                        if (nagAlarmPermille > nagPinPermille && nagPinPermille < 1000) add("Pinned")
                        if (nagAlarmPermille < 1000) add("Alarm")
                    }
                    append("Escalating · ${stages.ifEmpty { listOf("Normal") }.joinToString(" → ")}")
                } else {
                    append(deliveryMode.label.substringBefore(" "))
                    if (deliveryMode == DeliveryMode.FULL_SCREEN_ALARM) append(" ($alarmVolumePercent%)")
                }
                if (!isNagging && isRenotifyOverdue && dueTimeMillis != null) {
                    append(" · Re-notify ${TimeFormatters.formatIntervalCompact(renotifyIntervalMinutes)}")
                }
                if (!isNagging && preReminders.isNotEmpty() && dueTimeMillis != null) {
                    append(" · ${preReminders.size} pre")
                }
            }

            CollapsibleEditorCard(
                title = "Alerts & Sound",
                summary = alertSummary,
                icon = if (usesAlarmAudio) Icons.Rounded.Alarm else Icons.Rounded.NotificationsActive,
                accent = if (usesAlarmAudio) semantic.critical else semantic.medium,
                expanded = alertsExpanded,
                onToggle = { alertsExpanded = !alertsExpanded },
                testTag = "editor_section_alerts",
            ) {
                if (isNagging) {
                    EscalatingDeliveryCard(
                        enabled = nagEscalateDelivery && expirationTimeMillis != null,
                        hasExpiration = expirationTimeMillis != null,
                        windowStartMillis = nagWindowStartMillis ?: nowMillis,
                        expirationTimeMillis = expirationTimeMillis,
                        nowMillis = nowMillis,
                        recurrence = recurrence,
                        recurrenceIntervalDays = recurrenceIntervalDays,
                        quietHoursEnabled = settings.quietHoursEnabled,
                        quietStartMinutes = settings.quietHoursStartMinutes,
                        quietEndMinutes = settings.quietHoursEndMinutes,
                        pinPermille = nagPinPermille,
                        alarmPermille = nagAlarmPermille,
                        onSplitChanged = { nextPin, nextAlarm ->
                            nagPinPermille = nextPin
                            nagAlarmPermille = nextAlarm
                        },
                        onResetSplit = {
                            nagPinPermille = TaskEntity.DEFAULT_ESCALATE_PIN_PERMILLE
                            nagAlarmPermille = TaskEntity.DEFAULT_ESCALATE_ALARM_PERMILLE
                        },
                        onToggle = { checked ->
                            nagEscalateDelivery = checked
                            if (checked) {
                                soundExpanded = true
                                if (customSoundUri.isNullOrBlank() && soundKey == settings.defaultNotifSoundKey) {
                                    soundKey = settings.defaultAlarmSoundKey
                                }
                            }
                        },
                    )
                }

                if (!(isNagging && nagEscalateDelivery && expirationTimeMillis != null)) {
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
                                    if (mode == DeliveryMode.FULL_SCREEN_ALARM) soundExpanded = true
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
                                color = if (selected) modeColor.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    if (selected) 1.5.dp else 1.dp,
                                    if (selected) modeColor else MaterialTheme.colorScheme.outlineVariant,
                                ),
                                modifier = Modifier.testTag("delivery_mode_${mode.name.lowercase()}"),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(modeColor.copy(alpha = 0.18f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(modeIcon, contentDescription = null, tint = modeColor, modifier = Modifier.size(18.dp))
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(mode.label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                                        Text(mode.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (selected) Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = modeColor)
                                }
                            }
                        }
                    }
                }

                // Regular task overdue re-notification & pre-reminders
                if (!isNagging && dueTimeMillis != null) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Re-notify When Overdue", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                            Text(
                                text = "If ignored past due time, re-alert every ${TimeFormatters.formatIntervalCompact(renotifyIntervalMinutes)}.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = isRenotifyOverdue,
                            onCheckedChange = { isRenotifyOverdue = it },
                            modifier = Modifier.testTag("task_renotify_overdue_switch"),
                        )
                    }
                    if (isRenotifyOverdue) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(15 to "15m", 30 to "30m", 60 to "1h", 120 to "2h", 240 to "4h").forEach { (mins, label) ->
                                FilterChip(
                                    selected = renotifyIntervalMinutes == mins,
                                    onClick = {
                                        renotifyIntervalMinutes = mins
                                        renotifyCustomText = mins.toString()
                                    },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("renotify_preset_$mins"),
                                )
                            }
                        }
                        OutlinedTextField(
                            value = renotifyCustomText,
                            onValueChange = { raw ->
                                val digits = raw.filter(Char::isDigit).take(4)
                                renotifyCustomText = digits
                                digits.toIntOrNull()?.let { parsed ->
                                    if (parsed in 1..1440) renotifyIntervalMinutes = parsed
                                }
                            },
                            label = { Text("Custom minutes (1–1440)") },
                            suffix = { Text("min") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth().testTag("task_renotify_minutes_input"),
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    EditorSectionHeader("Pre-Reminders (before due time)")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(5, 10, 15, 30, 60, 120, 1440).forEach { min ->
                            val selected = preReminders.contains(min)
                            FilterChip(
                                selected = selected,
                                onClick = { if (selected) preReminders.remove(min) else preReminders.add(min) },
                                label = { Text(TimeFormatters.formatMinutesChip(min)) },
                            )
                        }
                        FilterChip(selected = false, onClick = { showCustomPreDialog = true }, label = { Text("+ Custom") })
                    }
                }

                // Nested Sound & Alarm Options accordion
                if (dueTimeMillis != null || isNagging) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { soundExpanded = !soundExpanded }
                            .padding(vertical = 6.dp)
                            .testTag("editor_section_sound"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                            Column {
                                Text("Sound & Alarm Options", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                                Text(
                                    text = buildString {
                                        append(VigilSoundCatalog.displayLabel(soundKey, customSoundUri, customSoundLabel))
                                        if (usesAlarmAudio) append(" · $alarmVolumePercent% alarm vol")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Icon(
                            imageVector = if (soundExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (soundExpanded) "Collapse sound options" else "Expand sound options",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    AnimatedVisibility(
                        visible = soundExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Surface(
                                onClick = { showSoundPicker = true },
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = VigilSoundCatalog.displayLabel(soundKey, customSoundUri, customSoundLabel),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text("Tap to preview or pick custom audio", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Choose sound")
                                }
                            }

                            if (usesAlarmAudio) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                                Text(
                                                    text = if (isNagging && nagEscalateDelivery) "Final-Stage Alarm Volume" else "Alarm Volume",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                )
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
                                                if (isPreviewPlaying) AlarmAudioPlayer.updateVolume(next)
                                            },
                                            valueRange = 5f..100f,
                                            modifier = Modifier.fillMaxWidth().testTag("task_alarm_volume_slider"),
                                        )
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            listOf(25 to "Soft", 55 to "Medium", 80 to "Loud", 100 to "Max").forEach { (pct, label) ->
                                                FilterChip(
                                                    selected = alarmVolumePercent == pct,
                                                    onClick = {
                                                        alarmVolumePercent = pct
                                                        if (isPreviewPlaying) AlarmAudioPlayer.updateVolume(pct)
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
                                            modifier = Modifier.fillMaxWidth().testTag("task_alarm_volume_preview_button"),
                                        ) {
                                            Icon(if (isPreviewPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(if (isPreviewPlaying) "Stop Preview" else "Preview at $alarmVolumePercent% Volume")
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { showAdvancedAlarm = !showAdvancedAlarm }
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(Icons.Rounded.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                        Text("Per-Task Alarm Tweaks", style = MaterialTheme.typography.titleSmall)
                                    }
                                    Text(if (showAdvancedAlarm) "Hide" else "Customize", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                }
                                if (showAdvancedAlarm) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(MaterialTheme.colorScheme.surface)
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Text("Alarm ring duration override", style = MaterialTheme.typography.labelMedium)
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            listOf(null to "Default", 30 to "30s", 60 to "1m", 120 to "2m", 300 to "5m", 0 to "Infinite").forEach { (sec, label) ->
                                                FilterChip(selected = customTimeoutSec == sec, onClick = { customTimeoutSec = sec }, label = { Text(label) })
                                            }
                                        }
                                        Text("Dismissal safeguard override", style = MaterialTheme.typography.labelMedium)
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            FilterChip(selected = customDismissModeName == null, onClick = { customDismissModeName = null }, label = { Text("Default") })
                                            DismissMode.entries.forEach { dm ->
                                                FilterChip(selected = customDismissModeName == dm.name, onClick = { customDismissModeName = dm.name }, label = { Text(dm.label.substringBefore(" ")) })
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 5. Subtasks Card (collapsed when empty for a calm, uncluttered editor)
            CollapsibleEditorCard(
                title = "Subtasks",
                summary = if (subtasks.isEmpty()) "Optional checklist" else "${subtasks.count { it.isCompleted }}/${subtasks.size} done",
                icon = Icons.Rounded.Checklist,
                accent = semantic.success,
                expanded = subtasksExpanded,
                onToggle = { subtasksExpanded = !subtasksExpanded },
                testTag = "editor_section_subtasks",
            ) {
                subtasks.forEachIndexed { index, sub ->
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = sub.isCompleted,
                            onCheckedChange = { checked -> subtasks[index] = sub.copy(isCompleted = checked) },
                        )
                        Text(sub.title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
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
            }

            if (!isNew && usesAlarmAudio) {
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

            Spacer(modifier = Modifier.height(24.dp))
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

    if (showWindowStartDatePicker) {
        val startState = rememberDatePickerState(initialSelectedDateMillis = nagWindowStartMillis ?: System.currentTimeMillis())
        DatePickerDialog(
            onDismissRequest = { showWindowStartDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val selectedUtc = startState.selectedDateMillis
                    if (selectedUtc != null) {
                        val utcCal = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
                            timeInMillis = selectedUtc
                        }
                        val prevStart = nagWindowStartMillis ?: System.currentTimeMillis()
                        val prevDuration = expirationTimeMillis?.let { (it - prevStart).takeIf { d -> d > 0L } }
                        val target = Calendar.getInstance().apply {
                            timeInMillis = nagWindowStartMillis ?: Calendar.getInstance().apply {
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
                        nagWindowStartMillis = nextStart
                        if (prevDuration != null && (expirationTimeMillis == null || nextStart >= expirationTimeMillis!!)) {
                            expirationTimeMillis = nextStart + prevDuration
                        }
                    }
                    showWindowStartDatePicker = false
                }) { Text("Set Start Date") }
            },
            dismissButton = { TextButton(onClick = { showWindowStartDatePicker = false }) { Text("Cancel") } },
        ) {
            DatePicker(state = startState)
        }
    }

    if (showWindowStartTimePicker) {
        val baseCal = Calendar.getInstance().apply {
            timeInMillis = nagWindowStartMillis ?: System.currentTimeMillis()
        }
        val tpState = rememberTimePickerState(
            initialHour = baseCal.get(Calendar.HOUR_OF_DAY),
            initialMinute = baseCal.get(Calendar.MINUTE),
        )
        AlertDialog(
            onDismissRequest = { showWindowStartTimePicker = false },
            title = { Text("Window Start Time") },
            text = { TimePicker(state = tpState) },
            confirmButton = {
                TextButton(onClick = {
                    val prevStart = nagWindowStartMillis ?: System.currentTimeMillis()
                    val prevDuration = expirationTimeMillis?.let { (it - prevStart).takeIf { d -> d > 0L } }
                    baseCal.set(Calendar.HOUR_OF_DAY, tpState.hour)
                    baseCal.set(Calendar.MINUTE, tpState.minute)
                    baseCal.set(Calendar.SECOND, 0)
                    baseCal.set(Calendar.MILLISECOND, 0)
                    val nextStart = baseCal.timeInMillis
                    nagWindowStartMillis = nextStart
                    if (prevDuration != null && (expirationTimeMillis == null || nextStart >= expirationTimeMillis!!)) {
                        expirationTimeMillis = nextStart + prevDuration
                    }
                    showWindowStartTimePicker = false
                }) { Text("Set Time") }
            },
            dismissButton = {
                TextButton(onClick = { showWindowStartTimePicker = false }) { Text("Cancel") }
            },
        )
    }

    if (showExpirationDatePicker) {
        val expState = rememberDatePickerState(initialSelectedDateMillis = expirationTimeMillis ?: System.currentTimeMillis())
        DatePickerDialog(
            onDismissRequest = { showExpirationDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val selectedUtc = expState.selectedDateMillis
                    if (selectedUtc != null) {
                        val utcCal = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
                            timeInMillis = selectedUtc
                        }
                        val target = Calendar.getInstance().apply {
                            if (expirationTimeMillis != null) {
                                timeInMillis = expirationTimeMillis!!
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
                        expirationTimeMillis = target.timeInMillis
                    }
                    showExpirationDatePicker = false
                }) { Text("Set Expiration") }
            },
            dismissButton = { TextButton(onClick = { showExpirationDatePicker = false }) { Text("Cancel") } },
        ) {
            DatePicker(state = expState)
        }
    }

    if (showExpirationTimePicker) {
        val baseCal = Calendar.getInstance().apply {
            timeInMillis = expirationTimeMillis ?: (System.currentTimeMillis() + 12L * 3_600_000L)
        }
        val tpState = rememberTimePickerState(
            initialHour = baseCal.get(Calendar.HOUR_OF_DAY),
            initialMinute = baseCal.get(Calendar.MINUTE),
        )
        AlertDialog(
            onDismissRequest = { showExpirationTimePicker = false },
            title = { Text("Expiration Time") },
            text = { TimePicker(state = tpState) },
            confirmButton = {
                TextButton(onClick = {
                    baseCal.set(Calendar.HOUR_OF_DAY, tpState.hour)
                    baseCal.set(Calendar.MINUTE, tpState.minute)
                    baseCal.set(Calendar.SECOND, 0)
                    baseCal.set(Calendar.MILLISECOND, 0)
                    expirationTimeMillis = baseCal.timeInMillis
                    showExpirationTimePicker = false
                }) { Text("Set Time") }
            },
            dismissButton = {
                TextButton(onClick = { showExpirationTimePicker = false }) { Text("Cancel") }
            },
        )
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
            previewUsage = if (usesAlarmAudio) {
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
        modifier = Modifier.padding(top = 2.dp),
    )
}

@Composable
private fun CollapsibleEditorCard(
    title: String,
    summary: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    expanded: Boolean,
    onToggle: () -> Unit,
    testTag: String,
    content: @Composable () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, if (expanded) accent.copy(alpha = 0.28f) else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .testTag(testTag),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(
                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    content()
                }
            }
        }
    }
}

@Composable
private fun EscalatingDeliveryCard(
    enabled: Boolean,
    hasExpiration: Boolean,
    windowStartMillis: Long,
    expirationTimeMillis: Long?,
    nowMillis: Long,
    recurrence: RecurrenceType,
    recurrenceIntervalDays: Int,
    quietHoursEnabled: Boolean,
    quietStartMinutes: Int,
    quietEndMinutes: Int,
    pinPermille: Int,
    alarmPermille: Int,
    onSplitChanged: (Int, Int) -> Unit,
    onResetSplit: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    val semantic = VigilThemeTokens.colors
    Surface(
        color = if (enabled) semantic.critical.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = if (enabled) 1.4.dp else 1.dp,
            color = if (enabled) semantic.critical.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(semantic.critical.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.TrendingUp, contentDescription = null, tint = semantic.critical, modifier = Modifier.size(18.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Escalate as Deadline Nears",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (hasExpiration) {
                            "Slide the nodes to choose when alerts pin or ring."
                        } else {
                            "Set an expiration time above to unlock escalation."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = enabled,
                    enabled = hasExpiration,
                    onCheckedChange = onToggle,
                    modifier = Modifier.testTag("nag_escalate_switch"),
                )
            }

            if (enabled && expirationTimeMillis != null) {
                val plannedNudges = remember(
                    windowStartMillis,
                    expirationTimeMillis,
                    nowMillis,
                    recurrence,
                    recurrenceIntervalDays,
                    quietHoursEnabled,
                    quietStartMinutes,
                    quietEndMinutes,
                ) {
                    TimeFormatters.computeNagScheduleTimestamps(
                        nowMillis = nowMillis,
                        windowStartMillis = windowStartMillis,
                        expirationTimeMillis = expirationTimeMillis,
                        recurrence = recurrence,
                        recurrenceIntervalDays = recurrenceIntervalDays,
                        quietHoursEnabled = quietHoursEnabled,
                        quietStartMinutes = quietStartMinutes,
                        quietEndMinutes = quietEndMinutes,
                    )
                }
                EscalationTimelineSlider(
                    nudges = plannedNudges,
                    windowStartMillis = windowStartMillis,
                    expirationTimeMillis = expirationTimeMillis,
                    nowMillis = nowMillis,
                    pinPermille = pinPermille,
                    alarmPermille = alarmPermille,
                    quietHoursActive = quietHoursEnabled && quietStartMinutes != quietEndMinutes,
                    onSplitChanged = onSplitChanged,
                    onResetDefault = onResetSplit,
                )
            }
        }
    }
}
