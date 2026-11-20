# FinVault release status

Last updated: 20 November 2026 (IST). Documentation only; no code, build or release change.

## Current candidate
- v0.3.2 (versionCode 5), app id `app.finman`, targetSdk 34.
- Built by CI run 4 (manual dispatch, all steps green), then signed locally with the FinVault release key. CI builds stay unsigned; no signing material in GitHub Secrets.
- Signed APK is on a private draft release in this repository. The public finvault-releases repo still has only a README; no APK published.

## Verified on device (vivo X300 Pro, 20 Nov 2026)
- Clean install of the signed v0.3.2 candidate (old install had no data, removed first with user confirmation).
- Launches in release mode.
- A test entry saves and persists after closing and reopening the app.

## Known defect (do not rely on restore in v0.3.2)
- Backup restore is broken: after picking the backup file the "Restore will overwrite" warning appears, but tapping Continue does not open the passphrase sheet, so restore is unreachable.
- Cause found in source: the passphrase sheet was composed inside the same nullable state scope as the warning dialog; clearing the warning state on Continue destroyed the sheet before it could compose.
- Consequence: the Continue path never reaches restore in this build. Export itself is not yet device-verified either (see below).

## Prepared but NOT shipped (local working copy only)
- Source fix for the restore defect (passphrase sheet hoisted out of the warning state scope).
- versionCode 6 / versionName 0.3.3 bump.
- Regression test covering Continue-opens-passphrase-sheet and Cancel.
- These are uncommitted, uncompiled and untested. No build has been made from them and none is planned while the hold stands.

## Not yet verified
- Backup export on device (system save-dialog write path).
- Wrong-passphrase restore error on device.
- Upgrade path: installing a next version over v0.3.2 with data continuity.
- Drive backup: expected to fail in release builds until a Google Cloud OAuth client is registered for `app.finman` plus the release certificate. Known gap, not a device problem.

## Gates before public release
1. Release-mode launch (done for v0.3.2) and critical paths on the signed build.
2. Backup export and restore roundtrip with test data (blocked by the defect above).
3. Next-version upgrade check.
4. Public APK published to finvault-releases only after all gates pass.

## Signing and recovery
- Release signer certificate SHA-256 begins 5C:8A:D6:E1 (identity fixed; older keys were lost before any release and must never be used).
- Keystore custody: encrypted .p12 in this private repo; passwords in the password vault. No key material in chat, logs or GitHub Secrets.
- An update installs over an older version only when signed with the same certificate; the same certificate alone does not guarantee data continuity.

## Hold and CI policy
- Per user instruction (20 Nov 2026): all app code, build and release work is on hold until explicitly resumed.
- All workflows in this repo are manual-dispatch only, and every Actions run needs explicit per-run approval.
