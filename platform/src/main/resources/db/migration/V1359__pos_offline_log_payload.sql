-- O4: what an uploaded offline sale looked like when it was not saved as a sale (kept so a manager can deal with it by hand), and one row per sale id.
-- Re-runnable. The payload never holds a payment reference, card data or a customer: only items, prices, cash tendered, device times and numbers.
ALTER TABLE pos_offline_log ADD COLUMN IF NOT EXISTS payload TEXT;

-- A sale id is accepted at most once, and has at most one open exception. A repeat send is answered as a duplicate instead of logged again.
CREATE UNIQUE INDEX IF NOT EXISTS ux_pos_offline_log_accepted  ON pos_offline_log (tenant_id, client_transaction_id)
    WHERE result = 'ACCEPTED' AND client_transaction_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS ux_pos_offline_log_exception ON pos_offline_log (tenant_id, client_transaction_id)
    WHERE result = 'EXCEPTION' AND decision IS NULL AND client_transaction_id IS NOT NULL;
