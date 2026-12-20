-- POS-1 (B1): a refund given as STORE_CREDIT (an exchange, or a card-paid sale given back as credit) is stored in
-- pos_transactions.payment_method, whose check since V41 did not allow it, so every such refund failed with a database error.
ALTER TABLE pos_transactions DROP CONSTRAINT IF EXISTS pos_transactions_payment_method_check;
ALTER TABLE pos_transactions ADD CONSTRAINT pos_transactions_payment_method_check
    CHECK (payment_method IN ('CASH','CARD','EFT','ACCOUNT','SPLIT','VOUCHER','STORE_CREDIT'));
