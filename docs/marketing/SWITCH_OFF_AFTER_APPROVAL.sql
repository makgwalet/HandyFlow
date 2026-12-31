-- STEP 2 OF 2: SWITCH OFF. Run only after the owner has read the list of UNSUBSCRIBED_BUT_SWITCHED_ON.sql and agreed, and only after V1543.
-- For the same people: the contact is switched off, the consent that the import wrote in Customers is withdrawn, and the consent record says so.
-- It ends with ROLLBACK. Read the count, then change the last line to COMMIT and run it again.

BEGIN;
SET LOCAL app.rls_bypass = 'on';

CREATE TEMP TABLE wrong_now ON COMMIT DROP AS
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
), wrong AS (
    SELECT u.tenant_id, u.email, u.at, p.id AS preference_id, p.name, p.entity_type, p.entity_id, p.opt_in_source
    FROM past u JOIN mkt_contact_preferences p ON p.tenant_id = u.tenant_id AND lower(trim(p.email)) = u.email AND p.email_opted_in
    WHERE
    -- came back in person: a public form, confirmed by email (no member of staff on the record)
    NOT EXISTS (SELECT 1 FROM mkt_consent_evidence b WHERE b.tenant_id = u.tenant_id AND lower(b.email) = u.email AND b.event_type = 'OPT_IN' AND b.source = 'WEB_FORM' AND b.recorded_by IS NULL AND b.created_at > u.at)
    -- or an administrator lifted the unsubscribe afterwards, with a reason
    AND NOT EXISTS (SELECT 1 FROM mkt_suppression_entries l WHERE l.tenant_id = u.tenant_id AND l.channel = 'EMAIL' AND l.email = u.email AND l.lifted_at > u.at)
)
SELECT * FROM wrong;

UPDATE mkt_contact_preferences p SET email_opted_in = FALSE, email_opted_out_at = w.at AT TIME ZONE 'Africa/Johannesburg', updated_at = now()
FROM wrong_now w WHERE p.id = w.preference_id;

UPDATE customer_consent c SET withdrawn_at = now(), withdrawal_reason = 'Unsubscribed earlier; an import had switched it on again', updated_at = now(), version = c.version + 1
FROM wrong_now w WHERE w.entity_type = 'CUSTOMER' AND c.customer_id = w.entity_id AND c.tenant_id = w.tenant_id AND c.withdrawn_at IS NULL AND c.purposes = ARRAY['MARKETING'];

INSERT INTO mkt_consent_evidence (id, tenant_id, preference_id, email, event_type, source, evidence_text)
SELECT gen_random_uuid(), tenant_id, preference_id, email, 'OPT_OUT', 'CORRECTION', 'Switched off: the person had unsubscribed on ' || to_char(at AT TIME ZONE 'Africa/Johannesburg', 'YYYY-MM-DD') || ' and was switched on again without asking.'
FROM wrong_now;

SELECT count(*) AS switched_off, count(DISTINCT tenant_id) AS companies FROM wrong_now;

ROLLBACK;
