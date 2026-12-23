# Warehousing changelog (from patch 0937)

Earlier history (patches up to 0727, migrations V599 to V637) is in the project documents and the migrations themselves.

## 0940 — Finer rights, slice 1 (V1479)
New rights `WAREHOUSING_RECEIVE`, `WAREHOUSING_DISPATCH`, `WAREHOUSING_BILLING_PREPARE`, accepted next to the old ones on receiving (receive, unexpected lines, close), dispatch (manifests, proof of delivery) and invoice generate. V1479 grants RECEIVE and DISPATCH to every role holding MANAGE or ADMIN and BILLING_PREPARE to every role holding ADMIN, so no one gains or loses access. Inspection release and invoice approval are unchanged. Web screens not changed (they still key on MANAGE and ADMIN). Tests: `WhseFinerRightsWiringTest` (7 tests, 4 of 4 mutations caught). V1479 applied twice on a scratch PostgreSQL with a read-only, a manage and an admin role: grants as described. Not run: Maven or Spring tests, a request through the real security chain, the web.

## 0939 — Documentation set (docs only)
`W_00` to `W_11`, generated references (220 endpoints, 48 tables, class map). Names of tables and classes checked against source. Not run: anything.

## 0938 — Portal isolation tests (tests and a comment only)
`WhsePortalIsolationTest`: no grant, grant for another client, another user's grant, scoped reads, client list. Corrected the stale comment on `WhsePortalAuthController`. Not run: Maven or Spring tests.

## 0937 — Audit (docs only)
`WAREHOUSING_AUDIT_2026-12-23.md`.
