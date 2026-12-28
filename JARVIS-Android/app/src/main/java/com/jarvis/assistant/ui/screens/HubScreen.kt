package com.jarvis.assistant.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.data.model.ActionStatus
import com.jarvis.assistant.ui.theme.JarvisColors
import com.jarvis.assistant.viewmodel.JarvisUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HubScreen(
    state: JarvisUiState,
    onConnectSpotify: () -> Unit,
    onDisconnectSpotify: () -> Unit,
    onRefreshSpotify: () -> Unit,
    onSpotifySearch: (String) -> Unit,
    onSpotifyPlayInApp: (String) -> Unit,
    onSendMediaCommand: (String) -> Unit,
    onSpotifyControl: (String, String?) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onAddTrackToPlaylist: (String, String) -> Unit,
    onWhatsAppCompose: (String, String, String) -> Unit,
    onFetchWeather: (String) -> Unit,
    onToggleFlashlight: () -> Unit,
    onAdjustVolume: (String, String) -> Unit,
    onOpenSettingsPanel: (String) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onDeleteMemory: (String) -> Unit,
    onClearMemories: () -> Unit,
    onClearCommandHistory: () -> Unit
) {
    var spotifyQuery by remember { mutableStateOf("") }
    var spotifyFreePlayQuery by remember { mutableStateOf("") }
    var newPlaylistName by remember { mutableStateOf("") }
    var waRecipient by remember { mutableStateOf("") }
    var waPhone by remember { mutableStateOf("") }
    var waMessage by remember { mutableStateOf("") }
    var weatherCity by remember { mutableStateOf(state.settings.defaultCity) }
    val timeFmt = remember { SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(JarvisColors.DeepBlack, JarvisColors.DarkNavy))
            ),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text("Command Hub", style = MaterialTheme.typography.headlineLarge, color = JarvisColors.TextPrimary)
            Text("Spotify, Media, WhatsApp, Automation, Weather, Memory & History", style = MaterialTheme.typography.labelSmall, color = JarvisColors.TextSecondary)
        }

        // --- Quick Spotify App Play (No OAuth required) + Media Keys ---
        item {
            HubCard(title = "Music & Media Control") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = spotifyFreePlayQuery,
                        onValueChange = { spotifyFreePlayQuery = it },
                        placeholder = { Text("Play on Spotify (e.g. Kashmiri songs)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = JarvisColors.HoloCyan,
                            unfocusedBorderColor = JarvisColors.BorderHairline,
                            focusedTextColor = JarvisColors.TextPrimary,
                            unfocusedTextColor = JarvisColors.TextPrimary
                        )
                    )
                    Button(
                        onClick = { onSpotifyPlayInApp(spotifyFreePlayQuery) },
                        colors = ButtonDefaults.buttonColors(containerColor = JarvisColors.EmeraldGlow, contentColor = JarvisColors.DeepBlack)
                    ) { Text("Play") }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    IconButton(onClick = { onSendMediaCommand("previous") }) {
                        Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous track", tint = JarvisColors.HoloCyan)
                    }
                    IconButton(onClick = { onSendMediaCommand("play_pause") }) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Play or pause media", tint = JarvisColors.EmeraldGlow)
                    }
                    IconButton(onClick = { onSendMediaCommand("pause") }) {
                        Icon(Icons.Rounded.Pause, contentDescription = "Pause media", tint = JarvisColors.ArcGlow)
                    }
                    IconButton(onClick = { onSendMediaCommand("next") }) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = "Next track", tint = JarvisColors.HoloCyan)
                    }
                }
            }
        }

        // --- Spotify Web API Card ---
        item {
            HubCard(title = "Spotify Web API (PKCE)") {
                if (!state.spotifyAuth.isConnected) {
                    Text(
                        text = if (state.spotifyAuth.hasClientId) {
                            "Connect your Spotify account for playlist creation & Web API control."
                        } else {
                            "Optional: add your Spotify Client ID in API Settings (gear icon) for playlist creation. Direct Spotify play above works without it."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = JarvisColors.TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = onConnectSpotify,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = JarvisColors.EmeraldGlow,
                            contentColor = JarvisColors.DeepBlack
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Connect Spotify") }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = state.spotifyAuth.profileName.ifBlank { "Connected" },
                                color = JarvisColors.EmeraldGlow,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = state.spotifyPlayback?.let {
                                    "${if (it.isPlaying) "Playing" else "Paused"} · ${it.trackName} — ${it.artistName}"
                                } ?: "Tap Sync to check active device",
                                color = JarvisColors.TextSecondary,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        OutlinedButton(onClick = onDisconnectSpotify) {
                            Text("Disconnect", color = JarvisColors.AlertCoral)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        IconButton(onClick = { onSpotifyControl("previous", null) }) {
                            Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = JarvisColors.HoloCyan)
                        }
                        IconButton(onClick = {
                            val cmd = if (state.spotifyPlayback?.isPlaying == true) "pause" else "play"
                            onSpotifyControl(cmd, null)
                        }) {
                            Icon(
                                imageVector = if (state.spotifyPlayback?.isPlaying == true) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "Play or pause",
                                tint = JarvisColors.EmeraldGlow
                            )
                        }
                        IconButton(onClick = { onSpotifyControl("next", null) }) {
                            Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = JarvisColors.HoloCyan)
                        }
                        OutlinedButton(onClick = onRefreshSpotify) { Text("Sync", color = JarvisColors.ArcGlow) }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = spotifyQuery,
                            onValueChange = { spotifyQuery = it },
                            placeholder = { Text("Search song or artist") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = JarvisColors.HoloCyan,
                                unfocusedBorderColor = JarvisColors.BorderHairline,
                                focusedTextColor = JarvisColors.TextPrimary,
                                unfocusedTextColor = JarvisColors.TextPrimary
                            )
                        )
                        Button(onClick = { onSpotifySearch(spotifyQuery) }) { Text("Search") }
                    }

                    if (state.spotifySearchResults.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        val firstPlaylist = state.spotifyPlaylists.firstOrNull()
                        state.spotifySearchResults.forEach { track ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(track.name, color = JarvisColors.TextPrimary, style = MaterialTheme.typography.bodyMedium)
                                    Text(track.artist, color = JarvisColors.TextSecondary, style = MaterialTheme.typography.labelSmall)
                                }
                                IconButton(onClick = { onSpotifyControl("play", track.uri) }) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Play track", tint = JarvisColors.EmeraldGlow)
                                }
                                if (firstPlaylist != null) {
                                    IconButton(onClick = { onAddTrackToPlaylist(firstPlaylist.id, track.uri) }) {
                                        Icon(Icons.Rounded.Add, contentDescription = "Add to ${firstPlaylist.name}", tint = JarvisColors.HoloCyan)
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newPlaylistName,
                            onValueChange = { newPlaylistName = it },
                            placeholder = { Text("New playlist name") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = JarvisColors.HoloCyan,
                                unfocusedBorderColor = JarvisColors.BorderHairline,
                                focusedTextColor = JarvisColors.TextPrimary,
                                unfocusedTextColor = JarvisColors.TextPrimary
                            )
                        )
                        OutlinedButton(onClick = {
                            onCreatePlaylist(newPlaylistName)
                            newPlaylistName = ""
                        }) { Text("Create") }
                    }
                }
            }
        }

        // --- WhatsApp Quick Compose ---
        item {
            HubCard(title = "WhatsApp Compose (Confirmed)") {
                OutlinedTextField(
                    value = waRecipient,
                    onValueChange = { waRecipient = it },
                    placeholder = { Text("Recipient name (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = JarvisColors.HoloCyan,
                        unfocusedBorderColor = JarvisColors.BorderHairline,
                        focusedTextColor = JarvisColors.TextPrimary,
                        unfocusedTextColor = JarvisColors.TextPrimary
                    )
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = waPhone,
                    onValueChange = { waPhone = it },
                    placeholder = { Text("Phone number with country code (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = JarvisColors.HoloCyan,
                        unfocusedBorderColor = JarvisColors.BorderHairline,
                        focusedTextColor = JarvisColors.TextPrimary,
                        unfocusedTextColor = JarvisColors.TextPrimary
                    )
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = waMessage,
                    onValueChange = { waMessage = it },
                    placeholder = { Text("Draft message...") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = JarvisColors.HoloCyan,
                        unfocusedBorderColor = JarvisColors.BorderHairline,
                        focusedTextColor = JarvisColors.TextPrimary,
                        unfocusedTextColor = JarvisColors.TextPrimary
                    )
                )
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = { onWhatsAppCompose(waRecipient, waPhone, waMessage) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = JarvisColors.CoreBlue,
                        contentColor = JarvisColors.DeepBlack
                    )
                ) { Text("Review & Open in WhatsApp") }
            }
        }

        // --- Phone Automation Card ---
        item {
            HubCard(title = "Phone Automation & Controls") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Accessibility Service", color = JarvisColors.TextPrimary, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = if (state.accessibilityConnected) "Connected" else "Disabled (needed for Home/Back/Recents)",
                            color = if (state.accessibilityConnected) JarvisColors.EmeraldGlow else JarvisColors.AmberWarn,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    OutlinedButton(onClick = onOpenAccessibilitySettings) {
                        Text(if (state.accessibilityConnected) "Manage" else "Enable")
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onToggleFlashlight, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = if (state.flashlightOn) Icons.Rounded.FlashlightOff else Icons.Rounded.FlashlightOn,
                            contentDescription = null,
                            tint = JarvisColors.HoloCyan
                        )
                        Text(if (state.flashlightOn) " Torch Off" else " Torch On")
                    }
                    IconButton(onClick = { onAdjustVolume("music", "down") }) {
                        Icon(Icons.AutoMirrored.Rounded.VolumeDown, contentDescription = "Volume down", tint = JarvisColors.HoloCyan)
                    }
                    IconButton(onClick = { onAdjustVolume("music", "up") }) {
                        Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = "Volume up", tint = JarvisColors.HoloCyan)
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("wifi" to "Wi-Fi", "bluetooth" to "Bluetooth", "display" to "Display", "battery" to "Battery", "sound" to "Sound").forEach { (panel, label) ->
                        OutlinedButton(onClick = { onOpenSettingsPanel(panel) }) {
                            Text(label, color = JarvisColors.ArcGlow)
                        }
                    }
                }
            }
        }

        // --- Command Execution History ---
        item {
            HubCard(title = "Command Execution History (${state.commandHistory.size})") {
                if (state.commandHistory.isEmpty()) {
                    Text(
                        text = "Every phone action and tool call JARVIS runs will appear here with its verified result.",
                        color = JarvisColors.TextSecondary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else {
                    state.commandHistory.take(15).forEach { entry ->
                        val color = when (entry.status) {
                            ActionStatus.SUCCEEDED -> JarvisColors.EmeraldGlow
                            ActionStatus.AWAITING_CONFIRMATION,
                            ActionStatus.OPENED_APP_AWAITING_USER -> JarvisColors.AmberWarn
                            else -> JarvisColors.AlertCoral
                        }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = JarvisColors.DeepBlack.copy(alpha = 0.5f),
                            border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(entry.label, color = color, style = MaterialTheme.typography.labelSmall)
                                    Text(
                                        text = "${entry.provider.name} · ${timeFmt.format(Date(entry.timestampMillis))}",
                                        color = JarvisColors.TextSecondary,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                                Text(entry.summary, color = JarvisColors.TextPrimary, style = MaterialTheme.typography.bodyMedium)
                                if (entry.prompt.isNotBlank()) {
                                    Text("“${entry.prompt}”", color = JarvisColors.TextSecondary, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedButton(onClick = onClearCommandHistory, modifier = Modifier.fillMaxWidth()) {
                        Text("Clear Command History", color = JarvisColors.AlertCoral)
                    }
                }
            }
        }

        // --- Weather Card ---
        item {
            HubCard(title = "Weather (Open-Meteo)") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = weatherCity,
                        onValueChange = { weatherCity = it },
                        placeholder = { Text("City (blank = location)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = JarvisColors.HoloCyan,
                            unfocusedBorderColor = JarvisColors.BorderHairline,
                            focusedTextColor = JarvisColors.TextPrimary,
                            unfocusedTextColor = JarvisColors.TextPrimary
                        )
                    )
                    Button(onClick = { onFetchWeather(weatherCity) }, enabled = !state.isLoadingWeather) {
                        Text(if (state.isLoadingWeather) "..." else "Check")
                    }
                }
                state.weather?.let { w ->
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "${w.city}${if (w.country.isNotBlank()) ", ${w.country}" else ""} · ${w.temperatureC}°C (${w.condition})",
                        color = JarvisColors.TextPrimary,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Feels like ${w.feelsLikeC}°C · Humidity ${w.humidityPercent}% · Wind ${w.windKmh} km/h" +
                            if (w.highC != null && w.lowC != null) " · H ${w.highC}° / L ${w.lowC}°" else "",
                        color = JarvisColors.TextSecondary,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }

        // --- Consented Memory Card ---
        item {
            HubCard(title = "Consent-Based Memory (${state.memories.size})") {
                if (state.memories.isEmpty()) {
                    Text(
                        text = "JARVIS only remembers preferences after you explicitly approve them.",
                        color = JarvisColors.TextSecondary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else {
                    state.memories.forEach { m ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${m.key}: ${m.value}", color = JarvisColors.TextPrimary, style = MaterialTheme.typography.bodyMedium)
                                Text(m.category, color = JarvisColors.ArcGlow, style = MaterialTheme.typography.labelSmall)
                            }
                            IconButton(onClick = { onDeleteMemory(m.id) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete memory", tint = JarvisColors.AlertCoral)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedButton(onClick = onClearMemories, modifier = Modifier.fillMaxWidth()) {
                        Text("Clear All Memories", color = JarvisColors.AlertCoral)
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(20.dp)) }
    }
}

@Composable
private fun HubCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = JarvisColors.ElevatedNavy,
        border = BorderStroke(1.dp, JarvisColors.BorderHairline)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = JarvisColors.HoloCyan)
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}
