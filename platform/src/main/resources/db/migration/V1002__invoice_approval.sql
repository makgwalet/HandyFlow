-- Approval before a large invoice is issued. A company sets the amount from which a draft invoice needs a second person.
CREATE TABLE IF NOT EXISTS inv_approval_settings (
    tenant_id         UUID PRIMARY KEY,
    invoice_threshold NUMERIC(15,2) CHECK (invoice_threshold IS NULL OR invoice_threshold > 0),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by        UUID
);

-- One request per invoice: waiting, approved or rejected, with the total it was decided for.
CREATE TABLE IF NOT EXISTS inv_invoice_approval (
    tenant_id    UUID NOT NULL,
    invoice_id   UUID NOT NULL,
    total        NUMERIC(15,2) NOT NULL,
    status       VARCHAR(12) NOT NULL CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    requested_by UUID,
    requested_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    decided_by   UUID,
    decided_at   TIMESTAMPTZ,
    reason       VARCHAR(500),
    PRIMARY KEY (tenant_id, invoice_id)
);

INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'INVOICE_APPROVE', 'Approve large invoices before they are issued (never your own)')
ON CONFLICT (name) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.name = 'INVOICE_APPROVE'
 WHERE r.name IN ('ADMIN', 'OWNER')
ON CONFLICT DO NOTHING;
