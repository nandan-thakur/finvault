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
