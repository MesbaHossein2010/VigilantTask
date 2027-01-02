package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.example.R
import com.example.alarm.VigilNotificationHelper
import com.example.data.local.AlarmSettings
import com.example.data.local.SmartList
import com.example.data.local.SortOption
import com.example.data.local.TaskEntity
import com.example.data.local.TaskListEntity
import com.example.data.local.TaskPriority
import com.example.data.local.TaskWithDetails
import com.example.ui.components.DayTimelineClock
import com.example.ui.components.TaskCard
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.VigilThemeTokens
import com.example.util.TimeFormatters
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private enum class TaskFlapKey {
    OVERDUE,
    TODAY,
    TOMORROW,
    UPCOMING,
    NAGGING,
    COMPLETED,
}

private data class PermissionBannerSnapshot(
    val hasNotifPerm: Boolean,
    val canExact: Boolean,
    val canFsi: Boolean,
    val batteryOk: Boolean,
    val oemBannerDismissed: Boolean,
) {
    val needsAttention: Boolean get() = !hasNotifPerm || !canExact || !canFsi || !batteryOk
}

private data class GroupedTasksSnapshot(
    val overdue: List<TaskWithDetails>,
    val today: List<TaskWithDetails>,
    val tomorrow: List<TaskWithDetails>,
    val upcoming: List<TaskWithDetails>,
    val nagging: List<TaskWithDetails>,
    val completed: List<TaskWithDetails>,
)

@Composable
fun TasksScreen(
    allTasks: List<TaskWithDetails>,
    lists: List<TaskListEntity>,
    selectedSmartList: SmartList,
    selectedCustomListId: Long?,
    selectedTaskId: Long?,
    highlightedTaskId: Long? = null,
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
    onOpenOemLockScreenGuide: () -> Unit = {},
    onRequestNotificationPermission: () -> Unit,
    settings: AlarmSettings = AlarmSettings(),
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val semantic = VigilThemeTokens.colors
    val listsById = remember(lists) { lists.associateBy { it.id } }
    val activeCustomList = selectedCustomListId?.let { listsById[it] }

    var searchExpanded by remember { mutableStateOf(false) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val activeNotifiedTaskIds by VigilNotificationHelper.activeNotifiedTaskIds.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

    // Default flap expansion state inspired by Todoist Upcoming / Things 3
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val canReturnToTimeline = activeCustomList == null && searchQuery.isBlank()
    var showFlaps by rememberSaveable { mutableStateOf(false) }
    val effectiveShowFlaps = showFlaps || !canReturnToTimeline
    val pageProgress = remember { Animatable(if (effectiveShowFlaps) 1f else 0f) }
    val snapSpring = remember {
        spring<Float>(dampingRatio = 0.90f, stiffness = 420f)
    }

    fun snapToFlaps(target: Boolean) {
        showFlaps = target
        scope.launch {
            pageProgress.animateTo(if (target) 1f else 0f, snapSpring)
        }
    }

    LaunchedEffect(effectiveShowFlaps) {
        pageProgress.animateTo(if (effectiveShowFlaps) 1f else 0f, snapSpring)
    }

    BackHandler(enabled = showFlaps && canReturnToTimeline) {
        snapToFlaps(false)
    }

    val flapExpanded = remember {
        mutableStateMapOf(
            TaskFlapKey.OVERDUE to true,
            TaskFlapKey.TODAY to true,
            TaskFlapKey.TOMORROW to true,
            TaskFlapKey.UPCOMING to false,
            TaskFlapKey.NAGGING to true,
            TaskFlapKey.COMPLETED to false,
        )
    }

    val oemPopupRelevant = remember { com.example.util.OemAutoStartHelper.needsOemLockScreenPopupPermission() }
    fun readPermSnapshot(): PermissionBannerSnapshot = PermissionBannerSnapshot(
        hasNotifPerm = VigilNotificationHelper.hasNotificationPermission(context),
        canExact = VigilNotificationHelper.canScheduleExactAlarms(context),
        canFsi = VigilNotificationHelper.canUseFullScreenIntent(context),
        batteryOk = VigilNotificationHelper.isIgnoringBatteryOptimizations(context) ||
            com.example.util.OemAutoStartHelper.isBatteryConfirmed(context),
        oemBannerDismissed = !oemPopupRelevant ||
            com.example.util.OemAutoStartHelper.isLockScreenBannerDismissed(context) ||
            com.example.util.OemAutoStartHelper.isLockScreenConfirmed(context),
    )
    var permSnapshot by remember { mutableStateOf(readPermSnapshot()) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                now = System.currentTimeMillis()
                permSnapshot = readPermSnapshot()
                scope.launch {
                    VigilNotificationHelper.refreshActiveNotificationsAsync(context)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(lifecycleOwner, context) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            VigilNotificationHelper.refreshActiveNotificationsAsync(context)
            while (true) {
                val cur = System.currentTimeMillis()
                now = cur
                val msToNextMinute = (60_000L - (cur % 60_000L)).coerceAtLeast(1_000L) + 50L
                delay(msToNextMinute)
                now = System.currentTimeMillis()
                VigilNotificationHelper.refreshActiveNotificationsAsync(context)
            }
        }
    }

    val dayKey = remember(now) { TimeFormatters.startOfTodayMillis(now) }
    val dateEyebrow = remember(dayKey) {
        SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date(dayKey)).uppercase()
    }
    val todayShort = remember(dayKey) {
        SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(dayKey))
    }
    val tomorrowShort = remember(dayKey) {
        val cal = Calendar.getInstance().apply {
            timeInMillis = dayKey
            add(Calendar.DAY_OF_YEAR, 1)
        }
        SimpleDateFormat("MMM d", Locale.getDefault()).format(cal.time)
    }

    val hasNotifPerm = permSnapshot.hasNotifPerm
    val canExact = permSnapshot.canExact
    val canFsi = permSnapshot.canFsi
    val batteryOk = permSnapshot.batteryOk
    val needsPermissionAttention = permSnapshot.needsAttention
    val oemPopupBannerDismissed = permSnapshot.oemBannerDismissed

    // Minimal top-level quick filter bar (unified Tasks model — no separate Alarms concept)
    val quickFilters = remember {
        listOf(SmartList.ALL, SmartList.PRIORITY, SmartList.STARRED)
    }

    // Apply custom list, quick filter, search, and sort BEFORE grouping into horizontal flaps
    val filteredAll = remember(allTasks, selectedSmartList, activeCustomList, searchQuery, sortOption, now) {
        val base = allTasks.filter { details ->
            val t = details.task
            val matchesList = if (activeCustomList != null) t.listId == activeCustomList.id else true
            val matchesSmart = when {
                activeCustomList != null -> true
                selectedSmartList == SmartList.PRIORITY -> t.priorityLevel >= TaskPriority.HIGH.level
                selectedSmartList == SmartList.STARRED -> t.isStarred
                selectedSmartList == SmartList.TODAY -> {
                    val trig = t.effectiveTriggerMillis
                    !t.isCompleted && (trig == null || trig <= TimeFormatters.endOfTodayMillis(now))
                }
                selectedSmartList == SmartList.OVERDUE -> {
                    val trig = t.effectiveTriggerMillis
                    !t.isCompleted && !t.isReminder && trig != null && trig < now
                }
                selectedSmartList == SmartList.UPCOMING -> {
                    val trig = t.effectiveTriggerMillis
                    !t.isCompleted && trig != null && TimeFormatters.isFutureAfterToday(trig, now)
                }
                selectedSmartList == SmartList.COMPLETED -> t.isCompleted
                else -> true // ALL: show everything in horizontal collapsible flaps
            }
            matchesList && matchesSmart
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

    val startOfToday = remember(now) { TimeFormatters.startOfTodayMillis(now) }
    val endOfToday = remember(now) { TimeFormatters.endOfTodayMillis(now) }
    val endOfTomorrow = remember(now) { TimeFormatters.endOfTomorrowMillis(now) }

    val groupedTasks = remember(filteredAll, now, startOfToday, endOfToday, endOfTomorrow, activeNotifiedTaskIds) {
        val overdue = ArrayList<TaskWithDetails>()
        val today = ArrayList<TaskWithDetails>()
        val tomorrow = ArrayList<TaskWithDetails>()
        val upcoming = ArrayList<TaskWithDetails>()
        val nagging = ArrayList<TaskWithDetails>()
        val completed = ArrayList<TaskWithDetails>()
        filteredAll.forEach { details ->
            val t = details.task
            if (t.isCompleted) {
                completed.add(details)
                return@forEach
            }
            if (t.isNagging) {
                if (t.nagMissed) {
                    if (!t.isReminder) overdue.add(details)
                } else {
                    nagging.add(details)
                }
                return@forEach
            }
            val trig = t.effectiveTriggerMillis
            val isNotifiedToday = t.id in activeNotifiedTaskIds && trig != null && trig in startOfToday..endOfToday
            val reminderTodayOrEarlier = t.isReminder && trig != null && trig <= endOfToday
            when {
                !t.isReminder && trig != null && trig < now && !isNotifiedToday -> overdue.add(details)
                trig == null || trig in now..endOfToday || isNotifiedToday || reminderTodayOrEarlier -> today.add(details)
                trig <= endOfTomorrow -> tomorrow.add(details)
                else -> upcoming.add(details)
            }
        }
        GroupedTasksSnapshot(
            overdue = overdue,
            today = today,
            tomorrow = tomorrow,
            upcoming = upcoming,
            nagging = nagging,
            completed = completed,
        )
    }
    val overdueTasks = groupedTasks.overdue
    val todayTasks = groupedTasks.today
    val tomorrowTasks = groupedTasks.tomorrow
    val upcomingTasks = groupedTasks.upcoming
    val naggingTasks = groupedTasks.nagging
    val completedTasks = groupedTasks.completed

    // Scroll & pulse highlight when user taps a notification (never auto-opens the editor)
    LaunchedEffect(highlightedTaskId) {
        val targetId = highlightedTaskId ?: return@LaunchedEffect
        snapToFlaps(true)
        val targetFlap = when {
            overdueTasks.any { it.task.id == targetId } -> TaskFlapKey.OVERDUE
            todayTasks.any { it.task.id == targetId } -> TaskFlapKey.TODAY
            tomorrowTasks.any { it.task.id == targetId } -> TaskFlapKey.TOMORROW
            upcomingTasks.any { it.task.id == targetId } -> TaskFlapKey.UPCOMING
            naggingTasks.any { it.task.id == targetId } -> TaskFlapKey.NAGGING
            completedTasks.any { it.task.id == targetId } -> TaskFlapKey.COMPLETED
            else -> null
        }
        if (targetFlap != null) {
            flapExpanded[targetFlap] = true
        }
        delay(140L)
        val itemKeys = buildList {
            if (needsPermissionAttention) add("perm_banner")
            if (oemPopupRelevant && !oemPopupBannerDismissed) add("oem_lockscreen_banner")
            if (overdueTasks.isNotEmpty()) {
                add("flap_overdue")
                if (flapExpanded[TaskFlapKey.OVERDUE] != false) overdueTasks.forEach { add("ov_${it.task.id}") }
            }
            if (todayTasks.isNotEmpty()) {
                add("flap_today")
                if (flapExpanded[TaskFlapKey.TODAY] != false) todayTasks.forEach { add("td_${it.task.id}") }
            }
            if (tomorrowTasks.isNotEmpty()) {
                add("flap_tomorrow")
                if (flapExpanded[TaskFlapKey.TOMORROW] != false) tomorrowTasks.forEach { add("tm_${it.task.id}") }
            }
            if (upcomingTasks.isNotEmpty()) {
                add("flap_upcoming")
                if (flapExpanded[TaskFlapKey.UPCOMING] == true) upcomingTasks.forEach { add("up_${it.task.id}") }
            }
            if (naggingTasks.isNotEmpty()) {
                add("flap_nagging")
                if (flapExpanded[TaskFlapKey.NAGGING] != false) naggingTasks.forEach { add("nag_${it.task.id}") }
            }
            if (completedTasks.isNotEmpty()) {
                add("flap_completed")
                if (flapExpanded[TaskFlapKey.COMPLETED] == true) completedTasks.forEach { add("dn_${it.task.id}") }
            }
        }
        val idx = itemKeys.indexOfFirst { it.endsWith("_$targetId") }
        if (idx >= 0) {
            listState.animateScrollToItem(idx)
        }
    }

    val hasScheduledActive = overdueTasks.isNotEmpty() || todayTasks.isNotEmpty() ||
        tomorrowTasks.isNotEmpty() || upcomingTasks.isNotEmpty() || naggingTasks.isNotEmpty()
    val forceExpandForSearch = searchQuery.isNotBlank()

    val badgeCounts = remember(allTasks) {
        var hp = 0
        var starred = 0
        allTasks.forEach { details ->
            val t = details.task
            if (!t.isCompleted) {
                if (t.priorityLevel >= TaskPriority.HIGH.level) hp++
                if (t.isStarred) starred++
            }
        }
        hp to starred
    }
    val highPriorityCount = badgeCounts.first
    val starredCount = badgeCounts.second

    val showTimelinePage by remember {
        derivedStateOf { canReturnToTimeline && pageProgress.value < 0.999f }
    }
    val showFlapsPage by remember {
        derivedStateOf { !canReturnToTimeline || pageProgress.value > 0.001f }
    }

    // True 2-page vertical snap: Page 0 = full-screen Circle, Page 1 = full-screen Tasks & Flaps
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds(),
    ) {
        val viewportHeight = maxHeight
        val pageHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        val flapsNestedScroll = remember(pageHeightPx, canReturnToTimeline) {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (!canReturnToTimeline) return Offset.Zero
                    if (pageProgress.value < 0.999f && available.y != 0f) {
                        val next = (pageProgress.value - available.y / pageHeightPx).coerceIn(0f, 1f)
                        scope.launch { pageProgress.snapTo(next) }
                        return Offset(0f, available.y)
                    }
                    return Offset.Zero
                }

                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    if (!canReturnToTimeline) return Offset.Zero
                    if (source == NestedScrollSource.UserInput && available.y > 0f && !listState.canScrollBackward) {
                        val next = (pageProgress.value - available.y / pageHeightPx).coerceIn(0f, 1f)
                        scope.launch { pageProgress.snapTo(next) }
                        return Offset(0f, available.y)
                    }
                    return Offset.Zero
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (!canReturnToTimeline) return Velocity.Zero
                    if (pageProgress.value < 0.999f) {
                        if (pageProgress.value < 0.94f || available.y > 280f) {
                            snapToFlaps(false)
                        } else {
                            snapToFlaps(true)
                        }
                        return available
                    }
                    return Velocity.Zero
                }
            }
        }

        // Page 0: Full-screen serene 24h Circular Day Timeline (tiny swipe up switches completely to Flaps)
        if (showTimelinePage) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = pageProgress.value
                        translationY = -p * pageHeightPx
                        alpha = (1f - p * 0.35f).coerceIn(0f, 1f)
                    }
                    .draggable(
                        orientation = Orientation.Vertical,
                        state = rememberDraggableState { delta ->
                            if (delta < 0f || pageProgress.value > 0f) {
                                val next = (pageProgress.value - delta / pageHeightPx).coerceIn(0f, 1f)
                                scope.launch { pageProgress.snapTo(next) }
                            }
                        },
                        onDragStopped = { velocity ->
                            if (pageProgress.value > 0.055f || velocity < -280f) {
                                snapToFlaps(true)
                            } else {
                                snapToFlaps(false)
                            }
                        },
                    )
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                DayTimelineClock(
                    allTasks = allTasks,
                    listsById = listsById,
                    nowMillis = now,
                    onItemClick = onTaskClick,
                    settings = settings,
                    viewportHeightDp = (viewportHeight - 12.dp).coerceAtLeast(360.dp),
                    onScrollToTasks = { snapToFlaps(true) },
                )
            }
        }

        // Page 1: Full-screen Tasks Header, Filters, Banners & Collapsible Flaps
        if (showFlapsPage) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = pageProgress.value
                        translationY = (1f - p) * pageHeightPx
                    }
                    .nestedScroll(flapsNestedScroll),
            ) {
                // Header area (also supports dragging down anywhere on it to return straight to the Circle)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .draggable(
                            orientation = Orientation.Vertical,
                            enabled = canReturnToTimeline,
                            state = rememberDraggableState { delta ->
                                if (delta > 0f || pageProgress.value < 1f) {
                                    val next = (pageProgress.value - delta / pageHeightPx).coerceIn(0f, 1f)
                                    scope.launch { pageProgress.snapTo(next) }
                                }
                            },
                            onDragStopped = { velocity ->
                                if (pageProgress.value < 0.94f || velocity > 280f) {
                                    snapToFlaps(false)
                                } else {
                                    snapToFlaps(true)
                                }
                            },
                        ),
                ) {
                    if (canReturnToTimeline) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(99.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(
                                    0.75.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(99.dp))
                                    .clickable(
                                        role = Role.Button,
                                        onClickLabel = "Back to timeline circle",
                                        onClick = { snapToFlaps(false) },
                                    )
                                    .testTag("flaps_back_to_timeline"),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(start = 10.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowUp,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = "Timeline",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    // Minimal Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 12.dp, top = if (canReturnToTimeline) 2.dp else 12.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (activeCustomList != null) "CUSTOM LIST" else "VIGIL · $dateEyebrow",
                                style = MonoTimeStyle,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                            Text(
                                text = activeCustomList?.name ?: "Tasks",
                                style = MaterialTheme.typography.displaySmall,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                        }
                        if (activeCustomList != null) {
                            IconButton(onClick = onClearCustomList) {
                                Icon(Icons.Rounded.Close, contentDescription = "Back to all tasks")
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
                                if (completedTasks.isNotEmpty()) {
                                    DropdownMenuItem(
                                        text = { Text("Clear past", color = semantic.critical) },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.DeleteSweep, contentDescription = null, tint = semantic.critical)
                                        },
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

                    // Clean single-row quick filter bar (All · High Priority · Starred)
                    if (activeCustomList == null) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(quickFilters) { smart ->
                                val selected = selectedSmartList == smart ||
                                    (smart == SmartList.ALL && selectedSmartList !in quickFilters)
                                val label = when (smart) {
                                    SmartList.PRIORITY -> if (highPriorityCount > 0) "High Priority · $highPriorityCount" else "High Priority"
                                    SmartList.STARRED -> if (starredCount > 0) "Starred · $starredCount" else "Starred"
                                    else -> "All Tasks"
                                }
                                FilterChip(
                                    selected = selected,
                                    onClick = { onSelectSmartList(smart) },
                                    leadingIcon = when (smart) {
                                        SmartList.PRIORITY -> {
                                            {
                                                Icon(
                                                    imageVector = Icons.Rounded.PriorityHigh,
                                                    contentDescription = null,
                                                    tint = if (selected) semantic.critical else semantic.high,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        }
                                        SmartList.STARRED -> {
                                            {
                                                Icon(
                                                    imageVector = Icons.Rounded.Star,
                                                    contentDescription = null,
                                                    tint = semantic.medium,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        }
                                        else -> null
                                    },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("smart_chip_${smart.name.lowercase()}"),
                                )
                            }
                        }
                    }
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {

                // Permission attention banner (placed below the timeline hero so it never crowds the full-screen circle)
                if (needsPermissionAttention) {
                    item(key = "perm_banner") {
                        Surface(
                        color = semantic.medium.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, semantic.medium.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = semantic.medium,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Permissions Needed for Urgent Alerts",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = buildString {
                                        val missing = mutableListOf<String>()
                                        if (!hasNotifPerm) missing.add("Notifications")
                                        if (!canExact) missing.add("Exact Alarms")
                                        if (!canFsi) missing.add("Full-Screen")
                                        if (!batteryOk) missing.add("Battery")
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
                                },
                            ) {
                                Text("Fix", color = semantic.critical)
                            }
                        }
                    }
                }
            }

            // Dismissible OEM Lock-Screen & Background Pop-up banner (Xiaomi/HyperOS, Vivo, Oppo, etc.)
            if (oemPopupRelevant && !oemPopupBannerDismissed) {
                item(key = "oem_lockscreen_banner") {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("oem_popup_banner"),
                    ) {
                        Column(
                            modifier = Modifier.padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsActive,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${com.example.util.OemAutoStartHelper.deviceBrandLabel()}: Lock-Screen Alarm Setup",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = "Enable \"Show on Lock screen\" & background pop-ups so alarms appear without unlocking.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TextButton(
                                    onClick = {
                                        com.example.util.OemAutoStartHelper.setLockScreenBannerDismissed(context, true)
                                        permSnapshot = permSnapshot.copy(oemBannerDismissed = true)
                                    },
                                    modifier = Modifier.testTag("oem_popup_banner_dismiss"),
                                ) {
                                    Text(
                                        text = "Don't show again",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                TextButton(
                                    onClick = onOpenOemLockScreenGuide,
                                    modifier = Modifier.testTag("oem_popup_banner_guide"),
                                ) {
                                    Text(
                                        text = "Open Guide",
                                        color = MaterialTheme.colorScheme.secondary,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (filteredAll.isEmpty()) {
                item(key = "empty_state") {
                    TasksEmptyState(
                        searchQuery = searchQuery,
                        selectedSmartList = selectedSmartList,
                        onAddTask = onAddTask,
                    )
                }
            } else {
                // 1. OVERDUE Flap (always red accent for instant danger hierarchy)
                if (overdueTasks.isNotEmpty()) {
                    val hasNotified = overdueTasks.any { it.task.id in activeNotifiedTaskIds }
                    val expanded = forceExpandForSearch || hasNotified || (flapExpanded[TaskFlapKey.OVERDUE] ?: true)
                    item(key = "flap_overdue") {
                        CollapsibleSectionFlap(
                            title = "Overdue",
                            subtitle = null,
                            count = overdueTasks.size,
                            urgentCount = overdueTasks.count { it.task.priorityLevel >= TaskPriority.HIGH.level },
                            accent = semantic.critical,
                            icon = Icons.Rounded.ErrorOutline,
                            expanded = expanded,
                            onToggle = { flapExpanded[TaskFlapKey.OVERDUE] = !expanded },
                            testTag = "flap_overdue",
                        )
                    }
                    if (expanded) {
                        items(overdueTasks, key = { "ov_${it.task.id}" }) { details ->
                            TaskCard(
                                item = details,
                                list = listsById[details.task.listId],
                                isSelected = selectedTaskId == details.task.id,
                                isHighlighted = highlightedTaskId == details.task.id,
                                isNotified = details.task.id in activeNotifiedTaskIds,
                                onClick = onTaskClick,
                                onToggleComplete = onToggleComplete,
                                onToggleStar = onToggleStar,
                                onQuickReschedule = onQuickReschedule,
                                nowMillis = now,
                            )
                        }
                    }
                }

                // 2. TODAY Flap
                if (todayTasks.isNotEmpty()) {
                    val hasNotified = todayTasks.any { it.task.id in activeNotifiedTaskIds }
                    val expanded = forceExpandForSearch || hasNotified || (flapExpanded[TaskFlapKey.TODAY] ?: true)
                    item(key = "flap_today") {
                        CollapsibleSectionFlap(
                            title = "Today",
                            subtitle = todayShort,
                            count = todayTasks.size,
                            urgentCount = todayTasks.count { it.task.priorityLevel >= TaskPriority.HIGH.level },
                            accent = MaterialTheme.colorScheme.primary,
                            icon = Icons.Rounded.Today,
                            expanded = expanded,
                            onToggle = { flapExpanded[TaskFlapKey.TODAY] = !expanded },
                            testTag = "flap_today",
                        )
                    }
                    if (expanded) {
                        items(todayTasks, key = { "td_${it.task.id}" }) { details ->
                            TaskCard(
                                item = details,
                                list = listsById[details.task.listId],
                                isSelected = selectedTaskId == details.task.id,
                                isHighlighted = highlightedTaskId == details.task.id,
                                isNotified = details.task.id in activeNotifiedTaskIds,
                                onClick = onTaskClick,
                                onToggleComplete = onToggleComplete,
                                onToggleStar = onToggleStar,
                                onQuickReschedule = onQuickReschedule,
                                nowMillis = now,
                            )
                        }
                    }
                }

                // 3. TOMORROW Flap
                if (tomorrowTasks.isNotEmpty()) {
                    val expanded = forceExpandForSearch || (flapExpanded[TaskFlapKey.TOMORROW] ?: true)
                    item(key = "flap_tomorrow") {
                        CollapsibleSectionFlap(
                            title = "Tomorrow",
                            subtitle = tomorrowShort,
                            count = tomorrowTasks.size,
                            urgentCount = tomorrowTasks.count { it.task.priorityLevel >= TaskPriority.HIGH.level },
                            accent = MaterialTheme.colorScheme.secondary,
                            icon = Icons.Rounded.WbTwilight,
                            expanded = expanded,
                            onToggle = { flapExpanded[TaskFlapKey.TOMORROW] = !expanded },
                            testTag = "flap_tomorrow",
                        )
                    }
                    if (expanded) {
                        items(tomorrowTasks, key = { "tm_${it.task.id}" }) { details ->
                            TaskCard(
                                item = details,
                                list = listsById[details.task.listId],
                                isSelected = selectedTaskId == details.task.id,
                                isHighlighted = highlightedTaskId == details.task.id,
                                isNotified = details.task.id in activeNotifiedTaskIds,
                                onClick = onTaskClick,
                                onToggleComplete = onToggleComplete,
                                onToggleStar = onToggleStar,
                                onQuickReschedule = onQuickReschedule,
                                nowMillis = now,
                            )
                        }
                    }
                }

                // 4. UPCOMING (Later) Flap
                if (upcomingTasks.isNotEmpty()) {
                    val expanded = forceExpandForSearch || (flapExpanded[TaskFlapKey.UPCOMING] ?: false)
                    item(key = "flap_upcoming") {
                        CollapsibleSectionFlap(
                            title = "Upcoming",
                            subtitle = "Later days",
                            count = upcomingTasks.size,
                            urgentCount = upcomingTasks.count { it.task.priorityLevel >= TaskPriority.HIGH.level },
                            accent = semantic.low,
                            icon = Icons.Rounded.CalendarMonth,
                            expanded = expanded,
                            onToggle = { flapExpanded[TaskFlapKey.UPCOMING] = !expanded },
                            testTag = "flap_upcoming",
                        )
                    }
                    if (expanded) {
                        items(upcomingTasks, key = { "up_${it.task.id}" }) { details ->
                            TaskCard(
                                item = details,
                                list = listsById[details.task.listId],
                                isSelected = selectedTaskId == details.task.id,
                                isHighlighted = highlightedTaskId == details.task.id,
                                isNotified = details.task.id in activeNotifiedTaskIds,
                                onClick = onTaskClick,
                                onToggleComplete = onToggleComplete,
                                onToggleStar = onToggleStar,
                                onQuickReschedule = onQuickReschedule,
                                nowMillis = now,
                            )
                        }
                    }
                }

                // 5. NAGGING TASKS Flap
                if (naggingTasks.isNotEmpty()) {
                    val hasNotified = naggingTasks.any { it.task.id in activeNotifiedTaskIds }
                    val expanded = forceExpandForSearch || hasNotified || (flapExpanded[TaskFlapKey.NAGGING] ?: true)
                    item(key = "flap_nagging") {
                        CollapsibleSectionFlap(
                            title = "Nagging Tasks",
                            subtitle = "Flexible time windows",
                            count = naggingTasks.size,
                            urgentCount = naggingTasks.count { it.task.priorityLevel >= TaskPriority.HIGH.level },
                            accent = MaterialTheme.colorScheme.error,
                            icon = Icons.Rounded.NotificationsActive,
                            expanded = expanded,
                            onToggle = { flapExpanded[TaskFlapKey.NAGGING] = !expanded },
                            testTag = "flap_nagging",
                        )
                    }
                    if (expanded) {
                        items(naggingTasks, key = { "nag_${it.task.id}" }) { details ->
                            TaskCard(
                                item = details,
                                list = listsById[details.task.listId],
                                isSelected = selectedTaskId == details.task.id,
                                isHighlighted = highlightedTaskId == details.task.id,
                                isNotified = details.task.id in activeNotifiedTaskIds,
                                onClick = onTaskClick,
                                onToggleComplete = onToggleComplete,
                                onToggleStar = onToggleStar,
                                onQuickReschedule = onQuickReschedule,
                                nowMillis = now,
                            )
                        }
                    }
                }

                // 6. PAST Flap (completed tasks + passed one-time reminders, collapsed by default)
                if (completedTasks.isNotEmpty()) {
                    val expanded = forceExpandForSearch || (flapExpanded[TaskFlapKey.COMPLETED] ?: false)
                    item(key = "flap_completed") {
                        CollapsibleSectionFlap(
                            title = "Past",
                            subtitle = "Done & passed",
                            count = completedTasks.size,
                            urgentCount = 0,
                            accent = semantic.success,
                            icon = Icons.Rounded.History,
                            expanded = expanded,
                            onToggle = { flapExpanded[TaskFlapKey.COMPLETED] = !expanded },
                            trailingActionLabel = if (expanded) "Clear" else null,
                            onTrailingAction = if (expanded) onClearCompleted else null,
                            testTag = "flap_completed",
                        )
                    }
                    if (expanded) {
                        items(completedTasks, key = { "dn_${it.task.id}" }) { details ->
                            TaskCard(
                                item = details,
                                list = listsById[details.task.listId],
                                isSelected = selectedTaskId == details.task.id,
                                isHighlighted = highlightedTaskId == details.task.id,
                                onClick = onTaskClick,
                                onToggleComplete = onToggleComplete,
                                onToggleStar = onToggleStar,
                                onQuickReschedule = onQuickReschedule,
                                nowMillis = now,
                            )
                        }
                    }
                }
            }
        }
    }
    }
    }
}

@Composable
private fun CollapsibleSectionFlap(
    title: String,
    subtitle: String?,
    count: Int,
    urgentCount: Int,
    accent: Color,
    icon: ImageVector,
    expanded: Boolean,
    onToggle: () -> Unit,
    testTag: String,
    trailingActionLabel: String? = null,
    onTrailingAction: (() -> Unit)? = null,
) {
    val semantic = VigilThemeTokens.colors
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 0f else -90f,
        label = "flap_chevron",
    )

    Surface(
        onClick = onToggle,
        color = if (title == "Overdue") accent.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (title == "Overdue") accent.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(22.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(accent),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (title == "Overdue") accent else MaterialTheme.colorScheme.onSurface,
            )
            if (subtitle != null) {
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "· $subtitle",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                color = accent.copy(alpha = 0.14f),
                shape = CircleShape,
            ) {
                Text(
                    text = count.toString(),
                    style = MonoTimeStyle.copy(fontWeight = FontWeight.Bold),
                    color = accent,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            if (urgentCount > 0 && title != "Overdue" && !expanded) {
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    color = semantic.critical.copy(alpha = 0.14f),
                    shape = CircleShape,
                ) {
                    Text(
                        text = "$urgentCount urgent",
                        style = MonoTimeStyle,
                        color = semantic.critical,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            if (trailingActionLabel != null && onTrailingAction != null) {
                TextButton(
                    onClick = onTrailingAction,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) {
                    Text(
                        text = trailingActionLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = semantic.critical,
                    )
                }
            }
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(22.dp)
                    .rotate(rotation),
            )
        }
    }
}

@Composable
private fun TasksEmptyState(
    searchQuery: String,
    selectedSmartList: SmartList,
    onAddTask: (TaskPriority) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 28.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_empty_today),
            contentDescription = "No tasks scheduled",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth(0.8f)
                .height(176.dp)
                .clip(RoundedCornerShape(24.dp)),
        )
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = when {
                searchQuery.isNotBlank() -> "No matching tasks"
                selectedSmartList == SmartList.PRIORITY -> "No high priority tasks"
                selectedSmartList == SmartList.STARRED -> "No starred tasks yet"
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
                selectedSmartList == SmartList.PRIORITY -> "Create a task and mark it High or Critical priority when it cannot be missed."
                selectedSmartList == SmartList.STARRED -> "Star any task to keep it handy here."
                else -> "Tap New Task to add your first item. Mark urgent ones High or Critical for full-screen alerts."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        if (searchQuery.isBlank()) {
            Spacer(modifier = Modifier.height(18.dp))
            Button(
                onClick = {
                    onAddTask(if (selectedSmartList == SmartList.PRIORITY) TaskPriority.HIGH else TaskPriority.MEDIUM)
                },
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (selectedSmartList == SmartList.PRIORITY) "Add High Priority Task" else "New Task")
            }
        }
    }
}
