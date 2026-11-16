package app.finman.ui.finance

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.finman.finance.BUILDER_SPECS
import app.finman.finance.PwField
import app.finman.ui.components.FieldSpacer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * "Build password from bank details" section: pick a bank, fill in the
 * components (name, DOB, card digits…), and try every derived combination
 * via [testPassword]. Calls [onUnlocked] with the first working password.
 * Nothing is stored — the caller decides what to do with it.
 */
@Composable
fun PasswordBuilderSection(
    initialBankId: String?,
    testPassword: suspend (String) -> Boolean,
    onUnlocked: (String) -> Unit,
) {
    var showBuilder by remember { mutableStateOf(false) }
    var spec by remember(initialBankId) {
        mutableStateOf(BUILDER_SPECS.find { it.id == initialBankId } ?: BUILDER_SPECS.first())
    }
    var fieldValues by remember { mutableStateOf<Map<PwField, String>>(emptyMap()) }
    var builderError by remember { mutableStateOf<String?>(null) }
    var trying by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    TextButton(onClick = { showBuilder = !showBuilder }) {
        Text(if (showBuilder) "Hide password builder" else "Build password from bank details")
    }
    if (showBuilder) {
        var expanded by remember { mutableStateOf(false) }
        Box(Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = spec.displayName,
                onValueChange = {},
                readOnly = true,
                label = { Text("Bank") },
                trailingIcon = {
                    IconButton(onClick = { expanded = true }) {
                        Icon(Icons.Filled.ArrowDropDown, contentDescription = "Choose bank")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                BUILDER_SPECS.forEach { b ->
                    DropdownMenuItem(
                        text = { Text(b.displayName) },
                        onClick = {
                            spec = b
                            fieldValues = emptyMap()
                            builderError = null
                            expanded = false
                        },
                    )
                }
            }
        }
        FieldSpacer()
        Text(
            spec.hint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        spec.fields.forEach { f ->
            FieldSpacer()
            OutlinedTextField(
                value = fieldValues[f].orEmpty(),
                onValueChange = { v -> fieldValues = fieldValues + (f to v) },
                label = { Text(f.label) },
                placeholder = { Text(f.hint) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        builderError?.let {
            FieldSpacer()
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        FieldSpacer()
        OutlinedButton(
            onClick = {
                trying = true
                builderError = null
                val chosen = spec
                val vals = fieldValues
                scope.launch(Dispatchers.IO) {
                    val candidates = chosen.derive(vals).filter { it.isNotBlank() }
                    var ok: String? = null
                    for (cand in candidates) {
                        if (runCatching { testPassword(cand) }.getOrDefault(false)) {
                            ok = cand
                            break
                        }
                    }
                    withContext(Dispatchers.Main) {
                        trying = false
                        val good = ok
                        if (good != null) {
                            onUnlocked(good)
                        } else {
                            builderError =
                                "Tried ${candidates.size} combination(s) — none worked. Check the details and try again."
                        }
                    }
                }
            },
            enabled = !trying,
        ) { Text(if (trying) "Trying…" else "Try unlocking") }
    }
}
