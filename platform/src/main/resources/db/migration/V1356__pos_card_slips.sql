-- G8: a numbered till slip for every gift card sale (OD-13). Re-runnable. Its own number series (GCS-000001), separate from POS sale numbers, so a card sale
-- never uses or disturbs a sale number. The slip carries the masked card only, never the code.
CREATE TABLE IF NOT EXISTS pos_card_slip_counters (
    tenant_id   UUID   NOT NULL PRIMARY KEY,
    last_number BIGINT NOT NULL DEFAULT 0 CHECK (last_number >= 0)
);

CREATE TABLE IF NOT EXISTS pos_card_slips (
    id               UUID          NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id        UUID          NOT NULL,
    card_id          UUID          NOT NULL REFERENCES pos_cards(id),
    slip_number      VARCHAR(20)   NOT NULL,
    issued_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    cashier_id       UUID,
    cashier_name     VARCHAR(255),
    payment_method   VARCHAR(10)   NOT NULL,
    amount           NUMERIC(15,2) NOT NULL,
    amount_tendered  NUMERIC(15,2),
    change_given     NUMERIC(15,2),
    reference        VARCHAR(100),
    print_count      INT           NOT NULL DEFAULT 0,
    last_printed_at  TIMESTAMPTZ,
    last_printed_by  UUID,
    CONSTRAINT uq_pos_card_slips_number UNIQUE (tenant_id, slip_number),
    CONSTRAINT uq_pos_card_slips_card   UNIQUE (card_id),
    CONSTRAINT ck_pos_card_slips_method CHECK (payment_method IN ('CASH', 'CARD', 'EFT')),
    CONSTRAINT ck_pos_card_slips_amount CHECK (amount > 0),
    CONSTRAINT ck_pos_card_slips_prints CHECK (print_count >= 0)
);
