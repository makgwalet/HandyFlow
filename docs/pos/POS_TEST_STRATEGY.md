# POS — test strategy

## 1. Today

One class, `PosTransactionItemCalculationTest` (7 tests): line total, discount and VAT arithmetic. Nothing covers tenant isolation, stock, sessions, refunds, voids, posting, concurrency or the screen.

## 2. Approach

Use the project's existing conventions: pure `*Rules` classes with plain JUnit (runnable without Spring), repository/service tests against PostgreSQL where behaviour depends on the database, structure tests that scan source (as `AuditPracticeTenantScopeTest` does), Vitest with a mocked `apiClient` for the screen. Extract rules out of `PosService` so most logic is testable without a database.

## 3. Layers

| Layer | Content | Tooling |
|---|---|---|
| Rules (unit) | Price resolution, discount limits, VAT and rounding, transaction discount allocation, refund cap, expected cash, variance, state transitions, number counter format | JUnit, no Spring |
| Service (integration) | Sale creates one sale, one stock movement per line, one session link; retry returns the same sale; refund and void totals and stock; session close totals and journal request | Spring + Postgres |
| Repository | Tenant filters, unique constraints (client key, open session, movement reference), counter allocation under two threads | Postgres |
| Security | Every endpoint: allowed, denied, other tenant, other location; scan test that every service query names the tenant | MockMvc, source scan |
| Concurrency | N threads sell the last unit; N threads open a session; same key twice in parallel | Postgres, executor |
| Accounting | One journal per event; refund and void netting; card sale posted; missing account is recorded not dropped; retry does not duplicate | Accounting test double + real facade in one test |
| Front end | Cart maths mirror server result; shows server price; sends idempotency key; handles replay; offline banner | Vitest |
| End to end | Open shift, sell cash, sell card, split, refund, close, check Z-report and ledger | Later, Playwright if the project adopts it |

## 4. Critical scenarios (from the brief, with the expected result and the finding each proves)

| Scenario | Expected | Proves |
|---|---|---|
| Cash sale | One sale, one payment, correct stock movement, in the open session | baseline |
| Card sale with an open session | Attached to the session, included in totals and ledger | F-05 |
| Price in request differs from catalogue, cashier | Refused or sold at catalogue price | F-01 |
| Discount over limit, cashier | Approval required | F-01 |
| Double submit with same key | One sale | F-02 |
| Two sales at once | Two numbers, no error | F-02 |
| Two tills sell the last unit | One succeeds, one refused | F-03 |
| Transaction discount | VAT reduced in proportion; full refund returns exactly what was paid | F-07 |
| Partial refund then void | Stock restored once | F-08 |
| Cash refund in a session | Expected cash reduced | F-09 |
| Split with cash part | Cash part counted in expected cash | F-09 |
| Two opens at once | One session | F-10 |
| Refund without `POS_REFUND` | 403 | F-12 |
| Missing ledger account on close | Posting failure recorded and visible | F-06 |
| Cross-tenant id on every endpoint | 404 or 403, no data | isolation |
| Price change after sale | Old sale unchanged | snapshot (should already pass) |
| Negative or zero quantity | Rejected | validation |

## 5. Characterisation first

Before changing behaviour, write tests that **record what the code does today** for sale, refund, void and close (using fixed inputs), then change behaviour deliberately and update the expectation with the finding id in the test name. This protects the parts that work.

## 6. Coverage gates

Rules classes: every branch. New services: every public method has a happy path, a denied path and a wrong-tenant path. No release phase closes with a failing POS test.

## 7. Environment note

Spring, JPA and Lombok classes could not be compiled in the build workspace used for earlier modules; the owner's Maven run is the real check. Pure rules tests can be run in the workspace.
