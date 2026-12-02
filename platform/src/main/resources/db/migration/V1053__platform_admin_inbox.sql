-- Platform-admin inbox: HandyFlow support staff working INTERNAL Desk tickets across companies.
-- Everything here belongs to the platform, not to any company: a company's own Desk never reads these tables.

-- Who may use the inbox. A role on admin_users is not enough by itself; each person is switched on explicitly, and may
-- separately be allowed to open files companies attached to their tickets.
CREATE TABLE platform_inbox_grants (
    admin_user_id        UUID        NOT NULL REFERENCES admin_users(id),
    can_view_attachments BOOLEAN     NOT NULL DEFAULT FALSE,
    granted_by           UUID        REFERENCES admin_users(id),
    granted_at           TIMESTAMP   NOT NULL DEFAULT NOW(),
    revoked_at           TIMESTAMP,
    revoked_by           UUID        REFERENCES admin_users(id),
    CONSTRAINT pk_platform_inbox_grants PRIMARY KEY (admin_user_id)
);

-- Existing active SUPERADMIN and SUPPORT staff keep working. File access is NOT carried over: it is granted on purpose.
INSERT INTO platform_inbox_grants (admin_user_id, can_view_attachments)
SELECT id, FALSE FROM admin_users WHERE active = TRUE AND role IN ('SUPERADMIN', 'SUPPORT')
ON CONFLICT DO NOTHING;

-- Platform-side state of a ticket: who at HandyFlow has it and whether it has been escalated.
-- Kept apart from the ticket so the company never sees HandyFlow's internal routing.
CREATE TABLE platform_incident_state (
    ticket_id         UUID        NOT NULL,
    tenant_id         UUID        NOT NULL,
    assigned_admin_id UUID        REFERENCES admin_users(id),
    assigned_at       TIMESTAMP,
    escalation        VARCHAR(20) NOT NULL DEFAULT 'NONE' CHECK (escalation IN ('NONE', 'TIER2', 'ENGINEERING')),
    escalated_at      TIMESTAMP,
    escalated_by      UUID        REFERENCES admin_users(id),
    escalation_reason VARCHAR(1000),
    updated_at        TIMESTAMP   NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_platform_incident_state PRIMARY KEY (ticket_id)
);
CREATE INDEX idx_platform_incident_assigned  ON platform_incident_state (assigned_admin_id) WHERE assigned_admin_id IS NOT NULL;
CREATE INDEX idx_platform_incident_escalated ON platform_incident_state (escalation)        WHERE escalation <> 'NONE';

-- HandyFlow's own conversation about a ticket. Never shown to the company.
CREATE TABLE platform_incident_notes (
    id              UUID         NOT NULL DEFAULT gen_random_uuid(),
    ticket_id       UUID         NOT NULL,
    tenant_id       UUID         NOT NULL,
    author_admin_id UUID         NOT NULL REFERENCES admin_users(id),
    author_name     VARCHAR(255) NOT NULL,
    body            TEXT         NOT NULL,
    created_at      TIMESTAMP    NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_platform_incident_notes PRIMARY KEY (id)
);
CREATE INDEX idx_platform_incident_notes_ticket ON platform_incident_notes (ticket_id, created_at);

-- Every interaction by platform staff with a company's ticket, including looking at lists and opening files.
-- Append-only by convention: the application only ever inserts.
CREATE TABLE platform_inbox_access_log (
    id             UUID         NOT NULL DEFAULT gen_random_uuid(),
    admin_user_id  UUID         NOT NULL REFERENCES admin_users(id),
    admin_email    VARCHAR(255) NOT NULL,
    tenant_id      UUID,
    ticket_id      UUID,
    action         VARCHAR(30)  NOT NULL,
    reason         VARCHAR(1000),
    detail         VARCHAR(1000),
    ip_address     VARCHAR(45),
    created_at     TIMESTAMP    NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_platform_inbox_access_log PRIMARY KEY (id)
);
CREATE INDEX idx_platform_inbox_log_ticket ON platform_inbox_access_log (ticket_id, created_at DESC);
CREATE INDEX idx_platform_inbox_log_admin  ON platform_inbox_access_log (admin_user_id, created_at DESC);
CREATE INDEX idx_platform_inbox_log_tenant ON platform_inbox_access_log (tenant_id, created_at DESC);
