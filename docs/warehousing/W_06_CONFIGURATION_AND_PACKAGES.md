# Warehousing: configuration, packages and webhooks

## 1. Settings
| Setting | Right | Notes |
| --- | --- | --- |
| Operating model | ADMIN | `INTERNAL`, `THREE_PL`, `HYBRID`; applies to new client accounts |
| Industry profile | ADMIN | `GENERAL` (no tracking by default), `PHARMA`, `FOOD`, `AGRI` (lot and expiry tracked by default). Only sets what new items start with; always editable per item |
| Adjustment approval threshold | ADMIN | None by default |
| Tariff approval switch | ADMIN | Off by default |
| Billable-day rules and holidays | ADMIN | Standard all days |
| Stock thresholds | ADMIN | Per item defaults and per warehouse values |
| Warehouse code and name | ADMIN | Code is short, upper case and stays the same once chosen |

## 2. Packages (V629, V631, V634)
Tier limits as approved by the owner on 11 Nov (webhooks is the fourth limit in code):

| Tier | Warehouses | Client accounts | Monthly transactions | Webhooks |
| --- | ---: | ---: | ---: | ---: |
| STARTER | 1 | 3 | 500 | 0 |
| SME | 2 | 10 | 3,000 | 1 |
| PROFESSIONAL | 5 | 40 | 15,000 | 5 |
| BUSINESS | 15 | 150 | 60,000 | 10 |
| ENTERPRISE | unlimited | unlimited | unlimited | unlimited |

- **No row = no limits** (how every existing tenant behaves). Enforcement per tenant: `OFF` (recorded only), `MONITOR` (measured and warned on), `ENFORCE` (new records refused at the limit).
- A usage month runs from the tenant's billing anchor day to the day before the next; an anchor later than a short month's last day is moved to the month's last day.
- Platform administrators assign packages and overrides (`/api/v1/admin/warehousing/...`, SUPERADMIN).
- Prices are not held in this module.

## 3. Webhooks (V626)
- Up to 10 per tenant; URL up to 500 characters; events `inbound.received`, `outbound.picking_started`, `outbound.shipped`, `outbound.cancelled`, and `ping`.
- Delivery: signed POST (`X-HandyFlow-Signature`, HMAC-SHA256 with the webhook's secret), 5 second limit, redirects not followed, private addresses never called.
- Retry after failure: 1 minute, 5 minutes, 30 minutes, 2 hours, 12 hours; six attempts, then `DEAD`. A webhook is suspended after 20 consecutive failures.
- The secret is shown once when a webhook is made or its secret replaced.

## 4. Server properties
`handyflow.warehousing.billing-zone` (accrual time zone), `handyflow.warehousing.webhook-sync-ms` (default 15000), `handyflow.warehousing.putaway-sync-ms` (default 300000). No secrets belong to this module other than per-webhook secrets in the database.

## 5. Migrations
V258, then V599 to V637 (40 files). All are written to be safe to run twice where they alter existing data; check the migration before assuming for a particular file.
