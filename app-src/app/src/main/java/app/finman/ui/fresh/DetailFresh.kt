@file:OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.finman.ui.fresh

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import app.finman.data.BankAccountEntry
import app.finman.data.DocumentCategories
import app.finman.data.DocumentEntry
import app.finman.data.FinManDatabase
import app.finman.security.BiometricHelper
import app.finman.security.FileVault
import app.finman.ui.docs.openDocument
import app.finman.ui.docs.saveDocumentToUri
import app.finman.ui.docs.shareDocument
import app.finman.util.Clipboard
import app.finman.util.formatCardNumber
import app.finman.util.maskPan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Shared bits for the five detail screens. */

@Composable
private fun DetailColumn(
    currentTab: FreshTab,
    onSelectTab: (FreshTab) -> Unit,
    topBar: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize().screenBg()) {
        topBar()
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            content()
            Spacer(Modifier.height(24.dp))
        }
        FreshBottomBar(current = currentTab, onSelect = onSelectTab)
    }
}

/** Star + edit actions for detail top bars. */
@Composable
private fun DetailActions(
    favKind: String,
    favId: Long,
    onEdit: () -> Unit,
) {
    val context = LocalContext.current
    var fav by remember { mutableStateOf(VaultUiPrefs.favouriteIds(context).contains(VaultUiPrefs.favouriteKey(favKind, favId))) }
    IconButton(onClick = {
        fav = VaultUiPrefs.toggleFavourite(context, favKind, favId)
    }) {
        Icon(
            if (fav) Icons.Filled.Star else Icons.Filled.StarBorder,
            contentDescription = if (fav) "Unpin from Home" else "Pin to Home",
            tint = if (fav) Color(0xFFB8860B) else ink(),
        )
    }
    IconButton(onClick = onEdit) {
        Icon(Icons.Filled.Edit, contentDescription = "Edit", tint = ink())
    }
}

/** Runs [block] directly: the app is already unlocked, so no extra credential prompt. */
private fun withRevealAuth(
    context: android.content.Context,
    title: String,
    block: () -> Unit,
) {
    // The app is already unlocked when this screen is open, so reveal and copy
    // do not prompt again. The app lock itself is unchanged.
    block()
}

/** Detail row with a label, a value, and a copy action (no secret). */
@Composable
private fun CopyRow(label: String, value: String, mono: Boolean = false, copyLabel: String = label) {
    val context = LocalContext.current
    ItemRow(
        onClick = null,
        title = {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = ink2())
            Spacer(Modifier.height(2.dp))
            Text(
                value,
                style = if (mono) {
                    MaterialTheme.typography.titleMedium.copy(fontFamily = app.finman.ui.theme.FinMonoFamily)
                } else {
                    MaterialTheme.typography.titleMedium
                },
                color = ink(),
            )
        },
        trailing = {
            IconButton(onClick = { Clipboard.copy(context, copyLabel, value) }) {
                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy $label", tint = ink())
            }
        },
    )
}

/** Detail row for a secret: masked by default, reveal/copy use the already-unlocked vault session. */
@Composable
private fun SecretRow(
    label: String,
    secret: String,
    masked: String,
    copyLabel: String = label,
    sharedRevealed: Boolean? = null,
    emptyLabel: String? = null,
) {
    val context = LocalContext.current
    var ownRevealed by remember(secret) { mutableStateOf(false) }
    val revealed = sharedRevealed ?: ownRevealed
    ItemRow(
        onClick = null,
        title = {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = ink2())
            Spacer(Modifier.height(2.dp))
            if (revealed) {
                // The actual secret: allowed to wrap so it stays readable.
                Text(
                    if (secret.isEmpty() && emptyLabel != null) emptyLabel else secret,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = app.finman.ui.theme.FinMonoFamily,
                    ),
                    color = ink(),
                )
            } else {
                MaskedSecretText(
                    full = masked,
                    compact = "••• " + masked.filter(Char::isDigit).takeLast(4),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = app.finman.ui.theme.FinMonoFamily,
                        fontSize = 15.sp,
                    ),
                    color = ink(),
                )
            }
        },
        trailing = {
            if (sharedRevealed == null) IconButton(onClick = {
                if (revealed) {
                    ownRevealed = false
                } else {
                    withRevealAuth(context, "Reveal $label") { ownRevealed = true }
                }
            }) {
                Icon(
                    if (revealed) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = if (revealed) "Hide $label" else "Reveal $label",
                    tint = ink(),
                )
            }
            IconButton(onClick = {
                withRevealAuth(context, "Copy $label") {
                    Clipboard.copy(context, copyLabel, secret)
                }
            }) {
                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy $label", tint = ink())
            }
        },
    )
}

/** Red-tinted filled button inside the delete confirm dialog. */
@Composable
private fun DeleteConfirmDialog(
    title: String,
    itemName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
        text = {
            Text(
                "$itemName will be removed from your vault. This cannot be undone.",
                style = MaterialTheme.typography.bodyLarge,
                color = ink2(),
            )
        },
        confirmButton = {
            Surface(
                shape = PillShape,
                color = Color(0xFFFDE7E4),
            ) {
                Text(
                    title.removeSuffix("?"),
                    modifier = Modifier
                        .clickable(onClick = onConfirm)
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.titleSmall,
                    color = Color(0xFFC5221F),
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = emerald()) }
        },
    )
}

@Composable
private fun DangerActionRow(label: String, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = PillShape,
        color = Color.Transparent,
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFC5221F).copy(alpha = 0.4f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(vertical = 14.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Delete, contentDescription = null, tint = Color(0xFFC5221F))
            Spacer(Modifier.padding(start = 8.dp))
            Text(label, style = MaterialTheme.typography.titleSmall, color = Color(0xFFC5221F))
        }
    }
}

/* ============================ Card ============================ */

@Composable
fun CardDetailScreenFresh(
    cardId: Long,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    currentTab: FreshTab,
    onSelectTab: (FreshTab) -> Unit,
) {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).vaultDao() }
    val scope = rememberCoroutineScope()
    val cards by dao.observeCards().collectAsState(initial = null)
    val card = cards?.firstOrNull { it.id == cardId } ?: run {
        Column(Modifier.fillMaxSize().screenBg()) {
            BackTopBar(onBack = onBack)
        }
        return
    }
    var detailsRevealed by remember(cardId) { mutableStateOf(false) }
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, cardId) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE ||
                event == androidx.lifecycle.Lifecycle.Event.ON_STOP) detailsRevealed = false
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            detailsRevealed = false
        }
    }
    LaunchedEffect(cardId, detailsRevealed) {
        if (detailsRevealed) {
            kotlinx.coroutines.delay(30_000)
            detailsRevealed = false
        }
    }
    var showDelete by remember { mutableStateOf(false) }

    DetailColumn(
        currentTab = currentTab,
        onSelectTab = onSelectTab,
        topBar = {
            BackTopBar(
                onBack = onBack,
                actions = { DetailActions("CARD", card.id, onEdit) },
            )
        },
    ) {
        Spacer(Modifier.height(8.dp))
        CardArtLarge(
            label = card.label,
            networkLabel = networkLabel(card),
            typeLabel = cardType(card),
            maskedNumber = maskPan(card.number),
            holder = card.holderName,
            expires = "%02d/%02d".format(card.expiryMonth, card.expiryYear % 100),
            bank = cardBank(card).takeIf { it.isNotBlank() },
        )
        Spacer(Modifier.height(20.dp))
        SectionTitle("Details", action = {
            IconButton(onClick = { detailsRevealed = !detailsRevealed }) {
                Icon(
                    if (detailsRevealed) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = if (detailsRevealed) "Hide card details" else "Reveal card details",
                    tint = ink(),
                    modifier = Modifier.size(22.dp),
                )
            }
        })
        Spacer(Modifier.height(12.dp))
        ListCard {
            SecretRow(
                label = "Card number",
                secret = formatCardNumber(card.number),
                masked = maskPan(card.number),
                sharedRevealed = detailsRevealed,
            )
            RowDivider()
            SecretRow(label = "CVV", secret = card.cvv, masked = "•••", sharedRevealed = detailsRevealed, emptyLabel = "Not saved")
            if (card.pin.isNotEmpty()) {
                RowDivider()
                SecretRow(label = "Card PIN", secret = card.pin, masked = "••••", sharedRevealed = detailsRevealed)
            }
            RowDivider()
            CopyRow(
                label = "Expiry",
                value = "%02d / %d".format(card.expiryMonth, card.expiryYear),
            )
            if (card.notes.isNotBlank()) {
                RowDivider()
                ItemRow(
                    onClick = null,
                    title = {
                        Text("Note", style = MaterialTheme.typography.bodyMedium, color = ink2())
                        Spacer(Modifier.height(2.dp))
                        Text(card.notes, style = MaterialTheme.typography.titleMedium, color = ink())
                    },
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        AttachmentSectionFresh(ownerType = "CARD", ownerId = card.id)
        Spacer(Modifier.height(20.dp))
        DangerActionRow("Delete card") { showDelete = true }
        Spacer(Modifier.height(20.dp))
        MetadataFooter(
            "Added ${formatDocDate(card.createdAt)} · Updated ${formatDocDate(card.updatedAt)}",
        )
    }

    if (showDelete) {
        DeleteConfirmDialog(
            title = "Delete this card?",
            itemName = card.label,
            onConfirm = {
                showDelete = false
                scope.launch(Dispatchers.IO) {
                    dao.deleteCard(card.id)
                    withContext(Dispatchers.Main) { onBack() }
                }
            },
            onDismiss = { showDelete = false },
        )
    }
}

/* ============================ Login ============================ */

@Composable
fun PasswordDetailScreenFresh(
    passwordId: Long,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onOpenLogins: () -> Unit,
    currentTab: FreshTab,
    onSelectTab: (FreshTab) -> Unit,
) {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).vaultDao() }
    val scope = rememberCoroutineScope()
    val passwords by dao.observePasswords().collectAsState(initial = null)
    val entry = passwords?.firstOrNull { it.id == passwordId } ?: run {
        Column(Modifier.fillMaxSize().screenBg()) {
            BackTopBar(onBack = onBack)
        }
        return
    }
    var showDelete by remember { mutableStateOf(false) }
    val reusedCount = passwords.orEmpty().count { it.id != entry.id && it.password == entry.password && entry.password.isNotEmpty() }
    val domain = entry.url.removePrefix("https://").removePrefix("http://").removePrefix("www.").substringBefore('/')

    DetailColumn(
        currentTab = currentTab,
        onSelectTab = onSelectTab,
        topBar = {
            BackTopBar(
                onBack = onBack,
                actions = { DetailActions("LOGIN", entry.id, onEdit) },
            )
        },
    ) {
        Spacer(Modifier.height(24.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Key, contentDescription = null, tint = ink2())
            Spacer(Modifier.height(12.dp))
            Text(entry.title, style = MaterialTheme.typography.displaySmall, color = ink(), textAlign = TextAlign.Center)
            if (domain.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(domain, style = MaterialTheme.typography.bodyLarge, color = ink2())
            }
        }
        Spacer(Modifier.height(20.dp))
        InfoPill(
            icon = Icons.Filled.Fingerprint,
            text = "Password is masked. Tap the eye to reveal it.",
        )
        Spacer(Modifier.height(20.dp))
        SectionTitle("Credentials")
        Spacer(Modifier.height(12.dp))
        ListCard {
            CopyRow(label = "Username", value = entry.username, mono = true)
            RowDivider()
            SecretRow(
                label = "Password",
                secret = entry.password,
                masked = "•".repeat(entry.password.length.coerceAtMost(14)),
            )
            if (entry.url.isNotBlank()) {
                RowDivider()
                ItemRow(
                    onClick = null,
                    title = {
                        Text("Website", style = MaterialTheme.typography.bodyMedium, color = ink2())
                        Spacer(Modifier.height(2.dp))
                        Text(entry.url, style = MaterialTheme.typography.titleMedium, color = ink())
                    },
                    trailing = {
                        IconButton(onClick = {
                            runCatching {
                                context.startActivity(
                                    android.content.Intent(
                                        android.content.Intent.ACTION_VIEW,
                                        android.net.Uri.parse(
                                            if (entry.url.startsWith("http")) entry.url else "https://${entry.url}",
                                        ),
                                    ),
                                )
                            }
                        }) {
                            Icon(Icons.Filled.OpenInNew, contentDescription = "Open website", tint = ink())
                        }
                    },
                )
            }
            if (entry.notes.isNotBlank()) {
                RowDivider()
                ItemRow(
                    onClick = null,
                    title = {
                        Text("Note", style = MaterialTheme.typography.bodyMedium, color = ink2())
                        Spacer(Modifier.height(2.dp))
                        Text(entry.notes, style = MaterialTheme.typography.titleMedium, color = ink())
                    },
                )
            }
        }
        if (reusedCount > 0) {
            Spacer(Modifier.height(20.dp))
            SectionTitle("Password health")
            Spacer(Modifier.height(12.dp))
            ListCard {
                ItemRow(
                    onClick = onOpenLogins,
                    title = { RowTitle("Reused on $reusedCount other login" + (if (reusedCount == 1) "" else "s")) },
                    subtitle = { RowSubtitle("Consider a unique password") },
                    trailing = { RowChevron() },
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        DangerActionRow("Delete login") { showDelete = true }
        Spacer(Modifier.height(20.dp))
        MetadataFooter(
            "Added ${formatDocDate(entry.createdAt)}" +
                (if (entry.updatedAt != entry.createdAt) " · Updated ${formatDocDate(entry.updatedAt)}" else ""),
        )
    }

    if (showDelete) {
        DeleteConfirmDialog(
            title = "Delete this login?",
            itemName = entry.title,
            onConfirm = {
                showDelete = false
                scope.launch(Dispatchers.IO) {
                    dao.deletePassword(entry.id)
                    withContext(Dispatchers.Main) { onBack() }
                }
            },
            onDismiss = { showDelete = false },
        )
    }
}

/* ============================ ID ============================ */

@Composable
fun IdDetailScreenFresh(
    idEntryId: Long,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    currentTab: FreshTab,
    onSelectTab: (FreshTab) -> Unit,
) {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).vaultDao() }
    val scope = rememberCoroutineScope()
    val ids by dao.observeIds().collectAsState(initial = null)
    val entry = ids?.firstOrNull { it.id == idEntryId } ?: run {
        Column(Modifier.fillMaxSize().screenBg()) {
            BackTopBar(onBack = onBack)
        }
        return
    }
    var showDelete by remember { mutableStateOf(false) }

    DetailColumn(
        currentTab = currentTab,
        onSelectTab = onSelectTab,
        topBar = {
            BackTopBar(
                onBack = onBack,
                actions = { DetailActions("ID", entry.id, onEdit) },
            )
        },
    ) {
        Spacer(Modifier.height(24.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Badge, contentDescription = null, tint = ink2())
            Spacer(Modifier.height(12.dp))
            Text(entry.label, style = MaterialTheme.typography.displaySmall, color = ink(), textAlign = TextAlign.Center)
            Spacer(Modifier.height(4.dp))
            Text(entry.idType, style = MaterialTheme.typography.bodyLarge, color = ink2())
        }
        Spacer(Modifier.height(20.dp))
        InfoPill(
            icon = Icons.Filled.Fingerprint,
            text = "The ID number stays hidden until you tap the eye.",
        )
        Spacer(Modifier.height(20.dp))
        SectionTitle("Details")
        Spacer(Modifier.height(12.dp))
        ListCard {
            SecretRow(
                label = "ID number",
                secret = entry.idNumber,
                masked = "•".repeat(entry.idNumber.length.coerceAtMost(12)),
            )
            if (entry.nameOnId.isNotBlank()) {
                RowDivider()
                CopyRow(label = "Name on ID", value = entry.nameOnId)
            }
            if (entry.validTill.isNotBlank()) {
                RowDivider()
                CopyRow(label = "Valid till", value = entry.validTill)
            }
            if (entry.address.isNotBlank()) {
                RowDivider()
                ItemRow(
                    onClick = null,
                    title = {
                        Text("Address", style = MaterialTheme.typography.bodyMedium, color = ink2())
                        Spacer(Modifier.height(2.dp))
                        Text(entry.address, style = MaterialTheme.typography.titleMedium, color = ink())
                    },
                )
            }
            if (entry.notes.isNotBlank()) {
                RowDivider()
                ItemRow(
                    onClick = null,
                    title = {
                        Text("Note", style = MaterialTheme.typography.bodyMedium, color = ink2())
                        Spacer(Modifier.height(2.dp))
                        Text(entry.notes, style = MaterialTheme.typography.titleMedium, color = ink())
                    },
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        AttachmentSectionFresh(ownerType = "ID", ownerId = entry.id)
        Spacer(Modifier.height(20.dp))
        DangerActionRow("Delete ID") { showDelete = true }
        Spacer(Modifier.height(20.dp))
        MetadataFooter(
            "Added ${formatDocDate(entry.createdAt)}" +
                (if (entry.updatedAt != entry.createdAt) " · Updated ${formatDocDate(entry.updatedAt)}" else ""),
        )
    }

    if (showDelete) {
        DeleteConfirmDialog(
            title = "Delete this ID?",
            itemName = entry.label,
            onConfirm = {
                showDelete = false
                scope.launch(Dispatchers.IO) {
                    dao.deleteId(entry.id)
                    withContext(Dispatchers.Main) { onBack() }
                }
            },
            onDismiss = { showDelete = false },
        )
    }
}

/* ============================ Note ============================ */

@Composable
fun NoteDetailScreenFresh(
    noteId: Long,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    currentTab: FreshTab,
    onSelectTab: (FreshTab) -> Unit,
) {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).vaultDao() }
    val scope = rememberCoroutineScope()
    val notes by dao.observeNotes().collectAsState(initial = null)
    val entry = notes?.firstOrNull { it.id == noteId } ?: run {
        Column(Modifier.fillMaxSize().screenBg()) {
            BackTopBar(onBack = onBack)
        }
        return
    }
    var showDelete by remember { mutableStateOf(false) }

    DetailColumn(
        currentTab = currentTab,
        onSelectTab = onSelectTab,
        topBar = {
            BackTopBar(
                onBack = onBack,
                actions = { DetailActions("NOTE", entry.id, onEdit) },
            )
        },
    ) {
        Spacer(Modifier.height(8.dp))
        ScreenHeader(title = entry.title)
        Spacer(Modifier.height(16.dp))
        val blocks = app.finman.data.NoteBlocks.decode(entry.body)
        ListCard {
            blocks.forEachIndexed { index, text ->
                if (index > 0) RowDivider()
                ItemRow(
                    onClick = null,
                    title = {
                        Text(text, style = MaterialTheme.typography.bodyLarge, color = ink())
                    },
                    trailing = {
                        IconButton(onClick = { Clipboard.copy(context, "Note", text) }) {
                            Icon(
                                Icons.Filled.ContentCopy,
                                contentDescription = if (blocks.size > 1) "Copy note part ${index + 1}" else "Copy note",
                                tint = ink(),
                            )
                        }
                    },
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        DangerActionRow("Delete note") { showDelete = true }
        Spacer(Modifier.height(20.dp))
        MetadataFooter(
            "Added ${formatDocDate(entry.createdAt)}" +
                (if (entry.updatedAt != entry.createdAt) " · Updated ${formatDocDate(entry.updatedAt)}" else ""),
        )
    }

    if (showDelete) {
        DeleteConfirmDialog(
            title = "Delete this note?",
            itemName = entry.title,
            onConfirm = {
                showDelete = false
                scope.launch(Dispatchers.IO) {
                    dao.deleteNote(entry.id)
                    withContext(Dispatchers.Main) { onBack() }
                }
            },
            onDismiss = { showDelete = false },
        )
    }
}

/* ============================ Document ============================ */

@Composable
fun DocumentDetailScreenFresh(
    docId: Long,
    onBack: () -> Unit,
    currentTab: FreshTab,
    onSelectTab: (FreshTab) -> Unit,
) {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).documentDao() }
    val scope = rememberCoroutineScope()
    val docs by dao.observeAll().collectAsState(initial = null)
    val doc = docs?.firstOrNull { it.id == docId } ?: run {
        Column(Modifier.fillMaxSize().screenBg()) {
            BackTopBar(onBack = onBack)
        }
        return
    }
    var showDelete by remember { mutableStateOf(false) }
    var showEditMeta by remember { mutableStateOf(false) }
    var pendingSave by remember { mutableStateOf(false) }
    val savePicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        pendingSave = false
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            val result = saveDocumentToUri(context, doc, uri)
            withContext(Dispatchers.Main) {
                Toast.makeText(context, result, Toast.LENGTH_LONG).show()
            }
        }
    }
    if (pendingSave) {
        savePicker.launch(doc.name)
        pendingSave = false
    }

    DetailColumn(
        currentTab = currentTab,
        onSelectTab = onSelectTab,
        topBar = { BackTopBar(onBack = onBack) },
    ) {
        Spacer(Modifier.height(8.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = CardShape,
            color = fill(),
            tonalElevation = 0.dp,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 32.dp, horizontal = 16.dp),
            ) {
                IconTile(Icons.Filled.Description, size = 64.dp, background = cardBg(), tint = ink())
                Spacer(Modifier.height(16.dp))
                Text(doc.name, style = MaterialTheme.typography.headlineMedium, color = ink(), textAlign = TextAlign.Center)
                Spacer(Modifier.height(6.dp))
                Text(
                    "${doc.mimeType.substringAfter('/').uppercase().ifEmpty { "FILE" }} · ${formatDocSize(doc.sizeBytes)} · added ${formatDocDate(doc.createdAt)}",
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = app.finman.ui.theme.FinMonoFamily),
                    color = ink2(),
                    textAlign = TextAlign.Center,
                )
            }
        }
        DocumentRepairSection(doc)
        Spacer(Modifier.height(20.dp))
        SectionTitle("Actions")
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DocActionTile("Open", Icons.Filled.OpenInNew, Modifier.weight(1f)) {
                openDocument(context, doc)?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
            }
            DocActionTile("Share", Icons.Filled.Share, Modifier.weight(1f)) {
                shareDocument(context, doc)?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DocActionTile("Save a copy", Icons.Filled.Download, Modifier.weight(1f)) {
                pendingSave = true
            }
            DocActionTile("Edit details", Icons.Filled.Edit, Modifier.weight(1f)) {
                showEditMeta = true
            }
        }
        Spacer(Modifier.height(12.dp))
        DangerActionRow("Delete from vault") { showDelete = true }
        Spacer(Modifier.height(20.dp))
        InfoPill(
            icon = Icons.Outlined.VerifiedUser,
            text = "Files stay encrypted in the vault until you open or share them.",
        )
    }

    if (showDelete) {
        DeleteConfirmDialog(
            title = "Delete this document?",
            itemName = doc.name,
            onConfirm = {
                showDelete = false
                scope.launch(Dispatchers.IO) {
                    dao.delete(doc)
                    FileVault.deleteBlob(context, doc.storedName)
                    withContext(Dispatchers.Main) { onBack() }
                }
            },
            onDismiss = { showDelete = false },
        )
    }

    if (showEditMeta) {
        // Same metadata form as the add-document sheet: name, category
        // (custom type when Other), person with previously used names.
        var draftName by remember(doc.id) { mutableStateOf(doc.name) }
        val isStandard = doc.category in DocumentCategories.CHOICES
        var draftCategory by remember(doc.id) {
            mutableStateOf(if (isStandard) doc.category else DocumentCategories.OTHER)
        }
        var draftCustom by remember(doc.id) {
            mutableStateOf(if (isStandard) "" else doc.category)
        }
        var draftPerson by remember(doc.id) { mutableStateOf(doc.personName) }
        val allDocs by dao.observeAll().collectAsState(initial = emptyList())
        val knownPersons = allDocs
            .map { it.personName.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
        AlertDialog(
            onDismissRequest = { showEditMeta = false },
            title = { Text("Edit document details") },
            text = {
                DocumentMetaFields(
                    name = draftName, onNameChange = { draftName = it },
                    category = draftCategory, onCategoryChange = { draftCategory = it },
                    customType = draftCustom, onCustomTypeChange = { draftCustom = it },
                    person = draftPerson, onPersonChange = { draftPerson = it },
                    knownPersons = knownPersons,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val newName = draftName.trim()
                    if (newName.isNotEmpty()) {
                        val updated = doc.copy(
                            name = newName,
                            category = docFinalCategory(draftCategory, draftCustom),
                            personName = draftPerson.trim(),
                        )
                        scope.launch(Dispatchers.IO) { dao.update(updated) }
                    }
                    showEditMeta = false
                }) { Text("Save", color = emerald()) }
            },
            dismissButton = {
                TextButton(onClick = { showEditMeta = false }) { Text("Cancel", color = ink2()) }
            },
        )
    }
}

@Composable
private fun DocActionTile(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = CardShape,
        color = cardBg(),
        tonalElevation = 0.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, hairline()),
        onClick = onClick,
    ) {
        Column(Modifier.padding(16.dp)) {
            Icon(icon, contentDescription = null, tint = ink())
            Spacer(Modifier.height(8.dp))
            Text(label, style = MaterialTheme.typography.titleMedium, color = ink())
        }
    }
}

/* ============================ Attachments ============================ */

/**
 * Fresh attachments section for card / login / ID detail screens: rows open
 * the file; "Attach a file" runs the picker and links the upload to the
 * owner. Delete confirms first.
 */
@Composable
fun AttachmentSectionFresh(ownerType: String, ownerId: Long) {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).documentDao() }
    val docs by dao.observeForOwner(ownerType, ownerId).collectAsState(initial = emptyList())
    var pendingDelete by remember { mutableStateOf<DocumentEntry?>(null) }
    val scope = rememberCoroutineScope()

    DocumentPickerHostFresh(ownerType = ownerType, ownerId = ownerId)

    SectionTitle("Attachments")
    Spacer(Modifier.height(12.dp))
    ListCard {
        docs.forEachIndexed { index, d ->
            if (index > 0) RowDivider()
            ItemRow(
                onClick = {
                    openDocument(context, d)?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
                },
                leading = { IconTile(Icons.Filled.Description) },
                title = { RowTitle(d.name) },
                subtitle = {
                    val parts = buildList {
                        add(d.category)
                        if (d.personName.isNotBlank()) add(d.personName)
                        add(formatDocSize(d.sizeBytes))
                    }
                    RowSubtitle(parts.joinToString(" · "))
                },
                trailing = {
                    IconButton(onClick = { pendingDelete = d }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete ${d.name}", tint = ink2())
                    }
                },
            )
        }
        if (docs.isNotEmpty()) RowDivider()
        ItemRow(
            onClick = { app.finman.ui.docs.PickTriggerRegistry.pick() },
            title = {
                Text(
                    "Attach a file",
                    style = MaterialTheme.typography.titleSmall,
                    color = emerald(),
                )
            },
        )
    }

    pendingDelete?.let { d ->
        DeleteConfirmDialog(
            title = "Delete this document?",
            itemName = d.name,
            onConfirm = {
                pendingDelete = null
                scope.launch(Dispatchers.IO) {
                    dao.delete(d)
                    FileVault.deleteBlob(context, d.storedName)
                }
            },
            onDismiss = { pendingDelete = null },
        )
    }
}

/* ============================ Bank account ============================ */

@Composable
fun BankDetailScreenFresh(
    bankId: Long,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    currentTab: FreshTab,
    onSelectTab: (FreshTab) -> Unit,
) {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).vaultDao() }
    val scope = rememberCoroutineScope()
    val banks by dao.observeBankAccounts().collectAsState(initial = null)
    val entry = banks?.firstOrNull { it.id == bankId } ?: run {
        Column(Modifier.fillMaxSize().screenBg()) {
            BackTopBar(onBack = onBack)
        }
        return
    }
    var showDelete by remember { mutableStateOf(false) }

    DetailColumn(
        currentTab = currentTab,
        onSelectTab = onSelectTab,
        topBar = {
            BackTopBar(
                onBack = onBack,
                actions = { DetailActions("BANK", entry.id, onEdit) },
            )
        },
    ) {
        Spacer(Modifier.height(24.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.AccountBalance, contentDescription = null, tint = ink2())
            Spacer(Modifier.height(12.dp))
            Text(entry.label, style = MaterialTheme.typography.displaySmall, color = ink(), textAlign = TextAlign.Center)
            Spacer(Modifier.height(4.dp))
            Text(entry.bankName, style = MaterialTheme.typography.bodyLarge, color = ink2())
        }
        Spacer(Modifier.height(20.dp))
        InfoPill(
            icon = Icons.Filled.Fingerprint,
            text = "The account number and net-banking password stay hidden until you tap the eye.",
        )
        Spacer(Modifier.height(20.dp))
        SectionTitle("Account")
        Spacer(Modifier.height(12.dp))
        ListCard {
            SecretRow(
                label = "Account number",
                secret = entry.accountNumber,
                masked = "•".repeat(entry.accountNumber.length.coerceAtMost(12)),
            )
            if (entry.ifsc.isNotBlank()) {
                RowDivider()
                CopyRow(label = "IFSC", value = entry.ifsc, mono = true)
            }
            if (entry.branch.isNotBlank()) {
                RowDivider()
                CopyRow(label = "Branch", value = entry.branch)
            }
            if (entry.accountType.isNotBlank()) {
                RowDivider()
                CopyRow(label = "Account type", value = entry.accountType)
            }
            if (entry.holderName.isNotBlank()) {
                RowDivider()
                CopyRow(label = "Account holder", value = entry.holderName)
            }
        }
        if (entry.ibUserId.isNotBlank() || entry.ibPassword.isNotBlank()) {
            Spacer(Modifier.height(20.dp))
            SectionTitle("Net-banking")
            Spacer(Modifier.height(12.dp))
            ListCard {
                if (entry.ibUserId.isNotBlank()) {
                    CopyRow(label = "User ID", value = entry.ibUserId, mono = true)
                }
                if (entry.ibPassword.isNotBlank()) {
                    if (entry.ibUserId.isNotBlank()) RowDivider()
                    SecretRow(
                        label = "Password",
                        secret = entry.ibPassword,
                        masked = "•".repeat(entry.ibPassword.length.coerceAtMost(14)),
                    )
                }
                RowDivider()
                CopyRow(
                    label = "Password last updated",
                    value = formatDocDate(entry.passwordUpdatedAt),
                    copyLabel = "Password date",
                )
            }
        }
        if (entry.notes.isNotBlank()) {
            Spacer(Modifier.height(20.dp))
            SectionTitle("Note")
            Spacer(Modifier.height(12.dp))
            ListCard {
                ItemRow(
                    onClick = null,
                    title = {
                        Text(entry.notes, style = MaterialTheme.typography.titleMedium, color = ink())
                    },
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        DangerActionRow("Delete bank account") { showDelete = true }
        Spacer(Modifier.height(20.dp))
        MetadataFooter(
            "Added ${formatDocDate(entry.createdAt)}" +
                (if (entry.updatedAt != entry.createdAt) " · Updated ${formatDocDate(entry.updatedAt)}" else ""),
        )
    }

    if (showDelete) {
        DeleteConfirmDialog(
            title = "Delete this bank account?",
            itemName = entry.label,
            onConfirm = {
                showDelete = false
                scope.launch(Dispatchers.IO) {
                    dao.deleteBankAccount(entry.id)
                    withContext(Dispatchers.Main) { onBack() }
                }
            },
            onDismiss = { showDelete = false },
        )
    }
}
