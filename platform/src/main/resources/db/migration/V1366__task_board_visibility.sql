-- V1366: boards can be limited to named members.
-- Every existing board stays visible to everyone who can use Tasks (visibility COMPANY). A board set to MEMBERS is seen only by the
-- people listed in task_board_members, and by TASKS_ADMIN holders, whose access is written to task_board_audit.
-- Nothing changes for anyone until a board is set to MEMBERS. Running the script again changes nothing.

ALTER TABLE task_boards ADD COLUMN IF NOT EXISTS visibility VARCHAR(10) NOT NULL DEFAULT 'COMPANY';

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_task_boards_visibility') THEN
        ALTER TABLE task_boards ADD CONSTRAINT ck_task_boards_visibility CHECK (visibility IN ('COMPANY', 'MEMBERS'));
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS task_board_members (
    board_id   UUID        NOT NULL REFERENCES task_boards(id) ON DELETE CASCADE,
    user_id    UUID        NOT NULL,
    tenant_id  UUID        NOT NULL,
    added_by   UUID,
    added_at   TIMESTAMP   NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_task_board_members PRIMARY KEY (board_id, user_id)
);

CREATE INDEX IF NOT EXISTS idx_task_board_members_user ON task_board_members(tenant_id, user_id);

-- Add-only record of who changed a board's access, and of administrators opening a members-only board they are not a member of.
CREATE TABLE IF NOT EXISTS task_board_audit (
    id          UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id   UUID         NOT NULL,
    board_id    UUID         NOT NULL REFERENCES task_boards(id) ON DELETE CASCADE,
    user_id     UUID,
    user_name   VARCHAR(255) NOT NULL,
    kind        VARCHAR(30)  NOT NULL,
    detail      VARCHAR(600),
    created_at  TIMESTAMP    NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_task_board_audit PRIMARY KEY (id)
);

CREATE INDEX IF NOT EXISTS idx_task_board_audit_board ON task_board_audit(board_id, created_at DESC);
