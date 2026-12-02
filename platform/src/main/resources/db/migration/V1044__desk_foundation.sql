-- Desk phase 1a: operating profile, ticket type, impact/urgency, tenant priority matrix.
-- Additive only: existing tickets become INCIDENT with no impact/urgency.

CREATE TABLE desk_settings (
    tenant_id         UUID PRIMARY KEY,
    operating_profile VARCHAR(30) NOT NULL DEFAULT 'BUSINESS_HELPDESK'
        CHECK (operating_profile IN ('BUSINESS_HELPDESK', 'IT_ESM')),
    updated_at        TIMESTAMP NOT NULL DEFAULT NOW()
);

ALTER TABLE desk_tickets
    ADD COLUMN ticket_type                VARCHAR(30) NOT NULL DEFAULT 'INCIDENT',
    ADD COLUMN impact                     VARCHAR(10),
    ADD COLUMN urgency                    VARCHAR(10),
    ADD COLUMN priority_overridden        BOOLEAN     NOT NULL DEFAULT FALSE,
    ADD COLUMN priority_override_reason   VARCHAR(500);

ALTER TABLE desk_tickets
    ADD CONSTRAINT chk_desk_ticket_type CHECK (ticket_type IN
        ('INCIDENT','SERVICE_REQUEST','ENQUIRY','COMPLAINT','INTERNAL','MAINTENANCE','VENDOR_QUERY','ACCESS')),
    ADD CONSTRAINT chk_desk_impact  CHECK (impact  IS NULL OR impact  IN ('LOW','MEDIUM','HIGH')),
    ADD CONSTRAINT chk_desk_urgency CHECK (urgency IS NULL OR urgency IN ('LOW','MEDIUM','HIGH'));

-- Tenant-defined priority matrix. A missing cell uses the built-in default (DeskPriorityMatrix).
CREATE TABLE desk_priority_matrix (
    id        UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID        NOT NULL,
    impact    VARCHAR(10) NOT NULL CHECK (impact  IN ('LOW','MEDIUM','HIGH')),
    urgency   VARCHAR(10) NOT NULL CHECK (urgency IN ('LOW','MEDIUM','HIGH')),
    priority  VARCHAR(10) NOT NULL CHECK (priority IN ('LOW','NORMAL','HIGH','URGENT')),
    CONSTRAINT uq_desk_priority_matrix UNIQUE (tenant_id, impact, urgency)
);
