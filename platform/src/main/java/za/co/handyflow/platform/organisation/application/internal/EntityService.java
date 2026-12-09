package za.co.handyflow.platform.organisation.application.internal;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.organisation.application.internal.EntityRules.TaxRef;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Organisations, legal entities, business units, entity relationships and assignments (V1156). Every change is recorded in the audit trail. */
@Service
@RequiredArgsConstructor
public class EntityService {

    public record Organisation(UUID id, String name, String code, boolean isDefault, String status) {}
    public record LegalEntity(UUID id, UUID organisationId, String legalName, String tradingName, String entityType, String registrationCountry, String registrationNumber,
                              List<TaxRef> taxReferences, LocalDate incorporationDate, String status, UUID parentEntityId, LocalDate effectiveFrom, LocalDate effectiveTo) {}
    public record EntityInput(UUID organisationId, String legalName, String tradingName, String entityType, String registrationCountry, String registrationNumber,
                              List<TaxRef> taxReferences, LocalDate incorporationDate, UUID parentEntityId, LocalDate effectiveFrom, LocalDate effectiveTo) {}
    public record BusinessUnit(UUID id, UUID legalEntityId, UUID parentUnitId, String name, String code, String status) {}
    public record Relationship(UUID id, UUID fromEntityId, UUID toEntityId, String relationshipType, BigDecimal ownershipPercent, LocalDate effectiveFrom, LocalDate effectiveTo, String note) {}
    public record Assignment(UUID id, UUID userId, String userName, String scopeType, UUID scopeId, String scopeName, String roleLabel, LocalDate effectiveFrom, LocalDate effectiveTo) {}
    public record StatusChange(String fromStatus, String toStatus, String reason, String changedBy, Instant changedAt) {}

    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;
    private final ObjectMapper mapper;
    private final org.springframework.beans.factory.ObjectProvider<za.co.handyflow.platform.shared.TierLimitGate> tierGate;

    // ---- organisations -------------------------------------------------------------------------------------------------------------------------

    /** Every tenant has one default organisation, made the first time it is needed and named after the tenant. */
    @Transactional
    public UUID defaultOrganisation(TenantId tenant) {
        UUID t = tenant.getValue();
        List<UUID> found = jdbc.query("SELECT id FROM organisations WHERE tenant_id = ? AND is_default", (rs, i) -> (UUID) rs.getObject(1), t);
        if (!found.isEmpty()) return found.get(0);
        String name = jdbc.queryForObject("SELECT name FROM tenants WHERE id = ?", String.class, t);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO organisations (id, tenant_id, name, is_default) VALUES (?, ?, ?, TRUE) ON CONFLICT DO NOTHING", id, t, name);
        return jdbc.queryForObject("SELECT id FROM organisations WHERE tenant_id = ? AND is_default", UUID.class, t);
    }

    @Transactional
    public List<Organisation> organisations(TenantId tenant) {
        defaultOrganisation(tenant);
        return jdbc.query("SELECT id, name, code, is_default, status FROM organisations WHERE tenant_id = ? ORDER BY is_default DESC, lower(name)",
                (rs, i) -> new Organisation((UUID) rs.getObject(1), rs.getString(2), rs.getString(3), rs.getBoolean(4), rs.getString(5)), tenant.getValue());
    }

    @Transactional
    public List<Organisation> createOrganisation(TenantId tenant, String name, String code, UUID by) {
        if (name == null || name.isBlank()) throw bad("An organisation needs a name.");
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("INSERT INTO organisations (id, tenant_id, name, code, created_by) VALUES (?, ?, ?, ?, ?)", id, tenant.getValue(), name.trim(), blank(code), by);
        } catch (org.springframework.dao.DuplicateKeyException e) {
            throw new HandyFlowException("An organisation with that name already exists.", HttpStatus.CONFLICT, "ORGANISATION_EXISTS");
        }
        trail.record(tenant, "ORGANISATION_CREATED", "ORGANISATION", id, Map.of(), Map.of("name", name.trim()));
        return organisations(tenant);
    }

    // ---- legal entities ------------------------------------------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<LegalEntity> entities(TenantId tenant, String status) {
        return jdbc.query("""
                SELECT id, organisation_id, legal_name, trading_name, entity_type, registration_country, registration_number, tax_registration_references::text,
                       incorporation_date, status, parent_entity_id, effective_from, effective_to
                  FROM legal_entities WHERE tenant_id = ? AND (?::text IS NULL OR status = ?) ORDER BY lower(legal_name)""",
                (rs, i) -> entity(rs), tenant.getValue(), status, status);
    }

    @Transactional(readOnly = true)
    public LegalEntity entity(TenantId tenant, UUID id) {
        List<LegalEntity> l = jdbc.query("""
                SELECT id, organisation_id, legal_name, trading_name, entity_type, registration_country, registration_number, tax_registration_references::text,
                       incorporation_date, status, parent_entity_id, effective_from, effective_to
                  FROM legal_entities WHERE tenant_id = ? AND id = ?""", (rs, i) -> entity(rs), tenant.getValue(), id);
        if (l.isEmpty()) throw new ResourceNotFoundException("Legal entity", id.toString());
        return l.get(0);
    }

    @Transactional
    public LegalEntity createEntity(TenantId tenant, EntityInput in, UUID by) {
        UUID t = tenant.getValue();
        za.co.handyflow.platform.shared.TierLimitGate gate = tierGate == null ? null : tierGate.getIfAvailable();
        if (gate != null) gate.requireRoomForLegalEntity(tenant);
        check(EntityRules.validateEntity(in.legalName(), in.entityType() == null ? "COMPANY" : in.entityType(), in.registrationCountry(), in.registrationNumber(),
                in.incorporationDate(), in.effectiveFrom(), in.effectiveTo(), in.taxReferences()));
        UUID org = in.organisationId() != null ? requireOrganisation(t, in.organisationId()) : defaultOrganisation(tenant);
        requireParentOk(t, null, in.parentEntityId());
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("""
                    INSERT INTO legal_entities (id, tenant_id, organisation_id, legal_name, trading_name, entity_type, registration_country, registration_number,
                        tax_registration_references, incorporation_date, parent_entity_id, effective_from, effective_to, created_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?)""",
                    id, t, org, in.legalName().trim(), blank(in.tradingName()), in.entityType() == null ? "COMPANY" : in.entityType(), EntityRules.country(in.registrationCountry()),
                    EntityRules.registrationNumber(in.registrationNumber()), json(in.taxReferences()), in.incorporationDate(), in.parentEntityId(), in.effectiveFrom(), in.effectiveTo(), by);
        } catch (org.springframework.dao.DuplicateKeyException e) {
            throw new HandyFlowException("A legal entity with that registration number in that country already exists.", HttpStatus.CONFLICT, "ENTITY_REGISTRATION_EXISTS");
        }
        jdbc.update("INSERT INTO entity_status_history (tenant_id, legal_entity_id, from_status, to_status, reason, changed_by) VALUES (?, ?, NULL, 'ACTIVE', 'Created', ?)", t, id, by);
        trail.record(tenant, "LEGAL_ENTITY_CREATED", "LEGAL_ENTITY", id, Map.of(), Map.of("legalName", in.legalName().trim()));
        return entity(tenant, id);
    }

    @Transactional
    public LegalEntity updateEntity(TenantId tenant, UUID id, EntityInput in, UUID by) {
        UUID t = tenant.getValue();
        LegalEntity old = entity(tenant, id);
        String type = in.entityType() == null ? old.entityType() : in.entityType();
        check(EntityRules.validateEntity(in.legalName(), type, in.registrationCountry(), in.registrationNumber(), in.incorporationDate(), in.effectiveFrom(), in.effectiveTo(), in.taxReferences()));
        requireParentOk(t, id, in.parentEntityId());
        UUID org = in.organisationId() != null ? requireOrganisation(t, in.organisationId()) : old.organisationId();
        try {
            jdbc.update("""
                    UPDATE legal_entities SET organisation_id = ?, legal_name = ?, trading_name = ?, entity_type = ?, registration_country = ?, registration_number = ?,
                        tax_registration_references = ?::jsonb, incorporation_date = ?, parent_entity_id = ?, effective_from = ?, effective_to = ?, updated_at = now()
                     WHERE tenant_id = ? AND id = ?""",
                    org, in.legalName().trim(), blank(in.tradingName()), type, EntityRules.country(in.registrationCountry()), EntityRules.registrationNumber(in.registrationNumber()),
                    json(in.taxReferences()), in.incorporationDate(), in.parentEntityId(), in.effectiveFrom(), in.effectiveTo(), t, id);
        } catch (org.springframework.dao.DuplicateKeyException e) {
            throw new HandyFlowException("A legal entity with that registration number in that country already exists.", HttpStatus.CONFLICT, "ENTITY_REGISTRATION_EXISTS");
        }
        trail.record(tenant, "LEGAL_ENTITY_UPDATED", "LEGAL_ENTITY", id, Map.of("legalName", old.legalName(), "registrationNumber", String.valueOf(old.registrationNumber())),
                Map.of("legalName", in.legalName().trim(), "registrationNumber", String.valueOf(EntityRules.registrationNumber(in.registrationNumber()))));
        return entity(tenant, id);
    }

    @Transactional
    public LegalEntity changeStatus(TenantId tenant, UUID id, String to, String reason, UUID by) {
        LegalEntity e = entity(tenant, id);
        if (reason == null || reason.isBlank()) throw bad("A reason is needed to change the status of a legal entity.");
        if (!EntityRules.statusMoveAllowed(e.status(), to)) throw bad("A legal entity cannot move from " + e.status() + " to " + to + ".");
        if ("ACTIVE".equals(to) && !"ACTIVE".equals(e.status())) {
            za.co.handyflow.platform.shared.TierLimitGate gate = tierGate == null ? null : tierGate.getIfAvailable();
            if (gate != null) gate.requireRoomForLegalEntity(tenant);
        }
        jdbc.update("UPDATE legal_entities SET status = ?, updated_at = now() WHERE tenant_id = ? AND id = ?", to, tenant.getValue(), id);
        jdbc.update("INSERT INTO entity_status_history (tenant_id, legal_entity_id, from_status, to_status, reason, changed_by) VALUES (?, ?, ?, ?, ?, ?)", tenant.getValue(), id, e.status(), to, reason.trim(), by);
        trail.record(tenant, "LEGAL_ENTITY_STATUS_CHANGED", "LEGAL_ENTITY", id, Map.of("status", e.status()), Map.of("status", to, "reason", reason.trim()));
        return entity(tenant, id);
    }

    @Transactional(readOnly = true)
    public List<StatusChange> history(TenantId tenant, UUID id) {
        entity(tenant, id);
        return jdbc.query("""
                SELECT h.from_status, h.to_status, h.reason, COALESCE(NULLIF(trim(coalesce(u.first_name,'') || ' ' || coalesce(u.last_name,'')), ''), 'Unknown'), h.changed_at
                  FROM entity_status_history h LEFT JOIN users u ON u.id = h.changed_by WHERE h.tenant_id = ? AND h.legal_entity_id = ? ORDER BY h.changed_at DESC""",
                (rs, i) -> new StatusChange(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant()), tenant.getValue(), id);
    }

    // ---- business units ------------------------------------------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<BusinessUnit> units(TenantId tenant, UUID legalEntityId) {
        return jdbc.query("SELECT id, legal_entity_id, parent_unit_id, name, code, status FROM business_units WHERE tenant_id = ? AND (?::uuid IS NULL OR legal_entity_id = ?) ORDER BY lower(name)",
                (rs, i) -> new BusinessUnit((UUID) rs.getObject(1), (UUID) rs.getObject(2), (UUID) rs.getObject(3), rs.getString(4), rs.getString(5), rs.getString(6)), tenant.getValue(), legalEntityId, legalEntityId);
    }

    @Transactional
    public List<BusinessUnit> createUnit(TenantId tenant, UUID legalEntityId, UUID parentUnitId, String name, String code, UUID by) {
        UUID t = tenant.getValue();
        entity(tenant, legalEntityId);
        if (name == null || name.isBlank()) throw bad("A business unit needs a name.");
        if (parentUnitId != null && jdbc.queryForObject("SELECT count(*) FROM business_units WHERE tenant_id = ? AND id = ? AND legal_entity_id = ?", Integer.class, t, parentUnitId, legalEntityId) == 0)
            throw bad("The parent unit must belong to the same legal entity.");
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("INSERT INTO business_units (id, tenant_id, legal_entity_id, parent_unit_id, name, code, created_by) VALUES (?, ?, ?, ?, ?, ?, ?)", id, t, legalEntityId, parentUnitId, name.trim(), blank(code), by);
        } catch (org.springframework.dao.DuplicateKeyException e) {
            throw new HandyFlowException("That legal entity already has a business unit with that name.", HttpStatus.CONFLICT, "BUSINESS_UNIT_EXISTS");
        }
        trail.record(tenant, "BUSINESS_UNIT_CREATED", "BUSINESS_UNIT", id, Map.of(), Map.of("name", name.trim(), "legalEntityId", legalEntityId.toString()));
        return units(tenant, legalEntityId);
    }

    @Transactional
    public List<BusinessUnit> setUnitStatus(TenantId tenant, UUID unitId, boolean active, UUID by) {
        List<UUID> e = jdbc.query("SELECT legal_entity_id FROM business_units WHERE tenant_id = ? AND id = ?", (rs, i) -> (UUID) rs.getObject(1), tenant.getValue(), unitId);
        if (e.isEmpty()) throw new ResourceNotFoundException("Business unit", unitId.toString());
        jdbc.update("UPDATE business_units SET status = ?, updated_at = now() WHERE tenant_id = ? AND id = ?", active ? "ACTIVE" : "INACTIVE", tenant.getValue(), unitId);
        trail.record(tenant, "BUSINESS_UNIT_STATUS_CHANGED", "BUSINESS_UNIT", unitId, Map.of(), Map.of("status", active ? "ACTIVE" : "INACTIVE"));
        return units(tenant, e.get(0));
    }

    // ---- relationships between entities ---------------------------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<Relationship> relationships(TenantId tenant, UUID entityId) {
        return jdbc.query("""
                SELECT id, from_entity_id, to_entity_id, relationship_type, ownership_percent, effective_from, effective_to, note FROM entity_relationships
                 WHERE tenant_id = ? AND (?::uuid IS NULL OR from_entity_id = ? OR to_entity_id = ?) ORDER BY created_at""",
                (rs, i) -> new Relationship((UUID) rs.getObject(1), (UUID) rs.getObject(2), (UUID) rs.getObject(3), rs.getString(4), rs.getBigDecimal(5),
                        rs.getObject(6, LocalDate.class), rs.getObject(7, LocalDate.class), rs.getString(8)), tenant.getValue(), entityId, entityId, entityId);
    }

    @Transactional
    public List<Relationship> addRelationship(TenantId tenant, UUID from, UUID to, String type, BigDecimal percent, LocalDate effFrom, LocalDate effTo, String note, UUID by) {
        check(EntityRules.validateRelationship(type, from, to, percent, effFrom, effTo));
        entity(tenant, from);
        entity(tenant, to);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO entity_relationships (id, tenant_id, from_entity_id, to_entity_id, relationship_type, ownership_percent, effective_from, effective_to, note, created_by) VALUES (?,?,?,?,?,?,?,?,?,?)",
                id, tenant.getValue(), from, to, type, percent, effFrom, effTo, blank(note), by);
        trail.record(tenant, "ENTITY_RELATIONSHIP_ADDED", "ENTITY_RELATIONSHIP", id, Map.of(), Map.of("from", from.toString(), "to", to.toString(), "type", type));
        return relationships(tenant, from);
    }

    @Transactional
    public List<Relationship> endRelationship(TenantId tenant, UUID id, LocalDate on, UUID by) {
        List<UUID> from = jdbc.query("SELECT from_entity_id FROM entity_relationships WHERE tenant_id = ? AND id = ?", (rs, i) -> (UUID) rs.getObject(1), tenant.getValue(), id);
        if (from.isEmpty()) throw new ResourceNotFoundException("Entity relationship", id.toString());
        jdbc.update("UPDATE entity_relationships SET effective_to = ? WHERE tenant_id = ? AND id = ?", on, tenant.getValue(), id);
        trail.record(tenant, "ENTITY_RELATIONSHIP_ENDED", "ENTITY_RELATIONSHIP", id, Map.of(), Map.of("endedOn", on.toString()));
        return relationships(tenant, from.get(0));
    }

    // ---- assignments ----------------------------------------------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<Assignment> assignments(TenantId tenant, UUID userId, String scopeType, UUID scopeId) {
        return jdbc.query("""
                SELECT a.id, a.user_id, COALESCE(NULLIF(trim(coalesce(u.first_name,'') || ' ' || coalesce(u.last_name,'')), ''), 'Unknown'), a.scope_type, a.scope_id,
                       CASE a.scope_type WHEN 'ORGANISATION' THEN (SELECT name FROM organisations WHERE id = a.scope_id)
                                         WHEN 'LEGAL_ENTITY' THEN (SELECT legal_name FROM legal_entities WHERE id = a.scope_id)
                                         ELSE (SELECT name FROM business_units WHERE id = a.scope_id) END,
                       a.role_label, a.effective_from, a.effective_to
                  FROM entity_user_assignments a LEFT JOIN users u ON u.id = a.user_id
                 WHERE a.tenant_id = ? AND a.ended_at IS NULL AND (?::uuid IS NULL OR a.user_id = ?) AND (?::text IS NULL OR a.scope_type = ?) AND (?::uuid IS NULL OR a.scope_id = ?)
                 ORDER BY 3, a.scope_type""",
                (rs, i) -> new Assignment((UUID) rs.getObject(1), (UUID) rs.getObject(2), rs.getString(3), rs.getString(4), (UUID) rs.getObject(5), rs.getString(6), rs.getString(7),
                        rs.getObject(8, LocalDate.class), rs.getObject(9, LocalDate.class)), tenant.getValue(), userId, userId, scopeType, scopeType, scopeId, scopeId);
    }

    @Transactional
    public List<Assignment> assign(TenantId tenant, UUID userId, String scopeType, UUID scopeId, String roleLabel, LocalDate from, LocalDate to, UUID by) {
        UUID t = tenant.getValue();
        if (scopeType == null || !EntityRules.SCOPE_TYPES.contains(scopeType)) throw bad("Scope must be ORGANISATION, LEGAL_ENTITY or BUSINESS_UNIT.");
        if (to != null && from != null && to.isBefore(from)) throw bad("The end date is before the start date.");
        if (jdbc.queryForObject("SELECT count(*) FROM users WHERE id = ? AND tenant_id = ?", Integer.class, userId, t) == 0) throw new ResourceNotFoundException("User", userId.toString());
        String table = switch (scopeType) { case "ORGANISATION" -> "organisations"; case "LEGAL_ENTITY" -> "legal_entities"; default -> "business_units"; };
        if (jdbc.queryForObject("SELECT count(*) FROM " + table + " WHERE id = ? AND tenant_id = ?", Integer.class, scopeId, t) == 0) throw new ResourceNotFoundException("Scope", scopeId.toString());
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("INSERT INTO entity_user_assignments (id, tenant_id, user_id, scope_type, scope_id, role_label, effective_from, effective_to, created_by) VALUES (?,?,?,?,?,?,?,?,?)",
                    id, t, userId, scopeType, scopeId, blank(roleLabel), from, to, by);
        } catch (org.springframework.dao.DuplicateKeyException e) {
            throw new HandyFlowException("That person is already assigned to that scope.", HttpStatus.CONFLICT, "ASSIGNMENT_EXISTS");
        }
        trail.record(tenant, "ENTITY_ASSIGNMENT_ADDED", "ENTITY_ASSIGNMENT", id, Map.of(), Map.of("userId", userId.toString(), "scopeType", scopeType, "scopeId", scopeId.toString()));
        return assignments(tenant, null, scopeType, scopeId);
    }

    @Transactional
    public void endAssignment(TenantId tenant, UUID id, UUID by) {
        int n = jdbc.update("UPDATE entity_user_assignments SET ended_at = now(), ended_by = ? WHERE tenant_id = ? AND id = ? AND ended_at IS NULL", by, tenant.getValue(), id);
        if (n == 0) throw new ResourceNotFoundException("Assignment", id.toString());
        trail.record(tenant, "ENTITY_ASSIGNMENT_ENDED", "ENTITY_ASSIGNMENT", id, Map.of(), Map.of());
    }

    // ---- helpers --------------------------------------------------------------------------------------------------------------------------------

    private UUID requireOrganisation(UUID tenant, UUID org) {
        if (jdbc.queryForObject("SELECT count(*) FROM organisations WHERE id = ? AND tenant_id = ?", Integer.class, org, tenant) == 0) throw new ResourceNotFoundException("Organisation", org.toString());
        return org;
    }

    private void requireParentOk(UUID tenant, UUID self, UUID parent) {
        if (parent == null) return;
        if (jdbc.queryForObject("SELECT count(*) FROM legal_entities WHERE id = ? AND tenant_id = ?", Integer.class, parent, tenant) == 0) throw new ResourceNotFoundException("Parent legal entity", parent.toString());
        if (self == null) return;
        Map<UUID, UUID> parentOf = new HashMap<>();
        jdbc.query("SELECT id, parent_entity_id FROM legal_entities WHERE tenant_id = ? AND parent_entity_id IS NOT NULL", rs -> { parentOf.put((UUID) rs.getObject(1), (UUID) rs.getObject(2)); }, tenant);
        if (EntityRules.wouldLoop(self, parent, parentOf)) throw bad("That parent would make a loop: an entity cannot sit above itself.");
    }

    private LegalEntity entity(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new LegalEntity((UUID) rs.getObject(1), (UUID) rs.getObject(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), refs(rs.getString(8)),
                rs.getObject(9, LocalDate.class), rs.getString(10), (UUID) rs.getObject(11), rs.getObject(12, LocalDate.class), rs.getObject(13, LocalDate.class));
    }

    private List<TaxRef> refs(String json) {
        try { return json == null ? List.of() : mapper.readValue(json, new TypeReference<List<TaxRef>>() {}); } catch (Exception e) { return List.of(); }
    }

    private String json(List<TaxRef> refs) {
        try {
            List<Map<String, String>> out = new java.util.ArrayList<>();
            if (refs != null) for (TaxRef r : refs) {
                Map<String, String> m = new LinkedHashMap<>();
                m.put("country", EntityRules.country(r.country())); m.put("type", r.type().trim()); m.put("reference", r.reference().trim());
                out.add(m);
            }
            return mapper.writeValueAsString(out);
        } catch (HandyFlowException e) { throw e; } catch (Exception e) { throw bad("The tax references could not be read."); }
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static HandyFlowException bad(String m) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, "ENTITY_INVALID"); }
    private static void check(List<String> problems) { if (!problems.isEmpty()) throw bad(String.join(" ", problems)); }
}
