-- Every quote needs a public link token. Quote.create() never set one, so every quote created after V135
-- was emailed a link ending in /q/null. Give each of them one now.
UPDATE quotes SET public_access_token = gen_random_uuid() WHERE public_access_token IS NULL;

-- What the client types on the public page: their name (the acceptance) and, if they decline, why.
ALTER TABLE quotes ADD COLUMN IF NOT EXISTS accepted_by_name VARCHAR(200);
ALTER TABLE quotes ADD COLUMN IF NOT EXISTS rejection_reason VARCHAR(500);
