package com.jarvis.assistant

import com.jarvis.assistant.integrations.spotify.SpotifyPkceHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest
import java.util.Base64

class SpotifyPkceHelperTest {

    @Test
    fun verifierIsUrlSafeAndProperLength() {
        val v1 = SpotifyPkceHelper.generateCodeVerifier()
        val v2 = SpotifyPkceHelper.generateCodeVerifier()
        assertNotEquals(v1, v2)
        assertTrue(v1.length in 43..128)
        assertFalse(v1.contains("="))
        assertFalse(v1.contains("+"))
        assertFalse(v1.contains("/"))
    }

    @Test
    fun codeChallengeMatchesSha256Base64Url() {
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        val expected = Base64.getUrlEncoder().withoutPadding().encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        )
        assertEquals(expected, SpotifyPkceHelper.deriveCodeChallenge(verifier))
    }

    @Test
    fun authorizeUrlUsesPkceAndCustomScheme() {
        val url = SpotifyPkceHelper.buildAuthorizeUrl(
            clientId = "abc123",
            redirectUri = "jarvis-spotify://callback",
            state = "xyz",
            codeChallenge = "chal"
        )
        assertTrue(url.startsWith("https://accounts.spotify.com/authorize?"))
        assertTrue(url.contains("response_type=code"))
        assertTrue(url.contains("code_challenge_method=S256"))
        assertTrue(url.contains("code_challenge=chal"))
        assertTrue(url.contains("state=xyz"))
        assertTrue(url.contains("redirect_uri=jarvis-spotify%3A%2F%2Fcallback"))
        assertFalse(url.contains("token"))
    }
}
