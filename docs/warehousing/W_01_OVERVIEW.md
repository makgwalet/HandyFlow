# Warehousing: overview

**Module key `warehousing`.** One warehouse engine for three operating models, set per tenant in Settings: **Internal** (your own stock only), **3PL** (stock of several customers) and **Hybrid** (both). The model says whose stock is held; it does not change how storage is billed or what the subscription allows.

## What it does today (read from source, patches to V637)

| Area | What exists |
| --- | --- |
| Warehouses and floor | Several warehouses per tenant (first one `MAIN` is made on demand); locations with barcodes; a floor map with generated racking (aisles, bays, levels, pick walk order) |
| Clients and items | 3PL clients with portal access; per-client item catalogue; lot and expiry tracking and serial tracking per item; industry profiles (General, Pharma, Food, Agri) set what new items start with |
| Inbound | Shipments (ASN) with lines; receiving splits goods into good, damaged and held-for-inspection; inspection by a second person; receipt documents as evidence; dock appointments |
| Stock ledger | Balances per position with a movement ledger that cannot be edited; statuses AVAILABLE, QUARANTINE, DAMAGED, BLOCKED; reconciliation view |
| Outbound | Orders (PENDING, PICKING, PACKED, SHIPPED, CANCELLED); allocation first-expiry-first-out for lot items; split allocation and backorders; short-pick resolution |
| Work | Pick and put-away tasks, replenishment of pick faces, slotting suggestions as move tasks, scanning lookup |
| Packing and dispatch | Numbered packages with weights and labels; manifests (OPEN, LOADING, DISPATCHED); proof of delivery |
| Returns | Return authorisations received into restock, held or damaged stock |
| Counts | Cycle counts with a second person approving every difference |
| Billing | Daily storage accruals with frozen rates; tariff versions with optional approval; minimum charge; free days; billable-day rules; handling fees; client invoices that stay DRAFT until a second person approves; the only posting to the ledger |
| Client portal | Invite, sign in, stock, shipments, orders and issued invoices for the clients a person has a grant for |
| Alerts and events | Min/max stock alerts per warehouse; daily overdue alerts; signed webhooks for four events through a transactional outbox |
| Packages | Tier limits (warehouses, client accounts, monthly transactions, webhooks) with enforcement OFF, MONITOR or ENFORCE |

## What it is not (yet)

Not built: activity rate cards for per-event billing, plate moves that carry a plate's stock (ZPL labels, plate numbers, screens and a record of stock on a plate exist, 0978 to 0987), marketplace and courier connectors, cluster picking that changes how picks are confirmed (waves, the tote layout and its screens exist, 0981 to 0989), labour management beyond the timers, corrections and hours report on the server (0992, screens in 0993), bonded storage, cold-chain device feeds (limits, readings, excursions and their screens exist, 0984 and 0985). Kitting recipes and builds are built (server 0974, screens 0975). Transfer orders in transit are built (server 0972, screens 0973). See `WAREHOUSING_AUDIT_2026-12-23.md` and `W_10_DECISIONS_AND_LIMITS.md`.

## Principles
- A correction to stock is a new movement, never an edit.
- A second person approves what changes money or stock above a threshold, where the company switches the rule on; where nobody else can approve, the action is applied and recorded as an audited sole-approver exception.
- A person who prepared an invoice cannot approve it.
- Billed days, closed counts and issued invoices are not re-priced or edited.
- Everything new is off by default unless the owner chooses otherwise.
- No tax, legal or customs claims are made. VAT on storage fees is a decision for the operator's tax adviser (the billing class notes VAT is left at zero).
