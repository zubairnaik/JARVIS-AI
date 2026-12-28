package com.jarvis.assistant.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.jarvis.assistant.data.model.ConfirmationType
import com.jarvis.assistant.data.model.PendingConfirmation
import com.jarvis.assistant.ui.theme.JarvisColors

@Composable
fun ConfirmationDialog(
    confirmation: PendingConfirmation,
    whatsAppAutoSendEnabled: Boolean,
    accessibilityConnected: Boolean,
    onConfirm: (editedMessage: String?) -> Unit,
    onCancel: () -> Unit
) {
    var editedDraft by remember(confirmation.id) {
        mutableStateOf(confirmation.messageDraft.orEmpty())
    }

    Dialog(onDismissRequest = onCancel) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = JarvisColors.ElevatedNavy,
            border = BorderStroke(1.dp, JarvisColors.AmberWarn.copy(alpha = 0.65f))
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Security,
                        contentDescription = null,
                        tint = JarvisColors.AmberWarn
                    )
                    Text(
                        text = confirmation.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = JarvisColors.TextPrimary
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = confirmation.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = JarvisColors.TextSecondary
                )

                if (confirmation.type == ConfirmationType.WHATSAPP_SEND) {
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = editedDraft,
                        onValueChange = { editedDraft = it },
                        label = { Text("Message draft") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 5,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = JarvisColors.HoloCyan,
                            unfocusedBorderColor = JarvisColors.BorderHairline,
                            focusedTextColor = JarvisColors.TextPrimary,
                            unfocusedTextColor = JarvisColors.TextPrimary
                        )
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (whatsAppAutoSendEnabled && accessibilityConnected && !confirmation.phoneNumber.isNullOrBlank()) {
                            "Accessibility auto-send is ON: JARVIS will open WhatsApp and try tapping Send once."
                        } else {
                            "Safe mode: JARVIS will open WhatsApp with this draft so you can tap Send yourself."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = JarvisColors.ArcGlow
                    )
                }

                if (confirmation.type == ConfirmationType.PHONE_CALL) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = JarvisColors.DeepBlack.copy(alpha = 0.6f),
                        border = BorderStroke(1.dp, JarvisColors.BorderHairline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = confirmation.recipient ?: "Phone Call",
                                color = JarvisColors.HoloCyan,
                                style = MaterialTheme.typography.labelSmall
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = confirmation.phoneNumber.orEmpty(),
                                color = JarvisColors.TextPrimary,
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                    }
                }

                if (confirmation.type == ConfirmationType.SAVE_MEMORY) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = JarvisColors.DeepBlack.copy(alpha = 0.6f),
                        border = BorderStroke(1.dp, JarvisColors.BorderHairline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = confirmation.memoryKey.orEmpty(),
                                color = JarvisColors.HoloCyan,
                                style = MaterialTheme.typography.labelSmall
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = confirmation.memoryValue.orEmpty(),
                                color = JarvisColors.TextPrimary,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onCancel,
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(1.dp, JarvisColors.BorderHairline)
                    ) {
                        Text("Cancel", color = JarvisColors.TextSecondary)
                    }
                    Button(
                        onClick = {
                            onConfirm(
                                if (confirmation.type == ConfirmationType.WHATSAPP_SEND) editedDraft else null
                            )
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = JarvisColors.AmberWarn,
                            contentColor = JarvisColors.DeepBlack
                        )
                    ) {
                        Text(confirmation.confirmLabel)
                    }
                }
            }
        }
    }
}
