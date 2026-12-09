package mw.phoneguard.app.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import mw.phoneguard.app.services.AppSessionManager
import mw.phoneguard.app.ui.theme.AlertRed
import mw.phoneguard.app.ui.theme.BackgroundBlack
import mw.phoneguard.app.ui.theme.GuardTeal
import mw.phoneguard.app.ui.theme.LineColor
import mw.phoneguard.app.ui.theme.PanelDark
import mw.phoneguard.app.ui.theme.TextMuted
import mw.phoneguard.app.ui.theme.TextPrimary

@Composable
fun PinLockScreen(
    onUnlockSuccess: () -> Unit,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    var pinInput by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var lockoutSeconds by remember { mutableLongStateOf(AppSessionManager.getRemainingLockoutSeconds(context)) }

    // Lockout countdown timer ticker
    LaunchedEffect(lockoutSeconds) {
        if (lockoutSeconds > 0) {
            delay(1000L)
            lockoutSeconds = AppSessionManager.getRemainingLockoutSeconds(context)
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = BackgroundBlack
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(32.dp))

            // Header Branding
            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .background(GuardTeal.copy(alpha = 0.15f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "App Locked",
                        modifier = Modifier.size(36.dp),
                        tint = GuardTeal
                    )
                }

                Spacer(Modifier.height(16.dp))

                Text(
                    text = "PhoneGuard Locked",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )

                Spacer(Modifier.height(8.dp))

                Text(
                    text = if (lockoutSeconds > 0) {
                        "Too many incorrect attempts"
                    } else {
                        "Enter your 4-digit App PIN to continue"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (lockoutSeconds > 0) AlertRed else TextMuted,
                    textAlign = TextAlign.Center
                )

                if (lockoutSeconds > 0) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Try again in $lockoutSeconds seconds",
                        style = MaterialTheme.typography.bodySmall,
                        color = AlertRed,
                        fontWeight = FontWeight.Bold
                    )
                } else if (errorMessage != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = errorMessage!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = AlertRed
                    )
                }
            }

            // PIN Dots Indicator (4 Digits)
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (i in 0 until 4) {
                    val isFilled = i < pinInput.length
                    val isError = errorMessage != null
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isFilled -> GuardTeal
                                    isError -> AlertRed.copy(alpha = 0.3f)
                                    else -> LineColor
                                }
                            )
                            .border(
                                width = 1.dp,
                                color = when {
                                    isFilled -> GuardTeal
                                    isError -> AlertRed
                                    else -> LineColor
                                },
                                shape = CircleShape
                            )
                    )
                }
            }

            // Numeric Keypad
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                val digits = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9"),
                    listOf("", "0", "DEL")
                )

                digits.forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        row.forEach { digit ->
                            if (digit.isEmpty()) {
                                Spacer(modifier = Modifier.size(72.dp))
                            } else {
                                KeypadButton(
                                    label = digit,
                                    enabled = lockoutSeconds <= 0,
                                    onClick = {
                                        if (lockoutSeconds > 0) return@KeypadButton

                                        if (digit == "DEL") {
                                            if (pinInput.isNotEmpty()) {
                                                pinInput = pinInput.dropLast(1)
                                                errorMessage = null
                                            }
                                        } else if (pinInput.length < 4) {
                                            errorMessage = null
                                            pinInput += digit

                                            if (pinInput.length == 4) {
                                                val success = AppSessionManager.unlock(pinInput, context)
                                                if (success) {
                                                    onUnlockSuccess()
                                                } else {
                                                    val remaining = AppSessionManager.getRemainingLockoutSeconds(context)
                                                    if (remaining > 0) {
                                                        lockoutSeconds = remaining
                                                    } else {
                                                        errorMessage = "Incorrect PIN"
                                                    }
                                                    pinInput = ""
                                                }
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Forgot PIN / Logout fallback
            TextButton(
                onClick = onLogout
            ) {
                Text(
                    text = "Forgot PIN? Sign Out",
                    style = MaterialTheme.typography.bodyMedium,
                    color = GuardTeal
                )
            }
        }
    }
}

@Composable
private fun KeypadButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(72.dp)
            .clip(CircleShape)
            .background(if (enabled) PanelDark else PanelDark.copy(alpha = 0.4f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (label == "DEL") {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Backspace,
                contentDescription = "Delete",
                tint = if (enabled) TextPrimary else TextMuted,
                modifier = Modifier.size(24.dp)
            )
        } else {
            Text(
                text = label,
                fontSize = 24.sp,
                fontWeight = FontWeight.Medium,
                color = if (enabled) TextPrimary else TextMuted
            )
        }
    }
}
