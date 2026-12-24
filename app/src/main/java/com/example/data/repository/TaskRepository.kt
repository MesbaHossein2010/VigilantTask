package com.example.data.repository

import android.content.Context
import com.example.alarm.AlarmScheduler
import com.example.alarm.VigilNotificationHelper
import com.example.data.local.RecurrenceType
import com.example.data.local.SubtaskEntity
import com.example.data.local.TaskEntity
import com.example.data.local.TaskListEntity
import com.example.data.local.TaskWithDetails
import com.example.data.local.VigilDao
import com.example.util.RecurrenceHelper
import com.example.widget.WidgetUpdater
import kotlinx.coroutines.flow.Flow

class TaskRepository(
    private val context: Context,
    private val dao: VigilDao,
) {
    val allLists: Flow<List<TaskListEntity>> = dao.observeAllLists()
    val allTasksWithDetails: Flow<List<TaskWithDetails>> = dao.observeAllTasksWithDetails()

    private suspend fun defaultNagResetHour(): Int =
        (context.applicationContext as? com.example.VigilApplication)
            ?.settingsRepository?.getSettings()?.defaultNagResetHour ?: 3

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

    suspend fun deleteList(list: TaskListEntity) {
        if (list.isDefault) return
        val tasksInList = dao.getAllTasksSync().filter { it.listId == list.id }
        tasksInList.forEach {
            AlarmScheduler.cancelTask(context, it.id, it.preReminderMinutes)
            VigilNotificationHelper.cancelTaskNotifications(context, it.id, it.preReminderMinutes)
        }
        dao.deleteList(list)
        WidgetUpdater.updateAllWidgets(context)
    }

    suspend fun saveTask(task: TaskEntity, subtasks: List<SubtaskEntity>): Long {
        val existingPre = if (task.id > 0L) {
            dao.getTaskById(task.id)?.preReminderMinutes ?: emptyList()
        } else emptyList()

        val now = System.currentTimeMillis()
        val normalized = if (task.isNagging) {
            task.copy(
                dueTimeMillis = null,
                hasExactTime = false,
                preRemindersCsv = "",
                recurrenceName = RecurrenceType.NONE.name,
                isRenotifyOverdue = false,
                nagResetHour = task.nagResetHour?.coerceIn(0, 23),
                nagWeekResetDay = task.nagWeekResetDay?.coerceIn(1, 7),
                updatedAt = now,
            )
        } else {
            task.copy(
                expirationTimeMillis = null,
                nagResetHour = null,
                nagWeekResetDay = null,
                updatedAt = now,
            )
        }
        val taskId = if (task.id == 0L) {
            dao.insertTask(normalized)
        } else {
            dao.updateTask(normalized)
            task.id
        }

        // Replace subtasks atomically
        dao.deleteSubtasksForTask(taskId)
        if (subtasks.isNotEmpty()) {
            dao.insertSubtasks(
                subtasks.mapIndexed { index, sub ->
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
        AlarmScheduler.scheduleTask(context, savedTask, defaultNagResetHour())
        WidgetUpdater.updateAllWidgets(context)
        return taskId
    }

    suspend fun completeTask(taskId: Long, completed: Boolean): Long? {
        val details = dao.getTaskWithDetails(taskId) ?: return null
        val task = details.task
        val now = System.currentTimeMillis()
        val globalResetHour = defaultNagResetHour()
        val effectiveResetHour = task.nagResetHour ?: globalResetHour

        val todayKey = com.example.util.TimeFormatters.nightOwlDateKey(now, effectiveResetHour)
        val isStreaky = task.isNagging || task.recurrence != RecurrenceType.NONE
        val newStreak = if (completed) {
            if (isStreaky && task.lastStreakDateKey != todayKey) {
                task.streakCount + 1
            } else {
                task.streakCount.coerceAtLeast(if (isStreaky) 1 else 0)
            }
        } else {
            task.streakCount
        }
        val streakDate = if (completed && isStreaky) todayKey else task.lastStreakDateKey

        dao.setTaskCompleted(
            taskId = taskId,
            completed = completed,
            completedAt = if (completed) now else null,
            now = now,
        )
        if (isStreaky) {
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

        var nextOccurrenceId: Long? = null
        if (completed) {
            AlarmScheduler.cancelTask(context, taskId, task.preReminderMinutes)
            VigilNotificationHelper.cancelTaskNotifications(context, taskId, task.preReminderMinutes)

            // If recurring, automatically create and schedule the next occurrence
            if (task.recurrence != RecurrenceType.NONE && task.dueTimeMillis != null) {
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
                    AlarmScheduler.scheduleTask(context, nextTask.copy(id = newId), globalResetHour)
                    nextOccurrenceId = newId
                }
            }
        } else {
            // Re-opened task -> reschedule
            AlarmScheduler.scheduleTask(context, task.copy(isCompleted = false, completedAt = null), globalResetHour)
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
        val snoozeUntil = now + (safeMinutes * 60_000L)
        dao.setTaskSnoozed(taskId, snoozeUntil, now)
        VigilNotificationHelper.cancelTaskNotifications(context, taskId, task.preReminderMinutes)
        AlarmScheduler.scheduleTask(
            context,
            task.copy(snoozedUntilMillis = snoozeUntil, snoozeCount = task.snoozeCount + 1, updatedAt = now),
            defaultNagResetHour(),
        )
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
            defaultNagResetHour(),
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
            AlarmScheduler.rescheduleAll(context, dao, defaultNagResetHour())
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
}
