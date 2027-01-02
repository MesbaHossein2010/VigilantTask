package com.example.data.local

import androidx.compose.runtime.Immutable
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Immutable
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

@Immutable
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
    // Pure Reminder (time-based heads-up event: no checkbox, no subtasks, never overdue)
    val isReminder: Boolean = false,
    // Optional custom icon key from TaskIconCatalog and ARGB color hex
    val iconKey: String = "",
    val iconColorHex: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    val priority: TaskPriority get() = TaskPriority.fromLevel(priorityLevel)
    val deliveryMode: DeliveryMode get() = DeliveryMode.fromName(deliveryModeName)
    val recurrence: RecurrenceType get() = RecurrenceType.fromName(recurrenceName)
    val preReminderMinutes: List<Int>
        get() = if (preRemindersCsv.isBlank()) {
            emptyList()
        } else {
            preRemindersCsv
                .split(',')
                .mapNotNull { it.trim().toIntOrNull()?.takeIf { m -> m > 0 } }
                .distinct()
                .sortedDescending()
        }

    /** The actual next trigger timestamp for the main alert/alarm (honoring snooze). */
    val effectiveTriggerMillis: Long?
        get() = snoozedUntilMillis ?: dueTimeMillis
}

@Immutable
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

@Immutable
data class TaskWithDetails(
    @Embedded val task: TaskEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "taskId",
    )
    val subtasks: List<SubtaskEntity> = emptyList(),
)

@Immutable
@Entity(tableName = "focus_presets")
data class FocusPresetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val colorHex: Long = 0xFF0E7C7BL,
    val durationMinutes: Int = 45,
    val focusModeName: String = FocusMode.BLOCK_SELECTED_APPS.name,
    val blockedPackagesCsv: String = "",
    val blockSettingsDuringFocus: Boolean = true,
    val challengeTypeName: String = UnlockChallengeType.WALK_STEPS.name,
    val stepTarget: Int = 150,
    val mathProblemCount: Int = 6,
    val mathDifficultyName: String = MathDifficulty.HARD.name,
    val photoCountTarget: Int = 2,
    val photoMinBrightnessPct: Int = 50,
    val photoMinDetailPct: Int = 20,
    val pledgeSentenceCount: Int = 3,
    val customPledgeText: String = "",
    val strictPledgeResetOnTypo: Boolean = true,
    val pinScreen: Boolean = false,
    val strictGuard: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    val focusMode: FocusMode get() = FocusMode.fromName(focusModeName)
    val challengeType: UnlockChallengeType get() = UnlockChallengeType.fromName(challengeTypeName)
    val mathDifficulty: MathDifficulty get() = MathDifficulty.fromName(mathDifficultyName)
    val blockedPackagesSet: Set<String>
        get() = if (blockedPackagesCsv.isBlank()) {
            emptySet()
        } else {
            blockedPackagesCsv
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toSet()
        }

    fun toSessionConfig(): FocusSessionState = FocusSessionState(
        isActive = false,
        activePresetId = id,
        label = name,
        durationMinutes = durationMinutes.coerceIn(5, 240),
        focusMode = focusMode,
        blockedPackages = blockedPackagesSet,
        blockSettingsDuringFocus = blockSettingsDuringFocus,
        challengeType = challengeType,
        stepTarget = stepTarget.coerceIn(FocusLimits.MIN_STEPS, FocusLimits.MAX_STEPS),
        mathProblemCount = mathProblemCount.coerceIn(FocusLimits.MIN_MATH_PROBLEMS, FocusLimits.MAX_MATH_PROBLEMS),
        mathDifficulty = mathDifficulty,
        photoCountTarget = photoCountTarget.coerceIn(1, 4),
        photoMinBrightnessPct = photoMinBrightnessPct.coerceIn(FocusLimits.MIN_PHOTO_BRIGHTNESS, FocusLimits.MAX_PHOTO_BRIGHTNESS),
        photoMinDetailPct = photoMinDetailPct.coerceIn(FocusLimits.MIN_PHOTO_DETAIL, FocusLimits.MAX_PHOTO_DETAIL),
        pledgeSentenceCount = pledgeSentenceCount.coerceIn(FocusLimits.MIN_PLEDGE_SENTENCES, FocusLimits.MAX_PLEDGE_SENTENCES),
        customPledgeText = customPledgeText,
        strictPledgeResetOnTypo = strictPledgeResetOnTypo,
        pinScreen = pinScreen,
        strictGuard = strictGuard,
    )

    companion object {
        fun fromSessionConfig(
            name: String,
            colorHex: Long,
            state: FocusSessionState,
            existingId: Long = 0L,
            createdAt: Long = System.currentTimeMillis(),
        ): FocusPresetEntity = FocusPresetEntity(
            id = existingId,
            name = name.trim().take(40),
            colorHex = colorHex,
            durationMinutes = state.durationMinutes.coerceIn(5, 240),
            focusModeName = state.focusMode.name,
            blockedPackagesCsv = state.blockedPackages.sorted().joinToString(","),
            blockSettingsDuringFocus = state.blockSettingsDuringFocus,
            challengeTypeName = state.challengeType.name,
            stepTarget = state.stepTarget.coerceIn(FocusLimits.MIN_STEPS, FocusLimits.MAX_STEPS),
            mathProblemCount = state.mathProblemCount.coerceIn(FocusLimits.MIN_MATH_PROBLEMS, FocusLimits.MAX_MATH_PROBLEMS),
            mathDifficultyName = state.mathDifficulty.name,
            photoCountTarget = state.photoCountTarget.coerceIn(1, 4),
            photoMinBrightnessPct = state.photoMinBrightnessPct.coerceIn(FocusLimits.MIN_PHOTO_BRIGHTNESS, FocusLimits.MAX_PHOTO_BRIGHTNESS),
            photoMinDetailPct = state.photoMinDetailPct.coerceIn(FocusLimits.MIN_PHOTO_DETAIL, FocusLimits.MAX_PHOTO_DETAIL),
            pledgeSentenceCount = state.pledgeSentenceCount.coerceIn(FocusLimits.MIN_PLEDGE_SENTENCES, FocusLimits.MAX_PLEDGE_SENTENCES),
            customPledgeText = state.customPledgeText,
            strictPledgeResetOnTypo = state.strictPledgeResetOnTypo,
            pinScreen = state.pinScreen,
            strictGuard = state.strictGuard,
            createdAt = createdAt,
            updatedAt = System.currentTimeMillis(),
        )
    }
}

@Immutable
@Entity(
    tableName = "focus_sessions",
    indices = [Index("startedAtMillis"), Index("presetId")],
)
data class FocusSessionRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val presetId: Long? = null,
    val label: String,
    val durationMinutes: Int,
    val plannedMinutes: Int,
    val completedNaturally: Boolean,
    val focusModeName: String = FocusMode.BLOCK_SELECTED_APPS.name,
    val challengeTypeName: String = UnlockChallengeType.WALK_STEPS.name,
    val startedAtMillis: Long,
    val endedAtMillis: Long,
)

