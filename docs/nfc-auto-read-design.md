# NFC auto-read on Add Card — design

Status: design grounded in the current code (ui/nfc/NfcReadScreen.kt,
app/finman/nfc/EmvReader, CardEditScreenFresh wiring in MainActivity).

User's ask (21 Nov 09:07 IST): on the Add Card page, when NFC is on,
tapping a card should just read it — no manual scan button, no popup.

## Current flow (what changes)

Today the card form has an NFC button that navigates to a separate
NfcReadScreen. That screen enables reader mode while visible, reads
PAN + expiry via EMV (IsoDep), and returns a CardScanResult which the
form consumes. EMV never exposes the CVV — typed by hand (unchanged).

## Target flow

1. While the card form (add or edit) is the visible screen and the device
   has NFC enabled, reader mode is active on the form itself. No button,
   no navigation, no popup.
2. The form shows one subtle inline hint row under the card-number field:
   "Tap a contactless card to fill the number and expiry."
3. On a successful EMV read the PAN and expiry fields fill in place and
   the hint row briefly confirms ("Card read — check the details").
   A tap is a deliberate gesture, so filled values replace field content.
4. Reader mode is disposed with the form (DisposableEffect), so the radio
   is never held in the background or on other screens.
5. Degraded states stay inline and silent (no dialogs):
   - no NFC hardware → no hint row, nothing else changes;
   - NFC off → hint reads "NFC is off — turn it on to tap-fill your card";
   - non-payment tag / read failure → hint asks to hold the card steady.
6. The camera scan button stays as-is; it is a separate feature.
7. Holder name: EmvReader currently returns an empty holderName; nothing
   is guessed or back-filled (per scope rule: no fabricated fields).

## Implementation notes

- Reuse NfcReadScreen's reader-mode block (IsoDep + EmvReader.readCard)
  as a shared composable effect; NfcReadScreen keeps working for any other
  caller but the form no longer routes to it (route `nfcRead` and the
  form's `onNfcClick` param are removed; NfcReadScreen.kt stays in tree).
- Flags stay FLAG_READER_NFC_A | FLAG_READER_SKIP_NDEF_CHECK — same as the
  existing screen (itself not yet validated on a physical device; nothing
  in the NFC path has been proven against real hardware).
- Read callback hops to the main thread via the same Handler pattern;
  a `done` latch is not needed in the form (repeat taps simply re-fill).
- No new permissions: NFC uses the existing manifest entry; reader mode
  needs no runtime prompt.
- No secrets in logs: the existing screen prints an APDU trace on-screen;
  the form version shows only the status strings, no trace text.

## Validation (when a build is possible)

- Robolectric cannot tap a physical card; validation is on-device
  (Nandan's vivo X300 Pro): add-card form, tap card, fields fill;
  NFC-off hint state; editing an existing card with a tap re-fills.
- Screenshot test for the new hint row state is follow-up work, not in
  this change.
