package com.jarvis.assistant.ai

import com.jarvis.assistant.data.model.AiProvider
import com.jarvis.assistant.data.model.ConnectionState
import com.jarvis.assistant.data.model.ProviderStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class ConnectionTestResult(
    val status: ProviderStatus,
    val availableModels: List<String>
)

class ApiConnectionTester {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun testProvider(provider: AiProvider, apiKey: String): ConnectionTestResult =
        withContext(Dispatchers.IO) {
            val cleanKey = apiKey.trim()
            if (cleanKey.isBlank()) {
                return@withContext ConnectionTestResult(
                    status = ProviderStatus(
                        state = ConnectionState.INVALID_KEY,
                        message = "No ${provider.displayName} API key entered.",
                        checkedAtMillis = System.currentTimeMillis()
                    ),
                    availableModels = fallbackModels(provider)
                )
            }

            when (provider) {
                AiProvider.GEMINI -> testGemini(cleanKey)
                AiProvider.OPENAI -> testOpenAi(cleanKey)
            }
        }

    private fun testGemini(apiKey: String): ConnectionTestResult {
        val start = System.currentTimeMillis()
        val request = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models?pageSize=100")
            .addHeader("x-goog-api-key", apiKey)
            .get()
            .build()

        return try {
            client.newCall(request).execute().use { res ->
                val latency = System.currentTimeMillis() - start
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    val classified = ApiErrorClassifier.classifyHttpError(AiProvider.GEMINI, res.code, raw)
                    return ConnectionTestResult(
                        status = ProviderStatus(
                            state = classified.state,
                            message = classified.userMessage,
                            latencyMs = latency,
                            checkedAtMillis = System.currentTimeMillis()
                        ),
                        availableModels = fallbackModels(AiProvider.GEMINI)
                    )
                }

                val models = parseGeminiModels(raw).ifEmpty { fallbackModels(AiProvider.GEMINI) }
                ConnectionTestResult(
                    status = ProviderStatus(
                        state = ConnectionState.CONNECTED,
                        message = "Connected (${latency}ms) · ${models.size} models available",
                        latencyMs = latency,
                        checkedAtMillis = System.currentTimeMillis()
                    ),
                    availableModels = models
                )
            }
        } catch (e: Exception) {
            ConnectionTestResult(
                status = ProviderStatus(
                    state = ConnectionState.ERROR,
                    message = "Network error contacting Gemini: ${e.message ?: "Unable to connect"}",
                    checkedAtMillis = System.currentTimeMillis()
                ),
                availableModels = fallbackModels(AiProvider.GEMINI)
            )
        }
    }

    private fun testOpenAi(apiKey: String): ConnectionTestResult {
        val start = System.currentTimeMillis()
        val request = Request.Builder()
            .url("https://api.openai.com/v1/models")
            .addHeader("Authorization", "Bearer $apiKey")
            .get()
            .build()

        return try {
            client.newCall(request).execute().use { res ->
                val latency = System.currentTimeMillis() - start
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    val classified = ApiErrorClassifier.classifyHttpError(AiProvider.OPENAI, res.code, raw)
                    return ConnectionTestResult(
                        status = ProviderStatus(
                            state = classified.state,
                            message = classified.userMessage,
                            latencyMs = latency,
                            checkedAtMillis = System.currentTimeMillis()
                        ),
                        availableModels = fallbackModels(AiProvider.OPENAI)
                    )
                }

                val models = parseOpenAiModels(raw).ifEmpty { fallbackModels(AiProvider.OPENAI) }
                ConnectionTestResult(
                    status = ProviderStatus(
                        state = ConnectionState.CONNECTED,
                        message = "Connected (${latency}ms) · ${models.size} chat models available",
                        latencyMs = latency,
                        checkedAtMillis = System.currentTimeMillis()
                    ),
                    availableModels = models
                )
            }
        } catch (e: Exception) {
            ConnectionTestResult(
                status = ProviderStatus(
                    state = ConnectionState.ERROR,
                    message = "Network error contacting OpenAI: ${e.message ?: "Unable to connect"}",
                    checkedAtMillis = System.currentTimeMillis()
                ),
                availableModels = fallbackModels(AiProvider.OPENAI)
            )
        }
    }

    companion object {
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
