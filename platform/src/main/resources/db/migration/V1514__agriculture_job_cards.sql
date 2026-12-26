-- V1514: Agriculture job cards (a farm task given to a worker, with a checklist, hours, photos and a supervisor's approval).
-- Design: docs/agriculture/AGRICULTURE-JOB-CARDS-2026-12-26.md.
--
-- Nothing changes for anyone on the day this runs: the two new permissions are registered but granted to NO role. An owner gives them
-- to roles when the farm starts using job cards. A role that holds one still needs AGRICULTURE_READ to open the screens.
--   AGRICULTURE_TASK_EXECUTE  a worker: sees the cards given to them, starts, ticks the checklist, adds hours and photos, hands in.
--   AGRICULTURE_TASK_MANAGE   a supervisor: creates and edits cards, assigns, approves or sends back, cancels, sees every card of
--                             the farms they may use.
-- Hours here are a record of time worked on a card. They are not read by payroll or by farm costing.

INSERT INTO permissions (id, name, description, is_read_only, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
VALUES
    (gen_random_uuid(), 'AGRICULTURE_TASK_EXECUTE', 'Job cards: see cards given to you, start them, tick the checklist, add hours and photos, hand them in', false, 'agriculture', 'job-card-execute', 'EXECUTE', 'NORMAL', false, 'ADMIN'),
    (gen_random_uuid(), 'AGRICULTURE_TASK_MANAGE',  'Job cards: create, edit, assign, approve or send back, cancel; see every card on the farms you may use',          false, 'agriculture', 'job-card',         'MANAGE',  'NORMAL', false, 'ADMIN')
ON CONFLICT (name) DO NOTHING;

CREATE TABLE IF NOT EXISTS ag_job_cards (
    id                  UUID PRIMARY KEY,
    tenant_id           UUID         NOT NULL,
    farm_id             UUID         NOT NULL,
    title               VARCHAR(200) NOT NULL,
    instructions        TEXT,
    task_type           VARCHAR(30)  NOT NULL DEFAULT 'GENERAL',
    priority            VARCHAR(10)  NOT NULL DEFAULT 'NORMAL',
    status              VARCHAR(20)  NOT NULL DEFAULT 'OPEN',
    due_date            DATE,
    production_area_id  UUID,
    group_id            UUID,
    crop_cycle_id       UUID,
    assigned_to         UUID,
    assigned_to_name    VARCHAR(255),
    assigned_at         TIMESTAMPTZ,
    started_at          TIMESTAMPTZ,
    submitted_at        TIMESTAMPTZ,
    completion_note     TEXT,
    approved_at         TIMESTAMPTZ,
    approved_by         UUID,
    approved_by_name    VARCHAR(255),
    returned_at         TIMESTAMPTZ,
    return_reason       TEXT,
    cancelled_at        TIMESTAMPTZ,
    cancel_reason       TEXT,
    created_by          UUID,
    created_by_name     VARCHAR(255),
    updated_by          UUID,
    updated_by_name     VARCHAR(255),
    created_at          TIMESTAMPTZ  NOT NULL,
    updated_at          TIMESTAMPTZ  NOT NULL,
    version             BIGINT,
    CONSTRAINT ck_ag_job_cards_status   CHECK (status IN ('OPEN', 'ASSIGNED', 'IN_PROGRESS', 'SUBMITTED', 'APPROVED', 'CANCELLED')),
    CONSTRAINT ck_ag_job_cards_priority CHECK (priority IN ('LOW', 'NORMAL', 'HIGH')),
    CONSTRAINT ck_ag_job_cards_task_type CHECK (task_type IN ('GENERAL', 'FEEDING', 'SPRAYING', 'IRRIGATION', 'PLANTING', 'HARVEST', 'FENCING', 'MAINTENANCE', 'CLEANING', 'OTHER'))
);
CREATE INDEX IF NOT EXISTS idx_ag_job_cards_tenant_farm_status ON ag_job_cards (tenant_id, farm_id, status);
CREATE INDEX IF NOT EXISTS idx_ag_job_cards_tenant_assignee    ON ag_job_cards (tenant_id, assigned_to, status);

CREATE TABLE IF NOT EXISTS ag_job_card_items (
    id            UUID PRIMARY KEY,
    tenant_id     UUID         NOT NULL,
    job_card_id   UUID         NOT NULL REFERENCES ag_job_cards (id),
    position      INT          NOT NULL,
    text          VARCHAR(300) NOT NULL,
    done          BOOLEAN      NOT NULL DEFAULT FALSE,
    done_at       TIMESTAMPTZ,
    done_by       UUID,
    done_by_name  VARCHAR(255),
    created_at    TIMESTAMPTZ  NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_ag_job_card_items_card ON ag_job_card_items (tenant_id, job_card_id);

-- Hours worked on a card. A line can be removed while the card is still open, never after it is approved or cancelled.
CREATE TABLE IF NOT EXISTS ag_job_card_time (
    id            UUID PRIMARY KEY,
    tenant_id     UUID          NOT NULL,
    job_card_id   UUID          NOT NULL REFERENCES ag_job_cards (id),
    worker_id     UUID,
    worker_name   VARCHAR(255),
    work_date     DATE          NOT NULL,
    hours         NUMERIC(5, 2) NOT NULL,
    note          VARCHAR(500),
    created_at    TIMESTAMPTZ   NOT NULL,
    CONSTRAINT ck_ag_job_card_time_hours CHECK (hours > 0 AND hours <= 24)
);
CREATE INDEX IF NOT EXISTS idx_ag_job_card_time_card ON ag_job_card_time (tenant_id, job_card_id);
