# Agriculture P0 verification (17 Dec 2026)

What was read, what was found, what is still a gap. Nothing here is a claim of production readiness. Maven was not run; the three new checks were run through a stand-in test harness (see the last section).

## Server module (`platform/.../agriculture`)

| Question | Finding | Evidence |
|---|---|---|
| Does every route ask for a permission? | **Yes.** 193 routes, each with `@PreAuthorize` naming an `AGRICULTURE_*` permission (MANAGE 92 (one combined with SCM_READ), READ 71, ADMIN 10, FINANCE 20 (11 of them combined with INVOICE, FLEET, FUEL or SCM reads)). | `AgriculturePermissionAndTenantGuardTest` now fails if one is added without |
| Can a read-only user change anything? | **No.** Every POST/PUT/PATCH/DELETE asks for MANAGE, FINANCE or ADMIN. Four GET routes ask for FINANCE (cost entries, totals, finance settings, uncosted labour), which is right. | same test |
| Is data tenant-isolated in the repositories? | **Yes.** All 141 explicit queries name the tenant (none native), and every derived `find/exists/count/delete` method takes a tenant. Only two `findById` calls exist, both on the species reference table from an already tenant-scoped animal. | same test |
| Is there protection against a repeated write (offline retry)? | **The server has it; Agriculture's app does not use it.** The platform `IdempotencyKeyFilter` replays the first response for a repeated `Idempotency-Key` header on any POST/PUT/PATCH (per company and path, kept 48 hours, server errors release the key). The Agriculture module itself has no client reference, and the mobile app sends no header. See the app section. | `config/IdempotencyKeyFilter`, `shared/IdempotencyKeyService`, grep of the module |
| Can a user be limited to some farms? | **No (gap G4 confirmed).** No user-to-farm scope exists in the module (no reference to any scope, farm access or site-scope type). Any user with `AGRICULTURE_READ` sees every farm of the company. | grep of the module |
| Granular permissions? | **No (gap G6 confirmed).** Four coarse ones. A worker who may record a weight can also delete a farm's records, change cost entries' non-finance data, and so on, because `AGRICULTURE_MANAGE` covers 91 routes. | route table |

## HandyFarm app (`HandyFlow-Apps/handyfarm-offline-increment/handyfarm`)

Read: the offline queue, the API client, the weight-recording flow and the offline design note. Found:

1. **No idempotency key.** A weight posted on a slow connection can reach the server, the reply be lost (a timeout counts as "no response"), and the app then queues and replays it: **two weight records**.
2. **The "will sync automatically" message is not true.** Nothing starts a sync except tapping the sync bar on the Home screen. There is no sync on opening the app, on coming back online, or on a timer.
3. **Two syncs can run at once** (a double tap, or a second screen), replaying the same rows twice.
4. **A lost signal marks the row FAILED** (it only means "still offline"), and every FAILED row is replayed again on the next sync forever, including ones the server refused for good.
5. **Only two flows use the queue** (weight for an animal, weight for a group). Treatment, mortality, planting, inputs, scouting and harvest need a connection and say so; nothing is saved when offline.
6. **No tests, no `eas.json`, no app identifiers, Expo SDK 52** (the Fuel and Guard apps are on SDK 58 / RN 0.88). Whether to re-scaffold or upgrade in place is still an open owner decision (gap G1).

## What is not verified
Not every id-taking route was read for ownership checks of ids that arrive in a request body (for example a `productionAreaId` on an animal; `AgReferenceChecker` and `AgTargetOwnership` exist for this and were not read in full). The Agriculture web screens, the scheduled jobs, evidence upload and the cross-module facades (HR, Fleet, Fuel, Invoicing, Supplier) were not read. The October audit's own list was not available.

## How the new checks were run
`AgriculturePermissionAndTenantGuardTest` reads source files. It was compiled and run against stand-in test libraries (JUnit and AssertJ are not available in this workspace): 3 of 3 pass, and two deliberate breaks (a create route set to READ; a query with the tenant removed) each failed the right test. Maven has not been run.


## Update, patch 0786

The app queue gaps listed above (no key, concurrent syncs, lost signal counted as failure, refused writes retried forever, "will sync automatically" untrue, manual sync only) are fixed in patch 0786. See `AGRICULTURE_CHANGELOG.md`. Still open: only two flows are queued; no per-user farm scope; only four coarse permissions.
