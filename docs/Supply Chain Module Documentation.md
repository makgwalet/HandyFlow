# Supply Chain Module Documentation

Nov 18, 2026 · @Thabang

The Supply Chain module runs procure-to-pay for one company: it takes a request to buy, checks it against budgets and price rules, orders, receives and inspects the goods, matches the supplier's invoice to what was ordered and received, and handles returns, tenders and contracts along the way. It is written and delivered as patches; none of it has been compiled or run in the review sandbox, so run `mvn test` before relying on it.

## Overview

| Area | What it covers |
| --- | --- |
| Suppliers | Register, bank details with independent verification, compliance documents, block and approve, supplier portal |
| Requisitions | Request to buy, approval, conversion to a purchase order |
| Budgets | Department, cost-centre and project budgets, sub-budgets, warn or hard stop, commitments |
| Purchase orders | Draft, approval limits, amendments and versions, send, acknowledge |
| Receiving and stock | Goods receipts with rejections and reversal, inventory with opening stock, quarantine, quality inspections |
| Invoices | Line-level three-way match, exceptions, attachments, foreign currency, payment guard |
| Returns and claims | Return or claim with approval and a credit note |
| Tenders (RFQ) | Invite suppliers, capture quotations, score, award, raise the PO |
| Contracts | Agreed prices, renewal, termination, savings report |
| Replenishment and analytics | Reorder suggestions, spend and supplier performance |

**How it is built.** Spring Boot 3.4.5 (Modulith) with JdbcTemplate and JPA services, Postgres 16 and Flyway migrations. Code lives in `za.co.handyflow.platform.supplychain` (`api`, `application/internal` with about 59 service and rule classes, `domain`, `dto`). Migrations are V730 to V738 and V760 to V768. The web app is `handyflow-web/src/pages/supply-chain` (15 tabs, switched in `SupplyChainPage.tsx`) plus supplier-portal pages at `/supplier-portal`.

## Process flow

&#91;embedded content: procure-to-pay flow · 10 steps\]

Requisitions and tenders both end in a purchase order. An invoice is paid only after the three-way match and a second person's approval; returns and claims come back as credit notes.

## Screens

The Supply Chain page has 15 tabs; the supplier portal is a separate set of pages for suppliers.

| Tab | What a user does there |
| --- | --- |
| Dashboard | Summary tiles and counts |
| Suppliers | Register and edit a supplier (reg number, VAT, BBBEE level, payment terms, bank details, currency) |
| Purchase Orders | Create a PO and add lines; submit for approval; return for revision; see goods receipts and their PDF |
| Inventory | Stock by location with reserved, reorder point and value; set opening stock |
| Invoices | Record a supplier invoice, see the match result, attach files (Add File), approve, pay with a reference |
| Requisitions | Raise a request (type, department, cost centre, project, lines), submit, approve or reject, convert to a PO |
| Tenders | Five-step create (details, items, suppliers, scoring, review), capture quotations, compare, award with a reason |
| Budgets | Create budgets and sub-budgets; "Would this spend fit?" test |
| Contracts | Status tiles (Active, Expiring within 60 days, Expired, Draft); activate; terminate with a reason; savings report |
| Returns | Return goods or raise a claim, send for approval, record the credit note |
| Quality | Start an inspection on a posted receipt; release quarantined stock with a reason |
| Replenishment | Items at STOCKOUT, CRITICAL or REORDER level |
| Access | Approval limits; supplier portal invitations |
| Policy | Budget basis, VAT recoverability, price tolerance, base currency, category tolerances, supplier VAT, exchange rates |
| Analytics | Spend, savings and supplier performance |

**Supplier portal** (`/supplier-portal`). A supplier invited from the Access tab signs in and sees only its own orders and the tenders it was invited to.

**Without a web screen in this build:** goods-receipt posting, contract creation, supplier compliance documents and bank-change proposals (API only).

## Rules and controls

Most rules are company settings, not fixed code. The pure rule classes (`ScmPolicyRules`, `ApprovalLimitRules`, `PriceOverrideRules`, `BudgetHierarchyRules`) are unit tested without a database.

| Control | How it works |
| --- | --- |
| Budgets | Cover a department, cost centre or project for a date range. When one runs out it does nothing (NONE), warns (WARN) or blocks (HARD\_STOP). Active budgets are locked while a PO is committed, so two simultaneous approvals cannot both pass a hard stop. |
| Sub-budgets | A child budget is allocated out of a parent. Direct spend on the parent may only use its unallocated part. |
| Budget basis | Set in the policy: `EX_VAT`, `INC_VAT` or `NET_OF_RECOVERABLE` (recoverable VAT percentage, overridable per supplier). Saving a change restates existing commitments and the audit records how many were restated or skipped. |
| Currency | One base currency per company. Exchange rates are dated. A PO, requisition or invoice in a currency with no rate on that date is refused with 409 `NO_EXCHANGE_RATE`. Budgets must be in the base currency (400 `BUDGET_CURRENCY`). |
| Price check | A buyer price above the baseline by more than the tolerance (company figure, or per category) needs a quotation reference and a reason, and goes to a price-override decision. Awarded tender POs are assessed too, with reason `SUPPLIER_QUOTATION`. |
| Approval limits | Per user or role and per document type (PO, price override and others) with an amount ceiling. A price-override limit caps the total increase an approver may allow. |
| Second person | The requester cannot approve a requisition, a price or budget override, a return, an invoice, or a supplier bank change they started. |
| Receiving | The PO line decides the item. A rejection needs a reason. Over-receipt tolerance is `app.scm.receiving.over-receipt-tolerance-pct` (default 0). A receipt can be reversed unless an invoice, over-invoicing or consumed stock stands in the way. Inventory rows are locked when quantity changes. |
| Invoice match | Line-level quantity, price and VAT against the PO and receipt. A duplicate supplier reference is refused. Line totals are computed on the server. Attachments are limited to 10 MB. |
| Suppliers | Bank changes are proposed, then verified independently, then applied. Compliance documents carry expiry dates and are re-checked at tender award. |

**Config keys.** `app.scm.receiving.over-receipt-tolerance-pct` (0), `app.scm.budget.near-limit-pct` (90), `app.scm.budget.include-vat` (false), `app.scm.sod.enforce` (false), `app.scm.amend.delivery-terms-material` (true), `app.scm.rfq.min-invitations` (2), `app.scm.supplier.required-documents`, `app.scm.supplier.document-expiry-warning-days` (30), `app.scm.supplier.require-verified-documents` (false).

**Set price-override limits before enforcing approval limits.** With enforcement on, an approver with no limit for price increases (and none for all documents) can no longer approve one.

## Roles and permissions

Access is by permission, granted through roles. Every controller carries the module guard, so a company whose plan lacks Supply Chain gets 403 on every call. The permissions below are the ones the API checks.

| Permission | Allows |
| --- | --- |
| `SCM_READ` | View the module's screens and lists |
| `SCM_ADMIN` | Policy, exchange rates, supplier price lists and every admin write |
| `SCM_SUPPLIER_MANAGE`, `SCM_SUPPLIER_APPROVE`, `SCM_SUPPLIER_BLOCK` | Maintain, approve and block suppliers; upload their documents |
| `SCM_SUPPLIER_BANK_VERIFY` | Independently verify a bank-detail change |
| `SCM_REQUISITION_CREATE`, `SCM_REQUISITION_APPROVE` | Raise and approve requisitions |
| `SCM_PO_CREATE`, `SCM_ORDER` | Create and work purchase orders |
| `SCM_PRICE_OVERRIDE_APPROVE` | Decide a price above tolerance |
| `SCM_BUDGET_MANAGE`, `SCM_BUDGET_READ`, `SCM_BUDGET_OVERRIDE` | Maintain budgets, read them, and override a hard stop |
| `SCM_APPROVAL_LIMIT_MANAGE` | Set approval limits |
| `SCM_RECEIVE`, `SCM_RECEIVE_REVERSE` | Post and reverse goods receipts |
| `SCM_INVENTORY`, `SCM_QUALITY_MANAGE` | Stock and opening balances; inspections and quarantine |
| `SCM_INVOICE` | Record, match, attach and pay supplier invoices |
| `SCM_RETURN_MANAGE`, `SCM_RETURN_APPROVE` | Raise and approve returns and claims |
| `SCM_RFQ_MANAGE` | Run tenders and award |
| `SCM_CONTRACT_MANAGE` | Create, activate and terminate contracts |

`app.scm.sod.enforce` (default false) turns on the wider separation-of-duties checks; which second-person rules depend on it should be confirmed in the Access tab.

## API and data reference

All paths start `/api/v1/supply-chain` unless shown. Responses use the standard `ApiResponse` wrapper.

| Controller | Path | Purpose |
| --- | --- | --- |
| `ScmController` | `/` | Suppliers, supplier items, inventory, purchase orders, goods receipts, supplier invoices and attachments |
| `ScmRequisitionController` | `/requisitions` | Requisitions and conversion to PO |
| `ScmBudgetController` | `/` | Budgets, hierarchy, spend-fit test |
| `ScmProcurementPolicyController`, `ScmPolicyRefinementController` | `/procurement-policy`, `/exchange-rates`, `/savings/contracts` | Policy, category tolerance, supplier VAT, rates, savings |
| `ScmApprovalLimitController` | `/approval-limits` | Approval limits |
| `ScmReceivingController` | `/goods-receipts` | Receipt lines, reverse |
| `ScmMatchController`, `ScmMatchSettingsController` | `/supplier-invoices`, `/match-tolerances` | Three-way match and exceptions; match tolerances |
| `ScmAmendmentController` | `/` | PO amendments and versions |
| `ScmQualityController`, `ScmQuarantineController` | `/quality-inspections`, `/quarantine` | Inspections, quarantine and release |
| `ScmReturnController` | `/returns` | Returns and claims |
| `ScmRfqController` | `/rfqs` | Tenders, quotations, comparison, award |
| `ScmContractController` | `/contracts` | Contracts, activate, terminate, price check |
| `ScmReplenishmentController` | `/replenishment` | Reorder suggestions |
| `ScmSupplierComplianceController`, `ScmSupplierGovernanceController` | `/suppliers`, `/` | Documents; lifecycle, bank changes, audit |
| `ScmAnalyticsController` | `/analytics` | Spend and performance |
| `ScmSupplierPortalAdminController` | `/` | Portal invitations and access |
| `SupplierPortalAuthController`, `SupplierPortalController` | `/api/v1/supplier/portal` | Supplier sign-in and portal data |

**Migrations.**

| Version | Content |
| --- | --- |
| V730 to V732 | Invoice line matching; goods-receipt controls and reversal; PO versions and amendments |
| V733 to V734 | Supplier lifecycle and bank-change control; supplier documents |
| V735 to V737 | Requisitions; budgets and commitments; RFQs and quotations |
| V738 | Invoice lines replace the legacy table |
| V760 to V763 | Permission seed; tolerances, budget guard and invoice coding; contracts, returns, quality; quarantine and credit link |
| V764 to V766 | Procurement financial policy; budget hierarchy; approval limits |
| V767 to V768 | Supplier portal; policy refinements (category tolerance, supplier VAT, exchange rates, `sc_fx_rate`, base currency) |

The next free number is V769. Fuel migrations V725 to V729 may collide with the older SCM numbers, so check before merging branches.

## Known limits and what is pending

The Java has not been compiled and no Maven or Docker run has happened in the review sandbox; the pure rules (13 tests) were compiled and run on their own, and the web suite (107 tests) and the type check pass. Patches are applied with `git am -3` on the Windows checkout.

| Item | Status |
| --- | --- |
| Run `mvn test`, restart the backend so V765 to V768 run, click through the new screens | Waiting on the project owner |
| Receiver may override unit cost at goods receipt | Open decision: allow, cap at a percentage, or ignore |
| Buyer may override unit cost on conversion to a PO | Open decision: add a tolerance over the approved estimate? The price check and override approval now cover part of this |
| Budget basis (ex-VAT, inc-VAT, net of recoverable) | Choose before go-live; do not flip mid-year |
| Budgets already held in a non-base currency | Not converted: close and recreate them |
| Changing the base currency | Restates commitments but does not convert historical rates; re-enter rates |
| Overlapping active budgets | Checked in the service only; no database exclusion constraint, so not race-proof |
| Two receipts touching the same stock items in opposite order | Possible database deadlock; sort lines by item before locking |
| Bank-change enforcement in the payment run | Listed as pending in the 17 Nov notes; verify against the code |
| Per-company match tolerances | A settings endpoint exists; the 17 Nov notes called the lookup a stub, so confirm it is per company |
| Integration tests | Missing: concurrent PO approval against a hard stop, amendment withdraw, receipt reversal after a partial invoice, requisition double-submit |
| Web forms | No screen for goods-receipt posting, contract creation, supplier documents or bank-change proposals |
| Supplier scorecard, quotation-validity and tender-closing reminders | Not built |

Owner notes: `SCM-BUILD-STATUS-2026-11-17`, `SCM-PENDING-2026-11-17`, `SCM-ENGINE-AUDIT-2026-11-18` and the known-limits `NOTES.md` carry the detail. The companion test script is the Supply Chain Module Test Script and Data doc.
