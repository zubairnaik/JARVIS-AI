package com.jarvis.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.content.ContextCompat
import com.jarvis.assistant.ui.components.ConfirmationDialog
import com.jarvis.assistant.ui.screens.ApiSettingsScreen
import com.jarvis.assistant.ui.screens.DashboardScreen
import com.jarvis.assistant.ui.screens.HubScreen
import com.jarvis.assistant.ui.screens.SettingsScreen
import com.jarvis.assistant.ui.screens.TasksRemindersScreen
import com.jarvis.assistant.ui.theme.JarvisColors
import com.jarvis.assistant.ui.theme.JarvisTheme
import com.jarvis.assistant.viewmodel.JarvisViewModel
import com.jarvis.assistant.voice.WakeWordService

private enum class JarvisTab(val label: String, val icon: ImageVector) {
    CORE("Core", Icons.Rounded.AutoAwesome),
    TASKS("Tasks", Icons.Rounded.Checklist),
    HUB("Hub", Icons.Rounded.Hub),
    SETTINGS("Settings", Icons.Rounded.Settings)
}

class MainActivity : ComponentActivity() {

    private val viewModel: JarvisViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            JarvisTheme {
                val uiState by viewModel.uiState.collectAsState()
                var currentTab by remember { mutableStateOf(JarvisTab.CORE) }
                var showApiSettings by remember { mutableStateOf(false) }

                var hasMicPermission by remember { mutableStateOf(isGranted(Manifest.permission.RECORD_AUDIO)) }
                var hasNotificationPermission by remember {
                    mutableStateOf(
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            isGranted(Manifest.permission.POST_NOTIFICATIONS)
                        } else true
                    )
                }
                var hasContactsPermission by remember { mutableStateOf(isGranted(Manifest.permission.READ_CONTACTS)) }
                var hasCallPermission by remember { mutableStateOf(isGranted(Manifest.permission.CALL_PHONE)) }
                var hasLocationPermission by remember { mutableStateOf(isGranted(Manifest.permission.ACCESS_COARSE_LOCATION)) }

                val micLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    hasMicPermission = granted
                    if (granted) viewModel.toggleListening()
                }
                val notifLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { hasNotificationPermission = it }
                val contactsLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { hasContactsPermission = it }
                val callLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { hasCallPermission = it }
                val locationLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { hasLocationPermission = it }

                if (showApiSettings) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .imePadding()
                    ) {
                        ApiSettingsScreen(
                            state = uiState,
                            initialSpotifyClientId = viewModel.getSpotifyClientId(),
                            onSelectProvider = viewModel::selectAiProvider,
                            onSaveApiKey = viewModel::saveApiKey,
                            onDeleteApiKey = viewModel::deleteApiKey,
                            onTestConnection = { provider, draft -> viewModel.testApiConnection(provider, draft) },
                            onSelectModel = viewModel::selectModel,
                            onToggleGeminiWebSearch = { enabled ->
                                viewModel.updateSettings { it.copy(geminiWebSearchEnabled = enabled) }
                            },
                            onToggleActionTools = { enabled ->
                                viewModel.updateSettings { it.copy(actionToolsEnabled = enabled) }
                            },
                            onSaveSpotifyClientId = viewModel::saveSpotifyClientId,
                            onBack = { showApiSettings = false }
                        )
                    }
                } else {
                    Scaffold(
                        modifier = Modifier
                            .fillMaxSize()
                            .imePadding(),
                        containerColor = JarvisColors.DeepBlack,
                        bottomBar = {
                            NavigationBar(
                                containerColor = JarvisColors.DarkNavy,
                                contentColor = JarvisColors.TextPrimary
                            ) {
                                JarvisTab.entries.forEach { tab ->
                                    NavigationBarItem(
                                        selected = currentTab == tab,
                                        onClick = { currentTab = tab },
                                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                                        label = { Text(tab.label) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = JarvisColors.HoloCyan,
                                            selectedTextColor = JarvisColors.HoloCyan,
                                            indicatorColor = JarvisColors.CoreBlue.copy(alpha = 0.22f),
                                            unselectedIconColor = JarvisColors.TextSecondary,
                                            unselectedTextColor = JarvisColors.TextSecondary
                                        )
                                    )
                                }
                            }
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            when (currentTab) {
                                JarvisTab.CORE -> DashboardScreen(
                                    state = uiState,
                                    onInputChanged = viewModel::onInputChanged,
                                    onSendClick = { viewModel.sendMessage() },
                                    onQuickPromptClick = { prompt -> viewModel.sendMessage(prompt) },
                                    onMicClick = {
                                        if (hasMicPermission) {
                                            viewModel.toggleListening()
                                        } else {
                                            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    },
                                    onStopSpeakingClick = viewModel::stopSpeaking,
                                    onClearChatClick = viewModel::clearConversation,
                                    onOpenApiSettingsClick = { showApiSettings = true },
                                    onDismissError = viewModel::clearError,
                                    onDismissBanner = viewModel::clearBanner
                                )

                                JarvisTab.TASKS -> TasksRemindersScreen(
                                    tasks = uiState.tasks,
                                    reminders = uiState.reminders,
                                    onAddTask = { title, priority -> viewModel.addTask(title, priority = priority) },
                                    onToggleTask = viewModel::toggleTask,
                                    onDeleteTask = viewModel::deleteTask,
                                    onAddReminder = { title, at -> viewModel.addReminder(title, triggerAtMillis = at) },
                                    onMarkReminderDone = viewModel::markReminderDone,
                                    onDeleteReminder = viewModel::deleteReminder
                                )

                                JarvisTab.HUB -> HubScreen(
                                    state = uiState,
                                    onConnectSpotify = { viewModel.startSpotifyAuth(this@MainActivity) },
                                    onDisconnectSpotify = viewModel::disconnectSpotify,
                                    onRefreshSpotify = viewModel::refreshSpotifyState,
                                    onSpotifySearch = viewModel::searchSpotify,
                                    onSpotifyPlayInApp = viewModel::playInSpotifyApp,
                                    onSendMediaCommand = viewModel::sendMediaCommand,
                                    onSpotifyControl = viewModel::spotifyControl,
                                    onCreatePlaylist = viewModel::createSpotifyPlaylist,
                                    onAddTrackToPlaylist = viewModel::addTrackToPlaylist,
                                    onWhatsAppCompose = viewModel::requestWhatsAppCompose,
                                    onFetchWeather = viewModel::fetchWeather,
                                    onToggleFlashlight = viewModel::toggleFlashlight,
                                    onAdjustVolume = viewModel::adjustVolume,
                                    onOpenSettingsPanel = viewModel::openSettingsPanel,
                                    onOpenAccessibilitySettings = viewModel::openAccessibilitySettings,
                                    onDeleteMemory = viewModel::deleteMemory,
                                    onClearMemories = viewModel::clearAllMemories,
                                    onClearCommandHistory = viewModel::clearCommandHistory
                                )

                                JarvisTab.SETTINGS -> SettingsScreen(
                                    settings = uiState.settings,
                                    activeProvider = uiState.activeProvider,
                                    activeModelName = uiState.activeModelName,
                                    hasActiveKey = uiState.hasActiveProviderKey,
                                    hasMicPermission = hasMicPermission,
                                    hasNotificationPermission = hasNotificationPermission,
                                    hasContactsPermission = hasContactsPermission,
                                    hasCallPermission = hasCallPermission,
                                    hasLocationPermission = hasLocationPermission,
                                    batteryUnrestricted = uiState.batteryUnrestricted,
                                    wakeWordRunning = uiState.wakeWordRunning,
                                    wakeWordStatus = uiState.wakeWordStatus,
                                    accessibilityConnected = uiState.accessibilityConnected,
                                    onOpenApiSettings = { showApiSettings = true },
                                    onRequestMicPermission = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                                    onRequestNotificationPermission = {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                    },
                                    onRequestContactsPermission = { contactsLauncher.launch(Manifest.permission.READ_CONTACTS) },
                                    onRequestCallPermission = { callLauncher.launch(Manifest.permission.CALL_PHONE) },
                                    onRequestLocationPermission = { locationLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION) },
                                    onOpenBatterySettings = viewModel::openBatteryOptimizationSettings,
                                    onOpenAccessibilitySettings = viewModel::openAccessibilitySettings,
                                    onToggleWakeWord = { enabled ->
                                        if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission) {
                                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                        viewModel.setWakeWordEnabled(enabled, hasMicPermission)
                                    },
                                    onUpdateSettings = viewModel::updateSettings,
                                    onClearHistory = viewModel::clearConversation
                                )
                            }
                        }
                    }
                }

                uiState.activeConfirmation?.let { confirmation ->
                    ConfirmationDialog(
                        confirmation = confirmation,
                        whatsAppAutoSendEnabled = uiState.settings.whatsAppAutoSendWithAccessibility,
                        accessibilityConnected = uiState.accessibilityConnected,
                        onConfirm = { edited -> viewModel.confirmPendingAction(edited) },
                        onCancel = viewModel::cancelPendingAction
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val data = intent.data
        if (data != null && data.scheme == "jarvis-spotify" && data.host == "callback") {
            viewModel.handleSpotifyRedirect(data)
            intent.data = null
            return
        }
        if (intent.getBooleanExtra(WakeWordService.EXTRA_FROM_WAKE_WORD, false)) {
            val command = intent.getStringExtra(WakeWordService.EXTRA_WAKE_COMMAND).orEmpty()
            intent.removeExtra(WakeWordService.EXTRA_FROM_WAKE_WORD)
            intent.removeExtra(WakeWordService.EXTRA_WAKE_COMMAND)
            viewModel.handleWakeWordCommand(command)
        }
    }

    private fun isGranted(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    }
}
