# Debt Collection and Collections Agency: audit and gap register

Audit date: 2026-12-09. Method: read the code, migrations, permissions and screens in the repository, and ran the front end tests. **Nothing was run against a database or in a browser, and the Java tests were not run** (the build tool cannot download libraries in the audit workspace). "Built" below means the code exists, not that it has been seen working.

Classes used: **End to end** (back end and screen exist), **Back end only** (endpoints exist, no screen calls them), **Partial**, **Missing**.

## Size and baseline

| | Debt Collection (`debtcollection`, own invoices) | Collections Agency (`collectionsagency`, for creditor clients) |
|---|---|---|
| Back end | 251 Java files, 18 controllers, about 150 endpoints, 14 migrations (V256, V375–V382, V396, V402) | 76 Java files, 9 controllers, 56 endpoints, 1 migration (V257) |
| Screens | Dashboard, Cases (with contacts, evidence, payment plans, disputes, write-off, demand letter PDF), Strategies | 11 practice screens and 4 portal pages |
| Tests | 23 Java test files (entity, controller, rules); 6 front end files, **36 tests, all pass** | 8 Java test files (entity and controller); **no front end tests** |
| Permissions | `DEBTCOLLECTION_READ/MANAGE/ADMIN` | `COLLECTIONSAGENCY_READ/MANAGE/ADMIN` |

## Debt Collection against the plan

| Plan capability | Status | Notes |
|---|---|---|
| Cases, contact trail, evidence, demand letter PDF, write-off, close | End to end | Case lifecycle is the 8-status enum (`OPEN` to `CLOSED`), not the plan's controlled transitions with required fields per move |
| Payment plans | End to end | Screen can mark paid, default, cancel |
| Disputes (pause the case, response date, resolution) | End to end | 0220 |
| Collection strategies (days overdue, balance) | End to end | Engine and scheduler exist; risk is not a criterion; no simulation mode |
| **My Work queue** (work items, priority bands, snooze, complete) | **Back end only** | `WorkItemController` (10 endpoints); no screen calls it |
| **Promise to pay** with receipts, reconcile, metrics | **Back end only** | `PtpController` (10 endpoints); the screen only has payment plans |
| **Communications** (channels, templates, opt-outs, letters, inbound, timeline, webhooks) | **Back end only** | 13 endpoints plus webhooks; quiet-hours policy exists (`CommunicationPolicy`) |
| **Legal notices and legal handover** (readiness, prescription review, submit, approve, package) | **Back end only** | 21 endpoints; no screen |
| **Recovery ledger** (payments, fees, waivers, reversal, suspense) | **Back end only** | `RecoveryLedgerController`, `SuspenseController` |
| **Allocation** (collectors, rules, settings, workload) | **Back end only** (one call used) | Screen only reads the collector list |
| **Fee rules** (versioned, approved) | **Back end only** | Matches the plan's "versioned fee table" idea; the March 2026 regulatory amounts have **not** been checked against it |
| Reports (`RecoveryReportController`), exposure snapshots, case audit | **Back end only** | |
| Receivables intake from Invoicing | Partial | Cases link outstanding invoices on demand; no automatic overdue-to-case intake, no duplicate guard seen, no import |
| Settlement and write-off **approval** | **Missing** | Write-off is a single call on the case (`DebtCollectionCaseService.writeOff`); the shared approvals engine is not used anywhere in the module |
| Discount settlement / hardship workflow | Missing | |
| Prescription | Partial | Mentioned in the handover review (8 files); no monitoring or risk dates |
| Scope by branch / team / customer | Missing | Only tenant scope and collector assignment; no branch or team concept |
| Tiers, case and user limits, entitlements | Not found | No tier migration found for the module |
| Multi-entity, API/SFTP, approval matrices | Missing | Enterprise tier items |
| Debtor identity and merge, duplicate detection | Missing | Debtor is a snapshot on the case with an optional CRM link |

**Reading of this:** the back end is far ahead of the screens. Most of what the plan calls "upgrade My Work, PTP, communications, legal handover" is usable only through the API today. The biggest return is wiring screens, then closing the approval and scope gaps.

## Collections Agency against the plan

| Plan capability | Status | Notes |
|---|---|---|
| Agency profile, firm and collector registration with expiry alerts | End to end | Daily sweep (07:45); registration alerts at 30 days |
| Creditor clients, placement batches, debtor accounts | End to end | |
| Contact log with third-party disclosure rules | End to end (as designed) | No contact-hour rule (06:00–21:00, Sundays) in this module; `debtcollection` has quiet hours, this one does not |
| Payment plans | End to end | Own copy (`CollAgencyPaymentPlan`), not shared with Debt Collection |
| Trust ledger, commission invoice, remittance | End to end, **with serious control gaps (below)** | |
| Creditor portal (login, home, client detail) | End to end | Read-only summary; no statements, disputes or uploads |
| Mandates and contracts, commission agreements | Missing | Only a commission rate on the client; no mandate, expiry, settlement limits or scope |
| Portfolio import with validation and batch reconciliation | Partial | Placement batches exist; no file import, no validation report, no value reconciliation |
| Cases, disputes, holds, prescription, Section 129 | Missing | Debtor account has a status only |
| PTP, settlements, hardship, write-off approval | Missing | Payment plan only |
| Payment verification, bank import, allocation, reversal | Missing | Receipt is recorded directly |
| Strategies, campaigns, allocation, My Work | Missing | |
| Tiers, entitlements | Not found | |

### Trust accounting: what the code does (P0 risks)

Read from `CollAgencyTrustTransactionService` and `CollAgencyClient`; not run.

1. **Remittance has no approval and no separation of duties.** One call by a user with manage rights clears the client's whole balance, issues and posts the commission invoice to the general ledger, and records the remittance. Nobody else approves it and there is no record of the bank payment to the client.
2. **No way to reverse a receipt.** There are only `RECEIPT` and `REMITTANCE` types. A wrong receipt cannot be corrected by an approved reversal; the plan requires one.
3. **No duplicate or status control on receipts.** No unique reference check; no claimed, verified, reconciled states. A receipt is trusted the moment it is typed in.
4. **Running balance kept on the client row** (`trust_balance`), updated by add and subtract. The client row has an optimistic version, but the debtor account update and the client update are separate saves; the balance is not recomputed from the ledger and nothing checks they agree. The plan says to avoid balances that can drift.
5. **Commission is one rate applied to the whole balance**, with an optional override typed at remittance time. Not versioned, no per-agreement rules, no permitted expenses. The plan's R10,000 / R1,500 / R100 / R8,400 example cannot be produced.
6. **VAT on commission is fixed at zero** (the code says it was left open on purpose) and the GL account codes (1100, 4000, 2100) are constants.
7. **A formatting slip:** the commission invoice description is built by joining strings but uses `%%`, and no formatting call is applied to that text anywhere in the module, so the invoice text contains a literal "%%" (for example "5%% of R1000"). Found by reading the code; not run.
8. Overpayment: a receipt larger than the debtor balance clamps the account to zero while the full amount goes to the client's trust balance; the excess is not tracked as unallocated.

## Shared findings

- Neither module uses the shared **approvals engine** (used by AP, Supply Chain, Fuel, Projects, Contracting, Expenses and others).
- Neither has tier limits or entitlements like Bookkeeping now has.
- The two modules are separate on purpose (`package-info` says so), and both are separately entitled in the plan; that matches the plans' advice. They duplicate payment plans and contact logs. The plans suggest sharing engines later; that is a larger change and is not proposed first.
- Permissions are three levels each (read, manage, admin). The plans want about 60 granular permissions. That is a later, high-risk change (see how Bookkeeping BK-9 was handled).

## Proposed order (smallest safe steps first)

**A. Collections Agency trust ledger controls (P0).** Receipt reversal as an approved, recorded step; duplicate-reference refusal; two-person remittance (prepare, then a different person approves; a recorded payment reference); the `%%` text; unallocated-excess tracking; a trust reconciliation view (ledger total against client balances). All off-by-default where behaviour changes, with tests. This is the part the plan calls the most dangerous.

**B. Debt Collection: put the existing back end on screen.** My Work, then Promise to pay, then Communications timeline, then Legal handover. No new rules; screens and tests against endpoints that already exist. Highest value for the least risk.

**C. Debt Collection write-off and settlement approval** using the shared approvals engine (off by default).

**D. Collections Agency basics:** mandate record with expiry; contact-hour rule; creditor statements in the portal.

**E. Entitlements and tiers** for both, built off, as was done for Bookkeeping.

**F. Later:** portfolio import with reconciliation, prescription monitoring, Section 129, allocation and strategies for the agency, granular permissions, scope by branch and team, bank import and allocation.

## Decisions needed from you

1. Start with A (agency trust controls) or B (screens for Debt Collection)? My recommendation: **A first**, because it is a financial-control gap in a module that holds other people's money; then B.
2. Who may approve a remittance in a one-person agency? The plan allows a self-approval with a reason only where the law and agreement permit it. Default proposed: **a second person is required; a sole user may self-approve with a recorded reason only if a setting is turned on** (same shape as Bookkeeping D2).
3. Is VAT on commission to be charged (15% if the agency is VAT registered)? Not decided in code; needs your accountant.
4. The 2026 regulatory fee amounts in the plan (Notice R.7207) have not been verified by me; they should be loaded as a versioned fee table only after a lawyer confirms them.

## Defaults adopted on 2026-12-09 ("use recommended defaults")

These are decisions of the owner, taken as the proposed defaults. None of them is a legal or tax opinion; the tax and legal ones are still for an accountant or lawyer to confirm.

| Item | Default adopted | Effect on the build |
|---|---|---|
| VAT on agency commission | Stays at zero (not charged) until an accountant confirms the agency's VAT position. | When built, a setting that is OFF by default; no VAT figures are produced meanwhile. |
| Commission on an overpaid excess | Commission is charged on the amount actually owed only, not on the excess. | The excess is shown as owed back to the debtor (see next row). |
| Refund of an overpayment to the debtor | Recorded as a payout from trust, needing a second approver (a sole user may self-approve with a recorded reason only if that setting is on; it is off). | Agency overpayment refund step, still to build. |
| Debtor merge | **Not built.** Possible duplicates stay a list for people to review; nothing is merged automatically. | Merging rewrites history and cannot be undone safely. |
| 2026 regulatory fee amounts, contact-hour values, prescription period, "payments restart the clock" | Held as settings that ship OFF or EMPTY, labelled "for counsel to confirm". No figure is preloaded. | Nothing enforces a legal value until it is entered. |
| Prescription-flagged accounts | Warn only; never blocked (already built). | None further. |
