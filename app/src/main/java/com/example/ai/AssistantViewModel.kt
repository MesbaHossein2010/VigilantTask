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
import com.example.data.local.RecurrenceType
import com.example.data.local.SubtaskEntity
import com.example.data.local.TaskEntity
import com.example.data.local.TaskListEntity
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
            if (queued.isNotEmpty()) {
                _pendingConfirmations.update { it + queued }
            }
            _messages.update {
                it + AssistantMessage(
                    id = messageId,
                    role = MessageRole.ASSISTANT,
                    text = turn.reply,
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
                reply = turn.reply,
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

                if (queued.isNotEmpty()) {
                    _pendingConfirmations.update { it + queued }
                }

                _messages.update {
                    it + AssistantMessage(
                        id = messageId,
                        role = MessageRole.ASSISTANT,
                        text = turn.reply,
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
            val settings = settingsRepo.getSettings()
            val badge = executeAction(target.action, settings)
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
                    val delivery = action.deliveryMode ?: if (action.isNagging) {
                        DeliveryMode.PERSISTENT
                    } else {
                        DeliveryMode.defaultForPriority(action.priority)
                    }
                    val soundKey = if (delivery == DeliveryMode.FULL_SCREEN_ALARM) {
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
                    val parsedWindowStart = if (action.isNagging) {
                        action.windowStartIso?.let { iso ->
                            resolveSchedule(
                                dueInMinutes = null,
                                dueIso = iso,
                                hasExactTime = iso.contains("T") || iso.contains(":"),
                            ).first
                        }
                    } else null
                    val effectiveWindowStart = if (action.isNagging) (parsedWindowStart ?: nowMillis) else null
                    val expMillis = if (action.isNagging) {
                        when {
                            action.windowDurationMinutes != null && action.windowDurationMinutes > 0 ->
                                (effectiveWindowStart ?: nowMillis) + action.windowDurationMinutes.toLong() * 60_000L
                            action.expirationIso != null ->
                                resolveSchedule(
                                    dueInMinutes = null,
                                    dueIso = action.expirationIso,
                                    hasExactTime = action.expirationIso.contains("T") || action.expirationIso.contains(":"),
                                ).first
                            else -> null
                        }
                    } else null
                    val nextNag = if (action.isNagging) {
                        TimeFormatters.computeNextNagTriggerMillis(
                            nowMillis = nowMillis,
                            windowStartMillis = effectiveWindowStart,
                            expirationTimeMillis = expMillis,
                            recurrence = action.recurrence,
                            recurrenceIntervalDays = action.recurrenceIntervalDays,
                        )
                    } else null
                    val effectiveReminder = !action.isNagging && action.isReminder
                    val effectiveRenotify = !action.isNagging && !effectiveReminder && action.isRenotifyOverdue
                    val effectiveRenotifyMins = action.renotifyIntervalMinutes.coerceIn(1, 1440)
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
                        recurrenceName = action.recurrence.name,
                        recurrenceIntervalDays = action.recurrenceIntervalDays,
                        isNagging = action.isNagging,
                        nagWindowStartMillis = effectiveWindowStart,
                        expirationTimeMillis = expMillis,
                        nextNagAtMillis = nextNag,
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
                    val whenLabel = when {
                        action.isNagging && parsedWindowStart != null && parsedWindowStart > nowMillis + 5_000L && expMillis != null -> {
                            val dur = TimeFormatters.formatIntervalFromMillis((expMillis - parsedWindowStart).coerceAtLeast(60_000L))
                            "Opens ${TimeFormatters.formatDateTimeCompact(parsedWindowStart, nowMillis)} ($dur)"
                        }
                        action.isNagging && expMillis != null ->
                            "Nagging until ${TimeFormatters.formatDateTimeCompact(expMillis, nowMillis)}"
                        action.isNagging -> "Nagging"
                        dueMillis != null -> TimeFormatters.formatDueSummary(dueMillis, resolvedExact)
                        else -> "Scheduled"
                    }
                    val prioLabel = if (effectiveReminder) "Reminder" else action.priority.name.lowercase().replaceFirstChar { it.uppercase() }
                    val deliveryLabel = when (delivery) {
                        DeliveryMode.PERSISTENT -> "Pinned"
                        DeliveryMode.FULL_SCREEN_ALARM -> "Alarm (${resolvedVol}%)"
                        DeliveryMode.STANDARD -> "Standard"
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
                    val nextNagging = action.isNagging ?: old.isNagging
                    val convertedToNagging = !old.isNagging && nextNagging
                    val nextDelivery = when {
                        action.deliveryMode != null -> action.deliveryMode.name
                        convertedToNagging && old.deliveryMode == DeliveryMode.FULL_SCREEN_ALARM -> DeliveryMode.PERSISTENT.name
                        else -> old.deliveryModeName
                    }
                    val parsedWindowStart = if (nextNagging && action.windowStartIso != null) {
                        resolveSchedule(
                            dueInMinutes = null,
                            dueIso = action.windowStartIso,
                            hasExactTime = action.windowStartIso.contains("T") || action.windowStartIso.contains(":"),
                        ).first ?: run {
                            VigilDiagnostics.warn(TAG, "UpdateTask unparsed windowStartIso=${action.windowStartIso}")
                            return AppliedActionBadge("Couldn't read window start for \"${old.title}\"", false)
                        }
                    } else null
                    val parsedExp = if (nextNagging && action.expirationIso != null) {
                        resolveSchedule(
                            dueInMinutes = null,
                            dueIso = action.expirationIso,
                            hasExactTime = action.expirationIso.contains("T") || action.expirationIso.contains(":"),
                        ).first ?: run {
                            VigilDiagnostics.warn(TAG, "UpdateTask unparsed expirationIso=${action.expirationIso}")
                            return AppliedActionBadge("Couldn't read expiration for \"${old.title}\"", false)
                        }
                    } else null

                    val oldStart = old.nagWindowStartMillis
                    val oldExp = old.expirationTimeMillis
                    val oldDurationMs = if (old.isNagging && oldStart != null && oldExp != null && oldExp > oldStart) {
                        (oldExp - oldStart).coerceAtLeast(60_000L)
                    } else null

                    val dueBasedTargetMillis = if (nextNagging && parsedDuePair != null) parsedDuePair.first else null
                    val nextWindowStart: Long?
                    val nextExpMillis: Long?
                    val windowShiftDeltaMs: Long?
                    when {
                        !nextNagging -> {
                            nextWindowStart = null
                            nextExpMillis = null
                            windowShiftDeltaMs = null
                        }
                        action.clearWindowStart -> {
                            nextWindowStart = nowMillis
                            nextExpMillis = when {
                                action.windowDurationMinutes != null && action.windowDurationMinutes > 0 ->
                                    nowMillis + action.windowDurationMinutes.toLong() * 60_000L
                                parsedExp != null -> parsedExp
                                else -> oldExp
                            }
                            windowShiftDeltaMs = if (oldStart != null) nowMillis - oldStart else null
                        }
                        parsedWindowStart != null && parsedExp != null -> {
                            nextWindowStart = parsedWindowStart
                            nextExpMillis = parsedExp
                            windowShiftDeltaMs = if (oldStart != null) parsedWindowStart - oldStart else null
                        }
                        parsedWindowStart != null -> {
                            nextWindowStart = parsedWindowStart
                            nextExpMillis = when {
                                action.windowDurationMinutes != null && action.windowDurationMinutes > 0 ->
                                    parsedWindowStart + action.windowDurationMinutes.toLong() * 60_000L
                                oldDurationMs != null -> parsedWindowStart + oldDurationMs
                                else -> oldExp
                            }
                            windowShiftDeltaMs = if (oldStart != null) parsedWindowStart - oldStart else null
                        }
                        parsedExp != null -> {
                            val delta = if (oldExp != null) parsedExp - oldExp else null
                            nextExpMillis = parsedExp
                            nextWindowStart = when {
                                action.windowDurationMinutes != null && action.windowDurationMinutes > 0 ->
                                    parsedExp - action.windowDurationMinutes.toLong() * 60_000L
                                oldStart != null && delta != null -> oldStart + delta
                                oldStart != null -> oldStart
                                else -> nowMillis
                            }
                            windowShiftDeltaMs = delta
                        }
                        dueBasedTargetMillis != null -> {
                            // AI used dueIso/dueInMinutes on a nagging task — shift the entire window to the new deadline
                            val delta = when {
                                oldExp != null -> dueBasedTargetMillis - oldExp
                                oldStart != null -> dueBasedTargetMillis - oldStart
                                else -> null
                            }
                            nextExpMillis = dueBasedTargetMillis
                            nextWindowStart = when {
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
                            nextWindowStart = baseStart
                            nextExpMillis = baseStart + action.windowDurationMinutes.toLong() * 60_000L
                            windowShiftDeltaMs = null
                        }
                        else -> {
                            nextWindowStart = if (old.isNagging && oldStart != null) oldStart else nowMillis
                            nextExpMillis = oldExp
                            windowShiftDeltaMs = null
                        }
                    }

                    val nextCustomJson = if (nextNagging && old.customNagScheduleJson.isNotBlank() && windowShiftDeltaMs != null && windowShiftDeltaMs != 0L) {
                        shiftCustomNagScheduleJson(old.customNagScheduleJson, windowShiftDeltaMs)
                    } else if (nextNagging) {
                        old.customNagScheduleJson
                    } else {
                        ""
                    }

                    val nextRecurrence = action.recurrence ?: old.recurrence
                    val nextNagMissed = if (nextNagging && (nextExpMillis == null || nextExpMillis > nowMillis)) false else old.nagMissed
                    val nagScheduleChanged = !old.isNagging ||
                        nextWindowStart != old.nagWindowStartMillis ||
                        nextExpMillis != old.expirationTimeMillis ||
                        nextRecurrence != old.recurrence ||
                        nextNagMissed != old.nagMissed ||
                        nextCustomJson != old.customNagScheduleJson
                    val nextNagAt = when {
                        !nextNagging || nextNagMissed -> null
                        nagScheduleChanged -> TimeFormatters.computeNextNagTriggerMillis(
                            nowMillis = nowMillis,
                            windowStartMillis = nextWindowStart,
                            expirationTimeMillis = nextExpMillis,
                            recurrence = nextRecurrence,
                            recurrenceIntervalDays = old.recurrenceIntervalDays,
                        )
                        else -> old.nextNagAtMillis
                    }
                    val nextReminder = if (nextNagging) false else (action.isReminder ?: old.isReminder)
                    val nextRenotify = if (nextNagging || nextReminder) false else (action.isRenotifyOverdue ?: old.isRenotifyOverdue)
                    val nextRenotifyMins = (action.renotifyIntervalMinutes ?: old.renotifyIntervalMinutes).coerceIn(1, 1440)
                    val resolvedIconKey = action.iconKey ?: old.iconKey
                    val resolvedIconColorHex = action.iconColorHex
                        ?: old.iconColorHex
                        ?: action.iconKey?.let { com.example.data.local.TaskIconCatalog.byKey(it)?.suggestedColorHex }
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
                        alarmVolumePercent = action.alarmVolumePercent?.coerceIn(5, 100) ?: old.alarmVolumePercent,
                        recurrenceName = nextRecurrence.name,
                        isStarred = action.isStarred ?: old.isStarred,
                        isNagging = nextNagging,
                        nagWindowStartMillis = nextWindowStart,
                        expirationTimeMillis = nextExpMillis,
                        nextNagAtMillis = nextNagAt,
                        customNagScheduleJson = nextCustomJson,
                        nagMissed = nextNagMissed,
                        isRenotifyOverdue = nextRenotify,
                        renotifyIntervalMinutes = nextRenotifyMins,
                        isReminder = nextReminder,
                        iconKey = resolvedIconKey,
                        iconColorHex = resolvedIconColorHex,
                    )
                    if (updated == old) {
                        VigilDiagnostics.warn(TAG, "UpdateTask no-op: id=${old.id} title=${old.title}")
                        return AppliedActionBadge(label = "No changes applied to \"${old.title}\"", succeeded = false)
                    }
                    repository.saveTask(updated, existing.subtasks)
                    VigilDiagnostics.log(
                        TAG,
                        "UpdateTask saved id=${updated.id} icon=${updated.iconKey.ifBlank { "-" }} color=${updated.iconColorHex?.let { com.example.data.local.TaskIconCatalog.toHexRgb(it) } ?: "-"} due=${updated.dueTimeMillis} winStart=${updated.nagWindowStartMillis} exp=${updated.expirationTimeMillis} customShifted=${nextCustomJson != old.customNagScheduleJson}",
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
                            val startText = updated.nagWindowStartMillis?.takeIf { it > nowMillis + 60_000L }
                                ?.let { TimeFormatters.formatDateTimeCompact(it, nowMillis) }
                            when {
                                startText != null && expText != null -> add("$startText → $expText")
                                expText != null -> add("Until $expText")
                                startText != null -> add("Opens $startText")
                            }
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
                        if (action.alarmVolumePercent != null) add("${updated.alarmVolumePercent}% vol")
                        if (action.isNagging != null) add(if (updated.isNagging) "Nagging" else "Regular")
                        if (updated.isNagging && action.recurrence != null) add(updated.recurrence.label)
                        if (action.isRenotifyOverdue == true || (updated.isRenotifyOverdue && action.renotifyIntervalMinutes != null)) {
                            add("Re-notify ${TimeFormatters.formatIntervalCompact(updated.renotifyIntervalMinutes)}")
                        } else if (action.isRenotifyOverdue == false) {
                            add("Re-notify off")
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
                        val parsedStart = action.windowStartIso?.let { iso ->
                            resolveSchedule(null, iso, iso.contains("T") || iso.contains(":")).first
                        }
                        val parsedExp = action.expirationIso?.let { iso ->
                            resolveSchedule(null, iso, iso.contains("T") || iso.contains(":")).first
                        }
                        val parsedDue = if (action.dueInMinutes != null || action.dueIso != null) {
                            resolveSchedule(action.dueInMinutes, action.dueIso, action.hasExactTime).first
                        } else null
                        val oldStart = old.nagWindowStartMillis
                        val oldExp = old.expirationTimeMillis
                        val oldDur = if (oldStart != null && oldExp != null && oldExp > oldStart) {
                            (oldExp - oldStart).coerceAtLeast(60_000L)
                        } else 24L * 3_600_000L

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
                                    oldStart != null && deltaMs != null -> oldStart + deltaMs
                                    else -> (parsedDue - oldDur).coerceAtLeast(nowMillis)
                                }
                            }
                            else -> {
                                VigilDiagnostics.warn(TAG, "RescheduleTask nagging unparsed: id=${old.id} dueIso=${action.dueIso} exp=${action.expirationIso}")
                                return AppliedActionBadge("Couldn't read new date/time for \"${old.title}\"", false)
                            }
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
                    val valid = VigilSoundCatalog.bundledSounds.any { it.key == value }
                    if (valid) s.copy(defaultAlarmSoundKey = value) else {
                        matched = false; s
                    }
                }
                "defaultNotifSoundKey" -> {
                    val valid = VigilSoundCatalog.bundledSounds.any { it.key == value }
                    if (valid) s.copy(defaultNotifSoundKey = value) else {
                        matched = false; s
                    }
                }
                "defaultSnoozeMinutes" -> s.copy(
                    defaultSnoozeMinutes = (value.toIntOrNull() ?: s.defaultSnoozeMinutes).coerceIn(1, 240)
                )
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
                else -> {
                    matched = false
                    s
                }
            }
        }
        if (!matched) {
            return AppliedActionBadge(label = "Unknown setting: $key", succeeded = false)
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
    ): Pair<Long?, Boolean> {
        if (dueInMinutes != null && dueInMinutes > 0) {
            return (System.currentTimeMillis() + dueInMinutes.toLong() * 60_000L) to true
        }
        val clean = dueIso?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            ?: return null to false
        return parseLocalIsoToMillis(clean, hasExactTime)
    }

    private fun parseLocalIsoToMillis(iso: String, hasExactTime: Boolean): Pair<Long?, Boolean> {
        val clean = iso.trim()
        val lower = clean.lowercase(Locale.US)
        val now = System.currentTimeMillis()

        // Handle keyword/relative strings defensively in case the model puts one in dueIso
        if (lower == "now") return now to true
        if (lower == "today") return endOfDayMillis(offsetDays = 0) to false
        if (lower == "tomorrow") return endOfDayMillis(offsetDays = 1) to false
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
                    if (timeInMillis < now - 5L * 60_000L) add(Calendar.DAY_OF_YEAR, 1)
                }
                return cal.timeInMillis to true
            } catch (_: Exception) {
                // Not a time-only string
            }
        }

        // Try ISO-8601 with optional timezone/milliseconds, then standard local formats
        val tzFormats = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSSX",
            "yyyy-MM-dd'T'HH:mm:ssX",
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
                "yyyy-MM-dd",
            )
        } else {
            listOf("yyyy-MM-dd", "yyyy-MM-dd HH:mm")
        }
        for (pattern in formats) {
            try {
                val fmt = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }
                val date = fmt.parse(normalized) ?: continue
                if (pattern == "yyyy-MM-dd") {
                    // Date-only tasks stay in "Today" all day instead of turning overdue after 9:00 AM.
                    val cal = Calendar.getInstance().apply {
                        time = date
                        set(Calendar.HOUR_OF_DAY, 23)
                        set(Calendar.MINUTE, 59)
                        set(Calendar.SECOND, 59)
                        set(Calendar.MILLISECOND, 0)
                    }
                    return cal.timeInMillis to false
                }
                return date.time to hasExactTime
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
                    set(Calendar.HOUR_OF_DAY, 23)
                    set(Calendar.MINUTE, 59)
                    set(Calendar.SECOND, 59)
                    set(Calendar.MILLISECOND, 0)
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
    ): com.example.data.local.TaskWithDetails? {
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

    private fun shiftCustomNagScheduleJson(rawJson: String, deltaMillis: Long): String {
        val steps = NagCurveHelper.parseCustomSteps(rawJson)
        if (steps.isEmpty()) return rawJson
        return NagCurveHelper.serializeCustomSteps(
            steps.map { (it.triggerAtMillis + deltaMillis) to it.deliveryMode }
        )
    }

    private fun endOfDayMillis(offsetDays: Int): Long = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, offsetDays)
        set(Calendar.HOUR_OF_DAY, 23)
        set(Calendar.MINUTE, 59)
        set(Calendar.SECOND, 59)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}
