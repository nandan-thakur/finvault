# FinVault pending work

Updated 22 November 2026. Main remains v0.3.8 / versionCode 11. The v0.3.9 /
versionCode 12 hardening candidate is separate and not device-accepted.

## Current hardening candidate

- Run full minified Android validation after local preflight: 153 release JVM
  cases, 44 required PNGs, nine verifier fixtures and ten shell-wrapper cases pass.
  Sixteen native tests compile but have not yet executed for this candidate.
- Verify SQLCipher snapshot export with visible Room UI, paired restore/PIN return,
  legacy same-installation validation, native autofill consent results and save UI.
- Test actual Chrome/native-app/IME autofill and save/refill on the phone, plus
  widget add/configure/resize and signed in-place upgrade. Never require uninstall.
- Five new manual Actions runs approved at 11:28 IST for this batch; none consumed
  at the original source checkpoint. Run44992915835 used one: build/unit gates
  passed; a launcher ANR blocked7 UI cases. Nine native cases passed. The user
  clarified at12:07 IST that the five-run budget includes retries, without
  repeated permission asks.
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
