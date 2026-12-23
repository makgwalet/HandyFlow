# Warehousing: operations runbook

| Symptom | Likely cause | What to do |
| --- | --- | --- |
| Storage accruals missing for a day | Job failed for that tenant (one failing does not stop others), or the server was down at 00:15 | The accrual is rebuilt from the movement ledger when the job next runs; check logs for `WhseStorageAccrualScheduler` |
| Ledger balance differs from movements | A bug or manual data change | Query view `whse_ledger_reconciliation`; an empty result is healthy; correct with a compensating movement, never an edit |
| Cannot edit or delete a movement | The append-only trigger | By design |
| Order will not start picking | Not enough available stock, or lots are blocked, expired or short-dated | The message says how much is blocked or short-dated; adjust, release a lot, or plan a partial allocation |
| Invoice cannot be approved | Same person prepared it, or the approver lacks `WAREHOUSING_BILLING_APPROVE` | Ask another holder; a sole approver is allowed and flagged |
| Invoice prepared but no ledger entry | Still DRAFT | Approve it |
| Posting failed on approval | Missing ledger account | Create accounts `1100`, `4000`, `2100` |
| Portal user sees "no access" | No active grant | Re-invite or reactivate access |
| Put-away tasks not appearing | Sync runs every 5 minutes; stock not on a dock or staging location | Check location type; wait or open the screen |
| Webhook not delivered | Receiver slow (5 s), redirect, private address, wrong signature check | See deliveries list; status RETRY then DEAD after 6 attempts; suspended after 20 consecutive failures |
| New record refused at a limit | Package enforcement is ENFORCE | Raise the tier or override (platform admin), or set MONITOR |
| Limit warnings only | Enforcement MONITOR | Intended |
| Alert will not clear | Stock still outside min or max | It resolves by itself when stock recovers; or resolve with a note |
| Count line "stale" | Position moved after freezing | Count again |

## Incidents
- **Wrong stock in a position:** adjust (second person above threshold) or count; both leave movements.
- **A client saw another client's data:** treat as a security incident; check `whse_portal_access_grants`; `WhsePortalIsolationTest` shows the expected rule.
- **Webhook secret exposed:** replace the secret on the webhook (shown once).
- **Bad tariff applied:** a past day is never re-priced; add a corrected version from today and credit the invoice.
- **Recall:** use the lot screens (recall and block) and the expiry report; lot allocations record which lots went on which orders.

## Backups and retention
Relies on platform database backups. Movements, allocation events, receipt events, tariff versions, issued invoices and approvals are never deleted by the module.

## Monitoring suggestions (not built)
Accrual job completed daily; reconciliation view empty; DEAD webhook deliveries; invoices left in DRAFT for more than a week; stock alerts open for a long time.
