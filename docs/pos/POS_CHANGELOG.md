# POS — changelog

## 0655 — Phase 1A, first slice (1A-1 start, 1A-4)

Changes
- `PosStockItem` gets an optimistic-lock `version`. Two tills selling the last unit: the second commit now fails and the existing global handler answers 409 "reload and try again" instead of both deducting (audit F-03, for sales, refunds, voids and receipts alike).
- Migration `V1317` adds `pos_stock_items.version` and a unique partial index allowing one OPEN cash session per tenant (F-10). Re-runnable. If a tenant already has two OPEN sessions the index is skipped with a notice; nothing is closed automatically.
- `openCashSession` flushes at once, so losing the race returns "A cash session is already open" instead of a server error.
- `PosServiceCharacterisationTest` (10 tests, mocks only) records today's behaviour for session opening, cash sale without session, insufficient stock, stock deduction and movement, VAT added on top, client price used as sent (F-01) and non-cash sales not joining a session (F-05). The last two are named `today_…`; they change on purpose when those findings are fixed.

Not changed: API shape, screens, ledger posting, permissions.

Rollout note: a rejected sale caused by the lock is a 409. Retrying the same sale is safe today only because no row was written (the whole sale is one transaction); the screen does not retry automatically.

Checked: migration run twice, with a second open session, with a closed session, with another tenant, and with existing duplicates, on scratch PostgreSQL. Not checked here: Java compile and the new tests (run `mvn -pl platform test -Dtest=PosServiceCharacterisationTest`).

## 0656 — Phase 1A-2: input checks and optional price control (audit F-01)

Always on (rejects only values that cannot be a real sale, 422 with a plain message)
- payment method must be CASH, CARD, EFT, ACCOUNT, SPLIT or VOUCHER (the database already refused anything else, as a server error)
- quantity greater than zero; price zero or more; line and sale discount 0 to 100 percent

Off until a tenant turns it on (Settings, "Price and discount control"; migration `V1318`, default off for every tenant)
- a seller without `POS_MANAGE` or `POS_ADMIN` must sell catalogue items at the catalogue price (if the catalogue has one), cannot sell custom items, and cannot discount above the tenant's limit (default 0 percent), on lines or on the whole sale
- supervisors are exempt. Granular `POS_PRICE_OVERRIDE` is left for the permission phase; `POS_MANAGE` stands in for it now
- `PUT /pos/settings` accepts `enforcePriceControl` and `maxDiscountPctWithoutOverride`; `GET` returns them. Old callers that omit them change nothing

Not changed: refund pricing, VAT arithmetic, the price-inclusive question (OD-02), approvals. `processSale(tenant, user, name, req)` keeps its old meaning (override allowed); only the controller passes the real authority.

Tests: `PosSaleRulesTest` (pure, 10 tests) and 5 new service tests in `PosServiceCharacterisationTest`. Not run here (no Spring or Maven in the build workspace); migration run twice on scratch PostgreSQL.

Known limit: the check compares to the catalogue default price. A price list or promotion engine will replace that later (Phase 1B).
