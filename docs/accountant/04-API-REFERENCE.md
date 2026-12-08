# Accountant: API reference

> **Generated** from the controllers by `docs/accountant/tools/generate-reference.py`. Do not edit by hand: change the code, then run the script.

157 endpoints in 20 controllers. All paths are relative to the host and start with `/api/v1/accountant`. Every response is wrapped as `ApiResponse<T>` (`success`, `data`, `message`). Errors come back as `HandyFlowException` with an HTTP status and a code (for example `SEGREGATION_OF_DUTIES`, `FILE_LOCKED`, `TAX_RULES_PENDING_APPROVAL`).

## How to read the permission column

- A name in backticks means the caller needs that authority. `or` means any one of the listed authorities is enough.
- *(legacy accepted)* means the old `ACCOUNTANT_WRITE` or `ACCOUNTANT_READ` is still accepted on that endpoint while roles are being migrated. See [05-PERMISSIONS-AND-ACCESS.md](05-PERMISSIONS-AND-ACCESS.md#retiring-the-legacy-permissions).
- Almost every endpoint that takes a client id also checks that the caller may see **that client** (assignment or `ACCOUNTANT_ALL_CLIENTS`), independent of the permission. A caller without access gets 403 `CLIENT_NOT_ASSIGNED`.
- `PORTAL_USER` is the authority of a client-portal login, not a staff permission.

## Contents

- [Practice core: profile, dashboard, clients, deadlines, time, fee notes, payments, journals, chart of accounts](#practice-core-profile-dashboard-clients-deadlines-time-fee-notes-payments-journals-chart-of-accounts) (48)
- [Client assignment, engagements (financial years) and sign-off](#client-assignment-engagements-financial-years-and-sign-off) (9)
- [Document requests to clients](#document-requests-to-clients) (3)
- [Workpaper folders, files, review and audit log](#workpaper-folders-files-review-and-audit-log) (10)
- [Engagement letters, recurring services, practice workload, WIP, profitability, needs attention and trends](#engagement-letters-recurring-services-practice-workload-wip-profitability-needs-attention-and-trends) (20)
- [Client groups and the group statement](#client-groups-and-the-group-statement) (6)
- [Ownership and director links between clients and people](#ownership-and-director-links-between-clients-and-people) (3)
- [Branches (offices)](#branches-offices) (5)
- [Client engagement lifecycle](#client-engagement-lifecycle) (3)
- [Document checklist and suggestions](#document-checklist-and-suggestions) (2)
- [Closing and reopening client months](#closing-and-reopening-client-months) (3)
- [Tax rule versions and approval; tax invoice switch](#tax-rule-versions-and-approval-tax-invoice-switch) (5)
- [Tax invoices and credit notes](#tax-invoices-and-credit-notes) (5)
- [Printed documents (PDF): tax documents, statements, receipts, engagement letters, trial balances](#printed-documents-pdf-tax-documents-statements-receipts-engagement-letters-trial-balances) (6)
- [Suggested client risk rating and recorded assessments](#suggested-client-risk-rating-and-recorded-assessments) (4)
- [Versioned risk rules, approval and compliance officer](#versioned-risk-rules-approval-and-compliance-officer) (6)
- [FICA risk profile, PEP checks, accountable-institution setting](#fica-risk-profile-pep-checks-accountable-institution-setting) (6)
- [Usage metering report](#usage-metering-report) (1)
- [Client portal: register and login](#client-portal-register-and-login) (3)
- [Client portal: data a portal user can see](#client-portal-data-a-portal-user-can-see) (9)

## Practice core: profile, dashboard, clients, deadlines, time, fee notes, payments, journals, chart of accounts

Controller: `AccountantController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/dashboard` | `ACCOUNTANT_CLIENT_READ` (legacy accepted) | Portfolio dashboard — all KPIs, urgent deadlines, outstanding invoices |
| GET | `/clients` | `ACCOUNTANT_CLIENT_READ` (legacy accepted) | List all clients in portfolio |
| GET | `/clients/{id}` | `ACCOUNTANT_CLIENT_READ` (legacy accepted) | (no summary in code) |
| POST | `/clients` | `ACCOUNTANT_CLIENT_WRITE` (legacy accepted) | Register a new client — entity classification, SARS numbers, year-end config |
| PUT | `/clients/{id}` | `ACCOUNTANT_CLIENT_WRITE` (legacy accepted) | (no summary in code) |
| DELETE | `/clients/{id}` | `ACCOUNTANT_CLIENT_WRITE` (legacy accepted) | (no summary in code) |
| POST | `/clients/{id}/fica-complete` | `ACCOUNTANT_FICA_APPROVE` (legacy accepted) | Mark FICA compliance as complete for a client |
| POST | `/clients/{id}/sars-agent` | `ACCOUNTANT_CLIENT_WRITE` (legacy accepted) | Mark SARS agent appointment as completed (POA on file) |
| POST | `/clients/{id}/deadline-reminders` | `ACCOUNTANT_CLIENT_WRITE` (legacy accepted) | Enable or disable client-facing deadline reminder emails for a client |
| GET | `/clients/{id}/fica-documents` | `ACCOUNTANT_FICA_READ` (legacy accepted) | List FICA/KYC documents for a client — metadata only, no file content |
| POST | `/clients/{id}/fica-documents` | `ACCOUNTANT_FICA_WRITE` (legacy accepted) | Upload a FICA/KYC document for a client (max 10MB) |
| GET | `/clients/{clientId}/fica-documents/{docId}` | `ACCOUNTANT_FICA_READ` (legacy accepted) | Download a FICA/KYC document |
| POST | `/clients/{clientId}/fica-documents/{docId}/verify` | `ACCOUNTANT_FICA_APPROVE` (legacy accepted) | Mark a FICA/KYC document as verified |
| DELETE | `/clients/{clientId}/fica-documents/{docId}` | `ACCOUNTANT_FICA_WRITE` (legacy accepted) | Delete a FICA/KYC document |
| GET | `/clients/{id}/deadlines` | `ACCOUNTANT_CLIENT_READ` (legacy accepted) | List all SARS deadlines for a client |
| POST | `/clients/{id}/deadlines/generate` | `ACCOUNTANT_TAX_WRITE` (legacy accepted) | Auto-generate SARS deadlines for a client for a given year — business-day adjusted |
| POST | `/deadlines/generate-all` | `ACCOUNTANT_TAX_WRITE` (legacy accepted) | Auto-generate SARS deadlines for every active client for a given year — business-day adjusted |
| POST | `/clients/{clientId}/deadlines/{deadlineId}/file` | `ACCOUNTANT_TAX_WRITE` (legacy accepted) | Mark a filing as submitted — store SARS reference number and amount |
| GET | `/deadlines` | `ACCOUNTANT_CLIENT_READ` (legacy accepted) | Portfolio deadline view — all clients × all deadline types in date range |
| POST | `/clients/{id}/journals` | `ACCOUNTANT_JOURNAL_WRITE` (legacy accepted) | Create a journal entry — validates debits = credits before saving |
| GET | `/clients/{id}/journals` | `ACCOUNTANT_FINANCE_READ` (legacy accepted) | List journal entries for a client |
| GET | `/clients/{id}/trial-balance` | `ACCOUNTANT_FINANCE_READ` (legacy accepted) | Trial balance for a client for a given period |
| GET | `/clients/{id}/coa-accounts` | `ACCOUNTANT_FINANCE_READ` (legacy accepted) | List chart of accounts entries for a client |
| POST | `/clients/{id}/coa-accounts` | `ACCOUNTANT_JOURNAL_WRITE` (legacy accepted) | Create a chart of accounts entry for a client |
| POST | `/clients/{id}/coa-accounts/seed-standard` | `ACCOUNTANT_JOURNAL_WRITE` (legacy accepted) | Seed a standard starter chart of accounts — only for clients with none yet |
| POST | `/journals/{id}/review` | `ACCOUNTANT_JOURNAL_WRITE` (legacy accepted) | Submit journal for review (PREPARED → REVIEWED) |
| POST | `/journals/{id}/post` | `ACCOUNTANT_JOURNAL_POST` (legacy accepted) | Approve and post journal (REVIEWED → APPROVED → POSTED) |
| POST | `/time` | `ACCOUNTANT_TIME_WRITE` (legacy accepted) | Log a time entry — billable or non-billable, linked to a client |
| GET | `/time/staff-summary` | `ACCOUNTANT_PRACTICE_READ` (legacy accepted) | Time summary per staff member for a date range — hours, billable hours, amount billed |
| PUT | `/time/{id}` | `ACCOUNTANT_TIME_WRITE` (legacy accepted) | Edit a time entry — only entries that haven't been billed can be edited |
| DELETE | `/time/{id}` | `ACCOUNTANT_TIME_WRITE` (legacy accepted) | Delete a time entry — only entries that haven't been billed can be deleted |
| GET | `/clients/{id}/time/unbilled` | `ACCOUNTANT_CLIENT_READ` (legacy accepted) | List unbilled (WIP) time entries for a client |
| GET | `/clients/{id}/time` | `ACCOUNTANT_CLIENT_READ` (legacy accepted) | Full time entry history for a client — every status, not just unbilled |
| GET | `/clients/{id}/fee-notes` | `ACCOUNTANT_FINANCE_READ` (legacy accepted) | Full fee note history for a client — every status |
| GET | `/fee-notes/unposted` | `ACCOUNTANT_FINANCE_READ` (legacy accepted) | Unpaid fee notes (any client you can see) whose ledger posting, or a payment's posting, is waiting in the failure queue |
| GET | `/clients/{id}/fee-notes/unposted` | `ACCOUNTANT_FINANCE_READ` (legacy accepted) | Fee notes of this client whose ledger posting (or a payment's posting) is waiting in the failure queue |
| GET | `/clients/{id}/detail` | `ACCOUNTANT_CLIENT_READ` (legacy accepted) | Unified client detail — recent deadlines, fee notes, journals, and time in one call |
| POST | `/clients/{id}/portal-invites` | `ACCOUNTANT_PORTAL_MANAGE` (legacy accepted) | Invite a client contact to the client portal |
| GET | `/clients/{id}/portal-invites` | `ACCOUNTANT_CLIENT_READ` (legacy accepted) | List portal access grants (pending, active, revoked) for a client |
| POST | `/clients/{clientId}/portal-invites/{grantId}/revoke` | `ACCOUNTANT_PORTAL_MANAGE` (legacy accepted) | Revoke a client's portal access |
| POST | `/fee-notes` | `ACCOUNTANT_BILLING_WRITE` (legacy accepted) | Generate a fee note from unbilled time entries or a fixed fee |
| POST | `/fee-notes/{id}/send` | `ACCOUNTANT_BILLING_WRITE` (legacy accepted) | Send fee note to client via email |
| POST | `/fee-notes/{id}/payments` | `ACCOUNTANT_PAYMENT_RECORD` (legacy accepted) | Record a payment against a fee note — updates status to PARTIAL or PAID |
| GET | `/fee-notes/{id}/payments` | `ACCOUNTANT_FINANCE_READ` (legacy accepted) | Payment history for a fee note |
| GET | `/fee-notes/{id}/pdf` | `ACCOUNTANT_FINANCE_READ` (legacy accepted) | Download a Fee Note PDF |
| GET | `/fee-notes/outstanding` | `ACCOUNTANT_FINANCE_READ` (legacy accepted) | Debtors aging — all outstanding invoices across all clients |
| GET | `/profile` | `ACCOUNTANT_PRACTICE_READ` (legacy accepted) | Get the accountant firm's practice profile |
| POST | `/profile` | `ACCOUNTANT_PRACTICE_MANAGE` (legacy accepted) | Create or update the accountant firm's practice profile |

## Client assignment, engagements (financial years) and sign-off

Controller: `AccountantAccessController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/clients/{clientId}/assignments` | `ACCOUNTANT_CLIENT_READ` (legacy accepted) | Who works on this client |
| POST | `/clients/{clientId}/assignments` | `ACCOUNTANT_ASSIGN` | Assign a person to this client as preparer, reviewer or partner |
| DELETE | `/clients/{clientId}/assignments/{assignmentId}` | `ACCOUNTANT_ASSIGN` | Take a person off this client |
| GET | `/clients/{clientId}/engagements` | `ACCOUNTANT_CLIENT_READ` (legacy accepted) | The client's financial years and where each stands |
| POST | `/clients/{clientId}/engagements/{year}/prepare` | `ACCOUNTANT_ENGAGEMENT_WRITE` (legacy accepted) | Mark the year prepared (every journal posted) |
| POST | `/clients/{clientId}/engagements/{year}/review` | `ACCOUNTANT_ENGAGEMENT_WRITE` (legacy accepted) | Review the prepared year (not by the person who prepared it) |
| POST | `/clients/{clientId}/engagements/{year}/sign-off` | `ACCOUNTANT_SIGNOFF` | Sign off the reviewed year; it then takes no more journals |
| POST | `/clients/{clientId}/engagements/{year}/reopen` | `ACCOUNTANT_ENGAGEMENT_WRITE` (legacy accepted) | Send a prepared or reviewed year back, with the reason |
| POST | `/clients/{clientId}/engagements/{year}/reopen-signed-off` | `ACCOUNTANT_SIGNOFF` | Reopen a signed-off year, with the reason |

## Document requests to clients

Controller: `AccDocumentRequestController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| POST | `/clients/{id}/document-requests` | `ACCOUNTANT_CLIENT_WRITE` (legacy accepted) | Request documents/information from a client |
| GET | `/clients/{id}/document-requests` | `ACCOUNTANT_CLIENT_READ` (legacy accepted) | List document requests for a client |
| POST | `/clients/{id}/document-requests/{requestId}/status` | `ACCOUNTANT_CLIENT_WRITE` (legacy accepted) | Update a document request's status — PENDING, PARTIAL, COMPLETE, or CANCELLED |

## Workpaper folders, files, review and audit log

Controller: `AccWorkpaperController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| POST | `/clients/{id}/workpaper-folders` | `ACCOUNTANT_WORKPAPER_WRITE` (legacy accepted) | Create a workpaper folder for a client |
| GET | `/clients/{id}/workpaper-folders` | `ACCOUNTANT_WORKPAPER_READ` (legacy accepted) | List workpaper folders for a client |
| POST | `/clients/{id}/workpaper-files` | `ACCOUNTANT_WORKPAPER_WRITE` (legacy accepted) | Upload a workpaper file (max 10MB) — re-uploading the same file name in the same folder creates a new version |
| GET | `/clients/{id}/workpaper-folders/{folderId}/files` | `ACCOUNTANT_WORKPAPER_READ` (legacy accepted) | List files in a workpaper folder |
| GET | `/clients/{id}/workpaper-folders/{folderId}/files/deleted` | `ACCOUNTANT_WORKPAPER_READ` (legacy accepted) | List soft-deleted files in a workpaper folder — for the Restore action |
| GET | `/clients/{id}/workpaper-files/{fileId}` | `ACCOUNTANT_WORKPAPER_READ` (legacy accepted) | Download a workpaper file |
| POST | `/clients/{id}/workpaper-files/{fileId}/status` | `ACCOUNTANT_WORKPAPER_WRITE` (legacy accepted) | Move a workpaper file through the review workflow — DRAFT, PREPARED, REVIEWED, or SIGNED_OFF |
| DELETE | `/clients/{id}/workpaper-files/{fileId}` | `ACCOUNTANT_WORKPAPER_WRITE` (legacy accepted) | Soft-delete a workpaper file |
| POST | `/clients/{id}/workpaper-files/{fileId}/restore` | `ACCOUNTANT_WORKPAPER_WRITE` (legacy accepted) | Restore a soft-deleted workpaper file |
| GET | `/clients/{id}/workpaper-files/{fileId}/audit` | `ACCOUNTANT_WORKPAPER_READ` (legacy accepted) | Audit log for a workpaper file — who uploaded, viewed, downloaded, or changed its status, and when |

## Engagement letters, recurring services, practice workload, WIP, profitability, needs attention and trends

Controller: `PracticeServiceController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/clients/{clientId}/letters` | `ACCOUNTANT_CLIENT_READ` (legacy accepted) | (no summary in code) |
| POST | `/clients/{clientId}/letters` | `ACCOUNTANT_ENGAGEMENT_WRITE` (legacy accepted) | (no summary in code) |
| PUT | `/letters/{id}` | `ACCOUNTANT_ENGAGEMENT_WRITE` (legacy accepted) | (no summary in code) |
| GET | `/letters/{id}/text` | `ACCOUNTANT_CLIENT_READ` (legacy accepted) | (no summary in code) |
| POST | `/letters/{id}/send` | `ACCOUNTANT_ENGAGEMENT_WRITE` (legacy accepted) | Freeze the wording and mark the letter as sent to the client |
| POST | `/letters/{id}/accept` | `ACCOUNTANT_ENGAGEMENT_WRITE` (legacy accepted) | Record that the client accepted (signed copy, email or other). Replaces any earlier accepted letter. |
| POST | `/letters/{id}/decline` | `ACCOUNTANT_ENGAGEMENT_WRITE` (legacy accepted) | (no summary in code) |
| POST | `/letters/{id}/end` | `ACCOUNTANT_ENGAGEMENT_WRITE` (legacy accepted) | (no summary in code) |
| GET | `/service-schedules` | `ACCOUNTANT_CLIENT_READ` (legacy accepted) | (no summary in code) |
| POST | `/clients/{clientId}/service-schedules` | `ACCOUNTANT_ENGAGEMENT_WRITE` (legacy accepted) | (no summary in code) |
| POST | `/service-schedules/{id}/{action}` | `ACCOUNTANT_ENGAGEMENT_WRITE` (legacy accepted) | action is pause, resume or end |
| GET | `/service-runs` | `ACCOUNTANT_CLIENT_READ` (legacy accepted) | (no summary in code) |
| POST | `/service-runs/generate` | `ACCOUNTANT_ENGAGEMENT_WRITE` (legacy accepted) | Check now for runs that have come due (the daily job does this too) |
| POST | `/service-runs/{id}/bill` | `ACCOUNTANT_BILLING_WRITE` (legacy accepted) | Make the fee note for this run (posts revenue like any fee note) |
| POST | `/service-runs/{id}/skip` | `ACCOUNTANT_ENGAGEMENT_WRITE` (legacy accepted) | (no summary in code) |
| GET | `/workload` | `ACCOUNTANT_PRACTICE_READ` (legacy accepted) | Per person: clients, deadlines, hours, unbilled time, runs due. Without all-clients access, only your own row. |
| GET | `/attention` | `ACCOUNTANT_PRACTICE_READ` (legacy accepted) | What needs attention today: late documents, FICA gaps, deadlines at risk, overloaded staff, old unbilled work, low realisation, recurring fees to bill. Limited to the clients you can see. |
| GET | `/attention/trends` | `ACCOUNTANT_PRACTICE_READ` (legacy accepted) | How the Needs attention counts have moved over the last days (default 90). Practice-wide, so only people who see all clients get data. |
| GET | `/wip` | `ACCOUNTANT_PRACTICE_READ` (legacy accepted) | (no summary in code) |
| GET | `/profitability` | `ACCOUNTANT_PRACTICE_READ` (legacy accepted) | (no summary in code) |

## Client groups and the group statement

Controller: `AccountantGroupController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/client-groups` | `ACCOUNTANT_CLIENT_READ` (legacy accepted) | Client groups with their members, FICA gaps and overdue deadlines |
| GET | `/client-groups/{id}/statement` | `ACCOUNTANT_FINANCE_READ` (legacy accepted) | One statement for the group: unpaid fee notes of every member you can see, with ageing. A view, not a new invoice. |
| POST | `/client-groups` | `ACCOUNTANT_CLIENT_WRITE` (legacy accepted) | Create a client group |
| PUT | `/client-groups/{id}` | `ACCOUNTANT_CLIENT_WRITE` (legacy accepted) | Rename a client group or change its notes |
| DELETE | `/client-groups/{id}` | `ACCOUNTANT_CLIENT_WRITE` (legacy accepted) | Delete an empty client group |
| PUT | `/clients/{clientId}/group` | `ACCOUNTANT_CLIENT_WRITE` (legacy accepted) | Put a client in a group, or take it out (groupId null) |

## Ownership and director links between clients and people

Controller: `AccountantLinkController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/clients/{clientId}/links` | `ACCOUNTANT_CLIENT_READ` (legacy accepted) | Who holds, directs or benefits from this client, and what this client holds in others |
| POST | `/clients/{clientId}/links` | `ACCOUNTANT_CLIENT_WRITE` (legacy accepted) | Add a shareholder, director, trustee, beneficiary, member or partner to this client |
| DELETE | `/client-links/{linkId}` | `ACCOUNTANT_CLIENT_WRITE` (legacy accepted) | Remove a link |

## Branches (offices)

Controller: `AccountantBranchController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/branches` | `ACCOUNTANT_CLIENT_READ` (legacy accepted) | Branches with their clients (only those you may see), FICA gaps and overdue deadlines |
| POST | `/branches` | `ACCOUNTANT_PRACTICE_MANAGE` (legacy accepted) | Create a branch |
| PUT | `/branches/{id}` | `ACCOUNTANT_PRACTICE_MANAGE` (legacy accepted) | Change a branch's name, code or city, or switch it on or off |
| DELETE | `/branches/{id}` | `ACCOUNTANT_PRACTICE_MANAGE` (legacy accepted) | Delete a branch that has no clients |
| PUT | `/clients/{clientId}/branch` | `ACCOUNTANT_CLIENT_WRITE` (legacy accepted) | Put a client in a branch, or take it out (branchId null) |

## Client engagement lifecycle

Controller: `AccountantLifecycleController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/clients/{clientId}/lifecycle` | `ACCOUNTANT_CLIENT_READ` (legacy accepted) | The client's stage, where it can move next, and the history of moves |
| GET | `/clients/{clientId}/lifecycle/readiness` | `ACCOUNTANT_CLIENT_READ` (legacy accepted) | What would stop a move to each reachable stage (FICA, engagement letter, unbilled work, unpaid fee notes, open deadlines) |
| POST | `/clients/{clientId}/lifecycle` | `ACCOUNTANT_CLIENT_WRITE` (legacy accepted) | Move the client to another stage. Closing deactivates it; reactivating brings it back. A failed readiness check can be overridden only by a partner, with a reason |

## Document checklist and suggestions

Controller: `AccountantDocumentChecklistController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/clients/{clientId}/document-checklist` | `ACCOUNTANT_CLIENT_READ` (legacy accepted) | Which usual documents have been received, asked for, or are still missing for the year (default: the latest year that has ended) |
| POST | `/clients/{clientId}/document-checklist/request` | `ACCOUNTANT_CLIENT_WRITE` (legacy accepted) | Ask the client for what is still missing, as one document request (the client is emailed like any other request) |

## Closing and reopening client months

Controller: `AccountantPeriodController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/clients/{clientId}/periods` | `ACCOUNTANT_FINANCE_READ` (legacy accepted) | The twelve months of a year for this client: open or closed, and journals not yet posted |
| POST | `/clients/{clientId}/periods/{year}/{month}/close` | `ACCOUNTANT_PERIOD_CLOSE` | Close a month after its last day, once every journal in it is posted. A closed month takes no new journals. |
| POST | `/clients/{clientId}/periods/{year}/{month}/reopen` | `ACCOUNTANT_PERIOD_REOPEN` | Reopen a closed month, with the reason. Refused while the financial year is signed off. |

## Tax rule versions and approval; tax invoice switch

Controller: `AccountantTaxRuleController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/tax-rules` | `ACCOUNTANT_PRACTICE_READ` (legacy accepted) | Tax rule versions, which are approved and in force, and whether the practice is still pending approval |
| POST | `/tax-rules` | `ACCOUNTANT_TAX_RULES_MANAGE` | Propose a new version of the tax rules (a draft) |
| POST | `/tax-rules/{id}/submit` | `ACCOUNTANT_TAX_RULES_MANAGE` | Submit a draft for approval |
| POST | `/tax-rules/{id}/approve` | `ACCOUNTANT_TAX_RULES_APPROVE` | Approve a submitted rule set. Needs the reviewing practitioner's name and registration, the date and the legislative reference; the proposer cannot approve |
| POST | `/tax-rules/{id}/reject` | `ACCOUNTANT_TAX_RULES_APPROVE` | Reject a submitted rule set, with a reason |

## Tax invoices and credit notes

Controller: `AccountantTaxDocumentController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/billing-settings` | `ACCOUNTANT_FINANCE_READ` (legacy accepted) | Whether tax invoices are on, and what is still missing before they can be |
| PUT | `/billing-settings` | `ACCOUNTANT_BILLING_CONFIG` | Confirm VAT registration and switch tax invoices on or off. Refused while the VAT number or approved rules are missing |
| GET | `/clients/{clientId}/tax-documents` | `ACCOUNTANT_FINANCE_READ` (legacy accepted) | Tax invoices and credit notes issued to a client |
| POST | `/fee-notes/{feeNoteId}/tax-invoice` | `ACCOUNTANT_TAX_INVOICE_ISSUE` | Issue a VAT tax invoice from a fee note. Does not post to the ledger again; the fee note already did |
| POST | `/tax-invoices/{invoiceId}/credit-note` | `ACCOUNTANT_TAX_INVOICE_ISSUE` | Issue a credit note against a tax invoice. Recorded and numbered; not yet posted to the ledger or applied to the fee note |

## Printed documents (PDF): tax documents, statements, receipts, engagement letters, trial balances

Controller: `AccountantDocumentController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/tax-documents/{id}/pdf` | `ACCOUNTANT_FINANCE_READ` (legacy accepted) | A recorded tax invoice or credit note as a PDF, exactly as issued |
| GET | `/clients/{clientId}/statement/pdf` | `ACCOUNTANT_FINANCE_READ` (legacy accepted) | Statement of account for a client with ageing and a remittance advice; defaults to the last three months |
| GET | `/client-groups/{id}/statement/pdf` | `ACCOUNTANT_FINANCE_READ` (legacy accepted) | Group statement as a PDF: every unpaid fee note of the group's clients the caller may see, with ageing |
| GET | `/payments/{id}/receipt/pdf` | `ACCOUNTANT_FINANCE_READ` (legacy accepted) | Receipt for a payment recorded against a fee note |
| GET | `/letters/{id}/pdf` | `ACCOUNTANT_CLIENT_READ` (legacy accepted) | Engagement letter as a PDF with signature blocks; a sent letter prints its frozen wording |
| GET | `/clients/{clientId}/trial-balance/pdf` | `ACCOUNTANT_FINANCE_READ` (legacy accepted) | Trial balance for a client month as a PDF, grouped by account type, with the year's review status |

## Suggested client risk rating and recorded assessments

Controller: `AccountantRiskController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/clients/{clientId}/risk-assessment` | `ACCOUNTANT_CLIENT_READ` (legacy accepted) | Suggested risk rating for one client, with the reasons. It never changes the rating. |
| GET | `/risk-assessments` | `ACCOUNTANT_CLIENT_READ` (legacy accepted) | Suggested risk rating for every client you can see |
| POST | `/clients/{clientId}/risk-assessment/record` | `ACCOUNTANT_FICA_PROFILE_WRITE` | Record today's assessment, with the rule version it used. Kept as it was; never changes the client's rating |
| GET | `/clients/{clientId}/risk-assessment/history` | `ACCOUNTANT_FICA_PROFILE_READ` | Recorded assessments for the client, newest first, each with the rule version it used |

## Versioned risk rules, approval and compliance officer

Controller: `AccountantRiskRuleController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/risk-rules` | `ACCOUNTANT_FICA_PROFILE_READ` | Risk rule versions, which is approved and in force, the named compliance officer, and the built-in default weights |
| PUT | `/risk-rules/officer` | `ACCOUNTANT_RISK_RULES_MANAGE` | Name the compliance officer. Risk rules cannot be approved until this is done |
| POST | `/risk-rules` | `ACCOUNTANT_RISK_RULES_MANAGE` | Propose a new version of the risk rules (a draft) |
| POST | `/risk-rules/{id}/submit` | `ACCOUNTANT_RISK_RULES_MANAGE` | Submit a draft for approval |
| POST | `/risk-rules/{id}/approve` | `ACCOUNTANT_RISK_RULES_APPROVE` | Approve a submitted rule set. Needs a named compliance officer; the proposer cannot approve |
| POST | `/risk-rules/{id}/reject` | `ACCOUNTANT_RISK_RULES_APPROVE` | Reject a submitted rule set, with a reason |

## FICA risk profile, PEP checks, accountable-institution setting

Controller: `AccountantFicaProfileController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/clients/{clientId}/fica-profile` | `ACCOUNTANT_FICA_PROFILE_READ` | The client's FICA risk profile, the PEP check on each linked person, what needs attention, and the history |
| PUT | `/clients/{clientId}/fica-profile` | `ACCOUNTANT_FICA_PROFILE_WRITE` | Save business type, country, purpose, source of funds and whether beneficial owners are confirmed |
| PUT | `/clients/{clientId}/fica-profile/people/{linkId}` | `ACCOUNTANT_FICA_PROFILE_WRITE` | Record the PEP check for one linked person |
| POST | `/clients/{clientId}/fica-profile/review` | `ACCOUNTANT_FICA_PROFILE_WRITE` | Record that the profile was reviewed today and set the next review date (default 12 months) |
| GET | `/fica-settings` | `ACCOUNTANT_FICA_PROFILE_READ` | Whether the practice has confirmed it is an accountable institution (null until confirmed) |
| PUT | `/fica-settings` | `ACCOUNTANT_PRACTICE_MANAGE` | Record whether the practice is an accountable institution under the FIC Act. Informational only |

## Usage metering report

Controller: `AccountantUsageController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/usage` | `ACCOUNTANT_PRACTICE_MANAGE` | Usage today and by month (default 12 months): clients, staff, portal users, fee notes, documents and storage |

## Client portal: register and login

Controller: `AccountantPortalAuthController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| POST | `/portal/auth/register` | public (rate limited) | Register a portal account via an invite token |
| POST | `/portal/auth/login` | public (rate limited) | Log in to the client portal |
| POST | `/portal/invites/accept` | `PORTAL_USER` | Accept an additional invite while already logged in to the portal |

## Client portal: data a portal user can see

Controller: `AccountantPortalDataController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/portal/me/clients` | `PORTAL_USER` | Clients the logged-in portal user has active access to |
| GET | `/portal/clients/{clientId}/fee-notes` | `PORTAL_USER` | Fee note history for a client the portal user has access to |
| GET | `/portal/clients/{clientId}/fee-notes/{feeNoteId}/pdf` | `PORTAL_USER` | Download a fee note PDF |
| GET | `/portal/clients/{clientId}/fica-documents` | `PORTAL_USER` | FICA documents for a client the portal user has access to |
| POST | `/portal/clients/{clientId}/fica-documents` | `PORTAL_USER` | Upload a FICA document (max 10MB — PDF, JPG, PNG, or Word) |
| GET | `/portal/clients/{clientId}/fica-documents/{docId}` | `PORTAL_USER` | Download a FICA document |
| GET | `/portal/clients/{clientId}/document-requests` | `PORTAL_USER` | Document requests for a client the portal user has access to |
| POST | `/portal/clients/{clientId}/document-requests/{requestId}/submit` | `PORTAL_USER` | Mark a document request as submitted — signals staff to review, does not self-certify completion |
| GET | `/portal/clients/{clientId}/tax-deadlines` | `PORTAL_USER` | Upcoming and past SARS deadlines for a client the portal user has access to |

