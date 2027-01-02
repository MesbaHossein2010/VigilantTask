package com.example.ai

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.VigilApplication
import com.example.alarm.AlarmAudioPlayer
import com.example.data.local.AlarmSettings
import com.example.data.local.AppPalette
import com.example.data.local.DeliveryMode
import com.example.data.local.DismissMode
import com.example.data.local.NaggingMode
import com.example.data.local.RecurrenceType
import com.example.data.local.SubtaskEntity
import com.example.data.local.TaskEntity
import com.example.data.local.TaskListEntity
import com.example.data.local.TaskWithDetails
import com.example.data.local.ThemeMode
import com.example.data.local.TimeoutAction
import com.example.data.local.VibrationPattern
import com.example.data.local.VigilCompletionSounds
import com.example.data.local.VigilSoundCatalog
import com.example.focus.FocusLockActivity
import com.example.focus.FocusNotificationHelper
import com.example.guard.VigilGuardBridge
import com.example.util.NagCurveHelper
import com.example.util.TimeFormatters
import com.example.util.VigilDiagnostics
import com.example.widget.WidgetConfigStore
import com.example.widget.WidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.UUID

private const val TAG = "AssistantViewModel"

private val FALSE_SUCCESS_LEAD_REGEX = Regex(
    """^\s*(?:done|updated|converted|changed|moved|rescheduled|deleted|removed|renamed|created|added|completed|reopened|snoozed|started|applied|set|saved|switched|all set)\b""",
    RegexOption.IGNORE_CASE,
)
private val FALSE_SUCCESS_CLAIM_REGEX = Regex(
    """\b(?:i(?:'ve| have)?\s+(?:updated|converted|changed|moved|rescheduled|deleted|removed|renamed|created|added|completed|reopened|snoozed|started|applied|set|switched|turned)|turned\s+(?:it|that|this)\s+into|no longer a task|has been (?:updated|converted|changed|moved|rescheduled|deleted|removed|renamed|created|completed|snoozed))\b""",
    RegexOption.IGNORE_CASE,
)
private val HONEST_NEGATION_REGEX = Regex(
    """\b(?:can't|cannot|couldn't|could not|unable|won't|didn't|did not|not supported|no changes|don't support|doesn't support|sorry|unfortunately|failed|missing|ambiguous)\b""",
    RegexOption.IGNORE_CASE,
)

/**
 * Ensures Vigil AI NEVER tells the user an action succeeded when actions failed, produced warnings,
 * or produced zero valid actions for an action-claiming reply.
 */
internal fun reconcileReplyWithOutcomes(
    rawReply: String,
    appliedBadges: List<AppliedActionBadge>,
    pendingConfirmCount: Int,
    hasClarification: Boolean,
): String {
    val cleanReply = rawReply.trim()
    val failed = appliedBadges.filter { !it.succeeded }
    val succeeded = appliedBadges.filter { it.succeeded }

    if (failed.isNotEmpty()) {
        val errorSummary = failed.joinToString("; ") { it.label }
        return if (succeeded.isEmpty() && pendingConfirmCount == 0) {
            "Couldn't apply that in Vigil: $errorSummary."
        } else {
            val alreadyNotesFailure = cleanReply.contains("couldn't", ignoreCase = true) ||
                cleanReply.contains("unable", ignoreCase = true) ||
                cleanReply.contains("failed", ignoreCase = true)
            if (alreadyNotesFailure) {
                cleanReply
            } else {
                val base = cleanReply.ifBlank { "Applied some changes." }
                "$base\n\nNote — couldn't apply: $errorSummary."
            }
        }
    }

    if (appliedBadges.isEmpty() && pendingConfirmCount == 0 && !hasClarification && cleanReply.isNotBlank()) {
        val looksLikeFalseSuccess = !HONEST_NEGATION_REGEX.containsMatchIn(cleanReply) &&
            (FALSE_SUCCESS_LEAD_REGEX.containsMatchIn(cleanReply) || FALSE_SUCCESS_CLAIM_REGEX.containsMatchIn(cleanReply))
        if (looksLikeFalseSuccess) {
            return "No changes were applied in Vigil because no executable action was emitted for that request. Try rephrasing with the exact item, list, or setting name."
        }
    }

    return cleanReply.ifBlank {
        when {
            succeeded.isNotEmpty() -> "Applied ${succeeded.size} change${if (succeeded.size == 1) "" else "s"}."
            pendingConfirmCount > 0 -> "Please confirm the pending change below."
            else -> "Done."
        }
    }
}

sealed interface QuickVoiceState {
    data object Idle : QuickVoiceState
    data object Transcribing : QuickVoiceState
    data class Applying(
        val transcript: String,
        val hint: String = "Working on it…",
    ) : QuickVoiceState
    data class Done(
        val reply: String,
        val badges: List<AppliedActionBadge>,
        val pendingConfirmationId: String? = null,
        val messageId: String? = null,
        val clarification: ClarificationRequest? = null,
        val webSources: List<WebSource> = emptyList(),
        val searchError: String? = null,
    ) : QuickVoiceState
    data class Error(
        val message: String,
        val canRetry: Boolean = false,
    ) : QuickVoiceState
}

class AssistantViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as VigilApplication
    private val repository = app.repository
    private val settingsRepo = app.settingsRepository
    private val focusRepo = app.focusRepository
    private val engine by lazy { VigilAssistantEngine(app) }

    private val _messages = MutableStateFlow<List<AssistantMessage>>(emptyList())
    val messages: StateFlow<List<AssistantMessage>> = _messages.asStateFlow()

    private val _status = MutableStateFlow<AssistantStatus>(AssistantStatus.Idle)
    val status: StateFlow<AssistantStatus> = _status.asStateFlow()

    private val _statusHint = MutableStateFlow("Thinking...")
    val statusHint: StateFlow<String> = _statusHint.asStateFlow()

    private val _attachedImageUri = MutableStateFlow<Uri?>(null)
    val attachedImageUri: StateFlow<Uri?> = _attachedImageUri.asStateFlow()

    private val _pendingConfirmations = MutableStateFlow<List<PendingConfirmation>>(emptyList())
    val pendingConfirmations: StateFlow<List<PendingConfirmation>> = _pendingConfirmations.asStateFlow()

    private val _isTranscribing = MutableStateFlow(false)
    val isTranscribing: StateFlow<Boolean> = _isTranscribing.asStateFlow()

    private val _transcribedDraft = MutableStateFlow<String?>(null)
    val transcribedDraft: StateFlow<String?> = _transcribedDraft.asStateFlow()

    private val _voiceError = MutableStateFlow<String?>(null)
    val voiceError: StateFlow<String?> = _voiceError.asStateFlow()

    private val _canRetryVoiceTranscribe = MutableStateFlow(false)
    val canRetryVoiceTranscribe: StateFlow<Boolean> = _canRetryVoiceTranscribe.asStateFlow()

    private val _quickVoiceState = MutableStateFlow<QuickVoiceState>(QuickVoiceState.Idle)
    val quickVoiceState: StateFlow<QuickVoiceState> = _quickVoiceState.asStateFlow()

    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

    private data class AiUndoSnapshot(
        val tasks: List<TaskWithDetails>,
        val lists: List<TaskListEntity>,
        val settings: AlarmSettings,
    )

    private var lastActionSnapshot: AiUndoSnapshot? = null

    private suspend fun captureUndoSnapshot(): AiUndoSnapshot = AiUndoSnapshot(
        tasks = repository.allTasksWithDetails.first(),
        lists = repository.allLists.first(),
        settings = settingsRepo.getSettings(),
    )

    private suspend fun commitUndoIfChanged(preSnapshot: AiUndoSnapshot) {
        val postTasks = repository.allTasksWithDetails.first()
        val postLists = repository.allLists.first()
        val postSettings = settingsRepo.getSettings()
        if (postTasks != preSnapshot.tasks || postLists != preSnapshot.lists || postSettings != preSnapshot.settings) {
            lastActionSnapshot = preSnapshot
            _canUndo.value = true
        }
    }

    fun undoLastAction() {
        if (_status.value is AssistantStatus.Thinking || _status.value is AssistantStatus.Applying) return
        val snap = lastActionSnapshot ?: return
        lastActionSnapshot = null
        _canUndo.value = false
        viewModelScope.launch {
            val currentSettings = settingsRepo.getSettings()
            repository.restoreState(snap.tasks, snap.lists)
            if (currentSettings != snap.settings) {
                settingsRepo.update { snap.settings }
                if (currentSettings.strictAlarmGuard != snap.settings.strictAlarmGuard) {
                    VigilGuardBridge.setGuardAlarmSetting(app, snap.settings.strictAlarmGuard)
                }
                if (currentSettings.themeMode != snap.settings.themeMode ||
                    currentSettings.dynamicColor != snap.settings.dynamicColor ||
                    currentSettings.appPalette != snap.settings.appPalette
                ) {
                    WidgetConfigStore.saveAppThemeSnapshot(
                        app,
                        snap.settings.themeMode.name,
                        snap.settings.dynamicColor,
                        snap.settings.appPalette.name,
                    )
                    WidgetUpdater.updateAllWidgets(app)
                }
            }
            val badge = AppliedActionBadge("Restored previous state", true)
            _messages.update {
                it + AssistantMessage(
                    id = UUID.randomUUID().toString(),
                    role = MessageRole.ASSISTANT,
                    text = "Undid the last AI action and restored your previous state.",
                    appliedActions = listOf(badge),
                )
            }
            if (_quickVoiceState.value is QuickVoiceState.Done) {
                _quickVoiceState.value = QuickVoiceState.Done(
                    reply = "Undid the last AI action and restored your previous state.",
                    badges = listOf(badge),
                )
            }
        }
    }

    val hasApiKey: StateFlow<Boolean> = GeminiApiKeyStore.observeHasKey(app)
    val activeProvider: StateFlow<AiProvider> = GeminiApiKeyStore.observeProvider(app)
    val aiButtonDismissed: StateFlow<Boolean> = GeminiApiKeyStore.observeAiButtonDismissed(app)

    private fun ensureApiKeyReadyError(): String? = if (GeminiApiKeyStore.hasKey(app)) {
        null
    } else {
        "Add your free Gemini (or compatible) API key to use Vigil AI. Paste it right here or in Settings → Vigil AI & API Key."
    }

    fun saveProviderConfig(
        provider: AiProvider,
        rawKey: String,
        customBaseUrl: String = "",
        customModel: String = "",
    ): Result<String> = GeminiApiKeyStore.saveConfig(app, provider, rawKey, customBaseUrl, customModel)

    fun saveApiKey(rawKey: String): Result<String> = GeminiApiKeyStore.saveKey(app, rawKey)

    fun clearApiKey() = GeminiApiKeyStore.clearKey(app)

    fun dismissAiButton() = GeminiApiKeyStore.setAiButtonDismissed(app, true)

    fun showAiButton() = GeminiApiKeyStore.setAiButtonDismissed(app, false)

    suspend fun testConnection(
        provider: AiProvider,
        rawKey: String,
        customBaseUrl: String = "",
        customModel: String = "",
    ): Result<String> = engine.testConnection(provider, rawKey, customBaseUrl, customModel)

    private var lastFailedPrompt: String? = null
    private var lastFailedImageUri: Uri? = null
    private var lastFailedVoiceBytes: ByteArray? = null
    private var lastFailedQuickVoiceBytes: ByteArray? = null
    private var lastFailedQuickVoiceTranscript: String? = null
    private var historyHydrated = false

    init {
        viewModelScope.launch {
            val saved = AiChatHistoryStore.load(app)
            if (_messages.value.isEmpty() && saved.isNotEmpty()) {
                _messages.value = saved
                // Restore lastFailedPrompt if the saved thread ends in USER -> ERROR so Retry works after restart.
                val last = saved.lastOrNull()
                if (last?.role == MessageRole.ERROR) {
                    lastFailedPrompt = saved.dropLast(1).lastOrNull { it.role == MessageRole.USER }?.text
                }
            }
            historyHydrated = true
            _messages.collect { list ->
                if (historyHydrated) {
                    AiChatHistoryStore.save(app, list)
                }
            }
        }
    }

    private val listPalette = listOf(
        0xFF3B82F6L,
        0xFFEF6C4EL,
        0xFF14B8A6L,
        0xFFF59E0BL,
        0xFF8B5CF6L,
        0xFFEC4899L,
        0xFF10B981L,
    )

    fun attachImage(uri: Uri?) {
        _attachedImageUri.value = uri
    }

    /** Copies a shared ACTION_SEND image into app cacheDir so temporary URI read grants never expire. */
    fun attachSharedImageFromUri(sourceUri: Uri) {
        viewModelScope.launch {
            val localUri = withContext(Dispatchers.IO) {
                try {
                    val dir = File(app.cacheDir, "shared_ai").apply { mkdirs() }
                    dir.listFiles()?.forEach { old -> runCatching { old.delete() } }
                    val mime = app.contentResolver.getType(sourceUri).orEmpty()
                    val ext = when {
                        "png" in mime -> "png"
                        "webp" in mime -> "webp"
                        else -> "jpg"
                    }
                    val target = File(dir, "shared_${System.currentTimeMillis()}.$ext")
                    app.contentResolver.openInputStream(sourceUri)?.use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    } ?: return@withContext null
                    target.takeIf { it.exists() && it.length() > 0L }?.let { Uri.fromFile(it) }
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to copy shared image URI: $sourceUri", e)
                    null
                }
            }
            if (localUri != null) {
                _attachedImageUri.value = localUri
            } else {
                _voiceError.value = "Couldn't read the shared image. Try attaching it from Photos instead."
            }
        }
    }

    fun clearAttachedImage() {
        _attachedImageUri.value = null
    }

    fun consumeTranscribedDraft() {
        _transcribedDraft.value = null
    }

    fun showVoiceError(message: String) {
        _voiceError.value = message
    }

    fun clearVoiceError() {
        _voiceError.value = null
        lastFailedVoiceBytes = null
        _canRetryVoiceTranscribe.value = false
    }

    fun dismissQuickVoice() {
        _quickVoiceState.value = QuickVoiceState.Idle
        lastFailedQuickVoiceBytes = null
        lastFailedQuickVoiceTranscript = null
    }

    fun showQuickVoiceError(message: String) {
        _quickVoiceState.value = QuickVoiceState.Error(message, canRetry = false)
    }

    fun runQuickVoiceCommand(file: File) {
        if (_quickVoiceState.value is QuickVoiceState.Transcribing ||
            _quickVoiceState.value is QuickVoiceState.Applying
        ) return
        ensureApiKeyReadyError()?.let { err ->
            runCatching { file.delete() }
            _quickVoiceState.value = QuickVoiceState.Error(err, canRetry = false)
            return
        }
        lastFailedQuickVoiceBytes = null
        lastFailedQuickVoiceTranscript = null
        _quickVoiceState.value = QuickVoiceState.Transcribing
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                try {
                    if (file.exists()) file.readBytes() else ByteArray(0)
                } finally {
                    runCatching { file.delete() }
                }
            }
            if (bytes.isEmpty()) {
                _quickVoiceState.value = QuickVoiceState.Error(
                    "Recording was empty. Try speaking closer to the mic.",
                    canRetry = false,
                )
                return@launch
            }
            executeQuickVoice(audioBytes = bytes, preTranscribed = null, appendUserMessage = true)
        }
    }

    fun retryQuickVoice() {
        if (_quickVoiceState.value is QuickVoiceState.Transcribing ||
            _quickVoiceState.value is QuickVoiceState.Applying
        ) return
        ensureApiKeyReadyError()?.let { err ->
            _quickVoiceState.value = QuickVoiceState.Error(err, canRetry = hasQuickVoiceRetryData())
            return
        }
        val savedTranscript = lastFailedQuickVoiceTranscript
        val savedBytes = lastFailedQuickVoiceBytes
        if (savedTranscript == null && savedBytes == null) return
        viewModelScope.launch {
            if (savedTranscript != null) {
                executeQuickVoice(audioBytes = null, preTranscribed = savedTranscript, appendUserMessage = false)
            } else if (savedBytes != null) {
                executeQuickVoice(audioBytes = savedBytes, preTranscribed = null, appendUserMessage = true)
            }
        }
    }

    private fun hasQuickVoiceRetryData(): Boolean =
        lastFailedQuickVoiceTranscript != null || lastFailedQuickVoiceBytes != null

    private suspend fun executeQuickVoice(
        audioBytes: ByteArray?,
        preTranscribed: String?,
        appendUserMessage: Boolean,
    ) {
        try {
            val transcript = if (preTranscribed != null) {
                preTranscribed
            } else {
                val bytes = audioBytes ?: return
                lastFailedQuickVoiceBytes = bytes
                _quickVoiceState.value = QuickVoiceState.Transcribing
                val result = engine.transcribeAudio(bytes, mimeType = "audio/mp4")
                if (result.isBlank()) {
                    lastFailedQuickVoiceBytes = null
                    _quickVoiceState.value = QuickVoiceState.Error(
                        "No clear speech detected. Try again.",
                        canRetry = false,
                    )
                    return
                }
                lastFailedQuickVoiceBytes = null
                result
            }

            lastFailedQuickVoiceTranscript = transcript
            lastFailedPrompt = transcript
            lastFailedImageUri = null
            _quickVoiceState.value = QuickVoiceState.Applying(transcript)
            val historySnapshot = _messages.value
            if (appendUserMessage) {
                _messages.update {
                    it + AssistantMessage(
                        id = UUID.randomUUID().toString(),
                        role = MessageRole.USER,
                        text = transcript,
                    )
                }
            }

            val tasks = repository.allTasksWithDetails.first()
            val lists = repository.allLists.first()
            val settings = settingsRepo.getSettings()
            val focusPresets = app.dao.getFocusPresetsSync()
            val since60d = System.currentTimeMillis() - 60L * 24L * 60L * 60L * 1000L
            val focusHistory = app.dao.getFocusSessionRecordsSince(since60d)
            val preSnapshot = AiUndoSnapshot(tasks = tasks, lists = lists, settings = settings)
            val turn = engine.runTurn(
                userPrompt = transcript,
                imageUri = null,
                recentMessages = historySnapshot,
                tasks = tasks,
                lists = lists,
                settings = settings,
                focusPresets = focusPresets,
                focusHistory = focusHistory,
                onProgressText = { hint ->
                    _quickVoiceState.value = QuickVoiceState.Applying(transcript, hint)
                },
            )

            val applied = mutableListOf<AppliedActionBadge>()
            val queued = mutableListOf<PendingConfirmation>()
            val messageId = UUID.randomUUID().toString()
            for (warning in turn.parseWarnings) {
                applied.add(AppliedActionBadge(label = warning, succeeded = false))
            }
            for (action in turn.actions) {
                if (action.isDestructive) {
                    queued.add(
                        PendingConfirmation(
                            id = UUID.randomUUID().toString(),
                            messageId = messageId,
                            action = action,
                        )
                    )
                } else {
                    applied.add(executeAction(action, settings))
                }
            }
            commitUndoIfChanged(preSnapshot)
            if (queued.isNotEmpty()) {
                _pendingConfirmations.update { it + queued }
            }
            val finalReply = reconcileReplyWithOutcomes(
                rawReply = turn.reply,
                appliedBadges = applied,
                pendingConfirmCount = queued.size,
                hasClarification = turn.clarification != null,
            )
            _messages.update {
                it + AssistantMessage(
                    id = messageId,
                    role = MessageRole.ASSISTANT,
                    text = finalReply,
                    appliedActions = applied,
                    clarification = turn.clarification,
                    webSources = turn.webSources,
                    searchError = turn.searchError,
                    pendingCount = queued.size,
                )
            }
            lastFailedQuickVoiceBytes = null
            lastFailedQuickVoiceTranscript = null
            lastFailedPrompt = null
            _quickVoiceState.value = QuickVoiceState.Done(
                reply = finalReply,
                badges = applied,
                pendingConfirmationId = queued.firstOrNull()?.id,
                messageId = messageId,
                clarification = turn.clarification,
                webSources = turn.webSources,
                searchError = turn.searchError,
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Quick voice command timed out", e)
            _quickVoiceState.value = QuickVoiceState.Error(
                "Request timed out. Tap Retry to send it again.",
                canRetry = hasQuickVoiceRetryData(),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Quick voice command failed", e)
            com.example.util.VigilDiagnostics.error(TAG, "Quick voice failed", e)
            _quickVoiceState.value = QuickVoiceState.Error(
                message = formatAssistantError(e, "Couldn't process voice command."),
                canRetry = hasQuickVoiceRetryData(),
            )
        }
    }

    fun transcribeVoiceFile(file: File) {
        if (_isTranscribing.value) return
        ensureApiKeyReadyError()?.let { err ->
            runCatching { file.delete() }
            _voiceError.value = err
            _canRetryVoiceTranscribe.value = false
            return
        }
        _voiceError.value = null
        lastFailedVoiceBytes = null
        _canRetryVoiceTranscribe.value = false
        _isTranscribing.value = true
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                try {
                    if (file.exists()) file.readBytes() else ByteArray(0)
                } finally {
                    runCatching { file.delete() }
                }
            }
            if (bytes.isEmpty()) {
                _voiceError.value = "Recording was empty. Try speaking closer to the mic."
                _isTranscribing.value = false
                return@launch
            }
            runVoiceTranscription(bytes)
        }
    }

    fun retryVoiceTranscription() {
        if (_isTranscribing.value) return
        val bytes = lastFailedVoiceBytes ?: return
        ensureApiKeyReadyError()?.let { err ->
            _voiceError.value = err
            return
        }
        _voiceError.value = null
        _isTranscribing.value = true
        viewModelScope.launch {
            runVoiceTranscription(bytes)
        }
    }

    private suspend fun runVoiceTranscription(bytes: ByteArray) {
        try {
            lastFailedVoiceBytes = bytes
            val transcript = engine.transcribeAudio(bytes, mimeType = "audio/mp4")
            if (transcript.isBlank()) {
                lastFailedVoiceBytes = null
                _canRetryVoiceTranscribe.value = false
                _voiceError.value = "No clear speech detected. Please try again."
            } else {
                lastFailedVoiceBytes = null
                _canRetryVoiceTranscribe.value = false
                _transcribedDraft.value = transcript
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Voice transcription timed out", e)
            _canRetryVoiceTranscribe.value = true
            _voiceError.value = "Transcription timed out. Tap Retry to try again."
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Voice transcription failed", e)
            com.example.util.VigilDiagnostics.error(TAG, "Voice transcribe failed", e)
            _canRetryVoiceTranscribe.value = true
            _voiceError.value = formatAssistantError(e, "Couldn't transcribe audio right now.")
        } finally {
            _isTranscribing.value = false
        }
    }

    fun clearConversation() {
        _messages.value = emptyList()
        _pendingConfirmations.value = emptyList()
        _status.value = AssistantStatus.Idle
        _attachedImageUri.value = null
        lastFailedPrompt = null
        lastFailedImageUri = null
        lastFailedVoiceBytes = null
        _canRetryVoiceTranscribe.value = false
        lastActionSnapshot = null
        _canUndo.value = false
        viewModelScope.launch { AiChatHistoryStore.clear(app) }
    }

    fun retryLast() {
        if (_status.value is AssistantStatus.Thinking || _status.value is AssistantStatus.Applying) return
        val currentList = _messages.value
        val fallbackPrompt = currentList.lastOrNull { it.role == MessageRole.USER }?.text
        val prompt = (lastFailedPrompt ?: fallbackPrompt)?.trim() ?: return
        val img = lastFailedImageUri
        // Drop trailing error bubble and reuse the matching trailing user bubble to avoid duplicates.
        val withoutTrailingError = if (currentList.lastOrNull()?.role == MessageRole.ERROR) {
            currentList.dropLast(1)
        } else {
            currentList
        }
        val reuseTrailingUser = withoutTrailingError.lastOrNull()?.role == MessageRole.USER &&
            withoutTrailingError.lastOrNull()?.text?.trim() == prompt
        if (withoutTrailingError !== currentList) {
            _messages.value = withoutTrailingError
        }
        sendPrompt(prompt, overrideImageUri = img, appendUserMessage = !reuseTrailingUser)
    }

    fun sendPrompt(
        rawPrompt: String,
        overrideImageUri: Uri? = null,
        appendUserMessage: Boolean = true,
    ) {
        if (_status.value is AssistantStatus.Thinking || _status.value is AssistantStatus.Applying) return
        val imageUri = overrideImageUri ?: _attachedImageUri.value
        val prompt = rawPrompt.trim()
        if (prompt.isBlank() && imageUri == null) return

        val displayPrompt = prompt.ifBlank { "Analyze this screenshot and add the relevant tasks." }
        val historySnapshot = if (appendUserMessage) {
            val userMsg = AssistantMessage(
                id = UUID.randomUUID().toString(),
                role = MessageRole.USER,
                text = displayPrompt,
                attachedImageUri = imageUri,
            )
            val prev = _messages.value
            _messages.update { it + userMsg }
            prev
        } else {
            // Pass the history BEFORE the reused trailing user bubble so the model sees proper context.
            _messages.value.dropLastWhile { it.role == MessageRole.USER || it.role == MessageRole.ERROR }
        }
        _attachedImageUri.value = null
        lastFailedPrompt = prompt
        lastFailedImageUri = imageUri

        ensureApiKeyReadyError()?.let { err ->
            appendError(err)
            return
        }

        _statusHint.value = if (imageUri != null) "Reading screenshot..." else "Thinking..."
        _status.value = AssistantStatus.Thinking

        viewModelScope.launch {
            try {
                val tasks = repository.allTasksWithDetails.first()
                val lists = repository.allLists.first()
                val settings = settingsRepo.getSettings()
                val focusPresets = app.dao.getFocusPresetsSync()
                val since60d = System.currentTimeMillis() - 60L * 24L * 60L * 60L * 1000L
                val focusHistory = app.dao.getFocusSessionRecordsSince(since60d)

                val preSnapshot = AiUndoSnapshot(tasks = tasks, lists = lists, settings = settings)
                val turn = engine.runTurn(
                    userPrompt = prompt,
                    imageUri = imageUri,
                    recentMessages = historySnapshot,
                    tasks = tasks,
                    lists = lists,
                    settings = settings,
                    focusPresets = focusPresets,
                    focusHistory = focusHistory,
                    onProgressText = { hint -> _statusHint.value = hint },
                )

                _status.value = AssistantStatus.Applying
                _statusHint.value = "Applying changes..."

                val applied = mutableListOf<AppliedActionBadge>()
                val queued = mutableListOf<PendingConfirmation>()
                val messageId = UUID.randomUUID().toString()

                for (warning in turn.parseWarnings) {
                    applied.add(AppliedActionBadge(label = warning, succeeded = false))
                }
                for (action in turn.actions) {
                    if (action.isDestructive) {
                        queued.add(
                            PendingConfirmation(
                                id = UUID.randomUUID().toString(),
                                messageId = messageId,
                                action = action,
                            )
                        )
                    } else {
                        applied.add(executeAction(action, settings))
                    }
                }

                commitUndoIfChanged(preSnapshot)

                if (queued.isNotEmpty()) {
                    _pendingConfirmations.update { it + queued }
                }
                val finalReply = reconcileReplyWithOutcomes(
                    rawReply = turn.reply,
                    appliedBadges = applied,
                    pendingConfirmCount = queued.size,
                    hasClarification = turn.clarification != null,
                )

                _messages.update {
                    it + AssistantMessage(
                        id = messageId,
                        role = MessageRole.ASSISTANT,
                        text = finalReply,
                        appliedActions = applied,
                        clarification = turn.clarification,
                        webSources = turn.webSources,
                        searchError = turn.searchError,
                        pendingCount = queued.size,
                    )
                }
                _status.value = AssistantStatus.Idle
                lastFailedPrompt = null
                lastFailedImageUri = null
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Assistant request timed out after fallback", e)
                val msg = "Request timed out. Check your connection and try again."
                appendError(msg)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Assistant call failed", e)
                com.example.util.VigilDiagnostics.error(TAG, "Assistant call failed", e)
                val friendly = formatAssistantError(e, "Couldn't reach Gemini right now. Please try again.")
                appendError(friendly)
            }
        }
    }

    fun answerClarification(messageId: String, option: ClarificationOption) {
        if (_status.value is AssistantStatus.Thinking || _status.value is AssistantStatus.Applying) return
        _messages.update { list ->
            list.map { msg ->
                if (msg.id == messageId && msg.clarification != null && msg.clarification.selectedValue == null) {
                    msg.copy(clarification = msg.clarification.copy(selectedValue = option.value))
                } else {
                    msg
                }
            }
        }
        dismissQuickVoice()
        sendPrompt(option.value)
    }

    fun skipClarification(messageId: String) {
        if (_status.value is AssistantStatus.Thinking || _status.value is AssistantStatus.Applying) return
        _messages.update { list ->
            list.map { msg ->
                if (msg.id == messageId && msg.clarification != null && msg.clarification.selectedValue == null) {
                    msg.copy(clarification = msg.clarification.copy(selectedValue = "__skip__"))
                } else {
                    msg
                }
            }
        }
        dismissQuickVoice()
        sendPrompt("Go ahead and use your best judgment.")
    }

    fun confirmPendingAction(confirmationId: String) {
        val target = _pendingConfirmations.value.firstOrNull { it.id == confirmationId } ?: return
        _pendingConfirmations.update { list -> list.filterNot { it.id == confirmationId } }
        viewModelScope.launch {
            val preSnapshot = captureUndoSnapshot()
            val badge = executeAction(target.action, preSnapshot.settings)
            commitUndoIfChanged(preSnapshot)
            _messages.update { list ->
                list.map { msg ->
                    if (msg.id == target.messageId) {
                        msg.copy(
                            appliedActions = msg.appliedActions + badge,
                            pendingCount = (msg.pendingCount - 1).coerceAtLeast(0),
                        )
                    } else msg
                }
            }
        }
    }

    fun dismissPendingAction(confirmationId: String) {
        val target = _pendingConfirmations.value.firstOrNull { it.id == confirmationId } ?: return
        _pendingConfirmations.update { list -> list.filterNot { it.id == confirmationId } }
        _messages.update { list ->
            list.map { msg ->
                if (msg.id == target.messageId) {
                    msg.copy(
                        appliedActions = msg.appliedActions + AppliedActionBadge(
                            label = "Skipped: ${target.action.summary}",
                            succeeded = false,
                        ),
                        pendingCount = (msg.pendingCount - 1).coerceAtLeast(0),
                    )
                } else msg
            }
        }
    }

    private fun appendError(message: String) {
        _messages.update {
            it + AssistantMessage(
                id = UUID.randomUUID().toString(),
                role = MessageRole.ERROR,
                text = message,
            )
        }
        _status.value = AssistantStatus.Error(message)
    }

    private suspend fun executeAction(
        action: AssistantAction,
        settings: AlarmSettings,
    ): AppliedActionBadge {
        return try {
            when (action) {
                is AssistantAction.CreateTask -> {
                    val listId = resolveOrCreateListId(action.listName)
                    val (dueMillis, resolvedExact) = resolveSchedule(
                        dueInMinutes = action.dueInMinutes,
                        dueIso = action.dueIso,
                        hasExactTime = action.hasExactTime,
                    )
                    if (dueMillis == null && (!action.dueIso.isNullOrBlank() || action.dueInMinutes != null)) {
                        VigilDiagnostics.warn(TAG, "CreateTask due lost: dueInMin=${action.dueInMinutes} dueIso=${action.dueIso}")
                    } else {
                        VigilDiagnostics.log(TAG, "CreateTask saved: hasDue=${dueMillis != null} exact=$resolvedExact")
                    }
                    val nowMillis = System.currentTimeMillis()
                    val parsedExp = if (action.isNagging && action.expirationIso != null) {
                        resolveSchedule(
                            dueInMinutes = null,
                            dueIso = action.expirationIso,
                            hasExactTime = action.expirationIso.contains("T") || action.expirationIso.contains(":") || action.expirationIso.contains(" "),
                        ).first ?: run {
                            VigilDiagnostics.warn(TAG, "CreateTask unparsed expirationIso=${action.expirationIso}")
                            return AppliedActionBadge("Couldn't read expiration for \"${action.title}\"", false)
                        }
                    } else null

                    val hasStartInput = action.isNagging && (action.windowStartInMinutes != null || !action.windowStartIso.isNullOrBlank())
                    val parsedWindowStart = if (hasStartInput) {
                        resolveWindowStartMillis(
                            startInMinutes = action.windowStartInMinutes,
                            startIso = action.windowStartIso,
                            expMillis = parsedExp ?: dueMillis,
                            nowMillis = nowMillis,
                        ) ?: run {
                            VigilDiagnostics.warn(TAG, "CreateTask unparsed windowStartIso=${action.windowStartIso} startMin=${action.windowStartInMinutes}")
                            return AppliedActionBadge("Couldn't read start time for \"${action.title}\"", false)
                        }
                    } else null

                    val resolvedCustomSteps = if (action.isNagging && action.customNagSteps.isNotEmpty()) {
                        resolveCustomNagSteps(
                            steps = action.customNagSteps,
                            nowMillis = nowMillis,
                            anchorStartMillis = parsedWindowStart,
                            anchorExpMillis = parsedExp ?: dueMillis,
                        ) ?: return AppliedActionBadge(
                            label = "Couldn't read Super Manual nag time for \"${action.title}\"",
                            succeeded = false,
                        )
                    } else emptyList()
                    val customJson = if (resolvedCustomSteps.isNotEmpty()) {
                        NagCurveHelper.serializeCustomSteps(resolvedCustomSteps)
                    } else ""

                    val effectiveWindowStart = if (action.isNagging) {
                        val candidate = parsedWindowStart
                            ?: resolvedCustomSteps.minOfOrNull { it.first }
                            ?: nowMillis
                        if (resolvedCustomSteps.isNotEmpty()) {
                            minOf(candidate, resolvedCustomSteps.minOf { it.first })
                        } else candidate
                    } else null

                    val expMillis = if (action.isNagging) {
                        val baseExp = when {
                            parsedExp != null -> parsedExp
                            action.windowDurationMinutes != null && action.windowDurationMinutes > 0 ->
                                (effectiveWindowStart ?: nowMillis) + action.windowDurationMinutes.toLong() * 60_000L
                            dueMillis != null -> dueMillis
                            resolvedCustomSteps.isNotEmpty() -> resolvedCustomSteps.maxOf { it.first } + 60_000L
                            else -> null
                        }
                        if (baseExp != null && resolvedCustomSteps.isNotEmpty() && resolvedCustomSteps.maxOf { it.first } >= baseExp) {
                            resolvedCustomSteps.maxOf { it.first } + 60_000L
                        } else baseExp
                    } else null

                    if (action.isNagging && parsedWindowStart != null && expMillis != null && parsedWindowStart >= expMillis) {
                        VigilDiagnostics.warn(TAG, "CreateTask invalid window: start=$parsedWindowStart >= exp=$expMillis")
                        return AppliedActionBadge(
                            label = "Start time (${TimeFormatters.formatDateTimeCompact(parsedWindowStart, nowMillis)}) must be before expiration (${TimeFormatters.formatDateTimeCompact(expMillis, nowMillis)}) for \"${action.title}\"",
                            succeeded = false,
                        )
                    }

                    val delivery = action.deliveryMode ?: if (action.isNagging) {
                        DeliveryMode.PERSISTENT
                    } else {
                        DeliveryMode.defaultForPriority(action.priority)
                    }
                    val soundKey = action.soundKey ?: if (delivery == DeliveryMode.FULL_SCREEN_ALARM) {
                        settings.defaultAlarmSoundKey
                    } else {
                        settings.defaultNotifSoundKey
                    }
                    val preCsv = if (action.preReminderMinutes.isNotEmpty()) {
                        action.preReminderMinutes
                            .filter { mins -> dueMillis == null || (dueMillis - mins * 60_000L) > nowMillis + 30_000L }
                            .joinToString(",")
                    } else if (dueMillis != null && resolvedExact && delivery != DeliveryMode.STANDARD) {
                        settings.defaultPreReminders
                            .filter { mins -> (dueMillis - mins * 60_000L) > nowMillis + 60_000L }
                            .joinToString(",")
                    } else ""
                    val resolvedVol = (action.alarmVolumePercent ?: 60).coerceIn(5, 100)
                    val effectiveReminder = !action.isNagging && action.isReminder
                    val effectiveRenotify = !action.isNagging && !effectiveReminder && action.isRenotifyOverdue
                    val effectiveRenotifyMins = action.renotifyIntervalMinutes.coerceIn(1, 1440)
                    val curveMode = action.naggingMode ?: NaggingMode.ACCELERATING
                    val curveSplit = if (action.nagTotalCount != null && action.nagSimpleEnd == null && action.nagPinnedEnd == null) {
                        NagCurveHelper.rescaleSplit(
                            NagCurveHelper.DEFAULT_TOTAL_COUNT,
                            NagCurveHelper.DEFAULT_SIMPLE_END,
                            NagCurveHelper.DEFAULT_PINNED_END,
                            action.nagTotalCount,
                        )
                    } else {
                        val total = action.nagTotalCount ?: NagCurveHelper.DEFAULT_TOTAL_COUNT
                        val defaultScaled = NagCurveHelper.rescaleSplit(
                            NagCurveHelper.DEFAULT_TOTAL_COUNT,
                            NagCurveHelper.DEFAULT_SIMPLE_END,
                            NagCurveHelper.DEFAULT_PINNED_END,
                            total,
                        )
                        NagCurveHelper.sanitizeSplit(
                            totalCount = total,
                            simpleEnd = action.nagSimpleEnd ?: defaultScaled.simpleEnd,
                            pinnedEnd = action.nagPinnedEnd ?: defaultScaled.pinnedEnd,
                        )
                    }
                    val entity = TaskEntity(
                        listId = listId,
                        title = action.title,
                        notes = action.notes,
                        priorityLevel = action.priority.level,
                        isStarred = action.isStarred,
                        dueTimeMillis = if (action.isNagging) null else dueMillis,
                        hasExactTime = if (action.isNagging || dueMillis == null) false else resolvedExact,
                        deliveryModeName = delivery.name,
                        preRemindersCsv = if (action.isNagging) "" else preCsv,
                        soundKey = soundKey,
                        alarmVolumePercent = resolvedVol,
                        customAlarmTimeoutSec = action.customAlarmTimeoutSec,
                        customDismissModeName = action.customDismissMode?.name,
                        recurrenceName = action.recurrence.name,
                        recurrenceIntervalDays = action.recurrenceIntervalDays.coerceIn(1, 365),
                        isNagging = action.isNagging,
                        naggingMode = curveMode.name,
                        nagWindowStartMillis = effectiveWindowStart,
                        expirationTimeMillis = expMillis,
                        nagTotalCount = curveSplit.totalCount,
                        nagSimpleEnd = curveSplit.simpleEnd,
                        nagPinnedEnd = curveSplit.pinnedEnd,
                        customNagScheduleJson = customJson,
                        nextNagAtMillis = null,
                        nagMissed = false,
                        isRenotifyOverdue = effectiveRenotify,
                        renotifyIntervalMinutes = effectiveRenotifyMins,
                        isReminder = effectiveReminder,
                        iconKey = action.iconKey,
                        iconColorHex = action.iconColorHex,
                    )
                    val subs = if (action.isNagging || effectiveReminder) {
                        emptyList()
                    } else {
                        action.subtasks.mapIndexed { idx, title ->
                            SubtaskEntity(taskId = 0L, title = title, sortOrder = idx)
                        }
                    }
                    repository.saveTask(entity, subs)
                    val resolvedStart = effectiveWindowStart
                    val whenLabel = when {
                        action.isNagging && parsedWindowStart != null && resolvedStart != null && expMillis != null -> {
                            val dur = TimeFormatters.formatIntervalFromMillis((expMillis - resolvedStart).coerceAtLeast(60_000L))
                            "Starts ${TimeFormatters.formatDateTimeCompact(resolvedStart, nowMillis)} ($dur)"
                        }
                        action.isNagging && expMillis != null ->
                            "Nagging until ${TimeFormatters.formatDateTimeCompact(expMillis, nowMillis)}"
                        action.isNagging -> "Nagging"
                        dueMillis != null -> TimeFormatters.formatDueSummary(dueMillis, resolvedExact)
                        else -> "Scheduled"
                    }
                    val prioLabel = if (effectiveReminder) "Reminder" else action.priority.name.lowercase().replaceFirstChar { it.uppercase() }
                    val deliveryLabel = when {
                        customJson.isNotBlank() -> "Super Manual (${resolvedCustomSteps.size} nags)"
                        delivery == DeliveryMode.PERSISTENT -> "Pinned"
                        delivery == DeliveryMode.FULL_SCREEN_ALARM -> "Alarm (${resolvedVol}%)"
                        else -> "Standard"
                    }
                    val repeatSuffix = if (action.isNagging && action.recurrence != RecurrenceType.NONE) {
                        " · ${action.recurrence.label}"
                    } else ""
                    val renotifySuffix = if (effectiveRenotify) " · Re-notify ${TimeFormatters.formatIntervalCompact(effectiveRenotifyMins)}" else ""
                    AppliedActionBadge(
                        label = "${if (effectiveReminder) "Reminder" else "Added"}: ${action.title} · $whenLabel · $prioLabel · $deliveryLabel$repeatSuffix$renotifySuffix",
                        succeeded = true,
                    )
                }

                is AssistantAction.UpdateTask -> {
                    val existing = resolveTaskDetails(action.taskId, action.fallbackTitle)
                        ?: return AppliedActionBadge(
                            "Couldn't find task ${action.fallbackTitle?.let { "\"$it\"" } ?: "#${action.taskId}"}",
                            false,
                        )
                    val old = existing.task
                    val newListId = if (!action.listName.isNullOrBlank()) {
                        resolveOrCreateListId(action.listName)
                    } else old.listId
                    val hasDueInput = action.dueInMinutes != null || action.dueIso != null
                    val parsedDuePair: Pair<Long?, Boolean>? = if (hasDueInput) {
                        val res = resolveSchedule(
                            dueInMinutes = action.dueInMinutes,
                            dueIso = action.dueIso,
                            hasExactTime = action.hasExactTime ?: (action.dueInMinutes != null || action.dueIso?.contains("T") == true || action.dueIso?.contains(":") == true),
                        )
                        if (res.first == null) {
                            VigilDiagnostics.warn(TAG, "UpdateTask unparsed due: id=${old.id} dueIso=${action.dueIso} dueInMin=${action.dueInMinutes}")
                            return AppliedActionBadge("Couldn't read new date/time for \"${old.title}\"", false)
                        }
                        res
                    } else null
                    val (newDueMillis, newExact) = when {
                        action.clearDueDate -> null to false
                        parsedDuePair != null -> parsedDuePair
                        else -> old.dueTimeMillis to old.hasExactTime
                    }
                    val nowMillis = System.currentTimeMillis()
                    val hasManualPatchOps = action.addCustomNagSteps.isNotEmpty() ||
                        action.updateCustomNagSteps.isNotEmpty() ||
                        action.removeCustomNagIndices.isNotEmpty()
                    val hasCustomInput = !action.clearCustomNagSchedule && (action.customNagSteps != null || hasManualPatchOps)
                    val nextNagging = action.isNagging ?: if (hasCustomInput) true else old.isNagging
                    val convertedToNagging = !old.isNagging && nextNagging
                    val nextReminder = if (nextNagging) false else (action.isReminder ?: old.isReminder)
                    val requestedSubtaskEdit = action.subtasks != null ||
                        action.addSubtasks.isNotEmpty() ||
                        action.completeSubtasks.isNotEmpty() ||
                        action.reopenSubtasks.isNotEmpty()
                    if ((nextNagging || nextReminder) && requestedSubtaskEdit && !convertedToNagging && action.isReminder == null) {
                        val kindName = if (nextNagging) "nagging tasks" else "reminders"
                        return AppliedActionBadge("Subtasks aren't supported on $kindName (\"${old.title}\")", false)
                    }

                    val nextDelivery = when {
                        action.deliveryMode != null -> action.deliveryMode.name
                        convertedToNagging && old.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM -> DeliveryMode.PERSISTENT.name
                        else -> old.deliveryModeName
                    }

                    val hasExplicitCurveEdit = action.naggingMode != null ||
                        action.nagTotalCount != null ||
                        action.nagSimpleEnd != null ||
                        action.nagPinnedEnd != null
                    val clearCustom = action.clearCustomNagSchedule || (hasExplicitCurveEdit && action.customNagSteps == null && !hasManualPatchOps)

                    val parsedExp = if (nextNagging && action.expirationIso != null) {
                        resolveSchedule(
                            dueInMinutes = null,
                            dueIso = action.expirationIso,
                            hasExactTime = action.expirationIso.contains("T") || action.expirationIso.contains(":") || action.expirationIso.contains(" "),
                        ).first ?: run {
                            VigilDiagnostics.warn(TAG, "UpdateTask unparsed expirationIso=${action.expirationIso}")
                            return AppliedActionBadge("Couldn't read expiration for \"${old.title}\"", false)
                        }
                    } else null

                    val oldStart = old.nagWindowStartMillis
                    val oldExp = old.expirationTimeMillis ?: if (convertedToNagging) old.dueTimeMillis else null
                    val oldDurationMs = if (old.isNagging && oldStart != null && oldExp != null && oldExp > oldStart) {
                        (oldExp - oldStart).coerceAtLeast(60_000L)
                    } else null

                    val dueBasedTargetMillis = if (nextNagging && parsedDuePair != null) parsedDuePair.first else null
                    val expHintForStart = parsedExp ?: dueBasedTargetMillis ?: oldExp

                    val hasStartInput = nextNagging && (action.windowStartInMinutes != null || !action.windowStartIso.isNullOrBlank())
                    val parsedWindowStart = if (hasStartInput) {
                        resolveWindowStartMillis(
                            startInMinutes = action.windowStartInMinutes,
                            startIso = action.windowStartIso,
                            expMillis = expHintForStart,
                            nowMillis = nowMillis,
                        ) ?: run {
                            VigilDiagnostics.warn(TAG, "UpdateTask unparsed windowStartIso=${action.windowStartIso} startMin=${action.windowStartInMinutes}")
                            return AppliedActionBadge("Couldn't read window start for \"${old.title}\"", false)
                        }
                    } else null

                    val nextWindowStartRaw: Long?
                    val nextExpMillisRaw: Long?
                    val windowShiftDeltaMs: Long?
                    when {
                        !nextNagging -> {
                            nextWindowStartRaw = null
                            nextExpMillisRaw = null
                            windowShiftDeltaMs = null
                        }
                        action.clearWindowStart -> {
                            nextWindowStartRaw = nowMillis
                            nextExpMillisRaw = when {
                                action.windowDurationMinutes != null && action.windowDurationMinutes > 0 ->
                                    nowMillis + action.windowDurationMinutes.toLong() * 60_000L
                                parsedExp != null -> parsedExp
                                else -> oldExp
                            }
                            windowShiftDeltaMs = null
                        }
                        parsedWindowStart != null && parsedExp != null -> {
                            nextWindowStartRaw = parsedWindowStart
                            nextExpMillisRaw = parsedExp
                            windowShiftDeltaMs = null
                        }
                        parsedWindowStart != null && dueBasedTargetMillis != null -> {
                            nextWindowStartRaw = parsedWindowStart
                            nextExpMillisRaw = dueBasedTargetMillis
                            windowShiftDeltaMs = null
                        }
                        parsedWindowStart != null -> {
                            nextWindowStartRaw = parsedWindowStart
                            nextExpMillisRaw = when {
                                action.windowDurationMinutes != null && action.windowDurationMinutes > 0 ->
                                    parsedWindowStart + action.windowDurationMinutes.toLong() * 60_000L
                                oldExp != null -> oldExp
                                else -> null
                            }
                            windowShiftDeltaMs = null
                        }
                        parsedExp != null -> {
                            val delta = if (oldExp != null) parsedExp - oldExp else null
                            nextExpMillisRaw = parsedExp
                            nextWindowStartRaw = when {
                                action.windowDurationMinutes != null && action.windowDurationMinutes > 0 ->
                                    parsedExp - action.windowDurationMinutes.toLong() * 60_000L
                                oldStart != null && oldStart < parsedExp -> oldStart
                                oldStart != null && delta != null -> oldStart + delta
                                oldStart != null -> oldStart
                                else -> nowMillis
                            }
                            windowShiftDeltaMs = if (nextWindowStartRaw != oldStart && delta != null) delta else null
                        }
                        dueBasedTargetMillis != null -> {
                            val delta = when {
                                oldExp != null -> dueBasedTargetMillis - oldExp
                                oldStart != null -> dueBasedTargetMillis - oldStart
                                else -> null
                            }
                            nextExpMillisRaw = dueBasedTargetMillis
                            nextWindowStartRaw = when {
                                action.windowDurationMinutes != null && action.windowDurationMinutes > 0 ->
                                    dueBasedTargetMillis - action.windowDurationMinutes.toLong() * 60_000L
                                oldStart != null && delta != null -> oldStart + delta
                                oldStart != null && oldStart < dueBasedTargetMillis -> oldStart
                                else -> (dueBasedTargetMillis - (oldDurationMs ?: 24L * 3_600_000L)).coerceAtLeast(nowMillis)
                            }
                            windowShiftDeltaMs = delta
                        }
                        action.windowDurationMinutes != null && action.windowDurationMinutes > 0 -> {
                            val baseStart = oldStart ?: nowMillis
                            nextWindowStartRaw = baseStart
                            nextExpMillisRaw = baseStart + action.windowDurationMinutes.toLong() * 60_000L
                            windowShiftDeltaMs = null
                        }
                        else -> {
                            nextWindowStartRaw = if (old.isNagging && oldStart != null) oldStart else nowMillis
                            nextExpMillisRaw = oldExp
                            windowShiftDeltaMs = null
                        }
                    }

                    val anchorStartForSteps = nextWindowStartRaw ?: oldStart ?: nowMillis
                    val anchorExpForSteps = nextExpMillisRaw ?: oldExp
                    val resolvedCustomSteps: List<Pair<Long, DeliveryMode>>? = if (nextNagging && !clearCustom && (action.customNagSteps != null || hasManualPatchOps)) {
                        val initialSteps: MutableList<Pair<Long, DeliveryMode>> = when {
                            action.customNagSteps != null -> {
                                resolveCustomNagSteps(
                                    steps = action.customNagSteps,
                                    nowMillis = nowMillis,
                                    anchorStartMillis = parsedWindowStart ?: oldStart,
                                    anchorExpMillis = parsedExp ?: oldExp,
                                )?.toMutableList() ?: return AppliedActionBadge(
                                    label = "Couldn't read Super Manual nag time for \"${old.title}\"",
                                    succeeded = false,
                                )
                            }
                            old.customNagScheduleJson.isNotBlank() -> {
                                NagCurveHelper.parseCustomSteps(old.customNagScheduleJson)
                                    .map { it.triggerAtMillis to it.deliveryMode }
                                    .toMutableList()
                            }
                            old.isNagging -> {
                                val expForCurve = oldExp ?: ((oldStart ?: old.createdAt) + 24L * 3_600_000L)
                                val startForCurve = (oldStart ?: old.createdAt).coerceAtMost(expForCurve - 10_000L)
                                NagCurveHelper.buildSchedule(
                                    startMillis = startForCurve,
                                    expirationMillis = expForCurve,
                                    totalCount = old.nagTotalCount,
                                    simpleEnd = old.nagSimpleEnd,
                                    pinnedEnd = old.nagPinnedEnd,
                                    mode = NaggingMode.fromName(old.naggingMode),
                                    quietHoursEnabled = settings.nagQuietHoursEnabled,
                                    quietStartHour = settings.nagQuietStartHour,
                                    quietEndHour = settings.nagQuietEndHour,
                                ).map { it.triggerAtMillis to it.deliveryMode }.toMutableList()
                            }
                            else -> mutableListOf()
                        }

                        if (windowShiftDeltaMs != null && windowShiftDeltaMs != 0L && action.customNagSteps == null && old.isNagging) {
                            for (i in initialSteps.indices) {
                                initialSteps[i] = (initialSteps[i].first + windowShiftDeltaMs) to initialSteps[i].second
                            }
                        }

                        val patchResult = applyCustomNagPatches(
                            baseSteps = initialSteps,
                            updates = action.updateCustomNagSteps,
                            removals = action.removeCustomNagIndices,
                            additions = action.addCustomNagSteps,
                            nowMillis = nowMillis,
                            anchorStartMillis = anchorStartForSteps,
                            anchorExpMillis = anchorExpForSteps,
                            taskTitle = old.title,
                        )
                        when (patchResult) {
                            is CustomNagMergeResult.Error -> return AppliedActionBadge(patchResult.message, succeeded = false)
                            is CustomNagMergeResult.Success -> patchResult.steps
                        }
                    } else null

                    val nextWindowStart = when {
                        !nextNagging -> null
                        !resolvedCustomSteps.isNullOrEmpty() -> {
                            val firstStepTs = resolvedCustomSteps.first().first
                            val base = nextWindowStartRaw ?: firstStepTs
                            minOf(base, firstStepTs)
                        }
                        else -> nextWindowStartRaw
                    }
                    val nextExpMillis = when {
                        !nextNagging -> null
                        !resolvedCustomSteps.isNullOrEmpty() -> {
                            val lastStepTs = resolvedCustomSteps.last().first
                            val base = nextExpMillisRaw ?: (lastStepTs + 60_000L)
                            if (lastStepTs >= base) lastStepTs + 60_000L else base
                        }
                        else -> nextExpMillisRaw
                    }

                    if (nextNagging && nextWindowStart != null && nextExpMillis != null && nextWindowStart >= nextExpMillis) {
                        VigilDiagnostics.warn(TAG, "UpdateTask invalid window: start=$nextWindowStart >= exp=$nextExpMillis")
                        return AppliedActionBadge(
                            label = "Start time (${TimeFormatters.formatDateTimeCompact(nextWindowStart, nowMillis)}) must be before expiration (${TimeFormatters.formatDateTimeCompact(nextExpMillis, nowMillis)}) for \"${old.title}\"",
                            succeeded = false,
                        )
                    }

                    val nextCustomJson = when {
                        !nextNagging || clearCustom -> ""
                        resolvedCustomSteps != null -> NagCurveHelper.serializeCustomSteps(resolvedCustomSteps)
                        old.customNagScheduleJson.isNotBlank() && windowShiftDeltaMs != null && windowShiftDeltaMs != 0L ->
                            shiftCustomNagScheduleJson(old.customNagScheduleJson, windowShiftDeltaMs)
                        else -> old.customNagScheduleJson
                    }
                    val customCountAfter = NagCurveHelper.parseCustomSteps(nextCustomJson).size

                    val nextNagMode = action.naggingMode?.name ?: old.naggingMode
                    val nextCurveSplit = if (action.nagTotalCount != null && action.nagSimpleEnd == null && action.nagPinnedEnd == null) {
                        NagCurveHelper.rescaleSplit(
                            old.nagTotalCount,
                            old.nagSimpleEnd,
                            old.nagPinnedEnd,
                            action.nagTotalCount,
                        )
                    } else {
                        NagCurveHelper.sanitizeSplit(
                            totalCount = action.nagTotalCount ?: old.nagTotalCount,
                            simpleEnd = action.nagSimpleEnd ?: old.nagSimpleEnd,
                            pinnedEnd = action.nagPinnedEnd ?: old.nagPinnedEnd,
                        )
                    }

                    val nextRecurrence = action.recurrence ?: old.recurrence
                    val nextIntervalDays = (action.recurrenceIntervalDays ?: old.recurrenceIntervalDays).coerceIn(1, 365)
                    val nextNagMissed = if (nextNagging && (nextExpMillis == null || nextExpMillis > nowMillis)) false else old.nagMissed
                    val nagScheduleChanged = !old.isNagging ||
                        nextWindowStart != old.nagWindowStartMillis ||
                        nextExpMillis != old.expirationTimeMillis ||
                        nextRecurrence != old.recurrence ||
                        nextIntervalDays != old.recurrenceIntervalDays ||
                        nextNagMode != old.naggingMode ||
                        nextCurveSplit.totalCount != old.nagTotalCount ||
                        nextCurveSplit.simpleEnd != old.nagSimpleEnd ||
                        nextCurveSplit.pinnedEnd != old.nagPinnedEnd ||
                        nextNagMissed != old.nagMissed ||
                        nextCustomJson != old.customNagScheduleJson
                    val nextNagAt = when {
                        !nextNagging || nextNagMissed -> null
                        nagScheduleChanged -> TimeFormatters.computeNextNagTriggerMillis(
                            nowMillis = nowMillis,
                            windowStartMillis = nextWindowStart,
                            expirationTimeMillis = nextExpMillis,
                            recurrence = nextRecurrence,
                            recurrenceIntervalDays = nextIntervalDays,
                        )
                        else -> old.nextNagAtMillis
                    }
                    val nextRenotify = if (nextNagging || nextReminder) false else (action.isRenotifyOverdue ?: old.isRenotifyOverdue)
                    val nextRenotifyMins = (action.renotifyIntervalMinutes ?: old.renotifyIntervalMinutes).coerceIn(1, 1440)
                    val resolvedIconKey = action.iconKey ?: old.iconKey
                    val resolvedIconColorHex = action.iconColorHex
                        ?: old.iconColorHex
                        ?: action.iconKey?.let { com.example.data.local.TaskIconCatalog.byKey(it)?.suggestedColorHex }
                    val resolvedSoundKey = action.soundKey ?: old.soundKey

                    var nextSubtasks = existing.subtasks
                    if (!nextNagging && !nextReminder) {
                        if (action.subtasks != null) {
                            val prevByTitle = existing.subtasks.associateBy { it.title.trim().lowercase(Locale.US) }
                            nextSubtasks = action.subtasks.mapIndexed { idx, sTitle ->
                                val cleanTitle = sTitle.trim()
                                SubtaskEntity(
                                    taskId = old.id,
                                    title = cleanTitle,
                                    isCompleted = prevByTitle[cleanTitle.lowercase(Locale.US)]?.isCompleted ?: false,
                                    sortOrder = idx,
                                )
                            }
                        }
                        if (action.addSubtasks.isNotEmpty()) {
                            val current = nextSubtasks.toMutableList()
                            action.addSubtasks.forEach { rawAdd ->
                                val cleanAdd = rawAdd.trim()
                                if (cleanAdd.isNotEmpty() && current.none { it.title.equals(cleanAdd, ignoreCase = true) }) {
                                    current.add(
                                        SubtaskEntity(
                                            taskId = old.id,
                                            title = cleanAdd,
                                            isCompleted = false,
                                            sortOrder = current.size,
                                        )
                                    )
                                }
                            }
                            nextSubtasks = current
                        }
                        if (action.completeSubtasks.isNotEmpty()) {
                            nextSubtasks = applySubtaskToggle(nextSubtasks, action.completeSubtasks, markCompleted = true)
                        }
                        if (action.reopenSubtasks.isNotEmpty()) {
                            nextSubtasks = applySubtaskToggle(nextSubtasks, action.reopenSubtasks, markCompleted = false)
                        }
                    } else {
                        nextSubtasks = emptyList()
                    }
                    val subtasksChanged = nextSubtasks != existing.subtasks

                    val updated = old.copy(
                        listId = newListId,
                        title = action.title ?: old.title,
                        notes = action.notes ?: old.notes,
                        dueTimeMillis = if (nextNagging) null else newDueMillis,
                        hasExactTime = if (nextNagging || newDueMillis == null) false else newExact,
                        snoozedUntilMillis = if (nextNagging || action.clearDueDate || hasDueInput) null else old.snoozedUntilMillis,
                        snoozeCount = if (nextNagging || action.clearDueDate || hasDueInput) 0 else old.snoozeCount,
                        priorityLevel = action.priority?.level ?: old.priorityLevel,
                        deliveryModeName = nextDelivery,
                        preRemindersCsv = if (nextNagging) "" else (action.preReminderMinutes?.joinToString(",") ?: old.preRemindersCsv),
                        soundKey = resolvedSoundKey,
                        customSoundUri = if (action.soundKey != null) null else old.customSoundUri,
                        customSoundLabel = if (action.soundKey != null) null else old.customSoundLabel,
                        alarmVolumePercent = action.alarmVolumePercent?.coerceIn(5, 100) ?: old.alarmVolumePercent,
                        customAlarmTimeoutSec = action.customAlarmTimeoutSec ?: old.customAlarmTimeoutSec,
                        customDismissModeName = action.customDismissMode?.name ?: old.customDismissModeName,
                        recurrenceName = nextRecurrence.name,
                        recurrenceIntervalDays = nextIntervalDays,
                        isStarred = action.isStarred ?: old.isStarred,
                        isNagging = nextNagging,
                        naggingMode = nextNagMode,
                        nagWindowStartMillis = nextWindowStart,
                        expirationTimeMillis = nextExpMillis,
                        nagTotalCount = nextCurveSplit.totalCount,
                        nagSimpleEnd = nextCurveSplit.simpleEnd,
                        nagPinnedEnd = nextCurveSplit.pinnedEnd,
                        nextNagAtMillis = nextNagAt,
                        customNagScheduleJson = nextCustomJson,
                        nagMissed = nextNagMissed,
                        isRenotifyOverdue = nextRenotify,
                        renotifyIntervalMinutes = nextRenotifyMins,
                        isReminder = nextReminder,
                        iconKey = resolvedIconKey,
                        iconColorHex = resolvedIconColorHex,
                    )
                    if (updated == old && !subtasksChanged) {
                        VigilDiagnostics.warn(TAG, "UpdateTask no-op: id=${old.id} title=${old.title}")
                        return AppliedActionBadge(label = "No changes applied to \"${old.title}\"", succeeded = false)
                    }
                    repository.saveTask(updated, nextSubtasks)
                    VigilDiagnostics.log(
                        TAG,
                        "UpdateTask saved id=${updated.id} icon=${updated.iconKey.ifBlank { "-" }} color=${updated.iconColorHex?.let { com.example.data.local.TaskIconCatalog.toHexRgb(it) } ?: "-"} due=${updated.dueTimeMillis} winStart=${updated.nagWindowStartMillis} exp=${updated.expirationTimeMillis} manual=$customCountAfter subs=${nextSubtasks.size}",
                    )
                    val extras = buildList {
                        if (!updated.isNagging && (updated.dueTimeMillis != old.dueTimeMillis || updated.hasExactTime != old.hasExactTime)) {
                            add(
                                updated.dueTimeMillis?.let {
                                    TimeFormatters.formatDueSummary(it, updated.hasExactTime)
                                } ?: "Unscheduled"
                            )
                        }
                        if (updated.isNagging && (updated.expirationTimeMillis != old.expirationTimeMillis || updated.nagWindowStartMillis != old.nagWindowStartMillis)) {
                            val expText = updated.expirationTimeMillis?.let { TimeFormatters.formatDateTimeCompact(it, nowMillis) }
                            val startChanged = updated.nagWindowStartMillis != old.nagWindowStartMillis
                            val startText = updated.nagWindowStartMillis
                                ?.takeIf { startChanged || it > nowMillis + 60_000L }
                                ?.let { TimeFormatters.formatDateTimeCompact(it, nowMillis) }
                            when {
                                startText != null && expText != null -> add("$startText → $expText")
                                expText != null -> add("Until $expText")
                                startText != null -> add("Starts $startText")
                            }
                        }
                        if (nextCustomJson != old.customNagScheduleJson) {
                            if (nextCustomJson.isNotBlank()) {
                                add("Super Manual ($customCountAfter nags)")
                            } else if (old.customNagScheduleJson.isNotBlank()) {
                                add("Curve mode")
                            }
                        } else if (updated.isNagging && hasExplicitCurveEdit) {
                            add("${NaggingMode.fromName(updated.naggingMode).shortLabel} (${updated.nagTotalCount} nags)")
                        }
                        if (action.priority != null && updated.priorityLevel != old.priorityLevel) {
                            add("${updated.priority.label} priority")
                        } else if (action.priority != null) {
                            add("${updated.priority.label}")
                        }
                        if (action.deliveryMode != null) {
                            add(
                                when (updated.deliveryMode) {
                                    DeliveryMode.PERSISTENT -> "Pinned"
                                    DeliveryMode.FULL_SCREEN_ALARM -> "Alarm"
                                    DeliveryMode.STANDARD -> "Standard"
                                }
                            )
                        }
                        if (action.soundKey != null) {
                            add("Sound: ${VigilSoundCatalog.byKey(updated.soundKey).label}")
                        }
                        if (action.alarmVolumePercent != null) add("${updated.alarmVolumePercent}% vol")
                        if (action.isReminder != null && updated.isReminder != old.isReminder) {
                            add(if (updated.isReminder) "Converted to Reminder" else "Converted to Task")
                        }
                        if (action.isNagging != null && updated.isNagging != old.isNagging) {
                            add(if (updated.isNagging) "Nagging" else "Regular")
                        }
                        if (updated.isNagging && action.recurrence != null) add(updated.recurrence.label)
                        if (action.isRenotifyOverdue == true || (updated.isRenotifyOverdue && action.renotifyIntervalMinutes != null)) {
                            add("Re-notify ${TimeFormatters.formatIntervalCompact(updated.renotifyIntervalMinutes)}")
                        } else if (action.isRenotifyOverdue == false) {
                            add("Re-notify off")
                        }
                        if (subtasksChanged) {
                            add("${nextSubtasks.count { it.isCompleted }}/${nextSubtasks.size} subtasks")
                        }
                        if (action.iconKey != null && updated.iconKey.isNotBlank()) {
                            add("Icon: ${com.example.data.local.TaskIconCatalog.shortLabel(updated.iconKey)}")
                        }
                        if ((action.iconColorHex != null || (action.iconKey != null && updated.iconColorHex != old.iconColorHex)) && updated.iconColorHex != null) {
                            add(com.example.data.local.TaskIconCatalog.toHexRgb(updated.iconColorHex))
                        }
                    }.joinToString(" · ")
                    val suffix = if (extras.isNotEmpty()) " · $extras" else ""
                    AppliedActionBadge(label = "Updated: ${updated.title}$suffix", succeeded = true)
                }

                is AssistantAction.CompleteTask -> {
                    val existing = resolveTaskDetails(action.taskId, action.fallbackTitle)
                        ?: return AppliedActionBadge(
                            "Couldn't find task ${action.fallbackTitle?.let { "\"$it\"" } ?: "#${action.taskId}"}",
                            false,
                        )
                    if (existing.task.isReminder && action.completed) {
                        repository.acknowledgeReminder(existing.task.id)
                        AppliedActionBadge(label = "Acknowledged: ${existing.task.title}", succeeded = true)
                    } else {
                        repository.completeTask(existing.task.id, action.completed)
                        if (action.completed && settings.taskCompletionSoundEnabled) {
                            AlarmAudioPlayer.playCompletionChime(app, settings.taskCompletionSoundKey)
                        }
                        val verb = if (action.completed) "Completed" else "Reopened"
                        AppliedActionBadge(label = "$verb: ${existing.task.title}", succeeded = true)
                    }
                }

                is AssistantAction.RescheduleTask -> {
                    val existing = resolveTaskDetails(action.taskId, action.fallbackTitle)
                        ?: return AppliedActionBadge(
                            "Couldn't find task ${action.fallbackTitle?.let { "\"$it\"" } ?: "#${action.taskId}"}",
                            false,
                        )
                    val old = existing.task
                    val nowMillis = System.currentTimeMillis()
                    if (old.isNagging) {
                        val parsedExp = action.expirationIso?.let { iso ->
                            resolveSchedule(null, iso, iso.contains("T") || iso.contains(":") || iso.contains(" ")).first
                                ?: return AppliedActionBadge("Couldn't read expiration for \"${old.title}\"", false)
                        }
                        val parsedDue = if (action.dueInMinutes != null || action.dueIso != null) {
                            resolveSchedule(action.dueInMinutes, action.dueIso, action.hasExactTime).first
                                ?: return AppliedActionBadge("Couldn't read new date/time for \"${old.title}\"", false)
                        } else null
                        val oldStart = old.nagWindowStartMillis
                        val oldExp = old.expirationTimeMillis
                        val oldDur = if (oldStart != null && oldExp != null && oldExp > oldStart) {
                            (oldExp - oldStart).coerceAtLeast(60_000L)
                        } else 24L * 3_600_000L

                        val parsedStart = if (action.windowStartInMinutes != null || !action.windowStartIso.isNullOrBlank()) {
                            resolveWindowStartMillis(
                                startInMinutes = action.windowStartInMinutes,
                                startIso = action.windowStartIso,
                                expMillis = parsedExp ?: parsedDue ?: oldExp,
                                nowMillis = nowMillis,
                            ) ?: return AppliedActionBadge("Couldn't read start time for \"${old.title}\"", false)
                        } else null

                        val nextStart: Long?
                        val nextExp: Long?
                        val deltaMs: Long?
                        when {
                            parsedStart != null && parsedExp != null -> {
                                nextStart = parsedStart
                                nextExp = parsedExp
                                deltaMs = if (oldStart != null) parsedStart - oldStart else null
                            }
                            parsedExp != null -> {
                                deltaMs = if (oldExp != null) parsedExp - oldExp else null
                                nextExp = parsedExp
                                nextStart = when {
                                    action.windowDurationMinutes != null && action.windowDurationMinutes > 0 ->
                                        parsedExp - action.windowDurationMinutes.toLong() * 60_000L
                                    oldStart != null && deltaMs != null -> oldStart + deltaMs
                                    else -> (parsedExp - oldDur).coerceAtLeast(nowMillis)
                                }
                            }
                            parsedStart != null -> {
                                deltaMs = if (oldStart != null) parsedStart - oldStart else null
                                nextStart = parsedStart
                                nextExp = if (action.windowDurationMinutes != null && action.windowDurationMinutes > 0) {
                                    parsedStart + action.windowDurationMinutes.toLong() * 60_000L
                                } else {
                                    parsedStart + oldDur
                                }
                            }
                            parsedDue != null -> {
                                deltaMs = when {
                                    oldExp != null -> parsedDue - oldExp
                                    oldStart != null -> parsedDue - oldStart
                                    else -> null
                                }
                                nextExp = parsedDue
                                nextStart = when {
                                    action.windowDurationMinutes != null && action.windowDurationMinutes > 0 ->
                                        parsedDue - action.windowDurationMinutes.toLong() * 60_000L
                                    oldStart != null && deltaMs != null -> oldStart + deltaMs
                                    else -> (parsedDue - oldDur).coerceAtLeast(nowMillis)
                                }
                            }
                            else -> {
                                VigilDiagnostics.warn(TAG, "RescheduleTask nagging unparsed: id=${old.id} dueIso=${action.dueIso} exp=${action.expirationIso}")
                                return AppliedActionBadge("Couldn't read new date/time for \"${old.title}\"", false)
                            }
                        }
                        if (nextStart != null && nextExp != null && nextStart >= nextExp) {
                            return AppliedActionBadge(
                                label = "Start time must be before expiration for \"${old.title}\"",
                                succeeded = false,
                            )
                        }
                        val nextCustomJson = if (old.customNagScheduleJson.isNotBlank() && deltaMs != null && deltaMs != 0L) {
                            shiftCustomNagScheduleJson(old.customNagScheduleJson, deltaMs)
                        } else old.customNagScheduleJson
                        val updated = old.copy(
                            nagWindowStartMillis = nextStart,
                            expirationTimeMillis = nextExp,
                            customNagScheduleJson = nextCustomJson,
                            nagMissed = nextExp != null && nextExp <= nowMillis,
                        )
                        repository.saveTask(updated, existing.subtasks)
                        VigilDiagnostics.log(TAG, "RescheduleTask nagging id=${old.id} start=$nextStart exp=$nextExp")
                        val expLabel = nextExp?.let { TimeFormatters.formatDateTimeCompact(it, nowMillis) } ?: "Updated"
                        return AppliedActionBadge(
                            label = "Rescheduled: ${old.title} · Until $expLabel",
                            succeeded = true,
                        )
                    }

                    val (newMillis, resolvedExact) = resolveSchedule(
                        dueInMinutes = action.dueInMinutes,
                        dueIso = action.dueIso ?: action.expirationIso ?: action.windowStartIso,
                        hasExactTime = action.hasExactTime,
                    )
                    if (newMillis == null) {
                        VigilDiagnostics.warn(TAG, "RescheduleTask unparsed: id=${old.id} dueInMin=${action.dueInMinutes} dueIso=${action.dueIso}")
                        return AppliedActionBadge("Couldn't read new date/time for \"${old.title}\"", false)
                    }
                    repository.saveTask(
                        old.copy(
                            dueTimeMillis = newMillis,
                            hasExactTime = resolvedExact,
                            snoozedUntilMillis = null,
                            snoozeCount = 0,
                        ),
                        existing.subtasks,
                    )
                    VigilDiagnostics.log(TAG, "RescheduleTask id=${old.id} oldDue=${old.dueTimeMillis} newDue=$newMillis exact=$resolvedExact")
                    AppliedActionBadge(
                        label = "Rescheduled: ${old.title} · ${TimeFormatters.formatDueSummary(newMillis, resolvedExact)}",
                        succeeded = true,
                    )
                }

                is AssistantAction.SnoozeTask -> {
                    val existing = resolveTaskDetails(action.taskId, action.fallbackTitle)
                        ?: return AppliedActionBadge(
                            "Couldn't find task ${action.fallbackTitle?.let { "\"$it\"" } ?: "#${action.taskId}"}",
                            false,
                        )
                    repository.snoozeTaskByMinutes(existing.task.id, action.snoozeMinutes)
                    AppliedActionBadge(
                        label = "Snoozed ${existing.task.title} (${action.snoozeMinutes}m)",
                        succeeded = true,
                    )
                }

                is AssistantAction.DeleteTask -> {
                    val existing = resolveTaskDetails(action.taskId, action.fallbackTitle)
                        ?: return AppliedActionBadge(
                            "Couldn't find task ${action.fallbackTitle?.let { "\"$it\"" } ?: "#${action.taskId}"}",
                            false,
                        )
                    repository.deleteTask(existing.task.id)
                    AppliedActionBadge(label = "Deleted: ${existing.task.title}", succeeded = true)
                }

                is AssistantAction.ClearCompleted -> {
                    repository.clearCompleted()
                    AppliedActionBadge(label = "Cleared completed tasks", succeeded = true)
                }

                is AssistantAction.CreateList -> {
                    val existingLists = repository.allLists.first()
                    val match = existingLists.firstOrNull {
                        it.name.equals(action.name, ignoreCase = true)
                    }
                    if (match != null) {
                        AppliedActionBadge(label = "List \"${match.name}\" already exists", succeeded = true)
                    } else {
                        val color = action.colorHex ?: listPalette[existingLists.size % listPalette.size]
                        repository.saveList(
                            TaskListEntity(
                                name = action.name,
                                colorHex = color,
                                sortOrder = existingLists.size,
                            )
                        )
                        AppliedActionBadge(label = "Created list: ${action.name}", succeeded = true)
                    }
                }

                is AssistantAction.RenameList -> {
                    val existingLists = repository.allLists.first()
                    val match = existingLists.firstOrNull {
                        it.name.equals(action.oldName.trim(), ignoreCase = true)
                    } ?: return AppliedActionBadge(
                        label = "Couldn't find list \"${action.oldName}\"",
                        succeeded = false,
                    )
                    val cleanNew = action.newName.trim()
                    if (cleanNew.isBlank()) {
                        return AppliedActionBadge("New list name cannot be blank", false)
                    }
                    val conflict = existingLists.firstOrNull {
                        it.id != match.id && it.name.equals(cleanNew, ignoreCase = true)
                    }
                    if (conflict != null) {
                        return AppliedActionBadge("List \"${conflict.name}\" already exists", false)
                    }
                    repository.updateList(
                        match.copy(
                            name = cleanNew,
                            colorHex = action.colorHex ?: match.colorHex,
                        )
                    )
                    AppliedActionBadge(
                        label = "Renamed list: ${match.name} → $cleanNew",
                        succeeded = true,
                    )
                }

                is AssistantAction.DeleteList -> {
                    val existingLists = repository.allLists.first()
                    val match = existingLists.firstOrNull {
                        it.name.equals(action.name.trim(), ignoreCase = true)
                    } ?: return AppliedActionBadge(
                        label = "Couldn't find list \"${action.name}\"",
                        succeeded = false,
                    )
                    if (existingLists.size <= 1) {
                        return AppliedActionBadge(
                            label = "Cannot delete your only remaining list (\"${match.name}\")",
                            succeeded = false,
                        )
                    }
                    val moveTarget = if (!action.moveToListName.isNullOrBlank()) {
                        existingLists.firstOrNull {
                            it.id != match.id && it.name.equals(action.moveToListName.trim(), ignoreCase = true)
                        } ?: return AppliedActionBadge(
                            label = "Couldn't find destination list \"${action.moveToListName}\"",
                            succeeded = false,
                        )
                    } else null
                    repository.deleteList(match, moveTasksToListId = moveTarget?.id)
                    val moveSuffix = moveTarget?.let { " · moved tasks to ${it.name}" } ?: ""
                    AppliedActionBadge(
                        label = "Deleted list: ${match.name}$moveSuffix",
                        succeeded = true,
                    )
                }

                is AssistantAction.UpdateSetting -> applySetting(action.settingKey, action.settingValue)

                is AssistantAction.StartFocus -> {
                    val savedPresets = app.dao.getFocusPresetsSync()
                    val matchedPreset = when {
                        action.presetId != null -> savedPresets.firstOrNull { it.id == action.presetId }
                        !action.presetName.isNullOrBlank() -> {
                            val needle = action.presetName.trim()
                            savedPresets.firstOrNull { it.name.equals(needle, ignoreCase = true) }
                                ?: savedPresets.firstOrNull {
                                    it.name.contains(needle, ignoreCase = true) ||
                                        needle.contains(it.name, ignoreCase = true)
                                }
                        }
                        !action.label.isNullOrBlank() -> savedPresets.firstOrNull {
                            it.name.equals(action.label.trim(), ignoreCase = true)
                        }
                        else -> null
                    }
                    val current = matchedPreset?.toSessionConfig() ?: focusRepo.sessionFlow.first()
                    val pickedRandom = action.randomChallenge ||
                        (action.challengeType == null && action.challengeDifficulty != null)
                    val resolvedType = when {
                        action.challengeType != null -> action.challengeType
                        pickedRandom -> com.example.data.local.UnlockChallengeType.entries.random()
                        action.stepTarget != null -> com.example.data.local.UnlockChallengeType.WALK_STEPS
                        action.mathProblemCount != null || action.mathDifficulty != null -> com.example.data.local.UnlockChallengeType.MATH_GAUNTLET
                        action.photoCountTarget != null -> com.example.data.local.UnlockChallengeType.OUTDOOR_PHOTO
                        action.pledgeSentenceCount != null -> com.example.data.local.UnlockChallengeType.TYPING_PLEDGE
                        else -> current.challengeType
                    }
                    val difficulty = action.challengeDifficulty?.uppercase(Locale.US) ?: "MEDIUM"
                    val rand = kotlin.random.Random.Default

                    var steps = action.stepTarget ?: current.stepTarget
                    var mathCount = action.mathProblemCount ?: current.mathProblemCount
                    var mathDiff = action.mathDifficulty ?: current.mathDifficulty
                    var photoCount = action.photoCountTarget ?: current.photoCountTarget
                    var photoBright = current.photoMinBrightnessPct
                    var pledgeCount = action.pledgeSentenceCount ?: current.pledgeSentenceCount
                    var strictTypo = action.strictPledgeResetOnTypo ?: current.strictPledgeResetOnTypo

                    if (pickedRandom) {
                        when (difficulty) {
                            "EASY" -> when (resolvedType) {
                                com.example.data.local.UnlockChallengeType.WALK_STEPS -> steps = rand.nextInt(100, 151)
                                com.example.data.local.UnlockChallengeType.OUTDOOR_PHOTO -> {
                                    photoCount = 1
                                    photoBright = 45
                                }
                                com.example.data.local.UnlockChallengeType.MATH_GAUNTLET -> {
                                    mathCount = 5
                                    mathDiff = com.example.data.local.MathDifficulty.HARD
                                }
                                com.example.data.local.UnlockChallengeType.TYPING_PLEDGE -> {
                                    pledgeCount = 3
                                    strictTypo = false
                                }
                            }
                            "HARD" -> when (resolvedType) {
                                com.example.data.local.UnlockChallengeType.WALK_STEPS -> steps = rand.nextInt(350, 551)
                                com.example.data.local.UnlockChallengeType.OUTDOOR_PHOTO -> photoCount = rand.nextInt(3, 5)
                                com.example.data.local.UnlockChallengeType.MATH_GAUNTLET -> {
                                    mathCount = rand.nextInt(10, 16)
                                    mathDiff = com.example.data.local.MathDifficulty.INSANE
                                }
                                com.example.data.local.UnlockChallengeType.TYPING_PLEDGE -> {
                                    pledgeCount = 5
                                    strictTypo = true
                                }
                            }
                            else -> when (resolvedType) {
                                com.example.data.local.UnlockChallengeType.WALK_STEPS -> steps = rand.nextInt(180, 281)
                                com.example.data.local.UnlockChallengeType.OUTDOOR_PHOTO -> photoCount = 2
                                com.example.data.local.UnlockChallengeType.MATH_GAUNTLET -> {
                                    mathCount = rand.nextInt(7, 10)
                                    mathDiff = com.example.data.local.MathDifficulty.BRUTAL
                                }
                                com.example.data.local.UnlockChallengeType.TYPING_PLEDGE -> {
                                    pledgeCount = 4
                                    strictTypo = true
                                }
                            }
                        }
                    }

                    val resolvedDuration = action.durationMinutes ?: matchedPreset?.durationMinutes ?: 25
                    val resolvedMode = action.focusMode ?: matchedPreset?.focusMode ?: com.example.data.local.FocusMode.BLOCK_SELECTED_APPS
                    val resolvedLabel = action.label ?: matchedPreset?.name ?: "Deep Focus"

                    val config = current.copy(
                        activePresetId = matchedPreset?.id,
                        durationMinutes = resolvedDuration,
                        focusMode = resolvedMode,
                        label = resolvedLabel,
                        challengeType = resolvedType,
                        stepTarget = steps.coerceIn(100, 1500),
                        mathProblemCount = mathCount.coerceIn(5, 25),
                        mathDifficulty = mathDiff,
                        photoCountTarget = photoCount.coerceIn(1, 4),
                        photoMinBrightnessPct = photoBright.coerceIn(40, 80),
                        pledgeSentenceCount = pledgeCount.coerceIn(3, 5),
                        strictPledgeResetOnTypo = strictTypo,
                    )
                    val session = focusRepo.startSession(config)
                    FocusNotificationHelper.scheduleFocusEnd(app, session.endTimeMillis)
                    FocusNotificationHelper.postOngoingFocusNotification(app, session)
                    app.startActivity(FocusLockActivity.createIntent(app))
                    val challengeLabel = when (session.challengeType) {
                        com.example.data.local.UnlockChallengeType.WALK_STEPS -> "${session.stepTarget} steps"
                        com.example.data.local.UnlockChallengeType.OUTDOOR_PHOTO -> "${session.photoCountTarget} photo${if (session.photoCountTarget == 1) "" else "s"}"
                        com.example.data.local.UnlockChallengeType.MATH_GAUNTLET -> "${session.mathProblemCount} ${session.mathDifficulty.label} math"
                        com.example.data.local.UnlockChallengeType.TYPING_PLEDGE -> "${session.pledgeSentenceCount}-sentence pledge"
                    }
                    val prefix = when {
                        matchedPreset != null -> "Preset: "
                        pickedRandom -> "Random: "
                        else -> ""
                    }
                    AppliedActionBadge(
                        label = "Started $prefix${session.label} (${resolvedDuration}m · $challengeLabel)",
                        succeeded = true,
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to apply assistant action: $action", e)
            com.example.util.VigilDiagnostics.error(TAG, "Action failed: ${action::class.java.simpleName}", e)
            AppliedActionBadge(label = "Failed: ${action.summary}", succeeded = false)
        }
    }

    private suspend fun resolveOrCreateListId(listName: String?): Long {
        val existing = repository.allLists.first()
        if (listName.isNullOrBlank()) {
            return existing.firstOrNull { it.isDefault }?.id
                ?: existing.firstOrNull()?.id
                ?: repository.saveList(
                    TaskListEntity(name = "My Tasks", colorHex = listPalette.first(), isDefault = true)
                )
        }
        val clean = listName.trim()
        val match = existing.firstOrNull { it.name.equals(clean, ignoreCase = true) }
        if (match != null) return match.id
        return repository.saveList(
            TaskListEntity(
                name = clean,
                colorHex = listPalette[existing.size % listPalette.size],
                sortOrder = existing.size,
            )
        )
    }

    private suspend fun applySetting(key: String, value: String): AppliedActionBadge {
        val prev = settingsRepo.getSettings()
        var matched = true
        settingsRepo.update { s ->
            when (key) {
                "themeMode" -> s.copy(themeMode = ThemeMode.fromName(value.uppercase(Locale.US)))
                "appPalette" -> s.copy(appPalette = AppPalette.fromName(value.uppercase(Locale.US)))
                "dynamicColor" -> s.copy(dynamicColor = value.toBooleanStrictOrNull() ?: s.dynamicColor)
                "taskCompletionSoundEnabled" -> s.copy(
                    taskCompletionSoundEnabled = value.toBooleanStrictOrNull() ?: s.taskCompletionSoundEnabled
                )
                "taskCompletionSoundKey" -> {
                    val valid = VigilCompletionSounds.options.any { it.key == value }
                    if (valid) s.copy(taskCompletionSoundKey = value) else {
                        matched = false; s
                    }
                }
                "defaultAlarmSoundKey" -> {
                    val resolved = VigilSoundCatalog.resolveKeyFlexible(value)
                    if (resolved != null) s.copy(defaultAlarmSoundKey = resolved) else {
                        matched = false; s
                    }
                }
                "defaultNotifSoundKey" -> {
                    val resolved = VigilSoundCatalog.resolveKeyFlexible(value)
                    if (resolved != null) s.copy(defaultNotifSoundKey = resolved) else {
                        matched = false; s
                    }
                }
                "defaultSnoozeMinutes" -> s.copy(
                    defaultSnoozeMinutes = (value.toIntOrNull() ?: s.defaultSnoozeMinutes).coerceIn(1, 240)
                )
                "snoozePresets" -> {
                    val parsed = value.split(",")
                        .mapNotNull { it.trim().toIntOrNull() }
                        .filter { it in 1..240 }
                        .distinct()
                        .sorted()
                    if (parsed.isNotEmpty()) {
                        s.copy(snoozePresets = parsed)
                    } else {
                        matched = false; s
                    }
                }
                "alarmTimeoutSeconds" -> s.copy(
                    alarmTimeoutSeconds = (value.toIntOrNull() ?: s.alarmTimeoutSeconds).coerceIn(0, 600)
                )
                "timeoutAction" -> s.copy(timeoutAction = TimeoutAction.fromName(value.uppercase(Locale.US)))
                "fadeInSeconds" -> s.copy(
                    fadeInSeconds = (value.toIntOrNull() ?: s.fadeInSeconds).coerceIn(0, 120)
                )
                "vibrationEnabled" -> s.copy(vibrationEnabled = value.toBooleanStrictOrNull() ?: s.vibrationEnabled)
                "vibrationPattern" -> s.copy(
                    vibrationPattern = VibrationPattern.fromName(value.uppercase(Locale.US))
                )
                "dismissMode" -> s.copy(dismissMode = DismissMode.fromName(value.uppercase(Locale.US)))
                "overrideSilentMode" -> s.copy(
                    overrideSilentMode = value.toBooleanStrictOrNull() ?: s.overrideSilentMode
                )
                "keepScreenOn" -> s.copy(keepScreenOn = value.toBooleanStrictOrNull() ?: s.keepScreenOn)
                "strictAlarmGuard" -> s.copy(
                    strictAlarmGuard = value.toBooleanStrictOrNull() ?: s.strictAlarmGuard
                )
                "pinScreenOnAlarm" -> s.copy(
                    pinScreenOnAlarm = value.toBooleanStrictOrNull() ?: s.pinScreenOnAlarm
                )
                "stickyNotifications" -> s.copy(
                    stickyNotifications = value.toBooleanStrictOrNull() ?: s.stickyNotifications
                )
                "repostOnSwipe" -> s.copy(repostOnSwipe = value.toBooleanStrictOrNull() ?: s.repostOnSwipe)
                "nagQuietHoursEnabled" -> s.copy(
                    nagQuietHoursEnabled = value.toBooleanStrictOrNull() ?: s.nagQuietHoursEnabled
                )
                "nagQuietStartHour" -> s.copy(
                    nagQuietStartHour = (value.toIntOrNull() ?: s.nagQuietStartHour).coerceIn(0, 23)
                )
                "nagQuietEndHour" -> s.copy(
                    nagQuietEndHour = (value.toIntOrNull() ?: s.nagQuietEndHour).coerceIn(0, 23)
                )
                "defaultDeliveryMode" -> s.copy(
                    defaultDeliveryMode = DeliveryMode.fromName(value.uppercase(Locale.US))
                )
                "confirmDelete" -> s.copy(confirmDelete = value.toBooleanStrictOrNull() ?: s.confirmDelete)
                "maxAutoSnoozes" -> s.copy(
                    maxAutoSnoozes = (value.toIntOrNull() ?: s.maxAutoSnoozes).coerceIn(0, 10)
                )
                "autoCheckUpdatesEnabled" -> s.copy(
                    autoCheckUpdatesEnabled = value.toBooleanStrictOrNull() ?: s.autoCheckUpdatesEnabled
                )
                "defaultPreReminders" -> {
                    val parsed = value.split(",")
                        .mapNotNull { it.trim().toIntOrNull() }
                        .filter { it > 0 }
                        .distinct()
                        .sortedDescending()
                    s.copy(defaultPreReminders = parsed)
                }
                "assistantClarifyEnabled" -> s.copy(
                    assistantClarifyEnabled = value.toBooleanStrictOrNull() ?: s.assistantClarifyEnabled
                )
                "assistantWebSearchEnabled" -> s.copy(
                    assistantWebSearchEnabled = value.toBooleanStrictOrNull() ?: s.assistantWebSearchEnabled
                )
                else -> {
                    matched = false
                    s
                }
            }
        }
        if (!matched) {
            return AppliedActionBadge(label = "Unsupported setting: $key", succeeded = false)
        }
        val updated = settingsRepo.getSettings()
        if (prev.strictAlarmGuard != updated.strictAlarmGuard) {
            VigilGuardBridge.setGuardAlarmSetting(app, updated.strictAlarmGuard)
        }
        if (prev.themeMode != updated.themeMode ||
            prev.dynamicColor != updated.dynamicColor ||
            prev.appPalette != updated.appPalette
        ) {
            WidgetConfigStore.saveAppThemeSnapshot(
                app,
                updated.themeMode.name,
                updated.dynamicColor,
                updated.appPalette.name,
            )
            WidgetUpdater.updateAllWidgets(app)
        }
        return AppliedActionBadge(label = "Setting updated: $key → $value", succeeded = true)
    }

    private fun resolveSchedule(
        dueInMinutes: Int?,
        dueIso: String?,
        hasExactTime: Boolean,
        defaultToStartOfDay: Boolean = false,
        rollPastTimeToTomorrow: Boolean = true,
    ): Pair<Long?, Boolean> {
        if (dueInMinutes != null && dueInMinutes > 0) {
            return (System.currentTimeMillis() + dueInMinutes.toLong() * 60_000L) to true
        }
        val clean = dueIso?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            ?: return null to false
        return parseLocalIsoToMillis(
            iso = clean,
            hasExactTime = hasExactTime,
            defaultToStartOfDay = defaultToStartOfDay,
            rollPastTimeToTomorrow = rollPastTimeToTomorrow,
        )
    }

    private fun resolveWindowStartMillis(
        startInMinutes: Int?,
        startIso: String?,
        expMillis: Long?,
        nowMillis: Long,
    ): Long? {
        if (startInMinutes != null) {
            return if (startInMinutes <= 0) nowMillis else nowMillis + startInMinutes.toLong() * 60_000L
        }
        val clean = startIso?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            ?: return null
        val rolled = parseLocalIsoToMillis(
            iso = clean,
            hasExactTime = true,
            defaultToStartOfDay = true,
            rollPastTimeToTomorrow = true,
        ).first ?: return null
        if (expMillis != null && rolled >= expMillis) {
            val sameDay = parseLocalIsoToMillis(
                iso = clean,
                hasExactTime = true,
                defaultToStartOfDay = true,
                rollPastTimeToTomorrow = false,
            ).first
            if (sameDay != null && sameDay < expMillis) {
                return sameDay
            }
        }
        return rolled
    }

    private fun resolveCustomNagSteps(
        steps: List<CustomNagStepInput>,
        nowMillis: Long,
        anchorStartMillis: Long? = null,
        anchorExpMillis: Long? = null,
    ): List<Pair<Long, DeliveryMode>>? {
        if (steps.isEmpty()) return emptyList()
        val resolved = mutableListOf<Pair<Long, DeliveryMode>>()
        for (step in steps) {
            val ts = resolveStepTriggerMillis(
                timeIso = step.timeIso,
                inMinutes = step.inMinutes,
                nowMillis = nowMillis,
                anchorStartMillis = anchorStartMillis,
                anchorExpMillis = anchorExpMillis,
            ) ?: return null
            resolved.add(ts to step.deliveryMode)
        }
        return normalizeCustomStepSpacing(resolved)
    }

    private fun resolveStepTriggerMillis(
        timeIso: String?,
        inMinutes: Int?,
        nowMillis: Long,
        anchorStartMillis: Long?,
        anchorExpMillis: Long?,
    ): Long? {
        if (inMinutes != null) {
            return if (inMinutes <= 0) nowMillis + 60_000L else nowMillis + inMinutes.toLong() * 60_000L
        }
        val clean = timeIso?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) } ?: return null
        // Check time-only strings first when a nagging window anchor is available so morning/past steps
        // or tomorrow-anchored steps stay cleanly on the window's calendar date.
        val anchorDay = anchorStartMillis ?: anchorExpMillis
        if (anchorDay != null) {
            val timeOnlyFormats = listOf("HH:mm:ss", "HH:mm", "h:mm a", "h:mma", "h a", "ha")
            for (pattern in timeOnlyFormats) {
                try {
                    val fmt = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }
                    val parsed = fmt.parse(clean.uppercase(Locale.US)) ?: continue
                    val tCal = Calendar.getInstance().apply { time = parsed }
                    val cal = Calendar.getInstance().apply {
                        timeInMillis = anchorDay
                        set(Calendar.HOUR_OF_DAY, tCal.get(Calendar.HOUR_OF_DAY))
                        set(Calendar.MINUTE, tCal.get(Calendar.MINUTE))
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    // Handle overnight nagging windows cleanly (e.g. 22:00 -> 03:00 next day)
                    if (anchorStartMillis != null &&
                        cal.timeInMillis < anchorStartMillis - 5L * 60_000L &&
                        (anchorExpMillis == null || cal.timeInMillis + 24L * 3_600_000L <= anchorExpMillis + 5L * 60_000L)
                    ) {
                        cal.add(Calendar.DAY_OF_YEAR, 1)
                    }
                    return cal.timeInMillis
                } catch (_: Exception) {
                    // Not a time-only string
                }
            }
        }
        return parseLocalIsoToMillis(
            iso = clean,
            hasExactTime = true,
            defaultToStartOfDay = false,
            rollPastTimeToTomorrow = true,
        ).first
    }

    private fun applyCustomNagPatches(
        baseSteps: MutableList<Pair<Long, DeliveryMode>>,
        updates: List<CustomNagStepPatch>,
        removals: List<Int>,
        additions: List<CustomNagStepInput>,
        nowMillis: Long,
        anchorStartMillis: Long?,
        anchorExpMillis: Long?,
        taskTitle: String,
    ): CustomNagMergeResult {
        if (updates.isNotEmpty() || removals.isNotEmpty()) {
            if (baseSteps.isEmpty()) {
                return CustomNagMergeResult.Error("No existing nag steps to update on \"$taskTitle\"")
            }
        }

        // 1. Apply targeted updates first using pre-removal 1-based indices
        for (patch in updates) {
            val targetIdx = when {
                patch.index != null -> patch.index - 1
                !patch.matchTimeIso.isNullOrBlank() -> {
                    val matchTs = resolveStepTriggerMillis(
                        timeIso = patch.matchTimeIso,
                        inMinutes = null,
                        nowMillis = nowMillis,
                        anchorStartMillis = anchorStartMillis,
                        anchorExpMillis = anchorExpMillis,
                    ) ?: return CustomNagMergeResult.Error("Couldn't match nag time \"${patch.matchTimeIso}\" on \"$taskTitle\"")
                    baseSteps.indices.minByOrNull { kotlin.math.abs(baseSteps[it].first - matchTs) }
                        ?.takeIf { kotlin.math.abs(baseSteps[it].first - matchTs) <= 5L * 60_000L }
                        ?: -1
                }
                else -> -1
            }
            if (targetIdx !in baseSteps.indices) {
                return CustomNagMergeResult.Error(
                    "Couldn't find nag #${patch.index ?: "?"} on \"$taskTitle\" (has ${baseSteps.size} steps)"
                )
            }
            val (oldTs, oldMode) = baseSteps[targetIdx]
            val baseTs = when {
                patch.inMinutes != null || !patch.timeIso.isNullOrBlank() ->
                    resolveStepTriggerMillis(
                        timeIso = patch.timeIso,
                        inMinutes = patch.inMinutes,
                        nowMillis = nowMillis,
                        anchorStartMillis = anchorStartMillis,
                        anchorExpMillis = anchorExpMillis,
                    ) ?: return CustomNagMergeResult.Error("Couldn't read new time for nag #${targetIdx + 1} on \"$taskTitle\"")
                else -> oldTs
            }
            val shiftedTs = baseTs + ((patch.shiftMinutes ?: 0).toLong() * 60_000L)
            val newMode = patch.deliveryMode ?: oldMode
            baseSteps[targetIdx] = shiftedTs to newMode
        }

        // 2. Apply targeted removals (using pre-removal 1-based indices)
        if (removals.isNotEmpty()) {
            val invalid = removals.filter { it !in 1..baseSteps.size }
            if (invalid.isNotEmpty()) {
                return CustomNagMergeResult.Error(
                    "Couldn't remove nag #${invalid.first()} on \"$taskTitle\" (has ${baseSteps.size} steps)"
                )
            }
            val removeZeroBased = removals.map { it - 1 }.toSet()
            val remaining = baseSteps.filterIndexed { idx, _ -> idx !in removeZeroBased }
            baseSteps.clear()
            baseSteps.addAll(remaining)
        }

        // 3. Apply additions
        for (add in additions) {
            val addTs = resolveStepTriggerMillis(
                timeIso = add.timeIso,
                inMinutes = add.inMinutes,
                nowMillis = nowMillis,
                anchorStartMillis = anchorStartMillis,
                anchorExpMillis = anchorExpMillis,
            ) ?: return CustomNagMergeResult.Error("Couldn't read added nag time for \"$taskTitle\"")
            baseSteps.add(addTs to add.deliveryMode)
        }

        if (baseSteps.isEmpty()) {
            return CustomNagMergeResult.Error("\"$taskTitle\" must keep at least 1 nag (or clear Super Manual Mode)")
        }
        return CustomNagMergeResult.Success(normalizeCustomStepSpacing(baseSteps))
    }

    private sealed interface CustomNagMergeResult {
        data class Success(val steps: List<Pair<Long, DeliveryMode>>) : CustomNagMergeResult
        data class Error(val message: String) : CustomNagMergeResult
    }

    private fun normalizeCustomStepSpacing(
        raw: List<Pair<Long, DeliveryMode>>,
    ): List<Pair<Long, DeliveryMode>> {
        val sorted = raw.sortedBy { it.first }.take(NagCurveHelper.MAX_TOTAL_COUNT)
        if (sorted.size <= 1) return sorted
        val out = ArrayList<Pair<Long, DeliveryMode>>(sorted.size)
        var prevTs = Long.MIN_VALUE
        for ((ts, mode) in sorted) {
            // Ensure consecutive steps never share identical milliseconds so AlarmReceiver advances cleanly
            val safeTs = if (ts <= prevTs + 1_000L) prevTs + 2_000L else ts
            out.add(safeTs to mode)
            prevTs = safeTs
        }
        return out
    }

    private fun parseLocalIsoToMillis(
        iso: String,
        hasExactTime: Boolean,
        defaultToStartOfDay: Boolean = false,
        rollPastTimeToTomorrow: Boolean = true,
    ): Pair<Long?, Boolean> {
        val clean = iso.trim()
        val lower = clean.lowercase(Locale.US)
        val now = System.currentTimeMillis()

        // Handle keyword/relative strings defensively in case the model puts one in an ISO field
        if (lower == "now" || lower == "immediately") return now to true
        if (lower == "today") {
            return (if (defaultToStartOfDay) startOfDayMillis(0) else endOfDayMillis(0)) to false
        }
        if (lower == "tomorrow") {
            return (if (defaultToStartOfDay) startOfDayMillis(1) else endOfDayMillis(1)) to false
        }
        val relMatch = Regex("""(?:in\s+)?(\d+)\s*(min|mins|minute|minutes|m|hr|hrs|hour|hours|h)(?:\s+from\s+now)?""").matchEntire(lower)
        if (relMatch != null) {
            val amount = relMatch.groupValues[1].toLongOrNull() ?: 0L
            val unit = relMatch.groupValues[2]
            val mult = if (unit.startsWith("h")) 60L * 60_000L else 60_000L
            if (amount > 0L) return (now + amount * mult) to true
        }

        // Handle time-only formats like "17:30" or "5:30 PM"
        val timeOnlyFormats = listOf("HH:mm:ss", "HH:mm", "h:mm a", "h:mma", "h a", "ha")
        for (pattern in timeOnlyFormats) {
            try {
                val fmt = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }
                val parsed = fmt.parse(clean.uppercase(Locale.US)) ?: continue
                val tCal = Calendar.getInstance().apply { time = parsed }
                val cal = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, tCal.get(Calendar.HOUR_OF_DAY))
                    set(Calendar.MINUTE, tCal.get(Calendar.MINUTE))
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                    if (rollPastTimeToTomorrow && timeInMillis < now - 5L * 60_000L) {
                        add(Calendar.DAY_OF_YEAR, 1)
                    }
                }
                return cal.timeInMillis to true
            } catch (_: Exception) {
                // Not a time-only string
            }
        }

        // Try ISO-8601 with optional timezone/milliseconds (including ±HH:mm, ±HHmm, ±HH, Z), then standard local formats
        val tzFormats = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSSX",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ssXX",
            "yyyy-MM-dd'T'HH:mm:ssX",
            "yyyy-MM-dd'T'HH:mmXXX",
            "yyyy-MM-dd'T'HH:mmXX",
            "yyyy-MM-dd'T'HH:mmX",
        )
        for (pattern in tzFormats) {
            try {
                val fmt = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }
                val date = fmt.parse(clean) ?: continue
                return date.time to true
            } catch (_: Exception) {
                // Try next
            }
        }

        // Strip trailing 'Z' or fractional seconds if non-standard local string
        val normalized = clean
            .replace(Regex("""\.\d+"""), "")
            .replace("T", " ")
            .replace(Regex("""Z$""", RegexOption.IGNORE_CASE), "")
            .trim()

        val formats = if (hasExactTime || normalized.contains(" ") || normalized.contains(":")) {
            listOf(
                "yyyy-MM-dd HH:mm:ss",
                "yyyy-MM-dd HH:mm",
                "yyyy-MM-dd h:mm a",
                "yyyy-MM-dd h:mma",
                "yyyy/MM/dd HH:mm:ss",
                "yyyy/MM/dd HH:mm",
                "yyyy-MM-dd",
                "yyyy/MM/dd",
            )
        } else {
            listOf("yyyy-MM-dd", "yyyy/MM/dd", "yyyy-MM-dd HH:mm", "yyyy/MM/dd HH:mm")
        }
        for (pattern in formats) {
            try {
                val fmt = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }
                val date = fmt.parse(normalized) ?: continue
                if (pattern == "yyyy-MM-dd" || pattern == "yyyy/MM/dd") {
                    val cal = Calendar.getInstance().apply {
                        time = date
                        if (defaultToStartOfDay) {
                            set(Calendar.HOUR_OF_DAY, 0)
                            set(Calendar.MINUTE, 0)
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        } else {
                            set(Calendar.HOUR_OF_DAY, 23)
                            set(Calendar.MINUTE, 59)
                            set(Calendar.SECOND, 59)
                            set(Calendar.MILLISECOND, 0)
                        }
                    }
                    return cal.timeInMillis to false
                }
                return date.time to true
            } catch (_: Exception) {
                // Try next format
            }
        }
        val friendlyFormats = listOf(
            "MMM d, yyyy",
            "MMMM d, yyyy",
            "MMM d",
            "MMMM d",
            "EEE, MMM d",
        )
        for (pattern in friendlyFormats) {
            try {
                val fmt = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }
                val date = fmt.parse(clean) ?: continue
                val cal = Calendar.getInstance().apply {
                    time = date
                    if (!pattern.contains("yyyy")) {
                        val currentYear = Calendar.getInstance().get(Calendar.YEAR)
                        set(Calendar.YEAR, currentYear)
                    }
                    if (defaultToStartOfDay) {
                        set(Calendar.HOUR_OF_DAY, 0)
                        set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    } else {
                        set(Calendar.HOUR_OF_DAY, 23)
                        set(Calendar.MINUTE, 59)
                        set(Calendar.SECOND, 59)
                        set(Calendar.MILLISECOND, 0)
                    }
                }
                return cal.timeInMillis to false
            } catch (_: Exception) {
                // Try next format
            }
        }
        VigilDiagnostics.warn(TAG, "Failed to parse dueIso='$clean'")
        return null to false
    }

    private suspend fun resolveTaskDetails(
        taskId: Long,
        fallbackTitle: String?,
    ): TaskWithDetails? {
        if (taskId > 0L) {
            repository.getTaskWithDetails(taskId)?.let { return it }
        }
        val needle = fallbackTitle?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val all = repository.allTasksWithDetails.first()
        val exact = all.filter { it.task.title.equals(needle, ignoreCase = true) }
        if (exact.size == 1) return exact.first()
        val activeExact = exact.filter { !it.task.isCompleted }
        if (activeExact.size == 1) return activeExact.first()
        val partial = all.filter { !it.task.isCompleted && it.task.title.contains(needle, ignoreCase = true) }
        return if (partial.size == 1) partial.first() else null
    }

    private fun applySubtaskToggle(
        subtasks: List<SubtaskEntity>,
        targets: List<String>,
        markCompleted: Boolean,
    ): List<SubtaskEntity> {
        if (targets.isEmpty() || subtasks.isEmpty()) return subtasks
        val needles = targets.map { it.trim() }.filter { it.isNotEmpty() }
        return subtasks.map { sub ->
            val matched = needles.any { needle ->
                sub.title.equals(needle, ignoreCase = true) ||
                    sub.title.contains(needle, ignoreCase = true)
            }
            if (matched) sub.copy(isCompleted = markCompleted) else sub
        }
    }

    private fun shiftCustomNagScheduleJson(rawJson: String, deltaMillis: Long): String {
        val steps = NagCurveHelper.parseCustomSteps(rawJson)
        if (steps.isEmpty()) return rawJson
        return NagCurveHelper.serializeCustomSteps(
            steps.map { (it.triggerAtMillis + deltaMillis) to it.deliveryMode }
        )
    }

    private fun startOfDayMillis(offsetDays: Int): Long = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, offsetDays)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun endOfDayMillis(offsetDays: Int): Long = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, offsetDays)
        set(Calendar.HOUR_OF_DAY, 23)
        set(Calendar.MINUTE, 59)
        set(Calendar.SECOND, 59)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}
