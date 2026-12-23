# Warehousing: access model and controls

## Rights in code today

| Right | Meaning |
| --- | --- |
| `WAREHOUSING_READ` | View stock, shipments, orders, billing |
| `WAREHOUSING_MANAGE` | Run the warehouse: receive, pick, pack, dispatch, returns, counts, propose adjustments, prepare billing, most configuration |
| `WAREHOUSING_ADMIN` | Everything MANAGE does, plus 29 admin-only endpoints (settings, thresholds, packages, billing rules, and similar) |
| `WAREHOUSING_RECEIVE` (0940) | Receive goods against an inbound shipment, record unexpected lines, close a shipment. Also needs READ to see the screens |
| `WAREHOUSING_DISPATCH` (0940) | Build, load and dispatch manifests, record proof of delivery. Also needs READ |
| `WAREHOUSING_BILLING_PREPARE` (0940) | Prepare (generate) a client invoice; approval stays with BILLING_APPROVE |
| `WAREHOUSING_PICK_PACK` (0941) | Claim, release and complete tasks; record picked lines and packed orders; build packages. Not ship, cancel, resolve-short or put-away sync |
| `WAREHOUSING_COUNT` (0941) | Start a cycle count, enter counts, submit. Not approve, close or cancel |
| `WAREHOUSING_TARIFF_MANAGE` (0941) | Draft storage tariffs and billing terms. Not approve, not the approval switch. Where the approval rule is off a draft applies at once, as it does for ADMIN today |
| `WAREHOUSING_CONFIG` (0941) | Settings, warehouses, billable-day rules and holidays |
| `WAREHOUSING_ADJUST` (0948) | Adjust stock, change stock status, raise or cancel an adjustment request. Not approve or reject, not the threshold |
| `WAREHOUSING_INTEGRATIONS` (0948) | Webhook setup and delivery (all webhook endpoints) |
| `WAREHOUSING_ALLOCATE_MANUAL` (0953) | Choose which stock fills an order line by hand (order PICKING, picking not started). Also MANAGE and ADMIN |
| `WAREHOUSING_REPORTS` (0948) | The operations reports (summary, trend, inventory, movements, stock alerts, reservations), read only |
| `WAREHOUSING_ADJUST_APPROVE` | Decide a stock adjustment asked for by someone else |
| `WAREHOUSING_COUNT_APPROVE` | Approve cycle-count differences |
| `WAREHOUSING_QC_RELEASE` | Clear held stock after inspection |
| `WAREHOUSING_TARIFF_APPROVE` | Apply a tariff or minimum-charge change asked for by someone else |
| `WAREHOUSING_BILLING_APPROVE` | Approve or reject a client invoice prepared by someone else |
| `PORTAL_USER` | A client portal user (separate identity; scoped by grant) |
| platform `SUPERADMIN` | Package, tier and override endpoints under `/api/v1/admin/warehousing` |

Of 220 endpoints, 92 accept MANAGE or ADMIN, 74 also READ, 29 ADMIN only, the rest use a specialist right, PORTAL_USER, SUPERADMIN, or are public (portal register and login). From 0940 and 0941 the new rights are accepted **next to** the old ones on the same endpoints, and V1479 and V1480 grant RECEIVE, DISPATCH, PICK_PACK and COUNT to every role holding MANAGE or ADMIN, and BILLING_PREPARE, TARIFF_MANAGE and CONFIG to every role holding ADMIN, so nobody gains or loses anything today. From 0942 the web follows PICK_PACK (claim, hand back and do a task), TARIFF_MANAGE (add a rate or minimum) and the Setup section (ADMIN, CONFIG or TARIFF_MANAGE). Most other warehouse screens do not hide buttons by right; the server answers 403, so RECEIVE, DISPATCH, COUNT and BILLING_PREPARE already work from the existing screens. The rest of the target set of finer rights (receive, pick and pack, dispatch, count, billing prepare, configuration, export, and others) is in the plan and the audit; see `W_10`.

## Separation of duties

| Control | Switch | Behaviour |
| --- | --- | --- |
| Adjustment approval | The warehouse approval threshold (default none) | Above the threshold one person asks and another with ADJUST_APPROVE decides; with no one else able to approve it applies and is recorded as a sole-approver exception |
| Tariff and minimum-charge approval | Off by default | When on, a change is only asked for and another TARIFF_APPROVE holder applies it |
| Count approval | Always | Every difference is approved by a different person before posting |
| Inspection release | Always | Held stock is cleared by a different person from the receiver |
| Invoice approval | Always | The preparer cannot approve; a sole approver is allowed and flagged |

## Portal isolation
A portal token proves identity; the grant proves scope. Every portal data method first requires an active grant for that exact portal user and client, otherwise 403 `NO_ACCESS`. A client sees only issued invoices (SENT, PARTIAL, PAID), never drafts or rejected ones. Tests: `WhsePortalIsolationTest` (0938) and `WhsePortalInvoiceVisibilityTest`.

## Public surface
Portal `register` (invite token) and `login` are the only unauthenticated warehouse endpoints; both are rate limited per address (register 5 per hour, login 10 per 10 minutes).

## Webhook safety
Signed with HMAC-SHA256 (`X-HandyFlow-Signature`), event name in `X-HandyFlow-Event`, 5 second limit, redirects not followed, private addresses refused again at send time. The secret is shown once.
