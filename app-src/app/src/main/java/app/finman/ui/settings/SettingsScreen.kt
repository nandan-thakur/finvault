package app.finman.ui.settings

import android.app.Activity
import android.net.Uri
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import app.finman.autofill.isAutofillEnabled
import app.finman.backup.BackupFiles
import app.finman.backup.BackupStatus
import app.finman.ui.backup.BackupSection
import app.finman.ui.backup.PassphraseDialog
import app.finman.ui.components.FieldSpacer
import app.finman.util.LockPolicy
import app.finman.util.ScreenshotPolicy
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Full settings screen: security, autofill, backup, about. */
@Composable
fun SettingsScreen(showBack: Boolean = true, onBack: () -> Unit = {}) {
    val context = LocalContext.current
    val activity = context as? Activity
    var screenshotsAllowed by remember { mutableStateOf(ScreenshotPolicy.isAllowed(context)) }
    var lockTimeout by remember { mutableStateOf(LockPolicy.getTimeoutMs(context)) }
    var lockMenuOpen by remember { mutableStateOf(false) }
    var faceUnlockAllowed by remember { mutableStateOf(LockPolicy.isWeakBiometricsAllowed(context)) }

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

    var showStatements by remember { mutableStateOf(false) }
    if (showStatements) {
        StatementsScreen(onBack = { showStatements = false })
        return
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
                        Text("Allow screenshots", fontWeight = FontWeight.Medium)
                        Text(
                            "For sharing UI feedback. Turn back off afterwards.",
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
                FieldSpacer()
                Row(
                    modifier = Modifier.fillMaxWidth(),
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
                    OutlinedButton(onClick = { lockMenuOpen = true }) {
                        Text(LockPolicy.labelFor(lockTimeout))
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                    }
                    DropdownMenu(
                        expanded = lockMenuOpen,
                        onDismissRequest = { lockMenuOpen = false },
                    ) {
                        LockPolicy.OPTIONS.forEach { (ms, label) ->
                            DropdownMenuItem(
                                text = { Text(label) },
                                onClick = {
                                    lockTimeout = ms
                                    LockPolicy.setTimeoutMs(context, ms)
                                    lockMenuOpen = false
                                },
                            )
                        }
                    }
                }
                FieldSpacer()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Face unlock", fontWeight = FontWeight.Medium)
                        Text(
                            "Try face unlock first when opening the vault, then fall back to fingerprint. Less secure than fingerprint — a photo can fool it.",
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
            }

            SettingsSection("Autofill") {
                val enabled = remember { isAutofillEnabled(context) }
                Text(
                    if (enabled) "FinMan is your autofill service."
                    else "FinMan is not the autofill service yet.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                FieldSpacer()
                OutlinedButton(
                    onClick = {
                        val intent = android.content.Intent(
                            android.provider.Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE,
                        ).setData(android.net.Uri.parse("package:${context.packageName}"))
                        context.startActivity(intent)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (enabled) "Change autofill service" else "Enable FinMan autofill")
                }
                Text(
                    "Fills logins and cards for 15 minutes after each vault unlock.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SettingsSection("Import") {
                ImportSection()
            }

            SettingsSection("Statements") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showStatements = true }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Statement cards & people", fontWeight = FontWeight.Medium)
                        Text(
                            "Which card is whose, saved statement passwords, Gmail senders.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text("›", style = MaterialTheme.typography.headlineSmall)
                }
            }

            SettingsSection("Backup") {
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
                val last = BackupStatus.getLastBackupAt(context)
                if (last > 0) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Last backup: ${formatDateTime(last)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                fileStatus?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall)
                }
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
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            content()
        }
    }
    Spacer(Modifier.height(8.dp))
}

private fun formatDateTime(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDateTime()
        .format(DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm"))
