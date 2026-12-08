# Fuel engine audit — 2026-11-18

Method: read the code on branch `fuel-stage0` against the external assessment ("what needs updating, upgrading and enhancing"). "Verified" means the code was read, not that it was run: nothing here has been exercised against a database, a device or a full test run.

## Where the assessment is right, and where it is behind the code

| Claim in assessment | Finding |
|---|---|
| Receiver name and acknowledgement mandatory | **Partly.** `FuelPodPolicyService.decide` requires a receiver name, or a recorded exception. A signature is **not** required: a typed name is accepted. This contradicts the decision "name is not a signature". |
| POD exceptions controlled | **Done.** Types are allowed per tenant, need reason (10+ chars), evidence on the load, site designation or prior approval; audited (`FUEL_POD_EXCEPTION_USED`). Only applies while `podPolicyEnforced` is on. |
| Dashboard overdue aligned with 120-minute push grace | **Not done.** `FuelDashboardService.OVERDUE_AFTER_HOURS = 24` still; push uses the tenant's `overdueGraceMinutes` (`FuelOverdueDeliveryAlerts`). Two definitions of "overdue". |
| Blocked arrival check cannot be bypassed | **Driver path: yes.** `myComplete` calls `requireClear`; release needs `FUEL_ARRIVAL_CHECK_OVERRIDE`; safety-critical findings cannot be released past. **Web path: no.** `FuelTankController.completeDelivery` goes to `podPolicy.complete` without `requireClear`, so a web user can complete a delivery whose arrival check is blocked. |
| Eligibility enforced at every step | **Partly.** Enforced at allocation/load (`FuelTransportService`) and re-evaluated at arrival. No enforcement call at dispatch (`myDispatch`) or offloading start. |
| Tenant isolation / portal | Portal tenant comes from the portal grant (`FuelPortalDataService`, checks the supplier still has Fuel), not from the request. Controllers carry tenant context. Cross-tenant tests for documents, statements, sites, tanks and mobile records: **not found as a set**; `FuelRepositoryTenantScopingTest` covers queries only. |
| Offline idempotency | **Largely present** (client request ids on deliveries, stays, forecourt, dips, evidence, returns; `FuelOfflineService` replay/guard/conflict log; stock movement has a unique source index). Not proven by concurrency tests. Offline financial finalisation: none exists (stays are invoiced by their own service). |
| Concurrent reservations/transfers | Pessimistic locks exist on tanks, routes, requisitions, sales orders, evidence and others. No concurrent test. |
| Inter-legal-entity stock transfer | **Not built** (compliance is entity-aware; stock is not). |
| Route/fleet optimisation "needs verification" | **Exists**: `FuelRouteOptimiser`, route cost and cost allocation services. Telematics: not found. |
| Compliance at entity/site/activity level | **Exists**: coverage by legal entity and by site, licensed activity on records. |
| Gauge integration | **Exists** (ingest controllers, auto-accept, pump labels). Calibration records: not found. |

## Engine register

| Engine | Status | Next step |
|---|---|---|
| Operating profile / divisions | Implemented | Setup wizard UX |
| Enforcement rollout (Monitor/Pilot/Enforced) | Partial: readiness endpoint and boolean switches exist; no states, scope, audit of switch changes, or blockers on enabling | Build per decisions doc |
| Stock & inventory | Implemented, locks present | Concurrency tests; inter-entity transfer |
| Procurement / supplier invoices | Implemented | Verify match blocks, maker-checker on approval |
| Sales, accounts, statements | Implemented | Reconciliation tests |
| Pricing, contract pricing | Implemented | Price approval, snapshots |
| Distribution / delivery | Implemented | Close the gaps below |
| Eligibility / arrival check | Implemented | Add to dispatch and web completion |
| POD & evidence | Implemented | Signature rule |
| Offline sync | Implemented | Concurrency and restart tests |
| Forecourt / shifts | Implemented | POS and card settlement |
| Truck stop | Implemented | Gate and payment settlement verification |
| Compliance | Implemented | Escalation tuning |
| Notifications | Implemented; `DIP_VARIANCE` topic now separate (patch 0933) | Escalation visibility |
| Mobile | Code exists, never run on a device | Pilot |
| Integration/webhook management | Partial (API keys, ingest) | Standard webhook/retry layer |
| Forecasting, loss investigation | Not built | Phase 5 |

## Gaps to fix first, in order

1. **Web completion skips the arrival check** (small, high value): call `requireClear` in the shared completion path, not only in `myComplete`.
2. **Overdue definition**: dashboard to read the tenant's grace minutes (default 120), one shared helper for lists, reports and push.
3. **Receiver signature** rule per the decisions doc (name ≠ signature; exceptions already modelled).
4. **Enforcement states** with scope, blockers, audit and rollback.
5. Dispatch-time eligibility check.
6. Cross-tenant and concurrency tests listed in the assessment's production-ready checklist.
7. Inter-entity stock transfer (design needed; not a quick change).

## Not verified

No end-to-end run, no device run, no database-backed tests. Statements about "present" mean the code exists and is wired.
