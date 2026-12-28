package com.jarvis.assistant.core.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.jarvis.assistant.BuildConfig
import com.jarvis.assistant.data.model.AiProvider

/**
 * Android Keystore-backed encrypted store for all API keys and OAuth tokens.
 * Uses synchronous commit() for API keys, provider selection, and models so
 * reads immediately following Save/Update/Delete/Switch never return stale cached values.
 * Never logs keys, never writes secrets to plaintext disk.
 */
class SecureCredentialStore(context: Context) {

    var usingInMemoryFallback: Boolean = false
        private set

    var storageInitError: String? = null
        private set

    private val prefs: SharedPreferences = createEncryptedPrefs(context.applicationContext)

    private fun createEncryptedPrefs(appContext: Context): SharedPreferences {
        return try {
            createKeystorePrefs(appContext)
        } catch (first: Exception) {
            // Reset corrupted encrypted prefs file once (e.g. after keystore invalidation/restore)
            runCatching { appContext.deleteSharedPreferences(PREFS_NAME) }
            try {
                createKeystorePrefs(appContext)
            } catch (second: Exception) {
                usingInMemoryFallback = true
                storageInitError = second.message ?: first.message ?: "Keystore unavailable"
                InMemorySharedPreferences()
            }
        }
    }

    private fun createKeystorePrefs(appContext: Context): SharedPreferences {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            appContext,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    // --- Active Provider & Models ---
    fun getActiveProvider(): AiProvider {
        val raw = prefs.getString(KEY_ACTIVE_PROVIDER, AiProvider.GEMINI.name).orEmpty()
        return runCatching { AiProvider.valueOf(raw) }.getOrDefault(AiProvider.GEMINI)
    }

    fun setActiveProvider(provider: AiProvider) {
        prefs.edit().putString(KEY_ACTIVE_PROVIDER, provider.name).commit()
    }

    fun getGeminiModel(): String {
        val saved = prefs.getString(KEY_GEMINI_MODEL, "").orEmpty().trim()
        return saved.ifBlank { BuildConfig.GEMINI_MODEL.ifBlank { AiProvider.GEMINI.defaultModel } }
    }

    fun setGeminiModel(model: String) {
        val clean = model.trim().removePrefix("models/")
        if (clean.isNotBlank()) {
            prefs.edit().putString(KEY_GEMINI_MODEL, clean).commit()
        }
    }

    fun getOpenAiModel(): String {
        val saved = prefs.getString(KEY_OPENAI_MODEL, "").orEmpty().trim()
        return saved.ifBlank { AiProvider.OPENAI.defaultModel }
    }

    fun setOpenAiModel(model: String) {
        val clean = model.trim()
        if (clean.isNotBlank()) {
            prefs.edit().putString(KEY_OPENAI_MODEL, clean).commit()
        }
    }

    // --- Strict Key Lookup (provider-isolated, sanitized) ---
    fun getApiKey(provider: AiProvider): String = when (provider) {
        AiProvider.GEMINI -> getGeminiApiKey()
        AiProvider.OPENAI -> getOpenAiApiKey()
    }

    fun getKeySourceLabel(provider: AiProvider): String = when (provider) {
        AiProvider.GEMINI -> when {
            hasCustomGeminiKey() -> "Custom key (Keystore encrypted)"
            isUsingBuildConfigGeminiKey() -> "BuildConfig fallback (from build secret)"
            else -> "No key configured"
        }
        AiProvider.OPENAI -> if (hasOpenAiKey()) "Custom key (Keystore encrypted)" else "No key configured"
    }

    // --- Gemini API Key ---
    fun getGeminiApiKey(): String {
        val overrideKey = sanitizeApiKey(prefs.getString(KEY_GEMINI_API_KEY, "").orEmpty())
        if (overrideKey.isNotBlank()) return overrideKey
        val disabledFallback = prefs.getBoolean(KEY_DISABLE_BUILDCONFIG_GEMINI, false)
        return if (disabledFallback) "" else sanitizeApiKey(BuildConfig.GEMINI_API_KEY)
    }

    fun hasCustomGeminiKey(): Boolean =
        sanitizeApiKey(prefs.getString(KEY_GEMINI_API_KEY, "").orEmpty()).isNotBlank()

    fun isUsingBuildConfigGeminiKey(): Boolean =
        !hasCustomGeminiKey() &&
            !prefs.getBoolean(KEY_DISABLE_BUILDCONFIG_GEMINI, false) &&
            sanitizeApiKey(BuildConfig.GEMINI_API_KEY).isNotBlank()

    fun hasBuildConfigGeminiKeyAvailable(): Boolean = sanitizeApiKey(BuildConfig.GEMINI_API_KEY).isNotBlank()

    fun setCustomGeminiApiKey(key: String) {
        val clean = sanitizeApiKey(key)
        if (clean.isBlank()) {
            clearCustomGeminiApiKey()
        } else {
            prefs.edit()
                .putString(KEY_GEMINI_API_KEY, clean)
                .putBoolean(KEY_DISABLE_BUILDCONFIG_GEMINI, false)
                .commit()
        }
    }

    fun clearCustomGeminiApiKey() {
        // Disable BuildConfig fallback when user explicitly deletes Gemini key so no stale secret sneaks back in
        prefs.edit()
            .remove(KEY_GEMINI_API_KEY)
            .putBoolean(KEY_DISABLE_BUILDCONFIG_GEMINI, true)
            .commit()
    }

    fun restoreBuildConfigGeminiKey() {
        prefs.edit()
            .remove(KEY_GEMINI_API_KEY)
            .putBoolean(KEY_DISABLE_BUILDCONFIG_GEMINI, false)
            .commit()
    }

    // --- OpenAI API Key ---
    fun getOpenAiApiKey(): String = sanitizeApiKey(prefs.getString(KEY_OPENAI_API_KEY, "").orEmpty())

    fun hasOpenAiKey(): Boolean = getOpenAiApiKey().isNotBlank()

    fun setOpenAiApiKey(key: String) {
        val clean = sanitizeApiKey(key)
        if (clean.isBlank()) {
            clearOpenAiApiKey()
        } else {
            prefs.edit().putString(KEY_OPENAI_API_KEY, clean).commit()
        }
    }

    fun clearOpenAiApiKey() {
        prefs.edit().remove(KEY_OPENAI_API_KEY).commit()
    }

    fun getMaskedKey(provider: AiProvider): String = maskApiKey(getApiKey(provider))

    // --- Spotify ---
    fun getSpotifyClientId(): String {
        val overrideId = prefs.getString(KEY_SPOTIFY_CLIENT_ID, "").orEmpty().trim()
        return overrideId.ifBlank { BuildConfig.SPOTIFY_CLIENT_ID.trim() }
    }

    fun setSpotifyClientId(clientId: String) {
        prefs.edit().putString(KEY_SPOTIFY_CLIENT_ID, clientId.trim()).commit()
    }

    fun hasSpotifyClientId(): Boolean = getSpotifyClientId().isNotBlank()

    fun savePkceSession(state: String, codeVerifier: String) {
        prefs.edit()
            .putString(KEY_SPOTIFY_OAUTH_STATE, state)
            .putString(KEY_SPOTIFY_CODE_VERIFIER, codeVerifier)
            .commit()
    }

    fun getPkceState(): String = prefs.getString(KEY_SPOTIFY_OAUTH_STATE, "").orEmpty()
    fun getPkceVerifier(): String = prefs.getString(KEY_SPOTIFY_CODE_VERIFIER, "").orEmpty()

    fun clearPkceSession() {
        prefs.edit()
            .remove(KEY_SPOTIFY_OAUTH_STATE)
            .remove(KEY_SPOTIFY_CODE_VERIFIER)
            .commit()
    }

    fun saveSpotifyTokens(accessToken: String, refreshToken: String?, expiresInSeconds: Long) {
        val expiresAt = System.currentTimeMillis() + (expiresInSeconds * 1000L) - 60_000L
        prefs.edit().apply {
            putString(KEY_SPOTIFY_ACCESS_TOKEN, accessToken)
            putLong(KEY_SPOTIFY_EXPIRES_AT, expiresAt)
            if (!refreshToken.isNullOrBlank()) {
                putString(KEY_SPOTIFY_REFRESH_TOKEN, refreshToken)
            }
            commit()
        }
    }

    fun getSpotifyAccessToken(): String = prefs.getString(KEY_SPOTIFY_ACCESS_TOKEN, "").orEmpty()
    fun getSpotifyRefreshToken(): String = prefs.getString(KEY_SPOTIFY_REFRESH_TOKEN, "").orEmpty()
    fun getSpotifyTokenExpiresAt(): Long = prefs.getLong(KEY_SPOTIFY_EXPIRES_AT, 0L)
    fun saveSpotifyProfileName(name: String) {
        prefs.edit().putString(KEY_SPOTIFY_PROFILE_NAME, name).commit()
    }
    fun getSpotifyProfileName(): String = prefs.getString(KEY_SPOTIFY_PROFILE_NAME, "").orEmpty()
    fun isSpotifyConnected(): Boolean =
        getSpotifyAccessToken().isNotBlank() || getSpotifyRefreshToken().isNotBlank()

    fun clearSpotifySession() {
        prefs.edit()
            .remove(KEY_SPOTIFY_ACCESS_TOKEN)
            .remove(KEY_SPOTIFY_REFRESH_TOKEN)
            .remove(KEY_SPOTIFY_EXPIRES_AT)
            .remove(KEY_SPOTIFY_PROFILE_NAME)
            .remove(KEY_SPOTIFY_OAUTH_STATE)
            .remove(KEY_SPOTIFY_CODE_VERIFIER)
            .commit()
    }

    companion object {
        private const val PREFS_NAME = "jarvis_secure_credentials"
        private const val KEY_ACTIVE_PROVIDER = "active_ai_provider"
        private const val KEY_GEMINI_MODEL = "gemini_selected_model"
        private const val KEY_OPENAI_MODEL = "openai_selected_model"
        private const val KEY_GEMINI_API_KEY = "gemini_api_key_override"
        private const val KEY_DISABLE_BUILDCONFIG_GEMINI = "disable_buildconfig_gemini_fallback"
        private const val KEY_OPENAI_API_KEY = "openai_api_key"
        private const val KEY_SPOTIFY_CLIENT_ID = "spotify_client_id_override"
        private const val KEY_SPOTIFY_OAUTH_STATE = "spotify_oauth_state"
        private const val KEY_SPOTIFY_CODE_VERIFIER = "spotify_code_verifier"
        private const val KEY_SPOTIFY_ACCESS_TOKEN = "spotify_access_token"
        private const val KEY_SPOTIFY_REFRESH_TOKEN = "spotify_refresh_token"
        private const val KEY_SPOTIFY_EXPIRES_AT = "spotify_expires_at"
        private const val KEY_SPOTIFY_PROFILE_NAME = "spotify_profile_name"

        /**
         * Strips accidental whitespace, line breaks, Bearer prefix, and surrounding quotes from pasted API keys.
         */
        fun sanitizeApiKey(raw: String): String {
            var cleaned = raw.trim()
                .replace("\r", "")
                .replace("\n", "")
                .trim()
            if (cleaned.startsWith("Bearer ", ignoreCase = true)) {
                cleaned = cleaned.substring(7).trim()
            }
            while (cleaned.length >= 2 &&
                ((cleaned.startsWith("\"") && cleaned.endsWith("\"")) ||
                    (cleaned.startsWith("'") && cleaned.endsWith("'")))
            ) {
                cleaned = cleaned.substring(1, cleaned.length - 1).trim()
            }
            return cleaned
        }

        fun maskApiKey(key: String): String {
            val trimmed = sanitizeApiKey(key)
            if (trimmed.isBlank()) return ""
            if (trimmed.length <= 8) return "••••" + trimmed.takeLast(2)
            return trimmed.take(4) + "••••" + trimmed.takeLast(4)
        }
    }
}

private class InMemorySharedPreferences : SharedPreferences {
    private val map = mutableMapOf<String, Any?>()

    override fun getAll(): MutableMap<String, *> = map.toMutableMap()
    override fun getString(key: String?, defValue: String?): String? = map[key] as? String ?: defValue
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
        map[key] as? MutableSet<String> ?: defValues
    override fun getInt(key: String?, defValue: Int): Int = map[key] as? Int ?: defValue
    override fun getLong(key: String?, defValue: Long): Long = map[key] as? Long ?: defValue
    override fun getFloat(key: String?, defValue: Float): Float = map[key] as? Float ?: defValue
    override fun getBoolean(key: String?, defValue: Boolean): Boolean = map[key] as? Boolean ?: defValue
    override fun contains(key: String?): Boolean = map.containsKey(key)
    override fun edit(): SharedPreferences.Editor = EditorImpl()
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

    private inner class EditorImpl : SharedPreferences.Editor {
        private val pending = mutableMapOf<String, Any?>()
        private var clear = false

        override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
        override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) pending[key] = values }
        override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
        override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
        override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
        override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
        override fun remove(key: String?) = apply { if (key != null) pending[key] = null }
        override fun clear() = apply { clear = true }
        override fun commit(): Boolean {
            apply()
            return true
        }

        override fun apply() {
            if (clear) map.clear()
            pending.forEach { (k, v) -> if (v == null) map.remove(k) else map[k] = v }
            pending.clear()
            clear = false
        }
    }
}
