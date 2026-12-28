package com.jarvis.assistant

import com.jarvis.assistant.ai.ApiConnectionTester
import com.jarvis.assistant.core.security.SecureCredentialStore
import com.jarvis.assistant.data.model.AiProvider
import com.jarvis.assistant.data.model.ConnectionState
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class ApiConnectionTesterHttpTest {

    private lateinit var serverSocket: ServerSocket
    private lateinit var serverThread: Thread
    private lateinit var baseUrl: String
    private val running = AtomicBoolean(true)

    private val geminiGenCalls = AtomicInteger(0)
    private val openAiChatCalls = AtomicInteger(0)
    private val seenHeaders = ConcurrentHashMap<String, String>()

    @Volatile private var geminiGenStatus = 200
    @Volatile private var openAiChatStatus = 200

    @Before
    fun setUp() {
        geminiGenCalls.set(0)
        openAiChatCalls.set(0)
        seenHeaders.clear()
        geminiGenStatus = 200
        openAiChatStatus = 200
        running.set(true)

        serverSocket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        baseUrl = "http://127.0.0.1:${serverSocket.localPort}"

        serverThread = thread(isDaemon = true) {
            while (running.get()) {
                val socket = try {
                    serverSocket.accept()
                } catch (_: SocketException) {
                    break
                }
                socket.use { s ->
                    val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
                    val requestLine = reader.readLine() ?: return@use
                    val path = requestLine.split(" ").getOrNull(1).orEmpty().substringBefore("?")
                    val reqHeaders = mutableMapOf<String, String>()
                    var contentLength = 0
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                        val idx = line.indexOf(':')
                        if (idx > 0) {
                            val name = line.substring(0, idx).trim().lowercase()
                            val value = line.substring(idx + 1).trim()
                            reqHeaders[name] = value
                            if (name == "content-length") {
                                contentLength = value.toIntOrNull() ?: 0
                            }
                        }
                    }
                    if (contentLength > 0) {
                        val buf = CharArray(contentLength)
                        var read = 0
                        while (read < contentLength) {
                            val n = reader.read(buf, read, contentLength - read)
                            if (n <= 0) break
                            read += n
                        }
                    }

                    val (status, body) = route(path, reqHeaders)
                    val bytes = body.toByteArray(Charsets.UTF_8)
                    val statusText = if (status == 200) "OK" else "Too Many Requests"
                    val response = "HTTP/1.1 $status $statusText\r\n" +
                        "Content-Type: application/json\r\n" +
                        "Content-Length: ${bytes.size}\r\n" +
                        "Connection: close\r\n\r\n"
                    val out = s.getOutputStream()
                    out.write(response.toByteArray(Charsets.US_ASCII))
                    out.write(bytes)
                    out.flush()
                }
            }
        }
    }

    private fun route(path: String, headers: Map<String, String>): Pair<Int, String> {
        return when {
            path.startsWith("/v1beta/models") && path.endsWith(":generateContent") -> {
                geminiGenCalls.incrementAndGet()
                headers.forEach { (k, v) -> seenHeaders["gemini_$k"] = v }
                if (geminiGenStatus == 200) {
                    200 to """{"candidates":[{"content":{"parts":[{"text":"OK"}]}}]}"""
                } else {
                    429 to """{"error":{"code":429,"status":"RESOURCE_EXHAUSTED","message":"You exceeded your current quota.","details":[{"violations":[{"quotaMetric":"generativelanguage.googleapis.com/generate_content_free_tier_requests","quotaId":"GenerateRequestsPerDayPerProjectPerModel-FreeTier","quotaValue":"0"}]}]}}"""
                }
            }
            path.startsWith("/v1beta/models") -> {
                headers.forEach { (k, v) -> seenHeaders["gemini_models_$k"] = v }
                200 to """{"models":[{"name":"models/gemini-2.5-flash","supportedGenerationMethods":["generateContent"]}]}"""
            }
            path == "/v1/models" -> {
                headers.forEach { (k, v) -> seenHeaders["openai_models_$k"] = v }
                200 to """{"data":[{"id":"gpt-4o-mini"},{"id":"gpt-4o"}]}"""
            }
            path == "/v1/chat/completions" -> {
                openAiChatCalls.incrementAndGet()
                headers.forEach { (k, v) -> seenHeaders["openai_chat_$k"] = v }
                if (openAiChatStatus == 200) {
                    200 to """{"choices":[{"message":{"content":"OK"}}]}"""
                } else {
                    429 to """{"error":{"message":"No credits remaining. Add credits to continue using the API.","type":"insufficient_quota","code":"insufficient_quota"}}"""
                }
            }
            else -> 404 to """{"error":{"message":"Not found: $path"}}"""
        }
    }

    @After
    fun tearDown() {
        running.set(false)
        runCatching { serverSocket.close() }
        runCatching { serverThread.join(1000) }
    }

    @Test
    fun geminiTwoStageTestVerifiesHeadersAndNoRetryOn429() = runTest {
        val tester = ApiConnectionTester(
            geminiBaseUrl = "$baseUrl/v1beta",
            openAiBaseUrl = "$baseUrl/v1"
        )

        geminiGenStatus = 429
        val fail = tester.testProvider(
            provider = AiProvider.GEMINI,
            apiKey = " \"AIzaTestKey12345\n\" ",
            selectedModel = "gemini-2.5-flash",
            keySource = "Custom key (Keystore encrypted)"
        )
        assertEquals(ConnectionState.QUOTA_EXCEEDED, fail.status.state)
        assertEquals(429, fail.status.httpCode)
        assertEquals(1, geminiGenCalls.get())
        assertEquals("AIzaTestKey12345", seenHeaders["gemini_x-goog-api-key"])
        assertNull(seenHeaders["gemini_authorization"])
        assertTrue(fail.status.message.contains("RESOURCE_EXHAUSTED"))
        assertTrue(fail.status.errorDetails.orEmpty().contains("FreeTier"))

        geminiGenStatus = 200
        val ok = tester.testProvider(
            provider = AiProvider.GEMINI,
            apiKey = "AIzaTestKey12345",
            selectedModel = "gemini-2.5-flash",
            keySource = "Custom key (Keystore encrypted)"
        )
        assertEquals(ConnectionState.CONNECTED, ok.status.state)
        assertEquals(200, ok.status.httpCode)
        assertTrue(ok.status.message.contains("OK"))
    }

    @Test
    fun openAiTwoStageTestVerifiesNoOrgHeadersAndNoRetryOn429() = runTest {
        val tester = ApiConnectionTester(
            geminiBaseUrl = "$baseUrl/v1beta",
            openAiBaseUrl = "$baseUrl/v1"
        )

        openAiChatStatus = 429
        val fail = tester.testProvider(
            provider = AiProvider.OPENAI,
            apiKey = "Bearer sk-test-openai-key-9999",
            selectedModel = "gpt-4o-mini",
            keySource = "Custom key (Keystore encrypted)"
        )
        assertEquals(ConnectionState.BILLING_ERROR, fail.status.state)
        assertEquals(429, fail.status.httpCode)
        assertEquals(1, openAiChatCalls.get())
        assertEquals("Bearer sk-test-openai-key-9999", seenHeaders["openai_chat_authorization"])
        assertNull(seenHeaders["openai_chat_openai-organization"])
        assertNull(seenHeaders["openai_chat_openai-project"])
        assertNull(seenHeaders["openai_chat_x-goog-api-key"])
        assertTrue(fail.status.message.contains("No credits remaining"))
        assertTrue(fail.status.message.contains("insufficient_quota"))

        openAiChatStatus = 200
        val ok = tester.testProvider(
            provider = AiProvider.OPENAI,
            apiKey = "sk-test-openai-key-9999",
            selectedModel = "gpt-4o-mini",
            keySource = "Custom key (Keystore encrypted)"
        )
        assertEquals(ConnectionState.CONNECTED, ok.status.state)
        assertEquals(200, ok.status.httpCode)
        assertTrue(ok.status.message.contains("OK"))
    }

    @Test
    fun sanitizesPastedKeysSafely() {
        assertEquals("sk-abc123", SecureCredentialStore.sanitizeApiKey("  Bearer \"sk-abc123\"\n "))
        assertEquals("AIzaXYZ", SecureCredentialStore.sanitizeApiKey("'AIzaXYZ\r\n'"))
    }
}
