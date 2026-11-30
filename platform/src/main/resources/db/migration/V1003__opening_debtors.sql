-- Opening debtors brought over from the previous system. These invoices are issued but never posted to the ledger.
CREATE TABLE inv_opening_import (
    id            UUID         NOT NULL DEFAULT gen_random_uuid(),
    tenant_id     UUID         NOT NULL,
    created_at    TIMESTAMP    NOT NULL DEFAULT now(),
    created_by    UUID,
    invoice_count INT          NOT NULL,
    total         NUMERIC(15,2) NOT NULL,
    CONSTRAINT pk_inv_opening_import PRIMARY KEY (id)
);

CREATE TABLE inv_opening_invoice (
    tenant_id  UUID NOT NULL,
    invoice_id UUID NOT NULL,
    import_id  UUID NOT NULL,
    CONSTRAINT pk_inv_opening_invoice PRIMARY KEY (tenant_id, invoice_id),
    CONSTRAINT fk_inv_opening_invoice_import FOREIGN KEY (import_id) REFERENCES inv_opening_import(id)
);
CREATE INDEX idx_inv_opening_invoice_import ON inv_opening_invoice(import_id);
