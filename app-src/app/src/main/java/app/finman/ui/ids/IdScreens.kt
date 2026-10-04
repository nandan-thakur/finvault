package app.finman.ui.ids

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.finman.data.FinManDatabase
import app.finman.data.IdEntry
import app.finman.ui.components.CopyableField
import app.finman.ui.components.FieldSpacer
import app.finman.ui.components.ScreenTitle
import app.finman.ui.components.SecretField
import app.finman.ui.components.VaultTextField
import app.finman.ui.docs.AttachmentSection
import app.finman.ui.scan.IdScanResult
import kotlinx.coroutines.launch

private val ID_TYPES = listOf(
    "Aadhaar", "PAN", "Driving Licence", "Passport", "Voter ID", "Other",
)

@Composable
fun IdDetailScreen(
    idEntryId: Long,
    onBack: () -> Unit,
    onEdit: () -> Unit,
) {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).vaultDao() }
    val scope = rememberCoroutineScope()
    var entry by remember { mutableStateOf<IdEntry?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(idEntryId) { entry = dao.getId(idEntryId) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Row {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onEdit) {
                Icon(Icons.Filled.Edit, contentDescription = "Edit")
            }
            IconButton(onClick = { confirmDelete = true }) {
                Icon(Icons.Filled.Delete, contentDescription = "Delete")
            }
        }
        val e = entry
        if (e == null) {
            Text("Loading…", modifier = Modifier.padding(16.dp))
        } else {
            ScreenTitle(e.label)
            CopyableField("ID type", e.idType)
            FieldSpacer()
            val digits = e.idNumber.filter(Char::isDigit)
            val masked = if (digits.length > 4) {
                "•••• " + digits.takeLast(4)
            } else {
                "••••••••"
            }
            SecretField("ID number", e.idNumber, masked)
            if (e.nameOnId.isNotEmpty()) {
                FieldSpacer()
                CopyableField("Name on ID", e.nameOnId)
            }
            if (e.validTill.isNotEmpty()) {
                FieldSpacer()
                CopyableField("Valid till", e.validTill)
            }
            if (e.address.isNotEmpty()) {
                FieldSpacer()
                CopyableField("Address", e.address)
            }
            if (e.notes.isNotEmpty()) {
                FieldSpacer()
                CopyableField("Notes", e.notes)
            }
            FieldSpacer()
            AttachmentSection(ownerType = "ID", ownerId = idEntryId)
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ID?") },
            text = { Text("This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            dao.deleteId(idEntryId)
                            confirmDelete = false
                            onBack()
                        }
                    },
                ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            },
        )
    }
}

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
    var loaded by remember { mutableStateOf(idEntryId == null) }
    var error by remember { mutableStateOf<String?>(null) }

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
            }
            loaded = true
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Row {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
        }
        ScreenTitle(if (idEntryId == null) "Add ID" else "Edit ID")
        if (!loaded) {
            Text("Loading…")
        } else {
            if (idEntryId == null) {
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
            VaultTextField("ID number", idNumber, { idNumber = it })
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
            Button(
                onClick = {
                    error = when {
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
                                updatedAt = System.currentTimeMillis(),
                            )
                            if (idEntryId == null) dao.insertId(entry)
                            else dao.updateId(entry)
                            onDone()
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Save ID")
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
                Text("Cancel")
            }
        }
    }
}
