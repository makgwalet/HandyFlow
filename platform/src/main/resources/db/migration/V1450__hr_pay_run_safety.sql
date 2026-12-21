-- HR payroll safety (audit items 2.2 and 3.8).
--
-- 1. A company cannot have two pay runs for overlapping periods unless one is cancelled. The application refuses it with a clear message;
--    this trigger refuses it for any other route (a script, two requests at once). It is checked when a run is added, when its
--    period moves, or when a cancelled run is brought back. Runs that already overlap are left as they are, so the migration cannot fail on old data.
-- 2. The points to check from a calculation are kept per run, so reopening a run shows them again.

CREATE OR REPLACE FUNCTION hr_pay_runs_no_overlap() RETURNS trigger AS $$
BEGIN
    IF NEW.status <> 'CANCELLED' AND EXISTS (
        SELECT 1 FROM hr_pay_runs r
         WHERE r.tenant_id = NEW.tenant_id AND r.id <> NEW.id AND r.status <> 'CANCELLED'
           AND r.period_start <= NEW.period_end AND r.period_end >= NEW.period_start) THEN
        RAISE EXCEPTION 'Another pay run already covers part of the period % to %', NEW.period_start, NEW.period_end
            USING ERRCODE = '23P01';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_hr_pay_runs_no_overlap_ins ON hr_pay_runs;
CREATE TRIGGER trg_hr_pay_runs_no_overlap_ins BEFORE INSERT ON hr_pay_runs
    FOR EACH ROW EXECUTE FUNCTION hr_pay_runs_no_overlap();

DROP TRIGGER IF EXISTS trg_hr_pay_runs_no_overlap_upd ON hr_pay_runs;
CREATE TRIGGER trg_hr_pay_runs_no_overlap_upd BEFORE UPDATE ON hr_pay_runs
    FOR EACH ROW
    WHEN (OLD.period_start IS DISTINCT FROM NEW.period_start OR OLD.period_end IS DISTINCT FROM NEW.period_end
          OR (OLD.status = 'CANCELLED' AND NEW.status <> 'CANCELLED'))
    EXECUTE FUNCTION hr_pay_runs_no_overlap();

CREATE TABLE IF NOT EXISTS hr_pay_run_warnings (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID NOT NULL REFERENCES tenants(id),
    pay_run_id  UUID NOT NULL REFERENCES hr_pay_runs(id) ON DELETE CASCADE,
    position    INT  NOT NULL,
    message     TEXT NOT NULL,
    created_at  TIMESTAMP NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_hr_pay_run_warnings_run ON hr_pay_run_warnings (tenant_id, pay_run_id, position);
