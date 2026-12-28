package com.jarvis.assistant.automation

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.Settings
import com.jarvis.assistant.data.model.ActionStatus
import com.jarvis.assistant.data.model.InstalledAppInfo
import com.jarvis.assistant.data.model.ToolActionResult
import org.json.JSONObject

class PhoneController(private val context: Context) {

    private val knownAliases: Map<String, List<String>> = mapOf(
        "youtube" to listOf("com.google.android.youtube"),
        "spotify" to listOf("com.spotify.music"),
        "whatsapp" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "whatsapp business" to listOf("com.whatsapp.w4b"),
        "maps" to listOf("com.google.android.apps.maps"),
        "google maps" to listOf("com.google.android.apps.maps"),
        "gmail" to listOf("com.google.android.gm"),
        "chrome" to listOf("com.android.chrome"),
        "browser" to listOf("com.android.chrome"),
        "camera" to listOf("com.android.camera", "com.google.android.GoogleCamera"),
        "play store" to listOf("com.android.vending"),
        "instagram" to listOf("com.instagram.android"),
        "telegram" to listOf("org.telegram.messenger"),
        "clock" to listOf("com.google.android.deskclock", "com.android.deskclock"),
        "calculator" to listOf("com.google.android.calculator", "com.android.calculator2"),
        "calendar" to listOf("com.google.android.calendar", "com.android.calendar")
    )

    fun listInstalledApps(): List<InstalledAppInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
        return activities.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            val label = info.loadLabel(pm)?.toString().orEmpty().ifBlank { pkg }
            InstalledAppInfo(label = label, packageName = pkg)
        }.distinctBy { it.packageName }.sortedBy { it.label.lowercase() }
    }

    fun resolveApp(query: String): InstalledAppInfo? {
        val normalized = query.trim().lowercase()
        if (normalized.isBlank()) return null

        val pm = context.packageManager
        // 1. Direct package match
        if (normalized.contains(".")) {
            val launch = pm.getLaunchIntentForPackage(query.trim())
            if (launch != null) {
                return InstalledAppInfo(label = query.trim(), packageName = query.trim())
            }
        }

        // 2. Known aliases
        val aliasPackages = knownAliases[normalized]
            ?: knownAliases.entries.firstOrNull { normalized.contains(it.key) }?.value
        if (aliasPackages != null) {
            for (pkg in aliasPackages) {
                if (pm.getLaunchIntentForPackage(pkg) != null) {
                    val label = runCatching {
                        val ai = pm.getApplicationInfo(pkg, 0)
                        pm.getApplicationLabel(ai).toString()
                    }.getOrDefault(pkg)
                    return InstalledAppInfo(label = label, packageName = pkg)
                }
            }
        }

        // 3. Dynamic launcher app search
        val installed = listInstalledApps()
        return installed.firstOrNull { it.label.equals(normalized, ignoreCase = true) }
            ?: installed.firstOrNull { it.label.lowercase().contains(normalized) }
            ?: installed.firstOrNull { normalized.contains(it.label.lowercase()) }
    }

    fun openApp(appNameOrPackage: String): ToolActionResult {
        val normalized = appNameOrPackage.trim().lowercase()
        if (normalized == "settings" || normalized == "phone settings") {
            return openSettingsScreen("settings")
        }

        val resolved = resolveApp(appNameOrPackage)
        if (resolved == null) {
            return ToolActionResult(
                status = ActionStatus.FAILED,
                label = "Open App",
                message = "Could not find an installed app matching \"$appNameOrPackage\"."
            )
        }

        return try {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(resolved.packageName)
                ?: return ToolActionResult(
                    status = ActionStatus.FAILED,
                    label = "Open ${resolved.label}",
                    message = "${resolved.label} does not expose a launchable activity."
                )
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            ToolActionResult(
                status = ActionStatus.SUCCEEDED,
                label = "Opened ${resolved.label}",
                message = "Launched ${resolved.label} (${resolved.packageName}).",
                data = JSONObject().put("packageName", resolved.packageName).put("appName", resolved.label)
            )
        } catch (e: Exception) {
            ToolActionResult(
                status = ActionStatus.FAILED,
                label = "Open ${resolved.label}",
                message = "Failed to launch ${resolved.label}: ${e.message}"
            )
        }
    }

    fun closeOrStopApp(appNameOrPackage: String): ToolActionResult {
        val resolved = resolveApp(appNameOrPackage)
        val service = JarvisAccessibilityService.instance

        // Honest Android platform behavior: third-party apps cannot silently force-kill other apps.
        val wentHome = service?.executeGlobalAction("home") == true
        if (resolved != null) {
            return try {
                val appInfoIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", resolved.packageName, null)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(appInfoIntent)
                ToolActionResult(
                    status = ActionStatus.OPENED_APP_AWAITING_USER,
                    label = "App Info: ${resolved.label}",
                    message = "Android does not allow third-party apps to silently force-stop other apps. " +
                        "Opened App Info for ${resolved.label} so you can tap Force Stop" +
                        if (wentHome) " (also returned home first)." else ".",
                    data = JSONObject().put("packageName", resolved.packageName)
                )
            } catch (e: Exception) {
                ToolActionResult(
                    status = if (wentHome) ActionStatus.OPENED_APP_AWAITING_USER else ActionStatus.FAILED,
                    label = "Close ${resolved.label}",
                    message = if (wentHome) {
                        "Returned to Home screen, but could not open App Info to force-stop ${resolved.label}."
                    } else {
                        "Unable to close ${resolved.label}: ${e.message}"
                    }
                )
            }
        }

        return if (wentHome) {
            ToolActionResult(
                status = ActionStatus.SUCCEEDED,
                label = "Returned Home",
                message = "Navigated to the Home screen. (Android restricts silently force-stopping other apps.)"
            )
        } else {
            ToolActionResult(
                status = ActionStatus.PERMISSION_REQUIRED,
                label = "Close App",
                message = "Enable JARVIS Accessibility Service to return home, or specify the exact installed app name to open its App Info page."
            )
        }
    }

    fun performGlobalAction(action: String): ToolActionResult {
        val service = JarvisAccessibilityService.instance
        if (service == null) {
            return ToolActionResult(
                status = ActionStatus.PERMISSION_REQUIRED,
                label = "Accessibility Action",
                message = "JARVIS Accessibility Service is not enabled. Enable it in Settings > Accessibility to run \"$action\"."
            )
        }
        val ok = service.executeGlobalAction(action)
        return if (ok) {
            ToolActionResult(
                status = ActionStatus.SUCCEEDED,
                label = "Action: $action",
                message = "Executed system action \"$action\"."
            )
        } else {
            ToolActionResult(
                status = ActionStatus.UNSUPPORTED,
                label = "Action: $action",
                message = "Action \"$action\" is not supported or could not be executed on this Android version."
            )
        }
    }

    fun adjustVolume(stream: String, action: String, levelPercent: Int?): ToolActionResult {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val streamType = when (stream.trim().lowercase()) {
            "ring", "ringer" -> AudioManager.STREAM_RING
            "alarm" -> AudioManager.STREAM_ALARM
            "notification", "notifications" -> AudioManager.STREAM_NOTIFICATION
            "call", "voice" -> AudioManager.STREAM_VOICE_CALL
            else -> AudioManager.STREAM_MUSIC
        }
        val max = audio.getStreamMaxVolume(streamType).coerceAtLeast(1)

        return try {
            when {
                action.equals("mute", ignoreCase = true) -> {
                    audio.adjustStreamVolume(streamType, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                }
                action.equals("unmute", ignoreCase = true) -> {
                    audio.adjustStreamVolume(streamType, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
                }
                action.equals("up", ignoreCase = true) -> {
                    audio.adjustStreamVolume(streamType, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                }
                action.equals("down", ignoreCase = true) -> {
                    audio.adjustStreamVolume(streamType, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                }
                levelPercent != null -> {
                    val clamped = levelPercent.coerceIn(0, 100)
                    val target = Math.round((clamped / 100f) * max)
                    audio.setStreamVolume(streamType, target, AudioManager.FLAG_SHOW_UI)
                }
                else -> {
                    return ToolActionResult(
                        status = ActionStatus.FAILED,
                        label = "Volume Control",
                        message = "Specify action (up, down, mute, unmute) or levelPercent (0-100)."
                    )
                }
            }
            val now = audio.getStreamVolume(streamType)
            val pct = ((now * 100f) / max).toInt()
            ToolActionResult(
                status = ActionStatus.SUCCEEDED,
                label = "Volume Adjusted",
                message = "Set $stream volume to $pct% ($now/$max).",
                data = JSONObject().put("stream", stream).put("percent", pct)
            )
        } catch (e: SecurityException) {
            ToolActionResult(
                status = ActionStatus.PERMISSION_REQUIRED,
                label = "Volume Control",
                message = "Android Do Not Disturb permission is required to modify $stream volume: ${e.message}"
            )
        } catch (e: Exception) {
            ToolActionResult(
                status = ActionStatus.FAILED,
                label = "Volume Control",
                message = "Failed to change volume: ${e.message}"
            )
        }
    }

    fun setFlashlight(enabled: Boolean): ToolActionResult {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        return try {
            val cameraId = cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val isBack = chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                hasFlash && isBack
            } ?: cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }

            if (cameraId == null) {
                return ToolActionResult(
                    status = ActionStatus.UNSUPPORTED,
                    label = "Flashlight",
                    message = "No flashlight hardware was detected on this device."
                )
            }
            cm.setTorchMode(cameraId, enabled)
            ToolActionResult(
                status = ActionStatus.SUCCEEDED,
                label = if (enabled) "Flashlight ON" else "Flashlight OFF",
                message = if (enabled) "Turned flashlight on." else "Turned flashlight off."
            )
        } catch (e: Exception) {
            ToolActionResult(
                status = ActionStatus.FAILED,
                label = "Flashlight",
                message = "Could not toggle flashlight: ${e.message}"
            )
        }
    }

    fun setBrightness(percent: Int): ToolActionResult {
        if (!Settings.System.canWrite(context)) {
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
            return ToolActionResult(
                status = ActionStatus.PERMISSION_REQUIRED,
                label = "Brightness Permission",
                message = "Modify System Settings permission is required to adjust brightness. Opened the permission screen for you."
            )
        }
        return try {
            val clamped = percent.coerceIn(5, 100)
            val value = Math.round((clamped / 100f) * 255f)
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, value)
            ToolActionResult(
                status = ActionStatus.SUCCEEDED,
                label = "Brightness $clamped%",
                message = "Set screen brightness to $clamped%.",
                data = JSONObject().put("brightnessPercent", clamped)
            )
        } catch (e: Exception) {
            ToolActionResult(
                status = ActionStatus.FAILED,
                label = "Brightness",
                message = "Failed to change brightness: ${e.message}"
            )
        }
    }

    fun openSettingsScreen(settingName: String): ToolActionResult {
        val action = when (settingName.trim().lowercase()) {
            "wifi", "wi-fi" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Settings.Panel.ACTION_WIFI
            } else Settings.ACTION_WIFI_SETTINGS
            "internet", "mobile_data", "data" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Settings.Panel.ACTION_INTERNET_CONNECTIVITY
            } else Settings.ACTION_WIRELESS_SETTINGS
            "volume", "sound" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Settings.Panel.ACTION_VOLUME
            } else Settings.ACTION_SOUND_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "airplane", "airplane_mode" -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
            "display", "brightness" -> Settings.ACTION_DISPLAY_SETTINGS
            "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            "notifications" -> Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS
            "location", "gps" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "apps" -> Settings.ACTION_APPLICATION_SETTINGS
            "dnd", "do_not_disturb" -> Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        return try {
            val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            ToolActionResult(
                status = ActionStatus.SUCCEEDED,
                label = "Opened $settingName Settings",
                message = "Opened Android $settingName settings panel (Android 10+ restricts silent background toggling of radios like Wi-Fi/Bluetooth)."
            )
        } catch (e: Exception) {
            ToolActionResult(
                status = ActionStatus.FAILED,
                label = "Settings Panel",
                message = "Could not open $settingName settings: ${e.message}"
            )
        }
    }

    fun openAccessibilitySettings(): Boolean {
        return try {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun setSystemAlarm(hour: Int, minute: Int, label: String): ToolActionResult {
        return try {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
                putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
                putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "JARVIS Alarm" })
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ToolActionResult(
                status = ActionStatus.SUCCEEDED,
                label = "Clock Alarm",
                message = "Opened Clock app to set alarm for %02d:%02d (%s).".format(hour, minute, label)
            )
        } catch (e: Exception) {
            ToolActionResult(
                status = ActionStatus.FAILED,
                label = "Clock Alarm",
                message = "Could not open Clock app: ${e.message}"
            )
        }
    }

    fun setSystemTimer(seconds: Int, label: String): ToolActionResult {
        return try {
            val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, seconds.coerceAtLeast(1))
                putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "JARVIS Timer" })
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ToolActionResult(
                status = ActionStatus.SUCCEEDED,
                label = "Timer",
                message = "Opened Clock app to start a ${seconds}s timer ($label)."
            )
        } catch (e: Exception) {
            ToolActionResult(
                status = ActionStatus.FAILED,
                label = "Timer",
                message = "Could not start timer: ${e.message}"
            )
        }
    }

    fun openUrl(url: String): ToolActionResult {
        return try {
            val safeUrl = if (url.startsWith("http://") || url.startsWith("https://") || url.startsWith("spotify:")) {
                url
            } else {
                "https://$url"
            }
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            ToolActionResult(
                status = ActionStatus.SUCCEEDED,
                label = "Opened Link",
                message = "Opened $safeUrl."
            )
        } catch (e: Exception) {
            ToolActionResult(
                status = ActionStatus.FAILED,
                label = "Open Link",
                message = "Could not open URL: ${e.message}"
            )
        }
    }
}
