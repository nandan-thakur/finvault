package app.finman.backup

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun RestoreMaintenanceScreen(phase: VaultRestoreGate.State, onAcknowledge: () -> Unit) {
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, androidx.compose.ui.Alignment.CenterVertically)) {
            when (phase) {
                VaultRestoreGate.State.Working -> {
                    Text("Restoring your vault", style = MaterialTheme.typography.headlineMedium)
                    Text("Finishing active queries before replacing files. Please keep FinVault open.")
                    CircularProgressIndicator()
                }
                VaultRestoreGate.State.Complete -> {
                    Text("Vault restored", style = MaterialTheme.typography.headlineMedium)
                    LaunchedEffect(Unit) { onAcknowledge() }
                }
                is VaultRestoreGate.State.Failed -> {
                    Text("Restore stopped", style = MaterialTheme.typography.headlineMedium)
                    Text(phase.message)
                    TextButton(onClick = onAcknowledge) { Text("Return to locked vault") }
                }
                else -> Unit
            }
        }
    }
}
