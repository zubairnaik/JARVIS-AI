package com.jarvis.assistant.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.data.JarvisSettings
import com.jarvis.assistant.data.model.AiProvider
import com.jarvis.assistant.ui.theme.JarvisColors

@Composable
fun SettingsScreen(
    settings: JarvisSettings,
    activeProvider: AiProvider,
    activeModelName: String,
    hasActiveKey: Boolean,
    hasMicPermission: Boolean,
    hasNotificationPermission: Boolean,
    hasContactsPermission: Boolean,
    hasCallPermission: Boolean,
    hasLocationPermission: Boolean,
    batteryUnrestricted: Boolean,
    wakeWordRunning: Boolean,
    wakeWordStatus: String,
    accessibilityConnected: Boolean,
    onOpenApiSettings: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestContactsPermission: () -> Unit,
    onRequestCallPermission: () -> Unit,
    onRequestLocationPermission: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onUpdateSettings: ((JarvisSettings) -> JarvisSettings) -> Unit,
    onClearHistory: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(JarvisColors.DeepBlack, JarvisColors.DarkNavy)
                )
            )
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Settings",
            style = MaterialTheme.typography.headlineLarge,
            color = JarvisColors.TextPrimary
        )

        SettingCard(title = "AI Providers & API Keys") {
            Text(
                text = "Active: ${activeProvider.displayName} · $activeModelName",
                color = if (hasActiveKey) JarvisColors.EmeraldGlow else JarvisColors.AlertCoral,
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = "Manage Gemini & OpenAI keys, test connections, switch models, and inspect quota/billing errors.",
                color = JarvisColors.TextSecondary,
                style = MaterialTheme.typography.labelSmall
            )
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = onOpenApiSettings,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = JarvisColors.HoloCyan,
                    contentColor = JarvisColors.DeepBlack
                )
            ) {
                Text("Open API Settings Dashboard")
            }
        }

        SettingCard(title = "Voice, Hands-Free & Wake Word") {
            SettingToggleRow(
                title = "Voice Responses (TTS)",
                subtitle = "Speak JARVIS replies aloud",
                checked = settings.voiceRepliesEnabled,
                onCheckedChange = { enabled -> onUpdateSettings { it.copy(voiceRepliesEnabled = enabled) } }
            )
            SettingToggleRow(
                title = "Auto-Speak Replies",
                subtitle = "Automatically read new responses",
                checked = settings.autoSpeakResponses,
                onCheckedChange = { enabled -> onUpdateSettings { it.copy(autoSpeakResponses = enabled) } }
            )
            SettingToggleRow(
                title = "Hands-Free Auto-Listen",
                subtitle = "Automatically resume listening after JARVIS finishes speaking",
                checked = settings.handsFreeAutoRelisten,
                onCheckedChange = { enabled -> onUpdateSettings { it.copy(handsFreeAutoRelisten = enabled) } }
            )
            SettingToggleRow(
                title = "Wake Word Listener",
                subtitle = "Foreground SpeechRecognizer mode · $wakeWordStatus",
                checked = settings.wakeWordEnabled || wakeWordRunning,
                onCheckedChange = onToggleWakeWord
            )
            OutlinedTextField(
                value = settings.wakePhrase,
                onValueChange = { p -> onUpdateSettings { it.copy(wakePhrase = p) } },
                label = { Text("Wake Phrase (also matches Hindi जार्विस)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = JarvisColors.HoloCyan,
                    unfocusedBorderColor = JarvisColors.BorderHairline,
                    focusedTextColor = JarvisColors.TextPrimary,
                    unfocusedTextColor = JarvisColors.TextPrimary
                )
            )
            Text(
                text = "Note: Uses Android SpeechRecognizer (no paid DSP key required; uses more battery than hardware wake word).",
                color = JarvisColors.TextSecondary,
                style = MaterialTheme.typography.labelSmall
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Speech Rate (${String.format("%.2fx", settings.speechRate)})",
                color = JarvisColors.TextPrimary,
                style = MaterialTheme.typography.bodyMedium
            )
            Slider(
                value = settings.speechRate,
                onValueChange = { value -> onUpdateSettings { it.copy(speechRate = value) } },
                valueRange = 0.7f..1.5f,
                colors = SliderDefaults.colors(thumbColor = JarvisColors.HoloCyan, activeTrackColor = JarvisColors.CoreBlue)
            )
            Text(
                text = "Voice Pitch (${String.format("%.2f", settings.speechPitch)})",
                color = JarvisColors.TextPrimary,
                style = MaterialTheme.typography.bodyMedium
            )
            Slider(
                value = settings.speechPitch,
                onValueChange = { value -> onUpdateSettings { it.copy(speechPitch = value) } },
                valueRange = 0.7f..1.3f,
                colors = SliderDefaults.colors(thumbColor = JarvisColors.HoloCyan, activeTrackColor = JarvisColors.CoreBlue)
            )
        }

        SettingCard(title = "Language Recognition") {
            Text(
                text = "Primary voice input locale (English, Hindi & Roman Hindi supported)",
                color = JarvisColors.TextSecondary,
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("en-IN" to "English (IN)", "hi-IN" to "Hindi", "en-US" to "English (US)").forEach { (code, label) ->
                    FilterChip(
                        selected = settings.recognitionLocale == code,
                        onClick = { onUpdateSettings { it.copy(recognitionLocale = code) } },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = JarvisColors.CoreBlue.copy(alpha = 0.25f),
                            selectedLabelColor = JarvisColors.HoloCyan,
                            labelColor = JarvisColors.TextSecondary
                        )
                    )
                }
            }
        }

        SettingCard(title = "Interface, Persona & Weather") {
            SettingToggleRow(
                title = "Typing Animation",
                subtitle = "Stream characters progressively",
                checked = settings.typingAnimationEnabled,
                onCheckedChange = { enabled -> onUpdateSettings { it.copy(typingAnimationEnabled = enabled) } }
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = settings.userPreferredName,
                onValueChange = { name -> onUpdateSettings { it.copy(userPreferredName = name) } },
                label = { Text("Preferred Form of Address") },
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
                value = settings.defaultCity,
                onValueChange = { city -> onUpdateSettings { it.copy(defaultCity = city) } },
                label = { Text("Default Weather City (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = JarvisColors.HoloCyan,
                    unfocusedBorderColor = JarvisColors.BorderHairline,
                    focusedTextColor = JarvisColors.TextPrimary,
                    unfocusedTextColor = JarvisColors.TextPrimary
                )
            )
        }

        SettingCard(title = "Safety: Calls, WhatsApp & Accessibility") {
            SettingToggleRow(
                title = "Direct Phone Calls (After Confirm)",
                subtitle = "If OFF, JARVIS opens the Dialer safely. If ON + CALL_PHONE granted, places calls after confirmation.",
                checked = settings.directCallWithPermission,
                onCheckedChange = { enabled ->
                    onUpdateSettings { it.copy(directCallWithPermission = enabled) }
                }
            )
            SettingToggleRow(
                title = "Accessibility Send Assist",
                subtitle = "After you tap Confirm on a WhatsApp draft, try clicking Send once (OFF by default).",
                checked = settings.whatsAppAutoSendWithAccessibility,
                onCheckedChange = { enabled ->
                    onUpdateSettings { it.copy(whatsAppAutoSendWithAccessibility = enabled) }
                }
            )
            PermissionRow(
                title = "Accessibility Service",
                granted = accessibilityConnected,
                actionLabel = if (accessibilityConnected) "Manage" else "Open Settings",
                onAction = onOpenAccessibilitySettings
            )
        }

        SettingCard(title = "Permissions & Data") {
            PermissionRow("Microphone", hasMicPermission, "Grant", onRequestMicPermission)
            PermissionRow("Notifications (Android 13+)", hasNotificationPermission, "Grant", onRequestNotificationPermission)
            PermissionRow("Contacts (Calls & WhatsApp)", hasContactsPermission, "Grant", onRequestContactsPermission)
            PermissionRow("Phone Call (Direct Call optional)", hasCallPermission, "Grant", onRequestCallPermission)
            PermissionRow("Coarse Location (Weather)", hasLocationPermission, "Grant", onRequestLocationPermission)
            PermissionRow("Unrestricted Battery (Background)", batteryUnrestricted, "Open", onOpenBatterySettings)
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = onClearHistory,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = JarvisColors.AlertCoral.copy(alpha = 0.18f),
                    contentColor = JarvisColors.AlertCoral
                )
            ) {
                Text("Clear Conversation History")
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun PermissionRow(
    title: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = JarvisColors.TextPrimary, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = if (granted) "Enabled" else "Not granted",
                color = if (granted) JarvisColors.EmeraldGlow else JarvisColors.AmberWarn,
                style = MaterialTheme.typography.labelSmall
            )
        }
        if (!granted || actionLabel == "Manage" || actionLabel == "Open") {
            OutlinedButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

@Composable
private fun SettingCard(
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

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, color = JarvisColors.TextPrimary, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, color = JarvisColors.TextSecondary, style = MaterialTheme.typography.labelSmall)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = JarvisColors.DeepBlack,
                checkedTrackColor = JarvisColors.HoloCyan
            )
        )
    }
}
