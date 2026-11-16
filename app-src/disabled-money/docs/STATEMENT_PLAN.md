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

| Bank | Password format (verified 2026-10-04) | Layout notes |
|---|---|---|
| HDFC CC | first 4 of name + last 4 of card, OR first 4 + DOB DDMM | `DD/MM/YYYY| HH:MM DESC + <pts> C <amt>`; bare `+` before the rupee sign = credit, `+ <digits>` = reward points on a debit |
| ICICI CC | first 4 of name (lowercase) + DOB DDMM | `DD/MM/YYYY SerNo DESC` … `<pts> <amt> [CR]`; amount can sit on the date line itself |
| SBI Card | DOB DDMMYYYY + last 4 of card | `DD MMM YY DESC <amt> C/D`; C=credit, D=debit; Indian grouping `1,96,000.00` |
| Axis CC | first 4 of name UPPERCASE + DOB DDMM (or + last 4 of card) | Column-major extraction: DATE / TRANSACTION DETAILS / AMOUNT blocks zipped by index; `Dr`/`Cr`. Note: the password is the *owner* password — PDFBox accepts it directly |
| HSBC CC | DOB DDMMYY + last 6 of card | `DDMMM DESC <amt> [CR]`; year taken from the statement period; several cards per statement |
| IndusInd CC | first 4 of name (lowercase) + DOB DDMM (verified working on sample 2026-10-04, e.g. nand+3007) | `DD/MM/YYYY DESC <cat> <pts> <amt> DR|CR`; DR=spend, CR=payment/refund; reward-points column may be absent |
| SBI bank a/c | last 5 of registered mobile + DOB DDMMYY | Phase 2 |
| Federal Bank CC | not confirmed | Parser NOT built — disabled in the import bank picker |
| American Express CC | not confirmed | Parser NOT built — disabled in the import bank picker |
| AU Bank CC | not confirmed | Parser NOT built — disabled in the import bank picker |
| BOB Card CC | not confirmed | Parser NOT built — disabled in the import bank picker |
| Kotak CC | not confirmed | Parser NOT built — disabled in the import bank picker |
| Yes Bank CC | not confirmed | Parser NOT built — disabled in the import bank picker |
| IDFC First CC | not confirmed | Parser NOT built — disabled in the import bank picker |
| RBL CC | not confirmed | Parser NOT built — disabled in the import bank picker |
| Standard Chartered CC | not confirmed | Parser NOT built — disabled in the import bank picker |

Password helper (`StatementPasswords.kt`): per-bank specs generate candidate
passwords from name/DOB/mobile/card components; the import password dialog has
a "Build password from bank details" section that tries each candidate
automatically. Nothing is stored.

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

## Library research (2026-10-04) — verdict: no reusable lib

Searched GitHub / Maven Central / PyPI / npm for maintained Indian bank/CC
statement parsers. Result: nothing well-maintained exists.

- Everything India-specific is a tiny abandoned Python hobby project
  (0–14 stars, single-digit commits, dead for months/years): aditya436/bsa_project
  (bank statements, most recently touched), virti1331/cc-statement-parser
  (CC-first: HDFC/ICICI/Axis/IDFC), maddy-o/pdf-parser-python (claims broadest
  coverage, README-heavy, looks AI-generated), Hardik500/pdf-to-excel-parser,
  jabhishek87/munim, sspathak/hdfc-cc-parser-rs (Rust, only one documenting a
  `--password` flag), santosh1994/hdfc-creditcard-statement-parser (14 stars but
  dead since 2020).
- No Java/Kotlin library, nothing on Maven Central, nothing India-specific on
  PyPI or npm.
- tabula-java (MIT, ~Mar 2025, semi-maintained) is the only mature JVM option,
  but it's a *generic* table extractor — no bank knowledge. Could be evaluated
  later as a table-grid extractor under our per-bank logic; doesn't solve the
  layout problem.
- All projects are regex/template-based; none handles continuation lines
  generally; none is ML-based. Commercial APIs (Perfios etc.) are paid,
  server-side — a privacy non-starter for offline-first FinMan.

**Decision: pdfbox-android + hand-written per-bank Kotlin parsers stays.**
Mine the hobby repos above for regex/layout patterns as reference, always
validated against the user's real sample PDFs. FinMan's password flow (ask user
→ pdfbox-android decrypt) is already ahead of all of them.

## Test checklist (device)

1. Password-protected CC PDF → prompt → correct password → preview rows.
2. Wrong password → red error in the same dialog, retry works.
3. Each bank's CC statement → rows recognized, signs correct (spends negative).
4. Re-import same file → 0 new (dedupe).
5. Delete statement → transactions removed.
