-- V1367: people who follow a task and are told about its comments. Nobody is added automatically; people follow a task themselves.
CREATE TABLE IF NOT EXISTS task_watchers (
    task_id    UUID      NOT NULL REFERENCES tasks(id) ON DELETE CASCADE,
    user_id    UUID      NOT NULL,
    tenant_id  UUID      NOT NULL,
    added_at   TIMESTAMP NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_task_watchers PRIMARY KEY (task_id, user_id)
);

CREATE INDEX IF NOT EXISTS idx_task_watchers_user ON task_watchers(tenant_id, user_id);
