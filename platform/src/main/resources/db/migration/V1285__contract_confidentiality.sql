-- Confidential contracts: only the creator, the people named on the contract and holders of CONTRACTS_CONFIDENTIAL can open one.
ALTER TABLE contracts ADD COLUMN IF NOT EXISTS confidential BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE IF NOT EXISTS contract_access (
    contract_id UUID        NOT NULL REFERENCES contracts(id) ON DELETE CASCADE,
    tenant_id   UUID        NOT NULL,
    user_id     UUID        NOT NULL,
    granted_by  UUID,
    granted_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (contract_id, user_id)
);
CREATE INDEX IF NOT EXISTS idx_contract_access_user ON contract_access (tenant_id, user_id);
CREATE INDEX IF NOT EXISTS idx_contracts_confidential ON contracts (tenant_id) WHERE confidential;

INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'CONTRACTS_CONFIDENTIAL', 'Open every confidential contract and decide who else may open it')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions
   SET module_key = 'contracting', resource = NULL, verb = 'CONFIDENTIAL',
       sensitivity = 'SENSITIVE', requires_second_person = false, grantable_by = 'ADMIN'
 WHERE name = 'CONTRACTS_CONFIDENTIAL';

-- Only ADMIN and OWNER roles to start with; everyone else is added by choice.
INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT r.id, np.id
  FROM roles r JOIN permissions np ON np.name = 'CONTRACTS_CONFIDENTIAL'
 WHERE r.name IN ('ADMIN', 'OWNER')
ON CONFLICT DO NOTHING;
