package com.example

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.core.content.IntentCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FabPosition
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.AssistantViewModel
import com.example.ai.QuickVoiceState
import com.example.ai.VoiceRecorderHelper
import kotlinx.coroutines.delay
import com.example.alarm.CustomMinutesSnoozeDialog
import com.example.alarm.VigilNotificationHelper
import com.example.data.local.TaskPriority
import com.example.data.local.ThemeMode
import com.example.ui.AppTab
import com.example.ui.SnackbarMessage
import com.example.ui.VigilViewModel
import com.example.ui.components.NaggingTaskEditorContent
import com.example.ui.components.QuickVoiceOverlayBar
import com.example.ui.components.TaskEditorContent
import com.example.ui.components.UpdateAvailableDialog
import com.example.ui.components.VigilAssistantSheet
import com.example.ui.screens.FocusScreen
import com.example.ui.screens.ListsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TasksScreen
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.VigilTheme
import com.example.ui.theme.VigilThemeTokens
import com.example.util.GitHubReleaseInfo
import com.example.util.GitHubUpdateChecker
import com.example.util.UpdateCheckResult
import com.example.util.UpdateNotifier
import com.example.widget.TodayListWidgetProvider

class MainActivity : ComponentActivity() {

    private val viewModel: VigilViewModel by viewModels()
    private val assistantViewModel: AssistantViewModel by viewModels()
    private val pendingUpdateRelease = mutableStateOf<GitHubReleaseInfo?>(null)
    private val pendingUpdateAutoStart = mutableStateOf(false)
    private val pendingOpenAssistant = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleDeepLinkIntent(intent)

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            LaunchedEffect(settings.themeMode, settings.dynamicColor, settings.appPalette) {
                com.example.widget.WidgetConfigStore.saveAppThemeSnapshot(
                    this@MainActivity,
                    settings.themeMode.name,
                    settings.dynamicColor,
                    settings.appPalette.name,
                )
                com.example.widget.WidgetUpdater.updateAllWidgets(this@MainActivity)
            }
            LaunchedEffect(settings.autoCheckUpdatesEnabled) {
                if (settings.autoCheckUpdatesEnabled) {
                    UpdateNotifier.schedulePeriodicCheck(this@MainActivity)
                } else {
                    UpdateNotifier.cancelPeriodicCheck(this@MainActivity)
                }
            }
            LaunchedEffect(Unit) {
                val current = (application as VigilApplication).settingsRepository.getSettings()
                if (pendingUpdateRelease.value == null && UpdateNotifier.shouldRunAutoCheck(current)) {
                    val now = System.currentTimeMillis()
                    (application as VigilApplication).settingsRepository.update {
                        it.copy(updateLastCheckMillis = now)
                    }
                    val result = GitHubUpdateChecker.fetchLatestRelease(current.updateChannel)
                    if (result is UpdateCheckResult.Success &&
                        UpdateNotifier.shouldPromptRelease(result.release, current, now)
                    ) {
                        pendingUpdateAutoStart.value = false
                        pendingUpdateRelease.value = result.release
                    }
                }
            }
            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            VigilTheme(
                darkTheme = darkTheme,
                dynamicColor = settings.dynamicColor,
                appPalette = settings.appPalette,
            ) {
                VigilRootApp(
                    viewModel = viewModel,
                    assistantViewModel = assistantViewModel,
                    openAssistantTrigger = pendingOpenAssistant.value,
                    onAssistantTriggerConsumed = { pendingOpenAssistant.value = false },
                )

                pendingUpdateRelease.value?.let { release ->
                    UpdateAvailableDialog(
                        release = release,
                        autoStartDownload = pendingUpdateAutoStart.value,
                        onRemindLater = {
                            UpdateNotifier.cancelNotification(this@MainActivity)
                            val remindAt = System.currentTimeMillis() + UpdateNotifier.REMIND_LATER_MILLIS
                            viewModel.updateSettings {
                                it.copy(
                                    updateRemindAfterMillis = remindAt,
                                    updateLastNotifiedVersionKey = "",
                                )
                            }
                            pendingUpdateRelease.value = null
                            pendingUpdateAutoStart.value = false
                        },
                        onNeverShowAgain = {
                            UpdateNotifier.cancelNotification(this@MainActivity)
                            viewModel.updateSettings {
                                it.copy(
                                    updateIgnoredVersionKey = release.uniqueKey,
                                    updateRemindAfterMillis = 0L,
                                )
                            }
                            pendingUpdateRelease.value = null
                            pendingUpdateAutoStart.value = false
                        },
                        onDismiss = {
                            pendingUpdateRelease.value = null
                            pendingUpdateAutoStart.value = false
                        },
                    )
                }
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
        if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("image/") == true) {
            val sharedUri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            if (sharedUri != null) {
                viewModel.selectTab(AppTab.TASKS)
                assistantViewModel.attachSharedImageFromUri(sharedUri)
                pendingOpenAssistant.value = true
                // Clear ACTION_SEND so rotation doesn't re-import the same share
                intent.action = Intent.ACTION_MAIN
                intent.removeExtra(Intent.EXTRA_STREAM)
                intent.clipData = null
                return
            }
        }
        val updateRelease = UpdateNotifier.releaseFromIntent(intent)
        if (updateRelease != null) {
            pendingUpdateAutoStart.value = intent.getBooleanExtra(UpdateNotifier.EXTRA_AUTO_START_UPDATE, false)
            pendingUpdateRelease.value = updateRelease
            intent.removeExtra(UpdateNotifier.EXTRA_OPEN_UPDATE_DIALOG)
            intent.removeExtra(UpdateNotifier.EXTRA_AUTO_START_UPDATE)
            return
        }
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
            viewModel.highlightTaskFromNotification(taskId)
            intent.removeExtra(VigilNotificationHelper.EXTRA_TASK_ID)
            intent.removeExtra("extra_task_id")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VigilRootApp(
    viewModel: VigilViewModel,
    assistantViewModel: AssistantViewModel,
    openAssistantTrigger: Boolean = false,
    onAssistantTriggerConsumed: () -> Unit = {},
) {
    val lists by viewModel.lists.collectAsStateWithLifecycle()
    val allTasks by viewModel.allTasks.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val focusSession by viewModel.focusSession.collectAsStateWithLifecycle()
    val focusStats by viewModel.focusStats.collectAsStateWithLifecycle()
    val focusPresets by viewModel.focusPresets.collectAsStateWithLifecycle()
    val focusHistory by viewModel.focusHistory.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val selectedSmartList by viewModel.selectedSmartList.collectAsStateWithLifecycle()
    val selectedCustomListId by viewModel.selectedCustomListId.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val sortOption by viewModel.sortOption.collectAsStateWithLifecycle()
    val editingTaskId by viewModel.editingTaskId.collectAsStateWithLifecycle()
    val newTaskDefaultPriority by viewModel.newTaskDefaultPriority.collectAsStateWithLifecycle()
    val newTaskIsNagging by viewModel.newTaskIsNagging.collectAsStateWithLifecycle()
    val newTaskIsReminder by viewModel.newTaskIsReminder.collectAsStateWithLifecycle()
    val highlightedTaskId by viewModel.highlightedTaskId.collectAsStateWithLifecycle()
    val rescheduleTarget by viewModel.rescheduleTarget.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var showAssistantSheet by remember { mutableStateOf(false) }
    var pendingOemGuideToken by remember { mutableIntStateOf(0) }

    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val quickRecorder = remember(context) { VoiceRecorderHelper(context) }
    val quickVoiceState by assistantViewModel.quickVoiceState.collectAsStateWithLifecycle()
    val pendingConfirmations by assistantViewModel.pendingConfirmations.collectAsStateWithLifecycle()
    val hasApiKey by assistantViewModel.hasApiKey.collectAsStateWithLifecycle()
    val aiButtonDismissed by assistantViewModel.aiButtonDismissed.collectAsStateWithLifecycle()
    var isQuickRecording by remember { mutableStateOf(false) }
    var quickRecordingSeconds by remember { mutableIntStateOf(0) }
    val quickWaveLevels = remember { mutableStateListOf<Float>().apply { repeat(12) { add(0.15f) } } }

    val startQuickVoiceCapture = {
        assistantViewModel.dismissQuickVoice()
        val file = quickRecorder.startRecording()
        if (file != null) {
            quickRecordingSeconds = 0
            quickWaveLevels.indices.forEach { quickWaveLevels[it] = 0.15f }
            isQuickRecording = true
        } else {
            assistantViewModel.showQuickVoiceError("Couldn't start microphone recording.")
        }
    }

    val quickMicPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            startQuickVoiceCapture()
        } else {
            assistantViewModel.showQuickVoiceError(context.getString(R.string.assistant_mic_permission_denied))
        }
    }

    val triggerQuickVoice = {
        if (!hasApiKey) {
            // First-time openers without a key see the why/how tutorial & dismiss option directly
            showAssistantSheet = true
        } else if (isQuickRecording) {
            isQuickRecording = false
            val file = quickRecorder.stopAndGetFile()
            if (file != null) {
                assistantViewModel.runQuickVoiceCommand(file)
            } else {
                assistantViewModel.showQuickVoiceError("Recording was too short. Tap again and speak briefly.")
            }
        } else {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                startQuickVoiceCapture()
            } else {
                quickMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    val openFullAssistantChat = {
        if (isQuickRecording) {
            isQuickRecording = false
            quickRecorder.stopAndDelete()
        }
        assistantViewModel.dismissQuickVoice()
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        showAssistantSheet = true
    }

    DisposableEffect(quickRecorder) {
        onDispose { quickRecorder.stopAndDelete() }
    }

    LaunchedEffect(isQuickRecording) {
        if (!isQuickRecording) return@LaunchedEffect
        var elapsedMs = 0L
        while (isQuickRecording) {
            val amp = quickRecorder.readNormalizedAmplitude()
            quickWaveLevels.removeAt(0)
            quickWaveLevels.add((0.14f + amp * 0.86f).coerceIn(0.14f, 1f))
            delay(100L)
            elapsedMs += 100L
            quickRecordingSeconds = (elapsedMs / 1000L).toInt()
            if (elapsedMs >= 60_000L) {
                isQuickRecording = false
                quickRecorder.stopAndGetFile()?.let { assistantViewModel.runQuickVoiceCommand(it) }
                break
            }
        }
    }

    LaunchedEffect(quickVoiceState) {
        val state = quickVoiceState
        if (state is QuickVoiceState.Done && state.pendingConfirmationId == null) {
            delay(6_000L)
            if (assistantViewModel.quickVoiceState.value === state) {
                assistantViewModel.dismissQuickVoice()
            }
        }
    }

    LaunchedEffect(openAssistantTrigger) {
        if (openAssistantTrigger) {
            showAssistantSheet = true
            onAssistantTriggerConsumed()
        }
    }

    val quickPendingConfirm = remember(quickVoiceState, pendingConfirmations) {
        val id = (quickVoiceState as? QuickVoiceState.Done)?.pendingConfirmationId
        if (id != null) pendingConfirmations.firstOrNull { it.id == id } else null
    }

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
    BackHandler(enabled = showAssistantSheet || selectedTab != AppTab.TASKS || editingTaskId != null || selectedCustomListId != null) {
        when {
            showAssistantSheet -> showAssistantSheet = false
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
                    highlightedTaskId = highlightedTaskId,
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
                    onOpenOemLockScreenGuide = {
                        pendingOemGuideToken++
                        viewModel.selectTab(AppTab.SETTINGS)
                    },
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
                    focusPresets = focusPresets,
                    focusHistory = focusHistory,
                    onStartFocus = { config ->
                        requestNotifPerm()
                        viewModel.startFocusSession(config)
                    },
                    onSaveBlockedPackages = viewModel::saveBlockedPackages,
                    onResumeActiveSession = viewModel::resumeFocusSession,
                    onSavePreset = viewModel::saveFocusPreset,
                    onDeletePreset = viewModel::deleteFocusPreset,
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
                    openOemGuideToken = pendingOemGuideToken,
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
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(top = 8.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                shadowElevation = 6.dp,
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.width(56.dp),
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .clickable(
                                                role = Role.Button,
                                                onClickLabel = "Add task",
                                                onClick = { viewModel.openNewTaskEditor() },
                                            )
                                            .testTag("fab_add_task_rail"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = "Add task",
                                            tint = MaterialTheme.colorScheme.onSecondary,
                                        )
                                    }
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.28f),
                                        thickness = 1.dp,
                                    )
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .background(MaterialTheme.colorScheme.tertiary)
                                            .clickable(
                                                role = Role.Button,
                                                onClickLabel = "New reminder",
                                                onClick = { viewModel.openNewReminderEditor() },
                                            )
                                            .testTag("fab_add_reminder_rail"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Notifications,
                                            contentDescription = "New reminder",
                                            tint = MaterialTheme.colorScheme.onTertiary,
                                            modifier = Modifier.size(21.dp),
                                        )
                                    }
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.28f),
                                        thickness = 1.dp,
                                    )
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .background(VigilThemeTokens.colors.critical)
                                            .clickable(
                                                role = Role.Button,
                                                onClickLabel = "New nagging task",
                                                onClick = { viewModel.openNewNaggingTaskEditor() },
                                            )
                                            .testTag("fab_add_nagging_rail"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.NotificationsActive,
                                            contentDescription = "New nagging task",
                                            tint = Color.White,
                                            modifier = Modifier.size(21.dp),
                                        )
                                    }
                                }
                            }
                            if (!aiButtonDismissed) {
                                VigilAiFab(
                                    isRecording = isQuickRecording,
                                    onTap = triggerQuickVoice,
                                    onLongPress = openFullAssistantChat,
                                    modifier = Modifier.testTag("fab_assistant_rail"),
                                )
                            }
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
                    QuickVoiceOverlayBar(
                        isRecording = isQuickRecording,
                        recordingSeconds = quickRecordingSeconds,
                        waveLevels = quickWaveLevels,
                        quickState = quickVoiceState,
                        pendingConfirmation = quickPendingConfirm,
                        onCancelRecording = {
                            isQuickRecording = false
                            quickRecorder.stopAndDelete()
                        },
                        onFinishRecording = {
                            isQuickRecording = false
                            val file = quickRecorder.stopAndGetFile()
                            if (file != null) assistantViewModel.runQuickVoiceCommand(file)
                            else assistantViewModel.showQuickVoiceError("Recording was too short.")
                        },
                        onDismiss = assistantViewModel::dismissQuickVoice,
                        onOpenChat = { showAssistantSheet = true },
                        onConfirmPending = { id ->
                            assistantViewModel.confirmPendingAction(id)
                            assistantViewModel.dismissQuickVoice()
                        },
                        onSkipPending = { id ->
                            assistantViewModel.dismissPendingAction(id)
                            assistantViewModel.dismissQuickVoice()
                        },
                        onAnswerClarification = { msgId, option ->
                            assistantViewModel.answerClarification(msgId, option)
                            showAssistantSheet = true
                        },
                        onSkipClarification = { msgId ->
                            assistantViewModel.skipClarification(msgId)
                            showAssistantSheet = true
                        },
                        onRetry = assistantViewModel::retryQuickVoice,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                    )
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                    )
                }

                if (isExpanded && (selectedTab == AppTab.TASKS || editingTaskId != null)) {
                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .width(420.dp)
                            .fillMaxHeight(),
                    ) {
                        if (editingTaskId != null) {
                            val editingIsNagging = if (editingExisting != null) editingExisting.task.isNagging else newTaskIsNagging
                            if (editingIsNagging) {
                                NaggingTaskEditorContent(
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
                                val editingIsReminder = if (editingExisting != null) editingExisting.task.isReminder else newTaskIsReminder
                                TaskEditorContent(
                                    existing = editingExisting,
                                    lists = lists,
                                    settings = settings,
                                    defaultPriority = newTaskDefaultPriority,
                                    forceReminder = editingIsReminder,
                                    onSave = { task, subs -> viewModel.saveTask(task, subs, closeAfter = false) },
                                    onDelete = viewModel::deleteTask,
                                    onTestAlarm = { id -> viewModel.triggerTestAlarm(id) },
                                    onClose = viewModel::closeTaskEditor,
                                    onSwitchToNagging = viewModel::switchNewTaskEditorToNagging,
                                )
                            }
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
                floatingActionButtonPosition = FabPosition.Center,
                floatingActionButton = {
                    if (selectedTab == AppTab.TASKS) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp),
                        ) {
                            if (!aiButtonDismissed) {
                                VigilAiFab(
                                    isRecording = isQuickRecording,
                                    onTap = triggerQuickVoice,
                                    onLongPress = openFullAssistantChat,
                                    modifier = Modifier.testTag("fab_assistant"),
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.secondary,
                                shadowElevation = 6.dp,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .clickable(
                                                role = Role.Button,
                                                onClickLabel = "New task",
                                                onClick = { viewModel.openNewTaskEditor(TaskPriority.MEDIUM) },
                                            )
                                            .padding(horizontal = 6.dp)
                                            .testTag("fab_add_task"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSecondary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Text(
                                            text = "Task",
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            ),
                                            color = MaterialTheme.colorScheme.onSecondary,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .width(1.dp)
                                            .fillMaxHeight()
                                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.28f)),
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                                        modifier = Modifier
                                            .weight(1.18f)
                                            .fillMaxHeight()
                                            .background(MaterialTheme.colorScheme.tertiary)
                                            .clickable(
                                                role = Role.Button,
                                                onClickLabel = "New reminder",
                                                onClick = { viewModel.openNewReminderEditor() },
                                            )
                                            .padding(horizontal = 6.dp)
                                            .semantics { contentDescription = "New reminder" }
                                            .testTag("fab_add_reminder"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Notifications,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onTertiary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = "Reminder",
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            ),
                                            color = MaterialTheme.colorScheme.onTertiary,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .width(1.dp)
                                            .fillMaxHeight()
                                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.28f)),
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                                        modifier = Modifier
                                            .weight(0.92f)
                                            .fillMaxHeight()
                                            .background(VigilThemeTokens.colors.critical)
                                            .clickable(
                                                role = Role.Button,
                                                onClickLabel = "New nagging task",
                                                onClick = { viewModel.openNewNaggingTaskEditor(TaskPriority.MEDIUM) },
                                            )
                                            .padding(horizontal = 6.dp)
                                            .semantics { contentDescription = "New nagging task" }
                                            .testTag("fab_add_nagging_task"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.NotificationsActive,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = "Nag",
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            ),
                                            color = Color.White,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
            ) { innerPadding ->
                Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                    mainContent(Modifier.fillMaxSize())
                    QuickVoiceOverlayBar(
                        isRecording = isQuickRecording,
                        recordingSeconds = quickRecordingSeconds,
                        waveLevels = quickWaveLevels,
                        quickState = quickVoiceState,
                        pendingConfirmation = quickPendingConfirm,
                        onCancelRecording = {
                            isQuickRecording = false
                            quickRecorder.stopAndDelete()
                        },
                        onFinishRecording = {
                            isQuickRecording = false
                            val file = quickRecorder.stopAndGetFile()
                            if (file != null) assistantViewModel.runQuickVoiceCommand(file)
                            else assistantViewModel.showQuickVoiceError("Recording was too short.")
                        },
                        onDismiss = assistantViewModel::dismissQuickVoice,
                        onOpenChat = { showAssistantSheet = true },
                        onConfirmPending = { id ->
                            assistantViewModel.confirmPendingAction(id)
                            assistantViewModel.dismissQuickVoice()
                        },
                        onSkipPending = { id ->
                            assistantViewModel.dismissPendingAction(id)
                            assistantViewModel.dismissQuickVoice()
                        },
                        onAnswerClarification = { msgId, option ->
                            assistantViewModel.answerClarification(msgId, option)
                            showAssistantSheet = true
                        },
                        onSkipClarification = { msgId ->
                            assistantViewModel.skipClarification(msgId)
                            showAssistantSheet = true
                        },
                        onRetry = assistantViewModel::retryQuickVoice,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(start = 16.dp, end = 16.dp, bottom = 88.dp),
                    )
                }
            }
        }

        // Modal Bottom Sheet editor for Phone & Medium screens (Expanded uses side pane)
        if (!isExpanded && editingTaskId != null) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            val editingIsNagging = if (editingExisting != null) editingExisting.task.isNagging else newTaskIsNagging
            ModalBottomSheet(
                onDismissRequest = viewModel::closeTaskEditor,
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surface,
            ) {
                if (editingIsNagging) {
                    NaggingTaskEditorContent(
                        existing = editingExisting,
                        lists = lists,
                        settings = settings,
                        defaultPriority = newTaskDefaultPriority,
                        onSave = { task, subs -> viewModel.saveTask(task, subs, closeAfter = true) },
                        onDelete = viewModel::deleteTask,
                        onTestAlarm = { id -> viewModel.triggerTestAlarm(id) },
                        onClose = viewModel::closeTaskEditor,
                    )
                } else {
                    val editingIsReminder = if (editingExisting != null) editingExisting.task.isReminder else newTaskIsReminder
                    TaskEditorContent(
                        existing = editingExisting,
                        lists = lists,
                        settings = settings,
                        defaultPriority = newTaskDefaultPriority,
                        forceReminder = editingIsReminder,
                        onSave = { task, subs -> viewModel.saveTask(task, subs, closeAfter = true) },
                        onDelete = viewModel::deleteTask,
                        onTestAlarm = { id -> viewModel.triggerTestAlarm(id) },
                        onClose = viewModel::closeTaskEditor,
                        onSwitchToNagging = viewModel::switchNewTaskEditorToNagging,
                    )
                }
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

    if (showAssistantSheet) {
        VigilAssistantSheet(
            viewModel = assistantViewModel,
            onDismiss = { showAssistantSheet = false },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VigilAiFab(
    isRecording: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = if (isRecording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primaryContainer
    val fg = if (isRecording) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimaryContainer
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = bg,
        shadowElevation = 4.dp,
        tonalElevation = 3.dp,
        modifier = modifier
            .size(48.dp)
            .clip(RoundedCornerShape(16.dp))
            .semantics {
                contentDescription = if (isRecording) {
                    "Stop recording and send voice command"
                } else {
                    "Tap to speak to Vigil AI, hold to open chat"
                }
            }
            .combinedClickable(
                role = Role.Button,
                onClickLabel = if (isRecording) "Send voice command" else "Speak to Vigil AI",
                onLongClickLabel = "Open Vigil AI chat",
                onClick = onTap,
                onLongClick = onLongPress,
            ),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = if (isRecording) Icons.Rounded.Mic else Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(21.dp),
            )
            if (!isRecording) {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = null,
                    tint = fg.copy(alpha = 0.85f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(11.dp),
                )
            }
        }
    }
}

private fun tabIcon(tab: AppTab, selected: Boolean) = when (tab) {
    AppTab.TASKS -> if (selected) Icons.Rounded.Checklist else Icons.Outlined.Checklist
    AppTab.LISTS -> if (selected) Icons.Rounded.Folder else Icons.Outlined.Folder
    AppTab.FOCUS -> if (selected) Icons.Rounded.Timer else Icons.Outlined.Timer
    AppTab.SETTINGS -> if (selected) Icons.Rounded.Settings else Icons.Outlined.Settings
}
