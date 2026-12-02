-- Recruitment Agency: a fuller client profile. Where the client is, what they do, who to speak to, and what has passed between us.

ALTER TABLE reca_agency_clients ADD COLUMN physical_address        TEXT;
ALTER TABLE reca_agency_clients ADD COLUMN city                    VARCHAR(100);
ALTER TABLE reca_agency_clients ADD COLUMN province                VARCHAR(50);
ALTER TABLE reca_agency_clients ADD COLUMN postal_code             VARCHAR(10);
ALTER TABLE reca_agency_clients ADD COLUMN website                 VARCHAR(255);
ALTER TABLE reca_agency_clients ADD COLUMN business_focus          TEXT;
ALTER TABLE reca_agency_clients ADD COLUMN company_size            VARCHAR(20);
ALTER TABLE reca_agency_clients ADD COLUMN preferred_contact_method VARCHAR(20);
ALTER TABLE reca_agency_clients ADD COLUMN account_owner_name      VARCHAR(200);

-- The people at the client. The single contact on the client row stays as the main contact for older records.
CREATE TABLE reca_client_contacts (
    id                  UUID PRIMARY KEY,
    tenant_id           UUID         NOT NULL,
    client_id           UUID         NOT NULL REFERENCES reca_agency_clients(id),
    full_name           VARCHAR(200) NOT NULL,
    job_title           VARCHAR(150),
    email               VARCHAR(255),
    phone               VARCHAR(50),
    role                VARCHAR(20)  NOT NULL DEFAULT 'OTHER'
                        CHECK (role IN ('HIRING_MANAGER', 'HR', 'FINANCE', 'DECISION_MAKER', 'OTHER')),
    is_primary          BOOLEAN      NOT NULL DEFAULT FALSE,
    receives_invoices   BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted_at          TIMESTAMPTZ
);
CREATE INDEX idx_reca_client_contacts_client ON reca_client_contacts (tenant_id, client_id) WHERE deleted_at IS NULL;
CREATE UNIQUE INDEX uq_reca_client_contacts_primary ON reca_client_contacts (client_id) WHERE is_primary AND deleted_at IS NULL;

-- Every call, email, meeting and note, so anyone picking up the client sees the history.
CREATE TABLE reca_client_interactions (
    id               UUID PRIMARY KEY,
    tenant_id        UUID         NOT NULL,
    client_id        UUID         NOT NULL REFERENCES reca_agency_clients(id),
    contact_id       UUID REFERENCES reca_client_contacts(id),
    kind             VARCHAR(20)  NOT NULL CHECK (kind IN ('CALL', 'EMAIL', 'MEETING', 'NOTE', 'OTHER')),
    summary          TEXT         NOT NULL,
    occurred_at      TIMESTAMPTZ  NOT NULL,
    follow_up_on     DATE,
    created_by       UUID,
    created_by_name  VARCHAR(200),
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_reca_client_interactions_client ON reca_client_interactions (tenant_id, client_id, occurred_at DESC);
CREATE INDEX idx_reca_client_interactions_followup ON reca_client_interactions (tenant_id, follow_up_on) WHERE follow_up_on IS NOT NULL;
