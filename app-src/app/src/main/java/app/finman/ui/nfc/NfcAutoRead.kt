package app.finman.ui.nfc

import android.app.Activity
import android.nfc.NfcAdapter
import android.nfc.tech.IsoDep
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import app.finman.nfc.EmvReader
import app.finman.ui.scan.CardScanResult

/**
 * Foreground-bounded EMV auto-read effect: while the calling composable is
 * visible, reader mode is active on the hosting activity and a tapped
 * contactless payment card is read (PAN + expiry) and delivered to
 * [onRead]. The radio is released on dispose, so it is never held in the
 * background. Status strings for an inline hint row go to [onStatus];
 * a null status hides the hint (e.g. no NFC hardware).
 *
 * Extracted from the standalone NfcReadScreen flow; flags and reader logic
 * are identical to that proven path. EMV never exposes the CVV.
 */
@Composable
fun NfcAutoReadEffect(
    onRead: (CardScanResult) -> Unit,
    onStatus: (String?) -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    DisposableEffect(activity) {
        if (activity == null) {
            onStatus(null)
            return@DisposableEffect onDispose {}
        }
        val adapter = NfcAdapter.getDefaultAdapter(activity)
        if (adapter == null) {
            onStatus(null) // no NFC hardware: hide the hint entirely
            return@DisposableEffect onDispose {}
        }
        if (!adapter.isEnabled) {
            onStatus("NFC is off - turn it on to tap-fill your card.")
            return@DisposableEffect onDispose {}
        }
        val mainHandler = Handler(Looper.getMainLooper())
        onStatus("Tap a contactless card to fill the number and expiry.")
        val callback = NfcAdapter.ReaderCallback { tag ->
            val isoDep = IsoDep.get(tag) ?: return@ReaderCallback
            mainHandler.post { onStatus("Reading card…") }
            try {
                val trace = mutableListOf<String>()
                val data = EmvReader.readCard(isoDep, trace)
                mainHandler.post {
                    if (data != null) {
                        onRead(
                            CardScanResult(
                                pan = data.pan,
                                expiryMonth = data.expiryMonth,
                                expiryYear = data.expiryYear,
                                holderName = "", // EMV path does not return a holder name today
                            ),
                        )
                        onStatus("Card read - check the details, then enter the CVV.")
                    } else {
                        onStatus("Couldn't read this card - hold it steady and try again.")
                    }
                }
            } catch (_: Exception) {
                mainHandler.post { onStatus("Read failed - hold the card steady and try again.") }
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
}
