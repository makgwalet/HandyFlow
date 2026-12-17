# Security module: P0 verification, 17 Dec 2026

Static review of the code. **Nothing was compiled or run** (no Spring, JUnit or Mockito here), so every statement below is "the code says", not "it was seen to work". The owner's Maven run and a device pilot are still needed.

## What was checked

All 393 routes in `security/api` were listed with the permission each asks for. The guard filter, the company-token filter, the guard session service and every `findById` in the Security services were read.

| Check | Finding |
|---|---|
| **SEC-05** routes with no permission rule | Before: 13 (the plan says 22 once). After 0781: **4**, each named and reasoned in `SecurityRouteAuthorisationTest`: guard login, device activation, the camera webhook (own secret, constant-time compare) and the client portal link (random expiring token). A new route without `@PreAuthorize` now fails that test. |
| **SEC-02** shared device identity | **Fixed in code, earlier.** The guard is the token's subject, never the request body; PIN-verified is set by the server; the geofence is computed on the server; `assertSessionOwnedBy` and `assertCustodyOwnedBy` hide another guard's session. Swap accept needs the proposed guard. Not re-run on a device. |
| **PLT-01** typed tokens | **Gap found and closed in 0781.** The guard filter refuses a company token, but the company filter accepted a guard token on company routes. It carries no permissions, but a route that asks only for "signed in" would have let a guard in. The company filter now ignores any token whose role is GUARD. |
| **SEC-03** cross-tenant write | **One real hole found and closed in 0781.** `addCheckpointToRoute` looked the route up by id alone, and the site-scope check returns early for a user with the whole company in scope. So a manager of company A could add checkpoints to company B's route. Route and checkpoint are now both checked against the caller's company. The other `findById` calls read ids already taken from a checked parent, or are the camera webhook (secret checked first). |
| Guard routes with no explicit authority | 9 routes (sessions, change PIN, logout) relied on the guard filter alone. They now also ask for `SECURITY_GUARD` (the guard token already carries it, so nothing changes for the app). |
| **SEC-01, SEC-04** | The plan does not say what these were. Not identified, so **not verified**. |

## Not verified

- Every route that takes an id was not read for tenant checks. Only the `findById` calls in the services and the guard routes with path ids were.
- Repository queries written as JPQL or native SQL were not audited for a missing tenant condition.
- The 22 endpoints the October audit named were not available to compare against.
- Nothing was run: filters, the new tests and the existing 1,251 tests all need your Maven run.

## Routes by permission today (13 coarse permissions, 393 routes)

- 151 × SECURITY_MANAGE
- 97 × SECURITY_READ
- 47 × VIP_DETAIL_ACCESS
- 34 × SECURITY_GUARD
- 25 × SECURITY_ADMIN
- 13 × NONE
- 6 × SECURITY_PAYROLL_READ
- 4 × hasAnyAuthority('SECURITY_GUARD','SECURITY_MANAGE
- 4 × SECURITY_INTEGRATIONS_MANAGE
- 2 × SECURITY_ARMOURY_ISSUE
- 2 × SECURITY_PAYROLL_MANAGE
- 1 × SECURITY_MANAGE and hasAnyAuthority('HR_MANAGE','USER_UPDATE
- 1 × SECURITY_MANAGE or SECURITY_GUARD_BANKING_MANAGE
- 1 × SECURITY_GUARD_BANKING_MANAGE
- 1 × SECURITY_SCREENING_DECIDE
- 1 × SECURITY_PAYROLL_APPROVE
- 1 × SECURITY_PAYROLL_PAY
- 1 × hasAnyAuthority('SECURITY_ADMIN','SECURITY_INTEGRATIONS_MANAGE
- 1 × SECURITY_READ or SECURITY_MANAGE

The permission split (target of 18) is the next step and needs your approval of the map before it is written.
