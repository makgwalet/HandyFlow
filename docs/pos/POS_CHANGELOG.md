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
