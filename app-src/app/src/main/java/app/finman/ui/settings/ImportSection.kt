package app.finman.ui.settings

import android.net.Uri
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
import app.finman.import.PmImportDraft
import app.finman.import.PmImportException
import app.finman.import.commitPmImport
import app.finman.import.parsePmExport
import app.finman.import.readExportBytes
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
    var error by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<String?>(null) }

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
                val bytes = readExportBytes(context, uri)
                val parsed = parsePmExport(name.ifBlank { "export" }, bytes)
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
