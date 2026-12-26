-- V1531: one tree of branches, departments, teams and sites for the whole company, and roles that count only in a part of it.
--
--   * org_units is filled from security_branches, inv_branch and acc_branches, and from fuel_depots as sites, because Fuel knows places only as depots. org_unit_sources says which
--     record of which module is which unit. Branches of different modules with the same name (capitals and outer spaces aside) become one unit.
--   * The four tables stay, and stay the place where their modules keep them. Triggers carry a new, renamed or closed one over to the tree.
--   * Nobody is limited by this: every assignment covers the whole company until somebody limits it. The limits that Security, Fuel and Invoicing already have go on
--     working as they are; a person has to pass both.
--
-- Undo:
--   DROP TRIGGER org_unit_sync ON security_branches; DROP TRIGGER org_unit_sync ON inv_branch; DROP TRIGGER org_unit_sync ON acc_branches; DROP TRIGGER org_unit_sync ON fuel_depots;
--   DROP FUNCTION org_unit_from_source(), org_unit_put(VARCHAR, UUID, UUID, VARCHAR, TEXT, TEXT, BOOLEAN);
--   DROP TABLE assignment_scopes, org_unit_sources, org_units;
--   Assignments that were limited would cover the whole company without this column, so close them first:
--   UPDATE role_assignments SET revoked_at = now(), revoke_reason = 'Limited to a part of the company, which this version cannot do' WHERE scope <> 'ALL' AND revoked_at IS NULL;
--   ALTER TABLE role_assignments DROP COLUMN scope;

CREATE TABLE org_units (
    id         UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id  UUID         NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    entity_id  UUID         REFERENCES legal_entities (id),
    parent_id  UUID,
    type       VARCHAR(12)  NOT NULL CONSTRAINT ck_org_units_type CHECK (type IN ('BRANCH', 'DEPARTMENT', 'TEAM', 'SITE')),
    name       VARCHAR(150) NOT NULL,
    code       VARCHAR(20),
    active     BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_org_units_tenant UNIQUE (tenant_id, id),
    CONSTRAINT fk_org_units_parent FOREIGN KEY (tenant_id, parent_id) REFERENCES org_units (tenant_id, id),
    CONSTRAINT ck_org_units_parent CHECK (parent_id <> id)
);
CREATE INDEX idx_org_units_parent ON org_units (tenant_id, parent_id);
CREATE INDEX idx_org_units_name ON org_units (tenant_id, type, lower(btrim(name)));

CREATE TABLE org_unit_sources (
    source      VARCHAR(20) NOT NULL CONSTRAINT ck_org_unit_sources CHECK (source IN ('SECURITY_BRANCH', 'INVOICE_BRANCH', 'ACCOUNTANT_BRANCH', 'FUEL_DEPOT')),
    source_id   UUID        NOT NULL,
    tenant_id   UUID        NOT NULL,
    org_unit_id UUID        NOT NULL,
    PRIMARY KEY (source, source_id),
    CONSTRAINT uq_org_unit_sources UNIQUE (org_unit_id, source),
    CONSTRAINT fk_org_unit_sources_unit FOREIGN KEY (tenant_id, org_unit_id) REFERENCES org_units (tenant_id, id) ON DELETE CASCADE
);

ALTER TABLE role_assignments ADD COLUMN scope VARCHAR(5) NOT NULL DEFAULT 'ALL' CONSTRAINT ck_role_assignments_scope CHECK (scope IN ('ALL', 'OWN', 'UNITS'));
COMMENT ON COLUMN role_assignments.scope IS 'UNITS: only in the units of assignment_scopes and what is under them. With no lines there that is nothing, never everything';

CREATE TABLE assignment_scopes (
    assignment_id UUID NOT NULL REFERENCES role_assignments (id) ON DELETE CASCADE,
    tenant_id     UUID NOT NULL,
    org_unit_id   UUID NOT NULL,
    PRIMARY KEY (assignment_id, org_unit_id),
    CONSTRAINT fk_assignment_scopes_unit FOREIGN KEY (tenant_id, org_unit_id) REFERENCES org_units (tenant_id, id)
);
CREATE INDEX idx_assignment_scopes_unit ON assignment_scopes (org_unit_id);

-- ── From the modules to the tree ────────────────────────────────────────────────────────────────────────────────────
CREATE FUNCTION org_unit_put(from_source VARCHAR, from_id UUID, of_tenant UUID, as_type VARCHAR, its_name TEXT, its_code TEXT, is_active BOOLEAN) RETURNS void LANGUAGE plpgsql AS $$
DECLARE unit UUID; shared BOOLEAN;
BEGIN
    SELECT org_unit_id INTO unit FROM org_unit_sources WHERE source = from_source AND source_id = from_id;
    IF unit IS NOT NULL THEN
        SELECT count(*) > 1 INTO shared FROM org_unit_sources WHERE org_unit_id = unit;
        -- A unit that stands for branches of several modules is renamed or closed in the tree, not by one of them.
        UPDATE org_units SET name = CASE WHEN shared THEN name ELSE left(its_name, 150) END, active = CASE WHEN shared THEN active OR is_active ELSE is_active END WHERE id = unit;
        RETURN;
    END IF;
    SELECT o.id INTO unit FROM org_units o
     WHERE o.tenant_id = of_tenant AND o.type = as_type AND lower(btrim(o.name)) = lower(btrim(its_name)) AND NOT EXISTS (SELECT 1 FROM org_unit_sources s WHERE s.org_unit_id = o.id AND s.source = from_source)
     ORDER BY o.created_at, o.id LIMIT 1;
    IF unit IS NULL THEN
        INSERT INTO org_units (tenant_id, type, name, code, active) VALUES (of_tenant, as_type, left(btrim(its_name), 150), left(its_code, 20), is_active) RETURNING id INTO unit;
    ELSIF is_active THEN
        UPDATE org_units SET active = TRUE WHERE id = unit AND NOT active;
    END IF;
    INSERT INTO org_unit_sources (source, source_id, tenant_id, org_unit_id) VALUES (from_source, from_id, of_tenant, unit);
END $$;

DO $$ DECLARE b RECORD;
BEGIN
    FOR b IN SELECT 'SECURITY_BRANCH' AS s, id, tenant_id, 'BRANCH' AS t, name::text AS n, NULL::text AS c, active FROM security_branches
             UNION ALL SELECT 'INVOICE_BRANCH', id, tenant_id, 'BRANCH', name, code, active FROM inv_branch
             UNION ALL SELECT 'ACCOUNTANT_BRANCH', id, tenant_id, 'BRANCH', name, code, active FROM acc_branches
             UNION ALL SELECT 'FUEL_DEPOT', id, tenant_id, 'SITE', name, code, active AND deleted_at IS NULL FROM fuel_depots
    LOOP
        CONTINUE WHEN NOT EXISTS (SELECT 1 FROM tenants WHERE id = b.tenant_id);   -- two of the tables have no foreign key to tenants
        PERFORM org_unit_put(b.s, b.id, b.tenant_id, b.t, b.n, b.c, b.active);
    END LOOP;
END $$;

CREATE FUNCTION org_unit_from_source() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE j JSONB := to_jsonb(NEW);
BEGIN
    IF EXISTS (SELECT 1 FROM tenants WHERE id = NEW.tenant_id) THEN
        PERFORM org_unit_put(TG_ARGV[0], NEW.id, NEW.tenant_id, TG_ARGV[1], NEW.name, j ->> 'code', NEW.active AND (j ->> 'deleted_at') IS NULL);
    END IF;
    RETURN NULL;
END $$;
CREATE TRIGGER org_unit_sync AFTER INSERT OR UPDATE ON security_branches FOR EACH ROW EXECUTE FUNCTION org_unit_from_source('SECURITY_BRANCH', 'BRANCH');
CREATE TRIGGER org_unit_sync AFTER INSERT OR UPDATE ON inv_branch        FOR EACH ROW EXECUTE FUNCTION org_unit_from_source('INVOICE_BRANCH', 'BRANCH');
CREATE TRIGGER org_unit_sync AFTER INSERT OR UPDATE ON acc_branches      FOR EACH ROW EXECUTE FUNCTION org_unit_from_source('ACCOUNTANT_BRANCH', 'BRANCH');
CREATE TRIGGER org_unit_sync AFTER INSERT OR UPDATE ON fuel_depots       FOR EACH ROW EXECUTE FUNCTION org_unit_from_source('FUEL_DEPOT', 'SITE');
