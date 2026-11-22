# FinVault pending work

Updated 22 November 2026. Main remains v0.3.8 / versionCode 11. The v0.3.9 /
versionCode 12 hardening candidate is separate and not device-accepted.

## Current hardening candidate

- Run full minified Android validation after local preflight: 154 release JVM
  cases, 44 required PNGs, nine verifier fixtures and ten shell-wrapper cases pass.
  Runtime-only run44994718645 reached all screens:14/16 passed, including live-UI
  restore/PIN return. Two cases found that approved payloads were retired only at
  Activity destruction. Consume at confirmation, then rerun the unchanged assertions.
- Verify SQLCipher snapshot export with visible Room UI, paired restore/PIN return,
  legacy same-installation validation, native autofill consent results and save UI.
- Test actual Chrome/native-app/IME autofill and save/refill on the phone, plus
  widget add/configure/resize and signed in-place upgrade. Never require uninstall.
- Five manual Actions runs approved for this batch, including retries. Two consumed:
  run44992915835 passed build/JVM gates but launcher ANR blocked seven UI cases;
  runtime-only run44994718645 passed14/16 and found approval-handle retirement timing.
  The fix and154-case local regression are green; a fresh full build is next.
- Device acceptance before merge. No automatic release publication or audience change.

## Follow-up hardening and product work

- Add non-destructive missing-document diagnosis/relink/restore flow. Do not make
  an incomplete backup look complete by silently skipping files.
- Bound picked import inputs before whole-file allocation, including password-manager
  ZIP expansion, and cover BOM-bearing nested exports.
- Preserve document owner links in generic roundtrip; offer explicit dangling-link
  repair. No cascade deletion or recovery-copy removal without an agreed policy.
- Generic import process death can still leave unused encrypted blobs. Add a durable
  journal and safe cleanup that never deletes referenced documents.
- Consider verified package/site association beyond explicit local autofill consent.
  Package/title matching is only a suggestion heuristic.
- Measure R8 keep-rule and list performance before changing behavior.
- Reproduce pinned-list staleness before changing reactive state.
- Optional Drive OAuth setup and real SAF folder/scheduled-backup phone checks.
- Public distribution / Play Store remains undecided. Keep repository and drafts private.
