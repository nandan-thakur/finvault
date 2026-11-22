package app.finman.autofill

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.service.autofill.Dataset
import android.view.WindowManager
import android.view.autofill.AutofillManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.finman.ui.theme.FinManTheme
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Secrets stay only in app memory until the user approves this exact dataset.
 * The PendingIntent carries an unguessable handle, never credentials. */
internal object AutofillApprovals {
    data class Request(val origin: AutofillOrigin, val item: String, val label: String,
        val contents: String, val dataset: Dataset, val expires: Long,
        val epoch: Long = app.finman.backup.VaultRestoreGate.epoch)
    private val requests = ConcurrentHashMap<String, Request>()
    fun put(request: Request): String {
        requests.entries.removeIf { it.value.expires <= SystemClock.elapsedRealtime() }
        if (requests.size >= 1024) requests.entries.minByOrNull { it.value.expires }?.key?.let(requests::remove)
        val token = UUID.randomUUID().toString()
        requests[token] = request
        return token
    }
    fun sender(context: Context, request: Request): android.content.IntentSender {
        val token = put(request)
        val intent = Intent(context, AutofillApprovalActivity::class.java)
            .setData(Uri.parse("finvault://autofill-approval/$token"))
        return PendingIntent.getActivity(context, 0, intent,
            PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE).intentSender
    }
    fun get(token: String): Request? = requests[token]?.takeIf {
        it.expires > SystemClock.elapsedRealtime() && it.epoch == app.finman.backup.VaultRestoreGate.epoch
    }
    fun consume(token: String, expected: Request): Boolean =
        get(token) === expected && requests.remove(token, expected)
    fun remove(token: String) { requests.remove(token) }
}

/** Not exported. Only FinVault's explicit, immutable PendingIntent opens this. */
class AutofillApprovalActivity : ComponentActivity() {
    private var token: String? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val key = intent.data?.lastPathSegment ?: return finish()
        token = key
        val request = AutofillApprovals.get(key) ?: return finish()
        if (!AutofillSession.isActive(this)) return finish()
        setContent {
            FinManTheme {
                var error by remember { mutableStateOf<String?>(null) }
                AutofillApprovalScreen(request.label, request.origin.packageName, request.origin.host,
                    request.contents, error, onCancel = { finish() }) { remember ->
                    val handled = app.finman.backup.BackupOperations.ifIdle {
                        val fresh = AutofillApprovals.get(key)
                        val identity = AutofillTrust.origin(this, request.origin.packageName, request.origin.host)
                        if (fresh !== request || identity != request.origin || !AutofillSession.isActive(this)) {
                            error = "This request expired or the app changed. Return to the form and try again."
                        } else {
                            try {
                                if (remember) AutofillTrust.approve(this, request.origin, request.item)
                                // Retire the payload before returning the result. Activity destruction
                                // can happen later, so it is cleanup, not the one-use boundary.
                                if (!AutofillApprovals.consume(key, request)) {
                                    error = "This request expired. Return to the form and try again."
                                } else {
                                    setResult(RESULT_OK, Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, request.dataset))
                                    finish()
                                }
                            } catch (_: Exception) { error = "Could not save approval. Use Fill once or try again." }
                        }
                    }
                    if (!handled) error = "Vault backup or restore is finishing. Try again shortly."
                }
            }
        }
    }
    override fun onDestroy() {
        if (!isChangingConfigurations) token?.let(AutofillApprovals::remove)
        super.onDestroy()
    }
}

@Composable
internal fun AutofillApprovalScreen(label: String, pkg: String, host: String?, contents: String,
    error: String?, onCancel: () -> Unit, onFill: (Boolean) -> Unit) {
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Check before filling", style = MaterialTheme.typography.headlineMedium)
            Text(label, style = MaterialTheme.typography.titleLarge)
            Text("Requesting app", style = MaterialTheme.typography.labelLarge)
            Text(pkg, style = MaterialTheme.typography.bodyLarge)
            if (host != null) {
                Text("Website reported by this app", style = MaterialTheme.typography.labelLarge)
                Text(host, style = MaterialTheme.typography.bodyLarge)
            }
            Text("This will send $contents to this app. Website ownership has not been independently verified. Continue only if you recognize the app and intended destination.")
            Text("Remembering permits only this vault item for this app's current signing identity${if (host != null) " and this website" else ""}. You can forget approvals in Settings > Autofill.", style = MaterialTheme.typography.bodySmall)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(onClick = { onFill(false) }, modifier = Modifier.fillMaxWidth()) { Text("Fill once") }
            OutlinedButton(onClick = { onFill(true) }, modifier = Modifier.fillMaxWidth()) { Text("Remember this pairing and fill") }
            TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
        }
    }
}
