# Platform API keys

Owner decision 0800 (23 Dec 2026): API keys are a first-class integration credential, never a user password and never a way to sign in as a person. Prefer short-lived OAuth client-credentials tokens where the integration supports them; keys are the controlled fallback.

## State after patch 1007 (part 2)

A key can now sign a request in, but **only when you switch it on** (`handyflow.api-keys.enabled`, off by default) **and only on routes you list for that key's integration** (empty by default). With the switch off, an `hfk_` token authenticates nothing anywhere. Part 1 notes follow, kept for the record.

## State after patch 0960 (part 1)

Built: storing, creating, approving, rotating, revoking and the history of keys, for one company at a time. **A key cannot yet be used to call anything.** The existing Security, telematics, CRM and camera keys are untouched and keep working as before.

| Rule from the decision | State |
|---|---|
| 1. Cryptographically random, secret shown once | Built: 256 random bits (`SecureRandom`), returned once by create and rotate, response not cached. |
| 2. Only a one-way hash stored; non-secret prefix for lookup | Built: SHA-256 of the whole key; the public 8-character id is stored for lookup. A fast hash is used because the secret is random, not chosen. |
| 3. Scoped to tenant, integration, environment, explicit permissions | Built: tenant, integration name, LIVE or TEST, and an explicit list of permission names that must exist. |
| 4. Expiry, rotation, revocation, last used, creator | Built. Last used is written by the request filter (at most once a minute per key) once keys are switched on (part 2). |
| 5. Administrator creates or rotates; separate approval for high-risk scopes | Built: right `PLATFORM_API_KEYS_MANAGE` (create, rotate, revoke, list) and `PLATFORM_API_KEYS_APPROVE`; V1486 gives both to company `ADMIN` roles only. A high-risk key (any sensitive or financial permission, or one whose name marks an administrator, payroll, payment, ledger, posting, user, role or settings right) must expire and stays PENDING_APPROVAL until someone other than its creator approves it; the table also refuses approval by the creator. A replacement made by rotation of a high-risk key is approved afresh. |
| 6. No wildcard permissions by default | Built: no wildcard, no default, at least one explicit permission, at most 50; a person cannot give a key a permission they do not hold themselves; a key can never hold the key-management rights. |
| 7. Rate limit, monitor, alert on abnormal use | **Not built** (needs the request filter and numbers you set). |
| 8. Redact secrets from logs, audit events, errors, support tools | Built for what exists: the secret is never logged or audited, and the create result's `toString` hides it. |
| 9. Last-used and access history without the secret | Built (part 2, V1502): every call with a known key is written to an append-only history (time, method, path without query string, outcome, caller address), shown by `GET /{id}/access`. Never the key. Retention is not set: ask the owner. |
| 10. Tenant isolation and normal permission checks on every request | Built (part 2): the request is the key's company only, carries only the key's permissions, and the endpoint's own `@PreAuthorize` still applies. |

## Endpoints (`/api/v1/platform/api-keys`)
`GET` list (no secrets), `GET /{id}/history`, `GET /{id}/access` (the last calls made with the key, newest first, up to 200), `POST` create, `POST /{id}/approve`, `POST /{id}/rotate` (optionally revoke the old key, with a reason), `POST /{id}/revoke`.

## The screen (patch 1010)
Settings, Company tab, "API keys for other systems" (only for people holding `PLATFORM_API_KEYS_MANAGE`): the list of keys (name, integration, environment, prefix id, permissions, expiry, last used, state), **Make a key**, **Replace**, **Revoke** (a reason is needed), **Approve** (only for `PLATFORM_API_KEYS_APPROVE`, only on a key waiting for a second person) and **History and use** (what happened to the key, and its recent calls with refused ones marked). The secret is shown once in its own window with "I have copied it" and is dropped from the screen when closed. The screen cannot see whether keys are switched on or which routes are registered: those are server settings. In the Make a key window the permissions are ticked from a searchable list of the ones you hold yourself (`GET /api/v1/platform/api-keys/permissions`, never a key-management right), sensitive ones marked; ticking one asks for an expiry and says the key will wait for a second person. If the list cannot be loaded, names can be typed instead. The server checks everything again.

## How a key is used (part 2)
- Header: `Authorization: Bearer hfk_...`. The `hfk_` prefix is its own, so a key is never mistaken for a user token. The older Security-module keys (`Authorization: ApiKey ...`) are untouched.
- Settings: `handyflow.api-keys.enabled` (env `API_KEYS_ENABLED`, default false), `handyflow.api-keys.environment` (env `API_KEYS_ENVIRONMENT`, default LIVE: a TEST key is refused by a LIVE server and the reverse), and `handyflow.api-keys.routes.<integration>`: the only endpoints that integration may call, each written `METHOD /api/v1/path`, with `*` for one path part and `**` as the last part for the rest. An integration with no routes calls nothing. A route that is malformed, too wide (`/api/v1/**`) or reaches a forbidden area is ignored.
- Order of checks: well-formed, key found, secret matches (constant time), ACTIVE and unexpired, right environment, hard limits, route registered, company standing. A key that is unknown, wrong, pending, revoked, expired or in the wrong environment gets the same answer ("Invalid or expired API key.").
- **Hard limits (your choice 25 Dec 2026), refused whatever permissions the key holds or routes list:** user-only areas (sign-in and tokens, admin, identity, users, roles, passwords, sessions, settings, the platform key endpoints themselves, portal and guard sign-ins); payments, payroll, posting, ledger, journals and bank; and anything outside the key's own registered routes (so a write outside its integration never gets in). Encoded characters, `..`, `//`, `;` and `\` in a path are refused outright.
- A key is not a person: it carries the company and its permissions, no user id. An endpoint that needs a logged-in person (it reads the user id) will fail for a key, which is intended. Check that each endpoint you register works without a user before listing it.
- Company standing follows the subscription: suspended = read only, cancelled = refused.
- If the access history cannot be written, the call is refused (503), not let through unrecorded.

## Not built, part 3 and later
- Rate limits and abnormal-use alerts (rule 7). Needs your numbers: calls per minute per key, what counts as abnormal, who is told.
- Stronger controls for payments, payroll, financial posting, user administration and security settings (today they are simply never reachable by a key). If you later want some reachable, they need an IP allow-list or short-lived tokens only.
- Retention of the access history (kept forever today; it is append-only so it cannot be pruned without a migration).
- Which routes each integration may call: yours to decide per integration.
- Moving the Security module's keys onto this service (the 2026-12-17 proposal, option B), which changes live credentials and needs its own plan.

## Checks run (0960)
`PlatformApiKeyRulesTest` (12); 21 of 24 deliberate breakages caught, the remaining two are equivalent forms (the wildcard is also rejected by the name pattern, and the constant-time compare behaves the same as a plain compare); the one on the 50-permission limit was caught after the test was tightened. V1486 run twice on scratch Postgres, with the checks (credential edits, deletes, revoked restore, history edits, high risk without expiry or approval, approval by the creator, wildcard, duplicate id) refused. **Not run:** Maven/Spring, a request through the real security chain, the service against a real database.


## Checks run (1007)
`PlatformApiKeyRequestRulesTest` (15) and `PlatformApiKeyRulesTest` (12) pass under the test harness; 35 of 35 deliberate breakages caught (each check in the order above, each hard-limit segment and each odd-path rule, route matching, the off switch, no user id, the context being cleared, no message text in the log, the tenant filter on the access query, the right on the endpoint, the filter being registered). V1502 run twice on scratch Postgres: updates, deletes and an unknown outcome refused, last used still updatable. **Not run:** Maven/Spring (the filter's wiring, the web-test support beans and the module rule in `config/package-info.java` are checked by reading the source only), a request through the real security chain, the service against a real database, a real key in a real request. Please build before switching the setting on.

## Checks run (1010)
`apiKeys.logic.test.ts` (9) and `ApiKeysSection.test.tsx` (11) pass; 34 of 34 deliberate breakages caught. **Not run:** a real browser, the screen against the real server.

## Checks run (1011)
Server wiring tests (28 with the earlier ones) and 6 of 6 breakages caught; web logic and screen tests, 17 of 17 breakages caught. **Not run:** Maven/Spring, the permissions query against a real database, a real browser.
