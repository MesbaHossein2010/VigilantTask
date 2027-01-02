package com.example.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.data.local.AlarmSettings
import com.example.data.local.DeliveryMode
import com.example.data.local.NaggingMode
import com.example.data.local.RecurrenceType
import com.example.data.local.SubtaskEntity
import com.example.data.local.TaskEntity
import com.example.data.local.TaskListEntity
import com.example.data.local.TaskPriority
import com.example.data.local.TaskWithDetails
import com.example.util.NagCurveHelper
import com.example.util.TimeFormatters

@Stable
internal data class ManualNagReminder(
    val id: Long,
    val triggerAtMillis: Long,
    val deliveryMode: DeliveryMode,
)

@Stable
internal class TaskEditorState(
    val existing: TaskWithDetails?,
    val initialTask: TaskEntity?,
    val isNew: Boolean,
    initialListId: Long,
    defaultPriority: TaskPriority,
    settings: AlarmSettings,
    forceNagging: Boolean = false,
    forceReminder: Boolean = false,
) {
    var title by mutableStateOf(initialTask?.title ?: "")
    var notes by mutableStateOf(initialTask?.notes ?: "")
    var selectedListId by mutableStateOf(initialListId)
    var priority by mutableStateOf(initialTask?.priority ?: defaultPriority)
    var isStarred by mutableStateOf(initialTask?.isStarred ?: (if (forceReminder) false else defaultPriority.level >= 2))
    var isReminder by mutableStateOf(!forceNagging && (forceReminder || (initialTask?.isReminder ?: false)))
    var iconKey by mutableStateOf(initialTask?.iconKey ?: "")
    var iconColorHex by mutableStateOf(initialTask?.iconColorHex)
    var dueTimeMillis by mutableStateOf(
        when {
            initialTask?.dueTimeMillis != null -> initialTask.dueTimeMillis
            forceReminder -> {
                val cal = java.util.Calendar.getInstance().apply {
                    add(java.util.Calendar.HOUR_OF_DAY, 1)
                    set(java.util.Calendar.MINUTE, 0)
                    set(java.util.Calendar.SECOND, 0)
                    set(java.util.Calendar.MILLISECOND, 0)
                }
                cal.timeInMillis
            }
            else -> null
        }
    )
    var hasExactTime by mutableStateOf(initialTask?.hasExactTime ?: true)
    var deliveryMode by mutableStateOf(
        initialTask?.deliveryMode ?: if (defaultPriority.level >= 2) {
            DeliveryMode.FULL_SCREEN_ALARM
        } else {
            settings.defaultDeliveryMode
        }
    )
    var deliveryModeManuallyChosen by mutableStateOf(!isNew)
    val preReminders = mutableStateListOf<Int>().apply {
        if (initialTask != null) {
            if (!initialTask.isNagging) addAll(initialTask.preReminderMinutes)
        } else if (defaultPriority.level >= 2) {
            addAll(settings.defaultPreReminders)
        }
    }
    var soundKey by mutableStateOf(
        initialTask?.soundKey
            ?: if (deliveryMode == DeliveryMode.FULL_SCREEN_ALARM) {
                settings.defaultAlarmSoundKey
            } else {
                settings.defaultNotifSoundKey
            }
    )
    var customSoundUri by mutableStateOf(initialTask?.customSoundUri)
    var customSoundLabel by mutableStateOf(initialTask?.customSoundLabel)
    var alarmVolumePercent by mutableIntStateOf((initialTask?.alarmVolumePercent ?: 60).coerceIn(5, 100))
    var customTimeoutSec by mutableStateOf(initialTask?.customAlarmTimeoutSec)
    var customDismissModeName by mutableStateOf(initialTask?.customDismissModeName)
    var recurrence by mutableStateOf(initialTask?.recurrence ?: RecurrenceType.NONE)
    var recurrenceIntervalDays by mutableIntStateOf(initialTask?.recurrenceIntervalDays ?: 2)
    var isNagging by mutableStateOf(forceNagging || (initialTask?.isNagging ?: false))
    var naggingMode by mutableStateOf(NaggingMode.fromName(initialTask?.naggingMode))
    var nagWindowStartMillis by mutableStateOf(
        if (initialTask?.isNagging == true) initialTask.nagWindowStartMillis else null
    )
    var expirationTimeMillis by mutableStateOf(
        when {
            initialTask?.isNagging == true && initialTask.expirationTimeMillis != null ->
                initialTask.expirationTimeMillis
            forceNagging || initialTask?.isNagging == true -> {
                val now = System.currentTimeMillis()
                val tonight = TimeFormatters.endOfTodayMillis(now)
                if (tonight - now >= 60L * 60_000L) tonight else now + 12L * 3_600_000L
            }
            else -> initialTask?.expirationTimeMillis
        }
    )
    private val initialSplit = NagCurveHelper.sanitizeSplit(
        totalCount = initialTask?.nagTotalCount ?: NagCurveHelper.DEFAULT_TOTAL_COUNT,
        simpleEnd = initialTask?.nagSimpleEnd ?: NagCurveHelper.DEFAULT_SIMPLE_END,
        pinnedEnd = initialTask?.nagPinnedEnd ?: NagCurveHelper.DEFAULT_PINNED_END,
    )
    var nagTotalCount by mutableIntStateOf(initialSplit.totalCount)
    var nagSimpleEnd by mutableIntStateOf(initialSplit.simpleEnd)
    var nagPinnedEnd by mutableIntStateOf(initialSplit.pinnedEnd)
    var isSuperManualMode by mutableStateOf(
        initialTask?.isNagging == true && initialTask.customNagScheduleJson.isNotBlank()
    )
    private var nextManualId = 1L
    val manualReminders = mutableStateListOf<ManualNagReminder>().apply {
        if (initialTask?.isNagging == true && initialTask.customNagScheduleJson.isNotBlank()) {
            NagCurveHelper.parseCustomSteps(initialTask.customNagScheduleJson).forEach { step ->
                add(ManualNagReminder(id = nextManualId++, triggerAtMillis = step.triggerAtMillis, deliveryMode = step.deliveryMode))
            }
        }
    }
    var editingManualReminderId by mutableStateOf<Long?>(null)
    var showManualDatePicker by mutableStateOf(false)
    var showManualTimePicker by mutableStateOf(false)

    fun seedManualFromCurve(settings: AlarmSettings) {
        val now = System.currentTimeMillis()
        val start = nagWindowStartMillis ?: now
        val exp = expirationTimeMillis ?: (start + 12L * 3_600_000L)
        val steps = NagCurveHelper.buildSchedule(
            startMillis = start.coerceAtMost(exp - 10_000L),
            expirationMillis = exp,
            totalCount = nagTotalCount,
            simpleEnd = nagSimpleEnd,
            pinnedEnd = nagPinnedEnd,
            mode = naggingMode,
            quietHoursEnabled = settings.nagQuietHoursEnabled,
            quietStartHour = settings.nagQuietStartHour,
            quietEndHour = settings.nagQuietEndHour,
        )
        manualReminders.clear()
        if (steps.isEmpty()) {
            manualReminders.add(ManualNagReminder(nextManualId++, now + 30L * 60_000L, DeliveryMode.STANDARD))
        } else {
            steps.forEach { s ->
                manualReminders.add(ManualNagReminder(nextManualId++, s.triggerAtMillis, s.deliveryMode))
            }
        }
    }

    fun addManualReminder() {
        if (manualReminders.size >= NagCurveHelper.MAX_TOTAL_COUNT) return
        val now = System.currentTimeMillis()
        val base = manualReminders.maxOfOrNull { it.triggerAtMillis } ?: now
        val proposed = base + 30L * 60_000L
        val exp = expirationTimeMillis
        val ts = if (exp != null && proposed >= exp && base < exp - 120_000L) {
            base + ((exp - base) / 2L)
        } else {
            proposed
        }
        manualReminders.add(ManualNagReminder(nextManualId++, ts, DeliveryMode.STANDARD))
        manualReminders.sortBy { it.triggerAtMillis }
    }

    fun updateManualReminderTime(id: Long, newMillis: Long) {
        val idx = manualReminders.indexOfFirst { it.id == id }
        if (idx >= 0) {
            manualReminders[idx] = manualReminders[idx].copy(triggerAtMillis = newMillis)
            manualReminders.sortBy { it.triggerAtMillis }
        }
    }

    fun updateManualReminderMode(id: Long, mode: DeliveryMode) {
        val idx = manualReminders.indexOfFirst { it.id == id }
        if (idx >= 0) {
            manualReminders[idx] = manualReminders[idx].copy(deliveryMode = mode)
        }
    }

    fun removeManualReminder(id: Long) {
        if (manualReminders.size <= 1) return
        manualReminders.removeAll { it.id == id }
    }

    val nagAlarmCount: Int
        get() = if (isSuperManualMode && manualReminders.isNotEmpty()) {
            manualReminders.count { it.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM }
        } else {
            (nagTotalCount - nagPinnedEnd).coerceAtLeast(0)
        }

    fun updateNagTotal(newTotal: Int) {
        val scaled = NagCurveHelper.rescaleSplit(nagTotalCount, nagSimpleEnd, nagPinnedEnd, newTotal)
        nagTotalCount = scaled.totalCount
        nagSimpleEnd = scaled.simpleEnd
        nagPinnedEnd = scaled.pinnedEnd
    }

    fun updateNagSplit(newSimpleEnd: Int, newPinnedEnd: Int) {
        val clamped = NagCurveHelper.sanitizeSplit(nagTotalCount, newSimpleEnd, newPinnedEnd)
        nagSimpleEnd = clamped.simpleEnd
        nagPinnedEnd = clamped.pinnedEnd
    }
    var isRenotifyOverdue by mutableStateOf(initialTask?.isRenotifyOverdue ?: false)
    var renotifyIntervalMinutes by mutableIntStateOf(
        (initialTask?.renotifyIntervalMinutes ?: 30).coerceIn(1, 1440)
    )
    var renotifyCustomText by mutableStateOf(
        (initialTask?.renotifyIntervalMinutes ?: 30).coerceIn(1, 1440).toString()
    )
    val subtasks = mutableStateListOf<SubtaskEntity>().apply {
        if (existing != null) addAll(existing.subtasks.sortedBy { it.sortOrder })
    }
    var newSubtaskText by mutableStateOf("")

    var showDatePicker by mutableStateOf(false)
    var showWindowStartDatePicker by mutableStateOf(false)
    var showWindowStartTimePicker by mutableStateOf(false)
    var showExpirationDatePicker by mutableStateOf(false)
    var showExpirationTimePicker by mutableStateOf(false)
    var showTimePicker by mutableStateOf(false)
    var showSoundPicker by mutableStateOf(false)
    var showCustomPreDialog by mutableStateOf(false)
    var showAdvancedAlarm by mutableStateOf(false)
    var confirmDeleteDialog by mutableStateOf(false)

    fun buildTaskEntity(): TaskEntity? {
        val safeTitle = title.trim()
        if (safeTitle.isEmpty()) return null
        val now = System.currentTimeMillis()
        val resolvedStart = if (isNagging) {
            nagWindowStartMillis ?: if (
                initialTask?.isNagging == true &&
                initialTask.expirationTimeMillis == expirationTimeMillis &&
                !initialTask.nagMissed
            ) {
                initialTask.nagWindowStartMillis ?: now
            } else {
                now
            }
        } else {
            null
        }
        return TaskEntity(
            id = initialTask?.id ?: 0L,
            listId = selectedListId,
            title = safeTitle,
            notes = notes.trim(),
            priorityLevel = priority.level,
            isStarred = isStarred,
            isCompleted = initialTask?.isCompleted ?: false,
            completedAt = initialTask?.completedAt,
            dueTimeMillis = if (isNagging) null else dueTimeMillis,
            hasExactTime = if (isNagging) false else hasExactTime,
            deliveryModeName = deliveryMode.name,
            preRemindersCsv = if (isNagging) "" else preReminders.distinct().sortedDescending().joinToString(","),
            soundKey = soundKey,
            customSoundUri = customSoundUri,
            customSoundLabel = customSoundLabel,
            alarmVolumePercent = alarmVolumePercent.coerceIn(5, 100),
            customAlarmTimeoutSec = customTimeoutSec,
            customDismissModeName = customDismissModeName,
            recurrenceName = recurrence.name,
            recurrenceIntervalDays = recurrenceIntervalDays,
            isNagging = isNagging,
            naggingMode = naggingMode.name,
            expirationTimeMillis = if (isNagging) (expirationTimeMillis ?: ((resolvedStart ?: now) + 12L * 3_600_000L)) else null,
            nagWindowStartMillis = resolvedStart,
            nextNagAtMillis = if (isNagging) initialTask?.nextNagAtMillis else null,
            nagMissed = false,
            nagTotalCount = if (isNagging && isSuperManualMode && manualReminders.isNotEmpty()) {
                manualReminders.size.coerceIn(NagCurveHelper.MIN_TOTAL_COUNT, NagCurveHelper.MAX_TOTAL_COUNT)
            } else {
                nagTotalCount.coerceIn(NagCurveHelper.MIN_TOTAL_COUNT, NagCurveHelper.MAX_TOTAL_COUNT)
            },
            nagSimpleEnd = if (isNagging && isSuperManualMode && manualReminders.isNotEmpty()) {
                manualReminders.count { it.deliveryMode == DeliveryMode.STANDARD }
            } else {
                nagSimpleEnd.coerceIn(0, nagTotalCount)
            },
            nagPinnedEnd = if (isNagging && isSuperManualMode && manualReminders.isNotEmpty()) {
                manualReminders.count { it.deliveryMode != DeliveryMode.FULL_SCREEN_ALARM }
            } else {
                nagPinnedEnd.coerceIn(nagSimpleEnd, nagTotalCount)
            },
            nagNextIndex = if (isNagging) (initialTask?.nagNextIndex ?: 0) else 0,
            customNagScheduleJson = if (isNagging && isSuperManualMode && manualReminders.isNotEmpty()) {
                NagCurveHelper.serializeCustomSteps(manualReminders.map { it.triggerAtMillis to it.deliveryMode })
            } else {
                ""
            },
            isRenotifyOverdue = if (!isNagging && !isReminder && dueTimeMillis != null) isRenotifyOverdue else false,
            renotifyIntervalMinutes = renotifyIntervalMinutes.coerceIn(1, 1440),
            isReminder = !isNagging && isReminder,
            iconKey = iconKey.trim(),
            iconColorHex = iconColorHex,
            streakCount = initialTask?.streakCount ?: 0,
            lastStreakDateKey = initialTask?.lastStreakDateKey ?: "",
            snoozedUntilMillis = null,
            snoozeCount = 0,
            createdAt = initialTask?.createdAt ?: now,
        )
    }
}

@Composable
internal fun rememberTaskEditorState(
    existing: TaskWithDetails?,
    lists: List<TaskListEntity>,
    settings: AlarmSettings,
    defaultPriority: TaskPriority,
    forceNagging: Boolean = false,
    forceReminder: Boolean = false,
): TaskEditorState {
    val initialTask = existing?.task
    val resolvedListId = initialTask?.listId
        ?: lists.firstOrNull { it.isDefault }?.id
        ?: lists.firstOrNull()?.id
        ?: 1L
    return remember(initialTask?.id, lists, forceNagging, forceReminder) {
        TaskEditorState(
            existing = existing,
            initialTask = initialTask,
            isNew = existing == null,
            initialListId = resolvedListId,
            defaultPriority = defaultPriority,
            settings = settings,
            forceNagging = forceNagging,
            forceReminder = forceReminder,
        )
    }
}
