# Non-destructive document checks and explicit repair

Follow-up version: 0.3.10 (code 13). The delivered 0.3.9 candidate stays frozen.
No main merge, release publication, old-file deletion or support retirement is part
of this checkpoint.

## User-visible behavior

Settings > Vault & data > Document checks runs an on-demand check for missing or
invalid file references and unavailable card/login/ID links. It lists affected
entries and opens the same repair controls as document detail. Checking alone
never repairs or deletes anything. Existing backup/import/export controls remain
reachable by scrolling.

A missing file can be replaced only after choosing a source and confirming the
replacement. Document ID, name, category, person, creation time and raw owner
reference stay unchanged. The encrypted file reference, actual size and known
MIME type change together. Unknown MIME preserves the old type. The selected
source is never deleted. An existing or reappearing old file is never replaced.

An unavailable link can be removed with explicit standalone confirmation, or
changed to an explicitly selected current owner. The exact document and chosen
owner are checked again inside the write transaction. If the previously missing
owner reappears, repair stops and asks for a recheck. Choices that have the same
visible label and masked description are excluded, even if their hidden secrets
differ. No reveal/copy re-authentication behavior changes.

Unreferenced encrypted files are counted, not deleted or classified as safe to
delete. They may include recovery or unfinished-operation data. These checks do
not test decryption integrity. They are a point-in-time check, with a Recheck
control, not a storage-health guarantee.

## Data safety

Replacement shares the guarded, cancellable, journaled add-document write path.
A source, encryption, DB, stale-row or restore-epoch failure rolls back only the
new operation's unreferenced encrypted file. Historical files, recovery copies,
other document rows and unrelated files are retained. Full backups still fail
closed on missing document content instead of silently omitting it.

Inventory snapshots document rows and type-scoped owner IDs in one Room
transaction under the existing backup/restore guard. No schema migration or
backup-format change is introduced. Storage is opened only when checks are
requested or a checked document is selected, not merely by opening settings.

## Verified locally

- 284 release JVM tests, zero failures, errors or skipped cases.
- 53 required PNGs, including missing-file diagnosis, replacement and standalone
  confirmations, relink selection, and the affected-document index.
- Actual 360x800 settings, diagnosis, replacement, relink and index pixels, plus
  the standalone confirmation, inspected for readable text and controls.
- Nine verifier fixtures and ten real-shell wrapper fixtures pass.
- Production, unit and all 28 Android instrumentation test sources compile.
- Twenty-seven repair/inventory service tests and ten repair/settings UI tests
  cover read-only diagnosis, source retention, stale data, cancellation,
  reappearing files/owners, masked-choice ambiguity and explicit confirmation.

## Native validation and signed private candidate

Full manual run45005226565 passed on exact app source
748482361cf4a4bf35b3e43af027f4d69072c63b. Downloaded CI unit XML independently
passed284 cases with no failures/errors/skips; all53 required PNGs were present.
The actual runtime log independently passed all28 exact expected completions,
including the12 follow-up cases. The run used the minified release APK on API34
with synthetic data, not a user's vault. Actual CI index/relink/import-warning/
widget pixels were inspected in addition to local UI evidence.

The signed private candidate is FinVault-v0.3.10-hardening-candidate.apk,
27,594,325 bytes, app.finman/code13. SHA-256:

d1c4e8426353e5e995f17ad25877f29c7062f01aec96248a09d734237d8e56a2

Release certificate SHA-256 matches the prior delivered build:

5c8ad6e1ea6951e276b2ec1f2dc2ad7f59e08845a98155aba4064f86ee03bb17

All603 non-META-INF APK entries match the original CI release artifact after
alignment/signing. Alignment and signature verification pass. The private draft
asset was downloaded back and its complete size/hash rechecked. Old assets,
including v0.3.9, remain unchanged. No main merge or release publication occurred.

CI: https://github.com/nandan-thakur/finvault/actions/runs/45005226565

Phone/OEM acceptance, real provider/SAF/IME behavior and physical-device upgrade
remain separate checks. Synthetic tests are not a blanket security certification
or power-loss proof. Four of seven approved Actions runs are consumed; three
remain. No retention/deletion policy has been chosen. Preserving historical
recovery copies remains the default; no user decision is needed to keep them.
