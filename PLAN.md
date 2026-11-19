# FinVault — Build Plan

Personal, offline-first Android vault for Nandan. Kotlin + Jetpack Compose,
minSdk 29, package `app.finman`. Private repo. Renamed from FinMan in
November 2026. Updated 2026-11-19 to reflect the shipped fresh-UI redesign
and the remaining release work.

## Current state (main @ c53d8d9, v0.3.2)

- Vault: cards, logins, IDs, documents (encrypted files) and notes, with
  search, sort, filters, per-category add flows and reveal/copy behind the
  device screen lock. Card/ID/photo attachments supported.
- Lock: fingerprint-first with PIN fallback, auto-lock, masking on timeout
  and background, FLAG_SECURE on sensitive screens.
- Autofill: system AutofillService for logins and cards.
- Capture: ML Kit on-device card scan, NFC EMV tap-to-read.
- Backup: encrypted file export/import (Argon2id passphrase); optional
  Google Drive backup (needs one-time Google Cloud OAuth client setup).
- Home + Vault fresh UI, theme accents (light/dark/deep-black).
- Tests: 31 JVM tests (navigation, document picker flows, reveal/masking,
  crypto derivation, startup) plus Roborazzi screenshot coverage.
- CI: `FinVault validation` workflow is manual-only (Actions tab > Run
  workflow). Nothing runs on push; no automatic Actions minutes.
- Signed test builds install in place on Nandan's phone; the build tested
  and approved on-device on 2026-11-19 is the current main binary.

## Pending: release readiness

1. **Optimized release build (R8 + resource shrinking).**
   Current builds are signed release builds with minification and shrinking
   off. The R8 step does not finish in the current build environment.
   Routes: build on a machine that can complete R8 (e.g. Nandan's laptop
   with Android Studio / Gradle), or a one-time manual CI run of the full
   suite (bills Actions minutes — only with explicit approval). Keep rules
   for the crypto/DB reflection paths already exist in
   `app/proguard-rules.pro`, and the repo has release-variant instrumented
   tests for the minified build; the optimized APK needs its own device
   check before it replaces the testing baseline.

2. **Production signing key.**
   Every build so far is signed with the debug keystore committed in this
   private repo. That keeps the certificate stable so updates install in
   place, but it is not a production-secret signing identity.
   Decision pending: generate a real upload key stored outside the repo.
   Impact to plan around: switching keys changes the certificate, so the
   existing installed app cannot be updated in place — Android requires a
   matching cert. Vault data is device-local and Keystore keys die on
   reinstall, so a signing change must be sequenced with a verified
   backup/restore path (see 3) before anyone touches the installed app.
   Staying on the current key remains a valid choice for private sideload
   use only; it rules out Play Store distribution.

3. **Backup/restore hardening.**
   Encrypted export and Drive backup exist, but end-to-end restore onto a
   fresh install is not yet proven reliable. This blocks any signing-key
   switch (2) and any "just reinstall" advice. Verify and fix the restore
   flow first, with a scripted round-trip test.

4. **Final verification pass.**
   After 1–3: full test suite, a fresh-install device check (lock/unlock,
   reveal auth, add flows per category, document picker, autofill, backup
   export/restore), and a published (not draft) GitHub release with the
   final APK and notes.

## Deferred

- Home-screen widget (explicitly postponed).
- Drive folder auto-import of statements, statement parser tuning with
  real samples, search tags.

## Explicitly out of scope

- Account Aggregator auto-sync (legally gated to regulated entities).
- iOS port, family sharing, cloud sync across devices.
- Play Store release until the signing and backup items above are resolved.

## Working agreement

- Changes land on a working branch with focused commits; tests and
  screenshot checks run before any push.
- Nandan gets a test APK first; merge to main only after his on-device OK.
- No paid services or Actions runs without his explicit approval.
