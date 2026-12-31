-- STEP 1 OF 2: LOOK. People who unsubscribed and are switched on again, by an import or by staff. Reads only; changes nothing.
-- Works before and after V1543. After V1543 they are already blocked from every send, and "email_waiting" must be 0.
-- The result holds names and email addresses of people outside HandyFlow: keep it on your own computer.
--
-- "sent_after" is the number of emails that went out to them after they unsubscribed.
-- "how" is empty when the switch was turned on before the consent record existed (V788).

SET app.rls_bypass = 'on';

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
SELECT t.name AS company, w.email, w.name, to_char(w.at AT TIME ZONE 'Africa/Johannesburg', 'YYYY-MM-DD HH24:MI') AS unsubscribed,
       to_char(h.created_at AT TIME ZONE 'Africa/Johannesburg', 'YYYY-MM-DD HH24:MI') AS switched_on,
       CASE h.event_type WHEN 'IMPORT_DECLARATION' THEN 'import' WHEN 'OPT_IN' THEN 'staff opt-in' END AS how, w.opt_in_source AS source,
       NULLIF(trim(COALESCE(y.first_name, '') || ' ' || COALESCE(y.last_name, '')), '') AS done_by,
       (SELECT count(*) FROM mkt_send_queue q WHERE q.tenant_id = w.tenant_id AND lower(trim(q.to_email)) = w.email AND q.status = 'PENDING') AS email_waiting,
       (SELECT count(*) FROM mkt_campaign_contacts c WHERE c.tenant_id = w.tenant_id AND lower(trim(c.email)) = w.email AND c.sent_at AT TIME ZONE 'Africa/Johannesburg' > w.at) AS sent_after,
       EXISTS (SELECT 1 FROM mkt_suppression_entries s WHERE s.tenant_id = w.tenant_id AND s.channel = 'EMAIL' AND s.email = w.email AND s.lifted_at IS NULL) AS blocked
FROM wrong w JOIN tenants t ON t.id = w.tenant_id
LEFT JOIN LATERAL (SELECT e.* FROM mkt_consent_evidence e WHERE e.tenant_id = w.tenant_id AND lower(e.email) = w.email
                    AND e.event_type IN ('IMPORT_DECLARATION', 'OPT_IN') AND e.created_at > w.at ORDER BY e.created_at LIMIT 1) h ON TRUE
LEFT JOIN users y ON y.id = h.recorded_by
ORDER BY t.name, w.at;
