package app.finman.ui.docs

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.core.content.FileProvider
import app.finman.data.DocumentEntry
import app.finman.data.FinManDatabase
import app.finman.security.FileVault
import app.finman.ui.components.ConfirmDeleteDialog
import app.finman.ui.components.EmptyListHint
import app.finman.ui.components.FieldSpacer
import app.finman.ui.components.VaultTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val DOCUMENT_CATEGORIES = listOf("ID Proof", "Card Scan", "Statement", "Bill", "Other")

/** Standalone documents tab. */
@Composable
fun DocumentsTab() {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).documentDao() }
    val docs by dao.observeAll().collectAsState(initial = emptyList())
    var pendingDelete by remember { mutableStateOf<DocumentEntry?>(null) }
    val scope = rememberCoroutineScope()
    DocumentPickerHost(
        onPicked = { uri, name, mime, category ->
            scope.launch(Dispatchers.IO) {
                val (storedName, sizeBytes) = context.contentResolver.openInputStream(uri)?.use { input ->
                    FileVault.encryptToVault(context, input)
                } ?: return@launch
                dao.insert(
                    DocumentEntry(
                        name = name, category = category, mimeType = mime,
                        sizeBytes = sizeBytes, storedName = storedName,
                        ownerType = null, ownerId = null, createdAt = System.currentTimeMillis(),
                    ),
                )
            }
        },
    )

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (docs.isEmpty()) {
                EmptyListHint("No documents yet.\nTap + to add ID proofs, scans, statements.", Icons.Filled.Description)
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(docs, key = { it.id }) { doc ->
                        DocumentRow(
                            doc = doc,
                            onOpen = { openDocument(context, doc) },
                            onDelete = { pendingDelete = doc },
                        )
                    }
                }
            }
            FloatingActionButton(
                onClick = { PickTriggerRegistry.pick() },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp),
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Add document")
            }
        }
    }

    pendingDelete?.let { doc ->
        ConfirmDeleteDialog(
            title = "Delete document?",
            message = "“${doc.name}” will be permanently deleted from the vault.",
            onConfirm = {
                scope.launch(Dispatchers.IO) {
                    dao.delete(doc)
                    FileVault.deleteBlob(context, doc.storedName)
                }
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
        )
    }
}

/**
 * Small self-contained file picker host. Drop it anywhere you need
 * "pick a file → encrypted into the vault".
 */
@Composable
fun DocumentPickerHost(
    ownerType: String? = null,
    ownerId: Long? = null,
    onPicked: ((uri: Uri, name: String, mime: String, category: String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingUri by remember { mutableStateOf<Uri?>(null) }
    var pendingName by remember { mutableStateOf("") }
    var pendingMime by remember { mutableStateOf("*/*") }
    var showMeta by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val (name, size, mime) = queryFileMeta(context, uri)
        pendingUri = uri
        pendingName = name
        pendingMime = mime.ifEmpty { "*/*" }
        showMeta = true
    }
    // Expose the launcher trigger via a remembered callback holder.
    PickTriggerRegistry.register(launcher)

    if (showMeta && pendingUri != null) {
        AddDocumentDialog(
            initialName = pendingName,
            onDismiss = { showMeta = false; pendingUri = null },
            onSave = { name, category ->
                val uri = pendingUri ?: return@AddDocumentDialog
                showMeta = false
                pendingUri = null
                if (onPicked != null) {
                    onPicked(uri, name, pendingMime, category)
                } else {
                    scope.launch(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            val (storedName, sizeBytes) = FileVault.encryptToVault(context, input)
                            FinManDatabase.get(context).documentDao().insert(
                                DocumentEntry(
                                    name = name, category = category, mimeType = pendingMime,
                                    sizeBytes = sizeBytes, storedName = storedName,
                                    ownerType = ownerType, ownerId = ownerId,
                                    createdAt = System.currentTimeMillis(),
                                ),
                            )
                        }
                    }
                }
            },
        )
    }
}

/** Registry so a FAB/row far from the picker host can launch it. */
object PickTriggerRegistry {
    private var launch: (() -> Unit)? = null
    fun register(launcher: androidx.activity.result.ActivityResultLauncher<String>) {
        launch = { launcher.launch("*/*") }
    }
    fun pick() = launch?.invoke()
}

fun queryFileMeta(context: android.content.Context, uri: Uri): Triple<String, Long, String> {
    var name = "document"
    var size = -1L
    var mime = context.contentResolver.getType(uri) ?: ""
    context.contentResolver.query(uri, null, null, null, null)?.use { c ->
        if (c.moveToFirst()) {
            c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let {
                name = c.getString(it) ?: name
            }
            c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 }?.let {
                size = c.getLong(it)
            }
        }
    }
    return Triple(name, size, mime)
}

@Composable
private fun AddDocumentDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onSave: (name: String, category: String) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var category by remember { mutableStateOf("Other") }
    var menuOpen by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add document") },
        text = {
            Column {
                VaultTextField(value = name, onValueChange = { name = it }, label = "Name")
                FieldSpacer()
                OutlinedButton(onClick = { menuOpen = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(category, modifier = Modifier.weight(1f))
                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DOCUMENT_CATEGORIES.forEach { c ->
                        DropdownMenuItem(
                            text = { Text(c) },
                            onClick = { category = c; menuOpen = false },
                        )
                    }
                }
                FieldSpacer()
                Text(
                    "Stored encrypted in the vault. Only decrypted briefly while viewing.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (name.isNotBlank()) onSave(name.trim(), category) },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun DocumentRow(
    doc: DocumentEntry,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clickable(onClick = onOpen),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Description, contentDescription = null)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(doc.name, fontWeight = FontWeight.Medium)
                Text(
                    "${doc.category} · ${formatSize(doc.sizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = "Delete document")
            }
        }
    }
}

fun formatSize(bytes: Long): String {
    if (bytes < 0) return "?"
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return "%.1f KB".format(kb)
    return "%.1f MB".format(kb / 1024)
}

/** Decrypts to private cache and opens with the system viewer. */
fun openDocument(context: android.content.Context, doc: DocumentEntry) {
    try {
        val tmp = FileVault.decryptToCache(context, doc.storedName, doc.name)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", tmp)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, doc.mimeType.ifEmpty { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Open ${doc.name}"))
    } catch (_: Exception) {
        // Best-effort viewer; failures stay silent in MVP.
    }
}

/** Attachments section for card/ID detail screens. */
@Composable
fun AttachmentSection(ownerType: String, ownerId: Long) {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).documentDao() }
    val docs by dao.observeForOwner(ownerType, ownerId).collectAsState(initial = emptyList())
    var pendingDelete by remember { mutableStateOf<DocumentEntry?>(null) }
    val scope = rememberCoroutineScope()

    DocumentPickerHost(ownerType = ownerType, ownerId = ownerId)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Attachments", fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            TextButton(onClick = { PickTriggerRegistry.pick() }) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Attach file")
            }
        }
        if (docs.isEmpty()) {
            Text(
                "No attachments.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            docs.forEach { doc ->
                DocumentRow(
                    doc = doc,
                    onOpen = { openDocument(context, doc) },
                    onDelete = { pendingDelete = doc },
                )
            }
        }
    }

    pendingDelete?.let { doc ->
        ConfirmDeleteDialog(
            title = "Delete attachment?",
            message = "“${doc.name}” will be permanently deleted.",
            onConfirm = {
                scope.launch(Dispatchers.IO) {
                    dao.delete(doc)
                    FileVault.deleteBlob(context, doc.storedName)
                }
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
        )
    }
}
