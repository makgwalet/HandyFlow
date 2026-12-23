# Insurance Brokerage: data, security and privacy

Tables and columns: `reference/IB_TABLES.md` (41 `insbrok_*` tables). This document explains how the data is protected. It makes no legal claim; whether the brokerage's practices meet POPIA or any other law is for the brokerage and its adviser.

## 1. The identity-number rule

The module is built so that **identity numbers do not enter it by accident**:

- Client records carry a name, type, contact fields, commission default, adviser and branch. People around a client hold **no identity number at all** (0846: "that is deliberate").
- Every free-text field (notes, reasons, references, advice text, lead notes, claim notes, document names and more) is checked with `InsBrokRules.looksLikeIdNumber`, which **refuses 13 digits in a row**. Onboarding "received" items ask for a reference to where evidence is kept, not an ID number.
- **The change history never holds** client identity numbers, contact details, free-text notes, names of people around a client, the text of contact notes, cancel reasons of leads, document file names, branch names or the CSV lines. It records field names, statuses, amounts, dates, counts and types.
- Lead "won" creates a client from name, type and contact details only; the lead's notes, expected premium and any identity number are not copied.

## 2. Change history (`insbrok_history`, V1377)

Append-only: the code has no update or delete. A row is written in the same transaction as the change it describes, so they stand or fall together; recording never blocks the change. Entity types written today: CLIENT, POLICY, SETTINGS, REPRESENTATIVE, LEAD, INSURER, STATEMENT, PRODUCT, COMMISSION_INVOICE, ONBOARDING_SETUP, CLIENT_LABEL_SETUP, AGREEMENT, EXPECTED_COMMISSION, CLAWBACK (and others added by later screens). No person behind a change (scheduler, read-only support session) shows as "The system".

- A **policy edit** records old and new values of insurer, cover, sum insured, premium, frequency, excess, commission rate and dates.
- A **client or insurer edit** records field names only (for example "Changed: contact email"), never values.
- **Splits**: a change is recorded as a count, percents and a date only, never names or ids.
- **Credit on cancel**: the cancel entry gets "(N credit note(s) raised)", a count only.
- Reading it (`GET /history`) needs manage or admin, because it shows what colleagues did. Adviser and branch limits apply to the "History" buttons on client and policy screens.

## 3. Who can see which client (summary)

Two optional company switches (both **off by default**): *adviser access* (see only clients you look after) and *branch access* (see only your branch), plus the `INSURANCEBROKERAGE_VIEW_ALL` permission. Details in `IB_04`. Anything outside a person's reach answers "not found".

## 4. The private client link (0926, 0927, 0930)

| Property | Detail |
| --- | --- |
| Secret | 256 random bits in the web address; **only its SHA-256 is stored**; shown once when made; never logged, never in the history or in an error |
| Life | Expires after 7, 30 or 90 days (chosen when made); can be **revoked** by staff at any time; "expired", "revoked", "wrong" and "client inactive" all look the same (not found) |
| Checks | Re-checked **on every call**, including downloads; rate limited per address; responses are `Cache-Control: no-store` |
| Page | Read-only (GET only); no sign-in; shows the client's own policies, commission invoices (balances) and files that staff **chose to share**, and fees only if staff ticked "Show fees" on that link |
| Never shown | Commission rates, adviser, notes, cancel reasons, contact details, ID numbers, ledger detail, splits, storage keys, uploader names, fee notes or waive reasons |
| Public paths | Listed in `SecurityConfig`'s permit-all group, the rate-limit filter (`brokerage:clientlink`), and pinned in `PublicPathsPinnedTest` |

## 5. Policy documents (0927)

- Private until a staff member ticks **share with client**; sharing and un-sharing are recorded in history by **document type only**, never the file name (the name may hold personal detail).
- Six types: SCHEDULE, CERTIFICATE, INVOICE, ENDORSEMENT, VALUATION, OTHER. Maximum 15 MB. File names containing 13 digits in a row are refused. Downloads are sent as attachments with `nosniff` and `no-store`. Files are stored through `FileStorageService` and checked with `FileSignatureRules` (content, not name).
- Limited to policies of clients the caller may see; manage or admin to upload, share or delete.

## 6. Money data

- The commission invoice is the only ledger posting path; posting uses `postOnceOrRecord` with its own key so a retry cannot post twice, and a missing account **records a failure for the accountant** instead of blocking or guessing.
- Credit notes and payments are database-locked or append-only (credit notes: error 23514 on change or delete; payments: one row each).
- Payments to a bank account only if the account is linked to the ledger; a repeat of the same amount on one invoice within 2 minutes is refused.
- The **adviser statement** never names a client when the person opening it cannot see every client; its CSV is named by month only, never by adviser, and cells starting `= + - @` are neutralised.

## 7. What is not stored

Insurer statement CSV files (only the lines; the history says "N lines added from a file"), mailbox content (contact notes are typed), bank card data, and any quote figure inside history.

## 8. Threats considered

| Concern | Control |
| --- | --- |
| An adviser seeing another adviser's clients or income | Adviser/branch scope on every list and record; statement for non-see-all only their own and without client names |
| A client link leaking | Secret stored hashed, expiry, revoke, rate limit, per-call recheck, no-store, minimal fields |
| ID numbers in notes | 13-digit refusal on all free text; history stores no free text |
| Edited commission history | Agreements ended not edited; clawbacks withdrawn not deleted; credit notes locked; history append-only |
| Double posting | Posting key per payment and per credit note; 2-minute repeat guard |
| A deleted file revealing names | History records type only |
