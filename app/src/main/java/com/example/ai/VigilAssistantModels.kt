package com.example.ai

import android.net.Uri
import androidx.compose.runtime.Immutable
import com.example.data.local.DeliveryMode
import com.example.data.local.DismissMode
import com.example.data.local.FocusMode
import com.example.data.local.MathDifficulty
import com.example.data.local.NaggingMode
import com.example.data.local.RecurrenceType
import com.example.data.local.TaskPriority
import com.example.data.local.UnlockChallengeType

@Immutable
data class CustomNagStepInput(
    val timeIso: String? = null,
    val inMinutes: Int? = null,
    val deliveryMode: DeliveryMode = DeliveryMode.STANDARD,
)

@Immutable
data class CustomNagStepPatch(
    val index: Int? = null,
    val matchTimeIso: String? = null,
    val timeIso: String? = null,
    val inMinutes: Int? = null,
    val shiftMinutes: Int? = null,
    val deliveryMode: DeliveryMode? = null,
)

sealed class AssistantAction {
    abstract val summary: String
    open val isDestructive: Boolean get() = false

    data class CreateTask(
        val title: String,
        val notes: String = "",
        val dueIso: String? = null,
        val dueInMinutes: Int? = null,
        val hasExactTime: Boolean = true,
        val priority: TaskPriority = TaskPriority.MEDIUM,
        val listName: String? = null,
        val deliveryMode: DeliveryMode? = null,
        val preReminderMinutes: List<Int> = emptyList(),
        val recurrence: RecurrenceType = RecurrenceType.NONE,
        val recurrenceIntervalDays: Int = 1,
        val isStarred: Boolean = false,
        val subtasks: List<String> = emptyList(),
        val soundKey: String? = null,
        val alarmVolumePercent: Int? = null,
        val customAlarmTimeoutSec: Int? = null,
        val customDismissMode: DismissMode? = null,
        val isNagging: Boolean = false,
        val naggingMode: NaggingMode? = null,
        val nagTotalCount: Int? = null,
        val nagSimpleEnd: Int? = null,
        val nagPinnedEnd: Int? = null,
        val windowStartIso: String? = null,
        val windowStartInMinutes: Int? = null,
        val windowDurationMinutes: Int? = null,
        val expirationIso: String? = null,
        val customNagSteps: List<CustomNagStepInput> = emptyList(),
        val isRenotifyOverdue: Boolean = false,
        val renotifyIntervalMinutes: Int = 30,
        val isReminder: Boolean = false,
        val iconKey: String = "",
        val iconColorHex: Long? = null,
        override val summary: String,
    ) : AssistantAction()

    data class UpdateTask(
        val taskId: Long,
        val fallbackTitle: String? = null,
        val title: String? = null,
        val notes: String? = null,
        val dueIso: String? = null,
        val dueInMinutes: Int? = null,
        val clearDueDate: Boolean = false,
        val hasExactTime: Boolean? = null,
        val priority: TaskPriority? = null,
        val listName: String? = null,
        val deliveryMode: DeliveryMode? = null,
        val preReminderMinutes: List<Int>? = null,
        val recurrence: RecurrenceType? = null,
        val recurrenceIntervalDays: Int? = null,
        val isStarred: Boolean? = null,
        val subtasks: List<String>? = null,
        val addSubtasks: List<String> = emptyList(),
        val completeSubtasks: List<String> = emptyList(),
        val reopenSubtasks: List<String> = emptyList(),
        val soundKey: String? = null,
        val alarmVolumePercent: Int? = null,
        val customAlarmTimeoutSec: Int? = null,
        val customDismissMode: DismissMode? = null,
        val isNagging: Boolean? = null,
        val naggingMode: NaggingMode? = null,
        val nagTotalCount: Int? = null,
        val nagSimpleEnd: Int? = null,
        val nagPinnedEnd: Int? = null,
        val windowStartIso: String? = null,
        val windowStartInMinutes: Int? = null,
        val windowDurationMinutes: Int? = null,
        val clearWindowStart: Boolean = false,
        val expirationIso: String? = null,
        val customNagSteps: List<CustomNagStepInput>? = null,
        val addCustomNagSteps: List<CustomNagStepInput> = emptyList(),
        val updateCustomNagSteps: List<CustomNagStepPatch> = emptyList(),
        val removeCustomNagIndices: List<Int> = emptyList(),
        val clearCustomNagSchedule: Boolean = false,
        val isRenotifyOverdue: Boolean? = null,
        val renotifyIntervalMinutes: Int? = null,
        val isReminder: Boolean? = null,
        val iconKey: String? = null,
        val iconColorHex: Long? = null,
        override val summary: String,
    ) : AssistantAction()

    data class CompleteTask(
        val taskId: Long,
        val fallbackTitle: String? = null,
        val completed: Boolean,
        override val summary: String,
    ) : AssistantAction()

    data class RescheduleTask(
        val taskId: Long,
        val fallbackTitle: String? = null,
        val dueIso: String? = null,
        val dueInMinutes: Int? = null,
        val hasExactTime: Boolean = true,
        val windowStartIso: String? = null,
        val windowStartInMinutes: Int? = null,
        val windowDurationMinutes: Int? = null,
        val expirationIso: String? = null,
        override val summary: String,
    ) : AssistantAction()

    data class SnoozeTask(
        val taskId: Long,
        val fallbackTitle: String? = null,
        val snoozeMinutes: Int,
        override val summary: String,
    ) : AssistantAction()

    data class DeleteTask(
        val taskId: Long,
        val fallbackTitle: String? = null,
        override val summary: String,
    ) : AssistantAction() {
        override val isDestructive: Boolean = true
    }

    data class ClearCompleted(
        override val summary: String,
    ) : AssistantAction() {
        override val isDestructive: Boolean = true
    }

    data class CreateList(
        val name: String,
        val colorHex: Long? = null,
        override val summary: String,
    ) : AssistantAction()

    data class RenameList(
        val oldName: String,
        val newName: String,
        val colorHex: Long? = null,
        override val summary: String,
    ) : AssistantAction()

    data class DeleteList(
        val name: String,
        val moveToListName: String? = null,
        override val summary: String,
    ) : AssistantAction() {
        override val isDestructive: Boolean = true
    }

    data class UpdateSetting(
        val settingKey: String,
        val settingValue: String,
        override val summary: String,
    ) : AssistantAction()

    data class StartFocus(
        val presetId: Long? = null,
        val presetName: String? = null,
        val durationMinutes: Int? = null,
        val focusMode: FocusMode? = null,
        val label: String? = null,
        val challengeType: UnlockChallengeType? = null,
        val randomChallenge: Boolean = false,
        val challengeDifficulty: String? = null,
        val stepTarget: Int? = null,
        val mathProblemCount: Int? = null,
        val mathDifficulty: MathDifficulty? = null,
        val photoCountTarget: Int? = null,
        val pledgeSentenceCount: Int? = null,
        val strictPledgeResetOnTypo: Boolean? = null,
        override val summary: String,
    ) : AssistantAction()
}

@Immutable
data class PendingConfirmation(
    val id: String,
    val messageId: String,
    val action: AssistantAction,
)

enum class MessageRole { USER, ASSISTANT, ERROR }

@Immutable
data class AppliedActionBadge(
    val label: String,
    val succeeded: Boolean,
)

@Immutable
data class ClarificationOption(
    val label: String,
    val value: String,
)

@Immutable
data class ClarificationRequest(
    val id: String,
    val question: String,
    val fieldHint: String = "",
    val options: List<ClarificationOption>,
    val selectedValue: String? = null,
)

@Immutable
data class WebSource(
    val title: String,
    val uri: String,
)

@Immutable
data class AssistantMessage(
    val id: String,
    val role: MessageRole,
    val text: String,
    val attachedImageUri: Uri? = null,
    val appliedActions: List<AppliedActionBadge> = emptyList(),
    val clarification: ClarificationRequest? = null,
    val webSources: List<WebSource> = emptyList(),
    val searchError: String? = null,
    val pendingCount: Int = 0,
    val timestampMillis: Long = System.currentTimeMillis(),
)

data class AssistantTurnResult(
    val reply: String,
    val actions: List<AssistantAction>,
    val clarification: ClarificationRequest? = null,
    val searchQuery: String = "",
    val webSources: List<WebSource> = emptyList(),
    val searchError: String? = null,
    val parseWarnings: List<String> = emptyList(),
)

sealed interface AssistantStatus {
    data object Idle : AssistantStatus
    data object Thinking : AssistantStatus
    data object Applying : AssistantStatus
    data class Error(val message: String) : AssistantStatus
}
