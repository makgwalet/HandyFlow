-- Audit Practice: monetary-unit selection joins random and systematic. Only the allowed list of methods widens (and the column, since the new name is longer); existing samples are untouched. Re-runnable.
ALTER TABLE ap_samples ALTER COLUMN selection_method TYPE VARCHAR(20);
ALTER TABLE ap_samples DROP CONSTRAINT IF EXISTS ap_samples_selection_method_check;
ALTER TABLE ap_samples ADD CONSTRAINT ap_samples_selection_method_check CHECK (selection_method IN ('JUDGMENTAL', 'RANDOM', 'SYSTEMATIC', 'MONETARY_UNIT'));
