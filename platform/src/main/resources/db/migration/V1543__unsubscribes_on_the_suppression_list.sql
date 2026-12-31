-- V1543: every unsubscribe is on the suppression list, so that an import cannot switch the person on again.
--
-- 1. An entry for each past unsubscribe. Left out: who came back in person through a confirmed form, and whom an administrator took off the list.
-- 2. Email that is still waiting for these people is stopped.
-- 3. A record of each imported file: who, which file, how many rows, and the declaration as it stood on the screen.
-- 4. A campaign may be FAILED. The code sets this when a scheduled campaign has nobody left to send to, but the database refused it, so the
--    campaign was tried again every five minutes. Shorter lists make that more likely.
--
-- The switch on the contact is NOT changed here. Whoever was switched on again by an import keeps "opted in", but is blocked from every send;
-- the Contacts screen counts them as consent exceptions. The owner looks at the list first: docs/marketing/UNSUBSCRIBED_BUT_SWITCHED_ON.sql.
--
-- ROLLBACK (stopped email stays stopped, and the consent record is never deleted):
--   UPDATE mkt_suppression_entries SET lifted_at = now(), lift_reason = 'V1543 undone' WHERE source = 'UNSUBSCRIBE_BACKFILL' AND lifted_at IS NULL;
--   DROP TABLE mkt_contact_imports;   -- only when it is empty: it is proof
--   UPDATE mkt_campaigns SET status = 'CANCELLED' WHERE status = 'FAILED';   -- then put the old mkt_campaigns_status_check of V38 back
--   DELETE FROM flyway_schema_history WHERE version = '1543';

CREATE TABLE mkt_contact_imports (
    id               UUID PRIMARY KEY,
    tenant_id        UUID NOT NULL,
    uploaded_by      UUID,
    file_name        VARCHAR(255),          -- NULL: the rows were pasted
    row_count        INTEGER NOT NULL,
    imported_count   INTEGER NOT NULL,
    left_out_count   INTEGER NOT NULL,
    left_out_reasons TEXT,
    declaration      TEXT,                  -- NULL: no row asked for opt-in
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_mkt_contact_imports_tenant ON mkt_contact_imports (tenant_id, created_at DESC);

WITH past AS (
    SELECT x.tenant_id, x.email, max(x.at) AS at FROM (
        SELECT e.tenant_id, lower(trim(e.email)) AS email, e.created_at AS at FROM mkt_consent_evidence e WHERE e.event_type = 'OPT_OUT' AND e.channel = 'EMAIL'
        UNION ALL
        SELECT s.tenant_id, s.email, s.created_at FROM mkt_suppression_entries s WHERE s.reason = 'UNSUBSCRIBED' AND s.channel = 'EMAIL'
        UNION ALL
        -- Switched off, and nothing on the suppression list explains why.
        SELECT p.tenant_id, lower(trim(p.email)), p.email_opted_out_at AT TIME ZONE 'Africa/Johannesburg' FROM mkt_contact_preferences p
         WHERE NOT p.email_opted_in AND p.email_opted_out_at IS NOT NULL
           AND NOT EXISTS (SELECT 1 FROM mkt_suppression_entries s WHERE s.tenant_id = p.tenant_id AND s.channel = 'EMAIL' AND s.email = lower(trim(p.email)))
        UNION ALL
        -- From before the consent record existed (V788): the campaign still knows it. The day of the email is the earliest it can have been.
        SELECT c.tenant_id, lower(trim(c.email)), COALESCE(c.sent_at AT TIME ZONE 'Africa/Johannesburg', '2020-01-01') FROM mkt_campaign_contacts c
         WHERE c.status = 'UNSUBSCRIBED'
           AND NOT EXISTS (SELECT 1 FROM mkt_suppression_entries s WHERE s.tenant_id = c.tenant_id AND s.channel = 'EMAIL' AND s.email = lower(trim(c.email)))
    ) x WHERE x.email LIKE '%@%' GROUP BY x.tenant_id, x.email
), added AS (
    INSERT INTO mkt_suppression_entries (id, tenant_id, email, channel, reason, source, note, created_at)
    SELECT gen_random_uuid(), u.tenant_id, u.email, 'EMAIL', 'UNSUBSCRIBED', 'UNSUBSCRIBE_BACKFILL', 'Unsubscribed earlier; added to the list by V1543', u.at
    FROM past u WHERE
    -- came back in person: a public form, confirmed by email (no member of staff on the record)
    NOT EXISTS (SELECT 1 FROM mkt_consent_evidence b WHERE b.tenant_id = u.tenant_id AND lower(b.email) = u.email AND b.event_type = 'OPT_IN' AND b.source = 'WEB_FORM' AND b.recorded_by IS NULL AND b.created_at > u.at)
    -- or an administrator lifted the unsubscribe afterwards, with a reason
    AND NOT EXISTS (SELECT 1 FROM mkt_suppression_entries l WHERE l.tenant_id = u.tenant_id AND l.channel = 'EMAIL' AND l.email = u.email AND l.lifted_at > u.at)
    ON CONFLICT DO NOTHING
    RETURNING tenant_id, email
)
INSERT INTO mkt_consent_evidence (id, tenant_id, email, event_type, source, evidence_text)
SELECT gen_random_uuid(), tenant_id, email, 'SUPPRESSION_ADDED', 'UNSUBSCRIBE_BACKFILL', 'UNSUBSCRIBED: unsubscribed earlier; added to the list by V1543' FROM added;

UPDATE mkt_send_queue q SET status = 'DEAD', error_message = 'SUPPRESSED: recipient unsubscribed', processed_at = now()
FROM mkt_suppression_entries s
WHERE q.status = 'PENDING' AND s.tenant_id = q.tenant_id AND s.channel = 'EMAIL' AND s.reason = 'UNSUBSCRIBED' AND s.lifted_at IS NULL AND s.email = lower(trim(q.to_email));

WITH stopped AS (
    UPDATE mkt_campaign_contacts c SET status = 'SUPPRESSED', error_message = 'SUPPRESSED: recipient unsubscribed'
    FROM mkt_suppression_entries s
    WHERE c.status = 'PENDING' AND s.tenant_id = c.tenant_id AND s.channel = 'EMAIL' AND s.reason = 'UNSUBSCRIBED' AND s.lifted_at IS NULL AND s.email = lower(trim(c.email))
    RETURNING c.campaign_id
)
UPDATE mkt_campaigns k SET suppressed_count = k.suppressed_count + n.n, updated_at = now()
FROM (SELECT campaign_id, count(*) AS n FROM stopped GROUP BY campaign_id) n WHERE k.id = n.campaign_id;

ALTER TABLE mkt_campaigns DROP CONSTRAINT IF EXISTS mkt_campaigns_status_check;
ALTER TABLE mkt_campaigns ADD CONSTRAINT mkt_campaigns_status_check CHECK (status IN ('DRAFT', 'SCHEDULED', 'SENDING', 'SENT', 'PAUSED', 'CANCELLED', 'FAILED'));
