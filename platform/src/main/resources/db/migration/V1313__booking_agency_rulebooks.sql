-- Client rulebook: what the agency's agents say and do for one client (greeting, closing, booking rules, FAQs, escalation contacts).
-- Versioned. One version can be open (draft, sent to the client, or sent back with changes asked) and one approved version is current.
CREATE TABLE IF NOT EXISTS booka_rulebooks (
    id               uuid PRIMARY KEY,
    tenant_id        uuid NOT NULL,
    client_id        uuid NOT NULL,
    version          integer NOT NULL,
    status           varchar(15) NOT NULL DEFAULT 'DRAFT',
    greeting         text NOT NULL DEFAULT '',
    closing          text NOT NULL DEFAULT '',
    booking_rules    text NOT NULL DEFAULT '',
    faqs             jsonb NOT NULL DEFAULT '[]'::jsonb,
    contacts         jsonb NOT NULL DEFAULT '[]'::jsonb,
    created_by_name  varchar(200),
    created_at       timestamptz NOT NULL DEFAULT now(),
    updated_by_name  varchar(200),
    updated_at       timestamptz NOT NULL DEFAULT now(),
    sent_at          timestamptz,
    sent_by_name     varchar(200),
    decided_at       timestamptz,
    decided_by       varchar(255),
    decided_via      varchar(10),
    decision_note    text,
    CONSTRAINT ck_booka_rulebook_status CHECK (status IN ('DRAFT','SENT','CHANGES_ASKED','APPROVED','SUPERSEDED')),
    CONSTRAINT ck_booka_rulebook_via CHECK (decided_via IS NULL OR decided_via IN ('PORTAL','STAFF')),
    CONSTRAINT ck_booka_rulebook_version CHECK (version >= 1),
    CONSTRAINT uq_booka_rulebook_version UNIQUE (client_id, version)
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_booka_rulebook_one_approved ON booka_rulebooks (client_id) WHERE status = 'APPROVED';
CREATE UNIQUE INDEX IF NOT EXISTS uq_booka_rulebook_one_open ON booka_rulebooks (client_id) WHERE status IN ('DRAFT','SENT','CHANGES_ASKED');
CREATE INDEX IF NOT EXISTS idx_booka_rulebooks_client ON booka_rulebooks (tenant_id, client_id, version DESC);
