-- V1426__insurance_premiums_reviews.sql
-- INS-5: premium payment calendar and yearly sum-insured review.

CREATE TABLE IF NOT EXISTS ins_premium_instalments (
    id            UUID PRIMARY KEY,
    tenant_id     UUID NOT NULL,
    policy_id     UUID NOT NULL REFERENCES ins_policies (id),
    due_date      DATE NOT NULL,
    amount        NUMERIC(12,2) NOT NULL,
    status        VARCHAR(12) NOT NULL DEFAULT 'DUE',      -- DUE | PAID | CANCELLED (overdue is worked out from the date)
    paid_on       DATE,
    paid_amount   NUMERIC(12,2),
    reference     VARCHAR(100),
    recorded_by   UUID,
    recorded_name VARCHAR(200),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_ins_instalment_status CHECK (status IN ('DUE', 'PAID', 'CANCELLED')),
    CONSTRAINT ck_ins_instalment_amount CHECK (amount >= 0 AND (paid_amount IS NULL OR paid_amount >= 0)),
    CONSTRAINT ck_ins_instalment_paid CHECK ((status = 'PAID') = (paid_on IS NOT NULL))
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ins_instalment_date ON ins_premium_instalments (policy_id, due_date);
CREATE INDEX IF NOT EXISTS idx_ins_instalment_tenant_due ON ins_premium_instalments (tenant_id, status, due_date);

CREATE TABLE IF NOT EXISTS ins_sum_reviews (
    id               UUID PRIMARY KEY,
    tenant_id        UUID NOT NULL,
    policy_id        UUID NOT NULL REFERENCES ins_policies (id),
    reviewed_on      DATE NOT NULL,
    previous_sum     NUMERIC(15,2),
    replacement_cost NUMERIC(15,2) NOT NULL,
    new_sum          NUMERIC(15,2),
    source           VARCHAR(20) NOT NULL DEFAULT 'ESTIMATE', -- ESTIMATE | VALUATION | QUOTE | INSURER
    note             VARCHAR(1000),
    reviewer_id      UUID,
    reviewer_name    VARCHAR(200),
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_ins_review_amounts CHECK (replacement_cost > 0 AND (new_sum IS NULL OR new_sum > 0)),
    CONSTRAINT ck_ins_review_source CHECK (source IN ('ESTIMATE', 'VALUATION', 'QUOTE', 'INSURER'))
);
CREATE INDEX IF NOT EXISTS idx_ins_review_policy ON ins_sum_reviews (tenant_id, policy_id, reviewed_on DESC);

-- Start the calendar for cover already on file: FUTURE payments only. Past ones are not guessed, so nothing starts life as "overdue".
INSERT INTO ins_premium_instalments (id, tenant_id, policy_id, due_date, amount)
SELECT gen_random_uuid(), p.tenant_id, p.id, d.due, p.premium_amount
FROM ins_policies p
CROSS JOIN LATERAL (SELECT CASE p.premium_frequency WHEN 'MONTHLY' THEN 1 WHEN 'QUARTERLY' THEN 3 ELSE 0 END AS step) s
CROSS JOIN LATERAL (
    SELECT (p.start_date + (g.i * s.step) * INTERVAL '1 month')::date AS due
    FROM generate_series(0, CASE WHEN s.step = 0 THEN 0 ELSE 1200 / s.step END) AS g(i)
) d
WHERE p.status IN ('SCHEDULED', 'ACTIVE', 'LAPSED')
  AND d.due >= CURRENT_DATE AND d.due <= p.expiry_date
ON CONFLICT (policy_id, due_date) DO NOTHING;

-- An annual policy's single payment is on its start date; if that is already past it is not invented.
