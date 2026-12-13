-- The module catalogue promised "ECTA compliant" signing. Whether a signature holds for a given contract is a legal question that
-- the product cannot answer, so the description now says only what the module does.
UPDATE module_catalogue
   SET description = 'Contract templates, OTP e-signing, signing audit trail, PDF generation'
 WHERE key = 'contracting' AND description LIKE '%ECTA%';
