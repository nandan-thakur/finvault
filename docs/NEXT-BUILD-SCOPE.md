# Next FinVault build — required scope (user message 2026-11-21 09:07 IST)

These items are required BEFORE the next APK build. They supersede the
earlier "next phase" deferral of CSV export. The packaging/portable-restore
gate work below also remains required. No new CI/build run is authorized;
all of this is local work until a fresh approval.

## 1. Bank account details item (new item type)
- A distinct item type, alongside the existing types (login/id/card/docs).
- Fields: bank account details + internet banking password.
- Password last-updated date: defaults to the current device date at
  creation, user-editable. Viewing an item must NOT update it (only an
  explicit password edit may).
- Must be encrypted at rest exactly like existing item content (SQLCipher
  DB + doc-cipher paths as applicable) and fully covered by backup/export
  (FMB2 container) and restore.
- Check source first: if the existing `bank_passwords` feature is only a
  statement-password helper, this new type is separate; do not conflate.

## 2. Unencrypted CSV export (interchange)
- Target apps to verify: 1Password, LastPass, Bitwarden, Dashlane,
  NordPass. Investigate whether ONE CSV can import acceptably into all
  (field mapping per vendor's CURRENT documented import spec; cite vendor
  sources in the implementation notes).
- Do not promise universal lossless export; document exactly which fields
  map, which are dropped, per target.
- On-device flow only, behind an explicit plaintext-risk confirmation
  (the file contains unencrypted passwords/card data). Never delivered via
  chat; user shares/saves the file themselves; warn to delete after use.
- No real vault data in tests/fixtures/logs — synthetic only.

## 3. NFC auto-read on the Add Card page
- If the Add Card page is open (foreground) and NFC is on, tapping a card
  starts reading immediately — no manual "scan via NFC" button, no
  intermediate popup before the tap.
- Respect the app/activity foreground lifecycle (reader mode enabled only
  while that page is foregrounded; disabled on leave).
- Handle: NFC off/unavailable (fall back to current manual entry UX),
  read errors, unsupported cards. Fill only fields the card actually
  provides; never guess missing details. No secret track data retained or
  logged.

## Also in this build's gate
- Packaging fix for instrumented tests on the minified release build:
  app process died with NoClassDefFoundError androidx.tracing.Trace at
  AndroidJUnitRunner.onCreate (run 44860110096 logcat). Root: the class
  is defined in NEITHER the release app dex NOR the release androidTest
  dex (R8-stripped or never packaged); runner = androidx.test:runner:1.6.2.
  Fix must place androidx.tracing on the correct classpath with a keep
  rule, proven by a local build + definition-level dex scan of BOTH final
  artifacts. Release-gate fidelity is kept (no debug-build shortcut).
- Portable-restore instrumented gate (3 CoreRuntimeTest +
  1 PortableBackupInstrumentedTest, per-test STATUS_CODE 0) still must
  pass in CI before any signed candidate ships.
- Import parsers (PmImport: Bitwarden/1Password/Dashlane/NordPass) still
  have no automated tests — add parser coverage while in the area.
