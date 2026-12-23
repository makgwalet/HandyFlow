# Warehousing: architecture

## Packages (`platform/src/main/java/za/co/handyflow/platform/warehousing/`)

| Package | Classes | Role |
| --- | --- | --- |
| `api` | 32 controllers | REST under `/api/v1/warehousing/**` (staff), `/api/v1/warehousing/portal/**` (client portal), `/api/v1/admin/warehousing/**` (platform administrator) |
| `application/internal` | 67 | Services, pure rule classes (`WhseFefo`, `WhseLotRules`, `WhsePutawayRules`, `WhseTariffBook`, `WhseBillableDayRules`, `WhseWebhookRules`, and others), schedulers |
| `domain/model` | 17 | JPA entities |
| `domain/repository` | 15 | Spring Data repositories |
| `dto` | 43 | Request and response records |

Most newer services use `JdbcTemplate` directly with tenant-scoped SQL. Rules that decide something (which lot to take, which days bill, which rate applies) are kept pure so they are testable without a database. Full class list: `reference/WHSE_CODE_MAP.md`.

## Data (48 `whse_*` tables, V258 and V599 to V637)

Core: `whse_warehouses`, `whse_locations`, `whse_clients`, `whse_items`, `whse_lots`, `whse_serials`, `whse_inventory` (balances), `whse_stock_movements` (the ledger). Documents: inbound shipments and lines, receipt events and inspections, outbound orders and lines, lot allocations, allocation events, returns, packages, dispatch manifests, dock appointments. Work: tasks, replenishment rules, stock thresholds and alerts, count sessions and lines. Money: storage tariffs, billing terms, accruals, billable-day rules and holidays, tariff and adjustment requests, billing invoices. Platform: subscription tiers, tenant subscription, overrides, usage events, webhooks, outbox events, webhook deliveries, portal grants, profile. Full list with columns: `reference/WHSE_TABLES.md`.

## Ledger integrity (V599)

- `whse_stock_movements` is append-only by trigger: update and delete raise an error.
- A caller may send an idempotency key; it is unique per tenant so a retried receipt, pick or adjustment records once.
- Each new row must satisfy `qty_after = qty_before + qty_change`.
- The view `whse_ledger_reconciliation` lists any position whose balance differs from the sum of its movements. An empty result means every balance can be rebuilt from the ledger.
- `WhseInventoryService` is the single place that changes a balance and writes the matching movement.

## Links to other modules
- **Accounting:** `WhseBillingService` posts through `AccountingFacade` (accounts `1100` receivable, `4000` revenue, `2100` VAT output are constants in the service). It is the only warehouse code that posts.
- **Notifications:** `WhseNotificationScheduler` (daily 08:00) raises overdue inbound, outbound and invoice alerts.
- **Platform packages and billing:** `WhseTierBillingCheck` compares a tenant's tier with the flat catalogue price the platform still bills.
- **Shared identity:** portal users use the shared portal identity; what they see is governed only by `whse_portal_access_grants`.

## Scheduled jobs

| Job | When | What |
| --- | --- | --- |
| `WhseStorageAccrualScheduler` | daily 00:15 in `handyflow.warehousing.billing-zone` | One accrual per stocked position per day; safe to run twice; a missed day is rebuilt from the movement ledger |
| `WhseNotificationScheduler` | daily 08:00 | Overdue inbound shipment, outbound order and invoice alerts |
| `WhseWebhookDispatcher` | every 15 s (`handyflow.warehousing.webhook-sync-ms`) | Claims due deliveries and sends signed POSTs |
| `WhsePutawaySyncScheduler` | every 5 min (`handyflow.warehousing.putaway-sync-ms`) | Creates put-away and replenishment tasks for stock on docks and staging |
