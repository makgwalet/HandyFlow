-- Desk phase 3c: knowledge base. Additive. Articles are plain text; only PUBLISHED + PUBLIC articles reach the customer portal.
CREATE TABLE desk_kb_articles (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id      UUID         NOT NULL,
    title          VARCHAR(200) NOT NULL,
    summary        VARCHAR(500),
    body           TEXT         NOT NULL,
    category_id    UUID,
    status         VARCHAR(10)  NOT NULL DEFAULT 'DRAFT'  CHECK (status IN ('DRAFT','PUBLISHED','ARCHIVED')),
    audience       VARCHAR(10)  NOT NULL DEFAULT 'INTERNAL' CHECK (audience IN ('INTERNAL','PUBLIC')),
    author_id      UUID,
    author_name    VARCHAR(200),
    helpful_yes    INTEGER      NOT NULL DEFAULT 0,
    helpful_no     INTEGER      NOT NULL DEFAULT 0,
    view_count     INTEGER      NOT NULL DEFAULT 0,
    published_at   TIMESTAMP,
    created_at     TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at     TIMESTAMP    NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_desk_kb_tenant ON desk_kb_articles (tenant_id, status, audience);
