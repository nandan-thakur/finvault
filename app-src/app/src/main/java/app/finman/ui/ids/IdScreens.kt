package app.finman.ui.ids

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.finman.data.FinManDatabase
import app.finman.data.IdEntry
import app.finman.ui.components.CopyableField
import app.finman.ui.components.DetailTimestamps
import app.finman.ui.components.EditFormScaffold
import app.finman.ui.components.FieldSpacer
import app.finman.ui.components.SecretField
import app.finman.ui.components.VaultDetailScaffold
import app.finman.ui.components.VaultTextField
import app.finman.ui.components.shareText
import app.finman.ui.docs.AttachmentSection
import app.finman.ui.scan.IdScanResult
import app.finman.util.Clipboard
import kotlinx.coroutines.launch

private val ID_TYPES = listOf(
    "Aadhaar", "PAN", "Driving Licence", "Passport", "Voter ID", "Vehicle RC", "Other",
)

/** Template chips shown on Add ID: pre-select the type and launch the scanner. */
private val ID_TEMPLATES = listOf("Aadhaar", "PAN", "Passport", "Driving Licence", "Vehicle RC")

/**
 * ID detail. Observes the ids Flow (not a one-shot load), so an edit saved
 * on the edit screen refreshes this screen on return. Delete offers
 * Snackbar Undo (re-insert with the original id); only after the Snackbar
 * times out do we navigate back.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun IdDetailScreen(
    idEntryId: Long,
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

    val entries by dao.observeIds().collectAsState(initial = emptyList())
    val entry = entries.firstOrNull { it.id == idEntryId }

    fun copiedFeedback(label: String) {
        scope.launch {
            val suffix = Clipboard.clearMessage(context)
                .let { if (it.isEmpty()) "" else " — $it" }
            snackbarHostState.showSnackbar("$label copied$suffix")
        }
    }

    // Share sends metadata only (label, type, name) — never the ID number.
    val shareId = entry?.let { e ->
        {
            shareText(
                context,
                "ID: ${e.label}",
                "ID: ${e.label}\nType: ${e.idType}\nName: ${e.nameOnId}",
            )
        }
    }

    VaultDetailScaffold(
        title = entry?.label ?: "Loading…",
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope,
        sharedBoundsKey = "vault-item-$idEntryId",
        sharedElementKey = "vault-title-$idEntryId",
        onBack = onBack,
        onEdit = onEdit,
        onShare = shareId,
        onDeleteConfirmed = {
            val deleted = entry ?: return@VaultDetailScaffold
            scope.launch {
                dao.deleteId(idEntryId)
                val result = snackbarHostState.showSnackbar(
                    message = "ID deleted",
                    actionLabel = "Undo",
                )
                if (result == SnackbarResult.ActionPerformed) {
                    dao.insertId(deleted)
                } else {
                    onBack()
                }
            }
        },
        deleteTitle = "Delete ID?",
        deleteMessage = "This deletes the ID from your vault.",
        snackbarHostState = snackbarHostState,
    ) {
        val e = entry
        if (e == null) {
            Text("Loading…", modifier = Modifier.padding(16.dp))
        } else {
            CopyableField("ID type", e.idType, onCopied = ::copiedFeedback)
            FieldSpacer()
            SecretField("ID number", e.idNumber, maskIdNumber(e.idNumber), onCopied = ::copiedFeedback)
            if (e.nameOnId.isNotEmpty()) {
                FieldSpacer()
                CopyableField("Name on ID", e.nameOnId, onCopied = ::copiedFeedback)
            }
            if (e.validTill.isNotEmpty()) {
                FieldSpacer()
                CopyableField("Valid till", e.validTill, onCopied = ::copiedFeedback)
            }
            if (e.address.isNotEmpty()) {
                FieldSpacer()
                CopyableField("Address", e.address, onCopied = ::copiedFeedback)
            }
            if (e.notes.isNotEmpty()) {
                FieldSpacer()
                CopyableField("Notes", e.notes, onCopied = ::copiedFeedback)
            }
            FieldSpacer()
            AttachmentSection(ownerType = "ID", ownerId = idEntryId)
            FieldSpacer()
            DetailTimestamps(createdAt = e.createdAt, updatedAt = e.updatedAt)
        }
    }
}

/** Masked ID number: all but the last 4 characters hidden, grouped in 4s. */
fun maskIdNumber(idNumber: String): String {
    val raw = idNumber.trim()
    if (raw.length <= 4) return "••••"
    val digitsOnly = raw.all(Char::isDigit)
    val masked = "•".repeat(raw.length - 4) + raw.takeLast(4)
    return if (digitsOnly) masked.chunked(4).joinToString(" ") else masked
}

private data class IdFormSnapshot(
    val idType: String,
    val label: String,
    val idNumber: String,
    val nameOnId: String,
    val validTill: String,
    val address: String,
    val notes: String,
)

@Composable
fun IdEditScreen(
    idEntryId: Long?, // null = new
    onDone: () -> Unit,
    onBack: () -> Unit,
    onScanClick: () -> Unit = {},
    scanResult: IdScanResult? = null,
    onScanConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).vaultDao() }
    val scope = rememberCoroutineScope()

    var idType by remember { mutableStateOf(ID_TYPES[0]) }
    var typeMenuOpen by remember { mutableStateOf(false) }
    var label by remember { mutableStateOf("") }
    var idNumber by remember { mutableStateOf("") }
    var nameOnId by remember { mutableStateOf("") }
    var validTill by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var createdAt by remember { mutableStateOf(0L) }
    var loaded by remember { mutableStateOf(idEntryId == null) }
    var error by remember { mutableStateOf<String?>(null) }
    var initial by remember {
        mutableStateOf<IdFormSnapshot?>(if (idEntryId == null) IdFormSnapshot(ID_TYPES[0], "", "", "", "", "", "") else null)
    }

    fun currentSnapshot() = IdFormSnapshot(idType, label, idNumber, nameOnId, validTill, address, notes)
    val dirty = initial?.let { it != currentSnapshot() } ?: false

    // Apply a fresh ID scan into the form, then clear it.
    LaunchedEffect(scanResult) {
        scanResult?.let { r ->
            if (r.idType in ID_TYPES) idType = r.idType
            if (idNumber.isEmpty()) idNumber = r.idNumber
            if (nameOnId.isEmpty() && r.nameOnId.isNotEmpty()) nameOnId = r.nameOnId
            if (address.isEmpty() && r.address.isNotEmpty()) address = r.address
            if (notes.isEmpty() && r.notes.isNotEmpty()) notes = r.notes
            onScanConsumed()
        }
    }

    LaunchedEffect(idEntryId) {
        if (idEntryId != null) {
            dao.getId(idEntryId)?.let { e ->
                idType = e.idType
                label = e.label
                idNumber = e.idNumber
                nameOnId = e.nameOnId
                validTill = e.validTill
                address = e.address
                notes = e.notes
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
        title = if (idEntryId == null) "Add ID" else "Edit ID",
        dirty = dirty,
        onBackRequest = onBack,
        onSave = {
            error = validateIdNumber(idType, idNumber)
                ?: when {
                    label.isBlank() -> "Label is required"
                    idNumber.isBlank() -> "ID number is required"
                    else -> null
                }
            if (error == null) {
                scope.launch {
                    val entry = IdEntry(
                        id = idEntryId ?: 0,
                        idType = idType,
                        label = label.trim(),
                        idNumber = idNumber.trim(),
                        nameOnId = nameOnId.trim(),
                        validTill = validTill.trim(),
                        address = address.trim(),
                        notes = notes.trim(),
                        // Keep the original creation date on edit, so the
                        // detail screen's "Added" date stays honest.
                        createdAt = if (idEntryId == null) System.currentTimeMillis() else createdAt,
                        updatedAt = System.currentTimeMillis(),
                    )
                    if (idEntryId == null) dao.insertId(entry)
                    else dao.updateId(entry)
                    onDone()
                }
            }
        },
        saveLabel = "Save ID",
    ) {
        if (idEntryId == null) {
            // Template chips: pick a type and jump straight into the scanner.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                ID_TEMPLATES.forEach { template ->
                    AssistChip(
                        onClick = { idType = template; onScanClick() },
                        label = { Text(template) },
                    )
                    Spacer(Modifier.width(8.dp))
                }
            }
            FieldSpacer()
            OutlinedButton(
                onClick = onScanClick,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Scan ID") }
            FieldSpacer()
        }
        OutlinedButton(onClick = { typeMenuOpen = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Type: $idType", modifier = Modifier.weight(1f))
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(
            expanded = typeMenuOpen,
            onDismissRequest = { typeMenuOpen = false },
        ) {
            ID_TYPES.forEach { t ->
                DropdownMenuItem(
                    text = { Text(t) },
                    onClick = { idType = t; typeMenuOpen = false },
                )
            }
        }
        FieldSpacer()
        VaultTextField("Label (e.g. Nandan — Aadhaar)", label, { label = it })
        FieldSpacer()
        VaultTextField(
            "ID number", idNumber, { idNumber = it },
            isError = validateIdNumber(idType, idNumber) != null,
            supportingText = validateIdNumber(idType, idNumber)?.let { { Text(it) } },
        )
        FieldSpacer()
        VaultTextField("Name on ID (optional)", nameOnId, { nameOnId = it })
        FieldSpacer()
        VaultTextField("Valid till (optional)", validTill, { validTill = it })
        FieldSpacer()
        VaultTextField("Address (optional)", address, { address = it }, singleLine = false)
        FieldSpacer()
        VaultTextField("Notes (optional)", notes, { notes = it }, singleLine = false)
        FieldSpacer()
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error)
            FieldSpacer()
        }
    }
}

// ---- ID validation ----

/** PAN format: 5 letters, 4 digits, 1 letter (ABCDE1234F). */
fun panValid(number: String): Boolean =
    Regex("""^[A-Z]{5}[0-9]{4}[A-Z]$""").matches(number.trim().uppercase())

// Verhoeff tables (Aadhaar uses the Verhoeff checksum on its 12 digits).
private val VERHOEFF_D = arrayOf(
    intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9),
    intArrayOf(1, 2, 3, 4, 0, 6, 7, 8, 9, 5),
    intArrayOf(2, 3, 4, 0, 1, 7, 8, 9, 5, 6),
    intArrayOf(3, 4, 0, 1, 2, 8, 9, 5, 6, 7),
    intArrayOf(4, 0, 1, 2, 3, 9, 5, 6, 7, 8),
    intArrayOf(5, 9, 8, 7, 6, 0, 4, 3, 2, 1),
    intArrayOf(6, 5, 9, 8, 7, 1, 0, 4, 3, 2),
    intArrayOf(7, 6, 5, 9, 8, 2, 1, 0, 4, 3),
    intArrayOf(8, 7, 6, 5, 9, 3, 2, 1, 0, 4),
    intArrayOf(9, 8, 7, 6, 5, 4, 3, 2, 1, 0),
)
private val VERHOEFF_P = arrayOf(
    intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9),
    intArrayOf(1, 5, 7, 6, 2, 8, 3, 0, 9, 4),
    intArrayOf(5, 8, 0, 3, 7, 9, 6, 1, 4, 2),
    intArrayOf(8, 0, 1, 3, 2, 4, 9, 6, 7, 5),
    intArrayOf(9, 4, 5, 3, 1, 2, 6, 8, 7, 0),
    intArrayOf(4, 2, 8, 6, 5, 7, 3, 9, 0, 1),
    intArrayOf(2, 7, 9, 3, 8, 0, 6, 4, 1, 5),
    intArrayOf(7, 0, 4, 6, 9, 1, 3, 2, 5, 8),
)

/** Verhoeff checksum: true when the 12-digit Aadhaar number is valid. */
fun aadhaarValid(number: String): Boolean {
    val digits = number.filter(Char::isDigit)
    if (digits.length != 12) return false
    var c = 0
    for (i in digits.indices) {
        val d = digits[digits.length - 1 - i] - '0'
        c = VERHOEFF_D[c][VERHOEFF_P[i % 8][d]]
    }
    return c == 0
}

/** Returns an error message when [idType]'s number is malformed, else null. */
fun validateIdNumber(idType: String, idNumber: String): String? {
    if (idNumber.isBlank()) return null // "required" is reported by the save check
    return when (idType) {
        "Aadhaar" -> {
            val digits = idNumber.filter(Char::isDigit)
            when {
                digits.length != 12 -> "Aadhaar is 12 digits"
                !aadhaarValid(digits) -> "Aadhaar fails the checksum — check the digits"
                else -> null
            }
        }
        "PAN" -> if (!panValid(idNumber)) "PAN looks like ABCDE1234F" else null
        else -> null
    }
}
