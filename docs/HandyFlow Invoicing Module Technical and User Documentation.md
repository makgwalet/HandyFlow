# HandyFlow Invoicing Module: Technical and User Documentation

Nov 30, 2026 · @Thabang

## Overview

The invoicing module takes a customer from quote to paid invoice, and keeps the debtors book, reminders and ledger postings in step. It covers quotes, invoices, receipts, credit notes, write-offs, refunds, recurring billing, collections and exports for Xero and Sage.

- **Backend:** Spring Boot 3.4.5 Modulith, Postgres 16, package `za.co.handyflow.platform.invoicing`.
- **Frontend:** React 19, Vite and TypeScript in `handyflow-web`.
- **Money:** every stored amount is in rand. Foreign-currency documents keep the foreign price, currency code and exchange rate beside the rand figures.
- **Scale of the module:** `28 controllers with 142 mapping annotations, and 27 inv_ tables created by migrations up` to V1011.
- **Status:** the work is uncommitted in a worktree on remote head 887ca73. The Spring and Lombok classes were never compiled in the build sandbox; the Maven build on the development machine is the real compile check.

How to read this document: sections 2 and 3 describe the design, 4 to 9 the business features, 10 to 12 the API, screens and operations, 13 to 15 the testing, the limits and the change history.

## Architecture

The module follows one pattern throughout: pure rules classes hold the decisions, JdbcTemplate services hold the SQL and orchestration, and thin controllers hold only the HTTP and permission concerns.

- **Rules classes** (for example `CurrencyRules`, `BillingRunRules`, `SmsReminderRules`, `StatementBatchRules`, `AccountingExportRules`) have no Spring dependencies, so they are unit-tested directly.
- **Services** use `JdbcTemplate`. Optional collaborators are injected with `@Autowired(required = false)` fields so constructors do not change.
- **Record DTOs** keep compatibility constructors, so older callers still compile when a request gains a field.
- **Numbering:** `TenantNumberingFacade.next(tenant, docType, defaultTypeCode, seriesCode)` in the identity module. A branch series number reads `{tenantCode}-{branch}-{type}-{n}`.
- **Ledger:** invoices post to accounting through the published `InvoiceIssuedEvent`. The ledger, debtors and reports are all in rand.
- **Documents:** PDFs are built from openhtmltopdf templates. `DocumentFormat.money()` formats amounts and switches to a foreign currency through a thread-local. A shared `DocumentStore` holds attachments.
- **Email:** `CustomerMailer` writes to the outbox through `EmailOutboxService`; `EmailOutboxScheduler` sends from it.
- **Approvals:** `InvoiceApprovalService.issue(tenant, id, by)` returns an `Outcome(issued, message, invoice)`.
- **Module boundaries:** the security module may depend on invoicing (added to its `package-info` allowed dependencies) for API-key scopes and webhooks. `ArchitectureVerificationTest` has not been run since that change.

Spring bean names must be unique across the whole project. Three of this module's beans clashed with other modules and now carry explicit names: `invoicingBranchService`, `invoicingBranchController` and `invoicingCustomFieldService`.

## Data model

The core documents live in older tables (`invoices`, `invoice_line_items`, `quotes`, `quote_line_items`, `recurring_schedules`). Migrations V994 to V1011 add columns to these and create the `inv_` tables below. Every table is tenant-scoped.

| Migration | Adds | Purpose |
| --- | --- | --- |
| V994 | `inv_document_defaults` | Default notes, terms and footer text per tenant |
| V995 | `inv_retainer_overage` | Hours billed beyond a retainer |
| V996 | `recurring_schedules.review_before_issue` | Hold generated invoices as drafts for review |
| V997 | `escalation_percent`, `next_escalation_on`, `inv_recurring_escalations` | Yearly price escalation on recurring schedules |
| V998 | `inv_credit_note_lines` | Credit notes by line |
| V1000 | `inv_quote_billing` | Progress billing of accepted quotes |
| V1001 | `inv_customer_price_list` | Price list per customer |
| V1002 | `inv_approval_settings`, `inv_invoice_approval` | Approval before an invoice is issued |
| V1003 | `inv_opening_import`, `inv_opening_invoice` | Opening debtors import |
| V1004 | `invoices.walkin_client_vat_number` | VAT number for walk-in clients |
| V1005 | `discount_percent` on invoice and quote lines | Line discounts, checked 0 to 100 |
| V1006 | `inv_branch`, `inv_branch_user`, `branch_id` on invoices and quotes | Branches and branch-limited users |
| V1007 | `inv_custom_field`, `inv_custom_value`, `inv_attachment` | Custom fields and attachments |
| V1008 | `foreign_currency`, `exchange_rate`, `foreign_unit_price`, `inv_currency_rate` | Foreign-currency documents |
| V1009 | `inv_statement_sent` | One statement per customer per period date |
| V1010 | `inv_sms_settings`, `inv_sms_outbox` | SMS reminders |
| V1011 | `inv_billing_run`, `inv_billing_run_item` | Bulk billing runs, unique per tenant and run key |

Other `inv_` tables not created in this range: `inv_customer_terms`, `inv_email_outbox`, `inv_email_outbox_files`, `inv_email_bounces`, `inv_reminder_settings` and `inv_reminder_opt_out`.

**Money rules.** Lines, totals and `amount_paid` are stored in rand. For a foreign-currency document the rate means rand per one foreign unit, and the rand line price is the foreign price times the rate. Flyway runs with out-of-order enabled in the development database; the next free migration number is V1012.

## Quotes and invoices

A quote is sent, accepted, then converted or billed in stages; an invoice is drafted, issued and then settled by payments, credit notes or a write-off.

**Quote statuses.** DRAFT, SENT, ACCEPTED, REJECTED, EXPIRED and INVOICED. Allowed moves: DRAFT to SENT; SENT to ACCEPTED, REJECTED or EXPIRED; ACCEPTED to INVOICED. REJECTED, EXPIRED and INVOICED are final. An accepted quote can be converted in full, or billed in stages through progress billing (`GET /quotes/{id}/billing`).

**Invoice statuses.** DRAFT, ISSUED, PARTIALLY\_PAID, PAID, OVERPAID, OVERDUE, CANCELLED and WRITTEN\_OFF. Issuing an invoice fires `InvoiceIssuedEvent`, which posts to the ledger. A nightly job moves unpaid invoices past their due date to OVERDUE.

**Numbering.** Numbers come from the tenant numbering engine per document type. Settings let a tenant change the series per type. A branch series gives `{tenantCode}-{branch}-{type}-{n}`.

**Branches.** A tenant can define branches and assign users to them. Invoices and quotes carry a `branch_id`. A user assigned to branches sees only those branches' documents, and branch-limited users cannot run statement batches.

**Lines, VAT and discounts.**

- Each line has quantity, unit price, VAT treatment and an optional discount percent from 0 to 100.
- VAT comes from the tenant's VAT settings; `VatRerate` recalculates a document when the rate changes.
- There is no document-level discount. Line discounts only, because a document discount would need a VAT-split decision that is still open.
- Customer price lists and per-customer item prices (`/customers/{id}/price-list`, `/item-prices`) supply prices when a document is composed.
- Payment terms resolve from the customer's terms, then the tenant default.

**Foreign currency.** An invoice or quote can be raised in another currency. The line keeps `foreign_unit_price`, the document keeps `foreign_currency` and `exchange_rate` (rand per one foreign unit), and the stored rand amounts follow. The PDF shows the foreign amounts. `GET /invoicing/currencies` lists the available currencies and `GET /{kind}/{id}/currency` returns a document's foreign figures.

**Client details.** The client name, address, VAT number and email on an issued invoice can be corrected through `invoices/{id}/client-details`; walk-in clients carry their own VAT number (V1004).

**Void.** `POST /invoices/{id}/void` cancels an invoice under the rules in `VoidRules`.

## Money in and out

**Payments and receipts.** A payment on an invoice (`POST /invoices/{id}/payments`) moves it to PARTIALLY\_PAID, PAID or OVERPAID. A receipt (`POST /receipts`) records money from a customer and can be allocated to invoices afterwards (`/receipts/{id}/allocations`); any unallocated amount stays as customer credit (`/invoices/{id}/credit`, `/customers/{id}/account`). Receipts have their own PDF and list.

**Refunds.** A refund against a receipt (`/receipts/{id}/refunds`) waits in a pending list until someone with INVOICE\_REFUND approves or rejects it.

**Credit notes.** A credit note is raised against an invoice, by line (`/invoices/{id}/credit-lines`), and needs approval from a user with CREDIT\_NOTE\_APPROVE before it takes effect. Credit-note VAT follows the original invoice (`CreditNoteVatRules`). Each has a numbered PDF.

**Write-offs.** A bad debt is written off with a request that is approved or rejected, can be reversed, and can have recoveries recorded against it. Write-off settings control the approval limit. Status WRITTEN\_OFF applies to the invoice.

**Approval before issue.** A tenant can require approval before an invoice is issued (`/settings/approval`). The invoice then waits for a user with INVOICE\_APPROVE; `InvoiceApprovalService.issue` returns whether it issued or is waiting. Only the Issue action is gated; sending and payments are not.

**Opening debtors.** To start with existing debts, the opening-debtors import takes a list of open invoices, previews them (`/opening-debtors/preview`), then creates them (`POST /opening-debtors`). Imported invoices appear in debtors and statements.

Two limits matter here: an import has no undo, and it does not post an accounting opening journal, so the opening balance must be journalled separately.

## Recurring billing, retainers and billing runs

**Recurring schedules.** A schedule (`/recurring-schedules`) has line items and a frequency, and has the status ACTIVE, PAUSED or CANCELLED. It can be paused, resumed or cancelled. A nightly job at 02:45 creates the invoices that are due.

- **Review before issue:** with `review_before_issue` set, generated invoices stay as drafts in a queue until someone reviews them; `/recurring-schedules/delayed` lists schedules that have not produced on time.
- **Escalation:** a schedule can raise its prices by a percentage on a set date each year (`/escalation`), with a notice and a history of each change.
- **Variable hours:** a contract can bill logged hours per cycle (`/variable-hours-contract`, `/log-cycle-hours`).

**Retainers.** `POST /invoices/retainer` bills a fixed monthly retainer. `POST /invoices/{id}/hours` records hours against it. Hours beyond the retainer are shown at `GET /invoices/{id}/overage` and billed through `POST /invoices/{id}/overage-invoice`.

**Bulk billing runs.** `POST /billing-runs` (INVOICE\_CREATE) creates one invoice per chosen customer from a shared set of lines.

- Limits: 200 customers and 50 lines per run.
- The title accepts `{month}` and `{customer}`.
- It can issue each invoice straight away through the approval service.
- A run key makes it idempotent: sending the same key again returns the earlier result and creates nothing new (unique per tenant).
- The service is not transactional by design. Each customer succeeds or fails alone, and the run reports each result.

Recurring creation uses normal item prices, not customer price lists.

## Collections

**Debtors.** `GET /reports/debtors` lists who owes what, in rand, by age. A sales report sits beside it (`/reports/sales`). Branch-limited users see only their branches.

**Statements.** A single statement (`/customers/{id}/statement`) shows invoices, credits and receipts for a period, as a PDF. The batch run:

- `GET /statements/preview` lists who would be sent a statement; `POST /statements/send` sends them.
- Up to 500 customers per run, with the balance as of today.
- Skipped: customers with no email, customers who opted out, and customers already sent one for that period date (`inv_statement_sent`).
- Branch-limited users cannot run it. It needs INVOICE\_SEND.

**Email reminders.** Reminder settings (`/reminder-settings`) set the schedule around the due date, the send hour and whether to send on weekdays only. Each customer can opt out (`/customers/{id}/reminders`). The nightly scheduler queues reminders into the email outbox.

**SMS reminders.** The same schedule can send a text of up to 160 plain characters.

- Numbers are normalised to E.164 (`SmsReminderRules.toE164`).
- `/sms-reminders` holds the settings; `/sms-reminders/recent` shows what was sent.
- A sweep every 3 minutes sends queued texts and retries failures.
- Delivery goes through `SmsService`: `BulkSmsSaService` when `sms.enabled=true`, otherwise a stub that only logs.
- SMS follows email opt-outs, queues only when the email block also applies, and has no delivery receipts or STOP-reply handling.

**Escalation and tax checks.** `GET /tax-document-check` flags invoices whose tax data is incomplete. Bounced emails are tracked (`/emails/bounces`) and can be cleared.

## Documents and email

**PDFs.** Quotes, invoices, credit notes, receipts and statements each have a document model and a PDF service built on openhtmltopdf templates. Branding (logo, colours, company details) comes from `DocumentBrandingProvider`. Tenant defaults for notes, terms and footers are in `inv_document_defaults` and edited at `/settings/documents`. Foreign-currency documents render their amounts in the foreign currency. About 29 other files in the platform still use iText; replacing it is pending.

**Email.** Every customer email goes through `CustomerMailer` into the outbox table `inv_email_outbox`, each row tied to a document reference (type, id, kind). Attached PDFs are stored in `inv_email_outbox_files`.

- A sweep every minute sends queued rows and retries failures.
- A purge at 03:40 (Africa/Johannesburg) removes old rows.
- `GET /invoices/{id}/emails` and `/quotes/{id}/emails` show a document's email history; `POST /emails/{id}/retry` resends a failed one.
- Bounces are recorded and can be cleared per address.
- Email text comes from `InvoiceEmails` and the shared `EmailTemplates`; links are checked by `EmailLinkRules`.

**Custom fields.** A tenant defines extra fields (`/custom-fields`) and fills their values per document (`/{kind}/{id}/custom-values`). Field definitions are managed with SETTINGS\_MANAGE.

**Attachments.** Files can be attached to quotes and invoices (`/{kind}/{id}/attachments`), stored through the shared `DocumentStore`, with size and type checks in `AttachmentRules`.

**Activity.** `GET /invoices/{id}/activity` returns the invoice's timeline of events.

## Integrations

**Ledger.** Issuing an invoice publishes `InvoiceIssuedEvent`; the accounting module posts it in rand.

**API keys.** Keys created in the security module can now read invoicing data, read-only:

- A key needs an explicit invoicing scope and the INVOICE\_READ authority.
- Only GET and HEAD are allowed. Readable areas: `invoices`, `quotes`, `receipts`, `credit-notes` and `export`.
- Paths containing `..` or `//` are refused.

**Webhooks.** `InvoicingWebhookListener` listens after commit and sends signed, retried webhooks through the existing public API delivery. Events: `INVOICE_ISSUED`, `INVOICE_PAYMENT_RECORDED`, `INVOICE_VOIDED`, `CREDIT_NOTE_ISSUED` and `RECEIPT_RECORDED`. `GET /webhooks/invoicing-events` lists them. Subscriptions match event names as text.

**Xero and Sage export.** `GET /api/v1/invoicing/export/accounting` produces a CSV of sales invoices.

| Parameter | Meaning |
| --- | --- |
| `format` | `xero`, `sage` or `generic` |
| `from`, `to` | Date range, at most one year |
| `salesAccount` | Account code, default `200` |
| `taxStandard`, `taxZero` | Tax type names, default "15% (VAT on Income)" and "Zero Rated" |

Limits: 50,000 lines per export; text cells that start with a formula character are defused; branch-limited users get only their branches. The column layouts have not been checked against the packages' own import templates.

**Not built.** Online payment gateway and customer portal, DebiCheck, WhatsApp, multi-entity, own sending domain, SSO and e-invoicing.

## API reference

All paths sit under `/api/v1/invoicing`. The list is generated from the controllers; request and response shapes are in the DTO records of each controller.

| Area | Paths | Permission |
| --- | --- | --- |
| Invoices | `/invoices` (list, create, `/{id}` get and update, `/summary`, `/{id}/pdf`, `/{id}/send`, `/{id}/issue`, `/{id}/payments`, `/{id}/void`) | INVOICE\_READ, CREATE, SEND, PAYMENT; void under INVOICE\_DELETE |
| Invoice extras | `/invoices/{id}/activity`, `/emails`, `/client-details`, `/approval`, `/overage`, `/overage-invoice`, `/tax-document-check` | INVOICE\_READ or CREATE |
| Quotes | `/quotes` (list, get, create, update, delete, `/line-items`, `/send`, `/accept`, `/reject`, `/convert-to-invoice`, `/billing`, `/pdf`) | INVOICE\_READ, CREATE, SEND |
| Receipts and refunds | `/receipts`, `/receipts/{id}/allocations`, `/receipts/{id}/refunds`, `/refunds/pending`, `/refunds/{id}/approve`, `/reject`, `/customers/{id}/account`, `/customers/{id}/receipts` | INVOICE\_PAYMENT; refunds INVOICE\_REFUND |
| Credit notes | `/invoices/{id}/credit-notes`, `/credit-lines`, `/credit-notes`, `/{id}/approve`, `/reject`, `/pdf` | CREDIT\_NOTE\_ISSUE and CREDIT\_NOTE\_APPROVE |
| Write-offs | `/write-offs` (list, by invoice, create, approve, reject, reverse, `/recoveries`, `/settings`) | INVOICE\_READ, CREATE; settings SETTINGS\_MANAGE |
| Recurring | `/recurring-schedules` (CRUD, `/line-items`, `/pause`, `/resume`, `/escalation`, `/escalations`, `/delayed`, `/variable-hours-contract`, `/log-cycle-hours`), `/invoices/retainer`, `/invoices/{id}/hours` | INVOICE\_READ, CREATE |
| Billing runs | `POST /billing-runs` | INVOICE\_CREATE |
| Collections | `/reports/debtors`, `/reports/sales`, `/customers/{id}/statement`, `/statements/preview`, `/statements/send`, `/reminder-settings`, `/customers/{id}/reminders`, `/sms-reminders`, `/sms-reminders/recent`, `/emails/bounces` | INVOICE\_READ, INVOICE\_SEND, SETTINGS\_MANAGE |
| Customer terms and prices | `/customers/{id}/payment-terms`, `/price-list`, `/item-prices`, `/price-lists` | INVOICE\_READ, CREATE |
| Settings | `/settings/documents`, `/settings/numbering`, `/settings/approval`, `/vat-settings`, `/branches`, `/custom-fields`, `/opening-debtors` | SETTINGS\_MANAGE (opening debtors: INVOICE\_CREATE) |
| Documents | `/{kind}/{id}/custom-values`, `/attachments`, `/currency`, `/currencies` | INVOICE\_READ, CREATE |
| Export | `/export/accounting` | INVOICE\_READ |

Permission counts across all controllers: INVOICE\_READ 52, INVOICE\_CREATE 27, SETTINGS\_MANAGE 16, INVOICE\_SEND 10, CREDIT\_NOTE\_APPROVE 6, SETTINGS\_MANAGE or INVOICE\_READ 6, INVOICE\_REFUND 4, INVOICE\_PAYMENT 4, and 2 each for INVOICE\_DELETE, INVOICE\_APPROVE and CREDIT\_NOTE\_ISSUE. The permission column above is a summary; the annotation on each method is the authority.

## Screens

The web screens live in `handyflow-web/src/pages/invoicing`; each has a `*.logic.ts` file for pure rules and a test beside it.

| Screen | What it does |
| --- | --- |
| Invoices list and detail | Filter, create, issue, send, record payment, void; shows activity, email history, client details, foreign-currency note, custom fields, attachments, credit and write-off panels. The list also holds the bulk billing run panel for users who can create |
| Quotes list, create and detail | Quote editing, send, accept, convert, progress billing panel |
| Document editor | Shared by quotes and invoices: lines, discounts, VAT, currency select and rate, branch |
| Receipts list, customer account | Receipts, allocations, refund requests and refund approvals |
| Credit notes list | Credit notes with approval |
| Write-offs | Write-off panel on an invoice and an approvals list |
| Debtors | Ageing list, CSV export, statement batch panel |
| Sales report | Sales by period with CSV export |
| Recurring list, detail, edit, create | Schedules, line editor, escalation panel, delayed-invoices panel |
| Retainers and variable-hours contracts | Creation pages and the overage panel |
| Settings sections | Documents, numbering, approval, VAT, branches, custom fields, opening debtors, accounting export, SMS reminders, reminder settings |

The screens added in chunks 88 to 97 (discounts, branches, foreign-currency invoice, custom fields, Xero export, billing run, SMS and API settings) are covered by component tests but have not yet been tried in a browser.

## Operations

**Scheduled jobs.**

| Job | When | What it does |
| --- | --- | --- |
| `InvoicingScheduler` | 02:30 daily | Nightly invoicing task |
| `InvoicingScheduler` | 02:35 daily | Nightly invoicing task |
| `InvoicingScheduler` | 02:40 daily | Overdue detection and reminders |
| `InvoicingScheduler` | 02:45 daily | Recurring invoice creation |
| `EmailOutboxScheduler` | every minute (40 s initial delay) | Send queued emails, retry failures |
| `EmailOutboxScheduler` | 03:40 Africa/Johannesburg | Purge old outbox rows |
| `SmsReminderScheduler` | every 3 minutes (90 s initial delay) | Send queued SMS |

The 02:30 and 02:35 jobs are described here by time only; check `InvoicingScheduler` for their exact work. Jobs use `SchedulerLease.runExclusively`, so only one instance runs each at a time.

**Configuration.** `sms.enabled=true` switches SMS from the logging stub to BulkSMS SA. Reminder timing is per tenant in reminder settings. Approval, numbering, VAT, branches, custom fields and export defaults are all tenant settings, none is a server property.

**Permissions.** INVOICE\_READ, INVOICE\_CREATE (also issues), INVOICE\_SEND, INVOICE\_PAYMENT, INVOICE\_REFUND, INVOICE\_DELETE, INVOICE\_APPROVE, CREDIT\_NOTE\_ISSUE, CREDIT\_NOTE\_APPROVE and SETTINGS\_MANAGE.

**Security rules built in.**

- Everything is tenant-scoped.
- Branch-limited users see only their branches' documents and cannot send statement batches.
- API keys reach invoicing read-only, with an explicit scope.
- CSV exports defuse leading formula characters.
- Idempotency keys protect billing runs; a unique key protects statements from being sent twice.

**Deploying.** Apply the migrations in order. Flyway out-of-order is on in the development database, so a late file such as V1009 will still apply. Beans must have project-unique names. After a deploy, check the startup log for `ConflictingBeanDefinitionException` and the Flyway history for gaps.

## Testing and verification

**What was run.** Pure rules classes have JUnit tests (for example `CurrencyTest` 6, `AccountingExportTest` 7, `ApiKeyInvoicingAccessTest` 7, `InvoicingWebhookTest` 4, `StatementBatchTest` 4, `SmsReminderTest` 6, `BillingRunTest` 5). Web logic and components have vitest tests, and `tsc` passes. Before each backend delivery a duplicate-field check (`dupcheck`) was run.

**How Spring classes are tested.** Spring and Lombok classes cannot compile in the build sandbox, so wiring tests read the source text with `Files.readString` and assert on it. They show the wiring is present, not that it compiles or runs.

**What was not run.**

- The full Maven build in the sandbox; the development machine's build is the real compile.
- `ArchitectureVerificationTest`, after the security-to-invoicing dependency was added.
- The Mockito test `InvoicingSchedulerDelayTest`.
- Service-flow tests that exercise services against a database; these are still to be written.
- Browser testing of the newer screens.

**Checks on the development machine so far.** The application starts, Flyway applied everything except V1009, and payments, receipts, journals and emails worked in that log. Three failures there were fixed: missing numbering files (compile), a missing `EmailLinkRules` (test compile) and three duplicate bean names (startup).

## Known limitations and pending work

**Limitations of what exists.**

- Opening-debtor imports have no undo and need a separate accounting opening journal.
- Only the Issue action is gated by approval.
- Recurring creation uses normal prices, not customer price lists.
- Foreign currency: no live rate feed, no gain or loss on exchange, no partial billing of foreign quotes, and receipts, credit notes, recurring schedules and retainers are rand only.
- Xero and Sage export layouts are unverified against the packages' templates.
- Statements are sent by hand, once per date, with the balance as of today.
- SMS has no delivery receipts and no STOP-reply handling.
- Webhooks use the existing retry rules, with no invoicing-specific delivery log.
- There is no document-level discount.

**Still to build, when asked.** Multi-entity, own sending domain, SSO, e-invoicing, replacing iText in about 29 other files, and service-flow tests.

**Parked pending a decision.**

- Payment gateway and customer portal: a provider has not been chosen.
- DebiCheck: needs a bank or processor.
- WhatsApp: needs a provider and approved templates.
- Document-level discount: needs a decision on how VAT is split.
- Address and VAT fields on the quote form: offered, awaiting a yes.

## Change history

Newest first. Chunks 83 to 87 are not itemised here; see the project's audit and decision documents for them.

| Chunk | Change | Migration |
| --- | --- | --- |
| 97 | Bulk billing runs: one invoice per customer, idempotent by run key | V1011 |
| 96 | SMS payment reminders with outbox, retries and scheduler | V1010 |
| 95 | Statement batch: preview and send, one per customer per date | V1009 |
| 94 | Read-only API-key access to invoicing; invoicing webhooks; Xero, Sage and generic CSV export | none |
| 93 | Foreign-currency quotes and invoices | V1008 |
| 92 | Custom fields and attachments | V1007 |
| 91 | Branches and branch numbering series | V1006 |
| 90 | Line discounts | V1005 |
| 89 | Client details correction and email link rules | V1004 |
| 88 | Opening debtors import | V1003 |

**Delivery fixes after chunk 97.**

- `acct-fix-numbering`: the identity module's numbering facade and engine, which the invoice and quote number generators needed.
- `acct-fix-other-modules`: 16 files outside the invoicing folder (notifications, catalogue, shared email and document code, identity, and the security module).
- `acct-fix-beans`: explicit bean names for `BranchService`, `BranchController` and `CustomFieldService`, which clashed with other modules.

The pattern behind all three: files outside the invoicing and web folders were missing from the development copy. Each chunk's notes list every file it touches, so check those lists when a build fails.
