-- Desk phase 3a: service catalogue. Additive. Items hold a small form (JSON, validated by the application)
-- and may need one named person's approval before work starts.

CREATE TABLE desk_catalogue_items (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id         UUID         NOT NULL,
    name              VARCHAR(150) NOT NULL,
    description       VARCHAR(1000),
    category_id       UUID,
    ticket_type       VARCHAR(30)  NOT NULL DEFAULT 'SERVICE_REQUEST',
    impact            VARCHAR(10)  NOT NULL DEFAULT 'MEDIUM' CHECK (impact IN ('LOW','MEDIUM','HIGH')),
    urgency           VARCHAR(10)  NOT NULL DEFAULT 'MEDIUM' CHECK (urgency IN ('LOW','MEDIUM','HIGH')),
    form_json         TEXT         NOT NULL DEFAULT '[]',
    requires_approval BOOLEAN      NOT NULL DEFAULT FALSE,
    approver_id       UUID,
    portal_visible    BOOLEAN      NOT NULL DEFAULT FALSE,
    active            BOOLEAN      NOT NULL DEFAULT TRUE,
    sort_order        INTEGER      NOT NULL DEFAULT 0,
    created_at        TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMP    NOT NULL DEFAULT NOW(),
    CONSTRAINT ck_desk_catalogue_approver CHECK (NOT requires_approval OR approver_id IS NOT NULL)
);
CREATE INDEX idx_desk_catalogue_tenant ON desk_catalogue_items (tenant_id, active, sort_order);

ALTER TABLE desk_tickets
    ADD COLUMN catalogue_item_id    UUID,
    ADD COLUMN approval_status      VARCHAR(20) NOT NULL DEFAULT 'NOT_REQUIRED'
        CHECK (approval_status IN ('NOT_REQUIRED','PENDING','APPROVED','REJECTED')),
    ADD COLUMN approver_id          UUID,
    ADD COLUMN approval_decided_by  UUID,
    ADD COLUMN approval_decided_at  TIMESTAMP,
    ADD COLUMN approval_comment     VARCHAR(500);
CREATE INDEX idx_desk_tickets_approval ON desk_tickets (tenant_id, approver_id) WHERE approval_status = 'PENDING';
