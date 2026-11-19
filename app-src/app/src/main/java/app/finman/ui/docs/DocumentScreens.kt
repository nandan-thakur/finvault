@file:OptIn(ExperimentalFoundationApi::class)

package app.finman.ui.docs

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.finman.data.DocumentEntry
import app.finman.data.FinManDatabase
import app.finman.security.FileVault
import app.finman.ui.components.ConfirmDeleteDialog
import app.finman.ui.components.EmptyListHint
import app.finman.ui.components.FieldSpacer
import app.finman.ui.components.VaultTextField
import app.finman.ui.components.formatVaultDate
import app.finman.ui.home.VaultFabClearance
import app.finman.ui.home.VaultSectionHeader
import app.finman.ui.home.VaultUiPrefs
import app.finman.ui.home.matchesDoc
import app.finman.ui.theme.pressScale
import app.finman.ui.theme.rememberPressScale
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val DOCUMENT_CATEGORIES = listOf("ID Proof", "Card Scan", "Statement", "Bill", "Other")

/**
 * Documents as the 4th Vault segment (Cards | Logins | IDs | Docs): search,
 * category chips with live counts, thumbnails, favourites. The add-document
 * FAB is the HomeScreen Scaffold FAB (Vault section = Docs) — this screen no
 * longer renders its own, so it cannot cover the last row.
 */
@Composable
fun DocumentsTab(
    modifier: Modifier = Modifier,
    onShowMessage: (String) -> Unit = {},
    /** Round 7: when true, launch the file picker once this tab is composed
     *  (the Vault landing's add-chooser requests a document while this tab
     *  is not composed, so [PickTriggerRegistry.pick] would otherwise be a
     *  no-op). Consumed via [onAutoPickConsumed]. */
    autoPick: Boolean = false,
    onAutoPickConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).documentDao() }
    val docs by dao.observeAll().collectAsState(initial = emptyList())
    var pendingDelete by remember { mutableStateOf<DocumentEntry?>(null) }
    var pendingRename by remember { mutableStateOf<DocumentEntry?>(null) }
    val scope = rememberCoroutineScope()
    // Save-to-file picker: one launcher for every doc (mime varies per doc, so
    // the contract is "*/*" and the doc's original name is the suggested file
    // name). The doc being saved is stashed in state when the icon is tapped
    // and read back when the picker returns.
    var pendingSaveDoc by remember { mutableStateOf<DocumentEntry?>(null) }
    val savePicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val doc = pendingSaveDoc
        pendingSaveDoc = null
        if (uri == null || doc == null) return@rememberLauncherForActivityResult // user cancelled
        scope.launch(Dispatchers.IO) {
            val result = saveDocumentToUri(context, doc, uri)
            withContext(Dispatchers.Main) { onShowMessage(result) }
        }
    }
    DocumentPickerHost(
        onPicked = { uri, name, mime, cat ->
            scope.launch(Dispatchers.IO) {
                val (storedName, sizeBytes) = context.contentResolver.openInputStream(uri)?.use { input ->
                    FileVault.encryptToVault(context, input)
                } ?: return@launch
                dao.insert(
                    DocumentEntry(
                        name = name, category = cat, mimeType = mime,
                        sizeBytes = sizeBytes, storedName = storedName,
                        ownerType = null, ownerId = null, createdAt = System.currentTimeMillis(),
                    ),
                )
            }
        },
    )
    // Declared after DocumentPickerHost, so the host's registration into
    // PickTriggerRegistry (DisposableEffect) has already run by the time
    // this effect fires.
    LaunchedEffect(autoPick) {
        if (autoPick) {
            PickTriggerRegistry.pick()
            onAutoPickConsumed()
        }
    }

    DocumentsTabContent(
        docs = docs,
        onOpen = { openDocument(context, it)?.let(onShowMessage) },
        onShare = { shareDocument(context, it)?.let(onShowMessage) },
        onSaveToFile = {
            pendingSaveDoc = it
            savePicker.launch(it.name)
        },
        onRename = { pendingRename = it },
        onDelete = { pendingDelete = it },
        modifier = modifier,
    )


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

    pendingRename?.let { doc ->
        RenameDocumentDialog(
            doc = doc,
            onDismiss = { pendingRename = null },
            onSave = { newName ->
                pendingRename = null
                scope.launch(Dispatchers.IO) {
                    dao.update(doc.copy(name = newName))
                    withContext(Dispatchers.Main) { onShowMessage("Renamed to “$newName”.") }
                }
            },
        )
    }
}


/**
 * Stateless production layout of the Documents tab: search field, category
 * chips, pinned section and rows. Destructive/file actions are callbacks so
 * the tab keeps the database and pickers; JVM screenshot tests render this
 * exact code path with synthetic documents.
 */
@Composable
internal fun DocumentsTabContent(
    docs: List<DocumentEntry>,
    onOpen: (DocumentEntry) -> Unit,
    onShare: (DocumentEntry) -> Unit,
    onSaveToFile: (DocumentEntry) -> Unit,
    onRename: (DocumentEntry) -> Unit,
    onDelete: (DocumentEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("All") }
    var favVersion by remember { mutableIntStateOf(0) }
    val favourites = remember(favVersion) { VaultUiPrefs.favouriteIds(context) }
    val categories = remember(docs) {
        listOf("All") + DOCUMENT_CATEGORIES.filter { c -> docs.any { it.category == c } }
    }
    val visible = docs.filter { (category == "All" || it.category == category) && matchesDoc(it, query) }
    val (favDocs, restDocs) = visible.partition { VaultUiPrefs.favouriteKey("DOC", it.id) in favourites }
    val ordered = favDocs + restDocs

    Column(modifier = modifier.fillMaxSize()) {

    OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        placeholder = { Text("Search documents…") },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { query = "" }) {
                    Icon(Icons.Filled.Clear, contentDescription = "Clear search")
                }
            }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = {}),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
    )
    LazyRow(
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
    ) {
        items(categories) { c ->
            val count = if (c == "All") docs.size else docs.count { it.category == c }
            FilterChip(
                selected = category == c,
                onClick = { category = c },
                label = { Text("$c · $count") },
            )
        }
    }
    if (docs.isEmpty()) {
        EmptyListHint("No documents yet.\nTap + to add ID proofs, scans, statements.", Icons.Filled.Description)
    } else if (ordered.isEmpty()) {
        EmptyListHint("No documents match.\nTry a different search or category.", Icons.Filled.Search)
    } else {
        LazyColumn(
            contentPadding = PaddingValues(bottom = VaultFabClearance),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (favDocs.isNotEmpty()) {
                stickyHeader { VaultSectionHeader("Pinned") }
            }
            items(ordered, key = { it.id }) { doc ->
                DocumentRow(
                    doc = doc,
                    onOpen = { onOpen(doc) },
                    onShare = { onShare(doc) },
                    onSaveToFile = { onSaveToFile(doc) },
                    onRename = { onRename(doc) },
                    onDelete = { onDelete(doc) },
                    isFavourite = VaultUiPrefs.favouriteKey("DOC", doc.id) in favourites,
                    onToggleFavourite = {
                        VaultUiPrefs.toggleFavourite(context, "DOC", doc.id)
                        favVersion++
                    },
                )
            }
        }
    }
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
    // Register in an effect (not during composition) and unregister on
    // dispose, so a host that leaves the screen stops answering picks.
    DisposableEffect(launcher) {
        val unregister = PickTriggerRegistry.register(launcher)
        onDispose { unregister() }
    }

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

/**
 * Registry so a FAB/row far from the picker host can launch it.
 *
 * Fixed fragility: the old version kept a single global lambda that the last
 * host to compose overwrote, and never unregistered it — with two hosts
 * composed at once (e.g. Home's quick-add host and an attachment host) the
 * first host's launcher was orphaned, and a disposed host's launcher could
 * still be invoked. This version keeps a stack: [register] returns an
 * unregister callback (called from DisposableEffect), and [pick] invokes the
 * most recently registered — i.e. the host on the visible screen.
 */
object PickTriggerRegistry {
    private val triggers = ArrayDeque<() -> Unit>()

    /** Registers a host; returns an unregister callback for onDispose. */
    fun register(launcher: ActivityResultLauncher<String>): () -> Unit {
        val trigger = { launcher.launch("*/*") }
        triggers.addLast(trigger)
        return { triggers.remove(trigger) }
    }

    /** Launches the picker of the most recently registered (visible) host. */
    fun pick() {
        triggers.lastOrNull()?.invoke()
    }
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

/**
 * Renames a document while keeping its original extension intact: whatever
 * extension the user typed is stripped and the original one re-appended, so
 * a rename can never drop or corrupt the extension — renaming "passport.pdf"
 * to "my-passport" or "my-passport.png" both yield "my-passport.pdf". A name
 * with no extension keeps none; a blank base falls back to the original name.
 */
fun renamePreservingExtension(originalName: String, typedName: String): String {
    val typed = typedName.trim()
    val dot = originalName.lastIndexOf('.')
    val ext = if (dot > 0 && dot < originalName.length - 1) originalName.substring(dot) else ""
    val typedDot = typed.lastIndexOf('.')
    val base = if (typedDot >= 0) typed.substring(0, typedDot).trim() else typed
    return if (base.isEmpty()) originalName else base + ext
}

@Composable
private fun RenameDocumentDialog(
    doc: DocumentEntry,
    onDismiss: () -> Unit,
    onSave: (newName: String) -> Unit,
) {
    var name by remember { mutableStateOf(doc.name) }
    val dot = doc.name.lastIndexOf('.')
    val ext = if (dot > 0 && dot < doc.name.length - 1) doc.name.substring(dot + 1) else null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename document") },
        text = {
            Column {
                VaultTextField(value = name, onValueChange = { name = it }, label = "Name")
                FieldSpacer()
                Text(
                    if (ext != null) "The .$ext extension is kept, even if you type a different one."
                    else "This document has no file extension.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val newName = renamePreservingExtension(doc.name, name)
                    if (newName != doc.name) onSave(newName) else onDismiss()
                },
            ) { Text("Rename") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Thumbnail for a document: a decrypted preview for images/PDFs, an icon otherwise. */
@Composable
private fun DocumentThumbnail(doc: DocumentEntry, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var bitmap by remember(doc.id, doc.storedName) { mutableStateOf<Bitmap?>(null) }
    val isImage = doc.mimeType.startsWith("image/")
    val isPdf = doc.mimeType == "application/pdf"
    LaunchedEffect(doc.id, doc.storedName) {
        if (!isImage && !isPdf) return@LaunchedEffect
        bitmap = withContext(Dispatchers.IO) {
            try {
                val tmp = FileVault.decryptToCache(context, doc.storedName, doc.name)
                if (isImage) decodeSampledThumb(tmp) else renderPdfThumb(tmp)
            } catch (_: Exception) {
                null
            }
        }
    }
    val shown = bitmap
    if (shown != null) {
        Image(
            bitmap = shown.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(RoundedCornerShape(8.dp)),
        )
    } else {
        Icon(
            when {
                isImage -> Icons.Filled.Image
                isPdf -> Icons.Filled.PictureAsPdf
                else -> Icons.Filled.Description
            },
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = modifier,
        )
    }
}

private fun decodeSampledThumb(file: File, targetPx: Int = 192): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    val maxSide = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
    var sample = 1
    while (maxSide / sample > targetPx) sample *= 2
    return BitmapFactory.decodeFile(
        file.absolutePath,
        BitmapFactory.Options().apply { inSampleSize = sample },
    )
}

private fun renderPdfThumb(file: File, targetPx: Int = 192): Bitmap? {
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
        PdfRenderer(pfd).use { renderer ->
            if (renderer.pageCount == 0) return null
            renderer.openPage(0).use { page ->
                val scale = targetPx.toFloat() / maxOf(page.width, page.height).coerceAtLeast(1)
                val bmp = Bitmap.createBitmap(
                    (page.width * scale).toInt().coerceAtLeast(1),
                    (page.height * scale).toInt().coerceAtLeast(1),
                    Bitmap.Config.ARGB_8888,
                )
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                return bmp
            }
        }
    }
}

@Composable
fun DocumentRow(
    doc: DocumentEntry,
    onOpen: () -> Unit,
    onDelete: (() -> Unit)? = null,
    isFavourite: Boolean = false,
    onToggleFavourite: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
    onSaveToFile: (() -> Unit)? = null,
    onRename: (() -> Unit)? = null,
) {
    // Press feedback (DESIGN_LANGUAGE.md §2): 1.0 -> 0.97 while pressed.
    // Docs have no detail screen, so no shared element here.
    val pressSource = remember { MutableInteractionSource() }
    val pressScale = rememberPressScale(pressSource)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .pressScale(pressScale)
            .clickable(
                interactionSource = pressSource,
                // Compose 1.7: clickable(interactionSource, ...) has no
                // default for `indication` — pass LocalIndication.current
                // to keep the default ripple.
                indication = LocalIndication.current,
                onClick = onOpen
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DocumentThumbnail(doc, Modifier.size(48.dp))
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(doc.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${doc.category} · ${formatSize(doc.sizeBytes)} · ${formatVaultDate(doc.createdAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // One inline toggle (pin state is visible at a glance); every
            // other action moves into the overflow menu so rows no longer
            // carry up to five competing icons.
            if (onToggleFavourite != null) {
                IconButton(onClick = onToggleFavourite, modifier = Modifier.size(36.dp)) {
                    Icon(
                        if (isFavourite) Icons.Filled.Star else Icons.Filled.StarBorder,
                        contentDescription = if (isFavourite) "Unpin ${doc.name}" else "Pin ${doc.name}",
                        tint = if (isFavourite) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (onShare != null || onSaveToFile != null || onRename != null || onDelete != null) {
                var menuOpen by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "More actions for ${doc.name}")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        if (onShare != null) {
                            DropdownMenuItem(
                                text = { Text("Share") },
                                leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                                onClick = { menuOpen = false; onShare() },
                            )
                        }
                        if (onSaveToFile != null) {
                            DropdownMenuItem(
                                text = { Text("Save to file") },
                                leadingIcon = { Icon(Icons.Filled.Download, contentDescription = null) },
                                onClick = { menuOpen = false; onSaveToFile() },
                            )
                        }
                        if (onRename != null) {
                            DropdownMenuItem(
                                text = { Text("Rename") },
                                leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                                onClick = { menuOpen = false; onRename() },
                            )
                        }
                        if (onDelete != null) {
                            DropdownMenuItem(
                                text = { Text("Delete") },
                                leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                                onClick = { menuOpen = false; onDelete() },
                            )
                        }
                    }
                }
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

/**
 * Decrypts to private cache and opens with the system viewer.
 * Returns an error message when opening fails instead of swallowing it —
 * callers surface it (Snackbar on Home/Vault, Toast on detail screens).
 * Returns null on success.
 */
fun openDocument(context: android.content.Context, doc: DocumentEntry): String? {
    return try {
        val tmp = FileVault.decryptToCache(context, doc.storedName, doc.name)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", tmp)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, doc.mimeType.ifEmpty { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(Intent.createChooser(intent, "Open ${doc.name}"))
        } catch (_: ActivityNotFoundException) {
            return "No app on this phone can open “${doc.name}”."
        }
        null
    } catch (e: Exception) {
        "Couldn’t open “${doc.name}”: ${e.message ?: "decryption failed"}"
    }
}

/**
 * Decrypts to private cache and hands the file to another app via the system
 * share sheet. Returns an error message when sharing fails instead of
 * swallowing it — callers surface it (Snackbar on Home/Vault, Toast on
 * detail screens). Returns null on success.
 *
 * No extra confirmation: the share sheet itself is the confirmation — the
 * file only leaves the vault to the app the user picks there.
 *
 * The decrypted temp file is deliberately NOT deleted here: the receiving app
 * reads it asynchronously, after this call returns. It is cleaned up by
 * [FileVault.wipeCache], called on lock, like the view-temp files.
 */
fun shareDocument(context: android.content.Context, doc: DocumentEntry): String? {
    return try {
        val tmp = FileVault.decryptToCache(context, doc.storedName, doc.name)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", tmp)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = doc.mimeType.ifEmpty { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, doc.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(Intent.createChooser(intent, "Share ${doc.name}"))
        } catch (_: ActivityNotFoundException) {
            return "No app on this phone can share “${doc.name}”."
        }
        null
    } catch (e: Exception) {
        "Couldn’t share “${doc.name}”: ${e.message ?: "decryption failed"}"
    }
}

/**
 * Exports a decrypted copy of [doc] to the user-chosen [uri] (from the
 * system save picker). Returns a message for the caller to surface —
 * success or failure. The decrypted temp file is deleted immediately in
 * [finally]: the user chose a permanent location, so no temp copy may linger.
 */
fun saveDocumentToUri(context: android.content.Context, doc: DocumentEntry, uri: Uri): String {
    var tmp: File? = null
    return try {
        tmp = FileVault.decryptToCache(context, doc.storedName, doc.name)
        val out = context.contentResolver.openOutputStream(uri)
            ?: throw IllegalStateException("couldn’t open the chosen location")
        out.use { sink -> tmp.inputStream().use { it.copyTo(sink) } }
        "Saved “${doc.name}”."
    } catch (e: Exception) {
        "Couldn’t save “${doc.name}”: ${e.message ?: "export failed"}"
    } finally {
        tmp?.delete()
    }
}

/** Attachments section for card/ID detail screens. */
@Composable
fun AttachmentSection(ownerType: String, ownerId: Long) {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).documentDao() }
    val docs by dao.observeForOwner(ownerType, ownerId).collectAsState(initial = emptyList())
    var pendingDelete by remember { mutableStateOf<DocumentEntry?>(null) }
    var pendingRename by remember { mutableStateOf<DocumentEntry?>(null) }
    val scope = rememberCoroutineScope()
    // Same save-to-file picker as the Docs list; detail screens have no
    // Snackbar host in scope, so the result is surfaced with a Toast.
    var pendingSaveDoc by remember { mutableStateOf<DocumentEntry?>(null) }
    val savePicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val doc = pendingSaveDoc
        pendingSaveDoc = null
        if (uri == null || doc == null) return@rememberLauncherForActivityResult // user cancelled
        scope.launch(Dispatchers.IO) {
            val result = saveDocumentToUri(context, doc, uri)
            withContext(Dispatchers.Main) {
                Toast.makeText(context, result, Toast.LENGTH_LONG).show()
            }
        }
    }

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
                    onOpen = {
                        openDocument(context, doc)?.let { error ->
                            // Detail screens have no Snackbar host in scope.
                            Toast.makeText(context, error, Toast.LENGTH_LONG).show()
                        }
                    },
                    onShare = {
                        shareDocument(context, doc)?.let { error ->
                            Toast.makeText(context, error, Toast.LENGTH_LONG).show()
                        }
                    },
                    onSaveToFile = {
                        pendingSaveDoc = doc
                        savePicker.launch(doc.name)
                    },
                    onRename = { pendingRename = doc },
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

    pendingRename?.let { doc ->
        RenameDocumentDialog(
            doc = doc,
            onDismiss = { pendingRename = null },
            onSave = { newName ->
                pendingRename = null
                scope.launch(Dispatchers.IO) {
                    dao.update(doc.copy(name = newName))
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Renamed to “$newName”.", Toast.LENGTH_LONG).show()
                    }
                }
            },
        )
    }
}
