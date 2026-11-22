package app.finman.ui.fresh

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.finman.backup.VaultRestoreGate
import app.finman.data.FinManDatabase
import app.finman.documents.DocumentFileState
import app.finman.documents.DocumentInventory
import app.finman.documents.DocumentOperations
import kotlinx.coroutines.CancellationException

/** An on-demand, non-destructive index of affected documents and unreferenced files. */
@Composable
internal fun DocumentChecksSection() {
    val context = LocalContext.current
    val epoch = remember { VaultRestoreGate.epoch }
    var expanded by remember { mutableStateOf(false) }
    var generation by remember { mutableIntStateOf(0) }
    var selectedId by remember { mutableStateOf<Long?>(null) }
    var result by remember { mutableStateOf<DocumentInventory?>(null) }
    var checking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(expanded, generation) {
        if (expanded) {
            checking = true; error = null; result = null
            try { result = DocumentOperations.inventory(context, epoch) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { error = failure.message ?: "Couldn't check document storage." }
            finally { checking = false }
        }
    }
    Column {
        Text("Find missing files and unavailable links without deleting anything.", style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = { expanded = true; generation++ }, enabled = !checking) { Text(if (checking) "Checking documents..." else "Check documents") }
        if (expanded) {
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            val selected = selectedId
            if (selected != null) {
                TextButton(onClick = { selectedId = null }) { Text("Back to checked documents") }
                val dao = remember { FinManDatabase.get(context).documentDao() }
                val rows by remember { dao.observeAll() }.collectAsState(initial = null)
                val document = rows?.firstOrNull { it.id == selected }
                if (document != null) {
                    Text(document.name, style = MaterialTheme.typography.titleMedium)
                    Text(listOf(document.category, document.personName).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                    DocumentRepairSection(document, onChanged = { selectedId = null; generation++ })
                } else Text(if (rows == null) "Loading document..." else "This document is no longer available. Recheck the list.")
            } else result?.let { report ->
                Text("${report.total} document${if (report.total == 1) "" else "s"} checked; ${report.issues.size} ${if (report.issues.size == 1) "needs" else "need"} attention.")
                if (report.issues.isEmpty()) Text("No missing files or unavailable links found.", style = MaterialTheme.typography.bodySmall)
                report.issues.forEach { (doc, health) ->
                    OutlinedButton(onClick = { selectedId = doc.id }, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth()) {
                            Text(doc.name)
                            val details = buildList {
                                if (health.file == DocumentFileState.MISSING) add("Missing file")
                                if (health.file == DocumentFileState.UNAVAILABLE) add("Storage unavailable")
                                if (health.ownerMissing) add("Unavailable link")
                            }
                            Text(details.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                            Text(listOf(doc.category, doc.personName).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                if (report.unreferencedFiles > 0) {
                    Spacer(Modifier.height(8.dp))
                    Text("${report.unreferencedFiles} file${if (report.unreferencedFiles == 1) " has" else "s have"} no current document entry. These files are kept. They may be recovery or unfinished-operation data; being unreferenced does not mean safe to delete.", style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(8.dp))
                Text("These checks do not test decryption integrity. Recheck after changes. No files or recovery copies are deleted by this check.", style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = { expanded = false; selectedId = null }) { Text("Hide document checks") }
        }
    }
}
