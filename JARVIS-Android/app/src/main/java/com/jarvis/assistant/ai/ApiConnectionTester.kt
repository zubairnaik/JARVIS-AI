package com.jarvis.assistant.ai

import com.jarvis.assistant.core.security.SecureCredentialStore
import com.jarvis.assistant.data.model.AiProvider
import com.jarvis.assistant.data.model.ConnectionState
import com.jarvis.assistant.data.model.ProviderStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class ConnectionTestResult(
    val status: ProviderStatus,
    val availableModels: List<String>
)

/**
 * Performs a real 2-stage connection test with zero retries:
 *  Stage 1: GET /models (verifies authentication & retrieves real available models)
 *  Stage 2: Tiny real generation POST against the selected model (verifies quota/billing/model access)
 *
 * Never sends OpenAI-Organization / OpenAI-Project headers and never logs raw API keys.
 */
class ApiConnectionTester(
    private val geminiBaseUrl: String = DEFAULT_GEMINI_BASE_URL,
    private val openAiBaseUrl: String = DEFAULT_OPENAI_BASE_URL
) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    private val jsonMedia = "application/json".toMediaType()

    suspend fun testProvider(
        provider: AiProvider,
        apiKey: String,
        selectedModel: String,
        keySource: String
    ): ConnectionTestResult = withContext(Dispatchers.IO) {
        val cleanKey = SecureCredentialStore.sanitizeApiKey(apiKey)
        val masked = SecureCredentialStore.maskApiKey(cleanKey)
        val model = selectedModel.trim().ifBlank { provider.defaultModel }

        if (cleanKey.isBlank()) {
            return@withContext ConnectionTestResult(
                status = ProviderStatus(
                    state = ConnectionState.INVALID_KEY,
                    message = "No ${provider.displayName} API key entered.",
                    checkedAtMillis = System.currentTimeMillis(),
                    modelTested = model,
                    keySource = keySource,
                    maskedKeyUsed = ""
                ),
                availableModels = fallbackModels(provider)
            )
        }

        when (provider) {
            AiProvider.GEMINI -> testGemini(cleanKey, masked, model, keySource)
            AiProvider.OPENAI -> testOpenAi(cleanKey, masked, model, keySource)
        }
    }

    private fun testGemini(
        apiKey: String,
        masked: String,
        model: String,
        keySource: String
    ): ConnectionTestResult {
        val cleanModel = model.removePrefix("models/")
        val modelsEndpoint = "${geminiBaseUrl.trimEnd('/')}/models?pageSize=100"
        val start = System.currentTimeMillis()

        // Stage 1: Auth + list models
        val modelsReq = Request.Builder()
            .url(modelsEndpoint)
            .addHeader("x-goog-api-key", apiKey)
            .get()
            .build()

        val models: List<String>
        try {
            client.newCall(modelsReq).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    val latency = System.currentTimeMillis() - start
                    val classified = ApiErrorClassifier.classifyHttpError(
                        AiProvider.GEMINI, res.code, raw, endpoint = modelsEndpoint, model = cleanModel
                    )
                    return ConnectionTestResult(
                        status = ProviderStatus(
                            state = classified.state,
                            message = classified.userMessage,
                            latencyMs = latency,
                            checkedAtMillis = System.currentTimeMillis(),
                            httpCode = classified.httpCode,
                            errorCode = classified.errorCode,
                            errorDetails = classified.errorDetails,
                            endpoint = modelsEndpoint,
                            modelTested = cleanModel,
                            keySource = keySource,
                            maskedKeyUsed = masked,
                            stageSummary = "Stage 1 (GET /models) failed"
                        ),
                        availableModels = fallbackModels(AiProvider.GEMINI)
                    )
                }
                models = parseGeminiModels(raw).ifEmpty { fallbackModels(AiProvider.GEMINI) }
            }
        } catch (e: Exception) {
            return networkFailure(AiProvider.GEMINI, modelsEndpoint, cleanModel, keySource, masked, e)
        }

        // Stage 2: Minimal real generateContent ping (NO google_search, NO tools, NO retries)
        val genEndpoint = "${geminiBaseUrl.trimEnd('/')}/models/$cleanModel:generateContent"
        val payload = JSONObject().apply {
            put("contents", JSONArray().put(
                JSONObject()
                    .put("role", "user")
                    .put("parts", JSONArray().put(JSONObject().put("text", "Reply with OK.")))
            ))
            put("generationConfig", JSONObject().put("maxOutputTokens", 16))
        }
        val genReq = Request.Builder()
            .url(genEndpoint)
            .addHeader("x-goog-api-key", apiKey)
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()

        return try {
            client.newCall(genReq).execute().use { res ->
                val latency = System.currentTimeMillis() - start
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    val classified = ApiErrorClassifier.classifyHttpError(
                        AiProvider.GEMINI, res.code, raw, endpoint = genEndpoint, model = cleanModel
                    )
                    return ConnectionTestResult(
                        status = ProviderStatus(
                            state = classified.state,
                            message = classified.userMessage,
                            latencyMs = latency,
                            checkedAtMillis = System.currentTimeMillis(),
                            httpCode = classified.httpCode,
                            errorCode = classified.errorCode,
                            errorDetails = classified.errorDetails,
                            endpoint = genEndpoint,
                            modelTested = cleanModel,
                            keySource = keySource,
                            maskedKeyUsed = masked,
                            stageSummary = "Stage 1 (GET /models) OK (${models.size} models) · Stage 2 (generateContent) HTTP ${res.code}"
                        ),
                        availableModels = models
                    )
                }

                val sample = extractGeminiReply(raw).ifBlank { "OK" }.take(60)
                ConnectionTestResult(
                    status = ProviderStatus(
                        state = ConnectionState.CONNECTED,
                        message = "Success (${latency}ms) · Model '$cleanModel' replied: \"$sample\"",
                        latencyMs = latency,
                        checkedAtMillis = System.currentTimeMillis(),
                        httpCode = res.code,
                        endpoint = genEndpoint,
                        modelTested = cleanModel,
                        keySource = keySource,
                        maskedKeyUsed = masked,
                        stageSummary = "Stage 1 (GET /models) OK (${models.size}) · Stage 2 (generateContent) HTTP ${res.code}"
                    ),
                    availableModels = models
                )
            }
        } catch (e: Exception) {
            networkFailure(AiProvider.GEMINI, genEndpoint, cleanModel, keySource, masked, e, models)
        }
    }

    private fun testOpenAi(
        apiKey: String,
        masked: String,
        model: String,
        keySource: String
    ): ConnectionTestResult {
        val modelsEndpoint = "${openAiBaseUrl.trimEnd('/')}/models"
        val start = System.currentTimeMillis()

        // Stage 1: Auth + list models (NO org/project headers)
        val modelsReq = Request.Builder()
            .url(modelsEndpoint)
            .addHeader("Authorization", "Bearer $apiKey")
            .get()
            .build()

        val models: List<String>
        try {
            client.newCall(modelsReq).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    val latency = System.currentTimeMillis() - start
                    val classified = ApiErrorClassifier.classifyHttpError(
                        AiProvider.OPENAI, res.code, raw, endpoint = modelsEndpoint, model = model
                    )
                    return ConnectionTestResult(
                        status = ProviderStatus(
                            state = classified.state,
                            message = classified.userMessage,
                            latencyMs = latency,
                            checkedAtMillis = System.currentTimeMillis(),
                            httpCode = classified.httpCode,
                            errorCode = classified.errorCode,
                            errorDetails = classified.errorDetails,
                            endpoint = modelsEndpoint,
                            modelTested = model,
                            keySource = keySource,
                            maskedKeyUsed = masked,
                            stageSummary = "Stage 1 (GET /models) failed"
                        ),
                        availableModels = fallbackModels(AiProvider.OPENAI)
                    )
                }
                models = parseOpenAiModels(raw).ifEmpty { fallbackModels(AiProvider.OPENAI) }
            }
        } catch (e: Exception) {
            return networkFailure(AiProvider.OPENAI, modelsEndpoint, model, keySource, masked, e)
        }

        // Stage 2: Minimal real chat/completions ping (NO tools, NO retries, NO org/project headers)
        val chatEndpoint = "${openAiBaseUrl.trimEnd('/')}/chat/completions"
        val payload = JSONObject().apply {
            put("model", model)
            put("messages", JSONArray().put(
                JSONObject().put("role", "user").put("content", "Reply with OK.")
            ))
            put("max_completion_tokens", 16)
        }
        val chatReq = Request.Builder()
            .url(chatEndpoint)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()

        return try {
            client.newCall(chatReq).execute().use { res ->
                val latency = System.currentTimeMillis() - start
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    val classified = ApiErrorClassifier.classifyHttpError(
                        AiProvider.OPENAI, res.code, raw, endpoint = chatEndpoint, model = model
                    )
                    return ConnectionTestResult(
                        status = ProviderStatus(
                            state = classified.state,
                            message = classified.userMessage,
                            latencyMs = latency,
                            checkedAtMillis = System.currentTimeMillis(),
                            httpCode = classified.httpCode,
                            errorCode = classified.errorCode,
                            errorDetails = classified.errorDetails,
                            endpoint = chatEndpoint,
                            modelTested = model,
                            keySource = keySource,
                            maskedKeyUsed = masked,
                            stageSummary = "Stage 1 (GET /models) OK (${models.size} models) · Stage 2 (chat/completions) HTTP ${res.code}"
                        ),
                        availableModels = models
                    )
                }

                val sample = extractOpenAiReply(raw).ifBlank { "OK" }.take(60)
                ConnectionTestResult(
                    status = ProviderStatus(
                        state = ConnectionState.CONNECTED,
                        message = "Success (${latency}ms) · Model '$model' replied: \"$sample\"",
                        latencyMs = latency,
                        checkedAtMillis = System.currentTimeMillis(),
                        httpCode = res.code,
                        endpoint = chatEndpoint,
                        modelTested = model,
                        keySource = keySource,
                        maskedKeyUsed = masked,
                        stageSummary = "Stage 1 (GET /models) OK (${models.size}) · Stage 2 (chat/completions) HTTP ${res.code}"
                    ),
                    availableModels = models
                )
            }
        } catch (e: Exception) {
            networkFailure(AiProvider.OPENAI, chatEndpoint, model, keySource, masked, e, models)
        }
    }

    private fun networkFailure(
        provider: AiProvider,
        endpoint: String,
        model: String,
        keySource: String,
        masked: String,
        e: Exception,
        models: List<String> = fallbackModels(provider)
    ): ConnectionTestResult = ConnectionTestResult(
        status = ProviderStatus(
            state = ConnectionState.ERROR,
            message = "Network error contacting ${provider.displayName}: ${e.message ?: "Unable to connect"}",
            checkedAtMillis = System.currentTimeMillis(),
            endpoint = endpoint,
            modelTested = model,
            keySource = keySource,
            maskedKeyUsed = masked,
            stageSummary = "Network request failed"
        ),
        availableModels = models
    )

    private fun extractGeminiReply(raw: String): String = runCatching {
        val candidates = JSONObject(raw).optJSONArray("candidates") ?: return@runCatching ""
        val parts = candidates.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
            ?: return@runCatching ""
        buildString {
            for (i in 0 until parts.length()) {
                append(parts.optJSONObject(i)?.optString("text", "").orEmpty())
            }
        }.trim()
    }.getOrDefault("")

    private fun extractOpenAiReply(raw: String): String = runCatching {
        val choices = JSONObject(raw).optJSONArray("choices") ?: return@runCatching ""
        choices.optJSONObject(0)?.optJSONObject("message")?.optString("content", "").orEmpty().trim()
    }.getOrDefault("")

    companion object {
        const val DEFAULT_GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
        const val DEFAULT_OPENAI_BASE_URL = "https://api.openai.com/v1"

        fun fallbackModels(provider: AiProvider): List<String> = when (provider) {
            AiProvider.GEMINI -> listOf(
                "gemini-3.8-flash",
                "gemini-3.6-flash",
                "gemini-3.5-flash-lite",
                "gemini-2.5-flash",
                "gemini-4-neon"
            )
            AiProvider.OPENAI -> listOf(
                "gpt-4o-mini",
                "gpt-4o",
                "gpt-5-mini",
                "gpt-5",
                "gpt-6-luna",
                "gpt-6.2-sol"
            )
        }

        fun parseGeminiModels(rawJson: String): List<String> = try {
            val arr = JSONObject(rawJson).optJSONArray("models") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val m = arr.getJSONObject(i)
                    val methods = m.optJSONArray("supportedGenerationMethods")
                    val supportsGen = methods == null || (0 until methods.length()).any {
                        methods.optString(it) == "generateContent"
                    }
                    if (!supportsGen) continue
                    val id = m.optString("name", "").removePrefix("models/").trim()
                    if (id.isNotBlank() && !id.contains("embedding") && !id.contains("imagen") && !id.contains("tts")) {
                        add(id)
                    }
                }
            }.distinct().sortedBy {
                when {
                    it == "gemini-3.8-flash" -> 0
                    it.startsWith("gemini-3") -> 1
                    it.startsWith("gemini-4") -> 2
                    it.startsWith("gemini-2.5") -> 3
                    else -> 4
                }
            }
        } catch (_: Exception) {
            emptyList()
        }

        fun parseOpenAiModels(rawJson: String): List<String> = try {
            val arr = JSONObject(rawJson).optJSONArray("data") ?: JSONArray()
            val excluded = listOf(
                "embedding", "whisper", "tts", "dall-e", "image",
                "moderation", "transcribe", "realtime", "audio", "sora", "babbage", "davinci"
            )
            buildList {
                for (i in 0 until arr.length()) {
                    val id = arr.getJSONObject(i).optString("id", "").trim()
                    val lower = id.lowercase()
                    val isChat = (lower.startsWith("gpt-") || lower.startsWith("o1") ||
                        lower.startsWith("o3") || lower.startsWith("o4")) &&
                        excluded.none { lower.contains(it) }
                    if (isChat) add(id)
                }
            }.distinct().sortedBy {
                when {
                    it == "gpt-4o-mini" -> 0
                    it == "gpt-4o" -> 1
                    it.startsWith("gpt-6") -> 2
                    it.startsWith("gpt-5") -> 3
                    else -> 4
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
