package com.jarvis.assistant.viewmodel

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jarvis.assistant.JarvisApplication
import com.jarvis.assistant.automation.JarvisAccessibilityService
import com.jarvis.assistant.data.ChatMessage
import com.jarvis.assistant.data.JarvisSettings
import com.jarvis.assistant.data.MessageRole
import com.jarvis.assistant.data.model.ActionExecutionRecord
import com.jarvis.assistant.data.model.ActionStatus
import com.jarvis.assistant.data.model.ConfirmationType
import com.jarvis.assistant.data.model.GroundingSource
import com.jarvis.assistant.data.model.MemoryItem
import com.jarvis.assistant.data.model.PendingConfirmation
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
    val hasCustomGeminiKey: Boolean = false,
    val usingBuildConfigGeminiKey: Boolean = false,
    val flashlightOn: Boolean = false
) {
    val activeConfirmation: PendingConfirmation?
        get() = pendingConfirmations.firstOrNull()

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
    private val toolExecutor = app.toolExecutor
    private val spotifyAuth = app.spotifyAuthManager
    private val spotifyRepo = app.spotifyRepository
    private val phoneController = app.phoneController
    private val reminderScheduler = app.reminderScheduler
    private val weatherRepo = app.weatherRepository

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    private val _transient = MutableStateFlow(JarvisUiState())

    private val dataFlow = combine(
        localStore.tasksFlow,
        localStore.remindersFlow,
        localStore.memoriesFlow
    ) { tasks, reminders, memories -> Triple(tasks, reminders, memories) }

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
    ) { messages, transient, settings, (tasks, reminders, memories), services ->
        transient.copy(
            messages = messages,
            settings = settings,
            tasks = tasks,
            reminders = reminders,
            memories = memories,
            spotifyAuth = services.spotify,
            wakeWordRunning = services.wakeRunning,
            wakeWordStatus = services.wakeStatus,
            accessibilityConnected = services.accessibilityConnected ||
                JarvisAccessibilityService.isEnabledInSettings(app),
            hasCustomGeminiKey = credentialStore.hasCustomGeminiKey(),
            usingBuildConfigGeminiKey = credentialStore.isUsingBuildConfigGeminiKey()
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = JarvisUiState()
    )

    private data class ServiceStatuses(
        val spotify: SpotifyAuthStatus,
        val wakeRunning: Boolean,
        val wakeStatus: String,
        val accessibilityConnected: Boolean
    )

    private val voiceManager = VoiceManager(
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
            _transient.update { it.copy(errorMessage = err) }
            WakeWordService.resume(app)
        },
        onSpeakingChanged = { speaking ->
            _transient.update { it.copy(isSpeaking = speaking) }
            if (speaking) {
                WakeWordService.pause(app)
            } else if (!_transient.value.isListening) {
                WakeWordService.resume(app)
            }
        }
    )

    init {
        viewModelScope.launch {
            val saved = settingsStore.chatHistoryFlow.first()
            if (saved.isNotEmpty()) {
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
            voiceManager.stopListening()
        } else {
            val locale = uiState.value.settings.recognitionLocale
            voiceManager.startListening(locale)
        }
    }

    fun stopSpeaking() {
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
                val result = geminiRepository.runAgentTurn(
                    history = historySnapshot,
                    userPreferredName = currentSettings.userPreferredName,
                    memories = currentMemories,
                    defaultCity = currentSettings.defaultCity,
                    onTextChunk = { chunk ->
                        if (currentSettings.typingAnimationEnabled) {
                            for (ch in chunk) {
                                buffer.append(ch)
                                updateAssistantMessage(assistantId) { it.copy(text = buffer.toString()) }
                                delay(6)
                            }
                        } else {
                            buffer.append(chunk)
                            updateAssistantMessage(assistantId) { it.copy(text = buffer.toString()) }
                        }
                    },
                    onActionRecord = { record ->
                        updateAssistantMessage(assistantId) { it.copy(actions = it.actions + record) }
                    },
                    onPendingConfirmation = { confirmation ->
                        _transient.update { it.copy(pendingConfirmations = it.pendingConfirmations + confirmation) }
                    },
                    onSources = { sources ->
                        updateAssistantMessage(assistantId) { it.copy(sources = sources) }
                    }
                )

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

                if (currentSettings.voiceRepliesEnabled && currentSettings.autoSpeakResponses) {
                    voiceManager.speak(
                        text = finalReply,
                        rate = currentSettings.speechRate,
                        pitch = currentSettings.speechPitch,
                        fallbackLocaleTag = currentSettings.recognitionLocale
                    )
                }
            } catch (e: Exception) {
                _messages.update { list -> list.filterNot { it.id == assistantId && it.text.isBlank() && it.actions.isEmpty() } }
                _transient.update {
                    it.copy(errorMessage = e.message ?: "Unable to reach JARVIS core.")
                }
            } finally {
                _transient.update {
                    it.copy(isThinking = false, streamingMessageId = null)
                }
            }
        }
    }

    fun confirmPendingAction(editedMessage: String?) {
        val current = _transient.value.activeConfirmation ?: return
        _transient.update { it.copy(pendingConfirmations = it.pendingConfirmations.drop(1)) }

        viewModelScope.launch {
            val autoSend = uiState.value.settings.whatsAppAutoSendWithAccessibility
            val outcome = toolExecutor.executeConfirmedAction(
                confirmation = current,
                editedMessage = editedMessage,
                attemptWhatsAppAutoSend = autoSend
            )
            val record = ActionExecutionRecord(
                id = UUID.randomUUID().toString(),
                toolName = current.type.name.lowercase(),
                label = outcome.label,
                status = outcome.status,
                summary = outcome.message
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

    // --- Credentials & Wake Word ---
    fun saveGeminiApiKey(key: String) {
        if (key.isBlank()) {
            credentialStore.clearCustomGeminiApiKey()
            showBanner("Cleared custom Gemini API key.")
        } else {
            credentialStore.setCustomGeminiApiKey(key)
            showBanner("Gemini API key saved securely (Keystore encrypted).")
        }
        _transient.update { it.copy() }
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
