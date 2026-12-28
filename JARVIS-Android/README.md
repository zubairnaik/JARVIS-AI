# JARVIS 2.0 Android Application (Kotlin + Jetpack Compose)

A full-featured native Android personal AI agent built with **Kotlin**, **Jetpack Compose**, **Material 3**, **Google Gemini 3 API (streaming + function calling + Google Search grounding)**, **Android SpeechRecognizer & TextToSpeech**, **Foreground Wake-Word Service**, **Android Accessibility Service**, **Spotify Web API (OAuth 2.0 PKCE)**, **WhatsApp deep links**, **AlarmManager Reminders**, **Daily Tasks**, **Open-Meteo Weather**, and **Consent-Based Memory**.

## Setup in Android Studio

1. Open the `JARVIS-Android/` directory in **Android Studio Ladybug (or newer)**.
2. Copy `local.properties.example` to `local.properties` inside `JARVIS-Android/`.
3. Add your Android SDK path (`sdk.dir=...`), Gemini API key, and optional Spotify Client ID:
   ```properties
   GEMINI_API_KEY=your_api_key_here
   SPOTIFY_CLIENT_ID=optional_spotify_client_id
   ```
   You can also configure or override both keys at runtime in **Settings → Secure API Keys** (encrypted with Android Keystore via `EncryptedSharedPreferences`).
4. For Spotify OAuth 2.0 PKCE, register this exact redirect URI in your Spotify Developer Dashboard:
   ```
   jarvis-spotify://callback
   ```
5. Run on an Android 8.0+ (API 26+) device or emulator with Google Speech Services enabled.

## Architecture & Modules

- **AI Brain & Verified Tool Loop** (`data/GeminiRepository.kt`, `ai/ToolDeclarations.kt`, `ai/ToolExecutor.kt`): SSE streaming with `gemini-3.8-flash`, `google_search` grounding with citation chips, multi-turn function calling preserving Gemini 3 `thoughtSignature` and `functionCall.id`, and strict truthful status reporting (`SUCCEEDED`, `AWAITING_CONFIRMATION`, `OPENED_APP_AWAITING_USER`, `PERMISSION_REQUIRED`, `UNSUPPORTED`, `FAILED`).
- **Voice & Wake Word** (`voice/VoiceManager.kt`, `voice/WakeWordService.kt`, `voice/WakePhraseMatcher.kt`): Bilingual English/Hindi (`en-IN` / `hi-IN`) STT & TTS with natural voice selection, plus a foreground microphone wake-word service supporting `"Hey Jarvis"`, `"हे जार्विस"`, or custom phrases.
- **Phone Automation & Accessibility** (`automation/PhoneController.kt`, `automation/JarvisAccessibilityService.kt`): Dynamic app launching, honest App Info / Home flow when asked to close apps, global navigation actions (`HOME`, `BACK`, `RECENTS`, `NOTIFICATIONS`, `LOCK_SCREEN`, `SCREENSHOT`), volume, flashlight, brightness, Clock alarms/timers, and modern Android Settings panels.
- **Spotify Web API** (`integrations/spotify/`): Compliant Authorization Code Flow with PKCE, encrypted token storage + auto-refresh, track/artist search, playlist creation, adding tracks, and playback controls where account permissions and active device allow.
- **WhatsApp Integration** (`integrations/whatsapp/`): Contact lookup (`READ_CONTACTS`), draft composition, editable **Confirmation Dialog** before opening any chat, and optional Accessibility Send assist (OFF by default, reports `"sent"` only when the Send button click is verified).
- **Smart Features** (`data/local/JarvisLocalStore.kt`, `reminders/`, `weather/`): `AlarmManager` reminders with Snooze/Done notifications & reboot rescheduling, priority daily tasks, free Open-Meteo weather updates, and explicit-consent personal memory.
- **Security** (`core/security/SecureCredentialStore.kt`): Android Keystore `MasterKey` + `EncryptedSharedPreferences`.
- **Futuristic UI** (`ui/components/JarvisCore.kt`, `ui/screens/`): Bottom navigation across **Core**, **Tasks**, **Hub**, and **Settings** with reactive animated orb, waveform ripples, action status badges, citation chips, and confirmation modals.

## Platform Notes & Honest Limitations

- **Wake Word Mode**: Built-in foreground `SpeechRecognizer` mode requires zero paid SDK keys and works with Google Speech Services, using more battery than dedicated hardware/DSP wake-word engines.
- **Force-Closing Apps & Radio Toggles**: Android prohibits third-party apps from silently force-stopping other apps or toggling Wi-Fi/Bluetooth/Airplane mode in the background on Android 10+. JARVIS truthfully opens App Info or the appropriate Settings Panel instead.
- **Spotify Playback Control**: Spotify Web API playback endpoints typically require Spotify Premium and an active device; errors are surfaced honestly rather than masked.

## Build & Test

```bash
cd JARVIS-Android
gradle testDebugUnitTest assembleDebug
```
