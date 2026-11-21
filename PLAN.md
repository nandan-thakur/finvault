# FinVault — Build Plan

Personal, offline-first Android vault for Nandan. Kotlin + Jetpack Compose,
minSdk 29, package `app.finman`. Private repo. Renamed from FinMan in
November 2026. Updated 2026-11-19 to reflect the shipped fresh-UI redesign
and the remaining release work.

## Current state (app source baseline c53d8d9, v0.3.2)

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
   private repo. That has kept the certificate stable so updates have
   installed in place, but it is not a production-secret signing identity.
   Decision and research pending: secure production signing plus a
   supported migration and distribution strategy. Changing the signing
   certificate generally prevents an ordinary in-place update of the
   existing install, and vault data is device-local with Keystore keys
   that die on reinstall — so no key change, uninstall or distribution
   move before a data-safe route is verified (see 3). What that route is
   (key rotation options, sideload vs Play Store) is part of the pending
   research, not a decided answer.

3. **Backup/restore reliability (open problem).**
   Encrypted export and Drive backup exist, but end-to-end restore onto a
   fresh install is not yet proven reliable. This blocks any signing-key
   change (2) and any "just reinstall" advice. Approach not yet decided;
   a verified restore path (with a scripted round-trip test) is needed
   before any data-risking step. No implementation work on this is
   currently authorized.

4. **Final verification pass.**
   After 1–3 are decided and done: full test suite and a device check of
   the candidate build (lock/unlock, reveal auth, add flows per category,
   document picker, autofill, backup export) on an install that puts no
   existing vault data at risk, then a published (not draft) GitHub
   release with the final APK and notes.

## Deferred

- Home-screen widget (explicitly postponed).
- Drive folder auto-import of statements, statement parser tuning with
  real samples, search tags.

## Explicitly out of scope

- Account Aggregator auto-sync (legally gated to regulated entities).
- iOS port, family sharing, cloud sync across devices.
- Play Store release until the signing and backup items above are
  decided and verified.

## Working agreement

- Changes land on a working branch with focused commits; tests and
  screenshot checks run before any push.
- Nandan gets a test APK first; merge to main only after his on-device OK.
- No paid services or Actions runs without his explicit approval.

## Pending: expanded batch validation (21 Nov 2026)

- Run the instrumented gate for the new Keystore / recovery-key / person-category restore tests (needs per-run approval).
- Device check of the auto-backup setup flow (folder picker, key confirmation, Back up now) and of the add/edit document dialogs.
- Release-variant unit run and R8 build, then signing and full-cert comparison with the delivered v0.3.3 before replacing it.
