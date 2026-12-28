package com.jarvis.assistant.integrations.spotify

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

object SpotifyPkceHelper {
    private val secureRandom = SecureRandom()

    fun generateCodeVerifier(byteLength: Int = 64): String {
        val bytes = ByteArray(byteLength.coerceIn(32, 96))
        secureRandom.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun generateState(): String {
        val bytes = ByteArray(16)
        secureRandom.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun deriveCodeChallenge(codeVerifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(codeVerifier.toByteArray(Charsets.US_ASCII))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    fun buildAuthorizeUrl(
        clientId: String,
        redirectUri: String,
        state: String,
        codeChallenge: String,
        scopes: List<String> = DEFAULT_SCOPES
    ): String {
        val params = listOf(
            "response_type" to "code",
            "client_id" to clientId,
            "scope" to scopes.joinToString(" "),
            "redirect_uri" to redirectUri,
            "state" to state,
            "code_challenge_method" to "S256",
            "code_challenge" to codeChallenge
        ).joinToString("&") { (k, v) ->
            "$k=${java.net.URLEncoder.encode(v, "UTF-8")}"
        }
        return "https://accounts.spotify.com/authorize?$params"
    }

    val DEFAULT_SCOPES = listOf(
        "user-read-private",
        "playlist-read-private",
        "playlist-modify-public",
        "playlist-modify-private",
        "user-read-playback-state",
        "user-modify-playback-state",
        "user-read-currently-playing"
    )
}
