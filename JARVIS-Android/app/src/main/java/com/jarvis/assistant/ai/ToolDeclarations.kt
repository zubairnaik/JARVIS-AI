package com.jarvis.assistant.ai

import org.json.JSONArray
import org.json.JSONObject

/**
 * Strongly typed OpenAPI function declarations shared by Gemini 3 and OpenAI tool calling.
 * Every parameter declares an explicit primitive/array schema (never unconstrained object).
 */
object ToolDeclarations {

    fun buildFunctionDeclarations(): JSONArray = JSONArray().apply {
        // --- Phone Automation ---
        put(func(
            name = "open_app",
            description = "Launch an installed Android app by name or package (e.g. YouTube, Spotify, WhatsApp, Chrome, Maps, Camera, Settings).",
            properties = mapOf("app_name" to stringProp("Display name or package name of the app to open.")),
            required = listOf("app_name")
        ))
        put(func(
            name = "close_app",
            description = "Request closing an app. Android restricts third-party apps from silently force-stopping other apps, so this asks user confirmation then returns home and opens App Info.",
            properties = mapOf("app_name" to stringProp("Name of the app the user wants to close.")),
            required = listOf("app_name")
        ))
        put(func(
            name = "perform_system_action",
            description = "Execute a global Android navigation action via Accessibility Service: home, back, recents, notifications, quick_settings, lock_screen, screenshot.",
            properties = mapOf(
                "action" to enumProp(
                    "System action to perform.",
                    listOf("home", "back", "recents", "notifications", "quick_settings", "lock_screen", "screenshot")
                )
            ),
            required = listOf("action")
        ))
        put(func(
            name = "adjust_volume",
            description = "Change device volume for music, ring, alarm, notification, or call stream.",
            properties = mapOf(
                "stream" to enumProp("Audio stream.", listOf("music", "ring", "alarm", "notification", "call")),
                "action" to enumProp("Relative adjustment or set.", listOf("up", "down", "mute", "unmute", "set")),
                "level_percent" to intProp("Target volume percentage 0 to 100 when action is 'set'.")
            ),
            required = listOf("stream", "action")
        ))
        put(func(
            name = "set_flashlight",
            description = "Turn the device camera flashlight (torch) on or off.",
            properties = mapOf("enabled" to boolProp("True to turn flashlight ON, false to turn OFF.")),
            required = listOf("enabled")
        ))
        put(func(
            name = "set_brightness",
            description = "Increase, decrease, or set device screen brightness (5-100%). Requires Modify System Settings permission.",
            properties = mapOf(
                "action" to enumProp("Relative change or absolute set.", listOf("up", "down", "set")),
                "percent" to intProp("Brightness percentage between 5 and 100 when action is 'set' (or step size for up/down, default 20).")
            ),
            required = listOf("action")
        ))
        put(func(
            name = "toggle_bluetooth",
            description = "Check real Bluetooth adapter state and open Android Bluetooth settings so the user can toggle Bluetooth (Android 13+ blocks silent third-party toggling).",
            properties = mapOf("enabled" to boolProp("True if user wants Bluetooth ON, false for OFF.")),
            required = listOf("enabled")
        ))
        put(func(
            name = "open_settings_panel",
            description = "Open an Android Settings screen or quick panel (wifi, internet, bluetooth, volume, display, battery, airplane, dnd, accessibility, apps, location, settings).",
            properties = mapOf(
                "panel" to stringProp("Settings panel name such as wifi, bluetooth, volume, display, battery, airplane, dnd, accessibility.")
            ),
            required = listOf("panel")
        ))
        put(func(
            name = "call_contact",
            description = "Look up a contact or phone number and safely open Android Dialer (or ask confirmation before placing a direct call).",
            properties = mapOf(
                "recipient_name" to stringProp("Contact display name to call, e.g. Ali."),
                "phone_number" to stringProp("Direct phone number if user provided digits.")
            ),
            required = emptyList()
        ))
        put(func(
            name = "media_control",
            description = "Send Android media transport button (play, pause, play_pause, next, previous) to whichever media app is currently active.",
            properties = mapOf(
                "command" to enumProp("Media key command.", listOf("play_pause", "play", "pause", "next", "previous"))
            ),
            required = listOf("command")
        ))
        put(func(
            name = "set_alarm",
            description = "Open Android Clock to set an alarm for a specific hour (0-23) and minute (0-59).",
            properties = mapOf(
                "hour" to intProp("Hour in 24-hour format (0-23)."),
                "minute" to intProp("Minute (0-59)."),
                "label" to stringProp("Optional alarm label.")
            ),
            required = listOf("hour", "minute")
        ))
        put(func(
            name = "set_timer",
            description = "Open Android Clock to start a countdown timer in seconds.",
            properties = mapOf(
                "seconds" to intProp("Duration in seconds."),
                "label" to stringProp("Optional timer label.")
            ),
            required = listOf("seconds")
        ))
        put(func(
            name = "open_url",
            description = "Open a web URL or Spotify deep link on the device.",
            properties = mapOf("url" to stringProp("Valid https:// or spotify: URI.")),
            required = listOf("url")
        ))

        // --- Spotify Integration ---
        put(func(
            name = "spotify_play_in_app",
            description = "Open the Spotify app directly and search/play a song, artist, genre, or playlist (e.g. 'Kashmiri songs'). Works even if Spotify Web API is not connected.",
            properties = mapOf("query" to stringProp("Song, artist, genre, or playlist query to play in Spotify.")),
            required = listOf("query")
        ))
        put(func(
            name = "spotify_search",
            description = "Search songs and artists on Spotify via the connected Spotify Web API account.",
            properties = mapOf(
                "query" to stringProp("Song title, artist, or keyword to search."),
                "limit" to intProp("Max number of tracks to return (1-10).")
            ),
            required = listOf("query")
        ))
        put(func(
            name = "spotify_list_playlists",
            description = "List playlists in the user's connected Spotify library.",
            properties = emptyMap(),
            required = emptyList()
        ))
        put(func(
            name = "spotify_create_playlist",
            description = "Create a new playlist in the user's connected Spotify account.",
            properties = mapOf(
                "name" to stringProp("Playlist name."),
                "description" to stringProp("Optional playlist description."),
                "is_public" to boolProp("Whether the playlist should be public (default false).")
            ),
            required = listOf("name")
        ))
        put(func(
            name = "spotify_add_to_playlist",
            description = "Add one or more Spotify track URIs to a playlist.",
            properties = mapOf(
                "playlist_id" to stringProp("Spotify playlist ID."),
                "track_uris" to stringArrayProp("List of spotify:track:... URIs to add.")
            ),
            required = listOf("playlist_id", "track_uris")
        ))
        put(func(
            name = "spotify_playback_control",
            description = "Control Spotify playback (play, pause, next, previous, volume) where account permissions and active device allow.",
            properties = mapOf(
                "command" to enumProp("Playback command.", listOf("play", "pause", "next", "previous", "volume")),
                "track_uri" to stringProp("Optional spotify:track:..., playlist, or album URI to play."),
                "volume_percent" to intProp("Optional volume 0-100 when command is volume.")
            ),
            required = listOf("command")
        ))
        put(func(
            name = "spotify_get_playback",
            description = "Check currently playing track and active device on Spotify.",
            properties = emptyMap(),
            required = emptyList()
        ))

        // --- WhatsApp Integration ---
        put(func(
            name = "whatsapp_lookup_contact",
            description = "Search the user's phone contacts by name to find phone numbers for WhatsApp.",
            properties = mapOf("name" to stringProp("Contact display name to search.")),
            required = listOf("name")
        ))
        put(func(
            name = "whatsapp_prepare_message",
            description = "Prepare a WhatsApp message draft and ask the user for explicit confirmation before opening or sending it.",
            properties = mapOf(
                "recipient_name" to stringProp("Recipient name (if known)."),
                "phone_number" to stringProp("Phone number with country code if known (optional)."),
                "message" to stringProp("Drafted message text to send.")
            ),
            required = listOf("message")
        ))

        // --- Reminders & Daily Tasks ---
        put(func(
            name = "create_reminder",
            description = "Schedule a local reminder notification. Provide either delay_minutes or iso_datetime (e.g. 2026-12-28T18:30:00+05:30).",
            properties = mapOf(
                "title" to stringProp("Reminder title."),
                "note" to stringProp("Optional reminder note."),
                "delay_minutes" to intProp("Minutes from now when the reminder should fire."),
                "iso_datetime" to stringProp("ISO-8601 datetime string with offset or local time (yyyy-MM-dd'T'HH:mm).")
            ),
            required = listOf("title")
        ))
        put(func(
            name = "list_reminders",
            description = "List active and completed reminders stored in JARVIS.",
            properties = emptyMap(),
            required = emptyList()
        ))
        put(func(
            name = "delete_reminder",
            description = "Request deleting a reminder by ID (requires user confirmation).",
            properties = mapOf("reminder_id" to stringProp("ID of the reminder to delete.")),
            required = listOf("reminder_id")
        ))
        put(func(
            name = "create_task",
            description = "Add a new task to the user's daily task list.",
            properties = mapOf(
                "title" to stringProp("Task title."),
                "notes" to stringProp("Optional details."),
                "priority" to enumProp("Task priority.", listOf("LOW", "NORMAL", "HIGH"))
            ),
            required = listOf("title")
        ))
        put(func(
            name = "list_tasks",
            description = "List daily tasks and their completion status.",
            properties = emptyMap(),
            required = emptyList()
        ))
        put(func(
            name = "complete_task",
            description = "Toggle completion status of a daily task by its ID.",
            properties = mapOf("task_id" to stringProp("Task ID to toggle.")),
            required = listOf("task_id")
        ))
        put(func(
            name = "delete_task",
            description = "Request deleting a daily task by ID (requires user confirmation).",
            properties = mapOf("task_id" to stringProp("Task ID to delete.")),
            required = listOf("task_id")
        ))

        // --- Weather & Consent-Based Memory ---
        put(func(
            name = "get_weather",
            description = "Fetch live weather conditions and today's high/low from Open-Meteo. Leave city blank to use default city or device coarse location.",
            properties = mapOf("city" to stringProp("City name such as Mumbai, Delhi, Bengaluru, Srinagar.")),
            required = emptyList()
        ))
        put(func(
            name = "propose_save_memory",
            description = "Propose remembering a user preference or personal fact. Always requires explicit user consent before saving.",
            properties = mapOf(
                "key" to stringProp("Short preference label, e.g. 'Favorite Music Genre' or 'Home City'."),
                "value" to stringProp("Value to remember."),
                "category" to stringProp("Category such as Preference, Routine, Music, Location, Personal.")
            ),
            required = listOf("key", "value")
        ))
        put(func(
            name = "list_memories",
            description = "List user preferences and facts previously saved with user consent.",
            properties = emptyMap(),
            required = emptyList()
        ))
    }

    /**
     * Converts the single-source Gemini tool declarations into OpenAI Chat Completions JSON Schema tools.
     */
    fun buildOpenAiTools(): JSONArray {
        val gemini = buildFunctionDeclarations()
        return JSONArray().apply {
            for (i in 0 until gemini.length()) {
                val fn = gemini.getJSONObject(i)
                val openAiParams = convertSchemaToJsonSchema(fn.optJSONObject("parameters"))
                put(JSONObject().apply {
                    put("type", "function")
                    put("function", JSONObject().apply {
                        put("name", fn.getString("name"))
                        put("description", fn.optString("description", ""))
                        put("parameters", openAiParams)
                    })
                })
            }
        }
    }

    private fun convertSchemaToJsonSchema(geminiSchema: JSONObject?): JSONObject {
        if (geminiSchema == null) {
            return JSONObject()
                .put("type", "object")
                .put("properties", JSONObject())
        }
        val out = JSONObject()
        val type = geminiSchema.optString("type", "OBJECT").lowercase()
        out.put("type", type)
        if (geminiSchema.has("description")) {
            out.put("description", geminiSchema.getString("description"))
        }
        if (geminiSchema.has("enum")) {
            out.put("enum", geminiSchema.getJSONArray("enum"))
        }
        if (geminiSchema.has("properties")) {
            val srcProps = geminiSchema.getJSONObject("properties")
            val dstProps = JSONObject()
            val keys = srcProps.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                dstProps.put(k, convertSchemaToJsonSchema(srcProps.getJSONObject(k)))
            }
            out.put("properties", dstProps)
        }
        if (geminiSchema.has("items")) {
            out.put("items", convertSchemaToJsonSchema(geminiSchema.getJSONObject("items")))
        }
        if (geminiSchema.has("required")) {
            out.put("required", geminiSchema.getJSONArray("required"))
        }
        return out
    }

    private fun func(
        name: String,
        description: String,
        properties: Map<String, JSONObject>,
        required: List<String>
    ): JSONObject = JSONObject().apply {
        put("name", name)
        put("description", description)
        if (properties.isNotEmpty()) {
            put("parameters", JSONObject().apply {
                put("type", "OBJECT")
                put("properties", JSONObject().apply {
                    properties.forEach { (k, v) -> put(k, v) }
                })
                if (required.isNotEmpty()) {
                    put("required", JSONArray().apply { required.forEach { put(it) } })
                }
            })
        }
    }

    private fun stringProp(desc: String) = JSONObject().put("type", "STRING").put("description", desc)
    private fun intProp(desc: String) = JSONObject().put("type", "INTEGER").put("description", desc)
    private fun boolProp(desc: String) = JSONObject().put("type", "BOOLEAN").put("description", desc)
    private fun enumProp(desc: String, values: List<String>) = JSONObject()
        .put("type", "STRING")
        .put("description", desc)
        .put("enum", JSONArray().apply { values.forEach { put(it) } })

    private fun stringArrayProp(desc: String) = JSONObject()
        .put("type", "ARRAY")
        .put("description", desc)
        .put("items", JSONObject().put("type", "STRING"))
}
