# Module access: how it works and how to switch it on

Written 26 December 2026. Closes C9.

## How access is decided
1. `EntitlementReader` reads the company's `subscriptions` row, its `tenant_modules` rows, its tier (`tenant_module_subscriptions`) and the catalogue price. Nothing else gives access: plan features, `plan_modules`, the unlimited plan and `module_subscriptions` are no longer read (`EntitlementWritersTest` checks this).
2. `EntitlementCalculator` turns them into one `EntitlementSnapshot`: state, modules, tier, limits, version.
3. `AccessRules` answers one request from the snapshot. `FeatureGuard`, `Modules`, `TokenPermissions`, `UsageService` and `GET /api/v1/me/access` all use it.

The answer is cached for 60 seconds per company and cleared when something changes. A change made with SQL, or on a second server, shows within 60 seconds. If the read fails, the account and module rows are read again; if that fails, the request fails.

| State | When | View | Change | Payments, credit notes, safety records | Export |
|---|---|---|---|---|---|
| TRIAL, ACTIVE, CHANGE_SCHEDULED | | yes | yes | yes | yes |
| PAST_DUE | days 0 to 7 after a failed payment | yes | yes | yes | yes |
| CANCELLING | cancelled, paid time left | yes | yes | yes | yes |
| READ_ONLY | the next 30 days; also 30 days after a cancellation or an unpaid trial | yes | 402 `SUBSCRIPTION_READ_ONLY` | yes | yes |
| RESTRICTED | after that; also a company suspended by staff | 402 `SUBSCRIPTION_RESTRICTED` | 402 | 402 | yes |
| CLOSED | company closed | 402 | 402 | 402 | 402 |

Signing in, security settings and billing are not modules and are never refused. The changes allowed while read-only are in one place, `ReadOnlyAllowList`. A new endpoint is refused in read-only mode until it is added there.

## What this deployment changes for customers
Nothing is taken away. V1523 writes access that came only from an old source into `tenant_modules` as **LEGACY**: not invoiced, and ended one at a time: `POST /api/v1/admin/tenants/{slug}/modules/{moduleKey}/deactivate` (the staff portal has no button for this yet). To list them:

```sql
SELECT t.slug, tm.module_key, tm.status, tm.legacy_source FROM tenant_modules tm JOIN tenants t ON t.id = tm.tenant_id WHERE tm.legacy_access ORDER BY 1, 2;
```

Three things do change from now on:
- **New Essential companies** no longer get Bookings, Events and Expenses with the plan. They get the modules they choose.
- **Putting a company on Enterprise** no longer opens every module, and a module added to the catalogue later does not appear for existing Enterprise companies. Switch the modules on.
- When a company **cancels** a module that its old plan also included, the module ends. Before, it stayed open.

## What is switched off, and what to do before switching it on
Each needs the owner's approval. All are environment variables and need a restart. To undo one, remove it and restart.

| Switch | Effect | First |
|---|---|---|
| `ENTITLEMENT_ENFORCE_MODULES=hr,pos` | Refuses companies without those modules. It matters for accountant, accounting, contracting, desk, events, expenses, hr, marketing, pos, recruiter, supply_chain and tasks, plus the few unguarded endpoints of the others. | One week with no unexpected `ENTITLEMENT-REPORT` line for the module |
| `ENTITLEMENT_FREE_CORE_RULE=true` | CRM, Invoicing and Catalogue need an active priced module. A priced trial counts; R0 and LEGACY do not. | Section 3 of `10_ACCESS_SWITCH_REPORT.sql` |
| `ENTITLEMENT_STAGES=true` | The 7 + 30 day stages. Until then a suspended company is locked out of every module, as today. Affects modules that are only reported, too. | Section 4 of the same report |
| `ENTITLEMENT_TOKEN_ENFORCE=true` | Leaves the permissions of modules the company does not have out of the token. | `TOKEN-ENTITLEMENT-REPORT` lines |

**Check before deploying:** if `ENTITLEMENT_ENFORCE=true` is already set, it now covers every sellable module, because all of them have a path. Remove it and name the modules instead.

Projects, Auditor and AP have no catalogue row, so they stay reported only.

Known gap: marking an invoice paid restores a company that is PAST_DUE, not one the nightly job has already SUSPENDED. Staff must press Reactivate. Decide this before `ENTITLEMENT_STAGES`, because a company that pays on day 10 would otherwise stay read-only.
