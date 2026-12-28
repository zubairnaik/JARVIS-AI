package com.jarvis.assistant.ai

import com.jarvis.assistant.core.security.SecureCredentialStore
import com.jarvis.assistant.data.AgentTurnResult
import com.jarvis.assistant.data.ApiRequestException
import com.jarvis.assistant.data.ChatMessage
import com.jarvis.assistant.data.MessageRole
import com.jarvis.assistant.data.model.ActionExecutionRecord
import com.jarvis.assistant.data.model.AiProvider
import com.jarvis.assistant.data.model.GroundingSource
import com.jarvis.assistant.data.model.MemoryItem
import com.jarvis.assistant.data.model.PendingConfirmation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * OpenAI Chat Completions client with SSE streaming and multi-turn tool calling.
 * Uses only the user's Android Keystore-encrypted OpenAI API key and selected model.
 * Never sends OpenAI-Organization / OpenAI-Project headers and never retries 429/billing errors.
 */
class OpenAiRepository(
    private val credentialStore: SecureCredentialStore,
    private val toolExecutor: ToolExecutor,
    private val baseUrl: String = ApiConnectionTester.DEFAULT_OPENAI_BASE_URL
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    private val jsonMedia = "application/json".toMediaType()

    suspend fun runAgentTurn(
        history: List<ChatMessage>,
        userPreferredName: String,
        memories: List<MemoryItem>,
        defaultCity: String,
        enableActionTools: Boolean = true,
        onTextChunk: suspend (String) -> Unit,
        onActionRecord: suspend (ActionExecutionRecord) -> Unit,
        onPendingConfirmation: suspend (PendingConfirmation) -> Unit,
        onSources: suspend (List<GroundingSource>) -> Unit
    ): AgentTurnResult = withContext(Dispatchers.IO) {
        val apiKey = credentialStore.getOpenAiApiKey()
        if (apiKey.isBlank()) {
            throw IllegalStateException(
                "OpenAI API key is not configured. Open API Settings (gear icon) to add your OpenAI key."
            )
        }
        val model = credentialStore.getOpenAiModel()
        val keySource = credentialStore.getKeySourceLabel(AiProvider.OPENAI)
        val maskedKey = SecureCredentialStore.maskApiKey(apiKey)
        val systemPrompt = AgentPromptBuilder.buildSystemPrompt(userPreferredName, memories)

        val messages = JSONArray().apply {
            put(JSONObject().put("role", "system").put("content", systemPrompt))
            history.takeLast(16).forEach { msg ->
                put(JSONObject().apply {
                    put("role", if (msg.role == MessageRole.USER) "user" else "assistant")
                    put("content", msg.text)
                })
            }
        }

        val tools = if (enableActionTools) ToolDeclarations.buildOpenAiTools() else null
        val executedActions = mutableListOf<ActionExecutionRecord>()
        val pendingConfirmations = mutableListOf<PendingConfirmation>()
        val accumulatedText = StringBuilder()

        repeat(MAX_TOOL_ROUNDS) {
            val payload = JSONObject().apply {
                put("model", model)
                put("messages", messages)
                if (tools != null) put("tools", tools)
                put("stream", true)
            }

            val round = streamOneRound(apiKey, model, keySource, maskedKey, payload, onTextChunk)
            accumulatedText.append(round.text)

            if (round.toolCalls.isEmpty()) {
                return@withContext AgentTurnResult(
                    finalText = accumulatedText.toString().trim(),
                    executedActions = executedActions,
                    pendingConfirmations = pendingConfirmations,
                    sources = emptyList()
                )
            }

            val assistantMsg = JSONObject().apply {
                put("role", "assistant")
                put("content", if (round.text.isEmpty()) JSONObject.NULL else round.text)
                put("tool_calls", JSONArray().apply {
                    round.toolCalls.forEach { tc ->
                        put(JSONObject().apply {
                            put("id", tc.id)
                            put("type", "function")
                            put("function", JSONObject().apply {
                                put("name", tc.name)
                                put("arguments", tc.argumentsJson)
                            })
                        })
                    }
                })
            }
            messages.put(assistantMsg)

            for (tc in round.toolCalls) {
                val args = runCatching { JSONObject(tc.argumentsJson) }.getOrDefault(JSONObject())
                val result = toolExecutor.execute(
                    toolName = tc.name,
                    args = args,
                    defaultCity = defaultCity
                )

                val record = ActionExecutionRecord(
                    id = UUID.randomUUID().toString(),
                    toolName = tc.name,
                    label = result.label,
                    status = result.status,
                    summary = result.message
                )
                executedActions.add(record)
                onActionRecord(record)

                if (result.pendingConfirmation != null) {
                    pendingConfirmations.add(result.pendingConfirmation)
                    onPendingConfirmation(result.pendingConfirmation)
                }

                messages.put(JSONObject().apply {
                    put("role", "tool")
                    put("tool_call_id", tc.id)
                    put("content", result.toGeminiResponseJson().toString())
                })
            }
        }

        AgentTurnResult(
            finalText = accumulatedText.toString().trim(),
            executedActions = executedActions,
            pendingConfirmations = pendingConfirmations,
            sources = emptyList()
        )
    }

    private suspend fun streamOneRound(
        apiKey: String,
        model: String,
        keySource: String,
        maskedKey: String,
        payload: JSONObject,
        onTextChunk: suspend (String) -> Unit
    ): OpenAiRoundOutput {
        val url = "${baseUrl.trimEnd('/')}/chat/completions"

        // Sends ONLY Authorization: Bearer <key> and Content-Type (no org/project headers)
        val request = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()

        val textBuilder = StringBuilder()
        val toolAccumulators = sortedMapOf<Int, MutableToolCall>()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val errorBody = response.body?.string().orEmpty()
                val classified = ApiErrorClassifier.classifyHttpError(
                    provider = AiProvider.OPENAI,
                    code = response.code,
                    rawBody = errorBody,
                    endpoint = url,
                    model = model
                )
                throw ApiRequestException(classified, url, model, keySource, maskedKey)
            }

            val body = response.body ?: throw IllegalStateException("Empty response body from OpenAI.")
            BufferedReader(body.charStream()).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val trimmed = line?.trim().orEmpty()
                    if (!trimmed.startsWith("data:")) continue
                    val data = trimmed.removePrefix("data:").trim()
                    if (data.isEmpty() || data == "[DONE]") continue

                    val root = runCatching { JSONObject(data) }.getOrNull() ?: continue
                    val choices = root.optJSONArray("choices") ?: continue
                    if (choices.length() == 0) continue
                    val delta = choices.getJSONObject(0).optJSONObject("delta") ?: continue

                    if (delta.has("content") && !delta.isNull("content")) {
                        val content = delta.optString("content", "")
                        if (content.isNotEmpty()) {
                            textBuilder.append(content)
                            onTextChunk(content)
                        }
                    }

                    val tcArray = delta.optJSONArray("tool_calls") ?: continue
                    for (i in 0 until tcArray.length()) {
                        val tc = tcArray.getJSONObject(i)
                        val idx = tc.optInt("index", i)
                        val acc = toolAccumulators.getOrPut(idx) { MutableToolCall() }
                        tc.optString("id").takeIf { it.isNotBlank() }?.let { acc.id = it }
                        val fn = tc.optJSONObject("function")
                        if (fn != null) {
                            fn.optString("name").takeIf { it.isNotBlank() }?.let { acc.name += it }
                            fn.optString("arguments").takeIf { it.isNotEmpty() }?.let { acc.args += it }
                        }
                    }
                }
            }
        }

        val calls = toolAccumulators.values
            .filter { it.name.isNotBlank() }
            .map {
                ParsedOpenAiToolCall(
                    id = it.id.ifBlank { UUID.randomUUID().toString() },
                    name = it.name,
                    argumentsJson = it.args.ifBlank { "{}" }
                )
            }
        return OpenAiRoundOutput(text = textBuilder.toString(), toolCalls = calls)
    }

    private class MutableToolCall(
        var id: String = "",
        var name: String = "",
        var args: String = ""
    )

    private data class ParsedOpenAiToolCall(
        val id: String,
        val name: String,
        val argumentsJson: String
    )

    private data class OpenAiRoundOutput(
        val text: String,
        val toolCalls: List<ParsedOpenAiToolCall>
    )

    companion object {
        private const val MAX_TOOL_ROUNDS = 6
    }
}
