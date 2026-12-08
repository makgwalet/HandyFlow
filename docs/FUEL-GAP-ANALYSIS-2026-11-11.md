# HandyFlow Fuel: current build vs the 15-engine target

Date: 2026-11-11. Basis: code at commit 319a1ecb (backend `platform/.../fuel`, web `handyflow-web/src/pages/fuel`), the 28 Oct readiness audit, and the attached "One integrated platform" vision document. Read-only review: no code changed, nothing was run.

## 1. Verdict

What exists is a **depot-and-tank stock tracker with simple deliveries**: about 3,300 lines of backend, 2,200 lines of web, 25 endpoints, 5 tables, one unit test file. It covers roughly **Engine 6 (stock) at 40%** and slivers of Engines 8, 12 and 14. Engines 1–5, 7, 9–11, 13 and 15 are essentially absent. The vision is a different, much larger product (order-to-cash for bulk supply, then retail, then truck stop). The existing code is a usable seed for the stock ledger and the delivery receipt, not a base to extend gradually without first fixing its integrity problems.

## 2. What exists today

| Area | Built |
|---|---|
| Tanks | Create/edit/deactivate, fuel type, capacity, current litres, low-stock threshold, weighted-average cost, days-until-empty forecast, reorder suggestion |
| Suppliers | Name/contact/account number; supplier statement PDF |
| Receipts (stock in) | Receive into a tank (capacity-checked), supplier, delivery note, invoice ref, WAC recalculation |
| Dispatches (stock out) | Issue to vehicle, asset, customer or named recipient; odometer/hours; cost snapshot; large-dispatch review via Approvals; event to Fleet that creates a fuel fill-up |
| Dip readings | Actual vs calculated, variance, negative-variance alert (theft/leak signal) |
| Customer deliveries | Schedule, complete with receiver, ID badge, meter start/end, signature URL, on-behalf signing; receipt number; delivery receipt PDF; overdue/reminder scheduler |
| Reports | Tank reconciliation PDF, usage PDF, margin report (permission FUEL_MARGIN_READ) |
| Web | Dashboard, Tanks, Suppliers, Receipts, Dispatches, Deliveries, Margin tabs |
| Security | FUEL_READ / FUEL_MANAGE on every endpoint, module guard, soft delete, optimistic version on entities |

## 3. Confirmed defects (found by reading the current code)

These are the open audit findings FUE-01/02/03/08. All four are still present.

| # | Defect | Evidence | Effect |
|---|---|---|---|
| D1 | **Delivery can be completed twice.** `completeDelivery` loads the delivery and deducts stock without checking status; `FuelDelivery.complete()` sets DELIVERED unconditionally | `FuelService.completeDelivery`, `FuelDelivery.complete` | Double tap or retry deducts the tank twice and issues a second receipt number. Cancelled deliveries can also be "completed" |
| D2 | **No quantity validation.** Request DTOs only have `@NotNull`; no `@Positive` | `DispatchFuelRequest`, `ReceiveFuelRequest`, `CompleteDeliveryRequest`, `CreateDeliveryRequest` | A negative dispatch passes `removeStock` (the "insufficient" test is only `litres > current`) and **adds** fuel; a negative receipt removes it. Stock can be inverted at will |
| D3 | **Cross-tenant vehicle reference.** `dispatchFuel` publishes the event for any `vehicleId` without checking it belongs to the tenant | `FuelService.dispatchFuel` | One tenant can write a fill-up and odometer onto another tenant's vehicle (the Fleet handler loads by id only) |
| D4 | **No lifecycle or correction path.** `FuelDelivery.dispatch()` and `cancel()` exist in the domain but no endpoint calls them; no reversal of receipts/dispatches/deliveries | grep of service and controller | Wrong entries can only be hidden by an adjustment that does not exist; IN_TRANSIT is unreachable |
| D5 | **No invoicing hand-off.** A completed delivery has `totalAmount` but nothing creates an invoice or tracks "delivered, not invoiced" | no invoice references in module | Revenue can silently go unbilled; this is the vision's "critical invoice rule" |
| D6 | **Concurrency relies on optimistic version only; the user sees a raw 409/500** | entities have `@Version`, no retry/message | Two attendants dispatching from one tank at once: one fails unpredictably |
| D7 | **Tests:** one `FuelFacadeImplTest`; no tests for stock arithmetic, deliveries, dips, approvals, tenant isolation; no web tests | test tree | Nothing guards D1–D4 |

## 4. The 15 engines: where the build stands

| # | Engine | Priority | State | Note |
|---|---|---|---|---|
| 1 | Supplier & procurement | P0 | 10% | Supplier record only. No licences, contracts, POs, price agreements, supplier invoice matching |
| 2 | Customer & commercial accounts | P0 | 0% | Deliveries carry a bare `customerId`. No customer profiles, sites, contacts, classification, credit |
| 3 | Enquiry, quotation & contract | P0 | 0% | |
| 4 | Customer order management | P0 | 0% | Delivery is the nearest thing; there is no sales order, no lifecycle, no partial/split, no backorder |
| 5 | Supply planning & allocation | P0 | 5% | Days-until-empty forecast only. No reservations, no available-to-promise |
| 6 | Depot, tank & stock ledger | P0 | 40% | Tanks and movements exist but **no ledger**: stock is a mutable number on the tank, no depots, no transfers, no adjustments, no owner/custodian, no in-transit/quarantine |
| 7 | Transport & delivery planning | P0 | 0% | Driver and vehicle are free-text strings on a delivery. No tanker, compartments, routes |
| 8 | Loading, dispatch & delivery execution | P0 | 25% | Receipt PDF, signature URL, meter readings exist. No loading record, seals, photos, arrival, loaded-vs-received variance, mobile capture |
| 9 | Retail forecourt & pumps | P0 retail | 0% | |
| 10 | Truck stop | P1 | 0% | Reuse Bookings/POS/Fleet as the vision says |
| 11 | Credit, accounts & payments | P0 | 0% | Must integrate with Invoicing/AR, not duplicate |
| 12 | Pricing, costing & profitability | P0 | 25% | WAC and cost snapshot on sale, margin report. No price lists, contract/volume/depot pricing, cost-to-serve |
| 13 | Invoicing, documents & reconciliation | P0 | 0% | See D5 |
| 14 | Licensing, safety & compliance | P0 | 0% | No licence register, calibration, inspections |
| 15 | Reporting & AI | P1/P2 | 15% | Three reports; no dashboard drill-down |

## 5. Decisions needed from you before building

1. **Which customer segment first?** The vision says bulk order-to-cash (mine/farm/construction) is the centrepiece. The existing code and the audit's "Solo R299" tier point to a small supplier or a farm with its own tank. Recommendation: **follow the vision's Phase 1 (wholesale supply)**, keep the existing own-tank usage as the small-business mode ("Internal dispensing").
2. **Customer master.** Reuse CRM customers (shared master) or a Fuel-specific commercial account linked to a CRM customer. Recommendation: CRM customer plus a thin `fuel_customer_account` (credit limit, terms, price agreement, delivery sites), so no second customer ledger.
3. **Invoice route.** Create invoices through the existing Invoicing module (Agriculture already does this). Needs your confirmation that Invoicing's current P0 (INV-01, ledger posting) is being handled separately, because Fuel invoices would inherit it.
4. **Legal entity / licence scope in Phase 1.** Single legal entity per tenant for now, with licence fields on the depot, or full multi-entity from day one? Recommendation: single entity, but put `legal_entity_id` on depots, stock and orders now so multi-entity does not need a data rebuild.
5. **Stock ledger migration.** Converting tank balance to an append-only movement ledger changes every stock write. Recommendation: do it once, in Stage 1, with a backfill migration that creates an opening-balance movement per tank.
6. **Retail and truck stop.** Park until wholesale is stable (vision Phases 3–4).

## 6. Recommended plan

**Stage 0: integrity patch (small, do first, no new features).** Fixes D1–D4 and D7 and nothing else.
- Positive-quantity and price validation on all request DTOs; reject zero/negative.
- Delivery state machine: SCHEDULED → IN_TRANSIT → DELIVERED / CANCELLED, with a guard in the entity, endpoints to dispatch and cancel, and complete allowed only from SCHEDULED/IN_TRANSIT.
- Tenant check on `vehicleId`, `assetId`, `customerId`, `supplierId` before use.
- Pessimistic lock (or retry on version conflict) on tank updates, with a clear "tank changed, try again" message.
- Reversal endpoints for receipt, dispatch and delivery (reason required, audited, restores the tank, needs FUEL_MANAGE plus approval above a threshold).
- Backend tests for each of the above, including a two-tenant test; vitest for the screens that change.
- Effort: about 3–5 days.

**Stage 1: stock ledger and customer master (about 3–4 weeks).** Append-only stock movements, depots, transfers, adjustments, reservations (available-to-promise = physical − reserved − safety stock); customer account with sites, credit limit and terms; product catalogue with grades.

**Stage 2: order-to-cash core (about 4–6 weeks).** Quotation (versioned), sales order with credit check and allocation, partial/split delivery, loading record (loaded vs received, seals, tolerance-based variance), delivery receipt/POD with signature and photos, invoice-eligible queue and invoice creation through Invoicing, "delivered not invoiced" report.

**Stage 3: distribution (about 3–4 weeks).** Tankers with compartments, driver allocation (from Fleet/HR), planning screen, driver mobile PWA with offline capture, customer portal (orders, receipts, statements).

**Stage 4: commercial depth.** Price lists and contract pricing, cost-to-serve, supplier POs and invoice matching, compliance register, executive dashboard with drill-down.

**Stage 5+: retail forecourt, then truck stop, then AI/IoT**, per the vision's phases.

Each stage ships as numbered patches in the same way as Events, with tests, and a test script.

## 7. Acceptance scenarios to adopt (from the vision, section 11)

Mine 30,000 L order priced, credit-checked and allocated; insufficient stock offers backorder/partial; over credit limit holds the order; loaded vs received variance recorded and reviewed (never auto-written-off); signed receipt available to the customer; completed delivery becomes invoice-eligible and stays visible if invoicing fails; duplicate mobile submissions create one delivery; tenant isolation, concurrency, approval segregation, period locking and audit history tested.

## 8. Honest limits of this review

I read code and the audit; I did not run the backend, query the database, or open the screens in a browser. Defect statements D1–D4 come from reading the methods named and should be confirmed by the Stage 0 tests, which will fail first, then pass.
