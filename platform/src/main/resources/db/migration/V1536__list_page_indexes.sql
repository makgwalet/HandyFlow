-- V1536: the order of the large lists, so that a page is read and not the whole list (audit finding H16).
-- Lists that are sorted by their own number (documents, attempts, completions, locations, items) already have that index.
--
-- CONCURRENTLY: people can keep saving while an index builds. It cannot run inside a transaction, so this file has a .conf file beside it.
-- A build that is interrupted leaves an unusable index behind, so each one is dropped first; that makes this file safe to run again.
-- What each one costs and brings, on realistic numbers of rows: docs/platform/INDEXES_V1535_V1536.md
--
-- ROLLBACK:
--   DROP INDEX CONCURRENTLY IF EXISTS idx_clinic_claims_page;
--   DROP INDEX CONCURRENTLY IF EXISTS idx_hr_overtime_claims_page;
--   DROP INDEX CONCURRENTLY IF EXISTS idx_sc_inventory_page;
--   DROP INDEX CONCURRENTLY IF EXISTS idx_collagency_trust_page;
--   DROP INDEX CONCURRENTLY IF EXISTS idx_collagency_debtors_page;
--   DROP INDEX CONCURRENTLY IF EXISTS idx_time_entries_waiting;
--   DROP INDEX CONCURRENTLY IF EXISTS idx_clinic_lab_results_page;
--   DROP INDEX CONCURRENTLY IF EXISTS idx_clinic_payments_page;
--   DROP INDEX CONCURRENTLY IF EXISTS idx_security_shifts_page;
--   DROP INDEX CONCURRENTLY IF EXISTS idx_customers_newest;
--   DROP INDEX CONCURRENTLY IF EXISTS idx_trainprov_learners_page;
--   DROP INDEX CONCURRENTLY IF EXISTS idx_trainprov_enrolments_page;
--   DROP INDEX CONCURRENTLY IF EXISTS idx_trainprov_applications_page;
--   DROP INDEX CONCURRENTLY IF EXISTS idx_trainprov_funding_page;
--   DELETE FROM flyway_schema_history WHERE version = '1536';

DROP INDEX CONCURRENTLY IF EXISTS idx_clinic_claims_page;
CREATE INDEX CONCURRENTLY idx_clinic_claims_page ON clinic_claims (tenant_id, created_at, id);

DROP INDEX CONCURRENTLY IF EXISTS idx_hr_overtime_claims_page;
CREATE INDEX CONCURRENTLY idx_hr_overtime_claims_page ON hr_overtime_claims (tenant_id, work_date, id);

DROP INDEX CONCURRENTLY IF EXISTS idx_sc_inventory_page;
CREATE INDEX CONCURRENTLY idx_sc_inventory_page ON sc_inventory (tenant_id, created_at, id);

DROP INDEX CONCURRENTLY IF EXISTS idx_collagency_trust_page;
CREATE INDEX CONCURRENTLY idx_collagency_trust_page ON collagency_trust_transactions (tenant_id, client_id, transaction_date, created_at, id);

DROP INDEX CONCURRENTLY IF EXISTS idx_collagency_debtors_page;
CREATE INDEX CONCURRENTLY idx_collagency_debtors_page ON collagency_debtor_accounts (tenant_id, client_id, placed_date, id) WHERE deleted_at IS NULL;

DROP INDEX CONCURRENTLY IF EXISTS idx_time_entries_waiting;
CREATE INDEX CONCURRENTLY idx_time_entries_waiting ON time_entries (tenant_id, entry_date, id) WHERE status = 'SUBMITTED';

DROP INDEX CONCURRENTLY IF EXISTS idx_clinic_lab_results_page;
CREATE INDEX CONCURRENTLY idx_clinic_lab_results_page ON clinic_lab_results (tenant_id, received_at, id);

DROP INDEX CONCURRENTLY IF EXISTS idx_clinic_payments_page;
CREATE INDEX CONCURRENTLY idx_clinic_payments_page ON clinic_payments (tenant_id, recorded_at, id);

DROP INDEX CONCURRENTLY IF EXISTS idx_security_shifts_page;
CREATE INDEX CONCURRENTLY idx_security_shifts_page ON security_shifts (tenant_id, start_at, id) WHERE deleted_at IS NULL;

DROP INDEX CONCURRENTLY IF EXISTS idx_customers_newest;
CREATE INDEX CONCURRENTLY idx_customers_newest ON customers (tenant_id, created_at, id) WHERE deleted_at IS NULL;

DROP INDEX CONCURRENTLY IF EXISTS idx_trainprov_learners_page;
CREATE INDEX CONCURRENTLY idx_trainprov_learners_page ON trainprov_learners (tenant_id, surname, first_names, id);

DROP INDEX CONCURRENTLY IF EXISTS idx_trainprov_enrolments_page;
CREATE INDEX CONCURRENTLY idx_trainprov_enrolments_page ON trainprov_learner_enrolments (tenant_id, created_at, id);

DROP INDEX CONCURRENTLY IF EXISTS idx_trainprov_applications_page;
CREATE INDEX CONCURRENTLY idx_trainprov_applications_page ON trainprov_learner_applications (tenant_id, created_at, id);

DROP INDEX CONCURRENTLY IF EXISTS idx_trainprov_funding_page;
CREATE INDEX CONCURRENTLY idx_trainprov_funding_page ON trainprov_enrolment_funding (tenant_id, funded_from, created_at, id);
