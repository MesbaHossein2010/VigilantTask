package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.VigilApplication
import com.example.alarm.AlarmRingingService
import com.example.alarm.VigilNotificationHelper
import com.example.data.local.AlarmSettings
import com.example.data.local.DeliveryMode
import com.example.data.local.FocusPresetEntity
import com.example.data.local.FocusSessionRecordEntity
import com.example.data.local.FocusSessionState
import com.example.data.local.FocusStats
import com.example.data.local.SmartList
import com.example.data.local.SortOption
import com.example.data.local.SubtaskEntity
import com.example.data.local.TaskEntity
import com.example.data.local.TaskListEntity
import com.example.data.local.TaskPriority
import com.example.data.local.TaskWithDetails
import com.example.data.local.UnlockChallengeType
import com.example.focus.FocusLockActivity
import com.example.focus.FocusNotificationHelper
import com.example.util.TimeFormatters
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class AppTab(val label: String) {
    TASKS("Tasks"),
    LISTS("Lists"),
    FOCUS("Focus"),
    SETTINGS("Settings"),
}

sealed interface SnackbarMessage {
    data class Info(val text: String) : SnackbarMessage
    data class TaskCompleted(val taskId: Long, val title: String, val spawnedNextId: Long?) : SnackbarMessage
}

class VigilViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as VigilApplication
    private val repository = app.repository
    private val settingsRepo = app.settingsRepository
    private val focusRepo = app.focusRepository

    val lists: StateFlow<List<TaskListEntity>> = repository.allLists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allTasks: StateFlow<List<TaskWithDetails>> = repository.allTasksWithDetails
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<AlarmSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AlarmSettings())

    val focusSession: StateFlow<FocusSessionState> = focusRepo.sessionFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), FocusSessionState())

    val focusStats: StateFlow<FocusStats> = focusRepo.statsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), FocusStats())

    val focusPresets: StateFlow<List<FocusPresetEntity>> = app.dao.observeFocusPresets()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val focusHistory: StateFlow<List<FocusSessionRecordEntity>> = app.dao.observeAllFocusSessionRecords()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedTab = MutableStateFlow(AppTab.TASKS)
    val selectedTab: StateFlow<AppTab> = _selectedTab.asStateFlow()

    private val _selectedSmartList = MutableStateFlow(SmartList.ALL)
    val selectedSmartList: StateFlow<SmartList> = _selectedSmartList.asStateFlow()

    private val _selectedCustomListId = MutableStateFlow<Long?>(null)
    val selectedCustomListId: StateFlow<Long?> = _selectedCustomListId.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _sortOption = MutableStateFlow(SortOption.DUE_DATE)
    val sortOption: StateFlow<SortOption> = _sortOption.asStateFlow()

    // null = closed; 0L = creating new task; > 0L = editing existing task
    private val _editingTaskId = MutableStateFlow<Long?>(null)
    val editingTaskId: StateFlow<Long?> = _editingTaskId.asStateFlow()

    private val _newTaskDefaultPriority = MutableStateFlow(TaskPriority.MEDIUM)
    val newTaskDefaultPriority: StateFlow<TaskPriority> = _newTaskDefaultPriority.asStateFlow()

    private val _newTaskIsNagging = MutableStateFlow(false)
    val newTaskIsNagging: StateFlow<Boolean> = _newTaskIsNagging.asStateFlow()

    private val _newTaskIsReminder = MutableStateFlow(false)
    val newTaskIsReminder: StateFlow<Boolean> = _newTaskIsReminder.asStateFlow()

    // Briefly highlights and scrolls to a task card when opened from a notification tap (no editor auto-open)
    private val _highlightedTaskId = MutableStateFlow<Long?>(null)
    val highlightedTaskId: StateFlow<Long?> = _highlightedTaskId.asStateFlow()

    private val _rescheduleTarget = MutableStateFlow<TaskEntity?>(null)
    val rescheduleTarget: StateFlow<TaskEntity?> = _rescheduleTarget.asStateFlow()

    private val _messages = MutableSharedFlow<SnackbarMessage>()
    val messages: SharedFlow<SnackbarMessage> = _messages.asSharedFlow()

    fun selectTab(tab: AppTab) {
        _selectedTab.value = tab
    }

    fun selectSmartList(smartList: SmartList) {
        _selectedSmartList.value = smartList
        _selectedCustomListId.value = null
    }

    fun openCustomList(listId: Long) {
        _selectedCustomListId.value = listId
        _selectedTab.value = AppTab.TASKS
    }

    fun clearCustomListFilter() {
        _selectedCustomListId.value = null
    }

    fun updateSearch(query: String) {
        _searchQuery.value = query
    }

    fun updateSort(option: SortOption) {
        _sortOption.value = option
    }

    fun openNewTaskEditor(defaultPriority: TaskPriority = TaskPriority.MEDIUM) {
        _newTaskDefaultPriority.value = defaultPriority
        _newTaskIsNagging.value = false
        _newTaskIsReminder.value = false
        _editingTaskId.value = 0L
    }

    fun openNewReminderEditor(defaultPriority: TaskPriority = TaskPriority.MEDIUM) {
        _newTaskDefaultPriority.value = defaultPriority
        _newTaskIsNagging.value = false
        _newTaskIsReminder.value = true
        _editingTaskId.value = 0L
    }

    fun openNewNaggingTaskEditor(defaultPriority: TaskPriority = TaskPriority.MEDIUM) {
        _newTaskDefaultPriority.value = defaultPriority
        _newTaskIsNagging.value = true
        _newTaskIsReminder.value = false
        _editingTaskId.value = 0L
    }

    fun switchNewTaskEditorToNagging() {
        _newTaskIsNagging.value = true
        _newTaskIsReminder.value = false
        _editingTaskId.value = 0L
    }

    fun switchNewTaskEditorToReminder() {
        _newTaskIsNagging.value = false
        _newTaskIsReminder.value = true
        _editingTaskId.value = 0L
    }

    fun highlightTaskFromNotification(taskId: Long) {
        _selectedTab.value = AppTab.TASKS
        _selectedSmartList.value = SmartList.ALL
        _selectedCustomListId.value = null
        _highlightedTaskId.value = taskId
        viewModelScope.launch {
            kotlinx.coroutines.delay(3500L)
            if (_highlightedTaskId.value == taskId) {
                _highlightedTaskId.value = null
            }
        }
    }

    fun openTaskEditor(taskId: Long) {
        _newTaskIsNagging.value = false
        _newTaskIsReminder.value = false
        _editingTaskId.value = taskId
    }

    fun closeTaskEditor() {
        _editingTaskId.value = null
        _newTaskIsNagging.value = false
        _newTaskIsReminder.value = false
    }

    fun openRescheduleDialog(task: TaskEntity) {
        _rescheduleTarget.value = task
    }

    fun closeRescheduleDialog() {
        _rescheduleTarget.value = null
    }

    fun saveTask(task: TaskEntity, subtasks: List<SubtaskEntity>, closeAfter: Boolean = true) {
        viewModelScope.launch {
            val savedId = repository.saveTask(task, subtasks)
            if (closeAfter) {
                _editingTaskId.value = null
            } else {
                _editingTaskId.value = savedId
            }
            val msg = when {
                task.isNagging ->
                    "Nagging task set · ${task.nagTotalCount} reminders"
                task.isReminder && task.dueTimeMillis != null ->
                    "Reminder set for ${TimeFormatters.formatDueSummary(task.dueTimeMillis, task.hasExactTime)}"
                task.effectiveTriggerMillis != null && task.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM ->
                    "Alarm set for ${TimeFormatters.formatDueSummary(task.dueTimeMillis, task.hasExactTime, task.snoozedUntilMillis)}"
                task.dueTimeMillis != null ->
                    "Scheduled for ${TimeFormatters.formatDueSummary(task.dueTimeMillis, task.hasExactTime)}"
                task.isReminder -> "Reminder saved"
                else -> "Task saved"
            }
            _messages.emit(SnackbarMessage.Info(msg))
        }
    }

    fun toggleTaskCompleted(task: TaskEntity) {
        viewModelScope.launch {
            if (task.isReminder && !task.isCompleted) {
                val rolledId = repository.acknowledgeReminder(task.id)
                _messages.emit(
                    SnackbarMessage.Info(
                        if (rolledId != null) "Moved to next repeat" else "Moved \"${task.title}\" to Past"
                    )
                )
                return@launch
            }
            val newState = !task.isCompleted
            val nextId = repository.completeTask(task.id, newState)
            if (newState) {
                val s = settings.value
                if (s.taskCompletionSoundEnabled) {
                    com.example.alarm.AlarmAudioPlayer.playCompletionChime(getApplication(), s.taskCompletionSoundKey)
                }
                _messages.emit(SnackbarMessage.TaskCompleted(task.id, task.title, nextId))
            }
        }
    }

    fun undoComplete(taskId: Long, spawnedNextId: Long?) {
        viewModelScope.launch {
            if (spawnedNextId != null) {
                repository.deleteTask(spawnedNextId)
            }
            repository.completeTask(taskId, completed = false)
        }
    }

    fun toggleStar(task: TaskEntity) {
        viewModelScope.launch {
            repository.toggleStar(task.id, !task.isStarred)
        }
    }

    fun toggleSubtask(subtaskId: Long, completed: Boolean) {
        viewModelScope.launch {
            repository.toggleSubtask(subtaskId, completed)
        }
    }

    fun snoozeTask(taskId: Long, minutesFromNow: Int) {
        viewModelScope.launch {
            val newTime = repository.snoozeTaskByMinutes(taskId, minutesFromNow)
            _rescheduleTarget.value = null
            if (newTime != null) {
                _messages.emit(
                    SnackbarMessage.Info("Snoozed until ${TimeFormatters.formatClockTime(newTime)}")
                )
            }
        }
    }

    fun deleteTask(taskId: Long) {
        viewModelScope.launch {
            repository.deleteTask(taskId)
            if (_editingTaskId.value == taskId) _editingTaskId.value = null
            _messages.emit(SnackbarMessage.Info("Task deleted"))
        }
    }

    fun clearCompleted() {
        viewModelScope.launch {
            repository.clearCompleted()
            _messages.emit(SnackbarMessage.Info("Past items cleared"))
        }
    }

    fun saveList(name: String, colorHex: Long, existing: TaskListEntity? = null) {
        if (name.isBlank()) return
        viewModelScope.launch {
            if (existing == null) {
                repository.saveList(
                    TaskListEntity(
                        name = name.trim(),
                        colorHex = colorHex,
                        sortOrder = lists.value.size,
                    )
                )
                _messages.emit(SnackbarMessage.Info("List \"${name.trim()}\" created"))
            } else {
                repository.updateList(existing.copy(name = name.trim(), colorHex = colorHex))
                _messages.emit(SnackbarMessage.Info("List updated"))
            }
        }
    }

    fun deleteList(list: TaskListEntity, moveTasksToListId: Long? = null) {
        viewModelScope.launch {
            val currentLists = lists.value
            if (currentLists.size <= 1) {
                _messages.emit(SnackbarMessage.Info("At least one list is required"))
                return@launch
            }
            val targetName = moveTasksToListId?.let { id -> currentLists.firstOrNull { it.id == id }?.name }
            repository.deleteList(list, moveTasksToListId)
            if (_selectedCustomListId.value == list.id) {
                _selectedCustomListId.value = null
            }
            val msg = if (targetName != null) {
                "Deleted \"${list.name}\" · tasks moved to \"$targetName\""
            } else {
                "Deleted \"${list.name}\""
            }
            _messages.emit(SnackbarMessage.Info(msg))
        }
    }

    fun updateSettings(transform: (AlarmSettings) -> AlarmSettings) {
        viewModelScope.launch {
            val prev = settings.value
            settingsRepo.update(transform)
            val updated = settingsRepo.getSettings()
            if (prev.strictAlarmGuard != updated.strictAlarmGuard) {
                com.example.guard.VigilGuardBridge.setGuardAlarmSetting(app, updated.strictAlarmGuard)
            }
            if (prev.themeMode != updated.themeMode ||
                prev.dynamicColor != updated.dynamicColor ||
                prev.appPalette != updated.appPalette
            ) {
                com.example.widget.WidgetConfigStore.saveAppThemeSnapshot(
                    app,
                    updated.themeMode.name,
                    updated.dynamicColor,
                    updated.appPalette.name,
                )
                com.example.widget.WidgetUpdater.updateAllWidgets(app)
            }
        }
    }

    fun triggerTestAlarm(taskId: Long = -1L) {
        AlarmRingingService.start(app, taskId = taskId, isTest = true)
    }

    fun triggerTestPersistentNotification() {
        viewModelScope.launch {
            val s = settings.value
            val fakeTask = TaskEntity(
                id = 999999L,
                listId = 1L,
                title = "Sample Persistent Alert",
                notes = "Try Clear All — this stays pinned with Done, Snooze, and Reschedule controls.",
                priorityLevel = TaskPriority.HIGH.level,
                deliveryModeName = DeliveryMode.PERSISTENT.name,
                soundKey = s.defaultNotifSoundKey,
                dueTimeMillis = System.currentTimeMillis() + 15 * 60_000L,
            )
            VigilNotificationHelper.postReminderNotification(
                context = app,
                task = fakeTask,
                settings = s,
                isPreReminder = false,
                customSubtitle = "Sticky test · Resists Clear All · Tap Reschedule to test",
                isTest = true,
            )
            _messages.emit(SnackbarMessage.Info("Test persistent notification sent"))
        }
    }

    fun startFocusSession(config: FocusSessionState) {
        viewModelScope.launch {
            val session = focusRepo.startSession(config)
            FocusNotificationHelper.scheduleFocusEnd(app, session.endTimeMillis)
            FocusNotificationHelper.postOngoingFocusNotification(app, session)
            app.startActivity(FocusLockActivity.createIntent(app))
        }
    }

    fun saveBlockedPackages(packages: Set<String>) {
        viewModelScope.launch {
            focusRepo.saveBlockedPackages(packages)
        }
    }

    fun resumeFocusSession() {
        app.startActivity(FocusLockActivity.createIntent(app))
    }

    fun saveFocusPreset(preset: FocusPresetEntity, onSaved: ((Long) -> Unit)? = null) {
        viewModelScope.launch {
            val savedId = app.dao.insertFocusPreset(preset.copy(updatedAt = System.currentTimeMillis()))
            onSaved?.invoke(savedId)
            _messages.emit(SnackbarMessage.Info("Preset \"${preset.name}\" saved"))
        }
    }

    fun deleteFocusPreset(presetId: Long, name: String) {
        viewModelScope.launch {
            app.dao.deleteFocusPresetById(presetId)
            _messages.emit(SnackbarMessage.Info("Deleted preset \"$name\""))
        }
    }

    suspend fun exportBackup(): String = repository.exportBackupJson()

    fun importBackup(json: String) {
        viewModelScope.launch {
            val res = repository.importBackupJson(json)
            res.onSuccess { count ->
                _messages.emit(SnackbarMessage.Info("Imported $count tasks successfully"))
            }.onFailure { err ->
                _messages.emit(SnackbarMessage.Info("Import failed: ${err.localizedMessage ?: "Invalid JSON"}"))
            }
        }
    }

    fun importGoogleTasks(drafts: List<com.example.data.importdata.ImportedGoogleTaskDraft>) {
        viewModelScope.launch {
            val s = settings.value
            val summary = repository.importGoogleTaskDrafts(
                drafts = drafts,
                defaultAlarmSoundKey = s.defaultAlarmSoundKey,
                defaultNotifSoundKey = s.defaultNotifSoundKey,
            )
            val msg = buildString {
                append("Imported ${summary.importedCount} Google task")
                if (summary.importedCount != 1) append("s")
                if (summary.createdListCount > 0) {
                    append(" & ${summary.createdListCount} list")
                    if (summary.createdListCount != 1) append("s")
                }
            }
            _messages.emit(SnackbarMessage.Info(msg))
        }
    }
}
