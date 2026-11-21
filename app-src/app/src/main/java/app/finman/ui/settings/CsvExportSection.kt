package app.finman.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
import app.finman.data.FinManDatabase
import app.finman.export.GenericExportData
import app.finman.export.PlaintextZip
import app.finman.export.countGenericRows
import app.finman.export.generateGenericCsv
import app.finman.security.FileVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * "To another app" — ONE generic plaintext CSV export plus the full
 * unencrypted ZIP (CSV + document files), user scope 21 Nov 2026: the five
 * per-vendor writers are gone by user request.
 *
 * Flow per export: snapshot the vault → plaintext-risk confirmation →
 * save-location picker. Files never leave the device through us.
 */
@Composable
fun CsvExportSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Set while the risk dialog is up: the snapshot to write after confirmation.
    var pendingCsv by remember { mutableStateOf<GenericExportData?>(null) }
    var pendingZip by remember { mutableStateOf<GenericExportData?>(null) }
    var showFormatChoice by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    suspend fun snapshot(): GenericExportData {
        val db = FinManDatabase.get(context)
        val dao = db.vaultDao()
        return GenericExportData(
            logins = dao.getAllPasswords(),
            notes = dao.getAllNotes(),
            cards = dao.getAllCards(),
            banks = dao.getAllBankAccounts(),
            ids = dao.getAllIds(),
            documents = db.documentDao().getAll(),
        )
    }

    val csvPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri: Uri? ->
        val data = pendingCsv
        pendingCsv = null
        if (uri == null || data == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            val message = try {
                val csv = generateGenericCsv(data)
                context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                    out.write(csv.toByteArray(Charsets.UTF_8))
                } ?: throw IllegalStateException("Couldn't open the chosen location.")
                "Exported ${countGenericRows(data)} items to CSV. " +
                    "The file is not encrypted - delete it after use."
            } catch (e: Exception) {
                "Export failed: ${e.message}"
            }
            withContext(Dispatchers.Main) { status = message }
        }
    }

    val zipPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri: Uri? ->
        val data = pendingZip
        pendingZip = null
        if (uri == null || data == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            val message = try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    PlaintextZip.writeZip(
                        data = data,
                        openBlob = { storedName ->
                            runCatching {
                                FileVault.openDecryptedStream(context, storedName)
                            }.getOrNull()
                        },
                        out = out,
                    )
                } ?: throw IllegalStateException("Couldn't open the chosen location.")
                "Exported ${countGenericRows(data)} items and ${data.documents.size} file(s) to ZIP. " +
                    "The file is not encrypted - delete it after use."
            } catch (e: Exception) {
                "Export failed: ${e.message}"
            }
            withContext(Dispatchers.Main) { status = message }
        }
    }

    fun begin(zip: Boolean) {
        loading = true
        status = null
        scope.launch(Dispatchers.IO) {
            val data = snapshot()
            withContext(Dispatchers.Main) {
                loading = false
                if (zip) pendingZip = data else pendingCsv = data
            }
        }
    }

    Column {
        Text(
            "Export your data as CSV, or as a ZIP that also holds your attached files " +
                "and can be imported back into FinVault. The file is NOT encrypted: " +
                "anyone who opens it can read everything in it.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        TextButton(
            onClick = { showFormatChoice = true },
            enabled = !loading,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Export vault data")
        }
        if (loading) {
            Spacer(Modifier.height(8.dp))
            Text("Preparing…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        status?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    if (showFormatChoice) {
        AlertDialog(
            onDismissRequest = { showFormatChoice = false },
            title = { Text("Export vault data") },
            text = {
                Text(
                    "CSV holds your data only. The ZIP holds the same data " +
                        "plus every attached file, and can be imported back into FinVault."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showFormatChoice = false
                    begin(zip = true)
                }) { Text("ZIP (CSV + files)") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showFormatChoice = false
                    begin(zip = false)
                }) { Text("CSV (data only)") }
            },
        )
    }

    fun stamp() = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())

    pendingCsv?.let { data ->
        AlertDialog(
            onDismissRequest = { pendingCsv = null },
            title = { Text("Export ${countGenericRows(data)} items to CSV?") },
            text = {
                Text(
                    "The CSV is NOT encrypted - it lists every password, card number and account " +
                        "in plain text. Other apps can usually import it after mapping the columns; " +
                        "that is not guaranteed. Delete the file after use.\n\n" +
                        "Documents are listed by name only; use the ZIP export to include the files.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    csvPicker.launch("finvault-export-${stamp()}.csv")
                }) { Text("I understand, choose location") }
            },
            dismissButton = {
                TextButton(onClick = { pendingCsv = null }) { Text("Cancel") }
            },
        )
    }

    pendingZip?.let { data ->
        AlertDialog(
            onDismissRequest = { pendingZip = null },
            title = { Text("Export everything as ZIP?") },
            text = {
                Text(
                    "The ZIP is NOT encrypted - it contains every password, card number and " +
                        "account in plain text, plus all ${data.documents.size} document file(s) " +
                        "as readable files. FinVault can import this ZIP back on any phone. " +
                        "Delete it after use.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    zipPicker.launch("finvault-export-${stamp()}.zip")
                }) { Text("I understand, choose location") }
            },
            dismissButton = {
                TextButton(onClick = { pendingZip = null }) { Text("Cancel") }
            },
        )
    }
}
