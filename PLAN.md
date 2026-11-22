# FinVault pending work

Updated 22 November 2026. Main: v0.3.8 / versionCode 11, merged on user request.
Widgets + review safety fixes are awaiting user device testing, not device-accepted.

## Current candidate, awaiting device acceptance

- Full minified gate passed in run44981418285 on ce2e213:131 JVM tests,
  all41 required PNGs and11 Android cases. Signed v0.3.8 is in the existing
  private draft, original certificate verified, older candidates retained.
- One further dispatch remains under the latest max-five approval. Do not
  start an extra run without a concrete need; no automatic runs/retries.
- Check actual launcher add/configure/reconfigure/cancel and resizing on vivo.
- Verify in-place signed upgrade using the existing certificate; do not uninstall.
- User device acceptance before any merge to main. No automatic release publication.

## Follow-up hardening and product work

- Generic import catches failures and rolls back rows/removes newly returned blobs;
  abrupt process death can still leave unused encrypted blobs. Add a durable import
  journal and safe unreferenced-file cleanup, never delete referenced documents.
- Native-app autofill matching is still heuristic. Add verified package/site association
  rather than treating title/package-name tokens as identity evidence.
- Legacy FMB1 restore still uses its older DB-only path and installation-bound keys.
  Prefer fresh FMB2 backups; qualify legacy recovery and failure-path tests.
- PIN cooldown is persisted, but is an app-level gate, not a hardware-enforced retry
  counter. System clock manipulation/root-level access is outside this protection.
- Reproduce pinned-list staleness before changing reactive state.
- Measure R8 keep-rule size/optimization trade-offs before narrowing library rules.
- Optional Drive OAuth setup and real SAF folder/auto-backup device checks.
- Public distribution / Play Store remains undecided. Keep repository and drafts private.
