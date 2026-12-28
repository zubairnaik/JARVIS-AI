package com.jarvis.assistant.ai

import com.jarvis.assistant.automation.PhoneController
import com.jarvis.assistant.data.local.JarvisLocalStore
import com.jarvis.assistant.data.model.ActionStatus
import com.jarvis.assistant.data.model.ConfirmationType
import com.jarvis.assistant.data.model.PendingConfirmation
import com.jarvis.assistant.data.model.TaskPriority
import com.jarvis.assistant.data.model.ToolActionResult
import com.jarvis.assistant.integrations.spotify.SpotifyRepository
import com.jarvis.assistant.integrations.whatsapp.WhatsAppController
import com.jarvis.assistant.reminders.ReminderScheduler
import com.jarvis.assistant.weather.WeatherRepository
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

class ToolExecutor(
    private val phoneController: PhoneController,
    private val spotifyRepository: SpotifyRepository,
    private val whatsAppController: WhatsAppController,
    private val localStore: JarvisLocalStore,
    private val reminderScheduler: ReminderScheduler,
    private val weatherRepository: WeatherRepository
) {

    suspend fun execute(
        toolName: String,
        args: JSONObject,
        defaultCity: String
    ): ToolActionResult {
        return try {
            when (toolName) {
                "open_app" -> phoneController.openApp(args.optString("app_name"))

                "close_app" -> {
                    val appName = args.optString("app_name").trim()
                    val confirmation = PendingConfirmation(
                        id = UUID.randomUUID().toString(),
                        type = ConfirmationType.CLOSE_APP,
                        title = "Close $appName?",
                        description = "Android does not allow silent force-stopping of other apps. Confirm to return Home and open App Info for $appName.",
                        confirmLabel = "Open App Info",
                        packageName = appName
                    )
                    ToolActionResult(
                        status = ActionStatus.AWAITING_CONFIRMATION,
                        label = "Confirm Close: $appName",
                        message = "Waiting for user confirmation before leaving the current app and opening App Info for $appName.",
                        pendingConfirmation = confirmation
                    )
                }

                "perform_system_action" -> phoneController.performGlobalAction(args.optString("action"))

                "adjust_volume" -> phoneController.adjustVolume(
                    stream = args.optString("stream", "music"),
                    action = args.optString("action", "up"),
                    levelPercent = if (args.has("level_percent") && !args.isNull("level_percent")) {
                        args.optInt("level_percent")
                    } else null
                )

                "set_flashlight" -> phoneController.setFlashlight(args.optBoolean("enabled", true))

                "set_brightness" -> phoneController.adjustBrightness(
                    action = args.optString("action", "set"),
                    percent = if (args.has("percent") && !args.isNull("percent")) args.optInt("percent") else null
                )

                "toggle_bluetooth" -> phoneController.toggleBluetoothPanel(args.optBoolean("enabled", true))

                "call_contact" -> {
                    val recipient = args.optString("recipient_name").trim()
                    var phone = args.optString("phone_number").trim()
                    if (phone.isBlank() && recipient.isNotBlank()) {
                        if (!whatsAppController.hasContactsPermission()) {
                            return ToolActionResult(
                                status = ActionStatus.PERMISSION_REQUIRED,
                                label = "Contacts Permission",
                                message = "READ_CONTACTS permission is needed to find \"$recipient\". Grant Contacts permission in Settings or provide the phone number."
                            )
                        }
                        val matches = whatsAppController.findContacts(recipient)
                        if (matches.isEmpty()) {
                            return ToolActionResult(
                                status = ActionStatus.FAILED,
                                label = "Contact Not Found",
                                message = "No contact found matching \"$recipient\"."
                            )
                        }
                        if (matches.size > 1) {
                            val listJson = JSONArray().apply {
                                matches.forEach { put(JSONObject().put("name", it.displayName).put("phone", it.phoneNumber)) }
                            }
                            return ToolActionResult(
                                status = ActionStatus.AWAITING_CONFIRMATION,
                                label = "Multiple Contacts",
                                message = "Found multiple matches for \"$recipient\". Ask the user which one to call.",
                                data = JSONObject().put("matches", listJson)
                            )
                        }
                        phone = matches.first().phoneNumber
                    }
                    if (phone.isBlank()) {
                        return ToolActionResult(ActionStatus.FAILED, "Phone Call", "Specify a contact name or phone number.")
                    }
                    val confirmation = PendingConfirmation(
                        id = UUID.randomUUID().toString(),
                        type = ConfirmationType.PHONE_CALL,
                        title = "Call ${recipient.ifBlank { phone }}?",
                        description = "Confirm calling ${recipient.ifBlank { phone }} ($phone). JARVIS opens the Dialer safely (or places the call if Direct Call & CALL_PHONE permission are enabled).",
                        confirmLabel = "Call",
                        recipient = recipient.ifBlank { null },
                        phoneNumber = phone
                    )
                    ToolActionResult(
                        status = ActionStatus.AWAITING_CONFIRMATION,
                        label = "Confirm Call",
                        message = "Waiting for user confirmation before calling ${recipient.ifBlank { phone }}.",
                        pendingConfirmation = confirmation
                    )
                }

                "media_control" -> phoneController.sendMediaKeyCommand(args.optString("command", "play_pause"))

                "spotify_play_in_app" -> phoneController.playInSpotifyApp(args.optString("query"))

                "open_settings_panel" -> phoneController.openSettingsScreen(args.optString("panel", "settings"))

                "set_alarm" -> phoneController.setSystemAlarm(
                    hour = args.optInt("hour", 7),
                    minute = args.optInt("minute", 0),
                    label = args.optString("label", "JARVIS Alarm")
                )

                "set_timer" -> phoneController.setSystemTimer(
                    seconds = args.optInt("seconds", 60),
                    label = args.optString("label", "JARVIS Timer")
                )

                "open_url" -> phoneController.openUrl(args.optString("url"))

                // --- Spotify ---
                "spotify_search" -> {
                    val query = args.optString("query").trim()
                    val limit = args.optInt("limit", 5)
                    spotifyRepository.searchTracks(query, limit).fold(
                        onSuccess = { tracks ->
                            val arr = JSONArray().apply {
                                tracks.forEach { t ->
                                    put(JSONObject().apply {
                                        put("id", t.id)
                                        put("uri", t.uri)
                                        put("name", t.name)
                                        put("artist", t.artist)
                                        put("album", t.album)
                                    })
                                }
                            }
                            ToolActionResult(
                                status = ActionStatus.SUCCEEDED,
                                label = "Spotify Search (${tracks.size})",
                                message = if (tracks.isEmpty()) {
                                    "No Spotify tracks found for \"$query\"."
                                } else {
                                    "Found ${tracks.size} track(s) for \"$query\"."
                                },
                                data = JSONObject().put("tracks", arr)
                            )
                        },
                        onFailure = { e ->
                            ToolActionResult(
                                status = if (e.message?.contains("not connected", true) == true) {
                                    ActionStatus.PERMISSION_REQUIRED
                                } else ActionStatus.FAILED,
                                label = "Spotify Search Failed",
                                message = e.message ?: "Spotify search failed."
                            )
                        }
                    )
                }

                "spotify_list_playlists" -> spotifyRepository.listPlaylists().fold(
                    onSuccess = { lists ->
                        val arr = JSONArray().apply {
                            lists.forEach { p ->
                                put(JSONObject().apply {
                                    put("id", p.id)
                                    put("name", p.name)
                                    put("trackCount", p.trackCount)
                                    put("uri", p.uri)
                                })
                            }
                        }
                        ToolActionResult(
                            status = ActionStatus.SUCCEEDED,
                            label = "Spotify Playlists (${lists.size})",
                            message = "Loaded ${lists.size} Spotify playlist(s).",
                            data = JSONObject().put("playlists", arr)
                        )
                    },
                    onFailure = { e ->
                        ToolActionResult(
                            status = ActionStatus.FAILED,
                            label = "Spotify Playlists",
                            message = e.message ?: "Failed to load playlists."
                        )
                    }
                )

                "spotify_create_playlist" -> {
                    val name = args.optString("name").trim()
                    val desc = args.optString("description", "Created by JARVIS 2.0")
                    val pub = args.optBoolean("is_public", false)
                    spotifyRepository.createPlaylist(name, desc, pub).fold(
                        onSuccess = { p ->
                            ToolActionResult(
                                status = ActionStatus.SUCCEEDED,
                                label = "Playlist Created",
                                message = "Created Spotify playlist \"${p.name}\" (id: ${p.id}).",
                                data = JSONObject().put("playlist_id", p.id).put("name", p.name).put("uri", p.uri)
                            )
                        },
                        onFailure = { e ->
                            ToolActionResult(
                                status = ActionStatus.FAILED,
                                label = "Create Playlist Failed",
                                message = e.message ?: "Could not create Spotify playlist."
                            )
                        }
                    )
                }

                "spotify_add_to_playlist" -> {
                    val playlistId = args.optString("playlist_id").trim()
                    val urisArr = args.optJSONArray("track_uris") ?: JSONArray()
                    val uris = buildList {
                        for (i in 0 until urisArr.length()) {
                            val u = urisArr.optString(i)
                            if (u.isNotBlank()) add(u)
                        }
                    }
                    if (playlistId.isBlank() || uris.isEmpty()) {
                        return ToolActionResult(
                            status = ActionStatus.FAILED,
                            label = "Add to Playlist",
                            message = "Both playlist_id and at least one track URI are required."
                        )
                    }
                    spotifyRepository.addTracksToPlaylist(playlistId, uris).fold(
                        onSuccess = {
                            ToolActionResult(
                                status = ActionStatus.SUCCEEDED,
                                label = "Added ${uris.size} Track(s)",
                                message = "Added ${uris.size} track(s) to Spotify playlist $playlistId."
                            )
                        },
                        onFailure = { e ->
                            ToolActionResult(
                                status = ActionStatus.FAILED,
                                label = "Add Tracks Failed",
                                message = e.message ?: "Could not add tracks to playlist."
                            )
                        }
                    )
                }

                "spotify_playback_control" -> spotifyRepository.controlPlayback(
                    command = args.optString("command"),
                    trackUri = args.optString("track_uri").takeIf { it.isNotBlank() },
                    volumePercent = if (args.has("volume_percent") && !args.isNull("volume_percent")) {
                        args.optInt("volume_percent")
                    } else null
                )

                "spotify_get_playback" -> spotifyRepository.getPlaybackState().fold(
                    onSuccess = { state ->
                        if (state == null) {
                            ToolActionResult(
                                status = ActionStatus.SUCCEEDED,
                                label = "Spotify Idle",
                                message = "Nothing is currently playing on Spotify."
                            )
                        } else {
                            ToolActionResult(
                                status = ActionStatus.SUCCEEDED,
                                label = "Spotify Playback",
                                message = "${if (state.isPlaying) "Playing" else "Paused"}: ${state.trackName} by ${state.artistName} on ${state.deviceName}.",
                                data = JSONObject()
                                    .put("is_playing", state.isPlaying)
                                    .put("track", state.trackName)
                                    .put("artist", state.artistName)
                                    .put("device", state.deviceName)
                            )
                        }
                    },
                    onFailure = { e ->
                        ToolActionResult(
                            status = ActionStatus.FAILED,
                            label = "Spotify Playback",
                            message = e.message ?: "Could not check Spotify playback."
                        )
                    }
                )

                // --- WhatsApp ---
                "whatsapp_lookup_contact" -> {
                    val name = args.optString("name").trim()
                    if (!whatsAppController.hasContactsPermission()) {
                        return ToolActionResult(
                            status = ActionStatus.PERMISSION_REQUIRED,
                            label = "Contacts Permission",
                            message = "READ_CONTACTS permission is not granted yet. Ask the user to grant Contacts access in Settings or provide the phone number directly."
                        )
                    }
                    val matches = whatsAppController.findContacts(name)
                    val arr = JSONArray().apply {
                        matches.forEach { m ->
                            put(JSONObject().put("name", m.displayName).put("phone", m.phoneNumber))
                        }
                    }
                    ToolActionResult(
                        status = ActionStatus.SUCCEEDED,
                        label = "Contacts Found (${matches.size})",
                        message = if (matches.isEmpty()) "No contacts matched \"$name\"." else "Found ${matches.size} contact match(es).",
                        data = JSONObject().put("matches", arr)
                    )
                }

                "whatsapp_prepare_message" -> {
                    val recipient = args.optString("recipient_name").trim()
                    var phone = args.optString("phone_number").trim()
                    val message = args.optString("message").trim()

                    if (phone.isBlank() && recipient.isNotBlank() && whatsAppController.hasContactsPermission()) {
                        val matches = whatsAppController.findContacts(recipient)
                        if (matches.size == 1) {
                            phone = matches.first().phoneNumber
                        }
                    }

                    val confirmation = PendingConfirmation(
                        id = UUID.randomUUID().toString(),
                        type = ConfirmationType.WHATSAPP_SEND,
                        title = "Confirm WhatsApp Message",
                        description = if (phone.isNotBlank()) {
                            "Review and confirm opening WhatsApp chat with ${recipient.ifBlank { phone }} ($phone)."
                        } else {
                            "Review and confirm opening WhatsApp with this drafted message so you can pick the chat."
                        },
                        confirmLabel = "Open in WhatsApp",
                        recipient = recipient.ifBlank { null },
                        phoneNumber = phone.ifBlank { null },
                        messageDraft = message
                    )
                    ToolActionResult(
                        status = ActionStatus.AWAITING_CONFIRMATION,
                        label = "WhatsApp Draft Ready",
                        message = "Draft prepared for user confirmation. Do NOT claim the message has been sent yet.",
                        data = JSONObject()
                            .put("recipient", recipient)
                            .put("phone_found", phone.isNotBlank()),
                        pendingConfirmation = confirmation
                    )
                }

                // --- Reminders & Tasks ---
                "create_reminder" -> {
                    val title = args.optString("title").trim()
                    val note = args.optString("note").trim()
                    val delayMin = if (args.has("delay_minutes") && !args.isNull("delay_minutes")) {
                        args.optInt("delay_minutes")
                    } else null
                    val iso = args.optString("iso_datetime").trim()
                    val triggerAt = resolveReminderTimeMillis(delayMin, iso)
                        ?: return ToolActionResult(
                            status = ActionStatus.FAILED,
                            label = "Reminder Time Invalid",
                            message = "Provide a valid future delay_minutes or iso_datetime for the reminder."
                        )

                    val saved = localStore.addReminder(title = title, note = note, triggerAtMillis = triggerAt)
                    val scheduled = reminderScheduler.schedule(saved)
                    val formatted = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm")
                        .format(Instant.ofEpochMilli(triggerAt).atZone(ZoneId.systemDefault()))
                    ToolActionResult(
                        status = ActionStatus.SUCCEEDED,
                        label = "Reminder Set",
                        message = if (scheduled) {
                            "Reminder \"${saved.title}\" scheduled for $formatted."
                        } else {
                            "Reminder \"${saved.title}\" saved for $formatted, but alarm scheduling was blocked by OS settings."
                        },
                        data = JSONObject().put("id", saved.id).put("scheduled", scheduled).put("time", formatted)
                    )
                }

                "list_reminders" -> {
                    val reminders = localStore.getReminders()
                    val fmt = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm")
                    val arr = JSONArray().apply {
                        reminders.forEach { r ->
                            put(JSONObject().apply {
                                put("id", r.id)
                                put("title", r.title)
                                put("isDone", r.isDone)
                                put("time", fmt.format(Instant.ofEpochMilli(r.triggerAtMillis).atZone(ZoneId.systemDefault())))
                            })
                        }
                    }
                    ToolActionResult(
                        status = ActionStatus.SUCCEEDED,
                        label = "Reminders (${reminders.size})",
                        message = "Found ${reminders.size} reminder(s).",
                        data = JSONObject().put("reminders", arr)
                    )
                }

                "delete_reminder" -> {
                    val id = args.optString("reminder_id").trim()
                    val target = localStore.getReminders().firstOrNull { it.id == id }
                        ?: return ToolActionResult(ActionStatus.FAILED, "Delete Reminder", "Reminder not found.")
                    ToolActionResult(
                        status = ActionStatus.AWAITING_CONFIRMATION,
                        label = "Confirm Delete Reminder",
                        message = "Awaiting user confirmation to delete reminder \"${target.title}\".",
                        pendingConfirmation = PendingConfirmation(
                            id = UUID.randomUUID().toString(),
                            type = ConfirmationType.DELETE_REMINDER,
                            title = "Delete Reminder?",
                            description = "Remove \"${target.title}\" and cancel its notification?",
                            confirmLabel = "Delete",
                            targetId = target.id
                        )
                    )
                }

                "create_task" -> {
                    val title = args.optString("title").trim()
                    val notes = args.optString("notes").trim()
                    val priority = runCatching {
                        TaskPriority.valueOf(args.optString("priority", "NORMAL").uppercase())
                    }.getOrDefault(TaskPriority.NORMAL)
                    val saved = localStore.addTask(title, notes, priority)
                    ToolActionResult(
                        status = ActionStatus.SUCCEEDED,
                        label = "Task Added",
                        message = "Added task \"${saved.title}\" (${saved.priority.label} priority).",
                        data = JSONObject().put("id", saved.id).put("title", saved.title)
                    )
                }

                "list_tasks" -> {
                    val tasks = localStore.getTasks()
                    val arr = JSONArray().apply {
                        tasks.forEach { t ->
                            put(JSONObject().apply {
                                put("id", t.id)
                                put("title", t.title)
                                put("priority", t.priority.name)
                                put("completed", t.isCompleted)
                            })
                        }
                    }
                    ToolActionResult(
                        status = ActionStatus.SUCCEEDED,
                        label = "Tasks (${tasks.size})",
                        message = "Loaded ${tasks.size} task(s).",
                        data = JSONObject().put("tasks", arr)
                    )
                }

                "complete_task" -> {
                    val id = args.optString("task_id").trim()
                    val updated = localStore.toggleTask(id)
                        ?: return ToolActionResult(ActionStatus.FAILED, "Update Task", "Task ID not found.")
                    ToolActionResult(
                        status = ActionStatus.SUCCEEDED,
                        label = if (updated.isCompleted) "Task Done" else "Task Reopened",
                        message = "Marked \"${updated.title}\" as ${if (updated.isCompleted) "completed" else "incomplete"}."
                    )
                }

                "delete_task" -> {
                    val id = args.optString("task_id").trim()
                    val target = localStore.getTasks().firstOrNull { it.id == id }
                        ?: return ToolActionResult(ActionStatus.FAILED, "Delete Task", "Task not found.")
                    ToolActionResult(
                        status = ActionStatus.AWAITING_CONFIRMATION,
                        label = "Confirm Delete Task",
                        message = "Awaiting user confirmation to delete task \"${target.title}\".",
                        pendingConfirmation = PendingConfirmation(
                            id = UUID.randomUUID().toString(),
                            type = ConfirmationType.DELETE_TASK,
                            title = "Delete Task?",
                            description = "Permanently remove \"${target.title}\"?",
                            confirmLabel = "Delete",
                            targetId = target.id
                        )
                    )
                }

                // --- Weather ---
                "get_weather" -> {
                    val requestedCity = args.optString("city").trim().ifBlank { defaultCity }
                    weatherRepository.getWeatherByCity(requestedCity).fold(
                        onSuccess = { w ->
                            ToolActionResult(
                                status = ActionStatus.SUCCEEDED,
                                label = "Weather: ${w.city}",
                                message = "${w.city}: ${w.temperatureC}°C, ${w.condition} (feels like ${w.feelsLikeC}°C, humidity ${w.humidityPercent}%, wind ${w.windKmh} km/h).",
                                data = JSONObject().apply {
                                    put("city", w.city)
                                    put("country", w.country)
                                    put("temperature_c", w.temperatureC)
                                    put("feels_like_c", w.feelsLikeC)
                                    put("humidity_percent", w.humidityPercent)
                                    put("wind_kmh", w.windKmh)
                                    put("condition", w.condition)
                                    if (w.highC != null) put("high_c", w.highC)
                                    if (w.lowC != null) put("low_c", w.lowC)
                                }
                            )
                        },
                        onFailure = { e ->
                            ToolActionResult(
                                status = ActionStatus.FAILED,
                                label = "Weather Unavailable",
                                message = e.message ?: "Unable to fetch weather right now."
                            )
                        }
                    )
                }

                // --- Consent-Based Memory ---
                "propose_save_memory" -> {
                    val key = args.optString("key").trim()
                    val value = args.optString("value").trim()
                    val category = args.optString("category", "Preference").trim()
                    val confirmation = PendingConfirmation(
                        id = UUID.randomUUID().toString(),
                        type = ConfirmationType.SAVE_MEMORY,
                        title = "Remember Preference?",
                        description = "Allow JARVIS to save \"$key: $value\" ($category) to local memory? You can delete it anytime in Hub > Memory.",
                        confirmLabel = "Remember",
                        memoryKey = key,
                        memoryValue = value,
                        memoryCategory = category
                    )
                    ToolActionResult(
                        status = ActionStatus.AWAITING_CONFIRMATION,
                        label = "Memory Consent Needed",
                        message = "Awaiting explicit user consent before saving \"$key\" to memory.",
                        pendingConfirmation = confirmation
                    )
                }

                "list_memories" -> {
                    val items = localStore.getMemories()
                    val arr = JSONArray().apply {
                        items.forEach { m ->
                            put(JSONObject().put("key", m.key).put("value", m.value).put("category", m.category))
                        }
                    }
                    ToolActionResult(
                        status = ActionStatus.SUCCEEDED,
                        label = "Memories (${items.size})",
                        message = "Retrieved ${items.size} consented memory item(s).",
                        data = JSONObject().put("memories", arr)
                    )
                }

                else -> ToolActionResult(
                    status = ActionStatus.UNSUPPORTED,
                    label = "Unknown Tool",
                    message = "Tool \"$toolName\" is not implemented."
                )
            }
        } catch (e: Exception) {
            ToolActionResult(
                status = ActionStatus.FAILED,
                label = toolName,
                message = "Tool error: ${e.message ?: "Unexpected failure"}"
            )
        }
    }

    suspend fun executeConfirmedAction(
        confirmation: PendingConfirmation,
        editedMessage: String? = null,
        attemptWhatsAppAutoSend: Boolean = false,
        allowDirectCall: Boolean = false
    ): ToolActionResult {
        return when (confirmation.type) {
            ConfirmationType.PHONE_CALL -> phoneController.dialOrCall(
                phoneNumber = confirmation.phoneNumber.orEmpty(),
                recipientName = confirmation.recipient.orEmpty(),
                allowDirectCall = allowDirectCall
            )

            ConfirmationType.WHATSAPP_SEND -> {
                val msg = (editedMessage ?: confirmation.messageDraft).orEmpty().trim()
                if (msg.isBlank()) {
                    ToolActionResult(ActionStatus.FAILED, "WhatsApp", "Message text cannot be empty.")
                } else {
                    whatsAppController.openChatWithMessage(
                        phoneNumber = confirmation.phoneNumber,
                        recipientLabel = confirmation.recipient,
                        message = msg,
                        attemptAccessibilitySend = attemptWhatsAppAutoSend
                    )
                }
            }

            ConfirmationType.SAVE_MEMORY -> {
                val key = confirmation.memoryKey.orEmpty()
                val value = confirmation.memoryValue.orEmpty()
                val cat = confirmation.memoryCategory ?: "Preference"
                if (key.isBlank() || value.isBlank()) {
                    ToolActionResult(ActionStatus.FAILED, "Save Memory", "Memory key/value cannot be blank.")
                } else {
                    val saved = localStore.saveMemory(key, value, cat)
                    ToolActionResult(
                        status = ActionStatus.SUCCEEDED,
                        label = "Saved Memory",
                        message = "Saved \"${saved.key}: ${saved.value}\" with your consent."
                    )
                }
            }

            ConfirmationType.DELETE_TASK -> {
                val ok = confirmation.targetId?.let { localStore.deleteTask(it) } == true
                ToolActionResult(
                    status = if (ok) ActionStatus.SUCCEEDED else ActionStatus.FAILED,
                    label = if (ok) "Task Deleted" else "Delete Failed",
                    message = if (ok) "Deleted task." else "Task could not be found."
                )
            }

            ConfirmationType.DELETE_REMINDER -> {
                val id = confirmation.targetId.orEmpty()
                reminderScheduler.cancel(id)
                val ok = localStore.deleteReminder(id)
                ToolActionResult(
                    status = if (ok) ActionStatus.SUCCEEDED else ActionStatus.FAILED,
                    label = if (ok) "Reminder Deleted" else "Delete Failed",
                    message = if (ok) "Deleted reminder and cancelled its alarm." else "Reminder could not be found."
                )
            }

            ConfirmationType.CLOSE_APP -> phoneController.closeOrStopApp(confirmation.packageName.orEmpty())

            ConfirmationType.DEVICE_SETTING -> ToolActionResult(
                status = ActionStatus.SUCCEEDED,
                label = "Confirmed",
                message = "Action confirmed."
            )
        }
    }

    companion object {
        fun resolveReminderTimeMillis(
            delayMinutes: Int?,
            isoDatetime: String?,
            nowMillis: Long = System.currentTimeMillis(),
            zoneId: ZoneId = ZoneId.systemDefault()
        ): Long? {
            if (delayMinutes != null && delayMinutes > 0) {
                return nowMillis + delayMinutes * 60_000L
            }
            val cleaned = isoDatetime?.trim().orEmpty()
            if (cleaned.isNotEmpty()) {
                runCatching { return OffsetDateTime.parse(cleaned).toInstant().toEpochMilli() }
                runCatching { return ZonedDateTime.parse(cleaned).toInstant().toEpochMilli() }
                runCatching { return Instant.parse(cleaned).toEpochMilli() }
                runCatching {
                    val ldt = LocalDateTime.parse(cleaned)
                    return ldt.atZone(zoneId).toInstant().toEpochMilli()
                }
            }
            return null
        }
    }
}
