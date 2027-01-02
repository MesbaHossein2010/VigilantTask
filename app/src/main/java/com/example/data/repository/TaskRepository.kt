package com.example.data.repository

import android.content.Context
import com.example.alarm.AlarmScheduler
import com.example.alarm.VigilNotificationHelper
import com.example.data.local.AlarmSettings
import com.example.data.local.DeliveryMode
import com.example.data.local.RecurrenceType
import com.example.data.local.SubtaskEntity
import com.example.data.local.TaskEntity
import com.example.data.local.TaskListEntity
import com.example.data.local.TaskWithDetails
import com.example.data.local.VigilDao
import com.example.data.preferences.SettingsRepository
import com.example.util.NagCurveHelper
import com.example.util.RecurrenceHelper
import com.example.widget.WidgetUpdater
import kotlinx.coroutines.flow.Flow

class TaskRepository(
    private val context: Context,
    private val dao: VigilDao,
    private val settingsRepository: SettingsRepository? = null,
) {
    private suspend fun currentSettings(): AlarmSettings =
        settingsRepository?.getSettings() ?: AlarmSettings()
    val allLists: Flow<List<TaskListEntity>> = dao.observeAllLists()
    val allTasksWithDetails: Flow<List<TaskWithDetails>> = dao.observeAllTasksWithDetails()

    suspend fun getTaskWithDetails(taskId: Long): TaskWithDetails? = dao.getTaskWithDetails(taskId)

    suspend fun saveList(list: TaskListEntity): Long {
        val id = dao.insertList(list)
        WidgetUpdater.updateAllWidgets(context)
        return id
    }

    suspend fun updateList(list: TaskListEntity) {
        dao.updateList(list)
        WidgetUpdater.updateAllWidgets(context)
    }

    suspend fun deleteList(list: TaskListEntity, moveTasksToListId: Long? = null) {
        val allLists = dao.getAllListsSync()
        if (allLists.size <= 1) return

        val fallbackTarget = allLists.firstOrNull { it.id == moveTasksToListId && it.id != list.id }
            ?: allLists.firstOrNull { it.id != list.id }
            ?: return

        if (moveTasksToListId != null) {
            dao.moveTasksToList(
                sourceListId = list.id,
                targetListId = fallbackTarget.id,
                now = System.currentTimeMillis(),
            )
        } else {
            val tasksInList = dao.getAllTasksSync().filter { it.listId == list.id }
            tasksInList.forEach {
                AlarmScheduler.cancelTask(context, it.id, it.preReminderMinutes)
                VigilNotificationHelper.cancelTaskNotifications(context, it.id, it.preReminderMinutes)
            }
        }

        if (list.isDefault) {
            dao.updateList(fallbackTarget.copy(isDefault = true))
        }
        dao.deleteList(list)
        WidgetUpdater.updateAllWidgets(context)
    }

    suspend fun saveTask(task: TaskEntity, subtasks: List<SubtaskEntity>): Long {
        val existingTask = if (task.id > 0L) dao.getTaskById(task.id) else null
        val existingPre = existingTask?.preReminderMinutes ?: emptyList()

        val now = System.currentTimeMillis()
        val settings = currentSettings()
        val normalized = if (task.isNagging) {
            // No open-ended nagging tasks: default legacy null expiration to 24h from start
            val rawStart = task.nagWindowStartMillis
                ?: if (existingTask?.isNagging == true && existingTask.expirationTimeMillis == task.expirationTimeMillis && !existingTask.nagMissed) {
                    existingTask.nagWindowStartMillis
                } else {
                    null
                }
                ?: now
            val customSteps = NagCurveHelper.parseCustomSteps(task.customNagScheduleJson)
            val hasCustom = customSteps.isNotEmpty()
            val normalizedCustomJson = if (hasCustom) {
                NagCurveHelper.serializeCustomSteps(customSteps.map { it.triggerAtMillis to it.deliveryMode })
            } else {
                ""
            }
            // Ensure window bounds encompass every manually scheduled reminder so none are clipped
            val rawExp = task.expirationTimeMillis ?: (rawStart + 24L * 3_600_000L)
            val exp = if (hasCustom && customSteps.last().triggerAtMillis >= rawExp) {
                customSteps.last().triggerAtMillis + 60_000L
            } else {
                rawExp
            }
            val safeStart = when {
                hasCustom && customSteps.first().triggerAtMillis < rawStart ->
                    customSteps.first().triggerAtMillis.coerceAtMost(exp - 60_000L)
                rawStart >= exp -> now.coerceAtMost(exp - 60_000L)
                else -> rawStart
            }
            val split = NagCurveHelper.sanitizeSplit(
                totalCount = task.nagTotalCount,
                simpleEnd = task.nagSimpleEnd,
                pinnedEnd = task.nagPinnedEnd,
            )
            val windowOrCurveChanged = existingTask == null ||
                !existingTask.isNagging ||
                existingTask.nagWindowStartMillis != safeStart ||
                existingTask.expirationTimeMillis != exp ||
                existingTask.nagTotalCount != split.totalCount ||
                existingTask.nagSimpleEnd != split.simpleEnd ||
                existingTask.nagPinnedEnd != split.pinnedEnd ||
                existingTask.naggingMode != task.naggingMode ||
                existingTask.customNagScheduleJson != normalizedCustomJson
            val nextMissed = if (exp > now) false else task.nagMissed
            val candidate = task.copy(
                dueTimeMillis = null,
                hasExactTime = false,
                preRemindersCsv = "",
                isRenotifyOverdue = false,
                expirationTimeMillis = exp,
                nagWindowStartMillis = safeStart,
                nagTotalCount = if (hasCustom) customSteps.size else split.totalCount,
                nagSimpleEnd = if (hasCustom) customSteps.count { it.deliveryMode == DeliveryMode.STANDARD } else split.simpleEnd,
                nagPinnedEnd = if (hasCustom) customSteps.count { it.deliveryMode != DeliveryMode.FULL_SCREEN_ALARM } else split.pinnedEnd,
                customNagScheduleJson = normalizedCustomJson,
                nagNextIndex = if (windowOrCurveChanged) 0 else task.nagNextIndex,
                nagMissed = nextMissed,
                isReminder = false,
                updatedAt = now,
            )
            val nextStep = if (nextMissed) null else NagCurveHelper.nextStepForTask(candidate, now, settings)
            candidate.copy(
                nextNagAtMillis = nextStep?.triggerAtMillis,
                nagNextIndex = nextStep?.index ?: if (windowOrCurveChanged) 0 else candidate.nagNextIndex,
            )
        } else {
            task.copy(
                expirationTimeMillis = null,
                nagWindowStartMillis = null,
                nextNagAtMillis = null,
                customNagScheduleJson = "",
                nagMissed = false,
                nagNextIndex = 0,
                isRenotifyOverdue = if (task.isReminder) false else task.isRenotifyOverdue,
                updatedAt = now,
            )
        }
        val taskId = if (task.id == 0L) {
            dao.insertTask(normalized)
        } else {
            dao.updateTask(normalized)
            task.id
        }

        // Replace subtasks atomically (nagging tasks & pure reminders cannot have subtasks)
        dao.deleteSubtasksForTask(taskId)
        val effectiveSubtasks = if (normalized.isNagging || normalized.isReminder) emptyList() else subtasks
        if (effectiveSubtasks.isNotEmpty()) {
            dao.insertSubtasks(
                effectiveSubtasks.mapIndexed { index, sub ->
                    sub.copy(id = 0L, taskId = taskId, sortOrder = index)
                }
            )
        }

        // Clean up any removed pre-reminders (or ALL when converting to nagging) and reschedule
        val savedTask = normalized.copy(id = taskId)
        val removedPre = if (savedTask.isNagging) existingPre else (existingPre - savedTask.preReminderMinutes.toSet())
        if (removedPre.isNotEmpty()) {
            AlarmScheduler.cancelTask(context, taskId, removedPre)
            VigilNotificationHelper.cancelTaskNotifications(context, taskId, removedPre)
        }
        AlarmScheduler.scheduleTask(context, savedTask, settings)
        WidgetUpdater.updateAllWidgets(context)
        return taskId
    }

    suspend fun completeTask(taskId: Long, completed: Boolean): Long? {
        val details = dao.getTaskWithDetails(taskId) ?: return null
        val task = details.task
        val now = System.currentTimeMillis()
        val todayKey = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(now))
        val isRepeating = task.recurrence != RecurrenceType.NONE

        var nextOccurrenceId: Long? = null

        if (task.isNagging) {
            if (completed) {
                AlarmScheduler.cancelTask(context, taskId, task.preReminderMinutes)
                VigilNotificationHelper.cancelTaskNotifications(context, taskId, task.preReminderMinutes)

                // Streaks only belong on repeating nagging tasks (never fake streaks on one-time windows)
                val newStreak = if (isRepeating) task.streakCount + 1 else task.streakCount
                val completedTask = task.copy(
                    isCompleted = true,
                    completedAt = now,
                    nextNagAtMillis = null,
                    nagMissed = false,
                    streakCount = newStreak,
                    lastStreakDateKey = if (isRepeating) todayKey else task.lastStreakDateKey,
                    updatedAt = now,
                )
                dao.updateTask(completedTask)

                val exp = task.expirationTimeMillis
                if (isRepeating && exp != null) {
                    val settings = currentSettings()
                    val nextWindow = com.example.util.TimeFormatters.nextRepeatingNagWindow(
                        currentWindowStartMillis = task.nagWindowStartMillis,
                        currentExpirationMillis = exp,
                        recurrence = task.recurrence,
                        intervalDays = task.recurrenceIntervalDays,
                        nowMillis = now,
                    )
                    if (nextWindow != null) {
                        val oldStart = task.nagWindowStartMillis ?: task.createdAt
                        val shiftedCustom = if (task.customNagScheduleJson.isNotBlank()) {
                            NagCurveHelper.shiftCustomSchedule(task.customNagScheduleJson, nextWindow.startMillis - oldStart)
                        } else {
                            ""
                        }
                        val baseNext = task.copy(
                            id = 0L,
                            isCompleted = false,
                            completedAt = null,
                            nagWindowStartMillis = nextWindow.startMillis,
                            expirationTimeMillis = nextWindow.expirationMillis,
                            customNagScheduleJson = shiftedCustom,
                            nagNextIndex = 0,
                            nagMissed = false,
                            streakCount = newStreak,
                            lastStreakDateKey = todayKey,
                            snoozedUntilMillis = null,
                            snoozeCount = 0,
                            createdAt = now,
                            updatedAt = now,
                        )
                        val nextStep = NagCurveHelper.nextStepForTask(baseNext, now, settings)
                        val nextTask = baseNext.copy(
                            nextNagAtMillis = nextStep?.triggerAtMillis,
                            nagNextIndex = nextStep?.index ?: 0,
                        )
                        val newId = dao.insertTask(nextTask)
                        if (details.subtasks.isNotEmpty()) {
                            dao.insertSubtasks(
                                details.subtasks.mapIndexed { idx, sub ->
                                    sub.copy(id = 0L, taskId = newId, isCompleted = false, sortOrder = idx)
                                }
                            )
                        }
                        AlarmScheduler.scheduleTask(context, nextTask.copy(id = newId), settings)
                        nextOccurrenceId = newId
                    }
                }
            } else {
                val settings = currentSettings()
                val exp = task.expirationTimeMillis
                val reopenedMissed = exp != null && exp <= now
                val baseReopened = task.copy(
                    isCompleted = false,
                    completedAt = null,
                    nagMissed = reopenedMissed,
                    updatedAt = now,
                )
                val nextStep = if (reopenedMissed) null else NagCurveHelper.nextStepForTask(baseReopened, now, settings)
                val reopened = baseReopened.copy(
                    nextNagAtMillis = nextStep?.triggerAtMillis,
                    nagNextIndex = nextStep?.index ?: baseReopened.nagNextIndex,
                )
                dao.updateTask(reopened)
                AlarmScheduler.scheduleTask(context, reopened, settings)
            }
            WidgetUpdater.updateAllWidgets(context)
            return nextOccurrenceId
        }

        // Regular tasks
        val newStreak = if (completed) {
            if (isRepeating && task.lastStreakDateKey != todayKey) {
                task.streakCount + 1
            } else {
                task.streakCount.coerceAtLeast(if (isRepeating) 1 else 0)
            }
        } else {
            task.streakCount
        }
        val streakDate = if (completed && isRepeating) todayKey else task.lastStreakDateKey

        dao.setTaskCompleted(
            taskId = taskId,
            completed = completed,
            completedAt = if (completed) now else null,
            now = now,
        )
        if (isRepeating) {
            dao.updateTask(
                task.copy(
                    isCompleted = completed,
                    completedAt = if (completed) now else null,
                    streakCount = newStreak,
                    lastStreakDateKey = streakDate,
                    updatedAt = now,
                )
            )
        }

        if (completed) {
            AlarmScheduler.cancelTask(context, taskId, task.preReminderMinutes)
            VigilNotificationHelper.cancelTaskNotifications(context, taskId, task.preReminderMinutes)

            // If recurring, automatically create and schedule the next occurrence
            if (isRepeating && task.dueTimeMillis != null) {
                val nextDue = RecurrenceHelper.nextOccurrenceMillis(
                    currentDueMillis = task.dueTimeMillis,
                    recurrence = task.recurrence,
                    intervalDays = task.recurrenceIntervalDays,
                    nowMillis = now,
                )
                if (nextDue != null) {
                    val nextTask = task.copy(
                        id = 0L,
                        isCompleted = false,
                        completedAt = null,
                        dueTimeMillis = nextDue,
                        snoozedUntilMillis = null,
                        snoozeCount = 0,
                        createdAt = now,
                        updatedAt = now,
                    )
                    val newId = dao.insertTask(nextTask)
                    if (details.subtasks.isNotEmpty()) {
                        dao.insertSubtasks(
                            details.subtasks.mapIndexed { idx, sub ->
                                sub.copy(id = 0L, taskId = newId, isCompleted = false, sortOrder = idx)
                            }
                        )
                    }
                    AlarmScheduler.scheduleTask(context, nextTask.copy(id = newId))
                    nextOccurrenceId = newId
                }
            }
        } else {
            // Re-opened task -> reschedule
            AlarmScheduler.scheduleTask(context, task.copy(isCompleted = false, completedAt = null))
        }

        WidgetUpdater.updateAllWidgets(context)
        return nextOccurrenceId
    }

    /**
     * Acknowledges or rolls forward a pure Reminder without playing any completion chime
     * or applying task overdue streaks. One-time reminders move into the shared Past flap.
     */
    suspend fun acknowledgeReminder(taskId: Long, cancelNotifications: Boolean = true): Long? {
        val task = dao.getTaskById(taskId) ?: return null
        if (!task.isReminder) return null
        val now = System.currentTimeMillis()
        val isRepeating = task.recurrence != RecurrenceType.NONE
        AlarmScheduler.cancelTask(context, taskId, task.preReminderMinutes)
        if (cancelNotifications) {
            VigilNotificationHelper.cancelTaskNotifications(context, taskId, task.preReminderMinutes)
        }

        var nextOccurrenceId: Long? = null
        if (isRepeating && task.dueTimeMillis != null) {
            val nextDue = RecurrenceHelper.nextOccurrenceMillis(
                currentDueMillis = task.dueTimeMillis,
                recurrence = task.recurrence,
                intervalDays = task.recurrenceIntervalDays,
                nowMillis = now,
            )
            if (nextDue != null) {
                val rolled = task.copy(
                    dueTimeMillis = nextDue,
                    snoozedUntilMillis = null,
                    snoozeCount = 0,
                    isCompleted = false,
                    completedAt = null,
                    updatedAt = now,
                )
                dao.updateTask(rolled)
                AlarmScheduler.scheduleTask(context, rolled, currentSettings())
                nextOccurrenceId = taskId
            }
        } else {
            dao.setTaskCompleted(
                taskId = taskId,
                completed = true,
                completedAt = now,
                now = now,
            )
        }
        WidgetUpdater.updateAllWidgets(context)
        return nextOccurrenceId
    }

    suspend fun toggleStar(taskId: Long, starred: Boolean) {
        dao.setTaskStarred(taskId, starred, System.currentTimeMillis())
        WidgetUpdater.updateAllWidgets(context)
    }

    suspend fun toggleSubtask(subtaskId: Long, completed: Boolean) {
        dao.setSubtaskCompleted(subtaskId, completed)
    }

    suspend fun snoozeTaskByMinutes(taskId: Long, minutesFromNow: Int): Long? {
        val task = dao.getTaskById(taskId) ?: return null
        val safeMinutes = minutesFromNow.coerceIn(1, 10_080) // up to 7 days
        val now = System.currentTimeMillis()
        val rawSnoozeUntil = now + (safeMinutes * 60_000L)
        val exp = if (task.isNagging) task.expirationTimeMillis else null
        val snoozeUntil = if (exp != null) {
            rawSnoozeUntil.coerceAtMost((exp - 60_000L).coerceAtLeast(now + 60_000L))
        } else {
            rawSnoozeUntil
        }
        val updated = if (task.isNagging) {
            task.copy(
                snoozedUntilMillis = snoozeUntil,
                snoozeCount = task.snoozeCount + 1,
                nextNagAtMillis = snoozeUntil,
                updatedAt = now,
            ).also { dao.updateTask(it) }
        } else {
            dao.setTaskSnoozed(taskId, snoozeUntil, now)
            task.copy(snoozedUntilMillis = snoozeUntil, snoozeCount = task.snoozeCount + 1, updatedAt = now)
        }
        VigilNotificationHelper.cancelTaskNotifications(context, taskId, task.preReminderMinutes)
        AlarmScheduler.scheduleTask(context, updated)
        WidgetUpdater.updateAllWidgets(context)
        return snoozeUntil
    }

    suspend fun rescheduleTaskTo(taskId: Long, newDueTimeMillis: Long) {
        val task = dao.getTaskById(taskId) ?: return
        val now = System.currentTimeMillis()
        dao.rescheduleTask(taskId, newDueTimeMillis, now)
        VigilNotificationHelper.cancelTaskNotifications(context, taskId, task.preReminderMinutes)
        AlarmScheduler.scheduleTask(
            context,
            task.copy(dueTimeMillis = newDueTimeMillis, snoozedUntilMillis = null, snoozeCount = 0, updatedAt = now),
        )
        WidgetUpdater.updateAllWidgets(context)
    }

    suspend fun deleteTask(taskId: Long) {
        val task = dao.getTaskById(taskId) ?: return
        AlarmScheduler.cancelTask(context, taskId, task.preReminderMinutes)
        VigilNotificationHelper.cancelTaskNotifications(context, taskId, task.preReminderMinutes)
        dao.deleteTaskById(taskId)
        WidgetUpdater.updateAllWidgets(context)
    }

    suspend fun clearCompleted() {
        dao.clearCompletedTasks()
        WidgetUpdater.updateAllWidgets(context)
    }

    suspend fun exportBackupJson(): String = TaskBackupManager.exportToJson(dao)

    suspend fun importBackupJson(json: String): Result<Int> {
        val res = TaskBackupManager.importFromJson(dao, json)
        if (res.isSuccess) {
            AlarmScheduler.rescheduleAll(context, dao, currentSettings())
            WidgetUpdater.updateAllWidgets(context)
        }
        return res
    }

    suspend fun importGoogleTaskDrafts(
        drafts: List<com.example.data.importdata.ImportedGoogleTaskDraft>,
        defaultAlarmSoundKey: String,
        defaultNotifSoundKey: String,
    ): com.example.data.importdata.GoogleTasksImportSummary {
        val selectedDrafts = drafts.filter { it.selected }
        if (selectedDrafts.isEmpty()) {
            return com.example.data.importdata.GoogleTasksImportSummary(
                importedCount = 0,
                createdListCount = 0,
                skippedCount = drafts.size,
            )
        }

        val palette = listOf(
            0xFF3B82F6L,
            0xFFEF6C4EL,
            0xFF14B8A6L,
            0xFFF59E0BL,
            0xFF8B5CF6L,
            0xFFEC4899L,
            0xFF10B981L,
        )
        val existingLists = dao.getAllListsSync().toMutableList()
        val listIdByName = existingLists
            .associateBy { it.name.trim().lowercase(java.util.Locale.US) }
            .mapValues { it.value.id }
            .toMutableMap()

        var createdListCount = 0
        var importedCount = 0
        val now = System.currentTimeMillis()

        for (draft in selectedDrafts) {
            val cleanListName = draft.listName.trim().ifBlank { "Google Tasks" }
            val listKey = cleanListName.lowercase(java.util.Locale.US)
            val listId = listIdByName[listKey] ?: run {
                val color = palette[existingLists.size % palette.size]
                val newList = TaskListEntity(
                    name = cleanListName,
                    colorHex = color,
                    sortOrder = existingLists.size,
                    isDefault = false,
                    createdAt = now,
                )
                val id = dao.insertList(newList)
                existingLists.add(newList.copy(id = id))
                listIdByName[listKey] = id
                createdListCount++
                id
            }

            val soundKey = if (draft.deliveryMode == com.example.data.local.DeliveryMode.FULL_SCREEN_ALARM) {
                defaultAlarmSoundKey
            } else {
                defaultNotifSoundKey
            }
            val preCsv = draft.preReminderMinutes
                .filter { it > 0 }
                .distinct()
                .sortedDescending()
                .joinToString(",")

            val entity = TaskEntity(
                listId = listId,
                title = draft.title.trim(),
                notes = draft.notes.trim(),
                priorityLevel = draft.priority.level,
                isStarred = draft.priority == com.example.data.local.TaskPriority.CRITICAL,
                isCompleted = false,
                dueTimeMillis = draft.dueTimeMillis,
                hasExactTime = draft.hasExactTime,
                deliveryModeName = draft.deliveryMode.name,
                preRemindersCsv = preCsv,
                soundKey = soundKey,
                createdAt = now,
                updatedAt = now,
            )
            val taskId = dao.insertTask(entity)

            if (draft.subtasks.isNotEmpty()) {
                dao.insertSubtasks(
                    draft.subtasks.mapIndexed { idx, subTitle ->
                        SubtaskEntity(
                            taskId = taskId,
                            title = subTitle.trim(),
                            isCompleted = false,
                            sortOrder = idx,
                        )
                    }
                )
            }

            AlarmScheduler.scheduleTask(context, entity.copy(id = taskId))
            importedCount++
        }

        WidgetUpdater.updateAllWidgets(context)
        return com.example.data.importdata.GoogleTasksImportSummary(
            importedCount = importedCount,
            createdListCount = createdListCount,
            skippedCount = drafts.size - selectedDrafts.size,
        )
    }

    suspend fun restoreState(targetTasks: List<TaskWithDetails>, targetLists: List<TaskListEntity>) {
        val currentTasks = dao.getAllTasksSync()
        currentTasks.forEach {
            AlarmScheduler.cancelTask(context, it.id, it.preReminderMinutes)
            VigilNotificationHelper.cancelTaskNotifications(context, it.id, it.preReminderMinutes)
        }
        val tasks = targetTasks.map { it.task }
        val subtasks = targetTasks.flatMap { dt ->
            dt.subtasks.map { sub -> sub.copy(taskId = dt.task.id) }
        }
        dao.restoreSnapshot(
            targetLists = targetLists,
            targetTasks = tasks,
            targetSubtasks = subtasks,
        )
        val settings = currentSettings()
        tasks.forEach { task ->
            if (!task.isCompleted) {
                AlarmScheduler.scheduleTask(context, task, settings)
            }
        }
        WidgetUpdater.updateAllWidgets(context)
    }
}
