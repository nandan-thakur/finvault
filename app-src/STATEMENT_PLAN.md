# FinMan Statement Parsing Plan

On-device PDF statement import. Nothing leaves the phone: PdfBox-Android extracts
text, Kotlin regex engines parse it, the user previews everything before save.

## Current state (v0.3.x)

- `PdfTextExtractor` — text extraction; `PdfLockedException` (no password given),
  `PdfWrongPasswordException` (password rejected). Password dialog reprompts with
  the failure reason shown.
- `StatementParsers.kt` — `StatementKind.CREDIT_CARD` engine live; `BANK` engine
  (`parseBankLines`) written, wired for phase 2.
- Money tab `+` → choice dialog: **Credit card** (works) / **Bank account**
  ("coming next" notice).
- Preview-before-save with per-row delete, dedupe via `txnHash`, bad imports
  deletable from Statements.

## Phase 1 — Credit cards (in progress)

Engine: `parseCcLines`
- Joins continuation lines: a date-led line starts a record; following non-date
  lines are appended until the next date-led line. (PDF table rows are routinely
  split across lines — this was the #1 cause of "layout not supported".)
- Date formats: `d/M/yy`, `d-M-yyyy`, ISO `yyyy-MM-dd`, `d MMM yyyy`,
  `d MMMM yyyy` (ENGLISH locale).
- Amount = last `N,NNN.NN` token on the joined record.
- Sign: `Cr` marker → positive (payment/refund); otherwise negative (spend).
- Blocklist skips summary rows: total/minimum amount due, payment due date,
  statement date, credit limit, available credit/cash, reward points,
  opening/closing balance.

Bank detectors: HDFC / ICICI / SBI Card / Axis look for the bank name plus
"credit card" or "card statement"; `GenericCcParser` is the fallback.

### Bank-by-bank notes (to verify against real statements)

| Bank | Password format (typical) | Layout notes |
|---|---|---|
| HDFC | DOB DDMMYYYY + last 4 of card | "Domestic Transactions" table; spends plain, payments "Cr" |
| ICICI | DOB DDMMYYYY (per ICICI docs) | Date `dd-mm-yyyy`; "Cr" for credits |
| SBI Card | DOB DDMMYYYY + last 4 of card | "04 Oct 2026" dates; international section separate |
| Axis | DOB DDMMYYYY + last 4 of card | Similar table; watch for "Total Amount Due" noise |

### Known gaps / next fixes
1. Real-statement testing: need one sanitized statement per bank to tune
   detectors and the blocklist (user to supply; scrub names/numbers first).
2. Multi-currency (international transactions in USD etc.) — currently parsed
   as-is; needs currency tagging.
3. Reward-points columns can confuse the "last amount" heuristic.
4. EMI tables and fee breakdowns may need section-aware parsing.

## Phase 2 — Bank statements (savings/current)

Engine `parseBankLines` already in the file (not yet wired to UI):
- Sign via running-balance delta (`balance_after − balance_before` compared to
  the amount), falling back to the `Cr` marker.
- Needs real-statement testing per bank before the Money tab "Bank account"
  option is enabled: HDFC, ICICI, SBI, Axis savings layouts differ (UPI
  narration formats, NEFT/IMPS reference styles).
- Wire-up: replace the "coming next" notice with `detectBankParser(text)`.

## Phase 3 — Nice to have

- Unbilled-spends view (CRED-like): needs per-card billing-cycle dates —
  manual per-card setting first, no AA auto-sync (FIU licence required).
- CSV import (some banks export CSV).
- Duplicate detection across re-imports of overlapping statement periods
  (currently dedupes by date+amount+description hash only).

## Test checklist (device)

1. Password-protected CC PDF → prompt → correct password → preview rows.
2. Wrong password → red error in the same dialog, retry works.
3. Each bank's CC statement → rows recognized, signs correct (spends negative).
4. Re-import same file → 0 new (dedupe).
5. Delete statement → transactions removed.
