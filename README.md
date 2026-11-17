# FinVault

A private, local-first vault for your cards, logins, IDs, documents and secure notes — on Android.

Previously known as FinMan — renamed to FinVault in November 2026.

## What it holds

- **Cards** — credit & debit cards, with network detection and expiry warnings
- **Logins** — usernames & passwords, with autofill in apps and browsers
- **IDs** — identity documents, with photos
- **Docs** — encrypted files, with share and save-to-file
- **Notes** — secure notes

## Highlights

- **Local-first** — everything is encrypted on your phone (SQLCipher + Android Keystore). Nothing leaves the device except backups you trigger.
- **Autofill** — system autofill service with inline keyboard suggestions and save/update prompts.
- **Lock** — fingerprint-first, with a PIN fallback.
- **Backup** — encrypted file export and optional Google Drive backup (Argon2id passphrase).

## Build

Debug APKs are built by GitHub Actions on every push to `main` — download the `finvault-debug-apk` artifact from the latest run. Or build locally with Android Studio.

## Privacy

No account, no cloud, no tracking. Your vault never leaves your phone unless you back it up.
