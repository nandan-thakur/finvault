package app.finman.ui.components

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import app.finman.data.PasswordEntry
import app.finman.ui.theme.skeletonBaseColor
import app.finman.ui.theme.vaultSharedBounds
import app.finman.ui.theme.vaultSharedElement
import app.finman.util.Clipboard
import com.valentinilk.shimmer.shimmer
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.log2
import kotlinx.coroutines.delay

/** A revealed secret auto-hides after this long. */
const val SECRET_AUTO_HIDE_MS = 15_000L

/** "3 Jul 2025, 09:08" in the device timezone. */
fun formatVaultTimestamp(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDateTime()
        .format(DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm"))

/** Short date for list rows: "3 Jul 2025". */
fun formatVaultDate(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
        .format(DateTimeFormatter.ofPattern("d MMM yyyy"))

data class LocalPasswordStrength(val label: String, val bits: Double, val fraction: Float)

/**
 * Local-only strength estimate for a stored password: pool size from the
 * character classes actually present × length. Same thresholds as the
 * generator sheet (Weak < 40 bits, Fair < 60, Good < 80, Strong otherwise).
 * Nothing leaves the phone; there is no breach check.
 */
fun localPasswordStrength(password: String): LocalPasswordStrength {
    var pool = 0
    if (password.any { it.isLowerCase() }) pool += 26
    if (password.any { it.isUpperCase() }) pool += 26
    if (password.any { it.isDigit() }) pool += 10
    if (password.any { !it.isLetterOrDigit() }) pool += 32
    val bits = if (pool <= 1 || password.isEmpty()) 0.0
    else password.length * log2(pool.toDouble())
    val label = when {
        bits < 40 -> "Weak"
        bits < 60 -> "Fair"
        bits < 80 -> "Good"
        else -> "Strong"
    }
    return LocalPasswordStrength(label, bits, (bits / 128.0).toFloat().coerceIn(0f, 1f))
}

data class PasswordHealth(val total: Int, val reused: Int, val weak: Int, val short: Int)

/**
 * Local-only password health over the vault's logins, computed in memory:
 * [reused] counts logins whose password is used by more than one login,
 * [weak] counts logins under 40 bits, [short] counts logins under 8 chars.
 * No network, no breach API.
 */
fun passwordHealth(passwords: List<PasswordEntry>): PasswordHealth {
    val reused = passwords.groupBy { it.password }
        .filter { it.value.size > 1 }
        .values.sumOf { it.size }
    var weak = 0
    var short = 0
    passwords.forEach {
        if (localPasswordStrength(it.password).bits < 40) weak++
        if (it.password.length < 8) short++
    }
    return PasswordHealth(passwords.size, reused, weak, short)
}

/**
 * Shares non-secret text via the system chooser. Callers must only pass
 * metadata (title, username, website, card label, last 4) — never a
 * password, full card number, CVV, PIN or ID number.
 */
fun shareText(context: Context, subject: String, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, subject))
}

/**
 * "Added …" / "Last edited …" footer for detail screens, from the
 * entity's own createdAt / updatedAt. "Last edited" only shows once an
 * edit has actually happened (more than a second after creation).
 */
@Composable
fun DetailTimestamps(createdAt: Long, updatedAt: Long) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            "Added ${formatVaultTimestamp(createdAt)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (updatedAt - createdAt > 1_000) {
            Text(
                "Last edited ${formatVaultTimestamp(updatedAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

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
        shape = MaterialTheme.shapes.medium,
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
        shape = MaterialTheme.shapes.medium,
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
fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        modifier = modifier.padding(bottom = 16.dp),
    )
}

/**
 * Skeleton rows shown while the vault loads after unlock (DESIGN_LANGUAGE.md
 * §3). Modifier order rule (library requirement): `.shimmer()` BEFORE
 * `.background()` — it affects all subsequent modifiers and children.
 * Base colour comes from [skeletonBaseColor] (light 0xFFE3E3E3, dark
 * 0xFF2A2A2A, deep black 0xFF1E1E1E via the scheme tokens).
 */
@Composable
fun VaultSkeletonList(rows: Int = 6) {
    val base = skeletonBaseColor()
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
    ) {
        repeat(rows) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .shimmer()
                        .background(base, CircleShape),
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.6f)
                            .height(14.dp)
                            .shimmer()
                            .background(base, RoundedCornerShape(4.dp)),
                    )
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.4f)
                            .height(12.dp)
                            .shimmer()
                            .background(base, RoundedCornerShape(4.dp)),
                    )
                }
            }
        }
    }
}

/** Skeleton for the Home stat strip: four grey tiles in the same 64dp row. */
@Composable
fun StatStripSkeleton() {
    val base = skeletonBaseColor()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        repeat(4) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(width = 36.dp, height = 14.dp)
                        .shimmer()
                        .background(base, RoundedCornerShape(4.dp)),
                )
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .size(width = 28.dp, height = 10.dp)
                        .shimmer()
                        .background(base, RoundedCornerShape(4.dp)),
                )
            }
        }
    }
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

/** Shared top row for detail screens: back, share (optional), edit, delete. */
@Composable
fun DetailHeaderRow(
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDeleteRequest: () -> Unit,
    onShare: (() -> Unit)? = null,
) {
    Row(modifier = Modifier.fillMaxWidth()) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
        }
        Spacer(Modifier.weight(1f))
        if (onShare != null) {
            IconButton(onClick = onShare) {
                Icon(Icons.Filled.Share, contentDescription = "Share")
            }
        }
        IconButton(onClick = onEdit) {
            Icon(Icons.Filled.Edit, contentDescription = "Edit")
        }
        IconButton(onClick = onDeleteRequest) {
            Icon(Icons.Filled.Delete, contentDescription = "Delete")
        }
    }
}

/**
 * Shared detail-screen scaffold: header row (back / share / edit / delete),
 * [ConfirmDeleteDialog] wired to [onDeleteConfirmed], a [Scaffold] with a
 * Snackbar host (so callers can offer Undo after a delete), and a scrolling
 * content column. Detail screens observe a DAO Flow for their entry, so an
 * edit saved elsewhere refreshes this screen on return. [onShare] shares
 * non-secret metadata only; null hides the share button.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun VaultDetailScaffold(
    title: String,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDeleteConfirmed: () -> Unit,
    deleteTitle: String,
    deleteMessage: String,
    snackbarHostState: SnackbarHostState,
    onShare: (() -> Unit)? = null,
    // Shared-transition wiring (DESIGN_LANGUAGE.md §2): when both scopes
    // and a key are supplied, the detail root shares bounds with the item
    // row ("vault-item-{id}") and the title shares with the row title
    // ("vault-title-{id}"). Null = no shared element (edit screens and
    // any future caller that doesn't navigate from a row).
    // NOTE (2026-11-17 perf fix): the list rows no longer carry these
    // keys, so these states are currently UNMATCHED and inert — the
    // detail renders in place via the NavHost transition. Kept, not
    // deleted, so the morph can come back if rows ever get a cheap
    // (e.g. visibility-gated) shared form.
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    sharedBoundsKey: Any? = null,
    sharedElementKey: Any? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    // Shared-content states (DESIGN_LANGUAGE.md §2): rememberSharedContentState
    // is @Composable, so the states are created here — not inside the
    // vaultSharedBounds/vaultSharedElement helpers. The scopes and keys
    // are stable for the screen's lifetime, so the conditional creation
    // returns the same state on every recomposition. Keys match the
    // item rows ("vault-item-{id}" / "vault-title-{id}").
    val boundsState =
        if (sharedTransitionScope != null && sharedBoundsKey != null) {
            sharedTransitionScope.rememberSharedContentState(sharedBoundsKey)
        } else {
            null
        }
    val elementState =
        if (sharedTransitionScope != null && sharedElementKey != null) {
            sharedTransitionScope.rememberSharedContentState(sharedElementKey)
        } else {
            null
        }
    val titleModifier =
        if (sharedTransitionScope != null && animatedVisibilityScope != null && elementState != null) {
            sharedTransitionScope.vaultSharedElement(animatedVisibilityScope, elementState)
        } else {
            Modifier
        }
    // Shared bounds for the whole detail root (applied below, after
    // fillMaxSize, so the full screen animates out of the item row).
    val sharedBoundsModifier =
        if (sharedTransitionScope != null && animatedVisibilityScope != null && boundsState != null) {
            sharedTransitionScope.vaultSharedBounds(animatedVisibilityScope, boundsState)
        } else {
            Modifier
        }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(sharedBoundsModifier)
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(16.dp),
        ) {
            DetailHeaderRow(
                onBack = onBack,
                onEdit = onEdit,
                onDeleteRequest = { confirmDelete = true },
                onShare = onShare,
            )
            ScreenTitle(title, modifier = titleModifier)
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
        Button(
            onClick = onSave,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = MaterialTheme.shapes.large,
        ) {
            Text(saveLabel, style = MaterialTheme.typography.titleMedium)
        }
        TextButton(
            onClick = ::requestBack,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
        ) {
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
