-- PR-16: lease signing. The landlord (owner) and the tenant both sign, each with an SMS one-time code and a drawn signature.
-- This is simple electronic signing, not an advanced electronic signature. Signing links are stored as hashes only.

ALTER TABLE property_settings ADD COLUMN IF NOT EXISTS lease_terms_text TEXT;       -- the company's own lease terms (its attorney's text); printed in every lease document

CREATE TABLE IF NOT EXISTS lease_documents (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id          UUID         NOT NULL,
    lease_id           UUID         NOT NULL REFERENCES leases(id),
    version            INTEGER      NOT NULL,
    kind               VARCHAR(12)  NOT NULL DEFAULT 'LEASE',     -- LEASE (the first document) or AMENDMENT
    status             VARCHAR(12)  NOT NULL DEFAULT 'DRAFT',     -- DRAFT, SENT, EXECUTED, SUPERSEDED, VOID
    title              VARCHAR(200) NOT NULL,
    content            TEXT         NOT NULL,                      -- the exact text and terms that are signed, as JSON
    content_hash       VARCHAR(64)  NOT NULL,                      -- SHA-256 of content
    amendment_note     TEXT,
    executed_at        TIMESTAMPTZ,
    executed_pdf_key   VARCHAR(400),
    executed_pdf_hash  VARCHAR(64),
    created_by         UUID,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT chk_lease_doc_status CHECK (status IN ('DRAFT','SENT','EXECUTED','SUPERSEDED','VOID')),
    CONSTRAINT chk_lease_doc_kind CHECK (kind IN ('LEASE','AMENDMENT')),
    CONSTRAINT uq_lease_doc_version UNIQUE (lease_id, version)
);
CREATE INDEX IF NOT EXISTS idx_lease_docs_lease ON lease_documents (tenant_id, lease_id, version DESC);

CREATE TABLE IF NOT EXISTS lease_signers (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id        UUID         NOT NULL,
    document_id      UUID         NOT NULL REFERENCES lease_documents(id),
    role             VARCHAR(10)  NOT NULL,                        -- LANDLORD, TENANT
    sort_order       INTEGER      NOT NULL,
    name             VARCHAR(200) NOT NULL,
    email            VARCHAR(200),
    phone            VARCHAR(40),
    status           VARCHAR(10)  NOT NULL DEFAULT 'PENDING',      -- PENDING, INVITED, SIGNED
    token_hash       VARCHAR(64),                                  -- SHA-256 of the link's token; the token itself is never stored
    token_expires_at TIMESTAMPTZ,
    otp_hash         VARCHAR(64),
    otp_expires_at   TIMESTAMPTZ,
    otp_attempts     INTEGER      NOT NULL DEFAULT 0,
    otp_sent_count   INTEGER      NOT NULL DEFAULT 0,
    invited_at       TIMESTAMPTZ,
    signed_at        TIMESTAMPTZ,
    signed_name      VARCHAR(200),
    signer_ip        VARCHAR(64),
    signer_agent     VARCHAR(400),
    signature_png    BYTEA,
    signature_hash   VARCHAR(64),
    CONSTRAINT chk_lease_signer_role CHECK (role IN ('LANDLORD','TENANT')),
    CONSTRAINT chk_lease_signer_status CHECK (status IN ('PENDING','INVITED','SIGNED')),
    CONSTRAINT uq_lease_signer_role UNIQUE (document_id, role)
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_lease_signer_token ON lease_signers (token_hash) WHERE token_hash IS NOT NULL;

-- Every step of signing, added once and never changed.
CREATE TABLE IF NOT EXISTS lease_signing_events (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID         NOT NULL,
    document_id UUID         NOT NULL,
    signer_id   UUID,
    event       VARCHAR(30)  NOT NULL,       -- PREPARED, INVITED, REVOKED, OTP_SENT, OTP_FAILED, VIEWED, SIGNED, EXECUTED, VOIDED
    detail      TEXT,
    ip          VARCHAR(64),
    agent       VARCHAR(400),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_lease_sign_events_doc ON lease_signing_events (document_id, created_at);

-- Executed documents and the evidence are immutable. An executed document may only move to SUPERSEDED (when an amendment is executed);
-- its content, hashes and stored PDF can never change, and it can never be deleted.
CREATE OR REPLACE FUNCTION lease_documents_guard() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        IF OLD.status IN ('EXECUTED','SUPERSEDED') THEN RAISE EXCEPTION 'An executed lease document cannot be deleted'; END IF;
        RETURN OLD;
    END IF;
    IF OLD.status IN ('EXECUTED','SUPERSEDED') THEN
        IF NEW.content IS DISTINCT FROM OLD.content OR NEW.content_hash IS DISTINCT FROM OLD.content_hash OR NEW.executed_pdf_key IS DISTINCT FROM OLD.executed_pdf_key
           OR NEW.executed_pdf_hash IS DISTINCT FROM OLD.executed_pdf_hash OR NEW.executed_at IS DISTINCT FROM OLD.executed_at OR NEW.version IS DISTINCT FROM OLD.version
           OR NEW.lease_id IS DISTINCT FROM OLD.lease_id OR NEW.title IS DISTINCT FROM OLD.title THEN
            RAISE EXCEPTION 'An executed lease document cannot be changed. Make an amendment instead.';
        END IF;
        IF NOT (OLD.status = NEW.status OR (OLD.status = 'EXECUTED' AND NEW.status = 'SUPERSEDED')) THEN
            RAISE EXCEPTION 'An executed lease document can only be superseded by an amendment';
        END IF;
    END IF;
    RETURN NEW;
END $$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_lease_documents_guard ON lease_documents;
CREATE TRIGGER trg_lease_documents_guard BEFORE UPDATE OR DELETE ON lease_documents FOR EACH ROW EXECUTE FUNCTION lease_documents_guard();

CREATE OR REPLACE FUNCTION lease_signing_events_guard() RETURNS trigger AS $$
BEGIN RAISE EXCEPTION 'Signing evidence cannot be changed or deleted'; END $$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_lease_signing_events_guard ON lease_signing_events;
CREATE TRIGGER trg_lease_signing_events_guard BEFORE UPDATE OR DELETE ON lease_signing_events FOR EACH ROW EXECUTE FUNCTION lease_signing_events_guard();

-- A signed signer row keeps its signature, time and place: once SIGNED these cannot be changed.
CREATE OR REPLACE FUNCTION lease_signers_guard() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        IF OLD.status = 'SIGNED' THEN RAISE EXCEPTION 'A signed signature cannot be deleted'; END IF;
        RETURN OLD;
    END IF;
    IF OLD.status = 'SIGNED' AND (NEW.status <> 'SIGNED' OR NEW.signature_png IS DISTINCT FROM OLD.signature_png OR NEW.signature_hash IS DISTINCT FROM OLD.signature_hash
       OR NEW.signed_at IS DISTINCT FROM OLD.signed_at OR NEW.signed_name IS DISTINCT FROM OLD.signed_name OR NEW.signer_ip IS DISTINCT FROM OLD.signer_ip) THEN
        RAISE EXCEPTION 'A signed signature cannot be changed';
    END IF;
    RETURN NEW;
END $$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_lease_signers_guard ON lease_signers;
CREATE TRIGGER trg_lease_signers_guard BEFORE UPDATE OR DELETE ON lease_signers FOR EACH ROW EXECUTE FUNCTION lease_signers_guard();
