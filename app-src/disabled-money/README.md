# Disabled Money code — archived, not compiled

Archived 16 November 2026. Money Management (Money tab, transactions, and
statement parsing) was removed from FinVault so FinVault becomes a dedicated,
local-first Personal Security & Identity Vault (Cards, Logins, IDs, Docs).

This code is preserved here for the later port to Finfolio (the wealth
tracker: mutual funds + money). It is NOT compiled — this folder sits outside
every Gradle source set — and nothing in the app may import from it.

Contents (original relative paths preserved under this folder):
- `finance/` — Categorizer, FetchPipeline, GmailFetch, PdfTextExtractor,
  StatementImport, StatementParsers, StatementPasswords, CardIdentity
  (statement → StatementCard matching; NOT Vault card network detection)
- `ui/finance/` — FinanceScreens, PasswordBuilder (statement-PDF password
  builder; NOT a login password generator)
- `ui/settings/` — StatementsScreen
- `data/` — Finance.kt (transaction / statement / StatementCard entities + DAOs)
- `docs/` — MONEY_REDESIGN.md, STATEMENT_PLAN.md, STATEMENT_SETTINGS_DESIGN.md

Do not delete this folder until the Finfolio port is proven with real
statements. When porting, do NOT copy the known weaknesses blindly: the
categorizer is keyword-only with every credit labelled "Income", and the
dedupe hash is a 32-bit hashCode on `date|abs(amount)|description`.
