package com.jarvis.assistant.viewmodel

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jarvis.assistant.JarvisApplication
import com.jarvis.assistant.ai.ApiConnectionTester
import com.jarvis.assistant.automation.JarvisAccessibilityService
import com.jarvis.assistant.data.ChatMessage
import com.jarvis.assistant.data.JarvisSettings
import com.jarvis.assistant.data.MessageRole
import com.jarvis.assistant.data.model.ActionExecutionRecord
import com.jarvis.assistant.data.model.ActionStatus
import com.jarvis.assistant.data.model.AiProvider
import com.jarvis.assistant.data.model.CommandHistoryEntry
import com.jarvis.assistant.data.model.ConfirmationType
import com.jarvis.assistant.data.model.ConnectionState
import com.jarvis.assistant.data.model.MemoryItem
import com.jarvis.assistant.data.model.PendingConfirmation
import com.jarvis.assistant.data.model.ProviderStatus
import com.jarvis.assistant.data.model.ReminderItem
import com.jarvis.assistant.data.model.SpotifyPlaybackState
import com.jarvis.assistant.data.model.SpotifyPlaylist
import com.jarvis.assistant.data.model.SpotifyTrack
import com.jarvis.assistant.data.model.TaskItem
import com.jarvis.assistant.data.model.TaskPriority
import com.jarvis.assistant.data.model.WeatherSnapshot
import com.jarvis.assistant.integrations.spotify.SpotifyAuthStatus
import com.jarvis.assistant.ui.components.CoreState
import com.jarvis.assistant.voice.VoiceManager
import com.jarvis.assistant.voice.WakeWordService
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

data class JarvisUiState(
    val messages: List<ChatMessage> = emptyList(),
    val inputText: String = "",
    val streamingMessageId: String? = null,
    val isThinking: Boolean = false,
    val isListening: Boolean = false,
    val isSpeaking: Boolean = false,
    val audioLevel: Float = 0f,
    val errorMessage: String? = null,
    val statusBanner: String? = null,
    val formattedTime: String = "",
    val formattedDate: String = "",
    val settings: JarvisSettings = JarvisSettings(),
    val tasks: List<TaskItem> = emptyList(),
    val reminders: List<ReminderItem> = emptyList(),
    val memories: List<MemoryItem> = emptyList(),
    val commandHistory: List<CommandHistoryEntry> = emptyList(),
    val pendingConfirmations: List<PendingConfirmation> = emptyList(),
    val weather: WeatherSnapshot? = null,
    val isLoadingWeather: Boolean = false,
    val spotifyAuth: SpotifyAuthStatus = SpotifyAuthStatus(),
    val spotifyPlayback: SpotifyPlaybackState? = null,
    val spotifySearchResults: List<SpotifyTrack> = emptyList(),
    val spotifyPlaylists: List<SpotifyPlaylist> = emptyList(),
    val wakeWordRunning: Boolean = false,
    val wakeWordStatus: String = "Stopped",
    val accessibilityConnected: Boolean = false,
    val batteryUnrestricted: Boolean = false,
    val activeProvider: AiProvider = AiProvider.GEMINI,
    val geminiModel: String = AiProvider.GEMINI.defaultModel,
    val openAiModel: String = AiProvider.OPENAI.defaultModel,
    val geminiModels: List<String> = ApiConnectionTester.fallbackModels(AiProvider.GEMINI),
    val openAiModels: List<String> = ApiConnectionTester.fallbackModels(AiProvider.OPENAI),
    val geminiStatus: ProviderStatus = ProviderStatus(),
    val openAiStatus: ProviderStatus = ProviderStatus(),
    val geminiMaskedKey: String = "",
    val openAiMaskedKey: String = "",
    val geminiKeySource: String = "No key configured",
    val openAiKeySource: String = "No key configured",
    val usingInMemoryKeystoreFallback: Boolean = false,
    val keystoreWarning: String? = null,
    val hasCustomGeminiKey: Boolean = false,
    val usingBuildConfigGeminiKey: Boolean = false,
    val hasOpenAiKey: Boolean = false,
    val flashlightOn: Boolean = false
) {
    val activeConfirmation: PendingConfirmation?
        get() = pendingConfirmations.firstOrNull()

    val activeModelName: String
        get() = if (activeProvider == AiProvider.GEMINI) geminiModel else openAiModel

    val activeProviderStatus: ProviderStatus
        get() = if (activeProvider == AiProvider.GEMINI) geminiStatus else openAiStatus

    val hasActiveProviderKey: Boolean
        get() = when (activeProvider) {
            AiProvider.GEMINI -> hasCustomGeminiKey || usingBuildConfigGeminiKey
            AiProvider.OPENAI -> hasOpenAiKey
        }

    val coreState: CoreState
        get() = when {
            activeConfirmation != null -> CoreState.CONFIRMING
            errorMessage != null -> CoreState.ERROR
            isListening -> CoreState.LISTENING
            isThinking || streamingMessageId != null -> CoreState.THINKING
            isSpeaking -> CoreState.SPEAKING
            else -> CoreState.IDLE
        }
}

class JarvisViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as JarvisApplication
    private val settingsStore = app.settingsStore
    private val localStore = app.localStore
    private val credentialStore = app.credentialStore
    private val geminiRepository = app.geminiRepository
    private val openAiRepository = app.openAiRepository
    private val apiConnectionTester = app.apiConnectionTester
    private val toolExecutor = app.toolExecutor
    private val spotifyAuth = app.spotifyAuthManager
    private val spotifyRepo = app.spotifyRepository
    private val phoneController = app.phoneController
    private val reminderScheduler = app.reminderScheduler
    private val weatherRepo = app.weatherRepository

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    private val _transient = MutableStateFlow(
        JarvisUiState(
            activeProvider = credentialStore.getActiveProvider(),
            geminiModel = credentialStore.getGeminiModel(),
            openAiModel = credentialStore.getOpenAiModel(),
            geminiMaskedKey = credentialStore.getMaskedKey(AiProvider.GEMINI),
            openAiMaskedKey = credentialStore.getMaskedKey(AiProvider.OPENAI),
            geminiKeySource = credentialStore.getKeySourceLabel(AiProvider.GEMINI),
            openAiKeySource = credentialStore.getKeySourceLabel(AiProvider.OPENAI),
            usingInMemoryKeystoreFallback = credentialStore.usingInMemoryFallback,
            keystoreWarning = credentialStore.storageInitError,
            hasCustomGeminiKey = credentialStore.hasCustomGeminiKey(),
            usingBuildConfigGeminiKey = credentialStore.isUsingBuildConfigGeminiKey(),
            hasOpenAiKey = credentialStore.hasOpenAiKey()
        )
    )

    private var awaitAutoRelistenAfterSpeech = false

    private val dataFlow = combine(
        localStore.tasksFlow,
        localStore.remindersFlow,
        localStore.memoriesFlow,
        localStore.commandHistoryFlow
    ) { tasks, reminders, memories, cmdHistory ->
        DataBundle(tasks, reminders, memories, cmdHistory)
    }

    private val serviceStatusFlow = combine(
        spotifyAuth.authStatus,
        WakeWordService.isRunning,
        WakeWordService.lastStatus,
        JarvisAccessibilityService.isConnected
    ) { spotify, wakeRun, wakeStatus, access ->
        ServiceStatuses(spotify, wakeRun, wakeStatus, access)
    }

    val uiState: StateFlow<JarvisUiState> = combine(
        _messages,
        _transient,
        settingsStore.settingsFlow,
        dataFlow,
        serviceStatusFlow
    ) { messages, transient, settings, data, services ->
        transient.copy(
            messages = messages,
            settings = settings,
            tasks = data.tasks,
            reminders = data.reminders,
            memories = data.memories,
            commandHistory = data.commandHistory,
            spotifyAuth = services.spotify,
            wakeWordRunning = services.wakeRunning,
            wakeWordStatus = services.wakeStatus,
            accessibilityConnected = services.accessibilityConnected ||
                JarvisAccessibilityService.isEnabledInSettings(app),
            batteryUnrestricted = runCatching { phoneController.isIgnoringBatteryOptimizations() }.getOrDefault(false),
            activeProvider = credentialStore.getActiveProvider(),
            geminiModel = credentialStore.getGeminiModel(),
            openAiModel = credentialStore.getOpenAiModel(),
            geminiMaskedKey = credentialStore.getMaskedKey(AiProvider.GEMINI),
            openAiMaskedKey = credentialStore.getMaskedKey(AiProvider.OPENAI),
            geminiKeySource = credentialStore.getKeySourceLabel(AiProvider.GEMINI),
            openAiKeySource = credentialStore.getKeySourceLabel(AiProvider.OPENAI),
            usingInMemoryKeystoreFallback = credentialStore.usingInMemoryFallback,
            keystoreWarning = credentialStore.storageInitError,
            hasCustomGeminiKey = credentialStore.hasCustomGeminiKey(),
            usingBuildConfigGeminiKey = credentialStore.isUsingBuildConfigGeminiKey(),
            hasOpenAiKey = credentialStore.hasOpenAiKey()
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = _transient.value
    )

    private data class DataBundle(
        val tasks: List<TaskItem>,
        val reminders: List<ReminderItem>,
        val memories: List<MemoryItem>,
        val commandHistory: List<CommandHistoryEntry>
    )

    private data class ServiceStatuses(
        val spotify: SpotifyAuthStatus,
        val wakeRunning: Boolean,
        val wakeStatus: String,
        val accessibilityConnected: Boolean
    )

    private val voiceManager: VoiceManager = VoiceManager(
        context = application,
        onListeningChanged = { listening ->
            _transient.update { it.copy(isListening = listening) }
            if (listening) {
                WakeWordService.pause(app)
            } else if (!_transient.value.isSpeaking) {
                WakeWordService.resume(app)
            }
        },
        onRmsLevelChanged = { level ->
            _transient.update { it.copy(audioLevel = level) }
        },
        onPartialResult = { partial ->
            _transient.update { it.copy(inputText = partial, errorMessage = null) }
        },
        onFinalResult = { finalText ->
            _transient.update { it.copy(inputText = "") }
            sendMessage(finalText)
        },
        onSpeechError = { err ->
            awaitAutoRelistenAfterSpeech = false
            _transient.update { it.copy(errorMessage = err) }
            WakeWordService.resume(app)
        },
        onSpeakingChanged = { speaking ->
            _transient.update { it.copy(isSpeaking = speaking) }
            if (speaking) {
                WakeWordService.pause(app)
            } else {
                if (awaitAutoRelistenAfterSpeech &&
                    uiState.value.settings.handsFreeAutoRelisten &&
                    _transient.value.activeConfirmation == null &&
                    !_transient.value.isListening
                ) {
                    awaitAutoRelistenAfterSpeech = false
                    viewModelScope.launch {
                        delay(450)
                        if (!_transient.value.isSpeaking && !_transient.value.isThinking &&
                            _transient.value.activeConfirmation == null
                        ) {
                            startListeningNow()
                        }
                    }
                } else if (!_transient.value.isListening) {
                    WakeWordService.resume(app)
                }
            }
        }
    )

    private fun startListeningNow() {
        voiceManager.startListening(uiState.value.settings.recognitionLocale)
    }

    init {
        viewModelScope.launch {
            val saved = settingsStore.chatHistoryFlow.first()
            if (_messages.value.isEmpty() && saved.isNotEmpty()) {
                _messages.value = saved
            }
        }
        viewModelScope.launch {
            WakeWordService.wakeEvents.collect { trailing ->
                handleWakeWordCommand(trailing)
            }
        }
        spotifyAuth.refreshStatus()
        startClockLoop()
    }

    private fun startClockLoop() {
        val timeFmt = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.getDefault())
        val dateFmt = DateTimeFormatter.ofPattern("EEEE, d MMM yyyy", Locale.getDefault())
        viewModelScope.launch {
            while (true) {
                val now = ZonedDateTime.now()
                _transient.update {
                    it.copy(
                        formattedTime = now.format(timeFmt),
                        formattedDate = now.format(dateFmt)
                    )
                }
                delay(1000)
            }
        }
    }

    fun handleWakeWordCommand(trailingCommand: String) {
        if (trailingCommand.isNotBlank()) {
            sendMessage(trailingCommand)
        } else {
            val locale = uiState.value.settings.recognitionLocale
            voiceManager.startListening(locale)
        }
    }

    fun onInputChanged(text: String) {
        _transient.update { it.copy(inputText = text, errorMessage = null) }
    }

    fun toggleListening() {
        if (_transient.value.isListening) {
            awaitAutoRelistenAfterSpeech = false
            voiceManager.stopListening()
        } else {
            val locale = uiState.value.settings.recognitionLocale
            voiceManager.startListening(locale)
        }
    }

    fun stopSpeaking() {
        awaitAutoRelistenAfterSpeech = false
        voiceManager.stopSpeaking()
    }

    fun clearError() {
        _transient.update { it.copy(errorMessage = null) }
    }

    fun clearBanner() {
        _transient.update { it.copy(statusBanner = null) }
    }

    fun showBanner(message: String) {
        _transient.update { it.copy(statusBanner = message) }
    }

    fun sendMessage(overrideText: String? = null) {
        val prompt = (overrideText ?: _transient.value.inputText).trim()
        if (prompt.isEmpty() || _transient.value.isThinking) return

        voiceManager.stopSpeaking()
        val provider = credentialStore.getActiveProvider()

        val userMsg = ChatMessage(
            id = UUID.randomUUID().toString(),
            role = MessageRole.USER,
            text = prompt,
            timestampMillis = System.currentTimeMillis()
        )
        val assistantId = UUID.randomUUID().toString()
        val assistantPlaceholder = ChatMessage(
            id = assistantId,
            role = MessageRole.ASSISTANT,
            text = "",
            timestampMillis = System.currentTimeMillis()
        )

        val historySnapshot = _messages.value + userMsg
        _messages.value = historySnapshot + assistantPlaceholder
        _transient.update {
            it.copy(
                inputText = "",
                isThinking = true,
                streamingMessageId = assistantId,
                errorMessage = null
            )
        }

        viewModelScope.launch {
            val currentSettings = uiState.value.settings
            val currentMemories = localStore.getMemories()
            val buffer = StringBuilder()

            try {
                val onChunk: suspend (String) -> Unit = { chunk ->
                    if (currentSettings.typingAnimationEnabled) {
                        for (ch in chunk) {
                            buffer.append(ch)
                            updateAssistantMessage(assistantId) { it.copy(text = buffer.toString()) }
                            delay(5)
                        }
                    } else {
                        buffer.append(chunk)
                        updateAssistantMessage(assistantId) { it.copy(text = buffer.toString()) }
                    }
                }
                val onAction: suspend (ActionExecutionRecord) -> Unit = { record ->
                    updateAssistantMessage(assistantId) { it.copy(actions = it.actions + record) }
                    localStore.recordCommandHistory(
                        CommandHistoryEntry(
                            id = record.id,
                            timestampMillis = record.timestampMillis,
                            prompt = prompt,
                            provider = provider,
                            toolName = record.toolName,
                            label = record.label,
                            status = record.status,
                            summary = record.summary
                        )
                    )
                }
                val onConfirm: suspend (PendingConfirmation) -> Unit = { confirmation ->
                    _transient.update { it.copy(pendingConfirmations = it.pendingConfirmations + confirmation) }
                }

                val result = when (provider) {
                    AiProvider.GEMINI -> geminiRepository.runAgentTurn(
                        history = historySnapshot,
                        userPreferredName = currentSettings.userPreferredName,
                        memories = currentMemories,
                        defaultCity = currentSettings.defaultCity,
                        enableWebSearch = currentSettings.geminiWebSearchEnabled,
                        enableActionTools = currentSettings.actionToolsEnabled,
                        onTextChunk = onChunk,
                        onActionRecord = onAction,
                        onPendingConfirmation = onConfirm,
                        onSources = { sources ->
                            updateAssistantMessage(assistantId) { it.copy(sources = sources) }
                        }
                    )
                    AiProvider.OPENAI -> openAiRepository.runAgentTurn(
                        history = historySnapshot,
                        userPreferredName = currentSettings.userPreferredName,
                        memories = currentMemories,
                        defaultCity = currentSettings.defaultCity,
                        enableActionTools = currentSettings.actionToolsEnabled,
                        onTextChunk = onChunk,
                        onActionRecord = onAction,
                        onPendingConfirmation = onConfirm,
                        onSources = { }
                    )
                }

                val finalReply = result.finalText.ifBlank {
                    when {
                        result.pendingConfirmations.isNotEmpty() -> "Please review and confirm the pending action."
                        result.executedActions.isNotEmpty() -> result.executedActions.last().summary
                        else -> "No response received."
                    }
                }

                updateAssistantMessage(assistantId) {
                    it.copy(
                        text = finalReply,
                        actions = if (result.executedActions.isNotEmpty()) result.executedActions else it.actions,
                        sources = if (result.sources.isNotEmpty()) result.sources else it.sources
                    )
                }
                settingsStore.saveHistory(_messages.value)

                val okStatus = ProviderStatus(
                    state = ConnectionState.CONNECTED,
                    message = "Last chat response succeeded on ${if (provider == AiProvider.GEMINI) credentialStore.getGeminiModel() else credentialStore.getOpenAiModel()}",
                    checkedAtMillis = System.currentTimeMillis(),
                    httpCode = 200,
                    modelTested = if (provider == AiProvider.GEMINI) credentialStore.getGeminiModel() else credentialStore.getOpenAiModel(),
                    keySource = credentialStore.getKeySourceLabel(provider),
                    maskedKeyUsed = credentialStore.getMaskedKey(provider),
                    stageSummary = "Chat stream HTTP 200"
                )
                _transient.update {
                    if (provider == AiProvider.GEMINI) it.copy(geminiStatus = okStatus)
                    else it.copy(openAiStatus = okStatus)
                }

                if (currentSettings.voiceRepliesEnabled && currentSettings.autoSpeakResponses) {
                    awaitAutoRelistenAfterSpeech =
                        currentSettings.handsFreeAutoRelisten && result.pendingConfirmations.isEmpty()
                    voiceManager.speak(
                        text = finalReply,
                        rate = currentSettings.speechRate,
                        pitch = currentSettings.speechPitch,
                        fallbackLocaleTag = currentSettings.recognitionLocale
                    )
                }
            } catch (e: com.jarvis.assistant.data.ApiRequestException) {
                awaitAutoRelistenAfterSpeech = false
                _messages.update { list -> list.filterNot { it.id == assistantId && it.text.isBlank() && it.actions.isEmpty() } }
                val failStatus = ProviderStatus(
                    state = e.classified.state,
                    message = e.classified.userMessage,
                    checkedAtMillis = System.currentTimeMillis(),
                    httpCode = e.classified.httpCode,
                    errorCode = e.classified.errorCode,
                    errorDetails = e.classified.errorDetails,
                    endpoint = e.endpoint,
                    modelTested = e.model,
                    keySource = e.keySource,
                    maskedKeyUsed = e.maskedKey,
                    stageSummary = "Live chat request HTTP ${e.classified.httpCode} (no auto-retry)"
                )
                _transient.update {
                    it.copy(
                        errorMessage = e.classified.userMessage,
                        geminiStatus = if (provider == AiProvider.GEMINI) failStatus else it.geminiStatus,
                        openAiStatus = if (provider == AiProvider.OPENAI) failStatus else it.openAiStatus
                    )
                }
            } catch (e: Exception) {
                awaitAutoRelistenAfterSpeech = false
                _messages.update { list -> list.filterNot { it.id == assistantId && it.text.isBlank() && it.actions.isEmpty() } }
                _transient.update {
                    it.copy(errorMessage = e.message ?: "Unable to reach ${provider.displayName}.")
                }
            } finally {
                _transient.update {
                    it.copy(isThinking = false, streamingMessageId = null)
                }
            }
        }
    }

    // --- API Key Manager ---
    fun selectAiProvider(provider: AiProvider) {
        credentialStore.setActiveProvider(provider)
        _transient.update {
            it.copy(
                activeProvider = provider,
                errorMessage = null,
                statusBanner = "Switched AI provider to ${provider.displayName} (${if (provider == AiProvider.GEMINI) credentialStore.getGeminiModel() else credentialStore.getOpenAiModel()})."
            )
        }
    }

    fun saveApiKey(provider: AiProvider, rawKey: String) {
        when (provider) {
            AiProvider.GEMINI -> credentialStore.setCustomGeminiApiKey(rawKey)
            AiProvider.OPENAI -> credentialStore.setOpenAiApiKey(rawKey)
        }
        val resetStatus = ProviderStatus(
            state = ConnectionState.NOT_TESTED,
            message = "Key saved — tap Test to verify auth & generation.",
            keySource = credentialStore.getKeySourceLabel(provider),
            maskedKeyUsed = credentialStore.getMaskedKey(provider)
        )
        _transient.update {
            it.copy(
                errorMessage = null,
                geminiMaskedKey = credentialStore.getMaskedKey(AiProvider.GEMINI),
                openAiMaskedKey = credentialStore.getMaskedKey(AiProvider.OPENAI),
                geminiKeySource = credentialStore.getKeySourceLabel(AiProvider.GEMINI),
                openAiKeySource = credentialStore.getKeySourceLabel(AiProvider.OPENAI),
                hasCustomGeminiKey = credentialStore.hasCustomGeminiKey(),
                usingBuildConfigGeminiKey = credentialStore.isUsingBuildConfigGeminiKey(),
                hasOpenAiKey = credentialStore.hasOpenAiKey(),
                geminiStatus = if (provider == AiProvider.GEMINI) resetStatus else it.geminiStatus,
                openAiStatus = if (provider == AiProvider.OPENAI) resetStatus else it.openAiStatus,
                statusBanner = "${provider.displayName} API key encrypted and saved (${credentialStore.getMaskedKey(provider)})."
            )
        }
    }

    fun deleteApiKey(provider: AiProvider) {
        when (provider) {
            AiProvider.GEMINI -> credentialStore.clearCustomGeminiApiKey()
            AiProvider.OPENAI -> credentialStore.clearOpenAiApiKey()
        }
        val resetStatus = ProviderStatus(
            state = ConnectionState.NOT_TESTED,
            message = "Key deleted.",
            keySource = credentialStore.getKeySourceLabel(provider),
            maskedKeyUsed = ""
        )
        _transient.update {
            it.copy(
                errorMessage = null,
                geminiMaskedKey = credentialStore.getMaskedKey(AiProvider.GEMINI),
                openAiMaskedKey = credentialStore.getMaskedKey(AiProvider.OPENAI),
                geminiKeySource = credentialStore.getKeySourceLabel(AiProvider.GEMINI),
                openAiKeySource = credentialStore.getKeySourceLabel(AiProvider.OPENAI),
                hasCustomGeminiKey = credentialStore.hasCustomGeminiKey(),
                usingBuildConfigGeminiKey = credentialStore.isUsingBuildConfigGeminiKey(),
                hasOpenAiKey = credentialStore.hasOpenAiKey(),
                geminiStatus = if (provider == AiProvider.GEMINI) resetStatus else it.geminiStatus,
                openAiStatus = if (provider == AiProvider.OPENAI) resetStatus else it.openAiStatus,
                statusBanner = "${provider.displayName} API key removed."
            )
        }
    }

    fun testApiConnection(provider: AiProvider, draftKey: String? = null) {
        val currentStatus = if (provider == AiProvider.GEMINI) _transient.value.geminiStatus else _transient.value.openAiStatus
        if (currentStatus.state == ConnectionState.TESTING) return

        val usingDraft = !draftKey.isNullOrBlank()
        val keyToTest = if (usingDraft) {
            draftKey!!.trim()
        } else {
            credentialStore.getApiKey(provider)
        }
        val keySource = if (usingDraft) {
            "Unsaved draft key"
        } else {
            credentialStore.getKeySourceLabel(provider)
        }
        val model = if (provider == AiProvider.GEMINI) credentialStore.getGeminiModel() else credentialStore.getOpenAiModel()

        val testingStatus = ProviderStatus(
            state = ConnectionState.TESTING,
            message = "Testing ${provider.displayName} ($model) — Stage 1 /models + Stage 2 generation...",
            modelTested = model,
            keySource = keySource
        )
        _transient.update {
            if (provider == AiProvider.GEMINI) it.copy(geminiStatus = testingStatus)
            else it.copy(openAiStatus = testingStatus)
        }
        viewModelScope.launch {
            val result = apiConnectionTester.testProvider(
                provider = provider,
                apiKey = keyToTest,
                selectedModel = model,
                keySource = keySource
            )
            _transient.update {
                if (provider == AiProvider.GEMINI) {
                    it.copy(
                        geminiStatus = result.status,
                        geminiModels = result.availableModels
                    )
                } else {
                    it.copy(
                        openAiStatus = result.status,
                        openAiModels = result.availableModels
                    )
                }
            }
        }
    }

    fun selectModel(provider: AiProvider, modelId: String) {
        val clean = modelId.trim()
        if (clean.isBlank()) return
        when (provider) {
            AiProvider.GEMINI -> credentialStore.setGeminiModel(clean)
            AiProvider.OPENAI -> credentialStore.setOpenAiModel(clean)
        }
        _transient.update {
            it.copy(
                geminiModel = credentialStore.getGeminiModel(),
                openAiModel = credentialStore.getOpenAiModel(),
                statusBanner = "${provider.displayName} model set to $clean."
            )
        }
    }

    fun clearCommandHistory() {
        viewModelScope.launch {
            localStore.clearCommandHistory()
            showBanner("Command execution history cleared.")
        }
    }

    fun confirmPendingAction(editedMessage: String?) {
        val current = _transient.value.activeConfirmation ?: return
        _transient.update { it.copy(pendingConfirmations = it.pendingConfirmations.drop(1)) }

        viewModelScope.launch {
            val autoSend = uiState.value.settings.whatsAppAutoSendWithAccessibility
            val allowDirectCall = uiState.value.settings.directCallWithPermission
            val outcome = toolExecutor.executeConfirmedAction(
                confirmation = current,
                editedMessage = editedMessage,
                attemptWhatsAppAutoSend = autoSend,
                allowDirectCall = allowDirectCall
            )
            val record = ActionExecutionRecord(
                id = UUID.randomUUID().toString(),
                toolName = current.type.name.lowercase(),
                label = outcome.label,
                status = outcome.status,
                summary = outcome.message
            )
            localStore.recordCommandHistory(
                CommandHistoryEntry(
                    id = record.id,
                    timestampMillis = record.timestampMillis,
                    prompt = "Confirmed: ${current.title}",
                    provider = credentialStore.getActiveProvider(),
                    toolName = record.toolName,
                    label = record.label,
                    status = record.status,
                    summary = record.summary
                )
            )
            appendSystemActionMessage(outcome.message, listOf(record))
            if (uiState.value.settings.voiceRepliesEnabled && uiState.value.settings.autoSpeakResponses) {
                voiceManager.speak(
                    text = outcome.message,
                    rate = uiState.value.settings.speechRate,
                    pitch = uiState.value.settings.speechPitch,
                    fallbackLocaleTag = uiState.value.settings.recognitionLocale
                )
            }
        }
    }

    fun cancelPendingAction() {
        val current = _transient.value.activeConfirmation ?: return
        _transient.update {
            it.copy(
                pendingConfirmations = it.pendingConfirmations.drop(1),
                statusBanner = "Cancelled: ${current.title}"
            )
        }
    }

    fun requestWhatsAppCompose(recipient: String, phone: String, message: String) {
        if (message.isBlank()) {
            _transient.update { it.copy(errorMessage = "Enter a message draft first.") }
            return
        }
        val conf = PendingConfirmation(
            id = UUID.randomUUID().toString(),
            type = ConfirmationType.WHATSAPP_SEND,
            title = "Confirm WhatsApp Message",
            description = if (phone.isNotBlank()) {
                "Open WhatsApp chat with ${recipient.ifBlank { phone }} ($phone) and review before sending."
            } else {
                "Open WhatsApp with this drafted message so you can choose the chat."
            },
            confirmLabel = "Open in WhatsApp",
            recipient = recipient.ifBlank { null },
            phoneNumber = phone.ifBlank { null },
            messageDraft = message.trim()
        )
        _transient.update { it.copy(pendingConfirmations = it.pendingConfirmations + conf) }
    }

    // --- Tasks & Reminders ---
    fun addTask(title: String, notes: String = "", priority: TaskPriority = TaskPriority.NORMAL) {
        if (title.isBlank()) return
        viewModelScope.launch {
            localStore.addTask(title, notes, priority)
            showBanner("Task added.")
        }
    }

    fun toggleTask(taskId: String) {
        viewModelScope.launch { localStore.toggleTask(taskId) }
    }

    fun deleteTask(taskId: String) {
        viewModelScope.launch { localStore.deleteTask(taskId) }
    }

    fun addReminder(title: String, note: String = "", triggerAtMillis: Long) {
        if (title.isBlank()) return
        viewModelScope.launch {
            val r = localStore.addReminder(title, note, triggerAtMillis)
            val ok = reminderScheduler.schedule(r)
            showBanner(if (ok) "Reminder scheduled." else "Reminder saved (check exact alarm permission).")
        }
    }

    fun markReminderDone(reminderId: String) {
        viewModelScope.launch {
            reminderScheduler.cancel(reminderId)
            localStore.markReminderDone(reminderId)
        }
    }

    fun deleteReminder(reminderId: String) {
        viewModelScope.launch {
            reminderScheduler.cancel(reminderId)
            localStore.deleteReminder(reminderId)
        }
    }

    // --- Memories ---
    fun deleteMemory(memoryId: String) {
        viewModelScope.launch { localStore.deleteMemory(memoryId) }
    }

    fun clearAllMemories() {
        viewModelScope.launch {
            localStore.clearAllMemories()
            showBanner("All saved memories cleared.")
        }
    }

    // --- Weather ---
    fun fetchWeather(city: String = "") {
        viewModelScope.launch {
            _transient.update { it.copy(isLoadingWeather = true) }
            val query = city.trim().ifBlank { uiState.value.settings.defaultCity }
            weatherRepo.getWeatherByCity(query).fold(
                onSuccess = { snap -> _transient.update { it.copy(weather = snap, isLoadingWeather = false) } },
                onFailure = { e ->
                    _transient.update {
                        it.copy(
                            isLoadingWeather = false,
                            errorMessage = e.message ?: "Weather lookup failed."
                        )
                    }
                }
            )
        }
    }

    // --- Spotify ---
    fun startSpotifyAuth(activityContext: Context) {
        spotifyAuth.startAuthorization(activityContext).onFailure { e ->
            _transient.update { it.copy(errorMessage = e.message ?: "Could not start Spotify authorization.") }
        }
    }

    fun handleSpotifyRedirect(uri: Uri) {
        viewModelScope.launch {
            spotifyAuth.handleRedirectUri(uri).fold(
                onSuccess = { profile ->
                    showBanner("Spotify connected: $profile")
                    refreshSpotifyState()
                },
                onFailure = { e ->
                    _transient.update { it.copy(errorMessage = e.message ?: "Spotify connection failed.") }
                }
            )
        }
    }

    fun disconnectSpotify() {
        spotifyAuth.disconnect()
        _transient.update {
            it.copy(
                spotifyPlayback = null,
                spotifyPlaylists = emptyList(),
                spotifySearchResults = emptyList(),
                statusBanner = "Spotify disconnected."
            )
        }
    }

    fun refreshSpotifyState() {
        if (!credentialStore.isSpotifyConnected()) return
        viewModelScope.launch {
            spotifyRepo.getPlaybackState().onSuccess { state ->
                _transient.update { it.copy(spotifyPlayback = state) }
            }
            spotifyRepo.listPlaylists().onSuccess { lists ->
                _transient.update { it.copy(spotifyPlaylists = lists) }
            }
        }
    }

    fun searchSpotify(query: String) {
        if (query.isBlank()) return
        viewModelScope.launch {
            spotifyRepo.searchTracks(query, 6).fold(
                onSuccess = { tracks -> _transient.update { it.copy(spotifySearchResults = tracks) } },
                onFailure = { e -> _transient.update { it.copy(errorMessage = e.message) } }
            )
        }
    }

    fun playInSpotifyApp(query: String) {
        val res = phoneController.playInSpotifyApp(query)
        if (res.status == ActionStatus.SUCCEEDED || res.status == ActionStatus.OPENED_APP_AWAITING_USER) {
            showBanner(res.message)
        } else {
            _transient.update { it.copy(errorMessage = res.message) }
        }
    }

    fun sendMediaCommand(command: String) {
        val res = phoneController.sendMediaKeyCommand(command)
        if (res.status == ActionStatus.SUCCEEDED) showBanner(res.message)
        else _transient.update { it.copy(errorMessage = res.message) }
    }

    fun spotifyControl(command: String, trackUri: String? = null) {
        viewModelScope.launch {
            val res = spotifyRepo.controlPlayback(command, trackUri)
            if (res.status == ActionStatus.SUCCEEDED) {
                showBanner(res.message)
                delay(400)
                refreshSpotifyState()
            } else {
                _transient.update { it.copy(errorMessage = res.message) }
            }
        }
    }

    fun createSpotifyPlaylist(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            spotifyRepo.createPlaylist(name).fold(
                onSuccess = {
                    showBanner("Created playlist \"${it.name}\".")
                    refreshSpotifyState()
                },
                onFailure = { e -> _transient.update { it.copy(errorMessage = e.message) } }
            )
        }
    }

    fun addTrackToPlaylist(playlistId: String, trackUri: String) {
        viewModelScope.launch {
            spotifyRepo.addTracksToPlaylist(playlistId, listOf(trackUri)).fold(
                onSuccess = {
                    showBanner("Added track to playlist.")
                    refreshSpotifyState()
                },
                onFailure = { e -> _transient.update { it.copy(errorMessage = e.message) } }
            )
        }
    }

    // --- Phone Quick Controls ---
    fun toggleFlashlight() {
        val next = !_transient.value.flashlightOn
        val res = phoneController.setFlashlight(next)
        if (res.status == ActionStatus.SUCCEEDED) {
            _transient.update { it.copy(flashlightOn = next, statusBanner = res.message) }
        } else {
            _transient.update { it.copy(errorMessage = res.message) }
        }
    }

    fun adjustVolume(stream: String, action: String) {
        val res = phoneController.adjustVolume(stream, action, null)
        if (res.status == ActionStatus.SUCCEEDED) showBanner(res.message)
        else _transient.update { it.copy(errorMessage = res.message) }
    }

    fun openSettingsPanel(panel: String) {
        val res = phoneController.openSettingsScreen(panel)
        if (res.status != ActionStatus.SUCCEEDED) {
            _transient.update { it.copy(errorMessage = res.message) }
        }
    }

    fun openAccessibilitySettings() {
        phoneController.openAccessibilitySettings()
    }

    fun openBatteryOptimizationSettings() {
        phoneController.openBatteryOptimizationSettings()
    }

    fun saveSpotifyClientId(clientId: String) {
        credentialStore.setSpotifyClientId(clientId)
        spotifyAuth.refreshStatus()
        showBanner("Spotify Client ID updated.")
    }

    fun getSpotifyClientId(): String = credentialStore.getSpotifyClientId()

    fun setWakeWordEnabled(enabled: Boolean, hasMicPermission: Boolean) {
        if (enabled && !hasMicPermission) {
            _transient.update { it.copy(errorMessage = "Grant Microphone permission before enabling wake word.") }
            return
        }
        viewModelScope.launch {
            settingsStore.updateSettings { it.copy(wakeWordEnabled = enabled) }
            val s = uiState.value.settings
            if (enabled) {
                WakeWordService.start(app, s.recognitionLocale, s.wakePhrase)
            } else {
                WakeWordService.stop(app)
            }
        }
    }

    fun updateSettings(transform: (JarvisSettings) -> JarvisSettings) {
        viewModelScope.launch {
            settingsStore.updateSettings(transform)
            val next = settingsStore.settingsFlow.first()
            WakeWordService.updateConfig(app, next.recognitionLocale, next.wakePhrase)
        }
    }

    fun clearConversation() {
        awaitAutoRelistenAfterSpeech = false
        voiceManager.stopSpeaking()
        _messages.value = emptyList()
        viewModelScope.launch {
            settingsStore.clearHistory()
        }
    }

    private fun updateAssistantMessage(id: String, transform: (ChatMessage) -> ChatMessage) {
        _messages.update { list ->
            list.map { msg -> if (msg.id == id) transform(msg) else msg }
        }
    }

    private suspend fun appendSystemActionMessage(text: String, actions: List<ActionExecutionRecord>) {
        val msg = ChatMessage(
            id = UUID.randomUUID().toString(),
            role = MessageRole.ASSISTANT,
            text = text,
            timestampMillis = System.currentTimeMillis(),
            actions = actions
        )
        _messages.update { it + msg }
        settingsStore.saveHistory(_messages.value)
    }

    override fun onCleared() {
        super.onCleared()
        voiceManager.release()
    }
}
