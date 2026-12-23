-- Insurance Brokerage: a client link may also show the client's fees. Off for every link made so far; staff choose it when making a link.
ALTER TABLE insbrok_client_links ADD COLUMN IF NOT EXISTS show_fees BOOLEAN NOT NULL DEFAULT FALSE;
