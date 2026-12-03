-- check-crm-health.sql
-- READ ONLY. Questions to ask the database when the CRM seems stuck, slow or quiet.
-- Run in psql against the application database. Nothing here changes data.
-- Background: docs/crm/08-OPERATIONS-RUNBOOK.md

-- 1. Webhook messages by state. DEAD means given up; RETRY means waiting for another try.
--    A growing PENDING or RETRY count with an old oldest_waiting means the dispatcher is not running or the receiver is down.
SELECT status, count(*) AS messages, min(created_at) AS oldest_waiting, max(attempts) AS most_attempts
FROM crm_webhook_outbox
GROUP BY status
ORDER BY status;

-- 2. The most recent messages that did not get through, with the reason the receiver gave.
SELECT o.created_at, w.name AS webhook, o.event, o.status, o.attempts, o.last_status_code, left(o.last_detail, 120) AS detail
FROM crm_webhook_outbox o
LEFT JOIN crm_webhooks w ON w.id = o.webhook_id
WHERE o.status IN ('DEAD', 'RETRY')
ORDER BY o.created_at DESC
LIMIT 50;

-- 3. Webhooks that are switched on but suspended after ten failures in a row (open the webhook and save it to clear).
SELECT tenant_id, name, url, consecutive_failures, suspended_at, last_delivery_at
FROM crm_webhooks
WHERE deleted_at IS NULL AND suspended_at IS NOT NULL
ORDER BY suspended_at DESC;

-- 4. Webhook signing secrets still stored as plain text. An encrypted secret starts with 'enc1:'.
--    Zero rows means the backfill is finished (or every secret was rotated since encryption was introduced).
SELECT tenant_id, id, name
FROM crm_webhooks
WHERE deleted_at IS NULL AND secret IS NOT NULL AND secret <> '' AND secret NOT LIKE 'enc1:%'
ORDER BY tenant_id, name;

-- 5. Imports that did not finish. PENDING or PROCESSING for a long time means the import pool died or the server restarted mid-import.
SELECT id, tenant_id, filename, status, total_rows, created_count, skipped_count, error_count, created_at, started_at, completed_at
FROM customer_import_jobs
WHERE status IN ('PENDING', 'PROCESSING', 'FAILED')
ORDER BY created_at DESC
LIMIT 50;

-- 6. Scheduler leases. locked_until in the past means the job is free to run; a future time means it is running or died mid-run.
SELECT lock_name, locked_until, locked_by, locked_until > now() AS held_now
FROM scheduler_locks
WHERE lock_name LIKE 'crm-%'
ORDER BY lock_name;

-- 7. Customers waiting for a retention decision: consent expired and nobody has reviewed it since.
SELECT c.tenant_id, c.id AS customer_id, c.name, cc.id AS consent_id, cc.retention_expires_at, cc.last_reviewed_at
FROM customer_consent cc
JOIN customers c ON c.id = cc.customer_id AND c.deleted_at IS NULL
WHERE cc.withdrawn_at IS NULL
  AND cc.retention_expires_at < now()
  AND (cc.last_reviewed_at IS NULL OR cc.last_reviewed_at < cc.retention_expires_at)
ORDER BY cc.retention_expires_at;

-- 8. Follow-ups that are open, due, and have no one to remind (the reminder job marks them reminded without emailing anyone).
SELECT tenant_id, customer_id, due_date, left(note, 80) AS note, reminder_sent_at
FROM customer_followups
WHERE completed_at IS NULL AND assigned_to IS NULL AND due_date <= current_date
ORDER BY due_date
LIMIT 100;

-- 9. Customers by type and status, per account. A sudden jump in INACTIVE after 02:00 is the inactivity sweep.
SELECT tenant_id, customer_type, status, count(*) AS records
FROM customers
WHERE deleted_at IS NULL
GROUP BY tenant_id, customer_type, status
ORDER BY tenant_id, customer_type, status;

-- 10. Leads with no owner (waiting for routing, or created by an import).
SELECT tenant_id, count(*) AS unowned_open_leads
FROM customers
WHERE deleted_at IS NULL AND customer_type = 'LEAD' AND owner_id IS NULL AND pipeline_stage NOT IN ('WON', 'LOST')
GROUP BY tenant_id
ORDER BY unowned_open_leads DESC;

-- 11. Erased customers (POPIA), most recent first. The row stays; the details are gone.
SELECT tenant_id, id, anonymised_at
FROM customers
WHERE anonymised_at IS NOT NULL
ORDER BY anonymised_at DESC
LIMIT 50;

-- 12. Recent audit lines, to see who did something right before a problem started.
SELECT created_at, tenant_id, entity_type, entity_name, action, left(detail, 100) AS detail, actor_id
FROM crm_audit_events
ORDER BY created_at DESC
LIMIT 50;
