package app.finman.ui.nfc

import android.app.Activity
import android.nfc.NfcAdapter
import android.nfc.tech.IsoDep
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.finman.nfc.EmvReader
import app.finman.ui.scan.CardScanResult

/**
 * NFC card reader screen. While visible, reader mode is enabled; tapping a
 * contactless card reads PAN + expiry via EMV and returns them.
 * (EMV never exposes the CVV — you'll still type that by hand.)
 */
@Composable
fun NfcReadScreen(
    onResult: (CardScanResult) -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var status by remember { mutableStateOf("Hold your card against the back of the phone…") }
    var traceText by remember { mutableStateOf("") }
    var done by remember { mutableStateOf(false) }

    DisposableEffect(activity) {
        if (activity == null) {
            status = "Couldn't access NFC on this device."
            return@DisposableEffect onDispose {}
        }
        val adapter = NfcAdapter.getDefaultAdapter(activity)
        if (adapter == null) {
            status = "This device has no NFC hardware."
            return@DisposableEffect onDispose {}
        }
        if (!adapter.isEnabled) {
            status = "NFC is off — enable it in Settings and come back."
            return@DisposableEffect onDispose {}
        }
        val callback = NfcAdapter.ReaderCallback { tag ->
            val isoDep = IsoDep.get(tag)
            if (isoDep == null) {
                mainHandler.post { status = "That's not a payment card — try another." }
                return@ReaderCallback
            }
            mainHandler.post { status = "Reading card…" }
            try {
                val trace = mutableListOf<String>()
                val data = EmvReader.readCard(isoDep, trace)
                mainHandler.post {
                    traceText = trace.takeLast(8).joinToString("\n")
                    if (data != null && !done) {
                        done = true
                        onResult(
                            CardScanResult(
                                pan = data.pan,
                                expiryMonth = data.expiryMonth,
                                expiryYear = data.expiryYear,
                                holderName = "",
                            ),
                        )
                    } else if (!done) {
                        status = "Couldn't read this card — hold it steady and try again."
                    }
                }
            } catch (_: Exception) {
                mainHandler.post {
                    if (!done) status = "Read failed — hold the card steady and try again."
                }
            }
        }
        runCatching {
            adapter.enableReaderMode(
                activity,
                callback,
                NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK,
                null,
            )
        }
        onDispose {
            runCatching { adapter.disableReaderMode(activity) }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onCancel) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Cancel")
            }
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = Icons.Filled.Nfc,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 24.dp),
            )
            Text(
                text = status,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyLarge,
            )
            if (traceText.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    text = traceText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(32.dp))
            OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                Text("Cancel")
            }
        }
    }
}
