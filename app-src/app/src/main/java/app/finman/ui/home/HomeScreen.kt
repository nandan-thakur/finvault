package app.finman.ui.home

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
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
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.finman.data.DocumentEntry
import app.finman.ui.docs.PickTriggerRegistry
import app.finman.ui.docs.openDocument
import app.finman.ui.settings.SettingsScreen
import kotlinx.coroutines.launch

/** Nested tab routes. MainActivity keeps the last one across lock/unlock. */
object HomeRoutes {
    const val HOME = "tab_home"
    const val VAULT = "tab_vault"
    const val SETTINGS = "tab_settings"
}

private enum class BottomTab(val route: String, val title: String, val icon: ImageVector) {
    HOME(HomeRoutes.HOME, "Home", Icons.Filled.Home),
    VAULT(HomeRoutes.VAULT, "Vault", Icons.Filled.Shield),
    SETTINGS(HomeRoutes.SETTINGS, "Settings", Icons.Filled.Settings),
}

/**
 * Main screen: Home / Vault / Settings are real NavHost destinations (a
 * nested NavHost inside the outer "home" destination), so system Back from
 * Vault or Settings returns to Home instead of exiting the app, and tab
 * switches preserve scroll position via saveState/restoreState.
 * Docs lives inside Vault as its 4th segment; there is no Money tab.
 */
@Composable
fun HomeScreen(
    initialTab: String = HomeRoutes.HOME,
    initialVaultSection: Int = 0,
    onTabChanged: (String) -> Unit = {},
    onVaultSectionChanged: (Int) -> Unit = {},
    onOpenCard: (Long) -> Unit,
    onAddCard: () -> Unit,
    onOpenPassword: (Long) -> Unit,
    onAddPassword: () -> Unit,
    onOpenId: (Long) -> Unit,
    onAddId: () -> Unit,
    onScanCard: () -> Unit,
    onLock: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val tabNav = rememberNavController()
    val backStackEntry by tabNav.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: HomeRoutes.HOME

    // vaultSection is the last-selected concrete category (0 Cards, 1 Logins,
    // 2 IDs, 3 Docs): it drives the FAB and survives lock/unlock via
    // MainActivity's lastVaultSectionState. requestedSection is a one-shot
    // request (-1 = none): Home counters / Browse-vault cards set it so the
    // Vault tab opens directly into that category; VaultTab consumes it.
    // Restoring into the Vault tab after a lock/unlock re-opens the last
    // category; otherwise the Vault tab opens on its Categories landing.
    var vaultSection by rememberSaveable { mutableIntStateOf(initialVaultSection.coerceIn(0, 3)) }
    var requestedSection by rememberSaveable {
        mutableIntStateOf(if (initialTab == HomeRoutes.VAULT) initialVaultSection.coerceIn(0, 3) else -1)
    }

    // Restore the tab the user was on before a lock/unlock cycle.
    LaunchedEffect(Unit) {
        if (initialTab != HomeRoutes.HOME) {
            tabNav.navigate(initialTab) {
                popUpTo(HomeRoutes.HOME) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }
    LaunchedEffect(currentRoute) { onTabChanged(currentRoute) }
    LaunchedEffect(vaultSection) { onVaultSectionChanged(vaultSection) }

    fun selectTab(tab: BottomTab) {
        tabNav.navigate(tab.route) {
            popUpTo(HomeRoutes.HOME) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    fun showMessage(msg: String) {
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }
    fun openDoc(doc: DocumentEntry) {
        openDocument(context, doc)?.let { showMessage(it) }
    }

    Scaffold(
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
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
            NavigationBar(tonalElevation = 0.dp) {
                BottomTab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = currentRoute == t.route,
                        onClick = { selectTab(t) },
                        icon = { Icon(t.icon, contentDescription = t.title) },
                        label = { Text(t.title) },
                    )
                }
            }
        },
        floatingActionButton = {
            if (currentRoute == HomeRoutes.VAULT) {
                FloatingActionButton(
                    onClick = {
                        when (vaultSection) {
                            0 -> onAddCard()
                            1 -> onAddPassword()
                            2 -> onAddId()
                            else -> PickTriggerRegistry.pick()
                        }
                    },
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Add")
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        NavHost(
            navController = tabNav,
            startDestination = HomeRoutes.HOME,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            composable(HomeRoutes.HOME) {
                HomeTab(
                    onScanCard = onScanCard,
                    onAddCard = onAddCard,
                    onAddPassword = onAddPassword,
                    onAddId = onAddId,
                    onOpenSettings = { selectTab(BottomTab.SETTINGS) },
                    onOpenVaultSection = { section ->
                        vaultSection = section
                        requestedSection = section
                        selectTab(BottomTab.VAULT)
                    },
                    onOpenCard = onOpenCard,
                    onOpenPassword = onOpenPassword,
                    onOpenId = onOpenId,
                    onOpenDoc = ::openDoc,
                )
            }
            composable(HomeRoutes.VAULT) {
                VaultTab(
                    requestedSection = requestedSection,
                    onRequestedSectionConsumed = { requestedSection = -1 },
                    onSectionChange = { vaultSection = it },
                    onOpenCard = onOpenCard,
                    onOpenPassword = onOpenPassword,
                    onOpenId = onOpenId,
                    onOpenDoc = ::openDoc,
                    onShowMessage = ::showMessage,
                )
            }
            composable(HomeRoutes.SETTINGS) {
                SettingsScreen(showBack = false, onLock = onLock)
            }
        }
    }
}
