-- POS phase 2E. Re-runnable. The unit cost of an item at the moment it was sold, kept on the sale line.
-- Empty (NULL) for every line sold before this, and for items with no usable cost: "unknown", never a guess.
ALTER TABLE pos_transaction_items ADD COLUMN IF NOT EXISTS unit_cost NUMERIC(15,4);
