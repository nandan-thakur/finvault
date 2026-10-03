package app.finman.ui.passwords

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import app.finman.data.PasswordEntry
import app.finman.ui.components.CopyableField
import app.finman.ui.components.FieldSpacer
import app.finman.ui.components.ScreenTitle
import app.finman.ui.components.SecretField
import app.finman.ui.components.VaultTextField
import kotlinx.coroutines.launch
import java.security.SecureRandom

@Composable
fun PasswordDetailScreen(
    passwordId: Long,
    onBack: () -> Unit,
    onEdit: () -> Unit,
) {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).vaultDao() }
    val scope = rememberCoroutineScope()
    var entry by remember { mutableStateOf<PasswordEntry?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(passwordId) { entry = dao.getPassword(passwordId) }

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
            ScreenTitle(e.title)
            CopyableField("Username", e.username)
            FieldSpacer()
            SecretField("Password", e.password, "••••••••••")
            if (e.url.isNotEmpty()) {
                FieldSpacer()
                CopyableField("URL / App", e.url)
            }
            if (e.notes.isNotEmpty()) {
                FieldSpacer()
                CopyableField("Notes", e.notes)
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete password?") },
            text = { Text("This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            dao.deletePassword(passwordId)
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
fun PasswordEditScreen(
    passwordId: Long?, // null = new
    onDone: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).vaultDao() }
    val scope = rememberCoroutineScope()

    var title by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var loaded by remember { mutableStateOf(passwordId == null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(passwordId) {
        if (passwordId != null) {
            dao.getPassword(passwordId)?.let { e ->
                title = e.title
                username = e.username
                password = e.password
                url = e.url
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
        ScreenTitle(if (passwordId == null) "Add password" else "Edit password")
        if (!loaded) {
            Text("Loading…")
        } else {
            VaultTextField("Title (e.g. Gmail)", title, { title = it })
            FieldSpacer()
            VaultTextField("Username / email", username, { username = it })
            FieldSpacer()
            VaultTextField("Password", password, { password = it })
            FieldSpacer()
            OutlinedButton(onClick = { password = generatePassword(20) }) {
                Icon(Icons.Filled.Refresh, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Generate strong password")
            }
            FieldSpacer()
            VaultTextField("URL / App (optional)", url, { url = it })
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
                        title.isBlank() -> "Title is required"
                        username.isBlank() -> "Username is required"
                        password.isEmpty() -> "Password is required"
                        else -> null
                    }
                    if (error == null) {
                        scope.launch {
                            val entry = PasswordEntry(
                                id = passwordId ?: 0,
                                title = title.trim(),
                                username = username.trim(),
                                password = password,
                                url = url.trim(),
                                notes = notes.trim(),
                                updatedAt = System.currentTimeMillis(),
                            )
                            if (passwordId == null) dao.insertPassword(entry)
                            else dao.updatePassword(entry)
                            onDone()
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Save password")
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
                Text("Cancel")
            }
        }
    }
}

/** Generates a random password from letters, digits and symbols. */
fun generatePassword(length: Int): String {
    val chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#\$%^&*-_+=?"
    val rnd = SecureRandom()
    return buildString {
        repeat(length) { append(chars[rnd.nextInt(chars.length)]) }
    }
}
