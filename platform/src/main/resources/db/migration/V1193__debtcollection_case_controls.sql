-- Per-tenant switch for controlled manual status changes on Debt Collection cases. Off by default: with no row, or the switch
-- off, staff can move a case to any open status exactly as before.
CREATE TABLE IF NOT EXISTS debtcollection_case_controls (
    tenant_id             UUID        PRIMARY KEY,
    controlled_transitions BOOLEAN    NOT NULL DEFAULT FALSE,
    updated_by            UUID,
    updated_at            TIMESTAMPTZ NOT NULL DEFAULT now()
);
