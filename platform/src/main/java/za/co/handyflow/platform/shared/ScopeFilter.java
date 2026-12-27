package za.co.handyflow.platform.shared;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Which part of the company a person's roles cover (V1531). The one place that reads assignment_scopes; a module asks for its own records and filters its lists by the
 * answer, and answers "not found" for a record outside it.
 * <p>
 * Roles add up: with a role in Durban and another in Pretoria for the same application both are covered, and one role for the whole company covers everything. Only roles
 * that give something in the application count for it, so being limited in Fuel does not limit Invoicing. A module's own limits come on top: the person passes both.
 * <p>
 * Not cached: a change counts at the next request.
 */
@Component
@RequiredArgsConstructor
public class ScopeFilter {

    /** What the units stand for in a module; the names in org_unit_sources. */
    public enum Source { SECURITY_BRANCH, INVOICE_BRANCH, ACCOUNTANT_BRANCH, FUEL_DEPOT }

    private final JdbcTemplate jdbc;

    private static final String LIVE = " a.tenant_id = ? AND a.membership_id = ? AND a.revoked_at IS NULL AND a.starts_at <= now() AND (a.ends_at IS NULL OR a.ends_at > now())";
    private static final String GIVES = " AND EXISTS (SELECT 1 FROM role_permissions rp JOIN permissions p ON p.id = rp.permission_id WHERE rp.role_id = a.role_id AND p.module_key = ?)";

    /**
     * The units a person's roles cover in an application, with everything under them. Null: the whole company. Empty: nothing.
     *
     * @param module permissions.module_key, for example "fuel"
     */
    public Set<UUID> units(TenantId tenant, UUID person, String module) {
        if (person == null) return null;   // a job of the system
        List<String> kinds = jdbc.queryForList("SELECT DISTINCT a.scope FROM role_assignments a WHERE" + LIVE + GIVES, String.class, tenant.getValue(), person, module);
        // Somebody may reach a record through a right of another application, such as an accountant who opens an invoice. Then all their roles count.
        boolean other = kinds.isEmpty();
        if (other) kinds = jdbc.queryForList("SELECT DISTINCT a.scope FROM role_assignments a WHERE" + LIVE, String.class, tenant.getValue(), person);
        // Nobody with a role: a guard or customer who signs in another way, or somebody without any right. Their rights decide, not a place.
        if (kinds.isEmpty() || kinds.contains("ALL")) return null;
        return covered(LIVE + (other ? "" : GIVES), other ? new Object[]{tenant.getValue(), person} : new Object[]{tenant.getValue(), person, module}, tenant);
    }

    /** The same for one right: where the roles that give it apply. Null: the whole company. Empty: nowhere. */
    public Set<UUID> unitsFor(TenantId tenant, UUID person, String permission) {
        if (person == null) return null;
        String gives = " AND EXISTS (SELECT 1 FROM role_permissions rp JOIN permissions p ON p.id = rp.permission_id WHERE rp.role_id = a.role_id AND p.name = ?)";
        Object[] args = {tenant.getValue(), person, permission};
        List<String> kinds = jdbc.queryForList("SELECT DISTINCT a.scope FROM role_assignments a WHERE" + LIVE + gives, String.class, args);
        if (kinds.contains("ALL")) return null;
        // As above: somebody without any role, such as a support session, is limited by their rights and not by a place.
        if (kinds.isEmpty()) return jdbc.queryForList("SELECT 1 FROM role_assignments a WHERE" + LIVE + " LIMIT 1", Integer.class, tenant.getValue(), person).isEmpty() ? null : Set.of();
        return covered(LIVE + gives, args, tenant);
    }

    private Set<UUID> covered(String which, Object[] args, TenantId tenant) {
        Object[] all = java.util.Arrays.copyOf(args, args.length + 1);
        all[args.length] = tenant.getValue();
        return new HashSet<>(jdbc.queryForList("WITH RECURSIVE covered (id) AS (SELECT s.org_unit_id FROM role_assignments a JOIN assignment_scopes s ON s.assignment_id = a.id WHERE a.scope = 'UNITS' AND"
                + which + " UNION SELECT o.id FROM org_units o JOIN covered c ON o.parent_id = c.id WHERE o.tenant_id = ?) SELECT id FROM covered", UUID.class, all));
    }

    /** The records of the module behind those units. Null: no limit. Empty: none. */
    public Set<UUID> records(TenantId tenant, UUID person, String module, Source source) {
        Set<UUID> units = units(tenant, person, module);
        if (units == null) return null;
        Set<UUID> out = new HashSet<>();
        if (!units.isEmpty()) jdbc.query("SELECT org_unit_id, source_id FROM org_unit_sources WHERE tenant_id = ? AND source = ?",
                (org.springframework.jdbc.core.RowCallbackHandler) rs -> { if (units.contains(rs.getObject(1, UUID.class))) out.add(rs.getObject(2, UUID.class)); }, tenant.getValue(), source.name());
        return out;
    }

    /** An ID that no record has, for code in which an empty list means "no limit". */
    public static final UUID NOTHING = new UUID(0, 0);

    /**
     * Both limits together, in the way the modules write theirs.
     *
     * @param own    the module's own limit; empty means none
     * @param shared from {@link #records}; null means none
     * @return empty only when there is no limit at all; {@link #NOTHING} alone when nothing is left
     */
    public static Set<UUID> both(Set<UUID> own, Set<UUID> shared) {
        if (shared == null) return own;
        Set<UUID> out = new HashSet<>(shared);
        if (!own.isEmpty()) out.retainAll(own);
        return out.isEmpty() ? Set.of(NOTHING) : out;
    }
}
