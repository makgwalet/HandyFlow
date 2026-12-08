# Events module: status and handoff (2026-11-11)

Branch `events-audit`, delivered as numbered patches 0693 to 0742 (apply in order with `git am -3`). Nothing has been pushed to a remote.

## Honest status

Feature work requested is complete. The module is **not yet verified for production**:

- The Java was only parse-checked here (Maven offline). The backend and database were never run end to end in the build environment.
- Web code is covered by vitest (177 Events tests) and `tsc` is clean. It has not been exercised against a live backend.
- First real start on the owner's database (2026-11-11 14:50) compiled all 5,785 main and 924 test files, then stopped at Flyway V639 (duplicate ticket numbers in existing data). Fixed in 0742; the next run is the real test for V640 to V647.

## What was delivered

### Backend (0728, 0729 and earlier audit patches)
Fixes and tests from the review of the pushed Events code: integrity constraints, ticket numbering, registration and payments ledger, budget and commitments, ops (run sheet, staff, incidents, contacts, checklist, readiness), dashboards and reports (CSV and close-out PDF).

### Web screens (0730 to 0741), all under `src/pages/events/`
| Patch | Screens |
|---|---|
| 0730 | Events list actions (edit, postpone, duplicate, cancel, publish, go live, complete), audit trail |
| 0731 | Guests (check-in), add guests, waitlist, guest tools |
| 0732 | Payments and refunds |
| 0733 | Dashboard, analytics, ticket types |
| 0734 | Budget, commitments, cost entries |
| 0735 | Run sheet, checklist |
| 0736 | Staff roster with coverage, incidents (report, take, assign, escalate, resolve, close, reopen), emergency contacts |
| 0737 | Reports and close-out (per-event) |
| 0738 | Month calendar |
| 0739 | Create-event wizard: Details, Tickets, Vendors, Budget, Review |
| 0740 | Vendors table with search, sort, finance columns |
| 0741 | Per-event Overview with quick actions (selecting an event now opens it) |
| 0742 | V639 migration repair (backend) |

### Behaviour worth knowing
- Every screen mirrors the server's permission rules; the server stays the authority and its messages are shown (no `alert()`).
- Door scan bug fixed: unpaid, expired and transferred tickets were shown as "Not found".
- Wizard: the event is created as a draft first, then tickets, vendors and budget lines one by one. A refused extra keeps the event and retries only the rest.
- Incidents can be reported by users with only INCIDENT_REPORT (no list access). Overdue incidents show a red alert; nothing pushes notifications.
- Calendar loads the latest 500 events (no server date filter) and says so when there are more.
- Vendors: the server has no edit or remove, so none is offered.

## Permission rules (server)
READ = EVENTS_READ. Each write is its fine-grained permission OR EVENTS_MANAGE: WRITE, APPROVE (publish, go live, complete), CANCEL, REGISTRATION, TICKETING, CHECKIN, SUPPLIER, BUDGET_MANAGE, BUDGET_APPROVE, PAYMENTS_MANAGE, PAYMENTS_REFUND (REFUND), OPS_MANAGE, INCIDENT_REPORT. Read-side: BUDGET_READ also from budget/supplier manage; PAYMENTS_READ also from budget read; OPS_READ also from ops manage; REPORTS_READ also from READ; guest CSV exports need EXPORT.

## V639 migration repair (0742)
- Duplicate `(event_id, ticket_number)`: earliest registration keeps its number; later ones get the next free number for that event. Nothing deleted or cancelled. **Guests who were renumbered keep the old number on tickets or emails already sent; tell them.**
- `uq_event_guests_active_identity` is skipped with a log WARNING when duplicate live registrations exist. Resolve them, then create it by hand:
  `CREATE UNIQUE INDEX uq_event_guests_active_identity ON event_guests (event_id, lower(email), lower(full_name)) WHERE email IS NOT NULL AND status NOT IN ('CANCELLED','NO_SHOW');`
- Tier check constraint added `NOT VALID` (guards new writes; existing over-sold rows are left to fix).
- V639 was edited in place because it never applied on the owner's database. If it applied cleanly elsewhere, run `flyway repair` there. The Flyway warning "schema version 999 newer than 647" is harmless.

## Still to do

**Verification (owner side)**
1. Apply 0693 to 0742 in order.
2. Re-run `mvn spring-boot:run`; send the log if V640 to V647 fail on real data.
3. Check the log for the identity-index WARNING and resolve any duplicate live registrations.
4. Run `mvn test`.
5. Click through screens with partial-permission roles.

**Engineering**
- Backend tests missing for: waitlist, guest import, budget calculator and supplier cost, dashboard and report services, staff, incident and playbook services.
- Events list has no date filter (calendar workaround above).
- Camera QR scanning in the PWA (not requested).

**Decision-bound**
- Real payment provider adapter for Events (only MANUAL exists; webhook is inert). When added, security config must permit `/api/v1/events/payments/webhook/**` without JWT.
- Package prices; annual terms legal review.

## Parked elsewhere
Warehousing remaining gaps and tiered-billing items (usage metering and limit gate, usage on invoices, renewal/cancel/expiry jobs, payment-failure grace needing the D-15 gateway decision, admin price-book screen, same-month invoice regeneration guard, tenant-admin usage view).
