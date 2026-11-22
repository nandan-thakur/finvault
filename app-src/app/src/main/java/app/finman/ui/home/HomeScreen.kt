package app.finman.ui.home

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.finman.ui.fresh.DocumentPickerHostFresh
import app.finman.ui.fresh.CustomizeHomeScreenFresh
import app.finman.ui.fresh.FreshBottomBar
import app.finman.ui.fresh.FreshTab
import app.finman.ui.fresh.HomeTabFresh
import app.finman.ui.fresh.ProfilePrefs
import app.finman.ui.fresh.ProfileScreenFresh
import app.finman.ui.fresh.TabTopBar
import app.finman.ui.fresh.VaultKind
import app.finman.ui.fresh.VaultTabFresh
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
    const val PROFILE = "profile"
    const val CUSTOMIZE_HOME = "customize_home"
}

/** Settings drill-in routes (nested, bottom bar stays visible). */
object SettingsRoutes {
    const val SECURITY = "settings/security"
    const val AUTOFILL = "settings/autofill"
    const val APPEARANCE = "settings/appearance"
    const val HOME = "settings/home"
    const val BACKUP = "settings/backup"
    const val DIAGNOSTICS = "settings/diagnostics"
    const val ABOUT = "settings/about"
}

private fun tabForRoute(route: String?): FreshTab = when {
    route == HomeRoutes.VAULT -> FreshTab.VAULT
    route == HomeRoutes.SETTINGS || route?.startsWith("settings/") == true -> FreshTab.SETTINGS
    else -> FreshTab.HOME
}

/**
 * Main screen: Home / Vault / Settings as nested NavHost destinations plus
 * the pushed Profile / Customise Home / settings drill-in screens. The
 * fresh top bar (brand mark, edit, lock, avatar) sits on the three tab
 * roots; pushed screens carry their own back bars. The three-tab bottom
 * bar stays visible on every nested destination.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun HomeScreen(
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    initialTab: String = HomeRoutes.HOME,
    initialVaultSection: Int = 0,
    requestedTab: String? = null,
    onRequestedTabConsumed: () -> Unit = {},
    requestedVaultSection: Int? = null,
    onRequestedVaultSectionConsumed: () -> Unit = {},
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
    onOpenBank: (Long) -> Unit,
    onAddBank: () -> Unit,
    onOpenDoc: (Long) -> Unit = {},
    onScanCard: () -> Unit,
    onLock: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val tabNav = rememberNavController()
    val backStackEntry by tabNav.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: HomeRoutes.HOME

    var vaultSection by rememberSaveable { mutableIntStateOf(initialVaultSection.coerceIn(0, 5)) }
    var requestedSection by rememberSaveable {
        mutableIntStateOf(if (initialTab == HomeRoutes.VAULT) initialVaultSection.coerceIn(0, 5) else -1)
    }
    var vaultResetToken by rememberSaveable { mutableIntStateOf(0) }
    var vaultSearchToken by rememberSaveable { mutableIntStateOf(0) }
    var vaultAtLanding by rememberSaveable { mutableStateOf(initialTab != HomeRoutes.VAULT) }
    var vaultSearching by rememberSaveable { mutableStateOf(false) }
    var pendingDocPick by rememberSaveable { mutableStateOf(false) }

    // Restore the tab the user was on before a lock/unlock cycle. This
    // must run only for a genuinely fresh shell: the saveable flag below
    // survives this screen being covered by a pushed detail destination
    // (its state is kept in the outer back-stack entry and restored on
    // pop), so without the guard the restore would re-run on every return
    // from a detail screen, replacing the Vault tab's entry and resetting
    // it to the landing instead of the list the user came from. After a
    // real lock/unlock the NavHost is disposed and the flag is lost, so
    // the restore still runs there.
    var initialRestoreDone by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!initialRestoreDone && initialTab != HomeRoutes.HOME) {
            initialRestoreDone = true
            tabNav.navigate(when (tabForRoute(initialTab)) {
                FreshTab.HOME -> HomeRoutes.HOME
                FreshTab.VAULT -> HomeRoutes.VAULT
                FreshTab.SETTINGS -> HomeRoutes.SETTINGS
            }) {
                popUpTo(HomeRoutes.HOME) { saveState = false }
                launchSingleTop = true
                restoreState = false
            }
        } else {
            initialRestoreDone = true
        }
    }
    LaunchedEffect(currentRoute) { onTabChanged(when (tabForRoute(currentRoute)) {
        FreshTab.HOME -> HomeRoutes.HOME
        FreshTab.VAULT -> HomeRoutes.VAULT
        FreshTab.SETTINGS -> HomeRoutes.SETTINGS
    }) }
    LaunchedEffect(vaultSection) { onVaultSectionChanged(vaultSection) }
    LaunchedEffect(requestedTab) {
        if (requestedTab != null) {
            val tab = when (requestedTab) {
                HomeRoutes.VAULT -> FreshTab.VAULT
                HomeRoutes.SETTINGS -> FreshTab.SETTINGS
                else -> FreshTab.HOME
            }
            val targetRoute = when (tab) {
                FreshTab.HOME -> HomeRoutes.HOME
                FreshTab.VAULT -> HomeRoutes.VAULT
                FreshTab.SETTINGS -> HomeRoutes.SETTINGS
            }
            // A warm category shortcut must not pop/recreate the current Vault
            // destination while its one-shot section request is being consumed.
            if (currentRoute != targetRoute) {
                tabNav.navigate(targetRoute) {
                    popUpTo(HomeRoutes.HOME) { saveState = false }
                    launchSingleTop = true
                    restoreState = false
                }
            }
            onRequestedTabConsumed()
        }
    }
    LaunchedEffect(requestedVaultSection) {
        requestedVaultSection?.let { section ->
            vaultSection = section
            requestedSection = section
            onRequestedVaultSectionConsumed()
        }
    }

    fun selectTab(tab: FreshTab) {
        val route = when (tab) {
            FreshTab.HOME -> HomeRoutes.HOME
            FreshTab.VAULT -> HomeRoutes.VAULT
            FreshTab.SETTINGS -> HomeRoutes.SETTINGS
        }
        if (tab == FreshTab.VAULT && requestedSection == -1) {
            vaultResetToken++
        }
        tabNav.navigate(route) {
            popUpTo(HomeRoutes.HOME) { saveState = false }
            launchSingleTop = true
            restoreState = false
        }
    }
    fun showMessage(msg: String) {
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }
    fun openItem(kind: VaultKind, id: Long) {
        when (kind) {
            VaultKind.CARD -> onOpenCard(id)
            VaultKind.LOGIN -> onOpenPassword(id)
            VaultKind.ID -> onOpenId(id)
            VaultKind.NOTE -> onOpenNote(id)
            VaultKind.BANK -> onOpenBank(id)
            VaultKind.DOC -> onOpenDoc(id)
        }
    }
    fun quickAdd(kind: VaultKind) {
        when (kind) {
            VaultKind.CARD -> onAddCard()
            VaultKind.LOGIN -> onAddPassword()
            VaultKind.ID -> onAddId()
            VaultKind.NOTE -> onAddNote()
            VaultKind.BANK -> onAddBank()
            VaultKind.DOC -> {
                vaultSection = 3
                requestedSection = 3
                pendingDocPick = true
                if (currentRoute != HomeRoutes.VAULT) selectTab(FreshTab.VAULT)
            }
        }
    }

    // One stable standalone picker, not one per animated Vault entry.
    // A same-tab document add must not replace the category back stack.
    DocumentPickerHostFresh(
        autoPick = pendingDocPick,
        onPickConsumed = { pendingDocPick = false },
        onSaved = {
            vaultSection = 3
            requestedSection = 3
        },
        onMessage = ::showMessage,
    )

    val isTabRoot = currentRoute == HomeRoutes.HOME ||
        currentRoute == HomeRoutes.SETTINGS ||
        (currentRoute == HomeRoutes.VAULT && vaultAtLanding && !vaultSearching)

    Column(modifier = Modifier.fillMaxSize()) {
        if (isTabRoot) {
            TabTopBar(
                profileInitial = ProfilePrefs.initial(context),
                onLock = onLock,
                onProfile = { tabNav.navigate(HomeRoutes.PROFILE) },
                lockIcon = Icons.Outlined.Lock,
                onEditHome = if (currentRoute == HomeRoutes.HOME) {
                    { tabNav.navigate(HomeRoutes.CUSTOMIZE_HOME) }
                } else {
                    null
                },
                editIcon = Icons.Outlined.Edit,
            )
        }
        Box(modifier = Modifier.weight(1f)) {
            NavHost(
                navController = tabNav,
                startDestination = HomeRoutes.HOME,
                modifier = Modifier.fillMaxSize(),
                enterTransition = { ScreenEnter },
                exitTransition = { ScreenExit },
                popEnterTransition = { ScreenPopEnter },
                popExitTransition = { ScreenPopExit },
            ) {
                composable(HomeRoutes.HOME) {
                    HomeTabFresh(
                        onOpenSearch = {
                            vaultSearchToken++
                            selectTab(FreshTab.VAULT)
                        },
                        onAdd = ::quickAdd,
                        onOpenItem = ::openItem,
                        onOpenVaultSection = { section ->
                            vaultSection = section
                            requestedSection = section
                            selectTab(FreshTab.VAULT)
                        },
                        onOpenSecurity = { selectTab(FreshTab.SETTINGS); tabNav.navigate(SettingsRoutes.SECURITY) },
                        onOpenBackup = { selectTab(FreshTab.SETTINGS); tabNav.navigate(SettingsRoutes.BACKUP) },
                    )
                }
                composable(HomeRoutes.VAULT) {
                    VaultTabFresh(
                        requestedSection = requestedSection,
                        onRequestedSectionConsumed = { requestedSection = -1 },
                        resetToken = vaultResetToken,
                        searchToken = vaultSearchToken,
                        onSectionChange = { section ->
                            if (section >= 0) {
                                vaultSection = section
                                vaultAtLanding = false
                            } else {
                                vaultAtLanding = true
                            }
                        },
                        onSearchingChange = { vaultSearching = it },
                        onOpenItem = ::openItem,
                        onAdd = ::quickAdd,
                        onShowMessage = ::showMessage,
                    )
                }
                composable(HomeRoutes.SETTINGS) {
                    app.finman.ui.fresh.SettingsLandingFresh(
                        onOpenSection = { dest -> tabNav.navigate(dest) },
                        onLock = onLock,
                    )
                }
                composable("settings/widgets") {
                    app.finman.widget.WidgetSettingsRoute(onBack = { tabNav.popBackStack() })
                }
                composable(SettingsRoutes.SECURITY) {
                    app.finman.ui.fresh.SecurityScreenFresh(
                        onBack = { tabNav.popBackStack() },
                        onLock = onLock,
                    )
                }
                composable(SettingsRoutes.AUTOFILL) {
                    app.finman.ui.fresh.AutofillScreenFresh(
                        onBack = { tabNav.popBackStack() },
                    )
                }
                composable(SettingsRoutes.APPEARANCE) {
                    app.finman.ui.fresh.AppearanceScreenFresh(
                        onBack = { tabNav.popBackStack() },
                    )
                }
                composable(SettingsRoutes.BACKUP) {
                    app.finman.ui.fresh.VaultDataScreenFresh(
                        onBack = { tabNav.popBackStack() },
                    )
                }
                composable(SettingsRoutes.DIAGNOSTICS) {
                    app.finman.ui.fresh.DiagnosticsScreenFresh(
                        onBack = { tabNav.popBackStack() },
                    )
                }
                composable(SettingsRoutes.ABOUT) {
                    app.finman.ui.fresh.AboutScreenFresh(
                        onBack = { tabNav.popBackStack() },
                        onLock = onLock,
                    )
                }
                composable(HomeRoutes.PROFILE) {
                    Column(Modifier.fillMaxSize()) {
                        app.finman.ui.fresh.BackTopBar(
                            onBack = { tabNav.popBackStack() },
                            crumb = "Home",
                        )
                        ProfileScreenFresh(
                            onBack = { tabNav.popBackStack() },
                            onOpenSecurity = { selectTab(FreshTab.SETTINGS); tabNav.navigate(SettingsRoutes.SECURITY) },
                            onOpenBackup = { selectTab(FreshTab.SETTINGS); tabNav.navigate(SettingsRoutes.BACKUP) },
                            onLock = onLock,
                        )
                    }
                }
                composable(HomeRoutes.CUSTOMIZE_HOME) {
                    Column(Modifier.fillMaxSize()) {
                        app.finman.ui.fresh.BackTopBar(
                            onBack = { tabNav.popBackStack() },
                            crumb = "Home",
                        )
                        CustomizeHomeScreenFresh()
                    }
                }
            }
            if (currentRoute == HomeRoutes.HOME || currentRoute == HomeRoutes.VAULT) {
                app.finman.ui.fresh.VaultAddMenu(
                    onAdd = ::quickAdd,
                    contextualKind = if (currentRoute == HomeRoutes.VAULT && !vaultAtLanding && !vaultSearching) VaultKind.entries.getOrNull(vaultSection) else null,
                    modifier = Modifier.align(Alignment.BottomEnd),
                )
            }
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
        FreshBottomBar(
            current = tabForRoute(currentRoute),
            onSelect = ::selectTab,
        )
    }
}
