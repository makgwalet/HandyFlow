-- Audit Practice: the audit programme of an engagement. A published programme template is copied in as it was at that moment (a snapshot);
-- later template versions do not change it. Steps can be linked to a risk. Re-runnable. No existing table is changed.

CREATE TABLE IF NOT EXISTS ap_engagement_programmes (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID NOT NULL,
    engagement_id UUID NOT NULL REFERENCES ap_engagements (id),
    template_id   UUID NOT NULL REFERENCES ap_method_templates (id),
    version_id    UUID NOT NULL REFERENCES ap_method_versions (id),
    name          VARCHAR(200) NOT NULL,
    version       INT NOT NULL,
    created_by    UUID NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_eng_programme ON ap_engagement_programmes (engagement_id, version_id);

CREATE TABLE IF NOT EXISTS ap_programme_steps (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID NOT NULL,
    engagement_id UUID NOT NULL REFERENCES ap_engagements (id),
    programme_id  UUID NOT NULL REFERENCES ap_engagement_programmes (id) ON DELETE CASCADE,
    seq           INT NOT NULL,
    title         VARCHAR(300) NOT NULL,
    objective     TEXT,
    assertion     VARCHAR(30),
    test_type     VARCHAR(20),
    risk_id       UUID REFERENCES ap_risks (id) ON DELETE SET NULL,
    status        VARCHAR(15) NOT NULL DEFAULT 'NOT_STARTED' CHECK (status IN ('NOT_STARTED', 'IN_PROGRESS', 'DONE', 'NOT_APPLICABLE')),
    assignee      UUID,
    conclusion    TEXT,
    na_reason     TEXT,
    done_by       UUID,
    done_at       TIMESTAMPTZ,
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_ap_step_done CHECK (status <> 'DONE' OR (conclusion IS NOT NULL AND btrim(conclusion) <> '')),
    CONSTRAINT ck_ap_step_na CHECK (status <> 'NOT_APPLICABLE' OR (na_reason IS NOT NULL AND btrim(na_reason) <> ''))
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_step_seq ON ap_programme_steps (programme_id, seq);
CREATE INDEX IF NOT EXISTS ix_ap_step_engagement ON ap_programme_steps (tenant_id, engagement_id);
CREATE INDEX IF NOT EXISTS ix_ap_step_risk ON ap_programme_steps (risk_id);
