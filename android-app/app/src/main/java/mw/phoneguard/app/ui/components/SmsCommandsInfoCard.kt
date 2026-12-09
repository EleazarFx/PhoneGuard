package mw.phoneguard.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mw.phoneguard.app.ui.theme.GuardTeal
import mw.phoneguard.app.ui.theme.LineColor
import mw.phoneguard.app.ui.theme.PanelDark
import mw.phoneguard.app.ui.theme.PanelLight
import mw.phoneguard.app.ui.theme.TextFaint
import mw.phoneguard.app.ui.theme.TextMuted
import mw.phoneguard.app.ui.theme.TextPrimary
import mw.phoneguard.app.ui.theme.WarnAmber

@Composable
fun SmsCommandsInfoCard(
    hasAppPin: Boolean,
    modifier: Modifier = Modifier,
    onConfigureAppPin: () -> Unit = {}
) {
    var isExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(PanelDark)
            .border(1.dp, LineColor, RoundedCornerShape(14.dp))
    ) {
        // Card Header Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { isExpanded = !isExpanded }
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(GuardTeal.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Sms,
                        contentDescription = null,
                        tint = GuardTeal,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(Modifier.width(12.dp))

                Column {
                    Text(
                        text = "How Remote SMS Commands Work",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = if (hasAppPin) "Commands active with your App PIN" else "Set App PIN to enable commands",
                        fontSize = 12.sp,
                        color = if (hasAppPin) GuardTeal else WarnAmber
                    )
                }
            }

            Icon(
                imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = if (isExpanded) "Collapse" else "Expand",
                tint = TextMuted
            )
        }

        // Expanded Content
        AnimatedVisibility(
            visible = isExpanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
            ) {
                HorizontalDivider(color = LineColor)
                Spacer(Modifier.height(14.dp))

                Text(
                    text = "Send these SMS commands from any registered Trusted Contact's phone:",
                    fontSize = 12.sp,
                    color = TextMuted
                )

                Spacer(Modifier.height(12.dp))

                // Command 1: GUARD LOCK
                CommandSnippetRow(
                    command = "GUARD LOCK ${if (hasAppPin) "<APP_PIN>" else "[SET_PIN]"}",
                    description = "Locks the phone screen immediately using Device Admin.",
                    icon = Icons.Default.Lock
                )

                Spacer(Modifier.height(10.dp))

                // Command 2: GUARD LOCATE
                CommandSnippetRow(
                    command = "GUARD LOCATE ${if (hasAppPin) "<APP_PIN>" else "[SET_PIN]"}",
                    description = "Gets high-precision GPS coordinates & SMS replies with a Google Maps URL.",
                    icon = Icons.Default.LocationOn
                )

                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = LineColor)
                Spacer(Modifier.height(14.dp))

                // Security Prerequisites
                Text(
                    text = "SECURITY REQUIREMENTS:",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextFaint
                )

                Spacer(Modifier.height(8.dp))

                RequirementBullet(
                    text = "Must be sent from a registered Trusted Contact phone number.",
                    isMet = true
                )
                RequirementBullet(
                    text = if (hasAppPin) "Protected with your 4-digit App PIN." else "Requires a 4-digit App PIN (Tap to configure).",
                    isMet = hasAppPin,
                    onClick = if (!hasAppPin) onConfigureAppPin else null
                )
                RequirementBullet(
                    text = "Operates offline via cellular network without requiring Wi-Fi or mobile data.",
                    isMet = true
                )
            }
        }
    }
}

@Composable
private fun CommandSnippetRow(
    command: String,
    description: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(PanelLight)
            .padding(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(GuardTeal.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = GuardTeal,
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(Modifier.width(10.dp))

            Column {
                Text(
                    text = command,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = GuardTeal
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = description,
                    fontSize = 11.sp,
                    color = TextMuted
                )
            }
        }
    }
}

@Composable
private fun RequirementBullet(
    text: String,
    isMet: Boolean,
    onClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isMet) Icons.Default.CheckCircle else Icons.Default.Warning,
            contentDescription = null,
            tint = if (isMet) GuardTeal else WarnAmber,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            fontSize = 12.sp,
            color = if (isMet) TextMuted else WarnAmber,
            fontWeight = if (isMet) FontWeight.Normal else FontWeight.Medium
        )
    }
}
