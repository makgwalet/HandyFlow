-- Insurance Brokerage: the people around a client (directors, trustees, spouse, contacts) and groups of related clients.
-- No identity numbers are kept here on purpose: a person is a name, a role and contact details. A person who stops being relevant is ended
-- on a date, not deleted.
CREATE TABLE IF NOT EXISTS insbrok_client_contacts (
    id                    UUID PRIMARY KEY,
    tenant_id             UUID NOT NULL,
    client_id             UUID NOT NULL,
    full_name             VARCHAR(200) NOT NULL,
    role                  VARCHAR(30)  NOT NULL,
    email                 VARCHAR(200),
    phone                 VARCHAR(30),
    preferred_channel     VARCHAR(20),
    is_primary            BOOLEAN NOT NULL DEFAULT FALSE,
    authorised_to_instruct BOOLEAN NOT NULL DEFAULT FALSE,
    notes                 VARCHAR(1000),
    ended_on              DATE,
    created_by            UUID,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_insbrok_contacts_client ON insbrok_client_contacts (tenant_id, client_id);

CREATE TABLE IF NOT EXISTS insbrok_client_groups (
    id         UUID PRIMARY KEY,
    tenant_id  UUID NOT NULL,
    name       VARCHAR(120) NOT NULL,
    group_type VARCHAR(20)  NOT NULL,
    created_by UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_insbrok_groups_tenant ON insbrok_client_groups (tenant_id);

CREATE TABLE IF NOT EXISTS insbrok_client_group_members (
    group_id    UUID NOT NULL,
    tenant_id   UUID NOT NULL,
    client_id   UUID NOT NULL,
    member_role VARCHAR(20) NOT NULL,
    added_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (group_id, client_id)
);
CREATE INDEX IF NOT EXISTS idx_insbrok_group_members_client ON insbrok_client_group_members (tenant_id, client_id);
