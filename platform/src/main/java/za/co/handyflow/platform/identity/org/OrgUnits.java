package za.co.handyflow.platform.identity.org;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.identity.application.internal.AccessAuditService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The branches, departments, teams and sites of a company, as one tree. Branches of Security, Invoicing and Accountant and depots of Fuel come into it by themselves (V1531). */
@Service
@RequiredArgsConstructor
public class OrgUnits {

    public enum Type { BRANCH, DEPARTMENT, TEAM, SITE }

    /** @param sources what it stands for in the modules, such as FUEL_DEPOT @param people how many roles are limited to it now */
    public record Unit(UUID id, UUID parentId, UUID entityId, Type type, String name, String code, boolean active, List<String> sources, int people) {}

    public record Save(String name, Type type, String code, UUID parentId, UUID entityId, Boolean active) {}

    private final JdbcTemplate jdbc;
    private final AccessAuditService audit;

    @Transactional(readOnly = true)
    public List<Unit> list(TenantId tenant) {
        Map<UUID, List<String>> sources = new HashMap<>();
        jdbc.query("SELECT org_unit_id, source FROM org_unit_sources WHERE tenant_id = ? ORDER BY source", (org.springframework.jdbc.core.RowCallbackHandler) rs -> { sources.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(rs.getString(2)); }, tenant.getValue());
        return jdbc.query("""
                SELECT o.id, o.parent_id, o.entity_id, o.type, o.name, o.code, o.active,
                       (SELECT count(*)::int FROM assignment_scopes s JOIN role_assignments a ON a.id = s.assignment_id AND a.revoked_at IS NULL AND (a.ends_at IS NULL OR a.ends_at > now()) WHERE s.org_unit_id = o.id)
                  FROM org_units o WHERE o.tenant_id = ? ORDER BY lower(o.name), o.id""",
                (rs, i) -> new Unit(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), Type.valueOf(rs.getString(4)), rs.getString(5), rs.getString(6), rs.getBoolean(7),
                        sources.getOrDefault(rs.getObject(1, UUID.class), List.of()), rs.getInt(8)), tenant.getValue());
    }

    @Transactional
    public Unit create(TenantId tenant, Save s) {
        check(tenant, null, s);
        if (s.type() == null) throw refuse(HttpStatus.UNPROCESSABLE_ENTITY, "TYPE_REQUIRED", "Choose what it is: a branch, department, team or site.");
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO org_units (id, tenant_id, entity_id, parent_id, type, name, code, active) VALUES (?, ?, ?, ?, ?, ?, ?, ?)", id, tenant.getValue(), s.entityId(), s.parentId(), s.type().name(), s.name().trim(), blank(s.code()), !Boolean.FALSE.equals(s.active()));
        audit.record(tenant, "ORG_UNIT_CREATED", "ORG_UNIT", id, s.name().trim(), null, Map.of("type", s.type().name()));
        return one(tenant, id);
    }

    /** Moving a unit changes what roles limited to a unit above it cover, at once. The type stays. Units are closed, not deleted, because old roles name them. */
    @Transactional
    public Unit update(TenantId tenant, UUID id, Save s) {
        Unit before = one(tenant, id);
        // Two moves at the same time could each be right and make a circle together.
        jdbc.queryForList("SELECT id FROM org_units WHERE tenant_id = ? ORDER BY id FOR UPDATE", UUID.class, tenant.getValue());
        check(tenant, id, s);
        jdbc.update("UPDATE org_units SET name = ?, code = ?, parent_id = ?, entity_id = ?, active = ? WHERE id = ? AND tenant_id = ?", s.name().trim(), blank(s.code()), s.parentId(), s.entityId(), !Boolean.FALSE.equals(s.active()), id, tenant.getValue());
        audit.record(tenant, "ORG_UNIT_CHANGED", "ORG_UNIT", id, s.name().trim(), facts(before), facts(one(tenant, id)));
        return one(tenant, id);
    }

    private void check(TenantId tenant, UUID id, Save s) {
        String name = s.name() == null ? "" : s.name().trim();
        if (name.isEmpty() || name.length() > 150) throw refuse(HttpStatus.UNPROCESSABLE_ENTITY, "NAME_WRONG", "Give it a name of at most 150 characters.");
        if (s.code() != null && s.code().trim().length() > 20) throw refuse(HttpStatus.UNPROCESSABLE_ENTITY, "CODE_WRONG", "A code has at most 20 characters.");
        if (s.parentId() != null) {
            one(tenant, s.parentId());
            if (id != null && !jdbc.queryForList("WITH RECURSIVE below (id) AS (SELECT ?::uuid UNION SELECT o.id FROM org_units o JOIN below b ON o.parent_id = b.id) SELECT 1 FROM below WHERE id = ?", Integer.class, id, s.parentId()).isEmpty())
                throw refuse(HttpStatus.CONFLICT, "ORG_UNIT_CIRCLE", "It cannot be under itself or under something that belongs to it.");
        }
        if (s.entityId() != null && jdbc.queryForList("SELECT 1 FROM legal_entities WHERE id = ? AND tenant_id = ?", Integer.class, s.entityId(), tenant.getValue()).isEmpty()) throw refuse(HttpStatus.NOT_FOUND, "NOT_FOUND", "Company not found");
    }

    private Unit one(TenantId tenant, UUID id) { return list(tenant).stream().filter(u -> u.id().equals(id)).findFirst().orElseThrow(() -> refuse(HttpStatus.NOT_FOUND, "NOT_FOUND", "Branch or site not found")); }

    private static Map<String, Object> facts(Unit u) { return Map.of("name", u.name(), "active", u.active(), "under", u.parentId() == null ? "" : u.parentId().toString()); }
    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static HandyFlowException refuse(HttpStatus status, String code, String message) { return new HandyFlowException(message, status, code); }
}
