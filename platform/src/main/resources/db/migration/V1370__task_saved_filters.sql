-- V1370: a person can save a set of board filters under a name and reuse it. Saved filters are private to the person who saved them.
-- Nothing changes for anyone until they save one. Running the script again changes nothing.
CREATE TABLE IF NOT EXISTS task_saved_filters (
    id         UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id  UUID         NOT NULL,
    board_id   UUID         NOT NULL REFERENCES task_boards(id) ON DELETE CASCADE,
    user_id    UUID         NOT NULL,
    name       VARCHAR(60)  NOT NULL,
    filters    TEXT         NOT NULL,
    created_at TIMESTAMP    NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_task_saved_filters PRIMARY KEY (id)
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_task_saved_filters_name ON task_saved_filters (board_id, user_id, lower(name));
