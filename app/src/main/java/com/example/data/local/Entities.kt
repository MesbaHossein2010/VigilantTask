package com.example.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(tableName = "task_lists")
data class TaskListEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val colorHex: Long,
    val iconName: String = "list",
    val sortOrder: Int = 0,
    val isDefault: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "tasks",
    foreignKeys = [
        ForeignKey(
            entity = TaskListEntity::class,
            parentColumns = ["id"],
            childColumns = ["listId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("listId"), Index("dueTimeMillis"), Index("isCompleted")],
)
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val listId: Long,
    val title: String,
    val notes: String = "",
    val priorityLevel: Int = TaskPriority.MEDIUM.level,
    val isStarred: Boolean = false,
    val isCompleted: Boolean = false,
    val completedAt: Long? = null,
    val dueTimeMillis: Long? = null,
    val hasExactTime: Boolean = true,
    val deliveryModeName: String = DeliveryMode.PERSISTENT.name,
    // Comma-separated minutes before dueTimeMillis, e.g. "30,15,5"
    val preRemindersCsv: String = "",
    val soundKey: String = "siren_pulse",
    val customSoundUri: String? = null,
    val customSoundLabel: String? = null,
    // Per-alarm volume percentage (5..100), defaulting to a comfortable 60%
    val alarmVolumePercent: Int = 60,
    // Null means inherit global settings
    val customAlarmTimeoutSec: Int? = null,
    val customDismissModeName: String? = null,
    val recurrenceName: String = RecurrenceType.NONE.name,
    val recurrenceIntervalDays: Int = 1,
    val snoozedUntilMillis: Long? = null,
    val snoozeCount: Int = 0,
    // Nagging Task (windowed reminder that escalates Simple -> Pinned -> Alarm toward expirationTimeMillis)
    val isNagging: Boolean = false,
    val naggingMode: String = "ACCELERATING",
    val expirationTimeMillis: Long? = null,
    val nagWindowStartMillis: Long? = null,
    val nextNagAtMillis: Long? = null,
    val nagMissed: Boolean = false,
    val nagTotalCount: Int = 8,
    val nagSimpleEnd: Int = 5,
    val nagPinnedEnd: Int = 7,
    val nagNextIndex: Int = 0,
    // JSON array of custom per-reminder steps ([{"t":epochMs,"m":"FULL_SCREEN_ALARM"},...]) for Super Manual Mode
    val customNagScheduleJson: String = "",
    val streakCount: Int = 0,
    val lastStreakDateKey: String = "",
    val isRenotifyOverdue: Boolean = false,
    val renotifyIntervalMinutes: Int = 30,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    val priority: TaskPriority get() = TaskPriority.fromLevel(priorityLevel)
    val deliveryMode: DeliveryMode get() = DeliveryMode.fromName(deliveryModeName)
    val recurrence: RecurrenceType get() = RecurrenceType.fromName(recurrenceName)
    val preReminderMinutes: List<Int>
        get() = preRemindersCsv
            .split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it > 0 }
            .distinct()
            .sortedDescending()

    /** The actual next trigger timestamp for the main alert/alarm (honoring snooze). */
    val effectiveTriggerMillis: Long?
        get() = snoozedUntilMillis ?: dueTimeMillis
}

@Entity(
    tableName = "subtasks",
    foreignKeys = [
        ForeignKey(
            entity = TaskEntity::class,
            parentColumns = ["id"],
            childColumns = ["taskId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("taskId")],
)
data class SubtaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val taskId: Long,
    val title: String,
    val isCompleted: Boolean = false,
    val sortOrder: Int = 0,
)

data class TaskWithDetails(
    @Embedded val task: TaskEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "taskId",
    )
    val subtasks: List<SubtaskEntity> = emptyList(),
)
