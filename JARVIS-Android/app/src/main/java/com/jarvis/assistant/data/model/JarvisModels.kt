package com.jarvis.assistant.data.model

import org.json.JSONObject

enum class AiProvider(val displayName: String, val defaultModel: String) {
    GEMINI("Google Gemini", "gemini-3.8-flash"),
    OPENAI("OpenAI", "gpt-4o-mini")
}

enum class ConnectionState {
    NOT_TESTED,
    TESTING,
    CONNECTED,
    INVALID_KEY,
    QUOTA_EXCEEDED,
    BILLING_ERROR,
    ERROR
}

data class ProviderStatus(
    val state: ConnectionState = ConnectionState.NOT_TESTED,
    val message: String = "Not tested yet",
    val latencyMs: Long? = null,
    val checkedAtMillis: Long? = null,
    val httpCode: Int? = null,
    val errorCode: String? = null,
    val errorDetails: String? = null,
    val endpoint: String? = null,
    val modelTested: String? = null,
    val keySource: String? = null,
    val maskedKeyUsed: String? = null,
    val stageSummary: String? = null
)

data class CommandHistoryEntry(
    val id: String,
    val timestampMillis: Long,
    val prompt: String,
    val provider: AiProvider,
    val toolName: String,
    val label: String,
    val status: ActionStatus,
    val summary: String
)

enum class ActionStatus {
    SUCCEEDED,
    AWAITING_CONFIRMATION,
    OPENED_APP_AWAITING_USER,
    PERMISSION_REQUIRED,
    UNSUPPORTED,
    FAILED
}

data class ActionExecutionRecord(
    val id: String,
    val toolName: String,
    val label: String,
    val status: ActionStatus,
    val summary: String,
    val timestampMillis: Long = System.currentTimeMillis()
)

data class GroundingSource(
    val title: String,
    val url: String
)

data class ToolActionResult(
    val status: ActionStatus,
    val label: String,
    val message: String,
    val data: JSONObject = JSONObject(),
    val pendingConfirmation: PendingConfirmation? = null
) {
    fun toGeminiResponseJson(): JSONObject = JSONObject().apply {
        put("status", status.name.lowercase())
        put("succeeded", status == ActionStatus.SUCCEEDED)
        put("message", message)
        if (data.length() > 0) {
            put("details", data)
        }
    }
}

enum class ConfirmationType {
    WHATSAPP_SEND,
    PHONE_CALL,
    SAVE_MEMORY,
    DELETE_TASK,
    DELETE_REMINDER,
    CLOSE_APP,
    DEVICE_SETTING
}

data class PendingConfirmation(
    val id: String,
    val type: ConfirmationType,
    val title: String,
    val description: String,
    val confirmLabel: String,
    val recipient: String? = null,
    val phoneNumber: String? = null,
    val messageDraft: String? = null,
    val memoryKey: String? = null,
    val memoryValue: String? = null,
    val memoryCategory: String? = null,
    val targetId: String? = null,
    val packageName: String? = null,
    val extraArgsJson: String = "{}"
)

enum class TaskPriority(val label: String) {
    LOW("Low"),
    NORMAL("Normal"),
    HIGH("High")
}

data class TaskItem(
    val id: String,
    val title: String,
    val notes: String = "",
    val priority: TaskPriority = TaskPriority.NORMAL,
    val dueAtMillis: Long? = null,
    val isCompleted: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis()
)

data class ReminderItem(
    val id: String,
    val title: String,
    val note: String = "",
    val triggerAtMillis: Long,
    val isDone: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis()
)

data class MemoryItem(
    val id: String,
    val key: String,
    val value: String,
    val category: String = "Preference",
    val consentedAtMillis: Long = System.currentTimeMillis()
)

data class WeatherSnapshot(
    val city: String,
    val country: String,
    val temperatureC: Double,
    val feelsLikeC: Double,
    val humidityPercent: Int,
    val windKmh: Double,
    val condition: String,
    val highC: Double?,
    val lowC: Double?,
    val fetchedAtMillis: Long = System.currentTimeMillis()
)

data class SpotifyTrack(
    val id: String,
    val uri: String,
    val name: String,
    val artist: String,
    val album: String,
    val durationMs: Long
)

data class SpotifyPlaylist(
    val id: String,
    val name: String,
    val trackCount: Int,
    val uri: String
)

data class SpotifyPlaybackState(
    val isPlaying: Boolean,
    val trackName: String,
    val artistName: String,
    val deviceName: String,
    val volumePercent: Int?,
    val trackUri: String?
)

data class InstalledAppInfo(
    val label: String,
    val packageName: String
)
