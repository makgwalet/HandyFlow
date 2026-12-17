# Security module changelog (patches)

## 0783: web screens follow the permission split

Web only. The server is unchanged. Each button that asked for `SECURITY_MANAGE` or `SECURITY_ADMIN` now asks for the permission the route behind it asks for since 0782, so a role narrowed to, say, Rostering officer sees the buttons it can use and none it cannot.

| Screen | Now asks for |
|---|---|
| Scheduler, Coverage, Weekly hours, Working-time policies | SECURITY_ROSTER_MANAGE |
| Incident detail: acknowledge, assign, escalate, note, evidence | SECURITY_INCIDENT_MANAGE |
| Incident detail: resolve, reopen | SECURITY_INCIDENT_CLOSE |
| Occurrence book (write, sign) | SECURITY_INCIDENT_MANAGE |
| Patrol detail (acknowledge), checkpoint edit and switch on/off | SECURITY_PATROL_MANAGE |
| Checkpoint QR print and replace | SECURITY_SITE_MANAGE |
| Company time zone | SECURITY_SITE_MANAGE |
| Monthly pack card | SECURITY_CLIENT_PORTAL_MANAGE |
| Site billing card, Invoice drafts (screen and menu entry) | SECURITY_BILLING_MANAGE |
| Armoury: register, report lost, SAPS case | SECURITY_ARMOURY_ADMIN (these buttons had no check before) |

- `securityAccess` / `useSecurityAccess` gained the ten flags.
- Left as they were (their routes still ask for MANAGE or ADMIN): guard profile tabs, complaints, devices, SLA, site access, access log, risk rules, readiness, guard access.
- **Not gated yet (no check existed before; the server still refuses):** the sites, post orders, branches, regions, control room, rotations, armoury licence/service and client portal link buttons. A narrowed role sees them and gets a refusal. Adding checks is mechanical and is a follow-up.
- **Tests:** 12 existing page tests moved to the new permission names; new tests for incident close vs manage (both directions) and `securityAccess.split.test.ts` (each flag follows only its own permission; MANAGE and ADMIN imply none). A deliberate break of the close rule failed both new incident tests.
- **Ran:** `vitest` on `src/pages/security`, `src/navigation`, `src/pages/settings` (1,020 tests, all pass after fixes) and `tsc --noEmit` (clean). **Not run:** the app in a browser, the full web suite, `vite build`.

## 0782: permission split, round 1 (13 to 23 permissions; 104 routes move)

Approved as written on 17 Dec 2026, with the tenant token-version bump. Design and route table: `SECURITY-PERMISSION-SPLIT-PROPOSAL-2026-12-17.md`.

- **Migration `V1361`:** ten new permissions with metadata (module `security`, grantable by ADMIN). Every role that held the permission a route used to ask for gets the new one, so **what people can do on day one is the same**, with one exception below. Each tenant that received a grant has its token version raised once, so people sign in again instead of meeting a 403 (guard-app tokens are separate). A second run grants nothing and bumps nothing.
- **104 routes** now ask for their new permission: ATTENDANCE_OVERRIDE 8, ROSTER_MANAGE 18, INCIDENT_MANAGE 9, INCIDENT_CLOSE 2, CONTROL_ROOM 7, PATROL_MANAGE 4, SITE_MANAGE 30, BILLING_MANAGE 10, CLIENT_PORTAL_MANAGE 10, ARMOURY_ADMIN 6. Nothing else about those routes changed. `SECURITY_MANAGE` still guards the remaining routes (guard records, devices, SLA, reports and so on).
- **Where day one is not identical (decide whether to act):**
  1. `SECURITY_ARMOURY_ADMIN` goes to holders of SECURITY_MANAGE *or* SECURITY_ADMIN, because four of its routes asked for MANAGE and two (report lost, decommission) for ADMIN. A role with MANAGE and not ADMIN can now also report a firearm lost and decommission it. Take the permission away from such roles.
  2. A **write API key** keeps the eight MANAGE-derived permissions (so integrations do not break) but does **not** get BILLING_MANAGE or ARMOURY_ADMIN (keys never held ADMIN). A key that registered a firearm or recorded a service no longer can. No such use is known.
- **Second-person rule on invoice drafts** now names `SECURITY_BILLING_MANAGE` (was SECURITY_ADMIN), the permission the approve route now asks for.
- **Role templates:** seven new (`SITE_SUPERVISOR`, `OPERATIONS_MANAGER`, `CONTROL_ROOM_DISPATCHER`, `ROSTERING_OFFICER`, `BILLING_OFFICER`, `CLIENT_SERVICES`, `ARMOURY_ADMINISTRATOR`). The existing `CONTROL_ROOM_OPERATOR`, `FIELD_SUPERVISOR` and `SECURITY_ADMIN` now also list the eight permissions that SECURITY_MANAGE used to imply, so a role made from them can still do what it could. `SECURITY_ADMIN` lists ARMOURY_ADMIN and no longer ARMOURY_ISSUE (the person who administers the armoury does not issue from it). Templates only affect roles made from now on.
- **Conflict pairs added:** ATTENDANCE_OVERRIDE with PAYROLL_APPROVE, ATTENDANCE_OVERRIDE with PAYROLL_MANAGE, ARMOURY_ISSUE with ARMOURY_ADMIN, GUARD_BANKING_MANAGE with PAYROLL_PAY. The proposal's three-way ROSTER_MANAGE + ATTENDANCE_OVERRIDE + PAYROLL_APPROVE became the stricter pair ATTENDANCE_OVERRIDE + PAYROLL_APPROVE, because the pair model has no triples.
- **Tests:** new `SecurityPermissionSplitRound1Test` fixes the exact 104-row table, that no other route asks for the ten, the counts, the migration, the templates and the pairs. Updated to the new names: `SecurityPermissionSplit2Test`, `GuardAndControlRoomEndpointAccessTest`, `DeviceSessionControllerAccessTest`, `ApiKeyAccessTest`, `ApiKeyInvoicingAccessTest`, `BillingRulesTest`, `ReportEmailRulesTest`, `InvoiceDraftTest`, `InvoiceDraftOverviewTest`, `SiteRateTest`, `ReportContactTest`, `RegionServiceTest`.
- **Ran for real here:** `V1361` twice on a scratch Postgres with minimal tables (grants correct, one bump per tenant, none on the second run, none for a tenant with no grant); the role templates, with no template in conflict; the new table test and the six tests that run without Spring (33 checks), including two deliberate breaks that each failed the right test. **Not run:** Maven, the other updated tests (they need Spring), `AuthorityCatalogueCoverageTest`, a real database with all migrations.
- **Not done:** the web screens still check `SECURITY_MANAGE` and `SECURITY_ADMIN` for buttons. On day one that is harmless; before you narrow a role (for example to Rostering officer) the web has to follow, which is the next patch. ROSTER_PUBLISH, a reason for attendance override, and a guard-records split are not part of this round.

## 0781: P0 verification, typed tokens, cross-tenant checkpoint write

- **PLT-01:** the company-token filter now ignores a guard session token (`TokenKinds`, `JwtService.mayActAsTenantUser`). Guard routes are unaffected (they use the guard filter, and `JwtAuthFilter` already skipped them).
- **SEC-03:** `PatrolRoundService.addCheckpointToRoute` takes the company and refuses a route or checkpoint of another company as "not found". The controller passes the caller's company. Behaviour for the caller's own data is unchanged.
- **SEC-05:** nine guard-app routes also ask for `SECURITY_GUARD` (the guard token carries it). `SecurityRouteAuthorisationTest` fails if a Security route is added with no permission rule, except four named and reasoned (login, device activation, camera webhook, client portal link).
- **Tests added (unrun here):** `TokenKindsTest`, `JwtServiceTest` (guard token), `PatrolRoundServiceTest` (three cases), `SecurityRouteAuthorisationTest`. **Ran for real here:** the route scanner (found 4 open routes after the change, 13 before for the same logic) and the token rule.
- **Report:** `SECURITY-P0-VERIFICATION-2026-12-17.md` (what was checked, what was not).
- **Not done:** permission split, offline queue encryption on the device, guard app device pilot, API keys to the platform.
