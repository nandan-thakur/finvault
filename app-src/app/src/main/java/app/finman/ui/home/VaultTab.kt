package app.finman.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Key
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.finman.data.FinManDatabase
import app.finman.ui.components.EmptyListHint
import app.finman.util.maskPan

/** Vault tab: Cards / Logins / IDs behind a segmented control. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultTab(
    section: Int,
    onSectionChange: (Int) -> Unit,
    onOpenCard: (Long) -> Unit,
    onOpenPassword: (Long) -> Unit,
    onOpenId: (Long) -> Unit,
) {
    val context = LocalContext.current
    val dao = remember { FinManDatabase.get(context).vaultDao() }
    val sections = listOf("Cards", "Logins", "IDs")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
        ) {
            sections.forEachIndexed { i, label ->
                SegmentedButton(
                    selected = section == i,
                    onClick = { onSectionChange(i) },
                    shape = SegmentedButtonDefaults.itemShape(i, sections.size),
                ) {
                    Text(label)
                }
            }
        }
        when (section) {
            0 -> {
                val cards by dao.observeCards().collectAsState(initial = emptyList())
                if (cards.isEmpty()) {
                    EmptyListHint("No cards yet.\nTap + to add your first card.", Icons.Filled.CreditCard)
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
            1 -> {
                val passwords by dao.observePasswords().collectAsState(initial = emptyList())
                if (passwords.isEmpty()) {
                    EmptyListHint("No passwords yet.\nTap + to add your first login.", Icons.Filled.Key)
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
            else -> {
                val ids by dao.observeIds().collectAsState(initial = emptyList())
                if (ids.isEmpty()) {
                    EmptyListHint("No IDs yet.\nTap + to add your first ID.", Icons.Filled.Badge)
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
        }
    }
}
