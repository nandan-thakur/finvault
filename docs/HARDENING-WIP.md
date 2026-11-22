# Hardening checkpoint, 22 November 2026

Local branch only. Not a release candidate and not merged.

## Verified locally
- Release production, unit-test and Android-test sources compile.
- 152 release JVM cases, zero failures, errors or skipped cases.
- Shared gate verifies 44 required screenshot PNGs.
- Nine host-only gate fixtures pass, including skipped/missing/duplicate/crashed completion rejection.
- Autofill confirmation at normal and 1.3x font scale and restore maintenance rendered and inspected.

## Changes
- Serialize backup/export/restore work, isolate staging and snapshot without closing live Room during export.
- Stage and validate legacy FMB1 with current key/schema and referenced documents before paired journaled swap.
- Restore maintenance disposes UI, waits for tracked Room work, then returns through locked vault.
- Per-item autofill consent binds app package, current signer and reported exact host. This is explicit local consent, not verified website ownership or Digital Asset Links.
- Autofill datasets withhold values before consent. Save handoffs use one-use in-memory tokens, origin and restore-epoch validation.
- In-batch import dedupe, generic CSV BOM and failed decrypted-cache cleanup.
- Shared test/screenshot contract and exact instrumentation completion gate.

## Required before candidate delivery
- Execute minified native SQLCipher snapshot/legacy/live-UI restore tests. Source compilation and JVM mocks do not prove these paths.
- Add/execute native autofill approval and save/refill coverage; check actual requester visibility on Android and auth-result handling.
- Review remaining lifetime races and all background Room/document consumers. Query draining is not a broad concurrency proof.
- Check original shell harness and fixtures after replacing instrumentation verifier.
- Finish bounded import inputs and non-destructive missing-document repair if included in this batch. Owner linkage/repair and retention policy remain unresolved. No documents are silently dropped.
- Assign next version only when candidate scope and runtime evidence are ready. Preserve signing identity and private audience.

Five additional manual Actions runs were approved at 11:28 IST for this batch. Zero consumed at this checkpoint. Ask again after a failed run before another attempt. No merge or publication permission.
