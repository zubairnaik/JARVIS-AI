package com.jarvis.assistant.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.data.ChatMessage
import com.jarvis.assistant.data.MessageRole
import com.jarvis.assistant.data.model.ActionExecutionRecord
import com.jarvis.assistant.data.model.ActionStatus
import com.jarvis.assistant.data.model.ConnectionState
import com.jarvis.assistant.ui.components.JarvisCore
import com.jarvis.assistant.ui.components.VoiceWaveform
import com.jarvis.assistant.ui.theme.JarvisColors
import com.jarvis.assistant.viewmodel.JarvisUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
    state: JarvisUiState,
    onInputChanged: (String) -> Unit,
    onSendClick: () -> Unit,
    onQuickPromptClick: (String) -> Unit,
    onMicClick: () -> Unit,
    onStopSpeakingClick: () -> Unit,
    onClearChatClick: () -> Unit,
    onOpenApiSettingsClick: () -> Unit,
    onDismissError: () -> Unit,
    onDismissBanner: () -> Unit
) {
    val listState = rememberLazyListState()

    LaunchedEffect(state.messages.size, state.messages.lastOrNull()?.text, state.messages.lastOrNull()?.actions?.size) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    val providerDotColor = when {
        state.activeProviderStatus.state == ConnectionState.CONNECTED -> JarvisColors.EmeraldGlow
        state.activeProviderStatus.state == ConnectionState.QUOTA_EXCEEDED ||
            state.activeProviderStatus.state == ConnectionState.BILLING_ERROR -> JarvisColors.AmberWarn
        state.activeProviderStatus.state == ConnectionState.INVALID_KEY ||
            state.activeProviderStatus.state == ConnectionState.ERROR -> JarvisColors.AlertCoral
        state.hasActiveProviderKey -> JarvisColors.HoloCyan
        else -> JarvisColors.AlertCoral
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        JarvisColors.DeepBlack,
                        JarvisColors.DarkNavy,
                        JarvisColors.DeepBlack
                    )
                )
            )
    ) {
        // Header with Clock, Provider Pill, and Gear Icon
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "JARVIS 2.0",
                        style = MaterialTheme.typography.titleMedium,
                        color = JarvisColors.TextPrimary,
                        letterSpacing = 1.5.sp
                    )
                    if (state.wakeWordRunning) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = JarvisColors.EmeraldGlow.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, JarvisColors.EmeraldGlow.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = JarvisColors.EmeraldGlow,
                                    modifier = Modifier.size(11.dp)
                                )
                                Text(
                                    text = "WAKE",
                                    color = JarvisColors.EmeraldGlow,
                                    fontSize = 9.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
                Text(
                    text = "${state.formattedTime} · ${state.formattedDate}",
                    style = MaterialTheme.typography.labelSmall,
                    color = JarvisColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                // Connected Provider Status Pill (tap opens API Settings Dashboard)
                Surface(
                    onClick = onOpenApiSettingsClick,
                    shape = RoundedCornerShape(10.dp),
                    color = JarvisColors.ElevatedNavy,
                    border = BorderStroke(1.dp, providerDotColor.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .background(providerDotColor, CircleShape)
                        )
                        Text(
                            text = if (state.hasActiveProviderKey) {
                                "${state.activeProvider.name} · ${state.activeModelName}"
                            } else {
                                "${state.activeProvider.name} · Add API Key"
                            },
                            color = JarvisColors.ArcGlow,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.isSpeaking) {
                    IconButton(onClick = onStopSpeakingClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.VolumeOff,
                            contentDescription = "Stop voice output",
                            tint = JarvisColors.EmeraldGlow
                        )
                    }
                }
                IconButton(
                    onClick = onClearChatClick,
                    enabled = state.messages.isNotEmpty()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteSweep,
                        contentDescription = "Clear conversation",
                        tint = if (state.messages.isNotEmpty()) {
                            JarvisColors.TextSecondary
                        } else {
                            JarvisColors.TextSecondary.copy(alpha = 0.35f)
                        }
                    )
                }
                // Dedicated Gear Icon -> API Settings Dashboard
                IconButton(onClick = onOpenApiSettingsClick) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Open API Settings",
                        tint = JarvisColors.HoloCyan
                    )
                }
            }
        }

        // Animated AI Core + Real-Time Voice Waveform
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            JarvisCore(
                coreState = state.coreState,
                audioLevel = state.audioLevel,
                size = if (state.messages.isEmpty()) 178.dp else 118.dp
            )
            Spacer(modifier = Modifier.height(4.dp))
            VoiceWaveform(
                coreState = state.coreState,
                audioLevel = state.audioLevel,
                modifier = Modifier.padding(horizontal = 12.dp)
            )
            if (state.isListening) {
                Text(
                    text = "Listening... speak in English or Hindi",
                    color = JarvisColors.HoloCyan,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }

        // Status / Error banners
        AnimatedVisibility(visible = state.errorMessage != null) {
            NoticeBanner(
                text = state.errorMessage.orEmpty(),
                isError = true,
                onDismiss = onDismissError
            )
        }
        AnimatedVisibility(visible = state.statusBanner != null && state.errorMessage == null) {
            NoticeBanner(
                text = state.statusBanner.orEmpty(),
                isError = false,
                onDismiss = onDismissBanner
            )
        }

        // Chat Stream
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.messages.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = if (state.hasActiveProviderKey) {
                                "Try a voice command or tap a quick action below."
                            } else {
                                "Tap the gear icon (top right) to configure your Gemini or OpenAI API key."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = JarvisColors.TextSecondary
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            QuickPromptChip("Open YouTube") { onQuickPromptClick("Open YouTube.") }
                            QuickPromptChip("Flashlight ON") { onQuickPromptClick("Turn on flashlight.") }
                            QuickPromptChip("Play Kashmiri songs") { onQuickPromptClick("Open Spotify and play Kashmiri songs.") }
                            QuickPromptChip("Alarm 7 AM") { onQuickPromptClick("Set an alarm for 7 AM.") }
                            QuickPromptChip("Weather") { onQuickPromptClick("What is the weather today?") }
                            QuickPromptChip("Aaj ka plan?") { onQuickPromptClick("Aaj ka schedule kaise plan karein?") }
                        }
                    }
                }
            } else {
                items(state.messages, key = { it.id }) { msg ->
                    MessageBubble(
                        message = msg,
                        isStreaming = msg.id == state.streamingMessageId
                    )
                }
            }
        }

        // Thumb-Zone Input & Mic Dock
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = JarvisColors.DarkNavy.copy(alpha = 0.94f)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, JarvisColors.BorderHairline)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledIconButton(
                    onClick = onMicClick,
                    modifier = Modifier.size(48.dp),
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (state.isListening) {
                            JarvisColors.AlertCoral
                        } else {
                            JarvisColors.CoreBlue
                        },
                        contentColor = JarvisColors.DeepBlack
                    )
                ) {
                    Icon(
                        imageVector = if (state.isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = if (state.isListening) "Stop listening" else "Start voice input"
                    )
                }

                OutlinedTextField(
                    value = state.inputText,
                    onValueChange = onInputChanged,
                    modifier = Modifier.weight(1f),
                    placeholder = {
                        Text(
                            text = if (state.isListening) "Listening..." else "Command or message JARVIS...",
                            color = JarvisColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { onSendClick() }),
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = JarvisColors.HoloCyan,
                        unfocusedBorderColor = JarvisColors.BorderHairline,
                        focusedTextColor = JarvisColors.TextPrimary,
                        unfocusedTextColor = JarvisColors.TextPrimary,
                        focusedContainerColor = JarvisColors.DeepBlack.copy(alpha = 0.65f),
                        unfocusedContainerColor = JarvisColors.DeepBlack.copy(alpha = 0.65f)
                    )
                )

                FilledIconButton(
                    onClick = onSendClick,
                    enabled = state.inputText.isNotBlank() && !state.isThinking,
                    modifier = Modifier.size(48.dp),
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = JarvisColors.HoloCyan,
                        contentColor = JarvisColors.DeepBlack,
                        disabledContainerColor = JarvisColors.ElevatedNavy,
                        disabledContentColor = JarvisColors.TextSecondary
                    )
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Send message"
                    )
                }
            }
        }
    }
}

@Composable
private fun NoticeBanner(
    text: String,
    isError: Boolean,
    onDismiss: () -> Unit
) {
    val accent = if (isError) JarvisColors.AlertCoral else JarvisColors.EmeraldGlow
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        color = JarvisColors.ElevatedNavy,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = text,
                color = accent,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onDismiss) {
                Text("Dismiss", color = JarvisColors.TextPrimary)
            }
        }
    }
}

@Composable
private fun QuickPromptChip(
    label: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = JarvisColors.ElevatedNavy,
        border = BorderStroke(1.dp, JarvisColors.BorderHairline)
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            color = JarvisColors.ArcGlow,
            style = MaterialTheme.typography.bodyMedium,
            fontSize = 13.sp
        )
    }
}

@Composable
private fun MessageBubble(
    message: ChatMessage,
    isStreaming: Boolean
) {
    val isUser = message.role == MessageRole.USER
    val timeText = SimpleDateFormat("HH:mm", Locale.getDefault())
        .format(Date(message.timestampMillis))
    val uriHandler = LocalUriHandler.current

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 330.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(
                    if (isUser) JarvisColors.CoreBlue.copy(alpha = 0.20f)
                    else JarvisColors.ElevatedNavy
                )
                .border(
                    width = 1.dp,
                    color = if (isUser) JarvisColors.HoloCyan.copy(alpha = 0.42f)
                    else JarvisColors.BorderHairline,
                    shape = RoundedCornerShape(18.dp)
                )
                .padding(horizontal = 14.dp, vertical = 11.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (isUser) "You" else "JARVIS",
                    color = if (isUser) JarvisColors.ArcGlow else JarvisColors.HoloCyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = timeText,
                    color = JarvisColors.TextSecondary,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            if (message.actions.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    message.actions.forEach { action ->
                        ActionStatusChip(action)
                    }
                }
            }

            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = if (isStreaming && message.text.isEmpty()) "Thinking..." else message.text + if (isStreaming) " ▌" else "",
                color = JarvisColors.TextPrimary,
                style = MaterialTheme.typography.bodyMedium
            )

            if (message.sources.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    message.sources.take(4).forEach { src ->
                        Surface(
                            onClick = { runCatching { uriHandler.openUri(src.url) } },
                            shape = RoundedCornerShape(8.dp),
                            color = JarvisColors.DeepBlack.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, JarvisColors.BorderHairline)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = src.title.take(26),
                                    color = JarvisColors.ArcGlow,
                                    fontSize = 10.sp,
                                    maxLines = 1
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = null,
                                    tint = JarvisColors.ArcGlow,
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionStatusChip(record: ActionExecutionRecord) {
    val (color, icon) = when (record.status) {
        ActionStatus.SUCCEEDED -> JarvisColors.EmeraldGlow to Icons.Rounded.CheckCircle
        ActionStatus.AWAITING_CONFIRMATION,
        ActionStatus.OPENED_APP_AWAITING_USER -> JarvisColors.AmberWarn to Icons.Rounded.HourglassTop
        ActionStatus.PERMISSION_REQUIRED,
        ActionStatus.UNSUPPORTED,
        ActionStatus.FAILED -> JarvisColors.AlertCoral to Icons.Rounded.ErrorOutline
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = color.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = record.label,
                color = color,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
