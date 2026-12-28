package com.jarvis.assistant.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.jarvis.assistant.data.model.ActionExecutionRecord
import com.jarvis.assistant.data.model.ActionStatus
import com.jarvis.assistant.data.model.GroundingSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.dataStore by preferencesDataStore(name = "jarvis_preferences")

data class ChatMessage(
    val id: String,
    val role: MessageRole,
    val text: String,
    val timestampMillis: Long,
    val actions: List<ActionExecutionRecord> = emptyList(),
    val sources: List<GroundingSource> = emptyList()
)

enum class MessageRole {
    USER, ASSISTANT
}

data class JarvisSettings(
    val voiceRepliesEnabled: Boolean = true,
    val autoSpeakResponses: Boolean = true,
    val speechRate: Float = 1.0f,
    val speechPitch: Float = 0.95f,
    val recognitionLocale: String = "en-IN",
    val typingAnimationEnabled: Boolean = true,
    val userPreferredName: String = "Sir",
    val wakeWordEnabled: Boolean = false,
    val wakePhrase: String = "hey jarvis",
    val handsFreeAutoRelisten: Boolean = false,
    val whatsAppAutoSendWithAccessibility: Boolean = false,
    val directCallWithPermission: Boolean = false,
    val geminiWebSearchEnabled: Boolean = false,
    val actionToolsEnabled: Boolean = true,
    val defaultCity: String = ""
)

class SettingsStore(private val context: Context) {

    private object Keys {
        val VOICE_REPLIES = booleanPreferencesKey("voice_replies")
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val SPEECH_PITCH = floatPreferencesKey("speech_pitch")
        val LOCALE = stringPreferencesKey("recognition_locale")
        val TYPING_ANIM = booleanPreferencesKey("typing_animation")
        val PREFERRED_NAME = stringPreferencesKey("preferred_name")
        val WAKE_WORD_ENABLED = booleanPreferencesKey("wake_word_enabled")
        val WAKE_PHRASE = stringPreferencesKey("wake_phrase")
        val HANDS_FREE_RELISTEN = booleanPreferencesKey("hands_free_auto_relisten")
        val WHATSAPP_AUTO_SEND = booleanPreferencesKey("whatsapp_auto_send")
        val DIRECT_CALL = booleanPreferencesKey("direct_call_with_permission")
        val GEMINI_WEB_SEARCH = booleanPreferencesKey("gemini_web_search_enabled")
        val ACTION_TOOLS_ENABLED = booleanPreferencesKey("action_tools_enabled")
        val DEFAULT_CITY = stringPreferencesKey("default_city")
        val CHAT_HISTORY = stringPreferencesKey("chat_history_json")
    }

    val settingsFlow: Flow<JarvisSettings> = context.dataStore.data.map { prefs ->
        JarvisSettings(
            voiceRepliesEnabled = prefs[Keys.VOICE_REPLIES] ?: true,
            autoSpeakResponses = prefs[Keys.AUTO_SPEAK] ?: true,
            speechRate = prefs[Keys.SPEECH_RATE] ?: 1.0f,
            speechPitch = prefs[Keys.SPEECH_PITCH] ?: 0.95f,
            recognitionLocale = prefs[Keys.LOCALE] ?: "en-IN",
            typingAnimationEnabled = prefs[Keys.TYPING_ANIM] ?: true,
            userPreferredName = prefs[Keys.PREFERRED_NAME] ?: "Sir",
            wakeWordEnabled = prefs[Keys.WAKE_WORD_ENABLED] ?: false,
            wakePhrase = prefs[Keys.WAKE_PHRASE] ?: "hey jarvis",
            handsFreeAutoRelisten = prefs[Keys.HANDS_FREE_RELISTEN] ?: false,
            whatsAppAutoSendWithAccessibility = prefs[Keys.WHATSAPP_AUTO_SEND] ?: false,
            directCallWithPermission = prefs[Keys.DIRECT_CALL] ?: false,
            geminiWebSearchEnabled = prefs[Keys.GEMINI_WEB_SEARCH] ?: false,
            actionToolsEnabled = prefs[Keys.ACTION_TOOLS_ENABLED] ?: true,
            defaultCity = prefs[Keys.DEFAULT_CITY] ?: ""
        )
    }

    val chatHistoryFlow: Flow<List<ChatMessage>> = context.dataStore.data.map { prefs ->
        val raw = prefs[Keys.CHAT_HISTORY] ?: "[]"
        parseHistory(raw)
    }

    suspend fun updateSettings(transform: (JarvisSettings) -> JarvisSettings) {
        context.dataStore.edit { prefs ->
            val current = JarvisSettings(
                voiceRepliesEnabled = prefs[Keys.VOICE_REPLIES] ?: true,
                autoSpeakResponses = prefs[Keys.AUTO_SPEAK] ?: true,
                speechRate = prefs[Keys.SPEECH_RATE] ?: 1.0f,
                speechPitch = prefs[Keys.SPEECH_PITCH] ?: 0.95f,
                recognitionLocale = prefs[Keys.LOCALE] ?: "en-IN",
                typingAnimationEnabled = prefs[Keys.TYPING_ANIM] ?: true,
                userPreferredName = prefs[Keys.PREFERRED_NAME] ?: "Sir",
                wakeWordEnabled = prefs[Keys.WAKE_WORD_ENABLED] ?: false,
                wakePhrase = prefs[Keys.WAKE_PHRASE] ?: "hey jarvis",
                handsFreeAutoRelisten = prefs[Keys.HANDS_FREE_RELISTEN] ?: false,
                whatsAppAutoSendWithAccessibility = prefs[Keys.WHATSAPP_AUTO_SEND] ?: false,
                directCallWithPermission = prefs[Keys.DIRECT_CALL] ?: false,
                geminiWebSearchEnabled = prefs[Keys.GEMINI_WEB_SEARCH] ?: false,
                actionToolsEnabled = prefs[Keys.ACTION_TOOLS_ENABLED] ?: true,
                defaultCity = prefs[Keys.DEFAULT_CITY] ?: ""
            )
            val next = transform(current)
            prefs[Keys.VOICE_REPLIES] = next.voiceRepliesEnabled
            prefs[Keys.AUTO_SPEAK] = next.autoSpeakResponses
            prefs[Keys.SPEECH_RATE] = next.speechRate
            prefs[Keys.SPEECH_PITCH] = next.speechPitch
            prefs[Keys.LOCALE] = next.recognitionLocale
            prefs[Keys.TYPING_ANIM] = next.typingAnimationEnabled
            prefs[Keys.PREFERRED_NAME] = next.userPreferredName
            prefs[Keys.WAKE_WORD_ENABLED] = next.wakeWordEnabled
            prefs[Keys.WAKE_PHRASE] = next.wakePhrase.trim().lowercase().ifBlank { "hey jarvis" }
            prefs[Keys.HANDS_FREE_RELISTEN] = next.handsFreeAutoRelisten
            prefs[Keys.WHATSAPP_AUTO_SEND] = next.whatsAppAutoSendWithAccessibility
            prefs[Keys.DIRECT_CALL] = next.directCallWithPermission
            prefs[Keys.GEMINI_WEB_SEARCH] = next.geminiWebSearchEnabled
            prefs[Keys.ACTION_TOOLS_ENABLED] = next.actionToolsEnabled
            prefs[Keys.DEFAULT_CITY] = next.defaultCity.trim()
        }
    }

    suspend fun saveHistory(messages: List<ChatMessage>) {
        val array = JSONArray()
        messages.takeLast(100).forEach { msg ->
            array.put(
                JSONObject().apply {
                    put("id", msg.id)
                    put("role", msg.role.name)
                    put("text", msg.text)
                    put("timestampMillis", msg.timestampMillis)
                    if (msg.actions.isNotEmpty()) {
                        put("actions", JSONArray().apply {
                            msg.actions.forEach { a ->
                                put(JSONObject().apply {
                                    put("id", a.id)
                                    put("toolName", a.toolName)
                                    put("label", a.label)
                                    put("status", a.status.name)
                                    put("summary", a.summary)
                                    put("timestampMillis", a.timestampMillis)
                                })
                            }
                        })
                    }
                    if (msg.sources.isNotEmpty()) {
                        put("sources", JSONArray().apply {
                            msg.sources.forEach { s ->
                                put(JSONObject().apply {
                                    put("title", s.title)
                                    put("url", s.url)
                                })
                            }
                        })
                    }
                }
            )
        }
        context.dataStore.edit { prefs ->
            prefs[Keys.CHAT_HISTORY] = array.toString()
        }
    }

    suspend fun clearHistory() {
        context.dataStore.edit { prefs ->
            prefs[Keys.CHAT_HISTORY] = "[]"
        }
    }

    private fun parseHistory(raw: String): List<ChatMessage> {
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val actions = buildList {
                        val arr = obj.optJSONArray("actions")
                        if (arr != null) {
                            for (j in 0 until arr.length()) {
                                val a = arr.getJSONObject(j)
                                val status = runCatching {
                                    ActionStatus.valueOf(a.optString("status", ActionStatus.SUCCEEDED.name))
                                }.getOrDefault(ActionStatus.SUCCEEDED)
                                add(
                                    ActionExecutionRecord(
                                        id = a.optString("id"),
                                        toolName = a.optString("toolName"),
                                        label = a.optString("label"),
                                        status = status,
                                        summary = a.optString("summary"),
                                        timestampMillis = a.optLong("timestampMillis", 0L)
                                    )
                                )
                            }
                        }
                    }
                    val sources = buildList {
                        val arr = obj.optJSONArray("sources")
                        if (arr != null) {
                            for (j in 0 until arr.length()) {
                                val s = arr.getJSONObject(j)
                                val url = s.optString("url")
                                if (url.isNotBlank()) {
                                    add(GroundingSource(s.optString("title", url), url))
                                }
                            }
                        }
                    }
                    add(
                        ChatMessage(
                            id = obj.getString("id"),
                            role = MessageRole.valueOf(obj.getString("role")),
                            text = obj.getString("text"),
                            timestampMillis = obj.getLong("timestampMillis"),
                            actions = actions,
                            sources = sources
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
