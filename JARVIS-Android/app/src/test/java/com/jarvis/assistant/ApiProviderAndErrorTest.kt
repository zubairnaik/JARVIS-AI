package com.jarvis.assistant

import com.jarvis.assistant.ai.ApiConnectionTester
import com.jarvis.assistant.ai.ApiErrorClassifier
import com.jarvis.assistant.core.security.SecureCredentialStore
import com.jarvis.assistant.data.model.AiProvider
import com.jarvis.assistant.data.model.ConnectionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiProviderAndErrorTest {

    @Test
    fun classifiesInvalidKeyQuotaBillingAndModelErrors() {
        val invalid = ApiErrorClassifier.classifyHttpError(
            AiProvider.OPENAI,
            401,
            """{"error":{"message":"Incorrect API key provided","type":"invalid_request_error","code":"invalid_api_key"}}"""
        )
        assertEquals(ConnectionState.INVALID_KEY, invalid.state)

        val billing = ApiErrorClassifier.classifyHttpError(
            AiProvider.OPENAI,
            429,
            """{"error":{"message":"You exceeded your current quota, please check your plan and billing details.","code":"insufficient_quota"}}"""
        )
        assertEquals(ConnectionState.BILLING_ERROR, billing.state)

        val rateLimit = ApiErrorClassifier.classifyHttpError(
            AiProvider.GEMINI,
            429,
            """{"error":{"message":"Resource has been exhausted.","status":"RESOURCE_EXHAUSTED"}}"""
        )
        assertEquals(ConnectionState.QUOTA_EXCEEDED, rateLimit.state)

        val missingModel = ApiErrorClassifier.classifyHttpError(
            AiProvider.GEMINI,
            404,
            """{"error":{"message":"models/bad-model is not found"}}"""
        )
        assertEquals(ConnectionState.ERROR, missingModel.state)
    }

    @Test
    fun parsesGeminiAndOpenAiModelListsCorrectly() {
        val geminiRaw = """
            {"models":[
              {"name":"models/gemini-3.8-flash","supportedGenerationMethods":["generateContent"]},
              {"name":"models/text-embedding-004","supportedGenerationMethods":["embedContent"]},
              {"name":"models/gemini-3.8-flash-tts","supportedGenerationMethods":["generateContent"]},
              {"name":"models/gemini-2.5-flash","supportedGenerationMethods":["generateContent"]}
            ]}
        """.trimIndent()
        val geminiModels = ApiConnectionTester.parseGeminiModels(geminiRaw)
        assertEquals(listOf("gemini-3.8-flash", "gemini-2.5-flash"), geminiModels)

        val openAiRaw = """
            {"data":[
              {"id":"gpt-4o-mini"},
              {"id":"gpt-4o"},
              {"id":"text-embedding-3-small"},
              {"id":"whisper-1"},
              {"id":"gpt-image-2.5-flare"},
              {"id":"gpt-5-mini"}
            ]}
        """.trimIndent()
        val openAiModels = ApiConnectionTester.parseOpenAiModels(openAiRaw)
        assertTrue(openAiModels.contains("gpt-4o-mini"))
        assertTrue(openAiModels.contains("gpt-4o"))
        assertTrue(openAiModels.contains("gpt-5-mini"))
        assertFalse(openAiModels.contains("text-embedding-3-small"))
        assertFalse(openAiModels.contains("whisper-1"))
        assertFalse(openAiModels.contains("gpt-image-2.5-flare"))
    }

    @Test
    fun masksApiKeysWithoutExposingMiddle() {
        assertEquals("", SecureCredentialStore.maskApiKey("   "))
        assertEquals("sk-p••••9876", SecureCredentialStore.maskApiKey("sk-proj-abcdef12345678909876"))
        assertEquals("••••56", SecureCredentialStore.maskApiKey("123456"))
    }
}
