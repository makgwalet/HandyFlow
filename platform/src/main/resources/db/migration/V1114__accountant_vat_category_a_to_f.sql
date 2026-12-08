-- SARS VAT categories are A to F. The old check only allowed A, B, C and E,
-- so a category D or F client could not be saved.
ALTER TABLE acc_clients DROP CONSTRAINT IF EXISTS acc_clients_vat_category_check;
ALTER TABLE acc_clients ADD CONSTRAINT acc_clients_vat_category_check
    CHECK (vat_category IS NULL OR vat_category IN ('A','B','C','D','E','F'));
ALTER TABLE accountant_profiles DROP CONSTRAINT IF EXISTS accountant_profiles_vat_category_check;
ALTER TABLE accountant_profiles ADD CONSTRAINT accountant_profiles_vat_category_check
    CHECK (vat_category IS NULL OR vat_category IN ('A','B','C','D','E','F'));
