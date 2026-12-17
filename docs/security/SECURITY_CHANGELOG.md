# Security module changelog (patches)

## 0781: P0 verification, typed tokens, cross-tenant checkpoint write

- **PLT-01:** the company-token filter now ignores a guard session token (`TokenKinds`, `JwtService.mayActAsTenantUser`). Guard routes are unaffected (they use the guard filter, and `JwtAuthFilter` already skipped them).
- **SEC-03:** `PatrolRoundService.addCheckpointToRoute` takes the company and refuses a route or checkpoint of another company as "not found". The controller passes the caller's company. Behaviour for the caller's own data is unchanged.
- **SEC-05:** nine guard-app routes also ask for `SECURITY_GUARD` (the guard token carries it). `SecurityRouteAuthorisationTest` fails if a Security route is added with no permission rule, except four named and reasoned (login, device activation, camera webhook, client portal link).
- **Tests added (unrun here):** `TokenKindsTest`, `JwtServiceTest` (guard token), `PatrolRoundServiceTest` (three cases), `SecurityRouteAuthorisationTest`. **Ran for real here:** the route scanner (found 4 open routes after the change, 13 before for the same logic) and the token rule.
- **Report:** `SECURITY-P0-VERIFICATION-2026-12-17.md` (what was checked, what was not).
- **Not done:** permission split, offline queue encryption on the device, guard app device pilot, API keys to the platform.
