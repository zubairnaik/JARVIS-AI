package com.jarvis.assistant.integrations.spotify

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import com.jarvis.assistant.BuildConfig
import com.jarvis.assistant.core.security.SecureCredentialStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class SpotifyAuthStatus(
    val isConnected: Boolean = false,
    val profileName: String = "",
    val hasClientId: Boolean = false
)

class SpotifyAuthManager(
    private val context: Context,
    private val credentialStore: SecureCredentialStore
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val _authStatus = MutableStateFlow(currentStatus())
    val authStatus: StateFlow<SpotifyAuthStatus> = _authStatus.asStateFlow()

    fun refreshStatus() {
        _authStatus.value = currentStatus()
    }

    private fun currentStatus() = SpotifyAuthStatus(
        isConnected = credentialStore.isSpotifyConnected(),
        profileName = credentialStore.getSpotifyProfileName(),
        hasClientId = credentialStore.hasSpotifyClientId()
    )

    fun startAuthorization(activityContext: Context): Result<Unit> {
        val clientId = credentialStore.getSpotifyClientId()
        if (clientId.isBlank()) {
            return Result.failure(
                IllegalStateException(
                    "Spotify Client ID is not configured. Add it in Settings or local.properties."
                )
            )
        }

        val state = SpotifyPkceHelper.generateState()
        val verifier = SpotifyPkceHelper.generateCodeVerifier()
        val challenge = SpotifyPkceHelper.deriveCodeChallenge(verifier)
        credentialStore.savePkceSession(state = state, codeVerifier = verifier)

        val authUrl = SpotifyPkceHelper.buildAuthorizeUrl(
            clientId = clientId,
            redirectUri = BuildConfig.SPOTIFY_REDIRECT_URI,
            state = state,
            codeChallenge = challenge
        )

        return try {
            val customTabs = CustomTabsIntent.Builder().build()
            customTabs.launchUrl(activityContext, Uri.parse(authUrl))
            Result.success(Unit)
        } catch (_: Exception) {
            try {
                val fallback = Intent(Intent.ACTION_VIEW, Uri.parse(authUrl))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(fallback)
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    suspend fun handleRedirectUri(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        if (uri.scheme != "jarvis-spotify" || uri.host != "callback") {
            return@withContext Result.failure(IllegalArgumentException("Unexpected redirect URI."))
        }

        val error = uri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            credentialStore.clearPkceSession()
            return@withContext Result.failure(IllegalStateException("Spotify auth cancelled: $error"))
        }

        val returnedState = uri.getQueryParameter("state").orEmpty()
        val expectedState = credentialStore.getPkceState()
        val verifier = credentialStore.getPkceVerifier()
        if (expectedState.isBlank() || returnedState != expectedState || verifier.isBlank()) {
            credentialStore.clearPkceSession()
            return@withContext Result.failure(IllegalStateException("OAuth state verification failed."))
        }

        val code = uri.getQueryParameter("code").orEmpty()
        if (code.isBlank()) {
            credentialStore.clearPkceSession()
            return@withContext Result.failure(IllegalStateException("Spotify did not return an authorization code."))
        }

        val clientId = credentialStore.getSpotifyClientId()
        val formBody = FormBody.Builder()
            .add("client_id", clientId)
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", BuildConfig.SPOTIFY_REDIRECT_URI)
            .add("code_verifier", verifier)
            .build()

        val request = Request.Builder()
            .url(TOKEN_ENDPOINT)
            .post(formBody)
            .build()

        credentialStore.clearPkceSession()

        try {
            client.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Spotify token exchange failed (${response.code}): $raw")
                    )
                }
                val json = JSONObject(raw)
                val accessToken = json.getString("access_token")
                val refreshToken = json.optString("refresh_token", "")
                val expiresIn = json.optLong("expires_in", 3600L)
                credentialStore.saveSpotifyTokens(accessToken, refreshToken, expiresIn)
                val displayName = fetchProfileName(accessToken).ifBlank { "Connected Account" }
                credentialStore.saveSpotifyProfileName(displayName)
                refreshStatus()
                Result.success(displayName)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getValidAccessToken(): Result<String> = withContext(Dispatchers.IO) {
        val access = credentialStore.getSpotifyAccessToken()
        val expiresAt = credentialStore.getSpotifyTokenExpiresAt()
        if (access.isNotBlank() && System.currentTimeMillis() < expiresAt) {
            return@withContext Result.success(access)
        }

        val refreshToken = credentialStore.getSpotifyRefreshToken()
        val clientId = credentialStore.getSpotifyClientId()
        if (refreshToken.isBlank() || clientId.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Spotify account is not connected. Connect it in Hub > Spotify.")
            )
        }

        val formBody = FormBody.Builder()
            .add("client_id", clientId)
            .add("grant_type", "refresh_token")
            .add("refresh_token", refreshToken)
            .build()

        val request = Request.Builder()
            .url(TOKEN_ENDPOINT)
            .post(formBody)
            .build()

        try {
            client.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    if (response.code == 400 || response.code == 401) {
                        credentialStore.clearSpotifySession()
                        refreshStatus()
                    }
                    return@withContext Result.failure(
                        IllegalStateException("Spotify token refresh failed (${response.code}). Please reconnect Spotify.")
                    )
                }
                val json = JSONObject(raw)
                val newAccess = json.getString("access_token")
                val newRefresh = json.optString("refresh_token", refreshToken)
                val expiresIn = json.optLong("expires_in", 3600L)
                credentialStore.saveSpotifyTokens(newAccess, newRefresh, expiresIn)
                refreshStatus()
                Result.success(newAccess)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun disconnect() {
        credentialStore.clearSpotifySession()
        refreshStatus()
    }

    private fun fetchProfileName(accessToken: String): String {
        return try {
            val request = Request.Builder()
                .url("https://api.spotify.com/v1/me")
                .addHeader("Authorization", "Bearer $accessToken")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return ""
                val json = JSONObject(response.body?.string().orEmpty())
                json.optString("display_name").ifBlank { json.optString("id") }
            }
        } catch (_: Exception) {
            ""
        }
    }

    companion object {
        private const val TOKEN_ENDPOINT = "https://accounts.spotify.com/api/token"
    }
}
