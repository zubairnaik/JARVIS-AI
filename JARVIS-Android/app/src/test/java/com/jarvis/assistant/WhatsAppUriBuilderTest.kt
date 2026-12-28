package com.jarvis.assistant

import com.jarvis.assistant.integrations.whatsapp.WhatsAppUriBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsAppUriBuilderTest {

    @Test
    fun normalizesIndianAndInternationalNumbers() {
        assertEquals("919876543210", WhatsAppUriBuilder.normalizePhoneDigits("+91 98765-43210"))
        assertEquals("919876543210", WhatsAppUriBuilder.normalizePhoneDigits("9876543210"))
        assertEquals("919876543210", WhatsAppUriBuilder.normalizePhoneDigits("09876543210"))
        assertEquals("14155552671", WhatsAppUriBuilder.normalizePhoneDigits("+1 (415) 555-2671"))
        assertEquals("", WhatsAppUriBuilder.normalizePhoneDigits("   "))
    }

    @Test
    fun buildsEncodedSendUriWithAndWithoutPhone() {
        val withPhone = WhatsAppUriBuilder.buildSendUri("919876543210", "Hello bhai, kya haal?")
        assertTrue(withPhone.startsWith("https://api.whatsapp.com/send?phone=919876543210&text="))
        assertTrue(withPhone.contains("Hello+bhai"))

        val noPhone = WhatsAppUriBuilder.buildSendUri("", "Test message")
        assertTrue(noPhone.startsWith("https://api.whatsapp.com/send?text="))
        assertFalse(noPhone.contains("phone="))
    }
}
