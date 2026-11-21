# FinVault pending work

Updated 21 November 2026. Current accepted main: v0.3.5 / versionCode 8.
Feature branch: widgets + review safety fixes, v0.3.6 / versionCode 9.

## Current iteration, not ready for delivery

- Complete minified release compilation and release-variant tests.
- Run the real Android SQLCipher/Room schema probe, cross-key backup tests,
  and cold/locked/warm widget-to-unlock routing tests. No Actions run is authorized.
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
