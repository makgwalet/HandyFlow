# Fleet module: documentation

Written 7 Dec 2026 from the code in the workspace (the `feat/theme-token-phase0` line with FLEET-01 to FLEET-25 applied), the Fleet audit (`claude/MODULE-AUDIT-fleet.md`, 1 Dec 2026) and the progress doc (`claude/FLEET-PROGRESS.md`). Where something has not been confirmed on a running system, it says so. The audit holds the findings; this document describes how the module works now.

**Status in one paragraph.** FLEET-01 to FLEET-20 were compiled and run on the user's machine (backend compiled, Flyway applied up to V1108, app started on Postgres 16, FLEET-20's new tests passed). FLEET-21 to FLEET-25 were built in the workspace only: web tests pass (529 of 529, Fleet and navigation) and `tsc` is clean, but the backend of FLEET-21, 22 and 23 has not been compiled, no migration from V1109 on has been applied, and the new JUnit classes have not run under Maven. Section 14 lists exactly what is and is not verified.

## 1. What Fleet is

Fleet manages a company's vehicles, drivers and equipment: the legal paperwork, the logbook, fuel, servicing and workshop, inspections, tyres and batteries, accidents and fines, tracking, and cost reporting. A small company can use it with office-entered data only; a larger one adds trackers and the workshop approval flow.

| Area | What it covers |
|---|---|
| Vehicles | Register (identity, VIN, engine number, GVM/tare, ownership), status changes, driver assignment, odometer (with admin correction), insurance, documents, lifecycle (theft, write-off, disposal), history |
| Drivers | Records, licence code and expiry, PrDP, documents, driver 360 view, scores, ID number masked |
| Equipment | Trailers and implements (attachments), meter readings, assignment to vehicles |
| Logbook (trips) | Start and end a trip, trip type (Business, Private, Commute), SARS travel logbook PDF and Excel, issued-logbook snapshots with a check code, logbook issues |
| Fuel | Fuel log, fuel analytics (full-tank method, theft and data-quality indicators), per-vehicle fuel settings, link to the Fuel module for own-tank fills |
| Workshop | Work orders (quote, approval, start, hold, complete), lines, attachments, job card PDF, purchase order PDF and email, technicians, service history |
| Inspections and defects | Templates, inspections with photos and signature, report PDF, defects register that can block a trip |
| Tyres and batteries | Fitments, tread measurements, retreads, battery installations and tests, warranty reminders |
| Accidents | Reports, claim, repair and evidence, drivability (a vehicle that cannot be driven is blocked), claim pack PDF |
| Fines and AARTO | Capture, find the driver from the trip log, nominate, representation, stages, pay, recover from driver, deadline reminders |
| Compliance | Vehicle and driver document expiry board, register PDF, reminders |
| Tracking | Device and key set-up, positions, events (speeding, idle, geofence), geofences, live map, rules, odometer sync, auto-trip suggestions |
| Reports | Cost engine (cost per vehicle and per type), monthly report PDF, vehicle history PDF |
| Setup | Plan limits (entitlements), role templates, CSV import for vehicles and drivers |

## 2. How it fits in the platform

| Item | Detail |
|---|---|
| Stack | Spring Boot 3.4.5, Java 21, Postgres 16, Flyway, Spring Modulith. Web: React 19, Vite, TypeScript, Vitest. |
| Module rule | `fleet/package-info.java`: `@ApplicationModule(allowedDependencies = {"shared","billing","crm","notifications","notifications::*","fuel","identity","invoicing","invoicing::*","admin"})`. FLEET-22 added `identity`, `invoicing` and `admin`, which Fleet already used but had not declared. `ArchitectureVerificationTest` checks this; it has not been run since (section 14). |
| Fuel link | Fuel publishes `FuelDispatchedToVehicleEvent`; a listener creates the Fleet fill-up at the tank's average cost, and `FuelDispatchReversedEvent` removes it. Fleet depends on Fuel for this; see `claude/FUEL-MODULE-DOCUMENTATION.md`. |
| Billing and tiers | `FeatureGuard.requireModule("fleet")` on every controller. Tier comes from `ModuleTierFacade.currentTier(tenant, "fleet")`; the telematics add-on is a separate module key `fleet-telematics`. |
| Notifications | Through `NotificationService` with `TenantAdminRecipients`. Drivers are notified directly (`Recipient.external`) for their own document expiry and fines. |
| Documents | All PDFs use the shared `HtmlPdfDocumentRenderer` and `DocumentBranding` (company name, colour, logo). The old OpenPDF logbook code was removed. |
| Email | Driver reminders and purchase orders go through the tenant mailer (`CustomerNoticeFacade`), branded as the company. |
| Time | `Africa/Johannesburg` for schedulers, month ranges and customer-facing dates. |
| Scheduler safety | Every job runs on one node at a time through `SchedulerLease.runExclusively`. |
| Idempotency | Trip, fuel, accident and inspection forms send an `Idempotency-Key` header (web hook `useIdempotencyKey`). Trips and fuel fill-ups have `@Version` (V1108). |

## 3. Data model (main tables, by area)

About 31 Fleet-named migrations, V14 to V1112 (more tables are created by migrations not named "fleet"). Entities are in `fleet/domain/model`.

| Area | Entities |
|---|---|
| Vehicles | `Vehicle`, `VehicleDocument`, `VehicleInsurance`, `VehicleService`, `OdometerCorrection` (V1107), `VehicleFuelSettings`, `VehicleLastPosition` |
| Lifecycle | `VehicleLifecycleEvent`, `VehicleTheftReport`, `VehicleWriteOff`, `VehicleDisposal`, `LifecycleEvidence` |
| Drivers | `Driver`, `DriverDocument`, `DriverScoreSettings` |
| Trips and logbook | `Trip`, `LogbookIssue` (V1109, issued-logbook snapshots), `TripSuggestion` (V1112) |
| Fuel | `FuelFillup` |
| Workshop | `WorkOrder`, `WorkOrderLine`, `WorkOrderAttachment`, `Technician`, `FleetIssue` |
| Inspections | `InspectionTemplate`, `InspectionTemplateItem`, `Inspection`, `InspectionResult`, `InspectionPhoto` |
| Tyres and batteries | `Tyre`, `TyreFitment`, `TyreMeasurement`, `TyreRetread`, `Battery`, `BatteryInstallation`, `BatteryTest` |
| Accidents and fines | `Accident`, `AccidentEvidence`, `Fine` (V1110) |
| Equipment | `AssetProfile`, `AssetAttachment`, `AttachmentAssignment`, `AssetMeterReading` |
| Telematics | `TelematicsDevice`, `TelematicsIngestKey`, `TelematicsPosition`, `TelematicsEvent`, `TelematicsSettings`, `Geofence`, `GeofenceState` |

Migrations added by the fix programme:

| Migration | Adds |
|---|---|
| V1106 | Nine narrower `FLEET_*` permissions (FLEET-04) |
| V1107 | `odometer_corrections` audit table (FLEET-06) |
| V1108 | `@Version` columns on trips and fuel fill-ups (FLEET-20) |
| V1109 | Issued-logbook snapshots with check code (FLEET-21) |
| V1110 | Fines (FLEET-21) |
| V1111 | `sync_odometer`, `odometer_max_jump_km` on `fleet_telematics_settings` (FLEET-22) |
| V1112 | `fleet_trip_suggestions` table and `suggest_trips` column (FLEET-23) |

## 4. Web screens

Web code is `handyflow-web/src/pages/fleet`. `FleetPage` shows a section per URL (`/fleet/:section?`). A vehicle has its own page at `/fleet/vehicles/:vehicleId` (FLEET-24).

| Group | Sections |
|---|---|
| Overview | Dashboard (with plan meter), Maintenance board, Fuel and energy board |
| Fleet | Vehicles, Drivers, Equipment, Import |
| Operations | Logbook (with trips suggested from tracker data), Service History, Fuel Log, Fuel Analytics, Workshop, Tyres and Batteries, Inspections, Defects, Accidents, Fines |
| Compliance | Compliance |
| Reports | Reports |
| Tracking | Alerts, Live map, Geofences, Tracking set-up (includes odometer sync) |

**Vehicle page (FLEET-24).** Header with registration, make/model/year, status, breadcrumb, All vehicles, Assign driver and Change status. Key facts and notes sit above ten tabs: Overview, Location, Maintenance, Fuel & Usage, Compliance, Documents, Insurance, Accidents, Lifecycle, History. The open tab is kept in the address (`?tab=`). Old links `/fleet/vehicles?id=…` (alerts, notifications) redirect to the page. A failing tab is contained by `SectionBoundary` so the rest of the page still works.

**Shared pieces (FLEET-24 and 25).** `VehicleLink` (a registration that opens the vehicle page, used in Logbook, Defects, Accidents, Fines, Workshop, Inspections, Compliance, Alerts, Tyres, Fuel Log and Service History), `LoadFailed` (a "Couldn't load …" message with Try again), `ModalKeys` (Escape closes, first field focused, dialog named, labels tied to fields, focus returned; clicking outside deliberately does not close), `useFleetCan(area)` (permission by area).

## 5. API

27 controllers, 206 mapped endpoints, mostly under `/api/v1/fleet`. Every endpoint has `@PreAuthorize` and requires the Fleet module.

| Controller | Base path | Endpoints |
|---|---|---|
| `FleetController` | `/api/v1/fleet` (vehicles, trips, services, reports, PDFs) | 26 |
| `WorkOrderController` | `/work-orders` (incl. `job-card.pdf`, `purchase-order.pdf`, `purchase-order/email`) | 22 |
| `TelematicsController` | tracking admin, positions, events, geofences | 16 |
| `AccidentController` | `/accidents` (incl. `report.pdf`) | 12 |
| `AssetController`, `AssetAttachmentController` | equipment and attachments | 12, 7 |
| `InspectionController`, `InspectionTemplateController` | `/inspections`, `/inspection-templates` (incl. `report.pdf`) | 12, 6 |
| `FineController` | `/fines` | 11 |
| `TyreController`, `BatteryController` | tyres, batteries | 11, 9 |
| `VehicleLifecycleController` | `/vehicles/{id}/lifecycle` | 11 |
| `DriverController`, `DriverDocumentController`, `DriverProfileController` | drivers, documents, 360 and scores | 7, 4, 4 |
| `VehicleDocumentController` | vehicle documents and insurance | 7 |
| `TripSuggestionController` | `/trip-suggestions` (list, confirm, dismiss, settings) | 5 |
| `FuelAnalyticsController`, `FuelLogController` | fuel analytics, fuel log | 5, 2 |
| `LogbookIssueController`, `FleetIssueController`, `TechnicianController` | logbook issues, issues, technicians | 3, 4, 3 |
| `FleetImportController` | `/import/vehicles`, `/import/drivers` | 2 |
| `TelematicsOdometerController` | `/telematics/odometer-sync` | 2 |
| `TelematicsIngestController` | `/telematics` (device ingest, hashed key) | 1 |
| `FleetPlanController`, `FleetRoleTemplateController` | `/plan`, `/role-templates` | 1, 1 |

Notable paths: `GET /vehicles/{id}/logbook.pdf|xlsx`, `/vehicles/{id}/history.pdf`, `/compliance-register.pdf`, `/monthly-report.pdf?month=`, `/cost-report?from=&to=`, `/vehicles/{id}/cost-summary`, `GET /plan`.

## 6. Permissions

| Authority | Use in controllers (count) | Meaning |
|---|---|---|
| `FLEET_MANAGE` | 116 | Umbrella: allowed everywhere. Kept so existing roles keep working. |
| `FLEET_READ` | 100 | Read screens |
| `FLEET_ADMIN` | 32 | Administration: odometer correction, odometer sync, trip-suggestion switch, settings |
| `FLEET_VEHICLE_MANAGE` | 20 | Register and edit vehicles |
| `FLEET_WORKSHOP_MANAGE` | 18 | Work orders |
| `FLEET_INCIDENT_MANAGE` | 15 | Accidents, fines |
| `FLEET_TYRE_BATTERY_MANAGE` | 14 | Tyres and batteries |
| `FLEET_INSPECTION_PERFORM` | 6 | Perform inspections |
| `FLEET_DRIVER_MANAGE` | 6 | Drivers |
| `FLEET_TRIP_RECORD` | 5 | Start and end trips, confirm suggested trips |
| `FLEET_DEFECT_MANAGE` | 2 | Defects |
| `FLEET_FUEL_RECORD` | 1 | Log fuel |

- A Fleet action is allowed by `FLEET_MANAGE` or by the narrower permission for that area (`canInArea`, `useFleetCan`). The web hides buttons the user cannot use.
- Driver ID numbers show as the last four digits unless the user has `FLEET_ADMIN`, `FLEET_MANAGE` or `FLEET_DRIVER_MANAGE`; an edit never saves the masked value (FLEET-18).
- Fleet role templates are served at `/api/v1/fleet/role-templates` (FLEET-18).
- Import: vehicles need `FLEET_MANAGE` or `FLEET_VEHICLE_MANAGE`, drivers `FLEET_MANAGE` or `FLEET_DRIVER_MANAGE`.
- Tenant scoping tests for Fleet repositories do not exist yet (audit P0-1; Fuel has `FuelRepositoryTenantScopingTest`).

## 7. Business rules

### 7.1 Trip start and driver assignment (FLEET-01, FLEET-02, FLEET-20)
- Refused when the vehicle's licence disc, roadworthy or insurance has expired, when the driver's licence code does not cover the vehicle's GVM (a trailer needs an E-code), when a PrDP is required and expired, or when the driver belongs to another company.
- An open safety defect on the vehicle blocks trip start.
- A vehicle that cannot be driven after an accident is blocked until the case allows it.
- One active trip per driver. A missing end time means now; an end time may not be before the start or in the future.
- Open decision: who may override these blocks, with a reason.

### 7.2 SARS logbook (FLEET-07, FLEET-21, FLEET-23)
- The period total is the closing odometer less the opening odometer. Kilometres with no logged trip are shown as "unlogged" and counted as private.
- Trip type must be Business, Private or Commute.
- A logbook can be issued: a snapshot with a check code is stored (`LogbookIssue`).
- **Trips from tracker data (FLEET-23).** Off by default; an administrator switches it on at the top of the Logbook. At 03:30 SAST the system derives yesterday's drives from ignition and odometer data. A drive ends after 15 minutes with no ignition (or no data); drives under 3 minutes or 2 km are dropped; a drive with no odometer at both ends, or whose odometer went backwards, is dropped. With no ignition data in the batch, speed of 5 km/h or more counts as driving. A suggestion is not a logbook entry: the office confirms it as Business, Private or Commute with a purpose (creating a completed trip, noted "Created from tracker data") or dismisses it. A suggestion overlapping a logged trip is skipped, and confirming one that overlaps is refused. Unconfirmed kilometres stay unlogged.

### 7.3 Odometer
- An admin can correct an odometer with a reason; each correction is stored (`OdometerCorrection`) (FLEET-06).
- **Tracker odometer sync (FLEET-22).** Opt-in per company on Tracking set-up. A tracker reading is used only when it is higher than the vehicle's and within the jump limit (default 2,000 km, range 50 to 20,000). It never lowers the odometer. A reading that jumps above the limit is ignored and listed; a tracker more than 100 km below the vehicle is reported as behind. The service-due notice is sent when a vehicle moves into due.

### 7.4 Workshop (FLEET-06, FLEET-17, FLEET-19)
- Work order states: OPEN, QUOTED, APPROVED, IN_PROGRESS, ON_HOLD, COMPLETED. Quotes expire. Completion writes the service record, resets the service interval and resolves the linked issue.
- The person who raised a quote cannot approve one above the self-approval limit (default R5,000, setting `fleet.workshop.self-approval-limit`). Open decision: confirm R5,000.
- Costs past the approved quote plus a tolerance (default 10%, `fleet.workshop.overrun-tolerance-percent`) are refused. Revising the quotation clears the approval, and start and complete wait for the admin to approve the revised amount.
- The purchase order PDF exists only for an approved work order with a supplier; its number follows the work order number. It can be emailed to the workshop with the PDF. Open decision: separate PO number sequence and a supplier record.

### 7.5 Fines and AARTO (FLEET-21)
Fine capture, driver found from the trip log (or nominated), representation stage, payment, recovery from the driver. A deadline reminder goes to admins at 14, 7, 3 and 1 days and on the day. The driver is emailed. No payroll deduction yet.

### 7.6 Fuel analytics and the Fuel link
Consumption uses the full-tank to full-tank method against a median baseline, with indicators for overfill, several fills in a day, duplicate receipts, no distance and odometer regression. Fill-ups created from own-tank dispatches (`sourceFuelDispatchId`) carry the tank's average cost.

### 7.7 Plan limits (entitlements, FLEET-22)
Controlled by `handyflow.fleet.entitlements`: `off` (default), `report` (warn only) or `enforce`.

| Tier | Powered vehicles |
|---|---|
| STARTER | Up to 15 |
| PROFESSIONAL, ENTERPRISE, UNTIERED | Unlimited |

Gated only on creation: vehicle (cap), tyre or battery, fine, tracking device, key and geofence. Never refused: trips, inspections, fuel, accidents, defects, logbook and exports. Trailers and implements are counted but do not count towards the cap. The Dashboard shows a plan card; `GET /api/v1/fleet/plan` returns the plan, the meter and a message. Open decisions: the Starter cap of 15, and whether a company with no plan stays unlimited.

### 7.8 Cost engine (FLEET-14)
`/cost-report?from=&to=` runs one grouped query per cost type (fuel, services, work orders, tyres, batteries, insurance, accident repairs) and replaces the old per-vehicle loop and its 1,000-row cap. The old cost summary uses it.

### 7.9 Import (FLEET-22)
Vehicles and drivers from CSV: up to 500 rows per request, with a dry run first. Duplicates are skipped by registration, VIN, engine number, driver ID or licence number. South African ID numbers are checked (Luhn). Dates accept `2027-03-31` or `31/03/2027`. The web reader detects comma, semicolon or tab.

### 7.10 Accounting events (FLEET-22)
Fleet publishes four events and nothing subscribes yet: `FleetWorkOrderCompletedEvent`, `FleetFuelPurchasedEvent` (skips costs of zero or less and own-tank fills), `FleetVehicleDisposedEvent`, `FleetVehicleWrittenOffEvent` (carries a revision: 0 at declaration, epoch milliseconds on later changes). Ledger accounts and VAT treatment are the accountant's decision and are open.

## 8. Documents and email

| Output | Template or service | Notes |
|---|---|---|
| SARS logbook PDF and Excel | `fleet-logbook.html` | Per vehicle and date range, optional driver filter; driver column |
| Job card PDF | `fleet-job-card.html` | Totals match the sample document |
| Purchase order PDF | built from the job card service (`JobCardPdfService`) | Approved work orders with a supplier only |
| Inspection report PDF | `fleet-inspection-report.html` | Verdict headline, defects, checklist, signature, photos |
| Compliance register PDF | `fleet-compliance-register.html` | Landscape, worst vehicles first |
| Accident report and claim pack PDF | `fleet-accident-report.html` | Licence number masked |
| Monthly fleet report PDF | `fleet-monthly-report.html` | Cost by type against last month, cost per vehicle, highlights |
| Vehicle history PDF | `fleet-vehicle-history.html` | Identity, ownership, services, accidents, odometer corrections, lifecycle, lifetime cost |

Emails: driver licence and PrDP reminders, fine notices to the driver, and the purchase order to the workshop (with PDF). The PDFs have been compared to the sample document `Fleet-document-samples.pdf` only by their totals and structure; nobody has yet opened one of each and looked.

## 9. Scheduled jobs (all Africa/Johannesburg, one node at a time)

| Job | When | What |
|---|---|---|
| `FleetTelematicsScheduler` | 02:15 | Purge GPS positions older than `fleet.telematics.position-retention-days` (default 90), in bounded batches |
| `FleetTripSuggestionScheduler` | 03:30 | Derive yesterday's trips for companies that switched it on |
| `FleetFuelAnomalyScheduler` | 07:00 | Tell admins about abnormal consumption or theft indicators from the last 24 hours |
| `FleetNotificationScheduler` (vehicle documents) | 08:00 | Expiry reminders on and after the day |
| `FleetNotificationScheduler` (driver documents) | 08:05 | Same rule; the driver is notified too |
| `FleetBatteryScheduler` | 08:10 | Battery warranty at 60, 30 and 7 days |
| `FleetFineScheduler` | 08:10 | Fine deadlines at 14, 7, 3 and 1 days and on the day |
| `FleetNotificationScheduler` (long trips) | every 30 minutes | Trips running longer than `fleet.trip.long-running-hours` (default 12) |

## 10. Settings

| Setting | Where |
|---|---|
| `handyflow.fleet.entitlements` = off / report / enforce | Application property |
| `fleet.workshop.self-approval-limit` (R5,000) | Application property |
| `fleet.workshop.overrun-tolerance-percent` (10) | Application property |
| `fleet.telematics.position-retention-days` (90) | Application property |
| `fleet.trip.long-running-hours` (12) | Application property |
| Tracker odometer sync on/off and jump limit | Tracking set-up, Rules tab (needs `FLEET_ADMIN`) |
| Trip suggestions on/off | Logbook, top panel (needs `FLEET_ADMIN`) |
| Per-vehicle fuel expectation and tolerance | Vehicle page, Fuel & Usage tab |

## 11. Tracking

Provider-neutral ingest with hashed ingest keys, de-duplication and a per-key rate limit. Rules derive speeding, idle and geofence events. The live map, geofences and device and key set-up have their own screens. Positions are the highest-volume table; partitioning has not been done (only the 90-day purge).

## 12. Testing

| Check | Result |
|---|---|
| Fleet and navigation web tests | 60 files, 529 tests pass (7 Dec 2026, workspace); `tsc --noEmit` shows no Fleet, navigation or App errors. Run with `npx vitest run --environment jsdom src/pages/fleet src/navigation` (plain `vitest run` fails with "document is not defined"). |
| Screen sweep | A web test draws every Fleet screen and every vehicle tab with empty data and checks that every button, link and field has a readable name. |
| Backend, FLEET-01 to 20 | On the user's machine: whole backend compiled, Flyway applied to V1108, app started on Postgres 16, 13 Fleet test classes and 78 tests passed, with earlier runs 118 of 121 (the 3 failures were a test bug fixed in FLEET-10). |
| Backend, FLEET-21 to 23 | Pure rule classes run with javac and a plain harness (FLEET-22: 26 cases; FLEET-23: 8 cases). Nothing else compiled or run. |

From `D:\Projects\HandyFlow\platform`:
`mvn -q test "-Dtest=TripDerivationRulesTest,FleetEntitlementRulesTest,TelematicsOdometerRulesTest,FleetImportRulesTest,ArchitectureVerificationTest"`

Fleet has 50 test classes. At the 1 Dec audit only one was a web-layer (WebMvc) test; that has not been rechecked. There are no tests for the services written in FLEET-21 to 23, and none for repository tenant scoping.

## 13. Known gaps and parked items

| Item | State |
|---|---|
| Driver app / PWA (one driver identity with Fuel and HR) | Not started (deferred by decision) |
| Positions table partitioning | Not started (only the 90-day purge exists) |
| Accounting subscribers, fixed-asset register, depreciation | Events are published; nothing subscribes; needs the ledger and VAT decision |
| Payroll deduction for fines; fines in the cost engine | Not started |
| P0-1: `mvn verify` on Postgres, tenant-scoping and service tests | Not done |
| Service-level tests for FLEET-21 to 23 services | Not written |
| Sidebar active state on the vehicle page | Relies on the Vehicles link matching by path prefix; not seen in a browser |
| Next and previous vehicle on the vehicle page | Not built |
| Vehicle links in the remaining places that name a vehicle by text (for example the Dashboard cost list) | Not done |

## 14. What is and is not verified

| Piece | Verified |
|---|---|
| FLEET-01 to 20 backend | Compiled and run on the user's machine (see section 12) |
| FLEET-21 backend (fines, logbook issues, accident screens' API) | Not compiled; V1109 and V1110 not applied |
| FLEET-22 backend (plan limits, odometer sync, import, accounting events, allowed dependencies) | Not compiled; V1111 not applied; JPQL not checked; `ArchitectureVerificationTest` not run since the `package-info` change |
| FLEET-23 backend (trip suggestions) | Not compiled; V1112 not applied; JPQL not checked; service, controller and job have no tests |
| All web work | Tests and `tsc` in the workspace; not seen in a browser |
| PDFs | Not opened and compared to the samples |

Until the commands in section 12 have been run and their output read, treat FLEET-21 to 23 as unproven.

## 15. Open decisions

| Decision | Needed for |
|---|---|
| Ledger accounts and VAT treatment for the four accounting events | Accounting subscribers |
| Separate PO number sequence and a supplier record (address, VAT, accounts email), or keep PO number = work order number | Purchase order |
| Who may override the trip-start blocks, with a reason | Trip start |
| Whether R5,000 is the right self-approval limit | Workshop |
| Whether licence and PrDP numbers should also be masked | Drivers |
| Starter cap of 15; Professional and Enterprise uncapped; whether a company with no plan stays unlimited | Plan limits |

## 16. Change history

| Zip | What |
|---|---|
| FLEET-01 | Trip start and assignment legality checks |
| FLEET-02 | Defects screen and off-road block |
| FLEET-03 | Alert and notification links open the right record |
| FLEET-04 | Nine narrower permissions (V1106), buttons follow them |
| FLEET-05 | Scheduler leases, expiry reminders on and after the day, fuel digest, batched purge |
| FLEET-06 | Odometer correction (V1107), work-order self-approval limit |
| FLEET-07 | SARS logbook rebuilt, branded PDF |
| FLEET-08 | Job card PDF |
| FLEET-09 | Purchase order PDF |
| FLEET-10 | Three scheduler test fixes |
| FLEET-11 | Inspection report PDF |
| FLEET-12 | Compliance register PDF |
| FLEET-13 | Accident report and claim pack PDF |
| FLEET-14 | Cost engine |
| FLEET-15 | Monthly report PDF |
| FLEET-16 | Vehicle history PDF |
| FLEET-17 | Work-order re-approval on cost overrun |
| FLEET-18 | Driver ID masking, role templates |
| FLEET-19 | Branded driver and workshop emails |
| FLEET-20 | Trip end time, one active trip per driver, `@Version` (V1108), idempotency keys |
| FLEET-21 | Accident claim screen, equipment panel, fuel settings card, logbook issues (V1109), fines (V1110) |
| FLEET-22 | Plan limits, tracker odometer sync (V1111), accounting events, CSV import, allowed dependencies fixed |
| FLEET-23 | Trips suggested from tracker data (V1112) |
| FLEET-24 | Vehicle page, registration links, load-failed messages, dialog behaviour, tab crash fixes |
| FLEET-25 | More vehicle links, search on Compliance and Alerts, dialog labels |

Per-zip notes are in each zip as `NOTES-FLEET-nn.md`. The running record is `claude/FLEET-PROGRESS.md`; the original findings are in `claude/MODULE-AUDIT-fleet.md`.
