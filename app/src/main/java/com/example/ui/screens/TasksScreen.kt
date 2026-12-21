package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.alarm.VigilNotificationHelper
import com.example.data.local.DeliveryMode
import com.example.data.local.SmartList
import com.example.data.local.SortOption
import com.example.data.local.TaskEntity
import com.example.data.local.TaskListEntity
import com.example.data.local.TaskPriority
import com.example.data.local.TaskWithDetails
import com.example.ui.components.TaskCard
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.VigilThemeTokens
import com.example.util.TimeFormatters
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TasksScreen(
    allTasks: List<TaskWithDetails>,
    lists: List<TaskListEntity>,
    selectedSmartList: SmartList,
    selectedCustomListId: Long?,
    selectedTaskId: Long?,
    searchQuery: String,
    sortOption: SortOption,
    onSelectSmartList: (SmartList) -> Unit,
    onClearCustomList: () -> Unit,
    onSearchChange: (String) -> Unit,
    onSortChange: (SortOption) -> Unit,
    onTaskClick: (Long) -> Unit,
    onToggleComplete: (TaskEntity) -> Unit,
    onToggleStar: (TaskEntity) -> Unit,
    onQuickReschedule: (TaskEntity) -> Unit,
    onAddTask: (TaskPriority) -> Unit,
    onClearCompleted: () -> Unit,
    onOpenAlarmSettings: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val semantic = VigilThemeTokens.colors
    val listsById = remember(lists) { lists.associateBy { it.id } }
    val activeCustomList = selectedCustomListId?.let { listsById[it] }

    var searchExpanded by remember { mutableStateOf(false) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000L)
            now = System.currentTimeMillis()
        }
    }

    val dateEyebrow = remember(now) {
        SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date(now)).uppercase()
    }

    val hasNotifPerm = VigilNotificationHelper.hasNotificationPermission(context)
    val canExact = VigilNotificationHelper.canScheduleExactAlarms(context)
    val canFsi = VigilNotificationHelper.canUseFullScreenIntent(context)
    val batteryOk = VigilNotificationHelper.isIgnoringBatteryOptimizations(context)
    val needsPermissionAttention = !hasNotifPerm || !canExact || !canFsi || !batteryOk

    // Live counts for pulse strip & filter chips
    val countsBySmart = remember(allTasks, now) {
        val endToday = TimeFormatters.endOfTodayMillis(now)
        mapOf(
            SmartList.TODAY to allTasks.count { !it.task.isCompleted && (it.task.effectiveTriggerMillis == null || it.task.effectiveTriggerMillis!! <= endToday) },
            SmartList.ALARMS to allTasks.count { !it.task.isCompleted && it.task.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM },
            SmartList.OVERDUE to allTasks.count { !it.task.isCompleted && (it.task.effectiveTriggerMillis ?: Long.MAX_VALUE) < now },
            SmartList.UPCOMING to allTasks.count { !it.task.isCompleted && it.task.effectiveTriggerMillis != null && TimeFormatters.isFutureAfterToday(it.task.effectiveTriggerMillis!!, now) },
            SmartList.STARRED to allTasks.count { !it.task.isCompleted && (it.task.isStarred || it.task.priorityLevel >= 2) },
            SmartList.ALL to allTasks.count { !it.task.isCompleted },
            SmartList.COMPLETED to allTasks.count { it.task.isCompleted },
        )
    }

    val nextUpcomingAlarm = remember(allTasks, now) {
        allTasks
            .map { it.task }
            .filter { !it.isCompleted && it.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM && it.effectiveTriggerMillis != null }
            .sortedBy { it.effectiveTriggerMillis }
            .firstOrNull { (it.effectiveTriggerMillis ?: 0L) >= now - 60_000L }
            ?: allTasks
                .map { it.task }
                .filter { !it.isCompleted && it.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM && it.effectiveTriggerMillis != null }
                .minByOrNull { it.effectiveTriggerMillis ?: Long.MAX_VALUE }
    }

    val filteredTasks = remember(allTasks, selectedSmartList, activeCustomList, searchQuery, sortOption, now) {
        val endToday = TimeFormatters.endOfTodayMillis(now)
        val base = allTasks.filter { details ->
            val t = details.task
            if (activeCustomList != null) {
                t.listId == activeCustomList.id && !t.isCompleted
            } else {
                val trig = t.effectiveTriggerMillis
                when (selectedSmartList) {
                    SmartList.TODAY -> !t.isCompleted && (trig == null || trig <= endToday)
                    SmartList.ALARMS -> !t.isCompleted && t.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM
                    SmartList.OVERDUE -> !t.isCompleted && trig != null && trig < now
                    SmartList.UPCOMING -> !t.isCompleted && trig != null && TimeFormatters.isFutureAfterToday(trig, now)
                    SmartList.STARRED -> !t.isCompleted && (t.isStarred || t.priorityLevel >= 2)
                    SmartList.ALL -> !t.isCompleted
                    SmartList.COMPLETED -> t.isCompleted
                }
            }
        }

        val searched = if (searchQuery.isBlank()) base else {
            val q = searchQuery.trim().lowercase()
            base.filter {
                it.task.title.lowercase().contains(q) ||
                    it.task.notes.lowercase().contains(q) ||
                    it.subtasks.any { s -> s.title.lowercase().contains(q) }
            }
        }

        when (sortOption) {
            SortOption.DUE_DATE -> searched.sortedWith(
                compareBy<TaskWithDetails> { it.task.effectiveTriggerMillis == null }
                    .thenBy { it.task.effectiveTriggerMillis ?: Long.MAX_VALUE }
                    .thenByDescending { it.task.priorityLevel }
            )
            SortOption.PRIORITY -> searched.sortedWith(
                compareByDescending<TaskWithDetails> { it.task.priorityLevel }
                    .thenBy { it.task.effectiveTriggerMillis ?: Long.MAX_VALUE }
            )
            SortOption.TITLE -> searched.sortedBy { it.task.title.lowercase() }
            SortOption.CREATED -> searched.sortedByDescending { it.task.createdAt }
        }
    }

    val showHomeOverview = activeCustomList == null &&
        searchQuery.isBlank() &&
        (selectedSmartList == SmartList.TODAY || selectedSmartList == SmartList.ALL)

    Column(modifier = modifier.fillMaxSize()) {
        // Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (activeCustomList != null) "CUSTOM LIST" else "VIGIL · $dateEyebrow",
                    style = MonoTimeStyle,
                    color = MaterialTheme.colorScheme.secondary,
                )
                Text(
                    text = activeCustomList?.name ?: selectedSmartList.label,
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            if (activeCustomList != null) {
                IconButton(onClick = onClearCustomList) {
                    Icon(Icons.Rounded.Close, contentDescription = "Back to smart lists")
                }
            }
            IconButton(
                onClick = {
                    searchExpanded = !searchExpanded
                    if (!searchExpanded) onSearchChange("")
                },
                modifier = Modifier.testTag("search_toggle_button"),
            ) {
                Icon(
                    imageVector = if (searchExpanded) Icons.Rounded.Close else Icons.Rounded.Search,
                    contentDescription = "Search tasks",
                )
            }
            Box {
                IconButton(
                    onClick = { sortMenuExpanded = true },
                    modifier = Modifier.testTag("sort_menu_button"),
                ) {
                    Icon(Icons.Rounded.Sort, contentDescription = "Sort tasks")
                }
                DropdownMenu(
                    expanded = sortMenuExpanded,
                    onDismissRequest = { sortMenuExpanded = false },
                ) {
                    SortOption.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.label) },
                            onClick = {
                                onSortChange(option)
                                sortMenuExpanded = false
                            },
                        )
                    }
                    if (selectedSmartList == SmartList.COMPLETED) {
                        DropdownMenuItem(
                            text = { Text("Clear all completed", color = semantic.critical) },
                            leadingIcon = { Icon(Icons.Rounded.DeleteSweep, contentDescription = null, tint = semantic.critical) },
                            onClick = {
                                onClearCompleted()
                                sortMenuExpanded = false
                            },
                        )
                    }
                }
            }
        }

        AnimatedVisibility(visible = searchExpanded) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search tasks, notes, subtasks...") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 148.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Permission attention banner
            if (needsPermissionAttention) {
                item(key = "perm_banner") {
                    Surface(
                        color = semantic.medium.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, semantic.medium.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(semantic.medium.copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = semantic.medium)
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Unlock Full-Screen Alarms",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = buildString {
                                        val missing = mutableListOf<String>()
                                        if (!hasNotifPerm) missing.add("Notifications")
                                        if (!canExact) missing.add("Exact Alarms")
                                        if (!canFsi) missing.add("Full-Screen Intent")
                                        if (!batteryOk) missing.add("Unrestricted Battery")
                                        append("Enable: ${missing.joinToString(", ")}")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(
                                onClick = {
                                    if (!hasNotifPerm) onRequestNotificationPermission()
                                    else onOpenAlarmSettings()
                                }
                            ) {
                                Text("Fix")
                            }
                        }
                    }
                }
            }

            // Consolidated Next Alarm hero card & daily summary strip (replaces old Alarms tab overview)
            if (showHomeOverview) {
                item(key = "next_alarm_hero") {
                    NextAlarmHeroCard(
                        nextAlarm = nextUpcomingAlarm,
                        totalAlarmCount = countsBySmart[SmartList.ALARMS] ?: 0,
                        nowMillis = now,
                        onEditAlarm = onTaskClick,
                        onViewAllAlarms = { onSelectSmartList(SmartList.ALARMS) },
                        onAddAlarm = { onAddTask(TaskPriority.HIGH) },
                    )
                }
                item(key = "daily_pulse_strip") {
                    DailyPulseStrip(
                        todayCount = countsBySmart[SmartList.TODAY] ?: 0,
                        alarmCount = countsBySmart[SmartList.ALARMS] ?: 0,
                        overdueCount = countsBySmart[SmartList.OVERDUE] ?: 0,
                        selectedSmartList = selectedSmartList,
                        onSelect = onSelectSmartList,
                    )
                }
            }

            // Smart List Filter Chips with live counts
            item(key = "smart_chips_row") {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    items(SmartList.entries) { smart ->
                        val selected = activeCustomList == null && selectedSmartList == smart
                        val count = countsBySmart[smart] ?: 0
                        val label = if (count > 0) "${smart.label} · $count" else smart.label
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectSmartList(smart) },
                            label = { Text(label) },
                            modifier = Modifier.testTag("smart_chip_${smart.name.lowercase()}"),
                        )
                    }
                }
            }

            if (filteredTasks.isEmpty()) {
                item(key = "empty_state") {
                    TasksEmptyState(
                        searchQuery = searchQuery,
                        selectedSmartList = selectedSmartList,
                        onAddTask = onAddTask,
                    )
                }
            } else if (activeCustomList == null && selectedSmartList == SmartList.TODAY) {
                val overdue = filteredTasks.filter {
                    (it.task.effectiveTriggerMillis ?: Long.MAX_VALUE) < now
                }
                val scheduledToday = filteredTasks.filter {
                    val trig = it.task.effectiveTriggerMillis
                    trig != null && trig >= now
                }
                val anytime = filteredTasks.filter { it.task.effectiveTriggerMillis == null }

                if (overdue.isNotEmpty()) {
                    item(key = "hdr_overdue") {
                        SectionLabel("Overdue (${overdue.size})", semantic.critical)
                    }
                    items(overdue, key = { it.task.id }) { details ->
                        TaskCard(
                            item = details,
                            list = listsById[details.task.listId],
                            isSelected = selectedTaskId == details.task.id,
                            onClick = { onTaskClick(details.task.id) },
                            onToggleComplete = { onToggleComplete(details.task) },
                            onToggleStar = { onToggleStar(details.task) },
                            onQuickReschedule = { onQuickReschedule(details.task) },
                        )
                    }
                }

                if (scheduledToday.isNotEmpty()) {
                    item(key = "hdr_scheduled") {
                        SectionLabel("Alarms & Timed (${scheduledToday.size})", MaterialTheme.colorScheme.primary)
                    }
                    items(scheduledToday, key = { it.task.id }) { details ->
                        TaskCard(
                            item = details,
                            list = listsById[details.task.listId],
                            isSelected = selectedTaskId == details.task.id,
                            onClick = { onTaskClick(details.task.id) },
                            onToggleComplete = { onToggleComplete(details.task) },
                            onToggleStar = { onToggleStar(details.task) },
                            onQuickReschedule = { onQuickReschedule(details.task) },
                        )
                    }
                }

                if (anytime.isNotEmpty()) {
                    item(key = "hdr_anytime") {
                        SectionLabel("Anytime (${anytime.size})", MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    items(anytime, key = { it.task.id }) { details ->
                        TaskCard(
                            item = details,
                            list = listsById[details.task.listId],
                            isSelected = selectedTaskId == details.task.id,
                            onClick = { onTaskClick(details.task.id) },
                            onToggleComplete = { onToggleComplete(details.task) },
                            onToggleStar = { onToggleStar(details.task) },
                            onQuickReschedule = { onQuickReschedule(details.task) },
                        )
                    }
                }
            } else {
                items(filteredTasks, key = { it.task.id }) { details ->
                    TaskCard(
                        item = details,
                        list = listsById[details.task.listId],
                        isSelected = selectedTaskId == details.task.id,
                        onClick = { onTaskClick(details.task.id) },
                        onToggleComplete = { onToggleComplete(details.task) },
                        onToggleStar = { onToggleStar(details.task) },
                        onQuickReschedule = { onQuickReschedule(details.task) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TasksEmptyState(
    searchQuery: String,
    selectedSmartList: SmartList,
    onAddTask: (TaskPriority) -> Unit,
) {
    val isAlarmsView = selectedSmartList == SmartList.ALARMS
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 24.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_empty_today),
            contentDescription = if (isAlarmsView) "No alarms scheduled" else "No tasks scheduled",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth(0.82f)
                .height(176.dp)
                .clip(RoundedCornerShape(24.dp)),
        )
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = when {
                searchQuery.isNotBlank() -> "No matching tasks"
                isAlarmsView -> "No full-screen alarms yet"
                else -> stringResource(R.string.empty_today_title)
            },
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = when {
                searchQuery.isNotBlank() -> "Try another keyword or clear your search filter."
                isAlarmsView -> "Create a task with Full-Screen Alarm delivery so it wakes your screen and demands dismissal."
                else -> stringResource(R.string.empty_today_subtitle)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        if (searchQuery.isBlank() && selectedSmartList != SmartList.COMPLETED) {
            Spacer(modifier = Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { onAddTask(TaskPriority.HIGH) },
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(Icons.Rounded.Alarm, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isAlarmsView) "Set Full-Screen Alarm" else "Priority Alarm")
                }
                if (!isAlarmsView) {
                    OutlinedButton(
                        onClick = { onAddTask(TaskPriority.MEDIUM) },
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Quick Task")
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String, color: Color) {
    Text(
        text = text.uppercase(),
        style = MonoTimeStyle,
        color = color,
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
    )
}
