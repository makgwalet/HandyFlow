-- A signer's decline now ends the contract as DECLINED (it used to stay SENT for ever). The original column check (V21) listed only
-- the first seven statuses, so it is replaced by one that also lists WITHDRAWN (V786) and DECLINED. Whatever name an older
-- database gave the check, any check on contracts that lists UNDER_REVIEW is dropped first.
DO $$
DECLARE r RECORD;
BEGIN
    FOR r IN SELECT conname FROM pg_constraint
             WHERE conrelid = 'contracts'::regclass AND contype = 'c' AND pg_get_constraintdef(oid) LIKE '%UNDER_REVIEW%'
    LOOP
        EXECUTE 'ALTER TABLE contracts DROP CONSTRAINT ' || quote_ident(r.conname);
    END LOOP;
END $$;

ALTER TABLE contracts ADD CONSTRAINT contracts_status_check
    CHECK (status IN ('DRAFT','UNDER_REVIEW','SENT','SIGNED','WITHDRAWN','DECLINED','EXPIRED','TERMINATED','ARCHIVED'));

-- Contracts that are stuck SENT although a signer already declined (the old behaviour): close them and cancel their open links.
UPDATE contracts c SET status = 'DECLINED', updated_at = now()
 WHERE c.status = 'SENT' AND c.deleted_at IS NULL
   AND EXISTS (SELECT 1 FROM contract_parties p WHERE p.contract_id = c.id AND p.signing_status = 'DECLINED');
UPDATE contract_signing_tokens t SET revoked_at = now()
 WHERE t.revoked_at IS NULL AND t.used_at IS NULL
   AND EXISTS (SELECT 1 FROM contracts c WHERE c.id = t.contract_id AND c.status = 'DECLINED');
