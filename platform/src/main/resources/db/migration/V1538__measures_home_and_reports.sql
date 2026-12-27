-- V1538: measures, the home page, background and scheduled reports, and daily sums for heavy measures.
--
-- What a measure is lives in the code of its module (shared.MeasureSource). Here is only what people choose, what was made for them, and the sums.
--
-- Rollback (loses home pages, reports, schedules and sums; no business data):
--   DROP TRIGGER IF EXISTS measure_touch_ins ON fuel_deliveries; DROP TRIGGER IF EXISTS measure_touch_upd ON fuel_deliveries; DROP TRIGGER IF EXISTS measure_touch_del ON fuel_deliveries;
--   DROP TRIGGER IF EXISTS measure_touch_ins ON fuel_dispatches; DROP TRIGGER IF EXISTS measure_touch_upd ON fuel_dispatches; DROP TRIGGER IF EXISTS measure_touch_del ON fuel_dispatches;
--   DROP TRIGGER IF EXISTS measure_touch_ins ON invoices; DROP TRIGGER IF EXISTS measure_touch_upd ON invoices; DROP TRIGGER IF EXISTS measure_touch_del ON invoices;
--   DROP TRIGGER IF EXISTS measure_touch_ins ON credit_notes; DROP TRIGGER IF EXISTS measure_touch_upd ON credit_notes; DROP TRIGGER IF EXISTS measure_touch_del ON credit_notes;
--   DROP TRIGGER IF EXISTS measure_touch_ins ON acc_journal_entries; DROP TRIGGER IF EXISTS measure_touch_upd ON acc_journal_entries; DROP TRIGGER IF EXISTS measure_touch_del ON acc_journal_entries;
--   DROP TRIGGER IF EXISTS measure_touch_ins ON acc_journal_lines; DROP TRIGGER IF EXISTS measure_touch_upd ON acc_journal_lines; DROP TRIGGER IF EXISTS measure_touch_del ON acc_journal_lines;
--   DROP TRIGGER IF EXISTS measure_reset ON fuel_tanks; DROP TRIGGER IF EXISTS measure_reset ON inv_branch; DROP TRIGGER IF EXISTS measure_reset ON acc_accounts; DROP TRIGGER IF EXISTS measure_reset_new ON acc_accounts; DROP TRIGGER IF EXISTS measure_reset ON tenants;
--   DROP FUNCTION IF EXISTS measure_touch(), measure_reset(), measure_zone(uuid);
--   DROP TABLE IF EXISTS measure_report_parts, measure_reports, measure_schedule_people, measure_schedules, home_layouts, measure_daily, measure_ranges, measure_touched;
--   DELETE FROM hf_rls_tables WHERE table_name IN ('home_layouts', 'measure_schedules', 'measure_schedule_people', 'measure_reports', 'measure_report_parts', 'measure_daily', 'measure_ranges', 'measure_touched');
--   DELETE FROM flyway_schema_history WHERE version = '1538';

-- ── Home page ──────────────────────────────────────────────────────────────────────────────────

-- One line for a role (the default, set by an administrator) or for a person (their own).
CREATE TABLE home_layouts (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id  UUID        NOT NULL REFERENCES tenants (id),
    role_id    UUID        REFERENCES roles (id) ON DELETE CASCADE,
    user_id    UUID        REFERENCES users (id) ON DELETE CASCADE,
    tiles      TEXT[]      NOT NULL CHECK (cardinality(tiles) <= 6),
    updated_by UUID,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK ((role_id IS NULL) <> (user_id IS NULL))
);
CREATE UNIQUE INDEX uq_home_layout_role ON home_layouts (role_id) WHERE role_id IS NOT NULL;
CREATE UNIQUE INDEX uq_home_layout_user ON home_layouts (user_id) WHERE user_id IS NOT NULL;
CREATE INDEX idx_home_layouts_tenant ON home_layouts (tenant_id);

-- ── Reports ────────────────────────────────────────────────────────────────────────────────────

CREATE TABLE measure_schedules (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id    UUID         NOT NULL REFERENCES tenants (id),
    name         VARCHAR(150) NOT NULL,
    measure_key  VARCHAR(60)  NOT NULL,
    period       VARCHAR(20)  NOT NULL,
    org_unit_id  UUID         REFERENCES org_units (id),
    frequency    VARCHAR(10)  NOT NULL CHECK (frequency IN ('DAILY', 'WEEKLY', 'MONTHLY')),
    run_day      INTEGER      NOT NULL DEFAULT 1 CHECK (run_day BETWEEN 1 AND 28),    -- weekly: 1 = Monday to 7; monthly: the day of the month
    active       BOOLEAN      NOT NULL DEFAULT TRUE,
    next_run_on  DATE         NOT NULL,
    last_run_at  TIMESTAMPTZ,
    created_by   UUID         NOT NULL,
    created_name VARCHAR(255),
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CHECK (frequency <> 'WEEKLY' OR run_day <= 7)
);
CREATE INDEX idx_measure_schedules_tenant ON measure_schedules (tenant_id);
CREATE INDEX idx_measure_schedules_due ON measure_schedules (next_run_on) WHERE active;

-- What happened for each person the last time. Rights are asked for again at each run, so SENT once says nothing about the next time.
CREATE TABLE measure_schedule_people (
    schedule_id UUID NOT NULL REFERENCES measure_schedules (id) ON DELETE CASCADE,
    tenant_id   UUID NOT NULL REFERENCES tenants (id),
    user_id     UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    last_result VARCHAR(20) CHECK (last_result IN ('SENT', 'NO_RIGHT', 'NOT_ACTIVE', 'NOT_ON_PLAN')),
    last_at     TIMESTAMPTZ,
    PRIMARY KEY (schedule_id, user_id)
);

CREATE TABLE measure_reports (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID         NOT NULL REFERENCES tenants (id),
    person_id   UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,          -- made with the rights and the branches of this person, and only for them
    schedule_id UUID         REFERENCES measure_schedules (id) ON DELETE SET NULL,
    measure_key VARCHAR(60)  NOT NULL,
    title       VARCHAR(200) NOT NULL,
    from_day    DATE         NOT NULL,
    to_day      DATE         NOT NULL,
    org_unit_id UUID         REFERENCES org_units (id),
    part        VARCHAR(200),
    state       VARCHAR(10)  NOT NULL DEFAULT 'WAITING' CHECK (state IN ('WAITING', 'RUNNING', 'READY', 'REFUSED', 'FAILED', 'EXPIRED')),
    asked_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    started_at  TIMESTAMPTZ,
    finished_at TIMESTAMPTZ,
    expires_at  TIMESTAMPTZ,
    tries       INTEGER      NOT NULL DEFAULT 0,
    problem     VARCHAR(300),
    row_count   BIGINT,
    size_bytes  BIGINT,
    made_for    VARCHAR(64),                             -- which branches and columns it holds; when the person has others by now, it is not given out
    link_hash   VARCHAR(64),                             -- the download link: works for five minutes
    link_until  TIMESTAMPTZ,
    CHECK (to_day >= from_day)
);
CREATE INDEX idx_measure_reports_person ON measure_reports (tenant_id, person_id, asked_at DESC);
CREATE INDEX idx_measure_reports_waiting ON measure_reports (asked_at) WHERE state IN ('WAITING', 'RUNNING');
CREATE INDEX idx_measure_reports_expiry ON measure_reports (expires_at) WHERE state = 'READY';
CREATE UNIQUE INDEX uq_measure_reports_link ON measure_reports (link_hash) WHERE link_hash IS NOT NULL;

CREATE TABLE measure_report_parts (
    report_id   UUID         NOT NULL REFERENCES measure_reports (id) ON DELETE CASCADE,
    tenant_id   UUID         NOT NULL REFERENCES tenants (id),
    part        INTEGER      NOT NULL,
    storage_key VARCHAR(500) NOT NULL,
    PRIMARY KEY (report_id, part)
);

-- ── Daily sums ─────────────────────────────────────────────────────────────────────────────────
-- measure_ranges: the days for which the sums are complete. measure_touched: days in which something changed since; they are read from the records again
-- until the job has added them up. So a figure from here is always the figure of the list. Written in the same transaction as the change, and only ever added
-- to, so two people who save at the same time do not wait for each other.

CREATE TABLE measure_ranges (
    tenant_id   UUID        NOT NULL REFERENCES tenants (id),
    measure_key VARCHAR(60) NOT NULL,
    from_day    DATE        NOT NULL,
    to_day      DATE        NOT NULL,
    built_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, measure_key),
    CHECK (to_day >= from_day)
);

CREATE TABLE measure_daily (
    tenant_id   UUID          NOT NULL REFERENCES tenants (id),
    measure_key VARCHAR(60)   NOT NULL,
    day         DATE          NOT NULL,
    place       UUID,                                   -- the depot or branch; null when the record has none
    part        VARCHAR(200),
    row_count   BIGINT        NOT NULL,
    a           NUMERIC(24, 6),
    b           NUMERIC(24, 6)
);
CREATE INDEX idx_measure_daily ON measure_daily (tenant_id, measure_key, day);

CREATE TABLE measure_touched (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id   UUID        NOT NULL,                   -- without a foreign key: this is written with every change of a record and must not wait for anything
    measure_key VARCHAR(60) NOT NULL,
    day         DATE                                    -- null: something changed that belongs to many days, such as the depot of a tank. All sums of the measure are made again
);
CREATE INDEX idx_measure_touched ON measure_touched (tenant_id, measure_key, day);

CREATE FUNCTION measure_zone(t uuid) RETURNS text LANGUAGE sql STABLE AS $$ SELECT COALESCE((SELECT NULLIF(time_zone, '') FROM tenants WHERE id = t), 'Africa/Johannesburg') $$;

-- One function for all tables. A statement that changes many rows adds each day once.
CREATE FUNCTION measure_touch() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE rows_of text; source text;
BEGIN
    -- After an update both the old and the new day count, and only rows in which something changed that a measure uses.
    source := CASE TG_OP WHEN 'INSERT' THEN 'SELECT * FROM new_rows' WHEN 'DELETE' THEN 'SELECT * FROM old_rows' ELSE
        '(SELECT * FROM new_rows n WHERE NOT EXISTS (SELECT 1 FROM old_rows o WHERE ' || TG_ARGV[0] || ')) UNION ALL (SELECT * FROM old_rows o WHERE NOT EXISTS (SELECT 1 FROM new_rows n WHERE ' || TG_ARGV[0] || '))' END;
    rows_of := CASE TG_TABLE_NAME
        WHEN 'fuel_deliveries' THEN 'SELECT r.tenant_id, ''fuel.margin'' AS k, (r.delivered_at::timestamptz AT TIME ZONE measure_zone(r.tenant_id))::date AS d FROM r WHERE r.delivered_at IS NOT NULL'
        WHEN 'fuel_dispatches' THEN 'SELECT r.tenant_id, ''fuel.margin'', (r.dispatched_at::timestamptz AT TIME ZONE measure_zone(r.tenant_id))::date FROM r'
        WHEN 'invoices' THEN 'SELECT r.tenant_id, ''invoicing.sales'' AS k, (r.issued_at::timestamptz AT TIME ZONE measure_zone(r.tenant_id))::date AS d FROM r WHERE r.issued_at IS NOT NULL
                              UNION ALL SELECT r.tenant_id, ''invoicing.sales'', (c.issued_at::timestamptz AT TIME ZONE measure_zone(r.tenant_id))::date FROM r JOIN credit_notes c ON c.invoice_id = r.id WHERE c.issued_at IS NOT NULL'
        WHEN 'credit_notes' THEN 'SELECT r.tenant_id, ''invoicing.sales'', (r.issued_at::timestamptz AT TIME ZONE measure_zone(r.tenant_id))::date FROM r WHERE r.issued_at IS NOT NULL'
        WHEN 'acc_journal_entries' THEN 'SELECT r.tenant_id, k.k, r.entry_date FROM r CROSS JOIN (VALUES (''accounting.profit''), (''accounting.vat-due'')) k (k)'
        WHEN 'acc_journal_lines' THEN 'SELECT r.tenant_id, k.k, e.entry_date FROM r JOIN acc_journal_entries e ON e.id = r.journal_entry_id CROSS JOIN (VALUES (''accounting.profit''), (''accounting.vat-due'')) k (k)'
        END;
    EXECUTE 'WITH r AS (' || source || ') INSERT INTO measure_touched (tenant_id, measure_key, day) SELECT DISTINCT * FROM (' || rows_of || ') x';
    RETURN NULL;
END $$;

-- Something that belongs to many days changed. The mark takes effect with the change itself; until the job has made the sums again the records are read.
CREATE FUNCTION measure_reset() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO measure_touched (tenant_id, measure_key, day) SELECT (to_jsonb(NEW) ->> (CASE WHEN TG_TABLE_NAME = 'tenants' THEN 'id' ELSE 'tenant_id' END))::uuid, k, NULL FROM unnest(string_to_array(TG_ARGV[0], ',')) k;
    RETURN NULL;
END $$;

DO $$
DECLARE x record;
BEGIN
    FOR x IN SELECT * FROM (VALUES
        ('fuel_deliveries', 'tenant_id tank_id fuel_type status delivered_at litres_delivered total_amount cost_per_litre_at_sale deleted_at'),
        ('fuel_dispatches', 'tenant_id tank_id dispatched_at litres_dispensed price_per_litre cost_per_litre_at_sale deleted_at reversed_at'),
        ('invoices', 'tenant_id branch_id issued_at status subtotal deleted_at'),
        ('credit_notes', 'tenant_id invoice_id issued_at status subtotal'),
        ('acc_journal_entries', 'tenant_id entry_date status deleted_at'),
        ('acc_journal_lines', 'tenant_id journal_entry_id account_id debit_amount credit_amount')) v (t, used)
    LOOP
        EXECUTE format('CREATE TRIGGER measure_touch_ins AFTER INSERT ON %I REFERENCING NEW TABLE AS new_rows FOR EACH STATEMENT EXECUTE FUNCTION measure_touch()', x.t);
        EXECUTE format('CREATE TRIGGER measure_touch_del AFTER DELETE ON %I REFERENCING OLD TABLE AS old_rows FOR EACH STATEMENT EXECUTE FUNCTION measure_touch()', x.t);
        EXECUTE format('CREATE TRIGGER measure_touch_upd AFTER UPDATE ON %I REFERENCING OLD TABLE AS old_rows NEW TABLE AS new_rows FOR EACH STATEMENT EXECUTE FUNCTION measure_touch(%L)', x.t,
            'o.id = n.id' || (SELECT string_agg(format(' AND o.%1$I IS NOT DISTINCT FROM n.%1$I', c), '') FROM unnest(string_to_array(x.used, ' ')) c));
    END LOOP;
END $$;

CREATE TRIGGER measure_reset AFTER UPDATE OF depot_id, fuel_type ON fuel_tanks FOR EACH ROW WHEN (OLD.depot_id IS DISTINCT FROM NEW.depot_id OR OLD.fuel_type IS DISTINCT FROM NEW.fuel_type) EXECUTE FUNCTION measure_reset('fuel.margin');
CREATE TRIGGER measure_reset AFTER UPDATE OF name ON inv_branch FOR EACH ROW WHEN (OLD.name IS DISTINCT FROM NEW.name) EXECUTE FUNCTION measure_reset('invoicing.sales');
CREATE TRIGGER measure_reset AFTER UPDATE OF account_type, account_code, opening_balance ON acc_accounts FOR EACH ROW
    WHEN (OLD.account_type IS DISTINCT FROM NEW.account_type OR OLD.account_code IS DISTINCT FROM NEW.account_code OR OLD.opening_balance IS DISTINCT FROM NEW.opening_balance) EXECUTE FUNCTION measure_reset('accounting.profit,accounting.vat-due');
CREATE TRIGGER measure_reset_new AFTER INSERT ON acc_accounts FOR EACH ROW WHEN (NEW.account_code IN ('2100', '1300')) EXECUTE FUNCTION measure_reset('accounting.vat-due');
CREATE TRIGGER measure_reset AFTER UPDATE OF time_zone ON tenants FOR EACH ROW WHEN (OLD.time_zone IS DISTINCT FROM NEW.time_zone) EXECUTE FUNCTION measure_reset('fuel.margin,invoicing.sales,accounting.profit,accounting.vat-due');

INSERT INTO hf_rls_tables (table_name, module) SELECT t, 'platform' FROM unnest(ARRAY['home_layouts', 'measure_schedules', 'measure_schedule_people', 'measure_reports', 'measure_report_parts', 'measure_daily', 'measure_ranges', 'measure_touched']) t ON CONFLICT (table_name) DO NOTHING;
