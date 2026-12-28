package com.jarvis.assistant.integrations.whatsapp

import java.net.URLEncoder

object WhatsAppUriBuilder {

    /**
     * Strips formatting characters and returns digits-only international number format
     * expected by WhatsApp deep links (e.g. "+91 98765-43210" -> "919876543210").
     * Does NOT invent country codes if ambiguous unless defaultCountryCode is provided
     * for 10-digit local numbers.
     */
    fun normalizePhoneDigits(rawPhone: String, defaultCountryCode: String = "91"): String {
        val trimmed = rawPhone.trim()
        val hasPlus = trimmed.startsWith("+")
        val digits = trimmed.filter { it.isDigit() }
        if (digits.isEmpty()) return ""
        return when {
            hasPlus -> digits
            digits.length == 10 && defaultCountryCode.isNotBlank() -> defaultCountryCode + digits
            digits.startsWith("0") && digits.length == 11 && defaultCountryCode.isNotBlank() ->
                defaultCountryCode + digits.drop(1)
            else -> digits
        }
    }

    fun buildSendUri(phoneDigits: String, message: String): String {
        val encodedText = URLEncoder.encode(message, "UTF-8")
        return if (phoneDigits.isNotBlank()) {
            "https://api.whatsapp.com/send?phone=$phoneDigits&text=$encodedText"
        } else {
            "https://api.whatsapp.com/send?text=$encodedText"
        }
    }
}
