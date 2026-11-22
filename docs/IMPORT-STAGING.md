# Generic import staging, local follow-up

Status: v0.3.10 follow-up, separate from the frozen v0.3.9 candidate. Full
CI/native validation passed; phone acceptance remains. See DOCUMENT-REPAIR.md.

## Memory and preview ownership

The picker no longer first copies a complete ZIP into a byte array. CSV/JSON
text has a heap-aware budget that leaves room for decoded strings, rows and the
open vault. Password-manager archives count actual compressed bytes, expanded
bytes, retained metadata and entries. Ignored attachments are scanned without
being retained. Duplicate metadata is rejected, and nested CSV/JSON BOM works.

Generic ZIP document limits remain512MiB per document and2GiB total. The picker
stages document streams in a private cache namespace, not in live vault_docs.
This avoids retaining every document as a ByteArray. The old in-memory reader
remains only as a small parser-fixture seam.

Each preview gets separate random AES-256 and HMAC-SHA256 keys held only in
memory. Staging uses AES-CTR plus encrypt-then-MAC over the complete header and
ciphertext. Reading verifies the complete MAC and exact length before returning
a decrypting stream. This keeps processing bounded even on providers that buffer
GCM plaintext until verification. Staging is not a new portable backup format;
its keys are never persisted. Cancel, screen disposal, parse failure and failed
confirmation close the preview. Startup removes only abandoned directories in
this staging namespace. The original picked export is never deleted.

## Commit and interrupted-import recovery

Confirmation checks the vault restore epoch. File encryption and a synchronous
Room transaction run on one IO thread under the existing backup/restore guard.
No reentrant lock is held across a suspending Room transaction. DAO blocking
inserts are used only in this guarded synchronous import path.

Before creating live files, a synced journal records a batch-specific reserved
name prefix, checked against existing blob names and DB references. All files
listed there are new files belonging to that import. After encryption and the
single Room commit, the journal is removed. A caught failure rolls back rows
and removes only the new unreferenced files. A leftover journal is read when the
live Room database opens and before a SQLCipher backup snapshot. Recovery checks
current DB references before deleting anything. Referenced files, unrelated
blobs and restore safety copies are retained. Invalid markers or failed cleanup
are kept with a warning; a backup/import does not claim success through that
warning. Preview-stage files never enter backups.

This cleanup covers journal-owned files from new imports. It does not guess
ownership of historical untracked orphan blobs or choose a recovery-copy
retention/deletion policy. Those remain separate diagnosis/policy work.

## Evidence at the staging checkpoint (59a2387)

- Full local release JVM suite:199 cases, zero failures/errors/skips.
- 45 required PNGs, nine verifier fixtures and ten wrapper fixtures pass.
- Production/unit/Android-test sources compile. Native suite now has20 exact
  cases, including four new import-staging cases. Those four are not executed yet.
- Tests include20MiB bounded reads, tampered/truncated encrypted-stage rejection,
  cancellation/disposal, original-export preservation, DB/file failure rollback,
  journal ownership/reference checks and stale restore-epoch rejection.
- Actual preview pixels inspected: complete text, Cancel and Import controls.
- No new Actions run, signed follow-up APK, main merge or publication yet.
- Frozen v0.3.9 app source remains7dbb7add463fc84c33bcae95c85987e9c29725dd.

Owner-link preservation, journaled picker saves, non-destructive missing-file/
unavailable-link repair and historical unreferenced-file diagnosis were added
after this staging checkpoint. See DOCUMENT-REPAIR.md for the current284-case
local regression and28-case native contract. Full follow-up native validation
passed run45005226565; phone/OEM acceptance remains pending. Historical files are
retained; no retention or
deletion policy has been chosen. No blanket security certification or power-loss
proof follows from these tests.
