# FinVault pending work

Updated 22 November 2026. Main remains v0.3.8 / versionCode 11. The v0.3.9 /
versionCode 12 hardening candidate is separate and not device-accepted.

## Current hardening candidate

- Full validation run44995387685 passed on app source
  7dbb7add463fc84c33bcae95c85987e9c29725dd. Actual artifacts independently
  verified:154 release JVM cases with zero failures/errors/skips,44 required
  PNGs and16 exact Android runtime completions. Nine verifier fixtures and
  ten host shell-wrapper fixtures also pass locally.
- Native coverage includes SQLCipher snapshot export with visible Room UI,
  paired restore/PIN return, staged legacy same-installation validation,
  autofill consent Dataset results, PIN-confirmed save and widget routing.
- Run1 passed build/JVM gates but a launcher ANR blocked seven UI cases.
  Runtime-only run2 passed14/16 and exposed late approval-handle retirement.
  The app now consumes the handle before returning its Dataset result;
  run3 passed the unchanged native assertions.
- Three of five manual Actions runs consumed. Two remain. No automatic CI
  triggers, merge, release publication or audience change.
- Signed candidate preserves app.finman and the existing release certificate.
  Test signed in-place upgrade without uninstall on the phone, then actual
  Chrome/native-app/IME fill/save/refill, real documents/backup and vivo
  widget add/configure/resize. These are acceptance checks, not emulator claims.
- Device acceptance before merge. Settings > Home-screen widgets remains
  the customization route. Preserve intentional unlocked-session no-repeat-auth.

## Follow-up hardening and product work

Local follow-up branch `feat/import-safety-followup` is separate from the frozen
v0.3.9 candidate. Streaming picked-file parsing, heap-aware CSV/JSON text budgets,
password-manager ZIP limits, nested BOM, encrypted generic-document cache staging
and journal-owned import rollback/recovery pass199 local JVM cases and45 required
PNG checks. Nine verifier and ten shell-wrapper fixtures pass. Android-test sources
compile with20 native cases; four new staging cases have not executed yet. No new
CI or signed follow-up candidate. See docs/IMPORT-STAGING.md. Owner-link roundtrip,
missing-document diagnosis and retention policy remain open.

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
