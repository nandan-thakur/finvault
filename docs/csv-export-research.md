# CSV export research — one export for 1Password / LastPass / Bitwarden / Dashlane / NordPass

Status: research complete, implementation NOT started. All claims below are
grounded in the vendor pages fetched 21 Nov 2026 (URLs per section).

User's ask (9 Nov 09:07 IST): unencrypted CSV export usable with 1Password,
LastPass, Bitwarden, Dashlane and NordPass — "see if 1 csv export can support all".

## Answer to "can one file support all five?"

Not literally. Four of the five importers require their own exact,
case-sensitive header row, and the headers differ:

| App | Required header (verbatim) |
| --- | --- |
| Bitwarden | `folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp` |
| LastPass | `url,username,password,totp,extra,name,grouping,fav` |
| NordPass | `name,url,username,password,note,cardholdername,cardnumber,cvc,expirydate,zipcode,folder,full_name,phone_number,email,address1,address2,city,country,state,totp,shared_folder` |
| Dashlane | template columns: `collections, …, Type, name, note, username, url, password, totp` (paste-into-template flow) |
| 1Password | NO header — the web importer labels columns interactively per row type |

Bitwarden additionally warns headers are case-sensitive (`Login_Username`
is rejected; `login_username` is required). NordPass and Dashlane distribute
template spreadsheets whose column set/order is the contract.

1Password is the one exception: its web importer (1Password.com → Import
data → CSV File) takes a headerless file, lets the user pick an item type
per row (Login / Credit Card / Secure Note / Ignore Row) and then label each
column interactively. Required fields per type: login = username + password +
website; credit card = card number + expiry; secure note = title. So ANY
consistent column order works for 1Password, and a header row is handled by
marking it "Ignore Row" — but that is a manual step, not native support.

Recommended design (option A): **target-picker export**. One export action;
the user first picks the destination app; FinVault writes that vendor's
native CSV. One tap, five possible outputs, each natively importable. This
is the honest reading of "1 csv export that supports all" — the user picks
one destination per export, which matches how migrations are actually used
(nobody imports the same file into five managers).

Rejected (option B): a single generic CSV the user maps manually. Only
1Password supports interactive mapping; the other four would fail or
silently mis-import. Fails the "just works" bar.

## Per-vendor format details

### Bitwarden (csv)
- Header: `folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp` (individual vault; org vault replaces `folder,favorite` with `collections`).
- `type` is `login` or `note`. CSV import carries ONLY logins and secure
  notes — cards and identities are NOT importable via CSV (Bitwarden says
  use .json for those). Minimum viable row: `,,login,Login Name,,,,,,`.
- Source: https://bitwarden.com/help/condition-bitwarden-import/

### LastPass (csv)
- Header: `url,username,password,totp,extra,name,grouping,fav` (8 columns).
- `url` doubles as record type: `http://sn` = secure note (whole record as
  `Key:Value` lines in `extra`, led by `NoteType:...`); `http://` (empty
  host) is used for logins without a URL; `http://group` = empty folder
  (emit nothing).
- Source: https://pwbuddy.com/export-formats/lastpass (checked against the
  LastPass web vault, 27 Sep 2026); import side accepts the same layout
  ("Import from a generic CSV" in LastPass docs).

### NordPass
- Header (template): `name,url,username,password,note,cardholdername,cardnumber,cvc,expirydate,zipcode,folder,full_name,phone_number,email,address1,address2,city,country,state,totp,shared_folder` (`shared_folder` business-only — leave empty).
- One row type; logins fill name/url/username/password/note, cards fill
  cardholdername/cardnumber/cvc/expirydate. Import: Settings → Import and
  Export → Import Items → Spreadsheet.
- Source: https://support.nordpass.com/hc/en-us/articles/360002377217-How-to-organize-CSV-file-for-import-to-NordPass

### Dashlane
- Import-by-template: user downloads Dashlane's CSV template; expected
  columns include `Type` ("Login" or "Secure Note"), `name`, `note`,
  `username`, `url`, `password`, `totp`, `collections`. Extra columns placed
  after `collections` are folded into the item's Note.
- Dashlane's own published Bitwarden→Dashlane mapping confirms the column
  names above.
- Source: https://support.dashlane.com/hc/en-us/articles/12843960410898-Import-my-data-using-the-Dashlane-CSV-template

### 1Password
- Headerless CSV via 1Password.com → Import data → CSV File. Per row the
  user picks Login / Credit Card / Secure Note / Ignore Row, then labels
  columns. Logins need username+password+website; cards need number+expiry;
  notes need a title. Values containing commas/line breaks must be quoted
  (standard CSV quoting).
- Note: 1Password 8's own CSV EXPORT is Login/Password items only, but the
  IMPORT path accepts credit cards and secure notes too.
- Sources: https://support.1password.com/import-1password-com/ ,
  https://support.1password.com/export/

## FinVault type mapping (proposal)

| FinVault kind | Bitwarden | LastPass | NordPass | Dashlane | 1Password |
| --- | --- | --- | --- | --- | --- |
| Login | type=login | login row | login row | Type=Login | Login row |
| Secure note | type=note | `http://sn` + extra | note col only | Type=Secure Note | Secure Note row |
| Card | NOT via CSV → type=note with card fields in notes | structured note in `extra` | card columns | note (extra cols → Note) | Credit Card row |
| Bank account (new) | type=login (user id + password, no URI) | login row (`http://`) | login row | Type=Login | Login row |
| ID | type=note | structured note | note | Secure Note | Secure Note row |
| Document | not exportable (binary files) — excluded, stated in UI | same | same | same | same |

Password-last-updated date (bank accounts): no vendor column exists; fold
into the note text as "Net-banking password last updated: DD/MM/YYYY".
Do NOT invent columns — importers reject or mis-map unknown headers.

## Security UX requirements (carried from the parent's scope relay)

- Plaintext, unencrypted by definition: explicit in-app warning + confirm
  before writing; the file must never transit chat or cloud sync.
- Write via Storage Access Framework (user picks the folder), filename
  timestamped, and a post-export reminder to delete the file after import
  (NordPass tells its users the same).
- CSV quoting per RFC 4180 for commas/quotes/newlines; UTF-8 without BOM
  unless a vendor requires otherwise (none documented above).
- No TOTP column population from FinVault (TOTP secrets live in notes by
  earlier interop decision); leave totp columns empty.
- No fabricated fields: unknown values stay empty, never guessed.
