-- Audit Practice: group audit. The components of a group engagement: the firm's own engagements or an outside component auditor,
-- the scope the firm sets, the written instruction and the response. The firm writes its own instructions. Re-runnable.

CREATE TABLE IF NOT EXISTS ap_group_components (
    id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id            UUID NOT NULL,
    engagement_id        UUID NOT NULL REFERENCES ap_engagements (id),
    seq                  INT NOT NULL,
    name                 VARCHAR(200) NOT NULL CHECK (length(btrim(name)) > 0),
    kind                 VARCHAR(10) NOT NULL CHECK (kind IN ('INTERNAL', 'EXTERNAL')),
    linked_engagement_id UUID REFERENCES ap_engagements (id),
    auditor_name         VARCHAR(200),
    scope                VARCHAR(24) NOT NULL CHECK (scope IN ('FULL_SCOPE', 'SPECIFIED_PROCEDURES', 'REVIEW', 'GROUP_LEVEL_ONLY', 'OTHER')),
    component_materiality NUMERIC(18, 2) CHECK (component_materiality IS NULL OR component_materiality >= 0),
    note                 TEXT,
    status               VARCHAR(10) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'WITHDRAWN')),
    withdrawn_reason     TEXT,
    instruction_text     TEXT,
    instructed_on        DATE,
    response_received_on DATE,
    response_note        TEXT,
    created_by           UUID NOT NULL,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_ap_component_seq UNIQUE (engagement_id, seq),
    CONSTRAINT ck_ap_component_kind CHECK ((kind = 'INTERNAL' AND linked_engagement_id IS NOT NULL AND linked_engagement_id <> engagement_id)
                                         OR (kind = 'EXTERNAL' AND linked_engagement_id IS NULL AND auditor_name IS NOT NULL AND length(btrim(auditor_name)) > 0)),
    CONSTRAINT ck_ap_component_instructed CHECK (instructed_on IS NULL OR (instruction_text IS NOT NULL AND length(btrim(instruction_text)) > 0)),
    CONSTRAINT ck_ap_component_response CHECK (response_received_on IS NULL OR (instructed_on IS NOT NULL AND response_received_on >= instructed_on AND response_note IS NOT NULL AND length(btrim(response_note)) > 0)),
    CONSTRAINT ck_ap_component_withdrawn CHECK (status = 'ACTIVE' OR (withdrawn_reason IS NOT NULL AND length(btrim(withdrawn_reason)) > 0))
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_component_link ON ap_group_components (engagement_id, linked_engagement_id) WHERE linked_engagement_id IS NOT NULL AND status = 'ACTIVE';

CREATE TABLE IF NOT EXISTS ap_group_component_history (
    id           BIGSERIAL PRIMARY KEY,
    tenant_id    UUID NOT NULL,
    component_id UUID NOT NULL REFERENCES ap_group_components (id),
    action       VARCHAR(12) NOT NULL CHECK (action IN ('ADDED', 'EDITED', 'INSTRUCTED', 'RESPONDED', 'WITHDRAWN')),
    note         TEXT,
    by_user      UUID NOT NULL,
    at           TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE OR REPLACE FUNCTION ap_group_component_fixed() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN RAISE EXCEPTION 'A group component cannot be deleted; withdraw it with a reason'; END IF;
    IF OLD.status = 'WITHDRAWN' THEN RAISE EXCEPTION 'A withdrawn component cannot be changed'; END IF;
    IF OLD.instructed_on IS NOT NULL AND (NEW.instruction_text IS DISTINCT FROM OLD.instruction_text OR NEW.instructed_on IS DISTINCT FROM OLD.instructed_on
            OR NEW.kind IS DISTINCT FROM OLD.kind OR NEW.linked_engagement_id IS DISTINCT FROM OLD.linked_engagement_id OR NEW.scope IS DISTINCT FROM OLD.scope) THEN
        RAISE EXCEPTION 'Once instructed, the instruction, scope and component cannot be changed';
    END IF;
    IF OLD.response_received_on IS NOT NULL AND (NEW.response_received_on IS DISTINCT FROM OLD.response_received_on OR NEW.response_note IS DISTINCT FROM OLD.response_note) THEN
        RAISE EXCEPTION 'A recorded response cannot be changed';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_group_component_fixed ON ap_group_components;
CREATE TRIGGER trg_ap_group_component_fixed BEFORE UPDATE OR DELETE ON ap_group_components
    FOR EACH ROW EXECUTE FUNCTION ap_group_component_fixed();

CREATE OR REPLACE FUNCTION ap_group_component_history_fixed() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'The group component history cannot be changed or deleted';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_group_component_history_fixed ON ap_group_component_history;
CREATE TRIGGER trg_ap_group_component_history_fixed BEFORE UPDATE OR DELETE ON ap_group_component_history
    FOR EACH ROW EXECUTE FUNCTION ap_group_component_history_fixed();
