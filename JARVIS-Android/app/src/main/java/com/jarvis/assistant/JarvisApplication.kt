package com.jarvis.assistant

import android.app.Application
import com.jarvis.assistant.ai.ApiConnectionTester
import com.jarvis.assistant.ai.OpenAiRepository
import com.jarvis.assistant.ai.ToolExecutor
import com.jarvis.assistant.automation.PhoneController
import com.jarvis.assistant.core.security.SecureCredentialStore
import com.jarvis.assistant.data.GeminiRepository
import com.jarvis.assistant.data.SettingsStore
import com.jarvis.assistant.data.local.JarvisLocalStore
import com.jarvis.assistant.integrations.spotify.SpotifyAuthManager
import com.jarvis.assistant.integrations.spotify.SpotifyRepository
import com.jarvis.assistant.integrations.whatsapp.WhatsAppController
import com.jarvis.assistant.reminders.ReminderScheduler
import com.jarvis.assistant.weather.WeatherRepository

class JarvisApplication : Application() {

    lateinit var credentialStore: SecureCredentialStore
        private set
    lateinit var settingsStore: SettingsStore
        private set
    lateinit var localStore: JarvisLocalStore
        private set
    lateinit var phoneController: PhoneController
        private set
    lateinit var spotifyAuthManager: SpotifyAuthManager
        private set
    lateinit var spotifyRepository: SpotifyRepository
        private set
    lateinit var whatsAppController: WhatsAppController
        private set
    lateinit var reminderScheduler: ReminderScheduler
        private set
    lateinit var weatherRepository: WeatherRepository
        private set
    lateinit var toolExecutor: ToolExecutor
        private set
    lateinit var geminiRepository: GeminiRepository
        private set
    lateinit var openAiRepository: OpenAiRepository
        private set
    lateinit var apiConnectionTester: ApiConnectionTester
        private set

    override fun onCreate() {
        super.onCreate()
        credentialStore = SecureCredentialStore(this)
        settingsStore = SettingsStore(this)
        localStore = JarvisLocalStore(this)
        phoneController = PhoneController(this)
        spotifyAuthManager = SpotifyAuthManager(this, credentialStore)
        spotifyRepository = SpotifyRepository(spotifyAuthManager)
        whatsAppController = WhatsAppController(this)
        reminderScheduler = ReminderScheduler(this).also { it.ensureNotificationChannel() }
        weatherRepository = WeatherRepository(this)
        toolExecutor = ToolExecutor(
            phoneController = phoneController,
            spotifyRepository = spotifyRepository,
            whatsAppController = whatsAppController,
            localStore = localStore,
            reminderScheduler = reminderScheduler,
            weatherRepository = weatherRepository
        )
        geminiRepository = GeminiRepository(
            credentialStore = credentialStore,
            toolExecutor = toolExecutor
        )
        openAiRepository = OpenAiRepository(
            credentialStore = credentialStore,
            toolExecutor = toolExecutor
        )
        apiConnectionTester = ApiConnectionTester()
    }
}
