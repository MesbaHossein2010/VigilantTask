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
        val taskToSave = task.copy(updatedAt = now)
        val taskId = if (task.id == 0L) {
            dao.insertTask(taskToSave)
        } else {
            dao.updateTask(taskToSave)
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

        // Clean up any removed pre-reminders and reschedule
        val savedTask = taskToSave.copy(id = taskId)
        val removedPre = existingPre - savedTask.preReminderMinutes.toSet()
        if (removedPre.isNotEmpty()) {
            AlarmScheduler.cancelTask(context, taskId, removedPre)
            VigilNotificationHelper.cancelTaskNotifications(context, taskId, removedPre)
        }
        AlarmScheduler.scheduleTask(context, savedTask)
        WidgetUpdater.updateAllWidgets(context)
        return taskId
    }

    suspend fun completeTask(taskId: Long, completed: Boolean): Long? {
        val details = dao.getTaskWithDetails(taskId) ?: return null
        val task = details.task
        val now = System.currentTimeMillis()

        dao.setTaskCompleted(
            taskId = taskId,
            completed = completed,
            completedAt = if (completed) now else null,
            now = now,
        )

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
            AlarmScheduler.rescheduleAll(context, dao)
            WidgetUpdater.updateAllWidgets(context)
        }
        return res
    }
}
