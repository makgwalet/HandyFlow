-- INS-13: which legal entity holds a policy, and who is limited to which entities.
ALTER TABLE ins_policies ADD COLUMN IF NOT EXISTS legal_entity_id UUID;
CREATE INDEX IF NOT EXISTS idx_ins_policies_entity ON ins_policies (tenant_id, legal_entity_id) WHERE legal_entity_id IS NOT NULL;
CREATE TABLE IF NOT EXISTS ins_user_entity_scope (
    tenant_id       UUID NOT NULL,
    user_id         UUID NOT NULL,
    legal_entity_id UUID NOT NULL,
    PRIMARY KEY (tenant_id, user_id, legal_entity_id)
);
