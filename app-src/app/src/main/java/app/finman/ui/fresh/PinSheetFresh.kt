package app.finman.ui.fresh

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.finman.security.PinManager
import app.finman.ui.PinDots
import app.finman.ui.PinPad

internal enum class PinFlow { SETUP, CHANGE, REMOVE }

/**
 * Set / change / remove the FinVault unlock PIN. This is the app's own PIN
 * (used on the lock screen), distinct from the Android device credential
 * used for device-level authentication. Reveal/copy inside an unlocked vault does not request it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PinSheet(
    flow: PinFlow,
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var step by remember { mutableStateOf(0) }
    var entered by remember { mutableStateOf("") }
    var firstPin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf(false) }

    val title = when {
        done -> when (flow) {
            PinFlow.REMOVE -> "PIN removed"
            else -> "PIN set"
        }
        flow == PinFlow.SETUP -> if (step == 0) "Set up PIN" else "Confirm PIN"
        flow == PinFlow.CHANGE -> when (step) {
            0 -> "Enter current PIN"
            1 -> "Enter new PIN"
            else -> "Confirm new PIN"
        }
        else -> "Enter PIN to remove"
    }
    val subtitle = when {
        done -> when (flow) {
            PinFlow.REMOVE -> "The vault no longer has a PIN."
            else -> "Use it to unlock the vault when biometrics aren't available."
        }
        flow == PinFlow.SETUP && step == 0 -> "Choose a 4-8 digit PIN."
        flow == PinFlow.SETUP -> "Enter the same PIN again."
        flow == PinFlow.CHANGE && step == 0 -> "Verify it's you first."
        flow == PinFlow.CHANGE && step == 1 -> "Choose a 4-8 digit PIN."
        flow == PinFlow.CHANGE -> "Enter the new PIN again."
        else -> "This removes the PIN from the vault."
    }
    // Verifying the current PIN shows the real PIN length in dots; entering
    // a new one shows the 8-digit maximum.
    val verifyingCurrent = flow == PinFlow.REMOVE ||
        (flow == PinFlow.CHANGE && step == 0)
    val dotsTotal = if (verifyingCurrent) PinManager.pinLength(context) else 8

    suspend fun processContinue() {
        when (flow) {
            PinFlow.SETUP -> {
                if (step == 0) {
                    firstPin = entered
                    entered = ""
                    error = null
                    step = 1
                } else if (entered == firstPin) {
                    withContext(Dispatchers.Default) { PinManager.setPin(context, entered) }
                    done = true
                    onChanged()
                } else {
                    error = "PINs didn't match — try again."
                    entered = ""
                    step = 0
                }
            }
            PinFlow.CHANGE -> {
                when (step) {
                    0 -> {
                        if (withContext(Dispatchers.Default) { PinManager.verifyPin(context, entered) }) {
                            entered = ""
                            error = null
                            step = 1
                        } else {
                            error = "Wrong PIN — try again."
                            entered = ""
                        }
                    }
                    1 -> {
                        firstPin = entered
                        entered = ""
                        error = null
                        step = 2
                    }
                    else -> {
                        if (entered == firstPin) {
                            withContext(Dispatchers.Default) { PinManager.setPin(context, entered) }
                            done = true
                            onChanged()
                        } else {
                            error = "PINs didn't match — try again."
                            entered = ""
                            step = 1
                        }
                    }
                }
            }
            PinFlow.REMOVE -> {
                if (withContext(Dispatchers.Default) { PinManager.verifyPin(context, entered) }) {
                    PinManager.clearPin(context)
                    done = true
                    onChanged()
                } else {
                    error = "Wrong PIN — try again."
                    entered = ""
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(4.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
            if (done) {
                Text(
                    "Done.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(16.dp))
                OutlinedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text("Done")
                }
            } else {
                PinDots(entered = entered.length, total = dotsTotal)
                Spacer(Modifier.height(8.dp))
                error?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(16.dp))
                PinPad(
                    onDigit = { digit ->
                        if (!working && entered.length < 8) {
                            entered += digit
                            error = null
                        }
                    },
                    onBackspace = { if (!working) entered = entered.dropLast(1) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(16.dp))
                OutlinedButton(
                    onClick = {
                        if (!working) {
                            working = true
                            scope.launch {
                                try { processContinue() }
                                catch (_: Exception) { error = "Could not save PIN changes. Please retry." }
                                finally { working = false }
                            }
                        }
                    },
                    enabled = !working && entered.length in 4..8,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        when {
                            flow == PinFlow.REMOVE -> "Remove PIN"
                            flow == PinFlow.SETUP && step == 1 -> "Confirm PIN"
                            flow == PinFlow.CHANGE && step == 2 -> "Confirm PIN"
                            else -> "Continue"
                        },
                    )
                }
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text("Cancel")
                }
            }
        }
    }
}
