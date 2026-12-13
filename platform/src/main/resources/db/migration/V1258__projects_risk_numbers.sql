-- PRJ-2: risks get a number (RK0001...) per project. Until now risk_number was never filled, so the register PDF printed a dash.

-- Number the existing risks in the order they were logged.
UPDATE project_risks r
   SET risk_number = 'RK' || lpad(n.rn::text, 4, '0')
  FROM (SELECT id, row_number() OVER (PARTITION BY project_id ORDER BY created_at, id) AS rn
          FROM project_risks) n
 WHERE r.id = n.id AND r.risk_number IS NULL;

-- Start the counter after the highest number given, so the next new risk does not repeat one.
INSERT INTO tenant_number_sequences (tenant_id, sequence_name, last_value, updated_at)
SELECT tenant_id, 'RISK:' || project_id::text, MAX(CAST(SUBSTRING(risk_number FROM 3) AS int)), now()
  FROM project_risks
 WHERE risk_number ~ '^RK[0-9]+$'
 GROUP BY tenant_id, project_id
ON CONFLICT (tenant_id, sequence_name)
DO UPDATE SET last_value = GREATEST(tenant_number_sequences.last_value, EXCLUDED.last_value), updated_at = now();
