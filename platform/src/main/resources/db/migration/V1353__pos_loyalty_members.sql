-- L1: loyalty members and consent (decision OD-11, Q18). Re-runnable. Nothing uses these tables unless the owner turns loyalty on. No points exist yet (L2).
CREATE TABLE IF NOT EXISTS pos_loyalty_settings (
    tenant_id   UUID        NOT NULL PRIMARY KEY,
    enabled     BOOLEAN     NOT NULL DEFAULT FALSE,
    updated_by  UUID,
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS pos_loyalty_members (
    id               UUID        NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id        UUID        NOT NULL,
    customer_id      UUID        NOT NULL,
    status           VARCHAR(10) NOT NULL DEFAULT 'ACTIVE',
    points_balance   BIGINT      NOT NULL DEFAULT 0,          -- cache of the sum of the points entries (L2); changed only with an entry
    consent_id       UUID        NOT NULL,                    -- the CRM consent record relied on at enrolment
    enrolled_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    enrolled_by      UUID,
    withdrawn_at     TIMESTAMPTZ,
    withdrawn_by     UUID,
    withdraw_reason  VARCHAR(200),
    CONSTRAINT uq_pos_loyalty_member  UNIQUE (tenant_id, customer_id),
    CONSTRAINT ck_pos_loyalty_status  CHECK (status IN ('ACTIVE', 'WITHDRAWN')),
    CONSTRAINT ck_pos_loyalty_points  CHECK (points_balance >= 0),
    CONSTRAINT ck_pos_loyalty_withdr  CHECK (status <> 'WITHDRAWN' OR (withdrawn_at IS NOT NULL AND withdraw_reason IS NOT NULL AND btrim(withdraw_reason) <> ''))
);
CREATE INDEX IF NOT EXISTS ix_pos_loyalty_members_tenant ON pos_loyalty_members (tenant_id, status);
