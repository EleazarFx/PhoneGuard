package mw.phoneguard.app.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mw.phoneguard.app.AppScreen
import mw.phoneguard.app.ui.theme.BackgroundBlack
import mw.phoneguard.app.ui.theme.GuardTeal
import mw.phoneguard.app.ui.theme.PanelDark
import mw.phoneguard.app.ui.theme.TextMuted

private data class NavigationItemData(
    val screen: AppScreen,
    val label: String,
    val icon: ImageVector
)

@Composable
fun PhoneGuardBottomBar(
    currentScreen: AppScreen,
    onNavigate: (AppScreen) -> Unit,
    modifier: Modifier = Modifier
) {
    val navItems = listOf(
        NavigationItemData(AppScreen.Home, "Status", Icons.Default.Security),
        NavigationItemData(AppScreen.Activity, "Activity", Icons.Default.History),
        NavigationItemData(AppScreen.Contacts, "Contacts", Icons.Default.People),
        NavigationItemData(AppScreen.Settings, "Settings", Icons.Default.Settings)
    )

    NavigationBar(
        modifier = modifier,
        containerColor = PanelDark,
        tonalElevation = 8.dp
    ) {
        navItems.forEach { item ->
            val isSelected = currentScreen == item.screen
            NavigationBarItem(
                selected = isSelected,
                onClick = { onNavigate(item.screen) },
                icon = {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = item.label
                    )
                },
                label = {
                    Text(
                        text = item.label,
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = BackgroundBlack,
                    selectedTextColor = GuardTeal,
                    indicatorColor = GuardTeal,
                    unselectedIconColor = TextMuted,
                    unselectedTextColor = TextMuted
                )
            )
        }
    }
}
