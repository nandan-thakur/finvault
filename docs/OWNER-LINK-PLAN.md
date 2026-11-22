# Generic import owner links

Implemented on the private follow-up branch after encrypted import staging. The
frozen delivered v0.3.9/source7dbb7ad is unchanged. Full follow-up native runtime
validation and a signed private0.3.10 candidate are verified in DOCUMENT-REPAIR.md.
No main merge, release publication or phone acceptance is claimed here.

## Compatible representation

The generic CSV appends three optional columns: source_id, owner_type, owner_id.
Exports now have40 columns. Old37-column inputs and older36-column note inputs
still work; missing owner metadata means ordinary standalone documents. Duplicate
column names are rejected before parsing associations.

Positive source row IDs are exported as scoped hints. A document can request a
CARD, PASSWORD or ID owner. Those numeric source IDs are never copied into the
local database. Missing/invalid owner metadata, absent source rows or an unrelated
local row with the same numeric ID cannot create an owner link.

## Planning and ambiguity

A pure second pass runs after the existing additive import/dedupe planner. It
indexes existing owners and planned-new owners by supported type and identity:

- CARD: label, holder, number and owner/person.
- PASSWORD: title, username and URL.
- ID: label, ID type, number and name-on-ID.

A source owner row resolves only to one matching candidate. Its target records
an existing positive local ID or a planned-new index, plus expected identity.
Conflicting duplicate source IDs, multiple matching existing owners and identical
blank-number cards remain unresolved. A number-only card/ID duplicate is not
enough to guess the document's owner. Identical repeated source rows may resolve
one unique candidate. Source IDs are scoped by type, so CARD41 and ID41 do not
conflict. Document/source row order does not matter.

Documents with unresolved requested links still import with their files as
standalone items. The preview explicitly says this before confirmation, and the
result summary says how many were kept standalone. No document is dropped merely
because its owner cannot be matched safely. Legacy standalone documents do not
produce a warning. Preview content scrolls when needed, keeping confirmation and
cancel controls outside the scroll area.

## Commit safety

The existing guarded synchronous Room transaction captures actual inserted owner
IDs. A planned-new target resolves only through that type's insertion result and
expected identity. Existing owners are read again inside the same transaction.
If an owner disappeared or its identity changed after preview, the whole import
rolls back and asks for a new preview. It never silently changes a confirmed link
to standalone. Non-identity changes, such as notes or a current password, neither
get overwritten nor invalidate the owner link.

The import file journal removes only the failed batch's new unreferenced files.
Existing rows, unrelated blobs, source exports and recovery copies are retained.
No schema migration or backup-format retirement is involved.

## Evidence at the owner-link checkpoint9b6f265

- Full local release JVM suite:232 cases, zero failures/errors/skips.
- 46 required PNGs, nine verifier fixtures and ten wrapper fixtures pass.
- Includes20 pure owner-mapping cases,12 real Room commit/rollback cases,10
  generic export regressions and five import-preview/lifecycle cases.
- Real Room tests cover all three owner types, local/source numeric collisions,
  new and existing IDs, current secret preservation, owner change/deletion,
  invalid planned index/identity, rollback and unrelated-file preservation.
- Actual normal and unresolved-link preview pixels inspected. Complete notice,
  disclaimer, Cancel and Import controls are readable at360x800.
- Production, unit and Android-test sources compile. The native contract now has
  23 exact cases. Seven follow-up cases, four staging and three owner cases,
  have not executed yet. New native cases use real SQLCipher/FileVault and cover
  ZIP remapping, existing-owner mapping and changed-owner rollback.
- No new Actions run has been consumed for this follow-up yet.

Journaled document saves and non-destructive missing-file/unavailable-owner
repair, including historical unreferenced-file diagnosis, were added after this
checkpoint. See DOCUMENT-REPAIR.md for current284-case local validation and the
28-case native contract. Full follow-up native validation passed run45005226565;
phone/OEM acceptance remains pending. Nothing here chooses cascading deletion, recovery-copy deletion
or FMB1 retirement.
