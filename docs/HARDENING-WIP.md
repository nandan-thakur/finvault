# Hardening checkpoint, 22 November 2026

Separate branch, not merged or device-accepted. Main remains v0.3.8/code11.

## Validated candidate

- App source:7dbb7add463fc84c33bcae95c85987e9c29725dd.
- Full minified validation run44995387685 passed. Actual reports independently
  verified154 release JVM cases with zero failures/errors/skips,44 required PNGs
  and16 exact Android runtime completions. Nine host gate fixtures and ten shell
  wrapper fixtures also pass locally.
- Real native coverage includes SQLCipher/Keystore backup, visible-UI snapshot
  export, fresh-key and staged legacy restore, live-UI restore/PIN return,
  autofill consent Dataset results, PIN-confirmed save and widget routing.
- Consent at normal/1.3x font, restore maintenance and widget-settings pixels
  inspected. No visible clipped controls or unreadable text.
- Signed APK:FinVault-v0.3.9-hardening-candidate.apk, app.finman,0.3.9/code12,
  minSdk29/target34,27,692,629 bytes. Signature and alignment verify. All original
  APK entries match the validated unsigned CI artifact byte for byte.
- Certificate SHA256, matching the actual v0.3.8 candidate:
  5c8ad6e1ea6951e276b2ec1f2dc2ad7f59e08845a98155aba4064f86ee03bb17.
- APK SHA256:e8970e7f3c614573cc9639a852010b55279f5a5cd8ac9c6435e8674e54443453.
- Private draft asset778222258 uploaded, downloaded back and hash-verified.
  Existing six assets retained; release remains draft and repository private.
- Three of five manual Actions runs consumed. Two remain. No automatic CI,
  main merge, release publication or audience change.

CI:https://github.com/nandan-thakur/finvault/actions/runs/44995387685

Private draft:https://github.com/nandan-thakur/finvault/releases/tag/untagged-4a0d5c3b744678b2e70b

Candidate:https://github.com/nandan-thakur/finvault/releases/download/untagged-4a0d5c3b744678b2e70b/FinVault-v0.3.9-hardening-candidate.apk

## Changes

- Serialize backup/export/restore work, isolate staging and snapshot without
  closing live Room during export.
- Stage and validate legacy FMB1 with current key/schema and referenced documents
  before paired journaled swap. Original-installation compatibility retained.
- Restore maintenance disposes UI, drains tracked Room work and returns through PIN.
- Per-item autofill consent binds package, current signer and reported exact host.
  This is explicit local consent, not verified website ownership or Digital Asset Links.
- Datasets withhold values before consent. Confirmation consumes the handle before
  returning the native Dataset. Save handoffs use one-use in-memory tokens with
  origin/restore-epoch checks and exact update-approval validation.
- In-batch import dedupe, generic CSV BOM and failed decrypted-cache cleanup.
- Shared test/screenshot contract and exact instrumentation completion gate.
- Merchant card use, existing widgets and unlocked-session no-repeat-auth preserved.

## Still required

- Phone acceptance: signed in-place upgrade without uninstall, Chrome/native-app/IME
  fill/save/refill, real documents/backup, vivo widget add/configure/resize.
- Continue local important follow-ups without changing this frozen candidate:
  bounded whole-file/ZIP import allocation and nested BOM, missing-document
  diagnosis/relink/restore, generic roundtrip owner-link preservation, explicit
  dangling-link repair and durable process-death orphan cleanup.
- Recovery-copy retention/deletion needs an explicit non-destructive policy decision.
  No referenced documents or safety copies are silently discarded.
- Broader background Room/document lifecycle and OEM execution remain checks.
  Query draining is not a proof of all possible concurrency behavior.
- A candidate handoff does not complete the remaining hardening outcome.
