package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.internalaudit.application.internal.EntityAccessRules.Grant;
import za.co.handyflow.platform.internalaudit.application.internal.EntityAccessRules.Line;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/** The entity scoping switch (V1158) and the check behind it. Used by {@link EngagementAccess}; off by default. */
@Service
@RequiredArgsConstructor
public class EntityScopeAccess {
    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;

    public boolean isOn(UUID tenant) {
        List<Boolean> r = jdbc.queryForList("SELECT entity_scoping FROM audit_access_settings WHERE tenant_id = ?", Boolean.class, tenant);
        return !r.isEmpty() && Boolean.TRUE.equals(r.get(0));
    }

    public void set(TenantId tenant, boolean on, UUID by) {
        boolean before = isOn(tenant.getValue());
        jdbc.update("INSERT INTO audit_access_settings (tenant_id, entity_scoping, updated_by, updated_at) VALUES (?, ?, ?, now()) "
                + "ON CONFLICT (tenant_id) DO UPDATE SET entity_scoping = EXCLUDED.entity_scoping, updated_by = EXCLUDED.updated_by, updated_at = now()", tenant.getValue(), on, by);
        trail.record(tenant, "AUDIT_ENTITY_SCOPING_CHANGED", "AUDIT_SETTINGS", tenant.getValue(), Map.of("entityScoping", before), Map.of("entityScoping", on));
    }

    /** May this person see this engagement, as far as entities go? True when the switch is off or the person is exempt. */
    public boolean allowed(UUID tenant, UUID engagementId, UUID user, Collection<String> authorities) {
        if (EntityAccessRules.exempt(authorities) || !isOn(tenant)) return true;
        Set<UUID> one = Set.of(engagementId);
        return filter(tenant, one, user, authorities).contains(engagementId);
    }

    /** The engagements among {@code candidates} (or among all of the tenant's when null) that entity scoping lets this person see. Returns null when nothing is limited. */
    public Set<UUID> filter(UUID tenant, Set<UUID> candidates, UUID user, Collection<String> authorities) {
        if (EntityAccessRules.exempt(authorities) || !isOn(tenant)) return candidates;
        Map<UUID, List<Line>> scope = new HashMap<>();
        jdbc.query("SELECT engagement_id, legal_entity_id, business_unit_id FROM audit_engagement_scope WHERE tenant_id = ? AND removed_at IS NULL",
                rs -> { scope.computeIfAbsent((UUID) rs.getObject(1), k -> new ArrayList<>()).add(new Line((UUID) rs.getObject(2), (UUID) rs.getObject(3))); }, tenant);
        if (scope.isEmpty()) return candidates;
        LocalDate today = LocalDate.now(ZoneId.of("Africa/Johannesburg"));
        List<Grant> grants = jdbc.query("SELECT scope_type, scope_id FROM entity_user_assignments WHERE tenant_id = ? AND user_id = ? AND ended_at IS NULL "
                + "AND (effective_from IS NULL OR effective_from <= ?) AND (effective_to IS NULL OR effective_to >= ?)", (rs, i) -> new Grant(rs.getString(1), (UUID) rs.getObject(2)), tenant, user, today, today);
        Map<UUID, UUID> org = new HashMap<>();
        jdbc.query("SELECT id, organisation_id FROM legal_entities WHERE tenant_id = ?", rs -> { org.put((UUID) rs.getObject(1), (UUID) rs.getObject(2)); }, tenant);
        Set<UUID> pool = candidates != null ? candidates : new HashSet<>(jdbc.queryForList("SELECT id FROM audit_engagements WHERE tenant_id = ?", UUID.class, tenant));
        Set<UUID> out = new HashSet<>();
        for (UUID e : pool) if (EntityAccessRules.mayView(true, false, scope.get(e), grants, org)) out.add(e);
        return out;
    }
}
