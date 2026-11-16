package app.finman.ui.settings

import android.app.Activity
import android.content.pm.ApplicationInfo
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.finman.autofill.isAutofillEnabled
import app.finman.backup.BackupFiles
import app.finman.ui.backup.BackupSection
import app.finman.ui.backup.PassphraseDialog
import app.finman.ui.components.FieldSpacer
import app.finman.ui.components.GroupedCard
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

/**
 * Settings, regrouped into three groups: Security, Data (backup, import),
 * About. The Statements section is gone with Money; password-manager import
 * is a one-time task, so it sits last under Data with no mid-screen
 * prominence.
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
    var faceUnlockAllowed by remember { mutableStateOf(LockPolicy.isWeakBiometricsAllowed(context)) }
    var autofillOn by remember { mutableStateOf(isAutofillEnabled(context)) }

    LaunchedEffect(isDebuggable) {
        if (!isDebuggable && ScreenshotPolicy.isAllowed(context)) {
            ScreenshotPolicy.setAllowed(context, false)
            screenshotsAllowed = false
            activity?.let { ScreenshotPolicy.applyTo(it) }
        }
    }
    // Autofill status flips to Active on return from system settings.
    OnResumeEffect { autofillOn = isAutofillEnabled(context) }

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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Face unlock", fontWeight = FontWeight.Medium)
                        Text(
                            "2D face unlock is less secure — a photo can fool it.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = faceUnlockAllowed,
                        onCheckedChange = { checked ->
                            faceUnlockAllowed = checked
                            LockPolicy.setWeakBiometricsAllowed(context, checked)
                        },
                    )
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
                FieldSpacer()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Autofill", fontWeight = FontWeight.Medium)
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
                            val intent = android.content.Intent(
                                android.provider.Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE,
                            ).setData(android.net.Uri.parse("package:${context.packageName}"))
                            context.startActivity(intent)
                        },
                    ) {
                        Text(if (autofillOn) "Change" else "Enable")
                    }
                }
                Text(
                    "Fills logins and cards for 15 minutes after each vault unlock.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
