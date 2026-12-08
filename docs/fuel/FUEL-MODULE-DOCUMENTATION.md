# Fuel module: documentation

Written 7 Dec 2026 from the code on `feat/theme-token-phase0` (with FUEL-01 to FUEL-38 applied), the Fuel audit (`claude/MODULE-AUDIT-fuel.md`) and the progress docs (`claude/FUEL-PROGRESS*.md`). Where something is not confirmed in code or on a running system, it says so. The audit is the place for findings; this document describes how the module works.

## 1. What Fuel is

Fuel & Logistics runs fuel stock and fuel selling for a company. It has four divisions, which a company switches on under Operating profile (`WHOLESALE_SUPPLY`, `DISTRIBUTION`, `RETAIL_FORECOURT`, `TRUCK_STOP`). The smallest use is a single site with its own diesel tank: receive fuel, dip the tank, dispatch fuel to vehicles and machines, and keep the stock book right.

| Area | What it covers |
|---|---|
| Stock (own tanks) | Tanks, depots, receipts from suppliers, dispatches to vehicles, machines and customers, dip readings, transfers, adjustments with approval, stock ledger, reservations |
| Purchasing | Suppliers, supplier bank details, requisitions, purchase orders, supplier invoices matched to receipts, hand-off to Accounts Payable, landed cost, reorder rules |
| Sales and distribution | Customer accounts and sites, price lists and contract prices, enquiries, quotes and sales orders, credit check, loads (deliveries), routes, tankers and compartments, driver app, proof of delivery, load variances, returned fuel, invoicing, statements |
| Forecourt | Pumps, shifts, meter readings, cash-up, shift adjustments, POS and gauge imports with review, supply reconciliation |
| Truck stop | Bays and parking, stay requests and stays, tabs, customer portal |
| Compliance | Licences and certificates for tankers and drivers, evidence with verification, reminders, eligibility checks for loading, enforcement |
| Reports | Usage report, supplier statement, tank reconciliation, delivery receipt (PDFs); dashboard; group report; cost to serve; margin |

## 2. How it fits in the platform

| Item | Detail |
|---|---|
| Stack | Spring Boot 3.4.5, Java 21, Postgres 16, Flyway, Hibernate 6.6, Spring Modulith. Web: React 19, Vite, TypeScript, Vitest. |
| Module rule | `fuel/package-info.java` allows Fuel to depend on `shared`, `billing`, `crm`, `identity`, `notifications`, `approvals`, `invoicing`, `hr`, `ap`, `bookings`, `audittrail` (and their named interfaces). Nothing else. `ArchitectureVerificationTest` checks this and is currently red (section 12). |
| Fleet link | Fuel does not depend on Fleet. When fuel is dispatched to a vehicle, Fuel publishes `FuelDispatchedToVehicleEvent`; a listener in Fleet (`FleetFuelDispatchEventHandler`, which sits under `fuel/application/internal` but declares package `fleet.application.internal`) creates the fill-up costed at the tank's average cost. A reversal publishes `FuelDispatchReversedEvent`, which removes it. |
| Facade | `FuelFacade` lets other modules read own-tank dispatches (`findOwnDispatches`, `findOwnDispatch`). |
| AP | Fuel calls `ApFacade` to create a draft AP bill from an approved supplier invoice. AP is always on (`ModuleRules.ALWAYS_ON`), so the check is `Modules.isOn(tenantId, "ap")`, not the paid-module list. |
| Invoicing | Delivered loads, stays and tabs are invoiced through `InvoicingFacade`. VAT per product comes from `FuelVatRules`. |
| Time | South African time (Africa/Johannesburg) for month ranges, report dates, schedulers and customer-facing times. |

## 3. Data model (main tables, by area)

About 90 Fuel migrations. Entities are in `fuel/domain/model`.

| Area | Entities |
|---|---|
| Stock | `FuelTank`, `FuelDepot`, `FuelReceipt`, `FuelDispatch`, `DipReading`, `FuelStockMovement` (the ledger), `FuelReservation`, `FuelTransfer`, `FuelStockAdjustmentRequest`, `FuelGaugeReading`, `FuelDispatchReceiptMatch` |
| Purchasing | `FuelSupplier`, `FuelSupplierBankAccount`, `FuelPurchaseRequisition`, `FuelPurchaseOrder`, `FuelSupplierInvoice`, `FuelSupplierInvoiceReceipt`, `FuelReceiptFreightAdjustment`, `FuelAutomationRule`, `FuelAutomationLog` |
| Sales | `FuelCustomerAccount`, `FuelCustomerSite`, `FuelPrice`, `FuelContract`, `FuelContractPrice`, `FuelEnquiry`, `FuelSalesOrder`, `FuelOrderRevision`, `FuelOrderAcceptance` |
| Distribution | `FuelDelivery`, `FuelDeliveryCompartment`, `FuelDeliveryEvidence`, `FuelDeliveryException`, `FuelDeliveryVariance`, `FuelPodException`, `FuelLoadReturn`, `FuelRoute`, `FuelRouteCostEntry`, `FuelTanker`, `FuelTankerCompartment`, `FuelCompartmentProduct`, `FuelCompartmentCleaning`, `FuelChangeoverRule`, `FuelInvoiceAttempt` |
| Forecourt | `FuelPump`, `FuelShift`, `FuelShiftReading`, `FuelShiftAdjustment`, `FuelShiftVariancePolicy`, `FuelShiftAutoAcceptLog`, `FuelPosImport`, `FuelPosTransaction`, `FuelImportKey`, `FuelImportTankAlias`, `FuelImportPumpAlias`, `FuelImportAutoAccept` |
| Truck stop | `FuelTruckStopBay`, `FuelTruckStopParking`, `FuelTruckStopOffering`, `FuelTruckStopStay`, `FuelTruckStopStayRequest`, `FuelTruckStopReservation`, `FuelTruckStopTab`, `FuelTruckStopTabLine` |
| Compliance | `FuelComplianceItem`, `FuelComplianceEvidence`, `FuelComplianceRenewal`, `FuelComplianceReminder`, `FuelEligibilityOverride`, `FuelEnforcement`, `FuelEnforcementObservation`, `FuelArrivalCheck`, `FuelArrivalCheckRelease`, `FuelSiteAccessRule`, `FuelSiteApprovedTanker`, `FuelSiteDriverApproval` |
| Setup | `FuelSettings` (one row per company), `FuelOperatingProfile`, `FuelDivision`, `FuelDivisionActivation`, `FuelLegalEntity`, `FuelUserScope` (depot and division limits), `FuelAlertRecipient`, `FuelAlertTopicSetting`, `FuelToleranceOverride`, `FuelPortalAccessGrant` |

Recent migrations: V1103 (dip-record permission), V1104 (dip tolerance and SMS limit on settings), V1105 (`fuel_settings.send_invoices_to_ap`, default true).

## 4. Web screens

The web app is `handyflow-web/src/pages/fuel`. `FuelPage` shows a section per URL (`/fuel/:section?`); `/fuel/tanks/:id` and `/fuel/deliveries/:id` open one record (used by notification links); `/fuel/portal` is the customer portal with its own login.

Sections (tabs): Overview and Dashboard, Tanks, Stock In (receipts), Dispatches, Gauge readings and imports, Stock, Variances, Customer accounts, Account statements, Enquiries, Contracts, Orders, Price lists, Delivered not invoiced (Invoicing), Planning and tankers, Tanker map, Tanker compartments, Site and tanker rules (Eligibility), My loads (Driver), Returned fuel, Deliveries, Load variances, Suppliers, Purchase orders, Supplier invoices, Reorder rules (Automation), Forecourt, Truck stop (Stays, Stay requests, Tabs), Compliance, Cost to serve, Margin, Landed cost, Group report, Division sales, Legal entities, Operations policy, Access limits, Settings and Setup.

## 5. API

More than 50 controllers under `/api/v1/fuel/...`. Every endpoint has `@PreAuthorize` and requires the Fuel module. The audit counted 373 endpoints. Main groups:

| Base path | Purpose |
|---|---|
| `/tanks`, `/receipts`, `/dispatches`, `/dip-readings`, `/stock` | Own-tank stock (tank controller has the most endpoints) |
| `/dispatches/summary`, `/receipts/summary` | Server-side totals for the list tiles (`month=yyyy-MM` optional) |
| `/dashboard-summary`, `/group-report`, `/division-sales` | Dashboards and reports |
| `/prices`, `/contracts`, `/enquiries`, orders under `/orders` | Selling |
| `/deliveries`, `/routes`, tanker and driver endpoints (`FuelTransportController`, `FuelDistributionController`) | Distribution |
| `/forecourt`, `/forecourt/imports`, `/forecourt/supply-report`, `/shift-controls` | Forecourt |
| `/import/...` | Ingest for gauges, transactions and POS files (hashed ingest keys, rate limited) |
| `/truck-stop/...`, `/portal/...` | Truck stop and customer portal |
| `/purchase-orders`, `/requisitions`, `/supplier-invoices`, `/suppliers/{id}/bank-accounts` | Purchasing |
| `/compliance`, eligibility and enforcement endpoints | Compliance |
| `/settings`, `/automation`, `/dip-tolerance`, `/alert-recipients`, `/scopes`, `/me` | Setup and access |
| `/push`, `/me/push-token`, `/offline/conflicts` | Mobile and offline |
| `/automation/ap-handoff` (GET and PUT) | The AP hand-off switch (FUEL-33) |

## 6. Permissions

There are about 37 `FUEL_*` authorities. Counts of use in controllers, most used first:

| Authority | Use |
|---|---|
| `FUEL_MANAGE` | Umbrella for everything (172 uses). Anyone holding it bypasses the granular splits. Keep it for migration only; new roles should get the granular ones. |
| `FUEL_READ` | Read screens (107) |
| `FUEL_TRUCKSTOP_MANAGE`, `FUEL_TRANSPORT_MANAGE`, `FUEL_CONFIGURATION_MANAGE`, `FUEL_PURCHASING_MANAGE`, `FUEL_OPERATIONS_MANAGE`, `FUEL_ORDERS_MANAGE`, `FUEL_FORECOURT_MANAGE`, `FUEL_STOCK_MANAGE`, `FUEL_CUSTOMERS_MANAGE`, `FUEL_COMPLIANCE_MANAGE`, `FUEL_DISTRIBUTION_MANAGE`, `FUEL_PRICING_MANAGE` | Area management |
| `FUEL_DRIVER`, `FUEL_FORECOURT` | Driver app, forecourt cashier |
| `FUEL_DIP_RECORD` | Record a dip reading (added in V1103; FUEL-03) |
| `FUEL_STOCK_ADJUST` / `FUEL_STOCK_ADJUST_APPROVE` | Request and approve a stock adjustment (separate people) |
| `FUEL_SUPPLIER_BANK_EDIT` / `_VERIFY` / `_READ`, `FUEL_SUPPLIER_APPROVE`, `FUEL_SUPPLIER_INVOICE_MANAGE` | Supplier control |
| `FUEL_SHIFT_SUPERVISE`, `FUEL_VARIANCE_REVIEW`, `FUEL_POD_EXCEPTION_APPROVE`, `FUEL_EVIDENCE_VERIFY`, `FUEL_COMPLIANCE_VERIFY`, `FUEL_ELIGIBILITY_REVIEW`, `FUEL_ARRIVAL_CHECK_OVERRIDE` | Supervision and verification |
| `FUEL_MARGIN_READ` | See cost and margin |
| `FUEL_PORTAL_MANAGE` | Customer portal access |

`FuelEndpointSecurityTest` (14 tests, passing) checks the annotations on endpoints. It reads only the consecutive annotation lines after a mapping annotation, so a comment between `@PostMapping` and `@PreAuthorize` breaks it.

Depot and division limits (`FuelUserScope`, `FuelScopeService`, `FuelScopeGuard`):
- A user can be limited to certain depots and divisions. A user with no rows is unlimited. A call with no identified user (a scheduler) is unlimited.
- Tank and load actions check the depot of the tank or load actually locked (FUEL-04). Single-record URLs (`/deliveries/{id}`, `/dispatches/{id}`, `/receipts/{id}`) are checked too (FUEL-05).
- Routes and orders have no tank of their own (FUEL-37): they are visible when at least one of their loads (or the order's own tank) is in the user's depots, or when none has a tank. A mixed route is visible, but each load is still checked on its own. Tankers are not limited. Driver URLs are not depot-limited (a driver sees only their own loads). Route cost endpoints and the order invoicing queue are not depot-limited yet.

## 7. Business rules

### 7.1 Stock ledger
Every stock change is a row in `FuelStockMovement` with its actor, type (receipt, dispatch, delivery, transfer in or out, opening, adjustment, reversal and similar), litres delta and time. Rows are never edited or deleted; a reversal adds an opposite row. Locks are taken in a fixed order. Writes from mobile carry an idempotency key.

### 7.2 Average cost (`FuelWacRules`)
Each tank keeps a weighted average cost. A receipt raises or changes it. A reversal of a receipt unwinds it. A reversal is blocked while the receipt is matched to an approved supplier invoice (FUEL-09). Dispatches record `costPerLitreAtSale`.

### 7.3 Dip readings and variance
- A dip is compared with the book level at the time it was taken, not now (FUEL-17).
- The dip form is blind: the recorder does not see the book level (FUEL-03).
- `FuelDipVariancePolicy` decides: within tolerance (recorded, nobody alerted), alert, or alert with SMS. The company sets a tolerance (litres or percent) and an SMS limit under `/dip-tolerance`; none is built in (FUEL-18). With none set, every shortfall alerts, as before.
- Tolerance is per company. Per tank or per depot is parked.

### 7.4 Receipts, dispatches and Fleet
- Dispatch to a vehicle with a recorded `vehicleId` publishes an event; Fleet records the fill-up at the tank's average cost (FUEL-11). The dispatch form has pickers for vehicle, machine and customer (FUEL-12). A reversed dispatch removes the fill-up.
- Tank type and capacity edits are guarded (FUEL-10).
- Lists load the latest 200; the tiles use server totals. The Dispatches and Receipts tabs have a month filter that asks the server for the whole month (FUEL-26, FUEL-28). Receipts "All time" still shows the latest 200 and says so.
- The usage view costs fuel at the tank's cost, falling back to the selling price only when no cost was recorded (FUEL-25).

### 7.5 VAT on fuel invoices (`FuelVatRules`)
| Fuel type | Treatment |
|---|---|
| Petrol, diesel in every grade, biodiesel | Zero-rated, VAT Act s11(1)(h) |
| `PARAFFIN` | Marked illuminating paraffin, zero-rated, s11(1)(l); the line says it is marked |
| `PARAFFIN_UNMARKED` | Standard rate; the line says "Unmarked illuminating paraffin (standard-rated)" (FUEL-38) |
| Anything else (gas, lubricants, AdBlue, jet fuel, services) | Standard rate |

Unknown names fall back to standard on purpose. The treatments need the company's tax adviser to confirm. The VAT201 return does not yet separate standard-rated from zero-rated supplies (field 1 and field 2); that is a gap in Accounting (`getVat201`), not in Fuel.

### 7.6 Supplier invoices and Accounts Payable
- A supplier invoice is captured, matched to receipts (matched or variance), then approved or rejected. The receiver of the fuel should not approve the matching invoice (audit finding SoD; check before relying on it).
- On approval, if AP is on and the company's switch is on, a draft AP bill is created in the same transaction (FUEL-30). The bill category is `FUEL`, so it posts to account 5140 (FUEL-33).
- Before creating the bill, AP is asked whether it already has the same invoice number, or the same supplier and total within 10 days (bills that came from Fuel are ignored). On approval a match means no bill is sent (a log warning). An explicit "Send to AP" is refused and names the existing bill.
- The switch is `fuel_settings.send_invoices_to_ap` (default on), on the Automation tab. Off stops the automatic send; "Send to AP" by hand still works.
- Old invoices are never sent in bulk. The AP supplier is matched by name.

### 7.7 Forecourt shifts
- Closing a shift when the meters say more was sold than the tank's book holds is allowed: the tank gives up what the book has (down to zero), the ledger row notes the shortfall, and the shift-exception recipients get a "Stock short at shift close" notice (FUEL-15). Reversing such a shift puts back only what the close took.
- The close screen warns the cashier first when the meters exceed the book stock; it does not block (FUEL-35).
- Fuel reserved for other customers or orders stays protected.

### 7.8 Forecast (days to empty)
Based on the ledger, not only dispatches (FUEL-36): outflows are dispatches, deliveries and transfers out, net of reversals that put litres back. Receipts, transfers in, opening stock and adjustments are not usage. The window starts at the tank's first outflow, up to 30 days. Under 7 days since the first outflow the Tanks tab shows "Not enough history yet". Display only; reorder automation does not use it.

### 7.9 Reorder rules and automation
`FuelAutomationScheduler` (daily 06:30 SAST) checks each company's reorder rules (drafts only) and, if switched on, alerts administrators once per overdue purchase order.

## 8. Documents and email

| Output | Where | Notes |
|---|---|---|
| Usage report PDF | `fuel-usage-report.html` + `FuelUsageReportModel` | Grouped by vehicle, machine or customer id; cost at tank cost; starred rows have no cost or price |
| Supplier statement PDF | `fuel-supplier-statement.html` + `FuelSupplierStatementModel` | Receipts table, three tiles |
| Tank reconciliation PDF | `fuel-reconciliation.html` + `FuelReconciliationModel` | Marks a reading short only beyond the company's dip tolerance and says how many it left unmarked (FUEL-29) |
| Delivery receipt PDF (A5) | `fuel-delivery-receipt.html` + `FuelDeliveryReceiptModel` | Signature drawn only if the stored bytes are a PNG or JPEG under 1 MB; a URL is never fetched; a WebP shows "captured electronically (image on file)" |

All four use the shared renderer (`HtmlPdfDocumentRenderer`, `DocumentBranding` from the company's name, colour and logo) and South African dates. No Fuel code imports iText or OpenPDF. Each is a pure model record plus a template plus a thin generator. The four real-engine render tests pass; the PDFs have not yet been opened and looked at.

Emails (all branded as the supplier through `CustomerNoticeFacade`, queued with retries): the customer portal invite (`FuelPortalInviteEmail`) and the stay approve/decline notice (`FuelStayDecisionEmail`).

## 9. Scheduled jobs

| Job | When | What |
|---|---|---|
| `FuelDeliveryNotificationScheduler` | 07:00 and 08:00 SAST | Delivery reminders, sent in local time (two daily runs; the exact split was not checked) |
| `FuelVarianceNotificationScheduler` | 07:15 SAST | Unresolved delivery variances |
| `FuelAutomationScheduler` | 06:30 SAST | Reorder rules, overdue purchase orders |
| `FuelComplianceNotificationScheduler` | 07:30 SAST | Licence and certificate expiry reminders |
| `FuelOverdueDeliveryAlerts` | every 5 minutes | Overdue deliveries |
| `FuelPushEventService` | every 30 seconds | Mobile push dispatch |

Each runs on one node at a time through `SchedulerLease` (`FuelSchedulerLock`). The "held by another instance" line is logged at DEBUG.

## 10. Settings a company controls

| Setting | Where |
|---|---|
| Active divisions | Operating profile |
| Dip shortfall tolerance (litres, percent) and SMS limit | `/dip-tolerance` |
| Send approved supplier invoices to AP (default on) | Automation tab |
| Reorder rules; alert on overdue purchase orders (off by default) | Automation tab |
| Alert recipients per topic | Alert recipients |
| Depot and division limits per user | Access limits |
| Tolerance overrides, shift controls, report basis, offline limits, legal entities, site and tanker rules | Have their own endpoints (`/shift-controls`, `/report-basis`, `/settings`, eligibility); which screen holds each was not checked |

## 11. Testing and operations

| Check | Result (7 Dec 2026) |
|---|---|
| Compile, main and test code | Clean (8,773 and 2,009 files) |
| App start on Postgres 16.13, dev profile, `localhost:5433` (Docker container `handyflow-db`) | OK; Flyway applied V1009, V1103, V1104, V1105; 1,152 repositories loaded |
| `mvn test` (full) | 1,206 tests: 2 failures at 08:16, one since fixed (`FuelEndpointSecurityTest`), one still red (`ArchitectureVerificationTest`) |
| Targeted Fuel tests after FUEL-32 to 38 | 119 of 119 pass (supplier invoice, ledger, forecast window, scope, route, order, endpoint security, repository scoping, VAT rules, invoicing) |
| Fuel web tests | 111 files, 799 tests pass; `tsc --noEmit` clean. Run with `npm test` (it passes `--environment jsdom`; plain `vitest run` fails with "document is not defined"). |

Commands (from `D:\Projects\HandyFlow\platform`): `mvn -q test-compile`, `mvn test "-Dtest=Fuel*Test" "-Dsurefire.failIfNoSpecifiedTests=false"`, `mvn spring-boot:run "-Dspring-boot.run.profiles=dev"`. Start the database with `docker compose up -d`.

One-off script: `platform/ops/FUEL-34-backfill-fleet-fillups.sql` costs past Fleet fill-ups from the dispatch cost and removes fill-ups whose dispatch was reversed. Part 1 previews, Part 2 ends in ROLLBACK until changed to COMMIT. Take a backup first. Not yet run.

Not yet done by anyone: opening one PDF of each type, clicking through the month filters and summary endpoints in a browser, `mvn verify`.

## 12. Known gaps and parked items

| Item | State |
|---|---|
| `ArchitectureVerificationTest` red | Fuel's part is 17 "depends on 'shared'" lines (`shared.document.*`, `shared.email.*`). Other modules show the same pattern; 11 `billing` lines probably come from the SEAM zips. A baseline run on a clean `HEAD` (`D:\arch-base.txt`) is needed to separate old from new. Likely fix: named interfaces for `shared.document` and `shared.email`. |
| VAT201 field 1 / field 2 | Gap in Accounting (ACC-01), not started |
| Per-tank or per-depot dip tolerance | Parked by decision |
| E11 temperature correction (15 °C volumes) | Separate project, design first |
| Depot limits | Route cost endpoints and the order invoicing queue not covered; tankers deliberately not limited |
| Receipts "All time" | Latest 200 only |
| Tier enforcement | The audit found Fuel never checks entitlement; division activation is open to any `FUEL_CONFIGURATION_MANAGE` user |
| Role templates | No Fuel role templates yet (audit lists twelve to ship) |
| Larger features from the audit | Diesel refund logbook, tank strapping charts, customer tank monitoring and VMI, regulated price bulk change, real POS integration, wet-stock analysis, enterprise features |
| `pom.xml` | Still lists `itext7-core` and `openpdf` for about 20 files in other modules; Fuel needs neither |
| Tidy | Move `FleetFuelDispatchEventHandler.java` from `fuel/` to `fleet/` (audit GAP-A01) |
| Tax sign-off | Marked and unmarked paraffin, biodiesel, VAT201 treatment |

## 13. Change history

FUEL-01 to FUEL-38 (6 and 7 Dec 2026) are listed with their audit items in `claude/FUEL-PROGRESS.md`; detail is in `claude/FUEL-PROGRESS-DETAIL-1.md` (01 to 18), `-DETAIL-2.md` (19 to 30) and `-DETAIL-3.md` (31 to 38). The 7 Dec decisions are in `claude/FUEL-DECISIONS-REVIEW-2026-12-07.md`. The original findings are in `claude/MODULE-AUDIT-fuel.md`.
