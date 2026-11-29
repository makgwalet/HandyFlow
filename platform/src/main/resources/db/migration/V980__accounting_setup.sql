-- V980__accounting_setup.sql
--
-- Accounting set-up (audit finding 1.5): the financial year, the go-live date, and the bank's opening statement balance.
-- (Numbered high on purpose: V892-V899 went to other modules and payroll is still adding.)

-- One row per company that has changed a setting. No row means the defaults: financial year starts in January, no go-live date.
CREATE TABLE IF NOT EXISTS acc_settings (
    tenant_id                  UUID PRIMARY KEY REFERENCES tenants(id),
    financial_year_start_month SMALLINT NOT NULL DEFAULT 1 CHECK (financial_year_start_month BETWEEN 1 AND 12),
    go_live_date               DATE,
    updated_at                 TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_by                 UUID
);

-- What the bank statement showed when the books start. Set before any statement line is added; current_balance moves with it.
ALTER TABLE acc_bank_accounts
    ADD COLUMN IF NOT EXISTS opening_balance      NUMERIC(15,2) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS opening_balance_date DATE;
