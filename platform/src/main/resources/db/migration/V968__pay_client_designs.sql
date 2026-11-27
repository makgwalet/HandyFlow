-- One look per client for payslips and tax certificate copies. Colours, paper, print size, footer text, optional sections.
CREATE TABLE IF NOT EXISTS pay_client_designs (
    id                      UUID PRIMARY KEY,
    tenant_id               UUID NOT NULL,
    pay_client_id           UUID NOT NULL REFERENCES pay_clients(id),
    accent                  VARCHAR(7) NOT NULL DEFAULT '#1F3A5F',
    paper                   VARCHAR(2) NOT NULL DEFAULT 'A4',
    font_size               VARCHAR(6) NOT NULL DEFAULT 'NORMAL',
    footer                  VARCHAR(200),
    employer_contributions  BOOLEAN NOT NULL DEFAULT TRUE,
    leave_balances          BOOLEAN NOT NULL DEFAULT FALSE,
    tax_references          BOOLEAN NOT NULL DEFAULT TRUE,
    bank_details            BOOLEAN NOT NULL DEFAULT FALSE,
    updated_by              UUID,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    version                 BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_pay_client_designs UNIQUE (pay_client_id),
    CONSTRAINT ck_pay_client_designs_accent CHECK (accent ~ '^#[0-9A-Fa-f]{6}$'),
    CONSTRAINT ck_pay_client_designs_paper CHECK (paper IN ('A4','A5')),
    CONSTRAINT ck_pay_client_designs_font CHECK (font_size IN ('NORMAL','LARGE'))
);
