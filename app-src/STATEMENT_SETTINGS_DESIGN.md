# Statement Settings Manager — design (2026-10-04)

## Goal
One place that knows **whose card**, **which card**, and **how to unlock it** —
so manual imports stay one-tap and the future Gmail fetcher can run unattended.
Nothing to configure before the first import: everything is *learned*, the
manager is for review and fixes.

## Non-goals (v1)
- No Gmail fetching yet (dormant config section only).
- No per-person dashboard filtering (data is captured; UI later).
- No card-network/type taxonomy beyond Credit Card / Bank Account.

## Concepts
- **Person**: a name. "Me" exists by default. Statements/cards belong to one.
- **Card**: bank + identity. Identity = last-4 auto-detected from the statement
  filename (`5522XXXXXXXXXX81` → `··81`) or PDF text; optional nickname
  ("Regalia"). One card holds one saved password.
- **Sender**: Gmail address a bank sends statements from (for the fetcher).

## Data model (Room, DB v6 → v7)
```kotlin
@Entity(tableName = "persons")
data class Person(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val isDefault: Boolean = false,   // "Me"
)

@Entity(
    tableName = "statement_cards",
    indices = [Index(value = ["bankId", "last4"])],
)
data class StatementCard(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bankId: String,        // spec id, e.g. "hdfc_cc"
    val bankName: String,       // "HDFC Credit Card"
    val last4: String?,         // "81", null when not detectable
    val nickname: String?,      // "Regalia"
    val personId: Long?,        // null = unassigned
    val password: String?,      // saved statement password (DB is encrypted)
    val createdAt: Long,
)

@Entity(tableName = "gmail_senders")
data class GmailSender(
    @PrimaryKey val bankId: String,
    val sender: String,         // "Emailstatements.cards@hdfcbank.bank.in"
)
```
Changes to existing tables:
- `ImportedStatement` += `cardId: Long?` (nullable; old rows stay null).
- `bank_passwords` is **replaced** by `StatementCard.password`. Migration:
  seed `persons("Me")`, then one card per `bank_passwords` row
  (`last4 = null`, `personId = Me`, password carried over), then drop the table.

Card identity matching (in order): `bankId + last4` → `bankId` + person (when
last4 unknown) → ask the user. Last-4 extraction: trailing digits of a masked
token in filename/PDF (`X+(\d{2,4})`); null when absent.

## Screens
New row in Settings → **"Statements"** opens a sub-screen (lightweight internal
nav state, same section-card visuals as SettingsScreen). Layout:

```
Statements
┌ Cards ─────────────────────────────┐
│ HDFC ··81 · Regalia    Nandan  ✓   │  tap → card detail
│ ICICI ··8000           Anshika ✓   │
│ + Add card (manual)                │
└────────────────────────────────────┘
┌ Persons ───────────────────────────┐
│ Nandan (default)                    │
│ Anshika                    [rename] │
│ + Add person                       │
└────────────────────────────────────┘
┌ Gmail (for future fetch) ──────────┐
│ Account: not connected yet         │  greyed, dormant
│ HDFC      Emailstatements.cards…   │  editable sender rows
│ ICICI     credit_cards@icici…      │
│ … (prefilled with Nandan's six)    │
└────────────────────────────────────┘
```

Card detail (dialog or sub-screen):
- Nickname field (placeholder: auto label `HDFC ··81`)
- Person picker (chips of persons)
- Last-4: read-only, "auto-detected"
- Password row: `Saved ✓` → [Update] [Clear] (value never displayed)
- [Delete card] → unlink: `statement.cardId` set null, txns untouched (statements
  keep working; card just stops being offered for password tries)

Persons: add / rename inline; delete only when no cards reference the person
(else prompt to reassign).

## Flows
**Import (manual), new card detected** — after unlock + parse:
> "New card: HDFC ··81 — whose card is this?" [Nandan] [Anshika] [+ New]
> Nickname (optional): [______]
One tap in the common case (default person pre-selected).

**Unlock, new logic** — candidates: typed → each password of this bank's cards
(most-recently-used first) → none. The password that works identifies the card
(which is what makes the Gmail fetcher able to attribute unattended).

**"Use saved password"** button (exists today): tries the bank's card passwords
in turn instead of one.

## How the Gmail fetcher plugs in (later)
1. For each `gmail_senders` row: `from:{sender} has:attachment after:X before:Y`.
2. Download PDFs → filename gives card identity → match/create `StatementCard`.
3. Unlock: try the bank's card passwords in turn. Success ⇒ card+person known.
   Total failure ⇒ "Needs attention" queue (filename shown, user assigns
   person/password once; the card is then learned).
4. Parse → dedupe (hash) → save with `statement.cardId`.

## Simplicity rules (do not regress)
- Zero mandatory setup: first import asks bank (exists) + person (one tap).
- Manager edits are rare-path: rename, reassign, fix password.
- Passwords never displayed; only "Saved ✓".
- One screen, plain rows; no nested maze.

## Decisions (2026-10-04, Nandan: "start if no confusion")
1. Fetched statement no password works and card unknown → **"Needs attention"
   queue** in the manager (assign person/password once; the card is then learned).
2. Delete card → **unlink** (statements keep `cardId = null`; transactions untouched).
3. Person filter on dashboard → **later**, not in v1 (data captured now).
