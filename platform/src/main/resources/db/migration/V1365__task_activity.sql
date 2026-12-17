-- V1365: a history of what happened to a task. Round one records time entries logged, edited and deleted; later patches add
-- the other events (created, moved, assigned, completed, commented). Rows are only ever added, never changed.
CREATE TABLE IF NOT EXISTS task_activity (
    id          UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id   UUID         NOT NULL,
    task_id     UUID         NOT NULL REFERENCES tasks(id) ON DELETE CASCADE,
    actor_id    UUID,
    actor_name  VARCHAR(255) NOT NULL,
    kind        VARCHAR(40)  NOT NULL,
    detail      VARCHAR(600),
    created_at  TIMESTAMP    NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_task_activity PRIMARY KEY (id)
);

CREATE INDEX IF NOT EXISTS idx_task_activity_task ON task_activity(task_id, created_at DESC);
