package com.jarvis.assistant.integrations.spotify

import com.jarvis.assistant.data.model.ActionStatus
import com.jarvis.assistant.data.model.SpotifyPlaybackState
import com.jarvis.assistant.data.model.SpotifyPlaylist
import com.jarvis.assistant.data.model.SpotifyTrack
import com.jarvis.assistant.data.model.ToolActionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class SpotifyRepository(
    private val authManager: SpotifyAuthManager
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json".toMediaType()

    suspend fun searchTracks(query: String, limit: Int = 5): Result<List<SpotifyTrack>> = withContext(Dispatchers.IO) {
        val token = authManager.getValidAccessToken().getOrElse { return@withContext Result.failure(it) }
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val url = "$API_BASE/search?q=$encoded&type=track&limit=${limit.coerceIn(1, 10)}"

        executeJsonGet(url, token).map { root ->
            val items = root.optJSONObject("tracks")?.optJSONArray("items") ?: JSONArray()
            buildList {
                for (i in 0 until items.length()) {
                    val t = items.getJSONObject(i)
                    val artists = t.optJSONArray("artists")
                    val artistName = buildList {
                        if (artists != null) {
                            for (j in 0 until artists.length()) {
                                add(artists.getJSONObject(j).optString("name"))
                            }
                        }
                    }.joinToString(", ")
                    add(
                        SpotifyTrack(
                            id = t.getString("id"),
                            uri = t.getString("uri"),
                            name = t.getString("name"),
                            artist = artistName.ifBlank { "Unknown Artist" },
                            album = t.optJSONObject("album")?.optString("name").orEmpty(),
                            durationMs = t.optLong("duration_ms", 0L)
                        )
                    )
                }
            }
        }
    }

    suspend fun listPlaylists(): Result<List<SpotifyPlaylist>> = withContext(Dispatchers.IO) {
        val token = authManager.getValidAccessToken().getOrElse { return@withContext Result.failure(it) }
        executeJsonGet("$API_BASE/me/playlists?limit=25", token).map { root ->
            val items = root.optJSONArray("items") ?: JSONArray()
            buildList {
                for (i in 0 until items.length()) {
                    val p = items.optJSONObject(i) ?: continue
                    add(
                        SpotifyPlaylist(
                            id = p.getString("id"),
                            name = p.optString("name", "Untitled"),
                            trackCount = p.optJSONObject("tracks")?.optInt("total", 0) ?: 0,
                            uri = p.optString("uri", "")
                        )
                    )
                }
            }
        }
    }

    suspend fun createPlaylist(
        name: String,
        description: String = "Created by JARVIS 2.0",
        isPublic: Boolean = false
    ): Result<SpotifyPlaylist> = withContext(Dispatchers.IO) {
        val token = authManager.getValidAccessToken().getOrElse { return@withContext Result.failure(it) }
        val userId = executeJsonGet("$API_BASE/me", token)
            .getOrElse { return@withContext Result.failure(it) }
            .getString("id")

        val body = JSONObject().apply {
            put("name", name.trim())
            put("description", description.trim())
            put("public", isPublic)
        }
        val req = Request.Builder()
            .url("$API_BASE/users/$userId/playlists")
            .addHeader("Authorization", "Bearer $token")
            .post(body.toString().toRequestBody(jsonMedia))
            .build()

        runCatching {
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    throw IllegalStateException(formatSpotifyError(res.code, raw, "create playlist"))
                }
                val p = JSONObject(raw)
                SpotifyPlaylist(
                    id = p.getString("id"),
                    name = p.optString("name", name),
                    trackCount = p.optJSONObject("tracks")?.optInt("total", 0) ?: 0,
                    uri = p.optString("uri", "")
                )
            }
        }
    }

    suspend fun addTracksToPlaylist(
        playlistId: String,
        trackUris: List<String>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val token = authManager.getValidAccessToken().getOrElse { return@withContext Result.failure(it) }
        val body = JSONObject().apply {
            put("uris", JSONArray().apply { trackUris.forEach { put(it) } })
        }
        val req = Request.Builder()
            .url("$API_BASE/playlists/$playlistId/tracks")
            .addHeader("Authorization", "Bearer $token")
            .post(body.toString().toRequestBody(jsonMedia))
            .build()

        runCatching {
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    val raw = res.body?.string().orEmpty()
                    throw IllegalStateException(formatSpotifyError(res.code, raw, "add tracks to playlist"))
                }
            }
        }
    }

    suspend fun getPlaybackState(): Result<SpotifyPlaybackState?> = withContext(Dispatchers.IO) {
        val token = authManager.getValidAccessToken().getOrElse { return@withContext Result.failure(it) }
        val req = Request.Builder()
            .url("$API_BASE/me/player")
            .addHeader("Authorization", "Bearer $token")
            .get()
            .build()

        runCatching {
            client.newCall(req).execute().use { res ->
                if (res.code == 204) return@use null
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    throw IllegalStateException(formatSpotifyError(res.code, raw, "get playback state"))
                }
                val json = JSONObject(raw)
                val item = json.optJSONObject("item")
                val artists = item?.optJSONArray("artists")
                val artistName = buildList {
                    if (artists != null) {
                        for (i in 0 until artists.length()) {
                            add(artists.getJSONObject(i).optString("name"))
                        }
                    }
                }.joinToString(", ")
                val device = json.optJSONObject("device")
                SpotifyPlaybackState(
                    isPlaying = json.optBoolean("is_playing", false),
                    trackName = item?.optString("name").orEmpty().ifBlank { "No track loaded" },
                    artistName = artistName,
                    deviceName = device?.optString("name").orEmpty().ifBlank { "Unknown device" },
                    volumePercent = if (device != null && !device.isNull("volume_percent")) {
                        device.optInt("volume_percent")
                    } else null,
                    trackUri = item?.optString("uri")
                )
            }
        }
    }

    suspend fun controlPlayback(
        command: String,
        trackUri: String? = null,
        volumePercent: Int? = null
    ): ToolActionResult = withContext(Dispatchers.IO) {
        val token = authManager.getValidAccessToken().getOrElse {
            return@withContext ToolActionResult(
                status = ActionStatus.PERMISSION_REQUIRED,
                label = "Spotify Not Connected",
                message = it.message ?: "Connect Spotify in Hub first."
            )
        }

        val (method, url, bodyString) = when (command.trim().lowercase()) {
            "play" -> {
                val body = if (!trackUri.isNullOrBlank()) {
                    if (trackUri.contains(":playlist:") || trackUri.contains(":album:")) {
                        JSONObject().put("context_uri", trackUri).toString()
                    } else {
                        JSONObject().put("uris", JSONArray().put(trackUri)).toString()
                    }
                } else ""
                Triple("PUT", "$API_BASE/me/player/play", body)
            }
            "pause" -> Triple("PUT", "$API_BASE/me/player/pause", "")
            "next", "skip" -> Triple("POST", "$API_BASE/me/player/next", "")
            "previous", "prev" -> Triple("POST", "$API_BASE/me/player/previous", "")
            "volume" -> {
                val pct = (volumePercent ?: 50).coerceIn(0, 100)
                Triple("PUT", "$API_BASE/me/player/volume?volume_percent=$pct", "")
            }
            else -> return@withContext ToolActionResult(
                status = ActionStatus.FAILED,
                label = "Spotify Control",
                message = "Unsupported playback command: $command"
            )
        }

        val requestBuilder = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $token")

        val requestBody = bodyString.toRequestBody(if (bodyString.isNotBlank()) jsonMedia else null)
        when (method) {
            "PUT" -> requestBuilder.put(requestBody)
            "POST" -> requestBuilder.post(requestBody)
        }

        try {
            client.newCall(requestBuilder.build()).execute().use { res ->
                if (res.isSuccessful || res.code == 204) {
                    ToolActionResult(
                        status = ActionStatus.SUCCEEDED,
                        label = "Spotify: ${command.replaceFirstChar { it.uppercase() }}",
                        message = "Spotify playback command \"$command\" succeeded."
                    )
                } else {
                    val raw = res.body?.string().orEmpty()
                    ToolActionResult(
                        status = if (res.code == 403 || res.code == 404) ActionStatus.UNSUPPORTED else ActionStatus.FAILED,
                        label = "Spotify: $command",
                        message = formatSpotifyError(res.code, raw, command)
                    )
                }
            }
        } catch (e: Exception) {
            ToolActionResult(
                status = ActionStatus.FAILED,
                label = "Spotify Error",
                message = "Spotify network error: ${e.message}"
            )
        }
    }

    private fun executeJsonGet(url: String, token: String): Result<JSONObject> {
        val req = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $token")
            .get()
            .build()

        return runCatching {
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    throw IllegalStateException(formatSpotifyError(res.code, raw, "request"))
                }
                JSONObject(raw)
            }
        }
    }

    private fun formatSpotifyError(code: Int, rawBody: String, action: String): String {
        val apiMessage = runCatching {
            JSONObject(rawBody).optJSONObject("error")?.optString("message").orEmpty()
        }.getOrDefault("")

        return when (code) {
            401 -> "Spotify session expired. Please reconnect your Spotify account."
            403 -> "Spotify denied \"$action\" (HTTP 403). Playback control typically requires Spotify Premium and matching OAuth scopes. ${apiMessage}"
            404 -> "No active Spotify playback device found (HTTP 404). Open Spotify and play something briefly, then retry."
            else -> "Spotify API error ($code) during $action: ${apiMessage.ifBlank { rawBody.take(160) }}"
        }.trim()
    }

    companion object {
        private const val API_BASE = "https://api.spotify.com/v1"
    }
}
