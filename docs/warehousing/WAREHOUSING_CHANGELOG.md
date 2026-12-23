# Warehousing changelog (from patch 0937)

Earlier history (patches up to 0727, migrations V599 to V637) is in the project documents and the migrations themselves.

## 0939 — Documentation set (docs only)
`W_00` to `W_11`, generated references (220 endpoints, 48 tables, class map). Names of tables and classes checked against source. Not run: anything.

## 0938 — Portal isolation tests (tests and a comment only)
`WhsePortalIsolationTest`: no grant, grant for another client, another user's grant, scoped reads, client list. Corrected the stale comment on `WhsePortalAuthController`. Not run: Maven or Spring tests.

## 0937 — Audit (docs only)
`WAREHOUSING_AUDIT_2026-12-23.md`.
