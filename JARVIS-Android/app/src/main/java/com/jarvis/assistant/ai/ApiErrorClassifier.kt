package com.jarvis.assistant.ai

import com.jarvis.assistant.data.model.AiProvider
import com.jarvis.assistant.data.model.ConnectionState
import org.json.JSONObject

object ApiErrorClassifier {

    data class ClassifiedError(
        val state: ConnectionState,
        val userMessage: String,
        val httpCode: Int,
        val errorCode: String?,
        val errorDetails: String?
    )

    fun classifyHttpError(
        provider: AiProvider,
        code: Int,
        rawBody: String,
        endpoint: String? = null,
        model: String? = null
    ): ClassifiedError {
        val lower = rawBody.lowercase()
        val parsed = parseErrorJson(rawBody)
        val errorCode = parsed.codeOrStatus?.takeIf { it.isNotBlank() }
        val apiMessage = parsed.message.ifBlank { rawBody.trim().take(260) }
        val details = parsed.quotaDetails?.takeIf { it.isNotBlank() }

        val codeTag = if (!errorCode.isNullOrBlank()) " [$errorCode]" else ""
        val modelTag = if (!model.isNullOrBlank()) " on model '$model'" else ""
        val detailsSuffix = if (!details.isNullOrBlank()) "\nQuota details: $details" else ""
        val endpointSuffix = if (!endpoint.isNullOrBlank()) "\nEndpoint: $endpoint" else ""

        val state = when {
            code == 401 || lower.contains("invalid_api_key") || lower.contains("api_key_invalid") ||
                lower.contains("api key not valid") || lower.contains("incorrect api key") ->
                ConnectionState.INVALID_KEY

            lower.contains("insufficient_quota") || lower.contains("no credits remaining") ||
                lower.contains("billing_not_active") || lower.contains("credit_balance") ||
                (provider == AiProvider.OPENAI && lower.contains("exceeded your current quota")) ->
                ConnectionState.BILLING_ERROR

            code == 429 || lower.contains("resource_exhausted") || lower.contains("rate_limit") ->
                ConnectionState.QUOTA_EXCEEDED

            code == 403 ->
                ConnectionState.INVALID_KEY

            else ->
                ConnectionState.ERROR
        }

        val header = when (state) {
            ConnectionState.INVALID_KEY -> "${provider.displayName} Auth/Access Error (HTTP $code)$codeTag$modelTag"
            ConnectionState.BILLING_ERROR -> "${provider.displayName} Quota/Billing Error (HTTP $code)$codeTag$modelTag"
            ConnectionState.QUOTA_EXCEEDED -> "${provider.displayName} Rate Limit / Quota Error (HTTP $code)$codeTag$modelTag"
            else -> "${provider.displayName} API Error (HTTP $code)$codeTag$modelTag"
        }

        val fullMessage = buildString {
            append(header)
            if (apiMessage.isNotBlank()) {
                append(": ")
                append(apiMessage)
            }
            append(detailsSuffix)
            append(endpointSuffix)
        }

        return ClassifiedError(
            state = state,
            userMessage = fullMessage,
            httpCode = code,
            errorCode = errorCode,
            errorDetails = details
        )
    }

    private data class ParsedError(
        val message: String,
        val codeOrStatus: String?,
        val quotaDetails: String?
    )

    private fun parseErrorJson(rawBody: String): ParsedError {
        return runCatching {
            val root = JSONObject(rawBody)
            val errObj = root.optJSONObject("error")
            if (errObj == null) {
                return@runCatching ParsedError(
                    message = root.optString("message", "").trim(),
                    codeOrStatus = root.optString("code", "").ifBlank { null },
                    quotaDetails = null
                )
            }

            val message = errObj.optString("message", "").trim()
            val status = errObj.optString("status", "").trim()
            val codeStr = when {
                errObj.has("code") && !errObj.isNull("code") -> errObj.optString("code", "").trim()
                else -> ""
            }
            val typeStr = errObj.optString("type", "").trim()

            val codeParts = listOf(status, codeStr, typeStr)
                .filter { it.isNotBlank() && it != "null" && !it.all(Char::isDigit) }
                .distinct()
            val codeOrStatus = codeParts.joinToString(" / ").ifBlank {
                codeStr.takeIf { it.isNotBlank() && it != "null" }
            }

            val violations = buildList {
                val detailsArr = errObj.optJSONArray("details")
                if (detailsArr != null) {
                    for (i in 0 until detailsArr.length()) {
                        val d = detailsArr.optJSONObject(i) ?: continue
                        val vArr = d.optJSONArray("violations")
                        if (vArr != null) {
                            for (j in 0 until vArr.length()) {
                                val v = vArr.optJSONObject(j) ?: continue
                                val metric = v.optString("quotaMetric", "")
                                val qId = v.optString("quotaId", "")
                                val qVal = v.optString("quotaValue", "")
                                val parts = listOfNotNull(
                                    metric.takeIf { it.isNotBlank() },
                                    qId.takeIf { it.isNotBlank() },
                                    qVal.takeIf { it.isNotBlank() }?.let { "limit=$it" }
                                )
                                if (parts.isNotEmpty()) add(parts.joinToString(" "))
                            }
                        }
                    }
                }
            }

            ParsedError(
                message = message,
                codeOrStatus = codeOrStatus,
                quotaDetails = violations.joinToString("; ").ifBlank { null }
            )
        }.getOrDefault(ParsedError(message = "", codeOrStatus = null, quotaDetails = null))
    }
}
