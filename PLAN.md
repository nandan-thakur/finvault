# FinMan — Build Plan (working title)

Personal, offline-first Android vault + financial manager for Nandan.
Decisions locked 2026-10-03: local encrypted storage, encrypted Google Drive
backup, on-device AI extraction only, private GitHub repo.

## 1. What we're building (three parts)

### Part A — Autofill (passwords + credit cards)
- Android `AutofillService`: fills logins (username/password) and card
  details (number, expiry, CVV, holder name) into other apps and browsers.
- Inline suggestions on Android 11+, unlock-required before any fill.
- Entry-to-app matching with mismatch warnings (basic anti-phishing).

### Part B — Vault (cards, IDs, documents, files)
- Credit/debit cards: number, expiry, CVV, holder, PIN, plus card photo.
  Add via manual entry, camera scan (ML Kit OCR), or NFC tap
  (EMV contactless: reads PAN + expiry, never CVV).
- Passwords: site/app, username, password, notes. Generator included.
- Government IDs: Aadhaar, PAN, DL, passport — photo + key fields, view/copy.
- Files: any important document (PDF/image) stored encrypted in the vault.
- View/copy with `FLAG_SECURE` (no screenshots/recents preview) on
  sensitive screens; auto-lock timer; clipboard auto-clear.

### Part C — Financial management (statements → dashboards)
- Import bank + credit card statement PDFs (file picker; later: Drive
  folder watch).
- Per-bank parsers (start: HDFC + major card issuers, generic fallback),
  normalized into one transaction table:
  `date, amount, merchant, category, source_account, source_card, type`.
- Dedupe: card bill paid from bank = one transfer, not two expenses.
- Categorization: merchant rules first, on-device learning over time.
- Dashboards: spend by category / card / account, monthly trends,
  top merchants — all computed on-device.

## 2. Architecture

- **Language/UI:** Kotlin, Jetpack Compose, minSdk 29 (Android 10+).
- **Storage:** Room + SQLCipher. DB passphrase in Android Keystore
  (never in code or prefs).
- **Auth:** BiometricPrompt + device credential fallback; per-session key.
- **OCR:** ML Kit on-device text recognition (no cloud).
- **NFC:** IsoDep EMV read for cards.
- **PDF:** renderer for preview; text extraction + regex parsers per bank.
- **Charts:** Vico (Compose-native).
- **Backup:** encrypted blob to the user's Google Drive via OAuth
  (Drive API is available to individuals). **Gotcha:** Keystore keys die
  on reinstall, so the backup is encrypted with a key derived from a
  user-chosen backup passphrase (Argon2id) — restore works on a new phone.
- **CI:** GitHub Actions builds a signed debug APK on every push;
  Nandan installs it on his vivo X300 Pro for testing.

## 3. Security posture (honest version)

- AES-256 at rest (SQLCipher), Keystore-held keys, biometric gate,
  no analytics, no cloud except the encrypted Drive backup.
- Realistic limits: a rooted/compromised device, shoulder-surfing, or a
  weak backup passphrase defeat all of this. We document, not oversell.

## 4. Phases

| Phase | Scope | Size |
|---|---|---|
| 0 | Toolchain (JDK/SDK/Gradle) on build VM, project scaffold, private repo, CI APK builds | S |
| 1a | Vault core: encrypted DB (Room+SQLCipher, Keystore passphrase), biometric lock, CRUD for cards/passwords/IDs, view/copy with show-hide, auto-lock, FLAG_SECURE, clipboard auto-clear — DONE | L |
| 1b | Vault capture: ML Kit on-device OCR scan for cards (camera + gallery), NFC EMV tap-to-read for cards, encrypted documents vault (files + card/ID attachments) — DONE | M |
| 2 | AutofillService: logins + cards, 15-min post-unlock session — DONE | M |
| 3 | Statement import: PDF picker, HDFC/ICICI/SBI/Axis + generic parsers (beta), normalized transactions, dedupe, categorization; dashboards: monthly spend, by-category, top merchants — DONE | L |
| 5 | Encrypted backup: Drive API (Argon2id backup passphrase) + manual encrypted file export/import — DONE (Drive needs one-time Google Cloud OAuth client setup) | M |
| 6 | Polish: Home tab (stats, quick actions, security checklist, recent), full Settings screen, auto-lock timeout, fixed debug keystore (stable cert/SHA-1) — DONE | M |
| 6 | Polish: Drive folder auto-import, search/tags, statement password handling (DOB/PAN combos) | M |

## 5. Collaboration loop (agreed)

1. Assistant codes + builds + runs unit tests here; pushes to private repo.
2. CI produces a debug APK per push; Nandan installs on his phone.
3. Nandan tests, reports back with notes/screenshots/logcat.
4. Fix, rebuild, repeat. Heavier UI/emulator testing on his VivoBook.

## 6. Needs from Nandan (as phases arrive)

- App name + package id confirmation (working title: FinMan).
- Phase 3: 1–2 sample statement PDFs per bank/card to tune parsers
  (scrubbed or real — real stays on his device, never in the repo).
- Phase 5: Google account sign-in for Drive backup testing.

## 7. Explicitly out of scope (for now)

- Account Aggregator auto-sync: legally gated — FIU license requires a
  regulated entity; individuals can't call AA APIs. PDF import is the
  sanctioned path for a personal app.
- iOS port, family sharing, cloud sync across devices.
