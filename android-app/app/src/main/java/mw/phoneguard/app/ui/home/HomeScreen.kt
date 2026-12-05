package mw.phoneguard.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DividerDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import mw.phoneguard.app.services.ProtectionChecklistState
import mw.phoneguard.app.services.TrackingMode
import mw.phoneguard.app.ui.theme.AlertRed
import mw.phoneguard.app.ui.theme.GuardTeal
import mw.phoneguard.app.ui.theme.LineColor
import mw.phoneguard.app.ui.theme.PanelDark
import mw.phoneguard.app.ui.theme.TextFaint
import mw.phoneguard.app.ui.theme.TextMuted
import mw.phoneguard.app.ui.theme.TextPrimary
import mw.phoneguard.app.ui.theme.WarnAmber

@Composable
fun HomeScreen(
    userEmail: String?,
    deviceRegistered: Boolean,
    isAdminActive: Boolean,
    alertModeArmed: Boolean,
    lastCheckIn: String,
    trustedContactsCount: Int,
    unsyncedEventCount: Int,
    protectionState: ProtectionChecklistState,
    currentTrackingMode: TrackingMode,
    onToggleAlertMode: (Boolean) -> Unit,
    onEnableAdminClick: () -> Unit,
    onRequestBackgroundLocation: () -> Unit,
    onDisableBatteryOptimization: () -> Unit,
    onConfigureAutoStart: () -> Unit,
    onRequestSmsPermission: () -> Unit = {},
    onOpenSecuritySettings: () -> Unit = {},
    onResetOriginalSim: () -> Unit,
    onResolveAlert: () -> Unit = {},
    onLogout: () -> Unit,
    onNavigate: (mw.phoneguard.app.AppScreen) -> Unit,
    currentScreen: mw.phoneguard.app.AppScreen,
    onRefresh: () -> Unit = {}
) {
    val context = LocalContext.current
    var isRefreshing by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // ---- Top content ----
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = {
                coroutineScope.launch {
                    isRefreshing = true
                    onRefresh()
                    kotlinx.coroutines.delay(800)
                    isRefreshing = false
                }
            },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.height(12.dp))

                // Guardian status ring
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    when (currentTrackingMode) {
                                        TrackingMode.NORMAL -> GuardTeal.copy(alpha = 0.12f)
                                        TrackingMode.SUSPICIOUS -> WarnAmber.copy(alpha = 0.12f)
                                        TrackingMode.THEFT -> AlertRed.copy(alpha = 0.15f)
                                    },
                                    GuardTeal.copy(alpha = 0.02f)
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.background)
                            .padding(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .background(
                                    when (currentTrackingMode) {
                                        TrackingMode.NORMAL -> GuardTeal.copy(alpha = 0.18f)
                                        TrackingMode.SUSPICIOUS -> WarnAmber.copy(alpha = 0.18f)
                                        TrackingMode.THEFT -> AlertRed.copy(alpha = 0.25f)
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when (currentTrackingMode) {
                                            TrackingMode.NORMAL -> GuardTeal
                                            TrackingMode.SUSPICIOUS -> WarnAmber
                                            TrackingMode.THEFT -> AlertRed
                                        }
                                    )
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                Text(
                    text = "GUARDIAN MODE",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextFaint
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = when (currentTrackingMode) {
                        TrackingMode.NORMAL -> "Protected"
                        TrackingMode.SUSPICIOUS -> "Suspicious Alert"
                        TrackingMode.THEFT -> "Theft Mode Active"
                    },
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = when (currentTrackingMode) {
                        TrackingMode.NORMAL -> TextPrimary
                        TrackingMode.SUSPICIOUS -> WarnAmber
                        TrackingMode.THEFT -> AlertRed
                    }
                )
                Spacer(Modifier.height(6.dp))
                val isSilent = lastCheckIn.startsWith("Device silent")
                Text(
                    text = if (isSilent) lastCheckIn else "Last check-in $lastCheckIn",
                    fontSize = 13.sp,
                    color = if (isSilent) WarnAmber else TextMuted
                )

                Spacer(Modifier.height(20.dp))

                // Adaptive Tracking Mode Banner
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(PanelDark)
                        .padding(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(
                                    when (currentTrackingMode) {
                                        TrackingMode.NORMAL -> GuardTeal.copy(alpha = 0.15f)
                                        TrackingMode.SUSPICIOUS -> WarnAmber.copy(alpha = 0.15f)
                                        TrackingMode.THEFT -> AlertRed.copy(alpha = 0.15f)
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.GpsFixed,
                                contentDescription = "Tracking Mode",
                                tint = when (currentTrackingMode) {
                                    TrackingMode.NORMAL -> GuardTeal
                                    TrackingMode.SUSPICIOUS -> WarnAmber
                                    TrackingMode.THEFT -> AlertRed
                                },
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "ADAPTIVE LOCATION TRACKING",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextFaint
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = currentTrackingMode.description,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                        }
                        if (currentTrackingMode != TrackingMode.NORMAL) {
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = onResolveAlert,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = when (currentTrackingMode) {
                                        TrackingMode.SUSPICIOUS -> WarnAmber.copy(alpha = 0.2f)
                                        else -> AlertRed.copy(alpha = 0.2f)
                                    },
                                    contentColor = when (currentTrackingMode) {
                                        TrackingMode.SUSPICIOUS -> WarnAmber
                                        else -> AlertRed
                                    }
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Text("Dismiss Alert", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(20.dp))

                // Anti-Kill Protection Checklist Card
                ProtectionChecklistCard(
                    state = protectionState,
                    onRequestBackgroundLocation = onRequestBackgroundLocation,
                    onEnableDeviceAdmin = onEnableAdminClick,
                    onDisableBatteryOptimization = onDisableBatteryOptimization,
                    onConfigureAutoStart = onConfigureAutoStart,
                    onRequestSmsPermission = onRequestSmsPermission,
                    onOpenSecuritySettings = onOpenSecuritySettings
                )

                Spacer(Modifier.height(20.dp))

                // Stats card
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(PanelDark)
                        .padding(20.dp)
                ) {
                    // Alert Mode row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                "Alert Mode",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                            Text(
                                if (alertModeArmed) "Motion alarm is armed" else "Off",
                                fontSize = 12.sp,
                                color = TextMuted
                            )
                        }
                        Switch(
                            checked = alertModeArmed,
                            onCheckedChange = onToggleAlertMode,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = GuardTeal,
                                checkedTrackColor = GuardTeal.copy(alpha = 0.3f),
                                uncheckedThumbColor = TextMuted,
                                uncheckedTrackColor = PanelDark
                            )
                        )
                    }

                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider(Modifier, DividerDefaults.Thickness, color = LineColor)
                    Spacer(Modifier.height(14.dp))

                    // Trusted contacts row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Trusted contacts", fontSize = 14.sp, color = TextMuted)
                        Text(
                            if (trustedContactsCount == 0) "None registered"
                            else "$trustedContactsCount registered",
                            fontSize = 14.sp,
                            color = TextPrimary,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Spacer(Modifier.height(10.dp))

                    // Pending events row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Pending sync", fontSize = 14.sp, color = TextMuted)
                        Text(
                            if (!deviceRegistered) "Not registered"
                            else if (unsyncedEventCount == 0) "All synced"
                            else "$unsyncedEventCount event${if (unsyncedEventCount == 1) "" else "s"}",
                            fontSize = 14.sp,
                            color = if (!deviceRegistered) WarnAmber else if (unsyncedEventCount > 0) GuardTeal else TextPrimary,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Spacer(Modifier.height(10.dp))

                    // Device status row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Device", fontSize = 14.sp, color = TextMuted)
                        Text(
                            if (deviceRegistered) "Registered" else "Not registered",
                            fontSize = 14.sp,
                            color = if (deviceRegistered) GuardTeal else TextPrimary,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider(Modifier, DividerDefaults.Thickness, color = LineColor)
                    Spacer(Modifier.height(14.dp))

                    // Reset Original SIM row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickableNoRipple { onResetOriginalSim() },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Reset Original SIM", fontSize = 14.sp, color = TextMuted)
                            Text(
                                "Update trusted baseline SIM/eSIM",
                                fontSize = 11.sp,
                                color = TextFaint
                            )
                        }
                        Text(
                            "Reset",
                            fontSize = 13.sp,
                            color = GuardTeal,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Spacer(Modifier.height(24.dp))

                // Account footer
                Text(
                    text = userEmail ?: "Not signed in",
                    fontSize = 12.sp,
                    color = TextFaint
                )
                Spacer(Modifier.height(8.dp))
                TextButton(
                    onClick = onLogout,
                    colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                        contentColor = TextMuted
                    )
                ) {
                    Text("Log out", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        // ---- Bottom nav ----
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(PanelDark)
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            mw.phoneguard.app.ui.activity.BottomNavItem("Status", currentScreen == mw.phoneguard.app.AppScreen.Home) { onNavigate(mw.phoneguard.app.AppScreen.Home) }
            mw.phoneguard.app.ui.activity.BottomNavItem("Activity", currentScreen == mw.phoneguard.app.AppScreen.Activity) { onNavigate(mw.phoneguard.app.AppScreen.Activity) }
            mw.phoneguard.app.ui.activity.BottomNavItem("Contacts", currentScreen == mw.phoneguard.app.AppScreen.Contacts) { onNavigate(mw.phoneguard.app.AppScreen.Contacts) }
            mw.phoneguard.app.ui.activity.BottomNavItem("Settings", currentScreen == mw.phoneguard.app.AppScreen.Settings) { onNavigate(mw.phoneguard.app.AppScreen.Settings) }
        }
    }
}

// Helper: Modifier.clickable without the ripple effect
@Composable
private fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier =
    this.clickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        onClick = onClick
    )
