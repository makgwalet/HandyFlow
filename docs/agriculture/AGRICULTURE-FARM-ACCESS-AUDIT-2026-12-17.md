# Agriculture farm access: audit of what must be checked (2026-12-17)

Part B of `AGRICULTURE-PERMISSION-AND-FARM-SCOPE-PROPOSAL-2026-12-17.md` (approved). This is the audit step: how every route names the farm it touches, which records can only be traced to a farm in two steps, and what needs your decision. Nothing about access changes in this patch. Pinned by `AgricultureFarmRouteAuditTest`.

## How the 193 routes name their farm

| Kind | Routes | Meaning | How the check finds the farm |
|---|---|---|---|
| A | 39 | `/farms/{farmId}/...` | the path variable |
| B | 8 | `/farms/{id}/...` | the path variable |
| C | 131 | the id of a record that belongs to a farm (`/animals/{id}`, `/crop-cycles/{id}`, ...) | look the record up |
| D | 15 | no id at all | decided per route (below) |

### Kind C: what each id resolves through
- **Directly (the table has `farm_id`):** animals, groups, crop cycles, seasons, enterprises, production areas, inventory items, movement records, sales allocations, cost entries (reverse by `allocationGroupId` goes through `ag_cost_entries.farm_id`). About 100 of the 131 routes.
- **In two steps (no `farm_id` of their own):** health events and breeding records (through `animal_id` or `group_id`, exactly one is set); scouting records, input applications and harvest records (through the crop cycle); weight, feed and mortality records (through the animal or group).
- **Evidence (animal, group, crop cycle):** the detach routes take an evidence id. Where evidence is stored is not in the Agriculture tables; the enforcement patch must resolve it through its owner and I have not yet read that code. Resolved in 0792 through the evidence table's owner (`related_entity_type`, `related_entity_id`).
- **Not farm-owned, exempt:** species (5 routes) and crop types (5), the tenant's shared catalogues.
- **Audit by type (`/audit/{type}`, 2):** the farm comes from a query parameter; resolved in 0792 (one id, or the `ids` list, each checked).

### Kind D, one decision each
| Route | Proposal |
|---|---|
| species list and create, defaults; crop types list, create, defaults | tenant-wide, unchanged |
| finance settings (get, update); equipment list (Fleet); suppliers picker | tenant-wide, unchanged |
| `GET /farms` | filtered to the user's farms |
| `POST /farms` | see decision 1 |
| dashboard, trends, profitability overview | cross-farm summaries; see decision 2 |

## Rules the enforcement will follow
- **Fail closed:** a restricted user on a route the check cannot classify is refused (404). A test pins that every route is classified, so a new route cannot slip through.
- **404, not 403,** for another farm's record, so ids do not leak.
- **Unrestricted is the default:** a user with no farm list set sees every farm, exactly as now.
- **A user's restriction is stored, not guessed:** one row says "restricted", and the farms they may use are listed separately, so "restricted to none" is possible and an empty list never silently means "all".
- Tenant isolation is unchanged and still applies first.

## Ids in request bodies (checked in 0806)

The guard reads the URL only, so a farm or record named only in a request body is the service's job. Checked by reading each one:

- **Create animal, group, crop cycle:** the controller refuses a body `farmId` that differs from the URL's, so the URL check covers it.
- **Production area, enterprise, season, parents' area (create and move):** checked to be on the same farm (`checkPlacement`, `requireUsableArea`).
- **Feed and seed stock:** the stock item must be on the target's farm (`requireStockItem`; seed is checked in `issueSeed`).
- **Costs and sales targets:** `AgTargetOwnership.requireOnFarm`.
- **Labour work items:** must belong to a crop cycle of the URL's farm.
- **Farm transfer (`toFarmId`): was NOT checked.** A user limited to certain farms could send an animal or group into a farm outside their list. Fixed in 0806: it answers as a missing farm, like every other farm outside the list. Unrestricted users are unchanged.
- **Left as is, on purpose:** a sire or dam (and a breeding sire) may be another farm's animal; this only links a parent and reveals nothing. Say if you want it limited to the same farm.
- **Not looked at:** fuel dispatch and equipment ids belong to the Fuel and Fleet modules; they are tenant-checked there, not farm-checked.

## Exports, registers and imports (checked in 0808, no change)

- **Registers** (herd, treatments, sprays), the calendar, suggestions, labour and purchases name the farm in the URL, so the guard covers them.
- **Evidence downloads** (`.../evidence/{id}/download`) are placed by the evidence's owner (animal, group or crop cycle), so a user cannot fetch another farm's file by id.
- **Audit lists** check every id in `?ids=` (up to 200).
- **Animal and stock imports** take the farm from the URL and look up areas, tags and stock only on that farm (the species list is the shared catalogue).
- There is no tenant-wide export route. A new one that the rules cannot place is refused for a restricted user and fails the coverage test.
- Not run: any of these against a real database or file.

## Reminders (0807)

The reminder sweeps (overdue health events, breeding, crop dates) send to the farm's manager, or to the tenant admins when the farm has no reachable manager. A person limited to other farms is now left out of a farm's reminders. The manager is checked first, so a manager barred from their own farm hands over to the admins (also checked). If nobody qualifies, nobody is told, as when a tenant has no admins today. Unrestricted people, and recipients with no user behind them, are unchanged. Not covered: the dashboard's own lists are already filtered (0793); push notifications sent by other modules are theirs.

## Not covered
Reminders are covered from 0807 (see above). Exports and imports were read in 0808 and need no change (see above). The HandyFarm app's farm list (it will simply receive fewer farms), and per-user scope inside a farm (production units).

## Decisions (answered 2026-12-17)
1. Only unrestricted users may create a farm. 2. A restricted user sees only their farms' figures on the three summaries.

## Original questions
1. **Who may create a farm?** (a) Only unrestricted users (recommended: farms are an owner act). (b) A restricted user may create one and is given access to it.
2. **Dashboard, trends and profitability overview for a restricted user.** (a) Show only their farms' figures (recommended; needs a change in three services). (b) Refuse these three routes for restricted users, they use the per-farm screens instead (smaller change).

## Plan
- **0791 (built):** tables (`ag_farm_scope`, `ag_farm_access`), the access service, unit tests. Nothing enforced.
- **0792 (built):** enforcement for kinds A, B, C and `GET /farms`, with the route-classification test and a restricted-user test per kind.
- **0793 (built):** the three summaries (decision 2): the dashboard, trends and profitability overview sum only the farms a restricted user may use. The evidence and audit routes were already done in 0792.
- **0794 (built):** the server endpoint owners use to set a user's farm list (`/farm-access`, `AGRICULTURE_ADMIN`).
- **0795 (built):** an "Access" tab on the farm page, for owners only, that calls it.
- **0796 (built):** the HandyFarm app saying the right thing when a farm or record is refused.
