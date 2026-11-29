# HandyFlow Accounting Module — Functional & QA Documentation

Nov 29, 2026 · @Thabang

## 1. What the module is

The Accounting module is HandyFlow's double-entry general ledger. Every other module that moves money (invoicing, accounts payable, expenses, fixed assets, payroll and more) ends up here as balanced journals, and the financial reports and VAT returns are built from those journals.

**Who uses it.** Bookkeepers and accountants who post and review journals, reconcile banks and close the month. Finance managers who read reports and approve write-offs. Business owners who read the dashboard. External accountants who get read access through the accountant portal and the audit pack.

**Where it sits.** Code lives in `platform/.../accounting` (11 controllers, about 157 endpoints, about 60 services and rule classes). Screens live in `handyflow-web/src/pages/accounting`, opened at `/accounting/:section`.

**Boundaries.**

- Accounting may depend on invoicing, never the reverse. Invoicing publishes events (invoice issued, payment recorded, receipt, refund, credit note, write-off) and accounting listens and posts. The one thing invoicing needs back from accounting, whether a VAT period is still open, goes through a small interface, `WriteOffPeriodCheck`.
- Every record is tenant-scoped. All amounts are rand, `NUMERIC(15,2)`.
- Dates are the company's own calendar days (default Africa/Johannesburg), not the server's zone.
- Responses use one envelope: `{ "success": true, "message": "...", "data": ..., "timestamp": "..." }`.

**Core ideas to hold on to.**

1. A journal must balance (debits equal credits) and has a status: `DRAFT`, `POSTED` or `REVERSED`.
2. A posted journal is never edited. It is reversed by a new equal-and-opposite journal.
3. The person who made a journal cannot post it. System journals from approved source documents carry no maker and are posted by the system.
4. Journals created by other modules carry a source key (for example `invoicing:invoice-issued:{id}`), so a redelivered event can never post twice.
5. A period lock stops any journal dated on or before the lock date.

## 2. Functions and features

Twelve feature areas. Each row says what it does and the rule QA should know.

| Area | What it does | Key rules |
| --- | --- | --- |
| Chart of accounts | 47 standard South African accounts are seeded on first use. Add custom accounts, edit, switch off, see balances as at a date. | A standard account keeps its code and type. An account with journals or an opening balance keeps its type. A standard account, or one with a balance, cannot be switched off. |
| Journals | Create, edit (drafts only), post, reverse, discard. Filter by status, search text, account. Attach supporting documents. | Must balance. Maker cannot post. A reversal is made as a draft for someone else to post. Attachments: PDF, PNG, JPEG, CSV or xlsx, up to 5 MB, removable only while the journal is a draft. |
| Posting from other modules | Invoice issued, payment, receipt, refund, credit note and bad-debt journals are posted automatically from events. | One journal per source key. A failure goes to **Posting problems** where it can be retried or dismissed with a reason. |
| Banking | Bank accounts linked to a ledger account. Add lines by hand or import a CSV. Match a line to a journal line, or book it by creating a journal. Undo a match or a booking. Delete a wrongly imported line. Bank rules suggest and apply matches. | Bank journals are type `BANK`, not manual. A CSV balance column is the statement balance; a break in the running balance is a warning, not an error. Duplicate lines are skipped. A bank account cannot be closed with unreconciled lines. |
| Bank reconciliation | Statement against ledger, unmatched items, sign-off up to a statement date, reopen the latest sign-off. | Sign-off and reopen need their own permission. Matched lines in a signed-off period cannot be unmatched. |
| Opening balances and set-up | Financial-year start month, go-live date, one take-on journal for opening balances, bank opening balances. | Take-on can be done once. It must balance. |
| Period lock and month-end | Lock date stops postings on or before it. Month-end checklist (automatic checks and five manual confirmations) then close. Reopen needs a reason of 10 or more characters and its own permission. | Close is blocked while drafts, posting problems or unsigned bank accounts exist, or the trial balance does not balance. |
| VAT | VAT periods (one open at a time), VAT201 worked out from the ledger plus saved entries for boxes the ledger cannot supply, attach, close, reopen. | Close needs the period to have ended and a VAT201 attached. Any change to saved entries removes the attachment. Output VAT is account 2100; input VAT is every asset account with subtype VAT. |
| Reports | Profit and loss (with comparative), balance sheet, trial balance, general ledger, cash flow, drill-down, aged debtors, monthly summary, AR reconciliation. PDF for five of them. Dashboard position. | Balance sheet and trial balance are as at a date and cumulative. Profit and loss runs from the financial-year start; at a new year it resets and a row "Transferred to retained earnings" appears. |
| Fixed assets | Register, monthly depreciation as a draft journal, disposal, register against ledger reconciliation. | Adding an asset posts nothing; the cost comes in by journal or take-on. The depreciation journal is a draft for a different person to post. |
| Budgets and cash forecast | Budgets with lines, copy from actuals, activate, close, variance against actuals. 13-week cash forecast with manual items. | The forecast subtracts credit notes and written-off amounts from open invoices. |
| Analysis and groups | Cost centres, profitability, tag rules, recurring journals, consolidation across a group of companies with mappings and eliminations, audit pack ZIP with manifest and verify. | Recurring journals are made as drafts by a daily job at 06:30 SAST. Group parent can read members' accounts only after the member joins with an invitation code. |

### Bad-debt write-off (newest feature)

Lives in invoicing for the request and approval, and in accounting for the journals.

1. A person with the credit-note issue permission asks to write off all or part of an open invoice, with a reason, and says whether the debt was sold.
2. A different person with the credit-note approve permission approves it. The invoice balance drops at once and the status becomes `WRITTEN_OFF` when nothing is left.
3. Accounting posts: Dr Bad Debts 5230 (ex-VAT part), Dr VAT Bad-Debt Relief 1310 (VAT part), Cr Accounts Receivable 1100 (whole amount). Accounts 1310 and 4130 are created the first time they are needed.
4. VAT relief applies only when the company accounts for VAT on the invoice basis, the invoice charged VAT, the debt was not sold, and the write-off is within the time limit (5 years until confirmed with a tax adviser). The VAT part is the invoice's VAT share after credit notes.
5. A write-off can be reversed while its VAT period is open and nothing has been recovered.
6. Money recovered later is recorded as a recovery: Dr Bank, Cr Bad Debts Recovered 4130, Cr VAT Bad-Debt Relief 1310 for the VAT share.

## 3. Roles, permissions and approvals

Every endpoint is protected by one permission. Grant the permission to a role in the Security module.

| Permission | What it allows |
| --- | --- |
| `ACCOUNTING_READ` | See accounts, journals, bank lines, reports, VAT, dashboard. Download PDFs and attachments. |
| `ACCOUNTING_MANAGE` | Create and edit accounts and drafts, import bank lines, match and reconcile, set up VAT periods, budgets, cost centres, fixed assets, recurring journals, month-end confirmations. |
| `ACCOUNTING_ADMIN` | Post and reverse journals, edit and switch accounts on and off, lock a period, close a month or VAT period, take-on and financial year, retry or dismiss posting problems, invoice-ledger repair, group set-up, activate or close budgets, apply tag rules. |
| `ACCOUNTING_PERIOD_REOPEN` | Reopen a locked period or a closed VAT period (reason required). |
| `ACCOUNTING_RECON_SIGNOFF` | Sign off or reopen a bank reconciliation. |
| `INVOICE_READ` | See write-offs. |
| `CREDIT_NOTE_ISSUE` | Ask for a write-off. |
| `CREDIT_NOTE_APPROVE` | Approve, reject or reverse a write-off. |
| `INVOICE_PAYMENT` | Record money recovered on a written-off invoice. |
| `SETTINGS_MANAGE` | Change write-off settings (VAT basis, claim time limit). |

The bank-account list is also readable with `AP_READ`, `AP_MANAGE`, `BILLING_READ`, `EXPENSES_ADMIN`, `INVOICE_PAYMENT` or `INVOICE_REFUND`, because other screens need it.

**Two-person rules (maker-checker).**

- A journal made by one person is posted by another. The API answers 409 or 400 with the reason.
- A reversal and a depreciation run are drafted by one person and posted by another.
- A write-off is approved by someone other than the person who asked. The server enforces it; the screen also hides Approve for the asker.
- A credit note over R 5,000 (including VAT) waits for approval under the default rule.

**Suggested test users.** Four users cover every case: a **Preparer** (`ACCOUNTING_READ`, `ACCOUNTING_MANAGE`, `CREDIT_NOTE_ISSUE`), an **Approver** (adds `ACCOUNTING_ADMIN`, `CREDIT_NOTE_APPROVE`, `INVOICE_PAYMENT`), a **Reader** (`ACCOUNTING_READ`, `INVOICE_READ` only) and a **Reopener** (adds `ACCOUNTING_PERIOD_REOPEN`, `ACCOUNTING_RECON_SIGNOFF`).

## 4. Data model and migrations

**Main tables.** All carry `tenant_id`; most have soft delete (`deleted_at`).

| Table | Holds |
| --- | --- |
| `acc_accounts` | Chart of accounts: code, name, type (ASSET, LIABILITY, EQUITY, INCOME, EXPENSE), subtype, system flag, active flag. |
| `acc_journal_entries` | Journal header: number, entry date, description, reference, type (MANUAL, INVOICE, PAYMENT, BANK, DEPRECIATION, ADJUSTMENT, VAT), status, maker, source key. A unique index on the live source key is the backstop against double posting. |
| `acc_journal_lines` | Debit or credit per account, optional cost centre. |
| `acc_journal_attachments` | Supporting documents on a journal (V983). |
| `acc_bank_accounts` | Bank account, linked ledger account, opening balance, low-balance threshold, active flag. |
| `acc_bank_transactions` | Statement lines: date, amount, type (CREDIT = in, DEBIT = out), balance after, bank-supplied balance (V984), matched journal line. |
| `acc_bank_reconciliations`, `acc_bank_rules` | Sign-offs and matching rules. |
| `acc_vat_periods` | VAT period with status OPEN or CLOSED, attached VAT201 result. |
| `acc_posting_failures` | Postings that failed, with the stored request so they can be retried. |
| `acc_close_confirmations` | Manual month-end confirmations. |
| `invoice_write_offs` | One row per write-off (V985): amount, VAT part, relief decision and reason, debt-sold flag, status REQUESTED, APPROVED, REJECTED or REVERSED, who asked and decided, amount recovered. Unique on invoice and sequence. |
| `invoice_write_off_settings` | Per company: VAT payments basis (default false) and relief years (default 5). |

`invoices` gained `written_off_amount` and `written_off_recovered`, and its status check now allows `WRITTEN_OFF`. An invoice's outstanding balance is total less paid, credited and written off.

**Migrations added by this work:** V983 journal attachments, V984 bank statement balance, V985 invoice write-offs. Earlier relevant ones include V20 (module), V386 (posting failures), V387 (period lock), V393 (bank sign-off and rules), V450 (VAT settings). The dev database reports version 999, which is not in the repository; Flyway runs with out-of-order on, so check where it came from before release.

**Source keys.** Format `module:event:id`. Examples:

- `invoicing:invoice-issued:{invoiceId}`
- `invoicing:invoice-writeoff:{invoiceId}:{seq}` and `...-writeoff-reversal:...`
- `invoicing:invoice-writeoff-recovery:{recoveryId}`

**Account codes the automatic postings rely on.**

| Code | Account | Used for |
| --- | --- | --- |
| 1100 | Accounts Receivable | Invoice issue, payments, credit notes, write-offs |
| 1300 | VAT Input (Claimable) | Input VAT (any asset account with subtype VAT counts) |
| 1310 | VAT Bad-Debt Relief | Created on first write-off; counts as input VAT |
| 2100 | VAT Output (Payable) | Output VAT |
| 4000 | Revenue | Default income; 4010, 4020, 4030 split by kind of sale |
| 4130 | Bad Debts Recovered | Created on first recovery |
| 5230 | Bad Debts | Write-off expense |
| 3020 / 3040 | Retained Earnings / Current Year Earnings | Year roll-over on the balance sheet |

## 5. Endpoint contracts

157 endpoints, listed by area. Paths are under `/api/v1/accounting` except the write-offs in 5.11, which are under `/api/v1/invoicing`. In the Permission column `A_READ` means `ACCOUNTING_READ`, `A_MANAGE` means `ACCOUNTING_MANAGE`, `A_ADMIN` means `ACCOUNTING_ADMIN`, `A_PERIOD_REOPEN` means `ACCOUNTING_PERIOD_REOPEN` and `A_RECON_SIGNOFF` means `ACCOUNTING_RECON_SIGNOFF`.

**Conventions for every endpoint**

- Auth: bearer token. The tenant comes from the token. No permission gives HTTP 403.
- Success body: `{ "success": true, "message": "...", "data": <response>, "timestamp": "..." }`. File endpoints return the bytes.
- Dates are `YYYY-MM-DD`; report and list dates are query parameters; money is a decimal number with two places.
- Lists that page return `{ content: [...], totalElements, totalPages, number, size }`. `size` is capped at 200.
- Errors: 400 for a rule broken (the message says which), 404 for an unknown or other-tenant id, 409 for a state conflict (already posted, wrong status, same person approving), 403 for permission.
- Any POST, PUT or PATCH may carry an Idempotency-Key header; a repeat with the same key returns the first result instead of acting twice.

### 5.1 Accounts, journals, attachments

| Method | Path | Permission | Request | Response |
| --- | --- | --- | --- | --- |
| GET | `/accounts` | A\_READ |  | \[AccountResponse\] |
| GET | `/accounts/type/{type}` | A\_READ |  | \[AccountResponse\] |
| GET | `/accounts/balances` | A\_READ | ?asAt | \[AccountBalanceResponse\] |
| PUT | `/accounts/{id}` | A\_ADMIN | UpdateAccountRequest | AccountResponse |
| POST | `/accounts/{id}/deactivate` | A\_ADMIN |  | AccountResponse |
| POST | `/accounts/{id}/activate` | A\_ADMIN |  | AccountResponse |
| POST | `/accounts` | A\_MANAGE | CreateAccountRequest | AccountResponse |
| GET | `/journal-entries` | A\_READ | ?status,q,accountId,page,size | Page of JournalEntryResponse |
| POST | `/journal-entries` | A\_MANAGE | CreateJournalEntryRequest | JournalEntryResponse |
| PUT | `/journal-entries/{id}` | A\_MANAGE | CreateJournalEntryRequest | JournalEntryResponse |
| POST | `/journal-entries/{id}/post` | A\_ADMIN |  | JournalEntryResponse |
| POST | `/journal-entries/{id}/reverse` | A\_ADMIN |  | JournalEntryResponse |
| DELETE | `/journal-entries/{id}` | A\_MANAGE |  | Void |
| GET | `/journal-entries/{id}/attachments` | A\_READ |  | \[JournalAttachmentResponse\] |
| POST | `/journal-entries/{id}/attachments` | A\_MANAGE | multipart file | JournalAttachmentResponse |
| GET | `/journal-entries/{id}/attachments/{attachmentId}/download` | A\_READ |  | bytes |
| DELETE | `/journal-entries/{id}/attachments/{attachmentId}` | A\_MANAGE |  | Void |

### 5.2 Period lock, posting problems, invoice-ledger repair

| Method | Path | Permission | Request | Response |
| --- | --- | --- | --- | --- |
| GET | `/period-lock` | A\_READ |  | PeriodLockResponse |
| POST | `/period-lock` | A\_ADMIN | LockPeriodRequest | PeriodLockResponse |
| POST | `/period-lock/reopen` | A\_PERIOD\_REOPEN | ReopenPeriodRequest | PeriodLockResponse |
| GET | `/posting-failures` | A\_READ | ?status (OPEN, RESOLVED, DISMISSED, ALL) | \[PostingFailureResponse\] |
| GET | `/posting-failures/count` | A\_READ |  | number |
| POST | `/posting-failures/{id}/retry` | A\_ADMIN |  | PostingFailureResponse |
| POST | `/posting-failures/{id}/dismiss` | A\_ADMIN | DismissPostingFailureRequest | PostingFailureResponse |
| GET | `/invoice-ledger-repair` | A\_READ |  | Preview |
| POST | `/invoice-ledger-repair/approve` | A\_ADMIN | RepairApprovalRequest | Approval |
| POST | `/invoice-ledger-repair/{approvalId}/run` | A\_ADMIN |  | Result |

### 5.3 Bank accounts and statement lines

| Method | Path | Permission | Request | Response |
| --- | --- | --- | --- | --- |
| GET | `/bank-accounts` | read-type permissions (see section 3) | ?includeClosed | \[BankAccountResponse\] |
| POST | `/bank-accounts` | A\_MANAGE | CreateBankAccountRequest | BankAccountResponse |
| PUT | `/bank-accounts/{id}` | A\_MANAGE | UpdateBankAccountRequest | BankAccountResponse |
| POST | `/bank-accounts/{id}/close` | A\_MANAGE |  | BankAccountResponse |
| POST | `/bank-accounts/{id}/reopen` | A\_MANAGE |  | BankAccountResponse |
| PUT | `/bank-accounts/{id}/link-account` | A\_MANAGE | LinkBankAccountRequest | BankAccountResponse |
| PUT | `/bank-accounts/{id}/low-balance-threshold` | A\_MANAGE | SetLowBalanceThresholdRequest | BankAccountResponse |
| GET | `/bank-accounts/{id}/transactions` | A\_READ | ?q,reconciled,page,size | Page of BankTransactionResponse |
| POST | `/bank-accounts/{id}/transactions` | A\_MANAGE | AddBankTransactionRequest | BankAccountResponse |
| POST | `/bank-accounts/{id}/transactions/import` | A\_MANAGE | ImportBankTransactionsRequest | ImportBankTransactionsResponse |
| GET | `/bank-accounts/{id}/transactions/{txId}/match-candidates` | A\_READ |  | \[MatchCandidateResponse\] |
| POST | `/bank-accounts/{id}/transactions/{txId}/reconcile` | A\_MANAGE | ReconcileRequest | BankTransactionResponse |
| POST | `/bank-accounts/{id}/transactions/{txId}/reconcile-new` | A\_MANAGE | ReconcileWithNewJournalRequest | BankTransactionResponse |
| POST | `/bank-accounts/{id}/transactions/{txId}/unreconcile` | A\_MANAGE |  | BankTransactionResponse |
| POST | `/bank-accounts/{id}/transactions/{txId}/undo-booking` | A\_MANAGE |  | UndoBookingResponse |
| DELETE | `/bank-accounts/{id}/transactions/{txId}` | A\_MANAGE |  | BankAccountResponse |

### 5.4 Bank reconciliation and rules

| Method | Path | Permission | Request | Response |
| --- | --- | --- | --- | --- |
| GET | `/bank-accounts/{id}/reconciliation` | A\_READ |  | BankReconciliationReport |
| GET | `/bank-accounts/{id}/reconciliations` | A\_READ |  | \[BankReconciliationResponse\] |
| POST | `/bank-accounts/{id}/reconciliations` | A\_RECON\_SIGNOFF | SignOffBankReconciliationRequest | BankReconciliationResponse |
| POST | `/bank-reconciliations/{id}/reopen` | A\_RECON\_SIGNOFF | ReopenBankReconciliationRequest | BankReconciliationResponse |
| GET | `/bank-rules` | A\_READ |  | \[BankRuleResponse\] |
| POST | `/bank-rules` | A\_MANAGE | BankRuleRequest | BankRuleResponse |
| PUT | `/bank-rules/{id}` | A\_MANAGE | BankRuleRequest | BankRuleResponse |
| DELETE | `/bank-rules/{id}` | A\_MANAGE |  | Void |
| GET | `/bank-accounts/{id}/rules/preview` | A\_READ |  | \[RuleSuggestionResponse\] |
| POST | `/bank-accounts/{id}/rules/apply` | A\_MANAGE | ApplyBankRulesRequest | ApplyBankRulesResponse |

### 5.5 VAT periods and VAT201

| Method | Path | Permission | Request | Response |
| --- | --- | --- | --- | --- |
| GET | `/vat-periods` | A\_READ |  | \[VatPeriodResponse\] |
| POST | `/vat-periods` | A\_MANAGE | CreateVatPeriodRequest | VatPeriodResponse |
| GET | `/vat-periods/{id}/vat201` | A\_READ |  | Vat201ReturnResponse |
| PUT | `/vat-periods/{id}/vat201-entries` | A\_MANAGE | Entries (the boxes the ledger cannot supply) | Vat201ReturnResponse |
| POST | `/vat-periods/{id}/attach-vat201` | A\_MANAGE |  | VatPeriodResponse |
| POST | `/vat-periods/{id}/close` | A\_ADMIN |  | VatPeriodResponse |
| POST | `/vat-periods/{id}/reopen` | A\_PERIOD\_REOPEN | ReopenVatPeriodRequest | VatPeriodResponse |

### 5.6 Reports and dashboard

`from` and `to` are dates. Trial balance and balance sheet are as at `to`.

| Method | Path | Permission | Query | Response |
| --- | --- | --- | --- | --- |
| GET | `/reports/vat201` | A\_READ | from, to | Vat201Response |
| GET | `/reports/profit-and-loss` | A\_READ | from, to | FinancialReportResponse |
| GET | `/reports/profit-and-loss/comparative` | A\_READ | from, to, compare (PRIOR\_PERIOD or prior year) | ComparativeReportResponse |
| GET | `/reports/general-ledger` | A\_READ | accountCode, from, to | GeneralLedgerResponse |
| GET | `/reports/trial-balance` | A\_READ | from (optional), to | FinancialReportResponse |
| GET | `/reports/balance-sheet` | A\_READ | from (optional), to | FinancialReportResponse |
| GET | `/reports/cash-flow` | A\_READ | from, to | CashFlowResponse |
| GET | `/reports/drill-down` | A\_READ | accountCode, from, to | AccountDrillDownResponse |
| GET | `/reports/ar-aging` | A\_READ | none (as at today) | AgingReportResponse |
| GET | `/reports/monthly-summary` | A\_READ | months | \[MonthlySummaryResponse\] |
| GET | `/reports/ar-reconciliation` | A\_READ |  | ArReconciliationResponse |
| GET | `/reports/ar-reconciliation/unposted` | A\_READ |  | UnpostedInvoiceResponse |
| GET | `/dashboard/position` | A\_READ |  | DashboardPositionResponse |
| GET | `/reports/profit-and-loss/pdf`, `/balance-sheet/pdf`, `/trial-balance/pdf`, `/vat201/pdf`, `/ar-aging/pdf` | A\_READ | as the report | PDF bytes |

### 5.7 Set-up and month-end

| Method | Path | Permission | Request | Response |
| --- | --- | --- | --- | --- |
| GET | `/setup` | A\_READ |  | AccountingSetupResponse |
| PUT | `/setup/financial-year` | A\_ADMIN | FinancialYearRequest | AccountingSetupResponse |
| POST | `/setup/take-on` | A\_ADMIN | TakeOnRequest | JournalEntryResponse |
| PUT | `/setup/bank-accounts/{id}/opening-balance` | A\_ADMIN | BankOpeningBalanceRequest | AccountingSetupResponse |
| GET | `/month-end` | A\_READ |  | MonthEndChecklistResponse |
| POST | `/month-end/confirmations` | A\_MANAGE | ConfirmCloseStepRequest | MonthEndChecklistResponse |
| DELETE | `/month-end/confirmations` | A\_MANAGE | ?stepKey | MonthEndChecklistResponse |
| POST | `/month-end/close` | A\_ADMIN | CloseMonthRequest | PeriodLockResponse |

### 5.8 Fixed assets, budgets, cash forecast

| Method | Path | Permission | Request | Response |
| --- | --- | --- | --- | --- |
| GET | `/fixed-assets` | A\_READ |  | \[Asset\] |
| POST | `/fixed-assets` | A\_MANAGE | asset details | Asset |
| PUT | `/fixed-assets/{id}` | A\_MANAGE | asset details | Asset |
| GET | `/fixed-assets/depreciation/preview` | A\_READ | ?month | Preview |
| POST | `/fixed-assets/depreciation/run` | A\_MANAGE | RunRequest | Run |
| GET | `/fixed-assets/depreciation/runs` | A\_READ |  | \[Run\] |
| POST | `/fixed-assets/{id}/dispose` | A\_MANAGE | DisposeRequest | Disposal |
| GET | `/fixed-assets/reconciliation` | A\_READ |  | \[ReconRow\] |
| GET | `/budgets` | A\_READ |  | \[BudgetSummary\] |
| POST | `/budgets` | A\_MANAGE | CreateBudget | BudgetSummary |
| GET | `/budgets/{id}` | A\_READ |  | BudgetDetail |
| PUT | `/budgets/{id}/lines` | A\_MANAGE | SetLines | BudgetDetail |
| POST | `/budgets/{id}/copy-actuals` | A\_MANAGE |  | BudgetDetail |
| POST | `/budgets/{id}/activate` | A\_ADMIN |  | BudgetSummary |
| POST | `/budgets/{id}/close` | A\_ADMIN |  | BudgetSummary |
| DELETE | `/budgets/{id}` | A\_MANAGE |  | Void |
| GET | `/budgets/{id}/vs-actual` | A\_READ |  | VarianceReport |
| GET | `/cash-forecast` | A\_READ | ?customerDelayDays, overdueReceiptInDays, overduePayInDays, collectPercent, lowBalance | ForecastResponse |
| GET | `/cash-forecast/items` | A\_READ |  | \[ItemResponse\] |
| POST | `/cash-forecast/items` | A\_MANAGE | ItemRequest | ItemResponse |
| DELETE | `/cash-forecast/items/{id}` | A\_MANAGE |  | Void |

### 5.9 Cost centres, profitability, tag rules, recurring journals

| Method | Path | Permission | Request | Response |
| --- | --- | --- | --- | --- |
| GET | `/cost-centres` | A\_READ |  | \[CostCentre\] |
| POST | `/cost-centres` | A\_MANAGE | Save | CostCentre |
| PUT | `/cost-centres/{id}` | A\_MANAGE | Save | CostCentre |
| POST | `/cost-centres/{id}/active` | A\_MANAGE | SetActive | CostCentre |
| GET | `/cost-centres/report` | A\_READ | ?rollUp,kind | ByCentreReport |
| GET | `/cost-centres/{id}/lines` | A\_READ |  | CentreDetail |
| GET | `/profitability` | A\_READ | ?kind,rollUp | View |
| GET | `/profitability/{centreId}/trend` | A\_READ |  | Trend |
| GET | `/tag-rules` | A\_READ |  | \[Rule\] |
| POST | `/tag-rules` | A\_MANAGE | RuleSave | Rule |
| POST | `/tag-rules/{id}/active` | A\_MANAGE | SetActive | \[Rule\] |
| DELETE | `/tag-rules/{id}` | A\_MANAGE |  | \[Rule\] |
| POST | `/tag-rules/apply` | A\_ADMIN | ApplyRequest (apply=false previews) | ApplyResult |
| GET | `/recurring-journals` | A\_READ |  | \[Response\] |
| POST | `/recurring-journals` | A\_MANAGE | CreateRequest | Response |
| POST | `/recurring-journals/{id}/pause`, `/resume`, `/end` | A\_MANAGE |  | Response |
| POST | `/recurring-journals/{id}/run-now` | A\_MANAGE |  | RunResult |

### 5.10 Groups and audit pack

The audit pack endpoints need both `ACCOUNTING_READ` and `AUDIT_ADMIN`.

| Method | Path | Permission | Request | Response |
| --- | --- | --- | --- | --- |
| POST | `/audit-pack` | A\_READ + AUDIT\_ADMIN | { from, to, engagementId } | ZIP bytes |
| GET | `/audit-pack/runs` | A\_READ + AUDIT\_ADMIN |  | \[RunInfo\] |
| GET | `/audit-pack/runs/{id}/manifest` | A\_READ + AUDIT\_ADMIN |  | JSON text |
| POST | `/audit-pack/runs/{id}/verify` | A\_READ + AUDIT\_ADMIN |  | Verification (does the rebuilt pack still match) |
| GET | `/group` | A\_READ |  | GroupInfo |
| POST | `/group` | A\_ADMIN | CreateGroup | GroupInfo |
| DELETE | `/group` | A\_ADMIN |  | none |
| POST | `/group/invites` | A\_ADMIN | CreateInvite | InviteCreated (code shown once, valid 7 days) |
| GET | `/group/invites` | A\_ADMIN |  | \[Invite\] |
| DELETE | `/group/invites/{id}` | A\_ADMIN |  | none |
| POST | `/group/join` | A\_ADMIN | JoinRequest | GroupInfo |
| POST | `/group/leave` | A\_ADMIN |  | none |
| DELETE | `/group/members/{tenantId}` | A\_ADMIN |  | none |
| PUT | `/group/members/{tenantId}/ownership` | A\_ADMIN | SetOwnership | GroupInfo |
| GET | `/group/members/{tenantId}/accounts` | A\_READ |  | \[AccountRef\] |
| GET | `/group/mappings` | A\_READ |  | \[Mapping\] |
| PUT | `/group/mappings` | A\_ADMIN | MapRequest | \[Mapping\] |
| DELETE | `/group/mappings/{id}` | A\_ADMIN |  | \[Mapping\] |
| GET | `/group/eliminations` | A\_READ |  | \[Elimination\] |
| POST | `/group/eliminations` | A\_ADMIN | EliminationRequest | \[Elimination\] |
| DELETE | `/group/eliminations/{id}` | A\_ADMIN |  | \[Elimination\] |
| GET | `/group/report` | A\_READ |  | consolidated Report (parent only) |

### 5.11 Bad-debt write-offs (under `/api/v1/invoicing`)

| Method | Path | Permission | Request | Response |
| --- | --- | --- | --- | --- |
| GET | `/write-offs` | INVOICE\_READ | ?status | \[WriteOff\] |
| GET | `/write-offs/invoice/{invoiceId}` | INVOICE\_READ |  | \[WriteOff\] |
| POST | `/write-offs/invoice/{invoiceId}` | CREDIT\_NOTE\_ISSUE | { amount, reason, debtSold } | WriteOff (201) |
| POST | `/write-offs/{id}/approve` | CREDIT\_NOTE\_APPROVE |  | WriteOff |
| POST | `/write-offs/{id}/reject` | CREDIT\_NOTE\_APPROVE | { note } | WriteOff |
| POST | `/write-offs/{id}/reverse` | CREDIT\_NOTE\_APPROVE | { note } | WriteOff |
| POST | `/write-offs/invoice/{invoiceId}/recoveries` | INVOICE\_PAYMENT | { amount, bankAccountId, receivedOn, reference } | \[WriteOff\] |
| GET | `/write-offs/settings` | SETTINGS\_MANAGE or INVOICE\_READ |  | { vatPaymentsBasis, reliefYears } |
| PUT | `/write-offs/settings` | SETTINGS\_MANAGE | { vatPaymentsBasis, reliefYears } | { vatPaymentsBasis, reliefYears } |

### 5.12 Request bodies you will test most

| Request | Fields |
| --- | --- |
| CreateJournalEntryRequest | entryDate (required), description (required), reference, entryType, lines\[\] (required; each amount at most 2 decimal places; accounts must be active; entryType one of MANUAL, INVOICE, PAYMENT, BANK, DEPRECIATION, ADJUSTMENT, VAT). Line: accountId (required), description, debitAmount, creditAmount, costCentreId. |
| CreateAccountRequest | accountCode, accountName, accountType (ASSET, LIABILITY, EQUITY, INCOME, EXPENSE), accountSubtype, description. |
| CreateBankAccountRequest | bankName, accountName, accountNumber, branchCode, accountType. |
| AddBankTransactionRequest | transactionDate, description, reference, amount, transactionType (CREDIT or DEBIT). |
| ImportBankTransactionsRequest | csvBase64: the CSV file, base64 encoded. Response: imported, skippedDuplicates, failed, errors\[\], newBalance, warnings\[\]. |
| ReconcileRequest | journalLineId. |
| ReconcileWithNewJournalRequest | otherAccountId, description. |
| CreateVatPeriodRequest | periodStart, periodEnd. |
| LockPeriodRequest | lockedThrough, note. ReopenPeriodRequest: lockedThrough, reason (10 or more characters). |
| TakeOnRequest | goLiveDate, lines\[\]: accountId, debitAmount, creditAmount. |
| FinancialYearRequest | startMonth (1 to 12). |
| BankOpeningBalanceRequest | amount, asAt. |
| SignOffBankReconciliationRequest | periodEnd, note. |
| BankRuleRequest | name, bankAccountId, direction, matchText, matchField, minAmount, maxAmount, otherAccountId, description, priority, active. |
| ConfirmCloseStepRequest | periodEnd, stepKey (ACCRUALS, PAYROLL, DEPRECIATION, DEBTORS, CREDITORS), note. CloseMonthRequest: periodEnd, note. |
| DismissPostingFailureRequest | note (the reason). RepairApprovalRequest: reason. |
| WriteOff response | id, invoiceId, invoiceNumber, seq, amount, vatAmount, reliefClaimed, reliefNote, debtSold, reason, status, requestedBy, requestedAt, decidedBy, decidedAt, decisionNote, writtenOffOn, recovered, recoveredVat. |

**Example: create a journal**

```json
POST /api/v1/accounting/journal-entries
{
  "entryDate": "2026-11-30",
  "description": "Office rent November",
  "reference": "RENT-11",
  "entryType": "MANUAL",
  "lines": [
    { "accountId": "<5120 Rent Expense id>", "debitAmount": 8000.00 },
    { "accountId": "<1020 Bank id>", "creditAmount": 8000.00 }
  ]
}
```

Result: a `DRAFT` journal with a number. Someone else calls `POST /journal-entries/{id}/post` and it becomes `POSTED`.

**Example: ask for a write-off**

```json
POST /api/v1/invoicing/write-offs/invoice/{invoiceId}
{ "amount": 300.00, "reason": "Customer untraceable", "debtSold": false }
```

Result 201 with status `REQUESTED`. Errors: 400 `INVALID_WRITE_OFF` (amount above balance, no reason, invoice not open, another request waiting), 409 `WRITE_OFF_NOT_APPROVABLE` (same person approving, or wrong status), 409 `WRITE_OFF_STALE` (balance changed since asked), 409 `WRITE_OFF_NOT_REVERSIBLE` (VAT period closed or money already recovered), 400 `INVALID_RECOVERY`.

## 6. Events, integrations and posting rules

Invoicing and the bad-debt flow publish events. Accounting listens, builds a balanced journal, and posts it once under the event's source key. Each listener catches its own errors: a failure is written to **Posting problems** (`acc_posting_failures`) instead of being lost, and the period lock is never bypassed.

| Event (from invoicing) | Journal posted | Date used |
| --- | --- | --- |
| Invoice issued | Dr 1100 Receivable (total); Cr income accounts (subtotal, split 4000, 4010, 4020, 4030 by kind of line); Cr 2100 VAT Output (VAT). | Day the invoice was issued, in the company's zone. |
| Payment recorded, Receipt recorded | Dr the linked bank ledger account; Cr 1100. | Date received. |
| Refund issued | Dr 1100 Receivable (the customer's credit is used up); Cr the bank ledger account. | Refund date. |
| Credit note issued | Mirrors the original invoice journal: a full credit reverses it exactly; an amount-only credit is spread pro rata over the lines actually posted. If the invoice has no journal, nothing is guessed: the posting is blocked and shown under Posting problems. | Credit-note date. |
| Invoice written off | Dr 5230 Bad Debts (ex-VAT part); Dr 1310 VAT Bad-Debt Relief (VAT part, only when relief applies); Cr 1100 (full amount). Entry type ADJUSTMENT. | Approval day. |
| Write-off reversed | The exact opposite of the write-off journal. | Reversal day. |
| Write-off recovery | Dr bank; Cr 4130 Bad Debts Recovered (ex-VAT part); Cr 1310 (VAT part). Entry type PAYMENT. | Day received. |

**Rules that affect testing**

- A posting needs the bank account to be active and linked to a ledger account. If not, a posting problem is queued with the reason.
- VAT on an invoice is the rate in force on the issue date, not the date the quote or schedule was made. Lines of an unregistered company carry 0%.
- Credit notes use the original invoice's rate.
- A recurring journal is created as a draft by a daily job at 06:30 SAST, so a different person posts it.
- Scheduled jobs: VAT period reminders and overdue-debtor alerts at 08:00, low-balance alerts at 08:15, overdue VAT escalations at 08:30, ledger reconciliation at 02:30 (all SAST).
- Cash forecast SQL and the invoice facade both subtract credited and written-off amounts, so a written-off invoice drops out of aging, statements-by-balance and the forecast.

**Other modules that post into the ledger** (not detailed here): accounts payable, expenses, point of sale, HR, payroll bureau, clinic, warehousing, property, legal practice and other vertical modules post through the accounting facade. Fixed-asset depreciation and disposals post from inside this module.

## 7. How QA tests the module

Testing has three layers: automated tests the developers run, API tests QA runs against a test environment, and screen tests in the browser. The expected results below come from the rules in the code. If the system does something different, raise a defect, and if the doc is wrong, fix the doc.

### 7.1 Environment and test data

- **Environment.** Backend on port 8080 with the `dev` profile and a PostgreSQL 16 database. Frontend with `npm run dev`. Start from a database where migrations V983, V984 and V985 have run.
- **Company.** Use a company that is a registered VAT vendor on the invoice basis with VAT 15%. Create a second company that is not VAT-registered, and a third on the payments basis (set in write-off settings), for the VAT-relief cases.
- **Chart of accounts.** Open the Chart of Accounts screen once so the standard accounts are seeded.
- **Four users** (section 3): Preparer, Approver, Reader, Reopener. Two different people are needed for every approval test.
- **Data to prepare.** Two bank accounts (one linked, one not). A customer with three invoices: R 1,150 (R 1,000 plus R 150 VAT) issued last month, R 575 overdue by 70 days, and R 2,300 issued today. A CSV statement with 10 lines including one duplicate and one bad date. A financial year that started in March, with journals in two different financial years.
- **Tools.** Swagger UI or Postman for the API, the browser for screens, and a SQL client to check journals (`acc_journal_entries`, `acc_journal_lines`) and write-offs (`invoice_write_offs`).
- **Clock.** Test once at 23:30 and once at 00:30 SAST to prove dates follow the company's zone.

### 7.2 Automated tests to run first

| Layer | Command (from the repo) | Expected |
| --- | --- | --- |
| Backend | `mvn test` in `platform` | All pass. The write-off, posting-rule, ledger SQL, credit-mirror, VAT re-rate and bank-balance tests are source or rule tests and run without a database. |
| Frontend | `npx vitest run --environment jsdom src/pages/accounting src/pages/invoicing` in `handyflow-web` | All pass. |
| Types and lint | `npx tsc --noEmit -p tsconfig.app.json`, `npx eslint src/pages/accounting src/pages/invoicing` | Two existing unused-variable errors in `fuel/TanksTab.tsx` are known and not part of this module. |

Not yet covered by automated tests: Spring wiring of the new listeners against a real database, the three new migrations, real file uploads, and browser rendering. Those are the first things QA should exercise by hand.

### 7.3 Test cases: chart of accounts, journals, banking

Use Preparer (P) and Approver (A). "Refused" means a 400 or 409 with a readable message, and no data changed.

| ID | Steps | Expected |
| --- | --- | --- |
| AC-01 | As P open Chart of Accounts on a new company. | Standard accounts appear (about 47, grouped by type). |
| AC-02 | Create a custom account with a new code and type EXPENSE. | Created, active, appears in the list. |
| AC-03 | As A edit a standard account's name; then try to change its code or type. | Name changes; code and type are refused. |
| AC-04 | Try to switch off a standard account, then one with a balance. | Both refused with the reason. |
| AC-05 | `GET /accounts/balances?asAt=` a past date. | Debits, credits and balance as at that date, switched-off accounts included. |
| JE-01 | As P create a journal: Dr Rent 8,000, Cr Bank 8,000. | Status DRAFT, numbered. |
| JE-02 | Create a journal where debits and credits differ by R 0.01. | Refused: must balance. |
| JE-03 | Create a line with 3 decimal places; a line on a switched-off account; an unknown entryType. | Each refused with its own message. |
| JE-04 | As P post the journal P made. | Refused: the maker cannot post. |
| JE-05 | As A post it. | POSTED. Appears in trial balance and general ledger. |
| JE-06 | Edit a DRAFT (change description and amounts); try to edit a POSTED one. | Draft edit works; posted edit refused (reverse instead). |
| JE-07 | As A reverse the POSTED journal. | A draft reversal is created with equal and opposite lines; the original is not yet changed. |
| JE-08 | Try to reverse the same journal again before the first reversal is posted. | Refused: a reversal is already waiting. |
| JE-09 | As P post the reversal (made by A). | Reversal POSTED, original becomes REVERSED, net effect zero. |
| JE-10 | Discard a DRAFT; try to discard a system-made journal. | Draft discarded; system journal refused. |
| JE-11 | Attach a PDF (under 5 MB) to a draft, download it, delete it. | Upload, download and delete work. |
| JE-12 | Attach an .exe, a 6 MB PDF; then try to delete an attachment on a POSTED journal. | All three refused. |
| JE-13 | Filter the journal list by status, search text and account; page through more than 50 journals. | Correct rows; `size` over 200 is capped; pages beyond 50 rows work. |
| BK-01 | Create a bank account with a number containing `#`. | Refused (letters, digits, spaces and dashes only). |
| BK-02 | Create a valid account; try to reconcile before linking it to a ledger account. | Link first; the unlinked account cannot post. After linking, works. |
| BK-03 | Add a CREDIT line of 500 and a DEBIT line of 200. | Balance moves +500 then -200. |
| BK-04 | Import the 10-line CSV. | `imported` counts the good lines, `skippedDuplicates` the duplicate, `failed` and `errors` list the bad date. |
| BK-05 | Import the same CSV again. | Everything skipped as duplicates; nothing added. |
| BK-06 | Import a CSV whose balance column breaks the running balance. | Lines imported; a warning says where the balances disagree. |
| BK-07 | Open match candidates for a line, reconcile it to a journal line. | Line marked reconciled with the journal line. |
| BK-08 | Reconcile a line by creating a new journal (choose the other account). | A journal of type BANK (not manual) is created and linked. |
| BK-09 | Unreconcile a matched line; undo a booking; delete a wrongly imported line. | Each works while the period is not signed off. Delete is refused while the line is matched. |
| BK-10 | Close a bank account that has unreconciled lines. | Refused. |
| BK-11 | As Reopener sign off the reconciliation to a statement date, then reopen it. | Sign-off recorded with history; reopen of the latest sign-off works. As A without the sign-off permission both are refused (403). |
| BK-12 | Create a rule, preview it, then apply to chosen lines. | Preview posts nothing; apply is all or nothing. |

### 7.4 Test cases: period lock, month-end, VAT, reports

| ID | Steps | Expected |
| --- | --- | --- |
| PL-01 | As A lock the books through last month-end. Then create and post a journal dated inside the locked period. | Lock accepted. Journal on or before the lock date refused with the lock date in the message. |
| PL-02 | Try to lock through a date in the future; try to move the lock date back with the lock endpoint. | Both refused. Moving back needs the reopen endpoint. |
| PL-03 | As A (no reopen permission) reopen; as Reopener reopen with a 5-character reason; then with a 10-character reason. | 403; refused (reason too short); then allowed and recorded with the reason. |
| ME-01 | Open month-end checklist with a draft journal dated in the month, an open posting problem, and an unsigned bank account. | Checklist shows DRAFTS, POSTING and BANK as blocked, trial balance done. Close is refused. |
| ME-02 | Clear the blockers, confirm the five manual steps (accruals, payroll, depreciation, debtors, creditors), take one back, confirm it again. | Steps flip between waiting and done. |
| ME-03 | Leave a VAT period that ended in the month still open. | Shown as a warning only; close is allowed. |
| ME-04 | Close the month. | Lock date set to period end; the lock response returns. |
| VT-01 | Create a VAT period; try to create a second while one is open. | First created; second refused. |
| VT-02 | Post sales with VAT and purchases with input VAT in the period. Open the VAT201. | Output VAT equals credits on account 2100. Input VAT equals debits on every asset account with subtype VAT (1300, and 1310 after a write-off). |
| VT-03 | Save entries for the boxes the ledger cannot supply, attach the VAT201, then change an entry. | Attach works; changing an entry removes the attachment. |
| VT-04 | Close a period that has not ended; close one with no VAT201 attached. | Both refused. After the period has ended and a VAT201 is attached, close works. |
| VT-05 | Try to reopen the closed period as A; then as Reopener with a reason. | 403; then allowed. |
| RP-01 | Trial balance as at today. | Total debits equal total credits. |
| RP-02 | Balance sheet as at today, with journals in two financial years. | Includes every posted journal to date, not just this year. Assets equal liabilities plus equity. Earlier years' profit is in Retained Earnings and this year's in Current Year Earnings. |
| RP-03 | Profit and loss from the first day of a new financial year. | Starts at zero for the year. The balance sheet or general ledger shows a row "Transferred to retained earnings" for the earlier year. |
| RP-04 | General ledger for one account (for example 1020 Bank) across a month. | Brought-forward balance, each posting with a running balance, closing balance equals the trial balance line. |
| RP-05 | Drill down from a profit and loss line. | Lists the journal lines behind the amount, adding up to it. |
| RP-06 | Aged debtors with the three invoices prepared in 7.1. | The 70-day invoice is in the 61 to 90 bucket; the one issued today is current; written-off and fully paid invoices are absent. |
| RP-07 | AR reconciliation. | Ledger balance of 1100 against open invoice balances; any difference is explained; `unposted` lists issued invoices with no journal. |
| RP-08 | Download the five report PDFs. | Each opens, has the company name, the date range, and matches the on-screen figures. |
| RP-09 | Open the Accounting dashboard. | Position loads with year-to-date profit, receivables and no error. This was broken by a SQL bug that is now fixed, so keep it in the regression pack. |
| RP-10 | Cash flow for a month; cash forecast with default settings. | Cash flow reconciles to the change in bank accounts. Forecast shows 13 weeks and excludes credited and written-off amounts. |

### 7.5 Test cases: postings from invoicing

| ID | Steps | Expected |
| --- | --- | --- |
| IP-01 | Issue an invoice for R 1,000 plus 15% VAT. | One journal: Dr 1100 R 1,150; Cr 4000 R 1,000; Cr 2100 R 150. Dated the issue day. |
| IP-02 | Record a payment of R 1,150 into the linked bank account. | Dr bank 1,150; Cr 1100 1,150. Invoice PAID. |
| IP-03 | Record a payment against an account with no linked ledger account. | No journal; a posting problem appears with the reason. Link the account and retry: journal posts and the problem closes. |
| IP-04 | Redeliver the same event (restart the app mid-posting, or retry a failure that already posted). | Still one journal for that source key. |
| IP-05 | Issue a full credit note for the invoice. | Reverses the original journal exactly. |
| IP-06 | Issue an amount-only credit note of R 230 for an invoice posted across two income accounts. | Spread pro rata over the lines actually posted; VAT at the invoice's rate. |
| IP-07 | Issue a credit note on an invoice that has no journal. | Not guessed: the posting is blocked and shown under Posting problems. |
| IP-08 | Convert a quote made before a VAT rate change. | Lines are re-rated to the rate on the issue date. For a company not registered for VAT, VAT is 0%. |
| IP-09 | Issue a credit note over R 5,000. | Waits for a second person's approval before it takes effect. |
| IP-10 | Refund customer credit. | Dr 1100; Cr bank. |
| PF-01 | Open Posting problems, retry one, dismiss one with a reason. | Retry posts and resolves; dismiss records the reason. A failure without a stored request cannot be retried and must be dismissed or fixed by hand. |

### 7.6 Test cases: bad-debt write-off

Use an overdue invoice of R 1,150 (R 1,000 plus R 150 VAT) in the invoice-basis company. P asks, A approves. Check journals in the ledger after each step.

| ID | Steps | Expected |
| --- | --- | --- |
| WO-01 | As P open the invoice and choose Write off bad debt: R 400, reason "Customer untraceable". | Request saved as REQUESTED (201). Invoice balance unchanged. Nothing posted. |
| WO-02 | Ask for R 1,200 (more than owing); ask with no reason; ask on a PAID or DRAFT invoice. | Each refused with `INVALID_WRITE_OFF` and a readable message. |
| WO-03 | Ask again while the first request is still waiting. | Refused: one request waiting at a time. |
| WO-04 | As P try to approve own request (API and screen). | API 409 `WRITE_OFF_NOT_APPROVABLE`; screen shows "Waiting for someone else" and no Approve button. |
| WO-05 | As A approve. | Status APPROVED. Invoice balance drops by R 400. Journal: Dr 5230 R 347.83 plus Dr 1310 R 52.17, Cr 1100 R 400 (VAT is the invoice's VAT share, 15/115 of the amount). Entry type ADJUSTMENT. |
| WO-06 | Ask for the remaining R 750 and approve it. | Balance 0, invoice status WRITTEN\_OFF. Second journal under its own sequence key. |
| WO-07 | Repeat WO-05 in the payments-basis company. | Approved with no VAT relief: Dr 5230 for the full amount, no 1310 line; the request shows the reason. |
| WO-08 | Repeat with "debt was sold" ticked. | No VAT relief. |
| WO-09 | Invoice of R 1,150 with a R 230 credit note (R 30 VAT); write off R 460. | VAT part is the invoice's VAT share after credit notes: R 460 times R 120 divided by R 920 = R 60. |
| WO-10 | Invoice issued more than 5 years ago. | No VAT relief (outside the time limit). Change the limit in settings and repeat to see it follow the setting. |
| WO-11 | After approval, check aged debtors, the cash forecast, the customer statement and the invoice list. | Written-off amount is gone from aging and the forecast; the invoice shows status Written off (or the reduced balance); statement balance uses the new balance. |
| WO-12 | As A reject a request with no reason, then with a reason. | Refused, then REJECTED with the reason; the invoice is unchanged. |
| WO-13 | Reverse an approved write-off while its VAT period is open, with a reason. | REVERSED; balance restored; a mirror journal posts. |
| WO-14 | Close the VAT period the write-off fell in, then try to reverse. | Refused `WRITE_OFF_NOT_REVERSIBLE`. |
| WO-15 | As P with payment permission record a recovery of R 100 to a bank account. | Journal: Dr bank 100; Cr 4130 Bad Debts Recovered and Cr 1310 for the VAT share. Write-off shows R 100 recovered. |
| WO-16 | Record a recovery larger than what is still unrecovered; record one with no bank account; try to reverse a write-off that has a recovery. | Each refused (`INVALID_RECOVERY` or not reversible). |
| WO-17 | Recover R 1,150 across two write-offs. | Shared over them oldest first. |
| WO-18 | Issue a credit note for more than the outstanding balance after a write-off. | Limited to what is still outstanding. |
| WO-19 | In settings set relief years to 0 and 11; switch payments basis on and off. | 0 and 11 refused (1 to 10 only); basis saved and used by the next approval. As a user without SETTINGS\_MANAGE the save is refused (403). |
| WO-20 | Two approvers click Approve at nearly the same time. | One succeeds; the other gets a conflict. Only one journal exists. |
| WO-21 | Look at the VAT201 for the period of a write-off. | Input VAT includes account 1310. Box 17 (bad debts) is not filled automatically; the preparer enters it. |

### 7.7 Test cases: assets, budgets, recurring journals, groups, audit pack

| ID | Steps | Expected |
| --- | --- | --- |
| FA-01 | Add an asset to the register. | Appears in the register. No journal is posted: the cost must come in by journal or take-on. |
| FA-02 | Preview and run depreciation for a month as P. | Draft journal for A to post. Run the same month twice and record what happens (to confirm: it should not charge twice). |
| FA-03 | Dispose of an asset. | Draft journal removing cost and accumulated depreciation, with the gain or loss. |
| FA-04 | Open the register-to-ledger reconciliation. | Differences shown per cost and accumulated-depreciation account. |
| BU-01 | Create a budget, set lines, copy from actuals with an uplift, activate, then view against actual. | Lines can be replaced only while the budget is a draft; the variance report matches posted actuals. |
| RJ-01 | Create a recurring journal (accrual). Press run now. | Draft journals due today appear; running again the same day does not duplicate. Pause, resume and end change the schedule. |
| CC-01 | Create cost centres in a tree, tag journal lines, run the cost-centre report and profitability. | Totals per centre; roll-up includes children; a switched-off centre keeps history. |
| TR-01 | Create a tag rule, preview (apply false), then apply. | Preview changes nothing; apply tags untagged income and expense lines only. |
| GR-01 | Create a group, invite a company, join with the code, map accounts, add an elimination, open the group report. | The code is shown once and works for 7 days. Consolidated statements agree with members' own balance sheets after eliminations. Check that a member who leaves no longer appears in the group report. |
| AP-01 | As a user with ACCOUNTING\_READ and AUDIT\_ADMIN build an audit pack for a period; then verify the run. | ZIP downloads with a manifest; verify says the rebuilt pack still matches. Without AUDIT\_ADMIN the call is refused (403). |
| OB-01 | On a new company set the financial-year month, take-on opening balances (balanced) and a bank opening balance. | One take-on journal on the go-live date. A second take-on and an unbalanced one are refused. |

### 7.8 Cross-cutting tests

| ID | Test | Expected |
| --- | --- | --- |
| X-01 | **Permissions.** For each role in section 3, call one read, one manage and one admin endpoint. | Only the permitted ones succeed; others return 403. |
| X-02 | **Tenant isolation.** With a token of company B, request a journal, bank line, VAT period and write-off id that belong to company A. | 404 for every one. No data from A in lists or reports. |
| X-03 | **Idempotency.** Send the same POST twice with one Idempotency-Key header (for example a journal). | One journal. |
| X-04 | **Time zone.** Issue an invoice at 23:30 SAST. | Journal dated that SAST day, not the next UTC day. |
| X-05 | **Rounding.** Invoice lines with 3 amounts that need rounding to the cent. | Journal balances to the cent; no one-cent differences between invoice, journal and VAT201. |
| X-06 | **Large data.** 10,000 journals: list, search and trial balance. | List pages in under 2 seconds; trial balance within 10 seconds. These targets are proposed, agree them with the team. |
| X-07 | **Screens.** Walk every tab of `/accounting` with Reader and with Approver. | Buttons the user may not use are hidden or disabled; no console errors; failures show a message, not a blank screen. |
| X-08 | **Audit trail.** After write-off steps, settings changes, period lock and reopen. | Each action is in the audit trail with user, time and reason. |
| X-09 | **Migrations.** Start on a database with V983 to V985 not yet applied, then on one where they have. | Both start cleanly; no data lost on `invoices`. |

### 7.9 Defects and sign-off

- **Severity 1:** wrong money in a ledger, report or VAT201; a posting that doubles or is lost; data leaking between companies; a permission bypass.
- **Severity 2:** a rule not enforced (maker can post, locked period accepts a journal); a blocked workflow.
- **Severity 3:** wrong message, layout or minor screen defect.
- **Exit criteria:** every case above passed or has an accepted defect; no open Severity 1 or 2; trial balance balances and AR reconciliation difference is explained after the full run; the accountant signs off the VAT201 and the three financial statements for the test company.

## 8. Important documents

### 8.1 Documents the module produces

| Document | How to get it | Used for |
| --- | --- | --- |
| VAT201 return | VAT periods screen, `/vat-periods/{id}/vat201`; PDF at `/reports/vat201/pdf` | The figures a preparer copies into SARS eFiling. Output and input VAT come from the ledger; boxes the ledger cannot supply (for example bad debts, box 17) are entered by hand and saved. Attaching freezes the result for the period. |
| Trial balance | `/reports/trial-balance` and PDF | Proof that debits equal credits; starting point for the financial statements and the month-end check. |
| Balance sheet | `/reports/balance-sheet` and PDF | Position as at a date: assets, liabilities, equity with retained earnings rolled forward. |
| Profit and loss | `/reports/profit-and-loss`, comparative, PDF | Income and expenses for a period, with prior period comparison. |
| Cash flow statement | `/reports/cash-flow` | Indirect-method cash movement for a period. |
| General ledger and drill-down | `/reports/general-ledger`, `/reports/drill-down` | Every posting behind a balance, with running balance. The main query tool for auditors. |
| Aged debtors | `/reports/ar-aging` and PDF | Who owes what, by days overdue. Written-off invoices are excluded. |
| AR reconciliation | `/reports/ar-reconciliation` | Ledger account 1100 against open invoices; lists issued invoices that have no journal. |
| Bank reconciliation report and sign-off history | `/bank-accounts/{id}/reconciliation` and `/reconciliations` | Evidence that the statement agrees with the ledger at each month-end. |
| Month-end close checklist | `/month-end` | Record of what was checked and confirmed before the books were locked, with who confirmed. |
| Journal with attachments | Journal Entries screen | The ledger entry and its supporting documents (invoice, statement, workings), kept as evidence. |
| Fixed-asset register and depreciation runs | Fixed assets screens | Asset cost, depreciation and disposals, reconciled to the ledger. |
| Budget variance report | `/budgets/{id}/vs-actual` | Plan against actual by account. |
| Cash forecast | `/cash-forecast` | 13 weeks of expected cash in and out. |
| Consolidated statements | `/group/report` | Group view with eliminations (parent company only). |
| Audit pack | `POST /audit-pack` (ZIP) with manifest and verify | A sealed bundle for an auditor for a period. Verify rebuilds it and says whether it still matches. |
| Write-off record | Invoice page, Credit notes page, `/write-offs` | Who asked, who approved, why, the VAT relief decision and any recovery. The audit trail also holds each step. |

### 8.2 Documents from invoicing that feed the ledger

| Document | Notes |
| --- | --- |
| Tax invoice | Titled "Tax Invoice" only for VAT vendors; shows both VAT numbers and a sequential number. |
| Credit note | Needs approval above R 5,000. Mirrors the original posting. |
| Receipt | Emailed as PDF; posts the bank and receivable lines. |
| Statement of account | Customer balance including credit notes and write-offs. |

### 8.3 Documents outside the system to keep

- **Bank statements** for every bank account (the source of the CSV import).
- **SARS correspondence and eFiling submission proofs** for each VAT201.
- **Supplier invoices and expense slips** attached to journals or bills.
- **Tax adviser confirmation** of the bad-debt VAT relief rules and the 5-year claim limit, kept with the write-off policy.
- **Approval record** for any write-off policy limits the company sets.
- Keep financial records for the period the law requires (generally 5 years in South Africa); confirm with the tax adviser.

### 8.4 Project documents for this module

| Document | Where | Purpose |
| --- | --- | --- |
| MODULE-AUDIT-accounting | Project doc `claude/MODULE-AUDIT-accounting.md` | The audit that listed the P0, P1, P2 findings these chunks fixed. |
| ACCT-CHUNK-6 to 53 notes | `ACCT-CHUNK-N-NOTES.md`, one per delivery | What each change did, what was verified, what was not. |
| ACCT-APPLY-MANIFEST | `ACCT-APPLY-MANIFEST.md` | The order to apply the zips and the files in each. |
| acct-ALL-overlay.zip | Delivery | One overlay with all 303 changed files, newest versions. |
| This document | Docs | Functional description, contracts and QA plan. |

Documents still worth writing: a user guide with screenshots for bookkeepers, a month-end and year-end runbook, a chart-of-accounts policy, and a write-off policy with approval limits.

## 9. Known limitations, open items and operational notes

**Known limitations**

- **VAT201 box 17 (bad debts)** is not filled in automatically. The relief reaches the ledger's input VAT through account 1310, but the preparer enters box 17.
- **Bad-debt VAT relief rules** (invoice basis only, VAT charged, not sold, 5-year limit) are implemented as the company decided. The 5-year limit is a setting that should be confirmed with a tax adviser before go-live.
- **Credit notes** are amount-only; line-based credit notes are not built. A credit note on an invoice with no ledger journal is blocked and shown under Posting problems, but cannot be retried from there because no request was stored. A "post again" action is not built.
- **VAT category per line** is not stored. The VAT rate on each line is read from the rate and the date.
- **Recurring schedules** keep the totals stored when they were made; the re-rating to the issue date applies when the invoice is issued.
- **Statement of account** shows a written-off invoice at a zero balance; there is no separate written-off line yet.
- **Recoveries** use their own endpoint and screen action. They are not part of the normal receipt allocation.
- **A write-off reversal** dated in a locked accounting period fails and goes to Posting problems.
- Not in the module: multi-currency in the ledger, automatic bank feeds, the full VAT201 breakdown by supply type.

**Verification status.** The code compiles and the application starts against PostgreSQL 16 with the migrations applied. Rule, wiring and screen tests pass. Not yet proven: the new listeners posting real journals, the three new migrations on a production-size database, real file uploads, and screens in a browser. The QA plan in section 7 is how these get proven.

**Operational notes**

- Run the QA data in a test company, never production.
- Back up the database before applying V983 to V985.
- Flyway on the dev database reports version 999, which is not in the repository, and out-of-order mode is on. Find out where 999 came from before release and turn out-of-order off for production.
- Scheduled jobs run in SAST: ledger reconciliation 02:30, recurring journals 06:30, VAT reminders and overdue-debtor alerts 08:00, low-balance alerts 08:15, VAT escalations 08:30. On more than one server instance, the alert emails need a scheduler lease so they send once.
- A SQL text-block bug (`AND` glued to the next word in `LedgerAggregates`) broke the dashboard and every ledger sum until it was fixed. Keep the guard test `LedgerAggregatesSqlTest` in the build.
- All changes from this work are still uncommitted in the working copy and are delivered as zips. Commit them to a branch before more work builds on them.

**Sources.** Controllers, services and rules in `platform/.../accounting` and `platform/.../invoicing`; the project doc `claude/MODULE-AUDIT-accounting.md`; the chunk notes ACCT-CHUNK-6 to 53. As at 2026-11-29.
