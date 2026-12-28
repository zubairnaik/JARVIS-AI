package com.jarvis.assistant.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.data.model.AiProvider
import com.jarvis.assistant.data.model.ConnectionState
import com.jarvis.assistant.data.model.ProviderStatus
import com.jarvis.assistant.ui.theme.JarvisColors
import com.jarvis.assistant.viewmodel.JarvisUiState

@Composable
fun ApiSettingsScreen(
    state: JarvisUiState,
    initialSpotifyClientId: String,
    onSelectProvider: (AiProvider) -> Unit,
    onSaveApiKey: (AiProvider, String) -> Unit,
    onDeleteApiKey: (AiProvider) -> Unit,
    onTestConnection: (AiProvider) -> Unit,
    onSelectModel: (AiProvider, String) -> Unit,
    onSaveSpotifyClientId: (String) -> Unit,
    onBack: () -> Unit
) {
    var spotifyDraft by remember(initialSpotifyClientId) { mutableStateOf(initialSpotifyClientId) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(JarvisColors.DeepBlack, JarvisColors.DarkNavy)))
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = JarvisColors.HoloCyan
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "API Settings Dashboard",
                    style = MaterialTheme.typography.titleMedium,
                    color = JarvisColors.TextPrimary
                )
                Text(
                    text = "Active: ${state.activeProvider.displayName} · ${state.activeModelName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = JarvisColors.HoloCyan
                )
            }
            Icon(
                imageVector = Icons.Rounded.Security,
                contentDescription = null,
                tint = JarvisColors.EmeraldGlow,
                modifier = Modifier.padding(end = 10.dp)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Provider Switcher
            ApiCard(title = "Active AI Provider") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AiProvider.entries.forEach { provider ->
                        val selected = state.activeProvider == provider
                        val status = if (provider == AiProvider.GEMINI) state.geminiStatus else state.openAiStatus
                        Surface(
                            onClick = { onSelectProvider(provider) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) JarvisColors.CoreBlue.copy(alpha = 0.25f) else JarvisColors.DeepBlack.copy(alpha = 0.55f),
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) JarvisColors.HoloCyan else JarvisColors.BorderHairline
                            )
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .background(statusDotColor(status.state), CircleShape)
                                    )
                                    Text(
                                        text = provider.displayName,
                                        color = if (selected) JarvisColors.TextPrimary else JarvisColors.TextSecondary,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = if (provider == AiProvider.GEMINI) state.geminiModel else state.openAiModel,
                                    color = JarvisColors.ArcGlow,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Gemini Provider Card
            ProviderConfigCard(
                provider = AiProvider.GEMINI,
                isActive = state.activeProvider == AiProvider.GEMINI,
                hasStoredKey = state.hasCustomGeminiKey || state.usingBuildConfigGeminiKey,
                maskedKey = state.geminiMaskedKey,
                keySourceNote = when {
                    state.hasCustomGeminiKey -> "Custom encrypted key (Keystore)"
                    state.usingBuildConfigGeminiKey -> "Using BuildConfig key from build"
                    else -> "No key configured"
                },
                status = state.geminiStatus,
                selectedModel = state.geminiModel,
                availableModels = state.geminiModels,
                onSaveKey = { onSaveApiKey(AiProvider.GEMINI, it) },
                onDeleteKey = { onDeleteApiKey(AiProvider.GEMINI) },
                onTestConnection = { onTestConnection(AiProvider.GEMINI) },
                onSelectModel = { onSelectModel(AiProvider.GEMINI, it) }
            )

            // OpenAI Provider Card
            ProviderConfigCard(
                provider = AiProvider.OPENAI,
                isActive = state.activeProvider == AiProvider.OPENAI,
                hasStoredKey = state.hasOpenAiKey,
                maskedKey = state.openAiMaskedKey,
                keySourceNote = if (state.hasOpenAiKey) "Custom encrypted key (Keystore)" else "No key configured",
                status = state.openAiStatus,
                selectedModel = state.openAiModel,
                availableModels = state.openAiModels,
                onSaveKey = { onSaveApiKey(AiProvider.OPENAI, it) },
                onDeleteKey = { onDeleteApiKey(AiProvider.OPENAI) },
                onTestConnection = { onTestConnection(AiProvider.OPENAI) },
                onSelectModel = { onSelectModel(AiProvider.OPENAI, it) }
            )

            // Spotify Client ID Card
            ApiCard(title = "Spotify Developer Client ID (Optional)") {
                OutlinedTextField(
                    value = spotifyDraft,
                    onValueChange = { spotifyDraft = it },
                    label = { Text("Spotify Client ID") },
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
                    text = "Redirect URI: jarvis-spotify://callback (free Spotify search/play works even without a Client ID).",
                    color = JarvisColors.TextSecondary,
                    style = MaterialTheme.typography.labelSmall
                )
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedButton(
                    onClick = { onSaveSpotifyClientId(spotifyDraft) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Save Spotify Client ID")
                }
            }

            // Security Guarantee Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = JarvisColors.EmeraldGlow.copy(alpha = 0.08f),
                border = BorderStroke(1.dp, JarvisColors.EmeraldGlow.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Keystore Security",
                        color = JarvisColors.EmeraldGlow,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "All API keys are encrypted locally using Android Keystore (AES256-GCM EncryptedSharedPreferences). Keys are never hardcoded into the APK, never uploaded to GitHub, and never written to logs.",
                        color = JarvisColors.TextSecondary,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ProviderConfigCard(
    provider: AiProvider,
    isActive: Boolean,
    hasStoredKey: Boolean,
    maskedKey: String,
    keySourceNote: String,
    status: ProviderStatus,
    selectedModel: String,
    availableModels: List<String>,
    onSaveKey: (String) -> Unit,
    onDeleteKey: () -> Unit,
    onTestConnection: () -> Unit,
    onSelectModel: (String) -> Unit
) {
    var keyDraft by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    var customModelDraft by remember(selectedModel) { mutableStateOf(selectedModel) }

    val statusColor = statusDotColor(status.state)

    ApiCard(
        title = if (isActive) "${provider.displayName} (Active)" else provider.displayName,
        accentBorder = if (isActive) JarvisColors.HoloCyan.copy(alpha = 0.65f) else JarvisColors.BorderHairline
    ) {
        // Key source + masked preview
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.Key, contentDescription = null, tint = JarvisColors.ArcGlow, modifier = Modifier.size(16.dp))
                Text(keySourceNote, color = JarvisColors.TextSecondary, style = MaterialTheme.typography.labelSmall)
            }
            if (maskedKey.isNotBlank()) {
                Text(
                    text = maskedKey,
                    color = JarvisColors.HoloCyan,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // API Key Input with Show/Hide toggle
        OutlinedTextField(
            value = keyDraft,
            onValueChange = { keyDraft = it },
            label = { Text(if (hasStoredKey) "Enter new key to update" else "Enter ${provider.displayName} API key") },
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { showKey = !showKey }) {
                    Icon(
                        imageVector = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (showKey) "Hide API key" else "Show API key",
                        tint = JarvisColors.ArcGlow
                    )
                }
            },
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

        // Save / Delete / Test buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    if (keyDraft.isNotBlank()) {
                        onSaveKey(keyDraft)
                        keyDraft = ""
                        showKey = false
                    }
                },
                enabled = keyDraft.isNotBlank(),
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(
                    containerColor = JarvisColors.HoloCyan,
                    contentColor = JarvisColors.DeepBlack
                )
            ) {
                Text(if (hasStoredKey) "Update" else "Save")
            }

            OutlinedButton(
                onClick = onTestConnection,
                enabled = status.state != ConnectionState.TESTING && hasStoredKey,
                modifier = Modifier.weight(1f)
            ) {
                if (status.state == ConnectionState.TESTING) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = JarvisColors.HoloCyan)
                } else {
                    Icon(Icons.Rounded.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(" Test", maxLines = 1)
                }
            }

            if (hasStoredKey) {
                IconButton(onClick = onDeleteKey) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete API key", tint = JarvisColors.AlertCoral)
                }
            }
        }

        // Connection Status Banner
        Spacer(modifier = Modifier.height(8.dp))
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = statusColor.copy(alpha = 0.12f),
            border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (status.state == ConnectionState.CONNECTED) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = statusColor, modifier = Modifier.size(16.dp))
                } else {
                    Box(modifier = Modifier.size(8.dp).background(statusColor, CircleShape))
                }
                Text(
                    text = status.message,
                    color = statusColor,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }

        // Model Picker Chips
        Spacer(modifier = Modifier.height(12.dp))
        Text("Model Selection", color = JarvisColors.ArcGlow, style = MaterialTheme.typography.labelSmall)
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            availableModels.take(10).forEach { model ->
                FilterChip(
                    selected = selectedModel == model,
                    onClick = { onSelectModel(model) },
                    label = { Text(model, maxLines = 1) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = JarvisColors.CoreBlue.copy(alpha = 0.3f),
                        selectedLabelColor = JarvisColors.HoloCyan,
                        labelColor = JarvisColors.TextSecondary
                    )
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = customModelDraft,
                onValueChange = { customModelDraft = it },
                label = { Text("Custom model ID") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = JarvisColors.HoloCyan,
                    unfocusedBorderColor = JarvisColors.BorderHairline,
                    focusedTextColor = JarvisColors.TextPrimary,
                    unfocusedTextColor = JarvisColors.TextPrimary
                )
            )
            OutlinedButton(
                onClick = { if (customModelDraft.isNotBlank()) onSelectModel(customModelDraft.trim()) }
            ) {
                Text("Use")
            }
        }
    }
}

private fun statusDotColor(state: ConnectionState): Color = when (state) {
    ConnectionState.CONNECTED -> JarvisColors.EmeraldGlow
    ConnectionState.TESTING -> JarvisColors.HoloCyan
    ConnectionState.QUOTA_EXCEEDED,
    ConnectionState.BILLING_ERROR -> JarvisColors.AmberWarn
    ConnectionState.INVALID_KEY,
    ConnectionState.ERROR -> JarvisColors.AlertCoral
    ConnectionState.NOT_TESTED -> JarvisColors.TextSecondary
}

@Composable
private fun ApiCard(
    title: String,
    accentBorder: Color = JarvisColors.BorderHairline,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = JarvisColors.ElevatedNavy,
        border = BorderStroke(1.dp, accentBorder)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = JarvisColors.HoloCyan)
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}
