package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface VigilDao {
    // Task Lists
    @Query("SELECT * FROM task_lists ORDER BY sortOrder ASC, id ASC")
    fun observeAllLists(): Flow<List<TaskListEntity>>

    @Query("SELECT * FROM task_lists ORDER BY sortOrder ASC, id ASC")
    suspend fun getAllListsSync(): List<TaskListEntity>

    @Query("SELECT * FROM task_lists WHERE id = :id LIMIT 1")
    suspend fun getListById(id: Long): TaskListEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertList(list: TaskListEntity): Long

    @Update
    suspend fun updateList(list: TaskListEntity)

    @Delete
    suspend fun deleteList(list: TaskListEntity)

    @Query("SELECT COUNT(*) FROM task_lists")
    suspend fun countLists(): Int

    // Tasks with subtasks
    @Transaction
    @Query("SELECT * FROM tasks ORDER BY isCompleted ASC, COALESCE(snoozedUntilMillis, dueTimeMillis) ASC, priorityLevel DESC, id DESC")
    fun observeAllTasksWithDetails(): Flow<List<TaskWithDetails>>

    @Transaction
    @Query("SELECT * FROM tasks WHERE id = :taskId LIMIT 1")
    suspend fun getTaskWithDetails(taskId: Long): TaskWithDetails?

    @Query("SELECT * FROM tasks WHERE id = :taskId LIMIT 1")
    suspend fun getTaskById(taskId: Long): TaskEntity?

    @Query("SELECT * FROM tasks WHERE isCompleted = 0 AND (dueTimeMillis IS NOT NULL OR snoozedUntilMillis IS NOT NULL OR isNagging = 1)")
    suspend fun getScheduledActiveTasksSync(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE isCompleted = 0 ORDER BY CASE WHEN dueTimeMillis IS NULL THEN 1 ELSE 0 END, COALESCE(snoozedUntilMillis, dueTimeMillis) ASC, priorityLevel DESC")
    fun getActiveTasksBlocking(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE isCompleted = 0 AND deliveryModeName = 'FULL_SCREEN_ALARM' AND (dueTimeMillis IS NOT NULL OR snoozedUntilMillis IS NOT NULL) ORDER BY COALESCE(snoozedUntilMillis, dueTimeMillis) ASC LIMIT 1")
    fun getNextAlarmTaskBlocking(): TaskEntity?

    @Query("SELECT * FROM tasks ORDER BY id ASC")
    suspend fun getAllTasksSync(): List<TaskEntity>

    @Query("SELECT * FROM subtasks ORDER BY taskId ASC, sortOrder ASC, id ASC")
    suspend fun getAllSubtasksSync(): List<SubtaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(task: TaskEntity): Long

    @Update
    suspend fun updateTask(task: TaskEntity)

    @Delete
    suspend fun deleteTask(task: TaskEntity)

    @Query("DELETE FROM tasks WHERE id = :taskId")
    suspend fun deleteTaskById(taskId: Long)

    @Query("DELETE FROM tasks WHERE isCompleted = 1")
    suspend fun clearCompletedTasks()

    @Query("UPDATE tasks SET isCompleted = :completed, completedAt = :completedAt, snoozedUntilMillis = NULL, snoozeCount = 0, updatedAt = :now WHERE id = :taskId")
    suspend fun setTaskCompleted(taskId: Long, completed: Boolean, completedAt: Long?, now: Long)

    @Query("UPDATE tasks SET isStarred = :starred, updatedAt = :now WHERE id = :taskId")
    suspend fun setTaskStarred(taskId: Long, starred: Boolean, now: Long)

    @Query("UPDATE tasks SET snoozedUntilMillis = :snoozeUntil, snoozeCount = snoozeCount + 1, updatedAt = :now WHERE id = :taskId")
    suspend fun setTaskSnoozed(taskId: Long, snoozeUntil: Long, now: Long)

    @Query("UPDATE tasks SET dueTimeMillis = :newDueTime, snoozedUntilMillis = NULL, snoozeCount = 0, updatedAt = :now WHERE id = :taskId")
    suspend fun rescheduleTask(taskId: Long, newDueTime: Long, now: Long)

    @Query("UPDATE tasks SET snoozedUntilMillis = NULL, updatedAt = :now WHERE id = :taskId")
    suspend fun clearSnooze(taskId: Long, now: Long)

    @Query("UPDATE tasks SET listId = :targetListId, updatedAt = :now WHERE listId = :sourceListId")
    suspend fun moveTasksToList(sourceListId: Long, targetListId: Long, now: Long)

    // Subtasks
    @Query("SELECT * FROM subtasks WHERE taskId = :taskId ORDER BY sortOrder ASC, id ASC")
    suspend fun getSubtasksForTask(taskId: Long): List<SubtaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubtask(subtask: SubtaskEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubtasks(subtasks: List<SubtaskEntity>)

    @Update
    suspend fun updateSubtask(subtask: SubtaskEntity)

    @Query("UPDATE subtasks SET isCompleted = :completed WHERE id = :subtaskId")
    suspend fun setSubtaskCompleted(subtaskId: Long, completed: Boolean)

    @Query("DELETE FROM subtasks WHERE taskId = :taskId")
    suspend fun deleteSubtasksForTask(taskId: Long)

    @Query("DELETE FROM subtasks WHERE id = :subtaskId")
    suspend fun deleteSubtaskById(subtaskId: Long)

    @Query("DELETE FROM subtasks")
    suspend fun clearAllSubtasks()

    @Query("DELETE FROM tasks")
    suspend fun clearAllTasks()

    @Query("DELETE FROM task_lists")
    suspend fun clearAllLists()

    @Transaction
    suspend fun restoreSnapshot(
        targetLists: List<TaskListEntity>,
        targetTasks: List<TaskEntity>,
        targetSubtasks: List<SubtaskEntity>,
    ) {
        clearAllSubtasks()
        clearAllTasks()
        clearAllLists()
        targetLists.forEach { insertList(it) }
        targetTasks.forEach { insertTask(it) }
        if (targetSubtasks.isNotEmpty()) {
            insertSubtasks(targetSubtasks)
        }
    }

    // Focus Presets
    @Query("SELECT * FROM focus_presets ORDER BY updatedAt DESC, id DESC")
    fun observeFocusPresets(): Flow<List<FocusPresetEntity>>

    @Query("SELECT * FROM focus_presets ORDER BY updatedAt DESC, id DESC")
    suspend fun getFocusPresetsSync(): List<FocusPresetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFocusPreset(preset: FocusPresetEntity): Long

    @Query("DELETE FROM focus_presets WHERE id = :presetId")
    suspend fun deleteFocusPresetById(presetId: Long)

    // Focus Session History
    @Query("SELECT * FROM focus_sessions WHERE startedAtMillis >= :sinceMillis ORDER BY startedAtMillis DESC")
    fun observeFocusSessionRecordsSince(sinceMillis: Long): Flow<List<FocusSessionRecordEntity>>

    @Query("SELECT * FROM focus_sessions ORDER BY startedAtMillis DESC")
    fun observeAllFocusSessionRecords(): Flow<List<FocusSessionRecordEntity>>

    @Query("SELECT * FROM focus_sessions WHERE startedAtMillis >= :sinceMillis ORDER BY startedAtMillis DESC")
    suspend fun getFocusSessionRecordsSince(sinceMillis: Long): List<FocusSessionRecordEntity>

    @Query("SELECT * FROM focus_sessions ORDER BY startedAtMillis DESC")
    suspend fun getAllFocusSessionRecordsSync(): List<FocusSessionRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFocusSessionRecord(record: FocusSessionRecordEntity): Long

    @Query("DELETE FROM focus_sessions")
    suspend fun clearFocusSessionRecords()
}
