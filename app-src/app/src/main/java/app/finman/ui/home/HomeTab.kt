package app.finman.ui.home

import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.finman.autofill.isAutofillEnabled
import app.finman.backup.BackupStatus
import app.finman.data.FinManDatabase
import app.finman.ui.docs.DocumentPickerHost
import app.finman.ui.docs.PickTriggerRegistry
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private data class QuickAction(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
)

private data class RecentItem(
    val id: Long,
    val kind: String, // CARD, PASSWORD, ID, DOC
    val title: String,
    val subtitle: String,
    val createdAt: Long,
)

/** Home tab: vault overview, quick actions, security checklist, recent items. */
@Composable
fun HomeTab(
    onScanCard: () -> Unit,
    onAddCard: () -> Unit,
    onAddPassword: () -> Unit,
    onAddId: () -> Unit,
    onImportStatement: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenCard: (Long) -> Unit,
    onOpenPassword: (Long) -> Unit,
    onOpenId: (Long) -> Unit,
) {
    val context = LocalContext.current
    val db = remember { FinManDatabase.get(context) }
    val cards by db.vaultDao().observeCards().collectAsState(initial = emptyList())
    val passwords by db.vaultDao().observePasswords().collectAsState(initial = emptyList())
    val ids by db.vaultDao().observeIds().collectAsState(initial = emptyList())
    val docs by db.documentDao().observeAll().collectAsState(initial = emptyList())

    val recent = remember(cards, passwords, ids, docs) {
        val all = mutableListOf<RecentItem>()
        cards.forEach { all += RecentItem(it.id, "CARD", it.label, "Card", it.createdAt) }
        passwords.forEach { all += RecentItem(it.id, "PASSWORD", it.title, "Login", it.createdAt) }
        ids.forEach { all += RecentItem(it.id, "ID", it.label, it.idType, it.createdAt) }
        docs.forEach { all += RecentItem(it.id, "DOC", it.name, it.category, it.createdAt) }
        all.sortedByDescending { it.createdAt }.take(6)
    }

    val actions = listOf(
        QuickAction("Scan card", Icons.Filled.PhotoCamera, onScanCard),
        QuickAction("Add card", Icons.Filled.CreditCard, onAddCard),
        QuickAction("Add login", Icons.Filled.Key, onAddPassword),
        QuickAction("Add ID", Icons.Filled.Badge, onAddId),
        QuickAction("Add document", Icons.Filled.Description, { PickTriggerRegistry.pick() }),
        QuickAction("Import statement", Icons.Filled.UploadFile, onImportStatement),
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        // Invisible host so the "Add document" quick action can open the picker.
        DocumentPickerHost()
        Spacer(Modifier.height(8.dp))
        // Vault health
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text("Vault", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    StatChip("${cards.size}", "Cards")
                    StatChip("${passwords.size}", "Logins")
                    StatChip("${ids.size}", "IDs")
                    StatChip("${docs.size}", "Docs")
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Text("Quick actions", fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.height(220.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(actions) { a ->
                Card(
                    modifier = Modifier
                        .height(104.dp)
                        .clickable(onClick = a.onClick),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(a.icon, contentDescription = null, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.height(8.dp))
                        Text(
                            a.label,
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Text("Security", fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        SecurityChecklist(onOpenSettings = onOpenSettings)

        if (recent.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Text("Recently added", fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            recent.forEach { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            when (item.kind) {
                                "CARD" -> onOpenCard(item.id)
                                "PASSWORD" -> onOpenPassword(item.id)
                                "ID" -> onOpenId(item.id)
                                else -> Unit
                            }
                        }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        when (item.kind) {
                            "CARD" -> Icons.Filled.CreditCard
                            "PASSWORD" -> Icons.Filled.Key
                            "ID" -> Icons.Filled.Badge
                            else -> Icons.Filled.Description
                        },
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.title, fontWeight = FontWeight.Medium)
                        Text(
                            item.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun StatChip(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun SecurityChecklist(onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    val autofillOn = remember { isAutofillEnabled(context) }
    val lastBackup = remember { BackupStatus.getLastBackupAt(context) }

    val rows = listOf(
        Triple("Autofill service", autofillOn, "Fill logins & cards in apps"),
        Triple(
            "Backup",
            lastBackup > 0,
            if (lastBackup > 0) "Last: ${formatDate(lastBackup)}" else "Not backed up yet",
        ),
    )
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenSettings)) {
        Column(Modifier.padding(16.dp)) {
            rows.forEach { (title, ok, sub) ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        if (ok) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                        contentDescription = null,
                        tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(title, fontWeight = FontWeight.Medium)
                        Text(
                            sub,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "Open settings",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

private fun formatDate(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
        .format(DateTimeFormatter.ofPattern("d MMM yyyy"))
