package app.finman.ui.notes

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.finman.data.FinManDatabase
import app.finman.data.SecureNoteEntry
import app.finman.ui.components.CopyableField
import app.finman.ui.components.DetailTimestamps
import app.finman.ui.components.EditFormScaffold
import app.finman.ui.components.FieldSpacer
import app.finman.ui.components.VaultDetailScaffold
import app.finman.ui.components.VaultTextField
import app.finman.ui.components.shareText
import app.finman.util.Clipboard
import kotlinx.coroutines.launch

/**
 * Secure-note detail. Observes the notes Flow (not a one-shot load), so an
 * edit saved on the edit screen refreshes this screen on return. Delete
 * offers Snackbar Undo (re-insert with the original id); only after the
 * Snackbar times out do we navigate back.
 *
 * Share sends the full note (title + body): a note is user-authored text,
 * not a credential, so — unlike logins and IDs, whose share is metadata
 * only — there is nothing secret to withhold from the share itself.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun NoteDetailScreen(
    noteId: Long,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    // Shared-transition wiring from MainActivity (DESIGN_LANGUAGE.md §2).
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).vaultDao() }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val entries by dao.observeNotes().collectAsState(initial = emptyList())
    val entry = entries.firstOrNull { it.id == noteId }

    fun copiedFeedback(label: String) {
        scope.launch {
            val suffix = Clipboard.clearMessage(context)
                .let { if (it.isEmpty()) "" else " — $it" }
            snackbarHostState.showSnackbar("$label copied$suffix")
        }
    }

    val shareNote = entry?.let { e ->
        {
            shareText(
                context,
                "Note: ${e.title}",
                "${e.title}\n\n${e.body}",
            )
        }
    }

    VaultDetailScaffold(
        title = entry?.title ?: "Loading…",
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope,
        sharedBoundsKey = "vault-item-$noteId",
        sharedElementKey = "vault-title-$noteId",
        onBack = onBack,
        onEdit = onEdit,
        onShare = shareNote,
        onDeleteConfirmed = {
            val deleted = entry ?: return@VaultDetailScaffold
            scope.launch {
                dao.deleteNote(noteId)
                val result = snackbarHostState.showSnackbar(
                    message = "Note deleted",
                    actionLabel = "Undo",
                )
                if (result == SnackbarResult.ActionPerformed) {
                    dao.insertNote(deleted)
                } else {
                    onBack()
                }
            }
        },
        deleteTitle = "Delete note?",
        deleteMessage = "This deletes the note from your vault.",
        snackbarHostState = snackbarHostState,
    ) {
        val e = entry
        if (e == null) {
            Text("Loading…", modifier = Modifier.padding(16.dp))
        } else {
            CopyableField("Note", e.body, onCopied = ::copiedFeedback)
            FieldSpacer()
            DetailTimestamps(createdAt = e.createdAt, updatedAt = e.updatedAt)
        }
    }
}

private data class NoteFormSnapshot(
    val title: String,
    val body: String,
)

@Composable
fun NoteEditScreen(
    noteId: Long?, // null = new
    onDone: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).vaultDao() }
    val scope = rememberCoroutineScope()

    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var createdAt by remember { mutableStateOf(0L) }
    var loaded by remember { mutableStateOf(noteId == null) }
    var error by remember { mutableStateOf<String?>(null) }
    var initial by remember {
        mutableStateOf<NoteFormSnapshot?>(if (noteId == null) NoteFormSnapshot("", "") else null)
    }

    fun currentSnapshot() = NoteFormSnapshot(title, body)
    val dirty = initial?.let { it != currentSnapshot() } ?: false

    LaunchedEffect(noteId) {
        if (noteId != null) {
            dao.getNote(noteId)?.let { e ->
                title = e.title
                body = e.body
                createdAt = e.createdAt
                initial = currentSnapshot()
            }
            loaded = true
        }
    }

    if (!loaded) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Text("Loading…")
        }
        return
    }

    EditFormScaffold(
        title = if (noteId == null) "Add note" else "Edit note",
        dirty = dirty,
        onBackRequest = onBack,
        onSave = {
            // Body is optional: a title-only note is valid.
            error = if (title.isBlank()) "Title is required" else null
            if (error == null) {
                scope.launch {
                    val entry = SecureNoteEntry(
                        id = noteId ?: 0,
                        title = title.trim(),
                        body = body.trim(),
                        // Keep the original creation date on edit, so the
                        // detail screen's "Added" date stays honest.
                        createdAt = if (noteId == null) System.currentTimeMillis() else createdAt,
                        updatedAt = System.currentTimeMillis(),
                    )
                    if (noteId == null) dao.insertNote(entry)
                    else dao.updateNote(entry)
                    onDone()
                }
            }
        },
        saveLabel = "Save note",
    ) {
        VaultTextField("Title", title, { title = it })
        FieldSpacer()
        VaultTextField(
            "Note",
            body,
            { body = it },
            modifier = Modifier.height(240.dp),
            singleLine = false,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
            ),
        )
        FieldSpacer()
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error)
            FieldSpacer()
        }
    }
}
