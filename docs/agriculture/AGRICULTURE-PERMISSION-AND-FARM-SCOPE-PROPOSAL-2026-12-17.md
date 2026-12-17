# Agriculture: permission split and farm access (PROPOSAL, nothing built)

Status: APPROVED 2026-12-17 (permission split as written, AGRICULTURE_CAPTURE added, farm access with a web panel). Part A server BUILT in patch 0788; the rest is not built. Same method as Security 0782: behaviour-preserving on day one, exact route table, test that pins it. Based on the route scan of 193 routes (patch 0785).

## Part A. Splitting the permissions

Today: READ 71, MANAGE 92, FINANCE 20, ADMIN 10. Anyone with MANAGE can change livestock, crops, farm set-up, stock and compliance alike.

Proposed: keep READ, FINANCE (reads) and ADMIN (deletes) as they are. Replace MANAGE on the 91 change routes with seven narrower permissions, and split FINANCE changes into two. (I did not have the plan document in front of me when writing this, so this is my own grouping by controller, not the plan's list of 17. Say if you want the plan's list instead.)

| New permission | Routes | Controllers |
|---|---|---|
| AGRICULTURE_LIVESTOCK_MANAGE | 38 | animals, groups, tags, animal import |
| AGRICULTURE_CROP_MANAGE | 21 | crop cycles, seasons |
| AGRICULTURE_FARM_SETUP_MANAGE | 22 | farms, production areas, enterprises, species, crop types |
| AGRICULTURE_INVENTORY_MANAGE | 9 | inventory items, stock import, suppliers |
| AGRICULTURE_COMPLIANCE_MANAGE | 1 | compliance |
| AGRICULTURE_COST_MANAGE | 6 | cost entries, labour, equipment and fuel |
| AGRICULTURE_SALES_MANAGE | 2 | sales |
| unchanged | 71 read, 12 finance read, 10 admin, 1 supplier read (MANAGE) | |

Total 38+21+22+9+1+6+2 = 99 changed routes (91 from MANAGE, 8 from FINANCE) plus 94 unchanged = 193.

Day one, nothing changes for anyone: the migration gives each new permission to every role that holds the old one (MANAGE holders get the seven MANAGE-derived; FINANCE holders get COST and SALES). Tenants whose roles gained something get a token-version bump so the new permissions appear at next sign-in (same as 0782).

Then: role templates (Farm Manager, Livestock Officer, Crop Officer, Stock Controller, Bookkeeper, Field Worker read plus capture), conflict pairs (for example cost entry and sales on the same person is flagged), API-key access updated, web buttons follow the split, and a test that pins the exact route table.

Decided A1 (add AGRICULTURE_CAPTURE, option 1; 17 routes). Original question: Field Worker capture. Field workers need to record weights, health events and scouting in the app but not edit farm set-up. The weight and health routes sit inside LIVESTOCK_MANAGE. Option 1 (recommended): add a small AGRICULTURE_CAPTURE permission for a short list of capture routes (weights, health events, scouting, movements) that LIVESTOCK_MANAGE and CROP_MANAGE also include. Option 2: no capture permission yet; field workers get LIVESTOCK_MANAGE.

## Part B. Farm access (who can see which farm)

Today any user with an Agriculture permission can reach every farm of the tenant. Tenant isolation is solid; per-farm isolation does not exist.

Proposal:
- New table `ag_farm_access (tenant_id, user_id, farm_id)`, with a flag on the tenant or user "all farms" so existing users keep working.
- Default for every existing user: all farms (no behaviour change). A user only becomes restricted when an owner sets a farm list for them.
- Enforced in the services (not only the controllers), in one place: a helper that answers "may this user use farm X" and "which farms may this user see". Routes with a `farmId` (or an id that belongs to a farm) check it; lists filter by it; tenant-wide lists (species, crop types) are untouched.
- A restricted user asking for another farm's record gets 404 (not 403), so ids do not leak.
- Not covered in this step: scheduled jobs and notifications (they run tenant-wide today), reports across farms (shown only for the user's farms once the helper exists).
- Test: for every route that takes a farm or a farm-owned id, a restricted user is refused; an unrestricted user is unchanged.

Decided B1 (option 1, web panel). Original question: where the access list is edited. Option 1 (recommended): a small "Farm access" panel on the farm page in the web portal, owners only (AGRICULTURE_ADMIN). Option 2: later, with HR.

## Suggested order
1. 0787: Part A, server (migration, 99 routes, templates, API keys, pinned test).
2. 0788: Part A, web buttons.
3. 0789: Part B, server (table, helper, enforcement, test).
4. 0790: Part B, web panel and app handling of a refused farm.

## Not in scope here
Re-scaffolding the app on the newer SDK (G1), the Field Worker task model, basic purchasing, entitlement packaging.

## Honest limits
Nothing here is compiled or run in Maven until the owner runs it, as with every server patch. Part B touches many services; the 0789 audit step will list exactly which ones before any change.
