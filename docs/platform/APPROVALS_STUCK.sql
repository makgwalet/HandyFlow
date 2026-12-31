-- The approval engine: what is stuck or will get stuck. READS ONLY, for all companies, in any SQL window, before or after V1556. Each query stands alone.

-- 1. Requests that should be finished: enough people approved, or somebody rejected, but the request is still open. Finish these one by one, after approval of the owner.
SELECT t.name AS company, r.module, r.entity_type, r.entity_id, r.id AS request_id, r.approval_mode, r.submitted_at, max(s.acted_at) AS last_acted,
       count(*) AS steps, count(*) FILTER (WHERE s.status = 'APPROVED') AS approved, count(*) FILTER (WHERE s.status = 'REJECTED') AS rejected,
       CASE WHEN r.approval_mode = 'PARALLEL_ANY_ONE' AND count(*) FILTER (WHERE s.status = 'APPROVED') > 0 THEN 'APPROVED'
            WHEN r.approval_mode <> 'PARALLEL_ANY_ONE' AND count(*) FILTER (WHERE s.status = 'REJECTED') > 0 THEN 'REJECTED'
            WHEN count(*) FILTER (WHERE s.status = 'REJECTED') = count(*) THEN 'REJECTED' ELSE 'APPROVED' END AS should_be
  FROM approval_requests r JOIN approval_steps s ON s.approval_request_id = r.id JOIN tenants t ON t.id = r.tenant_id
 WHERE r.status IN ('SUBMITTED', 'IN_PROGRESS')
 GROUP BY t.name, r.id
HAVING count(*) FILTER (WHERE s.status = 'PENDING') = 0
    OR (r.approval_mode = 'PARALLEL_ANY_ONE' AND count(*) FILTER (WHERE s.status = 'APPROVED') > 0)
    OR (r.approval_mode <> 'PARALLEL_ANY_ONE' AND count(*) FILTER (WHERE s.status = 'REJECTED') > 0)
 ORDER BY t.name, r.submitted_at;

-- 2. Open requests that nobody can approve in HandyFlow: the module has no approve button for them, or the approver is a type that is not built.
SELECT t.name AS company, r.module, r.entity_type, r.entity_id, r.id AS request_id, r.submitted_at,
       CASE WHEN bool_or(s.approver_type = 'MANAGER_OF_SUBMITTER') THEN 'the approver is the submitter''s manager, which is not built' ELSE 'there is no screen to approve this' END AS why
  FROM approval_requests r JOIN approval_steps s ON s.approval_request_id = r.id JOIN tenants t ON t.id = r.tenant_id
 WHERE r.status IN ('SUBMITTED', 'IN_PROGRESS') AND (r.module = 'fuel' OR r.module = 'internalaudit' OR s.approver_type = 'MANAGER_OF_SUBMITTER')
 GROUP BY t.name, r.id ORDER BY t.name, r.submitted_at;

-- 3. Rules that were saved with an approver nobody can act for. Such a rule can no longer be saved; these must be changed.
SELECT COALESCE(t.name, 'every company') AS company, a.module, a.entity_type, a.name, a.id AS rule_id, a.active, a.approver_chain
  FROM approval_rules a LEFT JOIN tenants t ON t.id = a.tenant_id
 WHERE EXISTS (SELECT 1 FROM jsonb_array_elements(CASE WHEN jsonb_typeof(a.approver_chain) = 'array' THEN a.approver_chain ELSE '[]' END) e
                WHERE COALESCE(e ->> 'type', '') NOT IN ('ROLE', 'USER') OR COALESCE(e ->> 'value', '') = '')
    OR jsonb_typeof(a.approver_chain) <> 'array' OR a.approver_chain = '[]'
 ORDER BY 1, 2, 3;

-- 4. Documents with more than one completed approval request in the same state: the outcome may have been handled twice. Look at the document.
SELECT t.name AS company, r.module, r.entity_type, r.entity_id, count(*) AS approved_requests, min(r.completed_at) AS first, max(r.completed_at) AS last
  FROM approval_requests r JOIN tenants t ON t.id = r.tenant_id WHERE r.status = 'APPROVED' GROUP BY t.name, r.module, r.entity_type, r.entity_id HAVING count(*) > 1 ORDER BY t.name;
