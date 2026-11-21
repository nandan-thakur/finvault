package app.finman.ui.nfc

import android.app.Activity
import android.nfc.NfcAdapter
import android.nfc.tech.IsoDep
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner
import app.finman.nfc.EmvReader
import app.finman.ui.scan.CardScanResult

/**
 * Foreground-bounded EMV auto-read effect: while the calling composable is
 * visible AND its lifecycle is RESUMED, reader mode is active on the hosting
 * activity; a tapped contactless payment card is read (PAN + expiry) and
 * delivered to [onRead], which returns whether it applied the values (the
 * status line reflects either outcome). Reader mode is disabled on ON_PAUSE
 * and on dispose,
 * so the radio is never held in the background or after leaving the screen.
 *
 * Status strings for an inline hint row go to [onStatus]; a null status
 * hides the hint (e.g. no NFC hardware). No retry loop exists: a read
 * happens only when a tag physically enters the field. Nothing is logged.
 *
 * Uses the same IsoDep + EmvReader path and reader-mode flags as the
 * (itself not yet device-validated) NfcReadScreen. EMV never exposes the
 * CVV; the holder name is not guessed.
 */
@Composable
fun NfcAutoReadEffect(
    onRead: (CardScanResult) -> Boolean,
    onStatus: (String?) -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(activity, lifecycleOwner) {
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
        var readerActive = false

        val callback = NfcAdapter.ReaderCallback { tag ->
            val isoDep = IsoDep.get(tag) ?: return@ReaderCallback
            mainHandler.post { onStatus("Reading card…") }
            try {
                val trace = mutableListOf<String>()
                val data = EmvReader.readCard(isoDep, trace)
                mainHandler.post {
                    if (data != null) {
                        val applied = onRead(
                            CardScanResult(
                                pan = data.pan,
                                expiryMonth = data.expiryMonth,
                                expiryYear = data.expiryYear,
                                holderName = "",
                            ),
                        )
                        onStatus(
                            if (applied) {
                                "Card read - check the details, then enter the CVV."
                            } else {
                                "Card read, but the number field has your own entry - clear it first to replace."
                            },
                        )
                    } else {
                        onStatus("Couldn't read this card - hold it steady and try again.")
                    }
                }
            } catch (_: Exception) {
                mainHandler.post { onStatus("Read failed - hold the card steady and try again.") }
            }
        }

        fun enable() {
            if (readerActive) return
            runCatching {
                adapter.enableReaderMode(
                    activity,
                    callback,
                    NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK,
                    null,
                )
                readerActive = true
                onStatus("Tap a contactless card to fill the number and expiry.")
            }
        }

        fun disable() {
            if (!readerActive) return
            readerActive = false
            runCatching { adapter.disableReaderMode(activity) }
        }

        // Reader mode follows the lifecycle: ON_RESUME enables, ON_PAUSE
        // disables. enableReaderMode alone only guarantees foreground
        // delivery; pausing explicitly keeps the radio clearly ours.
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> enable()
                Lifecycle.Event.ON_PAUSE -> disable()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            enable()
        }

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            disable()
        }
    }
}
