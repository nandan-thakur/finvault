package app.finman.ui.passwords

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import app.finman.data.PasswordEntry
import app.finman.ui.components.CopyableField
import app.finman.ui.components.DetailTimestamps
import app.finman.ui.components.EditFormScaffold
import app.finman.ui.components.FieldSpacer
import app.finman.ui.components.SecretField
import app.finman.ui.components.VaultDetailScaffold
import app.finman.ui.components.VaultSecretField
import app.finman.ui.components.VaultTextField
import app.finman.ui.components.localPasswordStrength
import app.finman.ui.components.shareText
import app.finman.ui.docs.AttachmentSection
import app.finman.util.Clipboard
import kotlinx.coroutines.launch
import java.security.SecureRandom
import kotlin.math.log2

/**
 * Login detail. Observes the passwords Flow (not a one-shot load), so an
 * edit saved on the edit screen refreshes this screen on return. Delete
 * offers Snackbar Undo (re-insert with the original id); only after the
 * Snackbar times out do we navigate back.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun PasswordDetailScreen(
    passwordId: Long,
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

    val entries by dao.observePasswords().collectAsState(initial = emptyList())
    val entry = entries.firstOrNull { it.id == passwordId }

    fun copiedFeedback(label: String) {
        scope.launch {
            val suffix = Clipboard.clearMessage(context)
                .let { if (it.isEmpty()) "" else " — $it" }
            snackbarHostState.showSnackbar("$label copied$suffix")
        }
    }

    // Share sends metadata only (title, username, website) — never the password.
    val shareLogin = entry?.let { e ->
        {
            shareText(
                context,
                "Login: ${e.title}",
                "Login: ${e.title}\nUsername: ${e.username}\nWebsite: ${e.url}",
            )
        }
    }

    VaultDetailScaffold(
        title = entry?.title ?: "Loading…",
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope,
        sharedBoundsKey = "vault-item-$passwordId",
        sharedElementKey = "vault-title-$passwordId",
        onBack = onBack,
        onEdit = onEdit,
        onShare = shareLogin,
        onDeleteConfirmed = {
            val deleted = entry ?: return@VaultDetailScaffold
            scope.launch {
                dao.deletePassword(passwordId)
                val result = snackbarHostState.showSnackbar(
                    message = "Login deleted",
                    actionLabel = "Undo",
                )
                if (result == SnackbarResult.ActionPerformed) {
                    dao.insertPassword(deleted)
                } else {
                    onBack()
                }
            }
        },
        deleteTitle = "Delete login?",
        deleteMessage = "This deletes the login from your vault.",
        snackbarHostState = snackbarHostState,
    ) {
        val e = entry
        if (e == null) {
            Text("Loading…", modifier = Modifier.padding(16.dp))
        } else {
            CopyableField("Username", e.username, onCopied = ::copiedFeedback)
            FieldSpacer()
            SecretField("Password", e.password, "••••••••••", onCopied = ::copiedFeedback)
            FieldSpacer()
            PasswordStrengthRow(password = e.password)
            if (e.url.isNotEmpty()) {
                FieldSpacer()
                CopyableField("Website / app", e.url, onCopied = ::copiedFeedback)
            }
            if (e.notes.isNotEmpty()) {
                FieldSpacer()
                CopyableField("Notes", e.notes, onCopied = ::copiedFeedback)
            }
            FieldSpacer()
            AttachmentSection(ownerType = "PASSWORD", ownerId = passwordId)
            FieldSpacer()
            DetailTimestamps(createdAt = e.createdAt, updatedAt = e.updatedAt)
        }
    }
}

/**
 * Local password-strength row (1Password-style "Good" indicator): label +
 * bits + a progress bar, estimated on-device from the stored password.
 * No breach check — there is no backend to ask.
 */
@Composable
private fun PasswordStrengthRow(password: String) {
    val strength = localPasswordStrength(password)
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Password strength",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${strength.label} · ${strength.bits.toInt()} bits",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = strength.fraction,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Host part of a URL for display/matching, e.g. "https://www.facebook.com/x" -> "facebook.com". */
fun domainOf(url: String): String {
    var host = url.trim().lowercase()
        .removePrefix("https://").removePrefix("http://")
        .substringBefore('/').substringBefore('?').substringBefore('#')
    if (host.startsWith("www.")) host = host.removePrefix("www.")
    return host
}

private data class LoginFormSnapshot(
    val title: String,
    val username: String,
    val password: String,
    val url: String,
    val notes: String,
)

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
    var createdAt by remember { mutableStateOf(0L) }
    var loaded by remember { mutableStateOf(passwordId == null) }
    var error by remember { mutableStateOf<String?>(null) }
    var showGenerator by remember { mutableStateOf(false) }
    var generatorOptions by remember { mutableStateOf(PasswordOptions()) }
    var initial by remember {
        mutableStateOf<LoginFormSnapshot?>(if (passwordId == null) LoginFormSnapshot("", "", "", "", "") else null)
    }

    fun currentSnapshot() = LoginFormSnapshot(title, username, password, url, notes)
    val dirty = initial?.let { it != currentSnapshot() } ?: false

    LaunchedEffect(passwordId) {
        if (passwordId != null) {
            dao.getPassword(passwordId)?.let { e ->
                title = e.title
                username = e.username
                password = e.password
                url = e.url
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
        title = if (passwordId == null) "Add login" else "Edit login",
        dirty = dirty,
        onBackRequest = onBack,
        onSave = {
            // Username is NOT required: phone-only / SSO logins exist.
            error = when {
                title.isBlank() -> "Title is required"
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
                        // Keep the original creation date on edit, so the
                        // detail screen's "Added" date stays honest.
                        createdAt = if (passwordId == null) System.currentTimeMillis() else createdAt,
                        updatedAt = System.currentTimeMillis(),
                    )
                    if (passwordId == null) dao.insertPassword(entry)
                    else dao.updatePassword(entry)
                    onDone()
                }
            }
        },
        saveLabel = "Save login",
    ) {
        VaultTextField("Title (e.g. Gmail)", title, { title = it })
        FieldSpacer()
        VaultTextField("Username / email (optional)", username, { username = it })
        FieldSpacer()
        VaultSecretField(
            "Password", password, { password = it },
            supportingText = if (password.isNotEmpty()) {
                {
                    val strength = localPasswordStrength(password)
                    Text("${strength.label} · ${strength.bits.toInt()} bits")
                }
            } else null,
        )
        FieldSpacer()
        OutlinedButton(onClick = { showGenerator = true }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Refresh, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Generate password…")
        }
        FieldSpacer()
        VaultTextField(
            "Website / app (optional)", url, { url = it },
            supportingText = {
                val domain = domainOf(url)
                Text(
                    if (domain.isNotEmpty()) "Autofill matches this domain/app: $domain"
                    else "Used for autofill matching — a domain (facebook.com) or an app name",
                )
            },
        )
        FieldSpacer()
        VaultTextField("Notes (optional)", notes, { notes = it }, singleLine = false)
        FieldSpacer()
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error)
            FieldSpacer()
        }
    }

    if (showGenerator) {
        PasswordGeneratorSheet(
            options = generatorOptions,
            onOptionsChange = { generatorOptions = it },
            onUsePassword = { generated ->
                password = generated
                showGenerator = false
            },
            onDismiss = { showGenerator = false },
        )
    }
}

// ---- Password generator (fresh; NOT the archived statement-PDF builder) ----

/** Generator options for the inline sheet in Add/Edit Login. */
data class PasswordOptions(
    val length: Int = 16,
    val upper: Boolean = true,
    val lower: Boolean = true,
    val digits: Boolean = true,
    val symbols: Boolean = true,
)

private const val LOWER = "abcdefghijkmnopqrstuvwxyz"
private const val UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ"
private const val DIGITS = "23456789"
private const val SYMBOLS = "!@#\$%^&*-_+=?"

/** Pool size for the enabled character sets. */
fun PasswordOptions.poolSize(): Int =
    (if (lower) LOWER.length else 0) + (if (upper) UPPER.length else 0) +
        (if (digits) DIGITS.length else 0) + (if (symbols) SYMBOLS.length else 0)

/** Estimated entropy in bits: length × log2(pool). */
fun PasswordOptions.entropyBits(): Double {
    val pool = poolSize()
    if (pool <= 1 || length <= 0) return 0.0
    return length * log2(pool.toDouble())
}

fun passwordStrengthLabel(bits: Double): String = when {
    bits < 40 -> "Weak"
    bits < 60 -> "Fair"
    bits < 80 -> "Good"
    else -> "Strong"
}

/**
 * Generates a random password honouring [options]. Guarantees at least one
 * character from each enabled set, then shuffles. At least one set must be
 * enabled; an empty pool returns "".
 */
fun generatePassword(options: PasswordOptions): String {
    val pool = buildString {
        if (options.lower) append(LOWER)
        if (options.upper) append(UPPER)
        if (options.digits) append(DIGITS)
        if (options.symbols) append(SYMBOLS)
    }
    if (pool.isEmpty() || options.length <= 0) return ""
    val rnd = SecureRandom()
    val chars = ArrayList<Char>(options.length)
    // One from each enabled set, so toggles are honoured visibly.
    if (options.lower) chars += LOWER[rnd.nextInt(LOWER.length)]
    if (options.upper) chars += UPPER[rnd.nextInt(UPPER.length)]
    if (options.digits) chars += DIGITS[rnd.nextInt(DIGITS.length)]
    if (options.symbols) chars += SYMBOLS[rnd.nextInt(SYMBOLS.length)]
    while (chars.size < options.length) chars += pool[rnd.nextInt(pool.length)]
    java.util.Collections.shuffle(chars, rnd)
    return chars.joinToString("")
}

/** Generates a random password from letters, digits and symbols (legacy helper). */
fun generatePassword(length: Int): String =
    generatePassword(PasswordOptions(length = length))

/**
 * Inline password-generator sheet: length slider, character toggles,
 * entropy / strength indicator, and a Use Password button that fills the
 * form's password field. Fresh build — the archived PasswordBuilderSection
 * (statement-PDF passwords) is unrelated and was not reused.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PasswordGeneratorSheet(
    options: PasswordOptions,
    onOptionsChange: (PasswordOptions) -> Unit,
    onUsePassword: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // Preview regenerates live as the options change.
    var preview by remember { mutableStateOf(generatePassword(options)) }
    LaunchedEffect(options) { preview = generatePassword(options) }
    val bits = options.entropyBits()
    val strength = passwordStrengthLabel(bits)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Generate password", style = MaterialTheme.typography.titleLarge)
            Text(
                text = preview.ifEmpty { "Enable at least one character set" },
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Length: ${options.length}", modifier = Modifier.weight(1f))
                Text(
                    text = "$strength · ${bits.toInt()} bits",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Slider(
                value = options.length.toFloat(),
                onValueChange = { onOptionsChange(options.copy(length = it.toInt())) },
                valueRange = 8f..32f,
                steps = 24,
            )
            LinearProgressIndicator(
                progress = (bits / 128.0).toFloat().coerceIn(0f, 1f),
                modifier = Modifier.fillMaxWidth(),
            )
            GeneratorToggle("Lowercase (a–z)", options.lower) {
                onOptionsChange(options.copy(lower = it))
            }
            GeneratorToggle("Uppercase (A–Z)", options.upper) {
                onOptionsChange(options.copy(upper = it))
            }
            GeneratorToggle("Digits (0–9)", options.digits) {
                onOptionsChange(options.copy(digits = it))
            }
            GeneratorToggle("Symbols (!@#…)", options.symbols) {
                onOptionsChange(options.copy(symbols = it))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { preview = generatePassword(options) },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Regenerate")
                }
                Button(
                    onClick = { if (preview.isNotEmpty()) onUsePassword(preview) },
                    enabled = preview.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                ) { Text("Use password") }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun GeneratorToggle(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
