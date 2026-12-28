package com.jarvis.assistant.automation

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Minimal-privilege Accessibility Service for:
 * 1. Explicit user-requested global navigation actions (Home, Back, Recents, etc.)
 * 2. One-shot, explicitly confirmed Send button click in WhatsApp / WhatsApp Business.
 *
 * It never collects background screen data or sends messages autonomously.
 */
class JarvisAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pending = pendingSend ?: return
        if (System.currentTimeMillis() > pending.expiresAtMillis) {
            clearPendingSend(false, "Timed out waiting for WhatsApp Send button.")
            return
        }

        val pkg = event?.packageName?.toString().orEmpty()
        if (pkg != WHATSAPP_PKG && pkg != WHATSAPP_BUSINESS_PKG) return

        val root = rootInActiveWindow ?: return
        try {
            if (tryClickWhatsAppSend(root, pkg)) {
                clearPendingSend(true, "WhatsApp Send button clicked.")
            }
        } finally {
            @Suppress("DEPRECATION")
            root.recycle()
        }
    }

    override fun onInterrupt() {
        // No continuous actions to interrupt
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        _isConnected.value = false
        clearPendingSend(false, "Accessibility service disconnected.")
        super.onDestroy()
    }

    private fun tryClickWhatsAppSend(root: AccessibilityNodeInfo, pkg: String): Boolean {
        val viewIds = listOf(
            "$pkg:id/send",
            "$WHATSAPP_PKG:id/send",
            "$WHATSAPP_BUSINESS_PKG:id/send"
        )
        for (viewId in viewIds) {
            val nodes = root.findAccessibilityNodeInfosByViewId(viewId)
            for (node in nodes) {
                if (node.isClickable && node.isEnabled) {
                    val clicked = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    if (clicked) return true
                }
            }
        }

        // Fallback: look for localized content description matching "Send" / "भेजें"
        return findAndClickByDescription(root, setOf("send", "भेजें"))
    }

    private fun findAndClickByDescription(
        node: AccessibilityNodeInfo?,
        labels: Set<String>
    ): Boolean {
        if (node == null) return false
        val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
        if (desc in labels && node.isClickable && node.isEnabled) {
            if (node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true
            }
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val clicked = findAndClickByDescription(child, labels)
            if (clicked) return true
        }
        return false
    }

    fun executeGlobalAction(actionName: String): Boolean {
        val actionId = when (actionName.trim().lowercase()) {
            "home" -> GLOBAL_ACTION_HOME
            "back" -> GLOBAL_ACTION_BACK
            "recents", "recent_apps", "overview" -> GLOBAL_ACTION_RECENTS
            "notifications", "notification_shade" -> GLOBAL_ACTION_NOTIFICATIONS
            "quick_settings" -> GLOBAL_ACTION_QUICK_SETTINGS
            "power_dialog" -> GLOBAL_ACTION_POWER_DIALOG
            "lock_screen", "lock" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) GLOBAL_ACTION_LOCK_SCREEN else return false
            }
            "screenshot", "take_screenshot" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) GLOBAL_ACTION_TAKE_SCREENSHOT else return false
            }
            else -> return false
        }
        return performGlobalAction(actionId)
    }

    private data class PendingWhatsAppSend(
        val expiresAtMillis: Long,
        val onResult: (Boolean, String) -> Unit
    )

    companion object {
        private const val WHATSAPP_PKG = "com.whatsapp"
        private const val WHATSAPP_BUSINESS_PKG = "com.whatsapp.w4b"

        @Volatile
        var instance: JarvisAccessibilityService? = null
            private set

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        @Volatile
        private var pendingSend: PendingWhatsAppSend? = null
        private val mainHandler = Handler(Looper.getMainLooper())
        private var timeoutRunnable: Runnable? = null

        fun isEnabledInSettings(context: Context): Boolean {
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val expected = ComponentName(context, JarvisAccessibilityService::class.java)
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabledServices)
            while (splitter.hasNext()) {
                val componentName = ComponentName.unflattenFromString(splitter.next())
                if (componentName == expected) return true
            }
            return false
        }

        fun armOneShotWhatsAppSend(
            timeoutMs: Long = 5_000L,
            onResult: (Boolean, String) -> Unit
        ) {
            timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
            pendingSend = PendingWhatsAppSend(
                expiresAtMillis = System.currentTimeMillis() + timeoutMs,
                onResult = onResult
            )
            val runnable = Runnable {
                if (pendingSend != null && System.currentTimeMillis() >= (pendingSend?.expiresAtMillis ?: 0L)) {
                    clearPendingSend(false, "WhatsApp Send button was not found before timeout.")
                }
            }
            timeoutRunnable = runnable
            mainHandler.postDelayed(runnable, timeoutMs + 200L)
        }

        private fun clearPendingSend(clicked: Boolean, reason: String) {
            timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
            timeoutRunnable = null
            val current = pendingSend ?: return
            pendingSend = null
            mainHandler.post { current.onResult(clicked, reason) }
        }
    }
}
