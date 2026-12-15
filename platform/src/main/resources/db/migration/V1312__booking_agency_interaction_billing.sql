-- Booking Agency: bill for contacts handled (from the interaction log): contacts included in the retainer,
-- a fee for each contact above that, and an optional fee per minute handled. All optional.
ALTER TABLE booka_agency_clients ADD COLUMN IF NOT EXISTS included_interactions integer;
ALTER TABLE booka_agency_clients ADD COLUMN IF NOT EXISTS interaction_fee numeric(15,2);
ALTER TABLE booka_agency_clients ADD COLUMN IF NOT EXISTS minute_fee numeric(15,2);

DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_booka_agency_clients_interaction_billing') THEN
        ALTER TABLE booka_agency_clients ADD CONSTRAINT chk_booka_agency_clients_interaction_billing
            CHECK ((included_interactions IS NULL OR included_interactions >= 0) AND (interaction_fee IS NULL OR interaction_fee >= 0)
               AND (minute_fee IS NULL OR minute_fee >= 0)) NOT VALID;
    END IF;
END $$;
