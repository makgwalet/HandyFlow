-- Audit Practice: high-value selection (every item at or above a threshold, plus a random draw from the rest) joins the other selection methods. Only the allowed list widens; existing samples are untouched. Re-runnable.
ALTER TABLE ap_samples DROP CONSTRAINT IF EXISTS ap_samples_selection_method_check;
ALTER TABLE ap_samples ADD CONSTRAINT ap_samples_selection_method_check CHECK (selection_method IN ('JUDGMENTAL', 'RANDOM', 'SYSTEMATIC', 'MONETARY_UNIT', 'HIGH_VALUE'));
