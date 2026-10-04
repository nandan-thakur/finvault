package app.finman

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.finman.data.FinManDatabase
import app.finman.security.BiometricHelper
import app.finman.util.LockPolicy
import app.finman.util.ScreenshotPolicy
import app.finman.autofill.AutofillSession
import app.finman.security.FileVault
import app.finman.ui.LockScreen
import app.finman.ui.cards.CardDetailScreen
import app.finman.ui.cards.CardEditScreen
import app.finman.ui.home.HomeScreen
import app.finman.ui.ids.IdDetailScreen
import app.finman.ui.ids.IdEditScreen
import app.finman.ui.nfc.NfcReadScreen
import app.finman.ui.passwords.PasswordDetailScreen
import app.finman.ui.passwords.PasswordEditScreen
import app.finman.ui.scan.CardScanResult
import app.finman.ui.scan.CardScanScreen
import app.finman.ui.scan.IdScanResult
import app.finman.ui.scan.IdScanScreen
import app.finman.ui.theme.FinManTheme

/**
 * Single-activity app. The vault starts locked; unlocking requires biometric
 * (or device credential). Going to background locks after the auto-lock
 * timeout (default 1 minute) and closes the encrypted database to drop
 * decrypted pages from memory.
 * FLAG_SECURE blocks screenshots / recent-apps previews everywhere.
 */
class MainActivity : FragmentActivity() {

    private val lockedState = mutableStateOf(true)
    private val lockErrorState = mutableStateOf<String?>(null)
    private val scanResultState = mutableStateOf<CardScanResult?>(null)
    private var scanToNewCard = false
    private val idScanResultState = mutableStateOf<IdScanResult?>(null)
    private var scanToNewId = false
    private var backgroundedAt: Long = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Screenshots blocked by default; user can allow via Settings (e.g. for feedback).
        ScreenshotPolicy.applyTo(this)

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
            FinManTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    val locked by lockedState
                    val lockError by lockErrorState

                    // Auto-prompt biometric on first composition.
                    LaunchedEffect(Unit) {
                        if (locked) promptUnlock()
                    }

                    if (locked) {
                        LockScreen(error = lockError, onUnlock = { promptUnlock() })
                    } else {
                        val nav = rememberNavController()
                        val scanResult by scanResultState
                        val idScanResult by idScanResultState
                        NavHost(navController = nav, startDestination = "home") {
                            composable("home") {
                                HomeScreen(
                                    onOpenCard = { nav.navigate("cardDetail/$it") },
                                    onAddCard = { nav.navigate("cardEdit") },
                                    onOpenPassword = { nav.navigate("passwordDetail/$it") },
                                    onAddPassword = { nav.navigate("passwordEdit") },
                                    onOpenId = { nav.navigate("idDetail/$it") },
                                    onAddId = { nav.navigate("idEdit") },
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
                                CardDetailScreen(
                                    cardId = id,
                                    onBack = { nav.popBackStack() },
                                    onEdit = { nav.navigate("cardEdit?id=$id") },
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
                                CardEditScreen(
                                    cardId = id,
                                    onDone = { nav.popBackStack() },
                                    onBack = { nav.popBackStack() },
                                    onScanClick = { nav.navigate("cardScan") },
                                    onNfcClick = { nav.navigate("nfcRead") },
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
                            composable("nfcRead") {
                                NfcReadScreen(
                                    onResult = { result ->
                                        scanResultState.value = result
                                        nav.popBackStack()
                                    },
                                    onCancel = { nav.popBackStack() },
                                )
                            }
                            composable(
                                "passwordDetail/{id}",
                                arguments = listOf(navArgument("id") { type = NavType.LongType }),
                            ) { backStack ->
                                val id = backStack.arguments!!.getLong("id")
                                PasswordDetailScreen(
                                    passwordId = id,
                                    onBack = { nav.popBackStack() },
                                    onEdit = { nav.navigate("passwordEdit?id=$id") },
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
                                PasswordEditScreen(
                                    passwordId = id,
                                    onDone = { nav.popBackStack() },
                                    onBack = { nav.popBackStack() },
                                )
                            }
                            composable(
                                "idDetail/{id}",
                                arguments = listOf(navArgument("id") { type = NavType.LongType }),
                            ) { backStack ->
                                val id = backStack.arguments!!.getLong("id")
                                IdDetailScreen(
                                    idEntryId = id,
                                    onBack = { nav.popBackStack() },
                                    onEdit = { nav.navigate("idEdit?id=$id") },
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
                                IdEditScreen(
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
            }
        }
    }

    private fun promptUnlock() {
        lockErrorState.value = null
        BiometricHelper.authenticate(
            activity = this,
            onSuccess = {
                lockedState.value = false
                lockErrorState.value = null
                AutofillSession.refresh(this)
            },
            onError = { msg ->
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
