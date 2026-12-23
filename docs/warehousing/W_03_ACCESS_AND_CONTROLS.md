# Warehousing: access model and controls

## Rights in code today

| Right | Meaning |
| --- | --- |
| `WAREHOUSING_READ` | View stock, shipments, orders, billing |
| `WAREHOUSING_MANAGE` | Run the warehouse: receive, pick, pack, dispatch, returns, counts, propose adjustments, prepare billing, most configuration |
| `WAREHOUSING_ADMIN` | Everything MANAGE does, plus 29 admin-only endpoints (settings, thresholds, packages, billing rules, and similar) |
| `WAREHOUSING_ADJUST_APPROVE` | Decide a stock adjustment asked for by someone else |
| `WAREHOUSING_COUNT_APPROVE` | Approve cycle-count differences |
| `WAREHOUSING_QC_RELEASE` | Clear held stock after inspection |
| `WAREHOUSING_TARIFF_APPROVE` | Apply a tariff or minimum-charge change asked for by someone else |
| `WAREHOUSING_BILLING_APPROVE` | Approve or reject a client invoice prepared by someone else |
| `PORTAL_USER` | A client portal user (separate identity; scoped by grant) |
| platform `SUPERADMIN` | Package, tier and override endpoints under `/api/v1/admin/warehousing` |

Of 220 endpoints, 92 accept MANAGE or ADMIN, 74 also READ, 29 ADMIN only, the rest use a specialist right, PORTAL_USER, SUPERADMIN, or are public (portal register and login). The target of finer rights (receive, pick and pack, dispatch, count, billing prepare, configuration, export, and others) is in the plan and the audit; see `W_10`.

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
