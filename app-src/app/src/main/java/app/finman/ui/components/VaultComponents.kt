package app.finman.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.finman.util.Clipboard
import kotlinx.coroutines.delay

/** A revealed secret auto-hides after this long. */
const val SECRET_AUTO_HIDE_MS = 15_000L

/**
 * A labelled secret row: masked value, tap eye to reveal, tap copy to copy.
 *
 * Safety rules:
 * - The copy button is DISABLED while the value is masked, so a masked
 *   row can never leak the real value to the clipboard. Copy is only
 *   possible after an explicit reveal (a dedicated, deliberate action).
 * - A revealed value hides itself again after [SECRET_AUTO_HIDE_MS].
 * - When [onCopied] is supplied, the copy reports through it (the host
 *   shows a Snackbar, "Copied — clears in 30s"); otherwise [Clipboard.copy]
 *   shows its Toast with the same message.
 */
@Composable
fun SecretField(
    label: String,
    value: String,
    masked: String,
    modifier: Modifier = Modifier,
    onCopied: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    var revealed by remember { mutableStateOf(false) }

    LaunchedEffect(revealed) {
        if (revealed) {
            delay(SECRET_AUTO_HIDE_MS)
            revealed = false
        }
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (revealed) value.ifEmpty { "—" } else masked,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
            }
            IconButton(onClick = { revealed = !revealed }) {
                Icon(
                    imageVector = if (revealed) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = if (revealed) "Hide" else "Show",
                )
            }
            IconButton(
                onClick = {
                    if (onCopied != null) {
                        if (Clipboard.copyText(context, label, value)) onCopied(label)
                    } else {
                        Clipboard.copy(context, label, value)
                    }
                },
                // Never copy while masked: the button only works after reveal.
                enabled = revealed && value.isNotEmpty(),
            ) {
                Icon(
                    imageVector = Icons.Filled.ContentCopy,
                    contentDescription = if (revealed) "Copy $label" else "Copy $label (reveal first)",
                )
            }
        }
    }
}

/** A plain (non-secret) labelled row with a copy button. */
@Composable
fun CopyableField(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onCopied: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    Card(
        modifier = modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = value.ifEmpty { "—" },
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            if (value.isNotEmpty()) {
                IconButton(onClick = {
                    if (onCopied != null) {
                        if (Clipboard.copyText(context, label, value)) onCopied(label)
                    } else {
                        Clipboard.copy(context, label, value)
                    }
                }) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = "Copy $label",
                    )
                }
            }
        }
    }
}

/** Single-line text input used on add/edit screens. */
@Composable
fun VaultTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    isError: Boolean = false,
    supportingText: (@Composable (() -> Unit))? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = singleLine,
        keyboardOptions = keyboardOptions,
        visualTransformation = visualTransformation,
        isError = isError,
        supportingText = supportingText,
        modifier = modifier.fillMaxWidth(),
    )
}

/**
 * A secret text input for edit screens (password / CVV / PIN): masked with
 * [PasswordVisualTransformation] by default, with an eye toggle, and a
 * revealed value hides itself again after [SECRET_AUTO_HIDE_MS].
 */
@Composable
fun VaultSecretField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    isError: Boolean = false,
    supportingText: (@Composable (() -> Unit))? = null,
) {
    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(revealed) {
        if (revealed) {
            delay(SECRET_AUTO_HIDE_MS)
            revealed = false
        }
    }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = keyboardOptions,
        visualTransformation = if (revealed) VisualTransformation.None
        else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { revealed = !revealed }) {
                Icon(
                    imageVector = if (revealed) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = if (revealed) "Hide" else "Show",
                )
            }
        },
        isError = isError,
        supportingText = supportingText,
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
fun FieldSpacer() = Spacer(Modifier.height(12.dp))

@Composable
fun EmptyListHint(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (icon != null) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
            )
            Spacer(Modifier.height(16.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

@Composable
fun ScreenTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(bottom = 16.dp),
    )
}

@Composable
fun RowSpacer() = Spacer(Modifier.width(8.dp))

/** Standard delete-confirmation dialog used across vault screens. */
@Composable
fun ConfirmDeleteDialog(
    title: String,
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Delete", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/** Shared top row for detail screens: back, edit, delete. */
@Composable
fun DetailHeaderRow(
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDeleteRequest: () -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth()) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onEdit) {
            Icon(Icons.Filled.Edit, contentDescription = "Edit")
        }
        IconButton(onClick = onDeleteRequest) {
            Icon(Icons.Filled.Delete, contentDescription = "Delete")
        }
    }
}

/**
 * Shared detail-screen scaffold: header row (back / edit / delete),
 * [ConfirmDeleteDialog] wired to [onDeleteConfirmed], a [Scaffold] with a
 * Snackbar host (so callers can offer Undo after a delete), and a scrolling
 * content column. Detail screens observe a DAO Flow for their entry, so an
 * edit saved elsewhere refreshes this screen on return.
 */
@Composable
fun VaultDetailScaffold(
    title: String,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDeleteConfirmed: () -> Unit,
    deleteTitle: String,
    deleteMessage: String,
    snackbarHostState: SnackbarHostState,
    content: @Composable ColumnScope.() -> Unit,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(16.dp),
        ) {
            DetailHeaderRow(
                onBack = onBack,
                onEdit = onEdit,
                onDeleteRequest = { confirmDelete = true },
            )
            ScreenTitle(title)
            content()
        }
    }
    if (confirmDelete) {
        ConfirmDeleteDialog(
            title = deleteTitle,
            message = deleteMessage,
            onConfirm = { confirmDelete = false; onDeleteConfirmed() },
            onDismiss = { confirmDelete = false },
        )
    }
}

/**
 * Shared add/edit-screen scaffold: back row, title, a scrolling form area,
 * and a sticky Save + Cancel at the bottom (above the keyboard via
 * [imePadding]). Leaving with unsaved changes ([dirty]) shows a
 * "Discard changes?" confirmation instead of silently dropping the edit.
 * [onBackRequest] is only called once the user has confirmed discarding
 * (or when nothing is dirty).
 */
@Composable
fun EditFormScaffold(
    title: String,
    dirty: Boolean,
    onBackRequest: () -> Unit,
    onSave: () -> Unit,
    saveLabel: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    var showDiscard by remember { mutableStateOf(false) }

    fun requestBack() {
        if (dirty) showDiscard = true else onBackRequest()
    }
    BackHandler { requestBack() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(16.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = ::requestBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
        }
        ScreenTitle(title)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            content = content,
        )
        Spacer(Modifier.height(8.dp))
        Button(onClick = onSave, modifier = Modifier.fillMaxWidth()) {
            Text(saveLabel)
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = ::requestBack, modifier = Modifier.fillMaxWidth()) {
            Text("Cancel")
        }
    }

    if (showDiscard) {
        AlertDialog(
            onDismissRequest = { showDiscard = false },
            title = { Text("Discard changes?") },
            text = { Text("You have unsaved changes that will be lost.") },
            confirmButton = {
                TextButton(onClick = { showDiscard = false; onBackRequest() }) {
                    Text("Discard", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscard = false }) { Text("Keep editing") }
            },
        )
    }
}
