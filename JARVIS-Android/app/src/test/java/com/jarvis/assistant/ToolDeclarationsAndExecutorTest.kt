package com.jarvis.assistant

import com.jarvis.assistant.ai.ToolDeclarations
import com.jarvis.assistant.ai.ToolExecutor
import com.jarvis.assistant.data.model.ActionStatus
import com.jarvis.assistant.data.model.ToolActionResult
import com.jarvis.assistant.weather.WeatherRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class ToolDeclarationsAndExecutorTest {

    @Test
    fun allToolSchemasDeclareExplicitTypedProperties() {
        val declarations = ToolDeclarations.buildFunctionDeclarations()
        assertTrue(declarations.length() >= 20)

        for (i in 0 until declarations.length()) {
            val fn = declarations.getJSONObject(i)
            assertTrue(fn.getString("name").isNotBlank())
            val params = fn.optJSONObject("parameters") ?: continue
            val props = params.optJSONObject("properties")
            assertNotNull("Tool ${fn.getString("name")} must define properties", props)
            val keys = props!!.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val propType = props.getJSONObject(key).getString("type")
                assertTrue(
                    "Unconstrained OBJECT param '$key' in ${fn.getString("name")} breaks Gemini 3 function calling",
                    propType != "OBJECT"
                )
            }
        }
    }

    @Test
    fun actionResultSetsSucceededFlagTruthfully() {
        val ok = ToolActionResult(ActionStatus.SUCCEEDED, "Done", "Worked").toGeminiResponseJson()
        assertTrue(ok.getBoolean("succeeded"))

        val pending = ToolActionResult(ActionStatus.AWAITING_CONFIRMATION, "Confirm", "Wait").toGeminiResponseJson()
        assertFalse(pending.getBoolean("succeeded"))

        val failed = ToolActionResult(ActionStatus.FAILED, "Fail", "Oops").toGeminiResponseJson()
        assertFalse(failed.getBoolean("succeeded"))

        val awaitingUser = ToolActionResult(ActionStatus.OPENED_APP_AWAITING_USER, "Opened", "Tap send").toGeminiResponseJson()
        assertFalse(awaitingUser.getBoolean("succeeded"))
    }

    @Test
    fun parsesReminderTimesAndWmoWeatherCodes() {
        val base = 1_760_000_000_000L
        assertEquals(base + 15 * 60_000L, ToolExecutor.resolveReminderTimeMillis(15, null, nowMillis = base))
        assertNotNull(ToolExecutor.resolveReminderTimeMillis(null, "2026-12-28T18:30:00+05:30"))
        assertNotNull(ToolExecutor.resolveReminderTimeMillis(null, "2026-12-28T18:30", zoneId = ZoneId.of("Asia/Kolkata")))
        assertNull(ToolExecutor.resolveReminderTimeMillis(null, "not-a-date"))

        assertEquals("Clear sky", WeatherRepository.mapWmoCode(0))
        assertEquals("Thunderstorm", WeatherRepository.mapWmoCode(95))
    }

    @Test
    fun openAiToolsIncludeAllNewVoiceControlFunctionsWithLowercaseTypes() {
        val tools = ToolDeclarations.buildOpenAiTools()
        assertTrue(tools.length() >= 25)
        val names = mutableSetOf<String>()
        for (i in 0 until tools.length()) {
            val wrapper = tools.getJSONObject(i)
            assertEquals("function", wrapper.getString("type"))
            val fn = wrapper.getJSONObject("function")
            names.add(fn.getString("name"))
            val params = fn.getJSONObject("parameters")
            assertEquals("object", params.getString("type"))
        }
        assertTrue("call_contact" in names)
        assertTrue("spotify_play_in_app" in names)
        assertTrue("media_control" in names)
        assertTrue("toggle_bluetooth" in names)
        assertTrue("set_brightness" in names)
        assertTrue("whatsapp_prepare_message" in names)
    }
}
