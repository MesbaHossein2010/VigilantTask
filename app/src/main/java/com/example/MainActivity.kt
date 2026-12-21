package com.example

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.alarm.CustomMinutesSnoozeDialog
import com.example.alarm.VigilNotificationHelper
import com.example.data.local.ThemeMode
import com.example.ui.AppTab
import com.example.ui.SnackbarMessage
import com.example.ui.VigilViewModel
import com.example.ui.components.TaskEditorContent
import com.example.ui.screens.AlarmsScreen
import com.example.ui.screens.FocusScreen
import com.example.ui.screens.ListsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TasksScreen
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.VigilTheme
import com.example.widget.TodayListWidgetProvider

class MainActivity : ComponentActivity() {

    private val viewModel: VigilViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleDeepLinkIntent(intent)

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            LaunchedEffect(settings.themeMode, settings.dynamicColor) {
                com.example.widget.WidgetConfigStore.saveAppThemeSnapshot(
                    this@MainActivity,
                    settings.themeMode.name,
                    settings.dynamicColor,
                )
                com.example.widget.WidgetUpdater.updateAllWidgets(this@MainActivity)
            }
            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            VigilTheme(
                darkTheme = darkTheme,
                dynamicColor = settings.dynamicColor,
            ) {
                VigilRootApp(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLinkIntent(intent)
    }

    private fun handleDeepLinkIntent(intent: Intent?) {
        if (intent == null) return
        val openQuickAdd = intent.getBooleanExtra(TodayListWidgetProvider.EXTRA_OPEN_QUICK_ADD, false)
        if (openQuickAdd) {
            viewModel.selectTab(AppTab.TASKS)
            viewModel.openNewTaskEditor()
            intent.removeExtra(TodayListWidgetProvider.EXTRA_OPEN_QUICK_ADD)
            return
        }
        val taskId = intent.getLongExtra(VigilNotificationHelper.EXTRA_TASK_ID, -1L)
            .takeIf { it > 0L }
            ?: intent.getLongExtra("extra_task_id", -1L).takeIf { it > 0L }
        if (taskId != null) {
            viewModel.selectTab(AppTab.TASKS)
            viewModel.openTaskEditor(taskId)
            intent.removeExtra(VigilNotificationHelper.EXTRA_TASK_ID)
            intent.removeExtra("extra_task_id")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VigilRootApp(viewModel: VigilViewModel) {
    val lists by viewModel.lists.collectAsStateWithLifecycle()
    val allTasks by viewModel.allTasks.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val focusSession by viewModel.focusSession.collectAsStateWithLifecycle()
    val focusStats by viewModel.focusStats.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val selectedSmartList by viewModel.selectedSmartList.collectAsStateWithLifecycle()
    val selectedCustomListId by viewModel.selectedCustomListId.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val sortOption by viewModel.sortOption.collectAsStateWithLifecycle()
    val editingTaskId by viewModel.editingTaskId.collectAsStateWithLifecycle()
    val newTaskDefaultPriority by viewModel.newTaskDefaultPriority.collectAsStateWithLifecycle()
    val rescheduleTarget by viewModel.rescheduleTarget.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* UI reads live permission state */ }

    val requestNotifPerm = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { msg ->
            when (msg) {
                is SnackbarMessage.Info -> {
                    snackbarHostState.showSnackbar(msg.text, duration = SnackbarDuration.Short)
                }
                is SnackbarMessage.TaskCompleted -> {
                    val result = snackbarHostState.showSnackbar(
                        message = if (msg.spawnedNextId != null) "Completed · Next repeat scheduled" else "Completed \"${msg.title}\"",
                        actionLabel = "Undo",
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        viewModel.undoComplete(msg.taskId, msg.spawnedNextId)
                    }
                }
            }
        }
    }

    // Back navigation across sub-tabs and open editors
    BackHandler(enabled = selectedTab != AppTab.TASKS || editingTaskId != null || selectedCustomListId != null) {
        when {
            editingTaskId != null -> viewModel.closeTaskEditor()
            selectedCustomListId != null -> viewModel.clearCustomListFilter()
            selectedTab != AppTab.TASKS -> viewModel.selectTab(AppTab.TASKS)
        }
    }

    val editingExisting = remember(editingTaskId, allTasks) {
        editingTaskId?.takeIf { it > 0L }?.let { id -> allTasks.firstOrNull { it.task.id == id } }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val isExpanded = maxWidth >= 840.dp
        val isMedium = maxWidth >= 600.dp

        val mainContent: @Composable (Modifier) -> Unit = { mod ->
            when (selectedTab) {
                AppTab.TASKS -> TasksScreen(
                    allTasks = allTasks,
                    lists = lists,
                    selectedSmartList = selectedSmartList,
                    selectedCustomListId = selectedCustomListId,
                    selectedTaskId = editingTaskId?.takeIf { it > 0L },
                    searchQuery = searchQuery,
                    sortOption = sortOption,
                    onSelectSmartList = viewModel::selectSmartList,
                    onClearCustomList = viewModel::clearCustomListFilter,
                    onSearchChange = viewModel::updateSearch,
                    onSortChange = viewModel::updateSort,
                    onTaskClick = viewModel::openTaskEditor,
                    onToggleComplete = viewModel::toggleTaskCompleted,
                    onToggleStar = viewModel::toggleStar,
                    onQuickReschedule = viewModel::openRescheduleDialog,
                    onAddTask = viewModel::openNewTaskEditor,
                    onClearCompleted = viewModel::clearCompleted,
                    onOpenAlarmSettings = { viewModel.selectTab(AppTab.SETTINGS) },
                    onRequestNotificationPermission = requestNotifPerm,
                    modifier = mod,
                )
                AppTab.LISTS -> ListsScreen(
                    lists = lists,
                    allTasks = allTasks,
                    onOpenList = viewModel::openCustomList,
                    onSaveList = viewModel::saveList,
                    onDeleteList = viewModel::deleteList,
                    modifier = mod,
                )
                AppTab.FOCUS -> FocusScreen(
                    focusSession = focusSession,
                    focusStats = focusStats,
                    onStartFocus = { config ->
                        requestNotifPerm()
                        viewModel.startFocusSession(config)
                    },
                    onSaveBlockedPackages = viewModel::saveBlockedPackages,
                    onResumeActiveSession = viewModel::resumeFocusSession,
                    modifier = mod,
                )
                AppTab.ALARMS -> AlarmsScreen(
                    allTasks = allTasks,
                    lists = lists,
                    onTaskClick = viewModel::openTaskEditor,
                    onQuickReschedule = viewModel::openRescheduleDialog,
                    onAddAlarmTask = { viewModel.openNewTaskEditor(com.example.data.local.TaskPriority.HIGH) },
                    onTestFullScreenAlarm = { viewModel.triggerTestAlarm() },
                    onTestPersistentNotif = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            requestNotifPerm()
                        }
                        viewModel.triggerTestPersistentNotification()
                    },
                    modifier = mod,
                )
                AppTab.SETTINGS -> SettingsScreen(
                    settings = settings,
                    existingTasks = allTasks,
                    onUpdateSettings = viewModel::updateSettings,
                    onTestAlarm = { viewModel.triggerTestAlarm() },
                    onTestPersistent = {
                        requestNotifPerm()
                        viewModel.triggerTestPersistentNotification()
                    },
                    onExportJson = viewModel::exportBackup,
                    onImportJson = viewModel::importBackup,
                    onImportGoogleTasks = viewModel::importGoogleTasks,
                    onRequestNotificationPermission = requestNotifPerm,
                    modifier = mod,
                )
            }
        }

        if (isMedium) {
            // Tablet / Foldable Adaptive Layout: NavigationRail + Canonical Two-Pane List-Detail
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            ) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    header = {
                        FloatingActionButton(
                            onClick = { viewModel.openNewTaskEditor() },
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary,
                            modifier = Modifier
                                .padding(top = 8.dp)
                                .testTag("fab_add_task_rail"),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Add task")
                        }
                    },
                ) {
                    Spacer(modifier = Modifier.height(12.dp))
                    AppTab.entries.forEach { tab ->
                        val selected = selectedTab == tab
                        NavigationRailItem(
                            selected = selected,
                            onClick = { viewModel.selectTab(tab) },
                            icon = { Icon(tabIcon(tab, selected), contentDescription = tab.label) },
                            label = { Text(tab.label) },
                            modifier = Modifier.testTag("nav_rail_${tab.name.lowercase()}"),
                        )
                    }
                }

                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    mainContent(Modifier.fillMaxSize())
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                    )
                }

                if (isExpanded && (selectedTab == AppTab.TASKS || selectedTab == AppTab.ALARMS || editingTaskId != null)) {
                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .width(420.dp)
                            .fillMaxHeight(),
                    ) {
                        if (editingTaskId != null) {
                            TaskEditorContent(
                                existing = editingExisting,
                                lists = lists,
                                settings = settings,
                                defaultPriority = newTaskDefaultPriority,
                                onSave = { task, subs -> viewModel.saveTask(task, subs, closeAfter = false) },
                                onDelete = viewModel::deleteTask,
                                onTestAlarm = { id -> viewModel.triggerTestAlarm(id) },
                                onClose = viewModel::closeTaskEditor,
                            )
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(32.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Alarm,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                                    modifier = Modifier.size(64.dp),
                                )
                                Spacer(modifier = Modifier.height(14.dp))
                                Text(
                                    text = "Task & Alarm Inspector",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Select any task to customize its pre-reminders, sound, recurrence, or full-screen alarm rules.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "TABLET TWO-PANE WORKSPACE",
                                    style = MonoTimeStyle,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // Compact Phone Layout: Bottom NavigationBar + Extended FAB + Modal Bottom Sheet Editor
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        windowInsets = WindowInsets.navigationBars,
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = selectedTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = { Icon(tabIcon(tab, selected), contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("nav_bar_${tab.name.lowercase()}"),
                            )
                        }
                    }
                },
                floatingActionButton = {
                    if (selectedTab == AppTab.TASKS || selectedTab == AppTab.ALARMS) {
                        ExtendedFloatingActionButton(
                            onClick = {
                                val defPrio = if (selectedTab == AppTab.ALARMS) {
                                    com.example.data.local.TaskPriority.HIGH
                                } else {
                                    com.example.data.local.TaskPriority.MEDIUM
                                }
                                viewModel.openNewTaskEditor(defPrio)
                            },
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary,
                            icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                            text = { Text(if (selectedTab == AppTab.ALARMS) "New Alarm" else "New Task") },
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.testTag("fab_add_task"),
                        )
                    }
                },
            ) { innerPadding ->
                mainContent(Modifier.fillMaxSize().padding(innerPadding))
            }
        }

        // Modal Bottom Sheet editor for Phone & Medium screens (Expanded uses side pane)
        if (!isExpanded && editingTaskId != null) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = viewModel::closeTaskEditor,
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surface,
            ) {
                TaskEditorContent(
                    existing = editingExisting,
                    lists = lists,
                    settings = settings,
                    defaultPriority = newTaskDefaultPriority,
                    onSave = { task, subs -> viewModel.saveTask(task, subs, closeAfter = true) },
                    onDelete = viewModel::deleteTask,
                    onTestAlarm = { id -> viewModel.triggerTestAlarm(id) },
                    onClose = viewModel::closeTaskEditor,
                )
            }
        }
    }

    // Quick "How many minutes from now?" Reschedule / Snooze dialog
    rescheduleTarget?.let { task ->
        CustomMinutesSnoozeDialog(
            initialMinutes = settings.defaultSnoozeMinutes,
            title = task.title,
            onConfirm = { minutes -> viewModel.snoozeTask(task.id, minutes) },
            onDismiss = viewModel::closeRescheduleDialog,
        )
    }
}

private fun tabIcon(tab: AppTab, selected: Boolean) = when (tab) {
    AppTab.TASKS -> if (selected) Icons.Rounded.Checklist else Icons.Outlined.Checklist
    AppTab.LISTS -> if (selected) Icons.Rounded.Folder else Icons.Outlined.Folder
    AppTab.FOCUS -> if (selected) Icons.Rounded.Timer else Icons.Outlined.Timer
    AppTab.ALARMS -> if (selected) Icons.Rounded.Alarm else Icons.Outlined.Alarm
    AppTab.SETTINGS -> if (selected) Icons.Rounded.Settings else Icons.Outlined.Settings
}
