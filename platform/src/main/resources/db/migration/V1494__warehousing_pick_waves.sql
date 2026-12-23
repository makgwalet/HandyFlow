-- Warehousing: pick waves. A wave groups several PENDING outbound orders of ONE client so they can be started together and walked as one combined pick list.
--
-- A wave is DRAFT until it is released. Releasing runs the existing start-picking for each order in the wave (same allocation, lots and back-orders as
-- starting one order by hand); if any order cannot start, nothing starts. The combined list is built from the orders' pick tasks and is only a guide:
-- picks are still recorded per order, as today. Only a DRAFT wave can be cancelled. An order is in at most one live wave at a time.
-- New tables only; nothing existing changes. Safe to run twice.

CREATE TABLE IF NOT EXISTS whse_pick_waves (
    id               UUID PRIMARY KEY,
    tenant_id        UUID         NOT NULL,
    number           VARCHAR(20)  NOT NULL,
    client_id        UUID         NOT NULL REFERENCES whse_clients (id),
    status           VARCHAR(12)  NOT NULL DEFAULT 'DRAFT',
    notes            VARCHAR(1000),
    allow_partial    BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by       UUID,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    released_by      UUID,
    released_at      TIMESTAMPTZ,
    cancelled_by     UUID,
    cancelled_at     TIMESTAMPTZ,
    CONSTRAINT uq_whse_wave_number UNIQUE (tenant_id, number),
    CONSTRAINT chk_whse_wave_status CHECK (status IN ('DRAFT', 'RELEASED', 'CANCELLED')),
    CONSTRAINT chk_whse_wave_released CHECK (status <> 'RELEASED' OR released_at IS NOT NULL),
    CONSTRAINT chk_whse_wave_cancelled CHECK (status <> 'CANCELLED' OR cancelled_at IS NOT NULL)
);
CREATE INDEX IF NOT EXISTS idx_whse_waves_status ON whse_pick_waves (tenant_id, status, created_at DESC);

CREATE TABLE IF NOT EXISTS whse_pick_wave_orders (
    wave_id     UUID        NOT NULL REFERENCES whse_pick_waves (id),
    tenant_id   UUID        NOT NULL,
    order_id    UUID        NOT NULL REFERENCES whse_outbound_orders (id),
    live        BOOLEAN     NOT NULL DEFAULT TRUE,
    added_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (wave_id, order_id)
);
-- One live wave per order: a cancelled wave (or a removed order) sets live = false so the order can join another wave.
CREATE UNIQUE INDEX IF NOT EXISTS uq_whse_wave_order_live ON whse_pick_wave_orders (tenant_id, order_id) WHERE live;
CREATE INDEX IF NOT EXISTS idx_whse_wave_orders_order ON whse_pick_wave_orders (order_id);
