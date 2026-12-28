package com.jarvis.assistant.voice

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.jarvis.assistant.MainActivity
import com.jarvis.assistant.R
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Foreground microphone service providing continuous wake-word detection
 * using Android SpeechRecognizer (no external paid DSP SDK key required).
 *
 * Automatically pauses when the UI mic or TTS is active so it does not self-trigger.
 */
class WakeWordService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var isPausedExternally = false
    private var activeLocale = "en-IN"
    private var activeWakePhrase = "hey jarvis"
    private var lastTriggerMillis = 0L
    private var consecutiveErrors = 0
    private var isDestroyedFlag = false

    private val restartRunnable = Runnable { startListeningCycle() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                if (!_isRunning.value) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                isPausedExternally = true
                handler.removeCallbacks(restartRunnable)
                destroyRecognizer()
                _lastStatus.value = "Paused during active voice/TTS"
                return START_STICKY
            }
            ACTION_RESUME -> {
                if (!_isRunning.value) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                isPausedExternally = false
                scheduleRestart(500L)
                return START_STICKY
            }
            ACTION_UPDATE_CONFIG -> {
                intent.getStringExtra(EXTRA_LOCALE)?.let { activeLocale = it }
                intent.getStringExtra(EXTRA_WAKE_PHRASE)?.let { activeWakePhrase = it }
                if (!_isRunning.value) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(NOTIFICATION_ID, buildNotification())
                return START_STICKY
            }
            else -> {
                intent?.getStringExtra(EXTRA_LOCALE)?.let { activeLocale = it }
                intent?.getStringExtra(EXTRA_WAKE_PHRASE)?.let { activeWakePhrase = it }
            }
        }

        if (!hasAudioPermission()) {
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        _isRunning.value = true
        scheduleRestart(300L)
        return START_STICKY
    }

    private fun startListeningCycle() {
        if (isDestroyedFlag || isPausedExternally || !hasAudioPermission()) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            _lastStatus.value = "Speech service unavailable"
            scheduleRestart(10_000L)
            return
        }

        destroyRecognizer()
        val sr = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _lastStatus.value = "Listening for \"$activeWakePhrase\"..."
                }

                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}

                override fun onError(error: Int) {
                    consecutiveErrors++
                    val delayMs = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                            consecutiveErrors = 0
                            650L
                        }
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                            stopSelf()
                            return
                        }
                        else -> (1_500L * consecutiveErrors.coerceAtMost(4))
                    }
                    scheduleRestart(delayMs)
                }

                override fun onResults(results: Bundle?) {
                    consecutiveErrors = 0
                    val text = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    handleTranscript(text, isFinal = true)
                    scheduleRestart(750L)
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val text = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    handleTranscript(text, isFinal = false)
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
        recognizer = sr

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, activeLocale)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        runCatching { sr.startListening(intent) }
            .onFailure { scheduleRestart(3_000L) }
    }

    private fun handleTranscript(text: String, isFinal: Boolean) {
        if (text.isBlank()) return
        val match = WakePhraseMatcher.match(text, activeWakePhrase)
        if (!match.matched) return

        // Avoid firing twice on partial + final of the exact same utterance
        val now = System.currentTimeMillis()
        if (now - lastTriggerMillis < 2_500L) return

        // If partial matches just the wake phrase, wait briefly for final trailing command
        if (!isFinal && match.trailingCommand.isBlank()) return

        lastTriggerMillis = now
        _lastStatus.value = "Wake phrase detected"
        _wakeEvents.tryEmit(match.trailingCommand)

        // Bring app to front when user speaks the wake phrase
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_WAKE_COMMAND, match.trailingCommand)
            putExtra(EXTRA_FROM_WAKE_WORD, true)
        }
        runCatching { startActivity(launchIntent) }
    }

    private fun scheduleRestart(delayMs: Long) {
        if (isDestroyedFlag || isPausedExternally) return
        handler.removeCallbacks(restartRunnable)
        handler.postDelayed(restartRunnable, delayMs)
    }

    private fun destroyRecognizer() {
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    private fun hasAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun ensureChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.wake_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.wake_channel_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, WakeWordService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPi = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("JARVIS 2.0 Wake Word Active")
            .setContentText("Say \"$activeWakePhrase\" to activate")
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openPi)
            .addAction(0, "Stop", stopPi)
            .build()
    }

    override fun onDestroy() {
        isDestroyedFlag = true
        handler.removeCallbacks(restartRunnable)
        destroyRecognizer()
        _isRunning.value = false
        _lastStatus.value = "Stopped"
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "jarvis_wake_word"
        private const val NOTIFICATION_ID = 2001

        const val ACTION_START = "com.jarvis.assistant.WAKE_START"
        const val ACTION_STOP = "com.jarvis.assistant.WAKE_STOP"
        const val ACTION_PAUSE = "com.jarvis.assistant.WAKE_PAUSE"
        const val ACTION_RESUME = "com.jarvis.assistant.WAKE_RESUME"
        const val ACTION_UPDATE_CONFIG = "com.jarvis.assistant.WAKE_UPDATE"

        const val EXTRA_LOCALE = "extra_locale"
        const val EXTRA_WAKE_PHRASE = "extra_wake_phrase"
        const val EXTRA_WAKE_COMMAND = "extra_wake_command"
        const val EXTRA_FROM_WAKE_WORD = "extra_from_wake_word"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _lastStatus = MutableStateFlow("Stopped")
        val lastStatus: StateFlow<String> = _lastStatus.asStateFlow()

        private val _wakeEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
        val wakeEvents: SharedFlow<String> = _wakeEvents.asSharedFlow()

        fun start(context: Context, locale: String, wakePhrase: String) {
            val intent = Intent(context, WakeWordService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_LOCALE, locale)
                putExtra(EXTRA_WAKE_PHRASE, wakePhrase)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WakeWordService::class.java))
        }

        fun pause(context: Context) {
            if (!_isRunning.value) return
            val intent = Intent(context, WakeWordService::class.java).apply { action = ACTION_PAUSE }
            runCatching { context.startService(intent) }
        }

        fun resume(context: Context) {
            if (!_isRunning.value) return
            val intent = Intent(context, WakeWordService::class.java).apply { action = ACTION_RESUME }
            runCatching { context.startService(intent) }
        }

        fun updateConfig(context: Context, locale: String, wakePhrase: String) {
            if (!_isRunning.value) return
            val intent = Intent(context, WakeWordService::class.java).apply {
                action = ACTION_UPDATE_CONFIG
                putExtra(EXTRA_LOCALE, locale)
                putExtra(EXTRA_WAKE_PHRASE, wakePhrase)
            }
            runCatching { context.startService(intent) }
        }
    }
}
