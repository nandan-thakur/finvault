package app.finman.ui.fresh

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The add menu belongs only to Home and Vault. Each choice uses the existing add flow. */
@Composable
fun VaultAddMenu(onAdd: (VaultKind) -> Unit, modifier: Modifier = Modifier, contextualKind: VaultKind? = null) {
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(contextualKind) { expanded = false }
    BackHandler(expanded) { expanded = false }
    Box(modifier.fillMaxSize()) {
    if (expanded) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)).clickable { expanded = false })
    Column(
        modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (expanded) {
            listOf(VaultKind.CARD, VaultKind.LOGIN, VaultKind.ID, VaultKind.NOTE, VaultKind.BANK, VaultKind.DOC).forEach { kind ->
                FilledTonalButton(onClick = { expanded = false; onAdd(kind) }) {
                    Icon(kindIcon(kind), contentDescription = null)
                    Spacer(Modifier.width(12.dp))
                    Text("Add " + if (kind == VaultKind.DOC) "document" else kind.label.lowercase())
                }
            }
        }
        FloatingActionButton(
            onClick = { contextualKind?.let(onAdd) ?: run { expanded = !expanded } },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ) {
            Icon(
                if (expanded) Icons.Filled.Close else Icons.Filled.Add,
                contentDescription = if (expanded) "Close add menu" else "Add item",
            )
        }
    }
}
}
