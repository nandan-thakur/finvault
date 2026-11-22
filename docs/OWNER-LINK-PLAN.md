# Owner-link follow-up plan

Research checkpoint only. No owner-link behavior changed yet. The latest local
import-staging checkpoint is59a2387; frozen candidate remainsv0.3.9/source7dbb7ad.

## Current evidence

- GenericExport.kt has37 header columns and exports no source row IDs or document
  ownerType/ownerId. PlaintextImport.kt/GenericImportCommit.kt always import a
  document as standalone. Existing generic CSV parsing is name-keyed and keeps
  unknown columns, so optional appended columns can preserve old inputs.
- DocumentEntry supports optional CARD, PASSWORD and ID links. Current attachment
  UI uses CARD and ID. The database IDs are local to the installation and cannot
  be copied from an exported owner_id into the current database.
- Existing dedupe differs by type: logins use title/username/URL, cards use number
  with special blank-number handling, IDs use type/number. Multiple existing rows
  may share these identities. Guessing the first match could attach a document
  to the wrong item.

## Proposed compatible representation

Append source_id, owner_type and owner_id to the generic CSV header. Export a
positive source_id for owner rows and optional owner metadata for document rows.
Old37-column inputs still work. Imported numeric source IDs are never used as
current database IDs.

Use a pure second pass after normal import planning to resolve source owner
references. A reference is keyed by supported type plus positive source ID.
For each source owner row, match exactly one planned-new owner or an unambiguous
existing owner using identity fields. CARD identity includes label, holder,
number and owner/person; PASSWORD uses title, username and URL; ID uses label,
ID type, number and name-on-ID. Require stronger identity than a number-only
card/ID duplicate match when reusing an existing item.

Capture a target as either an existing local ID plus expected identity, or a
planned-new index plus expected identity. Conflicting duplicate source IDs or
multiple matching candidates make the reference unresolved. Never fall back to
an unrelated local item merely because its ID equals an exported owner_id.

A document may carry a requested owner reference and its resolved target. Add an
unresolved-link count to the preview and import summary. Missing/ambiguous owners
remain standalone with explicit notice, rather than dropping the document or
silently choosing another owner. Legacy documents without owner metadata are
ordinary standalone items, not warnings.

## Commit safety

Inside the guarded synchronous Room transaction, capture actual inserted owner
IDs. Revalidate existing linked owners against their expected identity before
inserting document rows. If a previously-resolved owner disappeared or changed
after preview, stop and roll back this import so the user can preview again.
Do not silently change a confirmed link to a standalone document. Validate new
indices/identities too, then resolve new owner IDs from insertion results. Keep
the file-ownership journal rollback path for any failure.

## Tests required

- New ZIP roundtrip links CARD/PASSWORD/ID to freshly inserted rows with different
  local IDs from source IDs.
- Duplicate-against-existing mapping reuses exactly one matching local owner.
- Ambiguous existing owners, conflicting duplicate source IDs, unsupported types,
  absent owner rows and missing owner IDs never attach arbitrarily.
- A local numeric-ID collision without a source owner row remains unresolved.
- Legacy37-column CSV remains accepted.
- Owner changes/deletion between preview and commit roll back rows and new files.
- Actual native SQLCipher/FileVault owner-link roundtrip and updated exact test
  gates before any follow-up candidate delivery.

## Other work remains separate

Add non-destructive missing-file/owner-link diagnosis and explicit relink/restore
controls. Do not choose cascading deletion, recovery-copy deletion or historical
orphan cleanup policy. The current add-document picker also encrypts a live file
before a separate suspend insert, so it still needs lifecycle/journal review;
new generic staging must not be presented as fixing every document producer.
