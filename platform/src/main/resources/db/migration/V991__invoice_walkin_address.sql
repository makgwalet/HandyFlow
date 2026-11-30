-- V991: a walk-in customer's address on an invoice. A tax invoice above R 5,000 must show the customer's address, and a walk-in had nowhere to put one.
ALTER TABLE invoices ADD COLUMN IF NOT EXISTS walkin_client_address VARCHAR(500);
