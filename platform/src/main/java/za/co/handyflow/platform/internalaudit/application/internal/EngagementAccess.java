package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Engagement scoping: reads the company switch and answers "may this person see this engagement". A person who may not gets 404, so the engagement's existence is not revealed. */
@Service
@RequiredArgsConstructor
public class EngagementAccess {
    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;
    private final EntityScopeAccess entityScope;

    /** Things inside an engagement that are opened by their own id, and how to find their engagement. */
    public enum Kind {
        FINDING("SELECT engagement_id FROM audit_findings WHERE tenant_id = ? AND id = ?"),
        ACTION_PLAN("SELECT f.engagement_id FROM audit_action_plans a JOIN audit_findings f ON f.id = a.finding_id WHERE a.tenant_id = ? AND a.id = ?"),
        EXTENSION("SELECT f.engagement_id FROM audit_action_extensions e JOIN audit_action_plans a ON a.id = e.action_plan_id JOIN audit_findings f ON f.id = a.finding_id WHERE e.tenant_id = ? AND e.id = ?"),
        WORKPAPER("SELECT engagement_id FROM audit_workpaper_files WHERE tenant_id = ? AND id = ?"),
        REVIEW_NOTE("SELECT engagement_id FROM audit_review_notes WHERE tenant_id = ? AND id = ?"),
        SAMPLING_PLAN("SELECT engagement_id FROM audit_sampling_plans WHERE tenant_id = ? AND id = ?"),
        SAMPLE_ITEM("SELECT p.engagement_id FROM audit_sample_items i JOIN audit_sampling_plans p ON p.id = i.sampling_plan_id WHERE i.tenant_id = ? AND i.id = ?"),
        TEST("SELECT p.engagement_id FROM audit_tests t JOIN audit_sample_items i ON i.id = t.sample_item_id JOIN audit_sampling_plans p ON p.id = i.sampling_plan_id WHERE t.tenant_id = ? AND t.id = ?"),
        EXCEPTION("SELECT p.engagement_id FROM audit_exceptions x JOIN audit_tests t ON t.id = x.audit_test_id JOIN audit_sample_items i ON i.id = t.sample_item_id JOIN audit_sampling_plans p ON p.id = i.sampling_plan_id WHERE x.tenant_id = ? AND x.id = ?"),
        REPORT("SELECT engagement_id FROM audit_reports WHERE tenant_id = ? AND id = ?"),
        QUALITY_REVIEW("SELECT engagement_id FROM audit_quality_reviews WHERE tenant_id = ? AND id = ?");
        final String sql;
        Kind(String sql) { this.sql = sql; }
    }

    /** Like {@link #require} for something opened by its own id. An id that matches nothing is left for the service to report as not found. */
    public void requireFor(Kind kind, UUID id) {
        UUID tenant = TenantContext.getTenantIdAsObject().getValue();
        if ((!isOn(tenant) || EngagementAccessRules.seesAll(authorities())) && !entityScope.isOn(tenant)) return;
        List<UUID> e = jdbc.queryForList(kind.sql, UUID.class, tenant, id);
        if (e.isEmpty() || e.get(0) == null) return;
        require(e.get(0));
    }

    public boolean isOn(UUID tenant) {
        List<Boolean> r = jdbc.queryForList("SELECT engagement_scoping FROM audit_access_settings WHERE tenant_id = ?", Boolean.class, tenant);
        return !r.isEmpty() && Boolean.TRUE.equals(r.get(0));
    }

    public void set(TenantId tenant, boolean on, UUID by) {
        boolean before = isOn(tenant.getValue());
        jdbc.update("INSERT INTO audit_access_settings (tenant_id, engagement_scoping, updated_by, updated_at) VALUES (?, ?, ?, now()) "
                + "ON CONFLICT (tenant_id) DO UPDATE SET engagement_scoping = EXCLUDED.engagement_scoping, updated_by = EXCLUDED.updated_by, updated_at = now()", tenant.getValue(), on, by);
        trail.record(tenant, "AUDIT_ENGAGEMENT_SCOPING_CHANGED", "AUDIT_SETTINGS", tenant.getValue(), java.util.Map.of("engagementScoping", before), java.util.Map.of("engagementScoping", on));
    }

    private static Set<String> authorities() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        return a == null ? Set.of() : a.getAuthorities().stream().map(x -> x.getAuthority()).collect(Collectors.toSet());
    }

    /** Throws 404 when scoping is on and the current user may not see the engagement. Does nothing when scoping is off. */
    public void require(UUID engagementId) {
        UUID tenant = TenantContext.getTenantIdAsObject().getValue();
        UUID me = TenantContext.getCurrentUserId();
        // Entity scoping is a separate switch: it limits by the entities in the engagement's scope, whoever is assigned to the engagement.
        if (!entityScope.allowed(tenant, engagementId, me, authorities()))
            throw new HandyFlowException("Engagement not found", HttpStatus.NOT_FOUND, "ENGAGEMENT_NOT_FOUND");
        if (!isOn(tenant)) return;
        if (EngagementAccessRules.seesAll(authorities())) return;
        if (!EngagementAccessRules.mayView(true, false, assigned(tenant, engagementId, me), created(tenant, engagementId, me)))
            throw new HandyFlowException("Engagement not found", HttpStatus.NOT_FOUND, "ENGAGEMENT_NOT_FOUND");
    }

    /** The engagements the current user may see, or null when there is no restriction (scoping off, or the user sees all). */
    public Set<UUID> visibleIds() {
        UUID tenant = TenantContext.getTenantIdAsObject().getValue();
        UUID me = TenantContext.getCurrentUserId();
        Set<UUID> base = null;
        if (isOn(tenant) && !EngagementAccessRules.seesAll(authorities()))
            base = jdbc.queryForList("SELECT engagement_id FROM audit_engagement_assignments WHERE tenant_id = ? AND user_id = ? "
                    + "UNION SELECT id FROM audit_engagements WHERE tenant_id = ? AND created_by = ?", UUID.class, tenant, me, tenant, me).stream().collect(Collectors.toSet());
        return entityScope.filter(tenant, base, me, authorities());
    }

    private boolean assigned(UUID tenant, UUID engagement, UUID user) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM audit_engagement_assignments WHERE tenant_id = ? AND engagement_id = ? AND user_id = ?)", Boolean.class, tenant, engagement, user));
    }

    private boolean created(UUID tenant, UUID engagement, UUID user) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM audit_engagements WHERE tenant_id = ? AND id = ? AND created_by = ?)", Boolean.class, tenant, engagement, user));
    }
}
