# Money tab redesign — plan (2026-10-04)

## Decisions (from Nandan's asks + app research)
1. **Independent period per tab.** Dashboard and Transactions each own their period
   selector. The old shared-month confusion goes away; each page shows its own
   scope clearly. (Research suggested one shared chip on both tabs, but Nandan
   explicitly found the shared month confusing, so independence wins.)
2. **Presets + custom range.** Chips: This month / Last month / 3M / 6M / Custom.
   Custom opens a Material3 date-range picker. Replaces the month-only arrows.
3. **Bank/card as a first-class filter.** "All" + one chip per bank present in the
   data. Filters dashboard stats and the transaction list. Rows keep showing the
   bank name.
4. **Statement attribution.** Tapping a transaction opens a detail sheet showing
   the statement file it came from and when it was imported (data model already
   stores `statementId` + `bankName` per txn).
5. **Search on Transactions.** Free text across description + category, combinable
   with bank, type (All / Spending / Income) and period filters.
6. **Payments ≠ income.** Credit rows that look like card payments (description
   contains "PAYMENT", e.g. BBPS/BPPY) were inflating "Received". They now get
   their own **Payments** summary bucket, excluded from Received.
7. **Trend on dashboard.** Per-month spend bars inside the selected period
   (cap 8 bars), alongside the existing category bars and top merchants.

## v2 (2026-10-04, from device feedback)
1. **Date picker cutoff fixed.** `DateRangePicker` gets a fixed 440dp height —
   without it the dialog grows past the top of the screen.
2. **Filters simplified.** The two scrolling chip rows (period presets + bank
   chips) are replaced by a single `FilterBar`: one row, two dropdown buttons —
   period (This month / Last month / 3M / 6M / Custom range…) and card/statement.
3. **Statement periods stored + filterable.** `extractStatementPeriod()` reads the
   billing cycle ("23/04/2026 To 22/05/2026", "13 JUL 2026 To 12 AUG 2026")
   during import; `ImportedStatement` gained nullable `periodStart`/`periodEnd`
   (DB v4→v5 migration, no data loss). The card dropdown lists each bank plus
   its statements ("HDFC Credit Card · 23 Apr – 22 May"); dashboard and
   transactions can filter by a single statement. Statements tab shows the
   period under the bank name. Old imports without a period just show the file
   name — no breakage.

## Gmail fetch (built 2026-10-04)

Manual "Fetch from Gmail" button in Money → Statements + range picker (this /
last / last 3 months / custom). Manual trigger dodges background-kill and
silent-failure problems. OAuth: restricted `gmail.readonly` scope;
testing-mode tokens expire weekly (same as Drive). Gmail API must be enabled
in Cloud Console; user must be a test user while consent is in testing mode.

Per sender: `from:{sender} has:attachment after:{yyyy/MM/dd}
before:{yyyy/MM/dd}` (email received date) → download PDFs → shared import
pipeline (saved card passwords MRU → parse → match/create card → hash dedupe
→ save). Card nicknames learned from subjects ("Regalia") power
`Bank_cardname_period` labels. Unlock/parse failures → "Needs attention"
queue in Settings → Statements (enter password once → card learns it).
New cards are created unassigned; person assigned in the manager.

Statement senders (Nandan's inbox has auto-forward from family members' emails):
| Bank | Sender |
|---|---|
| ICICI | credit_cards@icici.bank.in |
| Axis | cc.statements@axis.bank.in |
| IndusInd | creditcard.estatements@indusind.com |
| HDFC | Emailstatements.cards@hdfcbank.bank.in |
| HSBC | creditcardstatement@mail.hsbc.co.in |
| SBI Card | Statements@sbicard.com |

### Statement settings manager (built 2026-10-04)
One screen: **Settings → Statements**. Three groups, learned-not-configured:

1. **Cards** (the heart): auto-created on import — bank + last-4 (auto-detected
   from filename/PDF) + optional nickname ("Regalia") + person + password
   status. Tap a card to rename, reassign person, update/clear password.
   Passwords shown only as "Saved ✓", values never displayed.
2. **Persons**: plain name list ("Me" default). Asked once per new card
   ("Whose card is this?"), used later for per-person filtering.
3. **Gmail** (dormant until fetch is built): connected account + sender
   addresses per bank (prefilled from the table above, editable).

Simplicity rules: nothing to configure before the first import — the manager
is for review and fixes, not setup. Passwords move from one-per-bank to
per-card (multiple passwords per bank tried in turn). Card "type" field kept
minimal (Credit Card now, Bank Account later).

Design implications of multi-card / multi-person inbox:
- Same sender can yield several PDFs per range (2 cards, or his + Anshika's
  statements). Fetch-all + hash dedupe handles repeats; each PDF imports separately.
- Card identity (last-4) is not stored today — two HDFC cards are
  indistinguishable beyond the statement filter. Needed for labels/filters.
- Password store is one-per-bank today; two persons = two passwords per bank.
  Must support multiple passwords per bank and try each.
- Person attribution (his vs family statements in one inbox) is unsolved —
  statement-level filtering exists, per-person tagging does not.

## Explicitly out of this build
- Tap-category/merchant drill-down into the filtered list (next iteration).
- Statement-cycle (billing-cycle) periods instead of calendar months.
- CRED-style anomaly flags (duplicates, subscriptions).
- Card-last-4 chips (we don't store card numbers yet — only bank names).
- Export to Excel/CSV.

## Build notes
- `observeTxnsInRange(from, to)` already supports arbitrary ranges — no DAO
  range changes needed.
- New DAO methods only (no schema change, no migration): distinct bank names,
  statement lookup by id.
- `DateRangePicker` is `@ExperimentalMaterial3Api` in the pinned Material3
  version — use `@OptIn`, and the stable `DropdownMenu`/`FilterChip` components
  (lesson from the `ExposedDropdownMenu` compile failure).
- Picker returns UTC-midnight millis; normalize to local start-of-day before
  querying, or boundary days get dropped.
