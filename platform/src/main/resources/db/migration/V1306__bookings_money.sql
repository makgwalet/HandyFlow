-- Bookings money: does the price on a service include VAT? Used when a booking is turned into a draft invoice.
-- Prices in South African shops are normally shown with VAT, so the default is yes. A business that is not VAT registered is unaffected.
CREATE TABLE IF NOT EXISTS booking_money_settings (
    tenant_id          UUID PRIMARY KEY,
    prices_include_vat BOOLEAN     NOT NULL DEFAULT TRUE,
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT now()
);
