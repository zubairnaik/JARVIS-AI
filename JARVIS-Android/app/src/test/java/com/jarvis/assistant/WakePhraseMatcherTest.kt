package com.jarvis.assistant

import com.jarvis.assistant.voice.WakePhraseMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakePhraseMatcherTest {

    @Test
    fun matchesEnglishAndExtractsCommand() {
        val res = WakePhraseMatcher.match("Hey Jarvis, open Spotify", "hey jarvis")
        assertTrue(res.matched)
        assertEquals("open Spotify", res.trailingCommand)
    }

    @Test
    fun matchesHindiWakePhrase() {
        val res = WakePhraseMatcher.match("हे जार्विस आज का मौसम बताओ", "hey jarvis")
        assertTrue(res.matched)
        assertEquals("आज का मौसम बताओ", res.trailingCommand)
    }

    @Test
    fun matchesCustomWakePhrase() {
        val res = WakePhraseMatcher.match("Hello Bhavishya set a timer", "hello bhavishya")
        assertTrue(res.matched)
        assertEquals("set a timer", res.trailingCommand)
    }

    @Test
    fun rejectsUnrelatedTextAndPartialWordMatches() {
        assertFalse(WakePhraseMatcher.match("jarvisian philosophy", "jarvis").matched)
        assertFalse(WakePhraseMatcher.match("What is the time today", "hey jarvis").matched)
    }
}
