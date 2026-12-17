-- SC2: stock counts and variance approval (decisions OD-07, OD-09). Re-runnable. Nothing uses these tables until SC3 and no existing behaviour changes.
-- A count adjustment is written as an ordinary ADJUSTMENT_UP or ADJUSTMENT_DOWN movement (already allowed) referencing the count, so the movement check is untouched.

-- Migration V86 created tables of the same names with an older, different layout (stock_count_id, count_date, other statuses), and no code has used
-- them. A database that still has that layout keeps its tables under a "_v86" name (nothing is dropped, whether or not they hold rows), and the
-- tables below are created fresh. A database without them, or one already moved, is not touched.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns
                WHERE table_schema = current_schema() AND table_name = 'sc_stock_count_lines' AND column_name = 'stock_count_id')
       AND to_regclass('sc_stock_counts_v86') IS NULL AND to_regclass('sc_stock_count_lines_v86') IS NULL THEN
        ALTER TABLE sc_stock_count_lines RENAME TO sc_stock_count_lines_v86;
        ALTER TABLE sc_stock_counts      RENAME TO sc_stock_counts_v86;
    END IF;
END $$;

-- A controlled item needs a manager's review at any value. Off for every existing item.
ALTER TABLE sc_inventory ADD COLUMN IF NOT EXISTS controlled BOOLEAN NOT NULL DEFAULT FALSE;

-- Per-business settings for counts. No row means the defaults: R500, and 3 counts for "repeated".
CREATE TABLE IF NOT EXISTS sc_count_policy (
    tenant_id          UUID          NOT NULL PRIMARY KEY,
    variance_threshold NUMERIC(15,2) NOT NULL DEFAULT 500.00,
    repeat_counts      INTEGER       NOT NULL DEFAULT 3,
    updated_by         UUID,
    updated_by_name    VARCHAR(255),
    updated_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_sc_count_policy_threshold CHECK (variance_threshold >= 0),
    CONSTRAINT ck_sc_count_policy_repeat    CHECK (repeat_counts >= 1)
);

CREATE TABLE IF NOT EXISTS sc_stock_counts (
    id              UUID         NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id       UUID         NOT NULL,
    count_number    VARCHAR(20)  NOT NULL,
    location_id     UUID         NOT NULL,
    status          VARCHAR(12)  NOT NULL DEFAULT 'DRAFT',
    blind           BOOLEAN      NOT NULL DEFAULT FALSE,
    notes           VARCHAR(500),
    created_by      UUID,
    created_by_name VARCHAR(255),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    submitted_by    UUID,
    submitted_at    TIMESTAMPTZ,
    closed_at       TIMESTAMPTZ,
    CONSTRAINT uq_sc_stock_counts_number UNIQUE (tenant_id, count_number),
    CONSTRAINT ck_sc_stock_counts_status CHECK (status IN ('DRAFT', 'SUBMITTED', 'CLOSED', 'CANCELLED')),
    CONSTRAINT ck_sc_stock_counts_submitted CHECK (status = 'DRAFT' OR status = 'CANCELLED' OR submitted_at IS NOT NULL),
    CONSTRAINT ck_sc_stock_counts_closed    CHECK (status <> 'CLOSED' OR closed_at IS NOT NULL)
);
CREATE INDEX IF NOT EXISTS ix_sc_stock_counts_tenant_status ON sc_stock_counts (tenant_id, status);

-- One line per count and stock record. Expected quantity, unit cost and value are snapshots taken when the line is opened and never rewritten.
CREATE TABLE IF NOT EXISTS sc_stock_count_lines (
    id                 UUID          NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id          UUID          NOT NULL,
    count_id           UUID          NOT NULL REFERENCES sc_stock_counts(id),
    inventory_id       UUID          NOT NULL,
    catalogue_item_id  UUID          NOT NULL,
    expected_qty       NUMERIC(12,3) NOT NULL,
    counted_qty        NUMERIC(12,3),
    variance_qty       NUMERIC(12,3),
    valuation_basis    VARCHAR(12)   NOT NULL DEFAULT 'AVG_COST',
    unit_cost          NUMERIC(15,2),
    variance_amount    NUMERIC(15,2),
    reason_code        VARCHAR(20),
    status             VARCHAR(22)   NOT NULL DEFAULT 'COUNTED',
    review_reasons     VARCHAR(200),
    counted_by         UUID,
    counted_at         TIMESTAMPTZ,
    reviewed_by        UUID,
    reviewed_by_name   VARCHAR(255),
    reviewed_at        TIMESTAMPTZ,
    review_note        VARCHAR(500),
    movement_id        UUID,
    CONSTRAINT uq_sc_count_lines_item UNIQUE (count_id, inventory_id),
    CONSTRAINT ck_sc_count_lines_status CHECK (status IN ('COUNTED', 'NO_VARIANCE', 'AUTO_ACCEPTED', 'NEEDS_REVIEW', 'APPROVED', 'REJECTED_INVESTIGATE')),
    CONSTRAINT ck_sc_count_lines_basis  CHECK (valuation_basis IN ('AVG_COST')),
    CONSTRAINT ck_sc_count_lines_qty    CHECK (expected_qty >= 0 AND (counted_qty IS NULL OR counted_qty >= 0)),
    -- A rejection always carries its reason; an approval or rejection always names the reviewer.
    CONSTRAINT ck_sc_count_lines_reject CHECK (status <> 'REJECTED_INVESTIGATE' OR (review_note IS NOT NULL AND btrim(review_note) <> '')),
    CONSTRAINT ck_sc_count_lines_review CHECK (status NOT IN ('APPROVED', 'REJECTED_INVESTIGATE') OR (reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL)),
    -- A rejected line never has an adjustment behind it.
    CONSTRAINT ck_sc_count_lines_no_move CHECK (status <> 'REJECTED_INVESTIGATE' OR movement_id IS NULL)
);
CREATE INDEX IF NOT EXISTS ix_sc_count_lines_count    ON sc_stock_count_lines (count_id);
CREATE INDEX IF NOT EXISTS ix_sc_count_lines_item     ON sc_stock_count_lines (tenant_id, inventory_id, counted_at DESC);
CREATE INDEX IF NOT EXISTS ix_sc_count_lines_waiting  ON sc_stock_count_lines (tenant_id) WHERE status IN ('NEEDS_REVIEW', 'REJECTED_INVESTIGATE');
-- A movement can back at most one count line, so an adjustment is applied once.
CREATE UNIQUE INDEX IF NOT EXISTS uq_sc_count_lines_movement ON sc_stock_count_lines (movement_id) WHERE movement_id IS NOT NULL;

-- Permissions. SCM_ADMIN holders receive both so nobody loses access (as V760 did), and approving needs a second person.
INSERT INTO permissions (id, name, description, is_read_only, module_key, resource, verb, sensitivity, requires_second_person, grantable_by) VALUES
    (gen_random_uuid(), 'SCM_COUNT',            'Create, fill and submit stock counts', false, 'supply_chain', 'count',    'COUNT',   'NORMAL',    false, 'ADMIN'),
    (gen_random_uuid(), 'SCM_VARIANCE_APPROVE', 'Approve or reject stock count variances that need a manager', false, 'supply_chain', 'variance', 'APPROVE', 'FINANCIAL', true,  'ADMIN')
ON CONFLICT (name) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions admin_p ON admin_p.id = rp.permission_id AND admin_p.name = 'SCM_ADMIN'
  JOIN permissions np ON np.name IN ('SCM_COUNT', 'SCM_VARIANCE_APPROVE')
 WHERE NOT EXISTS (SELECT 1 FROM role_permissions x WHERE x.role_id = rp.role_id AND x.permission_id = np.id);
