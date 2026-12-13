-- Contract PDF redesign (was V1103 in the redesign zip; renumbered because V1103 is taken).
--
-- 1. A short verification code per contract, printed on the PDF's certificate of completion and its QR code. Anyone holding a
--    copy enters it at /verify-contract to see the contract's current status and fingerprint. It is the first 16 hex characters of
--    SHA-256(contract id || ':' || body hash), set when the text is locked for signing (ContractVerification.codeFor computes the
--    same value in Java). Derived from the random contract id, so it cannot be guessed from the contract number or text.
-- (The catalogue wording is changed by V1284.)

ALTER TABLE contracts ADD COLUMN IF NOT EXISTS verify_code VARCHAR(16);

UPDATE contracts
   SET verify_code = upper(substr(encode(sha256(convert_to(id::text || ':' || body_hash, 'UTF8')), 'hex'), 1, 16))
 WHERE verify_code IS NULL
   AND body_hash IS NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS ux_contracts_verify_code ON contracts (verify_code) WHERE verify_code IS NOT NULL;
