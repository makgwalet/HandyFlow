-- V1092: a daily count of how much of the Accountant module each practice uses, so usage can be reported and, later,
-- priced. This only measures. Nothing is limited or blocked by it: the seat limit on the plan is already enforced by
-- the platform when users are invited, and module pricing tiers are not final. One row per practice per day. Re-runnable.

CREATE TABLE IF NOT EXISTS acc_usage_snapshots (
    tenant_id            UUID NOT NULL,
    snapshot_date        DATE NOT NULL,
    active_clients       INTEGER NOT NULL DEFAULT 0,
    staff_users          INTEGER NOT NULL DEFAULT 0,
    portal_users         INTEGER NOT NULL DEFAULT 0,
    branches             INTEGER NOT NULL DEFAULT 0,
    fee_notes_month      INTEGER NOT NULL DEFAULT 0,
    tax_documents_month  INTEGER NOT NULL DEFAULT 0,
    doc_requests_month   INTEGER NOT NULL DEFAULT 0,
    documents_stored     INTEGER NOT NULL DEFAULT 0,
    storage_bytes        BIGINT NOT NULL DEFAULT 0,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, snapshot_date)
);
