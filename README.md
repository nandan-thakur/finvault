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

- **Local-first**: vault contents are encrypted on your phone with SQLCipher and Android Keystore. Sharing, autofill, export and optional backups leave the app only through the actions you choose or configure.
- **Autofill** — system autofill service with inline keyboard suggestions and save/update prompts.
- **Lock** — fingerprint-first, with a PIN fallback.
- **Backup** — encrypted file export and optional Google Drive backup (Argon2id passphrase).

## Home-screen shortcuts (v0.3.8)

One horizontal widget ships inside FinVault, no second app. Default actions:
Cards, Add note, Documents. Each widget has three independently editable slots;
change them in Settings > Home-screen widgets. The strip shows action icons,
not vault contents, with no title or settings gear. A locked vault must be
unlocked before opening a category or note form.

Website login autofill now requires an exact saved hostname. Add the precise
login URL to an entry if a website no longer matches. Title-only and sibling-domain
matching are intentionally no longer used for websites. Native-app suggestions remain heuristic; they are not proof of app ownership.

## Autofill and backup hardening (v0.3.9 baseline)

Unknown app/site-to-item autofill pairings ask for explicit approval before sending
secret values. The screen identifies the requesting package and reported website.
Fill once, or remember this exact item, app signer and website. This is local
consent, not independently verified website ownership. Forget saved pairings in
Settings > Autofill. Merchant card suggestions and unlocked in-app reveal/copy
behavior are preserved.

Backup operations use separate staging and shared operation exclusion. Export
keeps live Room open while making a SQLCipher snapshot. Restore pauses the vault
screen before file replacement and returns through the lock screen. Legacy FMB1
remains installation-bound and now validates the staged database and referenced
documents before replacing anything. These paths have passed emulator runtime
validation. Real provider and phone acceptance remain required; emulator success
does not certify every browser, keyboard or device.

## Import and document follow-up (v0.3.10, phone acceptance pending)

Picked exports and password-manager ZIPs are read with byte, expansion and
metadata limits. Large generic document imports stage encrypted outside live
vault storage and stream into the vault only after confirmation. Cancellation
and failed commits clean only the current operation's staged/new files, never
the picked source or historical recovery copies.

Generic CSV/ZIP exports include optional document-owner references while older
inputs remain supported. Import remaps source IDs by owner type and identity,
never by copying numeric IDs into the current vault. Unresolved links are shown
before confirmation; changed resolved owners stop the import safely.

Settings > Vault & data > Document checks lists missing files and unavailable
links without deleting anything. A missing file can be replaced after a second
confirmation, preserving its document details and links. An unavailable owner
link can be explicitly removed or changed to a selected current item. Old files
that reappear, stale records and visibly indistinguishable owner choices are
not silently overwritten or guessed. Unreferenced files are counted and kept.
The check does not test decryption integrity; full backups still stop rather
than silently omit missing document content.

The delivered v0.3.9 candidate remains unchanged. The v0.3.10 full validation
run45005226565 passed284 JVM cases,53 required PNGs and28 exact Android runtime
cases. Its signed private candidate is ready for phone testing; package, version,
release certificate and uploaded-asset readback hash are verified. Phone
acceptance is required before main merge or final publication. See PLAN.md and
docs/DOCUMENT-REPAIR.md for current limits and acceptance work.

## Build

Build locally with Android Studio, or from the command line:

    cd app-src && ./gradlew assembleDebug

CI (`FinVault validation`) is manual-only to keep Actions usage deliberate:
Actions tab > **Run workflow**, pick a branch. The `full` suite builds the
debug and release APKs and runs the emulator tests; the `screenshots` suite
runs only the JVM unit/screenshot tests. APKs and test reports are attached
to the run as artifacts.

## Privacy

No account or tracking. Vault contents stay on the phone except when you choose
to autofill, copy, share, export or back them up, including configured optional
Drive backups.


### Home-screen shortcuts

The compact strip opens your three chosen destinations without showing vault contents.
Change a placed strip in FinVault **Settings > Home-screen widgets**. Each strip keeps
its own choices. Android launchers that offer Reconfigure can open the same editor.
After updating an older two-row widget, the launcher may retain its previous empty grid
space. Resize it, or remove and re-add just the widget for the one-row placement. Do not
uninstall the app or clear its data to adjust a widget.

The strip adapts its artwork to launcher size options, including on resize.
It defaults to4x1 with horizontal resizing. Three action faces remain square
(first circular); icons scale with them. The launcher still owns grid cell
allocation and may keep old reserved rows after an app update.
