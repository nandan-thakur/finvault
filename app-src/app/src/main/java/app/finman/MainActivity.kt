@file:OptIn(ExperimentalSharedTransitionApi::class)

package app.finman

import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.finman.autofill.AutofillSession
import app.finman.autofill.EXTRA_AUTOFILL_AUTH_REQUEST
import app.finman.autofill.EXTRA_AUTOFILL_SAVE
import app.finman.autofill.EXTRA_AUTOFILL_SAVE_DOMAIN
import app.finman.autofill.EXTRA_AUTOFILL_SAVE_PASSWORD
import app.finman.autofill.EXTRA_AUTOFILL_SAVE_TITLE
import app.finman.autofill.EXTRA_AUTOFILL_SAVE_UPDATE_ID
import app.finman.autofill.EXTRA_AUTOFILL_SAVE_USERNAME
import app.finman.data.FinManDatabase
import app.finman.data.PasswordEntry
import app.finman.data.VaultDao
import app.finman.security.BiometricHelper
import app.finman.util.LockPolicy
import app.finman.util.ScreenshotPolicy
import kotlinx.coroutines.launch
import androidx.metrics.performance.JankStats
import app.finman.security.FileVault
import app.finman.ui.LockScreen
import app.finman.ui.home.HomeRoutes
import app.finman.ui.home.HomeScreen
import app.finman.ui.scan.CardScanResult
import app.finman.ui.scan.CardScanScreen
import app.finman.ui.scan.IdScanResult
import app.finman.ui.scan.IdScanScreen
import app.finman.ui.theme.FinManTheme
import app.finman.ui.theme.ScreenEnter
import app.finman.ui.theme.ScreenExit
import app.finman.ui.theme.ScreenPopEnter
import app.finman.ui.theme.ScreenPopExit
import app.finman.ui.theme.ThemePrefs
import app.finman.ui.theme.isDeepBlack
import app.finman.ui.theme.isEffectivelyDark

/**
 * Single-activity app. The vault starts locked; unlocking requires biometric
 * (or device credential). Going to background locks after the auto-lock
 * timeout (default 1 minute) and closes the encrypted database to drop
 * decrypted pages from memory.
 * FLAG_SECURE blocks screenshots / recent-apps previews everywhere.
 */
class MainActivity : FragmentActivity() {

    private val widgetActionState = mutableStateOf<app.finman.widget.QuickAction?>(null)
    private fun handleWidgetIntent(intent: Intent?) {
        app.finman.widget.QuickAction.parse(intent?.getStringExtra(app.finman.widget.WidgetActions.EXTRA_ACTION))?.let {
            widgetActionState.value = it
            intent?.removeExtra(app.finman.widget.WidgetActions.EXTRA_ACTION)
        }
    }

    private val lockedState = mutableStateOf(true)
    private val lockErrorState = mutableStateOf<String?>(null)
    private val scanResultState = mutableStateOf<CardScanResult?>(null)
    private var scanToNewCard = false
    private val idScanResultState = mutableStateOf<IdScanResult?>(null)
    private var scanToNewId = false
    private var backgroundedAt: Long = 0L
    // Last tab + vault section, kept at Activity level so they survive a
    // lock/unlock cycle: locking disposes the NavHost (which is only composed
    // after unlock), so the tab cannot live in composition alone. Detail
    // destinations are NOT preserved — the DB is closed on lock, so after
    // unlock the user lands back on the last tab, not a stale detail screen.
    private val lastTabRouteState = mutableStateOf(HomeRoutes.HOME)
    private val lastVaultSectionState = mutableIntStateOf(0)
    // One-shot requests from detail screens ("take me to a tab/section").
    private val pendingTabState = mutableStateOf<String?>(null)
    private val pendingVaultSectionState = mutableStateOf<Int?>(null)
    // Autofill hand-offs from FinManAutofillService (see its EXTRA_* docs):
    // - auth request: run the biometric unlock, then finish() so the system
    //   returns to the form and re-issues the fill request.
    // - save request: confirm-and-insert UI, shown once unlocked.
    private val autofillAuthState = mutableStateOf(false)
    private val autofillSaveState = mutableStateOf<AutofillSaveRequest?>(null)

    /** Reads the autofill extras off [intent] into state (onCreate + onNewIntent). */
    private fun handleAutofillIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(EXTRA_AUTOFILL_AUTH_REQUEST, false)) {
            autofillAuthState.value = true
        }
        val token = intent.getStringExtra(app.finman.autofill.EXTRA_SAVE_TOKEN)
        val request = token?.let { app.finman.autofill.AutofillSaveRequests.take(this, it) }
        if (request != null && autofillSaveState.value == null) {
            autofillSaveState.value = AutofillSaveRequest(request.title, request.username, request.password,
                request.domain, request.updateId, request)
            intent.removeExtra(app.finman.autofill.EXTRA_SAVE_TOKEN)
        }
    }

    /** Insert the save-prompt login unless the exact same login (same
     * username, password and site) appeared in the vault meanwhile. The
     * service already deduped with domain-aware matching; this is only a
     * last-moment race guard, so it keys on the exact stored url. */
    private suspend fun insertSaveIfNew(dao: VaultDao, req: AutofillSaveRequest) {
        val alreadySaved = dao.getAllPasswords().any {
            it.username == req.username && it.password == req.password && it.url == req.domain
        }
        if (!alreadySaved) {
            dao.insertPassword(
                PasswordEntry(
                    title = req.title.ifBlank { req.domain },
                    username = req.username,
                    password = req.password,
                    url = req.domain,
                ),
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Drop staging left by an interrupted backup export/restore (process
        // death, power loss) so transient plaintext never lingers in private
        // storage across launches.
        val recoveryFailure = runCatching {
            app.finman.export.EncryptedImportStage.cleanupAbandoned(cacheDir)
            app.finman.backup.BackupFiles.cleanupStaleStaging(this)
        }.exceptionOrNull()
        if (recoveryFailure != null) {
            ScreenshotPolicy.applyTo(this)
            setContent {
                FinManTheme {
                    Surface(Modifier.fillMaxSize()) {
                        androidx.compose.foundation.layout.Column(Modifier.padding(24.dp)) {
                            Text("Vault recovery needs attention", style = MaterialTheme.typography.headlineSmall)
                            Text("An interrupted restore could not be recovered. Your safety copies were kept. Do not clear app data or uninstall FinVault. Close the app and retry after checking available storage.")
                        }
                    }
                }
            }
            return
        }
        // Diagnostic (debug builds only): record an uncaught crash to a file so
        // the next launch can show the trace for copy-out. Release builds keep
        // the system default handler only.
        if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                try {
                    java.io.File(filesDir, "last-crash.txt").writeText(
                        android.util.Log.getStackTraceString(error),
                    )
                } catch (_: Throwable) {}
                previousHandler?.uncaughtException(thread, error)
            }
        }
        handleAutofillIntent(intent)
        handleWidgetIntent(intent)
        // Edge-to-edge: the app draws behind the system bars (transparent
        // bars, no white strip) and the Scaffold's insets handle the rest.
        enableEdgeToEdge()
        // Screenshots blocked by default; user can allow via Settings (e.g. for feedback).
        ScreenshotPolicy.applyTo(this)

        // Phase 0 jitter measurement: log every janky frame to logcat under
        // FinVaultJank (duration in ms + UI states). Logcat only; nothing
        // leaves the device. Cheap no-op listener while frames are smooth.
        JankStats.createAndTrack(window) { frameData ->
            app.finman.util.JankTracker.onFrame(frameData.isJank)
            if (frameData.isJank) {
                Log.w(
                    "FinVaultJank",
                    "jank ${frameData.frameDurationUiNanos / 1_000_000}ms states=${frameData.states}",
                )
            }
        }

        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) {
                backgroundedAt = System.currentTimeMillis()
                if (LockPolicy.getTimeoutMs(this@MainActivity) == LockPolicy.IMMEDIATE) {
                    lock()
                }
            }

            override fun onStart(owner: LifecycleOwner) {
                if (backgroundedAt > 0 && !lockedState.value) {
                    val elapsed = System.currentTimeMillis() - backgroundedAt
                    if (elapsed > LockPolicy.getTimeoutMs(this@MainActivity)) {
                        lock()
                    }
                }
                backgroundedAt = 0L
            }
        })

        setContent {
            val restorePhase by app.finman.backup.VaultRestoreGate.state.collectAsState()
            if (restorePhase != app.finman.backup.VaultRestoreGate.State.Idle) {
                FinManTheme {
                    app.finman.backup.RestoreMaintenanceScreen(restorePhase, onAcknowledge = {
                        lockedState.value = true
                        app.finman.backup.VaultRestoreGate.acknowledge()
                        if (restorePhase == app.finman.backup.VaultRestoreGate.State.Complete) recreate()
                    })
                }
            } else {
                androidx.compose.runtime.DisposableEffect(Unit) {
                    app.finman.backup.VaultRestoreGate.attachUi()
                    onDispose {
                        // Release after this Compose disposal pass cancels child collectors.
                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                            app.finman.backup.VaultRestoreGate.detachUi()
                        }
                    }
                }

            val theme by ThemePrefs.flow(this@MainActivity).collectAsState()
            val systemDark = isSystemInDarkTheme()
            val darkTheme = theme.mode.isEffectivelyDark(systemDark)
            val deepBlack = theme.mode.isDeepBlack(systemDark)
            FinManTheme(darkTheme = darkTheme, accent = theme.accent, deepBlack = deepBlack) {
                // Status-bar / nav-bar icon colour follows the app theme, not
                // a fixed value: dark icons on the light (#FCFCFC) background,
                // light icons on the dark (#121212) and deep-black (#000000)
                // backgrounds. Deep Black is dark, so it takes light icons.
                // A fixed isAppearanceLightStatusBars = false would leave
                // white icons unreadable in light mode — the exact bug this fixes.
                SideEffect {
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = !darkTheme
                        isAppearanceLightNavigationBars = !darkTheme
                    }
                }
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    var crashLog by mutableStateOf(
                        if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
                            java.io.File(filesDir, "last-crash.txt")
                                .takeIf { it.exists() }
                                ?.readText()
                        } else {
                            null
                        },
                    )
                    crashLog?.let { trace ->
                        AlertDialog(
                            onDismissRequest = {},
                            title = { Text("FinVault crashed last time") },
                            text = {
                                SelectionContainer {
                                    Text(trace.take(4000), style = MaterialTheme.typography.bodySmall)
                                }
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    java.io.File(filesDir, "last-crash.txt").delete()
                                    crashLog = null
                                }) { Text("Delete and continue") }
                            },
                        )
                    }
                    val locked by lockedState
                    val lockError by lockErrorState

                    if (locked) {
                        // LockScreen owns the one-shot biometric auto-prompt
                        // (fingerprint first when a PIN is set and one is
                        // enrolled). MainActivity must not fire it too, or
                        // the prompt would appear twice.
                        LockScreen(
                            error = lockError,
                            onBiometricUnlock = { promptUnlock() },
                            onPinUnlock = { unlock() },
                        )
                    } else {
                        val nav = rememberNavController()
                        val widgetAction = widgetActionState.value
                        androidx.compose.runtime.LaunchedEffect(widgetAction) {
                            widgetAction?.let { action ->
                                nav.popBackStack("home", false)
                                if (action == app.finman.widget.QuickAction.ADD_NOTE) {
                                    nav.navigate("noteEdit") { launchSingleTop = true }
                                } else {
                                    pendingTabState.value = HomeRoutes.VAULT
                                    pendingVaultSectionState.value = action.section
                                }
                                widgetActionState.value = null
                            }
                        }
                        val scanResult by scanResultState
                        val idScanResult by idScanResultState
                        // SharedTransitionLayout wraps the NavHost (see
                        // DESIGN_LANGUAGE.md §2): item rows and detail
                        // titles share elements across destinations, and
                        // the in-tab Vault switch animates inside it too.
                        // The scope is threaded down to HomeScreen and the
                        // detail screens; each destination's own
                        // AnimatedVisibilityScope (the composable() receiver)
                        // travels with it.
                        SharedTransitionLayout {
                            NavHost(
                                navController = nav,
                                startDestination = "home",
                                enterTransition = { ScreenEnter },
                                exitTransition = { ScreenExit },
                                popEnterTransition = { ScreenPopEnter },
                                popExitTransition = { ScreenPopExit },
                            ) {
                            composable("home") {
                                HomeScreen(
                                    sharedTransitionScope = this@SharedTransitionLayout,
                                    animatedVisibilityScope = this,
                                    initialTab = lastTabRouteState.value,
                                    initialVaultSection = lastVaultSectionState.value,
                                    onTabChanged = { lastTabRouteState.value = it },
                                    onVaultSectionChanged = { lastVaultSectionState.value = it },
                                    requestedTab = pendingTabState.value,
                                    onRequestedTabConsumed = { pendingTabState.value = null },
                                    requestedVaultSection = pendingVaultSectionState.value,
                                    onRequestedVaultSectionConsumed = { pendingVaultSectionState.value = null },
                                    onOpenCard = { nav.navigate("cardDetail/$it") },
                                    onAddCard = { nav.navigate("cardEdit") },
                                    onOpenPassword = { nav.navigate("passwordDetail/$it") },
                                    onAddPassword = { nav.navigate("passwordEdit") },
                                    onOpenId = { nav.navigate("idDetail/$it") },
                                    onAddId = { nav.navigate("idEdit") },
                                    onOpenNote = { nav.navigate("noteDetail/$it") },
                                    onAddNote = { nav.navigate("noteEdit") },
                                    onOpenBank = { nav.navigate("bankDetail/$it") },
                                    onAddBank = { nav.navigate("bankEdit") },
                                    onOpenDoc = { nav.navigate("docDetail/$it") },
                                    onScanCard = {
                                        scanToNewCard = true
                                        nav.navigate("cardScan")
                                    },
                                    onLock = { lock() },
                                )
                            }
                            composable(
                                "cardDetail/{id}",
                                arguments = listOf(navArgument("id") { type = NavType.LongType }),
                            ) { backStack ->
                                val id = backStack.arguments!!.getLong("id")
                                app.finman.ui.fresh.CardDetailScreenFresh(
                                    cardId = id,
                                    onBack = { nav.popBackStack() },
                                    onEdit = { nav.navigate("cardEdit?id=$id") },
                                    currentTab = app.finman.ui.fresh.FreshTab.VAULT,
                                    onSelectTab = { tab ->
                                        pendingTabState.value = when (tab) {
                                            app.finman.ui.fresh.FreshTab.HOME -> HomeRoutes.HOME
                                            app.finman.ui.fresh.FreshTab.VAULT -> HomeRoutes.VAULT
                                            app.finman.ui.fresh.FreshTab.SETTINGS -> HomeRoutes.SETTINGS
                                        }
                                        nav.popBackStack("home", inclusive = false)
                                    },
                                )
                            }
                            composable(
                                "cardEdit?id={id}",
                                arguments = listOf(
                                    navArgument("id") {
                                        type = NavType.LongType
                                        defaultValue = -1L
                                    },
                                ),
                            ) { backStack ->
                                val id = backStack.arguments!!.getLong("id").takeIf { it != -1L }
                                app.finman.ui.fresh.CardEditScreenFresh(
                                    cardId = id,
                                    onDone = { nav.popBackStack() },
                                    onBack = { nav.popBackStack() },
                                    onScanClick = { nav.navigate("cardScan") },
                                    scanResult = scanResult,
                                    onScanConsumed = { scanResultState.value = null },
                                )
                            }
                            composable("cardScan") {
                                CardScanScreen(
                                    onResult = { result ->
                                        scanResultState.value = result
                                        if (scanToNewCard) {
                                            scanToNewCard = false
                                            nav.navigate("cardEdit")
                                        } else {
                                            nav.popBackStack()
                                        }
                                    },
                                    onCancel = {
                                        scanToNewCard = false
                                        nav.popBackStack()
                                    },
                                )
                            }
                            composable(
                                "passwordDetail/{id}",
                                arguments = listOf(navArgument("id") { type = NavType.LongType }),
                            ) { backStack ->
                                val id = backStack.arguments!!.getLong("id")
                                app.finman.ui.fresh.PasswordDetailScreenFresh(
                                    passwordId = id,
                                    onBack = { nav.popBackStack() },
                                    onEdit = { nav.navigate("passwordEdit?id=$id") },
                                    onOpenLogins = {
                                        pendingVaultSectionState.value = 1
                                        pendingTabState.value = HomeRoutes.VAULT
                                        nav.popBackStack("home", inclusive = false)
                                    },
                                    currentTab = app.finman.ui.fresh.FreshTab.VAULT,
                                    onSelectTab = { tab ->
                                        pendingTabState.value = when (tab) {
                                            app.finman.ui.fresh.FreshTab.HOME -> HomeRoutes.HOME
                                            app.finman.ui.fresh.FreshTab.VAULT -> HomeRoutes.VAULT
                                            app.finman.ui.fresh.FreshTab.SETTINGS -> HomeRoutes.SETTINGS
                                        }
                                        nav.popBackStack("home", inclusive = false)
                                    },
                                )
                            }
                            composable(
                                "passwordEdit?id={id}",
                                arguments = listOf(
                                    navArgument("id") {
                                        type = NavType.LongType
                                        defaultValue = -1L
                                    },
                                ),
                            ) { backStack ->
                                val id = backStack.arguments!!.getLong("id").takeIf { it != -1L }
                                app.finman.ui.fresh.PasswordEditScreenFresh(
                                    passwordId = id,
                                    onDone = { nav.popBackStack() },
                                    onBack = { nav.popBackStack() },
                                )
                            }
                            composable(
                                "bankDetail/{id}",
                                arguments = listOf(navArgument("id") { type = NavType.LongType }),
                            ) { backStack ->
                                val id = backStack.arguments!!.getLong("id")
                                app.finman.ui.fresh.BankDetailScreenFresh(
                                    bankId = id,
                                    onBack = { nav.popBackStack() },
                                    onEdit = { nav.navigate("bankEdit?id=$id") },
                                    currentTab = app.finman.ui.fresh.FreshTab.VAULT,
                                    onSelectTab = { tab ->
                                        pendingTabState.value = when (tab) {
                                            app.finman.ui.fresh.FreshTab.HOME -> HomeRoutes.HOME
                                            app.finman.ui.fresh.FreshTab.VAULT -> HomeRoutes.VAULT
                                            app.finman.ui.fresh.FreshTab.SETTINGS -> HomeRoutes.SETTINGS
                                        }
                                        nav.popBackStack("home", inclusive = false)
                                    },
                                )
                            }
                            composable(
                                "bankEdit?id={id}",
                                arguments = listOf(
                                    navArgument("id") {
                                        type = NavType.LongType
                                        defaultValue = -1L
                                    },
                                ),
                            ) { backStack ->
                                val id = backStack.arguments!!.getLong("id").takeIf { it != -1L }
                                app.finman.ui.fresh.BankEditScreenFresh(
                                    bankId = id,
                                    onDone = { nav.popBackStack() },
                                    onBack = { nav.popBackStack() },
                                )
                            }
                            composable(
                                "noteDetail/{id}",
                                arguments = listOf(navArgument("id") { type = NavType.LongType }),
                            ) { backStack ->
                                val id = backStack.arguments!!.getLong("id")
                                app.finman.ui.fresh.NoteDetailScreenFresh(
                                    noteId = id,
                                    onBack = { nav.popBackStack() },
                                    onEdit = { nav.navigate("noteEdit?id=$id") },
                                    currentTab = app.finman.ui.fresh.FreshTab.VAULT,
                                    onSelectTab = { tab ->
                                        pendingTabState.value = when (tab) {
                                            app.finman.ui.fresh.FreshTab.HOME -> HomeRoutes.HOME
                                            app.finman.ui.fresh.FreshTab.VAULT -> HomeRoutes.VAULT
                                            app.finman.ui.fresh.FreshTab.SETTINGS -> HomeRoutes.SETTINGS
                                        }
                                        nav.popBackStack("home", inclusive = false)
                                    },
                                )
                            }
                            composable(
                                "docDetail/{id}",
                                arguments = listOf(navArgument("id") { type = NavType.LongType }),
                            ) { backStack ->
                                val id = backStack.arguments!!.getLong("id")
                                app.finman.ui.fresh.DocumentDetailScreenFresh(
                                    docId = id,
                                    onBack = { nav.popBackStack() },
                                    currentTab = app.finman.ui.fresh.FreshTab.VAULT,
                                    onSelectTab = { tab ->
                                        pendingTabState.value = when (tab) {
                                            app.finman.ui.fresh.FreshTab.HOME -> HomeRoutes.HOME
                                            app.finman.ui.fresh.FreshTab.VAULT -> HomeRoutes.VAULT
                                            app.finman.ui.fresh.FreshTab.SETTINGS -> HomeRoutes.SETTINGS
                                        }
                                        nav.popBackStack("home", inclusive = false)
                                    },
                                )
                            }
                            composable(
                                "noteEdit?id={id}",
                                arguments = listOf(
                                    navArgument("id") {
                                        type = NavType.LongType
                                        defaultValue = -1L
                                    },
                                ),
                            ) { backStack ->
                                val id = backStack.arguments!!.getLong("id").takeIf { it != -1L }
                                app.finman.ui.fresh.NoteEditScreenFresh(
                                    noteId = id,
                                    onDone = { nav.popBackStack() },
                                    onBack = { nav.popBackStack() },
                                )
                            }
                            composable(
                                "idDetail/{id}",
                                arguments = listOf(navArgument("id") { type = NavType.LongType }),
                            ) { backStack ->
                                val id = backStack.arguments!!.getLong("id")
                                app.finman.ui.fresh.IdDetailScreenFresh(
                                    idEntryId = id,
                                    onBack = { nav.popBackStack() },
                                    onEdit = { nav.navigate("idEdit?id=$id") },
                                    currentTab = app.finman.ui.fresh.FreshTab.VAULT,
                                    onSelectTab = { tab ->
                                        pendingTabState.value = when (tab) {
                                            app.finman.ui.fresh.FreshTab.HOME -> HomeRoutes.HOME
                                            app.finman.ui.fresh.FreshTab.VAULT -> HomeRoutes.VAULT
                                            app.finman.ui.fresh.FreshTab.SETTINGS -> HomeRoutes.SETTINGS
                                        }
                                        nav.popBackStack("home", inclusive = false)
                                    },
                                )
                            }
                            composable("idScan") {
                                IdScanScreen(
                                    onResult = { result ->
                                        idScanResultState.value = result
                                        if (scanToNewId) {
                                            scanToNewId = false
                                            nav.navigate("idEdit")
                                        } else {
                                            nav.popBackStack()
                                        }
                                    },
                                    onCancel = {
                                        scanToNewId = false
                                        nav.popBackStack()
                                    },
                                )
                            }
                            composable(
                                "idEdit?id={id}",
                                arguments = listOf(
                                    navArgument("id") {
                                        type = NavType.LongType
                                        defaultValue = -1L
                                    },
                                ),
                            ) { backStack ->
                                val id = backStack.arguments!!.getLong("id").takeIf { it != -1L }
                                app.finman.ui.fresh.IdEditScreenFresh(
                                    idEntryId = id,
                                    onDone = { nav.popBackStack() },
                                    onBack = { nav.popBackStack() },
                                    onScanClick = { nav.navigate("idScan") },
                                    scanResult = idScanResult,
                                    onScanConsumed = { idScanResultState.value = null },
                                )
                            }
                            }
                        }
                    }

                    // Autofill save prompt: shown once unlocked, over the
                    // home content. Nothing is written until the user
                    // confirms; either way we finish() afterwards so the
                    // user lands back in the app that asked to save.
                    // When the service found this username already saved
                    // for the site with a different password, the dialog
                    // offers an UPDATE of that entry instead of a
                    // duplicate insert.
                    val saveRequest by autofillSaveState
                    if (!locked && saveRequest != null) {
                        val req = saveRequest!!
                        val isUpdate = req.updateEntryId != -1L
                        AlertDialog(
                            onDismissRequest = {
                                autofillSaveState.value = null
                                finish()
                            },
                            title = { Text(if (isUpdate) "Update saved login?" else "Save this login?") },
                            text = {
                                androidx.compose.foundation.layout.Column {
                                    Text(
                                        req.title.ifBlank { req.domain },
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Text("Requested by ${req.source.origin.packageName}", style = MaterialTheme.typography.bodySmall)
                                    if (req.username.isNotEmpty()) {
                                        Text(req.username)
                                    }
                                    if (req.domain.isNotEmpty()) {
                                        Text(
                                            req.domain,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Text(
                                        "•".repeat(req.password.length.coerceAtLeast(4)),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (isUpdate) {
                                        Text(
                                            "This username already has a saved password here. Updating replaces the old password.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    autofillSaveState.value = null
                                    lifecycleScope.launch {
                                        val saved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                            app.finman.backup.BackupOperations.exclusive {
                                                if (!app.finman.autofill.AutofillSaveRequests.valid(this@MainActivity, req.source) ||
                                                    !AutofillSession.isActive(this@MainActivity)) false
                                                else kotlinx.coroutines.runBlocking {
                                        val dao = FinManDatabase.get(this@MainActivity).vaultDao()
                                        if (isUpdate) {
                                            val existing = dao.getPassword(req.updateEntryId)
                                            if (existing != null) {
                                                if (!app.finman.autofill.AutofillSaveRequests.canUpdate(this@MainActivity, req.source, existing)) return@runBlocking false
                                                dao.updatePassword(
                                                    existing.copy(
                                                        password = req.password,
                                                        updatedAt = System.currentTimeMillis(),
                                                    ),
                                                )
                                            } else {
                                                // Entry vanished after the prompt
                                                // was built; save as new instead.
                                                insertSaveIfNew(dao, req)
                                            }
                                        } else {
                                            insertSaveIfNew(dao, req)
                                        }
                                                    true
                                                }
                                            }
                                        }
                                        if (!saved) android.widget.Toast.makeText(this@MainActivity,
                                            "Autofill request expired or changed. Return to the form and try again.", android.widget.Toast.LENGTH_LONG).show()
                                        finish()
                                    }
                                }) { Text(if (isUpdate) "Update" else "Save") }
                            },
                            dismissButton = {
                                TextButton(onClick = {
                                    autofillSaveState.value = null
                                    finish()
                                }) { Text("Don't save") }
                            },
                        )
                    }
                }
            }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAutofillIntent(intent)
        handleWidgetIntent(intent)
    }

    /** Shared unlock success path: biometric prompt and PIN pad both land here. */
    private fun unlock() {
        lockedState.value = false
        lockErrorState.value = null
        AutofillSession.refresh(this)
        if (autofillAuthState.value) {
            // Locked-autofill contract: the unlock refreshed the
            // session, so finish() and let the system return to the
            // form — it re-issues the fill request, which now succeeds.
            autofillAuthState.value = false
            finish()
        }
    }

    private fun promptUnlock() {
        lockErrorState.value = null
        BiometricHelper.authenticate(
            activity = this,
            onSuccess = { unlock() },
            onError = { msg ->
                if (autofillAuthState.value) {
                    // Any failure/cancel in auth mode just returns to the form;
                    // the user can open the app normally instead.
                    autofillAuthState.value = false
                    finish()
                    return@authenticate
                }
                // "User canceled" style dismissals shouldn't look like errors.
                lockErrorState.value = msg.takeIf { !msg.contains("cancel", ignoreCase = true) }
            },
        )
    }

    private fun lock() {
        if (lockedState.value) return
        lockedState.value = true
        FinManDatabase.close()
        FileVault.wipeCache(this)
        AutofillSession.invalidate(this)
    }
}

/** Values carried by the autofill save-prompt intent (see FinManAutofillService). */
private data class AutofillSaveRequest(
    val title: String,
    val username: String,
    val password: String,
    val domain: String,
    /** Id of the entry to update, or -1 when this is a brand-new login. */
    val updateEntryId: Long = -1L,
    val source: app.finman.autofill.AutofillSaveRequests.Request,
)
