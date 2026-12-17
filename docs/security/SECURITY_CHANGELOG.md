# Security module changelog (patches)

## 0784: guard app queue durability and ID numbers off the database

Guard app only (`HandyFlow-Apps/handyflow-guard`). Server unchanged. Found by reading the queue code and its tests; each fix has a test.

1. **A visitor's ID number is no longer written to the queue database.** The queue is a plain SQLite file. For a queued gate arrival the number now waits in the phone's keystore (this device only, when unlocked) under the item's id, a flag stays in the row, the number is put back into the request when it is sent and deleted once the server has it or the item is dismissed. If the keystore refuses, nothing is queued (no fallback to the database). If the keystore has lost the number, the visitor is still logged without an ID and `idScanConfidence` is cleared. The visitor's name, company and number plate are still in the queue row.
2. **A server outage no longer fails queued work.** Eight failed tries (about four minutes at one try every 30 s) used to park an item as FAILED, and dismissing a failed item deletes it. An item is now parked only after eight tries **and** 24 hours. A refusal for good (400, 403, 404) is still parked at once.
3. **One bad item no longer blocks the rest.** An error that is not an API error (a reply the app could not read, a file error) used to abort the whole run every time; it is now counted as a failed try and the run carries on.
4. **A photo whose file is gone is parked at once** with "The photo is no longer on this phone" instead of looking like a lost signal and holding up the queue for ever.
5. **Dismissing a failed item deletes its kept photo and any kept ID number** (an ID photo used to stay on the phone for good).
6. **A shift change on a shared phone:** if one guard's send is running when the next guard signs in, the second guard's items are now sent after it, instead of being handed the first guard's result.

- **Tests:** 47 (was 32); `sensitive.test.ts` and `send.test.ts` are new. **Ran for real here:** the guard app's `jest` suite (real `jest-expo`) and `tsc --noEmit`, both clean. Three deliberate breaks (one bad item aborting the run, no 24-hour window, ID number left in the row) each failed the right tests.
- **Not done / not checked:** the app on a phone (no device pilot yet); the real `expo-secure-store` and `expo-sqlite` (jest mocks them); items already queued before this version keep their ID number in the database until sent; kept photos are unencrypted files in the app's private folder; the SQLite file has no schema version; a queued item's visitor name is still in plain text.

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

## 0800: API keys and webhooks proposal (docs only)

`SECURITY-API-KEYS-AND-WEBHOOKS-PROPOSAL-2026-12-17.md`: what exists (keys and webhooks live in Security only; other modules have their own separate keys), three options, a recommendation (a shared platform service, but only if a customer needs API access outside Security), and four decisions for the owner. No code, no behaviour change, nothing run.

## 0801: buttons on five more Security screens follow the split (web)

Web only. The server's routes for incidents, the control room, rotations, patrol routes and sites ask for the V1361 split permissions, but these five screens showed their buttons to anyone who could open them. Each button that calls such a route is now wrapped in `SecOnly` with the matching flag from `useSecurityAccess`:

- **Incidents:** report and acknowledge need `SECURITY_INCIDENT_MANAGE`; resolve needs `SECURITY_INCIDENT_CLOSE`.
- **Control room:** triage, false alarm, dispatch, on scene and resolve need `SECURITY_CONTROL_ROOM`.
- **Rotations:** new, assign, edit, deactivate, end assignment and generate need `SECURITY_ROSTER_MANAGE`.
- **Patrol routes:** new route and add checkpoint need `SECURITY_PATROL_MANAGE`.
- **Sites:** add site, terminate, add checkpoint and regenerate QR need `SECURITY_SITE_MANAGE`; the client portal button needs `SECURITY_CLIENT_PORTAL_MANAGE`; delete needs `SECURITY_ADMIN` (as the server does). The site branch selector and the signed-QR box are switched off, not hidden, without `SECURITY_SITE_MANAGE`.
- **Test:** `securityGates.test.ts` (6) pins each screen's gates and fails if one is added or removed unnoticed. Pointing one control-room gate at the wrong permission failed it.
- **Ran here:** the whole `src/pages/security` folder (911 tests pass). `tsc` shows one error in the folder, in `securityPdf.test.ts`, a file this patch does not touch.
- **Not run:** in a browser.
- **Still ungated (not done):** `BranchesTab`, `CctvTab`, `CloseProtectionTab`, `PostOrdersTab`, `GuardScreeningTab` and a few panels. Their routes ask for `SECURITY_MANAGE` or `SECURITY_ADMIN`, so they were left for a separate look.

## 0802: buttons on eight more Security screens follow the permissions (web)

Web only. Same method as 0801, for the screens it left. Each button that calls a guarded route is wrapped in `SecOnly`:

- **Site permission (`SECURITY_SITE_MANAGE`):** branches (new, edit, deactivate), regions (rename, delete, add), post orders, posts and contacts (new, publish).
- **`SECURITY_ATTENDANCE_OVERRIDE`:** force-closing a device session.
- **`SECURITY_ADMIN`:** "Edit access" on the site-access overview (the server asks ADMIN for branch, region and site scope).
- **`SECURITY_MANAGE` itself** (cameras, guard screening records, the device policy still ask for it; read through a new `useSecurityManage`, kept out of `SecurityAccess` so that list stays exactly the split-out permissions): CCTV register, secret, offline, activate; screening new and record result; device policy save.
- **Not changed:** Close Protection (the whole section is already gated by `VIP_DETAIL_ACCESS` in navigation); complaints (already gated); the guard screening decision (already gated).
- **Tests:** `securityGates.test.ts` now pins 14 cases across 13 screens; a gate pointed at the wrong permission failed it. The branches, regions and device-policy page tests now sign in with the right permission, and two new tests check a person without it is offered no button. Folder passes (927).
- **Type-check:** no new errors from this patch. Two errors were already there and are not touched: `securityPdf.test.ts`, and `IncidentsTab` (the PDF button calls itself; see 0803).
- **Not run:** in a browser.

## 0803: incident PDF button fixed (web)

Found while type-checking 0802; it was already in the code. On the Incidents screen the PDF mutation was also named `downloadPdf`, so inside it `downloadPdf(...)` called the mutation object, not the imported download. The button could not have produced a PDF (a "not a function" error, shown as "The incident report could not be created"). The mutation is renamed `pdfMutation`; the download now calls the imported function. Server and PDF contents untouched.

- **Test:** a source check in `securityGates.test.ts` (fails on the old code, passes on the new). The Security folder passes; `tsc` shows no errors in the folder.
- **Not run:** a real download in a browser, and the PDF endpoint itself.

## 0809: guard app moves old queued ID numbers into the keystore

Guard app only (`HandyFlow-Apps/handyflow-guard`). Server unchanged. Closes the gap noted in 0784: a gate arrival queued by an older version of the app still had the visitor's ID number in the database row.

- **What happens:** when the queue opens, any queued gate arrival whose row still holds an ID number gets the number moved into the phone's keystore, the same way a new one is. Nothing is sent, dropped or changed except where the number is kept.
- **If the keystore refuses:** that row is left as it was and tried again at the next start. One bad row never stops the others or stops the queue opening.
- **Runs again harmlessly:** a protected row is skipped, so a second start moves nothing.
- **Tests:** 4 new in `sensitive.test.ts` (51 in all, pass). Leaving the number in the row, and letting one refusal stop the rest, each failed them. `tsc` is clean.
- **Not run:** on a phone. The SQL that finds the old rows (`payload NOT LIKE ...`) is not exercised by any test, because jest replaces `expo-sqlite`; it is plain, but it is the part to check first in the device pilot. The real keystore was not used either.
- **Still not done:** kept photos are unencrypted files in the app's private folder; the queue database itself is not encrypted.

## 0810: attendance override needs a real reason (server and web)

Approved by the owner on 2026-12-17 ("Require a reason"). A blank reason was already refused; one character was not, and force-closing a session accepted an empty `reason=`. Now three overrides need at least 10 characters once trimmed:

- **Dismiss a no-show** (`POST /shifts/{id}/dismiss-no-show`), **force-close overtime** (`/close-overtime`) and **force-close a device session** (`/sessions/{id}/force-close`), all `SECURITY_ATTENDANCE_OVERRIDE`.
- **Refused with 400** and the message "A reason of at least 10 characters is required to ...", before anything changes. The trimmed reason is what is stored, audited and logged.
- **Web:** both screens keep their button off until the reason is long enough and say how far along it is.
- **Not changed:** pulling a guard from a site (a roster action, keeps its non-blank rule); the guard app; the shift's own domain checks.
- **Code:** pure rule `OverrideReasonRules` (minimum 10); web `overrideReasonLogic.ts` carries the same number.
- **Tests:** 4 rule tests and 4 source-wiring tests run in the stand-in harness; skipping the check in either service, and loosening the minimum, each failed them. Web: 5 new tests; the whole `src/pages/security` folder passes (933). Loosening the shift button back to "any text" failed the web test. `tsc` shows no errors in the folder except the old `securityPdf.test.ts` one.
- **Not run:** Maven, the endpoints on a running server, a browser. Anyone with scripts that override with short reasons ("sick", "ok") will now get a 400.
