# Warehousing: audit against the 10 Dec 2026 plan (2026-12-23)

**Scope.** The plan `04-WAREHOUSE-MODULE-PLAN-2026-12-10` was written against an older copy of the code ("GitHub main still shows the original V258 module"). This audit compares it with this repository (branch `hr-fixes`, migrations up to V637). Everything below was read from source; **nothing was compiled or run** (no Maven, Spring, database or browser in this workspace), so the 67 existing Java test files and 24 web test files are unverified here. Their pass/fail state is the owner's Maven and vitest run.

## 1. Size of what exists

| Item | Count |
| --- | --- |
| Controllers | 32 (221 endpoints; 2 public, portal login and register) |
| Application classes | 67; models 17; repositories 15; DTOs 43 |
| Migrations | 40 (V258, V599 to V637) |
| Java tests | 67 files under `platform/src/test/.../warehousing` |
| Web | 73 files under `pages/warehousing`, 24 test files (plus `warehousing-portal`) |
| Scheduled jobs | storage accrual daily 00:15 (zone `handyflow.warehousing.billing-zone`), notifications 08:00, webhook dispatch every 15 s, put-away sync every 5 min |

## 2. Plan statements that are already out of date

| Plan item | What the repo shows |
| --- | --- |
| Returns "missing" (B4) | Built: V607, `WhseReturnsService`, web `WhseReturnsTab` |
| Cycle count with approval (B6) | Built: V604, `WhseCycleCountService`, count approval right `WAREHOUSING_COUNT_APPROVE` |
| Task engine (B3), put-away | Built: V611, `WhseTaskService`, put-away rules and sync |
| Packing, dispatch states, manifests (U4) | Built: V618, V622, `WhseDispatchService`, `WhsePackingService` |
| Dock appointments (B12) | Built: V624, `WhseDockService` |
| Slotting moves (B14), replenishment | Built: V623, V625 |
| Outbox events and webhooks (G5) | Built: V626, `WhseOutboxTest`, `WhseWebhookDispatcher` |
| Operating model and industry profile (B19, B18 base) | Built: V627 |
| Ledger hardening (G2) | Built in V599: append-only trigger, idempotency key unique per tenant, arithmetic check, reconciliation view |
| Maker-checker (G3, part) | Built in V602 and later: adjustment, tariff, count and billing approval; the preparer cannot approve (`SeparationOfDutiesChecker`; a sole approver is allowed and flagged) |
| Never auto-allocate expired stock (U3) | Done: `WhseFefo.plan` skips blocked, expired and short-dated lots; allocation SQL takes only `AVAILABLE` status |
| Serials, split allocation and backorders | Built: V620, V621 |
| Item master (U1), location barcode | V605, V619 (dimensions, handling flags, location barcode); not re-verified field by field |
| Metering (G4, part) | Usage ledger V633, tier windows and overrides V634, `WhsePackageService` with enforcement `OFF / REPORT / ENFORCE`, default OFF and "no row = no limits" |

Note: V629 first allowed `REPORT`; V631 renames it to `MONITOR`, so the database, the Java enum and the plan now agree on OFF, MONITOR, ENFORCE.

## 3. Genuine gaps (not found in the code)

| Plan item | Finding |
| --- | --- |
| B5 activity rate cards (per receipt, pick, label, kit, VAS) | Not built. Billing has storage accruals, location fees (V617), free days, minimum charge and a basic handling fee |
| B10 kitting | Not built |
| B2 label printing (ZPL), LPN or SSCC pallets | Not built (barcodes on items and locations only) |
| B7 marketplace connectors (Shopify, WooCommerce, Takealot) | Not built; webhooks go out, nothing comes in |
| B8 carrier rates, labels, tracking | Not built; manifests only |
| B9 wave or cluster picking | Not built (no wave logic found) |
| B13 labour, B16 bonded, B17 cold chain readings | Not built (temperature appears only as an item flag) |
| B15 inter-warehouse transfers in transit | Not found as a transfer order; a TRANSFER movement type exists |
| Granular rights (section 8 of the plan) | Partly. Rights in code: READ, MANAGE, ADMIN, plus ADJUST_APPROVE, BILLING_APPROVE, COUNT_APPROVE, QC_RELEASE, TARIFF_APPROVE. The plan's RECEIVE, PICK_PACK, DISPATCH, COUNT, ALLOCATE_MANUAL, BILLING_PREPARE, CONFIG, EXPORT, and others do not exist |
| Analytics KPI set | Dashboard exists; the KPI set in section 7 of the plan was not checked in detail |

## 4. Findings in the existing code

| ID | Severity | Finding | Suggested fix |
| --- | --- | --- | --- |
| W-01 | Medium (slices 1 and 2 done in 0940 and 0941; ADJUST, REPORTS, EXPORT and the web still to do) | **Rights are coarse.** Of 220 endpoints (at the time of the audit), 92 need MANAGE or ADMIN and 29 need ADMIN only. Anyone with MANAGE can receive, pick, adjust (propose), prepare billing and change configuration. Only the five approval-type rights separate duties | Add the finer rights from plan section 8 with a migration that grants each new right to every role that holds MANAGE today, so nobody loses access; then tighten endpoints one controller at a time |
| W-02 | Medium | **No cross-client isolation test for the portal.** `WhsePortalDataService.requireAccess` checks the grant for (portal user, client), which looks right by reading, but only `WhsePortalInvoiceVisibilityTest` exists; no test proves one client cannot read another's stock, shipments, orders or invoices | Add a rules or service test for every portal data method |
| W-03 | Low | **Stale class comment** on `WhsePortalAuthController` says the permitAll and rate-limit entries still need adding. Both are present (`SecurityConfig` line 148; `RateLimitFilter` register 5 per hour, login 10 per 10 minutes) | Replace the comment |
| W-04 | Low | **The only module documentation in the repo** is the 6 Nov parity matrix. There is no overview, access model, billing guide, configuration, runbook or reference | Write the documentation set (as for HR and brokerage) |
| W-05 | Info | Withdrawn during review: the OFF, MONITOR, ENFORCE names agree (see section 2 note). Kept so the numbering stays stable | None |
| W-06 | Info | **Prices.** Packages carry limits only; no price is enforced or billed (as the plan says). Do not add prices until the owner approves the catalogue | Owner decision |
| W-07 | Info | **Fourth package limit.** Code and the owner-approved migration V631 call it "webhooks" (`WhsePackageRules.Limit.WEBHOOKS`, Enterprise unlimited); the 10 Dec plan reads it as "integrations". The plan's reading is the one to correct | Plan text only |
| W-08 | Info | The accrual job runs 00:15 in a configurable zone. `WhseBillableDayAccrualTest` exists; a weekend back-fill case was not confirmed by reading | Confirm the test covers a Saturday and Sunday gap |
| W-09 | Info | Plan G1 (verify patches 0693 to 0727 and V631 to V638 on the real database) is **not something this workspace can do**. The repo ends at V637, so V638 is not in this branch | Owner runs `mvn test -Dtest="Whse*Test"` and applies migrations to a copy of the database |
| W-10 | Medium (done in 0944: lot trace endpoint and screen) | **No recall trace.** The plan asks for "given a batch, list every receipt, location, order and customer in under 5 seconds". `WhseLotService.block` returns only the open orders holding the lot. Receipts, locations and shipped orders are not listed in one place, although `whse_stock_movements`, `whse_order_lot_allocations` and the lot id make it possible | Build a lot trace report (read-only) if you want it |
| W-11 | Low (endpoint added in 0945; no web button yet) | **Nightly accrual re-checks only the last 3 nights** (`CATCH_UP_DAYS`). A weekend is covered; an outage of four nights or more leaves days unbilled until someone runs them | Make the window longer, or add a "back-fill from date" admin action; owner choice |

## 5. Proposed fix order (behaviour-preserving first)

1. **0938** W-02 portal isolation tests and W-03 comment fix (tests and a comment only).
2. **0939** Warehousing documentation set (W-04), same shape as HR and brokerage.
3. **0940+** Finer rights (W-01): migration plus endpoint changes, one controller group per patch, old rights still work.
4. **Then** build items needing owner decisions: activity rate cards (B5), returns billing event, label printing (B2), kitting (B10), connectors (B7, B8), wave picking (B9).

## 6. Questions for the owner

1. Do you approve building finer warehouse rights (W-01) with every existing MANAGE holder keeping today's access?
2. Rate cards: which events are billable (per receipt, pallet, carton, unit, order, line, pick, labelling, kitting, manual), and per-client or per-tariff-version? No prices will be invented.
3. First marketplace and courier to connect (plan suggests Takealot plus one aggregator)?
4. Mobile hardware target (Zebra or Honeywell Android scanners, or phones only)?
5. Should Supply Chain internal inventory move onto this engine long term, or stay separate?
6. (Resolved by reading V631: the fourth limit is webhooks.)
