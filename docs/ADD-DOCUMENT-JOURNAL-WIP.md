# Add-document journal work in progress

Local work after owner-link checkpoint9b6f265. Not ready for a candidate, push,
merge, publication or a new CI run. The delivered v0.3.9 remains frozen.

## Implemented locally

- New documents and attachments use DocumentOperations.add, with one synchronous
  IO-thread file/Room commit under BackupOperations. No lock crosses a suspension.
- The existing ownership journal reserves a new filename before encryption. Read,
  cipher, DB or owner-check failure removes only the batch's new unreferenced
  file. The original picked source and unrelated blobs are untouched.
- Actual stream size is stored. The stream remains bounded-memory, without
  lowering the existing add-document size support. Input closes on all paths.
- Coroutine cancellation is checked during reads and before the Room commit.
  A row/file already atomically committed is not silently undone afterwards.
- Attachment metadata captures a current owner identity. Save checks that owner
  again inside the same transaction, as well as the restore epoch. Missing,
  partial, unsupported or changed owners cannot receive a dangling new file.
- Picker metadata/provider work is on IO. Errors are shown through the existing
  message callback or a Toast. Repeated picker requests while preparing/saving
  are refused with a status message. Save snapshots the metadata before launch.
- The attachment confirmation includes its owner's label. No new re-auth prompt.

## Evidence

- DocumentOperationsTest:12/12 pass. Covers successful standalone/attached writes,
  actual size/metadata, source/open/cipher/DB failure, closing the input, owner
  change/deletion, invalid owner references, stale restore epoch, blank names
  and cancellation during reads. Uses real Room and a file-encryption seam.
- Existing four picker-routing cases pass before the new metadata-dialog cases.
- Production/unit sources compile. Expanded25-case Android sources compile.
  Two new native cases cover real FileVault/SQLCipher add and missing-owner
  rollback. All nine follow-up native cases remain unexecuted.

## Unresolved local UI gate

Two new DocumentFlowValidationTest cases return an actual synthetic picked file,
assert metadata/owner text and Cancel/Save controls, then cancel without writing.
The first attachment confirmation currently enters an endless local Android
ViewRoot layout/idle loop rather than completing. No pixels have been captured
for these new dialogs, so no visual acceptance is claimed. Do not remove/skip
these tests merely to make the gate green.

The desired contract is currently246 JVM /48 PNG /25 native, but that full gate
has NOT passed. The last fully green checkpoint is9b6f265,232 JVM /46 PNG, with
seven native follow-up cases still unexecuted then.

Debugging evidence:
- /tmp/doc-ops-unit1.log:12 service cases green.
- /tmp/doc-ops-ui1.log through ui4.log: UI test reaches attachment confirmation
  and stalls. Latest ui4 uses the original dialog shell, with owner text moved
  into the existing metadata-fields Column.
- /tmp/doc-ops-ui-threads.txt: live thread dump. Main thread is repeatedly laying
  out the Compose AndroidDialog/ViewRoot, not waiting on the storage lock.
- /tmp/doc-ops-compile4.log: latest production and25 native source compile green.
- /tmp/finvault-local-tests.gradle: local single-fork480MiB test configuration,
  with test-start/pass logging. Not committed, not a production change.

Tried and reverted: a scroll container/400dp cap and an initial focus requester
around the dialog text. Neither fixed the loop. The original AlertDialog shell
is restored. The next investigation should isolate a static metadata dialog to
separate an existing Robolectric text-field/dialog limitation from picker state,
and check native UI if needed before deciding what changed. Do not keep making
unverified layout changes to satisfy a local harness.

Separate work still open: missing-file/dangling-owner diagnosis and explicit
repair/relink, historical orphan diagnosis, retention policy, broader native
validation and phone/OEM acceptance. No deletion or FMB1-retirement policy chosen.
