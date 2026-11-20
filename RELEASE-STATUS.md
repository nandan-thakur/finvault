# FinVault release status

Last updated: 21 November 2026 (IST). Documentation only; no code, build or release change.

## Current shipped candidate
- v0.3.2 (versionCode 5), app id `app.finman`, targetSdk 34.
- Built by CI run 4 (manual dispatch, all steps green), then signed locally with the FinVault release key. CI builds stay unsigned; no signing material in GitHub Secrets.
- Signed APK is on a private draft release in this repository. The public finvault-releases repo still has only a README; no APK published.

## Verified on device (vivo X300 Pro, 20 Nov 2026)
- Clean install of the signed v0.3.2 candidate (old install had no data, removed first with user confirmation).
- Launches in release mode.
- A test entry saves and persists after closing and reopening the app.

## Known defect in v0.3.2 (fixed in source, fix NOT yet device-verified)
- Backup restore is broken: after picking the backup file the "Restore will overwrite" warning appears, but tapping Continue does not open the passphrase sheet, so restore is unreachable.
- Cause: the passphrase sheet was composed inside the same nullable state scope as the warning dialog; clearing the warning state on Continue destroyed the sheet before it could compose.
- Backups made by v0.3.2 are same-device-only (FMB1 format) and remain importable by the fixed build's legacy path.

## v0.3.3 candidate — IN VALIDATION, NOT READY, no APK built for delivery
Branch `wip-backup-v2` in this repository:
- `34faf88` — backup repair: portable FMB2 container (Argon2id header, AES-GCM stream with explicit tag verify), export re-keys the SQLCipher DB via sqlcipher_export, document blobs streamed into the archive with per-document sha256 manifest, export fails loud BEFORE writing output if any document blob is missing (no silent partial backups), staged import with whitelist/caps/manifest cross-checks and atomic swap with pre-restore rollback, startup cleanup of stale staging files, legacy FMB1 restore kept, SettingsFresh restore-flow fix, versionCode 6 / versionName 0.3.3. AutoBackupConfig is a disabled config holder ONLY (enabled=false, no scheduling): periodic auto-backup is NOT implemented.
- `0977053` — CI gate repair: the screenshot strict gate referenced test classes and PNG names that no longer exist in main; updated to the actual tree (FreshScreenshotTest, 21 fresh_* PNGs, exact 61-case total). Strictness unchanged.
- `dd26aa3` — CI config: raise runner memory in build.yml (same CI-only sed release.yml already had).

Evidence so far (local sandbox, release variant):
- `:app:testReleaseUnitTest -Pfinvault.recordScreenshots=true`: 61/61 executed, 0 failed, 0 skipped; 21 fresh_* PNGs written.
- Pixel inspection of the fixed restore flow: overwrite warning composes with Cancel/Continue; after Continue the passphrase sheet composes visibly (field + Restore button). This is the state that was unreachable in v0.3.2.

Evidence still MISSING (do not treat v0.3.3 as tested):
- CI run 44814197840 (full suite on `0977053`) FAILED at 4m51s: `java.lang.OutOfMemoryError: Metaspace` during Kotlin compilation, before any APK, unit test, screenshot gate, or the emulator job ran. Because compilation never completed in CI, that run proves nothing about the source in either direction. Failure log preserved at `docs/ci-failure-44814197840.log`. Root cause is CI config (repo gradle.properties pins 320m metaspace for a small local host; build.yml lacked the memory-raise step release.yml already carried — preflight miss, fixed in `dd26aa3`).
- Emulator cross-key roundtrip gate (PortableBackupInstrumentedTest: fresh Keystore keys, wiped DB, content assertions) has NEVER run. It is the decisive gate for portable restore.
- No CI-green build exists for v0.3.3; nothing has been signed or uploaded.
- Awaiting the user's decision on authorizing one more full-suite CI run (the first authorized run was spent on the failed 44814197840; no retry has been or will be dispatched without explicit approval).

## Not yet verified
- Backup export on device (system save-dialog write path).
- Wrong-passphrase restore error on device.
- Upgrade path: installing v0.3.3 over v0.3.2 with data continuity.
- Portable (cross-device) backup/restore roundtrip — emulator gate first, then device.
- Drive backup: expected to fail in release builds until a Google Cloud OAuth client is registered for `app.finman` plus the release certificate. Known gap, not a device problem.
- Periodic auto-backup: not implemented (disabled config holder only); awaiting the user's credential-custody choice.

## Gates before public release
1. Release-mode launch (done for v0.3.2) and critical paths on the signed build.
2. Backup export and restore roundtrip with test data (source fixed, emulator + device verification pending).
3. Next-version upgrade check.
4. Public APK published to finvault-releases only after all gates pass.

## Signing and recovery
- Release signer certificate SHA-256 begins 5C:8A:D6:E1 (identity fixed; older keys were lost before any release and must never be used).
- Keystore custody: encrypted .p12 in this private repo; passwords in the password vault. No key material in chat, logs or GitHub Secrets.
- An update installs over an older version only when signed with the same certificate; the same certificate alone does not guarantee data continuity.

## Hold and CI policy
- FinFolio remains fully held: no edits, no builds.
- All workflows in this repo are manual-dispatch only, and every Actions run needs explicit per-run approval.
