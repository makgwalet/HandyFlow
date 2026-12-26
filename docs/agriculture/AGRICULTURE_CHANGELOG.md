# Agriculture module changelog (patches)

## 0785: P0 verification and guard test

- **Verified (report):** `AGRICULTURE-P0-VERIFICATION-2026-12-17.md`. Routes, change permissions and tenant scoping hold; idempotency exists on the platform but is not used by the app; per-user farm scope and granular permissions do not exist; the app's offline queue has the gaps listed there.
- **Test added (unrun in Maven):** `AgriculturePermissionAndTenantGuardTest`: every route asks for an AGRICULTURE permission, no change is open to read-only, every repository query is tenant-scoped.
- **Ran here:** the test through a stand-in harness (3 pass; two deliberate breaks failed it as intended).
- **No behaviour change.**

## 0786: HandyFarm app offline queue fixes

App only (`HandyFlow-Apps/handyfarm-offline-increment/handyfarm`, still Expo 52). No server change, no change to what the server accepts.

- **No double records.** Each queued write gets a key (`Idempotency-Key`) before the first try. The first live try sends it; if no reply comes back the write is queued with the same key and the replay sends it again. The platform's existing idempotency filter then recognises the repeat. Rows queued before this patch use their own id as the key (column added on start-up for existing installs).
- **One sync at a time.** A second call while one is running returns at once.
- **Sends by itself.** At app start, every 30 seconds while open, and when the app comes back to the front. Previously only a tap on the sync bar.
- **Honest alert text** on the record-weight screen.
- **Lost signal is not a failure.** No reply, or a 401, leaves everything waiting and stops the run. 5xx, 408, 429 and 409 keep that write waiting and carry on. Other refusals (400, 403, 404, 422) mark that write FAILED; FAILED writes are never replayed by themselves. Before, a lost signal marked the row FAILED and FAILED rows were retried forever.
- **Tests:** a jest setup (`jest-expo`) and 16 tests: key kept and reused, key sent on the live try, offline vs busy vs refused, single run, auto sync timing.
- **Ran here:** the 16 tests pass; `tsc --noEmit` is clean; three deliberate breaks (key header removed, offline treated as refusal, single-run guard removed) each failed the right tests.
- **Not run:** a real phone, the real `expo-sqlite`, `expo-crypto` or `expo-secure-store` (mocked); the app was not started. The server filter keeps keys 48 hours and replays a stored 4xx reply, so a corrected resubmission needs a new key (a new edit makes a new write, so it gets one).
- **Not changed:** only two flows (animal weight, group weight) use the queue; the rest still need a connection. No screen yet lists refused writes (the count is available from the hook).

## 0788: Agriculture permission split, server (Part A of the 0787 proposal)

Approved by the owner on 2026-12-17: split as written, plus `AGRICULTURE_CAPTURE`; farm access with a web panel (Part B, not built yet).

- **Migration `V1362`:** registers eight permissions (`LIVESTOCK_MANAGE`, `CROP_MANAGE`, `FARM_SETUP_MANAGE`, `INVENTORY_MANAGE`, `COMPLIANCE_MANAGE`, `COST_MANAGE`, `SALES_MANAGE`, `CAPTURE`, all with the `AGRICULTURE_` prefix). Every role holding `AGRICULTURE_MANAGE` gets the five MANAGE-derived ones; every role holding `AGRICULTURE_FINANCE` gets `COST_MANAGE` and `SALES_MANAGE`. `CAPTURE` is granted to nobody (every MANAGE holder already has the area permission those routes also accept). Tenants whose roles gained something get a token-version bump. Nobody loses or gains a thing on day one.
- **99 routes rewired** (19 controllers): livestock 25 + 13 shared with capture, crop 17 + 4 shared with capture, farm set-up 22, inventory 9, compliance 1, cost 6, sales 2. Capture routes accept `hasAnyAuthority('AGRICULTURE_CAPTURE', '<area>')`. Reads, the 10 deletes (`AGRICULTURE_ADMIN`) and the supplier picker (MANAGE + SCM_READ) are unchanged. The other-module rights some finance routes also need (FLEET_READ, FUEL_MARGIN_READ, INVOICE_READ) are unchanged.
- **Judgement calls:** `PUT /finance/settings` sits under `COST_MANAGE`. Movement and mortality records are capture routes. A new write-only role still needs `AGRICULTURE_READ` to open screens.
- **Tests:** `AgriculturePermissionSplitTest` (new) pins the 99-row table, counts, no stray use, and the migration. The 0785 guard test now treats any non-READ Agriculture permission as a change permission. 12 controller and 5 wiring tests updated to the new names.
- **Ran here:** both source-scan tests pass through the stand-in harness; three deliberate breaks (a sales route back to MANAGE, a read route given CAPTURE, the capture permission removed from a route) each failed the right test; V1362 run twice on scratch Postgres (grants correct, one token bump per affected tenant, none on the second run, a reader-only tenant untouched).
- **Not run:** Maven; the Spring controller tests (updated by reading, not run); `AuthorityCatalogueCoverageTest`; `ArchitectureVerificationTest`.
- **Not built:** role templates for Agriculture (none exist in the module yet), API-key access, web buttons (0789; they still ask for MANAGE, which every holder still has), farm access (Part B).
- **Owner to-do:** after the Maven run, take the new permissions away from roles that should not have them, and create a field-worker role with `AGRICULTURE_READ` + `AGRICULTURE_CAPTURE`.

## 0789: Agriculture web buttons follow the split

Web only (`handyflow-web/src/pages/agriculture`). No server change.

- **One place for the rule:** `agAccess.ts` maps nine areas to the permissions that open them (`livestock`, `livestockCapture`, `crop`, `cropCapture`, `farmSetup`, `inventory`, `compliance`, `cost`, `sales`); `useAgAccess` reads it. `AgManage` now requires an `area`, so no button can be added without saying what it changes.
- **Buttons moved off `AGRICULTURE_MANAGE`:** 42 sites in 32 files. Record-type buttons (weights, health events, feed, movement, mortality, harvests, inputs, new scouting, evidence attach) use the capture areas, so a field worker with `AGRICULTURE_CAPTURE` sees them. Edits, status changes, breeding records, resolve/reopen scouting, evidence detach, farm set-up, crop types, seasons and inventory use the narrower area. Cost ledger (record, reverse), labour (change settings, cost selected), equipment cost and fuel allocation use `cost`; sales allocate and remove use `sales`. Read access to the finance tabs is still `AGRICULTURE_FINANCE`.
- **Day one:** nobody who held MANAGE or FINANCE loses a button, because V1362 gave them the new permissions.
- **Tests:** `agAccess.test.ts` (8 tests: mapping, capture vs edit, cost vs sales, no old MANAGE check left, every `AgManage` names its area); `agGuards.test.ts` updated.
- **Ran here:** `vitest` on `src/pages/agriculture` (237 tests, 22 files) and `src/navigation` pass; no TypeScript error in any Agriculture file. Two deliberate breaks (capture dropped from the mapping; an `AgManage` without an area) each failed the right test.
- **Not clean, not mine:** `tsc -p tsconfig.app.json` reports errors in `navigation/moduleSections.ts` (`feature` is not in `ModuleSection`) and in `pages/booking-agency/*` (missing exports from `agencyUi`, `SlotPicker`). They are in files this patch does not touch.
- **Not changed (existing mismatch, noted):** the delete buttons on animals, groups and farms sit under the edit gate although the server wants `AGRICULTURE_ADMIN`; the server still refuses. Not run in a browser.

## 0790: farm access audit

- **Audit (report):** `AGRICULTURE-FARM-ACCESS-AUDIT-2026-12-17.md`. 193 routes: 39 with a farmId, 8 on /farms/{id}, 131 with a farm-owned record id, 15 with no id. Lists which records need a two-step lookup to find their farm, what is exempt (species, crop types), and two decisions for the owner.
- **Test added (unrun in Maven):** `AgricultureFarmRouteAuditTest` pins the four counts and the exact list of the 15 no-id routes, so a new route cannot be added without being classified.
- **Ran here:** the test through the stand-in harness (2 pass; a changed route made both fail).
- **No behaviour change.** Evidence and audit-by-type routes not yet read to the end (said so in the report).

## 0791: farm access, tables and service (nothing enforced)

Owner decisions applied (2026-12-17): only unrestricted users may create a farm; a restricted user's dashboard, trends and profitability overview will show only their farms (later patch).

- **Migration `V1363`:** `ag_farm_scope` (one row per user: restricted yes/no) and `ag_farm_access` (the farms a restricted user may use, deleted with the farm). No row means every farm, so nobody's access changes. "Restricted to no farms" is possible; an empty list never means all. No foreign key to users (their table belongs to another module).
- **Rules (`AgFarmAccessRules`, pure):** `canUse`, `filter` (keeps order), `mayCreateFarm`, `fromStored`, `normalise`. A null farm is allowed only for an unrestricted user.
- **Service (`AgFarmAccessService`):** `currentScope` (support sessions are unrestricted), `scopeOf`, `setScope` (every farm must be an active farm of the tenant; turning restriction off clears the list). Nothing calls it to refuse a request yet.
- **Tests:** `AgFarmAccessRulesTest` (8) and `AgFarmAccessServiceTest` (7, Mockito).
- **Ran here:** the 8 rules tests pass; two deliberate breaks (a restricted user allowed everything; an empty list read as unrestricted) each failed the right tests; `V1363` ran twice on scratch Postgres, the list is deleted with its farm and a second scope row for the same user is refused; the 0785 guard test still passes with the new repositories. The service test and the new classes were only syntax-checked (no Spring, JPA or Mockito jars here).
- **Not run:** Maven.
- **Next:** 0792 enforcement for routes with a farm id or a farm-owned record id, and `GET /farms`.

## 0792: farm access enforced

Behaviour-preserving: a user with no farm list set (everyone today, until an owner sets one) is never refused. Nothing in the web or the app lets an owner set a list yet (0794), so this is dormant until `AgFarmAccessService.setScope` is used.

- **`AgFarmAccessConfig` + `AgFarmAccessGuard`:** an interceptor on `/api/v1/agriculture/**`. For a restricted user: another farm, or a record of another farm, answers 404 like a missing one; a URL the rules cannot place is refused (404); a farm cannot be created (403); the dashboard, trends and profitability overview are refused (403) until they are filtered in 0793; shared catalogues (species, crop types), finance settings, the equipment list and the supplier picker stay open. Cost: one scope lookup per request (two for a restricted user).
- **`AgFarmRouteRules` (pure):** reads the URL: a farm id, a record id (19 kinds, including evidence and the audit routes, one id or a list), a catalogue, a summary, or unknown.
- **`AgFarmResolver`:** one tenant-scoped query per kind to find a record's farm. Health, breeding, weight, mortality and feed records go through their animal or group; scouting, harvest and input records through their crop cycle; cost reversal through its cost entry; evidence through its owner.
- **`GET /farms`:** a restricted user sees only their farms (an empty list returns no farms, never all).
- **Tests:** `AgFarmRouteRulesTest` (9), `AgricultureFarmRouteCoverageTest` (3: all 193 routes are placed, the resolver covers every kind, every resolver query names the tenant), `AgFarmAccessGuardTest` (10, Mockito).
- **Ran here:** the rules and coverage tests pass (12); two deliberate breaks (a tenant condition removed from one resolver query; a route moved out of reach of the rules) each failed the right test; all 19 resolver queries were run on scratch Postgres against a schema with the real column names, with one record of each kind in one farm: the right farm for the right tenant, nothing for another tenant (75 checks). The guard, config, service change and Mockito tests were only syntax-checked.
- **Not run:** Maven; the interceptor in a running application; the `evidence` query against the real evidence table (columns taken from V231).
- **Not covered:** the three summaries (0793), scheduled jobs and push notifications, exports, the HandyFarm app's handling of a 404 farm (0794).

## 0793: farm-restricted summaries

Behaviour-preserving: a user with no farm list set sees exactly what they saw before. Only a user an owner has limited to certain farms (nothing sets that yet, 0794) is affected.

- **Guard:** the three all-farms summaries (`/dashboard`, `/trends`, `/profitability/overview`) are no longer refused for a restricted user (the 0792 stop-gap `AG_FARM_ACCESS_SUMMARY` is gone). Their services do the filtering.
- **`AgDashboardService.getTenantDashboard`:** farm rows, crop-cycle status, crops in production, animals and groups are kept only for the user's farms, so totals, hectares and head counts add up their farms alone. Attention items are built per kept farm.
- **`AgTrendsService.getTrends`:** with no `farmId`, the animal, group and crop-cycle lookups hold only the user's farms, so feed, health, input, seed, harvest, birth, death and scouting rows of other farms drop out; animal purchases are filtered by farm. A `farmId` the user may not use answers 404 before anything is queried.
- **`AgProfitabilityService.overview`:** only the user's farms are listed and only their reports are built. An empty list gives an empty overview, never all farms.
- **Tests:** a restricted-user test for each of the three services (Mockito, unrun here), the existing service tests given an unrestricted scope, the guard test updated, and a source-scan test (`summariesAreFilteredByScope`) that the three services read the scope and the guard no longer refuses summaries.
- **Ran here:** the coverage, route-rules and access-rules tests through the stand-in harness (21 pass); two deliberate breaks (a service no longer reading the scope; the guard refusing summaries again) each failed `summariesAreFilteredByScope`. The new and changed Java was syntax-checked.
- **Not run:** Maven; the service tests (they need Mockito); the filtering against real data.
- **Not covered:** the lists and per-farm summary endpoints other than these three, scheduled jobs, notifications, exports.

## 0794: farm access endpoint (server)

Behaviour-preserving: nothing calls it yet (the web panel is 0795), and a user with no list set is never limited.

- **`GET` and `PUT /api/v1/agriculture/farm-access?userId=`:** read and set which farms a user may use. `AGRICULTURE_ADMIN` only. `PUT` takes `{restricted, farmIds}`; every farm must be an active farm of this tenant (else 404, nothing saved). `restricted: false` clears the list. `restricted: true` with an empty list means no farms.
- **A limited user cannot reach it:** a new route kind (`ACCESS`) is refused for restricted users with 403 `AG_FARM_ACCESS_ADMIN`, so a limited owner cannot widen their own list.
- **Not checked:** that `userId` is a user of this tenant (there is no user lookup in the Agriculture module). A row for an unknown id changes nobody's access, because rows are keyed by tenant and user.
- **Counts moved:** routes 193 to 195, no-id routes 15 to 17 (audit and coverage tests updated).
- **Tests:** route-rules test, guard test, controller test (3, Mockito and Spring, unrun here).
- **Ran here:** the rules, coverage, audit, permission and split tests through the stand-in harness (31 pass); removing the new route from the rules failed two tests. New Java syntax-checked.
- **Not run:** Maven; the controller and guard tests.

## 0795: farm access panel (web)

Web only. Shown only to a user with `AGRICULTURE_ADMIN`; nothing changes for anyone else, and a person with no list set still uses every farm.

- **"Access" tab on the farm page** (`AgFarmAccessPanel`): choose a person (from the tenant's users), then "Every farm" or "Only these farms" with a tick per active farm, and Save. It reads and writes the 0794 endpoint. An empty tick list says plainly that the person will see no farms. A failed save says nothing was changed.
- **`agFarmAccess.logic.ts` (pure):** toggling, what is sent (farms no longer active are dropped), whether anything changed, and the one-line description.
- **Tests:** `agFarmAccess.logic.test.ts` (6). Two deliberate breaks (toggle never removes; "restricted with no list" described as every farm) each failed it.
- **Ran here:** the whole `src/pages/agriculture` folder (243 pass); no TypeScript errors in Agriculture files.
- **Not run:** the panel in a browser; a render test of the panel (the logic is tested, the screen is not).
- **Note:** the people list uses the identity users endpoint with `size=200`, as the bookkeeping team panel does; a tenant with more than 200 users would not see everyone.

## 0796: HandyFarm app, a refused farm or record

App only (`HandyFlow-Apps/handyfarm-offline-increment/handyfarm`, still Expo 52). No server change.

- **Message:** when a farm, animal, group or crop cycle cannot load because the server answers 404, the screen says it isn't available any more and the person's access to the farm may have changed (not "check your connection"). A 403 says they lack permission. Other failures keep the old wording. Five screens use it (animal, group and crop cycle profiles; animal and crop cycle lists).
- **No pointless retries:** a 4xx answer is not retried (it would be refused again); 408, 429, 5xx and no reply are tried once more, as before.
- **Queued writes:** unchanged. A write for a farm the person has lost is refused with a 4xx and so lands in the existing "refused" state (0786), never retried on its own.
- **Tests:** `loadError.test.ts` (4). Two deliberate breaks each failed it. All 20 app tests pass; `tsc` clean.
- **Not run:** the app on a device or emulator; the screens themselves (the message logic is tested, the five screens are not rendered).
- **Not done:** a farm list that refreshes the moment access changes; it refreshes the next time the list loads. The farm list screen already shows the server's own error text.

## 0797: Agriculture role templates

Starting points only: `GET /api/v1/agriculture/role-templates` (`AGRICULTURE_ADMIN`) lists them. Nothing is applied to anyone, and no role is created. The tenant creates a role on the normal role screen and uses a template as its starting set of permissions.

- **Templates (9):** Agriculture viewer; Field worker (READ + CAPTURE); Livestock manager; Crop manager; Storekeeper; Compliance officer; Farm manager (what MANAGE allowed before the split, no cost or sales); Farm accounts (FINANCE + cost + sales); Agriculture owner (ADMIN).
- **Other modules' permissions** (INVOICE_READ, SCM_READ, FLEET_READ, FUEL_MARGIN_READ) are named in the description, not put in the set; the tenant decides who gets them.
- **Separation:** the farm manager has no cost, sales, finance or admin permission; farm accounts has no livestock, crop or set-up permission; only the owner template carries ADMIN.
- **Tests:** `AgricultureRoleTemplatesTest` (5: only known permissions; field worker is READ + CAPTURE exactly; separation; ADMIN only on the owner template; every permission is registered in a migration). Route counts moved 195 to 196 (audit and coverage tests), and the route rules treat the list as belonging to no farm.
- **Ran here:** these tests and the permission, split, audit and coverage tests through the stand-in harness; giving the field worker a crop permission failed the field-worker test. New Java syntax-checked.
- **Not run:** Maven; the web role screen does not offer these templates yet (a web change, not done).
- **Not done:** API-key access for Agriculture (there are no Agriculture API keys today).

## 0798: role starting points on the web

Web only. Owners (`AGRICULTURE_ADMIN`) see the 0797 templates under the farm page's Access tab: name, description and permissions. Read-only: it creates and changes no role. The owner makes the role on the Team screen and gives it those permissions as a first set. (Wiring a "use this template" button into the shared Team screen was left out on purpose: that screen serves every module.)

- **Tests:** `AgRoleTemplates.test.tsx` (1). A break that dropped the sort failed it. The whole `src/pages/agriculture` folder passes (244); no TypeScript errors in Agriculture files.
- **Not run:** in a browser.

## 0799: delete buttons only for owners (web)

Web only. The server lets only `AGRICULTURE_ADMIN` delete (farms, production areas, animals, stock items, species and, already gated, crop cycles, crop types and seasons). Five screens showed Delete to anyone who could edit, so a manager pressed it and got a refusal. Delete on the farm list, production area, animal, stock item and species screens now shows only to an owner (`AgOwnerOnly`). Editing and the other buttons are unchanged.

- **Test:** `agGuards.test.ts` gains a check that every screen calling an Agriculture delete is owner-gated. Removing the gate from the species screen failed it. The folder passes (245); no TypeScript errors in Agriculture files.
- **Not run:** in a browser.
- **Not covered:** groups and enterprises have no delete button on the web today, though the server has a group delete route.

## 0804: HandyFarm offline flows proposal (docs only)

`AGRICULTURE-HANDYFARM-OFFLINE-FLOWS-PROPOSAL-2026-12-17.md`: what queues today (animal and group weights only), what each other write does on the server and how a late replay can be refused, three options, a recommendation (a "Not sent" screen first, then treatment and scouting), and four decisions for the owner. No code, nothing run.

## 0805: HandyFarm "Not sent" screen

App only (`HandyFlow-Apps/handyfarm-offline-increment/handyfarm`, still Expo 52). No server change. No new write queues offline; the same two (animal and group weights) do. This is the screen the 0804 proposal calls for first.

- **Home:** when any write was refused, a red row says how many were not saved and opens the new screen.
- **Not sent screen:** each refused write shows what it was, when it was entered and the server's reason. Two buttons:
  - **Send again:** puts it back in the queue with a NEW key (the server remembers a refusal against the old key and would refuse again), then sends at once. If it is refused again, it says so.
  - **Discard:** asks first ("it is gone from this phone and the farm will not have it"), then removes it.
- **Nothing is sent or dropped without a button press.** A refused write stays until dealt with (the 0804 default; not decided by the owner yet).
- **Safety:** discard and send-again only act on a refused write; a write still waiting can be neither.
- **Tests:** 3 more in `queue.test.ts` (23 in all, pass). Reusing the old key on retry, and letting discard remove a waiting write, each failed them. `tsc` clean.
- **Not run:** the screens on a device or emulator (they are written, type-checked and not rendered by any test).
- **Not done:** treatment, scouting and the other flows; they wait for the owner's answers to the 0804 proposal.

## 0806: farm access, ids in request bodies

The farm-access guard reads the URL, so I checked every id a request body can carry (list in `AGRICULTURE-FARM-ACCESS-AUDIT-2026-12-17.md`). All but one were already tied to the URL's farm.

- **Fixed:** a farm transfer (`toFarmId`) by a user limited to certain farms now answers "farm not found" when the destination is outside their list, before anything moves. Unrestricted users (everyone until an owner sets a list) are unchanged.
- **Left on purpose:** a sire or dam from another farm. Ask if you want it limited.
- **Tests:** `AgFarmAccessBodyIdsWiringTest` (2, source-wiring style). Deleting the check, and moving it after the move, each failed it. The coverage, rules, guard and split tests still pass.
- **Not run:** Maven, the service in a running server, a real restricted-user transfer. Not looked at: Fuel and Fleet ids.

## 0807: reminders respect farm access

The overdue and due-date reminders for a farm went to its manager or the tenant admins whoever they were limited to. A person limited to other farms is now left out of a farm's reminders.

- **Order:** the manager is checked first; if they are barred from their own farm, the admins step in (also checked). If nobody qualifies, nobody is told.
- **Unchanged:** people with no farm list (everyone until an owner sets one), and recipients with no user behind them.
- **Code:** a pure rule `AgFarmAccessRules.thoseWhoMayUse`; `AgFarmAccessService.scopeOf(tenantId, userId)` for background jobs (they run without a signed-in user); `AgReminderSupport.recipientsFor` uses them. One extra lookup per recipient per reminder.
- **Tests:** 1 rule test and 1 wiring test. Keeping everyone, and skipping the manager check, each failed one. The other Agriculture rule and wiring tests still pass.
- **Not run:** Maven, a real sweep against a database.

## 0808: farm access, exports and imports read (docs only)

Read every register, export, evidence download, audit list and import route against the farm-access rules. All name their farm or record in the URL or look up only on the URL's farm, so none needed a change. Written into `AGRICULTURE-FARM-ACCESS-AUDIT-2026-12-17.md`. No code, no tests run, nothing to apply but the docs. What farm access does not yet cover: production-unit scope inside a farm (a decision, not a gap in the checks).

## 0811: HandyFarm, treatment and scouting can be entered offline

App only (`HandyFlow-Apps/handyfarm-offline-increment/handyfarm`, Expo 52). No server change. Approved by the owner on 2026-12-17.

- **What now queues:** a treatment or health event for an animal or a group, and a scouting note for a crop cycle (as animal and group weights already did). Each is sent with an `Idempotency-Key` made before the first try, so a try that reached the server but lost its reply is not recorded twice. The server's key filter covers every POST that carries the header, so no server change was needed.
- **What the person sees:** "Saved on device", with the same wording style as weights. The treatment message adds that the farm does not know about it yet: its withdrawal period will not show on the animal or group, so do not sell or move it on the strength of the record being clear.
- **A refusal on replay** (animal sold, cycle closed, date rule) goes to the "Not sent" screen (0805); nothing is lost or dropped silently.
- **Still online-only, on purpose:** mortality, input applied, harvest, creates and stage changes. A test lists exactly which writes queue (weights, treatments, scouting) and fails if another is added.
- **Tests:** `offlineRecords.test.ts` (10): queued with the right address, body, label and key; a refusal is not queued; synced when there is signal; the warning wording. App total 33 pass; `tsc` clean. Putting scouting back to online-only, queueing a mortality write, and removing the warning each failed a test.
- **Not run:** a phone or emulator, a real offline replay against a server, the screens rendering. The "Not sent" list shows the label with the record's id (for example "Treatment — animal ...") because the app has no animal name at that point; a friendlier label is a later change.
- **Worth knowing:** while a treatment waits, the server's withdrawal checks (a sale, a movement) cannot see it. That is why the message says so.

## 0812: HandyFarm, "Not sent" and queued records name the animal, group or crop cycle

App only. A queued weight, treatment or scouting note was labelled with the record's id ("Treatment — animal 3f2a..."), so the "Not sent" screen (0805) was hard to read. The screens now pass the tag, batch or cycle name the person was looking at, and the label reads "Treatment — animal AN-001". With no name it falls back to the id, so it is never empty.

- **Code:** one pure helper `queueLabel` builds every queue label; the three API calls and the hooks take an optional name; the three screens pass it.
- **Tests:** 4 new (37 in all, pass; `tsc` clean): the labels, the id fallback, what a queued record carries, and that each screen and hook passes the name on. Another record kind added to the queue without the helper, a different kind slipped in, and the name dropped in a hook each failed a test.
- **Already-queued records** (written by 0811 or earlier, with the id label) keep it until sent.
- **Not run:** a phone or emulator.

## 1034: job cards (server and web)

First item of the attached module plan (B1) that was not already in the code. Design, rights, routes and what is left out: `AGRICULTURE-JOB-CARDS-2026-12-26.md`.

- **What it is:** farm work given to a worker, with a checklist, hours and photos, handed in, and approved by a supervisor. Open, given out, in progress, handed in, approved (locked) or cancelled; a handed-in card can be sent back with a reason.
- **New rights, granted to nobody:** `AGRICULTURE_TASK_EXECUTE` (a worker sees only the cards given to them) and `AGRICULTURE_TASK_MANAGE` (a supervisor). Two role starting points added. No role gains or loses anything on the day V1514 runs.
- **Approval:** the person who did the work cannot approve it, through the platform's separation-of-duties check.
- **Farm access:** job card URLs are placed by `AgFarmRouteRules` (new `JOB_CARD` record kind), found by `AgFarmResolver`; a person limited to certain farms sees only those farms' cards and cannot give a card to someone not allowed on its farm.
- **Pinned counts moved on purpose:** 196 to 214 routes (A 41, B 8, C 146, D 19; FARM 49, SUMMARY 4; no-id routes 19). `AgricultureFarmRouteCoverageTest`, `AgricultureFarmRouteAuditTest` and the role template test were updated.
- **Web:** a "Job cards" section (shown only to people holding either right) with list, create, checklist, hours, photos and approve / send back / cancel.
- **Tests:** server `AgJobCardRulesTest` (10), `AgJobCardTest` (10), `AgJobCardWiringTest` (10), a job card case in `AgFarmRouteRulesTest`; web `agJobCards.logic.test.ts` (14) and `AgJobCardsTab.test.tsx` (9). Deliberate breaks: 36 of 36 server and 15 of 15 web caught.
- **Not run:** Maven, Spring, Hibernate (entities, the list query, the service against a database), a request through the real security chain, a browser, a phone. V1514 was run twice on a scratch Postgres (second run changes nothing; the CHECK limits were tested); the SQL strings in the service were checked against the real schema.
- **Not done:** crews, recurring cards, phone app screens and offline queueing, overdue reminders, any link to payroll or labour costing.

## 1035: season budgets (server and web)

Item B9 of the attached module plan. Design, rights, routes and limits: `AGRICULTURE-BUDGETS-2026-12-26.md`.

- **What it is:** a budget for one season of a farm, with amounts per enterprise and category (revenue; feed, health, seed and inputs; labour; equipment; fuel; other direct costs), shown beside the actuals. Draft, approved (locked) or replaced; revising makes a new draft.
- **New right, granted to nobody:** `AGRICULTURE_BUDGET_MANAGE`, and one role starting point ("Season budget planner"). Seeing a budget needs `AGRICULTURE_FINANCE` and `INVOICE_READ`, like Profitability.
- **Actuals are the Profitability report of the season**, grouped by the enterprise on each crop cycle, computed each time and never stored. Livestock is not tied to a season, so it is not in a season budget.
- **Approval:** the person who last wrote the lines cannot approve them (separation-of-duties check).
- **Farm access:** budget URLs are placed by `AgFarmRouteRules` (new `BUDGET` record kind) and found by `AgFarmResolver` (now built with `Map.ofEntries`, since it passed ten entries).
- **Pinned counts moved on purpose:** 214 to 221 routes (A 43, B 8, C 151, D 19; FARM 51). `AgricultureFarmRouteCoverageTest`, `AgricultureFarmRouteAuditTest` and the role template test were updated.
- **Web:** a "Budgets" section with the list, a new-budget form, an editable draft table (budget, actual, difference, percent used, state in words) and approve / revise / delete.
- **Tests:** server `AgBudgetRulesTest` (9), `AgBudgetCompareTest` (7), `AgBudgetTest` (5), `AgBudgetWiringTest` (9); web `agBudgets.logic.test.ts` (11) and `AgBudgetsTab.test.tsx` (10). Deliberate breaks: 47 of 47 server and 17 of 17 web caught.
- **Not run:** Maven, Spring, Hibernate (entities, the repository queries, the service against a database), a request through the real security chain, a browser. V1515 was run twice on a scratch Postgres (second run changes nothing; all CHECK limits and the one-draft / one-approved indexes were tried and refused bad rows).

## 1036: livestock (date-range) budgets (server and web)

Livestock is not tied to a season, so season budgets (1035) could not hold it. Design and limits: `AGRICULTURE-BUDGETS-2026-12-26.md`, section "Period budgets".

- **What it is:** a budget for a date range the owner picks (up to 731 days), with the same lines (enterprise and category), states, approval and right as a season budget. The create route takes a season or the two dates.
- **Actuals, dated inside the range:** feed and health costs of animals and groups; an animal's purchase price when bought in the range (not breeding stock); cost-ledger entries and sales aimed at an animal, group or enterprise. Crop cycle rows are left out and counted, so nothing is in both a season and a period budget.
- **Migration V1516:** `kind`, `period_start`, `period_end` on `ag_budgets`, `season_id` made optional, a CHECK tying them together, and one-draft / one-approved indexes per farm and range. Grants nothing; no new permission.
- **New dated queries:** feed, health, cost-ledger and sales allocations between two dates (all tenant-scoped).
- **Web:** the new-budget form asks "a season (crops)" or "a date range (livestock)"; the list shows what each budget covers.
- **Tests:** server `AgPeriodActualsTest` (7), `AgPeriodBudgetWiringTest` (5), new cases in `AgBudgetRulesTest` and `AgBudgetTest`; web: new cases in `agBudgets.logic.test.ts` and `AgBudgetsTab.test.tsx`. Deliberate breaks: 35 of 37 server breaks caught, the other 2 change nothing (a duplicated check, and a condition added that is always true); 7 of 7 web caught.
- **Not run:** Maven, Spring, Hibernate (including the five new JPQL queries, which could not be run here), the real security chain, a browser. V1516 was run twice on a scratch Postgres and its CHECK and indexes refused the bad rows tried.


## 1037: print and export a budget (web only)

- **Added:** "Print / PDF" and "Export CSV" on an open budget (`agBudgets.export.ts`). Carries approval details, per-enterprise and total lines, both sets of notes and the gross-only warning. Words, not colour, for over budget and below plan. Typed values escaped (print) and formula-guarded (CSV).
- **No server change, no new route or right.** Last saved lines are what print; the screen says so while editing.
- **Ran:** export tests 11, budget tab tests 13; 13 of 13 web mutations caught (after adding an escape test for the notes).
- **Not run:** a real browser print / PDF save.

## 1038: fields and camps on a map (server and web)

- **Added:** outlines for production areas. `V1517` (`ag_area_outlines`, empty, no permission), `AgOutlineRules`, `AgAreaOutline`, `AgAreaOutlineService`, 3 routes, and a "Map" on the Areas tab (draw, drag, redraw, remove).
- **Typed size never changed;** the mapped area is shown beside it. No gap limit.
- **Pinned route counts moved on purpose:** 221 to 224 (FARM 52, RECORD 143; A 44, C 153).
- See `AGRICULTURE-AREA-OUTLINES-2026-12-26.md`.
- **Ran:** outline rules 8, entity 3, wiring 6, route-count replica 224; 44 of 45 server breaks caught (the one left is a harmless duplicate filter); V1517 applied twice on a scratch Postgres, with the checks, foreign key and one-per-area index tried; web 16 new tests, 10 of 10 breaks caught; type-check 38 (same as before, none in these files); Agriculture and navigation web tests 368 pass.
- **Not run:** Maven, the JPA queries, the real security chain, and a browser with a real map.

## 1039: farm boundary on the map (server and web)

- **Added:** the outline of a whole farm. `V1518` (`ag_farm_boundaries`, empty, no permission), `AgFarmBoundary`, `AgFarmBoundaryService`, 3 routes (`/farms/{farmId}/boundary`), and "Whole farm boundary" on the same map.
- **Farm's typed total hectares never changed;** shown beside the mapped area. Fields are not checked against the boundary.
- **Pinned route counts moved on purpose:** 224 to 227 (FARM 55; A 47).
- **Ran:** entity 3, wiring 8, route-count replica 227; all 19 server breaks caught (after one pin added); V1518 applied twice on a scratch Postgres, with the checks, foreign key and one-per-farm index tried; web 20 tests across outline files, 14 of 15 web breaks caught (the one left is a hidden menu option, which the test browser cannot see); type-check 38 (same as before); Agriculture and navigation web tests 373 pass.
- **Not run:** Maven, the JPA queries, the real security chain, and a browser with a real map.

## 1040: look pass, round one (web only)

Reviewed from real screenshots of the screens in light, dark and phone width (a scratch harness with made-up data, not part of the app). Same layout, cleaner look. No server change, no behaviour change.

- **Budgets:** status is a coloured chip with the word (Draft, Approved, Replaced) in the list and on an open budget; the first column of every table is headed "Category"; enterprise names are real headings; a summary strip at the top of an open budget shows the whole budget's direct costs and gross margin against budget, with the difference in words (red only in the bad direction).
- **All Agriculture tables on a phone:** dates and amounts stay on one line (the table scrolls sideways) instead of breaking at the hyphen; the name column still wraps.
- **Checked and left as is:** job cards list and production areas in light and dark (already consistent).
- **Ran:** budget tab tests 17 (4 new); 13 deliberate breaks, 2 missed at first, all caught after adding Tile tests; Agriculture and navigation web tests 377 pass; type-check at the usual 38.
- **Not looked at yet:** the dashboard, crop, livestock, finance and registers screens, and the other modules.

## 1041: look pass, round two (web only)

Same method as 1040 (screenshots of the dashboard, farm, crops, animals and stock screens with made-up data; nothing of the harness is committed). Same layout, no behaviour change.

- **Farm tab bar:** a stray vertical scroll arrow and a thick bar showed under the tabs when they were wider than the screen; the bar now scrolls sideways only, with a slim scrollbar.
- **Phone:** rows of headline figures (dashboard, crops) show two to a line instead of one tall column of cards.
- **Stock list:** an item below its reorder level now says "Low stock" in words on its own row (before, only the icon colour changed).
- **Crops:** the status legend beside the figures no longer wraps its count onto a separate line.
- **Checked and left as is:** dashboard on desktop, farms list, animals, stock list layout.
- **Ran:** 4 new tests (AgLooks.test.tsx); 6 of 6 deliberate breaks caught; Agriculture web tests 334 pass; tsc compared with the baseline of 38.
- **Not looked at yet:** groups, sales, cost ledger, profitability, and the other modules. The crop legend wrap is checked by eye only.
