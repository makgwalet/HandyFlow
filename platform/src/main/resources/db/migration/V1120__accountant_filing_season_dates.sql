-- ACCT-19: ITR12 (individuals, sole proprietors) and ITR12T (trusts) are due on dates SARS gazettes each year,
-- so they live in a table the practice can update, not in code. A year with no row simply generates no ITR12/ITR12T deadline.
ALTER TABLE acc_tax_deadlines DROP CONSTRAINT IF EXISTS acc_tax_deadlines_deadline_type_check;
ALTER TABLE acc_tax_deadlines ADD CONSTRAINT acc_tax_deadlines_deadline_type_check CHECK (deadline_type IN (
    'VAT201','ITR14','ITR12','ITR12T','IRP6_P1','IRP6_P2','IRP6_P3','EMP201','EMP501','CIPC_RETURN','OTHER'));

CREATE TABLE IF NOT EXISTS acc_filing_season_dates (
    tax_year    INTEGER NOT NULL,
    filing_type VARCHAR(20) NOT NULL CHECK (filing_type IN ('ITR12_NONPROV', 'ITR12_PROV', 'ITR12T')),
    closes_on   DATE NOT NULL,
    source_note VARCHAR(200),
    PRIMARY KEY (tax_year, filing_type)
);

-- 2025 assessment year (closed Jan 2026) and 2026 (SARS filing season notices, 2026).
INSERT INTO acc_filing_season_dates (tax_year, filing_type, closes_on, source_note) VALUES
    (2025, 'ITR12_PROV', DATE '2026-01-19', 'SARS monthly digest, January 2026'),
    (2025, 'ITR12T',     DATE '2026-01-19', 'SARS monthly digest, January 2026'),
    (2026, 'ITR12_NONPROV', DATE '2026-10-23', 'SARS Filing Season 2026'),
    (2026, 'ITR12_PROV',    DATE '2027-01-22', 'SARS Filing Season 2026'),
    (2026, 'ITR12T',        DATE '2027-01-22', 'SARS Trust Filing Season 2026 (Government Gazette)')
ON CONFLICT (tax_year, filing_type) DO NOTHING;
