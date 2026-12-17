# POS — implementation roadmap

This replaces the brief's eight phases with the order the audit supports. It is a proposal; sizes are relative (S, M, L, XL), not time.

## Phase 0 — audit (this set of documents). Done

## Phase 1A — Make today's POS safe (no new screens)

Goal: nothing that exists can lose or misstate money. Every item is behaviour-preserving for honest use and reversible by a tenant setting where it refuses something.

| # | Change | Fixes | Size |
|---|---|---|---|
| 1A-1 | Characterisation tests for sale, refund, void, close | F-21 | M |
| 1A-2 | Server price from Catalogue; override and discount limit by permission and tenant setting; input validation (qty > 0, price ≥ 0, discount 0 to 100, method list) | F-01 | M |
| 1A-3 | Client key (`clientKey` or `Idempotency-Key`), unique per tenant; counter-based numbering; screen sends the key | F-02 | M |
| 1A-4 | `@Version` on stock; unique partial index on open session | F-03, F-10 | S |
| 1A-5 | Attach every sale and refund to the open session; include non-cash in totals; cash refunds and split cash parts in expected cash | F-05, F-09 | M |
| 1A-6 | Transaction discount allocated to lines (VAT and refunds correct) | F-07 | M |
| 1A-7 | Void and refund rules: refund cap by amount paid, void restores only unrefunded quantity, void refused after close unless reversed | F-08 | M |
| 1A-8 | Refund needs `POS_REFUND` (alias `POS_MANAGE`); reason codes | F-12 | S |
| 1A-9 | Audit log table and writes for sale, price override, discount, void, refund, session open/close | F-13 | M |
| 1A-10 | Ledger posting: record failure instead of silent return; include non-cash tenders and refunds; account codes from a per-tenant map with the current codes as default | F-05, F-06 | L |
| 1A-11 | Cross-tenant and permission tests on every endpoint | isolation | M |

Exit: all critical scenarios in the test strategy pass; no change to stock ownership yet.

### Phase 1A status

| # | Status |
|---|---|
| 1A-1 characterisation tests | Started in 0655 (sessions and sale); refund, void and close still to do |
| 1A-4 locking, one open session | Done in 0655, pending your Maven run |
| 1A-2 price and discount control, input checks | Done in 0656 (price control off by default) |
| 1A-3 safe retry, numbering | Done in 0657 |
| 1A-5 accurate cash-up | Done in 0658 (setting, off by default) |
| 1A-6 sale discount, refund amount; 1A-7 void rules | Done in 0659 |
| 1A-8 refund authority, limit, reason code; 1A-9 audit | Done in 0660 |
| 1A-10 session journal | Done in 0661 (netting off by default) |
| 1A-11 isolation and permission tests | Done in 0662. **Phase 1A complete**, pending your Maven run |

## Decision gate: stock ownership (OD-01)

The stock *design* is in `POS_STOCK_FACADE_DESIGN.md`. Work that does not depend on the answer may proceed:

| Step | Status |
|---|---|
| 1B-1a stock port + legacy implementation (no behaviour change) | Done in 0664 |
| 1B-1b `StockFacade` in Supply Chain | Done in 0667 (nothing calls it yet). OD-01, OD-08, S-1, S-6 answered 2026-12-16 |
| 1B-1c `SupplyChainStock` port implementation, `stock_source` and `allow_negative_stock` settings, `pos` to `supplychain` dependency | Done in 0668. No tenant is switched; S-2 answered with a default (see changelog) |
| 1B-1d report, copy, switch and revert (`/pos/stock-cutover/*`, POS_ADMIN) | Done in 0669. No tenant is switched until someone calls it |
| 1B-1e screens, refusals and cut-over panel | Done in 0670. A switch is now safe to use on a real tenant once the owner's Maven run is green and the checks below pass |

## Phase 1B — Foundation

| Item | Size |
|---|---|
| Stock through the Supply Chain facade, migration, retire POS stock (if OD-01 = Supply Chain) | XL |
| Tills and per-till sessions | L — design in 0671 (`POS_TILLS_DESIGN.md`), 1B-2a data and admin routes in 0672, 1B-2b session resolution in 0673, 1B-2c screens in 0674, 1B-2d Z-report per till in 0679 (tills done, apart from the owner's Maven and browser check); locations and device records deferred |
| Payment records with lifecycle (cash, external card terminal recorded, EFT), refunds to method | L — design in 0675 (`POS_PAYMENTS_DESIGN.md`), 1B-3a data and rules in 0676, 1B-3b sale/refund/void in 0677, 1B-3c toggle and receipt lines in 0678; provider calls wait for OD-06 |
| Receipt as stored document, reprint log | M — plain till slip done in 0665 (off by default); numbered tax invoice waits for OD-13 |
| Granular permissions, policy table, approval workflow for refund and discount | L |
| Pricing: price lists, quantity breaks (no promotions yet) | L |
| ~~Outbox for stock and ledger events~~ replaced by a session ledger status, a needs-attention list and no silent failures | M — design in 0680 (`POS_POSTING_STATUS_DESIGN.md`), 1B-4a status and no silent failures in 0681, 1B-4b attention list in 0682, 1B-4c banner in 0683; the general outbox waits for offline (Phase 3) |

## Phase 2 — Retail operations

Shift and cash management (drops, paid-outs, blind count, handover, variance approval), returns and exchanges with disposition, reconciliation view, sales by till and cashier, margin report.

Design and slicing (2A to 2F) in 0684: `POS_PHASE2_DESIGN.md`. 2A server side (sales by till and cashier) in 0685, screen in 0686; 2F reconciliation in 0687 (server) and 0688 (screen); 2B cash movements in 0689 (server) and 0690 (screen); 2E margin in 0691 (server) and 0692 (screen); 2D disposition in 0693 (server) and 0694 (screen). Exchanges: design 0695, server 0696, screen 0697.

Phase 3 purchase suggestions: design 0698 (`POS_PURCHASE_SUGGESTIONS_DESIGN.md`). Supply Chain already has the recommendation engine, so POS only shows it; no second engine. Built in 0699 (the Running low card).

Phase 3 customer link and history: design 0700 (`POS_CUSTOMER_LINK_DESIGN.md`).

## Phase 3 — SME growth

Promotions, CRM link and history, loyalty and gift cards, mobile POS on the same service, offline cash (R1 to R8), purchase suggestions from Supply Chain.

## Phase 4 — Profiles

Hospitality, wholesale, service counter, forecourt shop. Each is an extension that adds screens and rules, not a ledger.

## Phase 5 — Multi-branch and enterprise

Location hierarchy, central pricing and policy, regional reporting, API and integration administration.

## Phase 6 — Resilience

Hardened sync, device management, monitoring, event recovery, scale testing.

## Phase 7 — Intelligence

Forecasting and anomaly detection, after the data is trustworthy. AI is paused by owner decision and stays out until you lift it.

## Rules for every phase

Document intent and affected files; re-runnable migration tested twice on a scratch schema; additive API; backend and screen together; tests first for the rules; update README and CHANGELOG; report remaining gaps. A passing build is not declared production readiness.

## Not in the first release

Forecasting, AI recommendations, custom payment processing, every hardware integration, e-commerce, a second stock system, a second ledger, franchise royalties.

## Suggested first three patches

1. 1A-1 characterisation tests plus 1A-4 (locking and unique open session): smallest, safest.
2. 1A-2 and 1A-3: server price and idempotency, with screen changes.
3. 1A-5 to 1A-7: session, discount, refund and void correctness.

## After the 2026-12-17 decisions

Every open decision was answered. The work, its order and four things the answers did not foresee are in `POS_DECISIONS_IMPLEMENTATION_MAP.md` (0705). First builds: R1 reconciliation report, C1 card-number refusal, F1 closed-but-never-attempted journals visible, S1 no-type stock report. Then audits and designs for tax (OD-02), account sales and tax invoices (OD-10, OD-13), Supply Chain stock counts (OD-07, OD-09), gift cards and loyalty (OD-11), offline (OD-15), and the per-tender shift journal (OD-05).

