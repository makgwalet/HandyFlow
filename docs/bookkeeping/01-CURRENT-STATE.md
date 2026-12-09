# Bookkeeping — current state (read-only audit, 2026-12-09)

Source: reading the code in `platform/.../bookkeeping` (90 files), migrations V263 and V399, and `handyflow-web/src/pages/bookkeeping`. Compared with "Bookkeeping module" (the plan uploaded 2026-12-09). **Nothing was run**: no Maven build, no Spring start-up, no browser. Statements below are "confirmed in code" unless marked otherwise.

## What exists (confirmed in code)

| Area | What the code does |
|---|---|
| Practice profile, clients | `BkProfile`, `BkClient` (client code `CLI-0001`, soft delete, optimistic lock) |
| Per-client chart of accounts | `BkAccount`, unique per client and code |
| Bank accounts, CSV import | `BkBankAccount`, `BkStatementParser` (Date, Description, Reference, Amount; ISO or DD/MM/YYYY; whole file rejected if any line is bad) |
| Match suggestions | `getMatchCandidates`: posted journal lines on the bank's own account, within 30 days, exact first |
| Reconcile | link to an existing journal line, or create and post a balanced two-line journal |
| Bank rules, bulk categorise | `BkWorkRules` (pure, tested); rules only suggest |
| Journals | DRAFT then POSTED; each line debit or credit; must balance; account must belong to the client; period must be OPEN |
| Periods | resolved or created on first use; close, reopen (ADMIN) |
| Billing | retainer or time-and-materials agreements; invoice posts practice revenue to Accounting through `postOnceOrRecord` (idempotent, failures queued) |
| Time entries, queries, handover, portal | present; portal user sees only their own client's invoices and time (grant resolved server-side) |
| Tests | 7 backend unit tests and 2 controller tests; 3 frontend test files |

## Design fact that matters

Client books are kept **inside Bookkeeping** (`bk_accounts`, `bk_journal_entries`, `bk_journal_lines`), by design: the package notes say the Accounting module holds the practice's own books. The plan says Bookkeeping must not be a second ledger and Accounting must be the single source of truth. These two statements conflict. See decision D1 in `02-GAPS-AND-ROADMAP.md`.

## Confirmed defects and weak controls

B1, B2, B3 and B12 were fixed in patch 0476 (see `03-CHANGELOG.md`); the table is as found on 2026-12-09.

| # | Finding | Evidence |
|---|---|---|
| B1 | **Genuine repeat payments are dropped on import.** Duplicate test is same account + date + amount + description. Two real R5,000 payments with the same text on one day: the second is skipped silently, and the running balance is then wrong. | `BkBankTransactionRepository.existsDuplicate`, `importTransactions` |
| B2 | **A journal line can be allocated twice.** `reconcileTransaction` only checks the line exists for this client. It does not check the line is on the bank's account, is POSTED, is not already linked to another transaction, or that the amount agrees. | `reconcileTransaction`; `getMatchCandidates` filters linked lines but the reconcile call does not |
| B3 | **No concurrency guard on bank transactions.** `BkBankTransaction` has no `@Version`; two users reconciling at once can both succeed against one line. | entity |
| B4 | **Same person can prepare and post a journal.** Create and post both need only `BOOKKEEPING_MANAGE`; no reviewer is recorded. | `BkJournalController` |
| B5 | **No audit trail.** Nothing in the module calls `AuditTrailFacade`. Close, reopen, post, reconcile, import leave only log lines. | grep, no matches |
| B6 | **Reopen has no reason, approval or record.** ADMIN can reopen any period; `reopen()` clears who closed it and when. | `BkPeriod.reopen`, `BkPeriodController` |
| B7 | **Close does not check anything.** A period closes with unreconciled bank lines and draft journals. | `BkPeriodService.close` |
| B8 | **Retainer can be billed twice for one period.** `generateInvoice` does not look for an existing invoice for the client and period. Time-and-materials is protected (entries are marked BILLED). | `BkBillingService.generateInvoice` |
| B9 | **Revenue journal is dated today**, not the invoice or period date. | `postRevenueJournal` |
| B10 | **Any user with READ sees every client.** No client assignment exists. | no assignment code anywhere |
| B11 | **No VAT.** Invoice VAT is fixed at zero; no tax codes on journals or bank lines; no VAT201 preparation. | `BkBillingService` Javadoc |
| B12 | **Import reads the file in the server's default character set**; bank files with accents may be corrupted. | `new String(Base64...decode)` |
| B13 | Bank-account balance is moved by every import from the account's stored balance; there is no statement opening/closing balance check. | `importTransactions` |

## Not found (checked, absent)

Client assignments; reviewer or maker-checker; period close checklist; reconciliation as a record (preparer, reviewer, statement balance, variance, sign-off); split or many-to-one matching; transfers between accounts; OFX; VAT or tax codes; opening balances; recurring journals; reversals; aged debtors; financial statements; budgets; work allocation; client health; permissions finer than READ/MANAGE/ADMIN; tier or usage limits for the module.

## Unverified (needs a run)

Whether all screens work against the live API; whether `BkNumberGenerator` journal numbers are unique per tenant (the unique index `uq_bk_journal_entries_number` is on `entry_number` alone, not per tenant, while numbers come from a per-tenant sequence, so two tenants can both reach `JE-00001`). **This may fail on the second tenant's first journal.** Check on a database with two tenants before anything else.
