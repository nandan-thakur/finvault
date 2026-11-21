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
import app.finman.export.CsvExportData
import app.finman.export.CsvTarget
import app.finman.export.countRows
import app.finman.export.generateCsv
import app.finman.ui.fresh.RowDivider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * "Export for another app" — plaintext CSV for Bitwarden, LastPass,
 * NordPass, Dashlane or 1Password (formats per docs/csv-export-research.md).
 * The user picks ONE destination, confirms the plaintext risk, then chooses
 * where the file goes. The file never leaves the device through us.
 */
@Composable
fun CsvExportSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingTarget by remember { mutableStateOf<CsvTarget?>(null) }
    var status by remember { mutableStateOf<String?>(null) }

    val writePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri: Uri? ->
        val target = pendingTarget
        pendingTarget = null
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            val message = try {
                val dao = FinManDatabase.get(context).vaultDao()
                val data = CsvExportData(
                    logins = dao.getAllPasswords(),
                    notes = dao.getAllNotes(),
                    cards = dao.getAllCards(),
                    banks = dao.getAllBankAccounts(),
                    ids = dao.getAllIds(),
                )
                val csv = generateCsv(target, data)
                context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                    out.write(csv.toByteArray(Charsets.UTF_8))
                } ?: throw IllegalStateException("Couldn't open the chosen location.")
                "Exported ${countRows(data)} items for ${target.label}. " +
                    "The file is not encrypted - delete it after importing."
            } catch (e: Exception) {
                "Export failed: ${e.message}"
            }
            withContext(Dispatchers.Main) { status = message }
        }
    }

    Column {
        Text(
            "Move your vault to another password manager. Pick the app you're moving to; " +
                "the file is written in that app's own format.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        CsvTarget.entries.forEachIndexed { index, target ->
            if (index > 0) RowDivider()
            TextButton(
                onClick = { pendingTarget = target },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Export for ${target.label}")
            }
        }
        status?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    pendingTarget?.let { target ->
        // This dialog shows BEFORE the file picker: nothing is written until
        // the risk is confirmed AND a location is chosen.
        run {
            AlertDialog(
                onDismissRequest = { pendingTarget = null },
                title = { Text("Plaintext export") },
                text = {
                    Text(
                        "The CSV file is NOT encrypted - anyone who opens it can read every " +
                            "password and card number in it. It is written only where you choose, " +
                            "and never uploaded. Delete it after ${target.label} finishes importing.",
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                        writePicker.launch("finvault-export-${target.fileSlug}-$stamp.csv")
                        // pendingTarget stays set until the picker returns.
                    }) { Text("I understand, choose location") }
                },
                dismissButton = {
                    TextButton(onClick = { pendingTarget = null }) { Text("Cancel") }
                },
            )
        }
    }
}

