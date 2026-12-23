# Platform API keys

Owner decision 0800 (23 Dec 2026): API keys are a first-class integration credential, never a user password and never a way to sign in as a person. Prefer short-lived OAuth client-credentials tokens where the integration supports them; keys are the controlled fallback.

## State after patch 0960 (part 1)

Built: storing, creating, approving, rotating, revoking and the history of keys, for one company at a time. **A key cannot yet be used to call anything.** The existing Security, telematics, CRM and camera keys are untouched and keep working as before.

| Rule from the decision | State |
|---|---|
| 1. Cryptographically random, secret shown once | Built: 256 random bits (`SecureRandom`), returned once by create and rotate, response not cached. |
| 2. Only a one-way hash stored; non-secret prefix for lookup | Built: SHA-256 of the whole key; the public 8-character id is stored for lookup. A fast hash is used because the secret is random, not chosen. |
| 3. Scoped to tenant, integration, environment, explicit permissions | Built: tenant, integration name, LIVE or TEST, and an explicit list of permission names that must exist. |
| 4. Expiry, rotation, revocation, last used, creator | Built, except last used is not written until keys authenticate (part 2). |
| 5. Administrator creates or rotates; separate approval for high-risk scopes | Built: right `PLATFORM_API_KEYS_MANAGE` (create, rotate, revoke, list) and `PLATFORM_API_KEYS_APPROVE`; V1486 gives both to company `ADMIN` roles only. A high-risk key (any sensitive or financial permission, or one whose name marks an administrator, payroll, payment, ledger, posting, user, role or settings right) must expire and stays PENDING_APPROVAL until someone other than its creator approves it; the table also refuses approval by the creator. A replacement made by rotation of a high-risk key is approved afresh. |
| 6. No wildcard permissions by default | Built: no wildcard, no default, at least one explicit permission, at most 50; a person cannot give a key a permission they do not hold themselves; a key can never hold the key-management rights. |
| 7. Rate limit, monitor, alert on abnormal use | **Not built** (needs the request filter and numbers you set). |
| 8. Redact secrets from logs, audit events, errors, support tools | Built for what exists: the secret is never logged or audited, and the create result's `toString` hides it. |
| 9. Last-used and access history without the secret | History of created, approved, rotated and revoked is built (append-only). Last-used and per-request access history come with part 2. |
| 10. Tenant isolation and normal permission checks on every request | Built for these endpoints (every query is for one company). The per-request check comes with part 2. |

## Endpoints (`/api/v1/platform/api-keys`)
`GET` list (no secrets), `GET /{id}/history`, `POST` create, `POST /{id}/approve`, `POST /{id}/rotate` (optionally revoke the old key, with a reason), `POST /{id}/revoke`.

## Not built, part 2 and later
- The request filter that accepts a key, finds it by its id, compares the hash, checks status, expiry and environment, and gives the request only the key's permissions (never the key-management rights, never user-only endpoints). It must write last used and an access history.
- Rate limits, abnormal-use alerts and the usage history view (numbers from you).
- Stronger controls for payments, payroll, financial posting, user administration and security settings on the request path (for example: IP allow-list or short-lived tokens only).
- Moving the Security module's keys onto this service (the 2026-12-17 proposal, option B), which changes live credentials and needs its own plan.
- A screen for any of this.

## Checks run (0960)
`PlatformApiKeyRulesTest` (12); 21 of 24 deliberate breakages caught, the remaining two are equivalent forms (the wildcard is also rejected by the name pattern, and the constant-time compare behaves the same as a plain compare); the one on the 50-permission limit was caught after the test was tightened. V1486 run twice on scratch Postgres, with the checks (credential edits, deletes, revoked restore, history edits, high risk without expiry or approval, approval by the creator, wildcard, duplicate id) refused. **Not run:** Maven/Spring, a request through the real security chain, the service against a real database.
