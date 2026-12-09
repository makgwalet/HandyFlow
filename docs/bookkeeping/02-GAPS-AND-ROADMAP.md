# Bookkeeping — gaps and roadmap

Order follows the plan's own rule: protect the books first, then workflow, then new product. Sizes: S about a day, M a few days, L a week or more. Items marked built are in the patches; the rest are not started. Checked against the code on 9 December 2026.

## Decisions needed before the big items

| # | Decision | Why it matters | My default |
|---|---|---|---|
| D1 | Keep client books in Bookkeeping tables, or move them to Accounting ledgers (one ledger per client)? | The plan says Accounting must be the single ledger. Today Accounting holds only the practice's own books. Moving is L-XL work and touches every journal screen. | Keep as is for now; add a posting-reference layer later. Do not build a second statement/report engine in Bookkeeping. |
| D2 | Is a sole bookkeeper allowed to approve their own journal? | Maker-checker would block small practices. | Allowed with a recorded reason, as in Internal Audit. |
| D3 | VAT: do clients' books carry VAT codes (needs a tax rate table and per-line tax)? | Needed for VAT201; changes the journal shape. | Yes, date-effective rates in a table. Not reviewed by a tax practitioner. |
| D4 | Tier prices: revised table (Solo R449, Practice R1,290, Firm R3,490, Enterprise from R9,500; client and user allowances with a price per extra) | Same approach as Internal Audit: built off, prices unapproved. | Proposed only. **Server built, 0490 and revised in 0491 (off by default, prices unapproved); no screen yet. Per-tier feature gating, OCR page allowances, overage billing and the Enterprise client bands are not built.** |

## Phase 1 — protect the books (no decision needed)

| Id | Item | Fixes | Size |
|---|---|---|---|
| BK-1 | Reconcile checks: line is POSTED, on the bank's account, not already linked, amount agrees; `@Version` and a unique index on `journal_line_id` | B2, B3 | S — **built (0476)** |
| BK-2 | Safer duplicate detection: count lines instead of dropping repeats; statement file hash to refuse the same file twice; import batch record; UTF-8 | B1, B12 | M — **built (0476)**; no review queue for suspected duplicates, counting replaced it |
| BK-3 | Audit trail for import, post, reconcile, close, reopen | B5 | S — **built (0477)** |
| BK-4 | Period reopen needs a reason and is recorded; close blockers (unreconciled lines, draft journals) shown and, by setting, enforced | B6, B7 | M — **built (0477)**; blockers need a recorded note, not a hard stop, and there is no setting yet |
| BK-5 | Duplicate invoice guard per client and period | B8 | S — **built (0478)**; B9 withdrawn; needs an invoice void step later |
| BK-6 | Journal numbers unique per tenant (migration) | confirmed on a scratch database | S — **built (0478)** |

## Phase 2 — people and control

| Id | Item | Size |
|---|---|---|
| BK-7 | Client assignments (staff see only assigned clients; setting off by default) | M — **built (0479 server, 0480 screen)** |
| BK-8 | Prepare/review on journals and reconciliations with a recorded waiver (D2) | M — **journals built (0481); reconciliations built (0517)** |
| BK-9 | Granular permissions: split READ/MANAGE/ADMIN into the plan's families, grandfather existing roles | M — **first slice built (0482): journal post, month close, month reopen, billing. Remaining families not split.** |
| BK-10 | Reconciliation as a record: statement balances, variance, sign-off, history | L — **built (0483); second-person review built (0517), recorded but not a close blocker** |

## Phase 3 — close, VAT, workflow

Month-end close checklist (**first slice built, 0484: close check includes reconciliations and queries; no separate screen or manual items**); VAT codes and VAT201 schedule (D3); work queue with deadlines (**built, 0485: books-due column and a practice due day**); client document requests on the portal (**first slice built, 0486: client sees and answers the practice's requests; no file upload**); compliance calendar (**built, 0487: practice-entered deadlines per client, no statutory dates preloaded**).

## Client take-on

Opening balances from a trial balance (**built: server 0492, screen 0493 with paste or CSV upload; one balanced draft journal; no bank opening balance, **chart templates and chart import: built, server 0494, screen 0495**, **financial year end: server built, 0501 (checklist and a draft closing journal to retained earnings; no tax, depreciation or accruals; no screen yet)****).

## Bank import

A column mapper with preview for bank files with other layouts (**built, 0496: front end only; reads the file in the browser and sends the usual statement file**). Not built: fixed profiles for named banks, OFX/QIF, closing-balance check on import, unmatch, delete line, split a line over several accounts, transfers between client accounts.

## Corrections

Reverse a posted journal (**built: server 0498, screen 0500; a bank-matched journal needs its line unmatched first**). Unmatch a bank line and undo a categorisation (**built: server 0499, screen 0500**). Not built: delete a bank line, split a line over several accounts, edit a draft journal, recurring journals, journal attachments.

## Phase 4 — commercial and later

Tier limits (D4; **server built, 0490, no screen yet**), practice profitability (**built, 0489: effort and revenue, not profit**), aged debtors (**built, 0488**), management packs, then bank feeds, OCR, multi-entity and currency, automation.

## Out of scope until D1 is settled

Posting references to Accounting ledgers; subledger reconciliation; financial statements from client books.

## Portal

Clients can answer requests and send files (**built, 0515**, no virus scan, no removal of a sent file). Client reminders about open requests (**built, 0516**, off by default, email only, up to 3). Not built: deadline reminders, and anything in the portal beyond requests, invoices and time.

## Client-assignment checks: audited, no known gap

`BkClientAccessConfig` (an interceptor on `/api/v1/bookkeeping/**`, excluding the portal) checks client access for `/clients/{id}/...`, for `/{resource}/{id}/...` on bank accounts, journals, periods, invoices, time entries, service agreements and handovers, and for `?clientId=`. Bank-line actions live under `/clients/{clientId}/bank-transactions/{id}` and the service ties the line to that client. Requests that carry the client only in the body are checked in the services. An earlier version of this file listed gaps here; they were not real. Not tested against a running server: this is from reading the code.
