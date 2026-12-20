-- V1405: renewals and rent increases can need a second person's approval, like other rent changes (PR-14).
DO $$
DECLARE c TEXT;
BEGIN
    SELECT conname INTO c FROM pg_constraint
     WHERE conrelid = 'property_approvals'::regclass AND contype = 'c' AND pg_get_constraintdef(oid) LIKE '%RENT_CHANGE%' AND pg_get_constraintdef(oid) NOT LIKE '%ESCALATE%';
    IF c IS NOT NULL THEN EXECUTE 'ALTER TABLE property_approvals DROP CONSTRAINT ' || quote_ident(c); END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'property_approvals'::regclass AND conname = 'chk_property_approval_kind') THEN
        ALTER TABLE property_approvals ADD CONSTRAINT chk_property_approval_kind CHECK (kind IN ('WAIVER','REFUND','RENT_CHANGE','RENEW','ESCALATE'));
    END IF;
END $$;
