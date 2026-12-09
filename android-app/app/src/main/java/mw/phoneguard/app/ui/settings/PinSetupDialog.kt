package mw.phoneguard.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import mw.phoneguard.app.ui.theme.AlertRed
import mw.phoneguard.app.ui.theme.GuardTeal
import mw.phoneguard.app.ui.theme.LineColor
import mw.phoneguard.app.ui.theme.PanelDark
import mw.phoneguard.app.ui.theme.TextMuted
import mw.phoneguard.app.ui.theme.TextPrimary

@Composable
fun PinSetupDialog(
    hasExistingPin: Boolean,
    onDismiss: () -> Unit,
    onSavePin: (newPin: String) -> Unit,
    onRemovePin: (currentPin: String) -> Boolean,
    onVerifyCurrentPin: (currentPin: String) -> Boolean
) {
    var step by remember { mutableStateOf(if (hasExistingPin) SetupStep.VERIFY_CURRENT else SetupStep.ENTER_NEW) }
    var currentPinInput by remember { mutableStateOf("") }
    var newPinInput by remember { mutableStateOf("") }
    var confirmPinInput by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PanelDark,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(GuardTeal.copy(alpha = 0.15f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = GuardTeal,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Text(
                    text = when (step) {
                        SetupStep.VERIFY_CURRENT -> "App PIN Settings"
                        SetupStep.ENTER_NEW -> if (hasExistingPin) "Change App PIN" else "Set App PIN"
                        SetupStep.CONFIRM_NEW -> "Confirm New App PIN"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            ) {
                when (step) {
                    SetupStep.VERIFY_CURRENT -> {
                        Text(
                            text = "Enter your current 4-digit App PIN to change or remove it.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                        Spacer(Modifier.height(16.dp))
                        OutlinedTextField(
                            value = currentPinInput,
                            onValueChange = {
                                if (it.length <= 4 && it.all { char -> char.isDigit() }) {
                                    currentPinInput = it
                                    errorMessage = null
                                }
                            },
                            label = { Text("Current PIN", color = TextMuted) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = GuardTeal,
                                unfocusedBorderColor = LineColor,
                                focusedLabelColor = GuardTeal
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    SetupStep.ENTER_NEW -> {
                        Text(
                            text = "Choose a 4-digit numeric PIN for App protection.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                        Spacer(Modifier.height(16.dp))
                        OutlinedTextField(
                            value = newPinInput,
                            onValueChange = {
                                if (it.length <= 4 && it.all { char -> char.isDigit() }) {
                                    newPinInput = it
                                    errorMessage = null
                                }
                            },
                            label = { Text("New 4-digit PIN", color = TextMuted) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = GuardTeal,
                                unfocusedBorderColor = LineColor,
                                focusedLabelColor = GuardTeal
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    SetupStep.CONFIRM_NEW -> {
                        Text(
                            text = "Re-enter the 4-digit PIN to confirm.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                        Spacer(Modifier.height(16.dp))
                        OutlinedTextField(
                            value = confirmPinInput,
                            onValueChange = {
                                if (it.length <= 4 && it.all { char -> char.isDigit() }) {
                                    confirmPinInput = it
                                    errorMessage = null
                                }
                            },
                            label = { Text("Confirm PIN", color = TextMuted) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = GuardTeal,
                                unfocusedBorderColor = LineColor,
                                focusedLabelColor = GuardTeal
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (errorMessage != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = errorMessage!!,
                        color = AlertRed,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    when (step) {
                        SetupStep.VERIFY_CURRENT -> {
                            if (currentPinInput.length != 4) {
                                errorMessage = "PIN must be 4 digits"
                            } else if (onVerifyCurrentPin(currentPinInput)) {
                                errorMessage = null
                                step = SetupStep.ENTER_NEW
                            } else {
                                errorMessage = "Incorrect current PIN"
                            }
                        }

                        SetupStep.ENTER_NEW -> {
                            if (newPinInput.length != 4) {
                                errorMessage = "PIN must be 4 digits"
                            } else {
                                errorMessage = null
                                step = SetupStep.CONFIRM_NEW
                            }
                        }

                        SetupStep.CONFIRM_NEW -> {
                            if (confirmPinInput != newPinInput) {
                                errorMessage = "PINs do not match"
                            } else {
                                onSavePin(newPinInput)
                                onDismiss()
                            }
                        }
                    }
                }
            ) {
                Text(
                    text = when (step) {
                        SetupStep.VERIFY_CURRENT -> "Next"
                        SetupStep.ENTER_NEW -> "Continue"
                        SetupStep.CONFIRM_NEW -> "Save PIN"
                    },
                    color = GuardTeal,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            Row {
                if (step == SetupStep.VERIFY_CURRENT) {
                    TextButton(
                        onClick = {
                            if (currentPinInput.length != 4) {
                                errorMessage = "Enter current PIN to remove"
                            } else if (onRemovePin(currentPinInput)) {
                                onDismiss()
                            } else {
                                errorMessage = "Incorrect PIN"
                            }
                        }
                    ) {
                        Text("Remove PIN", color = AlertRed)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = TextMuted)
                }
            }
        }
    )
}

private enum class SetupStep {
    VERIFY_CURRENT,
    ENTER_NEW,
    CONFIRM_NEW
}
