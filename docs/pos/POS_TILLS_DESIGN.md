# POS tills and per-till sessions — design (phase 1B-2)

Status: design only. No code changed by this document. Everything described is off by default: a tenant that does not turn it on behaves exactly as today.

## 1. Today

- A tenant has **one** open cash session at a time (unique partial index `uq_pos_sessions_one_open`, V1317).
- A sale, refund or void finds the session with `findOpenSession(tenantId)`. It does not know which cashier or counter it came from.
- There is no till, device or location record. S-1 (answered): one default store location per tenant for now, so **locations are not built in this phase**.

A second counter therefore cannot trade at the same time.

## 2. What this phase adds

1. **Tills**: a named counter per tenant (`pos_tills`: id, tenant, name, code, active, created/updated). Tills are created and retired by `POS_ADMIN`; a till with sessions is retired, never deleted.
2. **Per-till sessions**: `pos_cash_sessions.till_id` (nullable). While a tenant has the setting off, nothing changes and `till_id` stays empty.
3. **A setting** `pos_settings.multi_till` (default false). Turning it on is allowed only when no session is open and at least one active till exists.
4. **Till selection on each call** — see section 3.

Devices (printer, scanner, drawer) are **not** records in this phase (OD-14: browser printing and keyboard-wedge scanners first). A till is the unit; a device table can come later without changing sessions.

## 3. How a sale finds its till (the part that needs care)

Sales, refunds and voids call `findOpenSession(tenantId)` in four places (sale cash, sale card/EFT with accurate cash-up, refund, close/void paths). With several tills that lookup is ambiguous, so with `multi_till` on:

- The browser sends the till it is working at in a header `X-Pos-Till` (a till id). The POS page stores the choice per browser; the first time it asks "Which till is this?".
- The service resolves the session by (tenant, till). No header, an unknown till, or a till with no open session gives the same message as today's "No open cash session" for cash, and no attachment for card/EFT (unchanged rule).
- A cashier cannot post to a till session they did not open unless they hold `POS_MANAGE`. (Default; see P-3.)
- With `multi_till` off the header is ignored and the lookup is today's.

Chosen over "find the session by cashier" because one person can cover two counters and because a shared login on a till tablet is common in small shops.

## 4. Database

One migration (next free V number), re-runnable:

- `CREATE TABLE IF NOT EXISTS pos_tills` with `UNIQUE (tenant_id, code)`.
- `ALTER TABLE pos_cash_sessions ADD COLUMN IF NOT EXISTS till_id UUID` (no foreign key enforcement beyond a normal FK to `pos_tills`).
- New unique partial index `uq_pos_sessions_one_open_per_till ON (tenant_id, till_id) WHERE status = 'OPEN' AND till_id IS NOT NULL`.
- The existing per-tenant index **stays** while `multi_till` is off. It must stop applying when on, and a plain index cannot be switched per tenant. So it is replaced by one that is correct for both modes: `UNIQUE (tenant_id) WHERE status='OPEN' AND till_id IS NULL` (sessions with no till, today's mode) plus the per-till index above. Both are created before the old one is dropped, inside one migration, so there is no moment without protection.
- `pos_settings.multi_till BOOLEAN NOT NULL DEFAULT FALSE`.
- Seed nothing. A tenant creates its first till when it turns the setting on (the setting call can create "Till 1" if none exists — P-2).

## 5. Rules (pure, unit-testable) — `PosTillRules`

- Till code: 1–20 characters, letters, digits, dash; upper-cased; unique per tenant.
- May turn on multi-till: no open session, at least one active till.
- May turn off multi-till: no open session with a till.
- Retire till: refused while it has an open session.
- Who may use a session: opener or `POS_MANAGE`.

## 6. API

New, under `/api/v1/pos/tills` (new permission-table rows in `PosControllerPermissionsTest`):

| Method | Path | Authority |
|---|---|---|
| GET | `/pos/tills` | POS_READ |
| POST | `/pos/tills` | POS_ADMIN |
| PUT | `/pos/tills/{id}` (rename, retire) | POS_ADMIN |

Changed: open-session request gets an optional `tillId`; the session response gets `tillId` and `tillName`; `GET /pos/sessions/current` takes the till from the header. All additive.

## 7. Cut-over report and reports

- The stock cut-over "open cash session" finding counts any open session, tills included (unchanged meaning).
- Session list and sales summaries gain a till column. A report "sales by till" waits for Phase 2.

## 8. Patch plan

| Patch | Content | Behaviour change |
|---|---|---|
| 1B-2a (done in 0672; the index swap moved to 1B-2b, where it is needed) | Migration, `PosTill` entity and repository, `PosTillRules` and tests, till CRUD routes and permission rows, settings flag (not yet used by sales) | None |
| 1B-2b (done in 0673; the till travels in the header for opening a session too, not in the request body) | Session resolution by till behind `multi_till`; open-session `tillId`; response fields; characterisation tests for both modes | Only when the flag is on |
| 1B-2c (done in 0674) | Front end: till picker, "Which till is this?", till admin panel, session screens show the till | Only when the flag is on |

## 9. Open points (defaults applied unless you say otherwise)

| ID | Question | Default |
|---|---|---|
| P-1 | Till limit per tenant? OD-07: usage limits are configurable and I set no prices or tiers | No limit built in; read a configurable maximum from entitlements later, unset means unlimited |
| P-2 | Create "Till 1" automatically when turning the setting on? | Yes, only if no till exists |
| P-3 | May a cashier take sales on a till session another cashier opened? | No, unless `POS_MANAGE` |
| P-4 | Header or request field for the till? | Header `X-Pos-Till` (sales bodies stay unchanged; works for refund and void without new fields) |
| P-5 | Should the till be remembered per browser or per user? | Per browser (a counter tablet is not a person) |

## 10. Not in this phase

Locations and per-location stock (S-1), device records, drawer/printer drivers, till-level permissions, shift handover and drops (Phase 2), offline.

## 11. Risks

- The index swap in section 4 is the one delicate step; it will be run twice on a scratch database with open and closed sessions in both modes before delivery.
- Four lookup sites must all use the same resolver, or one path will attach to the wrong session. 1B-2b adds a single `resolveOpenSession(tenant, tillHeader)` and removes the direct calls; a test fails if `findOpenSession(` is called anywhere else in `PosService`.

## 12. Addendum (0679, phase 1B-2d): reports and attachment

Found while building payment records: the Z-report totalled by time range for the whole business, and card/EFT sales were attached to a session only when accurate cash-up was on. With several tills that made a till's Z-report include other tills' sales and left card sales unattributable. Fix, only for tills: with several tills on, every sale and refund is attached to the till's open session (when there is one), and a till session's Z-report reads its own sales. A session with no till keeps the old report.
