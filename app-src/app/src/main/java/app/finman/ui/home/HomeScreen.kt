package app.finman.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.finman.ui.docs.DocumentsTab
import app.finman.ui.finance.MoneyTab
import app.finman.ui.settings.SettingsScreen

private enum class BottomTab(val title: String, val icon: ImageVector) {
    HOME("Home", Icons.Filled.Home),
    VAULT("Vault", Icons.Filled.Shield),
    DOCS("Docs", Icons.Filled.Description),
    MONEY("Money", Icons.Filled.AccountBalanceWallet),
    SETTINGS("Settings", Icons.Filled.Settings),
}

/** Main screen: bottom navigation across Home / Vault / Docs / Money / Settings. */
@Composable
fun HomeScreen(
    onOpenCard: (Long) -> Unit,
    onAddCard: () -> Unit,
    onOpenPassword: (Long) -> Unit,
    onAddPassword: () -> Unit,
    onOpenId: (Long) -> Unit,
    onAddId: () -> Unit,
    onScanCard: () -> Unit,
    onLock: () -> Unit,
) {
    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    var vaultSection by rememberSaveable { mutableIntStateOf(0) }
    val tab = BottomTab.entries[tabIndex]

    Scaffold(
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "FinMan",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onLock) {
                    Icon(Icons.Filled.Lock, contentDescription = "Lock vault")
                }
            }
        },
        bottomBar = {
            NavigationBar {
                BottomTab.entries.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tabIndex == i,
                        onClick = { tabIndex = i },
                        icon = { Icon(t.icon, contentDescription = t.title) },
                        label = { Text(t.title) },
                    )
                }
            }
        },
        floatingActionButton = {
            if (tab == BottomTab.VAULT) {
                FloatingActionButton(
                    onClick = {
                        when (vaultSection) {
                            0 -> onAddCard()
                            1 -> onAddPassword()
                            else -> onAddId()
                        }
                    },
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Add")
                }
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            when (tab) {
                BottomTab.HOME -> HomeTab(
                    onScanCard = onScanCard,
                    onAddCard = onAddCard,
                    onAddPassword = onAddPassword,
                    onAddId = onAddId,
                    onImportStatement = { tabIndex = BottomTab.MONEY.ordinal },
                    onOpenSettings = { tabIndex = BottomTab.SETTINGS.ordinal },
                    onOpenCard = onOpenCard,
                    onOpenPassword = onOpenPassword,
                    onOpenId = onOpenId,
                )
                BottomTab.VAULT -> VaultTab(
                    section = vaultSection,
                    onSectionChange = { vaultSection = it },
                    onOpenCard = onOpenCard,
                    onOpenPassword = onOpenPassword,
                    onOpenId = onOpenId,
                )
                BottomTab.DOCS -> DocumentsTab()
                BottomTab.MONEY -> MoneyTab()
                BottomTab.SETTINGS -> SettingsScreen(showBack = false)
            }
        }
    }
}
