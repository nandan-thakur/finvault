package app.finman.ui.fresh

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.finman.backup.VaultRestoreGate
import app.finman.data.DocumentEntry
import app.finman.documents.DocumentFileState
import app.finman.documents.DocumentHealth
import app.finman.documents.DocumentOperations
import app.finman.documents.DocumentOwner
import app.finman.documents.DocumentOwnerChoices
import app.finman.ui.docs.queryFileMeta
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class ReplacementChoice(val expected: DocumentEntry, val uri: Uri, val fileName: String, val mime: String, val epoch: Long)

/** Diagnosis never mutates. Replacement and link changes each require explicit confirmation. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DocumentRepairSection(doc: DocumentEntry, onChanged: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val epoch = remember(doc.id) { VaultRestoreGate.epoch }
    var generation by remember { mutableIntStateOf(0) }
    var health by remember(doc.id) { mutableStateOf<DocumentHealth?>(null) }
    var error by remember(doc.id) { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    var pickedFor by remember { mutableStateOf<Pair<DocumentEntry, Long>?>(null) }
    var replacement by remember { mutableStateOf<ReplacementChoice?>(null) }
    var standaloneFor by remember { mutableStateOf<DocumentEntry?>(null) }
    var relinkFor by remember { mutableStateOf<DocumentEntry?>(null) }
    var choices by remember { mutableStateOf<DocumentOwnerChoices?>(null) }
    var selected by remember { mutableStateOf<DocumentOwner?>(null) }
    LaunchedEffect(doc, generation) {
        health = null
        try { health = DocumentOperations.inspect(context, doc, epoch) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { error = failure.message ?: "Document checks are unavailable. Try again." }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val request = pickedFor; pickedFor = null
        if (uri == null || request == null) { working = false; return@rememberLauncherForActivityResult }
        scope.launch {
            try {
                val meta = withContext(Dispatchers.IO) { queryFileMeta(context, uri) }
                replacement = ReplacementChoice(request.first, uri, meta.first, meta.third, request.second)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { error = "Couldn't read this file: ${failure.message ?: "choose it again"}" }
            finally { working = false }
        }
    }
    val saveLink: (DocumentEntry, DocumentOwner?) -> Unit = { expected, target ->
        working = true
        scope.launch {
            try {
                DocumentOperations.updateOwner(context, expected, target, epoch)
                error = null; generation++; onChanged()
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { error = "Link was not changed: ${failure.message ?: "try again"}" }
            finally { standaloneFor = null; relinkFor = null; working = false }
        }
    }
    val state = health
    if (state?.file != DocumentFileState.PRESENT || state?.ownerMissing == true || error != null) {
        Spacer(Modifier.height(16.dp))
        SectionTitle("Document checks")
        Spacer(Modifier.height(8.dp))
        when (state?.file) {
            DocumentFileState.MISSING -> {
                Text("The encrypted file is missing. This entry and its details have been kept. Full backups stop rather than leave it out.", color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(8.dp))
                Text("Choose the matching original file below, or restore a known full backup from Settings.", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { error = null; pickedFor = doc to epoch; working = true; picker.launch("*/*") }, enabled = !working) {
                    Text("Choose replacement file")
                }
            }
            DocumentFileState.UNAVAILABLE -> Text("The storage reference is unavailable or is not a regular file. Existing data was kept. Restore a known full backup or check storage before trying again.", color = MaterialTheme.colorScheme.error)
            null -> if (error == null) Text("Checking document storage and link...", style = MaterialTheme.typography.bodySmall)
            else -> Unit
        }
        if (state?.ownerMissing == true) {
            Spacer(Modifier.height(8.dp))
            Text("The linked card, login or ID is unavailable. Checking this link does not delete the document or any file.", color = MaterialTheme.colorScheme.error)
            FlowRow {
                TextButton(onClick = { standaloneFor = doc }, enabled = !working) { Text("Keep standalone") }
                TextButton(onClick = {
                    error = null; relinkFor = doc; choices = null; selected = null
                    scope.launch {
                        try { choices = DocumentOperations.ownerChoices(context, epoch) }
                        catch (cancelled: CancellationException) { throw cancelled }
                        catch (failure: Exception) { error = failure.message ?: "Couldn't load items."; relinkFor = null }
                    }
                }, enabled = !working) { Text("Relink") }
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        TextButton(onClick = { error = null; generation++ }, enabled = !working) { Text("Recheck") }
        Spacer(Modifier.height(8.dp))
    }
    replacement?.let { choice ->
        AlertDialog(onDismissRequest = { if (!working) replacement = null },
            title = { Text("Replace missing file?") },
            text = { Text("Document: ${choice.expected.name}\nPicked file: ${choice.fileName}\n\nName, category, person and links stay unchanged. Only the file, size and type are updated. Your picked source is kept.") },
            confirmButton = { TextButton(enabled = !working, onClick = {
                working = true
                scope.launch {
                    try {
                        DocumentOperations.replaceMissing(context, choice.expected, choice.mime, choice.epoch, {
                            context.contentResolver.openInputStream(choice.uri) ?: throw IllegalStateException("Couldn't read the chosen file.")
                        })
                        error = null; generation++; onChanged()
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (failure: Exception) { error = "File was not replaced: ${failure.message ?: "try again"}" }
                    finally { replacement = null; working = false }
                }
            }) { Text("Replace file") } },
            dismissButton = { TextButton(enabled = !working, onClick = { replacement = null }) { Text("Cancel") } })
    }
    standaloneFor?.let { expected ->
        AlertDialog(onDismissRequest = { if (!working) standaloneFor = null }, title = { Text("Keep this document standalone?") },
            text = { Text("Only the unavailable link will be removed. The document details and any file stay in your vault.") },
            confirmButton = { TextButton(enabled = !working, onClick = { saveLink(expected, null) }) { Text("Keep standalone") } },
            dismissButton = { TextButton(enabled = !working, onClick = { standaloneFor = null }) { Text("Cancel") } })
    }
    relinkFor?.let { expected ->
        AlertDialog(onDismissRequest = { if (!working) relinkFor = null }, title = { Text("Link document to an item") },
            text = { Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                Text("Choose the exact item. The document details and file stay unchanged.")
                val available = choices
                if (available == null) Text("Loading items...")
                else {
                    if (available.items.isEmpty()) Text("No unique items are available. Add or rename an item, then try again.")
                    available.items.forEach { item ->
                        Row(Modifier.fillMaxWidth().clickable(enabled = !working) { selected = item }.padding(vertical = 4.dp)) {
                            RadioButton(selected = selected == item, onClick = { if (!working) selected = item })
                            Column(Modifier.weight(1f).padding(top = 8.dp)) {
                                Text(item.label)
                                Text(item.description, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    if (available.ambiguousCount > 0) Text("${available.ambiguousCount} indistinguishable duplicate items are not shown. Rename one first to make the choice clear.", style = MaterialTheme.typography.bodySmall)
                }
            } },
            confirmButton = { TextButton(enabled = !working && selected != null, onClick = { selected?.let { saveLink(expected, it) } }) { Text("Save link") } },
            dismissButton = { TextButton(enabled = !working, onClick = { relinkFor = null }) { Text("Cancel") } })
    }
}
