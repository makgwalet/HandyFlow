# Fuel Module Documentation

Nov 18, 2026 · @Thabang

The Fuel module runs a fuel business end to end: buying fuel, holding it in depot tanks, selling it to account customers, delivering it by tanker with proof of delivery, selling it over forecourt pumps, and running a truck stop, with compliance and control rules layered over each step. It is written on branch `fuel-stage0`; the Java has never been compiled or run in the review sandbox and the mobile app has never run on a device.

## Overview

| Area | What it covers |
| --- | --- |
| Setup | Operating profile, divisions, legal entities, scopes and access limits by division and depot |
| Buying | Suppliers with approved bank accounts, requisitions, purchase orders, receipts, supplier invoices, landed cost |
| Stock | Depots, tanks, stock ledger, transfers, dips and reconciliation, returned fuel |
| Selling | Customers and accounts, price lists, contracts with volume pricing, orders, statements, invoicing |
| Delivery | Tankers and compartments, planning, routes, dispatch, driver steps, proof of delivery, load variances |
| Forecourt | Pumps, shifts, cash-up, POS and gauge imports, supply reconciliation, replenishment |
| Truck stop | Bays, stays, tabs, driver self-service, account statements, VAT breakdown |
| Compliance | Licences, certificates, cleaning certificates, driver and site eligibility, arrival check |
| Portals and apps | Customer portal, driver and depot mobile app with offline queue, push alerts |

**How it is built.** Spring Boot with 50 controllers under `/api/v1/fuel`, 87 Fuel migrations, and web screens in `handyflow-web/src/pages/fuel` (about 70 tabs and panels). Settings are per company, not hard-coded: the principle in the decisions register is configuration and shared services over fixed business rules.

## Process flow

&#91;embedded content: fuel flow · 10 steps\]

Stock arrives by receipt into a depot tank and leaves by pump or by tanker. Every tanker delivery is checked for eligibility at loading and for the arrival check before offloading; the arrival check and the proof-of-delivery policy are rolled out in stages (OFF, MONITOR, PILOT, ENFORCED).

## Areas and screens

The web app groups Fuel screens by job. Names below are the screen files in `handyflow-web/src/pages/fuel`.

| Area | Screens | What a user does |
| --- | --- | --- |
| Overview | Dashboard, Overview | Month summary computed on the server, KPI strips, retail takings, truck-stop yard tiles |
| Setup and policy | Setup wizard, Legal entities, Settings, Access limits, Operations policy, Enforcement card | Operating profile, divisions, legal entities, who sees which depot or division, arrival-check and POD rollout stage |
| Buying | Suppliers, Requisitions, Purchase orders, Receipts, Supplier invoices, Landed cost | Approve suppliers and bank accounts, raise and approve POs, receive into tanks, capture and match invoices, cost per litre by route and tanker |
| Stock | Stock ledger, Tanks, Compartments, Tank reconciliation, Returned fuel | Depot stock and movements, tank dips, reconcile tank to pump, confirm returned fuel back into a tank |
| Selling | Customers, Pricing, Contracts, Orders, Enquiries, Invoicing, Statements, Margin, Division sales | Accounts and credit, price lists and contract volume pricing, orders, quotations, invoices, account statements, margin and sales by division |
| Delivery | Planning, Dispatches, Deliveries, Driver, Routes, Route costs, Cost to serve, Fleet map, Variances, Eligibility | Allocate tankers and drivers, plan routes and stop order, run the load, capture proof of delivery, review load variances, see eligibility results |
| Forecourt | Forecourt, Shift controls, Shift adjustments, Imports, Gauge imports, Pump labels, Auto-accept | Open and close shifts, cash-up and variance control, import POS and tank-gauge data, reconcile supply and dispatch matching |
| Truck stop | Truck stop, Stays, Tabs, Stay requests | Bays, overnight stays, tabs to account, driver self-service requests, statements with VAT breakdown |
| Compliance | Compliance, Eligibility, Override log | Licences by entity and site, certificates, cleaning certificates, review log of eligibility decisions |
| Alerts and groups | Alert recipients, Automation, Push preferences, Group report | Who is told what, scheduled automation, mobile push choices, report across legal entities |

**Customer portal.** Customers see their own account, orders and truck-stop activity through `/api/v1/fuel/portal`; the tenant comes from the portal grant, not from the request.

**Mobile app** (Expo, separate from the web app). Role-based modes: Overview, Depot, Forecourt, Truck stop and Driver. It queues writes offline with client request ids, takes photos and signatures for proof of delivery, makes the arrival check, and receives push alerts. It has never been run on a device.

## Rules and controls

The arrival check and the proof-of-delivery policy default to OFF so existing screens and older apps keep working; a company moves them up in stages.

| Control | How it works |
| --- | --- |
| Eligibility | Site tanker rules, site driver approvals and compartment product ratings are checked when a load is allocated and loaded, again at dispatch (patch 0940) and again at arrival. Review decisions are logged. |
| Arrival check | A driver cannot complete a delivery while the check is blocked. Releasing it needs `FUEL_ARRIVAL_CHECK_OVERRIDE`, and safety-critical findings (blocking eligibility, expired statutory certificates) cannot be released past. Office completion goes through the same gate (patch 0936). A freshness setting decides how old a check may be. |
| Proof of delivery | Needs a receiver name or a recorded exception. A typed name is not a signature (patch 0937). Exception types are allowed per company, need a reason of 10 or more characters, and need evidence on the load, a site designation or prior approval. Each use is audited as `FUEL_POD_EXCEPTION_USED`. |
| Staged rollout | States OFF, MONITOR, PILOT, ENFORCED, set at `PUT /settings/enforcement/{control}`. One stage up at a time; the previous stage must have run 7 days; a pilot needs a real depot; enforcing is blocked while more than 5% of the last 7 days' deliveries would have been refused; every change needs a reason and is audited. Going back down is always allowed. |
| Load and shift variances | Load variances are reviewed and clustered by driver or vehicle. Shift variances inside the tolerance (per company, site and product) are accepted automatically with a notice to the supervisor; repeated variances alert the site manager. An open-too-long variance alerts. |
| Stock and money approvals | Stock adjustments need a second approver. Supplier bank accounts are edited, then verified by someone else. Suppliers are approved before they can be used. Price changes above a threshold or margin guard need approval. |
| Compliance | Licences link to a legal entity and site; expiry reminders go out; cleaning certificates must exist before an incompatible load; limited users see a depot's compliance status but not its documents. |
| Offline | Writes carry a client request id so a replay is not applied twice. Conflicts are logged. Offline limits are company settings, and an offline shift open is refused when the pump price is missing. |
| Access limits | Division and depot limits filter lists, reports and receipts for users who are limited to some depots. |
| Alerts | Recipients are role-targeted, with up to 10 extras. Administrators can be excluded from routine mail but keep the alert centre; mandatory escalations are never excluded. |
| VAT | Bookings and truck-stop prices are VAT-exclusive; the screens show ex-VAT, VAT and total. |

What the stages do not waive: the live safety-critical arrival check applies in every state except OFF. Completed deliveries are never re-judged when a state changes.

## Roles and permissions

Access is by permission. Area-level MANAGE permissions (V666) sit beside the general ones, so a company can give a person one area without the rest.

| Permission | Allows |
| --- | --- |
| `FUEL_READ`, `FUEL_MANAGE` | View Fuel; work in it |
| `FUEL_CONFIGURATION_READ`, `FUEL_CONFIGURATION_MANAGE` | See and change settings, including enforcement stages |
| `FUEL_DRIVER` | Driver steps in the app: my loads, arrival check, proof of delivery |
| `FUEL_FORECOURT`, `FUEL_SHIFT_SUPERVISE` | Run forecourt shifts; supervise and review shift adjustments |
| `FUEL_STOCK_ADJUST`, `FUEL_STOCK_ADJUST_APPROVE` | Request a stock adjustment; approve one (a second person) |
| `FUEL_SUPPLIER_APPROVE` | Approve a supplier |
| `FUEL_SUPPLIER_BANK_READ`, `_EDIT`, `_VERIFY` | See, change and independently verify supplier bank accounts |
| `FUEL_VARIANCE_REVIEW` | Review load variances |
| `FUEL_ELIGIBILITY_REVIEW` | Review eligibility decisions (Fuel Manager, Dispatch Supervisor, Compliance Officer, ADMIN) |
| `FUEL_ARRIVAL_CHECK_OVERRIDE` | Release a blocked arrival check; granted to no role by default |
| `FUEL_POD_EXCEPTION_APPROVE` | Approve a proof-of-delivery exception; granted to no role by default |
| `FUEL_COMPLIANCE_VERIFY`, `FUEL_EVIDENCE_VERIFY` | Verify compliance documents and delivery evidence |
| `FUEL_MARGIN_READ` | See margin figures |

Give the override and exception permissions to the people who will be called out of hours before turning the arrival check or POD policy up to ENFORCED.

## API and data reference

All paths start `/api/v1/fuel`. There are 50 controllers; the main groups are below.

| Group | Paths | Purpose |
| --- | --- | --- |
| Setup | `/operating-profile`, `/scopes`, `/settings`, `/me` | Profile, divisions, access scopes, settings, the caller's own access |
| Enforcement | `/settings/enforcement/{control}`, `/observations`, `/blockers`, `/settings/enforcement-readiness?days=30` | Stage a control (`ARRIVAL_CHECK`, `POD_POLICY`), see what it would refuse, list blockers, look back |
| Buying | `/purchase-orders`, `/requisitions`, `/supplier-invoices`, `/suppliers/{id}/bank-accounts`, `/landed-cost` | Procurement and cost |
| Stock | Tank, stock and load-return controllers | Tanks, dips, ledger, transfers, returned fuel |
| Selling | `/prices`, `/contracts`, `/enquiries`, `/account-statements`, order and customer controllers | Pricing, contracts, orders, statements |
| Delivery | Transport, distribution, eligibility and `/routes`, `/cost-actuals` | Loads, routes, eligibility, route cost |
| Forecourt | `/forecourt`, `/forecourt/supply-report`, `/forecourt/imports`, `/shift-controls`, `/gauge-imports`, `/import-auto-accept` | Shifts, supply reconciliation, imports |
| Ingest | `/import/...` (POS shifts, live transactions, tank gauge) | Machine-to-machine feeds |
| Truck stop | `/truck-stop`, `/truck-stop/tabs`, `/truck-stop/stay-requests`, `/truck-stop/account-statements` | Stays, tabs, driver requests |
| Compliance | `/compliance`, `/alert-recipients`, `/automation`, `/offline/conflicts` | Licences, certificates, alerts, offline conflicts |
| Portal and mobile | `/portal/...`, `/me/push-token`, `/push` | Customer portal, push registration and events |
| Reports | `/group-report`, `/division-sales`, `/dashboard-summary`, `/report-basis` | Cross-entity and server-side summaries |

There are 87 Fuel migrations in the shared Flyway folder. V740 set every company that already had an enforcement switch on to ENFORCED, so nothing changed for them. Audit events to know: `FUEL_ENFORCEMENT_CHANGED`, `FUEL_POD_EXCEPTION_USED`.

## Known limits and what is pending

Nothing here has been run end to end: no database-backed test run, no device run. "Built" means the code exists and is wired. `fuel-stage0` holds about 371 commits that exist only in the sandbox and the delivered patches, with no remote to push to.

| Item | Status |
| --- | --- |
| Overdue delivery definition | The 18 Nov audit found the dashboard using 24 hours while push alerts use the company's grace minutes (default 120). Verify it now reads one shared value |
| Cross-tenant tests | No set of tests proves isolation for documents, statements, sites, tanks and mobile records; only query scoping is tested |
| Concurrency and restart tests | Locks exist on tanks, routes, requisitions, orders and evidence; offline replay is built; none is proven by a test |
| Inter-legal-entity stock transfer | Not built (compliance is entity-aware, stock is not) |
| Enforcement scope | Staged by depot only; no scope by site, customer or division, and no check that approvers are configured before enforcing |
| Statements | Cover truck-stop charges and the widened account ledger, with no payment ledger and no legal-entity filter |
| Offline money | No offline financial finalisation; stays are invoiced by their own service |
| Gauge calibration records, telematics | Not found |
| Forecasting and loss investigation | Not built |
| Webhook and retry layer | Partial: API keys and ingest exist; no standard management layer |
| Mobile app | Code exists, never run on a device; needs a pilot |
| Receiver signature | A typed name is no longer accepted as a signature, but sites that are unattended need the exception route |

The audit's first four gaps (web completion skipping the arrival check, receiver signature, staged enforcement, dispatch-time eligibility) were addressed by patches 0936, 0937, 0938 and 0940 after it was written. Owner notes: `FUEL-ENGINE-AUDIT-2026-11-18`, `FUEL-DECISIONS-REGISTER-2026-11-17`, `FUEL_ENFORCEMENT_ROLLOUT`. The companion test script is the Fuel Module Test Script and Data doc.
