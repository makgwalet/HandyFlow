-- Compliance Services CS-09: who looks after each client. Nullable: clients without an owner stay visible to everyone with access.
ALTER TABLE compliance_service_clients ADD COLUMN IF NOT EXISTS owner_user_id UUID;
CREATE INDEX IF NOT EXISTS idx_compliance_service_clients_owner ON compliance_service_clients (tenant_id, owner_user_id) WHERE owner_user_id IS NOT NULL;
