package app.finman.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.finman.data.FinManDatabase
import app.finman.ui.backup.BackupSection
import app.finman.ui.components.EmptyListHint
import app.finman.ui.components.FieldSpacer
import app.finman.util.ScreenshotPolicy
import app.finman.ui.docs.DocumentsTab
import app.finman.ui.finance.MoneyTab
import app.finman.util.maskPan

private enum class VaultTab(val title: String) {
    CARDS("Cards"), PASSWORDS("Passwords"), IDS("IDs"), DOCS("Docs"), MONEY("Money")
}

/** Main vault screen: tabs for cards / passwords / IDs, tap an item to open it. */
@Composable
fun HomeScreen(
    onOpenCard: (Long) -> Unit,
    onAddCard: () -> Unit,
    onOpenPassword: (Long) -> Unit,
    onAddPassword: () -> Unit,
    onOpenId: (Long) -> Unit,
    onAddId: () -> Unit,
    onLock: () -> Unit,
) {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).vaultDao() }
    var tab by remember { mutableIntStateOf(0) }
    var showSettings by remember { mutableStateOf(false) }
    val tabs = VaultTab.entries

    Scaffold(
        floatingActionButton = {
            if (tabs[tab] != VaultTab.DOCS && tabs[tab] != VaultTab.MONEY) {
                FloatingActionButton(
                    onClick = {
                        when (tabs[tab]) {
                            VaultTab.CARDS -> onAddCard()
                            VaultTab.PASSWORDS -> onAddPassword()
                            VaultTab.IDS -> onAddId()
                            VaultTab.DOCS -> Unit
                            VaultTab.MONEY -> Unit
                        }
                    },
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Add")
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            VaultTopBar(
                title = "FinMan",
                onLock = onLock,
                onSettings = { showSettings = true },
            )
            TabRow(selectedTabIndex = tab) {
                tabs.forEachIndexed { i, t ->
                    Tab(
                        selected = tab == i,
                        onClick = { tab = i },
                        text = { Text(t.title) },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            when (tabs[tab]) {
                VaultTab.CARDS -> {
                    val cards by dao.observeCards().collectAsState(initial = emptyList())
                    if (cards.isEmpty()) {
                        EmptyListHint("No cards yet.\nTap + to add your first card.")
                    } else {
                        LazyColumn {
                            items(cards, key = { it.id }) { card ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                        .clickable { onOpenCard(card.id) },
                                ) {
                                    Column(Modifier.padding(16.dp)) {
                                        Text(card.label, fontWeight = FontWeight.Bold)
                                        Text(
                                            maskPan(card.number),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                VaultTab.PASSWORDS -> {
                    val passwords by dao.observePasswords().collectAsState(initial = emptyList())
                    if (passwords.isEmpty()) {
                        EmptyListHint("No passwords yet.\nTap + to add your first login.")
                    } else {
                        LazyColumn {
                            items(passwords, key = { it.id }) { pw ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                        .clickable { onOpenPassword(pw.id) },
                                ) {
                                    Column(Modifier.padding(16.dp)) {
                                        Text(pw.title, fontWeight = FontWeight.Bold)
                                        Text(
                                            pw.username,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                VaultTab.IDS -> {
                    val ids by dao.observeIds().collectAsState(initial = emptyList())
                    if (ids.isEmpty()) {
                        EmptyListHint("No IDs yet.\nTap + to add your first ID.")
                    } else {
                        LazyColumn {
                            items(ids, key = { it.id }) { id ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                        .clickable { onOpenId(id.id) },
                                ) {
                                    Column(Modifier.padding(16.dp)) {
                                        Text(id.label, fontWeight = FontWeight.Bold)
                                        Text(
                                            id.idType,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                VaultTab.DOCS -> {
                    DocumentsTab()
                }
                VaultTab.MONEY -> {
                    MoneyTab()
                }
            }
        }
    }

    if (showSettings) {
        SettingsDialog(onDismiss = { showSettings = false })
    }
}

/** Small top bar with title + settings + lock buttons. */
@Composable
private fun VaultTopBar(title: String, onLock: () -> Unit, onSettings: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onSettings) {
            Icon(Icons.Filled.Settings, contentDescription = "Settings")
        }
        IconButton(onClick = onLock) {
            Icon(Icons.Filled.Lock, contentDescription = "Lock vault")
        }
    }
}

/** Settings dialog: screenshot toggle, autofill enable, backup. */
@Composable
private fun SettingsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val activity = context as? android.app.Activity
    var screenshotsAllowed by remember {
        mutableStateOf(ScreenshotPolicy.isAllowed(context))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Settings") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Allow screenshots", fontWeight = FontWeight.Medium)
                        Text(
                            "For sharing UI feedback. Turn back off afterwards.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = screenshotsAllowed,
                        onCheckedChange = { checked ->
                            screenshotsAllowed = checked
                            ScreenshotPolicy.setAllowed(context, checked)
                            activity?.let { ScreenshotPolicy.applyTo(it) }
                        },
                    )
                }
                FieldSpacer()
                OutlinedButton(
                    onClick = {
                        val intent = android.content.Intent(
                            android.provider.Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE,
                        ).setData(android.net.Uri.parse("package:${context.packageName}"))
                        context.startActivity(intent)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Enable FinMan autofill")
                }
                Text(
                    "Opens system settings to pick FinMan as your autofill service.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FieldSpacer()
                BackupSection()
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        },
    )
}
