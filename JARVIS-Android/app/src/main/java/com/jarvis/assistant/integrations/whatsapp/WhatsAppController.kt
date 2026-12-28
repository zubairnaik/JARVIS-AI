package com.jarvis.assistant.integrations.whatsapp

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.jarvis.assistant.automation.JarvisAccessibilityService
import com.jarvis.assistant.data.model.ActionStatus
import com.jarvis.assistant.data.model.ToolActionResult
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import kotlin.coroutines.resume

data class ContactMatch(
    val displayName: String,
    val phoneNumber: String
)

class WhatsAppController(private val context: Context) {

    fun installedWhatsAppPackage(): String? {
        val pm = context.packageManager
        return listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { pkg ->
            pm.getLaunchIntentForPackage(pkg) != null
        }
    }

    fun hasContactsPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun findContacts(nameQuery: String): List<ContactMatch> {
        if (!hasContactsPermission() || nameQuery.isBlank()) return emptyList()
        val results = mutableListOf<ContactMatch>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        val selectionArgs = arrayOf("%${nameQuery.trim()}%")

        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext() && results.size < 5) {
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                    val num = if (numIdx >= 0) cursor.getString(numIdx).orEmpty() else ""
                    if (name.isNotBlank() && num.isNotBlank()) {
                        results.add(ContactMatch(name, num))
                    }
                }
            }
        }
        return results.distinctBy { WhatsAppUriBuilder.normalizePhoneDigits(it.phoneNumber) }
    }

    suspend fun openChatWithMessage(
        phoneNumber: String?,
        recipientLabel: String?,
        message: String,
        attemptAccessibilitySend: Boolean
    ): ToolActionResult {
        val waPkg = installedWhatsAppPackage()
            ?: return ToolActionResult(
                status = ActionStatus.FAILED,
                label = "WhatsApp Not Installed",
                message = "Neither WhatsApp nor WhatsApp Business was found on this device."
            )

        val digits = phoneNumber?.let { WhatsAppUriBuilder.normalizePhoneDigits(it) }.orEmpty()
        val shouldAttemptSend = attemptAccessibilitySend && JarvisAccessibilityService.instance != null

        return try {
            val intent = if (digits.isNotBlank()) {
                Intent(Intent.ACTION_VIEW, Uri.parse(WhatsAppUriBuilder.buildSendUri(digits, message))).apply {
                    setPackage(waPkg)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            } else {
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, message)
                    setPackage(waPkg)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }

            if (shouldAttemptSend && digits.isNotBlank()) {
                val sendResult = awaitOneShotSend(intent)
                if (sendResult.first) {
                    ToolActionResult(
                        status = ActionStatus.SUCCEEDED,
                        label = "WhatsApp Sent",
                        message = "Opened ${recipientLabel ?: digits} in WhatsApp and clicked Send via Accessibility Service.",
                        data = JSONObject()
                            .put("recipient", recipientLabel ?: digits)
                            .put("package", waPkg)
                    )
                } else {
                    ToolActionResult(
                        status = ActionStatus.OPENED_APP_AWAITING_USER,
                        label = "Draft Opened in WhatsApp",
                        message = "Opened the WhatsApp chat with your drafted message, but could not verify tapping Send (${sendResult.second}). Please review and tap Send in WhatsApp.",
                        data = JSONObject()
                            .put("recipient", recipientLabel ?: digits)
                            .put("package", waPkg)
                    )
                }
            } else {
                context.startActivity(intent)
                val targetDesc = recipientLabel?.takeIf { it.isNotBlank() }
                    ?: digits.takeIf { it.isNotBlank() }
                    ?: "WhatsApp contact picker"
                ToolActionResult(
                    status = ActionStatus.OPENED_APP_AWAITING_USER,
                    label = "Draft Ready in WhatsApp",
                    message = "Opened $targetDesc with your drafted message. Review and tap Send in WhatsApp to finish." +
                        if (attemptAccessibilitySend && JarvisAccessibilityService.instance == null) {
                            " (Accessibility auto-send skipped because the service is not enabled.)"
                        } else "",
                    data = JSONObject()
                        .put("recipient", targetDesc)
                        .put("package", waPkg)
                )
            }
        } catch (e: Exception) {
            ToolActionResult(
                status = ActionStatus.FAILED,
                label = "WhatsApp Failed",
                message = "Could not open WhatsApp: ${e.message}"
            )
        }
    }

    private suspend fun awaitOneShotSend(launchIntent: Intent): Pair<Boolean, String> =
        suspendCancellableCoroutine { cont ->
            JarvisAccessibilityService.armOneShotWhatsAppSend(timeoutMs = 5_500L) { clicked, reason ->
                if (cont.isActive) cont.resume(clicked to reason)
            }
            try {
                context.startActivity(launchIntent)
            } catch (e: Exception) {
                if (cont.isActive) cont.resume(false to (e.message ?: "Failed to launch WhatsApp"))
            }
        }
}
