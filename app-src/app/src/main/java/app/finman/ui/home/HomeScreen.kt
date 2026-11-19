package app.finman.ui.home

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NoteAlt
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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
import app.finman.ui.theme.ScreenEnter
import app.finman.ui.theme.ScreenExit
import app.finman.ui.theme.ScreenPopEnter
import app.finman.ui.theme.ScreenPopExit
import kotlinx.coroutines.launch

/** Nested tab routes. MainActivity keeps the last one across lock/unlock. */
object HomeRoutes {
    const val HOME = "tab_home"
    const val VAULT = "tab_vault"
    const val SETTINGS = "tab_settings"
}

internal enum class BottomTab(val route: String, val title: String, val icon: ImageVector) {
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
@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun HomeScreen(
    // Shared-transition scope from MainActivity's SharedTransitionLayout
    // plus this destination's AnimatedVisibilityScope: both travel down
    // to VaultTab so item rows can share elements with the detail
    // screens (DESIGN_LANGUAGE.md §2).
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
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
    onOpenNote: (Long) -> Unit,
    onAddNote: () -> Unit,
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
    // 2 IDs, 3 Docs, 4 Notes): it drives the FAB and survives lock/unlock via
    // MainActivity's lastVaultSectionState. requestedSection is a one-shot
    // request (-1 = none): Home counters / Browse-vault cards set it so the
    // Vault tab opens directly into that category; VaultTab consumes it.
    // Restoring into the Vault tab after a lock/unlock re-opens the last
    // category; otherwise the Vault tab opens on its Categories landing.
    var vaultSection by rememberSaveable { mutableIntStateOf(initialVaultSection.coerceIn(0, 4)) }
    var requestedSection by rememberSaveable {
        mutableIntStateOf(if (initialTab == HomeRoutes.VAULT) initialVaultSection.coerceIn(0, 4) else -1)
    }
    // Vault tab taps always reset to the Categories landing (item 6): every
    // bottom-nav tap on Vault bumps vaultResetToken, and VaultTab clears its
    // open category when the token changes. A pending deep-link request
    // (requestedSection != -1, set by Home counters / Browse-vault cards)
    // wins instead — the reset is skipped so the deep link still opens its
    // category. Lock/unlock restore is untouched: it goes through
    // initialTab/initialVaultSection, not selectTab, so it still re-opens
    // the last category.
    var vaultResetToken by rememberSaveable { mutableIntStateOf(0) }
    // Whether the Vault tab is currently on its Categories landing (true)
    // or inside a category list (false): VaultTab reports -1 via
    // onSectionChange when it returns to the landing. The FAB on the
    // landing opens the add-chooser; inside a category it adds that
    // category's type directly. Starts true unless restoring straight
    // into a category after a lock/unlock cycle (initialTab == VAULT).
    var vaultAtLanding by rememberSaveable { mutableStateOf(initialTab != HomeRoutes.VAULT) }
    var showAddChooser by rememberSaveable { mutableStateOf(false) }
    // One-shot: the chooser's Document row asks VaultTab to open the file
    // picker once the Docs tab is composed.
    var pendingDocPick by rememberSaveable { mutableStateOf(false) }
    val chooserSheetState = rememberModalBottomSheetState()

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
        if (tab == BottomTab.VAULT && requestedSection == -1) {
            // Plain Vault tap (no pending deep link): reset to the landing.
            vaultResetToken++
        }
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
        // Brand bar on the three tabs; hidden while a Vault category is
        // open, where the merged section header (with its own lock action)
        // takes over - one bar instead of two stacked.
        topBar = {
            if (!(currentRoute == HomeRoutes.VAULT && !vaultAtLanding)) {
                HomeTopBar(onLock = onLock)
            }
        },
        bottomBar = {
            HomeBottomBar(currentRoute = currentRoute, onSelect = ::selectTab)
        },
        floatingActionButton = {
            HomeFab(
                currentRoute = currentRoute,
                vaultAtLanding = vaultAtLanding,
                vaultSection = vaultSection,
                onShowAddChooser = { showAddChooser = true },
                onAddCard = onAddCard,
                onAddPassword = onAddPassword,
                onAddId = onAddId,
                onAddNote = onAddNote,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        NavHost(
            navController = tabNav,
            startDestination = HomeRoutes.HOME,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            enterTransition = { ScreenEnter },
            exitTransition = { ScreenExit },
            popEnterTransition = { ScreenPopEnter },
            popExitTransition = { ScreenPopExit },
        ) {
            composable(HomeRoutes.HOME) {
                HomeTab(
                    onAddCard = onAddCard,
                    onAddPassword = onAddPassword,
                    onAddId = onAddId,
                    onAddDoc = { PickTriggerRegistry.pick() },
                    onAddNote = onAddNote,
                    onOpenSettings = { selectTab(BottomTab.SETTINGS) },
                    onOpenVaultSection = { section ->
                        vaultSection = section
                        requestedSection = section
                        selectTab(BottomTab.VAULT)
                    },
                    onOpenCard = onOpenCard,
                    onOpenPassword = onOpenPassword,
                    onOpenId = onOpenId,
                    onOpenNote = onOpenNote,
                    onOpenDoc = ::openDoc,
                )
            }
            composable(HomeRoutes.VAULT) {
                VaultTab(
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                    requestedSection = requestedSection,
                    onRequestedSectionConsumed = { requestedSection = -1 },
                    resetToken = vaultResetToken,
                    onSectionChange = { section ->
                        if (section >= 0) {
                            vaultSection = section
                            vaultAtLanding = false
                        } else {
                            // -1: back on the Categories landing.
                            vaultAtLanding = true
                        }
                    },
                    onOpenCard = onOpenCard,
                    onOpenPassword = onOpenPassword,
                    onOpenId = onOpenId,
                    onOpenNote = onOpenNote,
                    onOpenDoc = ::openDoc,
                    onShowMessage = ::showMessage,
                    autoPickDoc = pendingDocPick,
                    onDocPickConsumed = { pendingDocPick = false },
                    onLock = onLock,
                )
            }
            composable(HomeRoutes.SETTINGS) {
                SettingsScreen(showBack = false, onLock = onLock)
            }
        }
        if (showAddChooser) {
            ModalBottomSheet(
                onDismissRequest = { showAddChooser = false },
                sheetState = chooserSheetState,
            ) {
                AddChooserSheet(
                    onScanCard = { showAddChooser = false; onScanCard() },
                    onPickCard = { showAddChooser = false; onAddCard() },
                    onPickLogin = { showAddChooser = false; onAddPassword() },
                    onPickId = { showAddChooser = false; onAddId() },
                    onPickDoc = {
                        showAddChooser = false
                        // Document has no edit screen: open the Docs
                        // category and launch its file picker once the tab
                        // is composed (see VaultTab autoPickDoc).
                        vaultSection = 3
                        requestedSection = 3
                        pendingDocPick = true
                        selectTab(BottomTab.VAULT)
                    },
                    onPickNote = { showAddChooser = false; onAddNote() },
                )
            }
        }
    }
}

/**
 * "What to create?" chooser for the Vault landing's + button (round 7):
 * one row per vault type, each opening that type's existing create flow.
 * Inside a category list the FAB still adds that category's type
 * directly — this sheet only appears on the Categories landing.
 */
/** Production top bar: title + lock. Extracted so JVM screenshot tests
 * assemble the same scaffold as [HomeScreen]. */
@Composable
internal fun HomeTopBar(onLock: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "FinVault",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onLock) {
            Icon(Icons.Filled.Lock, contentDescription = "Lock vault")
        }
    }
}

/** Production bottom navigation. Extracted for the screenshot tests. */
@Composable
internal fun HomeBottomBar(currentRoute: String, onSelect: (BottomTab) -> Unit) {
    NavigationBar(tonalElevation = 0.dp) {
        BottomTab.entries.forEach { t ->
            NavigationBarItem(
                selected = currentRoute == t.route,
                onClick = { onSelect(t) },
                icon = { Icon(t.icon, contentDescription = t.title) },
                label = { Text(t.title) },
            )
        }
    }
}

/** Production FAB: only on the Vault route; on the Categories landing it
 * opens the add-chooser, inside a category it adds that type directly.
 * Extracted for the screenshot tests. */
@Composable
internal fun HomeFab(
    currentRoute: String,
    vaultAtLanding: Boolean,
    vaultSection: Int,
    onShowAddChooser: () -> Unit,
    onAddCard: () -> Unit,
    onAddPassword: () -> Unit,
    onAddId: () -> Unit,
    onAddNote: () -> Unit,
) {
    if (currentRoute != HomeRoutes.VAULT) return
    SmallFloatingActionButton(
        onClick = {
            if (vaultAtLanding) {
                // Categories landing: ask what to create instead
                // of always opening add-credit-card.
                onShowAddChooser()
            } else {
                when (vaultSection) {
                    0 -> onAddCard()
                    1 -> onAddPassword()
                    2 -> onAddId()
                    3 -> PickTriggerRegistry.pick()
                    4 -> onAddNote()
                    else -> PickTriggerRegistry.pick()
                }
            }
        },
    ) {
        Icon(Icons.Filled.Add, contentDescription = "Add")
    }
}

@Composable
private fun AddChooserSheet(
    onScanCard: () -> Unit,
    onPickCard: () -> Unit,
    onPickLogin: () -> Unit,
    onPickId: () -> Unit,
    onPickDoc: () -> Unit,
    onPickNote: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 32.dp),
    ) {
        Text(
            "Add to vault",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(vertical = 8.dp),
        )
        AddChooserRow(Icons.Filled.PhotoCamera, "Scan card", "Capture a card with the camera", onScanCard)
        AddChooserRow(Icons.Filled.CreditCard, "Credit Card", "Add a card", onPickCard)
        AddChooserRow(Icons.Filled.Key, "Login", "Save a username and password", onPickLogin)
        AddChooserRow(Icons.Filled.Badge, "ID", "Add an ID document", onPickId)
        AddChooserRow(
            Icons.Filled.Description,
            "Document",
            "Pick a file to store encrypted",
            onPickDoc,
        )
        AddChooserRow(Icons.Filled.NoteAlt, "Note", "Write a secure note", onPickNote)
    }
}

@Composable
private fun AddChooserRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
