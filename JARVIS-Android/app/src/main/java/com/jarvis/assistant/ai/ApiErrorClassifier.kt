package com.jarvis.assistant.ai

import com.jarvis.assistant.data.model.AiProvider
import com.jarvis.assistant.data.model.ConnectionState
import org.json.JSONObject

object ApiErrorClassifier {

    data class ClassifiedError(
        val state: ConnectionState,
        val userMessage: String
    )

    fun classifyHttpError(
        provider: AiProvider,
        code: Int,
        rawBody: String
    ): ClassifiedError {
        val lower = rawBody.lowercase()
        val apiMessage = extractErrorMessage(rawBody)

        return when {
            code == 401 || lower.contains("invalid_api_key") || lower.contains("api_key_invalid") ||
                lower.contains("api key not valid") || lower.contains("incorrect api key") -> {
                ClassifiedError(
                    ConnectionState.INVALID_KEY,
                    "${provider.displayName}: Invalid API key (HTTP $code). Double-check or replace your key."
                )
            }

            lower.contains("insufficient_quota") || lower.contains("billing") ||
                lower.contains("credit") || lower.contains("exceeded your current quota") -> {
                ClassifiedError(
                    ConnectionState.BILLING_ERROR,
                    "${provider.displayName}: Quota or billing issue (HTTP $code). ${apiMessage.ifBlank { "Check your plan and billing limits." }}"
                )
            }

            code == 429 || lower.contains("resource_exhausted") || lower.contains("rate_limit") -> {
                ClassifiedError(
                    ConnectionState.QUOTA_EXCEEDED,
                    "${provider.displayName}: Rate limit or quota exceeded (HTTP 429). ${apiMessage.ifBlank { "Wait a moment or check account quota." }}"
                )
            }

            code == 403 -> {
                ClassifiedError(
                    ConnectionState.INVALID_KEY,
                    "${provider.displayName}: Access denied (HTTP 403). ${apiMessage.ifBlank { "Verify key permissions, billing, or regional access." }}"
                )
            }

            code == 404 -> {
                ClassifiedError(
                    ConnectionState.ERROR,
                    "${provider.displayName}: Selected model or endpoint not found (HTTP 404). ${apiMessage.ifBlank { "Try choosing another model." }}"
                )
            }

            else -> {
                ClassifiedError(
                    ConnectionState.ERROR,
                    "${provider.displayName} API error (HTTP $code): ${apiMessage.ifBlank { rawBody.take(180) }}"
                )
            }
        }
    }

    private fun extractErrorMessage(rawBody: String): String {
        return runCatching {
            val root = JSONObject(rawBody)
            root.optJSONObject("error")?.optString("message").orEmpty()
                .ifBlank { root.optString("message").orEmpty() }
        }.getOrDefault("").trim()
    }
}
