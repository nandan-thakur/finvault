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
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Help
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VisibilityOff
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.finman.autofill.AutofillSession
import app.finman.autofill.isAutofillEnabled
import app.finman.backup.BackupFiles
import app.finman.backup.BackupStatus
import app.finman.data.FinManDatabase
import app.finman.security.PinManager
import app.finman.ui.PinDots
import app.finman.ui.PinPad
import app.finman.ui.backup.BackupSection
import app.finman.ui.backup.PassphraseDialog
import app.finman.ui.components.FieldSpacer
import app.finman.ui.components.SectionHeader
import app.finman.ui.components.GroupedCard
import app.finman.ui.components.GroupedDivider
import app.finman.ui.theme.ThemeAccent
import app.finman.ui.theme.ThemeMode
import app.finman.ui.theme.ThemePrefs
import app.finman.ui.theme.isEffectivelyDark
import app.finman.ui.theme.themeAccentColor
import app.finman.ui.theme.themeAccentLabel
import app.finman.ui.theme.themeModeLabel
import app.finman.util.ClipboardClearPrefs
import app.finman.util.LockPolicy
import app.finman.util.ScreenshotPolicy
import java.time.Instant
import java.time.ZoneId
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
 * Settings, grouped like the reference apps (1Password's icon rows,
 * NordPass's grouped list): a Local vault summary header, then Security
 * (unlock methods, auto-lock), Autofill (service status, save prompt,
 * session window, clipboard clearing), Appearance (theme mode, all 8
 * accents), Vault & data (backup, import), About (version, lock app, help).
 * Only settings the app actually honours are shown — no stubs, no
 * account / cloud / premium rows (Finman is local-only).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(showBack: Boolean = true, onBack: () -> Unit = {}, onLock: () -> Unit = {}) {
    val context = LocalContext.current
    val db = remember { FinManDatabase.get(context) }
    val summaryCards by db.vaultDao().observeCards().collectAsState(initial = emptyList())
    val summaryPasswords by db.vaultDao().observePasswords().collectAsState(initial = emptyList())
    val summaryIds by db.vaultDao().observeIds().collectAsState(initial = emptyList())
    val summaryDocs by db.documentDao().observeAll().collectAsState(initial = emptyList())
    SettingsContent(
        cardsCount = summaryCards.size,
        loginsCount = summaryPasswords.size,
        idsCount = summaryIds.size,
        docsCount = summaryDocs.size,
        showBack = showBack,
        onBack = onBack,
        onLock = onLock,
    )
}

/**
 * Stateless production layout of Settings: everything below the Room
 * collection (the four vault-summary counts are parameters), so JVM
 * screenshot tests render this exact code path with synthetic counts.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsContent(
    cardsCount: Int,
    loginsCount: Int,
    idsCount: Int,
    docsCount: Int,
    showBack: Boolean = true,
    onBack: () -> Unit = {},
    onLock: () -> Unit = {},
    // Test hook: open directly on a drill-in section (landing when null).
    initialSection: String? = null,
) {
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
    var savePromptEnabled by remember { mutableStateOf(AutofillSession.isSavePromptEnabled(context)) }
    var autofillWindow by remember { mutableStateOf(AutofillSession.windowMs(context)) }
    var autofillSheetOpen by remember { mutableStateOf(false) }
    var clearDelay by remember { mutableStateOf(ClipboardClearPrefs.clearDelayMs(context)) }
    var clearSheetOpen by remember { mutableStateOf(false) }
    val themeSettings by ThemePrefs.flow(context).collectAsState()
    // Accent swatches must match the theme actually in effect, not just the
    // system one: a forced Light/Dark/Deep Black mode changes which swatch
    // colour is live. Deep Black counts as dark for swatch colours.
    val effectiveDark = themeSettings.mode.isEffectivelyDark(isSystemInDarkTheme())
    // Vault summary for the header: live counts + last backup.
    var lastBackup by remember { mutableStateOf(BackupStatus.getLastBackupAt(context)) }

    LaunchedEffect(isDebuggable) {
        if (!isDebuggable && ScreenshotPolicy.isAllowed(context)) {
            ScreenshotPolicy.setAllowed(context, false)
            screenshotsAllowed = false
            activity?.let { ScreenshotPolicy.applyTo(it) }
        }
    }
    // Autofill status / enrolment / save-prompt flips on return from system settings.
    OnResumeEffect {
        autofillOn = isAutofillEnabled(context)
        fingerprintEnrolled = isFingerprintEnrolled(context)
        pinSet = PinManager.isPinSet(context)
        savePromptEnabled = AutofillSession.isSavePromptEnabled(context)
        autofillWindow = AutofillSession.windowMs(context)
        clearDelay = ClipboardClearPrefs.clearDelayMs(context)
        lastBackup = BackupStatus.getLastBackupAt(context)
    }

    // Manual file backup state
    var showExportPass by remember { mutableStateOf(false) }
    var exportPassphrase by remember { mutableStateOf<String?>(null) }
    var importUri by remember { mutableStateOf<Uri?>(null) }
    var fileStatus by remember { mutableStateOf<String?>(null) }
    var fileWorking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // Settings is a landing of grouped destinations, not a wall of toggles
    // (user feedback, 19 Nov: "Settings still same"). null = landing;
    // a section key = its drill-in. All functionality preserved behind the
    // destinations.
    var openSection by rememberSaveable { mutableStateOf(initialSection) }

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
            if (openSection == null) {
            // Local vault summary: counts + backup state.
            GroupedCard {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Local vault", fontWeight = FontWeight.Bold)
                            Text(
                                "On this phone only.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        VaultCount("${cardsCount}", "Cards")
                        VaultCount("${loginsCount}", "Logins")
                        VaultCount("${idsCount}", "IDs")
                        VaultCount("${docsCount}", "Docs")
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (lastBackup > 0) "Last backup: ${formatBackupDate(lastBackup)}"
                        else "Never backed up",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (lastBackup > 0) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.error,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            GroupedCard {
                // Balanced content padding: icons and chevrons inset equally
                // from the card edges (sections get this from their own
                // padded Column; the landing destinations need it here).
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                SettingsDestination(
                    icon = Icons.Filled.Fingerprint,
                    title = "Security",
                    subtitle = (if (fingerprintEnrolled) "Fingerprint on" else "Fingerprint off") +
                        " · " + (if (pinSet) "PIN set" else "No PIN"),
                    onClick = { openSection = "security" },
                )
                GroupedDivider(indent = 52.dp)
                SettingsDestination(
                    icon = Icons.Filled.Key,
                    title = "Autofill",
                    subtitle = if (autofillOn) "On" else "Off",
                    onClick = { openSection = "autofill" },
                )
                GroupedDivider(indent = 52.dp)
                SettingsDestination(
                    icon = Icons.Filled.Palette,
                    title = "Appearance",
                    subtitle = themeSettings.mode.name.replace('_', ' ').lowercase()
                        .replaceFirstChar { it.uppercase() },
                    onClick = { openSection = "appearance" },
                )
                GroupedDivider(indent = 52.dp)
                SettingsDestination(
                    icon = Icons.Filled.Shield,
                    title = "Vault & data",
                    subtitle = if (lastBackup > 0) "Backed up ${formatBackupDate(lastBackup)}"
                    else "Never backed up",
                    subtitleColor = if (lastBackup > 0) null else MaterialTheme.colorScheme.error,
                    onClick = { openSection = "data" },
                )
                GroupedDivider(indent = 52.dp)
                SettingsDestination(
                    icon = Icons.Filled.Timer,
                    title = "Diagnostics",
                    subtitle = "Smoothness counters",
                    onClick = { openSection = "diagnostics" },
                )
                GroupedDivider(indent = 52.dp)
                SettingsDestination(
                    icon = Icons.Filled.Info,
                    title = "About",
                    subtitle = "FinVault 0.3.2",
                    onClick = { openSection = "about" },
                )
                }
            }
            } else {
                // Drill-in header: back to the Settings landing.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { openSection = null }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back to Settings",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Settings",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            if (openSection == "security") SettingsSection("Security") {
                // Fingerprint — enrolled status; "Set up" opens system enrolment.
                SettingsRow(
                    icon = Icons.Filled.Fingerprint,
                    title = "Fingerprint",
                    subtitle = if (fingerprintEnrolled) "On — fingerprint enrolled"
                    else "Not set up",
                    subtitleColor = if (fingerprintEnrolled) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    trailing = {
                        if (!fingerprintEnrolled) {
                            OutlinedButton(onClick = { openBiometricEnrol(context) }) {
                                Text("Set up")
                            }
                        }
                    },
                )
                FieldSpacer()
                // PIN — setup / change / remove via bottom sheets with PinPad.
                SettingsRow(
                    icon = Icons.Filled.Lock,
                    title = "PIN",
                    subtitle = if (pinSet) "A PIN is set"
                    else "Not set up",
                    trailing = {
                        if (pinSet) {
                            TextButton(onClick = { pinFlow = PinFlow.CHANGE }) { Text("Change") }
                            TextButton(onClick = { pinFlow = PinFlow.REMOVE }) { Text("Remove") }
                        } else {
                            OutlinedButton(onClick = { pinFlow = PinFlow.SETUP }) {
                                Text("Set up")
                            }
                        }
                    },
                )
                FieldSpacer()
                SettingsRow(
                    icon = Icons.Filled.Timer,
                    title = "Auto-lock",
                    subtitle = "After you leave the app.",
                    trailing = {
                        Text(
                            LockPolicy.labelFor(lockTimeout),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    },
                    onClick = { lockSheetOpen = true },
                )
                if (isDebuggable) {
                    FieldSpacer()
                    SettingsRow(
                        icon = Icons.Filled.VisibilityOff,
                        title = "Allow screenshots",
                        subtitle = "Debug builds only.",
                        trailing = {
                            Switch(
                                checked = screenshotsAllowed,
                                onCheckedChange = { checked ->
                                    screenshotsAllowed = checked
                                    ScreenshotPolicy.setAllowed(context, checked)
                                    activity?.let { ScreenshotPolicy.applyTo(it) }
                                },
                            )
                        },
                    )
                }
            }

            if (openSection == "autofill") SettingsSection("Autofill") {
                SettingsRow(
                    icon = Icons.Filled.Key,
                    title = "Autofill service",
                    subtitle = if (autofillOn) "Active — fills logins and cards."
                    else "Not enabled.",
                    subtitleColor = if (autofillOn) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    trailing = {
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
                    },
                )
                Text(
                    if (autofillWindow == Long.MAX_VALUE) {
                        "Fills until the vault locks."
                    } else {
                        "Fills for ${AutofillSession.labelFor(autofillWindow).lowercase()} after each unlock."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FieldSpacer()
                // Save prompt: offer "Save this login?" after signing in
                // somewhere new, and "Update saved login?" when the password
                // changed. Default ON; the autofill service reads this flag.
                SettingsRow(
                    icon = Icons.Filled.Save,
                    title = "Ask to save logins",
                    subtitle = "After signing in.",
                    trailing = {
                        Switch(
                            checked = savePromptEnabled,
                            onCheckedChange = { checked ->
                                savePromptEnabled = checked
                                AutofillSession.setSavePromptEnabled(context, checked)
                            },
                        )
                    },
                )
                FieldSpacer()
                SettingsRow(
                    icon = Icons.Filled.Timer,
                    title = "Autofill session",
                    subtitle = "After each unlock.",
                    trailing = {
                        Text(
                            AutofillSession.labelFor(autofillWindow),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    },
                    onClick = { autofillSheetOpen = true },
                )
                FieldSpacer()
                SettingsRow(
                    icon = Icons.Filled.ContentCopy,
                    title = "Clear clipboard",
                    subtitle = "Copied passwords clear after this long.",
                    trailing = {
                        Text(
                            ClipboardClearPrefs.labelFor(clearDelay),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    },
                    onClick = { clearSheetOpen = true },
                )
            }

            if (openSection == "appearance") SettingsSection("Appearance") {
                SettingsRow(
                    icon = Icons.Filled.Palette,
                    title = "Theme",
                    subtitle = "System follows your phone; the rest force a theme.",
                )
                Spacer(Modifier.height(8.dp))
                // Compact mode picker: one row of 4 selectable pills instead
                // of 4 radio rows. Built from plain Row/Box so it doesn't
                // depend on a segmented-button component existing in this
                // BOM. Selected pill is filled with the primary colour.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ThemeMode.entries.forEach { mode ->
                        val selected = themeSettings.mode == mode
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceContainerHighest,
                                    RoundedCornerShape(18.dp),
                                )
                                .clickable { ThemePrefs.setMode(context, mode) }
                                .padding(horizontal = 4.dp),
                        ) {
                            Text(
                                themeModeLabel(mode),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = if (selected) FontWeight.Bold
                                else FontWeight.Normal,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                // Compact accent picker: one row of 8 dots, no per-accent
                // labels — a single line below names the selected accent.
                // Dots use themeAccentColor for the theme actually in
                // effect; the selected dot is larger with a primary ring.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ThemeAccent.entries.forEach { accent ->
                        val selected = themeSettings.accent == accent
                        Box(
                            modifier = Modifier
                                .size(if (selected) 32.dp else 28.dp)
                                .background(
                                    themeAccentColor(accent, effectiveDark),
                                    CircleShape,
                                )
                                .then(
                                    if (selected) Modifier.border(
                                        2.dp,
                                        MaterialTheme.colorScheme.primary,
                                        CircleShape,
                                    ) else Modifier,
                                )
                                .clickable { ThemePrefs.setAccent(context, accent) },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Accent: ${themeAccentLabel(themeSettings.accent)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (openSection == "data") SettingsSection("Vault & data") {
                BackupSection()
                FieldSpacer()
                Text("Backup file (no Google account needed)", fontWeight = FontWeight.Medium)
                Text(
                    "Encrypted with your passphrase. Save it yourself.",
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
                    "One-time import — delete the export after.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                ImportSection()
            }

            if (openSection == "diagnostics") DiagnosticsSection()

            if (openSection == "about") SettingsSection("About") {
                SettingsRow(
                    icon = Icons.Filled.Info,
                    title = "FinVault 0.3.2",
                    subtitle = "Encrypted on this phone. Only leaves it in backups you trigger.",
                )
                FieldSpacer()
                SettingsRow(
                    icon = Icons.Filled.Lock,
                    title = "Lock app",
                    subtitle = "Lock the vault now.",
                    trailing = {
                        Icon(
                            Icons.Filled.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    onClick = onLock,
                )
                FieldSpacer()
                SettingsRow(
                    icon = Icons.Filled.Help,
                    title = "Help",
                    subtitle = "No account, no support inbox. Autofill or backup not working? Check those sections above.",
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
                exportPicker.launch("finvault-backup-$stamp.enc")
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

/** The Diagnostics section, extracted so JVM screenshot tests can render
 *  the exact production row with fictional JankTracker state. */
@Composable
internal fun DiagnosticsSection() {
    SettingsSection("Diagnostics") {
        SettingsRow(
            icon = Icons.Filled.Timer,
            title = "Smoothness",
            subtitle = app.finman.util.JankTracker.summary,
            trailing = {
                TextButton(onClick = { app.finman.util.JankTracker.reset() }) { Text("Reset") }
            },
        )
        Text(
            "Counts frames that render too slowly while you use the app. Counts stay on your phone.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** One destination row on the Settings landing: icon, title, live status
 *  summary, chevron. Opens the section drill-in. */
@Composable
private fun SettingsDestination(
    icon: ImageVector,
    title: String,
    subtitle: String,
    subtitleColor: Color? = null,
    onClick: () -> Unit,
) {
    SettingsRow(
        icon = icon,
        title = title,
        subtitle = subtitle,
        subtitleColor = subtitleColor ?: MaterialTheme.colorScheme.onSurfaceVariant,
        trailing = {
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        onClick = onClick,
    )
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    // The one shared header style (approved redesign: settings uses the
    // design-system components instead of ad-hoc bold Text headers).
    SectionHeader(title = title, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
    GroupedCard {
        Column(Modifier.padding(16.dp)) {
            content()
        }
    }
    Spacer(Modifier.height(8.dp))
}

/** One settings row, 1Password/NordPass style: leading icon, title +
 *  subtitle, and a trailing control (switch, button, value or chevron).
 *  Whole-row [onClick] is optional — info-only rows pass none. */
@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    trailing: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = subtitleColor,
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

/** One count in the vault-summary header. */
@Composable
private fun VaultCount(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}

private fun formatBackupDate(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDateTime()
        .format(DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm"))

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
