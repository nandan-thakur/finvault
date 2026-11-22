# Journaled document saves

The add-document/attachment path now shares the import file-ownership journal.
This follows owner-link checkpoint9b6f265. The delivered v0.3.9 remains frozen.
Full0.3.10 follow-up native validation and a signed private candidate are now
verified in DOCUMENT-REPAIR.md; phone acceptance and main merge remain pending.

## Save lifecycle

DocumentOperations.add runs a synchronous IO-thread file/Room commit under the
existing BackupOperations guard. No lock crosses a suspension. The journal
reserves a new filename before encryption. Source/open, cipher, DB or owner-check
failure removes only the batch's new unreferenced file. The original picked
source, existing rows and unrelated blobs are untouched.

Actual stream size is stored. The stream remains bounded-memory without lowering
the existing add-document size support. Input closes on all paths. Cancellation
is checked during reads and immediately before the Room transaction. A row/file
already atomically committed is not silently undone afterwards.

An attachment captures its current owner identity during preparation. Save checks
that owner again inside the same transaction, as well as the restore epoch.
Missing, partial, unsupported or changed owners cannot receive a dangling new
attachment. The confirmation shows the owner's label. No new re-auth is added.

Picker metadata/provider work runs on IO. Errors use the existing message callback
or a Toast. Repeated picker requests while preparing/saving are refused with a
status message. Save snapshots the metadata before starting asynchronous work.

## Validation at picker checkpointbe650dc

- Full local release JVM gate:247 cases, zero failures/errors/skips.
- 48 required PNGs; nine verifier fixtures and ten shell-wrapper fixtures pass.
- Twelve service cases cover successful standalone/attached writes, actual size/
  metadata, source/open/cipher/DB failure, input closure, owner change/deletion,
  invalid owner references, stale restore epoch, blank names and cancellation
  during reads. They use real Room plus a file-encryption seam.
- Seven picker/dialog cases include the original four360dp routing cases, a
  static original metadata dialog and two real selected-file confirmations.
  Cancellation leaves the original source, rows and live file storage unchanged.
- Production, unit and25-case Android sources compile. Nine follow-up native
  cases are still unexecuted, including two new real FileVault/SQLCipher save
  and missing-owner rollback cases. Source compilation is not runtime acceptance.
- Actual320x800 confirmation pixels inspected: owner label, name, every category,
  custom type, person, Cancel and Save are readable and fully visible.

## Local dialog-harness issue, resolved

The new tests first stalled in Android ViewRoot layout. A static unchanged dialog
reproduced it without any picker state or storage operations. Robolectric issue
8460 documents the same text-field/Dialog loop with width qualifiers above320dp:
https://github.com/robolectric/robolectric/issues/8460

The original production dialog shell is unchanged. The four routing tests retain
360dp; the three metadata-dialog cases use the narrower320dp, still SDK34. No
case is skipped or removed, and every field/control is asserted and rendered.
Ineffective scroll/focus experiments were reverted before this checkpoint.
Native API34 validation and phone/OEM acceptance remain separate requirements.

The missing-file/dangling-owner diagnosis, explicit repair/relink and historical
unreferenced-file diagnosis are now implemented and locally verified in the
0.3.10 follow-up. See DOCUMENT-REPAIR.md for the verified284/53/28 contract and
remaining phone acceptance. No deletion or FMB1-retirement policy has been
chosen; recovery copies remain preserved.
