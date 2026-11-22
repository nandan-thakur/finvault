package app.finman.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.finman.export.GenericImportCommit
import app.finman.export.PreparedGenericImport
import androidx.compose.runtime.DisposableEffect
import app.finman.import.PmImportDraft
import app.finman.import.PmImportException
import app.finman.import.commitPmImport
import app.finman.import.readPmExport
import app.finman.ui.docs.queryFileMeta
import app.finman.ui.fresh.FirstRunPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * "Import from another app" — Bitwarden JSON, 1Password 1PUX/CSV, Dashlane CSV
 * zip, NordPass CSV. Parses the export, shows a preview, then commits to the vault with
 * duplicate skipping. Reminds the user to delete the plaintext export.
 */
@Composable
fun ImportSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf<PmImportDraft?>(null) }
    var fvDraft by remember { mutableStateOf<PreparedGenericImport?>(null) }
    DisposableEffect(Unit) { onDispose { fvDraft?.close() } }
    var error by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<String?>(null) }

    // FinVault's own export (ZIP or bare CSV) round-trips back in.
    val fvPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        working = true
        error = null
        result = null
        scope.launch(Dispatchers.IO) {
            try {
                val prepared = GenericImportCommit.prepare(context, uri)
                try {
                    withContext(Dispatchers.Main) { fvDraft?.close(); fvDraft = prepared }
                } catch (failure: Throwable) {
                    prepared.close()
                    throw failure
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    error = "Couldn't read this file (${e.message ?: "unknown error"})."
                }
            } finally {
                withContext(Dispatchers.Main) { working = false }
            }
        }
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        working = true
        error = null
        result = null
        scope.launch(Dispatchers.IO) {
            try {
                val (name, _, _) = queryFileMeta(context, uri)
                val parsed = readPmExport(context, uri, name.ifBlank { "export" })
                withContext(Dispatchers.Main) { draft = parsed }
            } catch (e: PmImportException) {
                withContext(Dispatchers.Main) { error = e.message }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    error = "Couldn't read this file (${e.message ?: "unknown error"})."
                }
            } finally {
                withContext(Dispatchers.Main) { working = false }
            }
        }
    }

    Column {
        OutlinedButton(
            onClick = { fvPicker.launch("*/*") },
            modifier = Modifier.fillMaxWidth(),
            enabled = !working,
        ) {
            Text("Import a FinVault export (.zip or .csv)")
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "Bring logins and cards over from Bitwarden (unencrypted JSON), 1Password (1PUX or CSV), Dashlane (CSV export) or NordPass (CSV export).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { picker.launch("*/*") },
            modifier = Modifier.fillMaxWidth(),
            enabled = !working,
        ) {
            if (working) {
                CircularProgressIndicator(modifier = Modifier.height(20.dp))
            } else {
                Text("Choose export file")
            }
        }
        error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        result?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.bodySmall)
        }
    }

    fvDraft?.let { prepared ->
        val plan = prepared.plan
        AlertDialog(
            onDismissRequest = { if (!working) { prepared.close(); fvDraft = null } },
            title = { Text("Import FinVault export?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("${plan.addedCount} new item${if (plan.addedCount == 1) "" else "s"} found:")
                    Spacer(Modifier.height(4.dp))
                    if (plan.logins.isNotEmpty()) Text("• ${plan.logins.size} logins")
                    if (plan.notes.isNotEmpty()) Text("• ${plan.notes.size} notes")
                    if (plan.cards.isNotEmpty()) Text("• ${plan.cards.size} cards")
                    if (plan.banks.isNotEmpty()) Text("• ${plan.banks.size} bank accounts")
                    if (plan.ids.isNotEmpty()) Text("• ${plan.ids.size} IDs")
                    if (plan.documents.isNotEmpty()) Text("• ${plan.documents.size} document${if (plan.documents.size == 1) "" else "s"} (with files)")
                    if (plan.skippedDuplicates > 0) Text("• ${plan.skippedDuplicates} duplicates already in your vault")
                    if (plan.skippedDocumentsNoFile > 0) Text("• ${plan.skippedDocumentsNoFile} document rows without file data")
                    if (plan.unresolvedOwnerLinks > 0) {
                        Spacer(Modifier.height(8.dp))
                        Text("${plan.unresolvedOwnerLinks} document${if (plan.unresolvedOwnerLinks == 1) "" else "s"} will stay standalone because ${if (plan.unresolvedOwnerLinks == 1) "its linked item" else "their linked items"} could not be matched safely.",
                            color = MaterialTheme.colorScheme.error)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Items are added to your vault; existing items are not changed. Delete the export file from your phone afterwards - it's unencrypted.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        working = true
                        scope.launch(Dispatchers.IO) {
                            try {
                                GenericImportCommit.apply(context, prepared)
                                withContext(Dispatchers.Main) {
                                    prepared.close()
                                    fvDraft = null
                                    result = GenericImportCommit.summary(plan) +
                                        " Now delete the export file - it's unencrypted."
                                }
                            } catch (e: Exception) {
                                prepared.close()
                                withContext(Dispatchers.Main) {
                                    fvDraft = null
                                    error = "Import failed (${e.message ?: "unknown error"})."
                                }
                            } finally {
                                withContext(Dispatchers.Main) { working = false }
                            }
                        }
                    },
                    enabled = !working && plan.addedCount > 0,
                ) { Text("Import") }
            },
            dismissButton = {
                TextButton(onClick = { prepared.close(); fvDraft = null }, enabled = !working) { Text("Cancel") }
            },
        )
    }

    draft?.let { d ->
        val total = d.logins.size + d.cards.size + d.ids.size
        AlertDialog(
            onDismissRequest = { if (!working) draft = null },
            title = { Text("Import from ${d.sourceName}?") },
            text = {
                Column {
                    Text("$total items found:")
                    Spacer(Modifier.height(4.dp))
                    Text("• ${d.logins.size} logins & notes")
                    Text("• ${d.cards.size} cards")
                    Text("• ${d.ids.size} IDs")
                    if (d.skipped > 0) Text("• ${d.skipped} skipped (unsupported types)")
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Duplicates already in your vault are skipped. Delete the export file from your phone afterwards — it's unencrypted.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        working = true
                        scope.launch(Dispatchers.IO) {
                            try {
                                val (l, c, i) = commitPmImport(context, d)
                                withContext(Dispatchers.Main) {
                                    draft = null
                                    FirstRunPrefs.markPmImportDone(context)
                                    result = "Imported $l logins, $c cards, $i IDs. " +
                                        "Now delete the export file — it's unencrypted."
                                }
                            } catch (e: Exception) {
                                withContext(Dispatchers.Main) {
                                    error = "Import failed (${e.message ?: "unknown error"})."
                                }
                            } finally {
                                withContext(Dispatchers.Main) { working = false }
                            }
                        }
                    },
                    enabled = !working && total > 0,
                ) { Text("Import") }
            },
            dismissButton = {
                TextButton(onClick = { draft = null }, enabled = !working) { Text("Cancel") }
            },
        )
    }
}
