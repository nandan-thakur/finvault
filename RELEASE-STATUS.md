# Latest checkpoint, 21 November 2026 23:54 IST

Run 44932967416: release build/JVM/38-PNG gate green. Android 8/9 passed:
core crypto/database/files, cross-key restore/auto-backup, newer-schema rejection,
and cold locked Add note through real PIN to creation. Warm Cards-to-Documents
shortcut failed. No signed APK delivered, no merge or publication.

This was reproduced locally as a real navigation bug, not dismissed as test setup:
a same-tab request recreated the Vault destination while the section request was
consumed. Fix: avoid re-navigating when the target tab is already current. New
warm-route regression failed before the fix and passes after it. All release
BackNavigationValidationTest and WidgetTest cases pass locally after the fix.
One added case brings the full gate expectation to 126 JVM cases, still 38 PNGs.
The new app-code fix has NOT run on Android. All Actions approvals are consumed.

---

# Current status: 21 November 2026, widgets iteration

Accepted baseline: v0.3.5 / code 8, main e83e263. Existing APK and signing identity
are unchanged. Work below is v0.3.6 / code 9 on a private feature branch, NOT an
accepted release. No CI dispatch, main merge, signing change or publication.

Implemented in source:
- Horizontal three-slot home-screen widget, per-instance customization, light/dark.
- Allowlisted shortcuts route through the existing vault lock; no vault values in widgets.
- Journaled restore DB/document swap with caught-failure and next-launch recovery.
- Staged SQLCipher restore opens through actual Room schema/migration validation;
  SQLCipher export/import preserves user_version.
- Incomplete/missing wrapped keys fail closed without replacing data keys.
- Exact canonical website-host matching, no title/suffix fallback for web logins.
- Room transactions for both import row batches; new document blobs cleaned on caught errors.
- PBKDF2-HMAC-SHA256 (600,000) PIN hashes, legacy upgrade only after correct PIN,
  persisted failed attempts/cooldown, checks off the UI thread.
- Existing already-unlocked-session reveal/copy behaviour preserved, stale comment fixed.

Latest Android validation, 23:27:
- Run 44931152905: build job green, exactly 125 JVM cases and all 38 required PNG
  names passed the strict gate. Real Android: 9 executed, 6 passed, 3 failed.
- Existing core and portable fresh-key backup tests passed. New schema test failed
  at its final getVersion assertion (R8 interface linkage); two widget tests failed
  constructing the Compose rule (InfiniteAnimationPolicy stripped from release).
  These are not passing schema/widget routing results. No APK delivered.
- Prepared a test-harness-only correction: widget tests now drive platform
  accessibility instead of Compose test internals; schema assertion queries
  PRAGMA user_version via the query path already used by production code.
  Removed the instrumentation-only Compose test dependency. Release Android-test
  compilation passes locally. Runtime remains UNVERIFIED, no new dispatch.
- All three approved runs are consumed. Fresh user approval required for any run.

Validation update:
- Run 44929298692 passed all six widget cases, but 1/125 release cases failed:
  documents_by_person checked Legal before the initial Room emission. Replaced
  waitForIdle-only setup with a bounded wait for the same Legal node, preserving
  all assertions. FreshScreenshotTest + WidgetTest pass locally on release with
  record mode after this test-only change. Real Android job was skipped again.
- Two extra runs were approved at 22:47; the final remaining one is next, with
  explicit confirmation at 23:07. No allowance remains after that dispatch.

Validation update:
- Approved run 44927406188 built minified release APK successfully, then failed
  6/125 release JVM cases. All six were WidgetTest activity setup before assertions:
  ComponentActivity was registered too late for the Compose rule on release.
- Moved shadow-package registration into the test initializer, matching the existing
  FreshScreenshotTest pattern. All six WidgetTest release cases now pass locally in
  explicit record mode. Production APK code is unchanged by this fix.
- Real Android job was skipped on the failed run. No candidate delivered.

Local evidence so far:
- Debug source and test compilation succeeded.
- All 23 JVM test classes passed in serial batches: 125 tests, 0 failures/errors/skips.
- Actual widget light/dark/compact and configuration renders inspected for readability.
- Synthetic tests inject each restore move failure and a crash-recovery journal;
  old DB/documents remain paired. Import constraint-failure tests prove row rollback.
- Local assembleRelease reached minifyReleaseWithR8 and failed with Java heap-space
  OOM at a 900 MB heap; no minified APK was produced. Release source and Android-test
  Kotlin compilation succeeded. A full manual CI run needs fresh user approval.
- Real Android widget unlock/lifecycle and SQLCipher/Room tests are added but NOT run.
  A Robolectric attempt at full Activity routing stalled at ActivityScenario teardown;
  it is not counted as runtime routing evidence. Real lifecycle tests replace it.

Limitations are listed in PLAN.md. No claim of phone/emulator success for this iteration.

---

## Historical release notes (superseded by the status above)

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
- Emulator cross-key roundtrip gate (PortableBackupInstrumentedTest: fresh Keystore keys, wiped DB, content assertions) has NEVER executed anywhere. It is the decisive gate for portable restore.
- No CI-green full run exists for v0.3.3; nothing has been signed or uploaded as a candidate.

## CI run history for v0.3.3 (manual dispatch only; each run individually approved by the user)
- Run 44814197840 (21 Nov, on `0977053`): FAILED at 4m51s — `OutOfMemoryError: Metaspace` during compilation (build.yml lacked the CI memory-raise release.yml already had; fixed in `dd26aa3`). Zero tests executed.
- Run 44852174655 (21 Nov, on `5805a06`): 60/61 unit tests passed; sole failure `CompletionValidationTest.revealIsCombinedAndPageScoped` — the test asserted before the card list's async first emission (screen composes only the top bar until Room emits). Cause confirmed from source; reveal security semantics (remember(cardId) + lifecycle reset + 30s auto-hide) are structural and unchanged. Test hardened with waitUntil(5000) in `ed4690b`; all assertions kept verbatim.
- Run 44856847608 (21 Nov, on `ed4690b`): build job GREEN — 61/61 unit tests (verified from downloaded XMLs), strict screenshot gate passed, APKs assembled. Emulator job FAILED WITHOUT RUNNING ANY TEST: the instrument script's `set -o pipefail` is a bashism and ubuntu-24.04 executes it under dash (exit 2). The emulator itself booted in 35s.
- Post-run audit before the next dispatch found two MORE latent wiring bugs in the emulator job, both would have failed it: (1) the build uploaded `app-release.apk` but unsigned release output is `app-release-unsigned.apk`, so NO release artifact existed (upload silently warned); (2) CI release APKs are unsigned by design while instrumentation requires app and test APK signatures to match, and the committed debug keystore is not present in the emulator job's VM. Fixes (see git log for the exact commit): glob upload with if-no-files-found:error, re-sign both APKs in-job with a throwaway key, fail-closed gates requiring named CoreRuntimeTest AND PortableBackupInstrumentedTest evidence plus no negative per-test status codes. Sign/verify commands dry-run proven locally on the real artifacts; script passes `sh -n` under dash; gate logic simulated against pass/fail/missing-class cases.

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

## 2026-11-21 — run 44858207668 (emulator exit 127, third wiring failure)
- Build job GREEN: 61/61 unit tests, strict screenshot gate, all artifacts including `finvault-release-apk` (the glob fix from run 44856847608 verified working; app-release-unsigned.apk and app-release-androidTest.apk both landed in apk/).
- Emulator job FAILED at the re-sign step: `/usr/bin/sh: 1: : Permission denied`, exit 127, empty `$APKSIGNER`. Root cause (confirmed in the action's own source, src/script-parser.ts + src/main.ts @ v2): reactivecircus/android-emulator-runner splits a multi-line `script:` block into lines and runs each in a SEPARATE `sh -c`, so `APKSIGNER=$(...)` assigned on one line was gone on the next. Zero instrumented tests executed.
- Run history, corrected (an earlier draft of this section said "all CI wiring, never app code or tests" — that was wrong): 44814197840 = build-job Metaspace OOM (CI wiring); 44852174655 = build job 60/61 unit tests with ONE REAL UI TEST FAILURE in CI that passed locally (test hardened afterwards, build green since); 44856847608 = emulator script used a bashism under dash (CI wiring); 44858207668 = this runner line-splitting bug (CI wiring). The emulator gate has never executed in any run.
- Fix (de29641's successor): whole flow moved to checked-in POSIX script `scripts/ci-instrument.sh`, invoked as ONE line (`script: sh scripts/ci-instrument.sh`), with `set -eu` plus fail-fast guards for empty APK paths and a missing/non-executable apksigner (`${ANDROID_HOME:-/usr/local/lib/android/sdk}` fallback). Local `sh -n` and YAML parse verified. Log preserved at docs/ci-logs/run-44858207668-emulator-exit127.log.
- No further run dispatched: the user's fourth run approval is consumed; a fresh approval is required.

## Next-phase requirements (user voice note 2026-11-21, scoped LATER, not in the active build)
- Interop migration: import polish for 1Password/Bitwarden/Dashlane/NordPass (current: Bitwarden JSON/CSV, 1Password 1PUX/CSV, Dashlane CSV zip, NordPass CSV; logins/cards/notes-as-login/IDs; TOTP into notes; no attachments; no parser tests yet).
- Unencrypted CSV export to other apps (current: .fvbak is native-only; no export-to-other-apps). Sensitive: needs explicit user-facing warnings and confirmation UX when built.
- Pending user decisions: auto-backup credential custody; Drive backup (Google Cloud OAuth client for app.finman + release cert, user account work); on-device verification of the backup candidate.

## 2026-11-21 — host-shell audit of the emulator gate (after run 44858207668)
The whole emulator flow now lives in the checked-in POSIX script `scripts/ci-instrument.sh`, invoked as ONE workflow line so runner line-splitting cannot hurt it. Verified locally (no KVM needed) via the committed harness in `scripts/ci-harness/`:

- Runner semantics grounded in source: the action's `src/script-parser.ts` splits `script:` into lines and `src/main.ts` executes each as its own `sh -c` (each line its own shell, variables do not persist) — the exact cause of exit 127 in run 44858207668.
- Harness reproduces that invocation (`sh -c 'sh scripts/ci-instrument.sh'` from the workspace root) with a mock `adb` and the REAL keytool + REAL apksigner + REAL unsigned artifacts from run 44858207668. Result: 10/10 cases pass — pass case exits 0 with "instrumentation gates passed"; per-test negative status, missing PortableBackupInstrumentedTest, crash (both before and after a success marker), zero-tests-with-success-marker, instrument non-zero exit, missing APKs, injected install failure, and missing SDK/apksigner each exit 1 with the intended `::error::` gate.
- Signature segment proven on the real artifacts: pristine `app-release-unsigned.apk` does not verify; after the script both APKs verify with ONE identical throwaway job-local cert (SHA-256 9d77b14d…), which is what PackageManager requires for instrumentation.
- Script hardening since ba326c6: `set -eu`; fail-fast guards for empty APK paths and missing/non-executable apksigner with SDK fallback `${ANDROID_HOME:-/usr/local/lib/android/sdk}`; explicit `Process crashed`/`shortMsg=` gate. Static dash review: no bashisms, no cross-line state (single file), pipeline-with-glob resolution always ends in a guard.
- Checkout/artifact binding: the emulator job's `actions/checkout@v4` uses no `ref:`, so it checks out the dispatched SHA — the same SHA the build job built and the same run the artifacts download from. Script version, workflow version and APKs bind to one SHA.

Residual risks (candid):
1. The instrumented tests themselves (3 CoreRuntimeTest + 1 PortableBackupInstrumentedTest) have STILL never executed anywhere — no KVM locally, and the CI gate was never reached in 4 runs. App-code behavior under real instrumentation is UNVERIFIED; the harness proves the CI plumbing, not the tests.
2. `adb install` and `am instrument` against a real emulator have never run in CI either (every failure was earlier in the job); mock fidelity covers argument shape and exit-code handling, not device quirks.
3. The action is pinned to the moving `@v2` tag; semantics were verified against v2 source as of today.
4. The build job (61/61 unit tests + strict screenshot gate) was last green at de29641; the follow-up commits touch only scripts/, docs/ and the emulator job's script block — build-job behavior is unchanged by them, but this has not been re-run.
5. Run 44852174655's UI test failure was hardened and the build went green next run, but that test's CI-vs-local environment sensitivity is only one green sample deep.

No new CI run dispatched; a further run still needs a fresh user approval.

## 2026-11-21 — run 44860110096 (instrumentation startup crash; zero tests executed)
- Build job GREEN (61/61 + screenshot gate + all artifacts). Emulator job: harness-proven plumbing all held (single-line script, APK guards, apksigner resolution, keytool+re-sign, BOTH installs Success). Then `timeout 300 am instrument` expired with EMPTY output (exit 124).
- Root cause (logcat artifact + dex-level verification): app process FATAL at runner startup — NoClassDefFoundError androidx.tracing.Trace in AndroidJUnitRunner.onCreate; runner caught it and emitted no result, so -w hung to the timeout. Definition-level dex scan of the run's actual artifacts: `Landroidx/tracing/Trace;` defined in NEITHER the release app dex NOR the androidTest dex (test APK defines AndroidJUnitRunner + androidx.test.platform.tracing.* but NOT the androidx.tracing library class; runner is androidx.test:runner:1.6.2; test APK appears R8-stripped at 685KB/871 classes). App module has no androidx.tracing dep; no keep rule.
- This is an APP packaging defect (first non-wiring emulator failure), invisible to the mock-adb host harness. Zero instrumented tests executed; the portable-restore gate has still never run.
- Fix in progress (see docs/NEXT-BUILD-SCOPE.md): correct classpath ownership for androidx.tracing + keep rule, proven locally by build + dex-level scan of BOTH final artifacts before any new run is requested.
- Scope expanded by user (2026-11-21 09:07 IST): bank-account item type with password last-updated date, unencrypted CSV export for 1Password/LastPass/Bitwarden/Dashlane/NordPass, NFC auto-read on Add Card page — all required BEFORE the next build. Full semantics in docs/NEXT-BUILD-SCOPE.md.

## 2026-11-21 ~12:00 IST — HANDOFF (self-contained; workspace box wiped repeatedly this morning)

Worker: one-shot task agent, expires ~12:16 IST. Branch `wip-backup-v2`, remote HEAD `65ebfeb`. Everything this block produced is SOURCE ONLY: no Gradle build, no test run, no CI run. Pattern-mirrored from existing code and hand-reviewed (delimiters, imports, param names, exhaustive branches), but the first compile on a healthy box may surface minor fixes.

### What landed this block (all pushed to wip-backup-v2)
- `bced038` — packaging fix REFINED (NOT build-validated): app proguard-rules.pro keeps `androidx.tracing.**` only + `-dontwarn com.google.errorprone.annotations.**`. Mechanism evidence (dex scans of run 44860110096 artifacts, runner POM) complete; artifact-level validation never survived box wipes. Never claim it proven until a build+dex scan or CI run shows `Landroidx/tracing/Trace;` in the app dex and the 4 instrumented tests execute.
- `6a59d76` — bank-account data layer: BankAccountEntry (table bank_accounts), DAO block, MIGRATION_12_13, DB version 12→13.
- `2431d53` — bank-account UI end to end: sixth vault kind BANK (index 5) in Vault landing/list/sort/search, BankEditScreenFresh + BankDetailScreenFresh, Home quick-add/pinned/empty states, add menu, HomeScreen dispatch, MainActivity routes bankDetail/bankEdit. Password-last-updated semantics: default today on add; editable DD/MM/YYYY strict-validated; auto-resets to today only when the password field changes and the user has not typed a date; viewing never touches it.
- `c76f9d0` — authored tests: BankAccountMigrationTest (real migration over v12 fixture, columns/round-trip/defaults/idempotence) + BankDateFormatTest (strict date parsing). NOT EXECUTED.
- `afb50de` — CI unit-suite gate 61→67 for those 6 tests (computed, not re-measured).
- `c9bc181` — docs/csv-export-research.md: per-vendor CSV formats with source URLs. Key finding: no single file natively imports into all five; 1Password alone maps columns interactively.
- `527775b` — docs/nfc-auto-read-design.md.
- `0cb45ca` — NFC auto-read implemented: ui/nfc/NfcAutoRead.kt (NfcAutoReadEffect, foreground-bounded reader mode on the card form, same IsoDep+EmvReader path/flags as the retired NfcReadScreen flow), card form inline hint row, nfcRead route + onNfcClick removed (NfcReadScreen.kt kept in tree, unused).
- `3747db7` — CSV export implemented: app/finman/export/CsvExport.kt (pure per-vendor writers, exact case-sensitive headers, RFC 4180 quoting, CRLF), ui/settings/CsvExportSection.kt ("To another app" in Vault & data settings: pick destination → plaintext-risk AlertDialog → SAF CreateDocument), DAO getAllNotes added, CsvExportTest (9 authored tests), CI gate 67→76 (computed, not re-measured).
- `4baa4d3` — missing layout.width import fix in the card form.
- `65ebfeb` — review-driven hardening: PortableBackupInstrumentedTest now seeds + asserts bank_accounts (every field incl. passwordUpdatedAt), a login and a note (unicode/quotes) through the cross-key roundtrip; CSV export confirm dialog shows per-target drop/remap caveats BEFORE writing (cards→notes where the vendor CSV can't carry cards, bank-as-login + date-in-notes, 1Password row-type marking, documents always excluded) and values are written VERBATIM (no formula-prefix mutation; the dialog names the spreadsheet risk); NFC reader mode follows the lifecycle (ON_RESUME/ON_PAUSE/dispose) with a duplicate-tap overwrite guard; gate 76→78 (computed).

### Official sources for the CSV formats (fetched 21 Nov 2026)
- Bitwarden: https://bitwarden.com/help/condition-bitwarden-import/ (case-sensitive header; CSV carries logins + secure notes ONLY — no cards).
- LastPass: https://pwbuddy.com/export-formats/lastpass (third-party, checked against the LastPass web vault 27 Sep 2026; header url,username,password,totp,extra,name,grouping,fav; http://sn sentinel).
- NordPass: https://support.nordpass.com/hc/en-us/articles/360002377217-How-to-organize-CSV-file-for-import-to-NordPass (template header incl. native card columns).
- Dashlane: https://support.dashlane.com/hc/en-us/articles/12843960410898-Import-my-data-using-the-Dashlane-CSV-template (template columns per its Bitwarden-mapping example).
- 1Password: https://support.1password.com/import-1password-com/ + https://support.1password.com/export/ (headerless; interactive per-row-type column labelling).

### Feature validation status — ALL UNVALIDATED beyond source review
1. Bank item: compile + BankAccountMigrationTest + BankDateFormatTest unexecuted; UI pixels unseen; FMB2 coverage verified DYNAMIC in source (export enumerates user tables from the rekeyed DB, exclusion-only SYSTEM_TABLES; import manifest comparison derives both sides dynamically — no whitelist change needed; v12 backups restore then Room migrates 12→13 on open).
2. NFC auto-read: requires a physical card on a real phone (Robolectric cannot tap); degraded states (no hardware / NFC off / read failure) are inline text only.
3. CSV export: formats are doc-grounded (sources in the research doc), NOT round-tripped through the real apps; Dashlane column order follows its support-article template description.
4. Gate counts 67→76 are arithmetic (61 measured + 15 added), not measured. First healthy run must confirm; adjust the exact number to the XML totals if reality differs.

### What the next worker should do, in order
1. On a HEALTHY box: `./gradlew :app:compileReleaseKotlin` (or full assemble) → fix any compile errors in the new code first. Then run the release unit suite: expect 78 cases; reconcile the gate if different.
2. Then the packaging question: dex-scan the built release APK for `Landroidx/tracing/Trace;`. If present, bced038's mechanism holds at artifact level; only then is a new CI run worth requesting (parent relays; user approves each run — 5 granted, 5 consumed, NONE outstanding).
3. The emulator gate (3 CoreRuntimeTest + 1 PortableBackupInstrumentedTest) has still NEVER executed. It remains the decisive gate for portable restore. Parent's correctness bar: per-test INSTRUMENTATION_STATUS_CODE:0 tied to class/test name for BOTH classes; final INSTRUMENTATION_CODE:-1 is normal success; INSTRUMENTATION_RESULT markers are not failure; fail on negative per-test codes / "Process crashed" / shortMsg= / zero tests.
4. On-device (Nandan, vivo X300 Pro): NFC tap-fill on Add Card; bank item add/edit/detail incl. password-date behavior; CSV export into each target app he uses.
5. Fresh screenshot recordings will change content (6th vault category, To-another-app section, NFC hint row) — record mode regenerates; the strict gates only count files/cases.

### Standing boundaries (unchanged)
- FinFolio FULLY held. No public APK publish before validation gates. No key material/tokens/passwords in chat (PAT via vault write-file only). Signing: CI unsigned; throwaway emulator-job key is test-only; final identity 5C:8A:D6:E1 applied locally.
- Every CI run needs a fresh explicit user yes relayed by parent. Auto-backup NOT implemented; Drive backup blocked on the user's OAuth client work. No "production-ready" claims from compile+sign alone.
- Durability: commit+push within minutes of any edit; the box can wipe at any time.

### Worker recommendation
This worker's box survived the whole feature block without a wipe after the morning's three wipes; source work is fully pushed. A fresh worker is RECOMMENDED for the build/validation phase (clean box + fresh Gradle cache beats inheriting this box's thrash history), starting from step 1 above. All context needed is this file + docs/NEXT-BUILD-SCOPE.md + docs/csv-export-research.md + docs/nfc-auto-read-design.md.

## 2026-11-21 ~10:45 IST — fresh-worker validation block (HEAD c816c21)

Fresh 2GB sandbox, clean toolchain (Temurin 17.0.21, cmdline-tools, platform 35, build-tools 34). First real compile/test of the whole feature block:

- COMPILE FIX (`ccdc10a`): missing `androidx.compose.ui.Alignment` import in FormFresh.kt NFC hint row — first healthy compile caught it, as the handoff predicted minor compile fixes would.
- TEST CALL-SITE FIXES (`75d654b`): pre-existing UI tests were still written against the OLD signatures — HomeScreen missing onOpenBank/onAddBank at 5 call sites, CardEditScreenFresh called with the removed onNfcClick param at 3 sites. Updated; no production-code change.
- TEST-HARNESS FIXES (`c816c21`), found only because tests now EXECUTE:
  1. CsvExportTest parsed generated CSV with kotlin `.lines()`, which shreds RFC 4180 quoted multi-line fields — every failure trace led to that misuse, not the exporter. Added a quote-aware csvRecords() splitter; the generated Bitwarden CSV was dumped and verified byte-correct (exact case-sensitive header, quoted commas/quotes/newlines, CRLF record breaks) against the research doc.
  2. FreshScreenshotTest.pinnedLoginShowsOnHome used the merged semantics tree + waitForIdle; the pinned title resolves in the unmerged tree (house style elsewhere) and Room's async first emission needs waitUntil(5000) — same hardening pattern as run 44852174655's CompletionValidationTest fix.
- RESULT: `:app:testReleaseUnitTest -Pfinvault.recordScreenshots=true` = 78/78 executed, 0 failed, 0 skipped (the computed 67/76/78 gates now MEASURED at 78). 21 fresh_* PNGs recorded.
- PIXEL INSPECTION (this block): fresh_add_card (form intact; NFC hint row correctly ABSENT under Robolectric's null NfcAdapter — hint is null on no hardware by design), fresh_vault_landing (Banks sixth category renders, counts correct), fresh_home (six browse tiles incl. Banks, Pinned section present), fresh_settings_vault_data (page renders; "To another app" section is below the captured fold — presence compile-verified only).
- STILL IMPOSSIBLE LOCALLY: full-app R8 (`minifyReleaseWithR8`). Three attempts (1152m and 1400m heaps) die past ~90s — Gradle daemon JVM killed on a 2GB box; same failure mode as the morning's three box wipes. The packaging fix bced038 therefore remains mechanism-proven (runner POM + real-artifact dex scans + mini-repro R8 behavior) but NOT artifact-validated. The release-APK dex scan for `Landroidx/tracing/Trace;` and the 4 instrumented tests must ride the NEXT CI run (needs the user's fresh approval; none outstanding).
- Local gradle.properties was tweaked for the R8 attempt and REVERTED; repo pins unchanged.

## 2026-11-21 ~11:05 IST — run 44870091237 (user-approved single run, HEAD 6e8717f)

- Build job GREEN: 78/78 unit tests executed, 0 failed, 0 skipped (verified from the downloaded XMLs, artifact finvault-unit-test-reports); strict screenshot gate passed; all artifacts produced.
- Packaging fix bced038 VALIDATED at artifact level: definition-level dexdump scan of the run's actual APKs - Landroidx/tracing/Trace; DEFINED in app-release-unsigned.apk. (It is absent from the test dex; resolution works because the instrumentation classloader delegates to the app dex.)
- Emulator job FAILED but one step further than ever: runner started, cleared tracing, then died at NoClassDefFoundError Lkotlin/LazyKt; (androidx.test.platform.io.TestDirCalculator.onCreate path) - R8 stripped kotlin stdlib classes from the test APK. Zero instrumented tests executed; the portable-restore gate has STILL never run. Gate script correctly failed closed (no success marker).
- Root cause class: targeted keeps = one CI run per missing class. Fix committed AFTER the run (0d5de62): testProguardFiles(proguard-test.pro) with -dontshrink -dontoptimize for the androidTest APK only (never shipped; size irrelevant; all test-classpath references resolve). NOT build-validated - full-app R8 remains impossible on the 2GB sandbox; the next CI run is the check.
- Also after the run: 225b276 masks the net-banking password by default in the bank edit form (review found it rendered plaintext; FreshField secret=true, the card-PIN convention), local suite re-green.
- Candidate SHA for any next run: 0d5de62 (contains bank masking + test-APK dontshrink). A next dispatch needs a FRESH user approval; none is outstanding.
- On-device verification still pending: NFC tap-fill with a physical card, bank item flows, CSV import into the real target apps.

## 2026-11-21 ~11:20 IST — run 44871557422 (second approved run, HEAD c3217eb)

- Build job GREEN: 78/78 unit tests (XML-verified), screenshot gate, artifacts.
- Emulator job FAILED with the IDENTICAL crash: NoClassDefFoundError Lkotlin/LazyKt; at runner startup, zero tests executed. Root cause of the failed fix: R8 FULL MODE (default since AGP 8) IGNORES -dontshrink/-dontoptimize, so proguard-test.pro v1 changed nothing (test APK still ~689KB, LazyKt absent - dexdump-verified on the run's actual artifact).
- Corrected fix committed after the run: proguard-test.pro now uses the universal keep (-keep class ** { *; }) which full mode honors - the full-mode-safe equivalent of no-shrink for the never-shipped test APK. NOT build-validated locally (test-APK R8 depends on the app R8, which OOMs the 2GB sandbox). Next run is the check.
- Remote HEAD after this record: see git log. A third run needs a FRESH user approval; none outstanding.

## 2026-11-21 ~11:30 IST — R8 packaging audit + root-cause fix (app-side kotlin keeps), no CI run

Main asked for an authoritative audit before any further run: whether the LazyKt fix actually reaches R8, and separating observed evidence from hypothesis. Audited locally with a minimal AGP 8.6.0 reproduction project (testBuildType=release, minify on, androidx.test androidTest deps, same proguard setup shape). Results:

SETTLED (observed, artifact-level):
1. The two CI test APKs are MD5-identical, 871 classes, but their provenance is: run 44870091237 built 6e8717f, which had NO testProguardFiles at all (AGP default behavior, which itself injects a universal keep for the test APK - proven by the repro's merged config); run 44871557422 built c3217eb, which had -dontshrink -dontoptimize (0d5de62). The universal keep of ec29ce6 (v2) has NEVER run in CI; its evidence is reproduction-only. Byte-identical outputs across the default and -dontshrink configurations show the test-side knob changed nothing.
2. In the repro, the merged R8 config for the test APK (outputs/mapping/releaseAndroidTest/configuration.txt) PROVES testProguardFiles content is consumed: -dontshrink appears verbatim, and AGP additionally injects its own universal "-keep class * {*;} / -keep interface / -keep enum" for the test APK.
3. seeds.txt from that run: 594 KB of seeds (dontshrink active), junit (2277) and hamcrest (355) fully seeded, but ZERO kotlin.* and ZERO androidx.core.* classes. Keep rules cannot retain classes that are not program inputs.
4. Conclusion: AGP passes app-shared dependencies (kotlin-stdlib, kotlinx-coroutines, androidx.core) to the androidTest R8 task as LIBRARY inputs only; androidTest-only deps (junit, hamcrest, coroutines-when-not-an-app-dep) are program inputs. The test APK relies on the app dex for shared classes at runtime (instrumentation classloader delegation — the path already proven working for androidx.tracing in run 44870091237).
5. The "R8 full mode ignores -dontshrink" hypothesis is RETRACTED as the explanation here: in the repro, dontshrink demonstrably worked (everything on the program classpath was seeded). kotlin-stdlib was simply never on it. Two earlier records carried that wrong claim: my commit message in ec29ce6, and the header comment of proguard-test.pro v2 (corrected in this change). Additionally the ec29ce6 message mislabeled the run provenance (it implied run 44871557422 proved the full-mode claim; that run actually carried -dontshrink, and the universal keep has never been built by CI).

FIX (validated end-to-end in the same repro, committed in this change):
- App-side keeps in app/proguard-rules.pro: `-keep class kotlin.** { *; }` and `-keep class kotlinx.coroutines.** { *; }`.
- Validation: adding the kotlin keep to the repro's APP rules produced an app dex defining kotlin.LazyKt (1 hit) and 997 kotlin classes total. The coroutines keep pre-empts the identical failure mode for kotlinx.coroutines.runBlocking, which the androidTest sources import while app code never references it directly.
- The test-side proguard-test.pro (ec29ce6 v2) is left in place; harmless and consistent with AGP's own injected universal keep.

Caveat honestly stated: this proves the mechanism and the fix at packaging level. Only a CI emulator run can prove the 4 gated instrumented tests pass on the exact candidate SHA; residual risk of another app-shared class being referenced only by test code cannot be ruled out to zero, though kotlin.** + kotlinx.coroutines.** cover every kotlin/kotlinx import in the androidTest sources (audit: only kotlinx.coroutines.runBlocking besides androidx.test internals).

## 2026-11-21 ~11:55 IST — run 44873321459 (third approved run, HEAD 42448bf) FAILED at the strict unit-gate; contamination caused by this worker, corrected in this commit

Run record: https://github.com/nandan-thakur/finvault/actions/runs/44873321459, suite=full, bound SHA 42448bf2a288b0a00fab4815e0ec915473e431cf (API-verified). Dispatched under the user's 11:28:03 "Haa" relayed by main. Single run, no retry.

What happened (observed, from the run log):
- APK assembly SUCCEEDED (assembleDebug, assembleRelease, assembleReleaseAndroidTest, benchmark:assembleRelease all completed 05:59-06:12 UTC).
- Unit tests executed: 84 cases. The strict gate ("Verify exact screenshots and test counts") FAILED: expected exactly 78, got 84. All 21 fresh_* PNGs present. Job failed closed exactly as designed; instrumented-test job skipped; APK artifacts were never uploaded (no dex evidence from this run).

Root cause, with accountability: commit b06a595 was created with `git add -A` from the repo root and accidentally swept in the two LOCAL-ONLY pixel-validation harness files (ValidationShotsTest.kt, ValidationShotsTallTest.kt — 6 extra test cases) that the gate explicitly pins against (78 tests / 21 PNGs). Those files were never meant to be committed; the failure is this worker's process error, not a defect in the app, the R8 fix, or the gate. The user's third approval was consumed by this mistake.

Correction in this commit: both harness files removed from the tree (local copies preserved outside the repo for pixel work). The app-side kotlin.**/kotlinx.coroutines.** keeps (the b06a595 fix) and all docs corrections (42448bf) are unchanged and remain in the tree.

Validation state, honestly: the LazyKt packaging fix is proven ONLY at the local-repro level (AGP 8.6.0 mini-project: app dex defines LazyKt with the keep, absent without it). No CI run has yet produced an APK containing the fix, and zero instrumented tests have ever executed. Any further CI run requires a fresh per-run user approval; none is outstanding.

## 2026-11-21 ~12:10 IST — pre-run hardening (flake fix + evidence preservation), locally measured 6/6 green

Scope: two infrastructure hardenings approved by main before consuming a run from the user's 11:59:15 two-run allowance.

1. CompletionValidationTest.timeoutAndBackgroundHide: the only test not using a settle-wait before clicking "Reveal card details"; it flaked 2/2 in local full-suite runs (AssertionError at old line 177: node present only in the unmerged semantics tree mid-composition). Fixed with the c816c21 pattern (waitUntil + useUnmergedTree finder) at both click sites in this test. All secret-hide assertions unchanged (123 visible after reveal; hidden after 30.1s clock advance; hidden after ON_PAUSE) - nothing weakened. Measurement after fix: 3 consecutive full-suite record-mode reruns green (78/0/0/0, 21 fresh PNGs) + 3 consecutive isolated class reruns green, versus 2/2 full-suite failures before. The identical pre-fix tree passed CI twice, so this is belt-and-braces for the approval-funded runs.
2. build.yml: if: always() added to the four evidence upload steps (screenshots, debug APK, release APK, androidTest APK) so a future strict-gate failure can no longer destroy the APK dex evidence (exactly what happened in run 44873321459). Gate strictness unchanged; uploads are evidence, not pass criteria.

## 2026-11-21 ~12:35 IST — run 44876454925 (allowance run 1 of 2, HEAD 00ab204): LazyKt fix artifact-validated, instrumentation executed, one layer deeper failure; final-run fix committed here

Run record: https://github.com/nandan-thakur/finvault/actions/runs/44876454925 (bound SHA 00ab204, API-verified; user's 11:59:15 two-run allowance, 1 of 2 consumed).

Observed (artifacts downloaded, dexdump-verified):
- Build job GREEN: unit XMLs 78/0/0/0 (flake fix held in CI), strict gate passed, ALL artifacts uploaded (the if:always() hardening worked).
- LAZYKT FIX VALIDATED on the real app: Lkotlin/LazyKt; DEFINED in app-release-unsigned.apk, absent from the test APK - exactly the designed delegation mechanism.
- Instrumentation STARTED for the first time ever: runner reported numtests=4 and began CoreRuntimeTest.
- First test failed at CoreRuntimeTest.kt:36 with NoSuchFieldError INSTANCE on obfuscated B2.n (= BackupCrypto): R8 full mode staticized the object's methods and removed INSTANCE; -applymapping renames cannot carry that transform into the test APK, so the test's reference dangled. Remaining 3 tests aborted with the run.

Fix in this commit (final run 2 of 2): -keep,allowobfuscation class app.finman.** { *; } app-side. Audited surface: both androidTest files import only app.finman.** plus already-kept kotlin/kotlinx/androidx.test/junit classes, so this closes the entire cross-dex reference surface; names stay obfuscated consistently via applymapping; shrinking/shape-changing optimizations are pinned off for app classes (recorded size trade-off). Rule syntax validated in the local AGP 8.6.0 repro (R8 accepted, build green).

Consumed allowance: 2 of 2 after the next dispatch. No further runs exist beyond it without a new explicit user approval.

## 2026-11-21 ~13:00 IST — run 44878369357 (final allowance run 2 of 2, HEAD eb8fec6): 3 of 4 named instrumented tests PASS; the gate caught a REAL app defect

Run record: https://github.com/nandan-thakur/finvault/actions/runs/44878369357 (bound SHA eb8fec6, API-verified; allowance 2 of 2 consumed, ZERO runs remain).

Per-test outcomes, verbatim from the run log (the parent-set gate: INSTRUMENTATION_STATUS_CODE:0 each):
- CoreRuntimeTest.backupCrypto_roundTrip_and_wrongPassphraseRejected: STATUS_CODE 0 (PASS) - BouncyCastle Argon2id + AES-GCM roundtrip + wrong-passphrase rejection work under full minification.
- CoreRuntimeTest.database_insertAndReadBack_syntheticRow: STATUS_CODE 0 (PASS) - Room + SQLCipher work under minification.
- CoreRuntimeTest.fileVault_encryptDecryptRoundTrip: STATUS_CODE 0 (PASS).
- PortableBackupInstrumentedTest.freshKeyRestore_recoversCardAndDocumentContent: STATUS_CODE -2 (FAIL) - SQLiteException "unable to open database: /data/user/0/app.finman/cache/fmb2_export/vault-plain.db" at the ATTACH in SqlCipherRekeyer.exportPlain.

Also observed: build job green (CI unit XMLs 78/0/0/0), LazyKt still defined in the app dex, aapt on the run's real APK: versionCode 6 / versionName 0.3.3 (upgrade-compatible with shipped code 5), all artifacts uploaded.

Diagnosis: NOT an R8/packaging issue - a genuine app defect the gate exists to catch. exportPlain opens the source DB with OPEN_READWRITE only; the ATTACHed plaintext target inherits the connection's open flags, and without SQLITE_OPEN_CREATE the ATTACH of a not-yet-existing file fails. This path NEVER executed before anywhere: unit tests (BackupContainerTest) inject FakeRekeyer, so the real SQLCipher rekey ran for the first time on this emulator. The sibling import path (importPlainToLocalKey) already passes CREATE_IF_NECESSARY.

Fix in this commit: exportPlain now opens with OPEN_READWRITE or CREATE_IF_NECESSARY. Honest status: UNVERIFIED - SQLCipher native is unavailable to local JVM tests and this sandbox has no emulator, so only another CI emulator run can prove it. The other three named tests plus the LazyKt/staticization packaging layer are now all artifact/runtime-proven; this single ATTACH-flags defect is the only known blocker between the candidate and a fully green gate.

No runs remain in the user's 11:59:15 allowance. A verification run for this fix needs a fresh explicit user approval.

## 2026-11-21 ~14:35 IST — GATE FULLY GREEN: run 44886497877 (a0c08d9), 4/4 named instrumented tests PASS; signed v0.3.3 candidate staged on private draft release

Run record: https://github.com/nandan-thakur/finvault/actions/runs/44886497877 (bound SHA a0c08d9e39e862f1bdd56555a76a48d1437959f7, API-verified; user's 2:16:52 "Yes kar lo" single verification run).

Per-test outcomes, verbatim from the run log:
- CoreRuntimeTest.backupCrypto_roundTrip_and_wrongPassphraseRejected: INSTRUMENTATION_STATUS_CODE: 0
- CoreRuntimeTest.database_insertAndReadBack_syntheticRow: INSTRUMENTATION_STATUS_CODE: 0
- CoreRuntimeTest.fileVault_encryptDecryptRoundTrip: INSTRUMENTATION_STATUS_CODE: 0
- PortableBackupInstrumentedTest.freshKeyRestore_recoversCardAndDocumentContent: INSTRUMENTATION_STATUS_CODE: 0 (export flags fix verified; the full cross-key restore path - stageImport, re-key to fresh device key, commitRestore, per-field bank/card/login assertions - executed green end to end)
- Runner summary: OK (4 tests). Build job green: unit 78/0/0/0, strict screenshot gate, all artifacts.

Signed candidate (private, no public publication):
- Source: this run's finvault-release-apk artifact (unsigned CI APK, sha256 4ef429658b7b0357a67c3d66305e93d00fcdcc0753785bd26cf9c06d33589e50).
- Signed locally with the fixed release identity; apksigner full certificate SHA-256: 5c8ad6e1ea6951e276b2ec1f2dc2ad7f59e08845a98155aba4064f86ee03bb17 - FULL 64-hex match with the shipped v0.3.2 candidate (extracted from its actual APK), in-place upgrade compatible.
- aapt on the signed APK: versionCode 6 / versionName 0.3.3 (> shipped code 5; no uninstall or data clear needed).
- Signed APK sha256: c0d4caad479fafcd9a11de90b05b27b5b685e0fc0885b8147d9c34e6ba24d220 (26,912,889 bytes).
- Location: PRIVATE draft release v0.3.3-candidate in this repository. Upload hash-verified by re-download (sha256 identical, cert digest re-verified on the downloaded copy).

Still not done (unchanged honest limits): NFC auto-read needs a physical card (untestable in emulator); CSV import acceptance is doc-grounded only; Drive backup remains the known unconfigured gap; on-device smoke on the user's vivo X300 Pro belongs to delivery.

## 2026-11-21 ~14:55 IST — user device feedback (relayed by main from the user's voice note, wamid ...Rjk5RkEA, transcript pending at record time)

User-confirmed on his vivo X300 Pro against the v0.3.3 signed candidate (installed in place over v0.3.2, no uninstall/data clear):
- In-place update installs and works with existing data.
- Physical-card NFC auto-read works (the Add Card auto-reader path; first physical-card evidence).
- CSV import INTO FinVault from a NordPass export works.

Explicitly NOT established by this feedback:
- Manual encrypted backup/restore on the device (asked, answer pending at record time).
- The reverse CSV direction: FinVault's per-vendor CSV exports importing into Bitwarden/LastPass/NordPass/Dashlane/1Password (still doc-grounded only).
- Automatic periodic backup (unimplemented) and Drive backup (unconfigured) remain as previously recorded.


## Expanded batch status (21 Nov 2026, v0.3.4 / versionCode 7, branch wip-backup-v2)

SOURCE: document categories + person (DB v14), home counts on non-empty tiles, documents By category / By person lists with counts, edit details, one "Export vault data" action (CSV data only, or ZIP of CSV + files; both import back), selected-folder automatic encrypted backup in Security settings (recovery key shown once and stored only after the user confirms; daily/weekly "around" a time; Back up now; last success and last failure shown separately). The feature only creates backups and never deletes any file. Same-minute names get -2, -3 so nothing is overwritten.

MEASURED LOCALLY (debug variant, Robolectric, bounded 2GB box): 93 unit tests, 0 failures; 26 fresh_* PNGs. Release-variant unit run, R8 and CI have NOT been run for this batch.

NOT VERIFIED (needs the instrumented gate / a device):
- Real Keystore round trip, recovery-key restore on fresh keys, and person/category cross-key restore are written in PortableBackupInstrumentedTest (compiled, not run).
- Unit tests of the auto-backup worker use a test-only wrap-key seam; they are not Keystore proof.
- SAF folder permission persistence and revocation on a real device.
- Add/edit document dialog window pixels (only the inline fields were captured).
- Final signing and cert comparison against the delivered v0.3.3 candidate.

Local build recipe for a 2GB box: Gradle --no-daemon, in-process Kotlin; compile with -Xmx900m / metaspace 640m, tests with -Xmx448m / metaspace 256m and -Pfinvault.boundedTests=true.

## 2026-11-21 evening — v0.3.4 device-feedback batch (branch wip-backup-v2)

CI evidence for the earlier tip 64964de (run 44908831504, user-granted run 2 of 2): build job green with 93 unit cases; emulator job "OK (6 tests)". Signed v0.3.4 (versionCode 7) built from that run's release artifact, full cert SHA-256 identical to v0.3.3, uploaded as a second asset on the private draft release. Both CI grants are consumed.

Source after the user's phone feedback (NOT in any CI run, NOT on a device):
- Card: one Show/Hide for number, CVV and PIN; reveal and copy no longer re-prompt for fingerprint/screen lock (app lock unchanged); the "Number and CVV start hidden" pill removed; a blank CVV shows "Not saved".
- Documents: By category / By person show a list of names with document counts; tapping opens that group's documents.
- Secure notes: one title, several parts stored in the existing body column (NoteBlocks); each part has its own Copy; no title copy. ZIP/CSV export carries a new last column note_parts so FinVault re-import keeps the parts; body stays flattened for other apps.
- Card network logos: bundled PNG renders of Wikimedia Commons SVGs (see docs/NETWORK-LOGOS.md for sources and the trademark caveat).
- NordPass CSV import: strips a UTF-8 BOM and accepts more expiry shapes. The CVV the user reported missing is NOT explained: the importer maps the cvc column correctly on synthetic rows; whether the user's file had a blank cvc is unconfirmed.

Local measurement (Robolectric, bounded): see the latest checkpoint; gate in build.yml expects 107 cases and 34 fresh_* PNGs.

Still unverified: all of the above on a phone and in CI/emulator, R8 build of this tip, add/edit document dialog window pixels, SAF folder behaviour, signed candidate for this tip (version bumped to 8 / 0.3.5 in source).


## 2026-11-22 morning, v0.3.7 / code10 widget visual revision

Source candidate only, not merged or published. Earlier v0.3.6 passed CI44937498721
(126 JVM, 38 required PNGs, 9 Android tests) and remains a separate private draft asset.

- Reference-shaped compact shortcut strip: three56dp square targets, first circular,
 20dp icon containers,196x72dp outer strip. No brand title, text labels or gear on widget.
 Accessibility labels and the existing action routing are preserved.
- Default3x1 allocation. The fixed visible strip does not stretch in an older tall host;
 launchers can retain old grid space, requiring resize or remove/re-add of the widget only.
- Settings > Home-screen widgets lists each placed widget and opens its existing editor.
 No launcher-specific edit menu is required. Each instance retains its selected actions.
- Local release widget/navigation tests pass with recorded pixels, including actual
 72dp and retained180dp host bounds, per-instance selection and empty state.
- Full candidate gate is now129JVM cases,40 required PNGs and10 Android tests.
 Minified build and Android runtime of this revision remain pending until a new green run.


Morning validation44974260805 at beff298: build/JVM129 and PNG40 passed;
first9 Android tests passed. The10th failed in its @Before reset, before its
Activity launch or Settings navigation: logcat shows the test thread closing
SQLCipher while an earlier canceled UI query still drained. UI test setup now
clears synthetic rows using the live Room instance, without closing/deleting
the database between ActivityScenario cases. No production crypto/DB behavior
changed for this correction. The new Settings route still needs Android proof.


## v0.3.8 / code11 responsive sizing revision,22Nov morning

Phone feedback on v0.3.7 established that its fixed196dp content stayed too
small inside both narrow and enlarged launcher allocations. Replaced fixed
geometry with size-aware local artwork and real accessible click targets.
Android12+ exact size lists and resize callbacks rebuild the rendered size;
missing-list/pre12 launchers use portrait/landscape size-range fallback.
Default4x1, horizontal resizing. Tiles/icons scale together, preserving the
circular first face and square other faces. Short/wide bounds distribute the
faces across full width without stretching. A retained oversized tall grid
allocation can still reserve vertical space; the app cannot reclaim launcher
cells by drawing differently. No route or vault-auth change.

Locally15 release UI/widget/navigation tests pass with recording; source for
Android tests compiles. Screenshots cover216x81,280x88,374x81 and374x188 bounds.
Resize-callback exact-size and range-fallback paths tested in Robolectric.
Full gate now131JVM,41requiredPNG,11Android. Minified/runtime validation of
this revision passed in run44981418285 on ce2e2135c84f785599a35c00a646709125532202:
131 JVM tests (zero failures/errors/skips), all41 required PNGs,11 release
Android cases including PIN/routing/settings and resize-callback rendering.
Earlier run44979512383 had three initial accessibility-text timeouts. Early
accessibility setup plus failure diagnostics were added only to tests; no
production auth change. Timing is a hypothesis, not a proven root cause.

Signed candidate: finvault-v0.3.8-responsive-widgets-signed.apk,27,622,997 bytes.
SHA256 da5dd19b0795f0777dcd960260af99f30b77d205e03010b873f93a438596de79.
Verified package app.finman, versionCode11, versionName0.3.8 and original
release certificate5c8ad6e1ea6951e276b2ec1f2dc2ad7f59e08845a98155aba4064f86ee03bb17.
Private draft asset777798686 was downloaded again and hash-matched. All five
older draft assets retained. Actual vivo launcher sizing/upgrade acceptance
remains for device testing; emulator callback test binds no launcher host.
Four of the latest max-five approved dispatches consumed, one remains unused.
No main merge or final release publication.


## Main merge requested,22Nov09:41 IST

User explicitly requested merging the v0.3.8 candidate to main before their
device testing. Fast-forward main from e83e263; app code remains exactly the
ce2e213 source validated in green run44981418285. Subsequent changes are docs
only. Private draft/signing identity unchanged, no extra Actions dispatch and
no final release publication. Phone acceptance remains pending.
