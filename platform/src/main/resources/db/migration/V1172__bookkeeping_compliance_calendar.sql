-- Bookkeeping compliance calendar: recurring or one-off deadlines the practice tracks for each client (a return, a filing,
-- a renewal). The practice enters the due day itself; nothing here claims to know a statutory date. Re-runnable.
CREATE TABLE IF NOT EXISTS bk_compliance_items (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id    UUID NOT NULL,
    client_id    UUID NOT NULL REFERENCES bk_clients(id),
    name         VARCHAR(120) NOT NULL,
    frequency    VARCHAR(10) NOT NULL CHECK (frequency IN ('MONTHLY', 'QUARTERLY', 'ANNUAL', 'ONCE')),
    due_day      INT CHECK (due_day BETWEEN 1 AND 31),
    anchor_month INT CHECK (anchor_month BETWEEN 1 AND 12),
    due_date     DATE,
    active       BOOLEAN NOT NULL DEFAULT TRUE,
    created_by   UUID,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_bk_compliance_items_client ON bk_compliance_items (tenant_id, client_id) WHERE active;

CREATE TABLE IF NOT EXISTS bk_compliance_done (
    id        UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    item_id   UUID NOT NULL REFERENCES bk_compliance_items(id) ON DELETE CASCADE,
    due_date  DATE NOT NULL,
    done_by   UUID,
    done_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    note      TEXT,
    CONSTRAINT uq_bk_compliance_done UNIQUE (item_id, due_date)
);
