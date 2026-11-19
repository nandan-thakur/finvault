package app.finman.ui.backup

import android.app.Activity
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.common.api.ApiException
import app.finman.backup.BackupStatus
import app.finman.backup.DriveBackupManager
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class PendingOp { NONE, BACKUP, RESTORE }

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

private fun formatBackupDate(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDateTime()
        .format(DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm"))

/**
 * Drive backup/restore section for the Settings dialog.
 *
 * NOTE: this needs an OAuth client for the app in Google Cloud Console
 * (package app.finman + the debug certificate SHA-1). Without it, sign-in
 * fails and the raw error is shown.
 */
@Composable
fun BackupSection(showStatus: Boolean = true) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    var pendingOp by remember { mutableStateOf(PendingOp.NONE) }
    var pendingPassphrase by remember { mutableStateOf("") }
    var showBackupPass by remember { mutableStateOf(false) }
    var showRestoreWarn by remember { mutableStateOf(false) }
    var showRestorePass by remember { mutableStateOf(false) }
    var lastBackup by remember { mutableLongStateOf(BackupStatus.getLastBackupAt(context)) }
    var lastMethod by remember { mutableStateOf(BackupStatus.getLastBackupMethod(context)) }

    fun refreshBackupStatus() {
        lastBackup = BackupStatus.getLastBackupAt(context)
        lastMethod = BackupStatus.getLastBackupMethod(context)
    }
    // A file export done below in Settings re-reads here on return.
    OnResumeEffect { refreshBackupStatus() }

    fun execute(op: PendingOp, passphrase: String, account: com.google.android.gms.auth.api.signin.GoogleSignInAccount) {
        working = true
        status = null
        scope.launch(Dispatchers.IO) {
            val result = try {
                when (op) {
                    PendingOp.BACKUP -> DriveBackupManager.backup(context, account, passphrase)
                    PendingOp.RESTORE -> DriveBackupManager.restore(context, account, passphrase)
                    PendingOp.NONE -> ""
                }
            } catch (e: Exception) {
                "Failed: ${e.message}"
            }
            withContext(Dispatchers.Main) {
                working = false
                status = result
                refreshBackupStatus()
            }
        }
    }

    val signInLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK) {
            status = "Google sign-in cancelled."
            pendingOp = PendingOp.NONE
            return@rememberLauncherForActivityResult
        }
        try {
            val account = GoogleSignIn.getSignedInAccountFromIntent(result.data)
                .getResult(ApiException::class.java)
            val op = pendingOp
            val pass = pendingPassphrase
            pendingOp = PendingOp.NONE
            pendingPassphrase = ""
            if (op != PendingOp.NONE) execute(op, pass, account)
        } catch (e: ApiException) {
            status = "Sign-in failed (${e.statusCode}). " +
                "Needs a Google Cloud OAuth client."
            pendingOp = PendingOp.NONE
        }
    }

    fun runWithAccount(op: PendingOp, passphrase: String) {
        val account = DriveBackupManager.lastAccount(context)
        if (account == null) {
            // Need sign-in first; continue after the launcher returns.
            pendingOp = op
            pendingPassphrase = passphrase
            val client = GoogleSignIn.getClient(context, DriveBackupManager.signInOptions())
            signInLauncher.launch(client.signInIntent)
            return
        }
        execute(op, passphrase, account)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        if (showStatus) {
            // Backup state, always visible: date + method, or a never-backed-up warning.
            if (lastBackup > 0) {
                Text(
                    "Last backup: ${formatBackupDate(lastBackup)} · ${lastMethod ?: "File"}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
            } else {
                Text(
                    "Never backed up — your vault lives only on this phone.",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "Backups are only as fresh as your last export.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Text("Drive backup (optional)", fontWeight = FontWeight.Medium)
        }
        Text(
            "Encrypted with a backup passphrase (Argon2id). " +
                "Lose the passphrase = lose the backup. " +
                "Needs a Google Cloud OAuth client — sign-in may fail without one.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { showBackupPass = true },
            modifier = Modifier.fillMaxWidth(),
            enabled = !working,
        ) { Text("Back up to Drive") }
        OutlinedButton(
            onClick = { showRestoreWarn = true },
            modifier = Modifier.fillMaxWidth(),
            enabled = !working,
        ) { Text("Restore from Drive") }
        if (working) {
            Spacer(Modifier.height(8.dp))
            CircularProgressIndicator()
        }
        status?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.bodySmall)
        }
    }

    if (showBackupPass) {
        PassphraseDialog(
            title = "Backup passphrase",
            confirmLabel = "Back up",
            requireConfirm = true,
            onDismiss = { showBackupPass = false },
            onConfirm = { pass ->
                showBackupPass = false
                runWithAccount(PendingOp.BACKUP, pass)
            },
        )
    }
    if (showRestoreWarn) {
        AlertDialog(
            onDismissRequest = { showRestoreWarn = false },
            title = { Text("Restore will overwrite") },
            text = {
                Text(
                    "The current vault on this phone will be replaced by the " +
                        "Drive backup. A safety copy is kept as finman.db.pre-restore.",
                )
            },
            confirmButton = {
                TextButton(onClick = { showRestoreWarn = false; showRestorePass = true }) {
                    Text("Continue")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreWarn = false }) { Text("Cancel") }
            },
        )
    }
    if (showRestorePass) {
        PassphraseDialog(
            title = "Backup passphrase",
            confirmLabel = "Restore",
            requireConfirm = false,
            onDismiss = { showRestorePass = false },
            onConfirm = { pass ->
                showRestorePass = false
                runWithAccount(PendingOp.RESTORE, pass)
            },
        )
    }
}

@Composable
fun PassphraseDialog(
    title: String,
    confirmLabel: String,
    requireConfirm: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var p1 by remember { mutableStateOf("") }
    var p2 by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = p1,
                    onValueChange = { p1 = it },
                    label = { Text("Passphrase (min 8 chars)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (requireConfirm) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = p2,
                        onValueChange = { p2 = it },
                        label = { Text("Confirm passphrase") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when {
                    p1.length < 8 -> error = "At least 8 characters."
                    requireConfirm && p1 != p2 -> error = "Passphrases don't match."
                    else -> onConfirm(p1)
                }
            }) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
