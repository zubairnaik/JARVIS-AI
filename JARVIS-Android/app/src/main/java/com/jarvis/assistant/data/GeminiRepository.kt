package com.jarvis.assistant.data

import com.jarvis.assistant.ai.AgentPromptBuilder
import com.jarvis.assistant.ai.ApiConnectionTester
import com.jarvis.assistant.ai.ApiErrorClassifier
import com.jarvis.assistant.ai.ToolDeclarations
import com.jarvis.assistant.ai.ToolExecutor
import com.jarvis.assistant.core.security.SecureCredentialStore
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

data class AgentTurnResult(
    val finalText: String,
    val executedActions: List<ActionExecutionRecord>,
    val pendingConfirmations: List<PendingConfirmation>,
    val sources: List<GroundingSource>
)

class ApiRequestException(
    val classified: ApiErrorClassifier.ClassifiedError,
    val endpoint: String,
    val model: String,
    val keySource: String,
    val maskedKey: String
) : IllegalStateException(classified.userMessage)

class GeminiRepository(
    private val credentialStore: SecureCredentialStore,
    private val toolExecutor: ToolExecutor,
    private val baseUrl: String = ApiConnectionTester.DEFAULT_GEMINI_BASE_URL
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
        enableWebSearch: Boolean = false,
        enableActionTools: Boolean = true,
        onTextChunk: suspend (String) -> Unit,
        onActionRecord: suspend (ActionExecutionRecord) -> Unit,
        onPendingConfirmation: suspend (PendingConfirmation) -> Unit,
        onSources: suspend (List<GroundingSource>) -> Unit
    ): AgentTurnResult = withContext(Dispatchers.IO) {

        val apiKey = credentialStore.getGeminiApiKey()
        if (apiKey.isBlank()) {
            throw IllegalStateException(
                "Gemini API key is not configured. Open API Settings (gear icon) to add your Gemini key."
            )
        }
        val activeModel = credentialStore.getGeminiModel().removePrefix("models/")
        val keySource = credentialStore.getKeySourceLabel(AiProvider.GEMINI)
        val maskedKey = SecureCredentialStore.maskApiKey(apiKey)

        val contents = JSONArray().apply {
            history.takeLast(16).forEach { msg ->
                put(JSONObject().apply {
                    put("role", if (msg.role == MessageRole.USER) "user" else "model")
                    put("parts", JSONArray().put(JSONObject().put("text", msg.text)))
                })
            }
        }

        val systemInstruction = JSONObject().put(
            "parts",
            JSONArray().put(JSONObject().put("text", AgentPromptBuilder.buildSystemPrompt(userPreferredName, memories)))
        )

        val tools = JSONArray().apply {
            if (enableWebSearch) {
                put(JSONObject().put("google_search", JSONObject()))
            }
            if (enableActionTools) {
                put(JSONObject().put("function_declarations", ToolDeclarations.buildFunctionDeclarations()))
            }
        }

        val executedActions = mutableListOf<ActionExecutionRecord>()
        val pendingConfirmations = mutableListOf<PendingConfirmation>()
        val sources = mutableListOf<GroundingSource>()
        val accumulatedText = StringBuilder()

        var useSearchTool = enableWebSearch

        repeat(MAX_TOOL_ROUNDS) {
            val activeTools = JSONArray().apply {
                if (useSearchTool) {
                    put(JSONObject().put("google_search", JSONObject()))
                }
                if (enableActionTools) {
                    put(JSONObject().put("function_declarations", ToolDeclarations.buildFunctionDeclarations()))
                }
            }

            val payload = JSONObject().apply {
                put("systemInstruction", systemInstruction)
                put("contents", contents)
                if (activeTools.length() > 0) {
                    put("tools", activeTools)
                }
            }

            val roundOutput = try {
                streamOneRound(apiKey, activeModel, keySource, maskedKey, payload, onTextChunk)
            } catch (e: ToolComboException) {
                // Only fall back on HTTP 400 tool incompatibility — NEVER retry 429/billing/quota errors.
                if (useSearchTool) {
                    useSearchTool = false
                    val fallbackTools = JSONArray().apply {
                        if (enableActionTools) {
                            put(JSONObject().put("function_declarations", ToolDeclarations.buildFunctionDeclarations()))
                        }
                    }
                    val fallbackPayload = JSONObject().apply {
                        put("systemInstruction", systemInstruction)
                        put("contents", contents)
                        if (fallbackTools.length() > 0) put("tools", fallbackTools)
                    }
                    streamOneRound(apiKey, activeModel, keySource, maskedKey, fallbackPayload, onTextChunk)
                } else {
                    throw e
                }
            }

            accumulatedText.append(roundOutput.text)

            if (roundOutput.sources.isNotEmpty()) {
                val newSources = roundOutput.sources.filter { s -> sources.none { it.url == s.url } }
                if (newSources.isNotEmpty()) {
                    sources.addAll(newSources)
                    onSources(sources.toList())
                }
            }

            if (roundOutput.functionCalls.isEmpty()) {
                return@withContext AgentTurnResult(
                    finalText = accumulatedText.toString().trim(),
                    executedActions = executedActions,
                    pendingConfirmations = pendingConfirmations,
                    sources = sources
                )
            }

            // Append exact raw model parts (preserving Gemini 3 thoughtSignature fields verbatim)
            contents.put(JSONObject().apply {
                put("role", "model")
                put("parts", roundOutput.rawModelParts)
            })

            val responseParts = JSONArray()
            for (call in roundOutput.functionCalls) {
                val result = toolExecutor.execute(
                    toolName = call.name,
                    args = call.args,
                    defaultCity = defaultCity
                )

                val record = ActionExecutionRecord(
                    id = UUID.randomUUID().toString(),
                    toolName = call.name,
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

                responseParts.put(JSONObject().apply {
                    put("functionResponse", JSONObject().apply {
                        if (call.id.isNotBlank()) put("id", call.id)
                        put("name", call.name)
                        put("response", result.toGeminiResponseJson())
                    })
                })
            }

            contents.put(JSONObject().apply {
                put("role", "user")
                put("parts", responseParts)
            })
        }

        AgentTurnResult(
            finalText = accumulatedText.toString().trim(),
            executedActions = executedActions,
            pendingConfirmations = pendingConfirmations,
            sources = sources
        )
    }

    private suspend fun streamOneRound(
        apiKey: String,
        model: String,
        keySource: String,
        maskedKey: String,
        payload: JSONObject,
        onTextChunk: suspend (String) -> Unit
    ): StreamRoundOutput {
        val url = "${baseUrl.trimEnd('/')}/models/$model:streamGenerateContent?alt=sse"

        // Sends ONLY x-goog-api-key and Content-Type (no project/org headers)
        val request = Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", apiKey)
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()

        val textBuilder = StringBuilder()
        val rawParts = JSONArray()
        val functionCalls = mutableListOf<ParsedFunctionCall>()
        val sources = mutableListOf<GroundingSource>()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val errorBody = response.body?.string().orEmpty()
                if (response.code == 400 && errorBody.contains("google_search", ignoreCase = true)) {
                    throw ToolComboException("Gemini API error (${response.code}): $errorBody")
                }
                val classified = ApiErrorClassifier.classifyHttpError(
                    provider = AiProvider.GEMINI,
                    code = response.code,
                    rawBody = errorBody,
                    endpoint = url,
                    model = model
                )
                throw ApiRequestException(classified, url, model, keySource, maskedKey)
            }

            val body = response.body ?: throw IllegalStateException("Empty response body from Gemini.")
            BufferedReader(body.charStream()).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val trimmed = line?.trim().orEmpty()
                    if (!trimmed.startsWith("data:")) continue
                    val jsonString = trimmed.removePrefix("data:").trim()
                    if (jsonString.isEmpty() || jsonString == "[DONE]") continue

                    val root = runCatching { JSONObject(jsonString) }.getOrNull() ?: continue
                    val candidates = root.optJSONArray("candidates") ?: continue
                    if (candidates.length() == 0) continue

                    val candidate = candidates.getJSONObject(0)
                    val content = candidate.optJSONObject("content")
                    val parts = content?.optJSONArray("parts")
                    if (parts != null) {
                        for (i in 0 until parts.length()) {
                            val part = parts.getJSONObject(i)
                            rawParts.put(JSONObject(part.toString()))

                            val text = part.optString("text", "")
                            if (text.isNotEmpty()) {
                                textBuilder.append(text)
                                onTextChunk(text)
                            }

                            val fnCall = part.optJSONObject("functionCall")
                            if (fnCall != null) {
                                val name = fnCall.optString("name", "")
                                if (name.isNotBlank()) {
                                    functionCalls.add(
                                        ParsedFunctionCall(
                                            id = fnCall.optString("id", ""),
                                            name = name,
                                            args = fnCall.optJSONObject("args") ?: JSONObject()
                                        )
                                    )
                                }
                            }
                        }
                    }

                    val grounding = candidate.optJSONObject("groundingMetadata")
                    val chunks = grounding?.optJSONArray("groundingChunks")
                    if (chunks != null) {
                        for (i in 0 until chunks.length()) {
                            val web = chunks.optJSONObject(i)?.optJSONObject("web") ?: continue
                            val uri = web.optString("uri", "")
                            val title = web.optString("title", uri)
                            if (uri.isNotBlank()) {
                                sources.add(GroundingSource(title = title, url = uri))
                            }
                        }
                    }
                }
            }
        }

        return StreamRoundOutput(
            text = textBuilder.toString(),
            rawModelParts = rawParts,
            functionCalls = functionCalls,
            sources = sources
        )
    }

    private data class ParsedFunctionCall(
        val id: String,
        val name: String,
        val args: JSONObject
    )

    private data class StreamRoundOutput(
        val text: String,
        val rawModelParts: JSONArray,
        val functionCalls: List<ParsedFunctionCall>,
        val sources: List<GroundingSource>
    )

    private class ToolComboException(message: String) : IllegalStateException(message)

    companion object {
        private const val MAX_TOOL_ROUNDS = 6
    }
}
