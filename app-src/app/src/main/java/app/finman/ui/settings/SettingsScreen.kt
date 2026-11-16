package app.finman.ui.settings

import android.app.Activity
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.finman.autofill.AutofillSession
import app.finman.autofill.isAutofillEnabled
import app.finman.backup.BackupFiles
import app.finman.security.PinManager
import app.finman.ui.PinDots
import app.finman.ui.PinPad
import app.finman.ui.backup.BackupSection
import app.finman.ui.backup.PassphraseDialog
import app.finman.ui.components.FieldSpacer
import app.finman.ui.components.GroupedCard
import app.finman.ui.theme.ThemeAccent
import app.finman.ui.theme.ThemeMode
import app.finman.ui.theme.ThemePrefs
import app.finman.util.ClipboardClearPrefs
import app.finman.util.LockPolicy
import app.finman.util.ScreenshotPolicy
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Runs [onResume] every time this composable's activity resumes. */
@Composable
private fun OnResumeEffect(onResume: () -> Unit) {
    val activity = LocalContext.current as? ComponentActivity
    DisposableEffect(activity) {
        val lifecycle = activity?.lifecycle ?: return@DisposableEffect onDispose {}
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) onResume()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
}

private fun isFingerprintEnrolled(context: android.content.Context): Boolean =
    BiometricManager.from(context).canAuthenticate(BIOMETRIC_STRONG) ==
        BiometricManager.BIOMETRIC_SUCCESS

private fun openBiometricEnrol(context: android.content.Context) {
    val enrol = Intent(Settings.ACTION_BIOMETRIC_ENROLL).apply {
        putExtra(Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED, BIOMETRIC_STRONG)
    }
    try {
        context.startActivity(enrol)
    } catch (e: Exception) {
        context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
    }
}

/**
 * Settings, grouped Bitwarden-style: Security (unlock methods, auto-lock),
 * Autofill (service status, session window, clipboard clearing),
 * Appearance (theme mode, accent), Data (backup, import), About.
 * Only settings the app actually honours are shown — no stubs.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(showBack: Boolean = true, onBack: () -> Unit = {}) {
    val context = LocalContext.current
    val activity = context as? Activity
    // "Allow screenshots" is a debug-only affordance: it is hidden entirely
    // in release builds (no BuildConfig — buildFeatures.buildConfig is off —
    // so the debuggable flag is checked at runtime instead). A release
    // build that somehow has it on gets forced back off below.
    val isDebuggable = remember {
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }
    var screenshotsAllowed by remember { mutableStateOf(ScreenshotPolicy.isAllowed(context)) }
    var lockTimeout by remember { mutableStateOf(LockPolicy.getTimeoutMs(context)) }
    var lockSheetOpen by remember { mutableStateOf(false) }
    var fingerprintEnrolled by remember { mutableStateOf(isFingerprintEnrolled(context)) }
    var pinSet by remember { mutableStateOf(PinManager.isPinSet(context)) }
    var pinFlow by remember { mutableStateOf<PinFlow?>(null) }
    var autofillOn by remember { mutableStateOf(isAutofillEnabled(context)) }
    var autofillWindow by remember { mutableStateOf(AutofillSession.windowMs(context)) }
    var autofillSheetOpen by remember { mutableStateOf(false) }
    var clearDelay by remember { mutableStateOf(ClipboardClearPrefs.clearDelayMs(context)) }
    var clearSheetOpen by remember { mutableStateOf(false) }
    val themeSettings by ThemePrefs.flow(context).collectAsState()

    LaunchedEffect(isDebuggable) {
        if (!isDebuggable && ScreenshotPolicy.isAllowed(context)) {
            ScreenshotPolicy.setAllowed(context, false)
            screenshotsAllowed = false
            activity?.let { ScreenshotPolicy.applyTo(it) }
        }
    }
    // Autofill status / enrolment flips on return from system settings.
    OnResumeEffect {
        autofillOn = isAutofillEnabled(context)
        fingerprintEnrolled = isFingerprintEnrolled(context)
        pinSet = PinManager.isPinSet(context)
        autofillWindow = AutofillSession.windowMs(context)
        clearDelay = ClipboardClearPrefs.clearDelayMs(context)
    }

    // Manual file backup state
    var showExportPass by remember { mutableStateOf(false) }
    var exportPassphrase by remember { mutableStateOf<String?>(null) }
    var importUri by remember { mutableStateOf<Uri?>(null) }
    var fileStatus by remember { mutableStateOf<String?>(null) }
    var fileWorking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val exportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        val pass = exportPassphrase
        exportPassphrase = null
        if (uri == null || pass == null) return@rememberLauncherForActivityResult
        fileWorking = true
        scope.launch(Dispatchers.IO) {
            val result = try {
                BackupFiles.exportTo(context, uri, pass)
            } catch (e: Exception) {
                "Export failed: ${e.message}"
            }
            withContext(Dispatchers.Main) {
                fileWorking = false
                fileStatus = result
            }
        }
    }
    val importPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) importUri = uri
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (showBack) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text("Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            SettingsSection("Security") {
                // Fingerprint — enrolled status; "Set up" opens system enrolment.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Fingerprint", fontWeight = FontWeight.Medium)
                        Text(
                            if (fingerprintEnrolled) "On — fingerprint enrolled"
                            else "Not set up",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (fingerprintEnrolled) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!fingerprintEnrolled) {
                        OutlinedButton(onClick = { openBiometricEnrol(context) }) {
                            Text("Set up")
                        }
                    }
                }
                FieldSpacer()
                // PIN — setup / change / remove via bottom sheets with PinPad.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("PIN", fontWeight = FontWeight.Medium)
                        Text(
                            if (pinSet) "A PIN is set"
                            else "Not set up — unlock with a 4–8 digit PIN",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (pinSet) {
                        TextButton(onClick = { pinFlow = PinFlow.CHANGE }) { Text("Change") }
                        TextButton(onClick = { pinFlow = PinFlow.REMOVE }) { Text("Remove") }
                    } else {
                        OutlinedButton(onClick = { pinFlow = PinFlow.SETUP }) {
                            Text("Set up")
                        }
                    }
                }
                FieldSpacer()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { lockSheetOpen = true }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-lock", fontWeight = FontWeight.Medium)
                        Text(
                            "Lock the vault after leaving the app.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        LockPolicy.labelFor(lockTimeout),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (isDebuggable) {
                    FieldSpacer()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Allow screenshots", fontWeight = FontWeight.Medium)
                            Text(
                                "Debug builds only — for sharing UI feedback.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = screenshotsAllowed,
                            onCheckedChange = { checked ->
                                screenshotsAllowed = checked
                                ScreenshotPolicy.setAllowed(context, checked)
                                activity?.let { ScreenshotPolicy.applyTo(it) }
                            },
                        )
                    }
                }
            }

            SettingsSection("Autofill") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Autofill service", fontWeight = FontWeight.Medium)
                        Text(
                            if (autofillOn) "Active — FinMan fills logins and cards."
                            else "FinMan is not the autofill service yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (autofillOn) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(
                                Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE,
                            ).setData(Uri.parse("package:${context.packageName}"))
                            context.startActivity(intent)
                        },
                    ) {
                        Text(if (autofillOn) "Change" else "Enable")
                    }
                }
                Text(
                    if (autofillWindow == Long.MAX_VALUE) {
                        "Fills logins and cards until the vault locks."
                    } else {
                        "Fills logins and cards for ${AutofillSession.labelFor(autofillWindow).lowercase()} after each vault unlock."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FieldSpacer()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { autofillSheetOpen = true }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Autofill session", fontWeight = FontWeight.Medium)
                        Text(
                            "How long filling stays available after unlocking.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        AutofillSession.labelFor(autofillWindow),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                FieldSpacer()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { clearSheetOpen = true }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Clear clipboard", fontWeight = FontWeight.Medium)
                        Text(
                            "Copied passwords and card numbers are cleared after this long.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        ClipboardClearPrefs.labelFor(clearDelay),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            SettingsSection("Appearance") {
                Text("Theme", fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(4.dp))
                ThemeMode.values().forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { ThemePrefs.setMode(context, mode) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = themeSettings.mode == mode,
                            onClick = { ThemePrefs.setMode(context, mode) },
                        )
                        Text(
                            when (mode) {
                                ThemeMode.SYSTEM -> "System"
                                ThemeMode.LIGHT -> "Light"
                                ThemeMode.DARK -> "Dark"
                            },
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
                FieldSpacer()
                Text("Accent", fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(4.dp))
                listOf(
                    ThemeAccent.GREEN to Color(0xFF1B6B4A) to "Green",
                    ThemeAccent.BLUE to Color(0xFF1565C0) to "Blue",
                    ThemeAccent.PLUM to Color(0xFF6A3D9A) to "Plum",
                ).forEach { (accentAndColor, label) ->
                    val (accent, color) = accentAndColor
                    val selected = themeSettings.accent == accent
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { ThemePrefs.setAccent(context, accent) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .background(color, CircleShape)
                                .then(
                                    if (selected) Modifier.border(
                                        2.dp,
                                        MaterialTheme.colorScheme.onSurface,
                                        CircleShape,
                                    ) else Modifier,
                                ),
                        )
                        Text(label, modifier = Modifier.weight(1f).padding(start = 12.dp))
                        RadioButton(
                            selected = selected,
                            onClick = { ThemePrefs.setAccent(context, accent) },
                        )
                    }
                }
            }

            SettingsSection("Data") {
                BackupSection()
                FieldSpacer()
                Text("Backup file (no Google account needed)", fontWeight = FontWeight.Medium)
                Text(
                    "Encrypted with your backup passphrase. Save it to Drive/Files yourself.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showExportPass = true },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !fileWorking,
                ) { Text("Export backup file") }
                OutlinedButton(
                    onClick = { importPicker.launch("*/*") },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !fileWorking,
                ) { Text("Import backup file") }
                fileStatus?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall)
                }
                FieldSpacer()
                Text("Import from another password manager", fontWeight = FontWeight.Medium)
                Text(
                    "One-time task — bring logins and cards over, then delete the export.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                ImportSection()
            }

            SettingsSection("About") {
                Text("FinMan 0.3.0", fontWeight = FontWeight.Medium)
                Text(
                    "Offline-first encrypted vault. Your data never leaves this phone except for encrypted backups you trigger.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    // Auto-lock bottom-sheet selector.
    if (lockSheetOpen) {
        ModalBottomSheet(
            onDismissRequest = { lockSheetOpen = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 32.dp),
            ) {
                Text("Auto-lock", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(12.dp))
                LockPolicy.OPTIONS.forEach { (ms, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                lockTimeout = ms
                                LockPolicy.setTimeoutMs(context, ms)
                                lockSheetOpen = false
                            }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = lockTimeout == ms,
                            onClick = {
                                lockTimeout = ms
                                LockPolicy.setTimeoutMs(context, ms)
                                lockSheetOpen = false
                            },
                        )
                        Text(label, modifier = Modifier.padding(start = 8.dp))
                    }
                }
                TextButton(
                    onClick = { lockSheetOpen = false },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Cancel") }
            }
        }
    }

    // Autofill session bottom-sheet selector.
    if (autofillSheetOpen) {
        OptionsSheet(
            title = "Autofill session",
            options = AutofillSession.WINDOW_OPTIONS,
            selected = autofillWindow,
            onSelect = { ms ->
                autofillWindow = ms
                AutofillSession.setWindowMs(context, ms)
                autofillSheetOpen = false
            },
            onDismiss = { autofillSheetOpen = false },
        )
    }

    // Clear clipboard bottom-sheet selector.
    if (clearSheetOpen) {
        OptionsSheet(
            title = "Clear clipboard",
            options = ClipboardClearPrefs.OPTIONS,
            selected = clearDelay,
            onSelect = { ms ->
                clearDelay = ms
                ClipboardClearPrefs.setClearDelayMs(context, ms)
                clearSheetOpen = false
            },
            onDismiss = { clearSheetOpen = false },
        )
    }

    // PIN setup / change / remove bottom sheet.
    pinFlow?.let { flow ->
        PinSheet(
            flow = flow,
            onDismiss = { pinFlow = null },
            onChanged = { pinSet = PinManager.isPinSet(context) },
        )
    }

    // Export passphrase → then file picker
    if (showExportPass) {
        PassphraseDialog(
            title = "Backup passphrase",
            confirmLabel = "Continue",
            requireConfirm = true,
            onDismiss = { showExportPass = false },
            onConfirm = { pass ->
                showExportPass = false
                exportPassphrase = pass
                val stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm")
                    .format(java.time.LocalDateTime.now())
                exportPicker.launch("finman-backup-$stamp.enc")
            },
        )
    }
    // Import: file picked → ask passphrase → restore
    if (importUri != null) {
        PassphraseDialog(
            title = "Backup passphrase",
            confirmLabel = "Restore",
            requireConfirm = false,
            onDismiss = { importUri = null },
            onConfirm = { pass ->
                val uri = importUri ?: return@PassphraseDialog
                importUri = null
                fileWorking = true
                scope.launch(Dispatchers.IO) {
                    val result = try {
                        val blob = BackupFiles.readBackupFile(context, uri)
                        BackupFiles.importFrom(context, blob, pass)
                    } catch (e: Exception) {
                        "Import failed: ${e.message}"
                    }
                    withContext(Dispatchers.Main) {
                        fileWorking = false
                        fileStatus = result
                    }
                }
            },
        )
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Text(title, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
    GroupedCard {
        Column(Modifier.padding(16.dp)) {
            content()
        }
    }
    Spacer(Modifier.height(8.dp))
}

/** Generic bottom-sheet radio list used by the Autofill session and
 *  Clear clipboard choice rows. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OptionsSheet(
    title: String,
    options: List<Pair<Long, String>>,
    selected: Long,
    onSelect: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(12.dp))
            options.forEach { (ms, label) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(ms) }
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = selected == ms, onClick = { onSelect(ms) })
                    Text(label, modifier = Modifier.padding(start = 8.dp))
                }
            }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text("Cancel")
            }
        }
    }
}

private enum class PinFlow { SETUP, CHANGE, REMOVE }

/**
 * PIN setup / change / remove sheet built on [PinPad] + [PinDots].
 * Setup: enter new PIN, then confirm (must match, 4–8 digits).
 * Change: verify the current PIN, then new PIN + confirm.
 * Remove: verify the current PIN, then the PIN is cleared.
 * Wrong-PIN errors are shown inline in the sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PinSheet(
    flow: PinFlow,
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
) {
    val context = LocalContext.current
    var step by remember { mutableStateOf(0) }
    var entered by remember { mutableStateOf("") }
    var firstPin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf(false) }

    val title = when {
        done -> when (flow) {
            PinFlow.REMOVE -> "PIN removed"
            else -> "PIN set"
        }
        flow == PinFlow.SETUP -> if (step == 0) "Set up PIN" else "Confirm PIN"
        flow == PinFlow.CHANGE -> when (step) {
            0 -> "Enter current PIN"
            1 -> "Enter new PIN"
            else -> "Confirm new PIN"
        }
        else -> "Enter PIN to remove"
    }
    val subtitle = when {
        done -> when (flow) {
            PinFlow.REMOVE -> "The vault no longer has a PIN."
            else -> "Use it to unlock the vault when biometrics aren't available."
        }
        flow == PinFlow.SETUP && step == 0 -> "Choose a 4–8 digit PIN."
        flow == PinFlow.SETUP -> "Enter the same PIN again."
        flow == PinFlow.CHANGE && step == 0 -> "Verify it's you first."
        flow == PinFlow.CHANGE && step == 1 -> "Choose a 4–8 digit PIN."
        flow == PinFlow.CHANGE -> "Enter the new PIN again."
        else -> "This removes the PIN from the vault."
    }
    // Verifying the current PIN shows the real PIN length in dots; entering
    // a new one shows the 8-digit maximum.
    val verifyingCurrent = flow == PinFlow.REMOVE ||
        (flow == PinFlow.CHANGE && step == 0)
    val dotsTotal = if (verifyingCurrent) PinManager.pinLength(context) else 8

    fun onContinue() {
        when (flow) {
            PinFlow.SETUP -> {
                if (step == 0) {
                    firstPin = entered
                    entered = ""
                    error = null
                    step = 1
                } else if (entered == firstPin) {
                    PinManager.setPin(context, entered)
                    done = true
                    onChanged()
                } else {
                    error = "PINs didn't match — try again."
                    entered = ""
                    step = 0
                }
            }
            PinFlow.CHANGE -> {
                when (step) {
                    0 -> {
                        if (PinManager.verifyPin(context, entered)) {
                            entered = ""
                            error = null
                            step = 1
                        } else {
                            error = "Wrong PIN — try again."
                            entered = ""
                        }
                    }
                    1 -> {
                        firstPin = entered
                        entered = ""
                        error = null
                        step = 2
                    }
                    else -> {
                        if (entered == firstPin) {
                            PinManager.setPin(context, entered)
                            done = true
                            onChanged()
                        } else {
                            error = "PINs didn't match — try again."
                            entered = ""
                            step = 1
                        }
                    }
                }
            }
            PinFlow.REMOVE -> {
                if (PinManager.verifyPin(context, entered)) {
                    PinManager.clearPin(context)
                    done = true
                    onChanged()
                } else {
                    error = "Wrong PIN — try again."
                    entered = ""
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(4.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
            if (done) {
                Text(
                    "Done.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(16.dp))
                OutlinedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text("Done")
                }
            } else {
                PinDots(entered = entered.length, total = dotsTotal)
                Spacer(Modifier.height(8.dp))
                error?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(16.dp))
                PinPad(
                    onDigit = { digit ->
                        if (entered.length < 8) {
                            entered += digit
                            error = null
                        }
                    },
                    onBackspace = { entered = entered.dropLast(1) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(16.dp))
                OutlinedButton(
                    onClick = ::onContinue,
                    enabled = entered.length in 4..8,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        when {
                            flow == PinFlow.REMOVE -> "Remove PIN"
                            flow == PinFlow.SETUP && step == 1 -> "Confirm PIN"
                            flow == PinFlow.CHANGE && step == 2 -> "Confirm PIN"
                            else -> "Continue"
                        },
                    )
                }
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text("Cancel")
                }
            }
        }
    }
}
